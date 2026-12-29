package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.chess.CategorizedMistake
import com.example.core.chess.CloudEvalResult
import com.example.core.chess.EngineLine
import com.example.core.chess.Evaluation
import com.example.core.chess.GameMistakeSummary
import com.example.core.chess.GamePhase
import com.example.core.chess.GameSummaryItem
import com.example.core.chess.MistakeCategory
import com.example.core.chess.MoveQuality
import com.example.core.chess.PgnParser
import com.example.core.chess.PieceColor
import com.example.core.engine.FastGameAnalyzer
import com.example.core.engine.FastGameAnalyzer.BatchAnalysisPreset
import com.example.core.engine.MultiGameAnalysisPool
import com.example.core.engine.ThermalEngineGovernor
import com.example.data.local.AppDatabase
import com.example.data.local.CachedGameEntity
import com.example.data.repository.BatchGameCheckpointItem
import com.example.data.repository.GameRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BatchSpeedOptimizationTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `cross-game position eval cache matches transpositions ignoring move clocks`() = runBlocking {
        val repo = GameRepository(db = db)
        val fenGameA = "rnbqkbnr/pppp1ppp/8/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq - 1 2"
        val fenGameBTransposition = "rnbqkbnr/pppp1ppp/8/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq - 5 6"

        val stored = CloudEvalResult(
            fen = fenGameA,
            depth = 14,
            knodes = 45,
            lines = listOf(
                EngineLine(
                    pvRank = 1,
                    uciMoves = listOf("b8c6", "f1b5"),
                    sanMoves = listOf("Nc6", "Bb5"),
                    evaluation = Evaluation(cp = 28, depth = 14, knodes = 45, sourceLabel = "Stockfish 18 Lite (CPU)"),
                    styleTag = "En İyi"
                )
            ),
            sourceLabel = "Stockfish 18 Lite (CPU)"
        )
        repo.storeDiskCachedEval(stored, flushImmediately = true)
        // Drop RAM L1 to force Room position_eval_cache lookup via Zobrist + FEN4 equality verification
        repo.trimMemoryCaches()

        val hit = repo.getCachedEvalLocalOnly(fenGameBTransposition, multiPv = 1)
        assertNotNull("Expected transposition cache hit across different move clocks", hit)
        assertEquals("b8c6", hit?.lines?.firstOrNull()?.uciMoves?.firstOrNull())
        assertEquals(28, hit?.lines?.firstOrNull()?.evaluation?.cp)
        assertEquals(1, db.positionEvalCacheDao().countEntries())
    }

    @Test
    fun `pass1 uses MultiPV=1 and pass2 runs MultiPV=3 strictly on player moves`() = runBlocking {
        val pgn = """
            1. e4 e5 2. Nf3 Nc6 3. Bb5 a6 4. Ba4 Nf6 5. O-O Be7
            6. Re1 b5 7. Bb3 d6 8. c3 O-O
        """.trimIndent()
        val parsed = PgnParser.parseGame(pgn)
        val nodes = parsed.nodes.toMutableList()

        val pass1MultiPvSeen = mutableListOf<Int>()
        val pass2MoversSeen = mutableListOf<PieceColor>()
        val pass2ParentMultiPvSeen = mutableListOf<Int>()

        val callbacks = FastGameAnalyzer.AnalysisCallbacks(
            isBookMove = { _, _ -> false },
            lookupCachedCloud = { null },
            evaluateFast = { fen, _, multiPv, _, _ ->
                pass1MultiPvSeen.add(multiPv)
                // Alternate large drops for BOTH White and Black moves
                val idx = nodes.indexOfFirst { it.fen == fen }.coerceAtLeast(0)
                val cp = if (idx % 2 == 0) 20 else -300
                CloudEvalResult(
                    fen = fen,
                    depth = 10,
                    knodes = 16,
                    lines = listOf(
                        EngineLine(
                            pvRank = 1,
                            uciMoves = listOf("d2d4"),
                            sanMoves = listOf("d4"),
                            evaluation = Evaluation(cp = cp, depth = 10, knodes = 16)
                        )
                    )
                )
            },
            evaluateConfirm = { fen, multiPv, _, _ ->
                val idx = nodes.indexOfFirst { it.fen == fen }.coerceAtLeast(0)
                if (multiPv > 1) {
                    pass2ParentMultiPvSeen.add(multiPv)
                    // Parent of node[idx+1] tells us which side made the candidate move
                    nodes.getOrNull(idx + 1)?.mover?.let { pass2MoversSeen.add(it) }
                }
                CloudEvalResult(
                    fen = fen,
                    depth = 16,
                    knodes = 90,
                    lines = listOf(
                        EngineLine(1, listOf("d2d4"), listOf("d4"), Evaluation(cp = 30, depth = 16)),
                        EngineLine(2, listOf("d2d3"), listOf("d3"), Evaluation(cp = 10, depth = 16)),
                        EngineLine(3, listOf("b1d2"), listOf("Nd2"), Evaluation(cp = 5, depth = 16))
                    )
                )
            },
            isGenuineSacrifice = { _, _, _, _ -> false }
        )

        val stats = FastGameAnalyzer.analyzeMainLine(
            nodes = nodes,
            isBatchMode = true,
            sharedFastCache = HashMap(),
            callbacks = callbacks,
            preset = BatchAnalysisPreset.FAST,
            userColor = PieceColor.WHITE
        )

        assertTrue("Pass 1 must strictly use MultiPV=1", pass1MultiPvSeen.isNotEmpty() && pass1MultiPvSeen.all { it == 1 })
        assertEquals(1, stats.pass1MultiPvUsed)
        assertTrue("Pass 2 must run MultiPV=3 on parent candidates", pass2ParentMultiPvSeen.isNotEmpty() && pass2ParentMultiPvSeen.all { it == 3 })
        assertTrue(
            "Pass 2 must only inspect White (userColor) moves, got: $pass2MoversSeen",
            pass2MoversSeen.isNotEmpty() && pass2MoversSeen.all { it == PieceColor.WHITE }
        )
    }

    @Test
    fun `garbage time streak throttles budget and skips Pass 2 MultiPV=3`() = runBlocking {
        val pgn = "1. e4 e5 2. Nf3 Nc6 3. Bb5 a6 4. Ba4 Nf6 5. O-O Be7 6. Re1 b5 7. Bb3 d6 8. c3 O-O"
        val parsed = PgnParser.parseGame(pgn)
        val nodes = parsed.nodes.toMutableList()
        val fastBudgets = mutableListOf<Long>()

        val stats = FastGameAnalyzer.analyzeMainLine(
            nodes = nodes,
            isBatchMode = true,
            sharedFastCache = HashMap(),
            callbacks = FastGameAnalyzer.AnalysisCallbacks(
                isBookMove = { _, _ -> false },
                lookupCachedCloud = { null },
                evaluateFast = { fen, budget, _, _, _ ->
                    fastBudgets.add(budget)
                    // Constant +7.50 pawns -> garbage time streak triggers after 4 plies!
                    CloudEvalResult(
                        fen = fen,
                        depth = 10,
                        knodes = 16,
                        lines = listOf(
                            EngineLine(1, listOf("d2d4"), listOf("d4"), Evaluation(cp = 750, depth = 10, knodes = 16))
                        )
                    )
                },
                evaluateConfirm = { fen, _, _, _ ->
                    CloudEvalResult(fen, 16, 90, listOf(EngineLine(1, listOf("d2d4"), listOf("d4"), Evaluation(cp = 750, depth = 16))))
                },
                isGenuineSacrifice = { _, _, _, _ -> false }
            ),
            preset = BatchAnalysisPreset.FAST
        )

        assertTrue("Expected garbage-time plies throttled (got ${stats.skippedGarbageTimePlies})", stats.skippedGarbageTimePlies >= 1)
        assertTrue("Expected mop-up node budget <= ${FastGameAnalyzer.DECIDED_MOPUP_NODES}", fastBudgets.any { it <= FastGameAnalyzer.DECIDED_MOPUP_NODES })
        assertEquals(0, stats.pass2SurgicalPlies)
    }

    @Test
    fun `lichess evals are reused by default and re-scanned when forceEngineRescan is true`() = runBlocking {
        val pgn = "1. e4 e5 2. Nf3 Nc6 3. Bb5 a6"
        val parsed = PgnParser.parseGame(pgn)
        val nodesDefault = parsed.nodes.map { n ->
            if (n.ply >= 0) n.copy(evaluation = Evaluation(cp = 20, depth = 20, sourceLabel = "Lichess")) else n
        }.toMutableList()
        val nodesForce = nodesDefault.toMutableList()

        var evalCallsDefault = 0
        var evalCallsForce = 0

        val statsDefault = FastGameAnalyzer.analyzeMainLine(
            nodes = nodesDefault,
            isBatchMode = true,
            sharedFastCache = HashMap(),
            callbacks = FastGameAnalyzer.AnalysisCallbacks(
                isBookMove = { _, _ -> false },
                lookupCachedCloud = { null },
                evaluateFast = { fen, _, _, _, _ ->
                    evalCallsDefault++
                    CloudEvalResult(fen, 10, 15, listOf(EngineLine(1, listOf("e2e4"), listOf("e4"), Evaluation(cp = 20, depth = 10))))
                },
                evaluateConfirm = { fen, _, _, _ -> CloudEvalResult(fen, 16, 90, emptyList()) },
                isGenuineSacrifice = { _, _, _, _ -> false }
            ),
            forceEngineRescan = false
        )
        assertEquals("Lichess evals should skip engine calls", 0, evalCallsDefault)
        assertEquals(6, statsDefault.skippedLichessEvalPlies)

        FastGameAnalyzer.analyzeMainLine(
            nodes = nodesForce,
            isBatchMode = true,
            sharedFastCache = HashMap(),
            callbacks = FastGameAnalyzer.AnalysisCallbacks(
                isBookMove = { _, _ -> false },
                lookupCachedCloud = { null },
                evaluateFast = { fen, _, _, _, _ ->
                    evalCallsForce++
                    CloudEvalResult(fen, 10, 15, listOf(EngineLine(1, listOf("e2e4"), listOf("e4"), Evaluation(cp = 20, depth = 10))))
                },
                evaluateConfirm = { fen, _, _, _ -> CloudEvalResult(fen, 16, 90, emptyList()) },
                isGenuineSacrifice = { _, _, _, _ -> false }
            ),
            forceEngineRescan = true
        )
        assertTrue("forceEngineRescan must invoke engine even on Lichess-eval games", evalCallsForce > 0)
    }

    @Test
    fun `grouped Room transaction persists multiple games and supports resume`() = runBlocking {
        val repo = GameRepository(db = db)
        val pgn = "[Event \"Blitz\"]\n1. e4 e5 2. Nf3 Nc6 1-0"
        val entities = (1..3).map { i ->
            CachedGameEntity(
                id = "g_$i",
                ownerUsername = "carlsen",
                whiteName = "carlsen",
                whiteRating = 2850,
                blackName = "opp$i",
                blackRating = 2780,
                result = "1-0",
                speed = "blitz",
                openingName = "King's Pawn",
                eco = "C20",
                dateMillis = 1_700_000_000_000L + i * 1000L,
                pgn = pgn,
                source = "lichess",
                whiteAccuracy = null,
                blackAccuracy = null,
                hasServerEvals = false,
                analysisJson = ""
            )
        }
        db.gameDao().upsertGames(entities)

        val group = (1..2).map { i ->
            val game = GameSummaryItem(
                id = "g_$i",
                whiteName = "carlsen",
                blackName = "opp$i",
                whiteRating = 2850,
                blackRating = 2780,
                result = "1-0",
                speed = "blitz",
                openingName = "King's Pawn",
                eco = "C20",
                dateMillis = 1_700_000_000_000L + i * 1000L,
                pgn = pgn,
                source = "lichess",
                userColor = PieceColor.WHITE,
                hasServerEvals = false
            )
            val mistake = CategorizedMistake(
                id = "g_${i}_4",
                gameId = "g_$i",
                ply = 4,
                moveSan = "Nc3",
                bestMoveSan = "Bb5",
                bestMoveUci = "f1b5",
                quality = MoveQuality.MISTAKE,
                cpLoss = 140,
                category = MistakeCategory.HANGING_PIECE,
                detailReason = "Test mistake",
                phase = GamePhase.OPENING,
                openingName = "King's Pawn",
                fenBefore = "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3",
                fenAfter = "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/2N2N2/PPPP1PPP/R1BQKB1R b KQkq - 3 3",
                opponentName = "opp$i",
                moverColor = PieceColor.WHITE
            )
            val parsedNodes = PgnParser.parseGame(pgn).nodes.map { n ->
                if (n.ply > 0) n.copy(evaluation = Evaluation(cp = 25, depth = 12, sourceLabel = "Stockfish")) else n
            }
            BatchGameCheckpointItem(
                game = game,
                nodes = parsedNodes,
                whiteAccuracy = 88,
                blackAccuracy = 79,
                summary = GameMistakeSummary(
                    gameId = "g_$i",
                    mistakes = listOf(mistake),
                    blunderCount = 0,
                    mistakeCount = 1,
                    inaccuracyCount = 0,
                    countsByCategory = mapOf(MistakeCategory.HANGING_PIECE to 1),
                    filteredToUserColor = PieceColor.WHITE
                ),
                shouldPersistAnalysisJson = true
            )
        }

        val saved = repo.persistBatchGroupCheckpointAtomically("carlsen", group)
        assertEquals(2, saved)

        val analyzedIds = repo.getAnalyzedGameIds("carlsen")
        assertTrue("g_1" in analyzedIds)
        assertTrue("g_2" in analyzedIds)
        assertTrue("g_3" !in analyzedIds)
    }

    @Test
    fun `singleInstanceEngine clamps Stockfish parallel games to 1 without splitting threads`() {
        val cool = ThermalEngineGovernor.computeSnapshot(thermalCode = 0, batteryPct = 95, isPowerSave = false)
        val plan = MultiGameAnalysisPool.computeSafeBatchThreadPlan(
            physicalCores = 8,
            requestedParallelGames = 2,
            requestedThreadsPerEngine = 4,
            thermal = cool,
            singleInstanceEngine = true
        )
        assertEquals(1, plan.parallelGames)
        assertEquals(4, plan.threadsPerEngine)
    }

    @Test
    fun `MIGRATION_12_13 creates position_eval_cache without dropping existing data`() {
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null) // in-memory SQLite
            .callback(object : SupportSQLiteOpenHelper.Callback(12) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE cached_games (id TEXT PRIMARY KEY NOT NULL, ownerUsername TEXT NOT NULL)")
                    db.execSQL("INSERT INTO cached_games (id, ownerUsername) VALUES ('keep_me', 'hikaru')")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val rawDb = helper.writableDatabase
        try {
            AppDatabase.MIGRATION_12_13.migrate(rawDb)
            // Verify existing row preserved
            rawDb.query("SELECT id FROM cached_games").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("keep_me", c.getString(0))
            }
            // Verify new table exists and accepts rows
            rawDb.execSQL(
                "INSERT INTO position_eval_cache (fen4Key, zobristHash, depth, nodes, multiPv, bestMoveUci, cp, mate, linesJson, sourceLabel, updatedAt) VALUES ('k', 123, 12, 15000, 1, 'e2e4', 25, NULL, '[]', 'Stockfish', 1)"
            )
            rawDb.query("SELECT COUNT(*) FROM position_eval_cache").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(0))
            }
        } finally {
            helper.close()
        }
    }
}
