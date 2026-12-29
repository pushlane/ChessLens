package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import com.example.core.chess.CategoryPsychologySummary
import com.example.core.chess.DominoTiltSummary
import com.example.core.chess.EndgameSubTypeStat
import com.example.core.chess.LichessFullStatsReport
import com.example.core.chess.MiddlegameSubTypeStat
import com.example.core.chess.MistakeCategory
import com.example.core.chess.OpeningSubTypeStat
import com.example.core.chess.PatternClusterReport
import com.example.core.chess.PhaseMistakeStat
import com.example.core.chess.PieceColor
import com.example.core.chess.PlayerInsightsReport
import com.example.core.chess.Square
import com.example.core.chess.TrendBadge
import com.example.core.chess.TrendDirection
import com.example.core.report.MistakeProfilePdfGenerator
import com.example.core.report.MistakeReportDataBuilder
import com.example.core.report.PdfBoardRenderer
import com.example.core.report.PdfReportOptions
import com.example.core.report.PdfReportScope
import com.example.data.local.SavedMistakeRecordEntity
import com.example.ui.theme.ChessPieceSet
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MistakeProfilePdfReportTest {

    private fun sampleMistakes(): List<SavedMistakeRecordEntity> {
        val baseTime = 1_760_000_000_000L
        return listOf(
            SavedMistakeRecordEntity(
                id = "mk_g1_14",
                ownerUsername = "oyuncu_tr",
                gameId = "g1",
                ply = 14,
                moveSan = "Ng5",
                bestMoveSan = "O-O",
                bestMoveUci = "e1g1",
                quality = "BLUNDER",
                cpLoss = 340,
                categoryKey = MistakeCategory.HANGING_PIECE.key,
                categoryLabel = MistakeCategory.HANGING_PIECE.turkishLabel,
                detailReason = "g5 karesindeki at korumasız kaldı",
                phase = "Oyun Ortası",
                openingName = "İtalyan Açılışı",
                fenBefore = "r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4",
                fenAfter = "",
                opponentName = "RakipBir",
                moverColor = "WHITE",
                savedAt = baseTime,
                winDropPct = 28.5f,
                psychologyTag = "IMPULSE_BLUNDER",
                refutationPvUci = "e1g1 d7d6 c2c3"
            ),
            SavedMistakeRecordEntity(
                id = "mk_g2_22",
                ownerUsername = "oyuncu_tr",
                gameId = "g2",
                ply = 22,
                moveSan = "Qd2",
                bestMoveSan = "Rfe1",
                bestMoveUci = "f1e1",
                quality = "BLUNDER",
                cpLoss = 290,
                categoryKey = MistakeCategory.HANGING_PIECE.key,
                categoryLabel = MistakeCategory.HANGING_PIECE.turkishLabel,
                detailReason = "Merkezdeki savunmacı taş boşta bırakıldı",
                phase = "Oyun Ortası",
                openingName = "Sicilya Savunması",
                fenBefore = "r1bq1rk1/pp2bppp/2nppn2/8/3NP3/2N1BP2/PPP3PP/R2QKB1R w KQ - 0 9",
                fenAfter = "",
                opponentName = "RakipIki",
                moverColor = "WHITE",
                savedAt = baseTime + 86_400_000L,
                winDropPct = 24.0f,
                psychologyTag = "TIME_TROUBLE",
                refutationPvUci = "d1d2"
            ),
            SavedMistakeRecordEntity(
                id = "mk_g3_8",
                ownerUsername = "oyuncu_tr",
                gameId = "g3",
                ply = 8,
                moveSan = "Qh5",
                bestMoveSan = "Nf3",
                bestMoveUci = "g1f3",
                quality = "MISTAKE",
                cpLoss = 165,
                categoryKey = MistakeCategory.EARLY_QUEEN_OUTING.key,
                categoryLabel = MistakeCategory.EARLY_QUEEN_OUTING.turkishLabel,
                detailReason = "Vezir erken çıkılarak rakibe gelişim temposu verildi",
                phase = "Açılış",
                openingName = "Şah Piyonu",
                fenBefore = "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2",
                fenAfter = "",
                opponentName = "RakipUc",
                moverColor = "WHITE",
                savedAt = baseTime + 172_800_000L,
                winDropPct = 14.5f
            ),
            SavedMistakeRecordEntity(
                id = "mk_g4_56",
                ownerUsername = "oyuncu_tr",
                gameId = "g4",
                ply = 56,
                moveSan = "Ka8",
                bestMoveSan = "Kd7",
                bestMoveUci = "e8d7",
                quality = "INACCURACY",
                cpLoss = 95,
                categoryKey = MistakeCategory.PASSIVE_ENDGAME_KING.key,
                categoryLabel = MistakeCategory.PASSIVE_ENDGAME_KING.turkishLabel,
                detailReason = "Oyun sonunda şah kenara çekilerek merkez terk edildi",
                phase = "Oyun Sonu",
                openingName = "Vezir Gambiti",
                fenBefore = "4k3/ppp5/8/8/8/8/PPP5/4K3 b - - 0 28",
                fenAfter = "",
                opponentName = "RakipDort",
                moverColor = "BLACK",
                savedAt = baseTime + 259_200_000L,
                winDropPct = 8.2f
            )
        )
    }

    private fun sampleInsights(): PlayerInsightsReport = PlayerInsightsReport(
        phaseMistakes = listOf(
            PhaseMistakeStat("Açılış", totalCount = 1, blunderCount = 0, mistakeCount = 1, inaccuracyCount = 0, avgCpLoss = 165),
            PhaseMistakeStat("Oyun Ortası", totalCount = 2, blunderCount = 2, mistakeCount = 0, inaccuracyCount = 0, avgCpLoss = 315),
            PhaseMistakeStat("Oyun Sonu", totalCount = 1, blunderCount = 0, mistakeCount = 0, inaccuracyCount = 1, avgCpLoss = 95)
        ),
        openingSubTypes = listOf(
            OpeningSubTypeStat("center_control", "Merkez Kontrolü", score = 78, gamesEvaluated = 18, mistakeCount = 2, avgCpLoss = 110, adviceTr = "Merkez piyonlarını sağlam tut."),
            OpeningSubTypeStat("piece_development", "Taş Gelişim Hızı", score = 52, gamesEvaluated = 18, mistakeCount = 6, avgCpLoss = 170, adviceTr = "Hafif taşlarını erken geliştir.")
        ),
        middlegameSubTypes = listOf(
            MiddlegameSubTypeStat("tactical_conversion", "Taktik Fırsat Değerlendirme", score = 46, gamesEvaluated = 18, mistakeCount = 9, avgCpLoss = 240, adviceTr = "Hamle öncesi boşta taş taraması yap."),
            MiddlegameSubTypeStat("pawn_management", "Piyon Yapısı Yönetimi", score = null, gamesEvaluated = 0, mistakeCount = 0, avgCpLoss = 0, adviceTr = "Veri toplandıkça güncellenir.")
        ),
        endgameSubTypes = listOf(
            EndgameSubTypeStat("Piyon Oyun Sonu", gamesOrMistakes = 4, avgCpLoss = 135, blunderCount = 1, score = 61, adviceTr = "Şahını merkeze yürüt.")
        ),
        dominoTilt = DominoTiltSummary(
            gamesWithFirstMajorError = 6,
            gamesWithDominoSecondError = 2,
            dominoRatePct = 33,
            byCategory = mapOf(
                MistakeCategory.HANGING_PIECE.key to CategoryPsychologySummary(
                    categoryKey = MistakeCategory.HANGING_PIECE.key,
                    totalWithClock = 2,
                    impulseCount = 1,
                    timeTroubleCount = 1,
                    impulsePct = 50,
                    timeTroublePct = 50,
                    insightSentenceTr = "Bu hataların %50'si dürtüsel hızlı hamlelerde oluştu."
                )
            ),
            globalImpulsePct = 50,
            globalCalculationPct = 20,
            globalTimeTroublePct = 30,
            totalClockTaggedMistakes = 4,
            summarySentenceTr = "Hata sonrası 10 saniye duraklama skoru korur."
        ),
        patternClusters = PatternClusterReport(
            analyzedGamesCount = 18,
            hasSufficientGames = true,
            recentWindowGames = 10,
            previousWindowGames = 8,
            categoryTrends20v50 = mapOf(
                MistakeCategory.HANGING_PIECE.key to TrendBadge(
                    hasTrend = true,
                    changePct = 18,
                    direction = TrendDirection.WORSENING,
                    labelTr = "+%18 artış"
                ),
                MistakeCategory.EARLY_QUEEN_OUTING.key to TrendBadge(
                    hasTrend = true,
                    changePct = -22,
                    direction = TrendDirection.IMPROVING,
                    labelTr = "-%22 iyileşme"
                )
            )
        )
    )

    private class TestBitmapPdfSink : com.example.core.report.PdfCanvasSink {
        val pageDimensions = mutableListOf<Pair<Int, Int>>()
        var finishedPages = 0
        var closed = false
        private var currentBitmap: Bitmap? = null

        override fun startPage(widthPt: Int, heightPt: Int, pageNumber: Int): Canvas {
            pageDimensions.add(widthPt to heightPt)
            val bmp = Bitmap.createBitmap(widthPt, heightPt, Bitmap.Config.ARGB_8888)
            currentBitmap = bmp
            return Canvas(bmp)
        }

        override fun finishPage() {
            val bmp = currentBitmap ?: return
            finishedPages++
            bmp.recycle()
            currentBitmap = null
        }

        override fun writeTo(outputStream: java.io.OutputStream) {
            outputStream.write("%PDF-1.4\n%test-pages=$finishedPages\n".toByteArray(Charsets.US_ASCII))
        }

        override fun close() {
            finishPage()
            closed = true
        }
    }

    @Test
    fun emptyDataset_buildsHonestReportAndRendersAllA4Pages() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val report = MistakeReportDataBuilder.build(
                username = "yeni_oyuncu",
                savedMistakes = emptyList(),
                playerInsights = PlayerInsightsReport(),
                lichessStats = LichessFullStatsReport(),
                options = PdfReportOptions(scope = PdfReportScope.FULL_DETAILED)
            )

            assertEquals(0, report.charts.severity.totalMistakes)
            assertTrue(report.activeCategoryGuides.isEmpty())
            assertEquals(MistakeCategory.entries.size, report.cleanCategoriesRef.size)
            assertNotNull(report.cover.lowDataNotice)
            assertEquals(4, report.studyPlan.weeklySteps.size)
            assertEquals(3, report.studyPlan.goldenRules.size)
            assertTrue(MistakeReportDataBuilder.defaultFileName().startsWith("Satranc_Hata_Profili_"))
            assertTrue(MistakeReportDataBuilder.defaultFileName().endsWith(".pdf"))

            val sink = TestBitmapPdfSink()
            val out = ByteArrayOutputStream()
            val result = MistakeProfilePdfGenerator.generateWithSink(
                context = context,
                report = report,
                pieceSet = ChessPieceSet.CBURNETT,
                outputStream = out,
                sinkFactory = { sink }
            )
            assertTrue("Empty full-detailed report should render at least 2 pages (cover + 30 clean categories + study plan)", result.pageCount >= 2)
            assertEquals(result.pageCount, sink.finishedPages)
            assertTrue(sink.closed)
            assertTrue(sink.pageDimensions.all { it == (595 to 842) })
            assertEquals("%PDF-", String(out.toByteArray(), 0, 5, Charsets.US_ASCII))
        }
    }

    @Test
    fun populatedDataset_preservesPriorityOrderScopesExamplesAndRendersMultipageA4() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val mistakes = sampleMistakes()
            val insights = sampleInsights()
            val stats = LichessFullStatsReport(totalGames = 24, analyzedGames = 18, avgAccuracy = 79)

            val full2Ex = MistakeReportDataBuilder.build(
                username = "Şampiyon_İğne",
                savedMistakes = mistakes,
                playerInsights = insights,
                lichessStats = stats,
                options = PdfReportOptions(
                    scope = PdfReportScope.FULL_DETAILED,
                    examplesPerCategory = 2,
                    includeChartsAndScorecards = true
                )
            )

            // Severity totals match real records
            assertEquals(4, full2Ex.charts.severity.totalMistakes)
            assertEquals(2, full2Ex.charts.severity.blunderCount)
            assertEquals(1, full2Ex.charts.severity.mistakeCount)
            assertEquals(1, full2Ex.charts.severity.inaccuracyCount)

            // Highest priority category must be HANGING_PIECE (2 blunders)
            assertEquals(MistakeCategory.HANGING_PIECE, full2Ex.activeCategoryGuides.first().category)
            // Two distinct-game examples selected when examplesPerCategory = 2
            val hangingExamples = full2Ex.activeCategoryGuides.first().examples
            assertEquals(2, hangingExamples.size)
            assertEquals(setOf("g1", "g2"), hangingExamples.map { it.gameId }.toSet())
            assertNotNull(hangingExamples.first().playedFrom)
            assertNotNull(hangingExamples.first().bestFrom)

            // All 30 MistakeCategory values accounted for across active + clean reference
            assertEquals(
                MistakeCategory.entries.size,
                full2Ex.activeCategoryGuides.size + full2Ex.cleanCategoriesRef.size
            )

            // Trend & tilt card populated
            assertTrue(full2Ex.charts.trendAndTilt.hasData)
            assertEquals(1, full2Ex.charts.trendAndTilt.improvingCategories.size)
            assertEquals(1, full2Ex.charts.trendAndTilt.worseningCategories.size)

            // Insufficient-data row marked honestly
            val pawnRow = full2Ex.scorecards.middlegameItems.first { it.title == "Piyon Yapısı Yönetimi" }
            assertTrue(pawnRow.insufficientData)

            // Turkish characters preserved
            assertTrue(full2Ex.cover.username.contains("Şampiyon_İğne"))
            assertTrue(full2Ex.cover.coachingNarrative.contains("Şampiyon_İğne"))

            // Priority-only scope omits clean categories reference
            val priorityOnly = MistakeReportDataBuilder.build(
                username = "Şampiyon_İğne",
                savedMistakes = mistakes,
                playerInsights = insights,
                lichessStats = stats,
                options = PdfReportOptions(
                    scope = PdfReportScope.PRIORITY_ONLY,
                    examplesPerCategory = 1,
                    includeChartsAndScorecards = false
                )
            )
            assertTrue(priorityOnly.cleanCategoriesRef.isEmpty())
            assertEquals(1, priorityOnly.activeCategoryGuides.first().examples.size)

            // Render full detailed report across A4 Canvas pages via Robolectric
            val fullSink = TestBitmapPdfSink()
            val fullOut = ByteArrayOutputStream()
            val fullResult = MistakeProfilePdfGenerator.generateWithSink(
                context = context,
                report = full2Ex,
                pieceSet = ChessPieceSet.CBURNETT,
                outputStream = fullOut,
                sinkFactory = { fullSink }
            )
            assertTrue("Full detailed report should span multiple pages", fullResult.pageCount >= 4)
            assertEquals(fullResult.pageCount, fullSink.finishedPages)
            assertTrue(fullSink.closed)
            assertTrue(fullSink.pageDimensions.all { it == (595 to 842) })

            // Priority-only without charts should render fewer pages than full detailed
            val prioSink = TestBitmapPdfSink()
            val prioOut = ByteArrayOutputStream()
            val prioResult = MistakeProfilePdfGenerator.generateWithSink(
                context = context,
                report = priorityOnly,
                pieceSet = ChessPieceSet.MERIDA,
                outputStream = prioOut,
                sinkFactory = { prioSink }
            )
            assertTrue(prioResult.pageCount in 1 until fullResult.pageCount)
            assertEquals(prioResult.pageCount, prioSink.finishedPages)
            assertTrue(prioSink.closed)
        }
    }

    @Test
    fun boardRenderer_handlesValidAndMalformedFenSafely() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fonts = MistakeProfilePdfGenerator.loadFonts(context)
        val bmp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            PdfBoardRenderer.drawPosition(
                context = context,
                canvas = canvas,
                left = 8f,
                top = 8f,
                boardSize = 200f,
                fen = "r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4",
                orientation = PieceColor.BLACK,
                playedFrom = Square.fromAlgebraic("f3"),
                playedTo = Square.fromAlgebraic("g5"),
                bestFrom = Square.fromAlgebraic("e1"),
                bestTo = Square.fromAlgebraic("g1"),
                pieceSet = ChessPieceSet.CBURNETT,
                fonts = fonts
            )
            // Malformed FEN should fall back safely without throwing
            PdfBoardRenderer.drawPosition(
                context = context,
                canvas = canvas,
                left = 8f,
                top = 8f,
                boardSize = 200f,
                fen = "not-a-valid-fen",
                orientation = PieceColor.WHITE,
                playedFrom = null,
                playedTo = null,
                bestFrom = null,
                bestTo = null,
                pieceSet = ChessPieceSet.MERIDA,
                fonts = fonts
            )
            assertFalse(bmp.isRecycled)
        } finally {
            bmp.recycle()
        }
    }
}
