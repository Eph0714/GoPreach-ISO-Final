package com.emfitsolutions.gopreach.data.location

import com.emfitsolutions.gopreach.data.repository.PhilippineAddressSelection
import com.emfitsolutions.gopreach.data.repository.PhilippineLocationRepository

/**
 * The Province / Municipality / Barangay at ([lat], [lng]): the device geocoder's answer matched to the PSGC place names this app
 * stores. Null when the geocoder had nothing at all. Each level is a best-effort suggestion (the barangay is often missing), never a
 * verified address. The one lookup used by the Householder forms and the Coordinate tab.
 */
suspend fun PhilippineLocationRepository.addressLevelsAt(locationTracker: LocationTracker, lat: Double, lng: Double): PhilippineAddressSelection? {
    val geocoded = locationTracker.reverseGeocodeAddress(lat, lng) ?: return null
    return resolveFromGeocode(geocoded).toSelection()
}
