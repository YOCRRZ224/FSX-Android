# FSX-Android Provider Architecture & SpotiDown Compatibility Assessment

## 1. Universal Provider Design (`:core:core-provider`)

FSX decouples discovery, metadata enrichment, link resolution, and audio retrieval behind typed provider contracts instead of binding screens or downloaders to Jamendo or any single external service:

- **`MusicProvider` & `AudioSourceProvider`**: Declares explicit `ProviderCapabilities` (`SEARCH_TRACKS`, `SEARCH_ALBUMS`, `SEARCH_ARTISTS`, `LINK_RESOLUTION`, `STREAM`, `DOWNLOAD`, `METADATA_ENRICHMENT`, `ISRC_LOOKUP`), runtime `ProviderAvailability` (`Available`, `Unconfigured`, `Disabled`, `FeatureFlaggedOff`, `RateLimited`, `Unavailable`), and structured `resolveIdentifier(ExternalTrackIdentifier)`.
- **`ProviderRegistry`**: Central coordinator wired via Hilt `@IntoSet` across provider modules (`app/di/ProviderRegistryModule.kt`), managing configurable priority ordering, per-provider enable/disable toggles, transient cooldown/rate-limit backoff, and capability-based filtering.
- **`CompositeTrackResolver` & `SpotifyLinkParser`**: Automatically detects `open.spotify.com/(intl-../)?(track|album|playlist)/...`, `spotify:track:...`, ISRC identifiers, and free-text song/artist queries; isolates per-provider errors so one unreachable service never breaks discovery or local playback.
- **`TrackMatcher`**: Normalizes Unicode diacritics, removes YouTube/video noise tags (`(Official Audio)`, `(Official Video)`), matches exact ISRCs first (`MatchConfidence.EXACT_ISRC`), compares normalized title/artist/duration/album tokens, and penalizes mismatches involving alternate versions (`remix`, `live`, `cover`, `acoustic`, `instrumental`, `karaoke`, `sped up`, `slowed`, `nightcore`) so verified matches are clearly separated from `CANDIDATE_UNCERTAIN` or `REJECTED` candidates.

---

## 2. Current Provider Capability Matrix

| Provider | Search | Link Resolution | Stream | Download | Authorization Model | Current Phase 0 Status |
| --- | --- | --- | --- | --- | --- | --- |
| **Spotify (`provider-spotify-meta`)** | Conditional (with token) | **Yes** (`open.spotify.com/track/...`, `spotify:track:...`) | No (ToS) | No (ToS) | Public `oEmbed` (zero secrets) for track links; optional PKCE/token broker for Web API search & ISRC. | **Active (Metadata Only)** |
| **Jamendo (`provider-jamendo`)** | **Yes** | Via query matching | **Yes** (HTTPS) | **Yes** (`audiodownload_allowed == 1`) | Free Jamendo API v3 `client_id`, Creative Commons license + mandatory attribution. | **Active (Optional Provider)** |
| **SpotiDown (`SpotiDownCandidateProvider`)** | No | Intended boundary | No | Conditional (Authorized gateway only) | Disabled behind `SPOTIDOWN_CANDIDATE` feature flag (`enabled = false`) and `SpotiDownGateway`. | **Disabled Candidate Boundary** |
| **Local SAF / MediaStore Import** | Local `FsxSearchEngine` | Local file import | Offline playback | N/A | Device media permission / user document picker. | **Active (Offline-First)** |

---

## 3. SpotiDown Legacy Functionality & Compatibility Assessment

### Documented Historical Context
Legacy FSX desktop/web prototypes (originally paired with `main.py`, `index.html`, and `gsap.js`, which are **not** present in this Android repository) accepted a Spotify track URL, identified track metadata/artwork, resolved an audio transfer URL via `spotidown.app`, reported download progress/speed/ETA, saved the audio file locally, and played it immediately.

### Independent Technical & Legal Assessment
1. **No Public Official API Contract**: `spotidown.app` operates as a public consumer website with undocumented/volatile endpoints rather than an official versioned public developer API with SLA or explicit third-party native app redistribution terms.
2. **Anti-Bot / Access Control Restrictions**: Scraping website HTML/endpoints or automating browser tokens/CAPTCHAs violates platform robustness and security policies and causes brittle client failures whenever upstream markup changes.
3. **Architecture Decision in Phase 0**:
   - Retains `ProviderType.SPOTIDOWN` and `SpotiDownCandidateProvider` explicitly in `:core:core-provider` as a clean optional adapter behind `SpotiDownCandidateConfig(enabled = false)` + `SpotiDownGateway`.
   - Remains **disabled by default** (`FeatureFlaggedOff`) until/unless an authorized HTTPS service endpoint/contract is explicitly configured.
   - Validated in Phase 0 via unit tests using mock `SpotiDownGateway` responses, verifying HTTPS enforcement and graceful fallback (`ErrorCode.PROVIDER_UNAVAILABLE`) when disabled.
