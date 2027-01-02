# Android

Open this directory in Android Studio. It contains the complete existing Kotlin / Jetpack Compose app, Gradle wrapper and unit tests. The production application ID remains `com.luma.remote`; this branch's installable Debug test build uses `com.luma.remote.test` so it can be installed alongside the production app.

With JDK 17 and Android SDK 34 configured, run from this directory:

```sh
./gradlew :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:lintDebug :app:assembleDebug
```

Debug output: `app/build/outputs/apk/debug/app-debug.apk`. Place any machine-specific SDK configuration in this directory's ignored `local.properties`, or set `ANDROID_HOME`.

## Test APK signing and variants

Android requires an APK to be signed before installation. The Debug variant uses Android Gradle's automatically generated default Debug key. No custom keystore, signing password, GitHub Secret, or manual signing step is required.

The Debug test APK has application ID `com.luma.remote.test` and display name `OpenTV-Remote 測試版`. It can coexist with the production package `com.luma.remote`. GitHub-hosted runners are temporary; a later workflow run may generate a different Debug key. If Android rejects an update because the APK signature differs, uninstall the old **test** app and install the new one. This removes the test app's local data only; it does not uninstall or modify the production app.

The optimized Release variant is also a private test APK. It uses the same test-only application ID `com.luma.remote.test` as Debug, so Debug and Release cannot be installed side by side; installing one replaces the other. The workflow uploads the optimized Release APK as its test artifact. It uses Gradle's default Debug signing key and does not use a production signing key.

The [workspace README](../README.md) contains setup and support instructions. [Shared documentation](../docs/ARCHITECTURE.md), [UI references](../docs/UI_AUDIT.md) and [test receivers](../tools/) stay outside the Android project. Run `../scripts/share-apk.sh` yourself when you want a temporary phone download URL.

The interface supports English, Russian and Traditional Chinese (`zh-TW`). The first launch defaults to Traditional Chinese; users can switch language in the app or, on Android 13 and newer, in Android Settings → Apps → OpenTV-Remote → Language. Other system languages use English. Saved device names, custom shortcut/preset names, typed text and remote protocol values are not translated.

Casting and local media sharing have been removed, including Google Cast and the local HTTP server. Wi-Fi TV discovery, direct remote control, TV app links, Bluetooth HID, motion controls and saved layouts remain available. The navigation selection is transient, so removing the Cast page needs no stored-data migration.
