package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.core.content.ContextCompat
import com.example.R
import com.example.core.chess.Piece
import com.example.core.chess.PieceColor
import com.example.core.chess.PieceType
import com.example.ui.theme.ChessPieceSet

private val WHITE_KING = Piece.of(PieceColor.WHITE, PieceType.KING)
private val WHITE_QUEEN = Piece.of(PieceColor.WHITE, PieceType.QUEEN)
private val WHITE_ROOK = Piece.of(PieceColor.WHITE, PieceType.ROOK)
private val WHITE_BISHOP = Piece.of(PieceColor.WHITE, PieceType.BISHOP)
private val WHITE_KNIGHT = Piece.of(PieceColor.WHITE, PieceType.KNIGHT)
private val WHITE_PAWN = Piece.of(PieceColor.WHITE, PieceType.PAWN)
private val BLACK_KING = Piece.of(PieceColor.BLACK, PieceType.KING)
private val BLACK_QUEEN = Piece.of(PieceColor.BLACK, PieceType.QUEEN)
private val BLACK_ROOK = Piece.of(PieceColor.BLACK, PieceType.ROOK)
private val BLACK_BISHOP = Piece.of(PieceColor.BLACK, PieceType.BISHOP)
private val BLACK_KNIGHT = Piece.of(PieceColor.BLACK, PieceType.KNIGHT)
private val BLACK_PAWN = Piece.of(PieceColor.BLACK, PieceType.PAWN)

private val ALL_12_PIECES = arrayOf(
    WHITE_PAWN, WHITE_KNIGHT, WHITE_BISHOP, WHITE_ROOK, WHITE_QUEEN, WHITE_KING,
    BLACK_PAWN, BLACK_KNIGHT, BLACK_BISHOP, BLACK_ROOK, BLACK_QUEEN, BLACK_KING
)

/**
 * O(1) direct array-indexed atlas for all 12 chess piece painters.
 * Eliminates HashMap hashing/boxing on every piece draw call across 64 squares at 120fps.
 */
@Immutable
class PiecePainterAtlas(private val painters: Array<Painter>) {
    operator fun get(piece: Piece): Painter {
        val idx = (if (piece.color == PieceColor.BLACK) 6 else 0) + piece.type.ordinal
        return painters[idx]
    }
}

/**
 * O(1) GPU-texture `ImageBitmap` atlas pre-rasterized once per `(pieceSet, rasterPx)`.
 * Replaces 32 per-frame vector path tessellations with direct GPU bitmap blits (`drawImage`)
 * for locked 120 FPS board interactions, scrubbing, and drag-and-drop.
 */
@Immutable
class PieceBitmapAtlas(
    private val bitmaps: Array<ImageBitmap?>,
    val rasterPx: Int
) {
    operator fun get(piece: Piece): ImageBitmap? {
        val idx = (if (piece.color == PieceColor.BLACK) 6 else 0) + piece.type.ordinal
        return bitmaps[idx]
    }
}

@DrawableRes
fun pieceDrawableRes(piece: Piece, pieceSet: ChessPieceSet): Int = when (pieceSet) {
    ChessPieceSet.CBURNETT -> when (piece.color) {
        PieceColor.WHITE -> when (piece.type) {
            PieceType.KING -> R.drawable.piece_cburnett_wk
            PieceType.QUEEN -> R.drawable.piece_cburnett_wq
            PieceType.ROOK -> R.drawable.piece_cburnett_wr
            PieceType.BISHOP -> R.drawable.piece_cburnett_wb
            PieceType.KNIGHT -> R.drawable.piece_cburnett_wn
            PieceType.PAWN -> R.drawable.piece_cburnett_wp
        }
        PieceColor.BLACK -> when (piece.type) {
            PieceType.KING -> R.drawable.piece_cburnett_bk
            PieceType.QUEEN -> R.drawable.piece_cburnett_bq
            PieceType.ROOK -> R.drawable.piece_cburnett_br
            PieceType.BISHOP -> R.drawable.piece_cburnett_bb
            PieceType.KNIGHT -> R.drawable.piece_cburnett_bn
            PieceType.PAWN -> R.drawable.piece_cburnett_bp
        }
    }
    ChessPieceSet.MERIDA -> when (piece.color) {
        PieceColor.WHITE -> when (piece.type) {
            PieceType.KING -> R.drawable.piece_merida_wk
            PieceType.QUEEN -> R.drawable.piece_merida_wq
            PieceType.ROOK -> R.drawable.piece_merida_wr
            PieceType.BISHOP -> R.drawable.piece_merida_wb
            PieceType.KNIGHT -> R.drawable.piece_merida_wn
            PieceType.PAWN -> R.drawable.piece_merida_wp
        }
        PieceColor.BLACK -> when (piece.type) {
            PieceType.KING -> R.drawable.piece_merida_bk
            PieceType.QUEEN -> R.drawable.piece_merida_bq
            PieceType.ROOK -> R.drawable.piece_merida_br
            PieceType.BISHOP -> R.drawable.piece_merida_bb
            PieceType.KNIGHT -> R.drawable.piece_merida_bn
            PieceType.PAWN -> R.drawable.piece_merida_bp
        }
    }
}

/**
 * Loads all 12 vector painters for [pieceSet] once and remembers an O(1) [PiecePainterAtlas]
 * indexed by `(color * 6 + PieceType.ordinal)`.
 */
@Composable
fun rememberPiecePainters(pieceSet: ChessPieceSet): PiecePainterAtlas {
    val wk = painterResource(pieceDrawableRes(WHITE_KING, pieceSet))
    val wq = painterResource(pieceDrawableRes(WHITE_QUEEN, pieceSet))
    val wr = painterResource(pieceDrawableRes(WHITE_ROOK, pieceSet))
    val wb = painterResource(pieceDrawableRes(WHITE_BISHOP, pieceSet))
    val wn = painterResource(pieceDrawableRes(WHITE_KNIGHT, pieceSet))
    val wp = painterResource(pieceDrawableRes(WHITE_PAWN, pieceSet))
    val bk = painterResource(pieceDrawableRes(BLACK_KING, pieceSet))
    val bq = painterResource(pieceDrawableRes(BLACK_QUEEN, pieceSet))
    val br = painterResource(pieceDrawableRes(BLACK_ROOK, pieceSet))
    val bb = painterResource(pieceDrawableRes(BLACK_BISHOP, pieceSet))
    val bn = painterResource(pieceDrawableRes(BLACK_KNIGHT, pieceSet))
    val bp = painterResource(pieceDrawableRes(BLACK_PAWN, pieceSet))

    return remember(pieceSet, wk, wq, wr, wb, wn, wp, bk, bq, br, bb, bn, bp) {
        val arr = Array<Painter>(12) { wp }
        arr[PieceType.PAWN.ordinal] = wp
        arr[PieceType.KNIGHT.ordinal] = wn
        arr[PieceType.BISHOP.ordinal] = wb
        arr[PieceType.ROOK.ordinal] = wr
        arr[PieceType.QUEEN.ordinal] = wq
        arr[PieceType.KING.ordinal] = wk
        arr[6 + PieceType.PAWN.ordinal] = bp
        arr[6 + PieceType.KNIGHT.ordinal] = bn
        arr[6 + PieceType.BISHOP.ordinal] = bb
        arr[6 + PieceType.ROOK.ordinal] = br
        arr[6 + PieceType.QUEEN.ordinal] = bq
        arr[6 + PieceType.KING.ordinal] = bk
        PiecePainterAtlas(arr)
    }
}

/**
 * Pre-rasterizes all 12 vector chess pieces into GPU-cached `ImageBitmap`s sized to the exact
 * board square resolution (quantized to 8px buckets to prevent re-rasterization churn during resize).
 */
@Composable
fun rememberPieceBitmaps(pieceSet: ChessPieceSet, cellPx: Float): PieceBitmapAtlas? {
    val context = LocalContext.current
    val quantizedPx = remember(cellPx) {
        val raw = cellPx.toInt()
        if (raw < 16) 0 else (((raw + 7) / 8) * 8).coerceIn(32, 320)
    }
    if (quantizedPx <= 0) return null

    return remember(context, pieceSet, quantizedPx) {
        val arr = arrayOfNulls<ImageBitmap>(12)
        var anyLoaded = false
        for (piece in ALL_12_PIECES) {
            val idx = (if (piece.color == PieceColor.BLACK) 6 else 0) + piece.type.ordinal
            val bmp = runCatching {
                val drawable = ContextCompat.getDrawable(context, pieceDrawableRes(piece, pieceSet))
                    ?.mutate() ?: return@runCatching null
                val bitmap = Bitmap.createBitmap(quantizedPx, quantizedPx, Bitmap.Config.ARGB_8888)
                val canvas = AndroidCanvas(bitmap)
                drawable.setBounds(0, 0, quantizedPx, quantizedPx)
                drawable.draw(canvas)
                bitmap.asImageBitmap()
            }.getOrNull()
            if (bmp != null) anyLoaded = true
            arr[idx] = bmp
        }
        if (anyLoaded) PieceBitmapAtlas(arr, quantizedPx) else null
    }
}
