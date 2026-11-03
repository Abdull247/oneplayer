package com.player1.app.ui.screens.player

import com.player1.app.model.VideoSubtitleConfig
import java.util.Locale

/** Selected-track list after tapping a row: unchecked rows are appended (last checked wins in the controller), checked rows removed. */
internal fun toggleTrackId(ids: List<String>, trackId: String, wasChecked: Boolean): List<String> =
    if (wasChecked) ids - trackId else ids + trackId

/** Config after a side-loaded subtitle file was added: listed once and selected as the latest pick. */
internal fun withSideLoaded(config: VideoSubtitleConfig, path: String): VideoSubtitleConfig {
    val id = "custom:$path"
    return config.copy(
        addedPaths = if (path in config.addedPaths) config.addedPaths else config.addedPaths + path,
        selectedTrackIds = config.selectedTrackIds.filter { it != id } + id
    )
}

internal enum class PanelAnchor { TOP_END, CENTER_END, BOTTOM_END }

/** Right-side subtitle panel geometry in dp: width, height cap (null = window height minus margins) and where it sits. */
internal data class SubtitlePanelSpec(val widthDp: Float, val maxHeightDp: Float?, val anchor: PanelAnchor)

private const val PANEL_MARGIN_DP = 16f
private const val PANEL_MIN_WIDTH_DP = 320f
private const val PANEL_MAX_WIDTH_DP = 360f

/**
 * Where the subtitle popup goes so the subtitle line stays visible while it is adjusted. Landscape and tablets:
 * a 320-360 dp panel at the right edge, full height. Portrait phones: capped to half the window height and
 * anchored at the top (position fraction <= 0.5, lower half) or the bottom (upper half), away from the subtitle.
 */
internal fun subtitlePanelSpec(windowWidthDp: Float, windowHeightDp: Float, positionFraction: Float): SubtitlePanelSpec {
    val subtitlesAtTop = positionFraction > 0.5f
    val room = (windowWidthDp - 2 * PANEL_MARGIN_DP).coerceAtLeast(0f)
    val portraitPhone = windowHeightDp > windowWidthDp && windowWidthDp < 600f
    return if (portraitPhone) {
        SubtitlePanelSpec(
            widthDp = minOf(PANEL_MAX_WIDTH_DP, room),
            maxHeightDp = windowHeightDp / 2f,
            anchor = if (subtitlesAtTop) PanelAnchor.BOTTOM_END else PanelAnchor.TOP_END
        )
    } else {
        SubtitlePanelSpec(
            widthDp = (windowWidthDp * 0.4f).coerceIn(PANEL_MIN_WIDTH_DP, PANEL_MAX_WIDTH_DP).coerceAtMost(room),
            maxHeightDp = null,
            anchor = PanelAnchor.CENTER_END
        )
    }
}

/** "+1.5s" / "-0.5s" / "0.0s" label for the sync offset. */
internal fun formatSyncOffset(offsetMs: Int): String =
    String.format(Locale.ROOT, "%+.1fs", offsetMs / 1000f).let { if (offsetMs == 0) "0.0s" else it }
