package com.player1.app.ui.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import com.player1.app.transfer.LibraryTransferState
import com.player1.app.vault.TransferText
import com.player1.app.vault.VaultTransferState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.abs
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.vector.ImageVector
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.player1.app.viewmodel.hasFolders
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.player1.app.viewmodel.MainViewModel
import com.player1.app.ui.adaptive.FloatingBarMaxWidth
import com.player1.app.ui.adaptive.FloatingBarSidePadding
import com.player1.app.ui.adaptive.rememberWindowClass
import com.player1.app.ui.motion.Motion
import com.player1.app.ui.motion.rememberMotion
import com.player1.app.ui.components.hazeSource
import dev.chrisbanes.haze.HazeState
import com.player1.app.ui.icons.P1Icons

data class NavDestination(
    val icon: ImageVector,
    /** Filled variant shown (in the theme colour) while the item is active; null for the centre play button. */
    val activeIcon: ImageVector?,
    val label: String,
    val route: String
)

/** Pill order, left to right; "resume" is the raised centre play button, not a tab. The rail shows [railDestinations]. */
val destinations = listOf(
    NavDestination(P1Icons.Library, P1Icons.LibraryActive, "Library", "library"),
    NavDestination(P1Icons.Lock, P1Icons.VaultActive, "Vault", "vault"),
    NavDestination(P1Icons.Play, null, "Resume last video", "resume"),
    NavDestination(P1Icons.Search, P1Icons.SearchActive, "Search", "search"),
    NavDestination(P1Icons.Settings, P1Icons.SettingsActive, "Settings", "settings")
)

/** Rail order, top to bottom: Resume is a general item at the top of the one group. */
private val railDestinations = listOf(
    NavDestination(P1Icons.Play, null, "Resume", "resume"),
    destinations[0], destinations[1], destinations[3], destinations[4]
)

/** Wide-layout rail container width; wide-layout content is inset by this. */
private val RailWidth: Dp = 92.dp
private val RailItemHeight: Dp = 72.dp
/** Scale the selected icon dips to on a tab re-tap before the spring brings it back. */
private const val NavPulseFrom = 0.82f
/** Scale a newly selected icon pops from. */
private const val NavPopFrom = 0.85f
/** Phone pill: four icon slots plus the centre gap for the play button; the same width on tablets in portrait. */
private val PillMaxWidth: Dp = 330.dp

/** What occupies the floating bottom area; swaps between these morph (fade + 8dp slide) instead of cutting. */
private enum class BottomBar { Pill, Search, Selection }

/**
 * Index of the active nav item: the search button while the search bar is showing, otherwise the current tab
 * (the route does not change when search opens, so closing search restores the previous tab). -1 when none matches.
 */
internal fun navActiveIndex(routes: List<String>, currentRoute: String, searchActive: Boolean): Int =
    routes.indexOf(if (searchActive) "search" else currentRoute)

/** Recipe of the springy selector pill (SpringySegmentedRow): flat, translucent and neutral (no border, no gloss), with a faint inner shadow at the top edge so it reads as slightly recessed glass. */
internal object NavIndicatorSpec {
    /** White fill in dark mode. */
    const val DarkFillAlpha = 0.12f
    /** onSurface fill in light mode. */
    const val LightFillAlpha = 0.10f
    const val DarkShadowAlpha = 0.30f
    const val LightShadowAlpha = 0.12f
    /** Share of the indicator's height the inner shadow fades over. */
    const val ShadowDepth = 0.55f
    /** Extra length along the travel axis and lost thickness across it at full speed. */
    const val Stretch = 0.35f
    const val Squash = 0.08f
    /** Distance to the target (item units) at which the stretch peaks. */
    const val StretchDistance = 1.5f
    /** How far past the first/last option the selector may bounce (item units). */
    const val PillOvershoot = 0.2f
}

internal class NavIndicatorColors(val fill: Color, val innerShadow: Color)

/** Very slight theme-colour hint (primary at 5% light / 7% dark), flat, no stroke: blended into nav glass and selector pills. */
object ThemeHint {
    const val LightAlpha = 0.05f
    const val DarkAlpha = 0.07f
}

internal fun themeHintColor(primary: Color, isDark: Boolean): Color =
    if (primary == Color.Unspecified) Color.Transparent
    else primary.copy(alpha = if (isDark) ThemeHint.DarkAlpha else ThemeHint.LightAlpha)

/** [primary] (when given) adds the theme hint to the fill. */
internal fun navIndicatorColors(onSurface: Color, isDark: Boolean, primary: Color = Color.Unspecified): NavIndicatorColors {
    val hint = themeHintColor(primary, isDark)
    return if (isDark) NavIndicatorColors(
        fill = hint.compositeOver(Color.White.copy(alpha = NavIndicatorSpec.DarkFillAlpha)),
        innerShadow = Color.Black.copy(alpha = NavIndicatorSpec.DarkShadowAlpha)
    ) else NavIndicatorColors(
        fill = hint.compositeOver(onSurface.copy(alpha = NavIndicatorSpec.LightFillAlpha)),
        innerShadow = Color.Black.copy(alpha = NavIndicatorSpec.LightShadowAlpha)
    )
}

/** 0 at rest, 1 when the selector is [NavIndicatorSpec.StretchDistance] or more away from its target. */
internal fun navIndicatorStretch(position: Float, target: Float): Float =
    (abs(position - target) / NavIndicatorSpec.StretchDistance).coerceIn(0f, 1f)


/**
 * Pill / rail / search bar / selection bar around the screen content. The shell sits OUTSIDE the animated NavHost
 * [content], so a tab switch only crossfades the screen. [showChrome] is false on full-screen routes (player,
 * player), where the chrome fades out and the content takes the whole window.
 */
@Composable
fun AdaptiveNavShell(
    viewModel: MainViewModel,
    currentRoute: String,
    showChrome: Boolean,
    onNavigate: (String) -> Unit,
    overlay: @Composable (chromeStart: Dp, chromeBottom: Dp) -> Unit = { _, _ -> },
    content: @Composable () -> Unit
) {
    val hazeState = LocalHazeState.current
    val isSelectionMode by viewModel.isSelectionMode.collectAsStateWithLifecycle()
    val isWide = rememberWindowClass().showRail
    val lastResumableVideoId by viewModel.resumeVideoId.collectAsStateWithLifecycle()
    val isSearchOpen by viewModel.isSearchOpen.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val vaultAuthenticated by viewModel.vaultAuthenticated.collectAsStateWithLifecycle()
    val libraryTab by viewModel.libraryTab.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val motion = rememberMotion()

    // Re-tapping the active tab emits a reselect event instead of navigating; the icon pulses on it.
    // The scale is read only in draw/graphicsLayer lambdas, so the pulse never recomposes the bar.
    val pulse = remember { Animatable(1f) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.tabReselects.collectLatest {
                pulse.snapTo(NavPulseFrom)
                pulse.animateTo(1f, Motion.indicator())
            }
        }
    }
    val navigate: (String) -> Unit = { route ->
        if (route == currentRoute && route != "resume") viewModel.onTabReselected(route) else onNavigate(route)
    }
    val pulseScale: () -> Float = { pulse.value }

    // Search applies to the screen the user is on; the theme picker has nothing to search
    val onSearchClick = {
        when {
            currentRoute == "library" || currentRoute == "settings" -> viewModel.openSearch()
            currentRoute == "vault" && vaultAuthenticated -> viewModel.openSearch()
            currentRoute == "vault" -> Toast.makeText(context, "Unlock the vault to search", Toast.LENGTH_SHORT).show()
            else -> Toast.makeText(context, "Nothing to search here", Toast.LENGTH_SHORT).show()
        }
    }
    val searchPlaceholder = when (currentRoute) {
        "settings" -> "Search settings"
        "vault" -> "Search vault"
        else -> if (libraryTab.hasFolders) "Search folders and videos" else "Search videos"
    }
    // Hidden during selection (the selection bar takes the spot) and when the vault gets locked again
    val showSearchBar = isSearchOpen && !isSelectionMode && (currentRoute != "vault" || vaultAuthenticated)
    val imeModifier = if (isSearchOpen) Modifier.imePadding() else Modifier
    val bottomBar = when {
        isSelectionMode -> BottomBar.Selection
        showSearchBar -> BottomBar.Search
        else -> BottomBar.Pill
    }
    val slidePx = with(LocalDensity.current) { 8.dp.roundToPx() }
    // Wide-layout content starts after the rail
    val railInset = RailWidth

    // The theme picker is a Settings sub-screen: the Settings tab stays active there
    val tabRoute = if (currentRoute == "settings/theme") "settings" else currentRoute
    val activeIndex = navActiveIndex(destinations.map { it.route }, tabRoute, bottomBar == BottomBar.Search)
    val railSelectedRoute = if (isSelectionMode) null else destinations.getOrNull(activeIndex)?.route

    val transfer by viewModel.transferState.collectAsStateWithLifecycle()
    val libraryTransfer by viewModel.libraryTransferState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    TransferSnackbars(transfer, showChrome, snackbarHostState, viewModel)

    // Fade + 8dp vertical slide at Standard; the container snaps to the new size, children stay bottom-aligned.
    // On the wide layout there is no pill, so the Pill state is empty there.
    val bottomBarSwap: @Composable (Modifier, Boolean) -> Unit = { modifier, showPill ->
        Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        SnackbarHost(snackbarHostState, modifier = Modifier.padding(horizontal = FloatingBarSidePadding))
        val copying = (libraryTransfer as? LibraryTransferState.Working)?.takeIf { it.copying }
        if (copying != null && currentRoute == "library") {
            LibraryTransferBar(
                state = copying,
                onCancel = viewModel::cancelLibraryTransfer,
                modifier = Modifier.widthIn(max = FloatingBarMaxWidth + FloatingBarSidePadding * 2)
            )
        }
        val running = transfer as? VaultTransferState.Running
        if (running != null && (currentRoute == "library" || currentRoute == "vault")) {
            VaultTransferBar(
                state = running,
                onCancel = viewModel::cancelTransfer,
                modifier = Modifier.widthIn(max = FloatingBarMaxWidth + FloatingBarSidePadding * 2)
            )
        }
        if ((running != null || copying != null) && bottomBar == BottomBar.Pill && !showPill) Spacer(Modifier.height(16.dp))
        AnimatedContent(
            targetState = bottomBar,
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.BottomCenter,
            transitionSpec = {
                (fadeIn(motion.standardEnter()) + slideInVertically(motion.standardEnter()) { slidePx }) togetherWith
                    (fadeOut(motion.standardExit()) + slideOutVertically(motion.standardExit()) { slidePx }) using
                    SizeTransform(clip = false) { _, _ -> snap() }
            },
            label = "bottomBarSwap"
        ) { state ->
            // The wrapper loosens the fixed width AnimatedContent passes down, so each bar can cap itself and centre
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                when (state) {
                    BottomBar.Selection -> SelectionNavBar(
                        viewModel = viewModel,
                        isVault = currentRoute == "vault",
                        modifier = Modifier.widthIn(max = FloatingBarMaxWidth + FloatingBarSidePadding * 2)
                    )
                    BottomBar.Search -> BottomSearchBar(
                        query = searchQuery,
                        placeholder = searchPlaceholder,
                        onQueryChange = viewModel::setSearchQuery,
                        onClose = viewModel::closeSearch,
                        backEnabled = bottomBar == BottomBar.Search,
                        modifier = Modifier.widthIn(max = FloatingBarMaxWidth + 32.dp)
                    )
                    BottomBar.Pill -> if (showPill) {
                        NavPill(
                            hazeState = hazeState,
                            selectedIndex = activeIndex,
                            resumeEnabled = lastResumableVideoId != null,
                            onSearchClick = onSearchClick,
                            pulseScale = pulseScale,
                            onNavigate = navigate
                        )
                    } else {
                        Spacer(modifier = Modifier)
                    }
                }
            }
        }
        }
    }

    // content() is composed from exactly one place, so rotating/resizing across the wide threshold keeps the NavHost
    // (and the player) alive; only the overlays below change with isWide
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (showChrome) Modifier.hazeSource(hazeState) else Modifier)
        ) {
            // One ambient layer for every screen (behind the content, inside the haze source so glass blurs it);
            // it is dropped, not just hidden, on the player so it never animates behind video
            AnimatedVisibility(
                visible = !currentRoute.startsWith("player"),
                enter = fadeIn(motion.standardEnter()),
                exit = fadeOut(motion.standardExit())
            ) {
                AmbientBackground()
            }
            // Constant per layout (not per route): chrome destinations apply it themselves via ChromeInsetBox
            // The IME inset applies to the content only; the ambient above stays full size
            Box(modifier = Modifier.fillMaxSize().then(imeModifier)) {
                CompositionLocalProvider(LocalChromeInset provides if (isWide) railInset else 0.dp) {
                    content()
                }
            }
        }

        if (isWide) {
            // The rail floats over the haze source (same recipe as the pill)
            AnimatedVisibility(
                visible = showChrome,
                enter = fadeIn(motion.standardEnter()),
                exit = fadeOut(motion.standardExit()),
                modifier = Modifier.align(Alignment.CenterStart).fillMaxHeight()
            ) {
                Row(modifier = Modifier.fillMaxHeight()) {
                    NavRail(
                        hazeState = hazeState,
                        selectedRoute = railSelectedRoute,
                        isSelectionMode = isSelectionMode,
                        resumeEnabled = lastResumableVideoId != null,
                        onSearchClick = onSearchClick,
                        pulseScale = pulseScale,
                        onNavigate = navigate
                    )
                }
            }
            AnimatedVisibility(
                visible = showChrome,
                enter = fadeIn(motion.standardEnter()),
                exit = fadeOut(motion.standardExit()),
                modifier = Modifier.fillMaxSize().padding(start = railInset)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    bottomBarSwap(Modifier.align(Alignment.BottomCenter), false)
                }
            }
        } else {
            AnimatedVisibility(
                visible = showChrome,
                enter = fadeIn(motion.standardEnter()),
                exit = fadeOut(motion.standardExit()),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                // The floating pill is hidden while searching so it never overlaps the bar
                bottomBarSwap(Modifier, true)
            }
        }

        // Floating overlay (the mini player): above the content and the bars, below the dialogs. It is told how much room
        // the rail (start) or the pill (bottom) takes.
        overlay(if (isWide) railInset else 0.dp, if (isWide) 0.dp else floatingBarReserve())

        // Details, delete confirmation and rename: one set of dialogs for every menu and the selection bar
        VideoActionDialogs(viewModel)
    }
}

/**
 * Runs [onReselect] whenever the active tab [route] is tapped again, while the screen is at least STARTED.
 * Taps are not replayed, so a screen that is recreated never reacts to an old one.
 */
@Composable
fun TabReselectEffect(viewModel: MainViewModel, route: String, onReselect: suspend () -> Unit) {
    val current by rememberUpdatedState(onReselect)
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, route, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // Child coroutine: a cancelled scroll must not end the collector
            viewModel.tabReselects.collect { if (it == route) launch { current() } }
        }
    }
}

/** Start inset the shell reserves for the wide-layout rail; read only by [ChromeInsetBox]. */
val LocalChromeInset = compositionLocalOf { 0.dp }

/** Wraps a chrome destination (library, vault, settings, theme picker) so it clears the rail on wide layouts. */
@Composable
fun ChromeInsetBox(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(start = LocalChromeInset.current)) {
        content()
    }
}

/** Icon tint of a nav item: theme colour when active, onSurfaceVariant otherwise, dimmed when disabled; cross-fades at Standard. */
@Composable
private fun navItemTint(selected: Boolean, enabled: Boolean, dimDisabled: Float): Color {
    val motion = rememberMotion()
    val target = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = dimDisabled)
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val tint by animateColorAsState(target, motion.standard(), label = "navIconTint")
    return tint
}

/**
 * One nav item: icon only on the pill, icon plus a small label on the rail ([showLabel]); the filled variant in the theme colour while active, the two-tone icon otherwise.
 * Becoming active springs the icon from [NavPopFrom] to 1; the re-tap pulse is added on top. Both scales are read at
 * draw time only. The whole [modifier] box (given its full slot size by the caller) is the touch target.
 */
@Composable
private fun NavItem(
    dest: NavDestination,
    selected: Boolean,
    enabled: Boolean,
    dimDisabled: Float,
    pulseScale: () -> Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = false
) {
    val tint = navItemTint(selected, enabled, dimDisabled)
    val pop = remember { Animatable(1f) }
    LaunchedEffect(selected) {
        if (selected) {
            pop.snapTo(NavPopFrom)
            pop.animateTo(1f, Motion.indicator())
        } else pop.snapTo(1f)
    }
    Box(
        modifier = modifier.selectable(
            selected = selected,
            enabled = enabled,
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            role = Role.Tab,
            onClick = onClick
        ),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (dest.route == "resume") {
                // The brand mark stands in for the Resume icon on the rail; dimmed with the label when nothing resumes
                // The intro lands on this mark; it stays hidden until the intro hands over
                val landing = LocalBrandLanding.current
                val ownAlpha = if (enabled) 1f else dimDisabled
                OnePlayMark(
                    size = 24.dp,
                    optical = true,
                    modifier = Modifier
                        .brandLandingTarget(landing, markShare = 1f, circle = false, alpha = ownAlpha)
                        .graphicsLayer { alpha = ownAlpha * (landing?.reveal() ?: 1f) }
                )
            } else Icon(
                imageVector = if (selected) dest.activeIcon ?: dest.icon else dest.icon,
                contentDescription = if (showLabel) null else dest.label,
                tint = tint,
                modifier = Modifier.size(if (showLabel) 24.dp else 26.dp).graphicsLayer {
                    val s = pop.value * (if (selected) pulseScale() else 1f)
                    scaleX = s
                    scaleY = s
                }
            )
            if (showLabel) {
                Text(
                    text = dest.label,
                    color = tint,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

/**
 * The raised centre play button (resume the last video): the same Bars glass and 1 dp outline as the pill around it, with
 * the oneplayer mark. Springs smaller while pressed; dimmed and not clickable when [enabled] is false.
 */
@Composable
private fun PlayCircle(
    hazeState: HazeState?,
    size: Dp,
    enabled: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, Motion.indicator(), label = "playPress")
    // The intro lands on this button (circle = the button, mark = half of it); it stays hidden until the intro hands over
    val landing = LocalBrandLanding.current
    val ownAlpha = if (enabled) 1f else 0.38f
    Box(
        modifier = modifier
            .size(size)
            .brandLandingTarget(landing, markShare = 0.5f, circle = true, alpha = ownAlpha)
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = ownAlpha * (landing?.reveal() ?: 1f) }
            .frostedGlass(hazeState = hazeState, tier = GlassTier.Bars, shape = CircleShape)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        OnePlayMark(size = size * 0.5f, optical = true)
    }
}

/**
 * Floating bottom pill: four icons and, in the middle, the raised play button. The glass curves around the button in a
 * smooth notch ([NotchedBarShape]). No labels, no sliding indicator.
 */
@Composable
private fun NavPill(
    hazeState: HazeState?,
    selectedIndex: Int,
    resumeEnabled: Boolean,
    onSearchClick: () -> Unit,
    pulseScale: () -> Float,
    onNavigate: (String) -> Unit
) {
    val haptics = com.player1.app.ui.haptics.rememberHaptics()
    val raise = floatingBarRaise()
    val barHeight = floatingBarHeight()
    val buttonSize = floatingBarRaisedButtonSize()
    val shape = remember(buttonSize, raise) { NotchedBarShape(buttonDiameter = buttonSize, raise = raise) }
    val select: (String) -> Unit = { route ->
        haptics.tap()
        if (route == "search") onSearchClick() else onNavigate(route)
    }

    // The bump lives inside this box (not above it) so it is hit-testable; the top gap is reduced by what the bump takes
    Box(
        modifier = Modifier
            .widthIn(max = PillMaxWidth + FloatingBarSidePadding * 2)
            .fillMaxWidth()
            .padding(start = FloatingBarSidePadding, end = FloatingBarSidePadding, top = (floatingBarTopGap() - raise).coerceAtLeast(0.dp), bottom = floatingBarBottomGap())
            .height(barHeight + raise)
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(barHeight)
                .frostedGlass(hazeState = hazeState, tier = GlassTier.Bars, shape = shape)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEachIndexed { index, dest ->
                if (dest.route == "resume") {
                    // Room for the button and the notch gap around it
                    Spacer(Modifier.width(buttonSize + PlayButtonNotchGap * 2 + 4.dp))
                } else {
                    // The whole slot (full pill height) is the touch target, so it is >= 48dp without changing the look
                    NavItem(
                        dest = dest,
                        selected = index == selectedIndex,
                        enabled = true,
                        dimDisabled = 0.38f,
                        pulseScale = pulseScale,
                        onClick = { select(dest.route) },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }
        }
        PlayCircle(
            hazeState = hazeState,
            size = buttonSize,
            enabled = resumeEnabled,
            label = "Resume last video",
            onClick = { select("resume") },
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }
}

/**
 * Wide-layout rail: Resume, Library, Vault, Search and Settings as one evenly spaced group of icon + label items, centred
 * in the height (scrolls when the window is too short). Plain glass, no cutout.
 */
@Composable
private fun NavRail(
    hazeState: HazeState?,
    selectedRoute: String?,
    isSelectionMode: Boolean,
    resumeEnabled: Boolean,
    onSearchClick: () -> Unit,
    pulseScale: () -> Float,
    onNavigate: (String) -> Unit
) {
    val haptics = com.player1.app.ui.haptics.rememberHaptics()
    val select: (String) -> Unit = { route ->
        haptics.tap()
        if (route == "search") onSearchClick() else onNavigate(route)
    }

    Box(modifier = Modifier.width(RailWidth).fillMaxHeight()) {
        Box(modifier = Modifier.fillMaxSize().frostedGlass(hazeState = hazeState, tier = GlassTier.Bars, shape = RectangleShape))
        Box(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Vertical)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                railDestinations.forEach { dest ->
                    val isResume = dest.route == "resume"
                    NavItem(
                        dest = dest,
                        selected = dest.route == selectedRoute,
                        enabled = if (isResume) resumeEnabled && !isSelectionMode else !isSelectionMode,
                        dimDisabled = if (isResume) 0.38f else 0.22f,
                        pulseScale = pulseScale,
                        onClick = { select(dest.route) },
                        modifier = Modifier.width(RailWidth).height(RailItemHeight),
                        showLabel = true
                    )
                }
            }
        }
    }
}

/** Failure and "interrupted" snackbars for vault transfers; shown only while the chrome (and its snackbar host) is visible. */
@Composable
private fun TransferSnackbars(
    transfer: VaultTransferState,
    showChrome: Boolean,
    host: SnackbarHostState,
    viewModel: MainViewModel
) {
    LaunchedEffect(transfer, showChrome) {
        if (!showChrome) return@LaunchedEffect
        when (transfer) {
            is VaultTransferState.Finished -> {
                // Only failures are shown; a successful move says nothing
                TransferText.failureSummary(transfer)?.let { host.showSnackbar(it, duration = SnackbarDuration.Long) }
                viewModel.acknowledgeTransfer()
            }
            is VaultTransferState.Recoverable -> {
                val stopped = if (transfer.kind == com.player1.app.vault.TransferKind.LOCK) {
                    "Transfer stopped. ${transfer.remaining} not moved. Originals unchanged."
                } else {
                    "Transfer stopped. ${transfer.remaining} not restored. Files stay in the vault."
                }
                val result = host.showSnackbar(
                    message = stopped,
                    actionLabel = "Resume",
                    withDismissAction = true,
                    duration = SnackbarDuration.Indefinite
                )
                if (result == SnackbarResult.ActionPerformed) viewModel.resumeTransfer()
                else if (result == SnackbarResult.Dismissed) viewModel.discardTransfer()
            }
            else -> {}
        }
    }
}
