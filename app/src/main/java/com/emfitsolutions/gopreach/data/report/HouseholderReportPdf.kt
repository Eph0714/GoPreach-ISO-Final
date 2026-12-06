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

    // ================================================================== House Holder Records (records only)
    //
    // The reference template "HOUSE HOLDER RECOR1.docx", turned to landscape: US Letter, half-inch margins, a narrow
    // sans-serif (Android's sans-serif-condensed, the Ministry Coordinates Tracker bundles the same Roboto Condensed) at
    // 10 pt in black; the centred bold title, the Date / Assigned Publisher / Field Service Group / Province /
    // Municipality / Barangay lines, a plain grid (NO. | NAME | STATUS | GENDER | LAST VISIT | ELAPSE DAYS | VISITED BY |
    // COORDINATES | REMARKS) and the House holder Summary. The rules are in HouseholderRecordFormat.kt.
    //
    // A publisher's line, the column header and the first record stay together; when a table continues on a new page
    // the column header is drawn again at the top. Rows never split; long values wrap inside their cell. A record's
    // coordinates are a Google Maps link (added by PdfLinks, as PdfDocument cannot make links).

    private const val LETTER_W = HHR_PAGE_W
    private const val LETTER_H = HHR_PAGE_H
    private const val HHR_M = 36f
    private const val HHR_W = LETTER_W - HHR_M * 2

    /** The colour of a Google Maps link (dark enough to print as near-black). */
    private const val HHR_LINK = 0xFF0B57D0.toInt()
    private const val HHR_PAD_H = 5.4f
    private const val HHR_PAD_V = 0.8f
    private const val HHR_LINE_H = 11.5f
    private const val HHR_FOOTER_H = 14f

    private fun hhrPaint(bold: Boolean = false, size: Float = HHR_FONT_SIZE, color: Int = Color.BLACK) =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            typeface = Typeface.create("sans-serif-condensed", if (bold) Typeface.BOLD else Typeface.NORMAL)
            this.color = color
        }

    private val hhrGrid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = 0.5f; style = Paint.Style.STROKE }

    private fun hhrLayout(text: String, p: TextPaint, width: Float, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, p, width.toInt().coerceAtLeast(1))
            .setAlignment(align)
            .setIncludePad(false)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .build()

    /** One template line of text (at least a 10 pt Word line high). */
    private fun hhrText(text: String, bold: Boolean = false, centre: Boolean = false): Block {
        val l = hhrLayout(text, hhrPaint(bold), HHR_W, if (centre) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
        return Block(maxOf(HHR_LINE_H, l.height.toFloat())) { c, y -> c.drawLayout(l, HHR_M, y) }
    }

    /**
     * One grid row: each cell wraps inside its column; the row is as tall as its tallest cell. With a [link], the
     * COORDINATES cell is drawn in the link colour and its area is passed to [onLink] when the row is drawn.
     */
    private fun hhrRow(cells: List<String>, bold: Boolean = false, link: String? = null, onLink: (Float, Float, Float, Float, String) -> Unit = { _, _, _, _, _ -> }): Block {
        val widths = hhrColumnPoints
        val p = hhrPaint(bold)
        val linkPaint = hhrPaint(bold, color = HHR_LINK)
        val layouts = cells.mapIndexed { i, t -> hhrLayout(t, if (link != null && i == HHR_COORDINATES_COLUMN) linkPaint else p, widths[i] - HHR_PAD_H * 2) }
        val h = layouts.maxOf { it.height }.toFloat() + HHR_PAD_V * 2
        return Block(h) { c, y ->
            var x = HHR_M
            layouts.forEachIndexed { i, l ->
                c.drawRect(x, y, x + widths[i], y + h, hhrGrid)
                c.drawLayout(l, x + HHR_PAD_H, y + HHR_PAD_V)
                if (link != null && i == HHR_COORDINATES_COLUMN) onLink(x, y, x + widths[i], y + h, link)
                x += widths[i]
            }
        }
    }

    private fun hhrHeaderRow(): Block = hhrRow(hhrColumns, bold = true)

    /** The "House Holder Records" PDF (Householder Records Only). */
    fun writeRecordTable(d: HouseholderReportData, out: OutputStream) = writeRecordTable(householderRecordsOf(d), out)

    fun writeRecordTable(r: HhrReport, out: OutputStream) {
        val pages = mutableListOf<MutableList<(Canvas) -> Unit>>()
        // The Google Maps links, collected as the pages are drawn (the page being drawn is [drawing]).
        val links = mutableListOf<PdfLink>()
        var drawing = 0
        val onLink = { l: Float, t: Float, rt: Float, b: Float, url: String -> links += PdfLink(drawing, l, t, rt, b, url) }
        val top = HHR_M
        val bottom = LETTER_H - HHR_M - HHR_FOOTER_H
        var y = top
        // The column header of the table being drawn, repeated at the top of a new page.
        var running: Block? = null
        fun place(b: Block) { val at = y; pages.last().add { c -> b.draw(c, at) }; y += b.height }
        fun newPage() { pages.add(mutableListOf()); y = top; running?.let { place(it) } }
        fun add(b: Block, keepWith: Float = 0f) { if (y > top && y + b.height + keepWith > bottom) newPage(); place(b) }
        /** Starts a new page unless [blocks] fit together on this one. */
        fun together(blocks: List<Block>) {
            if (y > top && y + blocks.sumOf { it.height.toDouble() }.toFloat() > bottom) newPage()
            blocks.forEach { place(it) }
        }

        newPage()
        add(hhrText(HHR_TITLE, bold = true, centre = true))
        add(gap(HHR_LINE_H))
        r.headerLines().forEach { (k, v) -> add(hhrText("$k: $v")) }
        add(gap(HHR_LINE_H))
        if (r.people.isEmpty() && (!r.consolidated || r.blocks.isEmpty())) {
            add(hhrText("No householders are included in this report."))
        } else {
            r.blocks.forEachIndexed { bi, b ->
                if (bi > 0) add(gap(HHR_LINE_H))
                val rows = b.entries.mapIndexed { i, e -> hhrRow(hhrCells(i + 1, e, r.names, r.date), link = hhrMapsUrl(e), onLink = onLink) }
                val lead = mutableListOf<Block>().apply {
                    if (r.consolidated) this.add(hhrText("Assigned Publisher: ${b.publisher}"))
                    if (rows.isEmpty()) this.add(hhrText("No householder records.")) else { this.add(hhrHeaderRow()); this.add(rows.first()) }
                }
                together(lead)
                running = hhrHeaderRow()
                rows.drop(1).forEach { add(it) }
                running = null
            }
        }
        add(gap(HHR_LINE_H))
        together(listOf(hhrText(HHR_SUMMARY_TITLE, bold = true)) + hhrSummaryLines(r.people).map { hhrText(it) })

        val doc = PdfDocument()
        try {
            pages.forEachIndexed { i, actions ->
                drawing = i
                val page = doc.startPage(PdfDocument.PageInfo.Builder(LETTER_W, LETTER_H, i + 1).create())
                val c = page.canvas
                c.drawColor(Color.WHITE)
                actions.forEach { it(c) }
                if (pages.size > 1) {
                    val l = hhrLayout("Page ${i + 1} of ${pages.size}", hhrPaint(size = 8f, color = 0xFF616161.toInt()), HHR_W, Layout.Alignment.ALIGN_OPPOSITE)
                    c.drawLayout(l, HHR_M, LETTER_H - HHR_M - l.height + 4f)
                }
                doc.finishPage(page)
            }
            val bytes = java.io.ByteArrayOutputStream().also { doc.writeTo(it) }.toByteArray()
            out.write(PdfLinks.add(bytes, links))
        } finally {
            doc.close()
        }
    }
}
