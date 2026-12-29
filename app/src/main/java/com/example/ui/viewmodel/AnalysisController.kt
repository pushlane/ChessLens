package com.example.ui.viewmodel

import android.content.Context
import com.example.core.audio.ChessSoundEngine
import com.example.core.audio.ChessSoundEvent
import com.example.core.chess.BoardState
import com.example.core.chess.ChessMove
import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.CloudEvalResult
import com.example.core.chess.EngineLine
import com.example.core.chess.Evaluation
import com.example.core.chess.GameSummaryItem
import com.example.core.chess.LichessEngineEnhancements
import com.example.core.chess.MistakeCategorizer
import com.example.core.chess.MoveNode
import com.example.core.chess.MoveQuality
import com.example.core.chess.OpeningBookProvider
import com.example.core.chess.OpeningExplorerSource
import com.example.core.chess.PersonalOpeningExplorer
import com.example.core.chess.PgnParser
import com.example.core.chess.PieceColor
import com.example.core.chess.buildLinePreviewSteps
import com.example.core.chess.buildThreatFen
import com.example.core.chess.deleteVariationBranch
import com.example.core.chess.findAdjacentMistakeNodeId
import com.example.core.chess.isCriticalAutoPlayMoment
import com.example.core.chess.promoteVariationToMainLine
import com.example.core.engine.AdaptiveBudgetAllocator
import com.example.core.engine.AnalysisAccuracyHelper
import com.example.core.engine.EngineExecutionMode
import com.example.core.engine.EngineSettings
import com.example.core.engine.FastGameAnalyzer
import com.example.core.engine.ThermalEngineGovernor
import com.example.core.engine.ThermalEngineSnapshot
import com.example.core.engine.UnifiedChessEngine
import com.example.data.local.UserSessionData
import com.example.data.repository.GameRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Modular StateHolder dedicated to the Analysis Board:
 *  - Move tree navigation, variations (promote/delete), interactive PV previews, auto-play
 *  - Live engine evaluation, Go Deeper (+4), Threat detection, Practice vs Computer, Tablebase
 *  - Opening Explorer (Masters / Lichess / Personal) & Opening Deviation detection
 *  - Full-game single-pass analysis & mistake saving
 */
class AnalysisController(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val crashGuard: CoroutineExceptionHandler,
    private val gameRepo: GameRepository,
    private val unifiedEngine: UnifiedChessEngine,
    private val openingBookProvider: OpeningBookProvider,
    private val sessionFlow: StateFlow<UserSessionData>,
    private val gamesFlow: StateFlow<List<GameSummaryItem>>,
    private val savedMistakeGameIdsFlow: StateFlow<Set<String>>,
    private val onUpdateEngineSettings: (EngineSettings) -> Unit,
    private val onThermalUpdate: (ThermalEngineSnapshot) -> Unit
) {
    private val _analysis = MutableStateFlow(AnalysisUiState())
    val analysis: StateFlow<AnalysisUiState> = _analysis.asStateFlow()

    private var autoPlayJob: Job? = null
    private var positionFetchJob: Job? = null
    private var openingFetchJob: Job? = null
    private var fullAnalysisJob: Job? = null
    private var openGameJob: Job? = null
    private var threatJob: Job? = null
    private var tablebaseJob: Job? = null
    private var deepSearchJob: Job? = null
    private var practiceReplyJob: Job? = null

    init {
        scope.launch(crashGuard) {
            savedMistakeGameIdsFlow.collect { savedIds ->
                val curGameId = _analysis.value.game?.id ?: return@collect
                val isSaved = curGameId in savedIds
                if (_analysis.value.mistakesSavedForCurrentGame != isSaved) {
                    _analysis.update { it.copy(mistakesSavedForCurrentGame = isSaved) }
                }
            }
        }
    }

    private fun safeLaunch(block: suspend CoroutineScope.() -> Unit): Job =
        scope.launch(crashGuard) { block() }

    private fun cancelTransientPositionJobs() {
        positionFetchJob?.cancel()
        openingFetchJob?.cancel()
        threatJob?.cancel()
        tablebaseJob?.cancel()
        deepSearchJob?.cancel()
        practiceReplyJob?.cancel()
    }

    fun reloadCurrentPositionIfOpen() {
        if (_analysis.value.currentNode != null) {
            loadDataForCurrentPosition(debounceMs = 150L)
        }
    }

    fun openGame(game: GameSummaryItem) {
        stopAutoPlay()
        fullAnalysisJob?.cancel()
        openGameJob?.cancel()
        cancelTransientPositionJobs()

        val flip = game.userColor == PieceColor.BLACK
        val alreadySavedMistakes = game.id in savedMistakeGameIdsFlow.value
        val includeInacc = _analysis.value.includeInaccuraciesInMistakeSave

        openGameJob = safeLaunch {
            val fullGame = if (game.pgn.isBlank()) {
                gameRepo.getGameById(game.id, sessionFlow.value.username) ?: game
            } else game
            val computed = withContext(Dispatchers.Default) {
                val parsed = PgnParser.parseGame(fullGame.pgn, analysisJson = fullGame.analysisJson)
                val nodes = parsed.nodes
                val nodeMap = nodes.associateBy { it.id }
                val mainPlayed = nodes.filter { !it.isVariation && it.ply > 0 }
                val phaseStats = AnalysisAccuracyHelper.computePhaseBreakdowns(nodes)
                val turning = mainPlayed
                    .filter { it.quality in listOf(MoveQuality.BLUNDER, MoveQuality.MISTAKE, MoveQuality.BRILLIANT, MoveQuality.GREAT) }
                    .sortedByDescending { if (it.quality in listOf(MoveQuality.BRILLIANT, MoveQuality.GREAT)) 10000 else it.cpLoss }
                    .take(12)
                val (calcW, calcB) = AnalysisAccuracyHelper.computeLichessGameAccuracies(nodes)
                val isOfficialLichess = fullGame.source == "lichess" && AnalysisAccuracyHelper.hasOfficialLichessAnalysis(fullGame.analysisJson)
                val wAcc = if (isOfficialLichess && fullGame.whiteAccuracy != null) fullGame.whiteAccuracy else (calcW ?: fullGame.whiteAccuracy)
                val bAcc = if (isOfficialLichess && fullGame.blackAccuracy != null) fullGame.blackAccuracy else (calcB ?: fullGame.blackAccuracy)
                val counts = mainPlayed.groupingBy { it.quality }.eachCount()
                val deviation = AnalysisAccuracyHelper.detectFirstOpeningDeviation(nodes, openingBookProvider)
                val evaluatedCount = mainPlayed.count { it.evaluation != null }
                val isPersistedFull = mainPlayed.isNotEmpty() && evaluatedCount >= (mainPlayed.size * 0.7f).toInt().coerceAtLeast(1)
                val mistakeSummary = if (isPersistedFull || mainPlayed.any { it.quality == MoveQuality.BLUNDER || it.quality == MoveQuality.MISTAKE }) {
                    MistakeCategorizer.analyzeGameMistakes(fullGame, nodes, includeInaccuracies = includeInacc)
                } else null
                val playerComp = LichessEngineEnhancements.computePlayerComparison(nodes)
                AnalysisUiState(
                    game = fullGame,
                    nodes = nodes,
                    nodeById = nodeMap,
                    currentNodeId = 0,
                    flipped = flip,
                    openingDeviation = deviation,
                    phaseBreakdowns = phaseStats,
                    turningPoints = turning,
                    whiteAccuracyEst = wAcc,
                    blackAccuracyEst = bAcc,
                    fullGameProgress = if (isPersistedFull) 1f else 0f,
                    fullGameStatus = if (isPersistedFull) "Kayıtlı motor analizi yüklendi" else "",
                    qualityCounts = counts,
                    gameMistakeSummary = mistakeSummary,
                    includeInaccuraciesInMistakeSave = includeInacc,
                    mistakesSavedForCurrentGame = alreadySavedMistakes,
                    activeTab = 0,
                    activeMultiPv = sessionFlow.value.engineSettings.safeMultiPv,
                    showMultiPvArrows = _analysis.value.showMultiPvArrows,
                    playerComparison = playerComp
                )
            }
            _analysis.value = computed
            loadDataForCurrentPosition(debounceMs = 0L)
        }
    }

    fun openPositionInAnalysis(fen: String, title: String, flipped: Boolean = false) {
        val board = runCatching { ChessRulesEngine.parseFen(fen) }.getOrNull() ?: return
        val normalizedFen = board.toFen()
        stopAutoPlay()
        fullAnalysisJob?.cancel()
        openGameJob?.cancel()
        cancelTransientPositionJobs()

        val rootNode = MoveNode(
            id = 0,
            parentId = null,
            ply = 0,
            fen = normalizedFen,
            san = "",
            uci = "",
            mover = board.sideToMove.opposite()
        )
        val transientGame = GameSummaryItem(
            id = "pz_eval_${System.currentTimeMillis()}",
            whiteName = title,
            whiteRating = null,
            blackName = if (board.sideToMove == PieceColor.WHITE) "Hamle Beyazda" else "Hamle Siyahta",
            blackRating = null,
            result = "*",
            speed = "Analiz",
            openingName = title,
            eco = null,
            dateMillis = System.currentTimeMillis(),
            pgn = "[FEN \"$normalizedFen\"]\n*",
            source = "puzzle_analysis",
            userColor = if (flipped) PieceColor.BLACK else PieceColor.WHITE
        )
        _analysis.value = AnalysisUiState(
            game = transientGame,
            nodes = listOf(rootNode),
            nodeById = mapOf(0 to rootNode),
            currentNodeId = 0,
            flipped = flipped,
            engineState = EngineUiState.Loading,
            includeInaccuraciesInMistakeSave = _analysis.value.includeInaccuraciesInMistakeSave,
            activeTab = 0,
            liveEngineEnabled = true,
            activeMultiPv = sessionFlow.value.engineSettings.safeMultiPv,
            showMultiPvArrows = _analysis.value.showMultiPvArrows
        )
        loadDataForCurrentPosition(debounceMs = 0L)
    }

    fun ensureAnalysisBoardReady() {
        if (_analysis.value.nodes.isEmpty()) {
            val fresh = GameSummaryItem(
                id = "sandbox_start",
                whiteName = "Beyaz",
                whiteRating = null,
                blackName = "Siyah",
                blackRating = null,
                result = "*",
                speed = "fen",
                openingName = "Başlangıç Pozisyonu",
                eco = null,
                dateMillis = System.currentTimeMillis(),
                pgn = "[Event \"Serbest Analiz\"]\n[Result \"*\"]\n\n*",
                source = "fen"
            )
            openGame(fresh)
        }
    }

    fun toggleLiveEngine() {
        val enableNext = !_analysis.value.liveEngineEnabled
        if (!enableNext) {
            positionFetchJob?.cancel()
            threatJob?.cancel()
            _analysis.update {
                it.copy(
                    liveEngineEnabled = false,
                    engineState = EngineUiState.Idle,
                    showThreat = false,
                    threatLoading = false,
                    threatSan = null,
                    threatUci = null,
                    threatEval = null,
                    threatUnavailableReason = null
                )
            }
        } else {
            _analysis.update { it.copy(liveEngineEnabled = true, engineState = EngineUiState.Loading) }
            loadDataForCurrentPosition(debounceMs = 0L)
        }
    }

    fun reevaluateCurrentPosition() {
        _analysis.update {
            it.copy(
                liveEngineEnabled = true,
                engineState = EngineUiState.Loading,
                previewLineIndex = -1,
                previewStepIndex = -1,
                previewSteps = emptyList()
            )
        }
        loadDataForCurrentPosition(debounceMs = 0L)
    }

    fun toggleShowThreat() {
        val st = _analysis.value
        val nextShow = !st.showThreat
        if (!nextShow) {
            threatJob?.cancel()
            _analysis.update {
                it.copy(
                    showThreat = false,
                    threatLoading = false,
                    threatSan = null,
                    threatUci = null,
                    threatEval = null,
                    threatUnavailableReason = null
                )
            }
            return
        }
        _analysis.update {
            it.copy(
                showThreat = true,
                liveEngineEnabled = true,
                threatLoading = true,
                threatSan = null,
                threatUci = null,
                threatEval = null,
                threatUnavailableReason = null
            )
        }
        if (!st.liveEngineEnabled) {
            loadDataForCurrentPosition(debounceMs = 0L)
        } else {
            fetchThreatForCurrentPosition()
        }
    }

    private fun fetchThreatForCurrentPosition() {
        threatJob?.cancel()
        val st = _analysis.value
        if (!st.showThreat || !st.liveEngineEnabled) return
        val node = st.currentNode ?: return
        val threatFen = buildThreatFen(node.fen)
        if (threatFen == null) {
            _analysis.update {
                it.copy(
                    threatLoading = false,
                    threatSan = null,
                    threatUci = null,
                    threatEval = null,
                    threatUnavailableReason = "Şah çekili durumda tehdit hesaplanamaz"
                )
            }
            return
        }
        threatJob = safeLaunch {
            _analysis.update { it.copy(threatLoading = true, threatUnavailableReason = null) }
            val result = unifiedEngine.evaluateInteractive(threatFen, sessionFlow.value.engineSettings)
            if (_analysis.value.currentNodeId != node.id || !_analysis.value.showThreat || !_analysis.value.liveEngineEnabled) {
                return@safeLaunch
            }
            val top = result.lines.firstOrNull()
            val uci = top?.uciMoves?.firstOrNull()
            val san = top?.sanMoves?.firstOrNull()
            if (top == null || uci.isNullOrBlank()) {
                _analysis.update {
                    it.copy(
                        threatLoading = false,
                        threatSan = null,
                        threatUci = null,
                        threatEval = null,
                        threatUnavailableReason = "Belirgin tehdit bulunamadı"
                    )
                }
            } else {
                _analysis.update {
                    it.copy(
                        threatLoading = false,
                        threatSan = san ?: uci,
                        threatUci = uci,
                        threatEval = top.evaluation,
                        threatUnavailableReason = null
                    )
                }
            }
        }
    }

    fun jumpAdjacentMistake(forward: Boolean) {
        val st = _analysis.value
        val targetId = findAdjacentMistakeNodeId(
            nodes = st.nodes,
            currentNodeId = st.currentNodeId,
            forward = forward,
            includeInaccuracies = st.includeInaccuraciesInMistakeSave
        ) ?: return
        jumpToNode(targetId)
    }

    fun promoteCurrentVariation() {
        val st = _analysis.value
        val cur = st.currentNode ?: return
        if (!cur.isVariation) return
        val updated = promoteVariationToMainLine(st.nodes, cur.id)
        val mainPlayed = updated.filter { !it.isVariation && it.ply > 0 }
        _analysis.update {
            it.copy(
                nodes = updated,
                nodeById = updated.associateBy { n -> n.id },
                qualityCounts = mainPlayed.groupingBy { n -> n.quality }.eachCount(),
                phaseBreakdowns = AnalysisAccuracyHelper.computePhaseBreakdowns(updated),
                openingDeviation = AnalysisAccuracyHelper.detectFirstOpeningDeviation(updated, openingBookProvider)
            )
        }
    }

    fun deleteCurrentVariation() {
        val st = _analysis.value
        val cur = st.currentNode ?: return
        if (!cur.isVariation) return
        val (updated, safeId) = deleteVariationBranch(st.nodes, cur.id)
        _analysis.update {
            it.copy(
                nodes = updated,
                nodeById = updated.associateBy { n -> n.id },
                currentNodeId = safeId,
                previewLineIndex = -1,
                previewStepIndex = -1,
                previewSteps = emptyList()
            )
        }
        loadDataForCurrentPosition(debounceMs = 60L)
    }

    fun previewEngineLineMove(lineIdx: Int, line: EngineLine, moveIdx: Int) {
        val st = _analysis.value
        val cur = st.currentNode ?: return
        if (st.previewLineIndex == lineIdx && st.previewStepIndex == moveIdx) {
            clearEngineLinePreview()
            return
        }
        val steps = buildLinePreviewSteps(cur.fen, line.uciMoves, line.sanMoves)
        if (moveIdx !in steps.indices) return
        _analysis.update {
            it.copy(
                previewLineIndex = lineIdx,
                previewStepIndex = moveIdx,
                previewSteps = steps
            )
        }
    }

    fun clearEngineLinePreview() {
        _analysis.update {
            it.copy(previewLineIndex = -1, previewStepIndex = -1, previewSteps = emptyList())
        }
    }

    fun applyPreviewedMove() {
        val st = _analysis.value
        val step = st.activePreviewStep ?: return
        val firstUci = (st.engineState as? EngineUiState.Available)?.result?.lines
            ?.getOrNull(st.previewLineIndex)?.uciMoves?.take(step.stepIndex + 1).orEmpty()
        clearEngineLinePreview()
        firstUci.forEach { uci ->
            val mv = ChessMove.fromUci(uci) ?: return@forEach
            onBoardMoveAttempt(mv)
        }
    }

    fun toggleAutoPauseOnCritical() {
        _analysis.update { it.copy(autoPauseOnCritical = !it.autoPauseOnCritical, criticalPauseMessage = null) }
    }

    fun dismissCriticalPauseBanner() {
        _analysis.update { it.copy(criticalPauseMessage = null) }
    }

    fun toggleMultiPvArrows() {
        _analysis.update { it.copy(showMultiPvArrows = !it.showMultiPvArrows) }
    }

    fun quickSetMultiPv(pv: Int) {
        val clamped = pv.coerceIn(1, 3)
        val curSettings = sessionFlow.value.engineSettings
        _analysis.update { it.copy(activeMultiPv = clamped, liveEngineEnabled = true) }
        if (curSettings.safeMultiPv != clamped) {
            onUpdateEngineSettings(curSettings.copy(multiPv = clamped))
        } else {
            loadDataForCurrentPosition(debounceMs = 0L)
        }
    }

    fun goDeeperCurrentPosition() {
        val st = _analysis.value
        val node = st.currentNode ?: return
        if (st.isGoingDeeper) return
        val currentDepth = (st.engineState as? EngineUiState.Available)?.result?.depth
            ?: sessionFlow.value.engineSettings.safeDepth
        val targetDepth = (currentDepth + 4).coerceIn(16, 24)

        deepSearchJob?.cancel()
        unifiedEngine.stopActiveSearch()
        deepSearchJob = safeLaunch {
            _analysis.update {
                it.copy(
                    liveEngineEnabled = true,
                    isGoingDeeper = true,
                    previewLineIndex = -1,
                    previewStepIndex = -1,
                    previewSteps = emptyList()
                )
            }
            val deeper = runCatching {
                unifiedEngine.evaluateLocalDeeper(
                    fen = node.fen,
                    settings = sessionFlow.value.engineSettings,
                    targetDepth = targetDepth,
                    onProgress = { partial ->
                        if (_analysis.value.currentNodeId == node.id && _analysis.value.isGoingDeeper) {
                            _analysis.update { cur ->
                                if (cur.currentNodeId == node.id) cur.copy(engineState = EngineUiState.Available(partial))
                                else cur
                            }
                        }
                    }
                )
            }.getOrNull()
            if (_analysis.value.currentNodeId != node.id) {
                _analysis.update { it.copy(isGoingDeeper = false) }
                return@safeLaunch
            }
            if (deeper != null && deeper.lines.isNotEmpty()) {
                _analysis.update { cur ->
                    cur.copy(isGoingDeeper = false, engineState = EngineUiState.Available(deeper))
                }
            } else {
                _analysis.update { it.copy(isGoingDeeper = false) }
            }
        }
    }

    fun togglePracticeVsEngine() {
        val st = _analysis.value
        if (st.isPracticeVsEngine) {
            practiceReplyJob?.cancel()
            _analysis.update {
                it.copy(
                    isPracticeVsEngine = false,
                    practiceThinking = false,
                    practiceUserColor = null,
                    practiceStatus = null
                )
            }
            return
        }
        val node = st.currentNode ?: return
        val board = runCatching { ChessRulesEngine.parseFen(node.fen) }.getOrNull() ?: return
        val userColor = board.sideToMove
        val sideLabel = if (userColor == PieceColor.WHITE) "Beyaz" else "Siyah"
        _analysis.update {
            it.copy(
                isPracticeVsEngine = true,
                practiceThinking = false,
                practiceUserColor = userColor,
                practiceStatus = "Pratik açık ($sideLabel sende) — tahtada hamle yap, motor karşılık versin.",
                previewLineIndex = -1,
                previewStepIndex = -1,
                previewSteps = emptyList()
            )
        }
    }

    fun toggleIncludeInaccuraciesInMistakeSave() {
        val next = !_analysis.value.includeInaccuraciesInMistakeSave
        _analysis.update { it.copy(includeInaccuraciesInMistakeSave = next, mistakesSaveMessage = null) }
        recomputeCurrentGameMistakes(next)
    }

    private fun recomputeCurrentGameMistakes(includeInaccuracies: Boolean) {
        val st = _analysis.value
        val game = st.game ?: return
        if (st.nodes.size <= 1) return
        safeLaunch {
            val summary = withContext(Dispatchers.Default) {
                MistakeCategorizer.analyzeGameMistakes(game, st.nodes, includeInaccuracies = includeInaccuracies)
            }
            _analysis.update { cur ->
                if (cur.game?.id == game.id) cur.copy(gameMistakeSummary = summary) else cur
            }
        }
    }

    fun saveCurrentGameMistakes() {
        val st = _analysis.value
        val game = st.game ?: return
        if (st.isSavingMistakes) return
        safeLaunch {
            _analysis.update { it.copy(isSavingMistakes = true, mistakesSaveMessage = null) }
            val summary = st.gameMistakeSummary ?: withContext(Dispatchers.Default) {
                MistakeCategorizer.analyzeGameMistakes(
                    game = game,
                    nodes = st.nodes,
                    includeInaccuracies = st.includeInaccuraciesInMistakeSave
                )
            }
            if (summary.mistakes.isEmpty()) {
                _analysis.update {
                    it.copy(
                        isSavingMistakes = false,
                        gameMistakeSummary = summary,
                        mistakesSaveMessage = "Bu maçta kaydedilecek soru (?) veya çift soru (??) hatası bulunmadı — harika oyun!"
                    )
                }
                return@safeLaunch
            }
            val savedCount = gameRepo.saveCategorizedMistakesForGame(sessionFlow.value.username, summary)
            _analysis.update {
                it.copy(
                    isSavingMistakes = false,
                    gameMistakeSummary = summary,
                    mistakesSavedForCurrentGame = true,
                    mistakesSaveMessage = "$savedCount kategorize hata Hata Profiline eklendi!"
                )
            }
        }
    }

    fun analyzeFullGame() {
        fullAnalysisJob?.cancel()
        val game = _analysis.value.game
        val initialNodes = _analysis.value.nodes.toMutableList()
        val mainIndices = initialNodes.indices.filter { !initialNodes[it].isVariation && initialNodes[it].ply > 0 }
        if (mainIndices.isEmpty()) return

        fullAnalysisJob = safeLaunch {
            _analysis.update {
                it.copy(
                    isFullGameAnalyzing = true,
                    fullGameProgress = 0f,
                    fullGameStatus = "Açılış kitabı ve hamleler taranıyor…",
                    mistakesSaveMessage = null
                )
            }

            val engineCfg = sessionFlow.value.engineSettings
            val liveThermal = ThermalEngineGovernor.snapshot(appContext)
            onThermalUpdate(liveThermal)
            val singleGameCache = HashMap<String, CloudEvalResult>(mainIndices.size * 2)

            FastGameAnalyzer.analyzeMainLine(
                nodes = initialNodes,
                isBatchMode = false,
                sharedFastCache = singleGameCache,
                hybridNnueEnabled = engineCfg.hybridNnueEnabled,
                adaptiveBudgetEnabled = engineCfg.adaptiveBudgetEnabled,
                thermalBudgetScale = liveThermal.budgetScale,
                callbacks = FastGameAnalyzer.AnalysisCallbacks(
                    isBookMove = { parentFen, playedUci ->
                        openingBookProvider.isBookMove(parentFen, playedUci) ||
                            gameRepo.isKnownBookMove(parentFen, playedUci, sessionFlow.value.accessToken)
                    },
                    lookupCachedCloud = { fen ->
                        runCatching { gameRepo.fetchCloudEvalCached(fen, multiPv = 2).getOrNull() }.getOrNull()
                    },
                    evaluateFast = { fen, nodesBudget, multiPv, preParsed, preLegal ->
                        unifiedEngine.evaluateBatchFast(
                            fen = fen,
                            settings = engineCfg,
                            nodes = nodesBudget,
                            multiPv = multiPv,
                            preParsedState = preParsed,
                            preComputedLegalMoves = preLegal
                        )
                    },
                    evaluateConfirm = { fen, multiPv, preParsed, preLegal ->
                        unifiedEngine.evaluateMistakeConfirm(
                            fen = fen,
                            settings = engineCfg,
                            multiPv = multiPv,
                            preParsedState = preParsed,
                            preComputedLegalMoves = preLegal,
                            confirmNodes = AdaptiveBudgetAllocator.pass2SurgicalNodes(liveThermal.budgetScale, isBatchMode = false),
                            targetDepth = liveThermal.effectivePass2Depth(minDepth = 16, maxDepth = 20)
                        )
                    },
                    isGenuineSacrifice = { pFen, cFen, uci, mover ->
                        AnalysisAccuracyHelper.isGenuineSacrifice(pFen, cFen, uci, mover)
                    },
                    lookupTablebase = { fen ->
                        unifiedEngine.lookupTablebaseIfApplicable(
                            fen = fen,
                            settings = engineCfg,
                            allowNetwork = engineCfg.executionMode != EngineExecutionMode.LOCAL_ONLY
                        )
                    },
                    refereeCrossCheck = { pFen, cFen, uci, mover, drop ->
                        unifiedEngine.crossCheckReferee(
                            parentFen = pFen,
                            childFen = cFen,
                            playedUci = uci,
                            mover = mover,
                            primaryWinDrop = drop,
                            settings = engineCfg,
                            allowNetwork = engineCfg.executionMode != EngineExecutionMode.LOCAL_ONLY
                        )
                    },
                    estimateHumanPolicy = { fen, bestUci ->
                        unifiedEngine.estimateHumanMoveProbability(fen, bestUci, engineCfg)
                    }
                ),
                onPlyProgress = { donePlies, totalPlies, updatedList ->
                    val progress = donePlies.toFloat() / totalPlies.coerceAtLeast(1)
                    val snapshot = updatedList.toList()
                    val nodeMap = snapshot.associateBy { n -> n.id }
                    val (calcW, calcB) = AnalysisAccuracyHelper.computeLichessGameAccuracies(snapshot)
                    val isOfficialLichess = game?.source == "lichess" && AnalysisAccuracyHelper.hasOfficialLichessAnalysis(game.analysisJson)
                    val wAcc = if (isOfficialLichess && game?.whiteAccuracy != null) game.whiteAccuracy else calcW
                    val bAcc = if (isOfficialLichess && game?.blackAccuracy != null) game.blackAccuracy else calcB
                    _analysis.update {
                        it.copy(
                            nodes = snapshot,
                            nodeById = nodeMap,
                            fullGameProgress = progress,
                            fullGameStatus = "$donePlies / $totalPlies hamle analiz edildi",
                            qualityCounts = snapshot.filter { n -> !n.isVariation && n.ply > 0 }.groupingBy { n -> n.quality }.eachCount(),
                            turningPoints = snapshot
                                .filter { n -> n.quality in listOf(MoveQuality.BLUNDER, MoveQuality.MISTAKE, MoveQuality.BRILLIANT, MoveQuality.GREAT) }
                                .sortedByDescending { n -> if (n.quality in listOf(MoveQuality.BRILLIANT, MoveQuality.GREAT)) 10000 else n.cpLoss }
                                .take(12),
                            phaseBreakdowns = AnalysisAccuracyHelper.computePhaseBreakdowns(snapshot),
                            whiteAccuracyEst = wAcc,
                            blackAccuracyEst = bAcc,
                            playerComparison = LichessEngineEnhancements.computePlayerComparison(snapshot)
                        )
                    }
                }
            )

            val finalNodes = initialNodes.toList()
            val (calcFinalW, calcFinalB) = AnalysisAccuracyHelper.computeLichessGameAccuracies(finalNodes)
            val isOfficialLichess = game?.source == "lichess" && AnalysisAccuracyHelper.hasOfficialLichessAnalysis(game.analysisJson)
            val finalWAcc = if (isOfficialLichess && game?.whiteAccuracy != null) game.whiteAccuracy else calcFinalW
            val finalBAcc = if (isOfficialLichess && game?.blackAccuracy != null) game.blackAccuracy else calcFinalB
            if (game != null) {
                gameRepo.persistGameAnalysis(
                    gameId = game.id,
                    nodes = finalNodes,
                    whiteAccuracy = finalWAcc,
                    blackAccuracy = finalBAcc
                )
            }

            val includeInacc = _analysis.value.includeInaccuraciesInMistakeSave
            val mistakeSummary = if (game != null) {
                withContext(Dispatchers.Default) {
                    MistakeCategorizer.analyzeGameMistakes(game, finalNodes, includeInaccuracies = includeInacc)
                }
            } else null

            _analysis.update {
                it.copy(
                    isFullGameAnalyzing = false,
                    fullGameProgress = 1f,
                    fullGameStatus = "Tam maç analizi kalıcı olarak kaydedildi",
                    gameMistakeSummary = mistakeSummary,
                    playerComparison = LichessEngineEnhancements.computePlayerComparison(finalNodes)
                )
            }
        }
    }

    fun setAnalysisTab(tab: Int) {
        _analysis.update { it.copy(activeTab = tab) }
        if (tab == 1) {
            val st = _analysis.value
            val node = st.currentNode ?: return
            if (st.openingState == null && !st.openingLoading) {
                fetchOpening(node.fen, st.openingSource)
            }
        }
    }

    fun toggleFlipBoard() {
        _analysis.update { it.copy(flipped = !it.flipped) }
    }

    fun selectOpeningSource(source: OpeningExplorerSource) {
        _analysis.update {
            it.copy(openingSource = source, openingMastersOnly = source == OpeningExplorerSource.MASTERS)
        }
        val node = _analysis.value.currentNode ?: return
        fetchOpening(node.fen, source)
    }

    fun jumpToNode(nodeId: Int) {
        val cur = _analysis.value
        val target = cur.nodeById[nodeId] ?: return
        if (cur.currentNodeId == nodeId) return
        stopAutoPlay()
        cancelTransientPositionJobs()
        if (target.ply > 0 && target.san.isNotBlank()) {
            ChessSoundEngine.playForSan(target.san)
        } else {
            ChessSoundEngine.play(ChessSoundEvent.MOVE)
        }
        _analysis.update {
            it.copy(
                currentNodeId = nodeId,
                previewLineIndex = -1,
                previewStepIndex = -1,
                previewSteps = emptyList(),
                criticalPauseMessage = null,
                threatSan = null,
                threatUci = null,
                threatEval = null,
                threatUnavailableReason = null
            )
        }
        loadDataForCurrentPosition(debounceMs = 90L)
    }

    fun goFirst() {
        _analysis.value.nodes.firstOrNull()?.let { jumpToNode(it.id) }
    }

    fun goPrev() {
        val cur = _analysis.value.currentNode ?: return
        cur.parentId?.let { jumpToNode(it) }
    }

    fun goNext() {
        val st = _analysis.value
        val cur = st.currentNode ?: return
        val nextId = cur.children.firstOrNull { cid ->
            st.nodeById[cid]?.isVariation == false
        } ?: cur.children.firstOrNull()
        nextId?.let { jumpToNode(it) }
    }

    fun goLast() {
        val lastMain = _analysis.value.nodes.lastOrNull { !it.isVariation } ?: return
        jumpToNode(lastMain.id)
    }

    fun toggleAutoPlay() {
        if (_analysis.value.isAutoPlaying) {
            stopAutoPlay()
        } else {
            _analysis.update { it.copy(isAutoPlaying = true, criticalPauseMessage = null) }
            autoPlayJob = safeLaunch {
                while (_analysis.value.isAutoPlaying) {
                    delay(1200)
                    val st = _analysis.value
                    val cur = st.currentNode ?: break
                    val nextId = cur.children.firstOrNull { cid ->
                        st.nodeById[cid]?.isVariation == false
                    }
                    if (nextId == null) {
                        stopAutoPlay()
                        break
                    }
                    val nextNode = st.nodeById[nextId]
                    cancelTransientPositionJobs()
                    if (nextNode != null && nextNode.san.isNotBlank()) {
                        ChessSoundEngine.playForSan(nextNode.san)
                    }
                    val shouldPause = st.autoPauseOnCritical && nextNode != null &&
                        isCriticalAutoPlayMoment(nextNode, cur.evaluation)
                    val pauseMsg = if (shouldPause && nextNode != null) {
                        val moveNo = (nextNode.ply + 1) / 2
                        val dot = if (nextNode.mover == PieceColor.BLACK) ".." else ""
                        "Kritik an: $moveNo.$dot ${nextNode.san} (${nextNode.quality.turkishLabel})"
                    } else null
                    _analysis.update {
                        it.copy(
                            currentNodeId = nextId,
                            isAutoPlaying = !shouldPause,
                            criticalPauseMessage = pauseMsg,
                            previewLineIndex = -1,
                            previewStepIndex = -1,
                            previewSteps = emptyList()
                        )
                    }
                    loadDataForCurrentPosition(debounceMs = 60L)
                    if (shouldPause) break
                }
            }
        }
    }

    private fun stopAutoPlay() {
        autoPlayJob?.cancel()
        autoPlayJob = null
        _analysis.update { it.copy(isAutoPlaying = false) }
    }

    fun onBoardMoveAttempt(move: ChessMove) {
        applyBoardMoveInternal(move, fromComputerPractice = false)
    }

    private fun applyBoardMoveInternal(move: ChessMove, fromComputerPractice: Boolean) {
        stopAutoPlay()
        val state = _analysis.value
        if (state.isPracticeVsEngine && state.practiceThinking && !fromComputerPractice) return
        val baseNode = state.currentNode ?: return
        val board = runCatching { ChessRulesEngine.parseFen(baseNode.fen) }.getOrNull() ?: return
        val nextBoard = ChessRulesEngine.applyMove(board, move) ?: return
        val san = ChessRulesEngine.toSan(board, move)
        val uci = move.toUci()

        val existingChild = baseNode.children.mapNotNull { cid -> state.nodeById[cid] }
            .firstOrNull { it.uci == uci }
        val targetNodeId: Int
        if (existingChild != null) {
            targetNodeId = existingChild.id
            jumpToNode(existingChild.id)
        } else {
            cancelTransientPositionJobs()
            val newId = (state.nodes.maxOfOrNull { it.id } ?: 0) + 1
            val isVar = baseNode.children.isNotEmpty() || baseNode.isVariation
            val newNode = MoveNode(
                id = newId,
                parentId = baseNode.id,
                ply = baseNode.ply + 1,
                fen = nextBoard.toFen(),
                san = san,
                uci = uci,
                mover = board.sideToMove,
                isVariation = isVar
            )
            val updatedNodes = state.nodes.map {
                if (it.id == baseNode.id) it.copy(children = it.children + newId) else it
            } + newNode

            targetNodeId = newId
            _analysis.update {
                it.copy(
                    nodes = updatedNodes,
                    nodeById = updatedNodes.associateBy { n -> n.id },
                    currentNodeId = newId,
                    previewLineIndex = -1,
                    previewStepIndex = -1,
                    previewSteps = emptyList(),
                    criticalPauseMessage = null,
                    isGoingDeeper = false
                )
            }
            loadDataForCurrentPosition(debounceMs = 0L)
        }

        val afterState = _analysis.value
        if (afterState.isPracticeVsEngine && !fromComputerPractice) {
            schedulePracticeComputerReply(nextBoard, targetNodeId)
        }
    }

    private fun schedulePracticeComputerReply(boardAfterUserMove: BoardState, expectedNodeId: Int) {
        practiceReplyJob?.cancel()
        val legalReplies = ChessRulesEngine.generateLegalMoves(boardAfterUserMove)
        if (legalReplies.isEmpty()) {
            val inCheck = ChessRulesEngine.isInCheck(boardAfterUserMove, boardAfterUserMove.sideToMove)
            val msg = if (inCheck) "Şah Mat! Tebrikler, pratik konumunu kazandın." else "Pat — oyun berabere bitti."
            _analysis.update { it.copy(practiceThinking = false, practiceStatus = msg) }
            return
        }
        val fenToReply = boardAfterUserMove.toFen()
        practiceReplyJob = safeLaunch {
            _analysis.update { it.copy(practiceThinking = true, practiceStatus = "Motor yanıt düşünüyor…") }
            delay(220L)
            val eval = unifiedEngine.evaluatePracticeReply(fenToReply, sessionFlow.value.engineSettings)
            if (_analysis.value.currentNodeId != expectedNodeId || !_analysis.value.isPracticeVsEngine) {
                _analysis.update { it.copy(practiceThinking = false) }
                return@safeLaunch
            }
            val replyUci = eval.lines.firstOrNull()?.uciMoves?.firstOrNull()
            val replyMove = replyUci?.let { ChessMove.fromUci(it) } ?: legalReplies.first()
            val replySan = runCatching { ChessRulesEngine.toSan(boardAfterUserMove, replyMove) }.getOrDefault(replyMove.toUci())
            _analysis.update { it.copy(practiceThinking = false, practiceStatus = "Motor oynadı: $replySan • Sıra sende") }
            applyBoardMoveInternal(replyMove, fromComputerPractice = true)
            val curFen = _analysis.value.currentNode?.fen
            val postBoard = curFen?.let { runCatching { ChessRulesEngine.parseFen(it) }.getOrNull() }
            if (postBoard != null && ChessRulesEngine.generateLegalMoves(postBoard).isEmpty()) {
                val mated = ChessRulesEngine.isInCheck(postBoard, postBoard.sideToMove)
                _analysis.update {
                    it.copy(
                        practiceStatus = if (mated) "Şah Mat — Motor kazandı ($replySan)." else "Pat — berabere ($replySan)."
                    )
                }
            }
        }
    }

    fun returnToMainLine() {
        val st = _analysis.value
        val lastMain = st.nodeById[0] ?: st.nodes.firstOrNull() ?: return
        var node: MoveNode? = st.currentNode
        var guard = 0
        while (node != null && node.isVariation && guard++ < 512) {
            node = node.parentId?.let { pid -> st.nodeById[pid] }
        }
        jumpToNode(node?.id ?: lastMain.id)
    }

    fun tryUciMoveOnBoard(uci: String) {
        val move = ChessMove.fromUci(uci) ?: return
        onBoardMoveAttempt(move)
    }

    private fun loadDataForCurrentPosition(debounceMs: Long = 90L) {
        positionFetchJob?.cancel()
        unifiedEngine.stopActiveSearch()
        val node = _analysis.value.currentNode ?: return
        val openingSrc = _analysis.value.openingSource
        fetchTablebaseForNodeIfEndgame(node.id, node.fen)

        positionFetchJob = safeLaunch {
            if (debounceMs > 0L) delay(debounceMs)
            if (_analysis.value.currentNodeId != node.id) return@safeLaunch

            if (!_analysis.value.liveEngineEnabled) {
                if (node.ply <= 30 || _analysis.value.activeTab == 1) {
                    fetchOpening(node.fen, openingSrc)
                } else {
                    openingFetchJob?.cancel()
                    _analysis.update { it.copy(openingState = null, openingLoading = false, openingError = null) }
                }
                return@safeLaunch
            }

            _analysis.update {
                it.copy(
                    engineState = EngineUiState.Loading,
                    isGoingDeeper = false,
                    activeMultiPv = sessionFlow.value.engineSettings.safeMultiPv
                )
            }
            val eval = unifiedEngine.evaluateInteractive(
                fen = node.fen,
                settings = sessionFlow.value.engineSettings,
                onProgress = { partial ->
                    if (_analysis.value.currentNodeId == node.id && _analysis.value.liveEngineEnabled) {
                        _analysis.update { cur ->
                            if (cur.currentNodeId == node.id) cur.copy(engineState = EngineUiState.Available(partial))
                            else cur
                        }
                    }
                }
            )
            if (_analysis.value.currentNodeId != node.id || !_analysis.value.liveEngineEnabled) return@safeLaunch

            if (eval.lines.isEmpty()) {
                _analysis.update { it.copy(engineState = EngineUiState.NotInCloud) }
            } else {
                val best = eval.lines.first()
                val bestUci = best.uciMoves.firstOrNull()
                val bestSan = best.sanMoves.firstOrNull()
                var updatedNodesSnapshot: List<MoveNode>? = null
                var nodePersistedDataChanged = false
                _analysis.update { st ->
                    val existingNode = st.nodeById[node.id]
                    val existingIsLichess = existingNode?.evaluation?.sourceLabel?.contains("Lichess", ignoreCase = true) == true
                    val finalEval = if (existingIsLichess) existingNode.evaluation else best.evaluation
                    val needsNodeUpdate = existingNode != null && (
                        existingNode.evaluation != finalEval ||
                            (existingNode.bestMoveUci == null && bestUci != null) ||
                            (existingNode.bestMoveSan == null && bestSan != null)
                        )
                    if (!needsNodeUpdate) {
                        st.copy(engineState = EngineUiState.Available(eval))
                    } else {
                        nodePersistedDataChanged = existingNode.evaluation == null || existingNode.bestMoveUci == null
                        val updated = st.nodes.map { n ->
                            if (n.id == node.id) {
                                val parentNode = n.parentId?.let { pid -> st.nodeById[pid] }
                                val parentEval = parentNode?.evaluation
                                val sameSource = parentEval != null &&
                                    finalEval != null &&
                                    parentEval.sourceLabel == finalEval.sourceLabel &&
                                    !parentEval.sourceLabel.equals("Başlangıç", ignoreCase = true)
                                val cls = if (n.quality == MoveQuality.UNKNOWN && n.ply > 0 && sameSource) {
                                    Evaluation.classifyMove(
                                        mover = n.mover,
                                        before = parentEval,
                                        after = finalEval,
                                        matchesBestUci = (parentNode.bestMoveUci != null && n.uci == parentNode.bestMoveUci),
                                        lichessJudgment = n.lichessJudgment
                                    )
                                } else {
                                    n.quality to n.cpLoss
                                }
                                n.copy(
                                    evaluation = finalEval,
                                    quality = cls.first,
                                    cpLoss = cls.second,
                                    bestMoveUci = n.bestMoveUci ?: bestUci,
                                    bestMoveSan = n.bestMoveSan ?: bestSan,
                                    bestLineUci = n.bestLineUci.ifEmpty { best.uciMoves }
                                )
                            } else n
                        }
                        updatedNodesSnapshot = updated
                        st.copy(
                            nodes = updated,
                            nodeById = updated.associateBy { n -> n.id },
                            engineState = EngineUiState.Available(eval)
                        )
                    }
                }

                val activeGame = _analysis.value.game
                val snapshotToSave = updatedNodesSnapshot
                if (nodePersistedDataChanged &&
                    activeGame != null &&
                    activeGame.source != "puzzle_analysis" &&
                    !node.isVariation &&
                    snapshotToSave != null &&
                    !_analysis.value.isFullGameAnalyzing
                ) {
                    gameRepo.persistGameAnalysis(
                        gameId = activeGame.id,
                        nodes = snapshotToSave,
                        whiteAccuracy = null,
                        blackAccuracy = null
                    )
                }
            }

            if (_analysis.value.showThreat && _analysis.value.liveEngineEnabled) {
                fetchThreatForCurrentPosition()
            }

            if (node.ply <= 30 || _analysis.value.activeTab == 1) {
                fetchOpening(node.fen, openingSrc)
            } else {
                openingFetchJob?.cancel()
                _analysis.update { it.copy(openingState = null, openingLoading = false, openingError = null) }
            }
        }
    }

    private fun fetchOpening(fen: String, source: OpeningExplorerSource) {
        openingFetchJob?.cancel()
        if (source == OpeningExplorerSource.PERSONAL) {
            openingFetchJob = safeLaunch {
                _analysis.update { it.copy(openingLoading = true, openingError = null) }
                val res = withContext(Dispatchers.Default) {
                    PersonalOpeningExplorer.lookup(fen, gamesFlow.value)
                }
                _analysis.update { it.copy(openingState = res, openingLoading = false, openingError = null) }
            }
            return
        }
        val masters = source == OpeningExplorerSource.MASTERS
        val token = sessionFlow.value.accessToken
        openingFetchJob = safeLaunch {
            _analysis.update { it.copy(openingLoading = true, openingError = null) }
            gameRepo.fetchOpeningExplorer(fen, masters, token)
                .onSuccess { res ->
                    _analysis.update { it.copy(openingState = res, openingLoading = false, openingError = null) }
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    _analysis.update { it.copy(openingState = null, openingLoading = false, openingError = err.localizedMessage) }
                }
        }
    }

    private fun fetchTablebaseForNodeIfEndgame(nodeId: Int, fen: String) {
        tablebaseJob?.cancel()
        if (LichessEngineEnhancements.countPiecesInFen(fen) > 7) {
            if (_analysis.value.tablebaseResult != null || _analysis.value.tablebaseLoading) {
                _analysis.update { it.copy(tablebaseLoading = false, tablebaseResult = null) }
            }
            return
        }
        tablebaseJob = safeLaunch {
            _analysis.update { it.copy(tablebaseLoading = true, tablebaseResult = null) }
            val res = gameRepo.fetchTablebase(fen).getOrNull()
            if (_analysis.value.currentNodeId == nodeId) {
                _analysis.update { it.copy(tablebaseLoading = false, tablebaseResult = res) }
            }
        }
    }

    fun jumpToOpeningDeviation() {
        val dev = _analysis.value.openingDeviation ?: return
        jumpToNode(dev.nodeId)
    }

    fun playBookMoveAtDeviation(uci: String) {
        val dev = _analysis.value.openingDeviation ?: return
        val devNode = _analysis.value.nodeById[dev.nodeId] ?: return
        val parentId = devNode.parentId ?: return
        jumpToNode(parentId)
        tryUciMoveOnBoard(uci)
    }

    fun exportCurrentGamePgn(): String {
        val state = _analysis.value
        val g = state.game ?: return ""
        val headers = mapOf(
            "Event" to (g.openingName ?: "ChessLens"),
            "White" to g.whiteName,
            "Black" to g.blackName,
            "Result" to g.result
        )
        return PgnParser.exportToPgn(headers, state.nodes, g.result)
    }
}
