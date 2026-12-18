# Floorp Browser for Android

A native Android browser prototype built with Kotlin, Jetpack Compose, Material 3 and Android WebView. The interface uses a dark graphite palette with coral accents and a content-first home screen.

## Implemented

- Speed Dial home screen with a custom starfield backdrop, Discover cards and floating search bar.
- Multi-tab browsing with a two-column tab overview.
- Normal-tab session restoration after app relaunch.
- Persistent bookmarks and browsing history for normal tabs.
- Android voice-search handoff.
- WebView downloads through Android DownloadManager.
- Print current page to PDF.
- Find text in the current page.
- Desktop user-agent toggle.
- WebView Force Dark support when the installed WebView supports it.
- Basic host-based request blocking using the in-app blocklist.
- Clear browsing data action for WebView cookies, cache, site storage and history.
- Gradle APK copy and non-empty APK validation in CI.

## Privacy notes

Private tabs are excluded from the saved tab session and browsing-history list. This prototype does **not** yet provide a separate WebView cookie/storage profile for private tabs, so it must not be treated as equivalent to a fully isolated private-browsing implementation.

The ad-block feature currently uses a small built-in host list. It is not a comprehensive filter-list engine.

## Build requirements

- JDK 17
- Gradle 8.7 or newer
- Android SDK with Android 34 platform and build tools

Run:

```sh
./gradlew assembleDebug
./scripts/validate-apk.sh
```

The Gradle build copies the debug package to `build-outputs/app-debug.apk`.

## Continuous integration

GitHub Actions builds the debug APK on pushes to `main`, validates that the output exists and is non-empty, then uploads the `floorp-browser-debug-apk` artifact.

Open the [Actions page](https://github.com/Balabum2/Browser/actions) to view builds and download artifacts.
