package com.example.service

import android.content.Context
import android.util.Log
import com.example.core.chess.GameSummaryItem
import com.example.core.chess.MistakeCategorizer
import com.example.core.chess.MoveQuality
import com.example.core.chess.OpeningBookProvider
import com.example.core.chess.PgnParser
import com.example.core.chess.PieceColor
import com.example.core.engine.AdaptiveBudgetAllocator
import com.example.core.engine.AnalysisAccuracyHelper
import com.example.core.engine.CpuSimdDetector
import com.example.core.engine.EngineSettings
import com.example.core.engine.FastGameAnalyzer
import com.example.core.engine.FastGameAnalyzer.BatchAnalysisPreset
import com.example.core.engine.FastGameAnalyzer.BatchQueueOrder
import com.example.core.engine.MultiGameAnalysisPool
import com.example.core.engine.ThermalEngineGovernor
import com.example.core.engine.ThermalEngineSnapshot
import com.example.core.engine.UnifiedChessEngine
import com.example.data.repository.BatchGameCheckpointItem
import com.example.data.repository.GameRepository
import com.example.ui.viewmodel.BatchAnalysisUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

private const val COORD_TAG = "BatchCoordinator"
private const val PROGRESS_EMIT_MIN_INTERVAL_MS = 330L // ~3 Hz UI updates
private const val THERMAL_POLL_INTERVAL_MS = 8_000L
private const val DB_CHECKPOINT_GROUP_SIZE = 15

/**
 * Application-scoped coordinator for high-throughput, thermally stable background batch analysis.
 * Owned by `AppContainer` so execution survives Activity recreation, screen lock,
 * and app switching while driven by `BatchAnalysisService` (`dataSync` Foreground Service).
 *
 * Key optimizations for 500-game batches:
 *  - Grouped atomic Room WAL checkpoints (15 games per transaction, single dedup scan per group)
 *    + batched `position_eval_cache` flushing (zero per-ply SQLite fsync storms).
 *  - Single warm-Hash Stockfish worker topology (`singleInstanceEngine = true`) avoiding mutex contention.
 *  - 3 presets (`FAST`, `BALANCED`, `DEEP`), smart queue ordering (`NEWEST_FIRST` / `LOSSES_FIRST`),
 *    and optional `forceEngineRescan`.
 *  - Exposes `isBatchRunning` so `MistakeProfileController` pauses heavy recomputations during batch runs.
 */
class BatchAnalysisCoordinator(
    private val appContext: Context,
    private val gameRepo: GameRepository,
    private val unifiedEngine: UnifiedChessEngine,
    private val openingBookProvider: OpeningBookProvider
) {
    private val crashGuard = CoroutineExceptionHandler { _, throwable ->
        if (throwable is CancellationException) return@CoroutineExceptionHandler
        Log.e(COORD_TAG, "Unhandled batch coordinator error", throwable)
    }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + crashGuard)

    private val _batchAnalysis = MutableStateFlow(BatchAnalysisUiState())
    val batchAnalysis: StateFlow<BatchAnalysisUiState> = _batchAnalysis.asStateFlow()

    private val _isBatchRunning = MutableStateFlow(false)
    val isBatchRunning: StateFlow<Boolean> = _isBatchRunning.asStateFlow()

    @Volatile
    private var activeJob: Job? = null

    @Volatile
    private var pausedBySystemTimeout: Boolean = false

    @Volatile
    var onThermalUpdate: ((ThermalEngineSnapshot) -> Unit)? = null

    @Volatile
    var onDiskCacheCountUpdate: ((Int) -> Unit)? = null

    @Volatile
    var onBatchFinishedCallback: (() -> Unit)? = null

    fun startBatch(
        targetGames: List<GameSummaryItem>,
        ownerUsername: String,
        engineSettings: EngineSettings,
        startForegroundService: Boolean = true,
        preset: BatchAnalysisPreset = BatchAnalysisPreset.FAST,
        queueOrder: BatchQueueOrder = BatchQueueOrder.NEWEST_FIRST,
        forceEngineRescan: Boolean = false
    ) {
        if (targetGames.isEmpty() || _batchAnalysis.value.isRunning) return
        val capped = targetGames.take(500)
        val gamesToRun = when (queueOrder) {
            BatchQueueOrder.NEWEST_FIRST -> capped.sortedByDescending { it.dateMillis }
            BatchQueueOrder.LOSSES_FIRST -> capped.sortedWith(
                compareByDescending<GameSummaryItem> { isUserLoss(it) }
                    .thenByDescending { it.dateMillis }
            )
        }
        pausedBySystemTimeout = false

        activeJob?.cancel()
        if (startForegroundService) {
            BatchAnalysisService.start(appContext)
        }

        activeJob = appScope.launch {
            _isBatchRunning.value = true
            val startMs = System.currentTimeMillis()
            val completedCounter = AtomicInteger(0)
            val analyzedEngineCounter = AtomicInteger(0)
            val reusedCounter = AtomicInteger(0)
            val totalMistakesCounter = AtomicInteger(0)
            val totalPliesCounter = AtomicInteger(0)
            val totalSkippedOrCachedCounter = AtomicInteger(0)
            val lastProgressEmitMs = AtomicLong(0L)
            val lastThermalPollMs = AtomicLong(startMs)

            val pendingFlushMutex = Mutex()
            val pendingFlushGroup = ArrayList<BatchGameCheckpointItem>(DB_CHECKPOINT_GROUP_SIZE)

            suspend fun flushPendingGroup(force: Boolean) {
                val batchToPersist = pendingFlushMutex.withLock {
                    if (pendingFlushGroup.isEmpty()) return@withLock emptyList()
                    if (!force && pendingFlushGroup.size < DB_CHECKPOINT_GROUP_SIZE) return@withLock emptyList()
                    val copy = ArrayList(pendingFlushGroup)
                    pendingFlushGroup.clear()
                    copy
                }
                if (batchToPersist.isEmpty()) return
                val savedCount = gameRepo.persistBatchGroupCheckpointAtomically(ownerUsername, batchToPersist)
                totalMistakesCounter.addAndGet(savedCount)
                gameRepo.flushPositionEvalCacheBatch()
            }

            val initialThermal = ThermalEngineGovernor.snapshot(appContext)
            val cachedThermalRef = AtomicReference(initialThermal)
            onThermalUpdate?.invoke(initialThermal)

            val simd = CpuSimdDetector.detect()
            // Native Stockfish uses a single warm-Hash mutex-protected instance: avoid splitting threads across 2 games!
            val topology = MultiGameAnalysisPool.computeSafeBatchThreadPlan(
                physicalCores = simd.coreCount,
                requestedParallelGames = 1,
                requestedThreadsPerEngine = engineSettings.safeThreads,
                thermal = initialThermal,
                singleInstanceEngine = true
            )

            // Bounded strength-aware normalized-FEN4 LRU cache shared across all 500 games
            val sharedBatchCache = AnalysisAccuracyHelper.createBoundedLruEvalCache(maxEntries = 16_384)

            _batchAnalysis.value = BatchAnalysisUiState(
                isRunning = true,
                totalGames = gamesToRun.size,
                completedGames = 0,
                currentGameLabel = "Motor hazırlanıyor (${preset.labelTr} • ${topology.threadsPerEngine} çekirdek • ${initialThermal.statusLabelTr})…",
                currentGameProgress = 0f,
                activePresetLabel = preset.labelTr
            )

            try {
                for ((gameIdx, lightGame) in gamesToRun.withIndex()) {
                    currentCoroutineContext().ensureActive()

                    // Hydrate full PGN & analysisJson lazily per game (never holds 500 PGNs in heap)
                    val game = if (lightGame.pgn.isBlank()) {
                        gameRepo.getGameById(lightGame.id, ownerUsername) ?: lightGame
                    } else lightGame

                    val oppLabel = when (game.userColor) {
                        PieceColor.WHITE -> game.blackName
                        PieceColor.BLACK -> game.whiteName
                        null -> "${game.whiteName} - ${game.blackName}"
                    }
                    val label = "vs $oppLabel (${gameIdx + 1}/${gamesToRun.size})"
                    val nowMs = System.currentTimeMillis()
                    val elapsedSec = ((nowMs - startMs) / 1000L).coerceAtLeast(0L)
                    val prevEmitStart = lastProgressEmitMs.get()
                    if (gameIdx == 0 || (nowMs - prevEmitStart >= PROGRESS_EMIT_MIN_INTERVAL_MS && lastProgressEmitMs.compareAndSet(prevEmitStart, nowMs))) {
                        _batchAnalysis.update {
                            it.copy(
                                currentGameLabel = label,
                                currentGameProgress = 0f,
                                elapsedSeconds = elapsedSec
                            )
                        }
                    }

                    val parsed = withContext(Dispatchers.Default) {
                        runCatching { PgnParser.parseGame(game.pgn, analysisJson = game.analysisJson) }.getOrNull()
                    }
                    if (parsed == null || parsed.nodes.size <= 1) {
                        val doneNow = completedCounter.incrementAndGet()
                        val nowElapsed = ((System.currentTimeMillis() - startMs) / 1000L).coerceAtLeast(1L)
                        val eta = if (doneNow in 1 until gamesToRun.size) {
                            ((nowElapsed.toDouble() / doneNow) * (gamesToRun.size - doneNow)).toLong()
                        } else 0L
                        val gpm = (doneNow * 60f) / nowElapsed.toFloat()
                        _batchAnalysis.update {
                            it.copy(
                                completedGames = doneNow,
                                elapsedSeconds = nowElapsed,
                                estimatedRemainingSeconds = eta,
                                gamesPerMinute = gpm
                            )
                        }
                        continue
                    }

                    val mutableNodes = parsed.nodes.toMutableList()
                    val mainIndices = mutableNodes.indices.filter { !mutableNodes[it].isVariation && mutableNodes[it].ply > 0 }
                    val alreadyEvaluatedCount = mainIndices.count { idx ->
                        val n = mutableNodes[idx]
                        n.evaluation != null && n.quality != MoveQuality.UNKNOWN
                    }
                    val needsEngineScan = mainIndices.isNotEmpty() && (
                        forceEngineRescan || alreadyEvaluatedCount < (mainIndices.size * 0.85).toInt()
                        )

                    var wAccToSave: Int? = game.whiteAccuracy
                    var bAccToSave: Int? = game.blackAccuracy
                    var persistAnalysisJson = false

                    if (needsEngineScan) {
                        val pollNow = System.currentTimeMillis()
                        val prevPoll = lastThermalPollMs.get()
                        if (pollNow - prevPoll >= THERMAL_POLL_INTERVAL_MS && lastThermalPollMs.compareAndSet(prevPoll, pollNow)) {
                            val freshThermal = ThermalEngineGovernor.snapshot(appContext)
                            cachedThermalRef.set(freshThermal)
                            onThermalUpdate?.invoke(freshThermal)
                        }
                        val liveThermal = cachedThermalRef.get()
                        val effectivePass2Depth = minOf(
                            preset.pass2MaxDepth,
                            liveThermal.effectivePass2Depth(minDepth = 15, maxDepth = preset.pass2MaxDepth)
                        )
                        val effectivePass2Nodes = (preset.pass2ConfirmNodes * liveThermal.budgetScale)
                            .toLong()
                            .coerceAtLeast(45_000L)

                        val stats = FastGameAnalyzer.analyzeMainLine(
                            nodes = mutableNodes,
                            isBatchMode = true,
                            sharedFastCache = sharedBatchCache,
                            hybridNnueEnabled = engineSettings.hybridNnueEnabled,
                            adaptiveBudgetEnabled = engineSettings.adaptiveBudgetEnabled,
                            thermalBudgetScale = liveThermal.budgetScale,
                            maxPass2Candidates = preset.maxPass2Candidates,
                            preset = preset,
                            userColor = game.userColor,
                            forceEngineRescan = forceEngineRescan,
                            callbacks = FastGameAnalyzer.AnalysisCallbacks(
                                isBookMove = { parentFen, playedUci ->
                                    openingBookProvider.isBookMove(parentFen, playedUci)
                                },
                                lookupCachedCloud = { fen ->
                                    gameRepo.getCachedEvalLocalOnly(fen, multiPv = 1)
                                },
                                evaluateFast = { fen, nodesBudget, multiPv, preParsed, preLegal ->
                                    unifiedEngine.evaluateBatchFast(
                                        fen = fen,
                                        settings = engineSettings,
                                        nodes = nodesBudget,
                                        multiPv = multiPv,
                                        preParsedState = preParsed,
                                        preComputedLegalMoves = preLegal,
                                        preferStockfishForBatch = true,
                                        skipDiskLookup = true
                                    )
                                },
                                evaluateConfirm = { fen, multiPv, preParsed, preLegal ->
                                    unifiedEngine.evaluateMistakeConfirm(
                                        fen = fen,
                                        settings = engineSettings,
                                        multiPv = multiPv,
                                        preParsedState = preParsed,
                                        preComputedLegalMoves = preLegal,
                                        confirmNodes = effectivePass2Nodes.coerceAtLeast(
                                            AdaptiveBudgetAllocator.pass2SurgicalNodes(liveThermal.budgetScale, isBatchMode = true)
                                                .coerceAtMost(preset.pass2ConfirmNodes)
                                        ),
                                        targetDepth = effectivePass2Depth,
                                        preferStockfishForBatch = true
                                    )
                                },
                                isGenuineSacrifice = { pFen, cFen, uci, mover ->
                                    AnalysisAccuracyHelper.isGenuineSacrifice(pFen, cFen, uci, mover)
                                },
                                lookupTablebase = { fen ->
                                    unifiedEngine.lookupTablebaseIfApplicable(fen, engineSettings, allowNetwork = false)
                                },
                                refereeCrossCheck = if (preset.allowOnnxInBatch) {
                                    { pFen, cFen, uci, mover, drop ->
                                        unifiedEngine.crossCheckReferee(
                                            parentFen = pFen,
                                            childFen = cFen,
                                            playedUci = uci,
                                            mover = mover,
                                            primaryWinDrop = drop,
                                            settings = engineSettings,
                                            allowNetwork = false
                                        )
                                    }
                                } else null,
                                estimateHumanPolicy = if (preset.allowOnnxInBatch) {
                                    { fen, bestUci ->
                                        unifiedEngine.estimateHumanMoveProbability(fen, bestUci, engineSettings)
                                    }
                                } else null
                            ),
                            onPlyProgress = { donePlies, totalPlies, _ ->
                                val emitNow = System.currentTimeMillis()
                                val prevEmit = lastProgressEmitMs.get()
                                val isLastPly = donePlies >= totalPlies
                                if (isLastPly || (emitNow - prevEmit >= PROGRESS_EMIT_MIN_INTERVAL_MS && lastProgressEmitMs.compareAndSet(prevEmit, emitNow))) {
                                    val plyProgress = donePlies.toFloat() / totalPlies.coerceAtLeast(1)
                                    val nowElapsed = ((emitNow - startMs) / 1000L).coerceAtLeast(0L)
                                    val curDone = completedCounter.get()
                                    val fractionalDone = curDone.toDouble() + plyProgress.toDouble()
                                    val eta = if (fractionalDone >= 0.25) {
                                        ((nowElapsed.toDouble() / fractionalDone) * (gamesToRun.size - fractionalDone))
                                            .toLong()
                                            .coerceAtLeast(0L)
                                    } else null
                                    val gpm = if (nowElapsed > 0L) (fractionalDone.toFloat() * 60f) / nowElapsed.toFloat() else 0f
                                    _batchAnalysis.update {
                                        it.copy(
                                            currentGameLabel = label,
                                            currentGameProgress = plyProgress,
                                            elapsedSeconds = nowElapsed,
                                            estimatedRemainingSeconds = eta,
                                            gamesPerMinute = gpm
                                        )
                                    }
                                }
                            }
                        )

                        totalPliesCounter.addAndGet(stats.totalPlies)
                        totalSkippedOrCachedCounter.addAndGet(stats.totalSkippedOrCachedPlies.coerceAtMost(stats.totalPlies))

                        val (calcW, calcB) = AnalysisAccuracyHelper.computeLichessGameAccuracies(mutableNodes)
                        val isOfficialLichess = game.source == "lichess" && AnalysisAccuracyHelper.hasOfficialLichessAnalysis(game.analysisJson)
                        wAccToSave = if (!forceEngineRescan && isOfficialLichess && game.whiteAccuracy != null) game.whiteAccuracy else calcW
                        bAccToSave = if (!forceEngineRescan && isOfficialLichess && game.blackAccuracy != null) game.blackAccuracy else calcB
                        persistAnalysisJson = true
                        analyzedEngineCounter.incrementAndGet()
                    } else {
                        totalPliesCounter.addAndGet(mainIndices.size)
                        totalSkippedOrCachedCounter.addAndGet(mainIndices.size)
                        if (game.analysisJson.length <= 20 || game.whiteAccuracy == null || game.blackAccuracy == null) {
                            val (calcW, calcB) = AnalysisAccuracyHelper.computeLichessGameAccuracies(mutableNodes)
                            wAccToSave = game.whiteAccuracy ?: calcW
                            bAccToSave = game.blackAccuracy ?: calcB
                            persistAnalysisJson = true
                        }
                        reusedCounter.incrementAndGet()
                    }

                    // Buffer completed game and flush atomically in groups of 15 games
                    val finalList = mutableNodes.toList()
                    val mistakeSummary = withContext(Dispatchers.Default) {
                        MistakeCategorizer.analyzeGameMistakes(
                            game = game,
                            nodes = finalList,
                            includeInaccuracies = true
                        )
                    }
                    pendingFlushMutex.withLock {
                        pendingFlushGroup.add(
                            BatchGameCheckpointItem(
                                game = game,
                                nodes = finalList,
                                whiteAccuracy = wAccToSave,
                                blackAccuracy = bAccToSave,
                                summary = mistakeSummary,
                                shouldPersistAnalysisJson = persistAnalysisJson
                            )
                        )
                    }
                    flushPendingGroup(force = false)

                    val doneNow = completedCounter.incrementAndGet()
                    val nowElapsed = ((System.currentTimeMillis() - startMs) / 1000L).coerceAtLeast(1L)
                    val remaining = if (doneNow < gamesToRun.size) {
                        ((nowElapsed.toDouble() / doneNow) * (gamesToRun.size - doneNow)).toLong().coerceAtLeast(1L)
                    } else 0L
                    val gpm = (doneNow * 60f) / nowElapsed.toFloat()
                    val pliesTotal = totalPliesCounter.get()
                    val skipPct = if (pliesTotal > 0) {
                        ((totalSkippedOrCachedCounter.get() * 100) / pliesTotal).coerceIn(0, 100)
                    } else 0

                    _batchAnalysis.update {
                        it.copy(
                            completedGames = doneNow,
                            currentGameLabel = label,
                            currentGameProgress = 1f,
                            analyzedWithEngineCount = analyzedEngineCounter.get(),
                            reusedExistingCount = reusedCounter.get(),
                            totalMistakesSaved = totalMistakesCounter.get(),
                            elapsedSeconds = nowElapsed,
                            estimatedRemainingSeconds = remaining,
                            gamesPerMinute = gpm,
                            cacheOrSkipPct = skipPct
                        )
                    }
                }

                // Flush remaining partial group at end of batch
                flushPendingGroup(force = true)

                val finalCompleted = completedCounter.get()
                val finalMistakes = totalMistakesCounter.get()
                val totalPlies = totalPliesCounter.get()
                val finalSkipPct = if (totalPlies > 0) {
                    ((totalSkippedOrCachedCounter.get() * 100) / totalPlies).coerceIn(0, 100)
                } else 0
                onDiskCacheCountUpdate?.invoke(gameRepo.getDiskCacheCount())
                _batchAnalysis.update {
                    it.copy(
                        isRunning = false,
                        isCancelling = false,
                        estimatedRemainingSeconds = 0L,
                        cacheOrSkipPct = finalSkipPct,
                        completionSummary = "$finalCompleted maç analiz edildi, $finalMistakes hata (??, ?, ?!) güvenle kaydedildi (%$finalSkipPct önbellekten/atlandı)."
                    )
                }
            } catch (ce: CancellationException) {
                withContext(NonCancellable) {
                    runCatching { flushPendingGroup(force = true) }
                    runCatching { gameRepo.flushPositionEvalCacheBatch() }
                }
                val doneNow = completedCounter.get()
                val mistakesNow = totalMistakesCounter.get()
                val msg = if (pausedBySystemTimeout) {
                    "Arka plan süre sınırına ulaşıldı. $doneNow/${gamesToRun.size} maç kaydedildi — yeniden başlatarak kaldığınız yerden devam edebilirsiniz."
                } else {
                    "Toplu analiz durduruldu. Tamamlanan $doneNow maç ve $mistakesNow hata Hata Profili'ne güvenle kaydedildi."
                }
                _batchAnalysis.update {
                    it.copy(
                        isRunning = false,
                        isCancelling = false,
                        estimatedRemainingSeconds = null,
                        completionSummary = msg
                    )
                }
                throw ce
            } catch (t: Throwable) {
                withContext(NonCancellable) {
                    runCatching { flushPendingGroup(force = true) }
                    runCatching { gameRepo.flushPositionEvalCacheBatch() }
                }
                Log.e(COORD_TAG, "Batch analysis error", t)
                _batchAnalysis.update {
                    it.copy(
                        isRunning = false,
                        isCancelling = false,
                        errorMessage = "Toplu analizde hata oluştu (${completedCounter.get()}/${gamesToRun.size} maç kaydedildi): ${t.localizedMessage}"
                    )
                }
            } finally {
                _isBatchRunning.value = false
                onBatchFinishedCallback?.invoke()
                BatchAnalysisService.stop(appContext)
            }
        }
    }

    private fun isUserLoss(game: GameSummaryItem): Boolean {
        return (game.userColor == PieceColor.WHITE && game.result == "0-1") ||
            (game.userColor == PieceColor.BLACK && game.result == "1-0")
    }

    fun cancelBatch(pausedByTimeout: Boolean = false) {
        if (!_batchAnalysis.value.isRunning && activeJob == null) return
        pausedBySystemTimeout = pausedByTimeout
        _batchAnalysis.update { it.copy(isCancelling = true) }
        unifiedEngine.stopActiveSearch()
        activeJob?.cancel()
    }

    fun dismissBanner() {
        _batchAnalysis.update { it.copy(completionSummary = null, errorMessage = null) }
    }
}
