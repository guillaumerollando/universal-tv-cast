package com.rollandostudio.universaltvcast.data

import com.rollandostudio.universaltvcast.lan.Catalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommonHelpersTest {
    @Test fun notesSurDix() {
        assertEquals(7.4, Ratings.normalize(74.0)!!, 1e-9)
        assertEquals(7.4, Ratings.normalize(7.4)!!, 1e-9)
        assertNull(Ratings.normalize(0.0))
        assertNull(Ratings.normalize(null))
        assertEquals(7.4, Fixtures.vodMovie("A", rating = 74.0).rating10!!, 1e-9)
    }

    @Test fun serieOuFilm() {
        assertTrue(Fixtures.vodSeries("S").isSeries)
        assertFalse(Fixtures.vodMovie("M").isSeries)
        assertTrue(HomeFeed.Lib(Fixtures.seriesTile("S", listOf(Fixtures.item("S.S01E01.mkv")))).isSeries)
        assertFalse(HomeFeed.Lib(Fixtures.movieTile(Fixtures.item("Dune.2021.mkv"))).isSeries)
    }

    @Test fun titreAffiche() {
        assertEquals("Big Buck Bunny", Catalog.displayTitle("Big Buck Bunny (2008)"))
    }

    @Test fun anneeDeRepli() {
        assertEquals(2008, HomeFeed.year(Fixtures.vodMovie("Big Buck Bunny (2008)")))
        assertEquals(2010, HomeFeed.year(Fixtures.vodMovie("Big Buck Bunny (2008)", year = 2010)))
        assertEquals(2019, HomeFeed.year(Fixtures.vodSeries("Série", year = "2019-04-01")))
    }

    @Test fun chaine() {
        val m = Iptv.Channel("Arte", "http://x/arte.m3u8?t=1", "logo.png").toMedia()
        assertEquals(Iptv.HLS_MIME, m.mime)
        assertEquals("Arte", m.channel)
        assertEquals("logo.png", m.posterUrl)
        assertNull(Iptv.Channel("Arte", "http://x/arte.ts").toMedia().mime)
        val f = Library.FavChannel("http://x/a.m3u8", "A", null, page = "https://site/a").toMedia()
        assertEquals("https://site/a", f.pageUrl)
        assertEquals(Iptv.HLS_MIME, f.mime)
    }
}
