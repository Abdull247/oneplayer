package com.player1.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.player1.app.ui.components.BrandIntro
import com.player1.app.ui.components.BrandIntroGate
import com.player1.app.ui.components.BrandLanding
import com.player1.app.ui.components.LocalBrandLanding
import androidx.fragment.app.FragmentActivity
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.player1.app.permissions.AllFilesAccess
import com.player1.app.ui.components.AllFilesAccessDialog
import com.player1.app.permissions.MediaPermissionState
import com.player1.app.permissions.MediaPermissions
import com.player1.app.ui.components.AdaptiveNavShell
import com.player1.app.ui.components.ChromeInsetBox
import com.player1.app.ui.components.LocalHazeState
import com.player1.app.ui.components.MiniPlayerHost
import com.player1.app.transfer.LibraryTransferState
import com.player1.app.ui.components.LocalTransferRunning
import com.player1.app.vault.VaultTransferState
import com.player1.app.ui.components.SecureWindowEffect
import com.player1.app.vault.VaultSessionRules
import com.player1.app.ui.screens.*
import com.player1.app.ui.screens.player.PlayerScreen
import com.player1.app.ui.motion.rememberMotion
import com.player1.app.ui.theme.LocalThemeReveal
import com.player1.app.ui.theme.Player1Theme
import com.player1.app.ui.theme.ThemeRevealHost
import com.player1.app.ui.theme.SyncRingColor
import com.player1.app.ui.theme.rememberThemeRevealController
import com.player1.app.viewmodel.MainViewModel
import dev.chrisbanes.haze.HazeState
import androidx.compose.runtime.CompositionLocalProvider

import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : FragmentActivity() {

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory(application)
    }

    private val deleteLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        // Handle approval and cancel alike: finish or roll back the pending operation, refresh, clear selection
        viewModel.onConsentResult(result.resultCode == android.app.Activity.RESULT_OK)
        viewModel.scanVideos()
        viewModel.clearSelection()
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refreshMediaPermission(afterRequest = true) }

    /** Set by the player screen while it is showing: gets hardware volume keys (true = up) and returns whether it consumed them. */
    var volumeKeyHandler: ((up: Boolean) -> Boolean)? = null

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP || keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN) {
            // During a call or other non-media audio mode the keys belong to the system
            val normal = (getSystemService(AUDIO_SERVICE) as android.media.AudioManager).mode == android.media.AudioManager.MODE_NORMAL
            if (normal && volumeKeyHandler?.invoke(keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP) == true) return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if ((keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP || keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN) && volumeKeyHandler != null) {
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // System splash (background only, no logo) on API 24-36; switches the window to Theme.Player1 once the first frame is drawn
        // The exit animation is dropped: the intro paints the same background under it, so the hand-off has no fade
        val splash = installSplashScreen()
        splash.setOnExitAnimationListener { it.remove() }
        val splashStart = android.os.SystemClock.uptimeMillis()
        var themeReady = false
        splash.setKeepOnScreenCondition { BrandIntroGate.holdSplash(themeReady, android.os.SystemClock.uptimeMillis() - splashStart) }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Rotations (opening a landscape video, leaving the player) crossfade instead of spinning a snapshot of the old screen
        window.attributes = window.attributes.apply {
            rotationAnimation = android.view.WindowManager.LayoutParams.ROTATION_ANIMATION_CROSSFADE
        }
        // Theme settings come from SharedPreferences synchronously, so the first composed frame already has the real theme
        viewModel.appSettings.value
        themeReady = true
        // The branded intro runs once per process, never over an "Open with" launch or a restored session
        val showIntro = BrandIntroGate.take(
            restoredState = savedInstanceState != null,
            viewIntent = intent?.action == Intent.ACTION_VIEW,
            animationsOn = animationsEnabled()
        )
        
        val app = application as MainApplication
        refreshMediaPermission(afterRequest = false)
        if (savedInstanceState == null && viewModel.mediaPermission.value != MediaPermissionState.GRANTED) requestMediaPermission()
        // A recreated activity must not replay the intent that started it
        if (savedInstanceState == null) handleViewIntent(intent)

        val lifecycleObserver = androidx.lifecycle.LifecycleEventObserver { _, event ->
            // A rotation recreates the activity (ON_STOP too) but is not leaving the app: keep the session
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP && !isChangingConfigurations) {
                viewModel.endVaultSession()
            }
        }
        lifecycle.addObserver(lifecycleObserver)

        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                viewModel.deleteRequests.collect { intentSender ->
                    val intentSenderRequest = IntentSenderRequest.Builder(intentSender).build()
                    deleteLauncher.launch(intentSenderRequest)
                }
            }
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                viewModel.uiMessages.collect { message ->
                    android.widget.Toast.makeText(this@MainActivity, message, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }

        setContent {
            val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()

            val themeReveal = rememberThemeRevealController(
                listOf(appSettings.themePreset, appSettings.themeMode, appSettings.amoledBlack, appSettings.customSeedColor)
            )
            ThemeRevealHost(themeReveal) {
            Player1Theme(
                themePreset = appSettings.themePreset,
                themeMode = appSettings.themeMode,
                amoledBlack = appSettings.amoledBlack,
                customSeedColor = appSettings.customSeedColor,
                holdSystemBars = themeReveal.isRevealing
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    themeReveal.SyncRingColor(MaterialTheme.colorScheme.primary)
                    val hazeState = remember { HazeState() }
                    val transferState by viewModel.transferState.collectAsStateWithLifecycle()
                    val libraryTransfer by viewModel.libraryTransferState.collectAsStateWithLifecycle()
                    CompositionLocalProvider(
                        LocalThemeReveal provides themeReveal,
                        LocalHazeState provides hazeState,
                        com.player1.app.ui.haptics.LocalHapticsEnabled provides appSettings.hapticFeedback,
                        LocalTransferRunning provides (transferState is VaultTransferState.Running || libraryTransfer !is LibraryTransferState.Idle)
                    ) {
                        val navController = rememberNavController()
                    val navBackStackEntry by navController.currentBackStackEntryAsState()
                    val currentRoute = navBackStackEntry?.destination?.route ?: "library"

                    // Selection and search never survive a screen change (library <-> vault etc.)
                    LaunchedEffect(currentRoute) {
                        viewModel.clearSelection()
                        viewModel.closeSearch()
                    }

                    // The vault session ends when the user leaves the vault for anything but the player
                    val rawRoute = navBackStackEntry?.destination?.route
                    LaunchedEffect(rawRoute) {
                        if (!VaultSessionRules.routeKeepsSession(rawRoute)) viewModel.endVaultSession()
                    }

                    val lastId by viewModel.resumeVideoId.collectAsStateWithLifecycle()

                    // The resume question (if any) is asked inside the player
                    val playVideoWithResumeCheck: (String) -> Unit = { id ->
                        com.player1.app.playback.StartTrace.begin { "tap player/$id" }
                        navController.navigate("player/$id")
                    }

                    // Links and "Open with" Uris. Already in the player: the one controller switches video and the
                    // screen follows it; otherwise the player route opens.
                    LaunchedEffect(Unit) {
                        viewModel.openRequests.collect { id ->
                            val inPlayer = navController.currentDestination?.route?.startsWith("player/") == true
                            val item = viewModel.transientVideo.value
                            val controller = app.playbackHolder.peek()
                            if (inPlayer && controller != null && item != null && item.id == id) {
                                controller.open(item, viewModel.getVideoSubtitleConfig(id), viewModel.playerSettings.value.resumeMode)
                            } else {
                                navController.navigate("player/$id")
                            }
                        }
                    }

                    val onNavigate: (String) -> Unit = { route ->
                        if (route == "resume") {
                            val id = lastId
                            if (id != null) navController.navigate("player/$id")
                        } else if (route == "settings" && navController.currentDestination?.route == "settings/theme") {
                            // Back to the Settings entry underneath instead of stacking a second one
                            if (!navController.popBackStack("settings", inclusive = false)) navController.navigate(route) { launchSingleTop = true }
                        } else {
                            navController.navigate(route) { launchSingleTop = true }
                        }
                    }

                    val motion = rememberMotion()
                    // Pill/rail, search bar and selection bar live outside the NavHost, so a tab switch only crossfades
                    // the screen. Only the player is full-screen: the chrome fades out there.
                    val showChrome = currentRoute in setOf("library", "vault", "settings", "settings/theme", "customize", "customize/theme")
                    // The intro lands on the real Play button / Resume mark; the app is composed underneath from the start
                    var introVisible by remember { mutableStateOf(showIntro) }
                    val landing = remember { BrandLanding(active = showIntro) }
                    Box(modifier = Modifier.fillMaxSize()) {
                        CompositionLocalProvider(LocalBrandLanding provides if (introVisible) landing else null) {
                        AdaptiveNavShell(
                            viewModel, currentRoute, showChrome = showChrome, onNavigate = onNavigate,
                            overlay = { chromeStart, chromeBottom ->
                                MiniPlayerHost(
                                    holder = app.playbackHolder,
                                    viewModel = viewModel,
                                    currentRoute = currentRoute,
                                    chromeStart = chromeStart,
                                    chromeBottom = chromeBottom,
                                    onExpand = { id -> navController.navigate("player/$id") }
                                )
                            }
                        ) {
                        androidx.navigation.compose.NavHost(
                            navController = navController,
                            startDestination = "library",
                            enterTransition = { androidx.compose.animation.fadeIn(motion.standard()) },
                            exitTransition = { androidx.compose.animation.fadeOut(motion.standard()) },
                            popEnterTransition = { androidx.compose.animation.fadeIn(motion.standard()) },
                            popExitTransition = { androidx.compose.animation.fadeOut(motion.standard()) }
                        ) {
                            composable("library") {
                                ChromeInsetBox {
                                    LibraryScreen(
                                        viewModel,
                                        onNavigateToPlayer = playVideoWithResumeCheck,
                                        onRequestPermission = ::requestMediaPermission,
                                        onOpenAppSettings = ::openAppSettings
                                    )
                                }
                            }

                            composable("vault") {
                                // PIN setup and entry screens included: blank in Recents, no screenshots
                                SecureWindowEffect()
                                ChromeInsetBox {
                                    VaultScreen(viewModel, onNavigateToPlayer = playVideoWithResumeCheck)
                                }
                            }
                            composable("settings") {
                                ChromeInsetBox {
                                    SettingsScreen(
                                        viewModel = viewModel,
                                        onNavigateToThemePicker = { navController.navigate("settings/theme") }
                                    )
                                }
                            }
                            composable("settings/theme") {
                                ChromeInsetBox {
                                    ThemePickerScreen(viewModel, onBack = { navController.popBackStack() })
                                }
                            }
                            // Redirects for back stacks saved before the Customize screens were folded into Settings; keep for a few releases
                            composable("customize") {
                                LaunchedEffect(Unit) {
                                    navController.navigate("settings") { popUpTo("customize") { inclusive = true } }
                                }
                            }
                            composable("customize/theme") {
                                LaunchedEffect(Unit) {
                                    navController.navigate("settings/theme") { popUpTo("customize/theme") { inclusive = true } }
                                }
                            }
                            composable(
                                route = "player/{videoId}",
                                arguments = listOf(navArgument("videoId") { type = NavType.StringType })
                            ) { backStackEntry ->
                                val videoId = backStackEntry.arguments?.getString("videoId") ?: ""
                                PlayerScreen(
                                    videoId = videoId,
                                    viewModel = viewModel,
                                    onBack = { navController.popBackStack() }
                                )
                            }
                        }
                        }
                        }

                        val allFilesPrompt by viewModel.allFilesPrompt.collectAsStateWithLifecycle()
                        if (introVisible) BrandIntro(landing = landing, onFinished = { introVisible = false })
                        if (allFilesPrompt) {
                            AllFilesAccessDialog(
                                onAllow = {
                                    viewModel.onAllFilesPromptAllow()
                                    AllFilesAccess.openSettings(this@MainActivity)
                                },
                                onNotNow = viewModel::onAllFilesPromptDecline
                            )
                        }
                    }
                }
                }
            }
            }
        }
    }

    /** False when the system animator scale is 0 or battery saver is on: the intro is skipped then. */
    private fun animationsEnabled(): Boolean {
        val scale = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val saver = (getSystemService(POWER_SERVICE) as android.os.PowerManager).isPowerSaveMode
        return scale > 0f && !saver
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleViewIntent(intent)
    }

    /** "Open with" from a browser, file manager or another app: plays the Uri as a transient item, outside the library. */
    private fun handleViewIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        // Reopened from Recents: the intent is old, do not replay it
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val data = intent.data ?: return
        val scheme = data.scheme?.lowercase()
        if (scheme !in setOf("http", "https", "rtsp", "content", "file")) return
        val type = intent.type?.lowercase()
        if (scheme == "file") {
            // Never play the app's own private data (vault, prefs) through an external Uri
            val inPrivateDir = try {
                val path = java.io.File(data.path ?: return).canonicalPath
                val dataDir = java.io.File(applicationInfo.dataDir).canonicalPath
                path == dataDir || path.startsWith(dataDir + java.io.File.separator)
            } catch (_: java.io.IOException) {
                true
            }
            if (inPrivateDir) return
        }
        if (scheme == "content") {
            lifecycleScope.launch {
                val name = withContext(kotlinx.coroutines.Dispatchers.IO) {
                    try {
                        contentResolver.query(data, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { if (it.moveToFirst()) it.getString(0) else null }
                    } catch (_: Exception) {
                        null
                    }
                }
                viewModel.openStream(data.toString(), type, name?.takeIf { it.isNotBlank() })
            }
        } else {
            viewModel.openStream(data.toString(), type)
        }
    }

    /**
     * Registered by the player screen while it is visible and playing (API 26-30 only: from API 31
     * the auto-enter PiP params do this). Enters Picture-in-Picture when the user leaves via Home.
     */
    var pipRequest: (() -> Unit)? = null

    // Files changed outside the app (or by it) while visible; the ViewModel debounces and coalesces
    private val videoObserver = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            viewModel.requestAutoRefresh()
        }
    }

    override fun onStart() {
        super.onStart()
        contentResolver.registerContentObserver(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, videoObserver)
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(videoObserver)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // Also covers returning from the system Settings screen after granting access there
        refreshMediaPermission(afterRequest = false)
        viewModel.requestAutoRefresh()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) pipRequest?.invoke()
    }

    override fun onDestroy() {
        // Leaving for good (not a configuration change): the player must not outlive the activity,
        // unless background playback is playing; PlaybackService.onTaskRemoved ends that case
        if (isFinishing) {
            (application as MainApplication).playbackHolder.releaseIfIdle()
        }
        super.onDestroy()
    }

    private fun requestMediaPermission() {
        permissionLauncher.launch(MediaPermissions.required())
    }

    /**
     * Re-reads the permission. [afterRequest] is true when called from a request result: a denial with no rationale
     * left to show means the system will not prompt again, so the user must go through Settings.
     */
    private fun refreshMediaPermission(afterRequest: Boolean) {
        val state = when {
            MediaPermissions.isGranted(this) -> MediaPermissionState.GRANTED
            afterRequest && MediaPermissions.required().any {
                checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED &&
                    !shouldShowRequestPermissionRationale(it)
            } -> MediaPermissionState.PERMANENTLY_DENIED
            afterRequest -> MediaPermissionState.DENIED
            // A plain re-check (ON_RESUME) must not forget a known permanent denial
            viewModel.mediaPermission.value == MediaPermissionState.PERMANENTLY_DENIED -> MediaPermissionState.PERMANENTLY_DENIED
            else -> MediaPermissionState.DENIED
        }
        viewModel.setMediaPermission(state)
    }

    private fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            android.widget.Toast.makeText(this, "Could not open settings", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
}
