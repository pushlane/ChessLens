package com.example.data.remote

import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.CloudEvalResult
import com.example.core.chess.EngineLine
import com.example.core.chess.Evaluation
import com.example.core.chess.GameSummaryItem
import com.example.core.chess.LichessEngineEnhancements
import com.example.core.chess.OpeningExplorerResult
import com.example.core.chess.OpeningMoveStat
import com.example.core.chess.PgnParser
import com.example.core.chess.PieceColor
import com.example.core.chess.TablebaseResult
import com.example.core.chess.normalizeFen4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class LichessUserProfile(
    val username: String,
    val title: String?,
    val rapidRating: Int?,
    val blitzRating: Int?,
    val bulletRating: Int?,
    val classicalRating: Int?,
    val totalGames: Int
)

class LichessApiClient {

    private val sharedPool = ConnectionPool(8, 5, TimeUnit.MINUTES)

    private val sharedDispatcher = Dispatcher().apply {
        maxRequests = 48
        maxRequestsPerHost = 12
    }

    private val client = OkHttpClient.Builder()
        .dispatcher(sharedDispatcher)
        .connectionPool(sharedPool)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(28, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    // Dedicated longer-timeout client sharing the same TCP/TLS connection pool (supports up to 500 games & player explorer streams)
    private val streamingClient = client.newBuilder()
        .readTimeout(90, TimeUnit.SECONDS)
        .callTimeout(210, TimeUnit.SECONDS)
        .build()

    private val cloudCacheLock = Any()
    private val cloudEvalCache = object : LinkedHashMap<String, CloudEvalResult?>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CloudEvalResult?>?): Boolean =
            size > 512
    }

    private val explorerCacheLock = Any()
    private val explorerCache = object : LinkedHashMap<String, OpeningExplorerResult>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, OpeningExplorerResult>?): Boolean =
            size > 512
    }

    private val tablebaseCacheLock = Any()
    private val tablebaseCache = object : LinkedHashMap<String, TablebaseResult?>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TablebaseResult?>?): Boolean =
            size > 128
    }

    fun clearCaches() {
        synchronized(cloudCacheLock) { cloudEvalCache.clear() }
        synchronized(explorerCacheLock) { explorerCache.clear() }
        synchronized(tablebaseCacheLock) { tablebaseCache.clear() }
    }

    private fun authHeaders(token: String?, accept: String = "application/json"): Request.Builder {
        val builder = Request.Builder()
            .header("Accept", accept)
            .header("User-Agent", "ChessLensAndroid/2.9")
        if (!token.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $token")
        }
        return builder
    }

    /**
     * Executes an OkHttp request with automatic retry + exponential backoff on HTTP 429 (honoring
     * Retry-After up to 3.5s) and transient 502/503/504/IO errors so rapid opening exploration never stalls.
     */
    private suspend inline fun <T> executeWithRetry(
        httpClient: OkHttpClient = client,
        request: Request,
        maxAttempts: Int = 3,
        block: (Response) -> T
    ): T {
        var attempt = 0
        var lastIo: IOException? = null
        while (attempt < maxAttempts) {
            attempt++
            try {
                val res = httpClient.newCall(request).execute()
                val shouldRetry = (res.code == 429 || res.code == 502 || res.code == 503 || res.code == 504) &&
                    attempt < maxAttempts
                if (shouldRetry) {
                    val retryAfterSec = res.header("Retry-After")?.toLongOrNull()
                    res.close()
                    val waitMs = if (retryAfterSec != null && retryAfterSec > 0L) {
                        (retryAfterSec * 1000L).coerceIn(400L, 3_500L)
                    } else {
                        (450L * (1 shl (attempt - 1))).coerceAtMost(2_200L)
                    }
                    delay(waitMs)
                    continue
                }
                return res.use(block)
            } catch (io: IOException) {
                lastIo = io
                if (attempt >= maxAttempts) throw io
                delay(350L * attempt)
            }
        }
        throw lastIo ?: IOException("Ağ isteği başarısız oldu.")
    }

    suspend fun exchangePkceToken(
        clientId: String,
        code: String,
        codeVerifier: String,
        redirectUri: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val form = FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("client_id", clientId)
                .add("code", code)
                .add("code_verifier", codeVerifier)
                .add("redirect_uri", redirectUri)
                .build()
            val req = Request.Builder()
                .url("https://lichess.org/api/token")
                .header("Accept", "application/json")
                .post(form)
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    throw IllegalStateException("Lichess giriş anahtarı alınamadı (HTTP ${res.code}).")
                }
                val json = JSONObject(body)
                json.getString("access_token")
            }
        }
    }

    suspend fun fetchMyAccount(token: String): Result<LichessUserProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val req = authHeaders(token)
                .url("https://lichess.org/api/account")
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) throw IllegalStateException("Lichess profili alınamadı (HTTP ${res.code}).")
                parseProfile(JSONObject(res.body?.string().orEmpty()))
            }
        }
    }

    suspend fun fetchPublicProfile(username: String): Result<LichessUserProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val cleaned = username.trim().removePrefix("@").trim()
            require(cleaned.length >= 2) { "Geçerli bir Lichess kullanıcı adı girin." }
            val safe = URLEncoder.encode(cleaned, "UTF-8")
            val req = authHeaders(null)
                .url("https://lichess.org/api/user/$safe")
                .build()
            client.newCall(req).execute().use { res ->
                if (res.code == 404) throw IllegalArgumentException("'$username' kullanıcı adı Lichess'te bulunamadı.")
                if (!res.isSuccessful) throw IllegalStateException("Kullanıcı profili alınamadı (HTTP ${res.code}).")
                parseProfile(JSONObject(res.body?.string().orEmpty()))
            }
        }
    }

    private fun parseProfile(json: JSONObject): LichessUserProfile {
        val perfs = json.optJSONObject("perfs")
        val count = json.optJSONObject("count")
        val uname = json.optString("username").ifBlank { json.optString("id", "Oyuncu") }
        return LichessUserProfile(
            username = uname,
            title = json.optString("title").takeIf { it.isNotBlank() },
            rapidRating = perfs?.optJSONObject("rapid")?.optInt("rating")?.takeIf { it > 0 },
            blitzRating = perfs?.optJSONObject("blitz")?.optInt("rating")?.takeIf { it > 0 },
            bulletRating = perfs?.optJSONObject("bullet")?.optInt("rating")?.takeIf { it > 0 },
            classicalRating = perfs?.optJSONObject("classical")?.optInt("rating")?.takeIf { it > 0 },
            totalGames = count?.optInt("all") ?: 0
        )
    }

    suspend fun fetchUserGames(
        username: String,
        token: String? = null,
        maxGames: Int = 500,
        perfType: String? = null,
        color: String? = null,
        lightweight: Boolean = false,
        sinceMillis: Long? = null
    ): Result<List<GameSummaryItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanedUser = username.trim().removePrefix("@").trim()
            require(cleanedUser.length >= 2) { "Geçerli bir Lichess kullanıcı adı girin." }
            val safeUser = URLEncoder.encode(cleanedUser, "UTF-8")
            val clampedMax = maxGames.coerceIn(1, 500)
            val perfParam = if (!perfType.isNullOrBlank() && perfType != "all") "&perfType=$perfType" else ""
            val colorParam = if (color == "white" || color == "black") "&color=$color" else ""
            val sinceParam = if (sinceMillis != null && sinceMillis > 0L) "&since=$sinceMillis" else ""
            val detailParams = if (lightweight) {
                "opening=true&pgnInJson=true&moves=true&evals=false&clocks=false&accuracy=false"
            } else {
                "evals=true&clocks=true&opening=true&pgnInJson=true&accuracy=true&moves=true"
            }
            val url = "https://lichess.org/api/games/user/$safeUser?max=$clampedMax&$detailParams$perfParam$colorParam$sinceParam"
            val req = authHeaders(token, accept = "application/x-ndjson")
                .url(url)
                .build()
            streamingClient.newCall(req).execute().use { res ->
                if (res.code == 404) throw IllegalArgumentException("'$username' için maç bulunamadı.")
                if (res.code == 429) throw IllegalStateException("Lichess istek sınırına ulaşıldı. Biraz bekleyip tekrar deneyin.")
                if (!res.isSuccessful) throw IllegalStateException("Maçlar çekilemedi (HTTP ${res.code}).")
                val body = res.body ?: return@use emptyList()
                val parsed = ArrayList<GameSummaryItem>(clampedMax)
                body.charStream().buffered().useLines { lines ->
                    lines.forEach { rawLine ->
                        val trimmed = rawLine.trim()
                        if (trimmed.startsWith("{")) {
                            runCatching { parseGameJson(JSONObject(trimmed), username) }
                                .getOrNull()
                                ?.let { parsed.add(it) }
                        }
                    }
                }
                parsed
            }
        }
    }

    suspend fun fetchSingleGame(gameIdOrUrl: String, token: String? = null): Result<GameSummaryItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanId = extractGameId(gameIdOrUrl)
                    ?: throw IllegalArgumentException("Geçerli bir Lichess maç ID'si veya bağlantısı girin.")
                val url = "https://lichess.org/game/export/$cleanId?evals=true&opening=true&pgnInJson=true&accuracy=true"
                val req = authHeaders(token, accept = "application/json")
                    .url(url)
                    .build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) throw IllegalStateException("Maç bulunamadı (HTTP ${res.code}).")
                    parseGameJson(JSONObject(res.body?.string().orEmpty()), null)
                }
            }
        }

    suspend fun fetchStudyPgn(studyIdOrUrl: String, token: String? = null): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val id = studyIdOrUrl.trim()
                    .substringAfter("lichess.org/study/")
                    .substringBefore("/")
                    .substringBefore("?")
                    .trim()
                if (id.length < 6) throw IllegalArgumentException("Geçerli bir Lichess Study ID girin.")
                val req = authHeaders(token, accept = "application/x-chess-pgn")
                    .url("https://lichess.org/study/$id.pgn")
                    .build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) throw IllegalStateException("Çalışma alınamadı (HTTP ${res.code}). Özel çalışmalar için Lichess girişi gerekir.")
                    res.body?.string().orEmpty()
                }
            }
        }

    suspend fun fetchCloudEval(fen: String, multiPv: Int = 3): Result<CloudEvalResult?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cacheKey = "${normalizeFen4(fen)}|pv$multiPv"
                synchronized(cloudCacheLock) {
                    if (cloudEvalCache.containsKey(cacheKey)) {
                        return@runCatching cloudEvalCache[cacheKey]
                    }
                }
                val encodedFen = URLEncoder.encode(fen.trim(), "UTF-8")
                val url = "https://lichess.org/api/cloud-eval?fen=$encodedFen&multiPv=$multiPv"
                val req = authHeaders(null)
                    .url(url)
                    .build()
                client.newCall(req).execute().use { res ->
                    if (res.code == 404) {
                        synchronized(cloudCacheLock) { cloudEvalCache[cacheKey] = null }
                        return@runCatching null // Position not yet cached in Lichess Cloud
                    }
                    if (res.code == 429) throw IllegalStateException("Lichess bulut analizi yoğun. Kısa süre sonra tekrar deneyin.")
                    if (!res.isSuccessful) throw IllegalStateException("Bulut analizi alınamadı (HTTP ${res.code}).")

                    val json = JSONObject(res.body?.string().orEmpty())
                    val depth = json.optInt("depth", 0)
                    val knodes = json.optInt("knodes", 0)
                    val pvsArray = json.optJSONArray("pvs") ?: JSONArray()
                    val baseState = runCatching { ChessRulesEngine.parseFen(fen) }.getOrNull()
                    val lines = ArrayList<EngineLine>(pvsArray.length())
                    for (i in 0 until pvsArray.length()) {
                        val pv = pvsArray.getJSONObject(i)
                        val cp = if (pv.has("cp") && !pv.isNull("cp")) pv.optInt("cp") else null
                        val mate = if (pv.has("mate") && !pv.isNull("mate")) pv.optInt("mate") else null
                        val movesUci = pv.optString("moves").split(' ').filter { it.isNotBlank() }
                        val sanMoves = if (baseState != null) {
                            ChessRulesEngine.uciLineToSan(baseState, movesUci, maxPlies = 6)
                        } else {
                            ChessRulesEngine.uciLineToSan(fen, movesUci, maxPlies = 6)
                        }
                        val tag = when (i) {
                            0 -> "En İyi"
                            1 -> "Alternatif"
                            else -> "İkinci Plan"
                        }
                        lines.add(
                            EngineLine(
                                pvRank = i + 1,
                                uciMoves = movesUci,
                                sanMoves = sanMoves,
                                evaluation = Evaluation(
                                    cp = cp,
                                    mate = mate,
                                    depth = depth,
                                    knodes = knodes,
                                    sourceLabel = "Lichess Cloud"
                                ),
                                styleTag = tag
                            )
                        )
                    }
                    CloudEvalResult(fen = fen, depth = depth, knodes = knodes, lines = lines).also { parsed ->
                        synchronized(cloudCacheLock) { cloudEvalCache[cacheKey] = parsed }
                    }
                }
            }
        }

    suspend fun fetchOpeningExplorer(
        fen: String,
        masters: Boolean = true,
        token: String? = null
    ): Result<OpeningExplorerResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cacheKey = "${normalizeFen4(fen)}|m$masters"
            synchronized(explorerCacheLock) { explorerCache[cacheKey] }?.let { return@runCatching it }

            val encodedFen = URLEncoder.encode(fen.trim(), "UTF-8").replace("+", "%20")
            val url = if (masters) {
                "https://explorer.lichess.ovh/masters?fen=$encodedFen&moves=10&topGames=0"
            } else {
                "https://explorer.lichess.ovh/lichess?fen=$encodedFen&moves=10&topGames=0&recentGames=0&ratings=1600,1800,2000,2200,2500&speeds=blitz,rapid,classical"
            }
            val req = authHeaders(token)
                .url(url)
                .build()
            executeWithRetry(client, req, maxAttempts = 3) { res ->
                when (res.code) {
                    401 -> throw IllegalStateException("Lichess Açılış Gezgini canlı verileri için ücretsiz Lichess girişi gerekir.")
                    429 -> throw IllegalStateException("Lichess Açılış Gezgini istek sınırına ulaşıldı. Biraz sonra tekrar deneyin.")
                }
                if (!res.isSuccessful) {
                    throw IllegalStateException("Açılış gezgini alınamadı (HTTP ${res.code}).")
                }
                parseExplorerJson(
                    json = JSONObject(res.body?.string().orEmpty()),
                    sourceLabel = if (masters) "Lichess Ustalar" else "Lichess Canlı"
                ).also { parsed ->
                    synchronized(explorerCacheLock) { explorerCache[cacheKey] = parsed }
                }
            }
        }
    }

    /**
     * Rich Opening Explorer query with customizable rating brackets, time controls, and move count
     * for high-win-rate weapon & human-trap discovery (`explorer.lichess.ovh/lichess` or `/masters`).
     */
    suspend fun fetchOpeningExplorerFiltered(
        fen: String,
        masters: Boolean = false,
        ratings: List<Int> = listOf(1400, 1600, 1800, 2000),
        speeds: List<String> = listOf("blitz", "rapid", "classical"),
        maxMoves: Int = 15,
        token: String? = null
    ): Result<OpeningExplorerResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanRatings = ratings.distinct().sorted().joinToString(",")
            val cleanSpeeds = speeds.distinct().sorted().joinToString(",")
            val clampedMoves = maxMoves.coerceIn(5, 20)
            val cacheKey = "${canonicalExplorerFenKey(fen)}|m$masters|r$cleanRatings|s$cleanSpeeds|c$clampedMoves"
            synchronized(explorerCacheLock) { explorerCache[cacheKey] }?.let { return@runCatching it }

            val encodedFen = URLEncoder.encode(fen.trim(), "UTF-8").replace("+", "%20")
            val url = if (masters) {
                "https://explorer.lichess.ovh/masters?fen=$encodedFen&moves=$clampedMoves&topGames=0"
            } else {
                val rParam = if (cleanRatings.isNotBlank()) "&ratings=$cleanRatings" else ""
                val sParam = if (cleanSpeeds.isNotBlank()) "&speeds=$cleanSpeeds" else ""
                "https://explorer.lichess.ovh/lichess?fen=$encodedFen&moves=$clampedMoves&topGames=0&recentGames=0$rParam$sParam"
            }
            val req = authHeaders(token).url(url).build()
            executeWithRetry(client, req, maxAttempts = 3) { res ->
                when (res.code) {
                    401 -> throw IllegalStateException("Lichess Açılış Gezgini canlı verileri için ücretsiz Lichess girişi gerekir.")
                    429 -> throw IllegalStateException("Lichess istek sınırına ulaşıldı. Birkaç saniye bekleyip tekrar deneyin.")
                }
                if (!res.isSuccessful) {
                    throw IllegalStateException("Açılış gezgini alınamadı (HTTP ${res.code}).")
                }
                parseExplorerJson(
                    json = JSONObject(res.body?.string().orEmpty()),
                    sourceLabel = if (masters) "Lichess Ustalar" else "Lichess Veritabanı"
                ).also { parsed ->
                    synchronized(explorerCacheLock) { explorerCache[cacheKey] = parsed }
                }
            }
        }
    }

    internal fun parseExplorerJson(json: JSONObject, sourceLabel: String): OpeningExplorerResult {
        val openingObj = json.optJSONObject("opening")
        val movesArr = json.optJSONArray("moves") ?: JSONArray()
        val moves = ArrayList<OpeningMoveStat>(movesArr.length())
        for (i in 0 until movesArr.length()) {
            val m = movesArr.optJSONObject(i) ?: continue
            val mOpening = m.optJSONObject("opening")
            val avgRat = m.optInt("averageRating", 0).takeIf { it > 0 }
                ?: m.optInt("averageOpponentRating", 0).takeIf { it > 0 }
            val san = m.optString("san")
            val uci = normalizeExplorerUci(m.optString("uci"), san)
            moves.add(
                OpeningMoveStat(
                    uci = uci,
                    san = san,
                    whiteWins = m.optLong("white", 0),
                    draws = m.optLong("draws", 0),
                    blackWins = m.optLong("black", 0),
                    averageRating = avgRat,
                    performanceRating = m.optInt("performance", 0).takeIf { it > 0 },
                    openingName = mOpening?.optString("name")?.takeIf { it.isNotBlank() },
                    eco = mOpening?.optString("eco")?.takeIf { it.isNotBlank() }
                )
            )
        }
        return OpeningExplorerResult(
            openingName = openingObj?.optString("name")?.takeIf { it.isNotBlank() },
            eco = openingObj?.optString("eco")?.takeIf { it.isNotBlank() },
            totalWhite = json.optLong("white", 0),
            totalDraws = json.optLong("draws", 0),
            totalBlack = json.optLong("black", 0),
            moves = moves,
            sourceLabel = sourceLabel,
            isOfflineFallback = false,
            fallbackNote = null
        )
    }

    /**
     * Queries the official free Lichess 7-piece Syzygy Endgame Tablebase API
     * (`https://tablebase.lichess.ovh/standard?fen=...`) whenever <= 7 pieces remain on the board.
     */
    suspend fun fetchTablebase(fen: String): Result<TablebaseResult?> = withContext(Dispatchers.IO) {
        runCatching {
            if (LichessEngineEnhancements.countPiecesInFen(fen) > 7) return@runCatching null
            val cacheKey = normalizeFen4(fen)
            synchronized(tablebaseCacheLock) {
                if (tablebaseCache.containsKey(cacheKey)) {
                    return@runCatching tablebaseCache[cacheKey]
                }
            }
            val encodedFen = URLEncoder.encode(fen.trim(), "UTF-8").replace("+", "%20")
            val url = "https://tablebase.lichess.ovh/standard?fen=$encodedFen"
            val req = authHeaders(null).url(url).build()
            client.newCall(req).execute().use { res ->
                if (res.code == 404 || res.code == 422) {
                    synchronized(tablebaseCacheLock) { tablebaseCache[cacheKey] = null }
                    return@runCatching null
                }
                if (res.code == 429) {
                    throw IllegalStateException("Lichess Syzygy tablosu yoğun. Biraz sonra tekrar deneyin.")
                }
                if (!res.isSuccessful) {
                    throw IllegalStateException("Syzygy oyunsonu tablosu alınamadı (HTTP ${res.code}).")
                }
                val body = res.body?.string().orEmpty()
                val parsed = LichessEngineEnhancements.parseTablebaseJson(fen, body)
                synchronized(tablebaseCacheLock) { tablebaseCache[cacheKey] = parsed }
                parsed
            }
        }
    }

    private fun parseGameJson(json: JSONObject, refUsername: String?): GameSummaryItem {
        val id = json.optString("id").ifBlank { "lichess_${System.currentTimeMillis()}" }
        val players = json.optJSONObject("players")
        val whiteObj = players?.optJSONObject("white")
        val blackObj = players?.optJSONObject("black")
        val whiteUser = whiteObj?.optJSONObject("user")?.optString("name")?.takeIf { it.isNotBlank() }
            ?: if (whiteObj?.has("aiLevel") == true) "Stockfish Sv. ${whiteObj.optInt("aiLevel")}" else "Beyaz"
        val blackUser = blackObj?.optJSONObject("user")?.optString("name")?.takeIf { it.isNotBlank() }
            ?: if (blackObj?.has("aiLevel") == true) "Stockfish Sv. ${blackObj.optInt("aiLevel")}" else "Siyah"

        val winner = json.optString("winner", "")
        val status = json.optString("status", "")
        val result = when (winner) {
            "white" -> "1-0"
            "black" -> "0-1"
            else -> if (status in DRAW_STATUSES) "1/2-1/2" else "*"
        }

        val opening = json.optJSONObject("opening")
        val userColor = when {
            refUsername == null -> null
            whiteUser.equals(refUsername, ignoreCase = true) -> PieceColor.WHITE
            blackUser.equals(refUsername, ignoreCase = true) -> PieceColor.BLACK
            else -> null
        }

        val whiteAcc = whiteObj?.optJSONObject("analysis")?.optInt("accuracy")?.takeIf { it > 0 }
        val blackAcc = blackObj?.optJSONObject("analysis")?.optInt("accuracy")?.takeIf { it > 0 }
        val pgn = json.optString("pgn", "")
        val analysisArrayStr = json.optJSONArray("analysis")?.toString().orEmpty()
        val hasEvals = analysisArrayStr.isNotBlank() || pgn.contains("[%eval")

        return GameSummaryItem(
            id = id,
            whiteName = whiteUser,
            whiteRating = whiteObj?.optInt("rating")?.takeIf { it > 0 },
            blackName = blackUser,
            blackRating = blackObj?.optInt("rating")?.takeIf { it > 0 },
            result = result,
            speed = json.optString("speed", "rapid"),
            openingName = opening?.optString("name")?.takeIf { it.isNotBlank() },
            eco = opening?.optString("eco")?.takeIf { it.isNotBlank() },
            dateMillis = json.optLong("createdAt", System.currentTimeMillis()),
            pgn = pgn,
            source = "lichess",
            whiteAccuracy = whiteAcc,
            blackAccuracy = blackAcc,
            hasServerEvals = hasEvals,
            userColor = userColor,
            analysisJson = analysisArrayStr
        )
    }

    private fun extractGameId(input: String): String? {
        val trimmed = input.trim()
        if (GAME_ID_EXACT_REGEX.matches(trimmed)) return trimmed
        val match = GAME_ID_URL_REGEX.find(trimmed)
        return match?.groupValues?.get(1)
    }

    companion object {
        private val GAME_ID_EXACT_REGEX = Regex("^[a-zA-Z0-9]{8}$")
        private val GAME_ID_URL_REGEX = Regex("lichess\\.org/([a-zA-Z0-9]{8})")
        private val DRAW_STATUSES = setOf("draw", "stalemate", "outoftime", "insufficient", "repetition")

        /**
         * Lichess Explorer API emits castling moves in Chess960 king-captures-rook UCI format
         * (`e1h1`, `e1a1`, `e8h8`, `e8a8`). Normalizes them to standard UCI (`e1g1`, `e1c1`, `e8g8`, `e8c8`)
         * so castling moves work seamlessly on the board and in Trap Scanner!
         */
        fun normalizeExplorerUci(rawUci: String, san: String? = null): String {
            val uci = rawUci.trim().lowercase(Locale.ROOT)
            val cleanSan = san?.trim()?.trimEnd('+', '#')
            return when {
                uci == "e1h1" && (cleanSan == null || cleanSan == "O-O") -> "e1g1"
                uci == "e1a1" && (cleanSan == null || cleanSan == "O-O-O") -> "e1c1"
                uci == "e8h8" && (cleanSan == null || cleanSan == "O-O") -> "e8g8"
                uci == "e8a8" && (cleanSan == null || cleanSan == "O-O-O") -> "e8c8"
                else -> uci
            }
        }

        /**
         * Canonicalizes a FEN to its 3 core position fields (pieces + side + castling) plus en-passant
         * only when an opposing pawn can genuinely capture en passant — matching Lichess Explorer's
         * transposition key and boosting cache hit rate across pawn double-pushes.
         */
        fun canonicalExplorerFenKey(fen: String): String {
            val norm4 = normalizeFen4(fen)
            val parts = norm4.split(' ')
            if (parts.size < 4 || parts[3] == "-") return norm4
            val board = runCatching { ChessRulesEngine.parseFen(fen) }.getOrNull() ?: return norm4
            val epSq = com.example.core.chess.Square.fromAlgebraic(parts[3]) ?: return "${parts[0]} ${parts[1]} ${parts[2]} -"
            val attackerRank = if (board.sideToMove == PieceColor.WHITE) epSq.rank - 1 else epSq.rank + 1
            var canCaptureEp = false
            if (attackerRank in 0..7) {
                for (df in intArrayOf(-1, 1)) {
                    val f = epSq.file + df
                    if (f in 0..7) {
                        val p = board.pieceAt(f, attackerRank)
                        if (p != null && p.color == board.sideToMove && p.type == com.example.core.chess.PieceType.PAWN) {
                            canCaptureEp = true
                            break
                        }
                    }
                }
            }
            return if (canCaptureEp) norm4 else "${parts[0]} ${parts[1]} ${parts[2]} -"
        }
    }
}
