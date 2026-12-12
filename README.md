[![](https://shields.kaki87.net/badge/github.com-main-blue?style=flat&logo=github)](https://github.com/VibedByKaKi/swile-android)
[![](https://shields.kaki87.net/github/stars/VibedByKaKi/swile-android)](https://github.com/VibedByKaKi/swile-android)

[![](https://shields.kaki87.net/badge/git.kaki87.net-mirror-green?style=flat&logo=forgejo)](https://git.kaki87.net/VibedByKaKi/swile-android)
[![](https://shields.kaki87.net/gitea/stars/VibedByKaKi/swile-android?gitea_url=https%3A%2F%2Fgit.kaki87.net&logo=forgejo)](https://git.kaki87.net/VibedByKaKi/swile-android)

# VibedByKaKi/swile-android

Lightweight pure-Kotlin Android client for Swile, read-only: personal wallet and vouchers balances, remaining daily allowance in vouchers and vouchers + wallet combined, and operations history with wallet and vouchers amounts.

| [![](.github/assets/get-it-on-github.png)](https://github.com/VibedByKaKi/swile-android/releases/tag/latest) | [![](.github/assets/badge_obtainium.png)](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%20%22net.kaki87.swile%22%2C%20%22url%22%3A%20%22https%3A%2F%2Fgithub.com%2FVibedByKaKi%2Fswile-android%22%2C%20%22author%22%3A%20%22VibedByKaKi%22%2C%20%22name%22%3A%20%22Swile%22%2C%20%22preferredApkIndex%22%3A%200%2C%20%22additionalSettings%22%3A%20%22%7B%5C%22includePrereleases%5C%22%3A%20true%2C%20%5C%22fallbackToOlderReleases%5C%22%3A%20true%2C%20%5C%22apkFilterRegEx%5C%22%3A%20%5C%22.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%20%5C%22releaseTitleAsVersion%5C%22%3A%20true%7D%22%7D) |
| --- | --- |

The APK is a rolling GitHub prerelease on the [`latest`](https://github.com/VibedByKaKi/swile-android/releases/tag/latest) tag. Direct download: [swile.apk](https://github.com/VibedByKaKi/swile-android/releases/download/latest/swile.apk). The release title carries the version (`1.0.<build>`); in Obtainium, keep **Include pre-releases** on, enable **Release title as version** (the badge below does), and leave **Verify latest tag** off: a repo with only a prerelease has no stable release for that check.

## What this app does

- **No dependencies.** Pure Kotlin with no AndroidX, no Compose and no third-party library. The UI uses platform views, and the network layer uses `HttpURLConnection` and `org.json`.
- **Read-only.** The app only reads Swile data: personal wallet and vouchers balances, remaining daily allowance in vouchers and vouchers + wallet combined, and operations history with wallet and vouchers amounts.
- **No auth to open.** The app opens directly to the login screen with no app lock; Swile credentials are only used to fetch your own data.
- **Sign-in.** Email and password. Tokens are stored in app-private storage; the password is stored only if the box is ticked, encrypted with an Android Keystore key.
- **Minimal surface.** No analytics, no tracking and no Google Play Services.

## Screenshots

| ![](.github/assets/1_dashboard.webp) | ![](.github/assets/2_widget.webp) |
| --- | --- |

## Build

    ./gradlew assembleRelease

Requires JDK 17 and the Android SDK (API 35). The Android Gradle plugin is a build-time tool only and adds nothing to the APK.

## CI

- **Build** runs on every push to `main`, on pull requests and on manual dispatch. It builds a minified release APK.
- On `main`, it replaces the `latest` release with `swile.apk`.
- The APK is signed with the release key when the repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_PASSWORD` and `KEY_ALIAS` (default `soulbrowser`) are set, and with the debug key otherwise.
