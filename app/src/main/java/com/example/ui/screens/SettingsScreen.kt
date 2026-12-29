package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.core.AppChangelog
import com.example.core.AppChangelogCategory
import com.example.core.chess.Piece
import com.example.core.chess.PieceColor
import com.example.core.chess.PieceType
import com.example.core.engine.DownloadableEngineModel
import com.example.core.engine.EngineSettings
import com.example.core.audio.ChessSoundEngine
import com.example.core.audio.ChessSoundEvent
import com.example.core.audio.SoundPack
import com.example.core.chess.BoardInputMode
import com.example.core.chess.BoardInteractionSettings
import com.example.core.chess.PieceAnimationSpeed
import com.example.core.engine.EngineTestResult
import com.example.core.engine.InstalledOnnxModel
import com.example.core.engine.ModelDownloadState
import com.example.data.local.UserSessionData
import com.example.ui.components.ChessAvatarTile
import com.example.ui.components.ChessEmblemTile
import com.example.ui.components.ChessPieceIconTile
import com.example.ui.components.ChessTileTone
import com.example.ui.components.pieceDrawableRes
import com.example.ui.components.springPressScale
import com.example.ui.theme.ActionBluePrimary
import com.example.ui.theme.BoardThemePalette
import com.example.ui.theme.ChessPieceSet
import com.example.ui.theme.DarkRedContainer
import com.example.ui.theme.EvalBrilliantBlue
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.EvalGoodGreenSoft
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessAccent
import com.example.ui.theme.LichessBg
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessSurface
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.WalnutGold

private val PREVIEW_WHITE_KNIGHT = Piece.of(PieceColor.WHITE, PieceType.KNIGHT)
private val PREVIEW_BLACK_QUEEN = Piece.of(PieceColor.BLACK, PieceType.QUEEN)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    session: UserSessionData,
    installedModels: List<InstalledOnnxModel> = emptyList(),
    modelDownloadState: ModelDownloadState = ModelDownloadState(),
    engineTestResult: EngineTestResult = EngineTestResult(),
    engineImportFeedback: String? = null,
    onSelectBoardTheme: (BoardThemePalette) -> Unit,
    onSelectPieceSet: (ChessPieceSet) -> Unit,
    onToggleCoordinates: (Boolean) -> Unit,
    onUpdateBoardInteraction: (BoardInteractionSettings) -> Unit = {},
    onUpdateEngineSettings: (EngineSettings) -> Unit = {},
    onDownloadCatalogModel: (DownloadableEngineModel) -> Unit = {},
    onCancelModelDownload: () -> Unit = {},
    onDeleteInstalledModel: (String) -> Unit = {},
    onImportLocalModelUri: (Uri) -> Unit = {},
    onRunEngineTest: () -> Unit = {},
    onClearEngineFeedback: () -> Unit = {},
    cpuSimdProfile: com.example.core.engine.CpuSimdProfile = com.example.core.engine.CpuSimdDetector.detect(),
    thermalSnapshot: com.example.core.engine.ThermalEngineSnapshot = com.example.core.engine.ThermalEngineSnapshot(),
    polyglotStatus: com.example.core.engine.PolyglotBookStatus = com.example.core.engine.PolyglotBookStatus(),
    syzygyStatus: com.example.core.engine.SyzygyTablebaseStatus = com.example.core.engine.SyzygyTablebaseStatus(),
    diskCacheCount: Int = 0,
    cleanableCacheBytes: Long = 0L,
    onApplyAutoCpuProfile: () -> Unit = {},
    onImportPolyglotBookUri: (Uri) -> Unit = {},
    onClearPolyglotBook: () -> Unit = {},
    onImportSyzygyFileUri: (Uri) -> Unit = {},
    onClearSyzygyFiles: () -> Unit = {},
    stockfishTelemetry: com.example.core.engine.StockfishRuntimeTelemetry = com.example.core.engine.StockfishRuntimeTelemetry(),
    onnxBackendReport: com.example.core.engine.OnnxBackendReport = com.example.core.engine.OnnxBackendReport(),
    hardwareBenchmark: com.example.ui.viewmodel.HardwareBenchmarkUiState = com.example.ui.viewmodel.HardwareBenchmarkUiState(),
    onRunHardwareBenchmark: () -> Unit = {},
    onClearCaches: () -> Unit,
    onLichessOAuthClick: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showAppearanceSheet by remember { mutableStateOf(false) }
    var showEnginesHubSheet by remember { mutableStateOf(false) }
    var showChangelogSheet by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize().background(LichessBg)) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("settings_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Geri",
                        tint = TextPrimary
                    )
                }
                Text(
                    text = "Ayarlar",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
            }

            // 1. Satranç Motorları (compact summary card -> opens dedicated Engines Hub Sheet)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("Satranç Motorları")
                EngineSummarySettingsCard(
                    engineSettings = session.engineSettings,
                    installedModels = installedModels,
                    onOpenEngineHub = { showEnginesHubSheet = true },
                    onUpdateEngineSettings = onUpdateEngineSettings
                )
            }

            // 2. Kişiselleştirme (Tahta & Taş Görünümü)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("Kişiselleştirme")
                Surface(
                    color = LichessSurface,
                    border = BorderStroke(0.8.dp, LichessBorder.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showAppearanceSheet = true }
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("settings_appearance_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            ChessPieceIconTile(
                                piece = PREVIEW_WHITE_KNIGHT,
                                tone = ChessTileTone.WALNUT,
                                pieceSet = session.pieceSet,
                                customTopColor = session.boardTheme.lightSquare,
                                customBottomColor = session.boardTheme.darkSquare,
                                size = 42.dp
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Tahta, Taş, Ses ve Hareket", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                Text(
                                    text = "${session.boardTheme.displayName} • Ses: ${session.boardInteraction.soundPack.titleTr} • ${session.boardInteraction.inputMode.titleTr}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Görünüm ayarlarını aç", tint = TextMuted)
                        }
                    }
                }
            }

            // 3. Uygulama (Sürüm Notları & Önbellek — uniform 40.dp icon containers)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("Uygulama")
                Surface(
                    color = LichessSurface,
                    border = BorderStroke(0.8.dp, LichessBorder.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showChangelogSheet = true }
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("settings_changelog_card"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            ChessEmblemTile(
                                icon = Icons.Default.History,
                                tone = ChessTileTone.AMBER,
                                size = 42.dp
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Sürüm Notları",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Surface(color = DarkRedContainer, shape = RoundedCornerShape(6.dp)) {
                                        Text(
                                            text = "v${BuildConfig.VERSION_NAME}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = LichessAccent,
                                            softWrap = false,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "Neler değişti? Kısa ve net liste",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Sürüm notlarını aç", tint = TextMuted)
                        }

                        HorizontalDivider(color = LichessBorder, modifier = Modifier.padding(horizontal = 16.dp))

                        val cacheMbLabel = remember(cleanableCacheBytes) {
                            val mb = cleanableCacheBytes / (1024.0 * 1024.0)
                            when {
                                cleanableCacheBytes <= 0L -> "0 MB"
                                mb < 0.1 -> "< 0.1 MB"
                                else -> String.format(java.util.Locale.US, "%.1f MB", mb)
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onClearCaches()
                                    Toast.makeText(
                                        context,
                                        "Geçici dosyalar ve önbellek temizlendi",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("settings_clear_cache_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            ChessEmblemTile(
                                icon = Icons.Default.DeleteSweep,
                                tone = ChessTileTone.TERRACOTTA,
                                size = 42.dp
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Önbellek ve Geçici Dosyaları Temizle",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Surface(color = LichessSurfaceElevated, shape = RoundedCornerShape(6.dp)) {
                                        Text(
                                            text = cacheMbLabel,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = WalnutGold,
                                            softWrap = false,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "Geçici PDF ve analiz önbelleğini siler; maçların, hata profilin ve repertuvarın korunur.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted
                                )
                            }
                        }
                    }
                }
            }

            // 4. Hesap
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("Hesap")
                Surface(
                    color = LichessSurface,
                    border = BorderStroke(0.8.dp, LichessBorder.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val avatarInitial = remember(session.username) {
                        session.username.trim().firstOrNull()?.uppercaseChar()?.toString()
                    }
                    val statusBadge = when {
                        session.isAuthenticatedOAuth -> Triple("Bağlı", EvalGoodGreen, EvalGoodGreenSoft)
                        session.username.isNotBlank() -> Triple("Genel", WalnutGold, WalnutGold.copy(alpha = 0.16f))
                        else -> Triple("Yerel", TextMuted, LichessSurfaceElevated)
                    }
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ChessAvatarTile(
                                initial = avatarInitial,
                                fallbackIcon = Icons.Default.Person,
                                tone = when {
                                    session.isAuthenticatedOAuth -> ChessTileTone.OLIVE
                                    session.username.isNotBlank() -> ChessTileTone.WALNUT
                                    else -> ChessTileTone.SLATE
                                },
                                size = 44.dp
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = session.username.ifBlank { "Misafir Modu" },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Surface(
                                        color = statusBadge.third,
                                        border = BorderStroke(0.8.dp, statusBadge.second.copy(alpha = 0.45f)),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = statusBadge.first,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = statusBadge.second,
                                            softWrap = false,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = when {
                                        session.isAuthenticatedOAuth -> "Lichess OAuth ile senkronize"
                                        session.username.isNotBlank() -> "Herkese açık profil görünümü"
                                        else -> "Yerel analiz modu"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted
                                )
                            }
                        }

                        if (!session.isAuthenticatedOAuth) {
                            Button(
                                onClick = onLichessOAuthClick,
                                colors = ButtonDefaults.buttonColors(containerColor = ActionBluePrimary, contentColor = TextPrimary),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .springPressScale()
                                    .testTag("settings_oauth_login_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Lichess Hesabıyla Bağlan", fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(LichessSurfaceElevated)
                                .border(1.dp, LichessBorder, RoundedCornerShape(12.dp))
                                .clickable(onClick = onSignOut)
                                .springPressScale()
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("sign_out_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = LichessAccent, modifier = Modifier.size(20.dp))
                            Text(
                                text = if (session.hasActiveUser) "Hesaptan Çık / Değiştir" else "Giriş Ekranına Dön",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }

    // Modal Sheet 1: Tahta & Taş Görünümü
    if (showAppearanceSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAppearanceSheet = false },
            sheetState = sheetState,
            containerColor = LichessSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.Palette, contentDescription = null, tint = LichessAccent)
                    Text("Tahta ve Taş Görünümü", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                }

                Text("Taş Seti", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChessPieceSet.entries.forEach { set ->
                        val selected = session.pieceSet == set
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) DarkRedContainer else LichessSurfaceElevated)
                                .border(
                                    width = if (selected) 2.dp else 0.dp,
                                    color = if (selected) LichessAccent else LichessSurfaceElevated,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { onSelectPieceSet(set) }
                                .springPressScale()
                                .padding(12.dp)
                                .testTag("piece_set_${set.name.lowercase()}")
                        ) {
                            Row(modifier = Modifier.clip(RoundedCornerShape(8.dp))) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .background(session.boardTheme.darkSquare)
                                        .padding(4.dp)
                                ) {
                                    Image(
                                        painter = painterResource(
                                            pieceDrawableRes(PREVIEW_WHITE_KNIGHT, set)
                                        ),
                                        contentDescription = "${set.displayName} beyaz at",
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .background(session.boardTheme.lightSquare)
                                        .padding(4.dp)
                                ) {
                                    Image(
                                        painter = painterResource(
                                            pieceDrawableRes(PREVIEW_BLACK_QUEEN, set)
                                        ),
                                        contentDescription = "${set.displayName} siyah vezir",
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = set.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) TextPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = set.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = LichessBorder)

                Text("Tahta Teması", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BoardThemePalette.entries.forEach { palette ->
                        val selected = session.boardTheme == palette
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) DarkRedContainer else LichessSurfaceElevated)
                                .border(
                                    width = if (selected) 2.dp else 0.dp,
                                    color = if (selected) LichessAccent else LichessSurfaceElevated,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { onSelectBoardTheme(palette) }
                                .springPressScale()
                                .padding(10.dp)
                        ) {
                            Column(modifier = Modifier.size(42.dp).clip(RoundedCornerShape(4.dp))) {
                                Row(modifier = Modifier.weight(1f)) {
                                    Box(modifier = Modifier.weight(1f).fillMaxSize().background(palette.lightSquare))
                                    Box(modifier = Modifier.weight(1f).fillMaxSize().background(palette.darkSquare))
                                }
                                Row(modifier = Modifier.weight(1f)) {
                                    Box(modifier = Modifier.weight(1f).fillMaxSize().background(palette.darkSquare))
                                    Box(modifier = Modifier.weight(1f).fillMaxSize().background(palette.lightSquare))
                                }
                            }
                            Text(
                                text = palette.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                HorizontalDivider(color = LichessBorder)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Koordinatları göster", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Text("Tahta kenarında a–h ve 1–8 etiketleri", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    }
                    Switch(checked = session.showCoordinates, onCheckedChange = onToggleCoordinates)
                }

                HorizontalDivider(color = LichessBorder)

                // #27: Lichess Ses Paketleri
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ses Paketi", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SoundPack.entries.forEach { pack ->
                            val selected = session.boardInteraction.soundPack == pack
                            Surface(
                                onClick = {
                                    onUpdateBoardInteraction(session.boardInteraction.copy(soundPack = pack))
                                    if (pack != SoundPack.SILENT) {
                                        ChessSoundEngine.play(ChessSoundEvent.MOVE, pack)
                                    }
                                },
                                color = if (selected) EvalGoodGreenSoft else LichessSurfaceElevated,
                                border = BorderStroke(
                                    width = if (selected) 1.4.dp else 0.8.dp,
                                    color = if (selected) EvalGoodGreen else LichessBorder
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("sound_pack_${pack.name.lowercase()}")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = pack.titleTr,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) EvalGoodGreen else TextPrimary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = session.boardInteraction.soundPack.subtitleTr,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                    if (session.boardInteraction.soundPack != SoundPack.SILENT) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "Hamle Sesi" to ChessSoundEvent.MOVE,
                                "Taş Alma" to ChessSoundEvent.CAPTURE,
                                "Şah / Onay" to ChessSoundEvent.CORRECT
                            ).forEach { (label, ev) ->
                                OutlinedButton(
                                    onClick = { ChessSoundEngine.play(ev, session.boardInteraction.soundPack) },
                                    border = BorderStroke(0.8.dp, LichessBorder),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("sound_preview_${ev.name.lowercase()}")
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = LichessBorder)

                // #30: Tahta Hareket Yöntemi
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Hamle Giriş Yöntemi", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BoardInputMode.entries.forEach { mode ->
                            val selected = session.boardInteraction.inputMode == mode
                            Surface(
                                onClick = {
                                    onUpdateBoardInteraction(session.boardInteraction.copy(inputMode = mode))
                                },
                                color = if (selected) ActionBluePrimary.copy(alpha = 0.2f) else LichessSurfaceElevated,
                                border = BorderStroke(
                                    width = if (selected) 1.4.dp else 0.8.dp,
                                    color = if (selected) ActionBluePrimary else LichessBorder
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("input_mode_${mode.name.lowercase()}")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = mode.titleTr,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) TextPrimary else TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // #30: Taş Animasyon Hızı
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Taş Animasyon Hızı", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PieceAnimationSpeed.entries.forEach { speed ->
                            val selected = session.boardInteraction.animationSpeed == speed
                            Surface(
                                onClick = {
                                    onUpdateBoardInteraction(session.boardInteraction.copy(animationSpeed = speed))
                                },
                                color = if (selected) WalnutGold.copy(alpha = 0.22f) else LichessSurfaceElevated,
                                border = BorderStroke(
                                    width = if (selected) 1.4.dp else 0.8.dp,
                                    color = if (selected) WalnutGold else LichessBorder
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("anim_speed_${speed.name.lowercase()}")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = speed.titleTr,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) WalnutGold else TextMuted,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                // #30: Hamle Onayı
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Hamle Onayı", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Text("Hamleyi uygulamadan önce tahtada onay çubuğu göster", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    }
                    Switch(
                        checked = session.boardInteraction.confirmMove,
                        onCheckedChange = { enabled ->
                            onUpdateBoardInteraction(session.boardInteraction.copy(confirmMove = enabled))
                        },
                        modifier = Modifier.testTag("confirm_move_switch")
                    )
                }
            }
        }
    }

    // Modal Sheet 2: Satranç Motorları Merkezi
    if (showEnginesHubSheet) {
        ChessEnginesHubSheet(
            engineSettings = session.engineSettings,
            installedModels = installedModels,
            downloadState = modelDownloadState,
            engineTestResult = engineTestResult,
            importFeedback = engineImportFeedback,
            onUpdateSettings = onUpdateEngineSettings,
            onDownloadCatalogModel = onDownloadCatalogModel,
            onCancelDownload = onCancelModelDownload,
            onDeleteInstalledModel = onDeleteInstalledModel,
            onImportLocalModelUri = onImportLocalModelUri,
            onRunEngineTest = onRunEngineTest,
            onClearImportFeedback = onClearEngineFeedback,
            cpuSimdProfile = cpuSimdProfile,
            thermalSnapshot = thermalSnapshot,
            polyglotStatus = polyglotStatus,
            syzygyStatus = syzygyStatus,
            diskCacheCount = diskCacheCount,
            onApplyAutoCpuProfile = onApplyAutoCpuProfile,
            onImportPolyglotBookUri = onImportPolyglotBookUri,
            onClearPolyglotBook = onClearPolyglotBook,
            onImportSyzygyFileUri = onImportSyzygyFileUri,
            onClearSyzygyFiles = onClearSyzygyFiles,
            stockfishTelemetry = stockfishTelemetry,
            onnxBackendReport = onnxBackendReport,
            hardwareBenchmark = hardwareBenchmark,
            onRunHardwareBenchmark = onRunHardwareBenchmark,
            onDismiss = { showEnginesHubSheet = false }
        )
    }

    // Modal Sheet 4: Sürüm Notları
    if (showChangelogSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showChangelogSheet = false },
            sheetState = sheetState,
            containerColor = LichessSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Sürüm Notları", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    Text(
                        text = "ChessLens • v${BuildConfig.VERSION_NAME} (derleme ${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }

                AppChangelog.recentEntries().forEachIndexed { idx, entry ->
                    val categoryColor = when (entry.category) {
                        AppChangelogCategory.NEW -> EvalGoodGreen
                        AppChangelogCategory.IMPROVEMENT -> EvalBrilliantBlue
                        AppChangelogCategory.FIX -> LichessAccent
                    }
                    Surface(
                        color = LichessSurfaceElevated,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("changelog_entry_${entry.version}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f, fill = false)
                                ) {
                                    Surface(
                                        color = if (idx == 0) ActionBluePrimary else DarkRedContainer,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = entry.version,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextPrimary,
                                            softWrap = false,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    Surface(
                                        color = categoryColor.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = entry.category.labelTr,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = categoryColor,
                                            softWrap = false,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                    if (idx == 0) {
                                        Text(
                                            text = "Güncel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = EvalGoodGreen,
                                            fontWeight = FontWeight.SemiBold,
                                            softWrap = false,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Text(
                                    text = entry.date,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted,
                                    softWrap = false,
                                    maxLines = 1
                                )
                            }

                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )

                            HorizontalDivider(color = LichessBorder)

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                entry.highlights.forEach { bullet ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "•",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = LichessAccent
                                        )
                                        Text(
                                            text = bullet,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = LichessAccent,
        modifier = Modifier.padding(start = 6.dp)
    )
}
