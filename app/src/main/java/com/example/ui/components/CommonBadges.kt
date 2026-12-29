package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.core.chess.MoveQuality
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalBookGold
import com.example.ui.theme.EvalBrilliantBlue
import com.example.ui.theme.EvalBrilliantCyan
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.EvalInaccuracyAmber
import com.example.ui.theme.EvalMistakeOrange
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

fun MoveQuality.badgeColor(): Color = when (this) {
    MoveQuality.BOOK -> EvalBookGold
    MoveQuality.BRILLIANT -> EvalBrilliantCyan
    MoveQuality.GREAT -> EvalBrilliantBlue
    MoveQuality.BEST -> EvalGoodGreen
    MoveQuality.GOOD -> Color(0xFF81B64C)
    MoveQuality.INACCURACY -> EvalInaccuracyAmber
    MoveQuality.MISTAKE -> EvalMistakeOrange
    MoveQuality.BLUNDER -> EvalBlunderRed
    MoveQuality.UNKNOWN -> TextMuted
}

/** Rich Chess.com / Lichess-style circular medallion fill colors (high contrast for white vector glyphs). */
fun MoveQuality.medallionTopColor(): Color = when (this) {
    MoveQuality.BOOK -> Color(0xFFC49E72)
    MoveQuality.BRILLIANT -> Color(0xFF28C7BE)
    MoveQuality.GREAT -> Color(0xFF5D9CE6)
    MoveQuality.BEST -> Color(0xFF8BC34A)
    MoveQuality.GOOD -> Color(0xFF9AC26B)
    MoveQuality.INACCURACY -> Color(0xFFF5BC24)
    MoveQuality.MISTAKE -> Color(0xFFF29632)
    MoveQuality.BLUNDER -> Color(0xFFE0413D)
    MoveQuality.UNKNOWN -> TextMuted
}

fun MoveQuality.medallionBottomColor(): Color = when (this) {
    MoveQuality.BOOK -> Color(0xFF8F6B43)
    MoveQuality.BRILLIANT -> Color(0xFF138E87)
    MoveQuality.GREAT -> Color(0xFF336EB8)
    MoveQuality.BEST -> Color(0xFF5E962E)
    MoveQuality.GOOD -> Color(0xFF6B9941)
    MoveQuality.INACCURACY -> Color(0xFFC98B0A)
    MoveQuality.MISTAKE -> Color(0xFFC96810)
    MoveQuality.BLUNDER -> Color(0xFFA8211E)
    MoveQuality.UNKNOWN -> Color(0xFF574D4B)
}

/**
 * Shared high-craft Chess.com / Lichess-style vector medallion renderer used identically
 * on the chessboard, move list, summary legend, and mistake profile cards.
 */
fun DrawScope.drawMoveQualityGlyphBadge(
    center: Offset,
    radius: Float,
    quality: MoveQuality
) {
    if (quality == MoveQuality.UNKNOWN) return
    val topColor = quality.medallionTopColor()
    val bottomColor = quality.medallionBottomColor()

    // Soft grounded drop shadow
    drawCircle(
        color = Color(0x66000000),
        radius = radius * 1.12f,
        center = center + Offset(0f, radius * 0.13f)
    )
    // Crisp dark separating ring so the badge pops over both light and dark squares
    drawCircle(
        color = Color(0xFF171211),
        radius = radius * 1.07f,
        center = center
    )
    // Subtle vertical gradient fill (3D medallion sheen)
    drawCircle(
        brush = Brush.verticalGradient(
            colors = listOf(topColor, bottomColor),
            startY = center.y - radius,
            endY = center.y + radius
        ),
        radius = radius,
        center = center
    )
    // Top specular highlight crescent
    drawCircle(
        color = Color.White.copy(alpha = 0.22f),
        radius = radius * 0.66f,
        center = Offset(center.x, center.y - radius * 0.26f)
    )
    // Crisp inner rim highlight
    drawCircle(
        color = Color.White.copy(alpha = 0.24f),
        radius = radius * 0.94f,
        center = center,
        style = Stroke(width = (radius * 0.08f).coerceAtLeast(0.6f))
    )

    val fg = Color.White
    val shadowFg = Color(0x45000000)

    fun drawTaperedBang(cx: Float, cy: Float, height: Float, barW: Float, tiltX: Float = 0f, color: Color) {
        val topY = cy - height * 0.50f
        val botBarY = cy + height * 0.16f
        val dotY = cy + height * 0.42f
        val halfTop = barW * 0.54f
        val halfBot = barW * 0.30f
        val p = Path().apply {
            moveTo(cx - halfTop + tiltX, topY)
            lineTo(cx + halfTop + tiltX, topY)
            lineTo(cx + halfBot, botBarY)
            lineTo(cx - halfBot, botBarY)
            close()
        }
        drawPath(p, color = color)
        drawCircle(color = color, radius = barW * 0.42f, center = Offset(cx, dotY))
        // Rounded top cap on the exclamation bar
        drawCircle(color = color, radius = halfTop, center = Offset(cx + tiltX, topY))
    }

    fun drawQuestionMark(cx: Float, cy: Float, height: Float, strokeW: Float, color: Color) {
        val w = height * 0.52f
        val topY = cy - height * 0.44f
        val path = Path().apply {
            moveTo(cx - w * 0.46f, topY + height * 0.18f)
            cubicTo(
                cx - w * 0.44f, topY - height * 0.08f,
                cx + w * 0.48f, topY - height * 0.08f,
                cx + w * 0.46f, topY + height * 0.22f
            )
            cubicTo(
                cx + w * 0.45f, topY + height * 0.39f,
                cx + w * 0.02f, topY + height * 0.42f,
                cx, cy + height * 0.14f
            )
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawCircle(color = color, radius = strokeW * 0.58f, center = Offset(cx, cy + height * 0.41f))
    }

    val glyphOff = Offset(0f, radius * 0.07f)
    when (quality) {
        MoveQuality.BOOK -> {
            // Classic Chess.com-style open curved book icon
            val bw = radius * 1.12f
            val bh = radius * 0.80f
            val spineTop = Offset(center.x, center.y - bh * 0.40f)
            val spineBot = Offset(center.x, center.y + bh * 0.46f)
            fun buildBook(off: Offset): Path = Path().apply {
                // Left page
                moveTo(spineTop.x + off.x, spineTop.y + off.y)
                quadraticTo(
                    center.x - bw * 0.28f + off.x, center.y - bh * 0.54f + off.y,
                    center.x - bw * 0.52f + off.x, center.y - bh * 0.40f + off.y
                )
                lineTo(center.x - bw * 0.52f + off.x, center.y + bh * 0.34f + off.y)
                quadraticTo(
                    center.x - bw * 0.28f + off.x, center.y + bh * 0.24f + off.y,
                    spineBot.x + off.x, spineBot.y + off.y
                )
                // Right page
                quadraticTo(
                    center.x + bw * 0.28f + off.x, center.y + bh * 0.24f + off.y,
                    center.x + bw * 0.52f + off.x, center.y + bh * 0.34f + off.y
                )
                lineTo(center.x + bw * 0.52f + off.x, center.y - bh * 0.40f + off.y)
                quadraticTo(
                    center.x + bw * 0.28f + off.x, center.y - bh * 0.54f + off.y,
                    spineTop.x + off.x, spineTop.y + off.y
                )
                close()
            }
            drawPath(buildBook(glyphOff), color = shadowFg)
            drawPath(buildBook(Offset.Zero), color = fg)
            // Center spine groove
            drawLine(
                color = bottomColor.copy(alpha = 0.85f),
                start = spineTop + Offset(0f, bh * 0.04f),
                end = spineBot - Offset(0f, bh * 0.04f),
                strokeWidth = (radius * 0.11f).coerceAtLeast(0.8f),
                cap = StrokeCap.Round
            )
            // Subtle inner page crease lines
            val lineW = (radius * 0.065f).coerceAtLeast(0.5f)
            val lineColor = bottomColor.copy(alpha = 0.38f)
            drawLine(
                color = lineColor,
                start = Offset(center.x - bw * 0.38f, center.y - bh * 0.12f),
                end = Offset(center.x - bw * 0.14f, center.y - bh * 0.08f),
                strokeWidth = lineW,
                cap = StrokeCap.Round
            )
            drawLine(
                color = lineColor,
                start = Offset(center.x - bw * 0.38f, center.y + bh * 0.08f),
                end = Offset(center.x - bw * 0.14f, center.y + bh * 0.12f),
                strokeWidth = lineW,
                cap = StrokeCap.Round
            )
            drawLine(
                color = lineColor,
                start = Offset(center.x + bw * 0.14f, center.y - bh * 0.08f),
                end = Offset(center.x + bw * 0.38f, center.y - bh * 0.12f),
                strokeWidth = lineW,
                cap = StrokeCap.Round
            )
            drawLine(
                color = lineColor,
                start = Offset(center.x + bw * 0.14f, center.y + bh * 0.12f),
                end = Offset(center.x + bw * 0.38f, center.y + bh * 0.08f),
                strokeWidth = lineW,
                cap = StrokeCap.Round
            )
        }
        MoveQuality.BRILLIANT -> {
            val h = radius * 1.06f
            val barW = radius * 0.25f
            val dx = radius * 0.28f
            val tilt = radius * 0.06f
            drawTaperedBang(center.x - dx, center.y + glyphOff.y, h, barW, tilt, shadowFg)
            drawTaperedBang(center.x + dx, center.y + glyphOff.y, h, barW, tilt, shadowFg)
            drawTaperedBang(center.x - dx, center.y, h, barW, tilt, fg)
            drawTaperedBang(center.x + dx, center.y, h, barW, tilt, fg)
        }
        MoveQuality.GREAT -> {
            val h = radius * 1.12f
            val barW = radius * 0.32f
            drawTaperedBang(center.x, center.y + glyphOff.y, h, barW, 0f, shadowFg)
            drawTaperedBang(center.x, center.y, h, barW, 0f, fg)
        }
        MoveQuality.BEST -> {
            // Solid 5-point star (Chess.com Best Move)
            val outerR = radius * 0.62f
            val innerR = outerR * 0.44f
            fun buildStar(c: Offset): Path = Path().apply {
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) outerR else innerR
                    val angle = -PI / 2.0 + i * PI / 5.0
                    val x = c.x + (cos(angle) * r).toFloat()
                    val y = c.y + (sin(angle) * r).toFloat()
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            drawPath(buildStar(center + glyphOff), color = shadowFg)
            drawPath(buildStar(center), color = fg)
        }
        MoveQuality.GOOD -> {
            // Bold rounded checkmark
            fun buildCheck(c: Offset): Path = Path().apply {
                moveTo(c.x - radius * 0.42f, c.y + radius * 0.04f)
                lineTo(c.x - radius * 0.10f, c.y + radius * 0.36f)
                lineTo(c.x + radius * 0.46f, c.y - radius * 0.32f)
            }
            val sw = (radius * 0.28f).coerceAtLeast(1.4f)
            drawPath(buildCheck(center + glyphOff), color = shadowFg, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(buildCheck(center), color = fg, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        MoveQuality.INACCURACY -> {
            val h = radius * 1.00f
            val sw = (radius * 0.22f).coerceAtLeast(1.2f)
            drawQuestionMark(center.x - radius * 0.23f, center.y + glyphOff.y, h, sw, shadowFg)
            drawTaperedBang(center.x + radius * 0.34f, center.y + glyphOff.y, h * 0.98f, radius * 0.22f, 0f, shadowFg)
            drawQuestionMark(center.x - radius * 0.23f, center.y, h, sw, fg)
            drawTaperedBang(center.x + radius * 0.34f, center.y, h * 0.98f, radius * 0.22f, 0f, fg)
        }
        MoveQuality.MISTAKE -> {
            val h = radius * 1.08f
            val sw = (radius * 0.27f).coerceAtLeast(1.4f)
            drawQuestionMark(center.x, center.y + glyphOff.y, h, sw, shadowFg)
            drawQuestionMark(center.x, center.y, h, sw, fg)
        }
        MoveQuality.BLUNDER -> {
            val h = radius * 0.96f
            val sw = (radius * 0.21f).coerceAtLeast(1.1f)
            val dx = radius * 0.31f
            drawQuestionMark(center.x - dx, center.y + glyphOff.y, h, sw, shadowFg)
            drawQuestionMark(center.x + dx, center.y + glyphOff.y, h, sw, shadowFg)
            drawQuestionMark(center.x - dx, center.y, h, sw, fg)
            drawQuestionMark(center.x + dx, center.y, h, sw, fg)
        }
        MoveQuality.UNKNOWN -> Unit
    }
}

@Composable
fun MoveQualityDot(
    quality: MoveQuality,
    sizeDp: Int = 22,
    modifier: Modifier = Modifier
) {
    if (quality == MoveQuality.UNKNOWN) return
    Canvas(modifier = modifier.size(sizeDp.dp)) {
        val radius = (size.minDimension / 2f) * 0.88f
        drawMoveQualityGlyphBadge(
            center = Offset(size.width / 2f, size.height / 2f),
            radius = radius,
            quality = quality
        )
    }
}

@Composable
fun MoveQualityPill(
    quality: MoveQuality,
    modifier: Modifier = Modifier
) {
    val color = quality.medallionTopColor()
    Surface(
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(0.8.dp, color.copy(alpha = 0.42f)),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (quality != MoveQuality.UNKNOWN) {
                MoveQualityDot(quality = quality, sizeDp = 18)
            }
            Text(
                text = quality.turkishLabel,
                color = color,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    val primary = MaterialTheme.colorScheme.primary
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, LichessBorder),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.radialGradient(
                            colors = listOf(primary.copy(alpha = 0.24f), LichessSurfaceElevated)
                        )
                    )
                    .border(1.dp, primary.copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (action != null) {
                Box(modifier = Modifier.padding(top = 6.dp)) {
                    action()
                }
            }
        }
    }
}
