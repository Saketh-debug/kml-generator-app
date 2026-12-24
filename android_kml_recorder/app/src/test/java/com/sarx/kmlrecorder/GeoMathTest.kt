package com.sarx.kmlrecorder

import com.sarx.kmlrecorder.data.GeoMath
import com.sarx.kmlrecorder.data.RecordedPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoMathTest {

    @Test
    fun haversineMeters_matchesKnownFieldDistance() {
        // WP1 -> WP2 from sweep_preview.kml (~23.4 m east)
        val d = GeoMath.haversineMeters(17.51933612, 78.36636781, 17.51933702, 78.36658839)
        assertTrue("Expected ~23.4 m, got $d", d in 22.5..24.5)
    }

    @Test
    fun localEastNorth_matchesAxisSigns() {
        val originLat = 17.51933612
        val originLon = 78.36636781
        val northPt = GeoMath.localEastNorth(originLat + 0.0001, originLon, originLat, originLon)
        val eastPt = GeoMath.localEastNorth(originLat, originLon + 0.0001, originLat, originLon)
        assertTrue(northPt.northMeters > 10.0)
        assertEquals(0.0, northPt.eastMeters, 0.01)
        assertTrue(eastPt.eastMeters > 10.0)
        assertEquals(0.0, eastPt.northMeters, 0.01)
    }

    @Test
    fun averageFixes_dropsObviousOutlierWhenEnabled() {
        val samples = listOf(
            GeoMath.RawFix(17.5193360, 78.3663670, 2.0f, 12),
            GeoMath.RawFix(17.5193362, 78.3663671, 2.1f, 12),
            GeoMath.RawFix(17.5193361, 78.3663672, 1.9f, 13),
            GeoMath.RawFix(17.5193359, 78.3663669, 2.2f, 11),
            GeoMath.RawFix(17.5198000, 78.3668000, 15.0f, 6) // ~69 m outlier
        )
        val avg = GeoMath.averageFixes(samples, dropOutliers = true)
        assertNotNull(avg)
        assertEquals(4, avg!!.samplesUsed)
        assertEquals(17.51933605, avg.lat, 1e-6)
        assertEquals(78.36636705, avg.lon, 1e-6)
        assertEquals(13, avg.satellitesUsed)
    }

    @Test
    fun segmentDistancesFromPrevious_startsWithNull() {
        val pts = listOf(
            RecordedPoint(1, "WP1", 17.51933612, 78.36636781, 2.0f, 5, 1L),
            RecordedPoint(2, "WP2", 17.51933702, 78.36658839, 2.0f, 5, 2L)
        )
        val segs = GeoMath.segmentDistancesFromPrevious(pts)
        assertEquals(2, segs.size)
        assertNull(segs[0])
        assertTrue(segs[1]!! > 20.0)
    }
}
