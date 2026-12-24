package com.sarx.kmlrecorder.data

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

object GeoMath {
    // Matches EARTH_RADIUS_M in sarx-drone/pi_scripts/kml_coverage.py
    const val EARTH_RADIUS_M = 6371000.0

    fun haversineMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)

        val sinLat = sin(dLat / 2.0)
        val sinLon = sin(dLon / 2.0)
        val a = sinLat * sinLat + cos(rLat1) * cos(rLat2) * sinLon * sinLon
        val c = 2.0 * atan2(sqrt(a), sqrt(max(0.0, 1.0 - a)))
        return EARTH_RADIUS_M * c
    }

    /**
     * Matches _meters_per_deg(lat_deg) in sarx-drone/pi_scripts/kml_coverage.py.
     */
    fun metersPerDeg(latDeg: Double): Pair<Double, Double> {
        val latRad = Math.toRadians(latDeg)
        val mPerDegLat = 111132.92 - 559.82 * cos(2.0 * latRad) + 1.175 * cos(4.0 * latRad)
        val mPerDegLon = 111412.84 * cos(latRad) - 93.5 * cos(3.0 * latRad)
        return mPerDegLat to max(1.0, mPerDegLon)
    }

    fun localEastNorth(
        lat: Double,
        lon: Double,
        originLat: Double,
        originLon: Double
    ): EastNorthPoint {
        val (mPerDegLat, mPerDegLon) = metersPerDeg(originLat)
        val east = (lon - originLon) * mPerDegLon
        val north = (lat - originLat) * mPerDegLat
        return EastNorthPoint(eastMeters = east, northMeters = north)
    }

    fun totalPathMeters(points: List<RecordedPoint>): Double {
        if (points.size < 2) return 0.0
        var total = 0.0
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            total += haversineMeters(prev.lat, prev.lon, curr.lat, curr.lon)
        }
        return total
    }

    fun segmentDistancesFromPrevious(points: List<RecordedPoint>): List<Double?> {
        if (points.isEmpty()) return emptyList()
        return points.mapIndexed { index, point ->
            if (index == 0) {
                null
            } else {
                val prev = points[index - 1]
                haversineMeters(prev.lat, prev.lon, point.lat, point.lon)
            }
        }
    }

    fun averageAccuracyMeters(points: List<RecordedPoint>): Float {
        if (points.isEmpty()) return 0f
        return points.map { it.accuracyMeters }.average().toFloat()
    }

    fun centroid(points: List<RecordedPoint>): Pair<Double, Double>? {
        if (points.isEmpty()) return null
        val avgLat = points.map { it.lat }.average()
        val avgLon = points.map { it.lon }.average()
        return avgLat to avgLon
    }

    data class AveragedFix(
        val lat: Double,
        val lon: Double,
        val accuracyMeters: Float,
        val samplesUsed: Int,
        val satellitesUsed: Int
    )

    data class RawFix(
        val lat: Double,
        val lon: Double,
        val accuracyMeters: Float,
        val satellitesUsed: Int
    )

    /**
     * Averages collected GPS fixes with optional outlier rejection (when >= 4 samples,
     * drops samples whose distance from the coordinate-wise median exceeds 1.5x median radius
     * and at least 3 m, keeping at least half the samples).
     */
    fun averageFixes(samples: List<RawFix>, dropOutliers: Boolean): AveragedFix? {
        val valid = samples.filter { it.lat.isFinite() && it.lon.isFinite() && (it.lat != 0.0 || it.lon != 0.0) }
        if (valid.isEmpty()) return null

        val kept = if (dropOutliers && valid.size >= 4) {
            val medianLat = median(valid.map { it.lat })
            val medianLon = median(valid.map { it.lon })
            val withDist = valid.map { fix ->
                fix to haversineMeters(medianLat, medianLon, fix.lat, fix.lon)
            }
            val medianDist = median(withDist.map { it.second })
            val threshold = max(3.0, medianDist * 1.5)
            val filtered = withDist.filter { it.second <= threshold }.map { it.first }
            if (filtered.size >= (valid.size + 1) / 2) filtered else valid
        } else {
            valid
        }

        val avgLat = kept.map { it.lat }.average()
        val avgLon = kept.map { it.lon }.average()
        val avgAcc = kept.map { it.accuracyMeters }.average().toFloat()
        val maxSats = kept.maxOf { it.satellitesUsed }
        return AveragedFix(
            lat = avgLat,
            lon = avgLon,
            accuracyMeters = avgAcc,
            samplesUsed = kept.size,
            satellitesUsed = maxSats
        )
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) {
            (sorted[mid - 1] + sorted[mid]) / 2.0
        } else {
            sorted[mid]
        }
    }
}
