package com.emfitsolutions.gopreach.domain.map

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.atanh
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan

/** A latitude / longitude in decimal degrees (WGS 84 unless said otherwise). */
data class LatLng(val lat: Double, val lng: Double)

/**
 * The map projections and location codes the coordinate reader converts from, all on the device (no internet): UTM, UPS,
 * MGRS / USNG, the Philippine PTM grid of PRS92, Open Location Code (Plus Codes), Geohash and Maidenhead. The Ministry
 * Coordinates Tracker's location_references.dart has the same formulas and is tested with the same reference values.
 */
object Geodesy {

    class Ellipsoid(val a: Double, val f: Double) {
        val e2 = f * (2 - f)
        val e = sqrt(e2)
        val n = f / (2 - f)
    }

    val WGS84 = Ellipsoid(6378137.0, 1 / 298.257223563)
    val CLARKE_1866 = Ellipsoid(6378206.4, 1 / 294.978698213898)

    private fun rad(d: Double) = d * PI / 180
    private fun deg(r: Double) = r * 180 / PI

    // ------------------------------------------------------------------ Transverse Mercator (Krüger series)

    private class Tm(el: Ellipsoid) {
        val n = el.n
        val bigA = el.a / (1 + n) * (1 + n * n / 4 + n.pow(4) / 64)
        val alpha = doubleArrayOf(n / 2 - 2 * n * n / 3 + 5 * n.pow(3) / 16 + 41 * n.pow(4) / 180, 13 * n * n / 48 - 3 * n.pow(3) / 5 + 557 * n.pow(4) / 1440, 61 * n.pow(3) / 240 - 103 * n.pow(4) / 140, 49561 * n.pow(4) / 161280)
        val beta = doubleArrayOf(n / 2 - 2 * n * n / 3 + 37 * n.pow(3) / 96 - n.pow(4) / 360, n * n / 48 + n.pow(3) / 15 - 437 * n.pow(4) / 1440, 17 * n.pow(3) / 480 - 37 * n.pow(4) / 840, 4397 * n.pow(4) / 161280)
        val delta = doubleArrayOf(2 * n - 2 * n * n / 3 - 2 * n.pow(3) + 116 * n.pow(4) / 45, 7 * n * n / 3 - 8 * n.pow(3) / 5 - 227 * n.pow(4) / 45, 56 * n.pow(3) / 15 - 136 * n.pow(4) / 35, 4279 * n.pow(4) / 630)
        val e = el.e
    }

    private val tmCache = HashMap<Ellipsoid, Tm>()
    private fun tm(el: Ellipsoid) = tmCache.getOrPut(el) { Tm(el) }

    /** Easting / northing of [lat], [lng] in a Transverse Mercator grid. */
    fun tmForward(lat: Double, lng: Double, lng0: Double, k0: Double, fe: Double, fn: Double, el: Ellipsoid = WGS84): Pair<Double, Double> {
        val p = tm(el)
        val phi = rad(lat)
        val dl = rad(lng - lng0)
        val t = sinh(atanh(sin(phi)) - p.e * atanh(p.e * sin(phi)))
        val xi = atan2(t, cos(dl))
        val eta = atanh(sin(dl) / sqrt(1 + t * t))
        var x = eta
        var y = xi
        for (j in 1..4) {
            x += p.alpha[j - 1] * cos(2 * j * xi) * sinh(2 * j * eta)
            y += p.alpha[j - 1] * sin(2 * j * xi) * cosh(2 * j * eta)
        }
        return (fe + k0 * p.bigA * x) to (fn + k0 * p.bigA * y)
    }

    /** Latitude / longitude of an easting / northing in a Transverse Mercator grid. */
    fun tmInverse(easting: Double, northing: Double, lng0: Double, k0: Double, fe: Double, fn: Double, el: Ellipsoid = WGS84): LatLng {
        val p = tm(el)
        val xi = (northing - fn) / (k0 * p.bigA)
        val eta = (easting - fe) / (k0 * p.bigA)
        var xi1 = xi
        var eta1 = eta
        for (j in 1..4) {
            xi1 -= p.beta[j - 1] * sin(2 * j * xi) * cosh(2 * j * eta)
            eta1 -= p.beta[j - 1] * cos(2 * j * xi) * sinh(2 * j * eta)
        }
        val chi = asin(sin(xi1) / cosh(eta1))
        var phi = chi
        for (j in 1..4) phi += p.delta[j - 1] * sin(2 * j * chi)
        val lam = atan2(sinh(eta1), cos(xi1))
        return LatLng(deg(phi), normalizeLng(lng0 + deg(lam)))
    }

    fun normalizeLng(l: Double): Double {
        var v = (l + 180) % 360
        if (v < 0) v += 360
        return v - 180
    }

    // ------------------------------------------------------------------ UTM / UPS

    fun utmCentralMeridian(zone: Int) = zone * 6.0 - 183

    fun utmToLatLng(zone: Int, north: Boolean, easting: Double, northing: Double): LatLng =
        tmInverse(easting, northing, utmCentralMeridian(zone), 0.9996, 500000.0, if (north) 0.0 else 10000000.0)

    fun latLngToUtm(lat: Double, lng: Double, zone: Int = (floor((lng + 180) / 6).toInt() % 60) + 1): Triple<Int, Double, Double> {
        val (e, n) = tmForward(lat, lng, utmCentralMeridian(zone), 0.9996, 500000.0, if (lat < 0) 10000000.0 else 0.0)
        return Triple(zone, e, n)
    }

    private const val UPS_K0 = 0.994
    private const val UPS_FALSE = 2000000.0

    private fun conformalFactor(el: Ellipsoid) = sqrt((1 + el.e).pow(1 + el.e) * (1 - el.e).pow(1 - el.e))

    /** Universal Polar Stereographic → latitude / longitude ([north]: zones Y / Z, otherwise A / B). */
    fun upsToLatLng(north: Boolean, easting: Double, northing: Double): LatLng {
        val el = WGS84
        val dx = easting - UPS_FALSE
        val dy = northing - UPS_FALSE
        val rho = hypot(dx, dy)
        val t = rho * conformalFactor(el) / (2 * el.a * UPS_K0)
        val chi = PI / 2 - 2 * atan(t)
        val e2 = el.e2
        val e4 = e2 * e2
        val e6 = e4 * e2
        val e8 = e4 * e4
        val phi = chi + (e2 / 2 + 5 * e4 / 24 + e6 / 12 + 13 * e8 / 360) * sin(2 * chi) +
            (7 * e4 / 48 + 29 * e6 / 240 + 811 * e8 / 11520) * sin(4 * chi) +
            (7 * e6 / 120 + 81 * e8 / 1120) * sin(6 * chi) + (4279 * e8 / 161280) * sin(8 * chi)
        val lam = if (north) atan2(dx, -dy) else atan2(dx, dy)
        return LatLng(if (north) deg(phi) else -deg(phi), deg(lam))
    }

    fun latLngToUps(lat: Double, lng: Double): Pair<Double, Double> {
        val el = WGS84
        val north = lat >= 0
        val phi = rad(abs(lat))
        val t = tan(PI / 4 - phi / 2) / ((1 - el.e * sin(phi)) / (1 + el.e * sin(phi))).pow(el.e / 2)
        val rho = 2 * el.a * UPS_K0 * t / conformalFactor(el)
        val lam = rad(lng)
        return (UPS_FALSE + rho * sin(lam)) to (if (north) UPS_FALSE - rho * cos(lam) else UPS_FALSE + rho * cos(lam))
    }

    // ------------------------------------------------------------------ MGRS / USNG

    private const val LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ" // no I, O
    private const val ROW_LETTERS = "ABCDEFGHJKLMNPQRSTUV"
    const val BANDS = "CDEFGHJKLMNPQRSTUVWX"

    /** The southern edge of a latitude band (C = −80° … X = 72°), or null for a letter that is not a band. */
    fun bandSouth(band: Char): Double? = BANDS.indexOf(band.uppercaseChar()).takeIf { it >= 0 }?.let { -80.0 + it * 8 }

    /**
     * An MGRS / USNG reference ("51P UT 12345 67890") → the centre of the square it names, with the square's size in metres.
     * Null when it is not a valid reference (bad letters, digits of unequal length, a point outside its latitude band).
     */
    fun mgrsToLatLng(zone: Int, band: Char, col: Char, row: Char, eDigits: String, nDigits: String): Pair<LatLng, Double>? {
        if (zone !in 1..60 || eDigits.length != nDigits.length || eDigits.length !in 0..5) return null
        val south = bandSouth(band) ?: return null
        val set = (zone - 1) % 6 + 1
        val colIndex = LETTERS.indexOf(col.uppercaseChar())
        val rowIndex = ROW_LETTERS.indexOf(row.uppercaseChar())
        if (colIndex < 0 || rowIndex < 0) return null
        val colOrigin = when (set % 3) { 1 -> 0; 2 -> 8; else -> 16 } // A, J, S
        val e100k = colIndex - colOrigin + 1
        if (e100k !in 1..8) return null
        val rowOffset = if (set % 2 == 0) 5 else 0 // even sets start at F
        val n100k = ((rowIndex - rowOffset) % 20 + 20) % 20
        val digits = eDigits.length
        val unit = 10.0.pow(5 - digits)
        val e = (if (digits == 0) 0.0 else eDigits.toDouble() * unit) + e100k * 100000.0 + unit / 2
        var n = (if (digits == 0) 0.0 else nDigits.toDouble() * unit) + n100k * 100000.0 + unit / 2
        val north = south >= 0
        val (_, minNorthing) = tmForward(south, utmCentralMeridian(zone), utmCentralMeridian(zone), 0.9996, 500000.0, if (north) 0.0 else 10000000.0)
        while (n < minNorthing - unit) n += 2000000.0
        val p = utmToLatLng(zone, north, e, n)
        val top = if (band.uppercaseChar() == 'X') 84.0 else south + 8
        if (p.lat < south - 0.5 || p.lat > top + 0.5) return null
        return p to unit
    }

    // ------------------------------------------------------------------ PRS92 (Philippine Transverse Mercator)

    /** PTM zones I–V: central meridians 117°, 119°, 121°, 123°, 125°. */
    fun ptmCentralMeridian(zone: Int): Double? = if (zone in 1..5) 115.0 + zone * 2 else null

    /** An easting / northing of PRS92 / Philippines zone [zone] → WGS 84 (Clarke 1866, then the EPSG:15708 datum shift). */
    fun prs92ToWgs84(zone: Int, easting: Double, northing: Double): LatLng? {
        val cm = ptmCentralMeridian(zone) ?: return null
        val local = tmInverse(easting, northing, cm, 0.99995, 500000.0, 0.0, CLARKE_1866)
        return helmertToWgs84(local, CLARKE_1866)
    }

    fun wgs84ToPrs92(lat: Double, lng: Double, zone: Int): Pair<Double, Double>? {
        val cm = ptmCentralMeridian(zone) ?: return null
        val local = helmertFromWgs84(LatLng(lat, lng), CLARKE_1866)
        return tmForward(local.lat, local.lng, cm, 0.99995, 500000.0, 0.0, CLARKE_1866)
    }

    // EPSG:15708 PRS92 → WGS 84 in the position-vector convention, as the EPSG:3123 PROJ definition writes it
    // (+towgs84=-127.62195,-67.24478,-47.04305,-3.068407,4.903759,1.578331,-1.06002). EPSG itself publishes the rotations
    // in the coordinate-frame convention, with the opposite signs.
    private val PRS92_TOWGS84 = doubleArrayOf(-127.62195, -67.24478, -47.04305, -3.068407, 4.903759, 1.578331, -1.06002)

    private fun toEcef(p: LatLng, el: Ellipsoid): DoubleArray {
        val phi = rad(p.lat)
        val lam = rad(p.lng)
        val nu = el.a / sqrt(1 - el.e2 * sin(phi) * sin(phi))
        return doubleArrayOf(nu * cos(phi) * cos(lam), nu * cos(phi) * sin(lam), nu * (1 - el.e2) * sin(phi))
    }

    private fun fromEcef(x: Double, y: Double, z: Double, el: Ellipsoid): LatLng {
        val p = hypot(x, y)
        var phi = atan2(z, p * (1 - el.e2))
        repeat(8) {
            val nu = el.a / sqrt(1 - el.e2 * sin(phi) * sin(phi))
            phi = atan2(z + el.e2 * nu * sin(phi), p)
        }
        return LatLng(deg(phi), deg(atan2(y, x)))
    }

    private fun helmert(v: DoubleArray, params: DoubleArray, inverse: Boolean): DoubleArray {
        val sign = if (inverse) -1.0 else 1.0
        val tx = params[0] * sign
        val ty = params[1] * sign
        val tz = params[2] * sign
        val sec = PI / 180 / 3600
        val rx = params[3] * sec * sign
        val ry = params[4] * sec * sign
        val rz = params[5] * sec * sign
        val s = 1 + params[6] * 1e-6 * sign
        val (x, y, z) = Triple(v[0], v[1], v[2])
        return doubleArrayOf(
            tx + s * (x - rz * y + ry * z),
            ty + s * (rz * x + y - rx * z),
            tz + s * (-ry * x + rx * y + z),
        )
    }

    private fun helmertToWgs84(p: LatLng, el: Ellipsoid): LatLng {
        val w = helmert(toEcef(p, el), PRS92_TOWGS84, inverse = false)
        return fromEcef(w[0], w[1], w[2], WGS84)
    }

    private fun helmertFromWgs84(p: LatLng, el: Ellipsoid): LatLng {
        val w = helmert(toEcef(p, WGS84), PRS92_TOWGS84, inverse = true)
        return fromEcef(w[0], w[1], w[2], el)
    }

    // ------------------------------------------------------------------ Open Location Code (Plus Codes)

    private const val OLC = "23456789CFGHJMPQRVWX"

    /** True for a full Plus Code ("7Q63G5JH+CR"). */
    fun isFullPlusCode(code: String): Boolean {
        val c = code.uppercase()
        val plus = c.indexOf('+')
        if (plus != 8 || c.count { it == '+' } != 1 || c.length < 11) return false
        if (c.any { it != '+' && OLC.indexOf(it) < 0 }) return false
        return OLC.indexOf(c[0]) <= 8 && OLC.indexOf(c[1]) <= 17
    }

    /** True for a short Plus Code ("G5JH+CR", "63G5JH+CR"): it needs a reference location to be found. */
    fun isShortPlusCode(code: String): Boolean {
        val c = code.uppercase()
        val plus = c.indexOf('+')
        if (plus !in setOf(4, 6) || c.count { it == '+' } != 1 || c.length - plus - 1 !in 2..7) return false
        return c.none { it != '+' && OLC.indexOf(it) < 0 }
    }

    /** The area of a full Plus Code: its centre and its height / width in degrees. */
    fun decodePlusCode(code: String): Pair<LatLng, Pair<Double, Double>>? {
        if (!isFullPlusCode(code)) return null
        val c = code.uppercase().replace("+", "")
        var lat = -90.0
        var lng = -180.0
        var latRes = 400.0
        var lngRes = 400.0
        var i = 0
        while (i < minOf(c.length, 10)) {
            latRes /= 20
            lngRes /= 20
            lat += OLC.indexOf(c[i]) * latRes
            lng += OLC.indexOf(c[i + 1]) * lngRes
            i += 2
        }
        while (i < c.length) {
            latRes /= 5
            lngRes /= 4
            val d = OLC.indexOf(c[i])
            lat += (d / 4) * latRes
            lng += (d % 4) * lngRes
            i++
        }
        return LatLng(lat + latRes / 2, lng + lngRes / 2) to (latRes to lngRes)
    }

    /** The full Plus Code of a place (10 digits: about 14 m). */
    fun encodePlusCode(lat: Double, lng: Double, length: Int = 10): String {
        var la = lat.coerceIn(-90.0, 90.0 - 1e-10) + 90
        var lo = normalizeLng(lng) + 180
        val sb = StringBuilder()
        var res = 20.0
        repeat(5) {
            val a = floor(la / res).toInt().coerceIn(0, 19)
            val b = floor(lo / res).toInt().coerceIn(0, 19)
            la -= a * res
            lo -= b * res
            sb.append(OLC[a]).append(OLC[b])
            res /= 20
        }
        var latRes = 0.000125
        var lngRes = 0.000125
        while (sb.length < length) {
            latRes /= 5
            lngRes /= 4
            val r = floor(la / latRes).toInt().coerceIn(0, 4)
            val c = floor(lo / lngRes).toInt().coerceIn(0, 3)
            la -= r * latRes
            lo -= c * lngRes
            sb.append(OLC[r * 4 + c])
        }
        return sb.toString().take(length).let { it.substring(0, 8) + "+" + it.substring(8) }
    }

    /** A short Plus Code completed with the [reference] location nearest to it (Open Location Code's recoverNearest). */
    fun recoverPlusCode(short: String, reference: LatLng): String? {
        if (isFullPlusCode(short)) return short.uppercase()
        if (!isShortPlusCode(short)) return null
        val code = short.uppercase()
        val padding = 8 - code.indexOf('+')
        val resolution = 20.0.pow(2 - padding / 2)
        val half = resolution / 2
        val refLat = reference.lat.coerceIn(-90.0, 90.0)
        val full = encodePlusCode(refLat, reference.lng).replace("+", "").take(padding) + code.replace("+", "")
        val candidate = full.substring(0, 8) + "+" + full.substring(8)
        val (centre, _) = decodePlusCode(candidate) ?: return null
        var lat = centre.lat
        var lng = centre.lng
        if (refLat + half < lat && lat - resolution >= -90) lat -= resolution
        else if (refLat - half > lat && lat + resolution <= 90) lat += resolution
        if (reference.lng + half < lng) lng -= resolution
        else if (reference.lng - half > lng) lng += resolution
        return encodePlusCode(lat, lng, full.length)
    }

    // ------------------------------------------------------------------ Geohash, Maidenhead

    private const val GEOHASH = "0123456789bcdefghjkmnpqrstuvwxyz"

    /** A geohash → its centre and its height / width in degrees. */
    fun decodeGeohash(hash: String): Pair<LatLng, Pair<Double, Double>>? {
        if (hash.isEmpty() || hash.length > 22) return null
        var latLo = -90.0
        var latHi = 90.0
        var lngLo = -180.0
        var lngHi = 180.0
        var even = true
        for (ch in hash.lowercase()) {
            val v = GEOHASH.indexOf(ch)
            if (v < 0) return null
            for (bit in 4 downTo 0) {
                val on = (v shr bit) and 1 == 1
                if (even) {
                    val mid = (lngLo + lngHi) / 2
                    if (on) lngLo = mid else lngHi = mid
                } else {
                    val mid = (latLo + latHi) / 2
                    if (on) latLo = mid else latHi = mid
                }
                even = !even
            }
        }
        return LatLng((latLo + latHi) / 2, (lngLo + lngHi) / 2) to ((latHi - latLo) to (lngHi - lngLo))
    }

    /** A Maidenhead locator ("PK06xm", "PK06xm47") → its centre and its height / width in degrees. */
    fun decodeMaidenhead(locator: String): Pair<LatLng, Pair<Double, Double>>? {
        val s = locator.trim()
        if (s.length < 2 || s.length % 2 != 0 || s.length > 10) return null
        var lat = -90.0
        var lng = -180.0
        var latSize = 180.0
        var lngSize = 360.0
        for (pair in 0 until s.length / 2) {
            val a = s[pair * 2]
            val b = s[pair * 2 + 1]
            val divisions = when {
                pair == 0 -> 18
                pair % 2 == 1 -> 10
                else -> 24
            }
            val x: Int
            val y: Int
            if (divisions == 10) {
                if (!a.isDigit() || !b.isDigit()) return null
                x = a - '0'
                y = b - '0'
            } else {
                x = a.uppercaseChar() - 'A'
                y = b.uppercaseChar() - 'A'
                if (x !in 0 until divisions || y !in 0 until divisions) return null
            }
            lngSize /= divisions
            latSize /= divisions
            lng += x * lngSize
            lat += y * latSize
        }
        return LatLng(lat + latSize / 2, lng + lngSize / 2) to (latSize to lngSize)
    }

    /** Half the diagonal, in metres, of a cell [latSize] by [lngSize] degrees at [lat]: how far its centre can be off. */
    fun cellRadiusMeters(lat: Double, latSize: Double, lngSize: Double): Double {
        val h = latSize * 111320.0
        val w = lngSize * 111320.0 * cos(rad(lat))
        return hypot(h, w) / 2
    }
}
