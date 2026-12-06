package com.emfitsolutions.gopreach.data.report

import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.TerritoryAssignment
import com.emfitsolutions.gopreach.data.model.TerritoryAssignmentBarangay
import java.util.Locale

/*
 * The geographical part of the Householder Records filter — the same rules as the Ministry Coordinates Tracker's
 * (lib/reports/place_filter.dart), so both apps return the same records for the same choices:
 *
 *  - Filter By: All (every authorized record, wherever it is), Municipality, or Barangay (municipality, then barangay).
 *  - Territory Scope: Assigned Territories Only (the FS Group's territory assignments) or All Territories (every place
 *    that has an authorized record, inside the assigned territory or not).
 *  - A place is told apart by its province as well as its name, so two barangays (or towns) with the same name in
 *    different places are never mixed up. Names are compared loosely ("City of Ilagan" = "Ilagan City").
 *
 * Only ever narrows the authorized records it is given: no choice here can show a record the person may not see.
 */

enum class PlaceFilterBy(val label: String) { ALL("All"), MUNICIPALITY("Municipality"), BARANGAY("Barangay") }

enum class TerritoryScope(val label: String) { ASSIGNED("Assigned Territories Only"), ALL("All Territories") }

/** One assigned barangay of an FS Group's territory (or, with a blank [barangay], a whole municipality). */
data class TerritoryPlace(val province: String, val municipality: String, val barangay: String = "")

/** A municipality, or a barangay of one, as the dropdowns offer it. [label] adds the place above it when a name repeats. */
data class PlaceOption(val province: String, val municipality: String, val barangay: String? = null, val label: String = barangay ?: municipality) {
    val key: String get() = placeOptionKey(province, municipality, barangay)
}

/** "City of Ilagan", "Ilagan City" and "ilagan" are the same place. */
fun normalizePlace(name: String?): String =
    (name ?: "").lowercase(Locale.ROOT)
        .replace(Regex("\\b(city of|municipality of|city)\\b"), " ")
        .replace(Regex("[^a-z0-9ñ ]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .takeUnless { it == "null" }.orEmpty()

fun placeOptionKey(province: String?, municipality: String?, barangay: String? = null): String =
    listOfNotNull(normalizePlace(province), normalizePlace(municipality), barangay?.let { normalizePlace(it) }).joinToString("|")

/** Same name, and the same province unless one side has none recorded. */
internal fun samePlace(a: String?, b: String?): Boolean = normalizePlace(a) == normalizePlace(b)

internal fun sameProvince(a: String?, b: String?): Boolean {
    val x = normalizePlace(a)
    val y = normalizePlace(b)
    return x.isEmpty() || y.isEmpty() || x == y
}

/** The barangays of the FS Groups [groupIds] (the province comes from each barangay's assignment). */
fun territoryPlaces(groupIds: Set<String>, assignments: List<TerritoryAssignment>, claims: List<TerritoryAssignmentBarangay>): List<TerritoryPlace> {
    if (groupIds.isEmpty()) return emptyList()
    val provinces = assignments.associate { it.id to it.provinceName }
    val byMunicipality = assignments.filter { it.groupId in groupIds }.map { TerritoryPlace(it.provinceName.trim(), it.muncityName.trim()) }
    val barangays = claims.filter { it.groupId in groupIds && it.muncityName.isNotBlank() && it.barangayName.isNotBlank() }
        .map { TerritoryPlace(provinces[it.assignmentId].orEmpty().trim(), it.muncityName.trim(), it.barangayName.trim()) }
    return (barangays + byMunicipality.filter { m -> barangays.none { samePlace(it.municipality, m.municipality) } })
        .filter { it.municipality.isNotBlank() }
        .distinctBy { placeOptionKey(it.province, it.municipality, it.barangay) }
}

private fun InterestedPerson.inMunicipality(province: String?, municipality: String): Boolean =
    samePlace(cityMunicipality, municipality) && sameProvince(this.province, province)

/** True when [p] lies in the assigned territory, at the municipality or (with [barangayLevel]) the barangay level. */
fun inAssignedTerritory(p: InterestedPerson, assigned: List<TerritoryPlace>, barangayLevel: Boolean): Boolean =
    assigned.any { t ->
        p.inMunicipality(t.province, t.municipality) &&
            (!barangayLevel || t.barangay.isBlank() || samePlace(p.barangay, t.barangay))
    }

private fun String?.cleanPlace(): String = this.orEmpty().trim().replace(Regex("\\s+"), " ").takeUnless { it.equals("null", true) }.orEmpty()

/** Adds the province (or "barangay, municipality") to the label of a name that appears more than once. */
private fun List<PlaceOption>.labelled(withMunicipality: Boolean): List<PlaceOption> {
    val repeats = groupingBy { normalizePlace(it.barangay ?: it.municipality) }.eachCount()
    return map { o ->
        val name = o.barangay ?: o.municipality
        val more = repeats[normalizePlace(name)]!! > 1
        val parts = buildList {
            add(name)
            if (o.barangay != null && (withMunicipality || more)) add(o.municipality)
            if (more && o.province.isNotBlank()) add(o.province)
        }
        o.copy(label = parts.joinToString(", "))
    }.sortedWith(compareBy({ it.label.lowercase(Locale.ROOT) }, { it.key }))
}

/**
 * The municipalities to offer. Assigned Territories Only: the FS Group's (the places of the records when no territory is
 * assigned). All Territories: those and every other municipality that has an authorized record.
 */
fun municipalityOptions(assigned: List<TerritoryPlace>, people: List<InterestedPerson>, scope: TerritoryScope): List<PlaceOption> {
    val fromTerritory = assigned.map { PlaceOption(it.province, it.municipality) }
    val fromRecords = people.filter { it.cityMunicipality.cleanPlace().isNotEmpty() }.map { PlaceOption(it.province.cleanPlace(), it.cityMunicipality.cleanPlace()) }
    val list = if (scope == TerritoryScope.ASSIGNED && assigned.isNotEmpty()) fromTerritory else fromTerritory + fromRecords
    return list.dedupe().labelled(withMunicipality = false)
}

/** The barangays to offer, of [municipality] (or of every municipality offered when it is null). */
fun barangayOptions(assigned: List<TerritoryPlace>, people: List<InterestedPerson>, scope: TerritoryScope, municipality: PlaceOption?): List<PlaceOption> {
    fun inMunicipality(province: String, name: String) = municipality == null || (samePlace(name, municipality.municipality) && sameProvince(province, municipality.province))
    val fromTerritory = assigned.filter { it.barangay.isNotBlank() && inMunicipality(it.province, it.municipality) }.map { PlaceOption(it.province, it.municipality, it.barangay) }
    val fromRecords = people.filter { it.barangay.cleanPlace().isNotEmpty() && it.cityMunicipality.cleanPlace().isNotEmpty() && inMunicipality(it.province.cleanPlace(), it.cityMunicipality.cleanPlace()) }
        .map { PlaceOption(it.province.cleanPlace(), it.cityMunicipality.cleanPlace(), it.barangay.cleanPlace()) }
    val list = if (scope == TerritoryScope.ASSIGNED && assigned.isNotEmpty()) fromTerritory else fromTerritory + fromRecords
    return list.dedupe().labelled(withMunicipality = municipality == null)
}

/**
 * One place once: a record's place and a territory's place with the same names are the same option (the one that knows
 * its province is kept).
 */
private fun List<PlaceOption>.dedupe(): List<PlaceOption> {
    val out = mutableListOf<PlaceOption>()
    for (o in sortedBy { it.province.isBlank() }) {
        val same = out.firstOrNull { samePlace(it.municipality, o.municipality) && sameProvince(it.province, o.province) && samePlace(it.barangay, o.barangay) }
        if (same == null) out += o
    }
    return out
}

/** "Filter By: Barangay · Territory: Assigned Territories Only", for the Applied Filters line of a report. */
fun HouseholderRecordFilter.placeDescription(): List<String> = buildList {
    if (filterBy == PlaceFilterBy.ALL) return@buildList
    add("Filter By: ${filterBy.label}")
    if (assigned.isNotEmpty()) add("Territory: ${territory.label}")
    if (municipality == null) add("All Municipalities")
    if (filterBy == PlaceFilterBy.BARANGAY && barangay == null) add("All Barangays")
}
