package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Lichess V2 Warm Espresso dark surfaces (calm, low-contrast, zero visual noise)
val LichessBg = Color(0xFF100C0C)
val LichessNavBar = Color(0xFF1A1414)
val LichessSurface = Color(0xFF1A1414)
val LichessSurfaceElevated = Color(0xFF241C1C)
val LichessSurfaceHighest = Color(0xFF302525)
val LichessBorder = Color(0xFF2B2121)

// Lichess V2 serene warm-rose tonal accents (matches official Lichess Mobile V2 Material You dark palette)
val LichessRoseAccent = Color(0xFFF2B8B5)      // Soft blush primary pills, active indicators & radar
val LichessRoseContainer = Color(0xFF462A2D)   // Tonal pill container in BottomNav & selected chips
val LichessOnRose = Color(0xFF381215)          // High-contrast ink on soft blush pills

// Primary interactive action colors tuned for calm readability
val ActionBluePrimary = Color(0xFF2563EB)      // High-focus action buttons
val ActionBlueContainer = Color(0xFF462A2D)    // Calm tonal container matching Lichess V2 chips
val ActionBlueAccent = Color(0xFFF2B8B5)       // Calm active tabs, indicators & subtle highlights

// Compatibility aliases mapped cleanly to serene Lichess V2 tonal accents
val DarkRedPrimary = LichessRoseContainer
val DarkRedContainer = LichessRoseContainer
val LichessAccent = LichessRoseAccent

val TextPrimary = Color(0xFFF4ECEA)
val TextBody = Color(0xFFC9BDBB)
val TextMuted = Color(0xFF938583)

// High-Contrast Semantic Positive / Negative / Move Quality Colors (strictly semantic, not action buttons)
val EvalGoodGreen = Color(0xFF4ADE80)        // Positive / Win / Best / Good
val EvalGoodGreenSoft = Color(0xFF12291A)
val EvalBrilliantBlue = Color(0xFF60A5FA)    // Great (!)
val EvalBrilliantCyan = Color(0xFF22D3EE)    // Brilliant (!!)
val EvalInaccuracyAmber = Color(0xFFFBBF24)  // Inaccuracy (?!)
val EvalMistakeOrange = Color(0xFFFB923C)    // Mistake (?)
val EvalBlunderRed = Color(0xFFF87171)       // Blunder (??) / Loss / Negative eval
val EvalBlunderRedSoft = Color(0xFF381619)
val EvalBookGold = Color(0xFFE8B87D)         // Opening Book
val WalnutGold = Color(0xFFE8B87D)

// Piece Sets (bundled authentic vector drawables)
enum class ChessPieceSet(val displayName: String, val subtitle: String) {
    CBURNETT("Lichess", "Klasik cburnett"),
    MERIDA("Merida", "Turnuva stili")
}

// Board Color Themes
enum class BoardThemePalette(
    val displayName: String,
    val lightSquare: Color,
    val darkSquare: Color,
    val lastMoveLight: Color,
    val lastMoveDark: Color,
    val selectedSquare: Color
) {
    WALNUT(
        displayName = "Ceviz",
        lightSquare = Color(0xFFF0D9B5),
        darkSquare = Color(0xFFB58863),
        lastMoveLight = Color(0xFFCDD26A),
        lastMoveDark = Color(0xFFAAA23A),
        selectedSquare = Color(0xAA2563EB)
    ),
    OLIVE(
        displayName = "Zeytin",
        lightSquare = Color(0xFFEEEED2),
        darkSquare = Color(0xFF769656),
        lastMoveLight = Color(0xFFF6F669),
        lastMoveDark = Color(0xFFBACA44),
        selectedSquare = Color(0xAA2563EB)
    ),
    AMOLED_SLATE(
        displayName = "Gece Mavi",
        lightSquare = Color(0xFFCBD5E1),
        darkSquare = Color(0xFF475569),
        lastMoveLight = Color(0xFF93C5FD),
        lastMoveDark = Color(0xFF3B82F6),
        selectedSquare = Color(0xAAE8B87D)
    )
}

// Eval bar colors
val EvalBarWhite = Color(0xFFF5ECEA)
val EvalBarBlack = Color(0xFF211A1A)
val ArrowBestGreen = Color(0xD94ADE80)
val ArrowBlunderRed = Color(0xD9F87171)
val ArrowThreatAmber = Color(0xD9FBBF24)
val ArrowPlanBlue = Color(0xD960A5FA)
