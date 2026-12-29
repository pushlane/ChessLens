package com.example.core.report

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Print-friendly A4 coaching report color palette.
 * High-contrast dark ink on crisp white / soft off-white card surfaces so every page
 * looks refined on screen and prints cleanly without dark toner waste.
 */
object PdfReportPalette {
    const val PAGE_BG = 0xFFFFFFFF.toInt()
    const val CARD_BG = 0xFFF8FAFC.toInt()
    const val CARD_BG_ALT = 0xFFF1F5F9.toInt()
    const val BORDER = 0xFFCBD5E1.toInt()
    const val BORDER_LIGHT = 0xFFE2E8F0.toInt()

    const val NAVY_DARK = 0xFF0F2942.toInt()
    const val NAVY_MID = 0xFF1E3A5F.toInt()
    const val SLATE_DARK = 0xFF1E293B.toInt()
    const val SLATE_BODY = 0xFF334155.toInt()
    const val SLATE_MUTED = 0xFF64748B.toInt()

    const val CRIMSON = 0xFFC62828.toInt()
    const val CRIMSON_SOFT = 0xFFFEE2E2.toInt()
    const val AMBER = 0xFFD97706.toInt()
    const val AMBER_SOFT = 0xFFFEF3C7.toInt()
    const val GOLD = 0xFFB45309.toInt()
    const val GREEN = 0xFF2E7D32.toInt()
    const val GREEN_SOFT = 0xFFDCFCE7.toInt()
    const val BLUE = 0xFF1D4ED8.toInt()
    const val BLUE_SOFT = 0xFFDBEAFE.toInt()

    fun accentColor(tone: ReportAccentTone): Int = when (tone) {
        ReportAccentTone.NAVY -> NAVY_MID
        ReportAccentTone.CRIMSON -> CRIMSON
        ReportAccentTone.AMBER -> AMBER
        ReportAccentTone.GREEN -> GREEN
        ReportAccentTone.SLATE -> SLATE_MUTED
    }

    fun accentBgColor(tone: ReportAccentTone): Int = when (tone) {
        ReportAccentTone.NAVY -> BLUE_SOFT
        ReportAccentTone.CRIMSON -> CRIMSON_SOFT
        ReportAccentTone.AMBER -> AMBER_SOFT
        ReportAccentTone.GREEN -> GREEN_SOFT
        ReportAccentTone.SLATE -> CARD_BG_ALT
    }

    fun scoreColor(score: Int?): Int = when {
        score == null -> SLATE_MUTED
        score >= 75 -> GREEN
        score >= 55 -> AMBER
        else -> CRIMSON
    }
}

data class PdfReportFonts(
    val body: Typeface,
    val bodyBold: Typeface,
    val mono: Typeface,
    val monoBold: Typeface
)

/**
 * Pure Android Canvas vector chart renderers for the A4 Mistake Profile PDF report.
 * Every renderer supports `dryRun = true` to measure exact height for keep-together pagination.
 */
object PdfChartRenderer {

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (maxWidth <= 8f) return ""
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        val ellW = paint.measureText(ellipsis)
        var end = text.length
        while (end > 1 && paint.measureText(text, 0, end) + ellW > maxWidth) {
            end--
        }
        return text.substring(0, end).trimEnd() + ellipsis
    }

    /**
     * Horizontal stacked severity bar chart of Mistake Categories sorted by count descending.
     * Shows category label, count, share %, and avg cp / win-drop loss.
     */
    fun drawHorizontalCategoryBars(
        canvas: Canvas?,
        left: Float,
        top: Float,
        width: Float,
        items: List<CategoryBarItem>,
        fonts: PdfReportFonts,
        dryRun: Boolean = false
    ): Float {
        val visible = items.take(12)
        val headerH = 22f
        val rowH = 22f
        val footerNoteH = if (items.size > visible.size) 16f else 6f
        val bodyH = if (visible.isEmpty()) 36f else visible.size * rowH
        val totalH = 12f + headerH + bodyH + footerNoteH + 10f
        if (dryRun || canvas == null) return totalH

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PdfReportPalette.CARD_BG
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PdfReportPalette.BORDER_LIGHT
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val rect = RectF(left, top, left + width, top + totalH)
        canvas.drawRoundRect(rect, 6f, 6f, bgPaint)
        canvas.drawRoundRect(rect, 6f, 6f, borderPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.bodyBold
            textSize = 9.5f
            color = PdfReportPalette.NAVY_DARK
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.body
            textSize = 7.5f
            color = PdfReportPalette.SLATE_MUTED
        }
        canvas.drawText("Hata Kategorileri Dağılımı (Sıklığa Göre)", left + 12f, top + 20f, titlePaint)
        canvas.drawText("Kırmızı: ??  •  Turuncu: ?  •  Gri: ?!", left + width - 148f, top + 20f, subPaint)

        if (visible.isEmpty()) {
            val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = fonts.body
                textSize = 8.5f
                color = PdfReportPalette.SLATE_MUTED
            }
            canvas.drawText(
                "Henüz kategori bazlı hata kaydı bulunmuyor.",
                left + 12f,
                top + 46f,
                emptyPaint
            )
            return totalH
        }

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.body
            textSize = 8.0f
            color = PdfReportPalette.SLATE_DARK
        }
        val statsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.mono
            textSize = 7.4f
            color = PdfReportPalette.SLATE_BODY
        }
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PdfReportPalette.BORDER_LIGHT
            style = Paint.Style.FILL
        }
        val blunderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PdfReportPalette.CRIMSON
            style = Paint.Style.FILL
        }
        val mistakePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PdfReportPalette.AMBER
            style = Paint.Style.FILL
        }
        val inaccPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PdfReportPalette.SLATE_MUTED
            style = Paint.Style.FILL
        }

        val maxCount = max(1, visible.maxOf { it.totalCount })
        val labelColW = width * 0.38f
        val statsColW = 114f
        val barLeft = left + 12f + labelColW + 6f
        val barMaxW = (width - 24f - labelColW - statsColW - 12f).coerceAtLeast(60f)

        var y = top + 12f + headerH
        for (item in visible) {
            val cy = y + rowH * 0.5f
            val label = ellipsize(item.labelTr, labelPaint, labelColW)
            canvas.drawText(label, left + 12f, cy + 3f, labelPaint)

            val barTop = cy - 4.5f
            val barBottom = cy + 4.5f
            canvas.drawRoundRect(RectF(barLeft, barTop, barLeft + barMaxW, barBottom), 3f, 3f, trackPaint)

            val safeCount = item.totalCount.coerceAtLeast(0)
            val totalBarW = (barMaxW * (safeCount.toFloat() / maxCount.toFloat())).let {
                if (it.isFinite()) it.coerceIn(4f, barMaxW) else 4f
            }
            val totalItem = max(1, safeCount)
            val bW = (totalBarW * (item.blunderCount.coerceAtLeast(0).toFloat() / totalItem)).let {
                if (it.isFinite()) it.coerceIn(0f, totalBarW) else 0f
            }
            val mW = (totalBarW * (item.mistakeCount.coerceAtLeast(0).toFloat() / totalItem)).let {
                if (it.isFinite()) it.coerceIn(0f, (totalBarW - bW).coerceAtLeast(0f)) else 0f
            }
            val iW = (totalBarW - bW - mW).coerceAtLeast(0f)

            var curX = barLeft
            if (bW > 0.5f) {
                canvas.drawRect(curX, barTop, curX + bW, barBottom, blunderPaint)
                curX += bW
            }
            if (mW > 0.5f) {
                canvas.drawRect(curX, barTop, curX + mW, barBottom, mistakePaint)
                curX += mW
            }
            if (iW > 0.5f) {
                canvas.drawRect(curX, barTop, curX + iW, barBottom, inaccPaint)
            }

            val safeWinDrop = if (item.avgWinDropPct.isFinite()) item.avgWinDropPct else 0f
            val winStr = if (safeWinDrop >= 1f) "-%${safeWinDrop.roundToInt()}" else "-${item.avgCpLoss}cp"
            val statText = "${item.totalCount} (%${item.sharePct}) • $winStr"
            canvas.drawText(statText, barLeft + barMaxW + 8f, cy + 2.8f, statsPaint)
            y += rowH
        }

        if (items.size > visible.size) {
            canvas.drawText(
                "+${items.size - visible.size} diğer kategori aşağıda Bölüm 4'te detaylandırılmıştır.",
                left + 12f,
                y + 10f,
                subPaint
            )
        }
        return totalH
    }

    /**
     * Donut chart showing mistake severity breakdown (Blunder ??, Mistake ?, Inaccuracy ?!)
     * plus Missed Opportunity ("Fırsat Kaçırma") companion stat in the legend.
     */
    fun drawSeverityDonutChart(
        canvas: Canvas?,
        left: Float,
        top: Float,
        width: Float,
        severity: SeverityBreakdownData,
        fonts: PdfReportFonts,
        dryRun: Boolean = false
    ): Float {
        val totalH = 128f
        if (dryRun || canvas == null) return totalH

        val cardRect = RectF(left, top, left + width, top + totalH)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PdfReportPalette.CARD_BG
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PdfReportPalette.BORDER_LIGHT
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        canvas.drawRoundRect(cardRect, 6f, 6f, bgPaint)
        canvas.drawRoundRect(cardRect, 6f, 6f, borderPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.bodyBold
            textSize = 9.2f
            color = PdfReportPalette.NAVY_DARK
        }
        canvas.drawText("Hata Şiddeti Dağılımı", left + 12f, top + 18f, titlePaint)

        val cx = left + 56f
        val cy = top + 74f
        val outerR = 36f
        val strokeW = 14f
        val arcRect = RectF(cx - outerR, cy - outerR, cx + outerR, cy + outerR)

        val ringTrack = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PdfReportPalette.BORDER_LIGHT
            style = Paint.Style.STROKE
            strokeWidth = strokeW
        }
        canvas.drawOval(arcRect, ringTrack)

        if (severity.totalMistakes > 0) {
            val slices = listOf(
                severity.blunderCount to PdfReportPalette.CRIMSON,
                severity.mistakeCount to PdfReportPalette.AMBER,
                severity.inaccuracyCount to PdfReportPalette.SLATE_MUTED
            )
            var startAngle = -90f
            val slicePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = strokeW
                strokeCap = Paint.Cap.BUTT
            }
            for ((count, col) in slices) {
                if (count <= 0) continue
                val sweep = (360f * (count.toFloat() / severity.totalMistakes.toFloat())).let {
                    if (it.isFinite()) it.coerceIn(0f, 360f) else 0f
                }
                if (sweep > 0f) {
                    slicePaint.color = col
                    canvas.drawArc(arcRect, startAngle, sweep, false, slicePaint)
                    startAngle += sweep
                }
            }
        }

        val centerNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.monoBold
            textSize = 13f
            color = PdfReportPalette.NAVY_DARK
            textAlign = Paint.Align.CENTER
        }
        val centerSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.body
            textSize = 6.8f
            color = PdfReportPalette.SLATE_MUTED
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("${severity.totalMistakes}", cx, cy + 3f, centerNumPaint)
        canvas.drawText("hata", cx, cy + 12f, centerSubPaint)

        val legendX = left + 110f
        var legendY = top + 40f
        val legendRows = buildList {
            add(Triple("Büyük Hata (??)", "${severity.blunderCount}  (%${severity.blunderPct})", PdfReportPalette.CRIMSON))
            add(Triple("Hata (?)", "${severity.mistakeCount}  (%${severity.mistakePct})", PdfReportPalette.AMBER))
            add(Triple("Hafif Hata (?!)", "${severity.inaccuracyCount}  (%${severity.inaccuracyPct})", PdfReportPalette.SLATE_MUTED))
            if (severity.missedOpportunityCount > 0) {
                add(Triple("Fırsat Kaçırma", "${severity.missedOpportunityCount} kez", PdfReportPalette.BLUE))
            }
        }

        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val legLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.body
            textSize = 8.0f
            color = PdfReportPalette.SLATE_DARK
        }
        val legValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.monoBold
            textSize = 7.8f
            color = PdfReportPalette.NAVY_DARK
            textAlign = Paint.Align.RIGHT
        }

        for ((lbl, value, col) in legendRows) {
            dotPaint.color = col
            canvas.drawCircle(legendX + 4f, legendY - 2.5f, 3.8f, dotPaint)
            canvas.drawText(lbl, legendX + 13f, legendY, legLabelPaint)
            canvas.drawText(value, left + width - 12f, legendY, legValPaint)
            legendY += 20f
        }

        return totalH
    }

    /**
     * Phase comparison chart (Açılış / Oyun Ortası / Oyun Sonu):
     * Shows mistake density bar + 0-100 average scorecard pill for each phase.
     */
    fun drawPhaseComparisonBars(
        canvas: Canvas?,
        left: Float,
        top: Float,
        width: Float,
        phases: List<PhaseComparisonRow>,
        fonts: PdfReportFonts,
        dryRun: Boolean = false
    ): Float {
        val totalH = 128f
        if (dryRun || canvas == null) return totalH

        val cardRect = RectF(left, top, left + width, top + totalH)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PdfReportPalette.CARD_BG
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PdfReportPalette.BORDER_LIGHT
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        canvas.drawRoundRect(cardRect, 6f, 6f, bgPaint)
        canvas.drawRoundRect(cardRect, 6f, 6f, borderPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.bodyBold
            textSize = 9.2f
            color = PdfReportPalette.NAVY_DARK
        }
        canvas.drawText("Oyun Evreleri Karşılaştırması", left + 12f, top + 18f, titlePaint)

        val maxMistakes = max(1, phases.maxOfOrNull { it.mistakeCount } ?: 1)
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.bodyBold
            textSize = 8.0f
            color = PdfReportPalette.SLATE_DARK
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.mono
            textSize = 7.2f
            color = PdfReportPalette.SLATE_MUTED
            textAlign = Paint.Align.RIGHT
        }
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PdfReportPalette.BORDER_LIGHT
            style = Paint.Style.FILL
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        var y = top + 36f
        val barW = width - 24f
        for (row in phases) {
            canvas.drawText(row.phaseLabel, left + 12f, y, labelPaint)
            val scorePart = row.avgScorecardScore?.let { "Karne $it/100" } ?: "Karne —"
            val rightText = "${row.mistakeCount} hata (${row.blunderCount} ??) • $scorePart"
            canvas.drawText(rightText, left + width - 12f, y, metaPaint)

            val barTop = y + 5f
            val barBottom = barTop + 8f
            canvas.drawRoundRect(RectF(left + 12f, barTop, left + 12f + barW, barBottom), 3f, 3f, trackPaint)

            if (row.mistakeCount > 0) {
                val fillW = (barW * (row.mistakeCount.toFloat() / maxMistakes.toFloat())).coerceAtLeast(6f)
                fillPaint.color = when {
                    row.blunderCount >= 3 || (row.avgScorecardScore != null && row.avgScorecardScore < 55) -> PdfReportPalette.CRIMSON
                    row.mistakeCount >= 2 || (row.avgScorecardScore != null && row.avgScorecardScore < 75) -> PdfReportPalette.AMBER
                    else -> PdfReportPalette.GREEN
                }
                canvas.drawRoundRect(RectF(left + 12f, barTop, left + 12f + fillW, barBottom), 3f, 3f, fillPaint)
            }
            y += 30f
        }
        return totalH
    }

    /**
     * Conditional coaching visual card for Last-20 vs Prev-50 Trend + Clock Psychology / Domino-Tilt.
     * Rendered ONLY when `trendAndTilt.hasData == true`.
     */
    fun drawTrendAndTiltCard(
        canvas: Canvas?,
        left: Float,
        top: Float,
        width: Float,
        data: TrendAndTiltSummaryData,
        fonts: PdfReportFonts,
        dryRun: Boolean = false
    ): Float {
        if (!data.hasData) return 0f

        val hasTrends = data.improvingCategories.isNotEmpty() || data.worseningCategories.isNotEmpty()
        val hasClockBar = data.totalClockTaggedMistakes > 0
        val hasDomino = data.dominoGamesChecked >= 2

        var h = 28f // card top + title
        if (hasTrends) {
            val trendRows = max(data.improvingCategories.size, data.worseningCategories.size)
            h += 18f + trendRows * 14f + 6f
        } else if (data.trendVerdictTr.isNotBlank()) {
            h += 24f
        }
        if (hasClockBar) h += 38f
        if (hasDomino || data.tiltSummaryTr.isNotBlank()) h += 24f
        h += 10f

        if (dryRun || canvas == null) return h

        val cardRect = RectF(left, top, left + width, top + h)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PdfReportPalette.CARD_BG
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PdfReportPalette.BORDER_LIGHT
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        canvas.drawRoundRect(cardRect, 6f, 6f, bgPaint)
        canvas.drawRoundRect(cardRect, 6f, 6f, borderPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.bodyBold
            textSize = 9.2f
            color = PdfReportPalette.NAVY_DARK
        }
        val subBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.bodyBold
            textSize = 7.8f
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.body
            textSize = 7.8f
            color = PdfReportPalette.SLATE_BODY
        }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts.monoBold
            textSize = 7.5f
        }

        val headerTitle = if (data.recentWindowGames > 0 && data.previousWindowGames > 0) {
            "Trend (Son ${data.recentWindowGames} vs Önceki ${data.previousWindowGames} Maç) & Karar Psikolojisi"
        } else {
            "Gelişim Trendi & Saat / Tilt Psikolojisi"
        }
        canvas.drawText(headerTitle, left + 12f, top + 18f, titlePaint)

        var y = top + 32f
        if (hasTrends) {
            val colW = (width - 36f) / 2f
            val rightColX = left + 12f + colW + 12f

            subBoldPaint.color = PdfReportPalette.GREEN
            canvas.drawText("▼ Azalan / İyileşen Hatalar", left + 12f, y, subBoldPaint)
            subBoldPaint.color = PdfReportPalette.CRIMSON
            canvas.drawText("▲ Artan / Dikkat Gerekenler", rightColX, y, subBoldPaint)
            y += 14f

            val rows = max(data.improvingCategories.size, data.worseningCategories.size)
            for (i in 0 until rows) {
                val imp = data.improvingCategories.getOrNull(i)
                if (imp != null) {
                    val txt = ellipsize("• ${imp.labelTr}", bodyPaint, colW - 56f)
                    canvas.drawText(txt, left + 12f, y, bodyPaint)
                    monoPaint.color = PdfReportPalette.GREEN
                    canvas.drawText("${imp.changePct}%", left + 12f + colW - 38f, y, monoPaint)
                }
                val wor = data.worseningCategories.getOrNull(i)
                if (wor != null) {
                    val txt = ellipsize("• ${wor.labelTr}", bodyPaint, colW - 56f)
                    canvas.drawText(txt, rightColX, y, bodyPaint)
                    monoPaint.color = PdfReportPalette.CRIMSON
                    val sign = if (wor.changePct > 0) "+" else ""
                    canvas.drawText("$sign${wor.changePct}%", rightColX + colW - 38f, y, monoPaint)
                }
                y += 14f
            }
            y += 6f
        } else if (data.trendVerdictTr.isNotBlank()) {
            canvas.drawText(ellipsize(data.trendVerdictTr, bodyPaint, width - 24f), left + 12f, y, bodyPaint)
            y += 20f
        }

        if (hasClockBar) {
            subBoldPaint.color = PdfReportPalette.NAVY_MID
            canvas.drawText(
                "Saat Bağlamı (${data.totalClockTaggedMistakes} kayıt): Dürtüsel %${data.impulsePct}  •  Hesaplama %${data.calculationPct}  •  Zaman Sıkışması %${data.timeTroublePct}",
                left + 12f,
                y,
                subBoldPaint
            )
            y += 7f
            val barW = width - 24f
            val barH = 9f
            val barLeft = left + 12f
            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PdfReportPalette.BORDER_LIGHT }
            canvas.drawRoundRect(RectF(barLeft, y, barLeft + barW, y + barH), 3f, 3f, trackPaint)

            val sumPct = max(1, data.impulsePct + data.calculationPct + data.timeTroublePct)
            val impW = barW * (data.impulsePct.toFloat() / sumPct)
            val calcW = barW * (data.calculationPct.toFloat() / sumPct)
            val timeW = (barW - impW - calcW).coerceAtLeast(0f)

            val segPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            var cx = barLeft
            if (impW > 0.5f) {
                segPaint.color = PdfReportPalette.CRIMSON
                canvas.drawRect(cx, y, cx + impW, y + barH, segPaint)
                cx += impW
            }
            if (calcW > 0.5f) {
                segPaint.color = PdfReportPalette.BLUE
                canvas.drawRect(cx, y, cx + calcW, y + barH, segPaint)
                cx += calcW
            }
            if (timeW > 0.5f) {
                segPaint.color = PdfReportPalette.AMBER
                canvas.drawRect(cx, y, cx + timeW, y + barH, segPaint)
            }
            y += 24f
        }

        if (hasDomino || data.tiltSummaryTr.isNotBlank()) {
            val line = if (hasDomino) {
                "Domino / Tilt Oranı: İlk büyük hatadan sonraki 4 hamlede ikinci hata oranı %${data.dominoRatePct} (${data.dominoGamesChecked} maç incelendi)."
            } else {
                data.tiltSummaryTr
            }
            canvas.drawText(ellipsize(line, bodyPaint, width - 24f), left + 12f, y + 4f, bodyPaint)
        }

        return h
    }

    /**
     * Reusable sleek horizontal 0..100 score bar for Phase Sub-Type Scorecards.
     */
    fun drawScoreProgressBar(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        score: Int?
    ) {
        val radius = height / 2f
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PdfReportPalette.BORDER_LIGHT
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(RectF(left, top, left + width, top + height), radius, radius, trackPaint)

        if (score != null) {
            val clamped = score.coerceIn(0, 100)
            val fillW = (width * (clamped / 100f)).coerceAtLeast(if (clamped > 0) height else 0f)
            if (fillW > 0f) {
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = PdfReportPalette.scoreColor(clamped)
                    style = Paint.Style.FILL
                }
                canvas.drawRoundRect(RectF(left, top, left + fillW, top + height), radius, radius, fillPaint)
            }
        }
    }
}
