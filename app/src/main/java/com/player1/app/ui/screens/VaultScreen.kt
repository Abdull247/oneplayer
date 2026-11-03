package com.player1.app.ui.screens

import com.player1.app.ui.theme.secondaryTextAlpha
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import com.player1.app.ui.haptics.Button
import com.player1.app.ui.haptics.TextButton
import com.player1.app.ui.haptics.OutlinedButton
import com.player1.app.ui.haptics.IconButton
import com.player1.app.ui.haptics.rememberHaptics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.player1.app.MainApplication
import com.player1.app.security.LockoutPolicy
import com.player1.app.security.VaultAttempt
import com.player1.app.security.VaultCredentials
import com.player1.app.ui.adaptive.adaptiveGridCells
import com.player1.app.ui.adaptive.rememberWindowClass
import com.player1.app.ui.components.floatingBarReserve
import com.player1.app.ui.components.ActionScope
import com.player1.app.ui.components.FrostedHeaderScreen
import com.player1.app.ui.components.headerScrollPx
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.unit.Dp
import com.player1.app.ui.components.FrostedGlassAlertDialog
import com.player1.app.ui.components.DropdownMenuItem
import com.player1.app.ui.components.FrostedGlassDropdownMenu
import com.player1.app.ui.components.LocalTransferRunning
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.player1.app.ui.components.rememberVideoActionPerformer
import com.player1.app.viewmodel.MainViewModel
import com.player1.app.viewmodel.ReselectAction
import com.player1.app.viewmodel.decideReselect
import com.player1.app.ui.components.TabReselectEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.player1.app.ui.icons.P1Icons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    viewModel: MainViewModel,
    onNavigateToPlayer: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val app = context.applicationContext as MainApplication
    val credentials = remember { VaultCredentials(context.getSharedPreferences("vault_prefs", Context.MODE_PRIVATE)) }
    val scope = rememberCoroutineScope()

    var hasPin by remember { mutableStateOf(credentials.hasPin()) }
    val isAuthenticated by viewModel.vaultAuthenticated.collectAsStateWithLifecycle()
    val lockedVideos by viewModel.vaultVideos.collectAsStateWithLifecycle()
    val searchedVideos by viewModel.searchedVaultVideos.collectAsStateWithLifecycle()

    // Setup & Verification States
    var setupPhase by remember { mutableStateOf(1) } // 1: Enter PIN, 2: Confirm PIN, 3: Security Question Setup
    var tempPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var securityAnswer by remember { mutableStateOf("") }
    var pinInput by remember { mutableStateOf("") }
    var isForgotPassword by remember { mutableStateOf(false) }
    var forgotAnswerInput by remember { mutableStateOf("") }
    var isPinError by remember { mutableStateOf(false) }
    var isChecking by remember { mutableStateOf(false) }
    var lockoutRemainingMs by remember { mutableLongStateOf(credentials.remainingLockoutMs()) }
    val isLockedOut = lockoutRemainingMs > 0L

    // Count the lockout down on screen; the end time itself is persisted by VaultCredentials
    LaunchedEffect(isLockedOut) {
        while (isLockedOut) {
            delay(250)
            lockoutRemainingMs = credentials.remainingLockoutMs()
            if (lockoutRemainingMs <= 0L) break
        }
    }
    var setupError by remember { mutableStateOf("") }
    val performer = rememberVideoActionPerformer(viewModel, onPlay = onNavigateToPlayer)
    val haptics = rememberHaptics()

    val isSelectionMode by viewModel.isSelectionMode.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedVideoIds.collectAsStateWithLifecycle()

    LaunchedEffect(searchedVideos) {
        viewModel.setSelectionScope(isVault = true, visibleIds = searchedVideos.map { it.id })
    }

    BackHandler(isSelectionMode) {
        viewModel.clearSelection()
    }

    // The vault session is not ended here: entering the player also disposes this screen. MainActivity ends
    // the session on ON_STOP and when the user leaves the vault for any route other than the player.
    DisposableEffect(Unit) {
        onDispose { viewModel.clearSelection() }
    }

    if (!hasPin) {
        // SETUP FLOW
        PinEntrySurface(modifier = modifier) { topPadding ->
            when (setupPhase) {
                1 -> PinScreenLayout(
                    topPadding = topPadding,
                    info = { compact -> PinHeader(compact, "Create 4-Digit PIN", tempPin.length, isError = false) }
                ) { keySize, hGap, vGap, padding ->
                    PinKeypad(
                        keySize = keySize, horizontalGap = hGap, verticalGap = vGap, contentPadding = padding,
                        onDigitClick = { digit ->
                            if (tempPin.length < 4) {
                                tempPin += digit
                                if (tempPin.length == 4) {
                                    setupPhase = 2
                                }
                            }
                        },
                        onDeleteClick = {
                            if (tempPin.isNotEmpty()) {
                                tempPin = tempPin.dropLast(1)
                            }
                        }
                    )
                }
                2 -> PinScreenLayout(
                    topPadding = topPadding,
                    info = { compact ->
                        PinHeader(
                            compact, "Confirm 4-Digit PIN", confirmPin.length,
                            isError = setupError.isNotEmpty(),
                            message = setupError.ifEmpty { null }
                        )
                    }
                ) { keySize, hGap, vGap, padding ->
                    PinKeypad(
                        keySize = keySize, horizontalGap = hGap, verticalGap = vGap, contentPadding = padding,
                        onDigitClick = { digit ->
                            if (confirmPin.length < 4) {
                                confirmPin += digit
                                if (confirmPin.length == 4) {
                                    if (confirmPin == tempPin) {
                                        setupError = ""
                                        setupPhase = 3
                                    } else {
                                        haptics.reject()
                                        setupError = "PINs do not match. Start over."
                                        confirmPin = ""
                                        tempPin = ""
                                        setupPhase = 1
                                    }
                                }
                            }
                        },
                        onDeleteClick = {
                            if (confirmPin.isNotEmpty()) {
                                confirmPin = confirmPin.dropLast(1)
                            }
                        }
                    )
                }
                else -> PinFormLayout(topPadding) { compact ->
                    Text("Security Question", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(if (compact) 8.dp else 12.dp))
                    Text(
                        "Question: What was the name of your first pet?",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(if (compact) 8.dp else 16.dp))
                    OutlinedTextField(
                        value = securityAnswer,
                        onValueChange = { securityAnswer = it },
                        label = { Text("Answer") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "This answer will be used to recover access if you forget your PIN later.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        textAlign = TextAlign.Start,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(if (compact) 12.dp else 24.dp))
                    Button(
                        onClick = {
                            if (securityAnswer.trim().isNotEmpty()) {
                                val pin = tempPin
                                val answer = securityAnswer
                                scope.launch {
                                    withContext(Dispatchers.Default) { credentials.setCredentials(pin, answer) }
                                    hasPin = true
                                    viewModel.startVaultSession()
                                }
                            } else {
                                Toast.makeText(context, "Please enter an answer", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save & Finish")
                    }
                }
            }
        }
        return
    }

    if (!isAuthenticated) {
        // UNLOCK OR FORGOT PIN FLOW
        PinEntrySurface(modifier = modifier) { topPadding ->
            if (!isForgotPassword) {
                PinScreenLayout(
                    topPadding = topPadding,
                    info = { compact ->
                        PinHeader(
                            compact, "Enter PIN", pinInput.length,
                            isError = isPinError || isLockedOut,
                            message = if (isLockedOut) "Too many attempts. Try again in ${LockoutPolicy.formatRemaining(lockoutRemainingMs)}" else null
                        )
                    },
                    footer = {
                        TextButton(onClick = { isForgotPassword = true }) {
                            Text("Forgot PIN?")
                        }
                    }
                ) { keySize, hGap, vGap, padding ->
                    PinKeypad(
                        keySize = keySize, horizontalGap = hGap, verticalGap = vGap, contentPadding = padding,
                        onDigitClick = { digit ->
                            if (!isLockedOut && !isChecking && pinInput.length < 4) {
                                isPinError = false
                                pinInput += digit
                                if (pinInput.length == 4) {
                                    val attempt = pinInput
                                    isChecking = true
                                    scope.launch {
                                        val result = withContext(Dispatchers.Default) { credentials.checkPin(attempt) }
                                        isChecking = false
                                        pinInput = ""
                                        when (result) {
                                            VaultAttempt.Success -> { haptics.confirm(); viewModel.startVaultSession() }
                                            VaultAttempt.Wrong -> {
                                                haptics.reject()
                                                isPinError = true
                                                lockoutRemainingMs = credentials.remainingLockoutMs()
                                                if (lockoutRemainingMs <= 0L) {
                                                    Toast.makeText(context, "Incorrect PIN", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                            is VaultAttempt.Locked -> {
                                                haptics.reject()
                                                lockoutRemainingMs = result.remainingMs
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        onDeleteClick = {
                            if (pinInput.isNotEmpty()) {
                                pinInput = pinInput.dropLast(1)
                            }
                        }
                    )
                }
            } else {
                PinFormLayout(topPadding) { compact ->
                    Text("Forgot PIN", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(if (compact) 8.dp else 12.dp))
                    Text(
                        "Question: What was the name of your first pet?",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(if (compact) 8.dp else 16.dp))
                    OutlinedTextField(
                        value = forgotAnswerInput,
                        onValueChange = { forgotAnswerInput = it },
                        label = { Text("Answer") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (isLockedOut) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Too many attempts. Try again in ${LockoutPolicy.formatRemaining(lockoutRemainingMs)}",
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                    Spacer(modifier = Modifier.height(if (compact) 12.dp else 24.dp))
                    Button(
                        enabled = !isLockedOut && !isChecking,
                        onClick = {
                            val attempt = forgotAnswerInput
                            isChecking = true
                            scope.launch {
                                val result = withContext(Dispatchers.Default) { credentials.checkAnswer(attempt) }
                                isChecking = false
                                when (result) {
                                    VaultAttempt.Success -> {
                                        // Correct answer -> reset PIN
                                        isForgotPassword = false
                                        hasPin = false
                                        setupPhase = 1
                                        tempPin = ""
                                        confirmPin = ""
                                        securityAnswer = ""
                                        pinInput = ""
                                        forgotAnswerInput = ""
                                    }
                                    VaultAttempt.Wrong -> {
                                        haptics.reject()
                                        lockoutRemainingMs = credentials.remainingLockoutMs()
                                        if (lockoutRemainingMs <= 0L) {
                                            Toast.makeText(context, "Incorrect answer", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    is VaultAttempt.Locked -> {
                                        haptics.reject()
                                        lockoutRemainingMs = result.remainingMs
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Verify Answer")
                    }
                    Spacer(modifier = Modifier.height(if (compact) 4.dp else 12.dp))
                    TextButton(onClick = { isForgotPassword = false }) {
                        Text("Cancel")
                    }
                }
            }
        }
        return
    }

    // MAIN VAULT SCREEN (AUTHENTICATED)
    var overflowOpen by remember { mutableStateOf(false) }
    var confirmUnlockAll by remember { mutableStateOf(false) }
    val transferRunning = LocalTransferRunning.current
    val gridState = rememberLazyGridState()
    TabReselectEffect(viewModel, "vault") {
        val atTop = gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0
        if (decideReselect("vault", atTop = atTop, folderOpen = false, vaultAuthenticated = isAuthenticated) == ReselectAction.ScrollToTop) gridState.animateScrollToItem(0)
    }
    FrostedHeaderScreen(
        title = "Vault",
        modifier = modifier,
        scrollOffsetPx = { headerScrollPx(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset) },
        actions = {
            Box {
                IconButton(onClick = { overflowOpen = true }) {
                    Icon(P1Icons.MoreVert, contentDescription = "More", tint = MaterialTheme.colorScheme.onSurface)
                }
                FrostedGlassDropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Unlock all") },
                        leadingIcon = { Icon(P1Icons.LockOpen, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        enabled = lockedVideos.isNotEmpty() && !transferRunning,
                        onClick = {
                            overflowOpen = false
                            confirmUnlockAll = true
                        }
                    )
                }
            }
        }
    ) { topPadding ->
        if (confirmUnlockAll) {
            FrostedGlassAlertDialog(
                onDismissRequest = { confirmUnlockAll = false },
                properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
                title = { Text("Unlock all ${lockedVideos.size} videos?") },
                text = { Text("They will be restored to their original folders in the library.") },
                confirmButton = {
                    Button(onClick = {
                        confirmUnlockAll = false
                        viewModel.unlockAllVaultVideos()
                    }) { Text("Unlock all") }
                },
                dismissButton = { TextButton(onClick = { confirmUnlockAll = false }) { Text("Cancel") } }
            )
        }
        if (lockedVideos.isEmpty() || searchedVideos.isEmpty()) {
            val noMatches = lockedVideos.isNotEmpty()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        P1Icons.LockOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                        modifier = Modifier.size(80.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        if (noMatches) "No matching videos" else "Vault is empty",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = secondaryTextAlpha(0.6f))
                    )
                    if (!noMatches) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Long-press videos in the library to lock them",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = secondaryTextAlpha(0.4f))
                        )
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = adaptiveGridCells(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = topPadding + 12.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(searchedVideos, key = { it.id }) { video ->
                    val isSelected = selectedIds.contains(video.id)
                    VideoGridItem(
                        modifier = Modifier.animateItem(),
                        video = video,
                        app = app,
                        onAction = { performer.perform(it, listOf(video.id), ActionScope.Vault) },
                        isSelectionMode = isSelectionMode,
                        isSelected = isSelected,
                        onClick = {
                            if (isSelectionMode) {
                                viewModel.toggleSelection(video.id)
                            } else {
                                onNavigateToPlayer(video.id)
                            }
                        },
                        onLongClick = {
                            if (!isSelectionMode) {
                                viewModel.enterSelectionMode()
                                viewModel.toggleSelection(video.id)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun PinDots(
    length: Int,
    maxLength: Int = 4,
    isError: Boolean = false,
    modifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier
    ) {
        for (i in 0 until maxLength) {
            val filled = i < length
            val color = if (isError) {
                MaterialTheme.colorScheme.error
            } else if (filled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)
            }
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

@Composable
fun PinKeypad(
    onDigitClick: (String) -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
    keySize: Dp = 72.dp,
    horizontalGap: Dp = 24.dp,
    verticalGap: Dp = 16.dp,
    contentPadding: Dp = 16.dp
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("", "0", "delete")
    )
    val digitSize = (keySize.value * 0.33f).coerceIn(18f, 24f).sp
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(verticalGap),
        modifier = modifier.padding(contentPadding)
    ) {
        rows.forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(horizontalGap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                row.forEach { item ->
                    Box(
                        modifier = Modifier.size(keySize),
                        contentAlignment = Alignment.Center
                    ) {
                        if (item.isNotEmpty()) {
                            if (item == "delete") {
                                TextButton(
                                    onClick = onDeleteClick,
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(keySize)
                                ) {
                                    Text(
                                        "DEL",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { onDigitClick(item) },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(keySize),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.primary
                                    )
                                ) {
                                    Text(
                                        text = item,
                                        fontSize = digitSize,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Key diameter (dp) that fits a 3x4 keypad into [availableWidth] x [availableHeight] with [gap] between keys:
 * [maxKey] when there is room, shrinking down to [minKey] (the floor wins if the space is smaller still).
 * Pass Float.POSITIVE_INFINITY for an unbounded axis.
 */
internal fun keySizeFor(
    availableHeight: Float,
    availableWidth: Float,
    gap: Float,
    maxKey: Float = 72f,
    minKey: Float = 44f
): Float {
    val byHeight = (availableHeight - 3 * gap) / 4
    val byWidth = (availableWidth - 2 * gap) / 3
    return minOf(maxKey, byHeight, byWidth).coerceAtLeast(minKey)
}

/** Lock icon, title, PIN dots and an optional error / lockout line, centred. */
@Composable
private fun PinHeader(compact: Boolean, title: String, length: Int, isError: Boolean, message: String? = null) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            P1Icons.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(if (compact) 48.dp else 72.dp)
        )
        Spacer(modifier = Modifier.height(if (compact) 8.dp else 24.dp))
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(if (compact) 8.dp else 16.dp))
        PinDots(length = length, isError = isError)
        if (message != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                message,
                color = MaterialTheme.colorScheme.error,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * PIN screen. Short windows (landscape phones) get two panes: [info] and [footer] centred on the left, the
 * keypad on the right sized to the height left above the floating nav pill. Tall windows stack everything in
 * one column with the keypad width capped so tablets do not stretch it.
 */
@Composable
private fun PinScreenLayout(
    topPadding: Dp,
    info: @Composable (compact: Boolean) -> Unit,
    footer: @Composable () -> Unit = {},
    keypad: @Composable (keySize: Dp, horizontalGap: Dp, verticalGap: Dp, padding: Dp) -> Unit
) {
    if (rememberWindowClass().isShort) {
        val bottomReserve = floatingBarReserve()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = topPadding, bottom = bottomReserve)
                .padding(horizontal = 24.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) {
                info(true)
                footer()
            }
            BoxWithConstraints(
                contentAlignment = Alignment.Center,
                modifier = Modifier.weight(1f).fillMaxHeight().padding(vertical = 8.dp)
            ) {
                val gap = 8.dp
                val key = keySizeFor(maxHeight.value, maxWidth.value, gap.value).dp
                keypad(key, gap, gap, 0.dp)
            }
        }
    } else {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = topPadding)
                .padding(horizontal = 24.dp)
                .verticalScroll(rememberScrollState())
        ) {
            info(false)
            Spacer(modifier = Modifier.height(32.dp))
            BoxWithConstraints(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxWidth().widthIn(max = 320.dp)
            ) {
                val key = keySizeFor(Float.POSITIVE_INFINITY, maxWidth.value - 32f, 24f).dp
                keypad(key, 24.dp, 16.dp, 16.dp)
            }
            Spacer(modifier = Modifier.height(16.dp))
            footer()
        }
    }
}

/** Text-field PIN screens (security question, forgot PIN): one centred column that scrolls and clears the keyboard. */
@Composable
private fun PinFormLayout(topPadding: Dp, content: @Composable ColumnScope.(compact: Boolean) -> Unit) {
    val compact = rememberWindowClass().isShort
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(top = topPadding)
            .imePadding()
            .padding(horizontal = 24.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Icon(
            P1Icons.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(if (compact) 32.dp else 72.dp)
        )
        Spacer(modifier = Modifier.height(if (compact) 8.dp else 24.dp))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp)
        ) {
            content(compact)
        }
    }
}

/** PIN setup / unlock surface: no title or header, just the screen background and the system-bar insets. */
@Composable
private fun PinEntrySurface(modifier: Modifier = Modifier, content: @Composable (topPadding: Dp) -> Unit) {
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal).union(WindowInsets.systemBars.only(WindowInsetsSides.Bottom)))
    ) {
        content(statusBarTop)
    }
}
