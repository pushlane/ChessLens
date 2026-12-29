package com.example.core.engine

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PerformanceHintManager
import android.os.PowerManager
import android.os.Process
import androidx.compose.runtime.Immutable

@Immutable
data class ThermalEngineSnapshot(
    val statusLabelTr: String = "Serin • Tam Hız",
    val thermalCode: Int = 0,
    val thermalHeadroom: Float = -1f, // API 30+ [0.0..1.0+], -1f = unsupported/unavailable
    val batteryPct: Int = 100,
    val isPowerSave: Boolean = false,
    val isThrottled: Boolean = false,
    val adpfSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
    val threadScale: Float = 1.0f,
    val budgetScale: Float = 1.0f,
    val recommendedMaxParallelGames: Int = 2
) {
    fun effectiveThreads(requested: Int, maxAllowed: Int = 6): Int {
        val cap = requested.coerceIn(1, maxAllowed.coerceAtLeast(1))
        val scaled = (cap * threadScale).toInt()
        return scaled.coerceIn(1, cap)
    }

    fun effectiveNodes(baseNodes: Long): Long {
        val scaled = (baseNodes * budgetScale).toLong()
        return scaled.coerceAtLeast(6_000L)
    }

    /**
     * Thermal-adaptive depth for Module 1 Pass-2 MultiPV=3 surgical scanning (16..20).
     * Holds full depth while thermal headroom is comfortable (< 0.85) and drops smoothly under heat.
     */
    fun effectivePass2Depth(minDepth: Int = 16, maxDepth: Int = 20): Int = when {
        thermalCode >= 4 || thermalHeadroom >= 0.98f -> minDepth
        thermalCode == 3 || thermalHeadroom >= 0.92f -> (minDepth + 1).coerceAtMost(maxDepth)
        thermalCode == 2 || isPowerSave || thermalHeadroom >= 0.85f -> (minDepth + 2).coerceAtMost(maxDepth)
        thermalCode == 1 -> (maxDepth - 1).coerceAtLeast(minDepth)
        else -> maxDepth
    }

    val headroomSummaryTr: String
        get() = if (thermalHeadroom in 0f..2f) {
            val pct = (thermalHeadroom * 100f).toInt().coerceIn(0, 150)
            "Termal Yük %$pct"
        } else {
            "Termal Kod $thermalCode"
        }
}

/**
 * Android Dynamic Performance Framework (ADPF) Hint Session controller (Android 12+ / API 31+).
 * Communicates real engine worker thread work durations to the Android scheduler so big/prime cores
 * ramp up quickly during foreground interactive analysis and conserve power cleanly during background
 * batch analysis (`setPreferPowerEfficiency` on Android 15+ / API 35+).
 */
class AdpfHintSessionController(private val appContext: Context) {
    private val lock = Any()
    private var session: PerformanceHintManager.Session? = null
    private var lastPowerEfficiencyMode: Boolean? = null

    val isSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val isSessionActive: Boolean
        get() = synchronized(lock) { session != null }

    fun ensureSession(
        targetWorkDurationNs: Long = 16_000_000L,
        preferPowerEfficiency: Boolean = false
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return synchronized(lock) {
            val existing = session
            if (existing != null) {
                if (lastPowerEfficiencyMode != preferPowerEfficiency) {
                    applyPowerEfficiencyHintLocked(existing, preferPowerEfficiency)
                }
                return@synchronized true
            }
            val manager = runCatching {
                appContext.getSystemService(PerformanceHintManager::class.java)
            }.getOrNull() ?: return@synchronized false

            val tids = intArrayOf(Process.myTid())
            val created = runCatching {
                manager.createHintSession(tids, targetWorkDurationNs.coerceAtLeast(1_000_000L))
            }.getOrNull() ?: return@synchronized false

            session = created
            applyPowerEfficiencyHintLocked(created, preferPowerEfficiency)
            true
        }
    }

    fun reportActualWorkDuration(
        actualDurationNs: Long,
        targetWorkDurationNs: Long = 16_000_000L,
        preferPowerEfficiency: Boolean = false
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (actualDurationNs <= 0L) return
        synchronized(lock) {
            val active = session ?: run {
                if (!ensureSession(targetWorkDurationNs, preferPowerEfficiency)) return
                session
            } ?: return
            if (lastPowerEfficiencyMode != preferPowerEfficiency) {
                applyPowerEfficiencyHintLocked(active, preferPowerEfficiency)
            }
            runCatching {
                active.reportActualWorkDuration(actualDurationNs.coerceAtLeast(100_000L))
            }
        }
    }

    fun close() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        synchronized(lock) {
            runCatching { session?.close() }
            session = null
            lastPowerEfficiencyMode = null
        }
    }

    /**
     * Invokes Android 15+ (API 35) `PerformanceHintManager.Session.setPreferPowerEfficiency(Boolean)`
     * cleanly when available, allowing background batch analysis to target sustained efficiency
     * without hard thermal throttling.
     */
    private fun applyPowerEfficiencyHintLocked(
        activeSession: PerformanceHintManager.Session,
        preferPowerEfficiency: Boolean
    ) {
        lastPowerEfficiencyMode = preferPowerEfficiency
        if (Build.VERSION.SDK_INT >= 35) {
            runCatching {
                val method = activeSession.javaClass.getMethod(
                    "setPreferPowerEfficiency",
                    Boolean::class.javaPrimitiveType
                )
                method.invoke(activeSession, preferPowerEfficiency)
            }
        }
    }
}

/**
 * Monitors Android `PowerManager.getCurrentThermalStatus()` (API 29+),
 * `PowerManager.getThermalHeadroom(forecastSeconds)` (API 30+), and battery/power-save state
 * to hold full core performance while headroom is abundant and throttle smoothly before the OS
 * hard-clamps CPU clocks.
 */
object ThermalEngineGovernor {

    @Volatile
    private var lastHeadroomFetchMs: Long = 0L

    @Volatile
    private var cachedHeadroom: Float = -1f

    fun snapshot(context: Context): ThermalEngineSnapshot {
        val pm = context.getSystemService(PowerManager::class.java)
        val isPowerSave = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false)
        val thermalCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE }.getOrDefault(0)
        } else 0

        val headroom = readThermalHeadroom(pm)
        val batteryPct = readBatteryPercent(context)
        val isLowBattery = batteryPct in 1..18

        return computeSnapshot(
            thermalCode = thermalCode,
            batteryPct = batteryPct,
            isPowerSave = isPowerSave || isLowBattery,
            thermalHeadroom = headroom
        )
    }

    /**
     * `PowerManager.getThermalHeadroom(10)` is rate-limited by Android (~10s window),
     * so we cache it for 10 seconds to stay compliant and zero-cost on hot paths.
     */
    private fun readThermalHeadroom(pm: PowerManager?): Float {
        if (pm == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return -1f
        val now = System.currentTimeMillis()
        if (now - lastHeadroomFetchMs < 10_000L) {
            return cachedHeadroom
        }
        val raw = runCatching { pm.getThermalHeadroom(10) }.getOrDefault(Float.NaN)
        lastHeadroomFetchMs = now
        cachedHeadroom = if (raw.isFinite() && raw >= 0f) raw else -1f
        return cachedHeadroom
    }

    internal fun computeSnapshot(
        thermalCode: Int,
        batteryPct: Int,
        isPowerSave: Boolean,
        thermalHeadroom: Float = -1f
    ): ThermalEngineSnapshot {
        val validHeadroom = thermalHeadroom.isFinite() && thermalHeadroom >= 0f
        return when {
            thermalCode >= 4 || (validHeadroom && thermalHeadroom >= 1.0f) -> ThermalEngineSnapshot(
                statusLabelTr = "Aşırı Sıcak • Koruma Modu",
                thermalCode = thermalCode,
                thermalHeadroom = if (validHeadroom) thermalHeadroom else -1f,
                batteryPct = batteryPct,
                isPowerSave = isPowerSave,
                isThrottled = true,
                threadScale = 0.30f,
                budgetScale = 0.50f,
                recommendedMaxParallelGames = 1
            )
            thermalCode == 3 || (validHeadroom && thermalHeadroom >= 0.92f) -> ThermalEngineSnapshot(
                statusLabelTr = "Sıcak • Kademeli Düşüş",
                thermalCode = thermalCode,
                thermalHeadroom = if (validHeadroom) thermalHeadroom else -1f,
                batteryPct = batteryPct,
                isPowerSave = isPowerSave,
                isThrottled = true,
                threadScale = 0.45f,
                budgetScale = 0.65f,
                recommendedMaxParallelGames = 1
            )
            thermalCode == 2 || isPowerSave || (validHeadroom && thermalHeadroom >= 0.85f) -> ThermalEngineSnapshot(
                statusLabelTr = if (isPowerSave) "Pil Tasarrufu • Dengeli" else "Ilık • ADPF Dengeli",
                thermalCode = thermalCode,
                thermalHeadroom = if (validHeadroom) thermalHeadroom else -1f,
                batteryPct = batteryPct,
                isPowerSave = isPowerSave,
                isThrottled = true,
                threadScale = 0.55f, // Clean 4 -> 2 thread step-down to prevent stalls
                budgetScale = 0.78f,
                recommendedMaxParallelGames = 1
            )
            thermalCode == 1 || (validHeadroom && thermalHeadroom >= 0.75f) -> ThermalEngineSnapshot(
                statusLabelTr = "Normal • Yüksek Hız",
                thermalCode = thermalCode,
                thermalHeadroom = if (validHeadroom) thermalHeadroom else -1f,
                batteryPct = batteryPct,
                isPowerSave = isPowerSave,
                isThrottled = false,
                threadScale = 0.90f,
                budgetScale = 0.94f,
                recommendedMaxParallelGames = 2
            )
            else -> ThermalEngineSnapshot(
                statusLabelTr = "Serin • Tam Performans",
                thermalCode = thermalCode,
                thermalHeadroom = if (validHeadroom) thermalHeadroom else -1f,
                batteryPct = batteryPct,
                isPowerSave = isPowerSave,
                isThrottled = false,
                threadScale = 1.0f,
                budgetScale = 1.0f,
                recommendedMaxParallelGames = 2
            )
        }
    }

    private fun readBatteryPercent(context: Context): Int = runCatching {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 100
    }.getOrDefault(100)
}
