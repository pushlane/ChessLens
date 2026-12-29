package com.example.core.engine

import com.example.core.chess.BoardState
import com.example.core.chess.ChessMove
import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.CloudEvalResult
import com.example.core.chess.EngineLine
import com.example.core.chess.Evaluation
import com.example.core.chess.MoveNode
import com.example.core.chess.MoveQuality
import com.example.core.chess.OpeningBookProvider
import com.example.core.chess.PieceColor
import com.example.core.chess.normalizeFen4
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Module 1: Two-Pass High-Accuracy Analysis & MultiPV=3 Surgical Scanner.
 *
 * **Pass 1 (Ultra-Fast Pre-Scan):**
 *  - Exempts `OpeningBookProvider` (Polyglot -> Local) book moves at 0ms.
 *  - Exempts `SyzygyTablebaseManager` <= 7-piece exact endgame positions at 0ms.
 *  - Exempts single-legal-move forced replies and terminal/FIDE draw positions at 0ms.
 *  - Scans remaining plies with lean node budgets and cross-game normalized-FEN4 LRU cache.
 *  - Suppresses decided-position noise (+/-10.0 pawns unless forced mate is missed/walked into).
 *  - Selects the **top 5–8 most critical moments** per game by Win% Drop (Expected Points Lost).
 *
 * **Pass 2 (Surgical Deep Scan + MultiPV=3):**
 *  - Runs ONLY on those top 5–8 critical candidates with thermal-adaptive depth (16–20) & `MultiPV=3`.
 *  - Separates **Only-Move Miss ("Dar/Zorlu Taktik Eşik")** from **High-Priority Conceptual Error
 *    ("Yüksek Öncelikli Kavramsal/Temel Hata")** using the PV#1 vs PV#2/#3 spread.
 *  - Captures opponent's 3–5 ply `refutationPvUci` for Module 2 PV-based root cause diagnosis.
 *  - Computes `humanFindabilityScore` (0..100) via ONNX policy when installed or PV/MultiPV fallback.
 */
object FastGameAnalyzer {

    const val FAST_BATCH_NODES = 15_000L
    const val TACTICAL_BATCH_NODES = 20_000L
    const val DECIDED_MOPUP_NODES = 6_000L
    const val SINGLE_GAME_FAST_NODES = 42_000L
    const val TACTICAL_SINGLE_NODES = 48_000L
    const val DECIDED_CP_THRESHOLD = 850
    const val DECIDED_NOISE_CP = 1000
    const val GARBAGE_TIME_CP_THRESHOLD = 600
    const val GARBAGE_TIME_MIN_STREAK = 4
    const val CONFIRM_WIN_DROP_THRESHOLD = 6.0
    const val PASS2_MULTIPV = 3
    const val MAX_CRITICAL_CANDIDATES_PER_GAME = 8

    /**
     * User-selectable presets for 500-game batch analysis.
     * Pass 1 ALWAYS uses `MultiPV = 1` with fixed node budgets; Pass 2 runs `MultiPV = 3`
     * strictly on the player's own win-drop candidates.
     */
    enum class BatchAnalysisPreset(
        val key: String,
        val labelTr: String,
        val shortNoteTr: String,
        val pass1Nodes: Long,
        val tacticalPass1Nodes: Long,
        val pass2WinDropThreshold: Double,
        val maxPass2Candidates: Int,
        val pass2ConfirmNodes: Long,
        val pass2MaxDepth: Int,
        val tablebaseMaxPieces: Int,
        val allowOnnxInBatch: Boolean
    ) {
        FAST(
            key = "fast",
            labelTr = "Hızlı (500 maç)",
            shortNoteTr = "15k düğüm • PV=1 → kritik PV=3",
            pass1Nodes = 15_000L,
            tacticalPass1Nodes = 20_000L,
            pass2WinDropThreshold = 7.0,
            maxPass2Candidates = 5,
            pass2ConfirmNodes = 90_000L,
            pass2MaxDepth = 16,
            tablebaseMaxPieces = 5,
            allowOnnxInBatch = false
        ),
        BALANCED(
            key = "balanced",
            labelTr = "Dengeli",
            shortNoteTr = "30k düğüm • PV=1 → kritik PV=3",
            pass1Nodes = 30_000L,
            tacticalPass1Nodes = 36_000L,
            pass2WinDropThreshold = 5.0,
            maxPass2Candidates = 8,
            pass2ConfirmNodes = 135_000L,
            pass2MaxDepth = 18,
            tablebaseMaxPieces = 7,
            allowOnnxInBatch = false
        ),
        DEEP(
            key = "deep",
            labelTr = "Derin",
            shortNoteTr = "80k düğüm • PV=1 → kritik PV=3",
            pass1Nodes = 80_000L,
            tacticalPass1Nodes = 90_000L,
            pass2WinDropThreshold = 4.0,
            maxPass2Candidates = 10,
            pass2ConfirmNodes = 180_000L,
            pass2MaxDepth = 20,
            tablebaseMaxPieces = 7,
            allowOnnxInBatch = true
        )
    }

    enum class BatchQueueOrder(val key: String, val labelTr: String) {
        NEWEST_FIRST("newest", "En Yeni"),
        LOSSES_FIRST("losses", "Önce Kayıplar")
    }

    enum class MultiPvDecisionType(val key: String, val labelTr: String) {
        ONLY_MOVE_MISS("ONLY_MOVE_MISS", "Dar/Zorlu Taktik Eşik"),
        CONCEPTUAL_ERROR("CONCEPTUAL_ERROR", "Yüksek Öncelikli Kavramsal/Temel Hata"),
        STANDARD("STANDARD", "Standart Hata")
    }

    data class MultiPvDecisionDiagnosis(
        val type: MultiPvDecisionType,
        val spreadCp12: Int?,
        val bestGapWinPct12: Double,
        val safeCandidateCount: Int
    )

    data class AnalysisCallbacks(
        val isBookMove: suspend (parentFen: String, playedUci: String) -> Boolean,
        val lookupCachedCloud: suspend (fen: String) -> CloudEvalResult?,
        val evaluateFast: suspend (
            fen: String,
            nodes: Long,
            multiPv: Int,
            preParsed: BoardState?,
            preLegal: List<ChessMove>?
        ) -> CloudEvalResult,
        val evaluateConfirm: suspend (
            fen: String,
            multiPv: Int,
            preParsed: BoardState?,
            preLegal: List<ChessMove>?
        ) -> CloudEvalResult,
        val isGenuineSacrifice: (parentFen: String, childFen: String, uci: String, mover: PieceColor) -> Boolean,
        val lookupTablebase: (suspend (fen: String) -> CloudEvalResult?)? = null,
        val refereeCrossCheck: (
            suspend (
                parentFen: String,
                childFen: String,
                playedUci: String,
                mover: PieceColor,
                primaryWinDrop: Double
            ) -> MultiGameAnalysisPool.RefereeVerdict
        )? = null,
        val estimateHumanPolicy: (suspend (parentFen: String, bestMoveUci: String) -> Double?)? = null
    )

    data class ScanStats(
        val totalPlies: Int = 0,
        val skippedBookPlies: Int = 0,
        val skippedForcedPlies: Int = 0,
        val skippedTerminalPlies: Int = 0,
        val skippedTablebasePlies: Int = 0,
        val skippedLichessEvalPlies: Int = 0,
        val skippedGarbageTimePlies: Int = 0,
        val suppressedDecidedNoisePlies: Int = 0,
        val cacheHitPlies: Int = 0,
        val confirmedMistakePlies: Int = 0,
        val pass2SurgicalPlies: Int = 0,
        val onlyMoveMissCount: Int = 0,
        val conceptualErrorCount: Int = 0,
        val pass1MultiPvUsed: Int = 1
    ) {
        val totalSkippedOrCachedPlies: Int
            get() = skippedBookPlies + skippedForcedPlies + skippedTerminalPlies +
                skippedTablebasePlies + skippedLichessEvalPlies + skippedGarbageTimePlies + cacheHitPlies

        val cacheOrSkipPct: Int
            get() = if (totalPlies <= 0) 0 else ((totalSkippedOrCachedPlies.coerceAtMost(totalPlies) * 100) / totalPlies).coerceIn(0, 100)
    }

    private data class Pass2Candidate(
        val nodeIndex: Int,
        val parentIndex: Int,
        val prelimWinDrop: Double,
        val isBook: Boolean
    )

    /**
     * Pure deterministic MultiPV=3 decision classifier:
     *  - **ONLY_MOVE_MISS ("Dar/Zorlu Taktik Eşik")**:
     *    Only 1 narrow move holds/wins (`gap12Win >= 12.0%` or `gap12Cp >= 180` with `gap12Win >= 8.5%`).
     *  - **CONCEPTUAL_ERROR ("Yüksek Öncelikli Kavramsal/Temel Hata")**:
     *    2 or 3 normal moves are safe (within `<= 6.5%` win% of PV#1) while the player dropped `>= 10.0%` win%.
     */
    fun classifyMultiPvDecision(
        parentLines: List<EngineLine>,
        mover: PieceColor,
        actualWinDrop: Double
    ): MultiPvDecisionDiagnosis {
        val pv1 = parentLines.getOrNull(0)?.evaluation
        val pv2 = parentLines.getOrNull(1)?.evaluation
        val pv3 = parentLines.getOrNull(2)?.evaluation
        if (pv1 == null || pv2 == null) {
            return MultiPvDecisionDiagnosis(
                type = MultiPvDecisionType.STANDARD,
                spreadCp12 = null,
                bestGapWinPct12 = 0.0,
                safeCandidateCount = if (pv1 != null) 1 else 0
            )
        }

        val w1 = pv1.moverWinPercent(mover)
        val w2 = pv2.moverWinPercent(mover)
        val gap12Win = (w1 - w2).coerceAtLeast(0.0)
        val cp1 = pv1.cp ?: pv1.mate?.let { if (it > 0) 1000 else -1000 } ?: 0
        val cp2 = pv2.cp ?: pv2.mate?.let { if (it > 0) 1000 else -1000 } ?: 0
        val spreadCp12 = abs(cp1 - cp2)

        var safeCount = 1
        if (gap12Win <= 6.5) safeCount++
        if (pv3 != null) {
            val gap13Win = (w1 - pv3.moverWinPercent(mover)).coerceAtLeast(0.0)
            if (gap13Win <= 7.5) safeCount++
        }

        val type = when {
            gap12Win >= 12.0 || (spreadCp12 >= 180 && gap12Win >= 8.5) -> MultiPvDecisionType.ONLY_MOVE_MISS
            safeCount >= 2 && actualWinDrop >= 10.0 -> MultiPvDecisionType.CONCEPTUAL_ERROR
            else -> MultiPvDecisionType.STANDARD
        }

        return MultiPvDecisionDiagnosis(
            type = type,
            spreadCp12 = spreadCp12,
            bestGapWinPct12 = gap12Win,
            safeCandidateCount = safeCount
        )
    }

    /**
     * Returns true when both before and after evaluations sit deep inside an already decided
     * +/-10.0 pawn position without any forced-mate swing, suppressing noisy mop-up spikes.
     */
    fun isDecidedPositionNoise(
        before: Evaluation?,
        after: Evaluation?,
        mover: PieceColor
    ): Boolean {
        if (before == null || after == null) return false
        val mateBefore = before.mate?.let { if (mover == PieceColor.WHITE) it else -it }
        val mateAfter = after.mate?.let { if (mover == PieceColor.WHITE) it else -it }

        // Never suppress when a forced mate is missed or walked into!
        val missedMate = mateBefore != null && mateBefore > 0 && (mateAfter == null || mateAfter <= 0)
        val walkedIntoMate = (mateBefore == null || mateBefore >= 0) && mateAfter != null && mateAfter < 0
        if (missedMate || walkedIntoMate) return false

        // Both sides already facing forced mate of same sign
        if (mateBefore != null && mateAfter != null && ((mateBefore > 0 && mateAfter > 0) || (mateBefore < 0 && mateAfter < 0))) {
            return true
        }
        val cpBefore = if (mover == PieceColor.WHITE) (before.cp ?: 0) else -(before.cp ?: 0)
        val cpAfter = if (mover == PieceColor.WHITE) (after.cp ?: 0) else -(after.cp ?: 0)
        return (cpBefore >= DECIDED_NOISE_CP && cpAfter >= DECIDED_CP_THRESHOLD) ||
            (cpBefore <= -DECIDED_NOISE_CP && cpAfter <= -DECIDED_NOISE_CP)
    }

    /**
     * Module 2 Human Findability Score (0..100):
     * Uses ONNX policy probability when installed on device; otherwise computes a deterministic
     * score from MultiPV narrowness, forcing tactical moves, and refutation PV depth.
     */
    fun computeHumanFindabilityScore(
        onnxPolicyProbability: Double?,
        diagnosis: MultiPvDecisionDiagnosis,
        bestMoveSan: String?,
        refutationPvSize: Int,
        bestLineSize: Int
    ): Int {
        if (onnxPolicyProbability != null) {
            val base = (onnxPolicyProbability.coerceIn(0.0, 1.0) * 100.0).roundToInt()
            val tacticalBoost = if (bestMoveSan != null && (bestMoveSan.contains('x') || bestMoveSan.contains('+') || bestMoveSan.contains('#'))) 10 else 0
            return (base + tacticalBoost).coerceIn(5, 100)
        }

        // Deterministic fallback from MultiPV narrowness + PV depth + forcing character
        var score = when (diagnosis.type) {
            MultiPvDecisionType.CONCEPTUAL_ERROR -> 88 // 2-3 normal safe moves available -> very human-findable
            MultiPvDecisionType.ONLY_MOVE_MISS -> 42   // Single narrow line -> harder for humans
            MultiPvDecisionType.STANDARD -> 68
        }

        val isForcingBest = bestMoveSan != null &&
            (bestMoveSan.contains('x') || bestMoveSan.contains('+') || bestMoveSan.contains('#') || bestMoveSan.contains('='))
        if (isForcingBest) {
            score += 18
        } else if (diagnosis.type == MultiPvDecisionType.ONLY_MOVE_MISS) {
            // Quiet computer-only single move!
            score -= 16
        }

        // Deep 6+ ply engine-only tactical line with quiet best move -> penalize human findability
        if (bestLineSize >= 6 && !isForcingBest) {
            score -= 14
        } else if (refutationPvSize in 1..2) {
            score += 10
        }

        return score.coerceIn(5, 100)
    }

    suspend fun analyzeMainLine(
        nodes: MutableList<MoveNode>,
        isBatchMode: Boolean,
        sharedFastCache: MutableMap<String, CloudEvalResult>,
        callbacks: AnalysisCallbacks,
        hybridNnueEnabled: Boolean = true,
        adaptiveBudgetEnabled: Boolean = true,
        thermalBudgetScale: Float = 1.0f,
        maxPass2Candidates: Int = MAX_CRITICAL_CANDIDATES_PER_GAME,
        preset: BatchAnalysisPreset = BatchAnalysisPreset.FAST,
        userColor: PieceColor? = null,
        forceEngineRescan: Boolean = false,
        onPlyProgress: suspend (step: Int, total: Int, currentNodes: List<MoveNode>) -> Unit = { _, _, _ -> }
    ): ScanStats {
        val mainIndices = ArrayList<Int>(nodes.size)
        for (i in nodes.indices) {
            val n = nodes[i]
            if (!n.isVariation && n.ply > 0) mainIndices.add(i)
        }
        if (mainIndices.isEmpty()) return ScanStats()

        val total = mainIndices.size
        val idxById = HashMap<Int, Int>(nodes.size * 2)
        nodes.forEachIndexed { i, n -> idxById[n.id] = i }

        // Lightweight 0ms forward pre-pass: exact repetition counts & opening-book flags
        // so Pass 1 can safely traverse END-TO-START for warm Stockfish Hash reuse!
        val fen4Counts = HashMap<String, Int>(total * 2)
        nodes.firstOrNull { it.ply == 0 }?.let { root ->
            fen4Counts[normalizeFen4(root.fen)] = 1
        }
        val repCountByStep = IntArray(total)
        val bookFlagByStep = BooleanArray(total)
        val norm4ByStep = Array(total) { "" }
        var inBookForward = true
        for (step in 0 until total) {
            val node = nodes[mainIndices[step]]
            val childNorm4 = normalizeFen4(node.fen)
            norm4ByStep[step] = childNorm4
            val rep = (fen4Counts[childNorm4] ?: 0) + 1
            fen4Counts[childNorm4] = rep
            repCountByStep[step] = rep

            if (inBookForward && node.ply <= 14) {
                val parentIdx = node.parentId?.let { idxById[it] } ?: -1
                val parent = if (parentIdx >= 0) nodes[parentIdx] else null
                if (parent != null) {
                    val bookMatch = callbacks.isBookMove(parent.fen, node.uci)
                    if (bookMatch) {
                        bookFlagByStep[step] = true
                    } else {
                        inBookForward = false
                    }
                } else {
                    inBookForward = false
                }
            } else {
                inBookForward = false
            }
        }

        var skippedBook = 0
        var skippedForced = 0
        var skippedTerminal = 0
        var skippedTablebase = 0
        var skippedLichessEval = 0
        var skippedGarbageTime = 0
        var suppressedDecidedNoise = 0
        var cacheHits = 0
        var confirmedMistakes = 0
        var pass2Surgical = 0
        var onlyMoveMissCount = 0
        var conceptualErrorCount = 0

        // For reverse scan: remember the last evaluated *parent* node so the previous ply uses it as its *child* at 0ms
        var cachedNodeId = -1
        var cachedNodeResult: CloudEvalResult? = null
        var prevEvalForBudget: Evaluation? = null
        var garbageStreak = 0
        var lastGarbageSign = 0
        var prevParsedNodeId = -1
        var prevParsedState: BoardState? = null
        var prevParsedLegal: List<ChessMove>? = null

        val baseNodes = if (isBatchMode) preset.pass1Nodes else SINGLE_GAME_FAST_NODES
        val tacticalNodes = if (isBatchMode) preset.tacticalPass1Nodes else TACTICAL_SINGLE_NODES
        // Strictly MultiPV=1 in batch Pass 1 for maximum throughput
        val fastMultiPv = if (isBatchMode) 1 else 2
        val effectiveWinDropThreshold = if (isBatchMode) preset.pass2WinDropThreshold else CONFIRM_WIN_DROP_THRESHOLD
        val effectiveMaxPass2 = minOf(maxPass2Candidates, if (isBatchMode) preset.maxPass2Candidates else maxPass2Candidates).coerceIn(1, 12)
        val tbPieceLimit = if (isBatchMode) preset.tablebaseMaxPieces else 7

        val pass2Candidates = ArrayList<Pass2Candidate>(12)

        // Layer 5: Strength-aware normalized-FEN4 cross-game cache lookup
        fun isCachedStrongEnough(entry: CloudEvalResult, reqNodes: Long): Boolean {
            if (entry.lines.isEmpty()) return false
            if (entry.lines.size < fastMultiPv && entry.depth < 90) return false
            if (entry.depth >= 12) return true
            if (entry.sourceLabel.contains("Cloud", ignoreCase = true) || entry.sourceLabel.contains("Tablebase", ignoreCase = true)) {
                return true
            }
            val cachedNodes = entry.knodes.toLong() * 1000L
            return cachedNodes >= reqNodes || reqNodes <= DECIDED_MOPUP_NODES
        }

        suspend fun getOrEvalFast(
            fen: String,
            normFen4: String,
            nodesBudget: Long,
            preParsed: BoardState?,
            preLegal: List<ChessMove>?
        ): CloudEvalResult {
            val cached = sharedFastCache[normFen4]
            if (cached != null && isCachedStrongEnough(cached, nodesBudget)) {
                cacheHits++
                return if (cached.lines.size > fastMultiPv) cached.copy(lines = cached.lines.take(fastMultiPv)) else cached
            }
            val res = callbacks.evaluateFast(fen, nodesBudget, fastMultiPv, preParsed, preLegal)
            if (res.lines.isNotEmpty()) {
                val existing = sharedFastCache[normFen4]
                val better = existing == null ||
                    res.depth > existing.depth ||
                    (res.depth == existing.depth && res.knodes >= existing.knodes) ||
                    (res.depth == existing.depth && res.lines.size > existing.lines.size)
                if (better) {
                    sharedFastCache[normFen4] = res
                }
            }
            return res
        }

        // ══════════════════════════════════════════════════════════════════════
        // PASS 1: Fast Pre-Scan (REVERSE order in batch mode for warm Hash reuse)
        // ══════════════════════════════════════════════════════════════════════
        val stepOrder: IntProgression = if (isBatchMode) (total - 1) downTo 0 else 0 until total
        var doneSteps = 0

        for (step in stepOrder) {
            currentCoroutineContext().ensureActive()
            doneSteps++

            val idx = mainIndices[step]
            val node = nodes[idx]
            val parentIdx = node.parentId?.let { idxById[it] } ?: -1
            val parent = if (parentIdx >= 0) nodes[parentIdx] else null

            val repCount = repCountByStep[step]
            val isBookMove = bookFlagByStep[step]
            val childNorm4 = norm4ByStep[step]
            val parentNorm4 = if (parent != null) normalizeFen4(parent.fen) else ""

            if (isBookMove) {
                skippedBook++
            }

            // Layer 1: Reuse valid Lichess [%eval] unless user explicitly toggled "Motorla Yeniden Tara"
            val nodeHasLichess = !forceEngineRescan && node.evaluation?.sourceLabel == "Lichess"
            val parentHasLichess = !forceEngineRescan && parent?.evaluation?.sourceLabel == "Lichess"

            var evalBefore: Evaluation? = parent?.evaluation
            var evalAfter: Evaluation? = node.evaluation
            var displayEval: Evaluation? = node.evaluation
            var bestUci = parent?.bestMoveUci
            var bestSan = parent?.bestMoveSan
            var bestLine = parent?.bestLineUci.orEmpty()
            var refutationPv = node.refutationPvUci
            var secondBestEval: Evaluation? = null
            var curParentState: BoardState? = null
            var curChildState: BoardState? = null
            var usedTablebase = false

            if (isBookMove) {
                if (displayEval == null) {
                    displayEval = parent?.evaluation ?: Evaluation(
                        cp = Evaluation.LICHESS_INITIAL_CP,
                        depth = 1,
                        sourceLabel = "Kitap"
                    )
                }
                cachedNodeId = -1
                cachedNodeResult = null
                prevEvalForBudget = displayEval
                prevParsedNodeId = -1
                prevParsedState = null
                prevParsedLegal = null
                garbageStreak = 0
            } else if (nodeHasLichess && (parentHasLichess || node.lichessJudgment != null)) {
                skippedLichessEval++
                evalBefore = parent?.evaluation
                evalAfter = node.evaluation
                displayEval = node.evaluation
                cachedNodeId = -1
                cachedNodeResult = null
                prevEvalForBudget = displayEval
                prevParsedNodeId = -1
                prevParsedState = null
                prevParsedLegal = null
            } else if (parent != null) {
                val parentState = if (prevParsedNodeId == parent.id && prevParsedState != null) {
                    prevParsedState
                } else {
                    runCatching { ChessRulesEngine.parseFen(parent.fen) }.getOrNull()
                }
                val parentLegal = if (prevParsedNodeId == parent.id && prevParsedLegal != null) {
                    prevParsedLegal
                } else {
                    parentState?.let { ChessRulesEngine.generateLegalMoves(it) }
                }
                curParentState = parentState

                // 2) Forced Single-Legal-Move 0ms Skip
                if (parentLegal != null && parentLegal.size == 1 && parentLegal.first().toUci() == node.uci) {
                    skippedForced++
                    val carriedEval = prevEvalForBudget
                        ?: parent.evaluation
                        ?: Evaluation(cp = 0, depth = 1, sourceLabel = "Zorunlu")
                    evalBefore = carriedEval
                    evalAfter = carriedEval
                    displayEval = carriedEval
                    bestUci = node.uci
                    bestSan = node.san
                    if (parentIdx >= 0 && nodes[parentIdx].bestMoveUci == null) {
                        nodes[parentIdx] = nodes[parentIdx].copy(
                            bestMoveUci = node.uci,
                            bestMoveSan = node.san
                        )
                    }
                    cachedNodeId = -1
                    cachedNodeResult = null
                    prevEvalForBudget = carriedEval
                    prevParsedNodeId = -1
                    prevParsedState = null
                    prevParsedLegal = null
                } else {
                    val childState = if (prevParsedNodeId == node.id && prevParsedState != null) {
                        prevParsedState
                    } else {
                        runCatching { ChessRulesEngine.parseFen(node.fen) }.getOrNull()
                    }
                    val childLegal = if (prevParsedNodeId == node.id && prevParsedLegal != null) {
                        prevParsedLegal
                    } else {
                        childState?.let { ChessRulesEngine.generateLegalMoves(it) }
                    }
                    curChildState = childState

                    // 3) Local/cached Cross-Game Eval pair (canonical FEN4 + Zobrist via callback)
                    val pCloud = if (!forceEngineRescan && node.ply <= 32) callbacks.lookupCachedCloud(parent.fen) else null
                    val cCloud = if (!forceEngineRescan && pCloud != null && node.ply <= 32) callbacks.lookupCachedCloud(node.fen) else null

                    if (pCloud != null && pCloud.lines.isNotEmpty() && cCloud != null && cCloud.lines.isNotEmpty()) {
                        cacheHits++
                        val pTop1 = pCloud.lines.first()
                        val pTop2 = pCloud.lines.getOrNull(1)
                        val cTop1 = cCloud.lines.first()
                        evalBefore = pTop1.evaluation
                        evalAfter = cTop1.evaluation
                        displayEval = cTop1.evaluation
                        bestUci = pTop1.uciMoves.firstOrNull()
                        bestSan = pTop1.sanMoves.firstOrNull()
                        bestLine = pTop1.uciMoves
                        refutationPv = cTop1.uciMoves.take(5)
                        secondBestEval = pTop2?.evaluation
                        if (parentIdx >= 0) {
                            nodes[parentIdx] = nodes[parentIdx].copy(
                                evaluation = nodes[parentIdx].evaluation ?: pTop1.evaluation,
                                bestMoveUci = bestUci,
                                bestMoveSan = bestSan,
                                bestLineUci = bestLine
                            )
                        }
                        cachedNodeId = parent.id
                        cachedNodeResult = pCloud
                        prevEvalForBudget = pTop1.evaluation
                    } else {
                        val isGarbageThrottle = garbageStreak >= GARBAGE_TIME_MIN_STREAK
                        val isDecided = isGarbageThrottle || prevEvalForBudget?.let { ev ->
                            ev.mate != null || abs(ev.cp ?: 0) >= DECIDED_CP_THRESHOLD
                        } == true
                        val activeNodesBudget = when {
                            isGarbageThrottle -> {
                                skippedGarbageTime++
                                DECIDED_MOPUP_NODES
                            }
                            adaptiveBudgetEnabled && !(isBatchMode && preset == BatchAnalysisPreset.FAST) -> {
                                AdaptiveBudgetAllocator.planForPly(
                                    node = node,
                                    parentState = parentState,
                                    childState = childState,
                                    prevEval = prevEvalForBudget,
                                    isBatchMode = isBatchMode,
                                    hybridModeEnabled = hybridNnueEnabled,
                                    budgetScale = thermalBudgetScale
                                ).nodesBudget.coerceAtMost(tacticalNodes * 2)
                            }
                            else -> {
                                val isTacticalPly = node.san.indexOf('+') >= 0 || node.san.indexOf('=') >= 0
                                when {
                                    isDecided -> DECIDED_MOPUP_NODES
                                    isTacticalPly -> (tacticalNodes * thermalBudgetScale).toLong().coerceAtLeast(8_000L)
                                    else -> (baseNodes * thermalBudgetScale).toLong().coerceAtLeast(8_000L)
                                }
                            }
                        }

                        // 4) 0ms Syzygy Tablebase exemption (<=5 pieces in FAST batch, <=7 otherwise)
                        val pTablebase = if (SyzygyTablebaseManager.countPiecesInFen(parent.fen) in 2..tbPieceLimit) {
                            callbacks.lookupTablebase?.invoke(parent.fen)
                        } else null
                        val cachedMatch = cachedNodeResult
                        val pFast = when {
                            pTablebase != null && pTablebase.lines.isNotEmpty() -> {
                                usedTablebase = true
                                skippedTablebase++
                                pTablebase
                            }
                            cachedNodeId == parent.id && cachedMatch != null -> cachedMatch
                            else -> getOrEvalFast(parent.fen, parentNorm4, activeNodesBudget, parentState, parentLegal)
                        }

                        val isChildTerminal = childState != null && childLegal != null && childLegal.isEmpty()
                        val isChildAutoDraw = !isChildTerminal && childState != null && (
                            repCount >= 3 ||
                                ChessRulesEngine.isInsufficientMaterial(childState) ||
                                ChessRulesEngine.isFiftyMoveDraw(childState)
                            )
                        val cFast = when {
                            isChildTerminal && childState != null -> {
                                skippedTerminal++
                                terminalCloudEval(node.fen, childState)
                            }
                            isChildAutoDraw && childState != null -> {
                                skippedTerminal++
                                drawCloudEval(
                                    fen = node.fen,
                                    label = when {
                                        repCount >= 3 -> "3x Tekrar"
                                        ChessRulesEngine.isInsufficientMaterial(childState) -> "Yetersiz Materyal"
                                        else -> "50 Hamle"
                                    }
                                )
                            }
                            cachedNodeId == node.id && cachedMatch != null -> cachedMatch
                            else -> {
                                val cTb = if (SyzygyTablebaseManager.countPiecesInFen(node.fen) in 2..tbPieceLimit) {
                                    callbacks.lookupTablebase?.invoke(node.fen)
                                } else null
                                if (cTb != null && cTb.lines.isNotEmpty()) {
                                    usedTablebase = true
                                    skippedTablebase++
                                    skippedTerminal++
                                    cTb
                                } else {
                                    getOrEvalFast(node.fen, childNorm4, activeNodesBudget, childState, childLegal)
                                }
                            }
                        }

                        val pTop1 = pFast.lines.firstOrNull()
                        val pTop2 = pFast.lines.getOrNull(1)
                        val cTop1 = cFast.lines.firstOrNull()

                        evalBefore = pTop1?.evaluation
                        evalAfter = cTop1?.evaluation
                        displayEval = (if (!forceEngineRescan) node.evaluation?.takeIf { it.sourceLabel.contains("Lichess", ignoreCase = true) } else null)
                            ?: cTop1?.evaluation
                        bestUci = pTop1?.uciMoves?.firstOrNull() ?: bestUci
                        bestSan = pTop1?.sanMoves?.firstOrNull() ?: bestSan
                        bestLine = pTop1?.uciMoves?.takeIf { it.isNotEmpty() } ?: bestLine
                        refutationPv = cTop1?.uciMoves?.take(5).orEmpty()
                        secondBestEval = pTop2?.evaluation

                        if (parentIdx >= 0 && pTop1 != null) {
                            nodes[parentIdx] = nodes[parentIdx].copy(
                                evaluation = nodes[parentIdx].evaluation ?: pTop1.evaluation,
                                bestMoveUci = pTop1.uciMoves.firstOrNull() ?: nodes[parentIdx].bestMoveUci,
                                bestMoveSan = pTop1.sanMoves.firstOrNull() ?: nodes[parentIdx].bestMoveSan,
                                bestLineUci = pTop1.uciMoves.takeIf { it.isNotEmpty() } ?: nodes[parentIdx].bestLineUci
                            )
                        }

                        // Track garbage-time streak (|eval| >= 600 cp for 4+ consecutive plies with no mate swing)
                        val evalForStreak = evalBefore ?: evalAfter
                        val streakCp = evalForStreak?.cp
                        if (evalForStreak != null && evalForStreak.mate == null && streakCp != null && abs(streakCp) >= GARBAGE_TIME_CP_THRESHOLD) {
                            val sign = if (streakCp > 0) 1 else -1
                            if (sign == lastGarbageSign) {
                                garbageStreak++
                            } else {
                                lastGarbageSign = sign
                                garbageStreak = 1
                            }
                        } else {
                            lastGarbageSign = 0
                            garbageStreak = 0
                        }

                        // Pass 2 candidate collection: ONLY userColor moves (when specified), skip garbage-time & tablebase/terminal
                        val isUserMove = userColor == null || node.mover == userColor
                        val prelimWinDrop = if (evalBefore != null && evalAfter != null && bestUci != node.uci) {
                            (evalBefore.moverWinPercent(node.mover) - evalAfter.moverWinPercent(node.mover)).coerceAtLeast(0.0)
                        } else 0.0

                        val decidedNoise = isDecidedPositionNoise(evalBefore, evalAfter, node.mover) || isGarbageThrottle
                        if (decidedNoise && prelimWinDrop >= effectiveWinDropThreshold) {
                            suppressedDecidedNoise++
                        } else if (
                            isUserMove &&
                            prelimWinDrop >= effectiveWinDropThreshold &&
                            !usedTablebase &&
                            !isChildTerminal &&
                            !isChildAutoDraw &&
                            parentIdx >= 0
                        ) {
                            pass2Candidates.add(
                                Pass2Candidate(
                                    nodeIndex = idx,
                                    parentIndex = parentIdx,
                                    prelimWinDrop = prelimWinDrop,
                                    isBook = isBookMove
                                )
                            )
                        }

                        // Reuse evaluated position on next loop step (reverse: parent becomes next child; forward: child becomes next parent)
                        if (isBatchMode) {
                            cachedNodeId = parent.id
                            cachedNodeResult = pFast
                            prevEvalForBudget = evalBefore
                            prevParsedNodeId = parent.id
                            prevParsedState = parentState
                            prevParsedLegal = parentLegal
                        } else {
                            if (!isChildTerminal && !isChildAutoDraw) {
                                cachedNodeId = node.id
                                cachedNodeResult = cFast
                            } else {
                                cachedNodeId = -1
                                cachedNodeResult = null
                            }
                            prevEvalForBudget = evalAfter
                            prevParsedNodeId = node.id
                            prevParsedState = childState
                            prevParsedLegal = childLegal
                        }
                    }
                }
            }

            val matchesBest = bestUci != null && bestUci == node.uci
            val winDropNow = if (evalBefore != null && evalAfter != null) {
                (evalBefore.moverWinPercent(node.mover) - evalAfter.moverWinPercent(node.mover)).coerceAtLeast(0.0)
            } else 0.0

            val canBeBrilliant = !isBookMove && parent != null && node.uci.length >= 4 && (
                matchesBest || winDropNow <= 2.8
                )
            val isSac = if (canBeBrilliant) {
                if (curParentState != null && curChildState != null) {
                    ChessRulesEngine.isGenuineSacrificeFast(curParentState, curChildState, node.uci, node.mover)
                } else {
                    parent?.let { callbacks.isGenuineSacrifice(it.fen, node.fen, node.uci, node.mover) } ?: false
                }
            } else false

            val (quality, loss) = Evaluation.classifyMove(
                mover = node.mover,
                before = evalBefore,
                after = evalAfter,
                secondBestEval = secondBestEval,
                isBook = isBookMove,
                matchesBestUci = matchesBest,
                isSacrifice = isSac,
                lichessJudgment = node.lichessJudgment
            )

            nodes[idx] = node.copy(
                evaluation = displayEval ?: node.evaluation,
                quality = quality,
                cpLoss = loss,
                winDropPct = winDropNow,
                refutationPvUci = refutationPv
            )

            val progressInterval = if (isBatchMode) 12 else 4
            if (doneSteps % progressInterval == 0 || doneSteps == total) {
                onPlyProgress(doneSteps, total, nodes.toList())
            }
        }

        // ══════════════════════════════════════════════════════════════════════
        // PASS 2: Deep Surgical MultiPV=3 Confirmation on Top Player Candidates
        // ══════════════════════════════════════════════════════════════════════
        val selectedPass2 = pass2Candidates
            .sortedWith(
                compareByDescending<Pass2Candidate> { (it.prelimWinDrop * 100.0).roundToInt() }
                    .thenBy { it.nodeIndex }
            )
            .take(effectiveMaxPass2)

        for (cand in selectedPass2) {
            currentCoroutineContext().ensureActive()
            val node = nodes[cand.nodeIndex]
            val parent = nodes[cand.parentIndex]

            val pState = runCatching { ChessRulesEngine.parseFen(parent.fen) }.getOrNull()
            val pLegal = pState?.let { ChessRulesEngine.generateLegalMoves(it) }
            val cState = runCatching { ChessRulesEngine.parseFen(node.fen) }.getOrNull()
            val cLegal = cState?.let { ChessRulesEngine.generateLegalMoves(it) }

            confirmedMistakes++
            pass2Surgical++

            val pConfirm = callbacks.evaluateConfirm(parent.fen, PASS2_MULTIPV, pState, pLegal)
            val cConfirm = callbacks.evaluateConfirm(node.fen, 1, cState, cLegal)

            if (pConfirm.lines.isEmpty() || cConfirm.lines.isEmpty()) continue

            val pTop1 = pConfirm.lines.first()
            val pTop2 = pConfirm.lines.getOrNull(1)
            var cTop1 = cConfirm.lines.first()

            val confirmedWinDrop = (pTop1.evaluation.moverWinPercent(node.mover) - cTop1.evaluation.moverWinPercent(node.mover))
                .coerceAtLeast(0.0)

            // Independent referee cross-check for severe blunder candidates (skip unbatched ONNX in FAST/BALANCED batch)
            val refCb = if (!isBatchMode || preset.allowOnnxInBatch) callbacks.refereeCrossCheck else null
            if (refCb != null && confirmedWinDrop >= 12.0) {
                val verdict = refCb(parent.fen, node.fen, node.uci, node.mover, confirmedWinDrop)
                if (!verdict.confirmedByReferee && verdict.refereeEval != null) {
                    cTop1 = cTop1.copy(evaluation = verdict.refereeEval)
                }
            }

            val finalEvalBefore = pTop1.evaluation
            val finalEvalAfter = cTop1.evaluation
            val finalBestUci = pTop1.uciMoves.firstOrNull() ?: parent.bestMoveUci
            val finalBestSan = pTop1.sanMoves.firstOrNull() ?: parent.bestMoveSan
            val finalBestLine = pTop1.uciMoves.takeIf { it.isNotEmpty() } ?: parent.bestLineUci
            val finalRefutationPv = cTop1.uciMoves.take(5)
            val finalWinDrop = (finalEvalBefore.moverWinPercent(node.mover) - finalEvalAfter.moverWinPercent(node.mover))
                .coerceAtLeast(0.0)

            val matchesBest = finalBestUci != null && finalBestUci == node.uci
            val (finalQuality, finalLoss) = Evaluation.classifyMove(
                mover = node.mover,
                before = finalEvalBefore,
                after = finalEvalAfter,
                secondBestEval = pTop2?.evaluation,
                isBook = cand.isBook,
                matchesBestUci = matchesBest,
                isSacrifice = false,
                lichessJudgment = node.lichessJudgment
            )

            // MultiPV=3 decision classification (Only-Move Miss vs High-Priority Conceptual Error)
            val diagnosis = classifyMultiPvDecision(
                parentLines = pConfirm.lines,
                mover = node.mover,
                actualWinDrop = finalWinDrop
            )
            val isOnlyMove = diagnosis.type == MultiPvDecisionType.ONLY_MOVE_MISS &&
                finalQuality in listOf(MoveQuality.INACCURACY, MoveQuality.MISTAKE, MoveQuality.BLUNDER)
            val isConceptual = diagnosis.type == MultiPvDecisionType.CONCEPTUAL_ERROR &&
                finalQuality in listOf(MoveQuality.MISTAKE, MoveQuality.BLUNDER)
            if (isOnlyMove) onlyMoveMissCount++
            if (isConceptual) conceptualErrorCount++

            // Human findability check (skip unbatched ONNX policy in FAST/BALANCED batch)
            val onnxProb = if ((!isBatchMode || preset.allowOnnxInBatch) && finalBestUci != null && finalQuality in listOf(MoveQuality.INACCURACY, MoveQuality.MISTAKE, MoveQuality.BLUNDER)) {
                callbacks.estimateHumanPolicy?.invoke(parent.fen, finalBestUci)
            } else null
            val humanScore = computeHumanFindabilityScore(
                onnxPolicyProbability = onnxProb,
                diagnosis = diagnosis,
                bestMoveSan = finalBestSan,
                refutationPvSize = finalRefutationPv.size,
                bestLineSize = finalBestLine.size
            )

            // Update parent with surgical MultiPV=3 best move & PV
            nodes[cand.parentIndex] = nodes[cand.parentIndex].copy(
                evaluation = finalEvalBefore,
                bestMoveUci = finalBestUci,
                bestMoveSan = finalBestSan,
                bestLineUci = finalBestLine
            )

            // Update child with confirmed eval, quality, MultiPV=3 flags, refutation PV & human findability
            val displayEval = (if (!forceEngineRescan) node.evaluation?.takeIf { it.sourceLabel.contains("Lichess", ignoreCase = true) } else null)
                ?: finalEvalAfter
            nodes[cand.nodeIndex] = node.copy(
                evaluation = displayEval,
                quality = finalQuality,
                cpLoss = finalLoss,
                winDropPct = finalWinDrop,
                multiPvSpreadCp = diagnosis.spreadCp12,
                multiPvBestGapWinPct = diagnosis.bestGapWinPct12,
                isOnlyMoveMiss = isOnlyMove,
                isConceptualError = isConceptual,
                refutationPvUci = finalRefutationPv,
                humanFindabilityScore = humanScore
            )
        }

        if (selectedPass2.isNotEmpty()) {
            onPlyProgress(total, total, nodes.toList())
        }

        return ScanStats(
            totalPlies = total,
            skippedBookPlies = skippedBook,
            skippedForcedPlies = skippedForced,
            skippedTerminalPlies = skippedTerminal,
            skippedTablebasePlies = skippedTablebase,
            skippedLichessEvalPlies = skippedLichessEval,
            skippedGarbageTimePlies = skippedGarbageTime,
            suppressedDecidedNoisePlies = suppressedDecidedNoise,
            cacheHitPlies = cacheHits,
            confirmedMistakePlies = confirmedMistakes,
            pass2SurgicalPlies = pass2Surgical,
            onlyMoveMissCount = onlyMoveMissCount,
            conceptualErrorCount = conceptualErrorCount,
            pass1MultiPvUsed = fastMultiPv
        )
    }

    private fun terminalCloudEval(fen: String, state: BoardState): CloudEvalResult {
        val inCheck = ChessRulesEngine.isInCheck(state, state.sideToMove)
        val eval = if (inCheck) {
            val whiteWins = state.sideToMove == PieceColor.BLACK
            Evaluation(
                cp = if (whiteWins) 10_000 else -10_000,
                mate = if (whiteWins) 1 else -1,
                depth = 99,
                sourceLabel = "Mat"
            )
        } else {
            Evaluation(cp = 0, mate = null, depth = 99, sourceLabel = "Pat")
        }
        return CloudEvalResult(
            fen = fen,
            depth = 99,
            knodes = 0,
            lines = listOf(
                EngineLine(
                    pvRank = 1,
                    uciMoves = emptyList(),
                    sanMoves = emptyList(),
                    evaluation = eval,
                    styleTag = if (inCheck) "Mat" else "Pat"
                )
            ),
            sourceLabel = eval.sourceLabel
        )
    }

    private fun drawCloudEval(fen: String, label: String): CloudEvalResult {
        val eval = Evaluation(cp = 0, mate = null, depth = 99, sourceLabel = label)
        return CloudEvalResult(
            fen = fen,
            depth = 99,
            knodes = 0,
            lines = listOf(
                EngineLine(
                    pvRank = 1,
                    uciMoves = emptyList(),
                    sanMoves = emptyList(),
                    evaluation = eval,
                    styleTag = label
                )
            ),
            sourceLabel = label
        )
    }
}
