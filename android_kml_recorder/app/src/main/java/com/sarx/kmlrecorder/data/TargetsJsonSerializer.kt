package com.sarx.kmlrecorder.data

import java.util.Locale

/**
 * Emits staged_targets.json matching save_targets_json() in sarx-drone/pi_scripts/record_targets.py:
 * 2-space indent, 7 decimal places on lat/lon, trailing newline.
 */
object TargetsJsonSerializer {
    const val FILE_NAME = "staged_targets.json"
    const val MIME_TYPE = "application/json"

    fun serialize(points: List<RecordedPoint>): String {
        val sb = StringBuilder(64 + points.size * 80)
        if (points.isEmpty()) {
            sb.append("{\n  \"targets\": []\n}\n")
            return sb.toString()
        }
        sb.append("{\n")
        sb.append("  \"targets\": [\n")
        points.forEachIndexed { index, pt ->
            val latStr = String.format(Locale.US, "%.7f", pt.lat)
            val lonStr = String.format(Locale.US, "%.7f", pt.lon)
            sb.append("    {\n")
            sb.append("      \"id\": ").append(pt.id).append(",\n")
            sb.append("      \"lat\": ").append(latStr).append(",\n")
            sb.append("      \"lon\": ").append(lonStr).append("\n")
            sb.append("    }")
            if (index < points.lastIndex) {
                sb.append(',')
            }
            sb.append('\n')
        }
        sb.append("  ]\n")
        sb.append("}\n")
        return sb.toString()
    }
}
