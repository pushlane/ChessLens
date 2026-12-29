package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import com.example.core.chess.BoardInteractionSettings
import androidx.compose.runtime.Immutable
import com.example.core.engine.AdaptiveBudgetAllocator
import com.example.core.engine.ChessModelManager
import com.example.core.engine.CpuBenchmarkResult
import com.example.core.engine.CpuSimdDetector
import com.example.core.engine.CpuSimdProfile
import com.example.core.engine.DownloadableEngineModel
import com.example.core.engine.EngineExecutionMode
import com.example.core.engine.EngineSettings
import com.example.core.engine.EngineTestResult
import com.example.core.engine.InstalledOnnxModel
import com.example.core.engine.LocalEngineType
import com.example.core.engine.ModelDownloadState
import com.example.core.engine.NativeStockfishEngine
import com.example.core.engine.OnnxBackendReport
import com.example.core.engine.OnnxChessEngine
import com.example.core.engine.OnnxWarmupBenchmarkResult
import com.example.core.chess.OpeningBookProvider
import com.example.core.engine.PolyglotBookStatus
import com.example.core.engine.StockfishRuntimeTelemetry
import com.example.core.engine.SyzygyTablebaseManager
import com.example.core.engine.SyzygyTablebaseStatus
import com.example.core.engine.ThermalEngineGovernor
import com.example.core.engine.ThermalEngineSnapshot
import com.example.core.engine.UnifiedChessEngine
import com.example.data.local.AppDatabase
import com.example.data.local.SessionPreferences
import com.example.data.local.UserSessionData
import com.example.data.repository.GameRepository
import com.example.ui.theme.BoardThemePalette
import com.example.ui.theme.ChessPieceSet
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class HardwareBenchmarkUiState(
    val isRunning: Boolean = false,
    val cpuResult: CpuBenchmarkResult? = null,
    val onnxResult: OnnxWarmupBenchmarkResult? = null,
    val memoryPlan: AdaptiveBudgetAllocator.MemoryHashPlan? = null,
    val error: String? = null
)

/**
 * Modular StateHolder managing appearance preferences and Chess Engine/Hardware settings.
 */
class PuzzlesAndSettingsController(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val crashGuard: CoroutineExceptionHandler,
    private val db: AppDatabase,
    private val prefs: SessionPreferences,
    private val gameRepo: GameRepository,
    private val modelManager: ChessModelManager,
    private val unifiedEngine: UnifiedChessEngine,
    private val sessionFlow: StateFlow<UserSessionData>,
    private val onEngineSettingsChangedReloadBoard: () -> Unit
) {
    val installedModels: StateFlow<List<InstalledOnnxModel>> = modelManager.installedModels
    val modelDownloadState: StateFlow<ModelDownloadState> = modelManager.downloadState

    private val _engineTestResult = MutableStateFlow(EngineTestResult())
    val engineTestResult: StateFlow<EngineTestResult> = _engineTestResult.asStateFlow()

    private val _engineImportFeedback = MutableStateFlow<String?>(null)
    val engineImportFeedback: StateFlow<String?> = _engineImportFeedback.asStateFlow()

    private val _cpuSimdProfile = MutableStateFlow(CpuSimdDetector.detect())
    val cpuSimdProfile: StateFlow<CpuSimdProfile> = _cpuSimdProfile.asStateFlow()

    private val _thermalSnapshot = MutableStateFlow(ThermalEngineSnapshot())
    val thermalSnapshot: StateFlow<ThermalEngineSnapshot> = _thermalSnapshot.asStateFlow()

    private val _polyglotStatus = MutableStateFlow(PolyglotBookStatus())
    val polyglotStatus: StateFlow<PolyglotBookStatus> = _polyglotStatus.asStateFlow()

    private val _syzygyStatus = MutableStateFlow(SyzygyTablebaseStatus())
    val syzygyStatus: StateFlow<SyzygyTablebaseStatus> = _syzygyStatus.asStateFlow()

    private val _diskCacheCount = MutableStateFlow(0)
    val diskCacheCount: StateFlow<Int> = _diskCacheCount.asStateFlow()

    private val _cleanableCacheBytes = MutableStateFlow(0L)
    val cleanableCacheBytes: StateFlow<Long> = _cleanableCacheBytes.asStateFlow()

    val stockfishTelemetry: StateFlow<StockfishRuntimeTelemetry> = NativeStockfishEngine.telemetry
    val onnxBackendReport: StateFlow<OnnxBackendReport> = OnnxChessEngine.backendReport

    private val _hardwareBenchmark = MutableStateFlow(HardwareBenchmarkUiState())
    val hardwareBenchmark: StateFlow<HardwareBenchmarkUiState> = _hardwareBenchmark.asStateFlow()

    init {
        scope.launch(crashGuard) {
            refreshEngineHardwareStatus()
            refreshCleanableCacheSize()
        }
    }

    fun updateThermalSnapshot(snapshot: ThermalEngineSnapshot) {
        _thermalSnapshot.value = snapshot
    }

    fun updateDiskCacheCount(count: Int) {
        _diskCacheCount.value = count
        refreshCleanableCacheSize()
    }

    fun refreshCleanableCacheSize() {
        scope.launch(crashGuard) {
            val totalBytes = withContext(Dispatchers.IO) {
                val tempCacheBytes = computeDirectorySizeSafe(appContext.cacheDir)
                // Approximate disk eval + explorer cache payload (~450 bytes per eval row)
                val evalRowBytes = _diskCacheCount.value.toLong().coerceAtLeast(0L) * 450L
                tempCacheBytes + evalRowBytes
            }
            _cleanableCacheBytes.value = totalBytes
        }
    }

    private fun computeDirectorySizeSafe(dir: java.io.File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var sum = 0L
        val children = dir.listFiles() ?: return 0L
        for (child in children) {
            sum += if (child.isDirectory) computeDirectorySizeSafe(child) else child.length().coerceAtLeast(0L)
        }
        return sum
    }

    private fun deleteDirectoryContentsSafe(dir: java.io.File?) {
        if (dir == null || !dir.exists()) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            runCatching {
                if (child.isDirectory) {
                    child.deleteRecursively()
                } else {
                    child.delete()
                }
            }
        }
    }

    // ---- Preferences & Coordinates ----
    fun setBoardTheme(theme: BoardThemePalette) {
        scope.launch(crashGuard) { prefs.setBoardTheme(theme) }
    }

    fun setPieceSet(pieceSet: ChessPieceSet) {
        scope.launch(crashGuard) { prefs.setPieceSet(pieceSet) }
    }

    fun setShowCoordinates(show: Boolean) {
        scope.launch(crashGuard) { prefs.setShowCoordinates(show) }
    }

    fun updateBoardInteraction(settings: BoardInteractionSettings) {
        scope.launch(crashGuard) { prefs.updateBoardInteraction(settings) }
    }

    fun setTargetElo(targetElo: Int) {
        scope.launch(crashGuard) { prefs.setTargetElo(targetElo) }
    }

    // ---- Engine Settings, Model Downloads, Polyglot & Syzygy ----
    fun updateEngineSettings(settings: EngineSettings) {
        scope.launch(crashGuard) {
            prefs.updateEngineSettings(settings)
            _syzygyStatus.value = SyzygyTablebaseManager.refreshStatus(
                appContext,
                onlineEnabled = settings.tablebaseEnabled
            )
            _engineTestResult.value = EngineTestResult()
            onEngineSettingsChangedReloadBoard()
        }
    }

    fun downloadCatalogModel(model: DownloadableEngineModel) {
        scope.launch(crashGuard) {
            modelManager.clearDownloadError()
            modelManager.downloadCatalogModel(model)
                .onSuccess { installed ->
                    val current = sessionFlow.value.engineSettings
                    prefs.updateEngineSettings(
                        current.copy(
                            localEngine = installed.engineFamily,
                            activeModelId = installed.id,
                            executionMode = EngineExecutionMode.LOCAL_ONLY
                        )
                    )
                    _engineImportFeedback.value = "${installed.displayName} indirildi ve aktif yerel motor yapıldı."
                    onEngineSettingsChangedReloadBoard()
                }
        }
    }

    fun cancelModelDownload() {
        modelManager.cancelDownload()
    }

    fun deleteInstalledModel(modelId: String) {
        scope.launch(crashGuard) {
            modelManager.deleteModel(modelId)
            val current = sessionFlow.value.engineSettings
            if (current.activeModelId == modelId) {
                prefs.updateEngineSettings(
                    current.copy(
                        localEngine = LocalEngineType.STOCKFISH_NATIVE,
                        activeModelId = ""
                    )
                )
            }
            _engineImportFeedback.value = "Model cihazdan kaldırıldı."
        }
    }

    fun importLocalEngineModel(uri: Uri) {
        scope.launch(crashGuard) {
            _engineImportFeedback.value = "Model dosyası doğrulanıyor..."
            modelManager.importLocalModelFromUri(uri)
                .onSuccess { installed ->
                    val current = sessionFlow.value.engineSettings
                    prefs.updateEngineSettings(
                        current.copy(
                            localEngine = LocalEngineType.CUSTOM_ONNX,
                            activeModelId = installed.id,
                            executionMode = EngineExecutionMode.LOCAL_ONLY
                        )
                    )
                    _engineImportFeedback.value = "${installed.displayName} eklendi (${installed.detectedArchitecture}) ve aktif edildi."
                    onEngineSettingsChangedReloadBoard()
                }
                .onFailure { err ->
                    _engineImportFeedback.value = err.localizedMessage ?: "Model dosyası eklenemedi."
                }
        }
    }

    fun clearEngineImportFeedback() {
        _engineImportFeedback.value = null
        modelManager.clearDownloadError()
    }

    fun runEngineSelfTest() {
        scope.launch(crashGuard) {
            _engineTestResult.value = EngineTestResult(isTesting = true)
            _engineTestResult.value = unifiedEngine.runEngineSelfTest(sessionFlow.value.engineSettings)
        }
    }

    fun refreshEngineHardwareStatus() {
        scope.launch(crashGuard) {
            _cpuSimdProfile.value = CpuSimdDetector.detect()
            _thermalSnapshot.value = ThermalEngineGovernor.snapshot(appContext)
            _polyglotStatus.value = OpeningBookProvider.default.initializeExternalBook(appContext)
            _syzygyStatus.value = SyzygyTablebaseManager.refreshStatus(
                appContext,
                onlineEnabled = sessionFlow.value.engineSettings.tablebaseEnabled
            )
            _diskCacheCount.value = gameRepo.getDiskCacheCount()
        }
    }

    /**
     * Minimalist ~3-second real hardware benchmark measuring Stockfish CPU NPS/depth/Hash,
     * dynamic ActivityManager RAM headroom, and honest ONNX backend warmup latency.
     */
    fun runHardwareBenchmark() {
        if (_hardwareBenchmark.value.isRunning) return
        scope.launch(crashGuard) {
            _hardwareBenchmark.value = HardwareBenchmarkUiState(isRunning = true)
            runCatching {
                val settings = sessionFlow.value.engineSettings
                val memPlan = AdaptiveBudgetAllocator.computeDynamicHashMb(appContext, settings.safeHashMb)
                val cpuRes = NativeStockfishEngine.runCpuBenchmark(
                    requestedThreads = settings.safeThreads,
                    requestedHashMb = memPlan.safeHashMb,
                    durationMs = 2_100L
                )
                val installedModel = installedModels.value.firstOrNull { it.id == settings.activeModelId }
                    ?: installedModels.value.firstOrNull()
                val onnxRes = OnnxChessEngine.runWarmupBenchmark(
                    model = installedModel,
                    threads = settings.safeThreads
                )
                _thermalSnapshot.value = ThermalEngineGovernor.snapshot(appContext)
                _cpuSimdProfile.value = CpuSimdDetector.detect()
                HardwareBenchmarkUiState(
                    isRunning = false,
                    cpuResult = cpuRes,
                    onnxResult = onnxRes,
                    memoryPlan = memPlan,
                    error = null
                )
            }.onSuccess { result ->
                _hardwareBenchmark.value = result
            }.onFailure { err ->
                _hardwareBenchmark.value = HardwareBenchmarkUiState(
                    isRunning = false,
                    error = err.localizedMessage ?: "Donanım testi tamamlanamadı."
                )
            }
        }
    }

    fun applyAutoCpuProfile() {
        scope.launch(crashGuard) {
            val profile = CpuSimdDetector.detect()
            val cur = sessionFlow.value.engineSettings
            prefs.updateEngineSettings(
                cur.copy(
                    threads = profile.recommendedThreads,
                    hashMb = profile.recommendedHashMb
                )
            )
            _engineImportFeedback.value =
                "CPU otomatik ayarlandı: ${profile.recommendedThreads}T • ${profile.recommendedHashMb} MB (${profile.recommendedProfileTag})"
        }
    }

    fun importPolyglotBookUri(uri: Uri) {
        scope.launch(crashGuard) {
            _engineImportFeedback.value = "Açılış kitabı (.bin) yükleniyor..."
            OpeningBookProvider.default.importExternalBook(appContext, uri)
                .onSuccess { status ->
                    _polyglotStatus.value = status
                    _engineImportFeedback.value = "${status.fileName} eklendi (${status.entryCount} kayıt)."
                }
                .onFailure { err ->
                    _engineImportFeedback.value = err.localizedMessage ?: "Polyglot kitabı eklenemedi."
                }
        }
    }

    fun clearPolyglotBook() {
        _polyglotStatus.value = OpeningBookProvider.default.clearExternalBook(appContext)
        _engineImportFeedback.value = "Özel açılış kitabı kaldırıldı; yerleşik ECO kitabı kullanılıyor."
    }

    fun importSyzygyFileUri(uri: Uri) {
        scope.launch(crashGuard) {
            _engineImportFeedback.value = "Syzygy oyunsonu dosyası ekleniyor..."
            SyzygyTablebaseManager.importSyzygyFile(appContext, uri)
                .onSuccess { status ->
                    _syzygyStatus.value = status
                    _engineImportFeedback.value = "Syzygy dosyası eklendi (${status.localFileCount} dosya)."
                }
                .onFailure { err ->
                    _engineImportFeedback.value = err.localizedMessage ?: "Syzygy dosyası eklenemedi."
                }
        }
    }

    fun clearSyzygyFiles() {
        _syzygyStatus.value = SyzygyTablebaseManager.clearLocalFiles(appContext)
        _engineImportFeedback.value = "Yerel Syzygy dosyaları temizlendi."
    }

    fun clearCaches() {
        scope.launch(crashGuard) {
            unifiedEngine.clearCache()
            gameRepo.clearAllCaches()
            withContext(Dispatchers.IO) {
                // Strictly cleans ONLY temporary/cache files (temp PDF reports, exports, HTTP cache).
                // Never touches Room games, saved_mistake_records, or repertoires.
                deleteDirectoryContentsSafe(appContext.cacheDir)
                runCatching {
                    java.io.File(appContext.cacheDir, "reports").deleteRecursively()
                }
            }
            _diskCacheCount.value = 0
            _cleanableCacheBytes.value = 0L
        }
    }
}
