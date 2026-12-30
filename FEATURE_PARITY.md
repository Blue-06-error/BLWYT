# Feature parity against Aeri desktop 0.5.1

Tested means the specific host checks in TESTING.md passed. Implemented means code built, with Android behavior awaiting device testing. Grouped partial items are marked In progress.

| Area | Status | Evidence and remaining work |
|---|---|---|
| Rust, JNI, Tokio and SQLite | Tested | Host library, SQLite operations, Unicode, DSP and real network calls. Both Android ABIs compiled. |
| Video and Music search, suggestions, continuations | Tested | Public responses, including a second video page. |
| Channels, playlists, Shorts, watch-next, comments, replies | Tested | Live page parsing. Rendering and gestures need a device. |
| Home, Explore, public charts | In progress | Opt-in For you with public related candidates, signed-in subscription uploads, guest public channels, fixed topic shortcuts, discovery search and Music charts. No Google-ranked Home or dynamic topics. |
| Native browsing and library | Implemented | Pull refresh, continuation loading, filter chips, voice intent, local subscriptions, uploads, local playlists and ratings. |
| Channel and Shorts UI | In progress | Channel tabs, avatar, loaded-item filter, vertical swipe and loop. Banner, complete sorting, continuous preload and personalized Shorts remain. |
| Google identities, profile, switching, token refresh | In progress | Android and Web clients registered in Testing. Credential Manager, device picker, Play authorization and Keystore implemented. Needs device consent and testing. No brand-channel selector. |
| Account subscriptions, playlists, ratings, comments | Blocked | API reads and actions including rename wired. No private response or write tested. Playlist reordering remains. |
| Personal Home, Google activity history, Watch Later, personal mixes | Unsupported | See ACCOUNT_CAPABILITIES.md. Local lists remain separate. |
| Migration, private mode, ranking and Takeout | Tested | Host tests include legacy lists, private recording, backup restore, ranking and parser fixtures. Actual personal exports untested. |
| Media3 video playback | In progress | Public HLS, DASH, MP4, WebM and compatible paired streams. HLS parsed and media bytes read in simulation. Device decoding, ABR, available resolution, FPS, HDR, audio and captions depend on media and hardware. |
| Player controls | Implemented | Seek, double tap, vertical volume and brightness, zoom, lock, full screen, landscape, PiP, sleep timer, A-B loop, chapters, resume. |
| Queue, shuffle, radio and autoplay | In progress | Manual queue, play next, remove, jump, shuffle, creator spacing, repeat, related autoplay. Radio and drag reorder remain. |
| System playback | Implemented | MediaSessionService, opt-in background playback, mini-player, audio-only. Bluetooth and lock screen need device verification. |
| SponsorBlock | Implemented | Optional categories, prefix requests and duration check. No seek previews. |
| Aeri preset and theme engine | In progress | Original and Classic assets, ten Android adaptations, live Material palette, JSON validation, theme picker, marketplace request, bundled and system fonts. No desktop shader parity, arbitrary font import or runtime-themed OS splash. |
| Glass, motion, artwork | In progress | Translucency, animated gradient, sampled thumbnail colors, rotating record, Android 12+ blur, motion and power controls. No audio visualizer. |
| Music Mode | In progress | Public Music home, search, collections, charts, local playlists and shared player. No private YouTube Music library. |
| Lyrics and karaoke | In progress | Imported LRC, timed words, offsets. No automatic retrieval, translation or romanization. |
| Equalizer and sound | In progress | Desktop Rust 10-band EQ and presets on PCM16, pitch, speed and skip silence. No normalization, per-song profiles, crossfade, gapless guarantee or reverb. |
| Recognition, vocal separation and AI models | Not started | Desktop capture and optional workers need Android implementations. |
| Offline and local playback | In progress | Document picker, persistent local URIs and private copies with deletion. No YouTube downloader or background download manager. |
| Cache, backup, playlist transfer | In progress | Clear cache, library and playlist JSON export and merge, CSV imports. No Spotify transfer, undo or folder relocation. |
| Jam, Aeri Link, remote, synchronized listening | Not started | No group transport or remote control. |
| Last.fm, ListenBrainz, Discord, Chromecast, network speakers | Not started | No third-party credentials or remote output integrations. |
| Statistics, history insights, recap and share cards | Not started | Local listening signals available. |
| Localization and accessibility | In progress | Native controls and labels, English UI. TalkBack, RTL, keyboard and large text need testing. |
| Share sheet, deep links | Implemented | SEND and HTTPS intents. Android may route unverified links elsewhere. |
| Automatic updates | Not started | No release channel configured. |
| Desktop shell features | Unsupported | Window chrome, Mica, tray, global hotkeys, taskbar, Wayland pinning, MPRIS, dev overlay and desktop startup. |
| Packaging and profiling | In progress | See PERFORMANCE.md for measured results. |
