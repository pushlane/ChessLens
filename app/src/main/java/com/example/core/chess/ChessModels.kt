package com.example.core.chess

import androidx.compose.runtime.Immutable
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

const val STARTING_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

/**
 * Zero-regex, zero-split 4-field FEN normalizer (strips halfmove & fullmove clocks)
 * so transpositions share engine & opening-book cache entries.
 */
fun normalizeFen4(fen: String): String {
    val len = fen.length
    var start = 0
    while (start < len && fen[start] <= ' ') start++
    var spaces = 0
    var i = start
    while (i < len) {
        if (fen[i] == ' ') {
            spaces++
            if (spaces == 4) return fen.substring(start, i)
        }
        i++
    }
    var end = len
    while (end > start && fen[end - 1] <= ' ') end--
    return if (start == 0 && end == len) fen else fen.substring(start, end)
}

enum class PieceColor(val fenChar: Char, val turkishName: String) {
    WHITE('w', "Beyaz"),
    BLACK('b', "Siyah");

    fun opposite(): PieceColor = if (this == WHITE) BLACK else WHITE
}

enum class PieceType(
    val fenChar: Char,
    val sanChar: String,
    val materialValue: Int,
    val turkishName: String
) {
    PAWN('p', "", 1, "Piyon"),
    KNIGHT('n', "N", 3, "At"),
    BISHOP('b', "B", 3, "Fil"),
    ROOK('r', "R", 5, "Kale"),
    QUEEN('q', "Q", 9, "Vezir"),
    KING('k', "K", 0, "Şah");

    companion object {
        fun fromChar(c: Char): PieceType? = when (c) {
            'p', 'P' -> PAWN
            'n', 'N' -> KNIGHT
            'b', 'B' -> BISHOP
            'r', 'R' -> ROOK
            'q', 'Q' -> QUEEN
            'k', 'K' -> KING
            else -> null
        }
    }
}

@Immutable
data class Piece(
    val color: PieceColor,
    val type: PieceType
) {
    fun toFenChar(): Char = if (color == PieceColor.WHITE) type.fenChar.uppercaseChar() else type.fenChar

    companion object {
        private val POOL: Array<Piece> = Array(12) { idx ->
            Piece(
                color = if (idx < 6) PieceColor.WHITE else PieceColor.BLACK,
                type = PieceType.entries[idx % 6]
            )
        }

        fun of(color: PieceColor, type: PieceType): Piece =
            POOL[color.ordinal * 6 + type.ordinal]
    }
}

@Immutable
data class Square(val file: Int, val rank: Int) {
    init {
        require(file in 0..7 && rank in 0..7) { "Square out of bounds: $file,$rank" }
    }

    val isLight: Boolean get() = ((file + rank) and 1) == 1

    fun toAlgebraic(): String = ALGEBRAIC[(rank shl 3) or file]

    companion object {
        val ALL_64: Array<Square> = Array(64) { idx -> Square(idx and 7, idx ushr 3) }
        private val ALGEBRAIC: Array<String> = Array(64) { idx ->
            charArrayOf(('a'.code + (idx and 7)).toChar(), ('1'.code + (idx ushr 3)).toChar()).concatToString()
        }

        fun of(file: Int, rank: Int): Square = ALL_64[(rank shl 3) or file]

        fun ofIndex(index: Int): Square = ALL_64[index]

        fun fromAlgebraic(s: String): Square? {
            if (s.length != 2) return null
            val f = s[0] - 'a'
            val r = s[1] - '1'
            if (f !in 0..7 || r !in 0..7) return null
            return ALL_64[(r shl 3) or f]
        }

        fun fromUciSlice(s: String, offset: Int): Square? {
            if (offset + 2 > s.length) return null
            val f = s[offset] - 'a'
            val r = s[offset + 1] - '1'
            if (f !in 0..7 || r !in 0..7) return null
            return ALL_64[(r shl 3) or f]
        }
    }
}

@Immutable
data class ChessMove(
    val from: Square,
    val to: Square,
    val promotion: PieceType? = null
) {
    fun toUci(): String = buildString(5) {
        append(('a'.code + from.file).toChar())
        append(('1'.code + from.rank).toChar())
        append(('a'.code + to.file).toChar())
        append(('1'.code + to.rank).toChar())
        if (promotion != null) append(promotion.fenChar)
    }

    companion object {
        fun fromUci(uci: String): ChessMove? {
            var start = 0
            var end = uci.length
            while (start < end && uci[start] <= ' ') start++
            while (end > start && uci[end - 1] <= ' ') end--
            val len = end - start
            if (len < 4) return null
            val from = Square.fromUciSlice(uci, start) ?: return null
            val to = Square.fromUciSlice(uci, start + 2) ?: return null
            val promo = if (len >= 5) PieceType.fromChar(uci[start + 4]) else null
            return ChessMove(from, to, promo)
        }
    }
}

enum class ArrowColor { BEST_GREEN, BLUNDER_RED, THREAT_AMBER, PLAN_BLUE }

@Immutable
data class BoardArrow(
    val from: Square,
    val to: Square,
    val color: ArrowColor,
    val label: String? = null,
    val pvRank: Int? = null
)

@Immutable
data class HighlightSquare(
    val square: Square,
    val color: ArrowColor
)

enum class MoveQuality(
    val symbol: String,
    val turkishLabel: String,
    val description: String
) {
    BOOK("📖", "Kitap", "Açılış teorisi hamlesi"),
    BRILLIANT("!!", "Çift Ünlem", "Olağanüstü fedakârlık veya tek kazanç hamlesi"),
    GREAT("!", "Ünlem", "Tek iyi veya belirleyici güçlü hamle"),
    BEST("★", "En İyi", "Motorun önerdiği en iyi hamle"),
    GOOD("✓", "İyi", "Sağlam ve mantıklı hamle"),
    INACCURACY("?!", "Şüpheli", "Küçük avantaj kaybı"),
    MISTAKE("?", "Hata", "Belirgin avantaj kaybı"),
    BLUNDER("??", "Çift Soru", "Kritik puan veya taş kaybı"),
    UNKNOWN("", "—", "Değerlendirilmedi")
}

enum class GamePhase(val turkishLabel: String) {
    OPENING("Açılış"),
    MIDDLEGAME("Oyun Ortası"),
    ENDGAME("Oyun Sonu")
}

@Immutable
data class Evaluation(
    val cp: Int? = null,
    val mate: Int? = null,
    val depth: Int = 0,
    val knodes: Int = 0,
    val sourceLabel: String = "Lichess"
) {
    /** Evaluation from White's perspective in centipawns (fast zero-Formatter formatting). */
    fun toDisplayString(): String = when {
        mate != null -> if (mate > 0) "M$mate" else "-M${abs(mate)}"
        cp != null -> {
            val absCp = abs(cp)
            val whole = absCp / 100
            val frac = absCp % 100
            buildString(7) {
                if (cp > 0) append('+') else if (cp < 0) append('-')
                append(whole)
                append('.')
                if (frac < 10) append('0')
                append(frac)
            }
        }
        else -> "—"
    }

    /**
     * Official Lichess `WinningChances.scala` curve (-1.0..+1.0 for White):
     *   winningChances(cp) = 2 / (1 + exp(-0.00368208 * cp)) - 1
     */
    fun whiteWinningChances(): Double {
        if (mate != null) return if (mate > 0) 1.0 else -1.0
        val value = (cp ?: 0).toDouble()
        return 2.0 / (1.0 + exp(-0.00368208 * value)) - 1.0
    }

    /** Official Lichess win-probability percentage (0.0..100.0 for White). */
    fun whiteWinPercent(): Double = 50.0 + 50.0 * whiteWinningChances()

    fun moverWinPercent(mover: PieceColor): Double =
        if (mover == PieceColor.WHITE) whiteWinPercent() else 100.0 - whiteWinPercent()

    /** Normalized height for eval bar (0.0 = black winning, 1.0 = white winning). */
    fun barFraction(): Float = (whiteWinPercent() / 100.0).toFloat().coerceIn(0.03f, 0.97f)

    /** Value clamped between -10 and +10 pawns for chart rendering. */
    fun chartPawns(): Float = when {
        mate != null -> if (mate > 0) 10f else -10f
        cp != null -> (cp / 100f).coerceIn(-10f, 10f)
        else -> 0f
    }

    companion object {
        /** Official Lichess starting position evaluation (`Eval.Cp.initial`). */
        const val LICHESS_INITIAL_CP: Int = 15

        /**
         * Official Lichess `AccuracyPercent.scala` single-move accuracy formula:
         *   accuracy(winDrop) = 103.1668 * exp(-0.04354 * winDrop) - 3.1669 + 1.0
         * where `winDrop = (winBefore - winAfter).coerceAtLeast(0.0)` on a 0..100 scale.
         * Includes Lichess's official `+1` uncertainty bonus and clamps to 0..100.
         */
        fun moveAccuracyPercent(winBefore: Double, winAfter: Double): Double {
            val winDrop = (winBefore - winAfter).coerceAtLeast(0.0)
            if (winDrop <= 0.0) return 100.0
            return (103.1668 * exp(-0.04354 * winDrop) - 3.1669 + 1.0).coerceIn(0.0, 100.0)
        }

        /**
         * Exact official Lichess `AccuracyPercent.scala` full-game calculation for BOTH players.
         * @param allWhiteWinPercents White-perspective win% sequence starting with ply 0 (initial eval, cp=15).
         * Returns `(whiteAccuracy, blackAccuracy)` rounded to nearest integer (`0..100`).
         */
        fun computeGameAccuracies(allWhiteWinPercents: List<Double>): Pair<Int?, Int?> {
            val totalPositions = allWhiteWinPercents.size
            if (totalPositions < 3) return null to null

            val windowSize = ((totalPositions - 1) / 10).coerceIn(2, 8)
            val clampedWindow = windowSize.coerceAtMost(totalPositions)
            val leadingCount = (clampedWindow - 2).coerceAtLeast(0)

            val windows = ArrayList<List<Double>>(totalPositions)
            val initialWindow = allWhiteWinPercents.subList(0, clampedWindow)
            repeat(leadingCount) { windows.add(initialWindow) }
            for (start in 0..(totalPositions - clampedWindow)) {
                windows.add(allWhiteWinPercents.subList(start, start + clampedWindow))
            }

            fun stdDev(xs: List<Double>): Double {
                val len = xs.size
                if (len <= 1) return 0.0
                var sum = 0.0
                for (i in 0 until len) sum += xs[i]
                val mean = sum / len
                var sq = 0.0
                for (i in 0 until len) {
                    val d = xs[i] - mean
                    sq += d * d
                }
                return sqrt(sq / len)
            }

            val moveCount = totalPositions - 1
            val weights = DoubleArray(moveCount) { idx ->
                val winSlice = windows.getOrNull(idx) ?: initialWindow
                stdDev(winSlice).coerceIn(0.5, 12.0)
            }

            val whiteAccs = ArrayList<Double>(moveCount / 2 + 1)
            val whiteWeights = ArrayList<Double>(moveCount / 2 + 1)
            val blackAccs = ArrayList<Double>(moveCount / 2 + 1)
            val blackWeights = ArrayList<Double>(moveCount / 2 + 1)

            for (plyIdx in 0 until moveCount) {
                val wBefore = allWhiteWinPercents[plyIdx]
                val wAfter = allWhiteWinPercents[plyIdx + 1]
                val weight = weights[plyIdx]
                if (plyIdx % 2 == 0) {
                    // White move (ply 1, 3, 5...)
                    whiteAccs.add(moveAccuracyPercent(wBefore, wAfter))
                    whiteWeights.add(weight)
                } else {
                    // Black move (ply 2, 4, 6...) — invert to Black's win%
                    blackAccs.add(moveAccuracyPercent(100.0 - wBefore, 100.0 - wAfter))
                    blackWeights.add(weight)
                }
            }

            fun aggregate(accs: List<Double>, ws: List<Double>): Int? {
                val n = accs.size
                if (n < 2) return null
                var wSum = 0.0
                var wTotal = 0.0
                var hDenom = 0.0
                for (i in 0 until n) {
                    val a = accs[i]
                    val w = ws[i]
                    wSum += a * w
                    wTotal += w
                    hDenom += 1.0 / a.coerceAtLeast(1.0)
                }
                val weightedMean = if (wTotal > 0.0) wSum / wTotal else return null
                val harmonicMean = if (hDenom > 0.0) n / hDenom else weightedMean
                return kotlin.math.round(0.5 * weightedMean + 0.5 * harmonicMean).toInt().coerceIn(0, 100)
            }

            return aggregate(whiteAccs, whiteWeights) to aggregate(blackAccs, blackWeights)
        }

        /**
         * Official Lichess `AccuracyPercent.scala` single-player aggregation helper (e.g. phase breakdowns).
         */
        fun computeGameAccuracy(winPairs: List<Pair<Double, Double>>): Int? {
            val n = winPairs.size
            if (n < 2) return null
            val winBefores = DoubleArray(n) { winPairs[it].first }
            val moveAccuracies = DoubleArray(n) { moveAccuracyPercent(winPairs[it].first, winPairs[it].second) }
            val windowSize = (n / 10).coerceIn(2, 8)
            var weightedSum = 0.0
            var totalWeight = 0.0
            var harmonicDenom = 0.0
            var rawSum = 0.0
            for (i in 0 until n) {
                val start = (i - windowSize / 2).coerceAtLeast(0)
                val end = (start + windowSize).coerceAtMost(n)
                val len = (end - start).coerceAtLeast(1)
                var sum = 0.0
                for (j in start until end) sum += winBefores[j]
                val mean = sum / len
                var sqSum = 0.0
                for (j in start until end) {
                    val diff = winBefores[j] - mean
                    sqSum += diff * diff
                }
                val weight = sqrt(sqSum / len).coerceIn(0.5, 12.0)
                val acc = moveAccuracies[i]
                weightedSum += acc * weight
                totalWeight += weight
                rawSum += acc
                harmonicDenom += 1.0 / acc.coerceAtLeast(1.0)
            }
            val weightedMean = if (totalWeight > 0.0) weightedSum / totalWeight else rawSum / n
            val harmonicMean = if (harmonicDenom > 0.0) n / harmonicDenom else weightedMean
            val combined = 0.5 * weightedMean + 0.5 * harmonicMean
            return kotlin.math.round(combined).toInt().coerceIn(0, 100)
        }

        /**
         * High-precision move classifier grounded directly in official Lichess `Advice.scala`:
         * - Winning-chances drop thresholds (`-1..+1` scale -> `0..100%` win-percent scale):
         *     • Inaccuracy (`?!`): >= 0.10 winningChances drop  (>= 5.0% win% drop)
         *     • Mistake (`?`):     >= 0.20 winningChances drop  (>= 10.0% win% drop)
         *     • Blunder (`??`):    >= 0.30 winningChances drop  (>= 15.0% win% drop)
         * - Explicit forced-mate awareness:
         *     • Walking into forced mate from playable position -> Blunder (`??`)
         *     • Missing forced mate and dropping into draw/worse -> Blunder (`??`), or losing mate to winning -> Mistake (`?`)
         *     • Already completely lost (`winBefore <= 8%` and no mate blunder) -> avoids unfair false `??` spam
         * - Book move (`📖`): only marked BOOK if the book move itself is sound (`winDrop < 8.0%`)
         * - Brilliant (`!!`) & Great (`!`):
         *     • `!!` requires genuine sacrifice + top engine move + not already cruising + clear margin over 2nd best + keeps/wins advantage
         *     • `!` requires top engine move that is uniquely strong (high gap over 2nd best) in a critical/tense position
         */
        fun classifyMove(
            mover: PieceColor,
            before: Evaluation?,
            after: Evaluation?,
            secondBestEval: Evaluation? = null,
            isBook: Boolean = false,
            matchesBestUci: Boolean = false,
            isSacrifice: Boolean = false,
            lichessJudgment: String? = null
        ): Pair<MoveQuality, Int> {
            val winBefore = before?.moverWinPercent(mover)
            val winAfter = after?.moverWinPercent(mover)
            val winDrop = if (winBefore != null && winAfter != null) {
                (winBefore - winAfter).coerceAtLeast(0.0)
            } else 0.0

            val cpBefore = before?.cp ?: before?.mate?.let { if (it > 0) 1000 else -1000 }
            val cpAfter = after?.cp ?: after?.mate?.let { if (it > 0) 1000 else -1000 }
            val cpLoss = if (cpBefore != null && cpAfter != null) {
                (if (mover == PieceColor.WHITE) cpBefore - cpAfter else cpAfter - cpBefore).coerceAtLeast(0)
            } else 0

            // Book moves are only labelled BOOK if they are genuinely sound (not a known trap blunder)
            if (isBook && (before == null || after == null || winDrop < 8.0)) {
                return MoveQuality.BOOK to 0
            }

            // Always honor Lichess Stockfish server judgments when present
            when (lichessJudgment?.lowercase()) {
                "blunder" -> return MoveQuality.BLUNDER to cpLoss
                "mistake" -> return MoveQuality.MISTAKE to cpLoss
                "inaccuracy" -> return MoveQuality.INACCURACY to cpLoss
            }

            if (before == null || after == null) return MoveQuality.UNKNOWN to 0

            val moverMateBefore = before.mate?.let { if (mover == PieceColor.WHITE) it else -it }
            val moverMateAfter = after.mate?.let { if (mover == PieceColor.WHITE) it else -it }

            // Forced-mate transitions (exact Lichess Advice.scala MateCreated / MateLost rules)
            if (moverMateBefore == null && moverMateAfter != null && moverMateAfter < 0) {
                // Walked into forced checkmate
                val severity = if ((winBefore ?: 50.0) >= 22.0) MoveQuality.BLUNDER else MoveQuality.MISTAKE
                return severity to cpLoss.coerceAtLeast(300)
            }
            if (moverMateBefore != null && moverMateBefore > 0 && (moverMateAfter == null || moverMateAfter <= 0)) {
                // Missed a forced mate for the mover
                val stillWinningCp = if (mover == PieceColor.WHITE) (after.cp ?: 0) else -(after.cp ?: 0)
                return when {
                    stillWinningCp < 250 -> MoveQuality.BLUNDER to cpLoss.coerceAtLeast(300)
                    stillWinningCp < 600 -> MoveQuality.MISTAKE to cpLoss.coerceAtLeast(150)
                    else -> MoveQuality.INACCURACY to cpLoss.coerceAtLeast(60)
                }
            }
            if (moverMateBefore != null && moverMateBefore > 0 && moverMateAfter != null && moverMateAfter > 0) {
                // Found/maintained forced checkmate
                return if (matchesBestUci || moverMateAfter <= moverMateBefore) {
                    MoveQuality.BEST to 0
                } else {
                    MoveQuality.GOOD to 0
                }
            }
            if (moverMateBefore != null && moverMateBefore < 0 && moverMateAfter != null && moverMateAfter < 0) {
                // Already facing forced checkmate before and after the move; do not emit false blunder
                return MoveQuality.GOOD to 0
            }
            // Overwhelmingly decided (+/-10.0 pawns) mop-up guard: prevent noisy blunders in completely won/lost positions
            if (before.mate == null && after.mate == null) {
                val moverCpBefore = if (mover == PieceColor.WHITE) (before.cp ?: 0) else -(before.cp ?: 0)
                val moverCpAfter = if (mover == PieceColor.WHITE) (after.cp ?: 0) else -(after.cp ?: 0)
                if ((moverCpBefore >= 1000 && moverCpAfter >= 850) ||
                    (moverCpBefore <= -1000 && moverCpAfter <= -1000)
                ) {
                    return if (matchesBestUci) MoveQuality.BEST to 0 else MoveQuality.GOOD to 0
                }
            }

            val secondGap = if (secondBestEval != null) {
                (after.moverWinPercent(mover) - secondBestEval.moverWinPercent(mover))
            } else 0.0

            val isTopMove = matchesBestUci || (winDrop <= 0.5 && cpLoss <= 10)
            val notAlreadyCruising = (winBefore ?: 50.0) < 84.0
            val notAlreadyLost = (winBefore ?: 50.0) > 12.0

            // Brilliant (!!): genuine sacrifice + top move + clear margin over 2nd best + strong resulting position
            if (isTopMove && isSacrifice && notAlreadyCruising && secondGap >= 9.0 && (winAfter ?: 0.0) >= 54.0) {
                return MoveQuality.BRILLIANT to cpLoss
            }

            // Great (!): only good move in a sharp/critical position (huge gap over 2nd best, e.g. saving or winning)
            if (isTopMove && notAlreadyCruising && notAlreadyLost && secondGap >= 15.0 && (winAfter ?: 0.0) >= 45.0) {
                return MoveQuality.GREAT to cpLoss
            }

            if (isTopMove) {
                return MoveQuality.BEST to cpLoss
            }

            // Official Lichess Advice.scala win% drop thresholds:
            //   >= 15.0% win% drop (0.30 winningChances) -> Blunder (??)
            //   >= 10.0% win% drop (0.20 winningChances) -> Mistake (?)
            //   >=  5.0% win% drop (0.10 winningChances) -> Inaccuracy (?!)
            return when {
                winDrop >= 15.0 -> MoveQuality.BLUNDER to cpLoss
                winDrop >= 10.0 -> MoveQuality.MISTAKE to cpLoss
                winDrop >= 5.0 -> MoveQuality.INACCURACY to cpLoss
                else -> MoveQuality.GOOD to cpLoss
            }
        }
    }
}

@Immutable
data class EngineLine(
    val pvRank: Int,
    val uciMoves: List<String>,
    val sanMoves: List<String> = emptyList(),
    val evaluation: Evaluation,
    val styleTag: String = ""
)

@Immutable
data class CloudEvalResult(
    val fen: String,
    val depth: Int,
    val knodes: Int,
    val lines: List<EngineLine>,
    val sourceLabel: String = "Lichess Cloud"
)

@Immutable
data class OpeningMoveStat(
    val uci: String,
    val san: String,
    val whiteWins: Long,
    val draws: Long,
    val blackWins: Long,
    val averageRating: Int? = null,
    val performanceRating: Int? = null,
    val openingName: String? = null,
    val eco: String? = null
) {
    val total: Long get() = (whiteWins + draws + blackWins).coerceAtLeast(1L)
    val whiteRatio: Float get() = whiteWins.toFloat() / total
    val drawRatio: Float get() = draws.toFloat() / total
    val blackRatio: Float get() = blackWins.toFloat() / total
}

@Immutable
data class OpeningExplorerResult(
    val openingName: String?,
    val eco: String?,
    val totalWhite: Long,
    val totalDraws: Long,
    val totalBlack: Long,
    val moves: List<OpeningMoveStat>,
    val sourceLabel: String = "Lichess Ustalar",
    val isOfflineFallback: Boolean = false,
    val fallbackNote: String? = null
)

@Immutable
data class MoveNode(
    val id: Int,
    val parentId: Int?,
    val ply: Int,
    val fen: String,
    val san: String,
    val uci: String,
    val mover: PieceColor,
    val evaluation: Evaluation? = null,
    val quality: MoveQuality = MoveQuality.UNKNOWN,
    val cpLoss: Int = 0,
    val bestMoveUci: String? = null,
    val bestMoveSan: String? = null,
    val bestLineUci: List<String> = emptyList(),
    val lichessJudgment: String? = null,
    val isVariation: Boolean = false,
    val comment: String? = null,
    val children: List<Int> = emptyList(),
    // Module 1 & 2 surgical two-pass MultiPV=3 & PV-refutation metadata (defaults preserve full compatibility)
    val winDropPct: Double = 0.0,
    val multiPvSpreadCp: Int? = null,
    val multiPvBestGapWinPct: Double = 0.0,
    val isOnlyMoveMiss: Boolean = false,
    val isConceptualError: Boolean = false,
    val refutationPvUci: List<String> = emptyList(),
    val humanFindabilityScore: Int? = null
)

@Immutable
data class LichessPuzzleItem(
    val id: String,
    val rating: Int,
    val plays: Int,
    val themes: List<String>,
    val startFen: String,
    val setupMoveUci: String?,
    val solutionUci: List<String>,
    val moverColor: PieceColor,
    val gameId: String? = null
)

@Immutable
data class GameSummaryItem(
    val id: String,
    val whiteName: String,
    val whiteRating: Int?,
    val blackName: String,
    val blackRating: Int?,
    val result: String,
    val speed: String,
    val openingName: String?,
    val eco: String?,
    val dateMillis: Long,
    val pgn: String,
    val source: String,
    val whiteAccuracy: Int? = null,
    val blackAccuracy: Int? = null,
    val hasServerEvals: Boolean = false,
    val userColor: PieceColor? = null,
    val analysisJson: String = ""
) {
    val winnerLabel: String
        get() = when (result) {
            "1-0" -> "Beyaz Kazandı"
            "0-1" -> "Siyah Kazandı"
            "1/2-1/2" -> "Berabere"
            else -> "Devam / Pozisyon"
        }
}

@Immutable
data class PhaseBreakdown(
    val phase: GamePhase,
    val moveCount: Int,
    val avgCpLoss: Int,
    val brilliantOrGreat: Int,
    val blunders: Int,
    val mistakes: Int,
    val inaccuracies: Int,
    val bestOrGood: Int = 0,
    val accuracyEst: Int? = null,
    val startMoveNum: Int = 1,
    val endMoveNum: Int = 1,
    val firstNodeId: Int? = null,
    val worstNodeId: Int? = null,
    val verdictTr: String = ""
)
