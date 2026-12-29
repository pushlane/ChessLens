package com.example.ui.viewmodel

import com.example.core.chess.ChessMove
import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.GameSummaryItem
import com.example.core.chess.LichessFullStatsReport
import com.example.core.chess.LichessStatsAnalytics
import com.example.core.chess.MistakeCategorizer
import com.example.core.chess.MistakeEducationCatalog
import com.example.core.chess.PieceColor
import com.example.core.chess.PlayerInsightsEngine
import com.example.core.chess.PlayerInsightsReport
import com.example.core.engine.AnalysisAccuracyHelper
import com.example.core.engine.UnifiedChessEngine
import com.example.data.local.GameMistakeSnapshotEntity
import com.example.data.local.SavedMistakeRecordEntity
import com.example.data.local.UserSessionData
import com.example.data.repository.GameRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

data class MistakeProfileFilterKey(
    val speed: String = "ALL", // "ALL", "bullet", "blitz", "rapid", "classical"
    val color: String = "ALL", // "ALL", "WHITE", "BLACK"
    val periodDays: Int = 0    // 0 = all time, 30, 90, etc.
)

/**
 * Tier-2 lightweight bucket summary computed purely from Room snapshot rows + primitives
 * without touching PGN parsing or `MistakeBoardGeometry`.
 */
data class SnapshotBucketSummary(
    val analyzedGames: Int = 0,
    val totalBlunders: Int = 0,
    val totalMistakes: Int = 0,
    val totalInaccuracies: Int = 0,
    val garbageTimeExcluded: Int = 0,
    val avgWinDropPerGame: Float = 0f,
    val avgAccuracy: Float? = null
)

/**
 * Modular StateHolder managing the Single Source of Truth Mistake Profile pipeline:
 *  - Saved mistakes & deduplicated game IDs from Room
 *  - Conflated, off-main-thread `PlayerInsightsReport` (including 3-phase scorecards & 8-axis radar)
 *  - `LichessFullStatsReport` (upgraded opening accuracy analytics)
 *  - Cognitive reflection tags, Anki Spaced Repetition (SRS) scheduling, background legacy upgrade
 *  - Live engine verification & self-healing for Mistake Practice puzzles
 */
class MistakeProfileController(
    private val scope: CoroutineScope,
    private val crashGuard: CoroutineExceptionHandler,
    private val gameRepo: GameRepository,
    private val unifiedEngine: UnifiedChessEngine,
    private val sessionFlow: StateFlow<UserSessionData>,
    activeUsernameFlow: Flow<String>,
    gamesFlow: StateFlow<List<GameSummaryItem>>,
    private val isBatchRunningFlow: StateFlow<Boolean> = MutableStateFlow(false)
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    val savedMistakes: StateFlow<List<SavedMistakeRecordEntity>> = activeUsernameFlow
        .flatMapLatest { gameRepo.observeSavedMistakes(it) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val savedMistakeGameIds: StateFlow<Set<String>> = activeUsernameFlow
        .flatMapLatest { gameRepo.observeSavedMistakeGameIds(it) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptySet())

    @OptIn(ExperimentalCoroutinesApi::class)
    val mistakeSnapshots: StateFlow<List<GameMistakeSnapshotEntity>> = activeUsernameFlow
        .flatMapLatest { gameRepo.observeMistakeSnapshots(it) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _filterKey = MutableStateFlow(MistakeProfileFilterKey())
    val filterKey: StateFlow<MistakeProfileFilterKey> = _filterKey.asStateFlow()

    private val _snapshotSummary = MutableStateFlow(SnapshotBucketSummary())
    val snapshotSummary: StateFlow<SnapshotBucketSummary> = _snapshotSummary.asStateFlow()

    private val reportCacheLock = Any()
    private var lastCacheDataSignature: Int = 0
    private val tier1ReportCache = object : LinkedHashMap<MistakeProfileFilterKey, PlayerInsightsReport>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<MistakeProfileFilterKey, PlayerInsightsReport>?): Boolean =
            size > 16
    }
    private var filterJob: Job? = null

    private val _filteredInsights = MutableStateFlow<PlayerInsightsReport?>(null)
    val filteredInsights: StateFlow<PlayerInsightsReport?> = _filteredInsights.asStateFlow()

    private val activeUsernameLatest = activeUsernameFlow
        .stateIn(scope, SharingStarted.Eagerly, "")

    val playerInsights: StateFlow<PlayerInsightsReport> = combine(
        gamesFlow,
        savedMistakes,
        isBatchRunningFlow
    ) { g, m, batchRunning ->
        if (batchRunning) return@combine null
        g to m
    }
        .filterNotNull()
        .conflate()
        .map { (g, m) ->
            val signature = computeDataSignature(g, m)
            synchronized(reportCacheLock) {
                if (signature != lastCacheDataSignature) {
                    tier1ReportCache.clear()
                    lastCacheDataSignature = signature
                }
                tier1ReportCache[MistakeProfileFilterKey()]?.let { return@map it }
            }
            val built = PlayerInsightsEngine.buildReport(
                games = g,
                savedMistakes = m,
                masteredRevengeByCategory = emptyMap()
            )
            synchronized(reportCacheLock) {
                tier1ReportCache[MistakeProfileFilterKey()] = built
            }
            built
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), PlayerInsightsReport())

    val lichessStats: StateFlow<LichessFullStatsReport> = combine(
        gamesFlow,
        savedMistakes,
        isBatchRunningFlow
    ) { g, m, batchRunning ->
        if (batchRunning) null else (g to m)
    }
        .filterNotNull()
        .conflate()
        .map { (g, m) -> LichessStatsAnalytics.compute(g, m) }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), LichessFullStatsReport())

    private val reclassifiedMistakeIds = HashSet<String>()

    init {
        // Keep persistent game_mistake_snapshots synchronized incrementally — deferred while batch analysis is running.
        scope.launch(crashGuard) {
            combine(activeUsernameLatest, gamesFlow, savedMistakes, isBatchRunningFlow) { user, g, m, batchRunning ->
                if (batchRunning) null else Triple(user, g, m)
            }
                .conflate()
                .collect { payload ->
                    val (user, g, m) = payload ?: return@collect
                    gameRepo.refreshStaleMistakeSnapshotsIfNeeded(user, g, m)
                }
        }

        // Maintain instant Tier-2 bucket summary from Room snapshots.
        scope.launch(crashGuard) {
            combine(mistakeSnapshots, _filterKey) { snaps, fk ->
                computeBucketSummary(snaps, fk)
            }
                .flowOn(Dispatchers.Default)
                .distinctUntilChanged()
                .collect { summary ->
                    _snapshotSummary.value = summary
                }
        }

        // Automatically upgrade legacy saved mistakes into all 30 specialized categories — deferred during batch analysis.
        scope.launch(crashGuard) {
            combine(gamesFlow, savedMistakes, isBatchRunningFlow) { g, m, batchRunning ->
                if (batchRunning) null else (g to m)
            }
                .conflate()
                .collect { payload ->
                    val (gameList, mistakes) = payload ?: return@collect
                    if (mistakes.isEmpty()) return@collect
                    val pending = mistakes.filter {
                        it.id !in reclassifiedMistakeIds && it.fenBefore.isNotBlank() && it.fenAfter.isNotBlank()
                    }
                    if (pending.isEmpty()) return@collect
                    pending.forEach { reclassifiedMistakeIds.add(it.id) }
                    val gameById = gameList.associateBy { it.id }
                    val upgraded = withContext(Dispatchers.Default) {
                        pending.mapNotNull { rec ->
                            val g = gameById[rec.gameId]
                            val updated = MistakeCategorizer.reclassifySavedRecord(
                                record = rec,
                                gamePgn = g?.pgn.orEmpty(),
                                gameSpeed = g?.speed ?: "blitz"
                            )
                            if (updated.categoryKey != rec.categoryKey) updated else null
                        }
                    }
                    if (upgraded.isNotEmpty()) {
                        gameRepo.upsertSavedMistakes(upgraded)
                    }
                }
        }
    }

    /**
     * Cancels any in-flight filter computation immediately and serves cached Tier-1 reports
     * or computes a filtered `PlayerInsightsReport` on Dispatchers.Default without calling
     * `MistakeBoardGeometry`.
     */
    fun applyMistakeFilter(
        key: MistakeProfileFilterKey,
        allGames: List<GameSummaryItem>,
        allMistakes: List<SavedMistakeRecordEntity>
    ) {
        _filterKey.value = key
        filterJob?.cancel()
        if (key == MistakeProfileFilterKey()) {
            _filteredInsights.value = null
            return
        }
        val signature = computeDataSignature(allGames, allMistakes)
        synchronized(reportCacheLock) {
            if (signature == lastCacheDataSignature) {
                tier1ReportCache[key]?.let { cached ->
                    _filteredInsights.value = cached
                    return
                }
            } else {
                tier1ReportCache.clear()
                lastCacheDataSignature = signature
            }
        }
        filterJob = scope.launch(crashGuard) {
            val computed = withContext(Dispatchers.Default) {
                val now = System.currentTimeMillis()
                val minDate = if (key.periodDays > 0) now - key.periodDays * 86_400_000L else 0L
                val speedTarget = key.speed.trim().lowercase(Locale.ROOT)
                val colorTarget = key.color.trim().uppercase(Locale.ROOT)

                val filteredGames = allGames.filter { g ->
                    if (speedTarget != "all" && g.speed.trim().lowercase(Locale.ROOT) != speedTarget) return@filter false
                    if (colorTarget != "ALL" && g.userColor?.name != colorTarget) return@filter false
                    if (minDate > 0L && g.dateMillis < minDate) return@filter false
                    true
                }
                val allowedIds = filteredGames.mapTo(HashSet(filteredGames.size * 2)) { it.id }
                val filteredMistakes = allMistakes.filter { m ->
                    if (m.gameId !in allowedIds) return@filter false
                    if (colorTarget != "ALL" && m.moverColor.trim().uppercase(Locale.ROOT) != colorTarget) return@filter false
                    true
                }
                coroutineContext.ensureActive()
                PlayerInsightsEngine.buildReport(
                    games = filteredGames,
                    savedMistakes = filteredMistakes,
                    masteredRevengeByCategory = emptyMap(),
                    ensureActive = { coroutineContext.ensureActive() }
                )
            }
            synchronized(reportCacheLock) {
                tier1ReportCache[key] = computed
            }
            _filteredInsights.value = computed
        }
    }

    private fun computeDataSignature(
        games: List<GameSummaryItem>,
        mistakes: List<SavedMistakeRecordEntity>
    ): Int {
        var h = games.size * 31 + mistakes.size
        h = 31 * h + (games.firstOrNull()?.id?.hashCode() ?: 0)
        h = 31 * h + (mistakes.firstOrNull()?.id?.hashCode() ?: 0)
        return h
    }

    private fun computeBucketSummary(
        snapshots: List<GameMistakeSnapshotEntity>,
        key: MistakeProfileFilterKey
    ): SnapshotBucketSummary {
        if (snapshots.isEmpty()) return SnapshotBucketSummary()
        val now = System.currentTimeMillis()
        val minDate = if (key.periodDays > 0) now - key.periodDays * 86_400_000L else 0L
        val speedTarget = key.speed.trim().lowercase(Locale.ROOT)
        val colorTarget = key.color.trim().uppercase(Locale.ROOT)
        // IntArray / FloatArray primitive accumulators to avoid boxed allocations on large histories
        val counts = IntArray(5) // 0=games, 1=blunders, 2=mistakes, 3=inaccuracies, 4=garbageTime
        val sums = FloatArray(2) // 0=totalWinDrop, 1=accSum
        var accCount = 0
        for (i in snapshots.indices) {
            val s = snapshots[i]
            if (speedTarget != "all" && s.speed.trim().lowercase(Locale.ROOT) != speedTarget) continue
            if (colorTarget != "ALL" && s.userColor.trim().uppercase(Locale.ROOT) != colorTarget) continue
            if (minDate > 0L && s.gameDateMillis < minDate) continue
            counts[0]++
            counts[1] += s.blunderCount
            counts[2] += s.mistakeCount
            counts[3] += s.inaccuracyCount
            counts[4] += s.garbageTimeCount
            sums[0] += AnalysisAccuracyHelper.safeFiniteFloat(s.totalWinDropPct, 0f).coerceAtLeast(0f)
            val acc = s.userAccuracy
            if (acc != null) {
                sums[1] += acc
                accCount++
            }
        }
        val gamesCount = counts[0]
        return SnapshotBucketSummary(
            analyzedGames = gamesCount,
            totalBlunders = counts[1],
            totalMistakes = counts[2],
            totalInaccuracies = counts[3],
            garbageTimeExcluded = counts[4],
            avgWinDropPerGame = if (gamesCount > 0) {
                AnalysisAccuracyHelper.safeFiniteFloat(sums[0] / gamesCount, 0f)
            } else 0f,
            avgAccuracy = if (accCount > 0) {
                AnalysisAccuracyHelper.safeFiniteFloat(sums[1] / accCount, 0f)
            } else null
        )
    }

    fun deleteSavedMistake(id: String) {
        scope.launch(crashGuard) { gameRepo.deleteSavedMistake(id) }
    }

    fun clearAllSavedMistakes() {
        scope.launch(crashGuard) { gameRepo.clearAllSavedMistakes() }
    }

    fun updateMistakeCognitiveTag(mistakeId: String, tagKey: String) {
        scope.launch(crashGuard) { gameRepo.updateMistakeCognitiveTag(mistakeId, tagKey) }
    }

    fun recordSpacedRepetitionAttempt(mistakeId: String, currentStage: Int, solved: Boolean) {
        scope.launch(crashGuard) { gameRepo.recordSpacedRepetitionAttempt(mistakeId, currentStage, solved) }
    }

    suspend fun verifyAndHealMistakePuzzle(
        puzzle: MistakePracticePuzzle,
        mistakeRecordId: String?
    ): MistakePracticePuzzle = withContext(Dispatchers.Default) {
        val board = runCatching { ChessRulesEngine.parseFen(puzzle.fenBeforeMove) }.getOrNull()
            ?: return@withContext puzzle
        val mover = board.sideToMove
        val legalUcis = ChessRulesEngine.generateLegalMoves(board).mapTo(HashSet()) { it.toUci() }
        val storedUci = puzzle.solutionMoveUci
        val storedValid = storedUci.length >= 4 && storedUci in legalUcis

        val cfg = sessionFlow.value.engineSettings
        val rootEval = runCatching {
            unifiedEngine.evaluateInteractive(puzzle.fenBeforeMove, cfg)
        }.getOrNull() ?: return@withContext puzzle

        val topLine = rootEval.lines.firstOrNull() ?: return@withContext puzzle
        val engineBestUci = topLine.uciMoves.firstOrNull()?.takeIf { it in legalUcis } ?: return@withContext puzzle
        val engineBestSan = topLine.sanMoves.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: ChessMove.fromUci(engineBestUci)?.let { runCatching { ChessRulesEngine.toSan(board, it) }.getOrNull() }
            ?: engineBestUci

        if (storedValid && engineBestUci.take(4) == storedUci.take(4)) {
            return@withContext if (puzzle.solutionMoveSan != engineBestSan) {
                puzzle.copy(solutionMoveSan = engineBestSan)
            } else puzzle
        }

        val storedAfterFen = if (storedValid) {
            ChessMove.fromUci(storedUci)?.let { ChessRulesEngine.applyMove(board, it)?.toFen() }
        } else null
        val storedEval = if (storedAfterFen != null) {
            runCatching {
                unifiedEngine.evaluateInteractive(storedAfterFen, cfg).lines.firstOrNull()?.evaluation
            }.getOrNull()
        } else null

        val shouldReplace = when {
            !storedValid -> true
            storedEval == null -> false
            else -> {
                val bestWin = topLine.evaluation.moverWinPercent(mover)
                val storedWin = storedEval.moverWinPercent(mover)
                val winGap = (bestWin - storedWin).coerceAtLeast(0.0)
                val storedMate = storedEval.mate?.let { if (mover == PieceColor.WHITE) it else -it }
                val storedWalksIntoMate = storedMate != null && storedMate < 0
                storedWalksIntoMate || winGap >= 5.0
            }
        }

        if (!shouldReplace) return@withContext puzzle

        if (!mistakeRecordId.isNullOrBlank()) {
            runCatching {
                gameRepo.updateSavedMistakeBestMove(mistakeRecordId, engineBestSan, engineBestUci)
            }
        }
        puzzle.copy(
            solutionMoveUci = engineBestUci,
            solutionMoveSan = engineBestSan
        )
    }

    suspend fun evaluateMistakePracticeMove(
        puzzle: MistakePracticePuzzle,
        move: ChessMove
    ): MistakePracticeOutcome = withContext(Dispatchers.Default) {
        val beforeBoard = runCatching { ChessRulesEngine.parseFen(puzzle.fenBeforeMove) }.getOrNull()
            ?: return@withContext MistakePracticeOutcome(
                verdict = MistakePracticeVerdict.SUBOPTIMAL,
                playedSan = move.toUci(),
                message = "Pozisyon okunamadı."
            )
        val playedUci = move.toUci()
        val playedSan = ChessRulesEngine.toSan(beforeBoard, move)
        val afterPlayedBoard = ChessRulesEngine.applyMove(beforeBoard, move)
            ?: return@withContext MistakePracticeOutcome(
                verdict = MistakePracticeVerdict.SUBOPTIMAL,
                playedSan = playedSan,
                message = "Geçersiz hamle."
            )
        val afterPlayedFen = afterPlayedBoard.toFen()
        val mover = beforeBoard.sideToMove
        val cfg = sessionFlow.value.engineSettings

        val resolvedWrongUci = puzzle.wrongMoveUci.ifBlank {
            ChessRulesEngine.parseSan(beforeBoard, puzzle.wrongMoveSan)?.toUci().orEmpty()
        }
        val repeatedMistake = resolvedWrongUci.length >= 4 && playedUci.take(4) == resolvedWrongUci.take(4)
        if (repeatedMistake) {
            return@withContext MistakePracticeOutcome(
                verdict = MistakePracticeVerdict.REPEATED_MISTAKE,
                playedSan = playedSan,
                message = "Maçtaki hatanı (${puzzle.wrongMoveSan}) tekrarladın! Farklı ve daha güvenli bir hamle dene."
            )
        }

        val rootResult = runCatching {
            unifiedEngine.evaluateInteractive(puzzle.fenBeforeMove, cfg)
        }.getOrNull()
        val topLine = rootResult?.lines?.firstOrNull()
        val liveBestUci = topLine?.uciMoves?.firstOrNull()?.takeIf { it.length >= 4 } ?: puzzle.solutionMoveUci
        val liveBestSan = topLine?.sanMoves?.firstOrNull()?.takeIf { it.isNotBlank() } ?: puzzle.solutionMoveSan

        val matchesBestCoords = liveBestUci.length >= 4 && playedUci.take(4) == liveBestUci.take(4)
        val matchesBestPromo = liveBestUci.length < 5 ||
            playedUci.getOrNull(4)?.lowercaseChar() == liveBestUci[4].lowercaseChar()
        if (matchesBestCoords && matchesBestPromo) {
            return@withContext MistakePracticeOutcome(
                verdict = MistakePracticeVerdict.SOLVED_BEST,
                playedSan = playedSan,
                message = "Mükemmel! Motorun en iyi hamlesini buldun: $liveBestSan",
                resultingFen = afterPlayedFen
            )
        }

        val playedEval = runCatching {
            unifiedEngine.evaluateInteractive(afterPlayedFen, cfg).lines.firstOrNull()?.evaluation
        }.getOrNull()
        val bestEval = topLine?.evaluation ?: ChessMove.fromUci(liveBestUci)?.let { bm ->
            ChessRulesEngine.applyMove(beforeBoard, bm)?.toFen()?.let { bestFen ->
                runCatching {
                    unifiedEngine.evaluateInteractive(bestFen, cfg).lines.firstOrNull()?.evaluation
                }.getOrNull()
            }
        }

        if (playedEval != null && bestEval != null) {
            val winBest = bestEval.moverWinPercent(mover)
            val winPlayed = playedEval.moverWinPercent(mover)
            val winDrop = (winBest - winPlayed).coerceAtLeast(0.0)
            val cpBest = bestEval.cp ?: bestEval.mate?.let { if (it > 0) 1000 else -1000 } ?: 0
            val cpPlayed = playedEval.cp ?: playedEval.mate?.let { if (it > 0) 1000 else -1000 } ?: 0
            val cpDiff = (if (mover == PieceColor.WHITE) cpBest - cpPlayed else cpPlayed - cpBest).coerceAtLeast(0)

            val moverMateAfter = playedEval.mate?.let { if (mover == PieceColor.WHITE) it else -it }
            val walkedIntoMate = moverMateAfter != null && moverMateAfter < 0

            if (!walkedIntoMate && winDrop < 5.0 && cpDiff <= 75) {
                return@withContext MistakePracticeOutcome(
                    verdict = MistakePracticeVerdict.SOLVED_GOOD_ALTERNATIVE,
                    playedSan = playedSan,
                    message = "Çok iyi! $playedSan de son derece sağlam bir hamle (Motorun ilk önerisi: $liveBestSan).",
                    resultingFen = afterPlayedFen
                )
            }

            val diffText = if (walkedIntoMate) {
                "mat tehdidine düşüyor"
            } else {
                val pawns = MistakeEducationCatalog.formatDecimalTr(cpDiff / 100.0, 2)
                "en iyi hamleye ($liveBestSan) göre ~$pawns puan kaybettiriyor"
            }
            return@withContext MistakePracticeOutcome(
                verdict = MistakePracticeVerdict.SUBOPTIMAL,
                playedSan = playedSan,
                message = "$playedSan $diffText. Daha sağlam bir hamle dene veya İpucu'na bak."
            )
        }

        return@withContext MistakePracticeOutcome(
            verdict = MistakePracticeVerdict.SUBOPTIMAL,
            playedSan = playedSan,
            message = "$playedSan yerine daha güçlü bir devam yolu var (İpucu: $liveBestSan fikrini araştır)."
        )
    }
}
