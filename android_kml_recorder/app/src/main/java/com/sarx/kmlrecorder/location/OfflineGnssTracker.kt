package com.sarx.kmlrecorder.location

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.sarx.kmlrecorder.data.GeoMath
import com.sarx.kmlrecorder.data.GpsSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Pure offline GNSS tracker backed directly by LocationManager.GPS_PROVIDER + GnssStatus.Callback.
 * Works reliably in Airplane Mode without Google Play Services or internet access.
 */
class OfflineGnssTracker(private val context: Context) {
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _snapshot = MutableStateFlow(GpsSnapshot())
    val snapshot: StateFlow<GpsSnapshot> = _snapshot.asStateFlow()

    private var isTracking = false
    private var captureTargetCount = 0
    private var captureDropOutliers = true
    private var captureSamples = mutableListOf<GeoMath.RawFix>()
    private var captureLastElapsedNanos = 0L
    private var onCaptureProgress: ((collected: Int, target: Int) -> Unit)? = null
    private var onCaptureDone: ((GeoMath.AveragedFix?) -> Unit)? = null

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            var used = 0
            val visible = status.satelliteCount
            for (i in 0 until visible) {
                if (status.usedInFix(i)) used++
            }
            _snapshot.update {
                it.copy(
                    satellitesUsed = used,
                    satellitesVisible = visible
                )
            }
        }
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            handleNewLocation(location)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

        override fun onProviderEnabled(provider: String) {
            if (provider == LocationManager.GPS_PROVIDER) {
                _snapshot.update { it.copy(isGpsProviderEnabled = true) }
            }
        }

        override fun onProviderDisabled(provider: String) {
            if (provider == LocationManager.GPS_PROVIDER) {
                _snapshot.update { it.copy(isGpsProviderEnabled = false, hasFix = false) }
            }
        }
    }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine
    }

    fun refreshPermissionAndProviderState() {
        val granted = hasLocationPermission()
        val enabled = runCatching {
            locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        }.getOrDefault(false)
        _snapshot.update {
            it.copy(
                hasPermission = granted,
                isGpsProviderEnabled = enabled
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        refreshPermissionAndProviderState()
        if (!hasLocationPermission() || isTracking) return

        isTracking = true
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                locationManager.registerGnssStatusCallback(
                    ContextCompat.getMainExecutor(context),
                    gnssCallback
                )
            } else {
                @Suppress("DEPRECATION")
                locationManager.registerGnssStatusCallback(gnssCallback, mainHandler)
            }
        }

        runCatching {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                250L,
                0f,
                locationListener,
                Looper.getMainLooper()
            )
        }

        // Seed with a fresh last-known GPS fix if available and recent (< 15 s)
        runCatching {
            val last = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            if (last != null) {
                val ageMs = System.currentTimeMillis() - last.time
                if (ageMs in 0..15_000L) {
                    handleNewLocation(last)
                }
            }
        }
    }

    fun stop() {
        cancelCapture()
        if (!isTracking) return
        isTracking = false
        runCatching { locationManager.removeUpdates(locationListener) }
        runCatching { locationManager.unregisterGnssStatusCallback(gnssCallback) }
    }

    fun beginAveragedCapture(
        sampleCount: Int,
        dropOutliers: Boolean,
        timeoutMs: Long = 20_000L,
        onProgress: (collected: Int, target: Int) -> Unit,
        onComplete: (GeoMath.AveragedFix?) -> Unit
    ) {
        cancelCapture()
        val current = _snapshot.value
        if (!current.hasFix || (current.lat == 0.0 && current.lon == 0.0)) {
            onComplete(null)
            return
        }

        val target = sampleCount.coerceIn(1, 20)
        captureTargetCount = target
        captureDropOutliers = dropOutliers
        captureSamples = mutableListOf()
        captureLastElapsedNanos = 0L
        onCaptureProgress = onProgress
        onCaptureDone = onComplete

        // Include the current live fix as sample #1 immediately so capture feels responsive
        appendSample(
            GeoMath.RawFix(
                lat = current.lat,
                lon = current.lon,
                accuracyMeters = current.accuracyMeters,
                satellitesUsed = current.satellitesUsed
            ),
            current.lastFixElapsedRealtimeNanos
        )

        if (captureSamples.size < captureTargetCount) {
            mainHandler.postDelayed(captureTimeoutRunnable, timeoutMs)
        }
    }

    fun cancelCapture() {
        mainHandler.removeCallbacks(captureTimeoutRunnable)
        captureTargetCount = 0
        captureSamples.clear()
        captureLastElapsedNanos = 0L
        onCaptureProgress = null
        onCaptureDone = null
    }

    private val captureTimeoutRunnable = Runnable {
        finishCapture()
    }

    private fun handleNewLocation(location: Location) {
        val acc = if (location.hasAccuracy()) location.accuracy else Float.MAX_VALUE
        val elapsedNanos = location.elapsedRealtimeNanos
        val satsUsed = _snapshot.value.satellitesUsed

        _snapshot.update {
            it.copy(
                hasPermission = true,
                isGpsProviderEnabled = true,
                hasFix = true,
                lat = location.latitude,
                lon = location.longitude,
                accuracyMeters = acc,
                altitudeMeters = if (location.hasAltitude()) location.altitude else 0.0,
                lastFixTimeMs = location.time,
                lastFixElapsedRealtimeNanos = elapsedNanos
            )
        }

        if (captureTargetCount > 0 && elapsedNanos != captureLastElapsedNanos) {
            appendSample(
                GeoMath.RawFix(
                    lat = location.latitude,
                    lon = location.longitude,
                    accuracyMeters = acc,
                    satellitesUsed = satsUsed
                ),
                elapsedNanos
            )
        }
    }

    private fun appendSample(fix: GeoMath.RawFix, elapsedNanos: Long) {
        captureLastElapsedNanos = elapsedNanos
        captureSamples.add(fix)
        onCaptureProgress?.invoke(captureSamples.size, captureTargetCount)
        if (captureSamples.size >= captureTargetCount) {
            finishCapture()
        }
    }

    private fun finishCapture() {
        mainHandler.removeCallbacks(captureTimeoutRunnable)
        val callback = onCaptureDone ?: return
        val averaged = GeoMath.averageFixes(captureSamples.toList(), captureDropOutliers)
        captureTargetCount = 0
        captureSamples.clear()
        captureLastElapsedNanos = 0L
        onCaptureProgress = null
        onCaptureDone = null
        callback(averaged)
    }
}
