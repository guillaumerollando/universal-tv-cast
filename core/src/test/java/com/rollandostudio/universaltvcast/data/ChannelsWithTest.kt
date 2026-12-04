package com.rollandostudio.universaltvcast.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** La liste des chaînes : favorites, regardées par leur lien, puis celles des listes ; chacune une fois. */
class ChannelsWithTest {
    private val base = listOf(Iptv.Channel("France 2", "http://l/f2.m3u8"), Iptv.Channel("Arte", "http://l/arte.m3u8"),
        Iptv.Channel("TF1", "http://l/tf1.m3u8"))
    private fun live(name: String, url: String, page: String? = null) =
        Recent(name, url, null, emptyMap(), page, 0L, live = true, channel = name)

    @Test fun fusion() {
        val favs = listOf(Library.FavChannel("http://l/arte.m3u8", "Arte", null), Library.FavChannel("http://site/x.m3u8", "X", null, page = "https://site/x"))
        val recents = listOf(
            live("FRANCE 2", "http://autre/f2.m3u8"),                 // même chaîne qu'une liste (par le nom) : pas en double
            live("Locale", "http://loc/live.m3u8", "https://loc.test/direct"),
            Recent("Film", "http://f/film.mp4", null, emptyMap(), null, 0L))  // pas un direct
        val out = IptvStore.merge(base, favs, recents, hidden = setOf("http://l/tf1.m3u8"))
        assertEquals(listOf("Arte", "X", "Locale", "France 2"), out.map { it.name })
        assertEquals("https://loc.test/direct", out[2].page)
        assertEquals("https://site/x", out[1].toMedia().pageUrl)
    }

    @Test fun commeLeTelephone() {
        // Sans favoris ni chaînes cachées : les chaînes regardées absentes des listes, puis toutes celles des listes.
        val out = IptvStore.merge(base, emptyList(), listOf(live("Locale", "http://loc/live.m3u8")), emptySet())
        assertEquals(listOf("Locale", "France 2", "Arte", "TF1"), out.map { it.name })
    }

    @Test fun cle() = assertEquals(IptvStore.channelKey("France 2"), IptvStore.channelKey("FRANCE2"))
}
