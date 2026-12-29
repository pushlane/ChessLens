package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val KareAnalizDarkRedColorScheme = darkColorScheme(
    primary = ActionBlueAccent,
    onPrimary = Color(0xFF0A192F),
    primaryContainer = ActionBlueContainer,
    onPrimaryContainer = Color(0xFFE8F1FF),
    secondary = WalnutGold,
    onSecondary = Color(0xFF23180C),
    secondaryContainer = Color(0xFF3A2C1D),
    onSecondaryContainer = Color(0xFFF8E1BE),
    tertiary = EvalGoodGreen,
    onTertiary = Color(0xFF062111),
    background = LichessBg,
    onBackground = TextPrimary,
    surface = LichessSurface,
    onSurface = TextPrimary,
    surfaceVariant = LichessSurfaceElevated,
    onSurfaceVariant = TextBody,
    surfaceContainerLowest = Color(0xFF0D0909),
    surfaceContainerLow = LichessNavBar,
    surfaceContainer = LichessSurface,
    surfaceContainerHigh = LichessSurfaceElevated,
    surfaceContainerHighest = LichessSurfaceHighest,
    outline = LichessBorder,
    outlineVariant = Color(0xFF291F1F),
    error = EvalBlunderRed,
    onError = Color(0xFF2E0B0E),
    errorContainer = EvalBlunderRedSoft,
    onErrorContainer = Color(0xFFFECACA)
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

val LocalBoardTheme = staticCompositionLocalOf { BoardThemePalette.WALNUT }
val LocalPieceSet = staticCompositionLocalOf { ChessPieceSet.CBURNETT }
val LocalBoardInteractionSettings = staticCompositionLocalOf {
    com.example.core.chess.BoardInteractionSettings()
}

@Composable
fun KareAnalizTheme(
    boardTheme: BoardThemePalette = BoardThemePalette.WALNUT,
    pieceSet: ChessPieceSet = ChessPieceSet.CBURNETT,
    boardInteraction: com.example.core.chess.BoardInteractionSettings = com.example.core.chess.BoardInteractionSettings(),
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            com.example.core.audio.ChessSoundEngine.activePack = boardInteraction.soundPack
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
        }
    }

    CompositionLocalProvider(
        LocalBoardTheme provides boardTheme,
        LocalPieceSet provides pieceSet,
        LocalBoardInteractionSettings provides boardInteraction
    ) {
        MaterialTheme(
            colorScheme = KareAnalizDarkRedColorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
