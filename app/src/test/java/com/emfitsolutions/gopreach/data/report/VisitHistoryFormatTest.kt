package com.emfitsolutions.gopreach.data.report

import com.emfitsolutions.gopreach.data.model.Gender
import com.emfitsolutions.gopreach.data.model.Group
import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.model.RegularElderRole
import com.emfitsolutions.gopreach.data.model.RoleAssignment
import com.emfitsolutions.gopreach.data.model.RoleAssignmentStatus
import com.emfitsolutions.gopreach.data.model.Visit
import com.emfitsolutions.gopreach.data.model.VisitOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** The same cases as the Ministry Coordinates Tracker's test/visit_history_format_test.dart: both apps must print the same values. */
class VisitHistoryFormatTest {

    private val zone: TimeZone = TimeZone.getTimeZone("Asia/Manila")

    private fun at(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0): Long =
        Calendar.getInstance(zone).apply { clear(); set(y, m - 1, d, h, min) }.timeInMillis

    private val now = at(2026, 12, 7, 10)

    private fun person(name: String, stage: PipelineStage, lat: Double? = 16.519284, lng: Double? = 121.181562, language: String? = null, gender: Gender? = null) =
        InterestedPerson(
            id = name, name = name, pipelineStage = stage, publisherPersonId = "pub1", gender = gender, language = language,
            province = "Nueva Vizcaya", cityMunicipality = "Solano", barangay = "Quirino", gpsLat = lat, gpsLng = lng,
        )

    private fun visit(id: String, time: Long, o: VisitOutcome, remarks: String, by: String) =
        Visit(id = id, interestedPersonId = "x", visitDate = time, visitTime = time, outcome = o, topicDiscussed = remarks, visitedByNames = by, publisherPersonId = "pub1")

    @Test
    fun theTitleColumnsWidthsIndentsAndDashedLinesAreExactlyTheTemplates() {
        assertEquals("HOUSE HOLDER RECORD WITH VISIT HISTORY", HV_TITLE)
        assertEquals("Visit History", HV_HISTORY_TITLE)
        assertEquals(listOf("Date", "Time", "Visit Status", "Remarks/ Topic", "Visited By"), hvColumns)
        assertEquals(listOf(1418, 1559, 3725, 2016, 1935), hvColumnTwips)
        assertTrue(HV_TABLE_INDENT + hvColumnPoints.sum() <= 7.5f * 72)
        assertEquals(7.1f, HV_INDENT, 1e-4f)
        assertEquals(-10.9f, HV_NUMBER_INDENT, 1e-4f)
        assertEquals("-".repeat(33), hvDashLine(100f, 3f))
        assertEquals("-".repeat(15) + "No Visit history" + "-".repeat(15), hvNoVisitsLine(100f, 2f, 40f))
        assertEquals(612, HV_PAGE_W)
        assertEquals(792, HV_PAGE_H)
    }

    @Test
    fun datesTimesCountsAndHowLongAgo() {
        assertEquals("11/07/2026", hvDate(at(2026, 11, 7, 11, 15), zone))
        assertEquals("09:43 AM", hvTime(at(2026, 11, 28, 9, 43), zone))
        assertEquals("03:05 PM", hvTime(at(2026, 11, 28, 15, 5), zone))
        assertEquals("—", hvTime(at(2026, 11, 28), zone))
        assertEquals("9 days ago", hvLastVisited(at(2026, 11, 28, 9, 43), now, zone))
        assertEquals("1 day ago", hvLastVisited(at(2026, 12, 6, 20), now, zone))
        assertEquals("Today", hvLastVisited(at(2026, 12, 7, 8), now, zone))
        assertEquals("Never Visited", hvLastVisited(null, now, zone))
        assertEquals("—", hvValue("  "))
        assertEquals("Ilocano and Tagalog", hvValue(" Ilocano  and  Tagalog "))
        assertEquals(listOf("—"), hvChunks(""))
        assertEquals(listOf("Lesson 1 page 3"), hvChunks("Lesson 1\n  page  3"))
        val long = (0 until 120).joinToString(" ") { "word$it" }
        val parts = hvChunks(long)
        assertTrue(parts.size > 1)
        assertTrue(parts.all { it.length <= HV_CHUNK_CHARS })
        assertEquals(long, parts.joinToString(" "))
        assertEquals("Not at Home", hvOutcome(VisitOutcome.NOT_AT_HOME))
        assertEquals("Next Topic", hvOutcome(VisitOutcome.NEXT_TOPIC))
    }

    @Test
    fun statusAndCongregationRole() {
        assertEquals("Auxiliary Pioneer", hvClassification("AUXILIARY_PIONEER"))
        assertEquals("Publisher", hvClassification("REGULAR_PUBLISHER"))
        assertEquals("Special Pioneer", hvClassification("SPECIAL_PIONEER"))
        assertNull(hvClassification(null))
        assertEquals("Group Assistant", hvCongregationRole(emptyList(), "ASSISTANT"))
        assertEquals("Group Overseer", hvCongregationRole(listOf("REGULAR_ELDER"), "OVERSEER"))
        assertEquals("Regular Elder", hvCongregationRole(listOf("REGULAR_ELDER"), null))
        assertEquals("Ministerial Servant, Group Servant", hvCongregationRole(listOf("MINISTERIAL_SERVANT"), "GROUP_SERVANT"))
        assertEquals("Coordinator Elder, Secretary", hvCongregationRole(listOf("SECRETARY", "COORDINATOR_ELDER", "SUPER_ADMIN"), null))
        assertEquals("None", hvCongregationRole(listOf("ADMIN_PER_CONGREGATION"), null))
        assertEquals("None", hvCongregationRole(emptyList(), null))

        // From GoPreach's own role assignments and FS Groups.
        val assignments = listOf(
            RoleAssignment(id = "1", personId = "ana", roleType = "PUBLISHER:AUXILIARY_PIONEER"),
            RoleAssignment(id = "2", personId = "ana", roleType = "ADMIN:MINISTERIAL_SERVANT"),
            RoleAssignment(id = "3", personId = "ben", roleType = "ADMIN:REGULAR_ELDER", groupId = "g1", regularElderRole = RegularElderRole.GROUP_OVERSEER),
            RoleAssignment(id = "4", personId = "ben", roleType = "PUBLISHER:REGULAR_PUBLISHER"),
            RoleAssignment(id = "5", personId = "cy", roleType = "PUBLISHER:REGULAR_PIONEER", status = RoleAssignmentStatus.INACTIVE),
            RoleAssignment(id = "6", personId = "cy", roleType = "not a role"),
        )
        val groups = listOf(Group(id = "g1", name = "Group 5", assistantPersonId = "ana"))
        assertEquals(HvPublisherInfo("Auxiliary Pioneer", "Ministerial Servant, Group Assistant"), hvPublisherInfo("ana", assignments, groups))
        assertEquals(HvPublisherInfo("Publisher", "Group Overseer"), hvPublisherInfo("ben", assignments, groups))
        assertEquals(HvPublisherInfo(null, "None"), hvPublisherInfo("cy", assignments, groups))
    }

    @Test
    fun aHouseholderDetailsVisitsLatestFirstCountAndLastVisit() {
        val p = person("Juana Dela Rosa", PipelineStage.BIBLE_STUDY, language = "Ilocano", gender = Gender.FEMALE)
        val e = HvEntry(p, listOf(
            visit("a", at(2026, 11, 7, 11, 15), VisitOutcome.NEXT_TOPIC, "Introduced the brochure", "Ana and Ben"),
            visit("b", at(2026, 11, 28, 9, 43), VisitOutcome.NEXT_TOPIC, "Lesson 1", "Ana and Ben"),
            visit("c", at(2026, 11, 21, 10, 40), VisitOutcome.NOT_AT_HOME, "Went to church", "Ana"),
        ))
        assertEquals(listOf(
            "Status" to "Bible Study",
            "Location" to "Nueva Vizcaya, Solano, Quirino",
            "Coordinates" to "16.519284, 121.181562",
            "Gender" to "Female",
            "Language" to "Ilocano",
            "Literature Placed" to "—",
        ), e.details)
        assertEquals(listOf(
            listOf("11/28/2026", "09:43 AM", "Next Topic", "Lesson 1", "Ana and Ben"),
            listOf("11/21/2026", "10:40 AM", "Not at Home", "Went to church", "Ana"),
            listOf("11/07/2026", "11:15 AM", "Next Topic", "Introduced the brochure", "Ana and Ben"),
        ), e.rows(emptyMap(), zone))
        assertEquals("Visit count: 3", e.visitCountLine)
        assertEquals("Last Visited: 9 days ago", e.lastVisitedLine(now, zone))
        assertEquals("https://www.google.com/maps/search/?api=1&query=16.519284,121.181562", e.mapsUrl)

        val some = HvEntry(p, e.visits.take(2), recorded = 3)
        assertEquals("Visit count: 2 of 3", some.visitCountLine)
        val none = HvEntry(person("Pedro Ramos", PipelineStage.SEARCHING, lat = null, lng = null), emptyList())
        assertTrue(none.rows(emptyMap(), zone).isEmpty())
        assertEquals("Coordinates" to "—", none.details[2])
        assertEquals("Last Visited: Never Visited", none.lastVisitedLine(now, zone))
    }

    @Test
    fun headerLinesAndSummary() {
        val a = HvEntry(person("Juana Dela Rosa", PipelineStage.BIBLE_STUDY), emptyList())
        val b = HvEntry(person("Carlo Reyes", PipelineStage.BIBLE_STUDY), emptyList())
        val one = HvReport(now, "Group 5", listOf(HvBlock("ANA M. REYES", listOf(a, b), "Auxiliary Pioneer", "Group Assistant")))
        assertEquals(listOf(
            "Date" to "12/07/2026",
            "Assigned Publisher" to "ANA M. REYES",
            "Status" to "Auxiliary Pioneer",
            "Congregation Role" to "Group Assistant",
            "Field Service Group" to "Group 5",
            "Province" to "Nueva Vizcaya",
            "Municipality" to "Solano",
            "Barangay" to "Quirino",
        ), one.headerLines(zone))
        assertEquals(listOf("Searching: 0", "Return Visit: 0", "Bible Study: 2"), hvSummaryLines(one.people))
        assertEquals(listOf("Assigned Publisher" to "BEN CRUZ"), HvBlock("BEN CRUZ", emptyList()).publisherLines)
        val group = HvReport(now, "Group 5", one.blocks, consolidated = true)
        assertFalse(group.headerLines(zone).any { it.first == "Assigned Publisher" })
    }

    @Test
    fun theReportWithVisitRecordsUsesThisLayoutWithEachPublishersStatusAndRole() {
        val p = person("Juana Dela Rosa", PipelineStage.RETURN_VISIT)
        val v = visit("a", at(2026, 11, 28, 9, 43), VisitOutcome.NEXT_TOPIC, "Lesson 1", "Ana")
        val d = buildHouseholderReport(
            generatedBy = "Ana M. Reyes", generatedAt = now, scope = HouseholderExportScope.ALL, type = HouseholderReportType.WITH_VISITS,
            sort = HouseholderReportSort.NAME,
            picked = householderEntries(listOf(p), mapOf(p.id to listOf(v)), mapOf("pub1" to "Ana M. Reyes")),
            names = mapOf("pub1" to "Ana M. Reyes"), groupName = "5", generatedById = "pub1",
            publisherInfo = mapOf("pub1" to HvPublisherInfo("Regular Pioneer", "None")),
        )
        val r = visitHistoryOf(d)
        assertFalse(r.consolidated)
        assertEquals(listOf(
            "Date" to "12/07/2026",
            "Assigned Publisher" to "ANA M. REYES",
            "Status" to "Regular Pioneer",
            "Congregation Role" to "None",
            "Field Service Group" to "Group 5",
        ), r.headerLines(zone).take(5))
        assertEquals(listOf("11/28/2026", "09:43 AM", "Next Topic", "Lesson 1", "Ana"), r.entries.single().rows(r.names, zone).single())
    }
}
