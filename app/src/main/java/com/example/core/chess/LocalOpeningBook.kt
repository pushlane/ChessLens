package com.example.core.chess

/**
 * Curated offline ECO opening book providing genuine Turkish opening names and
 * theoretical candidate continuations when Lichess Opening Explorer is unavailable
 * (for example, before signing in with Lichess OAuth or when offline).
 *
 * No fabricated win/draw/loss counts are included; entries are explicitly flagged
 * as offline theory.
 */
object LocalOpeningBook {

    private data class BookEntry(
        val eco: String,
        val nameTr: String,
        val stats: List<OpeningMoveStat>,
        val uciSet: Set<String>
    )

    private val entries: Map<String, BookEntry> by lazy { buildBook() }

    fun lookup(fen: String, fallbackNote: String? = null): OpeningExplorerResult? {
        val entry = entries[normalizeFen4(fen)] ?: return null
        return OpeningExplorerResult(
            openingName = entry.nameTr,
            eco = entry.eco,
            totalWhite = 0L,
            totalDraws = 0L,
            totalBlack = 0L,
            moves = entry.stats,
            sourceLabel = "Temel Açılış Kitabı",
            isOfflineFallback = true,
            fallbackNote = fallbackNote
        )
    }

    fun isBookMove(parentFen: String, moveUci: String): Boolean {
        val entry = entries[normalizeFen4(parentFen)] ?: return false
        return moveUci in entry.uciSet
    }

    private fun buildBook(): Map<String, BookEntry> {
        val map = HashMap<String, BookEntry>(64)

        fun register(movesSan: List<String>, eco: String, nameTr: String, continuations: List<String>) {
            var state = ChessRulesEngine.parseFen(STARTING_FEN)
            for (san in movesSan) {
                val mv = ChessRulesEngine.parseSan(state, san) ?: return
                state = ChessRulesEngine.applyMoveUnchecked(state, mv)
            }
            val key = normalizeFen4(state.toFen())
            val parsedStats = ArrayList<OpeningMoveStat>(continuations.size)
            val parsedUcis = HashSet<String>(continuations.size * 2)
            for (san in continuations) {
                val move = ChessRulesEngine.parseSan(state, san) ?: continue
                val uci = move.toUci()
                if (parsedUcis.add(uci)) {
                    parsedStats.add(
                        OpeningMoveStat(
                            uci = uci,
                            san = san,
                            whiteWins = 0L,
                            draws = 0L,
                            blackWins = 0L,
                            averageRating = null
                        )
                    )
                }
            }
            val existing = map[key]
            if (existing == null) {
                map[key] = BookEntry(eco = eco, nameTr = nameTr, stats = parsedStats, uciSet = parsedUcis)
            } else {
                val mergedUcis = HashSet<String>(existing.uciSet)
                val mergedStats = ArrayList<OpeningMoveStat>(existing.stats)
                for (st in parsedStats) {
                    if (mergedUcis.add(st.uci)) mergedStats.add(st)
                }
                map[key] = existing.copy(stats = mergedStats, uciSet = mergedUcis)
            }
        }

        // Starting position
        register(
            emptyList(),
            "A00",
            "Başlangıç Pozisyonu",
            listOf("e4", "d4", "Nf3", "c4", "g3", "e3", "f4", "b3")
        )

        // 1. e4 responses
        register(listOf("e4"), "B00", "Şah Piyonu Açılışı", listOf("e5", "c5", "e6", "c6", "d5", "Nf6", "d6", "g6"))
        register(listOf("e4", "e5"), "C20", "Açık Oyun", listOf("Nf3", "Nc3", "Bc4", "f4", "d4"))
        register(listOf("e4", "e5", "Nf3"), "C40", "Şah Atı Açılışı", listOf("Nc6", "Nf6", "d6"))
        register(listOf("e4", "e5", "Nf3", "Nc6"), "C44", "Açık Oyun Ana Hat", listOf("Bb5", "Bc4", "d4", "Nc3"))

        // Ruy Lopez (İspanyol Açılışı)
        register(listOf("e4", "e5", "Nf3", "Nc6", "Bb5"), "C60", "İspanyol Açılışı (Ruy Lopez)", listOf("a6", "Nf6", "Bc5", "d6", "f5"))
        register(listOf("e4", "e5", "Nf3", "Nc6", "Bb5", "a6"), "C65", "İspanyol Açılışı — Morphy Savunması", listOf("Ba4", "Bxc6"))
        register(listOf("e4", "e5", "Nf3", "Nc6", "Bb5", "a6", "Ba4"), "C70", "İspanyol Açılışı", listOf("Nf6", "d6", "b5", "Bc5"))
        register(listOf("e4", "e5", "Nf3", "Nc6", "Bb5", "a6", "Ba4", "Nf6"), "C78", "İspanyol Açılışı", listOf("O-O", "d3", "Nc3"))
        register(listOf("e4", "e5", "Nf3", "Nc6", "Bb5", "a6", "Ba4", "Nf6", "O-O"), "C84", "İspanyol Açılışı — Kapalı", listOf("Be7", "b5", "Nxe4"))
        register(listOf("e4", "e5", "Nf3", "Nc6", "Bb5", "Nf6"), "C65", "İspanyol Açılışı — Berlin Savunması", listOf("O-O", "d3", "Nc3"))

        // Italian Game (İtalyan Oyunu)
        register(listOf("e4", "e5", "Nf3", "Nc6", "Bc4"), "C50", "İtalyan Oyunu", listOf("Bc5", "Nf6", "Be7"))
        register(listOf("e4", "e5", "Nf3", "Nc6", "Bc4", "Bc5"), "C50", "Giuoco Piano (İtalyan)", listOf("c3", "d3", "O-O", "b4"))
        register(listOf("e4", "e5", "Nf3", "Nc6", "Bc4", "Bc5", "c3"), "C53", "Giuoco Piano", listOf("Nf6", "d6", "Qe7"))
        register(listOf("e4", "e5", "Nf3", "Nc6", "Bc4", "Nf6"), "C55", "İki At Savunması", listOf("d3", "Ng5", "d4", "O-O"))

        // Scotch, Petrov, Philidor, Vienna, King's Gambit
        register(listOf("e4", "e5", "Nf3", "Nc6", "d4"), "C45", "İskoç Oyunu", listOf("exd4"))
        register(listOf("e4", "e5", "Nf3", "Nc6", "d4", "exd4"), "C45", "İskoç Oyunu", listOf("Nxd4", "Bc4"))
        register(listOf("e4", "e5", "Nf3", "Nf6"), "C42", "Rus Savunması (Petrov)", listOf("Nxe5", "d4", "Nc3"))
        register(listOf("e4", "e5", "Nf3", "d6"), "C41", "Philidor Savunması", listOf("d4", "Bc4"))
        register(listOf("e4", "e5", "Nc3"), "C25", "Viyana Oyunu", listOf("Nf6", "Nc6", "Bc5"))
        register(listOf("e4", "e5", "f4"), "C30", "Kral Gambiti", listOf("exf4", "Bc5", "d5"))

        // Sicilian Defense (Sicilya Savunması)
        register(listOf("e4", "c5"), "B20", "Sicilya Savunması", listOf("Nf3", "Nc3", "c3", "d4"))
        register(listOf("e4", "c5", "Nf3"), "B27", "Sicilya Savunması", listOf("d6", "Nc6", "e6", "g6", "a6"))
        register(listOf("e4", "c5", "Nf3", "d6"), "B50", "Sicilya Savunması", listOf("d4", "Bb5+", "c3"))
        register(listOf("e4", "c5", "Nf3", "d6", "d4"), "B50", "Açık Sicilya", listOf("cxd4"))
        register(listOf("e4", "c5", "Nf3", "d6", "d4", "cxd4", "Nxd4"), "B54", "Açık Sicilya", listOf("Nf6", "e6", "g6"))
        register(listOf("e4", "c5", "Nf3", "d6", "d4", "cxd4", "Nxd4", "Nf6", "Nc3"), "B56", "Açık Sicilya Ana Hat", listOf("a6", "g6", "e6", "Nc6", "e5"))
        register(listOf("e4", "c5", "Nf3", "d6", "d4", "cxd4", "Nxd4", "Nf6", "Nc3", "a6"), "B90", "Sicilya Najdorf", listOf("Be3", "Bg5", "Be2", "f3", "Bc4", "h3"))
        register(listOf("e4", "c5", "Nf3", "d6", "d4", "cxd4", "Nxd4", "Nf6", "Nc3", "g6"), "B70", "Sicilya Ejderha", listOf("Be3", "Be2", "f4"))
        register(listOf("e4", "c5", "Nf3", "Nc6"), "B30", "Sicilya Savunması", listOf("d4", "Bb5", "c3", "Nc3"))
        register(listOf("e4", "c5", "Nf3", "e6"), "B40", "Sicilya Savunması", listOf("d4", "c3", "d3", "b3"))
        register(listOf("e4", "c5", "c3"), "B22", "Sicilya Alapin", listOf("Nf6", "d5", "e6"))
        register(listOf("e4", "c5", "Nc3"), "B23", "Kapalı Sicilya", listOf("Nc6", "e6", "d6", "g6"))

        // French Defense (Fransız Savunması)
        register(listOf("e4", "e6"), "C00", "Fransız Savunması", listOf("d4", "d3", "Nf3"))
        register(listOf("e4", "e6", "d4"), "C00", "Fransız Savunması", listOf("d5"))
        register(listOf("e4", "e6", "d4", "d5"), "C01", "Fransız Savunması", listOf("Nc3", "Nd2", "e5", "exd5"))
        register(listOf("e4", "e6", "d4", "d5", "e5"), "C02", "Fransız — İlerleme Varyasyonu", listOf("c5"))
        register(listOf("e4", "e6", "d4", "d5", "Nc3"), "C10", "Fransız Savunması", listOf("Nf6", "Bb4", "dxe4"))
        register(listOf("e4", "e6", "d4", "d5", "Nd2"), "C03", "Fransız — Tarrasch", listOf("c5", "Nf6", "dxe4"))

        // Caro-Kann Defense
        register(listOf("e4", "c6"), "B10", "Caro-Kann Savunması", listOf("d4", "Nc3", "c4"))
        register(listOf("e4", "c6", "d4"), "B10", "Caro-Kann Savunması", listOf("d5"))
        register(listOf("e4", "c6", "d4", "d5"), "B12", "Caro-Kann Savunması", listOf("Nc3", "e5", "exd5", "Nd2"))
        register(listOf("e4", "c6", "d4", "d5", "e5"), "B12", "Caro-Kann — İlerleme", listOf("Bf5", "c5"))
        register(listOf("e4", "c6", "d4", "d5", "Nc3", "dxe4", "Nxe4"), "B15", "Caro-Kann Klasik", listOf("Bf5", "Nd7", "Nf6"))

        // Scandinavian, Alekhine, Pirc, Modern
        register(listOf("e4", "d5"), "B01", "İskandinav Savunması", listOf("exd5"))
        register(listOf("e4", "d5", "exd5"), "B01", "İskandinav Savunması", listOf("Qxd5", "Nf6"))
        register(listOf("e4", "Nf6"), "B02", "Alekhine Savunması", listOf("e5", "Nc3"))
        register(listOf("e4", "d6"), "B07", "Pirc Savunması", listOf("d4"))
        register(listOf("e4", "d6", "d4", "Nf6", "Nc3"), "B07", "Pirc Savunması", listOf("g6", "e5"))
        register(listOf("e4", "g6"), "B06", "Modern Savunma", listOf("d4"))

        // 1. d4 responses
        register(listOf("d4"), "A40", "Vezir Piyonu Açılışı", listOf("d5", "Nf6", "e6", "f5", "g6"))
        register(listOf("d4", "d5"), "D00", "Vezir Piyonu Oyunu", listOf("c4", "Nf3", "Bf4", "e3"))
        register(listOf("d4", "d5", "c4"), "D06", "Vezir Gambiti", listOf("e6", "c6", "dxc4", "Nf6"))
        register(listOf("d4", "d5", "c4", "e6"), "D30", "Vezir Gambiti Reddedildi", listOf("Nc3", "Nf3", "cxd5"))
        register(listOf("d4", "d5", "c4", "c6"), "D10", "Slav Savunması", listOf("Nf3", "Nc3", "cxd5"))
        register(listOf("d4", "d5", "c4", "dxc4"), "D20", "Vezir Gambiti Kabul Edildi", listOf("Nf3", "e3", "e4"))
        register(listOf("d4", "d5", "Bf4"), "D02", "Londra Sistemi", listOf("Nf6", "c5", "e6", "Bf5"))
        register(listOf("d4", "d5", "Nf3", "Nf6", "Bf4"), "D02", "Londra Sistemi", listOf("c5", "e6", "Bf5", "g6"))

        // Indian Defenses
        register(listOf("d4", "Nf6"), "A45", "Hint Savunmaları", listOf("c4", "Nf3", "Bf4", "Bg5"))
        register(listOf("d4", "Nf6", "c4"), "A50", "Hint Savunmaları", listOf("e6", "g6", "c5", "d5", "e5"))
        register(listOf("d4", "Nf6", "c4", "e6"), "E00", "Nimzo / Vezir Hint / Katalan", listOf("Nc3", "Nf3", "g3"))
        register(listOf("d4", "Nf6", "c4", "e6", "Nc3"), "E20", "Hint Savunması", listOf("Bb4", "d5"))
        register(listOf("d4", "Nf6", "c4", "e6", "Nc3", "Bb4"), "E20", "Nimzo-Hint Savunması", listOf("e3", "Qc2", "Nf3", "a3", "f3"))
        register(listOf("d4", "Nf6", "c4", "g6"), "E60", "Şah Hint / Grünfeld", listOf("Nc3", "Nf3", "g3"))
        register(listOf("d4", "Nf6", "c4", "g6", "Nc3"), "E60", "Şah Hint / Grünfeld", listOf("Bg7", "d5"))
        register(listOf("d4", "Nf6", "c4", "g6", "Nc3", "Bg7"), "E61", "Şah Hint Savunması", listOf("e4", "Nf3", "g3"))
        register(listOf("d4", "Nf6", "c4", "g6", "Nc3", "Bg7", "e4", "d6"), "E61", "Şah Hint Savunması", listOf("Nf3", "Be2", "f3", "h3", "f4"))
        register(listOf("d4", "Nf6", "c4", "g6", "Nc3", "d5"), "D80", "Grünfeld Savunması", listOf("cxd5", "Nf3", "Bf4"))

        // English & Reti
        register(listOf("c4"), "A10", "İngiliz Açılışı", listOf("e5", "Nf6", "c5", "e6", "g6"))
        register(listOf("c4", "e5"), "A20", "İngiliz Açılışı — Ters Sicilya", listOf("Nc3", "g3", "Nf3"))
        register(listOf("c4", "c5"), "A30", "Simetrik İngiliz Açılışı", listOf("Nc3", "Nf3", "g3"))
        register(listOf("Nf3"), "A04", "Reti Açılışı", listOf("d5", "Nf6", "c5", "g6"))
        register(listOf("Nf3", "d5"), "A05", "Reti Açılışı", listOf("c4", "g3", "d4", "b3"))

        return map
    }
}
