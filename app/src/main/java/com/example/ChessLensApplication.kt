package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import com.example.core.engine.NativeStockfishEngine
import com.example.core.engine.OnnxChessEngine
import com.example.core.engine.SyzygyTablebaseManager
import com.example.di.AppContainer

/**
 * Application entry point handling OS memory pressure (`onTrimMemory`) cleanly across all
 * native/RAM caches (L1 eval cache, Explorer cache, idle ONNX sessions, Syzygy LRU, Stockfish ADPF).
 */
class ChessLensApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        NativeStockfishEngine.attachContext(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            AppContainer.getInstanceIfCreated()?.let { container ->
                container.unifiedEngine.clearCache()
                container.gameRepository.trimMemoryCaches()
            }
            SyzygyTablebaseManager.trimMemoryCache()
            OnnxChessEngine.releaseSessionIfIdle()
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            NativeStockfishEngine.onTrimMemory(severe = true)
        } else if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            NativeStockfishEngine.onTrimMemory(severe = false)
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        AppContainer.getInstanceIfCreated()?.let { container ->
            container.unifiedEngine.clearCache()
            container.gameRepository.trimMemoryCaches()
        }
        SyzygyTablebaseManager.trimMemoryCache()
        OnnxChessEngine.releaseSessionIfIdle()
        NativeStockfishEngine.onTrimMemory(severe = true)
    }
}
