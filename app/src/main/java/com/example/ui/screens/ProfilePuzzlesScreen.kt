package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.chess.ChessMove
import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.LichessFullStatsReport
import com.example.core.chess.MistakeCategory
import com.example.core.chess.PieceColor
import com.example.core.chess.PlayerInsightsReport
import com.example.data.local.SavedMistakeRecordEntity
import com.example.ui.theme.ChessPieceSet
import com.example.ui.theme.LichessBg
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessRoseAccent
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.MistakePracticeOutcome
import com.example.ui.viewmodel.MistakePracticePuzzle
import com.example.ui.viewmodel.MistakePracticeVerdict

/**
 * Focused 4th-tab screen ("Profil"): Mistake Profile, 3-phase scorecards, Clock/Tilt psychology,
 * upgraded Opening Accuracy Summary, in-memory Mistake Practice solver (SRS), and PDF Report export.
 */
@Composable
fun ProfilePuzzlesScreen(
    savedMistakes: List<SavedMistakeRecordEntity>,
    playerInsights: PlayerInsightsReport = PlayerInsightsReport(),
    lichessStats: LichessFullStatsReport = LichessFullStatsReport(),
    username: String = "",
    pieceSet: ChessPieceSet = ChessPieceSet.CBURNETT,
    targetElo: Int = 1800,
    onDeleteSavedMistake: (id: String) -> Unit,
    onClearSavedMistakes: () -> Unit,
    onTagMistakeCognitive: (id: String, tagKey: String) -> Unit = { _, _ -> },
    onRecordSrsAttempt: (mistakeId: String, currentStage: Int, solved: Boolean) -> Unit = { _, _, _ -> },
    onUpdateTargetElo: (Int) -> Unit = {},
    onEvaluateMistakeMove: suspend (MistakePracticePuzzle, ChessMove) -> MistakePracticeOutcome = { pz, mv ->
        val ok = mv.toUci().take(4) == pz.solutionMoveUci.take(4)
        MistakePracticeOutcome(
            verdict = if (ok) MistakePracticeVerdict.SOLVED_BEST else MistakePracticeVerdict.SUBOPTIMAL,
            playedSan = mv.toUci(),
            message = if (ok) "Harika! Doğru hamle: ${pz.solutionMoveSan}" else "Farklı bir hamle dene."
        )
    },
    onVerifyMistakePuzzle: suspend (MistakePracticePuzzle, String?) -> MistakePracticePuzzle = { pz, _ -> pz },
    onOpenInAnalysis: (fen: String, title: String, flipped: Boolean) -> Unit = { _, _, _ -> },
    onOpenGameInAnalysis: (gameId: String) -> Unit = {},
    onExploreOpening: (uciMoves: List<String>, color: PieceColor?) -> Unit = { _, _ -> },
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var activePuzzle by remember { mutableStateOf<MistakePracticePuzzle?>(null) }
    var activeMistakeRecord by remember { mutableStateOf<SavedMistakeRecordEntity?>(null) }
    var practiceQueue by remember { mutableStateOf<List<SavedMistakeRecordEntity>>(emptyList()) }
    var showPdfExportSheet by remember { mutableStateOf(false) }

    if (activePuzzle != null) {
        BackHandler {
            activePuzzle = null
            activeMistakeRecord = null
            practiceQueue = emptyList()
        }
    }

    val openMistakePractice: (SavedMistakeRecordEntity, List<SavedMistakeRecordEntity>) -> Unit = { rec, queue ->
        if (rec.fenBefore.isNotBlank() && rec.bestMoveUci.length >= 4) {
            val cat = MistakeCategory.fromKey(rec.categoryKey)
            val resolvedWrongUci = runCatching {
                val b = ChessRulesEngine.parseFen(rec.fenBefore)
                ChessRulesEngine.parseSan(b, rec.moveSan)?.toUci().orEmpty()
            }.getOrDefault("")
            val hint = buildString {
                if (rec.detailReason.isNotBlank()) {
                    append(rec.detailReason)
                    append(" ")
                }
                append(cat.shortAdvice)
            }
            practiceQueue = queue.filter { it.fenBefore.isNotBlank() && it.bestMoveUci.length >= 4 }
            activeMistakeRecord = rec
            activePuzzle = MistakePracticePuzzle(
                id = "mistake_adhoc_${rec.id}",
                ownerUsername = rec.ownerUsername,
                gameId = rec.gameId,
                ply = rec.ply,
                fenBeforeMove = rec.fenBefore,
                wrongMoveUci = resolvedWrongUci,
                wrongMoveSan = rec.moveSan,
                solutionMoveUci = rec.bestMoveUci,
                solutionMoveSan = rec.bestMoveSan.ifBlank { rec.bestMoveUci },
                moverColor = rec.moverColor,
                explanationHint = hint,
                motifLabel = cat.turkishLabel
            )
        }
    }

    Box(modifier = modifier.fillMaxSize().background(LichessBg)) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (activePuzzle == null) 16.dp else 6.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (activePuzzle != null) {
                    IconButton(onClick = {
                        activePuzzle = null
                        activeMistakeRecord = null
                        practiceQueue = emptyList()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", tint = TextPrimary)
                    }
                }
                Text(
                    text = if (activePuzzle != null) "Hata Tekrarı" else "Hata Profili",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (activePuzzle == null) {
                    Surface(
                        onClick = { showPdfExportSheet = true },
                        shape = RoundedCornerShape(10.dp),
                        color = LichessSurfaceElevated,
                        border = BorderStroke(1.dp, LichessBorder),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("mistake_profile_pdf_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PictureAsPdf,
                                contentDescription = "PDF Rapor Dışa Aktar",
                                tint = LichessRoseAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "PDF",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(2.dp))
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("profile_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Ayarlar",
                            tint = TextMuted
                        )
                    }
                }
            }

            val selected = activePuzzle
            if (selected != null) {
                var srsRecordedForCurrent by remember(selected.id) { mutableStateOf(false) }
                val currentIdx = remember(activeMistakeRecord?.id, practiceQueue) {
                    practiceQueue.indexOfFirst { it.id == activeMistakeRecord?.id }
                }
                val nextInQueue = if (currentIdx >= 0 && currentIdx + 1 < practiceQueue.size) {
                    practiceQueue[currentIdx + 1]
                } else null

                PuzzleSolverView(
                    puzzle = selected,
                    mistakeRecord = activeMistakeRecord,
                    onBack = {
                        activePuzzle = null
                        activeMistakeRecord = null
                        practiceQueue = emptyList()
                    },
                    onNextMistake = nextInQueue?.let { nextRec ->
                        { openMistakePractice(nextRec, practiceQueue) }
                    },
                    onTagCognitive = activeMistakeRecord?.let { rec ->
                        { tagKey ->
                            onTagMistakeCognitive(rec.id, tagKey)
                            activeMistakeRecord = rec.copy(cognitiveTag = tagKey)
                        }
                    },
                    onVerifyPuzzle = { pz -> onVerifyMistakePuzzle(pz, activeMistakeRecord?.id) },
                    onOpenInAnalysis = onOpenInAnalysis,
                    onEvaluateMove = { move -> onEvaluateMistakeMove(selected, move) },
                    onAttempt = { solved ->
                        val rec = activeMistakeRecord
                        if (rec != null && !srsRecordedForCurrent) {
                            srsRecordedForCurrent = true
                            onRecordSrsAttempt(rec.id, rec.srsStage, solved)
                        }
                    }
                )
            } else {
                RedesignedMistakeProfileSection(
                    savedMistakes = savedMistakes,
                    playerInsights = playerInsights,
                    lichessStats = lichessStats,
                    targetElo = targetElo,
                    onUpdateTargetElo = onUpdateTargetElo,
                    onPracticeMistake = { rec -> openMistakePractice(rec, savedMistakes) },
                    onPracticeBatch5 = { categoryKey ->
                        val batch = savedMistakes
                            .filter { it.categoryKey == categoryKey && it.fenBefore.isNotBlank() && it.bestMoveUci.length >= 4 }
                            .sortedByDescending { it.cpLoss }
                            .take(5)
                        if (batch.isNotEmpty()) {
                            openMistakePractice(batch.first(), batch)
                        }
                    },
                    onExploreOpening = onExploreOpening,
                    onOpenGameInAnalysis = onOpenGameInAnalysis,
                    onClearAllMistakes = onClearSavedMistakes,
                    onOpenRepertoireStudio = { onExploreOpening(emptyList(), null) },
                    onExportPdf = { showPdfExportSheet = true },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    if (showPdfExportSheet) {
        PdfReportExportSheet(
            username = username,
            savedMistakes = savedMistakes,
            playerInsights = playerInsights,
            lichessStats = lichessStats,
            pieceSet = pieceSet,
            onDismiss = { showPdfExportSheet = false }
        )
    }
}
