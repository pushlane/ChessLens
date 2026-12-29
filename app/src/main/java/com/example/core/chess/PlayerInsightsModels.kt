package com.example.core.chess

import androidx.compose.runtime.Immutable
import com.example.data.local.SavedMistakeRecordEntity
import java.util.Locale
import kotlin.math.roundToInt

/**
 * #10: Cognitive root-cause self-reflection tags ("Neden Oynadım?").
 */
enum class CognitiveMistakeTag(
    val key: String,
    val labelTr: String,
    val shortHint: String
) {
    MISSED_THREAT("MISSED_THREAT", "Rakip Tehdidini Görmedim", "Hamle yapmadan önce rakibin şah, alış ve tehditlerine bak."),
    STOPPED_CALCULATING("STOPPED_CALCULATING", "Hesabı Yarım Bıraktım", "Varyantı bir hamle daha derin hesapla; rakibin ara hamlesini kontrol et."),
    RUSHED("RUSHED", "Acele Ettim", "Kritik anlarda refleksle oynama; 5 saniye durup tüm tahtayı tara."),
    WRONG_PLAN("WRONG_PLAN", "Yanlış Plan Kurdum", "Konumun ihtiyacına (şah güvenliği, zayıf kare, aktif taş) odaklan."),
    TUNNEL_VISION("TUNNEL_VISION", "Tünel Görüşü", "Tek kanada odaklanıp tahtanın diğer tarafındaki tehlikeyi atlama.");

    companion object {
        private val KEY_MAP: Map<String, CognitiveMistakeTag> = buildMap(8) {
            for (tag in CognitiveMistakeTag.entries) {
                put(tag.key, tag)
                put(tag.key.lowercase(Locale.ROOT), tag)
            }
        }

        fun fromKey(key: String?): CognitiveMistakeTag? {
            if (key.isNullOrBlank()) return null
            return KEY_MAP[key] ?: KEY_MAP[key.lowercase(Locale.ROOT)]
        }
    }
}

/**
 * Spaced Repetition (Anki-style) schedule intervals in days per mastery stage.
 * Stage 0 = New (immediate), 1 = 1 day, 2 = 3 days, 3 = 7 days, 4 = 14 days (Mastered).
 */
object SpacedRepetitionSchedule {
    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private val INTERVAL_DAYS = intArrayOf(0, 1, 3, 7, 14)

    fun nextSchedule(currentStage: Int, solved: Boolean, nowMs: Long = System.currentTimeMillis()): Pair<Int, Long> {
        return if (solved) {
            val nextStage = (currentStage + 1).coerceAtMost(INTERVAL_DAYS.lastIndex)
            val days = INTERVAL_DAYS[nextStage]
            nextStage to (nowMs + days * DAY_MS)
        } else {
            // Wrong attempt resets to Stage 1 (review again tomorrow, or right away if stage 0)
            val nextStage = 1
            nextStage to (nowMs + 12L * 60L * 60L * 1000L) // 12 hours
        }
    }

    fun stageLabel(stage: Int): String = when {
        stage <= 0 -> "Yeni"
        stage == 1 -> "1 gün"
        stage == 2 -> "3 gün"
        stage == 3 -> "7 gün"
        else -> "Ustalaşıldı (14g)"
    }
}

@Immutable
data class SpacedRepetitionSummary(
    val dueMistakes: List<SavedMistakeRecordEntity> = emptyList(),
    val criticalDueCount: Int = 0,
    val masteredCount: Int = 0,
    val learningCount: Int = 0,
    val totalPlayableCount: Int = 0,
    val nextDueAtMillis: Long? = null
)

@Immutable
data class AdvantageMetrics(
    val winningOpportunities: Int = 0,
    val winningConverted: Int = 0,
    val capitalizationPct: Int? = null,
    val losingPositions: Int = 0,
    val losingSaved: Int = 0,
    val resourcefulnessPct: Int? = null,
    val analyzedGamesChecked: Int = 0
)

@Immutable
data class OpeningRepertoireRow(
    val eco: String,
    val openingName: String,
    val color: PieceColor,
    val gamesPlayed: Int,
    val wins: Int,
    val draws: Int,
    val losses: Int,
    val avgAccuracy: Int?,
    val avgFirstDropMove: Int?,
    val mistakeCount: Int
) {
    val winPct: Int get() = if (gamesPlayed > 0) ((wins * 100f) / gamesPlayed).roundToInt() else 0
    val scorePct: Int get() = if (gamesPlayed > 0) (((wins + draws * 0.5f) * 100f) / gamesPlayed).roundToInt() else 0
}

@Immutable
data class PieceMistakeStat(
    val pieceNameTr: String,
    val pieceSymbol: String,
    val totalCount: Int,
    val blunderCount: Int,
    val avgCpLoss: Int
)

@Immutable
data class PhaseMistakeStat(
    val phaseLabel: String,
    val totalCount: Int,
    val blunderCount: Int,
    val mistakeCount: Int,
    val inaccuracyCount: Int,
    val avgCpLoss: Int
)

@Immutable
data class WeeklyFocusMission(
    val category: MistakeCategory,
    val occurrences: Int,
    val recommendedLichessThemeKey: String,
    val recommendedLichessThemeLabel: String,
    val missionTitle: String,
    val actionNote: String,
    val matchingMistakeIds: List<String>
)

@Immutable
data class TiltInsight(
    val normalGames: Int = 0,
    val normalWinPct: Int = 0,
    val normalAvgAccuracy: Int? = null,
    val normalBlundersPerGame: Float = 0f,
    val afterLossStreakGames: Int = 0,
    val afterStreakWinPct: Int = 0,
    val afterStreakAvgAccuracy: Int? = null,
    val afterStreakBlundersPerGame: Float = 0f,
    val longestLossStreak: Int = 0,
    val verdictTr: String = ""
)

@Immutable
data class OpeningSubTypeStat(
    val key: String,
    val labelTr: String,
    val score: Int?,
    val gamesEvaluated: Int,
    val mistakeCount: Int,
    val avgCpLoss: Int,
    val adviceTr: String,
    val isLowSample: Boolean = mistakeCount < MistakeEducationCatalog.LOW_SAMPLE_MISTAKE_THRESHOLD && gamesEvaluated < 5
)

@Immutable
data class MiddlegameSubTypeStat(
    val key: String,
    val labelTr: String,
    val score: Int?,
    val gamesEvaluated: Int,
    val mistakeCount: Int,
    val avgCpLoss: Int,
    val adviceTr: String,
    val isLowSample: Boolean = mistakeCount < MistakeEducationCatalog.LOW_SAMPLE_MISTAKE_THRESHOLD && gamesEvaluated < 5
)

@Immutable
data class EndgameSubTypeStat(
    val subTypeLabel: String,
    val gamesOrMistakes: Int,
    val avgCpLoss: Int,
    val blunderCount: Int,
    val score: Int? = null,
    val adviceTr: String = "",
    val isLowSample: Boolean = gamesOrMistakes < MistakeEducationCatalog.LOW_SAMPLE_MISTAKE_THRESHOLD
)

@Immutable
data class RatingBandStat(
    val bandLabel: String,
    val gamesPlayed: Int,
    val winPct: Int,
    val drawPct: Int,
    val lossPct: Int,
    val avgAccuracy: Int?,
    val topMistakeCategory: String?
)

@Immutable
data class TrendInsight(
    val olderPeriodGames: Int = 0,
    val recentPeriodGames: Int = 0,
    val olderMistakesPerGame: Float = 0f,
    val recentMistakesPerGame: Float = 0f,
    val olderAvgAccuracy: Int? = null,
    val recentAvgAccuracy: Int? = null,
    val improvedCategories: List<String> = emptyList(),
    val worsenedCategories: List<String> = emptyList(),
    val verdictTr: String = ""
)

@Immutable
data class CognitiveTagStat(
    val tag: CognitiveMistakeTag,
    val count: Int,
    val sharePct: Int
)

// #4 (New): Vezir Değişimi Etkisi (Queen Trade Impact)
@Immutable
data class QueenTradeBucket(
    val labelTr: String,
    val gamesPlayed: Int,
    val winPct: Int,
    val drawPct: Int,
    val lossPct: Int,
    val avgAccuracy: Int?
)

@Immutable
data class QueenTradeInsight(
    val buckets: List<QueenTradeBucket> = emptyList(),
    val analyzedGamesCount: Int = 0,
    val avgTradeMove: Int? = null,
    val adviceTr: String = ""
)

// #8 (New): Beyaz vs Siyah Renk Karşılaştırması
@Immutable
data class ColorStat(
    val color: PieceColor,
    val gamesPlayed: Int,
    val wins: Int,
    val draws: Int,
    val losses: Int,
    val winPct: Int,
    val avgAccuracy: Int?,
    val avgAcpl: Int?,
    val mistakesPerGame: Float,
    val topMistakeCategory: String?
)

@Immutable
data class ColorComparisonInsight(
    val white: ColorStat? = null,
    val black: ColorStat? = null,
    val adviceTr: String = ""
)

// #9 (New): İlk Büyük Hata Hamlesi
@Immutable
data class FirstBlunderBucket(
    val rangeLabel: String,
    val gameCount: Int,
    val sharePct: Int
)

@Immutable
data class FirstBlunderInsight(
    val avgFirstBlunderMove: Int? = null,
    val medianFirstBlunderMove: Int? = null,
    val gamesWithBlunder: Int = 0,
    val cleanGames: Int = 0,
    val buckets: List<FirstBlunderBucket> = emptyList(),
    val adviceTr: String = ""
)

// #10 (New): ACPL (Ortalama Santipiyon Kaybı)
@Immutable
data class AcplInsight(
    val overallAcpl: Int? = null,
    val whiteAcpl: Int? = null,
    val blackAcpl: Int? = null,
    val olderAcpl: Int? = null,
    val recentAcpl: Int? = null,
    val gamesMeasured: Int = 0,
    val tierLabelTr: String = "",
    val adviceTr: String = ""
)

// #11 (New): Materyal Dengesizliği Karnesi
@Immutable
data class MaterialImbalanceRow(
    val labelTr: String,
    val mistakeCount: Int,
    val blunderCount: Int,
    val avgCpLoss: Int,
    val sharePct: Int
)

@Immutable
data class MaterialImbalanceInsight(
    val rows: List<MaterialImbalanceRow> = emptyList(),
    val totalEvaluated: Int = 0,
    val adviceTr: String = ""
)

// #12 (New): Piyon Yapısı & Terfi Hataları
@Immutable
data class PawnPromotionInsight(
    val pawnMistakes: Int = 0,
    val pawnBlunders: Int = 0,
    val promotionMistakes: Int = 0,
    val avgCpLoss: Int = 0,
    val sampleMoves: List<String> = emptyList(),
    val adviceTr: String = ""
)

// #13 (New): Fırsat Kaçırma (Missed Wins) Sayacı
@Immutable
data class MissedWinInsight(
    val missedWinCount: Int = 0,
    val winningChancesCount: Int = 0,
    val gamesAffected: Int = 0,
    val checkedGames: Int = 0,
    val missedRatePct: Int? = null,
    val adviceTr: String = ""
)

// #15 (New): Taş Değişimi Kalite Skoru
@Immutable
data class ExchangeQualityRow(
    val pieceNameTr: String,
    val pieceSymbol: String,
    val tradeMistakes: Int,
    val blunderCount: Int,
    val avgCpLoss: Int,
    val qualityLabelTr: String
)

@Immutable
data class ExchangeQualityInsight(
    val rows: List<ExchangeQualityRow> = emptyList(),
    val totalTradeMistakes: Int = 0,
    val avgCpLoss: Int = 0,
    val adviceTr: String = ""
)

// #18 (New): Otomatik Tekrar Rakipleri / Açılışlar (Nemesis)
@Immutable
data class NemesisOpponentRow(
    val name: String,
    val gamesPlayed: Int,
    val wins: Int,
    val draws: Int,
    val losses: Int,
    val scorePct: Int,
    val topMistakeCategory: String?
)

@Immutable
data class NemesisOpeningRow(
    val eco: String,
    val openingName: String,
    val gamesPlayed: Int,
    val wins: Int,
    val draws: Int,
    val losses: Int,
    val scorePct: Int,
    val topMistakeCategory: String?
)

@Immutable
data class NemesisInsight(
    val toughestOpponents: List<NemesisOpponentRow> = emptyList(),
    val toughestOpenings: List<NemesisOpeningRow> = emptyList(),
    val adviceTr: String = ""
)

// #19 (New): 8x8 Hata Isı Haritası
@Immutable
data class SquareHeatCell(
    val squareLabel: String,
    val count: Int,
    val blunderCount: Int
)

@Immutable
data class SquareHeatmapInsight(
    val squareCounts: IntArray = IntArray(64),
    val blunderCounts: IntArray = IntArray(64),
    val totalMapped: Int = 0,
    val maxCount: Int = 0,
    val queensideCount: Int = 0,
    val centerCount: Int = 0,
    val kingsideCount: Int = 0,
    val hottestSquares: List<SquareHeatCell> = emptyList(),
    val adviceTr: String = ""
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SquareHeatmapInsight) return false
        return totalMapped == other.totalMapped &&
            maxCount == other.maxCount &&
            queensideCount == other.queensideCount &&
            centerCount == other.centerCount &&
            kingsideCount == other.kingsideCount &&
            hottestSquares == other.hottestSquares &&
            adviceTr == other.adviceTr &&
            squareCounts.contentEquals(other.squareCounts) &&
            blunderCounts.contentEquals(other.blunderCounts)
    }

    override fun hashCode(): Int {
        var result = squareCounts.contentHashCode()
        result = 31 * result + blunderCounts.contentHashCode()
        result = 31 * result + totalMapped
        result = 31 * result + maxCount
        result = 31 * result + queensideCount
        result = 31 * result + centerCount
        result = 31 * result + kingsideCount
        result = 31 * result + hottestSquares.hashCode()
        result = 31 * result + adviceTr.hashCode()
        return result
    }
}

@Immutable
data class PlayerInsightsReport(
    val spacedRepetition: SpacedRepetitionSummary = SpacedRepetitionSummary(),
    val advantageMetrics: AdvantageMetrics = AdvantageMetrics(),
    val openings: List<OpeningRepertoireRow> = emptyList(),
    val pieceMistakes: List<PieceMistakeStat> = emptyList(),
    val phaseMistakes: List<PhaseMistakeStat> = emptyList(),
    val weeklyMissions: List<WeeklyFocusMission> = emptyList(),
    val tiltInsight: TiltInsight = TiltInsight(),
    val openingSubTypes: List<OpeningSubTypeStat> = emptyList(),
    val middlegameSubTypes: List<MiddlegameSubTypeStat> = emptyList(),
    val endgameSubTypes: List<EndgameSubTypeStat> = emptyList(),
    val ratingBands: List<RatingBandStat> = emptyList(),
    val trendInsight: TrendInsight = TrendInsight(),
    val cognitiveTags: List<CognitiveTagStat> = emptyList(),
    val taggedMistakeCount: Int = 0,
    // 10 New Lichess Mistake Profile Insights
    val queenTradeInsight: QueenTradeInsight = QueenTradeInsight(),
    val colorComparison: ColorComparisonInsight = ColorComparisonInsight(),
    val firstBlunderInsight: FirstBlunderInsight = FirstBlunderInsight(),
    val acplInsight: AcplInsight = AcplInsight(),
    val materialImbalance: MaterialImbalanceInsight = MaterialImbalanceInsight(),
    val pawnPromotion: PawnPromotionInsight = PawnPromotionInsight(),
    val missedWins: MissedWinInsight = MissedWinInsight(),
    val exchangeQuality: ExchangeQualityInsight = ExchangeQualityInsight(),
    val nemesis: NemesisInsight = NemesisInsight(),
    val squareHeatmap: SquareHeatmapInsight = SquareHeatmapInsight(),
    val extended: ExtendedInsightsReport = ExtendedInsightsReport(),
    // 5-Module Coaching Core additions
    val dominoTilt: DominoTiltSummary = DominoTiltSummary(),
    val patternClusters: PatternClusterReport = PatternClusterReport(),
    val masteredRevengeCount: Int = 0,
    val masteredRevengeByCategory: Map<String, Int> = emptyMap(),
    val analyzedGamesCount: Int = 0,
    val totalMistakesCount: Int = 0,
    val corruptGamesSkipped: Int = 0
)
