# Seek preview (scrubbing)

Swipe-to-seek and the seek-bar drag scrub through the player itself. There is no second codec, surface or frame cache: the main video surface shows the frame live, a Surface-tier pill shows the target time and the signed delta ("01:23:45  +00:30"), and the frame seen at release is the frame playback resumes at.

The time/delta pill is centred on screen (`SeekPill` in `ui/screens/player/PlayerGestureLayer.kt`, placed at `PlayerScreen.kt:825`).

## Design
- `PlayerController.beginScrub()`: remembers whether it was playing and the current `SeekParameters`, pauses, sets `SeekParameters.CLOSEST_SYNC`, applies `ScrubbingModeParameters.DEFAULT` and `setScrubbingModeEnabled(true)`. The defaults disable audio and metadata tracks, raise the codec operating rate, allow skipping codec flushes, use the decode-only flag and dynamic scheduling. Seek tolerance is left null, so the player's `SeekParameters` (CLOSEST_SYNC) decide.
- `scrubTo(ms)`: clamps to `[0, duration]`, skips targets within 50 ms of the previous scrub seek, then `seekTo`. Media3 keeps one seek in flight; the newest wins.
- `endScrub(ms, commit)`: leaves scrubbing mode, seeks to the same target with the same CLOSEST_SYNC parameters (a final position within 50 ms of the last scrub seek reuses that seek's target), then restores the previous `SeekParameters` and resumes if it was playing. `commit = false` returns to the start position. A scrub with at most one seek (a seek-bar tap) lands EXACT instead.
- Tap heuristic: a scrub with at most one `scrubTo` lands EXACT. So "frame seen == frame resumed" is guaranteed for scrubs with two or more seeks (same position, same CLOSEST_SYNC parameters), and a tap is frame-accurate.
- Refine: 300 ms after the last `scrubTo` (finger at rest) `refineScrub()` re-seeks the same target with `SeekParameters.EXACT`. The next dispatched `scrubTo` returns to CLOSEST_SYNC. `endScrub` lands EXACT if refined (same position and parameters as the last scrub seek), else CLOSEST_SYNC. The frame under a resting finger therefore equals the pill time and the resume point.
- Reaching the end: ENDED is ignored while scrubbing (no auto-advance mid-drag); a commit whose target is within `SCRUB_END_SNAP_MS` (500 ms) of the duration (`scrubCommitReachesEnd`) does not seek at all: `endScrub` restores the seek parameters, publishes position = duration and calls `handleEnded()` (watched mark, auto-advance, back to list, A-B), without saving the position. A commit within `SCRUB_END_EXACT_WINDOW_MS` (10 s) of the end seeks EXACT instead of CLOSEST_SYNC, so a keyframe snap cannot throw the user back many seconds near the end. `open()` aborts an active scrub. `beginScrub` returns false for unknown/live duration or non-seekable media, and dismisses a pending resume offer. If the app is backgrounded mid-drag without background playback, `endScrub` leaves the player paused.
- While scrubbing the controller's position poll, discontinuity updates and position saves are quiet; the position is saved once after `endScrub`. Tap seeks and double-tap skips are unchanged (EXACT).
- Pure logic lives in `playback/ScrubMath.kt` (tested in `ScrubMathTest`).

## Reading the P1Scrub logs (debug builds only)
`adb logcat -s P1Scrub`
- `begin startMs=... wasPlaying=...` and `end commit=... targetMs=<finger> finalSeekMs=<seek used> scrubSeeks=N lastScrubPtsMs=<PTS of last frame shown during the scrub>`.
- `frame ptsMs=P targetMs=T latencyMs=L`: per scrub seek, time from the `seekTo` call to the next frame handed to the renderer (`VideoFrameMetadataListener`), and that frame's PTS. Judge smoothness by latencyMs (aim below about 250).
- `final frame ptsMs=P seekTargetMs=T lastScrubPtsMs=S diffMs=D latencyMs=L`: first frame after the final seek. `diffMs` should be 0 (frame seen == frame resumed). A non-zero value means the final seek landed on a different frame.
- `refine ptsMs=P targetMs=T diffMs=D latencyMs=L`: first frame after the EXACT refine; `diffMs` should be 0 (or within a frame) and it becomes the baseline for the `final frame` diff.
- Fields: `ptsMs` presentation time of the frame, `targetMs` the seek target (or finger position in `end`), `finalSeekMs` the position of the commit seek, `scrubSeeks` dispatched scrub seeks, `lastScrubPtsMs` PTS of the last frame rendered during the scrub, `diffMs` PTS difference, `latencyMs` time from `seekTo` to the frame reaching the renderer.
- Caveat: a frame still in flight from an earlier seek can be attributed to the next seek. Remove the probe by deleting `ScrubProbe.kt` and its uses in `PlayerController`.

## Measured (Redmi, Android 14; H.264 MP4 with ~2 s GOP, and a 4.75 GB MP4)
- Per-seek latency: p50 7 ms, p95 15 ms, max 125 ms.
- Settled scrub (before the refine existed): displayed and resumed frame differ by one frame (40 ms at 25 fps).
- After very fast flicks the last logged scrub frame is stale: the renderer lags the finger and the final seek lands on the keyframe nearest the finger.

## Fallback if scrubbing mode is too slow on long-GOP files
One persistent preview session (a single extractor and decoder that decodes forward to the target, discards earlier frames and cancels stale work), still without a thumbnail cache.
