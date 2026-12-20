# JellyBeat Firebase Hosting (Free Spark Plan) — Setup Guide

This folder hosts **only static files** (no backend, no database, no Cloud Functions, no analytics) so JellyBeat playlist share links (`https://<LINK_DOMAIN>/p#<payload>`) open directly in the Android app via **Android App Links**.

> Playlist data travels strictly in the URL **fragment** (after `#`), so browsers never send it to Firebase's servers.

---

## 1. Create a free Firebase project (Spark plan)
1. Go to [https://console.firebase.google.com/](https://console.firebase.google.com/).
2. Click **Add project**, choose a name (e.g., `jellybeat-links`), and note the **Project ID**.
3. Keep the default **Spark (free)** plan — no billing required. Disable Google Analytics if prompted.
4. Your default hosting domain will be: `<your-project-id>.web.app`.

---

## 2. Install Node.js and Firebase CLI
```bash
npm install -g firebase-tools
firebase login
```

---

## 3. Replace all placeholders
Search and replace these placeholders before deploying:

| Placeholder | Where to replace |
| :--- | :--- |
| `REPLACE_WITH_YOUR_PROJECT_ID.web.app` | `app/src/main/java/com/example/share/JellyBeatPlaylistShare.kt` (`LINK_DOMAIN`) |
| `REPLACE_WITH_YOUR_PROJECT_ID.web.app` | `app/src/main/AndroidManifest.xml` (`android:host`) |
| `REPLACE_WITH_YOUR_PROJECT_ID.web.app` | `firebase-hosting/public/p/index.html` (`LINK_DOMAIN`) |
| `REPLACE_WITH_YOUR_DOWNLOAD_OR_PLAY_STORE_URL` | `firebase-hosting/public/p/index.html` (`DOWNLOAD_URL`) |
| `REPLACE_WITH_DEBUG_SHA256_FINGERPRINT` | `firebase-hosting/public/.well-known/assetlinks.json` |
| `REPLACE_WITH_RELEASE_SHA256_FINGERPRINT` | `firebase-hosting/public/.well-known/assetlinks.json` |
| `REPLACE_WITH_PLAY_APP_SIGNING_SHA256_FINGERPRINT` | `firebase-hosting/public/.well-known/assetlinks.json` |

---

## 4. Get your SHA-256 signing fingerprints
- **Debug key:**
  ```bash
  keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
  ```
  *(On Windows PowerShell use `$env:USERPROFILE\.android\debug.keystore`.)*
- **Release keystore:**
  ```bash
  keytool -list -v -keystore path/to/your-release.jks -alias your-alias
  ```
- **Google Play App Signing key (if published on Play Store):**
  Open **Play Console → Your App → Test and release → App integrity → App signing key certificate** and copy the **SHA-256 certificate fingerprint**.

Paste each uppercase colon-separated fingerprint into `public/.well-known/assetlinks.json` (remove unused placeholder lines if you don't have a Play Store key yet).

> **Important:** If you change your signing key later, update `assetlinks.json` and redeploy.

---

## 5. Deploy to Firebase Hosting
From inside `firebase-hosting/`:
```bash
cd firebase-hosting
firebase use --add    # pick your Firebase project ID
firebase deploy --only hosting
```

---

## 6. Verification Checklist
1. Open `https://<LINK_DOMAIN>/.well-known/assetlinks.json` in a browser — it must return HTTP 200 with `Content-Type: application/json` and NO redirects.
2. Install your built JellyBeat APK on a device and run:
   ```bash
   adb shell pm verify-app-links --re-verify com.jelly.beat
   adb shell pm get-app-links com.jelly.beat
   ```
   Confirm your `<LINK_DOMAIN>` shows `verified`.
3. Tap a test link from **WhatsApp**, **Telegram**, **Gmail**, and **Chrome**.

---

## 7. Manual Device Test Plan
- **Verified + App installed:** Link opens directly into JellyBeat **Import Preview**.
- **Not verified + App installed:** Opens browser landing page showing playlist title, track count, first ~10 songs, and the **Open in JellyBeat** button.
- **App not installed:** Landing page shows preview and the **Get JellyBeat** button.
- **Oversize playlist (> 4,000 chars):** Share sheet shows *"Too large for a link — share as a file or code instead"*.

---

## 8. Troubleshooting
- **Domain shows `1024` or `denied`:** Check that the SHA-256 fingerprint in `assetlinks.json` matches the APK's signing key exactly (no spaces).
- **Stale verification after updating `assetlinks.json`:** Re-run `adb shell pm verify-app-links --re-verify com.jelly.beat` or reinstall the app.
- **In-app browser opens instead of JellyBeat:** Some chat apps open links in an internal WebView; tap **Open in JellyBeat** on the landing page or paste the full link into JellyBeat's **Paste share code** button.
