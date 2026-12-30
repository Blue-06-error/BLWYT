# Known issues

- Some children's videos return no playable formats from YouTube. The YouTube app fallback requires that app to be installed. Region restrictions still apply.
- The distributor's release certificate is separate from the local debug certificate. The distribution build excludes the private testing project's Web client ID. Use guest mode or configure an independently registered OAuth project.
- Publisher filtering uses known channel IDs and available publisher names. Missing or renamed channel metadata can limit coverage.

- This is an experimental Android build. No phone was available and two software emulator versions failed to boot. Verify real decoding, data migration, gestures, background services, PiP and media controls before distribution.
- Signed release distribution needs your own certificate, account setup and provider review. The debug key is intentionally excluded from source.
- Video resolution and captions depend on available streams and device decoders. Separate tracks require compatible public progressive MP4 video and M4A audio URLs. Optional Rhino JavaBean conversion uses desktop-only classes and is excluded from R8 diagnostics. Verify the optimized resolver on device.
- The user confirmed Google sign-in on the prior build and reported a generic playback failure on a tablet. The specific device failure has not been reproduced. Use Copy error in BLWYT if it recurs. For you is device-local and opt-in. Otherwise signed-in Home is a subscription feed, sorted within each fetched channel group. It cannot reproduce YouTube's private ranking.
- Aeri desktop JSON support is partial. Shader effects, layout fields and system surfaces differ. Community responses may be incompatible.
- Takeout import accepts individual supported JSON or CSV files up to 20 MB. No ZIP, HTML or full-library synchronization. Local data is shared among identities. Backups exclude offline media. Offline copies run while the activity is alive.
- See FEATURE_PARITY.md for remaining social, audio, accessibility and localization work.

- The configured debug APK is restricted to the OAuth test audience. Other signing certificates need independent registration. The public API does not reproduce the YouTube Home feed. See ACCOUNT_CAPABILITIES.md.
- Public InnerTube and extractor compatibility can change without notice. Some videos are unavailable. No browser, credential extraction or access-control bypass is used as a fallback.
- Desktop parity is tracked feature by feature in FEATURE_PARITY.md. A build or host test is not a device playback test.
