# BLWYT for Android

**[Download the 0.6.4 beta](https://github.com/Blue-06-error/BLWYT/releases/tag/v0.6.4-beta)** · [Website](https://blue-06-error.github.io/BLWYT/) · [Privacy policy](https://blue-06-error.github.io/BLWYT/privacy.html) · [Build from source](BUILD.md) · [Report an issue](https://github.com/Blue-06-error/BLWYT/issues)

BLWYT is an independent Android video client built with Kotlin, Compose, Media3 and Rust. Browse public videos, choose an audio track, switch themes and build a local library. The tablet layout adapts to the width of the window.

For Android 8 or later on ARM64, install **BLWYT-0.6.4-arm64.apk**. Install this APK over the previous signed beta. BLWYT checks for updates when you open the app. You can also use Settings → Check for updates. Swipe Home while a video plays to watch in picture-in-picture. Use guest mode to get started. Google sign-in is in production with read-only YouTube access. Google verification is incomplete and a 100-user authorization cap applies. Some videos, including some made for kids, may be unavailable.

## Playback

Choose a resolution under **Playback → Quality**. Available options depend on the video and your device.

Tap the video, then **Audio** beside the full-screen button. The two-letter code shows the selected language when available. Choose **Original audio** to return to the creator’s soundtrack. Switching between paired audio tracks reuses the current video’s in-memory metadata and seeks to the current position. Language availability varies by video.

If YouTube returns no playable stream, **Open in YouTube** is at the top of the error panel. This launches the installed YouTube app only when tapped. BLWYT cannot select a soundtrack for a video that returned no streams.

BLWYT is an experimental Android client for ARM64 devices running Android 8 or newer. Install the signed release APK for a fresh installation. The AAB is a distribution bundle. The release APK uses its own certificate and cannot replace a debug installation. Export your library before switching installations.

The release starts in guest mode. Account access requires separate Google OAuth registration for the signing certificate. The developer's Google client configuration is excluded. This project is independent of YouTube, Google and Aeri.

The player prefers the original soundtrack when identified. Tap **Audio** to choose an available language for the current video. The gear opens playback settings. You can use captions, skip to the next video, seek, change speed or switch to full screen. When YouTube provides no compatible stream, **Open in YouTube** requests playback in the installed YouTube app. Regional and account restrictions can still apply.

Discover and suggested videos exclude recognized NASA and BBC publishers. You can still search for them or access channels you explicitly follow.

Regular videos can now use separate audio and video tracks through native DASH playback. If no compatible pair is available, the player retains direct playlists and progressive streams. Live video keeps its playlist path. See [Playback sources](ARCHITECTURE.md#playback-sources) for the comparison with NewPipe and SmartTube.

Pull down to refresh a feed or tap the active Home, Music or Shorts tab again. Subscription refresh checks the next group of channels, cycling back after the final group. Newly returned results appear first. If no new results arrive, BLWYT rotates available videos. Playlist and library ordering is preserved.

After a playback runtime or decoder failure, BLWYT retries automatically with a compatibility player. It targets 720p, prefers software video decoding and pauses the custom equalizer for the session. If playback still fails, Copy error includes the stream attempts and relevant method names without media URLs.

The locally configured debug APK opens Google sign-in from Account. Choose the registered test account and review the request to view your YouTube account. Your subscriptions, liked videos and playlists appear under Account. This build has read-only YouTube access. Local ratings and saves stay on this device. The exported source intentionally excludes the local OAuth identifier.

A native Android video and music client built with Rust, Compose and Media3. This is an experimental development build. Android 8 or newer and ARM64 are required for the supplied APK. The desktop Aeri app stays separate.

## Getting started

Install the APK matching your existing signing certificate. Search for a video or paste a YouTube link. A tap opens the native player. Tap the settings gear for quality, tracks, sound, looping and timing. Minimize to keep browsing. The player accepts available public HLS, DASH, combined MP4 or WebM and paired progressive MP4/M4A. Availability varies by video, region and upstream changes. On failure, Copy error includes a stage, error type, tablet model and Android API level. It excludes media URLs, tokens and account details.

Tap **Home → For you → Confirm** to make local picks your Home. First use can start with public uploads. Search, watch, rate and follow channels locally to shape the order. Pull down to refresh public uploads. The app uses related results already returned during playback. This device shares activity across accounts. Private mode pauses For you. Settings lets you disable it or clear the recommendation pool separately.

Without For you, signed-in Home shows recent uploads in groups of eight subscribed channels. Guests see public channels. The [account guide](ACCOUNT_CAPABILITIES.md) explains why your YouTube Home ranking stays separate. Browse uses two columns at 600 dp and three at 900 dp of available width.

In Themes, try Aeri and Classic or one of ten Android variations. Pick an accent, appearance mode and font. JSON import supports a subset of desktop fields. Music offers public YouTube Music browsing. For synchronized lyrics, open a timed LRC file from player controls. Library includes saved items, history, playlists, local files and offline copies of media you select. The Downloads section accepts files you are permitted to copy from Android document providers.

## Project guide

- [Build](BUILD.md) and [testing](TESTING.md)
- [Architecture](ARCHITECTURE.md), [development](DEVELOPMENT.md) and [changes](CHANGELOG.md)
- [Feature parity](FEATURE_PARITY.md), [limitations](KNOWN_ISSUES.md) and [measurements](PERFORMANCE.md)
- [Security and privacy](SECURITY.md)

## Credits

GPL-3.0-only. Adapted Rust code and bundled themes from [Aeri](https://github.com/grapedjuice/aeri). Independent of Google, YouTube and Aeri. See LICENSE and app/src/main/assets for Figtree and NewPipe licenses. [NewPipeExtractor v0.27.2](https://github.com/TeamNewPipe/NewPipeExtractor/releases/tag/v0.27.2) via JitPack, with desktop Rhino scripting adapter omitted. See compat/extractor.pom. TeamNewPipe nanojson, jsoup, jsr305, protobuf-javalite and Mozilla Rhino are in app/libs. Gradle resolves Kotlin and Android libraries. Cargo.lock pins Rust dependencies.
