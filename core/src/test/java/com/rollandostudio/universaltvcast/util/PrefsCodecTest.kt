package com.rollandostudio.universaltvcast.util

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PrefsCodecTest {
    private val all: Map<String, Any> = mapOf(
        "s" to "Bonjour « é »", "b" to true, "i" to 42, "l" to 1_700_000_000_000L, "f" to 1.5f, "set" to setOf("a", "b"),
    )

    @Test fun allerRetourAvecLesTypes() {
        val back = PrefsCodec.decodeAll(JSONObject(PrefsCodec.encodeAll(all).toString()))
        assertEquals(all, back)
        // Un entier reste un entier, un long un long (Android ne les confond pas).
        assertEquals(Int::class.javaObjectType, back["i"]!!::class.javaObjectType)
        assertEquals(Long::class.javaObjectType, back["l"]!!::class.javaObjectType)
    }

    @Test fun clesSautees() {
        val o = PrefsCodec.encodeAll(mapOf("pw:nas" to "secret", "devices" to "[]")) { it.startsWith("pw:") }
        assertFalse(o.has("pw:nas"))
        assertEquals("[]", PrefsCodec.decodeAll(o)["devices"])
    }

    @Test fun formatDeLaRecopieInchange() {
        assertEquals("""{"s":"x"}""", PrefsCodec.encode("x").toString())
        assertEquals("""{"l":5}""", PrefsCodec.encode(5L).toString())
    }

    @Test fun litLesSauvegardesDAvant() {
        val old = JSONObject()
            .put("s", JSONObject().put("t", "s").put("v", "Bonjour « é »"))
            .put("b", JSONObject().put("t", "b").put("v", true))
            .put("i", JSONObject().put("t", "i").put("v", 42))
            .put("l", JSONObject().put("t", "l").put("v", 1_700_000_000_000L))
            .put("f", JSONObject().put("t", "f").put("v", 1.5))
            .put("set", JSONObject().put("t", "set").put("v", org.json.JSONArray(listOf("a", "b"))))
        assertEquals(all, PrefsCodec.decodeAll(old))
    }
}
