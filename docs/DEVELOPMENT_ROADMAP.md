# FSX-Android Development Roadmap & Performance Benchmarking Strategy

## 1. Phased Roadmap

- **Phase 0 — Foundation Recovery & Native Architecture Hardening (Current)**
  - Repair Gradle wrapper, KSP/Room schema configuration, JUnit 5, and GitHub Actions CI.
  - Non-destructive Room v1 -> v2 -> v3 migrations, incremental MediaStore reconciliation, atomic playlists.
  - Authoritative Media3 `FsxPlaybackService` + lifecycle-safe `PlayerViewModel` and visualizer gating.
  - Typed `ProviderRegistry`, `TrackMatcher`, Spotify link identification, optional Jamendo, disabled SpotiDown boundary, hardened `DownloadWorker` (`IS_PENDING`, MIME/container validation, retries).
  - Security config (`cleartextTrafficPermitted="false"`), OLED/emerald design tokens, initial unit test suite.
- **Phase 1 — Advanced Native Playback & Music Library**
  - Expanded folder/genre browsing, album/artist detail screens, tag-based library filters, smart playlists, gapless/crossfade/playback speed wiring in UI.
- **Phase 2 — Universal Discovery, Provider Integration & Advanced Downloads**
  - Full Discovery UI (album/playlist inspection, batch download queues, destination/quality selectors, download notifications, authorized provider onboarding).
- **Phase 3 — Premium FSX UI/UX Redesign**
  - Immersive glassmorphic mini-player & full player transitions, adaptive tablet/foldable layouts, customizable home sections.
- **Phase 4 — Audiophile Features**
  - 10-band parametric EQ, ReplayGain scanner/applier, hi-res output diagnostics (`feature-diagnostics`, `feature-equalizer`), smooth FFT spectrum modes.
- **Phase 5 — Intelligent Music Management**
  - Synchronized LRC lyrics viewer (`feature-lyrics` + LRCLIB), embedded metadata/cover art tag editor (`feature-tageditor`), listening statistics (`feature-statistics`).
- **Phase 6 — Android Ecosystem Integration**
  - Home screen Glance widgets (`feature-widget`), Android Auto media browser tree, external `ACTION_VIEW` deep playback routing, backup/restore export.
- **Phase 7 — Stable Public Release**
  - Signed release pipeline, baseline profiles, Macrobenchmark CI verification, full accessibility & localization audit.

---

## 2. Performance Benchmarking Strategy (For Device Validation)

No synthetic or fabricated benchmark numbers are reported from host-only builds; when running on target physical devices (both low-end 2–3 GB RAM Android 8–10 handsets and flagship Android 14–15 devices), evaluate:

1. **Cold Start & Initial Frame**: Measure `am start -W` and Macrobenchmark `StartupTimingMetric` across empty and 10,000-track libraries; confirm `DiscoveryViewModel`/`ImportViewModel` perform zero main-thread disk I/O at startup.
2. **Large Library Rescan & Room Migration**: Benchmark `MediaStoreScanner.scanSync()` incremental upsert time on 5,000+ audio files and verify non-destructive `MigrationTestHelper` v1 -> v3 execution preserves all playlist rows.
3. **Scrolling & Recomposition**: Profile `LazyColumn` scroll jank (`FrameTimingMetric` P50/P95/P99) using stable MediaStore song keys and inspect Compose compiler metrics.
4. **Memory, Bitmap & Artwork Cache**: Verify `ArtworkColorExtractor` `LruCache(64)` bounded heap footprint and LeakCanary zero retained `Activity`/`MediaController` leaks during repeated full-player open/close cycles.
5. **Idle GPU & Battery Drain**: Verify `HomeHero` pulse animation and `VisualizerEngine` FFT loop stop completely when paused, backgrounded, minimized, or when `lowPowerRendering`/`reducedMotion` is enabled.
6. **Extended Background Playback & Download Resiliency**: Run 2-hour background playback soak test with Bluetooth disconnect/audio focus interruptions + queued multi-track WorkManager downloads under intermittent connectivity.
