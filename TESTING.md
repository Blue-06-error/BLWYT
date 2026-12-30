# Testing ledger

## BLWYT 0.6.1

Eleven Android host tests passed with live tests enabled. Verified original English, Japanese dub, then English again on a video listing six dubs before English. Verified Hindi to English and back on a Hindi-original video. These checks validate metadata and source selection, not audible output on a physical tablet. A separate children's video returned UNPLAYABLE at lookup, so no native stream or audio tracks could be tested for that example.

## BLWYT 0.6.0

OriginalAudioTest verified Hindi by default, English on request and a switch back to the original Hindi track for 3qDnfdsjG70. This checks stream selection and pairing through the resolver. It does not listen to decoded sound on the tablet.

Nine Android host tests passed. The multilingual test resolved an English original with Arabic and Bangla dubs before it in the source list, then selected Hindi explicitly. Synthetic cases cover Hindi originals, English originals, publisher exclusions, and unrelated titles. No private account was queried. No physical tablet was attached.

Metadata-only checks found an upstream unavailable response for three public children's videos and a geographic restriction for a fourth. The external YouTube button is a fallback. Native playback for these samples remains unverified.

## BLWYT 0.5.2

Six Android host tests passed. The public Big Buck Bunny test used NewPipeExtractor and Media3 to build a merged DASH source, load video and audio initialization data and parse indexes containing 123 video chunks and 64 audio chunks. ExoPlayer prepared both track groups under Robolectric. Live playlist preference, malformed manifest fallback, HLS segment access, feed refresh and compatibility player setup were also checked. These results do not establish hardware decoding or rendering on the RMP2204.

## BLWYT 0.5.1

Host tests passed for 23 Rust cases, the JNI bridge and nine link checks. Robolectric verified switching players, attaching the compatibility TextureView, 720p selection limits, diagnostic redaction and feed rotation. Public requests returned 180 videos across six channels and 30 for a forced refresh of a single channel. The live HLS test fetched master and variant playlists and read segment bytes. This test does not exercise the RMP2204 hardware decoder. The reported Android 34 failure still needs device verification.

## BLWYT 0.5.0

The three Android host tests passed on Robolectric, including Home routing with and without Private mode, public channel uploads and a Media3 HLS playlist and segment check. The ARM64 debug package uses version code 7, label BLWYT, the prior signer and the configured local public client ID. APK SHA-256 is 7C6799C75958115484349CE4EC5BB4E28FC1999E8A1E9D358F1C1E0747C269E9.

23 Rust tests passed, including creator variety. The JNI test checked private candidate suppression, ranking after a Unicode search, and clearing the pool. Nine link tests passed. A separate live run of PicksTest without a Google account returned 21 related results, 21 ranked picks and 30 starter uploads. Counts depend on public availability.

Tablet check still needed. Install over 0.4.2, enable For you on Home, watch videos from different channels and return Home. Check that Subscriptions still loads the selected account, Private pauses For you, and switching Private off restores it.

## Tablet build 0.4.2

All three API 35 Robolectric tests passed with AERI_LIVE_TEST=1. LaunchTest used a 1024 × 768 dp landscape configuration and checked routing, column thresholds, and that the diagnostic excluded a private exception message. LiveStreamTest returned 36 uploads from six public channels through the Rust bridge. It also resolved the Blender Foundation test film and read the HLS master, a variant playlist and media bytes using Media3. StreamProbe separately reached both playlists and a segment with HTTP 200. The test did not sign in, use a private subscription list, render video or test the tablet's hardware codecs. Developer reports of successful login on 0.4.1 came from the user.

Run scripts/test-host.ps1 first to prepare the host library, then set the environment variable AERI_LIVE_TEST to 1 and run Gradle :app:testDebugUnitTest --rerun-tasks. The network tests skip when the variable is absent.

The signed 0.4.2 debug APK uses the previous fingerprint and public Web ID. Optimized APK and AAB packaging and release lint passed.

## Google sign-in build 0.4.1

Google Cloud confirmed the API, both OAuth clients, one Gmail test user and the read-only data scope. The ARM64 debug APK has the registered signer, app.aeri.video package and version code 5. Verified its packaged DEX includes the configured public Web ID. Verified that the build disables YouTube writes. Robolectric API 35 passed the launch test, including reading the configured ID and checking edit capability with a test identity. No device was connected for live Google consent or account requests. No private YouTube data was accessed.

## Account build 0.4

- Passed 22 Rust unit tests, including preserving the title-adjacent fields in a YouTube playlist rename request. This used an offline fixture. No playlist was changed on Google.
- Passed Java JNI checks and nine link tests. The API 35 Robolectric launch test passed with a dummy public ID in test code. It validates rejection of an invalid client ID, accepted client ID configuration remaining signed out, existing navigation, 12 presets, shuffle ordering and opening queue controls.
- Verified debug APK v2 signature and SHA-1 against the prior installation. ARM64 package app.aeri.video, version code 4, Android 8+.
- No Google credentials, Google consent or YouTube account responses were available. Device picker, Credential Manager, Play services, identity encryption and private reads/writes remain unverified. Test on a phone following Google-setup.html. Check the channel, subscription list, liked videos and playlists first. Cancel consent and confirm that a new identity is not stored. Test guest mode and account switching separately. Only perform writes you intend to make.

## Android 0.3 development build

| Check | Outcome |
|---|---|
| Rust locked host suite | 21 passed. Includes signal handling, storage, migration, import, parsing and DSP. |
| JVM JNI bridge | Passed with host DLL. Unicode, temporary SQLite, deletion, LRC and direct PCM buffers. |
| Java link parser | 9 passed. |
| Live Rust guest calls | 20 video results plus 20 on the next page, 25 Shorts, 20 channels, 20 playlists, 30 channel entries, 100 playlist entries, 30 Music results, 20 Music Home entries, 49 chart entries, 20 related items, 20 comments, 10 replies and 8 suggestions. Counts are snapshots. |
| Stream lookup | Host Java resolver reached a public Big Buck Bunny HLS manifest over HTTP 200. No Android decoder verification. |
| Android packaging | ARM64 debug APK verified by apksigner. Previous and new certificates match. R8, release vital lint, unsigned APK and AAB built. ARM64 ELF exports both JNI methods with 16 KiB segment alignment. x86_64 Rust library cross-compiled separately. |
| Robolectric | Android API 35 test passed. Created MainActivity, advanced the Compose frame clock, visited settings, themes, account, library and recent searches, switched through all 12 presets, opened playback options and queried the host Rust library. Test checks state and rendering exceptions. No pixel comparison or hardware decoding. The simulated OS logs a missing media_metrics service. |
| Device | Blocked. No ADB device. Emulator 37.4.5 and 34.2.16 exited during software boot on this Windows host. Virtualization settings were left unchanged. |
| OAuth | Blocked pending registered clients and consent. No personal data or account requests tested. |

## Reproduce

Run ./scripts/test-host.ps1 and optionally add -Live for public network checks. For Robolectric, build the host library first, then run ./gradlew.bat :app:testDebugUnitTest. The first run downloads an Android simulation runtime. The test uses a paused frame clock because automatic frame delivery can prevent the animated home screen from idling. Use the host library matching the JVM architecture.

Before distribution, test a same-certificate upgrade with sample bookmarks, first launch offline, search and next page, switching networks during playback, decoder failures, live streams, seeking, fullscreen, subtitles, rotation, gestures, PiP, Bluetooth, notifications, background transitions, account changes, theme contrast, document permissions, library backup and restore, TalkBack and large text. Check optimized builds separately.

## Android 0.2 baseline

Host Java tests exercised nine links, six channel feeds with 30 parsed entries, public search and public HLS manifest availability. The APK was signed locally. No device rendering or decoder claim is based on those checks.
