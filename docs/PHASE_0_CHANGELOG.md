# FSX-Android Phase 0 Engineering Changelog

**Development Branch:** `develop/phase-0-foundation`  
**Base Commit (`main` preserved untouched):** `8271d9f`

---

## Commit History on `develop/phase-0-foundation`

1. **`5c022fc`** — `fix(build): repair gradle wrapper, CI workflows, JUnit5 test config, and baseline lint/test failures`
   - Restored official Gradle 8.11.1 Unix `gradlew` (LF endings, executable `100755`), added `.gitattributes`, corrected `.gitignore`, and untracked `.kotlin/errors/*.log`.
   - Fixed `gradle.properties` JVM/Kotlin daemon flags and `core/core-database/build.gradle.kts` KSP `room.schemaLocation` whitespace handling on Windows paths.
   - Enabled JUnit Platform across subprojects, added `junit5-engine` to `libs.bundles.testing`, and added test dependencies to `:core:core-media`.
   - Repaired `.github/workflows/android_ci.yml` and `.github/workflows/lint.yml` (`permissions: contents: read`, concurrency control, Java 17 Temurin, Gradle cache, `chmod +x gradlew`, test/APK/lint report artifacts).
   - Fixed `FsxResult.getOrDefault` variance `ClassCastException`, `LiquidVisualizerState` FFT decay behavior, `QueueManagerTest` illegal method name, `FsxPlaybackService` `@OptIn(UnstableApi::class)`, `AndroidManifest.xml` `AppLinkUrlError`, and backup rule lint errors.

2. **`b044314`** — `feat(db,scanner,playlists): add Room v3 migrations, incremental MediaStore reconciliation, and atomic playlist operations`
   - Upgraded `FsxDatabase` to schema `version = 3` (`exportSchema = true`, exported `3.json`), implemented non-destructive `MIGRATION_1_2` and `MIGRATION_2_3`, removed `fallbackToDestructiveMigration()`, and added `DbTransactionRunner`.
   - Extended `SongEntity` (`volume_name`, `relative_path`, `is_available`, `last_seen_at`, `source_provider`, `source_track_id`) and `DownloadJobEntity` (transfer speed, ETA, `media_store_uri`, `mime_type`, `file_format`, `error_code`, `attempt_count`, `etag`, `attribution`, `updated_at`).
   - Implemented pure-Kotlin `LibraryReconciler` + rewritten `MediaStoreScanner` with storage permission guard, Android 10+ volume/relative-path tracking, atomic upserts, missing-track `is_available = false` preservation, ID remap protection, and deterministic artist IDs.
   - Added `PlaylistRepository` / `PlaylistRepositoryImpl` with atomic `@Transaction replacePlaylistSongs`, `DuplicatePolicy`, contiguous `orderIndex`, and synchronous mutation helpers; rewrote `PlaylistViewModel` (`flatMapLatest`) and hardened `PlaylistsScreen`.

3. **`3da651e`** — `fix(media,player): establish FsxPlaybackService as single playback authority and harden queue/lifecycle`
   - Stabilized `QueueManager` (empty index `-1`, bounds validation, `originalQueue` preservation in `addNext`) and `PlaybackStateStore` (persists `originalQueueSongIds` and `playbackSpeed` with write throttling).
   - Rewrote `FsxPlaybackService` as single playback authority (`PlaybackException` recovery, non-interrupting `replaceMediaItems` shuffle updates, `NonCancellable` IO state save on `onTaskRemoved`/`onDestroy`).
   - Refactored `PlayerViewModel` to delegate mutations over async `MediaController` commands, poll timeline position only while playing, and gate `VisualizerEngine` strictly to visible full-screen playback.

4. **`11384b2`** — `feat(provider,scanner,security,ui): harden downloads, add provider registry/SpotiDown boundary, TLS config, and UI/perf tokens`
   - Expanded `ErrorCode` & `Throwable.toFsxError()` / `userMessage()` in `core-common`; added `lowPowerRendering`, `reducedMotion`, `maxDownloadSizeMb`, and `spotidownCandidateEnabled` to `FsxPreferences`.
   - Built universal provider architecture in `core-provider`: `AudioSourceProvider`, `ProviderCapabilities`, `ProviderAvailability`, `ProviderRegistry`, `CompositeTrackResolver`, `SpotifyLinkParser`, `TrackMatcher`, and disabled-by-default `SpotiDownCandidateProvider` boundary.
   - Upgraded `JamendoProvider`, `SpotifyMetadataProvider` (zero embedded secrets; public `oEmbed` track-link resolution + optional runtime token API), and wired providers cleanly via Hilt `@IntoSet` in `app/di/ProviderRegistryModule.kt`.
   - Hardened `DownloadWorker`, `DownloadManager`/`DownloadRepository`, `FsxStorageManager`, `UrlSecurityValidator`, `AudioFormatValidator`, and `DownloadStateMachine` (HTTPS-only + redirect checks, MIME + byte-signature inspection, MediaStore `IS_PENDING` atomic publication, range resume, bounded concurrency, exponential backoff).
   - Updated `DiscoveryViewModel`, `ImportViewModel`, `DiscoveryScreen`, `ImportScreen`, and `SearchViewModel` (off-main-thread storage/search execution, speed/ETA/retry/error UI).
   - Added `network_security_config.xml` (`cleartextTrafficPermitted="false"`), manifest hardening, `MainActivity` intent scheme validation, `core-ui` `FsxTokens`/`FsxStates`, `ArtworkColorExtractor` bounded `LruCache(64)` with Coil 3 `toBitmap()`, gated `HomeHero` animation/blur, and fixed `README.md`.
   - Added unit test suites `FsxResultTest`, `ProviderArchitectureTest`, and `DownloadHardeningTest`.

---

## Verified Build, Test & Smoke Results

| Check | Outcome | Observed Metrics / Notes |
| --- | --- | --- |
| `.\gradlew.bat clean assembleDebug testDebugUnitTest lintDebug --console=plain` | **PASSED** (`exit 0`) | 1,472 Gradle tasks (`clean`, debug compilation across all 29 modules, unit tests, and Android Lint). |
| JUnit XML Test Summary (`app`, `core`, `feature`, `provider`) | **PASSED** (`exit 0`) | **159 tests executed, 0 failures, 0 errors, 0 skipped** across 53 suites. |
| `.\gradlew.bat :app:assembleRelease --console=plain` | **PASSED** (`exit 0`) | R8 minification, resource shrinking, and `lintVitalRelease` succeeded; unsigned APK generated at `app/build/outputs/apk/release/app-release-unsigned.apk` (5,895,410 bytes). |
| Debug APK Output | **Generated** | `app/build/outputs/apk/debug/app-debug.apk` (29,302,903 bytes). |
| Physical Device Smoke Test (`9796d2639807`, `SDM439`) | **PASSED** | `adb install -r -d` succeeded; launched `dev.renomerx.fsx.debug/dev.renomerx.fsx.MainActivity` (`Status: ok`, `TotalTime: 1097ms`); process alive (`PID 8013`) with 0 `*:E` errors in `logcat`. |
