package com.emfitsolutions.gopreach.data.report

import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.model.TerritoryAssignment
import com.emfitsolutions.gopreach.data.model.TerritoryAssignmentBarangay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as the Ministry Coordinates Tracker's test/place_filter_test.dart: both apps must agree. */
class HouseholderPlaceFilterTest {

    private fun p(id: String, prov: String?, muni: String?, brgy: String?, stage: PipelineStage = PipelineStage.SEARCHING, pub: String = "pub1") =
        InterestedPerson(id = id, name = "Name $id", pipelineStage = stage, province = prov, cityMunicipality = muni, barangay = brgy, publisherPersonId = pub)

    private val people = listOf(
        p("a", "Nueva Vizcaya", "Solano", "Roxas"),
        p("b", "Nueva Vizcaya", "Solano", "Quirino", PipelineStage.BIBLE_STUDY, pub = "pub2"),
        p("c", "Nueva Vizcaya", "Bayombong", "Don Domingo Maddela"),
        p("d", "Isabela", "City of Ilagan", "Roxas"), // same barangay name, another province
        p("e", "Quirino", "Diffun", "Andres Bonifacio"), // outside the assigned territory
        p("f", null, null, null),
    )
    private val entries = householderEntries(people, emptyMap(), mapOf("pub1" to "Ana Cruz", "pub2" to "Ben Reyes"))

    private val assigned = listOf(
        TerritoryPlace("Nueva Vizcaya", "Solano", "Roxas"),
        TerritoryPlace("Nueva Vizcaya", "Solano", "Quirino"),
        TerritoryPlace("Nueva Vizcaya", "Bayombong", "Don Domingo Maddela"),
        TerritoryPlace("Isabela", "Ilagan City", "Roxas"),
    )

    private fun ids(f: HouseholderRecordFilter) = entries.filter { f.matches(it, 0) }.map { it.person.id }

    @Test
    fun territoryPlacesComeFromTheGroupsOwnAssignments() {
        val assignments = listOf(
            TerritoryAssignment(id = "t1", groupId = "g1", provinceName = "Nueva Vizcaya", muncityName = "Solano"),
            TerritoryAssignment(id = "t2", groupId = "g2", provinceName = "Isabela", muncityName = "Cauayan"),
        )
        val claims = listOf(
            TerritoryAssignmentBarangay(assignmentId = "t1", groupId = "g1", muncityName = "Solano", barangayName = "Roxas"),
            TerritoryAssignmentBarangay(assignmentId = "t2", groupId = "g2", muncityName = "Cauayan", barangayName = "District 1"),
        )
        assertEquals(listOf(TerritoryPlace("Nueva Vizcaya", "Solano", "Roxas")), territoryPlaces(setOf("g1"), assignments, claims))
        assertTrue(territoryPlaces(emptySet(), assignments, claims).isEmpty())
    }

    @Test
    fun allShowsEveryAuthorizedRecord() {
        assertEquals(listOf("a", "b", "c", "d", "e", "f"), ids(HouseholderRecordFilter(assigned = assigned)))
        assertFalse(HouseholderRecordFilter(assigned = assigned).isActive)
    }

    @Test
    fun assignedTerritoriesOnlyKeepsToTheAssignedPlacesEvenWithAllMunicipalities() {
        val f = HouseholderRecordFilter(filterBy = PlaceFilterBy.MUNICIPALITY, assigned = assigned)
        assertEquals(listOf("a", "b", "c", "d"), ids(f))
        assertTrue(f.isActive)
        assertEquals(listOf("a", "b", "c", "d", "e", "f"), ids(f.copy(territory = TerritoryScope.ALL)))
    }

    @Test
    fun municipalityOptionsFollowTheTerritoryScope() {
        val assignedOnly = municipalityOptions(assigned, people, TerritoryScope.ASSIGNED).map { it.label }
        assertEquals(listOf("Bayombong", "Ilagan City", "Solano"), assignedOnly)
        val everywhere = municipalityOptions(assigned, people, TerritoryScope.ALL).map { it.label }
        assertEquals(listOf("Bayombong", "Diffun", "Ilagan City", "Solano"), everywhere) // "City of Ilagan" is the same town
        // With no territory assigned, the places of the records are offered.
        assertEquals(listOf("Bayombong", "City of Ilagan", "Diffun", "Solano"), municipalityOptions(emptyList(), people, TerritoryScope.ASSIGNED).map { it.label })
    }

    @Test
    fun sameBarangayNameInTwoPlacesStaysApart() {
        val all = barangayOptions(assigned, people, TerritoryScope.ASSIGNED, null)
        val roxas = all.filter { it.barangay == "Roxas" }
        assertEquals(2, roxas.size)
        assertEquals(setOf("Roxas, Solano, Nueva Vizcaya", "Roxas, Ilagan City, Isabela"), roxas.map { it.label }.toSet())
        val solano = municipalityOptions(assigned, people, TerritoryScope.ASSIGNED).first { it.municipality == "Solano" }
        assertEquals(listOf("Quirino", "Roxas"), barangayOptions(assigned, people, TerritoryScope.ASSIGNED, solano).map { it.label })

        val roxasSolano = HouseholderRecordFilter(filterBy = PlaceFilterBy.BARANGAY, assigned = assigned, province = "Nueva Vizcaya", municipality = "Solano", barangay = "Roxas")
        assertEquals(listOf("a"), ids(roxasSolano))
        val roxasIlagan = roxasSolano.copy(province = "Isabela", municipality = "Ilagan City")
        assertEquals(listOf("d"), ids(roxasIlagan))
    }

    @Test
    fun allFiltersWorkTogether() {
        val f = HouseholderRecordFilter(
            filterBy = PlaceFilterBy.BARANGAY, assigned = assigned, province = "Nueva Vizcaya", municipality = "Solano", barangay = "Quirino",
            stages = setOf(PipelineStage.BIBLE_STUDY), publisherId = "pub2",
        )
        assertEquals(listOf("b"), ids(f))
        assertEquals(emptyList<String>(), ids(f.copy(publisherId = "pub1")))
        assertEquals(listOf("b"), ids(HouseholderRecordFilter(query = "ben reyes")))
        assertEquals(listOf("a", "d"), ids(HouseholderRecordFilter(query = "roxas")))
        assertEquals(f.assigned, f.cleared().assigned)
        assertFalse(f.cleared().isActive)
        assertTrue(f.describe(emptyMap()).contains("Filter By: Barangay"))
    }

    @Test
    fun locationSortGoesProvinceMunicipalityBarangay() {
        val sorted = entries.sortedWith(HouseholderReportSort.LOCATION.comparator()).map { it.person.id }
        assertEquals(listOf("f", "d", "c", "b", "a", "e"), sorted)
    }
}
