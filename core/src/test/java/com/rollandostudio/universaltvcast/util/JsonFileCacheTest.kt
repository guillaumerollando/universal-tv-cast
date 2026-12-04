package com.rollandostudio.universaltvcast.util

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class JsonFileCacheTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun o(v: Int) = JSONObject().put("v", v)

    @Test fun lePlusAncienUsagePart() {
        val c = JsonFileCache({ null }, max = 3)
        c["a"] = o(1); c["b"] = o(2); c["c"] = o(3)
        c["a"] // servi : il devient le plus récent
        c["d"] = o(4)
        assertFalse(c.contains("b"))
        assertEquals(listOf("c", "a", "d"), c.entries().map { it.first })
    }

    @Test fun reluDepuisLeFichierDansLeMemeOrdre() {
        val f = tmp.root.resolve("cache.json")
        val c = JsonFileCache({ f }, max = 10)
        c["x"] = o(1); c["y"] = o(2); c["x"]
        c.flush()
        assertTrue(f.exists())
        val again = JsonFileCache({ f }, max = 10)
        assertEquals(listOf("y", "x"), again.entries().map { it.first })
        assertEquals(1, again["x"]!!.getInt("v"))
    }

    @Test fun ecritureRegroupeePuisPartieSeule() {
        val f = tmp.root.resolve("cache.json")
        val c = JsonFileCache({ f }, max = 10, delayMs = 100)
        repeat(50) { c["k$it"] = o(it) }
        assertFalse(f.exists()) // rien d'écrit tout de suite
        val end = System.currentTimeMillis() + 3000
        while (!f.exists() && System.currentTimeMillis() < end) Thread.sleep(20)
        assertEquals(10, JsonFileCache({ f }, max = 10).size)
    }

    @Test fun reprendLesAnciennesDonneesUneSeuleFois() {
        val f = tmp.root.resolve("cache.json")
        var old: List<Pair<String, JSONObject>> = listOf("a" to o(1), "b" to o(2))
        var dropped = 0
        fun make() = JsonFileCache({ f }, max = 10, legacy = { old }, dropLegacy = { dropped++; old = emptyList() })
        val c = make()
        assertEquals(2, c["b"]!!.getInt("v"))
        assertTrue(f.exists()) // écrit avant d'effacer l'ancienne clé
        assertEquals(1, dropped)
        val again = make()
        assertEquals(listOf("a", "b"), again.entries().map { it.first })
    }

    @Test fun leFichierPasseAvantLesAnciennesDonnees() {
        val f = tmp.root.resolve("cache.json")
        JsonFileCache({ f }, max = 10).apply { this["a"] = o(9); flush() }
        val c = JsonFileCache({ f }, max = 10, legacy = { listOf("a" to o(1), "z" to o(2)) })
        assertEquals(9, c["a"]!!.getInt("v"))
        assertEquals(listOf("z", "a"), c.entries().map { it.first })
    }

    @Test fun aucunFilNeVoitUnCacheVidePendantLaLecture() {
        val f = tmp.root.resolve("cache.json")
        JsonFileCache({ f }, max = 5000).apply { repeat(3000) { this["k$it"] = o(it) }; flush() }
        val c = JsonFileCache({ f }, max = 5000)
        val pool = Executors.newFixedThreadPool(8)
        val start = CountDownLatch(1)
        val seen = java.util.concurrent.ConcurrentLinkedQueue<Boolean>()
        repeat(8) { pool.execute { start.await(); seen += c.contains("k2999") } }
        start.countDown(); pool.shutdown(); pool.awaitTermination(10, TimeUnit.SECONDS)
        assertTrue(seen.size == 8 && seen.all { it })
    }

    @Test fun clearEffaceLeFichier() {
        val f = tmp.root.resolve("cache.json")
        val c = JsonFileCache({ f }, max = 10)
        c["a"] = o(1); c.flush()
        c.clear()
        assertFalse(f.exists())
        assertNull(c["a"])
    }
}
