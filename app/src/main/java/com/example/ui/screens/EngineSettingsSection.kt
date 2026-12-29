package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.chess.Piece
import com.example.core.chess.PieceColor
import com.example.core.chess.PieceType
import com.example.core.engine.EngineExecutionMode
import com.example.core.engine.EngineSettings
import com.example.core.engine.InstalledOnnxModel
import com.example.core.engine.LocalEngineType
import com.example.ui.components.AnimatedCloudSyncIcon
import com.example.ui.components.AnimatedEngineGearIcon
import com.example.ui.components.AnimatedNeuralPulseIcon
import com.example.ui.components.AnimatedThermalIcon
import com.example.ui.components.ChessPieceIconTile
import com.example.ui.components.ChessTileTone
import com.example.ui.components.animatedSelectionGlow
import com.example.ui.components.springPressScale
import com.example.ui.theme.EvalBrilliantBlue
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessAccent
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

/**
 * Compact overview card placed inside SettingsScreen that opens the organized
 * "Satranç Motorları" hub sheet (`ChessEnginesHubSheet.kt`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EngineSummarySettingsCard(
    engineSettings: EngineSettings,
    installedModels: List<InstalledOnnxModel>,
    onOpenEngineHub: () -> Unit,
    onUpdateEngineSettings: (EngineSettings) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeLabel = remember(engineSettings, installedModels) {
        engineSettings.activeSummaryLabel(installedModels)
    }
    val modeBadgeColor = when (engineSettings.executionMode) {
        EngineExecutionMode.CLOUD_ONLY -> EvalBrilliantBlue
        EngineExecutionMode.LOCAL_ONLY -> EvalGoodGreen
        EngineExecutionMode.AUTO -> LichessAccent
    }
    val maiaInstalled = remember(installedModels) {
        installedModels.firstOrNull { it.engineFamily == LocalEngineType.MAIA3_ONNX }
    }
    val lc0Installed = remember(installedModels) {
        installedModels.firstOrNull { it.engineFamily == LocalEngineType.LC0_ONNX }
    }
    val customInstalled = remember(installedModels) {
        installedModels.firstOrNull { it.engineFamily == LocalEngineType.CUSTOM_ONNX }
    }

    Surface(
        color = LichessSurface,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_engine_hub_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenEngineHub)
                    .springPressScale()
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ChessPieceIconTile(
                    piece = Piece.of(PieceColor.WHITE, PieceType.ROOK),
                    tone = when (engineSettings.executionMode) {
                        EngineExecutionMode.CLOUD_ONLY -> ChessTileTone.SLATE
                        EngineExecutionMode.LOCAL_ONLY -> ChessTileTone.OLIVE
                        EngineExecutionMode.AUTO -> ChessTileTone.SLATE
                    },
                    size = 44.dp,
                    cornerRadius = 12.dp
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AnimatedEngineGearIcon(
                            active = engineSettings.executionMode != EngineExecutionMode.CLOUD_ONLY,
                            tint = modeBadgeColor,
                            contentDescription = null,
                            size = 16.dp
                        )
                        Text(
                            text = "Satranç Motorları",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            color = modeBadgeColor.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                if (engineSettings.executionMode == EngineExecutionMode.CLOUD_ONLY) {
                                    AnimatedCloudSyncIcon(syncing = false, tint = modeBadgeColor, contentDescription = null, size = 12.dp)
                                } else if (engineSettings.localEngine != LocalEngineType.STOCKFISH_NATIVE) {
                                    AnimatedNeuralPulseIcon(active = false, tint = modeBadgeColor, contentDescription = null, size = 12.dp)
                                } else {
                                    AnimatedThermalIcon(warm = false, tint = modeBadgeColor, contentDescription = null, size = 12.dp)
                                }
                                Text(
                                    text = engineSettings.executionMode.shortBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = modeBadgeColor,
                                    softWrap = false,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Text(
                        text = activeLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = LichessAccent,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Gelişmiş motor ayarlarını aç",
                    tint = TextMuted
                )
            }

            // Minimalist 1-tap inline execution mode selector (Otomatik | Bulut | Yerel)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val modes = listOf(
                    EngineExecutionMode.AUTO to "Otomatik",
                    EngineExecutionMode.CLOUD_ONLY to "Bulut",
                    EngineExecutionMode.LOCAL_ONLY to "Yerel"
                )
                modes.forEach { (mode, label) ->
                    val selected = engineSettings.executionMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = {
                            if (!selected) {
                                onUpdateEngineSettings(engineSettings.copy(executionMode = mode))
                            }
                        },
                        label = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = LichessSurfaceElevated,
                            selectedContainerColor = LichessAccent.copy(alpha = 0.18f),
                            labelColor = TextMuted,
                            selectedLabelColor = LichessAccent
                        ),
                        border = null,
                        modifier = Modifier
                            .weight(1f)
                            .animatedSelectionGlow(selected = selected, accentColor = LichessAccent)
                            .testTag("settings_engine_mode_${mode.name.lowercase()}")
                    )
                }
            }

            // Inline local engine quick-switcher (active whenever local execution is enabled)
            if (engineSettings.executionMode != EngineExecutionMode.CLOUD_ONLY) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val sfSelected = engineSettings.localEngine == LocalEngineType.STOCKFISH_NATIVE
                    FilterChip(
                        selected = sfSelected,
                        onClick = {
                            onUpdateEngineSettings(
                                engineSettings.copy(localEngine = LocalEngineType.STOCKFISH_NATIVE)
                            )
                        },
                        label = {
                            Text(
                                text = "Stockfish 18",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (sfSelected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = LichessSurfaceElevated,
                            selectedContainerColor = EvalGoodGreen.copy(alpha = 0.16f),
                            labelColor = TextMuted,
                            selectedLabelColor = EvalGoodGreen
                        ),
                        border = null,
                        modifier = Modifier.testTag("settings_engine_pick_stockfish")
                    )

                    if (maiaInstalled != null) {
                        val selected = engineSettings.localEngine == LocalEngineType.MAIA3_ONNX
                        FilterChip(
                            selected = selected,
                            onClick = {
                                onUpdateEngineSettings(
                                    engineSettings.copy(
                                        localEngine = LocalEngineType.MAIA3_ONNX,
                                        activeModelId = maiaInstalled.id
                                    )
                                )
                            },
                            label = {
                                Text(
                                    text = "Maia-3",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = LichessSurfaceElevated,
                                selectedContainerColor = EvalBrilliantBlue.copy(alpha = 0.18f),
                                labelColor = TextMuted,
                                selectedLabelColor = EvalBrilliantBlue
                            ),
                            border = null,
                            modifier = Modifier.testTag("settings_engine_pick_maia")
                        )
                    }

                    if (lc0Installed != null) {
                        val selected = engineSettings.localEngine == LocalEngineType.LC0_ONNX
                        FilterChip(
                            selected = selected,
                            onClick = {
                                onUpdateEngineSettings(
                                    engineSettings.copy(
                                        localEngine = LocalEngineType.LC0_ONNX,
                                        activeModelId = lc0Installed.id
                                    )
                                )
                            },
                            label = {
                                Text(
                                    text = "Leela Lc0",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = LichessSurfaceElevated,
                                selectedContainerColor = EvalBrilliantBlue.copy(alpha = 0.18f),
                                labelColor = TextMuted,
                                selectedLabelColor = EvalBrilliantBlue
                            ),
                            border = null,
                            modifier = Modifier.testTag("settings_engine_pick_lc0")
                        )
                    }

                    if (customInstalled != null) {
                        val selected = engineSettings.localEngine == LocalEngineType.CUSTOM_ONNX
                        FilterChip(
                            selected = selected,
                            onClick = {
                                onUpdateEngineSettings(
                                    engineSettings.copy(
                                        localEngine = LocalEngineType.CUSTOM_ONNX,
                                        activeModelId = customInstalled.id
                                    )
                                )
                            },
                            label = {
                                Text(
                                    text = customInstalled.displayName.take(14),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = LichessSurfaceElevated,
                                selectedContainerColor = EvalBrilliantBlue.copy(alpha = 0.18f),
                                labelColor = TextMuted,
                                selectedLabelColor = EvalBrilliantBlue
                            ),
                            border = null,
                            modifier = Modifier.testTag("settings_engine_pick_custom")
                        )
                    }

                    if (maiaInstalled == null && lc0Installed == null && customInstalled == null) {
                        FilterChip(
                            selected = false,
                            onClick = onOpenEngineHub,
                            label = {
                                Text(
                                    text = "+ ONNX / Ayarlar",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = LichessSurfaceElevated,
                                labelColor = TextMuted
                            ),
                            border = null,
                            modifier = Modifier.testTag("settings_engine_open_hub_chip")
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MiniEngineStatPill("Derinlik", "D${engineSettings.safeDepth}", Modifier.weight(1f))
                MiniEngineStatPill("Varyant", "${engineSettings.safeMultiPv} PV", Modifier.weight(1f))
                MiniEngineStatPill("CPU / RAM", "${engineSettings.safeThreads}T • ${engineSettings.safeHashMb}M", Modifier.weight(1.3f))
            }
        }
    }
}

@Composable
private fun MiniEngineStatPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = LichessSurfaceElevated,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
