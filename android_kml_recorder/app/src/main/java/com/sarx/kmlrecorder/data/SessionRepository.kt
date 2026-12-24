package com.sarx.kmlrecorder.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Handles atomic persistence (.tmp -> rename) for session drafts and exports
 * inside app-private storage (filesDir/sessions/<id>/ and filesDir/exports/).
 */
class SessionRepository(context: Context) {
    private val sessionsRoot = File(context.filesDir, "sessions").apply { mkdirs() }
    private val exportsRoot = File(context.filesDir, "exports").apply { mkdirs() }
    private val settingsFile = File(context.filesDir, "settings.json")

    fun saveSession(session: RecordingSession): SavedFiles {
        val dir = sessionDir(session.id).apply { mkdirs() }
        val jsonText = encodeSession(session)
        atomicWrite(File(dir, "session.json"), jsonText)

        // Keep session-scoped KML & staged_targets.json always up to date on every change
        val kmlText = KmlSerializer.serialize(session.sanitizedFileBaseName, session.points)
        val targetsJsonText = TargetsJsonSerializer.serialize(session.points)

        val sessionKmlFile = File(dir, session.kmlFileName)
        val sessionTargetsFile = File(dir, TargetsJsonSerializer.FILE_NAME)
        atomicWrite(sessionKmlFile, kmlText)
        atomicWrite(sessionTargetsFile, targetsJsonText)

        // Mirror latest shareable copies into filesDir/exports/ for FileProvider
        val exportKmlFile = File(exportsRoot, session.kmlFileName)
        val exportTargetsFile = File(exportsRoot, TargetsJsonSerializer.FILE_NAME)
        atomicWrite(exportKmlFile, kmlText)
        atomicWrite(exportTargetsFile, targetsJsonText)

        return SavedFiles(
            kmlFile = exportKmlFile,
            targetsJsonFile = exportTargetsFile,
            kmlText = kmlText,
            targetsJsonText = targetsJsonText
        )
    }

    fun prepareExports(session: RecordingSession): SavedFiles {
        val kmlText = KmlSerializer.serialize(session.sanitizedFileBaseName, session.points)
        val targetsJsonText = TargetsJsonSerializer.serialize(session.points)
        val exportKmlFile = File(exportsRoot, session.kmlFileName)
        val exportTargetsFile = File(exportsRoot, TargetsJsonSerializer.FILE_NAME)
        atomicWrite(exportKmlFile, kmlText)
        atomicWrite(exportTargetsFile, targetsJsonText)
        return SavedFiles(
            kmlFile = exportKmlFile,
            targetsJsonFile = exportTargetsFile,
            kmlText = kmlText,
            targetsJsonText = targetsJsonText
        )
    }

    fun listSessions(): List<RecordingSession> {
        val dirs = sessionsRoot.listFiles { f -> f.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            val file = File(dir, "session.json")
            if (!file.exists()) return@mapNotNull null
            runCatching { decodeSession(file.readText(Charsets.UTF_8)) }.getOrNull()
        }.sortedByDescending { it.updatedAtMs }
    }

    fun deleteSession(sessionId: String) {
        sessionDir(sessionId).deleteRecursively()
    }

    fun loadSettings(): RecordingSettings {
        if (!settingsFile.exists()) return RecordingSettings()
        return runCatching {
            val obj = JSONObject(settingsFile.readText(Charsets.UTF_8))
            RecordingSettings(
                samplesPerPoint = obj.optInt("samplesPerPoint", 5).coerceIn(1, 20),
                maxAccuracyMeters = obj.optDouble("maxAccuracyMeters", 5.0).toFloat().coerceIn(1.0f, 30.0f),
                dropOutliers = obj.optBoolean("dropOutliers", true),
                audioBeepEnabled = obj.optBoolean("audioBeepEnabled", true)
            )
        }.getOrDefault(RecordingSettings())
    }

    fun saveSettings(settings: RecordingSettings) {
        val obj = JSONObject().apply {
            put("samplesPerPoint", settings.samplesPerPoint)
            put("maxAccuracyMeters", settings.maxAccuracyMeters.toDouble())
            put("dropOutliers", settings.dropOutliers)
            put("audioBeepEnabled", settings.audioBeepEnabled)
        }
        atomicWrite(settingsFile, obj.toString(2) + "\n")
    }

    private fun sessionDir(sessionId: String): File = File(sessionsRoot, sessionId)

    private fun atomicWrite(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        if (!tmp.renameTo(target)) {
            if (target.exists()) target.delete()
            check(tmp.renameTo(target)) { "Failed to replace ${target.absolutePath}" }
        }
    }

    private fun encodeSession(session: RecordingSession): String {
        val pointsArray = JSONArray()
        for (pt in session.points) {
            pointsArray.put(
                JSONObject().apply {
                    put("id", pt.id)
                    put("name", pt.name)
                    put("lat", pt.lat)
                    put("lon", pt.lon)
                    put("accuracyMeters", pt.accuracyMeters.toDouble())
                    put("samplesAveraged", pt.samplesAveraged)
                    put("timestampMs", pt.timestampMs)
                    put("satellitesUsed", pt.satellitesUsed)
                }
            )
        }
        return JSONObject().apply {
            put("id", session.id)
            put("name", session.name)
            put("createdAtMs", session.createdAtMs)
            put("updatedAtMs", session.updatedAtMs)
            put("isFinished", session.isFinished)
            put("points", pointsArray)
        }.toString(2) + "\n"
    }

    private fun decodeSession(raw: String): RecordingSession {
        val obj = JSONObject(raw)
        val arr = obj.optJSONArray("points") ?: JSONArray()
        val points = buildList {
            for (i in 0 until arr.length()) {
                val p = arr.getJSONObject(i)
                add(
                    RecordedPoint(
                        id = p.getInt("id"),
                        name = p.optString("name", "WP${p.getInt("id")}"),
                        lat = p.getDouble("lat"),
                        lon = p.getDouble("lon"),
                        accuracyMeters = p.optDouble("accuracyMeters", 0.0).toFloat(),
                        samplesAveraged = p.optInt("samplesAveraged", 1),
                        timestampMs = p.optLong("timestampMs", 0L),
                        satellitesUsed = p.optInt("satellitesUsed", 0)
                    )
                )
            }
        }
        return RecordingSession(
            id = obj.getString("id"),
            name = obj.optString("name", RecordingSession.defaultSessionName()),
            createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
            updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
            points = points,
            isFinished = obj.optBoolean("isFinished", false)
        )
    }

    data class SavedFiles(
        val kmlFile: File,
        val targetsJsonFile: File,
        val kmlText: String,
        val targetsJsonText: String
    )
}
