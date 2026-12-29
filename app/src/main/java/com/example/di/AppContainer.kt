package com.example.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.core.chess.CompositeOpeningBookProvider
import com.example.core.chess.LocalOpeningBook
import com.example.core.chess.OpeningBookProvider
import com.example.core.engine.ChessModelManager
import com.example.core.engine.NativeStockfishEngine
import com.example.core.engine.PolyglotOpeningBook
import com.example.core.engine.SyzygyTablebaseManager
import com.example.core.engine.ThermalEngineGovernor
import com.example.core.engine.UnifiedChessEngine
import com.example.data.local.AppDatabase
import com.example.data.local.SessionPreferences
import com.example.data.remote.LichessApiClient
import com.example.data.repository.GameRepository
import com.example.service.BatchAnalysisCoordinator
import com.example.ui.viewmodel.AppViewModel

/**
 * Manual Dependency Injection container owning all application-scoped singletons:
 * Room database, DataStore preferences, Lichess API client, OpeningBookProvider,
 * GameRepository, ONNX ChessModelManager, UnifiedChessEngine, and BatchAnalysisCoordinator.
 *
 * Keeps `MainActivity` purely an entry point and navigation shell with zero wiring bloat.
 */
class AppContainer private constructor(context: Context) {

    val appContext: Context = context.applicationContext

    init {
        NativeStockfishEngine.attachContext(appContext)
    }

    val database: AppDatabase = AppDatabase.getInstance(appContext)
    val sessionPreferences: SessionPreferences = SessionPreferences(appContext)
    val lichessApi: LichessApiClient = LichessApiClient()
    val openingBookProvider: OpeningBookProvider = CompositeOpeningBookProvider(
        polyglot = PolyglotOpeningBook,
        local = LocalOpeningBook
    )
    val gameRepository: GameRepository = GameRepository(
        db = database,
        lichessApi = lichessApi,
        openingBookProvider = openingBookProvider
    )
    val modelManager: ChessModelManager = ChessModelManager(appContext)
    val unifiedEngine: UnifiedChessEngine = UnifiedChessEngine(
        modelManager = modelManager,
        fetchLichessCloud = { fen, multiPv ->
            gameRepository.fetchCloudEvalCached(fen, multiPv).getOrNull()
        },
        diskCacheLookup = { fen, minMultiPv ->
            gameRepository.getCachedEvalLocalOnly(fen, minMultiPv)
        },
        diskCacheStore = { eval ->
            gameRepository.storeDiskCachedEval(eval)
        },
        thermalSnapshotProvider = {
            ThermalEngineGovernor.snapshot(appContext)
        },
        tablebaseLookup = { fen, allowNetwork ->
            SyzygyTablebaseManager.lookupEndgameEval(fen, allowNetwork = allowNetwork)
        }
    )

    val batchCoordinator: BatchAnalysisCoordinator = BatchAnalysisCoordinator(
        appContext = appContext,
        gameRepo = gameRepository,
        unifiedEngine = unifiedEngine,
        openingBookProvider = openingBookProvider
    )

    val viewModelFactory: ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(AppViewModel::class.java)) {
                return AppViewModel(this@AppContainer) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }

    companion object {
        @Volatile
        private var instance: AppContainer? = null

        fun getInstanceIfCreated(): AppContainer? = instance

        fun getInstance(context: Context): AppContainer {
            return instance ?: synchronized(this) {
                instance ?: AppContainer(context.applicationContext).also { instance = it }
            }
        }
    }
}
