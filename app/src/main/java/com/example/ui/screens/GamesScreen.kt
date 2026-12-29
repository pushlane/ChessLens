package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.core.content.ContextCompat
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.chess.GameSummaryItem
import com.example.core.chess.PieceColor
import com.example.ui.components.ActionTooltipBox
import com.example.ui.components.AnimatedMetricText
import com.example.ui.components.ChessEmblemTile
import com.example.ui.components.ChessTileTone
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.PulsingIcon
import com.example.ui.components.ScrollToTopPill
import com.example.ui.components.ShimmerPlaceholderBox
import com.example.ui.components.SmoothBannerReveal
import com.example.ui.components.SpinningIcon
import com.example.ui.components.springPressScale
import com.example.ui.theme.ActionBluePrimary
import com.example.ui.theme.AppMotion
import com.example.ui.theme.DarkRedContainer
import com.example.ui.theme.DarkRedPrimary
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalBlunderRedSoft
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.EvalGoodGreenSoft
import com.example.ui.theme.EvalInaccuracyAmber
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessAccent
import com.example.ui.theme.LichessBg
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessOnRose
import com.example.ui.theme.LichessRoseAccent
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.WalnutGold
import com.example.ui.viewmodel.BatchAnalysisUiState
import com.example.ui.viewmodel.GamesUiState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun turkishGreeting(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..11 -> "Günaydın"
        in 12..17 -> "İyi günler"
        else -> "İyi akşamlar"
    }
}

private val PERF_FILTER_CHIPS = listOf(
    "all" to "Tümü",
    "bullet" to "Kurşun",
    "blitz" to "Yıldırım",
    "rapid" to "Hızlı",
    "classical" to "Klasik"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GamesScreen(
    username: String,
    isOAuth: Boolean,
    games: List<GameSummaryItem>,
    uiState: GamesUiState,
    batchAnalysis: BatchAnalysisUiState = BatchAnalysisUiState(),
    onRefresh: () -> Unit,
    onForceFullSync: () -> Unit = onRefresh,
    onFilterChange: (perf: String?, search: String?, onlyLosses: Boolean?, onlyAnalyzed: Boolean?) -> Unit,
    onSelectGame: (GameSummaryItem) -> Unit,
    onDeleteGame: (String) -> Unit,
    onImportPgn: (String) -> Unit,
    onImportFen: (String) -> Unit,
    onImportGameUrl: (String) -> Unit,
    onImportStudy: (String) -> Unit,
    onClearImportMsg: () -> Unit,
    onStartBatchAnalysis: (
        List<GameSummaryItem>,
        com.example.core.engine.FastGameAnalyzer.BatchAnalysisPreset,
        com.example.core.engine.FastGameAnalyzer.BatchQueueOrder,
        Boolean
    ) -> Unit = { _, _, _, _ -> },
    onCancelBatchAnalysis: () -> Unit = {},
    onDismissBatchBanner: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showImportSheet by remember { mutableStateOf(false) }
    var submittedImport by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedGameIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingBatchGames by remember { mutableStateOf<List<GameSummaryItem>?>(null) }
    var selectedBatchPreset by remember { mutableStateOf(com.example.core.engine.FastGameAnalyzer.BatchAnalysisPreset.FAST) }
    var selectedQueueOrder by remember { mutableStateOf(com.example.core.engine.FastGameAnalyzer.BatchQueueOrder.NEWEST_FIRST) }
    var forceEngineRescan by remember { mutableStateOf(false) }
    var pendingNotifBatch by remember { mutableStateOf<List<GameSummaryItem>?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Always proceed with batch analysis even if notification permission is declined
        val queued = pendingNotifBatch
        pendingNotifBatch = null
        if (!queued.isNullOrEmpty()) {
            onStartBatchAnalysis(queued, selectedBatchPreset, selectedQueueOrder, forceEngineRescan)
        }
    }

    fun launchBatchWithNotificationCheck(targets: List<GameSummaryItem>) {
        if (targets.isEmpty()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingNotifBatch = targets
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        onStartBatchAnalysis(targets, selectedBatchPreset, selectedQueueOrder, forceEngineRescan)
    }

    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedGameIds = emptySet()
    }

    LaunchedEffect(uiState.isImporting, uiState.importMessage) {
        if (submittedImport && !uiState.isImporting) {
            submittedImport = false
            if (uiState.importMessage.isNullOrBlank()) {
                showImportSheet = false
            }
        }
    }

    val stats = remember(games) {
        var wins = 0
        var losses = 0
        var analyzed = 0
        for (g in games) {
            when (g.userColor) {
                PieceColor.WHITE -> when (g.result) {
                    "1-0" -> wins++
                    "0-1" -> losses++
                }
                PieceColor.BLACK -> when (g.result) {
                    "0-1" -> wins++
                    "1-0" -> losses++
                }
                null -> Unit
            }
            if (g.hasServerEvals) analyzed++
        }
        Triple(wins, losses, analyzed)
    }

    val filteredGames = remember(
        games,
        uiState.perfFilter,
        uiState.searchQuery,
        uiState.onlyLosses,
        uiState.onlyAnalyzed
    ) {
        val q = uiState.searchQuery.trim()
        val hasQuery = q.isNotEmpty()
        val perfAll = uiState.perfFilter == "all"
        games.filter { g ->
            val matchPerf = perfAll || g.speed.equals(uiState.perfFilter, ignoreCase = true)
            val matchQuery = !hasQuery ||
                g.whiteName.contains(q, ignoreCase = true) ||
                g.blackName.contains(q, ignoreCase = true) ||
                (g.openingName != null && g.openingName.contains(q, ignoreCase = true)) ||
                (g.eco != null && g.eco.contains(q, ignoreCase = true))
            val isLoss = when (g.userColor) {
                PieceColor.WHITE -> g.result == "0-1"
                PieceColor.BLACK -> g.result == "1-0"
                null -> false
            }
            val matchLoss = !uiState.onlyLosses || isLoss
            val matchEval = !uiState.onlyAnalyzed || g.hasServerEvals
            matchPerf && matchQuery && matchLoss && matchEval
        }
    }

    val greeting = remember { turkishGreeting() }
    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = DarkRedContainer,
        selectedLabelColor = TextPrimary,
        containerColor = LichessSurface,
        labelColor = TextMuted
    )

    var showOverviewPanel by rememberSaveable { mutableStateOf(false) }
    var showFiltersPanel by rememberSaveable { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val hasAnyFilter = uiState.perfFilter != "all" || uiState.searchQuery.isNotBlank() ||
        uiState.onlyLosses || uiState.onlyAnalyzed
    val activeFilterCount = (if (uiState.perfFilter != "all") 1 else 0) +
        (if (uiState.searchQuery.isNotBlank()) 1 else 0) +
        (if (uiState.onlyLosses) 1 else 0) +
        (if (uiState.onlyAnalyzed) 1 else 0)
    val winPct = remember(stats, games.size) {
        if (games.isNotEmpty()) ((stats.first * 100f) / games.size).toInt() else 0
    }
    val overviewChevronDeg by animateFloatAsState(
        targetValue = if (showOverviewPanel) 180f else 0f,
        animationSpec = AppMotion.SmoothFloatSpring,
        label = "homeOverviewChevron"
    )

    Box(modifier = modifier.fillMaxSize().background(LichessBg)) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .align(Alignment.TopCenter)
        ) {
            // Minimalist 1-row top header with collapsible panel toggles
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (username.isNotBlank()) "$greeting, $username" else "$greeting!",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = when {
                        isOAuth -> "Lichess bağlı"
                        username.isNotBlank() -> "Herkese açık profil"
                        else -> "Çevrimdışı mod"
                    }
                    val statusDotColor = when {
                        isOAuth -> EvalGoodGreen
                        username.isNotBlank() -> WalnutGold
                        else -> TextMuted
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ActionTooltipBox(
                        title = if (showFiltersPanel) "Filtreleri Gizle" else "Arama & Filtreler",
                        description = "Rakip veya açılış araması ve hız/sonuç filtrelerini açar veya gizler."
                    ) {
                        Box {
                            IconButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showFiltersPanel = !showFiltersPanel
                                },
                                modifier = Modifier.testTag("home_toggle_filters_button")
                            ) {
                                Icon(
                                    imageVector = if (showFiltersPanel) Icons.Default.Close else Icons.Default.Tune,
                                    contentDescription = "Arama ve filtreler",
                                    tint = if (showFiltersPanel || hasAnyFilter) LichessAccent else TextMuted
                                )
                            }
                            if (hasAnyFilter && !showFiltersPanel) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 9.dp, end = 9.dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(LichessAccent)
                                )
                            }
                        }
                    }
                    ActionTooltipBox(
                        title = if (showOverviewPanel) "Özet & Toplu Analizi Gizle" else "Özet & Toplu Analizi Göster",
                        description = "Maç istatistik kartlarını ve toplu motor analizi panelini açar veya gizler."
                    ) {
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showOverviewPanel = !showOverviewPanel
                            },
                            modifier = Modifier.testTag("home_toggle_overview_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Insights,
                                contentDescription = "Özet ve toplu analiz",
                                tint = if (showOverviewPanel) LichessAccent else TextMuted
                            )
                        }
                    }
                    if (username.isNotBlank()) {
                        ActionTooltipBox(
                            title = "Yeni Maçları Çek",
                            description = "Son kayıtlı maçından sonra oynadığın yeni Lichess maçlarını hızlıca çeker."
                        ) {
                            IconButton(
                                onClick = onRefresh,
                                enabled = !uiState.isRefreshing,
                                modifier = Modifier.testTag("refresh_games_button")
                            ) {
                                SpinningIcon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Yenile",
                                    tint = LichessAccent,
                                    spinning = uiState.isRefreshing
                                )
                            }
                        }
                    }
                    ActionTooltipBox(
                        title = "Ayarlar",
                        description = "Motor, tahta, taş seti, ses ve hesap ayarlarını açar."
                    ) {
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("games_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Ayarlar",
                                tint = TextMuted
                            )
                        }
                    }
                }
            }

            // Razor-thin minimalist collapsible summary bar (borderless Lichess V2)
            Surface(
                color = LichessSurface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showOverviewPanel = !showOverviewPanel
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("home_summary_strip"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "${games.size} maç",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            softWrap = false,
                            maxLines = 1
                        )
                        Text("·", color = TextMuted, style = MaterialTheme.typography.labelMedium)
                        Text(
                            text = "%$winPct G",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = EvalGoodGreen,
                            softWrap = false,
                            maxLines = 1
                        )
                        Text("·", color = TextMuted, style = MaterialTheme.typography.labelMedium)
                        Text(
                            text = "${stats.third} analizli",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = WalnutGold,
                            softWrap = false,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (showOverviewPanel) "Gizle" else "Özet & Analiz",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = LichessAccent,
                            softWrap = false,
                            maxLines = 1
                        )
                        Icon(
                            imageVector = Icons.Default.ExpandMore,
                            contentDescription = if (showOverviewPanel) "Özeti gizle" else "Özeti aç",
                            tint = LichessAccent,
                            modifier = Modifier
                                .size(18.dp)
                                .rotate(overviewChevronDeg)
                        )
                    }
                }
            }

            // Active filter badge strip when filters drawer is collapsed
            AnimatedVisibility(
                visible = hasAnyFilter && !showFiltersPanel,
                enter = AppMotion.PanelEnter,
                exit = AppMotion.PanelExit
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        color = DarkRedContainer,
                        border = BorderStroke(0.7.dp, LichessAccent.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "$activeFilterCount filtre aktif · ${filteredGames.size} maç",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = LichessAccent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    TextButton(
                        onClick = { onFilterChange("all", "", false, false) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("Sıfırla", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                }
            }

            // Collapsible Panel A: Stats Cards + Batch Analysis Launch
            AnimatedVisibility(
                visible = showOverviewPanel,
                enter = AppMotion.PanelEnter,
                exit = AppMotion.PanelExit
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HomeStatCard(
                            title = "Toplam",
                            icon = Icons.Default.LibraryBooks,
                            value = "${games.size}",
                            accent = LichessAccent,
                            selected = !uiState.onlyLosses && !uiState.onlyAnalyzed && uiState.perfFilter == "all",
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onFilterChange("all", "", false, false)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        HomeStatCard(
                            title = "Galibiyet",
                            icon = Icons.Default.EmojiEvents,
                            value = "${stats.first}",
                            accent = EvalGoodGreen,
                            selected = false,
                            onClick = null,
                            modifier = Modifier.weight(1f)
                        )
                        HomeStatCard(
                            title = "Mağlubiyet",
                            icon = Icons.Default.Close,
                            value = "${stats.second}",
                            accent = EvalBlunderRed,
                            selected = uiState.onlyLosses,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onFilterChange(null, null, !uiState.onlyLosses, null)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        HomeStatCard(
                            title = "Analizli",
                            icon = Icons.Default.Analytics,
                            value = "${stats.third}",
                            accent = WalnutGold,
                            selected = uiState.onlyAnalyzed,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onFilterChange(null, null, null, !uiState.onlyAnalyzed)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (username.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onForceFullSync()
                                },
                                enabled = !uiState.isRefreshing,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("games_force_full_sync_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    tint = TextMuted,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Tümünü Yeniden Kontrol Et",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                            }
                        }
                    }

                    if (!batchAnalysis.isRunning &&
                        batchAnalysis.completionSummary == null &&
                        batchAnalysis.errorMessage == null &&
                        games.isNotEmpty()
                    ) {
                        BatchAnalysisLaunchCard(
                            totalGames = filteredGames.size.coerceAtMost(500),
                            selectionMode = selectionMode,
                            selectedCount = selectedGameIds.size,
                            onAnalyzeAll = {
                                val targets = filteredGames.take(500)
                                val unanalyzedCount = targets.count { !it.hasServerEvals }
                                if (unanalyzedCount > 10) {
                                    pendingBatchGames = targets
                                } else {
                                    launchBatchWithNotificationCheck(targets)
                                }
                            },
                            onToggleSelectionMode = {
                                selectionMode = !selectionMode
                                if (!selectionMode) selectedGameIds = emptySet()
                            }
                        )
                    }
                }
            }

            // Collapsible Panel B: Search Bar + Speed & Outcome Filters
            AnimatedVisibility(
                visible = showFiltersPanel,
                enter = AppMotion.PanelEnter,
                exit = AppMotion.PanelExit
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = { onFilterChange(null, it, null, null) },
                        placeholder = { Text("Rakip veya açılış ara…", color = TextMuted) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextMuted) },
                        trailingIcon = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(end = if (uiState.searchQuery.isEmpty() && hasAnyFilter) 10.dp else 2.dp)
                            ) {
                                if (hasAnyFilter) {
                                    Surface(
                                        color = DarkRedContainer,
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "${filteredGames.size} maç",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = LichessAccent,
                                            softWrap = false,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                if (uiState.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onFilterChange(null, "", null, null) }) {
                                        Icon(Icons.Default.Close, contentDescription = "Aramayı temizle", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LichessAccent,
                            unfocusedBorderColor = LichessBorder,
                            focusedContainerColor = LichessSurface,
                            unfocusedContainerColor = LichessSurface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .testTag("games_search_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PERF_FILTER_CHIPS.forEach { (key, label) ->
                            val selected = uiState.perfFilter == key
                            FilterChip(
                                selected = selected,
                                onClick = { onFilterChange(key, null, null, null) },
                                label = { Text(label) },
                                colors = chipColors,
                                border = if (selected) FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = true,
                                    borderColor = LichessBorder,
                                    selectedBorderColor = LichessAccent.copy(alpha = 0.65f)
                                ) else null
                            )
                        }
                        FilterChip(
                            selected = uiState.onlyLosses,
                            onClick = { onFilterChange(null, null, !uiState.onlyLosses, null) },
                            label = { Text("Kayıplar") },
                            colors = chipColors,
                            border = if (uiState.onlyLosses) FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = true,
                                borderColor = LichessBorder,
                                selectedBorderColor = EvalBlunderRed.copy(alpha = 0.65f)
                            ) else null
                        )
                        FilterChip(
                            selected = uiState.onlyAnalyzed,
                            onClick = { onFilterChange(null, null, null, !uiState.onlyAnalyzed) },
                            label = { Text("Analizli") },
                            colors = chipColors,
                            border = if (uiState.onlyAnalyzed) FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = true,
                                borderColor = LichessBorder,
                                selectedBorderColor = WalnutGold.copy(alpha = 0.65f)
                            ) else null
                        )
                    }
                }
            }

            SmoothBannerReveal(visible = !uiState.gamesError.isNullOrBlank()) {
                Surface(
                    color = EvalBlunderRedSoft,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = uiState.gamesError.orEmpty(),
                        color = Color(0xFFFFC2C2),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            SmoothBannerReveal(visible = !uiState.importMessage.isNullOrBlank()) {
                Surface(
                    color = EvalBlunderRedSoft,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = uiState.importMessage.orEmpty(),
                            color = Color(0xFFFFC2C2),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onClearImportMsg) {
                            Icon(Icons.Default.Close, contentDescription = "Hata mesajını kapat", tint = Color(0xFFFFC2C2), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            val gamesListState = rememberLazyListState()
            val gamesScrollScope = rememberCoroutineScope()
            val showGamesScrollTop by remember {
                derivedStateOf { gamesListState.firstVisibleItemIndex > 3 }
            }

            if (filteredGames.isEmpty() && uiState.isRefreshing) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    repeat(6) {
                        ShimmerPlaceholderBox(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(76.dp),
                            shape = RoundedCornerShape(16.dp)
                        )
                    }
                }
            } else if (filteredGames.isEmpty() && !uiState.isRefreshing) {
                Box(modifier = Modifier.padding(16.dp)) {
                    EmptyStateCard(
                        icon = Icons.Default.LibraryBooks,
                        title = "Henüz maç yok",
                        body = "Yenileyerek Lichess maçlarını çekebilir veya PGN/FEN içe aktarabilirsiniz.",
                        action = {
                            Button(
                                onClick = { showImportSheet = true },
                                colors = ButtonDefaults.buttonColors(containerColor = DarkRedPrimary, contentColor = TextPrimary),
                                modifier = Modifier.springPressScale()
                            ) {
                                Text("PGN / FEN İçe Aktar")
                            }
                        }
                    )
                }
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = gamesListState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 104.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Live batch progress or completion banner (always visible when active, even if overview panel is collapsed)
                    if (batchAnalysis.isRunning || batchAnalysis.completionSummary != null || batchAnalysis.errorMessage != null) {
                        item(key = "batch_analysis_panel", contentType = "batch_panel") {
                            when {
                                batchAnalysis.isRunning -> {
                                    BatchAnalysisProgressCard(
                                        state = batchAnalysis,
                                        onCancel = onCancelBatchAnalysis
                                    )
                                }
                                else -> {
                                    BatchAnalysisResultBanner(
                                        summary = batchAnalysis.completionSummary,
                                        error = batchAnalysis.errorMessage,
                                        onDismiss = onDismissBatchBanner
                                    )
                                }
                            }
                        }
                    }

                    // Quick-select chips when selection mode is active
                    if (selectionMode && !batchAnalysis.isRunning) {
                        item(key = "selection_quick_chips", contentType = "selection_chips") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val quickChipColors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = DarkRedContainer,
                                    selectedLabelColor = TextPrimary,
                                    containerColor = LichessSurface,
                                    labelColor = TextPrimary
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = { selectedGameIds = filteredGames.take(10).map { it.id }.toSet() },
                                    label = { Text("Son 10") },
                                    colors = quickChipColors,
                                    border = null
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = { selectedGameIds = filteredGames.take(25).map { it.id }.toSet() },
                                    label = { Text("Son 25") },
                                    colors = quickChipColors,
                                    border = null
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = { selectedGameIds = filteredGames.take(100).map { it.id }.toSet() },
                                    label = { Text("Son 100") },
                                    colors = quickChipColors,
                                    border = null
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = { selectedGameIds = filteredGames.filter { !it.hasServerEvals }.take(500).map { it.id }.toSet() },
                                    label = { Text("Analizsizler") },
                                    colors = quickChipColors,
                                    border = null
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        selectedGameIds = filteredGames.filter { g ->
                                            (g.userColor == PieceColor.WHITE && g.result == "0-1") ||
                                                (g.userColor == PieceColor.BLACK && g.result == "1-0")
                                        }.take(500).map { it.id }.toSet()
                                    },
                                    label = { Text("Kayıplar") },
                                    colors = quickChipColors,
                                    border = null
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = { selectedGameIds = filteredGames.take(500).map { it.id }.toSet() },
                                    label = { Text("Tümü (${filteredGames.size.coerceAtMost(500)})") },
                                    colors = quickChipColors,
                                    border = null
                                )
                                if (selectedGameIds.isNotEmpty()) {
                                    FilterChip(
                                        selected = false,
                                        onClick = { selectedGameIds = emptySet() },
                                        label = { Text("Temizle") },
                                        colors = quickChipColors,
                                        border = null
                                    )
                                }
                            }
                        }
                    }

                    items(filteredGames, key = { it.id }, contentType = { "game_summary" }) { game ->
                        val isSelected = selectedGameIds.contains(game.id)
                        GameSummaryCard(
                            game = game,
                            selectionMode = selectionMode && !batchAnalysis.isRunning,
                            isSelected = isSelected,
                            onClick = {
                                if (selectionMode && !batchAnalysis.isRunning) {
                                    selectedGameIds = if (isSelected) selectedGameIds - game.id else selectedGameIds + game.id
                                } else {
                                    onSelectGame(game)
                                }
                            },
                            onDelete = if (!selectionMode && game.source != "lichess") ({ onDeleteGame(game.id) }) else null,
                            modifier = Modifier.animateItem(
                                fadeInSpec = AppMotion.iosFloatTween(220),
                                placementSpec = AppMotion.iosIntOffsetSpring(),
                                fadeOutSpec = AppMotion.iosFloatTween(160)
                            )
                        )
                    }
                }
                ScrollToTopPill(
                    visible = showGamesScrollTop,
                    onClick = { gamesScrollScope.launch { gamesListState.animateScrollToItem(0) } },
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 16.dp, bottom = 16.dp)
                )
                }
            }
        }

        if (selectionMode && !batchAnalysis.isRunning) {
            // Sticky selection action bar
            Surface(
                color = LichessSurfaceElevated,
                border = BorderStroke(1.dp, LichessAccent.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        onClick = {
                            selectionMode = false
                            selectedGameIds = emptySet()
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Vazgeç", color = TextMuted)
                    }
                    Button(
                        onClick = {
                            val chosen = filteredGames.filter { selectedGameIds.contains(it.id) }
                            selectionMode = false
                            selectedGameIds = emptySet()
                            if (chosen.count { !it.hasServerEvals } > 10) {
                                pendingBatchGames = chosen
                            } else {
                                launchBatchWithNotificationCheck(chosen)
                            }
                        },
                        enabled = selectedGameIds.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = ActionBluePrimary, contentColor = TextPrimary),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("start_selected_batch_button")
                    ) {
                        Icon(Icons.Default.Psychology, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (selectedGameIds.isEmpty()) "Maç Seçin" else "${selectedGameIds.size} Maçı Analiz Et ve Kaydet",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        } else {
            // Lichess V2-style rounded-square extended action FAB
            ActionTooltipBox(
                title = "PGN / FEN / Study İçe Aktar",
                description = "PGN metni, FEN konumu, Lichess maç bağlantısı veya Study ekleyip analiz etmeni sağlar.",
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            ) {
                ExtendedFloatingActionButton(
                    onClick = {
                        onClearImportMsg()
                        showImportSheet = true
                    },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("İçe Aktar", fontWeight = FontWeight.SemiBold) },
                    containerColor = LichessRoseAccent,
                    contentColor = LichessOnRose,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .springPressScale()
                        .testTag("import_fab")
                )
            }
        }
    }

    pendingBatchGames?.let { batchList ->
        val unanalyzed = batchList.count { !it.hasServerEvals }
        val toScan = if (forceEngineRescan) batchList.size else unanalyzed
        val secPerGame = when (selectedBatchPreset) {
            com.example.core.engine.FastGameAnalyzer.BatchAnalysisPreset.FAST -> 2.5
            com.example.core.engine.FastGameAnalyzer.BatchAnalysisPreset.BALANCED -> 5.0
            com.example.core.engine.FastGameAnalyzer.BatchAnalysisPreset.DEEP -> 11.0
        }
        val estMinutes = ((toScan * secPerGame) / 60.0).toInt().coerceAtLeast(1)
        AlertDialog(
            onDismissRequest = { pendingBatchGames = null },
            containerColor = LichessSurface,
            title = {
                Text("${batchList.size} Maç Analiz Edilsin mi?", color = TextPrimary)
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "$toScan maç yerel motorla taranacak (Lichess değerlendirmeleri varsayılan olarak atlanır). Tahmini süre: ~$estMinutes–${estMinutes + 2} dk.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Analiz Hızı",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        com.example.core.engine.FastGameAnalyzer.BatchAnalysisPreset.entries.forEach { preset ->
                            val selected = selectedBatchPreset == preset
                            Surface(
                                color = if (selected) ActionBluePrimary.copy(alpha = 0.2f) else LichessSurfaceElevated,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) ActionBluePrimary else LichessBorder
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedBatchPreset = preset }
                                    .testTag("batch_preset_${preset.key}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = preset.labelTr,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (selected) ActionBluePrimary else TextPrimary
                                        )
                                        Text(
                                            text = preset.shortNoteTr,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextMuted
                                        )
                                    }
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "Seçili",
                                            tint = ActionBluePrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = "Sıra Önceliği",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        com.example.core.engine.FastGameAnalyzer.BatchQueueOrder.entries.forEach { order ->
                            val selected = selectedQueueOrder == order
                            Surface(
                                color = if (selected) LichessAccent.copy(alpha = 0.2f) else LichessSurfaceElevated,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) LichessAccent else LichessBorder
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clickable { selectedQueueOrder = order }
                                    .testTag("batch_order_${order.key}")
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                                    Text(
                                        text = order.labelTr,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) LichessAccent else TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { forceEngineRescan = !forceEngineRescan }
                            .testTag("batch_force_rescan_row"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Motorla Yeniden Tara",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                            Text(
                                text = "Lichess değerlendirmesi olanları da yeniden analiz et",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        }
                        Switch(
                            checked = forceEngineRescan,
                            onCheckedChange = { forceEngineRescan = it },
                            modifier = Modifier.testTag("batch_force_rescan_switch")
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val toRun = batchList
                        pendingBatchGames = null
                        launchBatchWithNotificationCheck(toRun)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ActionBluePrimary, contentColor = TextPrimary),
                    modifier = Modifier.testTag("confirm_batch_analysis_button")
                ) {
                    Text("Analizi Başlat", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingBatchGames = null }) {
                    Text("Vazgeç", color = TextMuted)
                }
            }
        )
    }

    if (showImportSheet) {
        ImportGameBottomSheet(
            isImporting = uiState.isImporting,
            errorMessage = uiState.importMessage,
            onDismiss = {
                submittedImport = false
                showImportSheet = false
            },
            onImportPgn = {
                submittedImport = true
                onImportPgn(it)
            },
            onImportFen = {
                submittedImport = true
                onImportFen(it)
            },
            onImportUrl = {
                submittedImport = true
                onImportGameUrl(it)
            },
            onImportStudy = {
                submittedImport = true
                onImportStudy(it)
            }
        )
    }
}
