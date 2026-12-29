package com.example.core.engine

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Immutable
import com.example.core.chess.BoardState
import com.example.core.chess.ChessMove
import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.CloudEvalResult
import com.example.core.chess.EngineLine
import com.example.core.chess.Evaluation
import com.example.core.chess.PieceColor
import fr.axl_lvy.stockfish_multiplatform.Score
import fr.axl_lvy.stockfish_multiplatform.SearchInfo
import fr.axl_lvy.stockfish_multiplatform.StockfishEngine
import fr.axl_lvy.stockfish_multiplatform.getStockfish
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.reflect.Method

@Immutable
data class StockfishRuntimeTelemetry(
    val isActive: Boolean = false,
    val activeThreads: Int = 0,
    val activeHashMb: Int = 32,
    val lastHashFullPermill: Int = 0, // UCI hashfull 0..1000 (1000 = 100.0%)
    val lastNps: Long = 0L,
    val lastDepth: Int = 0,
    val availRamMb: Long = 0L,
    val backendNoteTr: String = "Saf CPU (ARM64 NNUE • GPU Kullanmaz)"
) {
    val hashOccupancyPercent: Float
        get() = (lastHashFullPermill.coerceIn(0, 1000) / 10f)
}

@Immutable
data class CpuBenchmarkResult(
    val measuredNps: Long,
    val reachedDepth: Int,
    val totalNodes: Long,
    val hashMb: Int,
    val hashFullPermill: Int,
    val threadsUsed: Int,
    val elapsedMs: Long,
    val simdTag: String,
    val adpfActive: Boolean,
    val isNativeStockfish: Boolean
)

/**
 * Thread-safe wrapper around the bundled native Stockfish 18+ Lite NNUE binary
 * (`fr.axl-lvy:stockfish-multiplatform-lite`), optimized for Android mobile devices:
 *  - Pure CPU ARM64 SIMD (`dotprod`/`i8mm`/`NEON`) Lazy SMP threading with zero oversubscription
 *  - Dynamic `ActivityManager.MemoryInfo`-aware Hash allocation (below ZRAM/OOM threshold)
 *  - Android 12+ ADPF (`PerformanceHintManager`) work-duration reporting
 *  - Live `hashfull` & `NPS` runtime telemetry exposed via `StateFlow`
 *  - Lichess `fishnet`-style node-bounded deterministic search + 0ms terminal/FIDE draw shortcuts
 *  - Cancellation-safe `sf.stop()` interruption (never destroys native process on scrub)
 */
object NativeStockfishEngine {
    private val mutex = Mutex()
    private var engineRef: StockfishEngine? = null
    @Volatile
    private var activeSearchRef: StockfishEngine? = null
    @Volatile
    private var adpfController: AdpfHintSessionController? = null
    @Volatile
    private var appContextRef: Context? = null

    private var lastThreads = -1
    private var lastHashMb = -1
    private var lastMultiPv = -1
    private var unavailableReason: String? = null

    private val _telemetry = MutableStateFlow(StockfishRuntimeTelemetry())
    val telemetry: StateFlow<StockfishRuntimeTelemetry> = _telemetry.asStateFlow()

    // Cached once on first SearchInfo instance to read optional UCI `hashfull` / `nps` with zero per-call overhead
    @Volatile
    private var searchInfoAccessorsResolved = false
    private var hashFullMethod: Method? = null
    private var npsMethod: Method? = null

    private const val BENCHMARK_FEN =
        "r1bq1rk1/pp2bppp/2n1pn2/2pp4/3P4/2PBPN2/PP1N1PPP/R1BQ1RK1 w - - 4 8"

    fun attachContext(context: Context) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        if (adpfController == null) {
            adpfController = AdpfHintSessionController(appCtx)
        }
    }

    fun isSupportedOnDevice(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    /** Interrupts any currently running interactive search immediately for responsive move scrubbing. */
    fun requestStop() {
        runCatching { activeSearchRef?.stop() }
    }

    /** Releases ADPF session and optionally trims Stockfish Hash when OS signals severe memory pressure. */
    fun onTrimMemory(severe: Boolean) {
        adpfController?.close()
        if (severe && activeSearchRef == null && mutex.tryLock()) {
            try {
                resetEngineLocked()
                _telemetry.value = _telemetry.value.copy(isActive = false, lastHashFullPermill = 0)
            } finally {
                mutex.unlock()
            }
        }
    }

    /** Foreground single-position analysis uses performance cores cleanly without saturating UI thread. */
    fun recommendedForegroundThreads(userThreads: Int): Int {
        val simd = CpuSimdDetector.detect()
        val maxSafe = simd.performanceCoreCount.coerceAtLeast(2).coerceAtMost(simd.coreCount)
        return userThreads.coerceIn(1, maxSafe.coerceAtMost(6))
    }

    /**
     * Optimal batch thread count strictly enforcing `parallelGames * threads <= physicalCores`
     * so multi-game analysis never oversubscribes CPU cores.
     */
    fun recommendedBatchThreads(userThreads: Int, parallelGames: Int = 1): Int {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val perWorkerCap = (cores / parallelGames.coerceAtLeast(1)).coerceAtLeast(1)
        val auto = if (parallelGames <= 1) (cores - 1).coerceIn(2, 4) else perWorkerCap.coerceIn(1, 3)
        return maxOf(userThreads.coerceIn(1, perWorkerCap), auto).coerceAtMost(perWorkerCap)
    }

    /** Computes highest safe Stockfish Hash MB from live `ActivityManager.MemoryInfo` when context is attached. */
    fun resolveSafeHashMb(requestedHashMb: Int): AdaptiveBudgetAllocator.MemoryHashPlan {
        val ctx = appContextRef
        return if (ctx != null) {
            AdaptiveBudgetAllocator.computeDynamicHashMb(ctx, requestedHashMb)
        } else {
            val safe = requestedHashMb.coerceIn(16, 128)
            AdaptiveBudgetAllocator.MemoryHashPlan(
                safeHashMb = safe,
                availMemMb = 0L,
                totalMemMb = 0L,
                isLowMemory = false,
                headroomSummaryTr = "${safe} MB"
            )
        }
    }

    fun statusSummary(): String = when {
        !isSupportedOnDevice() -> "Android 8.0+ gerektirir (yerel motor kullanılamıyor)"
        unavailableReason != null -> "Motor başlatılamadı: $unavailableReason"
        engineRef?.isClosed == false -> "Aktif • Saf CPU (ARM64 NNUE)"
        else -> "Uygulamaya Gömülü • Saf CPU Hazır"
    }

    /**
     * Runs a genuine ~2.2-second multi-core Stockfish CPU benchmark on a rich tactical middlegame
     * position to measure real NPS, depth, Hash occupancy, and ADPF status for the Hardware Card.
     */
    suspend fun runCpuBenchmark(
        requestedThreads: Int,
        requestedHashMb: Int,
        durationMs: Long = 2_100L
    ): CpuBenchmarkResult = withContext(Dispatchers.Default) {
        val simd = CpuSimdDetector.detect()
        val safeThreads = recommendedForegroundThreads(requestedThreads)
        val hashPlan = resolveSafeHashMb(requestedHashMb)
        val startNs = System.nanoTime()

        val res = evaluatePosition(
            fen = BENCHMARK_FEN,
            depth = 22,
            multiPv = 1,
            threads = safeThreads,
            hashMb = hashPlan.safeHashMb,
            moveTimeMs = durationMs.coerceIn(800L, 3_000L),
            nodes = null,
            onlyTopMoveSan = true,
            isBackgroundBatch = false
        )
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        val snap = _telemetry.value
        val totalNodes = (res.knodes.toLong() * 1000L).coerceAtLeast(1L)
        val computedNps = if (snap.lastNps > 0L) snap.lastNps else (totalNodes * 1000L) / elapsedMs
        val isNative = res.sourceLabel.contains("Stockfish", ignoreCase = true)

        CpuBenchmarkResult(
            measuredNps = computedNps,
            reachedDepth = res.depth,
            totalNodes = totalNodes,
            hashMb = hashPlan.safeHashMb,
            hashFullPermill = snap.lastHashFullPermill,
            threadsUsed = safeThreads,
            elapsedMs = elapsedMs,
            simdTag = simd.recommendedProfileTag,
            adpfActive = adpfController?.isSupported == true,
            isNativeStockfish = isNative
        )
    }

    /**
     * Evaluates a FEN position using bundled native Stockfish 18 Lite NNUE.
     * Supports depth-bounded, time-bounded, OR Lichess `fishnet`-style node-bounded search (`nodes`).
     * Optional `onProgress` emits throttled live intermediate results (depth >= 8) so interactive
     * EvalBar & PV lines update smoothly without waiting for full depth.
     */
    suspend fun evaluatePosition(
        fen: String,
        depth: Int = 14,
        multiPv: Int = 3,
        threads: Int = 2,
        hashMb: Int = 32,
        moveTimeMs: Long? = null,
        nodes: Long? = null,
        onlyTopMoveSan: Boolean = false,
        preParsedState: BoardState? = null,
        preComputedLegalMoves: List<ChessMove>? = null,
        isBackgroundBatch: Boolean = false,
        onProgress: ((CloudEvalResult) -> Unit)? = null
    ): CloudEvalResult = withContext(Dispatchers.Default) {
        val state = preParsedState ?: runCatching { ChessRulesEngine.parseFen(fen) }.getOrNull()
            ?: return@withContext EngineFallbackHelper.unavailableResult(fen)
        val legalMoves = preComputedLegalMoves ?: ChessRulesEngine.generateLegalMoves(state)

        // Instant 0ms exact terminal / FIDE draw scoring — never wastes engine time
        EngineFallbackHelper.terminalOrDrawResultOrNull(fen, state, legalMoves)?.let {
            return@withContext it
        }

        if (!isSupportedOnDevice()) {
            return@withContext EngineFallbackHelper.unavailableResult(fen)
        }

        val safeDepth = depth.coerceIn(6, 24)
        val safeMultiPv = multiPv.coerceIn(1, legalMoves.size.coerceAtMost(3))
        val maxCores = Runtime.getRuntime().availableProcessors().coerceIn(1, 6)
        val safeThreads = threads.coerceIn(1, maxCores)
        val hashPlan = resolveSafeHashMb(hashMb)
        val safeHash = hashPlan.safeHashMb
        val rawNodes = nodes?.coerceIn(2_000L, 4_000_000L)
        // Forced single legal move only needs score evaluation, never move selection -> cap batch nodes to 8k
        val safeNodes = if (rawNodes != null && legalMoves.size == 1) minOf(rawNodes, 8_000L) else rawNodes

        mutex.withLock {
            var currentSf: StockfishEngine? = null
            val searchStartNs = System.nanoTime()
            try {
                val sf = ensureEngineLocked()
                currentSf = sf
                if (lastThreads != safeThreads) {
                    sf.setOption("Threads", safeThreads.toString())
                    lastThreads = safeThreads
                }
                if (lastHashMb != safeHash) {
                    sf.setOption("Hash", safeHash.toString())
                    lastHashMb = safeHash
                }
                if (lastMultiPv != safeMultiPv) {
                    sf.setOption("MultiPV", safeMultiPv.toString())
                    lastMultiPv = safeMultiPv
                }

                // Inform Android 12+ ADPF scheduler of active foreground vs power-efficient batch search
                val targetWorkNs = if (isBackgroundBatch) 33_000_000L else 12_000_000L
                adpfController?.ensureSession(
                    targetWorkDurationNs = targetWorkNs,
                    preferPowerEfficiency = isBackgroundBatch
                )

                sf.setPosition(fen, emptyList())

                val isBlackToMove = state.sideToMove == PieceColor.BLACK
                val sourceLabel = "Stockfish 18 Lite (CPU)"
                val legalByUci = HashMap<String, ChessMove>(legalMoves.size * 2)
                for (m in legalMoves) legalByUci[m.toUci()] = m

                val latestByPv = HashMap<Int, SearchInfo>(safeMultiPv * 2 + 2)
                val depthByPv = HashMap<Int, Int>(safeMultiPv * 2 + 2)
                val defaultBudgetMs = when {
                    safeNodes != null -> 2_400L
                    safeDepth > 18 -> 18_000L
                    else -> 5_500L
                }
                val timeoutMs = ((moveTimeMs ?: defaultBudgetMs) + 2_500L).coerceAtMost(22_000L)

                var lastProgressEmitNs = 0L
                var lastProgressDepth = 0
                var observedHashFull = _telemetry.value.lastHashFullPermill
                var observedNps = 0L
                var observedNodes = 0L

                fun recordInfo(info: SearchInfo) {
                    if (!isBackgroundBatch) {
                        extractTelemetryFromInfo(info)?.let { (hf, nps) ->
                            if (hf >= 0) observedHashFull = hf
                            if (nps > 0L) observedNps = nps
                        }
                    }
                    val infoNodes = info.nodes ?: 0L
                    if (infoNodes > observedNodes) observedNodes = infoNodes

                    val pvIdx = info.multiPV ?: 1
                    val infoDepth = info.depth ?: 0
                    if (info.pv.isEmpty() || info.score == null || infoDepth <= 0) return
                    val prevDepth = depthByPv[pvIdx] ?: -1
                    // Strict depth-monotonic guard: never let a shallower line overwrite deeper analysis
                    if (infoDepth >= prevDepth) {
                        depthByPv[pvIdx] = infoDepth
                        latestByPv[pvIdx] = info
                    }

                    // Throttled live depth streaming for interactive analysis (depth >= 8, every >= 160ms)
                    if (onProgress != null && pvIdx == 1 && infoDepth >= 8 && infoDepth < safeDepth) {
                        val nowNs = System.nanoTime()
                        if (infoDepth >= lastProgressDepth + 2 || (nowNs - lastProgressEmitNs) >= 160_000_000L) {
                            val snapLines = buildEngineLines(
                                state = state,
                                latestByPv = latestByPv,
                                depthByPv = depthByPv,
                                legalByUci = legalByUci,
                                safeMultiPv = safeMultiPv,
                                isBlackToMove = isBlackToMove,
                                sourceLabel = sourceLabel,
                                onlyTopMoveSan = false,
                                maxPlies = 6
                            )
                            if (snapLines.isNotEmpty()) {
                                lastProgressEmitNs = nowNs
                                lastProgressDepth = infoDepth
                                var maxKn = 0
                                for (idx in snapLines.indices) {
                                    val kn = snapLines[idx].evaluation.knodes
                                    if (kn > maxKn) maxKn = kn
                                }
                                onProgress(
                                    CloudEvalResult(
                                        fen = fen,
                                        depth = infoDepth,
                                        knodes = maxKn,
                                        lines = snapLines,
                                        sourceLabel = sourceLabel
                                    )
                                )
                            }
                        }
                    }
                }

                activeSearchRef = sf
                val result = try {
                    withTimeoutOrNull(timeoutMs) {
                        sf.search(
                            depth = if (safeNodes != null || moveTimeMs != null) null else safeDepth,
                            moveTime = if (safeNodes != null) null else moveTimeMs,
                            nodes = safeNodes,
                            onInfo = { info -> recordInfo(info) }
                        )
                    }
                } finally {
                    activeSearchRef = null
                    val actualWorkNs = System.nanoTime() - searchStartNs
                    adpfController?.reportActualWorkDuration(
                        actualDurationNs = actualWorkNs,
                        targetWorkDurationNs = targetWorkNs,
                        preferPowerEfficiency = isBackgroundBatch
                    )
                }

                val timedOut = result == null
                if (timedOut) {
                    runCatching { sf.stop() }
                    resetEngineLocked()
                } else if (observedNodes == 0L && latestByPv.isEmpty()) {
                    // Fallback only if library did not stream lines through onInfo
                    result.info.forEach { info -> recordInfo(info) }
                }

                val elapsedMs = ((System.nanoTime() - searchStartNs) / 1_000_000L).coerceAtLeast(1L)
                val finalNps = if (observedNps > 0L) observedNps else (observedNodes * 1000L) / elapsedMs
                val topDepth = depthByPv[1] ?: 0
                _telemetry.value = StockfishRuntimeTelemetry(
                    isActive = !timedOut,
                    activeThreads = safeThreads,
                    activeHashMb = safeHash,
                    lastHashFullPermill = observedHashFull.coerceIn(0, 1000),
                    lastNps = finalNps,
                    lastDepth = topDepth,
                    availRamMb = hashPlan.availMemMb
                )

                val reportedBestMove = result?.bestMove?.takeIf { it.length >= 4 && it != "(none)" }
                val builtLines = buildEngineLines(
                    state = state,
                    latestByPv = latestByPv,
                    depthByPv = depthByPv,
                    legalByUci = legalByUci,
                    safeMultiPv = safeMultiPv,
                    isBlackToMove = isBlackToMove,
                    sourceLabel = sourceLabel,
                    onlyTopMoveSan = onlyTopMoveSan,
                    maxPlies = if (onlyTopMoveSan) 4 else 8
                )

                // Cross-verify PV1 against Stockfish's authoritative `bestmove`
                val pv1MatchesBest = builtLines.firstOrNull()?.uciMoves?.firstOrNull() == reportedBestMove
                val verifiedLines = if (
                    reportedBestMove != null &&
                    reportedBestMove in legalByUci &&
                    builtLines.isNotEmpty() &&
                    !pv1MatchesBest
                ) {
                    val existingBestLine = builtLines.firstOrNull { it.uciMoves.firstOrNull() == reportedBestMove }
                    if (existingBestLine != null) {
                        val reordered = ArrayList<EngineLine>(builtLines.size)
                        reordered.add(existingBestLine.copy(pvRank = 1, styleTag = "En İyi (SF18)"))
                        var rank = 2
                        for (line in builtLines) {
                            if (line !== existingBestLine) {
                                reordered.add(line.copy(pvRank = rank, styleTag = "$rank. Seçenek"))
                                rank++
                            }
                        }
                        reordered
                    } else {
                        val bestLegal = legalByUci[reportedBestMove] ?: return@withLock EngineFallbackHelper.unavailableResult(fen)
                        val san = listOf(ChessRulesEngine.toSan(state, bestLegal))
                        val evalFallback = builtLines.first().evaluation
                        val reordered = ArrayList<EngineLine>(builtLines.size)
                        reordered.add(
                            EngineLine(
                                pvRank = 1,
                                uciMoves = listOf(reportedBestMove),
                                sanMoves = san,
                                evaluation = evalFallback,
                                styleTag = "En İyi (SF18)"
                            )
                        )
                        for (i in 1 until builtLines.size) {
                            reordered.add(builtLines[i].copy(pvRank = i + 1, styleTag = "${i + 1}. Seçenek"))
                        }
                        reordered
                    }
                } else {
                    builtLines
                }

                if (verifiedLines.isNotEmpty()) {
                    var maxDepth = 1
                    var maxKnodes = 0
                    for (idx in verifiedLines.indices) {
                        val ev = verifiedLines[idx].evaluation
                        if (ev.depth > maxDepth) maxDepth = ev.depth
                        if (ev.knodes > maxKnodes) maxKnodes = ev.knodes
                    }
                    CloudEvalResult(
                        fen = fen,
                        depth = maxDepth,
                        knodes = maxKnodes,
                        lines = verifiedLines,
                        sourceLabel = sourceLabel
                    )
                } else if (reportedBestMove != null && legalByUci[reportedBestMove] != null) {
                    val bestLegal = legalByUci[reportedBestMove]
                    val san = if (bestLegal != null) listOf(ChessRulesEngine.toSan(state, bestLegal)) else emptyList()
                    val eval = Evaluation(cp = 0, mate = null, depth = safeDepth, sourceLabel = sourceLabel)
                    CloudEvalResult(
                        fen = fen,
                        depth = safeDepth,
                        knodes = 0,
                        lines = listOf(EngineLine(1, listOf(reportedBestMove), san, eval, "SF18")),
                        sourceLabel = sourceLabel
                    )
                } else {
                    EngineFallbackHelper.unavailableResult(fen)
                }
            } catch (ce: CancellationException) {
                // Stop Stockfish cleanly WITHOUT destroying the native process so next move is instant!
                activeSearchRef = null
                runCatching { currentSf?.stop() }
                throw ce
            } catch (err: Throwable) {
                activeSearchRef = null
                unavailableReason = err.localizedMessage?.take(60)
                resetEngineLocked()
                EngineFallbackHelper.unavailableResult(fen)
            }
        }
    }

    private fun extractTelemetryFromInfo(info: SearchInfo): Pair<Int, Long>? {
        if (!searchInfoAccessorsResolved) {
            searchInfoAccessorsResolved = true
            val cls = info.javaClass
            hashFullMethod = listOf("getHashfull", "getHashFull").firstNotNullOfOrNull { name ->
                runCatching { cls.getMethod(name) }.getOrNull()
            }
            npsMethod = listOf("getNps").firstNotNullOfOrNull { name ->
                runCatching { cls.getMethod(name) }.getOrNull()
            }
        }
        val hf = runCatching { (hashFullMethod?.invoke(info) as? Number)?.toInt() }.getOrNull() ?: -1
        val nps = runCatching { (npsMethod?.invoke(info) as? Number)?.toLong() }.getOrNull() ?: 0L
        return if (hf >= 0 || nps > 0L) hf to nps else null
    }

    private fun buildEngineLines(
        state: BoardState,
        latestByPv: Map<Int, SearchInfo>,
        depthByPv: Map<Int, Int>,
        legalByUci: Map<String, ChessMove>,
        safeMultiPv: Int,
        isBlackToMove: Boolean,
        sourceLabel: String,
        onlyTopMoveSan: Boolean,
        maxPlies: Int
    ): List<EngineLine> {
        val maxPv1Depth = depthByPv[1] ?: 0
        val out = ArrayList<EngineLine>(safeMultiPv)
        // Zero-sort fast path for PV 1..safeMultiPv (avoids entries.sortedBy allocation on every batch ply!)
        for (pvKey in 1..safeMultiPv) {
            val info = latestByPv[pvKey] ?: continue
            val infoDepth = info.depth ?: 0
            if (pvKey > 1 && maxPv1Depth >= 4 && infoDepth < maxPv1Depth - 2) continue

            val pvUci = if (info.pv.size <= maxPlies) info.pv else info.pv.subList(0, maxPlies)
            val firstUci = pvUci.firstOrNull() ?: continue
            val firstLegal = legalByUci[firstUci] ?: continue

            val sanList = if (onlyTopMoveSan) {
                listOf(ChessRulesEngine.toSan(state, firstLegal))
            } else {
                uciToSanList(state, pvUci, firstLegal)
            }
            if (sanList.isEmpty()) continue

            val (whiteCp, whiteMate) = normalizeScoreToWhite(info.score, isBlackToMove)
            val eval = Evaluation(
                cp = whiteCp,
                mate = whiteMate,
                depth = infoDepth.coerceAtLeast(1),
                knodes = ((info.nodes ?: 0L) / 1000L).toInt(),
                sourceLabel = sourceLabel
            )
            val rank = out.size + 1
            val tag = when (rank) {
                1 -> "En İyi (SF18)"
                2 -> "2. Seçenek"
                else -> "3. Seçenek"
            }
            out.add(
                EngineLine(
                    pvRank = rank,
                    uciMoves = pvUci,
                    sanMoves = sanList,
                    evaluation = eval,
                    styleTag = tag
                )
            )
        }
        return out
    }

    private suspend fun ensureEngineLocked(): StockfishEngine {
        val current = engineRef
        if (current != null && !current.isClosed) return current
        val created = getStockfish()
        engineRef = created
        lastThreads = -1
        lastHashMb = -1
        lastMultiPv = -1
        unavailableReason = null
        return created
    }

    private fun resetEngineLocked() {
        runCatching { engineRef?.close() }
        engineRef = null
        lastThreads = -1
        lastHashMb = -1
        lastMultiPv = -1
    }

    private fun normalizeScoreToWhite(score: Score?, isBlackToMove: Boolean): Pair<Int?, Int?> {
        return when (score) {
            is Score.Cp -> {
                val cp = if (isBlackToMove) -score.centipawns else score.centipawns
                cp to null
            }
            is Score.Mate -> {
                val m = if (isBlackToMove) -score.moves else score.moves
                null to m
            }
            null -> 0 to null
        }
    }

    private fun uciToSanList(
        startState: BoardState,
        uciMoves: List<String>,
        firstLegal: ChessMove
    ): List<String> {
        val out = ArrayList<String>(uciMoves.size)
        var st = startState
        for (idx in uciMoves.indices) {
            val legal = if (idx == 0) {
                firstLegal
            } else {
                val move = ChessMove.fromUci(uciMoves[idx]) ?: break
                // Single-square legal movegen + unchecked apply (~16x faster than full-board movegen!)
                ChessRulesEngine.generateLegalMoves(st, move.from).firstOrNull {
                    it.to == move.to && it.promotion == move.promotion
                } ?: break
            }
            out.add(ChessRulesEngine.toSan(st, legal))
            st = ChessRulesEngine.applyMoveUnchecked(st, legal)
        }
        return out
    }
}
