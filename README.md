# SRT MAKER

Native Android app (v1.1) that transcribes video to SRT and translates subtitles into multiple languages.

## Requirements
- Android 13 (API 33) or newer
- A Gemini API key, entered inside the app

## Build
Open the project in Android Studio, or run `gradle assembleDebug`.

For a signed release, set `KEYSTORE_PATH`, `STORE_PASSWORD` and `KEY_PASSWORD` (key alias: `upload`), then run `gradle assembleRelease`.
