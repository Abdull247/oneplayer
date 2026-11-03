# Phase 5 — Player ownership, background playback, PlayerScreen split

Designed by architecture-reviewer (Opus), 2026-10-15. Implement step by step; each step is its own build and commit.

## Decision: app-scoped PlayerController + thin MediaSessionService (no MediaController in the UI)

A plain `PlayerController` owns the ExoPlayer and its `MediaSession`. It lives in an app-scoped `PlaybackHolder` (field on `MainApplication`). `PlaybackService : MediaSessionService` only publishes that session, and only runs when background playback is ON. The UI keeps using the ExoPlayer directly (`PlayerView.player = exo`).

Why not a MediaController in the UI (Option A):
- `localConfiguration` (the URI and side-loaded `SubtitleConfiguration`s) is stripped when a `MediaItem` crosses a controller.
- Controller state is async, but the code reads `currentTracks`, position and track-selection params synchronously.
- Index-based track overrides become fragile across the binder.

Why Option B fits:
- A decoder or buffer change rebuilds the player and calls `session.setPlayer(newExo)`.
- With the toggle OFF the service is never started, so pause-on-background behaves exactly as today.

### Product decisions (lead defaults; the user can override)
- The "Background playback" toggle is persisted in `PlayerSettings`. Today it resets on every player visit.
- Vault videos may play in the background, but the notification and session metadata use a generic title ("Private video") and no artwork.
- When several subtitles are checked, "last checked wins" (one text track renders) stays as is.

## Defects in today's code that drive the design
- Auto-advance and next only happen through recomposition (`DisposableEffect(video.path)`), so they can't work while the activity is stopped. Advance, the position poll/save and the sleep timer must live in the controller.
- The background toggle is `remember { mutableStateOf(false) }`.
- The sleep timer is cancelled on next/prev.
- The subtitle shift at player creation runs on Main.
- Custom subtitle files also show up as "embedded:" entries.
- PiP state is read rather than observed.

## Step 1 — Split PlayerScreen.kt (no behaviour change)
New package `ui/screens/player/`:
- `SubtitleFiles.kt`: `copyUriToLocalSubtitles(ctx, uri, videoId): File?`, `shiftSubtitleTimestamps(input, output, offsetMs)` and `formatTimeMs` as pure top-level functions, with JVM unit tests for the shift and timecode formatting.
- `PlayerGestureLayer.kt`, `PlayerControlsOverlay.kt` (top bar, bottom bar, seek bar), `SubtitlePanel.kt`, `PlayerDialogs.kt` (`SeekPreview.kt` was removed in Phase 3) (resume, speed, audio, decoder, sleep).

Rules:
- State stays in `PlayerScreen`; children get values and lambdas.
- Pass `Player`, not `ExoPlayer`, where possible.
- Pure moves only.
- Watch for `remember` moving into a conditionally composed child, which changes when its state resets.

Seek preview (AUDIT #15): done in Phase 3. `NativeFrameExtractor` and `SeekPreview.kt` were deleted and replaced by Media3 scrubbing mode on the main player (see `docs/SEEK_PREVIEW.md`). Nothing to do here.

## Step 2 — PlayerController + holder, one reused player (no service yet)
- `playback/PlaybackPositionStore.kt` (app-scoped): move `setLastResumableVideo`, `clearLastPosition`, the `positionsDirty` map and `lastResumableVideoId` out of `MainViewModel`, which delegates to it. Add unit tests for the threshold rules.
- `playback/PlayerController.kt`:
  ```kotlin
  class PlayerController(app: Application, store: PlaybackPositionStore, settingsRepo: SettingsRepository) {
    val player: StateFlow<ExoPlayer?>
    val state: StateFlow<PlaybackState> // isPlaying, positionMs, durationMs, isReady, videoSize, currentVideo, tracksVersion
    val events: SharedFlow<PlaybackEvent> // Ended(backToList), ResumeOffer(posMs), SleepExpired
    fun ensurePlayer(s: PlayerSettings)   // rebuild only if hardwareDecoding/bufferSizeSec changed
    fun setQueue(videos: List<VideoItem>, currentId: String)
    fun open(video: VideoItem, sub: VideoSubtitleConfig, resumeMode: ResumeMode)
    fun next(): Boolean; fun previous(): Boolean
    fun startSleepTimer(ms: Long); fun cancelSleepTimer()
    fun release()
  }
  ```
- `playback/PlaybackHolder.kt`: `acquire()` and `releaseIfIdle()`, held in `MainApplication`. It holds only the application context.

Controller behaviour:
- `open()` uses `setMediaItem` + `prepare` on the existing player. It rebuilds only when the decoder/buffer key changes: save the position, release, build, seek back.
- The MediaItem (including the subtitle shift) is built on IO.
- `setWakeMode(C.WAKE_MODE_LOCAL)`, which needs the `WAKE_LOCK` permission.
- The listener, 500 ms poll, 5 s save, auto-advance and sleep timer live in the controller. They run in an owned `SupervisorJob + Dispatchers.Main.immediate` scope, cancelled in `release()`.
- Clear text and audio overrides in `open()`.

`PlayerScreen` side:
- Collects `state` and `player`.
- Calls `setQueue` when the navigation list changes.
- Follows `state.currentVideo`.
- On dispose, calls `releaseIfIdle()` unless `isChangingConfigurations`, and sets `PlayerView.player = null`.
- `MainActivity.onDestroy` releases the player when `isFinishing`.

Preserve:
- Resume modes, and the suppression of saves while the resume dialog is unanswered.
- `backToList`, default speed, audio focus and noisy handling.
- Exit save plus `syncLibraryPositions()`.
- Rotation per video.
- The sleep timer now survives next/prev (intended).

## Step 3 — Subtitles without re-prepare
- At `open()`, attach all `config.addedPaths` with `SubtitleConfiguration.Builder(uri).setId("custom:$path")`. Don't set `SELECTION_FLAG_DEFAULT` on every track.
- **Toggle:** build an override from `currentTracks`. Match custom tracks by `Format.id`. Match embedded tracks by a stable key (language|label|ordinal among non-custom text groups), and migrate the old `embedded:g_t` ids. Use `setTrackTypeDisabled(TEXT, ids.isEmpty())`.
- **New file added:** re-prepare once, keeping the position and `playWhenReady`.
- **Sync ±0.5 s:** update the UI immediately, debounce 600 ms, rewrite on IO, then re-prepare once.
- **PiP disable/restore:** reuse `applySubtitleSelection`.
- **Embedded list:** exclude `custom:` groups.
- **Verify on device:** that a side-loaded track's `Format.id` equals the configuration id.

## Step 4 — PiP done properly
- Observe PiP with `addOnPictureInPictureModeChangedListener` (activity 1.8.2), seeded from `isInPictureInPictureMode`.
- `buildPipParams(videoSize, sourceRect, autoEnter)`:
  - Aspect ratio from video size × `pixelWidthHeightRatio`, clamped to 1/2.39..2.39.
  - `setSourceRectHint`.
  - On API 31+: `setAutoEnterEnabled(isPlaying)` and `setSeamlessResizeEnabled(false)`.
  - Push via `setPictureInPictureParams` when the inputs change.
- API 26–30: `MainActivity.onUserLeaveHint()` calls a `pipRequest` callback registered by the player screen while it is visible and playing.
- Keep the `isInPictureInPictureMode` fallback in ON_PAUSE.

## Step 5 — MediaSessionService, real background playback
Manifest:
```xml
<uses-permission android:name="android.permission.FOREGROUND_SERVICE"/>
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK"/>
<uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>
<uses-permission android:name="android.permission.WAKE_LOCK"/>
<service android:name=".playback.PlaybackService" android:exported="true"
    android:foregroundServiceType="mediaPlayback">
  <intent-filter><action android:name="androidx.media3.session.MediaSessionService"/></intent-filter>
</service>
```

Controller:
- Owns `MediaSession.Builder(app, exo).setId("player1").setSessionActivity(pi)`. On rebuild, call `setPlayer(newExo)`; release the session before the player.
- `pi` is `PendingIntent.getActivity(launchIntentForPackage, FLAG_IMMUTABLE)`.
- Per-item `MediaMetadata`, generic for vault items.

`PlaybackService`:
- `onCreate`: `addSession` (or `stopSelf` if there is none). `onGetSession` returns it. `onDestroy`: `removeSession`.
- `onTaskRemoved`: pause, save, `stopSelf()`. 1.3.0 has no built-in helper for this.

Start rule:
- `startService` only from the foreground: when the toggle turns ON on a visible screen, or when entering the player with the toggle ON. Media3 promotes it to foreground while playing.
- Stop it on player release or when the toggle turns OFF.

Toggle OFF: no service and no notification; pause as today.

Notification permission: ask for `POST_NOTIFICATIONS` (API 33+) on the first toggle ON, and never block on the answer.

Notification next/prev (`ForwardingPlayer`) is out of scope for Phase 5.

## Media3 1.3.0 pitfalls
1. There is no `onTaskRemoved` handling or `isPlaybackOngoing` in `MediaSessionService`, so handle task removal yourself.
2. Session ids must be unique; building a second session before releasing the first throws.
3. `setPlayer` requires the same application looper. Check whether it accepts an IDLE player.
4. Starting the foreground service from the background on API 31+ throws `ForegroundServiceStartNotAllowedException`.
5. Without `setWakeMode`, local playback stalls with the screen off.
6. PiP aspect ratios outside about 1:2.39 to 2.39:1 throw.
7. Unconfirmed: the side-loaded subtitle `Format.id`, and whether the default notification needs a custom small icon.

## Order
Step 1 → Step 2 → Steps 3 and 4 (independent) → Step 5. Steps 2 and 5 are high risk: they need a diff review and a full on-device player regression pass.
