package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.audio.SoundPack
import com.example.core.chess.BoardInputMode
import com.example.core.chess.BoardInteractionSettings
import com.example.core.chess.PieceAnimationSpeed
import com.example.core.engine.EngineExecutionMode
import com.example.core.engine.EngineSettings
import com.example.core.engine.LocalEngineType
import com.example.ui.theme.BoardThemePalette
import com.example.ui.theme.ChessPieceSet
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "kare_analiz_prefs")

data class UserSessionData(
    val username: String = "",
    val accessToken: String? = null,
    val isAuthenticatedOAuth: Boolean = false,
    val boardTheme: BoardThemePalette = BoardThemePalette.WALNUT,
    val pieceSet: ChessPieceSet = ChessPieceSet.CBURNETT,
    val showCoordinates: Boolean = true,
    val boardInteraction: BoardInteractionSettings = BoardInteractionSettings(),
    val targetElo: Int = 1800,
    val pendingPkceVerifier: String? = null,
    val pendingPkceState: String? = null,
    val engineSettings: EngineSettings = EngineSettings()
) {
    val hasActiveUser: Boolean get() = username.isNotBlank()
}

class SessionPreferences(private val context: Context) {

    private object Keys {
        val USERNAME = stringPreferencesKey("lichess_username")
        val ACCESS_TOKEN = stringPreferencesKey("lichess_access_token")
        val IS_OAUTH = booleanPreferencesKey("is_oauth_session")
        val BOARD_THEME = stringPreferencesKey("board_theme")
        val PIECE_SET = stringPreferencesKey("piece_set")
        val SHOW_COORDS = booleanPreferencesKey("show_coordinates")
        val SOUND_PACK = stringPreferencesKey("sound_pack")
        val BOARD_INPUT_MODE = stringPreferencesKey("board_input_mode")
        val CONFIRM_MOVE = booleanPreferencesKey("confirm_move")
        val PIECE_ANIM_SPEED = stringPreferencesKey("piece_anim_speed")
        val TARGET_ELO = intPreferencesKey("target_elo")
        val PKCE_VERIFIER = stringPreferencesKey("pkce_verifier")
        val PKCE_STATE = stringPreferencesKey("pkce_state")

        val ENGINE_EXEC_MODE = stringPreferencesKey("engine_exec_mode")
        val ENGINE_LOCAL_TYPE = stringPreferencesKey("engine_local_type")
        val ENGINE_ACTIVE_MODEL_ID = stringPreferencesKey("engine_active_model_id")
        val ENGINE_DEPTH = intPreferencesKey("engine_depth")
        val ENGINE_MULTIPV = intPreferencesKey("engine_multipv")
        val ENGINE_THREADS = intPreferencesKey("engine_threads")
        val ENGINE_HASH_MB = intPreferencesKey("engine_hash_mb")
        val ENGINE_MAIA_ELO = intPreferencesKey("engine_maia_elo")
        val ENGINE_HYBRID_NNUE = booleanPreferencesKey("engine_hybrid_nnue")
        val ENGINE_PARALLEL_BATCH = booleanPreferencesKey("engine_parallel_batch")
        val ENGINE_TABLEBASE = booleanPreferencesKey("engine_tablebase")
        val ENGINE_REFEREE_CHECK = booleanPreferencesKey("engine_referee_check")
        val ENGINE_ADAPTIVE_BUDGET = booleanPreferencesKey("engine_adaptive_budget")
    }

    val sessionFlow: Flow<UserSessionData> = context.dataStore.data.map { prefs ->
        val theme = runCatching {
            BoardThemePalette.valueOf(prefs[Keys.BOARD_THEME] ?: BoardThemePalette.WALNUT.name)
        }.getOrDefault(BoardThemePalette.WALNUT)
        val pieceSet = runCatching {
            ChessPieceSet.valueOf(prefs[Keys.PIECE_SET] ?: ChessPieceSet.CBURNETT.name)
        }.getOrDefault(ChessPieceSet.CBURNETT)
        val soundPack = runCatching {
            SoundPack.valueOf(prefs[Keys.SOUND_PACK] ?: SoundPack.STANDARD.name)
        }.getOrDefault(SoundPack.STANDARD)
        val inputMode = runCatching {
            BoardInputMode.valueOf(prefs[Keys.BOARD_INPUT_MODE] ?: BoardInputMode.BOTH.name)
        }.getOrDefault(BoardInputMode.BOTH)
        val animSpeed = runCatching {
            PieceAnimationSpeed.valueOf(prefs[Keys.PIECE_ANIM_SPEED] ?: PieceAnimationSpeed.NORMAL.name)
        }.getOrDefault(PieceAnimationSpeed.NORMAL)

        val engineSettings = EngineSettings(
            executionMode = EngineExecutionMode.fromNameOrDefault(prefs[Keys.ENGINE_EXEC_MODE]),
            localEngine = LocalEngineType.fromNameOrDefault(prefs[Keys.ENGINE_LOCAL_TYPE]),
            activeModelId = prefs[Keys.ENGINE_ACTIVE_MODEL_ID].orEmpty(),
            depth = (prefs[Keys.ENGINE_DEPTH] ?: 14).coerceIn(8, 20),
            multiPv = (prefs[Keys.ENGINE_MULTIPV] ?: 3).coerceIn(1, 3),
            threads = (prefs[Keys.ENGINE_THREADS] ?: 2).coerceIn(1, 4),
            hashMb = (prefs[Keys.ENGINE_HASH_MB] ?: 32).coerceIn(16, 128),
            maiaElo = (prefs[Keys.ENGINE_MAIA_ELO] ?: 1500).coerceIn(600, 2600),
            hybridNnueEnabled = prefs[Keys.ENGINE_HYBRID_NNUE] ?: true,
            parallelBatchEnabled = prefs[Keys.ENGINE_PARALLEL_BATCH] ?: true,
            tablebaseEnabled = prefs[Keys.ENGINE_TABLEBASE] ?: true,
            refereeCrossCheckEnabled = prefs[Keys.ENGINE_REFEREE_CHECK] ?: true,
            adaptiveBudgetEnabled = prefs[Keys.ENGINE_ADAPTIVE_BUDGET] ?: true
        )

        UserSessionData(
            username = prefs[Keys.USERNAME].orEmpty(),
            accessToken = prefs[Keys.ACCESS_TOKEN],
            isAuthenticatedOAuth = prefs[Keys.IS_OAUTH] ?: false,
            boardTheme = theme,
            pieceSet = pieceSet,
            showCoordinates = prefs[Keys.SHOW_COORDS] ?: true,
            boardInteraction = BoardInteractionSettings(
                soundPack = soundPack,
                inputMode = inputMode,
                confirmMove = prefs[Keys.CONFIRM_MOVE] ?: false,
                animationSpeed = animSpeed
            ),
            targetElo = (prefs[Keys.TARGET_ELO] ?: 1800).coerceIn(800, 3200),
            pendingPkceVerifier = prefs[Keys.PKCE_VERIFIER],
            pendingPkceState = prefs[Keys.PKCE_STATE],
            engineSettings = engineSettings
        )
    }

    suspend fun savePendingPkce(verifier: String, state: String) {
        context.dataStore.edit {
            it[Keys.PKCE_VERIFIER] = verifier
            it[Keys.PKCE_STATE] = state
        }
    }

    suspend fun clearPendingPkce() {
        context.dataStore.edit {
            it.remove(Keys.PKCE_VERIFIER)
            it.remove(Keys.PKCE_STATE)
        }
    }

    suspend fun saveOAuthSession(username: String, token: String) {
        context.dataStore.edit {
            it[Keys.USERNAME] = username
            it[Keys.ACCESS_TOKEN] = token
            it[Keys.IS_OAUTH] = true
            it.remove(Keys.PKCE_VERIFIER)
            it.remove(Keys.PKCE_STATE)
        }
    }

    suspend fun saveLookupUsername(username: String) {
        context.dataStore.edit {
            it[Keys.USERNAME] = username.trim()
            it.remove(Keys.ACCESS_TOKEN)
            it.remove(Keys.IS_OAUTH)
        }
    }

    suspend fun setBoardTheme(theme: BoardThemePalette) {
        context.dataStore.edit { it[Keys.BOARD_THEME] = theme.name }
    }

    suspend fun setPieceSet(pieceSet: ChessPieceSet) {
        context.dataStore.edit { it[Keys.PIECE_SET] = pieceSet.name }
    }

    suspend fun setShowCoordinates(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_COORDS] = show }
    }

    suspend fun updateBoardInteraction(settings: BoardInteractionSettings) {
        context.dataStore.edit {
            it[Keys.SOUND_PACK] = settings.soundPack.name
            it[Keys.BOARD_INPUT_MODE] = settings.inputMode.name
            it[Keys.CONFIRM_MOVE] = settings.confirmMove
            it[Keys.PIECE_ANIM_SPEED] = settings.animationSpeed.name
        }
    }

    suspend fun setTargetElo(targetElo: Int) {
        context.dataStore.edit { it[Keys.TARGET_ELO] = targetElo.coerceIn(800, 3200) }
    }

    suspend fun updateEngineSettings(settings: EngineSettings) {
        context.dataStore.edit {
            it[Keys.ENGINE_EXEC_MODE] = settings.executionMode.name
            it[Keys.ENGINE_LOCAL_TYPE] = settings.localEngine.name
            it[Keys.ENGINE_ACTIVE_MODEL_ID] = settings.activeModelId
            it[Keys.ENGINE_DEPTH] = settings.safeDepth
            it[Keys.ENGINE_MULTIPV] = settings.safeMultiPv
            it[Keys.ENGINE_THREADS] = settings.safeThreads
            it[Keys.ENGINE_HASH_MB] = settings.safeHashMb
            it[Keys.ENGINE_MAIA_ELO] = settings.safeMaiaElo
            it[Keys.ENGINE_HYBRID_NNUE] = settings.hybridNnueEnabled
            it[Keys.ENGINE_PARALLEL_BATCH] = settings.parallelBatchEnabled
            it[Keys.ENGINE_TABLEBASE] = settings.tablebaseEnabled
            it[Keys.ENGINE_REFEREE_CHECK] = settings.refereeCrossCheckEnabled
            it[Keys.ENGINE_ADAPTIVE_BUDGET] = settings.adaptiveBudgetEnabled
        }
    }

    suspend fun signOut() {
        context.dataStore.edit {
            it.remove(Keys.USERNAME)
            it.remove(Keys.ACCESS_TOKEN)
            it.remove(Keys.IS_OAUTH)
            it.remove(Keys.PKCE_VERIFIER)
            it.remove(Keys.PKCE_STATE)
        }
    }
}
