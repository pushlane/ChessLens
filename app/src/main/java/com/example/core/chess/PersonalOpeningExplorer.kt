package com.example.core.chess

/**
 * Lichess-style Personal Opening Explorer (#12):
 * Aggregates the user's own cached games into an instant O(1) FEN4 lookup index showing
 * how often the user played each move from any opening position, plus exact W/D/L results.
 */
enum class OpeningExplorerSource(val labelTr: String) {
    MASTERS("Ustalar"),
    LICHESS("Lichess"),
    PERSONAL("Benim")
}

object PersonalOpeningExplorer {

    private data class MoveAgg(
        val uci: String,
        val san: String,
        var whiteWins: Int = 0,
        var draws: Int = 0,
        var blackWins: Int = 0,
        var ratingSum: Long = 0L,
        var ratingCount: Int = 0
    )

    private data class PositionAgg(
        var whiteWins: Int = 0,
        var draws: Int = 0,
        var blackWins: Int = 0,
        var openingName: String? = null,
        var eco: String? = null,
        val moves: LinkedHashMap<String, MoveAgg> = linkedMapOf()
    )

    private var cachedSignature: String = ""
    private var cachedIndex: Map<String, PositionAgg> = emptyMap()

    fun clearCache() {
        cachedSignature = ""
        cachedIndex = emptyMap()
    }

    /**
     * Looks up the active FEN across the user's own games (up to ply 24).
     * Rebuilds the lightweight index only when the game list changes.
     */
    fun lookup(
        fen: String,
        games: List<GameSummaryItem>,
        maxPly: Int = 24
    ): OpeningExplorerResult {
        val sig = "${games.size}|${games.firstOrNull()?.id.orEmpty()}|${games.lastOrNull()?.id.orEmpty()}"
        val index = if (sig == cachedSignature && cachedIndex.isNotEmpty()) {
            cachedIndex
        } else {
            val built = buildIndex(games, maxPly)
            cachedSignature = sig
            cachedIndex = built
            built
        }

        val norm = normalizeFen4(fen)
        val agg = index[norm] ?: return OpeningExplorerResult(
            openingName = null,
            eco = null,
            totalWhite = 0L,
            totalDraws = 0L,
            totalBlack = 0L,
            moves = emptyList(),
            sourceLabel = "Benim Maçlarım (${games.size} maç)",
            fallbackNote = if (games.isEmpty()) {
                "Kişisel açılış ağacını görmek için önce Lichess maçlarını eşitle."
            } else {
                "Bu konum kendi kayıtlı maçlarında henüz görülmedi."
            }
        )

        val sortedMoves = agg.moves.values
            .sortedByDescending { it.whiteWins + it.draws + it.blackWins }
            .take(12)
            .map { m ->
                OpeningMoveStat(
                    uci = m.uci,
                    san = m.san,
                    whiteWins = m.whiteWins.toLong(),
                    draws = m.draws.toLong(),
                    blackWins = m.blackWins.toLong(),
                    averageRating = if (m.ratingCount > 0) (m.ratingSum / m.ratingCount).toInt() else null
                )
            }

        return OpeningExplorerResult(
            openingName = agg.openingName,
            eco = agg.eco,
            totalWhite = agg.whiteWins.toLong(),
            totalDraws = agg.draws.toLong(),
            totalBlack = agg.blackWins.toLong(),
            moves = sortedMoves,
            sourceLabel = "Benim Maçlarım (${games.size} maç)"
        )
    }

    private fun buildIndex(games: List<GameSummaryItem>, maxPly: Int): Map<String, PositionAgg> {
        val map = HashMap<String, PositionAgg>(512)
        for (game in games.take(300)) {
            if (game.pgn.isBlank()) continue
            val isWhiteWin = game.result == "1-0"
            val isBlackWin = game.result == "0-1"
            val isDraw = game.result == "1/2-1/2"
            if (!isWhiteWin && !isBlackWin && !isDraw) continue

            val parsed = runCatching { PgnParser.parseGame(game.pgn) }.getOrNull() ?: continue
            val mainLine = parsed.nodes.filter { !it.isVariation }
            if (mainLine.size <= 1) continue

            val avgElo = listOfNotNull(game.whiteRating, game.blackRating)
                .takeIf { it.isNotEmpty() }
                ?.average()
                ?.toInt()

            val limit = minOf(mainLine.size - 1, maxPly)
            for (i in 0 until limit) {
                val parent = mainLine[i]
                val child = mainLine[i + 1]
                if (child.uci.length < 4 || child.san.isBlank()) continue

                val key = normalizeFen4(parent.fen)
                val pos = map.getOrPut(key) { PositionAgg() }
                if (isWhiteWin) pos.whiteWins++
                else if (isBlackWin) pos.blackWins++
                else pos.draws++

                if (pos.openingName == null && !game.openingName.isNullOrBlank()) {
                    pos.openingName = game.openingName
                    pos.eco = game.eco
                }

                val mAgg = pos.moves.getOrPut(child.uci) {
                    MoveAgg(uci = child.uci, san = child.san)
                }
                if (isWhiteWin) mAgg.whiteWins++
                else if (isBlackWin) mAgg.blackWins++
                else mAgg.draws++
                if (avgElo != null) {
                    mAgg.ratingSum += avgElo
                    mAgg.ratingCount++
                }
            }
        }
        return map
    }
}
