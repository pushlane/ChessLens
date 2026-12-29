package com.example

import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.GameSummaryItem
import com.example.core.chess.MistakeCategory
import com.example.core.chess.MistakePsychologyAnalyzer
import com.example.core.chess.MistakePsychologyTag
import com.example.core.chess.PieceColor
import com.example.core.chess.PvRootCauseAnalyzer
import com.example.core.engine.FastGameAnalyzer
import com.example.data.local.SavedMistakeRecordEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PvRootCauseAndTiltTest {

    @Test
    fun `PV simulation detects immediate hanging piece in 1-2 plies`() {
        // White plays Bf4?? leaving bishop undefended against e5 pawn? Better:
        // White puts knight on d5 where e6 pawn captures it for free (no defenders)
        val before = ChessRulesEngine.parseFen("rnbqkbnr/ppp2ppp/4p3/8/4P3/2N5/PPPP1PPP/R1BQKBNR w KQkq - 0 4")
        val after = ChessRulesEngine.parseFen("rnbqkbnr/ppp2ppp/4p3/3N4/4P3/8/PPPP1PPP/R1BQKBNR b KQkq - 1 4")

        val diag = PvRootCauseAnalyzer.diagnoseFromPv(
            beforeBoard = before,
            afterBoard = after,
            mover = PieceColor.WHITE,
            playedSan = "Nd5",
            bestSan = "Nf3",
            refutationPvUci = listOf("e6d5", "e4d5", "d8d5"),
            missedBestPvUci = listOf("g1f3", "b8c6"),
            cpLoss = 310,
            winDropPct = 28.0,
            isConceptualError = true
        )

        assertNotNull(diag)
        assertEquals(MistakeCategory.HANGING_PIECE, diag!!.category)
        assertTrue(diag.netMaterialLostByMover >= 2)
        assertFalse(diag.isEngineOnlyMiss)
    }

    @Test
    fun `PV simulation detects knight fork in 3-ply refutation PV`() {
        // White King on e1, White Rook on a1, Black Knight moves from b4 -> c2+ forking King and Rook!
        val before = ChessRulesEngine.parseFen("4k3/8/8/8/1n6/8/P4PPP/R3K3 w Q - 0 20")
        val after = ChessRulesEngine.parseFen("4k3/8/8/8/1n6/P7/5PPP/R3K3 b Q - 0 20")

        val diag = PvRootCauseAnalyzer.diagnoseFromPv(
            beforeBoard = before,
            afterBoard = after,
            mover = PieceColor.WHITE,
            playedSan = "a3",
            bestSan = "Kd2",
            refutationPvUci = listOf("b4c2", "e1d2", "c2a1"),
            missedBestPvUci = listOf("e1d2", "b4d5"),
            cpLoss = 450,
            winDropPct = 36.0
        )

        assertNotNull(diag)
        assertEquals(MistakeCategory.TACTICAL_FORK_PIN, diag!!.category)
        assertTrue(diag.subTypeLabelTr.contains("Çatal", ignoreCase = true))
        assertTrue(diag.pvPliesSimulated >= 3)
    }

    @Test
    fun `PV simulation detects back-rank mate oversight`() {
        // White King trapped on g1 behind f2/g2/h2 pawns; White plays a3 instead of creating luft (h3), allowing Rd1#
        val before = ChessRulesEngine.parseFen("6k1/5ppp/8/8/3r4/8/P4PPP/6K1 w - - 0 30")
        val after = ChessRulesEngine.parseFen("6k1/5ppp/8/8/3r4/P7/5PPP/6K1 b - - 0 30")

        val diag = PvRootCauseAnalyzer.diagnoseFromPv(
            beforeBoard = before,
            afterBoard = after,
            mover = PieceColor.WHITE,
            playedSan = "a3",
            bestSan = "h3",
            refutationPvUci = listOf("d4d1"),
            missedBestPvUci = emptyList(),
            cpLoss = 900,
            winDropPct = 55.0
        )

        assertNotNull(diag)
        assertEquals(MistakeCategory.BACK_RANK_WEAKNESS, diag!!.category)
    }

    @Test
    fun `PV simulation detects positional error when refutation wins 0 material`() {
        val before = ChessRulesEngine.parseFen("r1bq1rk1/ppp2ppp/2np1n2/2b1p3/2B1P3/2NP1N2/PPP2PPP/R1BQ1RK1 w - - 0 7")
        val after = ChessRulesEngine.parseFen("r1bq1rk1/ppp2ppp/2np1n2/2b1p3/2B1P3/2NP1N1P/PPP2PP1/R1BQ1RK1 b - - 0 7")

        val diag = PvRootCauseAnalyzer.diagnoseFromPv(
            beforeBoard = before,
            afterBoard = after,
            mover = PieceColor.WHITE,
            playedSan = "h3",
            bestSan = "Bg5",
            refutationPvUci = listOf("c8e6", "c4b3", "h7h6", "f1e1"),
            missedBestPvUci = listOf("c1g5", "h7h6"),
            cpLoss = 115,
            winDropPct = 8.5
        )

        assertNotNull(diag)
        assertEquals(MistakeCategory.PASSIVE_POSITIONAL, diag!!.category)
        assertEquals(0, diag.netMaterialLostByMover)
    }

    @Test
    fun `human findability filter flags quiet deep only-move computer lines and respects ONNX policy`() {
        val narrowDiag = FastGameAnalyzer.MultiPvDecisionDiagnosis(
            type = FastGameAnalyzer.MultiPvDecisionType.ONLY_MOVE_MISS,
            spreadCp12 = 240,
            bestGapWinPct12 = 18.0,
            safeCandidateCount = 1
        )
        // Without ONNX: quiet 6-ply computer-only move -> score < 35
        val fallbackScore = FastGameAnalyzer.computeHumanFindabilityScore(
            onnxPolicyProbability = null,
            diagnosis = narrowDiag,
            bestMoveSan = "Kb1",
            refutationPvSize = 5,
            bestLineSize = 6
        )
        assertTrue("Expected engine-only findability < 35, got $fallbackScore", fallbackScore < 35)

        // With ONNX policy predicting 0.08 human probability -> low findability
        val onnxLow = FastGameAnalyzer.computeHumanFindabilityScore(
            onnxPolicyProbability = 0.08,
            diagnosis = narrowDiag,
            bestMoveSan = "Kb1",
            refutationPvSize = 4,
            bestLineSize = 4
        )
        assertTrue("Expected ONNX low score < 20, got $onnxLow", onnxLow < 20)

        // With ONNX policy predicting 0.72 human probability -> high findability
        val onnxHigh = FastGameAnalyzer.computeHumanFindabilityScore(
            onnxPolicyProbability = 0.72,
            diagnosis = narrowDiag,
            bestMoveSan = "Qxd5+",
            refutationPvSize = 2,
            bestLineSize = 2
        )
        assertTrue("Expected ONNX high score >= 75, got $onnxHigh", onnxHigh >= 75)
    }

    @Test
    fun `background clock analyzer classifies Impulse, Calculation, Time Trouble, and 3-4 move Domino Tilt`() {
        val blitzTc = MistakePsychologyAnalyzer.parseTimeControl("""[TimeControl "180+0"]""", "blitz")
        assertEquals(
            MistakePsychologyTag.TIME_TROUBLE,
            MistakePsychologyAnalyzer.classifyMovePsychology(
                remainingClockSec = 14f,
                spentClockSec = 2f,
                thresholds = blitzTc
            )
        )
        assertEquals(
            MistakePsychologyTag.IMPULSE_BLUNDER,
            MistakePsychologyAnalyzer.classifyMovePsychology(
                remainingClockSec = 140f,
                spentClockSec = 2.1f,
                thresholds = blitzTc
            )
        )
        assertEquals(
            MistakePsychologyTag.CALCULATION_MISS,
            MistakePsychologyAnalyzer.classifyMovePsychology(
                remainingClockSec = 110f,
                spentClockSec = 24f,
                thresholds = blitzTc
            )
        )

        // Domino / Tilt: 2 games with major errors; Game 1 has second blunder 4 plies later (2 moves), Game 2 has no follow-up -> 50% domino rate
        val pgnWithClocks = """
            [Event "Rated Blitz"]
            [TimeControl "180+0"]
            1. e4 { [%clk 0:03:00] } 1... e5 { [%clk 0:03:00] }
            2. Nf3 { [%clk 0:02:58] } 2... Nc6 { [%clk 0:02:57] }
            3. Bc4 { [%clk 0:02:56] } 3... Nf6 { [%clk 0:02:55] }
            4. Ng5 { [%clk 0:02:54] } 4... d5 { [%clk 0:02:53] }
        """.trimIndent()

        val g1 = GameSummaryItem(
            id = "g1", whiteName = "Hero", whiteRating = 1600, blackName = "Opp1", blackRating = 1600,
            result = "0-1", speed = "blitz", openingName = "Italian", eco = "C55", dateMillis = 1000L,
            pgn = pgnWithClocks, source = "lichess", hasServerEvals = true, userColor = PieceColor.WHITE
        )
        val g2 = g1.copy(id = "g2", dateMillis = 2000L)

        fun mistake(id: String, gameId: String, ply: Int, quality: String = "BLUNDER") = SavedMistakeRecordEntity(
            id = id, ownerUsername = "hero", gameId = gameId, ply = ply, moveSan = "Ng5",
            bestMoveSan = "d3", bestMoveUci = "d2d3", quality = quality, cpLoss = 250,
            categoryKey = MistakeCategory.HANGING_PIECE.key,
            categoryLabel = MistakeCategory.HANGING_PIECE.turkishLabel,
            phase = "Açılış", openingName = "Italian", fenBefore = "", fenAfter = "",
            opponentName = "Opp1", moverColor = "WHITE"
        )

        val summary = MistakePsychologyAnalyzer.analyzePsychologyAndDominoTilt(
            games = listOf(g1, g2),
            savedMistakes = listOf(
                mistake("m1", "g1", ply = 3),
                mistake("m2", "g1", ply = 7), // 4 plies = 2 moves later -> Domino!
                mistake("m3", "g2", ply = 3),
                mistake("m4", "g2", ply = 19) // 16 plies = 8 moves later -> NOT Domino
            )
        )

        assertEquals(2, summary.gamesWithFirstMajorError)
        assertEquals(1, summary.gamesWithDominoSecondError)
        assertEquals(50, summary.dominoRatePct)
        val hpPsych = summary.byCategory[MistakeCategory.HANGING_PIECE.key]
        assertNotNull(hpPsych)
        assertTrue("Expected impulse blunders from 2s blitz moves", hpPsych!!.impulseCount >= 2)
        assertTrue(hpPsych.insightSentenceTr.contains("dürtüsel", ignoreCase = true))
    }
}
