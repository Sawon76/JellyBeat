package com.example.share

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.resume

/**
 * Zero-knowledge encrypted fixed-size short link sharing for JellyBeat playlists.
 *
 * URL format (~71 chars regardless of playlist size — produces a crisp Version 4 QR code):
 *   https://jellybeat-38cf5.web.app/p?id=<10-char-id>#k=<22-char-aes128-key>
 *
 * Privacy guarantee:
 *  - Playlist payload is gzipped and encrypted on-device with a random 128-bit AES-GCM key.
 *  - Only the opaque ciphertext + IV are uploaded to Firebase RTDB under `/sharedLinks/<id>`
 *    with a 30-day TTL.
 *  - The decryption key lives strictly in the URL `#fragment` and is never sent to any server.
 */
object EncryptedShortLinkShare {
    private const val TAG = "EncryptedShortLink"
    private const val RTDB_BASE_URL = "https://jellybeat-38cf5-default-rtdb.asia-southeast1.firebasedatabase.app"
    private const val SHARED_LINKS_NODE = "sharedLinks"
    private const val SHORT_ID_LEN = 10
    private const val AES_KEY_BYTES = 16 // 128-bit AES-GCM
    private const val GCM_IV_BYTES = 12  // 96-bit IV
    private const val GCM_TAG_BITS = 128
    private const val TTL_MS = 30L * 24L * 60L * 60L * 1000L // 30 days
    private const val MAX_CIPHERTEXT_CHARS = 1_048_576
    private const val UPLOAD_TIMEOUT_MS = 10_000L

    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
    private val secureRandom = SecureRandom()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val SHORT_LINK_REGEX = Regex(
        """/p\?id=([A-Za-z0-9]{8,16})#k=([A-Za-z0-9\-_]{22,44})"""
    )

    data class ShortLinkRef(
        val shortId: String,
        val keyBase64Url: String
    )

    fun parseShortLink(linkOrText: String): ShortLinkRef? {
        val normalized = linkOrText.replace(Regex("""[\r\n\t]+"""), " ").trim()
        val match = SHORT_LINK_REGEX.find(normalized) ?: return null
        return ShortLinkRef(
            shortId = match.groupValues[1],
            keyBase64Url = match.groupValues[2]
        )
    }

    fun isShortLink(linkOrText: String): Boolean = parseShortLink(linkOrText) != null

    /**
     * Encrypts [payload] locally and uploads the ciphertext to Firebase RTDB, returning a
     * fixed-size ~71-character URL: `https://jellybeat-38cf5.web.app/p?id=<id>#k=<key>`.
     */
    suspend fun createShortLink(
        context: Context,
        payload: JellyBeatPlaylistShare.SharedPlaylistPayload,
        domain: String = JellyBeatPlaylistShare.LINK_DOMAIN
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val plainGzip = JellyBeatPlaylistShare.encodeToCompactGzipBytes(payload)

            val keyBytes = ByteArray(AES_KEY_BYTES).also { secureRandom.nextBytes(it) }
            val ivBytes = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, ivBytes))
            val cipherBytes = cipher.doFinal(plainGzip)

            val b64 = Base64.getUrlEncoder().withoutPadding()
            val keyB64 = b64.encodeToString(keyBytes)
            val ivB64 = b64.encodeToString(ivBytes)
            val ctB64 = b64.encodeToString(cipherBytes)

            if (ctB64.length > MAX_CIPHERTEXT_CHARS) {
                error("Playlist is too large for cloud short link.")
            }

            val (db, uid) = prepareFirebaseAndAuth(context.applicationContext)
                ?: error("Unable to connect to cloud share service.")

            val shortId = generateShortId()
            val nowMs = System.currentTimeMillis()
            val record = mapOf(
                "v" to 1,
                "iv" to ivB64,
                "ct" to ctB64,
                "createdAt" to nowMs,
                "expiresAt" to (nowMs + TTL_MS),
                "ownerUid" to uid
            )

            withTimeout(UPLOAD_TIMEOUT_MS) {
                writeRtdbValue(db, shortId, record)
            }

            "https://$domain${JellyBeatPlaylistShare.LINK_PATH}?id=$shortId#k=$keyB64"
        }.onFailure { err ->
            Log.w(TAG, "Failed to create encrypted short link", err)
        }
    }

    /**
     * Fetches the encrypted blob for an `/p?id=<id>#k=<key>` link via RTDB REST API and
     * decrypts it locally using the `#k=` fragment key.
     */
    suspend fun fetchAndDecodeShortLink(linkOrText: String): JellyBeatPlaylistShare.DecodeResult =
        withContext(Dispatchers.IO) {
            val ref = parseShortLink(linkOrText)
                ?: return@withContext JellyBeatPlaylistShare.DecodeResult.Error(
                    "Invalid or incomplete JellyBeat short link."
                )

            val keyBytes = runCatching { Base64.getUrlDecoder().decode(ref.keyBase64Url) }.getOrNull()
                ?.takeIf { it.size == AES_KEY_BYTES }
                ?: return@withContext JellyBeatPlaylistShare.DecodeResult.Error(
                    "Invalid decryption key in playlist link."
                )

            val url = "$RTDB_BASE_URL/$SHARED_LINKS_NODE/${ref.shortId}.json"
            val body = runCatching {
                val request = Request.Builder().url(url).get().build()
                httpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    resp.body?.string()
                }
            }.getOrNull()

            if (body.isNullOrBlank() || body == "null") {
                return@withContext JellyBeatPlaylistShare.DecodeResult.Error(
                    "This shared playlist link has expired or could not be found. Check your internet connection."
                )
            }

            val json = runCatching { JSONObject(body) }.getOrNull()
                ?: return@withContext JellyBeatPlaylistShare.DecodeResult.Error(
                    "Could not read shared playlist data."
                )

            val expiresAt = json.optLong("expiresAt", 0L)
            if (expiresAt > 0L && System.currentTimeMillis() > expiresAt) {
                return@withContext JellyBeatPlaylistShare.DecodeResult.Error(
                    "This shared playlist link has expired."
                )
            }

            val ivB64 = json.optString("iv", "")
            val ctB64 = json.optString("ct", "")
            if (ivB64.isBlank() || ctB64.isBlank()) {
                return@withContext JellyBeatPlaylistShare.DecodeResult.Error(
                    "Shared playlist data is incomplete."
                )
            }

            val plainGzip = runCatching {
                val ivBytes = Base64.getUrlDecoder().decode(ivB64)
                val ctBytes = Base64.getUrlDecoder().decode(ctB64)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, ivBytes))
                cipher.doFinal(ctBytes)
            }.getOrElse {
                return@withContext JellyBeatPlaylistShare.DecodeResult.Error(
                    "Could not decrypt playlist — the link key may be wrong or corrupted."
                )
            }

            JellyBeatPlaylistShare.decodeCompactGzipBytes(plainGzip)
        }

    private fun generateShortId(): String = buildString(SHORT_ID_LEN) {
        repeat(SHORT_ID_LEN) {
            append(ALPHABET[secureRandom.nextInt(ALPHABET.length)])
        }
    }

    private suspend fun prepareFirebaseAndAuth(appContext: Context): Pair<FirebaseDatabase, String>? {
        val db = runCatching {
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext)
            }
            FirebaseDatabase.getInstance().apply { goOnline() }
        }.getOrNull() ?: return null

        val auth = runCatching { FirebaseAuth.getInstance() }.getOrNull() ?: return null
        val existingUid = auth.currentUser?.uid
        if (!existingUid.isNullOrBlank()) {
            return db to existingUid
        }

        val signedInUid = suspendCancellableCoroutine<String?> { cont ->
            auth.signInAnonymously()
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result.user?.uid)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        }
        return if (!signedInUid.isNullOrBlank()) db to signedInUid else null
    }

    private suspend fun writeRtdbValue(
        db: FirebaseDatabase,
        shortId: String,
        record: Map<String, Any>
    ) {
        suspendCancellableCoroutine<Unit> { cont ->
            db.reference.child(SHARED_LINKS_NODE).child(shortId)
                .setValue(record)
                .addOnSuccessListener {
                    if (cont.isActive) cont.resume(Unit)
                }
                .addOnFailureListener { err ->
                    if (cont.isActive) cont.cancel(err)
                }
        }
    }
}
