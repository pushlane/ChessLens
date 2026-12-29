package com.example.core.chess

import androidx.compose.runtime.Immutable
import com.example.data.local.SavedMistakeRecordEntity
import kotlin.math.roundToInt

/**
 * Module 3: Background Clock Context & Mistake Psychology (Impulse / Calculation / Time-Trouble / Domino-Tilt).
 *
 * Operates strictly in the background over Lichess `[%clk]` tags and `[TimeControl "base+inc"]`
 * headers — NEVER renders any standalone thinking-time chart. Outputs are embedded directly into
 * Mistake Profile category Education Popups and Tilt diagnostic summaries.
 */
enum class MistakePsychologyTag(val key: String, val labelTr: String) {
    IMPULSE_BLUNDER("IMPULSE_BLUNDER", "Dürtüsel Hata"),
    CALCULATION_MISS("CALCULATION_MISS", "Hesaplama Hatası"),
    TIME_TROUBLE("TIME_TROUBLE", "Zaman Sıkışması Hatası"),
    NORMAL("NORMAL", "Normal Tempo");

    companion object {
        fun fromKey(key: String?): MistakePsychologyTag {
            val norm = key?.trim()?.uppercase(java.util.Locale.ROOT) ?: return NORMAL
            return entries.firstOrNull { it.key == norm } ?: NORMAL
        }
    }
}

@Immutable
data class CategoryPsychologySummary(
    val categoryKey: String,
    val totalWithClock: Int = 0,
    val impulseCount: Int = 0,
    val calculationCount: Int = 0,
    val timeTroubleCount: Int = 0,
    val impulsePct: Int = 0,
    val calculationPct: Int = 0,
    val timeTroublePct: Int = 0,
    val avgImpulseSpentSec: Float = 0f,
    val insightSentenceTr: String = ""
)

@Immutable
data class DominoTiltSummary(
    val gamesWithFirstMajorError: Int = 0,
    val gamesWithDominoSecondError: Int = 0,
    val dominoRatePct: Int = 0,
    val byCategory: Map<String, CategoryPsychologySummary> = emptyMap(),
    val globalImpulsePct: Int = 0,
    val globalCalculationPct: Int = 0,
    val globalTimeTroublePct: Int = 0,
    val totalClockTaggedMistakes: Int = 0,
    val summarySentenceTr: String = ""
)

object MistakePsychologyAnalyzer {

    private val TIME_CONTROL_REGEX = Regex("""\[TimeControl\s+"(\d+)\+(\d+)"]""")

    data class TimeControlThresholds(
        val baseSec: Float,
        val incrementSec: Float,
        val timeTroubleSec: Float,
        val impulseMaxSec: Float,
        val calculationMinSec: Float
    )

    fun parseTimeControl(pgn: String, speedFallback: String = "blitz"): TimeControlThresholds {
        val m = TIME_CONTROL_REGEX.find(pgn)
        val base = m?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: when (speedFallback.trim().lowercase(java.util.Locale.ROOT)) {
            "ultrabullet" -> 30f
            "bullet" -> 60f
            "blitz" -> 180f
            "rapid" -> 600f
            "classical" -> 1800f
            else -> 300f
        }
        val inc = m?.groupValues?.getOrNull(2)?.toFloatOrNull() ?: 0f

        return when {
            base <= 120f -> TimeControlThresholds(
                baseSec = base,
                incrementSec = inc,
                timeTroubleSec = 12f,
                impulseMaxSec = 1.8f,
                calculationMinSec = 7.5f
            )
            base <= 480f -> TimeControlThresholds(
                baseSec = base,
                incrementSec = inc,
                timeTroubleSec = 25f,
                impulseMaxSec = 3.5f,
                calculationMinSec = 18.0f
            )
            base <= 1500f -> TimeControlThresholds(
                baseSec = base,
                incrementSec = inc,
                timeTroubleSec = 45f,
                impulseMaxSec = 4.0f,
                calculationMinSec = 35.0f
            )
            else -> TimeControlThresholds(
                baseSec = base,
                incrementSec = inc,
                timeTroubleSec = 90f,
                impulseMaxSec = 5.0f,
                calculationMinSec = 60.0f
            )
        }
    }

    /**
     * Classifies a single mistake move using remaining clock, move think time, and dynamic
     * time-control thresholds:
     *  - **TIME_TROUBLE**: remaining clock below critical threshold (`<= timeTroubleSec`)
     *  - **IMPULSE_BLUNDER**: plenty of time left (`>= 2 * timeTroubleSec` and `>= 30s`) yet moved
     *    in under `impulseMaxSec` (typically < 3.5s in Blitz / < 4.0s in Rapid)
     *  - **CALCULATION_MISS**: not in time trouble and spent in upper thinking tier
     *    (`>= calculationMinSec` or `>= 2.2 * avgGameMoveTimeSec`) yet still made a mistake/blunder
     */
    fun classifyMovePsychology(
        remainingClockSec: Float?,
        spentClockSec: Float?,
        thresholds: TimeControlThresholds,
        avgMoveTimeSec: Float? = null,
        isMajorError: Boolean = true
    ): MistakePsychologyTag {
        if (remainingClockSec == null) return MistakePsychologyTag.NORMAL
        if (remainingClockSec <= thresholds.timeTroubleSec) {
            return MistakePsychologyTag.TIME_TROUBLE
        }
        if (spentClockSec == null) return MistakePsychologyTag.NORMAL

        val plentyOfTime = remainingClockSec >= (thresholds.timeTroubleSec * 2f).coerceAtLeast(30f)
        if (isMajorError && plentyOfTime && spentClockSec <= thresholds.impulseMaxSec) {
            return MistakePsychologyTag.IMPULSE_BLUNDER
        }
        val dynamicCalcThreshold = if (avgMoveTimeSec != null && avgMoveTimeSec > 1.5f) {
            minOf(thresholds.calculationMinSec, (avgMoveTimeSec * 2.2f).coerceAtLeast(thresholds.impulseMaxSec * 2.5f))
        } else {
            thresholds.calculationMinSec
        }
        if (spentClockSec >= dynamicCalcThreshold) {
            return MistakePsychologyTag.CALCULATION_MISS
        }
        return MistakePsychologyTag.NORMAL
    }

    /**
     * Computes background clock psychology breakdown AND the 3–4 move Domino / Tilt cascade rate
     * across all analyzed Lichess games & categorized mistakes.
     */
    fun analyzePsychologyAndDominoTilt(
        games: List<GameSummaryItem>,
        savedMistakes: List<SavedMistakeRecordEntity>
    ): DominoTiltSummary {
        if (savedMistakes.isEmpty()) return DominoTiltSummary()
        val gamesById = games.associateBy { it.id }

        // 1) Domino / Tilt effect: after the 1st major error (Mistake/Blunder) in a game,
        //    how often does a 2nd major error occur within the next 3–4 full moves (2..8 plies)?
        val majorByGame = savedMistakes
            .filter { it.quality == "BLUNDER" || it.quality == "MISTAKE" }
            .groupBy { it.gameId }

        var gamesWithFirst = 0
        var gamesWithDomino = 0
        for ((_, list) in majorByGame) {
            if (list.isEmpty()) continue
            gamesWithFirst++
            val sorted = list.sortedBy { it.ply }
            val firstPly = sorted.first().ply
            val hasFollowUpWithin4Moves = sorted.drop(1).any { next ->
                val plyDiff = next.ply - firstPly
                plyDiff in 2..8 // 1 to 4 user moves later
            }
            if (hasFollowUpWithin4Moves) {
                gamesWithDomino++
            }
        }
        val dominoPct = if (gamesWithFirst > 0) {
            ((gamesWithDomino * 100f) / gamesWithFirst).roundToInt()
        } else 0

        // 2) Per-category background clock psychology (reuses stored psychologyTag OR parses PGN [%clk])
        val parsedClocksCache = HashMap<String, Triple<FloatArray, TimeControlThresholds, Float?>>(gamesById.size)
        fun clockContextForGame(gameId: String): Triple<FloatArray, TimeControlThresholds, Float?>? {
            parsedClocksCache[gameId]?.let { return it }
            val g = gamesById[gameId] ?: return null
            if (!g.pgn.contains("[%clk")) return null
            val clocks = ExtendedInsightsEngine.parseClocksSeconds(g.pgn)
            if (clocks.isEmpty()) return null
            val tc = parseTimeControl(g.pgn, g.speed)
            // Compute average per-move think time for this game
            var spentSum = 0f
            var spentCnt = 0
            for (i in 2 until clocks.size) {
                val spent = (clocks[i - 2] - clocks[i] + tc.incrementSec).coerceAtLeast(0.1f)
                spentSum += spent
                spentCnt++
            }
            val avgSpent = if (spentCnt > 0) spentSum / spentCnt else null
            return Triple(clocks, tc, avgSpent).also { parsedClocksCache[gameId] = it }
        }

        data class CatAcc(
            var totalWithClock: Int = 0,
            var impulse: Int = 0,
            var calc: Int = 0,
            var timeTrouble: Int = 0,
            var impulseSpentSum: Float = 0f
        )

        val catMap = HashMap<String, CatAcc>()
        var globalClockTotal = 0
        var globalImpulse = 0
        var globalCalc = 0
        var globalTime = 0

        for (m in savedMistakes) {
            var tag = MistakePsychologyTag.fromKey(m.psychologyTag)
            var spentSec: Float? = null
            var hasClockData = m.psychologyTag.isNotBlank() && tag != MistakePsychologyTag.NORMAL

            val ctx = clockContextForGame(m.gameId)
            if (ctx != null) {
                val (clocks, tc, avgSpent) = ctx
                val idx = m.ply - 1
                val rem = clocks.getOrNull(idx)
                val prevOwn = clocks.getOrNull(idx - 2)
                spentSec = if (rem != null && prevOwn != null) {
                    (prevOwn - rem + tc.incrementSec).coerceAtLeast(0.1f)
                } else null
                if (rem != null) {
                    hasClockData = true
                    tag = classifyMovePsychology(
                        remainingClockSec = rem,
                        spentClockSec = spentSec,
                        thresholds = tc,
                        avgMoveTimeSec = avgSpent,
                        isMajorError = m.quality == "BLUNDER" || m.quality == "MISTAKE"
                    )
                }
            }

            if (!hasClockData) continue
            globalClockTotal++
            val acc = catMap.getOrPut(m.categoryKey) { CatAcc() }
            acc.totalWithClock++
            when (tag) {
                MistakePsychologyTag.IMPULSE_BLUNDER -> {
                    acc.impulse++
                    globalImpulse++
                    acc.impulseSpentSum += (spentSec ?: 2.5f)
                }
                MistakePsychologyTag.CALCULATION_MISS -> {
                    acc.calc++
                    globalCalc++
                }
                MistakePsychologyTag.TIME_TROUBLE -> {
                    acc.timeTrouble++
                    globalTime++
                }
                MistakePsychologyTag.NORMAL -> Unit
            }
        }

        val byCat = catMap.mapValues { (key, acc) ->
            val denom = acc.totalWithClock.coerceAtLeast(1)
            val impPct = ((acc.impulse * 100f) / denom).roundToInt()
            val calcPct = ((acc.calc * 100f) / denom).roundToInt()
            val ttPct = ((acc.timeTrouble * 100f) / denom).roundToInt()
            val avgImp = if (acc.impulse > 0) acc.impulseSpentSum / acc.impulse else 0f

            val sentence = when {
                acc.totalWithClock < 2 -> ""
                impPct >= 40 ->
                    "Bu hataların %$impPct'i bol vaktin varken ~${MistakeEducationCatalog.formatDecimalTr(avgImp.coerceAtLeast(1.0f).toDouble(), 1)} saniye içinde dürtüsel oynadığın anlarda oluşuyor."
                ttPct >= 40 ->
                    "Bu hataların %$ttPct'i saatin kritik eşiğin altına indiğinde (zaman sıkışmasında) ortaya çıkıyor."
                calcPct >= 35 ->
                    "Bu hataların %$calcPct'i uzun süre düşündüğün hâlde hesaplama zincirinin kopmasıyla oluşuyor."
                else ->
                    "Saat bağlamı: %$impPct dürtüsel, %$calcPct derin hesaplama, %$ttPct zaman sıkışması kaynaklı."
            }

            CategoryPsychologySummary(
                categoryKey = key,
                totalWithClock = acc.totalWithClock,
                impulseCount = acc.impulse,
                calculationCount = acc.calc,
                timeTroubleCount = acc.timeTrouble,
                impulsePct = impPct,
                calculationPct = calcPct,
                timeTroublePct = ttPct,
                avgImpulseSpentSec = avgImp,
                insightSentenceTr = sentence
            )
        }

        val gDenom = globalClockTotal.coerceAtLeast(1)
        val gImpPct = if (globalClockTotal > 0) ((globalImpulse * 100f) / gDenom).roundToInt() else 0
        val gCalcPct = if (globalClockTotal > 0) ((globalCalc * 100f) / gDenom).roundToInt() else 0
        val gTtPct = if (globalClockTotal > 0) ((globalTime * 100f) / gDenom).roundToInt() else 0

        val summarySentence = buildString {
            if (gamesWithFirst >= 2) {
                append("İlk büyük hatandan sonra 4 hamle içinde ikinci büyük hatayı yapma (domino/tilt) oranın: %$dominoPct.")
            }
            if (globalClockTotal >= 3) {
                if (isNotEmpty()) append(" ")
                append("Saat kayıtlı hataların %$gImpPct'i dürtüsel, %$gCalcPct'i uzun hesaplama, %$gTtPct'i zaman sıkışması kaynaklı.")
            }
        }

        return DominoTiltSummary(
            gamesWithFirstMajorError = gamesWithFirst,
            gamesWithDominoSecondError = gamesWithDomino,
            dominoRatePct = dominoPct,
            byCategory = byCat,
            globalImpulsePct = gImpPct,
            globalCalculationPct = gCalcPct,
            globalTimeTroublePct = gTtPct,
            totalClockTaggedMistakes = globalClockTotal,
            summarySentenceTr = summarySentence
        )
    }
}
