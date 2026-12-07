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

/*
 * The House Holder Record with Visit History report (Householder Records with Visit Records), exactly as the reference
 * "HOUSE HOLDER RECORD WITH VISIT HISTORYnow.docx" lays it out. The same rules are in the Ministry Coordinates
 * Tracker's visit_history_format.dart, so both apps print the same report from the same records:
 *
 *   HOUSE HOLDER RECORD WITH VISIT HISTORY          (centred, bold, 14 pt)
 *   Date: 12/07/2026
 *   Assigned Publisher: EPHRAIM FERNANDEZ           (bold)
 *   Status: Auxiliary Pioneer                       (the publisher's classification)
 *   Congregation Role: Group Assistant
 *   Field Service Group: FS GROUP 5
 *   Province: … / Municipality: … / Barangay: …
 *
 * 1. Name: EULISIS DANAO                            (bold; the number hangs in the margin)
 *    Status / Location / Coordinates / Gender / Language / Literature Placed
 *
 *    Visit History                                  (bold)
 *    Date | Time | Visit Status | Remarks/ Topic | Visited By     (a plain grid, every cell centred, latest visit first)
 *    Visit count: 3
 *    Last Visited: 9 days ago
 *    ----------------------------------------------------------   (a line of dashes between householders)
 *
 *    -----------------------No Visit history-----------------------   (a householder without visits)
 *
 *                                                          SUMMARY:   (right-aligned)
 *                                    Searching / Return Visit / Bible Study
 *
 * US Letter, portrait, half-inch margins, a narrow sans-serif at 12 pt in black, single line spacing; the details,
 * table and lines are 0.1" in. In an FS Group report of several publishers the Assigned Publisher / Status /
 * Congregation Role lines head each publisher's records instead. Status and Congregation Role are printed only when
 * they are known.
 */

const val HV_TITLE = "HOUSE HOLDER RECORD WITH VISIT HISTORY"
const val HV_HISTORY_TITLE = "Visit History"
val hvColumns = listOf("Date", "Time", "Visit Status", "Remarks/ Topic", "Visited By")

/** The column widths in twentieths of a point, exactly as the template's table. */
val hvColumnTwips = listOf(1418, 1559, 3725, 2016, 1935)
val hvColumnPoints: List<Float> get() = hvColumnTwips.map { it / 20f }

/** The householder's name, details, Visit History, counts and dashed lines start 142 twips in (the template's indent). */
const val HV_INDENT = 142 / 20f

/** The table starts 137 twips in (the template's table indent). */
const val HV_TABLE_INDENT = 137 / 20f

/** The list number hangs a quarter inch left of the name (Word's 360-twip hanging indent), into the margin. */
const val HV_NUMBER_INDENT = (142 - 360) / 20f

/** US Letter, portrait, in points. */
const val HV_PAGE_W = 612
const val HV_PAGE_H = 792

const val HV_FONT_SIZE = 12f
const val HV_TITLE_SIZE = 14f
const val HV_NOT_RECORDED = "—"
const val HV_NO_VISITS = "No Visit history"
const val HV_SUMMARY_TITLE = "SUMMARY:"

/** The blank lines between the header and the first householder. */
const val HV_BLANK_LINES_AFTER_HEADER = 3

/** "-----…" as many dashes as fill [width] points, each [dash] points wide. */
fun hvDashLine(width: Float, dash: Float): String = "-".repeat((width / dash).toInt().coerceIn(3, 1000))

/** "-----No Visit history-----": the words in the middle of a line of dashes [width] points wide. */
fun hvNoVisitsLine(width: Float, dash: Float, textWidth: Float): String {
    val side = "-".repeat(((width - textWidth) / 2 / dash).toInt().coerceIn(3, 1000))
    return side + HV_NO_VISITS + side
}

private fun oneLine(s: String?): String = s.orEmpty().trim().replace(Regex("\\s+"), " ")

/** A field's value on one line, or "—". */
fun hvValue(s: String?): String {
    val t = oneLine(s)
    return if (t.isEmpty() || t.equals("null", ignoreCase = true)) HV_NOT_RECORDED else t
}

/** A table cell on one line, or "—". Very long text ends in "…" so a row fits on a page. */
fun hvCell(s: String?): String {
    val t = oneLine(s)
    return if (t.isEmpty()) HV_NOT_RECORDED else hhrCell(t)
}

/**
 * A remark longer than this continues on the next row of the table (its other cells blank), so that a row is never
 * taller than a page and nothing is cut.
 */
const val HV_CHUNK_CHARS = 300

/** The remark on one line, in pieces of at most [HV_CHUNK_CHARS] characters, broken at spaces. */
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

/** "09:43 AM"; a visit saved without a time of day has "—". */
fun hvTime(millis: Long, zone: TimeZone = TimeZone.getDefault()): String {
    val c = Calendar.getInstance(zone).apply { timeInMillis = millis }
    if (c.get(Calendar.HOUR_OF_DAY) == 0 && c.get(Calendar.MINUTE) == 0 && c.get(Calendar.SECOND) == 0) return HV_NOT_RECORDED
    return SimpleDateFormat("hh:mm a", Locale.US).apply { timeZone = zone }.format(Date(millis))
}

/** "9 days ago" / "Today" / "Never Visited". */
fun hvLastVisited(last: Long?, now: Long, zone: TimeZone = TimeZone.getDefault()): String =
    if (last == null) HHR_NEVER_VISITED else hhrElapsed(last, now, zone)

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

/** The summary lines under the records. */
fun hvSummaryLines(people: List<InterestedPerson>): List<String> {
    fun n(s: PipelineStage) = people.count { it.pipelineStage == s }
    return listOf(
        "Searching: ${n(PipelineStage.SEARCHING)}",
        "Return Visit: ${n(PipelineStage.RETURN_VISIT)}",
        "Bible Study: ${n(PipelineStage.BIBLE_STUDY)}",
    )
}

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

/**
 * One householder of the report: the record and its visits, latest first. [recorded] and [last] are every visit the
 * record has and the latest of them, when the report shows only some; by default they follow [visits].
 */
class HvEntry(val person: InterestedPerson, visits: List<Visit>, recorded: Int? = null, last: Long? = null) {
    val visits: List<Visit> = visits.sortedWith(compareByDescending<Visit> { hvVisitTime(it) }.thenByDescending { it.createdAt })
    val recorded: Int = recorded ?: visits.size
    val lastVisit: Long? = last ?: this.visits.firstOrNull()?.let { hvVisitTime(it) }

    /** "Visit count: 3", or "Visit count: 2 of 3" when only some of the visits are listed. */
    val visitCountLine: String get() = "Visit count: " + if (visits.size == recorded) "$recorded" else "${visits.size} of $recorded"

    fun lastVisitedLine(now: Long, zone: TimeZone = TimeZone.getDefault()): String = "Last Visited: ${hvLastVisited(lastVisit, now, zone)}"

    /** "16.519284, 121.181562" or "—". */
    val coordinates: String get() = hhrCoordinates(person.gpsLat, person.gpsLng)
    val mapsUrl: String? get() = hhrMapsUrl(person.gpsLat, person.gpsLng)

    /** Status, Location, Coordinates, Gender, Language, Literature Placed. */
    val details: List<Pair<String, String>>
        get() = listOf(
            "Status" to person.pipelineStage.reportLabel(),
            "Location" to hvValue(listOf(person.province, person.cityMunicipality, person.barangay).map(::oneLine).filter { it.isNotEmpty() }.joinToString(", ")),
            "Coordinates" to coordinates,
            "Gender" to hvValue(hhrGender(person.gender)),
            "Language" to hvValue(person.language),
            "Literature Placed" to hvValue(person.literaturePlace),
        )

    /** One table row per visit: Date | Time | Visit Status | Remarks / Topic | Visited By. A long remark continues on the rows under it. */
    fun rows(names: Map<String, String>, zone: TimeZone = TimeZone.getDefault()): List<List<String>> = visits.flatMap { v ->
        val t = hvVisitTime(v)
        hvChunks(v.topicDiscussed).mapIndexed { i, part ->
            if (i == 0) listOf(hvDate(t, zone), hvTime(t, zone), hvOutcome(v.outcome), part, hvCell(VisitedBy.of(v, names)))
            else listOf("", "", "", part, "")
        }
    }
}

/** One publisher's records: their name (in capitals), their Status and Congregation Role when known, and their householders. */
class HvBlock(val publisher: String, val entries: List<HvEntry>, val status: String? = null, val role: String? = null) {
    val publisherLines: List<Pair<String, String>>
        get() = buildList {
            add("Assigned Publisher" to publisher)
            status?.let { add("Status" to it) }
            role?.let { add("Congregation Role" to it) }
        }
}

/** Everything the report shows. */
class HvReport(
    val date: Long,
    val group: String,
    val blocks: List<HvBlock>,
    /** An FS Group report of several publishers: the publisher lines head each one's records. */
    val consolidated: Boolean = false,
    val names: Map<String, String> = emptyMap(),
) {
    val entries: List<HvEntry> get() = blocks.flatMap { it.entries }
    val people: List<InterestedPerson> get() = entries.map { it.person }

    fun headerLines(zone: TimeZone = TimeZone.getDefault()): List<Pair<String, String>> {
        val all = people
        return buildList {
            add("Date" to hvDate(date, zone))
            if (!consolidated) blocks.firstOrNull()?.let { addAll(it.publisherLines) }
            add("Field Service Group" to group)
            add("Province" to hhrCommonPlace(all.map { it.province }))
            add("Municipality" to hhrCommonPlace(all.map { it.cityMunicipality }))
            add("Barangay" to hhrCommonPlace(all.map { it.barangay }))
        }
    }
}

/** The report of [d] with its visits: one block per publisher (an FS Group report of several is consolidated). */
fun visitHistoryOf(d: HouseholderReportData): HvReport {
    val sections = d.publishers
    fun info(id: String) = d.publisherInfo[id]
    val blocks = if (sections.isEmpty()) {
        listOf(HvBlock(d.generatedBy.uppercase(Locale.ROOT).ifBlank { "—" }, emptyList(), info(d.generatedById.orEmpty())?.status, info(d.generatedById.orEmpty())?.role))
    } else {
        sections.map { s ->
            HvBlock(
                s.name.uppercase(Locale.ROOT),
                s.entries.map { HvEntry(it.person, it.visits, recorded = it.visitCount, last = hhrLastVisitTime(it)) },
                info(s.publisherId)?.status,
                info(s.publisherId)?.role,
            )
        }
    }
    return HvReport(d.generatedAt, hhrGroupName(d.groupName), blocks, consolidated = blocks.size > 1, names = d.names)
}
