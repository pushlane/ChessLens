package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.core.chess.LichessFullStatsReport
import com.example.core.chess.PlayerInsightsReport
import com.example.core.report.MistakeProfilePdfGenerator
import com.example.core.report.MistakeReportDataBuilder
import com.example.core.report.PdfReportOptions
import com.example.core.report.PdfReportScope
import com.example.data.local.SavedMistakeRecordEntity
import com.example.ui.theme.ChessPieceSet
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessRoseAccent
import com.example.ui.theme.LichessRoseContainer
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream

/**
 * Minimalist Material 3 bottom sheet for exporting the Mistake Profile Coaching Report as A4 PDF:
 * - Save via Storage Access Framework (`CreateDocument("application/pdf")`) — zero storage permissions
 * - Share via `FileProvider` (`${applicationId}.fileprovider`) -> `cacheDir/reports/`
 * - Runs completely off the main thread with progress feedback and clean cancellation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfReportExportSheet(
    username: String,
    savedMistakes: List<SavedMistakeRecordEntity>,
    playerInsights: PlayerInsightsReport,
    lichessStats: LichessFullStatsReport,
    pieceSet: ChessPieceSet = ChessPieceSet.CBURNETT,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedScope by remember { mutableStateOf(PdfReportScope.FULL_DETAILED) }
    var examplesPerCategory by remember { mutableIntStateOf(1) }
    var includeChartsAndScorecards by remember { mutableStateOf(true) }

    var isGenerating by remember { mutableStateOf(false) }
    var progressFraction by remember { mutableFloatStateOf(0f) }
    var progressMessage by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    DisposableEffect(Unit) {
        onDispose { activeJob?.cancel() }
    }

    val currentOptions = PdfReportOptions(
        scope = selectedScope,
        examplesPerCategory = examplesPerCategory,
        includeChartsAndScorecards = includeChartsAndScorecards
    )

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        activeJob?.cancel()
        activeJob = scope.launch {
            isGenerating = true
            isError = false
            statusMessage = null
            progressFraction = 0.04f
            progressMessage = "Rapor hazırlanıyor…"
            try {
                val reportData = withContext(Dispatchers.Default) {
                    MistakeReportDataBuilder.build(
                        username = username,
                        savedMistakes = savedMistakes,
                        playerInsights = playerInsights,
                        lichessStats = lichessStats,
                        options = currentOptions
                    )
                }
                val outStream = withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)
                } ?: throw IllegalStateException("Hedef dosya yazılamadı.")

                val result = BufferedOutputStream(outStream).use { bos ->
                    MistakeProfilePdfGenerator.generateToOutputStream(
                        context = context,
                        report = reportData,
                        pieceSet = pieceSet,
                        outputStream = bos,
                        onProgress = { frac, msg ->
                            progressFraction = frac
                            progressMessage = msg
                        }
                    )
                }
                statusMessage = "PDF rapor başarıyla kaydedildi (${result.pageCount} sayfa)."
                isError = false
            } catch (_: CancellationException) {
                statusMessage = "Rapor oluşturma iptal edildi."
                isError = false
            } catch (e: java.io.IOException) {
                statusMessage = "PDF kaydedilemedi. Cihaz depolama alanı yetersiz olabilir veya klasöre yazma izni verilmemiş."
                isError = true
            } catch (e: Exception) {
                statusMessage = "PDF kaydedilirken hata oluştu: ${e.localizedMessage ?: "Bilinmeyen hata"}"
                isError = true
            } finally {
                isGenerating = false
            }
        }
    }

    fun startShareFlow() {
        activeJob?.cancel()
        activeJob = scope.launch {
            isGenerating = true
            isError = false
            statusMessage = null
            progressFraction = 0.04f
            progressMessage = "Rapor hazırlanıyor…"
            try {
                val reportData = withContext(Dispatchers.Default) {
                    MistakeReportDataBuilder.build(
                        username = username,
                        savedMistakes = savedMistakes,
                        playerInsights = playerInsights,
                        lichessStats = lichessStats,
                        options = currentOptions
                    )
                }
                val result = MistakeProfilePdfGenerator.generateToShareCacheFile(
                    context = context,
                    report = reportData,
                    pieceSet = pieceSet,
                    onProgress = { frac, msg ->
                        progressFraction = frac
                        progressMessage = msg
                    }
                )
                val pdfFile = result.file ?: throw IllegalStateException("PDF dosyası oluşturulamadı.")
                val authority = "${context.packageName}.fileprovider"
                val contentUri = FileProvider.getUriForFile(context, authority, pdfFile)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                    putExtra(Intent.EXTRA_SUBJECT, "Kişisel Satranç Hata Profili Raporu")
                    putExtra(
                        Intent.EXTRA_TEXT,
                        "Lichess maç analizlerinden oluşturulan ${result.pageCount} sayfalık kişisel satranç koçluk raporum."
                    )
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "PDF Raporu Paylaş"))
                statusMessage = "PDF hazırlandı (${result.pageCount} sayfa) ve paylaşım ekranı açıldı."
                isError = false
            } catch (_: CancellationException) {
                statusMessage = "Rapor oluşturma iptal edildi."
                isError = false
            } catch (e: java.io.IOException) {
                statusMessage = "PDF oluşturulamadı. Depolama alanı dolu olabilir; biraz yer açıp tekrar dene."
                isError = true
            } catch (e: Exception) {
                statusMessage = "PDF paylaşılırken hata oluştu: ${e.localizedMessage ?: "Bilinmeyen hata"}"
                isError = true
            } finally {
                isGenerating = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (!isGenerating) onDismiss()
        },
        sheetState = sheetState,
        containerColor = LichessSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .testTag("pdf_export_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.PictureAsPdf,
                    contentDescription = null,
                    tint = LichessRoseAccent,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hata Profili PDF Raporu",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Text(
                        text = "A4 baskı dostu • Çevrimdışı koçluk, grafikler ve gerçek tahtalar",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }
                IconButton(
                    onClick = {
                        activeJob?.cancel()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("pdf_export_close_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Kapat", tint = TextMuted)
                }
            }

            HorizontalDivider(color = LichessBorder)

            // 1. Scope selection
            Text(
                text = "Rapor Kapsamı",
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary,
                fontWeight = FontWeight.Medium
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PdfReportScope.entries.forEach { scopeOption ->
                    val selected = selectedScope == scopeOption
                    Surface(
                        onClick = { if (!isGenerating) selectedScope = scopeOption },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) LichessRoseContainer.copy(alpha = 0.35f) else LichessSurfaceElevated,
                        border = BorderStroke(
                            width = if (selected) 1.2.dp else 1.dp,
                            color = if (selected) LichessRoseAccent else LichessBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("pdf_scope_${scopeOption.name.lowercase(java.util.Locale.ROOT)}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = scopeOption.labelTr,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = scopeOption.subtitleTr,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted,
                                    fontSize = 11.5.sp
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "Seçili",
                                    tint = LichessRoseAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2. Examples per category (1 vs 2)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Kategori Başına Örnek Tahta",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Gerçek maç pozisyonu + kırmızı/yeşil ok",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        fontSize = 11.5.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2).forEach { count ->
                        FilterChip(
                            selected = examplesPerCategory == count,
                            onClick = { if (!isGenerating) examplesPerCategory = count },
                            label = { Text("$count örnek") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = LichessRoseContainer,
                                selectedLabelColor = TextPrimary
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("pdf_examples_chip_$count")
                        )
                    }
                }
            }

            // 3. Charts & scorecards toggle
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = LichessSurfaceElevated,
                border = BorderStroke(1.dp, LichessBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Grafikleri ve karneleri dahil et",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Kategori grafiği, şiddet halkası ve 3'lü evre karnesi",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            fontSize = 11.5.sp
                        )
                    }
                    Switch(
                        checked = includeChartsAndScorecards,
                        onCheckedChange = { if (!isGenerating) includeChartsAndScorecards = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = LichessSurface,
                            checkedTrackColor = LichessRoseAccent
                        ),
                        modifier = Modifier.testTag("pdf_include_charts_switch")
                    )
                }
            }

            // Progress indicator while generating
            AnimatedVisibility(visible = isGenerating) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = LichessSurfaceElevated,
                    border = BorderStroke(1.dp, LichessBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = progressMessage.ifBlank { "Rapor hazırlanıyor…" },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                                fontWeight = FontWeight.Medium
                            )
                            TextButton(
                                onClick = { activeJob?.cancel() },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("pdf_export_cancel_button")
                            ) {
                                Text("İptal", color = EvalBlunderRed)
                            }
                        }
                        LinearProgressIndicator(
                            progress = { progressFraction.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                            color = LichessRoseAccent,
                            trackColor = LichessBorder
                        )
                    }
                }
            }

            // Status / Feedback banner
            AnimatedVisibility(visible = !statusMessage.isNullOrBlank() && !isGenerating) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isError) EvalBlunderRed.copy(alpha = 0.14f) else EvalGoodGreen.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, if (isError) EvalBlunderRed.copy(alpha = 0.45f) else EvalGoodGreen.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = statusMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isError) EvalBlunderRed else EvalGoodGreen,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }

            // Primary Actions: Kaydet (SAF) + Paylaş (FileProvider)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        createDocumentLauncher.launch(MistakeReportDataBuilder.defaultFileName())
                    },
                    enabled = !isGenerating,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, LichessBorder),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("pdf_export_save_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = TextPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Kaydet", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = { startShareFlow() },
                    enabled = !isGenerating,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LichessRoseAccent,
                        contentColor = LichessSurface
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("pdf_export_share_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Paylaş", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
