# 聽取 (Kikitori)

[中文](README.md) | **English** | [日本語](README.ja.md)

An Android app that listens to Japanese or English and shows live captions with a **Traditional Chinese** translation. Japanese captions have hiragana readings above the kanji.

The app's interface is in Traditional Chinese only. This is a personal project and may not work on your phone.

## Features

- Audio source: **system audio** (系統, for example a video that is playing) or **microphone** (麥克風)
- Switch the spoken language: **日→中** (Japanese) or **英→中** (English)
- **Floating captions** over other apps; drag them, change the width and text size
- **Long-press a caption in the main screen** to copy the original sentence (not available in floating captions)
- Adjustable pause length for splitting sentences

## Requirements

- Android 14 or later
- A phone that supports **on-device speech recognition** for Japanese or English
- Used only on Pixel Fold, Pixel 9a and Pixel Tablet. Other brands are untested.

## Usage

1. Choose the source and language, press start (開始 or ▶) and allow audio recording. For system audio, also accept the screen capture prompt; only the audio is used.
2. The first time you use floating captions (浮), allow "Display over other apps".
3. If a button offers to download Japanese or English speech data (下載日文語音 / 下載英文語音), press it and wait.

Some apps do not allow their audio to be captured.

### If you see "目前是備援 ML Kit" (using the ML Kit fallback)

The system translation is not available, so a fallback translator of usually lower quality is used. Press 如何恢復系統翻譯 (how to restore system translation), or:

1. Turn on the system's Live Caption and its translation, into Chinese (Traditional).
2. Play some speech. Accept the download prompt if one appears, and wait until Chinese captions show.
3. Turn Live Caption off and return to the app.

Not every phone has a system translation service; without it only the fallback works. The fallback model is downloaded over Wi-Fi the first time.

## Privacy

- The app does not save audio or captions. It saves only your settings.
- Text copied with a long press goes to the system clipboard.
- Speech recognition and system translation are provided by the phone's system. This project has not verified how they handle data.
- ML Kit sends device information and usage statistics to Google. See [Google's disclosure](https://developers.google.com/ml-kit/android-data-disclosure).
- Before transcribing what other people say, tell them, and follow your local law.

## Known limitations

- Recognition and translation often make mistakes, especially with names of people and places.
- Kanji readings can be wrong.

## Building

Requires JDK 21 and the Android SDK (compileSdk 37).

```sh
./gradlew :core:test            # tests
./gradlew :app:assembleDebug    # debug APK
```

`core` holds sentence splitting, the caption pipeline and readings, without Android dependencies. `app` is the Android application.

## Third-party components

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
