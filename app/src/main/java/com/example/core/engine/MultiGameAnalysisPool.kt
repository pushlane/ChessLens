package com.example.core.engine

import com.example.core.chess.CloudEvalResult
import com.example.core.chess.Evaluation
import com.example.core.chess.PieceColor
import com.example.core.chess.normalizeFen4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

/**
 * #3 & #8: Bounded-Concurrency Multi-Game Worker Pool + In-Flight FEN Coalescing + Referee Cross-Check.
 *
 *  - Runs up to `maxParallelGames` (auto-throttled by `ThermalEngineGovernor`) concurrently.
 *  - Deduplicates identical in-flight FEN4 queries across workers using `CompletableDeferred`,
 *    preventing duplicate CPU work on shared opening positions during 100-game batch scans.
 *  - Provides genuine multi-engine **Referee Cross-Check** (#8) comparing Stockfish's candidate
 *    mistake against secondary sources (7-piece Tablebase -> Lichess Cloud -> ONNX Maia-3/Lc0).
 */
object MultiGameAnalysisPool {

    data class RefereeVerdict(
        val confirmedByReferee: Boolean,
        val refereeSource: String,
        val refereeEval: Evaluation?,
        val refereeBestUci: String?
    )

    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<CloudEvalResult>>()

    /**
     * Coalesces concurrent engine evaluations for the exact same normalized FEN4 key.
     * If two parallel game workers reach `1. e4 e5 2. Nf3` simultaneously, only ONE runs the search!
     */
    suspend fun evaluateCoalesced(
        fen: String,
        cacheSuffix: String,
        compute: suspend () -> CloudEvalResult
    ): CloudEvalResult {
        val key = "${normalizeFen4(fen)}|$cacheSuffix"
        val existing = inFlight[key]
        if (existing != null) {
            return existing.await()
        }
        val deferred = CompletableDeferred<CloudEvalResult>()
        val winner = inFlight.putIfAbsent(key, deferred)
        if (winner != null) {
            return winner.await()
        }
        return try {
            val result = compute()
            deferred.complete(result)
            result
        } catch (t: Throwable) {
            deferred.completeExceptionally(t)
            throw t
        } finally {
            inFlight.remove(key, deferred)
        }
    }

    /**
     * Computes a strict non-oversubscribed thread plan for batch analysis:
     * `parallelGames * threadsPerEngine <= physicalCores`.
     */
    fun computeSafeBatchThreadPlan(
        physicalCores: Int,
        requestedParallelGames: Int,
        requestedThreadsPerEngine: Int,
        thermal: ThermalEngineSnapshot = ThermalEngineSnapshot(),
        singleInstanceEngine: Boolean = false
    ): BatchThreadTopology {
        val safeCores = physicalCores.coerceAtLeast(1)
        val maxParallel = if (singleInstanceEngine) {
            1
        } else {
            minOf(
                requestedParallelGames.coerceIn(1, 3),
                thermal.recommendedMaxParallelGames.coerceAtLeast(1),
                safeCores
            )
        }
        val maxThreadsPerWorker = (safeCores / maxParallel).coerceAtLeast(1)
        val threads = thermal.effectiveThreads(requestedThreadsPerEngine, maxAllowed = maxThreadsPerWorker)
            .coerceIn(1, maxThreadsPerWorker)
        return BatchThreadTopology(
            parallelGames = maxParallel,
            threadsPerEngine = threads
        )
    }

    /**
     * Processes a batch of games with bounded concurrency (respecting thermal throttling).
     */
    suspend fun <T, R> runParallelBatch(
        items: List<T>,
        maxConcurrency: Int,
        worker: suspend (index: Int, item: T) -> R
    ): List<R> = coroutineScope {
        val safePermits = maxConcurrency.coerceIn(1, 3)
        val sem = Semaphore(safePermits)
        items.mapIndexed { idx, item ->
            async {
                sem.withPermit {
                    worker(idx, item)
                }
            }
        }.awaitAll()
    }

    /**
     * #8: Cross-checks a candidate blunder move against an independent referee engine
     * (Tablebase exact / Lichess Cloud Eval / ONNX neural net) to prevent false-positive `??`.
     */
    suspend fun crossCheckWithReferee(
        parentFen: String,
        childFen: String,
        playedUci: String,
        mover: PieceColor,
        primaryWinDrop: Double,
        lookupReferee: suspend (fen: String) -> CloudEvalResult?
    ): RefereeVerdict {
        val refParent = lookupReferee(parentFen) ?: return RefereeVerdict(true, "", null, null)
        val refChild = lookupReferee(childFen) ?: return RefereeVerdict(true, refParent.sourceLabel, refParent.lines.firstOrNull()?.evaluation, refParent.lines.firstOrNull()?.uciMoves?.firstOrNull())

        val pEval = refParent.lines.firstOrNull()?.evaluation
        val cEval = refChild.lines.firstOrNull()?.evaluation
        val pBest = refParent.lines.firstOrNull()?.uciMoves?.firstOrNull()

        if (pEval == null || cEval == null) {
            return RefereeVerdict(true, refParent.sourceLabel, pEval, pBest)
        }
        // If referee actually recommends the played move, downgrade false-positive blunder!
        if (pBest != null && pBest.take(4) == playedUci.take(4)) {
            return RefereeVerdict(false, refParent.sourceLabel, cEval, pBest)
        }
        val refDrop = (pEval.moverWinPercent(mover) - cEval.moverWinPercent(mover)).coerceAtLeast(0.0)
        val agrees = refDrop >= 5.0 || primaryWinDrop >= 18.0
        return RefereeVerdict(agrees, refParent.sourceLabel, cEval, pBest)
    }
}
