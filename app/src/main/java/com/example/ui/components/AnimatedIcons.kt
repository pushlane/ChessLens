package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val ICON_LINEAR_SPIN = infiniteRepeatable<Float>(
    animation = tween(durationMillis = 2200, easing = LinearEasing),
    repeatMode = RepeatMode.Restart
)

private val ICON_SLOW_SWAY = infiniteRepeatable<Float>(
    animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
    repeatMode = RepeatMode.Reverse
)

private val ICON_GENTLE_PULSE = infiniteRepeatable<Float>(
    animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
    repeatMode = RepeatMode.Reverse
)

private val ICON_FAST_FLICKER = infiniteRepeatable<Float>(
    animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
    repeatMode = RepeatMode.Reverse
)

// 1. Rotating Engine Gear Icon (runs strictly while active && lifecycle resumed)
@Composable
fun AnimatedEngineGearIcon(
    active: Boolean,
    tint: Color,
    contentDescription: String? = "Satranç motoru",
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    val isResumed = rememberIsLifecycleResumed()
    val rot = if (active && isResumed) {
        rememberInfiniteTransition(label = "gearSpin").animateFloat(0f, 360f, ICON_LINEAR_SPIN, label = "gearAngle")
    } else null
    Icon(
        imageVector = Icons.Filled.Settings,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = rot?.value ?: 0f }
    )
}

// 2. Pulsing Neural Network Icon (ONNX / Maia / Leela — only while active && resumed)
@Composable
fun AnimatedNeuralPulseIcon(
    active: Boolean,
    tint: Color,
    contentDescription: String? = "Sinir ağı motoru",
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    val isResumed = rememberIsLifecycleResumed()
    val pulse = if (active && isResumed) {
        rememberInfiniteTransition(label = "neuralPulse").animateFloat(0.92f, 1.12f, ICON_GENTLE_PULSE, label = "neuralScale")
    } else null
    Icon(
        imageVector = Icons.Filled.Psychology,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val s = pulse?.value ?: 1f
                scaleX = s
                scaleY = s
            }
    )
}

// 3. Sweeping Batch Scan Radar Icon (500-game Batch Analysis — only while scanning && resumed)
@Composable
fun AnimatedBatchRadarIcon(
    scanning: Boolean,
    tint: Color,
    contentDescription: String? = "Toplu tarama radarı",
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    val isResumed = rememberIsLifecycleResumed()
    val sweep = if (scanning && isResumed) {
        rememberInfiniteTransition(label = "batchRadar").animateFloat(0f, 360f, ICON_LINEAR_SPIN, label = "radarDeg")
    } else null
    Canvas(
        modifier = modifier
            .size(size)
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription }
    ) {
        val stroke = 1.8.dp.toPx()
        val r = (minOf(this.size.width, this.size.height) - stroke) / 2f
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        drawCircle(color = tint.copy(alpha = 0.25f), radius = r, center = c, style = Stroke(stroke))
        drawCircle(color = tint.copy(alpha = 0.45f), radius = r * 0.55f, center = c, style = Stroke(stroke * 0.8f))
        val deg = sweep?.value ?: -45f
        drawArc(
            color = tint,
            startAngle = deg,
            sweepAngle = 78f,
            useCenter = false,
            topLeft = Offset(c.x - r, c.y - r),
            size = Size(r * 2f, r * 2f),
            style = Stroke(width = stroke * 1.2f, cap = StrokeCap.Round)
        )
        drawCircle(color = tint, radius = stroke, center = c)
    }
}

// 4. Thermal Governor Pulse Icon (only pulses when warm && resumed)
@Composable
fun AnimatedThermalIcon(
    warm: Boolean,
    tint: Color,
    contentDescription: String? = "Termal koruma",
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    val isResumed = rememberIsLifecycleResumed()
    val level = if (warm && isResumed) {
        rememberInfiniteTransition(label = "thermal").animateFloat(0.45f, 0.92f, ICON_GENTLE_PULSE, label = "thermalFill")
    } else null
    Canvas(
        modifier = modifier
            .size(size)
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription }
    ) {
        val cx = this.size.width / 2f
        val topY = this.size.height * 0.14f
        val bulbY = this.size.height * 0.76f
        val bulbR = this.size.width * 0.21f
        val stroke = 1.6.dp.toPx()
        drawLine(color = tint.copy(alpha = 0.4f), start = Offset(cx, topY), end = Offset(cx, bulbY), strokeWidth = stroke * 1.5f, cap = StrokeCap.Round)
        val fillFrac = level?.value ?: 0.55f
        val fillTop = bulbY - (bulbY - topY) * fillFrac
        drawLine(color = tint, start = Offset(cx, fillTop), end = Offset(cx, bulbY), strokeWidth = stroke, cap = StrokeCap.Round)
        drawCircle(color = tint, radius = bulbR, center = Offset(cx, bulbY))
    }
}

// 5. CPU Speed Bolt Icon (only pulses while active && resumed)
@Composable
fun AnimatedCpuBoltIcon(
    active: Boolean,
    tint: Color,
    contentDescription: String? = "Hız göstergesi",
    size: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    val isResumed = rememberIsLifecycleResumed()
    val alphaAnim = if (active && isResumed) {
        rememberInfiniteTransition(label = "boltPulse").animateFloat(0.62f, 1f, ICON_FAST_FLICKER, label = "boltAlpha")
    } else null
    Icon(
        imageVector = Icons.Filled.Bolt,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer { alpha = alphaAnim?.value ?: 0.85f }
    )
}

// 6. Cloud Sync Bobbing Icon (only bobs while syncing && resumed)
@Composable
fun AnimatedCloudSyncIcon(
    syncing: Boolean,
    tint: Color,
    contentDescription: String? = "Lichess eşitleme",
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    val isResumed = rememberIsLifecycleResumed()
    val shift = if (syncing && isResumed) {
        rememberInfiniteTransition(label = "cloudSync").animateFloat(-2.5f, 2.5f, ICON_FAST_FLICKER, label = "cloudY")
    } else null
    Icon(
        imageVector = Icons.Filled.CloudSync,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer { translationY = shift?.value ?: 0f }
    )
}

// 7. Opening Book Icon (crisp static by default; animates only when explicitly enabled && resumed)
@Composable
fun AnimatedOpeningBookIcon(
    tint: Color,
    contentDescription: String? = "Açılış karnesi",
    size: Dp = 18.dp,
    modifier: Modifier = Modifier,
    animate: Boolean = false
) {
    val isResumed = if (animate) rememberIsLifecycleResumed() else false
    val tilt = if (animate && isResumed) {
        rememberInfiniteTransition(label = "bookSway").animateFloat(-4f, 4f, ICON_SLOW_SWAY, label = "bookTilt")
    } else null
    Icon(
        imageVector = Icons.Filled.MenuBook,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = tilt?.value ?: 0f }
    )
}

// 8. Middlegame Crossed Blades Icon (static by default)
@Composable
fun AnimatedMiddlegameSwordsIcon(
    tint: Color,
    contentDescription: String? = "Oyun ortası karnesi",
    size: Dp = 18.dp,
    modifier: Modifier = Modifier,
    animate: Boolean = false
) {
    val isResumed = if (animate) rememberIsLifecycleResumed() else false
    val clash = if (animate && isResumed) {
        rememberInfiniteTransition(label = "swordClash").animateFloat(-5f, 5f, ICON_SLOW_SWAY, label = "clashDeg")
    } else null
    Canvas(
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = clash?.value ?: 0f }
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription }
    ) {
        val s = 1.8.dp.toPx()
        val pad = this.size.width * 0.16f
        val end = this.size.width - pad
        drawLine(tint, Offset(pad, end), Offset(end, pad), strokeWidth = s, cap = StrokeCap.Round)
        drawLine(tint, Offset(pad, pad), Offset(end, end), strokeWidth = s, cap = StrokeCap.Round)
        drawCircle(tint.copy(alpha = 0.85f), radius = s * 1.1f, center = Offset(this.size.width / 2f, this.size.height / 2f))
    }
}

// 9. Endgame Crown Icon (static by default)
@Composable
fun AnimatedEndgameCrownIcon(
    tint: Color,
    contentDescription: String? = "Oyun sonu karnesi",
    size: Dp = 18.dp,
    modifier: Modifier = Modifier,
    animate: Boolean = false
) {
    val isResumed = if (animate) rememberIsLifecycleResumed() else false
    val bob = if (animate && isResumed) {
        rememberInfiniteTransition(label = "crownBob").animateFloat(-1.6f, 1.6f, ICON_SLOW_SWAY, label = "crownY")
    } else null
    Canvas(
        modifier = modifier
            .size(size)
            .graphicsLayer { translationY = bob?.value ?: 0f }
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription }
    ) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.14f, h * 0.76f)
            lineTo(w * 0.18f, h * 0.34f)
            lineTo(w * 0.38f, h * 0.54f)
            lineTo(w * 0.50f, h * 0.22f)
            lineTo(w * 0.62f, h * 0.54f)
            lineTo(w * 0.82f, h * 0.34f)
            lineTo(w * 0.86f, h * 0.76f)
            close()
        }
        drawPath(path, color = tint, style = Stroke(width = 1.7.dp.toPx(), join = StrokeJoin.Round))
    }
}

// 10. Blunder Attention Alert Icon (static by default)
@Composable
fun AnimatedBlunderAlertIcon(
    tint: Color,
    contentDescription: String? = "Kritik hata uyarısı",
    size: Dp = 18.dp,
    modifier: Modifier = Modifier,
    animate: Boolean = false
) {
    val isResumed = if (animate) rememberIsLifecycleResumed() else false
    val pulse = if (animate && isResumed) {
        rememberInfiniteTransition(label = "blunderAlert").animateFloat(0.92f, 1.10f, ICON_GENTLE_PULSE, label = "alertScale")
    } else null
    Icon(
        imageVector = Icons.Filled.WarningAmber,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val s = pulse?.value ?: 1f
                scaleX = s
                scaleY = s
            }
    )
}

// 11. Brilliant Sparkle Star Icon (static by default)
@Composable
fun AnimatedBrilliantStarIcon(
    tint: Color,
    contentDescription: String? = "Parlak hamle",
    size: Dp = 18.dp,
    modifier: Modifier = Modifier,
    animate: Boolean = false
) {
    val isResumed = if (animate) rememberIsLifecycleResumed() else false
    val shimmer = if (animate && isResumed) {
        rememberInfiniteTransition(label = "brilliantStar").animateFloat(0.88f, 1.14f, ICON_GENTLE_PULSE, label = "starScale")
    } else null
    val rot = if (animate && isResumed) {
        rememberInfiniteTransition(label = "brilliantRot").animateFloat(-8f, 8f, ICON_SLOW_SWAY, label = "starRot")
    } else null
    Icon(
        imageVector = Icons.Filled.AutoAwesome,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val s = shimmer?.value ?: 1f
                scaleX = s
                scaleY = s
                rotationZ = rot?.value ?: 0f
            }
    )
}

// 12. Defense Shield Icon (static by default)
@Composable
fun AnimatedProfileShieldIcon(
    tint: Color,
    contentDescription: String? = "Savunma direnci",
    size: Dp = 18.dp,
    modifier: Modifier = Modifier,
    animate: Boolean = false
) {
    val isResumed = if (animate) rememberIsLifecycleResumed() else false
    val pulse = if (animate && isResumed) {
        rememberInfiniteTransition(label = "shieldGleam").animateFloat(0.95f, 1.08f, ICON_SLOW_SWAY, label = "shieldScale")
    } else null
    Icon(
        imageVector = Icons.Filled.Shield,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val s = pulse?.value ?: 1f
                scaleX = s
                scaleY = s
            }
    )
}

// 13. Spaced Repetition Rotating Loop Icon (static unless actively syncing/enabled && resumed)
@Composable
fun AnimatedSrsLoopIcon(
    hasDue: Boolean,
    tint: Color,
    contentDescription: String? = "Aralıklı tekrar",
    size: Dp = 18.dp,
    modifier: Modifier = Modifier,
    animate: Boolean = false
) {
    val isResumed = if (hasDue && animate) rememberIsLifecycleResumed() else false
    val rot = if (hasDue && animate && isResumed) {
        rememberInfiniteTransition(label = "srsSpin").animateFloat(0f, 360f, ICON_LINEAR_SPIN, label = "srsDeg")
    } else null
    Icon(
        imageVector = Icons.Filled.Refresh,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = rot?.value ?: 0f }
    )
}

// 14. Puzzle Piece Icon (static by default)
@Composable
fun AnimatedPuzzlePieceIcon(
    tint: Color,
    contentDescription: String? = "Bulmaca",
    size: Dp = 20.dp,
    modifier: Modifier = Modifier,
    animate: Boolean = false
) {
    val isResumed = if (animate) rememberIsLifecycleResumed() else false
    val bob = if (animate && isResumed) {
        rememberInfiniteTransition(label = "puzzleBob").animateFloat(-1.8f, 1.8f, ICON_SLOW_SWAY, label = "puzzleY")
    } else null
    Icon(
        imageVector = Icons.Filled.Extension,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer { translationY = bob?.value ?: 0f }
    )
}

// 15. Streak / Tilt Flame Icon (static by default)
@Composable
fun AnimatedStreakFlameIcon(
    tint: Color,
    contentDescription: String? = "Seri ve tilt göstergesi",
    size: Dp = 18.dp,
    modifier: Modifier = Modifier,
    animate: Boolean = false
) {
    val isResumed = if (animate) rememberIsLifecycleResumed() else false
    val flicker = if (animate && isResumed) {
        rememberInfiniteTransition(label = "flame").animateFloat(0.92f, 1.12f, ICON_FAST_FLICKER, label = "flameScale")
    } else null
    Icon(
        imageVector = Icons.Filled.LocalFireDepartment,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val s = flicker?.value ?: 1f
                scaleX = s
                scaleY = s
            }
    )
}

// 16. Concentric Target Focus Ring Icon (static by default)
@Composable
fun AnimatedTargetRingIcon(
    tint: Color,
    contentDescription: String? = "Stil radarı",
    size: Dp = 18.dp,
    modifier: Modifier = Modifier,
    animate: Boolean = false
) {
    val isResumed = if (animate) rememberIsLifecycleResumed() else false
    val pulse = if (animate && isResumed) {
        rememberInfiniteTransition(label = "targetRing").animateFloat(0.94f, 1.10f, ICON_GENTLE_PULSE, label = "targetScale")
    } else null
    Icon(
        imageVector = Icons.Filled.TrackChanges,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val s = pulse?.value ?: 1f
                scaleX = s
                scaleY = s
            }
    )
}

// 17. Threat Scanning Eye Icon (static by default)
@Composable
fun AnimatedThreatEyeIcon(
    tint: Color,
    contentDescription: String? = "Körlük analizi",
    size: Dp = 18.dp,
    modifier: Modifier = Modifier,
    animate: Boolean = false
) {
    val isResumed = if (animate) rememberIsLifecycleResumed() else false
    val scan = if (animate && isResumed) {
        rememberInfiniteTransition(label = "eyeScan").animateFloat(-1.8f, 1.8f, ICON_SLOW_SWAY, label = "eyeX")
    } else null
    Icon(
        imageVector = Icons.Filled.Visibility,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer { translationX = scan?.value ?: 0f }
    )
}

// 18. Coordinate / Explorer Compass Icon (static by default)
@Composable
fun AnimatedCoordCompassIcon(
    tint: Color,
    contentDescription: String? = "Keşfet pusulası",
    size: Dp = 18.dp,
    modifier: Modifier = Modifier,
    animate: Boolean = false
) {
    val isResumed = if (animate) rememberIsLifecycleResumed() else false
    val sway = if (animate && isResumed) {
        rememberInfiniteTransition(label = "compassSway").animateFloat(-14f, 14f, ICON_SLOW_SWAY, label = "compassDeg")
    } else null
    Icon(
        imageVector = Icons.Filled.Explore,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = sway?.value ?: 0f }
    )
}

// 19. Eval Balance Scale Icon (static by default)
@Composable
fun AnimatedEvalScaleIcon(
    tint: Color,
    contentDescription: String? = "Değişim dengesi",
    size: Dp = 18.dp,
    modifier: Modifier = Modifier,
    animate: Boolean = false
) {
    val isResumed = if (animate) rememberIsLifecycleResumed() else false
    val tilt = if (animate && isResumed) {
        rememberInfiniteTransition(label = "evalScale").animateFloat(-9f, 9f, ICON_SLOW_SWAY, label = "scaleDeg")
    } else null
    Canvas(
        modifier = modifier
            .size(size)
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription }
    ) {
        val w = this.size.width
        val h = this.size.height
        val s = 1.6.dp.toPx()
        val cx = w / 2f
        val pivotY = h * 0.32f
        drawLine(tint.copy(alpha = 0.7f), Offset(cx, pivotY), Offset(cx, h * 0.84f), strokeWidth = s, cap = StrokeCap.Round)
        drawLine(tint.copy(alpha = 0.7f), Offset(w * 0.28f, h * 0.84f), Offset(w * 0.72f, h * 0.84f), strokeWidth = s, cap = StrokeCap.Round)
        val rad = (tilt?.value ?: 0f) * (PI / 180.0)
        val arm = w * 0.34f
        val dx = (arm * cos(rad)).toFloat()
        val dy = (arm * sin(rad)).toFloat()
        drawLine(tint, Offset(cx - dx, pivotY - dy), Offset(cx + dx, pivotY + dy), strokeWidth = s * 1.15f, cap = StrokeCap.Round)
        drawCircle(tint, radius = s * 1.15f, center = Offset(cx - dx, pivotY - dy))
        drawCircle(tint, radius = s * 1.15f, center = Offset(cx + dx, pivotY + dy))
    }
}

// 20. Education Lightbulb Icon (static by default)
@Composable
fun AnimatedEducationBulbIcon(
    tint: Color,
    contentDescription: String? = "Eğitim rehberi",
    size: Dp = 18.dp,
    modifier: Modifier = Modifier,
    animate: Boolean = false
) {
    val isResumed = if (animate) rememberIsLifecycleResumed() else false
    val glow = if (animate && isResumed) {
        rememberInfiniteTransition(label = "eduBulb").animateFloat(0.92f, 1.12f, ICON_GENTLE_PULSE, label = "bulbScale")
    } else null
    Icon(
        imageVector = Icons.Outlined.Lightbulb,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val s = glow?.value ?: 1f
                scaleX = s
                scaleY = s
            }
    )
}
