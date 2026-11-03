package com.player1.app.vault

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.player1.app.MainActivity
import com.player1.app.MainApplication
import com.player1.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground (dataSync) service that runs the journaled vault transfer so it survives leaving the app. The caller
 * writes the journal first ([VaultTransferEngine.prepareLock] / [VaultTransferEngine.prepareUnlock]); START and
 * RESUME then run [VaultTransferEngine.resume]. The service starts in the background state and is promoted to the
 * foreground (one low-importance, silent progress notification, no file names) only when bytes are actually copied;
 * the instant rename fast path never posts a notification. Results are shown in the app, never as a notification.
 */
class VaultTransferService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var kind = TransferKind.LOCK

    @Volatile
    private var latestStartId = 0

    @Volatile
    private var foreground = false
    private val app get() = application as MainApplication

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Vault transfers", NotificationManager.IMPORTANCE_LOW).apply {
                    setShowBadge(false)
                }
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        val current = app.vaultTransfers.state.value as? VaultTransferState.Running
        intent?.getStringExtra(EXTRA_KIND)?.let { name -> TransferKind.entries.firstOrNull { it.name == name }?.let { kind = it } }
        if (current != null) kind = current.kind
        if (intent?.action == ACTION_CANCEL) {
            app.vaultTransferEngine.cancel()
            if (job?.isActive != true) stopSelf()
        } else if (job?.isActive != true) {
            job = scope.launch { runTransfer() }
        }
        return START_NOT_STICKY
    }

    /**
     * Called by the engine when a real copy begins: only now does the service become a foreground service (Android
     * requires the notification for long dataSync work). If the system refuses (app already in the background), the
     * run is interrupted: the item rolls back, the journal stays and the app offers Resume.
     */
    private fun promoteToForeground() {
        if (foreground) return
        try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, progressNotification(app.vaultTransfers.state.value as? VaultTransferState.Running),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
            )
            foreground = true
        } catch (e: Exception) {
            android.util.Log.w(TAG, "Could not start foreground: ${e.javaClass.simpleName}")
            app.vaultTransferEngine.interrupt()
        }
    }

    private suspend fun runTransfer() {
        kind = app.vaultTransferEngine.unfinishedJournal()?.kind ?: kind
        app.vaultTransferEngine.onCopyStart = ::promoteToForeground
        val progress = scope.launch {
            app.vaultTransfers.state.collectLatest { s ->
                if (foreground && s is VaultTransferState.Running) {
                    notify(NOTIFICATION_ID, progressNotification(s))
                    delay(UPDATE_INTERVAL_MS) // collectLatest + delay: at most one notification update per interval
                }
            }
        }
        try {
            // Items prepared while this run was busy are picked up before the service stops
            var rounds = 0
            do {
                app.vaultTransferEngine.resume()
                rounds++
            } while (rounds < MAX_ROUNDS && !app.vaultTransferEngine.stopRequested &&
                app.vaultTransferEngine.unfinishedJournal() != null)
        } finally {
            progress.cancel()
        }
        finish()
    }

    private fun finish() {
        // The result (and any failure) is shown in the app through VaultTransfers, never as a notification
        app.vaultTransferEngine.onCopyStart = {}
        if (foreground) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            foreground = false
        }
        stopSelfResult(latestStartId)
    }

    /** API 35+: the dataSync budget is used up. Roll back the current file, keep the journal, offer Resume later. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        app.vaultTransferEngine.interrupt()
        stopSelf()
    }

    override fun onDestroy() {
        // Stopped while work was left (timeout, system shutdown): the journal offers Resume in the app
        app.vaultTransferEngine.onCopyStart = {}
        app.vaultTransferEngine.interrupt()
        scope.cancel()
        super.onDestroy()
    }

    private fun notify(id: Int, n: Notification) {
        try {
            getSystemService(NotificationManager::class.java).notify(id, n)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS denied: the transfer still runs
        }
    }

    private fun contentIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun cancelIntent(): PendingIntent = PendingIntent.getService(
        this, 1, Intent(this, VaultTransferService::class.java).setAction(ACTION_CANCEL),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun genericPublic(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_vault_v2)
            .setContentTitle("oneplayer")
            .setContentText(text)
            .build()

    private fun progressNotification(running: VaultTransferState.Running?): Notification {
        val text = if (running != null) TransferText.notificationLine(running) else TransferText.title(kind)
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_vault_v2)
            .setContentTitle("oneplayer")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(genericPublic("Transfer in progress"))
            .setContentIntent(contentIntent())
            .addAction(0, "Cancel", cancelIntent())
        if (running != null && running.bytesTotal > 0L) {
            b.setProgress(100, TransferText.percent(running.bytesDone, running.bytesTotal), false)
        } else {
            b.setProgress(0, 0, true)
        }
        return b.build()
    }

    companion object {
        const val ACTION_START = "com.player1.app.vault.START"
        const val ACTION_RESUME = "com.player1.app.vault.RESUME"
        const val ACTION_CANCEL = "com.player1.app.vault.CANCEL"
        private const val CHANNEL_ID = "vault_transfers"
        private const val NOTIFICATION_ID = 4101
        private const val UPDATE_INTERVAL_MS = 500L
        private const val TAG = "VaultTransferSvc"
        private const val MAX_ROUNDS = 5
        const val EXTRA_KIND = "kind"

        fun start(context: Context, action: String = ACTION_START, kind: TransferKind? = null) {
            // Plain startService from the foreground UI: the service promotes itself only when it copies bytes
            context.startService(
                Intent(context, VaultTransferService::class.java).setAction(action).also { i -> kind?.let { i.putExtra(EXTRA_KIND, it.name) } }
            )
        }
    }
}
