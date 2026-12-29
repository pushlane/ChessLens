package com.example

import com.example.core.chess.Evaluation
import com.example.core.chess.MoveNode
import com.example.core.chess.MoveQuality
import com.example.core.chess.PieceColor
import com.example.core.chess.STARTING_FEN
import com.example.core.chess.buildLinePreviewSteps
import com.example.core.chess.buildThreatFen
import com.example.core.chess.computeEdgeSafeBadgeOffset
import com.example.core.chess.computeGamePhaseDivisions
import com.example.core.chess.deleteVariationBranch
import com.example.core.chess.findAdjacentMistakeNodeId
import com.example.core.chess.isCriticalAutoPlayMoment
import com.example.core.chess.promoteVariationToMainLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalysisEnhancementsTest {

    @Test
    fun buildThreatFenFlipsSideAndClearsEnPassant() {
        val fen = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1"
        val threatFen = buildThreatFen(fen)
        assertNotNull(threatFen)
        val parts = threatFen!!.split(" ")
        assertEquals("w", parts[1])
        assertEquals("-", parts[3])
    }

    @Test
    fun buildThreatFenReturnsNullWhenOpponentIsInCheck() {
        // White queen on h5 checks Black king on e8 (f7 pawn removed), Black to move
        val checkFen = "rnbqkbnr/ppppp1pp/8/7Q/8/4P3/PPPP1PPP/RNB1KBNR b KQkq - 1 2"
        assertNull(buildThreatFen(checkFen))
    }

    @Test
    fun findAdjacentMistakeNavigatesForwardBackwardAndWraps() {
        val nodes = listOf(
            MoveNode(0, null, 0, STARTING_FEN, "", "", PieceColor.BLACK),
            MoveNode(1, 0, 1, STARTING_FEN, "e4", "e2e4", PieceColor.WHITE, quality = MoveQuality.BOOK),
            MoveNode(2, 1, 2, STARTING_FEN, "e5", "e7e5", PieceColor.BLACK, quality = MoveQuality.MISTAKE),
            MoveNode(3, 2, 3, STARTING_FEN, "Nf3", "g1f3", PieceColor.WHITE, quality = MoveQuality.GOOD),
            MoveNode(4, 3, 4, STARTING_FEN, "f6", "f7f6", PieceColor.BLACK, quality = MoveQuality.BLUNDER),
            MoveNode(5, 4, 5, STARTING_FEN, "Nxe5", "f3e5", PieceColor.WHITE, quality = MoveQuality.INACCURACY)
        )
        assertEquals(2, findAdjacentMistakeNodeId(nodes, 0, forward = true, includeInaccuracies = true))
        assertEquals(4, findAdjacentMistakeNodeId(nodes, 2, forward = true, includeInaccuracies = true))
        assertEquals(2, findAdjacentMistakeNodeId(nodes, 5, forward = true, includeInaccuracies = true))
        assertEquals(5, findAdjacentMistakeNodeId(nodes, 0, forward = false, includeInaccuracies = true))
        assertEquals(4, findAdjacentMistakeNodeId(nodes, 5, forward = false, includeInaccuracies = false))
    }

    @Test
    fun promoteAndDeleteVariationKeepTreeConsistent() {
        val nodes = listOf(
            MoveNode(0, null, 0, STARTING_FEN, "", "", PieceColor.BLACK, children = listOf(1, 3)),
            MoveNode(1, 0, 1, STARTING_FEN, "e4", "e2e4", PieceColor.WHITE, isVariation = false, children = listOf(2)),
            MoveNode(2, 1, 2, STARTING_FEN, "e5", "e7e5", PieceColor.BLACK, isVariation = false),
            MoveNode(3, 0, 1, STARTING_FEN, "d4", "d2d4", PieceColor.WHITE, isVariation = true, children = listOf(4)),
            MoveNode(4, 3, 2, STARTING_FEN, "d5", "d7d5", PieceColor.BLACK, isVariation = true)
        )
        val promoted = promoteVariationToMainLine(nodes, 4)
        val pMap = promoted.associateBy { it.id }
        assertFalse(pMap[3]!!.isVariation)
        assertFalse(pMap[4]!!.isVariation)
        assertTrue(pMap[1]!!.isVariation)
        assertTrue(pMap[2]!!.isVariation)
        assertEquals(3, pMap[0]!!.children.first())

        val (deleted, safeId) = deleteVariationBranch(nodes, 4)
        assertEquals(0, safeId)
        assertEquals(listOf(0, 1, 2), deleted.map { it.id })
        assertEquals(listOf(1), deleted.first().children)
    }

    @Test
    fun buildLinePreviewStepsProducesLegalSequentialBoards() {
        val steps = buildLinePreviewSteps(
            startFen = STARTING_FEN,
            uciMoves = listOf("e2e4", "e7e5", "g1f3"),
            sanMoves = listOf("e4", "e5", "Nf3")
        )
        assertEquals(3, steps.size)
        assertEquals("e4", steps[0].san)
        assertEquals("e5", steps[1].san)
        assertEquals("Nf3", steps[2].san)
        assertNotNull(steps[2].to)
    }

    @Test
    fun criticalAutoPlayPausesOnBlunderOrLargeSwing() {
        val blunderNode = MoveNode(1, 0, 1, STARTING_FEN, "g4", "g2g4", PieceColor.WHITE, quality = MoveQuality.BLUNDER)
        assertTrue(isCriticalAutoPlayMoment(blunderNode, Evaluation(cp = 0)))

        val calmNode = MoveNode(2, 1, 2, STARTING_FEN, "d5", "d7d5", PieceColor.BLACK, quality = MoveQuality.GOOD, evaluation = Evaluation(cp = -10))
        assertFalse(isCriticalAutoPlayMoment(calmNode, Evaluation(cp = 0)))

        val swingNode = MoveNode(3, 2, 3, STARTING_FEN, "Qh5", "d1h5", PieceColor.WHITE, quality = MoveQuality.UNKNOWN, evaluation = Evaluation(cp = 260))
        assertTrue(isCriticalAutoPlayMoment(swingNode, Evaluation(cp = 0)))
    }

    @Test
    fun computeGamePhaseDivisionsDetectsEndgameTransition() {
        val endgameFen = "4k3/8/8/8/8/8/4P3/4K3 w - - 0 40"
        val nodes = listOf(
            MoveNode(0, null, 0, STARTING_FEN, "", "", PieceColor.BLACK),
            MoveNode(1, 0, 1, STARTING_FEN, "e4", "e2e4", PieceColor.WHITE),
            MoveNode(2, 1, 2, STARTING_FEN, "e5", "e7e5", PieceColor.BLACK),
            MoveNode(3, 2, 3, endgameFen, "Ke2", "e1e2", PieceColor.WHITE),
            MoveNode(4, 3, 4, endgameFen, "Ke7", "e8e7", PieceColor.BLACK)
        )
        val divs = computeGamePhaseDivisions(nodes)
        assertEquals(3, divs.endgameIndex)
    }

    @Test
    fun edgeSafeBadgeShiftsAwayFromRightAndTopEdges() {
        val (rightEdgeX, rightEdgeY) = computeEdgeSafeBadgeOffset(col = 7, row = 3)
        assertTrue("Right edge badge should move left inside square", rightEdgeX < 0.5f)
        assertTrue("Middle row badge stays near top", rightEdgeY < 0.5f)

        val (topEdgeX, topEdgeY) = computeEdgeSafeBadgeOffset(col = 3, row = 0)
        assertTrue(topEdgeX > 0.5f)
        assertTrue("Top edge badge should move downward inside square", topEdgeY > 0.5f)
    }
}
