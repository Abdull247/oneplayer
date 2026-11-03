# Formats and the FFmpeg audio fallback

Video and audio are decoded by the device (MediaCodec) first. Where the device has no decoder for an
audio track (typically AC3, E-AC3, DTS, TrueHD, and sometimes FLAC, Vorbis, Opus, ALAC), a software
FFmpeg audio renderer takes over. There is no codec UI or setting; it is invisible.

## How it is wired
- `playback/FallbackRenderersFactory.kt` extends `DefaultRenderersFactory` and appends
  `FfmpegAudioRenderer` AFTER the MediaCodec audio renderers, so MediaCodec decoders always win and
  FFmpeg only handles formats nothing else supports (never "prefer").
- Only the library probe, class link and constructor are guarded by `catch (Throwable)`. On
  `UnsatisfiedLinkError`, ABI mismatch or `LinkageError` there the fallback is turned off, one line is
  logged (tag `FFmpegFallback`) and playback continues without it. Once the renderer is running, an
  `AbstractMethodError`/`NoSuchMethodError` from the 1.9.0-compiled classes would be thrown on the
  playback thread and is NOT caught by that guard.
- `PlayerController.buildPlayer` is the only place that constructs the factory.

## Artifact
- `org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1` (Jellyfin's build of the Media3 FFmpeg extension,
  FFmpeg/libavcodec 60.3, `Lavc60.3.100`).
- Native libs in the AAR: arm64-v8a, armeabi-v7a, x86, x86_64 (about 1.4 MB each). Release and debug
  package arm64-v8a, armeabi-v7a and x86_64 (x86_64 for the WSA test device and x86_64 devices)
  (`ndk.abiFilters` in `app/build.gradle.kts`). x86 is never shipped.
- R8: the AAR carries its own consumer rules (keep native method names, keep
  `FfmpegAudioDecoder.growOutputBuffer`); verified present in the release mapping.

## Caveat: decoder 1.9.0 vs Media3 1.11.1
The decoder is compiled against Media3 1.9.0 but the app uses 1.11.1. Gradle resolves all Media3
modules to 1.11.1 (the decoder's 1.9.0 requests are upgraded), so there is a single copy. The APIs the
extension uses (`SimpleDecoder`, `DecoderAudioRenderer`, `AudioSink`) are source/binary compatible
today (checked by on-device E-AC3 playback), but a future Media3 bump can break binary compatibility.
The guard above only covers construction, so a binary break would surface at runtime on the playback
thread, not as a silent loss. A device check on a RELEASE build on an ARM phone (AC3/E-AC3/DTS clip, logcat
for `FFmpegFallback`) is mandatory before every release and after every Media3 bump.

## Licence (FFmpeg is LGPL v2.1+)
- FFmpeg libraries (libavcodec, libavutil, libswresample) are LGPL v2.1 or later, shipped here as
  dynamic native libraries (`libffmpegJNI.so`), not statically linked into app code.
- To replace them: build a different FFmpeg per the Media3 `decoder_ffmpeg` README, place the
  resulting `libffmpegJNI.so` per ABI in `app/src/main/jniLibs/<abi>/` and exclude/pick-first the AAR
  copy (`packaging.jniLibs.pickFirsts`), or swap the artifact version.
- OPEN POINT: the Maven POM of the Jellyfin artifact declares "GNU General Public License v3.0" (the
  licence of the Jellyfin repository). The Jellyfin build's FFmpeg configure flags could not be
  verified from the binary. Confirm the exact FFmpeg configuration (no `--enable-gpl`/`--enable-nonfree`)
  and the artifact's licence before any public release.
- Include FFmpeg attribution and the LGPL text in the app's open-source licences screen/credits.

## Size
Phase gate: release APK must stay <= 25 MB; the hard cap is 50 MB. 4.0 MB before FFmpeg, 7.0 MB after (arm64-v8a, armeabi-v7a). With x86_64 added to release: 8.7 MB (8,661,724 bytes).

## Icons
- andrsrxn icons: MIT License (Andrés Raxón), https://github.com/andrsrxn/icons, pinned commit in `tools/icons/gen-icons.mjs`; licence text in `tools/icons/LICENSE-andrsrxn-icons`. Listed in Settings > Open-source licences.
