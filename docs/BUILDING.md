# Building

Requirements: JDK 17 or newer and the Android SDK (compile and target SDK 35).

```
./gradlew assembleRelease              # app/build/outputs/apk/release/app-release.apk
./gradlew testDebugUnitTest lintDebug  # unit tests and lint
./gradlew connectedDebugAndroidTest    # needs a phone or emulator
```

## Signing

Put `storeFile`, `storePassword` and `keyAlias` in `keystore.properties`, or set `SIGNING_STORE_FILE` and `SIGNING_PASSWORD`. Without them the debug key is used. Keep the keystore private and backed up: without it, updates cannot be installed over the app.

## Releases

A push to `main` publishes a GitHub release when `versionName` in `app/build.gradle.kts` is new. This needs the repository secrets `SIGNING_KEYSTORE_BASE64` and `SIGNING_PASSWORD`.

## Google Drive registration (publisher, once)

Users only choose their Google account and allow access. The publisher registers the app once; the app holds no key or password.

1. In [Google Cloud Console](https://console.cloud.google.com) create a project and enable the **Google Drive API**.
2. Configure the OAuth consent screen (scope `drive.appdata`), then add test users or publish it.
3. Create an **OAuth client ID** of type **Android** with package `com.sudosoc.sudoplay` and the release certificate's SHA-1 (`keytool -list -v -keystore <keystore>`).

## Website

The website's source is on the `site` branch.
