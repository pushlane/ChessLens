package com.example.core.chess

import androidx.compose.runtime.Immutable
import com.example.data.local.SavedMistakeRecordEntity
import kotlin.math.abs
import kotlin.math.roundToInt

// #1: Category Stacked Severity + Last-20-Games Trend Delta
@Immutable
data class CategorySeverityTrendRow(
    val category: MistakeCategory,
    val labelTr: String,
    val blunderCount: Int,
    val mistakeCount: Int,
    val inaccuracyCount: Int,
    val totalCount: Int,
    val sharePct: Int,
    val avgCpLoss: Int,
    val hasTrend: Boolean,
    val trendDeltaPct: Int, // positive = worse (share increased), negative = improved
    val themeKey: String,
    val themeLabelTr: String,
    val playableCount: Int,
    val avgWinDropPct: Float = 0f,
    val impactWinDropPerGame: Float = 0f,
    val isLowSample: Boolean = totalCount < MistakeEducationCatalog.LOW_SAMPLE_MISTAKE_THRESHOLD,
    val accentColorArgb: Long = category.accentColorArgb,
    val group: MistakeCategoryGroup = category.group
)

// #5: 8-Axis Player Style Radar (Spider Chart with long-press explanatory descriptions)
@Immutable
data class RadarAxis(
    val labelTr: String,
    val score: Int, // 0..100
    val descriptionTr: String = ""
)

@Immutable
data class PlayerStyleRadar(
    val axes: List<RadarAxis> = emptyList(),
    val archetypeTr: String = "",
    val summaryTr: String = ""
)

// #12: Out-of-Book First Departure & Next-5-Moves ACPL
@Immutable
data class OutOfBookBucket(
    val rangeLabel: String,
    val gameCount: Int,
    val sharePct: Int
)

@Immutable
data class OutOfBookInsight(
    val gamesMeasured: Int = 0,
    val avgDepartureMove: Int? = null,
    val avgBookAcpl: Int? = null,
    val avgNext5Acpl: Int? = null,
    val avgOverallAcpl: Int? = null,
    val buckets: List<OutOfBookBucket> = emptyList(),
    val adviceTr: String = ""
)

// #16: Played vs Recommended Move "Blindness" Analysis
@Immutable
data class BlindnessSegment(
    val labelTr: String,
    val count: Int,
    val sharePct: Int,
    val avgCpLoss: Int
)

@Immutable
data class BlindnessInsight(
    val totalAnalyzedErrors: Int = 0,
    val missedOpportunityCount: Int = 0,
    val selfInflictedCount: Int = 0,
    val missedOpportunityPct: Int = 0,
    val segments: List<BlindnessSegment> = emptyList(),
    val topMissedPiece: String? = null,
    val topBlunderedPiece: String? = null,
    val adviceTr: String = ""
)

@Immutable
data class ExtendedInsightsReport(
    val categoryTrends: List<CategorySeverityTrendRow> = emptyList(),
    val styleRadar: PlayerStyleRadar = PlayerStyleRadar(),
    val outOfBook: OutOfBookInsight = OutOfBookInsight(),
    val blindness: BlindnessInsight = BlindnessInsight()
)

/**
 * Computes extended chart-ready analytics datasets for Mistake Profile & Charts
 * purely from persisted games & mistakes.
 */
object ExtendedInsightsEngine {

    private const val CLAMP_CP = 1000
    private val CLK_REGEX = Regex("""\[%clk\s+(?:(\d+):)?(\d+):(\d+(?:\.\d+)?)\]""")
    private val MOVE_COMMENT_BLOCK_REGEX = Regex("""\{([^}]*)\}""")

    fun compute(
        games: List<GameSummaryItem>,
        savedMistakes: List<SavedMistakeRecordEntity>,
        gamesById: Map<String, GameSummaryItem>,
        mistakesByGame: Map<String, List<SavedMistakeRecordEntity>>,
        cpEvalsByGame: Map<String, IntArray>,
        baseAdvantage: AdvantageMetrics,
        baseAcpl: AcplInsight,
        baseMissedWins: MissedWinInsight,
        basePhaseMistakes: List<PhaseMistakeStat>,
        baseTilt: TiltInsight,
        baseExchange: ExchangeQualityInsight = ExchangeQualityInsight(),
        analyzedGamesCount: Int = 0
    ): ExtendedInsightsReport {
        val categoryTrends = computeCategorySeverityTrends(
            games = games,
            savedMistakes = savedMistakes,
            gamesById = gamesById,
            mistakesByGame = mistakesByGame,
            analyzedGamesCountOverride = analyzedGamesCount
        )
        val outOfBook = computeOutOfBook(games, cpEvalsByGame)
        val blindness = computeBlindness(savedMistakes, baseMissedWins)
        val radar = computeStyleRadar(
            savedMistakes = savedMistakes,
            advantage = baseAdvantage,
            acpl = baseAcpl,
            phaseMistakes = basePhaseMistakes,
            tilt = baseTilt,
            outOfBook = outOfBook,
            exchangeQuality = baseExchange
        )
        return ExtendedInsightsReport(
            categoryTrends = categoryTrends,
            styleRadar = radar,
            outOfBook = outOfBook,
            blindness = blindness
        )
    }

    // #1: Stacked ?? / ? / ?! counts + impact-per-game ranking + Last-20 vs Prev-50 trend delta
    internal fun computeCategorySeverityTrends(
        games: List<GameSummaryItem>,
        savedMistakes: List<SavedMistakeRecordEntity>,
        gamesById: Map<String, GameSummaryItem>,
        mistakesByGame: Map<String, List<SavedMistakeRecordEntity>>,
        analyzedGamesCountOverride: Int = 0
    ): List<CategorySeverityTrendRow> {
        if (savedMistakes.isEmpty()) return emptyList()

        val analyzedIds = linkedSetOf<String>()
        for (g in games) if (g.hasServerEvals || g.analysisJson.isNotBlank()) analyzedIds.add(g.id)
        for (m in savedMistakes) analyzedIds.add(m.gameId)

        val orderedIds = analyzedIds
            .map { id -> id to (gamesById[id]?.dateMillis ?: mistakesByGame[id]?.firstOrNull()?.savedAt ?: 0L) }
            .sortedBy { it.second }
            .map { it.first }

        val effectiveAnalyzedGames = maxOf(analyzedGamesCountOverride, orderedIds.size).coerceAtLeast(1)
        val (recentSet, prevSet) = PatternClusterEngine.splitLast20VsPrev50(orderedIds)
        val hasTrend = recentSet.isNotEmpty() && prevSet.isNotEmpty()

        data class Acc(
            var blunder: Int = 0,
            var mistake: Int = 0,
            var inacc: Int = 0,
            var cpSum: Long = 0,
            var winDropSum: Double = 0.0,
            var playable: Int = 0,
            var recent: Int = 0,
            var older: Int = 0
        )

        val map = HashMap<MistakeCategory, Acc>(MistakeCategory.entries.size * 2)
        var recentTotal = 0
        var olderTotal = 0

        for (m in savedMistakes) {
            val cat = MistakeCategory.fromKey(m.categoryKey)
            val acc = map.getOrPut(cat) { Acc() }
            when (m.quality) {
                "BLUNDER" -> acc.blunder++
                "MISTAKE" -> acc.mistake++
                else -> acc.inacc++
            }
            val cpLoss = m.cpLoss.coerceAtLeast(0)
            acc.cpSum += cpLoss
            val winDrop = if (m.winDropPct > 0f && m.winDropPct.isFinite()) {
                m.winDropPct.toDouble().coerceIn(0.0, 100.0)
            } else {
                com.example.core.engine.AnalysisAccuracyHelper.estimateWinDropFromCpLoss(cpLoss).toDouble()
            }
            acc.winDropSum += winDrop
            if (m.fenBefore.isNotBlank() && m.bestMoveUci.length >= 4) acc.playable++
            if (hasTrend) {
                if (m.gameId in recentSet) {
                    acc.recent++
                    recentTotal++
                } else if (m.gameId in prevSet) {
                    acc.older++
                    olderTotal++
                }
            }
        }

        val totalAll = savedMistakes.size.coerceAtLeast(1)
        return map.entries.map { (cat, acc) ->
            val total = acc.blunder + acc.mistake + acc.inacc
            val delta = if (hasTrend && recentTotal >= 5 && olderTotal >= 5) {
                val recentShare = com.example.core.engine.AnalysisAccuracyHelper.safePercent(acc.recent, recentTotal)
                val olderShare = com.example.core.engine.AnalysisAccuracyHelper.safePercent(acc.older, olderTotal)
                (recentShare - olderShare).roundToInt()
            } else 0
            val avgWinDrop = com.example.core.engine.AnalysisAccuracyHelper.safeDivide(
                acc.winDropSum, total.coerceAtLeast(1).toDouble(), 0.0
            ).toFloat()
            val impactPerGame = com.example.core.engine.AnalysisAccuracyHelper.safeDivide(
                acc.winDropSum, effectiveAnalyzedGames.toDouble(), 0.0
            ).toFloat()
            val (themeKey, themeLabel) = PlayerInsightsEngine.mapCategoryToLichessTheme(cat)
            CategorySeverityTrendRow(
                category = cat,
                labelTr = cat.turkishLabel,
                blunderCount = acc.blunder,
                mistakeCount = acc.mistake,
                inaccuracyCount = acc.inacc,
                totalCount = total,
                sharePct = com.example.core.engine.AnalysisAccuracyHelper.safePercent(total, totalAll).roundToInt(),
                avgCpLoss = if (total > 0) (acc.cpSum.toDouble() / total).roundToInt() else 0,
                hasTrend = hasTrend && recentTotal >= 5 && olderTotal >= 5,
                trendDeltaPct = delta,
                themeKey = themeKey,
                themeLabelTr = themeLabel,
                playableCount = acc.playable,
                avgWinDropPct = com.example.core.engine.AnalysisAccuracyHelper.safeFiniteFloat(avgWinDrop, 0f),
                impactWinDropPerGame = com.example.core.engine.AnalysisAccuracyHelper.safeFiniteFloat(impactPerGame, 0f),
                isLowSample = total < MistakeEducationCatalog.LOW_SAMPLE_MISTAKE_THRESHOLD,
                accentColorArgb = cat.accentColorArgb,
                group = cat.group
            )
        }.sortedWith(
            compareByDescending<CategorySeverityTrendRow> { it.impactWinDropPerGame }
                .thenByDescending { it.blunderCount }
                .thenByDescending { it.totalCount }
        )
    }

    // #5: 8-Axis Player Style Radar with explanatory tooltips
    internal fun computeStyleRadar(
        savedMistakes: List<SavedMistakeRecordEntity>,
        advantage: AdvantageMetrics,
        acpl: AcplInsight,
        phaseMistakes: List<PhaseMistakeStat>,
        tilt: TiltInsight,
        outOfBook: OutOfBookInsight,
        exchangeQuality: ExchangeQualityInsight = ExchangeQualityInsight()
    ): PlayerStyleRadar {
        val totalM = savedMistakes.size.coerceAtLeast(1)
        val phaseMap = phaseMistakes.associateBy { it.phaseLabel }

        // 1. Açılış (opening accuracy / low opening mistake share + out-of-book depth)
        val openCount = phaseMap["Açılış"]?.totalCount ?: 0
        val openShare = openCount.toFloat() / totalM
        val openBookBonus = ((outOfBook.avgDepartureMove ?: 8) - 6).coerceIn(0, 10) * 2
        val openingScore = (86 - (openShare * 70f).roundToInt() + openBookBonus).coerceIn(22, 98)

        // 2. Taktik (all tactical group categories)
        var tacticalErrors = 0
        for (m in savedMistakes) {
            val c = MistakeCategory.fromKey(m.categoryKey)
            if (c.group == MistakeCategoryGroup.TACTICAL) tacticalErrors++
        }
        val tacShare = tacticalErrors.toFloat() / totalM
        val tacticalScore = (92 - (tacShare * 85f).roundToInt()).coerceIn(20, 98)

        // 3. Oyun Sonu
        val endStat = phaseMap["Oyun Sonu"]
        val endShare = (endStat?.totalCount ?: 0).toFloat() / totalM
        val endPenalty = if (endStat != null) ((endStat.avgCpLoss / 12).coerceIn(0, 22)) else 0
        val endgameScore = (90 - (endShare * 65f).roundToInt() - endPenalty).coerceIn(20, 98)

        // 4. Bitiricilik / Saldırı (converting +2.0 advantages)
        val attackScore = (advantage.capitalizationPct ?: run {
            val midShare = (phaseMap["Oyun Ortası"]?.totalCount ?: 0).toFloat() / totalM
            (78 - (midShare * 40f).roundToInt()).coerceIn(30, 90)
        }).coerceIn(20, 98)

        // 5. Savunma Direnci (saving -2.0 positions + king safety / kingside pawn shield / back-rank)
        val baseDef = advantage.resourcefulnessPct ?: 52
        val kingSafetyShare = savedMistakes.count {
            val c = MistakeCategory.fromKey(it.categoryKey)
            c == MistakeCategory.KING_SAFETY ||
                c == MistakeCategory.KINGSIDE_PAWN_WEAKENING ||
                c == MistakeCategory.BACK_RANK_WEAKNESS
        }.toFloat() / totalM
        val defenseScore = (baseDef + 18 - (kingSafetyShare * 60f).roundToInt()).coerceIn(20, 98)

        // 6. İstikrar (low ACPL + low tilt drop + steady blunder ratio)
        val acplBase = when (val a = acpl.overallAcpl) {
            null -> 60
            else -> (105 - (a * 0.7f).roundToInt()).coerceIn(20, 96)
        }
        val tiltPenalty = if (tilt.afterLossStreakGames >= 2) {
            ((tilt.normalWinPct - tilt.afterStreakWinPct).coerceAtLeast(0) / 2).coerceAtMost(18)
        } else 0
        val blunderRatio = savedMistakes.count { it.quality == "BLUNDER" }.toFloat() / totalM
        val blunderStabilityAdj = when {
            blunderRatio <= 0.22f -> 5
            blunderRatio >= 0.48f -> -6
            else -> 0
        }
        val consistencyScore = (acplBase - tiltPenalty + blunderStabilityAdj).coerceIn(20, 98)

        // 7. Zaman Yönetimi (computed strictly from time-trouble reflex mistakes & blunder stability)
        val timeTroubleCatCount = savedMistakes.count { it.categoryKey == MistakeCategory.TIME_TROUBLE_REFLEX.key }
        val timeShare = timeTroubleCatCount.toFloat() / totalM
        val timeScore = (88 - (timeShare * 110f).roundToInt() - (timeTroubleCatCount * 2).coerceAtMost(18)).coerceIn(24, 96)

        // 8. Değişim Kalitesi (low bad trades / bad queen trades / bishop pair loss)
        val badTradeCount = maxOf(
            exchangeQuality.totalTradeMistakes,
            savedMistakes.count {
                val c = MistakeCategory.fromKey(it.categoryKey)
                c == MistakeCategory.BAD_TRADE ||
                    c == MistakeCategory.BAD_QUEEN_TRADE ||
                    c == MistakeCategory.GAVE_UP_BISHOP_PAIR
            }
        )
        val tradeShare = badTradeCount.toFloat() / totalM
        val tradeCpPenalty = if (exchangeQuality.avgCpLoss > 0) (exchangeQuality.avgCpLoss / 18).coerceIn(0, 18) else 0
        val tradeScore = (90 - (tradeShare * 80f).roundToInt() - tradeCpPenalty).coerceIn(22, 98)

        val axes = listOf(
            RadarAxis(
                labelTr = "Açılış",
                score = openingScore,
                descriptionTr = "İlk hamlelerdeki teori hakimiyetini, açılış evresindeki hata payını ve teoriden ortalama kopuş hamleni ölçer. İlk 10 hamlede temiz gelişim skoru yükseltir."
            ),
            RadarAxis(
                labelTr = "Taktik",
                score = tacticalScore,
                descriptionTr = "Taş uyuma, çatal/açmaz, mat körlüğü ve bedava taş kaçırma oranlarına göre hesaplanır. Kısa taktik kombinasyonları temiz görmek puanı artırır."
            ),
            RadarAxis(
                labelTr = "Oyun Sonu",
                score = endgameScore,
                descriptionTr = "Taşlar azaldığında oyun sonu tekniğini, ortalama santipiyon kaybını ve piyon/kale finali doğruluğunu ölçer."
            ),
            RadarAxis(
                labelTr = "Bitiricilik",
                score = attackScore,
                descriptionTr = "+2.0 ve üzeri kazanç üstünlüğü yakaladığın maçları galibiyete çevirme oranını (Kazanç Çevirme) ölçer. Üstün konumda sadeleştirmek skoru yükseltir."
            ),
            RadarAxis(
                labelTr = "Savunma",
                score = defenseScore,
                descriptionTr = "-2.0 geriye düştüğün zor konumlardan puan kurtarma direncini ve şah güvenliği disiplinini ölçer."
            ),
            RadarAxis(
                labelTr = "İstikrar",
                score = consistencyScore,
                descriptionTr = "Genel ortalama santipiyon kaybın (ACPL), üst üste 2+ mağlubiyet sonrası tilt düşüşün ve son maçlardaki ?? kararlılığın üzerinden hesaplanır."
            ),
            RadarAxis(
                labelTr = "Zaman",
                score = timeScore,
                descriptionTr = "Kalan süre 60 saniyenin altına düştüğünde ?? hata artışını ve 3 saniyenin altındaki acele hamle kayıplarını ölçer."
            ),
            RadarAxis(
                labelTr = "Değişim",
                score = tradeScore,
                descriptionTr = "Kötü taş değişimleri, kalite kayıpları ve hangi taşları ne zaman değiştiğindeki doğruluğunu ölçer."
            )
        )

        val strongest = axes.maxByOrNull { it.score }
        val weakest = axes.minByOrNull { it.score }
        val archetype = when (strongest?.labelTr) {
            "Taktik" -> "Keskin Taktikçi"
            "Açılış" -> "Teori Ustası"
            "Oyun Sonu" -> "Teknik Oyuncu"
            "Bitiricilik" -> "Kararlı Saldırgan"
            "Savunma" -> "Dirençli Savunmacı"
            "Zaman" -> "Soğukkanlı Hızlı Oyuncu"
            "Değişim" -> "Materyal Ustası"
            else -> "Dengeli Stratejist"
        }
        val summary = if (strongest != null && weakest != null) {
            "En güçlü yanın ${strongest.labelTr} (${strongest.score}/100). En hızlı puan kazancı için ${weakest.labelTr} (${weakest.score}/100) eksenine odaklan."
        } else ""

        return PlayerStyleRadar(axes = axes, archetypeTr = archetype, summaryTr = summary)
    }

    /** Extracts clock seconds sequentially from PGN move comments (main line only) for time-trouble tagging. */
    fun parseClocksSeconds(pgn: String): FloatArray {
        if (!pgn.contains("[%clk")) return FloatArray(0)
        // Strip variations (...) simply while keeping {...} comments
        val stripped = stripVariations(pgn)
        val out = ArrayList<Float>(64)
        for (block in MOVE_COMMENT_BLOCK_REGEX.findAll(stripped)) {
            val content = block.groupValues[1]
            val m = CLK_REGEX.find(content) ?: continue
            val hours = m.groupValues[1].toFloatOrNull() ?: 0f
            val mins = m.groupValues[2].toFloatOrNull() ?: 0f
            val secs = m.groupValues[3].toFloatOrNull() ?: 0f
            out.add(hours * 3600f + mins * 60f + secs)
        }
        return out.toFloatArray()
    }

    private fun stripVariations(pgn: String): String {
        if (!pgn.contains('(')) return pgn
        val sb = StringBuilder(pgn.length)
        var depth = 0
        var inComment = false
        for (ch in pgn) {
            if (ch == '{') {
                inComment = true
                if (depth == 0) sb.append(ch)
            } else if (ch == '}') {
                inComment = false
                if (depth == 0) sb.append(ch)
            } else if (!inComment && ch == '(') {
                depth++
            } else if (!inComment && ch == ')') {
                if (depth > 0) depth--
            } else if (depth == 0) {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    // #12: Out-of-Book First Departure Move & Next-5-Moves ACPL
    internal fun computeOutOfBook(
        games: List<GameSummaryItem>,
        cpEvalsByGame: Map<String, IntArray>
    ): OutOfBookInsight {
        val departures = ArrayList<Int>(games.size)
        var bookCpSum = 0.0; var bookCpN = 0
        var next5CpSum = 0.0; var next5CpN = 0
        var allCpSum = 0.0; var allCpN = 0
        val buckets = IntArray(4) // <=6, 7-10, 11-14, 15+

        for (g in games) {
            val userColor = g.userColor ?: continue
            val evals = cpEvalsByGame[g.id] ?: continue
            if (evals.size < 10) continue
            val isWhite = userColor == PieceColor.WHITE

            // Infer departure ply: first user move where eval diverges by >=50cp from book baseline or ply >= 16
            val maxSearch = minOf(evals.size - 1, 32)
            var departPly = minOf(maxSearch, 14)
            var found = false
            for (idx in 2..maxSearch) {
                val moverIsWhite = (idx % 2 == 0)
                if (moverIsWhite != isWhite) continue
                val prevW = evals[idx - 1].coerceIn(-CLAMP_CP, CLAMP_CP)
                val nextW = evals[idx].coerceIn(-CLAMP_CP, CLAMP_CP)
                val prevU = if (isWhite) prevW else -prevW
                val nextU = if (isWhite) nextW else -nextW
                val loss = (prevU - nextU).coerceAtLeast(0)
                if (loss >= 50 || abs(nextU) >= 120) {
                    departPly = idx
                    found = true
                    break
                }
            }
            if (!found && evals.size < 16) continue

            val departMove = ((departPly + 1) / 2).coerceIn(1, 20)
            departures.add(departMove)
            val bIdx = when {
                departMove <= 6 -> 0
                departMove <= 10 -> 1
                departMove <= 14 -> 2
                else -> 3
            }
            buckets[bIdx]++

            for (idx in 1 until evals.size) {
                val moverIsWhite = (idx % 2 == 0)
                if (moverIsWhite != isWhite) continue
                val prevW = evals[idx - 1].coerceIn(-CLAMP_CP, CLAMP_CP)
                val nextW = evals[idx].coerceIn(-CLAMP_CP, CLAMP_CP)
                val prevU = if (isWhite) prevW else -prevW
                val nextU = if (isWhite) nextW else -nextW
                val loss = (prevU - nextU).coerceAtLeast(0)
                allCpSum += loss; allCpN++
                when {
                    idx < departPly -> { bookCpSum += loss; bookCpN++ }
                    idx in departPly..(departPly + 10) -> { next5CpSum += loss; next5CpN++ }
                }
            }
        }

        if (departures.isEmpty()) return OutOfBookInsight()
        val n = departures.size
        val labels = arrayOf("1–6. hamle", "7–10. hamle", "11–14. hamle", "15+. hamle")
        val bucketList = labels.indices.map { i ->
            OutOfBookBucket(labels[i], buckets[i], ((buckets[i] * 100f) / n).roundToInt())
        }
        val avgDep = departures.average().roundToInt()
        val avgBook = if (bookCpN > 0) (bookCpSum / bookCpN).roundToInt() else null
        val avgNext5 = if (next5CpN > 0) (next5CpSum / next5CpN).roundToInt() else null
        val avgAll = if (allCpN > 0) (allCpSum / allCpN).roundToInt() else null

        val advice = when {
            avgNext5 != null && avgAll != null && avgNext5 >= avgAll + 20 ->
                "Teoriden ortalama ${avgDep}. hamlede kopuyorsun ve sonraki 5 hamlede ACPL $avgNext5 cp'ye çıkıyor (genel $avgAll cp). Açılış sonrası tipik orta oyun planlarını çalış."
            avgDep <= 7 ->
                "Teoriden erken kopuyorsun (ort. ${avgDep}. hamle). Ana repertuvarında ilk 10 hamle kalıplarını güçlendirmek hızlı sonuç verir."
            else ->
                "Açılış çıkışı sonrası geçişin düzenli (ort. kopuş ${avgDep}. hamle)."
        }

        return OutOfBookInsight(
            gamesMeasured = n,
            avgDepartureMove = avgDep,
            avgBookAcpl = avgBook,
            avgNext5Acpl = avgNext5,
            avgOverallAcpl = avgAll,
            buckets = bucketList,
            adviceTr = advice
        )
    }

    // #16: Blindness Analysis — Missed Opportunities vs Self-Inflicted Errors
    internal fun computeBlindness(
        savedMistakes: List<SavedMistakeRecordEntity>,
        missedWins: MissedWinInsight
    ): BlindnessInsight {
        if (savedMistakes.isEmpty()) return BlindnessInsight()

        var missedTac = 0; var missedCp = 0L
        var hanging = 0; var hangingCp = 0L
        var mateBlind = 0; var mateCp = 0L
        var posBlind = 0; var posCp = 0L
        val missedPieces = HashMap<String, Int>()
        val blunderPieces = HashMap<String, Int>()

        for (m in savedMistakes) {
            val cat = MistakeCategory.fromKey(m.categoryKey)
            val loss = m.cpLoss.coerceAtLeast(0)
            val piece = pieceLabelFromSan(m.bestMoveSan.ifBlank { m.moveSan })
            val ownPiece = pieceLabelFromSan(m.moveSan)

            when (cat) {
                MistakeCategory.MISSED_FREE_PIECE,
                MistakeCategory.TACTICAL_FORK_PIN,
                MistakeCategory.DISCOVERED_ATTACK_BLINDNESS,
                MistakeCategory.OVERLOADED_DEFLECTION,
                MistakeCategory.ZWISCHENZUG_MISSED,
                MistakeCategory.REMOVING_THE_DEFENDER -> {
                    missedTac++
                    missedCp += loss
                    missedPieces[piece] = (missedPieces[piece] ?: 0) + 1
                }
                MistakeCategory.MATE_OVERSIGHT,
                MistakeCategory.BACK_RANK_WEAKNESS,
                MistakeCategory.STALEMATE_PERPETUAL_BLUNDER -> {
                    mateBlind++
                    mateCp += loss
                    missedPieces[piece] = (missedPieces[piece] ?: 0) + 1
                }
                MistakeCategory.HANGING_PIECE,
                MistakeCategory.TRAPPED_PIECE,
                MistakeCategory.BAD_TRADE,
                MistakeCategory.BAD_QUEEN_TRADE,
                MistakeCategory.GAVE_UP_BISHOP_PAIR,
                MistakeCategory.KING_SAFETY,
                MistakeCategory.KINGSIDE_PAWN_WEAKENING,
                MistakeCategory.TUNNEL_VISION_OPPOSITE_WING,
                MistakeCategory.TIME_TROUBLE_REFLEX -> {
                    hanging++
                    hangingCp += loss
                    blunderPieces[ownPiece] = (blunderPieces[ownPiece] ?: 0) + 1
                }
                else -> {
                    posBlind++
                    posCp += loss
                    blunderPieces[ownPiece] = (blunderPieces[ownPiece] ?: 0) + 1
                }
            }
        }

        val totalMissed = missedTac + mateBlind + missedWins.missedWinCount
        val totalSelf = hanging + posBlind
        val grandTotal = (totalMissed + totalSelf).coerceAtLeast(1)
        val totalErr = savedMistakes.size.coerceAtLeast(1)

        val segments = listOf(
            BlindnessSegment("Fırsat Kaçırma", missedTac, ((missedTac * 100f) / totalErr).roundToInt(), if (missedTac > 0) (missedCp / missedTac).toInt() else 0),
            BlindnessSegment("Mat Körlüğü", mateBlind, ((mateBlind * 100f) / totalErr).roundToInt(), if (mateBlind > 0) (mateCp / mateBlind).toInt() else 0),
            BlindnessSegment("Taş Uyuma / Hata", hanging, ((hanging * 100f) / totalErr).roundToInt(), if (hanging > 0) (hangingCp / hanging).toInt() else 0),
            BlindnessSegment("Konumsal Körlük", posBlind, ((posBlind * 100f) / totalErr).roundToInt(), if (posBlind > 0) (posCp / posBlind).toInt() else 0)
        ).filter { it.count > 0 }

        val topMissed = missedPieces.maxByOrNull { it.value }?.key
        val topBlundered = blunderPieces.maxByOrNull { it.value }?.key
        val missedPct = ((totalMissed * 100f) / grandTotal).roundToInt()
        val advice = if (missedPct >= 45) {
            "Kayıplarının büyük kısmı taktik fırsat kaçırmaktan geliyor${topMissed?.let { " (en çok $it hamlelerinde)" } ?: ""}. Her hamleden önce zorlayıcı şah, alış ve tehdit hamlelerini tara."
        } else {
            "Hatalarının çoğu kendi taşını savunmasız bırakmaktan geliyor${topBlundered?.let { " (en çok $it)" } ?: ""}. Hamle onaylamadan önce 'rakibin cevabı ne?' kontrolünü ekle."
        }

        return BlindnessInsight(
            totalAnalyzedErrors = savedMistakes.size,
            missedOpportunityCount = totalMissed,
            selfInflictedCount = totalSelf,
            missedOpportunityPct = missedPct,
            segments = segments,
            topMissedPiece = topMissed,
            topBlunderedPiece = topBlundered,
            adviceTr = advice
        )
    }

    private fun pieceLabelFromSan(san: String): String {
        val s = san.trim()
        return when {
            s.startsWith("Q") -> "Vezir"
            s.startsWith("R") -> "Kale"
            s.startsWith("B") -> "Fil"
            s.startsWith("N") -> "At"
            s.startsWith("K") || s.startsWith("O-O") -> "Şah"
            else -> "Piyon"
        }
    }
}
