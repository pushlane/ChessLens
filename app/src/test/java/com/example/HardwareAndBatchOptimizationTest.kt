package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.chess.CategorizedMistake
import com.example.core.chess.GameMistakeSummary
import com.example.core.chess.GamePhase
import com.example.core.chess.GameSummaryItem
import com.example.core.chess.MistakeCategory
import com.example.core.chess.MoveQuality
import com.example.core.chess.PieceColor
import com.example.core.engine.AdaptiveBudgetAllocator
import com.example.core.engine.CpuSimdDetector
import com.example.core.engine.InferenceBackendSelector
import com.example.core.engine.InferenceBackendType
import com.example.core.engine.MultiGameAnalysisPool
import com.example.core.engine.ThermalEngineGovernor
import com.example.data.local.AppDatabase
import com.example.data.local.CachedGameEntity
import com.example.data.repository.GameRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HardwareAndBatchOptimizationTest {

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
    fun cpuSimdAndBatchTopologyNeverOversubscribePhysicalCores() {
        val eightCoreDotProd = CpuSimdDetector.parseFromFeatures(
            primaryAbi = "arm64-v8a",
            isArm64 = true,
            featuresText = "fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp asimddp i8mm",
            coreCount = 8,
            performanceCoreCount = 4
        )
        assertTrue(eightCoreDotProd.hasDotProd)
        assertTrue(eightCoreDotProd.hasI8mm)
        assertEquals(4, eightCoreDotProd.performanceCoreCount)

        val coolThermal = ThermalEngineGovernor.computeSnapshot(
            thermalCode = 0,
            batteryPct = 90,
            isPowerSave = false,
            thermalHeadroom = 0.45f
        )
        val warmThermal = ThermalEngineGovernor.computeSnapshot(
            thermalCode = 2,
            batteryPct = 60,
            isPowerSave = false,
            thermalHeadroom = 0.88f
        )

        for (cores in listOf(2, 4, 6, 8)) {
            for (reqParallel in listOf(1, 2, 3)) {
                for (reqThreads in listOf(1, 2, 4, 6, 8)) {
                    val planCool = MultiGameAnalysisPool.computeSafeBatchThreadPlan(
                        physicalCores = cores,
                        requestedParallelGames = reqParallel,
                        requestedThreadsPerEngine = reqThreads,
                        thermal = coolThermal
                    )
                    assertTrue(
                        "Cool plan oversubscribed: ${planCool.parallelGames * planCool.threadsPerEngine} > $cores",
                        planCool.parallelGames * planCool.threadsPerEngine <= cores
                    )
                    val planWarm = MultiGameAnalysisPool.computeSafeBatchThreadPlan(
                        physicalCores = cores,
                        requestedParallelGames = reqParallel,
                        requestedThreadsPerEngine = reqThreads,
                        thermal = warmThermal
                    )
                    assertTrue(
                        "Warm plan oversubscribed: ${planWarm.parallelGames * planWarm.threadsPerEngine} > $cores",
                        planWarm.parallelGames * planWarm.threadsPerEngine <= cores
                    )
                    assertEquals(
                        "Warm thermal state should clamp parallel games to 1",
                        1,
                        planWarm.parallelGames
                    )
                }
            }
        }
    }

    @Test
    fun thermalHeadroomHoldsPerformanceWhenCoolAndThrottlesSmoothlyBeforeLimit() {
        val cool = ThermalEngineGovernor.computeSnapshot(
            thermalCode = 0,
            batteryPct = 85,
            isPowerSave = false,
            thermalHeadroom = 0.55f
        )
        assertFalse(cool.isThrottled)
        assertEquals(1.0f, cool.threadScale, 0.001f)
        assertEquals(2, cool.recommendedMaxParallelGames)

        val approaching = ThermalEngineGovernor.computeSnapshot(
            thermalCode = 0,
            batteryPct = 85,
            isPowerSave = false,
            thermalHeadroom = 0.87f
        )
        assertTrue(approaching.isThrottled)
        assertEquals(1, approaching.recommendedMaxParallelGames)
        assertTrue(approaching.threadScale < 0.8f)

        val critical = ThermalEngineGovernor.computeSnapshot(
            thermalCode = 0,
            batteryPct = 85,
            isPowerSave = false,
            thermalHeadroom = 1.02f
        )
        assertTrue(critical.isThrottled)
        assertTrue(critical.threadScale <= 0.35f)
    }

    @Test
    fun dynamicHashAllocationRespectsAvailableRamAndLowMemory() {
        val lowRamPlan = AdaptiveBudgetAllocator.computeDynamicHashMb(
            availMemBytes = 320L * 1024L * 1024L,
            totalMemBytes = 3_072L * 1024L * 1024L,
            isLowMemory = true,
            requestedHashMb = 128
        )
        assertEquals("Low-memory state must clamp Stockfish Hash to 16 MB", 16, lowRamPlan.safeHashMb)

        val normalRamPlan = AdaptiveBudgetAllocator.computeDynamicHashMb(
            availMemBytes = 3_600L * 1024L * 1024L,
            totalMemBytes = 8_192L * 1024L * 1024L,
            isLowMemory = false,
            requestedHashMb = 64
        )
        assertEquals(64, normalRamPlan.safeHashMb)
        assertFalse(normalRamPlan.isLowMemory)
    }

    @Test
    fun inferenceBackendSelectorHonorsAndroid15NnapiDeprecationAndBenchmarkMargin() {
        // Android 15 (API 35): NNAPI unconditionally disabled even if nnapiMs looks fast
        val api35 = InferenceBackendSelector.chooseBackend(
            apiLevel = 35,
            xnnpackMs = 40L,
            nnapiMs = 15L
        )
        assertEquals(InferenceBackendType.CPU_XNNPACK, api35.selected)
        assertNotNull(api35.disableReasonTr)

        // Android 14 (API 34): NNAPI slower than XNNPACK -> auto-disabled
        val api34Slower = InferenceBackendSelector.chooseBackend(
            apiLevel = 34,
            xnnpackMs = 30L,
            nnapiMs = 34L
        )
        assertEquals(InferenceBackendType.CPU_XNNPACK, api34Slower.selected)
        assertNotNull(api34Slower.disableReasonTr)

        // Android 14 (API 34): NNAPI genuinely >= 12% faster -> selected
        val api34Faster = InferenceBackendSelector.chooseBackend(
            apiLevel = 34,
            xnnpackMs = 50L,
            nnapiMs = 28L
        )
        assertEquals(InferenceBackendType.GPU_NNAPI, api34Faster.selected)
    }

    @Test
    fun roomLightweightProjectionOmitsBlobsAndAtomicCheckpointSupportsResume() = runBlocking {
        val heavyPgn = "[Event \"Blitz\"]\n1. e4 e5 2. Nf3 Nc6 3. Bb5 a6 1-0" + " ".repeat(2048)
        db.gameDao().upsertGames(
            listOf(
                CachedGameEntity(
                    id = "game_un",
                    ownerUsername = "hikaru",
                    source = "lichess",
                    whiteName = "hikaru",
                    blackName = "opponent1",
                    whiteRating = 2900,
                    blackRating = 2850,
                    result = "1-0",
                    speed = "blitz",
                    dateMillis = 1_700_000_200_000L,
                    eco = "C65",
                    openingName = "Ruy Lopez",
                    pgn = heavyPgn,
                    whiteAccuracy = null,
                    blackAccuracy = null,
                    hasServerEvals = false,
                    analysisJson = ""
                ),
                CachedGameEntity(
                    id = "game_done",
                    ownerUsername = "hikaru",
                    source = "lichess",
                    whiteName = "hikaru",
                    blackName = "opponent2",
                    whiteRating = 2900,
                    blackRating = 2840,
                    result = "0-1",
                    speed = "blitz",
                    dateMillis = 1_700_000_100_000L,
                    eco = "B90",
                    openingName = "Sicilian Najdorf",
                    pgn = heavyPgn,
                    whiteAccuracy = 81,
                    blackAccuracy = 89,
                    hasServerEvals = true,
                    analysisJson = "{\"version\":1,\"moves\":[{\"ply\":1,\"cp\":25}]}"
                )
            )
        )

        // 1. Lightweight projection returns list items WITHOUT heavy pgn/analysisJson
        val projected = db.gameDao().observeGameListProjection("hikaru").first()
        assertEquals(2, projected.size)
        assertEquals("game_un", projected[0].id)
        assertFalse(projected[0].hasServerEvals)
        assertTrue(projected[1].hasServerEvals)

        // 2. Resume query identifies already analyzed game IDs
        val alreadyAnalyzed = db.gameDao().getAnalyzedGameIds("hikaru").toSet()
        assertTrue(alreadyAnalyzed.contains("game_done"))
        assertFalse(alreadyAnalyzed.contains("game_un"))

        // 3. Atomic checkpoint persists analysis + mistakes in a single transaction
        val repo = GameRepository(db = db)
        val summaryItem = GameSummaryItem(
            id = "game_un",
            source = "lichess",
            whiteName = "hikaru",
            blackName = "opponent1",
            whiteRating = 2900,
            blackRating = 2850,
            result = "1-0",
            speed = "blitz",
            dateMillis = 1_700_000_200_000L,
            eco = "C65",
            openingName = "Ruy Lopez",
            pgn = heavyPgn,
            userColor = PieceColor.WHITE,
            hasServerEvals = false
        )
        val mistake = CategorizedMistake(
            id = "game_un_6",
            gameId = "game_un",
            ply = 6,
            moveSan = "Ba4",
            bestMoveSan = "Bxc6",
            bestMoveUci = "b5c6",
            quality = MoveQuality.MISTAKE,
            cpLoss = 165,
            category = MistakeCategory.HANGING_PIECE,
            detailReason = "Taş bırakma tehlikesi",
            phase = GamePhase.MIDDLEGAME,
            openingName = "Ruy Lopez",
            fenBefore = "r1bqkbnr/1ppp1ppp/p1n5/1B2p3/4P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 0 4",
            fenAfter = "r1bqkbnr/1ppp1ppp/p1n5/4p3/B3P3/5N2/PPPP1PPP/RNBQK2R b KQkq - 1 4",
            opponentName = "opponent1",
            moverColor = PieceColor.WHITE
        )
        val savedCount = repo.persistGameAnalysisCheckpointAtomically(
            username = "hikaru",
            game = summaryItem,
            nodes = emptyList(),
            whiteAccuracy = 84,
            blackAccuracy = 79,
            summary = GameMistakeSummary(
                gameId = "game_un",
                mistakes = listOf(mistake),
                blunderCount = 0,
                mistakeCount = 1,
                inaccuracyCount = 0,
                countsByCategory = mapOf(MistakeCategory.HANGING_PIECE to 1),
                filteredToUserColor = PieceColor.WHITE
            ),
            shouldPersistAnalysisJson = false
        )
        assertEquals(1, savedCount)

        // Hydrating single game returns full PGN
        val hydrated = repo.getGameById("game_un", activeUsername = "hikaru")
        assertNotNull(hydrated)
        assertTrue(hydrated!!.pgn.contains("1. e4 e5"))

        val storedMistakes = db.savedMistakeDao().getRecordsForGame("game_un")
        assertEquals(1, storedMistakes.size)
        assertEquals("Ba4", storedMistakes.first().moveSan)
    }
}
