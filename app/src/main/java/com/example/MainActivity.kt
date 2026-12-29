package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.audio.ChessSoundEngine
import com.example.di.AppContainer
import com.example.ui.navigation.KareAnalizApp
import com.example.ui.theme.KareAnalizTheme
import com.example.ui.viewmodel.AppViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Clean Android entry point: initializes edge-to-edge rendering, obtains dependencies via
 * `AppContainer`, forwards Lichess OAuth2 PKCE callbacks, and mounts `KareAnalizApp`.
 */
class MainActivity : ComponentActivity() {

    private val appContainer: AppContainer by lazy {
        AppContainer.getInstance(applicationContext)
    }

    private val appViewModel: AppViewModel by viewModels {
        appContainer.viewModelFactory
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()
        ChessSoundEngine.init(applicationContext)
        handleOAuthIntent(intent)

        setContent {
            val sessionFlow = appViewModel.gamesSession.session
            val themeTupleFlow = remember(sessionFlow) {
                sessionFlow
                    .map { Triple(it.boardTheme, it.pieceSet, it.boardInteraction) }
                    .distinctUntilChanged()
            }
            val initialTheme = remember(sessionFlow) {
                val s = sessionFlow.value
                Triple(s.boardTheme, s.pieceSet, s.boardInteraction)
            }
            val themeTuple by themeTupleFlow.collectAsStateWithLifecycle(initialValue = initialTheme)
            KareAnalizTheme(
                boardTheme = themeTuple.first,
                pieceSet = themeTuple.second,
                boardInteraction = themeTuple.third
            ) {
                KareAnalizApp(viewModel = appViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthIntent(intent)
    }

    private fun handleOAuthIntent(intent: Intent?) {
        runCatching {
            val data = intent?.data ?: return
            if (data.scheme == "com.aistudio.chesslab.qvkmtp" && data.host == "oauth") {
                intent.data = null
                appViewModel.gamesSession.handleOAuthCallback(data)
            }
        }
    }
}
