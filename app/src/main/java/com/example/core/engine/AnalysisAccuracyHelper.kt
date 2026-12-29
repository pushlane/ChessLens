package com.example.core.engine

import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.CloudEvalResult
import com.example.core.chess.Evaluation
import com.example.core.chess.GamePhase
import com.example.core.chess.MoveNode
import com.example.core.chess.MoveQuality
import com.example.core.chess.OpeningBookProvider
import com.example.core.chess.PhaseBreakdown
import com.example.core.chess.PieceColor
import com.example.ui.viewmodel.OpeningDeviation
import java.util.Collections
import java.util.LinkedHashMap

/**
 * Single Source of Truth helper for game accuracy, phase breakdown, opening deviation,
 * sacrifice verification, and bounded thread-safe LRU evaluation caching shared between
 * `AnalysisController` and `BatchAnalysisController`.
 */
object AnalysisAccuracyHelper {

    /** Official Lichess win-percentage drop thresholds matching `Evaluation.classifyMoveQuality`. */
    const val INACCURACY_WIN_DROP_PCT = 5.0
    const val MISTAKE_WIN_DROP_PCT = 10.0
    const val BLUNDER_WIN_DROP_PCT = 15.0

    /** Decided non-mate position threshold (`|eval| >= 6.0` pawns) excluded from primary mistake profile rankings. */
    const val GARBAGE_TIME_CP_THRESHOLD = 600

    fun safeFinite(value: Double, fallback: Double = 0.0): Double =
        if (value.isFinite()) value else fallback

    fun safeFiniteFloat(value: Float, fallback: Float = 0f): Float =
        if (value.isFinite()) value else fallback

    fun safeDivide(numerator: Double, denominator: Double, fallback: Double = 0.0): Double =
        if (!numerator.isFinite() || !denominator.isFinite() || denominator == 0.0) fallback
        else safeFinite(numerator / denominator, fallback)

    fun safePercent(part: Int, total: Int): Double =
        if (total <= 0) 0.0 else safeDivide(part * 100.0, total.toDouble(), 0.0).coerceIn(0.0, 100.0)

    /** Formats forced mate scores cleanly (`M2`, `M-4`) without ever overflowing or producing `NaN`. */
    fun safeMateDisplay(mate: Int): String = when {
        mate > 0 -> "M$mate"
        mate < 0 -> "M-$mate".replace("--", "-")
        else -> "M0"
    }

    /** Canonical White win% (0.0..100.0) from a centipawn score via Lichess's official logistic curve. */
    fun cpToWinPercent(cp: Int): Double {
        val raw = Evaluation(cp = cp.coerceIn(-10_000, 10_000)).whiteWinPercent()
        return safeFinite(raw, 50.0).coerceIn(0.0, 100.0)
    }

    /** Safe win-percentage drop for [mover] from [before] to [after], clamped to 0..100 and NaN-free. */
    fun safeWinDropPct(before: Evaluation?, after: Evaluation?, mover: PieceColor): Double {
        if (before == null || after == null) return 0.0
        val beforeW = safeFinite(before.moverWinPercent(mover), 50.0)
        val afterW = safeFinite(after.moverWinPercent(mover), 50.0)
        return safeFinite(beforeW - afterW, 0.0).coerceIn(0.0, 100.0)
    }

    /**
     * Returns true when a position was already practically decided (`|eval| >= 6.0` pawns, non-mate)
     * BEFORE the move and stayed completely decided in the SAME direction after the move, so
     * low-relevance "garbage time" mistakes do not distort primary mistake profile rankings.
     */
    fun isGarbageTimeEval(before: Evaluation?, after: Evaluation?): Boolean {
        if (before == null || after == null) return false
        if (before.mate != null || after.mate != null) return false
        val bCp = before.cp ?: return false
        val aCp = after.cp ?: return false
        val sameSide = (bCp > 0 && aCp > 0) || (bCp < 0 && aCp < 0)
        return sameSide && kotlin.math.abs(bCp) >= GARBAGE_TIME_CP_THRESHOLD &&
            kotlin.math.abs(aCp) >= GARBAGE_TIME_CP_THRESHOLD
    }

    /**
     * Exact Lichess logistic win-percentage drop equivalent for a legacy centipawn loss
     * when `winDropPct` was not explicitly persisted on an older saved mistake record.
     */
    fun estimateWinDropFromCpLoss(cpLoss: Int): Float {
        val loss = kotlin.math.abs(cpLoss.coerceIn(-10_000, 10_000))
        if (loss <= 0) return 0f
        val beforeWin = cpToWinPercent(0)
        val afterWin = cpToWinPercent(-loss)
        return safeFinite(beforeWin - afterWin, 0.0).coerceIn(0.0, 100.0).toFloat()
    }

    /**
     * Creates a thread-safe bounded LRU `MutableMap` so 500-game parallel batch scans retain
     * hot opening/middlegame transpositions across the entire batch without abrupt `.clear()`
     * wipes or unbounded heap growth.
     */
    fun createBoundedLruEvalCache(maxEntries: Int = 12_000): MutableMap<String, CloudEvalResult> {
        val clampedMax = maxEntries.coerceIn(1, 32_000)
        val initialCap = minOf(2048, maxOf(16, clampedMax))
        return Collections.synchronizedMap(
            object : LinkedHashMap<String, CloudEvalResult>(initialCap, 0.75f, true) {
                override fun removeEldestEntry(
                    eldest: MutableMap.MutableEntry<String, CloudEvalResult>?
                ): Boolean = size > clampedMax
            }
        )
    }

    fun isGenuineSacrifice(
        beforeFen: String,
        afterFen: String,
        uci: String,
        mover: PieceColor
    ): Boolean = runCatching {
        val beforeState = ChessRulesEngine.parseFen(beforeFen)
        val afterState = ChessRulesEngine.parseFen(afterFen)
        ChessRulesEngine.isGenuineSacrificeFast(beforeState, afterState, uci, mover)
    }.getOrDefault(false)

    /**
     * Exact official Lichess `AccuracyPercent.scala` game accuracy calculation over the full
     * main-line position sequence starting from ply 0 (`cp = 15`).
     */
    fun computeLichessGameAccuracies(nodes: List<MoveNode>): Pair<Int?, Int?> {
        val mainLine = nodes.filter { !it.isVariation }.sortedBy { it.ply }
        if (mainLine.size < 3) return null to null
        val rootEval = mainLine.firstOrNull { it.ply == 0 }?.evaluation
            ?: Evaluation(cp = Evaluation.LICHESS_INITIAL_CP)
        val winPercents = ArrayList<Double>(mainLine.size)
        winPercents.add(rootEval.whiteWinPercent())
        for (node in mainLine) {
            if (node.ply == 0) continue
            val ev = node.evaluation ?: return null to null
            winPercents.add(ev.whiteWinPercent())
        }
        return Evaluation.computeGameAccuracies(winPercents)
    }

    /** True only when `analysisJson` originated from Lichess server analysis (not local engine cache). */
    fun hasOfficialLichessAnalysis(analysisJson: String): Boolean {
        if (analysisJson.isBlank()) return false
        return !analysisJson.contains("Stockfish 18 Lite") &&
            !analysisJson.contains("Yerel d") &&
            !analysisJson.contains("ONNX") &&
            (analysisJson.contains("\"judgment\"") || analysisJson.contains("\"source\":\"Lichess\"") || !analysisJson.contains("\"source\""))
    }

    fun computePhaseBreakdowns(nodes: List<MoveNode>): List<PhaseBreakdown> {
        val nodeById = nodes.associateBy { it.id }
        val played = nodes.filter { !it.isVariation && it.ply > 0 }
        val grouped = played.groupBy { node ->
            ChessRulesEngine.detectPhaseFromFen(node.fen, node.ply)
        }
        return GamePhase.entries.mapNotNull { phase ->
            val list = grouped[phase].orEmpty()
            if (list.isEmpty()) return@mapNotNull null
            val evaluated = list.filter { it.evaluation != null }
            val avgLoss = if (evaluated.isNotEmpty()) {
                val rawAvg = evaluated.map { it.cpLoss.coerceAtLeast(0) }.average()
                safeFinite(rawAvg, 0.0).toInt()
            } else 0

            val winPairs = evaluated.mapNotNull { n ->
                val afterEval = n.evaluation ?: return@mapNotNull null
                val beforeEval = n.parentId?.let { nodeById[it]?.evaluation }
                    ?: if (n.ply == 1) Evaluation(cp = Evaluation.LICHESS_INITIAL_CP) else return@mapNotNull null
                safeFinite(beforeEval.moverWinPercent(n.mover), 50.0) to safeFinite(afterEval.moverWinPercent(n.mover), 50.0)
            }
            val accEst = when {
                winPairs.size >= 2 -> Evaluation.computeGameAccuracy(winPairs)?.coerceIn(0, 100)
                winPairs.size == 1 -> kotlin.math.round(safeFinite(Evaluation.moveAccuracyPercent(winPairs[0].first, winPairs[0].second), 0.0)).toInt().coerceIn(0, 100)
                else -> null
            }

            val brilliantOrGreat = list.count { it.quality == MoveQuality.BRILLIANT || it.quality == MoveQuality.GREAT }
            val bestOrGood = list.count {
                it.quality == MoveQuality.BEST || it.quality == MoveQuality.GOOD || it.quality == MoveQuality.BOOK
            }
            val blunders = list.count { it.quality == MoveQuality.BLUNDER }
            val mistakes = list.count { it.quality == MoveQuality.MISTAKE }
            val inaccuracies = list.count { it.quality == MoveQuality.INACCURACY }

            val startMove = (list.minOf { it.ply } + 1) / 2
            val endMove = (list.maxOf { it.ply } + 1) / 2
            val firstNodeId = list.firstOrNull()?.id
            val worstNode = list
                .filter { it.quality in listOf(MoveQuality.BLUNDER, MoveQuality.MISTAKE, MoveQuality.INACCURACY) }
                .maxByOrNull { it.cpLoss }
                ?: list.firstOrNull { it.quality == MoveQuality.BRILLIANT || it.quality == MoveQuality.GREAT }
                ?: list.firstOrNull()

            val verdict = when {
                evaluated.isEmpty() -> "Bu fazı detaylandırmak için yukarıdan tam maç analizini çalıştır."
                blunders >= 2 -> "${phase.turkishLabel} bölümünde $blunders çift soru (??) maçın dengesini belirledi."
                blunders == 1 -> "${phase.turkishLabel} bölümünde 1 kritik çift soru (??) yüksek puan kaybettirdi."
                mistakes >= 2 -> "$mistakes hata (?) ile üstünlük veya eşitlik elden kaçtı."
                brilliantOrGreat >= 1 && mistakes == 0 -> "${phase.turkishLabel} çok keskin! $brilliantOrGreat parlak/en iyi hamle öne çıktı."
                (accEst ?: 0) >= 85 -> "${phase.turkishLabel} son derece sağlam ve disiplinli oynandı."
                (accEst ?: 0) >= 70 -> "${phase.turkishLabel} dengeli geçti; küçük dokunuşlarla güçlenebilir."
                else -> "${phase.turkishLabel} aşamasında taktik ve pozisyonel kayıplar birikti."
            }

            PhaseBreakdown(
                phase = phase,
                moveCount = list.size,
                avgCpLoss = avgLoss,
                brilliantOrGreat = brilliantOrGreat,
                bestOrGood = bestOrGood,
                blunders = blunders,
                mistakes = mistakes,
                inaccuracies = inaccuracies,
                accuracyEst = accEst,
                startMoveNum = startMove,
                endMoveNum = endMove,
                firstNodeId = firstNodeId,
                worstNodeId = worstNode?.id,
                verdictTr = verdict
            )
        }
    }

    /**
     * Detects the first main-line move that departs from the unified `OpeningBookProvider`,
     * checks whether it transposes into another known ECO position, and captures eval loss.
     */
    fun detectFirstOpeningDeviation(
        nodes: List<MoveNode>,
        bookProvider: OpeningBookProvider = OpeningBookProvider.default
    ): OpeningDeviation? {
        val nodeMap = nodes.associateBy { it.id }
        val mainLine = nodes.filter { !it.isVariation && it.ply in 1..20 }
        var lastKnownOpeningName: String? = null
        var lastKnownEco: String? = null

        for (node in mainLine) {
            val parent = node.parentId?.let { nodeMap[it] } ?: continue
            val bookEntry = bookProvider.lookup(parent.fen) ?: return null
            if (!bookEntry.openingName.isNullOrBlank()) {
                lastKnownOpeningName = bookEntry.openingName
                lastKnownEco = bookEntry.eco
            }
            val inBook = bookEntry.moves.any { it.uci == node.uci }
            if (!inBook && bookEntry.moves.isNotEmpty()) {
                val afterBook = bookProvider.lookup(node.fen)
                val isTransposition = afterBook != null && !afterBook.openingName.isNullOrBlank()
                val winDrop = safeWinDropPct(parent.evaluation, node.evaluation, node.mover)
                return OpeningDeviation(
                    nodeId = node.id,
                    ply = node.ply,
                    mover = node.mover,
                    playedSan = node.san,
                    playedUci = node.uci,
                    openingName = lastKnownOpeningName ?: "Açılış Teorisi",
                    eco = lastKnownEco,
                    bookContinuations = bookEntry.moves.take(4),
                    cpLoss = node.cpLoss,
                    winDrop = winDrop,
                    isTransposition = isTransposition,
                    transposedOpeningName = afterBook?.openingName
                )
            }
        }
        return null
    }
}
