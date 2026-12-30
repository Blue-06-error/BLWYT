# BLWYT architecture

## Audit baseline

The desktop reference is Aeri 0.5.1, commit a5bff248e6b099e1e8a62af447431a650c0f5d40. It remains a separate GPL-3.0-only tree. The Android baseline is app.aeri.video 0.2, version code 2, minSdk 26. Existing users have SharedPreferences named video with classic, art, Saved and History. An upgrade must use the same signing certificate, avoid destructive database upgrades and make importing the old arrays idempotent.

### Desktop to Android design map

| Desktop files | What happens on desktop | Android decision |
|---|---|---|
| Cargo.toml, main.rs, ui/mod.rs, ui/actions.rs, ui/responses.rs | Startup initializes services and presets before the eframe window. A single application state dispatches actions and applies asynchronous responses. | A lifecycle-aware state owner exposes immutable results to Compose. Generation checks reject stale search, navigation and account results. No egui, winit, tray, wry or desktop plugins in the APK. |
| backend.rs, model.rs, cache.rs | Two Tokio workers serve requests. Requests carry a load, round or account epoch. Responses contain domain objects rather than raw renderers. Play requests are separate from browsing. | A shared Rust runtime, small typed Serde models, bounded responses and an explicit JNI boundary. Android calls blocking JNI work on an IO dispatcher. Never transport decoded video through JNI. |
| ytmapi.rs, ytm.rs, innertube.rs | The client builds context, locale, visitor state and endpoint errors. Music Home uses FEmusic_home, chips and music shelves. Playlists and filtered searches carry continuation tokens. Player resolution is separate. | Separate public YouTube WEB and Music WEB_REMIX parsing. Regular videos use videoRenderer, rich items and lockup models. Music uses musicResponsiveListItemRenderer and musicTwoRowItemRenderer. Keep endpoint choices and continuation matching in Rust. No protected player workarounds. |
| login.rs, vault.rs, webmusic.rs, ui/account.rs | A child-process webview returns session cookies. Desktop rotates them, selects an account/channel and partitions caches. The vault uses OS services with a file fallback. | Keep identity isolation and invalidation. Do not port cookie collection, rotation, page impersonation or file fallback. Android Google authorization is independent of guest requests. Access tokens belong only on official HTTPS API requests. |
| stream.rs, audio.rs, video.rs, ui/playback.rs, ui/resume.rs | Priority range reads, a decoder thread, lock-free audio status and audio-clocked CPU video. Old generations are retired. | Media3 owns buffers, timing, hardware codecs and playback sessions. Rust owns metadata and queue decisions. Use the existing extractor only for public playable sources and compatibility. |
| ui/ab_loop.rs, ui/queue.rs, ui/shuffle.rs, audio/eq.rs | A-B loops are per track, the queue spreads artists, and the equalizer interpolates biquad gains. | Keep per-track boundaries, port compatible algorithms, and use a Media3 PCM processor for EQ. |
| theme.rs, preset.rs, shader.rs, backdrop.rs, themes_site.rs, ui/theme_store.rs | Global palette and typography tokens, constrained JSON with defaults, blurred artwork, a separate OS backdrop, and separately installed marketplace themes. | One Compose theme scope for every native surface. Preserve original preset JSON and validate size, id and structure. Android glass and motion approximate desktop rendering. Windows backdrop methods are not portable. |
| history.rs, downloads.rs, downloads/moving.rs, ui/offline_playlists.rs, ui/settings_file.rs | SQLite history records listening, positions and finishes. Download maps link files to songs. Folder moves have recovery logic. | Store local history separately from credentials. Use Android document access and app storage for user-authorized files, without arbitrary filesystem paths or YouTube ripping. |
| jam.rs, ui/jam.rs, server/, lyrics.rs, ui/karaoke.rs, lyrics-server/ | Jam relays state and queue entries, never audio. Lyrics supports timed lines, words and per-song corrections. Some providers require server credentials. | Do not ship private service keys. Parse user-provided lyrics locally. Keep all optional network integrations separate from core playback. |

The original Android MainActivity mixes UI, thumbnail requests, search, state and VideoView playback. Feed parses six public Atom feeds, Tube is a NewPipeExtractor downloader and source adapter, and VideoLink validates share URLs. The baseline has neither Google login nor a local recommendation model. The six channels are a curated fallback, never an account feed. The original Windows packaging script invokes javac, D8, L8, aapt2 and apksigner manually. Gradle replaces that packaging path for Compose, transitive resources, bundles and JNI.

## Data boundaries

Guest InnerTube, OAuth Data API, public media lookup and optional integrations have separate lifetimes. Private account credentials never belong in public requests, crash text, share links, exported data or SQLite. Local history, imported data and account-derived lists must be labeled by source. A missing service, empty response or unavailable stream must produce a recoverable result. App-local recommendations never claim to be Google's home algorithm.

See FEATURE_PARITY.md for the implementation ledger and ACCOUNT_CAPABILITIES.md for authorization boundaries.

## Playback sources

[SmartTube's VideoLoaderController](https://github.com/yuliskov/SmartTube/blob/301b8a69c1556541991a5e4a5dc89c5f6fd56e1d/common/src/main/java/com/liskovsoft/smartyoutubetv2/common/app/models/playback/controllers/VideoLoaderController.java#L300-L319) distinguishes regular DASH playback from live playlists and direct formats. BLWYT keeps AndroidX Media3 and uses this distinction when ordering sources. It does not include SmartTube's custom player fork or SABR support.

[NewPipe's PlaybackResolver](https://github.com/TeamNewPipe/NewPipe/blob/06b03fd4f8df8d586a21b30e359d9353399c4333/app/src/main/java/org/schabi/newpipe/player/resolver/PlaybackResolver.java#L453-L474) can generate a DASH manifest from a progressive YouTube track and fall back to progressive playback. Its [VideoPlaybackResolver](https://github.com/TeamNewPipe/NewPipe/blob/06b03fd4f8df8d586a21b30e359d9353399c4333/app/src/main/java/org/schabi/newpipe/player/resolver/VideoPlaybackResolver.java#L106-L167) merges separate sources. BLWYT calls the manifest generator already bundled in NewPipeExtractor, parses the result on an IO worker, and uses Media3 to combine a compatible MP4 video track and M4A audio track. Each generated pair is a single resolution. The player can retry with a smaller pair if available.

The player alternates delivery types on failure. Setup errors advance to the next source just like asynchronous playback errors. The compatibility renderer remains available for runtime and decoder failures. Stream URLs stay out of the copied report.
