package com.example

import com.example.core.chess.Evaluation
import com.example.core.chess.LichessEngineEnhancements
import com.example.core.chess.MoveNode
import com.example.core.chess.MoveQuality
import com.example.core.chess.PgnParser
import com.example.core.chess.PieceColor
import com.example.core.chess.PieceType
import com.example.core.chess.STARTING_FEN
import com.example.core.chess.TablebaseOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LichessEngineEnhancementsTest {

    @Test
    fun countPiecesInFen_countsAccurately() {
        assertEquals(32, LichessEngineEnhancements.countPiecesInFen(STARTING_FEN))
        assertEquals(3, LichessEngineEnhancements.countPiecesInFen("8/8/8/4k3/8/8/4R3/4K3 w - - 0 1"))
        assertEquals(7, LichessEngineEnhancements.countPiecesInFen("4k3/p7/8/8/8/8/PP1R4/4K1N1 w - - 0 1"))
    }

    @Test
    fun parseTablebaseJson_invertsMoveCategoryForSideToMove() {
        val sampleJson = """
            {
              "category": "win",
              "dtz": 15,
              "dtm": 12,
              "checkmate": false,
              "stalemate": false,
              "insufficient_material": false,
              "moves": [
                { "uci": "e2e7", "san": "Re7+", "category": "loss", "dtz": -14, "dtm": -11, "zeroing": false, "checkmate": false, "stalemate": false },
                { "uci": "e2e5", "san": "Rxe5", "category": "draw", "dtz": 0, "dtm": null, "zeroing": true, "checkmate": false, "stalemate": false },
                { "uci": "e1d1", "san": "Kd1", "category": "win", "dtz": 20, "dtm": null, "zeroing": false, "checkmate": false, "stalemate": false }
              ]
            }
        """.trimIndent()

        val parsed = LichessEngineEnhancements.parseTablebaseJson("8/8/8/4k3/8/8/4R3/4K3 w - - 0 1", sampleJson)
        assertEquals(TablebaseOutcome.WIN, parsed.outcome)
        assertEquals(15, parsed.dtz)
        assertEquals(12, parsed.dtm)
        assertEquals(3, parsed.moves.size)
        // Opponent "loss" means WIN for mover
        assertEquals(TablebaseOutcome.WIN, parsed.moves[0].outcomeForMover)
        assertEquals(TablebaseOutcome.DRAW, parsed.moves[1].outcomeForMover)
        assertEquals(TablebaseOutcome.LOSS, parsed.moves[2].outcomeForMover)
        assertEquals("DTM 12", LichessEngineEnhancements.formatTablebaseDistance(parsed.dtz, parsed.dtm))
    }

    @Test
    fun computeWdlProbabilities_sumsTo100AndMatchesSign() {
        val equal = LichessEngineEnhancements.computeWdlProbabilities(Evaluation(cp = 0))
        assertEquals(100, equal.whiteWinPct + equal.drawPct + equal.blackWinPct)
        assertTrue(equal.drawPct >= 70)

        val whiteWinning = LichessEngineEnhancements.computeWdlProbabilities(Evaluation(cp = 450))
        assertEquals(100, whiteWinning.whiteWinPct + whiteWinning.drawPct + whiteWinning.blackWinPct)
        assertTrue(whiteWinning.whiteWinPct >= 80)

        val blackMate = LichessEngineEnhancements.computeWdlProbabilities(Evaluation(mate = -3))
        assertEquals(0, blackMate.whiteWinPct)
        assertEquals(0, blackMate.drawPct)
        assertEquals(100, blackMate.blackWinPct)
    }

    @Test
    fun computeMaterialBalance_tracksCapturesAndAdvantage() {
        val start = LichessEngineEnhancements.computeMaterialBalance(STARTING_FEN)
        assertEquals(0, start.netAdvantageWhite)
        assertTrue(start.capturedByWhite.isEmpty())
        assertTrue(start.capturedByBlack.isEmpty())

        // Black missing queen and one rook => White +14
        val whiteUpQr = LichessEngineEnhancements.computeMaterialBalance(
            "rnb1kbn1/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQq - 0 1"
        )
        assertEquals(14, whiteUpQr.netAdvantageWhite)
        assertEquals(listOf(PieceType.QUEEN, PieceType.ROOK), whiteUpQr.capturedByWhite)
        assertTrue(whiteUpQr.capturedByBlack.isEmpty())
    }

    @Test
    fun computePlayerComparison_separatesWhiteAndBlackStats() {
        val nodes = listOf(
            MoveNode(id = 0, parentId = null, ply = 0, fen = STARTING_FEN, san = "", uci = "", mover = PieceColor.BLACK),
            MoveNode(id = 1, parentId = 0, ply = 1, fen = STARTING_FEN, san = "e4", uci = "e2e4", mover = PieceColor.WHITE, evaluation = Evaluation(cp = 20), quality = MoveQuality.BEST, cpLoss = 0),
            MoveNode(id = 2, parentId = 1, ply = 2, fen = STARTING_FEN, san = "e5", uci = "e7e5", mover = PieceColor.BLACK, evaluation = Evaluation(cp = 120), quality = MoveQuality.MISTAKE, cpLoss = 100),
            MoveNode(id = 3, parentId = 2, ply = 3, fen = STARTING_FEN, san = "Qh5", uci = "d1h5", mover = PieceColor.WHITE, evaluation = Evaluation(cp = -200), quality = MoveQuality.BLUNDER, cpLoss = 320),
            MoveNode(id = 4, parentId = 3, ply = 4, fen = STARTING_FEN, san = "Nf6", uci = "g8f6", mover = PieceColor.BLACK, evaluation = Evaluation(cp = -160), quality = MoveQuality.INACCURACY, cpLoss = 40)
        )
        val (w, b) = LichessEngineEnhancements.computePlayerComparison(nodes)
        assertEquals(2, w.moveCount)
        assertEquals(160, w.acpl)
        assertEquals(1, w.bestOrBetter)
        assertEquals(1, w.blunders)

        assertEquals(2, b.moveCount)
        assertEquals(70, b.acpl)
        assertEquals(1, b.mistakes)
        assertEquals(1, b.inaccuracies)
    }

    @Test
    fun exportToPgn_includesPersonalMoveComment() {
        val nodes = listOf(
            MoveNode(id = 0, parentId = null, ply = 0, fen = STARTING_FEN, san = "", uci = "", mover = PieceColor.BLACK, children = listOf(1)),
            MoveNode(
                id = 1,
                parentId = 0,
                ply = 1,
                fen = STARTING_FEN,
                san = "e4",
                uci = "e2e4",
                mover = PieceColor.WHITE,
                evaluation = Evaluation(cp = 30),
                comment = "Merkezi kontrol et"
            )
        )
        val pgn = PgnParser.exportToPgn(mapOf("Event" to "Test"), nodes, "*")
        assertTrue(pgn.contains("{[%eval 0.30] Merkezi kontrol et}"))
    }
}
