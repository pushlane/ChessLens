package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.chess.ExplorerSortMode
import com.example.core.chess.HumanTrapDiscovery
import com.example.core.chess.PieceColor
import com.example.core.chess.RankedOpeningCandidate
import com.example.core.chess.RepertoirePathStep
import com.example.ui.components.ActionTooltipBox
import com.example.ui.components.FlipAnimatedIcon
import com.example.ui.components.springPressScale
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalBookGold
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.EvalInaccuracyAmber
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessBg
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessNavBar
import com.example.ui.theme.LichessOnRose
import com.example.ui.theme.LichessRoseAccent
import com.example.ui.theme.LichessRoseContainer
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.RepertoireStudioUiState
import java.util.Locale

internal val LICHESS_RATING_BRACKETS = listOf(1000, 1200, 1400, 1600, 1800, 2000, 2200, 2500)
internal val LICHESS_SPEEDS = listOf(
    "bullet" to "Kurşun",
    "blitz" to "Yıldırım",
    "rapid" to "Hızlı",
    "classical" to "Klasik"
)

@Composable
internal fun ExplorerLichessBottomBar(
    explorerMasters: Boolean,
    hasPath: Boolean,
    hasRedo: Boolean,
    flipped: Boolean,
    isScanningTraps: Boolean,
    canScanTraps: Boolean,
    onOpenFilters: () -> Unit,
    onFlip: () -> Unit,
    onTrapOrReset: () -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().background(LichessNavBar)) {
        HorizontalDivider(thickness = 0.5.dp, color = LichessBorder)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ActionTooltipBox(
                title = "Veritabanı & Filtreler",
                description = "Masters/Lichess veritabanı, süre, puan aralığı ve sıralamayı ayarlar."
            ) {
                IconButton(onClick = onOpenFilters, modifier = Modifier.springPressScale(0.9f)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.Tune,
                            contentDescription = "Filtreler",
                            tint = LichessRoseAccent,
                            modifier = Modifier.size(19.dp)
                        )
                        Text(
                            text = if (explorerMasters) "Masters" else "Lichess",
                            fontSize = 9.sp,
                            color = TextMuted,
                            maxLines = 1
                        )
                    }
                }
            }

            ActionTooltipBox(
                title = "Tahtayı Çevir",
                description = "Tahtayı Beyaz veya Siyah bakış açısına döndürür."
            ) {
                IconButton(onClick = onFlip, modifier = Modifier.springPressScale(0.9f)) {
                    FlipAnimatedIcon(
                        imageVector = Icons.Default.FlipCameraAndroid,
                        flipped = flipped,
                        contentDescription = "Tahtayı çevir",
                        tint = TextPrimary,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            ActionTooltipBox(
                title = if (canScanTraps) "Tuzak Tara" else "Başa Dön",
                description = if (canScanTraps) {
                    "En iyi aday hamlelerde insanların sık düştüğü tuzakları tarar."
                } else {
                    "Tahtayı başlangıç konumuna sıfırlar."
                }
            ) {
                IconButton(
                    onClick = onTrapOrReset,
                    enabled = !isScanningTraps && (canScanTraps || hasPath),
                    modifier = Modifier
                        .springPressScale(0.9f)
                        .testTag("rep_scan_traps_btn")
                ) {
                    when {
                        isScanningTraps -> CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = EvalInaccuracyAmber
                        )
                        canScanTraps -> Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = "Tuzak tara",
                            tint = EvalInaccuracyAmber,
                            modifier = Modifier.size(21.dp)
                        )
                        else -> Icon(
                            Icons.Default.RestartAlt,
                            contentDescription = "Başa dön",
                            tint = if (hasPath) TextPrimary else TextMuted.copy(alpha = 0.35f),
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }

            ActionTooltipBox(
                title = "Başa Dön",
                description = "Başlangıç konumuna sıfırlar."
            ) {
                IconButton(
                    onClick = onReset,
                    enabled = hasPath,
                    modifier = Modifier.springPressScale(0.9f)
                ) {
                    Icon(
                        Icons.Default.RestartAlt,
                        contentDescription = "Başa dön",
                        tint = if (hasPath) TextPrimary else TextMuted.copy(alpha = 0.35f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            ActionTooltipBox(
                title = "Geri",
                description = "Bir yarım hamle geri gider."
            ) {
                IconButton(onClick = onBack, enabled = hasPath, modifier = Modifier.springPressScale(0.9f)) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Geri al",
                        tint = if (hasPath) TextPrimary else TextMuted.copy(alpha = 0.35f),
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            ActionTooltipBox(
                title = "İleri",
                description = "Geri alınan hamleyi tekrar oynar."
            ) {
                IconButton(onClick = onForward, enabled = hasRedo, modifier = Modifier.springPressScale(0.9f)) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "İleri al",
                        tint = if (hasRedo) TextPrimary else TextMuted.copy(alpha = 0.35f),
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ExplorerFilterModalSheet(
    state: RepertoireStudioUiState,
    onDismiss: () -> Unit,
    onSetMasters: (Boolean) -> Unit,
    onSetPerspective: (PieceColor) -> Unit,
    onToggleSpeed: (String) -> Unit,
    onToggleRating: (Int) -> Unit,
    onSetSortMode: (ExplorerSortMode) -> Unit,
    onToggleHideRareBlunders: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LichessSurface,
        contentColor = TextPrimary
    ) {
        val chipColors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent,
            labelColor = TextBody,
            selectedContainerColor = LichessRoseContainer,
            selectedLabelColor = TextPrimary,
            selectedLeadingIconColor = LichessRoseAccent
        )
        val chipBorder = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = false,
            borderColor = LichessBorder,
            selectedBorderColor = Color.Transparent
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Veritabanı",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Normal
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = state.explorerMasters,
                        onClick = { onSetMasters(true) },
                        leadingIcon = if (state.explorerMasters) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        label = { Text("Masters") },
                        colors = chipColors,
                        border = chipBorder
                    )
                    FilterChip(
                        selected = !state.explorerMasters,
                        onClick = { onSetMasters(false) },
                        leadingIcon = if (!state.explorerMasters) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        label = { Text("Lichess") },
                        colors = chipColors,
                        border = chipBorder
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Bakış açısı",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Normal
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = state.perspectiveColor == PieceColor.WHITE,
                        onClick = { onSetPerspective(PieceColor.WHITE) },
                        leadingIcon = if (state.perspectiveColor == PieceColor.WHITE) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        label = { Text("♔ Beyaz") },
                        colors = chipColors,
                        border = chipBorder
                    )
                    FilterChip(
                        selected = state.perspectiveColor == PieceColor.BLACK,
                        onClick = { onSetPerspective(PieceColor.BLACK) },
                        leadingIcon = if (state.perspectiveColor == PieceColor.BLACK) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        label = { Text("♚ Siyah") },
                        colors = chipColors,
                        border = chipBorder
                    )
                }
            }

            if (!state.explorerMasters) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Süre ayarı",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Normal
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LICHESS_SPEEDS.forEach { (key, label) ->
                            val selected = key in state.selectedSpeeds
                            FilterChip(
                                selected = selected,
                                onClick = { onToggleSpeed(key) },
                                leadingIcon = if (selected) {
                                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                label = { Text(label) },
                                colors = chipColors,
                                border = chipBorder
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Puan",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Normal
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LICHESS_RATING_BRACKETS.forEach { rating ->
                            val selected = rating in state.selectedRatings
                            FilterChip(
                                selected = selected,
                                onClick = { onToggleRating(rating) },
                                leadingIcon = if (selected) {
                                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                label = { Text("$rating") },
                                colors = chipColors,
                                border = chipBorder
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Sıralama",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Normal
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExplorerSortMode.entries.forEach { mode ->
                        val selected = state.sortMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = { onSetSortMode(mode) },
                            leadingIcon = if (selected) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            label = { Text(mode.turkishLabel) },
                            colors = chipColors,
                            border = chipBorder
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = LichessBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Nadir taş uyuma hamlelerini gizle",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "İstatistiksel tuzak gibi görünen düşük örnekli hataları filtreler.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
                Switch(
                    checked = state.hideRareBlunders,
                    onCheckedChange = { onToggleHideRareBlunders() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = LichessOnRose,
                        checkedTrackColor = LichessRoseAccent
                    )
                )
            }
        }
    }
}

@Composable
internal fun InteractiveMoveBreadcrumb(
    steps: List<RepertoirePathStep>,
    onJumpToPly: (Int) -> Unit
) {
    val rowState = rememberLazyListState()
    LaunchedEffect(steps.size) {
        if (steps.isNotEmpty()) {
            rowState.animateScrollToItem(steps.size)
        }
    }
    LazyRow(
        state = rowState,
        modifier = Modifier
            .fillMaxWidth()
            .background(LichessSurface),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        item(key = "ply_0") {
            Surface(
                onClick = { onJumpToPly(0) },
                color = LichessSurfaceElevated,
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = "Baş",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }
        }
        itemsIndexed(steps, key = { idx, s -> "step_${idx}_${s.uci}" }) { idx, step ->
            val isLast = idx == steps.lastIndex
            val label = if (step.ply % 2 == 1) "${(step.ply + 1) / 2}.${step.san}" else step.san
            Surface(
                onClick = { onJumpToPly(idx + 1) },
                color = if (isLast) LichessRoseContainer else Color.Transparent,
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isLast) LichessRoseAccent else TextPrimary,
                    fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
internal fun HumanTrapDiscoveryCard(
    trap: HumanTrapDiscovery,
    onPlayOnBoard: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = LichessSurface,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .springPressScale(0.985f)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onPlayOnBoard() }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Default.WarningAmber,
                contentDescription = null,
                tint = EvalInaccuracyAmber,
                modifier = Modifier.size(18.dp).padding(top = 2.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = trap.trapHeadline,
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = trap.trapExplanation,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }
    }
}

@Composable
internal fun RankedOpeningMoveRow(
    candidate: RankedOpeningCandidate,
    onPlayMove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dotColor = when {
        candidate.isRareOpponentBlunder -> EvalBlunderRed
        candidate.roleBadge == "Keskin Silah" || candidate.roleBadge == "Sık Rakip Hatası" -> EvalInaccuracyAmber
        candidate.isHighWinWeapon -> EvalGoodGreen
        candidate.roleBadge == "Sürpriz Silah" -> EvalBookGold
        else -> null
    }
    val whiteScorePct = ((candidate.move.whiteWins + candidate.move.draws * 0.5) * 100.0 / candidate.move.total)
    val scoreColor = when {
        candidate.isRareOpponentBlunder -> EvalBlunderRed
        whiteScorePct >= 55.0 -> EvalGoodGreen
        whiteScorePct <= 45.0 -> EvalBlunderRed
        else -> TextPrimary
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onPlayMove() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.width(62.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = candidate.move.san,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.5.sp,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                if (dotColor != null) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }
            }

            Text(
                text = formatCompactGames(candidate.totalGames),
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                color = TextPrimary,
                modifier = Modifier.width(50.dp),
                maxLines = 1
            )

            Text(
                text = String.format(java.util.Locale.US, "%.1f%%", whiteScorePct),
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = scoreColor,
                modifier = Modifier.width(46.dp),
                maxLines = 1
            )

            Text(
                text = candidate.move.averageRating?.toString() ?: "—",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.5.sp,
                color = TextMuted,
                modifier = Modifier.width(38.dp),
                maxLines = 1
            )

            WdlProgressBar(
                whiteRatio = candidate.move.whiteRatio,
                drawRatio = candidate.move.drawRatio,
                blackRatio = candidate.move.blackRatio,
                modifier = Modifier.weight(1f).height(10.dp)
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = LichessBorder.copy(alpha = 0.45f))
    }
}

@Composable
internal fun WdlProgressBar(
    whiteRatio: Float,
    drawRatio: Float,
    blackRatio: Float,
    modifier: Modifier = Modifier
) {
    val w = whiteRatio.coerceIn(0f, 1f)
    val d = drawRatio.coerceIn(0f, 1f)
    val b = blackRatio.coerceIn(0f, 1f)
    val sum = (w + d + b).coerceAtLeast(0.001f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFF0A0808))
    ) {
        if (w > 0.01f) {
            Box(
                modifier = Modifier
                    .weight(w / sum)
                    .fillMaxHeight()
                    .background(Color(0xFFE0DAD7))
            )
        }
        if (d > 0.01f) {
            Box(
                modifier = Modifier
                    .weight(d / sum)
                    .fillMaxHeight()
                    .background(Color(0xFF8A8381))
            )
        }
        if (b > 0.01f) {
            Box(
                modifier = Modifier
                    .weight(b / sum)
                    .fillMaxHeight()
                    .background(Color(0xFF0A0808))
            )
        }
    }
}

internal fun formatCompactGames(count: Long): String = when {
    count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
    count >= 1_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0)
    else -> count.toString()
}
