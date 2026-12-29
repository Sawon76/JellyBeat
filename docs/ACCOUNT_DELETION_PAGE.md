# JellyBeat — Account & Data Deletion Request

This page explains how to permanently delete your JellyBeat Google Sign-In account and all cloud-synced data.

## Option 1: Delete Directly Inside JellyBeat (Immediate)
1. Open **JellyBeat** on your Android device.
2. Go to **Settings**.
3. Under your signed-in Google account card, tap **Delete account**.
4. Confirm deletion and re-authenticate with your Google account when prompted.

**What happens immediately:**
- All cloud data stored under your account (`playlists`, `liked songs`, `listening history`, `listening stats`, and `app preferences`) is permanently deleted from Cloud Firestore.
- Your Firebase Authentication account is permanently deleted.
- Synced account data is cleared from your device. Audio files stored locally on your device are **not** deleted.

## Option 2: Request Deletion Without the App
If you no longer have access to the JellyBeat app, send an email to **[YOUR_SUPPORT_EMAIL]** from the Google email address you used to sign in, with the subject line:

> `JellyBeat Account Deletion Request`

Include the email address associated with your JellyBeat account. We will verify ownership and permanently delete your Firebase Authentication account and all associated Cloud Firestore data within **7 business days**, and reply to confirm completion.

## Data Retention
- No synced user data is retained after account deletion.
- Local audio files on your phone are never uploaded to our servers and remain under your control on your device.
