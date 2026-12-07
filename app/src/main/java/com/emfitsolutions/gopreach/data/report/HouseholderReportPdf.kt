package com.emfitsolutions.gopreach.data.report

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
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

    // ================================================================== Householder Records with Complete Visit History
    //
    // The layout of VisitHistoryFormat.kt (the Ministry Coordinates Tracker draws the same): US Letter portrait,
    // half-inch margins, a narrow sans-serif, 10 pt text and a 9 pt table. The centred bold title with a rule under it;
    // the header in two columns; a grey heading box per publisher (when there are several); each householder numbered,
    // their details in two columns, "Visit History" and the visit table (oldest first); a dashed line between
    // householders; the SUMMARY box at the end, on the right; on every page the footer and "Page X of Y".
    //
    // A householder's name, details, Visit History, the table header and the first visit stay together; when a table
    // continues on a new page its header row is drawn again at the top. Rows never split; a long remark wraps, and a very
    // long one continues on the rows under it. A record's coordinates are a Google Maps link (added by PdfLinks).

    private const val HV_GREY = 0xFF5F5F5F.toInt()
    private const val HV_FILL = 0xFFE8E8E8.toInt()
    private const val HV_CELL_PAD_H = 3f
    private const val HV_CELL_PAD_V = 1.5f
    private const val HV_FOOTER_H = 16f

    private fun hvPaint(bold: Boolean = false, size: Float = HV_BODY_SIZE, color: Int = Color.BLACK) = hhrPaint(bold, size, color)

    private fun hvLayout(text: CharSequence, p: TextPaint, width: Float, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, p, width.toInt().coerceAtLeast(1))
            .setAlignment(align)
            .setIncludePad(false)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .build()

    private val hvFill = Paint().apply { color = HV_FILL; style = Paint.Style.FILL }
    private val hvRule = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = 0.8f; style = Paint.Style.STROKE }
    private val hvThin = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF808080.toInt(); strokeWidth = 0.4f; style = Paint.Style.STROKE }
    private val hvDash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF808080.toInt(); strokeWidth = 0.6f; style = Paint.Style.STROKE; pathEffect = DashPathEffect(floatArrayOf(3f, 2f), 0f)
    }

    /** Text across the page from [indent] (wrapping), [after] points below it. */
    private fun hvText(
        text: CharSequence,
        bold: Boolean = false,
        size: Float = HV_BODY_SIZE,
        color: Int = Color.BLACK,
        align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
        indent: Float = 0f,
        after: Float = 0f,
    ): Block {
        val l = hvLayout(text, hvPaint(bold, size, color), HV_CONTENT_W - indent, align)
        return Block(l.height + after) { c, y -> c.drawLayout(l, HV_MARGIN + indent, y) }
    }

    /** "Label: value" with the label bold, [width] points wide at [x]; a [HvDetail.link] value is a Google Maps link. */
    private fun hvDetail(d: HvDetail, width: Float, size: Float, onLink: (Float, Float, Float, Float, String) -> Unit): Pair<Float, (Canvas, Float, Float) -> Unit> {
        val head = "${d.label}: "
        if (d.link == null) {
            val s = SpannableStringBuilder(head + d.value).apply { setSpan(StyleSpan(Typeface.BOLD), 0, head.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
            val p = hvPaint(size = size)
            val l = hvLayout(s, p, width)
            return l.height.toFloat() to { c, x, y -> c.drawLayout(l, x, y) }
        }
        val hp = hvPaint(bold = true, size = size)
        val headW = Layout.getDesiredWidth(head, hp)
        val headL = hvLayout(head, hp, headW + 1f)
        val lp = hvPaint(size = size, color = HHR_LINK)
        val l = hvLayout(d.value, lp, width - headW)
        val valueW = minOf(Layout.getDesiredWidth(d.value, lp) + 1f, l.width.toFloat())
        return maxOf(headL.height, l.height).toFloat() to { c, x, y ->
            c.drawLayout(headL, x, y)
            c.drawLayout(l, x + headW, y)
            onLink(x + headW, y, x + headW + valueW, y + l.height, d.link)
        }
    }

    /** "Label: value" pairs in two columns, [indent] points in; a wide one takes the whole line. One block per line. */
    private fun hvGrid(items: List<HvDetail>, indent: Float, onLink: (Float, Float, Float, Float, String) -> Unit, size: Float = HV_BODY_SIZE): List<Block> {
        val out = mutableListOf<Block>()
        val full = HV_CONTENT_W - indent
        val half = (full - 10f) / 2
        fun pair(a: HvDetail, b: HvDetail?) {
            val (ha, da) = hvDetail(a, half, size, onLink)
            val (hb, db) = b?.let { hvDetail(it, half, size, onLink) } ?: (0f to { _: Canvas, _: Float, _: Float -> })
            out += Block(maxOf(ha, hb) + 1.5f) { c, y -> da(c, HV_MARGIN + indent, y); db(c, HV_MARGIN + indent + half + 10f, y) }
        }
        var waiting: HvDetail? = null
        for (d in items) {
            when {
                d.wide -> {
                    waiting?.let { pair(it, null) }
                    waiting = null
                    val (h, draw) = hvDetail(d, full, size, onLink)
                    out += Block(h + 1.5f) { c, y -> draw(c, HV_MARGIN + indent, y) }
                }
                waiting == null -> waiting = d
                else -> { pair(waiting!!, d); waiting = null }
            }
        }
        waiting?.let { pair(it, null) }
        return out
    }

    /** One row of the visit table (the header row bold, centred and shaded). */
    private fun hvTableRow(cells: List<String>, widths: List<Float>, header: Boolean = false): Block {
        val p = hvPaint(bold = header, size = HV_TABLE_SIZE)
        val layouts = cells.mapIndexed { i, t ->
            val align = if (header || i in hvCentredColumns) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL
            hvLayout(t, p, widths[i] - HV_CELL_PAD_H * 2, align)
        }
        val h = layouts.maxOf { it.height }.toFloat() + HV_CELL_PAD_V * 2
        return Block(h) { c, y ->
            var x = HV_MARGIN + HV_INDENT
            layouts.forEachIndexed { i, l ->
                if (header) c.drawRect(x, y, x + widths[i], y + h, hvFill)
                c.drawRect(x, y, x + widths[i], y + h, hhrGrid)
                c.drawLayout(l, x + HV_CELL_PAD_H, y + HV_CELL_PAD_V)
                x += widths[i]
            }
        }
    }

    /** The "Householder Records with Complete Visit History" PDF (Householder Records with Visit Records). */
    fun writeVisitHistory(r: HvReport, out: OutputStream) {
        val pages = mutableListOf<MutableList<(Canvas) -> Unit>>()
        val links = mutableListOf<PdfLink>()
        var drawing = 0
        val onLink = { l: Float, t: Float, rt: Float, b: Float, url: String -> links += PdfLink(drawing, l, t, rt, b, url) }
        val top = HV_MARGIN
        val bottom = HV_PAGE_H - HV_MARGIN - HV_FOOTER_H
        var y = top
        // The header row of the visit table being drawn, repeated at the top of a new page.
        var running: Block? = null
        fun place(b: Block) { val at = y; pages.last().add { c -> b.draw(c, at) }; y += b.height }
        fun newPage() { pages.add(mutableListOf()); y = top; running?.let { place(it) } }
        fun add(b: Block) { if (y > top && y + b.height > bottom) newPage(); place(b) }
        fun together(blocks: List<Block>) {
            if (y > top && y + blocks.sumOf { it.height.toDouble() }.toFloat() > bottom) newPage()
            blocks.forEach { add(it) }
        }
        val timeSpent = r.timeSpent
        val widths = hvColumnWidths(HV_CONTENT_W - HV_INDENT, timeSpent)
        val header = hvHeader(timeSpent)

        fun householder(e: HvEntry, number: Int, last: Boolean) {
            val rows = e.rows(r.names, timeSpent).map { hvTableRow(it, widths) }
            val details = e.details(r.date)
            // A very long note or remark is written after the other details, a piece at a time, so it runs onto the next page.
            val long = details.filter { it.wide && it.link == null && it.value.length > HV_CHUNK_CHARS }
            val nameP = hvPaint(bold = true, size = HV_NAME_SIZE)
            val numL = hvLayout("$number.", nameP, HV_INDENT)
            val nameL = hvLayout("Name: ${e.name}", nameP, HV_CONTENT_W - HV_INDENT)
            val head = mutableListOf(Block(nameL.height + 2f) { c, at -> c.drawLayout(numL, HV_MARGIN, at); c.drawLayout(nameL, HV_MARGIN + HV_INDENT, at) })
            head += hvGrid(details - long.toSet(), HV_INDENT, onLink)
            val lead = mutableListOf<Block>()
            if (long.isEmpty()) lead += head else {
                together(head)
                long.forEach { d ->
                    hvChunks(d.value).forEachIndexed { i, piece ->
                        if (i == 0) hvGrid(listOf(HvDetail(d.label, piece, wide = true)), HV_INDENT, onLink).forEach { add(it) }
                        else add(hvText(piece, indent = HV_INDENT, after = 1.5f))
                    }
                }
            }
            lead += gap(4f)
            if (rows.isEmpty()) {
                lead += hvText("-----------------------$HV_NO_VISITS-----------------------", color = HV_GREY, align = Layout.Alignment.ALIGN_CENTER, indent = HV_INDENT)
                together(lead)
            } else {
                lead += hvText(HV_HISTORY_TITLE, bold = true, indent = HV_INDENT, after = 2f)
                lead += hvTableRow(header, widths, header = true)
                lead += rows.first()
                together(lead)
                running = hvTableRow(header, widths, header = true)
                rows.drop(1).forEach { add(it) }
                running = null
            }
            if (!last) {
                add(Block(10f) { c, at -> c.drawLine(HV_MARGIN + HV_INDENT, at + 5f, HV_MARGIN + HV_CONTENT_W, at + 5f, hvDash) })
            } else {
                add(gap(8f))
            }
        }

        newPage()
        val titleL = hvLayout(HV_TITLE, hvPaint(bold = true, size = HV_TITLE_SIZE), HV_CONTENT_W, Layout.Alignment.ALIGN_CENTER)
        add(Block(titleL.height + 8f) { c, at ->
            c.drawLayout(titleL, HV_MARGIN, at)
            c.drawLine(HV_MARGIN, at + titleL.height + 3f, HV_MARGIN + HV_CONTENT_W, at + titleL.height + 3f, hvRule)
        })
        hvGrid(r.headerLines(), 0f, onLink).forEach { add(it) }
        r.note?.let { add(hvText(it, size = 8f, color = HV_GREY)) }
        add(gap(8f))
        if (r.householderCount == 0 && r.sections.all { it.heading == null }) add(hvText("No householders are included in this report."))
        r.sections.forEach { s ->
            if (s.heading != null) {
                val visits = s.entries.sumOf { it.visits.size }
                val lineText = (s.lines.map { (k, v) -> "$k: $v" } + listOf("Householders: ${s.entries.size}", "Visit History Entries: $visits")).joinToString("    ")
                val hL = hvLayout(s.heading, hvPaint(bold = true, size = HV_SECTION_SIZE), HV_CONTENT_W - 12f)
                val lL = hvLayout(lineText, hvPaint(size = HV_TABLE_SIZE), HV_CONTENT_W - 12f)
                val h = hL.height + lL.height + 6f
                // The heading stays with the first householder's name.
                if (y > top && y + h + 12f + 60f > bottom) newPage()
                add(Block(h + 12f) { c, at ->
                    c.drawRect(HV_MARGIN, at + 6f, HV_MARGIN + HV_CONTENT_W, at + 6f + h, hvFill)
                    c.drawLayout(hL, HV_MARGIN + 6f, at + 9f)
                    c.drawLayout(lL, HV_MARGIN + 6f, at + 9f + hL.height)
                })
            }
            if (s.entries.isEmpty()) add(hvText(HV_NO_RECORDS, indent = HV_INDENT, after = 6f))
            s.entries.forEachIndexed { i, e -> householder(e, i + 1, last = i == s.entries.size - 1) }
        }

        // SUMMARY: a box on the right.
        val boxW = 230f
        val left = HV_MARGIN + HV_CONTENT_W - boxW
        val sumRows = r.summaryLines.map { (k, v) ->
            val bold = k.startsWith("Total")
            val kl = hvLayout(k, hvPaint(bold = bold), boxW - 70f)
            val vl = hvLayout(v, hvPaint(bold = bold), 60f, Layout.Alignment.ALIGN_CENTER)
            Block(maxOf(kl.height, vl.height) + 3f) { c, at ->
                c.drawRect(left, at, left + boxW, at + maxOf(kl.height, vl.height) + 3f, hhrGrid)
                c.drawLine(left + boxW - 64f, at, left + boxW - 64f, at + maxOf(kl.height, vl.height) + 3f, hhrGrid)
                c.drawLayout(kl, left + 4f, at + 1.5f)
                c.drawLayout(vl, left + boxW - 62f, at + 1.5f)
            }
        }
        val sumTitle = hvLayout("$HV_SUMMARY_TITLE:", hvPaint(bold = true), boxW - 8f)
        val titleRow = Block(sumTitle.height + 3f) { c, at ->
            c.drawRect(left, at, left + boxW, at + sumTitle.height + 3f, hvFill)
            c.drawRect(left, at, left + boxW, at + sumTitle.height + 3f, hhrGrid)
            c.drawLayout(sumTitle, left + 4f, at + 1.5f)
        }
        add(gap(6f))
        together(listOf(titleRow) + sumRows)

        val doc = PdfDocument()
        try {
            val footer = r.footer()
            pages.forEachIndexed { i, actions ->
                drawing = i
                val page = doc.startPage(PdfDocument.PageInfo.Builder(HV_PAGE_W, HV_PAGE_H, i + 1).create())
                val c = page.canvas
                c.drawColor(Color.WHITE)
                actions.forEach { it(c) }
                val fy = HV_PAGE_H - HV_MARGIN - HV_FOOTER_H + 6f
                c.drawLine(HV_MARGIN, fy, HV_MARGIN + HV_CONTENT_W, fy, hvThin)
                val fp = hvPaint(size = HV_FOOTER_SIZE, color = HV_GREY)
                val pageL = hvLayout("Page ${i + 1} of ${pages.size}", fp, 80f, Layout.Alignment.ALIGN_OPPOSITE)
                val leftL = hvLayout(footer, fp, HV_CONTENT_W - 90f)
                c.drawLayout(leftL, HV_MARGIN, fy + 2f)
                c.drawLayout(pageL, HV_MARGIN + HV_CONTENT_W - 80f, fy + 2f)
                doc.finishPage(page)
            }
            val bytes = java.io.ByteArrayOutputStream().also { doc.writeTo(it) }.toByteArray()
            out.write(PdfLinks.add(bytes, links))
        } finally {
            doc.close()
        }
    }
}
