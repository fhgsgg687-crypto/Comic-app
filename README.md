# IssueSpin

An Android app built with Kotlin and Jetpack Compose that pulls random comic book issues from the **Grand Comics Database (`comics.org`)** with issue numbers, publication dates, publishers, cover artwork (when available), and direct links—**no API key required**.

## Features

- **Full GCD Catalog Access**: Supports **All Issues** mode (`1–2,600,000`, adjustable up to `3.5M`) and **Random Series** mode (`1–260,000`, adjustable up to `500k`).
- **Live Search Progress**: Shows random ID lookups, attempt progress, skipped empty IDs, and instant cancellation.
- **Polite Cooldown Timer**: Built-in configurable delay between rolls (`1s–5s`).
- **Session Pull History**: Browse, inspect, copy citations, share, or open any pulled issue on `comics.org`.

## Download APK via GitHub Actions (No PC Needed)

1. Push this repository to **GitHub**.
2. Open the **Actions** tab in your GitHub repository and wait for **Build Android APK** to turn green (or tap **Run workflow**).
3. Open the completed run, scroll to **Artifacts**, download **`IssueSpin-debug-apk`**, unzip it, and tap the `.apk` file to install on Android.

## Build Locally

Requirements: **JDK 21**, **Android SDK (API 36)**, **Gradle 9.3.1** (or Android Studio).

```bash
# Generate a local debug keystore once if missing
keytool -genkey -v -keystore debug.keystore -storepass android \
  -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 \
  -validity 10000 -dname "CN=Android Debug,O=Android,C=US"

# Build the debug APK
gradle :app:assembleDebug
```

The generated APK will be at `app/build/outputs/apk/debug/app-debug.apk`.
