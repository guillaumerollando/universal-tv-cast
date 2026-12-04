package com.rollandostudio.universaltvcast.lan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LanBrowserTest {
    private val dev = LanDevice(LanDevice.Kind.MEDIA_SERVER, "NAS", "192.168.1.2", 8200)
    private fun v(name: String) = LanEntry(name, false, "http://nas/$name", LanEntry.Kind.VIDEO, device = dev)
    private fun photo(name: String) = LanEntry(name, false, "http://nas/$name", LanEntry.Kind.PHOTO, device = dev)

    @Test fun affichesGardeesPhotosEcartees() {
        val all = listOf(v("Dune.mkv"), photo("Dune.jpg"), photo("Dune-poster.jpg"), photo("poster.jpg"), photo("IMG_001.jpg"))
        assertEquals(listOf("Dune.mkv", "Dune.jpg", "Dune-poster.jpg", "poster.jpg"), LanBrowser.keepPosters(all).map { it.name })
        // Sans vidéo : pas d'affiches, toutes les photos sont écartées.
        assertEquals(emptyList<LanEntry>(), LanBrowser.keepPosters(listOf(photo("poster.jpg"))))
    }

    @Test fun listeDeLecture() {
        val eps = listOf(v("Show.S01E01.mkv"), photo("poster.jpg"), v("Show.S01E02.mkv"))
        val list = LanBrowser.medias(eps, resume = { if (it.endsWith("E02.mkv")) 95.0 else 0.0 })
        assertEquals(listOf("Show S01E01", "Show S01E02"), list.map { it.title })
        assertEquals("http://nas/Show.S01E02.mkv", list[0].nextUrl)
        assertNull(list[1].nextUrl)
        assertEquals(95.0, list[1].startSec, 0.0)
        // Deux films : pas d'« épisode suivant » de l'un à l'autre.
        val films = LanBrowser.medias(listOf(v("Alien.1979.mkv"), v("Dune.2021.mkv")), resume = { 0.0 })
        assertNull(films[0].nextUrl)
    }
}
