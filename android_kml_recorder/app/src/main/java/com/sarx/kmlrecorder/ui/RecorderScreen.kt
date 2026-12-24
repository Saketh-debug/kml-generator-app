package com.sarx.kmlrecorder.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsNotFixed
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sarx.kmlrecorder.data.CaptureProgress
import com.sarx.kmlrecorder.data.EastNorthPoint
import com.sarx.kmlrecorder.data.GeoMath
import com.sarx.kmlrecorder.data.GpsSignalQuality
import com.sarx.kmlrecorder.data.GpsSnapshot
import com.sarx.kmlrecorder.data.RecordedPoint
import com.sarx.kmlrecorder.data.RecordingSession
import com.sarx.kmlrecorder.data.RecordingSettings
import com.sarx.kmlrecorder.ui.theme.AccentBlue
import com.sarx.kmlrecorder.ui.theme.FieldBorder
import com.sarx.kmlrecorder.ui.theme.FieldSurface
import com.sarx.kmlrecorder.ui.theme.SignalError
import com.sarx.kmlrecorder.ui.theme.SignalErrorBg
import com.sarx.kmlrecorder.ui.theme.SignalReady
import com.sarx.kmlrecorder.ui.theme.SignalReadyBg
import com.sarx.kmlrecorder.ui.theme.SignalWeak
import com.sarx.kmlrecorder.ui.theme.SignalWeakBg
import com.sarx.kmlrecorder.ui.theme.TextPrimary
import com.sarx.kmlrecorder.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

@Composable
fun RecorderScreen(
    modifier: Modifier = Modifier,
    session: RecordingSession,
    gps: GpsSnapshot,
    settings: RecordingSettings,
    captureProgress: CaptureProgress,
    onBackHome: () -> Unit,
    onRecordPoint: () -> Unit,
    onCancelCapture: () -> Unit,
    onUndoLast: () -> Unit,
    onOpenList: () -> Unit,
    onFinishAndExport: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit
) {
    // Keep screen awake during outdoor field recording
    val view = LocalView.current
    DisposableEffect(view) {
        val prev = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = prev }
    }

    var showFinishConfirm by remember { mutableStateOf(false) }
    val quality = gps.quality(settings.maxAccuracyMeters)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBackHome) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Home")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${session.points.size} recorded • ${session.kmlFileName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // GPS Status Banner
        GpsStatusBanner(
            gps = gps,
            quality = quality,
            onRequestPermission = onRequestPermission,
            onOpenAppSettings = onOpenAppSettings,
            onOpenLocationSettings = onOpenLocationSettings
        )

        // Offline local East/North scatter plot
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(FieldSurface)
                .border(1.dp, FieldBorder, RoundedCornerShape(16.dp))
        ) {
            OfflineEastNorthPlot(
                points = session.points,
                gps = gps,
                modifier = Modifier.fillMaxSize()
            )
            // Corner legend
            Text(
                text = "OFFLINE LOCAL EN PLOT (m)",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary.copy(alpha = 0.75f),
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            )
        }

        // Averaging progress bar
        if (captureProgress.isCapturing) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Averaging GPS fixes: ${captureProgress.collected} / ${captureProgress.target}…",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = SignalReady
                    )
                    TextButton(onClick = onCancelCapture) {
                        Text("Cancel")
                    }
                }
                LinearProgressIndicator(
                    progress = {
                        if (captureProgress.target <= 0) 0f
                        else captureProgress.collected.toFloat() / captureProgress.target.toFloat()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
            }
        }

        // Primary one-thumb RECORD button
        Button(
            onClick = onRecordPoint,
            enabled = !captureProgress.isCapturing && gps.hasFix && gps.hasPermission && gps.isGpsProviderEnabled,
            colors = ButtonDefaults.buttonColors(
                containerColor = when (quality) {
                    GpsSignalQuality.READY -> SignalReady
                    GpsSignalQuality.WEAK -> SignalWeak
                    GpsSignalQuality.NO_FIX -> FieldBorder
                },
                contentColor = Color(0xFF06150C),
                disabledContainerColor = FieldBorder.copy(alpha = 0.6f),
                disabledContentColor = TextSecondary
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
        ) {
            Icon(Icons.Rounded.AddLocationAlt, contentDescription = null, modifier = Modifier.size(26.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = when {
                    captureProgress.isCapturing -> "CAPTURING ${captureProgress.collected}/${captureProgress.target}"
                    !gps.hasFix -> "WAITING FOR GPS FIX…"
                    quality == GpsSignalQuality.WEAK -> "RECORD POINT #${session.points.size + 1} (WEAK)"
                    else -> "RECORD POINT #${session.points.size + 1}"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold
            )
        }

        // Secondary action row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onUndoLast,
                enabled = session.points.isNotEmpty() && !captureProgress.isCapturing,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Undo", maxLines = 1)
            }

            FilledTonalButton(
                onClick = onOpenList,
                modifier = Modifier
                    .weight(1.1f)
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.FormatListNumbered, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("List (${session.points.size})", maxLines = 1)
            }

            Button(
                onClick = { showFinishConfirm = true },
                enabled = !captureProgress.isCapturing,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentBlue,
                    contentColor = Color(0xFF041C2B)
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Stop", maxLines = 1, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showFinishConfirm) {
        AlertDialog(
            onDismissRequest = { showFinishConfirm = false },
            title = { Text("Stop & Export Session?") },
            text = {
                Text(
                    if (session.points.isEmpty()) {
                        "No points have been recorded yet. You can still open the export screen or continue recording."
                    } else {
                        "Finish recording ${session.points.size} point(s) and open Export & Share (.kml + staged_targets.json)?"
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showFinishConfirm = false
                    onFinishAndExport()
                }) {
                    Text("Export & Share", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showFinishConfirm = false }) {
                    Text("Keep Recording")
                }
            }
        )
    }
}

@Composable
private fun GpsStatusBanner(
    gps: GpsSnapshot,
    quality: GpsSignalQuality,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit
) {
    val bgColor = when {
        !gps.hasPermission || !gps.isGpsProviderEnabled || quality == GpsSignalQuality.NO_FIX -> SignalErrorBg
        quality == GpsSignalQuality.WEAK -> SignalWeakBg
        else -> SignalReadyBg
    }
    val fgColor = when {
        !gps.hasPermission || !gps.isGpsProviderEnabled || quality == GpsSignalQuality.NO_FIX -> SignalError
        quality == GpsSignalQuality.WEAK -> SignalWeak
        else -> SignalReady
    }
    val icon = when {
        !gps.hasPermission || !gps.isGpsProviderEnabled -> Icons.Rounded.GpsOff
        quality == GpsSignalQuality.NO_FIX -> Icons.Rounded.GpsNotFixed
        else -> Icons.Rounded.GpsFixed
    }
    val statusText = when {
        !gps.hasPermission -> "LOCATION PERMISSION REQUIRED"
        !gps.isGpsProviderEnabled -> "GPS DISABLED"
        quality == GpsSignalQuality.NO_FIX -> "ACQUIRING GPS FIX… (${gps.satellitesUsed}/${gps.satellitesVisible} sats)"
        quality == GpsSignalQuality.WEAK -> "WEAK ±${String.format(Locale.US, "%.1f", gps.accuracyMeters)} m • ${gps.satellitesUsed}/${gps.satellitesVisible} sats"
        else -> "READY ±${String.format(Locale.US, "%.1f", gps.accuracyMeters)} m • ${gps.satellitesUsed}/${gps.satellitesVisible} sats"
    }

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, fgColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, contentDescription = null, tint = fgColor, modifier = Modifier.size(20.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = fgColor
                )
            }

            if (!gps.hasPermission) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onRequestPermission) { Text("Grant Permission") }
                    TextButton(onClick = onOpenAppSettings) { Text("App Settings") }
                }
            } else if (!gps.isGpsProviderEnabled) {
                OutlinedButton(onClick = onOpenLocationSettings) { Text("Enable Location") }
            } else if (gps.hasFix) {
                Text(
                    text = String.format(Locale.US, "LAT %.7f   LON %.7f", gps.lat, gps.lon),
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
            } else {
                Text(
                    text = "Offline GNSS cold start can take 15–45 s outdoors under open sky.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun OfflineEastNorthPlot(
    points: List<RecordedPoint>,
    gps: GpsSnapshot,
    modifier: Modifier = Modifier
) {
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 30f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
    }
    val metaPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#94A3B8")
            textSize = 26f
            textAlign = Paint.Align.LEFT
        }
    }
    val northPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#38BDF8")
            textSize = 28f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
    }

    Canvas(modifier = modifier.padding(12.dp)) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val pad = 44f

        // Background crosshair grid
        val gridColor = Color(0xFF1F314F)
        drawLine(gridColor, Offset(0f, cy), Offset(w, cy), strokeWidth = 2f)
        drawLine(gridColor, Offset(cx, 0f), Offset(cx, h), strokeWidth = 2f)
        val outerR = (minOf(w, h) / 2f) - pad
        if (outerR > 10f) {
            drawCircle(gridColor, radius = outerR, center = Offset(cx, cy), style = Stroke(width = 2f))
            drawCircle(gridColor, radius = outerR * 0.5f, center = Offset(cx, cy), style = Stroke(width = 1.5f))
        }

        // North indicator
        drawContext.canvas.nativeCanvas.drawText("N ↑", w - 34f, 34f, northPaint)

        // Choose origin: centroid of recorded points, else live GPS
        val origin = GeoMath.centroid(points)
            ?: if (gps.hasFix) (gps.lat to gps.lon) else null

        if (origin == null) {
            metaPaint.textAlign = Paint.Align.CENTER
            drawContext.canvas.nativeCanvas.drawText("No GPS fix or points yet", cx, cy, metaPaint)
            metaPaint.textAlign = Paint.Align.LEFT
            return@Canvas
        }

        val (originLat, originLon) = origin
        val projectedPts: List<EastNorthPoint> = points.map {
            GeoMath.localEastNorth(it.lat, it.lon, originLat, originLon)
        }
        val livePt: EastNorthPoint? = if (gps.hasFix) {
            GeoMath.localEastNorth(gps.lat, gps.lon, originLat, originLon)
        } else {
            null
        }

        val allEn = if (livePt != null) projectedPts + livePt else projectedPts
        val maxSpanMeters = allEn.maxOfOrNull { max(abs(it.eastMeters), abs(it.northMeters)) } ?: 10.0
        val halfSpanMeters = max(10.0, maxSpanMeters * 1.2)
        val pxPerMeter = (minOf(w, h) / 2f - pad) / halfSpanMeters.toFloat()

        fun toScreen(en: EastNorthPoint): Offset = Offset(
            x = cx + en.eastMeters.toFloat() * pxPerMeter,
            y = cy - en.northMeters.toFloat() * pxPerMeter
        )

        // Draw connecting path between recorded points
        if (projectedPts.size >= 2) {
            val path = Path()
            projectedPts.forEachIndexed { idx, en ->
                val p = toScreen(en)
                if (idx == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(
                path = path,
                color = AccentBlue.copy(alpha = 0.8f),
                style = Stroke(width = 4.5f, cap = StrokeCap.Round)
            )
        }

        // Draw live GPS dot + accuracy ring
        if (livePt != null) {
            val livePos = toScreen(livePt)
            val accPx = (gps.accuracyMeters * pxPerMeter).coerceIn(10f, outerR.coerceAtLeast(10f))
            drawCircle(
                color = SignalReady.copy(alpha = 0.14f),
                radius = accPx,
                center = livePos
            )
            drawCircle(
                color = SignalReady.copy(alpha = 0.6f),
                radius = accPx,
                center = livePos,
                style = Stroke(width = 2f)
            )
            drawCircle(color = Color.White, radius = 10f, center = livePos)
            drawCircle(color = SignalReady, radius = 7f, center = livePos)
        }

        // Draw recorded point markers with sequential labels
        projectedPts.forEachIndexed { idx, en ->
            val pos = toScreen(en)
            drawCircle(color = AccentBlue, radius = 18f, center = pos)
            drawCircle(color = Color(0xFF061523), radius = 14f, center = pos)
            drawContext.canvas.nativeCanvas.drawText(
                "${points[idx].id}",
                pos.x,
                pos.y + 10f,
                labelPaint
            )
        }

        // Scale bar bottom-left
        val niceScaleMeters = pickNiceScaleMeters(halfSpanMeters)
        val scalePx = niceScaleMeters.toFloat() * pxPerMeter
        val sx = 12f
        val sy = h - 18f
        drawLine(TextSecondary, Offset(sx, sy), Offset(sx + scalePx, sy), strokeWidth = 4f)
        drawLine(TextSecondary, Offset(sx, sy - 7f), Offset(sx, sy + 7f), strokeWidth = 3f)
        drawLine(TextSecondary, Offset(sx + scalePx, sy - 7f), Offset(sx + scalePx, sy + 7f), strokeWidth = 3f)
        drawContext.canvas.nativeCanvas.drawText(
            "${niceScaleMeters.toInt()} m",
            sx,
            sy - 14f,
            metaPaint
        )
    }
}

private fun pickNiceScaleMeters(halfSpanMeters: Double): Double {
    val target = halfSpanMeters * 0.7
    val candidates = listOf(1.0, 2.0, 5.0, 10.0, 20.0, 50.0, 100.0, 200.0, 500.0, 1000.0)
    return candidates.lastOrNull { it <= target } ?: 5.0
}
