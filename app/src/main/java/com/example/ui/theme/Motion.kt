package com.example.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset

/**
 * Shared iOS-inspired motion curves and pre-allocated critically damped spring/tween specs.
 * Eliminates per-recomposition AnimationSpec heap allocations across transitions and widgets.
 */
object AppMotion {
    /** Classic iOS navigation push/pop bezier curve. */
    val IosEase = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    /** Smooth deceleration curve for fades and reveals. */
    val SoftDecel = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    const val NAV_DURATION_MS = 320
    const val TAB_DURATION_MS = 240

    // Pre-allocated animation specs reused across NavHost, EvalBar, Chips, and Press Modifiers
    val NavSlideTween: TweenSpec<IntOffset> = tween(durationMillis = NAV_DURATION_MS, easing = IosEase)
    val FastFadeTween: TweenSpec<Float> = tween(durationMillis = 220, easing = IosEase)
    val MediumExitTween: TweenSpec<Float> = tween(durationMillis = 200, easing = IosEase)
    val QuickExitTween: TweenSpec<Float> = tween(durationMillis = 180, easing = IosEase)
    val PressSpring: SpringSpec<Float> = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium)
    val BouncyPressSpring: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMedium
    )
    val NavTiltSpring: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
    val SmoothFloatSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.86f,
        stiffness = Spring.StiffnessMediumLow
    )

    /** Critically damped spring for sliding bars, sheets, and tab transitions. */
    fun <T> iosSpring() = spring<T>(
        dampingRatio = 0.86f,
        stiffness = Spring.StiffnessMediumLow
    )

    fun iosIntOffsetSpring() = spring<IntOffset>(
        dampingRatio = 0.86f,
        stiffness = Spring.StiffnessMediumLow
    )

    fun iosFloatTween(durationMs: Int = TAB_DURATION_MS) = tween<Float>(
        durationMillis = durationMs,
        easing = IosEase
    )

    fun iosIntOffsetTween(durationMs: Int = NAV_DURATION_MS) = tween<IntOffset>(
        durationMillis = durationMs,
        easing = IosEase
    )

    fun iosIntSizeTween(durationMs: Int = TAB_DURATION_MS) = tween<androidx.compose.ui.unit.IntSize>(
        durationMillis = durationMs,
        easing = IosEase
    )

    val BoardResizeSpring: SpringSpec<androidx.compose.ui.unit.Dp> = spring(
        dampingRatio = 0.85f,
        stiffness = Spring.StiffnessMediumLow
    )

    val PanelEnter = androidx.compose.animation.expandVertically(
        animationSpec = iosIntSizeTween(220)
    ) + androidx.compose.animation.fadeIn(animationSpec = iosFloatTween(180))

    val PanelExit = androidx.compose.animation.shrinkVertically(
        animationSpec = iosIntSizeTween(190)
    ) + androidx.compose.animation.fadeOut(animationSpec = iosFloatTween(140))
}

/**
 * Subtle GPU-composited tactile scale press feedback.
 * Defers State<Float> read inside graphicsLayer so animation ticks bypass composition & layout completely!
 */
fun Modifier.iosPressScale(enabled: Boolean = true, pressedScale: Float = 0.97f): Modifier = composed {
    if (!enabled) return@composed this
    var pressed by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = AppMotion.PressSpring,
        label = "iosPressScale"
    )
    this
        .graphicsLayer {
            val s = scaleState.value
            scaleX = s
            scaleY = s
        }
        .pointerInput(Unit) {
            detectTapGestures(
                onPress = {
                    pressed = true
                    tryAwaitRelease()
                    pressed = false
                }
            )
        }
}
