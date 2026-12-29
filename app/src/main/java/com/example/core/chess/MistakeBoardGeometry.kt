package com.example.core.chess

import kotlin.math.abs

/**
 * Low-allocation board geometry, attack-ray, vulnerability, fork, and pin/skewer
 * helpers shared across [MistakeCategorizer] and tactical diagnostics.
 */
internal object MistakeBoardGeometry {

    val KNIGHT_DF = intArrayOf(1, 2, 2, 1, -1, -2, -2, -1)
    val KNIGHT_DR = intArrayOf(2, 1, -1, -2, -2, -1, 1, 2)
    val BISHOP_DF = intArrayOf(1, 1, -1, -1)
    val BISHOP_DR = intArrayOf(1, -1, 1, -1)
    val ROOK_DF = intArrayOf(1, -1, 0, 0)
    val ROOK_DR = intArrayOf(0, 0, 1, -1)
    val QUEEN_DF = intArrayOf(1, -1, 0, 0, 1, 1, -1, -1)
    val QUEEN_DR = intArrayOf(0, 0, 1, -1, 1, -1, 1, -1)
    val MINOR_START_FILES = intArrayOf(1, 2, 5, 6)

    /** Fast, allocation-light attack generator for a single piece at [fromSq] (including defended friendly squares & enemy captures). */
    fun attackedSquaresBy(state: BoardState, fromSq: Square, piece: Piece): List<Square> {
        val out = ArrayList<Square>(14)
        val f = fromSq.file
        val r = fromSq.rank
        when (piece.type) {
            PieceType.PAWN -> {
                val dir = if (piece.color == PieceColor.WHITE) 1 else -1
                val nr = r + dir
                if (nr in 0..7) {
                    if (f - 1 >= 0) out.add(Square(f - 1, nr))
                    if (f + 1 <= 7) out.add(Square(f + 1, nr))
                }
            }
            PieceType.KNIGHT -> {
                for (i in 0 until 8) {
                    val nf = f + KNIGHT_DF[i]
                    val nr = r + KNIGHT_DR[i]
                    if (nf in 0..7 && nr in 0..7) out.add(Square(nf, nr))
                }
            }
            PieceType.KING -> {
                for (df in -1..1) {
                    for (dr in -1..1) {
                        if (df == 0 && dr == 0) continue
                        val nf = f + df
                        val nr = r + dr
                        if (nf in 0..7 && nr in 0..7) out.add(Square(nf, nr))
                    }
                }
            }
            PieceType.BISHOP, PieceType.ROOK, PieceType.QUEEN -> {
                val dfs = when (piece.type) {
                    PieceType.BISHOP -> BISHOP_DF
                    PieceType.ROOK -> ROOK_DF
                    else -> QUEEN_DF
                }
                val drs = when (piece.type) {
                    PieceType.BISHOP -> BISHOP_DR
                    PieceType.ROOK -> ROOK_DR
                    else -> QUEEN_DR
                }
                for (i in dfs.indices) {
                    val df = dfs[i]
                    val dr = drs[i]
                    var nf = f + df
                    var nr = r + dr
                    while (nf in 0..7 && nr in 0..7) {
                        val sq = Square(nf, nr)
                        out.add(sq)
                        if (state.pieceAt(nf, nr) != null) break
                        nf += df
                        nr += dr
                    }
                }
            }
        }
        return out
    }

    /** Zero-allocation point-to-point attack check from [fromSq] to [targetSq]. */
    fun pieceAttacksSquare(state: BoardState, fromSq: Square, piece: Piece, targetSq: Square): Boolean {
        val df = targetSq.file - fromSq.file
        val dr = targetSq.rank - fromSq.rank
        if (df == 0 && dr == 0) return false
        return when (piece.type) {
            PieceType.PAWN -> {
                val dir = if (piece.color == PieceColor.WHITE) 1 else -1
                dr == dir && (df == 1 || df == -1)
            }
            PieceType.KNIGHT -> {
                val af = abs(df)
                val ar = abs(dr)
                (af == 1 && ar == 2) || (af == 2 && ar == 1)
            }
            PieceType.KING -> abs(df) <= 1 && abs(dr) <= 1
            PieceType.BISHOP -> {
                if (abs(df) != abs(dr)) false
                else isRayClear(state, fromSq, targetSq, df.coerceIn(-1, 1), dr.coerceIn(-1, 1))
            }
            PieceType.ROOK -> {
                if (df != 0 && dr != 0) false
                else isRayClear(state, fromSq, targetSq, df.coerceIn(-1, 1), dr.coerceIn(-1, 1))
            }
            PieceType.QUEEN -> {
                if (df != 0 && dr != 0 && abs(df) != abs(dr)) false
                else isRayClear(state, fromSq, targetSq, df.coerceIn(-1, 1), dr.coerceIn(-1, 1))
            }
        }
    }

    private fun isRayClear(state: BoardState, fromSq: Square, targetSq: Square, stepF: Int, stepR: Int): Boolean {
        var f = fromSq.file + stepF
        var r = fromSq.rank + stepR
        while (f != targetSq.file || r != targetSq.rank) {
            if (state.pieceAt(f, r) != null) return false
            f += stepF
            r += stepR
        }
        return true
    }

    /** Zero-allocation count of pieces of [attackerColor] that attack or defend [targetSq]. */
    fun countAttackers(state: BoardState, targetSq: Square, attackerColor: PieceColor): Int {
        var count = 0
        for (rank in 0..7) {
            for (file in 0..7) {
                val p = state.pieceAt(file, rank) ?: continue
                if (p.color != attackerColor) continue
                if (pieceAttacksSquare(state, Square(file, rank), p, targetSq)) count++
            }
        }
        return count
    }

    /** Returns all pieces of [attackerColor] that attack or defend [targetSq]. */
    fun listAttackers(state: BoardState, targetSq: Square, attackerColor: PieceColor): List<Pair<Square, Piece>> {
        val result = ArrayList<Pair<Square, Piece>>(4)
        for (rank in 0..7) {
            for (file in 0..7) {
                val p = state.pieceAt(file, rank) ?: continue
                if (p.color != attackerColor) continue
                val sq = Square(file, rank)
                if (pieceAttacksSquare(state, sq, p, targetSq)) {
                    result.add(sq to p)
                }
            }
        }
        return result
    }

    /** Finds pieces of [color] that are undefended while attacked OR attacked by a strictly lower-value opponent piece. */
    fun findVulnerablePieces(state: BoardState, color: PieceColor): List<Pair<Square, Piece>> {
        val opp = color.opposite()
        val result = ArrayList<Pair<Square, Piece>>(4)
        for (rank in 0..7) {
            for (file in 0..7) {
                val p = state.pieceAt(file, rank) ?: continue
                if (p.color != color || p.type == PieceType.KING) continue
                val sq = Square(file, rank)
                val attackers = listAttackers(state, sq, opp)
                if (attackers.isEmpty()) continue
                val defenders = listAttackers(state, sq, color)
                val lowestAttackerVal = attackers.minOfOrNull { it.second.type.materialValue } ?: 99
                if (defenders.isEmpty() || lowestAttackerVal < p.type.materialValue) {
                    result.add(sq to p)
                }
            }
        }
        return result
    }

    /** Detects if opponent's best reply (or a safe direct tactical move) forks 2+ valuable friendly pieces. */
    fun detectOpponentFork(afterBoard: BoardState, mover: PieceColor, oppReply: ChessMove?): String? {
        val opp = mover.opposite()
        val candidates = buildList {
            if (oppReply != null) add(oppReply)
            else {
                ChessRulesEngine.generateLegalMoves(afterBoard).forEach { m ->
                    val p = afterBoard.pieceAt(m.from)
                    if (p != null && (p.type == PieceType.KNIGHT || p.type == PieceType.QUEEN || p.type == PieceType.PAWN || p.type == PieceType.BISHOP)) {
                        add(m)
                    }
                }
            }
        }

        for (reply in candidates.take(20)) {
            val nextBoard = ChessRulesEngine.applyMove(afterBoard, reply) ?: continue
            val movedOpp = nextBoard.pieceAt(reply.to) ?: continue

            if (oppReply == null) {
                val ourCapturers = listAttackers(nextBoard, reply.to, mover)
                if (ourCapturers.isNotEmpty()) {
                    val oppDefenders = listAttackers(nextBoard, reply.to, opp)
                    val lowestOurCapturer = ourCapturers.minOfOrNull { it.second.type.materialValue } ?: 99
                    val isSafeForkSquare = oppDefenders.isNotEmpty() && lowestOurCapturer >= movedOpp.type.materialValue
                    if (!isSafeForkSquare) continue
                }
            }

            val targets = attackedSquaresBy(nextBoard, reply.to, movedOpp)
                .mapNotNull { sq ->
                    val tp = nextBoard.pieceAt(sq)
                    if (tp != null && tp.color == mover && (tp.type == PieceType.KING || tp.type.materialValue >= 3)) {
                        val isTargetSafe = tp.type != PieceType.KING &&
                            listAttackers(nextBoard, sq, mover).isNotEmpty() &&
                            movedOpp.type.materialValue >= tp.type.materialValue
                        if (!isTargetSafe) tp.type.turkishName else null
                    } else null
                }
                .distinct()

            if (targets.size >= 2) {
                val replySan = runCatching { ChessRulesEngine.toSan(afterBoard, reply) }.getOrDefault(reply.toUci())
                return "Rakibin $replySan hamlesiyle ${targets.take(2).joinToString(" ve ")} taşlarına çatal atmasına izin verdin."
            }
        }
        return null
    }

    /** Detects if the player's missed bestMove would have safely forked 2+ vulnerable opponent valuable pieces. */
    fun detectOwnMissedFork(beforeBoard: BoardState, mover: PieceColor, bestMove: ChessMove, bestSan: String?): String? {
        val afterBest = ChessRulesEngine.applyMove(beforeBoard, bestMove) ?: return null
        val opp = mover.opposite()
        val movedPiece = afterBest.pieceAt(bestMove.to) ?: return null

        val oppCapturers = listAttackers(afterBest, bestMove.to, opp)
        if (oppCapturers.isNotEmpty()) {
            val ownDefenders = listAttackers(afterBest, bestMove.to, mover)
            val lowestOppVal = oppCapturers.minOfOrNull { it.second.type.materialValue } ?: 99
            if (ownDefenders.isEmpty() || lowestOppVal < movedPiece.type.materialValue) {
                return null
            }
        }

        val targets = attackedSquaresBy(afterBest, bestMove.to, movedPiece)
            .mapNotNull { sq ->
                val tp = afterBest.pieceAt(sq)
                if (tp != null && tp.color == opp && (tp.type == PieceType.KING || tp.type.materialValue >= 3)) {
                    val isTargetSafe = tp.type != PieceType.KING &&
                        listAttackers(afterBest, sq, opp).isNotEmpty() &&
                        movedPiece.type.materialValue >= tp.type.materialValue
                    if (!isTargetSafe) tp.type.turkishName else null
                } else null
            }
            .distinct()
        if (targets.size >= 2) {
            val sanLabel = bestSan ?: bestMove.toUci()
            return "$sanLabel hamlesiyle rakibin ${targets.take(2).joinToString(" ve ")} taşlarına çatal atma fırsatını kaçırdın."
        }
        return null
    }

    /** Detects a newly created pin/skewer along ranks, files, or diagonals against own King or Queen. */
    fun detectNewPinOrSkewer(beforeBoard: BoardState, afterBoard: BoardState, mover: PieceColor): String? {
        val opp = mover.opposite()

        fun findPins(board: BoardState): Set<Square> {
            val pinned = HashSet<Square>(4)
            for (r in 0..7) {
                for (f in 0..7) {
                    val anchorSq = Square(f, r)
                    val anchor = board.pieceAt(f, r) ?: continue
                    if (anchor.color != mover || (anchor.type != PieceType.KING && anchor.type != PieceType.QUEEN)) continue
                    for (i in 0 until 8) {
                        val df = QUEEN_DF[i]
                        val dr = QUEEN_DR[i]
                        val isDiag = df != 0 && dr != 0
                        var cf = f + df
                        var cr = r + dr
                        var midSq: Square? = null
                        while (cf in 0..7 && cr in 0..7) {
                            val sq = Square(cf, cr)
                            val p = board.pieceAt(cf, cr)
                            if (p != null) {
                                if (midSq == null) {
                                    if (p.color == mover && p.type.materialValue >= 3) {
                                        midSq = sq
                                    } else break
                                } else {
                                    val sliderMatches = p.color == opp && (
                                        p.type == PieceType.QUEEN ||
                                            (isDiag && p.type == PieceType.BISHOP) ||
                                            (!isDiag && p.type == PieceType.ROOK)
                                        )
                                    if (sliderMatches) pinned.add(midSq)
                                    break
                                }
                            }
                            cf += df
                            cr += dr
                        }
                    }
                }
            }
            return pinned
        }

        val beforePins = findPins(beforeBoard)
        val afterPins = findPins(afterBoard)
        val newPinSq = afterPins.firstOrNull { it !in beforePins } ?: return null
        val pinnedPiece = afterBoard.pieceAt(newPinSq) ?: return null
        return "${newPinSq.toAlgebraic()} karesindeki ${pinnedPiece.type.turkishName} açmaza/şişe düştü."
    }

    fun countUndevelopedMinors(board: BoardState, color: PieceColor, backRank: Int): Int {
        var count = 0
        for (file in MINOR_START_FILES) {
            val p = board.pieceAt(file, backRank)
            if (p != null && p.color == color && (p.type == PieceType.KNIGHT || p.type == PieceType.BISHOP)) {
                count++
            }
        }
        return count
    }

    fun countPawnsOnFile(board: BoardState, color: PieceColor, file: Int): Int {
        var count = 0
        for (rank in 0..7) {
            val p = board.pieceAt(file, rank)
            if (p != null && p.color == color && p.type == PieceType.PAWN) count++
        }
        return count
    }
}
