package com.example

import com.example.core.chess.ChessMove
import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.Evaluation
import com.example.core.chess.GameAnalysisSerializer
import com.example.core.chess.GameSummaryItem
import com.example.core.chess.MistakeCategorizer
import com.example.core.chess.MistakeCategory
import com.example.core.chess.MoveQuality
import com.example.core.chess.PgnParser
import com.example.core.chess.PieceColor
import com.example.core.chess.STARTING_FEN
import com.example.core.chess.Square
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessRulesTest {

    @Test
    fun startingPositionHasTwentyLegalMoves() {
        val state = ChessRulesEngine.parseFen(STARTING_FEN)
        val moves = ChessRulesEngine.generateLegalMoves(state)
        assertEquals(20, moves.size)
        assertEquals(STARTING_FEN, state.toFen())
    }

    @Test
    fun castlingAndEnPassantWorkProperly() {
        val castleFen = "r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQkq - 0 1"
        val castleState = ChessRulesEngine.parseFen(castleFen)
        val castleMoves = ChessRulesEngine.generateLegalMoves(castleState, Square.fromAlgebraic("e1"))
        assertTrue(castleMoves.any { it.to == Square.fromAlgebraic("g1") })
        assertTrue(castleMoves.any { it.to == Square.fromAlgebraic("c1") })

        val epFen = "rnbqkbnr/ppp1p1pp/8/3pPp2/8/8/PPPP1PPP/RNBQKBNR w KQkq f6 0 3"
        val epState = ChessRulesEngine.parseFen(epFen)
        val epMove = ChessRulesEngine.parseSan(epState, "exf6")
        assertNotNull(epMove)
        val afterEp = ChessRulesEngine.applyMove(epState, epMove!!)
        assertNotNull(afterEp)
        assertEquals(null, afterEp!!.pieceAt(Square.fromAlgebraic("f5")!!))
    }

    @Test
    fun pgnParserReadsEmbeddedEvalsAndClassifiesBlunder() {
        val pgn = """
            [Event "Test"]
            [White "Alice"]
            [Black "Bob"]
            [Result "0-1"]

            1. e4 {[%eval 0.25]} 1... e5 {[%eval 0.22]} 2. f3 {[%eval -1.40]} 2... Qh4+ {[%eval -3.20]} 0-1
        """.trimIndent()
        val parsed = PgnParser.parseGame(pgn)
        assertEquals(5, parsed.nodes.size)
        assertEquals("e4", parsed.nodes[1].san)
        assertEquals(-140, parsed.nodes[3].evaluation?.cp)
        assertTrue(
            parsed.nodes[3].quality == MoveQuality.MISTAKE ||
                parsed.nodes[3].quality == MoveQuality.BLUNDER
        )
        assertFalse(parsed.nodes[1].uci.isBlank())
    }

    @Test
    fun checkmateDetectionWorksForFoolsMate() {
        var state = ChessRulesEngine.parseFen(STARTING_FEN)
        listOf("f2f3", "e7e5", "g2g4", "d8h4").forEach { uci ->
            val m = ChessMove.fromUci(uci)!!
            state = ChessRulesEngine.applyMove(state, m)!!
        }
        assertTrue(ChessRulesEngine.isInCheck(state, state.sideToMove))
        assertTrue(ChessRulesEngine.generateLegalMoves(state).isEmpty())
    }

    @Test
    fun mistakeCategorizerDetectsMateBlunderAndRespectsColorFilter() {
        val pgn = "1. f3 e5 2. g4 Qh4#"
        val parsed = PgnParser.parseGame(pgn)
        val evaluated = parsed.nodes.mapIndexed { idx, node ->
            when (idx) {
                0 -> node.copy(evaluation = Evaluation(cp = 20))
                1 -> node.copy(evaluation = Evaluation(cp = -80), quality = MoveQuality.INACCURACY, cpLoss = 100)
                2 -> node.copy(evaluation = Evaluation(cp = -90), quality = MoveQuality.GOOD, cpLoss = 10, bestMoveUci = "d2d4", bestMoveSan = "d4")
                3 -> node.copy(evaluation = Evaluation(mate = -1), quality = MoveQuality.BLUNDER, cpLoss = 900)
                4 -> node.copy(evaluation = Evaluation(mate = -1), quality = MoveQuality.BEST, cpLoss = 0)
                else -> node
            }
        }
        val sampleGame = GameSummaryItem(
            id = "test_g1",
            whiteName = "Player",
            whiteRating = 1500,
            blackName = "Opponent",
            blackRating = 1500,
            result = "0-1",
            speed = "blitz",
            openingName = "Barnes Opening",
            eco = "A00",
            dateMillis = 1700000000000L,
            pgn = pgn,
            source = "pgn",
            userColor = PieceColor.WHITE
        )

        val summaryWithoutInacc = MistakeCategorizer.analyzeGameMistakes(
            game = sampleGame,
            nodes = evaluated,
            includeInaccuracies = false
        )
        assertEquals(1, summaryWithoutInacc.blunderCount)
        assertEquals(1, summaryWithoutInacc.mistakes.size)
        assertEquals(MistakeCategory.MATE_OVERSIGHT, summaryWithoutInacc.mistakes.first().category)

        val summaryWithInacc = MistakeCategorizer.analyzeGameMistakes(
            game = sampleGame,
            nodes = evaluated
        )
        // Default now includes inaccuracies (?!) as well as ? and ??
        assertEquals(2, summaryWithInacc.mistakes.size)
        assertTrue(summaryWithInacc.mistakes.all { it.detailReason.isNotBlank() })
    }

    @Test
    fun mistakeCategorizerDetectsHangingPieceConcretely() {
        // After 1. e4 e5 2. Nf3 Nc6 3. Ng5?? White puts the knight on g5 where Qd8 captures it undefended.
        val pgn = "1. e4 e5 2. Nf3 Nc6 3. Ng5"
        val parsed = PgnParser.parseGame(pgn)
        val evaluated = parsed.nodes.mapIndexed { idx, node ->
            when (idx) {
                4 -> node.copy(evaluation = Evaluation(cp = 30), quality = MoveQuality.GOOD, bestMoveUci = "f1b5", bestMoveSan = "Bb5")
                5 -> node.copy(evaluation = Evaluation(cp = -320), quality = MoveQuality.BLUNDER, cpLoss = 350)
                else -> node.copy(evaluation = Evaluation(cp = 25), quality = MoveQuality.BOOK)
            }
        }
        val sampleGame = GameSummaryItem(
            id = "test_hang",
            whiteName = "Player",
            whiteRating = 1400,
            blackName = "Opponent",
            blackRating = 1400,
            result = "0-1",
            speed = "rapid",
            openingName = "King's Knight",
            eco = "C40",
            dateMillis = 1700000000000L,
            pgn = pgn,
            source = "pgn",
            userColor = PieceColor.WHITE
        )
        val summary = MistakeCategorizer.analyzeGameMistakes(sampleGame, evaluated)
        assertEquals(1, summary.mistakes.size)
        val m = summary.mistakes.first()
        assertEquals(MistakeCategory.HANGING_PIECE, m.category)
        assertTrue(m.detailReason.contains("g5"))
    }

    @Test
    fun mistakeCategorizerDetectsBadTradeConcretely() {
        // After 1. e4 e5 2. Nf3 Nc6 3. Nxe5?? White gives up a knight for a defended pawn.
        val pgn = "1. e4 e5 2. Nf3 Nc6 3. Nxe5"
        val parsed = PgnParser.parseGame(pgn)
        val evaluated = parsed.nodes.mapIndexed { idx, node ->
            when (idx) {
                4 -> node.copy(evaluation = Evaluation(cp = 30), quality = MoveQuality.GOOD, bestMoveUci = "f1b5", bestMoveSan = "Bb5")
                5 -> node.copy(evaluation = Evaluation(cp = -260), quality = MoveQuality.BLUNDER, cpLoss = 290)
                else -> node.copy(evaluation = Evaluation(cp = 25), quality = MoveQuality.BOOK)
            }
        }
        val sampleGame = GameSummaryItem(
            id = "test_trade",
            whiteName = "Player",
            whiteRating = 1400,
            blackName = "Opponent",
            blackRating = 1400,
            result = "0-1",
            speed = "rapid",
            openingName = "King's Knight",
            eco = "C40",
            dateMillis = 1700000000000L,
            pgn = pgn,
            source = "pgn",
            userColor = PieceColor.WHITE
        )
        val summary = MistakeCategorizer.analyzeGameMistakes(sampleGame, evaluated)
        assertEquals(1, summary.mistakes.size)
        val m = summary.mistakes.first()
        assertEquals(MistakeCategory.BAD_TRADE, m.category)
        assertTrue(m.detailReason.contains("e5"))
    }

    @Test
    fun engineFallbackHelperHandlesTerminalAndNormalPositions() {
        val startState = ChessRulesEngine.parseFen(STARTING_FEN)
        val startLegal = ChessRulesEngine.generateLegalMoves(startState)
        assertEquals(null, com.example.core.engine.EngineFallbackHelper.terminalOrDrawResultOrNull(STARTING_FEN, startState, startLegal))

        val unavail = com.example.core.engine.EngineFallbackHelper.unavailableResult(STARTING_FEN)
        assertTrue(unavail.lines.isEmpty())
        assertEquals(com.example.core.engine.EngineFallbackHelper.UNAVAILABLE_LABEL, unavail.sourceLabel)
    }

    @Test
    fun spacedRepetitionScheduleAdvancesOnSuccessAndResetsOnFailure() {
        val now = 1_700_000_000_000L
        val (s1, due1) = com.example.core.chess.SpacedRepetitionSchedule.nextSchedule(0, solved = true, nowMs = now)
        assertEquals(1, s1)
        assertTrue(due1 > now)

        val (s2, due2) = com.example.core.chess.SpacedRepetitionSchedule.nextSchedule(1, solved = true, nowMs = now)
        assertEquals(2, s2)
        assertTrue(due2 > due1)

        val (sMax, _) = com.example.core.chess.SpacedRepetitionSchedule.nextSchedule(4, solved = true, nowMs = now)
        assertEquals(4, sMax)

        val (sFail, dueFail) = com.example.core.chess.SpacedRepetitionSchedule.nextSchedule(3, solved = false, nowMs = now)
        assertEquals(1, sFail)
        assertTrue(dueFail > now)
    }

    @Test
    fun playerInsightsEngineComputesAllTenFeaturesAccurately() {
        val now = 1_700_100_000_000L
        val evalJsonWinningConverted = """[{"eval":20},{"eval":35},{"eval":90},{"eval":150},{"eval":260},{"eval":420}]"""
        val evalJsonLosingSaved = """[{"eval":20},{"eval":10},{"eval":-40},{"eval":-120},{"eval":-260},{"eval":0}]"""

        val games = listOf(
            GameSummaryItem(
                id = "g1", whiteName = "Me", whiteRating = 1500, blackName = "Opp1", blackRating = 1650,
                result = "0-1", speed = "blitz", openingName = "Sicilian Defense", eco = "B20",
                dateMillis = now - 600_000L, pgn = "1. e4 c5 0-1", source = "lichess",
                whiteAccuracy = 72, hasServerEvals = true, userColor = PieceColor.WHITE,
                analysisJson = evalJsonLosingSaved
            ),
            GameSummaryItem(
                id = "g2", whiteName = "Me", whiteRating = 1500, blackName = "Opp2", blackRating = 1520,
                result = "0-1", speed = "blitz", openingName = "Sicilian Defense", eco = "B20",
                dateMillis = now - 500_000L, pgn = "1. e4 c5 0-1", source = "lichess",
                whiteAccuracy = 68, hasServerEvals = true, userColor = PieceColor.WHITE,
                analysisJson = ""
            ),
            GameSummaryItem(
                id = "g3", whiteName = "Me", whiteRating = 1500, blackName = "Opp3", blackRating = 1350,
                result = "1/2-1/2", speed = "blitz", openingName = "Italian Game", eco = "C50",
                dateMillis = now - 400_000L, pgn = "1. e4 e5 1/2-1/2", source = "lichess",
                whiteAccuracy = 64, hasServerEvals = true, userColor = PieceColor.WHITE,
                analysisJson = evalJsonLosingSaved
            ),
            GameSummaryItem(
                id = "g4", whiteName = "Me", whiteRating = 1500, blackName = "Opp4", blackRating = 1380,
                result = "1-0", speed = "blitz", openingName = "Italian Game", eco = "C50",
                dateMillis = now - 300_000L, pgn = "1. e4 e5 1-0", source = "lichess",
                whiteAccuracy = 88, hasServerEvals = true, userColor = PieceColor.WHITE,
                analysisJson = evalJsonWinningConverted
            )
        )

        val mistakes = listOf(
            com.example.data.local.SavedMistakeRecordEntity(
                id = "mk_g1_10", ownerUsername = "Me", gameId = "g1", ply = 10,
                moveSan = "Rh7", bestMoveSan = "Rh5", bestMoveUci = "h1h5",
                quality = "BLUNDER", cpLoss = 320,
                categoryKey = MistakeCategory.HANGING_PIECE.key,
                categoryLabel = MistakeCategory.HANGING_PIECE.turkishLabel,
                detailReason = "Kale boşta", phase = "Oyun Sonu",
                openingName = "Sicilian Defense",
                fenBefore = "4k3/8/8/8/8/8/4P3/4K2R w K - 0 40",
                fenAfter = "4k3/7R/8/8/8/8/4P3/4K3 b - - 1 40",
                opponentName = "Opp1", moverColor = "WHITE",
                savedAt = now - 600_000L,
                cognitiveTag = com.example.core.chess.CognitiveMistakeTag.RUSHED.key,
                srsStage = 0, nextReviewAt = 0L
            ),
            com.example.data.local.SavedMistakeRecordEntity(
                id = "mk_g2_14", ownerUsername = "Me", gameId = "g2", ply = 14,
                moveSan = "Kd1", bestMoveSan = "Ke2", bestMoveUci = "e1e2",
                quality = "MISTAKE", cpLoss = 180,
                categoryKey = MistakeCategory.HANGING_PIECE.key,
                categoryLabel = MistakeCategory.HANGING_PIECE.turkishLabel,
                detailReason = "Taş boşta", phase = "Oyun Sonu",
                openingName = "Sicilian Defense",
                fenBefore = "4k3/8/8/8/8/8/4P3/4K3 w - - 0 42",
                fenAfter = "4k3/8/8/8/8/8/4P3/3K4 b - - 1 42",
                opponentName = "Opp2", moverColor = "WHITE",
                savedAt = now - 500_000L,
                cognitiveTag = com.example.core.chess.CognitiveMistakeTag.RUSHED.key,
                srsStage = 4, nextReviewAt = now + 86_400_000L
            ),
            com.example.data.local.SavedMistakeRecordEntity(
                id = "mk_g3_18", ownerUsername = "Me", gameId = "g3", ply = 18,
                moveSan = "Ng5", bestMoveSan = "Bb5", bestMoveUci = "f1b5",
                quality = "BLUNDER", cpLoss = 310,
                categoryKey = MistakeCategory.HANGING_PIECE.key,
                categoryLabel = MistakeCategory.HANGING_PIECE.turkishLabel,
                detailReason = "At boşta", phase = "Açılış",
                openingName = "Italian Game",
                fenBefore = "r1bqkbnr/pppppppp/2n5/8/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3",
                fenAfter = "r1bqkbnr/pppppppp/2n5/6N1/4P3/8/PPPP1PPP/RNBQKB1R b KQkq - 3 3",
                opponentName = "Opp3", moverColor = "WHITE",
                savedAt = now - 400_000L,
                cognitiveTag = com.example.core.chess.CognitiveMistakeTag.MISSED_THREAT.key,
                srsStage = 1, nextReviewAt = now - 10_000L
            )
        )

        val report = com.example.core.chess.PlayerInsightsEngine.buildReport(games, mistakes, nowMs = now)
        // #1 Spaced Repetition: 2 due (g1_10 new + g3_18 overdue), 1 mastered (g2_14)
        assertEquals(2, report.spacedRepetition.dueMistakes.size)
        assertEquals(1, report.spacedRepetition.masteredCount)
        // #2 Advantage Capitalization & Resourcefulness
        assertEquals(1, report.advantageMetrics.winningOpportunities)
        assertEquals(100, report.advantageMetrics.capitalizationPct)
        assertEquals(2, report.advantageMetrics.losingPositions)
        assertEquals(1, report.advantageMetrics.losingSaved)
        // #3 Openings
        assertTrue(report.openings.any { it.eco == "B20" && it.gamesPlayed == 2 })
        // #4 Piece & Phase
        assertTrue(report.pieceMistakes.isNotEmpty())
        assertTrue(report.phaseMistakes.any { it.phaseLabel == "Oyun Sonu" })
        // #5 Rule of Three mission triggered for HANGING_PIECE (3 occurrences)
        assertTrue(report.weeklyMissions.any { it.category == MistakeCategory.HANGING_PIECE && it.occurrences == 3 })
        // #6 Tilt detector detects game after 2 consecutive losses (g3 after g1 & g2)
        assertEquals(2, report.tiltInsight.longestLossStreak)
        assertEquals(1, report.tiltInsight.afterLossStreakGames)
        // #7 Endgame sub-types detect Rook and Pawn endgames from FEN
        assertTrue(report.endgameSubTypes.any { it.subTypeLabel.contains("Kale") })
        assertTrue(report.endgameSubTypes.any { it.subTypeLabel.contains("Piyon") })
        // #8 Rating bands populated
        assertEquals(3, report.ratingBands.size)
        // #9 Trend populated
        assertTrue(report.trendInsight.recentPeriodGames > 0)
        // #10 Cognitive tags aggregated
        assertEquals(3, report.taggedMistakeCount)
        assertEquals(com.example.core.chess.CognitiveMistakeTag.RUSHED, report.cognitiveTags.first().tag)
    }

    @Test
    fun onnxFp16ConversionAndLc0PolicyTableAreExact() {
        // IEEE-754 binary16 roundtrip accuracy
        val samples = floatArrayOf(0f, 1f, -1f, 0.5f, 1500f, -24.5f, 0.0625f)
        for (v in samples) {
            val h = com.example.core.engine.OnnxChessEngine.floatToHalf(v)
            val back = com.example.core.engine.OnnxChessEngine.halfToFloat(h)
            assertEquals(v, back, kotlin.math.abs(v) * 0.01f + 0.002f)
        }

        // Exact 1858-entry Lc0 policy map
        val table = com.example.core.engine.OnnxChessEngine.LC0_POLICY_INDEX
        assertEquals(1858, table.size)
        assertNotNull(table["e2e4"])
        assertNotNull(table["g1f3"])
        assertNotNull(table["e7e8n"])
        assertNotNull(table["a7b8r"])
    }

    @Test
    fun onnxBoardEncodersProduceValidDimensionsForLc0AndMaia3() {
        val state = ChessRulesEngine.parseFen(STARTING_FEN)
        val lc0Planes = com.example.core.engine.OnnxChessEngine.encodeLc0112Planes(state, nchw = true)
        assertEquals(112 * 64, lc0Planes.size)
        // Plane 111 must be all 1.0f
        assertEquals(1.0f, lc0Planes[111 * 64], 0.0001f)
        assertEquals(1.0f, lc0Planes[111 * 64 + 63], 0.0001f)

        val maia3Tokens = com.example.core.engine.OnnxChessEngine.encodeMaia3Tokens(state, channels = 96)
        assertEquals(64 * 96, maia3Tokens.size)
        // White pieces on starting squares should activate non-zero token features
        assertTrue(maia3Tokens.count { it > 0.5f } >= 32)
    }

    @Test
    fun mobileEngineCatalogProvidesMaia3AndLc0ModelsAndSettingsClampSafely() {
        val catalog = com.example.core.engine.MobileEngineCatalog.DOWNLOADABLE_MODELS
        assertTrue(catalog.any { it.engineFamily == com.example.core.engine.LocalEngineType.MAIA3_ONNX })
        assertTrue(catalog.any { it.engineFamily == com.example.core.engine.LocalEngineType.LC0_ONNX })
        assertTrue(catalog.all { it.downloadUrl.startsWith("https://") && it.fileName.endsWith(".onnx") })

        val extreme = com.example.core.engine.EngineSettings(
            depth = 99,
            multiPv = 10,
            threads = 16,
            hashMb = 999,
            maiaElo = 5000
        )
        assertEquals(20, extreme.safeDepth)
        assertEquals(3, extreme.safeMultiPv)
        assertEquals(4, extreme.safeThreads)
        assertEquals(128, extreme.safeHashMb)
        assertEquals(2600, extreme.safeMaiaElo)
    }

    @Test
    fun lichessOfficialWinPercentThresholdsAndAccuracyAreConsistent() {
        // Winning -> Losing large Win% drop is a BLUNDER
        val (qBlunder, _) = Evaluation.classifyMove(
            mover = PieceColor.WHITE,
            before = Evaluation(cp = 150),
            after = Evaluation(cp = -250)
        )
        assertEquals(MoveQuality.BLUNDER, qBlunder)

        // Already completely winning (+9.0 -> +6.5) has minimal Win% drop -> NOT a blunder
        val (qWinningNoise, _) = Evaluation.classifyMove(
            mover = PieceColor.WHITE,
            before = Evaluation(cp = 900),
            after = Evaluation(cp = 650)
        )
        assertTrue(qWinningNoise != MoveQuality.BLUNDER)

        // Perfect game accuracy should be 100
        val perfectPairs = listOf(50.0 to 50.0, 52.0 to 53.0, 60.0 to 62.0)
        assertEquals(100, Evaluation.computeGameAccuracy(perfectPairs))
    }

    @Test
    fun spacedRepetitionPrioritizesOverdueAndCriticalMistakesFirst() {
        val now = 1_700_000_000_000L
        val recs = listOf(
            com.example.data.local.SavedMistakeRecordEntity(
                id = "inacc_new", ownerUsername = "u", gameId = "g1", ply = 6,
                moveSan = "a3", bestMoveSan = "Nf3", bestMoveUci = "g1f3",
                quality = "INACCURACY", cpLoss = 70, categoryKey = "opening_development",
                categoryLabel = "Açılış", detailReason = "", phase = "Açılış",
                openingName = "Test", fenBefore = STARTING_FEN, fenAfter = STARTING_FEN,
                opponentName = "opp", moverColor = "WHITE", srsStage = 0, nextReviewAt = 0L
            ),
            com.example.data.local.SavedMistakeRecordEntity(
                id = "blunder_new", ownerUsername = "u", gameId = "g1", ply = 12,
                moveSan = "Qh5", bestMoveSan = "Nf3", bestMoveUci = "g1f3",
                quality = "BLUNDER", cpLoss = 420, categoryKey = "hanging_piece",
                categoryLabel = "Taş Uyuma", detailReason = "", phase = "Oyun Ortası",
                openingName = "Test", fenBefore = STARTING_FEN, fenAfter = STARTING_FEN,
                opponentName = "opp", moverColor = "WHITE", srsStage = 0, nextReviewAt = 0L
            ),
            com.example.data.local.SavedMistakeRecordEntity(
                id = "overdue_stage1", ownerUsername = "u", gameId = "g2", ply = 10,
                moveSan = "Bc4", bestMoveSan = "Bb5", bestMoveUci = "f1b5",
                quality = "MISTAKE", cpLoss = 160, categoryKey = "passive_positional",
                categoryLabel = "Konumsal", detailReason = "", phase = "Açılış",
                openingName = "Test", fenBefore = STARTING_FEN, fenAfter = STARTING_FEN,
                opponentName = "opp", moverColor = "WHITE", srsStage = 1, nextReviewAt = now - 1000L
            )
        )
        val report = com.example.core.chess.PlayerInsightsEngine.buildReport(emptyList(), recs, nowMs = now)
        assertEquals(3, report.spacedRepetition.dueMistakes.size)
        assertEquals(2, report.spacedRepetition.criticalDueCount)
        // Overdue stage > 0 comes first, then BLUNDER before INACCURACY
        assertEquals("overdue_stage1", report.spacedRepetition.dueMistakes[0].id)
        assertEquals("blunder_new", report.spacedRepetition.dueMistakes[1].id)
        assertEquals("inacc_new", report.spacedRepetition.dueMistakes[2].id)
    }
}
