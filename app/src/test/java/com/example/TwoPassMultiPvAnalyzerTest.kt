package com.example

import com.example.core.chess.CloudEvalResult
import com.example.core.chess.EngineLine
import com.example.core.chess.Evaluation
import com.example.core.chess.MoveQuality
import com.example.core.chess.PgnParser
import com.example.core.chess.PieceColor
import com.example.core.engine.AdaptiveBudgetAllocator
import com.example.core.engine.FastGameAnalyzer
import com.example.core.engine.ThermalEngineGovernor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TwoPassMultiPvAnalyzerTest {

    @Test
    fun `decided position noise suppresses +-10 pawn swings unless forced mate missed or created`() {
        // +11.5 -> +9.0 for White: still completely winning, should suppress noise
        assertTrue(
            FastGameAnalyzer.isDecidedPositionNoise(
                before = Evaluation(cp = 1150),
                after = Evaluation(cp = 900),
                mover = PieceColor.WHITE
            )
        )
        // -12.0 -> -11.0 for White: already completely lost, suppress mop-up noise
        assertTrue(
            FastGameAnalyzer.isDecidedPositionNoise(
                before = Evaluation(cp = -1200),
                after = Evaluation(cp = -1100),
                mover = PieceColor.WHITE
            )
        )
        // Forced mate missed (+M3 -> +2.0): NEVER suppress!
        assertFalse(
            FastGameAnalyzer.isDecidedPositionNoise(
                before = Evaluation(mate = 3),
                after = Evaluation(cp = 200),
                mover = PieceColor.WHITE
            )
        )
        // Walked into forced mate (+1.0 -> -M2): NEVER suppress!
        assertFalse(
            FastGameAnalyzer.isDecidedPositionNoise(
                before = Evaluation(cp = 100),
                after = Evaluation(mate = -2),
                mover = PieceColor.WHITE
            )
        )
        // Balanced position (+0.4 -> -2.5): NEVER suppress!
        assertFalse(
            FastGameAnalyzer.isDecidedPositionNoise(
                before = Evaluation(cp = 40),
                after = Evaluation(cp = -250),
                mover = PieceColor.WHITE
            )
        )
    }

    @Test
    fun `MultiPV=3 classifies narrow single-line miss as ONLY_MOVE_MISS and wide safe position as CONCEPTUAL_ERROR`() {
        // Case A: Only 1 move wins (+3.20), 2nd move is equal (+0.10) -> ONLY_MOVE_MISS
        val narrowLines = listOf(
            EngineLine(pvRank = 1, uciMoves = listOf("d1h5"), sanMoves = listOf("Qh5"), evaluation = Evaluation(cp = 320)),
            EngineLine(pvRank = 2, uciMoves = listOf("g1f3"), sanMoves = listOf("Nf3"), evaluation = Evaluation(cp = 10)),
            EngineLine(pvRank = 3, uciMoves = listOf("b1c3"), sanMoves = listOf("Nc3"), evaluation = Evaluation(cp = -20))
        )
        val narrowDiag = FastGameAnalyzer.classifyMultiPvDecision(
            parentLines = narrowLines,
            mover = PieceColor.WHITE,
            actualWinDrop = 25.0
        )
        assertEquals(FastGameAnalyzer.MultiPvDecisionType.ONLY_MOVE_MISS, narrowDiag.type)
        assertTrue(narrowDiag.bestGapWinPct12 >= 12.0)

        // Case B: Top 3 moves are all ~+0.30..+0.15 (safe normal moves), yet player drops 22% win% -> CONCEPTUAL_ERROR
        val conceptualLines = listOf(
            EngineLine(pvRank = 1, uciMoves = listOf("e1g1"), sanMoves = listOf("O-O"), evaluation = Evaluation(cp = 30)),
            EngineLine(pvRank = 2, uciMoves = listOf("d2d3"), sanMoves = listOf("d3"), evaluation = Evaluation(cp = 22)),
            EngineLine(pvRank = 3, uciMoves = listOf("c2c3"), sanMoves = listOf("c3"), evaluation = Evaluation(cp = 15))
        )
        val conceptualDiag = FastGameAnalyzer.classifyMultiPvDecision(
            parentLines = conceptualLines,
            mover = PieceColor.WHITE,
            actualWinDrop = 22.0
        )
        assertEquals(FastGameAnalyzer.MultiPvDecisionType.CONCEPTUAL_ERROR, conceptualDiag.type)
        assertEquals(3, conceptualDiag.safeCandidateCount)
    }

    @Test
    fun `thermal governor and adaptive budget allocator scale Pass-2 surgical depth between 16 and 20`() {
        val cool = ThermalEngineGovernor.computeSnapshot(thermalCode = 0, batteryPct = 90, isPowerSave = false)
        val warm = ThermalEngineGovernor.computeSnapshot(thermalCode = 2, batteryPct = 60, isPowerSave = false)
        val hot = ThermalEngineGovernor.computeSnapshot(thermalCode = 4, batteryPct = 40, isPowerSave = false)

        assertEquals(20, cool.effectivePass2Depth())
        assertTrue(warm.effectivePass2Depth() in 16..18)
        assertEquals(16, hot.effectivePass2Depth())

        assertEquals(20, AdaptiveBudgetAllocator.pass2SurgicalDepth(budgetScale = 1.0f, isBatchMode = false))
        assertEquals(18, AdaptiveBudgetAllocator.pass2SurgicalDepth(budgetScale = 1.0f, isBatchMode = true))
        assertEquals(16, AdaptiveBudgetAllocator.pass2SurgicalDepth(budgetScale = 0.45f, isBatchMode = false))
    }

    @Test
    fun `two-pass pipeline skips book and tablebase, caps Pass-2 candidates, and requests MultiPV=3 in Pass-2`() = runBlocking {
        val pgn = """
            1. e4 e5 2. Nf3 Nc6 3. Bb5 a6 4. Ba4 Nf6 5. O-O Be7
            6. Re1 b5 7. Bb3 d6 8. c3 O-O 9. h3 Na5 10. Bc2 c5
        """.trimIndent()
        val parsed = PgnParser.parseGame(pgn)
        val nodes = parsed.nodes.toMutableList()
        // Give final node a real 3-piece endgame FEN so FastGameAnalyzer triggers <=7-piece tablebase skip
        nodes[nodes.lastIndex] = nodes.last().copy(fen = "8/8/4k3/8/4P3/4K3/8/8 w - - 0 50")

        val confirmMultiPvSeen = mutableListOf<Int>()
        var confirmCalls = 0
        var bookCalls = 0

        val callbacks = FastGameAnalyzer.AnalysisCallbacks(
            isBookMove = { _, _ ->
                bookCalls++
                // Mark first 6 plies as opening book
                bookCalls <= 6
            },
            lookupCachedCloud = { null },
            evaluateFast = { fen, _, _, _, _ ->
                // Make every non-book ply oscillate so many candidates appear, testing Pass-2 cap
                val idx = nodes.indexOfFirst { it.fen == fen }.coerceAtLeast(0)
                val cp = if (idx % 2 == 0) 20 else -260
                CloudEvalResult(
                    fen = fen,
                    depth = 10,
                    knodes = 24,
                    lines = listOf(EngineLine(pvRank = 1, uciMoves = listOf("d2d4", "c5d4"), sanMoves = listOf("d4"), evaluation = Evaluation(cp = cp, depth = 10)))
                )
            },
            evaluateConfirm = { fen, multiPv, _, _ ->
                confirmCalls++
                confirmMultiPvSeen.add(multiPv)
                val idx = nodes.indexOfFirst { it.fen == fen }.coerceAtLeast(0)
                val isParent = idx % 2 == 0
                val lines = if (isParent) {
                    listOf(
                        EngineLine(pvRank = 1, uciMoves = listOf("d2d4", "c5d4", "c3d4"), sanMoves = listOf("d4"), evaluation = Evaluation(cp = 30, depth = 18)),
                        EngineLine(pvRank = 2, uciMoves = listOf("d2d3", "d6d5"), sanMoves = listOf("d3"), evaluation = Evaluation(cp = 22, depth = 18)),
                        EngineLine(pvRank = 3, uciMoves = listOf("b1d2", "d8c7"), sanMoves = listOf("Nd2"), evaluation = Evaluation(cp = 18, depth = 18))
                    )
                } else {
                    listOf(
                        EngineLine(pvRank = 1, uciMoves = listOf("c5d4", "c3d4", "e5d4"), sanMoves = listOf("cxd4"), evaluation = Evaluation(cp = -280, depth = 18))
                    )
                }
                CloudEvalResult(fen = fen, depth = 18, knodes = 140, lines = lines)
            },
            isGenuineSacrifice = { _, _, _, _ -> false },
            lookupTablebase = { fen ->
                // Simulate tablebase hit on the very last ply
                if (fen == nodes.last().fen) {
                    CloudEvalResult(
                        fen = fen,
                        depth = 99,
                        knodes = 0,
                        lines = listOf(EngineLine(pvRank = 1, uciMoves = emptyList(), evaluation = Evaluation(cp = 0, depth = 99, sourceLabel = "Syzygy")))
                    )
                } else null
            }
        )

        val stats = FastGameAnalyzer.analyzeMainLine(
            nodes = nodes,
            isBatchMode = true,
            sharedFastCache = HashMap(),
            callbacks = callbacks,
            maxPass2Candidates = 5
        )

        assertTrue("Expected book skip >= 6 (was ${stats.skippedBookPlies})", stats.skippedBookPlies >= 6)
        assertTrue("Expected tablebase skip >= 1", stats.skippedTablebasePlies >= 1)
        assertTrue("Pass 2 candidates must be capped at 5 (was ${stats.pass2SurgicalPlies})", stats.pass2SurgicalPlies in 1..5)
        assertTrue("Pass 2 must invoke MultiPV=3 on parent positions", confirmMultiPvSeen.contains(FastGameAnalyzer.PASS2_MULTIPV))
        assertTrue("Confirm evaluations should run", confirmCalls >= 1)

        // Verify confirmed nodes store refutation PV and conceptual diagnosis
        val flagged = nodes.filter { it.quality == MoveQuality.BLUNDER || it.quality == MoveQuality.MISTAKE }
        assertTrue("Expected flagged mistakes after Pass 2", flagged.isNotEmpty())
        assertTrue("Expected at least one conceptual error diagnosis", stats.conceptualErrorCount >= 1)
    }
}
