package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Troubleshoot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.chess.GamePhase
import com.example.core.chess.MoveQuality
import com.example.core.chess.PhaseBreakdown
import com.example.core.chess.PieceColor
import com.example.ui.components.ActionTooltipBox
import com.example.ui.components.AnimatedBrilliantStarIcon
import com.example.ui.components.EvalChart
import com.example.ui.components.MoveQualityDot
import com.example.ui.components.MoveQualityPill
import com.example.ui.components.PhaseAcplStrip
import com.example.ui.components.PlayerComparisonTableCard
import com.example.ui.components.SmoothProgressTrack
import com.example.ui.components.SpinningIcon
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
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.AnalysisUiState
import com.example.ui.viewmodel.OpeningDeviation
import java.util.Locale

private val SUMMARY_ORDERED_QUALITIES = listOf(
    MoveQuality.BRILLIANT,
    MoveQuality.GREAT,
    MoveQuality.BEST,
    MoveQuality.GOOD,
    MoveQuality.BOOK,
    MoveQuality.INACCURACY,
    MoveQuality.MISTAKE,
    MoveQuality.BLUNDER
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SummaryPanel(
    state: AnalysisUiState,
    onAnalyzeFullGame: () -> Unit,
    onJumpToMove: (Int) -> Unit,
    onInspectMoveOnBoard: (Int) -> Unit = onJumpToMove,
    onJumpToDeviation: () -> Unit,
    onPlayBookMoveAtDeviation: (String) -> Unit,
    onSaveGameMistakes: () -> Unit = {},
    onToggleIncludeInaccuracies: () -> Unit = {}
) {
    var activeQualityCycle by remember(state.game?.id) { mutableStateOf<MoveQuality?>(null) }
    var activeQualityIndex by remember(state.game?.id) { mutableIntStateOf(0) }
    val mainLineNodes = remember(state.nodes) { state.nodes.filter { !it.isVariation && it.ply > 0 } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            color = LichessSurface,
            border = BorderStroke(1.dp, LichessBorder),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.isFullGameAnalyzing) {
                        SpinningIcon(
                            imageVector = Icons.Default.Troubleshoot,
                            contentDescription = null,
                            tint = LichessAccent,
                            spinning = true,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        AnimatedBrilliantStarIcon(
                            tint = EvalBrilliantBlue,
                            contentDescription = null,
                            size = 18.dp
                        )
                    }
                    Text(
                        "Tam Maç Analizi",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    "Maçın başından sonuna tüm hamleleri tarar, değerlendirmeleri kalıcı olarak kaydeder ve sık yaptığın hataları kategorilere ayırır.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
                if (state.isFullGameAnalyzing) {
                    SmoothProgressTrack(
                        progress = state.fullGameProgress.coerceIn(0f, 1f),
                        color = EvalGoodGreen,
                        trackColor = LichessSurfaceElevated,
                        activeSheen = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                    )
                    Text(
                        text = state.fullGameStatus.ifBlank { "Analiz sürüyor…" },
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = EvalGoodGreen
                    )
                } else {
                    ActionTooltipBox(
                        title = "Tam Maç Analizi",
                        description = "Maçtaki tüm hamleleri seçili motorla tarar, doğruluk oranını ve hatalarını çıkarır.",
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = onAnalyzeFullGame,
                            colors = ButtonDefaults.buttonColors(containerColor = DarkRedPrimary, contentColor = TextPrimary),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .springPressScale()
                                .testTag("full_game_analyze_button")
                        ) {
                            Icon(Icons.Default.Troubleshoot, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (state.fullGameProgress >= 1f) "Maçı Yeniden Analiz Et" else "Maçı Baştan Sona Analiz Et",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (state.fullGameStatus.isNotBlank()) {
                        Text(
                            text = state.fullGameStatus,
                            style = MaterialTheme.typography.labelSmall,
                            color = EvalGoodGreen
                        )
                    }
                }
            }
        }

        if (!state.isFullGameAnalyzing && (state.fullGameProgress >= 1f || state.gameMistakeSummary != null)) {
            GameMistakesSaveCard(
                state = state,
                onSaveMistakes = onSaveGameMistakes,
                onToggleIncludeInaccuracies = onToggleIncludeInaccuracies
            )
        }

        if (state.nodes.size > 2) {
            EvalChart(
                nodes = state.nodes,
                currentNodeId = state.currentNodeId,
                onSelectNode = onInspectMoveOnBoard
            )
        }

        if (state.whiteAccuracyEst != null || state.blackAccuracyEst != null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AccuracyBox("Beyaz Doğruluk", state.whiteAccuracyEst, Modifier.weight(1f))
                AccuracyBox("Siyah Doğruluk", state.blackAccuracyEst, Modifier.weight(1f))
            }
        }

        state.playerComparison?.let { (wStats, bStats) ->
            if (wStats.moveCount > 0 || bStats.moveCount > 0) {
                PlayerComparisonTableCard(
                    whiteName = state.game?.whiteName ?: "Beyaz",
                    blackName = state.game?.blackName ?: "Siyah",
                    whiteAccuracy = state.whiteAccuracyEst,
                    blackAccuracy = state.blackAccuracyEst,
                    whiteStats = wStats,
                    blackStats = bStats
                )
            }
        }

        if (state.phaseBreakdowns.isNotEmpty()) {
            PhaseAcplStrip(
                phaseBreakdowns = state.phaseBreakdowns,
                onJumpToPhase = onInspectMoveOnBoard
            )
        }

        state.openingDeviation?.let { deviation ->
            OpeningDeviationCard(
                deviation = deviation,
                onJumpToDeviation = onJumpToDeviation,
                onPlayBookMove = onPlayBookMoveAtDeviation
            )
        }

        if (state.qualityCounts.isNotEmpty()) {
            val nodesByQuality = remember(mainLineNodes) {
                mainLineNodes.groupBy { it.quality }
            }
            Surface(
                color = LichessSurface,
                border = BorderStroke(1.dp, LichessBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Hamle Kalitesi Özeti",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Default.TouchApp,
                                contentDescription = null,
                                tint = LichessAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                "Hamleye gitmek için dokun",
                                style = MaterialTheme.typography.labelSmall,
                                color = LichessAccent
                            )
                        }
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SUMMARY_ORDERED_QUALITIES.forEach { q ->
                            val matching = nodesByQuality[q].orEmpty()
                            val count = matching.size
                            val color = q.badgeColor()
                            val isCyclingThis = activeQualityCycle == q && count > 0
                            val cycleSuffix = if (isCyclingThis && count > 1) {
                                " (${(activeQualityIndex % count) + 1}/$count)"
                            } else ""

                            Surface(
                                color = color.copy(alpha = if (isCyclingThis) 0.28f else if (count > 0) 0.16f else 0.06f),
                                border = if (isCyclingThis) {
                                    BorderStroke(1.5.dp, color)
                                } else if (count > 0) {
                                    BorderStroke(1.dp, color.copy(alpha = 0.42f))
                                } else null,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = count > 0) {
                                        val nextIdx = if (activeQualityCycle == q) {
                                            (activeQualityIndex + 1) % matching.size
                                        } else {
                                            0
                                        }
                                        activeQualityCycle = q
                                        activeQualityIndex = nextIdx
                                        onInspectMoveOnBoard(matching[nextIdx].id)
                                    }
                                    .testTag("quality_pill_${q.name.lowercase(Locale.ROOT)}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MoveQualityDot(quality = q, sizeDp = 18)
                                    Text(
                                        text = q.turkishLabel,
                                        color = if (count > 0) MaterialTheme.colorScheme.onSurface else TextMuted,
                                        fontWeight = if (isCyclingThis) FontWeight.Bold else FontWeight.Medium,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    Text(
                                        text = "$count$cycleSuffix",
                                        color = if (count > 0) color else TextMuted,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                    activeQualityCycle?.let { activeQ ->
                        val curNode = state.currentNode
                        if (curNode != null && curNode.quality == activeQ) {
                            val moveText = "${(curNode.ply + 1) / 2}.${if (curNode.mover == PieceColor.BLACK) ".." else ""} ${curNode.san}"
                            Text(
                                text = "Tahtada gösterilen: $moveText (${activeQ.turkishLabel}) • Sonrakine geçmek için etikete tekrar dokun.",
                                style = MaterialTheme.typography.labelSmall,
                                color = activeQ.badgeColor()
                            )
                        }
                    }
                }
            }
        }

        if (state.phaseBreakdowns.isNotEmpty()) {
            Surface(
                color = LichessSurface,
                border = BorderStroke(1.dp, LichessBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Oyun Fazı Dağılımı",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Kritik ana gitmek için karta dokun",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                    state.phaseBreakdowns.forEach { pb ->
                        PhaseBreakdownDetailCard(
                            pb = pb,
                            onJump = { nodeId -> onInspectMoveOnBoard(nodeId) }
                        )
                    }
                }
            }
        }

        Surface(color = LichessSurface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Kritik Dönüm Noktaları", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                if (state.turningPoints.isEmpty()) {
                    Text(
                        "Bu maçta henüz tespit edilmiş kritik hamle yok. Yukarıdaki 'Maçı Baştan Sona Analiz Et' butonuyla tüm hamleleri tarayın.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                } else {
                    state.turningPoints.forEach { tp ->
                        val isPositive = tp.quality == MoveQuality.BRILLIANT || tp.quality == MoveQuality.GREAT
                        val tpColor = tp.quality.badgeColor()
                        Surface(
                            color = LichessSurfaceElevated,
                            border = BorderStroke(0.8.dp, tpColor.copy(alpha = 0.25f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onJumpToMove(tp.id) }
                                .springPressScale()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(18.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(tpColor)
                                    )
                                    Text(
                                        text = "${(tp.ply + 1) / 2}.${if (tp.mover == PieceColor.BLACK) ".." else ""} ${tp.san}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        softWrap = false,
                                        maxLines = 1
                                    )
                                    MoveQualityPill(tp.quality)
                                }
                                Text(
                                    text = when (tp.quality) {
                                        MoveQuality.BRILLIANT -> "Fedakâr!"
                                        MoveQuality.GREAT -> "Tek iyi"
                                        else -> "-${tp.cpLoss} cp"
                                    },
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isPositive) tpColor else EvalBlunderRed,
                                    softWrap = false,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhaseBreakdownDetailCard(
    pb: PhaseBreakdown,
    onJump: (Int) -> Unit
) {
    val phaseIcon = when (pb.phase) {
        GamePhase.OPENING -> Icons.Default.Flag
        GamePhase.MIDDLEGAME -> Icons.Default.GridOn
        GamePhase.ENDGAME -> Icons.Default.EmojiEvents
    }
    val acc = pb.accuracyEst
    val accentColor = when {
        acc == null -> LichessAccent
        acc >= 82 -> EvalGoodGreen
        acc >= 65 -> EvalInaccuracyAmber
        else -> EvalBlunderRed
    }
    val targetNodeId = pb.worstNodeId ?: pb.firstNodeId
    val animatedAccState = animateFloatAsState(
        targetValue = ((acc ?: 50) / 100f).coerceIn(0.05f, 1f),
        animationSpec = AppMotion.SmoothFloatSpring,
        label = "phaseAcc_${pb.phase.name}"
    )
    val moveRangeLabel = if (pb.startMoveNum > 0 && pb.endMoveNum >= pb.startMoveNum) {
        "Hamle ${pb.startMoveNum}–${pb.endMoveNum} • ${pb.moveCount} yarı-hamle"
    } else {
        "${pb.moveCount} yarı-hamle"
    }

    Surface(
        color = LichessSurfaceElevated,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.28f)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = targetNodeId != null) {
                if (targetNodeId != null) onJump(targetNodeId)
            }
            .testTag("phase_card_${pb.phase.name.lowercase(Locale.ROOT)}")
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = accentColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(
                            imageVector = phaseIcon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(16.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pb.phase.turkishLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = moveRangeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (acc != null) {
                        Surface(
                            color = accentColor.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "%$acc",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                style = MaterialTheme.typography.labelMedium,
                                color = accentColor,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (pb.avgCpLoss > 0) {
                        Text(
                            text = "Ort. -${pb.avgCpLoss}cp",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
            }

            if (acc != null) {
                LinearProgressIndicator(
                    progress = { animatedAccState.value },
                    color = accentColor,
                    trackColor = LichessSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (pb.brilliantOrGreat > 0) {
                    PhaseMiniChip("${pb.brilliantOrGreat} Parlak/İyi!", EvalBrilliantBlue)
                }
                if (pb.bestOrGood > 0) {
                    PhaseMiniChip("${pb.bestOrGood} Sağlam", EvalGoodGreen)
                }
                if (pb.inaccuracies > 0) {
                    PhaseMiniChip("${pb.inaccuracies} Şüpheli (?!)", EvalInaccuracyAmber)
                }
                if (pb.mistakes > 0) {
                    PhaseMiniChip("${pb.mistakes} Hata (?)", EvalMistakeOrange)
                }
                if (pb.blunders > 0) {
                    PhaseMiniChip("${pb.blunders} Çift Soru (??)", EvalBlunderRed)
                }
            }

            if (pb.verdictTr.isNotBlank()) {
                Text(
                    text = pb.verdictTr,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }
    }
}

@Composable
private fun PhaseMiniChip(text: String, accent: Color) {
    Surface(
        color = accent.copy(alpha = 0.14f),
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun AccuracyBox(label: String, accuracy: Int?, modifier: Modifier = Modifier) {
    val accColor = when {
        accuracy == null -> TextMuted
        accuracy >= 80 -> EvalGoodGreen
        accuracy >= 60 -> EvalInaccuracyAmber
        else -> EvalBlunderRed
    }
    Surface(
        color = LichessSurface,
        border = BorderStroke(1.dp, if (accuracy != null) accColor.copy(alpha = 0.35f) else LichessBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(accColor.copy(alpha = if (accuracy != null) 0.7f else 0.2f))
            )
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                Text(
                    text = if (accuracy != null) "%$accuracy" else "—",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.headlineSmall,
                    color = accColor,
                    softWrap = false,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OpeningDeviationCard(
    deviation: OpeningDeviation,
    onJumpToDeviation: () -> Unit,
    onPlayBookMove: (String) -> Unit
) {
    val moveLabel = "${(deviation.ply + 1) / 2}.${if (deviation.mover == PieceColor.BLACK) ".." else ""} ${deviation.playedSan}"
    Surface(
        color = LichessSurfaceElevated,
        border = BorderStroke(1.dp, EvalBookGold.copy(alpha = 0.45f)),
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = DarkRedContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(
                            Icons.Default.MenuBook,
                            contentDescription = null,
                            tint = EvalBookGold,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Kitaptan İlk Sapma",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = EvalBookGold
                        )
                        Text(
                            text = "${deviation.eco.orEmpty()} ${deviation.openingName}".trim(),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    color = EvalBlunderRedSoft,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = moveLabel,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelSmall,
                        color = EvalBlunderRed,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                    )
                }
            }

            if (deviation.cpLoss > 0 || deviation.isTransposition) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (deviation.cpLoss > 0) {
                        Surface(
                            color = EvalBlunderRedSoft,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "-${deviation.cpLoss} cp${if (deviation.winDrop >= 1.0) " (%${deviation.winDrop.toInt()})" else ""}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelSmall,
                                color = EvalBlunderRed,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (deviation.isTransposition && !deviation.transposedOpeningName.isNullOrBlank()) {
                        Surface(
                            color = EvalGoodGreenSoft,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "Transpozisyon: ${deviation.transposedOpeningName}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = EvalGoodGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            if (deviation.bookContinuations.isNotEmpty()) {
                Text(
                    text = "Teorideki devam hamleleri (denemek için dokun):",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    deviation.bookContinuations.take(5).forEach { m ->
                        Surface(
                            color = LichessSurface,
                            border = BorderStroke(1.dp, EvalBookGold.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onPlayBookMove(m.uci) }
                        ) {
                            Text(
                                text = m.san,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onJumpToDeviation,
                border = BorderStroke(1.dp, EvalBookGold.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("btn_jump_opening_deviation")
            ) {
                Icon(Icons.Default.MenuBook, contentDescription = null, tint = EvalBookGold, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Sapmaya Git ($moveLabel)", color = TextPrimary, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameMistakesSaveCard(
    state: AnalysisUiState,
    onSaveMistakes: () -> Unit,
    onToggleIncludeInaccuracies: () -> Unit
) {
    val summary = state.gameMistakeSummary
    val mistakeCount = summary?.mistakes?.size ?: 0
    val sortedCategories = remember(summary) {
        summary?.countsByCategory?.entries?.sortedByDescending { it.value }.orEmpty()
    }

    Surface(
        color = LichessSurfaceElevated,
        border = BorderStroke(
            1.dp,
            if (state.mistakesSavedForCurrentGame) EvalGoodGreen.copy(alpha = 0.5f)
            else LichessAccent.copy(alpha = 0.45f)
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("game_mistakes_save_card")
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (state.mistakesSavedForCurrentGame) Icons.Default.CheckCircle else Icons.Default.Psychology,
                        contentDescription = null,
                        tint = if (state.mistakesSavedForCurrentGame) EvalGoodGreen else LichessAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Maç Hata Kategorileri",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        val scopeLabel = when (summary?.filteredToUserColor) {
                            PieceColor.WHITE -> "Beyaz (senin) ??, ? ve ?! hataların"
                            PieceColor.BLACK -> "Siyah (senin) ??, ? ve ?! hataların"
                            null -> "Maçtaki ??, ? ve ?! hamleleri"
                        }
                        Text(
                            text = scopeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
                FilterChip(
                    selected = state.includeInaccuraciesInMistakeSave,
                    onClick = onToggleIncludeInaccuracies,
                    label = { Text("?! dahil", style = MaterialTheme.typography.labelSmall) },
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = state.includeInaccuraciesInMistakeSave,
                        borderColor = LichessBorder,
                        selectedBorderColor = LichessAccent
                    ),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = LichessSurface,
                        labelColor = TextMuted,
                        selectedContainerColor = DarkRedContainer,
                        selectedLabelColor = LichessAccent
                    ),
                    modifier = Modifier.testTag("toggle_include_inaccuracies")
                )
            }

            if (mistakeCount == 0) {
                Text(
                    text = "Bu maçta tespit edilen çift soru (??), hata (?) veya şüpheli (?!) hamle yok — çok temiz oynadın!",
                    style = MaterialTheme.typography.bodySmall,
                    color = EvalGoodGreen
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if ((summary?.blunderCount ?: 0) > 0) {
                        Surface(color = EvalBlunderRedSoft, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = "${summary?.blunderCount} Çift Soru (??)",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelSmall,
                                color = EvalBlunderRed,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if ((summary?.mistakeCount ?: 0) > 0) {
                        Surface(color = EvalMistakeOrange.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = "${summary?.mistakeCount} Hata (?)",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelSmall,
                                color = EvalMistakeOrange,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if ((summary?.inaccuracyCount ?: 0) > 0) {
                        Surface(color = EvalInaccuracyAmber.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = "${summary?.inaccuracyCount} Şüpheli (?!)",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelSmall,
                                color = EvalInaccuracyAmber,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sortedCategories.forEach { (cat, count) ->
                        Surface(
                            color = LichessSurface,
                            border = BorderStroke(1.dp, LichessAccent.copy(alpha = 0.3f)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = cat.turkishLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "×$count",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LichessAccent
                                )
                            }
                        }
                    }
                }

                ActionTooltipBox(
                    title = "Hataları Profile Kaydet",
                    description = "Bu maçtaki hataları kalıcı Hata Profiline ve aralıklı tekrar (SRS) havuzuna ekler.",
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onSaveMistakes,
                        enabled = !state.isSavingMistakes,
                        border = BorderStroke(1.dp, LichessAccent.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_game_mistakes_button")
                    ) {
                        if (state.isSavingMistakes) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = LichessAccent, modifier = Modifier.size(16.dp))
                        } else {
                            Icon(
                                imageVector = if (state.mistakesSavedForCurrentGame) Icons.Default.CheckCircle else Icons.Default.Save,
                                contentDescription = null,
                                tint = if (state.mistakesSavedForCurrentGame) EvalGoodGreen else LichessAccent,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (state.mistakesSavedForCurrentGame) "Hata Profiline Kaydedildi" else "Hataları Profile Kaydet ($mistakeCount)",
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            state.mistakesSaveMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = EvalGoodGreen,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
