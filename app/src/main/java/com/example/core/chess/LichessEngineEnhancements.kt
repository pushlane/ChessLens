package com.example.core.chess

import androidx.compose.runtime.Immutable
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * 7-piece Syzygy Tablebase move from official Lichess Tablebase API
 * (`https://tablebase.lichess.ovh/standard?fen=...`).
 *
 * Note: In Lichess's tablebase JSON, each move's raw `category` is from the OPPONENT's
 * perspective after that move is played (`"loss"` means opponent loses -> WIN for mover).
 * [outcomeForMover] normalizes this into the mover's perspective.
 */
@Immutable
data class TablebaseMove(
    val uci: String,
    val san: String,
    val rawCategory: String,
    val outcomeForMover: TablebaseOutcome,
    val dtz: Int?,
    val dtm: Int?,
    val zeroing: Boolean,
    val checkmate: Boolean,
    val stalemate: Boolean
)

enum class TablebaseOutcome(val labelTr: String) {
    WIN("Kazanç"),
    CURSED_WIN("Zorlu Kazanç"),
    DRAW("Berabere"),
    BLESSED_LOSS("Kurtarılabilir"),
    LOSS("Kayıp"),
    UNKNOWN("Belirsiz")
}

@Immutable
data class TablebaseResult(
    val fen: String,
    val category: String,
    val outcome: TablebaseOutcome,
    val dtz: Int?,
    val dtm: Int?,
    val checkmate: Boolean,
    val stalemate: Boolean,
    val insufficientMaterial: Boolean,
    val moves: List<TablebaseMove>
)

@Immutable
data class WdlProbabilities(
    val whiteWinPct: Int,
    val drawPct: Int,
    val blackWinPct: Int
)

@Immutable
data class MaterialBalance(
    /** Pieces captured BY White (black pieces missing from starting set), ordered Q, R, B, N, P. */
    val capturedByWhite: List<PieceType>,
    /** Pieces captured BY Black (white pieces missing from starting set), ordered Q, R, B, N, P. */
    val capturedByBlack: List<PieceType>,
    /** Positive when White leads in material, negative when Black leads. */
    val netAdvantageWhite: Int
)

@Immutable
data class PlayerSideStats(
    val color: PieceColor,
    val moveCount: Int,
    val acpl: Int,
    val inaccuracies: Int,
    val mistakes: Int,
    val blunders: Int,
    val bestOrBetter: Int
)

object LichessEngineEnhancements {

    private val PIECE_LETTERS = setOf('p', 'n', 'b', 'r', 'q', 'k', 'P', 'N', 'B', 'R', 'Q', 'K')

    /** Counts total pieces on the board from a FEN string (used to gate 7-piece Syzygy queries). */
    fun countPiecesInFen(fen: String): Int {
        val boardPart = fen.trim().substringBefore(' ')
        var count = 0
        for (c in boardPart) {
            if (c in PIECE_LETTERS) count++
        }
        return count
    }

    /** Maps raw Lichess Tablebase category string to [TablebaseOutcome] (position perspective). */
    fun mapPositionCategory(raw: String): TablebaseOutcome = when (raw.lowercase()) {
        "win", "syzygy-win", "maybe-win" -> TablebaseOutcome.WIN
        "cursed-win" -> TablebaseOutcome.CURSED_WIN
        "draw" -> TablebaseOutcome.DRAW
        "blessed-loss" -> TablebaseOutcome.BLESSED_LOSS
        "loss", "syzygy-loss", "maybe-loss" -> TablebaseOutcome.LOSS
        else -> TablebaseOutcome.UNKNOWN
    }

    /**
     * Maps a move's raw `category` (which Lichess reports from the opponent's perspective
     * after the move is played) into the side-to-move's outcome.
     */
    fun invertMoveCategoryForMover(raw: String): TablebaseOutcome = when (raw.lowercase()) {
        "loss", "syzygy-loss", "maybe-loss" -> TablebaseOutcome.WIN
        "blessed-loss" -> TablebaseOutcome.CURSED_WIN
        "draw" -> TablebaseOutcome.DRAW
        "cursed-win" -> TablebaseOutcome.BLESSED_LOSS
        "win", "syzygy-win", "maybe-win" -> TablebaseOutcome.LOSS
        else -> TablebaseOutcome.UNKNOWN
    }

    fun parseTablebaseJson(fen: String, rawBody: String): TablebaseResult {
        val json = JSONObject(rawBody)
        val cat = json.optString("category", "unknown")
        val dtz = if (json.has("dtz") && !json.isNull("dtz")) json.optInt("dtz") else null
        val dtm = if (json.has("dtm") && !json.isNull("dtm")) json.optInt("dtm") else null
        val checkmate = json.optBoolean("checkmate", false)
        val stalemate = json.optBoolean("stalemate", false)
        val insufficient = json.optBoolean("insufficient_material", false)
        val movesArr = json.optJSONArray("moves")
        val parsedMoves = ArrayList<TablebaseMove>(movesArr?.length() ?: 0)
        if (movesArr != null) {
            for (i in 0 until movesArr.length()) {
                val m = movesArr.optJSONObject(i) ?: continue
                val uci = m.optString("uci")
                val san = m.optString("san").ifBlank { uci }
                if (uci.length < 4) continue
                val mCat = m.optString("category", "unknown")
                parsedMoves.add(
                    TablebaseMove(
                        uci = uci,
                        san = san,
                        rawCategory = mCat,
                        outcomeForMover = invertMoveCategoryForMover(mCat),
                        dtz = if (m.has("dtz") && !m.isNull("dtz")) m.optInt("dtz") else null,
                        dtm = if (m.has("dtm") && !m.isNull("dtm")) m.optInt("dtm") else null,
                        zeroing = m.optBoolean("zeroing", false),
                        checkmate = m.optBoolean("checkmate", false),
                        stalemate = m.optBoolean("stalemate", false)
                    )
                )
            }
        }
        return TablebaseResult(
            fen = fen,
            category = cat,
            outcome = mapPositionCategory(cat),
            dtz = dtz,
            dtm = dtm,
            checkmate = checkmate,
            stalemate = stalemate,
            insufficientMaterial = insufficient,
            moves = parsedMoves
        )
    }

    /**
     * Estimates White Win / Draw / Black Win percentages (summing to 100%) from a White-perspective
     * [Evaluation], calibrated smoothly to Stockfish/Lichess WDL curves.
     */
    fun computeWdlProbabilities(evaluation: Evaluation): WdlProbabilities {
        val mate = evaluation.mate
        if (mate != null) {
            return when {
                mate > 0 -> WdlProbabilities(100, 0, 0)
                mate < 0 -> WdlProbabilities(0, 0, 100)
                else -> WdlProbabilities(0, 100, 0)
            }
        }
        val cp = (evaluation.cp ?: 0).coerceIn(-2000, 2000).toDouble()
        // Stockfish-inspired logistic WDL model (a ≈ 320cp center, b ≈ 95cp spread)
        val wProb = 1.0 / (1.0 + exp((220.0 - cp) / 105.0))
        val bProb = 1.0 / (1.0 + exp((220.0 + cp) / 105.0))
        val dProb = (1.0 - wProb - bProb).coerceAtLeast(0.0)
        val sum = (wProb + dProb + bProb).coerceAtLeast(0.0001)

        var wPct = ((wProb / sum) * 100.0).roundToInt().coerceIn(0, 100)
        var bPct = ((bProb / sum) * 100.0).roundToInt().coerceIn(0, 100)
        var dPct = (100 - wPct - bPct).coerceAtLeast(0)
        if (wPct + dPct + bPct != 100) {
            val overflow = wPct + dPct + bPct - 100
            if (wPct >= bPct) wPct = (wPct - overflow).coerceAtLeast(0)
            else bPct = (bPct - overflow).coerceAtLeast(0)
            dPct = (100 - wPct - bPct).coerceAtLeast(0)
        }
        return WdlProbabilities(whiteWinPct = wPct, drawPct = dPct, blackWinPct = bPct)
    }

    /**
     * Computes captured pieces for both sides and net material advantage (P=1, N=3, B=3, R=5, Q=9)
     * directly from a FEN string, matching Lichess mobile's `material_difference.dart`.
     */
    fun computeMaterialBalance(fen: String): MaterialBalance {
        val boardPart = fen.trim().substringBefore(' ')
        var wQ = 0; var wR = 0; var wB = 0; var wN = 0; var wP = 0
        var bQ = 0; var bR = 0; var bB = 0; var bN = 0; var bP = 0
        for (c in boardPart) {
            when (c) {
                'Q' -> wQ++
                'R' -> wR++
                'B' -> wB++
                'N' -> wN++
                'P' -> wP++
                'q' -> bQ++
                'r' -> bR++
                'b' -> bB++
                'n' -> bN++
                'p' -> bP++
            }
        }
        val whiteScore = wQ * 9 + wR * 5 + wB * 3 + wN * 3 + wP
        val blackScore = bQ * 9 + bR * 5 + bB * 3 + bN * 3 + bP

        fun buildMissing(q: Int, r: Int, b: Int, n: Int, p: Int): List<PieceType> {
            val list = ArrayList<PieceType>(15)
            repeat((1 - q).coerceAtLeast(0)) { list.add(PieceType.QUEEN) }
            repeat((2 - r).coerceAtLeast(0)) { list.add(PieceType.ROOK) }
            repeat((2 - b).coerceAtLeast(0)) { list.add(PieceType.BISHOP) }
            repeat((2 - n).coerceAtLeast(0)) { list.add(PieceType.KNIGHT) }
            repeat((8 - p).coerceAtLeast(0)) { list.add(PieceType.PAWN) }
            return list
        }

        // Pieces captured by White = missing Black pieces; captured by Black = missing White pieces
        return MaterialBalance(
            capturedByWhite = buildMissing(bQ, bR, bB, bN, bP),
            capturedByBlack = buildMissing(wQ, wR, wB, wN, wP),
            netAdvantageWhite = whiteScore - blackScore
        )
    }

    /**
     * Computes Lichess-style side-by-side summary stats (ACPL, inaccuracies, mistakes, blunders,
     * best/brilliant counts) for White and Black from the game's main line.
     */
    fun computePlayerComparison(nodes: List<MoveNode>): Pair<PlayerSideStats, PlayerSideStats> {
        fun buildFor(color: PieceColor): PlayerSideStats {
            var count = 0
            var cpSum = 0
            var inacc = 0
            var mist = 0
            var blun = 0
            var best = 0
            for (n in nodes) {
                if (n.isVariation || n.ply <= 0 || n.mover != color) continue
                if (n.evaluation == null && n.quality == MoveQuality.UNKNOWN) continue
                count++
                cpSum += n.cpLoss.coerceIn(0, 1000)
                when (n.quality) {
                    MoveQuality.INACCURACY -> inacc++
                    MoveQuality.MISTAKE -> mist++
                    MoveQuality.BLUNDER -> blun++
                    MoveQuality.BEST, MoveQuality.GREAT, MoveQuality.BRILLIANT -> best++
                    else -> Unit
                }
            }
            val acpl = if (count > 0) (cpSum.toDouble() / count).roundToInt() else 0
            return PlayerSideStats(
                color = color,
                moveCount = count,
                acpl = acpl,
                inaccuracies = inacc,
                mistakes = mist,
                blunders = blun,
                bestOrBetter = best
            )
        }
        return buildFor(PieceColor.WHITE) to buildFor(PieceColor.BLACK)
    }

    /** Formats a knodes integer cleanly (e.g., 1450 -> "1.5M", 320 -> "320k"). */
    fun formatKnodes(knodes: Int): String = when {
        knodes <= 0 -> ""
        knodes >= 1000 -> String.format(java.util.Locale.US, "%.1fMn", knodes / 1000.0)
        else -> "${knodes}k"
    }

    /** Formats a Tablebase DTZ/DTM tag for display. */
    fun formatTablebaseDistance(dtz: Int?, dtm: Int?): String? = when {
        dtm != null && dtm != 0 -> "DTM ${abs(dtm)}"
        dtz != null && dtz != 0 -> "DTZ ${abs(dtz)}"
        else -> null
    }
}
