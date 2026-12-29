package com.example.core.report

import com.example.core.chess.ChessMove
import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.LichessFullStatsReport
import com.example.core.chess.MistakeCategory
import com.example.core.chess.MistakeCategoryGroup
import com.example.core.chess.MistakePsychologyTag
import com.example.core.chess.PieceColor
import com.example.core.chess.PlayerInsightsReport
import com.example.core.chess.Square
import com.example.core.chess.TrendDirection
import com.example.core.engine.AnalysisAccuracyHelper
import com.example.core.chess.MistakeEducationCatalog
import com.example.data.local.SavedMistakeRecordEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class PdfReportScope(val labelTr: String, val subtitleTr: String) {
    FULL_DETAILED(
        labelTr = "Tüm Hata Profili (Detaylı)",
        subtitleTr = "Tüm aktif kategoriler, örnek tahtalar ve temiz kategori rehberi"
    ),
    PRIORITY_ONLY(
        labelTr = "Sadece Öncelikli Zayıflıklar",
        subtitleTr = "En yüksek puan kaybettiren öncelikli kategorilere odaklanır"
    )
}

data class PdfReportOptions(
    val scope: PdfReportScope = PdfReportScope.FULL_DETAILED,
    val examplesPerCategory: Int = 1,
    val includeChartsAndScorecards: Boolean = true
) {
    val sanitizedExamplesPerCategory: Int get() = examplesPerCategory.coerceIn(1, 2)
}

data class KpiCardData(
    val title: String,
    val value: String,
    val subtitle: String,
    val tone: ReportAccentTone
)

enum class ReportAccentTone {
    NAVY,
    CRIMSON,
    AMBER,
    GREEN,
    SLATE
}

data class CoverSummaryData(
    val title: String,
    val subtitle: String,
    val username: String,
    val reportDateDisplay: String,
    val fileDateIso: String,
    val totalAnalyzedGames: Int,
    val dateRangeDisplay: String,
    val kpiCards: List<KpiCardData>,
    val coachingNarrative: String,
    val lowDataNotice: String?
)

data class CategoryBarItem(
    val category: MistakeCategory,
    val labelTr: String,
    val totalCount: Int,
    val sharePct: Int,
    val blunderCount: Int,
    val mistakeCount: Int,
    val inaccuracyCount: Int,
    val avgCpLoss: Int,
    val avgWinDropPct: Float
)

data class SeverityBreakdownData(
    val blunderCount: Int,
    val mistakeCount: Int,
    val inaccuracyCount: Int,
    val missedOpportunityCount: Int,
    val totalMistakes: Int
) {
    val blunderPct: Int get() = if (totalMistakes > 0) ((blunderCount * 100f) / totalMistakes).roundToInt() else 0
    val mistakePct: Int get() = if (totalMistakes > 0) ((mistakeCount * 100f) / totalMistakes).roundToInt() else 0
    val inaccuracyPct: Int get() = if (totalMistakes > 0) (100 - blunderPct - mistakePct).coerceAtLeast(0) else 0
}

data class PhaseComparisonRow(
    val phaseLabel: String,
    val mistakeCount: Int,
    val blunderCount: Int,
    val avgCpLoss: Int,
    val avgScorecardScore: Int?
)

data class TrendCategoryDelta(
    val labelTr: String,
    val changePct: Int,
    val direction: TrendDirection,
    val badgeText: String
)

data class TrendAndTiltSummaryData(
    val hasData: Boolean,
    val recentWindowGames: Int,
    val previousWindowGames: Int,
    val improvingCategories: List<TrendCategoryDelta>,
    val worseningCategories: List<TrendCategoryDelta>,
    val trendVerdictTr: String,
    val impulsePct: Int,
    val calculationPct: Int,
    val timeTroublePct: Int,
    val totalClockTaggedMistakes: Int,
    val dominoRatePct: Int,
    val dominoGamesChecked: Int,
    val tiltSummaryTr: String
)

data class ChartsSectionData(
    val categoryBars: List<CategoryBarItem>,
    val severity: SeverityBreakdownData,
    val phaseRows: List<PhaseComparisonRow>,
    val trendAndTilt: TrendAndTiltSummaryData
)

data class PhaseSubTypeCardData(
    val phaseLabel: String,
    val title: String,
    val score: Int?,
    val sampleInfo: String,
    val descriptionTr: String,
    val adviceTr: String,
    val trendNote: String?,
    val insufficientData: Boolean
)

data class WeakestTopicCallout(
    val rank: Int,
    val phaseLabel: String,
    val title: String,
    val score: Int,
    val actionHint: String
)

data class PhaseScorecardsData(
    val openingItems: List<PhaseSubTypeCardData>,
    val middlegameItems: List<PhaseSubTypeCardData>,
    val endgameItems: List<PhaseSubTypeCardData>,
    val weakestThreeTopics: List<WeakestTopicCallout>
)

data class CategoryExampleBoardData(
    val gameId: String,
    val opponentName: String,
    val dateDisplay: String,
    val moverColor: PieceColor,
    val moveNumber: Int,
    val phaseLabel: String,
    val openingName: String,
    val qualityLabel: String,
    val fenBefore: String,
    val playedSan: String,
    val bestMoveSan: String,
    val pvPreviewSan: String,
    val playedFrom: Square?,
    val playedTo: Square?,
    val bestFrom: Square?,
    val bestTo: Square?,
    val cpLoss: Int,
    val winDropPct: Float,
    val explanationTr: String
)

data class CategoryGuideSection(
    val category: MistakeCategory,
    val title: String,
    val groupLabel: String,
    val totalCount: Int,
    val sharePct: Int,
    val blunderCount: Int,
    val mistakeCount: Int,
    val inaccuracyCount: Int,
    val avgCpLoss: Int,
    val avgWinDropPct: Float,
    val primaryPhaseLabel: String,
    val severityTag: String,
    val severityTone: ReportAccentTone,
    val masteredRevengeCount: Int,
    val whatIsIt: String,
    val whyInYourGames: String,
    val examples: List<CategoryExampleBoardData>,
    val howToImproveSteps: List<String>,
    val checkQuestion: String
)

data class CleanCategoryRefData(
    val category: MistakeCategory,
    val title: String,
    val groupLabel: String,
    val whatIsIt: String,
    val checkQuestion: String
)

data class WeeklyStudyStep(
    val stepNumber: Int,
    val title: String,
    val description: String,
    val cadenceLabel: String
)

data class GoldenPreGameRule(
    val ruleNumber: Int,
    val headline: String,
    val checkQuestion: String,
    val reminder: String
)

data class GlossaryItem(
    val term: String,
    val definition: String
)

data class StudyPlanSectionData(
    val weeklySteps: List<WeeklyStudyStep>,
    val goldenRules: List<GoldenPreGameRule>,
    val glossary: List<GlossaryItem>
)

data class MistakePdfReportData(
    val options: PdfReportOptions,
    val cover: CoverSummaryData,
    val charts: ChartsSectionData,
    val scorecards: PhaseScorecardsData,
    val activeCategoryGuides: List<CategoryGuideSection>,
    val cleanCategoriesRef: List<CleanCategoryRefData>,
    val studyPlan: StudyPlanSectionData
)

/**
 * Pure Kotlin single-source-of-truth report data composer for the Mistake Profile A4 PDF report.
 * Consumes only persisted app records, PlayerInsightsReport, LichessFullStatsReport, and
 * MistakeEducationCatalog so every figure, board, and coaching paragraph matches the live app UI.
 */
object MistakeReportDataBuilder {

    private val TURKISH_LOCALE = Locale.forLanguageTag("tr-TR")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private const val PRIORITY_MAX_CATEGORIES = 8

    fun defaultFileName(nowMillis: Long = System.currentTimeMillis()): String {
        val iso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))
        return "Satranc_Hata_Profili_$iso.pdf"
    }

    fun build(
        username: String,
        savedMistakes: List<SavedMistakeRecordEntity>,
        playerInsights: PlayerInsightsReport,
        lichessStats: LichessFullStatsReport,
        options: PdfReportOptions = PdfReportOptions(),
        nowMillis: Long = System.currentTimeMillis(),
        ensureActive: () -> Unit = {}
    ): MistakePdfReportData {
        ensureActive()
        val dateDisplayFmt = SimpleDateFormat("dd.MM.yyyy", TURKISH_LOCALE)
        val fileDateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val reportDateDisplay = dateDisplayFmt.format(Date(nowMillis))
        val fileDateIso = fileDateFmt.format(Date(nowMillis))

        val cleanUsername = username.trim().ifBlank { "Lichess Oyuncusu" }
        val distinctMistakeGames = savedMistakes.map { it.gameId }.filter { it.isNotBlank() }.toSet().size
        val totalAnalyzedGames = maxOf(
            playerInsights.analyzedGamesCount,
            lichessStats.analyzedGames,
            playerInsights.patternClusters.analyzedGamesCount,
            distinctMistakeGames
        )

        val dateRangeDisplay = buildDateRangeText(savedMistakes, lichessStats, dateDisplayFmt)

        val blunderCount = savedMistakes.count { it.quality.trim().uppercase(Locale.ROOT) == "BLUNDER" }
        val mistakeCount = savedMistakes.count { it.quality.trim().uppercase(Locale.ROOT) == "MISTAKE" }
        val inaccuracyCount = savedMistakes.count { it.quality.trim().uppercase(Locale.ROOT) == "INACCURACY" }
        val totalMistakes = savedMistakes.size
        val missedOpportunityCount = maxOf(
            playerInsights.missedWins.missedWinCount,
            playerInsights.extended.blindness.missedOpportunityCount
        )

        val groupedByCategory: Map<MistakeCategory, List<SavedMistakeRecordEntity>> =
            savedMistakes.groupBy { MistakeCategory.fromKey(it.categoryKey) }

        val activeCategoryStats = groupedByCategory.entries
            .map { (cat, list) -> buildCategoryStats(cat, list, totalMistakes) }
            .sortedWith(
                compareByDescending<CategoryAggregate> { it.totalCount }
                    .thenByDescending { it.priorityScore }
            )

        val categoryBars = activeCategoryStats.map { agg ->
            CategoryBarItem(
                category = agg.category,
                labelTr = agg.category.turkishLabel,
                totalCount = agg.totalCount,
                sharePct = agg.sharePct,
                blunderCount = agg.blunderCount,
                mistakeCount = agg.mistakeCount,
                inaccuracyCount = agg.inaccuracyCount,
                avgCpLoss = agg.avgCpLoss,
                avgWinDropPct = agg.avgWinDropPct
            )
        }

        val scorecards = buildPhaseScorecards(playerInsights)
        val phaseRows = buildPhaseComparisonRows(savedMistakes, playerInsights, scorecards)
        val trendAndTilt = buildTrendAndTiltData(playerInsights)

        val toughestPhase = resolveToughestPhase(phaseRows)
        val topCategory = activeCategoryStats.firstOrNull()

        val kpiCards = buildKpiCards(
            lichessStats = lichessStats,
            playerInsights = playerInsights,
            totalMistakes = totalMistakes,
            blunderCount = blunderCount,
            mistakeCount = mistakeCount,
            inaccuracyCount = inaccuracyCount,
            toughestPhase = toughestPhase,
            topCategory = topCategory
        )

        val coachingNarrative = buildExecutiveCoachingNarrative(
            username = cleanUsername,
            totalAnalyzedGames = totalAnalyzedGames,
            totalMistakes = totalMistakes,
            blunderCount = blunderCount,
            avgAccuracy = lichessStats.avgAccuracy,
            topCategory = topCategory,
            toughestPhase = toughestPhase,
            scorecards = scorecards,
            trendAndTilt = trendAndTilt
        )

        val lowDataNotice = when {
            totalMistakes == 0 && totalAnalyzedGames == 0 ->
                "Henüz analiz edilmiş maç veya kaydedilmiş hata bulunmuyor. Maçlarını analiz ettikçe bu rapor kişisel grafikler ve gerçek tahta örnekleriyle otomatik olarak dolacaktır."
            totalMistakes == 0 ->
                "İncelenen $totalAnalyzedGames maçta kayıtlı hata eşiğine giren pozisyon bulunmadı; rapor genel karne ve referans rehberi olarak hazırlandı."
            else -> MistakeEducationCatalog.lowDataNoticeFor(totalAnalyzedGames)
        }

        val cover = CoverSummaryData(
            title = "Kişisel Satranç Hata Profili ve Gelişim Raporu",
            subtitle = "Lichess Maç Analizi • Evre Karneleri • Gerçek Pozisyon Koçluğu",
            username = cleanUsername,
            reportDateDisplay = reportDateDisplay,
            fileDateIso = fileDateIso,
            totalAnalyzedGames = totalAnalyzedGames,
            dateRangeDisplay = dateRangeDisplay,
            kpiCards = kpiCards,
            coachingNarrative = coachingNarrative,
            lowDataNotice = lowDataNotice
        )

        val prioritizedActive = activeCategoryStats.sortedWith(
            compareByDescending<CategoryAggregate> { it.priorityScore }
                .thenByDescending { it.totalCount }
        )
        val selectedForGuide = when (options.scope) {
            PdfReportScope.FULL_DETAILED -> prioritizedActive
            PdfReportScope.PRIORITY_ONLY -> prioritizedActive.take(PRIORITY_MAX_CATEGORIES)
        }

        val activeCategoryGuides = selectedForGuide.map { agg ->
            ensureActive()
            buildCategoryGuideSection(
                agg = agg,
                playerInsights = playerInsights,
                examplesPerCategory = options.sanitizedExamplesPerCategory,
                dateDisplayFmt = dateDisplayFmt
            )
        }

        val activeKeys = groupedByCategory.keys
        val cleanCategoriesRef = if (options.scope == PdfReportScope.FULL_DETAILED) {
            MistakeCategory.entries
                .filter { it !in activeKeys }
                .map { cat ->
                    val topic = MistakeEducationCatalog.forCategory(
                        category = cat,
                        totalCount = 0,
                        blunderCount = 0,
                        avgCpLoss = 0,
                        sharePct = 0
                    )
                    CleanCategoryRefData(
                        category = cat,
                        title = cat.turkishLabel,
                        groupLabel = cat.group.labelTr,
                        whatIsIt = topic.whatIsIt,
                        checkQuestion = cat.checkQuestion
                    )
                }
        } else {
            emptyList()
        }

        val studyPlan = buildStudyPlan(
            prioritizedActive = prioritizedActive,
            scorecards = scorecards,
            trendAndTilt = trendAndTilt
        )

        return MistakePdfReportData(
            options = options,
            cover = cover,
            charts = ChartsSectionData(
                categoryBars = categoryBars,
                severity = SeverityBreakdownData(
                    blunderCount = blunderCount,
                    mistakeCount = mistakeCount,
                    inaccuracyCount = inaccuracyCount,
                    missedOpportunityCount = missedOpportunityCount,
                    totalMistakes = totalMistakes
                ),
                phaseRows = phaseRows,
                trendAndTilt = trendAndTilt
            ),
            scorecards = scorecards,
            activeCategoryGuides = activeCategoryGuides,
            cleanCategoriesRef = cleanCategoriesRef,
            studyPlan = studyPlan
        )
    }

    private data class CategoryAggregate(
        val category: MistakeCategory,
        val records: List<SavedMistakeRecordEntity>,
        val totalCount: Int,
        val sharePct: Int,
        val blunderCount: Int,
        val mistakeCount: Int,
        val inaccuracyCount: Int,
        val avgCpLoss: Int,
        val avgWinDropPct: Float,
        val priorityScore: Double
    )

    private fun buildCategoryStats(
        category: MistakeCategory,
        records: List<SavedMistakeRecordEntity>,
        totalMistakes: Int
    ): CategoryAggregate {
        val total = records.size
        val blunders = records.count { it.quality.trim().uppercase(Locale.ROOT) == "BLUNDER" }
        val mistakes = records.count { it.quality.trim().uppercase(Locale.ROOT) == "MISTAKE" }
        val inaccuracies = records.count { it.quality.trim().uppercase(Locale.ROOT) == "INACCURACY" }
        val sharePct = if (totalMistakes > 0) ((total * 100f) / totalMistakes).roundToInt() else 0
        val avgCp = if (total > 0) (records.sumOf { abs(it.cpLoss) } / total) else 0
        val winDropRecords = records.filter { it.winDropPct.isFinite() && it.winDropPct > 0.01f }
        val avgWinDrop = if (winDropRecords.isNotEmpty()) {
            AnalysisAccuracyHelper.safeFiniteFloat(winDropRecords.map { it.winDropPct }.average().toFloat(), 0f)
        } else {
            AnalysisAccuracyHelper.safeFiniteFloat(AnalysisAccuracyHelper.estimateWinDropFromCpLoss(avgCp), 0f)
        }
        val priorityScore = blunders * 3.5 + mistakes * 2.0 + inaccuracies * 1.0 + avgWinDrop * 0.25
        return CategoryAggregate(
            category = category,
            records = records,
            totalCount = total,
            sharePct = sharePct,
            blunderCount = blunders,
            mistakeCount = mistakes,
            inaccuracyCount = inaccuracies,
            avgCpLoss = avgCp,
            avgWinDropPct = avgWinDrop,
            priorityScore = priorityScore
        )
    }

    private fun buildDateRangeText(
        savedMistakes: List<SavedMistakeRecordEntity>,
        lichessStats: LichessFullStatsReport,
        fmt: SimpleDateFormat
    ): String {
        val timestamps = buildList {
            savedMistakes.forEach { if (it.savedAt > 0L) add(it.savedAt) }
            lichessStats.eloSeriesBySpeed.values.flatten().forEach {
                if (it.dateMillis > 0L) add(it.dateMillis)
            }
        }
        if (timestamps.isEmpty()) return "Tarih aralığı verisi henüz yok"
        val minTs = timestamps.min()
        val maxTs = timestamps.max()
        val startStr = fmt.format(Date(minTs))
        val endStr = fmt.format(Date(maxTs))
        return if (startStr == endStr) startStr else "$startStr – $endStr"
    }

    private fun buildKpiCards(
        lichessStats: LichessFullStatsReport,
        playerInsights: PlayerInsightsReport,
        totalMistakes: Int,
        blunderCount: Int,
        mistakeCount: Int,
        inaccuracyCount: Int,
        toughestPhase: PhaseComparisonRow?,
        topCategory: CategoryAggregate?
    ): List<KpiCardData> {
        val accuracy = lichessStats.avgAccuracy
        val acpl = playerInsights.acplInsight.overallAcpl
        val accTone = when {
            accuracy == null -> ReportAccentTone.SLATE
            accuracy >= 82 -> ReportAccentTone.GREEN
            accuracy >= 70 -> ReportAccentTone.AMBER
            else -> ReportAccentTone.CRIMSON
        }
        val kpi1 = KpiCardData(
            title = "Genel Doğruluk",
            value = accuracy?.let { "%$it" } ?: "—",
            subtitle = acpl?.let { "Ort. ACPL: $it cp" } ?: "Analiz edilen Lichess maçları",
            tone = accTone
        )

        val kpi2 = KpiCardData(
            title = "Toplam Kayıtlı Hata",
            value = "$totalMistakes",
            subtitle = "$blunderCount ??  •  $mistakeCount ?  •  $inaccuracyCount ?!",
            tone = if (blunderCount >= mistakeCount && blunderCount > 0) ReportAccentTone.CRIMSON else ReportAccentTone.AMBER
        )

        val kpi3 = if (toughestPhase != null) {
            val scoreStr = toughestPhase.avgScorecardScore?.let { " • Karne $it/100" }.orEmpty()
            KpiCardData(
                title = "En Zorlu Oyun Evresi",
                value = toughestPhase.phaseLabel,
                subtitle = "${toughestPhase.mistakeCount} hata (${toughestPhase.blunderCount} ??)$scoreStr",
                tone = ReportAccentTone.AMBER
            )
        } else {
            KpiCardData(
                title = "En Zorlu Oyun Evresi",
                value = "Henüz yok",
                subtitle = "Evre dağılımı için maç analiz et",
                tone = ReportAccentTone.SLATE
            )
        }

        val kpi4 = if (topCategory != null) {
            KpiCardData(
                title = "En Sık Hata Kategorisi",
                value = topCategory.category.turkishLabel,
                subtitle = "${topCategory.totalCount} kez (%${topCategory.sharePct}) • Ort. -${topCategory.avgCpLoss} cp",
                tone = ReportAccentTone.CRIMSON
            )
        } else {
            KpiCardData(
                title = "En Sık Hata Kategorisi",
                value = "Temiz Profil",
                subtitle = "Tekrarlayan hata henüz kaydedilmedi",
                tone = ReportAccentTone.GREEN
            )
        }

        return listOf(kpi1, kpi2, kpi3, kpi4)
    }

    private fun buildExecutiveCoachingNarrative(
        username: String,
        totalAnalyzedGames: Int,
        totalMistakes: Int,
        blunderCount: Int,
        avgAccuracy: Int?,
        topCategory: CategoryAggregate?,
        toughestPhase: PhaseComparisonRow?,
        scorecards: PhaseScorecardsData,
        trendAndTilt: TrendAndTiltSummaryData
    ): String {
        if (totalMistakes == 0) {
            return buildString {
                append("$username için hazırlanan bu kişisel koçluk raporunda ")
                if (totalAnalyzedGames > 0) {
                    append("$totalAnalyzedGames analiz edilmiş Lichess maçı incelendi ve kayıt eşiğine giren tekrarlı hata tespit edilmedi. ")
                } else {
                    append("henüz analiz edilmiş maç kaydı bulunmuyor. ")
                }
                append("Maçlarını uygulamada toplu analiz ettiğinde, tüm hata kategorilerin, 3'lü evre karnelerin ve kendi maçlarından gerçek satranç tahtası örneklerin otomatik olarak bu raporda birleşir. ")
                append("Aşağıdaki referans rehberi ve maç öncesi kontrol listesi, yüksek doğruluk disiplinini korumak için doğrudan başlangıç çerçeven olarak hazırlanmıştır.")
            }
        }

        val allScored = (scorecards.openingItems + scorecards.middlegameItems + scorecards.endgameItems)
            .filter { it.score != null }
        val strongestSub = allScored.maxByOrNull { it.score ?: 0 }
        val weakestSub = allScored.minByOrNull { it.score ?: 100 }

        return buildString {
            append("$username adına analiz edilen $totalAnalyzedGames Lichess maçından elde edilen $totalMistakes hata kaydı incelendiğinde")
            if (avgAccuracy != null) {
                append(" genel doğruluk seviyen %$avgAccuracy bandında")
                append(
                    when {
                        avgAccuracy >= 82 -> " (oldukça sağlam bir temel) görünüyor."
                        avgAccuracy >= 72 -> " (gelişime açık istikrarlı bir düzey) görünüyor."
                        else -> " ve özellikle büyük hataları azaltarak hızlı puan kazanabileceğin görülüyor."
                    }
                )
            } else {
                append(" oyunundaki temel tekrar örüntüleri net biçimde ortaya çıkıyor.")
            }

            if (topCategory != null) {
                append(" Puan kaybının en büyük kaynağı %${topCategory.sharePct} pay ve ${topCategory.totalCount} kayıtla \"${topCategory.category.turkishLabel}\" kategorisidir")
                if (blunderCount > 0) {
                    val blunderShare = ((blunderCount * 100f) / totalMistakes).roundToInt()
                    append("; toplam hatalarının %$blunderShare'ini büyük hatalar (??) oluşturuyor.")
                } else {
                    append(".")
                }
            }

            if (toughestPhase != null) {
                append(" Evre bazında en yoğun hata birikimi ${toughestPhase.phaseLabel} bölümünde (${toughestPhase.mistakeCount} hata) gözleniyor.")
            }

            if (strongestSub != null && strongestSub.score != null && strongestSub.score >= 70) {
                append(" Güçlü yönün ${strongestSub.phaseLabel} karnesindeki \"${strongestSub.title}\" (${strongestSub.score}/100) başlığı olarak öne çıkıyor.")
            }

            if (weakestSub != null && weakestSub.score != null && weakestSub.title != strongestSub?.title) {
                append(" En hızlı Elo getirisini sağlayacak öncelikli çalışma alanın ise \"${weakestSub.title}\" (${weakestSub.score}/100) konusu.")
            }

            if (trendAndTilt.hasData && trendAndTilt.dominoGamesChecked >= 2 && trendAndTilt.dominoRatePct >= 30) {
                append(" Ayrıca ilk büyük hatadan sonraki 4 hamlede ikinci hata oranı %${trendAndTilt.dominoRatePct} olduğundan, kritik bir hata sonrası 10 saniye durup nefes almak skoru doğrudan koruyacaktır.")
            } else if (trendAndTilt.hasData && trendAndTilt.improvingCategories.isNotEmpty()) {
                val imp = trendAndTilt.improvingCategories.first()
                append(" Pozitif sinyal: Son 20 maçta \"${imp.labelTr}\" alanında belirgin bir iyileşme (${imp.badgeText}) yakaladın.")
            }
        }
    }

    private fun buildPhaseScorecards(playerInsights: PlayerInsightsReport): PhaseScorecardsData {
        val subTrends = playerInsights.patternClusters.phaseSubTypeTrends20v50

        val openingItems = playerInsights.openingSubTypes.map { stat ->
            val trend = subTrends[stat.key]
            val topic = MistakeEducationCatalog.forOpeningSubType(stat, trend)
            PhaseSubTypeCardData(
                phaseLabel = "Açılış",
                title = stat.labelTr,
                score = stat.score,
                sampleInfo = if (stat.score == null) "Henüz yeterli veri yok" else "${stat.gamesEvaluated} maç • ${stat.mistakeCount} hata • ort. -${stat.avgCpLoss} cp",
                descriptionTr = topic.whatIsIt,
                adviceTr = stat.adviceTr,
                trendNote = trend?.takeIf { it.hasTrend && it.labelTr.isNotBlank() }?.labelTr,
                insufficientData = stat.score == null
            )
        }

        val middlegameItems = playerInsights.middlegameSubTypes.map { stat ->
            val trend = subTrends[stat.key]
            val topic = MistakeEducationCatalog.forMiddlegameSubType(stat, trend)
            PhaseSubTypeCardData(
                phaseLabel = "Oyun Ortası",
                title = stat.labelTr,
                score = stat.score,
                sampleInfo = if (stat.score == null) "Henüz yeterli veri yok" else "${stat.gamesEvaluated} maç • ${stat.mistakeCount} hata • ort. -${stat.avgCpLoss} cp",
                descriptionTr = topic.whatIsIt,
                adviceTr = stat.adviceTr,
                trendNote = trend?.takeIf { it.hasTrend && it.labelTr.isNotBlank() }?.labelTr,
                insufficientData = stat.score == null
            )
        }

        val endgameItems = playerInsights.endgameSubTypes.map { stat ->
            val trend = subTrends[stat.subTypeLabel]
            val topic = MistakeEducationCatalog.forEndgameSubType(stat, trend)
            val sampleInfo = when {
                stat.score == null -> "Henüz yeterli veri yok"
                stat.subTypeLabel.contains("Kazanca Çevirme", ignoreCase = true) ->
                    "${stat.gamesOrMistakes} üstün konum • ${stat.blunderCount} kaçırılan"
                else ->
                    "${stat.gamesOrMistakes} kayıt • ${stat.blunderCount} ?? • ort. -${stat.avgCpLoss} cp"
            }
            PhaseSubTypeCardData(
                phaseLabel = "Oyun Sonu",
                title = stat.subTypeLabel,
                score = stat.score,
                sampleInfo = sampleInfo,
                descriptionTr = topic.whatIsIt,
                adviceTr = topic.howToImprove,
                trendNote = trend?.takeIf { it.hasTrend && it.labelTr.isNotBlank() }?.labelTr,
                insufficientData = stat.score == null
            )
        }

        val weakestThree = (openingItems + middlegameItems + endgameItems)
            .filter { it.score != null }
            .sortedBy { it.score ?: 100 }
            .take(3)
            .mapIndexed { idx, item ->
                WeakestTopicCallout(
                    rank = idx + 1,
                    phaseLabel = item.phaseLabel,
                    title = item.title,
                    score = item.score ?: 0,
                    actionHint = item.adviceTr
                )
            }

        return PhaseScorecardsData(
            openingItems = openingItems,
            middlegameItems = middlegameItems,
            endgameItems = endgameItems,
            weakestThreeTopics = weakestThree
        )
    }

    private fun buildPhaseComparisonRows(
        savedMistakes: List<SavedMistakeRecordEntity>,
        playerInsights: PlayerInsightsReport,
        scorecards: PhaseScorecardsData
    ): List<PhaseComparisonRow> {
        val phaseMap = playerInsights.phaseMistakes.associateBy { normalizePhaseLabel(it.phaseLabel) }

        fun avgScore(items: List<PhaseSubTypeCardData>): Int? {
            val valid = items.mapNotNull { it.score }
            return if (valid.isNotEmpty()) valid.average().roundToInt() else null
        }

        fun buildRow(canonicalLabel: String, items: List<PhaseSubTypeCardData>): PhaseComparisonRow {
            val fromInsight = phaseMap[canonicalLabel]
            if (fromInsight != null) {
                return PhaseComparisonRow(
                    phaseLabel = canonicalLabel,
                    mistakeCount = fromInsight.totalCount,
                    blunderCount = fromInsight.blunderCount,
                    avgCpLoss = fromInsight.avgCpLoss,
                    avgScorecardScore = avgScore(items)
                )
            }
            val matching = savedMistakes.filter { normalizePhaseLabel(it.phase) == canonicalLabel }
            val blunders = matching.count { it.quality.trim().uppercase(Locale.ROOT) == "BLUNDER" }
            val avgCp = if (matching.isNotEmpty()) matching.sumOf { abs(it.cpLoss) } / matching.size else 0
            return PhaseComparisonRow(
                phaseLabel = canonicalLabel,
                mistakeCount = matching.size,
                blunderCount = blunders,
                avgCpLoss = avgCp,
                avgScorecardScore = avgScore(items)
            )
        }

        return listOf(
            buildRow("Açılış", scorecards.openingItems),
            buildRow("Oyun Ortası", scorecards.middlegameItems),
            buildRow("Oyun Sonu", scorecards.endgameItems)
        )
    }

    private fun resolveToughestPhase(rows: List<PhaseComparisonRow>): PhaseComparisonRow? {
        val withMistakes = rows.filter { it.mistakeCount > 0 }
        if (withMistakes.isNotEmpty()) {
            return withMistakes.maxWithOrNull(
                compareBy<PhaseComparisonRow> { it.mistakeCount }
                    .thenBy { it.blunderCount }
                    .thenBy { -(it.avgScorecardScore ?: 100) }
            )
        }
        val withScores = rows.filter { it.avgScorecardScore != null }
        return withScores.minByOrNull { it.avgScorecardScore ?: 100 }
    }

    private fun buildTrendAndTiltData(playerInsights: PlayerInsightsReport): TrendAndTiltSummaryData {
        val clusters = playerInsights.patternClusters
        val trendBadges = clusters.categoryTrends20v50.entries
            .filter { it.value.hasTrend }
            .map { (catKey, badge) ->
                val cat = MistakeCategory.fromKey(catKey)
                TrendCategoryDelta(
                    labelTr = cat.turkishLabel,
                    changePct = badge.changePct,
                    direction = badge.direction,
                    badgeText = badge.labelTr.ifBlank {
                        val sign = if (badge.changePct > 0) "+" else ""
                        "$sign%${badge.changePct}"
                    }
                )
            }

        val improving = trendBadges
            .filter { it.direction == TrendDirection.IMPROVING }
            .sortedBy { it.changePct }
            .take(4)
        val worsening = trendBadges
            .filter { it.direction == TrendDirection.WORSENING }
            .sortedByDescending { it.changePct }
            .take(4)

        val domino = playerInsights.dominoTilt
        val tilt = playerInsights.tiltInsight
        val trend = playerInsights.trendInsight

        val hasTrendData = improving.isNotEmpty() || worsening.isNotEmpty() ||
            (trend.recentPeriodGames > 0 && trend.olderPeriodGames > 0 && trend.verdictTr.isNotBlank())
        val hasClockOrTilt = domino.totalClockTaggedMistakes > 0 ||
            domino.gamesWithFirstMajorError >= 2 ||
            (tilt.afterLossStreakGames > 0 && tilt.verdictTr.isNotBlank())

        val tiltSummary = buildString {
            if (domino.summarySentenceTr.isNotBlank()) {
                append(domino.summarySentenceTr)
            }
            if (tilt.verdictTr.isNotBlank()) {
                if (isNotEmpty()) append(" ")
                append(tilt.verdictTr)
            }
        }

        return TrendAndTiltSummaryData(
            hasData = hasTrendData || hasClockOrTilt,
            recentWindowGames = clusters.recentWindowGames.takeIf { it > 0 } ?: trend.recentPeriodGames,
            previousWindowGames = clusters.previousWindowGames.takeIf { it > 0 } ?: trend.olderPeriodGames,
            improvingCategories = improving,
            worseningCategories = worsening,
            trendVerdictTr = trend.verdictTr,
            impulsePct = domino.globalImpulsePct,
            calculationPct = domino.globalCalculationPct,
            timeTroublePct = domino.globalTimeTroublePct,
            totalClockTaggedMistakes = domino.totalClockTaggedMistakes,
            dominoRatePct = domino.dominoRatePct,
            dominoGamesChecked = domino.gamesWithFirstMajorError,
            tiltSummaryTr = tiltSummary
        )
    }

    private fun buildCategoryGuideSection(
        agg: CategoryAggregate,
        playerInsights: PlayerInsightsReport,
        examplesPerCategory: Int,
        dateDisplayFmt: SimpleDateFormat
    ): CategoryGuideSection {
        val cat = agg.category
        val psych = playerInsights.dominoTilt.byCategory[cat.key]
        val trend = playerInsights.patternClusters.categoryTrends20v50[cat.key]
        val mastered = playerInsights.masteredRevengeByCategory[cat.key] ?: 0

        val topic = MistakeEducationCatalog.forCategory(
            category = cat,
            totalCount = agg.totalCount,
            blunderCount = agg.blunderCount,
            avgCpLoss = agg.avgCpLoss,
            sharePct = agg.sharePct,
            psychologySummary = psych,
            dominoTilt = playerInsights.dominoTilt,
            trendBadge = trend,
            masteredRevengeCount = mastered
        )

        val primaryPhase = agg.records
            .groupingBy { normalizePhaseLabel(it.phase) }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key ?: defaultPhaseForGroup(cat.group)

        val whiteCount = agg.records.count { it.moverColor.trim().uppercase(Locale.ROOT) == "WHITE" }
        val blackCount = agg.records.count { it.moverColor.trim().uppercase(Locale.ROOT) == "BLACK" }
        val avgMoveNum = if (agg.records.isNotEmpty()) {
            agg.records.map { ((it.ply + 1) / 2).coerceAtLeast(1) }.average().roundToInt()
        } else 0

        val (severityTag, severityTone) = when {
            agg.blunderCount >= 2 || agg.sharePct >= 18 || agg.avgWinDropPct >= 22f ->
                "Kritik Öncelik" to ReportAccentTone.CRIMSON
            agg.totalCount >= 2 || agg.blunderCount >= 1 || agg.avgCpLoss >= 180 ->
                "Orta Öncelik" to ReportAccentTone.AMBER
            else ->
                "İzleme Alanı" to ReportAccentTone.SLATE
        }

        val whyEnriched = buildString {
            append(topic.whyInYourGames)
            if (agg.records.isNotEmpty()) {
                append("\n• Evre & Renk Dağılımı: En sık $primaryPhase evresinde (ort. $avgMoveNum. hamle civarı); ")
                append("Beyaz ile $whiteCount, Siyah ile $blackCount kez görüldü.")
            }
        }

        val examples = selectCategoryExamples(
            category = cat,
            records = agg.records,
            maxCount = examplesPerCategory,
            dateDisplayFmt = dateDisplayFmt
        )

        val improveSteps = MistakeEducationCatalog.concreteImproveSteps(
            category = cat,
            primaryPhase = primaryPhase,
            psychologyInsight = psych?.insightSentenceTr
        )

        return CategoryGuideSection(
            category = cat,
            title = cat.turkishLabel,
            groupLabel = cat.group.labelTr,
            totalCount = agg.totalCount,
            sharePct = agg.sharePct,
            blunderCount = agg.blunderCount,
            mistakeCount = agg.mistakeCount,
            inaccuracyCount = agg.inaccuracyCount,
            avgCpLoss = agg.avgCpLoss,
            avgWinDropPct = agg.avgWinDropPct,
            primaryPhaseLabel = primaryPhase,
            severityTag = severityTag,
            severityTone = severityTone,
            masteredRevengeCount = mastered,
            whatIsIt = topic.whatIsIt,
            whyInYourGames = whyEnriched,
            examples = examples,
            howToImproveSteps = improveSteps,
            checkQuestion = cat.checkQuestion
        )
    }

    private fun selectCategoryExamples(
        category: MistakeCategory,
        records: List<SavedMistakeRecordEntity>,
        maxCount: Int,
        dateDisplayFmt: SimpleDateFormat
    ): List<CategoryExampleBoardData> {
        val ranked = records
            .filter { it.fenBefore.isNotBlank() }
            .sortedWith(
                compareByDescending<SavedMistakeRecordEntity> { it.bestMoveUci.length >= 4 }
                    .thenByDescending { it.quality.trim().uppercase(Locale.ROOT) == "BLUNDER" }
                    .thenByDescending { AnalysisAccuracyHelper.safeFiniteFloat(it.winDropPct, 0f) }
                    .thenByDescending { abs(it.cpLoss) }
            )
        if (ranked.isEmpty()) return emptyList()

        val picked = ArrayList<SavedMistakeRecordEntity>(maxCount)
        val usedGameIds = HashSet<String>()
        for (rec in ranked) {
            if (picked.size >= maxCount) break
            if (rec.gameId.isBlank() || usedGameIds.add(rec.gameId)) {
                picked.add(rec)
            }
        }
        if (picked.size < maxCount) {
            for (rec in ranked) {
                if (picked.size >= maxCount) break
                if (rec !in picked) picked.add(rec)
            }
        }

        return picked.mapNotNull { rec ->
            runCatching { buildExampleBoardData(category, rec, dateDisplayFmt) }.getOrNull()
        }
    }

    private fun buildExampleBoardData(
        category: MistakeCategory,
        rec: SavedMistakeRecordEntity,
        dateDisplayFmt: SimpleDateFormat
    ): CategoryExampleBoardData {
        val boardBefore = runCatching { ChessRulesEngine.parseFen(rec.fenBefore) }.getOrNull()
        val moverColor = when (rec.moverColor.trim().uppercase(Locale.ROOT)) {
            "BLACK" -> PieceColor.BLACK
            "WHITE" -> PieceColor.WHITE
            else -> boardBefore?.sideToMove ?: PieceColor.WHITE
        }

        val playedMove = if (boardBefore != null && rec.moveSan.isNotBlank()) {
            runCatching { ChessRulesEngine.parseSan(boardBefore, rec.moveSan) }.getOrNull()
                ?: ChessMove.fromUci(rec.moveSan)
        } else {
            null
        }
        val bestMove = ChessMove.fromUci(rec.bestMoveUci)
            ?: if (boardBefore != null && rec.bestMoveSan.isNotBlank()) {
                runCatching { ChessRulesEngine.parseSan(boardBefore, rec.bestMoveSan) }.getOrNull()
            } else {
                null
            }

        val resolvedBestSan = rec.bestMoveSan.ifBlank {
            if (boardBefore != null && bestMove != null) {
                runCatching { ChessRulesEngine.toSan(boardBefore, bestMove) }.getOrDefault(rec.bestMoveUci)
            } else {
                rec.bestMoveUci.ifBlank { "—" }
            }
        }

        val pvPreviewSan = formatShortPvSan(boardBefore, rec.refutationPvUci, bestMove)
        val moveNumber = ((rec.ply + 1) / 2).coerceAtLeast(1)
        val phaseLabel = normalizePhaseLabel(rec.phase)
        val qualityLabel = when (rec.quality.uppercase(Locale.ROOT)) {
            "BLUNDER" -> "Büyük Hata (??)"
            "MISTAKE" -> "Hata (?)"
            "INACCURACY" -> "Hafif Hata (?!)"
            else -> "Hata"
        }
        val dateDisplay = if (rec.savedAt > 0L) dateDisplayFmt.format(Date(rec.savedAt)) else "Tarih yok"
        val effectiveWinDrop = if (rec.winDropPct > 0.01f) {
            rec.winDropPct
        } else {
            AnalysisAccuracyHelper.estimateWinDropFromCpLoss(abs(rec.cpLoss))
        }

        val explanation = buildExampleExplanation(
            category = category,
            rec = rec,
            moveNumber = moveNumber,
            moverColor = moverColor,
            bestSan = resolvedBestSan,
            pvSan = pvPreviewSan,
            effectiveWinDrop = effectiveWinDrop
        )

        return CategoryExampleBoardData(
            gameId = rec.gameId,
            opponentName = rec.opponentName.ifBlank { "Lichess Rakibi" },
            dateDisplay = dateDisplay,
            moverColor = moverColor,
            moveNumber = moveNumber,
            phaseLabel = phaseLabel,
            openingName = rec.openingName.ifBlank { "Açılış bilgisi yok" },
            qualityLabel = qualityLabel,
            fenBefore = rec.fenBefore,
            playedSan = rec.moveSan.ifBlank { "—" },
            bestMoveSan = resolvedBestSan,
            pvPreviewSan = pvPreviewSan,
            playedFrom = playedMove?.from,
            playedTo = playedMove?.to,
            bestFrom = bestMove?.from,
            bestTo = bestMove?.to,
            cpLoss = abs(rec.cpLoss),
            winDropPct = effectiveWinDrop,
            explanationTr = explanation
        )
    }

    private fun formatShortPvSan(
        boardBefore: com.example.core.chess.BoardState?,
        refutationPvUci: String,
        bestMove: ChessMove?
    ): String {
        val startBoard = boardBefore ?: return ""
        val tokens = refutationPvUci.trim().split(WHITESPACE_REGEX).filter { it.length >= 4 }
        val uciList = if (tokens.isNotEmpty()) tokens.take(4) else listOfNotNull(bestMove?.toUci())
        if (uciList.isEmpty()) return ""

        var current = startBoard
        val sanMoves = ArrayList<String>(uciList.size)
        for (uci in uciList) {
            val move = ChessMove.fromUci(uci) ?: break
            val san = runCatching { ChessRulesEngine.toSan(current, move) }.getOrNull() ?: break
            val next = runCatching { ChessRulesEngine.applyMove(current, move) }.getOrNull() ?: break
            sanMoves.add(san)
            current = next
        }
        return sanMoves.joinToString(" ")
    }

    private fun buildExampleExplanation(
        category: MistakeCategory,
        rec: SavedMistakeRecordEntity,
        moveNumber: Int,
        moverColor: PieceColor,
        bestSan: String,
        pvSan: String,
        effectiveWinDrop: Float
    ): String {
        val movePrefix = if (moverColor == PieceColor.WHITE) "$moveNumber." else "$moveNumber..."
        val dropStr = if (effectiveWinDrop >= 1f) {
            "kazanma olasılığında yaklaşık %${effectiveWinDrop.roundToInt()} düşüşe (-${abs(rec.cpLoss)} cp)"
        } else {
            "yaklaşık -${abs(rec.cpLoss)} cp puan kaybına"
        }

        return buildString {
            append("$movePrefix${rec.moveSan} hamlesi $dropStr yol açtı. ")
            if (rec.detailReason.isNotBlank()) {
                val cleanDetail = rec.detailReason.trim().removeSuffix(".")
                append("$cleanDetail. ")
            }
            if (bestSan.isNotBlank() && bestSan != "—") {
                append("Doğru fikir $movePrefix$bestSan oynayarak konumu sağlam tutmak")
                if (pvSan.isNotBlank() && pvSan != bestSan) {
                    append(" (devam yolu: $pvSan)")
                }
                append(" olmalıydı. ")
            }
            val psychTag = MistakePsychologyTag.fromKey(rec.psychologyTag)
            if (psychTag != MistakePsychologyTag.NORMAL) {
                append("Saat bağlamı: ${psychTag.labelTr}. ")
            }
            append(category.shortAdvice)
        }.trim()
    }

    private fun buildStudyPlan(
        prioritizedActive: List<CategoryAggregate>,
        scorecards: PhaseScorecardsData,
        trendAndTilt: TrendAndTiltSummaryData
    ): StudyPlanSectionData {
        val top1 = prioritizedActive.getOrNull(0)
        val top2 = prioritizedActive.getOrNull(1)
        val weakestSub = scorecards.weakestThreeTopics.firstOrNull()

        val weeklySteps = listOf(
            WeeklyStudyStep(
                stepNumber = 1,
                title = top1?.let { "1. Öncelik: ${it.category.turkishLabel}" } ?: "1. Öncelik: Temel Taktik Tarama",
                description = top1?.let {
                    "${it.category.quickDrill} Bu kategorideki kendi maç pozisyonlarını Hata Tekrarı (SRS) bölümünde ipuçsuz tekrar çöz."
                } ?: "Günde 10 dakika boşta taş ve 1–2 hamlede mat bulmacalarıyla taktik keskinliğini koru.",
                cadenceLabel = "Haftada 4 gün • 15 dk"
            ),
            WeeklyStudyStep(
                stepNumber = 2,
                title = weakestSub?.let { "2. Evre Odağı: ${it.phaseLabel} — ${it.title}" } ?: "2. Evre Odağı: Açılış ve Oyun Sonu Dengesi",
                description = weakestSub?.let {
                    "Güncel skorun ${it.score}/100. ${it.actionHint}"
                } ?: "En sık oynadığın 2 açılışın ilk 8 hamlesini ve temel kale/piyon oyun sonlarını gözden geçir.",
                cadenceLabel = "Haftada 3 gün • 15 dk"
            ),
            WeeklyStudyStep(
                stepNumber = 3,
                title = top2?.let { "3. İkincil Zayıflık: ${it.category.turkishLabel}" } ?: "3. Maç Sonrası Hızlı Öz-Analiz",
                description = top2?.let {
                    "${it.category.shortAdvice} Maç sonrasında bu başlıkta çıkan ilk 2 hatanı tahta üstünde en iyi devam yoluyla karşılaştır."
                } ?: "Her 3 Lichess maçından sonra motor analizini çalıştırıp yalnızca en büyük 2 hatanın nedenini not et.",
                cadenceLabel = "Haftada 2 gün • 20 dk"
            ),
            WeeklyStudyStep(
                stepNumber = 4,
                title = if (trendAndTilt.dominoGamesChecked >= 2 && trendAndTilt.dominoRatePct >= 25) {
                    "4. Psikoloji & Domino-Tilt Freni"
                } else {
                    "4. Haftalık Hata Tekrarı ve Kontrol"
                },
                description = if (trendAndTilt.dominoGamesChecked >= 2 && trendAndTilt.dominoRatePct >= 25) {
                    "Büyük bir hata yaptıktan sonra üst üste ikinci hata oranın %${trendAndTilt.dominoRatePct}. Hata sonrası 10 saniye durma kuralını uygula ve arka arkaya 2 kayıptan sonra kısa mola ver."
                } else {
                    "Hafta sonunda 5 maçını toplu analiz et, yeni hata profili PDF raporunu çıkarıp en zayıf kategorideki düşüşü takip et."
                },
                cadenceLabel = "Haftada 1 gün • 20 dk"
            )
        )

        val goldenRules = if (prioritizedActive.isNotEmpty()) {
            prioritizedActive.take(3).mapIndexed { idx, agg ->
                GoldenPreGameRule(
                    ruleNumber = idx + 1,
                    headline = agg.category.turkishLabel,
                    checkQuestion = agg.category.checkQuestion,
                    reminder = agg.category.shortAdvice
                )
            } + List((3 - prioritizedActive.size).coerceAtLeast(0)) { extraIdx ->
                defaultGoldenRule(prioritizedActive.size + extraIdx + 1)
            }
        } else {
            listOf(defaultGoldenRule(1), defaultGoldenRule(2), defaultGoldenRule(3))
        }

        val glossary = listOf(
            GlossaryItem(
                term = "Blunder (??) — Büyük Hata",
                definition = "Oyunun sonucunu doğrudan değiştiren, yüksek kazanma olasılığı düşüşüne (Lichess eşiği: ≥%${AnalysisAccuracyHelper.BLUNDER_WIN_DROP_PCT.toInt()} win drop veya büyük materyal/mat kaybı) yol açan kritik hatadır."
            ),
            GlossaryItem(
                term = "Mistake (?) — Hata",
                definition = "Konumsal veya taktik üstünlüğü belirgin biçimde zedeleyen (Lichess eşiği: %${AnalysisAccuracyHelper.MISTAKE_WIN_DROP_PCT.toInt()}–%${AnalysisAccuracyHelper.BLUNDER_WIN_DROP_PCT.toInt()} arası kazanma olasılığı düşüşü) ciddi sapmadır."
            ),
            GlossaryItem(
                term = "Inaccuracy (?!) — Hafif Hata",
                definition = "Oyunu anında kaybetmeyen ancak daha aktif motor devam yolunun kaçırıldığı (Lichess eşiği: %${AnalysisAccuracyHelper.INACCURACY_WIN_DROP_PCT.toInt()}–%${AnalysisAccuracyHelper.MISTAKE_WIN_DROP_PCT.toInt()} kazanma olasılığı düşüşü) küçük hatadır."
            ),
            GlossaryItem(
                term = "Kazanma Olasılığı Kaybı (%Win Drop)",
                definition = "Lichess formülüne göre hamle öncesi ve sonrası kazanma ihtimalin arasındaki yüzdesel farktır. Eşit konumda yapılan bir hata, +8 öndeyken yapılan aynı cp kaybından çok daha kritik sayılır."
            ),
            GlossaryItem(
                term = "ACPL (Ortalama Santipiyon Kaybı)",
                definition = "Her hamlede en iyi motor hamlesine kıyasla ortalama kaç santipiyon (100 cp = 1 piyon) kaybedildiğini gösterir. Düşük ACPL daha keskin oyunu ifade eder."
            )
        )

        return StudyPlanSectionData(
            weeklySteps = weeklySteps,
            goldenRules = goldenRules,
            glossary = glossary
        )
    }

    private fun defaultGoldenRule(number: Int): GoldenPreGameRule = when (number) {
        1 -> GoldenPreGameRule(
            ruleNumber = 1,
            headline = "Rakibin Tehdit Taraması",
            checkQuestion = "Bunu oynarsam rakip şah çekebilir, boşta taş alabilir veya çatal atabilir mi?",
            reminder = "Her hamleden önce rakibin son hamlesinin açtığı yeni tehditleri 3 saniye tara."
        )
        2 -> GoldenPreGameRule(
            ruleNumber = 2,
            headline = "Şah Güvenliği & Gelişim",
            checkQuestion = "Şahım güvenli mi ve tüm hafif taşlarım oyuna girdi mi?",
            reminder = "Merkez açılmadan erken rok at ve kenar hamleleriyle tempo kaybetme."
        )
        else -> GoldenPreGameRule(
            ruleNumber = 3,
            headline = "Refleks Freni",
            checkQuestion = "Otomatik geri almadan önce daha güçlü bir ara hamle veya sakin savunma var mı?",
            reminder = "Kritik pozisyonlarda ilk refleks hamlesini oynamadan önce en az 1 aday hamle daha kıyasla."
        )
    }

    private fun normalizePhaseLabel(raw: String): String {
        val lower = raw.trim().lowercase(TURKISH_LOCALE)
        return when {
            lower.contains("açılış") || lower.contains("acilis") || lower.contains("opening") -> "Açılış"
            lower.contains("son") || lower.contains("endgame") -> "Oyun Sonu"
            else -> "Oyun Ortası"
        }
    }

    private fun defaultPhaseForGroup(group: MistakeCategoryGroup): String = when (group) {
        MistakeCategoryGroup.OPENING -> "Açılış"
        MistakeCategoryGroup.ENDGAME -> "Oyun Sonu"
        else -> "Oyun Ortası"
    }
}
