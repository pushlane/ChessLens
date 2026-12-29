package com.example.ui.components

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.chess.Evaluation
import com.example.core.chess.LichessEngineEnhancements
import com.example.core.chess.PlayerSideStats
import com.example.core.chess.TablebaseOutcome
import com.example.core.chess.TablebaseResult
import com.example.ui.theme.EngineArrowPalette
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.EvalGoodGreenSoft
import com.example.ui.theme.EvalInaccuracyAmber
import com.example.ui.theme.EvalMistakeOrange
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

/**
 * Lichess / Stockfish-style WDL (White Win / Draw / Black Win %) bar with knodes telemetry.
 */
@Composable
fun EngineWdlTelemetryBar(
    evaluation: Evaluation,
    knodes: Int,
    modifier: Modifier = Modifier
) {
    val wdl = remember(evaluation.cp, evaluation.mate) {
        LichessEngineEnhancements.computeWdlProbabilities(evaluation)
    }
    val knodesText = remember(knodes) { LichessEngineEnhancements.formatKnodes(knodes) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("engine_wdl_bar"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(LichessSurfaceElevated)
        ) {
            if (wdl.whiteWinPct > 0) {
                Box(
                    modifier = Modifier
                        .weight(wdl.whiteWinPct.toFloat())
                        .fillMaxHeight()
                        .background(Color(0xFFEAEAEA))
                )
            }
            if (wdl.drawPct > 0) {
                Box(
                    modifier = Modifier
                        .weight(wdl.drawPct.toFloat())
                        .fillMaxHeight()
                        .background(Color(0xFF757B84))
                )
            }
            if (wdl.blackWinPct > 0) {
                Box(
                    modifier = Modifier
                        .weight(wdl.blackWinPct.toFloat())
                        .fillMaxHeight()
                        .background(Color(0xFF2B2E33))
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "B %${wdl.whiteWinPct} • = %${wdl.drawPct} • S %${wdl.blackWinPct}",
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1,
                softWrap = false
            )
            if (knodesText.isNotEmpty()) {
                Text(
                    text = "$knodesText düğüm",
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

/**
 * Lichess mobile-inspired quick engine toolbar right inside the Motor card:
 * - PV count switcher (`1 | 2 | 3`)
 * - Multi-PV board arrows toggle (`Oklar`)
 * - On-demand deeper Stockfish search (`+4 Derin`)
 * - Practice vs Computer from current FEN (`Pratik`)
 */
@Composable
fun EngineQuickControlsRow(
    activeMultiPv: Int,
    showMultiPvArrows: Boolean,
    isGoingDeeper: Boolean,
    currentDepth: Int,
    isPracticeVsEngine: Boolean,
    practiceThinking: Boolean,
    liveEngineEnabled: Boolean,
    onSelectMultiPv: (Int) -> Unit,
    onToggleMultiPvArrows: () -> Unit,
    onGoDeeper: () -> Unit,
    onTogglePracticeVsEngine: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Multi-PV 1 | 2 | 3 selector
        ActionTooltipBox(
            title = "Varyant Sayısı (Multi-PV)",
            description = "Motorun aynı anda hesaplayacağı en iyi hamle satırı sayısını (1, 2 veya 3) seçer."
        ) {
            Surface(
                color = LichessSurfaceElevated,
                border = BorderStroke(1.dp, LichessBorder),
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "PV",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        modifier = Modifier.padding(start = 7.dp, end = 3.dp)
                    )
                    listOf(1, 2, 3).forEach { pv ->
                        val selected = activeMultiPv == pv
                        Surface(
                            color = if (selected) EvalGoodGreen.copy(alpha = 0.22f) else Color.Transparent,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onSelectMultiPv(pv) }
                                .testTag("btn_quick_pv_$pv")
                        ) {
                            Text(
                                text = "$pv",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) EvalGoodGreen else TextMuted,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }

        // Multi-PV arrows toggle
        ActionTooltipBox(
            title = "Motor Okları",
            description = "En iyi 1., 2. ve 3. motor önerilerini kademeli mavi oklarla tahta üzerinde gösterir veya gizler."
        ) {
            CompactEngineChip(
                label = "Oklar",
                icon = Icons.Default.NearMe,
                active = showMultiPvArrows && liveEngineEnabled,
                activeColor = EngineArrowPalette.PrimaryBlue,
                onClick = onToggleMultiPvArrows,
                tag = "btn_toggle_multipv_arrows"
            )
        }

        // Go Deeper (+4 plies) button
        ActionTooltipBox(
            title = "Daha Derin Analiz (+4)",
            description = "Stockfish'i mevcut konumda +4 kat daha derine indirerek çok daha hassas hesap yaptırır."
        ) {
            Surface(
                color = if (isGoingDeeper) EvalGoodGreenSoft else LichessSurfaceElevated,
                border = BorderStroke(
                    1.dp,
                    if (isGoingDeeper) EvalGoodGreen.copy(alpha = 0.7f) else LichessBorder
                ),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !isGoingDeeper && currentDepth < 24) { onGoDeeper() }
                    .testTag("btn_go_deeper")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isGoingDeeper) {
                        CircularProgressIndicator(
                            strokeWidth = 1.8.dp,
                            color = EvalGoodGreen,
                            modifier = Modifier.size(13.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.AddCircleOutline,
                            contentDescription = "Daha derin analiz et",
                            tint = if (currentDepth < 24) EvalGoodGreen else TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = if (isGoingDeeper) "Derin…" else "+4 Derin",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (currentDepth < 24) EvalGoodGreen else TextMuted,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Practice vs Computer from current position
        ActionTooltipBox(
            title = "Bilgisayara Karşı Pratik",
            description = "Bu konumdan itibaren Stockfish'e karşı oynayarak pozisyonu canlı pratik yapmanı sağlar."
        ) {
            Surface(
                color = if (isPracticeVsEngine) EvalGoodGreenSoft else LichessSurfaceElevated,
                border = BorderStroke(
                    1.dp,
                    if (isPracticeVsEngine) EvalGoodGreen.copy(alpha = 0.7f) else LichessBorder
                ),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onTogglePracticeVsEngine() }
                    .testTag("btn_toggle_practice_engine")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (practiceThinking) {
                        CircularProgressIndicator(
                            strokeWidth = 1.8.dp,
                            color = EvalGoodGreen,
                            modifier = Modifier.size(13.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.SmartToy,
                            contentDescription = "Bu konumdan bilgisayarla pratik yap",
                            tint = if (isPracticeVsEngine) EvalGoodGreen else TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = if (isPracticeVsEngine) "Pratik Açık" else "Pratik",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isPracticeVsEngine) FontWeight.Bold else FontWeight.Medium,
                        color = if (isPracticeVsEngine) EvalGoodGreen else TextMuted,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactEngineChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    tag: String
) {
    Surface(
        color = if (active) activeColor.copy(alpha = 0.2f) else LichessSurfaceElevated,
        border = BorderStroke(1.dp, if (active) activeColor.copy(alpha = 0.65f) else LichessBorder),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) activeColor else TextMuted,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = if (active) activeColor else TextMuted,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * 7-piece Syzygy Endgame Tablebase card (powered by official Lichess Tablebase API).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SyzygyTablebaseCard(
    result: TablebaseResult?,
    isLoading: Boolean,
    onPlayMoveUci: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!isLoading && result == null) return

    Surface(
        color = LichessSurface,
        border = BorderStroke(1.dp, EvalGoodGreen.copy(alpha = 0.4f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("syzygy_tablebase_card")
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
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.EmojiEvents,
                        contentDescription = null,
                        tint = EvalGoodGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Syzygy 7-Taş Tablosu",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
                if (result != null) {
                    val outcomeColor = tablebaseOutcomeColor(result.outcome)
                    val dist = LichessEngineEnhancements.formatTablebaseDistance(result.dtz, result.dtm)
                    val badgeText = when {
                        result.checkmate -> "Şah Mat"
                        result.stalemate -> "Pat"
                        result.insufficientMaterial -> "Yetersiz Materyal"
                        dist != null -> "${result.outcome.labelTr} • $dist"
                        else -> result.outcome.labelTr
                    }
                    Surface(
                        color = outcomeColor.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = badgeText,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelSmall,
                            color = outcomeColor,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (isLoading && result == null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = EvalGoodGreen, modifier = Modifier.size(15.dp))
                    Text("Lichess Syzygy kesin oyunsonu tablosu sorgulanıyor…", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
            } else if (result != null && result.moves.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    result.moves.take(10).forEach { move ->
                        val color = tablebaseOutcomeColor(move.outcomeForMover)
                        val distLabel = LichessEngineEnhancements.formatTablebaseDistance(move.dtz, move.dtm)
                        Surface(
                            color = color.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, color.copy(alpha = 0.42f)),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onPlayMoveUci(move.uci) }
                                .testTag("tablebase_move_${move.uci}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = move.san,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Text(
                                    text = distLabel ?: move.outcomeForMover.labelTr,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = color,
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

private fun tablebaseOutcomeColor(outcome: TablebaseOutcome): Color = when (outcome) {
    TablebaseOutcome.WIN, TablebaseOutcome.CURSED_WIN -> EvalGoodGreen
    TablebaseOutcome.DRAW -> EvalInaccuracyAmber
    TablebaseOutcome.BLESSED_LOSS, TablebaseOutcome.LOSS -> EvalBlunderRed
    TablebaseOutcome.UNKNOWN -> TextMuted
}

/**
 * Lichess mobile `analysis_summary.dart`-style side-by-side White vs Black comparison table.
 */
@Composable
fun PlayerComparisonTableCard(
    whiteName: String,
    blackName: String,
    whiteAccuracy: Int?,
    blackAccuracy: Int?,
    whiteStats: PlayerSideStats,
    blackStats: PlayerSideStats,
    modifier: Modifier = Modifier
) {
    if (whiteStats.moveCount == 0 && blackStats.moveCount == 0) return

    Surface(
        color = LichessSurface,
        border = BorderStroke(1.dp, LichessBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("player_comparison_table")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = whiteName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Karşılaştırma",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(104.dp)
                )
                Text(
                    text = blackName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider(thickness = 1.dp, color = LichessBorder)
            ComparisonStatRow(
                leftValue = whiteAccuracy?.let { "%$it" } ?: "—",
                metricLabel = "Doğruluk",
                rightValue = blackAccuracy?.let { "%$it" } ?: "—",
                accent = EvalGoodGreen
            )
            ComparisonStatRow(
                leftValue = "${whiteStats.acpl}",
                metricLabel = "Ort. CP Kaybı",
                rightValue = "${blackStats.acpl}",
                accent = TextPrimary
            )
            ComparisonStatRow(
                leftValue = "${whiteStats.bestOrBetter}",
                metricLabel = "En İyi / Parlak",
                rightValue = "${blackStats.bestOrBetter}",
                accent = EvalGoodGreen
            )
            ComparisonStatRow(
                leftValue = "${whiteStats.inaccuracies}",
                metricLabel = "Şüpheli (?!)",
                rightValue = "${blackStats.inaccuracies}",
                accent = EvalInaccuracyAmber
            )
            ComparisonStatRow(
                leftValue = "${whiteStats.mistakes}",
                metricLabel = "Hata (?)",
                rightValue = "${blackStats.mistakes}",
                accent = EvalMistakeOrange
            )
            ComparisonStatRow(
                leftValue = "${whiteStats.blunders}",
                metricLabel = "Çift Soru (??)",
                rightValue = "${blackStats.blunders}",
                accent = EvalBlunderRed
            )
        }
    }
}

@Composable
private fun ComparisonStatRow(
    leftValue: String,
    metricLabel: String,
    rightValue: String,
    accent: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = leftValue,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = metricLabel,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.width(104.dp)
        )
        Text(
            text = rightValue,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
    }
}
