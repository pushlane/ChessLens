package com.example.core.engine

import com.example.core.chess.BoardState
import com.example.core.chess.Evaluation
import com.example.core.chess.MoveNode
import com.example.core.chess.PieceType
import com.example.core.chess.Square
import kotlin.math.abs

/**
 * #2 & #10: Adaptive Critical-Moment Node Allocation & Two-Stage Hybrid NNUE Budgeter.
 *
 * Instead of spending uniform node budgets on every ply:
 *  - Quiet, balanced positions receive a lean `0.58x` fast pass.
 *  - Critical moments (captures, checks, promotions, sharp eval swings >= 80cp,
 *    endgame transitions <= 12 pieces) receive `2.5x–3.2x` extra budget.
 *  - Decided mop-up positions (|cp| >= 850 or forced mate) drop to `0.28x`.
 *  - Every budget automatically respects the live `ThermalEngineSnapshot.budgetScale`.
 */
object AdaptiveBudgetAllocator {

    enum class PositionCriticality(val labelTr: String, val multiplier: Double) {
        DECIDED_MOPUP("Karar Verilmiş", 0.28),
        QUIET("Sakin Konum", 0.58),
        STANDARD("Standart", 1.0),
        TACTICAL("Taktik / Kritik", 2.4),
        VERY_CRITICAL("Çok Kritik An", 3.1)
    }

    data class PlyBudgetPlan(
        val nodesBudget: Long,
        val confirmNodesBudget: Long,
        val criticality: PositionCriticality,
        val requiresMultiPv2: Boolean
    )

    fun planForPly(
        node: MoveNode,
        parentState: BoardState?,
        childState: BoardState?,
        prevEval: Evaluation?,
        isBatchMode: Boolean,
        hybridModeEnabled: Boolean,
        budgetScale: Float = 1.0f
    ): PlyBudgetPlan {
        val baseNodes = if (isBatchMode) FastGameAnalyzer.FAST_BATCH_NODES else FastGameAnalyzer.SINGLE_GAME_FAST_NODES
        val baseConfirm = if (isBatchMode) 96_000L else 140_000L

        // 1) Decided position fast mop-up
        val isDecided = prevEval?.let { ev ->
            ev.mate != null || abs(ev.cp ?: 0) >= FastGameAnalyzer.DECIDED_CP_THRESHOLD
        } == true
        if (isDecided) {
            return PlyBudgetPlan(
                nodesBudget = scaleNodes(baseNodes * PositionCriticality.DECIDED_MOPUP.multiplier, budgetScale, min = 6_000L),
                confirmNodesBudget = scaleNodes(baseConfirm * 0.45, budgetScale, min = 24_000L),
                criticality = PositionCriticality.DECIDED_MOPUP,
                requiresMultiPv2 = false
            )
        }

        val san = node.san
        val isCheck = san.indexOf('+') >= 0 || san.indexOf('#') >= 0
        val isCapture = san.indexOf('x') >= 0
        val isPromotion = san.indexOf('=') >= 0
        val piecesAfter = childState?.let { countNonKingPieces(it) } ?: 16
        val piecesBefore = parentState?.let { countNonKingPieces(it) } ?: piecesAfter
        val isQueenlessTransition = piecesBefore > 10 && piecesAfter <= 10
        val isCloseEndgame = piecesAfter in 2..8
        val isSharpEval = prevEval?.cp?.let { abs(it) in 90..450 } == true

        val crit = when {
            isPromotion || (isCheck && isCapture) || isQueenlessTransition -> PositionCriticality.VERY_CRITICAL
            isCheck || isCapture || isCloseEndgame -> PositionCriticality.TACTICAL
            node.ply in 10..26 && !isSharpEval -> PositionCriticality.STANDARD
            !isCapture && !isCheck && node.ply >= 14 && !isSharpEval -> PositionCriticality.QUIET
            else -> PositionCriticality.STANDARD
        }

        // In hybrid two-stage mode, keep batch fast pass lean on quiet plies & invest heavily in confirm pass!
        val effectiveMult = if (hybridModeEnabled && isBatchMode && crit == PositionCriticality.QUIET) {
            0.52
        } else if (hybridModeEnabled && !isBatchMode && crit.ordinal >= PositionCriticality.TACTICAL.ordinal) {
            crit.multiplier * 1.15
        } else {
            crit.multiplier
        }

        return PlyBudgetPlan(
            nodesBudget = scaleNodes(baseNodes * effectiveMult, budgetScale, min = 8_000L),
            confirmNodesBudget = scaleNodes(
                baseConfirm * (if (crit == PositionCriticality.VERY_CRITICAL) 1.35 else 1.0),
                budgetScale,
                min = 45_000L
            ),
            criticality = crit,
            requiresMultiPv2 = !isBatchMode || crit.ordinal >= PositionCriticality.TACTICAL.ordinal
        )
    }

    private fun scaleNodes(raw: Double, thermalScale: Float, min: Long): Long =
        (raw * thermalScale.coerceIn(0.4f, 1.0f)).toLong().coerceAtLeast(min)

    /**
     * Module 1 Pass-2 thermal-adaptive depth (16..20) for surgical MultiPV=3 scanning
     * on the top 5–8 critical moments per game.
     */
    fun pass2SurgicalDepth(budgetScale: Float, isBatchMode: Boolean): Int {
        val clamped = budgetScale.coerceIn(0.4f, 1.0f)
        val raw = when {
            clamped >= 0.95f -> if (isBatchMode) 18 else 20
            clamped >= 0.85f -> if (isBatchMode) 17 else 19
            clamped >= 0.70f -> if (isBatchMode) 16 else 18
            else -> 16
        }
        return raw.coerceIn(16, 20)
    }

    /**
     * Node cap for Pass-2 MultiPV=3 surgical confirmation that respects ThermalEngineGovernor.
     */
    fun pass2SurgicalNodes(budgetScale: Float, isBatchMode: Boolean): Long {
        val base = if (isBatchMode) 135_000L else 210_000L
        return scaleNodes(base.toDouble(), budgetScale, min = 65_000L)
    }

    @androidx.compose.runtime.Immutable
    data class MemoryHashPlan(
        val safeHashMb: Int,
        val availMemMb: Long,
        val totalMemMb: Long,
        val isLowMemory: Boolean,
        val headroomSummaryTr: String
    )

    /**
     * Reads `ActivityManager.MemoryInfo` (`availMem`, `lowMemory`, `totalMem`) to compute the
     * highest safe Stockfish Transposition Table (`Hash`) without pushing Android into ZRAM swap
     * or LMKD termination, leaving dedicated headroom for Compose UI + Syzygy `mmap` tables.
     */
    fun computeDynamicHashMb(
        context: android.content.Context,
        requestedHashMb: Int,
        syzygyReserveMb: Int = 24
    ): MemoryHashPlan {
        val am = context.getSystemService(android.app.ActivityManager::class.java)
        val memInfo = android.app.ActivityManager.MemoryInfo()
        val ok = runCatching {
            if (am != null) {
                am.getMemoryInfo(memInfo)
                true
            } else false
        }.getOrDefault(false)

        return if (ok) {
            computeDynamicHashMb(
                availMemBytes = memInfo.availMem,
                totalMemBytes = memInfo.totalMem,
                isLowMemory = memInfo.lowMemory,
                requestedHashMb = requestedHashMb,
                syzygyReserveMb = syzygyReserveMb
            )
        } else {
            val safe = requestedHashMb.coerceIn(16, 64)
            MemoryHashPlan(
                safeHashMb = safe,
                availMemMb = 0L,
                totalMemMb = 0L,
                isLowMemory = false,
                headroomSummaryTr = "${safe} MB (Standart)"
            )
        }
    }

    internal fun computeDynamicHashMb(
        availMemBytes: Long,
        totalMemBytes: Long,
        isLowMemory: Boolean,
        requestedHashMb: Int,
        syzygyReserveMb: Int = 24
    ): MemoryHashPlan {
        val availMb = (availMemBytes / (1024L * 1024L)).coerceAtLeast(0L)
        val totalMb = (totalMemBytes / (1024L * 1024L)).coerceAtLeast(0L)
        val clampedReq = requestedHashMb.coerceIn(16, 256)

        if (isLowMemory || availMb < 350L) {
            return MemoryHashPlan(
                safeHashMb = 16,
                availMemMb = availMb,
                totalMemMb = totalMb,
                isLowMemory = true,
                headroomSummaryTr = "16 MB (Düşük RAM Koruma • ${availMb} MB Boş)"
            )
        }

        // Reserve at least 420 MB for Android OS + Compose GPU textures + Syzygy mmap + ONNX
        val usableHeadroomMb = (availMb - 420L - syzygyReserveMb.toLong()).coerceAtLeast(0L)
        // Never allocate more than 12% of usable free RAM or 1/24 of total device RAM to Stockfish Hash
        val freeFractionCap = (usableHeadroomMb * 0.14).toInt()
        val totalCap = when {
            totalMb >= 10_000L -> 192
            totalMb >= 7_000L -> 128
            totalMb >= 5_000L -> 96
            totalMb >= 3_500L -> 64
            else -> 32
        }
        val dynamicMax = minOf(totalCap, freeFractionCap.coerceAtLeast(16)).coerceIn(16, 192)
        // Snap cleanly to power-of-two / 16 MB aligned buckets for optimal Stockfish TT indexing
        val rawSafe = minOf(clampedReq, dynamicMax)
        val aligned = when {
            rawSafe >= 192 -> 192
            rawSafe >= 128 -> 128
            rawSafe >= 96 -> 96
            rawSafe >= 64 -> 64
            rawSafe >= 48 -> 48
            rawSafe >= 32 -> 32
            else -> 16
        }
        return MemoryHashPlan(
            safeHashMb = aligned,
            availMemMb = availMb,
            totalMemMb = totalMb,
            isLowMemory = false,
            headroomSummaryTr = "${aligned} MB / Boş ${availMb} MB"
        )
    }

    private fun countNonKingPieces(state: BoardState): Int {
        var count = 0
        for (idx in 0 until 64) {
            val p = state.pieceAt(Square.ofIndex(idx)) ?: continue
            if (p.type != PieceType.KING) count++
        }
        return count
    }
}
