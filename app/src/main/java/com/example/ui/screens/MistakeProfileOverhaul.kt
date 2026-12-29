package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import com.example.ui.components.ActionTooltipBox
import com.example.ui.components.AnimatedSrsLoopIcon
import com.example.ui.components.MistakeEducationCatalog
import com.example.ui.components.MistakeEducationModal
import com.example.ui.components.MistakeEducationTopic
import com.example.ui.components.ScrollToTopPill
import com.example.ui.components.badgePopReveal
import com.example.ui.components.springPressScale
import com.example.ui.components.subtleBreathingHalo
import com.example.ui.theme.AppMotion
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.chess.LichessFullStatsReport
import com.example.core.chess.OpeningPerfRow
import com.example.core.chess.PieceColor
import com.example.core.chess.PlayerInsightsReport
import com.example.data.local.SavedMistakeRecordEntity
import com.example.ui.theme.ActionBlueAccent
import com.example.ui.theme.ActionBluePrimary
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.EvalGoodGreenSoft
import com.example.ui.theme.EvalInaccuracyAmber
import com.example.ui.theme.EvalMistakeOrange
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessOnRose
import com.example.ui.theme.LichessRoseAccent
import com.example.ui.theme.LichessRoseContainer
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.LichessSurfaceHighest
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.WalnutGold
import kotlin.math.roundToInt

/**
 * Completely redesigned, uncluttered, chart-first Mistake Profile & Analytics hub.
 *
 * Anchors every chart to a single consistent dataset across 4 clean tabs:
 *  - `Özet`: Radial Accuracy/Quality Gauge + Top Visual Mistake Bars + 8-Axis Radar + Blindness + Practice list
 *  - `Tekrar`: Clean Anki Spaced Repetition queue
 *  - `Karneler`: Öncelikli Çalışma Odağı + 3'lü Evre Karnesi (Açılış / Oyun Ortası / Oyun Sonu) + Tilt + Rakip Puan Bandı
 *  - `Açılış & Rakip`: Out-of-Book + Trade Impact + Full 500-Game Opening Matrix + Opponent Scouting
 */
@Composable
fun RedesignedMistakeProfileSection(
    savedMistakes: List<SavedMistakeRecordEntity>,
    playerInsights: PlayerInsightsReport,
    lichessStats: LichessFullStatsReport,
    targetElo: Int,
    onUpdateTargetElo: (Int) -> Unit,
    onPracticeMistake: (SavedMistakeRecordEntity) -> Unit,
    onPracticeBatch5: (categoryKey: String) -> Unit = {},
    onExploreOpening: (uciMoves: List<String>, color: PieceColor?) -> Unit = { _, _ -> },
    onOpenGameInAnalysis: (gameId: String) -> Unit = {},
    onClearAllMistakes: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenRepertoireStudio: (() -> Unit)? = null,
    onExportPdf: (() -> Unit)? = null
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0=Özet, 1=Tekrar, 2=Karneler, 3=Açılış
    var selectedCategoryKey by remember { mutableStateOf<String?>(null) }
    var activeEducationTopic by remember { mutableStateOf<MistakeEducationTopic?>(null) }
    val haptics = LocalHapticFeedback.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("redesigned_mistake_profile")
    ) {
        // Pinned 4-pill top navigation bar (stays accessible at ANY scroll depth!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val tabs = listOf(
                "Özet" to "Genel doğruluk, en sık 30 hata türü, 8 eksenli stil radarı ve pratik kuyruğunu gösterir.",
                "Tekrar" to "Aralıklı tekrar (Anki SRS) zamanı gelen eski hatalarını sırayla çözdürür.",
                "Karneler" to "Açılış, Oyun Ortası ve Oyun Sonu 0-100 alt-tür karneleri, tilt ve Elo bant analizlerini gösterir.",
                "Açılış" to "Transpozisyon-güvenli açılış karnesi, kitap dışı hamle ve Kaşif bağlantısını açar."
            )
            tabs.forEachIndexed { idx, (title, help) ->
                val selected = activeTab == idx
                ActionTooltipBox(
                    title = "$title Sekmesi",
                    description = help,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        onClick = {
                            if (!selected) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                activeTab = idx
                            }
                        },
                        color = if (selected) LichessRoseContainer else LichessSurface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .springPressScale(0.95f)
                            .testTag("profile_tab_$idx")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) LichessRoseAccent else TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Independently scrollable tab content with directional slide + ScrollToTopPill
        AnimatedContent(
            targetState = activeTab,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally(AppMotion.iosIntOffsetTween(220)) { dir * it / 4 } +
                    fadeIn(AppMotion.iosFloatTween(180))) togetherWith
                    (slideOutHorizontally(AppMotion.iosIntOffsetTween(180)) { -dir * it / 5 } +
                        fadeOut(AppMotion.iosFloatTween(140)))
            },
            label = "mistakeProfileTabSlide",
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { tab ->
            val scope = rememberCoroutineScope()
            if (tab == 0) {
                val listState = rememberLazyListState()
                val showScrollTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 1 } }
                Box(modifier = Modifier.fillMaxSize()) {
                    CleanMistakeOverviewTab(
                        savedMistakes = savedMistakes,
                        playerInsights = playerInsights,
                        lichessStats = lichessStats,
                        selectedCategoryKey = selectedCategoryKey,
                        onSelectCategory = { key ->
                            selectedCategoryKey = if (selectedCategoryKey == key) null else key
                        },
                        onPracticeMistake = onPracticeMistake,
                        onPracticeBatch5 = onPracticeBatch5,
                        onOpenLichessTheme = {},
                        onShowEducation = { activeEducationTopic = it },
                        onClearAllMistakes = onClearAllMistakes,
                        onJumpToScorecards = { activeTab = 2 },
                        onJumpToOpenings = { activeTab = 3 },
                        onOpenRepertoireStudio = onOpenRepertoireStudio,
                        onExportPdf = onExportPdf,
                        listState = listState
                    )
                    ScrollToTopPill(
                        visible = showScrollTop,
                        onClick = { scope.launch { listState.animateScrollToItem(0) } },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 14.dp, bottom = 14.dp)
                    )
                }
            } else {
                val scrollState = rememberScrollState()
                val showScrollTop by remember { derivedStateOf { scrollState.value > 380 } }
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(horizontal = 16.dp)
                            .padding(top = 4.dp, bottom = 56.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        when (tab) {
                            1 -> CleanSpacedRepetitionTab(
                                savedMistakes = savedMistakes,
                                onPracticeMistake = onPracticeMistake,
                                onShowEducation = { activeEducationTopic = it }
                            )
                            2 -> ChartsAndAnalyticsTab(
                                playerInsights = playerInsights,
                                onShowEducation = { activeEducationTopic = it }
                            )
                            else -> OpeningsAndScoutingTab(
                                playerInsights = playerInsights,
                                lichessStats = lichessStats,
                                onShowEducation = { activeEducationTopic = it },
                                onExploreOpening = onExploreOpening,
                                onOpenGameInAnalysis = onOpenGameInAnalysis,
                                onOpenRepertoireStudio = onOpenRepertoireStudio
                            )
                        }
                    }
                    ScrollToTopPill(
                        visible = showScrollTop,
                        onClick = { scope.launch { scrollState.animateScrollTo(0) } },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 14.dp, bottom = 14.dp)
                    )
                }
            }
        }
    }

    activeEducationTopic?.let { topic ->
        MistakeEducationModal(
            topic = topic,
            onDismiss = { activeEducationTopic = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CleanMistakeOverviewTab(
    savedMistakes: List<SavedMistakeRecordEntity>,
    playerInsights: PlayerInsightsReport,
    lichessStats: LichessFullStatsReport,
    selectedCategoryKey: String?,
    onSelectCategory: (String) -> Unit,
    onPracticeMistake: (SavedMistakeRecordEntity) -> Unit,
    onPracticeBatch5: (String) -> Unit,
    onOpenLichessTheme: (String) -> Unit,
    onShowEducation: (MistakeEducationTopic) -> Unit,
    onClearAllMistakes: () -> Unit,
    onJumpToScorecards: () -> Unit,
    onJumpToOpenings: () -> Unit,
    onOpenRepertoireStudio: (() -> Unit)?,
    onExportPdf: (() -> Unit)?,
    listState: androidx.compose.foundation.lazy.LazyListState
) {
    // Single source of truth derived strictly from `savedMistakes` & `lichessStats`
    val totalMistakes = savedMistakes.size
    val blunderCount = remember(savedMistakes) { savedMistakes.count { it.quality == "BLUNDER" } }
    val mistakeCount = remember(savedMistakes) { savedMistakes.count { it.quality == "MISTAKE" } }
    val inaccuracyCount = remember(savedMistakes) { savedMistakes.count { it.quality == "INACCURACY" } }
    val distinctGamesWithMistakes = remember(savedMistakes) { savedMistakes.map { it.gameId }.distinct().size }
    val avgCpLoss = remember(savedMistakes) {
        if (savedMistakes.isEmpty()) 0 else savedMistakes.map { it.cpLoss }.average().roundToInt()
    }
    val accuracyDisplay = lichessStats.avgAccuracy ?: run {
        if (totalMistakes == 0) 0 else (100 - (avgCpLoss / 8)).coerceIn(45, 96)
    }
    val analyzedGamesShown = maxOf(
        playerInsights.analyzedGamesCount,
        maxOf(lichessStats.analyzedGames, distinctGamesWithMistakes)
    )
    val openingAvg = remember(playerInsights.openingSubTypes) {
        playerInsights.openingSubTypes.mapNotNull { it.score }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
    }
    val middleAvg = remember(playerInsights.middlegameSubTypes) {
        playerInsights.middlegameSubTypes.mapNotNull { it.score }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
    }
    val endAvg = remember(playerInsights.endgameSubTypes) {
        playerInsights.endgameSubTypes.mapNotNull { it.score }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
    }
    val topWeakOpenings = remember(lichessStats) {
        lichessStats.worstOpenings.ifEmpty {
            lichessStats.allOpenings.sortedBy { it.bayesianScorePct }
        }.take(2)
    }
    val filteredList = remember(savedMistakes, selectedCategoryKey) {
        val base = if (selectedCategoryKey != null) {
            savedMistakes.filter { it.categoryKey == selectedCategoryKey }
        } else savedMistakes
        base.sortedByDescending { it.winDropPct.takeIf { w -> w > 0f } ?: (it.cpLoss / 10f) }.take(8)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 56.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Compact Summary Card
        item(key = "overview_summary", contentType = "summary") {
            Surface(
                color = LichessSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AccuracyRingGauge(
                            percent = accuracyDisplay,
                            label = if (lichessStats.avgAccuracy != null) "Doğruluk" else "Sağlamlık",
                            modifier = Modifier
                                .size(88.dp)
                                .badgePopReveal(accuracyDisplay)
                                .clip(CircleShape)
                                .clickable {
                                    onShowEducation(
                                        MistakeEducationCatalog.forStatCard(
                                            "kpi_accuracy",
                                            "$analyzedGamesShown analizli maç üzerinden ölçülen ortalama doğruluk skorun %$accuracyDisplay."
                                        )
                                    )
                                }
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Hata Özeti", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = TextPrimary)
                                if (savedMistakes.isNotEmpty()) {
                                    IconButton(
                                        onClick = onClearAllMistakes,
                                        modifier = Modifier.testTag("clear_all_mistakes_btn")
                                    ) {
                                        Icon(Icons.Filled.DeleteSweep, contentDescription = "Tüm hataları temizle", tint = TextMuted)
                                    }
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CleanKpiBox(
                                    label = "Maç",
                                    value = "$analyzedGamesShown",
                                    tint = ActionBlueAccent,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        onShowEducation(
                                            MistakeEducationCatalog.forStatCard(
                                                "kpi_games",
                                                "Şu an tüm grafikler ve karneler $analyzedGamesShown analizli Lichess maçından besleniyor."
                                            )
                                        )
                                    }
                                )
                                CleanKpiBox(
                                    label = "Hata",
                                    value = "$totalMistakes",
                                    tint = EvalMistakeOrange,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        onShowEducation(
                                            MistakeEducationCatalog.forStatCard(
                                                "kpi_total_mistakes",
                                                "Toplam $totalMistakes kayıtlı hata: $blunderCount ??, $mistakeCount ?, $inaccuracyCount ?!."
                                            )
                                        )
                                    }
                                )
                                CleanKpiBox(
                                    label = "Kayıp",
                                    value = "${avgCpLoss}cp",
                                    tint = EvalBlunderRed,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        onShowEducation(
                                            MistakeEducationCatalog.forStatCard(
                                                "kpi_avg_cp",
                                                "Hata yaptığın hamlelerde ortalama -${avgCpLoss} santipiyon kayıp yaşanıyor."
                                            )
                                        )
                                    }
                                )
                            }
                        }
                    }

                    if (totalMistakes > 0) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            StackedBarCanvas(
                                segments = listOf(
                                    blunderCount.toFloat() to EvalBlunderRed,
                                    mistakeCount.toFloat() to EvalMistakeOrange,
                                    inaccuracyCount.toFloat() to EvalInaccuracyAmber
                                ),
                                modifier = Modifier.fillMaxWidth().height(9.dp)
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                SeverityLegendDot("Büyük Hata (??)", blunderCount, EvalBlunderRed)
                                SeverityLegendDot("Hata (?)", mistakeCount, EvalMistakeOrange)
                                SeverityLegendDot("Zayıf (?!)", inaccuracyCount, EvalInaccuracyAmber)
                            }
                        }
                    }

                    if (playerInsights.corruptGamesSkipped > 0) {
                        Text(
                            text = "Not: Bozuk verili ${playerInsights.corruptGamesSkipped} maç güvenle atlandı.",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }

                    if (playerInsights.masteredRevengeCount > 0) {
                        Surface(
                            color = EvalGoodGreenSoft,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().testTag("closed_blind_spot_banner")
                        ) {
                            Text(
                                text = "✓ Kapatılan Kör Nokta: ${playerInsights.masteredRevengeCount} rövanş pozisyonunda 3 farklı günde ipuçsuz ustalaştın",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = EvalGoodGreen,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }

                    if (onExportPdf != null) {
                        OutlinedButton(
                            onClick = onExportPdf,
                            border = BorderStroke(1.dp, ActionBlueAccent.copy(alpha = 0.55f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("overview_export_pdf_btn")
                        ) {
                            Text("PDF Koçluk Raporu Oluştur", color = ActionBlueAccent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (savedMistakes.isEmpty()) {
            item(key = "overview_empty", contentType = "empty") {
                Surface(
                    color = LichessSurface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Henüz kayıtlı hata yok", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text(
                            text = "Ana sayfadaki hızlı toplu tarama veya Analiz sekmesinden maçlarını taradığında hata grafiğin otomatik oluşur.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }
            }
            return@LazyColumn
        }

        // 2. Compact 3-Phase Report Card
        item(key = "overview_phase_strip", contentType = "phase_strip") {
            Surface(
                onClick = onJumpToScorecards,
                color = LichessSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("overview_three_phase_card")
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("3'lü Evre Karnesi", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text("Detay →", style = MaterialTheme.typography.labelSmall, color = ActionBlueAccent, fontWeight = FontWeight.SemiBold)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CleanKpiBox("Açılış", openingAvg?.let { "$it" } ?: "—", scoreColor(openingAvg), Modifier.weight(1f))
                        CleanKpiBox("Orta Oyun", middleAvg?.let { "$it" } ?: "—", scoreColor(middleAvg), Modifier.weight(1f))
                        CleanKpiBox("Oyun Sonu", endAvg?.let { "$it" } ?: "—", scoreColor(endAvg), Modifier.weight(1f))
                    }
                }
            }
        }

        // 3. Impact-ranked mistake categories
        if (playerInsights.extended.categoryTrends.isNotEmpty()) {
            item(key = "overview_category_trends", contentType = "trends") {
                CategorySeverityTrendCard(
                    rows = playerInsights.extended.categoryTrends,
                    selectedCategoryKey = selectedCategoryKey,
                    onSelectCategory = onSelectCategory,
                    onPracticeBatch5 = onPracticeBatch5,
                    onOpenLichessTheme = onOpenLichessTheme,
                    onShowEducation = onShowEducation,
                    dominoTilt = playerInsights.dominoTilt,
                    categoryTrends20v50 = playerInsights.patternClusters.categoryTrends20v50,
                    masteredRevengeByCategory = playerInsights.masteredRevengeByCategory
                )
            }
        }

        // 4. Brief Clock/Tilt & Last-20 Trend note (if available)
        val hasTiltNote = playerInsights.dominoTilt.summarySentenceTr.isNotBlank() ||
            playerInsights.tiltInsight.verdictTr.isNotBlank()
        if (hasTiltNote) {
            item(key = "overview_tilt_note", contentType = "note") {
                Surface(
                    onClick = onJumpToScorecards,
                    color = LichessSurface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Zaman & Tilt Özeti", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = WalnutGold)
                        Text(
                            text = playerInsights.dominoTilt.summarySentenceTr.ifBlank { playerInsights.tiltInsight.verdictTr },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }
            }
        }

        // 5. Compact Opening Summary Card
        if (topWeakOpenings.isNotEmpty()) {
            item(key = "overview_openings_compact", contentType = "openings") {
                Surface(
                    color = LichessSurface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().testTag("overview_weak_openings_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("En Çok Puan Kaybettiğin Açılışlar", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text(
                                text = "Tümü →",
                                style = MaterialTheme.typography.labelSmall,
                                color = ActionBlueAccent,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable {
                                    if (onOpenRepertoireStudio != null) onOpenRepertoireStudio() else onJumpToOpenings()
                                }
                            )
                        }
                        topWeakOpenings.forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${row.eco} ${row.name}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                Text(
                                    text = "%${row.scorePct} • ${row.games}m",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (row.scorePct <= 42) EvalBlunderRed else WalnutGold
                                )
                            }
                        }
                    }
                }
            }
        }

        // Priority Mistakes List header + items
        item(key = "overview_priority_header", contentType = "header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (selectedCategoryKey != null) "Seçili Kategori Hataları" else "Öncelikli Hataların",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text("${filteredList.size} pozisyon", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
        }

        items(
            items = filteredList,
            key = { "mistake_${it.id}" },
            contentType = { "mistake_item" }
        ) { rec ->
            val qColor = when (rec.quality) {
                "BLUNDER" -> EvalBlunderRed
                "MISTAKE" -> EvalMistakeOrange
                else -> EvalInaccuracyAmber
            }
            val qSym = when (rec.quality) {
                "BLUNDER" -> "??"
                "MISTAKE" -> "?"
                else -> "?!"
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
                    Surface(color = qColor.copy(alpha = 0.18f), shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = "${rec.moveSan}$qSym",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = qColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = rec.categoryLabel,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "vs ${rec.opponentName} • ${rec.phase} • -${rec.cpLoss}cp",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = { onPracticeMistake(rec) },
                        colors = ButtonDefaults.buttonColors(containerColor = EvalGoodGreen, contentColor = Color(0xFF062111)),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Hatayı çöz", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("Çöz", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        // Secondary detailed charts kept neatly below primary 5-part summary
        item(key = "overview_phase_matrix", contentType = "chart") {
            PhaseSeverityMatrixCard(
                phaseMistakes = playerInsights.phaseMistakes,
                onShowEducation = onShowEducation
            )
        }
        item(key = "overview_piece_scorecard", contentType = "chart") {
            PieceMistakeScorecardCard(
                stats = playerInsights.pieceMistakes,
                onShowEducation = onShowEducation
            )
        }
        item(key = "overview_advantage_funnel", contentType = "chart") {
            AdvantageConversionFunnelCard(
                metrics = playerInsights.advantageMetrics,
                onShowEducation = onShowEducation
            )
        }
        item(key = "overview_style_radar", contentType = "chart") {
            PlayerStyleRadarCard(
                radar = playerInsights.extended.styleRadar,
                analyzedGamesCount = analyzedGamesShown,
                totalMistakesCount = totalMistakes,
                onShowEducation = onShowEducation
            )
        }
        item(key = "overview_blindness", contentType = "chart") {
            BlindnessAnalysisCard(
                blindness = playerInsights.extended.blindness,
                onShowEducation = onShowEducation
            )
        }
    }
}

@Composable
private fun CleanSpacedRepetitionTab(
    savedMistakes: List<SavedMistakeRecordEntity>,
    onPracticeMistake: (SavedMistakeRecordEntity) -> Unit,
    onShowEducation: (MistakeEducationTopic) -> Unit
) {
    val dueNow = remember(savedMistakes) {
        val now = System.currentTimeMillis()
        savedMistakes.filter { it.nextReviewAt <= now }.sortedBy { it.srsStage }.take(12)
    }
    val mastered = remember(savedMistakes) { savedMistakes.count { it.srsStage >= 4 } }
    val srsTopic = MistakeEducationCatalog.forStatCard(
        "srs_queue",
        "Şu an ${dueNow.size} tekrar bekleyen kart, $mastered ustalaşılan kart ve toplam ${savedMistakes.size} hata kartı bulunuyor."
    )

    Surface(
        color = LichessSurface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .subtleBreathingHalo(active = dueNow.isNotEmpty(), color = EvalMistakeOrange)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AnimatedSrsLoopIcon(
                    hasDue = dueNow.isNotEmpty(),
                    tint = if (dueNow.isNotEmpty()) EvalMistakeOrange else EvalGoodGreen
                )
                Text(
                    text = "Aralıklı Tekrar (SRS)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CleanKpiBox("Tekrar Bekleyen", "${dueNow.size}", EvalMistakeOrange, Modifier.weight(1f), onClick = { onShowEducation(srsTopic) })
                CleanKpiBox("Ustalaşılan", "$mastered", EvalGoodGreen, Modifier.weight(1f), onClick = { onShowEducation(srsTopic) })
                CleanKpiBox("Toplam Kart", "${savedMistakes.size}", ActionBlueAccent, Modifier.weight(1f), onClick = { onShowEducation(srsTopic) })
            }

            if (dueNow.isEmpty()) {
                Text(
                    text = if (savedMistakes.isEmpty()) "Tekrar kuyruğu için önce maçlarını analiz et." else "Harika! Bugün tekrar bekleyen hata kartı kalmadı.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            } else {
                dueNow.forEach { rec ->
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
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(rec.categoryLabel, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = TextPrimary)
                                Text(
                                    text = "Seviye ${rec.srsStage}/5 • ${rec.moveSan} yerine daha iyisi • vs ${rec.opponentName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Button(
                                onClick = { onPracticeMistake(rec) },
                                colors = ButtonDefaults.buttonColors(containerColor = ActionBluePrimary, contentColor = Color.White),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Tekrar Et", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Analytical Phase Scorecards & Insights Tab (Opening, Middlegame & Endgame 0-100 Sub-Type Scorecards,
 * Tilt Detector, and Opponent Rating Band Matrix).
 */
@Composable
private fun ChartsAndAnalyticsTab(
    playerInsights: PlayerInsightsReport,
    onShowEducation: (MistakeEducationTopic) -> Unit
) {
    // Module 4: Priority Focus Card ("Öncelikli Çalışma Odağın") with <15 games / <5 repeats guardrails
    PriorityFocusClusterCard(
        report = playerInsights.patternClusters,
        onShowEducation = onShowEducation
    )

    // 1. Opening Sub-Type 0-100 Scorecard + Last-20 vs Prev-50 Trend Pills
    OpeningSubTypesCard(
        stats = playerInsights.openingSubTypes,
        trends20v50 = playerInsights.patternClusters.phaseSubTypeTrends20v50,
        onShowEducation = onShowEducation
    )

    // 2. Middlegame Sub-Type 0-100 Scorecard + Last-20 vs Prev-50 Trend Pills
    MiddlegameSubTypesCard(
        stats = playerInsights.middlegameSubTypes,
        trends20v50 = playerInsights.patternClusters.phaseSubTypeTrends20v50,
        onShowEducation = onShowEducation
    )

    // 3. Endgame Sub-Type 0-100 Scorecard + Last-20 vs Prev-50 Trend Pills
    EndgameSubTypesCard(
        stats = playerInsights.endgameSubTypes,
        trends20v50 = playerInsights.patternClusters.phaseSubTypeTrends20v50,
        onShowEducation = onShowEducation
    )

    // Tilt & Losing Streak + 3–4 Move Domino Detector
    StreakTiltDetectorCard(
        tilt = playerInsights.tiltInsight,
        dominoTilt = playerInsights.dominoTilt,
        onShowEducation = onShowEducation
    )

    // 5-Band Opponent Rating Matrix
    RatingBandsMatrixCard(
        bands = playerInsights.ratingBands,
        onShowEducation = onShowEducation
    )
}

// ---- Clean Custom Canvas Visual Primitives ----

@Composable
private fun AccuracyRingGauge(
    percent: Int,
    label: String,
    modifier: Modifier = Modifier
) {
    val clamped = percent.coerceIn(0, 100)
    val animatedSweep by animateFloatAsState(
        targetValue = (clamped / 100f) * 360f,
        animationSpec = AppMotion.iosFloatTween(520),
        label = "accuracyRingSweep"
    )
    val ringColor = when {
        clamped >= 80 -> EvalGoodGreen
        clamped >= 65 -> WalnutGold
        else -> EvalMistakeOrange
    }
    Box(
        modifier = modifier.semantics { contentDescription = "$label: yüzde $clamped" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokePx = 9.dp.toPx()
            val pad = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            drawArc(
                color = LichessSurfaceHighest,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(pad, pad),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = animatedSweep,
                useCenter = false,
                topLeft = Offset(pad, pad),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "%$clamped",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                color = ringColor
            )
            Text(label, fontSize = 10.sp, color = TextMuted)
        }
    }
}

@Composable
internal fun StackedBarCanvas(
    segments: List<Pair<Float, Color>>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.clip(RoundedCornerShape(6.dp))) {
        val total = segments.sumOf { it.first.toDouble() }.toFloat().coerceAtLeast(1f)
        var x = 0f
        segments.forEach { (value, color) ->
            if (value > 0f) {
                val w = (value / total) * size.width
                drawRect(color = color, topLeft = Offset(x, 0f), size = Size(w, size.height))
                x += w
            }
        }
    }
}

@Composable
private fun CleanKpiBox(
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .then(
                if (onClick != null) {
                    Modifier
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onClick)
                } else {
                    Modifier
                }
            )
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = tint,
            maxLines = 1
        )
    }
}

@Composable
private fun SeverityLegendDot(label: String, count: Int, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Text("$label: $count", fontSize = 11.sp, color = TextMuted)
    }
}
