package com.example.ui.viewmodel

import androidx.compose.runtime.Immutable
import com.example.core.audio.ChessSoundEngine
import com.example.core.audio.ChessSoundEvent
import com.example.core.chess.ArrowColor
import com.example.core.chess.BoardArrow
import com.example.core.chess.BoardState
import com.example.core.chess.ChessMove
import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.Evaluation
import com.example.core.chess.ExplorerSortMode
import com.example.core.chess.HumanTrapDiscovery
import com.example.core.chess.OpeningExplorerResult
import com.example.core.chess.PieceColor
import com.example.core.chess.RankedOpeningCandidate
import com.example.core.chess.RepertoireDiscoveryEngine
import com.example.core.chess.RepertoirePathStep
import com.example.core.chess.STARTING_FEN
import com.example.core.chess.Square
import com.example.core.engine.UnifiedChessEngine
import com.example.data.local.UserSessionData
import com.example.data.remote.LichessApiClient
import com.example.data.repository.GameRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

@Immutable
data class RepertoireStudioUiState(
    val pathSteps: List<RepertoirePathStep> = emptyList(),
    val redoSteps: List<RepertoirePathStep> = emptyList(),
    val currentFen: String = STARTING_FEN,
    val flipped: Boolean = false,
    val perspectiveColor: PieceColor = PieceColor.WHITE,
    val isTerminalPosition: Boolean = false,
    val terminalLabel: String? = null,
    // Last known valid ECO / Opening carried forward on deeper plies
    val stickyOpeningName: String? = null,
    val stickyEco: String? = null,
    // Explorer & Win-Rate Discovery
    val explorerMasters: Boolean = false,
    val selectedRatings: Set<Int> = setOf(1400, 1600, 1800, 2000),
    val selectedSpeeds: Set<String> = setOf("blitz", "rapid"),
    val sortMode: ExplorerSortMode = ExplorerSortMode.BAYESIAN_WIN,
    val hideRareBlunders: Boolean = true,
    val sideToMove: PieceColor = PieceColor.WHITE,
    val isOurTurn: Boolean = true,
    val explorerLoading: Boolean = false,
    val explorerError: String? = null,
    val explorerResultFen: String? = null,
    val explorerResult: OpeningExplorerResult? = null,
    val rankedCandidates: List<RankedOpeningCandidate> = emptyList(),
    // Trap scanner
    val isScanningTraps: Boolean = false,
    val trapScanProgress: String = "",
    val discoveredTraps: List<HumanTrapDiscovery> = emptyList(),
    // Live Stockfish verification
    val isEvaluatingEngine: Boolean = false,
    val liveEngineEval: Evaluation? = null,
    val liveBestMoveSan: String? = null,
    val liveBestMoveUci: String? = null,
    // Feedback toast
    val statusMessage: String? = null
) {
    val lastMoveFrom: Square? get() = pathSteps.lastOrNull()?.uci?.let { ChessMove.fromUci(it)?.from }
    val lastMoveTo: Square? get() = pathSteps.lastOrNull()?.uci?.let { ChessMove.fromUci(it)?.to }

    val isExplorerSyncedWithBoard: Boolean
        get() = explorerResultFen != null &&
            LichessApiClient.canonicalExplorerFenKey(explorerResultFen) == LichessApiClient.canonicalExplorerFenKey(currentFen)

    val displayedOpeningLine: String
        get() {
            val activeEco = if (isExplorerSyncedWithBoard) explorerResult?.eco ?: stickyEco else stickyEco
            val activeName = if (isExplorerSyncedWithBoard) explorerResult?.openingName ?: stickyOpeningName else stickyOpeningName
            return buildString {
                if (!activeEco.isNullOrBlank()) append("$activeEco · ")
                append(activeName?.takeIf { it.isNotBlank() } ?: "Başlangıç Konumu")
            }
        }

    val boardArrows: List<BoardArrow>
        get() {
            val result = ArrayList<BoardArrow>(3)
            liveBestMoveUci?.let { ChessMove.fromUci(it) }?.let { mv ->
                result.add(BoardArrow(mv.from, mv.to, ArrowColor.PLAN_BLUE))
            }
            if (isExplorerSyncedWithBoard) {
                val topValid = rankedCandidates.firstOrNull { !it.isRareOpponentBlunder }
                topValid?.move?.uci?.let { ChessMove.fromUci(it) }?.let { mv ->
                    if (result.none { it.from == mv.from && it.to == mv.to }) {
                        val arrowCol = if (isOurTurn) ArrowColor.BEST_GREEN else ArrowColor.PLAN_BLUE
                        result.add(BoardArrow(mv.from, mv.to, arrowCol))
                    }
                }
                if (isOurTurn) {
                    discoveredTraps.firstOrNull()?.ourMoveUci?.let { ChessMove.fromUci(it) }?.let { mv ->
                        if (result.none { it.from == mv.from && it.to == mv.to }) {
                            result.add(BoardArrow(mv.from, mv.to, ArrowColor.THREAT_AMBER))
                        }
                    }
                }
            }
            return result
        }
}

/**
 * Controller for the streamlined Opening Explorer & Repertoire Discovery hub.
 * Includes 0ms L1 fast-path, speculative top-2 move prefetching, monotonic request sequencing,
 * canonical EP-aware FEN keys, parallel trap scanning (max 3 concurrent), terminal position guard,
 * explicit White/Black perspective toggle, and sticky ECO carry-forward.
 */
class RepertoireStudioController(
    private val scope: CoroutineScope,
    private val gameRepo: GameRepository,
    private val unifiedEngine: UnifiedChessEngine,
    private val sessionFlow: StateFlow<UserSessionData>
) {
    private val _state = MutableStateFlow(RepertoireStudioUiState())
    val state: StateFlow<RepertoireStudioUiState> = _state.asStateFlow()

    private var initialized = false
    private var explorerJob: Job? = null
    private var prefetchJob: Job? = null
    private var trapScanJob: Job? = null
    private var engineJob: Job? = null

    private val explorerRequestSeq = AtomicLong(0L)

    fun ensureInitialized() {
        if (initialized) {
            if (_state.value.explorerResult == null && !_state.value.explorerLoading) {
                refreshExplorer(debounceMs = 0L)
            }
            return
        }
        initialized = true
        refreshExplorer(debounceMs = 0L)
    }

    fun clearStatusMessage() {
        _state.update { it.copy(statusMessage = null) }
    }

    fun setPerspectiveColor(color: PieceColor) {
        if (_state.value.perspectiveColor == color) return
        _state.update {
            it.copy(
                perspectiveColor = color,
                flipped = color == PieceColor.BLACK,
                isOurTurn = it.sideToMove == color,
                discoveredTraps = emptyList(),
                isScanningTraps = false,
                trapScanProgress = ""
            )
        }
        trapScanJob?.cancel()
        val exp = _state.value.explorerResult
        if (exp != null && _state.value.isExplorerSyncedWithBoard) {
            recomputeRankingsAsync(exp)
        }
    }

    // ---- Board Navigation ----

    private fun resolveLegalMove(
        board: BoardState,
        rawUci: String,
        sanHint: String? = null
    ): ChessMove? {
        val normalizedUci = LichessApiClient.normalizeExplorerUci(rawUci, sanHint)
        ChessMove.fromUci(normalizedUci)?.let { mv ->
            if (ChessRulesEngine.applyMove(board, mv) != null) return mv
        }
        val cleanSan = sanHint?.trim()?.trimEnd('+', '#')
        if (!cleanSan.isNullOrBlank()) {
            val legals = ChessRulesEngine.generateLegalMoves(board)
            for (cand in legals) {
                val candSan = ChessRulesEngine.toSan(board, cand).trimEnd('+', '#')
                if (candSan == cleanSan) return cand
            }
        }
        return null
    }

    private fun inspectPositionTerminal(board: BoardState): Pair<Boolean, String?> {
        val legals = ChessRulesEngine.generateLegalMoves(board)
        if (legals.isNotEmpty()) return false to null
        val inCheck = ChessRulesEngine.isInCheck(board, board.sideToMove)
        val label = if (inCheck) {
            val winner = if (board.sideToMove == PieceColor.WHITE) "Siyah" else "Beyaz"
            "Şah Mat · $winner kazandı"
        } else {
            "Pat · Oyun Berabere"
        }
        return true to label
    }

    private fun cancelAuxPositionJobs() {
        trapScanJob?.cancel()
        engineJob?.cancel()
        prefetchJob?.cancel()
    }

    fun playMove(move: ChessMove) {
        val st = _state.value
        val board = runCatching { ChessRulesEngine.parseFen(st.currentFen) }.getOrNull() ?: return
        val newBoard = ChessRulesEngine.applyMove(board, move) ?: return
        val san = ChessRulesEngine.toSan(board, move)
        val fenAfter = newBoard.toFen()
        val isCheck = ChessRulesEngine.isInCheck(newBoard, newBoard.sideToMove)
        playMoveSound(board, san, isCheck)
        val step = RepertoirePathStep(
            ply = st.pathSteps.size + 1,
            uci = move.toUci(),
            san = san,
            fenBefore = st.currentFen,
            fenAfter = fenAfter,
            mover = board.sideToMove
        )
        applyBoardTransition(
            newPath = st.pathSteps + step,
            newRedo = emptyList(),
            targetFen = fenAfter,
            parsedBoard = newBoard,
            debounceMs = 80L
        )
    }

    fun playMoveUci(uci: String, sanHint: String? = null) {
        val board = runCatching { ChessRulesEngine.parseFen(_state.value.currentFen) }.getOrNull() ?: return
        val mv = resolveLegalMove(board, uci, sanHint) ?: return
        playMove(mv)
    }

    fun playMoveSequenceFromStart(
        uciMoves: List<String>,
        perspectiveColor: PieceColor? = null
    ) {
        var board = ChessRulesEngine.parseFen(STARTING_FEN)
        val steps = mutableListOf<RepertoirePathStep>()
        for (uci in uciMoves) {
            val mv = resolveLegalMove(board, uci, null) ?: break
            val fenBefore = board.toFen()
            val newBoard = ChessRulesEngine.applyMove(board, mv) ?: break
            val san = ChessRulesEngine.toSan(board, mv)
            val fenAfter = newBoard.toFen()
            steps.add(
                RepertoirePathStep(
                    ply = steps.size + 1,
                    uci = mv.toUci(),
                    san = san,
                    fenBefore = fenBefore,
                    fenAfter = fenAfter,
                    mover = board.sideToMove
                )
            )
            board = newBoard
        }
        val finalFen = steps.lastOrNull()?.fenAfter ?: STARTING_FEN
        if (perspectiveColor != null) {
            _state.update {
                it.copy(
                    perspectiveColor = perspectiveColor,
                    flipped = perspectiveColor == PieceColor.BLACK
                )
            }
        }
        applyBoardTransition(
            newPath = steps,
            newRedo = emptyList(),
            targetFen = finalFen,
            parsedBoard = board,
            debounceMs = 40L,
            resetStickyOpening = steps.isEmpty()
        )
    }

    fun jumpToPly(targetPlyCount: Int) {
        val st = _state.value
        val clamped = targetPlyCount.coerceIn(0, st.pathSteps.size)
        if (clamped == st.pathSteps.size) return
        val kept = st.pathSteps.take(clamped)
        val movedToRedo = st.pathSteps.drop(clamped)
        val targetFen = kept.lastOrNull()?.fenAfter ?: STARTING_FEN
        applyBoardTransition(
            newPath = kept,
            newRedo = movedToRedo + st.redoSteps,
            targetFen = targetFen,
            parsedBoard = runCatching { ChessRulesEngine.parseFen(targetFen) }.getOrNull(),
            debounceMs = 60L,
            resetStickyOpening = kept.isEmpty()
        )
    }

    fun stepBack() {
        val st = _state.value
        if (st.pathSteps.isEmpty()) return
        val popped = st.pathSteps.last()
        val remaining = st.pathSteps.dropLast(1)
        applyBoardTransition(
            newPath = remaining,
            newRedo = listOf(popped) + st.redoSteps,
            targetFen = popped.fenBefore,
            parsedBoard = runCatching { ChessRulesEngine.parseFen(popped.fenBefore) }.getOrNull(),
            debounceMs = 60L,
            resetStickyOpening = remaining.isEmpty()
        )
    }

    fun stepForward() {
        val st = _state.value
        val next = st.redoSteps.firstOrNull() ?: return
        applyBoardTransition(
            newPath = st.pathSteps + next,
            newRedo = st.redoSteps.drop(1),
            targetFen = next.fenAfter,
            parsedBoard = runCatching { ChessRulesEngine.parseFen(next.fenAfter) }.getOrNull(),
            debounceMs = 60L
        )
    }

    fun resetToStart() {
        applyBoardTransition(
            newPath = emptyList(),
            newRedo = emptyList(),
            targetFen = STARTING_FEN,
            parsedBoard = ChessRulesEngine.parseFen(STARTING_FEN),
            debounceMs = 30L,
            resetStickyOpening = true
        )
    }

    private fun applyBoardTransition(
        newPath: List<RepertoirePathStep>,
        newRedo: List<RepertoirePathStep>,
        targetFen: String,
        parsedBoard: BoardState?,
        debounceMs: Long,
        resetStickyOpening: Boolean = false
    ) {
        cancelAuxPositionJobs()
        val board = parsedBoard ?: runCatching { ChessRulesEngine.parseFen(targetFen) }.getOrNull()
        val nextSide = board?.sideToMove ?: PieceColor.WHITE
        val (terminal, termLabel) = if (board != null) inspectPositionTerminal(board) else (false to null)

        val stBefore = _state.value
        // 0ms L1 RAM Cache Fast-Path: if cached, render immediately without shimmer or network delay!
        val cachedExp = if (!terminal) {
            gameRepo.peekOpeningExplorerFilteredCache(
                fen = targetFen,
                masters = stBefore.explorerMasters,
                ratings = stBefore.selectedRatings.sorted(),
                speeds = stBefore.selectedSpeeds.toList(),
                maxMoves = 15,
                token = sessionFlow.value.accessToken
            )
        } else null

        _state.update {
            it.copy(
                pathSteps = newPath,
                redoSteps = newRedo,
                currentFen = targetFen,
                sideToMove = nextSide,
                isOurTurn = nextSide == it.perspectiveColor,
                isTerminalPosition = terminal,
                terminalLabel = termLabel,
                stickyOpeningName = if (resetStickyOpening) null else (cachedExp?.openingName ?: it.stickyOpeningName),
                stickyEco = if (resetStickyOpening) null else (cachedExp?.eco ?: it.stickyEco),
                explorerLoading = !terminal && cachedExp == null,
                explorerError = null,
                explorerResultFen = if (cachedExp != null) targetFen else null,
                explorerResult = cachedExp ?: it.explorerResult,
                rankedCandidates = if (cachedExp == null) emptyList() else it.rankedCandidates,
                isScanningTraps = false,
                trapScanProgress = "",
                discoveredTraps = emptyList(),
                isEvaluatingEngine = false,
                liveEngineEval = null,
                liveBestMoveSan = null,
                liveBestMoveUci = null
            )
        }

        if (terminal) {
            explorerJob?.cancel()
        } else if (cachedExp != null) {
            explorerJob?.cancel()
            recomputeRankingsAsync(cachedExp, triggerPrefetch = true)
        } else {
            refreshExplorer(debounceMs = debounceMs)
        }
    }

    fun toggleFlipBoard() {
        _state.update { it.copy(flipped = !it.flipped) }
    }

    // ---- Explorer Filters & Discovery ----

    fun setExplorerMasters(masters: Boolean) {
        if (_state.value.explorerMasters == masters) return
        _state.update {
            it.copy(
                explorerMasters = masters,
                explorerError = null,
                discoveredTraps = emptyList()
            )
        }
        refreshExplorer(debounceMs = 0L)
    }

    fun toggleRatingBracket(rating: Int) {
        val cur = _state.value.selectedRatings
        val next = if (rating in cur && cur.size > 1) cur - rating else cur + rating
        _state.update {
            it.copy(
                selectedRatings = next,
                explorerMasters = false,
                explorerError = null,
                discoveredTraps = emptyList()
            )
        }
        refreshExplorer(debounceMs = 80L)
    }

    fun toggleSpeed(speed: String) {
        val cur = _state.value.selectedSpeeds
        val next = if (speed in cur && cur.size > 1) cur - speed else cur + speed
        _state.update {
            it.copy(
                selectedSpeeds = next,
                explorerMasters = false,
                explorerError = null,
                discoveredTraps = emptyList()
            )
        }
        refreshExplorer(debounceMs = 80L)
    }

    fun setSortMode(mode: ExplorerSortMode) {
        if (_state.value.sortMode == mode) return
        _state.update { it.copy(sortMode = mode) }
        val exp = _state.value.explorerResult
        if (exp != null && _state.value.isExplorerSyncedWithBoard) {
            recomputeRankingsAsync(exp)
        }
    }

    fun toggleHideRareBlunders() {
        _state.update { it.copy(hideRareBlunders = !it.hideRareBlunders) }
        val exp = _state.value.explorerResult
        if (exp != null && _state.value.isExplorerSyncedWithBoard) {
            recomputeRankingsAsync(exp)
        }
    }

    fun widenFiltersAndRetry() {
        _state.update {
            it.copy(
                explorerMasters = false,
                selectedRatings = setOf(1000, 1200, 1400, 1600, 1800, 2000, 2200, 2500),
                selectedSpeeds = setOf("bullet", "blitz", "rapid", "classical"),
                hideRareBlunders = false,
                explorerError = null,
                discoveredTraps = emptyList(),
                statusMessage = "Tüm Elo ve tempo bantları genişletildi."
            )
        }
        refreshExplorer(debounceMs = 0L)
    }

    fun refreshExplorer(debounceMs: Long = 0L) {
        val stNow = _state.value
        if (stNow.isTerminalPosition) return
        val reqId = explorerRequestSeq.incrementAndGet()
        explorerJob?.cancel()
        explorerJob = scope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val st = _state.value
            if (st.isTerminalPosition || reqId != explorerRequestSeq.get()) return@launch
            val fen = st.currentFen
            val fenCanon = LichessApiClient.canonicalExplorerFenKey(fen)
            _state.update { it.copy(explorerLoading = true, explorerError = null) }

            val ratings = st.selectedRatings.sorted().ifEmpty { listOf(1400, 1600, 1800, 2000) }
            val speeds = st.selectedSpeeds.toList().ifEmpty { listOf("blitz", "rapid") }

            val result = gameRepo.fetchOpeningExplorerFiltered(
                fen = fen,
                masters = st.explorerMasters,
                ratings = ratings,
                speeds = speeds,
                maxMoves = 15,
                token = sessionFlow.value.accessToken
            )
            if (reqId != explorerRequestSeq.get()) return@launch
            if (LichessApiClient.canonicalExplorerFenKey(_state.value.currentFen) != fenCanon) return@launch

            result.onSuccess { exp ->
                _state.update {
                    it.copy(
                        explorerLoading = false,
                        explorerResultFen = fen,
                        explorerResult = exp,
                        explorerError = null,
                        stickyOpeningName = exp.openingName ?: it.stickyOpeningName,
                        stickyEco = exp.eco ?: it.stickyEco
                    )
                }
                recomputeRankingsAsync(exp, triggerPrefetch = !exp.isOfflineFallback)
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _state.update {
                    it.copy(
                        explorerLoading = false,
                        explorerResultFen = null,
                        rankedCandidates = emptyList(),
                        explorerError = err.localizedMessage ?: "Lichess Açılış Gezgini yüklenemedi."
                    )
                }
            }
        }
    }

    private fun recomputeRankingsAsync(exp: OpeningExplorerResult, triggerPrefetch: Boolean = false) {
        val st = _state.value
        val fenSnap = st.currentFen
        val fenCanon = LichessApiClient.canonicalExplorerFenKey(fenSnap)
        val plyDepth = st.pathSteps.size
        val adaptiveMinGames = when {
            st.explorerMasters -> if (plyDepth >= 8) 1L else 3L
            plyDepth >= 10 -> 1L
            plyDepth >= 6 -> 3L
            else -> 10L
        }

        scope.launch {
            val ranked = withContext(Dispatchers.Default) {
                RepertoireDiscoveryEngine.rankMovesForSide(
                    explorer = exp,
                    sideToOptimize = st.perspectiveColor,
                    sortMode = st.sortMode,
                    minGames = adaptiveMinGames,
                    sideToMove = st.sideToMove,
                    hideRareOpponentBlunders = st.hideRareBlunders
                )
            }
            if (LichessApiClient.canonicalExplorerFenKey(_state.value.currentFen) != fenCanon) return@launch
            _state.update { it.copy(rankedCandidates = ranked) }

            if (triggerPrefetch && ranked.isNotEmpty()) {
                prefetchTopCandidates(fenSnap, ranked)
            }
        }
    }

    /**
     * Speculatively prefetches the top 2 main candidate moves into L1 RAM cache so clicking
     * the main continuation opens in 0ms with zero spinner!
     */
    private fun prefetchTopCandidates(currentFen: String, ranked: List<RankedOpeningCandidate>) {
        prefetchJob?.cancel()
        val st = _state.value
        val masters = st.explorerMasters
        val ratings = st.selectedRatings.sorted()
        val speeds = st.selectedSpeeds.toList()
        val token = sessionFlow.value.accessToken
        val topMoves = ranked.filter { !it.isRareOpponentBlunder }.take(2)
        if (topMoves.isEmpty()) return

        prefetchJob = scope.launch(Dispatchers.IO) {
            delay(260L) // Wait briefly so rapid stepping doesn't fire unnecessary prefetches
            val board = runCatching { ChessRulesEngine.parseFen(currentFen) }.getOrNull() ?: return@launch
            for (cand in topMoves) {
                if (LichessApiClient.canonicalExplorerFenKey(_state.value.currentFen) != LichessApiClient.canonicalExplorerFenKey(currentFen)) {
                    return@launch
                }
                val mv = resolveLegalMove(board, cand.move.uci, cand.move.san) ?: continue
                val after = ChessRulesEngine.applyMove(board, mv) ?: continue
                val nextFen = after.toFen()
                if (gameRepo.peekOpeningExplorerFilteredCache(nextFen, masters, ratings, speeds, 15, token) == null) {
                    runCatching {
                        gameRepo.fetchOpeningExplorerFiltered(
                            fen = nextFen,
                            masters = masters,
                            ratings = ratings,
                            speeds = speeds,
                            maxMoves = 15,
                            token = token
                        )
                    }
                }
            }
        }
    }

    /**
     * Parallel 1-ply Human Trap Scanner (max 3 concurrent requests via Semaphore) — ~2.5x–3x faster
     * than sequential scanning, with strict CancellationException safety & canonical FEN guards.
     */
    fun scanHumanTraps() {
        val st = _state.value
        if (st.isScanningTraps) return
        if (st.isTerminalPosition) {
            _state.update { it.copy(statusMessage = "Oyun sona ermiş konumda tuzak taranamaz.") }
            return
        }
        if (!st.isOurTurn) {
            val topOpp = st.rankedCandidates.firstOrNull { !it.isRareOpponentBlunder }?.move?.san
            _state.update {
                it.copy(
                    statusMessage = "Şu an rakibin sırası (${st.sideToMove.turkishName}). " +
                        "Rakibin cevabını${topOpp?.let { " ($it)" } ?: ""} oyna ya da üstten tarafı değiştirip tara."
                )
            }
            return
        }
        val candidates = st.rankedCandidates.filter { !it.isRareOpponentBlunder }.take(5)
        if (candidates.isEmpty()) {
            _state.update { it.copy(statusMessage = "Önce bu konum için Lichess verisi yüklenmeli.") }
            return
        }
        val startFen = st.currentFen
        val startCanon = LichessApiClient.canonicalExplorerFenKey(startFen)
        val board = runCatching { ChessRulesEngine.parseFen(startFen) }.getOrNull() ?: return
        val ourColor = board.sideToMove

        trapScanJob?.cancel()
        trapScanJob = scope.launch {
            try {
                _state.update {
                    it.copy(
                        isScanningTraps = true,
                        trapScanProgress = "${candidates.size} aday hamle paralel taranıyor…",
                        discoveredTraps = emptyList()
                    )
                }
                val gate = Semaphore(permits = 3)
                val ratings = st.selectedRatings.sorted()
                val speeds = st.selectedSpeeds.toList()
                val token = sessionFlow.value.accessToken
                val completed = java.util.concurrent.atomic.AtomicInteger(0)

                val found = coroutineScope {
                    candidates.map { candidate ->
                        async(Dispatchers.IO) {
                            gate.withPermit {
                                if (LichessApiClient.canonicalExplorerFenKey(_state.value.currentFen) != startCanon) {
                                    return@withPermit null
                                }
                                val mv = resolveLegalMove(board, candidate.move.uci, candidate.move.san) ?: return@withPermit null
                                val after = ChessRulesEngine.applyMove(board, mv) ?: return@withPermit null
                                val replyExp = gameRepo.fetchOpeningExplorerFiltered(
                                    fen = after.toFen(),
                                    masters = st.explorerMasters,
                                    ratings = ratings,
                                    speeds = speeds,
                                    maxMoves = 6,
                                    token = token
                                ).getOrNull()
                                val doneCount = completed.incrementAndGet()
                                if (LichessApiClient.canonicalExplorerFenKey(_state.value.currentFen) == startCanon) {
                                    _state.update {
                                        it.copy(trapScanProgress = "$doneCount/${candidates.size} aday hamle incelendi…")
                                    }
                                }
                                if (replyExp == null) null
                                else RepertoireDiscoveryEngine.detectTrapOpportunity(
                                    ourMove = candidate,
                                    afterOurMoveExplorer = replyExp,
                                    ourColor = ourColor
                                )
                            }
                        }
                    }.mapNotNull { it.await() }
                        .sortedByDescending { it.trapScore }
                }

                if (LichessApiClient.canonicalExplorerFenKey(_state.value.currentFen) == startCanon) {
                    _state.update {
                        it.copy(
                            isScanningTraps = false,
                            trapScanProgress = "",
                            discoveredTraps = found,
                            statusMessage = if (found.isEmpty()) {
                                "Bu konumda belirgin insan tuzağı çıkmadı; bir hamle ilerleyip tekrar tarayabilirsin."
                            } else {
                                "${found.size} yüksek etkili tuzak / sık insan hatası tespit edildi!"
                            }
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                if (_state.value.isScanningTraps) {
                    _state.update { it.copy(isScanningTraps = false, trapScanProgress = "") }
                }
            }
        }
    }

    fun evaluateCurrentPositionWithEngine() {
        val fen = _state.value.currentFen
        val fenCanon = LichessApiClient.canonicalExplorerFenKey(fen)
        engineJob?.cancel()
        engineJob = scope.launch {
            _state.update { it.copy(isEvaluatingEngine = true) }
            val evalRes = runCatching {
                unifiedEngine.evaluateLocalDeeper(
                    fen = fen,
                    settings = sessionFlow.value.engineSettings,
                    targetDepth = 16
                )
            }.getOrNull()
            if (LichessApiClient.canonicalExplorerFenKey(_state.value.currentFen) != fenCanon) return@launch
            val top = evalRes?.lines?.firstOrNull()
            _state.update {
                it.copy(
                    isEvaluatingEngine = false,
                    liveEngineEval = top?.evaluation,
                    liveBestMoveSan = top?.sanMoves?.firstOrNull(),
                    liveBestMoveUci = top?.uciMoves?.firstOrNull()
                )
            }
        }
    }

    private fun playMoveSound(boardBefore: BoardState, san: String, isCheck: Boolean) {
        val event = when {
            san.endsWith("#") || isCheck -> ChessSoundEvent.CHECK
            san.startsWith("O-O") -> ChessSoundEvent.CASTLE
            san.contains("=") -> ChessSoundEvent.PROMOTE
            san.contains("x") -> ChessSoundEvent.CAPTURE
            else -> ChessSoundEvent.MOVE
        }
        ChessSoundEngine.play(event)
    }
}
