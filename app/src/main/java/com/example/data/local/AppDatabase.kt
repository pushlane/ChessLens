package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CachedGameEntity::class,
        MistakeStatEntity::class,
        SavedMistakeRecordEntity::class,
        EngineCacheEntity::class,
        RepertoireBookEntity::class,
        RepertoireNodeEntity::class,
        GameMistakeSnapshotEntity::class,
        PositionEvalCacheEntity::class
    ],
    version = 14,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun gameDao(): GameDao
    abstract fun mistakeStatDao(): MistakeStatDao
    abstract fun savedMistakeDao(): SavedMistakeDao
    abstract fun engineCacheDao(): EngineCacheDao
    abstract fun repertoireDao(): RepertoireDao
    abstract fun gameMistakeSnapshotDao(): GameMistakeSnapshotDao
    abstract fun positionEvalCacheDao(): PositionEvalCacheDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Ensure analysisJson exists if upgrading from an older v1 schema
                val cursor = db.query("PRAGMA table_info(cached_games)")
                var hasAnalysisJson = false
                cursor.use {
                    val nameIdx = it.getColumnIndex("name")
                    while (it.moveToNext()) {
                        if (nameIdx >= 0 && it.getString(nameIdx) == "analysisJson") {
                            hasAnalysisJson = true
                            break
                        }
                    }
                }
                if (!hasAnalysisJson) {
                    db.execSQL("ALTER TABLE cached_games ADD COLUMN analysisJson TEXT NOT NULL DEFAULT ''")
                }
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_mistake_records` (
                        `id` TEXT NOT NULL,
                        `ownerUsername` TEXT NOT NULL,
                        `gameId` TEXT NOT NULL,
                        `ply` INTEGER NOT NULL,
                        `moveSan` TEXT NOT NULL,
                        `bestMoveSan` TEXT NOT NULL,
                        `bestMoveUci` TEXT NOT NULL,
                        `quality` TEXT NOT NULL,
                        `cpLoss` INTEGER NOT NULL,
                        `categoryKey` TEXT NOT NULL,
                        `categoryLabel` TEXT NOT NULL,
                        `phase` TEXT NOT NULL,
                        `openingName` TEXT NOT NULL,
                        `fenBefore` TEXT NOT NULL,
                        `fenAfter` TEXT NOT NULL,
                        `opponentName` TEXT NOT NULL,
                        `moverColor` TEXT NOT NULL,
                        `savedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_saved_mistake_records_ownerUsername_categoryKey` ON `saved_mistake_records` (`ownerUsername`, `categoryKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_saved_mistake_records_gameId` ON `saved_mistake_records` (`gameId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_games_ownerUsername_dateMillis` ON `cached_games` (`ownerUsername`, `dateMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_games_source` ON `cached_games` (`source`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_coach_notes_gameId_ply` ON `coach_notes` (`gameId`, `ply`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_mistake_stats_ownerUsername` ON `mistake_stats` (`ownerUsername`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_personal_puzzles_ownerUsername_solved` ON `personal_puzzles` (`ownerUsername`, `solved`)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val cursor = db.query("PRAGMA table_info(saved_mistake_records)")
                var hasDetailReason = false
                cursor.use {
                    val nameIdx = it.getColumnIndex("name")
                    while (it.moveToNext()) {
                        if (nameIdx >= 0 && it.getString(nameIdx) == "detailReason") {
                            hasDetailReason = true
                            break
                        }
                    }
                }
                if (!hasDetailReason) {
                    db.execSQL("ALTER TABLE saved_mistake_records ADD COLUMN detailReason TEXT NOT NULL DEFAULT ''")
                }
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val existing = mutableSetOf<String>()
                db.query("PRAGMA table_info(saved_mistake_records)").use { cursor ->
                    val nameIdx = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) {
                        if (nameIdx >= 0) existing.add(cursor.getString(nameIdx))
                    }
                }
                if ("cognitiveTag" !in existing) {
                    db.execSQL("ALTER TABLE saved_mistake_records ADD COLUMN cognitiveTag TEXT NOT NULL DEFAULT ''")
                }
                if ("srsStage" !in existing) {
                    db.execSQL("ALTER TABLE saved_mistake_records ADD COLUMN srsStage INTEGER NOT NULL DEFAULT 0")
                }
                if ("nextReviewAt" !in existing) {
                    db.execSQL("ALTER TABLE saved_mistake_records ADD COLUMN nextReviewAt INTEGER NOT NULL DEFAULT 0")
                }
                if ("reviewCount" !in existing) {
                    db.execSQL("ALTER TABLE saved_mistake_records ADD COLUMN reviewCount INTEGER NOT NULL DEFAULT 0")
                }
                if ("solvedCount" !in existing) {
                    db.execSQL("ALTER TABLE saved_mistake_records ADD COLUMN solvedCount INTEGER NOT NULL DEFAULT 0")
                }
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `coach_notes`")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_saved_mistake_records_ownerUsername_nextReviewAt` ON `saved_mistake_records` (`ownerUsername`, `nextReviewAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_engine_cache_cachedAt` ON `engine_cache` (`cachedAt`)")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `coordinate_sessions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `playedAt` INTEGER NOT NULL,
                        `sideMode` TEXT NOT NULL,
                        `hideCoords` INTEGER NOT NULL,
                        `durationSec` INTEGER NOT NULL,
                        `hits` INTEGER NOT NULL,
                        `misses` INTEGER NOT NULL,
                        `accuracyPct` INTEGER NOT NULL,
                        `avgResponseMs` INTEGER NOT NULL,
                        `fastestMs` INTEGER NOT NULL,
                        `missedSquaresCsv` TEXT NOT NULL,
                        `slowSquaresCsv` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_coordinate_sessions_playedAt` ON `coordinate_sessions` (`playedAt`)")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `repertoire_books` (
                        `id` TEXT NOT NULL,
                        `ownerUsername` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `side` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_repertoire_books_ownerUsername_updatedAt` ON `repertoire_books` (`ownerUsername`, `updatedAt`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `repertoire_nodes` (
                        `id` TEXT NOT NULL,
                        `repertoireId` TEXT NOT NULL,
                        `parentId` TEXT,
                        `ply` INTEGER NOT NULL,
                        `moveUci` TEXT NOT NULL,
                        `moveSan` TEXT NOT NULL,
                        `fen` TEXT NOT NULL,
                        `branchName` TEXT NOT NULL,
                        `branchTag` TEXT NOT NULL,
                        `comment` TEXT NOT NULL,
                        `priorityOrder` INTEGER NOT NULL,
                        `winRatePct` REAL,
                        `sampleGames` INTEGER NOT NULL,
                        `engineCp` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_repertoire_nodes_repertoireId` ON `repertoire_nodes` (`repertoireId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_repertoire_nodes_repertoireId_parentId` ON `repertoire_nodes` (`repertoireId`, `parentId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_repertoire_nodes_repertoireId_fen` ON `repertoire_nodes` (`repertoireId`, `fen`)")
            }
        }

        internal val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1) Safely extend saved_mistake_records with v10 coaching metadata columns
                val existing = mutableSetOf<String>()
                db.query("PRAGMA table_info(saved_mistake_records)").use { cursor ->
                    val nameIdx = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) {
                        if (nameIdx >= 0) existing.add(cursor.getString(nameIdx))
                    }
                }
                if ("winDropPct" !in existing) {
                    db.execSQL("ALTER TABLE saved_mistake_records ADD COLUMN winDropPct REAL NOT NULL DEFAULT 0.0")
                }
                if ("psychologyTag" !in existing) {
                    db.execSQL("ALTER TABLE saved_mistake_records ADD COLUMN psychologyTag TEXT NOT NULL DEFAULT ''")
                }
                if ("errorTypeTag" !in existing) {
                    db.execSQL("ALTER TABLE saved_mistake_records ADD COLUMN errorTypeTag TEXT NOT NULL DEFAULT ''")
                }
                if ("humanFindability" !in existing) {
                    db.execSQL("ALTER TABLE saved_mistake_records ADD COLUMN humanFindability INTEGER NOT NULL DEFAULT 75")
                }
                if ("refutationPvUci" !in existing) {
                    db.execSQL("ALTER TABLE saved_mistake_records ADD COLUMN refutationPvUci TEXT NOT NULL DEFAULT ''")
                }

                // 2) Create revenge_puzzles table + indices for SM-2 Revenge Puzzles
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `revenge_puzzles` (
                        `id` TEXT NOT NULL,
                        `ownerUsername` TEXT NOT NULL,
                        `fen` TEXT NOT NULL,
                        `normalizedFen4` TEXT NOT NULL,
                        `openingKey` TEXT NOT NULL,
                        `gameId` TEXT NOT NULL,
                        `gameDateMillis` INTEGER NOT NULL,
                        `ply` INTEGER NOT NULL,
                        `opponentName` TEXT NOT NULL,
                        `moverColor` TEXT NOT NULL,
                        `playerWrongMoveUci` TEXT NOT NULL,
                        `playerWrongMoveSan` TEXT NOT NULL,
                        `bestMoveUci` TEXT NOT NULL,
                        `bestMoveSan` TEXT NOT NULL,
                        `bestLinePvUci` TEXT NOT NULL,
                        `winDropPct` REAL NOT NULL,
                        `multiPvGapPct` REAL NOT NULL,
                        `rootCauseKey` TEXT NOT NULL,
                        `rootCauseLabel` TEXT NOT NULL,
                        `rootCauseDetail` TEXT NOT NULL,
                        `repetitionCount` INTEGER NOT NULL,
                        `intervalDays` INTEGER NOT NULL,
                        `easeFactor` REAL NOT NULL,
                        `nextReviewTimestamp` INTEGER NOT NULL,
                        `lastSolvedDayKey` INTEGER NOT NULL,
                        `distinctCorrectDaysNoHint` INTEGER NOT NULL,
                        `isMastered` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_revenge_puzzles_ownerUsername_nextReviewTimestamp` ON `revenge_puzzles` (`ownerUsername`, `nextReviewTimestamp`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_revenge_puzzles_ownerUsername_normalizedFen4` ON `revenge_puzzles` (`ownerUsername`, `normalizedFen4`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_revenge_puzzles_ownerUsername_isMastered` ON `revenge_puzzles` (`ownerUsername`, `isMastered`)")
            }
        }

        internal val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_cached_games_ownerUsername_hasServerEvals_dateMillis` ON `cached_games` (`ownerUsername`, `hasServerEvals`, `dateMillis`)"
                )
            }
        }

        internal val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `game_mistake_snapshots` (
                        `gameId` TEXT NOT NULL,
                        `ownerUsername` TEXT NOT NULL,
                        `analyzerVersion` INTEGER NOT NULL,
                        `gameDateMillis` INTEGER NOT NULL,
                        `speed` TEXT NOT NULL,
                        `userColor` TEXT NOT NULL,
                        `result` TEXT NOT NULL,
                        `openingName` TEXT NOT NULL,
                        `eco` TEXT NOT NULL,
                        `userAccuracy` INTEGER,
                        `acpl` REAL NOT NULL,
                        `blunderCount` INTEGER NOT NULL,
                        `mistakeCount` INTEGER NOT NULL,
                        `inaccuracyCount` INTEGER NOT NULL,
                        `garbageTimeCount` INTEGER NOT NULL,
                        `totalWinDropPct` REAL NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`gameId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_game_mistake_snapshots_ownerUsername_analyzerVersion` ON `game_mistake_snapshots` (`ownerUsername`, `analyzerVersion`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_game_mistake_snapshots_ownerUsername_gameDateMillis` ON `game_mistake_snapshots` (`ownerUsername`, `gameDateMillis`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_game_mistake_snapshots_ownerUsername_speed` ON `game_mistake_snapshots` (`ownerUsername`, `speed`)"
                )
            }
        }

        internal val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `position_eval_cache` (
                        `fen4Key` TEXT NOT NULL,
                        `zobristHash` INTEGER NOT NULL,
                        `depth` INTEGER NOT NULL,
                        `nodes` INTEGER NOT NULL,
                        `multiPv` INTEGER NOT NULL,
                        `bestMoveUci` TEXT NOT NULL,
                        `cp` INTEGER,
                        `mate` INTEGER,
                        `linesJson` TEXT NOT NULL,
                        `sourceLabel` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`fen4Key`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_position_eval_cache_zobristHash` ON `position_eval_cache` (`zobristHash`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_position_eval_cache_updatedAt` ON `position_eval_cache` (`updatedAt`)"
                )
            }
        }

        internal val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Safe targeted cleanup: drop removed modules only while preserving all
                // games, mistake profiles, snapshots, engine/position caches, and repertoires.
                db.execSQL("DROP TABLE IF EXISTS `personal_puzzles`")
                db.execSQL("DROP TABLE IF EXISTS `coordinate_sessions`")
                db.execSQL("DROP TABLE IF EXISTS `revenge_puzzles`")
            }
        }

        private val PERFORMANCE_CALLBACK = object : RoomDatabase.Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                runCatching {
                    db.execSQL("PRAGMA synchronous = NORMAL")
                    db.execSQL("PRAGMA temp_store = MEMORY")
                    db.execSQL("PRAGMA cache_size = -16000")
                    db.execSQL("PRAGMA wal_autocheckpoint = 1000")
                    db.execSQL("PRAGMA mmap_size = 67108864")
                    db.execSQL("PRAGMA busy_timeout = 3000")
                }
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "kare_analiz.db"
                )
                    .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                    .addCallback(PERFORMANCE_CALLBACK)
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13,
                        MIGRATION_13_14
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
