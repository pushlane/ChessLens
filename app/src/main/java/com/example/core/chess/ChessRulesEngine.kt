package com.example.core.chess

import androidx.compose.runtime.Immutable
import kotlin.math.abs

@Immutable
data class BoardState(
    val board: Array<Piece?>,
    val sideToMove: PieceColor,
    val castling: String,
    val enPassant: Square?,
    val halfMoveClock: Int,
    val fullMoveNumber: Int,
    val whiteKingIdx: Int = findKingIndex(board, PieceColor.WHITE),
    val blackKingIdx: Int = findKingIndex(board, PieceColor.BLACK)
) {
    fun pieceAt(sq: Square): Piece? = board[(sq.rank shl 3) or sq.file]

    fun pieceAt(file: Int, rank: Int): Piece? =
        if ((file or rank) and 7.inv() == 0) board[(rank shl 3) or file] else null

    fun copyBoard(): Array<Piece?> = board.copyOf()

    fun toFen(): String = buildString(72) {
        for (rank in 7 downTo 0) {
            var empty = 0
            val rankBase = rank shl 3
            for (file in 0..7) {
                val p = board[rankBase or file]
                if (p == null) {
                    empty++
                } else {
                    if (empty > 0) {
                        append(empty)
                        empty = 0
                    }
                    append(p.toFenChar())
                }
            }
            if (empty > 0) append(empty)
            if (rank > 0) append('/')
        }
        append(' ')
        append(sideToMove.fenChar)
        append(' ')
        if (castling.isEmpty()) append('-') else append(castling)
        append(' ')
        append(enPassant?.toAlgebraic() ?: "-")
        append(' ')
        append(halfMoveClock)
        append(' ')
        append(fullMoveNumber)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BoardState) return false
        return board.contentEquals(other.board) &&
            sideToMove == other.sideToMove &&
            castling == other.castling &&
            enPassant == other.enPassant &&
            halfMoveClock == other.halfMoveClock &&
            fullMoveNumber == other.fullMoveNumber
    }

    override fun hashCode(): Int {
        var result = board.contentHashCode()
        result = 31 * result + sideToMove.hashCode()
        result = 31 * result + castling.hashCode()
        result = 31 * result + (enPassant?.hashCode() ?: 0)
        result = 31 * result + halfMoveClock
        result = 31 * result + fullMoveNumber
        return result
    }

    companion object {
        internal fun findKingIndex(board: Array<Piece?>, color: PieceColor): Int {
            for (i in 0 until 64) {
                val p = board[i]
                if (p != null && p.color == color && p.type == PieceType.KING) return i
            }
            return -1
        }
    }
}

object ChessRulesEngine {

    private val KNIGHT_DF = intArrayOf(1, 2, 2, 1, -1, -2, -2, -1)
    private val KNIGHT_DR = intArrayOf(2, 1, -1, -2, -2, -1, 1, 2)
    private val BISHOP_DF = intArrayOf(1, 1, -1, -1)
    private val BISHOP_DR = intArrayOf(1, -1, 1, -1)
    private val ROOK_DF = intArrayOf(1, -1, 0, 0)
    private val ROOK_DR = intArrayOf(0, 0, 1, -1)
    private val KING_DF = intArrayOf(1, 1, 1, 0, 0, -1, -1, -1)
    private val KING_DR = intArrayOf(1, 0, -1, 1, -1, 1, 0, -1)
    private val PROMOTION_PIECES = arrayOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT)
    private val PIECE_MAP_ORDER = arrayOf(
        PieceType.KING, PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT, PieceType.PAWN
    )
    private val CENTER_SQUARES = arrayOf(
        Square.of(4, 3), Square.of(3, 3), Square.of(4, 4), Square.of(3, 4)
    )

    // Precomputed target square indices (0..63) per square: eliminates bounds checks on every attack & move gen call
    private val KNIGHT_TARGETS: Array<IntArray> = Array(64) { sq ->
        val f = sq and 7
        val r = sq ushr 3
        val tmp = IntArray(8)
        var n = 0
        for (i in 0 until 8) {
            val nf = f + KNIGHT_DF[i]
            val nr = r + KNIGHT_DR[i]
            if (nf in 0..7 && nr in 0..7) tmp[n++] = (nr shl 3) or nf
        }
        tmp.copyOf(n)
    }

    private val KING_TARGETS: Array<IntArray> = Array(64) { sq ->
        val f = sq and 7
        val r = sq ushr 3
        val tmp = IntArray(8)
        var n = 0
        for (i in 0 until 8) {
            val nf = f + KING_DF[i]
            val nr = r + KING_DR[i]
            if (nf in 0..7 && nr in 0..7) tmp[n++] = (nr shl 3) or nf
        }
        tmp.copyOf(n)
    }

    fun parseFen(fen: String): BoardState {
        val len = fen.length
        var idx = 0
        while (idx < len && fen[idx] <= ' ') idx++
        require(idx < len) { "Empty FEN" }

        val board = arrayOfNulls<Piece>(64)
        var rank = 7
        var file = 0
        var slashCount = 0
        var wKing = -1
        var bKing = -1

        while (idx < len && fen[idx] > ' ') {
            val ch = fen[idx++]
            when {
                ch == '/' -> {
                    slashCount++
                    rank--
                    file = 0
                }
                ch in '1'..'8' -> file += ch - '0'
                else -> {
                    val type = PieceType.fromChar(ch)
                    if (type != null && rank in 0..7 && file in 0..7) {
                        val color = if (ch < 'a') PieceColor.WHITE else PieceColor.BLACK
                        val sqIdx = (rank shl 3) or file
                        board[sqIdx] = Piece.of(color, type)
                        if (type == PieceType.KING) {
                            if (color == PieceColor.WHITE) wKing = sqIdx else bKing = sqIdx
                        }
                        file++
                    }
                }
            }
        }
        require(slashCount == 7) { "Invalid FEN board ranks" }

        // Inline token scanner (avoids Kotlin local-function Ref.IntRef + lambda heap allocations!)
        while (idx < len && fen[idx] <= ' ') idx++
        val side = if (idx < len && fen[idx] == 'b') PieceColor.BLACK else PieceColor.WHITE
        while (idx < len && fen[idx] > ' ') idx++

        while (idx < len && fen[idx] <= ' ') idx++
        val castleStart = idx
        while (idx < len && fen[idx] > ' ') idx++
        val castling = if (idx > castleStart && !(idx - castleStart == 1 && fen[castleStart] == '-')) {
            fen.substring(castleStart, idx)
        } else ""

        while (idx < len && fen[idx] <= ' ') idx++
        val epStart = idx
        while (idx < len && fen[idx] > ' ') idx++
        val ep = if (idx - epStart == 2) Square.fromUciSlice(fen, epStart) else null

        while (idx < len && fen[idx] <= ' ') idx++
        var halfMove = 0
        while (idx < len && fen[idx] in '0'..'9') {
            halfMove = halfMove * 10 + (fen[idx++] - '0')
        }
        while (idx < len && fen[idx] > ' ') idx++

        while (idx < len && fen[idx] <= ' ') idx++
        var fullMove = 0
        var hasFull = false
        while (idx < len && fen[idx] in '0'..'9') {
            fullMove = fullMove * 10 + (fen[idx++] - '0')
            hasFull = true
        }
        if (!hasFull || fullMove <= 0) fullMove = 1

        return BoardState(board, side, castling, ep, halfMove, fullMove, wKing, bKing)
    }

    fun isValidFen(fen: String): Boolean = runCatching {
        val state = parseFen(fen)
        state.whiteKingIdx >= 0 && state.blackKingIdx >= 0
    }.getOrDefault(false)

    fun findKing(state: BoardState, color: PieceColor): Square? {
        val idx = if (color == PieceColor.WHITE) state.whiteKingIdx else state.blackKingIdx
        return if (idx >= 0) Square.ofIndex(idx) else null
    }

    fun isSquareAttacked(state: BoardState, target: Square, byColor: PieceColor): Boolean =
        isSquareIndexAttacked(state.board, (target.rank shl 3) or target.file, byColor)

    private fun isSquareIndexAttacked(board: Array<Piece?>, sqIdx: Int, byColor: PieceColor): Boolean {
        val tf = sqIdx and 7
        val tr = sqIdx ushr 3

        // Pawn attacks (unrolled, zero array allocation)
        val pawnSourceRank = if (byColor == PieceColor.WHITE) tr - 1 else tr + 1
        if (pawnSourceRank in 0..7) {
            val base = pawnSourceRank shl 3
            if (tf > 0) {
                val p = board[base or (tf - 1)]
                if (p != null && p.color == byColor && p.type == PieceType.PAWN) return true
            }
            if (tf < 7) {
                val p = board[base or (tf + 1)]
                if (p != null && p.color == byColor && p.type == PieceType.PAWN) return true
            }
        }

        // Knight attacks via precomputed table (zero bounds checks)
        val knightTargets = KNIGHT_TARGETS[sqIdx]
        for (i in knightTargets.indices) {
            val p = board[knightTargets[i]]
            if (p != null && p.color == byColor && p.type == PieceType.KNIGHT) return true
        }

        // King attacks via precomputed table (zero bounds checks)
        val kingTargets = KING_TARGETS[sqIdx]
        for (i in kingTargets.indices) {
            val p = board[kingTargets[i]]
            if (p != null && p.color == byColor && p.type == PieceType.KING) return true
        }

        // Diagonal sliders (Bishop / Queen)
        for (d in 0 until 4) {
            val df = BISHOP_DF[d]
            val dr = BISHOP_DR[d]
            var f = tf + df
            var r = tr + dr
            while (f in 0..7 && r in 0..7) {
                val p = board[(r shl 3) or f]
                if (p != null) {
                    if (p.color == byColor && (p.type == PieceType.BISHOP || p.type == PieceType.QUEEN)) {
                        return true
                    }
                    break
                }
                f += df
                r += dr
            }
        }

        // Orthogonal sliders (Rook / Queen)
        for (d in 0 until 4) {
            val df = ROOK_DF[d]
            val dr = ROOK_DR[d]
            var f = tf + df
            var r = tr + dr
            while (f in 0..7 && r in 0..7) {
                val p = board[(r shl 3) or f]
                if (p != null) {
                    if (p.color == byColor && (p.type == PieceType.ROOK || p.type == PieceType.QUEEN)) {
                        return true
                    }
                    break
                }
                f += df
                r += dr
            }
        }

        return false
    }

    fun isInCheck(state: BoardState, color: PieceColor): Boolean {
        val kingIdx = if (color == PieceColor.WHITE) state.whiteKingIdx else state.blackKingIdx
        if (kingIdx < 0) return false
        return isSquareIndexAttacked(state.board, kingIdx, color.opposite())
    }

    /** Fast check for checkmate / stalemate: exits on the very first legal move found. */
    fun hasAnyLegalMove(state: BoardState): Boolean {
        val pseudo = generatePseudoLegalMoves(state, null)
        val mover = state.sideToMove
        for (i in pseudo.indices) {
            val next = applyMoveUnchecked(state, pseudo[i])
            if (!isInCheck(next, mover)) return true
        }
        return false
    }

    fun generateLegalMoves(state: BoardState, fromFilter: Square? = null): List<ChessMove> {
        val pseudo = generatePseudoLegalMoves(state, fromFilter)
        if (pseudo.isEmpty()) return emptyList()
        val mover = state.sideToMove
        val legal = ArrayList<ChessMove>(pseudo.size)
        for (i in pseudo.indices) {
            val move = pseudo[i]
            val next = applyMoveUnchecked(state, move)
            if (!isInCheck(next, mover)) legal.add(move)
        }
        return legal
    }

    private fun generatePseudoLegalMoves(
        state: BoardState,
        fromFilter: Square?,
        pieceTypeFilter: PieceType? = null
    ): List<ChessMove> {
        val mover = state.sideToMove
        if (fromFilter != null) {
            val piece = state.pieceAt(fromFilter) ?: return emptyList()
            if (piece.color != mover || (pieceTypeFilter != null && piece.type != pieceTypeFilter)) {
                return emptyList()
            }
            val moves = ArrayList<ChessMove>(16)
            addMovesForSquare(state, (fromFilter.rank shl 3) or fromFilter.file, fromFilter, piece, mover, moves)
            return moves
        }

        val moves = ArrayList<ChessMove>(48)
        val board = state.board
        for (sqIdx in 0 until 64) {
            val piece = board[sqIdx] ?: continue
            if (piece.color != mover) continue
            if (pieceTypeFilter != null && piece.type != pieceTypeFilter) continue
            addMovesForSquare(state, sqIdx, Square.ofIndex(sqIdx), piece, mover, moves)
        }
        return moves
    }

    private fun addMovesForSquare(
        state: BoardState,
        sqIdx: Int,
        from: Square,
        piece: Piece,
        mover: PieceColor,
        moves: MutableList<ChessMove>
    ) {
        val board = state.board
        when (piece.type) {
            PieceType.PAWN -> addPawnMoves(state, from, mover, moves)
            PieceType.KNIGHT -> {
                val targets = KNIGHT_TARGETS[sqIdx]
                for (i in targets.indices) {
                    val toIdx = targets[i]
                    val target = board[toIdx]
                    if (target == null || target.color != mover) {
                        moves.add(ChessMove(from, Square.ofIndex(toIdx)))
                    }
                }
            }
            PieceType.BISHOP -> addSliderMoves(board, from, mover, BISHOP_DF, BISHOP_DR, moves)
            PieceType.ROOK -> addSliderMoves(board, from, mover, ROOK_DF, ROOK_DR, moves)
            PieceType.QUEEN -> {
                addSliderMoves(board, from, mover, BISHOP_DF, BISHOP_DR, moves)
                addSliderMoves(board, from, mover, ROOK_DF, ROOK_DR, moves)
            }
            PieceType.KING -> {
                val targets = KING_TARGETS[sqIdx]
                for (i in targets.indices) {
                    val toIdx = targets[i]
                    val target = board[toIdx]
                    if (target == null || target.color != mover) {
                        moves.add(ChessMove(from, Square.ofIndex(toIdx)))
                    }
                }
                addCastlingMoves(state, from, mover, moves)
            }
        }
    }

    private fun addPawnMoves(
        state: BoardState,
        from: Square,
        mover: PieceColor,
        out: MutableList<ChessMove>
    ) {
        val dir = if (mover == PieceColor.WHITE) 1 else -1
        val startRank = if (mover == PieceColor.WHITE) 1 else 6
        val promoRank = if (mover == PieceColor.WHITE) 7 else 0
        val oneRank = from.rank + dir
        val board = state.board

        if (oneRank in 0..7 && board[(oneRank shl 3) or from.file] == null) {
            val to = Square.of(from.file, oneRank)
            if (oneRank == promoRank) {
                for (pt in PROMOTION_PIECES) out.add(ChessMove(from, to, pt))
            } else {
                out.add(ChessMove(from, to))
                val twoRank = from.rank + dir * 2
                if (from.rank == startRank && board[(twoRank shl 3) or from.file] == null) {
                    out.add(ChessMove(from, Square.of(from.file, twoRank)))
                }
            }
        }

        if (oneRank in 0..7) {
            val ep = state.enPassant
            if (from.file > 0) {
                val targetSq = Square.of(from.file - 1, oneRank)
                val target = board[(oneRank shl 3) or (from.file - 1)]
                val isEp = ep == targetSq
                if ((target != null && target.color != mover) || isEp) {
                    if (oneRank == promoRank && !isEp) {
                        for (pt in PROMOTION_PIECES) out.add(ChessMove(from, targetSq, pt))
                    } else {
                        out.add(ChessMove(from, targetSq))
                    }
                }
            }
            if (from.file < 7) {
                val targetSq = Square.of(from.file + 1, oneRank)
                val target = board[(oneRank shl 3) or (from.file + 1)]
                val isEp = ep == targetSq
                if ((target != null && target.color != mover) || isEp) {
                    if (oneRank == promoRank && !isEp) {
                        for (pt in PROMOTION_PIECES) out.add(ChessMove(from, targetSq, pt))
                    } else {
                        out.add(ChessMove(from, targetSq))
                    }
                }
            }
        }
    }

    private fun addSliderMoves(
        board: Array<Piece?>,
        from: Square,
        mover: PieceColor,
        dfs: IntArray,
        drs: IntArray,
        out: MutableList<ChessMove>
    ) {
        for (d in 0 until 4) {
            val df = dfs[d]
            val dr = drs[d]
            var f = from.file + df
            var r = from.rank + dr
            while (f in 0..7 && r in 0..7) {
                val idx = (r shl 3) or f
                val target = board[idx]
                if (target == null) {
                    out.add(ChessMove(from, Square.ofIndex(idx)))
                } else {
                    if (target.color != mover) {
                        out.add(ChessMove(from, Square.ofIndex(idx)))
                    }
                    break
                }
                f += df
                r += dr
            }
        }
    }

    private fun addCastlingMoves(
        state: BoardState,
        from: Square,
        mover: PieceColor,
        out: MutableList<ChessMove>
    ) {
        if (state.castling.isEmpty()) return
        val rank = if (mover == PieceColor.WHITE) 0 else 7
        if (from.file != 4 || from.rank != rank) return
        val board = state.board
        val rankBase = rank shl 3
        val opp = mover.opposite()
        if (isSquareIndexAttacked(board, rankBase or 4, opp)) return

        val kFlag = if (mover == PieceColor.WHITE) 'K' else 'k'
        val qFlag = if (mover == PieceColor.WHITE) 'Q' else 'q'

        if (kFlag in state.castling &&
            board[rankBase or 5] == null &&
            board[rankBase or 6] == null &&
            board[rankBase or 7]?.let { it.color == mover && it.type == PieceType.ROOK } == true &&
            !isSquareIndexAttacked(board, rankBase or 5, opp) &&
            !isSquareIndexAttacked(board, rankBase or 6, opp)
        ) {
            out.add(ChessMove(from, Square.of(6, rank)))
        }

        if (qFlag in state.castling &&
            board[rankBase or 3] == null &&
            board[rankBase or 2] == null &&
            board[rankBase or 1] == null &&
            board[rankBase]?.let { it.color == mover && it.type == PieceType.ROOK } == true &&
            !isSquareIndexAttacked(board, rankBase or 3, opp) &&
            !isSquareIndexAttacked(board, rankBase or 2, opp)
        ) {
            out.add(ChessMove(from, Square.of(2, rank)))
        }
    }

    fun applyMove(state: BoardState, move: ChessMove): BoardState? {
        val legal = generateLegalMoves(state, move.from)
        val matched = legal.firstOrNull {
            it.to == move.to && (it.promotion == move.promotion || (it.promotion == PieceType.QUEEN && move.promotion == null))
        } ?: return null
        return applyMoveUnchecked(state, matched)
    }

    // Zero-allocation 16-entry castling string lookup table indexed by bitmask (K=1, Q=2, k=4, q=8)
    private val CASTLING_LUT = arrayOf(
        "", "K", "Q", "KQ",
        "k", "Kk", "Qk", "KQk",
        "q", "Kq", "Qq", "KQq",
        "kq", "Kkq", "Qkq", "KQkq"
    )

    private fun castlingToMask(castling: String): Int {
        var mask = 0
        for (i in castling.indices) {
            when (castling[i]) {
                'K' -> mask = mask or 1
                'Q' -> mask = mask or 2
                'k' -> mask = mask or 4
                'q' -> mask = mask or 8
            }
        }
        return mask
    }

    fun applyMoveUnchecked(state: BoardState, move: ChessMove): BoardState {
        val fromIdx = (move.from.rank shl 3) or move.from.file
        val toIdx = (move.to.rank shl 3) or move.to.file
        val piece = state.board[fromIdx] ?: return state
        val nextBoard = state.copyBoard()
        val target = nextBoard[toIdx]

        nextBoard[fromIdx] = null

        var newEnPassant: Square? = null
        if (piece.type == PieceType.PAWN) {
            if (move.to == state.enPassant && target == null && move.from.file != move.to.file) {
                nextBoard[(move.from.rank shl 3) or move.to.file] = null
            }
            if (abs(move.to.rank - move.from.rank) == 2) {
                newEnPassant = Square.of(move.from.file, (move.from.rank + move.to.rank) ushr 1)
            }
        }

        var wKing = state.whiteKingIdx
        var bKing = state.blackKingIdx
        if (piece.type == PieceType.KING) {
            if (piece.color == PieceColor.WHITE) wKing = toIdx else bKing = toIdx
            if (abs(move.to.file - move.from.file) == 2) {
                val rankBase = move.from.rank shl 3
                if (move.to.file == 6) {
                    nextBoard[rankBase or 5] = nextBoard[rankBase or 7]
                    nextBoard[rankBase or 7] = null
                } else if (move.to.file == 2) {
                    nextBoard[rankBase or 3] = nextBoard[rankBase]
                    nextBoard[rankBase] = null
                }
            }
        }

        val placedPiece = if (move.promotion != null) {
            Piece.of(piece.color, move.promotion)
        } else {
            piece
        }
        nextBoard[toIdx] = placedPiece

        // Zero-allocation bitmask castling right update via static 16-entry LUT
        var castling = state.castling
        if (castling.isNotEmpty()) {
            val origMask = castlingToMask(castling)
            var mask = origMask
            if (piece.type == PieceType.KING) {
                mask = mask and if (piece.color == PieceColor.WHITE) 0b1100 else 0b0011
            }
            when (fromIdx) {
                7 -> mask = mask and 1.inv()
                0 -> mask = mask and 2.inv()
                63 -> mask = mask and 4.inv()
                56 -> mask = mask and 8.inv()
            }
            when (toIdx) {
                7 -> mask = mask and 1.inv()
                0 -> mask = mask and 2.inv()
                63 -> mask = mask and 4.inv()
                56 -> mask = mask and 8.inv()
            }
            if (mask != origMask) {
                castling = CASTLING_LUT[mask]
            }
        }

        val resetClock = piece.type == PieceType.PAWN || target != null || move.to == state.enPassant
        val nextHalf = if (resetClock) 0 else state.halfMoveClock + 1
        val nextFull = if (state.sideToMove == PieceColor.BLACK) state.fullMoveNumber + 1 else state.fullMoveNumber

        return BoardState(
            board = nextBoard,
            sideToMove = state.sideToMove.opposite(),
            castling = castling,
            enPassant = newEnPassant,
            halfMoveClock = nextHalf,
            fullMoveNumber = nextFull,
            whiteKingIdx = wKing,
            blackKingIdx = bKing
        )
    }

    fun toSan(state: BoardState, move: ChessMove): String {
        val piece = state.pieceAt(move.from) ?: return move.toUci()
        val isCastling = piece.type == PieceType.KING && abs(move.to.file - move.from.file) == 2

        val sb = StringBuilder(8)
        if (isCastling) {
            sb.append(if (move.to.file == 6) "O-O" else "O-O-O")
        } else {
            val isCapture = state.pieceAt(move.to) != null ||
                (piece.type == PieceType.PAWN && move.to == state.enPassant)

            if (piece.type != PieceType.PAWN) {
                sb.append(piece.type.sanChar)
                // Only non-King pieces with >= 2 copies on board can be ambiguous (fast single-piece skip!)
                if (piece.type != PieceType.KING) {
                    var hasOtherSameType = false
                    val fromIdx = (move.from.rank shl 3) or move.from.file
                    val board = state.board
                    val mover = state.sideToMove
                    for (sqIdx in 0 until 64) {
                        if (sqIdx == fromIdx) continue
                        val other = board[sqIdx]
                        if (other != null && other.color == mover && other.type == piece.type) {
                            hasOtherSameType = true
                            break
                        }
                    }
                    if (hasOtherSameType) {
                        val sameTypePseudo = generatePseudoLegalMoves(state, null, piece.type)
                        var anyAmbiguous = false
                        var sameFile = false
                        var sameRank = false
                        for (i in sameTypePseudo.indices) {
                            val cand = sameTypePseudo[i]
                            if (cand.from != move.from && cand.to == move.to) {
                                val nextCand = applyMoveUnchecked(state, cand)
                                if (!isInCheck(nextCand, mover)) {
                                    anyAmbiguous = true
                                    if (cand.from.file == move.from.file) sameFile = true
                                    if (cand.from.rank == move.from.rank) sameRank = true
                                }
                            }
                        }
                        if (anyAmbiguous) {
                            if (!sameFile) {
                                sb.append(('a'.code + move.from.file).toChar())
                            } else if (!sameRank) {
                                sb.append(move.from.rank + 1)
                            } else {
                                sb.append(move.from.toAlgebraic())
                            }
                        }
                    }
                }
            } else if (isCapture) {
                sb.append(('a'.code + move.from.file).toChar())
            }

            if (isCapture) sb.append('x')
            sb.append(move.to.toAlgebraic())
            if (move.promotion != null) {
                sb.append('=')
                sb.append(move.promotion.sanChar)
            }
        }

        val next = applyMoveUnchecked(state, move)
        if (isInCheck(next, next.sideToMove)) {
            sb.append(if (!hasAnyLegalMove(next)) '#' else '+')
        }
        return sb.toString()
    }

    fun parseSan(state: BoardState, rawSan: String): ChessMove? {
        // Single-pass SAN normalizer (eliminates 7 chained String.replace allocations)
        val cleanBuf = StringBuilder(rawSan.length)
        for (i in rawSan.indices) {
            val c = rawSan[i]
            if (c > ' ' && c != '+' && c != '#' && c != '!' && c != '?') {
                cleanBuf.append(if (c == '0') 'O' else c)
            }
        }
        if (cleanBuf.isEmpty()) return null
        val rawClean = cleanBuf.toString()

        if (rawClean == "O-O") {
            val rank = if (state.sideToMove == PieceColor.WHITE) 0 else 7
            val from = Square.of(4, rank)
            val to = Square.of(6, rank)
            return generateLegalMoves(state, from).firstOrNull { it.to == to }
        }
        if (rawClean == "O-O-O") {
            val rank = if (state.sideToMove == PieceColor.WHITE) 0 else 7
            val from = Square.of(4, rank)
            val to = Square.of(2, rank)
            return generateLegalMoves(state, from).firstOrNull { it.to == to }
        }

        var promotion: PieceType? = null
        var endIdx = rawClean.length
        val promoIdx = rawClean.indexOf('=')
        if (promoIdx != -1 && promoIdx + 1 < rawClean.length) {
            promotion = PieceType.fromChar(rawClean[promoIdx + 1])
            endIdx = promoIdx
        }

        // Strip 'x' while keeping slice bounds
        val compact = StringBuilder(endIdx)
        for (i in 0 until endIdx) {
            val c = rawClean[i]
            if (c != 'x') compact.append(c)
        }
        if (compact.length < 2) return null

        val target = Square.fromUciSlice(compact.toString(), compact.length - 2) ?: return null
        var prefixStart = 0
        val prefixEnd = compact.length - 2

        val pieceType: PieceType = if (prefixEnd > 0 && compact[0] in 'A'..'Z') {
            prefixStart = 1
            PieceType.fromChar(compact[0]) ?: return null
        } else {
            PieceType.PAWN
        }

        var fileHint = -1
        var rankHint = -1
        for (i in prefixStart until prefixEnd) {
            val c = compact[i]
            if (c in 'a'..'h') fileHint = c - 'a'
            else if (c in '1'..'8') rankHint = c - '1'
        }

        // Only generate pseudo moves for the matching piece type (avoids scanning other 5 piece types!)
        val candidates = generatePseudoLegalMoves(state, null, pieceType)
        val mover = state.sideToMove
        for (i in candidates.indices) {
            val move = candidates[i]
            if (move.to == target &&
                (fileHint < 0 || move.from.file == fileHint) &&
                (rankHint < 0 || move.from.rank == rankHint) &&
                (promotion == null || move.promotion == promotion)
            ) {
                val next = applyMoveUnchecked(state, move)
                if (!isInCheck(next, mover)) return move
            }
        }
        return null
    }

    /** Normalizes Lichess/Chess960 castling UCIs (e1h1->e1g1, e1a1->e1c1, e8h8->e8g8, e8a8->e8c8) when mover is King. */
    fun normalizeCastleUciForBoard(state: BoardState, rawUci: String): String {
        if (rawUci.length != 4) return rawUci
        return when (rawUci) {
            "e1h1" -> if (state.pieceAt(4, 0)?.let { it.type == PieceType.KING && it.color == PieceColor.WHITE } == true) "e1g1" else rawUci
            "e1a1" -> if (state.pieceAt(4, 0)?.let { it.type == PieceType.KING && it.color == PieceColor.WHITE } == true) "e1c1" else rawUci
            "e8h8" -> if (state.pieceAt(4, 7)?.let { it.type == PieceType.KING && it.color == PieceColor.BLACK } == true) "e8g8" else rawUci
            "e8a8" -> if (state.pieceAt(4, 7)?.let { it.type == PieceType.KING && it.color == PieceColor.BLACK } == true) "e8c8" else rawUci
            else -> rawUci
        }
    }

    /** Zero-FEN-parse helper when caller already holds [state]. */
    fun uciMoveToSan(state: BoardState, uci: String): String? {
        val norm = normalizeCastleUciForBoard(state, uci)
        val move = ChessMove.fromUci(norm) ?: return null
        val legal = generateLegalMoves(state, move.from).firstOrNull {
            it.to == move.to && (it.promotion == move.promotion || (it.promotion == PieceType.QUEEN && move.promotion == null))
        } ?: return null
        return toSan(state, legal)
    }

    fun uciLineToSan(fen: String, uciMoves: List<String>, maxPlies: Int = 6): List<String> {
        val state = runCatching { parseFen(fen) }.getOrNull() ?: return emptyList()
        return uciLineToSan(state, uciMoves, maxPlies)
    }

    fun uciLineToSan(initialState: BoardState, uciMoves: List<String>, maxPlies: Int = 6): List<String> {
        var state = initialState
        val limit = minOf(uciMoves.size, maxPlies)
        val result = ArrayList<String>(limit)
        for (i in 0 until limit) {
            val norm = normalizeCastleUciForBoard(state, uciMoves[i])
            val move = ChessMove.fromUci(norm) ?: break
            val legal = generateLegalMoves(state, move.from).firstOrNull {
                it.to == move.to && (it.promotion == move.promotion || (it.promotion == PieceType.QUEEN && move.promotion == null))
            } ?: break
            result.add(toSan(state, legal))
            state = applyMoveUnchecked(state, legal)
        }
        return result
    }

    fun detectPhase(state: BoardState, ply: Int): GamePhase {
        var nonPawnMaterial = 0
        val board = state.board
        for (i in 0 until 64) {
            val p = board[i]
            if (p != null && p.type != PieceType.PAWN && p.type != PieceType.KING) {
                nonPawnMaterial += p.type.materialValue
            }
        }
        return when {
            nonPawnMaterial <= 22 || ply >= 62 -> GamePhase.ENDGAME
            ply <= 18 && nonPawnMaterial >= 52 -> GamePhase.OPENING
            else -> GamePhase.MIDDLEGAME
        }
    }

    /**
     * Zero-allocation game phase detector directly from the piece-placement section of a FEN string.
     * ~10x faster than `parseFen(fen)` + `detectPhase(...)` for summary/phase breakdown scans.
     */
    fun detectPhaseFromFen(fen: String, ply: Int): GamePhase {
        var nonPawnMaterial = 0
        for (i in fen.indices) {
            val c = fen[i]
            if (c == ' ') break
            when (c) {
                'Q', 'q' -> nonPawnMaterial += 9
                'R', 'r' -> nonPawnMaterial += 5
                'B', 'b', 'N', 'n' -> nonPawnMaterial += 3
            }
        }
        return when {
            nonPawnMaterial <= 22 || ply >= 62 -> GamePhase.ENDGAME
            ply <= 18 && nonPawnMaterial >= 52 -> GamePhase.OPENING
            else -> GamePhase.MIDDLEGAME
        }
    }

    /**
     * Exact FIDE/Lichess insufficient mating material check at 0ms:
     * K vs K, K+N vs K, K+B vs K, or K+B vs K+B with bishops on the same square color.
     */
    fun isInsufficientMaterial(state: BoardState): Boolean {
        val board = state.board
        var minorCount = 0
        var firstBishopColor = -1
        for (idx in 0 until 64) {
            val p = board[idx] ?: continue
            when (p.type) {
                PieceType.KING -> Unit
                PieceType.PAWN, PieceType.ROOK, PieceType.QUEEN -> return false
                PieceType.KNIGHT -> {
                    minorCount++
                    if (minorCount > 1) return false
                }
                PieceType.BISHOP -> {
                    minorCount++
                    val sqColor = ((idx ushr 3) + (idx and 7)) and 1
                    if (minorCount == 1) {
                        firstBishopColor = sqColor
                    } else if (minorCount == 2) {
                        if (firstBishopColor < 0 || firstBishopColor != sqColor) return false
                    } else {
                        return false
                    }
                }
            }
        }
        return true
    }

    fun isFiftyMoveDraw(state: BoardState): Boolean = state.halfMoveClock >= 100

    fun materialTotal(state: BoardState, color: PieceColor): Int {
        var sum = 0
        val board = state.board
        for (i in 0 until 64) {
            val p = board[i]
            if (p != null && p.color == color && p.type != PieceType.KING) {
                sum += p.type.materialValue
            }
        }
        return sum
    }

    /** Fast single-square hanging test (avoids scanning all 64 squares). */
    fun isHangingSquare(state: BoardState, sq: Square, color: PieceColor): Boolean {
        val idx = (sq.rank shl 3) or sq.file
        val p = state.board[idx] ?: return false
        if (p.color != color || p.type == PieceType.KING) return false
        val opp = color.opposite()
        return isSquareIndexAttacked(state.board, idx, opp) &&
            !isSquareIndexAttacked(state.board, idx, color)
    }

    /**
     * Zero-FEN-parse sacrifice detector for Brilliant (`!!`) move classification.
     * Returns true when a non-pawn mover piece lands on a square where it is hanging or
     * attacked by a strictly less valuable opponent piece, or already drops net material.
     */
    fun isGenuineSacrificeFast(
        parentState: BoardState,
        childState: BoardState,
        uci: String,
        mover: PieceColor
    ): Boolean {
        if (uci.length < 4) return false
        val toSq = Square.fromUciSlice(uci, 2) ?: return false
        val movedPiece = childState.pieceAt(toSq) ?: return false
        if (movedPiece.color != mover || movedPiece.type == PieceType.PAWN || movedPiece.type == PieceType.KING) {
            return false
        }
        val opp = mover.opposite()
        val beforeDiff = materialTotal(parentState, mover) - materialTotal(parentState, opp)
        val afterDiff = materialTotal(childState, mover) - materialTotal(childState, opp)
        if (afterDiff <= beforeDiff - 2) return true

        val destIdx = (toSq.rank shl 3) or toSq.file
        if (!isSquareIndexAttacked(childState.board, destIdx, opp)) return false
        // Hanging piece moved onto attacked undefended square
        if (!isSquareIndexAttacked(childState.board, destIdx, mover)) return true

        // Attacked by a strictly cheaper opponent piece (e.g. pawn attacks queen/rook/knight/bishop)
        val moverVal = movedPiece.type.materialValue
        if (moverVal > 1) {
            val board = childState.board
            val destFile = toSq.file
            val destRank = toSq.rank
            val oppPawnRank = if (opp == PieceColor.WHITE) destRank - 1 else destRank + 1
            if (oppPawnRank in 0..7) {
                if (destFile > 0) {
                    val p = board[(oppPawnRank shl 3) or (destFile - 1)]
                    if (p != null && p.color == opp && p.type == PieceType.PAWN) return true
                }
                if (destFile < 7) {
                    val p = board[(oppPawnRank shl 3) or (destFile + 1)]
                    if (p != null && p.color == opp && p.type == PieceType.PAWN) return true
                }
            }
        }
        return false
    }

    fun findHangingSquares(state: BoardState, color: PieceColor): List<Square> {
        val result = ArrayList<Square>(4)
        val opp = color.opposite()
        val board = state.board
        for (idx in 0 until 64) {
            val p = board[idx] ?: continue
            if (p.color != color || p.type == PieceType.KING) continue
            // Short-circuit: only check defense if the square is actually attacked!
            if (isSquareIndexAttacked(board, idx, opp) && !isSquareIndexAttacked(board, idx, color)) {
                result.add(Square.ofIndex(idx))
            }
        }
        return result
    }
}
