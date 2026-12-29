package com.example.core.chess

import android.content.Context
import android.net.Uri
import com.example.core.engine.PolyglotBookStatus
import com.example.core.engine.PolyglotOpeningBook

/**
 * Single Source of Truth opening book contract for live Analysis, Batch Analysis, Stats, and Settings.
 *
 * Resolution order:
 *  1. External imported Polyglot `.bin` opening book (if active and position matches)
 *  2. Built-in offline ECO `LocalOpeningBook` fallback (zero-network, zero-latency)
 */
interface OpeningBookProvider {
    fun isBookMove(parentFen: String, moveUci: String): Boolean
    fun lookup(fen: String, fallbackNote: String? = null): OpeningExplorerResult?
    fun activeSourceLabel(): String
    suspend fun initializeExternalBook(context: Context): PolyglotBookStatus = PolyglotBookStatus()
    suspend fun importExternalBook(context: Context, uri: Uri): Result<PolyglotBookStatus> =
        Result.failure(UnsupportedOperationException())
    fun clearExternalBook(context: Context): PolyglotBookStatus = PolyglotBookStatus()

    companion object {
        val default: OpeningBookProvider = CompositeOpeningBookProvider()
    }
}

/**
 * Unified opening book provider coordinating external Polyglot `.bin` books and the built-in
 * offline ECO `LocalOpeningBook` with clear priority order and zero duplication.
 */
class CompositeOpeningBookProvider(
    private val polyglot: PolyglotOpeningBook = PolyglotOpeningBook,
    private val local: LocalOpeningBook = LocalOpeningBook
) : OpeningBookProvider {

    override fun isBookMove(parentFen: String, moveUci: String): Boolean {
        if (parentFen.isBlank() || moveUci.length < 4) return false
        val normalizedUci = moveUci.trim().lowercase()
        // Priority 1: External Polyglot `.bin` book (if imported by user)
        if (polyglot.hasExternalBookLoaded()) {
            val polyglotMoves = polyglot.lookupFenMoves(parentFen)
            if (polyglotMoves.isNotEmpty()) {
                return polyglotMoves.any { it.uci.equals(normalizedUci, ignoreCase = true) }
            }
        }
        // Priority 2: Built-in offline ECO opening book fallback
        return local.isBookMove(parentFen, normalizedUci)
    }

    override fun lookup(fen: String, fallbackNote: String?): OpeningExplorerResult? {
        if (fen.isBlank()) return null
        val localEntry = local.lookup(fen, fallbackNote)

        // Priority 1: If user imported a Polyglot `.bin` book and it has moves for this position,
        // surface weighted Polyglot continuations enriched with Turkish ECO opening names from LocalOpeningBook.
        if (polyglot.hasExternalBookLoaded()) {
            val polyglotMoves = polyglot.lookupFenMoves(fen)
            if (polyglotMoves.isNotEmpty()) {
                val board = runCatching { ChessRulesEngine.parseFen(fen) }.getOrNull()
                val mappedMoves = polyglotMoves.mapNotNull { entry ->
                    val move = ChessMove.fromUci(entry.uci) ?: return@mapNotNull null
                    val san = if (board != null) {
                        runCatching { ChessRulesEngine.toSan(board, move) }.getOrDefault(entry.uci)
                    } else {
                        entry.uci
                    }
                    OpeningMoveStat(
                        uci = entry.uci,
                        san = san,
                        whiteWins = 0L,
                        draws = entry.weight.toLong(),
                        blackWins = 0L,
                        averageRating = null
                    )
                }
                if (mappedMoves.isNotEmpty()) {
                    return OpeningExplorerResult(
                        openingName = localEntry?.openingName ?: polyglot.status().fileName,
                        eco = localEntry?.eco,
                        totalWhite = 0L,
                        totalDraws = mappedMoves.sumOf { it.draws },
                        totalBlack = 0L,
                        moves = mappedMoves,
                        sourceLabel = "Polyglot: ${polyglot.status().fileName}",
                        isOfflineFallback = true,
                        fallbackNote = fallbackNote
                    )
                }
            }
        }

        // Priority 2: Built-in ECO fallback
        return localEntry
    }

    override fun activeSourceLabel(): String {
        val st = polyglot.status()
        return if (st.hasExternalBook) "Polyglot (${st.fileName})" else "Yerleşik ECO Açılış Kitabı"
    }

    override suspend fun initializeExternalBook(context: Context): PolyglotBookStatus =
        polyglot.initialize(context)

    override suspend fun importExternalBook(context: Context, uri: Uri): Result<PolyglotBookStatus> =
        polyglot.importBook(context, uri)

    override fun clearExternalBook(context: Context): PolyglotBookStatus =
        polyglot.clearBook(context)
}
