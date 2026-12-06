package com.emfitsolutions.gopreach.domain.map

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CoordinateParserTest {
    private fun near(a: Double, b: Double) = abs(a - b) < 1e-4

    @Test fun decimalPair() {
        val c = CoordinateParser.findCandidates("Lat/Long 14.5995, 120.9842 taken today").single()
        assertTrue(near(c.lat, 14.5995) && near(c.lng, 120.9842))
        assertEquals(CoordinateFormat.DECIMAL, c.format)
        assertEquals(CoordinateSource.VISIBLE_TEXT, c.source)
    }

    @Test fun decimalWithHemispheres() {
        val c = CoordinateParser.findCandidates("14.5995° N, 120.9842° E").single()
        assertTrue(near(c.lat, 14.5995) && near(c.lng, 120.9842))
        val s = CoordinateParser.findCandidates("33.8688° S 151.2093° E").single()
        assertTrue(near(s.lat, -33.8688) && near(s.lng, 151.2093))
    }

    @Test fun degreesMinutesSeconds() {
        val c = CoordinateParser.findCandidates("14°35'58.2\"N 120°59'03\"E").single()
        assertEquals(CoordinateFormat.DEGREES_MINUTES_SECONDS, c.format)
        assertTrue(near(c.lat, 14 + 35 / 60.0 + 58.2 / 3600) && near(c.lng, 120 + 59 / 60.0 + 3 / 3600.0))
    }

    @Test fun degreesDecimalMinutes() {
        val c = CoordinateParser.findCandidates("14°35.97'N 120°59.05'E").single()
        assertEquals(CoordinateFormat.DEGREES_DECIMAL_MINUTES, c.format)
        assertTrue(near(c.lat, 14 + 35.97 / 60) && near(c.lng, 120 + 59.05 / 60))
    }

    @Test fun longitudeFirstIsOrientedByItsLetters() {
        val c = CoordinateParser.findCandidates("120.9842° E, 14.5995° N").single()
        assertTrue(near(c.lat, 14.5995) && near(c.lng, 120.9842))
    }

    @Test fun severalCandidatesAreAllReturned() {
        assertEquals(2, CoordinateParser.findCandidates("Site A 14.5995, 120.9842\nSite B 10.3157, 123.8854").size)
    }

    @Test fun nothingIsInvented() {
        assertTrue(CoordinateParser.findCandidates("").isEmpty())
        assertTrue(CoordinateParser.findCandidates("Barangay 12, Purok 3, phone 0917 555 1234").isEmpty())
        assertTrue(CoordinateParser.findCandidates("14.5995").isEmpty(), "a single number is not a coordinate")
        assertTrue(CoordinateParser.findCandidates("95.1234, 120.9842").isEmpty(), "latitude beyond 90")
        assertTrue(CoordinateParser.findCandidates("14°75'10\"N 120°10'10\"E").isEmpty(), "minutes beyond 59")
        assertTrue(CoordinateParser.findCandidates("14.5995° N, 10.1234° N").isEmpty(), "two latitudes")
        assertTrue(CoordinateParser.findCandidates("Juan Dela Cruz, Purok 5, Brgy. Bintawan Sur, Villaverde").isEmpty())
    }

    // ------------------------------------------------------------------ the formats of the scanner spec
    // Reference values come from independent libraries (proj4 with the EPSG:3123 definitions, mgrs, open-location-code,
    // ngeohash), not from this code.

    private fun one(text: String, context: CoordinateContext = CoordinateContext()) = CoordinateParser.read(text, context).candidates.single()

    private fun assertAt(c: CoordinateCandidate, lat: Double, lng: Double, tolerance: Double = 1e-6) {
        assertTrue(abs(c.lat - lat) < tolerance && abs(c.lng - lng) < tolerance, "expected $lat, $lng but read ${c.lat}, ${c.lng} (${c.format})")
    }

    @Test fun prefixedHemispheresBelongToTheirOwnNumber() {
        assertAt(one("N 14.5995 W 87.2034"), 14.5995, -87.2034)
        assertAt(one("S 33.8688 E 151.2093"), -33.8688, 151.2093)
        assertAt(one("N16°31'09.42\" W121°10'53.62\""), 16 + 31 / 60.0 + 9.42 / 3600, -(121 + 10 / 60.0 + 53.62 / 3600))
    }

    @Test fun spacedDegreesMinutesSecondsNeedLetters() {
        val c = one("16 31 09.42 N 121 10 53.62 E")
        assertEquals(CoordinateFormat.DEGREES_MINUTES_SECONDS, c.format)
        assertAt(c, 16 + 31 / 60.0 + 9.42 / 3600, 121 + 10 / 60.0 + 53.62 / 3600)
        val d = one("16 31.157 N 121 10.894 E")
        assertEquals(CoordinateFormat.DEGREES_DECIMAL_MINUTES, d.format)
        assertAt(d, 16 + 31.157 / 60, 121 + 10.894 / 60)
    }

    @Test fun labelledCameraStamp() {
        assertAt(one("Lat 16.526037° Long 121.176100°"), 16.526037, 121.1761)
        assertAt(one("Latitude: 33.8688 S  Longitude: 151.2093 E"), -33.8688, 151.2093)
    }

    @Test fun decimalPrecisionGivesTheUncertainty() {
        val c = one("16.5193, 121.1816")
        assertTrue(c.uncertaintyMeters!! in 5.0..10.0, "four decimals is about 7 m, got ${c.uncertaintyMeters}")
        assertTrue(!c.needsConfirmation)
    }

    @Test fun reversedPairIsSwappedAndFlagged() {
        val c = one("121.181562, 16.519284")
        assertAt(c, 16.519284, 121.181562)
        assertTrue(c.needsConfirmation)
        assertTrue(c.notes.any { "longitude, latitude" in it })
    }

    @Test fun ocrSlipsAreRepairedButMustBeConfirmed() {
        val c = one("l6.519284, 12I.181562")
        assertAt(c, 16.519284, 121.181562)
        assertTrue(c.needsConfirmation)
        assertTrue(c.confidence <= 0.6)
        assertEquals("l6.519284, 12I.181562", c.matchedText, "the text as it was read, so it can be compared with the picture")
        assertTrue(c.notes.any { "“l” as “1”" in it } && c.notes.any { "“I” as “1”" in it })
        assertAt(one("16.5I9284, 121.1B1562"), 16.519284, 121.181562)
        assertAt(one("16.5O9284, 121.18Z562"), 16.509284, 121.182562)
        // "S" before a number is a hemisphere, not a 5.
        val s = one("S 33.8688, E 151.2093")
        assertAt(s, -33.8688, 151.2093)
        assertTrue(!s.needsConfirmation)
    }

    @Test fun multiLineReadings() {
        assertAt(one("Lat 16.519284\nLong 121.181562"), 16.519284, 121.181562)
        assertAt(one("16.519284\n121.181562"), 16.519284, 121.181562)
        assertAt(one("16. 519284, 121. 181562"), 16.519284, 121.181562)
        assertAt(one("−33.8688, 151.2093"), -33.8688, 151.2093)
    }

    @Test fun utm() {
        val c = one("51Q 305925.40 1827252.98")
        assertEquals(CoordinateFormat.UTM, c.format)
        assertAt(c, 16.519284, 121.181562)
        assertTrue(c.needsConfirmation, "the datum is assumed")
        assertAt(one("Zone 51 North E 282848.98 N 1614992.84"), 14.5995, 120.9842)
        assertAt(one("UTM 56 South 334368.63mE 6250948.35mN WGS84"), -33.8688, 151.2093)
        assertAt(one("18T 583959.37 4507351.00"), 40.7128, -74.006)
        assertAt(one("51N 788638.98 782640.64"), 7.0731, 125.6128)
    }

    @Test fun utmBandSIsAmbiguous() {
        val reading = CoordinateParser.read("51S 305925 1827253", CoordinateContext(reference = LatLng(16.5, 121.2)))
        assertEquals(2, reading.candidates.size)
        assertAt(reading.candidates.first(), 16.519284, 121.181562, 1e-4)
        assertTrue(reading.candidates.all { it.needsConfirmation })
        assertTrue(reading.candidates.last().lat < 0)
    }

    @Test fun utmOutsideItsBandIsRejected() {
        assertTrue(CoordinateParser.findCandidates("51X 305925 1827253").isEmpty())
    }

    @Test fun mgrsAndUsng() {
        val c = one("51QUU0592527252")
        assertEquals(CoordinateFormat.MGRS, c.format)
        assertAt(c, 16.5192797, 121.181563, 2e-5)
        assertAt(one("51P TS 82848 14992"), 14.5995, 120.9842, 2e-5)
        assertAt(one("56HLH3436850948"), -33.8688, 151.2093, 2e-5)
        val u = one("USNG 18T WL 83959 07350")
        assertEquals(CoordinateFormat.USNG, u.format)
        assertAt(u, 40.7128, -74.006, 2e-5)
        val coarse = one("51QUU0527")
        assertTrue(coarse.uncertaintyMeters!! > 500, "a 1 km square")
    }

    @Test fun ups() {
        val c = one("UPS Y 1607204.48 1531884.52")
        assertEquals(CoordinateFormat.UPS, c.format)
        assertAt(c, 84.5, -40.0)
    }

    @Test fun prs92Zones() {
        val c = one("PRS92 Zone III E 519241.288 N 1827093.501")
        assertEquals(CoordinateFormat.PRS92, c.format)
        assertAt(c, 16.519284, 121.181562)
        assertTrue("zone III" in c.datum)
        assertAt(one("PRS 92, zone 3: 498151.181, 1614662.111"), 14.5995, 120.9842)
        assertAt(one("PTM Zone IV 596819.469 1140906.047"), 10.3157, 123.8854)
        assertAt(one("PRS92 Zone V N 782194.303 E 567529.894"), 7.0731, 125.6128)
        assertAt(one("PRS'92 Zone I 690264.236 1077510.329"), 9.7392, 118.7353)
        assertTrue(CoordinateParser.read("E 519241.288 N 1827093.501").candidates.isEmpty(), "grid numbers without the system and zone are not guessed")
    }

    @Test fun plusCodes() {
        val c = one("Plus code 7Q83G59J+PJ")
        assertEquals(CoordinateFormat.PLUS_CODE, c.format)
        assertAt(c, 16.5193125, 121.1815625)
        assertTrue(c.uncertaintyMeters!! < 10)
        assertAt(one("4RRH46J5+FP"), -33.8688125, 151.2093125)

        val solano = LatLng(16.52, 121.18)
        val byTown = one("G59J+PJ Solano, Nueva Vizcaya", CoordinateContext(locality = { if (it == "Solano") solano else null }))
        assertAt(byTown, 16.5193125, 121.1815625)
        assertTrue(byTown.needsConfirmation && byTown.notes.single().contains("7Q83G59J+PJ"))

        assertAt(one("G59J+PJ", CoordinateContext(reference = LatLng(16.4, 121.1))), 16.5193125, 121.1815625)
        val alone = CoordinateParser.read("G59J+PJ")
        assertTrue(alone.candidates.isEmpty())
        assertEquals(CoordinateFormat.PLUS_CODE, alone.unresolved.single().format)
    }

    @Test fun geohashAndMaidenhead() {
        val g = one("geohash wdyjvx1x")
        assertEquals(CoordinateFormat.GEOHASH, g.format)
        assertAt(g, 16.51923179626465, 121.18143081665039)
        assertTrue(CoordinateParser.read("wdyjvx1x").candidates.isEmpty(), "a bare geohash is not guessed")

        val m = one("Locator PK06om")
        assertEquals(CoordinateFormat.MAIDENHEAD, m.format)
        assertAt(m, 16.5208333, 121.2083333)
        assertTrue(!m.needsConfirmation)
        assertTrue(one("PK06om").needsConfirmation)
    }

    @Test fun geoUrisAndMapLinks() {
        val g = one("geo:16.519284,121.181562;u=12")
        assertEquals(CoordinateFormat.GEO_URI, g.format)
        assertAt(g, 16.519284, 121.181562)
        assertEquals(12.0, g.uncertaintyMeters)
        assertAt(one("geo:0,0?q=16.519284,121.181562(Kingdom Hall)"), 16.519284, 121.181562)
        assertTrue(CoordinateParser.read("geo:16.5,121.1;crs=EPSG:3123").candidates.isEmpty())

        val pin = one("https://www.google.com/maps/place/Hall/@16.5,121.1,17z/data=!3m1!4b1!4m6!3m5!1s0x0:0x0!8m2!3d16.519284!4d121.181562")
        assertEquals(CoordinateFormat.MAP_LINK, pin.format)
        assertAt(pin, 16.519284, 121.181562)
        assertAt(one("https://www.google.com/maps/search/?api=1&query=16.519284%2C121.181562"), 16.519284, 121.181562)
        assertAt(one("https://www.openstreetmap.org/?mlat=16.519284&mlon=121.181562#map=17/16.5/121.1"), 16.519284, 121.181562)
        assertAt(one("https://www.openstreetmap.org/#map=17/16.519284/121.181562"), 16.519284, 121.181562)
        assertAt(one("https://maps.apple.com/?ll=16.519284,121.181562"), 16.519284, 121.181562)
        assertAt(one("https://waze.com/ul?ll=16.519284,121.181562&navigate=yes"), 16.519284, 121.181562)

        val short = CoordinateParser.read("https://maps.app.goo.gl/AbCdEf123")
        assertTrue(short.candidates.isEmpty())
        assertEquals(CoordinateFormat.MAP_LINK, short.unresolved.single().format)
    }

    @Test fun severalFormatsInOnePicture() {
        val reading = CoordinateParser.read(
            """
            1. Maria Santos  16.519284, 121.181562
            2. Pedro Reyes   51QUU0592527252
            3. Ana Cruz      7Q62HXXM+RM
            """.trimIndent(),
        )
        assertEquals(
            setOf(CoordinateFormat.DECIMAL, CoordinateFormat.MGRS, CoordinateFormat.PLUS_CODE),
            reading.candidates.map { it.format }.toSet(),
        )
        assertEquals(3, reading.candidates.size)
    }

    @Test fun extraReadersRunFirst() {
        val custom = object : CoordinateFormatReader {
            override fun read(text: String, context: CoordinateContext, sink: CoordinateSink) {
                val i = text.indexOf("HALL")
                if (i >= 0) sink.add(CoordinateCandidate(16.0, 121.0, CoordinateFormat.DECIMAL, CoordinateSource.VISIBLE_TEXT, "HALL"), i until i + 4)
            }
        }
        assertAt(CoordinateParser.read("HALL", extra = listOf(custom)).candidates.single(), 16.0, 121.0)
    }

    @Test fun geodesyRoundTrips() {
        val p = LatLng(16.519284, 121.181562)
        val (zone, e, n) = Geodesy.latLngToUtm(p.lat, p.lng)
        assertEquals(51, zone)
        assertTrue(abs(e - 305925.40) < 0.01 && abs(n - 1827252.98) < 0.01)
        val (pe, pn) = Geodesy.wgs84ToPrs92(p.lat, p.lng, 3)!!
        assertTrue(abs(pe - 519241.288) < 0.01 && abs(pn - 1827093.501) < 0.01, "PRS92 $pe $pn")
        assertEquals("7Q83G59J+PJ", Geodesy.encodePlusCode(p.lat, p.lng))
        val (ue, un) = Geodesy.latLngToUps(84.5, -40.0)
        assertTrue(abs(ue - 1607204.48) < 0.01 && abs(un - 1531884.52) < 0.01)
    }
}
