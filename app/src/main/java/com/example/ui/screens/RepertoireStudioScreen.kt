package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.chess.ChessMove
import com.example.core.chess.ExplorerSortMode
import com.example.core.chess.PieceColor
import com.example.ui.components.ActionTooltipBox
import com.example.ui.components.AnimatedCoordCompassIcon
import com.example.ui.components.AnimatedMetricText
import com.example.ui.components.BoardSizeCycleButton
import com.example.ui.components.BoardSizeMode
import com.example.ui.components.ChessBoardView
import com.example.ui.components.FlipAnimatedIcon
import com.example.ui.components.ScrollToTopPill
import com.example.ui.components.ShimmerPlaceholderBox
import com.example.ui.components.SmoothBannerReveal
import com.example.ui.components.SpinningIcon
import com.example.ui.components.rememberAnimatedBoardSide
import com.example.ui.components.springPressScale
import com.example.ui.theme.ActionBlueAccent
import com.example.ui.theme.AppMotion
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalBookGold
import com.example.ui.theme.EvalBrilliantBlue
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.EvalGoodGreenSoft
import com.example.ui.theme.EvalInaccuracyAmber
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessBg
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessNavBar
import com.example.ui.theme.LichessOnRose
import com.example.ui.theme.LichessRoseAccent
import com.example.ui.theme.LichessRoseContainer
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.RepertoireStudioUiState
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepertoireStudioScreen(
    state: RepertoireStudioUiState,
    showCoordinates: Boolean,
    isOAuth: Boolean,
    onEnsureInitialized: () -> Unit,
    onSetPerspectiveColor: (PieceColor) -> Unit,
    onPlayMove: (ChessMove) -> Unit,
    onPlayMoveUci: (String, String?) -> Unit,
    onJumpToPly: (Int) -> Unit = {},
    onStepBack: () -> Unit,
    onStepForward: () -> Unit,
    onResetToStart: () -> Unit,
    onToggleFlip: () -> Unit,
    onSetExplorerMasters: (Boolean) -> Unit,
    onToggleRating: (Int) -> Unit,
    onToggleSpeed: (String) -> Unit,
    onSetSortMode: (ExplorerSortMode) -> Unit,
    onToggleHideRareBlunders: () -> Unit = {},
    onWidenFilters: () -> Unit = {},
    onRetryExplorer: () -> Unit = {},
    onScanTraps: () -> Unit,
    onEvaluateEngine: () -> Unit,
    onOpenInAnalysis: (String, String, Boolean) -> Unit,
    onClearStatus: () -> Unit,
    onOpenSettings: () -> Unit = {}
) {
    LaunchedEffect(Unit) {
        onEnsureInitialized()
    }

    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var showFilterSheet by rememberSaveable { mutableStateOf(false) }
    var boardSizeMode by rememberSaveable { mutableStateOf(BoardSizeMode.MEDIUM) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(LichessBg)
    ) {
        val isExpanded = maxWidth >= 700.dp

        val animatedBoardSize by rememberAnimatedBoardSide(
            mode = boardSizeMode,
            maxWidth = if (isExpanded) maxWidth * 0.48f else maxWidth,
            maxHeight = maxHeight,
            horizontalPadding = if (boardSizeMode == BoardSizeMode.FULL && !isExpanded) 8.dp else 16.dp,
            reservedVertical = if (isExpanded) 128.dp else 210.dp,
            minSide = if (isExpanded) 220.dp else 240.dp,
            maxSide = if (isExpanded) 480.dp else 460.dp,
            label = "explorerBoardSize"
        )

        val boardPane: @Composable (Modifier) -> Unit = { paneMod ->
            Column(
                modifier = paneMod,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(animatedBoardSize)
                        .aspectRatio(1f)
                ) {
                    ChessBoardView(
                        fen = state.currentFen,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("repertoire_studio_board"),
                        flipped = state.flipped,
                        showCoordinates = showCoordinates,
                        interactive = !state.isTerminalPosition,
                        lastMoveFrom = state.lastMoveFrom,
                        lastMoveTo = state.lastMoveTo,
                        arrows = state.boardArrows,
                        allowMoveConfirmation = false,
                        onMoveAttempt = onPlayMove
                    )
                }

                if (state.pathSteps.isNotEmpty()) {
                    InteractiveMoveBreadcrumb(
                        steps = state.pathSteps,
                        onJumpToPly = { target ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onJumpToPly(target)
                        }
                    )
                }
            }
        }

        val workspacePane: @Composable (Modifier) -> Unit = { paneMod ->
            Column(modifier = paneMod) {
                HorizontalDivider(thickness = 0.5.dp, color = LichessBorder)
                val listState = rememberLazyListState()
                val showScrollTop by remember {
                    derivedStateOf { listState.firstVisibleItemIndex >= 4 }
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        // Clean Lichess V2 Opening Header Row + Filter button
                        item(key = "opening_header", contentType = "header") {
                            val totalPosGames = if (state.isExplorerSyncedWithBoard) {
                                            state.explorerResult?.let { it.totalWhite + it.totalDraws + it.totalBlack } ?: 0L
                                        } else 0L
                                        val filterSummary = buildString {
                                            append(if (state.explorerMasters) "Masters" else "Lichess")
                                            append(" · ")
                                            append(if (state.perspectiveColor == PieceColor.WHITE) "Beyaz" else "Siyah")
                                            if (totalPosGames > 0L) {
                                                append(" · ")
                                                append(formatCompactGames(totalPosGames))
                                                append(" maç")
                                            }
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            AnimatedCoordCompassIcon(
                                                tint = LichessRoseAccent,
                                                contentDescription = null,
                                                size = 18.dp
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = state.displayedOpeningLine.ifBlank { "Başlangıç konumu" },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = TextPrimary,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = if (state.isScanningTraps && state.trapScanProgress.isNotBlank()) {
                                                        state.trapScanProgress
                                                    } else {
                                                        filterSummary
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (state.isScanningTraps) EvalInaccuracyAmber else TextMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            ActionTooltipBox(
                                                title = "Veritabanı ve Filtreler",
                                                description = "Masters/Lichess veritabanı, süre ayarı, puan aralığı ve sıralama ayarlarını açar."
                                            ) {
                                                IconButton(
                                                    onClick = { showFilterSheet = true },
                                                    modifier = Modifier.testTag("explorer_open_filter_sheet")
                                                ) {
                                                    Icon(
                                                        Icons.Default.Settings,
                                                        contentDescription = "Veritabanı filtreleri",
                                                        tint = TextMuted,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (!isOAuth && state.explorerResult?.isOfflineFallback == true) {
                                        item(key = "offline_note", contentType = "note") {
                                            Text(
                                                text = state.explorerResult.fallbackNote ?: "Canlı Lichess oranları için giriş yapın.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = EvalInaccuracyAmber,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                                            )
                                        }
                                    }

                                    // Terminal position guard banner (Checkmate / Stalemate)
                                    if (state.isTerminalPosition) {
                                        item(key = "terminal_banner", contentType = "terminal") {
                                            Surface(
                                                color = LichessSurface,
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = state.terminalLabel ?: "Oyun Sona Erdi",
                                                            style = MaterialTheme.typography.titleSmall,
                                                            color = EvalGoodGreen,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                        Text(
                                                            text = "Yasal hamle kalmadı. İncelemeye devam etmek için geri alabilirsin.",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = TextMuted
                                                        )
                                                    }
                                                    OutlinedButton(
                                                        onClick = onStepBack,
                                                        shape = RoundedCornerShape(12.dp),
                                                        modifier = Modifier.height(48.dp)
                                                    ) {
                                                        Text("Geri Al")
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        // Discovered Traps Section
                                        if (state.discoveredTraps.isNotEmpty()) {
                                            item(key = "traps_header", contentType = "header") {
                                                Text(
                                                    text = "Tespit Edilen Tuzaklar (${state.discoveredTraps.size})",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = EvalInaccuracyAmber,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                                )
                                            }
                                            items(
                                                items = state.discoveredTraps,
                                                key = { "trap_${it.ourMoveUci}_${it.mostCommonHumanReplyUci}" },
                                                contentType = { "trap" }
                                            ) { trap ->
                                                HumanTrapDiscoveryCard(
                                                    trap = trap,
                                                    onPlayOnBoard = { onPlayMoveUci(trap.ourMoveUci, trap.ourMoveSan) },
                                                    modifier = Modifier
                                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                                        .animateItem()
                                                )
                                            }
                                        }

                                        // Ultra-dense chess.ceo Table Column Headers
                                        item(key = "table_columns", contentType = "columns") {
                                            Column {
                                                HorizontalDivider(thickness = 0.5.dp, color = LichessBorder)
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 24.dp)
                                                        .background(LichessSurface.copy(alpha = 0.6f))
                                                        .padding(horizontal = 10.dp, vertical = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text("Hamle", fontSize = 10.sp, color = TextMuted, modifier = Modifier.width(62.dp))
                                                    Text("Oyun", fontSize = 10.sp, color = TextMuted, modifier = Modifier.width(50.dp))
                                                    Text("Skor", fontSize = 10.sp, color = TextMuted, modifier = Modifier.width(46.dp))
                                                    Text("Ort.", fontSize = 10.sp, color = TextMuted, modifier = Modifier.width(38.dp))
                                                    Text(
                                                        text = "B / = / S",
                                                        fontSize = 10.sp,
                                                        color = TextMuted,
                                                        textAlign = TextAlign.End,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                                HorizontalDivider(thickness = 0.5.dp, color = LichessBorder)
                                            }
                                        }

                                        if (state.explorerLoading) {
                                            items(5, key = { "shimmer_$it" }, contentType = { "shimmer" }) {
                                                ShimmerPlaceholderBox(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 12.dp, vertical = 5.dp)
                                                        .height(42.dp)
                                                )
                                            }
                                        } else if (!state.explorerError.isNullOrBlank()) {
                                            item(key = "explorer_error", contentType = "error") {
                                                Surface(
                                                    color = LichessSurface,
                                                    shape = RoundedCornerShape(14.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(12.dp)
                                                ) {
                                                    Column(
                                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        Text(
                                                            text = state.explorerError,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = EvalBlunderRed
                                                        )
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                        ) {
                                                            Button(
                                                                onClick = onRetryExplorer,
                                                                colors = ButtonDefaults.buttonColors(
                                                                    containerColor = LichessRoseAccent,
                                                                    contentColor = LichessOnRose
                                                                ),
                                                                shape = RoundedCornerShape(24.dp),
                                                                modifier = Modifier.weight(1f).height(48.dp)
                                                            ) {
                                                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                                                Spacer(modifier = Modifier.width(6.dp))
                                                                Text("Tekrar Dene", maxLines = 1, fontWeight = FontWeight.SemiBold)
                                                            }
                                                            OutlinedButton(
                                                                onClick = onEvaluateEngine,
                                                                shape = RoundedCornerShape(24.dp),
                                                                modifier = Modifier.weight(1f).height(48.dp)
                                                            ) {
                                                                Icon(Icons.Default.Memory, contentDescription = null, modifier = Modifier.size(16.dp))
                                                                Spacer(modifier = Modifier.width(6.dp))
                                                                Text("SF18", maxLines = 1)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        } else if (state.rankedCandidates.isEmpty()) {
                                            item(key = "explorer_empty", contentType = "empty") {
                                                Surface(
                                                    color = LichessSurface,
                                                    shape = RoundedCornerShape(14.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(12.dp)
                                                ) {
                                                    Column(
                                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        Text(
                                                            text = "Bu derinlikte seçili filtrede kayıt yok (${state.pathSteps.size}. yarım hamle).",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = TextPrimary,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                        Text(
                                                            text = "Filtreleri tüm Lichess veritabanına genişletebilir veya Stockfish 18 ile inceleyebilirsin.",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = TextMuted
                                                        )
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                        ) {
                                                            Button(
                                                                onClick = onWidenFilters,
                                                                colors = ButtonDefaults.buttonColors(
                                                                    containerColor = LichessRoseAccent,
                                                                    contentColor = LichessOnRose
                                                                ),
                                                                shape = RoundedCornerShape(24.dp),
                                                                modifier = Modifier.weight(1f).height(48.dp).testTag("rep_widen_filters_btn")
                                                            ) {
                                                                Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                                                Spacer(modifier = Modifier.width(6.dp))
                                                                Text("Genişlet", maxLines = 1, fontWeight = FontWeight.SemiBold)
                                                            }
                                                            OutlinedButton(
                                                                onClick = onEvaluateEngine,
                                                                shape = RoundedCornerShape(24.dp),
                                                                modifier = Modifier.weight(1f).height(48.dp)
                                                            ) {
                                                                Icon(Icons.Default.Memory, contentDescription = null, modifier = Modifier.size(16.dp))
                                                                Spacer(modifier = Modifier.width(6.dp))
                                                                Text("SF18", maxLines = 1)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        } else {
                                            items(
                                                items = state.rankedCandidates,
                                                key = { "cand_${it.move.uci}" },
                                                contentType = { "candidate" }
                                            ) { candidate ->
                                                RankedOpeningMoveRow(
                                                    candidate = candidate,
                                                    onPlayMove = { onPlayMoveUci(candidate.move.uci, candidate.move.san) },
                                                    modifier = Modifier.animateItem()
                                                )
                                            }
                                        }
                                    }
                    }

                        ScrollToTopPill(
                            visible = showScrollTop,
                            onClick = { scope.launch { listState.animateScrollToItem(0) } },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 12.dp, bottom = 10.dp)
                        )
                    }
            }
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Clean, serene Lichess V2 Top App Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LichessBg)
                    .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Açılış kâşifi",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (state.liveEngineEval != null) {
                            Surface(
                                color = LichessRoseContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                AnimatedMetricText(
                                    text = state.liveEngineEval.toDisplayString() +
                                        (state.liveBestMoveSan?.let { " $it" } ?: ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LichessRoseAccent,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                BoardSizeCycleButton(
                    mode = boardSizeMode,
                    onCycle = { boardSizeMode = boardSizeMode.next() },
                    compactPill = true,
                    testTagName = "explorer_board_size_cycle"
                )

                ActionTooltipBox(
                    title = "Stockfish 18 Kontrol",
                    description = "Bu konumu Stockfish 18 ile hızlıca değerlendirip en iyi hamleyi okla gösterir."
                ) {
                    IconButton(
                        onClick = onEvaluateEngine,
                        enabled = !state.isEvaluatingEngine,
                        modifier = Modifier.springPressScale(0.9f)
                    ) {
                        if (state.isEvaluatingEngine) {
                            SpinningIcon(
                                imageVector = Icons.Default.Memory,
                                contentDescription = "Motor çalışıyor",
                                tint = LichessRoseAccent,
                                spinning = true,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(
                                Icons.Default.Memory,
                                contentDescription = "Stockfish 18 ile doğrula",
                                tint = TextMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                ActionTooltipBox(
                    title = "Analiz Tahtasında Aç",
                    description = "Mevcut konumu tam Stockfish 18 analiz sekmesine aktarır."
                ) {
                    IconButton(
                        onClick = {
                            onOpenInAnalysis(
                                state.currentFen,
                                state.displayedOpeningLine,
                                state.flipped
                            )
                        },
                        modifier = Modifier.springPressScale(0.9f)
                    ) {
                        Icon(
                            Icons.Default.Analytics,
                            contentDescription = "Analizde aç",
                            tint = TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                ActionTooltipBox(
                    title = "Ayarlar",
                    description = "Motor, tahta, taş seti, ses ve hesap ayarlarını açar."
                ) {
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .springPressScale(0.9f)
                            .testTag("explorer_settings_button")
                    ) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = "Ayarlar",
                            tint = TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            SmoothBannerReveal(visible = !state.statusMessage.isNullOrBlank()) {
                Surface(
                    color = LichessRoseContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.statusMessage.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = LichessRoseAccent,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onClearStatus) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Bildirimi kapat",
                                tint = LichessRoseAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            if (isExpanded) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    boardPane(Modifier.weight(0.48f).fillMaxHeight())
                    VerticalDivider(thickness = 0.5.dp, color = LichessBorder)
                    workspacePane(Modifier.weight(0.52f).fillMaxHeight())
                }
            } else {
                boardPane(Modifier.fillMaxWidth())
                workspacePane(Modifier.weight(1f).fillMaxWidth())
            }

            // Clean Lichess V2 5-slot bottom bar (Filter | Flip | Trap/Reset | Back | Forward)
            ExplorerLichessBottomBar(
                explorerMasters = state.explorerMasters,
                hasPath = state.pathSteps.isNotEmpty(),
                hasRedo = state.redoSteps.isNotEmpty(),
                flipped = state.flipped,
                isScanningTraps = state.isScanningTraps,
                canScanTraps = state.rankedCandidates.isNotEmpty() && !state.isTerminalPosition,
                onOpenFilters = { showFilterSheet = true },
                onFlip = onToggleFlip,
                onTrapOrReset = {
                    if (state.rankedCandidates.isNotEmpty() && !state.isTerminalPosition) {
                        onScanTraps()
                    } else if (state.pathSteps.isNotEmpty()) {
                        onResetToStart()
                    }
                },
                onReset = onResetToStart,
                onBack = onStepBack,
                onForward = onStepForward
            )
        }
    }

    // Lichess V2 Explorer Filter ModalBottomSheet (matches Screenshot 2)
    if (showFilterSheet) {
        ExplorerFilterModalSheet(
            state = state,
            onDismiss = { showFilterSheet = false },
            onSetMasters = onSetExplorerMasters,
            onSetPerspective = onSetPerspectiveColor,
            onToggleSpeed = onToggleSpeed,
            onToggleRating = onToggleRating,
            onSetSortMode = onSetSortMode,
            onToggleHideRareBlunders = onToggleHideRareBlunders
        )
    }
}
