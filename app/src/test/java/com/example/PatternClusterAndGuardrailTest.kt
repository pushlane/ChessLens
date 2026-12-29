package com.example

import com.example.core.chess.GameSummaryItem
import com.example.core.chess.MistakeCategory
import com.example.core.chess.PatternClusterEngine
import com.example.core.chess.PieceColor
import com.example.core.chess.TrendDirection
import com.example.core.engine.FastGameAnalyzer
import com.example.data.local.SavedMistakeRecordEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternClusterAndGuardrailTest {

    private fun makeGame(idx: Int, opening: String = "Sicilian Defense: Najdorf"): GameSummaryItem =
        GameSummaryItem(
            id = "g_$idx",
            whiteName = "Opp",
            whiteRating = 1650,
            blackName = "Hero",
            blackRating = 1650,
            result = "1-0",
            speed = "blitz",
            openingName = opening,
            eco = "B90",
            dateMillis = 1_000_000L + idx * 10_000L,
            pgn = "1. e4 c5 2. Nf3 d6",
            source = "lichess",
            hasServerEvals = true,
            userColor = PieceColor.BLACK
        )

    private fun makeMistake(
        idx: Int,
        gameId: String,
        category: MistakeCategory = MistakeCategory.KING_SAFETY,
        moverColor: String = "BLACK",
        opening: String = "Sicilian Defense: Najdorf",
        ply: Int = 24, // move 12 -> "10-18. hamle"
        winDropPct: Float = 20f,
        humanFindability: Int = 85,
        errorTypeTag: String = FastGameAnalyzer.MultiPvDecisionType.CONCEPTUAL_ERROR.name
    ): SavedMistakeRecordEntity = SavedMistakeRecordEntity(
        id = "m_$idx",
        ownerUsername = "hero",
        gameId = gameId,
        ply = ply,
        moveSan = "g5",
        bestMoveSan = "Be7",
        bestMoveUci = "f8e7",
        quality = "BLUNDER",
        cpLoss = 240,
        categoryKey = category.key,
        categoryLabel = category.turkishLabel,
        phase = "Oyun Ortası",
        openingName = opening,
        fenBefore = "",
        fenAfter = "",
        opponentName = "Opp",
        moverColor = moverColor,
        winDropPct = winDropPct,
        humanFindability = humanFindability,
        errorTypeTag = errorTypeTag
    )

    @Test
    fun `guardrail blocks chronic cluster alarms when analyzed games is below 15`() {
        val games = (1..12).map { makeGame(it) }
        val mistakes = (1..12).map { makeMistake(it, "g_$it") }

        val report = PatternClusterEngine.analyze(games, mistakes)

        assertFalse(report.hasSufficientGames)
        assertEquals(12, report.analyzedGamesCount)
        assertEquals(3, report.gamesNeededForDiagnosis)
        assertEquals(
            "Kesin örüntü teşhisi için 3 analiz edilmiş maç daha gerekiyor",
            report.guardrailMessageTr
        )
        assertTrue("No chronic clusters may be emitted below 15 games", report.topClusters.isEmpty())
    }

    @Test
    fun `guardrail blocks clusters with fewer than 5 occurrences even with 20 analyzed games`() {
        val games = (1..20).map { makeGame(it) }
        // Only 4 identical mistakes -> below 5-occurrence threshold
        val mistakes = (1..4).map { makeMistake(it, "g_$it") }

        val report = PatternClusterEngine.analyze(games, mistakes)

        assertTrue(report.hasSufficientGames)
        assertTrue("Clusters with < 5 occurrences must be suppressed", report.topClusters.isEmpty())
    }

    @Test
    fun `valid 4-axis cluster surfaces when games at least 15 and repeats at least 5, deprioritizing engine-only misses`() {
        val games = (1..20).map { makeGame(it) }
        val mistakes = buildList {
            // 6 human-findable conceptual mistakes in Sicilian moves 10-18 as Black
            for (i in 1..6) {
                add(
                    makeMistake(
                        idx = i,
                        gameId = "g_$i",
                        category = MistakeCategory.KING_SAFETY,
                        moverColor = "BLACK",
                        opening = "Sicilian Defense: Dragon",
                        ply = 26, // move 13 -> 10-18. hamle
                        winDropPct = 22f,
                        humanFindability = 88,
                        errorTypeTag = FastGameAnalyzer.MultiPvDecisionType.CONCEPTUAL_ERROR.name
                    )
                )
            }
            // 7 engine-only 3500-Elo misses (humanFindability = 18 < 35) -> must be filtered out!
            for (i in 7..13) {
                add(
                    makeMistake(
                        idx = i,
                        gameId = "g_$i",
                        category = MistakeCategory.PASSIVE_POSITIONAL,
                        moverColor = "WHITE",
                        opening = "Caro-Kann Defense",
                        ply = 40,
                        winDropPct = 25f,
                        humanFindability = 18,
                        errorTypeTag = FastGameAnalyzer.MultiPvDecisionType.ONLY_MOVE_MISS.name
                    )
                )
            }
        }

        val report = PatternClusterEngine.analyze(games, mistakes)

        assertTrue(report.hasSufficientGames)
        assertEquals(1, report.topClusters.size)
        val top = report.topClusters.first()
        assertEquals("Siyahla", top.colorLabelTr)
        assertEquals("Sicilya Savunması", top.openingFamilyTr)
        assertEquals("10–18. hamle", top.moveWindowTr)
        assertEquals(MistakeCategory.KING_SAFETY.key, top.rootCauseKey)
        assertEquals(6, top.occurrences)
        assertTrue(top.headlineTr.contains("Siyahla Sicilya Savunması"))
    }

    @Test
    fun `chronological Last-20 vs Previous-50 trends detect improvement and worsening accurately`() {
        // 70 chronological games: games 1..50 = previous window, games 51..70 = recent 20 window
        val games = (1..70).map { makeGame(it) }
        val mistakes = buildList {
            var id = 1
            // HANGING_PIECE: 25 times in prev 50 (0.50/game) -> 2 times in last 20 (0.10/game) => IMPROVING (-80%)
            for (g in 1..25) add(makeMistake(id++, "g_$g", category = MistakeCategory.HANGING_PIECE))
            for (g in 51..52) add(makeMistake(id++, "g_$g", category = MistakeCategory.HANGING_PIECE))

            // ENDGAME_TECHNIQUE: 5 times in prev 50 (0.10/game) -> 10 times in last 20 (0.50/game) => WORSENING (+400%)
            for (g in 1..5) add(makeMistake(id++, "g_$g", category = MistakeCategory.ENDGAME_TECHNIQUE, ply = 66))
            for (g in 51..60) add(makeMistake(id++, "g_$g", category = MistakeCategory.ENDGAME_TECHNIQUE, ply = 66))
        }

        val report = PatternClusterEngine.analyze(games, mistakes)

        assertEquals(20, report.recentWindowGames)
        assertEquals(50, report.previousWindowGames)

        val hpTrend = report.categoryTrends20v50[MistakeCategory.HANGING_PIECE.key]
        assertNotNull(hpTrend)
        assertEquals(TrendDirection.IMPROVING, hpTrend!!.direction)
        assertTrue("Expected negative changePct, got ${hpTrend.changePct}", hpTrend.changePct <= -60)

        val egTrend = report.categoryTrends20v50[MistakeCategory.ENDGAME_TECHNIQUE.key]
        assertNotNull(egTrend)
        assertEquals(TrendDirection.WORSENING, egTrend!!.direction)
        assertTrue("Expected positive changePct, got ${egTrend.changePct}", egTrend.changePct >= 100)
    }
}
