package com.example.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Immutable
@Entity(
    tableName = "cached_games",
    indices = [
        Index(value = ["ownerUsername", "dateMillis"]),
        Index(value = ["ownerUsername", "hasServerEvals", "dateMillis"]),
        Index(value = ["source"])
    ]
)
data class CachedGameEntity(
    @PrimaryKey val id: String,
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
    val pgn: String,
    val source: String, // "lichess", "pgn", "fen", "study"
    val whiteAccuracy: Int?,
    val blackAccuracy: Int?,
    val hasServerEvals: Boolean,
    val analysisJson: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(
    tableName = "mistake_stats",
    indices = [Index(value = ["ownerUsername"])]
)
data class MistakeStatEntity(
    @PrimaryKey val motifKey: String, // owner:motif
    val ownerUsername: String,
    val motifLabel: String,
    val count: Int,
    val lastSeenAt: Long = System.currentTimeMillis()
)

/**
 * Cumulative categorized mistake record saved by the user after full-game analysis.
 * Deduplicated per (gameId + ply) so analyzing multiple games builds an accurate,
 * long-term personal mistake profile without double-counting the same move.
 */
@Immutable
@Entity(
    tableName = "saved_mistake_records",
    indices = [
        Index(value = ["ownerUsername", "categoryKey"]),
        Index(value = ["ownerUsername", "nextReviewAt"]),
        Index(value = ["gameId"])
    ]
)
data class SavedMistakeRecordEntity(
    @PrimaryKey val id: String, // mk_<gameId>_<ply>
    val ownerUsername: String,
    val gameId: String,
    val ply: Int,
    val moveSan: String,
    val bestMoveSan: String,
    val bestMoveUci: String,
    val quality: String, // "BLUNDER", "MISTAKE", "INACCURACY"
    val cpLoss: Int,
    val categoryKey: String,
    val categoryLabel: String,
    val detailReason: String = "",
    val phase: String,
    val openingName: String,
    val fenBefore: String,
    val fenAfter: String,
    val opponentName: String,
    val moverColor: String,
    val savedAt: Long = System.currentTimeMillis(),
    val cognitiveTag: String = "",
    val srsStage: Int = 0,
    val nextReviewAt: Long = 0L,
    val reviewCount: Int = 0,
    val solvedCount: Int = 0,
    // v10 coaching metadata (safe defaults preserve full backward compatibility)
    val winDropPct: Float = 0f,
    val psychologyTag: String = "",
    val errorTypeTag: String = "",
    val humanFindability: Int = 75,
    val refutationPvUci: String = ""
)

@Immutable
@Entity(
    tableName = "engine_cache",
    indices = [Index(value = ["cachedAt"])]
)
data class EngineCacheEntity(
    @PrimaryKey val fen: String,
    val depth: Int,
    val knodes: Int,
    val linesJson: String,
    val cachedAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(
    tableName = "repertoire_books",
    indices = [
        Index(value = ["ownerUsername", "updatedAt"])
    ]
)
data class RepertoireBookEntity(
    @PrimaryKey val id: String,
    val ownerUsername: String,
    val name: String,
    val side: String, // "WHITE" or "BLACK"
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(
    tableName = "repertoire_nodes",
    indices = [
        Index(value = ["repertoireId"]),
        Index(value = ["repertoireId", "parentId"]),
        Index(value = ["repertoireId", "fen"])
    ]
)
data class RepertoireNodeEntity(
    @PrimaryKey val id: String,
    val repertoireId: String,
    val parentId: String? = null,
    val ply: Int,
    val moveUci: String,
    val moveSan: String,
    val fen: String,
    val branchName: String = "",
    val branchTag: String = "MAIN",
    val comment: String = "",
    val priorityOrder: Int = 0,
    val winRatePct: Float? = null,
    val sampleGames: Long = 0L,
    val engineCp: Int? = null
)

/**
 * Lightweight persistent per-game mistake summary snapshot (v12).
 * Enables instant Mistake Profile load without re-parsing heavy `analysisJson` or running
 * `MistakeBoardGeometry` unless new games arrive or `analyzerVersion` is bumped.
 */
@Immutable
@Entity(
    tableName = "game_mistake_snapshots",
    indices = [
        Index(value = ["ownerUsername", "analyzerVersion"]),
        Index(value = ["ownerUsername", "gameDateMillis"]),
        Index(value = ["ownerUsername", "speed"])
    ]
)
data class GameMistakeSnapshotEntity(
    @PrimaryKey val gameId: String,
    val ownerUsername: String,
    val analyzerVersion: Int,
    val gameDateMillis: Long,
    val speed: String,
    val userColor: String, // "WHITE", "BLACK", or ""
    val result: String,
    val openingName: String,
    val eco: String,
    val userAccuracy: Int?,
    val acpl: Float,
    val blunderCount: Int,
    val mistakeCount: Int,
    val inaccuracyCount: Int,
    val garbageTimeCount: Int,
    val totalWinDropPct: Float,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Cross-game canonical position evaluation cache (v13).
 * Keyed by 4-field canonical FEN (`fen4Key`) with an indexed 64-bit hash (`zobristHash`)
 * for collision-safe transposition lookups across 500+ games and app restarts.
 */
@Immutable
@Entity(
    tableName = "position_eval_cache",
    indices = [
        Index(value = ["zobristHash"]),
        Index(value = ["updatedAt"])
    ]
)
data class PositionEvalCacheEntity(
    @PrimaryKey val fen4Key: String,
    val zobristHash: Long,
    val depth: Int,
    val nodes: Long,
    val multiPv: Int,
    val bestMoveUci: String,
    val cp: Int?,
    val mate: Int?,
    val linesJson: String,
    val sourceLabel: String,
    val updatedAt: Long = System.currentTimeMillis()
)

