package com.sarx.kmlrecorder.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.Deflater
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.ceil

/**
 * Generates minimal OGC KML 2.2 files containing ONLY <Placemark><Point> elements,
 * matching sweep_preview.kml and export_waypoints_kml() in sarx-drone.
 *
 * Rules enforced:
 * - Only <Placemark><Point> (no <Polygon> or <LineString>).
 * - Coordinate order is strictly lon,lat,0.00 (8 decimals ~ 1.1 mm resolution).
 * - Strict XML escaping on <name>.
 * - Valid UTF-8 with a single trailing newline.
 */
object KmlSerializer {
    const val MIME_TYPE_KML = "application/vnd.google-earth.kml+xml"
    const val MIME_TYPE_GENERIC = "application/octet-stream"
    const val TUNNEL_CHUNK_SIZE_BYTES = 124

    fun sanitizeFileBaseName(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
            .replace(Regex("_+"), "_")
            .trim('_', '.')
            .removeSuffix(".kml")
            .removeSuffix(".KML")
        return cleaned.ifBlank { "field_session" }.take(64)
    }

    fun escapeXml(text: String): String = buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }

    fun serialize(documentName: String, points: List<RecordedPoint>): String {
        val safeDocName = escapeXml(documentName.ifBlank { "field_session" })
        val sb = StringBuilder(256 + points.size * 160)
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<kml xmlns=\"http://www.opengis.net/kml/2.2\">\n")
        sb.append("<Document>\n")
        sb.append("  <name>").append(safeDocName).append("</name>\n")
        for (pt in points) {
            val ptName = escapeXml(pt.name.ifBlank { "WP${pt.id}" })
            val lonStr = String.format(Locale.US, "%.8f", pt.lon)
            val latStr = String.format(Locale.US, "%.8f", pt.lat)
            sb.append("  <Placemark>\n")
            sb.append("    <name>").append(ptName).append("</name>\n")
            sb.append("    <Point>\n")
            sb.append("      <coordinates>").append(lonStr).append(',').append(latStr).append(",0.00</coordinates>\n")
            sb.append("    </Point>\n")
            sb.append("  </Placemark>\n")
        }
        sb.append("</Document>\n")
        sb.append("</kml>\n")
        return sb.toString()
    }

    /**
     * Validates that the serialized KML is well-formed XML, uses the OGC KML 2.2 root,
     * contains only <Point> placemarks (no <Polygon>/<LineString>), and has valid lon,lat,alt coordinates.
     */
    fun validate(kmlText: String): ValidationResult {
        val warnings = mutableListOf<String>()
        return try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val doc = factory.newDocumentBuilder()
                .parse(ByteArrayInputStream(kmlText.toByteArray(Charsets.UTF_8)))

            val root = doc.documentElement
            if (root == null || root.localName != "kml") {
                return ValidationResult(false, "Root element is not <kml>.")
            }

            val polygons = doc.getElementsByTagNameNS("*", "Polygon").length
            val lineStrings = doc.getElementsByTagNameNS("*", "LineString").length
            if (polygons > 0 || lineStrings > 0) {
                return ValidationResult(
                    false,
                    "Contains disallowed geometry (<Polygon>=$polygons, <LineString>=$lineStrings)."
                )
            }

            val placemarks = doc.getElementsByTagNameNS("*", "Placemark")
            val coordsNodes = doc.getElementsByTagNameNS("*", "coordinates")
            if (placemarks.length != coordsNodes.length) {
                return ValidationResult(false, "Placemark count (${placemarks.length}) != coordinates count (${coordsNodes.length}).")
            }

            for (i in 0 until coordsNodes.length) {
                val raw = coordsNodes.item(i).textContent?.trim().orEmpty()
                val parts = raw.split(',')
                if (parts.size < 2) {
                    return ValidationResult(false, "Invalid coordinates at point #${i + 1}: '$raw'.")
                }
                val lon = parts[0].toDoubleOrNull()
                val lat = parts[1].toDoubleOrNull()
                if (lon == null || lat == null || lon !in -180.0..180.0 || lat !in -90.0..90.0) {
                    return ValidationResult(false, "Out-of-range coordinates at point #${i + 1}: '$raw'.")
                }
            }

            if (placemarks.length == 0) {
                warnings += "No waypoints recorded yet."
            } else if (placemarks.length >= 3) {
                warnings += "When using scout_sweep.py, pass --raw-waypoints to fly these points in exact order."
            }

            ValidationResult(
                isValid = true,
                message = "Valid SARX KML",
                placemarkCount = placemarks.length,
                warnings = warnings
            )
        } catch (e: Exception) {
            ValidationResult(false, "XML parse error: ${e.message ?: "invalid XML"}")
        }
    }

    /**
     * Compresses KML bytes with standard zlib (matching Python zlib.compress) and
     * computes MAVLink TUNNEL chunk count (124-byte payload chunks).
     */
    fun estimateTunnelTransfer(kmlText: String): TunnelEstimate {
        val rawBytes = kmlText.toByteArray(Charsets.UTF_8)
        val deflater = Deflater()
        deflater.setInput(rawBytes)
        deflater.finish()
        val buffer = ByteArray(1024)
        val out = ByteArrayOutputStream()
        while (!deflater.finished()) {
            val count = deflater.deflate(buffer)
            out.write(buffer, 0, count)
        }
        deflater.end()
        val compressedSize = out.size()
        val chunks = if (compressedSize == 0) 0 else ceil(compressedSize.toDouble() / TUNNEL_CHUNK_SIZE_BYTES).toInt()
        return TunnelEstimate(
            rawBytes = rawBytes.size,
            compressedBytes = compressedSize,
            chunkCount = chunks
        )
    }

    data class TunnelEstimate(
        val rawBytes: Int,
        val compressedBytes: Int,
        val chunkCount: Int
    )
}
