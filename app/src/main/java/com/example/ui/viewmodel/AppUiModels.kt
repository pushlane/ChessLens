package com.example.ui.viewmodel

import androidx.compose.runtime.Immutable
import com.example.core.chess.ArrowColor
import com.example.core.chess.BoardArrow
import com.example.core.chess.CloudEvalResult
import com.example.core.chess.EngineLine
import com.example.core.chess.Evaluation
import com.example.core.chess.GameMistakeSummary
import com.example.core.chess.GameSummaryItem
import com.example.core.chess.MoveNode
import com.example.core.chess.MoveQuality
import com.example.core.chess.OpeningExplorerResult
import com.example.core.chess.OpeningExplorerSource
import com.example.core.chess.OpeningMoveStat
import com.example.core.chess.PhaseBreakdown
import com.example.core.chess.PieceColor
import com.example.core.chess.PlayerSideStats
import com.example.core.chess.STARTING_FEN
import com.example.core.chess.Square
import com.example.core.chess.TablebaseResult
import com.example.core.chess.VariationPreviewStep
import com.example.data.remote.LichessUserProfile

sealed interface EngineUiState {
    data object Idle : EngineUiState
    data object Loading : EngineUiState
    data class Available(val result: CloudEvalResult) : EngineUiState
    data object NotInCloud : EngineUiState
    data class Error(val message: String) : EngineUiState
}

@Immutable
data class GamesUiState(
    val isRefreshing: Boolean = false,
    val isImporting: Boolean = false,
    val profile: LichessUserProfile? = null,
    val authError: String? = null,
    val gamesError: String? = null,
    val importMessage: String? = null,
    val perfFilter: String = "all",
    val searchQuery: String = "",
    val onlyLosses: Boolean = false,
    val onlyAnalyzed: Boolean = false
)

@Immutable
data class OpeningDeviation(
    val nodeId: Int,
    val ply: Int,
    val mover: PieceColor,
    val playedSan: String,
    val playedUci: String,
    val openingName: String,
    val eco: String?,
    val bookContinuations: List<OpeningMoveStat>,
    val cpLoss: Int = 0,
    val winDrop: Double = 0.0,
    val isTransposition: Boolean = false,
    val transposedOpeningName: String? = null
)

@Immutable
data class AnalysisUiState(
    val game: GameSummaryItem? = null,
    val nodes: List<MoveNode> = emptyList(),
    val nodeById: Map<Int, MoveNode> = emptyMap(),
    val currentNodeId: Int = 0,
    val flipped: Boolean = false,
    val isAutoPlaying: Boolean = false,
    val engineState: EngineUiState = EngineUiState.Idle,
    val openingState: OpeningExplorerResult? = null,
    val openingSource: OpeningExplorerSource = OpeningExplorerSource.MASTERS,
    val openingMastersOnly: Boolean = true,
    val openingLoading: Boolean = false,
    val openingError: String? = null,
    val openingDeviation: OpeningDeviation? = null,
    val phaseBreakdowns: List<PhaseBreakdown> = emptyList(),
    val turningPoints: List<MoveNode> = emptyList(),
    val whiteAccuracyEst: Int? = null,
    val blackAccuracyEst: Int? = null,
    val isFullGameAnalyzing: Boolean = false,
    val fullGameProgress: Float = 0f,
    val fullGameStatus: String = "",
    val qualityCounts: Map<MoveQuality, Int> = emptyMap(),
    val gameMistakeSummary: GameMistakeSummary? = null,
    val includeInaccuraciesInMistakeSave: Boolean = true,
    val mistakesSavedForCurrentGame: Boolean = false,
    val mistakesSaveMessage: String? = null,
    val isSavingMistakes: Boolean = false,
    val activeTab: Int = 0,
    val liveEngineEnabled: Boolean = true,
    val showThreat: Boolean = false,
    val threatLoading: Boolean = false,
    val threatSan: String? = null,
    val threatUci: String? = null,
    val threatEval: Evaluation? = null,
    val threatUnavailableReason: String? = null,
    val previewLineIndex: Int = -1,
    val previewStepIndex: Int = -1,
    val previewSteps: List<VariationPreviewStep> = emptyList(),
    val autoPauseOnCritical: Boolean = true,
    val criticalPauseMessage: String? = null,
    val activeMultiPv: Int = 3,
    val showMultiPvArrows: Boolean = true,
    val isGoingDeeper: Boolean = false,
    val tablebaseLoading: Boolean = false,
    val tablebaseResult: TablebaseResult? = null,
    val isPracticeVsEngine: Boolean = false,
    val practiceThinking: Boolean = false,
    val practiceUserColor: PieceColor? = null,
    val practiceStatus: String? = null,
    val playerComparison: Pair<PlayerSideStats, PlayerSideStats>? = null
) {
    val currentNode: MoveNode? get() = nodeById[currentNodeId] ?: nodes.firstOrNull { it.id == currentNodeId }
    val activePreviewStep: VariationPreviewStep?
        get() = previewSteps.getOrNull(previewStepIndex)
    val displayFen: String get() = activePreviewStep?.fen ?: currentNode?.fen ?: STARTING_FEN
    val activeArrows: List<BoardArrow>
        get() {
            val preview = activePreviewStep
            if (preview != null && preview.from != null && preview.to != null) {
                return listOf(BoardArrow(preview.from, preview.to, ArrowColor.PLAN_BLUE, pvRank = 1))
            }
            if (isPracticeVsEngine) return emptyList()
            val result = ArrayList<BoardArrow>(5)
            if (liveEngineEnabled) {
                if (showMultiPvArrows) {
                    val engine = engineState as? EngineUiState.Available
                    val lines = engine?.result?.lines.orEmpty()
                    val maxArrows = activeMultiPv.coerceAtLeast(1)
                    val seenPairs = HashSet<Pair<Square, Square>>(maxArrows + 1)
                    lines.take(maxArrows).forEachIndexed { idx, line ->
                        val uci = line.uciMoves.firstOrNull() ?: return@forEachIndexed
                        if (uci.length >= 4) {
                            val f = Square.fromUciSlice(uci, 0)
                            val t = Square.fromUciSlice(uci, 2)
                            if (f != null && t != null && seenPairs.add(f to t)) {
                                result.add(
                                    BoardArrow(
                                        from = f,
                                        to = t,
                                        color = ArrowColor.PLAN_BLUE,
                                        pvRank = idx + 1
                                    )
                                )
                            }
                        }
                    }
                }
                if (showThreat && !threatUci.isNullOrBlank() && threatUci.length >= 4) {
                    val tf = Square.fromUciSlice(threatUci, 0)
                    val tt = Square.fromUciSlice(threatUci, 2)
                    if (tf != null && tt != null) {
                        result.add(BoardArrow(tf, tt, ArrowColor.THREAT_AMBER))
                    }
                }
            }
            return result
        }

    val lastMovePair: Pair<Square?, Square?>
        get() {
            activePreviewStep?.let { return it.from to it.to }
            val uci = currentNode?.uci
            if (uci == null || uci.length < 4) return null to null
            return Square.fromUciSlice(uci, 0) to Square.fromUciSlice(uci, 2)
        }

    val lastMoveQuality: MoveQuality
        get() = if (activePreviewStep != null) MoveQuality.UNKNOWN else (currentNode?.quality ?: MoveQuality.UNKNOWN)

    val unifiedEval: Evaluation?
        get() {
            val nodeEval = currentNode?.evaluation
            val liveTopEval = (engineState as? EngineUiState.Available)?.result?.lines?.firstOrNull()?.evaluation
            val nodeIsLichess = nodeEval?.sourceLabel?.contains("Lichess", ignoreCase = true) == true
            val liveIsLichess = liveTopEval?.sourceLabel?.contains("Lichess", ignoreCase = true) == true
            return when {
                nodeIsLichess -> nodeEval
                liveIsLichess -> liveTopEval
                liveTopEval != null -> liveTopEval
                else -> nodeEval
            }
        }
}

enum class MistakePracticeVerdict {
    SOLVED_BEST,
    SOLVED_GOOD_ALTERNATIVE,
    REPEATED_MISTAKE,
    SUBOPTIMAL
}

@Immutable
data class MistakePracticeOutcome(
    val verdict: MistakePracticeVerdict,
    val playedSan: String,
    val message: String,
    val resultingFen: String? = null
) {
    val isSolved: Boolean
        get() = verdict == MistakePracticeVerdict.SOLVED_BEST ||
            verdict == MistakePracticeVerdict.SOLVED_GOOD_ALTERNATIVE
}

/**
 * In-memory UI model for Mistake Practice solver inside Mistake Profile (no Room table).
 */
@Immutable
data class MistakePracticePuzzle(
    val id: String,
    val ownerUsername: String,
    val gameId: String,
    val ply: Int,
    val fenBeforeMove: String,
    val wrongMoveUci: String,
    val wrongMoveSan: String,
    val solutionMoveUci: String,
    val solutionMoveSan: String,
    val moverColor: String,
    val explanationHint: String,
    val motifLabel: String
)

@Immutable
data class BatchAnalysisUiState(
    val isRunning: Boolean = false,
    val isCancelling: Boolean = false,
    val totalGames: Int = 0,
    val completedGames: Int = 0,
    val currentGameLabel: String = "",
    val currentGameProgress: Float = 0f,
    val analyzedWithEngineCount: Int = 0,
    val reusedExistingCount: Int = 0,
    val totalMistakesSaved: Int = 0,
    val elapsedSeconds: Long = 0L,
    val estimatedRemainingSeconds: Long? = null,
    val gamesPerMinute: Float = 0f,
    val cacheOrSkipPct: Int = 0,
    val activePresetLabel: String = "",
    val completionSummary: String? = null,
    val errorMessage: String? = null
)
