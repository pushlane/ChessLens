package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.chess.GameSummaryItem
import com.example.core.chess.PieceColor
import com.example.ui.components.ActionTooltipBox
import com.example.ui.components.AnimatedBatchRadarIcon
import com.example.ui.components.AnimatedMetricText
import com.example.ui.components.ChessEmblemTile
import com.example.ui.components.ChessTileTone
import com.example.ui.components.PulsingIcon
import com.example.ui.components.SmoothProgressTrack
import com.example.ui.components.floatingElevationBounce
import com.example.ui.components.springPressScale
import com.example.ui.theme.ActionBluePrimary
import com.example.ui.theme.DarkRedContainer
import com.example.ui.theme.DarkRedPrimary
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalBlunderRedSoft
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.EvalGoodGreenSoft
import com.example.ui.theme.EvalInaccuracyAmber
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessAccent
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.WalnutGold
import com.example.ui.viewmodel.BatchAnalysisUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal val sharedDateFormat = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat =
        SimpleDateFormat("dd MMM", Locale.forLanguageTag("tr"))
}

internal val IMPORT_TAB_LABELS = listOf("PGN", "FEN", "Maç URL", "Study")

internal fun speedLabelTr(speed: String): String = when (speed.lowercase()) {
    "bullet" -> "Kurşun"
    "blitz" -> "Yıldırım"
    "rapid" -> "Hızlı"
    "classical" -> "Klasik"
    "correspondence" -> "Yazışmalı"
    else -> speed.replaceFirstChar { it.uppercase() }
}

internal fun formatDurationTr(totalSec: Long): String {
    val safe = totalSec.coerceAtLeast(0L)
    val mins = safe / 60L
    val secs = safe % 60L
    return if (mins > 0L) "${mins} dk ${secs} sn" else "${secs} sn"
}

@Composable
internal fun BatchAnalysisLaunchCard(
    totalGames: Int,
    selectionMode: Boolean,
    selectedCount: Int,
    onAnalyzeAll: () -> Unit,
    onToggleSelectionMode: () -> Unit
) {
    Surface(
        color = LichessSurface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .floatingElevationBounce(active = selectionMode)
            .testTag("batch_launch_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ChessEmblemTile(
                    icon = Icons.Default.Analytics,
                    tone = ChessTileTone.OLIVE,
                    size = 34.dp,
                    cornerRadius = 10.dp
                )
                Text(
                    text = if (selectionMode) "$selectedCount maç seçildi" else "Toplu Analiz",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionTooltipBox(
                    title = "Toplu Maç Analizi",
                    description = "Filtrelenen maçları sırayla motorla analiz eder ve tüm hatalarını Hata Profiline kaydeder.",
                    modifier = Modifier.weight(1.25f)
                ) {
                    Button(
                        onClick = onAnalyzeAll,
                        colors = ButtonDefaults.buttonColors(containerColor = ActionBluePrimary, contentColor = TextPrimary),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .springPressScale()
                            .testTag("batch_analyze_all_button")
                    ) {
                        PulsingIcon(
                            imageVector = Icons.Default.Analytics,
                            contentDescription = null,
                            tint = TextPrimary,
                            active = true,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Analiz Et ($totalGames)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                ActionTooltipBox(
                    title = if (selectionMode) "Seçim Modunu Kapat" else "Maç Seçerek Analiz Et",
                    description = "Yalnızca istediğin maçları tek tek işaretleyip toplu analiz yapmanı sağlar.",
                    modifier = Modifier.weight(0.75f)
                ) {
                    OutlinedButton(
                        onClick = onToggleSelectionMode,
                        border = BorderStroke(0.8.dp, if (selectionMode) LichessAccent else LichessBorder.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("toggle_select_games_button")
                    ) {
                        Icon(
                            imageVector = if (selectionMode) Icons.Default.Close else Icons.Default.Checklist,
                            contentDescription = null,
                            tint = LichessAccent,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (selectionMode) "Kapat" else "Seç",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun BatchAnalysisProgressCard(
    state: BatchAnalysisUiState,
    onCancel: () -> Unit
) {
    val overallProgress = if (state.totalGames > 0) {
        ((state.completedGames.toFloat() + state.currentGameProgress) / state.totalGames.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        color = DarkRedContainer,
        border = BorderStroke(1.dp, LichessAccent.copy(alpha = 0.6f)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("batch_progress_card")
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
                    AnimatedBatchRadarIcon(
                        scanning = !state.isCancelling,
                        tint = LichessAccent,
                        contentDescription = "Toplu analiz tarıyor",
                        size = 20.dp
                    )
                    Text(
                        text = if (state.isCancelling) "İptal ediliyor…" else "Toplu Analiz",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${state.completedGames}/${state.totalGames}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelMedium,
                        color = LichessAccent,
                        softWrap = false,
                        maxLines = 1
                    )
                    Surface(
                        color = LichessAccent.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "%${(overallProgress * 100f).toInt()}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                            softWrap = false,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { overallProgress },
                color = LichessAccent,
                trackColor = LichessSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )

            if (state.currentGameLabel.isNotBlank()) {
                Text(
                    text = state.currentGameLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val etaText = state.estimatedRemainingSeconds?.let { "Kalan ~${formatDurationTr(it)}" } ?: "Hesaplanıyor…"
                val speedText = if (state.gamesPerMinute >= 0.5f) {
                    String.format(java.util.Locale.forLanguageTag("tr-TR"), "%.1f maç/dk", state.gamesPerMinute)
                } else ""
                Text(
                    text = listOfNotNull(
                        etaText,
                        speedText.takeIf { it.isNotBlank() }
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (state.cacheOrSkipPct > 0) {
                    Text(
                        text = "Önbellek/atlanan %${state.cacheOrSkipPct}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = ActionBluePrimary,
                        softWrap = false,
                        maxLines = 1
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Geçen: ${formatDurationTr(state.elapsedSeconds)}" +
                        if (state.activePresetLabel.isNotBlank()) " • ${state.activePresetLabel}" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${state.totalMistakesSaved} hata",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = EvalGoodGreen,
                    softWrap = false,
                    maxLines = 1
                )
            }

            val context = LocalContext.current
            Text(
                text = "Her 15 maçta ve iptalde kaydedilir • Ekran kilitlense de sürer",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    enabled = !state.isCancelling,
                    border = BorderStroke(1.dp, EvalInaccuracyAmber.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("cancel_batch_analysis_button")
                ) {
                    Icon(Icons.Default.StopCircle, contentDescription = null, tint = EvalInaccuracyAmber, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (state.isCancelling) "Tamamlananlar korunuyor…" else "İptal Et",
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                TextButton(
                    onClick = {
                        runCatching {
                            val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("batch_battery_settings_button")
                ) {
                    Text(
                        text = "Pil Ayarı",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
internal fun BatchAnalysisResultBanner(
    summary: String?,
    error: String?,
    onDismiss: () -> Unit
) {
    val isError = !error.isNullOrBlank()
    Surface(
        color = if (isError) EvalBlunderRedSoft else EvalGoodGreenSoft,
        border = BorderStroke(1.dp, (if (isError) EvalBlunderRed else EvalGoodGreen).copy(alpha = 0.5f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("batch_result_banner")
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (isError) Icons.Default.Close else Icons.Default.CheckCircle,
                contentDescription = null,
                tint = if (isError) EvalBlunderRed else EvalGoodGreen,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = error ?: summary.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = "Kapat", tint = TextMuted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
internal fun HomeStatCard(
    title: String,
    icon: ImageVector,
    value: String,
    accent: Color,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) DarkRedContainer else LichessSurface,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick).springPressScale()
                else Modifier
            )
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) TextPrimary else TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            AnimatedMetricText(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
internal fun GameSummaryCard(
    game: GameSummaryItem,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val dateStr = remember(game.dateMillis) {
        if (game.dateMillis > 0L) {
            runCatching { sharedDateFormat.get()?.format(Date(game.dateMillis)).orEmpty() }.getOrDefault("")
        } else ""
    }
    val outcomeColor = when (game.userColor) {
        PieceColor.WHITE -> when (game.result) {
            "1-0" -> EvalGoodGreen
            "0-1" -> EvalBlunderRed
            else -> TextMuted
        }
        PieceColor.BLACK -> when (game.result) {
            "0-1" -> EvalGoodGreen
            "1-0" -> EvalBlunderRed
            else -> TextMuted
        }
        null -> WalnutGold
    }
    val outcomeText = when (game.userColor) {
        PieceColor.WHITE -> when (game.result) {
            "1-0" -> "Galibiyet"
            "0-1" -> "Mağlubiyet"
            "1/2-1/2" -> "Berabere"
            else -> "Pozisyon"
        }
        PieceColor.BLACK -> when (game.result) {
            "0-1" -> "Galibiyet"
            "1-0" -> "Mağlubiyet"
            "1/2-1/2" -> "Berabere"
            else -> "Pozisyon"
        }
        null -> game.result
    }

    val userAccuracy = remember(game.userColor, game.whiteAccuracy, game.blackAccuracy) {
        if (game.userColor == PieceColor.BLACK) game.blackAccuracy else game.whiteAccuracy
    }

    Surface(
        color = if (isSelected) DarkRedContainer else LichessSurface,
        border = if (isSelected) BorderStroke(1.2.dp, LichessAccent) else null,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .springPressScale()
            .testTag("game_card_${game.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onClick() },
                    colors = CheckboxDefaults.colors(
                        checkedColor = ActionBluePrimary,
                        uncheckedColor = TextMuted,
                        checkmarkColor = TextPrimary
                    )
                )
            } else {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(48.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(outcomeColor)
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                PlayerRatingLine(
                    isWhite = true,
                    name = game.whiteName,
                    rating = game.whiteRating,
                    highlight = game.userColor == PieceColor.WHITE
                )
                PlayerRatingLine(
                    isWhite = false,
                    name = game.blackName,
                    rating = game.blackRating,
                    highlight = game.userColor == PieceColor.BLACK
                )

                Text(
                    text = game.openingName ?: game.eco ?: "Lichess Maçı",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (game.speed == "blitz" || game.speed == "bullet") Icons.Default.Bolt else Icons.Default.Timer,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = buildString {
                            append(speedLabelTr(game.speed))
                            if (dateStr.isNotEmpty()) append(" • $dateStr")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (game.hasServerEvals && userAccuracy == null) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Analiz mevcut",
                            tint = EvalGoodGreen,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val badgeBg = when (outcomeColor) {
                    EvalGoodGreen -> EvalGoodGreenSoft
                    EvalBlunderRed -> EvalBlunderRedSoft
                    else -> outcomeColor.copy(alpha = 0.14f)
                }
                Surface(
                    color = badgeBg,
                    border = BorderStroke(1.dp, outcomeColor.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = outcomeText,
                        color = outcomeColor,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        softWrap = false,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                if (userAccuracy != null) {
                    val accColor = when {
                        userAccuracy >= 80 -> EvalGoodGreen
                        userAccuracy >= 60 -> EvalInaccuracyAmber
                        else -> EvalBlunderRed
                    }
                    Surface(
                        color = accColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Analiz doğruluğu",
                                tint = accColor,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = "%$userAccuracy",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = accColor,
                                fontWeight = FontWeight.Bold,
                                softWrap = false,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Sil", tint = TextMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlayerRatingLine(
    isWhite: Boolean,
    name: String,
    rating: Int?,
    highlight: Boolean
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (isWhite) Color(0xFFF5ECEA) else Color(0xFF423434))
        )
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Medium,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (rating != null) {
            Text(
                text = "($rating)",
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlight) LichessAccent else TextMuted,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImportGameBottomSheet(
    isImporting: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onImportPgn: (String) -> Unit,
    onImportFen: (String) -> Unit,
    onImportUrl: (String) -> Unit,
    onImportStudy: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tab by remember { mutableIntStateOf(0) }
    var textInput by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LichessSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Analiz İçe Aktar",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )

            PrimaryTabRow(
                selectedTabIndex = tab,
                containerColor = LichessSurfaceElevated,
                contentColor = LichessAccent
            ) {
                IMPORT_TAB_LABELS.forEachIndexed { idx, label ->
                    Tab(
                        selected = tab == idx,
                        onClick = {
                            tab = idx
                            textInput = ""
                        },
                        selectedContentColor = LichessAccent,
                        unselectedContentColor = TextMuted,
                        text = {
                            Text(
                                text = label,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }

            val placeholder = when (tab) {
                0 -> "1. e4 e5 2. Nf3 Nc6 3. Bb5 ..."
                1 -> "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"
                2 -> "https://lichess.org/AbCdEfGh veya ID"
                else -> "https://lichess.org/study/XXXXXXXX"
            }
            OutlinedTextField(
                value = textInput,
                onValueChange = { textInput = it },
                placeholder = { Text(placeholder) },
                minLines = if (tab == 0) 4 else 2,
                maxLines = if (tab == 0) 7 else 3,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LichessAccent,
                    unfocusedBorderColor = LichessBorder,
                    focusedContainerColor = LichessSurfaceElevated,
                    unfocusedContainerColor = LichessSurfaceElevated
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("import_text_input")
            )

            if (!errorMessage.isNullOrBlank()) {
                Text(errorMessage, color = EvalBlunderRed, style = MaterialTheme.typography.bodySmall)
            }

            Button(
                onClick = {
                    when (tab) {
                        0 -> onImportPgn(textInput)
                        1 -> onImportFen(textInput)
                        2 -> onImportUrl(textInput)
                        else -> onImportStudy(textInput)
                    }
                },
                enabled = !isImporting && textInput.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = DarkRedPrimary, contentColor = TextPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("import_submit_button")
            ) {
                if (isImporting) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = TextPrimary, modifier = Modifier.size(20.dp))
                } else {
                    Text("Analiz Tahtasını Aç", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
