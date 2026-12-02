package com.player1.app

import android.app.Application
import com.player1.app.playback.PlaybackHolder
import com.player1.app.playback.PlaybackPositionStore
import com.player1.app.repository.SettingsRepository
import com.player1.app.service.ThumbnailGenerator
import com.player1.app.service.VideoScanner
import com.player1.app.transfer.LibraryTransferEngine
import com.player1.app.transfer.PartJournal
import com.player1.app.vault.AndroidTransferPlatform
import com.player1.app.vault.TransferMode
import com.player1.app.vault.VaultStore
import com.player1.app.vault.VaultTransferEngine
import com.player1.app.vault.VaultTransfers
import android.os.StatFs
import java.io.File

class MainApplication : Application() {
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var videoScanner: VideoScanner
        private set
    lateinit var thumbnailGenerator: ThumbnailGenerator
        private set
    lateinit var playbackPositionStore: PlaybackPositionStore
        private set
    lateinit var playbackHolder: PlaybackHolder
        private set

    lateinit var vaultStore: VaultStore
        private set

    val vaultTransfers = VaultTransfers()

    lateinit var libraryTransferEngine: LibraryTransferEngine
        private set

    lateinit var vaultTransferEngine: VaultTransferEngine
        private set

    override fun onCreate() {
        super.onCreate()
        // The debug crash screen runs in its own process and needs none of the wiring below.
        if (isCrashReportProcess()) return
        installCrashReporting()
        vaultStore = VaultStore(File(filesDir, "hidden_vault"), sharedVaultDir(), { sharedListingTrusted() }).also { it.loadAsync() }
        settingsRepository = SettingsRepository(this, vaultStore)
        playbackPositionStore = PlaybackPositionStore(settingsRepository)
        playbackHolder = PlaybackHolder(this, playbackPositionStore, settingsRepository)
        videoScanner = VideoScanner(this)
        libraryTransferEngine = LibraryTransferEngine(this, playbackPositionStore, PartJournal(File(filesDir, "library_transfer_parts.txt")))
        thumbnailGenerator = ThumbnailGenerator(this)
        playbackHolder.onActiveChanged = { thumbnailGenerator.decodeThrottled = it }
        vaultTransferEngine = VaultTransferEngine(
            vaultStore, AndroidTransferPlatform(this, thumbnailGenerator, settingsRepository), vaultTransfers,
            freeSpace = { dir -> StatFs(generateSequence(dir) { it.parentFile }.first { it.exists() }.path).availableBytes }
        )
    }
}

/**
 * Whether listing the shared vault folder can be believed: all-files access on API 30+, the file transfer mode
 * (legacy storage permission) below. Otherwise a missing file cannot be told from a hidden one.
 */
private fun MainApplication.sharedListingTrusted(): Boolean {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) return android.os.Environment.isExternalStorageManager()
    return vaultTransferEngine.currentMode() == TransferMode.FILE
}

/** Hidden vault folder on the primary shared volume, used by the rename fast path (needs all-files access). */
@Suppress("DEPRECATION")
private fun sharedVaultDir(): File = File(android.os.Environment.getExternalStorageDirectory(), ".Player1Vault")

/** True in the standalone process that hosts the debug crash screen (see the debug source set). */
internal fun isCrashReportProcess(): Boolean {
    val name = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
        android.app.Application.getProcessName()
    } else {
        runCatching { File("/proc/self/cmdline").readText().substringBefore('\u0000') }.getOrDefault("")
    }
    return name.endsWith(":crash")
}
