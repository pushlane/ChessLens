package com.example.core.report

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.core.chess.PieceColor
import com.example.ui.theme.ChessPieceSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt

data class PdfGenerationResult(
    val pageCount: Int,
    val bytesWritten: Long = 0L,
    val file: File? = null
)

internal interface PdfCanvasSink {
    fun startPage(widthPt: Int, heightPt: Int, pageNumber: Int): Canvas
    fun finishPage()
    fun writeTo(outputStream: OutputStream)
    fun close()
}

private class AndroidPdfDocumentSink : PdfCanvasSink {
    private val document = PdfDocument()
    private var activePage: PdfDocument.Page? = null

    override fun startPage(widthPt: Int, heightPt: Int, pageNumber: Int): Canvas {
        val pageInfo = PdfDocument.PageInfo.Builder(widthPt, heightPt, pageNumber).create()
        val page = document.startPage(pageInfo)
        activePage = page
        return page.canvas
    }

    override fun finishPage() {
        val page = activePage ?: return
        document.finishPage(page)
        activePage = null
    }

    override fun writeTo(outputStream: OutputStream) {
        document.writeTo(outputStream)
    }

    override fun close() {
        runCatching { finishPage() }
        runCatching { document.close() }
    }
}

/**
 * Native Android `android.graphics.pdf.PdfDocument` + `Canvas` generator for the A4
 * Mistake Profile Coaching Report (`595 x 842 pt`, `36 pt` margins).
 *
 * Design guarantees:
 * - Zero external PDF libraries (offline, minimal APK footprint, R8-safe).
 * - Uses bundled `R.font.noto_sans` and `R.font.roboto_mono` for crisp Turkish characters.
 * - Two-pass layout engine calculates exact total pages so every footer displays `Sayfa X / Y`.
 * - Strict keep-together pagination prevents splitting cards, charts, or chessboards across pages.
 * - Checks coroutine cancellation between sections and closes `PdfDocument` inside `try/finally`.
 */
object MistakeProfilePdfGenerator {

    const val PAGE_WIDTH_PT = 595
    const val PAGE_HEIGHT_PT = 842
    private const val MARGIN_PT = 36f
    private const val CONTENT_WIDTH_PT = PAGE_WIDTH_PT - MARGIN_PT * 2f // 523 pt
    private const val CONTENT_TOP_PAGE1 = 36f
    private const val CONTENT_TOP_NEXT = 48f
    private const val CONTENT_BOTTOM_LIMIT = 800f // Footer sits in 808..830

    fun loadFonts(context: Context): PdfReportFonts {
        val notoBase = runCatching { ResourcesCompat.getFont(context, R.font.noto_sans) }.getOrNull()
            ?: Typeface.SANS_SERIF
        val monoBase = runCatching { ResourcesCompat.getFont(context, R.font.roboto_mono) }.getOrNull()
            ?: Typeface.MONOSPACE
        return PdfReportFonts(
            body = notoBase,
            bodyBold = Typeface.create(notoBase, Typeface.BOLD),
            mono = monoBase,
            monoBold = Typeface.create(monoBase, Typeface.BOLD)
        )
    }

    suspend fun generateToOutputStream(
        context: Context,
        report: MistakePdfReportData,
        pieceSet: ChessPieceSet = ChessPieceSet.CBURNETT,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): PdfGenerationResult = generateWithSink(
        context = context,
        report = report,
        pieceSet = pieceSet,
        outputStream = outputStream,
        sinkFactory = { AndroidPdfDocumentSink() },
        onProgress = onProgress
    )

    internal suspend fun generateWithSink(
        context: Context,
        report: MistakePdfReportData,
        pieceSet: ChessPieceSet = ChessPieceSet.CBURNETT,
        outputStream: OutputStream,
        sinkFactory: () -> PdfCanvasSink,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): PdfGenerationResult = withContext(Dispatchers.Default) {
        val fonts = loadFonts(context)
        onProgress(0.08f, "Sayfa düzeni hesaplanıyor…")
        coroutineContext.ensureActive()

        // Pass 1: Dry-run layout pass to determine exact totalPages for "Sayfa X / Y"
        val dryCursor = PdfPageCursor(
            sink = null,
            report = report,
            fonts = fonts,
            totalPagesKnown = 1
        )
        renderAllSections(
            context = context,
            cursor = dryCursor,
            report = report,
            pieceSet = pieceSet,
            fonts = fonts,
            dryRun = true,
            onProgress = { _, _ -> }
        )
        val totalPages = max(1, dryCursor.finishAndGetPageCount())
        coroutineContext.ensureActive()
        onProgress(0.20f, "$totalPages sayfalık PDF çiziliyor…")

        // Pass 2: Real PdfDocument render
        val sink = sinkFactory()
        try {
            val realCursor = PdfPageCursor(
                sink = sink,
                report = report,
                fonts = fonts,
                totalPagesKnown = totalPages
            )
            renderAllSections(
                context = context,
                cursor = realCursor,
                report = report,
                pieceSet = pieceSet,
                fonts = fonts,
                dryRun = false,
                onProgress = { frac, msg ->
                    onProgress(0.20f + frac * 0.70f, msg)
                }
            )
            val renderedPages = realCursor.finishAndGetPageCount()
            coroutineContext.ensureActive()

            onProgress(0.92f, "PDF dosyası yazılıyor…")
            withContext(Dispatchers.IO) {
                sink.writeTo(outputStream)
                outputStream.flush()
            }
            onProgress(1f, "Rapor hazır.")
            PdfGenerationResult(pageCount = renderedPages)
        } finally {
            PdfBoardRenderer.releasePieceBitmapCache()
            runCatching { sink.close() }
        }
    }

    suspend fun generateToShareCacheFile(
        context: Context,
        report: MistakePdfReportData,
        pieceSet: ChessPieceSet = ChessPieceSet.CBURNETT,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): PdfGenerationResult = withContext(Dispatchers.IO) {
        val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
        cleanupOldCachedReports(reportsDir)

        val fileName = "Satranc_Hata_Profili_${report.cover.fileDateIso}.pdf"
        val outFile = File(reportsDir, fileName)
        var result: PdfGenerationResult
        BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
            result = generateToOutputStream(
                context = context,
                report = report,
                pieceSet = pieceSet,
                outputStream = bos,
                onProgress = onProgress
            )
        }
        result.copy(bytesWritten = outFile.length(), file = outFile)
    }

    private fun cleanupOldCachedReports(reportsDir: File) {
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        reportsDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(".pdf") && file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }

    private suspend fun renderAllSections(
        context: Context,
        cursor: PdfPageCursor,
        report: MistakePdfReportData,
        pieceSet: ChessPieceSet,
        fonts: PdfReportFonts,
        dryRun: Boolean,
        onProgress: (Float, String) -> Unit
    ) {
        cursor.beginFirstPage()

        // ── SECTION 1: Cover & Executive Summary ─────────────────────────────
        onProgress(0.05f, "Kapak ve yönetici özeti hazırlanıyor…")
        renderCoverAndSummary(cursor, report.cover, fonts, dryRun)
        coroutineContext.ensureActive()

        // ── SECTION 2: Charts & Distributions (when enabled) ─────────────────
        if (report.options.includeChartsAndScorecards) {
            onProgress(0.18f, "Grafikler ve dağılımlar çiziliyor…")
            renderChartsSection(cursor, report.charts, fonts, dryRun)
            coroutineContext.ensureActive()

            // ── SECTION 3: 3-Phase Report Cards ──────────────────────────────
            onProgress(0.32f, "3'lü evre karneleri oluşturuluyor…")
            renderPhaseScorecardsSection(cursor, report.scorecards, fonts, dryRun)
            coroutineContext.ensureActive()
        }

        // ── SECTION 4: In-Depth Mistake Categories + Mini-Boards ─────────────
        onProgress(0.45f, "Hata kategorileri ve örnek tahtalar çiziliyor…")
        renderCategoryGuidesSection(
            context = context,
            cursor = cursor,
            guides = report.activeCategoryGuides,
            cleanRefs = report.cleanCategoriesRef,
            scope = report.options.scope,
            pieceSet = pieceSet,
            fonts = fonts,
            dryRun = dryRun,
            onProgress = { subFrac ->
                onProgress(0.45f + subFrac * 0.42f, "Gerçek maç pozisyonları çiziliyor…")
            }
        )
        coroutineContext.ensureActive()

        // ── SECTION 5: Study Plan, Pre-Game Checklist & Glossary ─────────────
        onProgress(0.90f, "Kişisel çalışma planı ve özet ekleniyor…")
        renderStudyPlanSection(cursor, report.studyPlan, fonts, dryRun)
    }

    // =========================================================================
    // SECTION 1: COVER & EXECUTIVE SUMMARY
    // =========================================================================

    private fun renderCoverAndSummary(
        cursor: PdfPageCursor,
        cover: CoverSummaryData,
        fonts: PdfReportFonts,
        dryRun: Boolean
    ) {
        // Editorial Navy Header Banner
        val bannerH = 88f
        cursor.ensureSpace(bannerH + 14f)
        if (!dryRun) {
            cursor.canvas?.let { c ->
                val rect = RectF(MARGIN_PT, cursor.y, MARGIN_PT + CONTENT_WIDTH_PT, cursor.y + bannerH)
                val bannerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = PdfReportPalette.NAVY_DARK
                    style = Paint.Style.FILL
                }
                c.drawRoundRect(rect, 8f, 8f, bannerPaint)

                // Accent left stripe
                val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = PdfReportPalette.AMBER
                    style = Paint.Style.FILL
                }
                c.drawRoundRect(RectF(MARGIN_PT, cursor.y, MARGIN_PT + 5f, cursor.y + bannerH), 3f, 3f, stripePaint)

                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = fonts.bodyBold
                    textSize = 15.5f
                    color = 0xFFFFFFFF.toInt()
                }
                val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = fonts.body
                    textSize = 8.6f
                    color = 0xFFCBD5E1.toInt()
                }
                val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = fonts.mono
                    textSize = 7.8f
                    color = 0xFFFDE68A.toInt()
                }

                c.drawText(cover.title, MARGIN_PT + 16f, cursor.y + 28f, titlePaint)
                c.drawText(cover.subtitle, MARGIN_PT + 16f, cursor.y + 44f, subPaint)

                val metaLine1 = "Oyuncu: ${cover.username}   •   Rapor Tarihi: ${cover.reportDateDisplay}"
                val metaLine2 = "Analiz Edilen Maç: ${cover.totalAnalyzedGames}   •   Veri Aralığı: ${cover.dateRangeDisplay}"
                c.drawText(metaLine1, MARGIN_PT + 16f, cursor.y + 63f, metaPaint)
                c.drawText(metaLine2, MARGIN_PT + 16f, cursor.y + 76f, metaPaint)
            }
        }
        cursor.y += bannerH + 14f

        // 4 KPI Summary Cards (2x2 clean grid, keep together)
        val kpiGap = 10f
        val kpiColW = (CONTENT_WIDTH_PT - kpiGap) / 2f
        val kpiRowH = 56f
        val kpiGridH = kpiRowH * 2f + kpiGap
        cursor.ensureSpace(kpiGridH + 14f)
        if (!dryRun) {
            cursor.canvas?.let { c ->
                cover.kpiCards.take(4).forEachIndexed { idx, card ->
                    val col = idx % 2
                    val row = idx / 2
                    val x = MARGIN_PT + col * (kpiColW + kpiGap)
                    val y = cursor.y + row * (kpiRowH + kpiGap)
                    drawKpiCard(c, x, y, kpiColW, kpiRowH, card, fonts)
                }
            }
        }
        cursor.y += kpiGridH + 14f

        // Low-data notice (if present)
        if (!cover.lowDataNotice.isNullOrBlank()) {
            val noticePaint = makeTextPaint(fonts.body, 8.2f, PdfReportPalette.SLATE_DARK)
            val layout = buildStaticLayout(cover.lowDataNotice, noticePaint, (CONTENT_WIDTH_PT - 24f).roundToInt())
            val boxH = layout.height + 18f
            cursor.ensureSpace(boxH + 10f)
            if (!dryRun) {
                cursor.canvas?.let { c ->
                    val r = RectF(MARGIN_PT, cursor.y, MARGIN_PT + CONTENT_WIDTH_PT, cursor.y + boxH)
                    c.drawRoundRect(r, 6f, 6f, fillPaint(PdfReportPalette.AMBER_SOFT))
                    c.drawRoundRect(r, 6f, 6f, strokePaint(PdfReportPalette.AMBER, 0.8f))
                    drawLayoutAt(c, layout, MARGIN_PT + 12f, cursor.y + 9f)
                }
            }
            cursor.y += boxH + 10f
        }

        // Executive Coaching Narrative Box
        val narrativeTitlePaint = makeTextPaint(fonts.bodyBold, 9.6f, PdfReportPalette.NAVY_DARK)
        val narrativeBodyPaint = makeTextPaint(fonts.body, 8.8f, PdfReportPalette.SLATE_BODY)
        val bodyLayout = buildStaticLayout(cover.coachingNarrative, narrativeBodyPaint, (CONTENT_WIDTH_PT - 26f).roundToInt())
        val narrativeH = 26f + bodyLayout.height + 14f
        cursor.ensureSpace(narrativeH + 12f)
        if (!dryRun) {
            cursor.canvas?.let { c ->
                val r = RectF(MARGIN_PT, cursor.y, MARGIN_PT + CONTENT_WIDTH_PT, cursor.y + narrativeH)
                c.drawRoundRect(r, 6f, 6f, fillPaint(PdfReportPalette.CARD_BG))
                c.drawRoundRect(r, 6f, 6f, strokePaint(PdfReportPalette.BORDER, 0.8f))
                // Left accent bar
                c.drawRoundRect(
                    RectF(MARGIN_PT, cursor.y, MARGIN_PT + 4f, cursor.y + narrativeH),
                    2f, 2f, fillPaint(PdfReportPalette.NAVY_MID)
                )
                c.drawText("Genel Koçluk Değerlendirmesi", MARGIN_PT + 14f, cursor.y + 18f, narrativeTitlePaint)
                drawLayoutAt(c, bodyLayout, MARGIN_PT + 14f, cursor.y + 26f)
            }
        }
        cursor.y += narrativeH + 14f
    }

    private fun drawKpiCard(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        card: KpiCardData,
        fonts: PdfReportFonts
    ) {
        val rect = RectF(left, top, left + width, top + height)
        canvas.drawRoundRect(rect, 6f, 6f, fillPaint(PdfReportPalette.CARD_BG))
        canvas.drawRoundRect(rect, 6f, 6f, strokePaint(PdfReportPalette.BORDER_LIGHT, 0.9f))

        val accentColor = PdfReportPalette.accentColor(card.tone)
        canvas.drawRoundRect(RectF(left, top, left + 4f, top + height), 2f, 2f, fillPaint(accentColor))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.bodyBold
            textSize = 7.6f
            color = PdfReportPalette.SLATE_MUTED
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.bodyBold
            textSize = if (card.value.length > 20) 9.8f else 12.8f
            color = PdfReportPalette.NAVY_DARK
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.mono
            textSize = 7.2f
            color = PdfReportPalette.SLATE_BODY
        }

        canvas.drawText(
            card.title.uppercase(com.example.core.chess.MistakeEducationCatalog.TR_LOCALE),
            left + 12f,
            top + 14f,
            titlePaint
        )
        canvas.drawText(ellipsizeSingleLine(card.value, valuePaint, width - 20f), left + 12f, top + 33f, valuePaint)
        canvas.drawText(ellipsizeSingleLine(card.subtitle, subPaint, width - 20f), left + 12f, top + 47f, subPaint)
    }

    // =========================================================================
    // SECTION 2: VISUAL CHARTS & DISTRIBUTIONS
    // =========================================================================

    private fun renderChartsSection(
        cursor: PdfPageCursor,
        charts: ChartsSectionData,
        fonts: PdfReportFonts,
        dryRun: Boolean
    ) {
        drawSectionHeader(
            cursor = cursor,
            sectionNumber = "BÖLÜM 2",
            title = "Görsel Grafikler ve Hata Dağılımları",
            subtitle = "Kategoriler, hata şiddetleri ve oyun evrelerine göre sayısal profilin",
            fonts = fonts,
            dryRun = dryRun
        )

        // 1. Horizontal Category Bar Chart (keep together)
        val barH = PdfChartRenderer.drawHorizontalCategoryBars(
            canvas = null,
            left = MARGIN_PT,
            top = cursor.y,
            width = CONTENT_WIDTH_PT,
            items = charts.categoryBars,
            fonts = fonts,
            dryRun = true
        )
        cursor.ensureSpace(barH + 10f)
        PdfChartRenderer.drawHorizontalCategoryBars(
            canvas = cursor.canvas,
            left = MARGIN_PT,
            top = cursor.y,
            width = CONTENT_WIDTH_PT,
            items = charts.categoryBars,
            fonts = fonts,
            dryRun = dryRun
        )
        cursor.y += barH + 10f

        // 2. Side-by-side Donut Chart (Severity) + Phase Comparison Chart
        val sideGap = 10f
        val leftW = CONTENT_WIDTH_PT * 0.48f
        val rightW = CONTENT_WIDTH_PT - leftW - sideGap
        val sideH = 128f
        cursor.ensureSpace(sideH + 10f)
        PdfChartRenderer.drawSeverityDonutChart(
            canvas = cursor.canvas,
            left = MARGIN_PT,
            top = cursor.y,
            width = leftW,
            severity = charts.severity,
            fonts = fonts,
            dryRun = dryRun
        )
        PdfChartRenderer.drawPhaseComparisonBars(
            canvas = cursor.canvas,
            left = MARGIN_PT + leftW + sideGap,
            top = cursor.y,
            width = rightW,
            phases = charts.phaseRows,
            fonts = fonts,
            dryRun = dryRun
        )
        cursor.y += sideH + 10f

        // 3. Conditional Trend & Clock Psychology / Domino-Tilt Card
        if (charts.trendAndTilt.hasData) {
            val trendH = PdfChartRenderer.drawTrendAndTiltCard(
                canvas = null,
                left = MARGIN_PT,
                top = cursor.y,
                width = CONTENT_WIDTH_PT,
                data = charts.trendAndTilt,
                fonts = fonts,
                dryRun = true
            )
            cursor.ensureSpace(trendH + 12f)
            PdfChartRenderer.drawTrendAndTiltCard(
                canvas = cursor.canvas,
                left = MARGIN_PT,
                top = cursor.y,
                width = CONTENT_WIDTH_PT,
                data = charts.trendAndTilt,
                fonts = fonts,
                dryRun = dryRun
            )
            cursor.y += trendH + 12f
        }
    }

    // =========================================================================
    // SECTION 3: 3-PHASE REPORT CARDS (OPENING / MIDDLEGAME / ENDGAME)
    // =========================================================================

    private fun renderPhaseScorecardsSection(
        cursor: PdfPageCursor,
        scorecards: PhaseScorecardsData,
        fonts: PdfReportFonts,
        dryRun: Boolean
    ) {
        drawSectionHeader(
            cursor = cursor,
            sectionNumber = "BÖLÜM 3",
            title = "3'lü Oyun Evresi Karneleri (0–100)",
            subtitle = "Açılış, Oyun Ortası ve Oyun Sonu alt beceri puanları ve öncelikli çalışma odağı",
            fonts = fonts,
            dryRun = dryRun
        )

        renderPhaseSubGroup(cursor, "Açılış Karnesi", scorecards.openingItems, fonts, dryRun)
        renderPhaseSubGroup(cursor, "Oyun Ortası Karnesi", scorecards.middlegameItems, fonts, dryRun)
        renderPhaseSubGroup(cursor, "Oyun Sonu Karnesi", scorecards.endgameItems, fonts, dryRun)

        // Highlight box: "Öncelikli Çalışma Odağın: En Zayıf 3 Konu"
        if (scorecards.weakestThreeTopics.isNotEmpty()) {
            val titlePaint = makeTextPaint(fonts.bodyBold, 9.5f, PdfReportPalette.CRIMSON)
            val rowTitlePaint = makeTextPaint(fonts.bodyBold, 8.4f, PdfReportPalette.SLATE_DARK)
            val rowDescPaint = makeTextPaint(fonts.body, 7.8f, PdfReportPalette.SLATE_BODY)

            val rowLayouts = scorecards.weakestThreeTopics.map { item ->
                val hintLayout = buildStaticLayout(item.actionHint, rowDescPaint, (CONTENT_WIDTH_PT - 30f).roundToInt())
                item to hintLayout
            }
            val boxH = 26f + rowLayouts.sumOf { (_, l) -> (15 + l.height + 7) }.toFloat() + 6f
            cursor.ensureSpace(boxH + 12f)

            if (!dryRun) {
                cursor.canvas?.let { c ->
                    val r = RectF(MARGIN_PT, cursor.y, MARGIN_PT + CONTENT_WIDTH_PT, cursor.y + boxH)
                    c.drawRoundRect(r, 6f, 6f, fillPaint(PdfReportPalette.CRIMSON_SOFT))
                    c.drawRoundRect(r, 6f, 6f, strokePaint(PdfReportPalette.CRIMSON, 0.9f))
                    c.drawText("Öncelikli Çalışma Odağın: En Zayıf 3 Konu", MARGIN_PT + 12f, cursor.y + 18f, titlePaint)

                    var ry = cursor.y + 28f
                    for ((item, hintLayout) in rowLayouts) {
                        val headerText = "${item.rank}. [${item.phaseLabel}] ${item.title} — ${item.score}/100"
                        c.drawText(headerText, MARGIN_PT + 14f, ry + 8f, rowTitlePaint)
                        drawLayoutAt(c, hintLayout, MARGIN_PT + 16f, ry + 13f)
                        ry += 15f + hintLayout.height + 7f
                    }
                }
            }
            cursor.y += boxH + 12f
        }
    }

    private fun renderPhaseSubGroup(
        cursor: PdfPageCursor,
        groupTitle: String,
        items: List<PhaseSubTypeCardData>,
        fonts: PdfReportFonts,
        dryRun: Boolean
    ) {
        if (items.isEmpty()) {
            val emptyH = 38f
            cursor.ensureSpace(emptyH + 8f)
            if (!dryRun) {
                cursor.canvas?.let { c ->
                    val r = RectF(MARGIN_PT, cursor.y, MARGIN_PT + CONTENT_WIDTH_PT, cursor.y + emptyH)
                    c.drawRoundRect(r, 5f, 5f, fillPaint(PdfReportPalette.CARD_BG))
                    c.drawRoundRect(r, 5f, 5f, strokePaint(PdfReportPalette.BORDER_LIGHT, 0.7f))
                    c.drawText(groupTitle, MARGIN_PT + 10f, cursor.y + 14f, makeTextPaint(fonts.bodyBold, 8.8f, PdfReportPalette.NAVY_DARK))
                    c.drawText("Henüz yeterli veri yok — bu evre için daha fazla maç analiz edilmelidir.", MARGIN_PT + 10f, cursor.y + 28f, makeTextPaint(fonts.body, 7.8f, PdfReportPalette.SLATE_MUTED))
                }
            }
            cursor.y += emptyH + 8f
            return
        }

        // Keep group heading + first row together
        val firstRowH = measureScorecardRow(items.first(), fonts).first
        cursor.ensureSpace(18f + firstRowH + 8f)

        if (!dryRun) {
            cursor.canvas?.let { c ->
                c.drawText(groupTitle, MARGIN_PT, cursor.y + 11f, makeTextPaint(fonts.bodyBold, 9.6f, PdfReportPalette.NAVY_MID))
                c.drawLine(MARGIN_PT, cursor.y + 15f, MARGIN_PT + CONTENT_WIDTH_PT, cursor.y + 15f, strokePaint(PdfReportPalette.BORDER_LIGHT, 0.7f))
            }
        }
        cursor.y += 20f

        for (item in items) {
            val (rowH, descLayout) = measureScorecardRow(item, fonts)
            cursor.ensureSpace(rowH + 6f)
            if (!dryRun) {
                cursor.canvas?.let { c ->
                    drawScorecardRow(c, MARGIN_PT, cursor.y, CONTENT_WIDTH_PT, rowH, item, descLayout, fonts)
                }
            }
            cursor.y += rowH + 6f
        }
        cursor.y += 4f
    }

    private fun measureScorecardRow(
        item: PhaseSubTypeCardData,
        fonts: PdfReportFonts
    ): Pair<Float, StaticLayout> {
        val descPaint = makeTextPaint(fonts.body, 7.6f, PdfReportPalette.SLATE_BODY)
        val text = buildString {
            append(item.descriptionTr)
            if (!item.trendNote.isNullOrBlank()) {
                append("  •  Trend: ${item.trendNote}")
            }
        }
        val layout = buildStaticLayout(text, descPaint, (CONTENT_WIDTH_PT - 22f).roundToInt())
        val h = 28f + layout.height + 8f
        return h to layout
    }

    private fun drawScorecardRow(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        item: PhaseSubTypeCardData,
        descLayout: StaticLayout,
        fonts: PdfReportFonts
    ) {
        val rect = RectF(left, top, left + width, top + height)
        canvas.drawRoundRect(rect, 5f, 5f, fillPaint(PdfReportPalette.CARD_BG))
        canvas.drawRoundRect(rect, 5f, 5f, strokePaint(PdfReportPalette.BORDER_LIGHT, 0.7f))

        val titlePaint = makeTextPaint(fonts.bodyBold, 8.4f, PdfReportPalette.SLATE_DARK)
        val samplePaint = makeTextPaint(fonts.mono, 7.1f, PdfReportPalette.SLATE_MUTED)
        val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.monoBold
            textSize = 8.4f
            color = PdfReportPalette.scoreColor(item.score)
            textAlign = Paint.Align.RIGHT
        }

        canvas.drawText(item.title, left + 10f, top + 13f, titlePaint)
        val scoreText = item.score?.let { "$it / 100" } ?: "Veri yok"
        canvas.drawText(scoreText, left + width - 10f, top + 13f, scorePaint)

        // Progress bar + sample info on row 2
        val barW = 148f
        PdfChartRenderer.drawScoreProgressBar(canvas, left + 10f, top + 18f, barW, 5.5f, item.score)
        canvas.drawText(item.sampleInfo, left + 10f + barW + 10f, top + 23f, samplePaint)

        // Description
        drawLayoutAt(canvas, descLayout, left + 10f, top + 28f)
    }

    // =========================================================================
    // SECTION 4: IN-DEPTH GUIDE FOR ALL MISTAKE CATEGORIES + REAL MINI-BOARDS
    // =========================================================================

    private suspend fun renderCategoryGuidesSection(
        context: Context,
        cursor: PdfPageCursor,
        guides: List<CategoryGuideSection>,
        cleanRefs: List<CleanCategoryRefData>,
        scope: PdfReportScope,
        pieceSet: ChessPieceSet,
        fonts: PdfReportFonts,
        dryRun: Boolean,
        onProgress: (Float) -> Unit
    ) {
        val scopeSub = if (scope == PdfReportScope.FULL_DETAILED) {
            "Aktif hata kategorilerinin derinlemesine koçluk rehberi, gerçek maç tahtaları ve temiz kategoriler"
        } else {
            "En yüksek puan kaybettiren öncelikli hata kategorileri ve gerçek maç tahtaları"
        }
        drawSectionHeader(
            cursor = cursor,
            sectionNumber = "BÖLÜM 4",
            title = "Hata Kategorileri Detaylı Rehberi & Gerçek Maç Örnekleri",
            subtitle = scopeSub,
            fonts = fonts,
            dryRun = dryRun
        )

        if (guides.isEmpty()) {
            val emptyH = 44f
            cursor.ensureSpace(emptyH + 10f)
            if (!dryRun) {
                cursor.canvas?.let { c ->
                    val r = RectF(MARGIN_PT, cursor.y, MARGIN_PT + CONTENT_WIDTH_PT, cursor.y + emptyH)
                    c.drawRoundRect(r, 6f, 6f, fillPaint(PdfReportPalette.GREEN_SOFT))
                    c.drawRoundRect(r, 6f, 6f, strokePaint(PdfReportPalette.GREEN, 0.8f))
                    c.drawText(
                        "Kayıtlı Aktif Hata Kategorisi Yok",
                        MARGIN_PT + 12f,
                        cursor.y + 17f,
                        makeTextPaint(fonts.bodyBold, 9.0f, PdfReportPalette.GREEN)
                    )
                    c.drawText(
                        "Analiz edilen maçlarında henüz tekrar eden hata kaydı bulunmuyor. Aşağıdaki 30 kategori rehberini önleyici kontrol listesi olarak kullanabilirsin.",
                        MARGIN_PT + 12f,
                        cursor.y + 32f,
                        makeTextPaint(fonts.body, 7.8f, PdfReportPalette.SLATE_DARK)
                    )
                }
            }
            cursor.y += emptyH + 12f
        } else {
            guides.forEachIndexed { idx, guide ->
                coroutineContext.ensureActive()
                renderSingleCategoryGuide(context, cursor, idx + 1, guide, pieceSet, fonts, dryRun)
                onProgress((idx + 1).toFloat() / guides.size.coerceAtLeast(1).toFloat())
            }
        }

        // Clean / 0-occurrence categories reference table (ensures ALL 30 MistakeCategory values are covered cleanly in FULL_DETAILED mode)
        if (cleanRefs.isNotEmpty()) {
            val headerH = 26f
            val firstRefH = measureCleanCategoryRow(cleanRefs.first(), fonts).first
            cursor.ensureSpace(headerH + firstRefH + 10f)
            if (!dryRun) {
                cursor.canvas?.let { c ->
                    c.drawText(
                        "Henüz Maçlarında Görülmeyen / Temiz Kategoriler (${cleanRefs.size} Kategori • 0 Hata)",
                        MARGIN_PT,
                        cursor.y + 12f,
                        makeTextPaint(fonts.bodyBold, 9.4f, PdfReportPalette.GREEN)
                    )
                    c.drawText(
                        "Bu kategorilerde analiz edilen maçlarında hata tespit edilmedi; satranç bilgisini taze tutmak için kısa tanım ve kontrol sorusu aşağıda özetlenmiştir.",
                        MARGIN_PT,
                        cursor.y + 23f,
                        makeTextPaint(fonts.body, 7.4f, PdfReportPalette.SLATE_MUTED)
                    )
                }
            }
            cursor.y += headerH + 4f

            for (ref in cleanRefs) {
                val (rowH, layout) = measureCleanCategoryRow(ref, fonts)
                cursor.ensureSpace(rowH + 4f)
                if (!dryRun) {
                    cursor.canvas?.let { c ->
                        val r = RectF(MARGIN_PT, cursor.y, MARGIN_PT + CONTENT_WIDTH_PT, cursor.y + rowH)
                        c.drawRoundRect(r, 4f, 4f, fillPaint(PdfReportPalette.CARD_BG))
                        c.drawRoundRect(r, 4f, 4f, strokePaint(PdfReportPalette.BORDER_LIGHT, 0.6f))

                        c.drawText(
                            "${ref.title}  [${ref.groupLabel}]",
                            MARGIN_PT + 10f,
                            cursor.y + 12f,
                            makeTextPaint(fonts.bodyBold, 8.0f, PdfReportPalette.NAVY_DARK)
                        )
                        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            typeface = fonts.monoBold
                            textSize = 7.0f
                            color = PdfReportPalette.GREEN
                            textAlign = Paint.Align.RIGHT
                        }
                        c.drawText("0 hata • Temiz", MARGIN_PT + CONTENT_WIDTH_PT - 10f, cursor.y + 12f, badgePaint)
                        drawLayoutAt(c, layout, MARGIN_PT + 10f, cursor.y + 16f)
                    }
                }
                cursor.y += rowH + 4f
            }
            cursor.y += 8f
        }
    }

    private fun measureCleanCategoryRow(
        ref: CleanCategoryRefData,
        fonts: PdfReportFonts
    ): Pair<Float, StaticLayout> {
        val text = "${ref.whatIsIt}  Kontrol sorusu: \"${ref.checkQuestion}\""
        val layout = buildStaticLayout(text, makeTextPaint(fonts.body, 7.3f, PdfReportPalette.SLATE_BODY), (CONTENT_WIDTH_PT - 20f).roundToInt())
        return (20f + layout.height + 5f) to layout
    }

    private fun renderSingleCategoryGuide(
        context: Context,
        cursor: PdfPageCursor,
        indexNum: Int,
        guide: CategoryGuideSection,
        pieceSet: ChessPieceSet,
        fonts: PdfReportFonts,
        dryRun: Boolean
    ) {
        val bodyPaint = makeTextPaint(fonts.body, 8.0f, PdfReportPalette.SLATE_BODY)
        val labelPaint = makeTextPaint(fonts.bodyBold, 8.1f, PdfReportPalette.NAVY_MID)
        val innerW = (CONTENT_WIDTH_PT - 24f).roundToInt()

        val whatLayout = buildStaticLayout(guide.whatIsIt, bodyPaint, innerW)
        val whyLayout = buildStaticLayout(guide.whyInYourGames, bodyPaint, innerW)

        // Block A: Category Header + What Is It + Why In Your Games (keep together)
        val blockAH = 38f + 13f + whatLayout.height + 9f + 13f + whyLayout.height + 12f
        cursor.ensureSpace(blockAH + 8f)

        if (!dryRun) {
            cursor.canvas?.let { c ->
                val rect = RectF(MARGIN_PT, cursor.y, MARGIN_PT + CONTENT_WIDTH_PT, cursor.y + blockAH)
                c.drawRoundRect(rect, 6f, 6f, fillPaint(PdfReportPalette.CARD_BG))
                c.drawRoundRect(rect, 6f, 6f, strokePaint(PdfReportPalette.BORDER, 0.8f))

                // Top category header band
                val headerRect = RectF(MARGIN_PT, cursor.y, MARGIN_PT + CONTENT_WIDTH_PT, cursor.y + 32f)
                c.drawRoundRect(headerRect, 6f, 6f, fillPaint(PdfReportPalette.CARD_BG_ALT))
                val accentCol = PdfReportPalette.accentColor(guide.severityTone)
                c.drawRoundRect(RectF(MARGIN_PT, cursor.y, MARGIN_PT + 4.5f, cursor.y + 32f), 2f, 2f, fillPaint(accentCol))

                val titlePaint = makeTextPaint(fonts.bodyBold, 9.5f, PdfReportPalette.NAVY_DARK)
                val metaPaint = makeTextPaint(fonts.mono, 7.2f, PdfReportPalette.SLATE_MUTED)
                c.drawText("$indexNum. ${guide.title}", MARGIN_PT + 12f, cursor.y + 14f, titlePaint)
                val statsLine = "${guide.groupLabel} • ${guide.totalCount} hata (%${guide.sharePct}) • ${guide.blunderCount} ?? / ${guide.mistakeCount} ? / ${guide.inaccuracyCount} ?! • Evre: ${guide.primaryPhaseLabel}"
                c.drawText(ellipsizeSingleLine(statsLine, metaPaint, CONTENT_WIDTH_PT - 108f), MARGIN_PT + 12f, cursor.y + 26f, metaPaint)

                // Priority pill on top-right
                val pillPaint = makeTextPaint(fonts.bodyBold, 7.2f, accentCol)
                val pillW = pillPaint.measureText(guide.severityTag) + 14f
                val pillRect = RectF(MARGIN_PT + CONTENT_WIDTH_PT - pillW - 10f, cursor.y + 8f, MARGIN_PT + CONTENT_WIDTH_PT - 10f, cursor.y + 23f)
                c.drawRoundRect(pillRect, 8f, 8f, fillPaint(PdfReportPalette.accentBgColor(guide.severityTone)))
                c.drawText(guide.severityTag, pillRect.left + 7f, pillRect.top + 10.5f, pillPaint)

                var y = cursor.y + 40f
                c.drawText("Bu Hata Nedir?", MARGIN_PT + 12f, y + 8f, labelPaint)
                y += 12f
                drawLayoutAt(c, whatLayout, MARGIN_PT + 12f, y)
                y += whatLayout.height + 9f

                c.drawText("Oyunlarında Neden Ortaya Çıkıyor?", MARGIN_PT + 12f, y + 8f, labelPaint)
                y += 12f
                drawLayoutAt(c, whyLayout, MARGIN_PT + 12f, y)
            }
        }
        cursor.y += blockAH + 6f

        // Block B: 1 or 2 Real-Game Visual Mini-Boards (each board card strictly kept together)
        for ((exIdx, example) in guide.examples.withIndex()) {
            renderExampleBoardCard(
                context = context,
                cursor = cursor,
                exampleIndex = exIdx + 1,
                totalExamples = guide.examples.size,
                example = example,
                pieceSet = pieceSet,
                fonts = fonts,
                dryRun = dryRun
            )
        }

        // Block C: "Nasıl Geliştirirsin?" + In-Game Check Question (keep together)
        val stepLayouts = guide.howToImproveSteps.mapIndexed { sIdx, stepText ->
            buildStaticLayout("${sIdx + 1}. $stepText", bodyPaint, innerW)
        }
        val checkLayout = buildStaticLayout(
            "Maç İçi Kontrol Sorusu: \"${guide.checkQuestion}\"",
            makeTextPaint(fonts.bodyBold, 7.9f, PdfReportPalette.GREEN),
            innerW - 8
        )
        val blockCH = 22f + stepLayouts.sumOf { it.height + 4 } + checkLayout.height + 18f
        cursor.ensureSpace(blockCH + 12f)

        if (!dryRun) {
            cursor.canvas?.let { c ->
                val rect = RectF(MARGIN_PT, cursor.y, MARGIN_PT + CONTENT_WIDTH_PT, cursor.y + blockCH)
                c.drawRoundRect(rect, 6f, 6f, fillPaint(PdfReportPalette.CARD_BG))
                c.drawRoundRect(rect, 6f, 6f, strokePaint(PdfReportPalette.BORDER_LIGHT, 0.8f))

                c.drawText("Nasıl Geliştirirsin?", MARGIN_PT + 12f, cursor.y + 15f, labelPaint)
                var y = cursor.y + 21f
                for (sl in stepLayouts) {
                    drawLayoutAt(c, sl, MARGIN_PT + 12f, y)
                    y += sl.height + 4f
                }
                val qBox = RectF(MARGIN_PT + 10f, y + 2f, MARGIN_PT + CONTENT_WIDTH_PT - 10f, y + checkLayout.height + 12f)
                c.drawRoundRect(qBox, 4f, 4f, fillPaint(PdfReportPalette.GREEN_SOFT))
                drawLayoutAt(c, checkLayout, qBox.left + 8f, qBox.top + 5f)
            }
        }
        cursor.y += blockCH + 12f
    }

    private fun renderExampleBoardCard(
        context: Context,
        cursor: PdfPageCursor,
        exampleIndex: Int,
        totalExamples: Int,
        example: CategoryExampleBoardData,
        pieceSet: ChessPieceSet,
        fonts: PdfReportFonts,
        dryRun: Boolean
    ) {
        val boardSize = 152f
        val leftPad = 10f
        val gap = 12f
        val textColW = (CONTENT_WIDTH_PT - leftPad * 2f - boardSize - gap).roundToInt()

        val metaBoldPaint = makeTextPaint(fonts.bodyBold, 8.2f, PdfReportPalette.NAVY_DARK)
        val metaSubPaint = makeTextPaint(fonts.body, 7.4f, PdfReportPalette.SLATE_MUTED)
        val moveMonoPaint = makeTextPaint(fonts.monoBold, 7.9f, PdfReportPalette.SLATE_DARK)
        val explainPaint = makeTextPaint(fonts.body, 7.8f, PdfReportPalette.SLATE_BODY)

        val exTitle = if (totalExamples > 1) {
            "Gerçek Maç Örneği #$exampleIndex • vs ${example.opponentName}"
        } else {
            "Gerçek Maç Örneği • vs ${example.opponentName}"
        }
        val colorStr = if (example.moverColor == PieceColor.WHITE) "Beyaz" else "Siyah"
        val metaLine = "${example.dateDisplay} • $colorStr • ${example.moveNumber}. hamle (${example.phaseLabel}) • ${example.qualityLabel}"
        val openingLine = "Açılış: ${example.openingName}"
        val winLossStr = if (example.winDropPct >= 1f) "-%${example.winDropPct.roundToInt()} kazanma şansı (-${example.cpLoss} cp)" else "-${example.cpLoss} cp"
        val movesLine = "Oynanan (Kırmızı): ${example.playedSan}   |   En İyi (Yeşil): ${example.bestMoveSan}"
        val pvLine = if (example.pvPreviewSan.isNotBlank() && example.pvPreviewSan != example.bestMoveSan) {
            "Önerilen Devam: ${example.pvPreviewSan}   ($winLossStr)"
        } else {
            "Değerlendirme Kaybı: $winLossStr"
        }

        val openingLayout = buildStaticLayout(openingLine, metaSubPaint, textColW)
        val movesLayout = buildStaticLayout(movesLine, moveMonoPaint, textColW)
        val pvLayout = buildStaticLayout(pvLine, makeTextPaint(fonts.mono, 7.2f, PdfReportPalette.GREEN), textColW)
        val explainLayout = buildStaticLayout("Neden hatalıydı, doğru fikir neydi? ${example.explanationTr}", explainPaint, textColW)

        val rightColH = 14f + 12f + openingLayout.height + 5f + movesLayout.height + 3f + pvLayout.height + 6f + explainLayout.height + 6f
        val contentH = max(boardSize + 14f, rightColH)
        val cardH = contentH + 18f

        cursor.ensureSpace(cardH + 6f)

        if (!dryRun) {
            cursor.canvas?.let { c ->
                val rect = RectF(MARGIN_PT, cursor.y, MARGIN_PT + CONTENT_WIDTH_PT, cursor.y + cardH)
                c.drawRoundRect(rect, 6f, 6f, fillPaint(0xFFFFFFFF.toInt()))
                c.drawRoundRect(rect, 6f, 6f, strokePaint(PdfReportPalette.BORDER, 0.8f))

                val boardX = MARGIN_PT + leftPad
                val boardY = cursor.y + 9f
                PdfBoardRenderer.drawPosition(
                    context = context,
                    canvas = c,
                    left = boardX,
                    top = boardY,
                    boardSize = boardSize,
                    fen = example.fenBefore,
                    orientation = example.moverColor,
                    playedFrom = example.playedFrom,
                    playedTo = example.playedTo,
                    bestFrom = example.bestFrom,
                    bestTo = example.bestTo,
                    pieceSet = pieceSet,
                    fonts = fonts
                )

                // Legend under chessboard
                val legY = boardY + boardSize + 10f
                val legPaint = makeTextPaint(fonts.body, 6.8f, PdfReportPalette.SLATE_MUTED)
                c.drawCircle(boardX + 4f, legY - 2.2f, 2.8f, fillPaint(PdfReportPalette.CRIMSON))
                c.drawText("Oynanan (${example.playedSan})", boardX + 10f, legY, legPaint)
                val bestLegX = boardX + boardSize * 0.52f
                c.drawCircle(bestLegX + 4f, legY - 2.2f, 2.8f, fillPaint(PdfReportPalette.GREEN))
                c.drawText("En iyi (${example.bestMoveSan})", bestLegX + 10f, legY, legPaint)

                // Right metadata & coaching explanation
                val rx = boardX + boardSize + gap
                var ry = cursor.y + 10f
                c.drawText(ellipsizeSingleLine(exTitle, metaBoldPaint, textColW.toFloat()), rx, ry + 8f, metaBoldPaint)
                ry += 13f
                c.drawText(ellipsizeSingleLine(metaLine, metaSubPaint, textColW.toFloat()), rx, ry + 7f, metaSubPaint)
                ry += 11f
                drawLayoutAt(c, openingLayout, rx, ry)
                ry += openingLayout.height + 5f

                drawLayoutAt(c, movesLayout, rx, ry)
                ry += movesLayout.height + 3f

                drawLayoutAt(c, pvLayout, rx, ry)
                ry += pvLayout.height + 6f

                drawLayoutAt(c, explainLayout, rx, ry)
            }
        }
        cursor.y += cardH + 6f
    }

    // =========================================================================
    // SECTION 5: PERSONAL STUDY PLAN, PRE-GAME CHECKLIST & GLOSSARY
    // =========================================================================

    private fun renderStudyPlanSection(
        cursor: PdfPageCursor,
        plan: StudyPlanSectionData,
        fonts: PdfReportFonts,
        dryRun: Boolean
    ) {
        drawSectionHeader(
            cursor = cursor,
            sectionNumber = "BÖLÜM 5",
            title = "Kişisel Haftalık Çalışma Planı & Maç Öncesi Kontrol Listesi",
            subtitle = "En yüksek Elo getirisi için uygulanabilir 4 adımlık program ve 3 altın kural",
            fonts = fonts,
            dryRun = dryRun
        )

        val titlePaint = makeTextPaint(fonts.bodyBold, 8.6f, PdfReportPalette.NAVY_DARK)
        val bodyPaint = makeTextPaint(fonts.body, 7.9f, PdfReportPalette.SLATE_BODY)
        val cadencePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.monoBold
            textSize = 7.2f
            color = PdfReportPalette.NAVY_MID
            textAlign = Paint.Align.RIGHT
        }

        // 4-step weekly study plan with checkboxes
        for (step in plan.weeklySteps) {
            val descLayout = buildStaticLayout(step.description, bodyPaint, (CONTENT_WIDTH_PT - 36f).roundToInt())
            val rowH = 22f + descLayout.height + 10f
            cursor.ensureSpace(rowH + 6f)
            if (!dryRun) {
                cursor.canvas?.let { c ->
                    val r = RectF(MARGIN_PT, cursor.y, MARGIN_PT + CONTENT_WIDTH_PT, cursor.y + rowH)
                    c.drawRoundRect(r, 5f, 5f, fillPaint(PdfReportPalette.CARD_BG))
                    c.drawRoundRect(r, 5f, 5f, strokePaint(PdfReportPalette.BORDER_LIGHT, 0.8f))

                    // Checkbox [ ]
                    val cbRect = RectF(MARGIN_PT + 10f, cursor.y + 10f, MARGIN_PT + 21f, cursor.y + 21f)
                    c.drawRoundRect(cbRect, 2f, 2f, strokePaint(PdfReportPalette.NAVY_MID, 1.1f))

                    c.drawText(step.title, MARGIN_PT + 28f, cursor.y + 18f, titlePaint)
                    c.drawText(step.cadenceLabel, MARGIN_PT + CONTENT_WIDTH_PT - 10f, cursor.y + 18f, cadencePaint)
                    drawLayoutAt(c, descLayout, MARGIN_PT + 28f, cursor.y + 23f)
                }
            }
            cursor.y += rowH + 6f
        }
        cursor.y += 6f

        // "Maça Başlamadan Önce 3 Altın Kontrol Kuralı" callout box (keep together)
        val ruleHeadPaint = makeTextPaint(fonts.bodyBold, 8.4f, PdfReportPalette.NAVY_DARK)
        val ruleQPaint = makeTextPaint(fonts.bodyBold, 7.9f, PdfReportPalette.GREEN)
        val ruleRemPaint = makeTextPaint(fonts.body, 7.6f, PdfReportPalette.SLATE_BODY)

        val ruleLayouts = plan.goldenRules.map { rule ->
            val qL = buildStaticLayout("Soru: \"${rule.checkQuestion}\"", ruleQPaint, (CONTENT_WIDTH_PT - 30f).roundToInt())
            val rL = buildStaticLayout(rule.reminder, ruleRemPaint, (CONTENT_WIDTH_PT - 30f).roundToInt())
            Triple(rule, qL, rL)
        }
        val goldenBoxH = 28f + ruleLayouts.sumOf { (_, qL, rL) -> (14 + qL.height + rL.height + 8) }.toFloat() + 6f
        cursor.ensureSpace(goldenBoxH + 12f)

        if (!dryRun) {
            cursor.canvas?.let { c ->
                val r = RectF(MARGIN_PT, cursor.y, MARGIN_PT + CONTENT_WIDTH_PT, cursor.y + goldenBoxH)
                c.drawRoundRect(r, 6f, 6f, fillPaint(PdfReportPalette.GREEN_SOFT))
                c.drawRoundRect(r, 6f, 6f, strokePaint(PdfReportPalette.GREEN, 0.9f))
                c.drawText(
                    "Maça Başlamadan Önce 3 Altın Kontrol Kuralı",
                    MARGIN_PT + 12f,
                    cursor.y + 18f,
                    makeTextPaint(fonts.bodyBold, 9.6f, PdfReportPalette.GREEN)
                )
                var ry = cursor.y + 28f
                for ((rule, qL, rL) in ruleLayouts) {
                    c.drawText("Kural ${rule.ruleNumber} — ${rule.headline}", MARGIN_PT + 14f, ry + 9f, ruleHeadPaint)
                    ry += 13f
                    drawLayoutAt(c, qL, MARGIN_PT + 16f, ry)
                    ry += qL.height + 2f
                    drawLayoutAt(c, rL, MARGIN_PT + 16f, ry)
                    ry += rL.height + 7f
                }
            }
        }
        cursor.y += goldenBoxH + 12f

        // Concise Glossary (keep together)
        val glossTermPaint = makeTextPaint(fonts.bodyBold, 7.8f, PdfReportPalette.NAVY_DARK)
        val glossDefPaint = makeTextPaint(fonts.body, 7.4f, PdfReportPalette.SLATE_BODY)
        val glossLayouts = plan.glossary.map { item ->
            item to buildStaticLayout(item.definition, glossDefPaint, (CONTENT_WIDTH_PT - 24f).roundToInt())
        }
        val glossH = 24f + glossLayouts.sumOf { (_, l) -> (12 + l.height + 5) }.toFloat() + 6f
        cursor.ensureSpace(glossH + 8f)

        if (!dryRun) {
            cursor.canvas?.let { c ->
                val r = RectF(MARGIN_PT, cursor.y, MARGIN_PT + CONTENT_WIDTH_PT, cursor.y + glossH)
                c.drawRoundRect(r, 6f, 6f, fillPaint(PdfReportPalette.CARD_BG))
                c.drawRoundRect(r, 6f, 6f, strokePaint(PdfReportPalette.BORDER_LIGHT, 0.8f))
                c.drawText(
                    "Kısa Terimler Sözlüğü",
                    MARGIN_PT + 12f,
                    cursor.y + 16f,
                    makeTextPaint(fonts.bodyBold, 9.0f, PdfReportPalette.NAVY_DARK)
                )
                var gy = cursor.y + 24f
                for ((item, layout) in glossLayouts) {
                    c.drawText(item.term, MARGIN_PT + 12f, gy + 8f, glossTermPaint)
                    drawLayoutAt(c, layout, MARGIN_PT + 12f, gy + 11f)
                    gy += 12f + layout.height + 5f
                }
            }
        }
        cursor.y += glossH + 8f
    }

    // =========================================================================
    // SHARED LAYOUT & DRAWING HELPERS
    // =========================================================================

    private fun drawSectionHeader(
        cursor: PdfPageCursor,
        sectionNumber: String,
        title: String,
        subtitle: String,
        fonts: PdfReportFonts,
        dryRun: Boolean
    ) {
        // Require room for section header + at least 72pt of content beneath so headers never sit orphaned at page bottom
        cursor.ensureSpace(108f)
        if (!dryRun) {
            cursor.canvas?.let { c ->
                val badgePaint = makeTextPaint(fonts.monoBold, 7.2f, PdfReportPalette.AMBER)
                val titlePaint = makeTextPaint(fonts.bodyBold, 12.2f, PdfReportPalette.NAVY_DARK)
                val subPaint = makeTextPaint(fonts.body, 7.8f, PdfReportPalette.SLATE_MUTED)
                c.drawText(sectionNumber, MARGIN_PT, cursor.y + 9f, badgePaint)
                c.drawText(title, MARGIN_PT, cursor.y + 24f, titlePaint)
                c.drawText(subtitle, MARGIN_PT, cursor.y + 35f, subPaint)
                c.drawLine(MARGIN_PT, cursor.y + 40f, MARGIN_PT + CONTENT_WIDTH_PT, cursor.y + 40f, strokePaint(PdfReportPalette.NAVY_MID, 1.0f))
            }
        }
        cursor.y += 48f
    }

    private fun makeTextPaint(tf: Typeface, sizePt: Float, colorInt: Int): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            textSize = sizePt
            color = colorInt
        }

    private fun fillPaint(colorInt: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorInt
        style = Paint.Style.FILL
    }

    private fun strokePaint(colorInt: Int, widthPt: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorInt
        style = Paint.Style.STROKE
        strokeWidth = widthPt
    }

    private fun buildStaticLayout(text: String, paint: TextPaint, widthPx: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, widthPx.coerceAtLeast(32))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(1.5f, 1.0f)
            .setIncludePad(false)
            .build()

    private fun drawLayoutAt(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun ellipsizeSingleLine(text: String, paint: Paint, maxWidth: Float): String {
        if (maxWidth <= 8f) return ""
        if (paint.measureText(text) <= maxWidth) return text
        val ell = "…"
        val ellW = paint.measureText(ell)
        var end = text.length
        while (end > 1 && paint.measureText(text, 0, end) + ellW > maxWidth) {
            end--
        }
        return text.substring(0, end).trimEnd() + ell
    }

    /**
     * Stateful A4 pagination cursor supporting both dry-run page counting and real `PdfCanvasSink` rendering.
     */
    private class PdfPageCursor(
        private val sink: PdfCanvasSink?,
        private val report: MistakePdfReportData,
        private val fonts: PdfReportFonts,
        private val totalPagesKnown: Int
    ) {
        private var currentCanvas: Canvas? = null
        var pageNumber: Int = 0
            private set
        var y: Float = CONTENT_TOP_PAGE1

        val canvas: Canvas? get() = currentCanvas

        fun beginFirstPage() {
            startNewPage()
        }

        fun ensureSpace(neededHeightPt: Float) {
            val maxAllowed = CONTENT_BOTTOM_LIMIT
            val topStart = if (pageNumber <= 1) CONTENT_TOP_PAGE1 else CONTENT_TOP_NEXT
            if (y + neededHeightPt > maxAllowed && y > topStart + 10f) {
                startNewPage()
            }
        }

        private fun startNewPage() {
            finishCurrentPage()
            pageNumber++
            if (sink != null) {
                val c = sink.startPage(PAGE_WIDTH_PT, PAGE_HEIGHT_PT, pageNumber)
                currentCanvas = c
                // Clean white page background
                c.drawColor(PdfReportPalette.PAGE_BG)
                if (pageNumber >= 2) {
                    drawRunningHeader(c)
                }
            }
            y = if (pageNumber == 1) CONTENT_TOP_PAGE1 else CONTENT_TOP_NEXT
        }

        private fun drawRunningHeader(canvas: Canvas) {
            val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = fonts.bodyBold
                textSize = 7.6f
                color = PdfReportPalette.NAVY_MID
            }
            val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = fonts.mono
                textSize = 7.2f
                color = PdfReportPalette.SLATE_MUTED
                textAlign = Paint.Align.RIGHT
            }
            canvas.drawText(
                "Kişisel Satranç Hata Profili • ${report.cover.username}",
                MARGIN_PT,
                28f,
                leftPaint
            )
            canvas.drawText(
                report.cover.reportDateDisplay,
                PAGE_WIDTH_PT - MARGIN_PT,
                28f,
                rightPaint
            )
            canvas.drawLine(
                MARGIN_PT,
                34f,
                PAGE_WIDTH_PT - MARGIN_PT,
                34f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = PdfReportPalette.BORDER_LIGHT
                    strokeWidth = 0.6f
                }
            )
        }

        private fun drawFooter(canvas: Canvas) {
            canvas.drawLine(
                MARGIN_PT,
                808f,
                PAGE_WIDTH_PT - MARGIN_PT,
                808f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = PdfReportPalette.BORDER_LIGHT
                    strokeWidth = 0.6f
                }
            )
            val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = fonts.body
                textSize = 7.2f
                color = PdfReportPalette.SLATE_MUTED
            }
            val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = fonts.monoBold
                textSize = 7.4f
                color = PdfReportPalette.NAVY_MID
                textAlign = Paint.Align.RIGHT
            }
            canvas.drawText(
                "Oluşturulma: ${report.cover.reportDateDisplay}  •  ChessLens Kişisel Koçluk Raporu",
                MARGIN_PT,
                822f,
                leftPaint
            )
            canvas.drawText(
                "Sayfa $pageNumber / $totalPagesKnown",
                PAGE_WIDTH_PT - MARGIN_PT,
                822f,
                rightPaint
            )
        }

        private fun finishCurrentPage() {
            val c = currentCanvas ?: return
            drawFooter(c)
            sink?.finishPage()
            currentCanvas = null
        }

        fun finishAndGetPageCount(): Int {
            finishCurrentPage()
            return pageNumber
        }
    }
}
