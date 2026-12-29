package com.example

import com.example.core.chess.GameSummaryItem
import com.example.core.chess.LichessStatsAnalytics
import com.example.core.chess.PieceColor
import com.example.core.chess.PlayerInsightsEngine
import com.example.core.chess.STARTING_FEN
import com.example.core.report.MistakeReportDataBuilder
import com.example.data.local.SavedMistakeRecordEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class OpeningAccuracyUpgradeTest {

    private fun game(
        id: String,
        result: String,
        pgn: String,
        opening: String? = null,
        eco: String? = null,
        userColor: PieceColor = PieceColor.WHITE,
        speed: String = "blitz",
        accuracy: Int? = 82
    ) = GameSummaryItem(
        id = id,
        whiteName = if (userColor == PieceColor.WHITE) "hero" else "opp",
        whiteRating = 1600,
        blackName = if (userColor == PieceColor.BLACK) "hero" else "opp",
        blackRating = 1600,
        result = result,
        speed = speed,
        openingName = opening,
        eco = eco,
        dateMillis = System.currentTimeMillis(),
        pgn = pgn,
        source = "lichess",
        whiteAccuracy = if (userColor == PieceColor.WHITE) accuracy else 78,
        blackAccuracy = if (userColor == PieceColor.BLACK) accuracy else 78,
        userColor = userColor,
        hasServerEvals = true
    )

    @Test
    fun emptyGamesReturnSafeZeroReportWithoutNaN() {
        val report = LichessStatsAnalytics.compute(emptyList(), emptyList())
        assertEquals(0, report.totalGames)
        assertEquals(0, report.openingsCoveredGames)
        assertTrue(report.allOpenings.isEmpty())
        assertEquals(50, report.whiteBaselinePct)
        assertEquals(50, report.blackBaselinePct)
    }

    @Test
    fun transpositionOrdersMergeIntoSingleCanonicalOpening() {
        val g1 = game("t1", "1-0", "1. d4 Nf6 2. c4 e6 3. Nf3 d5 4. Nc3 Be7 1-0", "Queen's Gambit Declined", "D37")
        val g2 = game("t2", "0-1", "1. c4 e6 2. d4 Nf6 3. Nf3 d5 4. Nc3 Be7 0-1", "English Opening", "A13")
        val report = LichessStatsAnalytics.compute(listOf(g1, g2), emptyList())
        assertEquals("Transposed positions should merge cleanly", 1, report.allOpenings.size)
        val row = report.allOpenings.first()
        assertEquals(2, row.games)
        assertEquals(1, row.wins)
        assertEquals(1, row.losses)
        assertEquals(50, row.scorePct)
        assertTrue("Small sample (n=2) must be flagged lowSample", row.lowSample)
        assertTrue("Canonical UCI line should be populated for Explorer link", row.canonicalLineUci.isNotEmpty())
        assertNotNull("Sample game ID should be populated", row.sampleGameId)
    }

    @Test
    fun shortAbandonedGamesAreExcludedFromOpeningStats() {
        val short1 = game("s1", "0-1", "1. e4 e5 2. Nf3 0-1", "King's Pawn Game", "C40")
        val normal = game("n1", "1-0", "1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 4. d3 Nf6 1-0", "Italian Game", "C50")
        val report = LichessStatsAnalytics.compute(listOf(short1, normal), emptyList())
        assertEquals(1, report.excludedShortGamesCount)
        assertEquals(1, report.openingsCoveredGames)
        assertEquals(1, report.allOpenings.size)
    }

    @Test
    fun garbageTimeMistakesExcludedAndOpeningLossSeparatedFromResultLoss() {
        val gLossBadOpening = game(
            "badOp",
            "0-1",
            "1. e4 {[%eval 0.25]} 1... e5 {[%eval 0.20]} 2. Nf3 {[%eval 0.22]} 2... Nc6 {[%eval 0.25]} 3. Bc4 {[%eval 0.20]} 3... Bc5 {[%eval 0.30]} 4. Qh5 {[%eval -2.20]} 4... Qe7 {[%eval -2.10]} 0-1",
            "Italian Game",
            "C50"
        )
        val gLossSolidOpening = game(
            "solidOp",
            "0-1",
            "1. d4 {[%eval 0.30]} 1... d5 {[%eval 0.30]} 2. c4 {[%eval 0.35]} 2... e6 {[%eval 0.35]} 3. Nc3 {[%eval 0.30]} 3... Nf6 {[%eval 7.20]} 4. Nf3 {[%eval 3.20]} 4... Be7 {[%eval 3.20]} 0-1",
            "Queen's Gambit Declined",
            "D37"
        )
        val mistakes = listOf(
            // Real opening blunder in gLossBadOpening (eval before ply 7 is +0.30)
            SavedMistakeRecordEntity(
                id = "m1", ownerUsername = "hero", gameId = "badOp", ply = 7,
                moveSan = "Qh5", bestMoveSan = "d3", bestMoveUci = "d2d3",
                quality = "BLUNDER", cpLoss = 250, winDropPct = 22f,
                categoryKey = "opening_development", categoryLabel = "Açılış",
                detailReason = "Erken vezir", phase = "Açılış", openingName = "Italian Game",
                fenBefore = STARTING_FEN, fenAfter = STARTING_FEN, opponentName = "opp", moverColor = "WHITE"
            ),
            // Garbage-time blunder (|evalBefore| = 7.20 >= 6.0 from PGN [%eval]) in gLossSolidOpening — MUST be excluded!
            SavedMistakeRecordEntity(
                id = "m2", ownerUsername = "hero", gameId = "solidOp", ply = 7,
                moveSan = "Nf3", bestMoveSan = "e3", bestMoveUci = "e2e3",
                quality = "BLUNDER", cpLoss = 400, winDropPct = 18f,
                categoryKey = "hanging_piece", categoryLabel = "Taş Uyuma",
                detailReason = "Garbage time", phase = "Açılış", openingName = "Queen's Gambit Declined",
                fenBefore = STARTING_FEN, fenAfter = STARTING_FEN, opponentName = "opp", moverColor = "WHITE"
            )
        )
        val report = LichessStatsAnalytics.compute(listOf(gLossBadOpening, gLossSolidOpening), mistakes)
        val badRow = report.allOpenings.firstOrNull { it.sampleGameId == "badOp" }
        val solidRow = report.allOpenings.firstOrNull { it.sampleGameId == "solidOp" }
        assertNotNull(badRow)
        assertNotNull(solidRow)
        assertTrue("Real opening blunder should flag isOpeningProblem", badRow!!.isOpeningProblem)
        assertTrue("Opening drop should be >= 20%", badRow.avgOpeningWinDrop >= 20f)
        assertFalse("Garbage-time blunder should not flag isOpeningProblem", solidRow!!.isOpeningProblem)
        assertEquals("Garbage-time blunder excluded -> 0f drop", 0f, solidRow.avgOpeningWinDrop, 0.01f)
        assertTrue("Low score with clean opening should flag isResultOnlyProblem", solidRow.isResultOnlyProblem)
    }

    @Test
    fun turkishLocaleSafetyAndUiEqualsPdfConsistency() {
        val prev = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            val games = listOf(
                game("u1", "1-0", "1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 4. d3 Nf6 1-0", "Italian Game", "C50"),
                game("u2", "1-0", "1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 4. c3 Nf6 1-0", "Italian Game", "C50"),
                game("u3", "1/2-1/2", "1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 4. O-O Nf6 1/2-1/2", "Italian Game", "C50"),
                game("u4", "0-1", "1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 4. d4 exd4 0-1", "Italian Game", "C50"),
                game("u5", "1-0", "1. e4 e5 2. Nf3 Nc6 3. Bc4 Nf6 4. d3 Bc5 1-0", "Italian Game", "C50")
            )
            val stats = LichessStatsAnalytics.compute(games, emptyList())
            val insights = PlayerInsightsEngine.buildReport(
                games = games,
                savedMistakes = emptyList(),
                masteredRevengeByCategory = emptyMap()
            )
            val pdfData = MistakeReportDataBuilder.build(
                username = "hero",
                savedMistakes = emptyList(),
                playerInsights = insights,
                lichessStats = stats
            )
            assertEquals(1, stats.allOpenings.size)
            val row = stats.allOpenings.first()
            assertFalse("n=5 should no longer be lowSample", row.lowSample)
            assertTrue("LCB must be <= Bayesian score", row.lowerConfidencePct <= row.bayesianScorePct)
            assertEquals("hero", pdfData.cover.username)
        } finally {
            Locale.setDefault(prev)
        }
    }
}
