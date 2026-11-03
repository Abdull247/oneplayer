package com.player1.app.playback

import android.app.Application
import com.player1.app.repository.SettingsRepository

/**
 * App-scoped owner of the single [PlayerController]. Holds only the application context, so it
 * outlives the activity and is shared with [PlaybackService].
 */
class PlaybackHolder(
    private val app: Application,
    private val store: PlaybackPositionStore,
    private val settingsRepo: SettingsRepository
) {
    private var controller: PlayerController? = null

    /** The "up next" list. Lives with the holder so a video queued from the library before any playback is kept. */
    val playQueue = PlayNextQueue()

    /** The in-app mini player: shown while the full player is not, over the same controller. */
    val mini = MiniPlayerState()

    /** Told when a player exists (true) or is gone (false); the thumbnail generator eases off while one exists. */
    var onActiveChanged: (Boolean) -> Unit = {}

    /** Returns the live controller, creating it on first use. Main thread only. */
    fun acquire(): PlayerController =
        controller ?: PlayerController(app, store, settingsRepo, playQueue).also {
            controller = it
            onActiveChanged(true)
        }

    /** The live controller, or null. Never creates one (used by the service). */
    fun peek(): PlayerController? = controller

    /**
     * Releases the controller unless background playback is carrying on: the service is running and
     * the player is playing. Use it when the activity goes away (the service then keeps the audio
     * alive until [PlaybackService.onTaskRemoved] or the notification stops it). An explicit exit
     * from the player screen (back) calls [release] instead.
     */
    fun releaseIfIdle() {
        if (controller?.isPlayingInBackground() == true) return
        release()
    }

    /** Releases the controller unconditionally (explicit exit). Also stops the service. Safe to call repeatedly. */
    fun release() {
        val had = controller != null
        controller?.release()
        controller = null
        if (had) onActiveChanged(false)
        playQueue.clear()
        mini.leave()
    }
}
