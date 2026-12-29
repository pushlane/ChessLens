package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.graphics.nativeCanvas
import com.example.core.chess.Evaluation
import com.example.core.chess.MoveNode
import com.example.core.chess.MoveQuality
import com.example.core.chess.computeGamePhaseDivisions
import com.example.ui.theme.ActionBlueAccent
import com.example.ui.theme.AppMotion
import com.example.ui.theme.EvalBarBlack
import com.example.ui.theme.EvalBarWhite
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalBookGold
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlin.math.abs
import kotlin.math.roundToInt

private val EVAL_BAR_SHAPE = RoundedCornerShape(8.dp)
private val EVAL_LABEL_PILL_SHAPE = RoundedCornerShape(4.dp)
private val CHART_GUIDE_DASH = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
private val CHART_LINE_STROKE = Stroke(width = 2.4f, cap = StrokeCap.Round)

private fun formatCompactEval(evaluation: Evaluation?): String {
    if (evaluation == null) return "0.0"
    evaluation.mate?.let { m ->
        return if (m > 0) "M$m" else "-M${abs(m)}"
    }
    val cp = evaluation.cp ?: return "0.0"
    val absCp = abs(cp)
    if (absCp <= 4) return "0.0"
    val sign = if (cp > 0) "+" else "-"
    if (absCp >= 1000) {
        val whole = (absCp + 50) / 100
        return "$sign$whole"
    }
    val tenths = (absCp + 5) / 10
    val whole = tenths / 10
    val frac = tenths % 10
    return "$sign$whole.$frac"
}

/**
 * GPU-accelerated Vertical Evaluation Bar that ALWAYS follows board orientation:
 * - Defers animatedWhiteFracState.value strictly into graphicsLayer (zero recomposition per frame!).
 * - Zero-Formatter compact score display + subtle 25%/50%/75% precision ticks + crisp label contrast pill.
 */
@Composable
fun VerticalEvalBar(
    evaluation: Evaluation?,
    flipped: Boolean,
    modifier: Modifier = Modifier,
    barWidth: androidx.compose.ui.unit.Dp = 22.dp
) {
    val targetWhiteFrac = (evaluation?.barFraction() ?: 0.5f).coerceIn(0.03f, 0.97f)
    val animatedWhiteFracState = animateFloatAsState(
        targetValue = targetWhiteFrac,
        animationSpec = AppMotion.SmoothFloatSpring,
        label = "evalBarFrac"
    )
    val scoreText = remember(evaluation) { formatCompactEval(evaluation) }
    val whiteAhead = (evaluation?.mate?.let { it > 0 } ?: ((evaluation?.cp ?: 0) >= 0))

    val labelAtBottom = (whiteAhead && !flipped) || (!whiteAhead && flipped)
    val labelAlignment = if (labelAtBottom) Alignment.BottomCenter else Alignment.TopCenter
    val labelColor = if (whiteAhead) Color(0xFF141111) else Color(0xFFF5ECEA)
    val labelBacking = if (whiteAhead) Color(0x1E000000) else Color(0x28FFFFFF)

    Box(
        modifier = modifier
            .width(barWidth)
            .clip(EVAL_BAR_SHAPE)
            .background(EvalBarBlack)
            .border(1.dp, LichessBorder, EVAL_BAR_SHAPE)
            .semantics { contentDescription = "Değerlendirme çubuğu: $scoreText" }
            .testTag("vertical_eval_bar")
    ) {
        // White fill anchored at bottom when !flipped (pivotY = 1f) or top when flipped (pivotY = 0f).
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleY = animatedWhiteFracState.value.coerceIn(0.03f, 0.97f)
                    transformOrigin = TransformOrigin(0.5f, if (flipped) 0f else 1f)
                }
                .background(EvalBarWhite)
        )

        // Subtle 25% & 75% micro-ticks + luminous 0.0 equilibrium line
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawLine(
                color = Color(0x45808080),
                start = Offset(w * 0.25f, h * 0.25f),
                end = Offset(w * 0.75f, h * 0.25f),
                strokeWidth = 1f
            )
            drawLine(
                color = Color(0x45808080),
                start = Offset(w * 0.25f, h * 0.75f),
                end = Offset(w * 0.75f, h * 0.75f),
                strokeWidth = 1f
            )
            drawLine(
                color = ActionBlueAccent.copy(alpha = 0.75f),
                start = Offset(0f, h * 0.5f),
                end = Offset(w, h * 0.5f),
                strokeWidth = 1.6f
            )
        }

        Box(
            modifier = Modifier
                .align(labelAlignment)
                .padding(vertical = 4.dp, horizontal = 1.dp)
                .clip(EVAL_LABEL_PILL_SHAPE)
                .background(labelBacking)
                .padding(horizontal = 0.5.dp, vertical = 1.dp)
        ) {
            Text(
                text = scoreText,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 8.sp,
                letterSpacing = (-0.5).sp,
                fontWeight = FontWeight.ExtraBold,
                color = labelColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Immutable
private data class ChartPointMeta(
    val prob: Float,
    val nodeId: Int,
    val quality: MoveQuality
)

/**
 * Dual-layer GPU-cached Evaluation Chart:
 *  - Layer 1 (drawWithCache): Caches gradients, fill paths, eval curve, ±3 dashed guide lines & critical dots
 *    so scrubbing across moves never rebuilds Path or Brush objects.
 *  - Layer 2 (Canvas): Reads smoothActiveIdxState.value in DrawScope (zero recomposition per frame)
 *    and supports both tap & smooth horizontal drag scrubbing with haptics!
 */
@Composable
fun EvalChart(
    nodes: List<MoveNode>,
    currentNodeId: Int,
    onSelectNode: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val mainNodes = remember(nodes) { nodes.filter { !it.isVariation } }
    if (mainNodes.size < 2) return

    val haptic = LocalHapticFeedback.current
    val currentOnSelect by rememberUpdatedState(onSelectNode)

    val pointMeta = remember(mainNodes) {
        mainNodes.map { n ->
            ChartPointMeta(
                prob = (n.evaluation?.barFraction() ?: 0.5f).coerceIn(0.02f, 0.98f),
                nodeId = n.id,
                quality = n.quality
            )
        }
    }
    val phaseDivisions = remember(mainNodes) {
        computeGamePhaseDivisions(mainNodes)
    }
    val phaseLabelPaint = remember {
        Paint().apply {
            isAntiAlias = true
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = android.graphics.Color.argb(175, 224, 194, 126)
        }
    }

    val activeIdx = remember(mainNodes, currentNodeId) {
        mainNodes.indexOfFirst { it.id == currentNodeId }.coerceAtLeast(0)
    }
    val activeNode = mainNodes.getOrNull(activeIdx)
    val activeMoveLabel = remember(activeNode, activeIdx) {
        if (activeNode == null || activeIdx == 0) "Başlangıç"
        else {
            val evalStr = activeNode.evaluation?.let { formatCompactEval(it) }
            if (evalStr != null) "#${activeNode.ply} • $evalStr" else "#${activeNode.ply}"
        }
    }
    val smoothActiveIdxState = animateFloatAsState(
        targetValue = activeIdx.toFloat(),
        animationSpec = AppMotion.SmoothFloatSpring,
        label = "evalChartCursor"
    )

    Surface(
        color = LichessSurface,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, LichessBorder, RoundedCornerShape(12.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Değerlendirme Grafiği",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = LichessSurfaceElevated,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = activeMoveLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = ActionBlueAccent,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "${mainNodes.size - 1} hamle",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .padding(top = 6.dp)
                    .pointerInput(mainNodes) {
                        detectTapGestures { offset ->
                            if (mainNodes.size < 2 || size.width <= 0) return@detectTapGestures
                            val ratio = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val idx = (ratio * (mainNodes.size - 1)).roundToInt().coerceIn(0, mainNodes.lastIndex)
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnSelect(mainNodes[idx].id)
                        }
                    }
                    .pointerInput(mainNodes) {
                        var lastScrubIdx = -1
                        detectHorizontalDragGestures(
                            onDragEnd = { lastScrubIdx = -1 },
                            onDragCancel = { lastScrubIdx = -1 }
                        ) { change, _ ->
                            if (mainNodes.size < 2 || size.width <= 0) return@detectHorizontalDragGestures
                            change.consume()
                            val ratio = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val idx = (ratio * (mainNodes.size - 1)).roundToInt().coerceIn(0, mainNodes.lastIndex)
                            if (idx != lastScrubIdx) {
                                lastScrubIdx = idx
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnSelect(mainNodes[idx].id)
                            }
                        }
                    }
            ) {
                // Static cached graph layer: only rebuilds when pointMeta or chart dimensions change!
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val w = size.width
                            val h = size.height
                            val midY = h * 0.5f
                            val stepX = if (pointMeta.size > 1) w / (pointMeta.size - 1) else 0f

                            val whiteFillPath = Path()
                            val blackFillPath = Path()
                            val linePath = Path()
                            if (w > 0f && h > 0f && pointMeta.size >= 2) {
                                whiteFillPath.moveTo(0f, midY)
                                blackFillPath.moveTo(0f, midY)
                                for (i in pointMeta.indices) {
                                    val x = i * stepX
                                    val y = h * (1f - pointMeta[i].prob)
                                    if (i == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
                                    whiteFillPath.lineTo(x, minOf(y, midY))
                                    blackFillPath.lineTo(x, maxOf(y, midY))
                                }
                                whiteFillPath.lineTo(w, midY)
                                whiteFillPath.close()
                                blackFillPath.lineTo(w, midY)
                                blackFillPath.close()
                            }

                            val whiteBrush = Brush.verticalGradient(
                                colors = listOf(EvalGoodGreen.copy(alpha = 0.34f), EvalGoodGreen.copy(alpha = 0.04f)),
                                startY = 0f,
                                endY = midY.coerceAtLeast(1f)
                            )
                            val blackBrush = Brush.verticalGradient(
                                colors = listOf(EvalBlunderRed.copy(alpha = 0.04f), EvalBlunderRed.copy(alpha = 0.34f)),
                                startY = midY,
                                endY = h.coerceAtLeast(midY + 1f)
                            )

                            onDrawBehind {
                                if (w <= 0f || h <= 0f || pointMeta.size < 2) return@onDrawBehind

                                // Subtle ±3 guide lines
                                drawLine(
                                    color = Color(0xFF231C1C),
                                    start = Offset(0f, h * 0.25f),
                                    end = Offset(w, h * 0.25f),
                                    strokeWidth = 1f,
                                    pathEffect = CHART_GUIDE_DASH
                                )
                                drawLine(
                                    color = Color(0xFF231C1C),
                                    start = Offset(0f, h * 0.75f),
                                    end = Offset(w, h * 0.75f),
                                    strokeWidth = 1f,
                                    pathEffect = CHART_GUIDE_DASH
                                )
                                // Equilibrium 0.0 baseline
                                drawLine(
                                    color = Color(0xFF332929),
                                    start = Offset(0f, midY),
                                    end = Offset(w, midY),
                                    strokeWidth = 1.5f
                                )

                                // #4 Game Phase divider markers (Orta / Son)
                                phaseLabelPaint.textSize = (h * 0.135f).coerceIn(16f, 24f)
                                phaseDivisions.middlegameIndex?.let { mgIdx ->
                                    if (mgIdx in 1 until pointMeta.lastIndex) {
                                        val px = mgIdx * stepX
                                        drawLine(
                                            color = EvalBookGold.copy(alpha = 0.42f),
                                            start = Offset(px, 0f),
                                            end = Offset(px, h),
                                            strokeWidth = 1.4f,
                                            pathEffect = CHART_GUIDE_DASH
                                        )
                                        drawContext.canvas.nativeCanvas.drawText(
                                            "Orta",
                                            (px + 4f).coerceAtMost(w - 36f),
                                            phaseLabelPaint.textSize + 2f,
                                            phaseLabelPaint
                                        )
                                    }
                                }
                                phaseDivisions.endgameIndex?.let { egIdx ->
                                    if (egIdx in 1 until pointMeta.lastIndex) {
                                        val px = egIdx * stepX
                                        drawLine(
                                            color = EvalGoodGreen.copy(alpha = 0.45f),
                                            start = Offset(px, 0f),
                                            end = Offset(px, h),
                                            strokeWidth = 1.4f,
                                            pathEffect = CHART_GUIDE_DASH
                                        )
                                        drawContext.canvas.nativeCanvas.drawText(
                                            "Son",
                                            (px + 4f).coerceAtMost(w - 30f),
                                            phaseLabelPaint.textSize + 2f,
                                            phaseLabelPaint
                                        )
                                    }
                                }

                                drawPath(path = whiteFillPath, brush = whiteBrush)
                                drawPath(path = blackFillPath, brush = blackBrush)
                                drawPath(path = linePath, color = ActionBlueAccent, style = CHART_LINE_STROKE)

                                for (i in pointMeta.indices) {
                                    val q = pointMeta[i].quality
                                    if (q == MoveQuality.BLUNDER || q == MoveQuality.MISTAKE ||
                                        q == MoveQuality.BRILLIANT || q == MoveQuality.GREAT
                                    ) {
                                        val x = i * stepX
                                        val y = h * (1f - pointMeta[i].prob)
                                        drawCircle(color = Color(0xCC141111), radius = 5.4f, center = Offset(x, y))
                                        drawCircle(color = q.badgeColor(), radius = 4.0f, center = Offset(x, y))
                                    }
                                }
                            }
                        }
                )

                // Lightweight animated scrubber overlay (reads smoothActiveIdxState.value strictly in DrawScope!)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f || pointMeta.size < 2) return@Canvas
                    val stepX = w / (pointMeta.size - 1)
                    val safeActive = activeIdx.coerceIn(0, pointMeta.lastIndex)
                    val cx = (smoothActiveIdxState.value * stepX).coerceIn(0f, w)
                    val cy = h * (1f - pointMeta[safeActive].prob)
                    drawLine(
                        color = Color.White.copy(alpha = 0.72f),
                        start = Offset(cx, 0f),
                        end = Offset(cx, h),
                        strokeWidth = 1.6f
                    )
                    drawCircle(color = ActionBlueAccent.copy(alpha = 0.30f), radius = 8.5f, center = Offset(cx, cy))
                    drawCircle(color = Color.White, radius = 5f, center = Offset(cx, cy))
                    drawCircle(color = ActionBlueAccent, radius = 2.6f, center = Offset(cx, cy))
                }
            }
        }
    }
}
