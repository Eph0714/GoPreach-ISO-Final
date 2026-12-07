package com.emfitsolutions.gopreach.data.report

import com.emfitsolutions.gopreach.data.export.ExcelLayout
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * The House Holder Records report as an Excel workbook (.xlsx), hand-built like the app's other spreadsheet exports
 * (inline strings, no extra library):
 *  - "Summary": the report details, the classification totals and, for an FS Group report, one row per publisher;
 *  - "Householders": one row per householder with every householder field (Assigned Publisher on every row);
 *  - "Visit Records" (Householder Records with Visit Records only): one row per visit, under its householder's number.
 * Every cell is text or a number, never a formula, so nothing in a record can run as one.
 */
object HouseholderReportExcel {

    private class Sheet(val name: String) {
        val rows = StringBuilder()
        /** The last row written; cells are always made for the next one ([row] then moves on to it). */
        var r = 0
        var columns = 0

        private fun col(i: Int): String { var n = i; var s = ""; do { s = ('A' + n % 26) + s; n = n / 26 - 1 } while (n >= 0); return s }

        fun text(c: Int, value: String, style: Int = 0) = "<c r=\"${col(c)}${r + 1}\" s=\"$style\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(value)}</t></is></c>"
        fun num(c: Int, value: Int, style: Int = 0) = "<c r=\"${col(c)}${r + 1}\" s=\"$style\"><v>$value</v></c>"

        fun row(vararg cells: String) {
            r++
            columns = maxOf(columns, cells.size)
            rows.append("<row r=\"$r\">").append(cells.joinToString("")).append("</row>")
        }

        fun blank() { r++ }

        /** A row of plain text cells; [style] 1 = bold, 2 = header (bold on a tint). */
        fun texts(values: List<String>, style: Int = 0) = row(*values.mapIndexed { i, v -> text(i, v, style) }.toTypedArray())

        fun xml(): String {
            val layout = ExcelLayout.parts(rows.toString(), columns)
            return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
                "${layout.sheetPr}${layout.cols}<sheetData>$rows</sheetData>${layout.pageSetup}</worksheet>"
        }
    }

    /** XML-escapes [s] and drops the control characters XML does not allow. */
    internal fun esc(s: String): String = buildString(s.length) {
        s.forEach { ch ->
            when {
                ch == '&' -> append("&amp;")
                ch == '<' -> append("&lt;")
                ch == '>' -> append("&gt;")
                ch == '"' -> append("&quot;")
                ch == '\t' || ch == '\n' || ch == '\r' -> append(ch)
                ch < ' ' -> Unit
                else -> append(ch)
            }
        }
    }

    private val householderColumns = listOf(
        "No.", "Householder Name", "Assigned Publisher", "Status", "Gender", "Age", "Contact", "Province", "Municipality / City", "Barangay",
        "Location", "Latitude", "Longitude", "GPS Accuracy (m)", "Date Created", "Last Visit Date", "Total Visits", "Spouse", "Children",
        "Religion", "Language", "Place of Origin", "Literature Place", "Remarks", "Notes", "Visited By",
    )

    private val visitColumns = listOf(
        "Householder No.", "Householder Name", "Assigned Publisher", "Visit No.", "Visit Date", "Visit Time", "Visit Status",
        "Remarks / Topic Discussed", "Visited By", "Next Visit (Follow-up)", "Visit Latitude", "Visit Longitude", "Time Consumed",
        "Recorded By", "Date Logged",
    )

    fun write(d: HouseholderReportData): ByteArray {
        val sheets = listOfNotNull(summary(d), householders(d), if (d.withVisits) visits(d) else null)
        return ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                fun put(name: String, content: String) { zip.putNextEntry(ZipEntry(name)); zip.write(content.toByteArray(Charsets.UTF_8)); zip.closeEntry() }
                put(
                    "[Content_Types].xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                        "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                        "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
                        sheets.indices.joinToString("") { "<Override PartName=\"/xl/worksheets/sheet${it + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" } +
                        "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/></Types>",
                )
                put(
                    "_rels/.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                        "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>",
                )
                put(
                    "xl/workbook.xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" " +
                        "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>" +
                        sheets.mapIndexed { i, s -> "<sheet name=\"${esc(s.name)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>" }.joinToString("") +
                        "</sheets></workbook>",
                )
                put(
                    "xl/_rels/workbook.xml.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                        sheets.indices.joinToString("") { "<Relationship Id=\"rId${it + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${it + 1}.xml\"/>" } +
                        "<Relationship Id=\"rId${sheets.size + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>",
                )
                put("xl/styles.xml", STYLES)
                sheets.forEachIndexed { i, s -> put("xl/worksheets/sheet${i + 1}.xml", s.xml()) }
            }
        }.toByteArray()
    }

    private fun summary(d: HouseholderReportData) = Sheet("Summary").apply {
        row(text(0, "GoPreach — ${d.title}", 1))
        blank()
        val details = buildList {
            d.congregationName?.takeIf { it.isNotBlank() }?.let { add("Congregation" to it) }
            if (d.congregationReport) add("FS Group" to "All Field Service Groups")
            else d.groupName?.takeIf { it.isNotBlank() }?.let { add("FS Group" to it) }
            add("Assigned Publisher" to d.assignedPublisherText)
            add("Date Generated" to formatReportDateTime(d.generatedAt))
            add("Generated By" to d.generatedBy.ifBlank { NOT_RECORDED })
            add("Report Type" to d.type.label)
            add("Export Scope" to d.scope.label)
            d.filterText?.let { add("Filters" to it) }
            add("Sorted By" to d.sort.label)
        }
        details.forEach { (k, v) -> row(text(0, k, 1), text(1, v)) }
        blank()
        row(text(0, "Classification", 2), text(1, "Total", 2))
        reportStages.forEach { s -> row(text(0, s.reportLabel()), num(1, d.included[s])) }
        row(text(0, "Total Householders", 1), num(1, d.included.total, 1))
        if (d.withVisits) row(text(0, "Total Visit Records", 1), num(1, d.visitCount, 1))
        if (d.groupReport && d.publishers.isNotEmpty()) {
            blank()
            row(text(0, "Publisher Summary", 1))
            texts(listOf("Publisher Name", "Searching", "Return Visit", "Bible Study", "Total HH") + if (d.withVisits) listOf("Visit Records") else emptyList(), 2)
            d.publishers.forEach { p ->
                row(
                    *(listOf(text(0, if (d.isMine(p)) "${p.name} (My Records)" else p.name), num(1, p.counts[reportStages[0]]), num(2, p.counts[reportStages[1]]), num(3, p.counts[reportStages[2]]), num(4, p.counts.total)) +
                        if (d.withVisits) listOf(num(5, p.visitCount)) else emptyList()).toTypedArray(),
                )
            }
            row(
                *(listOf(text(0, "GRAND TOTAL", 1), num(1, d.included[reportStages[0]], 1), num(2, d.included[reportStages[1]], 1), num(3, d.included[reportStages[2]], 1), num(4, d.included.total, 1)) +
                    if (d.withVisits) listOf(num(5, d.visitCount, 1)) else emptyList()).toTypedArray(),
            )
        }
    }

    private fun householders(d: HouseholderReportData) = Sheet("Householders").apply {
        texts(householderColumns, 2)
        d.entries.forEachIndexed { i, e ->
            val p = e.person
            val point = hasReportCoordinates(p)
            val age = p.ageYears
            row(
                num(0, i + 1), text(1, reportName(p)), text(2, e.assignedPublisher), text(3, p.pipelineStage.reportLabel()),
                text(4, if (p.gender == null) "" else p.gender.reportLabel()), age?.let { num(5, it) } ?: text(5, ""),
                text(6, p.contact.orEmpty()), text(7, p.province.orEmpty().trim()), text(8, p.cityMunicipality.orEmpty().trim()), text(9, p.barangay.orEmpty().trim()),
                text(10, householderLocation(p).takeIf { it != LOCATION_NOT_RECORDED }.orEmpty()),
                text(11, if (point) plainCoordinate(p.gpsLat!!) else ""), text(12, if (point) plainCoordinate(p.gpsLng!!) else ""),
                text(13, p.gpsAccuracy?.takeIf { point && it > 0f }?.let { Math.round(it).toString() }.orEmpty()),
                text(14, if (p.createdAt > 0) formatReportDate(p.createdAt) else ""), text(15, e.lastVisitDate?.let(::formatReportDate).orEmpty()),
                num(16, e.visitCount), text(17, p.spouse.orEmpty()), text(18, p.children.orEmpty()), text(19, p.religion.orEmpty()), text(20, p.language.orEmpty()),
                text(21, p.address.ifBlank { p.placeOrigin.orEmpty() }), text(22, p.literaturePlace.orEmpty()), text(23, p.remarks.orEmpty()), text(24, p.notes.orEmpty()),
                text(25, com.emfitsolutions.gopreach.domain.VisitedBy.clean(p.visitedByNames)),
            )
        }
    }

    private fun visits(d: HouseholderReportData) = Sheet("Visit Records").apply {
        texts(visitColumns, 2)
        d.entries.forEachIndexed { i, e ->
            e.visits.forEachIndexed { vi, v ->
                row(
                    num(0, i + 1), text(1, reportName(e.person)), text(2, e.assignedPublisher), num(3, e.visits.size - vi),
                    text(4, formatReportDate(v.visitDate)), text(5, formatReportTime(v.visitDate)), text(6, visitOutcomeLabel(v)),
                    text(7, v.topicDiscussed.orEmpty()), text(8, com.emfitsolutions.gopreach.domain.VisitedBy.of(v, d.names) ?: NOT_RECORDED),
                    text(9, v.followUpDate?.let(::formatReportDateTime).orEmpty()),
                    text(10, if (v.hasVisitLocation) plainCoordinate(v.visitLat!!) else ""), text(11, if (v.hasVisitLocation) plainCoordinate(v.visitLng!!) else ""),
                    text(12, if (v.timeConsumedMinutes > 0) timeConsumed(v) else ""),
                    text(13, if (v.createdByPersonId.isNotBlank() && v.createdByPersonId != v.publisherPersonId) d.names[v.createdByPersonId] ?: NOT_RECORDED else ""),
                    text(14, if (v.createdAt > 0) formatReportDateTime(v.createdAt) else ""),
                )
            }
        }
    }

    private const val STYLES = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
        "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>" +
        "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill>" +
        "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFEDE7F6\"/></patternFill></fill></fills>" +
        "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>" +
        "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
        "<cellXfs count=\"3\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>" +
        "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/>" +
        "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\"/></cellXfs></styleSheet>"
}
