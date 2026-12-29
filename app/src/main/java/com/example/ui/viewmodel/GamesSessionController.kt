package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import com.example.core.chess.GameSummaryItem
import com.example.data.local.SessionPreferences
import com.example.data.local.UserSessionData
import com.example.data.remote.LichessAuthManager
import com.example.data.repository.GameRepository
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Modular StateHolder managing Lichess authentication (OAuth2 PKCE + public lookup),
 * user session preferences, cached games list, search/perf filters, and PGN/FEN/URL/Study imports.
 */
class GamesSessionController(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val crashGuard: CoroutineExceptionHandler,
    val prefs: SessionPreferences,
    private val gameRepo: GameRepository,
    private val onOpenImportedGame: (GameSummaryItem) -> Unit
) {
    val session: StateFlow<UserSessionData> = prefs.sessionFlow
        .stateIn(scope, SharingStarted.Eagerly, UserSessionData())

    // Narrow username stream prevents Room re-queries when theme, coordinates, engine, or puzzle Elo changes
    val activeUsernameFlow = session
        .map { it.username }
        .distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    val games: StateFlow<List<GameSummaryItem>> = activeUsernameFlow
        .flatMapLatest { gameRepo.observeGames(it) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Lightweight Room projection omitting heavy `pgn` & `analysisJson` columns for smooth GamesScreen scrolling. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val gameListItems: StateFlow<List<GameSummaryItem>> = activeUsernameFlow
        .flatMapLatest { gameRepo.observeGameListLightweight(it) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _gamesUi = MutableStateFlow(GamesUiState())
    val gamesUi: StateFlow<GamesUiState> = _gamesUi.asStateFlow()

    fun startLichessOAuth() {
        scope.launch(crashGuard) {
            _gamesUi.update { it.copy(authError = null) }
            val pkce = LichessAuthManager.createPkceRequest()
            prefs.savePendingPkce(pkce.verifier, pkce.state)
            runCatching {
                LichessAuthManager.launchBrowserAuth(appContext, pkce.authUrl)
            }.onFailure { err ->
                _gamesUi.update { it.copy(authError = "Tarayıcı açılamadı: ${err.localizedMessage}") }
            }
        }
    }

    fun handleOAuthCallback(uri: Uri, onAuthenticated: () -> Unit = {}) {
        val code = uri.getQueryParameter("code")
        val state = uri.getQueryParameter("state")
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            _gamesUi.update { it.copy(authError = "Lichess girişi iptal edildi ($error).") }
            return
        }
        if (code.isNullOrBlank() || state.isNullOrBlank()) return

        scope.launch(crashGuard) {
            val currentSession = prefs.sessionFlow.first()
            if (currentSession.pendingPkceVerifier.isNullOrBlank() || currentSession.pendingPkceState != state) {
                _gamesUi.update { it.copy(authError = "OAuth güvenlik doğrulaması (state) eşleşmedi. Lütfen tekrar deneyin.") }
                prefs.clearPendingPkce()
                return@launch
            }
            _gamesUi.update { it.copy(isRefreshing = true, authError = null) }
            val tokenRes = gameRepo.lichessApi.exchangePkceToken(
                clientId = LichessAuthManager.CLIENT_ID,
                code = code,
                codeVerifier = currentSession.pendingPkceVerifier,
                redirectUri = LichessAuthManager.REDIRECT_URI
            )
            tokenRes.onSuccess { token ->
                val accountRes = gameRepo.lichessApi.fetchMyAccount(token)
                accountRes.onSuccess { profile ->
                    prefs.saveOAuthSession(profile.username, token)
                    _gamesUi.update { it.copy(profile = profile, isRefreshing = false) }
                    refreshGames(forceUsername = profile.username, forceToken = token)
                    onAuthenticated()
                }.onFailure { err ->
                    prefs.clearPendingPkce()
                    _gamesUi.update { it.copy(isRefreshing = false, authError = err.localizedMessage) }
                }
            }.onFailure { err ->
                prefs.clearPendingPkce()
                _gamesUi.update { it.copy(isRefreshing = false, authError = err.localizedMessage) }
            }
        }
    }

    fun loginWithPublicUsername(username: String, onSuccess: () -> Unit = {}) {
        val trimmed = username.trim()
        if (trimmed.length < 2) {
            _gamesUi.update { it.copy(authError = "Geçerli bir Lichess kullanıcı adı girin.") }
            return
        }
        scope.launch(crashGuard) {
            _gamesUi.update { it.copy(isRefreshing = true, authError = null) }
            gameRepo.lichessApi.fetchPublicProfile(trimmed)
                .onSuccess { profile ->
                    prefs.saveLookupUsername(profile.username)
                    _gamesUi.update { it.copy(profile = profile, isRefreshing = false) }
                    refreshGames(forceUsername = profile.username, forceToken = null)
                    onSuccess()
                }
                .onFailure { err ->
                    _gamesUi.update { it.copy(isRefreshing = false, authError = err.localizedMessage) }
                }
        }
    }

    fun signOut() {
        scope.launch(crashGuard) {
            prefs.signOut()
            _gamesUi.update { it.copy(profile = null, gamesError = null, authError = null) }
        }
    }

    fun updateGamesFilter(
        perf: String? = null,
        search: String? = null,
        onlyLosses: Boolean? = null,
        onlyAnalyzed: Boolean? = null
    ) {
        _gamesUi.update {
            it.copy(
                perfFilter = perf ?: it.perfFilter,
                searchQuery = search ?: it.searchQuery,
                onlyLosses = onlyLosses ?: it.onlyLosses,
                onlyAnalyzed = onlyAnalyzed ?: it.onlyAnalyzed
            )
        }
    }

    fun refreshGames(
        forceUsername: String? = null,
        forceToken: String? = null,
        maxGames: Int = 500,
        forceFullSync: Boolean = false
    ) {
        val user = forceUsername ?: session.value.username
        if (user.isBlank()) return
        val token = forceToken ?: session.value.accessToken
        scope.launch(crashGuard) {
            _gamesUi.update { it.copy(isRefreshing = true, gamesError = null) }
            gameRepo.refreshUserGames(
                username = user,
                token = token,
                perfType = null,
                maxGames = maxGames,
                forceFullSync = forceFullSync
            )
                .onSuccess {
                    _gamesUi.update { it.copy(isRefreshing = false) }
                }
                .onFailure { err ->
                    _gamesUi.update { it.copy(isRefreshing = false, gamesError = err.localizedMessage) }
                }
        }
    }

    fun importPgn(rawPgn: String, onOpen: (GameSummaryItem) -> Unit) {
        scope.launch(crashGuard) {
            _gamesUi.update { it.copy(isImporting = true, importMessage = null) }
            gameRepo.importPgn(rawPgn, session.value.username)
                .onSuccess { item ->
                    _gamesUi.update { it.copy(isImporting = false, importMessage = null) }
                    onOpenImportedGame(item)
                    onOpen(item)
                }
                .onFailure { err ->
                    _gamesUi.update { it.copy(isImporting = false, importMessage = err.localizedMessage) }
                }
        }
    }

    fun importFen(rawFen: String, onOpen: (GameSummaryItem) -> Unit) {
        scope.launch(crashGuard) {
            _gamesUi.update { it.copy(isImporting = true, importMessage = null) }
            gameRepo.importFen(rawFen, session.value.username)
                .onSuccess { item ->
                    _gamesUi.update { it.copy(isImporting = false, importMessage = null) }
                    onOpenImportedGame(item)
                    onOpen(item)
                }
                .onFailure { err ->
                    _gamesUi.update { it.copy(isImporting = false, importMessage = err.localizedMessage) }
                }
        }
    }

    fun importLichessGameUrl(input: String, onOpen: (GameSummaryItem) -> Unit) {
        scope.launch(crashGuard) {
            _gamesUi.update { it.copy(isImporting = true, importMessage = null) }
            gameRepo.importLichessGame(input, session.value.accessToken, session.value.username)
                .onSuccess { item ->
                    _gamesUi.update { it.copy(isImporting = false, importMessage = null) }
                    onOpenImportedGame(item)
                    onOpen(item)
                }
                .onFailure { err ->
                    _gamesUi.update { it.copy(isImporting = false, importMessage = err.localizedMessage) }
                }
        }
    }

    fun importStudyUrl(input: String, onOpen: (GameSummaryItem) -> Unit) {
        scope.launch(crashGuard) {
            _gamesUi.update { it.copy(isImporting = true, importMessage = null) }
            gameRepo.importStudy(input, session.value.accessToken, session.value.username)
                .onSuccess { item ->
                    _gamesUi.update { it.copy(isImporting = false, importMessage = null) }
                    onOpenImportedGame(item)
                    onOpen(item)
                }
                .onFailure { err ->
                    _gamesUi.update { it.copy(isImporting = false, importMessage = err.localizedMessage) }
                }
        }
    }

    fun deleteGame(id: String) {
        scope.launch(crashGuard) { gameRepo.deleteGame(id) }
    }

    fun clearImportMessage() {
        _gamesUi.update { it.copy(importMessage = null) }
    }
}
