package com.emfitsolutions.gopreach.data.report

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

/*
 * The reports as Microsoft Word documents (.docx): the same title, header, sections, householders, visit tables and
 * summary as the PDF, in Word's own paragraphs and tables, so the text can be edited and the tables reflow. A table's
 * header row repeats on every page Word puts it on, and a row is never split across pages. Opens in Word, Google Docs,
 * LibreOffice and WPS. Text is written as text only (never fields or macros, apart from the footer's page numbers).
 * The Ministry Coordinates Tracker's docx.dart writes the same documents.
 */

private val controlChars = Regex("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]")

private fun x(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace(controlChars, "")

private fun tw(points: Float): Int = (points * 20).roundToInt()

/** One run of text: [size] in points, [color] as "1F1F1F", [link] a web address it opens. */
data class DocxRun(val text: String, val bold: Boolean = false, val size: Float? = null, val color: String? = null, val link: String? = null)

/** A Word document being written: paragraphs and tables, in order. */
class DocxWriter(
    private val landscape: Boolean = false,
    private val font: String = "Arial Narrow",
    private val fontSize: Float = 10f,
    /** The footer's left text; "Page X of Y" is added on the right. */
    private val footer: String? = null,
) {
    private val body = StringBuilder()
    private val links = mutableListOf<String>()

    private fun runs(list: List<DocxRun>): String = buildString {
        for (r in list) {
            val props = buildString {
                if (r.bold) append("<w:b/>")
                if (r.color != null || r.link != null) append("<w:color w:val=\"${r.color ?: "0B57D0"}\"/>")
                if (r.link != null) append("<w:u w:val=\"single\"/>")
                r.size?.let { append("<w:sz w:val=\"${(it * 2).roundToInt()}\"/>") }
            }
            val run = "<w:r>${if (props.isEmpty()) "" else "<w:rPr>$props</w:rPr>"}<w:t xml:space=\"preserve\">${x(r.text)}</w:t></w:r>"
            if (r.link == null) append(run) else {
                links += r.link
                append("<w:hyperlink r:id=\"rIdL${links.size}\" w:history=\"1\">$run</w:hyperlink>")
            }
        }
    }

    private fun para(
        list: List<DocxRun>, align: String = "left", indent: Float = 0f, before: Float = 0f, after: Float = 0f,
        keepNext: Boolean = false, shade: String? = null, borderBottom: String? = null,
    ): String = buildString {
        append("<w:p><w:pPr>")
        if (keepNext) append("<w:keepNext/>")
        borderBottom?.let { append("<w:pBdr><w:bottom w:val=\"$it\" w:sz=\"6\" w:space=\"1\" w:color=\"000000\"/></w:pBdr>") }
        shade?.let { append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"$it\"/>") }
        append("<w:spacing w:before=\"${tw(before)}\" w:after=\"${tw(after)}\" w:line=\"240\" w:lineRule=\"auto\"/>")
        if (indent > 0) append("<w:ind w:left=\"${tw(indent)}\"/>")
        if (align != "left") append("<w:jc w:val=\"$align\"/>")
        append("</w:pPr>").append(runs(list)).append("</w:p>")
    }

    fun paragraph(
        list: List<DocxRun>, align: String = "left", indent: Float = 0f, before: Float = 0f, after: Float = 0f,
        keepNext: Boolean = false, shade: String? = null, borderBottom: String? = null,
    ) { body.append(para(list, align, indent, before, after, keepNext, shade, borderBottom)) }

    /**
     * A grid table. [widths] in points; [header] (bold, shaded) repeats on every page; [centred] columns are centred;
     * [grid] false: no borders (the two-column header and details). A row with fewer cells than columns: its last
     * cell spans the rest.
     */
    fun table(
        rows: List<List<List<DocxRun>>>, widths: List<Float>, header: List<String>? = null, centred: Set<Int> = emptySet(),
        indent: Float = 0f, grid: Boolean = true, size: Float = 9f, keepNext: Boolean = false,
    ) {
        val border = if (grid) "single" else "nil"
        val b = StringBuilder("<w:tbl><w:tblPr><w:tblW w:w=\"${tw(widths.sum())}\" w:type=\"dxa\"/>")
        if (indent > 0) b.append("<w:tblInd w:w=\"${tw(indent)}\" w:type=\"dxa\"/>")
        b.append("<w:tblBorders>")
        listOf("top", "left", "bottom", "right", "insideH", "insideV").forEach { b.append("<w:$it w:val=\"$border\" w:sz=\"4\" w:space=\"0\" w:color=\"000000\"/>") }
        b.append("</w:tblBorders><w:tblLayout w:type=\"fixed\"/><w:tblCellMar><w:left w:w=\"57\" w:type=\"dxa\"/><w:right w:w=\"57\" w:type=\"dxa\"/></w:tblCellMar></w:tblPr><w:tblGrid>")
        widths.forEach { b.append("<w:gridCol w:w=\"${tw(it)}\"/>") }
        b.append("</w:tblGrid>")
        fun sized(list: List<DocxRun>, head: Boolean = false) = list.map { it.copy(bold = it.bold || head, size = it.size ?: size) }
        fun cell(list: List<DocxRun>, i: Int, head: Boolean = false) =
            "<w:tc><w:tcPr><w:tcW w:w=\"${tw(widths[i])}\" w:type=\"dxa\"/>${if (head) "<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"E8E8E8\"/>" else ""}</w:tcPr>" +
                para(sized(list, head), align = if (head || i in centred) "center" else "left", keepNext = keepNext) + "</w:tc>"
        header?.let { h ->
            b.append("<w:tr><w:trPr><w:cantSplit/><w:tblHeader/></w:trPr>")
            h.forEachIndexed { i, t -> b.append(cell(listOf(DocxRun(t)), i, head = true)) }
            b.append("</w:tr>")
        }
        for (r in rows) {
            b.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
            r.forEachIndexed { i, c ->
                if (i == r.size - 1 && r.size < widths.size) {
                    val span = widths.size - i
                    b.append("<w:tc><w:tcPr><w:tcW w:w=\"${tw(widths.drop(i).sum())}\" w:type=\"dxa\"/><w:gridSpan w:val=\"$span\"/></w:tcPr>")
                    b.append(para(sized(c), keepNext = keepNext)).append("</w:tc>")
                } else {
                    b.append(cell(c, i))
                }
            }
            b.append("</w:tr>")
        }
        b.append("</w:tbl>")
        body.append(b)
        // Word needs a paragraph between two tables (they would merge) and before the end: a thin one.
        body.append("<w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"0\" w:line=\"100\" w:lineRule=\"exact\"/><w:rPr><w:sz w:val=\"4\"/></w:rPr></w:pPr></w:p>")
    }

    fun build(title: String = ""): ByteArray {
        val head = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
        val w = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
        val r = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val pageW = if (landscape) 15840 else 12240
        val pageH = if (landscape) 12240 else 15840
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun add(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            add("[Content_Types].xml", head + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
                "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>" +
                "<Override PartName=\"/word/footer1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml\"/>" +
                "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>" +
                "</Types>")
            add("_rels/.rels", head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
                "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/>" +
                "</Relationships>")
            add("docProps/core.xml", head + "<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" " +
                "xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>${x(title)}</dc:title></cp:coreProperties>")
            add("word/_rels/document.xml.rels", head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rIdS\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>" +
                "<Relationship Id=\"rIdF\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/footer\" Target=\"footer1.xml\"/>" +
                links.mapIndexed { i, l ->
                    "<Relationship Id=\"rIdL${i + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink\" Target=\"${x(l)}\" TargetMode=\"External\"/>"
                }.joinToString("") +
                "</Relationships>")
            add("word/styles.xml", head + "<w:styles xmlns:w=\"$w\"><w:docDefaults><w:rPrDefault><w:rPr>" +
                "<w:rFonts w:ascii=\"$font\" w:hAnsi=\"$font\" w:cs=\"$font\" w:eastAsia=\"$font\"/><w:sz w:val=\"${(fontSize * 2).roundToInt()}\"/><w:lang w:val=\"en-US\"/>" +
                "</w:rPr></w:rPrDefault><w:pPrDefault><w:pPr><w:spacing w:after=\"0\" w:line=\"240\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>" +
                "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style></w:styles>")
            fun field(code: String) = "<w:r><w:fldChar w:fldCharType=\"begin\"/></w:r><w:r><w:instrText xml:space=\"preserve\"> $code </w:instrText></w:r>" +
                "<w:r><w:fldChar w:fldCharType=\"separate\"/></w:r><w:r><w:t>1</w:t></w:r><w:r><w:fldChar w:fldCharType=\"end\"/></w:r>"
            add("word/footer1.xml", head + "<w:ftr xmlns:w=\"$w\" xmlns:r=\"$r\"><w:p><w:pPr>" +
                "<w:pBdr><w:top w:val=\"single\" w:sz=\"4\" w:space=\"1\" w:color=\"808080\"/></w:pBdr>" +
                "<w:tabs><w:tab w:val=\"right\" w:pos=\"${pageW - 1440}\"/></w:tabs></w:pPr>" +
                "<w:r><w:rPr><w:color w:val=\"5F5F5F\"/><w:sz w:val=\"15\"/></w:rPr><w:t xml:space=\"preserve\">${x(footer.orEmpty())}</w:t></w:r>" +
                "<w:r><w:rPr><w:sz w:val=\"15\"/></w:rPr><w:tab/><w:t xml:space=\"preserve\">Page </w:t></w:r>${field("PAGE")}" +
                "<w:r><w:rPr><w:sz w:val=\"15\"/></w:rPr><w:t xml:space=\"preserve\"> of </w:t></w:r>${field("NUMPAGES")}</w:p></w:ftr>")
            add("word/document.xml", head + "<w:document xmlns:w=\"$w\" xmlns:r=\"$r\"><w:body>$body" +
                "<w:sectPr><w:footerReference w:type=\"default\" r:id=\"rIdF\"/>" +
                "<w:pgSz w:w=\"$pageW\" w:h=\"$pageH\"${if (landscape) " w:orient=\"landscape\"" else ""}/>" +
                "<w:pgMar w:top=\"720\" w:right=\"720\" w:bottom=\"720\" w:left=\"720\" w:header=\"360\" w:footer=\"360\" w:gutter=\"0\"/></w:sectPr>" +
                "</w:body></w:document>")
        }
        return out.toByteArray()
    }
}

object HouseholderReportDocx {

    /** The report of [d]: with its visits, Householder Records with Complete Visit History; otherwise the records table. */
    fun write(d: HouseholderReportData): ByteArray = if (d.withVisits) visitHistory(visitHistoryOf(d)) else recordTable(householderRecordsOf(d))

    private fun lv(d: HvDetail, size: Float = HV_BODY_SIZE) = listOf(DocxRun("${d.label}: ", bold = true, size = size), DocxRun(d.value, size = size, link = d.link))

    /** "Label: value" pairs in two borderless columns (a wide one spans both). */
    private fun grid(w: DocxWriter, items: List<HvDetail>, indent: Float = 0f) {
        val half = (HV_CONTENT_W - indent) / 2
        val rows = mutableListOf<List<List<DocxRun>>>()
        var waiting: HvDetail? = null
        for (d in items) {
            when {
                d.wide -> {
                    waiting?.let { rows += listOf(lv(it), emptyList()) }
                    waiting = null
                    rows += listOf(lv(d))
                }
                waiting == null -> waiting = d
                else -> { rows += listOf(lv(waiting!!), lv(d)); waiting = null }
            }
        }
        waiting?.let { rows += listOf(lv(it), emptyList()) }
        w.table(rows, widths = listOf(half, half), grid = false, indent = indent, size = HV_BODY_SIZE, keepNext = true)
    }

    /** Householder Records with Complete Visit History as a Word document (the PDF's layout). */
    fun visitHistory(r: HvReport): ByteArray {
        val w = DocxWriter(footer = r.footer())
        val timeSpent = r.timeSpent
        val widths = hvColumnWidths(HV_CONTENT_W - HV_INDENT, timeSpent)
        w.paragraph(listOf(DocxRun(HV_TITLE, bold = true, size = HV_TITLE_SIZE)), align = "center", after = 4f, borderBottom = "single")
        grid(w, r.headerLines())
        r.note?.let { w.paragraph(listOf(DocxRun(it, size = 8f, color = "5F5F5F"))) }
        w.paragraph(emptyList(), after = 6f)
        if (r.householderCount == 0 && r.sections.all { it.heading == null }) w.paragraph(listOf(DocxRun("No householders are included in this report.")))
        for (s in r.sections) {
            s.heading?.let { heading ->
                w.paragraph(listOf(DocxRun(heading, bold = true, size = HV_SECTION_SIZE)), shade = "E8E8E8", before = 6f, keepNext = true)
                val line = (s.lines.map { (k, v) -> "$k: $v" } + listOf("Householders: ${s.entries.size}", "Visit History Entries: ${s.entries.sumOf { it.visits.size }}")).joinToString("    ")
                w.paragraph(listOf(DocxRun(line, size = HV_TABLE_SIZE)), shade = "E8E8E8", after = 6f, keepNext = true)
            }
            if (s.entries.isEmpty()) w.paragraph(listOf(DocxRun(HV_NO_RECORDS)), indent = HV_INDENT, after = 6f)
            s.entries.forEachIndexed { i, e ->
                w.paragraph(listOf(DocxRun("${i + 1}.  Name: ${e.name}", bold = true, size = HV_NAME_SIZE)), keepNext = true, before = if (i == 0) 0f else 2f)
                grid(w, e.details(r.date), indent = HV_INDENT)
                val rows = e.rows(r.names, timeSpent)
                if (rows.isEmpty()) {
                    w.paragraph(listOf(DocxRun("-----------------------$HV_NO_VISITS-----------------------", color = "5F5F5F")), align = "center", indent = HV_INDENT)
                } else {
                    w.paragraph(listOf(DocxRun(HV_HISTORY_TITLE, bold = true)), indent = HV_INDENT, before = 3f, keepNext = true)
                    w.table(rows.map { row -> row.map { listOf(DocxRun(it)) } }, widths = widths, header = hvHeader(timeSpent),
                        centred = hvCentredColumns, indent = HV_INDENT, size = HV_TABLE_SIZE)
                }
                if (i < s.entries.size - 1) w.paragraph(emptyList(), indent = HV_INDENT, after = 4f, borderBottom = "dashed")
            }
        }
        w.paragraph(emptyList(), after = 6f)
        w.table(
            r.summaryLines.map { (k, v) -> val bold = k.startsWith("Total"); listOf(listOf(DocxRun(k, bold = bold)), listOf(DocxRun(v, bold = bold))) },
            widths = listOf(170f, 60f), header = listOf("$HV_SUMMARY_TITLE:", ""), indent = HV_CONTENT_W - 230f, size = HV_BODY_SIZE, centred = setOf(1),
        )
        return w.build(HV_TITLE)
    }

    /** House Holder Records (Householder Records Only) as a Word document: landscape, the same table as the PDF. */
    fun recordTable(r: HhrReport): ByteArray {
        val w = DocxWriter(landscape = true, fontSize = HHR_FONT_SIZE, footer = HHR_TITLE)
        w.paragraph(listOf(DocxRun(HHR_TITLE, bold = true)), align = "center", after = 8f)
        r.headerLines().forEach { (k, v) -> w.paragraph(listOf(DocxRun("$k: $v"))) }
        w.paragraph(emptyList(), after = 4f)
        for (b in r.blocks) {
            if (r.consolidated) w.paragraph(listOf(DocxRun("Assigned Publisher: ${b.publisher}")), keepNext = true, before = 4f)
            if (b.entries.isEmpty()) {
                w.paragraph(listOf(DocxRun("No householder records.")))
                continue
            }
            w.table(
                b.entries.mapIndexed { i, e ->
                    hhrCells(i + 1, e, r.names, r.date).mapIndexed { j, c -> listOf(DocxRun(c, link = if (j == HHR_COORDINATES_COLUMN) hhrMapsUrl(e) else null)) }
                },
                widths = hhrColumnPoints, header = hhrColumns, size = HHR_FONT_SIZE,
            )
        }
        w.paragraph(listOf(DocxRun(HHR_SUMMARY_TITLE, bold = true)), before = 6f, keepNext = true)
        hhrSummaryLines(r.people).forEach { w.paragraph(listOf(DocxRun(it))) }
        return w.build(HHR_TITLE)
    }
}
