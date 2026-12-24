package com.sarx.kmlrecorder

import com.sarx.kmlrecorder.data.KmlSerializer
import com.sarx.kmlrecorder.data.RecordedPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KmlSerializerTest {

    private fun samplePoints(): List<RecordedPoint> = listOf(
        RecordedPoint(
            id = 1,
            name = "WP1",
            lat = 17.51933612,
            lon = 78.36636781,
            accuracyMeters = 2.4f,
            samplesAveraged = 5,
            timestampMs = 1000L,
            satellitesUsed = 14
        ),
        RecordedPoint(
            id = 2,
            name = "WP2",
            lat = 17.51933702,
            lon = 78.36658839,
            accuracyMeters = 3.1f,
            samplesAveraged = 5,
            timestampMs = 2000L,
            satellitesUsed = 13
        )
    )

    @Test
    fun serialize_emitsMinimalPointKmlWithLonLatZeroAlt() {
        val kml = KmlSerializer.serialize("field_2026-12-24_1455", samplePoints())

        val expected = """
            <?xml version="1.0" encoding="UTF-8"?>
            <kml xmlns="http://www.opengis.net/kml/2.2">
            <Document>
              <name>field_2026-12-24_1455</name>
              <Placemark>
                <name>WP1</name>
                <Point>
                  <coordinates>78.36636781,17.51933612,0.00</coordinates>
                </Point>
              </Placemark>
              <Placemark>
                <name>WP2</name>
                <Point>
                  <coordinates>78.36658839,17.51933702,0.00</coordinates>
                </Point>
              </Placemark>
            </Document>
            </kml>
        """.trimIndent() + "\n"

        assertEquals(expected, kml)
        val validation = KmlSerializer.validate(kml)
        assertTrue(validation.isValid)
        assertEquals(2, validation.placemarkCount)
    }

    @Test
    fun serialize_escapesXmlSpecialCharacters() {
        val trickyPoint = RecordedPoint(
            id = 1,
            name = "Target & \"Gate\" <A>'1",
            lat = 17.5,
            lon = 78.3,
            accuracyMeters = 2.0f,
            samplesAveraged = 5,
            timestampMs = 1L
        )
        val kml = KmlSerializer.serialize("Ops & Test <1>", listOf(trickyPoint))
        assertTrue(kml.contains("<name>Ops &amp; Test &lt;1&gt;</name>"))
        assertTrue(kml.contains("<name>Target &amp; &quot;Gate&quot; &lt;A&gt;&apos;1</name>"))
        assertTrue(KmlSerializer.validate(kml).isValid)
    }

    @Test
    fun validate_rejectsPolygonAndLineString() {
        val badKml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <kml xmlns="http://www.opengis.net/kml/2.2">
            <Document>
              <Placemark>
                <Polygon><outerBoundaryIs><LinearRing><coordinates>78.3,17.5,0</coordinates></LinearRing></outerBoundaryIs></Polygon>
              </Placemark>
            </Document>
            </kml>
        """.trimIndent()
        val result = KmlSerializer.validate(badKml)
        assertFalse(result.isValid)
    }

    @Test
    fun validate_warnsAboutRawWaypointsForThreeOrMorePoints() {
        val pts = samplePoints() + RecordedPoint(
            id = 3,
            name = "WP3",
            lat = 17.5194,
            lon = 78.3666,
            accuracyMeters = 2.5f,
            samplesAveraged = 5,
            timestampMs = 3000L
        )
        val kml = KmlSerializer.serialize("field_3", pts)
        val result = KmlSerializer.validate(kml)
        assertTrue(result.isValid)
        assertTrue(result.warnings.any { it.contains("--raw-waypoints") })
    }

    @Test
    fun sanitizeFileBaseName_removesIllegalCharsAndKmlSuffix() {
        assertEquals("cricket_ground_1", KmlSerializer.sanitizeFileBaseName("cricket/ground: 1.kml"))
        assertEquals("field_session", KmlSerializer.sanitizeFileBaseName("   "))
    }

    @Test
    fun estimateTunnelTransfer_returnsPositiveCompressedChunks() {
        val kml = KmlSerializer.serialize("field_test", samplePoints())
        val est = KmlSerializer.estimateTunnelTransfer(kml)
        assertTrue(est.rawBytes > 0)
        assertTrue(est.compressedBytes > 0)
        assertTrue(est.chunkCount >= 1)
    }
}
