# FSX-Android Phase 0 Repository Audit

**Branch:** `develop/phase-0-foundation` (branched from `main` at `8271d9f`, preserving `main` unmodified)  
**Target Environment:** Kotlin `2.0.21` · AGP `8.7.3` · Gradle `8.11.1` · JDK `17` · Android `minSdk 26` / `compileSdk 35` / `targetSdk 35`

---

## 1. Subsystem Implementation Status (Baseline Audit vs README Claims)

| Module / Subsystem | Original Baseline State | Confirmed Defects Found in Baseline |
| --- | --- | --- |
| Gradle Wrapper & Build | Partial (`gradlew.bat` and `gradle-wrapper.jar` existed; Unix `gradlew` missing) | Missing Unix `gradlew` caused Linux/CI builds to fail at `chmod +x gradlew`; `.gitignore` was malformed; `.kotlin/errors/*.log` files were tracked in Git; `core-database` KSP argument `androidx.room` option failed when repository path contained whitespace (`Desktop Files`); `core-media` lacked test runner dependency; several subprojects lacked JUnit Platform test configuration. |
| GitHub Actions CI (`android_ci.yml`, `lint.yml`) | Broken | Failed before compile/lint due to missing `gradlew`, missing explicit minimal workflow permissions, missing concurrency cancellation, and missing test/lint/APK artifact uploads. |
| `core-common` (`FsxResult`, extensions) | Implemented | `FsxResult.getOrDefault` caused a `ClassCastException` at runtime due to unsafe variance/type usage; `ErrorCode` lacked domain codes for download/storage/rate-limit/URL validation/corrupt media failures. |
| `core-database` (`FsxDatabase`, DAOs, Entities) | Schema v1 without migrations | Used `fallbackToDestructiveMigration()` (would wipe user playlists, favorites, history, queue, and download records on any schema change); lacked durable MediaStore `volume_name`, `relative_path`, `is_available`, and download transfer metrics columns. |
| `core-scanner` (`MediaStoreScanner`) | Functional but destructive on rescan | Rescans blindly wiped and recreated song rows, risking orphaned playlist associations, lost favorites/counts, and broken IDs on renamed/unavailable storage; `SongRepositoryImpl.getAllFolders()` hardcoded zero track counts; lacked permission/unavailable-storage safeguards. |
| `feature-playlists` (`PlaylistViewModel`, `PlaylistsScreen`) | Partial / buggy mutations | Used continuous Room `Flow.collect` inside one-shot mutation methods (causing hangs/races), lacked atomic song replacement/reordering transactions and duplicate handling policies, lacked `BackHandler`/rename UX and had UTF-8 mojibake in UI text. |
| `core-media` & `feature-player` | Fragmented playback authority | `QueueManager` had out-of-bounds/empty index bugs (`0` instead of `-1`), `addNext` failed to update `originalQueue`, `PlaybackStateStore` did not save `originalQueue`/`playbackSpeed` or throttle writes; `FsxPlaybackService` restarted playback on shuffle and lacked structured `PlaybackException` recovery; `PlayerViewModel` blocked on synchronous `.get()`, polled position even while paused, and kept visualizer/loops running regardless of visibility; `ArtworkColorExtractor` had an unbounded `mutableMapOf` and Coil 2 `BitmapDrawable` cast that failed on Coil 3 `BitmapImage`. |
| `core-provider`, `provider-jamendo`, `provider-spotify-meta` | Partial / siloed | `ProviderModule` lived inside `provider-jamendo` and hardcoded only `listOf(jamendo)` without binding `SpotifyMetadataProvider`; lacked `ProviderRegistry`, availability/health/cooldown tracking, Spotify link/URI parser, track-matching normalization (remix/cover/live protection), and an optional disabled `SpotiDown` candidate boundary. |
| `DownloadManager`, `DownloadWorker`, `FsxStorageManager` | Prototype with reliability/security gaps | `DownloadWorker` leaked `HttpClient` instances per run, wrote DB progress per 8 KB chunk, hardcoded `.mp3` extensions without header inspection, lacked HTTPS/redirect/size/storage checks, lacked atomic MediaStore `IS_PENDING` publication for API 29+, and could retry permanent errors indefinitely. |
| Discovery / Import / Search UI & Performance | Main-thread IO & unconditional animations | `DiscoveryViewModel`/`ImportViewModel` ran temp-file cleanup and storage queries synchronously on the main thread; `SearchViewModel` filtered on `Main`; `HomeHero` ran an infinite `pulse` animation and `.blur()` regardless of playback or motion settings. |
| Stub Feature Modules (`equalizer`, `lyrics`, `statistics`, `tageditor`, `widget`, `settings`, `diagnostics`, `queue`) | Scaffolded placeholders | `build.gradle.kts` and minimal scaffolding present; full features scoped for Phases 1–6. |
| `legacy-reference/` (`main.py`, `index.html`, `gsap.js`) | Absent from workspace | Referenced conceptually in legacy comments as historical context; files are not present in the repository working tree. |

---

## 2. Licensing & Attribution Verification

- Original `GPL-3.0-or-later` headers, `LICENSE`, and `THIRD_PARTY_NOTICES.md` attributing `Renomerx (@renomerx)` and third-party open-source dependencies were inspected and preserved.
- `README.md` previously pointed to `https://github.com/renomerx/fsx`, claimed Target SDK 34, and listed stubbed Phase 1–6 features as completed; updated to `https://github.com/renomerx/FSX-Android`, SDK 35, and accurate status classifications.
