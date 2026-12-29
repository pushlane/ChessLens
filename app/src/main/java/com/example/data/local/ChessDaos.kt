package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

import androidx.compose.runtime.Immutable

/**
 * Lightweight list projection for `GamesScreen` that deliberately omits the heavy `pgn`
 * and `analysisJson` columns (~95% less SQLite Cursor I/O & JVM RAM on 500-game lists).
 * Full PGN/analysis is hydrated on demand via `GameDao.getGameById(id)` when opening a game.
 */
@Immutable
data class GameListProjection(
    val id: String,
    val ownerUsername: String,
    val whiteName: String,
    val whiteRating: Int?,
    val blackName: String,
    val blackRating: Int?,
    val result: String,
    val speed: String,
    val openingName: String?,
    val eco: String?,
    val dateMillis: Long,
    val source: String,
    val whiteAccuracy: Int?,
    val blackAccuracy: Int?,
    val hasServerEvals: Boolean
)

@Dao
interface GameDao {
    @Query("SELECT * FROM cached_games WHERE ownerUsername = :owner OR source IN ('pgn','fen','study') ORDER BY dateMillis DESC")
    fun observeGamesForUser(owner: String): Flow<List<CachedGameEntity>>

    @Query(
        """
        SELECT id, ownerUsername, whiteName, whiteRating, blackName, blackRating,
               result, speed, openingName, eco, dateMillis, source,
               whiteAccuracy, blackAccuracy, hasServerEvals
        FROM cached_games
        WHERE ownerUsername = :owner OR source IN ('pgn','fen','study')
        ORDER BY dateMillis DESC
        """
    )
    fun observeGameListProjection(owner: String): Flow<List<GameListProjection>>

    @Query(
        """
        SELECT id FROM cached_games
        WHERE (ownerUsername = :owner OR source IN ('pgn','fen','study'))
          AND hasServerEvals = 1
          AND LENGTH(analysisJson) > 20
        """
    )
    suspend fun getAnalyzedGameIds(owner: String): List<String>

    @Query("SELECT * FROM cached_games WHERE id = :id LIMIT 1")
    suspend fun getGameById(id: String): CachedGameEntity?

    @Query("SELECT MAX(dateMillis) FROM cached_games WHERE ownerUsername = :owner AND source = 'lichess'")
    suspend fun getLatestGameDateMillis(owner: String): Long?

    @Query("SELECT * FROM cached_games WHERE id IN (:ids)")
    suspend fun getGamesByIds(ids: List<String>): List<CachedGameEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGames(games: List<CachedGameEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGame(game: CachedGameEntity)

    @Query(
        """
        UPDATE cached_games
        SET analysisJson = :analysisJson,
            whiteAccuracy = COALESCE(:whiteAccuracy, whiteAccuracy),
            blackAccuracy = COALESCE(:blackAccuracy, blackAccuracy),
            hasServerEvals = :hasServerEvals,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateGameAnalysis(
        id: String,
        analysisJson: String,
        whiteAccuracy: Int?,
        blackAccuracy: Int?,
        hasServerEvals: Boolean,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM cached_games WHERE id = :id")
    suspend fun deleteGame(id: String)

    @Query("DELETE FROM cached_games")
    suspend fun clearAll()
}

@Dao
interface MistakeStatDao {
    @Query("SELECT * FROM mistake_stats WHERE ownerUsername = :owner OR ownerUsername = '' ORDER BY count DESC")
    fun observeStats(owner: String): Flow<List<MistakeStatEntity>>

    @Query("SELECT * FROM mistake_stats WHERE motifKey = :key LIMIT 1")
    suspend fun getStat(key: String): MistakeStatEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStat(stat: MistakeStatEntity)

    @Query("DELETE FROM mistake_stats")
    suspend fun clearAll()
}

@Dao
interface SavedMistakeDao {
    @Query(
        """
        SELECT * FROM saved_mistake_records
        WHERE ownerUsername = :owner OR ownerUsername = ''
        ORDER BY savedAt DESC, ply ASC
        """
    )
    fun observeRecords(owner: String): Flow<List<SavedMistakeRecordEntity>>

    @Query(
        """
        SELECT DISTINCT gameId FROM saved_mistake_records
        WHERE ownerUsername = :owner OR ownerUsername = ''
        """
    )
    fun observeSavedGameIds(owner: String): Flow<List<String>>

    @Query("SELECT * FROM saved_mistake_records WHERE gameId = :gameId")
    suspend fun getRecordsForGame(gameId: String): List<SavedMistakeRecordEntity>

    @Query("SELECT COUNT(*) FROM saved_mistake_records WHERE gameId = :gameId")
    suspend fun countForGame(gameId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecords(records: List<SavedMistakeRecordEntity>)

    @Query("UPDATE saved_mistake_records SET cognitiveTag = :tag WHERE id = :id")
    suspend fun updateCognitiveTag(id: String, tag: String)

    @Query("UPDATE saved_mistake_records SET bestMoveSan = :bestMoveSan, bestMoveUci = :bestMoveUci WHERE id = :id")
    suspend fun updateBestMove(id: String, bestMoveSan: String, bestMoveUci: String)

    @Query(
        """
        UPDATE saved_mistake_records
        SET srsStage = :stage,
            nextReviewAt = :nextReviewAt,
            reviewCount = reviewCount + 1,
            solvedCount = solvedCount + :solvedInc
        WHERE id = :id
        """
    )
    suspend fun recordSpacedRepetitionResult(
        id: String,
        stage: Int,
        nextReviewAt: Long,
        solvedInc: Int
    )

    @Query("DELETE FROM saved_mistake_records WHERE gameId = :gameId")
    suspend fun deleteForGame(gameId: String)

    @Transaction
    suspend fun replaceForGame(gameId: String, records: List<SavedMistakeRecordEntity>) {
        deleteForGame(gameId)
        if (records.isNotEmpty()) {
            upsertRecords(records)
        }
    }

    @Query("DELETE FROM saved_mistake_records WHERE id = :id")
    suspend fun deleteRecord(id: String)

    @Query("DELETE FROM saved_mistake_records")
    suspend fun clearAll()
}

@Dao
interface EngineCacheDao {
    @Query("SELECT * FROM engine_cache WHERE fen = :fen LIMIT 1")
    suspend fun getEval(fen: String): EngineCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEval(entity: EngineCacheEntity)

    @Query("SELECT COUNT(*) FROM engine_cache")
    suspend fun countEntries(): Int

    @Query(
        """
        DELETE FROM engine_cache
        WHERE fen NOT IN (
            SELECT fen FROM engine_cache ORDER BY cachedAt DESC LIMIT :maxRows
        )
        """
    )
    suspend fun pruneOldEntries(maxRows: Int = 30000)

    @Query("DELETE FROM engine_cache")
    suspend fun clearAll()
}

@Dao
interface RepertoireDao {
    @Query("SELECT * FROM repertoire_books WHERE ownerUsername = :owner OR ownerUsername = '' ORDER BY updatedAt DESC")
    fun observeBooks(owner: String): Flow<List<RepertoireBookEntity>>

    @Query("SELECT * FROM repertoire_books WHERE ownerUsername = :owner OR ownerUsername = '' ORDER BY updatedAt DESC")
    suspend fun getBooks(owner: String): List<RepertoireBookEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBook(book: RepertoireBookEntity)

    @Query("UPDATE repertoire_books SET updatedAt = :updatedAt WHERE id = :bookId")
    suspend fun touchBook(bookId: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM repertoire_books WHERE id = :bookId")
    suspend fun deleteBook(bookId: String)

    @Query("DELETE FROM repertoire_nodes WHERE repertoireId = :bookId")
    suspend fun deleteAllNodesForBook(bookId: String)

    @Transaction
    suspend fun deleteBookWithNodes(bookId: String) {
        deleteAllNodesForBook(bookId)
        deleteBook(bookId)
    }

    @Query("SELECT * FROM repertoire_nodes WHERE repertoireId = :bookId ORDER BY ply ASC, priorityOrder ASC")
    fun observeNodesForBook(bookId: String): Flow<List<RepertoireNodeEntity>>

    @Query("SELECT * FROM repertoire_nodes WHERE repertoireId = :bookId ORDER BY ply ASC, priorityOrder ASC")
    suspend fun getNodesForBook(bookId: String): List<RepertoireNodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNode(node: RepertoireNodeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNodes(nodes: List<RepertoireNodeEntity>)

    @Query("UPDATE repertoire_nodes SET branchName = :branchName, branchTag = :branchTag, comment = :comment WHERE id = :nodeId")
    suspend fun updateBranchMeta(nodeId: String, branchName: String, branchTag: String, comment: String)

    @Query("UPDATE repertoire_nodes SET priorityOrder = :priorityOrder WHERE id = :nodeId")
    suspend fun updatePriorityOrder(nodeId: String, priorityOrder: Int)

    @Query("DELETE FROM repertoire_nodes WHERE id IN (:ids)")
    suspend fun deleteNodesByIds(ids: List<String>)
}

@Dao
interface GameMistakeSnapshotDao {
    @Query(
        """
        SELECT * FROM game_mistake_snapshots
        WHERE ownerUsername = :owner OR ownerUsername = ''
        ORDER BY gameDateMillis DESC
        """
    )
    fun observeSnapshots(owner: String): Flow<List<GameMistakeSnapshotEntity>>

    @Query(
        """
        SELECT * FROM game_mistake_snapshots
        WHERE ownerUsername = :owner OR ownerUsername = ''
        ORDER BY gameDateMillis DESC
        """
    )
    suspend fun getSnapshotsByOwner(owner: String): List<GameMistakeSnapshotEntity>

    @Query(
        """
        SELECT gameId FROM game_mistake_snapshots
        WHERE (ownerUsername = :owner OR ownerUsername = '')
          AND analyzerVersion >= :minVersion
        """
    )
    suspend fun getSnapshotIdsForVersion(owner: String, minVersion: Int): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSnapshot(snapshot: GameMistakeSnapshotEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSnapshots(snapshots: List<GameMistakeSnapshotEntity>)

    @Query("DELETE FROM game_mistake_snapshots WHERE gameId = :gameId")
    suspend fun deleteForGame(gameId: String)

    @Query("DELETE FROM game_mistake_snapshots")
    suspend fun clearAll()
}

@Dao
interface PositionEvalCacheDao {
    @Query("SELECT * FROM position_eval_cache WHERE fen4Key = :fen4Key LIMIT 1")
    suspend fun getByFen4(fen4Key: String): PositionEvalCacheEntity?

    @Query("SELECT * FROM position_eval_cache WHERE zobristHash = :zobristHash")
    suspend fun getByZobrist(zobristHash: Long): List<PositionEvalCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBatch(entries: List<PositionEvalCacheEntity>)

    @Query("SELECT COUNT(*) FROM position_eval_cache")
    suspend fun countEntries(): Int

    @Query(
        """
        DELETE FROM position_eval_cache
        WHERE fen4Key NOT IN (
            SELECT fen4Key FROM position_eval_cache ORDER BY updatedAt DESC LIMIT :maxRows
        )
        """
    )
    suspend fun pruneOldEntries(maxRows: Int = 50000)

    @Query("DELETE FROM position_eval_cache")
    suspend fun clearAll()
}

