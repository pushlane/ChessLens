package com.example.core.chess

import com.example.data.local.SavedMistakeRecordEntity
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure, fast, deterministic analytics engine powering all data-driven
 * ChessLens self-improvement features from locally persisted games & categorized mistakes.
 *
 * Models live in [PlayerInsightsModels.kt], 3-phase scorecards in [PlayerPhaseScorecardEngine],
 * and specialized per-game/per-mistake calculators in [PlayerGameAnalyticsCalculators].
 */
object PlayerInsightsEngine {

    fun buildReport(
        games: List<GameSummaryItem>,
        savedMistakes: List<SavedMistakeRecordEntity>,
        nowMs: Long = System.currentTimeMillis(),
        masteredRevengeByCategory: Map<String, Int> = emptyMap(),
        ensureActive: () -> Unit = {}
    ): PlayerInsightsReport {
        val gamesById = HashMap<String, GameSummaryItem>(games.size * 2)
        val cpEvalsByGame = HashMap<String, IntArray>(games.size)
        var corruptSkipped = 0
        for (i in games.indices) {
            if ((i and 15) == 0) ensureActive()
            val g = games[i]
            gamesById[g.id] = g
            val parsed = try {
                when {
                    g.analysisJson.isNotBlank() -> PlayerGameAnalyticsCalculators.parseCpArrayFromAnalysisJson(g.analysisJson)
                    g.pgn.contains("[%eval") -> PlayerGameAnalyticsCalculators.parseCpArrayFromPgnEvals(g.pgn)
                    else -> IntArray(0)
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
                corruptSkipped++
                IntArray(0)
            }
            if (parsed.isNotEmpty()) cpEvalsByGame[g.id] = parsed
        }
        ensureActive()
        val mistakesByGame = savedMistakes.groupBy { it.gameId }
        var taggedCount = 0
        for (i in savedMistakes.indices) {
            if (savedMistakes[i].cognitiveTag.isNotBlank()) taggedCount++
        }

        val analyzedGameCount = games.count { it.hasServerEvals || it.analysisJson.isNotBlank() }
            .coerceAtLeast(mistakesByGame.size)

        val acplInsight = PlayerGameAnalyticsCalculators.computeAcplInsight(games, cpEvalsByGame)
        val advantageMetrics = computeAdvantageMetrics(games, cpEvalsByGame)
        val phaseMistakes = computePhaseMistakes(savedMistakes)
        val tiltInsight = computeTiltInsight(games, mistakesByGame)
        val missedWins = PlayerGameAnalyticsCalculators.computeMissedWins(games, cpEvalsByGame)
        val exchangeQuality = PlayerGameAnalyticsCalculators.computeExchangeQuality(savedMistakes)
        ensureActive()
        val extended = ExtendedInsightsEngine.compute(
            games = games,
            savedMistakes = savedMistakes,
            gamesById = gamesById,
            mistakesByGame = mistakesByGame,
            cpEvalsByGame = cpEvalsByGame,
            baseAdvantage = advantageMetrics,
            baseAcpl = acplInsight,
            baseMissedWins = missedWins,
            basePhaseMistakes = phaseMistakes,
            baseTilt = tiltInsight,
            baseExchange = exchangeQuality,
            analyzedGamesCount = analyzedGameCount
        )
        ensureActive()
        val dominoTilt = MistakePsychologyAnalyzer.analyzePsychologyAndDominoTilt(games, savedMistakes)
        val patternClusters = PatternClusterEngine.analyze(games, savedMistakes)
        val masteredTotal = masteredRevengeByCategory.values.sum()

        return PlayerInsightsReport(
            spacedRepetition = computeSpacedRepetition(savedMistakes, nowMs),
            advantageMetrics = advantageMetrics,
            openings = computeOpeningRepertoire(games, mistakesByGame, cpEvalsByGame),
            pieceMistakes = computePieceMistakes(savedMistakes),
            phaseMistakes = phaseMistakes,
            weeklyMissions = computeWeeklyMissions(savedMistakes),
            tiltInsight = tiltInsight,
            openingSubTypes = PlayerPhaseScorecardEngine.computeOpeningSubTypes(analyzedGameCount, savedMistakes, extended.outOfBook),
            middlegameSubTypes = PlayerPhaseScorecardEngine.computeMiddlegameSubTypes(analyzedGameCount, savedMistakes, exchangeQuality),
            endgameSubTypes = PlayerPhaseScorecardEngine.computeEndgameSubTypes(savedMistakes, advantageMetrics, analyzedGameCount),
            ratingBands = computeRatingBands(games, mistakesByGame),
            trendInsight = computeTrendInsight(games, savedMistakes, gamesById, mistakesByGame),
            cognitiveTags = computeCognitiveTagStats(savedMistakes),
            taggedMistakeCount = taggedCount,
            queenTradeInsight = PlayerGameAnalyticsCalculators.computeQueenTradeInsight(games),
            colorComparison = PlayerGameAnalyticsCalculators.computeColorComparison(games, mistakesByGame, cpEvalsByGame),
            firstBlunderInsight = PlayerGameAnalyticsCalculators.computeFirstBlunderInsight(games, savedMistakes, mistakesByGame),
            acplInsight = acplInsight,
            materialImbalance = PlayerGameAnalyticsCalculators.computeMaterialImbalance(savedMistakes),
            pawnPromotion = PlayerGameAnalyticsCalculators.computePawnPromotionInsight(savedMistakes),
            missedWins = missedWins,
            exchangeQuality = exchangeQuality,
            nemesis = PlayerGameAnalyticsCalculators.computeNemesisInsight(games, mistakesByGame),
            squareHeatmap = PlayerGameAnalyticsCalculators.computeSquareHeatmap(savedMistakes),
            extended = extended,
            dominoTilt = dominoTilt,
            patternClusters = patternClusters,
            masteredRevengeCount = masteredTotal,
            masteredRevengeByCategory = masteredRevengeByCategory,
            analyzedGamesCount = analyzedGameCount,
            totalMistakesCount = savedMistakes.size,
            corruptGamesSkipped = corruptSkipped
        )
    }

    // #1: Spaced Repetition (Anki-style) Queue — single-pass collection + priority sort
    private fun computeSpacedRepetition(
        savedMistakes: List<SavedMistakeRecordEntity>,
        nowMs: Long
    ): SpacedRepetitionSummary {
        val due = ArrayList<SavedMistakeRecordEntity>(savedMistakes.size)
        var criticalDue = 0
        var mastered = 0
        var learning = 0
        var playableCount = 0
        var nextDue = Long.MAX_VALUE

        for (i in savedMistakes.indices) {
            val rec = savedMistakes[i]
            if (rec.fenBefore.isBlank() || rec.bestMoveUci.length < 4) continue
            playableCount++
            if (rec.srsStage >= 4) mastered++
            else if (rec.srsStage in 1..3) learning++

            if (rec.nextReviewAt <= nowMs) {
                due.add(rec)
                if (rec.quality == "BLUNDER" || rec.quality == "MISTAKE") criticalDue++
            } else if (rec.nextReviewAt < nextDue) {
                nextDue = rec.nextReviewAt
            }
        }

        due.sortWith(
            compareBy<SavedMistakeRecordEntity> { if (it.srsStage > 0) 0 else 1 }
                .thenBy { qualitySortRank(it.quality) }
                .thenByDescending { it.cpLoss }
                .thenBy { it.nextReviewAt }
        )

        return SpacedRepetitionSummary(
            dueMistakes = due,
            criticalDueCount = criticalDue,
            masteredCount = mastered,
            learningCount = learning,
            totalPlayableCount = playableCount,
            nextDueAtMillis = if (nextDue == Long.MAX_VALUE) null else nextDue
        )
    }

    private fun qualitySortRank(quality: String): Int = when (quality) {
        "BLUNDER" -> 0
        "MISTAKE" -> 1
        "INACCURACY" -> 2
        else -> 3
    }

    // #2: Advantage Capitalization (+2.0 -> Win) & Resourcefulness (-2.0 -> Save)
    private fun computeAdvantageMetrics(
        games: List<GameSummaryItem>,
        cpEvalsByGame: Map<String, IntArray>
    ): AdvantageMetrics {
        var winningOps = 0
        var winningConverted = 0
        var losingPos = 0
        var losingSaved = 0
        var checked = 0

        for (i in games.indices) {
            val game = games[i]
            val userColor = game.userColor ?: continue
            val evals = cpEvalsByGame[game.id] ?: continue
            if (evals.size < 6) continue
            checked++

            var reachedWinning = false
            var reachedLosing = false
            val isWhite = userColor == PieceColor.WHITE
            for (k in evals.indices) {
                val userCp = if (isWhite) evals[k] else -evals[k]
                if (userCp >= 200) reachedWinning = true
                if (userCp <= -200) reachedLosing = true
                if (reachedWinning && reachedLosing) break
            }

            val userWon = (isWhite && game.result == "1-0") || (!isWhite && game.result == "0-1")
            val userDrew = game.result == "1/2-1/2"

            if (reachedWinning) {
                winningOps++
                if (userWon) winningConverted++
            }
            if (reachedLosing) {
                losingPos++
                if (userWon || userDrew) losingSaved++
            }
        }

        return AdvantageMetrics(
            winningOpportunities = winningOps,
            winningConverted = winningConverted,
            capitalizationPct = if (winningOps > 0) ((winningConverted * 100f) / winningOps).roundToInt() else null,
            losingPositions = losingPos,
            losingSaved = losingSaved,
            resourcefulnessPct = if (losingPos > 0) ((losingSaved * 100f) / losingPos).roundToInt() else null,
            analyzedGamesChecked = checked
        )
    }

    // #3: Opening Repertoire Profit/Loss & Average First Drop Move (reuses shared cpEvalsByGame)
    private fun computeOpeningRepertoire(
        games: List<GameSummaryItem>,
        mistakesByGame: Map<String, List<SavedMistakeRecordEntity>>,
        cpEvalsByGame: Map<String, IntArray>
    ): List<OpeningRepertoireRow> {
        data class Key(val normalizedName: String, val color: PieceColor)
        val grouped = linkedMapOf<Key, MutableList<Pair<GameSummaryItem, Pair<String, String>>>>()

        for (i in games.indices) {
            val g = games[i]
            val color = g.userColor ?: continue
            val info = LichessStatsAnalytics.extractOpeningInfo(g)
            if (info.second == "Bilinmeyen Açılış") continue
            grouped.getOrPut(Key(info.second.lowercase(java.util.Locale.ROOT), color)) { ArrayList(4) }.add(g to info)
        }

        return grouped.entries.map { (key, pairs) ->
            var wins = 0
            var draws = 0
            var losses = 0
            var accSum = 0
            var accCount = 0
            var dropSum = 0
            var dropCount = 0
            var mistakes = 0

            val displayName = pairs.firstOrNull()?.second?.second ?: key.normalizedName
            val bestEco = pairs.firstOrNull { it.second.first != "ECO" }?.second?.first.orEmpty()
            val list = pairs.map { it.first }
            val isWhite = key.color == PieceColor.WHITE

            for (i in list.indices) {
                val g = list[i]
                when {
                    (isWhite && g.result == "1-0") || (!isWhite && g.result == "0-1") -> wins++
                    g.result == "1/2-1/2" -> draws++
                    g.result == "1-0" || g.result == "0-1" -> losses++
                }
                val acc = if (isWhite) g.whiteAccuracy else g.blackAccuracy
                if (acc != null) {
                    accSum += acc
                    accCount++
                }
                mistakes += mistakesByGame[g.id]?.size ?: 0

                val evals = cpEvalsByGame[g.id]
                if (evals != null) {
                    val limit = minOf(evals.size, 36)
                    for (p in 0 until limit) {
                        val userCp = if (isWhite) evals[p] else -evals[p]
                        if (userCp <= -85) {
                            dropSum += (p / 2) + 1
                            dropCount++
                            break
                        }
                    }
                }
            }

            OpeningRepertoireRow(
                eco = bestEco,
                openingName = displayName,
                color = key.color,
                gamesPlayed = list.size,
                wins = wins,
                draws = draws,
                losses = losses,
                avgAccuracy = if (accCount > 0) ((accSum.toFloat() / accCount).roundToInt()) else null,
                avgFirstDropMove = if (dropCount > 0) ((dropSum.toFloat() / dropCount).roundToInt()) else null,
                mistakeCount = mistakes
            )
        }.sortedWith(
            compareByDescending<OpeningRepertoireRow> { it.gamesPlayed }
                .thenBy { it.scorePct }
        ).take(16)
    }

    // #4A: Piece-based mistake heatmap
    private fun computePieceMistakes(savedMistakes: List<SavedMistakeRecordEntity>): List<PieceMistakeStat> {
        if (savedMistakes.isEmpty()) return emptyList()
        data class Bucket(val name: String, val symbol: String, var total: Int = 0, var blunders: Int = 0, var cpSum: Int = 0)
        val buckets = linkedMapOf<String, Bucket>()

        for (rec in savedMistakes) {
            val san = rec.moveSan.trim()
            val (name, symbol) = when {
                san.startsWith("O-O") || san.startsWith("K") -> "Şah" to "♔"
                san.startsWith("Q") -> "Vezir" to "♕"
                san.startsWith("R") -> "Kale" to "♖"
                san.startsWith("B") -> "Fil" to "♗"
                san.startsWith("N") -> "At" to "♘"
                else -> "Piyon" to "♙"
            }
            val b = buckets.getOrPut(name) { Bucket(name, symbol) }
            b.total++
            if (rec.quality == "BLUNDER") b.blunders++
            b.cpSum += rec.cpLoss.coerceAtLeast(0)
        }

        return buckets.values.map {
            PieceMistakeStat(
                pieceNameTr = it.name,
                pieceSymbol = it.symbol,
                totalCount = it.total,
                blunderCount = it.blunders,
                avgCpLoss = if (it.total > 0) it.cpSum / it.total else 0
            )
        }.sortedByDescending { it.totalCount }
    }

    // #4B: Single-pass Phase-based mistake heatmap (zero intermediate lists)
    private fun computePhaseMistakes(savedMistakes: List<SavedMistakeRecordEntity>): List<PhaseMistakeStat> {
        if (savedMistakes.isEmpty()) return emptyList()
        val labels = arrayOf("Açılış", "Oyun Ortası", "Oyun Sonu")
        val totals = IntArray(3)
        val blunders = IntArray(3)
        val mistakes = IntArray(3)
        val inaccs = IntArray(3)
        val cpSums = LongArray(3)

        for (i in savedMistakes.indices) {
            val rec = savedMistakes[i]
            val idx = when {
                rec.phase.equals("Açılış", ignoreCase = true) -> 0
                rec.phase.equals("Oyun Ortası", ignoreCase = true) -> 1
                rec.phase.equals("Oyun Sonu", ignoreCase = true) -> 2
                else -> -1
            }
            if (idx < 0) continue
            totals[idx]++
            when (rec.quality) {
                "BLUNDER" -> blunders[idx]++
                "MISTAKE" -> mistakes[idx]++
                "INACCURACY" -> inaccs[idx]++
            }
            cpSums[idx] += rec.cpLoss.coerceAtLeast(0)
        }

        val out = ArrayList<PhaseMistakeStat>(3)
        for (idx in 0 until 3) {
            val t = totals[idx]
            if (t > 0) {
                out.add(
                    PhaseMistakeStat(
                        phaseLabel = labels[idx],
                        totalCount = t,
                        blunderCount = blunders[idx],
                        mistakeCount = mistakes[idx],
                        inaccuracyCount = inaccs[idx],
                        avgCpLoss = (cpSums[idx].toDouble() / t).roundToInt()
                    )
                )
            }
        }
        return out
    }

    // #5: "Rule of Three" Weekly Personal Focus Missions
    private fun computeWeeklyMissions(savedMistakes: List<SavedMistakeRecordEntity>): List<WeeklyFocusMission> {
        if (savedMistakes.isEmpty()) return emptyList()
        val byCat = savedMistakes.groupBy { MistakeCategory.fromKey(it.categoryKey) }
        val repeating = byCat.entries
            .filter { it.value.size >= 3 }
            .sortedByDescending { (cat, list) ->
                var impact = 0.0
                for (m in list) {
                    impact += if (m.winDropPct > 0f && m.winDropPct.isFinite()) m.winDropPct.toDouble()
                    else com.example.core.engine.AnalysisAccuracyHelper.estimateWinDropFromCpLoss(m.cpLoss).toDouble()
                }
                impact * cat.severityWeight
            }
            .ifEmpty {
                byCat.entries.sortedByDescending { (cat, list) ->
                    list.size * cat.severityWeight
                }.take(1)
            }
            .take(3)

        return repeating.map { (cat, list) ->
            val (themeKey, themeLabel) = mapCategoryToLichessTheme(cat)
            WeeklyFocusMission(
                category = cat,
                occurrences = list.size,
                recommendedLichessThemeKey = themeKey,
                recommendedLichessThemeLabel = themeLabel,
                missionTitle = "${cat.turkishLabel} (${list.size} tekrar)",
                actionNote = cat.shortAdvice,
                matchingMistakeIds = list.filter { it.fenBefore.isNotBlank() && it.bestMoveUci.length >= 4 }.map { it.id }
            )
        }
    }

    fun mapCategoryToLichessTheme(cat: MistakeCategory): Pair<String, String> =
        PlayerPhaseScorecardEngine.mapCategoryToLichessTheme(cat)

    // #6: Losing Streak & Tilt Detector
    private fun computeTiltInsight(
        games: List<GameSummaryItem>,
        mistakesByGame: Map<String, List<SavedMistakeRecordEntity>>
    ): TiltInsight {
        val chronological = games
            .filter { it.userColor != null && (it.result == "1-0" || it.result == "0-1" || it.result == "1/2-1/2") }
            .sortedBy { it.dateMillis }
        if (chronological.size < 4) return TiltInsight()

        var streak = 0
        var longestStreak = 0
        var normalGames = 0
        var normalWins = 0
        val normalAcc = mutableListOf<Int>()
        var normalBlunders = 0

        var tiltGames = 0
        var tiltWins = 0
        val tiltAcc = mutableListOf<Int>()
        var tiltBlunders = 0

        for (g in chronological) {
            val userColor = g.userColor ?: continue
            val isWin = (userColor == PieceColor.WHITE && g.result == "1-0") ||
                (userColor == PieceColor.BLACK && g.result == "0-1")
            val isLoss = (userColor == PieceColor.WHITE && g.result == "0-1") ||
                (userColor == PieceColor.BLACK && g.result == "1-0")
            val acc = if (userColor == PieceColor.WHITE) g.whiteAccuracy else g.blackAccuracy
            val blunders = mistakesByGame[g.id]?.count { it.quality == "BLUNDER" } ?: 0

            if (streak >= 2) {
                tiltGames++
                if (isWin) tiltWins++
                if (acc != null) tiltAcc.add(acc)
                tiltBlunders += blunders
            } else {
                normalGames++
                if (isWin) normalWins++
                if (acc != null) normalAcc.add(acc)
                normalBlunders += blunders
            }

            if (isLoss) {
                streak++
                if (streak > longestStreak) longestStreak = streak
            } else {
                streak = 0
            }
        }

        val normalWinPct = if (normalGames > 0) ((normalWins * 100f) / normalGames).roundToInt() else 0
        val tiltWinPct = if (tiltGames > 0) ((tiltWins * 100f) / tiltGames).roundToInt() else 0
        val normalBpg = if (normalGames > 0) normalBlunders.toFloat() / normalGames else 0f
        val tiltBpg = if (tiltGames > 0) tiltBlunders.toFloat() / tiltGames else 0f

        val verdict = when {
            tiltGames == 0 -> "Üst üste 2 yenilgi sonrası oynanan maç kaydı henüz yok — seri kontrolün dengeli."
            tiltWinPct + 12 < normalWinPct ->
                "Üst üste 2+ yenilgiden sonra kazanma oranın %$normalWinPct'den %$tiltWinPct'e düşüyor. 2 kayıp sonrası kısa mola vermek puanını korur."
            tiltBpg > normalBpg + 0.4f ->
                "Arka arkaya kayıplardan sonra çift soru (??) oranın artıyor. Seri bozulduğunda kısa ara vermeyi dene."
            else ->
                "Arka arkaya kayıplardan sonra da soğukkanlılığını koruyorsun (%$tiltWinPct kazanma oranı)."
        }

        return TiltInsight(
            normalGames = normalGames,
            normalWinPct = normalWinPct,
            normalAvgAccuracy = if (normalAcc.isNotEmpty()) normalAcc.average().roundToInt() else null,
            normalBlundersPerGame = normalBpg,
            afterLossStreakGames = tiltGames,
            afterStreakWinPct = tiltWinPct,
            afterStreakAvgAccuracy = if (tiltAcc.isNotEmpty()) tiltAcc.average().roundToInt() else null,
            afterStreakBlundersPerGame = tiltBpg,
            longestLossStreak = longestStreak,
            verdictTr = verdict
        )
    }

    fun classifyEndgameSubTypeFromFen(fen: String): String =
        PlayerPhaseScorecardEngine.classifyEndgameSubTypeFromFen(fen)

    // #8: Opponent Rating Band Performance & Mistake Profile Matrix
    private fun computeRatingBands(
        games: List<GameSummaryItem>,
        mistakesByGame: Map<String, List<SavedMistakeRecordEntity>>
    ): List<RatingBandStat> {
        val bands = linkedMapOf(
            "Alt (-200+)" to mutableListOf<GameSummaryItem>(),
            "Alt (-100)" to mutableListOf<GameSummaryItem>(),
            "Eşit (±79)" to mutableListOf<GameSummaryItem>(),
            "Üst (+100)" to mutableListOf<GameSummaryItem>(),
            "Üst (+200+)" to mutableListOf<GameSummaryItem>()
        )

        for (g in games) {
            val userColor = g.userColor ?: continue
            val myRating = if (userColor == PieceColor.WHITE) g.whiteRating else g.blackRating
            val oppRating = if (userColor == PieceColor.WHITE) g.blackRating else g.whiteRating
            if (myRating == null || oppRating == null) continue
            val diff = oppRating - myRating
            val key = when {
                diff <= -200 -> "Alt (-200+)"
                diff <= -80 -> "Alt (-100)"
                diff < 80 -> "Eşit (±79)"
                diff < 200 -> "Üst (+100)"
                else -> "Üst (+200+)"
            }
            bands[key]?.add(g)
        }

        return bands.entries.mapNotNull { (label, list) ->
            if (list.isEmpty()) return@mapNotNull null
            var wins = 0
            var draws = 0
            var losses = 0
            val accs = mutableListOf<Int>()
            val catCounts = mutableMapOf<MistakeCategory, Int>()

            for (g in list) {
                val c = g.userColor ?: continue
                when {
                    (c == PieceColor.WHITE && g.result == "1-0") || (c == PieceColor.BLACK && g.result == "0-1") -> wins++
                    g.result == "1/2-1/2" -> draws++
                    g.result == "1-0" || g.result == "0-1" -> losses++
                }
                val acc = if (c == PieceColor.WHITE) g.whiteAccuracy else g.blackAccuracy
                if (acc != null) accs.add(acc)
                mistakesByGame[g.id]?.forEach { m ->
                    val cat = MistakeCategory.fromKey(m.categoryKey)
                    catCounts[cat] = (catCounts[cat] ?: 0) + 1
                }
            }
            val n = list.size.coerceAtLeast(1)
            RatingBandStat(
                bandLabel = label,
                gamesPlayed = list.size,
                winPct = ((wins * 100f) / n).roundToInt(),
                drawPct = ((draws * 100f) / n).roundToInt(),
                lossPct = ((losses * 100f) / n).roundToInt(),
                avgAccuracy = if (accs.isNotEmpty()) accs.average().roundToInt() else null,
                topMistakeCategory = catCounts.maxByOrNull { it.value }?.key?.turkishLabel
            )
        }
    }

    // #9: Progress & Mistake Reduction Trend (O(N) single-pass counters + O(1) game lookup)
    private fun computeTrendInsight(
        games: List<GameSummaryItem>,
        savedMistakes: List<SavedMistakeRecordEntity>,
        gamesById: Map<String, GameSummaryItem>,
        mistakesByGame: Map<String, List<SavedMistakeRecordEntity>>
    ): TrendInsight {
        val analyzedIds = linkedSetOf<String>()
        for (i in games.indices) {
            val g = games[i]
            if (g.hasServerEvals || g.analysisJson.isNotBlank()) analyzedIds.add(g.id)
        }
        for (i in savedMistakes.indices) analyzedIds.add(savedMistakes[i].gameId)

        val orderedGames = analyzedIds
            .map { id -> id to (gamesById[id]?.dateMillis ?: mistakesByGame[id]?.firstOrNull()?.savedAt ?: 0L) }
            .sortedBy { it.second }
            .map { it.first }

        if (orderedGames.size < 4) {
            return TrendInsight(
                recentPeriodGames = orderedGames.size,
                verdictTr = "Gelişim trendi için en az 4 analizli maç gereklidir."
            )
        }

        val mid = orderedGames.size / 2
        val olderIds = HashSet<String>(mid * 2)
        val recentIds = HashSet<String>((orderedGames.size - mid) * 2)
        for (i in orderedGames.indices) {
            if (i < mid) olderIds.add(orderedGames[i]) else recentIds.add(orderedGames[i])
        }

        val numCats = MistakeCategory.entries.size
        val olderCatCounts = IntArray(numCats)
        val recentCatCounts = IntArray(numCats)
        var olderMistakeCount = 0
        var recentMistakeCount = 0

        for (i in savedMistakes.indices) {
            val m = savedMistakes[i]
            val catOrd = MistakeCategory.fromKey(m.categoryKey).ordinal
            if (m.gameId in olderIds) {
                olderMistakeCount++
                olderCatCounts[catOrd]++
            } else if (m.gameId in recentIds) {
                recentMistakeCount++
                recentCatCounts[catOrd]++
            }
        }

        val olderGamesCount = olderIds.size.coerceAtLeast(1)
        val recentGamesCount = recentIds.size.coerceAtLeast(1)
        val olderPerGame = olderMistakeCount.toFloat() / olderGamesCount
        val recentPerGame = recentMistakeCount.toFloat() / recentGamesCount

        var olderAccSum = 0; var olderAccN = 0
        for (id in olderIds) {
            val g = gamesById[id] ?: continue
            val acc = if (g.userColor == PieceColor.BLACK) g.blackAccuracy else g.whiteAccuracy
            if (acc != null) { olderAccSum += acc; olderAccN++ }
        }
        var recentAccSum = 0; var recentAccN = 0
        for (id in recentIds) {
            val g = gamesById[id] ?: continue
            val acc = if (g.userColor == PieceColor.BLACK) g.blackAccuracy else g.whiteAccuracy
            if (acc != null) { recentAccSum += acc; recentAccN++ }
        }

        val improved = ArrayList<String>(4)
        val worsened = ArrayList<String>(4)
        for (cat in MistakeCategory.entries) {
            val oldRate = olderCatCounts[cat.ordinal].toFloat() / olderGamesCount
            val newRate = recentCatCounts[cat.ordinal].toFloat() / recentGamesCount
            if (oldRate - newRate >= 0.2f) improved.add(cat.turkishLabel)
            else if (newRate - oldRate >= 0.2f) worsened.add(cat.turkishLabel)
        }

        val deltaPct = if (olderPerGame > 0.05f) {
            (((olderPerGame - recentPerGame) / olderPerGame) * 100f).roundToInt()
        } else 0

        val verdict = when {
            deltaPct >= 10 -> "Harika ilerleme! Son maçlarında maç başı hata oranın %$deltaPct azaldı."
            deltaPct <= -10 -> "Son maçlarında hata yoğunluğun %${abs(deltaPct)} arttı — aşağıdaki odak kategorilere çalış."
            else -> "Hata oranın dengeli seyrediyor (eski ${MistakeEducationCatalog.formatDecimalTr(olderPerGame.toDouble(), 1)} → yeni ${MistakeEducationCatalog.formatDecimalTr(recentPerGame.toDouble(), 1)} hata/maç)."
        }

        return TrendInsight(
            olderPeriodGames = olderIds.size,
            recentPeriodGames = recentIds.size,
            olderMistakesPerGame = olderPerGame,
            recentMistakesPerGame = recentPerGame,
            olderAvgAccuracy = if (olderAccN > 0) (olderAccSum.toFloat() / olderAccN).roundToInt() else null,
            recentAvgAccuracy = if (recentAccN > 0) (recentAccSum.toFloat() / recentAccN).roundToInt() else null,
            improvedCategories = improved.take(3),
            worsenedCategories = worsened.take(3),
            verdictTr = verdict
        )
    }

    // #10: Cognitive Root Cause Summary
    private fun computeCognitiveTagStats(savedMistakes: List<SavedMistakeRecordEntity>): List<CognitiveTagStat> {
        val counts = IntArray(CognitiveMistakeTag.entries.size)
        var total = 0
        for (i in savedMistakes.indices) {
            val tag = CognitiveMistakeTag.fromKey(savedMistakes[i].cognitiveTag) ?: continue
            counts[tag.ordinal]++
            total++
        }
        if (total == 0) return emptyList()
        val out = ArrayList<CognitiveTagStat>(counts.size)
        for (tag in CognitiveMistakeTag.entries) {
            val c = counts[tag.ordinal]
            if (c > 0) {
                out.add(CognitiveTagStat(tag = tag, count = c, sharePct = ((c * 100f) / total).roundToInt()))
            }
        }
        out.sortByDescending { it.count }
        return out
    }
}
