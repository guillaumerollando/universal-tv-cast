package com.rollandostudio.universaltvcast.lan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NfoTest {
    @Test fun kodiMovie() {
        val n = Nfo.parse("""<?xml version="1.0" encoding="UTF-8"?>
            <movie><title>Le Fabuleux Destin d&apos;Amélie Poulain</title><originaltitle>x</originaltitle><year>2001</year>
            <uniqueid type="imdb">tt0211915</uniqueid><uniqueid type="tmdb" default="true">194</uniqueid></movie>""")!!
        assertEquals("Le Fabuleux Destin d'Amélie Poulain", n.title)
        assertEquals(2001, n.year)
        assertEquals(194, n.tmdb)
        assertEquals("tt0211915", n.imdb)
    }

    @Test fun tvshowWithPremiered() {
        val n = Nfo.parse("<tvshow><title>Kaamelott</title><premiered>2005-01-03</premiered><uniqueid type=\"tvdb\">79175</uniqueid></tvshow>")!!
        assertEquals("Kaamelott", n.title); assertEquals(2005, n.year); assertNull(n.tmdb); assertNull(n.imdb)
    }

    @Test fun urlOnly() {
        assertEquals(603, Nfo.parse("https://www.themoviedb.org/movie/603-the-matrix\n")!!.tmdb)
        assertEquals("tt0133093", Nfo.parse("   ░░ RELEASE ░░  imdb: https://www.imdb.com/title/tt0133093/  ")!!.imdb)
    }

    @Test fun nothingUseful() { assertNull(Nfo.parse("Ripped by nobody. Enjoy!")) }
}
