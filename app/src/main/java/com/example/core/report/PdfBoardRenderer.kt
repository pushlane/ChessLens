package com.example.core.report

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import androidx.core.content.ContextCompat
import com.example.core.chess.BoardState
import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.Piece
import com.example.core.chess.PieceColor
import com.example.core.chess.PieceType
import com.example.core.chess.STARTING_FEN
import com.example.core.chess.Square
import com.example.ui.components.pieceDrawableRes
import com.example.ui.theme.ChessPieceSet
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * High-resolution vector Canvas chessboard renderer for PDF pages.
 * Renders directly onto the PDF Canvas using the app's bundled vector chess piece drawables
 * (`piece_cburnett_*` / `piece_merida_*`), eliminating intermediate bitmap memory overhead.
 */
object PdfBoardRenderer {

    private const val LIGHT_SQUARE = 0xFFF0D9B5.toInt()
    private const val DARK_SQUARE = 0xFFB58863.toInt()
    private const val BOARD_BORDER = 0xFF475569.toInt()

    private const val PLAYED_SQUARE_TINT = 0x48C62828
    private const val BEST_SQUARE_TINT = 0x452E7D32
    private const val PLAYED_ARROW_COLOR = 0xD8C62828.toInt()
    private const val BEST_ARROW_COLOR = 0xE62E7D32.toInt()

    private const val COORD_ON_LIGHT = 0xFF7A563B.toInt()
    private const val COORD_ON_DARK = 0xFFF6E7CE.toInt()

    // Bounded piece bitmap cache (max 24 entries, fixed compact DPI) recycled at end of PDF export.
    private const val MAX_CACHED_PIECES = 24
    private const val PIECE_BITMAP_PX = 96
    private val bitmapCacheLock = Any()
    private val pieceBitmapCache = object : LinkedHashMap<Int, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Bitmap>?): Boolean {
            if (size > MAX_CACHED_PIECES) {
                runCatching { eldest?.value?.takeIf { !it.isRecycled }?.recycle() }
                return true
            }
            return false
        }
    }

    fun releasePieceBitmapCache() {
        synchronized(bitmapCacheLock) {
            pieceBitmapCache.values.forEach { bmp ->
                runCatching { if (!bmp.isRecycled) bmp.recycle() }
            }
            pieceBitmapCache.clear()
        }
    }

    private fun getOrRasterizePieceBitmap(context: Context, resId: Int): Bitmap? {
        synchronized(bitmapCacheLock) {
            pieceBitmapCache[resId]?.takeIf { !it.isRecycled }?.let { return it }
        }
        val drawable = runCatching { ContextCompat.getDrawable(context, resId)?.mutate() }.getOrNull()
            ?: return null
        val bmp = runCatching {
            val b = Bitmap.createBitmap(PIECE_BITMAP_PX, PIECE_BITMAP_PX, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            drawable.setBounds(0, 0, PIECE_BITMAP_PX, PIECE_BITMAP_PX)
            drawable.draw(c)
            b
        }.getOrNull() ?: return null
        synchronized(bitmapCacheLock) {
            pieceBitmapCache[resId] = bmp
        }
        return bmp
    }

    fun drawPosition(
        context: Context,
        canvas: Canvas,
        left: Float,
        top: Float,
        boardSize: Float,
        fen: String,
        orientation: PieceColor,
        playedFrom: Square?,
        playedTo: Square?,
        bestFrom: Square?,
        bestTo: Square?,
        pieceSet: ChessPieceSet,
        fonts: PdfReportFonts
    ) {
        val state: BoardState = runCatching { ChessRulesEngine.parseFen(fen) }
            .getOrElse { ChessRulesEngine.parseFen(STARTING_FEN) }

        val flipped = orientation == PieceColor.BLACK
        val sqSize = boardSize / 8f

        val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LIGHT_SQUARE; style = Paint.Style.FILL }
        val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = DARK_SQUARE; style = Paint.Style.FILL }
        val playedTintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PLAYED_SQUARE_TINT; style = Paint.Style.FILL }
        val bestTintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BEST_SQUARE_TINT; style = Paint.Style.FILL }

        // 1. Draw 64 squares & move highlights
        for (row in 0..7) {
            for (col in 0..7) {
                val file = if (flipped) 7 - col else col
                val rank = if (flipped) row else 7 - row
                val isLight = ((file + rank) and 1) == 1
                val x0 = left + col * sqSize
                val y0 = top + row * sqSize
                canvas.drawRect(x0, y0, x0 + sqSize, y0 + sqSize, if (isLight) lightPaint else darkPaint)

                val sq = Square.of(file, rank)
                if (sq == playedFrom || sq == playedTo) {
                    canvas.drawRect(x0, y0, x0 + sqSize, y0 + sqSize, playedTintPaint)
                }
                if (sq == bestFrom || sq == bestTo) {
                    canvas.drawRect(x0, y0, x0 + sqSize, y0 + sqSize, bestTintPaint)
                }
            }
        }

        // 2. Draw coordinates (a-h on bottom edge, 1-8 on left edge)
        val coordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.monoBold
            textSize = (sqSize * 0.25f).coerceIn(4.8f, 7.2f)
        }
        for (col in 0..7) {
            val file = if (flipped) 7 - col else col
            val rank = if (flipped) 7 else 0
            val isLight = ((file + rank) and 1) == 1
            coordPaint.color = if (isLight) COORD_ON_LIGHT else COORD_ON_DARK
            coordPaint.textAlign = Paint.Align.RIGHT
            val fileChar = ('a'.code + file).toChar().toString()
            canvas.drawText(
                fileChar,
                left + (col + 1) * sqSize - sqSize * 0.08f,
                top + 8 * sqSize - sqSize * 0.08f,
                coordPaint
            )
        }
        for (row in 0..7) {
            val file = if (flipped) 7 else 0
            val rank = if (flipped) row else 7 - row
            val isLight = ((file + rank) and 1) == 1
            coordPaint.color = if (isLight) COORD_ON_LIGHT else COORD_ON_DARK
            coordPaint.textAlign = Paint.Align.LEFT
            val rankChar = ('1'.code + rank).toChar().toString()
            canvas.drawText(
                rankChar,
                left + sqSize * 0.08f,
                top + row * sqSize + coordPaint.textSize + sqSize * 0.04f,
                coordPaint
            )
        }

        // 3. Draw pieces via bounded rasterized bitmap cache (reused across all PDF boards, recycled in finally)
        val pieceInset = sqSize * 0.06f
        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val dstRect = RectF()
        val srcRect = Rect(0, 0, PIECE_BITMAP_PX, PIECE_BITMAP_PX)
        for (row in 0..7) {
            for (col in 0..7) {
                val file = if (flipped) 7 - col else col
                val rank = if (flipped) row else 7 - row
                val piece = state.pieceAt(file, rank) ?: continue

                val x0 = left + col * sqSize
                val y0 = top + row * sqSize
                val resId = pieceDrawableRes(piece, pieceSet)
                val bmp = getOrRasterizePieceBitmap(context, resId)
                if (bmp != null && !bmp.isRecycled) {
                    dstRect.set(
                        x0 + pieceInset,
                        y0 + pieceInset,
                        x0 + sqSize - pieceInset,
                        y0 + sqSize - pieceInset
                    )
                    canvas.drawBitmap(bmp, srcRect, dstRect, bmpPaint)
                } else {
                    drawFallbackPieceBadge(canvas, piece, x0, y0, sqSize, fonts)
                }
            }
        }

        // 4. Draw played wrong move arrow (Red) and best engine move arrow (Green)
        if (playedFrom != null && playedTo != null && playedFrom != playedTo) {
            drawMoveArrow(
                canvas = canvas,
                left = left,
                top = top,
                sqSize = sqSize,
                from = playedFrom,
                to = playedTo,
                flipped = flipped,
                color = PLAYED_ARROW_COLOR
            )
        }
        if (bestFrom != null && bestTo != null && bestFrom != bestTo) {
            drawMoveArrow(
                canvas = canvas,
                left = left,
                top = top,
                sqSize = sqSize,
                from = bestFrom,
                to = bestTo,
                flipped = flipped,
                color = BEST_ARROW_COLOR
            )
        }

        // 5. Crisp outer border
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BOARD_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 1.0f
        }
        canvas.drawRect(RectF(left, top, left + boardSize, top + boardSize), borderPaint)
    }

    private fun drawMoveArrow(
        canvas: Canvas,
        left: Float,
        top: Float,
        sqSize: Float,
        from: Square,
        to: Square,
        flipped: Boolean,
        color: Int
    ) {
        val fromCol = if (flipped) 7 - from.file else from.file
        val fromRow = if (flipped) from.rank else 7 - from.rank
        val toCol = if (flipped) 7 - to.file else to.file
        val toRow = if (flipped) to.rank else 7 - to.rank

        val startX = left + (fromCol + 0.5f) * sqSize
        val startY = top + (fromRow + 0.5f) * sqSize
        val endX = left + (toCol + 0.5f) * sqSize
        val endY = top + (toRow + 0.5f) * sqSize

        val dx = endX - startX
        val dy = endY - startY
        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (dist < 1f) return

        val ux = dx / dist
        val uy = dy / dist
        val shaftWidth = (sqSize * 0.19f).coerceIn(2.2f, 4.4f)
        val headLength = (sqSize * 0.42f).coerceIn(5.2f, 10.5f)
        val headHalfW = headLength * 0.62f

        val trimStart = sqSize * 0.18f
        val lineStartX = startX + ux * trimStart
        val lineStartY = startY + uy * trimStart
        val shaftEndX = endX - ux * (headLength * 0.82f)
        val shaftEndY = endY - uy * (headLength * 0.82f)

        val shaftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = shaftWidth
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(lineStartX, lineStartY, shaftEndX, shaftEndY, shaftPaint)

        val angle = atan2(dy.toDouble(), dx.toDouble())
        val baseX = endX - ux * headLength
        val baseY = endY - uy * headLength
        val perpX = -sin(angle).toFloat()
        val perpY = cos(angle).toFloat()

        val headPath = Path().apply {
            moveTo(endX, endY)
            lineTo(baseX + perpX * headHalfW, baseY + perpY * headHalfW)
            lineTo(baseX - perpX * headHalfW, baseY - perpY * headHalfW)
            close()
        }
        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        canvas.drawPath(headPath, headPaint)
    }

    private fun drawFallbackPieceBadge(
        canvas: Canvas,
        piece: Piece,
        x0: Float,
        y0: Float,
        sqSize: Float,
        fonts: PdfReportFonts
    ) {
        val cx = x0 + sqSize / 2f
        val cy = y0 + sqSize / 2f
        val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (piece.color == PieceColor.WHITE) 0xFFFFFFFF.toInt() else 0xFF1E293B.toInt()
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF0F172A.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val r = sqSize * 0.36f
        canvas.drawCircle(cx, cy, r, circlePaint)
        canvas.drawCircle(cx, cy, r, strokePaint)

        val letter = when (piece.type) {
            PieceType.KING -> "K"
            PieceType.QUEEN -> "Q"
            PieceType.ROOK -> "R"
            PieceType.BISHOP -> "B"
            PieceType.KNIGHT -> "N"
            PieceType.PAWN -> "P"
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.monoBold
            textSize = sqSize * 0.44f
            color = if (piece.color == PieceColor.WHITE) 0xFF0F172A.toInt() else 0xFFFFFFFF.toInt()
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(letter, cx, cy + textPaint.textSize * 0.35f, textPaint)
    }
}
