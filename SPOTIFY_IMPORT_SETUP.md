# Spotify Playlist Import — Setup & Configuration Guide

**Quick URL Import (No Login Needed):** Any public Spotify playlist link (`https://open.spotify.com/playlist/...`) can be pasted directly into **Import playlists › Playlist URL** with **zero Spotify login or Developer Client ID** (reads up to 100 tracks directly from Spotify's public Embed metadata).

If you want to import **private playlists**, browse your **connected Spotify account library**, or paginate playlists with **more than 100 tracks** via the official Spotify Web API, follow the OAuth 2.0 PKCE setup below (or use the **CSV** tab as a fallback).

YTM Mobile uses the **official Spotify Web API** with **OAuth 2.0 Authorization Code + PKCE** for public native Android clients when connecting an account. No client secret is embedded in the APK, and no unofficial cookies are used.

---

## 1. Spotify Developer Dashboard Configuration

1. Open the [Spotify Developer Dashboard](https://developer.spotify.com/dashboard) and sign in.
2. Click **Create app**.
3. Fill in:
   - **App name**: e.g. `YTM Mobile` (or your personal build name)
   - **App description**: Personal YouTube Music playlist transfer helper
   - **Redirect URIs**:
     ```text
     ytmmobile://spotify-callback
     ```
   - **APIs used**: Select **Web API**
4. Save the app and open **Settings** -> copy the public **Client ID**.
   - **Do NOT copy or ship the Client Secret.** YTM Mobile uses public PKCE authentication (`code_challenge_method=S256`) and never sends or stores a client secret.

---

## 2. Configure the Client ID in YTM Mobile

You have two options:

### Option A — Build-time configuration (recommended for custom builds)
Add your public Client ID to `ytm-android/local.properties` (which stays local and untracked):
```properties
SPOTIFY_CLIENT_ID=your_public_spotify_client_id_here
```
Or pass it at build time via Gradle:
```powershell
.\gradlew.bat assembleRelease -PSPOTIFY_CLIENT_ID=your_public_spotify_client_id_here
```

### Option B — Runtime configuration inside the app
Open **Library › Playlists › Import playlists** (or **Account / Settings › Import playlists**), tap **API Client ID**, paste your public **Client ID**, and tap **Save Client ID**.

---

## 3. OAuth Redirect Configuration

`AndroidManifest.xml` registers the custom-scheme deep link on `MainActivity` (`launchMode="singleTop"`):
- Scheme: `ytmmobile`
- Host: `spotify-callback`
- Exact Redirect URI: `ytmmobile://spotify-callback`

This must match the Redirect URI added in the Spotify Developer Dashboard character-for-character.

---

## 4. Permissions & Scopes Requested

YTM Mobile requests only the minimum read-only playlist scopes:
- `playlist-read-private` — read your private playlists when you connect your account
- `playlist-read-collaborative` — read collaborative playlists you participate in

No write, library-modify, playback-control, or streaming scopes are requested.

---

## 5. Spotify Developer Quota & Known Limitations

- **Development Mode user limit**: Under Spotify's current Developer Policy, newly created apps start in **Development Mode** and only allow Spotify accounts explicitly added under **Settings › User Management** in the Developer Dashboard (unless your app has received Extended Quota Mode approval from Spotify).
- **Spotify-owned / Editorial / Algorithmic playlists**: Current Spotify Web API restrictions may return HTTP `403` or `404` for certain Spotify-curated/algorithmic playlists in Development Mode, and private playlists owned by other users cannot be accessed without authorization.
- **CSV Fallback**: Whenever the Spotify Web API cannot access a playlist or you prefer not to configure Spotify Developer credentials, use the built-in **CSV** tab in **Import playlists** (for example with an Exportify CSV file containing `Track Name`, `Artist Name(s)`, `Album Name`, `Track Duration (ms)`, and `ISRC`).

---

## 6. Privacy & Compliance

- Tokens are stored only on-device, encrypted with Android Keystore AES-256-GCM (`KeystoreSpotifyTokenStore`).
- Tokens, refresh tokens, auth codes, and PKCE verifiers are never logged or transmitted to any third-party service.
- Track matching runs locally on-device using your existing YouTube Music session.
- Only playlist metadata (track title, artist, album, duration, ISRC) is read; no Spotify audio or downloads are ever transferred, and original Spotify playlists are never modified or deleted.
