package com.example.core.chess

import androidx.compose.runtime.Immutable
import com.example.data.local.SavedMistakeRecordEntity
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure analytics engine powering:
 *  - Advanced Lichess Insights Charts (Color, Speed, Game Length, Time of Day)
 *  - Elo Progression Graph & Target Elo
 *  - Upgraded Opening Accuracy Matrix (transposition-safe canonical grouping, color-baseline
 *    Empirical Bayes shrinkage, ternary variance Lower Confidence Bound, short-game & garbage-time
 *    filtering, first out-of-book departure detection, and opening-loss vs result-loss split).
 */

@Immutable
data class InsightBucketStat(
    val label: String,
    val games: Int,
    val wins: Int,
    val draws: Int,
    val losses: Int,
    val avgAccuracy: Int?
) {
    val winPct: Int get() = if (games > 0) (wins * 100) / games else 0
    val drawPct: Int get() = if (games > 0) (draws * 100) / games else 0
    val lossPct: Int get() = if (games > 0) (100 - winPct - drawPct).coerceAtLeast(0) else 0
    val scorePct: Int get() = if (games > 0) (((wins + draws * 0.5) / games) * 100.0).roundToInt() else 0
}

@Immutable
data class EloPoint(
    val dateMillis: Long,
    val rating: Int,
    val speed: String,
    val resultChar: Char // 'W', 'D', 'L'
)

@Immutable
data class OpeningPerfRow(
    val eco: String,
    val name: String,
    val games: Int,
    val wins: Int,
    val draws: Int,
    val losses: Int,
    val avgAccuracy: Int?,
    val mistakeCount: Int,
    val color: PieceColor? = null,
    val bayesianScorePct: Int = if (games > 0) (((wins + draws * 0.5) / games) * 100.0).roundToInt() else 0,
    val lowerConfidencePct: Int = bayesianScorePct,
    val avgOpeningWinDrop: Float = 0f,
    val departureMoveSan: String? = null,
    val departureWinDrop: Float = 0f,
    val openingKey: String = "",
    val canonicalLineUci: List<String> = emptyList(),
    val sampleGameId: String? = null,
    val lowSample: Boolean = games < LOW_SAMPLE_THRESHOLD,
    val isOpeningProblem: Boolean = false,
    val isResultOnlyProblem: Boolean = false
) {
    val winPct: Int get() = if (games > 0) (wins * 100) / games else 0
    val drawPct: Int get() = if (games > 0) (draws * 100) / games else 0
    val lossPct: Int get() = if (games > 0) (100 - winPct - drawPct).coerceAtLeast(0) else 0
    val scorePct: Int get() = if (games > 0) (((wins + draws * 0.5) / games) * 100.0).roundToInt() else 0

    companion object {
        const val LOW_SAMPLE_THRESHOLD = 5
    }
}

@Immutable
data class LichessFullStatsReport(
    val totalGames: Int = 0,
    val analyzedGames: Int = 0,
    val avgAccuracy: Int? = null,
    val byColor: List<InsightBucketStat> = emptyList(),
    val bySpeed: List<InsightBucketStat> = emptyList(),
    val byLength: List<InsightBucketStat> = emptyList(),
    val byTimeOfDay: List<InsightBucketStat> = emptyList(),
    val eloSeriesBySpeed: Map<String, List<EloPoint>> = emptyMap(),
    val openingsCoveredGames: Int = 0,
    val excludedShortGamesCount: Int = 0,
    val whiteBaselinePct: Int = 50,
    val blackBaselinePct: Int = 50,
    val allOpenings: List<OpeningPerfRow> = emptyList(),
    val whiteOpenings: List<OpeningPerfRow> = emptyList(),
    val blackOpenings: List<OpeningPerfRow> = emptyList(),
    val bestOpenings: List<OpeningPerfRow> = emptyList(),
    val worstOpenings: List<OpeningPerfRow> = emptyList(),
    val openingLossOpenings: List<OpeningPerfRow> = emptyList(),
    val resultOnlyBadOpenings: List<OpeningPerfRow> = emptyList()
)

object LichessStatsAnalytics {
    private const val MIN_OPENING_PLIES = 6
    private const val OPENING_PHASE_MAX_PLY = 20
    private const val GARBAGE_TIME_CP_LIMIT = 600
    private const val LCB_Z_VALUE = 1.2816 // ~90% lower confidence stability bound
    private const val OPENING_PROBLEM_WIN_DROP_THRESHOLD = 10.0f
    private const val RESULT_ONLY_BAD_SCORE_THRESHOLD = 45

    private val MOVE_NUMBER_REGEX = Regex("""\b(\d+)\.\s""")
    private val PGN_OPENING_TAG_REGEX = Regex("""\[Opening\s+"([^"]+)"\]""")
    private val PGN_ECO_TAG_REGEX = Regex("""\[ECO\s+"([^"]+)"\]""")
    private val PGN_COMMENT_REGEX = Regex("""\{[^}]*\}""")
    private val PGN_VARIATION_REGEX = Regex("""\([^)]*\)""")
    private val PGN_EVAL_TOKEN_REGEX = Regex("""\[%eval\s+(#?-?\d+(?:\.\d+)?)\]""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    private class BucketAcc(val label: String) {
        var games = 0
        var wins = 0
        var draws = 0
        var losses = 0
        var accSum = 0
        var accCount = 0

        fun add(outcome: Char, accuracy: Int?) {
            games++
            when (outcome) {
                'W' -> wins++
                'D' -> draws++
                else -> losses++
            }
            if (accuracy != null && accuracy in 1..100) {
                accSum += accuracy
                accCount++
            }
        }

        fun build() = InsightBucketStat(
            label = label,
            games = games,
            wins = wins,
            draws = draws,
            losses = losses,
            avgAccuracy = if (accCount > 0) accSum / accCount else null
        )
    }

    private data class ParsedOpeningProfile(
        val eco: String,
        val name: String,
        val canonicalKey: String,
        val canonicalLineUci: List<String>,
        val plyCount: Int,
        val departurePly: Int?,
        val departureSan: String?,
        val transpositionFen4: String? = null
    )

    private fun safeFiniteDouble(value: Double, fallback: Double = 0.0): Double =
        if (value.isFinite()) value else fallback

    private fun safeFiniteFloat(value: Float, fallback: Float = 0f): Float =
        if (value.isFinite()) value else fallback

    private fun canonicalFen4(fen: String): String {
        val parts = fen.trim().split(' ')
        return if (parts.size >= 4) parts.take(4).joinToString(" ") else fen.trim()
    }

    private fun userOutcome(game: GameSummaryItem): Char? {
        val color = game.userColor ?: return null
        return when (game.result) {
            "1-0" -> if (color == PieceColor.WHITE) 'W' else 'L'
            "0-1" -> if (color == PieceColor.BLACK) 'W' else 'L'
            "1/2-1/2" -> 'D'
            else -> null
        }
    }

    private fun userAccuracy(game: GameSummaryItem): Int? = when (game.userColor) {
        PieceColor.WHITE -> game.whiteAccuracy
        PieceColor.BLACK -> game.blackAccuracy
        null -> listOfNotNull(game.whiteAccuracy, game.blackAccuracy).takeIf { it.isNotEmpty() }?.average()?.roundToInt()
    }

    private fun userRating(game: GameSummaryItem): Int? = when (game.userColor) {
        PieceColor.WHITE -> game.whiteRating
        PieceColor.BLACK -> game.blackRating
        null -> null
    }

    private fun estimateFullMoves(pgn: String): Int {
        if (pgn.isBlank()) return 0
        var maxMove = 0
        for (m in MOVE_NUMBER_REGEX.findAll(pgn)) {
            val num = m.groupValues[1].toIntOrNull() ?: continue
            if (num > maxMove) maxMove = num
        }
        return maxMove
    }

    fun normalizeSpeedKey(raw: String): String {
        val lower = raw.trim().lowercase(Locale.ROOT)
        return when {
            lower.contains("bullet") || lower.contains("ultra") -> "bullet"
            lower.contains("blitz") -> "blitz"
            lower.contains("rapid") -> "rapid"
            lower.contains("classical") || lower.contains("correspondence") -> "classical"
            else -> "other"
        }
    }

    private fun parseEvalCpAfterByPly(pgn: String, maxPly: Int = OPENING_PHASE_MAX_PLY): Map<Int, Int> {
        if (pgn.isBlank() || !pgn.contains("%eval")) return emptyMap()
        val body = pgn.lineSequence()
            .filterNot { it.trimStart().startsWith("[") }
            .joinToString(" ")
            .replace(PGN_VARIATION_REGEX, " ")
        val result = HashMap<Int, Int>()
        var ply = 0
        var i = 0
        val n = body.length
        while (i < n && ply <= maxPly) {
            val ch = body[i]
            if (ch.isWhitespace()) {
                i++
                continue
            }
            if (ch == '{') {
                val closeIdx = body.indexOf('}', i + 1)
                if (closeIdx < 0) break
                val comment = body.substring(i + 1, closeIdx)
                val match = PGN_EVAL_TOKEN_REGEX.find(comment)
                if (match != null && ply in 1..maxPly) {
                    val raw = match.groupValues[1]
                    val cp = if (raw.startsWith("#")) {
                        if (raw.startsWith("#-")) -10000 else 10000
                    } else {
                        ((raw.toDoubleOrNull() ?: 0.0) * 100.0).roundToInt()
                    }
                    result[ply] = cp
                }
                i = closeIdx + 1
                continue
            }
            val start = i
            while (i < n && !body[i].isWhitespace() && body[i] != '{') i++
            val tok = body.substring(start, i)
            if (tok.isNotBlank() &&
                !tok.endsWith(".") &&
                !tok.contains("...") &&
                tok != "1-0" && tok != "0-1" && tok != "1/2-1/2" && tok != "*"
            ) {
                ply++
            }
        }
        return result
    }

    private fun extractSanTokens(pgn: String, maxTokens: Int = 20): List<String> {
        if (pgn.isBlank()) return emptyList()
        val body = pgn.lineSequence()
            .filterNot { it.trimStart().startsWith("[") }
            .joinToString(" ")
        return body
            .replace(PGN_COMMENT_REGEX, " ")
            .replace(PGN_VARIATION_REGEX, " ")
            .split(WHITESPACE_REGEX)
            .filter { tok ->
                tok.isNotBlank() &&
                    !tok.endsWith(".") &&
                    !tok.contains("...") &&
                    tok != "1-0" && tok != "0-1" && tok != "1/2-1/2" && tok != "*"
            }
            .take(maxTokens)
    }

    /**
     * Unified opening extractor shared across all analytics tabs:
     * 1. Uses `game.openingName` + `game.eco` when present.
     * 2. Falls back to PGN `[Opening "..."]` and `[ECO "..."]` tags.
     * 3. Falls back to fast first-moves lookup via [OpeningBookProvider].
     */
    fun extractOpeningInfo(game: GameSummaryItem): Pair<String, String> {
        val rawName = game.openingName?.trim().orEmpty()
            .ifBlank { PGN_OPENING_TAG_REGEX.find(game.pgn)?.groupValues?.getOrNull(1)?.trim().orEmpty() }
        val rawEco = game.eco?.trim().orEmpty()
            .ifBlank { PGN_ECO_TAG_REGEX.find(game.pgn)?.groupValues?.getOrNull(1)?.trim().orEmpty() }

        val normalized = normalizeOpeningName(rawName)
        if (normalized != "Bilinmeyen Açılış") {
            return (rawEco.ifBlank { "ECO" }) to normalized
        }

        if (game.pgn.isNotBlank()) {
            val profile = analyzeGameOpening(game)
            if (profile.name != "Bilinmeyen Açılış") {
                return profile.eco to profile.name
            }
        }
        return (rawEco.ifBlank { "ECO" }) to "Bilinmeyen Açılış"
    }

    private fun analyzeGameOpening(game: GameSummaryItem): ParsedOpeningProfile {
        val rawName = game.openingName?.trim().orEmpty()
            .ifBlank { PGN_OPENING_TAG_REGEX.find(game.pgn)?.groupValues?.getOrNull(1)?.trim().orEmpty() }
        val rawEco = game.eco?.trim().orEmpty()
            .ifBlank { PGN_ECO_TAG_REGEX.find(game.pgn)?.groupValues?.getOrNull(1)?.trim().orEmpty() }

        var bestEco: String? = rawEco.takeIf { it.isNotBlank() }
        var bestName: String? = normalizeOpeningName(rawName).takeIf { it != "Bilinmeyen Açılış" }
        var canonicalFenKey: String? = null
        var canonicalUci = emptyList<String>()
        var departurePly: Int? = null
        var departureSan: String? = null

        val tokens = extractSanTokens(game.pgn, maxTokens = 16)
        val plyCount = tokens.size

        if (tokens.isNotEmpty()) {
            runCatching {
                var state = ChessRulesEngine.parseFen(STARTING_FEN)
                val playedUcis = ArrayList<String>(tokens.size)
                var leftBook = false
                var lastBookFen: String? = null
                var lastBookUciCount = 0

                for (i in tokens.indices) {
                    val san = tokens[i]
                    val mover = state.sideToMove
                    val mv = ChessRulesEngine.parseSan(state, san) ?: break
                    val nextState = ChessRulesEngine.applyMoveUnchecked(state, mv)
                    val nextFen = nextState.toFen()
                    playedUcis.add(mv.toUci())
                    val book = OpeningBookProvider.default.lookup(nextFen)
                    val ply = i + 1
                    if (book != null && !book.openingName.isNullOrBlank() && book.openingName != "Başlangıç Pozisyonu") {
                        bestEco = bestEco ?: book.eco
                        if (bestName == null) {
                            bestName = normalizeOpeningName(book.openingName)
                        }
                        if (ply in 4..8) {
                            lastBookFen = canonicalFen4(nextFen)
                            lastBookUciCount = playedUcis.size
                        }
                    } else if (!leftBook && ply in 3..16) {
                        leftBook = true
                        if (game.userColor == null || mover == game.userColor) {
                            departurePly = ply
                            departureSan = san.trimEnd('+', '#')
                        }
                    }
                    state = nextState
                }

                // Store deepest reached position (up to ply 8) for exact cross-order transposition detection.
                canonicalFenKey = lastBookFen ?: if (plyCount >= 4) canonicalFen4(state.toFen()) else null
                canonicalUci = if (lastBookUciCount > 0) {
                    playedUcis.take(lastBookUciCount)
                } else {
                    playedUcis.take(6)
                }
            }
        }

        val finalEco = (bestEco ?: "ECO").trim().ifBlank { "ECO" }
        val finalName = (bestName ?: "Bilinmeyen Açılış").trim().ifBlank { "Bilinmeyen Açılış" }
        val key = finalName.lowercase(Locale.ROOT)

        return ParsedOpeningProfile(
            eco = finalEco,
            name = finalName,
            canonicalKey = key,
            canonicalLineUci = canonicalUci,
            plyCount = plyCount,
            departurePly = departurePly,
            departureSan = departureSan,
            transpositionFen4 = canonicalFenKey
        )
    }

    /**
     * Computes the single-source-of-truth statistics report used by BOTH UI (`OpeningsAndScoutingTab`)
     * and PDF (`MistakeReportDataBuilder`). Optional filters allow dynamic slicing by color, speed,
     * and rolling day period without duplicating analytics math.
     */
    fun compute(
        games: List<GameSummaryItem>,
        savedMistakes: List<SavedMistakeRecordEntity>,
        colorFilter: PieceColor? = null,
        speedFilter: String = "all",
        periodDays: Int = 0
    ): LichessFullStatsReport {
        if (games.isEmpty()) return LichessFullStatsReport()

        val speedTarget = speedFilter.trim().lowercase(Locale.ROOT)
        val minDate = if (periodDays > 0) System.currentTimeMillis() - periodDays * 86_400_000L else 0L

        val scopedGames = if (colorFilter == null && (speedTarget == "all" || speedTarget.isBlank()) && minDate == 0L) {
            games
        } else {
            games.filter { g ->
                if (colorFilter != null && g.userColor != colorFilter) return@filter false
                if (speedTarget != "all" && speedTarget.isNotBlank() && normalizeSpeedKey(g.speed) != speedTarget) return@filter false
                if (minDate > 0L && g.dateMillis > 0L && g.dateMillis < minDate) return@filter false
                true
            }
        }
        if (scopedGames.isEmpty()) return LichessFullStatsReport()

        val colorWhite = BucketAcc("Beyaz")
        val colorBlack = BucketAcc("Siyah")
        val speedMap = linkedMapOf(
            "bullet" to BucketAcc("Bullet"),
            "blitz" to BucketAcc("Blitz"),
            "rapid" to BucketAcc("Rapid"),
            "classical" to BucketAcc("Klasik")
        )
        val lenShort = BucketAcc("Kısa (<25)")
        val lenMid = BucketAcc("Orta (25–50)")
        val lenLong = BucketAcc("Uzun (50+)")

        val todMorning = BucketAcc("Sabah (06–12)")
        val todAfternoon = BucketAcc("Öğle (12–18)")
        val todEvening = BucketAcc("Akşam (18–24)")
        val todNight = BucketAcc("Gece (00–06)")

        val eloBySpeed = linkedMapOf<String, MutableList<EloPoint>>(
            "rapid" to mutableListOf(),
            "blitz" to mutableListOf(),
            "bullet" to mutableListOf(),
            "classical" to mutableListOf()
        )

        val mistakesByGameId = savedMistakes.groupBy { it.gameId }
        val mistakeGameIds = mistakesByGameId.keys

        class OpeningAcc(
            val key: String,
            var eco: String,
            var name: String,
            val color: PieceColor?,
            var canonicalLineUci: List<String>,
            var sampleGameId: String?
        ) {
            var games = 0
            var wins = 0
            var draws = 0
            var losses = 0
            var accSum = 0
            var accCount = 0
            var mistakes = 0
            var openingWinDropSum = 0.0
            var openingWinDropGames = 0
            var bestDepartureSan: String? = null
            var bestDepartureDrop = 0f
            var departureCounts = HashMap<String, Int>()
        }

        val combinedOpeningMap = linkedMapOf<String, OpeningAcc>()
        val whiteOpeningMap = linkedMapOf<String, OpeningAcc>()
        val blackOpeningMap = linkedMapOf<String, OpeningAcc>()
        // Maps exact 4-field FEN reached at ply 4..8 -> canonical opening key so different move orders merge cleanly.
        val transpositionKeyByFen = HashMap<String, String>()

        var analyzedCount = 0
        var openingsCovered = 0
        var excludedShort = 0
        var totalAccSum = 0
        var totalAccCount = 0
        val cal = Calendar.getInstance()

        for (g in scopedGames) {
            val acc = userAccuracy(g)
            val hasAnalysis = g.hasServerEvals || acc != null || g.analysisJson.length > 20 || g.id in mistakeGameIds
            if (hasAnalysis) analyzedCount++
            if (acc != null && acc in 1..100) {
                totalAccSum += acc
                totalAccCount++
            }

            val outcome = userOutcome(g) ?: continue
            val uColor = g.userColor

            when (uColor) {
                PieceColor.WHITE -> colorWhite.add(outcome, acc)
                PieceColor.BLACK -> colorBlack.add(outcome, acc)
                null -> Unit
            }

            val speedKey = normalizeSpeedKey(g.speed)
            speedMap[speedKey]?.add(outcome, acc)

            val rating = userRating(g)
            if (rating != null && rating > 400 && speedKey in eloBySpeed && g.dateMillis > 0L) {
                eloBySpeed[speedKey]?.add(EloPoint(g.dateMillis, rating, speedKey, outcome))
            }

            val moves = estimateFullMoves(g.pgn)
            if (moves > 0) {
                when {
                    moves < 25 -> lenShort.add(outcome, acc)
                    moves <= 50 -> lenMid.add(outcome, acc)
                    else -> lenLong.add(outcome, acc)
                }
            }

            if (g.dateMillis > 0L) {
                cal.timeInMillis = g.dateMillis
                when (cal.get(Calendar.HOUR_OF_DAY)) {
                    in 6..11 -> todMorning.add(outcome, acc)
                    in 12..17 -> todAfternoon.add(outcome, acc)
                    in 18..23 -> todEvening.add(outcome, acc)
                    else -> todNight.add(outcome, acc)
                }
            }

            // Analyze opening with transposition-safe canonical key & short-game guard
            val profile = analyzeGameOpening(g)
            if (g.pgn.isNotBlank() && profile.plyCount in 1 until MIN_OPENING_PLIES) {
                excludedShort++
                continue
            }
            if (profile.name.isBlank() || profile.name == "Bilinmeyen Açılış") continue

            openingsCovered++
            // Exact transposition merge: if a prior game already reached this exact 4-field FEN via another move order,
            // merge into that canonical key so transposed QGD / English / Catalan lines never split!
            val mergedKey = profile.transpositionFen4?.let { fen4 ->
                transpositionKeyByFen.getOrPut(fen4) { profile.canonicalKey }
            } ?: profile.canonicalKey
            val gameMistakes = mistakesByGameId[g.id].orEmpty()
            // Opening phase mistakes excluding garbage time (|evalBefore| >= 6.0 pawns from PGN [%eval])
            val evalAfterByPly = if (gameMistakes.any { it.ply <= OPENING_PHASE_MAX_PLY }) {
                parseEvalCpAfterByPly(g.pgn, OPENING_PHASE_MAX_PLY)
            } else emptyMap()
            val validOpeningMistakes = gameMistakes.filter { rec ->
                if (rec.ply > OPENING_PHASE_MAX_PLY) return@filter false
                val evalBefore = evalAfterByPly[rec.ply - 1]
                evalBefore == null || abs(evalBefore) < GARBAGE_TIME_CP_LIMIT
            }
            val openingWinDropForGame = validOpeningMistakes.sumOf { rec ->
                safeFiniteDouble(rec.winDropPct.toDouble()).coerceAtLeast(0.0)
            }
            val departureMistake = profile.departurePly?.let { dPly ->
                validOpeningMistakes.firstOrNull { it.ply == dPly }
            }
            val departureDropForGame = safeFiniteFloat(departureMistake?.winDropPct ?: 0f).coerceAtLeast(0f)

            fun recordInto(map: MutableMap<String, OpeningAcc>, colorTag: PieceColor?) {
                val oAcc = map.getOrPut(mergedKey) {
                    OpeningAcc(
                        key = mergedKey,
                        eco = profile.eco,
                        name = profile.name,
                        color = colorTag,
                        canonicalLineUci = profile.canonicalLineUci,
                        sampleGameId = g.id
                    )
                }
                if (oAcc.name == "Bilinmeyen Açılış" && profile.name != "Bilinmeyen Açılış") {
                    oAcc.name = profile.name
                }
                if (oAcc.canonicalLineUci.isEmpty() && profile.canonicalLineUci.isNotEmpty()) {
                    oAcc.canonicalLineUci = profile.canonicalLineUci
                }
                if (oAcc.sampleGameId == null) {
                    oAcc.sampleGameId = g.id
                }
                oAcc.games++
                when (outcome) {
                    'W' -> oAcc.wins++
                    'D' -> oAcc.draws++
                    else -> oAcc.losses++
                }
                if (acc != null && acc in 1..100) {
                    oAcc.accSum += acc
                    oAcc.accCount++
                }
                oAcc.mistakes += gameMistakes.size
                if (hasAnalysis) {
                    oAcc.openingWinDropSum += openingWinDropForGame
                    oAcc.openingWinDropGames++
                }
                profile.departureSan?.takeIf { it.isNotBlank() }?.let { san ->
                    oAcc.departureCounts[san] = (oAcc.departureCounts[san] ?: 0) + 1
                    if (departureDropForGame > oAcc.bestDepartureDrop) {
                        oAcc.bestDepartureDrop = departureDropForGame
                        oAcc.bestDepartureSan = san
                    }
                }
            }

            recordInto(combinedOpeningMap, null)
            when (uColor) {
                PieceColor.WHITE -> recordInto(whiteOpeningMap, PieceColor.WHITE)
                PieceColor.BLACK -> recordInto(blackOpeningMap, PieceColor.BLACK)
                null -> Unit
            }
        }

        val sortedEloMap = eloBySpeed.mapValues { (_, list) ->
            list.sortedBy { it.dateMillis }.takeLast(45)
        }.filterValues { it.isNotEmpty() }

        // Color-specific Empirical Bayes baselines (instead of a flat 50%)
        val whiteStat = colorWhite.build()
        val blackStat = colorBlack.build()
        val whiteBaseline = if (whiteStat.games >= 5) {
            safeFiniteDouble((whiteStat.wins + 0.5 * whiteStat.draws) / whiteStat.games, 0.52)
        } else 0.52
        val blackBaseline = if (blackStat.games >= 5) {
            safeFiniteDouble((blackStat.wins + 0.5 * blackStat.draws) / blackStat.games, 0.48)
        } else 0.48
        val combinedBaseline = if (whiteStat.games + blackStat.games >= 5) {
            val totW = whiteStat.wins + blackStat.wins
            val totD = whiteStat.draws + blackStat.draws
            val totN = whiteStat.games + blackStat.games
            safeFiniteDouble((totW + 0.5 * totD) / totN, 0.5)
        } else 0.5
        val priorWeight = if (scopedGames.size >= 50) 4.0 else 2.0

        fun buildRows(map: Map<String, OpeningAcc>, baseline: Double): List<OpeningPerfRow> = map.values.map { o ->
            val n = o.games.toDouble()
            val expectedRaw = if (n > 0) (o.wins + 0.5 * o.draws) / n else baseline
            val eBayes = safeFiniteDouble(
                (o.wins + 0.5 * o.draws + priorWeight * baseline) / (n + priorWeight),
                baseline
            ).coerceIn(0.0, 1.0)
            // Ternary {0, 0.5, 1} outcome variance with shrunk mean
            val ternaryVar = if (n > 0) {
                val sumSq = o.wins * (1.0 - eBayes) * (1.0 - eBayes) +
                    o.draws * (0.5 - eBayes) * (0.5 - eBayes) +
                    o.losses * (0.0 - eBayes) * (0.0 - eBayes)
                val priorVar = priorWeight * baseline * (1.0 - baseline)
                ((sumSq + priorVar) / (n + priorWeight)).coerceAtLeast(0.01)
            } else 0.25
            val lcb = safeFiniteDouble(
                eBayes - LCB_Z_VALUE * sqrt(ternaryVar / (n + priorWeight).coerceAtLeast(1.0)),
                0.0
            ).coerceIn(0.0, 1.0)

            val avgOpDrop = if (o.openingWinDropGames > 0) {
                safeFiniteFloat((o.openingWinDropSum / o.openingWinDropGames).toFloat(), 0f).coerceAtLeast(0f)
            } else 0f
            val scorePctRaw = (expectedRaw * 100.0).roundToInt()
            val isOpProblem = avgOpDrop >= OPENING_PROBLEM_WIN_DROP_THRESHOLD ||
                (o.openingWinDropGames == 0 && o.mistakes >= o.games && scorePctRaw < RESULT_ONLY_BAD_SCORE_THRESHOLD)
            val isResultOnly = !isOpProblem && scorePctRaw < RESULT_ONLY_BAD_SCORE_THRESHOLD &&
                o.openingWinDropGames > 0 && avgOpDrop < 8.0f

            val topDepartureSan = o.bestDepartureSan
                ?: o.departureCounts.maxByOrNull { it.value }?.key

            OpeningPerfRow(
                eco = o.eco,
                name = o.name,
                games = o.games,
                wins = o.wins,
                draws = o.draws,
                losses = o.losses,
                avgAccuracy = if (o.accCount > 0) o.accSum / o.accCount else null,
                mistakeCount = o.mistakes,
                color = o.color,
                bayesianScorePct = (eBayes * 100.0).roundToInt(),
                lowerConfidencePct = (lcb * 100.0).roundToInt(),
                avgOpeningWinDrop = avgOpDrop,
                departureMoveSan = topDepartureSan,
                departureWinDrop = safeFiniteFloat(o.bestDepartureDrop, 0f),
                openingKey = o.key,
                canonicalLineUci = o.canonicalLineUci,
                sampleGameId = o.sampleGameId,
                lowSample = o.games < OpeningPerfRow.LOW_SAMPLE_THRESHOLD,
                isOpeningProblem = isOpProblem,
                isResultOnlyProblem = isResultOnly
            )
        }

        val allCombined = buildRows(combinedOpeningMap, combinedBaseline)
            .sortedWith(compareByDescending<OpeningPerfRow> { it.games }.thenByDescending { it.lowerConfidencePct })
        val allWhite = buildRows(whiteOpeningMap, whiteBaseline)
            .sortedWith(compareByDescending<OpeningPerfRow> { it.games }.thenByDescending { it.lowerConfidencePct })
        val allBlack = buildRows(blackOpeningMap, blackBaseline)
            .sortedWith(compareByDescending<OpeningPerfRow> { it.games }.thenByDescending { it.lowerConfidencePct })

        val minSample = when {
            scopedGames.size >= 200 -> 5
            scopedGames.size >= 80 -> 3
            else -> 2
        }
        val qualifiedRows = allCombined.filter { it.games >= minSample }
            .ifEmpty { allCombined.filter { it.games >= 2 } }
            .ifEmpty { allCombined }

        val bestOpenings = qualifiedRows.sortedWith(
            compareByDescending<OpeningPerfRow> { it.lowerConfidencePct }
                .thenByDescending { it.bayesianScorePct }
                .thenByDescending { it.games }
        ).take(15)

        val worstOpenings = qualifiedRows.sortedWith(
            compareBy<OpeningPerfRow> { it.bayesianScorePct }
                .thenByDescending { it.avgOpeningWinDrop }
                .thenByDescending { it.games }
        ).take(15)

        val openingLossList = allCombined
            .filter { it.isOpeningProblem }
            .sortedWith(compareByDescending<OpeningPerfRow> { it.avgOpeningWinDrop }.thenBy { it.bayesianScorePct })
            .take(15)

        val resultOnlyList = allCombined
            .filter { it.isResultOnlyProblem }
            .sortedWith(compareBy<OpeningPerfRow> { it.scorePct }.thenByDescending { it.games })
            .take(15)

        return LichessFullStatsReport(
            totalGames = scopedGames.size,
            analyzedGames = analyzedCount,
            avgAccuracy = if (totalAccCount > 0) totalAccSum / totalAccCount else null,
            byColor = listOf(whiteStat, blackStat).filter { it.games > 0 },
            bySpeed = speedMap.values.map { it.build() }.filter { it.games > 0 },
            byLength = listOf(lenShort.build(), lenMid.build(), lenLong.build()).filter { it.games > 0 },
            byTimeOfDay = listOf(todMorning.build(), todAfternoon.build(), todEvening.build(), todNight.build()).filter { it.games > 0 },
            eloSeriesBySpeed = sortedEloMap,
            openingsCoveredGames = openingsCovered,
            excludedShortGamesCount = excludedShort,
            whiteBaselinePct = (whiteBaseline * 100.0).roundToInt(),
            blackBaselinePct = (blackBaseline * 100.0).roundToInt(),
            allOpenings = allCombined.take(30),
            whiteOpenings = allWhite.take(24),
            blackOpenings = allBlack.take(24),
            bestOpenings = bestOpenings,
            worstOpenings = worstOpenings,
            openingLossOpenings = openingLossList,
            resultOnlyBadOpenings = resultOnlyList
        )
    }

    fun normalizeOpeningName(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return "Bilinmeyen Açılış"
        val colonIdx = trimmed.indexOf(':')
        return if (colonIdx > 4) trimmed.substring(0, colonIdx).trim() else trimmed
    }
}
