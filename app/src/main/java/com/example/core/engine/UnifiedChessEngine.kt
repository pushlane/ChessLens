package com.example.core.engine

import com.example.core.chess.BoardState
import com.example.core.chess.ChessMove
import com.example.core.chess.CloudEvalResult
import com.example.core.chess.PieceColor
import com.example.core.chess.STARTING_FEN
import com.example.core.chess.normalizeFen4

/**
 * Single clean engine router honoring the user's Cloud vs Local settings:
 *  - Cloud: Free official Lichess Cloud Eval + 7-Piece Endgame Tablebase
 *  - Local: Bundled Stockfish 18+ Lite NNUE, Maia-3 ONNX, Leela Chess Zero ONNX,
 *           or Device-imported Custom ONNX.
 *  - Hierarchical L1 RAM (4,096) + L2 Room Disk (15,000) Strength-Aware FEN4 Cache
 *  - In-flight FEN4 coalescing via `MultiGameAnalysisPool` + `ThermalEngineGovernor` throttling
 *  - Independent Referee Cross-Check (Tablebase -> Lichess Cloud -> ONNX Maia-3/Lc0)
 */
class UnifiedChessEngine(
    private val modelManager: ChessModelManager,
    private val fetchLichessCloud: suspend (fen: String, multiPv: Int) -> CloudEvalResult?,
    private val diskCacheLookup: (suspend (fen: String, minMultiPv: Int) -> CloudEvalResult?)? = null,
    private val diskCacheStore: (suspend (result: CloudEvalResult) -> Unit)? = null,
    private val thermalSnapshotProvider: (() -> ThermalEngineSnapshot)? = null,
    private val tablebaseLookup: (suspend (fen: String, allowNetwork: Boolean) -> CloudEvalResult?)? = null
) {
    private data class CachedEvalEntry(
        val strengthRank: Int,
        val result: CloudEvalResult
    )

    private val cacheLock = Any()
    private val evalCache = object : LinkedHashMap<String, CachedEvalEntry>(2048, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedEvalEntry>?): Boolean =
            size > 16_384
    }

    fun clearCache() {
        synchronized(cacheLock) { evalCache.clear() }
    }

    fun stopActiveSearch() {
        NativeStockfishEngine.requestStop()
    }

    private fun buildCacheKey(
        fen: String,
        settings: EngineSettings,
        isCloudPreferred: Boolean
    ): String {
        val norm = normalizeFen4(fen)
        val engineBucket = if (isCloudPreferred) "cloud_auto" else "loc_${settings.localEngine.ordinal}"
        return "$norm|$engineBucket|m${settings.safeMaiaElo}"
    }

    private fun lookupCache(
        key: String,
        minStrengthRank: Int,
        minMultiPv: Int
    ): CloudEvalResult? {
        val entry = synchronized(cacheLock) { evalCache[key] } ?: return null
        if (entry.strengthRank < minStrengthRank) return null
        val lines = entry.result.lines
        if (lines.isEmpty()) return null
        // Allow reuse if cached result has enough PV lines (or terminal/single-move 1 line)
        if (lines.size < minMultiPv && entry.result.depth < 90) return null
        return if (lines.size > minMultiPv) {
            entry.result.copy(lines = lines.take(minMultiPv))
        } else {
            entry.result
        }
    }

    private fun storeCache(
        key: String,
        strengthRank: Int,
        result: CloudEvalResult
    ) {
        if (result.lines.isEmpty()) return
        synchronized(cacheLock) {
            val prev = evalCache[key]
            val shouldReplace = prev == null ||
                strengthRank > prev.strengthRank ||
                (strengthRank == prev.strengthRank && result.lines.size >= prev.result.lines.size)
            if (shouldReplace) {
                evalCache[key] = CachedEvalEntry(strengthRank, result)
            }
        }
    }

    private fun strengthForNodes(nodes: Long): Int = (nodes / 1000L).toInt().coerceIn(4, 95)
    private fun strengthForDepth(depth: Int): Int = 100 + depth.coerceIn(6, 24) * 10

    private fun activeThermalSnapshot(): ThermalEngineSnapshot =
        thermalSnapshotProvider?.invoke() ?: ThermalEngineSnapshot()

    private suspend fun lookupDiskIfStrongEnough(
        fen: String,
        cacheKey: String,
        minRank: Int,
        minMultiPv: Int
    ): CloudEvalResult? {
        val disk = diskCacheLookup?.invoke(fen, minMultiPv) ?: return null
        val diskRank = when {
            disk.sourceLabel.contains("Tablebase", ignoreCase = true) -> 900
            disk.sourceLabel.contains("Cloud", ignoreCase = true) -> 500
            disk.depth >= 12 -> strengthForDepth(disk.depth)
            else -> strengthForNodes((disk.knodes.toLong() * 1000L).coerceAtLeast(16_000L))
        }
        storeCache(cacheKey, diskRank, disk)
        return if (diskRank >= minRank && (disk.lines.size >= minMultiPv || disk.depth >= 90)) {
            if (disk.lines.size > minMultiPv) disk.copy(lines = disk.lines.take(minMultiPv)) else disk
        } else null
    }

    private suspend fun persistDiskAsync(result: CloudEvalResult) {
        if (result.lines.isNotEmpty()) {
            diskCacheStore?.invoke(result)
        }
    }

    /** #4: 0ms Tablebase shortcut for <= 7-piece endgames when enabled. */
    suspend fun lookupTablebaseIfApplicable(
        fen: String,
        settings: EngineSettings,
        allowNetwork: Boolean
    ): CloudEvalResult? {
        if (!settings.tablebaseEnabled) return null
        if (SyzygyTablebaseManager.countPiecesInFen(fen) !in 2..7) return null
        return tablebaseLookup?.invoke(fen, allowNetwork)?.takeIf { it.lines.isNotEmpty() }
    }

    /** #8: Independent referee verification (Tablebase -> Cloud -> ONNX Maia-3/Lc0). */
    suspend fun crossCheckReferee(
        parentFen: String,
        childFen: String,
        playedUci: String,
        mover: PieceColor,
        primaryWinDrop: Double,
        settings: EngineSettings,
        allowNetwork: Boolean
    ): MultiGameAnalysisPool.RefereeVerdict {
        if (!settings.refereeCrossCheckEnabled) {
            return MultiGameAnalysisPool.RefereeVerdict(true, "", null, null)
        }
        return MultiGameAnalysisPool.crossCheckWithReferee(
            parentFen = parentFen,
            childFen = childFen,
            playedUci = playedUci,
            mover = mover,
            primaryWinDrop = primaryWinDrop,
            lookupReferee = { fen ->
                // 1) Exact 7-piece tablebase first
                lookupTablebaseIfApplicable(fen, settings, allowNetwork)?.let { return@crossCheckWithReferee it }
                // 2) Lichess Cloud Eval (only when network allowed or cached locally)
                if (allowNetwork) {
                    evaluateCloud(fen, multiPv = 2)?.let { return@crossCheckWithReferee it }
                } else {
                    diskCacheLookup?.invoke(fen, 1)
                        ?.takeIf { it.sourceLabel.contains("Cloud", ignoreCase = true) || it.sourceLabel.contains("Tablebase", ignoreCase = true) }
                        ?.let { return@crossCheckWithReferee it }
                }
                // 3) Installed secondary ONNX neural engine (Maia-3 / Lc0) when primary is Stockfish
                if (settings.localEngine == LocalEngineType.STOCKFISH_NATIVE) {
                    val altModel = modelManager.installedModels.value.firstOrNull {
                        it.engineFamily == LocalEngineType.LC0_ONNX || it.engineFamily == LocalEngineType.MAIA3_ONNX
                    }
                    if (altModel != null) {
                        return@crossCheckWithReferee runCatching {
                            OnnxChessEngine.evaluatePosition(
                                fen = fen,
                                model = altModel,
                                multiPv = 2,
                                threads = activeThermalSnapshot().effectiveThreads(2),
                                maiaElo = settings.safeMaiaElo
                            )
                        }.getOrNull()
                    }
                }
                null
            }
        )
    }

    suspend fun evaluateInteractive(
        fen: String,
        settings: EngineSettings,
        onProgress: ((CloudEvalResult) -> Unit)? = null
    ): CloudEvalResult {
        val multiPv = settings.safeMultiPv
        val cloudPref = settings.executionMode != EngineExecutionMode.LOCAL_ONLY
        val cacheKey = buildCacheKey(fen, settings, isCloudPreferred = cloudPref)
        val minRank = strengthForDepth(settings.safeDepth)
        lookupCache(cacheKey, minRank, multiPv)?.let { return it }

        // Check exact 7-piece Tablebase first when online/auto
        lookupTablebaseIfApplicable(
            fen = fen,
            settings = settings,
            allowNetwork = settings.executionMode != EngineExecutionMode.LOCAL_ONLY
        )?.let { tb ->
            storeCache(cacheKey, 900, tb)
            persistDiskAsync(tb)
            return tb
        }

        // L2 Room disk cache check
        lookupDiskIfStrongEnough(fen, cacheKey, minRank, multiPv)?.let { return it }

        val thermal = activeThermalSnapshot()
        val tunedSettings = settings.copy(threads = thermal.effectiveThreads(settings.safeThreads))

        val result = when (settings.executionMode) {
            EngineExecutionMode.CLOUD_ONLY -> {
                evaluateCloud(fen, multiPv)
                    ?: evaluateLocal(fen, tunedSettings, multiPv, batchFast = false, onProgress = onProgress).let { res ->
                        res.copy(sourceLabel = "${res.sourceLabel} (Çevrimdışı Yedek)")
                    }
            }
            EngineExecutionMode.AUTO -> {
                evaluateCloud(fen, multiPv)
                    ?: evaluateLocal(fen, tunedSettings, multiPv, batchFast = false, onProgress = onProgress)
            }
            EngineExecutionMode.LOCAL_ONLY -> {
                evaluateLocal(fen, tunedSettings, multiPv, batchFast = false, onProgress = onProgress)
            }
        }

        val rank = if (result.sourceLabel.contains("Cloud", ignoreCase = true)) 500 else minRank
        storeCache(cacheKey, rank, result)
        persistDiskAsync(result)
        return result
    }

    /**
     * Lichess `fishnet`-style fast node-bounded evaluation for 100-game batch scans.
     * Automatically reuses deeper cached results (interactive / confirm90k / cloud) via
     * hierarchical cache lookup!
     */
    suspend fun evaluateBatchFast(
        fen: String,
        settings: EngineSettings,
        nodes: Long = 15_000L,
        multiPv: Int = 1,
        preParsedState: BoardState? = null,
        preComputedLegalMoves: List<ChessMove>? = null,
        preferStockfishForBatch: Boolean = true,
        skipDiskLookup: Boolean = false
    ): CloudEvalResult {
        val effectiveEngineType = if (preferStockfishForBatch) LocalEngineType.STOCKFISH_NATIVE else settings.localEngine
        val effectiveSettings = if (preferStockfishForBatch && settings.localEngine != LocalEngineType.STOCKFISH_NATIVE) {
            settings.copy(localEngine = LocalEngineType.STOCKFISH_NATIVE)
        } else {
            settings
        }
        val cacheKey = buildCacheKey(fen, effectiveSettings, isCloudPreferred = false)
        val reqRank = strengthForNodes(nodes)
        lookupCache(cacheKey, reqRank, multiPv)?.let { return it }
        if (!skipDiskLookup) {
            lookupDiskIfStrongEnough(fen, cacheKey, reqRank, multiPv)?.let { return it }
        }

        val thermal = activeThermalSnapshot()
        val topology = MultiGameAnalysisPool.computeSafeBatchThreadPlan(
            physicalCores = CpuSimdDetector.detect().coreCount,
            requestedParallelGames = effectiveSettings.safeMaxParallelGames,
            requestedThreadsPerEngine = effectiveSettings.safeThreads,
            thermal = thermal,
            singleInstanceEngine = effectiveEngineType == LocalEngineType.STOCKFISH_NATIVE
        )
        val effectiveThreads = topology.threadsPerEngine
        val effectiveNodes = thermal.effectiveNodes(nodes)
        val batchHashMb = effectiveSettings.safeHashMb.coerceIn(64, 128)

        return MultiGameAnalysisPool.evaluateCoalesced(
            fen = fen,
            cacheSuffix = "b_n${effectiveNodes}_pv${multiPv}_e${effectiveEngineType.ordinal}"
        ) {
            lookupCache(cacheKey, reqRank, multiPv)?.let { return@evaluateCoalesced it }
            val result = when (effectiveEngineType) {
                LocalEngineType.MAIA3_ONNX,
                LocalEngineType.LC0_ONNX,
                LocalEngineType.CUSTOM_ONNX -> {
                    val model = modelManager.findBestModelForFamily(effectiveEngineType, effectiveSettings.activeModelId)
                    if (model != null) {
                        OnnxChessEngine.evaluatePosition(
                            fen = fen,
                            model = model,
                            multiPv = multiPv,
                            threads = effectiveThreads,
                            maiaElo = effectiveSettings.safeMaiaElo
                        )
                    } else {
                        NativeStockfishEngine.evaluatePosition(
                            fen = fen,
                            depth = 12,
                            multiPv = multiPv,
                            threads = effectiveThreads,
                            hashMb = batchHashMb,
                            nodes = effectiveNodes,
                            onlyTopMoveSan = true,
                            preParsedState = preParsedState,
                            preComputedLegalMoves = preComputedLegalMoves,
                            isBackgroundBatch = true
                        )
                    }
                }
                LocalEngineType.STOCKFISH_NATIVE -> {
                    NativeStockfishEngine.evaluatePosition(
                        fen = fen,
                        depth = 12,
                        multiPv = multiPv,
                        threads = effectiveThreads,
                        hashMb = batchHashMb,
                        nodes = effectiveNodes,
                        onlyTopMoveSan = true,
                        preParsedState = preParsedState,
                        preComputedLegalMoves = preComputedLegalMoves,
                        isBackgroundBatch = true
                    )
                }
            }

            storeCache(cacheKey, reqRank, result)
            if (effectiveNodes >= 15_000L) {
                persistDiskAsync(result)
            }
            result
        }
    }

    /**
     * Module 1 Pass-2 Surgical Confirmation (`MultiPV = 3`, adaptive depth 16–20, thermal-capped nodes).
     * Backward-compatible with existing `multiPv = 2` callers while defaulting surgical passes to `MultiPV = 3`.
     */
    suspend fun evaluateMistakeConfirm(
        fen: String,
        settings: EngineSettings,
        multiPv: Int = 3,
        preParsedState: BoardState? = null,
        preComputedLegalMoves: List<ChessMove>? = null,
        confirmNodes: Long = 135_000L,
        targetDepth: Int? = null,
        preferStockfishForBatch: Boolean = true
    ): CloudEvalResult {
        val effectiveEngineType = if (preferStockfishForBatch) LocalEngineType.STOCKFISH_NATIVE else settings.localEngine
        val effectiveSettings = if (preferStockfishForBatch && settings.localEngine != LocalEngineType.STOCKFISH_NATIVE) {
            settings.copy(localEngine = LocalEngineType.STOCKFISH_NATIVE)
        } else {
            settings
        }
        val cacheKey = buildCacheKey(fen, effectiveSettings, isCloudPreferred = false)
        val thermal = activeThermalSnapshot()
        val effectiveDepth = (targetDepth ?: thermal.effectivePass2Depth(16, 20)).coerceIn(14, 20)
        val confirmRank = strengthForNodes(confirmNodes)
        lookupCache(cacheKey, confirmRank, multiPv)?.let { return it }
        lookupDiskIfStrongEnough(fen, cacheKey, confirmRank, multiPv)?.let { return it }

        val topology = MultiGameAnalysisPool.computeSafeBatchThreadPlan(
            physicalCores = CpuSimdDetector.detect().coreCount,
            requestedParallelGames = effectiveSettings.safeMaxParallelGames,
            requestedThreadsPerEngine = effectiveSettings.safeThreads,
            thermal = thermal,
            singleInstanceEngine = effectiveEngineType == LocalEngineType.STOCKFISH_NATIVE
        )
        val effectiveThreads = topology.threadsPerEngine
        val effectiveNodes = thermal.effectiveNodes(confirmNodes)
        val batchHashMb = effectiveSettings.safeHashMb.coerceIn(64, 128)

        return MultiGameAnalysisPool.evaluateCoalesced(
            fen = fen,
            cacheSuffix = "c_d${effectiveDepth}_n${effectiveNodes}_pv${multiPv}_e${effectiveEngineType.ordinal}"
        ) {
            val result = when (effectiveEngineType) {
                LocalEngineType.MAIA3_ONNX,
                LocalEngineType.LC0_ONNX,
                LocalEngineType.CUSTOM_ONNX -> {
                    val model = modelManager.findBestModelForFamily(effectiveEngineType, effectiveSettings.activeModelId)
                    if (model != null) {
                        OnnxChessEngine.evaluatePosition(
                            fen = fen,
                            model = model,
                            multiPv = multiPv,
                            threads = effectiveThreads,
                            maiaElo = effectiveSettings.safeMaiaElo
                        )
                    } else {
                        NativeStockfishEngine.evaluatePosition(
                            fen = fen,
                            depth = effectiveDepth,
                            multiPv = multiPv,
                            threads = effectiveThreads,
                            hashMb = batchHashMb,
                            nodes = effectiveNodes,
                            onlyTopMoveSan = false,
                            preParsedState = preParsedState,
                            preComputedLegalMoves = preComputedLegalMoves,
                            isBackgroundBatch = true
                        )
                    }
                }
                LocalEngineType.STOCKFISH_NATIVE -> {
                    NativeStockfishEngine.evaluatePosition(
                        fen = fen,
                        depth = effectiveDepth,
                        multiPv = multiPv,
                        threads = effectiveThreads,
                        hashMb = batchHashMb,
                        nodes = effectiveNodes,
                        onlyTopMoveSan = false,
                        preParsedState = preParsedState,
                        preComputedLegalMoves = preComputedLegalMoves,
                        isBackgroundBatch = true
                    )
                }
            }
            storeCache(cacheKey, confirmRank, result)
            persistDiskAsync(result)
            result
        }
    }

    /**
     * Module 2 Human Findability Filter:
     * Queries an installed ONNX model (preferring Maia-3 human-calibrated policy, then Lc0/Custom)
     * to estimate whether the best move is naturally findable by a human player (0.0..1.0).
     * Returns `null` with zero overhead when no ONNX model is installed on device.
     */
    suspend fun estimateHumanMoveProbability(
        fen: String,
        bestMoveUci: String,
        settings: EngineSettings
    ): Double? {
        if (bestMoveUci.length < 4) return null
        val models = modelManager.installedModels.value
        val humanModel = models.firstOrNull { it.engineFamily == LocalEngineType.MAIA3_ONNX }
            ?: models.firstOrNull { it.engineFamily == LocalEngineType.LC0_ONNX }
            ?: models.firstOrNull()
            ?: return null

        val eval = runCatching {
            OnnxChessEngine.evaluatePosition(
                fen = fen,
                model = humanModel,
                multiPv = 3,
                threads = activeThermalSnapshot().effectiveThreads(2),
                maiaElo = settings.safeMaiaElo
            )
        }.getOrNull() ?: return null

        val prefix = bestMoveUci.take(4).lowercase()
        val matchedIdx = eval.lines.indexOfFirst { line ->
            line.uciMoves.firstOrNull()?.take(4)?.lowercase() == prefix
        }
        return when (matchedIdx) {
            0 -> 0.88 // Top human-predicted move
            1 -> 0.62 // 2nd human candidate move
            2 -> 0.42 // 3rd human candidate move
            else -> 0.14 // Not among top-3 human policy moves (likely engine-only depth)
        }
    }

    suspend fun evaluateForGameScan(
        fen: String,
        settings: EngineSettings,
        multiPv: Int = 2,
        isBulk100Mode: Boolean = false
    ): CloudEvalResult {
        if (isBulk100Mode) {
            return evaluateBatchFast(fen = fen, settings = settings, nodes = 24_000L, multiPv = multiPv)
        }
        val cloudPref = settings.executionMode == EngineExecutionMode.CLOUD_ONLY
        val cacheKey = buildCacheKey(fen, settings, isCloudPreferred = cloudPref)
        val reqRank = strengthForDepth(settings.safeDepth)
        lookupCache(cacheKey, reqRank, multiPv)?.let { return it }

        val result = if (cloudPref) {
            evaluateCloud(fen, multiPv)
                ?: evaluateLocal(fen, settings, multiPv, batchFast = false)
        } else {
            evaluateLocal(fen, settings, multiPv, batchFast = false)
        }

        storeCache(cacheKey, reqRank, result)
        return result
    }

    /**
     * Lichess-style "Go Deeper" on-demand search using local Stockfish 18+ Lite NNUE with live streaming.
     */
    suspend fun evaluateLocalDeeper(
        fen: String,
        settings: EngineSettings,
        targetDepth: Int,
        onProgress: ((CloudEvalResult) -> Unit)? = null
    ): CloudEvalResult {
        val clampedDepth = targetDepth.coerceIn(12, 24)
        val multiPv = settings.safeMultiPv
        val cacheKey = buildCacheKey(fen, settings, isCloudPreferred = false)
        val deepRank = strengthForDepth(clampedDepth)
        lookupCache(cacheKey, deepRank, multiPv)?.let { return it }

        val res = if (settings.localEngine != LocalEngineType.STOCKFISH_NATIVE) {
            evaluateLocal(
                fen = fen,
                settings = settings.copy(depth = clampedDepth),
                multiPv = multiPv,
                batchFast = false,
                onProgress = onProgress
            )
        } else {
            NativeStockfishEngine.evaluatePosition(
                fen = fen,
                depth = clampedDepth,
                multiPv = multiPv,
                threads = settings.safeThreads,
                hashMb = settings.safeHashMb,
                moveTimeMs = null,
                onProgress = onProgress
            )
        }
        storeCache(cacheKey, deepRank, res)
        return res
    }

    /**
     * Fast single-PV reply search for "Practice vs Computer from here" mode on the analysis board.
     */
    suspend fun evaluatePracticeReply(
        fen: String,
        settings: EngineSettings
    ): CloudEvalResult {
        return evaluateLocal(
            fen = fen,
            settings = settings.copy(depth = settings.safeDepth.coerceIn(10, 14)),
            multiPv = 1,
            batchFast = false
        )
    }

    /**
     * Live 1-tap benchmark from Engine Settings to confirm the active engine responds cleanly.
     */
    suspend fun runEngineSelfTest(settings: EngineSettings): EngineTestResult {
        val startNs = System.nanoTime()
        return runCatching {
            val res = evaluateInteractive(STARTING_FEN, settings)
            val elapsed = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            val top = res.lines.firstOrNull()
            EngineTestResult(
                isTesting = false,
                engineLabel = res.sourceLabel,
                bestMoveSan = top?.sanMoves?.firstOrNull() ?: "e4",
                evalText = top?.evaluation?.toDisplayString() ?: "+0.20",
                depthInfo = if (res.depth > 1) "Derinlik ${res.depth}" else "Sinir Ağı (1 geçiş)",
                elapsedMs = elapsed,
                isSuccess = top != null
            )
        }.getOrElse { err ->
            EngineTestResult(
                isTesting = false,
                engineLabel = settings.activeSummaryLabel(modelManager.installedModels.value),
                elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L),
                isSuccess = false,
                error = err.localizedMessage ?: "Motor testi başarısız oldu."
            )
        }
    }

    private suspend fun evaluateCloud(
        fen: String,
        multiPv: Int
    ): CloudEvalResult? {
        return runCatching { fetchLichessCloud(fen, multiPv) }.getOrNull()
            ?.takeIf { it.lines.isNotEmpty() }
    }

    private suspend fun evaluateLocal(
        fen: String,
        settings: EngineSettings,
        multiPv: Int,
        batchFast: Boolean,
        onProgress: ((CloudEvalResult) -> Unit)? = null
    ): CloudEvalResult {
        return when (settings.localEngine) {
            LocalEngineType.STOCKFISH_NATIVE -> {
                if (batchFast) {
                    NativeStockfishEngine.evaluatePosition(
                        fen = fen,
                        depth = 12,
                        multiPv = multiPv,
                        threads = NativeStockfishEngine.recommendedBatchThreads(settings.safeThreads),
                        hashMb = settings.safeHashMb.coerceAtLeast(64),
                        nodes = 24_000L,
                        onlyTopMoveSan = true
                    )
                } else {
                    NativeStockfishEngine.evaluatePosition(
                        fen = fen,
                        depth = settings.safeDepth,
                        multiPv = multiPv,
                        threads = settings.safeThreads,
                        hashMb = settings.safeHashMb,
                        moveTimeMs = null,
                        onProgress = onProgress
                    )
                }
            }
            LocalEngineType.MAIA3_ONNX,
            LocalEngineType.LC0_ONNX,
            LocalEngineType.CUSTOM_ONNX -> {
                val model = modelManager.findBestModelForFamily(settings.localEngine, settings.activeModelId)
                if (model != null) {
                    OnnxChessEngine.evaluatePosition(
                        fen = fen,
                        model = model,
                        multiPv = multiPv,
                        threads = settings.safeThreads,
                        maiaElo = settings.safeMaiaElo
                    )
                } else {
                    NativeStockfishEngine.evaluatePosition(
                        fen = fen,
                        depth = if (batchFast) 12 else settings.safeDepth.coerceAtMost(12),
                        multiPv = multiPv,
                        threads = settings.safeThreads,
                        hashMb = settings.safeHashMb,
                        nodes = if (batchFast) 24_000L else null,
                        onlyTopMoveSan = batchFast,
                        onProgress = if (batchFast) null else onProgress
                    )
                }
            }
        }
    }
}
