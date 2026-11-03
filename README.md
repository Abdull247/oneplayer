# oneplayer

A native video player for Android, built with Kotlin, Jetpack Compose and Media3 (ExoPlayer).
It is designed for both phone and tablet layouts.

## Features

- **Library:** all videos, folders, or every folder with videos, in a grid or list, with thumbnails, sorting, search and auto-refresh.
- **Playback:** Media3 / ExoPlayer with hardware decoding, plus an FFmpeg audio fallback for AC3, E-AC3, DTS, TrueHD and more.
- **Gestures:** swipe for seek, brightness and volume (with a boost); double-tap to seek; long-press for 2x; pinch to zoom.
- **Subtitles:** styleable subtitles, audio and subtitle track selection with preferred languages, and external audio files.
- **Viewing modes:** picture-in-picture, an in-app mini player, background playback, a sleep timer and A-B repeat.
- **Network streams:** HLS, DASH and RTSP.
- **Vault:** a PIN-protected vault for private videos.
- **Theming:** light, dark and AMOLED themes, hand-picked colour palettes or a custom colour, and a frosted-glass UI.
- **Tablet layout:** a tablet-aware navigation rail.

Requires Android 7.0 (API 24) or newer.

## Download

Release APKs are attached to the [GitHub releases](https://github.com/anoshione/oneplayer/releases):

| APK | Devices |
|---|---|
| `oneplayer-universal.apk` | Any device (largest download) |
| `oneplayer-arm64-v8a.apk` | Most phones and tablets from the last few years |
| `oneplayer-armeabi-v7a.apk` | Older 32-bit ARM devices |
| `oneplayer-x86_64.apk` | 64-bit x86 devices and emulators |
| `oneplayer-x86.apk` | 32-bit x86 devices and emulators |

If you are not sure which one to pick, use the universal APK.

## Building

Requirements: JDK 17 or newer (Android Studio's bundled JBR works) and the Android SDK (compileSdk 36).

```bash
./gradlew assembleDebug          # debug build
./gradlew testDebugUnitTest      # unit tests
./gradlew lintDebug              # Android Lint
./gradlew assembleRelease        # release: one APK per ABI plus a universal APK
```

Release APKs are written to `app/build/outputs/apk/release/`. Before publishing your own builds, set up your own release signing configuration.

## Project layout

- `app/`: the application (single module, package `com.player1.app`).
- `docs/`: design notes for playback, network streaming, formats, seek preview, the vault and testing.
- `tools/icons/`: generator for the icon set (`P1Icons`).
- `tools/logo/`: generator and masters for the oneplayer logo (`P1Logo`).
- `tools/devtest/`: adb scripts for device testing.

## Licence

oneplayer is free software: you can redistribute it and/or modify it under the terms of the
GNU General Public License version 3 (GPL-3.0) as published by the Free Software Foundation.
See [LICENSE](LICENSE).

Third-party components keep their own licences:

- AndroidX, Media3 and Material Components: Apache License 2.0.
- [Jellyfin media3-ffmpeg-decoder](https://github.com/jellyfin/jellyfin-androidx-media): GPL-3.0 (FFmpeg itself is LGPL 2.1+).
- Coil and Haze: Apache License 2.0.
- Icons based on [andrsrxn/icons](https://github.com/andrsrxn/icons): MIT (`tools/icons/LICENSE-andrsrxn-icons`).
- Inter font used for the logo outlines: SIL Open Font License 1.1 (`tools/logo/font/OFL.txt`).
