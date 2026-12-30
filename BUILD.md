# Rebuild from source

The local debug build looks for a public Web OAuth ID in .env.web-client-id at the project root. The aeriWebClientId Gradle property overrides it. The local file is ignored and omitted from the source archive. Keep client secrets out of the app. YouTube edits are disabled by default. Release builds override the bundled Web ID with an empty string. Account access requires registration of the release signing fingerprint and runtime account setup.

PowerShell 7 on 64-bit Windows. Use a JDK compatible with Gradle 9.4.1 (tested with Corretto 24), Android SDK platform 36, Build Tools 36.0.0 and NDK r28c (28.2.13676358), and stable Rust with a working host C toolchain. Standard Windows MSVC Rust needs the Visual Studio C++ build tools. Set JAVA_HOME and ANDROID_HOME, put Rust and Java on PATH and accept applicable SDK licenses.

From AeriVideo run

    rustup target add aarch64-linux-android x86_64-linux-android
    ./build-apk.ps1

The script builds the locked Rust library before Gradle and verifies the debug APK. The first build needs network access. Use -Offline after caching dependencies. scripts/setup/local.ps1 detects the optional development SDK cache in the parent workspace. The source ZIP excludes SDKs and all keys. To package a local emulator build use ./build-apk.ps1 -Abi x86_64. To include both use -Abi 'arm64-v8a','x86_64'. Direct Gradle builds require scripts/build-core.ps1 first and a matching -PaeriAbis property for non-default ABIs.

## Signing

Debug reuses build/debug.jks when present in the original workspace, otherwise Gradle uses its standard debug key. Preserve the original key outside the build folder. Updates require a matching certificate. Avoid uninstalling before exporting local data.

Run ./build-apk.ps1 -Release for debug plus an optimized release APK and App Bundle under app/build/outputs/apk/release and app/build/outputs/bundle/release. Release artifacts are unsigned unless AERI_SIGN_FILE (absolute path), AERI_SIGN_ALIAS, AERI_SIGN_STORE_PASSWORD and AERI_SIGN_KEY_PASSWORD are supplied in the environment. Keep these in a private build environment. Verify release signatures and register each applicable certificate before testing OAuth. Never distribute a debug signing key.

See ACCOUNT_CAPABILITIES.md for Google client registration. See TESTING.md for host and device checks.
