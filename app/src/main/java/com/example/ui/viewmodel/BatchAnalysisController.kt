package com.example.ui.viewmodel

import com.example.core.chess.GameSummaryItem
import com.example.core.engine.FastGameAnalyzer.BatchAnalysisPreset
import com.example.core.engine.FastGameAnalyzer.BatchQueueOrder
import com.example.core.engine.ThermalEngineSnapshot
import com.example.data.local.UserSessionData
import com.example.service.BatchAnalysisCoordinator
import kotlinx.coroutines.flow.StateFlow

/**
 * Thin ViewModel facade over the application-scoped [BatchAnalysisCoordinator] +
 * `BatchAnalysisService` (`dataSync` Foreground Service).
 */
class BatchAnalysisController(
    private val coordinator: BatchAnalysisCoordinator,
    private val sessionFlow: StateFlow<UserSessionData>,
    onThermalUpdate: (ThermalEngineSnapshot) -> Unit,
    onDiskCacheCountUpdate: (Int) -> Unit
) {
    init {
        coordinator.onThermalUpdate = onThermalUpdate
        coordinator.onDiskCacheCountUpdate = onDiskCacheCountUpdate
    }

    val batchAnalysis: StateFlow<BatchAnalysisUiState> = coordinator.batchAnalysis

    fun startBatchAnalysis(
        targetGames: List<GameSummaryItem>,
        preset: BatchAnalysisPreset = BatchAnalysisPreset.FAST,
        queueOrder: BatchQueueOrder = BatchQueueOrder.NEWEST_FIRST,
        forceEngineRescan: Boolean = false
    ) {
        val currentSession = sessionFlow.value
        coordinator.startBatch(
            targetGames = targetGames,
            ownerUsername = currentSession.username,
            engineSettings = currentSession.engineSettings,
            startForegroundService = true,
            preset = preset,
            queueOrder = queueOrder,
            forceEngineRescan = forceEngineRescan
        )
    }

    fun cancelBatchAnalysis() {
        coordinator.cancelBatch(pausedByTimeout = false)
    }

    fun dismissBatchAnalysisBanner() {
        coordinator.dismissBanner()
    }
}
