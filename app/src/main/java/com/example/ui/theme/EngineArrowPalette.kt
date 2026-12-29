package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Single source of truth for MultiPV engine move arrows on [com.example.ui.components.ChessBoardView]
 * and matching variant rank indicators in [com.example.ui.screens.AnalysisScreen].
 *
 * Uses a single cohesive blue tonal family with stepped luminance, opacity, shaft thickness,
 * and arrowhead geometry so Rank 1 (best engine move) always dominates visually, while staying
 * clearly separated from semantic red blunder arrows and warm amber threat arrows.
 */
@Immutable
data class EngineArrowStyle(
    val rank: Int,
    val baseColor: Color,
    val arrowAlpha: Float,
    val shaftWidthRatio: Float,
    val headLengthRatio: Float,
    val headHalfWidthRatio: Float,
    val haloAlpha: Float
) {
    /** Exact color rendered on the board canvas for this MultiPV rank. */
    val arrowColor: Color get() = baseColor.copy(alpha = arrowAlpha)

    /** Left accent stripe color in the MultiPV variant row (matches arrow opacity). */
    val stripeColor: Color get() = baseColor.copy(alpha = arrowAlpha)

    /** Rank pill background tint in the MultiPV variant row. */
    val badgeFillColor: Color get() = baseColor.copy(alpha = (arrowAlpha * 0.28f).coerceIn(0.14f, 0.32f))

    /** Rank pill border stroke in the MultiPV variant row. */
    val badgeBorderColor: Color get() = baseColor.copy(alpha = (arrowAlpha * 0.85f).coerceIn(0.28f, 0.90f))

    /** Crisp foreground ink for rank numeral text in dark/light theme variant rows. */
    val badgeTextColor: Color get() = if (rank == 1) Color(0xFFFFFFFF) else baseColor.copy(alpha = (arrowAlpha + 0.30f).coerceAtMost(0.96f))

    /** Mini board badge fill color inside/near the arrowhead for multi-arrow disambiguation. */
    val boardBadgeFillColor: Color get() = baseColor.copy(alpha = (arrowAlpha + 0.16f).coerceAtMost(0.96f))
}

object EngineArrowPalette {
    /** Primary vivid royal blue used for Rank 1 best move and active "Oklar" indicator. */
    val PrimaryBlue: Color = Color(0xFF1D63ED)
    val SecondaryBlue: Color = Color(0xFF428BF9)
    val TertiaryBlue: Color = Color(0xFF7CB7FF)
    val SubtleBlue: Color = Color(0xFFA8D0FF)

    /** Distinct high-contrast semantic colors separated from the blue MultiPV family. */
    val BlunderArrowRed: Color = Color(0xEBDC2626)
    val BlunderContrastRim: Color = Color(0xCCFEE2E2)
    val ThreatArrowAmber: Color = Color(0xDFF59E0B)

    /** Temporary interaction focus/dim multipliers when hovering or tapping a candidate line. */
    const val FOCUSED_ALPHA: Float = 0.96f
    const val FOCUSED_WIDTH_MULTIPLIER: Float = 1.08f
    const val DIMMED_ALPHA_MULTIPLIER: Float = 0.30f

    private val RANK_1 = EngineArrowStyle(
        rank = 1,
        baseColor = PrimaryBlue,
        arrowAlpha = 0.92f,
        shaftWidthRatio = 0.165f,
        headLengthRatio = 0.40f,
        headHalfWidthRatio = 0.235f,
        haloAlpha = 0.38f
    )

    private val RANK_2 = EngineArrowStyle(
        rank = 2,
        baseColor = SecondaryBlue,
        arrowAlpha = 0.62f,
        shaftWidthRatio = 0.130f,
        headLengthRatio = 0.34f,
        headHalfWidthRatio = 0.195f,
        haloAlpha = 0.22f
    )

    private val RANK_3 = EngineArrowStyle(
        rank = 3,
        baseColor = TertiaryBlue,
        arrowAlpha = 0.38f,
        shaftWidthRatio = 0.102f,
        headLengthRatio = 0.29f,
        headHalfWidthRatio = 0.162f,
        haloAlpha = 0.14f
    )

    private val RANK_4_PLUS = EngineArrowStyle(
        rank = 4,
        baseColor = SubtleBlue,
        arrowAlpha = 0.22f,
        shaftWidthRatio = 0.080f,
        headLengthRatio = 0.25f,
        headHalfWidthRatio = 0.138f,
        haloAlpha = 0.08f
    )

    /** Returns the stepped blue [EngineArrowStyle] for a 1-based MultiPV rank. */
    fun forRank(rank: Int): EngineArrowStyle = when {
        rank <= 1 -> RANK_1
        rank == 2 -> RANK_2
        rank == 3 -> RANK_3
        else -> RANK_4_PLUS.copy(rank = rank)
    }

    /**
     * Resolves draw-time Z-order priority (lower values are drawn first / underneath;
     * higher values are drawn last / on top).
     *
     * Guarantees:
     *  - Rank 4+ < Rank 3 < Rank 2 < Threat < Rank 1 < Blunder < Focused Rank
     */
    fun drawOrderPriority(pvRank: Int?, isBlunder: Boolean, isFocused: Boolean): Int {
        if (isFocused) return 100
        if (isBlunder) return 85
        if (pvRank == null) return 60
        return when {
            pvRank <= 1 -> 80
            pvRank == 2 -> 40
            pvRank == 3 -> 25
            else -> (20 - pvRank).coerceAtLeast(1)
        }
    }
}
