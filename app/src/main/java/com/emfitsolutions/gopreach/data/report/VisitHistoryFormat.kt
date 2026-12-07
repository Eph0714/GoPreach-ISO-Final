package com.emfitsolutions.gopreach.data.report

import com.emfitsolutions.gopreach.data.model.AdminRole
import com.emfitsolutions.gopreach.data.model.Group
import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.model.PublisherCategory
import com.emfitsolutions.gopreach.data.model.RecordStatus
import com.emfitsolutions.gopreach.data.model.RegularElderRole
import com.emfitsolutions.gopreach.data.model.RoleAssignment
import com.emfitsolutions.gopreach.data.model.RoleAssignmentStatus
import com.emfitsolutions.gopreach.data.model.RoleType
import com.emfitsolutions.gopreach.data.model.Visit
import com.emfitsolutions.gopreach.data.model.VisitOutcome
import com.emfitsolutions.gopreach.domain.VisitedBy
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToLong

/*
 * Householder Records with Complete Visit History (Householder Records with Visit Records). It follows the reference
 * "HOUSE HOLDER RECORD WITH VISIT HISTORYnow.docx", made more compact and complete. The same rules are in the Ministry
 * Coordinates Tracker's visit_history_format.dart, so both apps print the same report from the same records:
 *
 *   HOUSEHOLDER RECORDS WITH COMPLETE VISIT HISTORY                    (centred, bold, 14 pt, a rule under it)
 *   Congregation · Field Service Group · Assigned Publisher (or the publishers) · Status · Congregation Role ·
 *   Prepared By · Province · Municipality · Barangay · Record Category · Date Generated · Total Householders
 *                                                                      (two columns; a line is left out when unknown)
 *   PUBLISHER 01: EPHRAIM M. FERNANDEZ                                 (a section per publisher, when there are several)
 *   1. Name: EULISIS DANAO                                             (bold)
 *      Classification · Assigned Publisher · Location · Coordinates · Date First Visited · Date Last Visited ·
 *      Days Since Last Visit · Total Visits · Gender · Language · Literature Placed · (filled in: Age, Religion,
 *      Spouse, Children, Place of Origin, Contact, Notes, Remarks)     (two columns)
 *      Visit History
 *      No. | Date | Time | Visit Status | Remarks / Topic | Visited By | Next Visit [| Time Spent]
 *                                                                      (oldest visit first; the header row repeats on
 *                                                                       every page; a long remark wraps, never cut)
 *      - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - -   (a dashed line between householders)
 *      -----------------------No Visit history-----------------------  (a householder without visits)
 *   SUMMARY: Searching · Return Visit · Bible Study · Total Householders · Total Visit History Entries ·
 *            Publishers Included                                       (right-aligned)
 *   footer: the title and date generated · Page X of Y
 *
 * US Letter portrait, half-inch margins, a narrow sans-serif: 10 pt text, 9 pt table, black. Deleted and Recycle Bin
 * records are never in a report (only active records are picked).
 */

const val HV_TITLE = "HOUSEHOLDER RECORDS WITH COMPLETE VISIT HISTORY"
const val HV_FOOTER_TITLE = "Householder Records with Complete Visit History"
const val HV_HISTORY_TITLE = "Visit History"
const val HV_SUMMARY_TITLE = "SUMMARY"
const val HV_NOT_RECORDED = "—"
const val HV_NO_VISITS = "No Visit history"
const val HV_NO_RECORDS = "No householder records."
const val HV_NEVER_VISITED = "Never Visited"

/** The visit table. "Time Spent" is added only when a visit in the report has one (time consumed). */
val hvColumns = listOf("No.", "Date", "Time", "Visit Status", "Remarks / Topic", "Visited By", "Next Visit")
const val HV_TIME_SPENT_COLUMN = "Time Spent"
const val HV_REMARKS_COLUMN = 4

/** Fixed column widths in points; Remarks / Topic (index [HV_REMARKS_COLUMN]) takes the rest of the line. */
val hvFixedWidths = listOf(20f, 50f, 42f, 56f, 0f, 84f, 52f)
const val HV_TIME_SPENT_WIDTH = 40f

fun hvHeader(timeSpent: Boolean): List<String> = hvColumns + if (timeSpent) listOf(HV_TIME_SPENT_COLUMN) else emptyList()

/** The column widths for a table [available] points wide. */
fun hvColumnWidths(available: Float, timeSpent: Boolean): List<Float> {
    val w = (hvFixedWidths + if (timeSpent) listOf(HV_TIME_SPENT_WIDTH) else emptyList()).toMutableList()
    w[HV_REMARKS_COLUMN] = available - w.sum()
    return w
}

/** Columns whose cells are centred (the rest are left-aligned). */
val hvCentredColumns = setOf(0, 1, 2, 6, 7)

/** US Letter portrait in points, half-inch margins. */
const val HV_PAGE_W = 612
const val HV_PAGE_H = 792
const val HV_MARGIN = 36f
const val HV_CONTENT_W = HV_PAGE_W - 2 * HV_MARGIN

/** The householder's details and visit table start this far in (the number and name start at the margin). */
const val HV_INDENT = 18f

const val HV_TITLE_SIZE = 14f
const val HV_SECTION_SIZE = 11f
const val HV_NAME_SIZE = 11f
const val HV_BODY_SIZE = 10f
const val HV_TABLE_SIZE = 9f
const val HV_FOOTER_SIZE = 7.5f

/** A remark longer than this continues on the next row (its other cells blank), so a row is never taller than a page. */
const val HV_CHUNK_CHARS = 1200

private fun oneLine(s: String?): String = s.orEmpty().trim().replace(Regex("\\s+"), " ")

/** A field's value on one line, or "—". */
fun hvValue(s: String?): String {
    val t = oneLine(s)
    return if (t.isEmpty() || t.equals("null", ignoreCase = true)) HV_NOT_RECORDED else t
}

/** The remark on one line, in pieces of at most [HV_CHUNK_CHARS] characters, broken at spaces. Nothing is cut. */
fun hvChunks(s: String?): List<String> {
    var t = oneLine(s)
    if (t.isEmpty()) return listOf(HV_NOT_RECORDED)
    val out = mutableListOf<String>()
    while (t.length > HV_CHUNK_CHARS) {
        var cut = t.lastIndexOf(' ', HV_CHUNK_CHARS)
        if (cut < HV_CHUNK_CHARS / 2) cut = HV_CHUNK_CHARS
        out += t.substring(0, cut).trimEnd()
        t = t.substring(cut).trimStart()
    }
    if (t.isNotEmpty()) out += t
    return out
}

fun hvDate(millis: Long, zone: TimeZone = TimeZone.getDefault()): String =
    SimpleDateFormat("MM/dd/yyyy", Locale.US).apply { timeZone = zone }.format(Date(millis))

fun hvDateTime(millis: Long, zone: TimeZone = TimeZone.getDefault()): String =
    SimpleDateFormat("MM/dd/yyyy hh:mm a", Locale.US).apply { timeZone = zone }.format(Date(millis))

/** "09:43 AM"; a visit saved without a time of day has "—". */
fun hvTime(millis: Long, zone: TimeZone = TimeZone.getDefault()): String {
    val c = Calendar.getInstance(zone).apply { timeInMillis = millis }
    if (c.get(Calendar.HOUR_OF_DAY) == 0 && c.get(Calendar.MINUTE) == 0 && c.get(Calendar.SECOND) == 0) return HV_NOT_RECORDED
    return SimpleDateFormat("hh:mm a", Locale.US).apply { timeZone = zone }.format(Date(millis))
}

private fun midnight(millis: Long, zone: TimeZone): Long = Calendar.getInstance(zone).apply {
    timeInMillis = millis
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

/** "Today", "1 day", "9 days"; "Never Visited" without visits. */
fun hvDaysSince(last: Long?, now: Long, zone: TimeZone = TimeZone.getDefault()): String {
    if (last == null) return HV_NEVER_VISITED
    val days = ((midnight(now, zone) - midnight(last, zone)) / 86_400_000.0).roundToLong()
    return when {
        days <= 0 -> "Today"
        days == 1L -> "1 day"
        else -> "$days days"
    }
}

/** "1:05" (hours:minutes); "—" when not recorded. */
fun hvTimeSpent(minutes: Int): String = if (minutes <= 0) HV_NOT_RECORDED else "%d:%02d".format(minutes / 60, minutes % 60)

/** "Not at Home", "Next Topic", ... (the Ministry Coordinates Tracker's labels). */
fun hvOutcome(o: VisitOutcome): String = when (o) {
    VisitOutcome.NOT_AT_HOME -> "Not at Home"
    VisitOutcome.BUSY -> "Busy"
    VisitOutcome.CALL_AGAIN -> "Call Again"
    VisitOutcome.MOVED_OUT -> "Moved Out"
    VisitOutcome.NEXT_TOPIC -> "Next Topic"
}

/** When the visit was made: its date and time when recorded, else its date. */
fun hvVisitTime(v: Visit): Long = if (v.visitTime > 0L) v.visitTime else v.visitDate

private fun titleCase(raw: String): String =
    raw.split('_').filter { it.isNotEmpty() }.joinToString(" ") { w -> w.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase(Locale.ROOT) } }

/** The publisher's classification ("REGULAR_PUBLISHER" → "Publisher", "AUXILIARY_PIONEER" → "Auxiliary Pioneer"); null when not known. */
fun hvClassification(category: String?): String? {
    val c = category.orEmpty().trim()
    if (c.isEmpty()) return null
    return if (c == "REGULAR_PUBLISHER") "Publisher" else titleCase(c)
}

/** The congregation responsibilities in the order they are printed. App administration (Super Admin, Admin) is left out. */
private val roleOrder = listOf("COORDINATOR_ELDER", "SERVICE_OVERSEER", "SECRETARY", "REGULAR_ELDER", "MINISTERIAL_SERVANT", "CIRCUIT_OVERSEER")
private val notCongregationRoles = setOf("SUPER_ADMIN", "ADMIN_PER_CONGREGATION")

/** "Group Overseer" / "Group Servant" / "Group Assistant" for an FS Group slot (OVERSEER or GROUP_OVERSEER, ...). */
fun hvGroupSlot(slot: String?): String? = when (slot.orEmpty().trim().uppercase(Locale.ROOT).removePrefix("GROUP_")) {
    "OVERSEER" -> "Group Overseer"
    "SERVANT" -> "Group Servant"
    "ASSISTANT" -> "Group Assistant"
    else -> null
}

/**
 * The Congregation Role line: the publisher's responsibilities, then their FS Group slot ("Group Assistant"); "None"
 * when they have neither. An Elder who fills an FS Group slot is printed as that slot only.
 */
fun hvCongregationRole(adminRoles: Iterable<String>, groupSlot: String?): String {
    val slot = hvGroupSlot(groupSlot)
    val roles = adminRoles.map { it.trim().uppercase(Locale.ROOT) }
        .filter { it.isNotEmpty() && it !in notCongregationRoles && !(slot != null && it == "REGULAR_ELDER") }
        .toSet()
    val ordered = roleOrder.filter { it in roles } + roles.filter { it !in roleOrder }.sorted()
    val labels = ordered.map(::titleCase) + listOfNotNull(slot)
    return if (labels.isEmpty()) "None" else labels.joinToString(", ")
}

/** What the report prints for one publisher: Status (null when there is no classification) and Congregation Role. */
data class HvPublisherInfo(val status: String?, val role: String)

/**
 * [personId]'s Status and Congregation Role from the active role assignments and the FS Groups: the `PUBLISHER:`
 * classification, the `ADMIN:` responsibilities and the FS Group slot (the group's overseer / servant / assistant, else
 * the slot of their Elder assignment).
 */
fun hvPublisherInfo(personId: String, assignments: List<RoleAssignment>, groups: List<Group>): HvPublisherInfo {
    var category: PublisherCategory? = null
    val admin = mutableListOf<String>()
    var elderSlot: RegularElderRole? = null
    assignments.filter { it.personId == personId && it.status == RoleAssignmentStatus.ACTIVE }.forEach { a ->
        when (val t = a.resolvedRoleTypeOrNull()) {
            is RoleType.Publisher -> category = t.category
            is RoleType.Admin -> {
                admin += t.role.name
                if (t.role == AdminRole.REGULAR_ELDER && a.groupId != null) a.regularElderRole?.let { elderSlot = it }
            }
            null -> Unit
        }
    }
    val slot = groups.filter { it.status == RecordStatus.ACTIVE }.firstNotNullOfOrNull { g ->
        when (personId) {
            g.overseerPersonId -> "OVERSEER"
            g.servantPersonId -> "SERVANT"
            g.assistantPersonId -> "ASSISTANT"
            else -> null
        }
    } ?: elderSlot?.name
    return HvPublisherInfo(hvClassification(category?.name), hvCongregationRole(admin, slot))
}

/** One "Label: value" of the header or of a householder. A [wide] one takes the whole line; [link] makes the value a Google Maps link. */
data class HvDetail(val label: String, val value: String, val wide: Boolean = false, val link: String? = null) {
    override fun toString(): String = "$label: $value"
}

/**
 * One householder of the report: the record, its assigned publisher and its visits, oldest first. [recorded], [first]
 * and [last] are every visit the record has, the first and the latest of them, when the report lists only some; by
 * default they follow [visits].
 */
class HvEntry(
    val person: InterestedPerson,
    visits: List<Visit>,
    val publisher: String = "",
    val publisherId: String? = null,
    recorded: Int? = null,
    first: Long? = null,
    last: Long? = null,
) {
    val visits: List<Visit> = visits.sortedWith(compareBy<Visit> { hvVisitTime(it) }.thenBy { it.createdAt })
    val recorded: Int = recorded ?: visits.size
    val firstVisit: Long? = first ?: this.visits.firstOrNull()?.let { hvVisitTime(it) }
    val lastVisit: Long? = last ?: this.visits.lastOrNull()?.let { hvVisitTime(it) }

    val name: String get() = reportName(person)

    /** "16.519284, 121.181562" or "—". */
    val coordinates: String get() = hhrCoordinates(person.gpsLat, person.gpsLng)
    val mapsUrl: String? get() = hhrMapsUrl(person.gpsLat, person.gpsLng)

    val hasTimeSpent: Boolean get() = visits.any { it.timeConsumedMinutes > 0 }

    /** "3", or "2 listed of 3" when only some of the visits are in the report. */
    val totalVisits: String get() = if (visits.size == recorded) "$recorded" else "${visits.size} listed of $recorded"

    /** Everything the record holds, in the form's order; the optional fields only when filled in. */
    fun details(now: Long, zone: TimeZone = TimeZone.getDefault()): List<HvDetail> {
        val p = person
        val place = listOf(p.province, p.cityMunicipality, p.barangay).map(::oneLine).filter { it.isNotEmpty() }.joinToString(", ")
        return buildList {
            add(HvDetail("Classification", p.pipelineStage.reportLabel()))
            if (publisher.isNotEmpty()) add(HvDetail("Assigned Publisher", publisher))
            add(HvDetail("Location", hvValue(place), wide = true))
            add(HvDetail("Coordinates", coordinates, wide = true, link = mapsUrl))
            add(HvDetail("Date First Visited", firstVisit?.let { hvDate(it, zone) } ?: HV_NEVER_VISITED))
            add(HvDetail("Date Last Visited", lastVisit?.let { hvDate(it, zone) } ?: HV_NEVER_VISITED))
            add(HvDetail("Days Since Last Visit", hvDaysSince(lastVisit, now, zone)))
            add(HvDetail("Total Visits", totalVisits))
            add(HvDetail("Gender", hvValue(hhrGender(p.gender))))
            add(HvDetail("Language", hvValue(p.language)))
            add(HvDetail("Literature Placed", hvValue(p.literaturePlace)))
            listOf(
                Triple("Age", p.ageYears?.toString(), false),
                Triple("Religion", p.religion, false),
                Triple("Spouse", p.spouse, false),
                Triple("Children", p.children, false),
                Triple("Place of Origin", p.placeOrigin?.takeIf { it.isNotBlank() } ?: p.address, false),
                Triple("Contact", p.contact, false),
                Triple("Notes", p.notes, true),
                Triple("Remarks", p.remarks, true),
            ).forEach { (label, value, wide) -> oneLine(value).takeIf { it.isNotEmpty() }?.let { add(HvDetail(label, it, wide)) } }
        }
    }

    /**
     * One table row per visit, oldest first: No. | Date | Time | Visit Status | Remarks / Topic | Visited By |
     * Next Visit [| Time Spent]. A very long remark continues on the rows under it.
     */
    fun rows(names: Map<String, String>, timeSpent: Boolean, zone: TimeZone = TimeZone.getDefault()): List<List<String>> =
        visits.flatMapIndexed { n, v ->
            val t = hvVisitTime(v)
            hvChunks(v.topicDiscussed).mapIndexed { i, part ->
                if (i == 0) {
                    listOf(
                        "${n + 1}", hvDate(t, zone), hvTime(t, zone), hvOutcome(v.outcome), part,
                        hvValue(VisitedBy.of(v, names)), v.followUpDate?.let { hvDate(it, zone) } ?: HV_NOT_RECORDED,
                    ) + if (timeSpent) listOf(hvTimeSpent(v.timeConsumedMinutes)) else emptyList()
                } else {
                    listOf("", "", "", "", part, "", "") + if (timeSpent) listOf("") else emptyList()
                }
            }
        }
}

/**
 * One part of the report: "PUBLISHER 01: NAME" with its lines (Status, Congregation Role) and its householders.
 * [heading] is null when the report has one publisher only.
 */
class HvSection(val heading: String?, val entries: List<HvEntry>, val lines: List<Pair<String, String>> = emptyList())

/** Everything the report shows. */
class HvReport(
    val date: Long,
    val sections: List<HvSection>,
    val congregation: String? = null,
    val group: String? = null,
    /** The Publishers line of a report of several publishers ("All Field Service Group Publishers (8)"). */
    val publisherLine: String? = null,
    /** The officer who made an FS Group report. */
    val preparedBy: String? = null,
    /** The chosen Province / Municipality / Barangay; null = the one all records share, else "All". */
    val province: String? = null,
    val municipality: String? = null,
    val barangay: String? = null,
    /** "All Records", "Return Visit", ... */
    val category: String? = null,
    /** The one publisher of a personal report, with what GoPreach says they are. */
    val singlePublisher: Pair<String, HvPublisherInfo?>? = null,
    /** A note when the report may not be complete. */
    val note: String? = null,
    val names: Map<String, String> = emptyMap(),
) {
    val entries: List<HvEntry> get() = sections.flatMap { it.entries }
    val people: List<InterestedPerson> get() = entries.map { it.person }
    val householderCount: Int get() = entries.size
    val visitEntries: Int get() = entries.sumOf { it.visits.size }
    val publisherCount: Int get() = entries.map { it.publisherId ?: it.publisher }.toSet().size
    val timeSpent: Boolean get() = entries.any { it.hasTimeSpent }

    /** The header, two columns; a line is left out when it is not known. */
    fun headerLines(zone: TimeZone = TimeZone.getDefault()): List<HvDetail> {
        val all = people
        val c = oneLine(congregation)
        val g = hhrGroupName(group)
        return buildList {
            if (c.isNotEmpty()) add(HvDetail("Congregation", c))
            if (g != "—") add(HvDetail("Field Service Group", g))
            val one = singlePublisher
            if (one != null) {
                add(HvDetail("Assigned Publisher", one.first))
                one.second?.status?.let { add(HvDetail("Status", it)) }
                one.second?.let { add(HvDetail("Congregation Role", it.role)) }
            } else if (publisherLine != null) {
                add(HvDetail("Publishers", publisherLine))
            }
            oneLine(preparedBy).takeIf { it.isNotEmpty() }?.let { add(HvDetail("Prepared By", it)) }
            add(HvDetail("Province", province ?: hhrCommonPlace(all.map { it.province })))
            add(HvDetail("Municipality", municipality ?: hhrCommonPlace(all.map { it.cityMunicipality })))
            add(HvDetail("Barangay", barangay ?: hhrCommonPlace(all.map { it.barangay })))
            add(HvDetail("Record Category", category ?: "All Records"))
            add(HvDetail("Date Generated", hvDateTime(date, zone)))
            add(HvDetail("Total Householders", "${all.size}"))
        }
    }

    /** The SUMMARY at the end: what this report holds. */
    val summaryLines: List<Pair<String, String>>
        get() {
            val all = people
            fun n(s: PipelineStage) = all.count { it.pipelineStage == s }
            return buildList {
                add("Searching" to "${n(PipelineStage.SEARCHING)}")
                add("Return Visit" to "${n(PipelineStage.RETURN_VISIT)}")
                add("Bible Study" to "${n(PipelineStage.BIBLE_STUDY)}")
                add("Total Householders" to "${all.size}")
                add("Total Visit History Entries" to "$visitEntries")
                if (publisherCount > 1) add("Publishers Included" to "$publisherCount")
            }
        }

    /** The footer's left part. */
    fun footer(zone: TimeZone = TimeZone.getDefault()): String = "$HV_FOOTER_TITLE · Generated ${hvDateTime(date, zone)}"
}

/**
 * The report of [d] with its visits: a section per publisher when there are several ("PUBLISHER 01: NAME", with their
 * Status and Congregation Role), in the order and with the householder order the report was built with.
 */
fun visitHistoryOf(d: HouseholderReportData): HvReport {
    val pubs = d.publishers
    val several = pubs.size > 1
    fun info(id: String) = d.publisherInfo[id]
    val sections = pubs.mapIndexed { i, s ->
        val name = s.name.uppercase(Locale.ROOT)
        HvSection(
            if (several) "PUBLISHER %02d: %s".format(i + 1, name) else null,
            s.entries.map { HvEntry(it.person, it.visits, publisher = name, publisherId = s.publisherId, recorded = it.visitCount, last = hhrLastVisitTime(it)) },
            if (several) listOfNotNull(info(s.publisherId)?.status?.let { "Status" to it }, info(s.publisherId)?.let { "Congregation Role" to it.role }) else emptyList(),
        )
    }
    val one = pubs.singleOrNull()
    val single = if (several) null else (one?.name ?: d.generatedBy).uppercase(Locale.ROOT).ifBlank { HV_NOT_RECORDED } to info(one?.publisherId ?: d.generatedById.orEmpty())
    val line = if (!several) null else when {
        d.congregationReport && d.scope == HouseholderExportScope.ALL -> "All Congregation Publishers (${pubs.size})"
        d.groupReport && d.scope == HouseholderExportScope.ALL -> "All Field Service Group Publishers (${pubs.size})"
        d.scope == HouseholderExportScope.SELECTED_PUBLISHERS -> "Selected Publishers (${pubs.size})"
        else -> "${pubs.size} publishers"
    }
    val category = if (d.scope == HouseholderExportScope.FILTERED && d.statuses.size == 1) d.statuses.single().reportLabel() else "All Records"
    return HvReport(
        date = d.generatedAt,
        sections = sections,
        congregation = d.congregationName,
        // A congregation report spans every FS Group: no one group is named.
        group = if (d.congregationReport) null else d.groupName,
        publisherLine = line,
        preparedBy = if (d.groupReport) d.generatedBy else null,
        category = category,
        singlePublisher = single,
        names = d.names,
    )
}
