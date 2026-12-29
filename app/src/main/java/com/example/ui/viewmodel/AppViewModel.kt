package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.di.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler

private const val TAG = "AppViewModel"

/**
 * Thin ViewModel coordinator holding the focused, independently observable domain StateHolders.
 *
 * Each Compose destination collects ONLY the `StateFlow`s exposed by its own controller via
 * `collectAsStateWithLifecycle`, eliminating cross-screen recompositions while keeping
 * `AppContainer` manual DI cleanly separated from UI lifecycle.
 */
class AppViewModel(
    container: AppContainer
) : ViewModel() {

    private val crashGuard = CoroutineExceptionHandler { _, throwable ->
        if (throwable is CancellationException) return@CoroutineExceptionHandler
        Log.e(TAG, "Recovered from unhandled coroutine error", throwable)
    }

    val gamesSession: GamesSessionController = GamesSessionController(
        appContext = container.appContext,
        scope = viewModelScope,
        crashGuard = crashGuard,
        prefs = container.sessionPreferences,
        gameRepo = container.gameRepository,
        onOpenImportedGame = { item -> analysisController.openGame(item) }
    )

    val mistakeProfile: MistakeProfileController = MistakeProfileController(
        scope = viewModelScope,
        crashGuard = crashGuard,
        gameRepo = container.gameRepository,
        unifiedEngine = container.unifiedEngine,
        sessionFlow = gamesSession.session,
        activeUsernameFlow = gamesSession.activeUsernameFlow,
        gamesFlow = gamesSession.games,
        isBatchRunningFlow = container.batchCoordinator.isBatchRunning
    )

    val puzzlesAndSettings: PuzzlesAndSettingsController = PuzzlesAndSettingsController(
        appContext = container.appContext,
        scope = viewModelScope,
        crashGuard = crashGuard,
        db = container.database,
        prefs = container.sessionPreferences,
        gameRepo = container.gameRepository,
        modelManager = container.modelManager,
        unifiedEngine = container.unifiedEngine,
        sessionFlow = gamesSession.session,
        onEngineSettingsChangedReloadBoard = { analysisController.reloadCurrentPositionIfOpen() }
    )

    val analysisController: AnalysisController = AnalysisController(
        appContext = container.appContext,
        scope = viewModelScope,
        crashGuard = crashGuard,
        gameRepo = container.gameRepository,
        unifiedEngine = container.unifiedEngine,
        openingBookProvider = container.openingBookProvider,
        sessionFlow = gamesSession.session,
        gamesFlow = gamesSession.games,
        savedMistakeGameIdsFlow = mistakeProfile.savedMistakeGameIds,
        onUpdateEngineSettings = puzzlesAndSettings::updateEngineSettings,
        onThermalUpdate = puzzlesAndSettings::updateThermalSnapshot
    )

    val batchController: BatchAnalysisController = BatchAnalysisController(
        coordinator = container.batchCoordinator,
        sessionFlow = gamesSession.session,
        onThermalUpdate = puzzlesAndSettings::updateThermalSnapshot,
        onDiskCacheCountUpdate = puzzlesAndSettings::updateDiskCacheCount
    )

    val repertoireStudio: RepertoireStudioController = RepertoireStudioController(
        scope = viewModelScope,
        gameRepo = container.gameRepository,
        unifiedEngine = container.unifiedEngine,
        sessionFlow = gamesSession.session
    )
}
