package com.emfitsolutions.gopreach.data.report

import com.emfitsolutions.gopreach.data.model.Gender
import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.model.Visit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * House Holder Records report: the one export service for Searching, Return Visit and Bible Study, used by My Householder
 * Records, Group Householder Records, the Ministry tab and a single record's details. Modelled on the Ministry Coordinates
 * Tracker's Export / Print Records report (header, summary, numbering, visit tables), extended with the FS Group
 * arrangement FS GROUP → ASSIGNED PUBLISHER → HOUSEHOLDER → VISIT RECORDS.
 *
 * Everything here is plain data: it never reads the database and never decides who may see a record. The caller passes
 * only the rows the signed-in person is authorized to see (HouseholderRecordAccess), so a report can never hold more.
 */

/** Which of the authorized householders a report covers. */
enum class HouseholderExportScope(val label: String, val groupOnly: Boolean = false) {
    ALL("All Records"),
    SELECTED_PUBLISHERS("Selected Publishers", groupOnly = true),
    SELECTED_HOUSEHOLDERS("Selected Householders"),
    FILTERED("Filtered Records"),
}

/** The two report types. Both hold the complete householder record; only the second adds the Visit History entries. */
enum class HouseholderReportType(val label: String, val description: String) {
    RECORDS_ONLY(
        "Householder Records Only",
        "The complete householder record — name, assigned publisher, status, personal details, location, GPS coordinates, dates and remarks — without the visit entries.",
    ),
    WITH_VISITS(
        "Householder Records with Visit Records",
        "The complete householder record and, under it, every Visit History entry: visit number, date and time, visit status, remarks or topic, visited by, next visit and the visit's coordinates.",
    ),
}

/** How householders are ordered (within each publisher in an FS Group report). */
enum class HouseholderReportSort(val label: String, val groupOnly: Boolean = false) {
    STATUS("Current Status"),
    NAME("Householder Name"),
    PUBLISHER("Assigned Publisher", groupOnly = true),
    LOCATION("Location"),
    DATE_CREATED("Date Created (oldest first)"),
    LAST_VISIT("Last Visit Date (latest first)"),
}

enum class HouseholderReportFormat(val extension: String, val mimeType: String, val label: String) {
    PDF("pdf", "application/pdf", "PDF"),
    WORD("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "Word"),
    EXCEL("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "Excel"),
}

/** The three statuses a report can hold, in report order. Unassigned House Holders are not part of it. */
val reportStages: List<PipelineStage> = PipelineStage.ministry

fun PipelineStage.reportLabel(): String = when (this) {
    PipelineStage.SEARCHING -> "Searching"
    PipelineStage.RETURN_VISIT -> "Return Visit"
    PipelineStage.BIBLE_STUDY -> "Bible Study"
    PipelineStage.UNASSIGNED_HH -> "Unassigned House Holder"
}

/** "All" or the one status chosen. */
fun statusFilterLabel(filter: PipelineStage?): String = filter?.reportLabel() ?: "All"

/** Shown for a field that has no recorded value. */
const val NOT_RECORDED = "—"
const val LOCATION_NOT_RECORDED = "Location not recorded"
const val COORDINATES_NOT_RECORDED = "Not recorded"
const val UNASSIGNED = "Unassigned"

internal fun reportDateFormat() = SimpleDateFormat("MMMM d, yyyy", Locale.ENGLISH)
internal fun reportTimeFormat() = SimpleDateFormat("h:mm a", Locale.ENGLISH)
internal fun reportDateTimeFormat() = SimpleDateFormat("MMMM d, yyyy · h:mm a", Locale.ENGLISH)

fun formatReportDate(millis: Long): String = reportDateFormat().format(Date(millis))
fun formatReportTime(millis: Long): String = reportTimeFormat().format(Date(millis))
fun formatReportDateTime(millis: Long): String = reportDateTimeFormat().format(Date(millis))

/** A householder's name as the report prints it: capitals, single spaces. The stored name is never changed. */
fun reportName(p: InterestedPerson): String =
    p.name.trim().replace(Regex("\\s+"), " ").uppercase(Locale.ROOT).ifEmpty { "(NO NAME)" }

private fun String?.clean(): String = this.orEmpty().trim().replace(Regex("\\s+"), " ").takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()

/** "Province, Municipality, Barangay" from the saved fields; blank parts are skipped (never "null" or ", ,"). */
fun householderLocation(p: InterestedPerson): String {
    val parts = listOf(p.province, p.cityMunicipality, p.barangay).map { it.clean() }.filter { it.isNotEmpty() }
    return if (parts.isEmpty()) LOCATION_NOT_RECORDED else parts.joinToString(", ")
}

/** True when the record has a real point (both values, in range, not the 0,0 of an unset position). */
fun hasReportCoordinates(p: InterestedPerson): Boolean {
    val lat = p.gpsLat ?: return false
    val lng = p.gpsLng ?: return false
    return lat.isFinite() && lng.isFinite() && lat in -90.0..90.0 && lng in -180.0..180.0 && !(lat == 0.0 && lng == 0.0)
}

/** The stored number exactly, without rounding and without an exponent ("16.520123"). */
fun plainCoordinate(v: Double): String = v.toBigDecimal().stripTrailingZeros().toPlainString().let { if (it == "-0") "0" else it }

fun reportLatitude(p: InterestedPerson): String = if (hasReportCoordinates(p)) plainCoordinate(p.gpsLat!!) else COORDINATES_NOT_RECORDED
fun reportLongitude(p: InterestedPerson): String = if (hasReportCoordinates(p)) plainCoordinate(p.gpsLng!!) else COORDINATES_NOT_RECORDED

/** "16.520123, 121.181234" (or "Not recorded"). */
fun reportCoordinates(p: InterestedPerson): String =
    if (hasReportCoordinates(p)) "${plainCoordinate(p.gpsLat!!)}, ${plainCoordinate(p.gpsLng!!)}" else COORDINATES_NOT_RECORDED

fun Gender?.reportLabel(): String = when (this) {
    Gender.MALE -> "Male"
    Gender.FEMALE -> "Female"
    null -> NOT_RECORDED
}

// ------------------------------------------------------------------ rows

/**
 * One householder with its names resolved. In a list, [visits] holds every visit (latest first); in a "Householder
 * Records Only" report it is empty, while [visitCount] and [lastVisitDate] are always known.
 */
data class HouseholderReportEntry(
    val person: InterestedPerson,
    val assignedPublisher: String,
    val visits: List<Visit>,
    val visitCount: Int,
    val lastVisitDate: Long?,
    /** The latest visit, kept in a "Householder Records Only" report too: the House Holder Record table's Last Visited By and Remarks. */
    val lastVisit: Visit? = null,
) {
    val publisherId: String get() = person.publisherPersonId
}

/** Rows for [people], each with its visits (latest first), visit count and last visit date. */
fun householderEntries(people: Iterable<InterestedPerson>, visitsByPerson: Map<String, List<Visit>>, names: Map<String, String>): List<HouseholderReportEntry> =
    people.distinctBy { it.id }.map { p ->
        val visits = visitsByPerson[p.id].orEmpty().sortedWith(compareByDescending<Visit> { it.visitDate }.thenByDescending { it.createdAt })
        HouseholderReportEntry(
            person = p,
            assignedPublisher = if (p.publisherPersonId.isBlank()) UNASSIGNED else names[p.publisherPersonId] ?: NOT_RECORDED,
            visits = visits,
            visitCount = visits.size,
            lastVisitDate = visits.firstOrNull()?.visitDate,
            lastVisit = visits.firstOrNull(),
        )
    }

/** Householders per status, plus the total. */
class StatusCounts(private val byStage: Map<PipelineStage, Int>) {
    operator fun get(stage: PipelineStage): Int = byStage[stage] ?: 0
    val total: Int get() = reportStages.sumOf { this[it] }

    companion object {
        fun of(people: Iterable<InterestedPerson>): StatusCounts =
            StatusCounts(people.filter { it.pipelineStage in reportStages }.groupingBy { it.pipelineStage }.eachCount())
    }
}

// ------------------------------------------------------------------ filters

enum class LastVisitFilter(val label: String) {
    ANY("Any time"),
    LAST_30("Within the last 30 days"),
    LAST_90("Within the last 90 days"),
    OVER_90("More than 90 days ago"),
    ;

    fun matches(lastVisit: Long?, now: Long): Boolean {
        val day = 24L * 60 * 60 * 1000
        return when (this) {
            ANY -> true
            LAST_30 -> lastVisit != null && lastVisit >= now - 30 * day
            LAST_90 -> lastVisit != null && lastVisit >= now - 90 * day
            OVER_90 -> lastVisit != null && lastVisit < now - 90 * day
        }
    }
}

enum class VisitRecordsFilter(val label: String) {
    ANY("All"),
    WITH("With Visit Records"),
    WITHOUT("Without Visit Records"),
}


/** The search and filters of the Householder Records pages. Every field narrows; the defaults match everything. */
data class HouseholderRecordFilter(
    /** The statuses to keep; empty: every status. Several can be chosen at once. */
    val stages: Set<PipelineStage> = emptySet(),
    /** Householder name (and place, status or publisher): every word typed must appear somewhere. */
    val query: String = "",
    val province: String? = null,
    val municipality: String? = null,
    val barangay: String? = null,
    val lastVisit: LastVisitFilter = LastVisitFilter.ANY,
    val visitRecords: VisitRecordsFilter = VisitRecordsFilter.ANY,
    /** FS Group officers only: one assigned publisher. */
    val publisherId: String? = null,
    /** All / Municipality / Barangay (see HouseholderPlaceFilter.kt). */
    val filterBy: PlaceFilterBy = PlaceFilterBy.ALL,
    val territory: TerritoryScope = TerritoryScope.ASSIGNED,
    /** The FS Group's assigned territory: what Assigned Territories Only keeps to. Empty: none assigned (or not known). */
    val assigned: List<TerritoryPlace> = emptyList(),
    /** Last visited between these two moments (the start of the first day and the end of the last), both included. */
    val visitedFrom: Long? = null,
    val visitedTo: Long? = null,
) {
    /** Something narrows the records (the territory list alone does not). */
    val isActive: Boolean get() = copy(assigned = emptyList(), territory = TerritoryScope.ASSIGNED) != HouseholderRecordFilter() || placeNarrows

    /** Municipality / Barangay with Assigned Territories Only keeps to the assigned places even with "All". */
    private val placeNarrows: Boolean
        get() = filterBy != PlaceFilterBy.ALL && territory == TerritoryScope.ASSIGNED && assigned.isNotEmpty()

    /** Back to everything, keeping the territory the dropdowns are built from. */
    fun cleared(): HouseholderRecordFilter = HouseholderRecordFilter(assigned = assigned)

    fun matches(e: HouseholderReportEntry, now: Long): Boolean {
        val p = e.person
        val last = e.lastVisitDate
        return (stages.isEmpty() || p.pipelineStage in stages) &&
            matchesReportSearch(p, query, e.assignedPublisher) &&
            (province == null || sameProvince(p.province, province)) &&
            (municipality == null || samePlace(p.cityMunicipality, municipality)) &&
            (barangay == null || samePlace(p.barangay, barangay)) &&
            (!placeNarrows || inAssignedTerritory(p, assigned, barangayLevel = filterBy == PlaceFilterBy.BARANGAY)) &&
            lastVisit.matches(last, now) &&
            (visitedFrom == null || (last != null && last >= visitedFrom)) &&
            (visitedTo == null || (last != null && last <= visitedTo)) &&
            when (visitRecords) {
                VisitRecordsFilter.ANY -> true
                VisitRecordsFilter.WITH -> e.visitCount > 0
                VisitRecordsFilter.WITHOUT -> e.visitCount == 0
            } &&
            (publisherId == null || p.publisherPersonId == publisherId)
    }

    /** "Status: Searching · Barangay: Poblacion · With Visit Records", or "None" — printed on a Filtered Records report. */
    fun describe(names: Map<String, String>): String = buildList {
        if (stages.isNotEmpty()) add("Status: " + reportStages.filter { it in stages }.joinToString(", ") { it.reportLabel() })
        query.trim().takeIf { it.isNotEmpty() }?.let { add("Search: \"$it\"") }
        addAll(placeDescription())
        province?.let { add("Province: $it") }
        municipality?.let { add("Municipality/City: $it") }
        barangay?.let { add("Barangay: $it") }
        if (lastVisit != LastVisitFilter.ANY) add("Last Visit: ${lastVisit.label}")
        if (visitedFrom != null || visitedTo != null) add("Last Visited: ${visitedFrom?.let { hvDate(it) } ?: "…"} – ${visitedTo?.let { hvDate(it) } ?: "…"}")
        if (visitRecords != VisitRecordsFilter.ANY) add(visitRecords.label)
        publisherId?.let { add("Assigned Publisher: ${names[it] ?: NOT_RECORDED}") }
    }.joinToString(" · ").ifEmpty { "None" }
}

/**
 * Case-insensitive search over name, location, status and assigned publisher. Every word typed must appear somewhere
 * ("solano return" finds Return Visits in Solano).
 */
fun matchesReportSearch(p: InterestedPerson, query: String, assignedPublisher: String? = null): Boolean {
    val words = query.lowercase(Locale.ROOT).split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return true
    val hay = listOf(
        p.name, p.province.orEmpty(), p.cityMunicipality.orEmpty(), p.barangay.orEmpty(), householderLocation(p),
        p.address, p.pipelineStage.reportLabel(), assignedPublisher.orEmpty(),
    ).joinToString(" | ").lowercase(Locale.ROOT)
    return words.all { hay.contains(it) }
}

// ------------------------------------------------------------------ picking and ordering

/**
 * The rows an export covers, taken only from [authorized] (never wider), each householder once however the scope,
 * selections and filters overlap.
 */
fun pickForExport(
    authorized: List<HouseholderReportEntry>,
    scope: HouseholderExportScope,
    filter: HouseholderRecordFilter,
    selectedPublisherIds: Set<String>,
    selectedHouseholderIds: Set<String>,
    now: Long,
): List<HouseholderReportEntry> = when (scope) {
    HouseholderExportScope.ALL -> authorized
    HouseholderExportScope.SELECTED_PUBLISHERS -> authorized.filter { it.publisherId in selectedPublisherIds }
    HouseholderExportScope.SELECTED_HOUSEHOLDERS -> authorized.filter { it.person.id in selectedHouseholderIds }
    HouseholderExportScope.FILTERED -> authorized.filter { filter.matches(it, now) }
}.filter { it.person.pipelineStage in reportStages }.distinctBy { it.person.id }

private val byName: Comparator<HouseholderReportEntry> =
    compareBy<HouseholderReportEntry> { it.person.name.isBlank() }.thenBy { reportName(it.person).lowercase(Locale.ROOT) }.thenBy { it.person.id }

private fun publisherKey(e: HouseholderReportEntry) = e.assignedPublisher.lowercase(Locale.ROOT)

/** The order of [sort]; equal values fall back to the householder name. */
fun HouseholderReportSort.comparator(): Comparator<HouseholderReportEntry> = when (this) {
    HouseholderReportSort.STATUS -> compareBy<HouseholderReportEntry> { reportStages.indexOf(it.person.pipelineStage) }.then(byName)
    HouseholderReportSort.NAME -> byName
    HouseholderReportSort.PUBLISHER -> compareBy<HouseholderReportEntry> { publisherKey(it) }.then(byName)
    HouseholderReportSort.LOCATION -> compareBy<HouseholderReportEntry>(
        { normalizePlace(it.person.province) }, { normalizePlace(it.person.cityMunicipality) }, { normalizePlace(it.person.barangay) },
    ).then(byName)
    HouseholderReportSort.DATE_CREATED -> compareBy<HouseholderReportEntry> { it.person.createdAt <= 0 }.thenBy { it.person.createdAt }.then(byName)
    HouseholderReportSort.LAST_VISIT -> compareBy<HouseholderReportEntry> { it.lastVisitDate == null }.thenByDescending { it.lastVisitDate ?: 0L }.then(byName)
}

/** One assigned publisher's part of a report. */
data class PublisherSection(val publisherId: String, val name: String, val entries: List<HouseholderReportEntry>) {
    val counts: StatusCounts by lazy { StatusCounts.of(entries.map { it.person }) }
    val visitCount: Int get() = entries.sumOf { it.visits.size }
}

/** Everything a report shows, already picked and ordered. */
data class HouseholderReportData(
    /** The signed-in person who made the report. */
    val generatedBy: String,
    val generatedAt: Long,
    val scope: HouseholderExportScope,
    val type: HouseholderReportType,
    val sort: HouseholderReportSort,
    /** In report order: by publisher first when [arrangedByPublisher], then by [sort]. */
    val entries: List<HouseholderReportEntry>,
    /** personId -> full name, for "Visited By" / "Recorded By". */
    val names: Map<String, String> = emptyMap(),
    val congregationName: String? = null,
    /** The FS Group of an FS Group officer's report (or the publisher's own group, for the header). */
    val groupName: String? = null,
    /** Made in Group Householder Records: several publishers are arranged publisher by publisher. */
    val groupReport: Boolean = false,
    /** Made in Congregation House Holder Records (a congregation-wide role): headed and named after the congregation. */
    val congregationReport: Boolean = false,
    /** The filters of a Filtered Records report. */
    val filterText: String? = null,
    /** The personId of [generatedBy]: an FS Group officer's own records are tagged "My Records". */
    val generatedById: String? = null,
    /** personId -> Status and Congregation Role, for the House Holder Record with Visit History. */
    val publisherInfo: Map<String, HvPublisherInfo> = emptyMap(),
) {
    val title: String get() = "House Holder Records"

    /** The officer's own section of an FS Group report. */
    fun isMine(s: PublisherSection): Boolean = groupReport && !generatedById.isNullOrBlank() && s.publisherId == generatedById
    val included: StatusCounts by lazy { StatusCounts.of(entries.map { it.person }) }
    val householderCount: Int get() = entries.size
    val withVisits: Boolean get() = type == HouseholderReportType.WITH_VISITS
    val visitCount: Int get() = entries.sumOf { it.visits.size }
    val isEmpty: Boolean get() = entries.isEmpty()

    /** The assigned publishers in report order, each with their householders. */
    val publishers: List<PublisherSection> by lazy {
        entries.groupBy { it.publisherId }.map { (id, list) -> PublisherSection(id, list.first().assignedPublisher, list) }
    }

    /** FS GROUP → ASSIGNED PUBLISHER → HOUSEHOLDER: an FS Group report with more than one publisher. */
    val arrangedByPublisher: Boolean get() = groupReport && publishers.size > 1

    /** The Assigned Publisher line of the header: the one publisher's name, or how many there are. */
    val assignedPublisherText: String
        get() = when (publishers.size) {
            0 -> NOT_RECORDED
            1 -> publishers.single().name
            else -> "${publishers.size} publishers"
        }

    /** Status groups present, in report order. */
    val statuses: List<PipelineStage> get() = reportStages.filter { s -> entries.any { it.person.pipelineStage == s } }
}

/**
 * Builds the report from [picked] (already authorized). A "Householder Records Only" report keeps each householder's
 * visit count and last visit date but leaves the visit entries out.
 */
fun buildHouseholderReport(
    generatedBy: String,
    generatedAt: Long,
    scope: HouseholderExportScope,
    type: HouseholderReportType,
    sort: HouseholderReportSort,
    picked: List<HouseholderReportEntry>,
    names: Map<String, String>,
    congregationName: String? = null,
    groupName: String? = null,
    groupReport: Boolean = false,
    filterText: String? = null,
    generatedById: String? = null,
    publisherInfo: Map<String, HvPublisherInfo> = emptyMap(),
    congregationReport: Boolean = false,
): HouseholderReportData {
    val rows = picked.filter { it.person.pipelineStage in reportStages }.distinctBy { it.person.id }
        .map { if (type == HouseholderReportType.WITH_VISITS) it else it.copy(visits = emptyList()) }
    // "Assigned Publisher" order only exists in an FS Group report; a publisher's own report has one publisher.
    val effectiveSort = if (!groupReport && sort.groupOnly) HouseholderReportSort.NAME else sort
    val severalPublishers = rows.map { it.publisherId }.distinct().size > 1
    val order = if (groupReport && severalPublishers) {
        compareBy<HouseholderReportEntry> { publisherKey(it) }.thenBy { it.publisherId }.then(effectiveSort.comparator())
    } else {
        effectiveSort.comparator()
    }
    return HouseholderReportData(
        generatedBy = generatedBy,
        generatedAt = generatedAt,
        scope = scope,
        type = type,
        sort = effectiveSort,
        entries = rows.sortedWith(order),
        names = names,
        congregationName = congregationName,
        groupName = groupName,
        groupReport = groupReport || congregationReport,
        congregationReport = congregationReport,
        filterText = if (scope == HouseholderExportScope.FILTERED) filterText else null,
        generatedById = generatedById,
        publisherInfo = publisherInfo,
    )
}

// ------------------------------------------------------------------ House Holder Record table

/*
 * The "Householder Records Only" PDF is one compact table, the same in GoPreach and the Ministry Coordinates Tracker:
 * Record Name | Assigned Publisher | Last Visited By | Last Visit | Remarks | Coordinates, one line per record.
 */
const val RECORD_TABLE_TITLE = "HOUSE HOLDER RECORD"
const val RECORD_TABLE_CONTENT = "House Holder Information Only"
val recordTableColumns = listOf("Record Name", "Assigned Publisher", "Last Visited By", "Last Visit", "Remarks", "Coordinates")
const val RECORD_NONE = "None"
const val RECORD_NEVER = "Never"

internal fun recordDateFormat() = SimpleDateFormat("MMM d, yyyy", Locale.ENGLISH)

private fun oneLine(s: String?): String = s.orEmpty().trim().replace(Regex("\\s+"), " ")

/** Who made the latest visit; "None" when the record was never visited. */
fun recordLastVisitedBy(e: HouseholderReportEntry, names: Map<String, String>): String {
    val v = e.lastVisit ?: return if (e.lastVisitDate == null) RECORD_NONE else NOT_RECORDED
    return oneLine(com.emfitsolutions.gopreach.domain.VisitedBy.of(v, names)).ifEmpty { NOT_RECORDED }
}

/** "Jul 18, 2026", or "Never". */
fun recordLastVisit(e: HouseholderReportEntry): String = e.lastVisitDate?.let { recordDateFormat().format(Date(it)) } ?: RECORD_NEVER

/** The latest visit's remarks, else the record's own remarks, on one line; "None" when neither has any. */
fun recordRemarks(e: HouseholderReportEntry): String =
    oneLine(e.lastVisit?.topicDiscussed).ifEmpty { oneLine(e.person.remarks) }.ifEmpty { RECORD_NONE }

/** "16.51691, 121.18729" (five decimals, about one metre), or "None". */
fun recordCoordinates(p: InterestedPerson): String =
    if (hasReportCoordinates(p)) String.format(Locale.US, "%.5f, %.5f", p.gpsLat, p.gpsLng) else RECORD_NONE

/** The Report Owner line: the FS Group of a report with several of its publishers, else the one publisher. */
fun recordOwner(d: HouseholderReportData): String =
    if (d.congregationReport && d.publishers.size > 1) congregationLabel(d)
    else if (d.groupReport && d.publishers.size > 1) d.groupName?.takeIf { it.isNotBlank() } ?: "FS Group"
    else if (d.publishers.isEmpty()) d.generatedBy.ifBlank { NOT_RECORDED } else d.assignedPublisherText

/** The Status Filter line: "All", one status, or the statuses present. */
fun recordStatusFilter(d: HouseholderReportData): String {
    val present = d.statuses
    return when {
        d.scope == HouseholderExportScope.ALL || present.size == reportStages.size -> "All"
        present.isEmpty() -> "None"
        else -> present.joinToString(", ") { it.reportLabel() }
    }
}

// ------------------------------------------------------------------ householder fields

/** One printed label / value pair. [wide] values take the full width of the details block. */
data class ReportField(val label: String, val value: String, val wide: Boolean = false)

private fun String?.orDash(): String = this?.trim()?.takeIf { it.isNotEmpty() } ?: NOT_RECORDED

/**
 * Every existing householder field, in the order the record form shows them. The main fields are always listed (a dash
 * when empty); the optional ones (spouse, children, religion, ...) only when the record has them, so a report is never
 * padded with empty rows. The Assigned Publisher is printed once per householder, never per visit.
 */
fun householderReportFields(e: HouseholderReportEntry): List<ReportField> {
    val p = e.person
    val out = mutableListOf(
        ReportField("Assigned Publisher", e.assignedPublisher),
        ReportField("Status", p.pipelineStage.reportLabel().uppercase(Locale.ROOT)),
        ReportField("Gender", p.gender.reportLabel()),
        ReportField("Age", p.ageYears?.toString().orDash()),
        ReportField("Contact", p.contact.orDash()),
        ReportField("Location", householderLocation(p), wide = true),
        ReportField("Latitude", reportLatitude(p)),
        ReportField("Longitude", reportLongitude(p)),
    )
    val accuracy = p.gpsAccuracy
    if (hasReportCoordinates(p) && accuracy != null && accuracy > 0f) {
        out += ReportField("GPS Accuracy", "± ${Math.round(accuracy)} m")
    }
    out += ReportField("Date Created", if (p.createdAt > 0) formatReportDate(p.createdAt) else NOT_RECORDED)
    out += ReportField("Last Visit Date", e.lastVisitDate?.let { formatReportDate(it) } ?: "No visits recorded")
    out += ReportField("Total Visits", e.visitCount.toString())
    fun optional(label: String, value: String?, wide: Boolean = false) {
        value?.trim()?.takeIf { it.isNotEmpty() }?.let { out += ReportField(label, it, wide) }
    }
    optional("Spouse", p.spouse)
    optional("Children", p.children)
    optional("Religion", p.religion)
    optional("Language", p.language)
    optional("Place of Origin", p.address.ifBlank { p.placeOrigin.orEmpty() }, wide = true)
    optional("Literature Place", p.literaturePlace, wide = true)
    optional("Remarks", p.remarks, wide = true)
    optional("Notes", p.notes, wide = true)
    optional("Visited By", com.emfitsolutions.gopreach.domain.VisitedBy.stored(p.visitedByNames), wide = true)
    return out
}

// ------------------------------------------------------------------ visit fields

/** "Visit 3 — December 4, 2026 — 3:15 PM". Visits are numbered oldest = 1; the report lists the latest first. */
fun visitHeading(v: Visit, number: Int): String =
    "Visit $number — ${formatReportDate(v.visitDate)} — ${formatReportTime(v.visitDate)}"

fun visitOutcomeLabel(v: Visit): String = v.outcome.name.replace('_', ' ')

/** "Not available", or the visit's own "lat, lng". */
fun visitCoordinates(v: Visit): String =
    if (v.hasVisitLocation) "${plainCoordinate(v.visitLat!!)}, ${plainCoordinate(v.visitLng!!)}" else "Not available"

/**
 * Every field a Visit History entry has, in the order the Visit Details dialog shows them. The visit number, date and
 * time are its heading; the householder and the Assigned Publisher are printed above the visits, never repeated here.
 * "Visited By" is who made this visit (the names typed for it, else the publisher recorded with it), which can differ
 * from the Assigned Publisher.
 */
fun visitReportFields(v: Visit, names: Map<String, String>): List<ReportField> {
    val visitor = com.emfitsolutions.gopreach.domain.VisitedBy.of(v, names) ?: NOT_RECORDED
    val out = mutableListOf(
        ReportField("Visit Status", visitOutcomeLabel(v)),
        ReportField("Remarks / Topic Discussed", v.topicDiscussed.orDash()),
        ReportField("Visited By", visitor),
        ReportField("Next Visit (Follow-up)", v.followUpDate?.let { formatReportDateTime(it) } ?: NOT_RECORDED),
        ReportField("Visit Coordinates", visitCoordinates(v)),
    )
    // "Time Consumed" is no longer entered, but an older entry that has it keeps showing it.
    if (v.timeConsumedMinutes > 0) out += ReportField("Time Consumed", timeConsumed(v))
    // Only when someone else logged it for the visitor; otherwise it would repeat "Visited By".
    if (v.createdByPersonId.isNotBlank() && v.createdByPersonId != v.publisherPersonId) {
        out += ReportField("Recorded By", names[v.createdByPersonId] ?: NOT_RECORDED)
    }
    if (v.createdAt > 0) out += ReportField("Date Logged", formatReportDateTime(v.createdAt))
    return out
}

internal fun timeConsumed(v: Visit): String = "%d:%02d".format(v.timeConsumedMinutes / 60, v.timeConsumedMinutes % 60)

// ------------------------------------------------------------------ file names

/** "Solano Central Congregation" ("Congregation" is added when the name lacks it). */
fun congregationLabel(d: HouseholderReportData): String {
    val c = oneLine(d.congregationName)
    return when {
        c.isEmpty() -> "Congregation"
        c.contains("congregation", ignoreCase = true) -> c
        else -> "$c Congregation"
    }
}

/** "Field Service Group 1" for a group "1", "Group 1" or "FS Group 01"; any other name as it is. */
fun groupFileLabel(group: String?): String {
    val g = oneLine(group)
    Regex("""^(?:(?:fs\s*)?group\s*)?(\d+)$""", RegexOption.IGNORE_CASE).find(g)?.let { return "Field Service Group ${it.groupValues[1].toInt()}" }
    return g.ifEmpty { "Field Service Group" }
}

/**
 * The file name of a report (the same names the Ministry Coordinates Tracker gives), e.g.
 *  - "Ephraim M. Fernandez - Householder Records with Visit History.pdf" (one publisher),
 *  - "Ephraim M. Fernandez - Return Visit Householder Records.pdf" (filtered to one status),
 *  - "Field Service Group 1 - Consolidated Householder Records.pdf" (every publisher of the FS Group),
 *  - "Field Service Group 1 - Selected Publishers Householder Records.pdf",
 *  - "Field Service Group 1 - Householder Records.pdf" (several publishers, filtered),
 *  - "Ephraim M. Fernandez - Selected Householder Records.pdf",
 *  - "Ephraim M. Fernandez - JUAN DELA CRUZ Visit History.pdf" (one record).
 * Characters that file systems reject are removed.
 */
fun reportFileName(d: HouseholderReportData, format: HouseholderReportFormat): String {
    val history = if (d.withVisits) " with Visit History" else ""
    val group = if (d.congregationReport) congregationLabel(d) else groupFileLabel(d.groupName)
    val owner = d.generatedBy.ifBlank { "GoPreach" }
    val one = d.publishers.singleOrNull()?.name ?: owner
    val category = if (d.scope == HouseholderExportScope.FILTERED && d.statuses.size == 1) "${d.statuses.single().reportLabel()} " else ""
    val what = "${category}Householder Records$history"
    val several = d.publishers.size > 1
    val base = when {
        d.scope == HouseholderExportScope.SELECTED_HOUSEHOLDERS && d.entries.size == 1 ->
            "${d.entries.single().assignedPublisher} - ${reportName(d.entries.single().person)}${if (d.withVisits) " Visit History" else ""}"
        d.scope == HouseholderExportScope.SELECTED_HOUSEHOLDERS -> if (several) "$group - Selected Householder Records$history" else "$one - Selected Householder Records$history"
        !several -> "$one - $what"
        d.scope == HouseholderExportScope.SELECTED_PUBLISHERS -> "$group - Selected Publishers $what"
        d.groupReport && d.scope == HouseholderExportScope.ALL -> "$group - Consolidated $what"
        else -> "$group - $what"
    }
    return "${safeFileName(base)}.${format.extension}"
}

/** Removes characters that file systems reject; keeps spaces, accented letters, commas, dots, hyphens and apostrophes. */
fun safeFileName(s: String): String {
    val cleaned = s.replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1F]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .replace(Regex("^[.\\s]+|[.\\s]+$"), "")
    return when {
        cleaned.isEmpty() -> "Report"
        cleaned.length > 150 -> cleaned.substring(0, 150).trim()
        else -> cleaned
    }
}

/** "NAME — lat, lng" per householder with a point (just "lat, lng" for a single record), for the preview's Copy Coordinates. */
fun coordinatesForCopy(d: HouseholderReportData): String {
    val withPoint = d.entries.map { it.person }.filter(::hasReportCoordinates)
    if (withPoint.size == 1 && d.entries.size == 1) return reportCoordinates(withPoint.single())
    return withPoint.joinToString("\n") { "${reportName(it)} — ${reportCoordinates(it)}" }
}

/** A short, non-identifying description of an export for the audit log (counts only, never names or places). */
fun auditDescription(d: HouseholderReportData, format: HouseholderReportFormat, destination: String): String =
    "scope=${d.scope.name}, type=${d.type.name}, output=${format.name}, action=$destination, householders=${d.householderCount}, " +
        "publishers=${d.publishers.size}, visits=${d.visitCount}, groupReport=${d.groupReport}"
