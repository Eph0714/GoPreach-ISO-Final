package com.emfitsolutions.gopreach.data.report

import com.emfitsolutions.gopreach.data.model.Gender
import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.model.Visit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** The same cases as the Ministry Coordinates Tracker's test/householder_record_format_test.dart: both apps must print the same values. */
class HouseholderRecordFormatTest {

    private val zone: TimeZone = TimeZone.getTimeZone("Asia/Manila")

    private fun at(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0): Long =
        Calendar.getInstance(zone).apply { clear(); set(y, m - 1, d, h, min) }.timeInMillis

    private val now = at(2026, 12, 6, 15, 30)

    private fun entry(
        name: String,
        stage: PipelineStage = PipelineStage.SEARCHING,
        remarks: String? = null,
        gender: Gender? = null,
        visit: Visit? = null,
        province: String? = null,
        municipality: String? = null,
        barangay: String? = null,
    ) = HouseholderReportEntry(
        person = InterestedPerson(
            id = name, name = name, pipelineStage = stage, remarks = remarks, gender = gender, publisherPersonId = "pub1",
            province = province, cityMunicipality = municipality, barangay = barangay,
        ),
        assignedPublisher = "Ana M. Reyes",
        visits = emptyList(),
        visitCount = if (visit == null) 0 else 1,
        lastVisitDate = visit?.visitDate,
        lastVisit = visit,
    )

    @Test
    fun theTemplatesColumnsAndWidthsFillTheLetterWidth() {
        assertEquals(listOf("NO.", "NAME", "STATUS", "GENDER", "LAST VISIT", "ELAPSE DAYS", "VISITED BY", "REMARKS"), hhrColumns)
        assertEquals(539.5f, hhrColumnPoints.sum(), 0.01f)
    }

    @Test
    fun lastVisitElapsedDaysVisitedByAndRemarks() {
        assertEquals("Never Visited", hhrLastVisit(null, zone))
        assertEquals("12/05/2026 09:45 AM", hhrLastVisit(at(2026, 12, 5, 9, 45), zone))
        assertEquals("12/02/2026", hhrLastVisit(at(2026, 12, 2), zone)) // no time of day recorded
        assertEquals("---", hhrElapsed(null, now, zone))
        assertEquals("Today", hhrElapsed(at(2026, 12, 6, 8), now, zone))
        assertEquals("1 day ago", hhrElapsed(at(2026, 12, 5, 23, 59), now, zone)) // calendar days, not 24-hour periods
        assertEquals("4 days ago", hhrElapsed(at(2026, 12, 2, 10), now, zone))
        assertEquals("365 days ago", hhrElapsed(at(2025, 12, 6), now, zone))
        assertEquals("Today", hhrElapsed(at(2026, 12, 8), now, zone)) // a future date is never negative

        val names = mapOf("pub9" to "Ana")
        val visit = Visit(visitDate = at(2026, 12, 4), visitTime = at(2026, 12, 4, 9), topicDiscussed = "Interested", publisherPersonId = "pub9")
        assertEquals(
            listOf("3", "ANA REYES", "Searching", "Female", "12/04/2026 09:00 AM", "2 days ago", "Ana", "Interested"),
            hhrCells(3, entry("ana  reyes", remarks = "Has a dog", gender = Gender.FEMALE, visit = visit), names, now, zone),
        )
        assertEquals(
            listOf("1", "BEN CRUZ", "Bible Study", "", "Never Visited", "---", "---", ""),
            hhrCells(1, entry("Ben Cruz", PipelineStage.BIBLE_STUDY), names, now, zone),
        )
        // Never visited: the record's own remarks.
        assertEquals("Has a dog", hhrCells(1, entry("x", remarks = "Has a dog"), names, now, zone)[7])
        // A visit without its time of day: the date only.
        assertEquals("12/02/2026", hhrCells(1, entry("x", visit = Visit(visitDate = at(2026, 12, 2))), names, now, zone)[4])
    }

    @Test
    fun genderPlacesGroupNameSummaryAndFileNames() {
        assertEquals("Male", hhrGender(Gender.MALE))
        assertEquals("Female", hhrGender(Gender.FEMALE))
        assertEquals("", hhrGender(null))

        assertEquals("Solano", hhrCommonPlace(listOf("Solano", " solano ", "")))
        assertEquals("All", hhrCommonPlace(listOf("Solano", "Bayombong")))
        assertEquals("All", hhrCommonPlace(listOf("", "null", null)))
        assertEquals("Group 5", hhrGroupName("5"))
        assertEquals("Group 5", hhrGroupName("Group 5"))
        assertEquals("—", hhrGroupName(null))

        val people = listOf(
            entry("a").person,
            entry("b", PipelineStage.RETURN_VISIT).person,
            entry("c", PipelineStage.BIBLE_STUDY).person,
            entry("d", PipelineStage.BIBLE_STUDY).person,
        )
        assertEquals(listOf("Searching: 1", "Return visit: 1", "Bible Study: 2", "Total: 4"), hhrSummaryLines(people))
        assertEquals("Ephraim M. Fernandez Householder Records", hhrFileBase("Ephraim M. Fernandez"))
        assertEquals("Group 5 Householder Records", hhrFileBase("Group 5"))
    }

    @Test
    fun aVeryLongValueIsCutSoARowAlwaysFitsOnAPage() {
        val long = "word ".repeat(400)
        assertEquals(HHR_MAX_CELL_CHARS, hhrCell(long).length)
        assertTrue(hhrCell(long).endsWith("…"))
    }

    @Test
    fun headerLinesOnePublisherOrSeveral() {
        val one = HhrReport(
            now, "Group 5",
            listOf(
                HhrBlock(
                    "ANA M. REYES",
                    listOf(
                        entry("x", province = "Nueva Vizcaya", municipality = "Solano", barangay = "Quirino"),
                        entry("y", province = "Nueva Vizcaya", municipality = "Solano", barangay = "Roxas"),
                    ),
                ),
            ),
        )
        assertEquals(
            listOf(
                "Date" to "12/06/2026",
                "Assigned Publisher" to "ANA M. REYES",
                "Field Service Group" to "Group 5",
                "Province" to "Nueva Vizcaya",
                "Municipality" to "Solano",
                "Barangay" to "All",
            ),
            one.headerLines(zone),
        )
        val group = HhrReport(now, "Group 5", one.blocks, consolidated = true)
        assertFalse(group.headerLines(zone).any { it.first == "Assigned Publisher" })
    }
}
