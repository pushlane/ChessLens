package com.example

import com.example.core.audio.ChessSoundEngine
import com.example.core.audio.ChessSoundEvent
import com.example.core.audio.SoundPack
import com.example.core.chess.BoardInputMode
import com.example.core.chess.BoardInteractionSettings
import com.example.core.chess.ChessMove
import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.CloudEvalResult
import com.example.core.chess.EngineLine
import com.example.core.chess.Evaluation
import com.example.core.chess.GamePhase
import com.example.core.chess.GameSummaryItem
import com.example.core.chess.LichessStatsAnalytics
import com.example.core.chess.LocalOpeningBook
import com.example.core.chess.MoveNode
import com.example.core.chess.MoveQuality
import com.example.core.chess.PersonalOpeningExplorer
import com.example.core.chess.PgnParser
import com.example.core.chess.PieceAnimationSpeed
import com.example.core.chess.PieceColor
import com.example.core.chess.STARTING_FEN
import com.example.core.engine.FastGameAnalyzer
import com.example.ui.components.VariationTreeBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LichessFeaturesAndFastAnalysisTest {

    @Test
    fun chessRulesEngine_fastDrawAndPhaseAndSacrificeHelpersAreAccurate() {
        // Insufficient material shortcuts
        val kVsK = ChessRulesEngine.parseFen("8/8/4k3/8/8/4K3/8/8 w - - 0 40")
        assertTrue("K vs K must be insufficient material", ChessRulesEngine.isInsufficientMaterial(kVsK))

        val kNVsK = ChessRulesEngine.parseFen("8/8/4k3/8/3N4/4K3/8/8 w - - 0 40")
        assertTrue("K+N vs K must be insufficient material", ChessRulesEngine.isInsufficientMaterial(kNVsK))

        val kBVsKBSameColor = ChessRulesEngine.parseFen("8/8/4k3/3b4/4B3/4K3/8/8 w - - 0 40")
        assertTrue("K+B vs K+B on same color squares must be insufficient material", ChessRulesEngine.isInsufficientMaterial(kBVsKBSameColor))

        val kPVsK = ChessRulesEngine.parseFen("8/8/4k3/4P3/8/4K3/8/8 w - - 0 40")
        assertFalse("K+P vs K is not insufficient material", ChessRulesEngine.isInsufficientMaterial(kPVsK))

        // 50-move draw shortcut
        val fiftyMoveState = ChessRulesEngine.parseFen("8/8/4k3/4r3/8/4K3/4R3/8 w - - 100 80")
        assertTrue("halfmoveClock >= 100 must trigger 50-move draw", ChessRulesEngine.isFiftyMoveDraw(fiftyMoveState))

        // Zero-alloc phase detection from FEN
        assertEquals(GamePhase.OPENING, ChessRulesEngine.detectPhaseFromFen(STARTING_FEN, ply = 6))
        assertEquals(GamePhase.ENDGAME, ChessRulesEngine.detectPhaseFromFen("8/8/4k3/4P3/8/4K3/8/8 w - - 0 40", ply = 50))
        assertEquals(GamePhase.MIDDLEGAME, ChessRulesEngine.detectPhaseFromFen("r1bq1rk1/ppp2ppp/2np1n2/2b1p3/2B1P3/2NP1N2/PPP2PPP/R1BQ1RK1 w - - 0 26", ply = 26))
    }

    @Test
    fun chessSoundEngine_resolvesAuthenticLichessResourcesForEveryPack() {
        assertEquals(R.raw.lichess_std_move, ChessSoundEngine.resolveRawResource(ChessSoundEvent.MOVE, SoundPack.STANDARD))
        assertEquals(R.raw.lichess_std_capture, ChessSoundEngine.resolveRawResource(ChessSoundEvent.CAPTURE, SoundPack.STANDARD))
        assertEquals(R.raw.lichess_std_confirmation, ChessSoundEngine.resolveRawResource(ChessSoundEvent.CORRECT, SoundPack.STANDARD))
        assertEquals(R.raw.lichess_std_error, ChessSoundEngine.resolveRawResource(ChessSoundEvent.WRONG, SoundPack.STANDARD))

        assertEquals(R.raw.lichess_lisp_move, ChessSoundEngine.resolveRawResource(ChessSoundEvent.MOVE, SoundPack.WOOD))
        assertEquals(R.raw.lichess_lisp_capture, ChessSoundEngine.resolveRawResource(ChessSoundEvent.CAPTURE, SoundPack.WOOD))
        assertEquals(R.raw.lichess_lisp_check, ChessSoundEngine.resolveRawResource(ChessSoundEvent.CHECK, SoundPack.WOOD))
        assertNotEquals(
            ChessSoundEngine.resolveRawResource(ChessSoundEvent.MOVE, SoundPack.STANDARD),
            ChessSoundEngine.resolveRawResource(ChessSoundEvent.MOVE, SoundPack.WOOD)
        )
        assertEquals(0, ChessSoundEngine.resolveRawResource(ChessSoundEvent.MOVE, SoundPack.SILENT))
    }

    @Test
    fun fastGameAnalyzer_skipsThreefoldRepetitionAtZeroEngineCost() = runBlocking {
        // 1. Nf3 Nf6 2. Ng1 Ng8 3. Nf3 Nf6 4. Ng1 Ng8 -> starting position reached 3rd time on ply 8
        val parsed = PgnParser.parseGame("1. Nf3 Nf6 2. Ng1 Ng8 3. Nf3 Nf6 4. Ng1 Ng8 1/2-1/2")
        val nodes = parsed.nodes.toMutableList()
        val cache = HashMap<String, CloudEvalResult>()
        val stats = FastGameAnalyzer.analyzeMainLine(
            nodes = nodes,
            isBatchMode = true,
            sharedFastCache = cache,
            callbacks = FastGameAnalyzer.AnalysisCallbacks(
                isBookMove = { _, _ -> false },
                lookupCachedCloud = { null },
                evaluateFast = { fen, _, _, _, _ ->
                    CloudEvalResult(
                        fen = fen, depth = 12, knodes = 24,
                        lines = listOf(EngineLine(1, listOf("e2e4"), listOf("e4"), Evaluation(cp = 15, depth = 12, sourceLabel = "SF18")))
                    )
                },
                evaluateConfirm = { fen, _, _, _ ->
                    CloudEvalResult(
                        fen = fen, depth = 14, knodes = 90,
                        lines = listOf(EngineLine(1, listOf("e2e4"), listOf("e4"), Evaluation(cp = 15, depth = 14, sourceLabel = "SF18")))
                    )
                },
                isGenuineSacrifice = { _, _, _, _ -> false }
            )
        )
        assertTrue("Expected 3-fold repetition ply to be skipped as terminal", stats.skippedTerminalPlies >= 1)
    }

    @Test
    fun personalOpeningExplorer_aggregatesUserGamesByNormalizedFen4() {
        PersonalOpeningExplorer.clearCache()
        val g1 = GameSummaryItem(
            id = "g1", whiteName = "me", whiteRating = 1600, blackName = "opp1", blackRating = 1580,
            result = "1-0", speed = "rapid", openingName = "Italian Game", eco = "C50",
            dateMillis = 1_700_000_000_000L, pgn = "1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 1-0", source = "lichess", userColor = PieceColor.WHITE
        )
        val g2 = GameSummaryItem(
            id = "g2", whiteName = "me", whiteRating = 1615, blackName = "opp2", blackRating = 1605,
            result = "0-1", speed = "rapid", openingName = "Sicilian Defense", eco = "B20",
            dateMillis = 1_700_001_000_000L, pgn = "1. e4 c5 2. Nf3 d6 0-1", source = "lichess", userColor = PieceColor.WHITE
        )
        val g3 = GameSummaryItem(
            id = "g3", whiteName = "me", whiteRating = 1610, blackName = "opp3", blackRating = 1620,
            result = "1/2-1/2", speed = "blitz", openingName = "Queen's Gambit", eco = "D06",
            dateMillis = 1_700_002_000_000L, pgn = "1. d4 d5 2. c4 e6 1/2-1/2", source = "lichess", userColor = PieceColor.WHITE
        )

        val res = PersonalOpeningExplorer.lookup(STARTING_FEN, listOf(g1, g2, g3))
        assertEquals(3L, res.totalWhite + res.totalDraws + res.totalBlack)
        assertEquals(1L, res.totalWhite)
        assertEquals(1L, res.totalDraws)
        assertEquals(1L, res.totalBlack)
        val e4Stat = res.moves.firstOrNull { it.uci == "e2e4" }
        assertNotNull("Expected e2e4 in personal opening explorer", e4Stat)
        assertEquals(2L, e4Stat!!.total)
        assertEquals(1L, e4Stat.whiteWins)
        assertEquals(1L, e4Stat.blackWins)
    }

    @Test
    fun variationTreeBuilder_groupsSideVariationsUnderAnchorParent() {
        val nodes = listOf(
            MoveNode(id = 0, parentId = null, ply = 0, san = "", uci = "", fen = STARTING_FEN, mover = PieceColor.BLACK),
            MoveNode(id = 1, parentId = 0, ply = 1, san = "e4", uci = "e2e4", fen = STARTING_FEN, mover = PieceColor.WHITE),
            MoveNode(id = 2, parentId = 1, ply = 2, san = "e5", uci = "e7e5", fen = STARTING_FEN, mover = PieceColor.BLACK),
            MoveNode(id = 3, parentId = 1, ply = 2, san = "c5", uci = "c7c5", fen = STARTING_FEN, mover = PieceColor.BLACK, isVariation = true),
            MoveNode(id = 4, parentId = 3, ply = 3, san = "Nf3", uci = "g1f3", fen = STARTING_FEN, mover = PieceColor.WHITE, isVariation = true)
        )
        val branches = VariationTreeBuilder.extractBranchesByAnchor(nodes)
        val atNode1 = branches[1]
        assertNotNull(atNode1)
        assertEquals(1, atNode1!!.size)
        assertEquals(listOf("c5", "Nf3"), atNode1.first().nodes.map { it.san })
    }

    @Test
    fun lichessStatsAnalytics_computesInsightsEloOpeningsAndScouting() {
        val baseTime = 1_700_000_000_000L
        val games = listOf(
            GameSummaryItem("1", "hero", 1500, "a", 1490, "1-0", "rapid", "Italian Game: Classical", "C50", baseTime, "1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 1-0", "lichess", whiteAccuracy = 88, userColor = PieceColor.WHITE),
            GameSummaryItem("2", "hero", 1514, "b", 1510, "1-0", "rapid", "Italian Game: Two Knights", "C55", baseTime + 3600_000L, "1. e4 e5 2. Nf3 Nc6 3. Bc4 Nf6 1-0", "lichess", whiteAccuracy = 84, userColor = PieceColor.WHITE),
            GameSummaryItem("3", "c", 1530, "hero", 1528, "1-0", "blitz", "Sicilian Defense: Najdorf", "B90", baseTime + 7200_000L, "1. e4 c5 2. Nf3 d6 3. d4 cxd4 1-0", "lichess", blackAccuracy = 64, userColor = PieceColor.BLACK),
            GameSummaryItem("4", "d", 1520, "hero", 1515, "1-0", "blitz", "Sicilian Defense: Dragon", "B70", baseTime + 10800_000L, "1. e4 c5 2. Nf3 d6 3. d4 cxd4 1-0", "lichess", blackAccuracy = 66, userColor = PieceColor.BLACK)
        )

        val report = LichessStatsAnalytics.compute(games, emptyList())
        assertEquals(4, report.totalGames)
        assertEquals(2, report.byColor.size)
        assertEquals(2, report.bySpeed.size)
        assertEquals(2, report.eloSeriesBySpeed["rapid"]?.size)
        assertEquals(1514, report.eloSeriesBySpeed["rapid"]?.last()?.rating)
        assertEquals("Italian Game", report.bestOpenings.first().name)
        assertEquals(100, report.bestOpenings.first().scorePct)
        assertEquals("Sicilian Defense", report.worstOpenings.first().name)
        assertEquals(0, report.worstOpenings.first().scorePct)
    }

    @Test
    fun fastGameAnalyzer_linearSinglePassSkipsBookTerminalAndConfirmsMistakes() = runBlocking {
        // Fool's Mate: 1. f3 e5 2. g4 Qh4#
        val parsed = PgnParser.parseGame("1. f3 e5 2. g4 Qh4# 0-1")
        val nodes = parsed.nodes.toMutableList()
        val cache = HashMap<String, CloudEvalResult>()
        var fastCalls = 0
        var confirmCalls = 0

        val stats = FastGameAnalyzer.analyzeMainLine(
            nodes = nodes,
            isBatchMode = true,
            sharedFastCache = cache,
            callbacks = FastGameAnalyzer.AnalysisCallbacks(
                isBookMove = { pFen, uci -> LocalOpeningBook.isBookMove(pFen, uci) },
                lookupCachedCloud = { null },
                evaluateFast = { fen, _, _, _, _ ->
                    fastCalls++
                    // Simulate big drop after 2. g4 (triggering adaptive deep confirmation!)
                    val cp = if (fen.contains("6P1") || fen.contains("g4")) -500 else 0
                    CloudEvalResult(
                        fen = fen, depth = 12, knodes = 24,
                        lines = listOf(EngineLine(1, listOf("d2d4"), listOf("d4"), Evaluation(cp = cp, depth = 12, sourceLabel = "SF18")))
                    )
                },
                evaluateConfirm = { fen, _, _, _ ->
                    confirmCalls++
                    val cp = if (fen.contains("6P1") || fen.contains("g4")) -520 else 0
                    CloudEvalResult(
                        fen = fen, depth = 14, knodes = 90,
                        lines = listOf(EngineLine(1, listOf("d2d4"), listOf("d4"), Evaluation(cp = cp, depth = 14, sourceLabel = "SF18")))
                    )
                },
                isGenuineSacrifice = { _, _, _, _ -> false }
            )
        )

        assertEquals(4, stats.totalPlies)
        assertEquals("Checkmate final ply must be detected at 0ms without engine call", 1, stats.skippedTerminalPlies)
        assertTrue("Linear single-pass should evaluate far fewer than 2N positions (got $fastCalls)", fastCalls <= 4)
        assertTrue("Board interaction defaults should be clean", BoardInteractionSettings().soundPack == SoundPack.STANDARD)
        assertEquals(BoardInputMode.BOTH, BoardInteractionSettings().inputMode)
        assertEquals(PieceAnimationSpeed.NORMAL, BoardInteractionSettings().animationSpeed)
    }

    @Test
    fun extendedInsightsEngine_computesClockTrendsRadarFlowAndRollingProgress() {
        val clocks = com.example.core.chess.ExtendedInsightsEngine.parseClocksSeconds(
            """[TimeControl "300+3"] 1. e4 {[%clk 0:04:58]} 1... e5 {[%clk 0:04:55]} 2. Nf3 {[%clk 0:04:40]} 2... Nc6 {[%clk 0:04:50]}"""
        )
        assertEquals(4, clocks.size)
        assertEquals(298f, clocks[0], 0.1f)
        assertEquals(295f, clocks[1], 0.1f)
        assertEquals(280f, clocks[2], 0.1f)

        val base = 1_700_000_000_000L
        val evalJsonGood = """[{"eval":15},{"eval":12},{"eval":20},{"eval":18},{"eval":40},{"eval":35},{"eval":120},{"eval":110},{"eval":220},{"eval":210}]"""
        val evalJsonDrop = """[{"eval":15},{"eval":10},{"eval":25},{"eval":12},{"eval":-60},{"eval":-45},{"eval":-220},{"eval":-240},{"eval":-320},{"eval":-350}]"""
        val games = listOf(
            GameSummaryItem("g1", "me", 1500, "o1", 1250, "1-0", "blitz", "Italian", "C50", base,
                """[TimeControl "300+3"] 1. e4 {[%clk 0:04:55]} e5 {[%clk 0:04:54]} 2. Nf3 {[%clk 0:04:48]} Nc6 {[%clk 0:04:45]} 3. Bc4 {[%clk 0:00:25]} Bc5 {[%clk 0:04:20]} 1-0""",
                "lichess", whiteAccuracy = 88, hasServerEvals = true, analysisJson = evalJsonGood, userColor = PieceColor.WHITE),
            GameSummaryItem("g2", "me", 1510, "o2", 1520, "0-1", "blitz", "Sicilian", "B20", base + 10_000L,
                """[TimeControl "300+3"] 1. e4 {[%clk 0:04:52]} c5 {[%clk 0:04:50]} 2. Nf3 {[%clk 0:04:49]} d6 {[%clk 0:04:42]} 3. d4 {[%clk 0:00:20]} cxd4 {[%clk 0:04:25]} 0-1""",
                "lichess", whiteAccuracy = 62, hasServerEvals = true, analysisJson = evalJsonDrop, userColor = PieceColor.WHITE),
            GameSummaryItem("g3", "me", 1505, "o3", 1750, "1-0", "blitz", "Italian", "C50", base + 20_000L,
                """1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 1-0""",
                "lichess", whiteAccuracy = 82, hasServerEvals = true, analysisJson = evalJsonGood, userColor = PieceColor.WHITE)
        )
        val mistakes = listOf(
            com.example.data.local.SavedMistakeRecordEntity(
                id = "m1", ownerUsername = "me", gameId = "g2", ply = 5, moveSan = "d4", bestMoveSan = "Bc4",
                bestMoveUci = "f1c4", fenBefore = STARTING_FEN, fenAfter = STARTING_FEN, moverColor = "WHITE", quality = "BLUNDER",
                cpLoss = 260, categoryKey = com.example.core.chess.MistakeCategory.HANGING_PIECE.key, categoryLabel = "Taş Uyuma", detailReason = "", phase = "Açılış", opponentName = "o2", openingName = "Sicilian"
            ),
            com.example.data.local.SavedMistakeRecordEntity(
                id = "m2", ownerUsername = "me", gameId = "g2", ply = 7, moveSan = "Nxd4", bestMoveSan = "Qxd4",
                bestMoveUci = "d1d4", fenBefore = STARTING_FEN, fenAfter = STARTING_FEN, moverColor = "WHITE", quality = "MISTAKE",
                cpLoss = 140, categoryKey = com.example.core.chess.MistakeCategory.MISSED_FREE_PIECE.key, categoryLabel = "Fırsat Kaçırma", detailReason = "", phase = "Oyun Ortası", opponentName = "o2", openingName = "Sicilian"
            )
        )

        val report = com.example.core.chess.PlayerInsightsEngine.buildReport(games, mistakes)
        assertEquals("Should have 3 populated rating bands from 5-band matrix", 3, report.ratingBands.size)
        assertTrue(report.ratingBands.any { it.bandLabel == "Alt (-200+)" })
        assertTrue(report.ratingBands.any { it.bandLabel == "Üst (+200+)" })
        assertEquals(8, report.extended.styleRadar.axes.size)
        assertTrue("Every radar axis must include a Turkish tooltip description", report.extended.styleRadar.axes.all { it.descriptionTr.isNotBlank() })
        assertTrue("Radar must include İstikrar axis", report.extended.styleRadar.axes.any { it.labelTr == "İstikrar" })
        assertTrue("Expected out-of-book metrics", report.extended.outOfBook.gamesMeasured >= 2)
        assertTrue("Expected blindness segments", report.extended.blindness.segments.isNotEmpty())
        assertEquals(2, report.extended.categoryTrends.size)

        // Stage 3: 3-Phase 0-100 Dynamic Scorecards (Opening, Middlegame, Endgame)
        assertEquals(5, report.openingSubTypes.size)
        assertTrue(report.openingSubTypes.all { it.score != null && it.score in 0..100 })
        assertEquals(5, report.middlegameSubTypes.size)
        assertTrue(report.middlegameSubTypes.all { it.score != null && it.score in 0..100 })
        assertTrue(
            "Empty dataset must return null scores instead of hardcoded placeholders",
            com.example.core.chess.PlayerInsightsEngine.buildReport(emptyList(), emptyList()).openingSubTypes.all { it.score == null }
        )
        // Stage 3: Interactive Mistake Education Catalog must cover all 30 categories
        for (cat in com.example.core.chess.MistakeCategory.entries) {
            val edu = com.example.ui.components.MistakeEducationCatalog.forCategory(cat, 3, 1, 180, 12)
            assertTrue("Missing whatIsIt for ${cat.key}", edu.whatIsIt.isNotBlank())
            assertTrue("Missing whyInYourGames for ${cat.key}", edu.whyInYourGames.isNotBlank())
            assertTrue("Missing howToImprove for ${cat.key}", edu.howToImprove.isNotBlank())
        }
        // Stage 2: OpeningBookProvider unification, Bounded LRU cache & +10/-10 blunder suppression
        assertTrue(
            "OpeningBookProvider should recognize standard 1.e4 book move",
            com.example.core.chess.OpeningBookProvider.default.isBookMove(STARTING_FEN, "e2e4")
        )
        val bounded = com.example.core.engine.AnalysisAccuracyHelper.createBoundedLruEvalCache(maxEntries = 3)
        repeat(5) { idx ->
            bounded["k$idx"] = com.example.core.chess.CloudEvalResult(fen = "f$idx", depth = 10, knodes = 1, lines = emptyList())
        }
        assertEquals("Bounded LRU cache must never exceed maxEntries", 3, bounded.size)
        val (decidedQuality, decidedCpLoss) = com.example.core.chess.Evaluation.classifyMove(
            before = com.example.core.chess.Evaluation(cp = 1250),
            after = com.example.core.chess.Evaluation(cp = 920),
            mover = PieceColor.WHITE,
            matchesBestUci = false
        )
        assertEquals(
            "Mop-up moves in already decided +12.5 -> +9.2 positions must not emit false blunders",
            com.example.core.chess.MoveQuality.GOOD,
            decidedQuality
        )
        assertEquals(0, decidedCpLoss)
    }

    @Test
    fun cpuSimdDetector_parsesArmFlagsAndTunesThreads() {
        val high = com.example.core.engine.CpuSimdDetector.parseFromFeatures(
            primaryAbi = "arm64-v8a",
            isArm64 = true,
            featuresText = "fp asimd evtstrm asimddp i8mm fphp",
            coreCount = 8
        )
        assertTrue(high.hasI8mm)
        assertTrue(high.hasDotProd)
        assertTrue(high.hasFp16)
        assertTrue(high.hasNeon)
        assertEquals("ARMv8.6 i8mm", high.recommendedProfileTag)
        assertEquals(4, high.recommendedThreads)
        assertEquals(64, high.recommendedHashMb)

        val mid = com.example.core.engine.CpuSimdDetector.parseFromFeatures(
            primaryAbi = "arm64-v8a",
            isArm64 = true,
            featuresText = "fp asimd asimddp",
            coreCount = 4
        )
        assertEquals("ARMv8.2 dotprod", mid.recommendedProfileTag)
        assertEquals(2, mid.recommendedThreads)
    }

    @Test
    fun thermalGovernor_throttlesAppropriatelyByThermalAndBattery() {
        val cool = com.example.core.engine.ThermalEngineGovernor.computeSnapshot(0, 85, false)
        assertFalse(cool.isThrottled)
        assertEquals(2, cool.recommendedMaxParallelGames)
        assertEquals(1.0f, cool.budgetScale, 0.001f)

        val save = com.example.core.engine.ThermalEngineGovernor.computeSnapshot(0, 12, true)
        assertTrue(save.isThrottled)
        assertEquals(1, save.recommendedMaxParallelGames)

        val hot = com.example.core.engine.ThermalEngineGovernor.computeSnapshot(4, 50, false)
        assertTrue(hot.isThrottled)
        assertEquals(1, hot.effectiveThreads(4))
        assertTrue(hot.budgetScale <= 0.5f)
    }

    @Test
    fun adaptiveBudgetAllocator_prioritizesCriticalMomentsAndMopUps() {
        val startState = ChessRulesEngine.parseFen(STARTING_FEN)
        val quietNode = MoveNode(
            id = 1, parentId = 0, ply = 18, san = "Re1", uci = "f1e1",
            fen = STARTING_FEN, mover = PieceColor.WHITE
        )
        val checkCaptureNode = MoveNode(
            id = 2, parentId = 1, ply = 19, san = "Bxf7+", uci = "c4f7",
            fen = STARTING_FEN, mover = PieceColor.WHITE
        )
        val quietPlan = com.example.core.engine.AdaptiveBudgetAllocator.planForPly(
            node = quietNode,
            parentState = startState,
            childState = startState,
            prevEval = Evaluation(cp = 15, depth = 10),
            isBatchMode = true,
            hybridModeEnabled = true,
            budgetScale = 1.0f
        )
        val critPlan = com.example.core.engine.AdaptiveBudgetAllocator.planForPly(
            node = checkCaptureNode,
            parentState = startState,
            childState = startState,
            prevEval = Evaluation(cp = 110, depth = 10),
            isBatchMode = true,
            hybridModeEnabled = true,
            budgetScale = 1.0f
        )
        val decidedPlan = com.example.core.engine.AdaptiveBudgetAllocator.planForPly(
            node = checkCaptureNode,
            parentState = startState,
            childState = startState,
            prevEval = Evaluation(cp = 1200, depth = 10),
            isBatchMode = true,
            hybridModeEnabled = true,
            budgetScale = 1.0f
        )
        assertTrue(critPlan.nodesBudget > quietPlan.nodesBudget * 3)
        assertTrue(decidedPlan.nodesBudget < quietPlan.nodesBudget)
        assertEquals(
            com.example.core.engine.AdaptiveBudgetAllocator.PositionCriticality.VERY_CRITICAL,
            critPlan.criticality
        )
    }

    @Test
    fun polyglotAndSyzygyDecoders_parseOfficialFormatsCorrectly() {
        // e2e4 -> fromFile=4, fromRank=1, toFile=4, toRank=3, promo=0
        val rawE2E4 = (1 shl 9) or (4 shl 6) or (3 shl 3) or 4
        assertEquals("e2e4", com.example.core.engine.PolyglotOpeningBook.decodePolyglotMove(rawE2E4))

        // e7e8q -> fromFile=4, fromRank=6, toFile=4, toRank=7, promo=4
        val rawPromo = (4 shl 12) or (6 shl 9) or (4 shl 6) or (7 shl 3) or 4
        assertEquals("e7e8q", com.example.core.engine.PolyglotOpeningBook.decodePolyglotMove(rawPromo))

        val endFen = "8/8/8/8/8/4K3/4R3/4k3 w - - 0 1"
        assertEquals(3, com.example.core.engine.SyzygyTablebaseManager.countPiecesInFen(endFen))
        val tbJson = """{"category":"win","dtz":3,"dtm":5,"moves":[{"uci":"e2e1","san":"Re1#"}]}"""
        val decoded = com.example.core.engine.SyzygyTablebaseManager.decodeTablebaseJson(endFen, tbJson)
        assertNotNull(decoded)
        assertEquals(99, decoded!!.depth)
        assertEquals("e2e1", decoded.lines.first().uciMoves.first())
        assertEquals(3, decoded.lines.first().evaluation.mate)
    }

    @Test
    fun multiGameAnalysisPool_coalescesDuplicateInFlightEvaluations() = runBlocking {
        val executions = java.util.concurrent.atomic.AtomicInteger(0)
        val fakeResult = CloudEvalResult(
            fen = STARTING_FEN,
            depth = 12,
            knodes = 40,
            lines = listOf(EngineLine(1, listOf("e2e4"), listOf("e4"), Evaluation(cp = 30, depth = 12)))
        )
        val results = kotlinx.coroutines.coroutineScope {
            val d1 = async(Dispatchers.Default) {
                com.example.core.engine.MultiGameAnalysisPool.evaluateCoalesced(STARTING_FEN, "unit_test") {
                    executions.incrementAndGet()
                    delay(40L)
                    fakeResult
                }
            }
            val d2 = async(Dispatchers.Default) {
                com.example.core.engine.MultiGameAnalysisPool.evaluateCoalesced(STARTING_FEN, "unit_test") {
                    executions.incrementAndGet()
                    delay(40L)
                    fakeResult
                }
            }
            listOf(d1.await(), d2.await())
        }
        assertEquals(2, results.size)
        assertEquals("Expected duplicate concurrent FEN searches to coalesce into 1 execution", 1, executions.get())
    }

    @Test
    fun repertoireDiscoveryEngine_ranksBayesianWeaponsDetectsTrapsAndExportsTree() {
        // 1. Bayesian win-rate ranking: 1-game 100% fluke must NOT beat 500-game 62% killer weapon
        val exp = com.example.core.chess.OpeningExplorerResult(
            openingName = "İtalyan Oyunu",
            eco = "C50",
            totalWhite = 600,
            totalDraws = 100,
            totalBlack = 300,
            moves = listOf(
                com.example.core.chess.OpeningMoveStat("a2a3", "a3", whiteWins = 1, draws = 0, blackWins = 0),
                com.example.core.chess.OpeningMoveStat("f3g5", "Ng5", whiteWins = 310, draws = 40, blackWins = 150),
                com.example.core.chess.OpeningMoveStat("d2d3", "d3", whiteWins = 200, draws = 50, blackWins = 250)
            )
        )
        val ranked = com.example.core.chess.RepertoireDiscoveryEngine.rankMovesForSide(
            explorer = exp,
            sideToOptimize = PieceColor.WHITE,
            sortMode = com.example.core.chess.ExplorerSortMode.BAYESIAN_WIN,
            minGames = 1L
        )
        assertEquals("Ng5", ranked.first().move.san)
        assertTrue(ranked.first().isHighWinWeapon)

        // 2. Human trap discovery: popular losing reply flagged
        val afterNg5 = com.example.core.chess.OpeningExplorerResult(
            openingName = "Fried Liver",
            eco = "C57",
            totalWhite = 320,
            totalDraws = 30,
            totalBlack = 150,
            moves = listOf(
                com.example.core.chess.OpeningMoveStat("d7d5", "d5", whiteWins = 120, draws = 20, blackWins = 110),
                com.example.core.chess.OpeningMoveStat("f8c5", "Bc5", whiteWins = 180, draws = 5, blackWins = 25)
            )
        )
        val trap = com.example.core.chess.RepertoireDiscoveryEngine.detectTrapOpportunity(
            ourMove = ranked.first(),
            afterOurMoveExplorer = afterNg5,
            ourColor = PieceColor.WHITE
        )
        assertNotNull("Expected Bc5 trap blunder to be detected", trap)
        assertEquals("Bc5", trap!!.mostCommonHumanReplySan)
        assertTrue(trap.ourWinPctAfterReply > 80f)

        // Canonical Explorer FEN key normalizes non-capturable en-passant squares
        val afterE4Fen = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1"
        assertEquals(
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq -",
            com.example.data.remote.LichessApiClient.canonicalExplorerFenKey(afterE4Fen)
        )
        // 3-stage cyclic board size transitions cleanly FULL -> MEDIUM -> COMPACT -> FULL
        assertEquals(
            com.example.ui.components.BoardSizeMode.MEDIUM,
            com.example.ui.components.BoardSizeMode.FULL.next()
        )
        assertEquals(
            com.example.ui.components.BoardSizeMode.COMPACT,
            com.example.ui.components.BoardSizeMode.MEDIUM.next()
        )
        assertEquals(
            com.example.ui.components.BoardSizeMode.FULL,
            com.example.ui.components.BoardSizeMode.COMPACT.next()
        )
    }

    @Test
    fun repertoireDiscoveryEngine_preventsOpponentRareHangingPieceBlunderFromRankingFirst() {
        // Simulates 1.e4 c5 2.Nf3 g6 3.d4 cxd4 4.Qxd4 (Black to move, White repertoire)
        // Nf6 is 94% main move; Bg7 is a 2% hanging-rook blunder with 93% White win rate!
        val exp = com.example.core.chess.OpeningExplorerResult(
            openingName = "Sicilian Defense: Hyperaccelerated Dragon",
            eco = "B27",
            totalWhite = 46_000,
            totalDraws = 4_000,
            totalBlack = 50_000,
            moves = listOf(
                com.example.core.chess.OpeningMoveStat("g8f6", "Nf6", whiteWins = 42_000, draws = 3_800, blackWins = 48_200),
                com.example.core.chess.OpeningMoveStat("f8g7", "Bg7", whiteWins = 1_860, draws = 40, blackWins = 100),
                com.example.core.chess.OpeningMoveStat("b8c6", "Nc6", whiteWins = 2_140, draws = 160, blackWins = 1_700)
            )
        )

        // Default: hideRareOpponentBlunders = true -> Bg7 must be hidden, Nf6 must be #1
        val filtered = com.example.core.chess.RepertoireDiscoveryEngine.rankMovesForSide(
            explorer = exp,
            sideToOptimize = PieceColor.WHITE,
            sideToMove = PieceColor.BLACK,
            sortMode = com.example.core.chess.ExplorerSortMode.TRAP_EDGE,
            minGames = 10L,
            hideRareOpponentBlunders = true
        )
        assertFalse("Bg7 rare opponent blunder should be hidden by default", filtered.any { it.move.san == "Bg7" })
        assertEquals("Nf6 should rank #1 as opponent's main realistic reply", "Nf6", filtered.first().move.san)
        assertTrue(filtered.first().isOpponentTurn)

        // When user chooses to show rare blunders: Bg7 is still pushed down and labeled "Rakip Taş Uyuyor" (NEVER "Keskin Tuzak")
        val unfiltered = com.example.core.chess.RepertoireDiscoveryEngine.rankMovesForSide(
            explorer = exp,
            sideToOptimize = PieceColor.WHITE,
            sideToMove = PieceColor.BLACK,
            sortMode = com.example.core.chess.ExplorerSortMode.BAYESIAN_WIN,
            minGames = 10L,
            hideRareOpponentBlunders = false
        )
        assertEquals("Nf6", unfiltered.first().move.san)
        val bg7 = unfiltered.first { it.move.san == "Bg7" }
        assertTrue("Bg7 must be flagged as rare opponent blunder", bg7.isRareOpponentBlunder)
        assertEquals("Rakip Taş Uyuyor", bg7.roleBadge)
        assertNotEquals("Keskin Tuzak", bg7.roleBadge)
    }

    @Test
    fun lichessStatsAnalytics_coversAllGamesWithPgnFallbackAndBayesianOpeningRanking() {
        val baseTime = 1_700_000_000_000L
        val games = mutableListOf<GameSummaryItem>()
        // 40 Italian Game games (68% score) — half with blank openingName to test PGN/book fallback
        for (i in 0 until 40) {
            val win = i < 27
            games += GameSummaryItem(
                id = "it_$i", whiteName = "hero", whiteRating = 1600, blackName = "opp_$i", blackRating = 1600,
                result = if (win) "1-0" else "0-1", speed = "rapid",
                openingName = if (i < 20) "Italian Game: Classical" else "",
                eco = if (i < 20) "C50" else "",
                dateMillis = baseTime + i * 1000L,
                pgn = "1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 ${if (win) "1-0" else "0-1"}",
                source = "lichess", whiteAccuracy = 82, userColor = PieceColor.WHITE
            )
        }
        // 160 Sicilian Defense games (40% score) — all tagged via PGN header only
        for (i in 0 until 160) {
            val win = i < 64
            games += GameSummaryItem(
                id = "sic_$i", whiteName = "opp_$i", whiteRating = 1600, blackName = "hero", blackRating = 1600,
                result = if (win) "0-1" else "1-0", speed = "blitz",
                openingName = "", eco = "",
                dateMillis = baseTime + (40 + i) * 1000L,
                pgn = """[Opening "Sicilian Defense: Open"] [ECO "B30"] 1. e4 c5 2. Nf3 Nc6 ${if (win) "0-1" else "1-0"}""",
                source = "lichess", blackAccuracy = 72, userColor = PieceColor.BLACK
            )
        }
        // 2-game 100% fluke opening — must NOT top bestOpenings in a 202-game sample!
        for (i in 0 until 2) {
            games += GameSummaryItem(
                id = "fluke_$i", whiteName = "hero", whiteRating = 1600, blackName = "opp_f$i", blackRating = 1600,
                result = "1-0", speed = "rapid",
                openingName = "Grob Opening", eco = "A00",
                dateMillis = baseTime + (200 + i) * 1000L,
                pgn = "1. g4 d5 2. Bg2 Bxg4 3. c4 c6 1-0",
                source = "lichess", whiteAccuracy = 90, userColor = PieceColor.WHITE
            )
        }

        val report = LichessStatsAnalytics.compute(games, emptyList())
        assertEquals(202, report.totalGames)
        assertEquals("All 202 games including blank-opening PGNs should be covered", 202, report.openingsCoveredGames)
        assertEquals("Sicilian Defense", report.allOpenings.first().name)
        assertEquals(160, report.allOpenings.first().games)
        assertTrue("2-game Grob fluke must not beat 40-game Italian in bestOpenings", report.bestOpenings.first().name != "Grob Opening")
        assertTrue("White openings list should be populated", report.whiteOpenings.isNotEmpty())
        assertTrue("Black openings list should be populated", report.blackOpenings.isNotEmpty())
    }

    @Test
    fun mistakeCategorizer_supportsAll30CategoriesAndDetectsSpecializedMotifsAccurately() {
        // 1. All 30 categories (10 core + 20 specialized) exist, map to Lichess themes, and have non-blank Turkish copy
        assertEquals(30, com.example.core.chess.MistakeCategory.entries.size)
        for (cat in com.example.core.chess.MistakeCategory.entries) {
            assertTrue("Missing Turkish label for $cat", cat.turkishLabel.isNotBlank())
            assertTrue("Missing check question for $cat", cat.checkQuestion.isNotBlank())
            assertTrue("Missing short advice for $cat", cat.shortAdvice.isNotBlank())
            val (themeKey, themeLabel) = com.example.core.chess.PlayerInsightsEngine.mapCategoryToLichessTheme(cat)
            assertTrue("Missing Lichess theme for $cat", themeKey.isNotBlank() && themeLabel.isNotBlank())
        }

        // 2. Back-Rank Weakness / Mate detection: White king boxed in on g1 (f2/g2/h2 pawns), White plays Rc1->c6 allowing Rd1#
        val brBefore = "4r1k1/5ppp/8/8/8/8/5PPP/2R3K1 w - - 0 25"
        val brAfter = "4r1k1/5ppp/2R5/8/8/8/5PPP/6K1 b - - 1 25"
        val brGame = GameSummaryItem(
            id = "br1", whiteName = "hero", whiteRating = 1600, blackName = "opp", blackRating = 1600,
            result = "0-1", speed = "rapid", openingName = "Test", eco = "C50", dateMillis = 1L,
            pgn = "", source = "lichess", userColor = PieceColor.WHITE
        )
        val brNodes = listOf(
            MoveNode(id = 0, parentId = null, ply = 0, fen = brBefore, san = "", uci = "", mover = PieceColor.BLACK, evaluation = Evaluation(cp = 0, depth = 12), bestMoveUci = "h2h3", bestMoveSan = "h3"),
            MoveNode(id = 1, parentId = 0, ply = 1, fen = brAfter, san = "Rc6", uci = "c1c6", mover = PieceColor.WHITE, quality = MoveQuality.BLUNDER, cpLoss = 900, evaluation = Evaluation(mate = -1, depth = 12), bestMoveUci = "e8e1", bestMoveSan = "Re1#")
        )
        val brSummary = com.example.core.chess.MistakeCategorizer.analyzeGameMistakes(brGame, brNodes)
        assertEquals(com.example.core.chess.MistakeCategory.BACK_RANK_WEAKNESS, brSummary.mistakes.first().category)

        // 3. Gave Up Bishop Pair unnecessarily: White has c1+b5 bishops and plays Bxc6 trading bishop pair for knight
        val bpBefore = "r1bqk2r/pppp1ppp/2n2n2/1B2p3/4P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4"
        val bpAfter = "r1bqk2r/pppp1ppp/2B2n2/4p3/4P3/5N2/PPPP1PPP/RNBQK2R b KQkq - 0 4"
        val bpNodes = listOf(
            MoveNode(id = 0, parentId = null, ply = 0, fen = bpBefore, san = "", uci = "", mover = PieceColor.BLACK, evaluation = Evaluation(cp = 30, depth = 12), bestMoveUci = "e1g1", bestMoveSan = "O-O"),
            MoveNode(id = 1, parentId = 0, ply = 1, fen = bpAfter, san = "Bxc6", uci = "b5c6", mover = PieceColor.WHITE, quality = MoveQuality.INACCURACY, cpLoss = 75, evaluation = Evaluation(cp = -45, depth = 12))
        )
        val bpSummary = com.example.core.chess.MistakeCategorizer.analyzeGameMistakes(brGame, bpNodes)
        assertEquals(com.example.core.chess.MistakeCategory.GAVE_UP_BISHOP_PAIR, bpSummary.mistakes.first().category)

        // 4. Stalemate Blunder: White (+10.0) plays Qg6 leaving Black king on h8 with zero legal moves (stalemate!)
        val smBefore = "7k/8/5K2/6Q1/8/8/8/8 w - - 0 50"
        val smAfter = "7k/8/5KQ1/8/8/8/8/8 b - - 1 50"
        val smNodes = listOf(
            MoveNode(id = 0, parentId = null, ply = 0, fen = smBefore, san = "", uci = "", mover = PieceColor.BLACK, evaluation = Evaluation(cp = 900, depth = 12), bestMoveUci = "g5g7", bestMoveSan = "Qg7#"),
            MoveNode(id = 1, parentId = 0, ply = 1, fen = smAfter, san = "Qg6", uci = "g5g6", mover = PieceColor.WHITE, quality = MoveQuality.BLUNDER, cpLoss = 900, evaluation = Evaluation(cp = 0, depth = 12))
        )
        val smSummary = com.example.core.chess.MistakeCategorizer.analyzeGameMistakes(brGame, smNodes)
        assertEquals(com.example.core.chess.MistakeCategory.STALEMATE_PERPETUAL_BLUNDER, smSummary.mistakes.first().category)

        // 5. Real Time-Trouble Reflex Blunder using actual [%clk] tag (<25s remaining after ply 12)
        val clkPgn = """[TimeControl "180+0"] 1. e4 {[%clk 0:02:58]} e5 {[%clk 0:02:57]} 2. Nf3 {[%clk 0:02:50]} Nc6 {[%clk 0:02:50]} 3. Bc4 {[%clk 0:02:40]} Bc5 {[%clk 0:02:40]} 4. c3 {[%clk 0:02:20]} Nf6 {[%clk 0:02:20]} 5. d3 {[%clk 0:01:50]} d6 {[%clk 0:01:50]} 6. O-O {[%clk 0:01:10]} O-O {[%clk 0:01:10]} 7. h3 {[%clk 0:00:14]}"""
        val ttGame = brGame.copy(id = "tt1", speed = "blitz", pgn = clkPgn)
        val ttBefore = "r1bq1rk1/ppp2ppp/2np1n2/2b1p3/2B1P3/2PP1N2/PP3PPP/RNBQ1RK1 w - - 0 7"
        val ttAfter = "r1bq1rk1/ppp2ppp/2np1n2/2b1p3/2B1P3/2PP1N1P/PP3PP1/RNBQ1RK1 b - - 0 7"
        val ttNodes = listOf(
            MoveNode(id = 0, parentId = null, ply = 12, fen = ttBefore, san = "", uci = "", mover = PieceColor.BLACK, evaluation = Evaluation(cp = 20, depth = 12), bestMoveUci = "b2b4", bestMoveSan = "b4"),
            MoveNode(id = 1, parentId = 0, ply = 13, fen = ttAfter, san = "h3", uci = "h2h3", mover = PieceColor.WHITE, quality = MoveQuality.BLUNDER, cpLoss = 220, evaluation = Evaluation(cp = -200, depth = 12))
        )
        val ttSummary = com.example.core.chess.MistakeCategorizer.analyzeGameMistakes(ttGame, ttNodes)
        assertEquals(com.example.core.chess.MistakeCategory.TIME_TROUBLE_REFLEX, ttSummary.mistakes.first().category)
    }

    @Test
    fun repertoireExplorer_normalizesChess960CastlingAndGuardsStaleFenSync() {
        // 1. Lichess Explorer returns Chess960 castling UCIs (e1h1, e1a1, e8h8, e8a8) -> must normalize to standard UCI!
        assertEquals("e1g1", com.example.data.remote.LichessApiClient.normalizeExplorerUci("e1h1", "O-O"))
        assertEquals("e1c1", com.example.data.remote.LichessApiClient.normalizeExplorerUci("e1a1", "O-O-O"))
        assertEquals("e8g8", com.example.data.remote.LichessApiClient.normalizeExplorerUci("e8h8", "O-O"))
        assertEquals("e8c8", com.example.data.remote.LichessApiClient.normalizeExplorerUci("e8a8", "O-O-O"))
        assertEquals("e2e4", com.example.data.remote.LichessApiClient.normalizeExplorerUci("e2e4", "e4"))

        // 2. ChessRulesEngine.uciMoveToSan also normalizes e1h1 when white king is on e1
        val castleFen = "r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4"
        val castleBoard = ChessRulesEngine.parseFen(castleFen)
        assertEquals("O-O", ChessRulesEngine.uciMoveToSan(castleBoard, "e1h1"))
        assertEquals("O-O", ChessRulesEngine.uciMoveToSan(castleBoard, "e1g1"))

        // 3. Stale Explorer FEN guard prevents showing previous ply's arrows/candidates on deeper plies
        val syncedState = com.example.ui.viewmodel.RepertoireStudioUiState(
            currentFen = castleFen,
            explorerResultFen = castleFen
        )
        assertTrue(syncedState.isExplorerSyncedWithBoard)

        val staleState = com.example.ui.viewmodel.RepertoireStudioUiState(
            currentFen = castleFen,
            explorerResultFen = STARTING_FEN
        )
        assertFalse(staleState.isExplorerSyncedWithBoard)
    }

    @Test
    fun chessRulesAndLocalEngine_fastPathsPreserveExactSanAndMateIn1() {
        // Verify inline parseFen, bitmask castling LUT, and single-piece toSan fast-path
        val state = ChessRulesEngine.parseFen("r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4")
        assertEquals(PieceColor.WHITE, state.sideToMove)
        assertEquals("KQkq", state.castling)
        assertEquals(4, state.halfMoveClock)
        assertEquals(4, state.fullMoveNumber)
        val afterCastle = ChessRulesEngine.applyMove(state, ChessMove.fromUci("e1g1")!!)!!
        assertEquals("kq", afterCastle.castling)

        // Single-queen toSan should match "Qe2" cleanly without scanning all pieces
        val qMove = ChessMove.fromUci("d1e2")!!
        assertEquals("Qe2", ChessRulesEngine.toSan(state, qMove))

        // Verify fast-path mate-in-1 legality and checkmate detection cleanly
        val mateFen = "6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1"
        val mateState = ChessRulesEngine.parseFen(mateFen)
        val afterMate = ChessRulesEngine.applyMove(mateState, ChessMove.fromUci("d1d8")!!)!!
        assertTrue(ChessRulesEngine.isInCheck(afterMate, PieceColor.BLACK))
        assertTrue(ChessRulesEngine.generateLegalMoves(afterMate).isEmpty())
    }
}


