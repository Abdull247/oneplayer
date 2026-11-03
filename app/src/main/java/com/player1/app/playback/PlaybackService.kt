package com.player1.app.playback

import android.content.Intent
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.player1.app.MainApplication
import com.player1.app.R

/**
 * Keeps audio playing (with a media notification) while the app is in the background. It owns
 * nothing: the session belongs to [PlayerController] and is looked up through [PlaybackHolder].
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null

    private val holder get() = (application as MainApplication).playbackHolder

    override fun onCreate() {
        super.onCreate()
        val current = holder.peek()?.mediaSession
        if (current == null) {
            stopSelf()
            return
        }
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().also {
                it.setSmallIcon(R.drawable.ic_notif_play_v2)
            }
        )
        session = current
        addSession(current)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    // Swiping the app away pauses, saves and shuts everything down. Deliberately not calling super:
    // newer Media3 keeps the service alive while playing, which we do not want here.
    override fun onTaskRemoved(rootIntent: Intent?) {
        holder.peek()?.pauseAndSave()
        holder.release()
        stopSelf()
    }

    override fun onDestroy() {
        session?.let { if (isSessionAdded(it)) removeSession(it) }
        session = null
        super.onDestroy()
    }
}
