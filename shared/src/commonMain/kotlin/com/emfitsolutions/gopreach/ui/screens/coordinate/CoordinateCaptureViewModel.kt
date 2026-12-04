package com.emfitsolutions.gopreach.ui.screens.coordinate

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.emfitsolutions.gopreach.data.location.LocationTracker
import com.emfitsolutions.gopreach.data.repository.PhilippineAddressSelection
import com.emfitsolutions.gopreach.data.sync.ConnectivityObserver
import com.emfitsolutions.gopreach.platform.nowMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Whether a GPS fix can be asked for right now. */
enum class GpsReadiness { UNKNOWN, READY, NO_PERMISSION, SERVICE_OFF }

/** How far a fix can be trusted, from its accuracy radius. */
enum class GpsQuality(val label: String) {
    STRONG("Strong GPS"),
    FAIR("Fair GPS"),
    WEAK("Weak GPS"),
    UNKNOWN("Accuracy unknown"),
}

/** Strong within 10 m (the precision the capture itself aims for), fair within 30 m, weak beyond that. */
fun gpsQualityOf(accuracyMeters: Float?): GpsQuality = when {
    accuracyMeters == null || accuracyMeters.isNaN() || accuracyMeters < 0f -> GpsQuality.UNKNOWN
    accuracyMeters <= 10f -> GpsQuality.STRONG
    accuracyMeters <= 30f -> GpsQuality.FAIR
    else -> GpsQuality.WEAK
}

/** "±4 m", "±1.2 km", or "—" when there is no accuracy. */
fun formatAccuracy(accuracyMeters: Float?): String = when {
    accuracyMeters == null || accuracyMeters.isNaN() || accuracyMeters < 0f -> "—"
    accuracyMeters < 1000f -> "±${accuracyMeters.roundToInt()} m"
    else -> (accuracyMeters / 100f).roundToInt().let { tenths -> "±${tenths / 10}.${tenths % 10} km" }
}

/** Where the coordinate on the Coordinate tab came from. */
enum class CoordinateSource(val label: String) {
    GPS("Live GPS"),
    SEARCH("Searched place"),
    PHOTO("From photo"),
    SAVED("Saved location"),
}

/** A coordinate on the Coordinate tab: held in memory only, never stored until the person saves it or adds it to a record. */
data class CapturedCoordinate(
    val lat: Double,
    val lng: Double,
    val accuracyMeters: Float?,
    val capturedAtMillis: Long,
    val source: CoordinateSource,
    /** A saved location's remarks, or a name read from a photo. */
    val label: String? = null,
)

enum class AddressLookup { IDLE, LOOKING_UP, FOUND, NOT_FOUND, OFFLINE }

data class CoordinateCaptureState(
    val location: CapturedCoordinate? = null,
    /** "Use Location Only": the coordinate is being used without being saved. */
    val inUse: Boolean = false,
    val capturing: Boolean = false,
    val readiness: GpsReadiness = GpsReadiness.UNKNOWN,
    /** Why the last capture gave nothing (the previous coordinate, if any, is kept). */
    val message: String? = null,
    val address: PhilippineAddressSelection? = null,
    val lookup: AddressLookup = AddressLookup.IDLE,
    val online: Boolean = true,
)

const val MESSAGE_NO_PERMISSION = "Allow location access to capture your GPS coordinates."
const val MESSAGE_PERMISSION_DENIED = "Location permission was denied, so coordinates could not be captured. Allow it in the app settings, or search for the place instead."
const val MESSAGE_SERVICE_OFF = "Location is switched off on this phone. Turn it on to capture coordinates."
const val MESSAGE_NO_FIX = "No GPS signal yet. Move to an open area, away from roofs and walls, then capture again."

/** Finds the Province / Municipality / Barangay at a coordinate (the app wires in the same lookup the Householder forms use). */
fun interface CoordinateAddressResolver {
    suspend fun resolve(lat: Double, lng: Double): PhilippineAddressSelection?
}

/**
 * The Coordinate tab's working coordinate: one GPS fix taken only when the person taps Capture (no background tracking: the
 * listening stops with the fix), or a place chosen from a search, a photo or the Saved Locations. Its Province / Municipality /
 * Barangay are looked up once, and again when the phone comes back online if the first lookup could not finish. Held in memory for
 * as long as the Main Form is open, so switching tabs, opening a record or cancelling a Householder form keeps it.
 *
 * It reuses the app's own GPS ([LocationTracker]) and address lookup ([CoordinateAddressResolver]); nothing here writes a record.
 */
class CoordinateCaptureViewModel(
    private val locationTracker: LocationTracker,
    private val connectivity: ConnectivityObserver,
    private val addressResolver: CoordinateAddressResolver,
) : ViewModel() {
    /** The clock for a chosen place's time (a test sets a fixed one). */
    internal var now: () -> Long = ::nowMillis

    private val _state = MutableStateFlow(CoordinateCaptureState(online = runCatching { connectivity.isOnline() }.getOrDefault(true)))
    val state: StateFlow<CoordinateCaptureState> = _state.asStateFlow()

    private var captureJob: Job? = null
    private var lookupJob: Job? = null

    init {
        viewModelScope.launch {
            connectivity.observe().collect { online ->
                val wasOffline = !_state.value.online
                _state.update { it.copy(online = online) }
                val s = _state.value
                val incomplete = s.lookup == AddressLookup.OFFLINE || s.lookup == AddressLookup.NOT_FOUND ||
                    (s.lookup == AddressLookup.FOUND && s.address?.barangay.isNullOrBlank())
                if (online && wasOffline && incomplete) s.location?.let(::lookUp)
            }
        }
    }

    fun hasLocationPermission(): Boolean = runCatching { locationTracker.hasLocationPermission() }.getOrDefault(false)

    private fun currentReadiness(): GpsReadiness = when {
        !hasLocationPermission() -> GpsReadiness.NO_PERMISSION
        !runCatching { locationTracker.isLocationServicesEnabled() }.getOrDefault(true) -> GpsReadiness.SERVICE_OFF
        else -> GpsReadiness.READY
    }

    /** Re-reads the permission and the phone's Location setting (when the tab shows, and on return from the settings). */
    fun refreshReadiness() {
        val r = currentReadiness()
        _state.update { s ->
            s.copy(readiness = r, message = s.message.takeUnless { r == GpsReadiness.READY && (it == MESSAGE_SERVICE_OFF || it == MESSAGE_NO_PERMISSION || it == MESSAGE_PERMISSION_DENIED) })
        }
    }

    /** One GPS fix. A tap while a capture is still running is ignored, so a double tap never starts two. */
    fun capture() {
        if (captureJob?.isActive == true) return
        val r = currentReadiness()
        if (r != GpsReadiness.READY) {
            _state.update { it.copy(readiness = r, message = if (r == GpsReadiness.SERVICE_OFF) MESSAGE_SERVICE_OFF else MESSAGE_NO_PERMISSION) }
            return
        }
        _state.update { it.copy(capturing = true, readiness = r, message = null) }
        captureJob = viewModelScope.launch {
            val fix = try {
                locationTracker.getCurrentLocation()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            if (fix == null || fix.lat !in -90.0..90.0 || fix.lng !in -180.0..180.0) {
                _state.update { it.copy(capturing = false, message = MESSAGE_NO_FIX) }
                return@launch
            }
            val c = CapturedCoordinate(fix.lat, fix.lng, fix.accuracyMeters, fix.timeMillis.takeIf { it > 0L } ?: now(), CoordinateSource.GPS)
            _state.update { it.copy(capturing = false, location = c, inUse = false, message = null) }
            lookUp(c)
        }
    }

    /** The answer to the location permission prompt. */
    fun onPermissionResult(granted: Boolean) {
        if (granted) capture() else _state.update { it.copy(readiness = GpsReadiness.NO_PERMISSION, message = MESSAGE_PERMISSION_DENIED) }
    }

    /** A place chosen from a search, a photo or the Saved Locations. A saved one is in use at once. */
    fun select(lat: Double, lng: Double, source: CoordinateSource, label: String? = null, accuracyMeters: Float? = null) {
        if (lat.isNaN() || lng.isNaN() || lat !in -90.0..90.0 || lng !in -180.0..180.0) return
        captureJob?.cancel()
        val c = CapturedCoordinate(lat, lng, accuracyMeters, now(), source, label?.trim()?.ifBlank { null })
        _state.update { it.copy(location = c, inUse = source == CoordinateSource.SAVED, capturing = false, message = null) }
        lookUp(c)
    }

    /** "Use Location Only": keep using the coordinate without saving it. */
    fun useOnly() = _state.update { it.copy(inUse = it.location != null) }

    /** Once saved, the coordinate carries its remarks. */
    fun markSaved(remarks: String) = _state.update { s ->
        s.copy(location = s.location?.copy(label = remarks.trim().ifBlank { s.location.label }), inUse = s.location != null)
    }

    fun clear() {
        captureJob?.cancel()
        lookupJob?.cancel()
        _state.update { it.copy(location = null, inUse = false, capturing = false, message = null, address = null, lookup = AddressLookup.IDLE) }
    }

    private fun lookUp(c: CapturedCoordinate) {
        lookupJob?.cancel()
        _state.update { it.copy(address = null, lookup = AddressLookup.LOOKING_UP) }
        lookupJob = viewModelScope.launch {
            val found = try {
                addressResolver.resolve(c.lat, c.lng)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }?.takeIf { it.province != null || it.cityMunicipality != null || it.barangay != null }
            _state.update { s ->
                if (s.location != c) s
                else s.copy(address = found, lookup = when {
                    found != null -> AddressLookup.FOUND
                    !s.online -> AddressLookup.OFFLINE
                    else -> AddressLookup.NOT_FOUND
                })
            }
        }
    }
}
