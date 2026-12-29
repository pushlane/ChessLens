package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.chess.BlindnessInsight
import com.example.core.chess.DominoTiltSummary
import com.example.core.chess.OutOfBookInsight
import com.example.core.chess.PlayerStyleRadar
import com.example.core.chess.TiltInsight
import com.example.ui.components.ActionTooltipBox
import com.example.ui.components.AnimatedStreakFlameIcon
import com.example.ui.components.AnimatedTargetRingIcon
import com.example.ui.components.AnimatedThreatEyeIcon
import com.example.ui.components.MistakeEducationCatalog
import com.example.ui.components.MistakeEducationTopic
import com.example.ui.theme.ActionBlueAccent
import com.example.ui.theme.AppMotion
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.EvalMistakeOrange
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessRoseAccent
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.LichessSurfaceHighest
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.WalnutGold
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ──────────────────────────────────────────────────────────────────────────────
// #5: 8-Axis Player Style Radar (Spider Web Canvas + Long-Press Tooltip Grid)
// ──────────────────────────────────────────────────────────────────────────────
@Composable
fun PlayerStyleRadarCard(
    radar: PlayerStyleRadar,
    analyzedGamesCount: Int = 0,
    totalMistakesCount: Int = 0,
    onShowEducation: (MistakeEducationTopic) -> Unit = {}
) {
    if (radar.axes.size < 3) return
    val isLowSample = (analyzedGamesCount in 1..4) || (totalMistakesCount in 1..14)

    ChartCardContainer(
        title = "Oyuncu Stili Radarı",
        subtitle = if (isLowSample) {
            "Veri birikiyor (n = $analyzedGamesCount maç) • Yatay çubuk görünümü"
        } else {
            "${radar.axes.size} eksenli oyun profilin • Detay için eksene dokun"
        },
        leadingIcon = { AnimatedTargetRingIcon(tint = LichessRoseAccent, contentDescription = null) },
        badgeText = if (isLowSample) MistakeEducationCatalog.LOW_SAMPLE_LABEL_TR else radar.archetypeTr.takeIf { it.isNotBlank() },
        badgeColor = if (isLowSample) ActionBlueAccent else WalnutGold,
        staggerIndex = 3,
        testTag = "player_style_radar_card",
        onInfoClick = {
            val strongest = radar.axes.maxByOrNull { it.score }
            val weakest = radar.axes.minByOrNull { it.score }
            onShowEducation(
                MistakeEducationTopic(
                    title = "Oyuncu Stili Radarı (${radar.archetypeTr})",
                    badgeText = "${radar.axes.size} Eksen",
                    whatIsIt = "Analiz edilen Lichess maçlarından 8 bağımsız boyutta (Taktik, İstikrar, Açılış, Oyun Sonu, Savunma, Saldırı, Zaman/Disiplin, Sadeleştirme) çıkarılan performans radarıdır.",
                    whyInYourGames = "En güçlü yönün ${strongest?.labelTr ?: "—"} (${strongest?.score ?: 0}/100), gelişime en açık eksenin ise ${weakest?.labelTr ?: "—"} (${weakest?.score ?: 0}/100).",
                    howToImprove = radar.summaryTr.ifBlank { "Aşağıdaki her eksen kartına dokunarak o boyuta özel çalışma önerisini görebilirsin." }
                )
            )
        }
    ) {
        if (!isLowSample) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(214.dp)
                .semantics {
                    contentDescription = "Oyuncu stili radar grafiği: ${radar.archetypeTr}"
                }
        ) {
            RadarSpiderCanvas(
                axes = radar.axes.map { it.score },
                modifier = Modifier.align(Alignment.Center).size(168.dp)
            )
            val vertexAlignments = listOf(
                Alignment.TopCenter to Modifier.padding(top = 0.dp),
                Alignment.TopEnd to Modifier.padding(top = 24.dp, end = 16.dp),
                Alignment.CenterEnd to Modifier.padding(end = 2.dp),
                Alignment.BottomEnd to Modifier.padding(bottom = 24.dp, end = 16.dp),
                Alignment.BottomCenter to Modifier.padding(bottom = 0.dp),
                Alignment.BottomStart to Modifier.padding(bottom = 24.dp, start = 16.dp),
                Alignment.CenterStart to Modifier.padding(start = 2.dp),
                Alignment.TopStart to Modifier.padding(top = 24.dp, start = 16.dp)
            )
            radar.axes.take(8).forEachIndexed { idx, axis ->
                val (align, padMod) = vertexAlignments[idx % vertexAlignments.size]
                val tint = if (axis.score >= 70) EvalGoodGreen else if (axis.score < 48) EvalMistakeOrange else TextPrimary
                ActionTooltipBox(
                    title = "${axis.labelTr} · ${axis.score}/100",
                    description = axis.descriptionTr.ifBlank { "${axis.labelTr} performans göstergesi." },
                    autoDismissMs = 5200L,
                    modifier = Modifier.align(align).then(padMod)
                ) {
                    Surface(
                        color = LichessSurfaceElevated,
                        border = BorderStroke(0.7.dp, tint.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "${axis.labelTr} ${axis.score}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = tint,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
        }

        val paired = remember(radar.axes) { radar.axes.chunked(2) }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            paired.forEach { rowPair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowPair.forEach { axis ->
                        val tint = if (axis.score >= 70) EvalGoodGreen else if (axis.score < 48) EvalMistakeOrange else ActionBlueAccent
                        ActionTooltipBox(
                            title = "${axis.labelTr} · ${axis.score}/100",
                            description = axis.descriptionTr.ifBlank { "${axis.labelTr} performans göstergesi." },
                            autoDismissMs = 5500L,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                onClick = { onShowEducation(MistakeEducationCatalog.forRadarAxis(axis)) },
                                color = LichessSurfaceElevated,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("radar_axis_${axis.labelTr}")
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = axis.labelTr,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "${axis.score}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = tint
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { (axis.score / 100f).coerceIn(0.05f, 1f) },
                                        color = tint,
                                        trackColor = LichessSurfaceHighest,
                                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                                    )
                                }
                            }
                        }
                    }
                    if (rowPair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        if (radar.summaryTr.isNotBlank()) CoachingTipFooter(radar.summaryTr)
    }
}

@Composable
private fun RadarSpiderCanvas(axes: List<Int>, modifier: Modifier = Modifier) {
    val revealAnim = remember { androidx.compose.animation.core.Animatable(0.25f) }
    androidx.compose.runtime.LaunchedEffect(axes) {
        revealAnim.animateTo(1f, animationSpec = AppMotion.iosFloatTween(520))
    }
    val revealFrac = revealAnim.value

    Box(
        modifier = modifier.drawWithCache {
            val n = axes.size.coerceAtLeast(3)
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = ((minOf(size.width, size.height) / 2f) - 10.dp.toPx()).coerceAtLeast(1f)
            val ringColor = LichessBorder.copy(alpha = 0.7f)
            val spokeColor = LichessBorder.copy(alpha = 0.45f)

            val valuePath = Path()
            val dotOffsets = ArrayList<Offset>(n)
            for (i in 0 until n) {
                val angle = (-PI / 2.0) + (2.0 * PI * i / n)
                val frac = ((axes[i] / 100f).coerceIn(0.1f, 1f)) * revealFrac
                val x = center.x + (maxR * frac * cos(angle)).toFloat()
                val y = center.y + (maxR * frac * sin(angle)).toFloat()
                if (i == 0) valuePath.moveTo(x, y) else valuePath.lineTo(x, y)
                dotOffsets.add(Offset(x, y))
            }
            valuePath.close()

            val ringPaths = (1..4).map { step ->
                val r = maxR * (step / 4f)
                Path().apply {
                    for (i in 0 until n) {
                        val angle = (-PI / 2.0) + (2.0 * PI * i / n)
                        val x = center.x + (r * cos(angle)).toFloat()
                        val y = center.y + (r * sin(angle)).toFloat()
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    close()
                }
            }

            val spokeEnds = (0 until n).map { i ->
                val angle = (-PI / 2.0) + (2.0 * PI * i / n)
                Offset(
                    center.x + (maxR * cos(angle)).toFloat(),
                    center.y + (maxR * sin(angle)).toFloat()
                )
            }

            val strokeWidth = 2.2.dp.toPx()
            val dotRadius = 3.8.dp.toPx()

            onDrawBehind {
                ringPaths.forEach { drawPath(it, color = ringColor, style = Stroke(width = 1f)) }
                spokeEnds.forEach { drawLine(color = spokeColor, start = center, end = it, strokeWidth = 1f) }
                drawPath(valuePath, color = LichessRoseAccent.copy(alpha = 0.24f))
                drawPath(valuePath, color = LichessRoseAccent, style = Stroke(width = strokeWidth))
                dotOffsets.forEach { drawCircle(color = LichessRoseAccent, radius = dotRadius, center = it) }
            }
        }
    )
}

// ──────────────────────────────────────────────────────────────────────────────
// #16: Blindness Analysis (Missed Opportunities vs Self-Inflicted Errors)
// ──────────────────────────────────────────────────────────────────────────────
@Composable
fun BlindnessAnalysisCard(
    blindness: BlindnessInsight,
    onShowEducation: (MistakeEducationTopic) -> Unit = {}
) {
    if (blindness.totalAnalyzedErrors == 0) return

    ChartCardContainer(
        title = "Körlük Analizi",
        subtitle = "Fırsat kaçırma vs. kendi taşını bırakma dengesi",
        leadingIcon = { AnimatedThreatEyeIcon(tint = WalnutGold, contentDescription = null) },
        staggerIndex = 4,
        testTag = "blindness_analysis_card",
        onInfoClick = {
            val summary = "${blindness.totalAnalyzedErrors} hatanın %${blindness.missedOpportunityPct}'i fırsat kaçırma, %${(100 - blindness.missedOpportunityPct).coerceAtLeast(0)}'i ise kendi taş/konum hatandan kaynaklandı."
            onShowEducation(MistakeEducationCatalog.forStatCard("blindness", summary))
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = "Fırsat Kaçırma: ${blindness.missedOpportunityCount} (%${blindness.missedOpportunityPct})",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = WalnutGold
                )
                Text(
                    text = "Kendi Hatam: ${blindness.selfInflictedCount} (%${(100 - blindness.missedOpportunityPct).coerceAtLeast(0)})",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = EvalBlunderRed
                )
            }
            MiniStackedBar(
                segments = listOf(
                    blindness.missedOpportunityCount.toFloat() to WalnutGold,
                    blindness.selfInflictedCount.toFloat() to EvalBlunderRed
                ),
                modifier = Modifier.fillMaxWidth().height(11.dp)
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val colors = listOf(WalnutGold, EvalMistakeOrange, EvalBlunderRed, ActionBlueAccent)
            blindness.segments.forEachIndexed { idx, seg ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(colors[idx % colors.size]))
                        Text(seg.labelTr, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    }
                    Text(
                        text = "${seg.count} (%${seg.sharePct}) • -${seg.avgCpLoss}cp",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = TextMuted
                    )
                }
            }
        }
        if (blindness.adviceTr.isNotBlank()) CoachingTipFooter(blindness.adviceTr)
    }
}

// ──────────────────────────────────────────────────────────────────────────────
// #9: Tilt & Losing Streak Detector
// ──────────────────────────────────────────────────────────────────────────────
@Composable
fun StreakTiltDetectorCard(
    tilt: TiltInsight,
    dominoTilt: DominoTiltSummary = DominoTiltSummary(),
    onShowEducation: (MistakeEducationTopic) -> Unit = {}
) {
    if (tilt.normalGames + tilt.afterLossStreakGames < 4 && dominoTilt.gamesWithFirstMajorError < 2) return

    ChartCardContainer(
        title = "Tilt & Maç Serisi Dedektörü",
        subtitle = "Üst üste 2 kayıp ve 4 hamlelik domino hata etkisi",
        leadingIcon = { AnimatedStreakFlameIcon(tint = EvalMistakeOrange, contentDescription = null) },
        badgeText = if (dominoTilt.gamesWithFirstMajorError >= 2) "Domino %${dominoTilt.dominoRatePct}" else null,
        badgeColor = if (dominoTilt.dominoRatePct >= 45) EvalBlunderRed else WalnutGold,
        staggerIndex = 3,
        testTag = "tilt_detector_card",
        onInfoClick = {
            val summary = buildString {
                if (tilt.normalGames + tilt.afterLossStreakGames >= 4) {
                    append("Normal maçlarda %${tilt.normalWinPct} kazanma (${tilt.normalGames} maç), 2+ yenilgi sonrası %${tilt.afterStreakWinPct} (${tilt.afterLossStreakGames} maç). ${tilt.verdictTr}")
                }
                if (dominoTilt.summarySentenceTr.isNotBlank()) {
                    if (isNotEmpty()) append("\n")
                    append(dominoTilt.summarySentenceTr)
                }
            }
            onShowEducation(MistakeEducationCatalog.forStatCard("tilt", summary))
        }
    ) {
        if (tilt.normalGames + tilt.afterLossStreakGames >= 4) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TiltCompareBox(
                    title = "Normal Maçlar",
                    games = tilt.normalGames,
                    winPct = tilt.normalWinPct,
                    blundersPerGame = tilt.normalBlundersPerGame,
                    acc = tilt.normalAvgAccuracy,
                    tint = EvalGoodGreen,
                    modifier = Modifier.weight(1f)
                )
                TiltCompareBox(
                    title = "2+ Kayıp Sonrası",
                    games = tilt.afterLossStreakGames,
                    winPct = tilt.afterStreakWinPct,
                    blundersPerGame = tilt.afterStreakBlundersPerGame,
                    acc = tilt.afterStreakAvgAccuracy,
                    tint = if (tilt.afterLossStreakGames > 0 && tilt.afterStreakWinPct < tilt.normalWinPct - 10) EvalBlunderRed else WalnutGold,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (tilt.longestLossStreak > 0) {
            Text(
                text = "En uzun yenilgi serisi: ${tilt.longestLossStreak} maç",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }
        val footerText = buildString {
            if (tilt.verdictTr.isNotBlank()) append(tilt.verdictTr)
            if (dominoTilt.summarySentenceTr.isNotBlank()) {
                if (isNotEmpty()) append(" ")
                append(dominoTilt.summarySentenceTr)
            }
        }
        if (footerText.isNotBlank()) CoachingTipFooter(footerText)
    }
}

@Composable
private fun TiltCompareBox(
    title: String,
    games: Int,
    winPct: Int,
    blundersPerGame: Float,
    acc: Int?,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = LichessSurfaceElevated,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = tint, maxLines = 1)
            Text(
                text = if (games > 0) "%$winPct" else "—",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary
            )
            Text(
                text = if (games > 0) "$games maç • ${com.example.core.chess.MistakeEducationCatalog.formatDecimalTr(blundersPerGame.toDouble(), 1)} ??" else "Veri yok",
                fontSize = 10.sp,
                color = TextMuted,
                maxLines = 1
            )
            acc?.let {
                Text("Doğruluk %$it", fontSize = 10.sp, color = tint, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// ──────────────────────────────────────────────────────────────────────────────
// #12: Out-of-Book First Departure & Next-5-Moves ACPL
// ──────────────────────────────────────────────────────────────────────────────
@Composable
fun OutOfBookCard(
    insight: OutOfBookInsight,
    onShowEducation: (MistakeEducationTopic) -> Unit = {}
) {
    if (insight.gamesMeasured == 0) return

    ChartCardContainer(
        title = "Açılıştan İlk Kopuş (Out-of-Book)",
        subtitle = "Teori sonrası ilk 5 hamle ACPL sıçraması",
        testTag = "out_of_book_card",
        onInfoClick = {
            val summary = "${insight.gamesMeasured} maçta ortalama ${insight.avgDepartureMove ?: "—"}. hamlede teoriden çıkıyorsun; kitap ACPL ${insight.avgBookAcpl ?: "—"} cp, sonraki 5 hamle ACPL ${insight.avgNext5Acpl ?: "—"} cp."
            onShowEducation(MistakeEducationCatalog.forStatCard("out_of_book", summary))
        }
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatMiniPill("Ort. Kopuş", "${insight.avgDepartureMove ?: "—"}. hm", ActionBlueAccent, Modifier.weight(1f))
            StatMiniPill("Kitap ACPL", insight.avgBookAcpl?.let { "$it cp" } ?: "—", EvalGoodGreen, Modifier.weight(1f))
            StatMiniPill("Sonraki 5", insight.avgNext5Acpl?.let { "$it cp" } ?: "—", EvalBlunderRed, Modifier.weight(1f))
        }
        val maxB = (insight.buckets.maxOfOrNull { it.gameCount } ?: 1).coerceAtLeast(1)
        insight.buckets.forEach { b ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(b.rangeLabel, style = MaterialTheme.typography.labelSmall, color = TextPrimary, modifier = Modifier.width(82.dp))
                LinearProgressIndicator(
                    progress = { (b.gameCount.toFloat() / maxB.toFloat()).coerceIn(0f, 1f) },
                    color = WalnutGold,
                    trackColor = LichessSurfaceHighest,
                    modifier = Modifier.weight(1f).height(7.dp).clip(RoundedCornerShape(4.dp))
                )
                Text("${b.gameCount} (%${b.sharePct})", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = TextMuted)
            }
        }
        if (insight.adviceTr.isNotBlank()) CoachingTipFooter(insight.adviceTr)
    }
}
