package com.emfitsolutions.gopreach.data.report

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.emfitsolutions.gopreach.data.model.PipelineStage
import java.io.OutputStream

/**
 * The House Holder Records PDFs, drawn with Android's own [PdfDocument], so they need no extra library and open in any
 * PDF reader. Both follow the user's reference templates and match the Ministry Coordinates Tracker's reports:
 *  - Householder Records Only: the House Holder Records table (landscape Letter), [writeRecordTable];
 *  - with Visit Records: the House Holder Record with Visit History (portrait Letter), [writeVisitHistory].
 */
object HouseholderReportPdf {

    /** The status colours the Ministry lists use (the Householder Records screens show them too). */
    fun statusColor(stage: PipelineStage): Int = when (stage) {
        PipelineStage.SEARCHING -> 0xFFA86400.toInt()
        PipelineStage.RETURN_VISIT -> 0xFF2E7D32.toInt()
        PipelineStage.BIBLE_STUDY -> 0xFF1565C0.toInt()
        PipelineStage.UNASSIGNED_HH -> 0xFFE65100.toInt()
    }

    /** One piece of the page flow: [height] points tall, drawn with its top at the given y. */
    private class Block(val height: Float, val draw: (Canvas, Float) -> Unit)

    private fun gap(h: Float) = Block(h) { _, _ -> }

    private fun Canvas.drawLayout(l: Layout, x: Float, y: Float) { save(); translate(x, y); l.draw(this); restore() }

    /** The report of [d]: with its visits, the House Holder Record with Visit History; otherwise the records table. */
    fun write(d: HouseholderReportData, out: OutputStream) =
        if (d.withVisits) writeVisitHistory(visitHistoryOf(d), out) else writeRecordTable(d, out)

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

    // ================================================================== House Holder Record with Visit History
    //
    // Exactly the reference "HOUSE HOLDER RECORD WITH VISIT HISTORYnow.docx": US Letter portrait, half-inch margins, a
    // narrow sans-serif at 12 pt in black, single spacing. The centred bold title; Date / Assigned Publisher / Status /
    // Congregation Role / Field Service Group / Province / Municipality / Barangay; then each householder numbered (the
    // number in the margin), with Name, its details, "Visit History" and a plain grid of centred cells (Date | Time |
    // Visit Status | Remarks/ Topic | Visited By), the visit count, how long ago it was last visited and a line of dashes;
    // a householder without visits gets "-----No Visit history-----" instead; the right-aligned SUMMARY at the end. The
    // rules are in VisitHistoryFormat.kt (the Ministry Coordinates Tracker has the same).
    //
    // A householder's name, details, Visit History, the column header and the first visit stay together; when a table
    // continues on a new page its column header is drawn again at the top. Rows never split. A record's coordinates are a
    // Google Maps link (added by PdfLinks).

    /** One 12 pt Word line, single spacing. */
    private const val HV_LINE_H = 13.8f
    private const val HV_M = 36f
    private const val HV_W = HV_PAGE_W - HV_M * 2

    private fun hvPaint(bold: Boolean = false, size: Float = HV_FONT_SIZE, color: Int = Color.BLACK) = hhrPaint(bold, size, color)

    /** One line of text (at least a 12 pt Word line high), starting [indent] points in. */
    private fun hvText(
        text: String,
        bold: Boolean = false,
        align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
        indent: Float = 0f,
        size: Float = HV_FONT_SIZE,
    ): Block {
        val l = hhrLayout(text, hvPaint(bold, size), HV_W - indent, align)
        return Block(maxOf(HV_LINE_H, l.height.toFloat())) { c, y -> c.drawLayout(l, HV_M + indent, y) }
    }

    /** "Label: value" with the value a Google Maps link (its area is passed to [onLink] when drawn). */
    private fun hvLinkPair(label: String, value: String, url: String, indent: Float, onLink: (Float, Float, Float, Float, String) -> Unit): Block {
        val head = "$label: "
        val p = hvPaint()
        val headW = Layout.getDesiredWidth(head, p)
        val linkP = hvPaint(color = HHR_LINK)
        val l = hhrLayout(value, linkP, HV_W - indent - headW)
        val h = maxOf(HV_LINE_H, l.height.toFloat())
        val headL = hhrLayout(head, p, headW + 1f)
        val valueW = minOf(Layout.getDesiredWidth(value, linkP) + 1f, l.width.toFloat())
        return Block(h) { c, y ->
            c.drawLayout(headL, HV_M + indent, y)
            c.drawLayout(l, HV_M + indent + headW, y)
            onLink(HV_M + indent + headW, y, HV_M + indent + headW + valueW, y + l.height, url)
        }
    }

    /** "1." hanging in the margin, then "Name: …" in bold. */
    private fun hvNameLine(number: Int, name: String): Block {
        val n = hhrLayout("$number.", hvPaint(), HV_INDENT - HV_NUMBER_INDENT)
        val l = hhrLayout("Name: $name", hvPaint(bold = true), HV_W - HV_INDENT)
        return Block(maxOf(HV_LINE_H, l.height.toFloat())) { c, y ->
            c.drawLayout(n, HV_M + HV_NUMBER_INDENT, y)
            c.drawLayout(l, HV_M + HV_INDENT, y)
        }
    }

    /** One grid row of the visit table (every cell centred), 137 twips in. */
    private fun hvRow(cells: List<String>): Block {
        val widths = hvColumnPoints
        val p = hvPaint()
        val layouts = cells.mapIndexed { i, t -> hhrLayout(t, p, widths[i] - HHR_PAD_H * 2, Layout.Alignment.ALIGN_CENTER) }
        val h = layouts.maxOf { it.height }.toFloat() + HHR_PAD_V * 2
        return Block(h) { c, y ->
            var x = HV_M + HV_TABLE_INDENT
            layouts.forEachIndexed { i, l ->
                c.drawRect(x, y, x + widths[i], y + h, hhrGrid)
                c.drawLayout(l, x + HHR_PAD_H, y + HHR_PAD_V)
                x += widths[i]
            }
        }
    }

    /** The "House Holder Record with Visit History" PDF (Householder Records with Visit Records). */
    fun writeVisitHistory(r: HvReport, out: OutputStream) {
        val pages = mutableListOf<MutableList<(Canvas) -> Unit>>()
        val links = mutableListOf<PdfLink>()
        var drawing = 0
        val onLink = { l: Float, t: Float, rt: Float, b: Float, url: String -> links += PdfLink(drawing, l, t, rt, b, url) }
        val top = HV_M
        val bottom = HV_PAGE_H - HV_M - HHR_FOOTER_H
        var y = top
        // The column header of the visit table being drawn, repeated at the top of a new page.
        var running: Block? = null
        fun place(b: Block) { val at = y; pages.last().add { c -> b.draw(c, at) }; y += b.height }
        fun newPage() { pages.add(mutableListOf()); y = top; running?.let { place(it) } }
        fun add(b: Block) { if (y > top && y + b.height > bottom) newPage(); place(b) }
        fun together(blocks: List<Block>) {
            if (y > top && y + blocks.sumOf { it.height.toDouble() }.toFloat() > bottom) newPage()
            blocks.forEach { place(it) }
        }
        val blank = gap(HV_LINE_H)
        val lineW = HV_W - HV_INDENT
        val dashW = hvPaint().measureText("-")
        val dashes = hvDashLine(lineW, dashW)
        val noVisits = hvNoVisitsLine(lineW, dashW, hvPaint().measureText(HV_NO_VISITS))

        fun householder(e: HvEntry, number: Int) {
            val rows = e.rows(r.names).map { hvRow(it) }
            val lead = mutableListOf(hvNameLine(number, reportName(e.person)))
            e.details.forEach { (k, v) ->
                val url = if (k == "Coordinates") e.mapsUrl else null
                lead += if (url != null) hvLinkPair(k, v, url, HV_INDENT, onLink) else hvText("$k: $v", indent = HV_INDENT)
            }
            lead += blank
            if (rows.isEmpty()) {
                lead += hvText(noVisits, indent = HV_INDENT)
                together(lead)
                return
            }
            lead += blank
            lead += hvText(HV_HISTORY_TITLE, bold = true, indent = HV_INDENT)
            lead += hvRow(hvColumns)
            lead += rows.first()
            together(lead)
            running = hvRow(hvColumns)
            rows.drop(1).forEach { add(it) }
            running = null
            together(listOf(
                hvText(e.visitCountLine, indent = HV_INDENT),
                hvText(e.lastVisitedLine(r.date), indent = HV_INDENT),
                hvText(dashes, indent = HV_INDENT),
            ))
        }

        newPage()
        add(hvText(HV_TITLE, bold = true, align = Layout.Alignment.ALIGN_CENTER, size = HV_TITLE_SIZE))
        r.headerLines().forEach { (k, v) -> add(hvText("$k: $v", bold = k == "Assigned Publisher")) }
        repeat(HV_BLANK_LINES_AFTER_HEADER) { add(blank) }
        if (r.entries.isEmpty() && (!r.consolidated || r.blocks.isEmpty())) {
            add(hvText("No householders are included in this report."))
        } else {
            r.blocks.forEachIndexed { bi, b ->
                if (bi > 0) { add(blank); add(blank) }
                if (r.consolidated) together(b.publisherLines.map { (k, v) -> hvText("$k: $v", bold = k == "Assigned Publisher") } + blank)
                if (b.entries.isEmpty()) add(hvText("No householder records.", indent = HV_INDENT))
                b.entries.forEachIndexed { i, e ->
                    if (i > 0) add(blank)
                    householder(e, i + 1)
                }
            }
        }
        add(blank)
        add(blank)
        val right = Layout.Alignment.ALIGN_OPPOSITE
        together(listOf(hvText(HV_SUMMARY_TITLE, bold = true, align = right)) + hvSummaryLines(r.people).map { hvText(it, align = right) })

        val doc = PdfDocument()
        try {
            pages.forEachIndexed { i, actions ->
                drawing = i
                val page = doc.startPage(PdfDocument.PageInfo.Builder(HV_PAGE_W, HV_PAGE_H, i + 1).create())
                val c = page.canvas
                c.drawColor(Color.WHITE)
                actions.forEach { it(c) }
                if (pages.size > 1) {
                    val l = hhrLayout("Page ${i + 1} of ${pages.size}", hhrPaint(size = 8f, color = 0xFF616161.toInt()), HV_W, Layout.Alignment.ALIGN_OPPOSITE)
                    c.drawLayout(l, HV_M, HV_PAGE_H - HV_M - l.height + 4f)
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
