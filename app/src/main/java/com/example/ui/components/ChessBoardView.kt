package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.audio.ChessSoundEngine
import com.example.core.audio.ChessSoundEvent
import com.example.core.chess.ArrowColor
import com.example.core.chess.BoardArrow
import com.example.core.chess.BoardInputMode
import com.example.core.chess.ChessMove
import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.HighlightSquare
import com.example.core.chess.MoveQuality
import com.example.core.chess.Piece
import com.example.core.chess.PieceType
import com.example.core.chess.Square
import com.example.core.chess.computeEdgeSafeBadgeOffset
import com.example.ui.theme.ActionBlueAccent
import com.example.ui.theme.ActionBluePrimary
import com.example.ui.theme.ArrowBestGreen
import com.example.ui.theme.ArrowBlunderRed
import com.example.ui.theme.ArrowPlanBlue
import com.example.ui.theme.ArrowThreatAmber
import com.example.ui.theme.EngineArrowPalette
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.LocalBoardInteractionSettings
import com.example.ui.theme.LocalBoardTheme
import com.example.ui.theme.LocalPieceSet
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlin.math.abs
import kotlin.math.sqrt

private val RANK_LABELS = arrayOf("1", "2", "3", "4", "5", "6", "7", "8")
private val FILE_LABELS = arrayOf("a", "b", "c", "d", "e", "f", "g", "h")
private val PROMO_ORDER = listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT)
private val BOARD_SHAPE = RoundedCornerShape(10.dp)
private val DRAG_LIFT_SPRING = spring<Float>(dampingRatio = 0.72f, stiffness = 460f)
private val BADGE_POP_SPRING = spring<Float>(dampingRatio = 0.58f, stiffness = 460f)
private val CHECK_GLOW_COLORS = listOf(Color(0xF0FF2244), Color(0x88CC0022), Color.Transparent)
private val DRAG_SHADOW_COLORS = listOf(Color(0x5A000000), Color(0x1E000000), Color.Transparent)

private val SELECT_FRAME_COLOR = Color(0x6BFFFFFF)
private val HOVER_LEGAL_FILL = Color(0x3D58A6FF)
private val HOVER_ILLEGAL_FILL = Color(0x1AFFFFFF)
private val HOVER_LEGAL_RING = Color(0xD958A6FF)
private val HOVER_ILLEGAL_RING = Color(0x8CFFFFFF)
private val ARROW_HALO_COLOR = Color(0x45000000)

/**
 * Multi-layer GPU-composited ChessBoardView (120Hz zero-allocation hot path):
 *  - Layer 1: Cached static 8x8 board squares + coordinates (zero redraw on selection/drag/animation)
 *  - Layer 2: Highlights, last move, crisp selection frame, check radial glow, live drag hover ring & dual-contrast legal indicators (64-bit Long bitmask + 64-square FloatArray LUT)
 *  - Layer 3A: Stationary vector pieces via O(1) PiecePainterAtlas (zero redraw during piece slides, drags, or badge pop!)
 *  - Layer 3B: Isolated GPU `graphicsLayer`-translated sliding piece (0 vector redraws per slide frame)
 *  - Layer 4: Halo-outlined analysis arrows (trig-free Float unit vectors) + glossy animated floating move quality badge
 *  - Layer 5: Cell-sized GPU-translated dragged piece with realistic drop shadow (zero recomposition per frame)
 *  - Layer 6: Polished in-board pawn promotion picker (Vezir / Kale / Fil / At)
 */
@Composable
fun ChessBoardView(
    fen: String,
    modifier: Modifier = Modifier,
    flipped: Boolean = false,
    showCoordinates: Boolean = true,
    interactive: Boolean = true,
    lastMoveFrom: Square? = null,
    lastMoveTo: Square? = null,
    lastMoveQuality: MoveQuality = MoveQuality.UNKNOWN,
    arrows: List<BoardArrow> = emptyList(),
    focusedPvRank: Int? = null,
    onArrowTap: ((BoardArrow) -> Unit)? = null,
    highlights: List<HighlightSquare> = emptyList(),
    onSquareTap: ((Square) -> Unit)? = null,
    allowMoveConfirmation: Boolean = true,
    onMoveAttempt: (ChessMove) -> Unit = {}
) {
    val boardTheme = LocalBoardTheme.current
    val pieceSet = LocalPieceSet.current
    val interactionPrefs = LocalBoardInteractionSettings.current
    val painters = rememberPiecePainters(pieceSet)
    val haptic = LocalHapticFeedback.current

    val boardState = remember(fen) {
        runCatching { ChessRulesEngine.parseFen(fen) }.getOrNull()
    }
    var selectedSquare by remember(fen, flipped) { mutableStateOf<Square?>(null) }
    var pendingPromotions by remember(fen, flipped) { mutableStateOf<List<ChessMove>>(emptyList()) }
    var pendingConfirmMove by remember(fen, flipped) { mutableStateOf<ChessMove?>(null) }
    var draggingPiece by remember(fen, flipped) { mutableStateOf<Piece?>(null) }
    var dragFromSquare by remember(fen, flipped) { mutableStateOf<Square?>(null) }
    var dragHoverSquare by remember(fen, flipped) { mutableStateOf<Square?>(null) }
    val dragXState = remember(fen, flipped) { mutableFloatStateOf(0f) }
    val dragYState = remember(fen, flipped) { mutableFloatStateOf(0f) }

    // Smooth Lichess-style piece slide transition honoring PieceAnimationSpeed (#30)
    val slideProgress = remember { Animatable(1f) }
    var isSlidingActive by remember { mutableStateOf(false) }
    LaunchedEffect(fen, lastMoveFrom, lastMoveTo, interactionPrefs.animationSpeed) {
        val dur = interactionPrefs.animationSpeed.durationMs
        if (dur > 0 && lastMoveFrom != null && lastMoveTo != null) {
            isSlidingActive = true
            try {
                slideProgress.snapTo(0f)
                slideProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = dur, easing = FastOutSlowInEasing)
                )
            } finally {
                isSlidingActive = false
            }
        } else {
            isSlidingActive = false
            slideProgress.snapTo(1f)
        }
    }

    val legalTargets = remember(boardState, selectedSquare) {
        if (boardState == null || selectedSquare == null) emptyList()
        else ChessRulesEngine.generateLegalMoves(boardState, selectedSquare)
    }
    // 64-bit bitmask of legal destination squares (zero HashSet heap allocation on square tap!)
    val legalTargetMask = remember(legalTargets) {
        var mask = 0L
        for (i in legalTargets.indices) {
            val sq = legalTargets[i].to
            mask = mask or (1L shl ((sq.rank shl 3) or sq.file))
        }
        mask
    }
    val currentLegalTargets by rememberUpdatedState(legalTargets)
    val currentSelectedSquare by rememberUpdatedState(selectedSquare)
    val currentOnMoveAttempt by rememberUpdatedState(onMoveAttempt)
    val currentOnSquareTap by rememberUpdatedState(onSquareTap)
    val currentInteractionPrefs by rememberUpdatedState(interactionPrefs)

    val checkedKingSquare = remember(boardState) {
        if (boardState != null && ChessRulesEngine.isInCheck(boardState, boardState.sideToMove)) {
            ChessRulesEngine.findKing(boardState, boardState.sideToMove)
        } else null
    }

    val highlightMap = remember(highlights) {
        if (highlights.isEmpty()) emptyMap() else highlights.associateBy { it.square }
    }

    val dragScaleState = animateFloatAsState(
        targetValue = if (draggingPiece != null) 1.24f else 1f,
        animationSpec = DRAG_LIFT_SPRING,
        label = "pieceLift"
    )

    val showMoveBadge = lastMoveTo != null && lastMoveQuality != MoveQuality.UNKNOWN
    val badgePopScaleState = animateFloatAsState(
        targetValue = if (showMoveBadge) 1f else 0f,
        animationSpec = BADGE_POP_SPRING,
        label = "moveBadgePop"
    )

    val labelPaint = remember {
        Paint().apply {
            isAntiAlias = true
            typeface = Typeface.DEFAULT_BOLD
        }
    }

    val badgeTextPaint = remember {
        Paint().apply {
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = android.graphics.Color.WHITE
        }
    }

    val orderedArrows = remember(arrows, focusedPvRank) {
        if (arrows.size <= 1) arrows
        else arrows.sortedBy { arrow ->
            EngineArrowPalette.drawOrderPriority(
                pvRank = arrow.pvRank,
                isBlunder = arrow.color == ArrowColor.BLUNDER_RED,
                isFocused = focusedPvRank != null && arrow.pvRank == focusedPvRank
            )
        }
    }
    val rankedArrowCount = remember(arrows) { arrows.count { it.pvRank != null } }
    val currentOrderedArrows by rememberUpdatedState(orderedArrows)
    val currentOnArrowTap by rememberUpdatedState(onArrowTap)

    val rankBadgeTextPaint = remember {
        Paint().apply {
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = android.graphics.Color.WHITE
        }
    }

    val sharedArrowPath = remember { Path() }

    fun findTappedRankedArrow(tapX: Float, tapY: Float, tappedSquare: Square, boardPx: Float): BoardArrow? {
        val list = currentOrderedArrows
        if (list.isEmpty() || boardPx <= 0f) return null
        val cell = boardPx / 8f
        val halfCell = cell * 0.5f
        val maxDistSq = (cell * 0.30f) * (cell * 0.30f)
        for (i in list.lastIndex downTo 0) {
            val arrow = list[i]
            if (arrow.pvRank == null) continue
            if (arrow.to == tappedSquare) return arrow
            val fCol = if (flipped) 7 - arrow.from.file else arrow.from.file
            val fRow = if (flipped) arrow.from.rank else 7 - arrow.from.rank
            val tCol = if (flipped) 7 - arrow.to.file else arrow.to.file
            val tRow = if (flipped) arrow.to.rank else 7 - arrow.to.rank
            val ax = fCol * cell + halfCell
            val ay = fRow * cell + halfCell
            val bx = tCol * cell + halfCell
            val by = tRow * cell + halfCell
            val vx = bx - ax
            val vy = by - ay
            val segLenSq = vx * vx + vy * vy
            if (segLenSq <= 1f) continue
            val tProj = (((tapX - ax) * vx + (tapY - ay) * vy) / segLenSq).coerceIn(0.15f, 1f)
            val px = ax + vx * tProj
            val py = ay + vy * tProj
            val dx = tapX - px
            val dy = tapY - py
            if (dx * dx + dy * dy <= maxDistSq) return arrow
        }
        return null
    }

    fun offsetToSquare(x: Float, y: Float, boardPx: Float): Square? {
        if (boardPx <= 0f) return null
        val cell = boardPx / 8f
        val col = (x / cell).toInt()
        val row = (y / cell).toInt()
        if (col !in 0..7 || row !in 0..7) return null
        val file = if (flipped) 7 - col else col
        val rank = if (flipped) row else 7 - row
        return Square.of(file, rank)
    }

    fun commitMoveNow(chosen: ChessMove) {
        val st = boardState
        val movedPiece = st?.pieceAt(chosen.from)
        val isCapture = st?.pieceAt(chosen.to) != null ||
            (movedPiece?.type == PieceType.PAWN && chosen.to == st.enPassant)
        val isCastle = movedPiece?.type == PieceType.KING && abs(chosen.to.file - chosen.from.file) == 2
        val after = st?.let { ChessRulesEngine.applyMoveUnchecked(it, chosen) }
        val givesCheck = after != null && ChessRulesEngine.isInCheck(after, after.sideToMove)
        val givesMate = givesCheck && after != null && !ChessRulesEngine.hasAnyLegalMove(after)

        val soundEvent = when {
            givesMate -> ChessSoundEvent.GAME_END
            givesCheck -> if (currentInteractionPrefs.soundPack == com.example.core.audio.SoundPack.STANDARD && isCapture) {
                ChessSoundEvent.CAPTURE
            } else {
                ChessSoundEvent.CHECK
            }
            chosen.promotion != null -> ChessSoundEvent.PROMOTE
            isCastle -> ChessSoundEvent.CASTLE
            isCapture -> ChessSoundEvent.CAPTURE
            else -> ChessSoundEvent.MOVE
        }
        ChessSoundEngine.play(soundEvent, currentInteractionPrefs.soundPack)
        haptic.performHapticFeedback(
            if (isCapture || givesCheck) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
        )
        selectedSquare = null
        pendingConfirmMove = null
        currentOnMoveAttempt(chosen)
    }

    fun dispatchMoves(matching: List<ChessMove>) {
        if (matching.isEmpty()) return
        val hasPromoOptions = matching.size > 1 && matching.any { it.promotion != null }
        if (hasPromoOptions) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            pendingPromotions = matching
        } else {
            val chosen = matching.first()
            if (allowMoveConfirmation && currentInteractionPrefs.confirmMove) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                selectedSquare = null
                pendingConfirmMove = chosen
            } else {
                commitMoveNow(chosen)
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(1f)
            .clip(BOARD_SHAPE)
            .border(1.2.dp, LichessBorder.copy(alpha = 0.9f), BOARD_SHAPE)
            .semantics { contentDescription = "Etkileşimli satranç tahtası" }
            .pointerInput(boardState, flipped, interactive, onSquareTap, interactionPrefs.inputMode) {
                val tapOnlySq = currentOnSquareTap
                if (tapOnlySq != null) {
                    detectTapGestures { offset ->
                        val sq = offsetToSquare(offset.x, offset.y, size.width.toFloat()) ?: return@detectTapGestures
                        tapOnlySq(sq)
                    }
                    return@pointerInput
                }
                if (!interactive || boardState == null) return@pointerInput
                if (currentInteractionPrefs.inputMode == BoardInputMode.DRAG_ONLY) return@pointerInput
                detectTapGestures { offset ->
                    if (pendingPromotions.isNotEmpty()) {
                        pendingPromotions = emptyList()
                        return@detectTapGestures
                    }
                    if (pendingConfirmMove != null) {
                        pendingConfirmMove = null
                        return@detectTapGestures
                    }
                    val sq = offsetToSquare(offset.x, offset.y, size.width.toFloat()) ?: return@detectTapGestures
                    val curSel = currentSelectedSquare
                    if (curSel != null) {
                        val matching = currentLegalTargets.filter { it.to == sq }
                        if (matching.isNotEmpty()) {
                            dispatchMoves(matching)
                            return@detectTapGestures
                        }
                    }
                    val piece = boardState.pieceAt(sq)
                    if (piece != null && piece.color == boardState.sideToMove) {
                        if (selectedSquare != sq) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        selectedSquare = sq
                    } else {
                        selectedSquare = null
                        val arrowCallback = currentOnArrowTap
                        if (arrowCallback != null) {
                            val hitArrow = findTappedRankedArrow(offset.x, offset.y, sq, size.width.toFloat())
                            if (hitArrow != null) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                arrowCallback(hitArrow)
                            }
                        }
                    }
                }
            }
            .pointerInput(boardState, flipped, interactive, onSquareTap, interactionPrefs.inputMode) {
                if (currentOnSquareTap != null) return@pointerInput
                if (!interactive || boardState == null) return@pointerInput
                if (currentInteractionPrefs.inputMode == BoardInputMode.TAP_ONLY) return@pointerInput
                detectDragGestures(
                    onDragStart = { offset ->
                        if (pendingPromotions.isNotEmpty() || pendingConfirmMove != null) return@detectDragGestures
                        val sq = offsetToSquare(offset.x, offset.y, size.width.toFloat()) ?: return@detectDragGestures
                        val piece = boardState.pieceAt(sq)
                        if (piece != null && piece.color == boardState.sideToMove) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            dragFromSquare = sq
                            dragHoverSquare = sq
                            draggingPiece = piece
                            dragXState.floatValue = offset.x
                            dragYState.floatValue = offset.y
                            selectedSquare = sq
                        }
                    },
                    onDrag = { change, _ ->
                        if (draggingPiece != null) {
                            change.consume()
                            val px = change.position.x
                            val py = change.position.y
                            dragXState.floatValue = px
                            dragYState.floatValue = py
                            val hovered = offsetToSquare(px, py, size.width.toFloat())
                            if (hovered != dragHoverSquare) {
                                dragHoverSquare = hovered
                            }
                        }
                    },
                    onDragEnd = {
                        val from = dragFromSquare
                        val to = offsetToSquare(dragXState.floatValue, dragYState.floatValue, size.width.toFloat())
                        if (from != null && to != null && from != to) {
                            val cached = if (from == currentSelectedSquare) currentLegalTargets
                            else ChessRulesEngine.generateLegalMoves(boardState, from)
                            val matching = cached.filter { it.to == to }
                            if (matching.isNotEmpty()) {
                                dispatchMoves(matching)
                            }
                        }
                        dragFromSquare = null
                        dragHoverSquare = null
                        draggingPiece = null
                    },
                    onDragCancel = {
                        dragFromSquare = null
                        dragHoverSquare = null
                        draggingPiece = null
                    }
                )
            }
    ) {
        val density = LocalDensity.current
        val cellDp = maxWidth / 8f
        val cellPx = with(density) { cellDp.toPx() }
        val bitmapAtlas = rememberPieceBitmaps(pieceSet = pieceSet, cellPx = cellPx)

        // Pre-computed 64-square Top-Left coordinate LUT [x0, y0, x1, y1, ...] (eliminates Offset allocs per frame!)
        val squareCoordLut = remember(cellPx, flipped) {
            FloatArray(128).also { lut ->
                for (i in 0 until 64) {
                    val file = i and 7
                    val rank = i ushr 3
                    val col = if (flipped) 7 - file else file
                    val row = if (flipped) rank else 7 - rank
                    lut[i shl 1] = col * cellPx
                    lut[(i shl 1) or 1] = row * cellPx
                }
            }
        }

        // Pre-cached strokes & radial check brush (eliminates per-frame Canvas allocations)
        val highlightStroke = remember(cellPx) { Stroke(width = (cellPx * 0.07f).coerceAtLeast(1f)) }
        val captureOuterStroke = remember(cellPx) { Stroke(width = (cellPx * 0.095f).coerceAtLeast(1.5f)) }
        val captureInnerStroke = remember(cellPx) { Stroke(width = (cellPx * 0.055f).coerceAtLeast(1f)) }
        val selectFrameStroke = remember(cellPx) { Stroke(width = (cellPx * 0.055f).coerceAtLeast(1.5f)) }
        val hoverRingStroke = remember(cellPx) { Stroke(width = (cellPx * 0.07f).coerceAtLeast(2f)) }
        val checkedKingBrush = remember(checkedKingSquare, cellPx, flipped) {
            if (checkedKingSquare == null || cellPx <= 0f) null
            else {
                val idx = ((checkedKingSquare.rank shl 3) or checkedKingSquare.file) shl 1
                val center = Offset(squareCoordLut[idx] + cellPx * 0.5f, squareCoordLut[idx or 1] + cellPx * 0.5f)
                Brush.radialGradient(colors = CHECK_GLOW_COLORS, center = center, radius = cellPx * 0.68f)
            }
        }
        val dragShadowBrush = remember(cellPx) {
            if (cellPx <= 0f) null
            else Brush.radialGradient(
                colors = DRAG_SHADOW_COLORS,
                center = Offset(cellPx * 0.5f, cellPx * 0.84f),
                radius = cellPx * 0.36f
            )
        }
        val threatDashEffect = remember(cellPx) {
            val dash = (cellPx * 0.14f).coerceAtLeast(4f)
            val gap = (cellPx * 0.08f).coerceAtLeast(3f)
            PathEffect.dashPathEffect(floatArrayOf(dash, gap), 0f)
        }

        // Layer 1: Static 8x8 board squares & coordinates (cached until theme/flip/coords change)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val cell = size.width / 8f
                    val light = boardTheme.lightSquare
                    val dark = boardTheme.darkSquare
                    val rankLabelColors = IntArray(8) { i ->
                        val rowRank = if (flipped) i else 7 - i
                        val isLightSq = ((if (flipped) 7 else 0) + rowRank) % 2 == 1
                        val c = if (isLightSq) dark else light
                        android.graphics.Color.argb(
                            225, (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()
                        )
                    }
                    val fileLabelColors = IntArray(8) { i ->
                        val colFile = if (flipped) 7 - i else i
                        val isLightSq = (colFile + (if (flipped) 7 else 0)) % 2 == 1
                        val c = if (isLightSq) dark else light
                        android.graphics.Color.argb(
                            225, (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()
                        )
                    }
                    onDrawBehind {
                        val sqSize = Size(cell, cell)
                        for (rank in 0..7) {
                            for (file in 0..7) {
                                val isLight = ((file + rank) and 1) == 1
                                val col = if (flipped) 7 - file else file
                                val row = if (flipped) rank else 7 - rank
                                drawRect(
                                    color = if (isLight) light else dark,
                                    topLeft = Offset(col * cell, row * cell),
                                    size = sqSize
                                )
                            }
                        }
                        if (showCoordinates) {
                            labelPaint.textSize = (cell * 0.175f).coerceIn(8f, cell * 0.22f)
                            for (i in 0..7) {
                                val colFile = if (flipped) 7 - i else i
                                val rowRank = if (flipped) i else 7 - i
                                labelPaint.color = rankLabelColors[i]
                                drawContext.canvas.nativeCanvas.drawText(
                                    RANK_LABELS[rowRank],
                                    cell * 0.06f,
                                    i * cell + cell * 0.21f,
                                    labelPaint
                                )
                                labelPaint.color = fileLabelColors[i]
                                drawContext.canvas.nativeCanvas.drawText(
                                    FILE_LABELS[colFile],
                                    (i + 1) * cell - cell * 0.19f,
                                    8 * cell - cell * 0.07f,
                                    labelPaint
                                )
                            }
                        }
                    }
                }
        )

        // Layer 2: Dynamic last-move, crisp selection frame, live drag hover ring, check glow & legal indicators
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cell = size.width / 8f
            val halfCell = cell * 0.5f
            val sqSize = Size(cell, cell)

            lastMoveFrom?.let { sq ->
                val lutIdx = ((sq.rank shl 3) or sq.file) shl 1
                drawRect(
                    color = if (sq.isLight) boardTheme.lastMoveLight else boardTheme.lastMoveDark,
                    topLeft = Offset(squareCoordLut[lutIdx], squareCoordLut[lutIdx or 1]),
                    size = sqSize
                )
            }
            lastMoveTo?.let { sq ->
                val lutIdx = ((sq.rank shl 3) or sq.file) shl 1
                drawRect(
                    color = if (sq.isLight) boardTheme.lastMoveLight else boardTheme.lastMoveDark,
                    topLeft = Offset(squareCoordLut[lutIdx], squareCoordLut[lutIdx or 1]),
                    size = sqSize
                )
            }
            selectedSquare?.let { sq ->
                val lutIdx = ((sq.rank shl 3) or sq.file) shl 1
                val tlX = squareCoordLut[lutIdx]
                val tlY = squareCoordLut[lutIdx or 1]
                drawRect(color = boardTheme.selectedSquare, topLeft = Offset(tlX, tlY), size = sqSize)
                val inset = cell * 0.03f
                drawRect(
                    color = SELECT_FRAME_COLOR,
                    topLeft = Offset(tlX + inset, tlY + inset),
                    size = Size(cell - inset * 2f, cell - inset * 2f),
                    style = selectFrameStroke
                )
            }
            // Live drag hover target highlight under finger (O(1) 64-bit bitmask test)
            val hovered = dragHoverSquare
            if (draggingPiece != null && hovered != null && hovered != dragFromSquare) {
                val sqIdx = (hovered.rank shl 3) or hovered.file
                val lutIdx = sqIdx shl 1
                val tlX = squareCoordLut[lutIdx]
                val tlY = squareCoordLut[lutIdx or 1]
                val isLegalHover = (legalTargetMask and (1L shl sqIdx)) != 0L
                drawRect(
                    color = if (isLegalHover) HOVER_LEGAL_FILL else HOVER_ILLEGAL_FILL,
                    topLeft = Offset(tlX, tlY),
                    size = sqSize
                )
                drawRect(
                    color = if (isLegalHover) HOVER_LEGAL_RING else HOVER_ILLEGAL_RING,
                    topLeft = Offset(tlX + cell * 0.035f, tlY + cell * 0.035f),
                    size = Size(cell * 0.93f, cell * 0.93f),
                    style = hoverRingStroke
                )
            }
            for ((sq, hl) in highlightMap) {
                val lutIdx = ((sq.rank shl 3) or sq.file) shl 1
                val tlX = squareCoordLut[lutIdx]
                val tlY = squareCoordLut[lutIdx or 1]
                val ringColor = hl.color.toComposeColor()
                drawRect(color = ringColor.copy(alpha = 0.24f), topLeft = Offset(tlX, tlY), size = sqSize)
                drawRect(
                    color = ringColor,
                    topLeft = Offset(tlX + cell * 0.04f, tlY + cell * 0.04f),
                    size = Size(cell * 0.92f, cell * 0.92f),
                    style = highlightStroke
                )
            }
            if (checkedKingSquare != null && checkedKingBrush != null) {
                val lutIdx = ((checkedKingSquare.rank shl 3) or checkedKingSquare.file) shl 1
                drawCircle(
                    brush = checkedKingBrush,
                    center = Offset(squareCoordLut[lutIdx] + halfCell, squareCoordLut[lutIdx or 1] + halfCell),
                    radius = cell * 0.68f
                )
            }
            if (boardState != null) {
                for (i in legalTargets.indices) {
                    val move = legalTargets[i]
                    val lutIdx = ((move.to.rank shl 3) or move.to.file) shl 1
                    val center = Offset(squareCoordLut[lutIdx] + halfCell, squareCoordLut[lutIdx or 1] + halfCell)
                    val isCapture = boardState.pieceAt(move.to) != null || move.to == boardState.enPassant
                    if (isCapture) {
                        drawCircle(
                            color = Color(0x40FFFFFF),
                            radius = cell * 0.44f,
                            center = center,
                            style = captureOuterStroke
                        )
                        drawCircle(
                            color = Color(0x78000000),
                            radius = cell * 0.44f,
                            center = center,
                            style = captureInnerStroke
                        )
                    } else {
                        drawCircle(
                            color = Color(0x28FFFFFF),
                            radius = cell * 0.175f,
                            center = center
                        )
                        drawCircle(
                            color = Color(0x5A000000),
                            radius = cell * 0.15f,
                            center = center
                        )
                    }
                }
            }
        }

        // Layer 3A: Stationary GPU-cached bitmap pieces (NEVER re-tessellates vectors during 120Hz slides or drags!)
        val slidingTargetSq = if (isSlidingActive && lastMoveFrom != null && lastMoveTo != null) lastMoveTo else null
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cell = size.width / 8f
            val pieceInset = cell * 0.03f
            val pieceSide = (cell - pieceInset * 2f).coerceAtLeast(1f)
            val pieceSize = Size(pieceSide, pieceSide)
            val dstIntSize = IntSize(pieceSide.toInt().coerceAtLeast(1), pieceSide.toInt().coerceAtLeast(1))

            if (boardState != null) {
                val allSquares = Square.ALL_64
                val board = boardState.board
                for (i in 0 until 64) {
                    val piece = board[i] ?: continue
                    val sq = allSquares[i]
                    if (sq == dragFromSquare || sq == slidingTargetSq) continue
                    val lutIdx = i shl 1
                    val left = squareCoordLut[lutIdx] + pieceInset
                    val top = squareCoordLut[lutIdx or 1] + pieceInset
                    val cachedBmp = bitmapAtlas?.get(piece)
                    if (cachedBmp != null) {
                        drawImage(
                            image = cachedBmp,
                            dstOffset = IntOffset(left.toInt(), top.toInt()),
                            dstSize = dstIntSize,
                            filterQuality = FilterQuality.Medium
                        )
                    } else {
                        val painter = painters[piece]
                        translate(left = left, top = top) {
                            with(painter) {
                                draw(size = pieceSize)
                            }
                        }
                    }
                }
            }
        }

        // Layer 3B: Isolated GPU-translated sliding piece (0 stationary redraws per slide frame!)
        val slidingPiece = if (slidingTargetSq != null && boardState != null) {
            boardState.pieceAt(slidingTargetSq)
        } else null
        if (slidingPiece != null && lastMoveFrom != null && slidingTargetSq != null && cellPx > 0f) {
            val slidingBmp = bitmapAtlas?.get(slidingPiece)
            val painter = painters[slidingPiece]
            val fromLut = ((lastMoveFrom.rank shl 3) or lastMoveFrom.file) shl 1
            val toLut = ((slidingTargetSq.rank shl 3) or slidingTargetSq.file) shl 1
            val startX = squareCoordLut[fromLut]
            val startY = squareCoordLut[fromLut or 1]
            val deltaX = squareCoordLut[toLut] - startX
            val deltaY = squareCoordLut[toLut or 1] - startY
            val pieceInsetPx = cellPx * 0.03f
            Canvas(
                modifier = Modifier
                    .size(cellDp)
                    .graphicsLayer {
                        val t = slideProgress.value
                        translationX = startX + deltaX * t
                        translationY = startY + deltaY * t
                    }
            ) {
                val side = (size.width - pieceInsetPx * 2f).coerceAtLeast(1f)
                if (slidingBmp != null) {
                    drawImage(
                        image = slidingBmp,
                        dstOffset = IntOffset(pieceInsetPx.toInt(), pieceInsetPx.toInt()),
                        dstSize = IntSize(side.toInt().coerceAtLeast(1), side.toInt().coerceAtLeast(1)),
                        filterQuality = FilterQuality.Medium
                    )
                } else {
                    val pieceSize = Size(side, side)
                    translate(left = pieceInsetPx, top = pieceInsetPx) {
                        with(painter) {
                            draw(size = pieceSize)
                        }
                    }
                }
            }
        }

        // Layer 4: Halo-outlined hierarchical analysis arrows + pending confirmation arrow + glossy move quality badge
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cell = size.width / 8f
            val halfCell = cell * 0.5f
            val hasMultiPv = rankedArrowCount > 0
            val showRankBadges = rankedArrowCount > 1
            for (i in orderedArrows.indices) {
                val arrow = orderedArrows[i]
                val fIdx = ((arrow.from.rank shl 3) or arrow.from.file) shl 1
                val tIdx = ((arrow.to.rank shl 3) or arrow.to.file) shl 1
                val rank = arrow.pvRank
                if (rank != null) {
                    val style = EngineArrowPalette.forRank(rank)
                    val isFocused = focusedPvRank != null && focusedPvRank == rank
                    val isDimmed = focusedPvRank != null && focusedPvRank != rank
                    val effectiveAlpha = when {
                        isFocused -> EngineArrowPalette.FOCUSED_ALPHA
                        isDimmed -> style.arrowAlpha * EngineArrowPalette.DIMMED_ALPHA_MULTIPLIER
                        else -> style.arrowAlpha
                    }
                    val scaleMul = if (isFocused) EngineArrowPalette.FOCUSED_WIDTH_MULTIPLIER else 1f
                    val haloAlpha = when {
                        isFocused -> 0.48f
                        isDimmed -> style.haloAlpha * 0.30f
                        else -> style.haloAlpha
                    }
                    val badgeNum = if (showRankBadges && (rank <= 3 || isFocused)) rank else null
                    val badgeAlpha = when {
                        isFocused -> 0.98f
                        isDimmed -> 0.35f
                        else -> (style.arrowAlpha + 0.16f).coerceAtMost(0.96f)
                    }
                    drawAnalysisArrow(
                        fromX = squareCoordLut[fIdx] + halfCell,
                        fromY = squareCoordLut[fIdx or 1] + halfCell,
                        toX = squareCoordLut[tIdx] + halfCell,
                        toY = squareCoordLut[tIdx or 1] + halfCell,
                        cell = cell,
                        color = style.baseColor.copy(alpha = effectiveAlpha),
                        haloColor = Color.Black.copy(alpha = haloAlpha),
                        shaftWidthRatio = style.shaftWidthRatio * scaleMul,
                        headLengthRatio = style.headLengthRatio * scaleMul,
                        headHalfWidthRatio = style.headHalfWidthRatio * scaleMul,
                        path = sharedArrowPath,
                        rankBadge = badgeNum,
                        badgeFillColor = style.baseColor.copy(alpha = badgeAlpha),
                        badgeTextAlpha = if (isDimmed) 0.45f else 1f,
                        rankBadgePaint = rankBadgeTextPaint
                    )
                } else {
                    val isBlunder = arrow.color == ArrowColor.BLUNDER_RED
                    val isThreat = arrow.color == ArrowColor.THREAT_AMBER
                    val semanticColor = when (arrow.color) {
                        ArrowColor.BLUNDER_RED -> EngineArrowPalette.BlunderArrowRed
                        ArrowColor.THREAT_AMBER -> EngineArrowPalette.ThreatArrowAmber
                        else -> arrow.color.toComposeColor()
                    }
                    val semanticHalo = if (isBlunder) EngineArrowPalette.BlunderContrastRim else ARROW_HALO_COLOR
                    drawAnalysisArrow(
                        fromX = squareCoordLut[fIdx] + halfCell,
                        fromY = squareCoordLut[fIdx or 1] + halfCell,
                        toX = squareCoordLut[tIdx] + halfCell,
                        toY = squareCoordLut[tIdx or 1] + halfCell,
                        cell = cell,
                        color = semanticColor,
                        haloColor = semanticHalo,
                        shaftWidthRatio = if (isBlunder) 0.158f else 0.135f,
                        headLengthRatio = if (isBlunder) 0.38f else 0.35f,
                        headHalfWidthRatio = if (isBlunder) 0.22f else 0.205f,
                        path = sharedArrowPath,
                        pathEffect = if (isThreat && hasMultiPv) threatDashEffect else null
                    )
                }
            }
            val confirmCandidate = pendingConfirmMove
            if (confirmCandidate != null) {
                val fIdx = ((confirmCandidate.from.rank shl 3) or confirmCandidate.from.file) shl 1
                val tIdx = ((confirmCandidate.to.rank shl 3) or confirmCandidate.to.file) shl 1
                drawAnalysisArrow(
                    fromX = squareCoordLut[fIdx] + halfCell,
                    fromY = squareCoordLut[fIdx or 1] + halfCell,
                    toX = squareCoordLut[tIdx] + halfCell,
                    toY = squareCoordLut[tIdx or 1] + halfCell,
                    cell = cell,
                    color = ArrowBestGreen,
                    haloColor = ARROW_HALO_COLOR,
                    path = sharedArrowPath
                )
            }

            val badgePopScale = badgePopScaleState.value
            if (lastMoveTo != null && lastMoveQuality != MoveQuality.UNKNOWN && badgePopScale > 0.01f) {
                val destLut = ((lastMoveTo.rank shl 3) or lastMoveTo.file) shl 1
                val destCol = if (flipped) 7 - lastMoveTo.file else lastMoveTo.file
                val destRow = if (flipped) lastMoveTo.rank else 7 - lastMoveTo.rank
                val incomingArrow = arrows.firstOrNull { it.to == lastMoveTo }
                val arrowFromCol = incomingArrow?.let { if (flipped) 7 - it.from.file else it.from.file }
                val arrowFromRow = incomingArrow?.let { if (flipped) it.from.rank else 7 - it.from.rank }
                val (fracX, fracY) = computeEdgeSafeBadgeOffset(
                    col = destCol,
                    row = destRow,
                    incomingArrowFromCol = arrowFromCol,
                    incomingArrowFromRow = arrowFromRow
                )
                val badgeRadius = cell * 0.22f * badgePopScale
                val rawCx = squareCoordLut[destLut] + cell * fracX
                val rawCy = squareCoordLut[destLut or 1] + cell * fracY
                val margin = badgeRadius + 3f
                val cx = rawCx.coerceIn(margin, size.width - margin)
                val cy = rawCy.coerceIn(margin, size.height - margin)
                drawMoveQualityBadge(
                    center = Offset(cx, cy),
                    radius = badgeRadius,
                    quality = lastMoveQuality,
                    textPaint = badgeTextPaint
                )
            }
        }

        // Layer 5: Cell-sized GPU-composited floating dragged piece with soft depth drop shadow
        val floating = draggingPiece
        if (floating != null && cellPx > 0f) {
            val floatingBmp = bitmapAtlas?.get(floating)
            val painter = painters[floating]
            Canvas(
                modifier = Modifier
                    .size(cellDp)
                    .graphicsLayer {
                        translationX = dragXState.floatValue - cellPx / 2f
                        translationY = dragYState.floatValue - cellPx * 0.65f
                        val sc = dragScaleState.value
                        scaleX = sc
                        scaleY = sc
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                    }
            ) {
                if (dragShadowBrush != null) {
                    drawCircle(
                        brush = dragShadowBrush,
                        center = Offset(size.width * 0.5f, size.height * 0.84f),
                        radius = size.width * 0.36f
                    )
                }
                if (floatingBmp != null) {
                    drawImage(
                        image = floatingBmp,
                        dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)),
                        filterQuality = FilterQuality.Medium
                    )
                } else {
                    with(painter) {
                        draw(size = size)
                    }
                }
            }
        }

        // Layer 6: Polished In-board Pawn Promotion Picker overlay
        if (pendingPromotions.isNotEmpty() && boardState != null) {
            val side = boardState.sideToMove
            val promoMoves = PROMO_ORDER.mapNotNull { pt -> pendingPromotions.firstOrNull { it.promotion == pt } }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xA6120D0D))
                    .clickable { pendingPromotions = emptyList() },
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = LichessSurfaceElevated,
                    border = BorderStroke(1.2.dp, ActionBluePrimary.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(18.dp),
                    shadowElevation = 10.dp
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Terfi Seçin",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            promoMoves.forEach { move ->
                                val pt = move.promotion ?: PieceType.QUEEN
                                val piece = Piece.of(side, pt)
                                val painter = painters[piece]
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Surface(
                                        color = boardTheme.lightSquare,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, LichessBorder),
                                        modifier = Modifier
                                            .size(56.dp)
                                            .springPressScale(0.93f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                pendingPromotions = emptyList()
                                                if (allowMoveConfirmation && currentInteractionPrefs.confirmMove) {
                                                    selectedSquare = null
                                                    pendingConfirmMove = move
                                                } else {
                                                    commitMoveNow(move)
                                                }
                                            }
                                    ) {
                                        Image(
                                            painter = painter,
                                            contentDescription = "Terfi: ${pt.turkishName}",
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(6.dp)
                                        )
                                    }
                                    Text(
                                        text = pt.turkishName,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Layer 7: Lichess-style Move Confirmation Overlay (#30)
        val confirmCandidate = pendingConfirmMove
        if (confirmCandidate != null && boardState != null) {
            val sanLabel = remember(boardState, confirmCandidate) {
                runCatching { ChessRulesEngine.toSan(boardState, confirmCandidate) }
                    .getOrDefault(confirmCandidate.toUci())
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
            ) {
                Surface(
                    color = LichessSurfaceElevated.copy(alpha = 0.96f),
                    border = BorderStroke(1.2.dp, EvalGoodGreen.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(24.dp),
                    shadowElevation = 10.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = { pendingConfirmMove = null },
                            color = EvalBlunderRed.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .springPressScale(0.95f)
                                .testTag("cancel_confirm_move_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Hamleyi iptal et",
                                    tint = EvalBlunderRed,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text("İptal", color = EvalBlunderRed, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }

                        Text(
                            text = sanLabel,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )

                        Surface(
                            onClick = { commitMoveNow(confirmCandidate) },
                            color = EvalGoodGreen,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .springPressScale(0.95f)
                                .testTag("confirm_move_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Hamleyi onayla",
                                    tint = Color(0xFF062111),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text("Onayla", color = Color(0xFF062111), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawMoveQualityBadge(
    center: Offset,
    radius: Float,
    quality: MoveQuality,
    textPaint: Paint
) {
    drawMoveQualityGlyphBadge(center = center, radius = radius, quality = quality)
}

private fun ArrowColor.toComposeColor(): Color = when (this) {
    ArrowColor.BEST_GREEN -> ArrowBestGreen
    ArrowColor.BLUNDER_RED -> ArrowBlunderRed
    ArrowColor.THREAT_AMBER -> ArrowThreatAmber
    ArrowColor.PLAN_BLUE -> ArrowPlanBlue
}

private fun DrawScope.drawAnalysisArrow(
    fromX: Float,
    fromY: Float,
    toX: Float,
    toY: Float,
    cell: Float,
    color: Color,
    haloColor: Color = ARROW_HALO_COLOR,
    shaftWidthRatio: Float = 0.15f,
    headLengthRatio: Float = 0.38f,
    headHalfWidthRatio: Float = 0.22f,
    path: Path,
    pathEffect: PathEffect? = null,
    rankBadge: Int? = null,
    badgeFillColor: Color? = null,
    badgeTextAlpha: Float = 1f,
    rankBadgePaint: Paint? = null
) {
    val dx = toX - fromX
    val dy = toY - fromY
    val dist = sqrt(dx * dx + dy * dy)
    if (dist < cell * 0.2f) return

    // Pure Float unit vector (eliminates Double boxing + atan2/cos/sin trig calls per arrow!)
    val invDist = 1f / dist
    val ux = dx * invDist
    val uy = dy * invDist
    val headLength = cell * headLengthRatio
    val headHalfWidth = cell * headHalfWidthRatio
    val shaftWidth = cell * shaftWidthRatio

    val startX = fromX + ux * cell * 0.22f
    val startY = fromY + uy * cell * 0.22f
    val tipX = toX - ux * cell * 0.08f
    val tipY = toY - uy * cell * 0.08f
    val shaftEndX = tipX - ux * (headLength * 0.78f)
    val shaftEndY = tipY - uy * (headLength * 0.78f)

    val start = Offset(startX, startY)
    val shaftEnd = Offset(shaftEndX, shaftEndY)

    drawLine(
        color = haloColor,
        start = start,
        end = shaftEnd,
        strokeWidth = shaftWidth * 1.24f,
        cap = StrokeCap.Round,
        pathEffect = pathEffect
    )
    drawLine(
        color = color,
        start = start,
        end = shaftEnd,
        strokeWidth = shaftWidth,
        cap = StrokeCap.Round,
        pathEffect = pathEffect
    )

    val perpX = -uy
    val perpY = ux
    val baseCenterX = tipX - ux * headLength
    val baseCenterY = tipY - uy * headLength
    path.reset()
    path.moveTo(tipX, tipY)
    path.lineTo(baseCenterX + perpX * headHalfWidth, baseCenterY + perpY * headHalfWidth)
    path.lineTo(baseCenterX - perpX * headHalfWidth, baseCenterY - perpY * headHalfWidth)
    path.close()
    drawPath(path, color)

    if (rankBadge != null && badgeFillColor != null && rankBadgePaint != null) {
        val badgeRadius = cell * if (rankBadge == 1) 0.128f else 0.112f
        val badgeX = (tipX - ux * (headLength * 0.60f)).coerceIn(badgeRadius + 2f, size.width - badgeRadius - 2f)
        val badgeY = (tipY - uy * (headLength * 0.60f)).coerceIn(badgeRadius + 2f, size.height - badgeRadius - 2f)
        val badgeCenter = Offset(badgeX, badgeY)
        drawCircle(
            color = Color(0xFF0A101C).copy(alpha = 0.62f * badgeTextAlpha),
            radius = badgeRadius + 1.3f,
            center = badgeCenter
        )
        drawCircle(
            color = badgeFillColor,
            radius = badgeRadius,
            center = badgeCenter
        )
        rankBadgePaint.textSize = badgeRadius * 1.42f
        rankBadgePaint.alpha = (255f * badgeTextAlpha).toInt().coerceIn(0, 255)
        val textBaselineY = badgeY - (rankBadgePaint.descent() + rankBadgePaint.ascent()) * 0.5f
        drawContext.canvas.nativeCanvas.drawText(
            rankBadge.toString(),
            badgeX,
            textBaselineY,
            rankBadgePaint
        )
    }
}
