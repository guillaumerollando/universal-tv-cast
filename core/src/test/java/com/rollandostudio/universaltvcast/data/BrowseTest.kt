package com.rollandostudio.universaltvcast.data

import com.rollandostudio.universaltvcast.lan.LanStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowseTest {
    private val dune = HomeFeed.Lib(Fixtures.movieTile(Fixtures.item("Dune.2021.mkv", title = "Dune", year = 2021, rating = 8.0)))
    private val alien = HomeFeed.Lib(Fixtures.movieTile(Fixtures.item("Alien.1979.mkv", title = "Alien", year = 1979, rating = 8.5)))
    private val bunny = Fixtures.vodMovie("Big Buck Bunny (2008)", rating = 65.0)
    private val show = Fixtures.vodSeries("Show")
    private val free = HomeFeed.Vod(Xtream.FREE, Xtream.Movie("3", "Libre", null, null, null, "mp4", 0L), null, null)

    @Test fun retoucherLeTriInverseLeSens() {
        val s = Browse.Settings()
        assertEquals(Browse.Settings("name", desc = false), s.pick("name"))
        assertEquals(Browse.Settings("name", desc = true), s.pick("name").pick("name"))
        assertEquals(Browse.Settings("year", desc = true), s.pick("name").pick("year"))
        assertFalse(s.changed)
        assertTrue(s.toggleHideWatched().changed)
    }

    @Test fun filmsOuSeries() {
        val all = listOf(dune, show, bunny)
        assertEquals(listOf(dune, bunny), Browse.ofKind(all, Xtream.Kind.MOVIES))
        assertEquals(listOf(show), Browse.ofKind(all, Xtream.Kind.SERIES))
        assertEquals(all, Browse.ofKind(all, null))
    }

    @Test fun trieEtMasqueLesVus() {
        val all = listOf(dune, alien, bunny)
        val year = Browse.Settings("year", desc = true)
        assertEquals(listOf(dune, bunny, alien), Browse.browse(all, null, year, emptyMap()) { it })
        val seen = mapOf(dune.tile.movie!!.url to LanStore.Watch(7000.0, 7000.0, true))
        assertEquals(listOf(bunny, alien), Browse.browse(all, null, year.copy(hideWatched = true), seen) { it })
        // Par source : l'ordre d'arrivée.
        assertEquals(all, Browse.browse(all, null, Browse.Settings(), emptyMap()) { it })
        // Au hasard : jamais le déjà vu tant qu'il reste autre chose.
        repeat(20) { assertTrue(Browse.random(all, seen) != dune) }
    }

    @Test fun pastilleEtSources() {
        assertEquals(Browse.Badge(year = 2008), Browse.badge(bunny, "year"))
        assertEquals(Browse.Badge(rating = 65.0), Browse.badge(bunny, "rating"))
        assertEquals(null, Browse.badge(bunny, "name"))
        val groups = Browse.groupBySource(listOf(bunny, free, dune))
        assertEquals(listOf(Browse.Source.VIDEOS, Browse.Source.FREE, Browse.Source.SERVICES), groups.map { it.first })
    }
}
