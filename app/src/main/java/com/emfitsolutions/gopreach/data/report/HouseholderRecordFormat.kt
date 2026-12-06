package com.emfitsolutions.gopreach.data.report

import com.emfitsolutions.gopreach.data.model.Gender
import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.PipelineStage
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/*
 * The House Holder Records report (Householder Records Only), as the reference template "HOUSE HOLDER RECOR1.docx"
 * lays it out. The same rules are in the Ministry Coordinates Tracker's householder_record_format.dart, so both apps
 * print the same report from the same records:
 *
 *   HOUSE HOLDER RECORDS                      (centred, bold)
 *   Date: 12/06/2026
 *   Assigned Publisher: EPHRAIM M. FERNANDEZ
 *   Field Service Group: Group 5
 *   Province: … / Municipality: … / Barangay: …
 *   NO. | NAME | STATUS | GENDER | LAST VISIT | ELAPSE DAYS | VISITED BY | REMARKS   (a plain grid)
 *   House holder Summary: Searching / Return visit / Bible Study / Total
 *
 * US Letter, portrait, half-inch margins, a narrow sans-serif at 10 pt. The column header repeats on every page; a
 * long name or remark wraps inside its cell.
 */

const val HHR_TITLE = "HOUSE HOLDER RECORDS"
val hhrColumns = listOf("NO.", "NAME", "STATUS", "GENDER", "LAST VISIT", "ELAPSE DAYS", "VISITED BY", "REMARKS")

/** The template's column widths in twentieths of a point (they fill the 7.5" between the margins). */
val hhrColumnTwips = listOf(562, 2172, 1117, 964, 1276, 1417, 1559, 1723)
val hhrColumnPoints: List<Float> get() = hhrColumnTwips.map { it / 20f }

const val HHR_FONT_SIZE = 10f
const val HHR_NEVER_VISITED = "Never Visited"
const val HHR_NONE = "---"
const val HHR_SUMMARY_TITLE = "House holder Summary:"

/** A cell longer than this ends in "…" so that one row can never be taller than a page. */
const val HHR_MAX_CELL_CHARS = 600

private fun oneLine(s: String?): String = s.orEmpty().trim().replace(Regex("\\s+"), " ")

fun hhrCell(s: String?): String {
    val t = oneLine(s)
    return if (t.length <= HHR_MAX_CELL_CHARS) t else t.substring(0, HHR_MAX_CELL_CHARS - 1).trimEnd() + "…"
}

/** "12/05/2026 09:45 AM"; a visit saved without a time of day shows the date only. */
fun hhrLastVisit(last: Long?, zone: TimeZone = TimeZone.getDefault()): String {
    if (last == null) return HHR_NEVER_VISITED
    val c = Calendar.getInstance(zone).apply { timeInMillis = last }
    val midnight = c.get(Calendar.HOUR_OF_DAY) == 0 && c.get(Calendar.MINUTE) == 0 && c.get(Calendar.SECOND) == 0
    val f = SimpleDateFormat(if (midnight) "MM/dd/yyyy" else "MM/dd/yyyy hh:mm a", Locale.US).apply { timeZone = zone }
    return f.format(Date(last))
}

private fun dayNumber(millis: Long, zone: TimeZone): Long {
    val c = Calendar.getInstance(zone).apply { timeInMillis = millis }
    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
    }
    return utc.timeInMillis / 86_400_000L
}

/** Whole calendar days from the most recent visit to the report date: "Today", "1 day ago", "4 days ago". */
fun hhrElapsed(last: Long?, now: Long, zone: TimeZone = TimeZone.getDefault()): String {
    if (last == null) return HHR_NONE
    val days = dayNumber(now, zone) - dayNumber(last, zone)
    return when {
        days <= 0 -> "Today"
        days == 1L -> "1 day ago"
        else -> "$days days ago"
    }
}

/** GoPreach's gender as the template writes it; blank when not recorded. */
fun hhrGender(g: Gender?): String = when (g) {
    Gender.MALE -> "Male"
    Gender.FEMALE -> "Female"
    null -> ""
}

fun hhrStatus(stage: PipelineStage): String = stage.reportLabel()

/** The one value every record shares (blanks ignored), or "All" when they differ or none has one. */
fun hhrCommonPlace(values: List<String?>): String {
    val seen = LinkedHashMap<String, String>()
    for (v in values) {
        val c = oneLine(v)
        if (c.isEmpty() || c.equals("null", ignoreCase = true)) continue
        seen.getOrPut(c.lowercase(Locale.ROOT)) { c }
        if (seen.size > 1) return "All"
    }
    return seen.values.singleOrNull() ?: "All"
}

/** "Group 5" (a bare number gets "Group "); blank → "—". */
fun hhrGroupName(group: String?): String {
    val g = oneLine(group)
    if (g.isEmpty()) return "—"
    return if (g.matches(Regex("\\d+"))) "Group $g" else g
}

/** The summary lines under the table. */
fun hhrSummaryLines(people: List<InterestedPerson>): List<String> {
    fun n(s: PipelineStage) = people.count { it.pipelineStage == s }
    return listOf(
        "Searching: ${n(PipelineStage.SEARCHING)}",
        "Return visit: ${n(PipelineStage.RETURN_VISIT)}",
        "Bible Study: ${n(PipelineStage.BIBLE_STUDY)}",
        "Total: ${people.size}",
    )
}

/** "[Publisher Full Name] Householder Records" / "[FS Group Name] Householder Records" (without the extension). */
fun hhrFileBase(name: String): String = "${oneLine(name)} Householder Records"

/** When the most recent visit was made: its date and time when recorded, else its date. */
fun hhrLastVisitTime(e: HouseholderReportEntry): Long? =
    e.lastVisit?.let { if (it.visitTime > 0L) it.visitTime else it.visitDate } ?: e.lastVisitDate

/** One row's cells: NO. | NAME | STATUS | GENDER | LAST VISIT | ELAPSE DAYS | VISITED BY | REMARKS. */
fun hhrCells(number: Int, e: HouseholderReportEntry, names: Map<String, String>, now: Long, zone: TimeZone = TimeZone.getDefault()): List<String> {
    val last = hhrLastVisitTime(e)
    val by = if (last == null) HHR_NONE else oneLine(e.lastVisit?.let { names[it.publisherPersonId] }).ifEmpty { HHR_NONE }
    val remarks = oneLine(e.lastVisit?.topicDiscussed).ifEmpty { oneLine(e.person.remarks) }
    return listOf(
        "$number",
        hhrCell(reportName(e.person)),
        hhrStatus(e.person.pipelineStage),
        hhrGender(e.person.gender),
        hhrLastVisit(last, zone),
        hhrElapsed(last, now, zone),
        hhrCell(by),
        hhrCell(remarks),
    )
}

/** One publisher's block: their name (in capitals) and records. A publisher's own report has one. */
class HhrBlock(val publisher: String, val entries: List<HouseholderReportEntry>)

/** Everything the report shows. */
class HhrReport(
    val date: Long,
    val group: String,
    val blocks: List<HhrBlock>,
    /** An FS Group report of several publishers: the publisher line goes above each one's table. */
    val consolidated: Boolean = false,
    val names: Map<String, String> = emptyMap(),
) {
    val people: List<InterestedPerson> get() = blocks.flatMap { b -> b.entries.map { it.person } }

    fun headerLines(zone: TimeZone = TimeZone.getDefault()): List<Pair<String, String>> {
        val all = people
        return buildList {
            add("Date" to SimpleDateFormat("MM/dd/yyyy", Locale.US).apply { timeZone = zone }.format(Date(date)))
            if (!consolidated) add("Assigned Publisher" to (blocks.firstOrNull()?.publisher ?: "—"))
            add("Field Service Group" to group)
            add("Province" to hhrCommonPlace(all.map { it.province }))
            add("Municipality" to hhrCommonPlace(all.map { it.cityMunicipality }))
            add("Barangay" to hhrCommonPlace(all.map { it.barangay }))
        }
    }
}

/** The report of [d]: one block per publisher (an FS Group report of several is consolidated). */
fun householderRecordsOf(d: HouseholderReportData): HhrReport {
    val sections = d.publishers
    val blocks = if (sections.isEmpty()) listOf(HhrBlock(d.generatedBy.uppercase(Locale.ROOT).ifBlank { "—" }, emptyList()))
    else sections.map { s -> HhrBlock(s.name.uppercase(Locale.ROOT), s.entries) }
    return HhrReport(d.generatedAt, hhrGroupName(d.groupName), blocks, consolidated = blocks.size > 1, names = d.names)
}
