# JellyBeat Privacy Policy

**Last updated:** December 2026

JellyBeat is a local-first music player. You can use all core features of JellyBeat as a guest without creating an account or signing in.

## 1. Optional Google Sign-In & Cloud Sync
If you choose to sign in with Google in **Settings → Cloud Sync**, JellyBeat uses **Firebase Authentication** and **Google Cloud Firestore** to back up and sync your library across your devices.

### Data we collect when you sign in
- **Google account info:** Your Firebase User ID (`uid`), display name, email address, and profile photo URL (shown only to you in Settings).
- **Synced library & preferences (stored strictly under `users/{your-uid}/`):**
  - Playlists (names, descriptions, track order, and track metadata)
  - Liked songs
  - Recent listening history (capped monthly) used to rebuild personalized suggestions on a new device
  - Aggregated play counts and listening time per install
  - App preferences (theme, equalizer, playback settings, favorite artists, preferred languages, blocked artists, and disliked tracks)

### Data we NEVER upload
- **Audio files:** JellyBeat never uploads your local or downloaded audio files to the cloud. Local files referenced in playlists are identified only by metadata (title, artist, album, and duration) so they can be matched on your other devices.
- **Device file paths:** File paths and storage URIs are never uploaded.

## 2. How We Use Your Data
Your synced data is used solely to back up your library, sync it across devices signed into your Google account, and rebuild your music suggestions. We do not sell, rent, or share your personal data with third parties for advertising.

## 3. Data Security
All synced data is transmitted over HTTPS and protected by strict Firestore Security Rules so that only your authenticated Google account can read or write your data.

## 4. Signing Out & Deleting Your Account
- **Sign out:** Available in **Settings → Cloud Sync → Sign out**. Pending changes are uploaded first, then synced account data is cleared from the device (your local audio files remain untouched).
- **Delete account:** Available in **Settings → Cloud Sync → Delete account**. After confirming your Google sign-in, JellyBeat permanently deletes all of your Firestore data and your Firebase Authentication account. You may also request deletion using our Account Deletion page.

## 5. Contact
For privacy questions or data deletion requests, contact: **[YOUR_SUPPORT_EMAIL]**
