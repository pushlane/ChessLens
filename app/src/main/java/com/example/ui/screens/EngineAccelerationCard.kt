package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.core.engine.CpuSimdProfile
import com.example.core.engine.EngineSettings
import com.example.core.engine.OnnxBackendReport
import com.example.core.engine.PolyglotBookStatus
import com.example.core.engine.StockfishRuntimeTelemetry
import com.example.core.engine.SyzygyTablebaseStatus
import com.example.core.engine.ThermalEngineSnapshot
import com.example.ui.components.ActionTooltipBox
import com.example.ui.components.springPressScale
import com.example.ui.theme.DarkRedPrimary
import com.example.ui.theme.EvalBrilliantBlue
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.EvalInaccuracyAmber
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessAccent
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.HardwareBenchmarkUiState
import java.util.Locale

/**
 * Collapsible hardware & acceleration block placed inside Satranç Motorları Hub.
 * Exposes all 10 performance & strength upgrades cleanly with zero visual clutter.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EngineAccelerationCard(
    engineSettings: EngineSettings,
    cpuSimdProfile: CpuSimdProfile,
    thermalSnapshot: ThermalEngineSnapshot,
    polyglotStatus: PolyglotBookStatus,
    syzygyStatus: SyzygyTablebaseStatus,
    diskCacheCount: Int,
    onUpdateSettings: (EngineSettings) -> Unit,
    onApplyAutoCpuProfile: () -> Unit,
    onImportPolyglotBookUri: (Uri) -> Unit,
    onClearPolyglotBook: () -> Unit,
    onImportSyzygyFileUri: (Uri) -> Unit,
    onClearSyzygyFiles: () -> Unit,
    stockfishTelemetry: StockfishRuntimeTelemetry = StockfishRuntimeTelemetry(),
    onnxBackendReport: OnnxBackendReport = OnnxBackendReport(),
    hardwareBenchmark: HardwareBenchmarkUiState = HardwareBenchmarkUiState(),
    onRunHardwareBenchmark: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    val polyglotPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) onImportPolyglotBookUri(uri)
    }
    val syzygyPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) onImportSyzygyFileUri(uri)
    }

    val thermalColor = if (thermalSnapshot.isThrottled) EvalInaccuracyAmber else EvalGoodGreen

    Surface(
        color = LichessSurfaceElevated,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { expanded = !expanded }
                    .padding(vertical = 4.dp)
                    .testTag("engine_acceleration_toggle"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Speed, contentDescription = null, tint = LichessAccent, modifier = Modifier.size(20.dp))
                    Column {
                        Text(
                            text = "Donanım & Hızlandırma",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${cpuSimdProfile.recommendedProfileTag} • ${thermalSnapshot.statusLabelTr}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = "Donanım ve hızlandırma ayarlarını aç/kapat",
                    tint = TextMuted
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(color = LichessBorder)

                    // Hardware telemetry pills
                    Surface(
                        color = LichessSurface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AccelStatBadge(
                                    icon = Icons.Default.Memory,
                                    text = cpuSimdProfile.summaryTr,
                                    tint = EvalBrilliantBlue
                                )
                                AccelStatBadge(
                                    icon = Icons.Default.Thermostat,
                                    text = "${thermalSnapshot.statusLabelTr} (%${thermalSnapshot.batteryPct})",
                                    tint = thermalColor
                                )
                                AccelStatBadge(
                                    icon = Icons.Default.Storage,
                                    text = "Önbellek: $diskCacheCount / 30.000",
                                    tint = LichessAccent
                                )
                            }
                            // Honest hardware matrix (never claims Stockfish runs on GPU)
                            Text(
                                text = "Stockfish 18: ${stockfishTelemetry.backendNoteTr}" +
                                    if (stockfishTelemetry.lastNps > 0L) {
                                        " • ${formatNpsCompact(stockfishTelemetry.lastNps)} • Hash %${String.format(Locale.US, "%.0f", stockfishTelemetry.hashOccupancyPercent)}"
                                    } else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = "ONNX: ${onnxBackendReport.summaryTr}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                            Text(
                                text = "${cpuSimdProfile.estimatedSpeedupLabel} • ${thermalSnapshot.headroomSummaryTr} • ADPF ${if (thermalSnapshot.adpfSupported) "Aktif" else "API<31"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ActionTooltipBox(
                                    title = "Otomatik CPU Ayarı",
                                    description = "Cihazın SIMD ve çekirdek sayısına göre en verimli CPU iş parçacığı ve hash belleğini otomatik uygular.",
                                    modifier = Modifier.weight(1f)
                                ) {
                                    OutlinedButton(
                                        onClick = onApplyAutoCpuProfile,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .springPressScale()
                                            .testTag("engine_auto_cpu_button")
                                    ) {
                                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = LichessAccent, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = "Oto (${cpuSimdProfile.recommendedThreads}T/${cpuSimdProfile.recommendedHashMb}M)",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                ActionTooltipBox(
                                    title = "3 Saniyelik Donanım Testi",
                                    description = "Gerçek Stockfish CPU NPS, dinamik RAM Hash doluluğu ve ONNX backend gecikmesini ölçer.",
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Button(
                                        onClick = onRunHardwareBenchmark,
                                        enabled = !hardwareBenchmark.isRunning,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = DarkRedPrimary,
                                            contentColor = TextPrimary
                                        ),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .springPressScale()
                                            .testTag("engine_hardware_benchmark_button")
                                    ) {
                                        if (hardwareBenchmark.isRunning) {
                                            CircularProgressIndicator(
                                                color = TextPrimary,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Ölçülüyor…", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                        } else {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Donanım Testi", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                        }
                                    }
                                }
                            }

                            // Measured 3-second benchmark result block
                            hardwareBenchmark.cpuResult?.let { cpu ->
                                Surface(
                                    color = EvalGoodGreen.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("hardware_benchmark_result_card")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = "Ölçüm (${cpu.elapsedMs} ms) • ${if (cpu.isNativeStockfish) "Stockfish 18 Saf CPU" else "Yedek Motor"}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = EvalGoodGreen
                                        )
                                        Text(
                                            text = "CPU: ${formatNpsCompact(cpu.measuredNps)} • D${cpu.reachedDepth} • ${cpu.threadsUsed}T • ${cpu.simdTag}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            color = TextPrimary
                                        )
                                        val hashPct = String.format(Locale.US, "%.1f", cpu.hashFullPermill / 10f)
                                        val ramNote = hardwareBenchmark.memoryPlan?.headroomSummaryTr ?: "${cpu.hashMb} MB"
                                        Text(
                                            text = "RAM/Hash: $ramNote (doluluk %$hashPct) • ADPF: ${if (cpu.adpfActive) "Aktif" else "Kapalı"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            color = TextPrimary
                                        )
                                        hardwareBenchmark.onnxResult?.let { onnx ->
                                            val onnxLine = if (onnx.hasInstalledModel) {
                                                val ms = onnx.xnnpackAvgMs?.let { "${it} ms" } ?: "—"
                                                "ONNX (${onnx.modelName}): ${onnx.selectedBackend.labelTr} • $ms"
                                            } else {
                                                onnx.noteTr
                                            }
                                            Text(
                                                text = onnxLine,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextMuted
                                            )
                                        }
                                    }
                                }
                            }
                            if (!hardwareBenchmark.error.isNullOrBlank()) {
                                Text(
                                    text = hardwareBenchmark.error,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EvalInaccuracyAmber
                                )
                            }
                        }
                    }

                    // Toggle switches for optimization engines
                    AccelSwitchRow(
                        title = "Hibrit 2 Aşamalı NNUE",
                        subtitle = "Sakin konumları hızlı geçer, şüpheli hamleleri derin doğrular.",
                        checked = engineSettings.hybridNnueEnabled,
                        testTag = "engine_toggle_hybrid",
                        onCheckedChange = { onUpdateSettings(engineSettings.copy(hybridNnueEnabled = it)) }
                    )
                    AccelSwitchRow(
                        title = "Paralel Çoklu Maç Havuzu",
                        subtitle = "Toplu taramada ısıya göre 2 maça kadar FEN4 birleştirmeli çalışır.",
                        checked = engineSettings.parallelBatchEnabled,
                        testTag = "engine_toggle_parallel",
                        onCheckedChange = { onUpdateSettings(engineSettings.copy(parallelBatchEnabled = it)) }
                    )
                    AccelSwitchRow(
                        title = "Kritik An Düğüm Bütçesi",
                        subtitle = "Şah, alış, terfi ve oyunsonu geçişlerinde 2.4x–3.1x derinlik verir.",
                        checked = engineSettings.adaptiveBudgetEnabled,
                        testTag = "engine_toggle_adaptive_budget",
                        onCheckedChange = { onUpdateSettings(engineSettings.copy(adaptiveBudgetEnabled = it)) }
                    )
                    AccelSwitchRow(
                        title = "7-Taş Tablebase & Syzygy",
                        subtitle = "≤7 taşlı oyunsonlarında Lichess Tablebase veya yerel .rtbw/.rtbz kullanır.",
                        checked = engineSettings.tablebaseEnabled,
                        testTag = "engine_toggle_tablebase",
                        onCheckedChange = { onUpdateSettings(engineSettings.copy(tablebaseEnabled = it)) }
                    )
                    AccelSwitchRow(
                        title = "Bağımsız Hakem Motoru",
                        subtitle = "Büyük hataları Tablebase, Lichess Bulut veya kurulu ONNX ağıyla çapraz kontrol eder.",
                        checked = engineSettings.refereeCrossCheckEnabled,
                        testTag = "engine_toggle_referee",
                        onCheckedChange = { onUpdateSettings(engineSettings.copy(refereeCrossCheckEnabled = it)) }
                    )

                    HorizontalDivider(color = LichessBorder)

                    // Local Polyglot (.bin) opening book import
                    Surface(
                        color = LichessSurface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.MenuBook, contentDescription = null, tint = LichessAccent, modifier = Modifier.size(18.dp))
                                    Column {
                                        Text("Açılış Kitabı (Polyglot .bin)", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                        Text(
                                            text = if (polyglotStatus.hasExternalBook) {
                                                "${polyglotStatus.fileName} • ${polyglotStatus.entryCount} kayıt"
                                            } else {
                                                "Yerleşik Lichess açılış kitabı etkin"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (polyglotStatus.hasExternalBook) {
                                    ActionTooltipBox(
                                        title = "Kitabı Kaldır",
                                        description = "İçe aktarılan Polyglot açılış kitabını kaldırır."
                                    ) {
                                        IconButton(onClick = onClearPolyglotBook) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Açılış kitabını kaldır", tint = TextMuted)
                                        }
                                    }
                                }
                            }
                            ActionTooltipBox(
                                title = "Polyglot Kitap Seç",
                                description = "Cihazından Polyglot (.bin) açılış kitabı dosyası seçer (yalnızca veri dosyası, güvenli)."
                            ) {
                                OutlinedButton(
                                    onClick = { polyglotPicker.launch(arrayOf("*/*")) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .springPressScale()
                                        .testTag("engine_import_polyglot_button")
                                ) {
                                    Icon(Icons.Default.FolderOpen, contentDescription = null, tint = LichessAccent, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Cihazdan .bin Kitap Seç", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                                }
                            }
                        }
                    }

                    // Local Syzygy (.rtbw / .rtbz) endgame tablebase import
                    Surface(
                        color = LichessSurface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Storage, contentDescription = null, tint = EvalBrilliantBlue, modifier = Modifier.size(18.dp))
                                    Column {
                                        Text("Oyunsonu (Syzygy .rtbw / .rtbz)", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                        Text(
                                            text = syzygyStatus.summaryTr,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (syzygyStatus.localFileCount > 0) {
                                    ActionTooltipBox(
                                        title = "Dosyaları Temizle",
                                        description = "İçe aktarılan yerel Syzygy oyunsonu dosyalarını temizler."
                                    ) {
                                        IconButton(onClick = onClearSyzygyFiles) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Syzygy dosyalarını kaldır", tint = TextMuted)
                                        }
                                    }
                                }
                            }
                            ActionTooltipBox(
                                title = "Syzygy Ekle",
                                description = "Çevrimdışı 3–5 taş oyunsonu verisi (.rtbw/.rtbz) ekler."
                            ) {
                                OutlinedButton(
                                    onClick = { syzygyPicker.launch(arrayOf("*/*")) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .springPressScale()
                                        .testTag("engine_import_syzygy_button")
                                ) {
                                    Icon(Icons.Default.FolderOpen, contentDescription = null, tint = EvalBrilliantBlue, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Cihazdan Syzygy Dosyası Ekle", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                                }
                            }
                        }
                    }

                    Text(
                        text = "Güvenlik notu: Google Play politikası gereği harici çalıştırılabilir motor dosyası (.so) indirilmez; yalnızca veri dosyaları (.onnx, .bin, .rtbw/.rtbz) desteklenir.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun AccelStatBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    tint: Color
) {
    Surface(
        color = tint.copy(alpha = 0.14f),
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(13.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold,
                color = tint,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AccelSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

private fun formatNpsCompact(nps: Long): String {
    return when {
        nps >= 1_000_000L -> String.format(Locale.US, "%.2fM n/s", nps / 1_000_000.0)
        nps >= 1_000L -> String.format(Locale.US, "%.1fk n/s", nps / 1_000.0)
        else -> "$nps n/s"
    }
}
