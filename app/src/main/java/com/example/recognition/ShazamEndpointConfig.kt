package com.example.recognition

import java.util.TimeZone
import java.util.UUID
import kotlin.random.Random

/**
 * Single configuration source for the unofficial Shazam recognition endpoint.
 *
 * If Shazam changes its discovery URL, query parameters, required headers, or user-agent
 * formatting, update ONLY this file — no other recognizer or UI code needs to change.
 */
data class ShazamEndpointConfig(
    val baseTagUrl: String = DEFAULT_BASE_TAG_URL,
    val queryParams: Map<String, String> = DEFAULT_QUERY_PARAMS,
    val headers: Map<String, String> = DEFAULT_HEADERS,
    val userAgents: List<String> = DEFAULT_USER_AGENTS,
    val timeoutMs: Long = 15_000L,
    val rateLimitCooldownSec: Int = 30
) {
    fun buildTagUrl(
        uuid1: String = UUID.randomUUID().toString().uppercase(),
        uuid2: String = UUID.randomUUID().toString().uppercase()
    ): String {
        val base = baseTagUrl.trimEnd('/')
        val query = queryParams.entries.joinToString("&") { (k, v) -> "$k=$v" }
        return if (query.isNotEmpty()) "$base/$uuid1/$uuid2?$query" else "$base/$uuid1/$uuid2"
    }

    fun pickUserAgent(): String {
        return userAgents[Random.nextInt(userAgents.size)]
    }

    fun localTimezone(): String = runCatching { TimeZone.getDefault().id }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }
        ?: "Europe/London"

    companion object {
        const val DEFAULT_BASE_TAG_URL =
            "https://amp.shazam.com/discovery/v5/en/US/android/-/tag"

        val DEFAULT_QUERY_PARAMS: Map<String, String> = linkedMapOf(
            "sync" to "true",
            "webv3" to "true",
            "sampling" to "true",
            "connected" to "",
            "shazamapiversion" to "v3",
            "sharehub" to "true",
            "video" to "v3"
        )

        val DEFAULT_HEADERS: Map<String, String> = linkedMapOf(
            "Accept" to "*/*",
            "Content-Type" to "application/json",
            "Content-Language" to "en_US"
        )

        val DEFAULT_USER_AGENTS: List<String> = listOf(
            "Dalvik/2.1.0 (Linux; U; Android 13; Pixel 7 Build/TQ3A.230901.001)",
            "Dalvik/2.1.0 (Linux; U; Android 14; Pixel 8 Build/AP1A.240505.004)",
            "Dalvik/2.1.0 (Linux; U; Android 12; SM-S901B Build/SP1A.210812.016)",
            "Dalvik/2.1.0 (Linux; U; Android 13; SM-G991B Build/TP1A.220624.014)"
        )
    }
}
