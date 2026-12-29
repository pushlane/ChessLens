package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.chess.Piece
import com.example.ui.theme.ChessPieceSet
import com.example.ui.theme.LocalPieceSet

/**
 * Tactile chess-wood & espresso tile palettes inspired by the Walnut piece preview icon.
 * Gives every section icon a cohesive, warm, physical chess aesthetic instead of flat blue squares.
 */
enum class ChessTileTone(
    val topColor: Color,
    val bottomColor: Color,
    val borderHighlight: Color,
    val contentTint: Color
) {
    WALNUT(
        topColor = Color(0xFFC2956C),
        bottomColor = Color(0xFF9A6F4B),
        borderHighlight = Color(0x44FFF3E0),
        contentTint = Color(0xFFFAF3EA)
    ),
    OLIVE(
        topColor = Color(0xFF84A562),
        bottomColor = Color(0xFF5F7D43),
        borderHighlight = Color(0x40F2FDE4),
        contentTint = Color(0xFFF6FBE8)
    ),
    AMBER(
        topColor = Color(0xFFC99958),
        bottomColor = Color(0xFF986D37),
        borderHighlight = Color(0x44FFF6DF),
        contentTint = Color(0xFFFFF8EC)
    ),
    SLATE(
        topColor = Color(0xFF6A7E91),
        bottomColor = Color(0xFF4B5C6D),
        borderHighlight = Color(0x38EBF4FC),
        contentTint = Color(0xFFF1F5F8)
    ),
    TERRACOTTA(
        topColor = Color(0xFFB16A5D),
        bottomColor = Color(0xFF85493F),
        borderHighlight = Color(0x3CFFEBE6),
        contentTint = Color(0xFFFDF3F0)
    ),
    PLUM(
        topColor = Color(0xFF7E6881),
        bottomColor = Color(0xFF5C4A5E),
        borderHighlight = Color(0x38F8EEFA),
        contentTint = Color(0xFFF7F1F8)
    )
}

/**
 * Rounded chess-wood tile displaying an authentic bundled chess piece vector (`cburnett` / `merida`).
 */
@Composable
fun ChessPieceIconTile(
    piece: Piece,
    tone: ChessTileTone,
    modifier: Modifier = Modifier,
    pieceSet: ChessPieceSet = LocalPieceSet.current,
    size: Dp = 40.dp,
    cornerRadius: Dp = 11.dp,
    customTopColor: Color? = null,
    customBottomColor: Color? = null,
    contentDescription: String? = null
) {
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val brush = remember(tone, customTopColor, customBottomColor) {
        Brush.verticalGradient(
            colors = listOf(
                customTopColor ?: tone.topColor,
                customBottomColor ?: tone.bottomColor
            )
        )
    }
    val innerPad = remember(size) { (size * 0.12f).coerceAtLeast(3.dp) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(brush)
            .border(0.9.dp, tone.borderHighlight, shape)
            .padding(innerPad)
    ) {
        Image(
            painter = painterResource(pieceDrawableRes(piece, pieceSet)),
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Rounded chess-wood tile displaying a crisp warm-ivory emblem icon, visually unified with [ChessPieceIconTile].
 */
@Composable
fun ChessEmblemTile(
    icon: ImageVector,
    tone: ChessTileTone,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = (size * 0.54f),
    cornerRadius: Dp = 11.dp,
    contentDescription: String? = null
) {
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val brush = remember(tone) {
        Brush.verticalGradient(colors = listOf(tone.topColor, tone.bottomColor))
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(brush)
            .border(0.9.dp, tone.borderHighlight, shape)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tone.contentTint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Circular warm-toned avatar badge matching the beveled chess-wood tile family.
 */
@Composable
fun ChessAvatarTile(
    initial: String?,
    fallbackIcon: ImageVector,
    tone: ChessTileTone,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    shape: Shape = CircleShape
) {
    val brush = remember(tone) {
        Brush.verticalGradient(colors = listOf(tone.topColor, tone.bottomColor))
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(brush)
            .border(1.dp, tone.borderHighlight, shape)
    ) {
        if (!initial.isNullOrBlank()) {
            Text(
                text = initial,
                fontSize = (size.value * 0.42f).sp,
                fontWeight = FontWeight.Bold,
                color = tone.contentTint
            )
        } else {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = tone.contentTint,
                modifier = Modifier.size(size * 0.52f)
            )
        }
    }
}
