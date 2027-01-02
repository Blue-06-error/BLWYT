<p align="center">
  <img src="docs/blwyt.svg" width="100%" alt="BLWYT — Video, Shorts and music for Android">
</p>

<p align="center">
  <strong><a href="https://github.com/Blue-06-error/BLWYT/releases/download/v0.6.5-beta/BLWYT-0.6.5-arm64.apk">Download APK · 0.6.5 Beta</a></strong>
  &nbsp; · &nbsp; Android 8+ &nbsp; · &nbsp; ARM64 &nbsp; · &nbsp; GPL-3.0
</p>

<p align="center">
  <a href="https://github.com/Blue-06-error/BLWYT/releases/tag/v0.6.5-beta">Release notes &amp; checksums</a> &nbsp; / &nbsp;
  <a href="https://blue-06-error.github.io/BLWYT/">Website</a> &nbsp; / &nbsp;
  <a href="https://blue-06-error.github.io/BLWYT/privacy.html">Privacy</a> &nbsp; / &nbsp;
  <a href="https://github.com/Blue-06-error/BLWYT/issues">Report an issue</a>
</p>

**BLWYT** is an independent, native Android client for YouTube and YouTube Music. Search or paste a link, choose the original soundtrack and keep watching in a floating window while you browse. You can start as a guest.

## New in 0.6.5

| Swipe through Shorts | Keep watching while you browse |
| --- | --- |
| Open **Shorts** and swipe up or down to change clips. Tap to pause or resume. Each clip loops, and the feed loads more as you scroll. | Tap the **down arrow** to minimize a video inside BLWYT. Drag it out of the way, tap to expand, or use the pause and close controls. Swipe Home to switch to Android picture-in-picture. |

## Get started

1. **Install** [BLWYT-0.6.5-arm64.apk](https://github.com/Blue-06-error/BLWYT/releases/download/v0.6.5-beta/BLWYT-0.6.5-arm64.apk) on an ARM64 phone or tablet running Android 8 or newer. If Android asks, allow installation from the app you used to download the APK.
2. **Find a video.** Search, paste a YouTube link, or open **Music** or **Shorts**. On tablets, the feed adjusts to two or three columns as space allows.
3. **Make it yours.** Open **Themes** to choose a preset, accent and font. Save videos and playlists in **Library**.

**Already using BLWYT?** Open the signed 0.6.4 app and choose **Update now**, or use **Settings → Check for updates** on 0.6.3 or later. BLWYT verifies the APK checksum and signing certificate before Android asks you to install. Choose **Later** to wait until the next launch.

<details>
<summary><strong>Older versions, debug builds and installation files</strong></summary>

Install the signed APK over an earlier signed GitHub beta to keep your data. Debug builds use a different signing key. Export your library before switching builds. The AAB is for distribution tools. For manual verification, compare the APK's SHA-256 digest with `SHA256SUMS.txt` on the [release page](https://github.com/Blue-06-error/BLWYT/releases/tag/v0.6.5-beta).

</details>

## Player guide

| To… | Use… |
| --- | --- |
| Hear the creator’s soundtrack | Tap the video, then **Audio → Original audio**. Other languages appear when available. |
| Change resolution | Open **Playback → Quality**. The available streams and device decoder determine the options. |
| Adjust playback | Open the gear for speed, sound, looping and timing. Use the captions button for subtitles. |
| Follow lyrics | Open a timed LRC file from the player controls. |
| Refresh a feed | Pull down or tap the active **Home**, **Music** or **Shorts** tab again. |

## Your feed and account

**Guest mode** lets you browse public videos and keep history, saved items and playlists on your device. To personalize Home, choose **Home → For you → Confirm**. BLWYT ranks suggestions locally using activity shared across accounts on that device. Private mode pauses these recommendations.

**Google sign-in** is optional. Read-only access lets you view subscriptions, liked videos and playlists. Ratings and saves inside BLWYT stay local. With **For you** off, signed-in Home shows recent subscription uploads. Refresh to cycle through groups of subscribed channels. YouTube’s personalized Home ranking is separate.

> [!NOTE]
> Google verification is incomplete. Google may show a warning or limit new sign-ins. Guest mode remains available. See the [privacy policy](https://blue-06-error.github.io/BLWYT/privacy.html) and [account guide](ACCOUNT_CAPABILITIES.md).

<details>
<summary><strong>Why is a video, channel or quality option missing?</strong></summary>

- Some videos, including some made for kids, may have no playable stream. Region and account restrictions can also affect availability. Use **Open in YouTube** on the error panel to try the installed YouTube app.
- After a decoder failure, the compatibility player targets 720p, prefers software decoding and pauses the custom equalizer for that session.
- Discover and suggestions filter recognized NASA and BBC publishers. You can still search for those channels or follow them directly.
- To [report a problem](https://github.com/Blue-06-error/BLWYT/issues), include the app version, device model and **Copy error** output. Review it before posting. Issues are public.

</details>

## Build and contribute

BLWYT uses **Kotlin** and **Jetpack Compose** for the interface, **Media3** for playback and **Rust** for the native core. The public source excludes the developer’s local OAuth configuration. Self-built versions need their own Google registration for sign-in.

- [Build from source](BUILD.md) · [Development](DEVELOPMENT.md) · [Testing](TESTING.md)
- [Architecture](ARCHITECTURE.md) · [Playback sources](ARCHITECTURE.md#playback-sources) · [Performance](PERFORMANCE.md)
- [Changelog](CHANGELOG.md) · [Known issues](KNOWN_ISSUES.md) · [Feature parity](FEATURE_PARITY.md) · [Security](SECURITY.md)

## Credits and license

Licensed under [GPL-3.0-only](LICENSE). BLWYT is independent of Google, YouTube and [Aeri](https://github.com/grapedjuice/aeri). It adapts Rust code and themes from Aeri and uses [NewPipeExtractor 0.27.2](https://github.com/TeamNewPipe/NewPipeExtractor/releases/tag/v0.27.2) with the desktop Rhino adapter omitted.

See [bundled licenses](app/src/main/assets), [Android libraries](app/libs), [extractor dependencies](compat/extractor.pom) and [Rust dependencies](core/Cargo.lock).
