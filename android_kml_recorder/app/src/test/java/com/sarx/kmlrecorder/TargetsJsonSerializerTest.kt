package com.sarx.kmlrecorder

import com.sarx.kmlrecorder.data.RecordedPoint
import com.sarx.kmlrecorder.data.TargetsJsonSerializer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class TargetsJsonSerializerTest {

    @Test
    fun serialize_matchesRecordTargetsFormat() {
        val points = listOf(
            RecordedPoint(1, "WP1", 17.51933612, 78.36636781, 2.1f, 5, 100L),
            RecordedPoint(2, "WP2", 17.51933702, 78.36658839, 2.8f, 5, 200L)
        )

        val json = TargetsJsonSerializer.serialize(points)
        val expected = """
            {
              "targets": [
                {
                  "id": 1,
                  "lat": 17.5193361,
                  "lon": 78.3663678
                },
                {
                  "id": 2,
                  "lat": 17.5193370,
                  "lon": 78.3665884
                }
              ]
            }
        """.trimIndent() + "\n"

        assertEquals(expected, json)

        val parsed = JSONObject(json)
        val arr = parsed.getJSONArray("targets")
        assertEquals(2, arr.length())
        assertEquals(1, arr.getJSONObject(0).getInt("id"))
        assertEquals(17.5193361, arr.getJSONObject(0).getDouble("lat"), 1e-9)
        assertEquals(78.3663678, arr.getJSONObject(0).getDouble("lon"), 1e-9)
    }

    @Test
    fun serialize_emptyListProducesEmptyTargetsArray() {
        assertEquals("{\n  \"targets\": []\n}\n", TargetsJsonSerializer.serialize(emptyList()))
    }
}
