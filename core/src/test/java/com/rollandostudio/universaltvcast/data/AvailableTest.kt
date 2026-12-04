package com.rollandostudio.universaltvcast.data

import com.rollandostudio.universaltvcast.data.Available.Source
import com.rollandostudio.universaltvcast.data.Available.Type
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AvailableTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun lesSourcesSeMelentSansDoublon() {
        val s = Available.Store({ null }, now = { 42L })
        assertEquals(0, s.snapshot().count)
        assertEquals(0L, s.snapshot().updatedAt)
        s.put("lan", Source(setOf(27205, 603), setOf(1399)))
        s.put("x:a:m", Source(setOf(603, 155), emptySet()))
        val snap = s.snapshot()
        assertArrayEquals(intArrayOf(155, 603, 27205), snap.movies)
        assertArrayEquals(intArrayOf(1399), snap.shows)
        assertEquals(4, snap.count)
        assertEquals(42L, snap.updatedAt)
        assertTrue(snap.has(Type.MOVIE, 27205))
        // Même identifiant, autre type : pas la même chose (film 1399 ≠ série 1399).
        assertFalse(snap.has(Type.MOVIE, 1399))
        assertTrue(snap.has(Type.SHOW, 1399))
    }

    @Test fun abonnementRetireNeComptePlus() {
        val s = Available.Store({ null })
        s.put("lan", Source(setOf(1), emptySet()))
        s.put("x:a:m", Source(setOf(2), emptySet()))
        s.put("x:b:m", Source(setOf(3), emptySet()))
        s.retain { !it.startsWith("x:") || it == "x:b:m" }
        assertArrayEquals(intArrayOf(1, 3), s.snapshot().movies)
    }

    @Test fun reluDepuisLeFichier() {
        val f = tmp.root.resolve("available.json")
        val m = tmp.root.resolve("match.json")
        val s = Available.Store({ f }, { m }, now = { 7L })
        s.put("lan", Source(setOf(27205), setOf(1399), stamp = 5L))
        s.putMatches(mapOf("m|inception|2010" to 27205, "m|rien|1999" to 0))
        val again = Available.Store({ f }, { m })
        assertArrayEquals(intArrayOf(27205), again.snapshot().movies)
        assertArrayEquals(intArrayOf(1399), again.snapshot().shows)
        assertEquals(7L, again.snapshot().updatedAt)
        assertEquals(5L, again.source("lan")!!.stamp)
        assertEquals(27205, again.match("m|inception|2010"))
        assertEquals(0, again.match("m|rien|1999"))
        assertNull(again.match("m|autre|2000"))
    }

    @Test fun titreEtAnneeDuService() {
        assertEquals("Inception" to 2010, Available.titleYear("FR - Inception (2010)", null))
        assertEquals("Inception" to 2010, Available.titleYear("|FR| Inception (2010)", null))
        assertEquals("Inception" to 2011, Available.titleYear("Inception", 2011))
        assertEquals("Inception" to null, Available.titleYear("Inception", null))
    }

    private val tmdb = mapOf("m|inception|2010" to (27205 to 2010), "m|dune|2021" to (438631 to 2021),
        "m|le pacte|2011" to (99 to 2003))
    private fun lookup(t: String, y: Int, s: Boolean) = tmdb[Available.matchKey(t, y, s)]

    @Test fun identifiantDuServeurDAbord() {
        assertEquals(550, Available.idFor(550, "Inception (2010)", null, false, ::lookup))
        // « 0 » : le serveur n'en sait rien.
        assertEquals(27205, Available.idFor(0, "Inception (2010)", null, false, ::lookup))
    }

    @Test fun sinonTitreEtAnnee() {
        assertEquals(27205, Available.idFor(null, "Inception (2010)", null, false, ::lookup))
        assertEquals(438631, Available.idFor(null, "Dune", 2021, false, ::lookup))
        // Sans année : rien (un titre seul ne suffit pas).
        assertNull(Available.idFor(null, "Inception", null, false, ::lookup))
        // Trouvé, mais d'une autre année : pas le même film.
        assertNull(Available.idFor(null, "Le Pacte (2011)", null, false, ::lookup))
        // Film ≠ série.
        assertNull(Available.idFor(null, "Inception (2010)", null, true, ::lookup))
    }

    @Test fun ceQuIlResteAChercher() {
        val names = listOf(Triple("Inception (2010)", null, null), Triple("Inception", 2010, null), Triple("Dune (2021)", null, 438631),
            Triple("Sans année", null, null), Triple("Heat (1995)", null, null))
        val todo = Available.toAsk(names, false) { t, y, s -> Available.matchKey(t, y, s) == "m|inception|2010" }
        assertEquals(listOf("Heat" to 1995), todo)
    }

    @Test fun videothequeSeriesUneFois() {
        val items = listOf(
            Fixtures.item("Inception.2010.mkv").copy(tmdb = 27205),
            Fixtures.item("Heat.1995.mkv"), // reconnu avant que l'identifiant ne soit gardé : le cache de TMDB
            Fixtures.item("Inconnu.mkv", known = false),
            Fixtures.item("Show.S01E01.mkv", series = "show").copy(tmdb = 1399),
            Fixtures.item("Show.S01E02.mkv", series = "show").copy(tmdb = 1399),
        )
        val src = Available.lanSource(items) { t, y, s -> if (t == "Heat" && y == 1995 && !s) 949 else null }
        assertEquals(setOf(27205, 949), src.movies)
        assertEquals(setOf(1399), src.shows)
    }

    @Test fun identifiantTmdbDuServeur() {
        assertEquals(27205, Xtream.tmdbOf(mapOf("tmdb" to "27205")))
        assertEquals(27205, Xtream.tmdbOf(mapOf("tmdb" to "", "tmdb_id" to "27205")))
        assertNull(Xtream.tmdbOf(mapOf("tmdb" to "0")))
        assertNull(Xtream.tmdbOf(mapOf("name" to "x")))
        assertEquals(2010, Xtream.yearOf(mapOf("releasedate" to "2010-07-16")))
        assertNull(Xtream.yearOf(mapOf("year" to "")))
    }
}
