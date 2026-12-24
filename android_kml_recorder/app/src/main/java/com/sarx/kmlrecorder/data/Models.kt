package com.sarx.kmlrecorder.data

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

data class RecordedPoint(
    val id: Int,
    val name: String,
    val lat: Double,
    val lon: Double,
    val accuracyMeters: Float,
    val samplesAveraged: Int,
    val timestampMs: Long,
    val satellitesUsed: Int = 0
)

data class RecordingSettings(
    val samplesPerPoint: Int = 5,
    val maxAccuracyMeters: Float = 5.0f,
    val dropOutliers: Boolean = true,
    val audioBeepEnabled: Boolean = true
)

data class RecordingSession(
    val id: String = UUID.randomUUID().toString(),
    val name: String = defaultSessionName(),
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val points: List<RecordedPoint> = emptyList(),
    val isFinished: Boolean = false
) {
    val sanitizedFileBaseName: String
        get() = KmlSerializer.sanitizeFileBaseName(name)

    val kmlFileName: String
        get() = "$sanitizedFileBaseName.kml"

    companion object {
        private val NAME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm")

        fun defaultSessionName(): String = "field_${LocalDateTime.now().format(NAME_FORMATTER)}"
    }
}

enum class GpsSignalQuality {
    NO_FIX,
    WEAK,
    READY
}

data class GpsSnapshot(
    val hasPermission: Boolean = false,
    val isGpsProviderEnabled: Boolean = false,
    val hasFix: Boolean = false,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val accuracyMeters: Float = Float.MAX_VALUE,
    val altitudeMeters: Double = 0.0,
    val satellitesUsed: Int = 0,
    val satellitesVisible: Int = 0,
    val lastFixTimeMs: Long = 0L,
    val lastFixElapsedRealtimeNanos: Long = 0L
) {
    fun quality(maxAccuracyMeters: Float): GpsSignalQuality {
        if (!hasFix || lat == 0.0 && lon == 0.0) return GpsSignalQuality.NO_FIX
        return if (accuracyMeters <= maxAccuracyMeters) {
            GpsSignalQuality.READY
        } else {
            GpsSignalQuality.WEAK
        }
    }
}

data class CaptureProgress(
    val isCapturing: Boolean = false,
    val collected: Int = 0,
    val target: Int = 5
)

data class EastNorthPoint(
    val eastMeters: Double,
    val northMeters: Double
)

data class ValidationResult(
    val isValid: Boolean,
    val message: String,
    val placemarkCount: Int = 0,
    val warnings: List<String> = emptyList()
)
