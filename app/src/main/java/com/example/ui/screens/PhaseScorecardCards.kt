package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.chess.EndgameSubTypeStat
import com.example.core.chess.ExchangeQualityInsight
import com.example.core.chess.MiddlegameSubTypeStat
import com.example.core.chess.OpeningSubTypeStat
import com.example.core.chess.PatternClusterReport
import com.example.core.chess.QueenTradeInsight
import com.example.core.chess.RatingBandStat
import com.example.core.chess.TrendBadge
import com.example.core.chess.TrendDirection
import com.example.ui.components.AnimatedEndgameCrownIcon
import com.example.ui.components.AnimatedEvalScaleIcon
import com.example.ui.components.AnimatedMiddlegameSwordsIcon
import com.example.ui.components.AnimatedOpeningBookIcon
import com.example.ui.components.AnimatedTargetRingIcon
import com.example.ui.components.MistakeEducationCatalog
import com.example.ui.components.MistakeEducationTopic
import com.example.ui.theme.ActionBlueAccent
import com.example.ui.theme.AppMotion
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalBlunderRedSoft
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
import kotlin.math.abs
import kotlin.math.roundToInt

// ──────────────────────────────────────────────────────────────────────────────
// Module 4: Priority Focus Card ("Öncelikli Çalışma Odağın") + Sample Guardrail
// ──────────────────────────────────────────────────────────────────────────────
@Composable
fun PriorityFocusClusterCard(
    report: PatternClusterReport,
    onShowEducation: (MistakeEducationTopic) -> Unit = {}
) {
    ChartCardContainer(
        title = "Öncelikli Çalışma Odağın",
        subtitle = if (report.hasSufficientGames) {
            "Renk × Açılış × Hamle Aralığı × Kök Neden (${report.analyzedGamesCount} maç)"
        } else {
            "Minimum örneklem koruması aktif (${report.analyzedGamesCount}/15 maç)"
        },
        leadingIcon = { AnimatedTargetRingIcon(tint = LichessRoseAccent, contentDescription = null) },
        badgeText = if (report.hasSufficientGames && report.topClusters.isNotEmpty()) {
            "${report.topClusters.size} Kör Nokta"
        } else null,
        badgeColor = LichessRoseAccent,
        staggerIndex = 0,
        testTag = "priority_focus_cluster_card",
        onInfoClick = {
            onShowEducation(
                MistakeEducationTopic(
                    title = "Öncelikli Çalışma Odağın",
                    badgeText = "${report.analyzedGamesCount} Analizli Maç",
                    whatIsIt = "Hatalarını Renk, Açılış/Piyon Yapısı, Hamle Aralığı (1–9, 10–18, 19–30, 31+) ve Kök Neden eksenlerinde çaprazlayarak yalnızca en az 5 kez tekrarlanan gerçek kör noktaları çıkarır.",
                    whyInYourGames = if (!report.hasSufficientGames) {
                        report.guardrailMessageTr
                    } else if (report.topClusters.isEmpty()) {
                        report.guardrailMessageTr
                    } else {
                        report.topClusters.joinToString("\n• ", prefix = "• ") { it.headlineTr }
                    },
                    howToImprove = "En üstteki tek bir kör noktayı kapatmak tüm maçlarına yayılan en hızlı Elo artışını sağlar."
                )
            )
        }
    ) {
        if (!report.hasSufficientGames) {
            InsufficientScorecardDataBanner(report.guardrailMessageTr)
        } else if (report.topClusters.isEmpty()) {
            InsufficientScorecardDataBanner(
                report.guardrailMessageTr.ifBlank {
                    "Henüz aynı yapıda en az 5 kez tekrarlanan kronik bir kör nokta oluşmadı."
                }
            )
        } else {
            report.topClusters.forEachIndexed { idx, cluster ->
                Surface(
                    onClick = {
                        onShowEducation(
                            MistakeEducationTopic(
                                title = "${cluster.colorLabelTr} • ${cluster.rootCauseLabelTr}",
                                badgeText = "${cluster.occurrences} tekrar • ${cluster.moveWindowTr}",
                                whatIsIt = "${cluster.openingFamilyTr} yapısında ${cluster.moveWindowTr} aralığında düzenli tekrarlanan örüntü kümesidir.",
                                whyInYourGames = cluster.headlineTr,
                                howToImprove = cluster.actionHintTr
                            )
                        )
                    },
                    color = LichessSurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("pattern_cluster_$idx")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}. ${cluster.colorLabelTr} • ${cluster.openingFamilyTr}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                color = EvalBlunderRedSoft,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "${cluster.occurrences}× • ${cluster.moveWindowTr}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = EvalBlunderRed,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = cluster.headlineTr,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }
            }
        }
    }
}

// ──────────────────────────────────────────────────────────────────────────────
// Phase Scorecard #1: Opening Sub-Type 0-100 Scorecard
// ──────────────────────────────────────────────────────────────────────────────
@Composable
fun OpeningSubTypesCard(
    stats: List<OpeningSubTypeStat>,
    trends20v50: Map<String, TrendBadge> = emptyMap(),
    onShowEducation: (MistakeEducationTopic) -> Unit = {}
) {
    val hasScores = remember(stats) { stats.any { it.score != null } }
    val avgScore = remember(stats) {
        val scored = stats.mapNotNull { it.score }
        if (scored.isEmpty()) null else scored.average().roundToInt()
    }
    val weakest = remember(stats) { stats.minByOrNull { it.score ?: Int.MAX_VALUE }?.takeIf { it.score != null } }

    ChartCardContainer(
        title = "Açılış Alt-Tür Karnesi",
        subtitle = "Merkez, Gelişim, Rok, Teori ve Erken Taktik (0–100)",
        leadingIcon = { AnimatedOpeningBookIcon(tint = ActionBlueAccent, contentDescription = null) },
        badgeText = avgScore?.let { "Ort. $it/100" },
        badgeColor = scoreColor(avgScore),
        staggerIndex = 0,
        testTag = "opening_subtypes_card",
        onInfoClick = {
            val summary = if (avgScore != null) {
                "Açılış alt-tür genel puanın $avgScore/100. En zayıf boyut: ${weakest?.labelTr ?: "—"} (${weakest?.score ?: 0}/100)."
            } else {
                "Yeterli analiz edilmiş veri yok — maç taraması yapıldığında 5 açılış boyutu 0–100 olarak hesaplanır."
            }
            onShowEducation(
                MistakeEducationTopic(
                    title = "Açılış Alt-Tür Karnesi",
                    badgeText = avgScore?.let { "$it/100" } ?: "Veri Bekleniyor",
                    whatIsIt = "İlk 12 hamledeki performansını Merkez Kontrolü, Taş Gelişim Hızı, Şah Güvenliği, Teori Uyumu ve Erken Taktik olmak üzere 5 boyutta 0–100 puanlar.",
                    whyInYourGames = summary,
                    howToImprove = weakest?.adviceTr ?: "Maçlarını toplu analiz ettikten sonra en düşük puanlı satıra dokunarak odaklı çalışma planını görebilirsin."
                )
            )
        }
    ) {
        if (!hasScores) {
            InsufficientScorecardDataBanner("Açılış karnesi için yeterli analiz edilmiş veri yok.")
        } else {
            stats.forEach { st ->
                val isWeakest = weakest?.key == st.key && (st.score ?: 100) < 82
                val trend = trends20v50[st.key]
                PhaseScorecardRow(
                    label = st.labelTr,
                    score = st.score,
                    metaText = "${st.mistakeCount} hata • -${st.avgCpLoss}cp",
                    isWeakest = isWeakest,
                    isLowSample = st.isLowSample,
                    trendBadge = trend,
                    testTag = "opening_sub_${st.key}",
                    onClick = { onShowEducation(MistakeEducationCatalog.forOpeningSubType(st, trend)) }
                )
            }
            weakest?.let { w ->
                CoachingTipFooter("Öncelikli Açılış Odak Alanı (${w.labelTr}): ${w.adviceTr}")
            }
        }
    }
}

// ──────────────────────────────────────────────────────────────────────────────
// Phase Scorecard #2: Middlegame Sub-Type 0-100 Scorecard
// ──────────────────────────────────────────────────────────────────────────────
@Composable
fun MiddlegameSubTypesCard(
    stats: List<MiddlegameSubTypeStat>,
    trends20v50: Map<String, TrendBadge> = emptyMap(),
    onShowEducation: (MistakeEducationTopic) -> Unit = {}
) {
    val hasScores = remember(stats) { stats.any { it.score != null } }
    val avgScore = remember(stats) {
        val scored = stats.mapNotNull { it.score }
        if (scored.isEmpty()) null else scored.average().roundToInt()
    }
    val weakest = remember(stats) { stats.minByOrNull { it.score ?: Int.MAX_VALUE }?.takeIf { it.score != null } }

    ChartCardContainer(
        title = "Oyun Ortası Alt-Tür Karnesi",
        subtitle = "Taktik, Aktivite, Piyon, Denge ve Değişim (0–100)",
        leadingIcon = { AnimatedMiddlegameSwordsIcon(tint = WalnutGold, contentDescription = null) },
        badgeText = avgScore?.let { "Ort. $it/100" },
        badgeColor = scoreColor(avgScore),
        staggerIndex = 1,
        testTag = "middlegame_subtypes_card",
        onInfoClick = {
            val summary = if (avgScore != null) {
                "Oyun ortası genel puanın $avgScore/100. En çok puan kaybedilen boyut: ${weakest?.labelTr ?: "—"} (${weakest?.score ?: 0}/100)."
            } else {
                "Yeterli analiz edilmiş veri yok — maç taraması yapıldığında 5 oyun ortası boyutu 0–100 olarak hesaplanır."
            }
            onShowEducation(
                MistakeEducationTopic(
                    title = "Oyun Ortası Alt-Tür Karnesi",
                    badgeText = avgScore?.let { "$it/100" } ?: "Veri Bekleniyor",
                    whatIsIt = "Oyun ortasındaki karar kaliteni Taktik Fırsatlar, Taş Koordinasyonu, Piyon Yönetimi, Saldırı/Savunma Dengesi ve Taş Değişim Kalitesi üzerinden 0–100 ölçer.",
                    whyInYourGames = summary,
                    howToImprove = weakest?.adviceTr ?: "Her alt-tür satırına dokunarak 3 adımlı oyun ortası geliştirme rehberini inceleyebilirsin."
                )
            )
        }
    ) {
        if (!hasScores) {
            InsufficientScorecardDataBanner("Oyun ortası karnesi için yeterli analiz edilmiş veri yok.")
        } else {
            stats.forEach { st ->
                val isWeakest = weakest?.key == st.key && (st.score ?: 100) < 82
                val trend = trends20v50[st.key]
                PhaseScorecardRow(
                    label = st.labelTr,
                    score = st.score,
                    metaText = "${st.mistakeCount} hata • -${st.avgCpLoss}cp",
                    isWeakest = isWeakest,
                    isLowSample = st.isLowSample,
                    trendBadge = trend,
                    testTag = "middlegame_sub_${st.key}",
                    onClick = { onShowEducation(MistakeEducationCatalog.forMiddlegameSubType(st, trend)) }
                )
            }
            weakest?.let { w ->
                CoachingTipFooter("Öncelikli Oyun Ortası Odak Alanı (${w.labelTr}): ${w.adviceTr}")
            }
        }
    }
}

// ──────────────────────────────────────────────────────────────────────────────
// Phase Scorecard #3: Endgame Sub-Type 0-100 Scorecard
// ──────────────────────────────────────────────────────────────────────────────
@Composable
fun EndgameSubTypesCard(
    stats: List<EndgameSubTypeStat>,
    trends20v50: Map<String, TrendBadge> = emptyMap(),
    onShowEducation: (MistakeEducationTopic) -> Unit = {}
) {
    val avgScore = remember(stats) {
        val scored = stats.mapNotNull { it.score }
        if (scored.isEmpty()) null else scored.average().roundToInt()
    }
    val weakest = remember(stats) { stats.minByOrNull { it.score ?: Int.MAX_VALUE }?.takeIf { it.score != null } }

    ChartCardContainer(
        title = "Oyun Sonu Alt-Tür Karnesi",
        subtitle = "Piyon, Kale, Hafif Taş, Vezir & Kazanç Çevirme (0–100)",
        leadingIcon = { AnimatedEndgameCrownIcon(tint = EvalGoodGreen, contentDescription = null) },
        badgeText = avgScore?.let { "Ort. $it/100" },
        badgeColor = scoreColor(avgScore),
        staggerIndex = 2,
        testTag = "endgame_subtypes_card",
        onInfoClick = {
            val summary = if (avgScore != null) {
                "Oyun sonu alt-tür ortalaman $avgScore/100 (${stats.size} kategori). En zayıf alan: ${weakest?.subTypeLabel ?: "—"} (${weakest?.score ?: 0}/100)."
            } else {
                "Yeterli oyun sonu verisi yok — analiz edilen maçların oyun sonu fazına ulaştıkça dinamik puanlar oluşur."
            }
            onShowEducation(
                MistakeEducationTopic(
                    title = "Oyun Sonu Alt-Tür Karnesi",
                    badgeText = avgScore?.let { "$it/100" } ?: "Veri Bekleniyor",
                    whatIsIt = "Piyon, Kale, Fil/At, Vezir oyun sonları ve +2.0 üstünlüğü kazanca çevirme becerini gerçek maç kayıtlarına göre 0–100 puanlar.",
                    whyInYourGames = summary,
                    howToImprove = weakest?.adviceTr?.ifBlank { null }
                        ?: "Oyun sonunda şahını merkeze yürüt, geçer piyonlarını aktif kaleyle destekle."
                )
            )
        }
    ) {
        if (stats.isEmpty()) {
            InsufficientScorecardDataBanner("Oyun sonu karnesi için yeterli analiz edilmiş veri yok.")
        } else {
            stats.take(7).forEach { st ->
                val isWeakest = weakest?.subTypeLabel == st.subTypeLabel && (st.score ?: 100) < 82
                val meta = if (st.subTypeLabel.contains("Kazanca Çevirme", ignoreCase = true)) {
                    "${st.gamesOrMistakes} fırsat"
                } else {
                    "${st.gamesOrMistakes} hata • -${st.avgCpLoss}cp"
                }
                val trend = trends20v50[st.subTypeLabel]
                PhaseScorecardRow(
                    label = st.subTypeLabel,
                    score = st.score,
                    metaText = meta,
                    isWeakest = isWeakest,
                    isLowSample = st.isLowSample,
                    trendBadge = trend,
                    testTag = "endgame_sub_${st.subTypeLabel}",
                    onClick = { onShowEducation(MistakeEducationCatalog.forEndgameSubType(st, trend)) }
                )
            }
            weakest?.let { w ->
                if (w.adviceTr.isNotBlank()) {
                    CoachingTipFooter("Öncelikli Oyun Sonu Odak Alanı (${w.subTypeLabel}): ${w.adviceTr}")
                }
            }
        }
    }
}

@Composable
private fun PhaseScorecardRow(
    label: String,
    score: Int?,
    metaText: String,
    isWeakest: Boolean,
    isLowSample: Boolean = false,
    trendBadge: TrendBadge? = null,
    testTag: String,
    onClick: () -> Unit
) {
    val tint = scoreColor(score)
    val animatedProgress by animateFloatAsState(
        targetValue = ((score ?: 0) / 100f).coerceIn(0.04f, 1f),
        animationSpec = AppMotion.iosFloatTween(420),
        label = "scorecardBar_$testTag"
    )
    Surface(
        onClick = onClick,
        color = LichessSurfaceElevated,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (trendBadge != null && trendBadge.hasTrend && trendBadge.direction != TrendDirection.STABLE) {
                    val improving = trendBadge.direction == TrendDirection.IMPROVING
                    val tColor = if (improving) EvalGoodGreen else EvalBlunderRed
                    Surface(
                        color = tColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (improving) "%${abs(trendBadge.changePct)}↓" else "+%${trendBadge.changePct}↑",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = tColor,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                } else if (isLowSample) {
                    Surface(
                        color = ActionBlueAccent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = com.example.core.chess.MistakeEducationCatalog.LOW_SAMPLE_LABEL_TR,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ActionBlueAccent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                } else if (isWeakest) {
                    Surface(
                        color = EvalBlunderRedSoft,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "Odak",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = EvalBlunderRed,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = metaText,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.5.sp,
                    color = TextMuted
                )
                Surface(
                    color = tint.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(7.dp)
                ) {
                    Text(
                        text = score?.let { "$it" } ?: "—",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = tint,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            LinearProgressIndicator(
                progress = { animatedProgress },
                color = tint,
                trackColor = LichessSurfaceHighest,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        }
    }
}

// ──────────────────────────────────────────────────────────────────────────────
// #14: 5-Band Opponent Rating Matrix
// ──────────────────────────────────────────────────────────────────────────────
@Composable
fun RatingBandsMatrixCard(
    bands: List<RatingBandStat>,
    onShowEducation: (MistakeEducationTopic) -> Unit = {}
) {
    if (bands.isEmpty()) return

    ChartCardContainer(
        title = "Rakip Puan Bandı Matrisi",
        subtitle = "-200+ ile +200+ arası skor ve en sık hata",
        testTag = "rating_bands_card",
        onInfoClick = {
            val toughest = bands.minByOrNull { it.winPct }
            val summary = toughest?.let {
                "En düşük kazanma oranın ${it.bandLabel} bandında (%${it.winPct}, ${it.gamesPlayed} maç)."
            } ?: "5 Elo bandındaki performansın hesaplandı."
            onShowEducation(MistakeEducationCatalog.forStatCard("rating_bands", summary))
        }
    ) {
        bands.forEach { b ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${b.bandLabel} (${b.gamesPlayed}m)", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Text(
                        text = "G %${b.winPct} • B %${b.drawPct} • M %${b.lossPct}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = TextMuted
                    )
                }
                MiniStackedBar(
                    segments = listOf(
                        b.winPct.toFloat() to EvalGoodGreen,
                        b.drawPct.toFloat() to TextMuted,
                        b.lossPct.toFloat() to EvalBlunderRed
                    ),
                    modifier = Modifier.fillMaxWidth().height(8.dp)
                )
                b.topMistakeCategory?.let { cat ->
                    Text("En sık hata: $cat", fontSize = 10.sp, color = WalnutGold)
                }
            }
        }
    }
}

// ──────────────────────────────────────────────────────────────────────────────
// #15: Queen Trade & Piece Exchange Quality Impact
// ──────────────────────────────────────────────────────────────────────────────
@Composable
fun TradeImpactCard(
    queenTrade: QueenTradeInsight,
    exchangeQuality: ExchangeQualityInsight,
    onShowEducation: (MistakeEducationTopic) -> Unit = {}
) {
    if (queenTrade.buckets.isEmpty() && exchangeQuality.rows.isEmpty()) return

    ChartCardContainer(
        title = "Vezir & Taş Değişimi Etkisi",
        subtitle = "Değişim zamanı ve taş bazlı kalite kaybı",
        leadingIcon = { AnimatedEvalScaleIcon(tint = ActionBlueAccent, contentDescription = null) },
        staggerIndex = 1,
        testTag = "trade_impact_card",
        onInfoClick = {
            val summary = "Vezir değişimi incelenen ${queenTrade.analyzedGamesCount} maç ve ${exchangeQuality.totalTradeMistakes} taş değişimi hatası (ort. -${exchangeQuality.avgCpLoss} cp) ölçüldü."
            onShowEducation(MistakeEducationCatalog.forStatCard("trade_impact", summary))
        }
    ) {
        if (queenTrade.buckets.isNotEmpty()) {
            Text("Vezir Değişimi Zamanı", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = TextPrimary)
            queenTrade.buckets.forEach { b ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${b.labelTr} (${b.gamesPlayed}m)", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                        Text("G %${b.winPct} • B %${b.drawPct} • M %${b.lossPct}", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = TextMuted)
                    }
                    MiniStackedBar(
                        segments = listOf(
                            b.winPct.toFloat() to EvalGoodGreen,
                            b.drawPct.toFloat() to TextMuted,
                            b.lossPct.toFloat() to EvalBlunderRed
                        ),
                        modifier = Modifier.fillMaxWidth().height(7.dp)
                    )
                }
            }
        }

        if (exchangeQuality.rows.isNotEmpty()) {
            if (queenTrade.buckets.isNotEmpty()) HorizontalDivider(color = LichessBorder)
            Text("Taş Değişimi Hata Kaybı", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = TextPrimary)
            exchangeQuality.rows.take(5).forEach { r ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${r.pieceSymbol} ${r.pieceNameTr} (${r.tradeMistakes} alış)", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    val col = if (r.qualityLabelTr == "Kritik") EvalBlunderRed else if (r.qualityLabelTr == "Dikkat") EvalMistakeOrange else EvalGoodGreen
                    Text("-${r.avgCpLoss}cp • ${r.qualityLabelTr}", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = col)
                }
            }
        }

        val tip = queenTrade.adviceTr.ifBlank { exchangeQuality.adviceTr }
        if (tip.isNotBlank()) CoachingTipFooter(tip)
    }
}
