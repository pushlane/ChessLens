package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.chess.AdvantageMetrics
import com.example.core.chess.CategorySeverityTrendRow
import com.example.core.chess.DominoTiltSummary
import com.example.core.chess.MistakeCategoryGroup
import com.example.core.chess.PhaseMistakeStat
import com.example.core.chess.PieceMistakeStat
import com.example.core.chess.TrendBadge
import com.example.core.chess.TrendDirection
import com.example.ui.components.ActionTooltipBox
import com.example.ui.components.AnimatedBlunderAlertIcon
import com.example.ui.components.AnimatedProfileShieldIcon
import com.example.ui.components.MistakeEducationCatalog
import com.example.ui.components.MistakeEducationTopic
import com.example.ui.theme.ActionBlueAccent
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.EvalGoodGreenSoft
import com.example.ui.theme.EvalInaccuracyAmber
import com.example.ui.theme.EvalMistakeOrange
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessRoseContainer
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.LichessSurfaceHighest
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.WalnutGold
import kotlin.math.abs

// ──────────────────────────────────────────────────────────────────────────────
// #1 + #19: Stacked ??/?/?! Severity Bar + Trend Arrow + Direct Action Bridge
// ──────────────────────────────────────────────────────────────────────────────
@Composable
fun CategorySeverityTrendCard(
    rows: List<CategorySeverityTrendRow>,
    selectedCategoryKey: String?,
    onSelectCategory: (String) -> Unit,
    onPracticeBatch5: (String) -> Unit,
    onOpenLichessTheme: (String) -> Unit,
    onShowEducation: (MistakeEducationTopic) -> Unit = {},
    dominoTilt: DominoTiltSummary = DominoTiltSummary(),
    categoryTrends20v50: Map<String, TrendBadge> = emptyMap(),
    masteredRevengeByCategory: Map<String, Int> = emptyMap()
) {
    var selectedGroup by remember { mutableStateOf<MistakeCategoryGroup?>(null) }
    var showAllCategories by remember { mutableStateOf(false) }

    val availableGroups = remember(rows) {
        MistakeCategoryGroup.entries.filter { grp -> rows.any { it.category.group == grp } }
    }
    val filteredRows = remember(rows, selectedGroup) {
        if (selectedGroup == null) rows else rows.filter { it.category.group == selectedGroup }
    }
    val rareOtherRows = remember(filteredRows) {
        if (filteredRows.size <= 6) emptyList()
        else filteredRows.drop(6).filter { it.totalCount < 3 }
    }
    val shown = remember(filteredRows, showAllCategories) {
        if (showAllCategories) filteredRows else filteredRows.take(6)
    }
    val maxImpact = remember(filteredRows) {
        val topImp = filteredRows.maxOfOrNull { it.impactWinDropPerGame } ?: 0f
        if (topImp > 0.01f) topImp else (filteredRows.maxOfOrNull { it.totalCount } ?: 1).toFloat().coerceAtLeast(1f)
    }
    val useImpactScale = remember(filteredRows) {
        filteredRows.any { it.impactWinDropPerGame > 0.01f }
    }

    ChartCardContainer(
        title = "En Çok Puan Kaybettiren Hatalar",
        subtitle = "Etkiye göre sıralı (${rows.size} tür) • Ham sayılar için (i) ikonuna dokun",
        leadingIcon = { AnimatedBlunderAlertIcon(tint = EvalBlunderRed, contentDescription = null) },
        staggerIndex = 0,
        testTag = "category_severity_trend_card",
        onInfoClick = {
            onShowEducation(
                MistakeEducationCatalog.forStatCard(
                    "kpi_total_mistakes",
                    "Analiz edilen maçlarında 30 satranç kategorisi içinde ${rows.size} farklı hata türü etki sırasına (maç başı kazanma şansı kaybı) göre dizildi. Her satırdaki (i) ikonuna dokunarak ham sayıları ve 3 adımlı rehberi görebilirsin."
                )
            )
        }
    ) {
        if (availableGroups.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedGroup == null,
                    onClick = {
                        selectedGroup = null
                        showAllCategories = false
                    },
                    label = { Text("Tümü (${rows.size})", fontSize = 11.sp) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
                availableGroups.forEach { grp ->
                    val grpCount = rows.count { it.category.group == grp }
                    FilterChip(
                        selected = selectedGroup == grp,
                        onClick = {
                            selectedGroup = if (selectedGroup == grp) null else grp
                            showAllCategories = false
                        },
                        label = { Text("${grp.labelTr} ($grpCount)", fontSize = 11.sp) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
        }

        shown.forEachIndexed { rowIdx, row ->
            val isSelected = selectedCategoryKey == row.category.key
            val rowMetric = if (useImpactScale) row.impactWinDropPerGame else row.totalCount.toFloat()
            val barWidthFrac = (rowMetric / maxImpact).coerceIn(0.12f, 1f)
            val primaryMetricText = if (row.impactWinDropPerGame > 0.01f) {
                "-${com.example.core.chess.MistakeEducationCatalog.formatDecimalTr(row.impactWinDropPerGame.toDouble(), 1)}%/maç"
            } else {
                "-${row.avgCpLoss}cp"
            }
            val isTopWeakest = rowIdx < 2 && selectedGroup == null

            Surface(
                onClick = { onSelectCategory(row.category.key) },
                color = if (isSelected) LichessRoseContainer else LichessSurfaceElevated,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cat_bar_${row.category.key}")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ActionTooltipBox(
                        title = row.labelTr,
                        description = "Kontrol Sorusu: ${row.category.checkQuestion}\nÖneri: ${row.category.shortAdvice}",
                        autoDismissMs = 5500L,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = row.labelTr,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        val badge20v50 = categoryTrends20v50[row.category.key]
                        val masteredCount = masteredRevengeByCategory[row.category.key] ?: 0
                        if (row.isLowSample) {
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
                        } else if (masteredCount > 0) {
                            Surface(
                                color = EvalGoodGreenSoft,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "✓ Kapatılan ($masteredCount)",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = EvalGoodGreen,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (badge20v50 != null && badge20v50.hasTrend && badge20v50.direction != TrendDirection.STABLE) {
                            val improved = badge20v50.direction == TrendDirection.IMPROVING
                            val tColor = if (improved) EvalGoodGreen else EvalBlunderRed
                            Surface(
                                color = tColor.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        imageVector = if (improved) Icons.AutoMirrored.Filled.TrendingDown
                                        else Icons.AutoMirrored.Filled.TrendingUp,
                                        contentDescription = if (improved) "Azaldı" else "Arttı",
                                        tint = tColor,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = if (improved) "%${abs(badge20v50.changePct)}↓" else "+%${badge20v50.changePct}↑",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = tColor
                                    )
                                }
                            }
                        } else if (row.hasTrend && row.trendDeltaPct != 0) {
                            val improved = row.trendDeltaPct < 0
                            val tColor = if (improved) EvalGoodGreen else EvalBlunderRed
                            Surface(
                                color = tColor.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        imageVector = if (improved) Icons.AutoMirrored.Filled.TrendingDown
                                        else Icons.AutoMirrored.Filled.TrendingUp,
                                        contentDescription = if (improved) "Azaldı" else "Arttı",
                                        tint = tColor,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = if (row.trendDeltaPct > 0) "+${row.trendDeltaPct}%" else "${row.trendDeltaPct}%",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = tColor
                                    )
                                }
                            }
                        }
                        Text(
                            text = primaryMetricText,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) EvalGoodGreen else TextPrimary
                        )
                        IconButton(
                            onClick = {
                                onShowEducation(
                                    MistakeEducationCatalog.forCategory(
                                        category = row.category,
                                        totalCount = row.totalCount,
                                        blunderCount = row.blunderCount,
                                        avgCpLoss = row.avgCpLoss,
                                        sharePct = row.sharePct,
                                        psychologySummary = dominoTilt.byCategory[row.category.key],
                                        dominoTilt = dominoTilt,
                                        trendBadge = badge20v50,
                                        masteredRevengeCount = masteredCount
                                    )
                                )
                            },
                            modifier = Modifier.testTag("cat_info_${row.category.key}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = "${row.labelTr} hakkında eğitim penceresini aç",
                                tint = TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Proportional stacked severity bar scaled by total count
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(LichessSurfaceHighest)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(barWidthFrac)
                                .fillMaxHeight()
                        ) {
                            MiniStackedBar(
                                segments = listOf(
                                    row.blunderCount.toFloat() to EvalBlunderRed,
                                    row.mistakeCount.toFloat() to EvalMistakeOrange,
                                    row.inaccuracyCount.toFloat() to EvalInaccuracyAmber
                                ),
                                modifier = Modifier.fillMaxWidth().fillMaxHeight()
                            )
                        }
                    }

                    // Clean single-line secondary hint (raw ??/?/?! details live inside the (i) popup)
                    if (isTopWeakest) {
                        Text(
                            text = "Öncelikli çalışma alanı • Detay için (i) ikonuna dokun",
                            style = MaterialTheme.typography.labelSmall,
                            color = WalnutGold
                        )
                    }
                        }
                    }

                    // #19 Action Bridge: Direct "5 Örneğini Çöz" + "Lichess Teması"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ActionTooltipBox(
                            title = "5 Örneğini Çöz",
                            description = "Bu hata türünden en yüksek kayıplı 5 pozisyonu arka arkaya pratik olarak açar.",
                            modifier = Modifier.weight(1f)
                        ) {
                            Button(
                                onClick = { onPracticeBatch5(row.category.key) },
                                enabled = row.playableCount > 0,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EvalGoodGreen,
                                    contentColor = Color(0xFF062111),
                                    disabledContainerColor = LichessSurfaceHighest,
                                    disabledContentColor = TextMuted
                                ),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("practice_batch_${row.category.key}")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isTopWeakest) "Rövanş Bulmacası Çöz"
                                    else if (row.playableCount >= 5) "5 Örneğini Çöz" else "${row.playableCount} Örnek Çöz",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        ActionTooltipBox(
                            title = "İlgili Lichess Teması",
                            description = "Lichess bulmacalarında '${row.themeLabelTr}' temasını doğrudan açar.",
                            modifier = Modifier.weight(1f)
                        ) {
                            OutlinedButton(
                                onClick = { onOpenLichessTheme(row.themeKey) },
                                border = BorderStroke(1.dp, ActionBlueAccent.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ActionBlueAccent),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("jump_theme_${row.category.key}")
                            ) {
                                Text(
                                    text = row.themeLabelTr,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.width(3.dp))
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }

        if (filteredRows.size > 6) {
            OutlinedButton(
                onClick = { showAllCategories = !showAllCategories },
                border = BorderStroke(1.dp, LichessBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("toggle_all_mistake_categories_btn")
            ) {
                val otherLabel = if (rareOtherRows.isNotEmpty()) {
                    "Diğer (${filteredRows.size - 6} tür, ${rareOtherRows.size} nadir)"
                } else {
                    "Tüm ${filteredRows.size} Hata Türünü Göster"
                }
                Text(
                    text = if (showAllCategories) "Daha Az Göster" else otherLabel,
                    color = ActionBlueAccent,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            }
        }
    }
}

// ──────────────────────────────────────────────────────────────────────────────
// #6: Severity × Game Phase 3×3 Heatmap Matrix
// ──────────────────────────────────────────────────────────────────────────────
@Composable
fun PhaseSeverityMatrixCard(
    phaseMistakes: List<PhaseMistakeStat>,
    onShowEducation: (MistakeEducationTopic) -> Unit = {}
) {
    if (phaseMistakes.isEmpty()) return
    val maxCell = remember(phaseMistakes) {
        phaseMistakes.maxOf { maxOf(it.blunderCount, it.mistakeCount, it.inaccuracyCount) }.coerceAtLeast(1)
    }
    val phases = remember(phaseMistakes) {
        val byLabel = phaseMistakes.associateBy { it.phaseLabel }
        listOf("Açılış", "Oyun Ortası", "Oyun Sonu").mapNotNull { label ->
            byLabel[label]?.let { label to it }
        }
    }
    val worstPhase = remember(phaseMistakes) { phaseMistakes.maxByOrNull { it.blunderCount * 3 + it.totalCount } }

    ChartCardContainer(
        title = "Şiddet × Oyun Evresi Matrisi",
        subtitle = "Hangi evrede hangi tip hata yoğunlaşıyor?",
        testTag = "phase_severity_matrix_card",
        onInfoClick = {
            val summary = worstPhase?.let {
                "En yoğun hata kümen ${it.phaseLabel} evresinde (${it.totalCount} hata, ${it.blunderCount} ??, ort. -${it.avgCpLoss} cp)."
            } ?: "Hataların 3 oyun evresine göre sınıflandırıldı."
            onShowEducation(MistakeEducationCatalog.forStatCard("phase_matrix", summary))
        }
    ) {
        // Header Row
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Spacer(modifier = Modifier.weight(1.25f))
            listOf("??" to EvalBlunderRed, "?" to EvalMistakeOrange, "?!" to EvalInaccuracyAmber, "Ort." to WalnutGold)
                .forEach { (hdr, col) ->
                    Text(
                        text = hdr,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = col,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
        }

        phases.forEach { (label, stat) ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (label == "Oyun Ortası") "Orta Oyun" else label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1.25f)
                )
                HeatMatrixCell(stat.blunderCount, maxCell, EvalBlunderRed, Modifier.weight(1f))
                HeatMatrixCell(stat.mistakeCount, maxCell, EvalMistakeOrange, Modifier.weight(1f))
                HeatMatrixCell(stat.inaccuracyCount, maxCell, EvalInaccuracyAmber, Modifier.weight(1f))
                Surface(
                    color = LichessSurfaceElevated,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).height(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "-${stat.avgCpLoss}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = WalnutGold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeatMatrixCell(count: Int, maxCount: Int, baseColor: Color, modifier: Modifier = Modifier) {
    val intensity = if (count == 0) 0.05f else (0.16f + 0.62f * (count.toFloat() / maxCount.toFloat()))
    Surface(
        color = baseColor.copy(alpha = intensity),
        border = BorderStroke(0.6.dp, if (count > 0) baseColor.copy(alpha = 0.55f) else LichessBorder),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier.height(38.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = "$count",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 13.sp,
                fontWeight = if (count > 0) FontWeight.ExtraBold else FontWeight.Normal,
                color = if (count > 0) Color.White else TextMuted
            )
        }
    }
}

// ──────────────────────────────────────────────────────────────────────────────
// #3: Piece-Based Mistake Scorecard
// ──────────────────────────────────────────────────────────────────────────────
@Composable
fun PieceMistakeScorecardCard(
    stats: List<PieceMistakeStat>,
    onShowEducation: (MistakeEducationTopic) -> Unit = {}
) {
    if (stats.isEmpty()) return
    val maxCp = (stats.maxOfOrNull { it.avgCpLoss } ?: 1).coerceAtLeast(1)
    val topPiece = remember(stats) { stats.maxByOrNull { it.avgCpLoss } }

    ChartCardContainer(
        title = "Taş Bazlı Hata Karnesi",
        subtitle = "Hangi taşla ortalama kaç cp kaybediyorsun?",
        testTag = "piece_mistake_card",
        onInfoClick = {
            val summary = topPiece?.let {
                "En yüksek ortalama kayıp ${it.pieceNameTr} hamlelerinde (${it.totalCount} hata, ort. -${it.avgCpLoss} cp)."
            } ?: "Taş bazlı hata dağılımı analiz edildi."
            onShowEducation(MistakeEducationCatalog.forStatCard("piece_scorecard", summary))
        }
    ) {
        stats.forEach { st ->
            val tint = when {
                st.avgCpLoss >= 240 -> EvalBlunderRed
                st.avgCpLoss >= 140 -> EvalMistakeOrange
                else -> ActionBlueAccent
            }
            Surface(
                color = LichessSurfaceElevated,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = tint.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(st.pieceSymbol, fontSize = 20.sp, color = tint)
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${st.pieceNameTr} • ${st.totalCount} hata (${st.blunderCount} ??)",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "-${st.avgCpLoss} cp",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = tint
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (st.avgCpLoss.toFloat() / maxCp.toFloat()).coerceIn(0.08f, 1f) },
                            color = tint,
                            trackColor = LichessSurfaceHighest,
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                        )
                    }
                }
            }
        }
    }
}

// ──────────────────────────────────────────────────────────────────────────────
// #4: Advantage Capitalization (+2.0 -> Win) & Defense Resourcefulness Funnel
// ──────────────────────────────────────────────────────────────────────────────
@Composable
fun AdvantageConversionFunnelCard(
    metrics: AdvantageMetrics,
    onShowEducation: (MistakeEducationTopic) -> Unit = {}
) {
    if (metrics.analyzedGamesChecked == 0) return

    ChartCardContainer(
        title = "Üstünlük Çevirme & Savunma Direnci",
        subtitle = "+2.0 kazanç çevirme ve -2.0 kurtarma hunisi",
        leadingIcon = { AnimatedProfileShieldIcon(tint = EvalGoodGreen, contentDescription = null) },
        staggerIndex = 2,
        testTag = "advantage_funnel_card",
        onInfoClick = {
            val summary = "${metrics.analyzedGamesChecked} analizli maçta +2.0 kazanç çevirme %${metrics.capitalizationPct ?: 0} (${metrics.winningConverted}/${metrics.winningOpportunities}), -2.0 kurtarma %${metrics.resourcefulnessPct ?: 0}."
            onShowEducation(MistakeEducationCatalog.forStatCard("advantage_funnel", summary))
        }
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FunnelMetricTile(
                title = "Kazanç Çevirme",
                subLabel = "+2.0 üstü (${metrics.winningConverted}/${metrics.winningOpportunities})",
                pct = metrics.capitalizationPct,
                tint = EvalGoodGreen,
                modifier = Modifier.weight(1f)
            )
            FunnelMetricTile(
                title = "Savunma Direnci",
                subLabel = "-2.0 altı (${metrics.losingSaved}/${metrics.losingPositions})",
                pct = metrics.resourcefulnessPct,
                tint = ActionBlueAccent,
                modifier = Modifier.weight(1f)
            )
        }
        val tip = when {
            metrics.capitalizationPct != null && metrics.capitalizationPct < 60 ->
                "Üstün konumları bitirmekte puan kaçırıyorsun. +2.0 üstünde riskli hücum yerine taş sadeleştirmeye odaklan."
            metrics.resourcefulnessPct != null && metrics.resourcefulnessPct >= 35 ->
                "Zor konumlarda pes etmeyip iyi direniş gösteriyorsun (${metrics.analyzedGamesChecked} maç incelendi)."
            else ->
                "${metrics.analyzedGamesChecked} analizli maç üzerinden ölçüldü. Daha fazla maç tarandıkça netleşir."
        }
        CoachingTipFooter(tip)
    }
}

@Composable
private fun FunnelMetricTile(
    title: String,
    subLabel: String,
    pct: Int?,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = LichessSurfaceElevated,
        border = BorderStroke(0.8.dp, tint.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1)
            Text(
                text = pct?.let { "%$it" } ?: "—",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = tint
            )
            LinearProgressIndicator(
                progress = { ((pct ?: 0) / 100f).coerceIn(0f, 1f) },
                color = tint,
                trackColor = LichessSurfaceHighest,
                modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp))
            )
            Text(subLabel, style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
