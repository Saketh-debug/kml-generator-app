package com.sarx.kmlrecorder.export

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.sarx.kmlrecorder.data.GeoMath
import com.sarx.kmlrecorder.data.KmlSerializer
import com.sarx.kmlrecorder.data.RecordingSession
import com.sarx.kmlrecorder.data.TargetsJsonSerializer
import java.io.File
import java.util.Locale

object ExportShareHelper {

    fun shareFile(
        context: Context,
        file: File,
        mimeType: String,
        chooserTitle: String
    ): Result<Unit> = runCatching {
        val authority = "${context.packageName}.fileprovider"
        val uri: Uri = FileProvider.getUriForFile(context, authority, file)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun saveTextToUri(context: Context, uri: Uri, content: String): Result<Unit> = runCatching {
        val output = context.contentResolver.openOutputStream(uri)
            ?: error("Unable to open destination file.")
        output.use {
            it.write(content.toByteArray(Charsets.UTF_8))
        }
    }

    fun copyCoordinatesSummary(context: Context, session: RecordingSession) {
        val text = buildPlainTextSummary(session)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(session.name, text))
    }

    fun buildPlainTextSummary(session: RecordingSession): String = buildString {
        append(session.sanitizedFileBaseName)
        append(" (")
        append(session.points.size)
        append(if (session.points.size == 1) " point" else " points")
        if (session.points.size >= 2) {
            append(", ")
            append(String.format(Locale.US, "%.1f m total", GeoMath.totalPathMeters(session.points)))
        }
        append(")\n")
        val distances = GeoMath.segmentDistancesFromPrevious(session.points)
        session.points.forEachIndexed { index, pt ->
            val lat = String.format(Locale.US, "%.7f", pt.lat)
            val lon = String.format(Locale.US, "%.7f", pt.lon)
            val acc = String.format(Locale.US, "%.1f", pt.accuracyMeters)
            append("${pt.id}. ${pt.name}: $lat, $lon (±${acc} m")
            val dist = distances[index]
            if (dist != null) {
                append(String.format(Locale.US, ", +%.1f m", dist))
            }
            append(")\n")
        }
    }

    fun shareKml(context: Context, file: File, useGenericMime: Boolean): Result<Unit> {
        val mime = if (useGenericMime) KmlSerializer.MIME_TYPE_GENERIC else KmlSerializer.MIME_TYPE_KML
        return shareFile(context, file, mime, "Share ${file.name}")
    }

    fun shareTargetsJson(context: Context, file: File): Result<Unit> {
        return shareFile(context, file, TargetsJsonSerializer.MIME_TYPE, "Share ${file.name}")
    }
}
