package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.example.core.engine.CpuSimdDetector
import com.example.core.engine.CpuSimdProfile
import com.example.core.engine.DownloadableEngineModel
import com.example.core.engine.EngineExecutionMode
import com.example.core.engine.EngineSettings
import com.example.core.engine.EngineTestResult
import com.example.core.engine.InstalledOnnxModel
import com.example.core.engine.LocalEngineType
import com.example.core.engine.MobileEngineCatalog
import com.example.core.engine.ModelDownloadState
import com.example.core.engine.OnnxBackendReport
import com.example.core.engine.PolyglotBookStatus
import com.example.core.engine.StockfishRuntimeTelemetry
import com.example.core.engine.SyzygyTablebaseStatus
import com.example.core.engine.ThermalEngineSnapshot
import com.example.ui.components.SpinningIcon
import com.example.ui.components.springPressScale
import com.example.ui.theme.DarkRedContainer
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
import kotlin.math.roundToInt

/**
 * Clean, well-organized 4-block "Satranç Motorları" hub sheet:
 * 1) 3-way segmented mode bar (Otomatik | Bulut | Yerel)
 * 2) Active engine picker (shows only what applies to current mode)
 * 3) Collapsible Model Store & Device .onnx Import
 * 4) Collapsible Hardware Acceleration + Performance Sliders + Live Self-Test
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChessEnginesHubSheet(
    engineSettings: EngineSettings,
    installedModels: List<InstalledOnnxModel>,
    downloadState: ModelDownloadState,
    engineTestResult: EngineTestResult,
    importFeedback: String?,
    onUpdateSettings: (EngineSettings) -> Unit,
    onDownloadCatalogModel: (DownloadableEngineModel) -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteInstalledModel: (String) -> Unit,
    onImportLocalModelUri: (Uri) -> Unit,
    onRunEngineTest: () -> Unit,
    onClearImportFeedback: () -> Unit,
    cpuSimdProfile: CpuSimdProfile = CpuSimdDetector.detect(),
    thermalSnapshot: ThermalEngineSnapshot = ThermalEngineSnapshot(),
    polyglotStatus: PolyglotBookStatus = PolyglotBookStatus(),
    syzygyStatus: SyzygyTablebaseStatus = SyzygyTablebaseStatus(),
    diskCacheCount: Int = 0,
    onApplyAutoCpuProfile: () -> Unit = {},
    onImportPolyglotBookUri: (Uri) -> Unit = {},
    onClearPolyglotBook: () -> Unit = {},
    onImportSyzygyFileUri: (Uri) -> Unit = {},
    onClearSyzygyFiles: () -> Unit = {},
    stockfishTelemetry: StockfishRuntimeTelemetry = StockfishRuntimeTelemetry(),
    onnxBackendReport: OnnxBackendReport = OnnxBackendReport(),
    hardwareBenchmark: HardwareBenchmarkUiState = HardwareBenchmarkUiState(),
    onRunHardwareBenchmark: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showModelLibrary by remember { mutableStateOf(downloadState.isDownloading || !importFeedback.isNullOrBlank()) }
    var showAdvancedTuning by remember { mutableStateOf(false) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            showModelLibrary = true
            onImportLocalModelUri(uri)
        }
    }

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
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Satranç Motorları",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = engineSettings.activeSummaryLabel(installedModels),
                        style = MaterialTheme.typography.bodySmall,
                        color = LichessAccent,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Kapat", tint = TextMuted)
                }
            }

            // BLOCK 1: Compact 3-way segmented mode bar (Otomatik | Bulut | Yerel)
            Surface(
                color = LichessSurfaceElevated,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EngineExecutionMode.entries.forEach { mode ->
                            val selected = engineSettings.executionMode == mode
                            Surface(
                                color = if (selected) DarkRedPrimary else LichessSurface,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onUpdateSettings(engineSettings.copy(executionMode = mode)) }
                                    .springPressScale()
                                    .testTag("engine_mode_${mode.name.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                                    Text(
                                        text = mode.shortBadge,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) TextPrimary else TextMuted,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = engineSettings.executionMode.subtitleTr,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }

            // BLOCK 2: Active Engine Selection (clean grouped card)
            Surface(
                color = LichessSurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (engineSettings.executionMode != EngineExecutionMode.LOCAL_ONLY) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Bolt, contentDescription = null, tint = LichessAccent, modifier = Modifier.size(16.dp))
                            Text("Bulut Kaynağı", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = LichessAccent)
                        }
                        Text(
                            text = "Ücretsiz Lichess Bulut Değerlendirmesi kullanılır; kayıt yoksa otomatik olarak seçili yerel motora geçer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                        if (engineSettings.executionMode == EngineExecutionMode.AUTO) {
                            HorizontalDivider(color = LichessBorder)
                        }
                    }

                    if (engineSettings.executionMode != EngineExecutionMode.CLOUD_ONLY) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Memory, contentDescription = null, tint = LichessAccent, modifier = Modifier.size(16.dp))
                            Text(
                                text = if (engineSettings.executionMode == EngineExecutionMode.AUTO) "Yerel Yedek Motor" else "Aktif Yerel Motor",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = LichessAccent
                            )
                        }

                        EngineRadioRow(
                            title = "Stockfish 18+ Lite NNUE",
                            subtitle = "Gömülü, hızlı ve çevrimdışı yüksek doğruluk",
                            selected = engineSettings.localEngine == LocalEngineType.STOCKFISH_NATIVE,
                            badge = "Hazır",
                            badgeColor = EvalGoodGreen,
                            onClick = { onUpdateSettings(engineSettings.copy(localEngine = LocalEngineType.STOCKFISH_NATIVE)) },
                            testTag = "engine_select_stockfish"
                        )

                        installedModels.forEach { model ->
                            val isSelected = engineSettings.localEngine == model.engineFamily &&
                                (engineSettings.activeModelId == model.id ||
                                    (model.engineFamily != LocalEngineType.CUSTOM_ONNX && engineSettings.activeModelId.isBlank()))
                            EngineRadioRow(
                                title = model.displayName,
                                subtitle = "${model.sizeLabel} • ${model.detectedArchitecture}",
                                selected = isSelected,
                                badge = if (model.isCustomImported) "Özel" else "Kurulu",
                                badgeColor = EvalBrilliantBlue,
                                onClick = {
                                    onUpdateSettings(
                                        engineSettings.copy(
                                            localEngine = model.engineFamily,
                                            activeModelId = model.id,
                                            executionMode = EngineExecutionMode.LOCAL_ONLY
                                        )
                                    )
                                }
                            )
                        }

                        AnimatedVisibility(visible = engineSettings.localEngine == LocalEngineType.MAIA3_ONNX) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(LichessSurface)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Default.Psychology, contentDescription = null, tint = LichessAccent, modifier = Modifier.size(16.dp))
                                        Text("Maia-3 Hedef Elo", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                                    }
                                    Text(
                                        text = "${engineSettings.safeMaiaElo}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = LichessAccent
                                    )
                                }
                                Slider(
                                    value = engineSettings.safeMaiaElo.toFloat(),
                                    onValueChange = { raw ->
                                        val stepped = ((raw / 100f).roundToInt() * 100).coerceIn(600, 2600)
                                        onUpdateSettings(engineSettings.copy(maiaElo = stepped))
                                    },
                                    valueRange = 600f..2600f,
                                    steps = 19,
                                    colors = SliderDefaults.colors(thumbColor = LichessAccent, activeTrackColor = DarkRedPrimary)
                                )
                            }
                        }
                    }
                }
            }

            // BLOCK 3: Collapsible Model Store (Maia-3 & Leela Lc0) + Device .onnx Picker
            Surface(
                color = LichessSurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showModelLibrary = !showModelLibrary }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.Download, contentDescription = null, tint = LichessAccent, modifier = Modifier.size(20.dp))
                            Column {
                                Text(
                                    text = "Modeller & Cihazdan Ekle",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Maia-3, Leela Lc0 indir veya özel .onnx seç (${installedModels.size} kurulu)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                            }
                        }
                        Icon(
                            imageVector = if (showModelLibrary) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Model kütüphanesini aç/kapat",
                            tint = TextMuted
                        )
                    }

                    AnimatedVisibility(visible = showModelLibrary) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            HorizontalDivider(color = LichessBorder)

                            if (downloadState.error != null) {
                                Surface(
                                    color = EvalInaccuracyAmber.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = downloadState.error,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = EvalInaccuracyAmber,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }

                            if (!importFeedback.isNullOrBlank()) {
                                Surface(
                                    color = DarkRedContainer,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = importFeedback,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(onClick = onClearImportFeedback) {
                                            Icon(Icons.Default.Close, contentDescription = "Kapat", tint = TextMuted)
                                        }
                                    }
                                }
                            }

                            MobileEngineCatalog.DOWNLOADABLE_MODELS.forEach { catalogModel ->
                                val installed = installedModels.firstOrNull { it.id == catalogModel.id }
                                val isDownloadingThis = downloadState.isDownloading && downloadState.modelId == catalogModel.id
                                Surface(
                                    color = LichessSurface,
                                    shape = RoundedCornerShape(12.dp),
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
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = catalogModel.displayName,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = TextPrimary
                                                    )
                                                    SmallBadge(catalogModel.sizeLabel, LichessAccent)
                                                    if (installed != null) SmallBadge("Kurulu", EvalGoodGreen)
                                                }
                                                Text(
                                                    text = catalogModel.descriptionTr,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = TextMuted
                                                )
                                            }
                                            if (installed != null) {
                                                IconButton(onClick = { onDeleteInstalledModel(installed.id) }) {
                                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Modeli sil", tint = TextMuted)
                                                }
                                            }
                                        }

                                        if (isDownloadingThis) {
                                            LinearProgressIndicator(
                                                progress = { downloadState.progress.coerceIn(0.02f, 1f) },
                                                color = LichessAccent,
                                                trackColor = LichessBorder,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(6.dp)
                                                    .clip(RoundedCornerShape(3.dp))
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = downloadState.statusText,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    color = LichessAccent
                                                )
                                                OutlinedButton(onClick = onCancelDownload) {
                                                    Text("İptal", color = TextPrimary)
                                                }
                                            }
                                        } else if (installed == null) {
                                            Button(
                                                onClick = { onDownloadCatalogModel(catalogModel) },
                                                enabled = !downloadState.isDownloading,
                                                colors = ButtonDefaults.buttonColors(containerColor = DarkRedPrimary, contentColor = TextPrimary),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                                    .springPressScale()
                                                    .testTag("download_${catalogModel.id}")
                                            ) {
                                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("İndir ve Kur (${catalogModel.sizeLabel})", fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                            }

                            val customModels = installedModels.filter { it.isCustomImported }
                            customModels.forEach { custom ->
                                Surface(
                                    color = LichessSurface,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(custom.displayName, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${custom.sizeLabel} • ${custom.detectedArchitecture}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                        }
                                        IconButton(onClick = { onDeleteInstalledModel(custom.id) }) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Özel modeli sil", tint = TextMuted)
                                        }
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .springPressScale()
                                    .testTag("engine_import_device_onnx_button")
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = LichessAccent, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Cihazdan Özel .onnx Model Seç", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // BLOCK 4: Collapsible Hardware & Acceleration Card (all 10 engine upgrades)
            EngineAccelerationCard(
                engineSettings = engineSettings,
                cpuSimdProfile = cpuSimdProfile,
                thermalSnapshot = thermalSnapshot,
                polyglotStatus = polyglotStatus,
                syzygyStatus = syzygyStatus,
                diskCacheCount = diskCacheCount,
                onUpdateSettings = onUpdateSettings,
                onApplyAutoCpuProfile = onApplyAutoCpuProfile,
                onImportPolyglotBookUri = onImportPolyglotBookUri,
                onClearPolyglotBook = onClearPolyglotBook,
                onImportSyzygyFileUri = onImportSyzygyFileUri,
                onClearSyzygyFiles = onClearSyzygyFiles,
                stockfishTelemetry = stockfishTelemetry,
                onnxBackendReport = onnxBackendReport,
                hardwareBenchmark = hardwareBenchmark,
                onRunHardwareBenchmark = onRunHardwareBenchmark
            )

            // BLOCK 5: Collapsible Performance Tuning + Live Engine Test
            Surface(
                color = LichessSurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showAdvancedTuning = !showAdvancedTuning }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.Tune, contentDescription = null, tint = LichessAccent, modifier = Modifier.size(20.dp))
                            Column {
                                Text("Performans Ayarları", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                Text(
                                    text = "Derinlik ${engineSettings.safeDepth} • ${engineSettings.safeMultiPv} PV • ${engineSettings.safeThreads}T • ${engineSettings.safeHashMb}MB",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                            }
                        }
                        Icon(
                            imageVector = if (showAdvancedTuning) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Performans ayarlarını aç/kapat",
                            tint = TextMuted
                        )
                    }

                    AnimatedVisibility(visible = showAdvancedTuning) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            HorizontalDivider(color = LichessBorder)
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Analiz Derinliği", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                    Text("D${engineSettings.safeDepth}", fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold, color = LichessAccent)
                                }
                                Slider(
                                    value = engineSettings.safeDepth.toFloat(),
                                    onValueChange = { onUpdateSettings(engineSettings.copy(depth = it.roundToInt().coerceIn(8, 20))) },
                                    valueRange = 8f..20f,
                                    steps = 11,
                                    colors = SliderDefaults.colors(thumbColor = LichessAccent, activeTrackColor = DarkRedPrimary)
                                )
                            }

                            CompactChipSettingRow(
                                label = "Çoklu Varyant (MultiPV)",
                                options = listOf(1, 2, 3),
                                selected = engineSettings.safeMultiPv,
                                format = { "$it PV" },
                                onSelect = { onUpdateSettings(engineSettings.copy(multiPv = it)) }
                            )
                            CompactChipSettingRow(
                                label = "CPU İş Parçacığı",
                                options = listOf(1, 2, 3, 4),
                                selected = engineSettings.safeThreads,
                                format = { "${it}T" },
                                onSelect = { onUpdateSettings(engineSettings.copy(threads = it)) }
                            )
                            CompactChipSettingRow(
                                label = "Hash Belleği",
                                options = listOf(16, 32, 64, 128),
                                selected = engineSettings.safeHashMb,
                                format = { "${it}M" },
                                onSelect = { onUpdateSettings(engineSettings.copy(hashMb = it)) }
                            )
                        }
                    }

                    HorizontalDivider(color = LichessBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Speed, contentDescription = null, tint = LichessAccent, modifier = Modifier.size(18.dp))
                            Text("Canlı Motor Testi", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        }
                        Button(
                            onClick = onRunEngineTest,
                            enabled = !engineTestResult.isTesting,
                            colors = ButtonDefaults.buttonColors(containerColor = DarkRedPrimary, contentColor = TextPrimary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .springPressScale()
                                .testTag("engine_run_test_button")
                        ) {
                            if (engineTestResult.isTesting) {
                                SpinningIcon(Icons.Default.Speed, contentDescription = null, spinning = true, tint = TextPrimary, size = 18.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Test...")
                            } else {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Test Et")
                            }
                        }
                    }

                    if (engineTestResult.isSuccess) {
                        Surface(
                            color = EvalGoodGreen.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Başarılı • ${engineTestResult.engineLabel}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = EvalGoodGreen
                                )
                                Text(
                                    text = "${engineTestResult.bestMoveSan} (${engineTestResult.evalText}) • ${engineTestResult.depthInfo} • ${engineTestResult.elapsedMs} ms",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = TextPrimary
                                )
                            }
                        }
                    } else if (!engineTestResult.error.isNullOrBlank()) {
                        Text(
                            text = engineTestResult.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = EvalInaccuracyAmber
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EngineRadioRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    badge: String?,
    badgeColor: Color = EvalGoodGreen,
    onClick: () -> Unit,
    testTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) DarkRedContainer else LichessSurface)
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) LichessAccent else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .let { m -> if (testTag != null) m.testTag(testTag) else m },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (badge != null) SmallBadge(badge, badgeColor)
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) {
            Icon(Icons.Default.CheckCircle, contentDescription = "Aktif", tint = EvalGoodGreen, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun CompactChipSettingRow(
    label: String,
    options: List<Int>,
    selected: Int,
    format: (Int) -> String,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { opt ->
                val isSel = selected == opt
                FilterChip(
                    selected = isSel,
                    onClick = { onSelect(opt) },
                    label = { Text(format(opt), style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = DarkRedContainer,
                        selectedLabelColor = TextPrimary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSel,
                        borderColor = LichessBorder,
                        selectedBorderColor = LichessAccent
                    )
                )
            }
        }
    }
}

@Composable
private fun SmallBadge(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.16f),
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = color,
            softWrap = false,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
