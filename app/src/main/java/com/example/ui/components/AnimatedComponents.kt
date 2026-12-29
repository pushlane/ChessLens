package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ActionBlueAccent
import com.example.ui.theme.AppMotion
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextPrimary

private val SPIN_ANIM_SPEC = infiniteRepeatable<Float>(
    animation = tween(durationMillis = 1050, easing = LinearEasing),
    repeatMode = RepeatMode.Restart
)

private val PULSE_ANIM_SPEC = infiniteRepeatable<Float>(
    animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
    repeatMode = RepeatMode.Reverse
)

private val SHIMMER_ANIM_SPEC = infiniteRepeatable<Float>(
    animation = tween(durationMillis = 1150, easing = FastOutSlowInEasing),
    repeatMode = RepeatMode.Restart
)

private val SCROLL_TOP_PILL_SHAPE = RoundedCornerShape(24.dp)

/**
 * Tracks whether the host Lifecycle is currently RESUMED so infinite Compose animations
 * pause automatically when the screen goes to background or is locked.
 */
@Composable
fun rememberIsLifecycleResumed(): Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var isResumed by remember(lifecycle) {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            isResumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return isResumed
}

/**
 * Spring-animated icon that bounces crisply whenever [active] flips to true.
 * Defers animated State<Float> reads strictly into graphicsLayer (zero recomposition per frame!).
 */
@Composable
fun AnimatedNavIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    active: Boolean,
    tint: Color = Color.Unspecified,
    size: Dp = 24.dp,
    modifier: Modifier = Modifier
) {
    val scaleState = animateFloatAsState(
        targetValue = if (active) 1.14f else 1.0f,
        animationSpec = AppMotion.BouncyPressSpring,
        label = "navIconScale"
    )
    val tiltState = animateFloatAsState(
        targetValue = if (active) -4f else 0f,
        animationSpec = AppMotion.NavTiltSpring,
        label = "navIconTilt"
    )
    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        tint = if (tint == Color.Unspecified) LocalContentColor.current else tint,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
                rotationZ = tiltState.value
            }
    )
}

@Composable
fun AnimatedNavIcon(
    selected: Boolean,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    contentDescription: String?,
    tint: Color = Color.Unspecified,
    size: Dp = 24.dp,
    modifier: Modifier = Modifier
) {
    AnimatedNavIcon(
        imageVector = if (selected) selectedIcon else unselectedIcon,
        contentDescription = contentDescription,
        active = selected,
        tint = tint,
        size = size,
        modifier = modifier
    )
}

/**
 * Micro-animated 180-degree spring-rotating icon (for Flip Board, Expand/Collapse chevrons, etc.).
 * Reads rotation strictly inside graphicsLayer so zero recompositions happen during animation!
 */
@Composable
fun FlipAnimatedIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    flipped: Boolean,
    tint: Color = Color.Unspecified,
    size: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    val rotState = animateFloatAsState(
        targetValue = if (flipped) 180f else 0f,
        animationSpec = AppMotion.SmoothFloatSpring,
        label = "flipIconRot"
    )
    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        tint = if (tint == Color.Unspecified) LocalContentColor.current else tint,
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = rotState.value }
    )
}

/**
 * Crisp spring-pop icon transition for binary states (e.g. Add -> Checkmark, Compact <-> Normal).
 */
@Composable
fun PopToggleIcon(
    checked: Boolean,
    checkedIcon: ImageVector,
    uncheckedIcon: ImageVector,
    contentDescription: String?,
    checkedTint: Color,
    uncheckedTint: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = checked,
        transitionSpec = {
            (scaleIn(initialScale = 0.65f, animationSpec = AppMotion.FastFadeTween) + fadeIn(AppMotion.FastFadeTween)) togetherWith
                (scaleOut(targetScale = 0.7f, animationSpec = AppMotion.QuickExitTween) + fadeOut(AppMotion.QuickExitTween))
        },
        label = "popToggleIcon",
        modifier = modifier
    ) { isChecked ->
        Icon(
            imageVector = if (isChecked) checkedIcon else uncheckedIcon,
            contentDescription = contentDescription,
            tint = if (isChecked) checkedTint else uncheckedTint,
            modifier = Modifier.size(size)
        )
    }
}

/**
 * Smoothly rotating icon when [spinning] is true (for Refresh, Batch Scan, Engine busy).
 * Reads rotation strictly inside graphicsLayer so 60/120Hz spins trigger ZERO recompositions!
 */
@Composable
fun SpinningIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    spinning: Boolean,
    tint: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    val isResumed = rememberIsLifecycleResumed()
    val angleState = if (spinning && isResumed) {
        val infinite = rememberInfiniteTransition(label = "spinIcon")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = SPIN_ANIM_SPEC,
            label = "spinAngle"
        )
    } else null

    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = angleState?.value ?: 0f }
    )
}

/**
 * Gently breathing / pulsing icon for live highlights (Due Anki Reviews, Focus Flame, Active Engine).
 * Reads scale strictly inside graphicsLayer so 60/120Hz pulses trigger ZERO recompositions!
 */
@Composable
fun PulsingIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    tint: Color,
    active: Boolean = true,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    val isResumed = rememberIsLifecycleResumed()
    val scaleState = if (active && isResumed) {
        val infinite = rememberInfiniteTransition(label = "pulseIcon")
        infinite.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.12f,
            animationSpec = PULSE_ANIM_SPEC,
            label = "pulseScale"
        )
    } else null

    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val s = scaleState?.value ?: 1f
                scaleX = s
                scaleY = s
            }
    )
}

/**
 * Zero-recomposition GPU shimmer skeleton placeholder for Explorer rows and cards.
 */
@Composable
fun ShimmerPlaceholderBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    baseColor: Color = Color(0xFF282321),
    highlightColor: Color = Color(0xFF3A3431)
) {
    val isResumed = rememberIsLifecycleResumed()
    val phaseState = if (isResumed) {
        val infinite = rememberInfiniteTransition(label = "shimmer")
        infinite.animateFloat(
            initialValue = -0.6f,
            targetValue = 1.6f,
            animationSpec = SHIMMER_ANIM_SPEC,
            label = "shimmerPhase"
        )
    } else null
    Box(
        modifier = modifier
            .clip(shape)
            .drawBehind {
                if (phaseState == null) {
                    drawRect(color = baseColor)
                } else {
                    val w = size.width
                    val h = size.height
                    val p = phaseState.value
                    val startX = w * (p - 0.45f)
                    val endX = w * (p + 0.45f)
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(baseColor, highlightColor, baseColor),
                            start = Offset(startX, 0f),
                            end = Offset(endX, h * 0.25f)
                        )
                    )
                }
            }
    )
}

/**
 * Ergonomic floating Scroll-to-Top pill (48dp touch target) that slides in smoothly when
 * the user scrolls down in long lists, eliminating repetitive thumb-scroll fatigue.
 */
@Composable
fun ScrollToTopPill(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Yukarı"
) {
    val haptic = LocalHapticFeedback.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(AppMotion.FastFadeTween) +
            slideInVertically(AppMotion.iosIntOffsetTween(220)) { it / 2 } +
            scaleIn(initialScale = 0.85f, animationSpec = AppMotion.FastFadeTween),
        exit = fadeOut(AppMotion.QuickExitTween) +
            slideOutVertically(AppMotion.iosIntOffsetTween(180)) { it / 2 } +
            scaleOut(targetScale = 0.85f, animationSpec = AppMotion.QuickExitTween),
        modifier = modifier
    ) {
        Surface(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
            color = LichessSurfaceElevated.copy(alpha = 0.96f),
            shape = SCROLL_TOP_PILL_SHAPE,
            border = BorderStroke(1.dp, ActionBlueAccent.copy(alpha = 0.55f)),
            shadowElevation = 6.dp,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .springPressScale(0.94f)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = "Yukarı çık",
                    tint = ActionBlueAccent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Smooth collapsible banner wrapper (used for status toasts, filter panels, and drill notices).
 */
@Composable
fun SmoothBannerReveal(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(AppMotion.FastFadeTween) + expandVertically(AppMotion.iosIntSizeTween(220)),
        exit = fadeOut(AppMotion.QuickExitTween) + shrinkVertically(AppMotion.iosIntSizeTween(180)),
        modifier = modifier
    ) {
        content()
    }
}

/**
 * Spring-animated press-bounce modifier bound to a [MutableInteractionSource].
 * Defers scaleState.value into graphicsLayer for zero-recomposition 120fps presses.
 */
fun Modifier.springPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.96f
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = AppMotion.BouncyPressSpring,
        label = "springPressScale"
    )
    graphicsLayer {
        val s = scaleState.value
        scaleX = s
        scaleY = s
    }
}

/**
 * Self-contained spring press-bounce modifier that passively observes pointer down/up
 * without consuming clicks, deferring scale reads strictly to graphicsLayer.
 */
fun Modifier.springPressScale(
    pressedScale: Float = 0.96f
): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = AppMotion.BouncyPressSpring,
        label = "springPressScalePassive"
    )
    this
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    pressed = event.changes.any { it.pressed }
                }
            }
        }
        .graphicsLayer {
            val s = scaleState.value
            scaleX = s
            scaleY = s
        }
}

/**
 * Smooth rolling number / stat transition whenever [text] updates.
 */
@Composable
fun AnimatedMetricText(
    text: String,
    color: Color,
    style: TextStyle,
    fontFamily: FontFamily? = null,
    fontWeight: FontWeight? = null,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            (slideInVertically(AppMotion.iosIntOffsetTween(200)) { it / 2 } + fadeIn(AppMotion.QuickExitTween)) togetherWith
                (slideOutVertically(AppMotion.iosIntOffsetTween(180)) { -it / 2 } + fadeOut(AppMotion.iosFloatTween(140)))
        },
        label = "animatedMetricText",
        modifier = modifier
    ) { value ->
        Text(
            text = value,
            color = color,
            style = style,
            fontFamily = fontFamily,
            fontWeight = fontWeight,
            maxLines = 1,
            softWrap = false
        )
    }
}

// ──────────────────────────────────────────────────────────────────────────────
// Stage 4 GPU-Accelerated Micro-Animations (zero per-frame recomposition!)
// ──────────────────────────────────────────────────────────────────────────────

/**
 * Staggered slide-up + fade entrance strictly via graphicsLayer.
 */
fun Modifier.staggeredCardEntrance(index: Int, maxStaggerIndex: Int = 8): Modifier = composed {
    val clampedIdx = index.coerceIn(0, maxStaggerIndex)
    val anim = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (clampedIdx > 0) kotlinx.coroutines.delay(clampedIdx * 28L)
        anim.animateTo(
            targetValue = 1f,
            animationSpec = AppMotion.iosFloatTween(260)
        )
    }
    graphicsLayer {
        val p = anim.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * 22f
    }
}

/**
 * Smooth GPU halo ring around a selected chip or card.
 */
fun Modifier.animatedSelectionGlow(
    selected: Boolean,
    accentColor: Color
): Modifier = composed {
    val glowAlphaState = animateFloatAsState(
        targetValue = if (selected) 0.42f else 0f,
        animationSpec = AppMotion.FastFadeTween,
        label = "selectionGlowAlpha"
    )
    drawBehind {
        val a = glowAlphaState.value
        if (a > 0.01f) {
            drawRoundRect(
                color = accentColor.copy(alpha = a * 0.24f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx())
            )
        }
    }
}

/**
 * Subtle damped horizontal micro-shake triggered on critical blunder / warning key change.
 */
fun Modifier.criticalMoveShake(triggerKey: Any?): Modifier = composed {
    val offsetX = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(triggerKey) {
        if (triggerKey != null) {
            offsetX.snapTo(0f)
            val steps = floatArrayOf(-7f, 6f, -4f, 2.5f, 0f)
            for (target in steps) {
                offsetX.animateTo(target, animationSpec = tween(42, easing = LinearEasing))
            }
        }
    }
    graphicsLayer { translationX = offsetX.value }
}

/**
 * Diagonal GPU sheen sweep overlay for active progress tracks (e.g. 500-game Batch Analysis).
 */
fun Modifier.liveProgressSheen(
    active: Boolean,
    sheenColor: Color = Color.White.copy(alpha = 0.22f)
): Modifier = composed {
    if (!active || !rememberIsLifecycleResumed()) return@composed this
    val infinite = rememberInfiniteTransition(label = "progressSheen")
    val phaseState = infinite.animateFloat(
        initialValue = -0.5f,
        targetValue = 1.5f,
        animationSpec = SHIMMER_ANIM_SPEC,
        label = "progressSheenPhase"
    )
    drawBehind {
        val w = size.width
        val h = size.height
        val p = phaseState.value
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, sheenColor, Color.Transparent),
                start = Offset(w * (p - 0.35f), 0f),
                end = Offset(w * (p + 0.35f), h)
            )
        )
    }
}

/**
 * Spring pop-in reveal for score badges and move-quality indicators.
 */
fun Modifier.badgePopReveal(triggerKey: Any?): Modifier = composed {
    val scale = remember { androidx.compose.animation.core.Animatable(0.82f) }
    androidx.compose.runtime.LaunchedEffect(triggerKey) {
        scale.snapTo(0.82f)
        scale.animateTo(1f, animationSpec = AppMotion.BouncyPressSpring)
    }
    graphicsLayer {
        val s = scale.value
        scaleX = s
        scaleY = s
    }
}

/**
 * Subtle ambient breathing halo for live engine or active SRS indicators.
 */
fun Modifier.subtleBreathingHalo(
    active: Boolean,
    color: Color
): Modifier = composed {
    if (!active || !rememberIsLifecycleResumed()) return@composed this
    val infinite = rememberInfiniteTransition(label = "breathingHalo")
    val alphaState = infinite.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.26f,
        animationSpec = PULSE_ANIM_SPEC,
        label = "breathingHaloAlpha"
    )
    drawBehind {
        drawRoundRect(
            color = color.copy(alpha = alphaState.value),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx())
        )
    }
}

/**
 * Subtle vertical elevation lift bounce for highlighted interactive surfaces.
 */
fun Modifier.floatingElevationBounce(active: Boolean): Modifier = composed {
    val liftState = animateFloatAsState(
        targetValue = if (active) -2.5f else 0f,
        animationSpec = AppMotion.SmoothFloatSpring,
        label = "floatingLift"
    )
    graphicsLayer { translationY = liftState.value }
}

/**
 * Smooth animated progress track with optional live GPU sheen.
 */
@Composable
fun SmoothProgressTrack(
    progress: Float,
    color: Color,
    trackColor: Color,
    activeSheen: Boolean = false,
    modifier: Modifier = Modifier
) {
    val animatedState = animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = AppMotion.iosFloatTween(360),
        label = "smoothProgressTrack"
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .drawBehind {
                drawRect(color = trackColor)
                val fillW = size.width * animatedState.value
                if (fillW > 0f) {
                    drawRect(color = color, size = androidx.compose.ui.geometry.Size(fillW, size.height))
                }
            }
            .liveProgressSheen(active = activeSheen)
    )
}

