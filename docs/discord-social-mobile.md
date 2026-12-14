# Discord Social SDK mobile integration — SolarSim Civ Alpha 0.8.8c3

The standalone Android, Quest, and Android XR builds use Discord's native **Social SDK**,
not a WebView or a stored Discord OAuth client secret. Mobile OAuth uses PKCE and the
SDK's `AuthenticationActivity`; it opens Discord if available or a system browser.

Official guidance:
- [Discord Social SDK on Mobile](https://docs.discord.com/developers/discord-social-sdk/core-concepts/mobile)
- [Account Linking on Mobile](https://docs.discord.com/developers/discord-social-sdk/development-guides/account-linking-on-mobile)
- [Managing Game Invites](https://docs.discord.com/developers/discord-social-sdk/development-guides/managing-game-invites)

## Developer Portal configuration (required, not stored in source)

In [SolarSim's OAuth2 settings](https://discord.com/developers/applications/1580459145897705545/oauth2):

1. Keep the existing Accounts website OAuth redirect. Add this separate **mobile** redirect exactly:
   `discord-1580459145897705545:/authorize/callback`
2. The game currently uses a native **public-client PKCE** flow. Set **Public Client** on
   only after assessing how this affects the same Discord application's website integration.
   An alternative production architecture is a confidential game-client token exchange on a
   trusted backend; never embed a Discord client secret inside an APK.
3. Confirm that the application's **Social SDK** integration is enabled.
4. For mobile game invites, configure an HTTPS activity/invite URL and
   Android App Links at `https://solarsim.fun/_discord/join`. That website must serve
   appropriate `/.well-known/assetlinks.json` for signed standalone and store variants.
   The game manifest declares the URL, but domain verification is a separate website task.

Without the exact registered mobile redirect and compatible OAuth public-client settings,
the game can compile correctly while Discord authorization still fails.

## Android build and distribution

A proprietary Discord SDK download must **not** be checked into a public Git repository.
Local build example, using an extracted *licensed* SDK directory with
`include/discordpp.h`, `lib/release/discord_partner_sdk.aar`,
and `jni/arm64-v8a/libdiscord_partner_sdk.so`:

```powershell
$env:ANDROID_HOME = 'E:\Android\SDK'
$sdk = Join-Path $env:TEMP 'solarsim-social-sdk-1.11.25595'
.\gradlew.bat :app:assembleStandaloneDebug "-PdiscordSocialSdkDir=$sdk" --no-daemon
```

In the **SolarSimCiv/game** GitHub repository, add the encrypted Actions secret
`DISCORD_SOCIAL_SDK_URL` containing a private HTTPS URL for an authorized SDK ZIP.
The Android and Quest workflows download the archive into their temporary build
folders, locate the SDK, and set `DISCORD_SOCIAL_SDK_DIR`.
A tag-triggered standalone release must **fail** if these native libraries are missing,
rather than silently publishing another "SDK not installed" build.

The native APKs must contain the SDK's `libdiscord_partner_sdk.so` and SolarSim's
`libsolarsim_discord_jni.so`. Their merged manifests must include exported
`com.discord.socialsdk.AuthenticationActivity` with the
`discord-1580459145897705545` VIEW/DEFAULT/BROWSABLE scheme.
The `androidx.browser:browser:1.8.0` dependency is included when the SDK is present.

## Runtime

- Android 7.0 (API 24) or later is required by the Discord Social SDK.
- Discord authentication uses `CreateAuthorizationCodeVerifier`, `Authorize`,
  `GetToken`, `UpdateToken`, then `Connect`. No client secret is embedded.
- Tokens are encrypted locally using the Android Keystore and refresh-token
  rotation is supported via `Client::RefreshToken`.
- SDK callbacks are pumped from the game's native Discord worker.
- Friends (including offline friends), Rich Presence, and activity invitations use
  SDK APIs. Mobile invitations require the HTTPS website App Link configuration.
- SolarSim currently does **not** offer Discord voice chat. It explicitly removes
  unused microphone/audio permissions introduced by the SDK manifest.

## Testing status and requirements

Local SDK-enabled Android standalone and Quest debug APKs compile. Final live OAuth
approval requires the Developer Portal settings above and a connected Android/Quest
device with a compatible Discord client or browser. Simulated account approval and
manifest compilation alone cannot verify a real Discord OAuth exchange.