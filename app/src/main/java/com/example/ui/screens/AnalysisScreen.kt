package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.NavigateBefore
import androidx.compose.material.icons.filled.NavigateNext
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.core.chess.ChessMove
import com.example.core.chess.EngineLine
import com.example.core.chess.MoveQuality
import com.example.core.chess.OpeningExplorerSource
import com.example.core.chess.PieceColor
import com.example.core.engine.EngineExecutionMode
import com.example.core.engine.EngineSettings
import com.example.core.engine.LocalEngineType
import com.example.ui.components.ActionTooltipBox
import com.example.ui.components.AnimatedCpuBoltIcon
import com.example.ui.components.AnimatedEngineGearIcon
import com.example.ui.components.BoardSizeCycleButton
import com.example.ui.components.BoardSizeMode
import com.example.ui.components.ChessBoardView
import com.example.ui.components.calculateSafeBoardSize
import com.example.ui.components.EngineQuickControlsRow
import com.example.ui.components.MoveQualityDot
import com.example.ui.components.ScrollToTopPill
import com.example.ui.components.VerticalEvalBar
import com.example.ui.components.criticalMoveShake
import com.example.ui.components.rememberAnimatedBoardSide
import com.example.ui.theme.AppMotion
import com.example.ui.theme.EngineArrowPalette
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalBlunderRedSoft
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.EvalGoodGreenSoft
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessBg
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessRoseAccent
import com.example.ui.theme.LichessRoseContainer
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.AnalysisUiState
import com.example.ui.viewmodel.EngineUiState
import kotlinx.coroutines.launch

private val ANALYSIS_TABS = listOf(
    "Hamleler" to Icons.Default.Description,
    "Açılış" to Icons.Default.Storage,
    "Özet" to Icons.Default.Insights
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalysisScreen(
    state: AnalysisUiState,
    showCoordinates: Boolean,
    engineSettings: EngineSettings = EngineSettings(),
    onBack: () -> Unit,
    onMoveAttempt: (ChessMove) -> Unit,
    onFirst: () -> Unit,
    onPrev: () -> Unit,
    onToggleAutoPlay: () -> Unit,
    onNext: () -> Unit,
    onLast: () -> Unit,
    onFlip: () -> Unit,
    onJumpToNode: (Int) -> Unit,
    onSelectTab: (Int) -> Unit,
    onTryMoveUci: (String) -> Unit,
    onReturnMainLine: () -> Unit,
    onSelectOpeningSource: (OpeningExplorerSource) -> Unit,
    onAnalyzeFullGame: () -> Unit,
    onExportPgn: () -> String,
    onJumpToOpeningDeviation: () -> Unit,
    onPlayBookMoveAtDeviation: (String) -> Unit,
    onSaveGameMistakes: () -> Unit = {},
    onToggleIncludeInaccuracies: () -> Unit = {},
    onToggleLiveEngine: () -> Unit = {},
    onReevaluatePosition: () -> Unit = {},
    onToggleShowThreat: () -> Unit = {},
    onJumpPrevMistake: () -> Unit = {},
    onJumpNextMistake: () -> Unit = {},
    onPromoteVariation: () -> Unit = {},
    onDeleteVariation: () -> Unit = {},
    onPreviewEngineLineMove: (lineIdx: Int, line: EngineLine, moveIdx: Int) -> Unit = { _, _, _ -> },
    onClearEngineLinePreview: () -> Unit = {},
    onApplyPreviewedMove: () -> Unit = {},
    onToggleAutoPauseCritical: () -> Unit = {},
    onDismissCriticalPause: () -> Unit = {},
    onSelectMultiPv: (Int) -> Unit = {},
    onToggleMultiPvArrows: () -> Unit = {},
    onGoDeeper: () -> Unit = {},
    onTogglePracticeVsEngine: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showActionMenuDialog by remember { mutableStateOf(false) }
    var showQuickDrawerSheet by remember { mutableStateOf(false) }
    var focusedPvRank by remember(state.displayFen, state.activeMultiPv, state.showMultiPvArrows) {
        mutableStateOf<Int?>(null)
    }

    BackHandler(enabled = state.activePreviewStep != null || state.isPracticeVsEngine) {
        when {
            state.activePreviewStep != null -> onClearEngineLinePreview()
            state.isPracticeVsEngine -> onTogglePracticeVsEngine()
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(LichessBg)
    ) {
        val isExpanded = maxWidth >= 700.dp

        val copyPgnAction: () -> Unit = {
            val pgn = onExportPgn()
            if (pgn.isBlank()) {
                Toast.makeText(context, "Kopyalanacak PGN verisi yok", Toast.LENGTH_SHORT).show()
            } else {
                runCatching {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("ChessLens PGN", pgn))
                }.onSuccess {
                    Toast.makeText(context, "PGN panoya kopyalandı", Toast.LENGTH_SHORT).show()
                }.onFailure {
                    Toast.makeText(context, "Pano erişimi başarısız oldu", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val copyFenAction: () -> Unit = {
            val fen = state.displayFen
            runCatching {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("ChessLens FEN", fen))
            }.onSuccess {
                Toast.makeText(context, "FEN panoya kopyalandı", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "Pano erişimi başarısız oldu", Toast.LENGTH_SHORT).show()
            }
        }

        val tabScrollBody: @Composable (Modifier) -> Unit = { m ->
            AnimatedContent(
                targetState = state.activeTab,
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(AppMotion.iosIntOffsetTween(190)) { dir * it / 5 } +
                        fadeIn(AppMotion.iosFloatTween(150))) togetherWith
                        (slideOutHorizontally(AppMotion.iosIntOffsetTween(160)) { -dir * it / 6 } +
                            fadeOut(AppMotion.iosFloatTween(120)))
                },
                label = "analysisTabSlide",
                modifier = m
            ) { tabIdx ->
                val scrollState = rememberScrollState()
                val scrollScope = rememberCoroutineScope()
                val showScrollTop by remember { derivedStateOf { scrollState.value > 280 } }
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(bottom = 14.dp)
                    ) {
                        when (tabIdx) {
                            0 -> EngineAndMovesPanel(
                                state = state,
                                onSelectNode = onJumpToNode,
                                onTryMoveUci = onTryMoveUci,
                                onReturnMainLine = onReturnMainLine,
                                onToggleLiveEngine = onToggleLiveEngine,
                                onReevaluatePosition = onReevaluatePosition,
                                onToggleShowThreat = onToggleShowThreat,
                                onJumpPrevMistake = onJumpPrevMistake,
                                onJumpNextMistake = onJumpNextMistake,
                                onPromoteVariation = onPromoteVariation,
                                onDeleteVariation = onDeleteVariation,
                                onPreviewEngineLineMove = onPreviewEngineLineMove,
                                onSelectMultiPv = onSelectMultiPv,
                                onToggleMultiPvArrows = onToggleMultiPvArrows,
                                onGoDeeper = onGoDeeper,
                                onTogglePracticeVsEngine = onTogglePracticeVsEngine
                            )
                            1 -> OpeningExplorerPanel(
                                state = state,
                                onSelectOpeningSource = onSelectOpeningSource,
                                onPlayOpeningMove = onTryMoveUci,
                                onJumpToDeviation = onJumpToOpeningDeviation,
                                onPlayBookMoveAtDeviation = onPlayBookMoveAtDeviation
                            )
                            else -> SummaryPanel(
                                state = state,
                                onAnalyzeFullGame = onAnalyzeFullGame,
                                onJumpToMove = { id ->
                                    onJumpToNode(id)
                                    onSelectTab(0)
                                },
                                onInspectMoveOnBoard = onJumpToNode,
                                onJumpToDeviation = onJumpToOpeningDeviation,
                                onPlayBookMoveAtDeviation = onPlayBookMoveAtDeviation,
                                onSaveGameMistakes = onSaveGameMistakes,
                                onToggleIncludeInaccuracies = onToggleIncludeInaccuracies
                            )
                        }
                    }
                    ScrollToTopPill(
                        visible = showScrollTop,
                        onClick = { scrollScope.launch { scrollState.animateScrollTo(0) } },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 10.dp, bottom = 8.dp)
                    )
                }
            }
        }

        var boardSizeMode by rememberSaveable { mutableStateOf(BoardSizeMode.FULL) }

        if (isExpanded) {
            // Tablet / Foldable split: board pinned top-left, engine + dense workspace right
            val screenWidth = maxWidth
            val screenHeight = maxHeight
            Row(modifier = Modifier.fillMaxSize()) {
                val leftWidth = screenWidth * 0.54f
                val boardSide by rememberAnimatedBoardSide(
                    mode = boardSizeMode,
                    maxWidth = leftWidth,
                    maxHeight = screenHeight,
                    horizontalPadding = 34.dp,
                    reservedVertical = 98.dp,
                    minSide = 220.dp,
                    maxSide = 620.dp,
                    label = "analysisExpandedBoardSide"
                )
                Column(
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight()
                ) {
                    CompactAnalysisTopBar(
                        state = state,
                        boardSizeMode = boardSizeMode,
                        onCycleBoardSize = { boardSizeMode = boardSizeMode.next() },
                        onBack = onBack,
                        onOpenSettings = onOpenSettings,
                        onOpenMenu = { showActionMenuDialog = true }
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        PinnedBoardRow(
                            state = state,
                            boardSide = boardSide,
                            showCoordinates = showCoordinates,
                            focusedPvRank = focusedPvRank,
                            onArrowTap = { arrow ->
                                val rank = arrow.pvRank
                                if (rank != null) {
                                    focusedPvRank = if (focusedPvRank == rank) null else rank
                                }
                            },
                            onMoveAttempt = onMoveAttempt
                        )
                    }
                    AnalysisUnifiedDockBar(
                        state = state,
                        onPrev = onPrev,
                        onNext = onNext,
                        onSelectTab = onSelectTab
                    )
                    BoardStatusBannerStrip(
                        state = state,
                        onApplyPreview = onApplyPreviewedMove,
                        onClearPreview = onClearEngineLinePreview,
                        onDismissCriticalPause = onDismissCriticalPause,
                        onStopPractice = onTogglePracticeVsEngine
                    )
                }
                VerticalDivider(thickness = 0.6.dp, color = LichessBorder)
                Column(
                    modifier = Modifier
                        .weight(0.9f)
                        .fillMaxHeight()
                ) {
                    FixedEnginePvBlock(
                        state = state,
                        engineSettings = engineSettings,
                        focusedPvRank = focusedPvRank,
                        onFocusPvRank = { focusedPvRank = it },
                        onToggleLiveEngine = onToggleLiveEngine,
                        onSelectMultiPv = onSelectMultiPv,
                        onOpenSettings = { showQuickDrawerSheet = true },
                        onTryMoveUci = { uci ->
                            focusedPvRank = null
                            onTryMoveUci(uci)
                        }
                    )
                    tabScrollBody(Modifier.weight(1f).fillMaxWidth())
                }
            }
        } else {
            // Portrait phone layout (exact high-density chess.ceo structure):
            // 1. Slim fixed TopBar (42dp)
            // 2. Board + slim EvalBar pinned IMMEDIATELY at top (ZERO vertical jump ever!)
            // 3. Single unified [< | Moves | Explorer | Summary | >] dock bar (40dp)
            // 4. Fixed-height Stockfish 18 header + ultra-compact 1..3 PV lines (zero jitter!)
            // 5. Maximum remaining vertical viewport for Explorer / Moves / Summary
            val portraitFontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
            val portraitMaxHeight = maxHeight
            val portraitMetrics = remember(maxWidth, portraitMaxHeight, boardSizeMode, portraitFontScale) {
                calculateSafeBoardSize(
                    maxWidth = maxWidth,
                    maxHeight = portraitMaxHeight,
                    horizontalPadding = 34.dp, // includes 22dp EvalBar + 4dp gap + safety
                    reservedVertical = 286.dp,
                    userSizeMode = boardSizeMode,
                    minBoardSize = 240.dp,
                    maxBoardSize = 440.dp,
                    fontScale = portraitFontScale
                )
            }
            val boardSide by rememberAnimatedBoardSide(
                mode = boardSizeMode,
                maxWidth = maxWidth,
                maxHeight = maxHeight,
                horizontalPadding = 34.dp,
                reservedVertical = 286.dp,
                minSide = 240.dp,
                maxSide = 440.dp,
                label = "analysisPortraitBoardSide"
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (portraitMetrics.needsVerticalScroll) Modifier.verticalScroll(rememberScrollState())
                        else Modifier
                    )
            ) {
                CompactAnalysisTopBar(
                    state = state,
                    boardSizeMode = boardSizeMode,
                    onCycleBoardSize = { boardSizeMode = boardSizeMode.next() },
                    onBack = onBack,
                    onOpenSettings = onOpenSettings,
                    onOpenMenu = { showActionMenuDialog = true }
                )

                // Board is ALWAYS anchored directly under the 42dp top bar -> NEVER jumps!
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    PinnedBoardRow(
                        state = state,
                        boardSide = boardSide,
                        showCoordinates = showCoordinates,
                        focusedPvRank = focusedPvRank,
                        onArrowTap = { arrow ->
                            val rank = arrow.pvRank
                            if (rank != null) {
                                focusedPvRank = if (focusedPvRank == rank) null else rank
                            }
                        },
                        onMoveAttempt = onMoveAttempt
                    )
                }

                // Unified single toolbar directly below board: [←] [📄] [🗄] [📊] [→]
                AnalysisUnifiedDockBar(
                    state = state,
                    onPrev = onPrev,
                    onNext = onNext,
                    onSelectTab = onSelectTab
                )

                // Fixed-height Stockfish 18 bar + ultra-compact PV lines (never jumps!)
                FixedEnginePvBlock(
                    state = state,
                    engineSettings = engineSettings,
                    focusedPvRank = focusedPvRank,
                    onFocusPvRank = { focusedPvRank = it },
                    onToggleLiveEngine = onToggleLiveEngine,
                    onSelectMultiPv = onSelectMultiPv,
                    onOpenSettings = { showQuickDrawerSheet = true },
                    onTryMoveUci = { uci ->
                        focusedPvRank = null
                        onTryMoveUci(uci)
                    }
                )

                BoardStatusBannerStrip(
                    state = state,
                    onApplyPreview = onApplyPreviewedMove,
                    onClearPreview = onClearEngineLinePreview,
                    onDismissCriticalPause = onDismissCriticalPause,
                    onStopPractice = onTogglePracticeVsEngine
                )

                tabScrollBody(
                    if (portraitMetrics.needsVerticalScroll) {
                        Modifier
                            .fillMaxWidth()
                            .height((portraitMaxHeight * 0.58f).coerceIn(240.dp, 380.dp))
                    } else {
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    }
                )
            }
        }

        if (showActionMenuDialog) {
            AnalysisActionMenuDialog(
                state = state,
                onDismiss = { showActionMenuDialog = false },
                onFlip = onFlip,
                onToggleShowThreat = onToggleShowThreat,
                onToggleMultiPvArrows = onToggleMultiPvArrows,
                onGoDeeper = onGoDeeper,
                onTogglePracticeVsEngine = onTogglePracticeVsEngine,
                onScanOrSummary = {
                    if (state.fullGameProgress >= 1f) onSelectTab(2) else onAnalyzeFullGame()
                },
                onToggleAutoPlay = onToggleAutoPlay,
                onToggleAutoPauseCritical = onToggleAutoPauseCritical,
                onCopyFen = copyFenAction,
                onCopyPgn = copyPgnAction
            )
        }

        if (showQuickDrawerSheet) {
            ModalBottomSheet(
                onDismissRequest = { showQuickDrawerSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = LichessSurface,
                contentColor = TextPrimary
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Oynatma & Motor Kontrolleri",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { onFirst(); showQuickDrawerSheet = false }, modifier = Modifier.testTag("btn_first_move")) {
                            Icon(Icons.Default.FastRewind, contentDescription = "Başlangıca git", tint = TextPrimary)
                        }
                        IconButton(onClick = onPrev) {
                            Icon(Icons.Default.NavigateBefore, contentDescription = "Önceki hamle", tint = TextPrimary)
                        }
                        IconButton(onClick = { onToggleAutoPlay(); showQuickDrawerSheet = false }, modifier = Modifier.testTag("btn_play_pause")) {
                            Icon(
                                if (state.isAutoPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Oynat / Durdur",
                                tint = LichessRoseAccent,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        IconButton(onClick = onNext) {
                            Icon(Icons.Default.NavigateNext, contentDescription = "Sonraki hamle", tint = TextPrimary)
                        }
                        IconButton(onClick = { onLast(); showQuickDrawerSheet = false }, modifier = Modifier.testTag("btn_last_move")) {
                            Icon(Icons.Default.FastForward, contentDescription = "Son hamleye git", tint = TextPrimary)
                        }
                        IconButton(onClick = { onFlip(); showQuickDrawerSheet = false }, modifier = Modifier.testTag("btn_flip_board")) {
                            Icon(Icons.Default.FlipCameraAndroid, contentDescription = "Tahtayı çevir", tint = if (state.flipped) LichessRoseAccent else TextMuted)
                        }
                    }
                    HorizontalDivider(thickness = 0.6.dp, color = LichessBorder)
                    val currentDepth = (state.engineState as? EngineUiState.Available)?.result?.depth ?: 0
                    EngineQuickControlsRow(
                        activeMultiPv = state.activeMultiPv,
                        showMultiPvArrows = state.showMultiPvArrows,
                        isGoingDeeper = state.isGoingDeeper,
                        currentDepth = currentDepth,
                        isPracticeVsEngine = state.isPracticeVsEngine,
                        practiceThinking = state.practiceThinking,
                        liveEngineEnabled = state.liveEngineEnabled,
                        onSelectMultiPv = onSelectMultiPv,
                        onToggleMultiPvArrows = onToggleMultiPvArrows,
                        onGoDeeper = onGoDeeper,
                        onTogglePracticeVsEngine = {
                            onTogglePracticeVsEngine()
                            showQuickDrawerSheet = false
                        }
                    )
                }
            }
        }

    }
}

/**
 * Slim fixed-height (44dp) header bar — never changes height across moves.
 */
@Composable
private fun CompactAnalysisTopBar(
    state: AnalysisUiState,
    boardSizeMode: BoardSizeMode,
    onCycleBoardSize: () -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMenu: () -> Unit
) {
    val game = state.game
    val currentNode = state.currentNode

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(LichessBg)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ActionTooltipBox(
            title = "Geri Dön",
            description = "Analiz ekranından çıkıp oyunlar listesine döner."
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("analysis_back_button")) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Geri",
                    tint = TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val titleLabel = buildString {
                val base = game?.openingName?.takeIf { it.isNotBlank() } ?: "Analiz"
                append(base)
                if (currentNode != null && currentNode.ply > 0) {
                    val moveNum = (currentNode.ply + 1) / 2
                    append(" · $moveNum${if (currentNode.mover == PieceColor.BLACK) "..." else "."}${currentNode.san}")
                }
            }
            Text(
                text = titleLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (currentNode != null && currentNode.ply > 0 && currentNode.quality != MoveQuality.UNKNOWN) {
                MoveQualityDot(quality = currentNode.quality, sizeDp = 16)
            }
        }

        BoardSizeCycleButton(
            mode = boardSizeMode,
            onCycle = onCycleBoardSize,
            compactPill = false,
            showLabel = false,
            testTagName = "header_board_size_toggle"
        )

        ActionTooltipBox(
            title = "Ayarlar",
            description = "Motor, tahta, taş seti, ses ve hesap ayarlarını açar."
        ) {
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("analysis_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Ayarlar",
                    tint = TextPrimary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        ActionTooltipBox(
            title = "Analiz Menüsü",
            description = "Tahtayı döndür, tehdidi göster, tam maçı tara, pratik ve FEN/PGN kopyalama menüsünü açar."
        ) {
            IconButton(
                onClick = onOpenMenu,
                modifier = Modifier.testTag("analysis_action_menu_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Menu,
                    contentDescription = "Analiz menüsü",
                    tint = TextPrimary,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
    }
}

@Composable
private fun PinnedBoardRow(
    state: AnalysisUiState,
    boardSide: Dp,
    showCoordinates: Boolean,
    focusedPvRank: Int?,
    onArrowTap: (com.example.core.chess.BoardArrow) -> Unit,
    onMoveAttempt: (ChessMove) -> Unit,
    modifier: Modifier = Modifier
) {
    val (lastFrom, lastTo) = remember(state.currentNodeId, state.nodes, state.previewStepIndex) { state.lastMovePair }
    val activeArrows = remember(
        state.engineState,
        state.showThreat,
        state.threatUci,
        state.liveEngineEnabled,
        state.showMultiPvArrows,
        state.activeMultiPv,
        state.isPracticeVsEngine,
        state.previewStepIndex
    ) {
        state.activeArrows
    }
    Row(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ChessBoardView(
            fen = state.displayFen,
            flipped = state.flipped,
            showCoordinates = showCoordinates,
            interactive = true,
            lastMoveFrom = lastFrom,
            lastMoveTo = lastTo,
            lastMoveQuality = state.lastMoveQuality,
            arrows = activeArrows,
            focusedPvRank = focusedPvRank,
            onArrowTap = onArrowTap,
            onMoveAttempt = onMoveAttempt,
            modifier = Modifier.size(boardSide)
        )
        VerticalEvalBar(
            evaluation = state.unifiedEval,
            flipped = state.flipped,
            barWidth = 22.dp,
            modifier = Modifier.height(boardSide)
        )
    }
}

/**
 * Unified chess.ceo-style single dock directly below the board:
 * [ ← Prev ] | [ 📄 Moves ] [ 🗄 Explorer ] [ 📊 Summary ] | [ → Next ]
 */
@Composable
private fun AnalysisUnifiedDockBar(
    state: AnalysisUiState,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSelectTab: (Int) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val currentIdx = remember(state.currentNodeId, state.nodes) {
        state.nodes.indexOfFirst { it.id == state.currentNodeId }
    }
    val canGoBack = currentIdx > 0
    val canGoForward = currentIdx in 0 until (state.nodes.lastIndex)
    val summaryReady = state.fullGameProgress >= 1f && !state.isFullGameAnalyzing

    Column(modifier = Modifier.fillMaxWidth().background(LichessSurface)) {
        if (state.isFullGameAnalyzing) {
            val smoothProgress by animateFloatAsState(
                targetValue = state.fullGameProgress.coerceIn(0f, 1f),
                animationSpec = AppMotion.SmoothFloatSpring,
                label = "scanProgress"
            )
            LinearProgressIndicator(
                progress = { smoothProgress },
                color = LichessRoseAccent,
                trackColor = LichessSurfaceElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        } else {
            HorizontalDivider(thickness = 0.5.dp, color = LichessBorder)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Prev arrow (wide easy tap zone)
            ActionTooltipBox(
                title = "Önceki Hamle",
                description = "Maçta bir yarım hamle geriye gider.",
                modifier = Modifier.weight(1.1f).fillMaxHeight()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(enabled = canGoBack) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPrev()
                        }
                        .testTag("btn_prev_move"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Önceki hamle",
                        tint = if (canGoBack) TextPrimary else TextMuted.copy(alpha = 0.3f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            VerticalDivider(thickness = 0.5.dp, color = LichessBorder, modifier = Modifier.fillMaxHeight())

            // Center 3 compact mode icon tabs
            ANALYSIS_TABS.forEachIndexed { idx, (title, icon) ->
                val selected = state.activeTab == idx
                val tabHelp = when (idx) {
                    0 -> "Hamle ağacı, değerlendirme grafiği ve notlar."
                    1 -> "Açılış kâşifi tablosu (Ustalar / Lichess / Kişisel)."
                    else -> "Tam maç doğruluğu, hamle sınıfları ve hata özeti."
                }
                ActionTooltipBox(
                    title = "$title Sekmesi",
                    description = tabHelp,
                    modifier = Modifier.width(52.dp).fillMaxHeight()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(if (selected) LichessSurfaceElevated else Color.Transparent)
                            .clickable {
                                if (!selected) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectTab(idx)
                            }
                            .testTag("analysis_tab_$idx"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = title,
                                tint = if (selected) LichessRoseAccent else TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                            if (idx == 2 && summaryReady) {
                                Box(
                                    modifier = Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(EvalGoodGreen)
                                )
                            }
                        }
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .background(LichessRoseAccent)
                            )
                        }
                    }
                }
                VerticalDivider(thickness = 0.5.dp, color = LichessBorder, modifier = Modifier.fillMaxHeight())
            }

            // Right Next arrow (wide easy tap zone)
            ActionTooltipBox(
                title = "Sonraki Hamle",
                description = "Maçta bir yarım hamle ileriye gider.",
                modifier = Modifier.weight(1.1f).fillMaxHeight()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(enabled = canGoForward) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onNext()
                        }
                        .testTag("btn_next_move"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Sonraki hamle",
                        tint = if (canGoForward) TextPrimary else TextMuted.copy(alpha = 0.3f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = LichessBorder)
    }
}

/**
 * Fixed-height chess.ceo-style Stockfish 18 header + ultra-compact 1..3 PV lines.
 * Always reserves exact `activeMultiPv` slots so neither the board nor the Explorer below ever jumps!
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FixedEnginePvBlock(
    state: AnalysisUiState,
    engineSettings: EngineSettings,
    focusedPvRank: Int?,
    onFocusPvRank: (Int?) -> Unit,
    onToggleLiveEngine: () -> Unit,
    onSelectMultiPv: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    onTryMoveUci: (String) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val currentPly = state.currentNode?.ply ?: 0
    val engineResult = (state.engineState as? EngineUiState.Available)?.result
    val depth = engineResult?.depth ?: 0
    val knodes = engineResult?.knodes ?: 0
    val isCloud = engineResult?.sourceLabel?.contains("Cloud", ignoreCase = true) == true ||
        engineResult?.sourceLabel?.contains("Lichess", ignoreCase = true) == true
    val engineTitle = remember(engineSettings, engineResult?.sourceLabel) {
        val src = engineResult?.sourceLabel.orEmpty()
        when {
            src.contains("Maia", ignoreCase = true) -> "Maia-3"
            src.contains("Leela", ignoreCase = true) || src.contains("Lc0", ignoreCase = true) -> "Leela Lc0"
            src.contains("ONNX", ignoreCase = true) -> "Sinir Ağı"
            engineSettings.executionMode == EngineExecutionMode.CLOUD_ONLY -> "Lichess Bulut"
            else -> when (engineSettings.localEngine) {
                LocalEngineType.STOCKFISH_NATIVE -> "Stockfish 18"
                LocalEngineType.MAIA3_ONNX -> "Maia-3"
                LocalEngineType.LC0_ONNX -> "Leela Lc0"
                LocalEngineType.CUSTOM_ONNX -> "Sinir Ağı"
            }
        }
    }
    val slotCount = state.activeMultiPv.coerceIn(1, 3)

    Column(modifier = Modifier.fillMaxWidth().background(LichessBg)) {
        // Slim 30dp synced engine telemetry header row with [- N +] & ⚙ controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .background(LichessSurface)
                .padding(start = 10.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ActionTooltipBox(
                title = if (state.liveEngineEnabled) "Motoru Duraklat" else "$engineTitle Başlat",
                description = "Canlı $engineTitle analizini tek dokunuşla açar veya kapatır.",
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleLiveEngine()
                        }
                        .padding(vertical = 4.dp)
                        .testTag("analysis_center_cpu_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AnimatedEngineGearIcon(
                        active = state.liveEngineEnabled && depth == 0,
                        tint = if (state.liveEngineEnabled) LichessRoseAccent else TextMuted,
                        contentDescription = null,
                        size = 13.dp
                    )
                    Text(
                        text = engineTitle,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (state.liveEngineEnabled) TextPrimary else TextMuted,
                        maxLines = 1,
                        modifier = Modifier.criticalMoveShake(
                            triggerKey = if (state.currentNode?.quality == MoveQuality.BLUNDER) state.currentNode?.id else null
                        )
                    )
                    if (!state.liveEngineEnabled) {
                        Text(
                            text = "Kapalı · Açmak için dokun",
                            fontSize = 10.5.sp,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (depth > 0) {
                        AnimatedCpuBoltIcon(
                            active = !isCloud,
                            tint = if (isCloud) LichessRoseAccent else EvalGoodGreen,
                            contentDescription = null,
                            size = 12.dp
                        )
                        Text(
                            text = "Derinlik=$depth",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.5.sp,
                            color = TextMuted,
                            maxLines = 1
                        )
                        Text(
                            text = if (isCloud) "Bulut" else if (knodes > 0) "${knodes}kN" else "",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.5.sp,
                            color = if (isCloud) LichessRoseAccent else TextMuted,
                            maxLines = 1
                        )
                    } else {
                        Text(
                            text = "Hesaplanıyor…",
                            fontSize = 10.5.sp,
                            color = TextMuted,
                            maxLines = 1
                        )
                    }
                }
            }

            // Compact [- 3 +] Multi-PV stepper
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(enabled = slotCount > 1) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectMultiPv((slotCount - 1).coerceAtLeast(1))
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("pv_dec_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Remove,
                        contentDescription = "Varyant azalt",
                        tint = if (slotCount > 1) TextPrimary else TextMuted.copy(alpha = 0.35f),
                        modifier = Modifier.size(15.dp)
                    )
                }
                Text(
                    text = "$slotCount",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = LichessRoseAccent,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(enabled = slotCount < 3) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectMultiPv((slotCount + 1).coerceAtMost(3))
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("pv_inc_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = "Varyant artır",
                        tint = if (slotCount < 3) TextPrimary else TextMuted.copy(alpha = 0.35f),
                        modifier = Modifier.size(15.dp)
                    )
                }
                ActionTooltipBox(
                    title = "Oynatma & Motor Kontrolleri",
                    description = "Otomatik oynatma, başa/sona gitme, çoklu oklar ve derinleştirme kontrollerini açar."
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenSettings()
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("analysis_quick_drawer_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = "Motor ve oynatma ayarları",
                            tint = TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = LichessBorder)

        // Fixed N rows (25dp each) when live engine is enabled -> ZERO layout jump on move!
        if (state.liveEngineEnabled) {
            val lines = engineResult?.lines.orEmpty()
            for (idx in 0 until slotCount) {
                val rank = idx + 1
                val line = lines.getOrNull(idx)
                val firstUci = line?.uciMoves?.firstOrNull()
                val arrowStyle = EngineArrowPalette.forRank(rank)
                val isFocused = focusedPvRank == rank
                val isDimmed = focusedPvRank != null && focusedPvRank != rank
                val isPositive = line?.evaluation?.let { ev ->
                    ev.mate?.let { it > 0 } ?: ((ev.cp ?: 0) >= 0)
                } ?: true
                val formattedPv = remember(line?.sanMoves, currentPly) {
                    if (line == null) "" else buildString {
                        line.sanMoves.take(12).forEachIndexed { mIdx, san ->
                            val ply = currentPly + mIdx + 1
                            val moveNum = (ply + 1) / 2
                            val isWhiteMove = ply % 2 == 1
                            if (mIdx == 0) {
                                if (isWhiteMove) append("$moveNum.$san") else append("$moveNum...$san")
                            } else {
                                append(' ')
                                if (isWhiteMove) append("$moveNum.$san") else append(san)
                            }
                        }
                    }
                }
                val rowBg = if (isFocused) arrowStyle.baseColor.copy(alpha = 0.14f) else Color.Transparent
                val stripeAlpha = when {
                    isFocused -> EngineArrowPalette.FOCUSED_ALPHA
                    isDimmed -> arrowStyle.arrowAlpha * EngineArrowPalette.DIMMED_ALPHA_MULTIPLIER
                    else -> arrowStyle.arrowAlpha
                }
                val currentFocusedRank by rememberUpdatedState(focusedPvRank)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .background(rowBg)
                        .pointerInput(rank, firstUci != null) {
                            if (firstUci == null) return@pointerInput
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    when (event.type) {
                                        PointerEventType.Enter -> onFocusPvRank(rank)
                                        PointerEventType.Exit -> if (currentFocusedRank == rank) onFocusPvRank(null)
                                    }
                                }
                            }
                        }
                        .combinedClickable(
                            enabled = firstUci != null,
                            onClick = { if (firstUci != null) onTryMoveUci(firstUci) },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onFocusPvRank(if (focusedPvRank == rank) null else rank)
                            }
                        )
                        .alpha(if (isDimmed) 0.48f else 1f)
                        .padding(start = 6.dp, end = 8.dp)
                        .testTag("top_engine_pv_$idx"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Left accent stripe + synced rank badge (tap toggles focus on board arrow & row)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(enabled = firstUci != null) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onFocusPvRank(if (focusedPvRank == rank) null else rank)
                            }
                            .padding(end = 2.dp)
                            .testTag("top_engine_pv_rank_$rank"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(15.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(arrowStyle.baseColor.copy(alpha = stripeAlpha))
                        )
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (isFocused) arrowStyle.baseColor else arrowStyle.badgeFillColor)
                                .border(
                                    width = 0.8.dp,
                                    color = if (isFocused) arrowStyle.baseColor else arrowStyle.badgeBorderColor,
                                    shape = RoundedCornerShape(4.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$rank",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isFocused) Color.White else arrowStyle.badgeTextColor,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Text(
                            text = line?.evaluation?.toDisplayString() ?: "…",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                line == null -> TextMuted
                                isPositive -> EvalGoodGreen
                                else -> EvalBlunderRed
                            },
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.width(42.dp)
                        )
                    }
                    Text(
                        text = if (formattedPv.isNotBlank()) formattedPv else if (idx == 0) "Hesaplanıyor…" else "",
                        fontSize = 11.sp,
                        fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (line == null) TextMuted else if (idx == 0 || isFocused) TextPrimary else TextPrimary.copy(alpha = 0.84f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = LichessBorder.copy(alpha = 0.45f))
            }
        }
    }
}

@Composable
private fun BoardStatusBannerStrip(
    state: AnalysisUiState,
    onApplyPreview: () -> Unit,
    onClearPreview: () -> Unit,
    onDismissCriticalPause: () -> Unit,
    onStopPractice: () -> Unit
) {
    val preview = state.activePreviewStep
    val pauseMsg = state.criticalPauseMessage
    val practiceMsg = if (state.isPracticeVsEngine) state.practiceStatus else null
    if (preview != null) {
        Surface(
            color = Color(0xFF17283A),
            border = BorderStroke(1.dp, EngineArrowPalette.PrimaryBlue.copy(alpha = 0.55f)),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .testTag("engine_preview_banner")
        ) {
            Row(
                modifier = Modifier.padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Önizleme: ${preview.san}",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF9AC9FF),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                androidx.compose.material3.TextButton(
                    onClick = onApplyPreview,
                    modifier = Modifier.testTag("btn_apply_preview_move")
                ) {
                    Text("Oyna", color = EvalGoodGreen, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = onClearPreview, modifier = Modifier.testTag("btn_close_preview")) {
                    Icon(Icons.Default.Close, contentDescription = "Önizlemeyi kapat", tint = TextPrimary, modifier = Modifier.size(16.dp))
                }
            }
        }
    } else if (!practiceMsg.isNullOrBlank()) {
        Surface(
            color = EvalGoodGreenSoft,
            border = BorderStroke(1.dp, EvalGoodGreen.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .testTag("practice_vs_engine_banner")
        ) {
            Row(
                modifier = Modifier.padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = practiceMsg,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = EvalGoodGreen,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onStopPractice, modifier = Modifier.testTag("btn_close_practice")) {
                    Icon(Icons.Default.Close, contentDescription = "Pratik modunu kapat", tint = EvalGoodGreen, modifier = Modifier.size(16.dp))
                }
            }
        }
    } else if (!pauseMsg.isNullOrBlank()) {
        Surface(
            color = EvalBlunderRedSoft,
            border = BorderStroke(1.dp, EvalBlunderRed.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .testTag("critical_pause_banner")
        ) {
            Row(
                modifier = Modifier.padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Default.WarningAmber, contentDescription = null, tint = EvalBlunderRed, modifier = Modifier.size(16.dp))
                Text(
                    text = pauseMsg,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismissCriticalPause) {
                    Icon(Icons.Default.Close, contentDescription = "Uyarıyı kapat", tint = TextMuted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/**
 * Centered floating dark action menu dialog.
 */
@Composable
private fun AnalysisActionMenuDialog(
    state: AnalysisUiState,
    onDismiss: () -> Unit,
    onFlip: () -> Unit,
    onToggleShowThreat: () -> Unit,
    onToggleMultiPvArrows: () -> Unit,
    onGoDeeper: () -> Unit,
    onTogglePracticeVsEngine: () -> Unit,
    onScanOrSummary: () -> Unit,
    onToggleAutoPlay: () -> Unit,
    onToggleAutoPauseCritical: () -> Unit,
    onCopyFen: () -> Unit,
    onCopyPgn: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = Color(0xFF281F1F),
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("analysis_centered_action_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                @Composable
                fun MenuActionRow(label: String, highlighted: Boolean = false, onClick: () -> Unit) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .clickable {
                                onDismiss()
                                onClick()
                            }
                            .padding(horizontal = 20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = if (highlighted) LichessRoseAccent else TextPrimary,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                MenuActionRow("Tahtayı döndür", highlighted = state.flipped, onClick = onFlip)
                MenuActionRow(
                    if (state.showThreat) "Tehdidi gizle ✓" else "Tehdidi göster",
                    highlighted = state.showThreat,
                    onClick = onToggleShowThreat
                )
                MenuActionRow(
                    if (state.showMultiPvArrows) "Çoklu okları kapat ✓" else "Çoklu okları göster",
                    highlighted = state.showMultiPvArrows,
                    onClick = onToggleMultiPvArrows
                )
                MenuActionRow("Derinleştir (+4)", highlighted = state.isGoingDeeper, onClick = onGoDeeper)
                MenuActionRow(
                    if (state.isPracticeVsEngine) "Motora karşı pratiği bitir ✓" else "Bu pozisyondan devam et (SF18)",
                    highlighted = state.isPracticeVsEngine,
                    onClick = onTogglePracticeVsEngine
                )
                if (state.nodes.size > 1) {
                    MenuActionRow(
                        if (state.fullGameProgress >= 1f) "Maç özetini aç" else "Tam maçı tara",
                        highlighted = state.isFullGameAnalyzing,
                        onClick = onScanOrSummary
                    )
                }
                MenuActionRow(
                    if (state.isAutoPlaying) "Otomatik oynatmayı durdur" else "Otomatik oynat",
                    highlighted = state.isAutoPlaying,
                    onClick = onToggleAutoPlay
                )
                MenuActionRow(
                    if (state.autoPauseOnCritical) "Kritik anda duraklat: Açık ✓" else "Kritik anda duraklat: Kapalı",
                    highlighted = state.autoPauseOnCritical,
                    onClick = onToggleAutoPauseCritical
                )
                MenuActionRow("FEN Kopyala", onClick = onCopyFen)
                MenuActionRow("PGN Kopyala", onClick = onCopyPgn)
            }
        }
    }
}
