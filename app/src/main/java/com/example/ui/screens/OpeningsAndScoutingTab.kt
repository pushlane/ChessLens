package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.chess.LichessFullStatsReport
import com.example.core.chess.OpeningPerfRow
import com.example.core.chess.PieceColor
import com.example.core.chess.PlayerInsightsReport
import com.example.ui.components.MistakeEducationCatalog
import com.example.ui.components.MistakeEducationTopic
import com.example.ui.theme.ActionBlueAccent
import com.example.ui.theme.ActionBluePrimary
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.WalnutGold
import java.util.Locale

private val TR_LOCALE: Locale = Locale.forLanguageTag("tr-TR")

/**
 * Upgraded Opening Summary tab inside Mistake Profile (scouting/opponent analysis removed).
 * Uses the exact same [LichessFullStatsReport] as PDF export so UI == PDF == Explorer.
 * Highlights:
 *  - Transposition-safe canonical grouping
 *  - Color-baseline Empirical Bayes score & Lower Confidence Bound (LCB)
 *  - Low-sample indicator (`Veri birikiyor (n=X)`)
 *  - Separate "Açılışta En Çok Puan Kaybettiğin" vs "Oyun Sonucu Kötü ama Açılış Sağlam"
 *  - First out-of-book departure move (`SAN` + `ΔWin%`)
 *  - Direct "Kaşif'te İncele" & "Örnek Maçı Aç" actions
 */
@Composable
internal fun OpeningsAndScoutingTab(
    playerInsights: PlayerInsightsReport,
    lichessStats: LichessFullStatsReport,
    onShowEducation: (MistakeEducationTopic) -> Unit,
    onExploreOpening: (uciMoves: List<String>, color: PieceColor?) -> Unit = { _, _ -> },
    onOpenGameInAnalysis: (gameId: String) -> Unit = {},
    onOpenRepertoireStudio: (() -> Unit)? = null
) {
    val topOpeningProblems = remember(lichessStats) {
        lichessStats.openingLossOpenings.ifEmpty {
            lichessStats.worstOpenings
        }.ifEmpty {
            lichessStats.allOpenings.sortedBy { it.bayesianScorePct }
        }.take(3)
    }
    var showFullMatrix by remember { mutableStateOf(true) }

    Surface(
        color = LichessSurface,
        border = BorderStroke(1.dp, LichessBorder),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("opening_weak_summary_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (lichessStats.openingLossOpenings.isNotEmpty()) {
                            "Açılışta En Çok Puan Kaybettiğin"
                        } else {
                            "Geliştirilebilir Açılışların"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Baz puan: Beyaz %${lichessStats.whiteBaselinePct} • Siyah %${lichessStats.blackBaselinePct}" +
                            if (lichessStats.excludedShortGamesCount > 0) {
                                " • ${lichessStats.excludedShortGamesCount} kısa maç (<6 ply) hariç"
                            } else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
            if (topOpeningProblems.isEmpty()) {
                Text(
                    text = "Açılış özeti için analizli Lichess maçları eşitle.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            } else {
                topOpeningProblems.forEach { row ->
                    OpeningPerfCardRow(
                        row = row,
                        onExploreOpening = onExploreOpening,
                        onOpenGameInAnalysis = onOpenGameInAnalysis
                    )
                }
            }
            if (onOpenRepertoireStudio != null) {
                Button(
                    onClick = onOpenRepertoireStudio,
                    colors = ButtonDefaults.buttonColors(containerColor = ActionBluePrimary, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("open_repertoire_studio_btn")
                ) {
                    Text("Açılış Kâşifini Aç", fontWeight = FontWeight.Bold)
                }
            }
            OutlinedButton(
                onClick = { showFullMatrix = !showFullMatrix },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("toggle_full_opening_matrix_btn")
            ) {
                Text(
                    text = if (showFullMatrix) "Detaylı Matrisi Gizle" else "Tüm Açılış Matrisini Göster",
                    style = MaterialTheme.typography.labelMedium,
                    color = ActionBlueAccent
                )
            }
        }
    }

    if (!showFullMatrix) return

    // Separate "Result poor, opening solid" insight block when available
    if (lichessStats.resultOnlyBadOpenings.isNotEmpty()) {
        Surface(
            color = LichessSurface,
            border = BorderStroke(1.dp, LichessBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().testTag("opening_result_only_card")
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Oyun Sonucu Kötü ama Açılış Sağlam",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = WalnutGold
                )
                Text(
                    text = "Bu açılışlarda ilk 10 hamledeki kaybın düşük; puan kaybı daha çok orta/oyun sonunda oluşuyor.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
                lichessStats.resultOnlyBadOpenings.take(3).forEach { row ->
                    OpeningPerfCardRow(
                        row = row,
                        onExploreOpening = onExploreOpening,
                        onOpenGameInAnalysis = onOpenGameInAnalysis
                    )
                }
            }
        }
    }

    OutOfBookCard(
        insight = playerInsights.extended.outOfBook,
        onShowEducation = onShowEducation
    )

    TradeImpactCard(
        queenTrade = playerInsights.queenTradeInsight,
        exchangeQuality = playerInsights.exchangeQuality,
        onShowEducation = onShowEducation
    )

    var sortMode by remember { mutableIntStateOf(0) } // 0=Sıklık, 1=En Güçlü (LCB), 2=Açılış Kaybı
    var colorFilter by remember { mutableIntStateOf(0) } // 0=Tümü, 1=Beyaz, 2=Siyah
    var showAllOpenings by remember { mutableStateOf(false) }

    val baseByColor = remember(lichessStats, colorFilter) {
        when (colorFilter) {
            1 -> lichessStats.whiteOpenings
            2 -> lichessStats.blackOpenings
            else -> lichessStats.allOpenings
        }
    }
    val activeRows = remember(baseByColor, lichessStats, sortMode, colorFilter) {
        when (sortMode) {
            0 -> baseByColor
            1 -> {
                if (colorFilter == 0 && lichessStats.bestOpenings.isNotEmpty()) {
                    lichessStats.bestOpenings
                } else {
                    val minG = if (baseByColor.sumOf { it.games } >= 80) 3 else 2
                    baseByColor.filter { it.games >= minG }.ifEmpty { baseByColor }
                        .sortedWith(
                            compareByDescending<OpeningPerfRow> { it.lowerConfidencePct }
                                .thenByDescending { it.bayesianScorePct }
                                .thenByDescending { it.games }
                        )
                        .take(15)
                }
            }
            else -> {
                if (colorFilter == 0 && lichessStats.worstOpenings.isNotEmpty()) {
                    lichessStats.worstOpenings
                } else {
                    val minG = if (baseByColor.sumOf { it.games } >= 80) 3 else 2
                    baseByColor.filter { it.games >= minG }.ifEmpty { baseByColor }
                        .sortedWith(
                            compareBy<OpeningPerfRow> { it.bayesianScorePct }
                                .thenByDescending { it.avgOpeningWinDrop }
                                .thenByDescending { it.games }
                        )
                        .take(15)
                }
            }
        }
    }
    val visibleRows = remember(activeRows, showAllOpenings) {
        if (showAllOpenings) activeRows else activeRows.take(10)
    }
    val colorGameTotal = remember(baseByColor) { baseByColor.sumOf { it.games } }

    Surface(
        color = LichessSurface,
        border = BorderStroke(1.dp, LichessBorder),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().testTag("opening_matrix_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Açılış Doğruluk Karnesi", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Text(
                        text = if (lichessStats.totalGames > 0) {
                            "${if (colorFilter == 0) lichessStats.openingsCoveredGames else colorGameTotal}/${lichessStats.totalGames} maç • ${activeRows.size} pozisyon"
                        } else "Henüz maç eşitlemesi yok",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
                IconButton(
                    onClick = {
                        onShowEducation(
                            MistakeEducationCatalog.forStatCard(
                                "opening_matrix",
                                "${lichessStats.openingsCoveredGames}/${lichessStats.totalGames} Lichess maçı transpozisyon-güvenli olarak gruplandı. " +
                                    "Skorlar renk-bazlı Empirical Bayes (%${lichessStats.whiteBaselinePct}/%${lichessStats.blackBaselinePct}) ve LCB ile düzeltilir."
                            )
                        )
                    },
                    modifier = Modifier.testTag("opening_matrix_info_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "Açılış matrisi açıklaması",
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("En Çok Oynanan", "En Güçlü (LCB)", "Geliştirilecek").forEachIndexed { idx, label ->
                    FilterChip(
                        selected = sortMode == idx,
                        onClick = { sortMode = idx; showAllOpenings = false },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Tümü", "♔ Beyaz", "♚ Siyah").forEachIndexed { idx, label ->
                    FilterChip(
                        selected = colorFilter == idx,
                        onClick = { colorFilter = idx; showAllOpenings = false },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            if (visibleRows.isEmpty()) {
                Text("Açılış karnesi için en az birkaç Lichess maçı eşitleyin.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
            } else {
                visibleRows.forEach { row ->
                    OpeningPerfCardRow(
                        row = row,
                        onExploreOpening = onExploreOpening,
                        onOpenGameInAnalysis = onOpenGameInAnalysis
                    )
                }
                if (activeRows.size > 10) {
                    OutlinedButton(
                        onClick = { showAllOpenings = !showAllOpenings },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = if (showAllOpenings) "Daha Az Göster" else "Tüm ${activeRows.size} Açılışı Göster",
                            style = MaterialTheme.typography.labelMedium,
                            color = ActionBlueAccent
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OpeningPerfCardRow(
    row: OpeningPerfRow,
    onExploreOpening: (uciMoves: List<String>, color: PieceColor?) -> Unit,
    onOpenGameInAnalysis: (gameId: String) -> Unit
) {
    Surface(
        color = LichessSurfaceElevated,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(color = ActionBluePrimary.copy(alpha = 0.2f), shape = RoundedCornerShape(6.dp)) {
                        Text(
                            text = row.eco,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = ActionBlueAccent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = row.name,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "%${row.scorePct} • LCB %${row.lowerConfidencePct}",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (row.bayesianScorePct >= 55) EvalGoodGreen else if (row.bayesianScorePct <= 42) EvalBlunderRed else WalnutGold
                )
            }
            StackedBarCanvas(
                segments = listOf(
                    row.wins.toFloat() to EvalGoodGreen,
                    row.draws.toFloat() to TextMuted,
                    row.losses.toFloat() to EvalBlunderRed
                ),
                modifier = Modifier.fillMaxWidth().height(7.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = buildString {
                        append("G:${row.wins} B:${row.draws} M:${row.losses}")
                        if (row.lowSample) append(" • Veri birikiyor (n=${row.games})")
                        else append(" • ${row.games}m")
                    },
                    fontSize = 11.sp,
                    color = if (row.lowSample) WalnutGold else TextMuted
                )
                val meta = buildString {
                    if (row.avgOpeningWinDrop >= 1f) {
                        append("Açılış kaybı -%${String.format(TR_LOCALE, "%.1f", row.avgOpeningWinDrop)}")
                    } else {
                        row.avgAccuracy?.let { append("Doğruluk %$it") }
                    }
                }
                if (meta.isNotEmpty()) {
                    Text(meta, fontSize = 11.sp, color = TextMuted)
                }
            }
            if (!row.departureMoveSan.isNullOrBlank()) {
                val depText = if (row.departureWinDrop >= 1f) {
                    "Kitap dışı ilk hamle: ${row.departureMoveSan} (Δ -%${String.format(TR_LOCALE, "%.1f", row.departureWinDrop)})"
                } else {
                    "Kitap dışı ilk hamle: ${row.departureMoveSan}"
                }
                Text(text = depText, fontSize = 11.sp, color = ActionBlueAccent)
            }
            if (row.canonicalLineUci.isNotEmpty() || !row.sampleGameId.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (row.canonicalLineUci.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { onExploreOpening(row.canonicalLineUci, row.color) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Outlined.Explore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Kaşif'te İncele", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    row.sampleGameId?.takeIf { it.isNotBlank() }?.let { gid ->
                        OutlinedButton(
                            onClick = { onOpenGameInAnalysis(gid) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Outlined.Analytics, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Örnek Maçı Aç", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
