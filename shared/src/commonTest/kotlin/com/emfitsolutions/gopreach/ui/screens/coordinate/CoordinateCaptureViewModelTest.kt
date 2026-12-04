package com.emfitsolutions.gopreach.ui.screens.coordinate

import com.emfitsolutions.gopreach.data.location.GeocodedAddress
import com.emfitsolutions.gopreach.data.location.LatLng
import com.emfitsolutions.gopreach.data.location.LocationTracker
import com.emfitsolutions.gopreach.data.repository.PhilippineAddressSelection
import com.emfitsolutions.gopreach.data.sync.ConnectivityObserver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CoordinateCaptureViewModelTest {
    private class FakeTracker : LocationTracker {
        var permission = true
        var servicesOn = true
        var calls = 0
        var next: CompletableDeferred<LatLng?> = CompletableDeferred()
        override fun hasLocationPermission() = permission
        override fun isLocationServicesEnabled() = servicesOn
        override suspend fun getCurrentLocation(): LatLng? { calls++; return next.await() }
        override suspend fun getLastKnownLocation(): LatLng? = null
        override fun requestLocationUpdatesFlow(intervalMillis: Long, minUpdateIntervalMillis: Long): Flow<LatLng> = emptyFlow()
        override suspend fun reverseGeocode(lat: Double, lng: Double): String? = null
        override suspend fun reverseGeocodeAddress(lat: Double, lng: Double): GeocodedAddress? = null
        override suspend fun geocodeAddress(query: String): LatLng? = null
    }

    private class FakeConnectivity(online: Boolean) : ConnectivityObserver {
        val flow = MutableStateFlow(online)
        override fun isOnline() = flow.value
        override fun observe(): Flow<Boolean> = flow
    }

    private val tracker = FakeTracker()
    private val solano = PhilippineAddressSelection("Nueva Vizcaya", "Solano", "Quirino")
    private var address: PhilippineAddressSelection? = solano
    private var lookups = 0

    private fun vm(connectivity: FakeConnectivity = FakeConnectivity(true)) =
        CoordinateCaptureViewModel(tracker, connectivity, CoordinateAddressResolver { _, _ -> lookups++; if (connectivity.isOnline()) address else null }).also { it.now = { 1_000L } }

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun accuracyIsFormattedAndGraded() {
        assertEquals("±4 m", formatAccuracy(4.2f))
        assertEquals("±1.2 km", formatAccuracy(1234f))
        assertEquals("—", formatAccuracy(null))
        assertEquals(GpsQuality.STRONG, gpsQualityOf(8f))
        assertEquals(GpsQuality.FAIR, gpsQualityOf(25f))
        assertEquals(GpsQuality.WEAK, gpsQualityOf(80f))
        assertEquals(GpsQuality.UNKNOWN, gpsQualityOf(null))
    }

    @Test
    fun aCaptureTakesOneFixAndLooksUpTheAddress() {
        val vm = vm()
        vm.capture()
        assertTrue(vm.state.value.capturing)
        vm.capture() // a double tap
        tracker.next.complete(LatLng(16.52, 121.18, 6f, timeMillis = 500L))
        val s = vm.state.value
        assertEquals(1, tracker.calls, "a second tap while capturing never starts another request")
        assertFalse(s.capturing)
        assertEquals(16.52, s.location?.lat)
        assertEquals(6f, s.location?.accuracyMeters)
        assertEquals(500L, s.location?.capturedAtMillis)
        assertEquals(CoordinateSource.GPS, s.location?.source)
        assertEquals(solano, s.address)
        assertEquals(AddressLookup.FOUND, s.lookup)
    }

    @Test
    fun noPermissionOrLocationOffAsksBeforeAnyRequest() {
        tracker.permission = false
        val vm = vm()
        vm.capture()
        assertEquals(GpsReadiness.NO_PERMISSION, vm.state.value.readiness)
        assertEquals(MESSAGE_NO_PERMISSION, vm.state.value.message)
        tracker.permission = true
        tracker.servicesOn = false
        vm.capture()
        assertEquals(GpsReadiness.SERVICE_OFF, vm.state.value.readiness)
        assertEquals(MESSAGE_SERVICE_OFF, vm.state.value.message)
        assertEquals(0, tracker.calls)
        tracker.servicesOn = true
        vm.refreshReadiness()
        assertEquals(GpsReadiness.READY, vm.state.value.readiness)
        assertNull(vm.state.value.message)
        vm.onPermissionResult(false)
        assertEquals(MESSAGE_PERMISSION_DENIED, vm.state.value.message)
    }

    @Test
    fun aFailedRecaptureKeepsThePreviousCoordinate() {
        val vm = vm()
        vm.capture()
        tracker.next.complete(LatLng(16.52, 121.18, 6f))
        tracker.next = CompletableDeferred()
        vm.capture()
        tracker.next.complete(null)
        assertEquals(16.52, vm.state.value.location?.lat)
        assertEquals(MESSAGE_NO_FIX, vm.state.value.message)
    }

    @Test
    fun anOfflineLookupIsRetriedWhenTheConnectionReturns() {
        val net = FakeConnectivity(false)
        val vm = vm(net)
        vm.select(16.5, 121.1, CoordinateSource.SEARCH)
        assertEquals(AddressLookup.OFFLINE, vm.state.value.lookup)
        net.flow.value = true
        assertEquals(AddressLookup.FOUND, vm.state.value.lookup)
        assertEquals(solano, vm.state.value.address)
        assertEquals(2, lookups)
    }

    @Test
    fun useOnlySaveAndClear() {
        val vm = vm()
        vm.useOnly()
        assertFalse(vm.state.value.inUse, "nothing to use yet")
        vm.select(16.5, 121.1, CoordinateSource.PHOTO, label = "JUAN DELA CRUZ")
        assertFalse(vm.state.value.inUse)
        vm.useOnly()
        assertTrue(vm.state.value.inUse)
        vm.markSaved("Blue gate near the chapel")
        assertEquals("Blue gate near the chapel", vm.state.value.location?.label)
        vm.select(16.6, 121.2, CoordinateSource.SAVED, label = "Corner store")
        assertTrue(vm.state.value.inUse, "a saved location is in use at once")
        vm.select(200.0, 121.2, CoordinateSource.SEARCH)
        assertEquals(16.6, vm.state.value.location?.lat, "an impossible coordinate is ignored")
        vm.clear()
        assertNull(vm.state.value.location)
        assertEquals(AddressLookup.IDLE, vm.state.value.lookup)
    }
}
