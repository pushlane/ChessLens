package com.example.core.engine

import android.os.Build
import androidx.compose.runtime.Immutable
import java.io.File

@Immutable
data class BatchThreadTopology(
    val parallelGames: Int,
    val threadsPerEngine: Int
) {
    val totalActiveThreads: Int get() = parallelGames * threadsPerEngine
}

@Immutable
data class CpuSimdProfile(
    val primaryAbi: String,
    val isArm64: Boolean,
    val hasNeon: Boolean,
    val hasFp16: Boolean,
    val hasDotProd: Boolean,
    val hasI8mm: Boolean,
    val coreCount: Int,
    val performanceCoreCount: Int = (coreCount / 2).coerceIn(1, coreCount.coerceAtLeast(1))
) {
    val recommendedProfileTag: String
        get() = when {
            hasI8mm -> "ARMv8.6 i8mm"
            hasDotProd -> "ARMv8.2 dotprod"
            hasFp16 -> "ARMv8.2 FP16"
            hasNeon -> "ARM NEON"
            isArm64 -> "ARM64"
            else -> primaryAbi.uppercase()
        }

    val simdCapabilitiesLabel: String
        get() = buildList {
            if (isArm64) add("ARM64")
            if (hasNeon) add("NEON")
            if (hasDotProd) add("dotprod")
            if (hasI8mm) add("i8mm")
            if (hasFp16) add("FP16")
        }.ifEmpty { listOf(primaryAbi.uppercase()) }.joinToString(" • ")

    val summaryTr: String
        get() = "$recommendedProfileTag • $coreCount Çekirdek ($performanceCoreCount Perf)"

    /** Foreground single-position analysis uses performance cores cleanly without saturating UI thread. */
    val recommendedThreads: Int
        get() = when {
            performanceCoreCount >= 4 && (hasI8mm || hasDotProd) -> performanceCoreCount.coerceIn(2, 6)
            hasI8mm || hasDotProd -> (coreCount / 2).coerceIn(2, 4)
            coreCount >= 6 -> 3
            coreCount >= 4 -> 2
            else -> 1
        }

    val recommendedHashMb: Int
        get() = when {
            hasI8mm || hasDotProd -> 64
            coreCount >= 6 -> 48
            else -> 32
        }

    val estimatedSpeedupLabel: String
        get() = when {
            hasI8mm -> "En Yüksek NNUE Hızı (~1.6x)"
            hasDotProd -> "Yüksek NNUE Hızı (~1.4x)"
            hasFp16 -> "Optimize FP16 (~1.2x)"
            hasNeon -> "Standart NEON (1.0x)"
            else -> "Standart Mobil (1.0x)"
        }

    /**
     * Enforces `parallelGames * threadsPerEngine <= physicalCores` (strictly leaving headroom
     * on multi-core devices when possible) so batch analysis never oversubscribes CPU cores
     * or triggers context-switch thrashing.
     */
    fun optimalBatchTopology(
        requestedParallelGames: Int,
        requestedThreadsPerEngine: Int,
        thermal: ThermalEngineSnapshot = ThermalEngineSnapshot()
    ): BatchThreadTopology {
        val safeCores = coreCount.coerceAtLeast(1)
        val thermalMaxParallel = thermal.recommendedMaxParallelGames.coerceAtLeast(1)
        val parallel = requestedParallelGames
            .coerceIn(1, minOf(thermalMaxParallel, safeCores))

        val maxThreadsPerWorker = (safeCores / parallel).coerceAtLeast(1)
        val thermalScaledReq = thermal.effectiveThreads(requestedThreadsPerEngine)
        val threadsPerEngine = thermalScaledReq.coerceIn(1, maxThreadsPerWorker)
        return BatchThreadTopology(
            parallelGames = parallel,
            threadsPerEngine = threadsPerEngine
        )
    }
}

/**
 * Inspects real device CPU architecture, big/little core clusters (`/sys/devices/system/cpu`),
 * and SIMD flags (`dotprod`, `i8mm`, `NEON`, `FP16`) from `/proc/cpuinfo` and `Build.SUPPORTED_ABIS`
 * to auto-tune Stockfish NNUE thread/hash profiles and prevent CPU oversubscription.
 */
object CpuSimdDetector {
    @Volatile
    private var cached: CpuSimdProfile? = null

    fun detect(): CpuSimdProfile {
        cached?.let { return it }
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "unknown" }
        val isArm64 = abi.contains("arm64", ignoreCase = true)
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

        val features = runCatching {
            val f = File("/proc/cpuinfo")
            if (f.exists() && f.canRead()) {
                f.useLines { lines ->
                    lines
                        .filter { it.startsWith("Features", ignoreCase = true) || it.startsWith("flags", ignoreCase = true) }
                        .joinToString(" ")
                        .lowercase()
                }
            } else ""
        }.getOrDefault("")

        val perfCores = detectPerformanceCoreCount(cores)
        val profile = parseFromFeatures(
            primaryAbi = abi,
            isArm64 = isArm64,
            featuresText = features,
            coreCount = cores,
            performanceCoreCount = perfCores
        )
        cached = profile
        return profile
    }

    /**
     * Reads max frequency per logical core to distinguish Prime/Big performance cores from
     * Little efficiency cores on heterogeneous ARM64 SoCs (Snapdragon/Dimensity/Tensor/Exynos).
     */
    private fun detectPerformanceCoreCount(totalCores: Int): Int {
        if (totalCores <= 2) return totalCores.coerceAtLeast(1)
        val freqs = ArrayList<Long>(totalCores)
        for (cpuIdx in 0 until totalCores) {
            val freqFile = File("/sys/devices/system/cpu/cpu$cpuIdx/cpufreq/cpuinfo_max_freq")
            val freq = runCatching {
                if (freqFile.exists() && freqFile.canRead()) {
                    freqFile.readText().trim().toLongOrNull()
                } else null
            }.getOrNull()
            if (freq != null && freq > 0L) freqs.add(freq)
        }
        if (freqs.size < 2) {
            return (totalCores / 2).coerceIn(1, totalCores)
        }
        val maxFreq = freqs.maxOrNull() ?: return (totalCores / 2).coerceIn(1, totalCores)
        val minFreq = freqs.minOrNull() ?: maxFreq
        if (maxFreq == minFreq) {
            // Homogeneous cores -> reserve 1 core for UI/Compose if >= 4 cores
            return (totalCores - 1).coerceIn(1, totalCores)
        }
        val threshold = (minFreq + ((maxFreq - minFreq) * 0.45)).toLong()
        val bigCores = freqs.count { it >= threshold }
        return bigCores.coerceIn(1, totalCores)
    }

    internal fun parseFromFeatures(
        primaryAbi: String,
        isArm64: Boolean,
        featuresText: String,
        coreCount: Int,
        performanceCoreCount: Int = (coreCount / 2).coerceIn(1, coreCount.coerceAtLeast(1))
    ): CpuSimdProfile {
        val tokens = featuresText.split(' ', '\t', ':').filter { it.isNotBlank() }.toHashSet()
        val hasI8mm = "i8mm" in tokens
        val hasDotProd = "asimddp" in tokens || "dotprod" in tokens
        val hasFp16 = "fphp" in tokens || "asimdhp" in tokens || "fp16" in tokens
        val hasNeon = isArm64 || "asimd" in tokens || "neon" in tokens
        val safeCores = coreCount.coerceAtLeast(1)
        return CpuSimdProfile(
            primaryAbi = primaryAbi,
            isArm64 = isArm64,
            hasNeon = hasNeon,
            hasFp16 = hasFp16,
            hasDotProd = hasDotProd,
            hasI8mm = hasI8mm,
            coreCount = safeCores,
            performanceCoreCount = performanceCoreCount.coerceIn(1, safeCores)
        )
    }
}
