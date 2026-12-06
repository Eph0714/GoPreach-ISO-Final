package com.emfitsolutions.gopreach.data.report

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import com.emfitsolutions.gopreach.data.model.PipelineStage
import java.io.OutputStream
import java.util.Locale

/**
 * The House Holder Records PDF. Laid out like the Ministry Coordinates Tracker's report (same header, summary table,
 * status group headings, numbered householders, visit tables, continuation header and "Page X of Y" footer) and drawn
 * with Android's own [PdfDocument], so it needs no extra library and opens in any PDF reader.
 *
 * Page rules: A4 portrait. A householder's heading always stays on the same page as its details (and, with the visit
 * history, its first visit); a short visit is never split; a long remark is split at line breaks into rows that flow on
 * to the next page, so nothing is ever cut off or drawn over the footer.
 */
object HouseholderReportPdf {

    // A4 in PostScript points.
    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val ML = 36f
    private const val MT = 32f
    private const val MR = 36f
    private const val MB = 30f
    private const val CONTENT_W = PAGE_W - ML - MR
    private const val FOOTER_H = 18f
    private const val CONT_HEADER_H = 22f

    /** Longer values are split into several rows of at most this many printed lines. */
    private const val MAX_ROW_LINES = 42

    // Colours: GoPreach's violet for headings; the status colours the Ministry lists use; the written label is always
    // printed too, so a black-and-white print stays readable.
    private const val BRAND = 0xFF6B4FD1.toInt()
    private const val INK = 0xFF1C1B1F.toInt()
    private const val MUTED = 0xFF5E5470.toInt()
    private const val LINE = 0xFFD8CCE6.toInt()
    private const val LABEL_BG = 0xFFF6F1FA.toInt()

    fun statusColor(stage: PipelineStage): Int = when (stage) {
        PipelineStage.SEARCHING -> 0xFFA86400.toInt()
        PipelineStage.RETURN_VISIT -> 0xFF2E7D32.toInt()
        PipelineStage.BIBLE_STUDY -> 0xFF1565C0.toInt()
        PipelineStage.UNASSIGNED_HH -> 0xFFE65100.toInt()
    }

    /** One piece of the page flow: [height] points tall, drawn with its top at the given y. */
    private class Block(val height: Float, val draw: (Canvas, Float) -> Unit)

    private fun gap(h: Float) = Block(h) { _, _ -> }

    // ------------------------------------------------------------------ text helpers

    private fun paint(size: Float, bold: Boolean = false, color: Int = INK, letterSpacingPt: Float = 0f) =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
            this.color = color
            if (letterSpacingPt != 0f) letterSpacing = letterSpacingPt / size
        }

    private fun layout(text: CharSequence, p: TextPaint, width: Float, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, p, width.toInt().coerceAtLeast(1))
            .setAlignment(align)
            .setIncludePad(false)
            .setLineSpacing(0f, 1.08f)
            .build()

    private fun Canvas.drawLayout(l: Layout, x: Float, y: Float) { save(); translate(x, y); l.draw(this); restore() }

    /** "Label: value" — the label muted, the value bold. */
    private fun pair(label: String, value: String): CharSequence = SpannableStringBuilder().apply {
        append("$label: ", ForegroundColorSpan(MUTED), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        append(value, StyleSpan(Typeface.BOLD), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    /** A text block: [padTop] / [padBottom] around a wrapped paragraph indented by [indent]. */
    private fun textBlock(text: CharSequence, p: TextPaint, padTop: Float = 0f, padBottom: Float = 0f, indent: Float = 0f): Block {
        val l = layout(text, p, CONTENT_W - indent)
        return Block(padTop + l.height + padBottom) { c, y -> c.drawLayout(l, ML + indent, y + padTop) }
    }

    /** Label / value pairs side by side, wrapping onto new lines (the header's and the summary's detail lines). */
    private fun flowPairs(pairs: List<Pair<String, String>>, size: Float = 9.5f, spacing: Float = 18f, lineGap: Float = 3f): Block {
        val p = paint(size)
        val items = pairs.map { (k, v) ->
            val text = pair(k, v)
            val w = minOf(Layout.getDesiredWidth(text, p) + 1f, CONTENT_W)
            layout(text, p, w)
        }
        val placed = mutableListOf<Triple<StaticLayout, Float, Float>>()
        var x = 0f
        var y = 0f
        var lineH = 0f
        items.forEach { l ->
            if (x > 0f && x + l.width > CONTENT_W) { x = 0f; y += lineH + lineGap; lineH = 0f }
            placed += Triple(l, x, y)
            x += l.width + spacing
            lineH = maxOf(lineH, l.height.toFloat())
        }
        return Block(y + lineH) { c, top -> placed.forEach { (l, px, py) -> c.drawLayout(l, ML + px, top + py) } }
    }

    private fun sectionTitle(text: String) = textBlock(text, paint(10.5f, bold = true, color = BRAND, letterSpacingPt = 0.8f), padBottom = 6f)

    // ------------------------------------------------------------------ tables

    private class Cell(val text: CharSequence, val p: TextPaint, val alignEnd: Boolean = false, val fill: Int? = null)

    private val linePaint = Paint().apply { color = LINE; strokeWidth = 0.5f; style = Paint.Style.STROKE }
    private val fillPaint = Paint().apply { style = Paint.Style.FILL }

    /** One table row with full borders; [widths] are the column widths, starting at [x]. */
    private fun rowBlock(cells: List<Cell>, widths: List<Float>, x: Float = ML, padH: Float = 6f, padV: Float = 4f): Block {
        val layouts = cells.mapIndexed { i, cell ->
            layout(cell.text, cell.p, widths[i] - padH * 2, if (cell.alignEnd) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
        }
        val h = (layouts.maxOf { it.height } + padV * 2)
        return Block(h) { c, y ->
            var cx = x
            cells.forEachIndexed { i, cell ->
                cell.fill?.let { fillPaint.color = it; c.drawRect(cx, y, cx + widths[i], y + h, fillPaint) }
                c.drawRect(cx, y, cx + widths[i], y + h, linePaint)
                c.drawLayout(layouts[i], cx + padH, y + padV)
                cx += widths[i]
            }
        }
    }

    /**
     * A label / value table row; a value longer than [MAX_ROW_LINES] printed lines becomes several rows (label on the
     * first only) so no row is ever taller than a page and nothing is dropped.
     */
    private fun labelValueRows(label: String, value: String, labelW: Float, valueP: TextPaint): List<Block> {
        val widths = listOf(labelW, CONTENT_W - labelW)
        val labelP = paint(9f, bold = true, color = MUTED)
        val full = layout(value, valueP, widths[1] - 12f)
        val chunks = if (full.lineCount <= MAX_ROW_LINES) listOf(value) else (0 until full.lineCount step MAX_ROW_LINES).map { first ->
            val last = minOf(first + MAX_ROW_LINES, full.lineCount) - 1
            value.substring(full.getLineStart(first), full.getLineEnd(last)).trimEnd('\n')
        }
        return chunks.mapIndexed { i, chunk ->
            rowBlock(listOf(Cell(if (i == 0) label else "", labelP, fill = LABEL_BG), Cell(chunk, valueP)), widths)
        }
    }

    // ------------------------------------------------------------------ pagination

    private class Pager {
        val pages = mutableListOf<MutableList<(Canvas) -> Unit>>()
        private var y = 0f
        private var top = 0f
        private val bottom = PAGE_H - MB - FOOTER_H

        init { newPage() }

        private fun newPage() {
            pages.add(mutableListOf())
            top = MT + if (pages.size > 1) CONT_HEADER_H else 0f
            y = top
        }

        /** Places [blocks] as one piece: moved whole to the next page when it does not fit, unless it is taller than a page. */
        fun together(blocks: List<Block>) {
            val h = blocks.sumOf { it.height.toDouble() }.toFloat()
            if (y > top && y + h > bottom) newPage()
            blocks.forEach { add(it) }
        }

        fun add(b: Block) {
            if (y > top && y + b.height > bottom) newPage()
            val at = y
            pages.last().add { c -> b.draw(c, at) }
            y += b.height
        }
    }

    // ------------------------------------------------------------------ sections

    private fun header(d: HouseholderReportData): List<Block> {
        val details = buildList {
            add("Congregation" to (d.congregationName?.takeIf { it.isNotBlank() } ?: NOT_RECORDED))
            add("FS Group" to (d.groupName?.takeIf { it.isNotBlank() } ?: NOT_RECORDED))
            add("Assigned Publisher" to d.assignedPublisherText)
            add("Date Generated" to formatReportDateTime(d.generatedAt))
            add("Generated By" to d.generatedBy.ifBlank { NOT_RECORDED })
            add("Report Type" to d.type.label)
            add("Export Scope" to d.scope.label)
            d.filterText?.takeIf { it.isNotBlank() }?.let { add("Filters" to it) }
            add("Sorted By" to d.sort.label)
        }
        return listOf(
            textBlock("GOPREACH", paint(10f, bold = true, color = BRAND, letterSpacingPt = 1.2f), padBottom = 2f),
            textBlock(d.title.uppercase(Locale.ROOT), paint(17f, bold = true, letterSpacingPt = 0.5f), padBottom = 2f),
            textBlock(d.type.label, paint(10.5f, bold = true, color = MUTED), padBottom = 8f),
            flowPairs(details),
            gap(10f),
        )
    }

    /** The totals of the householders in this report (never the whole database), and per publisher in an FS Group report. */
    private fun summary(d: HouseholderReportData): List<Block> {
        val widths = listOf(150f, 95f)
        val head = paint(8.5f, bold = true, color = MUTED)
        val rows = mutableListOf(
            rowBlock(listOf(Cell("Classification", head, fill = LABEL_BG), Cell("Total", head, alignEnd = true, fill = LABEL_BG)), widths),
        )
        reportStages.forEach { s ->
            rows += rowBlock(listOf(Cell(s.reportLabel(), paint(9.5f, bold = true, color = statusColor(s))), Cell(d.included[s].toString(), paint(9.5f), alignEnd = true)), widths)
        }
        rows += rowBlock(listOf(Cell("Total Householders", paint(9.5f, bold = true)), Cell(d.included.total.toString(), paint(9.5f, bold = true), alignEnd = true)), widths)
        val extra = buildList {
            add("Total Selected Records" to d.householderCount.toString())
            if (d.withVisits) add("Total Visit Records" to d.visitCount.toString()) else add("Visit Records" to "Not included")
            if (d.publishers.size > 1) add("Assigned Publishers" to d.publishers.size.toString())
        }
        return listOf(sectionTitle("HOUSEHOLDER SUMMARY")) + rows + listOf(gap(5f), flowPairs(extra), gap(10f))
    }

    /** Publisher | Searching | Return Visit | Bible Study | Total Householders (| Visit Records), with a Total row. */
    private fun publisherSummary(d: HouseholderReportData): List<Block> {
        val withVisits = d.withVisits
        val numW = if (withVisits) 66f else 76f
        val numCols = if (withVisits) 5 else 4
        val widths = listOf(CONTENT_W - numW * numCols) + List(numCols) { numW }
        val head = paint(8f, bold = true, color = MUTED)
        fun headCell(t: String, end: Boolean = true) = Cell(t, head, alignEnd = end, fill = LABEL_BG)
        val rows = mutableListOf<Block>()
        rows += rowBlock(
            listOf(headCell("Assigned Publisher", end = false), headCell("Searching"), headCell("Return Visit"), headCell("Bible Study"), headCell("Total HH")) +
                if (withVisits) listOf(headCell("Visits")) else emptyList(),
            widths,
        )
        d.publishers.forEach { s ->
            val nums = listOf(s.counts[PipelineStage.SEARCHING], s.counts[PipelineStage.RETURN_VISIT], s.counts[PipelineStage.BIBLE_STUDY], s.counts.total) +
                if (withVisits) listOf(s.visitCount) else emptyList()
            rows += rowBlock(listOf(Cell(if (d.isMine(s)) "${s.name} (My Records)" else s.name, paint(9f, bold = true))) + nums.map { Cell(it.toString(), paint(9f), alignEnd = true) }, widths)
        }
        val totals = listOf(d.included[PipelineStage.SEARCHING], d.included[PipelineStage.RETURN_VISIT], d.included[PipelineStage.BIBLE_STUDY], d.included.total) +
            if (withVisits) listOf(d.visitCount) else emptyList()
        rows += rowBlock(listOf(Cell("GRAND TOTAL", paint(9f, bold = true), fill = LABEL_BG)) + totals.map { Cell(it.toString(), paint(9f, bold = true), alignEnd = true, fill = LABEL_BG) }, widths)
        return listOf(sectionTitle("PUBLISHER SUMMARY")) + rows + gap(12f)
    }

    private fun continuationHeader(c: Canvas, d: HouseholderReportData) {
        val owner = d.groupName?.takeIf { d.groupReport && d.publishers.size > 1 && it.isNotBlank() } ?: d.assignedPublisherText
        val right = layout(owner, paint(8.5f, bold = true), CONTENT_W / 2, Layout.Alignment.ALIGN_OPPOSITE)
        val left = layout("${d.title.uppercase(Locale.ROOT)} (continued)", paint(8.5f, color = MUTED), CONTENT_W / 2)
        c.drawLayout(left, ML, MT)
        c.drawLayout(right, ML + CONTENT_W / 2, MT)
        val lineY = MT + maxOf(left.height, right.height) + 4f
        c.drawLine(ML, lineY, ML + CONTENT_W, lineY, Paint().apply { color = LINE; strokeWidth = 0.6f })
    }

    private fun footer(c: Canvas, d: HouseholderReportData, page: Int, pages: Int) {
        val l = layout("GoPreach  |  ${d.generatedBy.ifBlank { NOT_RECORDED }}  |  Page $page of $pages", paint(8f, color = MUTED), CONTENT_W, Layout.Alignment.ALIGN_CENTER)
        c.drawLayout(l, ML, PAGE_H - MB - l.height + 4f)
    }

    /** "ASSIGNED PUBLISHER: JUAN DELA CRUZ" in a violet band, with that publisher's own totals under it. */
    private fun publisherHeading(s: PublisherSection, withVisits: Boolean, mine: Boolean): Block {
        val tag = if (mine) "   ·   MY RECORDS" else ""
        val title = layout("ASSIGNED PUBLISHER: ${s.name.uppercase(Locale.ROOT)}$tag",paint(12f, bold = true, color = Color.WHITE, letterSpacingPt = 0.5f), CONTENT_W - 16f)
        val counts = buildList {
            reportStages.forEach { add("${it.reportLabel()}: ${s.counts[it]}") }
            add("Total Householders: ${s.counts.total}")
            if (withVisits) add("Visit Records: ${s.visitCount}")
        }.joinToString("   ·   ")
        val sub = layout(counts, paint(9f, bold = true, color = MUTED), CONTENT_W - 16f)
        val bandH = title.height + 10f
        return Block(10f + bandH + 4f + sub.height + 8f) { c, y ->
            val top = y + 10f
            fillPaint.color = BRAND
            c.drawRect(ML, top, ML + CONTENT_W, top + bandH, fillPaint)
            c.drawLayout(title, ML + 8f, top + 5f)
            c.drawLayout(sub, ML + 8f, top + bandH + 4f)
        }
    }

    private fun groupHeading(stage: PipelineStage, count: Int): Block {
        val l = layout("${stage.reportLabel().uppercase(Locale.ROOT)}  ($count)", paint(11f, bold = true, color = statusColor(stage), letterSpacingPt = 0.8f), CONTENT_W - 16f)
        val boxH = l.height + 8f
        return Block(6f + boxH + 8f) { c, y ->
            val top = y + 6f
            fillPaint.color = LABEL_BG
            c.drawRect(ML, top, ML + CONTENT_W, top + boxH, fillPaint)
            fillPaint.color = statusColor(stage)
            c.drawRect(ML, top, ML + 3f, top + boxH, fillPaint)
            c.drawLayout(l, ML + 8f, top + 4f)
        }
    }

    /** "01. HOUSEHOLDER: JUAN DELA CRUZ" under a thin rule. */
    private fun householderHeading(number: String, e: HouseholderReportEntry): Block {
        val l = layout("$number HOUSEHOLDER: ${reportName(e.person)}", paint(12f, bold = true), CONTENT_W)
        return Block(2f + l.height + 4f) { c, y ->
            c.drawLine(ML, y, ML + CONTENT_W, y, Paint().apply { color = LINE; strokeWidth = 0.6f })
            c.drawLayout(l, ML, y + 2f)
        }
    }

    /**
     * The householder's details as a compact two-column grid of label / value pairs; wide fields (location, remarks, ...)
     * take a full row. Once per householder — never repeated in the visits.
     */
    private fun householderDetails(e: HouseholderReportEntry): List<Block> {
        val labelW = 92f
        val colW = (CONTENT_W - 2f) / 2f
        val labelP = paint(9f, bold = true, color = MUTED)
        fun valueLayout(f: ReportField, width: Float): StaticLayout {
            val p = when {
                f.label == "Status" -> paint(9.5f, bold = true, color = statusColor(e.person.pipelineStage))
                f.value == NOT_RECORDED || f.value == LOCATION_NOT_RECORDED || f.value == COORDINATES_NOT_RECORDED -> paint(9.5f, color = MUTED)
                else -> paint(9.5f)
            }
            return layout(f.value, p, width)
        }
        // Pair the narrow fields two to a row; a wide field gets its own row.
        val rows = mutableListOf<List<ReportField>>()
        var pending: ReportField? = null
        householderReportFields(e).forEach { f ->
            if (f.wide) {
                pending?.let { rows += listOf(it); pending = null }
                rows += listOf(f)
            } else if (pending == null) {
                pending = f
            } else {
                rows += listOf(pending!!, f); pending = null
            }
        }
        pending?.let { rows += listOf(it) }

        val out = mutableListOf<Block>()
        rows.forEach { row ->
            if (row.size == 1 && row[0].wide) {
                // A long remark is split into several blocks so it can flow over a page break.
                val f = row[0]
                val full = valueLayout(f, CONTENT_W - labelW - 2f)
                val starts = (0 until full.lineCount step MAX_ROW_LINES).toList()
                starts.forEachIndexed { i, first ->
                    val last = minOf(first + MAX_ROW_LINES, full.lineCount) - 1
                    val part = if (starts.size == 1) full else layout(
                        f.value.substring(full.getLineStart(first), full.getLineEnd(last)).trimEnd('\n'), full.paint, CONTENT_W - labelW - 2f,
                    )
                    val label = layout(if (i == 0) f.label else "", labelP, labelW - 6f)
                    out += Block(maxOf(label.height, part.height) + 2f) { c, y ->
                        c.drawLayout(label, ML + 2f, y)
                        c.drawLayout(part, ML + 2f + labelW, y)
                    }
                }
            } else {
                val cells = row.mapIndexed { i, f ->
                    Triple(layout(f.label, labelP, labelW - 6f), valueLayout(f, colW - labelW - 4f), i * colW)
                }
                out += Block(cells.maxOf { maxOf(it.first.height, it.second.height) } + 2f) { c, y ->
                    cells.forEach { (label, value, dx) ->
                        c.drawLayout(label, ML + 2f + dx, y)
                        c.drawLayout(value, ML + 2f + dx + labelW, y)
                    }
                }
            }
        }
        out += gap(4f)
        return out
    }

    private fun number(n: Int, count: Int): String = n.toString().padStart(if (count < 100) 2 else count.toString().length, '0') + "."


    // ------------------------------------------------------------------ document

    /**
     * FS GROUP (the header) → ASSIGNED PUBLISHER (a band, when the report holds several of an FS Group's publishers) →
     * status heading (when sorted by status) → numbered HOUSEHOLDER → VISIT RECORDS. Householders are numbered 1..n
     * through the whole report, and each appears exactly once.
     */
    fun write(d: HouseholderReportData, out: OutputStream) {
        if (!d.withVisits) return writeRecordTable(d, out)
        val pager = Pager()
        pager.together(header(d))
        pager.together(summary(d))
        if (d.groupReport && d.publishers.size > 1) {
            // The title stays with the column headings and the first publisher; a long table flows on to the next page.
            val table = publisherSummary(d)
            pager.together(table.take(3))
            table.drop(3).forEach { pager.add(it) }
        }
        if (d.isEmpty) {
            pager.add(textBlock("No householders are included in this report.", paint(9.5f, color = MUTED), padTop = 4f))
        } else {
            val sections = if (d.arrangedByPublisher) d.publishers else listOf(PublisherSection("", "", d.entries))
            val byStatus = d.sort == HouseholderReportSort.STATUS
            var pending = mutableListOf(sectionTitle("HOUSEHOLDER DETAILS"))
            var n = 0
            sections.forEach { section ->
                if (d.arrangedByPublisher) pending += publisherHeading(section, d.withVisits, d.isMine(section))
                var lastStage: PipelineStage? = null
                section.entries.forEach { e ->
                    n++
                    val stage = e.person.pipelineStage
                    if (byStatus && stage != lastStage) {
                        pending += groupHeading(stage, section.entries.count { it.person.pipelineStage == stage })
                        lastStage = stage
                    }
                    // Headings waiting to stay on the same page as what follows them.
                    val lead = pending + householderHeading(number(n, d.householderCount), e) + householderDetails(e)
                    pending = mutableListOf()
                    writeHouseholder(pager, d, e, lead)
                }
            }
        }

        val doc = PdfDocument()
        try {
            val total = pager.pages.size
            pager.pages.forEachIndexed { i, actions ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, i + 1).create())
                val c = page.canvas
                c.drawColor(Color.WHITE)
                if (i > 0) continuationHeader(c, d)
                actions.forEach { it(c) }
                footer(c, d, i + 1, total)
                doc.finishPage(page)
            }
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }

    /** One householder: [lead] (its headings and details), then its visit records when the report includes them. */
    private fun writeHouseholder(pager: Pager, d: HouseholderReportData, e: HouseholderReportEntry, lead: List<Block>) {
        val historyLabel = textBlock(
            "VISIT RECORDS (${e.visits.size})", paint(8.5f, bold = true, color = MUTED, letterSpacingPt = 0.8f),
            padTop = 2f, padBottom = 3f, indent = 2f,
        )
        if (e.visits.isEmpty()) {
            pager.together(lead + historyLabel + textBlock("No visit records.", paint(9.5f, color = MUTED), padBottom = 12f, indent = 2f))
            return
        }
        e.visits.forEachIndexed { i, v ->
            val heading = textBlock(visitHeading(v, e.visits.size - i), paint(10f, bold = true, color = BRAND), padTop = 2f, padBottom = 3f, indent = 2f)
            val rows = visitReportFields(v, d.names).flatMap { labelValueRows(it.label, it.value, 130f, paint(9.5f)) }
            val first = if (i == 0) lead + historyLabel else emptyList()
            val visitH = (listOf(heading) + rows).sumOf { it.height.toDouble() }
            if (visitH <= (PAGE_H - MT - MB - FOOTER_H - CONT_HEADER_H) * 0.6) {
                pager.together(first + heading + rows + gap(7f))
            } else {
                // Too long to keep on one page: the headings stay with the first rows and the rest flows on.
                pager.together(first + heading + rows.take(2))
                rows.drop(2).forEach { pager.add(it) }
                pager.add(gap(7f))
            }
        }
        pager.add(gap(8f))
    }

    // ================================================================== House Holder Record (records only)
    //
    // The "Householder Records Only" report: a short header and one compact table, the same layout the Ministry
    // Coordinates Tracker prints. A dark red band per status (or per publisher in an FS Group report) with its count, a
    // grey column header, then one line per record with alternate shading; long values end in "…". The band and the
    // column header are drawn again at the top of every page the table continues on. US Letter, half-inch margins.

    private const val LETTER_W = 612
    private const val LETTER_H = 792
    private const val REC_M = 36f
    private const val REC_W = LETTER_W - REC_M * 2
    private val REC_COLS = floatArrayOf(112f, 84f, 84f, 60f, 112f, 88f)
    private const val REC_PAD_H = 4f
    private const val REC_PAD_V = 3f
    private const val REC_SIZE = 8f

    private const val REC_BAND = 0xFF9B1C1F.toInt()
    private const val REC_HEAD = 0xFFE8ECF1.toInt()
    private const val REC_HEAD_INK = 0xFF374151.toInt()
    private const val REC_ZEBRA = 0xFFF5F7FA.toInt()
    private const val REC_RULE = 0xFFDDE2E8.toInt()
    private const val REC_INK = 0xFF1F2328.toInt()
    private const val REC_GREY = 0xFF6B7280.toInt()
    private const val REC_FAINT = 0xFF9CA3AF.toInt()
    private const val REC_SUB = 0xFFF1E4E4.toInt()

    private val recRule = Paint().apply { color = REC_RULE; strokeWidth = 0.4f }

    /** One table line: [cells] (text and paint) in the six columns, on an optional [fill]. */
    private fun recRow(cells: List<Pair<String, TextPaint>>, fill: Int? = null, padV: Float = REC_PAD_V): Block {
        val lineH = cells.maxOf { it.second.descent() - it.second.ascent() }
        val h = lineH + padV * 2
        val fitted = cells.mapIndexed { i, (text, p) ->
            TextUtils.ellipsize(text, p, REC_COLS[i] - REC_PAD_H * 2, TextUtils.TruncateAt.END).toString()
        }
        return Block(h) { c, y ->
            fill?.let { fillPaint.color = it; c.drawRect(REC_M, y, REC_M + REC_W, y + h, fillPaint) }
            var x = REC_M
            cells.forEachIndexed { i, (_, p) ->
                c.drawText(fitted[i], x + REC_PAD_H, y + padV + (lineH - (p.descent() - p.ascent())) / 2 - p.ascent(), p)
                x += REC_COLS[i]
            }
            c.drawLine(REC_M, y + h, REC_M + REC_W, y + h, recRule)
        }
    }

    private fun recHeaderRow(): Block =
        recRow(recordTableColumns.map { it to paint(REC_SIZE, bold = true, color = REC_HEAD_INK) }, fill = REC_HEAD, padV = 3.5f)

    private fun recLine(d: HouseholderReportData, e: HouseholderReportEntry, index: Int): Block {
        val never = e.lastVisitDate == null
        val remarks = recordRemarks(e)
        val coords = recordCoordinates(e.person)
        return recRow(
            listOf(
                reportName(e.person) to paint(REC_SIZE, bold = true, color = REC_INK),
                e.assignedPublisher to paint(REC_SIZE, color = REC_INK),
                recordLastVisitedBy(e, d.names) to paint(REC_SIZE, color = if (never) REC_FAINT else REC_INK),
                recordLastVisit(e) to paint(REC_SIZE, color = if (never) REC_FAINT else REC_INK),
                remarks to paint(REC_SIZE, color = if (remarks == RECORD_NONE) REC_FAINT else REC_INK),
                coords to paint(7.5f, color = if (coords == RECORD_NONE) REC_FAINT else REC_GREY),
            ),
            fill = if (index % 2 == 1) REC_ZEBRA else null,
        )
    }

    /** The dark red band: "Return Visit (12)", or "01. JUAN DELA CRUZ (12)" with MY RECORDS on the right. */
    private fun recBand(title: String, mine: Boolean): Block {
        val p = paint(9.5f, bold = true, color = Color.WHITE)
        val tagP = paint(7.5f, bold = true, color = Color.WHITE, letterSpacingPt = 0.8f)
        val tag = if (mine) "MY RECORDS" else null
        val tagW = tag?.let { tagP.measureText(it) + 8f } ?: 0f
        val text = TextUtils.ellipsize(title, p, REC_W - 12f - tagW, TextUtils.TruncateAt.END).toString()
        val h = p.descent() - p.ascent() + 7f
        return Block(h) { c, y ->
            fillPaint.color = REC_BAND
            c.drawRect(REC_M, y, REC_M + REC_W, y + h, fillPaint)
            c.drawText(text, REC_M + 6f, y + 3.5f - p.ascent(), p)
            tag?.let { c.drawText(it, REC_M + REC_W - 6f - tagP.measureText(it), y + (h - (tagP.descent() - tagP.ascent())) / 2 - tagP.ascent(), tagP) }
        }
    }

    /** A light line naming the status of the records under it (inside a publisher's band). */
    private fun recStatusRow(stage: PipelineStage, count: Int): Block {
        val p = paint(REC_SIZE, bold = true, color = REC_BAND)
        val h = p.descent() - p.ascent() + 5f
        return Block(h) { c, y ->
            fillPaint.color = REC_SUB
            c.drawRect(REC_M, y, REC_M + REC_W, y + h, fillPaint)
            c.drawText("${stage.reportLabel()} ($count)", REC_M + 6f, y + 2.5f - p.ascent(), p)
        }
    }

    private fun recNote(text: String): Block {
        val l = layout(text, paint(REC_SIZE, color = REC_GREY), REC_W - 12f)
        return Block(l.height + 8f) { c, y -> c.drawLayout(l, REC_M + 6f, y + 4f) }
    }

    /** "HOUSE HOLDER RECORD" centred, then one "Label: value" line each; the first value is bold. */
    private fun recHeader(d: HouseholderReportData): List<Block> {
        val consolidated = d.groupReport && d.publishers.size > 1
        val lines = buildList {
            add("Report Owner" to recordOwner(d))
            if (d.groupReport) {
                d.congregationName?.takeIf { it.isNotBlank() }?.let { add("Congregation" to it) }
                add("Prepared By" to d.generatedBy.ifBlank { NOT_RECORDED })
            }
            add("Report Scope" to d.scope.label)
            d.filterText?.takeIf { it.isNotBlank() }?.let { add("Applied Filters" to it) }
            add("Status Filter" to recordStatusFilter(d))
            add("Report Content" to RECORD_TABLE_CONTENT)
        }
        val title = if (consolidated) "CONSOLIDATED FIELD SERVICE GROUP HOUSEHOLDER RECORDS" else RECORD_TABLE_TITLE
        val titleL = layout(title, paint(14f, bold = true, color = REC_INK), REC_W, Layout.Alignment.ALIGN_CENTER)
        val p = paint(9.5f, color = REC_INK)
        val lineLs = lines.mapIndexed { i, (k, v) ->
            val text = SpannableStringBuilder("$k: ").apply {
                append(v, if (i == 0) StyleSpan(Typeface.BOLD) else ForegroundColorSpan(REC_INK), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            layout(text, p, REC_W)
        }
        return listOf(
            Block(titleL.height + 8f) { c, y -> c.drawLayout(titleL, REC_M, y) },
            Block(lineLs.sumOf { it.height + 1.5 }.toFloat() + 10f) { c, y ->
                var at = y
                lineLs.forEach { l -> c.drawLayout(l, REC_M, at); at += l.height + 1.5f }
            },
        )
    }

    private fun recFooter(c: Canvas, d: HouseholderReportData, page: Int, pages: Int) {
        val l = layout(
            "GoPreach  |  Generated ${formatReportDateTime(d.generatedAt)}  |  Page $page of $pages",
            paint(7.5f, color = REC_GREY), REC_W, Layout.Alignment.ALIGN_CENTER,
        )
        c.drawLayout(l, REC_M, LETTER_H - REC_M - l.height + 4f)
    }

    /** A band of the table: its title, whether it is the officer's own, and its records (status sub-groups when given). */
    private class RecBand(val title: String, val mine: Boolean, val groups: List<Pair<PipelineStage?, List<HouseholderReportEntry>>>)

    private fun recBands(d: HouseholderReportData): List<RecBand> {
        val byStatus = d.sort == HouseholderReportSort.STATUS
        fun split(list: List<HouseholderReportEntry>): List<Pair<PipelineStage?, List<HouseholderReportEntry>>> =
            if (!byStatus) listOf(null to list)
            else reportStages.mapNotNull { s -> list.filter { it.person.pipelineStage == s }.takeIf { it.isNotEmpty() }?.let { s to it } }
        return when {
            d.arrangedByPublisher -> d.publishers.mapIndexed { i, s ->
                RecBand("${number(i + 1, d.publishers.size)} ${s.name.uppercase(Locale.ROOT)} (${s.entries.size})", d.isMine(s), split(s.entries))
            }
            byStatus -> d.statuses.map { s ->
                val list = d.entries.filter { it.person.pipelineStage == s }
                RecBand("${s.reportLabel()} (${list.size})", false, listOf(null to list))
            }
            else -> listOf(RecBand("House Holder Records (${d.entries.size})", false, listOf(null to d.entries)))
        }
    }

    /** The "Householder Records Only" PDF: the House Holder Record table. */
    fun writeRecordTable(d: HouseholderReportData, out: OutputStream) {
        val pages = mutableListOf<MutableList<(Canvas) -> Unit>>()
        val top = REC_M
        val bottom = LETTER_H - REC_M - FOOTER_H
        var y = top
        // The band and column header of the table being drawn, repeated at the top of a new page.
        var heading: List<Block> = emptyList()
        fun place(b: Block) { val at = y; pages.last().add { c -> b.draw(c, at) }; y += b.height }
        fun newPage() { pages.add(mutableListOf()); y = top; heading.forEach { place(it) } }
        fun add(b: Block, keepWith: Float = 0f) { if (y > top && y + b.height + keepWith > bottom) newPage(); place(b) }

        newPage()
        recHeader(d).forEach { add(it) }
        if (d.isEmpty) add(recNote("No householders are included in this report."))
        val rowH = recHeaderRow().height
        recBands(d).forEach { band ->
            val bandBlock = recBand(band.title, band.mine)
            val head = recHeaderRow()
            heading = emptyList()
            // The band and column header stay with the first line.
            add(bandBlock, keepWith = head.height + rowH * 2)
            place(head)
            heading = listOf(bandBlock, head)
            val empty = band.groups.all { it.second.isEmpty() }
            band.groups.forEach { (stage, list) ->
                if (stage != null) add(recStatusRow(stage, list.size), keepWith = rowH)
                list.forEachIndexed { i, e -> add(recLine(d, e, i)) }
            }
            if (empty) add(recNote("No householder records."))
            heading = emptyList()
            if (y + 10f <= bottom) y += 10f
        }

        val doc = PdfDocument()
        try {
            pages.forEachIndexed { i, actions ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(LETTER_W, LETTER_H, i + 1).create())
                val c = page.canvas
                c.drawColor(Color.WHITE)
                actions.forEach { it(c) }
                recFooter(c, d, i + 1, pages.size)
                doc.finishPage(page)
            }
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }
}
