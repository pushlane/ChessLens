package com.example

import com.example.core.chess.GameSummaryItem
import com.example.core.chess.MistakeCategory
import com.example.core.chess.PieceColor
import com.example.core.chess.PlayerInsightsEngine
import com.example.data.local.SavedMistakeRecordEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerInsightsEngineTest {

    @Test
    fun allMistakeCategoriesHaveConsistentActionableAdvice() {
        for (cat in MistakeCategory.entries) {
            assertTrue("${cat.name} checkQuestion must not be blank", cat.checkQuestion.isNotBlank())
            assertTrue("${cat.name} shortAdvice must not be blank", cat.shortAdvice.isNotBlank())
            assertTrue("${cat.name} quickDrill must not be blank", cat.quickDrill.isNotBlank())
        }
        assertTrue(MistakeCategory.HANGING_PIECE.shortAdvice.contains("rakip ne yapar", ignoreCase = true))
        assertTrue(MistakeCategory.MATE_OVERSIGHT.shortAdvice.contains("şah çekiş", ignoreCase = true))
        assertTrue(MistakeCategory.MATE_OVERSIGHT.quickDrill.contains("mat bulmaca", ignoreCase = true))
    }

    @Test
    fun emptyInputsProduceSafeReport() {
        val report = PlayerInsightsEngine.buildReport(emptyList(), emptyList())
        assertEquals(0, report.squareHeatmap.totalMapped)
        assertEquals(0, report.missedWins.checkedGames)
        assertEquals(null, report.acplInsight.overallAcpl)
        assertTrue(report.queenTradeInsight.buckets.isEmpty())
        assertTrue(report.nemesis.toughestOpenings.isEmpty())
        assertTrue(report.nemesis.toughestOpponents.isEmpty())
    }

    @Test
    fun computesAllTenNewInsightsAccurately() {
        val analysisJson = """
            [
              {"eval": 30},
              {"eval": 40},
              {"eval": 35},
              {"eval": 320},
              {"eval": 50},
              {"eval": 40}
            ]
        """.trimIndent()

        val queenTradePgn = """
            [Event "Test"]
            [Result "1-0"]

            1. e4 e5 2. d4 exd4 3. Qxd4 Nc6 4. Qd5 Nf6 5. Qd1 d5 6. exd5 Qxd5 7. Qxd5 Nxd5 1-0
        """.trimIndent()

        val games = listOf(
            GameSummaryItem(
                id = "g1",
                whiteName = "Hero",
                whiteRating = 1600,
                blackName = "RivalA",
                blackRating = 1620,
                result = "0-1",
                speed = "blitz",
                openingName = "Sicilian Defense: Bowdler",
                eco = "B20",
                dateMillis = 1000L,
                pgn = queenTradePgn,
                source = "lichess",
                whiteAccuracy = 72,
                blackAccuracy = 84,
                hasServerEvals = true,
                userColor = PieceColor.WHITE,
                analysisJson = analysisJson
            ),
            GameSummaryItem(
                id = "g2",
                whiteName = "RivalA",
                whiteRating = 1630,
                blackName = "Hero",
                blackRating = 1600,
                result = "1-0",
                speed = "blitz",
                openingName = "Sicilian Defense: Old Sicilian",
                eco = "B30",
                dateMillis = 2000L,
                pgn = queenTradePgn,
                source = "lichess",
                whiteAccuracy = 88,
                blackAccuracy = 65,
                hasServerEvals = true,
                userColor = PieceColor.BLACK,
                analysisJson = analysisJson
            )
        )

        val mistakes = listOf(
            SavedMistakeRecordEntity(
                id = "m1",
                ownerUsername = "hero",
                gameId = "g1",
                ply = 11,
                moveSan = "Nxf7+",
                bestMoveSan = "Qe2",
                bestMoveUci = "d1e2",
                quality = "BLUNDER",
                cpLoss = 300,
                categoryKey = MistakeCategory.HANGING_PIECE.key,
                categoryLabel = MistakeCategory.HANGING_PIECE.turkishLabel,
                detailReason = "Taş boşta kaldı",
                phase = "Açılış",
                openingName = "Sicilian Defense",
                fenBefore = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                fenAfter = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b KQkq - 0 1",
                opponentName = "RivalA",
                moverColor = "WHITE"
            ),
            SavedMistakeRecordEntity(
                id = "m2",
                ownerUsername = "hero",
                gameId = "g2",
                ply = 18,
                moveSan = "e8=Q",
                bestMoveSan = "e8=N+",
                bestMoveUci = "e7e8n",
                quality = "MISTAKE",
                cpLoss = 160,
                categoryKey = MistakeCategory.PAWN_STRUCTURE.key,
                categoryLabel = MistakeCategory.PAWN_STRUCTURE.turkishLabel,
                detailReason = "Terfi hatası",
                phase = "Oyun Sonu",
                openingName = "Sicilian Defense",
                fenBefore = "4k3/4P3/8/8/8/8/8/4K3 w - - 0 1",
                fenAfter = "4Q3/8/8/8/8/8/8/4K3 b - - 0 1",
                opponentName = "RivalA",
                moverColor = "WHITE"
            )
        )

        val report = PlayerInsightsEngine.buildReport(games, mistakes)

        // #4 Queen Trade
        assertEquals(2, report.queenTradeInsight.analyzedGamesCount)
        assertNotNull(report.queenTradeInsight.avgTradeMove)

        // #8 Color comparison
        assertNotNull(report.colorComparison.white)
        assertNotNull(report.colorComparison.black)

        // #9 First blunder
        assertEquals(1, report.firstBlunderInsight.gamesWithBlunder)
        assertEquals(1, report.firstBlunderInsight.cleanGames)
        assertEquals(6, report.firstBlunderInsight.avgFirstBlunderMove)

        // #10 ACPL
        assertNotNull(report.acplInsight.overallAcpl)
        assertTrue(report.acplInsight.overallAcpl!! >= 0)

        // #11 Material imbalance
        assertEquals(2, report.materialImbalance.totalEvaluated)

        // #12 Pawn & promotion
        assertEquals(1, report.pawnPromotion.pawnMistakes)
        assertEquals(1, report.pawnPromotion.promotionMistakes)

        // #13 Missed wins (White had opp blunder 35->320 on idx 3, dropped to 50 on idx 4)
        assertEquals(1, report.missedWins.missedWinCount)
        assertEquals(1, report.missedWins.winningChancesCount)

        // #15 Exchange quality
        assertEquals(1, report.exchangeQuality.totalTradeMistakes)

        // #18 Nemesis
        assertEquals(1, report.nemesis.toughestOpponents.size)
        assertEquals("RivalA", report.nemesis.toughestOpponents.first().name)
        assertEquals(1, report.nemesis.toughestOpenings.size)

        // #19 Square heatmap (f7 and e8)
        assertEquals(2, report.squareHeatmap.totalMapped)
        assertEquals(1, report.squareHeatmap.squareCounts[6 * 8 + 5]) // f7
        assertEquals(1, report.squareHeatmap.squareCounts[7 * 8 + 4]) // e8
    }
}
