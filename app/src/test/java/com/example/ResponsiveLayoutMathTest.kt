package com.example

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.components.BoardSizeMode
import com.example.ui.components.calculateSafeBoardSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies deterministic responsive chessboard sizing across standard phones,
 * large 6.87" devices, 3-button navigation reserves, short split-screen panes,
 * unbounded scrollable parents, and accessibility fontScale multipliers.
 */
class ResponsiveLayoutMathTest {

    @Test
    fun `standard phones fit board cleanly without scrolling or horizontal overflow`() {
        val phones = listOf(
            360.dp to 640.dp,
            360.dp to 800.dp,
            390.dp to 844.dp,
            412.dp to 915.dp,
            430.dp to 932.dp
        )

        for ((w, h) in phones) {
            val metrics = calculateSafeBoardSize(
                maxWidth = w,
                maxHeight = h,
                horizontalPadding = 24.dp,
                reservedVertical = 292.dp,
                userSizeMode = BoardSizeMode.FULL,
                minBoardSize = 240.dp,
                maxBoardSize = 480.dp,
                fontScale = 1.0f
            )
            assertTrue("Board must be > 0 for ${w}x$h", metrics.boardSize > 0.dp)
            assertTrue("Board must fit horizontally for ${w}x$h", metrics.boardSize <= w - 24.dp)
            assertTrue("Board must fit vertically for ${w}x$h", metrics.boardSize <= h - 292.dp)
            assertTrue("Board must respect minBoardSize for ${w}x$h", metrics.boardSize >= 240.dp)
            assertFalse("Standard phone ${w}x$h should not force scroll", metrics.needsVerticalScroll)
            assertTrue("Coord scale in safe range", metrics.coordLabelScale in 0.82f..1.15f)
        }
    }

    @Test
    fun `three button navigation reserve shrinks height ceiling safely without clipping`() {
        // Simulates 412x915 phone losing ~48dp extra to 3-button nav bar + status bar
        val usableHeight = 915.dp - 48.dp - 32.dp - 80.dp // 755.dp body
        val gestureMetrics = calculateSafeBoardSize(
            maxWidth = 412.dp,
            maxHeight = 803.dp,
            horizontalPadding = 24.dp,
            reservedVertical = 292.dp,
            userSizeMode = BoardSizeMode.FULL,
            minBoardSize = 240.dp
        )
        val threeButtonMetrics = calculateSafeBoardSize(
            maxWidth = 412.dp,
            maxHeight = usableHeight,
            horizontalPadding = 24.dp,
            reservedVertical = 292.dp,
            userSizeMode = BoardSizeMode.FULL,
            minBoardSize = 240.dp
        )

        assertTrue(threeButtonMetrics.boardSize <= 412.dp - 24.dp)
        assertTrue(threeButtonMetrics.boardSize <= usableHeight - 292.dp)
        assertTrue(threeButtonMetrics.boardSize <= gestureMetrics.boardSize)
        assertFalse(threeButtonMetrics.needsVerticalScroll)
    }

    @Test
    fun `short split screen activates vertical scroll and preserves minBoardSize`() {
        val metrics = calculateSafeBoardSize(
            maxWidth = 412.dp,
            maxHeight = 520.dp,
            horizontalPadding = 24.dp,
            reservedVertical = 292.dp,
            userSizeMode = BoardSizeMode.FULL,
            minBoardSize = 240.dp,
            maxBoardSize = 480.dp,
            fontScale = 1.0f
        )

        assertTrue("Split-screen 412x520 must enable vertical scroll", metrics.needsVerticalScroll)
        assertEquals(240.dp, metrics.boardSize)
    }

    @Test
    fun `large accessibility fontScale expands reserved space and triggers scroll fallback safely`() {
        val normal = calculateSafeBoardSize(
            maxWidth = 360.dp,
            maxHeight = 640.dp,
            horizontalPadding = 24.dp,
            reservedVertical = 292.dp,
            userSizeMode = BoardSizeMode.FULL,
            minBoardSize = 240.dp,
            fontScale = 1.0f
        )
        val largeFont = calculateSafeBoardSize(
            maxWidth = 360.dp,
            maxHeight = 640.dp,
            horizontalPadding = 24.dp,
            reservedVertical = 292.dp,
            userSizeMode = BoardSizeMode.FULL,
            minBoardSize = 240.dp,
            fontScale = 1.35f
        )

        assertFalse(normal.needsVerticalScroll)
        assertTrue("Large fontScale 1.35 on 360x640 must enable vertical scroll", largeFont.needsVerticalScroll)
        assertTrue("Board must remain playable >= 240dp", largeFont.boardSize >= 240.dp)
    }

    @Test
    fun `user BoardSizeMode only scales inside safe ceiling and never overflows`() {
        val full = calculateSafeBoardSize(412.dp, 820.dp, 24.dp, 280.dp, BoardSizeMode.FULL)
        val medium = calculateSafeBoardSize(412.dp, 820.dp, 24.dp, 280.dp, BoardSizeMode.MEDIUM)
        val compact = calculateSafeBoardSize(412.dp, 820.dp, 24.dp, 280.dp, BoardSizeMode.COMPACT)

        assertTrue(full.boardSize > medium.boardSize)
        assertTrue(medium.boardSize > compact.boardSize)
        assertTrue(full.boardSize <= full.maxSafeSide)
        assertTrue(medium.boardSize <= full.maxSafeSide)
        assertTrue(compact.boardSize <= full.maxSafeSide)
        assertTrue(compact.boardSize >= 160.dp)
    }

    @Test
    fun `unbounded height and degenerate tiny inputs never produce zero or negative board sizes`() {
        val unbounded = calculateSafeBoardSize(
            maxWidth = 390.dp,
            maxHeight = Dp.Infinity,
            horizontalPadding = 16.dp,
            reservedVertical = 280.dp,
            userSizeMode = BoardSizeMode.FULL,
            minBoardSize = 240.dp,
            maxBoardSize = 440.dp
        )
        assertEquals(374.dp, unbounded.boardSize)
        assertFalse(unbounded.needsVerticalScroll)

        val tiny = calculateSafeBoardSize(
            maxWidth = 100.dp,
            maxHeight = 120.dp,
            horizontalPadding = 24.dp,
            reservedVertical = 200.dp,
            userSizeMode = BoardSizeMode.COMPACT,
            minBoardSize = 240.dp
        )
        assertTrue("Degenerate tiny inputs must stay strictly positive", tiny.boardSize >= 160.dp)
        assertTrue(tiny.needsVerticalScroll)
    }
}
