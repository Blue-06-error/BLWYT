# Changes

## 0.6.5 · Shorts and floating video

- Open Shorts to watch looping clips. Swipe vertically to change clips, tap to pause, or tap the Shorts tab again to refresh.
- Minimize a video with the down arrow and drag the floating player while browsing. Tap to expand, pause, or close it. Android picture-in-picture still works on Home.

## 0.6.4 · Automatic update checks

- The signed app checks GitHub when it opens or returns from the background. A new release prompts you to update now or wait until the next open.
- The popup waits until you leave the player and playback stops. You can still use Settings → Check for updates.

## 0.6.3 · Picture-in-picture and updates

- Skip empty audio buffers in the equalizer to prevent a playback error on some devices.
- Leave a playing video with the Android Home gesture to keep watching in a floating window. Disable this under Settings → Picture-in-picture on Home. Paused and audio-only playback do not open a window.
- In Settings, select Check for updates. Signed GitHub builds can download a newer ARM64 release or beta, check the checksum, package, version and signing certificate, then open Android's installer. Android may ask you to allow installs from BLWYT. Debug builds only check availability.

## 0.6.2 · Video quality

- Choose available resolutions in Playback → Quality. Automatic selection prefers up to 1080p for paired video and audio. Higher resolutions require a compatible stream and decoder.
- Keep playback position, pause state and soundtrack when changing resolution. Compatibility mode still targets a maximum of 720p.
- Use Sign in with Google from Account on the GitHub build. Access depends on the Google project's audience and consent settings.

## 0.6.1 · Audio selection

- Show the selected language code and the name of the original language when supplied by YouTube.
- Retain alternate audio metadata for the current video. Select paired audio before fallback playlists that might choose a dub.
- Put Open in YouTube first when a stream is unavailable. The external app may have different availability.


## 0.6.0 · Soundtracks and player controls

- Prefer tracks identified as original, support explicit language selection and resume from the current position after switching.
- Replace the player button strip with centered playback controls, a seek bar and a settings sheet. Show clearer availability errors and an explicit YouTube app fallback.
- Remove NASA and BBC Earth from starter channels. Filter recognized BBC and NASA publishers from suggestions, including previously cached local picks.
- Use a separate signing identity for distribution and exclude the personal debug Google client from release builds.

## 0.5.2 · Native DASH playback

- Added generated DASH playback for eligible on-demand videos, with an additional lower-resolution pair when available.
- Kept live playlists, combined streams and progressive pairs available. A bad manifest or a failed source setup no longer ends the entire attempt.

## 0.5.1 · Playback and refresh

- Added a one-time Media3 compatibility switch for runtime checks, decoder failures and audio output failures. Uses synchronous codec operation, a TextureView and the standard audio sink.
- Raised public uploads from six to up to 30 per channel. Refresh replaces cached results, advances through subscription groups, and favors new IDs and videos previously below the top six.
- Added another page of results when refresh returns the same items on supported paginated feeds. Retained the existing rows on feed request errors.

## 0.5.0 · BLWYT

- Renamed the Android app and backup exports. Retained the Android application ID and existing sign-in configuration for upgrades.
- Added opt-in For you as Home for guests and signed-in viewers. Local ranking now includes related videos loaded during playback. Private mode suspends this feed.
- Improved creator variety when many videos from one channel rank highly. Subscriptions and Discover remain separate tabs.

## 0.4.2 · Tablet and playback

- Home selects the active account’s subscription uploads on launch, sign-in and account changes. The guest collection is available from Discover.
- Added a responsive one-, two- or three-column browse grid. Comments and replies remain single-column.
- Added explicit stream types, decoder fallback, a lower-resolution retry for decoder errors, and alternative public sources. Optional metadata failures no longer invalidate the manifest. Playback errors now show a stage and a copyable diagnostic.

## 0.4.1 · Google test build

- Added a local Web client ID build setting and direct Google sign-in. The source archive omits the project-specific setting.
- Disabled YouTube write actions by default in the UI and authorization layer. Local library actions remain available.

## 0.4 · Account setup

- Added a device Google account picker and in-app Web client ID setup with the installed signing fingerprint. Confirm YouTube authorization before persisting a new identity.
- Added subscription pagination across channel groups, playlist rename and more pages of playlist destinations.
- Added JSON export for individual local playlists, play next, queue editing and creator-aware shuffle.

## 0.3 · development

- Documented the desktop architecture and Android baseline, including account-access limits.
- Migrated to Gradle, Kotlin, Compose, Media3 and a Rust JNI library. Added public search, pagination, browsing, comments, Music, Shorts and player controls.
- Added local SQLite migration, activity ranking, Takeout, offline document copies, JSON backups, account configuration and global themes.

## 0.2

- Native Java search, VideoView playback, local saved and history, shared links and two theme presets.

## 0.1

- Initial Android prototype.
