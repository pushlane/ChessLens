package com.example

import com.example.core.AppChangelog
import com.example.core.chess.ArrowColor
import com.example.core.chess.CloudEvalResult
import com.example.core.chess.EngineLine
import com.example.core.chess.Evaluation
import com.example.ui.theme.EngineArrowPalette
import com.example.ui.viewmodel.AnalysisUiState
import com.example.ui.viewmodel.EngineUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArrowHierarchyAndChangelogTest {

    @Test
    fun `engine arrow palette has strictly descending opacity thickness and head size by rank`() {
        val r1 = EngineArrowPalette.forRank(1)
        val r2 = EngineArrowPalette.forRank(2)
        val r3 = EngineArrowPalette.forRank(3)
        val r4 = EngineArrowPalette.forRank(4)

        assertTrue(r1.arrowAlpha > r2.arrowAlpha)
        assertTrue(r2.arrowAlpha > r3.arrowAlpha)
        assertTrue(r3.arrowAlpha > r4.arrowAlpha)

        assertTrue(r1.shaftWidthRatio > r2.shaftWidthRatio)
        assertTrue(r2.shaftWidthRatio > r3.shaftWidthRatio)
        assertTrue(r3.shaftWidthRatio > r4.shaftWidthRatio)

        assertTrue(r1.headLengthRatio > r2.headLengthRatio)
        assertTrue(r2.headLengthRatio > r3.headLengthRatio)
        assertTrue(r3.headLengthRatio > r4.headLengthRatio)

        // Z-order: 4 < 3 < 2 < 1 < focused
        val p4 = EngineArrowPalette.drawOrderPriority(pvRank = 4, isBlunder = false, isFocused = false)
        val p3 = EngineArrowPalette.drawOrderPriority(pvRank = 3, isBlunder = false, isFocused = false)
        val p2 = EngineArrowPalette.drawOrderPriority(pvRank = 2, isBlunder = false, isFocused = false)
        val p1 = EngineArrowPalette.drawOrderPriority(pvRank = 1, isBlunder = false, isFocused = false)
        val pFocused = EngineArrowPalette.drawOrderPriority(pvRank = 3, isBlunder = false, isFocused = true)

        assertTrue(p4 < p3)
        assertTrue(p3 < p2)
        assertTrue(p2 < p1)
        assertTrue(p1 < pFocused)
    }

    @Test
    fun `analysis ui state emits ranked single-family blue multipv arrows separate from threat`() {
        val evalResult = CloudEvalResult(
            fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            depth = 18,
            knodes = 450,
            sourceLabel = "Stockfish 18",
            lines = listOf(
                EngineLine(pvRank = 1, uciMoves = listOf("e2e4"), sanMoves = listOf("e4"), evaluation = Evaluation(cp = 45, depth = 18)),
                EngineLine(pvRank = 2, uciMoves = listOf("d2d4"), sanMoves = listOf("d4"), evaluation = Evaluation(cp = 30, depth = 18)),
                EngineLine(pvRank = 3, uciMoves = listOf("g1f3"), sanMoves = listOf("Nf3"), evaluation = Evaluation(cp = 18, depth = 18))
            )
        )
        val state = AnalysisUiState(
            liveEngineEnabled = true,
            showMultiPvArrows = true,
            activeMultiPv = 3,
            showThreat = true,
            threatUci = "e7e5",
            engineState = EngineUiState.Available(evalResult)
        )

        val arrows = state.activeArrows
        assertEquals(4, arrows.size)

        val ranked = arrows.filter { it.pvRank != null }
        assertEquals(listOf(1, 2, 3), ranked.map { it.pvRank })
        assertTrue(ranked.all { it.color == ArrowColor.PLAN_BLUE })

        val threat = arrows.last()
        assertEquals(ArrowColor.THREAT_AMBER, threat.color)
        assertNull(threat.pvRank)
    }

    @Test
    fun `changelog contains 5 newest-first Turkish entries synchronized with current version`() {
        assertTrue(AppChangelog.entries.size >= 5)
        assertEquals(AppChangelog.entries.first().version, AppChangelog.CURRENT_VERSION)
        assertEquals("v36.0", AppChangelog.CURRENT_VERSION)
        assertEquals(minOf(AppChangelog.entries.size, AppChangelog.MAX_VISIBLE_ENTRIES), AppChangelog.recentEntries().size)
        assertEquals(3, AppChangelog.recentEntries(limit = 3).size)

        AppChangelog.entries.forEach { entry ->
            assertTrue("Version blank", entry.version.isNotBlank())
            assertTrue("Date blank", entry.date.isNotBlank())
            assertTrue("Title blank", entry.title.isNotBlank())
            assertTrue("Category label blank", entry.category.labelTr.isNotBlank())
            assertTrue("Expected at least 2 highlights for ${entry.version}", entry.highlights.size >= 2)
            assertTrue(entry.highlights.all { it.isNotBlank() })
        }
    }
}
