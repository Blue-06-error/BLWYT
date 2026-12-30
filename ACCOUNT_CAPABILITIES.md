# Google and YouTube account capabilities

## Public beta 0.6.1

Use guest mode for this release. No shared public Google login is configured. To use your own OAuth registration, follow the setup guide below. Never publish credentials or paste tokens into the app.

## Local development builds

The Android name changed to BLWYT. The Google consent screen can still show Aeri Video. Package ID and signing identity remain unchanged for the local update.

Open Account → Sign in with Google and choose the invited Gmail address. Review the read-only YouTube consent prompt. Check your channel, subscriptions and liked videos. If the Credential Manager prompt fails, retry through Connect YouTube account. The registered project is in Testing. No password or client secret belongs in BLWYT.

Google Cloud setup was completed for the local debug certificate. The Android and Web clients were created, the test user was listed, and YouTube read-only access was saved. This does not verify an actual Android sign-in. The exported source is unconfigured by design.

## Register a separate build

Use a phone with Google Play services and a Google account added in Android Settings. No APK rebuild is required. BLWYT can open the appropriate Cloud Console pages from Account → Account setup. Register the application once using the same project for each step.

1. In [Google Cloud Console](https://console.cloud.google.com/) create or select your project and enable YouTube Data API v3. Configure the OAuth audience, consent details and authorized test accounts. Request youtube.readonly for reads and youtube.force-ssl for writes. Production use may require verification.
2. Register an Android OAuth client for app.aeri.video and the signing certificate SHA-1. Use apksigner verify --print-certs on your APK. The signed 0.6.1 beta APK has SHA-1 0C:D2:67:10:3D:D7:81:B4:4A:6A:8E:97:DA:0F:62:16:9D:09:DC:AB. A fresh checkout normally signs with a different certificate. Register the Play app signing certificate for Play distribution.
3. Set the app name and support email in [Branding](https://console.cloud.google.com/auth/branding). For personal Gmail accounts select External and add your Google email under [Audience → Test users](https://console.cloud.google.com/auth/audience). In [Data Access](https://console.cloud.google.com/auth/scopes) add the YouTube read-only scope. For edits also configure youtube.force-ssl. Keep the app in testing for personal development.
4. In [Clients](https://console.cloud.google.com/auth/clients) create a Web application client for Credential Manager. Leave origins and redirect URIs empty. Copy its public ID ending in .apps.googleusercontent.com into Account → Account setup → Set public Web client ID. Do not paste the secret, a token, an API key or the Android client ID. Use a project you trust.
5. Tap Sign in with Google, choose your test account, then review YouTube access. Alternatively try Connect YouTube account for the Android account picker and Play services authorization. This second path does not require entering a Web ID. Both paths need Android registration. BLWYT queries channels.list before remembering a new account. Verify the returned channel and open subscriptions or liked videos before attempting any edits. Reads retry once on an expired token. Writes request additional consent. Guest mode and removing the identity are local actions. Revoke grants separately through [Google connections](https://myaccount.google.com/connections).

If building from source you can preconfigure the public ID using the Gradle property aeriWebClientId or environment variable ORG_GRADLE_PROJECT_aeriWebClientId. Always register the certificate actually installed, shown in Account setup.

### Troubleshooting

- Developer error 10 or 12500 — compare the installed fingerprint and package with the Android OAuth registration. Confirm both client types are in the same project.
- Access blocked — confirm your email is a test user, the API is enabled and the requested scopes are allowed. Managed accounts may have additional restrictions.
- HTTP 403 — check consent, YouTube Data API v3 activation and quota for this project. Do not grant permissions to unfamiliar projects.
- Empty profile — check that the selected email has a YouTube channel. No brand-channel selection is implemented.

The local debug build embeds the public Web client ID. No private reads or writes were tested. Code for ratings, subscription changes, playlist editing and posting remains disabled in this build. Quotas, account choice and server validation still require real tests.

## Evidence boundary

No Google account has been authenticated or queried during development. No private data is available as a fixture. A successful public HTTP response, mock response or compiled Google library is **not** a successful user sign-in. A registered OAuth Android client matching the app package and signing certificate, consent, Google Play services and an eligible account are needed. Never send passwords, cookies or tokens to the developer.

## What the desktop client does

Aeri login.rs obtains web session cookies in a child webview. webmusic.rs stores login identity, user/channel and visitor state. vault.rs stores credentials, ytmapi.rs builds signed web requests, and ytm.rs interprets Music-specific shelves and actions. The musical FEmusic_home endpoint and the WEB feed used by desktop are not general OAuth Data API methods. Desktop sign-in cannot be transferred to Android without importing web credentials. That approach is excluded. Keep Android OAuth tokens entirely outside InnerTube and the playback resolver.

## SmartTube and NewPipe

SmartTube links [MediaServiceCore](https://github.com/yuliskov/SmartTube/blob/master/.gitmodules). Its [device authorization](https://github.com/yuliskov/MediaServiceCore/blob/c251d39ae7085ab44cccd6ebf5754f54fed8e9fc/youtubeapi/src/main/java/com/liskovsoft/youtubeapi/auth/V2/AuthService.java) and [sign-in service](https://github.com/yuliskov/MediaServiceCore/blob/c251d39ae7085ab44cccd6ebf5754f54fed8e9fc/youtubeapi/src/main/java/com/liskovsoft/youtubeapi/service/YouTubeSignInService.java) supply account authorization. Its [Home service](https://github.com/yuliskov/MediaServiceCore/blob/c251d39ae7085ab44cccd6ebf5754f54fed8e9fc/youtubeapi/src/main/java/com/liskovsoft/youtubeapi/browse/v2/BrowseService2.kt) requests TV rows using [FEwhat_to_watch](https://github.com/yuliskov/MediaServiceCore/blob/c251d39ae7085ab44cccd6ebf5754f54fed8e9fc/youtubeapi/src/main/java/com/liskovsoft/youtubeapi/browse/v2/BrowseApiHelper.kt). YouTube supplies that ordering. [NewPipe](https://github.com/TeamNewPipe/NewPipe) supports subscriptions without signing into Google.

BLWYT's registered Android Data API access offers no equivalent feed. Google [requires express permission for undocumented API use](https://developers.google.com/youtube/terms/developer-policies). The app keeps Google authorization separate from guest requests. Enabling additional editing permissions would not enable Home.

For you ranks local signals in Rust. Up to 800 candidates are retained in SQLite and up to 100 results are shown. The app does not import Google watch history or use your signed-in likes and subscription lists as model inputs. Local ratings, searches, viewing, skips and local channel follows affect ordering. The same device library is shared across Google accounts.

## Official API investigation

| Data | Official access | Android fallback or constraint |
|---|---|---|
| Profile and channel | [channels.list](https://developers.google.com/youtube/v3/docs/channels/list) with mine=true | Use channels Google returns. No arbitrary brand impersonation. |
| Subscriptions | [subscriptions.list](https://developers.google.com/youtube/v3/docs/subscriptions/list) with mine=true | Recent uploads can be assembled from subscribed channels. It is not the ranked Home feed. |
| Liked videos | [videos.list](https://developers.google.com/youtube/v3/docs/videos/list) with myRating=like | Authorized, paginated and subject to API limits. |
| User playlists | [playlists.list](https://developers.google.com/youtube/v3/docs/playlists/list) and [playlistItems.list](https://developers.google.com/youtube/v3/docs/playlistItems/list) | Accessible lists only. |
| Rate, subscribe, playlist changes, comments and replies | [YouTube API methods and scopes](https://developers.google.com/youtube/v3/docs) | Additional consent and quota. Write only after a user action. |
| Personal homepage and recommendations | [activities.list](https://developers.google.com/youtube/v3/docs/activities/list) documents the deprecated home parameter and its empty response. | No supported personal home endpoint found. Local and public suggestions must be distinguished. |
| Watch Later and watch history | [playlistItems.list](https://developers.google.com/youtube/v3/docs/playlistItems/list) explicitly excludes these lists. | Use local bookmarks, positions or eligible Takeout history. |
| Search history, personalized Shorts, mixes and continue watching | No corresponding user-data method in the documented [API reference](https://developers.google.com/youtube/v3/docs). | Local activity only. Public video recommendations are not account recommendations. |
| Playback entitlement | A Data API token authorizes metadata and actions, not a general playable media URL. | Public playable sources only. No attempt to unlock restricted videos. |

Android integration references include [Google authorization](https://developer.android.com/identity/authorization), [AuthorizationClient](https://developers.google.com/android/reference/com/google/android/gms/auth/api/identity/AuthorizationClient) and [account-specific requests](https://developers.google.com/android/reference/com/google/android/gms/auth/api/identity/AuthorizationRequest.Builder). Public distribution requires an independent review of applicable terms, branding and scopes. No approval or provider endorsement is claimed.
