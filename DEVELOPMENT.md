# Development log

## 0.4.1 OAuth test deployment

Registered the Android package with the existing debug signing fingerprint. Created the associated Web client in the same Google project and stored only its public ID in the local build setting. The external testing audience contains the selected account. The consent screen declares youtube.readonly. Editing controls and authorization are gated together by the build configuration.

## 0.4 account access

AccountSetup reads the installed certificate, links to Cloud Console and accepts a public Web client ID without rebuilding. Accounts handles the Android chooser or Credential Manager, then performs a separate Play services authorization. Selecting an identity resets navigation so prior account pages do not remain in the back stack. The library and playback queue are device-wide. Subscription uploads now carry a channel offset and Google continuation token to move beyond the first 50 subscriptions. Playlist renaming fetches current metadata to preserve descriptions and localizations.

## 0.3 implementation

The desktop source remains unchanged. Android code lives under app/src/main/java/app/aeri/video. Studio coordinates navigation, imports and requests. MainActivity, Preferences, Watch and Dialogs consume a single Look. Accounts handles platform authorization. Playback owns Media3 with a shared media session and direct-buffer Rust EQ. Feed and Tube retain the public RSS and stream paths from the Java app. The new Rust core owns discovery, suggestions, account calls, local ranking, library persistence and JSON validation.

The desktop EQ is reused. Guest renderer families and Kotlin bindings have separate tests. Start future changes with the host suite and rebuild both native targets before packaging. Check account-scoped operations separately from public responses.

## 2026-12-29 · Audit

Reviewed desktop startup, Rust transport, session and vault, player, queue, history, audio, downloads, themes, library, integrations and UI. Mapped Android 0.2 behavior and existing identifiers. See ARCHITECTURE.md. Preserve the existing app ID, SDK floor and data. Validate each layer independently, starting with host tests and a debug APK. The aeri tree is read-only for this project.
