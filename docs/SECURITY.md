# FSX-Android Security & Privacy Architecture

## 1. Network Security & TLS Policy

- **`res/xml/network_security_config.xml`**: Enforces `cleartextTrafficPermitted="false"` globally with system root certificate anchors. No trust-all certificates or custom permissive host verifiers are used anywhere in the app.
- **`UrlSecurityValidator`**: Validates every download request URL and every HTTP redirect hop (`MAX_REDIRECT_HOPS = 5`) before network I/O:
  - Rejects non-HTTPS schemes (`http://`, `file://`, custom schemes).
  - Rejects embedded URL credentials (`user:pass@host`).
  - Blocks loopback, link-local, multicast, and RFC-1918 private IP literal targets to mitigate SSRF or local-network probing.

---

## 2. Credentials & API Secrets Policy

- **Zero Embedded Secrets**: No OAuth `client_secret`, signing key, private token, or password is checked into source control or compiled into APK resources/`BuildConfig`.
- **Spotify Identification Without Secrets**: `SpotifyMetadataProvider` identifies `open.spotify.com/track/<id>` and `spotify:track:<id>` links through Spotify's official public `oEmbed` endpoint with zero secrets; full Spotify Web API search/ISRC queries activate only if an authorized runtime `accessTokenProvider` (e.g., user PKCE or authorized backend broker) is injected.
- **Jamendo Client ID**: Uses Jamendo's open demo client ID strictly for optional Creative Commons API queries (`api.jamendo.com/v3.0`) and enforces `audiodownload_allowed == 1` + HTTPS URLs.

---

## 3. Input, Content & Storage Validation

- **Media Container Verification (`AudioFormatValidator`)**: Every downloaded payload undergoes MIME type validation and leading-byte container inspection before import. HTML error pages, JSON error bodies, XML, ZIP/APK archives, ELF binaries, or truncated payloads are rejected and deleted from app-private staging storage without entering MediaStore.
- **Atomic Scoped Storage Publication (`FsxStorageManager`)**:
  - Downloads stage in `context.cacheDir/fsx_download_staging` using sanitized filenames (`..`, slashes, control bytes stripped) and configurable size limits (`maxDownloadSizeMb`, default 150 MB).
  - Publication on Android 10+ (API 29+) uses `MediaStore` `IS_PENDING = 1` -> verified stream copy -> `IS_PENDING = 0`; Android 8–9 falls back to `Music/FSX` + `MediaScannerConnection.scanFile`.
- **Manifest & Component Boundaries**:
  - `MainActivity` is the sole exported activity (`MAIN/LAUNCHER` + `VIEW` for `content`/`file` `audio/*` URIs) and validates incoming URI schemes cleanly.
  - `FsxPlaybackService` is exported exclusively with the standard `androidx.media3.session.MediaSessionService` intent filter and `foregroundServiceType="mediaPlayback"`.
  - `RECORD_AUDIO` permission (required by Android's `Visualizer` API) is isolated inside `VisualizerEngine` with safe exception fallback so playback never fails when microphone/visualizer permission is not granted.
- **No Analytics / Tracking**: Offline-first operation with local Room storage only; sensitive tokens/paths are excluded from logs.
