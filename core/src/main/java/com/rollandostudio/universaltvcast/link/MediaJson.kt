package com.rollandostudio.universaltvcast.link

import com.rollandostudio.universaltvcast.cast.Media
import com.rollandostudio.universaltvcast.cast.SubSource
import org.json.JSONArray
import org.json.JSONObject

/** Une vidéo envoyée du téléphone à la télé reliée. */
object MediaJson {
    fun write(m: Media): JSONObject = JSONObject().apply {
        put("url", m.url); put("title", m.title); m.mime?.let { put("mime", it) }
        put("headers", JSONObject(m.headers as Map<*, *>))
        put("subs", JSONArray(m.subs.map { JSONObject().put("uri", it.uri).put("name", it.name) })); put("defaultSub", m.defaultSub)
        m.pageUrl?.let { put("pageUrl", it) }; put("startSec", m.startSec); m.fileName?.let { put("fileName", it) }
        m.posterUrl?.let { put("posterUrl", it) }; m.backdropUrl?.let { put("backdropUrl", it) }; m.logoUrl?.let { put("logoUrl", it) }
        m.season?.let { put("season", it) }; m.episode?.let { put("episode", it) }; m.audioUrl?.let { put("audioUrl", it) }
        m.channel?.let { put("channel", it) }; m.nextUrl?.let { put("nextUrl", it) }
    }

    fun read(o: JSONObject): Media {
        fun s(k: String) = if (o.has(k) && !o.isNull(k)) o.getString(k) else null
        val h = o.optJSONObject("headers")
        val subs = o.optJSONArray("subs")
        return Media(
            url = o.getString("url"), title = o.optString("title"), mime = s("mime"),
            headers = h?.keys()?.asSequence()?.associateWith { h.getString(it) }.orEmpty(),
            subs = subs?.let { a -> (0 until a.length()).map { a.getJSONObject(it).let { j -> SubSource(j.getString("uri"), j.getString("name")) } } }.orEmpty(),
            defaultSub = o.optInt("defaultSub", -1), pageUrl = s("pageUrl"), startSec = o.optDouble("startSec", 0.0), fileName = s("fileName"),
            posterUrl = s("posterUrl"), backdropUrl = s("backdropUrl"), logoUrl = s("logoUrl"),
            season = if (o.has("season")) o.getInt("season") else null, episode = if (o.has("episode")) o.getInt("episode") else null,
            audioUrl = s("audioUrl"), channel = s("channel"), nextUrl = s("nextUrl"),
        )
    }
}
