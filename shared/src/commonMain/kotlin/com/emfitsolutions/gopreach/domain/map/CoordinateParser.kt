package com.emfitsolutions.gopreach.domain.map

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.round

/** Where a candidate came from: text read in the picture, or the GPS tags the camera stored in the photo file. Never mixed up. */
enum class CoordinateSource { VISIBLE_TEXT, PHOTO_GPS_METADATA }

enum class CoordinateFormat(val label: String) {
    DECIMAL("Decimal degrees"),
    DEGREES_MINUTES_SECONDS("Degrees, minutes, seconds"),
    DEGREES_DECIMAL_MINUTES("Degrees, decimal minutes"),
    PHOTO_GPS("Photo GPS metadata"),
    UTM("UTM"),
    MGRS("MGRS"),
    USNG("US National Grid"),
    UPS("UPS (polar)"),
    PRS92("PRS92 / PTM grid"),
    PLUS_CODE("Plus Code"),
    GEOHASH("Geohash"),
    MAIDENHEAD("Maidenhead locator"),
    GEO_URI("Geo URI"),
    MAP_LINK("Map link"),
}

/**
 * One possible location. [matchedText] is exactly what was read, so the person can compare it with the picture.
 * [lat] / [lng] are always WGS 84 decimal degrees, whatever [format] the text was written in.
 */
data class CoordinateCandidate(
    val lat: Double,
    val lng: Double,
    val format: CoordinateFormat,
    val source: CoordinateSource,
    val matchedText: String,
    /** The reference system the text was written in ("WGS 84", "PRS92 (Clarke 1866), zone III" …). */
    val datum: String = "WGS 84",
    /** How far the true point can be from [lat] / [lng], in metres: the written precision, or the area a code covers. */
    val uncertaintyMeters: Double? = null,
    /** 0–1: how sure the reader is that this is what was written. */
    val confidence: Double = 1.0,
    /** True when the person must confirm it: a character was corrected, the order or hemisphere was unclear, a guess was needed. */
    val needsConfirmation: Boolean = false,
    /** Why it needs a look ("Read “O” as “0”", "read as longitude, latitude" …). */
    val notes: List<String> = emptyList(),
)

/** A location reference that was recognised but cannot be turned into coordinates here (and why). */
data class UnresolvedReference(val text: String, val format: CoordinateFormat, val reason: String)

/** Everything found in a text. */
data class CoordinateReading(val candidates: List<CoordinateCandidate>, val unresolved: List<UnresolvedReference>)

/**
 * What a reader may use besides the text: a [reference] location (the device's position, or the territory) for short
 * Plus Codes and to order two interpretations, and a [locality] lookup for a Plus Code written with a town name
 * ("G5JH+CR Solano, Nueva Vizcaya").
 */
class CoordinateContext(
    val reference: LatLng? = null,
    val referenceLabel: String = "your current location",
    val locality: ((String) -> LatLng?)? = null,
)

/** Collects what the readers find; the first reader to claim a stretch of text keeps it. */
class CoordinateSink internal constructor() {
    internal val candidates = mutableListOf<CoordinateCandidate>()
    internal val unresolved = mutableListOf<UnresolvedReference>()
    private val taken = mutableListOf<IntRange>()

    fun isTaken(r: IntRange) = taken.any { it.first <= r.last && r.first <= it.last }

    fun claim(r: IntRange) { taken += r }

    internal fun ranges(): List<IntRange> = taken.toList()

    /** Adds [c] (when its text is free and its coordinates are valid) and claims [r]. */
    fun add(c: CoordinateCandidate, r: IntRange): Boolean {
        if (isTaken(r) || !CoordinateParser.valid(c.lat, c.lng)) return false
        include(c)
        taken += r
        return true
    }

    /** Adds [c] as another reading of text already claimed (one of two interpretations). */
    fun include(c: CoordinateCandidate) {
        if (!CoordinateParser.valid(c.lat, c.lng)) return
        if (candidates.none { abs(it.lat - c.lat) < 1e-6 && abs(it.lng - c.lng) < 1e-6 }) candidates += c
    }

    fun unresolved(u: UnresolvedReference, r: IntRange) {
        if (isTaken(r)) return
        unresolved += u
        taken += r
    }
}

/** One coordinate format. A new format is supported by writing one more reader and listing it in [CoordinateParser.readers]. */
interface CoordinateFormatReader {
    fun read(text: String, context: CoordinateContext, sink: CoordinateSink)
}

/**
 * Finds locations in text read from a picture (OCR), pasted or typed: decimal degrees, degrees-minutes-seconds and
 * degrees-decimal-minutes (with N/S/E/W before or after), UTM, MGRS / USNG, UPS, PRS92 (PTM zones I–V), Plus Codes, Geohash,
 * Maidenhead, geo: URIs and map links. Everything is converted to WGS 84 decimal degrees on the device.
 *
 * It only reports what is written: a lone number, a pair outside the valid ranges, or text with no coordinates gives
 * nothing. Nothing is silently corrected: a value that needed an OCR repair (O→0, I→1, S→5, B→8, Z→2), a reversed pair or
 * an unclear hemisphere comes back with [CoordinateCandidate.needsConfirmation] and the reason in its notes.
 * The Ministry Coordinates Tracker's coordinate_reader.dart follows the same rules and the same test cases.
 */
object CoordinateParser {

    /** The readers, in order: the more specific a format, the earlier it may claim its text. */
    val readers: List<CoordinateFormatReader> = listOf(
        GeoUriReader, MapLinkReader, PlusCodeReader, MgrsReader, Prs92Reader, UpsReader, UtmReader, GeohashReader,
        MaidenheadReader, LabelledDecimalReader, DmsReader, DdmReader, DecimalReader,
    )

    private val repairable: List<CoordinateFormatReader> = listOf(LabelledDecimalReader, DmsReader, DdmReader, DecimalReader)

    /** Every location in [text] (and the references that could not be converted). [extra] readers run first. */
    fun read(text: String, context: CoordinateContext = CoordinateContext(), extra: List<CoordinateFormatReader> = emptyList()): CoordinateReading {
        val sink = CoordinateSink()
        val flat = normalize(text)
        (extra + readers).forEach { it.read(flat, context, sink) }
        // A second pass with the usual OCR slips repaired, only for text the first pass could not read.
        val (fixed, fixes) = ocrRepaired(flat)
        if (fixes.isNotEmpty()) {
            val repaired = CoordinateSink().also { s -> sink.ranges().forEach(s::claim) }
            repairable.forEach { it.read(fixed, context, repaired) }
            for (c in repaired.candidates) {
                val start = fixed.indexOf(c.matchedText)
                if (start < 0) continue
                val used = fixes.filter { it.index in start until start + c.matchedText.length }
                if (used.isEmpty()) continue
                sink.include(
                    c.copy(
                        matchedText = flat.substring(start, start + c.matchedText.length),
                        confidence = minOf(c.confidence, 0.6),
                        needsConfirmation = true,
                        notes = c.notes + used.map { "Read “${it.from}” as “${it.to}”" },
                    ),
                )
            }
        }
        return CoordinateReading(sink.candidates.toList(), sink.unresolved.toList())
    }

    /** The coordinate candidates of [text] (see [read]). */
    fun findCandidates(text: String, context: CoordinateContext = CoordinateContext()): List<CoordinateCandidate> = read(text, context).candidates

    // ------------------------------------------------------------------ shared helpers

    internal fun valid(lat: Double, lng: Double) = lat.isFinite() && lng.isFinite() && lat in -90.0..90.0 && lng in -180.0..180.0

    /** Seven decimal places (about a centimetre): no written precision is lost. */
    internal fun r7(v: Double) = round(v * 10_000_000) / 10_000_000

    internal fun num(s: String) = s.replace(" ", "").replace(',', '.').toDouble()

    /** One line of text, with dashes as minus signs and "16. 519" as "16.519" (same meaning, nothing guessed). */
    internal fun normalize(text: String): String = text
        .replace(Regex("[\\r\\n\\t]"), " ")
        .replace('−', '-').replace('–', '-').replace('—', '-')
        .replace(spacedPoint, ".")

    private val spacedPoint = Regex("(?<=\\d)\\.\\s+(?=\\d)")

    internal class Fix(val index: Int, val from: Char, val to: Char)

    private val ocrDigit = mapOf('O' to '0', 'o' to '0', 'D' to '0', 'I' to '1', 'l' to '1', '|' to '1', 'S' to '5', 's' to '5', 'B' to '8', 'Z' to '2', 'z' to '2')

    /** [text] with letters read in place of digits inside numbers repaired, one for one (so every index still matches). */
    internal fun ocrRepaired(text: String): Pair<String, List<Fix>> {
        val chars = text.toCharArray()
        val fixes = mutableListOf<Fix>()
        fun digitish(c: Char?) = c != null && (c.isDigit() || c == '.' || c == ',')
        for (i in chars.indices) {
            val c = chars[i]
            val to = ocrDigit[c] ?: continue
            val prev = chars.getOrNull(i - 1)
            val next = chars.getOrNull(i + 1)
            val next2 = chars.getOrNull(i + 2)
            val inside = prev != null && (prev.isDigit() || ((prev == '.' || prev == ',') && chars.getOrNull(i - 2)?.isDigit() == true)) &&
                (next?.isDigit() == true || next in setOf('.', '°', '\'', '"'))
            // At the start of a number ("l21.18", "O.5"), but never S / s there: that is a hemisphere ("S 33.8").
            val leading = (prev == null || prev == ' ' || prev == '-') && c != 'S' && c != 's' && digitish(next) && (next2 == null || digitish(next2) || next2 == '°')
            if (inside || leading) {
                chars[i] = to
                fixes += Fix(i, c, to)
            }
        }
        return chars.concatToString() to fixes
    }

    /** Metres that half a unit of the last written decimal place of a latitude / longitude stands for. */
    internal fun decimalUncertainty(lat: Double, places: Int): Double {
        val half = 0.5 * 10.0.pow(-places)
        return hypot(half * 111320.0, half * 111320.0 * cos(lat * kotlin.math.PI / 180))
    }

    internal fun places(s: String): Int {
        val t = s.trim()
        val i = maxOf(t.lastIndexOf('.'), t.lastIndexOf(','))
        return if (i < 0) 0 else t.length - i - 1
    }

    internal fun signed(value: Double, hemisphere: String?, negative: Boolean): Double {
        val v = abs(value)
        val south = hemisphere != null && hemisphere.uppercase() in setOf("S", "W")
        return if (south || negative) -v else v
    }

    /**
     * The hemisphere letters of two values, from letters written before ([preA], [preB]) or after ([sufA], [sufB]) each.
     * In "N 14.5 W 87.2" the "W" is read right after the first number, but it belongs to the second.
     */
    internal fun hemispheres(preA: String, sufA: String, preB: String, sufB: String): Pair<String, String> =
        if (preA.isNotEmpty()) preA to preB.ifEmpty { sufB }.ifEmpty { sufA } else sufA to preB.ifEmpty { sufB }

    /** Two read values in latitude / longitude order using their hemisphere letters, or null when the letters contradict each other. */
    internal fun orient(a: Double, hemA: String, negA: Boolean, b: Double, hemB: String, negB: Boolean): Pair<Double, Double>? {
        val ha = hemA.uppercase(); val hb = hemB.uppercase()
        val aIsLng = ha in setOf("E", "W"); val bIsLat = hb in setOf("N", "S")
        val aIsLat = ha in setOf("N", "S"); val bIsLng = hb in setOf("E", "W")
        if ((aIsLat && bIsLat) || (aIsLng && bIsLng)) return null
        return if (aIsLng || bIsLat) signed(b, hemB, negB) to signed(a, hemA, negA) else signed(a, hemA, negA) to signed(b, hemB, negB)
    }

    /**
     * A pair written without hemisphere letters is latitude, longitude. When the first value cannot be a latitude but the
     * second can, they were most likely written the other way round: the candidate is swapped and flagged.
     */
    internal fun pairCandidate(a: Double, b: Double, letters: Boolean, format: CoordinateFormat, text: String, uncertainty: Double?, notes: List<String> = emptyList()): CoordinateCandidate {
        if (!letters && abs(a) > 90 && abs(b) <= 90 && abs(a) <= 180) {
            return CoordinateCandidate(r7(b), r7(a), format, CoordinateSource.VISIBLE_TEXT, text, uncertaintyMeters = uncertainty, confidence = 0.6, needsConfirmation = true,
                notes = notes + "The first number cannot be a latitude: read as longitude, latitude (please confirm)")
        }
        return CoordinateCandidate(r7(a), r7(b), format, CoordinateSource.VISIBLE_TEXT, text, uncertaintyMeters = uncertainty,
            confidence = if (notes.isEmpty()) 0.95 else 0.6, needsConfirmation = notes.isNotEmpty(), notes = notes)
    }
}

// ====================================================================== the readers

private const val NUM_DEG = """\s*(?:[°º˚*®]|deg\b|d\b|o(?=\s*\d))?\s*"""
private const val MIN_MARK = """\s*['’′´`‘]\s*"""
private const val SEC_MARK = """\s*(?:["”″“]|''|’’|′′)\s*"""
private const val HEM = """\s*([NSEWnsew](?![A-Za-z]))?"""
private const val PRE = """(?:([NSEWnsew])\s*)?"""
private const val SEP = """\s*[,;/|]?\s*"""

/** Decimal degrees: "14.5995, 120.9842", "14.5995° N, 120.9842° E", "N 14.5995 E 120.9842", one per line too. */
internal object DecimalReader : CoordinateFormatReader {
    private val decimal = Regex("""(?:([NSns])\s*)?(-?\d{1,3}[.,]\d{3,})$NUM_DEG$HEM$SEP(?:([EWew])\s*)?(-?\d{1,3}[.,]\d{3,})$NUM_DEG([NSEWnsew](?![A-Za-z]))?""")

    override fun read(text: String, context: CoordinateContext, sink: CoordinateSink) {
        for (m in decimal.findAll(text)) {
            if (sink.isTaken(m.range)) continue
            val g = m.groupValues
            val a = CoordinateParser.num(g[2]); val b = CoordinateParser.num(g[5])
            val (hemA, hemB) = CoordinateParser.hemispheres(g[1], g[3], g[4], g[6])
            val notes = mutableListOf<String>()
            if ((a < 0 && hemA.isNotEmpty()) || (b < 0 && hemB.isNotEmpty())) notes += "Both a minus sign and a direction letter: please confirm the hemisphere"
            val (lat, lng) = CoordinateParser.orient(abs(a), hemA, a < 0, abs(b), hemB, b < 0) ?: continue
            val unc = CoordinateParser.decimalUncertainty(lat, minOf(CoordinateParser.places(g[2]), CoordinateParser.places(g[5])))
            sink.add(CoordinateParser.pairCandidate(lat, lng, hemA.isNotEmpty() || hemB.isNotEmpty(), CoordinateFormat.DECIMAL, m.value.trim(), unc, notes), m.range)
        }
    }
}

/** "Lat 16.526037° Long 121.176100°", "Latitude: 16.5 N  Longitude: 121.1 E" (GPS camera stamps). */
internal object LabelledDecimalReader : CoordinateFormatReader {
    private val labelled = Regex(
        """\blat(?:itude)?\.?\s*[:=]?\s*(-?\d{1,3}[.,]\d{3,})\s*[°º˚*®"”″]?\s*([NSns](?![A-Za-z]))?[\s,;/|]*\b(?:long(?:itude)?|lng|lon)\.?\s*[:=]?\s*(-?\d{1,3}[.,]\d{3,})\s*[°º˚*®"”″]?\s*([EWew](?![A-Za-z]))?""",
        RegexOption.IGNORE_CASE,
    )

    override fun read(text: String, context: CoordinateContext, sink: CoordinateSink) {
        for (m in labelled.findAll(text)) {
            val g = m.groupValues
            val a = CoordinateParser.num(g[1]); val b = CoordinateParser.num(g[3])
            val lat = CoordinateParser.signed(a, g[2], a < 0)
            val lng = CoordinateParser.signed(b, g[4], b < 0)
            val unc = CoordinateParser.decimalUncertainty(lat, minOf(CoordinateParser.places(g[1]), CoordinateParser.places(g[3])))
            sink.add(CoordinateCandidate(CoordinateParser.r7(lat), CoordinateParser.r7(lng), CoordinateFormat.DECIMAL, CoordinateSource.VISIBLE_TEXT, m.value.trim(), uncertaintyMeters = unc, confidence = 0.97), m.range)
        }
    }
}

/** 16°31'09.42"N 121°10'53.62"E, N16°31'09.42" E121°10'53.62", and spaced "16 31 09.42 N 121 10 53.62 E". */
internal object DmsReader : CoordinateFormatReader {
    private const val SECONDS = """(\d{1,2}(?:[.,]\d+)?)"""
    private val marked = Regex("""$PRE(-?\d{1,3})$NUM_DEG(\d{1,2})$MIN_MARK$SECONDS$SEC_MARK$HEM$SEP$PRE(-?\d{1,3})$NUM_DEG(\d{1,2})$MIN_MARK$SECONDS$SEC_MARK$HEM""")
    private val spaced = Regex("""(?<![\d.])(\d{1,3})\s+(\d{1,2})\s+$SECONDS\s*([NSns])\b$SEP(\d{1,3})\s+(\d{1,2})\s+$SECONDS\s*([EWew])\b""")

    override fun read(text: String, context: CoordinateContext, sink: CoordinateSink) {
        for (m in marked.findAll(text)) {
            val g = m.groupValues
            val (hA, hB) = CoordinateParser.hemispheres(g[1], g[5], g[6], g[10])
            add(sink, m, g[2], g[3], g[4], hA, g[7], g[8], g[9], hB)
        }
        for (m in spaced.findAll(text)) {
            val g = m.groupValues
            add(sink, m, g[1], g[2], g[3], g[4], g[5], g[6], g[7], g[8])
        }
    }

    private fun add(sink: CoordinateSink, m: MatchResult, dA: String, mA: String, sA: String, hA: String, dB: String, mB: String, sB: String, hB: String) {
        if (sink.isTaken(m.range)) return
        val minA = mA.toInt(); val secA = CoordinateParser.num(sA); val minB = mB.toInt(); val secB = CoordinateParser.num(sB)
        if (minA > 59 || secA >= 60 || minB > 59 || secB >= 60) return
        val a = dA.toInt(); val b = dB.toInt()
        val (lat, lng) = CoordinateParser.orient(
            abs(a) + minA / 60.0 + secA / 3600.0, hA, dA.startsWith("-"),
            abs(b) + minB / 60.0 + secB / 3600.0, hB, dB.startsWith("-"),
        ) ?: return
        val unc = CoordinateParser.decimalUncertainty(lat, 0) * 10.0.pow(-minOf(CoordinateParser.places(sA), CoordinateParser.places(sB))) / 3600.0
        sink.add(CoordinateParser.pairCandidate(lat, lng, hA.isNotEmpty() || hB.isNotEmpty(), CoordinateFormat.DEGREES_MINUTES_SECONDS, m.value.trim(), unc), m.range)
    }
}

/** 16°31.15704'N 121°10.89372'E, and spaced "16 31.157 N 121 10.894 E". */
internal object DdmReader : CoordinateFormatReader {
    private const val MINUTES = """(\d{1,2}(?:[.,]\d+)?)"""
    private val marked = Regex("""$PRE(-?\d{1,3})$NUM_DEG$MINUTES$MIN_MARK$HEM$SEP$PRE(-?\d{1,3})$NUM_DEG$MINUTES$MIN_MARK$HEM""")
    private val spaced = Regex("""(?<![\d.])(\d{1,3})\s+(\d{1,2}[.,]\d+)\s*([NSns])\b$SEP(\d{1,3})\s+(\d{1,2}[.,]\d+)\s*([EWew])\b""")

    override fun read(text: String, context: CoordinateContext, sink: CoordinateSink) {
        for (m in marked.findAll(text)) {
            val g = m.groupValues
            val (hA, hB) = CoordinateParser.hemispheres(g[1], g[4], g[5], g[8])
            add(sink, m, g[2], g[3], hA, g[6], g[7], hB)
        }
        for (m in spaced.findAll(text)) {
            val g = m.groupValues
            add(sink, m, g[1], g[2], g[3], g[4], g[5], g[6])
        }
    }

    private fun add(sink: CoordinateSink, m: MatchResult, dA: String, mA: String, hA: String, dB: String, mB: String, hB: String) {
        if (sink.isTaken(m.range)) return
        val minA = CoordinateParser.num(mA); val minB = CoordinateParser.num(mB)
        if (minA >= 60 || minB >= 60) return
        val a = dA.toInt(); val b = dB.toInt()
        val (lat, lng) = CoordinateParser.orient(abs(a) + minA / 60, hA, dA.startsWith("-"), abs(b) + minB / 60, hB, dB.startsWith("-")) ?: return
        val unc = CoordinateParser.decimalUncertainty(lat, 0) * 10.0.pow(-minOf(CoordinateParser.places(mA), CoordinateParser.places(mB))) / 60.0
        sink.add(CoordinateParser.pairCandidate(lat, lng, hA.isNotEmpty() || hB.isNotEmpty(), CoordinateFormat.DEGREES_DECIMAL_MINUTES, m.value.trim(), unc), m.range)
    }
}

/** geo:16.519284,121.181562;u=12 (RFC 5870), and geo:0,0?q=16.5,121.1 (Android). */
internal object GeoUriReader : CoordinateFormatReader {
    private val uri = Regex("""geo:\s*(-?\d{1,3}(?:\.\d+)?)\s*,\s*(-?\d{1,3}(?:\.\d+)?)(?:\s*,\s*-?\d+(?:\.\d+)?)?((?:;[A-Za-z-]+=[^;\s?&]+)*)(?:\?q=(-?\d{1,3}(?:\.\d+)?)\s*,\s*(-?\d{1,3}(?:\.\d+)?))?\S*""", RegexOption.IGNORE_CASE)

    override fun read(text: String, context: CoordinateContext, sink: CoordinateSink) {
        for (m in uri.findAll(text)) {
            val g = m.groupValues
            val params = g[3].split(';').filter { it.contains('=') }.associate { it.substringBefore('=').lowercase() to it.substringAfter('=') }
            val crs = params["crs"]
            if (crs != null && crs.lowercase() != "wgs84") {
                sink.unresolved(UnresolvedReference(m.value, CoordinateFormat.GEO_URI, "Coordinate system “$crs” is not supported"), m.range)
                continue
            }
            val (latS, lngS) = if (g[4].isNotEmpty() && g[1].toDouble() == 0.0 && g[2].toDouble() == 0.0) g[4] to g[5] else g[1] to g[2]
            val lat = latS.toDouble(); val lng = lngS.toDouble()
            val unc = params["u"]?.toDoubleOrNull() ?: CoordinateParser.decimalUncertainty(lat, minOf(CoordinateParser.places(latS), CoordinateParser.places(lngS)))
            sink.add(CoordinateCandidate(CoordinateParser.r7(lat), CoordinateParser.r7(lng), CoordinateFormat.GEO_URI, CoordinateSource.VISIBLE_TEXT, m.value.trim(), uncertaintyMeters = unc, confidence = 0.99), m.range)
        }
    }
}

/** Google Maps, OpenStreetMap, Apple Maps, Waze and Bing links that carry coordinates; short links need the internet. */
internal object MapLinkReader : CoordinateFormatReader {
    private val url = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val shortLink = Regex("""^https?://(?:maps\.app\.goo\.gl|goo\.gl/maps|g\.co/kgs|maps\.apple/p/|waze\.com/ul/[a-z0-9]+$)""", RegexOption.IGNORE_CASE)
    private const val D = """(-?\d{1,3}\.\d+)"""
    private val patterns = listOf(
        Regex("""!3d$D!4d$D"""), // the place's own pin
        Regex("""[?&](?:q|query|ll|sll|daddr|destination|center|cp|coordinates)=(?:loc:)?$D\s*(?:,|~)\s*$D""", RegexOption.IGNORE_CASE),
        Regex("""[?&]mlat=$D&mlon=$D"""),
        Regex("""#map=\d+(?:\.\d+)?/$D/$D"""),
        Regex("""@$D,$D"""), // the map camera
    )

    override fun read(text: String, context: CoordinateContext, sink: CoordinateSink) {
        for (m in url.findAll(text)) {
            val link = m.value.replace("%2C", ",", ignoreCase = true).replace("%20", " ").replace("%2B", "+", ignoreCase = true).trimEnd('.', ')', ',')
            val hit = patterns.firstNotNullOfOrNull { it.find(link) }
            if (hit != null) {
                val lat = hit.groupValues[1].toDouble(); val lng = hit.groupValues[2].toDouble()
                val unc = CoordinateParser.decimalUncertainty(lat, minOf(CoordinateParser.places(hit.groupValues[1]), CoordinateParser.places(hit.groupValues[2])))
                sink.add(CoordinateCandidate(CoordinateParser.r7(lat), CoordinateParser.r7(lng), CoordinateFormat.MAP_LINK, CoordinateSource.VISIBLE_TEXT, link, uncertaintyMeters = unc, confidence = 0.98), m.range)
            } else if (shortLink.containsMatchIn(link)) {
                sink.unresolved(UnresolvedReference(link, CoordinateFormat.MAP_LINK, "A short map link: open it once with the internet to see its coordinates"), m.range)
            }
        }
    }
}

/** Full Plus Codes ("7Q63G5JH+CR"), and short ones ("G5JH+CR Solano") completed with a town or a reference location. */
internal object PlusCodeReader : CoordinateFormatReader {
    private const val C = "[23456789CFGHJMPQRVWXcfghjmpqrvwx]"
    private val full = Regex("""(?<![0-9A-Za-z+])($C{8}\+$C{2,7})(?![0-9A-Za-z])""")
    private val short = Regex("""(?<![0-9A-Za-z+])($C{4}(?:$C{2})?\+$C{2,3})(?![0-9A-Za-z])(?:\s*,?\s*([A-Za-zñÑ][A-Za-zñÑ .'-]{2,60}))?""")

    override fun read(text: String, context: CoordinateContext, sink: CoordinateSink) {
        for (m in full.findAll(text)) {
            val code = m.groupValues[1].uppercase()
            val (centre, size) = Geodesy.decodePlusCode(code) ?: continue
            sink.add(CoordinateCandidate(CoordinateParser.r7(centre.lat), CoordinateParser.r7(centre.lng), CoordinateFormat.PLUS_CODE, CoordinateSource.VISIBLE_TEXT, code,
                uncertaintyMeters = Geodesy.cellRadiusMeters(centre.lat, size.first, size.second), confidence = 0.97,
                notes = listOf("A Plus Code names an area: this is its centre")), m.range)
        }
        for (m in short.findAll(text)) {
            if (sink.isTaken(m.range)) continue
            val code = m.groupValues[1].uppercase()
            if (!Geodesy.isShortPlusCode(code)) continue
            val place = m.groupValues[2].trim().trimEnd(',', '.')
            val fromPlace = place.takeIf { it.isNotEmpty() }?.let { p -> context.locality?.invoke(p)?.let { it to p } }
            val reference = fromPlace?.first ?: context.reference
            if (reference == null) {
                sink.unresolved(UnresolvedReference(m.value.trim(), CoordinateFormat.PLUS_CODE,
                    if (place.isEmpty()) "A short Plus Code: it needs a town or your current location to be found" else "A short Plus Code: “$place” is not a place this device knows"), m.range)
                continue
            }
            val fullCode = Geodesy.recoverPlusCode(code, reference) ?: continue
            val (centre, size) = Geodesy.decodePlusCode(fullCode) ?: continue
            sink.add(CoordinateCandidate(CoordinateParser.r7(centre.lat), CoordinateParser.r7(centre.lng), CoordinateFormat.PLUS_CODE, CoordinateSource.VISIBLE_TEXT, m.value.trim(),
                uncertaintyMeters = Geodesy.cellRadiusMeters(centre.lat, size.first, size.second), confidence = 0.8, needsConfirmation = true,
                notes = listOf("Short Plus Code completed as $fullCode near ${fromPlace?.second ?: context.referenceLabel}: please confirm")), m.range)
        }
    }
}

/** MGRS ("51P UT 12345 67890", "51PUT1234567890") and USNG (the same grid, usually written with the word USNG). */
internal object MgrsReader : CoordinateFormatReader {
    private val ref = Regex("""(?<![0-9A-Za-z])(\d{1,2})\s?([C-HJ-NP-Xc-hj-np-x])\s?([A-HJ-NP-Za-hj-np-z])([A-HJ-NP-Va-hj-np-v])\s?(\d{1,5}\s+\d{1,5}|\d{2,10})(?![0-9A-Za-z])""")

    override fun read(text: String, context: CoordinateContext, sink: CoordinateSink) {
        val usng = text.contains("USNG", ignoreCase = true) || text.contains("National Grid", ignoreCase = true)
        for (m in ref.findAll(text)) {
            val g = m.groupValues
            val digits = g[5].trim()
            val parts = if (digits.contains(' ')) digits.split(Regex("\\s+"))
            else if (digits.length % 2 == 0) listOf(digits.substring(0, digits.length / 2), digits.substring(digits.length / 2)) else continue
            if (parts.size != 2 || parts[0].length != parts[1].length) continue
            val (p, unit) = Geodesy.mgrsToLatLng(g[1].toInt(), g[2][0], g[3][0], g[4][0], parts[0], parts[1]) ?: continue
            sink.add(CoordinateCandidate(CoordinateParser.r7(p.lat), CoordinateParser.r7(p.lng), if (usng) CoordinateFormat.USNG else CoordinateFormat.MGRS, CoordinateSource.VISIBLE_TEXT, m.value.trim(),
                uncertaintyMeters = unit * 0.7072, confidence = 0.95,
                notes = if (unit > 1) listOf("A ${unit.toInt()} m grid square: this is its centre") else emptyList()), m.range)
        }
    }
}

/** UTM: "51P 316483 1827264", "Zone 51N E 316483 N 1827264", "UTM 51 North 316483mE 1827264mN". */
internal object UtmReader : CoordinateFormatReader {
    private val utm = Regex(
        """(?:\bUTM\b\s*[:=]?\s*)?(?:\bzone\b\s*[:=]?\s*)?(?<![0-9A-Za-z])(\d{1,2})\s?(?:([C-HJ-NP-Xc-hj-np-x])(?![A-Za-z])|\s(north|south)\b)\s*[,;]?\s*(?:E(?:asting)?\s*[:=]?\s*)?(\d{6}(?:[.,]\d+)?)\s*(?:m\s?E\b|mE\b|m\b|E\b)?\s*[,;]?\s*(?:N(?:orthing)?\s*[:=]?\s*)?(\d{6,7}(?:[.,]\d+)?)\s*(?:m\s?N\b|mN\b|m\b|N\b)?""",
        RegexOption.IGNORE_CASE,
    )

    override fun read(text: String, context: CoordinateContext, sink: CoordinateSink) {
        val saysWgs84 = text.contains("WGS", ignoreCase = true)
        for (m in utm.findAll(text)) {
            if (sink.isTaken(m.range)) continue
            val g = m.groupValues
            val zone = g[1].toInt()
            if (zone !in 1..60) continue
            val e = CoordinateParser.num(g[4]); val n = CoordinateParser.num(g[5])
            if (e !in 100000.0..900000.0 || n > 10000000) continue
            val letter = g[2].uppercase()
            val word = g[3].lowercase()
            // "N" is both the band just north of the equator and "north"; "S" is a northern band (32–40°N) but also "south".
            val hemispheres = when {
                word == "north" -> listOf(true)
                word == "south" -> listOf(false)
                letter == "S" -> listOf(true, false)
                else -> listOf((Geodesy.bandSouth(letter[0]) ?: continue) >= 0)
            }
            val band = if (word.isEmpty() && letter != "S" && letter != "N") Geodesy.bandSouth(letter[0]) else null
            val options = hemispheres.map { north -> Geodesy.utmToLatLng(zone, north, e, n) to north }
                .filter { (p, _) -> band == null || p.lat in (band - 0.5)..(band + 8.5) }
            if (options.isEmpty()) continue
            val ambiguous = options.size > 1
            val ref = context.reference
            val ordered = if (ambiguous && ref != null) options.sortedBy { abs(it.first.lat - ref.lat) } else options
            val unc = 0.7072 * 10.0.pow(-minOf(CoordinateParser.places(g[4]), CoordinateParser.places(g[5])))
            ordered.forEachIndexed { i, (p, north) ->
                val notes = buildList {
                    if (!saysWgs84) add("UTM datum taken as WGS 84 (as GPS devices use): confirm if the source says otherwise")
                    if (ambiguous) add("“${zone}S” can be latitude band S (north) or the southern hemisphere: this is the ${if (north) "northern" else "southern"} reading")
                }
                val c = CoordinateCandidate(CoordinateParser.r7(p.lat), CoordinateParser.r7(p.lng), CoordinateFormat.UTM, CoordinateSource.VISIBLE_TEXT, m.value.trim(),
                    uncertaintyMeters = unc, confidence = if (ambiguous) 0.5 else 0.85, needsConfirmation = true, notes = notes)
                if (i == 0) sink.add(c, m.range) else sink.include(c)
            }
        }
    }
}

/** UPS (polar regions): "UPS Z 2426773E 1530125N" (Y / Z north, A / B south). */
internal object UpsReader : CoordinateFormatReader {
    private val ups = Regex("""\bUPS\b\s*[:=]?\s*([ABYZabyz])\s*(\d{6,7}(?:[.,]\d+)?)\s*(?:m?E\b)?\s*[,;]?\s*(\d{6,7}(?:[.,]\d+)?)\s*(?:m?N\b)?""", RegexOption.IGNORE_CASE)

    override fun read(text: String, context: CoordinateContext, sink: CoordinateSink) {
        for (m in ups.findAll(text)) {
            val g = m.groupValues
            val north = g[1].uppercase() in setOf("Y", "Z")
            val p = Geodesy.upsToLatLng(north, CoordinateParser.num(g[2]), CoordinateParser.num(g[3]))
            if (abs(p.lat) < 79.5) continue // UPS is for the polar caps only
            sink.add(CoordinateCandidate(CoordinateParser.r7(p.lat), CoordinateParser.r7(p.lng), CoordinateFormat.UPS, CoordinateSource.VISIBLE_TEXT, m.value.trim(), uncertaintyMeters = 0.7072, confidence = 0.9), m.range)
        }
    }
}

/**
 * PRS92 / PTM grid coordinates, only with the system and the zone written: "PRS92 Zone III E 515234.12 N 1826732.45".
 * Converted with the EPSG:15708 datum shift (about a metre).
 */
internal object Prs92Reader : CoordinateFormatReader {
    private val prs = Regex(
        """(?:PRS\s*-?\s*'?\s*92|\bPTM\b|Philippine (?:Transverse Mercator|Reference System))[^0-9]{0,40}?zone\s*[:=]?\s*(V|IV|III|II|I|[1-5])\b([^0-9]{0,30}?)(\d{6}(?:[.,]\d+)?)\s*(?:m\b)?[^0-9]{0,20}?(\d{6,7}(?:[.,]\d+)?)""",
        RegexOption.IGNORE_CASE,
    )

    override fun read(text: String, context: CoordinateContext, sink: CoordinateSink) {
        for (m in prs.findAll(text)) {
            val g = m.groupValues
            val zone = when (g[1].uppercase()) { "I", "1" -> 1; "II", "2" -> 2; "III", "3" -> 3; "IV", "4" -> 4; else -> 5 }
            var e = CoordinateParser.num(g[3]); var n = CoordinateParser.num(g[4])
            // "N 1826732 E 515234": a northing label before the first number swaps them.
            if (Regex("""\bN(?:orthing)?\b""", RegexOption.IGNORE_CASE).containsMatchIn(g[2])) { val t = e; e = n; n = t }
            if (e !in 100000.0..900000.0 || n !in 400000.0..2500000.0) continue
            val p = Geodesy.prs92ToWgs84(zone, e, n) ?: continue
            sink.add(CoordinateCandidate(CoordinateParser.r7(p.lat), CoordinateParser.r7(p.lng), CoordinateFormat.PRS92, CoordinateSource.VISIBLE_TEXT, m.value.trim(),
                datum = "PRS92 (Clarke 1866), zone ${g[1].uppercase()}", uncertaintyMeters = 1.5, confidence = 0.9,
                notes = listOf("Converted from PRS92 to WGS 84 (the datum shift is good to about a metre)")), m.range)
        }
    }
}

/** Geohash, only when it says so ("geohash wdq3s4dq", geohash.org/wdq3s4dq): a bare one looks like any code. */
internal object GeohashReader : CoordinateFormatReader {
    private val hash = Regex("""(?:\bgeohash\b\s*[:=]?\s*|geohash\.org/)([0-9b-hjkmnp-zB-HJKMNP-Z]{4,12})\b""", RegexOption.IGNORE_CASE)

    override fun read(text: String, context: CoordinateContext, sink: CoordinateSink) {
        for (m in hash.findAll(text)) {
            val (centre, size) = Geodesy.decodeGeohash(m.groupValues[1]) ?: continue
            sink.add(CoordinateCandidate(CoordinateParser.r7(centre.lat), CoordinateParser.r7(centre.lng), CoordinateFormat.GEOHASH, CoordinateSource.VISIBLE_TEXT, m.value.trim(),
                uncertaintyMeters = Geodesy.cellRadiusMeters(centre.lat, size.first, size.second), confidence = 0.9,
                notes = listOf("A geohash names an area: this is its centre")), m.range)
        }
    }
}

/** Maidenhead locators: labelled ("Locator PK06xm"), or in their usual form ("PK06xm47"), which then needs a look. */
internal object MaidenheadReader : CoordinateFormatReader {
    private val labelled = Regex("""\b(?:maidenhead|locator|grid\s*square|qth)\b\s*[:=]?\s*([A-Ra-r]{2}\d{2}(?:[A-Xa-x]{2}(?:\d{2}(?:[A-Xa-x]{2})?)?)?)\b""", RegexOption.IGNORE_CASE)
    private val bare = Regex("""(?<![0-9A-Za-z])([A-R]{2}\d{2}[a-x]{2}(?:\d{2}(?:[a-x]{2})?)?)(?![0-9A-Za-z])""")

    override fun read(text: String, context: CoordinateContext, sink: CoordinateSink) {
        for ((regex, sure) in listOf(labelled to true, bare to false)) for (m in regex.findAll(text)) {
            if (sink.isTaken(m.range)) continue
            val (centre, size) = Geodesy.decodeMaidenhead(m.groupValues[1]) ?: continue
            sink.add(CoordinateCandidate(CoordinateParser.r7(centre.lat), CoordinateParser.r7(centre.lng), CoordinateFormat.MAIDENHEAD, CoordinateSource.VISIBLE_TEXT, m.value.trim(),
                uncertaintyMeters = Geodesy.cellRadiusMeters(centre.lat, size.first, size.second), confidence = if (sure) 0.9 else 0.5, needsConfirmation = !sure,
                notes = listOf("A Maidenhead locator names an area: this is its centre") + (if (sure) emptyList() else listOf("Looks like a Maidenhead locator: please confirm"))), m.range)
        }
    }
}
