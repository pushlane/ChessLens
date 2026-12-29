package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.chess.ArrowColor
import com.example.core.chess.BoardArrow
import com.example.core.chess.ChessMove
import com.example.core.chess.CognitiveMistakeTag
import com.example.core.chess.MistakeCategory
import com.example.core.chess.MoveQuality
import com.example.core.chess.PieceColor
import com.example.core.chess.SpacedRepetitionSchedule
import com.example.core.chess.Square
import com.example.data.local.SavedMistakeRecordEntity
import com.example.ui.viewmodel.MistakePracticePuzzle
import com.example.ui.components.ActionTooltipBox
import com.example.ui.components.BoardSizeCycleButton
import com.example.ui.components.BoardSizeMode
import com.example.ui.components.ChessBoardView
import com.example.ui.components.rememberAnimatedBoardSide
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MoveQualityDot
import com.example.ui.components.springPressScale
import com.example.ui.theme.ActionBluePrimary
import com.example.ui.theme.AppMotion
import com.example.ui.theme.DarkRedContainer
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalBlunderRedSoft
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.EvalGoodGreenSoft
import com.example.ui.theme.EvalInaccuracyAmber
import com.example.ui.theme.EvalMistakeOrange
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessAccent
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.MistakePracticeOutcome
import kotlinx.coroutines.launch

private data class CategoryAggregate(
    val category: MistakeCategory,
    val totalCount: Int,
    val blunderCount: Int,
    val mistakeCount: Int,
    val inaccuracyCount: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MistakeStatsContent(
    savedMistakes: List<SavedMistakeRecordEntity>,
    onPracticeMistake: (SavedMistakeRecordEntity, List<SavedMistakeRecordEntity>) -> Unit,
    onDeleteSavedMistake: (String) -> Unit,
    onClearSavedMistakes: () -> Unit,
    onTagMistakeCognitive: (id: String, tagKey: String) -> Unit
) {
    if (savedMistakes.isEmpty()) {
        Box(modifier = Modifier.padding(16.dp)) {
            EmptyStateCard(
                icon = Icons.Default.Insights,
                title = "Hata profili henüz boş",
                body = "Ana sayfadaki 'Hepsini Analiz Et' ile son 500 maçını tarayabilir veya analiz ekranından 'Hatalarımı Kaydet' diyebilirsin. Tüm ??, ? ve ?! hataların burada somut kategorilerle birikecek."
            )
        }
        return
    }

    var selectedCategoryKey by remember { mutableStateOf<String?>(null) }
    var selectedSeverity by remember { mutableStateOf<String?>(null) }
    var unsolvedOnly by remember { mutableStateOf(false) }
    var sortByBiggestLoss by remember { mutableStateOf(false) }
    var showCategoriesSheet by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val summary = remember(savedMistakes) {
        val distinctGames = savedMistakes.map { it.gameId }.toSet().size
        var blunders = 0
        var mistakes = 0
        var inaccuracies = 0
        val byCat = linkedMapOf<MistakeCategory, MutableList<SavedMistakeRecordEntity>>()
        for (rec in savedMistakes) {
            when (rec.quality) {
                "BLUNDER" -> blunders++
                "MISTAKE" -> mistakes++
                "INACCURACY" -> inaccuracies++
            }
            val cat = MistakeCategory.fromKey(rec.categoryKey)
            byCat.getOrPut(cat) { mutableListOf() }.add(rec)
        }
        val aggregates = byCat.entries.map { (cat, list) ->
            CategoryAggregate(
                category = cat,
                totalCount = list.size,
                blunderCount = list.count { it.quality == "BLUNDER" },
                mistakeCount = list.count { it.quality == "MISTAKE" },
                inaccuracyCount = list.count { it.quality == "INACCURACY" }
            )
        }.sortedByDescending { it.totalCount }
        Triple(distinctGames, Triple(blunders, mistakes, inaccuracies), aggregates)
    }

    val distinctGames = summary.first
    val blunderCount = summary.second.first
    val mistakeCount = summary.second.second
    val inaccuracyCount = summary.second.third
    val categoryAggregates = summary.third
    val topCategory = categoryAggregates.firstOrNull()
    val maxCatCount = (topCategory?.totalCount ?: 1).coerceAtLeast(1)

    val filteredRecords = remember(savedMistakes, selectedCategoryKey, selectedSeverity, unsolvedOnly, sortByBiggestLoss) {
        val base = savedMistakes.filter { rec ->
            val matchCat = selectedCategoryKey == null ||
                MistakeCategory.fromKey(rec.categoryKey).key == selectedCategoryKey
            val matchSev = selectedSeverity == null || rec.quality == selectedSeverity
            val matchSolved = !unsolvedOnly || rec.solvedCount == 0
            matchCat && matchSev && matchSolved
        }
        if (sortByBiggestLoss) base.sortedByDescending { it.cpLoss } else base
    }

    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = DarkRedContainer,
        selectedLabelColor = TextPrimary,
        containerColor = LichessSurface,
        labelColor = TextMuted
    )

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (savedMistakes.isNotEmpty()) {
            item(key = "compact_summary", contentType = "stats_tiles") {
                Surface(
                    color = LichessSurface,
                    border = BorderStroke(1.dp, LichessBorder),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "${savedMistakes.size} Kayıtlı Hata",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "$distinctGames maçtan yüksek doğrulukla derlendi",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                            }
                            TextButton(
                                onClick = { showClearConfirm = true },
                                modifier = Modifier.testTag("clear_saved_mistakes_button")
                            ) {
                                Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp), tint = TextMuted)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Temizle", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CompactSeverityPill("?? Çift Soru", blunderCount, EvalBlunderRed, Modifier.weight(1f))
                            CompactSeverityPill("? Hata", mistakeCount, EvalMistakeOrange, Modifier.weight(1f))
                            CompactSeverityPill("?! Şüpheli", inaccuracyCount, EvalInaccuracyAmber, Modifier.weight(1f))
                        }

                        if (topCategory != null) {
                            val sharePct = ((topCategory.totalCount * 100f) / savedMistakes.size.coerceAtLeast(1)).toInt()
                            Surface(
                                color = DarkRedContainer.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("top_mistake_category_card")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = EvalInaccuracyAmber, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = "En sık: ${topCategory.category.turkishLabel} (%$sharePct)",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "category_breakdown", contentType = "category_breakdown") {
                val displayedAggs = categoryAggregates.take(4)

                Surface(
                    color = LichessSurface,
                    border = BorderStroke(1.dp, LichessBorder),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Hata Türleri (filtrelemek için dokun)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                            if (selectedCategoryKey != null) {
                                TextButton(onClick = { selectedCategoryKey = null }) {
                                    Text("Tümü", style = MaterialTheme.typography.labelSmall, color = LichessAccent)
                                }
                            }
                        }

                        displayedAggs.forEach { agg ->
                            val ratio = agg.totalCount.toFloat() / maxCatCount
                            val pct = ((agg.totalCount * 100f) / savedMistakes.size.coerceAtLeast(1)).toInt()
                            val isSelected = selectedCategoryKey == agg.category.key
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) DarkRedContainer else Color.Transparent)
                                    .clickable {
                                        selectedCategoryKey = if (isSelected) null else agg.category.key
                                    }
                                    .padding(horizontal = if (isSelected) 8.dp else 2.dp, vertical = 5.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = agg.category.turkishLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) LichessAccent else TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    )
                                    Text(
                                        text = "${agg.totalCount} (%$pct)",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted,
                                        softWrap = false,
                                        maxLines = 1
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(LichessSurfaceElevated)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(ratio.coerceIn(0.06f, 1f))
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(
                                                when {
                                                    agg.blunderCount >= agg.mistakeCount && agg.blunderCount >= agg.inaccuracyCount && agg.blunderCount > 0 -> EvalBlunderRed
                                                    agg.mistakeCount >= agg.inaccuracyCount && agg.mistakeCount > 0 -> EvalMistakeOrange
                                                    else -> ActionBluePrimary
                                                }
                                            )
                                    )
                                }
                            }
                        }

                        if (categoryAggregates.size > 4) {
                            TextButton(
                                onClick = { showCategoriesSheet = true },
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text(
                                    text = "Tüm ${categoryAggregates.size} kategoriyi gör →",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LichessAccent
                                )
                            }
                        }
                    }
                }
            }

            item(key = "severity_filter_chips", contentType = "filter_chips") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedSeverity == null && !unsolvedOnly,
                        onClick = {
                            selectedSeverity = null
                            unsolvedOnly = false
                        },
                        label = { Text("Tümü (${filteredRecords.size})") },
                        colors = chipColors,
                        border = null,
                        modifier = Modifier.testTag("mistake_severity_all")
                    )
                    FilterChip(
                        selected = selectedSeverity == "BLUNDER",
                        onClick = { selectedSeverity = if (selectedSeverity == "BLUNDER") null else "BLUNDER" },
                        label = { Text("?? ($blunderCount)") },
                        colors = chipColors,
                        border = null,
                        modifier = Modifier.testTag("mistake_severity_blunder")
                    )
                    FilterChip(
                        selected = selectedSeverity == "MISTAKE",
                        onClick = { selectedSeverity = if (selectedSeverity == "MISTAKE") null else "MISTAKE" },
                        label = { Text("? ($mistakeCount)") },
                        colors = chipColors,
                        border = null,
                        modifier = Modifier.testTag("mistake_severity_mistake")
                    )
                    FilterChip(
                        selected = selectedSeverity == "INACCURACY",
                        onClick = { selectedSeverity = if (selectedSeverity == "INACCURACY") null else "INACCURACY" },
                        label = { Text("?! ($inaccuracyCount)") },
                        colors = chipColors,
                        border = null,
                        modifier = Modifier.testTag("mistake_severity_inaccuracy")
                    )
                    FilterChip(
                        selected = unsolvedOnly,
                        onClick = { unsolvedOnly = !unsolvedOnly },
                        label = { Text("Çözülmemiş") },
                        colors = chipColors,
                        border = null,
                        modifier = Modifier.testTag("mistake_filter_unsolved")
                    )
                    FilterChip(
                        selected = sortByBiggestLoss,
                        onClick = { sortByBiggestLoss = !sortByBiggestLoss },
                        label = { Text(if (sortByBiggestLoss) "Sıra: En Büyük Kayıp" else "Sıra: En Yeni") },
                        colors = chipColors,
                        border = null,
                        modifier = Modifier.testTag("mistake_sort_toggle")
                    )
                }
            }

            items(
                items = filteredRecords,
                key = { it.id },
                contentType = { "mistake_record" }
            ) { rec ->
                SavedMistakeRecordCard(
                    record = rec,
                    onPractice = { onPracticeMistake(rec, filteredRecords) },
                    onDelete = { onDeleteSavedMistake(rec.id) },
                    onSelectCognitiveTag = { tagKey -> onTagMistakeCognitive(rec.id, tagKey) }
                )
            }
        }
    }

    if (showCategoriesSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCategoriesSheet = false },
            sheetState = sheetState,
            containerColor = LichessSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Tüm Hata Kategorileri (${categoryAggregates.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (selectedCategoryKey != null) {
                        TextButton(onClick = {
                            selectedCategoryKey = null
                            showCategoriesSheet = false
                        }) {
                            Text("Temizle", color = LichessAccent, softWrap = false, maxLines = 1)
                        }
                    }
                }
                categoryAggregates.forEach { agg ->
                    val pct = ((agg.totalCount * 100f) / savedMistakes.size.coerceAtLeast(1)).toInt()
                    val isSelected = selectedCategoryKey == agg.category.key
                    Surface(
                        color = if (isSelected) DarkRedContainer else LichessSurfaceElevated,
                        border = BorderStroke(1.dp, if (isSelected) LichessAccent else LichessBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                selectedCategoryKey = if (isSelected) null else agg.category.key
                                showCategoriesSheet = false
                            }
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = agg.category.turkishLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${agg.totalCount} (%$pct)",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LichessAccent,
                                    softWrap = false,
                                    maxLines = 1
                                )
                            }
                            Text(
                                text = agg.category.shortAdvice,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                            Text(
                                text = "Çalışma: ${agg.category.quickDrill}",
                                style = MaterialTheme.typography.labelSmall,
                                color = EvalGoodGreen
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = LichessSurface,
            title = { Text("Kayıtlı Hatalar Temizlensin mi?", color = TextPrimary) },
            text = {
                Text(
                    "Tüm maçlardan biriken ${savedMistakes.size} kayıtlı hata silinecek. Bu işlem geri alınamaz.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        onClearSavedMistakes()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ActionBluePrimary, contentColor = TextPrimary)
                ) {
                    Text("Evet, Temizle")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Vazgeç", color = TextMuted)
                }
            }
        )
    }
}

@Composable
private fun CompactSeverityPill(
    label: String,
    count: Int,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = LichessSurfaceElevated,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = "$count",
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                color = color,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SavedMistakeRecordCard(
    record: SavedMistakeRecordEntity,
    onPractice: () -> Unit,
    onDelete: () -> Unit,
    onSelectCognitiveTag: (String) -> Unit
) {
    val badgeColor = when (record.quality) {
        "BLUNDER" -> EvalBlunderRed
        "MISTAKE" -> EvalMistakeOrange
        else -> EvalInaccuracyAmber
    }
    val moveNum = (record.ply + 1) / 2
    val movePrefix = if (record.moverColor == PieceColor.BLACK.name) "$moveNum..." else "$moveNum."
    val canPractice = record.fenBefore.isNotBlank() && record.bestMoveUci.length >= 4
    val resolvedCategory = remember(record.categoryKey) { MistakeCategory.fromKey(record.categoryKey) }
    val srsLabel = remember(record.srsStage) { SpacedRepetitionSchedule.stageLabel(record.srsStage) }
    val primaryReason = record.detailReason.ifBlank { resolvedCategory.shortAdvice }
    var showTagPicker by remember(record.id) { mutableStateOf(false) }

    Surface(
        color = LichessSurface,
        border = BorderStroke(1.dp, LichessBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(badgeColor)
                )
                val moveQuality = when (record.quality) {
                    "BLUNDER" -> MoveQuality.BLUNDER
                    "MISTAKE" -> MoveQuality.MISTAKE
                    "INACCURACY" -> MoveQuality.INACCURACY
                    else -> MoveQuality.MISTAKE
                }
                MoveQualityDot(quality = moveQuality, sizeDp = 26)
                Text(
                    text = "$movePrefix ${record.moveSan}",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    softWrap = false,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.weight(1f))
                if (record.srsStage > 0) {
                    Surface(color = EvalGoodGreenSoft, shape = RoundedCornerShape(5.dp)) {
                        Text(
                            text = srsLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = EvalGoodGreen,
                            softWrap = false,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (record.cpLoss > 0) {
                    Text(
                        text = "-${record.cpLoss} cp",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        softWrap = false,
                        maxLines = 1
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = LichessSurfaceElevated,
                    border = BorderStroke(0.75.dp, LichessBorder.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Text(
                        text = resolvedCategory.turkishLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = LichessAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
                if (record.opponentName.isNotBlank() || record.phase.isNotBlank()) {
                    Text(
                        text = buildString {
                            if (record.opponentName.isNotBlank()) append("vs ${record.opponentName}")
                            if (record.phase.isNotBlank()) {
                                if (isNotEmpty()) append(" • ")
                                append(record.phase)
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Text(
                text = primaryReason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Önce sor: ${resolvedCategory.checkQuestion}",
                style = MaterialTheme.typography.labelSmall,
                color = EvalInaccuracyAmber,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            AnimatedVisibility(visible = showTagPicker) {
                CognitiveTagSelectorRow(
                    selectedTagKey = record.cognitiveTag,
                    onSelectTag = { key ->
                        onSelectCognitiveTag(key)
                        showTagPicker = false
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (record.solvedCount > 0 && record.bestMoveSan.isNotBlank()) {
                        Text(
                            text = "Çözüldü ✓ (${record.bestMoveSan})",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = EvalGoodGreen,
                            fontWeight = FontWeight.SemiBold,
                            softWrap = false,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    } else if (canPractice) {
                        Text(
                            text = "Motorla doğrula",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            softWrap = false,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    Surface(
                        color = if (record.cognitiveTag.isNotBlank()) DarkRedContainer else LichessSurfaceElevated,
                        border = BorderStroke(
                            width = 0.8.dp,
                            color = if (record.cognitiveTag.isNotBlank()) LichessAccent.copy(alpha = 0.55f) else LichessBorder
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showTagPicker = !showTagPicker }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = if (record.cognitiveTag.isNotBlank()) "Etiketli" else "Neden?",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (record.cognitiveTag.isNotBlank()) LichessAccent else TextMuted,
                                softWrap = false,
                                maxLines = 1
                            )
                            Icon(
                                imageVector = if (showTagPicker) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = "Neden oynadım etiketi",
                                tint = TextMuted,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (canPractice) {
                        Button(
                            onClick = onPractice,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ActionBluePrimary,
                                contentColor = TextPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .springPressScale()
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Çöz", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Hatayı sil", tint = TextMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun PuzzleSolverView(
    puzzle: MistakePracticePuzzle,
    mistakeRecord: SavedMistakeRecordEntity? = null,
    onBack: () -> Unit,
    onNextMistake: (() -> Unit)? = null,
    onTagCognitive: ((String) -> Unit)? = null,
    onVerifyPuzzle: suspend (MistakePracticePuzzle) -> MistakePracticePuzzle = { it },
    onOpenInAnalysis: (fen: String, title: String, flipped: Boolean) -> Unit = { _, _, _ -> },
    onEvaluateMove: suspend (ChessMove) -> MistakePracticeOutcome,
    onAttempt: (Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var verifiedPuzzle by remember(puzzle.id) { mutableStateOf(puzzle) }
    var isVerifying by remember(puzzle.id) { mutableStateOf(true) }
    var feedback by remember(puzzle.id) { mutableStateOf<String?>(null) }
    var isSolved by remember(puzzle.id) { mutableStateOf(false) }
    var isEvaluating by remember(puzzle.id) { mutableStateOf(false) }
    var showHint by remember(puzzle.id) { mutableStateOf(false) }
    var previewingGameMistake by remember(puzzle.id) { mutableStateOf(false) }
    var displayFen by remember(puzzle.id) { mutableStateOf(puzzle.fenBeforeMove) }
    var lastMoveUci by remember(puzzle.id) { mutableStateOf<String?>(null) }
    val flipped = verifiedPuzzle.moverColor == PieceColor.BLACK.name

    LaunchedEffect(puzzle.id) {
        isVerifying = true
        val healed = runCatching { onVerifyPuzzle(puzzle) }.getOrDefault(puzzle)
        verifiedPuzzle = healed
        isVerifying = false
    }

    val moveNum = (verifiedPuzzle.ply + 1) / 2
    val movePrefix = if (flipped) "$moveNum..." else "$moveNum."
    val hasMistakePreview = mistakeRecord != null && mistakeRecord.fenAfter.isNotBlank()

    val mistakeArrow = remember(verifiedPuzzle.wrongMoveUci) {
        val uci = verifiedPuzzle.wrongMoveUci
        if (uci.length >= 4) {
            val f = Square.fromUciSlice(uci, 0)
            val t = Square.fromUciSlice(uci, 2)
            if (f != null && t != null) listOf(BoardArrow(f, t, ArrowColor.BLUNDER_RED)) else emptyList()
        } else emptyList()
    }

    val bestArrow = remember(verifiedPuzzle.solutionMoveUci) {
        val uci = verifiedPuzzle.solutionMoveUci
        if (uci.length >= 4) {
            val f = Square.fromUciSlice(uci, 0)
            val t = Square.fromUciSlice(uci, 2)
            if (f != null && t != null) listOf(BoardArrow(f, t, ArrowColor.BEST_GREEN)) else emptyList()
        } else emptyList()
    }

    val activeBoardFen = if (previewingGameMistake && mistakeRecord != null && mistakeRecord.fenAfter.isNotBlank()) {
        mistakeRecord.fenAfter
    } else {
        displayFen
    }
    val activeArrows = when {
        previewingGameMistake -> mistakeArrow
        (showHint || isSolved) && !isVerifying -> bestArrow
        else -> emptyList()
    }
    val lastMovePair = remember(lastMoveUci, previewingGameMistake, puzzle.wrongMoveUci) {
        val src = if (previewingGameMistake) puzzle.wrongMoveUci else lastMoveUci
        if (src != null && src.length >= 4) {
            Square.fromUciSlice(src, 0) to Square.fromUciSlice(src, 2)
        } else null to null
    }

    androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        var mistakeBoardSize by rememberSaveable { mutableStateOf(BoardSizeMode.FULL) }
        val mistakeBoardSide by rememberAnimatedBoardSide(
            mode = mistakeBoardSize,
            maxWidth = maxWidth,
            maxHeight = maxHeight,
            horizontalPadding = 32.dp,
            reservedVertical = 250.dp,
            minSide = 240.dp,
            maxSide = 440.dp,
            label = "mistakePuzzleBoardSide"
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

        Surface(
            color = LichessSurface,
            border = BorderStroke(1.dp, LichessBorder),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Maçtaki hatan: $movePrefix ${puzzle.wrongMoveSan}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall,
                            color = EvalBlunderRed
                        )
                        Text(
                            text = "${if (flipped) "Siyah" else "Beyaz"} oynar • ${puzzle.motifLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BoardSizeCycleButton(
                            mode = mistakeBoardSize,
                            onCycle = { mistakeBoardSize = mistakeBoardSize.next() },
                            compactPill = true,
                            testTagName = "mistake_board_size_cycle"
                        )
                        OutlinedButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Liste")
                        }
                    }
                }

                val detailReason = mistakeRecord?.detailReason
                if (previewingGameMistake && !detailReason.isNullOrBlank()) {
                    Surface(
                        color = EvalBlunderRedSoft,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Neden hata? $detailReason",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFFD0D7),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (hasMistakePreview) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = !previewingGameMistake,
                            onClick = { previewingGameMistake = false },
                            label = { Text("Öncesi (Çöz)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = previewingGameMistake,
                            onClick = { previewingGameMistake = true },
                            leadingIcon = { Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text("Hatam (${puzzle.wrongMoveSan})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            ChessBoardView(
                fen = activeBoardFen,
                flipped = flipped,
                interactive = !isSolved && !isEvaluating && !previewingGameMistake,
                lastMoveFrom = lastMovePair.first,
                lastMoveTo = lastMovePair.second,
                arrows = activeArrows,
                onMoveAttempt = { move: ChessMove ->
                    if (isSolved || isEvaluating || previewingGameMistake) return@ChessBoardView
                    isEvaluating = true
                    feedback = "Motor hamleni değerlendiriyor…"
                    scope.launch {
                        val outcome = onEvaluateMove(move)
                        isEvaluating = false
                        feedback = outcome.message
                        if (outcome.isSolved) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            isSolved = true
                            outcome.resultingFen?.let { displayFen = it }
                            lastMoveUci = move.toUci()
                            onAttempt(true)
                        } else {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onAttempt(false)
                        }
                    }
                },
                modifier = Modifier.size(mistakeBoardSide)
            )
        }

        AnimatedContent(
            targetState = Triple(feedback, isEvaluating, isSolved),
            label = "mistakeSolverFeedback"
        ) { (msg, evalBusy, solvedNow) ->
            if (msg != null) {
                Surface(
                    color = when {
                        evalBusy -> LichessSurfaceElevated
                        solvedNow -> EvalGoodGreenSoft
                        else -> EvalBlunderRedSoft
                    },
                    border = BorderStroke(
                        1.dp,
                        when {
                            evalBusy -> LichessBorder
                            solvedNow -> EvalGoodGreen.copy(alpha = 0.55f)
                            else -> EvalBlunderRed.copy(alpha = 0.55f)
                        }
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when {
                            evalBusy -> CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = LichessAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            solvedNow -> Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = EvalGoodGreen,
                                modifier = Modifier.size(19.dp)
                            )
                            else -> Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = EvalBlunderRed,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Text(
                            text = msg,
                            color = when {
                                evalBusy -> TextPrimary
                                solvedNow -> EvalGoodGreen
                                else -> Color(0xFFFFD0D7)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (showHint || isSolved) {
            Surface(color = LichessSurface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (isVerifying) {
                            "Motor önerisi doğrulanıyor…"
                        } else {
                            "Motor önerisi: ${verifiedPuzzle.solutionMoveSan}"
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelMedium,
                        color = EvalGoodGreen
                    )
                    Text(
                        text = verifiedPuzzle.explanationHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (isSolved && onTagCognitive != null && mistakeRecord != null) {
            Surface(color = LichessSurface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.padding(12.dp)) {
                    CognitiveTagSelectorRow(
                        selectedTagKey = mistakeRecord.cognitiveTag,
                        onSelectTag = onTagCognitive
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!isSolved) {
                ActionTooltipBox(
                    title = "İpucu Göster",
                    description = "Maçtaki hatan yerine oynanması gereken doğru hamleyi okla gösterir.",
                    modifier = Modifier.weight(1f)
                ) {
                    Button(
                        onClick = {
                            previewingGameMistake = false
                            showHint = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = LichessSurfaceElevated, contentColor = TextPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Lightbulb, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("İpucu Göster", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            } else {
                ActionTooltipBox(
                    title = "Hata Listesine Dön",
                    description = "Kayıtlı hata profili listesine geri döner.",
                    modifier = Modifier.weight(1f)
                ) {
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Liste", fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (onNextMistake != null) {
                    ActionTooltipBox(
                        title = "Sonraki Hata",
                        description = "Sıradaki çözülmemiş kendi maç hatana geçer.",
                        modifier = Modifier.weight(1.4f)
                    ) {
                        Button(
                            onClick = onNextMistake,
                            colors = ButtonDefaults.buttonColors(containerColor = ActionBluePrimary, contentColor = TextPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .springPressScale()
                                .testTag("mistake_solver_next_button")
                        ) {
                            Text("Sonraki Hata →", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        ActionTooltipBox(
            title = "Motorla Analiz Et",
            description = "Bu hata pozisyonunu analiz tahtasında açıp tüm varyasyonları incelemeni sağlar.",
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
                onClick = {
                    onOpenInAnalysis(
                        activeBoardFen,
                        "${mistakeRecord?.moveSan ?: verifiedPuzzle.wrongMoveSan} • Hata Analizi",
                        flipped
                    )
                },
                border = BorderStroke(1.dp, EvalGoodGreen.copy(alpha = 0.45f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = EvalGoodGreen),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("btn_mistake_puzzle_analyze")
            ) {
                Icon(Icons.Default.Memory, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Motorla Analiz Et", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
        }
    }
}

/**
 * One-tap cognitive self-reflection tag selector embedded inside saved mistake practice views.
 */
@Composable
fun CognitiveTagSelectorRow(
    selectedTagKey: String,
    onSelectTag: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "Neden oynadım?",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CognitiveMistakeTag.entries.forEach { tag ->
                val selected = selectedTagKey.equals(tag.key, ignoreCase = true)
                Surface(
                    color = if (selected) DarkRedContainer else LichessSurfaceElevated,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (selected) LichessAccent else LichessBorder
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .springPressScale(0.95f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelectTag(if (selected) "" else tag.key) }
                ) {
                    Text(
                        text = tag.labelTr,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) LichessAccent else TextMuted,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}
