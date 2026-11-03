package com.player1.app.ui.icons

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class P1IconsTest {

    private fun paths(icon: ImageVector): List<VectorPath> =
        icon.root.filterIsInstance<VectorPath>()

    @Test
    fun coreIconsExist() {
        listOf(
            P1Icons.Play, P1Icons.Pause, P1Icons.Settings, P1Icons.Search,
            P1Icons.Lock, P1Icons.Folder, P1Icons.SubtitlesFilled, P1Icons.MoreVert,
        ).forEach { assertNotNull(it) }
    }

    @Test
    fun allIconsAre24dpAndHavePaths() {
        assertTrue(P1Icons.all.size > 80)
        for ((name, icon) in P1Icons.all) {
            assertEquals(name, 24f, icon.defaultWidth.value, 0f)
            assertEquals(name, 24f, icon.defaultHeight.value, 0f)
            assertEquals(name, 24f, icon.viewportWidth, 0f)
            assertEquals(name, 24f, icon.viewportHeight, 0f)
            assertTrue("$name has no paths", paths(icon).isNotEmpty())
        }
    }

    @Test
    fun duotoneIconHasTranslucentFillAndStrokeOutline() {
        val ps = paths(P1Icons.Library)
        val fill = ps.first { it.fill != null }
        assertEquals(0.2f, fill.fillAlpha, 0f)
        val outline = ps.first { it.stroke != null }
        assertEquals(1.5f, outline.strokeLineWidth, 0f)
        assertEquals(null, outline.fill)
    }

    @Test
    fun filledVariantHasOpaqueFill() {
        val ps = paths(P1Icons.SubtitlesFilled)
        assertTrue(ps.any { it.fill != null && it.fillAlpha == 1f })
    }
}
