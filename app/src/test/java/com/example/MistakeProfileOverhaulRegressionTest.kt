package com.example

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.chess.Evaluation
import com.example.core.chess.GameAnalysisSerializer
import com.example.core.chess.GameSummaryItem
import com.example.core.chess.LichessFullStatsReport
import com.example.core.chess.MistakeCategory
import com.example.core.chess.MistakeEducationCatalog
import com.example.core.chess.MoveQuality
import com.example.core.chess.PgnParser
import com.example.core.chess.PieceColor
import com.example.core.chess.PlayerInsightsEngine
import com.example.core.engine.AnalysisAccuracyHelper
import com.example.core.report.MistakeReportDataBuilder
import com.example.core.report.PdfReportOptions
import com.example.data.local.AppDatabase
import com.example.data.local.SavedMistakeRecordEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MistakeProfileOverhaulRegressionTest {

    private fun sampleGame(
        id: String,
        result: String = "0-1",
        analysisJson: String = "",
        hasServerEvals: Boolean = true,
        dateMillis: Long = 1_760_000_000_000L
    ) = GameSummaryItem(
        id = id,
        whiteName = "player1",
        whiteRating = 1500,
        blackName = "opp1",
        blackRating = 1510,
        result = result,
        speed = "blitz",
        openingName = "Sicilian Defense",
        eco = "B33",
        dateMillis = dateMillis,
        pgn = "1. e4 c5 2. Nf3 Nc6 3. d4 cxd4 4. Nxd4 Nf6 5. Nc3 e5 *",
        source = "lichess",
        userColor = PieceColor.WHITE,
        hasServerEvals = hasServerEvals,
        analysisJson = analysisJson
    )

    private fun sampleMistake(
        id: String,
        gameId: String,
        ply: Int = 10,
        quality: String = "BLUNDER",
        cpLoss: Int = 320,
        winDropPct: Float = 24.5f,
        categoryKey: String = "back_rank"
    ) = SavedMistakeRecordEntity(
        id = id,
        ownerUsername = "player1",
        gameId = gameId,
        ply = ply,
        moveSan = "Be3",
        bestMoveSan = "Nxc6",
        bestMoveUci = "d4c6",
        quality = quality,
        cpLoss = cpLoss,
        categoryKey = categoryKey,
        categoryLabel = "Arka yatay zafiyeti",
        phase = "MIDDLEGAME",
        openingName = "Sicilian Defense",
        fenBefore = "r1bqkb1r/pp1p1ppp/2n2n2/4p3/3NP3/2N5/PPP2PPP/R1BQKB1R w KQkq - 2 6",
        fenAfter = "r1bqkb1r/pp1p1ppp/2n2n2/4p3/3NP3/2N1B3/PPP2PPP/R2QKB1R b KQkq - 3 6",
        opponentName = "opp1",
        moverColor = "WHITE",
        savedAt = 1_760_000_000_000L,
        winDropPct = winDropPct
    )

    @Test
    fun `ui insights totals match pdf report totals under identical input`() {
        val games = listOf(
            sampleGame(id = "g1", result = "0-1"),
            sampleGame(id = "g2", result = "1-0"),
            sampleGame(id = "g3", result = "1/2-1/2")
        )
        val mistakes = listOf(
            sampleMistake("mk1", "g1", ply = 11, quality = "BLUNDER", categoryKey = "back_rank"),
            sampleMistake("mk2", "g1", ply = 15, quality = "MISTAKE", cpLoss = 160, winDropPct = 13f, categoryKey = "hanging_piece"),
            sampleMistake("mk3", "g2", ply = 9, quality = "INACCURACY", cpLoss = 75, winDropPct = 6.5f, categoryKey = "opening_trap")
        )

        val insights = PlayerInsightsEngine.buildReport(
            games = games,
            savedMistakes = mistakes,
            nowMs = 1_760_000_100_000L
        )
        val stats = LichessFullStatsReport(
            totalGames = games.size,
            analyzedGames = games.size
        )
        val pdfData = MistakeReportDataBuilder.build(
            username = "player1",
            savedMistakes = mistakes,
            playerInsights = insights,
            lichessStats = stats,
            options = PdfReportOptions(),
            nowMillis = 1_760_000_100_000L
        )

        assertEquals(insights.analyzedGamesCount, pdfData.cover.totalAnalyzedGames)
        assertEquals(insights.totalMistakesCount, pdfData.charts.severity.totalMistakes)
        assertEquals(mistakes.size, pdfData.charts.severity.totalMistakes)
        assertEquals(1, pdfData.charts.severity.blunderCount)
        assertEquals(1, pdfData.charts.severity.mistakeCount)
        assertEquals(1, pdfData.charts.severity.inaccuracyCount)
    }

    @Test
    fun `boundary datasets and corrupt analysis json are isolated safely without NaN`() {
        // 0 games
        val emptyReport = PlayerInsightsEngine.buildReport(emptyList(), emptyList())
        val emptyPdf = MistakeReportDataBuilder.build(
            username = "player1",
            savedMistakes = emptyList(),
            playerInsights = emptyReport,
            lichessStats = LichessFullStatsReport()
        )
        assertEquals(0, emptyReport.analyzedGamesCount)
        assertEquals(0, emptyReport.corruptGamesSkipped)
        assertEquals(0, emptyPdf.cover.totalAnalyzedGames)
        assertNotNull(emptyPdf.cover.lowDataNotice)

        // 1 game + all-draws + corrupt JSON game
        val allDrawsWithCorrupt = listOf(
            sampleGame(id = "d1", result = "1/2-1/2", analysisJson = "{corrupt-not-json-at-all!!!"),
            sampleGame(id = "d2", result = "1/2-1/2", analysisJson = "")
        )
        val drawReport = PlayerInsightsEngine.buildReport(allDrawsWithCorrupt, emptyList())
        assertTrue(
            "Expected corrupt game to be skipped cleanly",
            drawReport.corruptGamesSkipped >= 1
        )
        drawReport.extended.categoryTrends.forEach { row ->
            assertTrue("avgWinDropPct must be finite", row.avgWinDropPct.isFinite())
            assertTrue("impactWinDropPerGame must be finite", row.impactWinDropPerGame.isFinite())
        }
        assertTrue(AnalysisAccuracyHelper.safeFinite(Double.NaN) == 0.0)
        assertTrue(AnalysisAccuracyHelper.safeFiniteFloat(Float.POSITIVE_INFINITY) == 0f)
        assertTrue(AnalysisAccuracyHelper.safeDivide(10.0, 0.0) == 0.0)
        assertTrue(AnalysisAccuracyHelper.safePercent(5, 0) == 0.0)
    }

    @Test
    fun `turkish locale does not corrupt internal key parsing or v2 serializer roundtrip`() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))

            val cat = MistakeCategory.fromKey("back_rank_weakness")
            assertEquals(MistakeCategory.BACK_RANK_WEAKNESS, cat)
            assertEquals(MistakeCategory.fromKey("BACK_RANK_WEAKNESS"), cat)
            assertTrue(cat.severityLabelTr().isNotBlank())
            assertEquals("1,5", MistakeEducationCatalog.formatDecimalTr(1.5, 1))

            // Ensure MoveQuality & v2 envelope roundtrip survive Turkish default locale (I/i)
            val pgn = "1. e4 c5 2. Nf3 Nc6 *"
            val parsed = PgnParser.parseGame(pgn)
            val nodes = parsed.nodes.toMutableList()
            val idx1 = nodes.indexOfFirst { it.ply == 1 }
            val idx2 = nodes.indexOfFirst { it.ply == 2 }
            nodes[idx1] = nodes[idx1].copy(
                evaluation = Evaluation(cp = 20, depth = 14, sourceLabel = "Test"),
                bestMoveUci = "d7d6",
                bestMoveSan = "d6"
            )
            // Positive cp (+280) means White is winning -> terrible blunder for Black on ply 2
            nodes[idx2] = nodes[idx2].copy(
                evaluation = Evaluation(cp = 280, depth = 14, sourceLabel = "Test"),
                quality = MoveQuality.BLUNDER,
                cpLoss = 260
            )
            val v2Json = GameAnalysisSerializer.serializeMainLine(nodes)
            assertTrue("Expected v2 schema envelope", v2Json.contains("\"schemaVersion\":2"))

            val reparsed = PgnParser.parseGame(pgn, analysisJson = v2Json)
            val p1 = reparsed.nodes.first { it.ply == 1 }
            val p2 = reparsed.nodes.first { it.ply == 2 }
            assertEquals(MoveQuality.BLUNDER, p2.quality)
            assertEquals(14, p2.evaluation?.depth)
            assertEquals("d7d6", p1.bestMoveUci)

            // Verify PDF builder accepts lowercase/uppercase quality and color under Turkish locale
            val mk = sampleMistake("mk_tr", "g_tr", quality = "inaccuracy").copy(moverColor = "white")
            val insights = PlayerInsightsEngine.buildReport(listOf(sampleGame("g_tr")), listOf(mk))
            val pdf = MistakeReportDataBuilder.build(
                username = "player1",
                savedMistakes = listOf(mk),
                playerInsights = insights,
                lichessStats = LichessFullStatsReport(totalGames = 1, analyzedGames = 1)
            )
            assertEquals(1, pdf.charts.severity.inaccuracyCount)
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `garbage time filter and low sample labels behave as expected`() {
        assertTrue(
            AnalysisAccuracyHelper.isGarbageTimeEval(
                Evaluation(cp = 800),
                Evaluation(cp = 1200)
            )
        )
        assertTrue(
            AnalysisAccuracyHelper.isGarbageTimeEval(
                Evaluation(cp = -750),
                Evaluation(cp = -1100)
            )
        )
        assertFalse(
            AnalysisAccuracyHelper.isGarbageTimeEval(
                Evaluation(cp = 0),
                Evaluation(cp = -300)
            )
        )
        assertEquals("Veri birikiyor", MistakeEducationCatalog.LOW_SAMPLE_LABEL_TR)
    }

    @Test
    fun `room migration 11 to 12 creates snapshot table and indices without dropping data`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dbName = "test_migration_11_12.db"
        context.deleteDatabase(dbName)

        val callback = object : SupportSQLiteOpenHelper.Callback(11) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cached_games` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `ownerUsername` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("INSERT INTO `cached_games` (`id`, `ownerUsername`) VALUES ('g_keep', 'player1')")
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callback)
                .build()
        )
        try {
            val db = helper.writableDatabase
            AppDatabase.MIGRATION_11_12.migrate(db)

            // Existing v11 row is preserved
            db.query("SELECT id FROM cached_games").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("g_keep", c.getString(0))
            }

            // Snapshot table exists and accepts writes
            db.execSQL(
                """
                INSERT INTO `game_mistake_snapshots` (
                    `gameId`, `ownerUsername`, `analyzerVersion`, `gameDateMillis`, `speed`,
                    `userColor`, `result`, `openingName`, `eco`, `userAccuracy`, `acpl`,
                    `blunderCount`, `mistakeCount`, `inaccuracyCount`, `garbageTimeCount`,
                    `totalWinDropPct`, `updatedAt`
                ) VALUES (
                    'g_keep', 'player1', 2, 1760000000000, 'blitz',
                    'WHITE', '1-0', 'Sicilian', 'B33', 84, 32.5,
                    1, 2, 3, 1, 18.2, 1760000000000
                )
                """.trimIndent()
            )
            db.query("SELECT COUNT(*) FROM game_mistake_snapshots WHERE gameId = 'g_keep'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(0))
            }

            // Verify all 3 indices exist
            val indexNames = mutableSetOf<String>()
            db.query("PRAGMA index_list(game_mistake_snapshots)").use { c ->
                val nameCol = c.getColumnIndex("name")
                while (c.moveToNext()) {
                    if (nameCol >= 0) indexNames.add(c.getString(nameCol))
                }
            }
            assertTrue(indexNames.contains("index_game_mistake_snapshots_ownerUsername_analyzerVersion"))
            assertTrue(indexNames.contains("index_game_mistake_snapshots_ownerUsername_gameDateMillis"))
            assertTrue(indexNames.contains("index_game_mistake_snapshots_ownerUsername_speed"))
        } finally {
            helper.close()
            context.deleteDatabase(dbName)
        }
    }
}
