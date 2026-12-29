package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.chess.Evaluation
import com.example.core.chess.GamePhase
import com.example.core.chess.MoveQuality
import com.example.core.chess.PhaseBreakdown
import com.example.core.chess.PieceColor
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalBlunderRedSoft
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.EvalGoodGreenSoft
import com.example.ui.theme.EvalInaccuracyAmber
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * #12 Compact 3-column Phase ACPL comparison strip (Açılış • Orta Oyun • Oyun Sonu).
 * Tapping a phase jumps directly to that phase's most critical move.
 */
@Composable
fun PhaseAcplStrip(
    phaseBreakdowns: List<PhaseBreakdown>,
    onJumpToPhase: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (phaseBreakdowns.isEmpty()) return
    val byPhase = phaseBreakdowns.associateBy { it.phase }
    val phases = listOf(GamePhase.OPENING, GamePhase.MIDDLEGAME, GamePhase.ENDGAME)

    Surface(
        color = LichessSurface,
        border = BorderStroke(1.dp, LichessBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("phase_acpl_strip")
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
                Text(
                    text = "Faz Bazlı Ortalama Kayıp (ACPL)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Düşük = daha temiz",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    softWrap = false
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                phases.forEach { phase ->
                    val pb = byPhase[phase]
                    val targetId = pb?.worstNodeId ?: pb?.firstNodeId
                    val acpl = pb?.avgCpLoss
                    val accent = when {
                        pb == null -> TextMuted
                        acpl == null || pb.accuracyEst == null -> TextMuted
                        acpl <= 25 -> EvalGoodGreen
                        acpl <= 60 -> EvalInaccuracyAmber
                        else -> EvalBlunderRed
                    }
                    Surface(
                        color = LichessSurfaceElevated,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (pb != null) accent.copy(alpha = 0.35f) else LichessBorder
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = targetId != null) {
                                if (targetId != null) onJumpToPhase(targetId)
                            }
                            .testTag("acpl_phase_${phase.name.lowercase()}")
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.5.dp)
                                    .background(accent.copy(alpha = if (pb != null) 0.75f else 0.18f))
                            )
                            Column(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 9.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = when (phase) {
                                        GamePhase.OPENING -> "Açılış"
                                        GamePhase.MIDDLEGAME -> "Orta Oyun"
                                        GamePhase.ENDGAME -> "Oyun Sonu"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (pb != null && pb.accuracyEst != null) "-${pb.avgCpLoss}" else "—",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = accent,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Text(
                                    text = if (pb?.accuracyEst != null) "%${pb.accuracyEst} • cp" else "Veri yok",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * #15 Visual Eval-Difference Comparison Bar contrasting the user's played move
 * against the engine's best recommendation (win chance % + centipawn delta).
 */
@Composable
fun PlayedVsBestEvalBar(
    mover: PieceColor,
    playedSan: String,
    playedEval: Evaluation,
    bestSan: String,
    bestEval: Evaluation,
    quality: MoveQuality,
    modifier: Modifier = Modifier
) {
    val bestWin = bestEval.moverWinPercent(mover).coerceIn(0.0, 100.0)
    val playedWin = playedEval.moverWinPercent(mover).coerceIn(0.0, 100.0)
    val winDrop = (bestWin - playedWin).coerceAtLeast(0.0)
    val qualityColor = quality.badgeColor()

    val cpBest = bestEval.cp ?: bestEval.mate?.let { if (it > 0) 1000 else -1000 }
    val cpPlayed = playedEval.cp ?: playedEval.mate?.let { if (it > 0) 1000 else -1000 }
    val cpGap = if (cpBest != null && cpPlayed != null) {
        (if (mover == PieceColor.WHITE) cpBest - cpPlayed else cpPlayed - cpBest).coerceAtLeast(0)
    } else null

    Surface(
        color = LichessSurfaceElevated,
        border = BorderStroke(1.dp, qualityColor.copy(alpha = 0.38f)),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("eval_diff_comparison_bar")
    ) {
        Column(
            modifier = Modifier.padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    MoveQualityDot(quality = quality, sizeDp = 18)
                    Text(
                        text = "Oynanan vs En İyi",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    color = if (winDrop >= 5.0) EvalBlunderRedSoft else EvalGoodGreenSoft,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    val gapText = buildString {
                        append("-${winDrop.roundToInt()}%")
                        if (cpGap != null && cpGap >= 15) {
                            append(" (${String.format(Locale.US, "-%.1f", abs(cpGap) / 100.0)})")
                        }
                    }
                    Text(
                        text = gapText,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (winDrop >= 5.0) EvalBlunderRed else EvalGoodGreen,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            EvalBarRow(
                label = "Oynanan",
                san = playedSan,
                evalText = playedEval.toDisplayString(),
                winPct = playedWin,
                barColor = qualityColor
            )
            EvalBarRow(
                label = "En İyi",
                san = bestSan,
                evalText = bestEval.toDisplayString(),
                winPct = bestWin,
                barColor = EvalGoodGreen
            )
        }
    }
}

@Composable
private fun EvalBarRow(
    label: String,
    san: String,
    evalText: String,
    winPct: Double,
    barColor: Color
) {
    val frac = (winPct / 100.0).toFloat().coerceIn(0.03f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
                Text(
                    text = san,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary
                )
            }
            Text(
                text = "$evalText  •  %${winPct.roundToInt()}",
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelSmall,
                color = barColor,
                softWrap = false,
                maxLines = 1
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(LichessSurface)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(4.dp))
                    .background(barColor)
            )
        }
    }
}
