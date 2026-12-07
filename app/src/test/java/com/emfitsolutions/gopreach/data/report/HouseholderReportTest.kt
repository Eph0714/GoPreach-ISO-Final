package com.emfitsolutions.gopreach.data.report

import com.emfitsolutions.gopreach.data.model.Gender
import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.model.Visit
import com.emfitsolutions.gopreach.data.model.VisitOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class HouseholderReportTest {

    private val day = 24L * 60 * 60 * 1000
    private val now = 1_800_000_000_000L

    private fun person(
        id: String,
        name: String,
        stage: PipelineStage,
        province: String? = null,
        city: String? = null,
        barangay: String? = null,
        lat: Double? = null,
        lng: Double? = null,
        publisher: String = "pub1",
        createdAt: Long = 1_700_000_000_000,
    ) = InterestedPerson(
        id = id, name = name, pipelineStage = stage, province = province, cityMunicipality = city, barangay = barangay,
        gpsLat = lat, gpsLng = lng, publisherPersonId = publisher, gender = Gender.MALE, createdAt = createdAt,
    )

    private val people = listOf(
        person("a", "juan dela cruz", PipelineStage.RETURN_VISIT, "Nueva Vizcaya", "Solano", "Poblacion North", 16.520123, 121.181234),
        person("b", "Ana Reyes", PipelineStage.SEARCHING, "Nueva Vizcaya", "Bayombong", null, createdAt = 1_600_000_000_000),
        person("c", "Pedro Santos", PipelineStage.BIBLE_STUDY),
        person("d", "Maria Clara", PipelineStage.SEARCHING, city = "Solano", publisher = "pub2"),
        person("e", "Zeny Lim", PipelineStage.RETURN_VISIT, "Nueva Vizcaya", "Solano", "Roxas", publisher = "pub2"),
        person("u", "Unassigned One", PipelineStage.UNASSIGNED_HH),
    )
    private val names = mapOf("pub1" to "Ephraim M. Fernandez", "pub2" to "Bea Santos", "pub3" to "Carl Visitor")
    private val visits = mapOf(
        "a" to listOf(
            Visit(id = "v1", interestedPersonId = "a", visitDate = now - 100 * day, publisherPersonId = "pub1", createdByPersonId = "pub1"),
            Visit(id = "v2", interestedPersonId = "a", visitDate = now - 10 * day, publisherPersonId = "pub3", createdByPersonId = "pub3"),
        ),
        "e" to listOf(Visit(id = "v3", interestedPersonId = "e", visitDate = now - 120 * day, publisherPersonId = "pub2", createdByPersonId = "pub2")),
    )
    private val entries = householderEntries(people, visits, names)

    private fun report(
        scope: HouseholderExportScope = HouseholderExportScope.ALL,
        type: HouseholderReportType = HouseholderReportType.RECORDS_ONLY,
        sort: HouseholderReportSort = HouseholderReportSort.STATUS,
        filter: HouseholderRecordFilter = HouseholderRecordFilter(),
        publishers: Set<String> = emptySet(),
        householders: Set<String> = emptySet(),
        authorized: List<HouseholderReportEntry> = entries,
        group: Boolean = false,
    ) = buildHouseholderReport(
        generatedBy = "Ephraim M. Fernandez", generatedAt = now, scope = scope, type = type, sort = sort,
        picked = pickForExport(authorized, scope, filter, publishers, householders, now), names = names,
        congregationName = "Solano", groupName = "FS Group 1", groupReport = group, filterText = filter.describe(names),
    )

    private fun own(publisher: String) = entries.filter { it.publisherId == publisher }

    @Test
    fun anOfficersOwnSectionIsTaggedMyRecordsOnlyInAGroupReport() {
        val group = buildHouseholderReport(
            generatedBy = "Ephraim M. Fernandez", generatedAt = now, scope = HouseholderExportScope.ALL,
            type = HouseholderReportType.RECORDS_ONLY, sort = HouseholderReportSort.STATUS, picked = entries, names = names,
            groupReport = true, generatedById = "pub1",
        )
        assertEquals(listOf(true, false), group.publishers.sortedBy { it.publisherId }.map { group.isMine(it) })
        val personal = group.copy(groupReport = false)
        assertFalse(personal.publishers.any { personal.isMine(it) })
        val noId = report(group = true)
        assertFalse(noId.publishers.any { noId.isMine(it) }) // no personId: no tag
    }

    @Test
    fun namesPrintInCapitalsWithoutChangingTheRecord() {
        assertEquals("JUAN DELA CRUZ", reportName(people[0]))
        assertEquals("juan dela cruz", people[0].name)
    }

    @Test
    fun locationSkipsMissingPartsAndNeverPrintsNull() {
        assertEquals("Nueva Vizcaya, Solano, Poblacion North", householderLocation(people[0]))
        assertEquals("Nueva Vizcaya, Bayombong", householderLocation(people[1]))
        assertEquals(LOCATION_NOT_RECORDED, householderLocation(people[2]))
        assertEquals(LOCATION_NOT_RECORDED, householderLocation(person("x", "X", PipelineStage.SEARCHING, " ", "null", "")))
    }

    @Test
    fun coordinatesAreThePlainStoredNumbers() {
        assertEquals("16.520123", reportLatitude(people[0]))
        assertEquals("121.181234", reportLongitude(people[0]))
        assertEquals(COORDINATES_NOT_RECORDED, reportLatitude(people[2]))
        assertFalse(hasReportCoordinates(person("z", "Z", PipelineStage.SEARCHING, lat = 0.0, lng = 0.0)))
    }

    @Test
    fun aReportNeverHoldsMoreThanTheAuthorizedRowsOrAnUnassignedHouseholder() {
        val mine = own("pub1")
        assertEquals(setOf("a", "b", "c"), report(authorized = mine).entries.map { it.person.id }.toSet())
        // Selecting ids outside the authorized rows does nothing.
        val sneaky = report(HouseholderExportScope.SELECTED_HOUSEHOLDERS, householders = setOf("a", "d", "e"), authorized = mine)
        assertEquals(listOf("a"), sneaky.entries.map { it.person.id })
        assertTrue(report(HouseholderExportScope.SELECTED_PUBLISHERS, publishers = setOf("pub2"), authorized = mine, group = true).isEmpty)
        assertFalse(report().entries.any { it.person.id == "u" })
    }

    @Test
    fun eachHouseholderAppearsOnceHoweverItIsPicked() {
        val d = report(authorized = entries + entries, group = true)
        assertEquals(d.entries.size, d.entries.map { it.person.id }.distinct().size)
        assertEquals(5, d.householderCount)
    }

    @Test
    fun ownReportIsOrderedByStatusThenName() {
        val d = report(authorized = own("pub1"))
        assertEquals(listOf("b", "a", "c"), d.entries.map { it.person.id })
        assertEquals(listOf(PipelineStage.SEARCHING, PipelineStage.RETURN_VISIT, PipelineStage.BIBLE_STUDY), d.statuses)
        assertFalse(d.arrangedByPublisher)
    }

    @Test
    fun aGroupReportIsArrangedPublisherByPublisher() {
        val d = report(group = true, sort = HouseholderReportSort.NAME)
        assertTrue(d.arrangedByPublisher)
        assertEquals(listOf("Bea Santos", "Ephraim M. Fernandez"), d.publishers.map { it.name })
        // Within each publisher: by name.
        assertEquals(listOf("d", "e", "b", "a", "c"), d.entries.map { it.person.id })
        val bea = d.publishers.first()
        assertEquals(1, bea.counts[PipelineStage.SEARCHING])
        assertEquals(1, bea.counts[PipelineStage.RETURN_VISIT])
        assertEquals(2, bea.counts.total)
        assertEquals("2 publishers", d.assignedPublisherText)
    }

    @Test
    fun publisherSortIsOnlyForGroupReports() {
        assertEquals(HouseholderReportSort.NAME, report(sort = HouseholderReportSort.PUBLISHER, authorized = own("pub1")).sort)
        assertEquals(HouseholderReportSort.PUBLISHER, report(sort = HouseholderReportSort.PUBLISHER, group = true).sort)
    }

    @Test
    fun sortsByDateCreatedAndLastVisit() {
        assertEquals("b", report(sort = HouseholderReportSort.DATE_CREATED, authorized = own("pub1")).entries.first().person.id)
        // Latest visit first; householders without a visit last, by name.
        assertEquals(listOf("a", "b", "c"), report(sort = HouseholderReportSort.LAST_VISIT, authorized = own("pub1")).entries.map { it.person.id })
    }

    @Test
    fun filtersNarrowByStatusPlaceVisitsAndPublisher() {
        fun ids(f: HouseholderRecordFilter) = entries.filter { f.matches(it, now) }.map { it.person.id }.toSet()
        assertEquals(setOf("b", "d"), ids(HouseholderRecordFilter(stages = setOf(PipelineStage.SEARCHING))))
        assertEquals(setOf("a", "d", "e"), ids(HouseholderRecordFilter(municipality = "solano")))
        assertEquals(setOf("e"), ids(HouseholderRecordFilter(barangay = "ROXAS")))
        assertEquals(setOf("a", "e"), ids(HouseholderRecordFilter(visitRecords = VisitRecordsFilter.WITH)))
        assertEquals(setOf("b", "c", "d", "u"), ids(HouseholderRecordFilter(visitRecords = VisitRecordsFilter.WITHOUT)))
        assertEquals(setOf("a"), ids(HouseholderRecordFilter(lastVisit = LastVisitFilter.LAST_30)))
        assertEquals(setOf("e"), ids(HouseholderRecordFilter(lastVisit = LastVisitFilter.OVER_90)))
        assertEquals(setOf("d", "e"), ids(HouseholderRecordFilter(publisherId = "pub2")))
        assertEquals(setOf("a"), ids(HouseholderRecordFilter(query = "juan")))
        val f = HouseholderRecordFilter(stages = setOf(PipelineStage.SEARCHING), publisherId = "pub2")
        assertEquals("Status: Searching · Assigned Publisher: Bea Santos", f.describe(names))
        assertEquals("None", HouseholderRecordFilter().describe(names))
        assertEquals(listOf("d"), report(HouseholderExportScope.FILTERED, filter = f, group = true).entries.map { it.person.id })

        // Several statuses at once, and a custom "last visited between" range (both days included); they combine.
        val both = HouseholderRecordFilter(stages = setOf(PipelineStage.RETURN_VISIT, PipelineStage.SEARCHING))
        assertEquals(entries.filter { it.person.pipelineStage in both.stages }.map { it.person.id }.toSet(), ids(both))
        assertTrue(ids(both).isNotEmpty())
        assertEquals("Status: Searching, Return Visit", both.describe(names))
        val visited = entries.mapNotNull { it.lastVisitDate }
        val range = HouseholderRecordFilter(visitedFrom = visited.min(), visitedTo = visited.min())
        assertEquals(entries.filter { it.lastVisitDate == visited.min() }.map { it.person.id }.toSet(), ids(range))
        assertTrue("never visited is outside any range", entries.filter { it.lastVisitDate == null }.none { range.matches(it, now) })
        assertTrue(range.isActive)
        assertTrue(range.describe(names).startsWith("Last Visited: "))
        assertEquals(HouseholderRecordFilter(), range.cleared())
    }

    @Test
    fun filterTextIsPrintedOnlyOnAFilteredReport() {
        assertNull(report().filterText)
        assertEquals("Status: Searching", report(HouseholderExportScope.FILTERED, filter = HouseholderRecordFilter(stages = setOf(PipelineStage.SEARCHING))).filterText)
    }

    @Test
    fun recordsOnlyKeepsCountsButNotTheVisitEntries() {
        val only = report(authorized = own("pub1")).entries.first { it.person.id == "a" }
        assertTrue(only.visits.isEmpty())
        assertEquals(2, only.visitCount)
        assertEquals(now - 10 * day, only.lastVisitDate)
        val withVisits = report(type = HouseholderReportType.WITH_VISITS, authorized = own("pub1"))
        assertEquals(listOf("v2", "v1"), withVisits.entries.first { it.person.id == "a" }.visits.map { it.id })
        assertEquals(2, withVisits.visitCount)
    }

    @Test
    fun houseHolderRecordTableShowsTheLatestVisitAndShortCoordinates() {
        val d = report(authorized = own("pub1"))
        val a = d.entries.first { it.person.id == "a" }
        // Records only drops the visit list but keeps the latest visit: v2, made by Carl, not the assigned publisher.
        assertEquals("v2", a.lastVisit?.id)
        assertEquals("Carl Visitor", recordLastVisitedBy(a, d.names))
        assertEquals(recordDateFormat().format(java.util.Date(now - 10 * day)), recordLastVisit(a))
        assertEquals("16.52012, 121.18123", recordCoordinates(a.person))
        assertEquals(RECORD_NONE, recordRemarks(a))

        val b = d.entries.first { it.person.id == "b" }
        assertEquals(RECORD_NONE, recordLastVisitedBy(b, d.names))
        assertEquals(RECORD_NEVER, recordLastVisit(b))
        assertEquals(RECORD_NONE, recordCoordinates(b.person))

        val talked = a.copy(lastVisit = a.lastVisit!!.copy(topicDiscussed = "  Isaiah 33:24\n  LP: hope "))
        assertEquals("Isaiah 33:24 LP: hope", recordRemarks(talked))
        assertEquals("Own remark", recordRemarks(b.copy(person = b.person.copy(remarks = "Own\nremark"))))
        assertEquals(NOT_RECORDED, recordLastVisitedBy(a, emptyMap()))
    }

    @Test
    fun houseHolderRecordHeaderNamesTheOwnerAndStatusFilter() {
        val own = report(authorized = own("pub1"))
        assertEquals("Ephraim M. Fernandez", recordOwner(own))
        assertEquals("All", recordStatusFilter(own))
        val group = report(group = true)
        assertEquals("FS Group 1", recordOwner(group))
        val rv = report(scope = HouseholderExportScope.FILTERED, filter = HouseholderRecordFilter(stages = setOf(PipelineStage.RETURN_VISIT)))
        assertEquals("Return Visit", recordStatusFilter(rv))
        assertEquals(listOf("Record Name", "Assigned Publisher", "Last Visited By", "Last Visit", "Remarks", "Coordinates"), recordTableColumns)
    }

    @Test
    fun fileNamesFollowTheNamingRules() {
        val pdf = HouseholderReportFormat.PDF
        // A publisher's own records.
        assertEquals("Ephraim M. Fernandez - Householder Records.pdf", reportFileName(report(authorized = own("pub1")), pdf))
        assertEquals(
            "Ephraim M. Fernandez - Householder Records with Visit History.pdf",
            reportFileName(report(type = HouseholderReportType.WITH_VISITS, authorized = own("pub1")), pdf),
        )
        assertEquals("Ephraim M. Fernandez - Householder Records.docx", reportFileName(report(authorized = own("pub1")), HouseholderReportFormat.WORD))
        // The entire FS Group.
        assertEquals("Field Service Group 1 - Consolidated Householder Records.pdf", reportFileName(report(group = true), pdf))
        assertEquals(
            "Field Service Group 1 - Consolidated Householder Records with Visit History.xlsx",
            reportFileName(report(group = true, type = HouseholderReportType.WITH_VISITS), HouseholderReportFormat.EXCEL),
        )
        // One selected publisher of the group.
        assertEquals("Bea Santos - Householder Records.pdf", reportFileName(report(HouseholderExportScope.SELECTED_PUBLISHERS, publishers = setOf("pub2"), group = true), pdf))
        // Several selected publishers.
        assertEquals(
            "Field Service Group 1 - Selected Publishers Householder Records.pdf",
            reportFileName(report(HouseholderExportScope.SELECTED_PUBLISHERS, publishers = setOf("pub1", "pub2"), group = true), pdf),
        )
        // One householder: named after its assigned publisher, not the person exporting.
        assertEquals("Bea Santos - ZENY LIM.pdf", reportFileName(report(HouseholderExportScope.SELECTED_HOUSEHOLDERS, householders = setOf("e"), group = true), pdf))
        assertEquals(
            "Bea Santos - ZENY LIM Visit History.pdf",
            reportFileName(report(HouseholderExportScope.SELECTED_HOUSEHOLDERS, type = HouseholderReportType.WITH_VISITS, householders = setOf("e"), group = true), pdf),
        )
        // The FS Group's name however it is written.
        assertEquals("Field Service Group 3", groupFileLabel("FS Group 03"))
        assertEquals("Field Service Group 1", groupFileLabel("1"))
        assertEquals("Youth Group", groupFileLabel("Youth Group"))
    }

    @Test
    fun unsafeFileNameCharactersAreRemoved() {
        assertEquals("A B C D", safeFileName("A/B:C*D?"))
        assertEquals("Report", safeFileName("  ..  "))
    }

    @Test
    fun searchNeedsEveryWordSomewhere() {
        assertTrue(matchesReportSearch(people[0], "solano return"))
        assertTrue(matchesReportSearch(people[0], "JUAN"))
        assertFalse(matchesReportSearch(people[1], "solano"))
        assertTrue(matchesReportSearch(people[1], "fernandez", assignedPublisher = "Ephraim M. Fernandez"))
    }

    @Test
    fun visitFieldsKeepVisitedBySeparateFromTheAssignedPublisher() {
        val visit = Visit(publisherPersonId = "pub3", createdByPersonId = "pub3", outcome = VisitOutcome.CALL_AGAIN, topicDiscussed = "Bible hope")
        val fields = visitReportFields(visit, names)
        assertEquals("Carl Visitor", fields.single { it.label == "Visited By" }.value)
        assertFalse(fields.any { it.label == "Assigned Publisher" })
        assertFalse(fields.any { it.label == "Recorded By" })
        assertEquals("CALL AGAIN", fields.first { it.label == "Visit Status" }.value)
        assertEquals("Ephraim M. Fernandez", visitReportFields(visit.copy(createdByPersonId = "pub1"), names).first { it.label == "Recorded By" }.value)
        // The householder's fields carry the Assigned Publisher, once.
        val a = entries.first { it.person.id == "a" }
        assertEquals("Ephraim M. Fernandez", householderReportFields(a).single { it.label == "Assigned Publisher" }.value)
    }

    @Test
    fun householderFieldsShowOptionalOnesOnlyWhenRecorded() {
        val entry = entries.first { it.person.id == "a" }
        val labels = householderReportFields(entry).map { it.label }
        assertTrue(labels.containsAll(listOf("Status", "Gender", "Age", "Contact", "Location", "Latitude", "Longitude", "Assigned Publisher", "Date Created", "Last Visit Date", "Total Visits")))
        assertFalse("Spouse" in labels)
        val withSpouse = entry.copy(person = entry.person.copy(spouse = "ROSA"))
        assertTrue("Spouse" in householderReportFields(withSpouse).map { it.label })
    }

    @Test
    fun auditDescriptionHoldsCountsOnly() {
        val text = auditDescription(report(group = true, type = HouseholderReportType.WITH_VISITS), HouseholderReportFormat.PDF, "SHARE")
        assertTrue(text.contains("householders=5"))
        assertTrue(text.contains("visits=3"))
        assertFalse(text.contains("JUAN", ignoreCase = true))
        assertFalse(text.contains("Solano"))
    }

    private fun unzip(bytes: ByteArray): Map<String, String> = buildMap {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                put(e.name, zip.readBytes().toString(Charsets.UTF_8))
            }
        }
    }

    @Test
    fun excelHasTheVisitSheetOnlyWithVisitRecords() {
        val only = unzip(HouseholderReportExcel.write(report(group = true)))
        assertTrue("xl/worksheets/sheet2.xml" in only)
        assertFalse("xl/worksheets/sheet3.xml" in only)
        assertTrue(only.getValue("xl/workbook.xml").contains("name=\"Householders\""))
        assertTrue(only.getValue("xl/worksheets/sheet2.xml").contains("JUAN DELA CRUZ"))
        val withVisits = unzip(HouseholderReportExcel.write(report(group = true, type = HouseholderReportType.WITH_VISITS)))
        assertTrue(withVisits.getValue("xl/workbook.xml").contains("name=\"Visit Records\""))
        assertTrue(withVisits.getValue("xl/worksheets/sheet3.xml").contains("Carl Visitor"))
    }

    @Test
    fun excelEscapesMarkupAndCellReferencesStartAtRowOne() {
        assertEquals("a &amp; b &lt;c&gt; &quot;d&quot;", HouseholderReportExcel.esc("a & b <c> \"d\""))
        val sheet = unzip(HouseholderReportExcel.write(report(authorized = own("pub1")))).getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheet.contains("r=\"A1\""))
        assertFalse(sheet.contains("r=\"A0\""))
    }
}
