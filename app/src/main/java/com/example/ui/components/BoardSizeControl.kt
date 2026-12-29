package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.PhotoSizeSelectSmall
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ActionBlueAccent
import com.example.ui.theme.ActionBlueContainer
import com.example.ui.theme.AppMotion
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

/**
 * 3-stage cyclic chessboard size preference shared across every board screen in ChessLens:
 * Tam Ekran (FULL) -> Orta (MEDIUM) -> Küçük (COMPACT) -> Tam Ekran (FULL).
 */
enum class BoardSizeMode(
    val label: String,
    val shortLabel: String,
    val widthFraction: Float,
    val heightFraction: Float
) {
    FULL("Tam Ekran", "Tam", widthFraction = 1.00f, heightFraction = 0.56f),
    MEDIUM("Orta", "Orta", widthFraction = 0.84f, heightFraction = 0.40f),
    COMPACT("Küçük", "Küçük", widthFraction = 0.66f, heightFraction = 0.27f);

    fun next(): BoardSizeMode = when (this) {
        FULL -> MEDIUM
        MEDIUM -> COMPACT
        COMPACT -> FULL
    }

    val icon: ImageVector
        get() = when (this) {
            FULL -> Icons.Default.Fullscreen
            MEDIUM -> Icons.Default.AspectRatio
            COMPACT -> Icons.Default.PhotoSizeSelectSmall
        }
}

/**
 * Deterministic board layout result calculated from BOTH container width and height.
 */
@Immutable
data class ResponsiveBoardMetrics(
    val boardSize: Dp,
    val needsVerticalScroll: Boolean,
    val maxSafeSide: Dp,
    val coordLabelScale: Float
)

/**
 * Shared smart chessboard sizer used by every board screen in ChessLens.
 *
 * Guarantees:
 * - Board side never exceeds min(maxWidth - horizontalPadding, availableHeightForBoard).
 * - User [userSizeMode] multiplier only scales down inside that safe ceiling.
 * - On very short, split-screen, or high-fontScale screens where remaining vertical space falls
 *   below [minBoardSize], the board is preserved at a playable minimum and [needsVerticalScroll]
 *   becomes true so the screen scrolls cleanly instead of crushing the board or clipping buttons.
 * - Never returns zero or negative dimensions.
 */
fun calculateSafeBoardSize(
    maxWidth: Dp,
    maxHeight: Dp,
    horizontalPadding: Dp = 16.dp,
    reservedVertical: Dp = 0.dp,
    userSizeMode: BoardSizeMode = BoardSizeMode.FULL,
    minBoardSize: Dp = 240.dp,
    maxBoardSize: Dp = 560.dp,
    fontScale: Float = 1f
): ResponsiveBoardMetrics {
    val safeFontScale = fontScale.coerceIn(1.0f, 1.45f)
    val effectiveMax = maxBoardSize.coerceAtLeast(160.dp)
    val effectiveMin = minBoardSize.coerceIn(160.dp, effectiveMax)

    val safeWidth = (maxWidth - horizontalPadding.coerceAtLeast(0.dp)).coerceAtLeast(0.dp)
    val scaledReserve = (reservedVertical.value.coerceAtLeast(0f) * safeFontScale).dp
    val hasBoundedHeight = maxHeight != androidx.compose.ui.unit.Dp.Infinity && maxHeight.value.isFinite()
    val safeHeight = if (hasBoundedHeight) {
        (maxHeight - scaledReserve).coerceAtLeast(0.dp)
    } else {
        effectiveMax
    }

    val rawCeiling = minOf(safeWidth, safeHeight).coerceAtMost(effectiveMax)
    val hardWidthFloor = if (safeWidth > 0.dp) minOf(effectiveMin, safeWidth) else 160.dp
    val needsScroll = hasBoundedHeight &&
        (safeHeight < effectiveMin || (safeFontScale >= 1.25f && safeHeight < effectiveMin + 24.dp))

    val safeCeiling = if (needsScroll) {
        minOf(safeWidth, maxOf(hardWidthFloor, safeHeight)).coerceAtMost(effectiveMax)
    } else {
        rawCeiling.coerceAtLeast(hardWidthFloor)
    }

    val scaledTarget = (safeCeiling.value * userSizeMode.widthFraction).dp
    val clampedBoard = scaledTarget
        .coerceAtMost(safeCeiling)
        .coerceAtLeast(
            if (userSizeMode == BoardSizeMode.FULL) hardWidthFloor
            else minOf(hardWidthFloor, safeCeiling * userSizeMode.widthFraction).coerceAtLeast(160.dp)
        )
        .coerceAtLeast(160.dp)

    val labelScale = (clampedBoard.value / 360f).coerceIn(0.82f, 1.15f)
    return ResponsiveBoardMetrics(
        boardSize = clampedBoard,
        needsVerticalScroll = needsScroll,
        maxSafeSide = rawCeiling.coerceAtLeast(0.dp),
        coordLabelScale = labelScale
    )
}

/**
 * Computes a spring-animated square board side [Dp] from available container width/height and [mode].
 */
@Composable
fun rememberAnimatedBoardSide(
    mode: BoardSizeMode,
    maxWidth: Dp,
    maxHeight: Dp,
    horizontalPadding: Dp = 16.dp,
    reservedVertical: Dp = 0.dp,
    minSide: Dp = 176.dp,
    maxSide: Dp = 560.dp,
    label: String = "boardSizeMode"
): State<Dp> {
    val fontScale = LocalDensity.current.fontScale
    val metrics = calculateSafeBoardSize(
        maxWidth = maxWidth,
        maxHeight = maxHeight,
        horizontalPadding = horizontalPadding,
        reservedVertical = reservedVertical,
        userSizeMode = mode,
        minBoardSize = minSide,
        maxBoardSize = maxSide,
        fontScale = fontScale
    )

    return animateDpAsState(
        targetValue = metrics.boardSize,
        animationSpec = AppMotion.BoardResizeSpring,
        label = label
    )
}

/**
 * Minimalist, 48.dp touch-target cyclic button that switches the board between
 * Tam Ekran -> Orta -> Küçük on repeated taps, with haptic feedback and long-press tooltip.
 */
@Composable
fun BoardSizeCycleButton(
    mode: BoardSizeMode,
    onCycle: () -> Unit,
    modifier: Modifier = Modifier,
    compactPill: Boolean = true,
    showLabel: Boolean = true,
    accentColor: Color = ActionBlueAccent,
    testTagName: String = "board_size_cycle_button"
) {
    val haptics = LocalHapticFeedback.current
    val nextMode = mode.next()
    val isModified = mode != BoardSizeMode.FULL

    ActionTooltipBox(
        title = "Tahta Boyutu: ${mode.label}",
        description = "Arka arkaya dokundukça tahta boyutunu değiştirir: Tam Ekran → Orta → Küçük. Sonraki: ${nextMode.label}.",
        modifier = modifier
    ) {
        Surface(
            color = if (isModified) ActionBlueContainer else if (showLabel) LichessSurfaceElevated else Color.Transparent,
            border = if (showLabel || isModified) {
                BorderStroke(
                    width = 0.9.dp,
                    color = if (isModified) accentColor.copy(alpha = 0.55f) else LichessBorder
                )
            } else null,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .springPressScale(0.92f)
                .clip(RoundedCornerShape(10.dp))
                .clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCycle()
                }
                .testTag(testTagName)
        ) {
            Row(
                modifier = if (showLabel) {
                    Modifier
                        .heightIn(min = 34.dp)
                        .padding(horizontal = if (compactPill) 8.dp else 10.dp, vertical = 5.dp)
                } else {
                    Modifier
                        .size(34.dp)
                        .padding(4.dp)
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (showLabel) 4.dp else 0.dp, Alignment.CenterHorizontally)
            ) {
                AnimatedContent(
                    targetState = mode,
                    transitionSpec = {
                        (scaleIn(initialScale = 0.78f, animationSpec = AppMotion.iosFloatTween(150)) +
                            fadeIn(AppMotion.iosFloatTween(140))) togetherWith
                            (scaleOut(targetScale = 0.82f, animationSpec = AppMotion.iosFloatTween(110)) +
                                fadeOut(AppMotion.iosFloatTween(110)))
                    },
                    label = "boardSizeIconAnim"
                ) { target ->
                    Icon(
                        imageVector = target.icon,
                        contentDescription = "Tahta boyutu: ${target.label}",
                        tint = if (target != BoardSizeMode.FULL) accentColor else TextPrimary,
                        modifier = Modifier.size(if (showLabel) 16.dp else 20.dp)
                    )
                }
                if (showLabel) {
                    if (compactPill) {
                        Text(
                            text = mode.shortLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isModified) accentColor else TextMuted,
                            maxLines = 1
                        )
                    } else {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isModified) accentColor else TextPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
