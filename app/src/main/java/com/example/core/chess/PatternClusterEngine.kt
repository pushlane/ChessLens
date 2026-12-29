package com.example.core.chess

import androidx.compose.runtime.Immutable
import com.example.core.engine.FastGameAnalyzer.MultiPvDecisionType
import com.example.data.local.SavedMistakeRecordEntity
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Module 4: Recurring Blind-Spot Pattern Clustering, Chronological Last-20 vs Prev-50 Trend Engine,
 * and Minimum Sample Guardrails.
 *
 * Strict Guardrails:
 *  - Never emit chronic blind-spot alarms if total analyzed games < 15.
 *  - Never emit a pattern cluster with < 5 occurrences.
 *  - Deprioritize engine-only 3500-Elo misses (`humanFindability < 35`) and boost conceptual errors.
 */
enum class TrendDirection {
    IMPROVING,
    WORSENING,
    STABLE
}

@Immutable
data class TrendBadge(
    val hasTrend: Boolean = false,
    val recentRatePerGame: Float = 0f,
    val previousRatePerGame: Float = 0f,
    val changePct: Int = 0, // negative = improved (fewer errors), positive = worsened
    val direction: TrendDirection = TrendDirection.STABLE,
    val labelTr: String = ""
)

@Immutable
data class RecurringBlindSpotCluster(
    val clusterId: String,
    val colorLabelTr: String,
    val openingFamilyTr: String,
    val moveWindowTr: String,
    val rootCauseKey: String,
    val rootCauseLabelTr: String,
    val occurrences: Int,
    val avgWinDropPct: Float,
    val expectedPointsLost: Float,
    val headlineTr: String,
    val actionHintTr: String
)

@Immutable
data class PatternClusterReport(
    val analyzedGamesCount: Int = 0,
    val hasSufficientGames: Boolean = false,
    val gamesNeededForDiagnosis: Int = PatternClusterEngine.MIN_ANALYZED_GAMES,
    val guardrailMessageTr: String = "",
    val topClusters: List<RecurringBlindSpotCluster> = emptyList(),
    val categoryTrends20v50: Map<String, TrendBadge> = emptyMap(),
    val phaseSubTypeTrends20v50: Map<String, TrendBadge> = emptyMap(),
    val recentWindowGames: Int = 0,
    val previousWindowGames: Int = 0
)

object PatternClusterEngine {

    const val MIN_ANALYZED_GAMES = 15
    const val MIN_PATTERN_OCCURRENCES = 5
    const val RECENT_WINDOW_GAMES = 20
    const val PREVIOUS_WINDOW_GAMES = 50

    fun analyze(
        games: List<GameSummaryItem>,
        savedMistakes: List<SavedMistakeRecordEntity>
    ): PatternClusterReport {
        val gamesById = games.associateBy { it.id }

        val analyzedIds = linkedSetOf<String>()
        for (g in games) {
            if (g.hasServerEvals || g.analysisJson.isNotBlank()) analyzedIds.add(g.id)
        }
        for (m in savedMistakes) {
            analyzedIds.add(m.gameId)
        }

        val orderedIds = analyzedIds
            .map { id -> id to (gamesById[id]?.dateMillis ?: savedMistakes.firstOrNull { it.gameId == id }?.savedAt ?: 0L) }
            .sortedBy { it.second }
            .map { it.first }

        val analyzedCount = orderedIds.size
        val hasSufficient = analyzedCount >= MIN_ANALYZED_GAMES
        val needed = (MIN_ANALYZED_GAMES - analyzedCount).coerceAtLeast(0)
        val guardrailMsg = if (!hasSufficient) {
            "Kesin örüntü teşhisi için $needed analiz edilmiş maç daha gerekiyor"
        } else {
            ""
        }

        // Chronological Last-20 vs Previous-50 split
        val (recentSet, prevSet) = splitLast20VsPrev50(orderedIds)
        val catTrends = computeCategoryTrends20v50(savedMistakes, recentSet, prevSet)
        val subTrends = computePhaseSubTypeTrends20v50(savedMistakes, recentSet, prevSet)

        // Strict guardrail: never emit chronic clusters when analyzed games < 15
        if (!hasSufficient || savedMistakes.isEmpty()) {
            return PatternClusterReport(
                analyzedGamesCount = analyzedCount,
                hasSufficientGames = hasSufficient,
                gamesNeededForDiagnosis = needed,
                guardrailMessageTr = guardrailMsg,
                topClusters = emptyList(),
                categoryTrends20v50 = catTrends,
                phaseSubTypeTrends20v50 = subTrends,
                recentWindowGames = recentSet.size,
                previousWindowGames = prevSet.size
            )
        }

        data class ClusterKey(
            val colorLabel: String,
            val openingFamily: String,
            val moveWindow: String,
            val rootCauseKey: String
        )

        data class ClusterAcc(
            val key: ClusterKey,
            val rootCauseLabel: String,
            val actionHint: String,
            var count: Int = 0,
            var humanFindableCount: Int = 0,
            var winDropSum: Float = 0f,
            var weightedEpl: Float = 0f
        )

        val buckets = HashMap<ClusterKey, ClusterAcc>()

        for (m in savedMistakes) {
            val cat = MistakeCategory.fromKey(m.categoryKey)
            val colorLabel = when (m.moverColor.uppercase(Locale.ROOT)) {
                "BLACK", "SİYAH" -> "Siyahla"
                else -> "Beyazla"
            }
            val rawOpening = m.openingName.ifBlank {
                gamesById[m.gameId]?.openingName.orEmpty()
            }
            val openingFamily = normalizeOpeningFamily(rawOpening)
            val moveNum = ((m.ply + 1) / 2).coerceAtLeast(1)
            val moveWindow = moveWindowLabel(moveNum)

            val winDrop = if (m.winDropPct > 0f) {
                m.winDropPct
            } else {
                // Deterministic proxy from cpLoss when legacy record lacks winDropPct
                (m.cpLoss.coerceIn(0, 600) / 14f).coerceIn(3f, 45f)
            }

            // Module 2 Human Findability + Module 1 Conceptual Error weighting:
            // Deprioritize engine-only (< 35) misses; boost conceptual multi-move errors.
            val findability = m.humanFindability.coerceIn(0, 100)
            val errTypeNorm = m.errorTypeTag.trim().uppercase(Locale.ROOT)
            val humanWeight = when {
                findability < 35 -> 0.25f
                errTypeNorm == MultiPvDecisionType.CONCEPTUAL_ERROR.name -> 1.25f
                errTypeNorm == MultiPvDecisionType.ONLY_MOVE_MISS.name -> 0.65f
                else -> 1.0f
            }

            val key = ClusterKey(colorLabel, openingFamily, moveWindow, cat.key)
            val acc = buckets.getOrPut(key) {
                ClusterAcc(
                    key = key,
                    rootCauseLabel = cat.turkishLabel,
                    actionHint = cat.shortAdvice
                )
            }
            acc.count++
            if (findability >= 35) acc.humanFindableCount++
            acc.winDropSum += winDrop
            acc.weightedEpl += (winDrop / 100f) * humanWeight
        }

        // Strict >= 5 occurrences guardrail & filter out clusters dominated solely by engine-only noise
        val qualified = buckets.values
            .filter { it.count >= MIN_PATTERN_OCCURRENCES && it.humanFindableCount >= (MIN_PATTERN_OCCURRENCES / 2) }
            .sortedWith(
                compareByDescending<ClusterAcc> { it.weightedEpl }
                    .thenByDescending { it.count }
            )
            .take(3)
            .map { acc ->
                val avgDrop = com.example.core.engine.AnalysisAccuracyHelper.safeFiniteFloat(
                    acc.winDropSum / acc.count.coerceAtLeast(1), 0f
                )
                val avgDropInt = avgDrop.roundToInt()
                val headline = "${acc.key.colorLabel} ${acc.key.openingFamily} yapısında ${acc.key.moveWindow} aralığında ${acc.rootCauseLabel} (${acc.count} tekrar, ort. -%$avgDropInt kazanma şansı)."
                RecurringBlindSpotCluster(
                    clusterId = "${acc.key.colorLabel}|${acc.key.openingFamily}|${acc.key.moveWindow}|${acc.key.rootCauseKey}",
                    colorLabelTr = acc.key.colorLabel,
                    openingFamilyTr = acc.key.openingFamily,
                    moveWindowTr = acc.key.moveWindow,
                    rootCauseKey = acc.key.rootCauseKey,
                    rootCauseLabelTr = acc.rootCauseLabel,
                    occurrences = acc.count,
                    avgWinDropPct = avgDrop,
                    expectedPointsLost = acc.weightedEpl,
                    headlineTr = headline,
                    actionHintTr = acc.actionHint
                )
            }

        return PatternClusterReport(
            analyzedGamesCount = analyzedCount,
            hasSufficientGames = true,
            gamesNeededForDiagnosis = 0,
            guardrailMessageTr = if (qualified.isEmpty()) {
                "Henüz aynı yapıda en az $MIN_PATTERN_OCCURRENCES kez tekrarlanan kronik bir kör nokta oluşmadı."
            } else {
                ""
            },
            topClusters = qualified,
            categoryTrends20v50 = catTrends,
            phaseSubTypeTrends20v50 = subTrends,
            recentWindowGames = recentSet.size,
            previousWindowGames = prevSet.size
        )
    }

    internal fun splitLast20VsPrev50(orderedGameIds: List<String>): Pair<Set<String>, Set<String>> {
        if (orderedGameIds.size < 10) return emptySet<String>() to emptySet()
        return if (orderedGameIds.size >= 25) {
            val recent = orderedGameIds.takeLast(RECENT_WINDOW_GAMES).toHashSet()
            val prev = orderedGameIds.dropLast(RECENT_WINDOW_GAMES).takeLast(PREVIOUS_WINDOW_GAMES).toHashSet()
            recent to prev
        } else {
            val half = orderedGameIds.size / 2
            val recent = orderedGameIds.takeLast(half).toHashSet()
            val prev = orderedGameIds.dropLast(half).toHashSet()
            recent to prev
        }
    }

    private fun computeCategoryTrends20v50(
        savedMistakes: List<SavedMistakeRecordEntity>,
        recentSet: Set<String>,
        prevSet: Set<String>
    ): Map<String, TrendBadge> {
        if (recentSet.isEmpty() || prevSet.isEmpty()) return emptyMap()
        val recentByCat = HashMap<String, Int>()
        val prevByCat = HashMap<String, Int>()
        for (m in savedMistakes) {
            when (m.gameId) {
                in recentSet -> recentByCat[m.categoryKey] = (recentByCat[m.categoryKey] ?: 0) + 1
                in prevSet -> prevByCat[m.categoryKey] = (prevByCat[m.categoryKey] ?: 0) + 1
            }
        }
        val allKeys = (recentByCat.keys + prevByCat.keys)
        return allKeys.associateWith { key ->
            buildTrendBadge(
                recentCount = recentByCat[key] ?: 0,
                recentGames = recentSet.size,
                prevCount = prevByCat[key] ?: 0,
                prevGames = prevSet.size
            )
        }
    }

    private fun computePhaseSubTypeTrends20v50(
        savedMistakes: List<SavedMistakeRecordEntity>,
        recentSet: Set<String>,
        prevSet: Set<String>
    ): Map<String, TrendBadge> {
        if (recentSet.isEmpty() || prevSet.isEmpty()) return emptyMap()
        val recentByKey = HashMap<String, Int>()
        val prevByKey = HashMap<String, Int>()

        fun bump(bucket: MutableMap<String, Int>, key: String) {
            bucket[key] = (bucket[key] ?: 0) + 1
        }

        for (m in savedMistakes) {
            val target = when (m.gameId) {
                in recentSet -> recentByKey
                in prevSet -> prevByKey
                else -> continue
            }
            val c = MistakeCategory.fromKey(m.categoryKey)
            // Opening sub-type keys
            if (m.phase.equals("Açılış", ignoreCase = true) || c.group == MistakeCategoryGroup.OPENING) {
                if (c == MistakeCategory.CENTER_ABANDONMENT || c == MistakeCategory.PAWN_STRUCTURE) bump(target, "center_control")
                if (c == MistakeCategory.OPENING_DEVELOPMENT || c == MistakeCategory.OPENING_REPEAT_PIECE || c == MistakeCategory.EARLY_QUEEN_OUTING) bump(target, "piece_development")
                if (c == MistakeCategory.KING_SAFETY || c == MistakeCategory.KINGSIDE_PAWN_WEAKENING || c == MistakeCategory.BACK_RANK_WEAKNESS) bump(target, "king_safety_castling")
                if (c == MistakeCategory.OPENING_DEVELOPMENT || c == MistakeCategory.PASSIVE_POSITIONAL || c == MistakeCategory.BAD_TRADE) bump(target, "opening_theory_fit")
                if (c.group == MistakeCategoryGroup.TACTICAL) bump(target, "early_tactics")
            }
            // Middlegame sub-type keys
            if (m.phase.equals("Oyun Ortası", ignoreCase = true)) {
                if (c == MistakeCategory.MISSED_FREE_PIECE || c == MistakeCategory.TACTICAL_FORK_PIN ||
                    c == MistakeCategory.DISCOVERED_ATTACK_BLINDNESS || c == MistakeCategory.OVERLOADED_DEFLECTION ||
                    c == MistakeCategory.ZWISCHENZUG_MISSED || c == MistakeCategory.REMOVING_THE_DEFENDER ||
                    c == MistakeCategory.MATE_OVERSIGHT
                ) bump(target, "tactical_conversion")
                if (c == MistakeCategory.PASSIVE_POSITIONAL || c == MistakeCategory.OPEN_FILE_SEVENTH_RANK ||
                    c == MistakeCategory.BAD_BISHOP_LOCKED || c == MistakeCategory.TRAPPED_PIECE ||
                    c == MistakeCategory.HANGING_PIECE
                ) bump(target, "piece_coordination")
                if (c == MistakeCategory.PAWN_STRUCTURE || c == MistakeCategory.KINGSIDE_PAWN_WEAKENING ||
                    c == MistakeCategory.PASSED_PAWN_OVERSIGHT
                ) bump(target, "pawn_management")
                if (c == MistakeCategory.KING_SAFETY || c == MistakeCategory.BACK_RANK_WEAKNESS ||
                    c == MistakeCategory.TUNNEL_VISION_OPPOSITE_WING || c == MistakeCategory.OVERPRESSING_WINNING_POS
                ) bump(target, "attack_defense_balance")
                if (c == MistakeCategory.BAD_TRADE || c == MistakeCategory.BAD_QUEEN_TRADE ||
                    c == MistakeCategory.GAVE_UP_BISHOP_PAIR
                ) bump(target, "exchange_quality")
            }
            // Endgame sub-type labels
            if (m.phase.equals("Oyun Sonu", ignoreCase = true) || c.group == MistakeCategoryGroup.ENDGAME) {
                val endLabel = PlayerInsightsEngine.classifyEndgameSubTypeFromFen(m.fenBefore)
                bump(target, endLabel)
            }
        }

        val allKeys = recentByKey.keys + prevByKey.keys
        return allKeys.associateWith { key ->
            buildTrendBadge(
                recentCount = recentByKey[key] ?: 0,
                recentGames = recentSet.size,
                prevCount = prevByKey[key] ?: 0,
                prevGames = prevSet.size
            )
        }
    }

    internal fun buildTrendBadge(
        recentCount: Int,
        recentGames: Int,
        prevCount: Int,
        prevGames: Int
    ): TrendBadge {
        if (recentGames < 5 || prevGames < 5 || (recentCount + prevCount) < 3) {
            return TrendBadge(hasTrend = false)
        }
        val recentRate = recentCount.toFloat() / recentGames.toFloat()
        val prevRate = prevCount.toFloat() / prevGames.toFloat()
        val changePct = when {
            prevRate <= 0.0001f && recentRate > 0f -> 100
            prevRate <= 0.0001f -> 0
            else -> (((recentRate - prevRate) / prevRate) * 100f).roundToInt().coerceIn(-99, 200)
        }
        val direction = when {
            changePct <= -8 -> TrendDirection.IMPROVING
            changePct >= 8 -> TrendDirection.WORSENING
            else -> TrendDirection.STABLE
        }
        val label = when (direction) {
            TrendDirection.IMPROVING -> "Son 20 maçta %${abs(changePct)} azaldı ↓"
            TrendDirection.WORSENING -> "Son 20 maçta %$changePct arttı ↑"
            TrendDirection.STABLE -> "Son 20 maçta sabit →"
        }
        return TrendBadge(
            hasTrend = true,
            recentRatePerGame = recentRate,
            previousRatePerGame = prevRate,
            changePct = changePct,
            direction = direction,
            labelTr = label
        )
    }

    internal fun moveWindowLabel(moveNumber: Int): String = when {
        moveNumber <= 9 -> "1–9. hamle"
        moveNumber <= 18 -> "10–18. hamle"
        moveNumber <= 30 -> "19–30. hamle"
        else -> "31+. hamle"
    }

    internal fun normalizeOpeningFamily(rawOpening: String): String {
        val clean = rawOpening.trim()
        if (clean.isBlank() || clean.equals("Bilinmeyen Açılış", ignoreCase = true)) {
            return "Genel Yapılar"
        }
        val lower = clean.lowercase(Locale.ROOT)
        return when {
            lower.contains("sicilian") || lower.contains("sicilya") -> "Sicilya Savunması"
            lower.contains("french") || lower.contains("fransız") -> "Fransız Savunması"
            lower.contains("caro-kann") || lower.contains("caro kann") -> "Caro-Kann Savunması"
            lower.contains("italian") || lower.contains("italyan") || lower.contains("giuoco") -> "İtalyan / Açık e4"
            lower.contains("ruy lopez") || lower.contains("spanish") || lower.contains("ispanyol") -> "İspanyol Açılışı"
            lower.contains("scotch") || lower.contains("petrov") || lower.contains("four knights") || lower.contains("vienna") -> "Açık e4 Yapıları"
            lower.contains("queen's gambit") || lower.contains("slav") || lower.contains("vezir gambiti") -> "Vezir Gambiti / d4"
            lower.contains("london") || lower.contains("colle") -> "Londra / Kapalı d4"
            lower.contains("king's indian") || lower.contains("grunfeld") || lower.contains("nimzo") || lower.contains("indian") || lower.contains("pirc") || lower.contains("modern") -> "Hint / Fianchetto Yapısı"
            lower.contains("english") || lower.contains("reti") || lower.contains("réti") -> "İngiliz / Kanat Açılışı"
            else -> clean.substringBefore(':').trim().take(28).ifBlank { "Genel Yapılar" }
        }
    }
}
