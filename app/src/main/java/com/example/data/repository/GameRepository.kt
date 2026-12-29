package com.example.data.repository

import com.example.core.chess.ChessRulesEngine
import com.example.core.chess.CloudEvalResult
import com.example.core.chess.EngineLine
import com.example.core.chess.Evaluation
import com.example.core.chess.GameAnalysisSerializer
import com.example.core.chess.GameMistakeSummary
import com.example.core.chess.GameSummaryItem
import com.example.core.chess.MistakeCategory
import com.example.core.chess.MoveNode
import com.example.core.chess.OpeningBookProvider
import com.example.core.chess.OpeningExplorerResult
import com.example.core.chess.PgnParser
import com.example.core.chess.PieceColor
import com.example.core.chess.TablebaseResult
import com.example.core.chess.normalizeFen4
import com.example.core.engine.AnalysisAccuracyHelper
import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.CachedGameEntity
import com.example.data.local.EngineCacheEntity
import com.example.data.local.GameListProjection
import com.example.data.local.GameMistakeSnapshotEntity
import com.example.data.local.PositionEvalCacheEntity
import com.example.data.local.SavedMistakeRecordEntity
import com.example.data.remote.LichessApiClient
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

data class BatchGameCheckpointItem(
    val game: GameSummaryItem,
    val nodes: List<MoveNode>,
    val whiteAccuracy: Int?,
    val blackAccuracy: Int?,
    val summary: GameMistakeSummary,
    val shouldPersistAnalysisJson: Boolean = true
)

class GameRepository(
    private val db: AppDatabase,
    val lichessApi: LichessApiClient = LichessApiClient(),
    private val openingBookProvider: OpeningBookProvider = OpeningBookProvider.default
) {
    private val gameDao = db.gameDao()
    private val engineCacheDao = db.engineCacheDao()
    private val positionEvalCacheDao = db.positionEvalCacheDao()
    private val savedMistakeDao = db.savedMistakeDao()
    private val gameMistakeSnapshotDao = db.gameMistakeSnapshotDao()
    private val cacheWritesCounter = AtomicInteger(0)

    private val l1EvalLock = Any()
    private val l1EvalCache = object : LinkedHashMap<String, CloudEvalResult>(2048, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CloudEvalResult>?): Boolean =
            size > 16_384
    }
    private val pendingPosCacheLock = Any()
    private val pendingPosCacheWrites = LinkedHashMap<String, PositionEvalCacheEntity>(256)

    companion object {
        private val STUDY_CHAPTER_SPLIT_REGEX = Regex("""\n\n(?=\[Event )""")
        private const val FNV_OFFSET_BASIS_64 = -0x340d631b7bdddcdbL
        private const val FNV_PRIME_64 = 0x100000001b3L

        /**
         * Deterministic 64-bit hash over canonical 4-field FEN (`fen4Key`).
         * Always verified alongside `fen4Key` equality on lookup to guarantee zero collision errors.
         */
        fun computeFen4Hash64(fen4Key: String): Long {
            var hash = FNV_OFFSET_BASIS_64
            for (i in fen4Key.indices) {
                hash = hash xor fen4Key[i].code.toLong()
                hash *= FNV_PRIME_64
            }
            return hash
        }
    }

    private val l1ExplorerLock = Any()
    private val l1ExplorerCache = object : LinkedHashMap<String, OpeningExplorerResult>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, OpeningExplorerResult>?): Boolean =
            size > 1024
    }
    private val inFlightExplorerRequests = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<Result<OpeningExplorerResult>>>()

    private fun normalizeOwner(username: String): String = username.trim().lowercase(Locale.ROOT)

    fun observeGames(username: String): Flow<List<GameSummaryItem>> =
        gameDao.observeGamesForUser(username)
            .distinctUntilChanged()
            .map { list -> list.map { it.toDomain(username) } }
            .flowOn(Dispatchers.Default)

    /**
     * Lightweight projected list stream for `GamesScreen` that omits heavy `pgn` & `analysisJson`
     * columns (~95% less Cursor/RAM overhead when displaying 500 games).
     */
    fun observeGameListLightweight(username: String): Flow<List<GameSummaryItem>> =
        gameDao.observeGameListProjection(username)
            .distinctUntilChanged()
            .map { list -> list.map { it.toDomain(username) } }
            .flowOn(Dispatchers.Default)

    /** Hydrates the full `CachedGameEntity` (including `pgn` and `analysisJson`) on demand. */
    suspend fun getGameById(gameId: String, activeUsername: String): GameSummaryItem? =
        withContext(Dispatchers.IO) {
            gameDao.getGameById(gameId)?.toDomain(activeUsername)
        }

    suspend fun getAnalyzedGameIds(username: String): Set<String> = withContext(Dispatchers.IO) {
        runCatching { gameDao.getAnalyzedGameIds(username).toHashSet() }.getOrDefault(emptySet())
    }

    fun observeSavedMistakes(username: String): Flow<List<SavedMistakeRecordEntity>> =
        savedMistakeDao.observeRecords(normalizeOwner(username))
            .distinctUntilChanged()

    fun observeSavedMistakeGameIds(username: String): Flow<Set<String>> =
        savedMistakeDao.observeSavedGameIds(normalizeOwner(username))
            .distinctUntilChanged()
            .map { it.toHashSet() }
            .flowOn(Dispatchers.Default)

    fun observeMistakeSnapshots(username: String): Flow<List<GameMistakeSnapshotEntity>> =
        gameMistakeSnapshotDao.observeSnapshots(normalizeOwner(username))
            .distinctUntilChanged()

    suspend fun refreshStaleMistakeSnapshotsIfNeeded(
        username: String,
        games: List<GameSummaryItem>,
        savedMistakes: List<SavedMistakeRecordEntity>
    ): Int = withContext(Dispatchers.IO) {
        if (games.isEmpty() && savedMistakes.isEmpty()) return@withContext 0
        val owner = normalizeOwner(username)
        val upToDateIds = runCatching {
            gameMistakeSnapshotDao.getSnapshotIdsForVersion(owner, MistakeCategory.ANALYZER_VERSION).toHashSet()
        }.getOrDefault(emptySet())

        val mistakesByGame = savedMistakes.groupBy { it.gameId }
        val gameById = games.associateBy { it.id }
        val candidateIds = HashSet<String>()
        games.forEach { g ->
            if (g.hasServerEvals || g.whiteAccuracy != null || g.blackAccuracy != null || g.id in mistakesByGame) {
                if (g.id !in upToDateIds) candidateIds.add(g.id)
            }
        }
        mistakesByGame.keys.forEach { gid ->
            if (gid !in upToDateIds) candidateIds.add(gid)
        }
        if (candidateIds.isEmpty()) return@withContext 0

        val now = System.currentTimeMillis()
        val snapshots = candidateIds.map { gid ->
            val g = gameById[gid]
            val recs = mistakesByGame[gid].orEmpty()
            var blunders = 0
            var mistakes = 0
            var inaccuracies = 0
            var cpSum = 0.0
            var winDropSum = 0.0
            recs.forEach { r ->
                when (r.quality.trim().uppercase(Locale.ROOT)) {
                    "BLUNDER" -> blunders++
                    "MISTAKE" -> mistakes++
                    "INACCURACY" -> inaccuracies++
                }
                cpSum += r.cpLoss.coerceAtLeast(0)
                winDropSum += AnalysisAccuracyHelper.safeFinite(r.winDropPct.toDouble(), 0.0).coerceAtLeast(0.0)
            }
            val userAcc = when (g?.userColor) {
                PieceColor.WHITE -> g.whiteAccuracy
                PieceColor.BLACK -> g.blackAccuracy
                null -> g?.whiteAccuracy ?: g?.blackAccuracy
            }
            val acpl = if (recs.isNotEmpty()) {
                AnalysisAccuracyHelper.safeFiniteFloat((cpSum / recs.size).toFloat(), 0f)
            } else 0f
            GameMistakeSnapshotEntity(
                gameId = gid,
                ownerUsername = owner,
                analyzerVersion = MistakeCategory.ANALYZER_VERSION,
                gameDateMillis = g?.dateMillis ?: recs.maxOfOrNull { it.savedAt } ?: now,
                speed = g?.speed?.trim()?.lowercase(Locale.ROOT).orEmpty().ifBlank { "blitz" },
                userColor = g?.userColor?.name.orEmpty(),
                result = g?.result.orEmpty(),
                openingName = g?.openingName ?: recs.firstOrNull()?.openingName.orEmpty(),
                eco = g?.eco.orEmpty(),
                userAccuracy = userAcc,
                acpl = acpl,
                blunderCount = blunders,
                mistakeCount = mistakes,
                inaccuracyCount = inaccuracies,
                garbageTimeCount = 0,
                totalWinDropPct = AnalysisAccuracyHelper.safeFiniteFloat(winDropSum.toFloat(), 0f),
                updatedAt = now
            )
        }
        gameMistakeSnapshotDao.upsertSnapshots(snapshots)
        snapshots.size
    }

    suspend fun refreshUserGames(
        username: String,
        token: String?,
        perfType: String? = null,
        maxGames: Int = 500,
        forceFullSync: Boolean = false
    ): Result<List<GameSummaryItem>> {
        val owner = normalizeOwner(username)
        val sinceMillis = if (!forceFullSync && perfType.isNullOrBlank()) {
            runCatching { gameDao.getLatestGameDateMillis(owner) }
                .getOrNull()
                ?.takeIf { it > 0L }
                ?.let { it + 1L }
        } else {
            null
        }
        val result = lichessApi.fetchUserGames(
            username = username,
            token = token,
            maxGames = maxGames,
            perfType = perfType,
            sinceMillis = sinceMillis
        )
        result.onSuccess { fetched ->
            if (fetched.isNotEmpty()) {
                // CRITICAL: Preserve previously persisted local full-game evaluations & accuracies!
                // Chunk IN-clauses by 250 to stay strictly below SQLite's 999 bind-parameter limit at 500+ games.
                val existingById = runCatching {
                    fetched.map { it.id }
                        .chunked(250)
                        .flatMap { chunk -> gameDao.getGamesByIds(chunk) }
                        .associateBy { it.id }
                }.getOrDefault(emptyMap())

                val merged = ArrayList<CachedGameEntity>(fetched.size)
                for (item in fetched) {
                    val prev = existingById[item.id]
                    val keepLocalAnalysis = prev != null &&
                        prev.analysisJson.length > item.analysisJson.length
                    merged.add(
                        item.toEntity(username).copy(
                            analysisJson = if (keepLocalAnalysis && prev != null) prev.analysisJson else item.analysisJson,
                            whiteAccuracy = item.whiteAccuracy ?: prev?.whiteAccuracy,
                            blackAccuracy = item.blackAccuracy ?: prev?.blackAccuracy,
                            hasServerEvals = item.hasServerEvals || (prev?.hasServerEvals == true)
                        )
                    )
                }
                gameDao.upsertGames(merged)
            }
        }
        return result
    }

    /**
     * Permanently persists all evaluated move scores, qualities, cpLoss, and best moves
     * into Room so reopening the game restores full analysis instantaneously.
     */
    suspend fun persistGameAnalysis(
        gameId: String,
        nodes: List<MoveNode>,
        whiteAccuracy: Int?,
        blackAccuracy: Int?
    ) = withContext(Dispatchers.IO) {
        if (gameId.isBlank() || gameId == "sandbox_start") return@withContext
        runCatching {
            val serialized = GameAnalysisSerializer.serializeMainLine(nodes)
            if (serialized.isNotBlank()) {
                gameDao.updateGameAnalysis(
                    id = gameId,
                    analysisJson = serialized,
                    whiteAccuracy = whiteAccuracy,
                    blackAccuracy = blackAccuracy,
                    hasServerEvals = true
                )
            }
        }
    }

    /**
     * Atomic single-transaction WAL checkpoint for background batch analysis:
     * Saves the game's full serialized analysis, categorized mistakes, and extracted Revenge Puzzles
     * inside one `db.withTransaction { ... }` so interruption or Android 15 FGS timeout never leaves
     * half-written state and resume skips cleanly from the next unanalyzed game.
     */
    suspend fun persistGameAnalysisCheckpointAtomically(
        username: String,
        game: GameSummaryItem,
        nodes: List<MoveNode>,
        whiteAccuracy: Int?,
        blackAccuracy: Int?,
        summary: GameMistakeSummary,
        shouldPersistAnalysisJson: Boolean = true
    ): Int = withContext(Dispatchers.IO) {
        val owner = normalizeOwner(username)
        val now = System.currentTimeMillis()
        val serialized = if (shouldPersistAnalysisJson && game.id.isNotBlank() && game.id != "sandbox_start") {
            GameAnalysisSerializer.serializeMainLine(nodes)
        } else ""

        db.withTransaction {
            if (serialized.isNotBlank()) {
                gameDao.updateGameAnalysis(
                    id = game.id,
                    analysisJson = serialized,
                    whiteAccuracy = whiteAccuracy,
                    blackAccuracy = blackAccuracy,
                    hasServerEvals = true,
                    updatedAt = now
                )
            }

            val existingById = savedMistakeDao.getRecordsForGame(summary.gameId).associateBy { it.id }
            val mistakeCount = if (summary.mistakes.isEmpty()) {
                savedMistakeDao.deleteForGame(summary.gameId)
                0
            } else {
                val entities = summary.mistakes.map { m ->
                    val prev = existingById[m.id]
                    SavedMistakeRecordEntity(
                        id = m.id,
                        ownerUsername = owner,
                        gameId = m.gameId,
                        ply = m.ply,
                        moveSan = m.moveSan,
                        bestMoveSan = m.bestMoveSan.orEmpty(),
                        bestMoveUci = m.bestMoveUci.orEmpty(),
                        quality = m.quality.name,
                        cpLoss = m.cpLoss,
                        categoryKey = m.category.key,
                        categoryLabel = m.category.turkishLabel,
                        detailReason = m.detailReason,
                        phase = m.phase.turkishLabel,
                        openingName = m.openingName,
                        fenBefore = m.fenBefore,
                        fenAfter = m.fenAfter,
                        opponentName = m.opponentName,
                        moverColor = m.moverColor.name,
                        savedAt = prev?.savedAt ?: now,
                        cognitiveTag = prev?.cognitiveTag.orEmpty(),
                        srsStage = prev?.srsStage ?: 0,
                        nextReviewAt = prev?.nextReviewAt ?: 0L,
                        reviewCount = prev?.reviewCount ?: 0,
                        solvedCount = prev?.solvedCount ?: 0,
                        winDropPct = m.winDropPct.toFloat(),
                        psychologyTag = m.psychologyTag.name,
                        errorTypeTag = m.errorTypeTag,
                        humanFindability = m.humanFindabilityScore,
                        refutationPvUci = m.refutationPvUci.joinToString(" ")
                    )
                }
                savedMistakeDao.replaceForGame(summary.gameId, entities)
                entities.size
            }

            if (summary.gameId.isNotBlank() && summary.gameId != "sandbox_start") {
                val userAcc = when (game.userColor) {
                    PieceColor.WHITE -> whiteAccuracy ?: game.whiteAccuracy
                    PieceColor.BLACK -> blackAccuracy ?: game.blackAccuracy
                    null -> whiteAccuracy ?: blackAccuracy
                }
                val totalWinDrop = summary.mistakes.sumOf {
                    AnalysisAccuracyHelper.safeFinite(it.winDropPct, 0.0).coerceAtLeast(0.0)
                }
                val acpl = if (summary.mistakes.isNotEmpty()) {
                    AnalysisAccuracyHelper.safeFiniteFloat(
                        summary.mistakes.map { it.cpLoss.coerceAtLeast(0) }.average().toFloat(),
                        0f
                    )
                } else 0f
                gameMistakeSnapshotDao.upsertSnapshot(
                    GameMistakeSnapshotEntity(
                        gameId = summary.gameId,
                        ownerUsername = owner,
                        analyzerVersion = MistakeCategory.ANALYZER_VERSION,
                        gameDateMillis = game.dateMillis,
                        speed = game.speed.trim().lowercase(Locale.ROOT).ifBlank { "blitz" },
                        userColor = game.userColor?.name.orEmpty(),
                        result = game.result,
                        openingName = game.openingName.orEmpty(),
                        eco = game.eco.orEmpty(),
                        userAccuracy = userAcc,
                        acpl = acpl,
                        blunderCount = summary.blunderCount,
                        mistakeCount = summary.mistakeCount,
                        inaccuracyCount = summary.inaccuracyCount,
                        garbageTimeCount = summary.garbageTimeExcludedCount,
                        totalWinDropPct = AnalysisAccuracyHelper.safeFiniteFloat(totalWinDrop.toFloat(), 0f),
                        updatedAt = now
                    )
                )
            }
            mistakeCount
        }
    }

    /**
     * Grouped atomic WAL transaction for 500-game batch analysis:
     * Commits 10–25 analyzed games in a SINGLE SQLite transaction and fetches existing
     * revenge-puzzle deduplication sets only ONCE per group (eliminating 500x full-table scans
     * and 500x fsync/Flow emissions).
     */
    suspend fun persistBatchGroupCheckpointAtomically(
        username: String,
        items: List<BatchGameCheckpointItem>
    ): Int = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext 0
        val owner = normalizeOwner(username)
        val now = System.currentTimeMillis()
        // Serialize PGN analysis JSON off-transaction on CPU before holding the SQLite write lock
        val serializedById = HashMap<String, String>(items.size * 2)
        for (item in items) {
            if (item.shouldPersistAnalysisJson && item.game.id.isNotBlank() && item.game.id != "sandbox_start") {
                val json = GameAnalysisSerializer.serializeMainLine(item.nodes)
                if (json.isNotBlank()) serializedById[item.game.id] = json
            }
        }

        var totalMistakesSaved = 0
        db.withTransaction {
            val batchSnapshots = ArrayList<GameMistakeSnapshotEntity>(items.size)

            for (item in items) {
                val game = item.game
                val summary = item.summary
                val serialized = serializedById[game.id]
                if (!serialized.isNullOrBlank()) {
                    gameDao.updateGameAnalysis(
                        id = game.id,
                        analysisJson = serialized,
                        whiteAccuracy = item.whiteAccuracy,
                        blackAccuracy = item.blackAccuracy,
                        hasServerEvals = true,
                        updatedAt = now
                    )
                }

                val existingById = savedMistakeDao.getRecordsForGame(summary.gameId).associateBy { it.id }
                if (summary.mistakes.isEmpty()) {
                    savedMistakeDao.deleteForGame(summary.gameId)
                } else {
                    val entities = summary.mistakes.map { m ->
                        val prev = existingById[m.id]
                        SavedMistakeRecordEntity(
                            id = m.id,
                            ownerUsername = owner,
                            gameId = m.gameId,
                            ply = m.ply,
                            moveSan = m.moveSan,
                            bestMoveSan = m.bestMoveSan.orEmpty(),
                            bestMoveUci = m.bestMoveUci.orEmpty(),
                            quality = m.quality.name,
                            cpLoss = m.cpLoss,
                            categoryKey = m.category.key,
                            categoryLabel = m.category.turkishLabel,
                            detailReason = m.detailReason,
                            phase = m.phase.turkishLabel,
                            openingName = m.openingName,
                            fenBefore = m.fenBefore,
                            fenAfter = m.fenAfter,
                            opponentName = m.opponentName,
                            moverColor = m.moverColor.name,
                            savedAt = prev?.savedAt ?: now,
                            cognitiveTag = prev?.cognitiveTag.orEmpty(),
                            srsStage = prev?.srsStage ?: 0,
                            nextReviewAt = prev?.nextReviewAt ?: 0L,
                            reviewCount = prev?.reviewCount ?: 0,
                            solvedCount = prev?.solvedCount ?: 0,
                            winDropPct = m.winDropPct.toFloat(),
                            psychologyTag = m.psychologyTag.name,
                            errorTypeTag = m.errorTypeTag,
                            humanFindability = m.humanFindabilityScore,
                            refutationPvUci = m.refutationPvUci.joinToString(" ")
                        )
                    }
                    savedMistakeDao.replaceForGame(summary.gameId, entities)
                    totalMistakesSaved += entities.size
                }

                if (summary.gameId.isNotBlank() && summary.gameId != "sandbox_start") {
                    val userAcc = when (game.userColor) {
                        PieceColor.WHITE -> item.whiteAccuracy ?: game.whiteAccuracy
                        PieceColor.BLACK -> item.blackAccuracy ?: game.blackAccuracy
                        null -> item.whiteAccuracy ?: item.blackAccuracy
                    }
                    val totalWinDrop = summary.mistakes.sumOf {
                        AnalysisAccuracyHelper.safeFinite(it.winDropPct, 0.0).coerceAtLeast(0.0)
                    }
                    val acpl = if (summary.mistakes.isNotEmpty()) {
                        AnalysisAccuracyHelper.safeFiniteFloat(
                            summary.mistakes.map { it.cpLoss.coerceAtLeast(0) }.average().toFloat(),
                            0f
                        )
                    } else 0f
                    batchSnapshots.add(
                        GameMistakeSnapshotEntity(
                            gameId = summary.gameId,
                            ownerUsername = owner,
                            analyzerVersion = MistakeCategory.ANALYZER_VERSION,
                            gameDateMillis = game.dateMillis,
                            speed = game.speed.trim().lowercase(Locale.ROOT).ifBlank { "blitz" },
                            userColor = game.userColor?.name.orEmpty(),
                            result = game.result,
                            openingName = game.openingName.orEmpty(),
                            eco = game.eco.orEmpty(),
                            userAccuracy = userAcc,
                            acpl = acpl,
                            blunderCount = summary.blunderCount,
                            mistakeCount = summary.mistakeCount,
                            inaccuracyCount = summary.inaccuracyCount,
                            garbageTimeCount = summary.garbageTimeExcludedCount,
                            totalWinDropPct = AnalysisAccuracyHelper.safeFiniteFloat(totalWinDrop.toFloat(), 0f),
                            updatedAt = now
                        )
                    )
                }
            }

            if (batchSnapshots.isNotEmpty()) {
                gameMistakeSnapshotDao.upsertSnapshots(batchSnapshots)
            }
        }
        totalMistakesSaved
    }

    /**
     * Saves all categorized mistakes (? / ?? / ?!) of a single analyzed game into
     * `saved_mistake_records` (replacing any prior snapshot for the same gameId to prevent
     * accidental double-counting) and updates the summary motif table.
     */
    suspend fun saveCategorizedMistakesForGame(
        username: String,
        summary: GameMistakeSummary,
        game: GameSummaryItem? = null
    ): Int = withContext(Dispatchers.IO) {
        val owner = normalizeOwner(username)
        val now = System.currentTimeMillis()
        // Preserve existing Spaced Repetition progress & cognitive self-reflection tags for the same game!
        val existingById = runCatching {
            savedMistakeDao.getRecordsForGame(summary.gameId).associateBy { it.id }
        }.getOrDefault(emptyMap())

        if (summary.mistakes.isEmpty()) {
            savedMistakeDao.deleteForGame(summary.gameId)
            if (summary.gameId.isNotBlank() && summary.gameId != "sandbox_start") {
                val userAcc = when (game?.userColor) {
                    PieceColor.WHITE -> game.whiteAccuracy
                    PieceColor.BLACK -> game.blackAccuracy
                    null -> game?.whiteAccuracy ?: game?.blackAccuracy
                }
                gameMistakeSnapshotDao.upsertSnapshot(
                    GameMistakeSnapshotEntity(
                        gameId = summary.gameId,
                        ownerUsername = owner,
                        analyzerVersion = MistakeCategory.ANALYZER_VERSION,
                        gameDateMillis = game?.dateMillis ?: now,
                        speed = game?.speed?.trim()?.lowercase(Locale.ROOT).orEmpty().ifBlank { "blitz" },
                        userColor = game?.userColor?.name.orEmpty(),
                        result = game?.result.orEmpty(),
                        openingName = game?.openingName.orEmpty(),
                        eco = game?.eco.orEmpty(),
                        userAccuracy = userAcc,
                        acpl = 0f,
                        blunderCount = 0,
                        mistakeCount = 0,
                        inaccuracyCount = 0,
                        garbageTimeCount = summary.garbageTimeExcludedCount,
                        totalWinDropPct = 0f,
                        updatedAt = now
                    )
                )
            }
            return@withContext 0
        }

        val entities = summary.mistakes.map { m ->
            val prev = existingById[m.id]
            SavedMistakeRecordEntity(
                id = m.id,
                ownerUsername = owner,
                gameId = m.gameId,
                ply = m.ply,
                moveSan = m.moveSan,
                bestMoveSan = m.bestMoveSan.orEmpty(),
                bestMoveUci = m.bestMoveUci.orEmpty(),
                quality = m.quality.name,
                cpLoss = m.cpLoss,
                categoryKey = m.category.key,
                categoryLabel = m.category.turkishLabel,
                detailReason = m.detailReason,
                phase = m.phase.turkishLabel,
                openingName = m.openingName,
                fenBefore = m.fenBefore,
                fenAfter = m.fenAfter,
                opponentName = m.opponentName,
                moverColor = m.moverColor.name,
                savedAt = prev?.savedAt ?: now,
                cognitiveTag = prev?.cognitiveTag.orEmpty(),
                srsStage = prev?.srsStage ?: 0,
                nextReviewAt = prev?.nextReviewAt ?: 0L,
                reviewCount = prev?.reviewCount ?: 0,
                solvedCount = prev?.solvedCount ?: 0,
                winDropPct = m.winDropPct.toFloat(),
                psychologyTag = m.psychologyTag.name,
                errorTypeTag = m.errorTypeTag,
                humanFindability = m.humanFindabilityScore,
                refutationPvUci = m.refutationPvUci.joinToString(" ")
            )
        }
        // Single atomic transaction: avoids intermediate empty Flow emission & halves WAL fsyncs
        db.withTransaction {
            savedMistakeDao.replaceForGame(summary.gameId, entities)
            if (summary.gameId.isNotBlank() && summary.gameId != "sandbox_start") {
                val userAcc = when (game?.userColor) {
                    PieceColor.WHITE -> game.whiteAccuracy
                    PieceColor.BLACK -> game.blackAccuracy
                    null -> game?.whiteAccuracy ?: game?.blackAccuracy
                }
                val totalWinDrop = summary.mistakes.sumOf {
                    AnalysisAccuracyHelper.safeFinite(it.winDropPct, 0.0).coerceAtLeast(0.0)
                }
                val acpl = AnalysisAccuracyHelper.safeFiniteFloat(
                    summary.mistakes.map { it.cpLoss.coerceAtLeast(0) }.average().toFloat(),
                    0f
                )
                gameMistakeSnapshotDao.upsertSnapshot(
                    GameMistakeSnapshotEntity(
                        gameId = summary.gameId,
                        ownerUsername = owner,
                        analyzerVersion = MistakeCategory.ANALYZER_VERSION,
                        gameDateMillis = game?.dateMillis ?: now,
                        speed = game?.speed?.trim()?.lowercase(Locale.ROOT).orEmpty().ifBlank { "blitz" },
                        userColor = game?.userColor?.name.orEmpty(),
                        result = game?.result.orEmpty(),
                        openingName = game?.openingName ?: summary.mistakes.firstOrNull()?.openingName.orEmpty(),
                        eco = game?.eco.orEmpty(),
                        userAccuracy = userAcc,
                        acpl = acpl,
                        blunderCount = summary.blunderCount,
                        mistakeCount = summary.mistakeCount,
                        inaccuracyCount = summary.inaccuracyCount,
                        garbageTimeCount = summary.garbageTimeExcludedCount,
                        totalWinDropPct = AnalysisAccuracyHelper.safeFiniteFloat(totalWinDrop.toFloat(), 0f),
                        updatedAt = now
                    )
                )
            }
        }
        entities.size
    }

    suspend fun upsertSavedMistakes(records: List<SavedMistakeRecordEntity>) = withContext(Dispatchers.IO) {
        if (records.isNotEmpty()) {
            savedMistakeDao.upsertRecords(records)
        }
    }

    suspend fun updateMistakeCognitiveTag(id: String, tagKey: String) {
        savedMistakeDao.updateCognitiveTag(id, tagKey)
    }

    suspend fun updateSavedMistakeBestMove(id: String, bestMoveSan: String, bestMoveUci: String) {
        savedMistakeDao.updateBestMove(id, bestMoveSan, bestMoveUci)
    }

    suspend fun recordSpacedRepetitionAttempt(id: String, currentStage: Int, solved: Boolean) {
        val (nextStage, nextDue) = com.example.core.chess.SpacedRepetitionSchedule.nextSchedule(currentStage, solved)
        savedMistakeDao.recordSpacedRepetitionResult(
            id = id,
            stage = nextStage,
            nextReviewAt = nextDue,
            solvedInc = if (solved) 1 else 0
        )
    }

    suspend fun deleteSavedMistake(id: String) {
        savedMistakeDao.deleteRecord(id)
    }

    suspend fun clearAllSavedMistakes() {
        savedMistakeDao.clearAll()
    }

    suspend fun importPgn(rawPgn: String, ownerUsername: String): Result<GameSummaryItem> = withContext(Dispatchers.Default) {
        runCatching {
            val trimmed = rawPgn.trim()
            if (trimmed.isEmpty()) throw IllegalArgumentException("PGN metni boş olamaz.")
            val parsed = PgnParser.parseGame(trimmed)
            if (parsed.nodes.size <= 1 && parsed.headers["FEN"] == null) {
                throw IllegalArgumentException("Geçerli satranç hamlesi bulunamadı. PGN formatını kontrol edin.")
            }
            val id = "pgn_${UUID.randomUUID().toString().take(8)}"
            val item = GameSummaryItem(
                id = id,
                whiteName = parsed.headers["White"]?.ifBlank { "Beyaz" } ?: "Beyaz",
                whiteRating = parsed.headers["WhiteElo"]?.toIntOrNull(),
                blackName = parsed.headers["Black"]?.ifBlank { "Siyah" } ?: "Siyah",
                blackRating = parsed.headers["BlackElo"]?.toIntOrNull(),
                result = parsed.result,
                speed = "pgn",
                openingName = parsed.headers["Opening"] ?: parsed.headers["Event"] ?: "İçe Aktarılan PGN",
                eco = parsed.headers["ECO"],
                dateMillis = System.currentTimeMillis(),
                pgn = trimmed,
                source = "pgn",
                whiteAccuracy = null,
                blackAccuracy = null,
                hasServerEvals = trimmed.contains("[%eval")
            )
            gameDao.upsertGame(item.toEntity(ownerUsername))
            item
        }
    }

    suspend fun importFen(rawFen: String, ownerUsername: String): Result<GameSummaryItem> = withContext(Dispatchers.Default) {
        runCatching {
            val clean = rawFen.trim()
            if (!ChessRulesEngine.isValidFen(clean)) {
                throw IllegalArgumentException("Geçersiz FEN dizilimi. Örn: rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1")
            }
            val pgn = "[Event \"Özel FEN Pozisyonu\"]\n[SetUp \"1\"]\n[FEN \"$clean\"]\n[Result \"*\"]\n\n*"
            val id = "fen_${UUID.randomUUID().toString().take(8)}"
            val item = GameSummaryItem(
                id = id,
                whiteName = "Beyaz",
                whiteRating = null,
                blackName = "Siyah",
                blackRating = null,
                result = "*",
                speed = "fen",
                openingName = "Özel FEN Analizi",
                eco = null,
                dateMillis = System.currentTimeMillis(),
                pgn = pgn,
                source = "fen",
                whiteAccuracy = null,
                blackAccuracy = null,
                hasServerEvals = false
            )
            gameDao.upsertGame(item.toEntity(ownerUsername))
            item
        }
    }

    suspend fun importLichessGame(gameIdOrUrl: String, token: String?, ownerUsername: String): Result<GameSummaryItem> {
        val res = lichessApi.fetchSingleGame(gameIdOrUrl, token)
        res.onSuccess { item ->
            val existing = gameDao.getGameById(item.id)
            val entity = item.toEntity(ownerUsername).let { e ->
                if (existing != null && existing.analysisJson.length > e.analysisJson.length) {
                    e.copy(
                        analysisJson = existing.analysisJson,
                        whiteAccuracy = e.whiteAccuracy ?: existing.whiteAccuracy,
                        blackAccuracy = e.blackAccuracy ?: existing.blackAccuracy,
                        hasServerEvals = true
                    )
                } else e
            }
            gameDao.upsertGame(entity)
        }
        return res
    }

    suspend fun importStudy(studyIdOrUrl: String, token: String?, ownerUsername: String): Result<GameSummaryItem> {
        val res = lichessApi.fetchStudyPgn(studyIdOrUrl, token)
        return res.mapCatching { pgn ->
            val firstChapter = pgn.split(STUDY_CHAPTER_SPLIT_REGEX).firstOrNull()?.trim() ?: pgn.trim()
            val parsed = PgnParser.parseGame(firstChapter)
            val id = "study_${UUID.randomUUID().toString().take(8)}"
            val item = GameSummaryItem(
                id = id,
                whiteName = parsed.headers["White"]?.ifBlank { "Çalışma" } ?: "Çalışma",
                whiteRating = null,
                blackName = parsed.headers["Black"]?.ifBlank { "Bölüm 1" } ?: "Bölüm 1",
                blackRating = null,
                result = parsed.result,
                speed = "study",
                openingName = parsed.headers["Event"] ?: "Lichess Study",
                eco = parsed.headers["ECO"],
                dateMillis = System.currentTimeMillis(),
                pgn = firstChapter,
                source = "study",
                whiteAccuracy = null,
                blackAccuracy = null,
                hasServerEvals = firstChapter.contains("[%eval")
            )
            gameDao.upsertGame(item.toEntity(ownerUsername))
            item
        }
    }

    suspend fun deleteGame(id: String) {
        gameDao.deleteGame(id)
    }

    /**
     * Zero-network L1/Room cross-game cache lookup keyed by canonical 4-field FEN (`fen4Key`)
     * + indexed 64-bit Zobrist hash (with full `fen4Key` equality check for collision safety).
     */
    suspend fun getCachedEvalLocalOnly(fen: String, multiPv: Int = 2): CloudEvalResult? {
        val norm = normalizeFen4(fen)
        synchronized(l1EvalLock) { l1EvalCache[norm] }
            ?.takeIf { it.lines.size >= multiPv || it.depth >= 90 }
            ?.let { return if (it.lines.size > multiPv) it.copy(lines = it.lines.take(multiPv)) else it }

        // Check pending write buffer before hitting SQLite
        synchronized(pendingPosCacheLock) { pendingPosCacheWrites[norm] }?.let { pending ->
            decodePositionEvalCache(fen, pending)?.let { decoded ->
                if (decoded.lines.size >= multiPv || decoded.depth >= 90) {
                    return if (decoded.lines.size > multiPv) decoded.copy(lines = decoded.lines.take(multiPv)) else decoded
                }
            }
        }

        val hash64 = computeFen4Hash64(norm)
        val posHit = try {
            positionEvalCacheDao.getByZobrist(hash64).firstOrNull { it.fen4Key == norm }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
        if (posHit != null) {
            decodePositionEvalCache(fen, posHit)?.let { decoded ->
                synchronized(l1EvalLock) { l1EvalCache[norm] = decoded }
                if (decoded.lines.size >= multiPv || decoded.depth >= 90) {
                    return if (decoded.lines.size > multiPv) decoded.copy(lines = decoded.lines.take(multiPv)) else decoded
                }
            }
        }

        // Backward-compatible fallback for legacy full-FEN `engine_cache`
        val cached = try {
            engineCacheDao.getEval(fen)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        } ?: return null
        val decoded = decodeCachedEval(cached) ?: return null
        synchronized(l1EvalLock) { l1EvalCache[norm] = decoded }
        return if (decoded.lines.size > multiPv) decoded.copy(lines = decoded.lines.take(multiPv)) else decoded
    }

    /**
     * Stores evaluation immediately in L1 RAM LRU (16,384 entries) and buffers for batched Room
     * `position_eval_cache` upserts so batch analysis avoids thousands of single-row SQLite fsyncs.
     */
    suspend fun storeDiskCachedEval(eval: CloudEvalResult, flushImmediately: Boolean = false) {
        if (eval.lines.isEmpty() || eval.fen.isBlank()) return
        val norm = normalizeFen4(eval.fen)
        val shouldBuffer = synchronized(l1EvalLock) {
            val prev = l1EvalCache[norm]
            val better = prev == null ||
                eval.depth > prev.depth ||
                (eval.depth == prev.depth && eval.lines.size >= prev.lines.size) ||
                (eval.depth == prev.depth && eval.knodes > prev.knodes)
            if (better) {
                l1EvalCache[norm] = eval
            }
            better
        }
        if (!shouldBuffer && !flushImmediately) return

        val entity = encodePositionEvalCache(norm, eval)
        val autoFlushSize = synchronized(pendingPosCacheLock) {
            val prevPending = pendingPosCacheWrites[norm]
            if (prevPending == null || entity.depth >= prevPending.depth || entity.nodes > prevPending.nodes) {
                pendingPosCacheWrites[norm] = entity
            }
            pendingPosCacheWrites.size
        }
        if (flushImmediately || autoFlushSize >= 120) {
            flushPositionEvalCacheBatch()
        }
    }

    suspend fun flushPositionEvalCacheBatch(maxRows: Int = 50_000) = withContext(Dispatchers.IO) {
        val snapshot = synchronized(pendingPosCacheLock) {
            if (pendingPosCacheWrites.isEmpty()) return@withContext
            val copy = ArrayList(pendingPosCacheWrites.values)
            pendingPosCacheWrites.clear()
            copy
        }
        try {
            positionEvalCacheDao.upsertBatch(snapshot)
            val totalWrites = cacheWritesCounter.addAndGet(snapshot.size)
            if (totalWrites % 1_000 < snapshot.size) {
                positionEvalCacheDao.pruneOldEntries(maxRows)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // Best-effort persistent cache flush; L1 RAM cache remains intact
        }
    }

    suspend fun getDiskCacheCount(): Int = withContext(Dispatchers.IO) {
        try {
            positionEvalCacheDao.countEntries() + engineCacheDao.countEntries()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            0
        }
    }

    suspend fun fetchCloudEvalCached(fen: String, multiPv: Int = 3): Result<CloudEvalResult?> {
        val norm = normalizeFen4(fen)
        synchronized(l1EvalLock) { l1EvalCache[norm] }
            ?.takeIf {
                it.lines.size >= multiPv &&
                    (it.sourceLabel.contains("Cloud", ignoreCase = true) || it.sourceLabel.contains("Tablebase", ignoreCase = true))
            }
            ?.let { return Result.success(if (it.lines.size > multiPv) it.copy(lines = it.lines.take(multiPv)) else it) }

        val cached = runCatching { engineCacheDao.getEval(fen) }.getOrNull()
        if (cached != null) {
            decodeCachedEval(cached)?.let { decoded ->
                synchronized(l1EvalLock) { l1EvalCache[norm] = decoded }
                val isCloudOrTb = decoded.sourceLabel.contains("Cloud", ignoreCase = true) ||
                    decoded.sourceLabel.contains("Tablebase", ignoreCase = true)
                if (isCloudOrTb && decoded.lines.size >= multiPv) {
                    return Result.success(if (decoded.lines.size > multiPv) decoded.copy(lines = decoded.lines.take(multiPv)) else decoded)
                }
            }
        }
        val remote = lichessApi.fetchCloudEval(fen, multiPv)
        remote.onSuccess { eval ->
            if (eval != null) {
                synchronized(l1EvalLock) {
                    val prev = l1EvalCache[norm]
                    if (prev == null || eval.lines.size >= prev.lines.size || eval.depth >= prev.depth) {
                        l1EvalCache[norm] = eval
                    }
                }
                runCatching {
                    engineCacheDao.upsertEval(encodeCachedEval(eval))
                    if (cacheWritesCounter.incrementAndGet() % 80 == 0) {
                        engineCacheDao.pruneOldEntries(30_000)
                    }
                }
            }
        }
        return remote
    }

    suspend fun fetchOpeningExplorer(
        fen: String,
        masters: Boolean,
        token: String?
    ): Result<OpeningExplorerResult> {
        val cacheKey = "${normalizeFen4(fen)}|m$masters|auth${!token.isNullOrBlank()}"
        synchronized(l1ExplorerLock) { l1ExplorerCache[cacheKey] }?.let { return Result.success(it) }

        val remote = lichessApi.fetchOpeningExplorer(fen, masters, token)
        if (remote.isSuccess) {
            remote.getOrNull()?.let { res ->
                synchronized(l1ExplorerLock) { l1ExplorerCache[cacheKey] = res }
            }
            return remote
        }

        val errMsg = remote.exceptionOrNull()?.localizedMessage.orEmpty()
        val offline = openingBookProvider.lookup(fen)
        if (offline != null) {
            val note = when {
                errMsg.contains("giriş", ignoreCase = true) || token.isNullOrBlank() ->
                    "Lichess girişi olmadan Çevrimdışı ECO Temel Açılış Kitabı gösteriliyor. Canlı kazanma yüzdeleri için Lichess ile giriş yapın."
                else ->
                    "Lichess sunucusuna ulaşılamadı; çevrimdışı ECO Temel Açılış Kitabı gösteriliyor."
            }
            // Never poison L1 cache with offline fallback so retries fetch live Lichess data cleanly!
            return Result.success(offline.copy(fallbackNote = note))
        }
        return remote
    }

    private fun explorerFilteredKey(
        fen: String,
        masters: Boolean,
        ratings: List<Int>,
        speeds: List<String>,
        maxMoves: Int,
        hasToken: Boolean
    ): String {
        val cleanRatings = ratings.distinct().sorted().joinToString(",")
        val cleanSpeeds = speeds.distinct().sorted().joinToString(",")
        val canonicalFen = LichessApiClient.canonicalExplorerFenKey(fen)
        return "$canonicalFen|m$masters|r$cleanRatings|s$cleanSpeeds|c$maxMoves|auth$hasToken"
    }

    /** Synchronous 0ms L1 RAM cache lookup for instant Back/Forward & prefetched move transitions. */
    fun peekOpeningExplorerFilteredCache(
        fen: String,
        masters: Boolean,
        ratings: List<Int>,
        speeds: List<String>,
        maxMoves: Int = 15,
        token: String?
    ): OpeningExplorerResult? {
        val key = explorerFilteredKey(fen, masters, ratings, speeds, maxMoves, !token.isNullOrBlank())
        return synchronized(l1ExplorerLock) { l1ExplorerCache[key] }
    }

    suspend fun fetchOpeningExplorerFiltered(
        fen: String,
        masters: Boolean,
        ratings: List<Int>,
        speeds: List<String>,
        maxMoves: Int = 15,
        token: String?
    ): Result<OpeningExplorerResult> {
        val cacheKey = explorerFilteredKey(fen, masters, ratings, speeds, maxMoves, !token.isNullOrBlank())
        synchronized(l1ExplorerLock) { l1ExplorerCache[cacheKey] }?.let { return Result.success(it) }

        // Deduplicate concurrent identical requests (e.g., speculative prefetch + direct user tap)
        inFlightExplorerRequests[cacheKey]?.let { existing ->
            return runCatching { existing.await() }.getOrElse { Result.failure(it) }
        }

        val deferred = kotlinx.coroutines.CompletableDeferred<Result<OpeningExplorerResult>>()
        val raceWinner = inFlightExplorerRequests.putIfAbsent(cacheKey, deferred)
        if (raceWinner != null) {
            return runCatching { raceWinner.await() }.getOrElse { Result.failure(it) }
        }

        val finalResult = try {
            val remote = lichessApi.fetchOpeningExplorerFiltered(
                fen = fen,
                masters = masters,
                ratings = ratings,
                speeds = speeds,
                maxMoves = maxMoves,
                token = token
            )
            if (remote.isSuccess) {
                remote.getOrNull()?.let { res ->
                    if (!res.isOfflineFallback) {
                        synchronized(l1ExplorerLock) { l1ExplorerCache[cacheKey] = res }
                    }
                }
                remote
            } else {
                val errMsg = remote.exceptionOrNull()?.localizedMessage.orEmpty()
                val offline = openingBookProvider.lookup(fen)
                if (offline != null) {
                    val note = if (errMsg.contains("giriş", ignoreCase = true) || token.isNullOrBlank()) {
                        "Canlı Lichess kazanma oranları için Lichess OAuth girişi gerekir; şimdilik çevrimdışı temel kitap gösteriliyor."
                    } else {
                        "Lichess Gezgini şu an yanıt vermedi; çevrimdışı temel kitap gösteriliyor."
                    }
                    // Do NOT cache offline fallback in L1 so retry fetches live Lichess Explorer data!
                    Result.success(offline.copy(fallbackNote = note))
                } else {
                    remote
                }
            }
        } catch (t: Throwable) {
            deferred.completeExceptionally(t)
            inFlightExplorerRequests.remove(cacheKey, deferred)
            throw t
        }
        deferred.complete(finalResult)
        inFlightExplorerRequests.remove(cacheKey, deferred)
        return finalResult
    }

    suspend fun fetchPublicProfile(username: String): Result<com.example.data.remote.LichessUserProfile> =
        lichessApi.fetchPublicProfile(username)

    suspend fun isKnownBookMove(parentFen: String, playedUci: String, token: String?): Boolean {
        if (openingBookProvider.isBookMove(parentFen, playedUci)) return true
        if (token.isNullOrBlank()) return false
        val exp = runCatching { fetchOpeningExplorer(parentFen, masters = true, token = token).getOrNull() }.getOrNull()
            ?: return false
        return exp.moves.any { it.uci == playedUci && (it.whiteWins + it.draws + it.blackWins) >= 3 }
    }

    suspend fun fetchTablebase(fen: String): Result<TablebaseResult?> =
        lichessApi.fetchTablebase(fen)

    /** Drops in-memory L1 caches under Android `onTrimMemory` without touching persistent Room disk data. */
    fun trimMemoryCaches() {
        synchronized(l1EvalLock) { l1EvalCache.clear() }
        synchronized(l1ExplorerLock) { l1ExplorerCache.clear() }
    }

    suspend fun clearAllCaches() {
        trimMemoryCaches()
        synchronized(pendingPosCacheLock) { pendingPosCacheWrites.clear() }
        lichessApi.clearCaches()
        engineCacheDao.clearAll()
        positionEvalCacheDao.clearAll()
    }

    private fun encodePositionEvalCache(fen4Key: String, eval: CloudEvalResult): PositionEvalCacheEntity {
        val topLine = eval.lines.firstOrNull()
        val legacy = encodeCachedEval(eval)
        return PositionEvalCacheEntity(
            fen4Key = fen4Key,
            zobristHash = computeFen4Hash64(fen4Key),
            depth = eval.depth,
            nodes = (eval.knodes.toLong() * 1000L).coerceAtLeast(0L),
            multiPv = eval.lines.size,
            bestMoveUci = topLine?.uciMoves?.firstOrNull().orEmpty(),
            cp = topLine?.evaluation?.cp,
            mate = topLine?.evaluation?.mate,
            linesJson = legacy.linesJson,
            sourceLabel = eval.sourceLabel.ifBlank { "Stockfish" }
        )
    }

    private fun decodePositionEvalCache(fen: String, entity: PositionEvalCacheEntity): CloudEvalResult? = runCatching {
        val arr = JSONArray(entity.linesJson)
        val knodes = (entity.nodes / 1000L).toInt().coerceAtLeast(0)
        var detectedSource = entity.sourceLabel.ifBlank { "Stockfish" }
        val lines = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val cp = if (o.has("cp") && !o.isNull("cp")) o.optInt("cp") else null
            val mate = if (o.has("mate") && !o.isNull("mate")) o.optInt("mate") else null
            val src = o.optString("src").ifBlank { detectedSource }
            if (i == 0) detectedSource = src
            EngineLine(
                pvRank = o.optInt("pvRank", i + 1),
                uciMoves = o.optString("uci").split(" ").filter { it.isNotBlank() },
                sanMoves = o.optString("san").split(" ").filter { it.isNotBlank() },
                evaluation = Evaluation(cp = cp, mate = mate, depth = entity.depth, knodes = knodes, sourceLabel = src),
                styleTag = o.optString("tag", "En İyi")
            )
        }
        CloudEvalResult(fen, entity.depth, knodes, lines, sourceLabel = detectedSource)
    }.getOrNull()

    private fun encodeCachedEval(eval: CloudEvalResult): EngineCacheEntity {
        val arr = JSONArray()
        eval.lines.forEach { line ->
            val obj = JSONObject()
            obj.put("pvRank", line.pvRank)
            obj.put("uci", line.uciMoves.joinToString(" "))
            obj.put("san", line.sanMoves.joinToString(" "))
            if (line.evaluation.cp != null) obj.put("cp", line.evaluation.cp)
            if (line.evaluation.mate != null) obj.put("mate", line.evaluation.mate)
            obj.put("tag", line.styleTag)
            if (line.evaluation.sourceLabel.isNotBlank()) obj.put("src", line.evaluation.sourceLabel)
            arr.put(obj)
        }
        return EngineCacheEntity(
            fen = eval.fen,
            depth = eval.depth,
            knodes = eval.knodes,
            linesJson = arr.toString()
        )
    }

    private fun decodeCachedEval(entity: EngineCacheEntity): CloudEvalResult? = runCatching {
        val arr = JSONArray(entity.linesJson)
        var detectedSource = "Lichess Cloud"
        val lines = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val cp = if (o.has("cp") && !o.isNull("cp")) o.optInt("cp") else null
            val mate = if (o.has("mate") && !o.isNull("mate")) o.optInt("mate") else null
            val src = o.optString("src").ifBlank { "Lichess Cloud" }
            if (i == 0) detectedSource = src
            EngineLine(
                pvRank = o.optInt("pvRank", i + 1),
                uciMoves = o.optString("uci").split(" ").filter { it.isNotBlank() },
                sanMoves = o.optString("san").split(" ").filter { it.isNotBlank() },
                evaluation = Evaluation(cp = cp, mate = mate, depth = entity.depth, knodes = entity.knodes, sourceLabel = src),
                styleTag = o.optString("tag", "En İyi")
            )
        }
        CloudEvalResult(entity.fen, entity.depth, entity.knodes, lines, sourceLabel = detectedSource)
    }.getOrNull()

    private fun GameSummaryItem.toEntity(owner: String) = CachedGameEntity(
        id = id,
        ownerUsername = owner,
        whiteName = whiteName,
        whiteRating = whiteRating,
        blackName = blackName,
        blackRating = blackRating,
        result = result,
        speed = speed,
        openingName = openingName,
        eco = eco,
        dateMillis = dateMillis,
        pgn = pgn,
        source = source,
        whiteAccuracy = whiteAccuracy,
        blackAccuracy = blackAccuracy,
        hasServerEvals = hasServerEvals,
        analysisJson = analysisJson
    )

    private fun CachedGameEntity.toDomain(activeUser: String): GameSummaryItem {
        val cleanActive = activeUser.trim().lowercase(Locale.ROOT)
        val color = when {
            cleanActive.isBlank() -> null
            whiteName.trim().lowercase(Locale.ROOT) == cleanActive -> PieceColor.WHITE
            blackName.trim().lowercase(Locale.ROOT) == cleanActive -> PieceColor.BLACK
            else -> null
        }
        return GameSummaryItem(
            id = id,
            whiteName = whiteName,
            whiteRating = whiteRating,
            blackName = blackName,
            blackRating = blackRating,
            result = result,
            speed = speed,
            openingName = openingName,
            eco = eco,
            dateMillis = dateMillis,
            pgn = pgn,
            source = source,
            whiteAccuracy = whiteAccuracy,
            blackAccuracy = blackAccuracy,
            hasServerEvals = hasServerEvals,
            userColor = color,
            analysisJson = analysisJson
        )
    }

    private fun GameListProjection.toDomain(activeUser: String): GameSummaryItem {
        val cleanActive = activeUser.trim().lowercase(Locale.ROOT)
        val color = when {
            cleanActive.isBlank() -> null
            whiteName.trim().lowercase(Locale.ROOT) == cleanActive -> PieceColor.WHITE
            blackName.trim().lowercase(Locale.ROOT) == cleanActive -> PieceColor.BLACK
            else -> null
        }
        return GameSummaryItem(
            id = id,
            whiteName = whiteName,
            whiteRating = whiteRating,
            blackName = blackName,
            blackRating = blackRating,
            result = result,
            speed = speed,
            openingName = openingName,
            eco = eco,
            dateMillis = dateMillis,
            pgn = "",
            source = source,
            whiteAccuracy = whiteAccuracy,
            blackAccuracy = blackAccuracy,
            hasServerEvals = hasServerEvals,
            userColor = color,
            analysisJson = ""
        )
    }
}
