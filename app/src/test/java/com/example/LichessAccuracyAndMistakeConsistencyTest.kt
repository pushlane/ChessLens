package com.example

import com.example.core.chess.ChessMove
import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.Evaluation
import com.example.core.chess.GameAnalysisSerializer
import com.example.core.chess.GameSummaryItem
import com.example.core.chess.MistakeCategorizer
import com.example.core.chess.MoveQuality
import com.example.core.chess.PgnParser
import com.example.core.chess.PieceColor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LichessAccuracyAndMistakeConsistencyTest {

    @Test
    fun serializerAndParserPreserveCorrectParentBestMoveForMistake() {
        val pgn = """
            [Event "Test"]
            [Result "*"]

            1. e4 c5 2. Nf3 Nc6 3. d4 cxd4 4. Nxd4 Nf6 5. Nc3 e5 6. Be3 exd4 *
        """.trimIndent()
        val parsed = PgnParser.parseGame(pgn)
        val nodes = parsed.nodes.toMutableList()
        // Mark ply 10 (5... e5) parent best move as Nxc6 (d4c6) and ply 11 (6. Be3) as BLUNDER
        val idx10 = nodes.indexOfFirst { it.ply == 10 }
        val idx11 = nodes.indexOfFirst { it.ply == 11 }
        nodes[idx10] = nodes[idx10].copy(
            evaluation = Evaluation(cp = 10, depth = 12, sourceLabel = "Test"),
            bestMoveUci = "d4c6",
            bestMoveSan = "Nxc6"
        )
        nodes[idx11] = nodes[idx11].copy(
            evaluation = Evaluation(cp = -320, depth = 12, sourceLabel = "Test"),
            quality = MoveQuality.BLUNDER,
            cpLoss = 330
        )
        val json = GameAnalysisSerializer.serializeMainLine(nodes)
        val reparsed = PgnParser.parseGame(pgn, analysisJson = json)
        val p10 = reparsed.nodes.first { it.ply == 10 }
        val p11 = reparsed.nodes.first { it.ply == 11 }
        assertEquals("d4c6", p10.bestMoveUci)
        assertEquals("Nxc6", p10.bestMoveSan)
        assertEquals(MoveQuality.BLUNDER, p11.quality)

        val summary = MistakeCategorizer.analyzeGameMistakes(
            game = GameSummaryItem(
                id = "g1", whiteName = "W", whiteRating = 1500, blackName = "B", blackRating = 1500,
                result = "*", speed = "blitz", openingName = "Sicilian", eco = "B33",
                dateMillis = 0L, pgn = pgn, source = "lichess", userColor = PieceColor.WHITE
            ),
            nodes = reparsed.nodes
        )
        val mk = summary.mistakes.firstOrNull { it.ply == 11 }
        assertNotNull(mk)
        assertEquals("d4c6", mk!!.bestMoveUci)
        assertEquals("Nxc6", mk.bestMoveSan)
    }

    @Test
    fun lichessMoveAccuracyIncludesPlusOneBonusAndClamps() {
        assertEquals(100.0, Evaluation.moveAccuracyPercent(50.0, 50.0), 0.001)
        assertEquals(100.0, Evaluation.moveAccuracyPercent(50.0, 55.0), 0.001)
        // Win drop of 5.0% -> 103.1668 * exp(-0.04354 * 5) - 3.1669 + 1.0 ~= 80.93
        val acc5 = Evaluation.moveAccuracyPercent(50.0, 45.0)
        assertTrue("Expected ~80.9 for 5% drop, got $acc5", acc5 in 80.0..82.0)
        val accHuge = Evaluation.moveAccuracyPercent(90.0, 5.0)
        assertTrue("Expected clamped low accuracy, got $accHuge", accHuge in 0.0..5.0)
    }

    @Test
    fun lichessClassifyMoveMatchesAdviceScalaThresholds() {
        val before = Evaluation(cp = 0)
        // ~4.9% drop -> GOOD (or BEST)
        val smallDrop = Evaluation(cp = -53)
        val (qSmall, _) = Evaluation.classifyMove(PieceColor.WHITE, before, smallDrop)
        assertTrue("Small drop should not be inaccuracy, was $qSmall", qSmall == MoveQuality.GOOD || qSmall == MoveQuality.BEST)

        // ~6% drop -> INACCURACY (?!)
        val inaccEval = Evaluation(cp = -68)
        val (qInacc, _) = Evaluation.classifyMove(PieceColor.WHITE, before, inaccEval)
        assertEquals(MoveQuality.INACCURACY, qInacc)

        // ~12% drop -> MISTAKE (?)
        val mistakeEval = Evaluation(cp = -135)
        val (qMistake, _) = Evaluation.classifyMove(PieceColor.WHITE, before, mistakeEval)
        assertEquals(MoveQuality.MISTAKE, qMistake)

        // ~20% drop -> BLUNDER (??)
        val blunderEval = Evaluation(cp = -240)
        val (qBlunder, _) = Evaluation.classifyMove(PieceColor.WHITE, before, blunderEval)
        assertEquals(MoveQuality.BLUNDER, qBlunder)
    }

    @Test
    fun lichessFullGameAccuracyUsesBothSidesAndRounds() {
        // Equal game where both sides play perfectly -> 100% / 100%
        val flat = List(15) { 52.0 }
        val (wFlat, bFlat) = Evaluation.computeGameAccuracies(flat)
        assertEquals(100, wFlat)
        assertEquals(100, bFlat)

        // Game where White blunders once badly, Black plays steadily
        val swing = listOf(52.0, 52.0, 52.0, 52.0, 52.0, 15.0, 15.0, 15.0, 15.0)
        val (wSwing, bSwing) = Evaluation.computeGameAccuracies(swing)
        assertNotNull(wSwing)
        assertNotNull(bSwing)
        assertTrue("Black ($bSwing) should be much higher than White ($wSwing)", bSwing!! > wSwing!! + 20)
        assertFalse(wSwing == 100)
    }
}
