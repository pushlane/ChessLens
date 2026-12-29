package com.example

import com.example.core.chess.ChessMove
import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.Evaluation
import com.example.core.chess.GameSummaryItem
import com.example.core.chess.MistakeCategorizer
import com.example.core.chess.MistakeCategory
import com.example.core.chess.MistakeEducationCatalog
import com.example.core.chess.MoveQuality
import com.example.core.chess.PgnParser
import com.example.core.chess.PieceColor
import com.example.core.chess.STARTING_FEN
import com.example.core.engine.EngineFallbackHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic, offline 20-case Golden Positions & Accuracy regression suite.
 * Verifies exact chess rules, tactical motifs, terminal/draw handling,
 * Lichess win%/accuracy math, mistake categorization, and single-source Turkish coaching text.
 */
class GoldenPositionsAccuracyTest {

    // 1. Castling (kingside & queenside) legality and right updates
    @Test
    fun golden01_castlingBothSidesAndRightsUpdate() {
        val fen = "r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQkq - 0 1"
        val state = ChessRulesEngine.parseFen(fen)
        val legalUcis = ChessRulesEngine.generateLegalMoves(state).map { it.toUci() }.toSet()
        assertTrue("Kingside castling must be legal", "e1g1" in legalUcis)
        assertTrue("Queenside castling must be legal", "e1c1" in legalUcis)

        val afterKs = ChessRulesEngine.applyMove(state, ChessMove.fromUci("e1g1")!!)!!
        assertEquals("kq", afterKs.castling)
        assertEquals("O-O", ChessRulesEngine.toSan(state, ChessMove.fromUci("e1g1")!!))
        assertEquals("O-O-O", ChessRulesEngine.toSan(state, ChessMove.fromUci("e1c1")!!))
    }

    // 2. Illegal castling through check
    @Test
    fun golden02_castlingThroughCheckIsIllegal() {
        // Black rook on f8 controls f1 with clear f-file -> White cannot castle kingside
        val fen = "5r2/8/8/8/8/8/4P1PP/R3K2R w KQ - 0 1"
        val state = ChessRulesEngine.parseFen(fen)
        val legalUcis = ChessRulesEngine.generateLegalMoves(state).map { it.toUci() }.toSet()
        assertFalse("Kingside castling through f1 attack must be illegal", "e1g1" in legalUcis)
        assertTrue("Queenside castling remains legal", "e1c1" in legalUcis)
    }

    // 3. En passant capture legality & pawn removal
    @Test
    fun golden03_enPassantCaptureRemovesCapturedPawn() {
        val fen = "4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1"
        val state = ChessRulesEngine.parseFen(fen)
        val epMove = ChessMove.fromUci("e5d6")!!
        val legalUcis = ChessRulesEngine.generateLegalMoves(state).map { it.toUci() }.toSet()
        assertTrue("En passant e5xd6 must be legal", "e5d6" in legalUcis)
        val next = ChessRulesEngine.applyMove(state, epMove)!!
        assertFalse("Captured d5 pawn must be removed", next.toFen().substringBefore(' ').contains("3pP"))
        assertTrue(next.toFen().contains("3P4"))
    }

    // 4. Horizontal pin forbids en passant capture
    @Test
    fun golden04_enPassantHorizontallyPinnedIsIllegal() {
        // White king on a5, white pawn e5, black pawn d5, black rook h5 -> exd6 exposes king to rook!
        val fen = "4k3/8/8/K2pP2r/8/8/8/8 w - d6 0 1"
        val state = ChessRulesEngine.parseFen(fen)
        val legalUcis = ChessRulesEngine.generateLegalMoves(state).map { it.toUci() }.toSet()
        assertFalse("Pinned en passant must be illegal", "e5d6" in legalUcis)
    }

    // 5. Promotion to Queen and Knight underpromotion
    @Test
    fun golden05_pawnPromotionAndUnderpromotionSan() {
        val fen = "4k3/P7/8/8/8/8/8/4K3 w - - 0 1"
        val state = ChessRulesEngine.parseFen(fen)
        val legalUcis = ChessRulesEngine.generateLegalMoves(state).map { it.toUci() }.toSet()
        assertTrue("a7a8q" in legalUcis)
        assertTrue("a7a8n" in legalUcis)
        assertTrue("a7a8r" in legalUcis)
        assertTrue("a7a8b" in legalUcis)
        assertEquals("a8=Q+", ChessRulesEngine.toSan(state, ChessMove.fromUci("a7a8q")!!))
        assertEquals("a8=N", ChessRulesEngine.toSan(state, ChessMove.fromUci("a7a8n")!!))
    }

    // 6. Stalemate detection via rules & EngineFallbackHelper
    @Test
    fun golden06_stalemateReturnsZeroEvalAndPatLabel() {
        val fen = "7k/5Q2/6K1/8/8/8/8/8 b - - 0 1"
        val state = ChessRulesEngine.parseFen(fen)
        val legal = ChessRulesEngine.generateLegalMoves(state)
        assertTrue(legal.isEmpty())
        assertFalse(ChessRulesEngine.isInCheck(state, PieceColor.BLACK))

        val res = EngineFallbackHelper.terminalOrDrawResultOrNull(fen, state, legal)
        assertNotNull(res)
        assertEquals("Pat", res!!.sourceLabel)
        assertEquals(0, res.lines.first().evaluation.cp)
        assertNull(res.lines.first().evaluation.mate)
    }

    // 7. Insufficient material draw (K+N vs K, K+B vs K)
    @Test
    fun golden07_insufficientMaterialDrawShortcuts() {
        val knVsK = "8/8/4k3/8/8/3N4/8/4K3 w - - 0 1"
        val stateN = ChessRulesEngine.parseFen(knVsK)
        assertTrue(ChessRulesEngine.isInsufficientMaterial(stateN))
        val resN = EngineFallbackHelper.terminalOrDrawResultOrNull(
            knVsK,
            stateN,
            ChessRulesEngine.generateLegalMoves(stateN)
        )
        assertNotNull(resN)
        assertEquals("Yetersiz Materyal", resN!!.sourceLabel)

        val kbVsK = "8/8/4k3/8/8/3B4/8/4K3 w - - 0 1"
        assertTrue(ChessRulesEngine.isInsufficientMaterial(ChessRulesEngine.parseFen(kbVsK)))
    }

    // 8. Fifty-move draw rule
    @Test
    fun golden08_fiftyMoveDrawDetectedAt100HalfMoves() {
        val fen = "4k3/8/8/8/8/8/4R3/4K3 w - - 100 60"
        val state = ChessRulesEngine.parseFen(fen)
        assertTrue(ChessRulesEngine.isFiftyMoveDraw(state))
        val res = EngineFallbackHelper.terminalOrDrawResultOrNull(
            fen,
            state,
            ChessRulesEngine.generateLegalMoves(state)
        )
        assertNotNull(res)
        assertEquals("50 Hamle Berabere", res!!.sourceLabel)
    }

    // 9. Mate-in-1 back-rank checkmate
    @Test
    fun golden09_mateInOneBackRankDetected() {
        val fen = "6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1"
        val state = ChessRulesEngine.parseFen(fen)
        val after = ChessRulesEngine.applyMove(state, ChessMove.fromUci("d1d8")!!)!!
        val afterLegal = ChessRulesEngine.generateLegalMoves(after)
        assertTrue(afterLegal.isEmpty())
        assertTrue(ChessRulesEngine.isInCheck(after, PieceColor.BLACK))

        val res = EngineFallbackHelper.terminalOrDrawResultOrNull(after.toFen(), after, afterLegal)
        assertNotNull(res)
        assertEquals("Mat", res!!.sourceLabel)
        assertEquals(1, res.lines.first().evaluation.mate)
    }

    // 10. Mate-in-2 forced line (1. Qf6+ Rg7 2. Qxg7#)
    @Test
    fun golden10_mateInTwoSequenceEndsInCheckmate() {
        val fen = "6rk/5Q1p/7K/8/8/8/8/8 w - - 0 1"
        val s0 = ChessRulesEngine.parseFen(fen)
        val s1 = ChessRulesEngine.applyMove(s0, ChessMove.fromUci("f7f6")!!)!!
        val blackReplies = ChessRulesEngine.generateLegalMoves(s1)
        assertEquals("Only Rg7 is legal after Qf6+", listOf("g8g7"), blackReplies.map { it.toUci() })
        val s2 = ChessRulesEngine.applyMove(s1, ChessMove.fromUci("g8g7")!!)!!
        val s3 = ChessRulesEngine.applyMove(s2, ChessMove.fromUci("f6g7")!!)!!
        assertTrue(ChessRulesEngine.isInCheck(s3, PieceColor.BLACK))
        assertTrue("1. Qf6+ Rg7 2. Qxg7# must be checkmate", ChessRulesEngine.generateLegalMoves(s3).isEmpty())
    }

    // 11. Knight fork royal/rook attack
    @Test
    fun golden11_knightForkAttacksKingAndRook() {
        val fen = "r3k3/8/8/3N4/8/8/8/4K3 w - - 0 1"
        val s0 = ChessRulesEngine.parseFen(fen)
        val fork = ChessMove.fromUci("d5c7")!!
        val after = ChessRulesEngine.applyMove(s0, fork)!!
        assertTrue("Nc7+ must give check to e8 king", ChessRulesEngine.isInCheck(after, PieceColor.BLACK))
        assertEquals("Nc7+", ChessRulesEngine.toSan(s0, fork))
        val blackReplies = ChessRulesEngine.generateLegalMoves(after)
        assertTrue("Black king must move out of check", blackReplies.all { it.toUci().startsWith("e8") })
    }

    // 12. Absolute pin prevents knight from moving
    @Test
    fun golden12_absolutePinFreezesKnight() {
        // White king e1, white knight e2, black rook e8
        val fen = "4r2k/8/8/8/8/8/4N3/4K3 w - - 0 1"
        val state = ChessRulesEngine.parseFen(fen)
        val knightMoves = ChessRulesEngine.generateLegalMoves(state).filter { it.toUci().startsWith("e2") }
        assertTrue("Pinned knight on e2 must have zero legal moves", knightMoves.isEmpty())
    }

    // 13. Discovered check detection
    @Test
    fun golden13_discoveredCheckByMovingBishop() {
        // White rook on e1, white bishop on e4, black king on e8
        val fen = "4k3/8/8/8/4B3/8/8/4R2K w - - 0 1"
        val state = ChessRulesEngine.parseFen(fen)
        val move = ChessMove.fromUci("e4c6")!!
        val after = ChessRulesEngine.applyMove(state, move)!!
        assertTrue("Moving Be4 discovers check from Re1", ChessRulesEngine.isInCheck(after, PieceColor.BLACK))
        assertTrue(ChessRulesEngine.toSan(state, move).endsWith("+"))
    }

    // 14. Passed pawn endgame advance & check
    @Test
    fun golden14_passedPawnPromotionWithCheck() {
        val fen = "4k3/1P6/8/8/8/8/8/4K3 w - - 0 1"
        val state = ChessRulesEngine.parseFen(fen)
        val promo = ChessMove.fromUci("b7b8q")!!
        val after = ChessRulesEngine.applyMove(state, promo)!!
        assertTrue(ChessRulesEngine.isInCheck(after, PieceColor.BLACK))
        assertEquals("b8=Q+", ChessRulesEngine.toSan(state, promo))
    }

    // 15. Centipawn -> Win% monotonicity and symmetry
    @Test
    fun golden15_centipawnToWinPercentIsSymmetricAndMonotonic() {
        val eq = Evaluation(cp = 0).moverWinPercent(PieceColor.WHITE)
        assertEquals(50.0, eq, 0.01)

        val plus100W = Evaluation(cp = 100).moverWinPercent(PieceColor.WHITE)
        val minus100B = Evaluation(cp = -100).moverWinPercent(PieceColor.BLACK)
        assertEquals(plus100W, minus100B, 0.01)

        val plus300W = Evaluation(cp = 300).moverWinPercent(PieceColor.WHITE)
        val mateW = Evaluation(cp = 10_000, mate = 3).moverWinPercent(PieceColor.WHITE)
        assertTrue(plus100W > eq)
        assertTrue(plus300W > plus100W)
        assertTrue(mateW > plus300W)
    }

    // 16. Lichess accuracy & move classification boundary checks
    @Test
    fun golden16_classifyMoveBoundariesMatchExpectedSeverity() {
        val before = Evaluation(cp = 20)
        val best = Evaluation.classifyMove(PieceColor.WHITE, before, Evaluation(cp = 20), matchesBestUci = true).first
        val good = Evaluation.classifyMove(PieceColor.WHITE, before, Evaluation(cp = -10)).first
        val inacc = Evaluation.classifyMove(PieceColor.WHITE, before, Evaluation(cp = -65)).first
        val mistake = Evaluation.classifyMove(PieceColor.WHITE, before, Evaluation(cp = -140)).first
        val blunder = Evaluation.classifyMove(PieceColor.WHITE, before, Evaluation(cp = -320)).first

        assertEquals(MoveQuality.BEST, best)
        assertTrue(good == MoveQuality.GOOD || good == MoveQuality.BEST)
        assertEquals(MoveQuality.INACCURACY, inacc)
        assertEquals(MoveQuality.MISTAKE, mistake)
        assertEquals(MoveQuality.BLUNDER, blunder)
    }

    // 17. Deterministic MistakeCategorizer result on identical input
    @Test
    fun golden17_mistakeCategorizerIsDeterministic() {
        val pgn = """
            [Event "Golden"]
            [Result "*"]

            1. e4 e5 2. Nf3 Nc6 3. Bb5 a6 4. Bxc6 dxc6 5. Nxe5 Qd4 *
        """.trimIndent()
        val parsed = PgnParser.parseGame(pgn)
        val nodes = parsed.nodes.mapIndexed { idx, n ->
            when (n.ply) {
                6 -> n.copy(evaluation = Evaluation(cp = 15, depth = 14, sourceLabel = "Test"), bestMoveUci = "b5a4", bestMoveSan = "Ba4")
                7 -> n.copy(evaluation = Evaluation(cp = -280, depth = 14, sourceLabel = "Test"), quality = MoveQuality.BLUNDER, cpLoss = 295, winDropPct = 24.0)
                else -> if (idx == 0) n.copy(evaluation = Evaluation(cp = 20, depth = 14, sourceLabel = "Test")) else n
            }
        }
        val game = GameSummaryItem(
            id = "golden_g1",
            whiteName = "W",
            whiteRating = 1600,
            blackName = "B",
            blackRating = 1600,
            result = "*",
            speed = "rapid",
            openingName = "Ruy Lopez",
            eco = "C68",
            dateMillis = 1_700_000_000_000L,
            pgn = pgn,
            source = "lichess",
            userColor = PieceColor.WHITE
        )
        val firstRun = MistakeCategorizer.analyzeGameMistakes(game, nodes)
        val secondRun = MistakeCategorizer.analyzeGameMistakes(game, nodes)
        assertEquals(firstRun.mistakes.map { it.category }, secondRun.mistakes.map { it.category })
        assertEquals(firstRun.mistakes.map { it.detailReason }, secondRun.mistakes.map { it.detailReason })
        assertTrue(firstRun.mistakes.isNotEmpty())
    }

    // 18. Single-source MistakeEducationCatalog coverage for all 30 categories & shared notices
    @Test
    fun golden18_mistakeEducationCatalogCoversAllCategoriesConsistently() {
        assertEquals(30, MistakeCategory.entries.size)
        for (cat in MistakeCategory.entries) {
            val topic = MistakeEducationCatalog.forCategory(cat, totalCount = 2, blunderCount = 1, avgCpLoss = 160, sharePct = 15)
            assertTrue("whatIsIt blank for $cat", topic.whatIsIt.isNotBlank())
            assertTrue("whyInYourGames blank for $cat", topic.whyInYourGames.isNotBlank())
            assertTrue("howToImprove blank for $cat", topic.howToImprove.isNotBlank())
            val steps = MistakeEducationCatalog.concreteImproveSteps(cat, primaryPhase = "Oyun Ortası")
            assertEquals("Expected 3 concrete improvement steps for $cat", 3, steps.size)
            assertTrue(steps.all { it.isNotBlank() })
        }
        assertNull(MistakeEducationCatalog.lowDataNoticeFor(0))
        assertNotNull(MistakeEducationCatalog.lowDataNoticeFor(3))
        assertNull(MistakeEducationCatalog.lowDataNoticeFor(MistakeEducationCatalog.MIN_RECOMMENDED_GAMES_FOR_STABILITY))
        assertTrue(MistakeEducationCatalog.INSUFFICIENT_DATA_TR.isNotBlank())
    }

    // 19. Turkish character preservation in single-source catalog
    @Test
    fun golden19_turkishCharactersPreservedInCatalog() {
        val sample = MistakeEducationCatalog.forCategory(
            MistakeCategory.KING_SAFETY,
            totalCount = 4,
            blunderCount = 2,
            avgCpLoss = 210,
            sharePct = 20
        )
        val combined = sample.title + sample.whatIsIt + sample.whyInYourGames + sample.howToImprove
        assertTrue(combined.contains('ğ'))
        assertTrue(combined.contains('ş'))
        assertTrue(combined.contains('ı'))
        assertTrue(combined.contains('ö'))
        assertTrue(combined.contains('ü'))
        assertTrue(combined.contains('ç'))
        assertTrue(MistakeEducationCatalog.INSUFFICIENT_DATA_TR.contains('ü'))
    }

    // 20. EngineFallbackHelper unavailable contract on normal positions
    @Test
    fun golden20_engineFallbackHelperUnavailableContract() {
        val state = ChessRulesEngine.parseFen(STARTING_FEN)
        val legal = ChessRulesEngine.generateLegalMoves(state)
        assertNull(EngineFallbackHelper.terminalOrDrawResultOrNull(STARTING_FEN, state, legal))
        val unavailable = EngineFallbackHelper.unavailableResult(STARTING_FEN)
        assertTrue(unavailable.lines.isEmpty())
        assertEquals(EngineFallbackHelper.UNAVAILABLE_LABEL, unavailable.sourceLabel)
    }
}
