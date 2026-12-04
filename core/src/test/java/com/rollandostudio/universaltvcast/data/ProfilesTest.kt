package com.rollandostudio.universaltvcast.data

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilesTest {
    @Test fun agesOfEveryCountry() {
        assertEquals(0, Profiles.ageOf("TP")); assertEquals(0, Profiles.ageOf("U")); assertEquals(0, Profiles.ageOf("G"))
        assertEquals(12, Profiles.ageOf("12")); assertEquals(12, Profiles.ageOf("-12")); assertEquals(16, Profiles.ageOf("FSK 16"))
        assertEquals(13, Profiles.ageOf("PG-13")); assertEquals(14, Profiles.ageOf("TV-14")); assertEquals(7, Profiles.ageOf("PG"))
        assertEquals(17, Profiles.ageOf("R")); assertEquals(17, Profiles.ageOf("TV-MA")); assertEquals(12, Profiles.ageOf("12A"))
        assertNull(Profiles.ageOf("NR")); assertNull(Profiles.ageOf("")); assertNull(Profiles.ageOf(null))
    }

    @Test fun mergeKeepsBothSidesAndDeletions() {
        val phone = """[{"id":"a","name":"Léa","age":10},{"id":"b","name":"Tom","age":-1}]"""
        val tv = """[{"id":"b","name":"Tom","age":-1,"gone":true},{"id":"c","name":"Mamie","age":-1}]"""
        val m = JSONArray(Profiles.mergeJson(phone, tv)).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.associateBy { it.getString("id") }
        assertEquals(setOf("a", "b", "c"), m.keys)
        assertTrue(m.getValue("b").optBoolean("gone"))
        assertEquals(10, m.getValue("a").getInt("age"))
    }
}
