package com.rollandostudio.universaltvcast.util

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class JsonTest {
    @Test fun objets() {
        val a = JSONArray("""[{"n":1},{"n":2}]""")
        assertEquals(listOf(1, 2), a.objects().map { it.getInt("n") })
        assertEquals(emptyList<JSONObject>(), (null as JSONArray?).objects())
    }

    @Test fun textes() = assertEquals(listOf("Drama", "Sci-Fi"), JSONArray("""["Drama","Sci-Fi"]""").strings())

    @Test fun table() {
        assertEquals(mapOf("Referer" to "https://a"), JSONObject("""{"Referer":"https://a"}""").toStringMap())
        assertEquals(emptyMap<String, String>(), (null as JSONObject?).toStringMap())
    }

    @Test fun entrees() = assertEquals(listOf("a"), JSONObject("""{"a":{"x":1},"b":2}""").entryList().map { it.first })
}
