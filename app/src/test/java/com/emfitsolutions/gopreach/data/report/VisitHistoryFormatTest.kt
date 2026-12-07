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
import java.io.ByteArrayInputStream
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.ZipInputStream

/**
 * Householder Records with Complete Visit History: the same cases as the Ministry Coordinates Tracker's
 * test/visit_history_format_test.dart and report_files_test.dart, so both apps print the same values.
 */
class VisitHistoryFormatTest {

    private val zone: TimeZone = TimeZone.getTimeZone("Asia/Manila")

    private fun at(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0): Long =
        Calendar.getInstance(zone).apply { clear(); set(y, m - 1, d, h, min) }.timeInMillis

    private val now = at(2026, 12, 7, 10)

    private fun person(
        name: String, stage: PipelineStage, lat: Double? = 16.519284, lng: Double? = 121.181562, language: String? = null,
        gender: Gender? = null, publisher: String = "pub1", notes: String? = null, municipality: String = "Solano",
    ) = InterestedPerson(
        id = name, name = name, pipelineStage = stage, publisherPersonId = publisher, gender = gender, language = language,
        province = "Nueva Vizcaya", cityMunicipality = municipality, barangay = "Quirino", gpsLat = lat, gpsLng = lng, notes = notes,
    )

    private fun visit(id: String, time: Long, o: VisitOutcome, remarks: String, by: String, next: Long? = null, minutes: Int = 0) =
        Visit(
            id = id, interestedPersonId = "x", visitDate = time, visitTime = time, outcome = o, topicDiscussed = remarks, visitedByNames = by,
            publisherPersonId = "pub1", followUpDate = next, timeConsumedMinutes = minutes,
        )

    @Test
    fun theTitleColumnsAndPage() {
        assertEquals("HOUSEHOLDER RECORDS WITH COMPLETE VISIT HISTORY", HV_TITLE)
        assertEquals("SUMMARY", HV_SUMMARY_TITLE)
        assertEquals(listOf("No.", "Date", "Time", "Visit Status", "Remarks / Topic", "Visited By", "Next Visit"), hvHeader(false))
        assertEquals("Time Spent", hvHeader(true).last())
        val w = hvColumnWidths(HV_CONTENT_W - HV_INDENT, timeSpent = true)
        assertEquals(HV_CONTENT_W - HV_INDENT, w.sum(), 1e-3f)
        assertTrue("Remarks / Topic gets the most room", w[HV_REMARKS_COLUMN] == w.max())
        assertEquals(612, HV_PAGE_W)
        assertEquals(792, HV_PAGE_H)
    }

    @Test
    fun datesTimesCountsAndHowLongAgo() {
        assertEquals("11/07/2026", hvDate(at(2026, 11, 7, 11, 15), zone))
        assertEquals("09:43 AM", hvTime(at(2026, 11, 28, 9, 43), zone))
        assertEquals("03:05 PM", hvTime(at(2026, 11, 28, 15, 5), zone))
        assertEquals("—", hvTime(at(2026, 11, 28), zone))
        assertEquals("9 days", hvDaysSince(at(2026, 11, 28, 9, 43), now, zone))
        assertEquals("1 day", hvDaysSince(at(2026, 12, 6, 20), now, zone))
        assertEquals("Today", hvDaysSince(at(2026, 12, 7, 8), now, zone))
        assertEquals("Never Visited", hvDaysSince(null, now, zone))
        assertEquals("1:05", hvTimeSpent(65))
        assertEquals("—", hvTimeSpent(0))
        assertEquals("—", hvValue("  "))
        assertEquals("Ilocano and Tagalog", hvValue(" Ilocano  and  Tagalog "))
        assertEquals(listOf("—"), hvChunks(""))
        assertEquals(listOf("Lesson 1 page 3"), hvChunks("Lesson 1\n  page  3"))
        val long = (0 until 400).joinToString(" ") { "word$it" }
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
        assertNull(hvClassification(null))
        assertEquals("Group Assistant", hvCongregationRole(emptyList(), "ASSISTANT"))
        assertEquals("Group Overseer", hvCongregationRole(listOf("REGULAR_ELDER"), "OVERSEER"))
        assertEquals("Ministerial Servant, Group Servant", hvCongregationRole(listOf("MINISTERIAL_SERVANT"), "GROUP_SERVANT"))
        assertEquals("Coordinator Elder, Secretary", hvCongregationRole(listOf("SECRETARY", "COORDINATOR_ELDER", "SUPER_ADMIN"), null))
        assertEquals("None", hvCongregationRole(emptyList(), null))

        val assignments = listOf(
            RoleAssignment(id = "1", personId = "ana", roleType = "PUBLISHER:AUXILIARY_PIONEER"),
            RoleAssignment(id = "2", personId = "ana", roleType = "ADMIN:MINISTERIAL_SERVANT"),
            RoleAssignment(id = "3", personId = "ben", roleType = "ADMIN:REGULAR_ELDER", groupId = "g1", regularElderRole = RegularElderRole.GROUP_OVERSEER),
            RoleAssignment(id = "4", personId = "ben", roleType = "PUBLISHER:REGULAR_PUBLISHER"),
            RoleAssignment(id = "5", personId = "cy", roleType = "PUBLISHER:REGULAR_PIONEER", status = RoleAssignmentStatus.INACTIVE),
        )
        val groups = listOf(Group(id = "g1", name = "Group 5", assistantPersonId = "ana"))
        assertEquals(HvPublisherInfo("Auxiliary Pioneer", "Ministerial Servant, Group Assistant"), hvPublisherInfo("ana", assignments, groups))
        assertEquals(HvPublisherInfo("Publisher", "Group Overseer"), hvPublisherInfo("ben", assignments, groups))
        assertEquals(HvPublisherInfo(null, "None"), hvPublisherInfo("cy", assignments, groups))
    }

    @Test
    fun aHouseholderEveryDetailAndEveryVisitOldestFirst() {
        val p = person("Juana Dela Rosa", PipelineStage.BIBLE_STUDY, language = "Ilocano", gender = Gender.FEMALE, notes = "Prefers mornings")
        val e = HvEntry(p, listOf(
            visit("a", at(2026, 11, 7, 11, 15), VisitOutcome.NEXT_TOPIC, "Introduced the brochure", "Ana and Ben"),
            visit("b", at(2026, 11, 28, 9, 43), VisitOutcome.NEXT_TOPIC, "Lesson 1", "Ana and Ben", next = at(2026, 12, 5, 9), minutes = 45),
            visit("c", at(2026, 11, 21, 10, 40), VisitOutcome.NOT_AT_HOME, "Went to church", "Ana"),
        ), publisher = "ANA M. REYES")
        val d = e.details(now, zone).associate { it.label to it.value }
        assertEquals("Bible Study", d["Classification"])
        assertEquals("ANA M. REYES", d["Assigned Publisher"])
        assertEquals("Nueva Vizcaya, Solano, Quirino", d["Location"])
        assertEquals("16.519284, 121.181562", d["Coordinates"])
        assertEquals("11/07/2026", d["Date First Visited"])
        assertEquals("11/28/2026", d["Date Last Visited"])
        assertEquals("9 days", d["Days Since Last Visit"])
        assertEquals("3", d["Total Visits"])
        assertEquals("Female", d["Gender"])
        assertEquals("Ilocano", d["Language"])
        assertEquals("Prefers mornings", d["Notes"])
        assertFalse("empty optional fields are left out", d.containsKey("Religion"))
        assertEquals(
            "https://www.google.com/maps/search/?api=1&query=16.519284,121.181562",
            e.details(now, zone).single { it.label == "Coordinates" }.link,
        )
        assertEquals(listOf(
            listOf("1", "11/07/2026", "11:15 AM", "Next Topic", "Introduced the brochure", "Ana and Ben", "—", "—"),
            listOf("2", "11/21/2026", "10:40 AM", "Not at Home", "Went to church", "Ana", "—", "—"),
            listOf("3", "11/28/2026", "09:43 AM", "Next Topic", "Lesson 1", "Ana and Ben", "12/05/2026", "0:45"),
        ), e.rows(emptyMap(), timeSpent = true, zone = zone))
        assertTrue(e.hasTimeSpent)

        assertEquals("2 listed of 3", HvEntry(p, e.visits.take(2), recorded = 3).totalVisits)
        val none = HvEntry(person("Pedro Ramos", PipelineStage.SEARCHING, lat = null, lng = null), emptyList())
        assertTrue(none.rows(emptyMap(), false, zone).isEmpty())
        val nd = none.details(now, zone).associate { it.label to it.value }
        assertEquals("—", nd["Coordinates"])
        assertEquals("Never Visited", nd["Date Last Visited"])
        assertEquals("Never Visited", nd["Days Since Last Visit"])
    }

    @Test
    fun aVeryLongRemarkContinuesOnTheRowsUnderIt() {
        val long = (0 until 400).joinToString(" ") { "word$it" }
        val e = HvEntry(person("A", PipelineStage.RETURN_VISIT), listOf(visit("a", at(2026, 11, 7, 9), VisitOutcome.NEXT_TOPIC, long, "Ana")))
        val rows = e.rows(emptyMap(), false, zone)
        assertTrue(rows.size > 1)
        assertEquals("1", rows[0][0])
        assertTrue(rows.drop(1).all { it[0].isEmpty() && it[4].isNotEmpty() })
        assertEquals(long, rows.joinToString(" ") { it[4] })
    }

    private fun report(vararg people: Pair<InterestedPerson, List<Visit>>, group: Boolean = false, scope: HouseholderExportScope = HouseholderExportScope.ALL) =
        buildHouseholderReport(
            generatedBy = "Ana M. Reyes", generatedAt = now, scope = scope, type = HouseholderReportType.WITH_VISITS,
            sort = HouseholderReportSort.NAME,
            picked = householderEntries(people.map { it.first }, people.associate { it.first.id to it.second }, mapOf("pub1" to "Ana M. Reyes", "pub2" to "Ben Cruz")),
            names = mapOf("pub1" to "Ana M. Reyes", "pub2" to "Ben Cruz"), congregationName = "Solano Central", groupName = "5",
            groupReport = group, generatedById = "pub1",
            publisherInfo = mapOf("pub1" to HvPublisherInfo("Regular Pioneer", "None"), "pub2" to HvPublisherInfo("Publisher", "Group Servant")),
        )

    @Test
    fun aPersonalReportHasTheHeaderOfItsOnePublisher() {
        val p = person("Juana Dela Rosa", PipelineStage.RETURN_VISIT)
        val r = visitHistoryOf(report(p to listOf(visit("a", at(2026, 11, 28, 9, 43), VisitOutcome.NEXT_TOPIC, "Lesson 1", "Ana"))))
        val h = r.headerLines(zone).associate { it.label to it.value }
        assertEquals("Solano Central", h["Congregation"])
        assertEquals("Group 5", h["Field Service Group"])
        assertEquals("ANA M. REYES", h["Assigned Publisher"])
        assertEquals("Regular Pioneer", h["Status"])
        assertEquals("None", h["Congregation Role"])
        assertEquals("Nueva Vizcaya", h["Province"])
        assertEquals("Solano", h["Municipality"])
        assertEquals("All Records", h["Record Category"])
        assertEquals("1", h["Total Householders"])
        assertNull(h["Prepared By"])
        assertNull(r.sections.single().heading)
        assertEquals(listOf(
            "Searching" to "0", "Return Visit" to "1", "Bible Study" to "0", "Total Householders" to "1", "Total Visit History Entries" to "1",
        ), r.summaryLines)
    }

    @Test
    fun aGroupReportHasASectionPerPublisherAndTheirCount() {
        val a = person("Juana Dela Rosa", PipelineStage.BIBLE_STUDY)
        val b = person("Carlo Ramos", PipelineStage.SEARCHING, publisher = "pub2", municipality = "Bayombong")
        val r = visitHistoryOf(report(a to emptyList(), b to emptyList(), group = true))
        assertEquals(listOf("PUBLISHER 01: ANA M. REYES", "PUBLISHER 02: BEN CRUZ"), r.sections.map { it.heading })
        assertEquals(listOf("Status" to "Publisher", "Congregation Role" to "Group Servant"), r.sections[1].lines)
        val h = r.headerLines(zone).associate { it.label to it.value }
        assertEquals("All Field Service Group Publishers (2)", h["Publishers"])
        assertEquals("Ana M. Reyes", h["Prepared By"])
        assertNull(h["Assigned Publisher"])
        assertEquals("All", h["Municipality"])
        assertEquals("Publishers Included" to "2", r.summaryLines.last())
        assertTrue(r.footer(zone).startsWith(HV_FOOTER_TITLE))
    }

    private fun part(zip: ByteArray, name: String): String {
        ZipInputStream(ByteArrayInputStream(zip)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.name == name) return z.readBytes().toString(Charsets.UTF_8)
            }
        }
        error("$name not in the file")
    }

    @Test
    fun theWordFileHasTheSameReportWithARepeatingTableHeaderAndPageNumbers() {
        val a = person("Juana Dela Rosa", PipelineStage.BIBLE_STUDY, notes = "Prefers & mornings <after 9>")
        val b = person("Carlo Ramos", PipelineStage.SEARCHING, publisher = "pub2")
        val docx = HouseholderReportDocx.write(report(a to listOf(visit("a", at(2026, 11, 28, 9, 43), VisitOutcome.NEXT_TOPIC, "Lesson 2", "Ana")), b to emptyList(), group = true))
        val doc = part(docx, "word/document.xml")
        assertTrue(doc.contains(HV_TITLE))
        assertTrue(doc.contains("PUBLISHER 01: ANA M. REYES"))
        assertTrue(doc.contains("PUBLISHER 02: BEN CRUZ"))
        assertTrue(doc.contains("JUANA DELA ROSA"))
        assertTrue(doc.contains("Lesson 2"))
        assertTrue("the Visit History header row repeats on each page", doc.contains("<w:tblHeader/>"))
        assertTrue(doc.contains("Prefers &amp; mornings &lt;after 9&gt;"))
        assertTrue(doc.contains(HV_NO_VISITS))
        assertTrue(doc.contains(HV_SUMMARY_TITLE))
        val footer = part(docx, "word/footer1.xml")
        assertTrue(footer.contains("PAGE"))
        assertTrue(footer.contains("NUMPAGES"))
    }
}
