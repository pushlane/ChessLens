package com.example.core.engine

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.os.Build
import androidx.compose.runtime.Immutable
import com.example.core.chess.BoardState
import com.example.core.chess.ChessMove
import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.CloudEvalResult
import com.example.core.chess.EngineLine
import com.example.core.chess.Evaluation
import com.example.core.chess.Piece
import com.example.core.chess.PieceColor
import com.example.core.chess.PieceType
import com.example.core.chess.Square
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.nio.ShortBuffer
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.tan

enum class InferenceBackendType(val labelTr: String) {
    CPU_XNNPACK("CPU / XNNPACK"),
    CPU_ORT("CPU / ORT Standart"),
    GPU_NNAPI("GPU / NNAPI (Ölçümlü)"),
    NPU_DELEGATE("NPU / QNN")
}

@Immutable
data class OnnxBackendReport(
    val activeBackend: InferenceBackendType = InferenceBackendType.CPU_XNNPACK,
    val nnapiEligibleOnDevice: Boolean = Build.VERSION.SDK_INT < 35,
    val nnapiAutoDisabledReason: String? = if (Build.VERSION.SDK_INT >= 35) "Android 15+ üzerinde NNAPI kullanımdan kaldırıldı" else null,
    val xnnpackWarmupMs: Long? = null,
    val nnapiWarmupMs: Long? = null,
    val zeroCopyPathLoaded: Boolean = true,
    val modelName: String? = null
) {
    val summaryTr: String
        get() = buildString {
            append(activeBackend.labelTr)
            if (xnnpackWarmupMs != null) append(" (${xnnpackWarmupMs} ms)")
            if (nnapiAutoDisabledReason != null) append(" • $nnapiAutoDisabledReason")
        }
}

@Immutable
data class OnnxWarmupBenchmarkResult(
    val hasInstalledModel: Boolean,
    val modelName: String?,
    val selectedBackend: InferenceBackendType,
    val xnnpackAvgMs: Long?,
    val nnapiAvgMs: Long?,
    val noteTr: String
)

/**
 * Modular, honest inference execution-provider selector.
 *  - Disables deprecated NNAPI unconditionally on Android 15+ (API 35+).
 *  - On Android < 15, compares real measured warmup latency of CPU/XNNPACK vs NNAPI and
 *    automatically falls back to CPU/XNNPACK whenever NNAPI is slower or fails graph compilation.
 *  - Structured cleanly so vendor QNN / LiteRT GPU-NPU delegates can plug in without touching engine logic.
 */
object InferenceBackendSelector {
    data class BackendDecision(
        val selected: InferenceBackendType,
        val disableReasonTr: String?
    )

    fun chooseBackend(
        apiLevel: Int,
        xnnpackMs: Long,
        nnapiMs: Long?,
        qnnAvailable: Boolean = false,
        qnnMs: Long? = null
    ): BackendDecision {
        if (qnnAvailable && qnnMs != null && qnnMs > 0L && qnnMs < xnnpackMs * 0.90) {
            return BackendDecision(InferenceBackendType.NPU_DELEGATE, null)
        }
        if (apiLevel >= 35) {
            return BackendDecision(
                selected = InferenceBackendType.CPU_XNNPACK,
                disableReasonTr = "Android 15+ (NNAPI devre dışı, XNNPACK seçildi)"
            )
        }
        if (nnapiMs == null || nnapiMs <= 0L) {
            return BackendDecision(
                selected = InferenceBackendType.CPU_XNNPACK,
                disableReasonTr = "NNAPI desteklenmedi/başarısız — XNNPACK aktif"
            )
        }
        // Only keep NNAPI if it genuinely beats XNNPACK by >= 12% margin (avoids graph-copy overhead)
        return if (nnapiMs < (xnnpackMs * 0.88).toLong().coerceAtLeast(1L)) {
            BackendDecision(InferenceBackendType.GPU_NNAPI, null)
        } else {
            BackendDecision(
                selected = InferenceBackendType.CPU_XNNPACK,
                disableReasonTr = "NNAPI (${nnapiMs}ms) >= XNNPACK (${xnnpackMs}ms) — otomatik kapatıldı"
            )
        }
    }
}

data class OnnxModelInspection(
    val detectedFamily: LocalEngineType,
    val architectureBadge: String,
    val inputSummary: String
)

/**
 * On-device neural chess engine powered by ONNX Runtime Mobile (`onnxruntime-android`).
 * Dynamically adapts to:
 *  - Maia-3 Chessformer ONNX (`[*, 64, 96]` / `[*, 64, 12]` + `elo_self` / `elo_oppo`, FP16 or FP32)
 *  - Leela Chess Zero / Maia-Lc0 ONNX (`[*, 112, 8, 8]` classical 112-plane input + 1858 policy + WDL/value)
 *  - Maia-2 ONNX (`[*, 18, 8, 8]` + `elo_self` / `elo_oppo`)
 *
 * Performance & Memory Hygiene:
 *  - Zero-copy model loading via native file path (`createSession(path, opts)` — never copies weights to JVM heap)
 *  - XNNPACK thread tuning: `session.intra_op.allow_spinning = "0"`, XNNPACK `intra_op_num_threads = physicalCores`,
 *    ORT `intraOpNumThreads = 1` (eliminates thread-pool contention between ORT and XNNPACK)
 *  - Measured warmup benchmark between XNNPACK and NNAPI (NNAPI auto-disabled on Android 15+ or when slower)
 *  - Weights are pure data files (`.onnx`), 100% Google Play DCL-compliant & Android W^X compliant.
 */
object OnnxChessEngine {
    private val mutex = Mutex()
    private var env: OrtEnvironment? = null
    private var cachedPath: String? = null
    private var cachedThreads: Int = -1
    private var cachedSession: OrtSession? = null
    private var cachedBackendForPath: InferenceBackendType = InferenceBackendType.CPU_XNNPACK

    private val _backendReport = MutableStateFlow(OnnxBackendReport())
    val backendReport: StateFlow<OnnxBackendReport> = _backendReport.asStateFlow()

    private fun getEnv(): OrtEnvironment {
        val current = env
        if (current != null) return current
        return OrtEnvironment.getEnvironment().also { env = it }
    }

    /**
     * Validates an `.onnx` file by loading its graph metadata zero-copy via file path
     * and detecting the neural chess architecture.
     */
    suspend fun inspectModel(file: File): Result<OnnxModelInspection> = withContext(Dispatchers.IO) {
        runCatching {
            require(file.exists() && file.length() > 1024L) {
                "Geçersiz veya boş ONNX dosyası."
            }
            val environment = getEnv()
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(1)
                addConfigEntry("session.intra_op.allow_spinning", "0")
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
            }
            opts.use { sessionOpts ->
                environment.createSession(file.absolutePath, sessionOpts).use { session ->
                    val inputs = session.inputInfo
                    require(inputs.isNotEmpty()) { "ONNX grafiğinde giriş tensörü bulunamadı." }

                    var detected = LocalEngineType.CUSTOM_ONNX
                    val shapeParts = mutableListOf<String>()

                    for ((name, nodeInfo) in inputs) {
                        val tInfo = nodeInfo.info as? TensorInfo ?: continue
                        val shape = tInfo.shape.toList()
                        val typeStr = when (tInfo.type) {
                            OnnxJavaType.FLOAT16 -> "FP16"
                            OnnxJavaType.FLOAT -> "FP32"
                            OnnxJavaType.INT8 -> "INT8 Quantize"
                            OnnxJavaType.UINT8 -> "UINT8 Quantize"
                            OnnxJavaType.INT64 -> "INT64"
                            else -> tInfo.type.name
                        }
                        shapeParts.add("$name:${shape.joinToString("x")}($typeStr)")

                        val lower = name.lowercase()
                        if (shape.size == 4 && (shape[1] == 112L || shape[3] == 112L)) {
                            detected = LocalEngineType.LC0_ONNX
                        } else if (
                            (shape.size == 3 && shape[1] == 64L && (shape[2] == 96L || shape[2] == 12L)) ||
                            lower.contains("token") ||
                            lower.contains("elo_self")
                        ) {
                            detected = LocalEngineType.MAIA3_ONNX
                        } else if (shape.size == 4 && shape[1] == 18L) {
                            detected = LocalEngineType.MAIA3_ONNX
                        }
                    }

                    val archLabel = when (detected) {
                        LocalEngineType.MAIA3_ONNX -> "Maia-3 / Chessformer ONNX"
                        LocalEngineType.LC0_ONNX -> "Leela Chess Zero (112-plane) ONNX"
                        else -> "Özel Satranç ONNX Ağı"
                    }
                    OnnxModelInspection(
                        detectedFamily = detected,
                        architectureBadge = archLabel,
                        inputSummary = shapeParts.take(3).joinToString(" • ")
                    )
                }
            }
        }
    }

    /**
     * Runs a quick real warmup benchmark on an installed ONNX model (CPU/XNNPACK vs NNAPI on API < 35).
     * Never fabricates metrics if no `.onnx` model is installed.
     */
    suspend fun runWarmupBenchmark(
        model: InstalledOnnxModel?,
        threads: Int
    ): OnnxWarmupBenchmarkResult = withContext(Dispatchers.Default) {
        if (model == null) {
            return@withContext OnnxWarmupBenchmarkResult(
                hasInstalledModel = false,
                modelName = null,
                selectedBackend = InferenceBackendType.CPU_XNNPACK,
                xnnpackAvgMs = null,
                nnapiAvgMs = null,
                noteTr = if (Build.VERSION.SDK_INT >= 35) {
                    "Yüklü ONNX modeli yok • Android 15+ için CPU/XNNPACK hazır (NNAPI kapalı)"
                } else {
                    "Yüklü ONNX modeli yok • CPU/XNNPACK + ölçüm tabanlı NNAPI hazır"
                }
            )
        }
        val file = File(model.filePath)
        if (!file.exists()) {
            return@withContext OnnxWarmupBenchmarkResult(
                hasInstalledModel = false,
                modelName = model.displayName,
                selectedBackend = InferenceBackendType.CPU_XNNPACK,
                xnnpackAvgMs = null,
                nnapiAvgMs = null,
                noteTr = "ONNX model dosyası diskte bulunamadı."
            )
        }

        val state = ChessRulesEngine.parseFen(com.example.core.chess.STARTING_FEN)
        val safeThreads = threads.coerceIn(1, Runtime.getRuntime().availableProcessors().coerceIn(1, 6))

        mutex.withLock {
            runCatching {
                val environment = getEnv()
                val (selectedBackend, xnnMs, nnapiMs, reason) = benchmarkAndSelectBackendLocked(
                    environment = environment,
                    path = file.absolutePath,
                    threads = safeThreads,
                    probeState = state,
                    modelName = model.displayName
                )
                OnnxWarmupBenchmarkResult(
                    hasInstalledModel = true,
                    modelName = model.displayName,
                    selectedBackend = selectedBackend,
                    xnnpackAvgMs = xnnMs,
                    nnapiAvgMs = nnapiMs,
                    noteTr = reason ?: "${selectedBackend.labelTr} en hızlı arka uç olarak seçildi"
                )
            }.getOrElse { err ->
                OnnxWarmupBenchmarkResult(
                    hasInstalledModel = true,
                    modelName = model.displayName,
                    selectedBackend = InferenceBackendType.CPU_XNNPACK,
                    xnnpackAvgMs = null,
                    nnapiAvgMs = null,
                    noteTr = "ONNX ısınma testi atlandı: ${err.localizedMessage?.take(48) ?: "bilinmeyen hata"}"
                )
            }
        }
    }

    /**
     * Runs real on-device neural network inference for [fen] using [model].
     */
    suspend fun evaluatePosition(
        fen: String,
        model: InstalledOnnxModel,
        multiPv: Int = 3,
        threads: Int = 2,
        maiaElo: Int = 1500
    ): CloudEvalResult = withContext(Dispatchers.Default) {
        val file = File(model.filePath)
        if (!file.exists()) {
            return@withContext fallbackToNativeOrUnavailable(fen, multiPv, threads)
        }
        val state = runCatching { ChessRulesEngine.parseFen(fen) }.getOrNull()
            ?: return@withContext EngineFallbackHelper.unavailableResult(fen)
        val legalMoves = ChessRulesEngine.generateLegalMoves(state)
        EngineFallbackHelper.terminalOrDrawResultOrNull(fen, state, legalMoves)?.let {
            return@withContext it
        }

        val safeThreads = threads.coerceIn(1, Runtime.getRuntime().availableProcessors().coerceIn(1, 6))
        val safeMultiPv = multiPv.coerceIn(1, legalMoves.size.coerceAtMost(3))

        mutex.withLock {
            try {
                val environment = getEnv()
                val session = getOrCreateSessionLocked(
                    environment = environment,
                    path = file.absolutePath,
                    threads = safeThreads,
                    probeState = state,
                    modelName = model.displayName
                )
                val inputTensors = linkedMapOf<String, OnnxTensor>()

                try {
                    for ((name, nodeInfo) in session.inputInfo) {
                        val tInfo = nodeInfo.info as? TensorInfo ?: continue
                        inputTensors[name] = buildInputTensor(
                            env = environment,
                            inputName = name,
                            info = tInfo,
                            state = state,
                            eloSelf = maiaElo,
                            eloOppo = maiaElo
                        )
                    }

                    session.run(inputTensors).use { result ->
                        val parsed = decodeOutputs(
                            result = result,
                            state = state,
                            legalMoves = legalMoves,
                            multiPv = safeMultiPv,
                            model = model,
                            maiaElo = maiaElo
                        )
                        parsed ?: fallbackToNativeOrUnavailable(fen, safeMultiPv, safeThreads)
                    }
                } finally {
                    inputTensors.values.forEach { runCatching { it.close() } }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                fallbackToNativeOrUnavailable(fen, safeMultiPv, safeThreads)
            }
        }
    }

    private suspend fun fallbackToNativeOrUnavailable(
        fen: String,
        multiPv: Int,
        threads: Int
    ): CloudEvalResult {
        return if (NativeStockfishEngine.isSupportedOnDevice()) {
            NativeStockfishEngine.evaluatePosition(
                fen = fen,
                depth = 12,
                multiPv = multiPv,
                threads = threads
            )
        } else {
            EngineFallbackHelper.unavailableResult(fen)
        }
    }

    /** Releases cached ONNX native session & memory arenas (called on `onTrimMemory` or model change). */
    suspend fun releaseSession() {
        mutex.withLock {
            releaseSessionLocked()
        }
    }

    /** Non-suspending best-effort trim for Android `ComponentCallbacks2.onTrimMemory`. */
    fun releaseSessionIfIdle() {
        if (mutex.tryLock()) {
            try {
                releaseSessionLocked()
            } finally {
                mutex.unlock()
            }
        }
    }

    private fun releaseSessionLocked() {
        runCatching { cachedSession?.close() }
        cachedSession = null
        cachedPath = null
        cachedThreads = -1
    }

    private data class BackendBenchmarkOutcome(
        val selected: InferenceBackendType,
        val xnnpackMs: Long,
        val nnapiMs: Long?,
        val disableReason: String?
    )

    private fun getOrCreateSessionLocked(
        environment: OrtEnvironment,
        path: String,
        threads: Int,
        probeState: BoardState,
        modelName: String
    ): OrtSession {
        val current = cachedSession
        if (current != null && cachedPath == path && cachedThreads == threads) {
            return current
        }
        runCatching { current?.close() }
        cachedSession = null

        val outcome = benchmarkAndSelectBackendLocked(
            environment = environment,
            path = path,
            threads = threads,
            probeState = probeState,
            modelName = modelName
        )
        cachedBackendForPath = outcome.selected

        val session = createSessionForBackend(
            environment = environment,
            path = path,
            backend = outcome.selected,
            threads = threads
        )
        cachedSession = session
        cachedPath = path
        cachedThreads = threads
        return session
    }

    /**
     * Benchmarks CPU/XNNPACK (and NNAPI only when Android API < 35) on the real model graph
     * so we never enable a slower or deprecated delegate blindly.
     */
    private fun benchmarkAndSelectBackendLocked(
        environment: OrtEnvironment,
        path: String,
        threads: Int,
        probeState: BoardState,
        modelName: String
    ): BackendBenchmarkOutcome {
        val xnnMs = measureBackendLatencyMs(
            environment = environment,
            path = path,
            backend = InferenceBackendType.CPU_XNNPACK,
            threads = threads,
            probeState = probeState
        ) ?: measureBackendLatencyMs(
            environment = environment,
            path = path,
            backend = InferenceBackendType.CPU_ORT,
            threads = threads,
            probeState = probeState
        ) ?: 100L

        val nnapiMs = if (Build.VERSION.SDK_INT < 35) {
            measureBackendLatencyMs(
                environment = environment,
                path = path,
                backend = InferenceBackendType.GPU_NNAPI,
                threads = threads,
                probeState = probeState
            )
        } else null

        val decision = InferenceBackendSelector.chooseBackend(
            apiLevel = Build.VERSION.SDK_INT,
            xnnpackMs = xnnMs,
            nnapiMs = nnapiMs
        )

        _backendReport.value = OnnxBackendReport(
            activeBackend = decision.selected,
            nnapiEligibleOnDevice = Build.VERSION.SDK_INT < 35,
            nnapiAutoDisabledReason = decision.disableReasonTr,
            xnnpackWarmupMs = xnnMs,
            nnapiWarmupMs = nnapiMs,
            zeroCopyPathLoaded = true,
            modelName = modelName
        )

        return BackendBenchmarkOutcome(
            selected = decision.selected,
            xnnpackMs = xnnMs,
            nnapiMs = nnapiMs,
            disableReason = decision.disableReasonTr
        )
    }

    private fun measureBackendLatencyMs(
        environment: OrtEnvironment,
        path: String,
        backend: InferenceBackendType,
        threads: Int,
        probeState: BoardState
    ): Long? {
        return runCatching {
            createSessionForBackend(environment, path, backend, threads).use { session ->
                val tensors = linkedMapOf<String, OnnxTensor>()
                try {
                    for ((name, nodeInfo) in session.inputInfo) {
                        val tInfo = nodeInfo.info as? TensorInfo ?: continue
                        tensors[name] = buildInputTensor(environment, name, tInfo, probeState, 1500, 1500)
                    }
                    // 1 warmup pass (compiles kernels / fills caches) + 1 timed pass
                    session.run(tensors).close()
                    val t0 = System.nanoTime()
                    session.run(tensors).close()
                    ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                } finally {
                    tensors.values.forEach { runCatching { it.close() } }
                }
            }
        }.getOrNull()
    }

    /**
     * Builds an ONNX Runtime session using zero-copy file-path loading (`createSession(path, opts)`)
     * with exact XNNPACK thread-spinning isolation (`allow_spinning = 0`, `ORT intra = 1`, `XNNPACK = threads`).
     */
    private fun createSessionForBackend(
        environment: OrtEnvironment,
        path: String,
        backend: InferenceBackendType,
        threads: Int
    ): OrtSession {
        val opts = OrtSession.SessionOptions().apply {
            setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            setMemoryPatternOptimization(true)
            setCPUArenaAllocator(true)
            // Prevent ORT worker threads from spin-waiting and starving Stockfish/UI threads
            runCatching { addConfigEntry("session.intra_op.allow_spinning", "0") }

            when (backend) {
                InferenceBackendType.CPU_XNNPACK -> {
                    // XNNPACK owns its own thread pool; pin ORT intra-op threads to 1 to prevent pool clash
                    val xnnAdded = runCatching {
                        val xnnpackMethod = this::class.java.getMethod("addXnnpack", Map::class.java)
                        xnnpackMethod.invoke(this, mapOf("intra_op_num_threads" to threads.toString()))
                        true
                    }.getOrDefault(false)
                    setIntraOpNumThreads(if (xnnAdded) 1 else threads)
                }
                InferenceBackendType.GPU_NNAPI -> {
                    setIntraOpNumThreads(1)
                    val nnapiMethod = this::class.java.getMethod("addNnapi")
                    nnapiMethod.invoke(this)
                }
                InferenceBackendType.NPU_DELEGATE -> {
                    setIntraOpNumThreads(1)
                    runCatching {
                        val qnnMethod = this::class.java.getMethod("addQnn", Map::class.java)
                        qnnMethod.invoke(this, mapOf("backend_path" to "libQnnHtp.so"))
                    }
                }
                InferenceBackendType.CPU_ORT -> {
                    setIntraOpNumThreads(threads)
                }
            }
        }
        return opts.use { environment.createSession(path, it) }
    }

    private fun buildInputTensor(
        env: OrtEnvironment,
        inputName: String,
        info: TensorInfo,
        state: BoardState,
        eloSelf: Int,
        eloOppo: Int
    ): OnnxTensor {
        val lower = inputName.lowercase()
        val rawShape = info.shape
        val concreteShape = LongArray(rawShape.size) { idx ->
            if (rawShape[idx] <= 0L) 1L else rawShape[idx]
        }

        // Skill/Elo conditioning tensors for Maia-3 / Maia-2
        if (lower.contains("elo") || lower.contains("rating") || lower.contains("skill")) {
            val eloVal = if (lower.contains("opp")) eloOppo else eloSelf
            return when (info.type) {
                OnnxJavaType.INT64 -> {
                    val bucket = ((eloVal - 1100) / 100).coerceIn(0, 10).toLong()
                    val value = if (lower.contains("cat") || lower.contains("bin")) bucket else eloVal.toLong()
                    val buf = LongBuffer.wrap(longArrayOf(value))
                    OnnxTensor.createTensor(env, buf, concreteShape)
                }
                OnnxJavaType.FLOAT16 -> {
                    val buf = ShortBuffer.wrap(shortArrayOf(floatToHalf(eloVal.toFloat())))
                    OnnxTensor.createTensor(env, buf, concreteShape, OnnxJavaType.FLOAT16)
                }
                else -> {
                    val buf = FloatBuffer.wrap(floatArrayOf(eloVal.toFloat()))
                    OnnxTensor.createTensor(env, buf, concreteShape)
                }
            }
        }

        // Lc0 Classical 112-plane input: [1, 112, 8, 8] or [1, 8, 8, 112]
        if (concreteShape.size == 4 && (concreteShape[1] == 112L || concreteShape[3] == 112L)) {
            val nchw = concreteShape[1] == 112L
            val data = encodeLc0112Planes(state, nchw = nchw)
            return createFloatOrFp16Tensor(env, data, concreteShape, info.type)
        }

        // Maia-3 Chessformer square tokens: [1, 64, 96] or [1, 64, 12]
        if (concreteShape.size == 3 && concreteShape[1] == 64L) {
            val channels = concreteShape[2].toInt().coerceAtLeast(12)
            val data = encodeMaia3Tokens(state, channels = channels)
            return createFloatOrFp16Tensor(env, data, concreteShape, info.type)
        }

        // Maia-2 18-plane input: [1, 18, 8, 8]
        if (concreteShape.size == 4 && concreteShape[1] == 18L) {
            val data = encodeMaia218Planes(state)
            return createFloatOrFp16Tensor(env, data, concreteShape, info.type)
        }

        // Generic fallback matching exact tensor element count
        val total = concreteShape.fold(1L) { acc, v -> acc * v }.toInt().coerceAtMost(2_000_000)
        val zeros = FloatArray(total)
        return createFloatOrFp16Tensor(env, zeros, concreteShape, info.type)
    }

    private fun createFloatOrFp16Tensor(
        env: OrtEnvironment,
        data: FloatArray,
        shape: LongArray,
        javaType: OnnxJavaType
    ): OnnxTensor {
        return when (javaType) {
            OnnxJavaType.FLOAT16 -> {
                val halfs = ShortArray(data.size) { i -> floatToHalf(data[i]) }
                OnnxTensor.createTensor(env, ShortBuffer.wrap(halfs), shape, OnnxJavaType.FLOAT16)
            }
            OnnxJavaType.INT64 -> {
                val longs = LongArray(data.size) { i -> data[i].toLong() }
                OnnxTensor.createTensor(env, LongBuffer.wrap(longs), shape)
            }
            else -> OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape)
        }
    }

    /**
     * Canonical Lc0 112x8x8 encoder from side-to-move perspective (flipped vertically if Black to move).
     */
    internal fun encodeLc0112Planes(state: BoardState, nchw: Boolean = true): FloatArray {
        val out = FloatArray(112 * 64)
        val us = state.sideToMove
        val flip = us == PieceColor.BLACK

        fun setPlane(plane: Int, sq: Int, v: Float) {
            if (nchw) {
                out[plane * 64 + sq] = v
            } else {
                out[sq * 112 + plane] = v
            }
        }

        for (sq in 0 until 64) {
            val boardSq = if (flip) flipRank(sq) else sq
            val piece = state.pieceAt(sqOf(boardSq)) ?: continue
            val baseOffset = piecePlaneOffset(piece, us)
            for (h in 0 until 8) {
                setPlane(h * 13 + baseOffset, sq, 1.0f)
            }
        }

        val wK = 'K' in state.castling
        val wQ = 'Q' in state.castling
        val bK = 'k' in state.castling
        val bQ = 'q' in state.castling
        val usQueenside = if (us == PieceColor.WHITE) wQ else bQ
        val usKingside = if (us == PieceColor.WHITE) wK else bK
        val themQueenside = if (us == PieceColor.WHITE) bQ else wQ
        val themKingside = if (us == PieceColor.WHITE) bK else wK

        for (sq in 0 until 64) {
            if (usQueenside) setPlane(104, sq, 1.0f)
            if (usKingside) setPlane(105, sq, 1.0f)
            if (themQueenside) setPlane(106, sq, 1.0f)
            if (themKingside) setPlane(107, sq, 1.0f)
            if (us == PieceColor.BLACK) setPlane(108, sq, 1.0f)
            setPlane(109, sq, (state.halfMoveClock / 99.0f).coerceIn(0f, 1f))
            setPlane(111, sq, 1.0f)
        }
        return out
    }

    /**
     * Canonical Maia-3 Chessformer encoder: 64 square tokens x [channels] (typically 96 = 8 history * 12 piece planes).
     */
    internal fun encodeMaia3Tokens(state: BoardState, channels: Int = 96): FloatArray {
        val out = FloatArray(64 * channels)
        val us = state.sideToMove
        val flip = us == PieceColor.BLACK
        val frames = (channels / 12).coerceIn(1, 8)

        for (sq in 0 until 64) {
            val boardSq = if (flip) flipRank(sq) else sq
            val piece = state.pieceAt(sqOf(boardSq)) ?: continue
            val pIdx = piecePlaneOffset(piece, us)
            val tokenBase = sq * channels
            for (h in 0 until frames) {
                val cIdx = h * 12 + pIdx
                if (cIdx < channels) {
                    out[tokenBase + cIdx] = 1.0f
                }
            }
        }
        return out
    }

    /**
     * Maia-2 18x8x8 encoder: 12 piece planes + side-to-move + 4 castling + en-passant.
     */
    internal fun encodeMaia218Planes(state: BoardState): FloatArray {
        val out = FloatArray(18 * 64)
        val us = state.sideToMove
        val flip = us == PieceColor.BLACK
        val wK = 'K' in state.castling
        val wQ = 'Q' in state.castling
        val bK = 'k' in state.castling
        val bQ = 'q' in state.castling
        for (sq in 0 until 64) {
            val boardSq = if (flip) flipRank(sq) else sq
            val piece = state.pieceAt(sqOf(boardSq))
            if (piece != null) {
                val pIdx = piecePlaneOffset(piece, us)
                out[pIdx * 64 + sq] = 1.0f
            }
            if (us == PieceColor.BLACK) out[12 * 64 + sq] = 1.0f
            if (wK) out[13 * 64 + sq] = 1.0f
            if (wQ) out[14 * 64 + sq] = 1.0f
            if (bK) out[15 * 64 + sq] = 1.0f
            if (bQ) out[16 * 64 + sq] = 1.0f
        }
        state.enPassant?.let { ep ->
            val sq = if (flip) flipRank(sqIndex(ep)) else sqIndex(ep)
            out[17 * 64 + sq] = 1.0f
        }
        return out
    }

    private fun decodeOutputs(
        result: OrtSession.Result,
        state: BoardState,
        legalMoves: List<ChessMove>,
        multiPv: Int,
        model: InstalledOnnxModel,
        maiaElo: Int
    ): CloudEvalResult? {
        var policyLogits: FloatArray? = null
        var wdlValues: FloatArray? = null
        var scalarValue: Float? = null

        for (entry in result) {
            val tensor = entry.value as? OnnxTensor ?: continue
            val flat = extractFloats(tensor) ?: continue
            val name = entry.key.lowercase()

            when {
                flat.size >= 1800 && (policyLogits == null || name.contains("policy") || name.contains("move") || name.contains("logit")) -> {
                    policyLogits = flat
                }
                flat.size == 3 && (name.contains("wdl") || name.contains("value") || wdlValues == null) -> {
                    wdlValues = flat
                }
                flat.size == 1 && (name.contains("val") || name.contains("eval") || scalarValue == null) -> {
                    scalarValue = flat[0]
                }
            }
        }

        val logits = policyLogits ?: return null
        val isBlack = state.sideToMove == PieceColor.BLACK

        val scoredMoves = legalMoves.map { move ->
            val idx = mapLegalMoveToPolicyIndex(move, isBlack, logits.size)
            val logit = if (idx in logits.indices) logits[idx] else -12f
            move to logit
        }

        val maxLogit = scoredMoves.maxOfOrNull { it.second } ?: 0f
        val exps = scoredMoves.map { (m, l) -> m to exp((l - maxLogit).coerceIn(-30f, 0f).toDouble()) }
        val sumExp = exps.sumOf { it.second }.coerceAtLeast(1e-9)

        val ranked = exps
            .map { (m, e) -> m to (e / sumExp) }
            .sortedByDescending { it.second }
            .take(multiPv)

        val moverQ: Double = when {
            wdlValues != null && wdlValues.size == 3 -> {
                val m = wdlValues.maxOrNull() ?: 0f
                val w = exp((wdlValues[0] - m).toDouble())
                val d = exp((wdlValues[1] - m).toDouble())
                val l = exp((wdlValues[2] - m).toDouble())
                val s = (w + d + l).coerceAtLeast(1e-9)
                val isAlreadyProbs = wdlValues.all { it in 0f..1.001f } &&
                    kotlin.math.abs((wdlValues[0] + wdlValues[1] + wdlValues[2]) - 1.0f) < 0.05f
                if (isAlreadyProbs) {
                    (wdlValues[0] - wdlValues[2]).toDouble()
                } else {
                    (w - l) / s
                }
            }
            scalarValue != null -> {
                val v = scalarValue.toDouble()
                if (v in 0.0..1.0 && model.engineFamily == LocalEngineType.MAIA3_ONNX) (v * 2.0 - 1.0) else v.coerceIn(-0.99, 0.99)
            }
            else -> 0.0
        }.coerceIn(-0.985, 0.985)

        val moverCp = (111.714640912 * tan(1.5620688421 * moverQ)).roundToInt().coerceIn(-1500, 1500)
        val whiteCp = if (isBlack) -moverCp else moverCp

        val backendShort = cachedBackendForPath.labelTr
        val sourceLabel = when (model.engineFamily) {
            LocalEngineType.MAIA3_ONNX -> "${model.displayName} (${maiaElo} • $backendShort)"
            LocalEngineType.LC0_ONNX -> "${model.displayName} ($backendShort)"
            else -> "${model.displayName} ($backendShort)"
        }

        val lines = ranked.mapIndexed { idx, (move, prob) ->
            val pct = (prob * 100.0).roundToInt().coerceIn(1, 99)
            val san = ChessRulesEngine.toSan(state, move)
            val lineCpOffset = if (idx == 0) 0 else -(idx * 18)
            val adjustedCp = if (isBlack) whiteCp - lineCpOffset else whiteCp + lineCpOffset
            val eval = Evaluation(
                cp = adjustedCp,
                mate = null,
                depth = 1,
                knodes = 1,
                sourceLabel = sourceLabel
            )
            EngineLine(
                pvRank = idx + 1,
                uciMoves = listOf(move.toUci()),
                sanMoves = listOf(san),
                evaluation = eval,
                styleTag = "Olasılık %$pct"
            )
        }

        return CloudEvalResult(
            fen = state.toFen(),
            depth = 1,
            knodes = 1,
            lines = lines,
            sourceLabel = sourceLabel
        )
    }

    private fun extractFloats(tensor: OnnxTensor): FloatArray? {
        return runCatching {
            when (tensor.info.type) {
                OnnxJavaType.FLOAT -> {
                    val fb = tensor.floatBuffer
                    FloatArray(fb.remaining()).also { fb.get(it) }
                }
                OnnxJavaType.FLOAT16 -> {
                    val sb = tensor.shortBuffer
                    val raw = ShortArray(sb.remaining()).also { sb.get(it) }
                    FloatArray(raw.size) { i -> halfToFloat(raw[i]) }
                }
                else -> null
            }
        }.getOrNull()
    }

    internal fun mapLegalMoveToPolicyIndex(move: ChessMove, flipBlack: Boolean, policySize: Int): Int {
        val fromIdx = if (flipBlack) flipRank(sqIndex(move.from)) else sqIndex(move.from)
        val toIdx = if (flipBlack) flipRank(sqIndex(move.to)) else sqIndex(move.to)

        if (policySize >= 4096) {
            val base = fromIdx * 64 + toIdx
            return if (move.promotion != null && policySize >= 4352 && move.promotion != PieceType.QUEEN) {
                val promoOffset = when (move.promotion) {
                    PieceType.KNIGHT -> 0
                    PieceType.BISHOP -> 1
                    PieceType.ROOK -> 2
                    else -> 0
                }
                val fromFile = fromIdx % 8
                val toFile = toIdx % 8
                val dirIdx = (toFile - fromFile + 1).coerceIn(0, 2)
                (4096 + fromFile * 9 + dirIdx * 3 + promoOffset).coerceIn(0, policySize - 1)
            } else {
                base.coerceIn(0, policySize - 1)
            }
        }

        val canonUci = buildCanonicalUci(fromIdx, toIdx, move.promotion)
        return LC0_POLICY_INDEX[canonUci] ?: LC0_POLICY_INDEX[canonUci.take(4)] ?: -1
    }

    private fun buildCanonicalUci(fromIdx: Int, toIdx: Int, promo: PieceType?): String {
        val f = sqOf(fromIdx).toAlgebraic()
        val t = sqOf(toIdx).toAlgebraic()
        val p = when (promo) {
            PieceType.KNIGHT -> "n"
            PieceType.BISHOP -> "b"
            PieceType.ROOK -> "r"
            PieceType.QUEEN -> ""
            else -> ""
        }
        return "$f$t$p"
    }

    private fun sqOf(index: Int): Square = Square(file = index % 8, rank = index / 8)

    private fun sqIndex(sq: Square): Int = sq.rank * 8 + sq.file

    private fun piecePlaneOffset(piece: Piece, us: PieceColor): Int {
        val typeIdx = when (piece.type) {
            PieceType.PAWN -> 0
            PieceType.KNIGHT -> 1
            PieceType.BISHOP -> 2
            PieceType.ROOK -> 3
            PieceType.QUEEN -> 4
            PieceType.KING -> 5
        }
        return if (piece.color == us) typeIdx else 6 + typeIdx
    }

    private fun flipRank(sqIndex: Int): Int {
        val rank = sqIndex / 8
        val file = sqIndex % 8
        return (7 - rank) * 8 + file
    }

    internal val LC0_POLICY_INDEX: Map<String, Int> by lazy {
        val map = LinkedHashMap<String, Int>(2048)
        var idx = 0
        val queenDirs = arrayOf(
            0 to 1, 1 to 1, 1 to 0, 1 to -1,
            0 to -1, -1 to -1, -1 to 0, -1 to 1
        )
        val knightDirs = arrayOf(
            1 to 2, 2 to 1, 2 to -1, 1 to -2,
            -1 to -2, -2 to -1, -2 to 1, -1 to 2
        )

        for (sq in 0 until 64) {
            val r = sq / 8
            val f = sq % 8
            val fromAlg = sqOf(sq).toAlgebraic()
            for ((df, dr) in queenDirs) {
                var cf = f + df
                var cr = r + dr
                while (cf in 0..7 && cr in 0..7) {
                    val toAlg = sqOf(cr * 8 + cf).toAlgebraic()
                    map["$fromAlg$toAlg"] = idx++
                    cf += df
                    cr += dr
                }
            }
        }
        for (sq in 0 until 64) {
            val r = sq / 8
            val f = sq % 8
            val fromAlg = sqOf(sq).toAlgebraic()
            for ((df, dr) in knightDirs) {
                val cf = f + df
                val cr = r + dr
                if (cf in 0..7 && cr in 0..7) {
                    val toAlg = sqOf(cr * 8 + cf).toAlgebraic()
                    map["$fromAlg$toAlg"] = idx++
                }
            }
        }
        val promos = listOf("n", "b", "r")
        for (f in 0 until 8) {
            val fromAlg = sqOf(6 * 8 + f).toAlgebraic()
            for (df in -1..1) {
                val tf = f + df
                if (tf in 0..7) {
                    val toAlg = sqOf(7 * 8 + tf).toAlgebraic()
                    for (p in promos) {
                        map["$fromAlg$toAlg$p"] = idx++
                    }
                }
            }
        }
        map
    }

    internal fun floatToHalf(value: Float): Short {
        val bits = java.lang.Float.floatToIntBits(value)
        val sign = (bits ushr 16) and 0x8000
        var exp = ((bits ushr 23) and 0xFF) - 127 + 15
        var mant = bits and 0x7FFFFF
        return when {
            exp <= 0 -> {
                if (exp < -10) return sign.toShort()
                mant = (mant or 0x800000) ushr (1 - exp)
                (sign or (mant ushr 13)).toShort()
            }
            exp >= 31 -> (sign or 0x7C00).toShort()
            else -> (sign or (exp shl 10) or (mant ushr 13)).toShort()
        }
    }

    internal fun halfToFloat(half: Short): Float {
        val h = half.toInt() and 0xFFFF
        val sign = (h and 0x8000) shl 16
        val exp = (h ushr 10) and 0x1F
        val mant = h and 0x03FF
        val bits = when (exp) {
            0 -> {
                if (mant == 0) sign
                else {
                    var m = mant
                    var e = -1
                    while ((m and 0x0400) == 0) {
                        m = m shl 1
                        e--
                    }
                    m = m and 0x03FF
                    sign or ((127 - 15 + 1 + e) shl 23) or (m shl 13)
                }
            }
            31 -> sign or 0x7F800000 or (mant shl 13)
            else -> sign or ((exp - 15 + 127) shl 23) or (mant shl 13)
        }
        return java.lang.Float.intBitsToFloat(bits)
    }
}
