package com.caelivern.caepinax.core.location

import com.caelivern.caepinax.core.designsystem.theme.CoordinateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

data class FormattedCoordinate(
    val latitudeText: String,
    val longitudeText: String,
    val combined: String,
    val formatId: String
)

/**
 * Pluggable coordinate notation. Future UTM / MGRS formatters implement this interface and are
 * registered in [CoordinateFormatterRegistry] without any UI or storage changes
 * (all persisted coordinates remain canonical WGS84 degrees).
 */
interface CoordinateNotationFormatter {
    val formatId: String
    fun format(point: GeoPoint): FormattedCoordinate
    fun parse(input: String): GeoPoint?
}

private fun hemisphereLat(value: Double): String = if (normalizeZero(value) < 0.0) "S" else "N"
private fun hemisphereLon(value: Double): String = if (normalizeZero(value) < 0.0) "W" else "E"

private fun build(id: String, lat: String, lon: String) =
    FormattedCoordinate(lat, lon, "$lat, $lon", id)

object DdCoordinateFormatter : CoordinateNotationFormatter {
    override val formatId = "DD"

    override fun format(point: GeoPoint): FormattedCoordinate {
        val lat = String.format(Locale.US, "%.5f° %s", abs(normalizeZero(point.latitude)), hemisphereLat(point.latitude))
        val lon = String.format(Locale.US, "%.5f° %s", abs(normalizeZero(point.longitude)), hemisphereLon(point.longitude))
        return build(formatId, lat, lon)
    }

    override fun parse(input: String): GeoPoint? = CoordinateParser.parse(input, setOf(1))
}

object DdmCoordinateFormatter : CoordinateNotationFormatter {
    override val formatId = "DDM"

    private fun component(value: Double, hemisphere: String): String {
        // Scaled integer arithmetic guarantees 59.9996' rolls over to the next degree (never "60.000'").
        val totalMilliMinutes = (abs(normalizeZero(value)) * 60_000.0).roundToLong()
        val degrees = totalMilliMinutes / 60_000L
        val minutes = (totalMilliMinutes % 60_000L) / 1000.0
        return String.format(Locale.US, "%d°%06.3f' %s", degrees, minutes, hemisphere)
    }

    override fun format(point: GeoPoint): FormattedCoordinate =
        build(formatId, component(point.latitude, hemisphereLat(point.latitude)), component(point.longitude, hemisphereLon(point.longitude)))

    override fun parse(input: String): GeoPoint? = CoordinateParser.parse(input, setOf(2))
}

object DmsCoordinateFormatter : CoordinateNotationFormatter {
    override val formatId = "DMS"

    private fun component(value: Double, hemisphere: String): String {
        // Scaled integer arithmetic guarantees 59.96" rolls over to the next minute/degree.
        val totalDeciSeconds = (abs(normalizeZero(value)) * 36_000.0).roundToLong()
        val degrees = totalDeciSeconds / 36_000L
        val remainder = totalDeciSeconds % 36_000L
        val minutes = remainder / 600L
        val seconds = (remainder % 600L) / 10.0
        return String.format(Locale.US, "%d°%02d'%04.1f\" %s", degrees, minutes, seconds, hemisphere)
    }

    override fun format(point: GeoPoint): FormattedCoordinate =
        build(formatId, component(point.latitude, hemisphereLat(point.latitude)), component(point.longitude, hemisphereLon(point.longitude)))

    override fun parse(input: String): GeoPoint? = CoordinateParser.parse(input, setOf(3))
}

/**
 * Registry of coordinate notations. UTM and MGRS are intentionally NOT implemented in Phase 2;
 * they can be added later via [register].
 */
class CoordinateFormatterRegistry(
    initial: List<CoordinateNotationFormatter> = listOf(DdCoordinateFormatter, DmsCoordinateFormatter, DdmCoordinateFormatter)
) {
    private val formatters = LinkedHashMap<String, CoordinateNotationFormatter>()

    init {
        initial.forEach { register(it) }
    }

    fun register(formatter: CoordinateNotationFormatter) {
        formatters[formatter.formatId] = formatter
    }

    fun get(formatId: String): CoordinateNotationFormatter? = formatters[formatId]

    fun registeredIds(): List<String> = formatters.keys.toList()

    fun format(point: GeoPoint, formatId: String): FormattedCoordinate =
        (formatters[formatId] ?: DdCoordinateFormatter).format(point)

    fun format(point: GeoPoint, format: CoordinateFormat): FormattedCoordinate = format(point, format.storedName)

    /** Tries each registered formatter's parser; returns the first valid point. */
    fun parseAny(input: String): GeoPoint? = formatters.values.firstNotNullOfOrNull { it.parse(input) }

    companion object {
        val Default = CoordinateFormatterRegistry()
    }
}

internal object CoordinateParser {
    private val numberPattern = Regex("""^\d+(\.\d+)?$""")
    private val splitHemispheres = Regex("""^(.*?[NSns])\s+(.*[EWew])$""")

    fun parse(input: String, allowedPartCounts: Set<Int>): GeoPoint? {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed.length > 80) return null
        val sections: List<String> = when {
            trimmed.contains(',') || trimmed.contains(';') -> trimmed.split(',', ';')
            else -> {
                val m = splitHemispheres.matchEntire(trimmed) ?: return null
                listOf(m.groupValues[1], m.groupValues[2])
            }
        }
        if (sections.size != 2) return null
        val lat = component(sections[0], isLatitude = true, allowedPartCounts = allowedPartCounts) ?: return null
        val lon = component(sections[1], isLatitude = false, allowedPartCounts = allowedPartCounts) ?: return null
        return GeoPoint.createOrNull(lat, lon)
    }

    private fun component(raw: String, isLatitude: Boolean, allowedPartCounts: Set<Int>): Double? {
        var text = raw.trim()
        val letters = text.filter { it.isLetter() }
        if (letters.length > 1) return null
        var negativeByHemisphere = false
        var hasHemisphere = false
        if (letters.isNotEmpty()) {
            val h = letters[0].uppercaseChar()
            val valid = if (isLatitude) h == 'N' || h == 'S' else h == 'E' || h == 'W'
            if (!valid) return null
            hasHemisphere = true
            negativeByHemisphere = h == 'S' || h == 'W'
            text = text.filterNot { it.isLetter() }.trim()
        }
        var negativeBySign = false
        if (text.startsWith("-")) {
            negativeBySign = true
            text = text.substring(1)
        } else if (text.startsWith("+")) {
            text = text.substring(1)
        }
        // A negative sign combined with a hemisphere letter is ambiguous and rejected.
        if (negativeBySign && hasHemisphere) return null
        val cleaned = text.replace('°', ' ').replace('′', ' ').replace('″', ' ').replace('\'', ' ').replace('"', ' ').trim()
        if (cleaned.isEmpty()) return null
        val parts = cleaned.split(Regex("\\s+"))
        if (parts.size !in allowedPartCounts) return null
        if (parts.any { !numberPattern.matches(it) }) return null
        for (i in 0 until parts.size - 1) {
            if (parts[i].contains('.')) return null // Only the last component may be fractional.
        }
        val numbers = parts.map { it.toDouble() }
        if (numbers.size >= 2 && numbers[1] >= 60.0) return null
        if (numbers.size >= 3 && numbers[2] >= 60.0) return null
        var value = numbers[0]
        if (numbers.size >= 2) value += numbers[1] / 60.0
        if (numbers.size >= 3) value += numbers[2] / 3600.0
        val negative = negativeBySign || negativeByHemisphere
        val signed = if (negative) -value else value
        val ok = if (isLatitude) GeoPoint.isValidLatitude(signed) else GeoPoint.isValidLongitude(signed)
        return if (ok) normalizeZero(signed) else null
    }
}
