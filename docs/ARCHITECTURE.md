# FSX-Android Architecture Overview

## 1. Module Topology (29 Gradle Modules)

- **Application Shell (`:app`)**
  - Entry activity (`MainActivity`), Hilt application (`FsxApplication`), Compose navigation shell (`FsxApp`), Hilt DI wiring (`ProviderRegistryModule`).
- **Core Infrastructure (`:core:*`)**
  - `:core:core-common` — `FsxResult`, expanded domain `ErrorCode` taxonomy, `FsxDispatchers`, string/formatting extensions.
  - `:core:core-model` — Pure domain models (`Song`, `Album`, `Artist`, `Playlist`, `PlayerState`, `QueueState`, `FsxThemeMode`).
  - `:core:core-database` — Room database (`FsxDatabase` v3 with exported schemas and non-destructive `MIGRATION_1_2` / `MIGRATION_2_3`), DAOs, mappers, `DbTransactionRunner`.
  - `:core:core-datastore` — DataStore `FsxPreferences` (`themeMode`, sorting, playback settings, `lowPowerRendering`, `reducedMotion`, `maxDownloadSizeMb`, `spotidownCandidateEnabled`).
  - `:core:core-media` — Single authoritative `FsxPlaybackService` (`MediaSessionService`), `QueueManager`, `PlaybackStateStore`.
  - `:core:core-scanner` — Incremental `MediaStoreScanner` + `LibraryReconciler`, `SongRepository`, `PlaylistRepository`, hardened `DownloadManager` / `DownloadWorker`, `FsxStorageManager` (Scoped Storage + `IS_PENDING`).
  - `:core:core-provider` — `MusicProvider`, `AudioSourceProvider`, `ProviderRegistry`, `CompositeTrackResolver`, `TrackMatcher`, `SpotifyLinkParser`, and disabled `SpotiDownCandidateProvider` boundary.
  - `:core:core-search` — Local diacritic-insensitive search engine (`FsxSearchEngine`).
  - `:core:core-ui` — OLED-black + charcoal + emerald-green design tokens (`FsxColors`, `FsxSpacing`, `FsxShapes`, `FsxTheme`), artwork loading, reusable state composables (`FsxStates`).
- **Providers (`:provider:*`)**
  - `:provider:provider-jamendo` — Creative Commons Jamendo API v3 client bound via `@IntoSet`.
  - `:provider:provider-spotify-meta` — Metadata & link-identification provider (public Spotify oEmbed + optional runtime token Web API) bound via `@IntoSet`.
  - `:provider:provider-lyrics-lrclib`, `:provider:provider-scrobble-lastfm` — Auxiliary provider scaffolds for upcoming phases.
- **Features (`:feature:*`)**
  - Active in Phase 0: `feature-home`, `feature-library`, `feature-player`, `feature-playlists`, `feature-search`, `feature-import` (Discovery & Import).
  - Phase 1–6 Scaffolds: `feature-queue`, `feature-equalizer`, `feature-lyrics`, `feature-statistics`, `feature-tageditor`, `feature-settings`, `feature-diagnostics`, `feature-widget`.

---

## 2. Database Migration & Library Reconciliation Strategy

1. **Schema Versioning (`FsxDatabase` version = 3)**
   - `fallbackToDestructiveMigration()` removed; exported schemas live under `core/core-database/schemas/`.
   - `MIGRATION_1_2` / `MIGRATION_2_3` preserve all tables (`songs`, `albums`, `artists`, `playlists`, `playlist_songs`, `play_queue`, `listening_history`, `lyrics_cache`, `download_jobs`) and extend `songs` (`volume_name`, `relative_path`, `is_available`, `last_seen_at`, `source_provider`, `source_track_id`) and `download_jobs` (transfer metrics, MIME/format, `media_store_uri`, `error_code`, `etag`, `attempt_count`).
2. **Non-Destructive MediaStore Reconciliation (`LibraryReconciler` + `MediaStoreScanner`)**
   - Incremental reconciliation matches existing tracks first by MediaStore ID, then by `(volume_name, relative_path, display_name)` or file path to survive MediaStore ID reassignment/renames.
   - Missing tracks on unmounted/removed volumes are marked `is_available = false` rather than deleted, preserving user playlist memberships, play counts, and favorite flags.
   - All updates run inside a Room transaction (`DbTransactionRunner`), and playlists enforce atomic ordered positions via `PlaylistDao.replacePlaylistSongs`.

---

## 3. Authoritative Media3 Playback Architecture

- `FsxPlaybackService` (`MediaSessionService`) owns ExoPlayer, `QueueManager`, audio focus / `handleAudioBecomingNoisy`, and persistent `PlaybackStateStore` snapshots (`NonCancellable` save on `onTaskRemoved`/`onDestroy`).
- `PlayerViewModel` acts purely as a reactive projection + command dispatcher over `MediaController` via async ListenableFuture callbacks, polling timeline position only when playing and gating `VisualizerEngine` strictly to visible full-screen playback.
