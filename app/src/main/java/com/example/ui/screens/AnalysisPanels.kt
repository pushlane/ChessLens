package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NavigateBefore
import androidx.compose.material.icons.filled.NavigateNext
import androidx.compose.material.icons.filled.North
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Troubleshoot
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.chess.EngineLine
import com.example.core.chess.GamePhase
import com.example.core.chess.MoveQuality
import com.example.core.chess.PhaseBreakdown
import com.example.core.chess.PieceColor
import com.example.core.chess.findAdjacentMistakeNodeId
import com.example.ui.components.ActionTooltipBox
import com.example.ui.components.EngineQuickControlsRow
import com.example.ui.components.EngineWdlTelemetryBar
import com.example.core.chess.OpeningExplorerSource
import com.example.ui.components.EvalChart
import com.example.ui.components.VariationTreeView
import com.example.ui.components.MoveQualityDot
import com.example.ui.components.MoveQualityPill
import com.example.ui.components.PhaseAcplStrip
import com.example.ui.components.PlayedVsBestEvalBar
import com.example.ui.components.PlayerComparisonTableCard
import com.example.ui.components.SpinningIcon
import com.example.ui.components.SyzygyTablebaseCard
import com.example.ui.components.badgeColor
import com.example.ui.components.springPressScale
import com.example.ui.theme.AppMotion
import com.example.ui.theme.DarkRedContainer
import com.example.ui.theme.DarkRedPrimary
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalBlunderRedSoft
import com.example.ui.theme.EvalBookGold
import com.example.ui.theme.EvalBrilliantBlue
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.EvalGoodGreenSoft
import com.example.ui.theme.EvalInaccuracyAmber
import com.example.ui.theme.EvalMistakeOrange
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessAccent
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessRoseAccent
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.WalnutGold
import com.example.ui.viewmodel.AnalysisUiState
import com.example.ui.viewmodel.EngineUiState
import com.example.ui.viewmodel.OpeningDeviation

private val BADGED_QUALITIES = setOf(
    MoveQuality.BOOK,
    MoveQuality.BRILLIANT,
    MoveQuality.GREAT,
    MoveQuality.INACCURACY,
    MoveQuality.MISTAKE,
    MoveQuality.BLUNDER
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EngineAndMovesPanel(
    state: AnalysisUiState,
    onSelectNode: (Int) -> Unit,
    onTryMoveUci: (String) -> Unit,
    onReturnMainLine: () -> Unit,
    onToggleLiveEngine: () -> Unit = {},
    onReevaluatePosition: () -> Unit = {},
    onToggleShowThreat: () -> Unit = {},
    onJumpPrevMistake: () -> Unit = {},
    onJumpNextMistake: () -> Unit = {},
    onPromoteVariation: () -> Unit = {},
    onDeleteVariation: () -> Unit = {},
    onPreviewEngineLineMove: (lineIdx: Int, line: EngineLine, moveIdx: Int) -> Unit = { _, _, _ -> },
    onSelectMultiPv: (Int) -> Unit = {},
    onToggleMultiPvArrows: () -> Unit = {},
    onGoDeeper: () -> Unit = {},
    onTogglePracticeVsEngine: () -> Unit = {}
) {
    var showEngineDetails by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Minimalist 1-row threat banner if active (PV lines already sit cleanly above the board!)
        if (state.showThreat) {
            Surface(
                color = EvalInaccuracyAmber.copy(alpha = 0.12f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("analysis_threat_readout")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    if (state.threatLoading) {
                        CircularProgressIndicator(strokeWidth = 1.8.dp, color = EvalInaccuracyAmber, modifier = Modifier.size(13.dp))
                        Text("Rakip tehdidi hesaplanıyor…", style = MaterialTheme.typography.labelSmall, color = EvalInaccuracyAmber)
                    } else if (!state.threatSan.isNullOrBlank()) {
                        Icon(Icons.Default.WarningAmber, contentDescription = null, tint = EvalInaccuracyAmber, modifier = Modifier.size(14.dp))
                        Text(
                            text = "Tehdit: ${state.threatSan}${state.threatEval?.let { " (${it.toDisplayString()})" }.orEmpty()}",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = EvalInaccuracyAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Text(
                            text = state.threatUnavailableReason ?: "Tehdit bulunamadı",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Collapsible motor detail & WDL drawer (keeps the move list front-and-center like Lichess V2)
        Surface(
            color = LichessSurface,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showEngineDetails = !showEngineDetails }
                        .testTag("analysis_engine_tools_toggle"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        val engineRes = (state.engineState as? EngineUiState.Available)?.result
                        Text(
                            text = if (!state.liveEngineEnabled) "Motor kapalı"
                            else if (engineRes != null) "${engineRes.sourceLabel} · d${engineRes.depth}"
                            else "Motor detayı",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (state.liveEngineEnabled) TextPrimary else TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (state.liveEngineEnabled) {
                            IconButton(
                                onClick = onReevaluatePosition,
                                modifier = Modifier.testTag("analysis_engine_refresh")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Pozisyonu yeniden değerlendir",
                                    tint = TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Motor detayları",
                            tint = if (showEngineDetails || state.isPracticeVsEngine || state.isGoingDeeper) LichessAccent else TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showEngineDetails || state.isPracticeVsEngine || state.isGoingDeeper,
                    enter = AppMotion.PanelEnter,
                    exit = AppMotion.PanelExit
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val currentEngineDepth = (state.engineState as? EngineUiState.Available)?.result?.depth ?: 0
                        EngineQuickControlsRow(
                            activeMultiPv = state.activeMultiPv,
                            showMultiPvArrows = state.showMultiPvArrows,
                            isGoingDeeper = state.isGoingDeeper,
                            currentDepth = currentEngineDepth,
                            isPracticeVsEngine = state.isPracticeVsEngine,
                            practiceThinking = state.practiceThinking,
                            liveEngineEnabled = state.liveEngineEnabled,
                            onSelectMultiPv = onSelectMultiPv,
                            onToggleMultiPvArrows = onToggleMultiPvArrows,
                            onGoDeeper = onGoDeeper,
                            onTogglePracticeVsEngine = onTogglePracticeVsEngine
                        )
                        if (!state.liveEngineEnabled) {
                            Text(
                                text = "Alt ortadaki SF 18 çipine dokunarak canlı motoru açabilirsin.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        } else when (val es = state.engineState) {
                            EngineUiState.Idle, EngineUiState.Loading -> {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CircularProgressIndicator(strokeWidth = 2.dp, color = LichessAccent, modifier = Modifier.size(15.dp))
                                    Text("Stockfish hesaplıyor…", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                }
                            }
                            EngineUiState.NotInCloud -> {
                                Text(
                                    "Bu pozisyon için ek varyasyon üretilemedi.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted
                                )
                            }
                            is EngineUiState.Error -> {
                                Text(es.message, style = MaterialTheme.typography.bodySmall, color = EvalBlunderRed)
                            }
                            is EngineUiState.Available -> {
                                es.result.lines.firstOrNull()?.evaluation?.let { topEval ->
                                    EngineWdlTelemetryBar(
                                        evaluation = topEval,
                                        knodes = es.result.knodes
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Lichess 7-piece Syzygy Endgame Tablebase (auto-activates when <= 7 pieces on board)
        if (state.tablebaseLoading || state.tablebaseResult != null) {
            SyzygyTablebaseCard(
                result = state.tablebaseResult,
                isLoading = state.tablebaseLoading,
                onPlayMoveUci = onTryMoveUci
            )
        }

        // #15 Played vs Best inline Eval Difference bar for selected mistakes
        val curForDiff = state.currentNode
        val parentForDiff = curForDiff?.parentId?.let { state.nodeById[it] }
        if (curForDiff != null &&
            !curForDiff.isVariation &&
            curForDiff.ply > 0 &&
            curForDiff.quality in setOf(MoveQuality.INACCURACY, MoveQuality.MISTAKE, MoveQuality.BLUNDER) &&
            curForDiff.evaluation != null &&
            parentForDiff?.evaluation != null &&
            !parentForDiff.bestMoveSan.isNullOrBlank()
        ) {
            PlayedVsBestEvalBar(
                mover = curForDiff.mover,
                playedSan = curForDiff.san,
                playedEval = curForDiff.evaluation,
                bestSan = parentForDiff.bestMoveSan,
                bestEval = parentForDiff.evaluation,
                quality = curForDiff.quality
            )
        }

        // #7 Variation tree management banner (Return / Promote / Delete)
        if (state.currentNode?.isVariation == true) {
            Surface(
                color = LichessAccent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, LichessAccent.copy(alpha = 0.35f)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("variation_controls_banner")
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Yan varyasyon",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = LichessAccent
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ActionTooltipBox(
                                title = "Ana Hatta Dön",
                                description = "Yan varyasyondan çıkıp maçın asıl oynanan hamlelerine geri döner."
                            ) {
                                TextButton(onClick = onReturnMainLine, modifier = Modifier.testTag("btn_var_return_main")) {
                                    Icon(Icons.Default.Undo, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text("Ana Hat", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            ActionTooltipBox(
                                title = "Varyasyonu Terfi Et",
                                description = "İncelediğin bu yan varyasyonu maçın ana hattı haline getirir."
                            ) {
                                TextButton(onClick = onPromoteVariation, modifier = Modifier.testTag("btn_var_promote")) {
                                    Icon(Icons.Default.North, contentDescription = null, tint = EvalGoodGreen, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text("Terfi", color = EvalGoodGreen, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            ActionTooltipBox(
                                title = "Varyasyonu Sil",
                                description = "Bu yan varyasyon dalını hamle ağacından kaldırır."
                            ) {
                                IconButton(onClick = onDeleteVariation, modifier = Modifier.testTag("btn_var_delete")) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Varyasyonu sil", tint = EvalBlunderRed, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Evaluation curve inside Engine tab so the board stays pinned at top
        if (state.nodes.size > 2) {
            EvalChart(
                nodes = state.nodes,
                currentNodeId = state.currentNodeId,
                onSelectNode = onSelectNode
            )
        }

        // Moves list with #6 quick mistake navigation (`Hata ‹ ›`)
        Surface(
            color = LichessSurface,
            border = BorderStroke(1.dp, LichessBorder),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            val moves = remember(state.nodes) { state.nodes.filter { it.ply > 0 } }
            val hasMistakes = remember(state.nodes, state.includeInaccuraciesInMistakeSave) {
                findAdjacentMistakeNodeId(state.nodes, state.currentNodeId, forward = true, includeInaccuracies = state.includeInaccuraciesInMistakeSave) != null
            }
            if (moves.isEmpty()) {
                Text(
                    "Başlangıç pozisyonu — tahtada hamle oynayarak veya üstteki motor adaylarına dokunarak analiz başlatabilirsiniz.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    modifier = Modifier.padding(14.dp)
                )
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (hasMistakes) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 6.dp, top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Hamleler",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = TextMuted
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Hata:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EvalMistakeOrange
                                )
                                ActionTooltipBox(
                                    title = "Önceki Hata",
                                    description = "Maçtaki bir önceki hatalı hamleye (? / ?? / ?!) doğrudan atlar."
                                ) {
                                    IconButton(
                                        onClick = onJumpPrevMistake,
                                        modifier = Modifier.testTag("btn_prev_mistake")
                                    ) {
                                        Icon(
                                            Icons.Default.NavigateBefore,
                                            contentDescription = "Önceki hata",
                                            tint = EvalMistakeOrange,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                ActionTooltipBox(
                                    title = "Sonraki Hata",
                                    description = "Maçtaki bir sonraki hatalı hamleye (? / ?? / ?!) doğrudan atlar."
                                ) {
                                    IconButton(
                                        onClick = onJumpNextMistake,
                                        modifier = Modifier.testTag("btn_next_mistake")
                                    ) {
                                        Icon(
                                            Icons.Default.NavigateNext,
                                            contentDescription = "Sonraki hata",
                                            tint = EvalMistakeOrange,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = LichessBorder)
                    }
                    VariationTreeView(
                        nodes = state.nodes,
                        currentNodeId = state.currentNodeId,
                        onJumpToNode = onSelectNode,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun OpeningExplorerPanel(
    state: AnalysisUiState,
    onSelectOpeningSource: (OpeningExplorerSource) -> Unit,
    onPlayOpeningMove: (String) -> Unit,
    onJumpToDeviation: () -> Unit,
    onPlayBookMoveAtDeviation: (String) -> Unit
) {
    val exp = state.openingState
    val deviation = state.openingDeviation
    val currentPly = state.currentNode?.ply ?: 0
    val nextMoveNum = (currentPly / 2) + 1
    val nextIsWhite = (currentPly % 2) == 0

    Column(
        modifier = Modifier.fillMaxWidth()
    ) {
        // Ultra-compact 30dp source strip + game count (matching chess.ceo Explorer bar)
        val overallTotal = if (exp != null) exp.totalWhite + exp.totalDraws + exp.totalBlack else 0L
        val overallWhiteScorePct = if (exp != null && overallTotal > 0L) {
            ((exp.totalWhite + exp.totalDraws * 0.5) * 100.0 / overallTotal).toInt()
        } else null
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .background(LichessSurface)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                OpeningExplorerSource.entries.forEach { src ->
                    val selected = state.openingSource == src
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .clickable { onSelectOpeningSource(src) }
                            .padding(horizontal = 7.dp)
                            .testTag("opening_filter_${src.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = src.labelTr,
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) LichessRoseAccent else TextMuted,
                            maxLines = 1
                        )
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .width(28.dp)
                                    .height(2.dp)
                                    .background(LichessRoseAccent)
                            )
                        }
                    }
                }
            }
            Text(
                text = when {
                    exp != null && !exp.isOfflineFallback && overallTotal > 0L ->
                        "${formatGameCount(overallTotal)} maç · %${overallWhiteScorePct ?: 50}"
                    !exp?.eco.isNullOrBlank() -> "${exp?.eco} ${exp?.openingName.orEmpty()}".trim()
                    exp != null -> exp.sourceLabel
                    else -> ""
                },
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.5.sp,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = LichessBorder)

        if (state.openingLoading) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp, horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(strokeWidth = 2.dp, color = LichessAccent, modifier = Modifier.size(14.dp))
                Text("Yükleniyor…", fontSize = 11.sp, color = TextMuted)
            }
        } else if (!state.openingError.isNullOrBlank()) {
            Text(
                text = state.openingError,
                color = EvalMistakeOrange,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
            )
        } else if (exp == null || exp.moves.isEmpty()) {
            Text(
                text = "Bu konum veritabanında yer almıyor.",
                fontSize = 11.sp,
                color = TextMuted,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
            )
        } else {
            // Crisp 22dp chess.ceo column header: Hamle | Oyun | Skor | Ort. | B/=/S
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .background(LichessSurface.copy(alpha = 0.55f))
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Hamle", fontSize = 10.sp, color = TextMuted, modifier = Modifier.width(62.dp))
                Text(
                    text = if (exp.isOfflineFallback) "Kaynak" else "Oyun",
                    fontSize = 10.sp,
                    color = TextMuted,
                    modifier = Modifier.width(50.dp)
                )
                if (!exp.isOfflineFallback) {
                    Text("Skor", fontSize = 10.sp, color = TextMuted, modifier = Modifier.width(46.dp))
                    Text("Ort.", fontSize = 10.sp, color = TextMuted, modifier = Modifier.width(38.dp))
                }
                Text(
                    text = if (exp.isOfflineFallback) "" else "B / = / S",
                    fontSize = 10.sp,
                    color = TextMuted,
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = LichessBorder)

            exp.moves.forEachIndexed { idx, m ->
                val rawTotal = m.whiteWins + m.draws + m.blackWins
                val isTheoryOnly = exp.isOfflineFallback || rawTotal == 0L
                val moveLabel = if (nextIsWhite) "$nextMoveNum.${m.san}" else "$nextMoveNum...${m.san}"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .background(if (idx % 2 == 1) LichessSurface.copy(alpha = 0.45f) else Color.Transparent)
                        .clickable { onPlayOpeningMove(m.uci) }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = moveLabel,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = TextPrimary,
                        modifier = Modifier.width(62.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isTheoryOnly) {
                        Text(
                            text = "Teori",
                            fontSize = 10.5.sp,
                            color = EvalBookGold,
                            modifier = Modifier.width(50.dp),
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "Oyna →",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = LichessAccent
                        )
                    } else {
                        val scorePct = ((m.whiteWins + m.draws * 0.5) * 100.0 / rawTotal)
                        val scoreColor = when {
                            scorePct >= 55.0 -> EvalGoodGreen
                            scorePct <= 45.0 -> EvalBlunderRed
                            else -> TextPrimary
                        }
                        Text(
                            text = formatGameCount(rawTotal),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = TextPrimary,
                            modifier = Modifier.width(50.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = String.format(java.util.Locale.US, "%.1f%%", scorePct),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scoreColor,
                            modifier = Modifier.width(46.dp),
                            maxLines = 1
                        )
                        Text(
                            text = m.averageRating?.toString() ?: "—",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.5.sp,
                            color = TextMuted,
                            modifier = Modifier.width(38.dp),
                            maxLines = 1
                        )
                        // Sleek 10dp W/D/L bar (Ivory / Slate / Obsidian)
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(10.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(0xFF0A0808))
                        ) {
                            if (m.whiteRatio > 0.01f) {
                                Box(
                                    modifier = Modifier
                                        .weight(m.whiteRatio)
                                        .fillMaxHeight()
                                        .background(Color(0xFFE0DAD7))
                                )
                            }
                            if (m.drawRatio > 0.01f) {
                                Box(
                                    modifier = Modifier
                                        .weight(m.drawRatio)
                                        .fillMaxHeight()
                                        .background(Color(0xFF8A8381))
                                )
                            }
                            if (m.blackRatio > 0.01f) {
                                Box(
                                    modifier = Modifier
                                        .weight(m.blackRatio)
                                        .fillMaxHeight()
                                        .background(Color(0xFF181414))
                                )
                            }
                        }
                    }
                }
                if (idx < exp.moves.lastIndex) {
                    HorizontalDivider(thickness = 0.5.dp, color = LichessBorder.copy(alpha = 0.45f))
                }
            }
        }

        if (deviation != null) {
            OpeningDeviationCard(
                deviation = deviation,
                onJumpToDeviation = onJumpToDeviation,
                onPlayBookMove = onPlayBookMoveAtDeviation
            )
        }
    }
}

private fun formatGameCount(count: Long): String = when {
    count >= 1_000_000_000L -> {
        val hundredths = (count + 5_000_000L) / 10_000_000L
        val whole = hundredths / 100L
        val frac = (hundredths % 100L).toInt()
        if (frac < 10) "$whole,0$frac Mr" else "$whole,$frac Mr"
    }
    count >= 1_000_000L -> {
        val tenths = (count + 50_000L) / 100_000L
        "${tenths / 10L},${tenths % 10L} Mn"
    }
    count >= 1_000L -> {
        val tenths = (count + 50L) / 100L
        "${tenths / 10L},${tenths % 10L} bin"
    }
    else -> count.toString()
}


