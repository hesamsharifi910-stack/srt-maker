# SRT MAKER

Native Android app (v1.1) that transcribes video to SRT and translates subtitles into multiple languages.

## Requirements
- Android 13 (API 33) or newer
- A Gemini API key, entered inside the app

## Build
Open the project in Android Studio, or run `gradle assembleDebug`.

For a signed release, set `KEYSTORE_PATH`, `STORE_PASSWORD` and `KEY_PASSWORD` (key alias: `upload`), then run `gradle assembleRelease`.

## Transcription model compatibility
- Gemini Transcribe family models use Google's native `audioTranscriptionConfig` request path with word-level timestamps.
- Their timestamped word output is grouped into subtitle cues and normalized into the app's internal transcript format.
- Other Gemini transcription models continue to use JSON response mode with the app's response schema.

## v1.1.1 hotfix
- Fixed `JSON mode is not enabled for this model` when using Gemini Transcribe 1.
- Added coverage for native word-timestamp response parsing and request construction.
