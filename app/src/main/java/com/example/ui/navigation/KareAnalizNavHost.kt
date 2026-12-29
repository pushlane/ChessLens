package com.example.ui.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.components.ActionTooltipBox
import com.example.ui.components.AnimatedNavIcon
import com.example.ui.screens.AnalysisScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.GamesScreen
import com.example.ui.screens.ProfilePuzzlesScreen
import com.example.ui.screens.RepertoireStudioScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.AppMotion
import com.example.ui.theme.LichessBg
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessNavBar
import com.example.ui.theme.LichessRoseAccent
import com.example.ui.theme.LichessRoseContainer
import com.example.ui.theme.NotoSansFontFamily
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.AppViewModel
import com.example.ui.viewmodel.BatchAnalysisController
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

const val ROUTE_AUTH = "auth"
const val ROUTE_GAMES = "games"
const val ROUTE_ANALYSIS = "analysis"
const val ROUTE_REPERTOIRE = "repertoire"
const val ROUTE_PROFILE = "profile"
const val ROUTE_SETTINGS = "settings"

@Immutable
private data class NavDest(
    val route: String,
    val label: String,
    val tooltipDesc: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val MAIN_DESTINATIONS = listOf(
    NavDest(ROUTE_GAMES, "Oyunlar", "Lichess son 500 maçı listeler, toplu analiz ve PGN/FEN içe aktarma sunar.", Icons.Filled.LibraryBooks, Icons.Outlined.LibraryBooks),
    NavDest(ROUTE_ANALYSIS, "Analiz", "Canlı satranç motoru, açılış gezgini ve tam maç analiz tahtasını açar.", Icons.Filled.Analytics, Icons.Outlined.Analytics),
    NavDest(ROUTE_REPERTOIRE, "Kaşif", "Lichess en çok kazandıran açılışları ve tuzak tarayıcıyı açar.", Icons.Filled.Explore, Icons.Outlined.Explore),
    NavDest(ROUTE_PROFILE, "Profil", "Hata Profili, 3'lü Evre Karneleri, Açılış Özeti ve PDF Raporu merkezini açar.", Icons.Filled.Person, Icons.Outlined.Person)
)

/** Isolated keep-screen-on effect so batch analysis ticks never recompose the root Scaffold/NavBar. */
@Composable
private fun BatchKeepScreenOnEffect(batchController: BatchAnalysisController) {
    val isRunningFlow = remember(batchController) {
        batchController.batchAnalysis.map { it.isRunning }.distinctUntilChanged()
    }
    val initialIsRunning = remember(batchController) { batchController.batchAnalysis.value.isRunning }
    val isRunning by isRunningFlow.collectAsStateWithLifecycle(initialValue = initialIsRunning)
    val rootView = LocalView.current
    DisposableEffect(isRunning) {
        val previous = rootView.keepScreenOn
        if (isRunning) rootView.keepScreenOn = true
        onDispose { rootView.keepScreenOn = previous }
    }
}

@Composable
fun KareAnalizApp(viewModel: AppViewModel) {
    val navController = rememberNavController()
    val haptic = LocalHapticFeedback.current

    val gamesSession = viewModel.gamesSession
    val analysisCtrl = viewModel.analysisController
    val batchCtrl = viewModel.batchController
    val mistakeCtrl = viewModel.mistakeProfile
    val puzzlesSettingsCtrl = viewModel.puzzlesAndSettings
    val studio = viewModel.repertoireStudio

    BatchKeepScreenOnEffect(batchController = batchCtrl)

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination
    val showChrome = currentDest?.route != ROUTE_AUTH

    val startDest = remember(gamesSession) {
        if (gamesSession.session.value.hasActiveUser) ROUTE_GAMES else ROUTE_AUTH
    }

    val navigateToTab = remember(navController, analysisCtrl, haptic) {
        { destRoute: String ->
            val currentRoute = navController.currentBackStackEntry?.destination?.route
            if (currentRoute != destRoute) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            if (destRoute == ROUTE_ANALYSIS) analysisCtrl.ensureAnalysisBoardReady()
            if (destRoute == ROUTE_GAMES) {
                val popped = navController.popBackStack(ROUTE_GAMES, inclusive = false)
                if (!popped) {
                    navController.navigate(ROUTE_GAMES) {
                        popUpTo(0) { inclusive = false }
                        launchSingleTop = true
                    }
                }
            } else if (currentRoute != destRoute) {
                val hasGamesInStack = runCatching { navController.getBackStackEntry(ROUTE_GAMES) }.isSuccess
                navController.navigate(destRoute) {
                    if (hasGamesInStack) {
                        popUpTo(ROUTE_GAMES) {
                            inclusive = false
                            saveState = false
                        }
                    } else {
                        popUpTo(0) { inclusive = false }
                    }
                    launchSingleTop = true
                    restoreState = false
                }
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp
        val navLabelFontSize = if (maxWidth < 380.dp) 10.5.sp else 11.sp

        Scaffold(
            containerColor = LichessBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (showChrome && !useRail) {
                    Column {
                        HorizontalDivider(thickness = 0.8.dp, color = LichessBorder)
                        NavigationBar(
                            containerColor = LichessNavBar,
                            tonalElevation = 0.dp,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            val navColors = NavigationBarItemDefaults.colors(
                                selectedIconColor = LichessRoseAccent,
                                selectedTextColor = TextPrimary,
                                indicatorColor = LichessRoseContainer,
                                unselectedIconColor = TextMuted,
                                unselectedTextColor = TextMuted
                            )
                            MAIN_DESTINATIONS.forEach { dest ->
                                val selected = currentDest?.hierarchy?.any { it.route == dest.route } == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToTab(dest.route) },
                                    colors = navColors,
                                    alwaysShowLabel = true,
                                    icon = {
                                        ActionTooltipBox(title = dest.label, description = dest.tooltipDesc) {
                                            AnimatedNavIcon(
                                                selected = selected,
                                                selectedIcon = dest.selectedIcon,
                                                unselectedIcon = dest.unselectedIcon,
                                                contentDescription = dest.label
                                            )
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = dest.label,
                                            fontFamily = NotoSansFontFamily,
                                            fontSize = navLabelFontSize,
                                            lineHeight = 13.sp,
                                            letterSpacing = (-0.2).sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showChrome && useRail) {
                    NavigationRail(containerColor = LichessNavBar) {
                        val railColors = NavigationRailItemDefaults.colors(
                            selectedIconColor = LichessRoseAccent,
                            selectedTextColor = TextPrimary,
                            indicatorColor = LichessRoseContainer,
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted
                        )
                        MAIN_DESTINATIONS.forEach { dest ->
                            val selected = currentDest?.hierarchy?.any { it.route == dest.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                colors = railColors,
                                icon = {
                                    ActionTooltipBox(title = dest.label, description = dest.tooltipDesc) {
                                        AnimatedNavIcon(
                                            selected = selected,
                                            selectedIcon = dest.selectedIcon,
                                            unselectedIcon = dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        text = dest.label,
                                        fontFamily = NotoSansFontFamily,
                                        fontSize = 11.sp,
                                        lineHeight = 13.sp,
                                        letterSpacing = (-0.15).sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                    VerticalDivider(thickness = 0.8.dp, color = LichessBorder)
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = startDest,
                        enterTransition = {
                            if (targetState.destination.route == ROUTE_ANALYSIS) {
                                slideInHorizontally(AppMotion.NavSlideTween) { it } +
                                    fadeIn(AppMotion.FastFadeTween)
                            } else {
                                fadeIn(AppMotion.FastFadeTween) +
                                    scaleIn(initialScale = 0.97f, animationSpec = AppMotion.FastFadeTween)
                            }
                        },
                        exitTransition = {
                            if (targetState.destination.route == ROUTE_ANALYSIS) {
                                slideOutHorizontally(AppMotion.NavSlideTween) { -it / 4 } +
                                    fadeOut(AppMotion.MediumExitTween)
                            } else {
                                fadeOut(AppMotion.QuickExitTween)
                            }
                        },
                        popEnterTransition = {
                            if (initialState.destination.route == ROUTE_ANALYSIS) {
                                slideInHorizontally(AppMotion.NavSlideTween) { -it / 4 } +
                                    fadeIn(AppMotion.FastFadeTween)
                            } else {
                                fadeIn(AppMotion.FastFadeTween)
                            }
                        },
                        popExitTransition = {
                            if (initialState.destination.route == ROUTE_ANALYSIS) {
                                slideOutHorizontally(AppMotion.NavSlideTween) { it } +
                                    fadeOut(AppMotion.FastFadeTween)
                            } else {
                                fadeOut(AppMotion.QuickExitTween)
                            }
                        }
                    ) {
                        composable(ROUTE_AUTH) {
                            val hasUserFlow = remember(gamesSession) {
                                gamesSession.session.map { it.hasActiveUser }.distinctUntilChanged()
                            }
                            val initialHasUser = remember(gamesSession) { gamesSession.session.value.hasActiveUser }
                            val hasActiveUser by hasUserFlow.collectAsStateWithLifecycle(initialValue = initialHasUser)
                            val gamesUi by gamesSession.gamesUi.collectAsStateWithLifecycle()

                            LaunchedEffect(hasActiveUser) {
                                if (hasActiveUser) {
                                    navController.navigate(ROUTE_GAMES) {
                                        popUpTo(ROUTE_AUTH) { inclusive = true }
                                    }
                                }
                            }
                            AuthScreen(
                                isLoading = gamesUi.isRefreshing,
                                errorMessage = gamesUi.authError,
                                onLichessOAuthClick = gamesSession::startLichessOAuth,
                                onPublicLookup = { user ->
                                    gamesSession.loginWithPublicUsername(user) {
                                        navController.navigate(ROUTE_GAMES) {
                                            popUpTo(ROUTE_AUTH) { inclusive = true }
                                        }
                                    }
                                },
                                onQuickAnalyze = {
                                    analysisCtrl.ensureAnalysisBoardReady()
                                    navController.navigate(ROUTE_ANALYSIS) {
                                        popUpTo(ROUTE_AUTH) { inclusive = true }
                                    }
                                }
                            )
                        }

                        composable(ROUTE_GAMES) {
                            val userMetaFlow = remember(gamesSession) {
                                gamesSession.session.map { it.username to it.isAuthenticatedOAuth }.distinctUntilChanged()
                            }
                            val initialMeta = remember(gamesSession) {
                                val s = gamesSession.session.value
                                s.username to s.isAuthenticatedOAuth
                            }
                            val userMeta by userMetaFlow.collectAsStateWithLifecycle(initialValue = initialMeta)
                            val games by gamesSession.gameListItems.collectAsStateWithLifecycle()
                            val gamesUi by gamesSession.gamesUi.collectAsStateWithLifecycle()
                            val batchAnalysis by batchCtrl.batchAnalysis.collectAsStateWithLifecycle()

                            GamesScreen(
                                username = userMeta.first,
                                isOAuth = userMeta.second,
                                games = games,
                                uiState = gamesUi,
                                batchAnalysis = batchAnalysis,
                                onRefresh = { gamesSession.refreshGames(maxGames = 500, forceFullSync = false) },
                                onForceFullSync = { gamesSession.refreshGames(maxGames = 500, forceFullSync = true) },
                                onFilterChange = gamesSession::updateGamesFilter,
                                onSelectGame = { g ->
                                    analysisCtrl.openGame(g)
                                    navController.navigate(ROUTE_ANALYSIS) { launchSingleTop = true }
                                },
                                onDeleteGame = gamesSession::deleteGame,
                                onImportPgn = { raw ->
                                    gamesSession.importPgn(raw) {
                                        navController.navigate(ROUTE_ANALYSIS) { launchSingleTop = true }
                                    }
                                },
                                onImportFen = { raw ->
                                    gamesSession.importFen(raw) {
                                        navController.navigate(ROUTE_ANALYSIS) { launchSingleTop = true }
                                    }
                                },
                                onImportGameUrl = { raw ->
                                    gamesSession.importLichessGameUrl(raw) {
                                        navController.navigate(ROUTE_ANALYSIS) { launchSingleTop = true }
                                    }
                                },
                                onImportStudy = { raw ->
                                    gamesSession.importStudyUrl(raw) {
                                        navController.navigate(ROUTE_ANALYSIS) { launchSingleTop = true }
                                    }
                                },
                                onClearImportMsg = gamesSession::clearImportMessage,
                                onStartBatchAnalysis = { games, preset, order, forceRescan ->
                                    batchCtrl.startBatchAnalysis(games, preset, order, forceRescan)
                                },
                                onCancelBatchAnalysis = batchCtrl::cancelBatchAnalysis,
                                onDismissBatchBanner = batchCtrl::dismissBatchAnalysisBanner,
                                onOpenSettings = {
                                    navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true }
                                }
                            )
                        }

                        composable(ROUTE_ANALYSIS) {
                            val analysis by analysisCtrl.analysis.collectAsStateWithLifecycle()
                            val analysisMetaFlow = remember(gamesSession) {
                                gamesSession.session
                                    .map { it.showCoordinates to it.engineSettings }
                                    .distinctUntilChanged()
                            }
                            val initialAnalysisMeta = remember(gamesSession) {
                                val s = gamesSession.session.value
                                s.showCoordinates to s.engineSettings
                            }
                            val analysisMeta by analysisMetaFlow.collectAsStateWithLifecycle(initialValue = initialAnalysisMeta)

                            AnalysisScreen(
                                state = analysis,
                                showCoordinates = analysisMeta.first,
                                engineSettings = analysisMeta.second,
                                onBack = { navigateToTab(ROUTE_GAMES) },
                                onMoveAttempt = analysisCtrl::onBoardMoveAttempt,
                                onFirst = analysisCtrl::goFirst,
                                onPrev = analysisCtrl::goPrev,
                                onToggleAutoPlay = analysisCtrl::toggleAutoPlay,
                                onNext = analysisCtrl::goNext,
                                onLast = analysisCtrl::goLast,
                                onFlip = analysisCtrl::toggleFlipBoard,
                                onJumpToNode = analysisCtrl::jumpToNode,
                                onSelectTab = analysisCtrl::setAnalysisTab,
                                onTryMoveUci = analysisCtrl::tryUciMoveOnBoard,
                                onReturnMainLine = analysisCtrl::returnToMainLine,
                                onSelectOpeningSource = analysisCtrl::selectOpeningSource,
                                onAnalyzeFullGame = analysisCtrl::analyzeFullGame,
                                onExportPgn = analysisCtrl::exportCurrentGamePgn,
                                onJumpToOpeningDeviation = analysisCtrl::jumpToOpeningDeviation,
                                onPlayBookMoveAtDeviation = analysisCtrl::playBookMoveAtDeviation,
                                onSaveGameMistakes = analysisCtrl::saveCurrentGameMistakes,
                                onToggleIncludeInaccuracies = analysisCtrl::toggleIncludeInaccuraciesInMistakeSave,
                                onToggleLiveEngine = analysisCtrl::toggleLiveEngine,
                                onReevaluatePosition = analysisCtrl::reevaluateCurrentPosition,
                                onToggleShowThreat = analysisCtrl::toggleShowThreat,
                                onJumpPrevMistake = { analysisCtrl.jumpAdjacentMistake(forward = false) },
                                onJumpNextMistake = { analysisCtrl.jumpAdjacentMistake(forward = true) },
                                onPromoteVariation = analysisCtrl::promoteCurrentVariation,
                                onDeleteVariation = analysisCtrl::deleteCurrentVariation,
                                onPreviewEngineLineMove = analysisCtrl::previewEngineLineMove,
                                onClearEngineLinePreview = analysisCtrl::clearEngineLinePreview,
                                onApplyPreviewedMove = analysisCtrl::applyPreviewedMove,
                                onToggleAutoPauseCritical = analysisCtrl::toggleAutoPauseOnCritical,
                                onDismissCriticalPause = analysisCtrl::dismissCriticalPauseBanner,
                                onSelectMultiPv = analysisCtrl::quickSetMultiPv,
                                onToggleMultiPvArrows = analysisCtrl::toggleMultiPvArrows,
                                onGoDeeper = analysisCtrl::goDeeperCurrentPosition,
                                onTogglePracticeVsEngine = analysisCtrl::togglePracticeVsEngine,
                                onOpenSettings = {
                                    navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true }
                                }
                            )
                        }

                        composable(ROUTE_REPERTOIRE) {
                            val repState by studio.state.collectAsStateWithLifecycle()
                            val repMetaFlow = remember(gamesSession) {
                                gamesSession.session
                                    .map { it.showCoordinates to it.isAuthenticatedOAuth }
                                    .distinctUntilChanged()
                            }
                            val initialRepMeta = remember(gamesSession) {
                                val s = gamesSession.session.value
                                s.showCoordinates to s.isAuthenticatedOAuth
                            }
                            val repMeta by repMetaFlow.collectAsStateWithLifecycle(initialValue = initialRepMeta)

                            RepertoireStudioScreen(
                                state = repState,
                                showCoordinates = repMeta.first,
                                isOAuth = repMeta.second,
                                onEnsureInitialized = studio::ensureInitialized,
                                onSetPerspectiveColor = studio::setPerspectiveColor,
                                onPlayMove = studio::playMove,
                                onPlayMoveUci = studio::playMoveUci,
                                onJumpToPly = studio::jumpToPly,
                                onStepBack = studio::stepBack,
                                onStepForward = studio::stepForward,
                                onResetToStart = studio::resetToStart,
                                onToggleFlip = studio::toggleFlipBoard,
                                onSetExplorerMasters = studio::setExplorerMasters,
                                onToggleRating = studio::toggleRatingBracket,
                                onToggleSpeed = studio::toggleSpeed,
                                onSetSortMode = studio::setSortMode,
                                onToggleHideRareBlunders = studio::toggleHideRareBlunders,
                                onWidenFilters = studio::widenFiltersAndRetry,
                                onRetryExplorer = { studio.refreshExplorer(debounceMs = 0L) },
                                onScanTraps = studio::scanHumanTraps,
                                onEvaluateEngine = studio::evaluateCurrentPositionWithEngine,
                                onOpenInAnalysis = { fen, title, flipped ->
                                    analysisCtrl.openPositionInAnalysis(fen, title, flipped)
                                    navigateToTab(ROUTE_ANALYSIS)
                                },
                                onOpenSettings = {
                                    navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true }
                                },
                                onClearStatus = studio::clearStatusMessage
                            )
                        }

                        composable(ROUTE_PROFILE) {
                            val savedMistakes by mistakeCtrl.savedMistakes.collectAsStateWithLifecycle()
                            val playerInsights by mistakeCtrl.playerInsights.collectAsStateWithLifecycle()
                            val lichessStats by mistakeCtrl.lichessStats.collectAsStateWithLifecycle()
                            val sessionSnap by gamesSession.session.collectAsStateWithLifecycle()

                            ProfilePuzzlesScreen(
                                savedMistakes = savedMistakes,
                                playerInsights = playerInsights,
                                lichessStats = lichessStats,
                                username = sessionSnap.username,
                                pieceSet = sessionSnap.pieceSet,
                                targetElo = sessionSnap.targetElo,
                                onDeleteSavedMistake = mistakeCtrl::deleteSavedMistake,
                                onClearSavedMistakes = mistakeCtrl::clearAllSavedMistakes,
                                onTagMistakeCognitive = mistakeCtrl::updateMistakeCognitiveTag,
                                onRecordSrsAttempt = mistakeCtrl::recordSpacedRepetitionAttempt,
                                onUpdateTargetElo = puzzlesSettingsCtrl::setTargetElo,
                                onEvaluateMistakeMove = mistakeCtrl::evaluateMistakePracticeMove,
                                onVerifyMistakePuzzle = mistakeCtrl::verifyAndHealMistakePuzzle,
                                onOpenInAnalysis = { fen, title, flipped ->
                                    analysisCtrl.openPositionInAnalysis(fen, title, flipped)
                                    navigateToTab(ROUTE_ANALYSIS)
                                },
                                onOpenGameInAnalysis = { gameId ->
                                    val found = gamesSession.games.value.firstOrNull { it.id == gameId }
                                    if (found != null) {
                                        analysisCtrl.openGame(found)
                                        navigateToTab(ROUTE_ANALYSIS)
                                    }
                                },
                                onExploreOpening = { uciMoves, color ->
                                    if (uciMoves.isNotEmpty()) {
                                        studio.playMoveSequenceFromStart(uciMoves, perspectiveColor = color)
                                    }
                                    navigateToTab(ROUTE_REPERTOIRE)
                                },
                                onOpenSettings = {
                                    navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true }
                                }
                            )
                        }

                        composable(ROUTE_SETTINGS) {
                            val session by gamesSession.session.collectAsStateWithLifecycle()
                            val installedModels by puzzlesSettingsCtrl.installedModels.collectAsStateWithLifecycle()
                            val modelDownloadState by puzzlesSettingsCtrl.modelDownloadState.collectAsStateWithLifecycle()
                            val engineTestResult by puzzlesSettingsCtrl.engineTestResult.collectAsStateWithLifecycle()
                            val engineImportFeedback by puzzlesSettingsCtrl.engineImportFeedback.collectAsStateWithLifecycle()
                            val cpuSimdProfile by puzzlesSettingsCtrl.cpuSimdProfile.collectAsStateWithLifecycle()
                            val thermalSnapshot by puzzlesSettingsCtrl.thermalSnapshot.collectAsStateWithLifecycle()
                            val polyglotStatus by puzzlesSettingsCtrl.polyglotStatus.collectAsStateWithLifecycle()
                            val syzygyStatus by puzzlesSettingsCtrl.syzygyStatus.collectAsStateWithLifecycle()
                            val diskCacheCount by puzzlesSettingsCtrl.diskCacheCount.collectAsStateWithLifecycle()
                            val cleanableCacheBytes by puzzlesSettingsCtrl.cleanableCacheBytes.collectAsStateWithLifecycle()
                            val stockfishTelemetry by puzzlesSettingsCtrl.stockfishTelemetry.collectAsStateWithLifecycle()
                            val onnxBackendReport by puzzlesSettingsCtrl.onnxBackendReport.collectAsStateWithLifecycle()
                            val hardwareBenchmark by puzzlesSettingsCtrl.hardwareBenchmark.collectAsStateWithLifecycle()

                            SettingsScreen(
                                session = session,
                                installedModels = installedModels,
                                modelDownloadState = modelDownloadState,
                                engineTestResult = engineTestResult,
                                engineImportFeedback = engineImportFeedback,
                                onSelectBoardTheme = puzzlesSettingsCtrl::setBoardTheme,
                                onSelectPieceSet = puzzlesSettingsCtrl::setPieceSet,
                                onToggleCoordinates = puzzlesSettingsCtrl::setShowCoordinates,
                                onUpdateBoardInteraction = puzzlesSettingsCtrl::updateBoardInteraction,
                                onUpdateEngineSettings = puzzlesSettingsCtrl::updateEngineSettings,
                                onDownloadCatalogModel = puzzlesSettingsCtrl::downloadCatalogModel,
                                onCancelModelDownload = puzzlesSettingsCtrl::cancelModelDownload,
                                onDeleteInstalledModel = puzzlesSettingsCtrl::deleteInstalledModel,
                                onImportLocalModelUri = puzzlesSettingsCtrl::importLocalEngineModel,
                                onRunEngineTest = puzzlesSettingsCtrl::runEngineSelfTest,
                                onClearEngineFeedback = puzzlesSettingsCtrl::clearEngineImportFeedback,
                                cpuSimdProfile = cpuSimdProfile,
                                thermalSnapshot = thermalSnapshot,
                                polyglotStatus = polyglotStatus,
                                syzygyStatus = syzygyStatus,
                                diskCacheCount = diskCacheCount,
                                cleanableCacheBytes = cleanableCacheBytes,
                                onApplyAutoCpuProfile = puzzlesSettingsCtrl::applyAutoCpuProfile,
                                onImportPolyglotBookUri = puzzlesSettingsCtrl::importPolyglotBookUri,
                                onClearPolyglotBook = puzzlesSettingsCtrl::clearPolyglotBook,
                                onImportSyzygyFileUri = puzzlesSettingsCtrl::importSyzygyFileUri,
                                onClearSyzygyFiles = puzzlesSettingsCtrl::clearSyzygyFiles,
                                stockfishTelemetry = stockfishTelemetry,
                                onnxBackendReport = onnxBackendReport,
                                hardwareBenchmark = hardwareBenchmark,
                                onRunHardwareBenchmark = puzzlesSettingsCtrl::runHardwareBenchmark,
                                onClearCaches = puzzlesSettingsCtrl::clearCaches,
                                onLichessOAuthClick = gamesSession::startLichessOAuth,
                                onSignOut = {
                                    gamesSession.signOut()
                                    navController.navigate(ROUTE_AUTH) {
                                        popUpTo(0) { inclusive = true }
                                    }
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}
