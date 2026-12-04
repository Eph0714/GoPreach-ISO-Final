package com.emfitsolutions.gopreach.ui.screens.findlocation

import com.emfitsolutions.gopreach.platform.nowMillis

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.emfitsolutions.gopreach.data.location.LatLng
import com.emfitsolutions.gopreach.data.location.LocationTracker
import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.model.RecordStatus
import com.emfitsolutions.gopreach.data.model.SavedLocation
import com.emfitsolutions.gopreach.data.repository.AuditLogRepository
import com.emfitsolutions.gopreach.data.repository.InterestedPersonRepository
import com.emfitsolutions.gopreach.data.repository.SavedLocationRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * "Find Location" — a Publisher manually enters a destination's GPS
 * coordinates and gets a same-screen shortcut into Google Maps turn-by-turn
 * directions for it, walking or by any of a few vehicle types (spec request:
 * "he can see the fastest route to go there using different kinds of vehicle
 * or by walking"). Reuses [LocationTracker.reverseGeocode] (already used by
 * Share Location) purely to show the destination as a human-readable address
 * next to the raw coordinates — the actual routing/"fastest route"
 * computation is left to Google Maps itself once launched (see
 * [FindLocationScreen]'s `openDirections`), rather than reimplementing a
 * routing engine with no bundled Directions API key.
 *
 * Also backs "save this coordinate with a remark for next time" (see
 * [SavedLocation]) — own-publisher-only, offline-first like everything else.
 */
class FindLocationViewModel(
    private val locationTracker: LocationTracker,
    private val savedLocationRepository: SavedLocationRepository,
    private val interestedPersonRepository: InterestedPersonRepository,
    private val auditLogRepository: AuditLogRepository,
) : ViewModel() {
    suspend fun addressFor(lat: Double, lng: Double): String? = locationTracker.reverseGeocode(lat, lng)

    /** "The textbox will search a coordinates or address, not just the
     * latitude and longitude" — the address half; [FindLocationScreen]
     * already parses the coordinates half itself before falling back to
     * this. */
    suspend fun geocode(query: String): LatLng? = locationTracker.geocodeAddress(query)

    fun savedLocationsFor(publisherPersonId: String): Flow<List<SavedLocation>> =
        savedLocationRepository.observeForPublisher(publisherPersonId)

    /** Saved locations split by use. A saved location is USED while at least one ACTIVE Searching / Return Visit / Bible Study record
     * (of [congregationId]; every record for the Super Admin, who passes null) sits at it within [MATCH_METERS]. It is worked out from the
     * records themselves, so a delete, a restore from the Recycle Bin or a sync from another device changes it at once, and several records
     * at one spot keep it used until the last is gone. Nothing is stored, so there is nothing to get out of step. */
    fun savedLocationAvailability(publisherPersonId: String, congregationId: String?): Flow<SavedLocationAvailability> =
        kotlinx.coroutines.flow.combine(savedLocationRepository.observeForPublisher(publisherPersonId), interestedPersonRepository.observeAll()) { saved, people ->
            val spots = people.filter { p ->
                p.status == RecordStatus.ACTIVE && p.gpsLat != null && p.gpsLng != null &&
                    (congregationId.isNullOrBlank() || p.congregationId == congregationId)
            }.map { it.gpsLat!! to it.gpsLng!! }
            val (used, available) = saved.partition { s -> spots.any { (la, lo) -> metersBetween(s.lat, s.lng, la, lo) <= MATCH_METERS } }
            SavedLocationAvailability(available, used)
        }

    fun saveLocation(publisherPersonId: String, lat: Double, lng: Double, remarks: String) {
        viewModelScope.launch {
            savedLocationRepository.save(
                SavedLocation(
                    publisherPersonId = publisherPersonId,
                    lat = lat,
                    lng = lng,
                    remarks = remarks.trim(),
                    createdAt = nowMillis(),
                )
            )
        }
    }

    /** Changes only the remarks of one of the person's own saved locations; the coordinate and the owner stay as they were. */
    fun updateSavedLocation(location: SavedLocation, remarks: String) {
        val trimmed = remarks.trim()
        if (trimmed.isBlank() || location.id.isBlank()) return
        viewModelScope.launch { savedLocationRepository.save(location.copy(remarks = trimmed)) }
    }

    fun deleteSavedLocation(id: String) {
        viewModelScope.launch { savedLocationRepository.delete(id) }
    }

    /** "The publisher can... assign a 'Searching Record', 'Return Visit'
     * record or 'Bible Study' Record" — this Publisher's own active records
     * at [stage], to pick from in [AssignToRecordDialog]. Same
     * ownership/active scoping [com.emfitsolutions.gopreach.ui.screens
     * .pipeline.PipelineViewModel.peopleFor] already uses. */
    fun recordsFor(publisherPersonId: String, stage: PipelineStage): Flow<List<InterestedPerson>> =
        interestedPersonRepository.observeAll().map { list ->
            list.filter { it.publisherPersonId == publisherPersonId && it.pipelineStage == stage && it.status == RecordStatus.ACTIVE }
                .sortedBy { it.name }
        }

    /** The active Searching / Return Visit / Bible Study record whose saved coordinate is the one just found (within
     * [MATCH_METERS]) — "The coordinate is enrolled to '…'". [congregationId] limits the match to the caller's own
     * congregation; null (Super-Admin) looks at every record. */
    fun recordAt(lat: Double, lng: Double, congregationId: String?): Flow<InterestedPerson?> =
        interestedPersonRepository.observeAll().map { list ->
            list.filter { p ->
                p.status == RecordStatus.ACTIVE && p.gpsLat != null && p.gpsLng != null &&
                    (congregationId.isNullOrBlank() || p.congregationId == congregationId) &&
                    metersBetween(lat, lng, p.gpsLat!!, p.gpsLng!!) <= MATCH_METERS
            }.minByOrNull { metersBetween(lat, lng, it.gpsLat!!, it.gpsLng!!) }
        }

    private fun metersBetween(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371000.0
        fun rad(d: Double) = d * kotlin.math.PI / 180.0
        val sLat = kotlin.math.sin(rad(lat2 - lat1) / 2)
        val sLng = kotlin.math.sin(rad(lng2 - lng1) / 2)
        val a = sLat * sLat + kotlin.math.cos(rad(lat1)) * kotlin.math.cos(rad(lat2)) * sLng * sLng
        return 2 * r * kotlin.math.asin(kotlin.math.sqrt(a))
    }

    private companion object {
        const val MATCH_METERS = 15.0
    }

    /** Assigns the found coordinate onto an existing Searching/Return Visit/
     * Bible Study record — same fields
     * [com.emfitsolutions.gopreach.ui.screens.pipeline.PipelineViewModel
     * .saveGpsLocation] writes (that record's own "Location" section reads
     * them the same way regardless of which screen captured them).
     * [accuracyMeters] is always null here — this is a hand-typed
     * coordinate, not a live GPS fix, so there's no real accuracy figure to
     * record. */
    fun assignToRecord(person: InterestedPerson, lat: Double, lng: Double, actorPersonId: String) {
        viewModelScope.launch {
            val now = nowMillis()
            interestedPersonRepository.save(
                person.copy(gpsLat = lat, gpsLng = lng, gpsAccuracy = null, gpsCapturedAt = now, gpsCapturedBy = actorPersonId, gpsUpdatedAt = now),
            )
            auditLogRepository.log(
                actorPersonId = actorPersonId,
                action = "ASSIGN_FOUND_LOCATION_TO_INTERESTED_PERSON",
                targetType = "InterestedPerson",
                targetId = person.id,
                details = person.name,
            )
        }
    }
}

/** The publisher's saved locations that can take a new record, and those a record already uses (see [FindLocationViewModel.savedLocationAvailability]). */
data class SavedLocationAvailability(val available: List<SavedLocation>, val used: List<SavedLocation>)
