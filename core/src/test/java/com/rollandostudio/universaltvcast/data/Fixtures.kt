package com.rollandostudio.universaltvcast.data

import com.rollandostudio.universaltvcast.lan.Videotheque

/** Données construites à la main pour les tests (vidéothèque, services). */
object Fixtures {
    val account = Xtream.Account("http://iptv.test/", "u", "p")

    fun item(name: String, url: String = "smb://nas/$name", title: String = name, year: Int? = null, rating: Double? = null,
             dur: Double? = null, known: Boolean = true, series: String? = null) = Videotheque.Item(
        url = url, ref = name, name = name, root = "r", mime = null, date = null, series = series, seriesRef = null,
        seriesTitle = series, title = title, year = year, poster = null, backdrop = null, logo = null, genres = emptyList(),
        rating = rating, known = known, dur = dur)

    fun movieTile(i: Videotheque.Item) = Videotheque.Tile("m" + i.url, i.title, null, i.rating, 0L, i, null)
    fun seriesTile(title: String, eps: List<Videotheque.Item>) = Videotheque.Tile("s$title", title, null, null, 0L, null, eps)

    fun vodMovie(name: String, year: Int? = null, rating: Double? = null, durSec: Int? = null) =
        HomeFeed.Vod(account, Xtream.Movie("1", name, null, rating, null, "mp4", 0L, year = year, durSec = durSec), null, null)
    fun vodSeries(name: String, year: String? = null) =
        HomeFeed.Vod(account, null, Xtream.Series("2", name, null, null, null, null, year), null)
}
