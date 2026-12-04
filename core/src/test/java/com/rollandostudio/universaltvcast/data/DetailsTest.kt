package com.rollandostudio.universaltvcast.data

import com.rollandostudio.universaltvcast.cast.Media
import com.rollandostudio.universaltvcast.data.Details.Play
import com.rollandostudio.universaltvcast.lan.Catalog
import com.rollandostudio.universaltvcast.lan.LanStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DetailsTest {
    private fun overview(seasons: Int? = null, episodes: Int? = null, runtime: String? = null) =
        Catalog.Overview(null, runtime, emptyList(), null, null, null, seasons, episodes)

    private val eps = listOf(
        Fixtures.item("Show.S01E01.mkv", dur = 1500.0), Fixtures.item("Show.S01E02.mkv", dur = 1560.0),
        Fixtures.item("Show.S02E01.mkv", dur = 1440.0))
    private val show = HomeFeed.Lib(Fixtures.seriesTile("Show", eps))

    @Test fun ligneDeLaSerie() {
        // Ce qu'on a seulement.
        assertEquals(Details.Facts(2, 3, null, 25, null), Details.facts(show, null))
        // Une partie de la série : la série entière d'après l'annuaire, et ce qu'on en a.
        assertEquals(Details.Facts(8, 73, 3, 25, null), Details.facts(show, overview(8, 73, "55 min")))
        // Pas de durée du serveur : celle de l'annuaire.
        assertEquals(Details.Facts(2, 3, null, null, "55 min"), Details.facts(Details.Have(2, 3), overview(runtime = "55 min")))
        // Un film n'a pas de ligne de série.
        assertNull(Details.facts(Fixtures.vodMovie("M"), null))
    }

    @Test fun boutonSerie() {
        val none = emptyMap<String, LanStore.Watch>()
        assertEquals(Details.PlayAction(Play.PLAY_EPISODE, 1, 1), Details.playAction(show, none))
        // Épisode 1 vu : l'épisode suivant.
        val seen1 = mapOf(eps[0].url to LanStore.Watch(1500.0, 1500.0, true))
        assertEquals(Details.PlayAction(Play.NEXT_EPISODE, 1, 2), Details.playAction(show, seen1))
        // Épisode 2 commencé : le reprendre.
        val mid2 = seen1 + (eps[1].url to LanStore.Watch(600.0, 1560.0, false))
        assertEquals(Details.PlayAction(Play.RESUME_EPISODE, 1, 2), Details.playAction(show, mid2))
        // Série d'un service pas encore chargée : « Épisodes ».
        assertEquals(Details.PlayAction(Play.EPISODES), Details.playAction(Fixtures.vodSeries("S"), none))
        // Chargée : son premier épisode.
        val ep = Xtream.Episode("9", 2, 3, "", "mp4", null, null)
        val loaded = Details.VodSeries(Xtream.SeriesInfo(null, null, listOf(ep)), listOf(Media(url = "u", title = "t")))
        assertEquals(Details.PlayAction(Play.PLAY_EPISODE, 2, 3), Details.playAction(Fixtures.vodSeries("S"), none, loaded))
        assertEquals(Details.Have(1, 1), Details.have(Fixtures.vodSeries("S"), loaded))
    }

    @Test fun boutonFilm() {
        val movie = Fixtures.item("Dune.2021.mkv")
        val lib = HomeFeed.Lib(Fixtures.movieTile(movie))
        assertEquals(Details.PlayAction(Play.PLAY), Details.playAction(lib, emptyMap()))
        assertEquals(Details.PlayAction(Play.RESUME, minutes = 12),
            Details.playAction(lib, mapOf(movie.url to LanStore.Watch(750.0, 9000.0, false))))
        // Moins de 30 s : pas commencé.
        assertEquals(Details.PlayAction(Play.PLAY), Details.playAction(lib, mapOf(movie.url to LanStore.Watch(20.0, 9000.0, false))))
        // Film d'un service : suivi par son adresse.
        val vod = Fixtures.vodMovie("Big Buck Bunny (2008)")
        val url = Details.watchUrl(vod)!!
        assertEquals(Details.PlayAction(Play.RESUME, minutes = 2), Details.playAction(vod, mapOf(url to LanStore.Watch(130.0, 600.0, false))))
    }

    @Test fun rechercheDansLAnnuaire() {
        assertEquals("Big Buck Bunny" to 2008, Details.lookup(Fixtures.vodMovie("Big Buck Bunny (2008)")))
        assertEquals("Dune" to 2021, Details.lookup(HomeFeed.Lib(Fixtures.movieTile(Fixtures.item("Dune.2021.1080p.mkv", year = 2021)))))
        // Vidéo non reconnue : rien à chercher.
        assertNull(Details.lookup(HomeFeed.Lib(Fixtures.movieTile(Fixtures.item("VID_0001.mp4", known = false)))))
        assertEquals("Show", Details.lookup(show)?.first)
    }
}
