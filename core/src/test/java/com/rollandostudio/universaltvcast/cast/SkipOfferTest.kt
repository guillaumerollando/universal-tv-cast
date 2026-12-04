package com.rollandostudio.universaltvcast.cast

import com.rollandostudio.universaltvcast.cast.Skips.Kind
import com.rollandostudio.universaltvcast.cast.Skips.Segment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Le bouton « Passer » et l'épisode suivant : la même règle sur le téléphone et la télé. */
class SkipOfferTest {
    private val ep = Media(url = "smb://nas/Show.S01E01.mkv", title = "Show", nextUrl = "smb://nas/Show.S01E02.mkv")
    private fun state(pos: Double, vararg segs: Segment, media: Media = ep, live: Boolean = false) =
        CastState(media = media, position = pos, duration = 1500.0, skips = segs.toList(), live = live)

    @Test fun introAvecMarges() {
        val intro = Segment(Kind.INTRO, 60.0, 90.0)
        assertNull(Skips.current(state(59.0, intro)))
        assertEquals(intro, Skips.current(state(59.6, intro))?.segment)       // une demi-seconde avant
        assertEquals(intro, Skips.current(state(88.4, intro))?.segment)
        assertNull(Skips.current(state(88.6, intro)))                         // 1,5 s avant la fin : caché
        assertNull(Skips.current(state(70.0, intro))?.next)
    }

    @Test fun generiqueDeFin() {
        val credits = Segment(Kind.CREDITS, 1440.0, null)
        // Épisode : « Épisode suivant » à la place.
        assertEquals(ep.nextUrl, Skips.current(state(1450.0, credits))?.next)
        // Film (rien après) : pas de bouton.
        assertNull(Skips.current(state(1450.0, credits, media = ep.copy(nextUrl = null))))
        // Direct : jamais.
        assertNull(Skips.current(state(1450.0, credits, live = true)))
    }

    @Test fun episodeSuivant() {
        assertEquals(ep.nextUrl, ep.nextEpisodeUrl())
        assertNull(ep.copy(channel = "Arte").nextEpisodeUrl())
        assertEquals("https://site.test/serie/episode-13", Media(url = "u", title = "t", pageUrl = "https://site.test/serie/episode-12").nextEpisodeUrl())
        assertNull(state(0.0, live = true).nextEpisodeUrl())
    }
}
