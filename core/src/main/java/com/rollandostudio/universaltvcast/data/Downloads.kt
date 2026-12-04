package com.rollandostudio.universaltvcast.data

import android.content.Context
import com.rollandostudio.universaltvcast.util.DelayedWrite
import com.rollandostudio.universaltvcast.util.Disk
import com.rollandostudio.universaltvcast.util.objects
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Films et épisodes du NAS gardés sur le téléphone, pour les regarder sans le réseau (le train, les vacances).
 *
 * Deux façons : la copie du fichier tel quel (toutes ses langues et ses sous-titres), ou une version « plus légère »
 * convertie sur le téléphone (720p, une seule langue : celle du téléphone si le film l'a), trois à quatre fois plus
 * petite. Les fichiers vont dans le dossier propre à l'appli (ni la galerie ni les autres applis ne les voient,
 * supprimés avec l'appli). Ce registre tient la liste ; le téléchargement lui-même est fait par l'appli téléphone.
 *
 * Une vidéo téléchargée garde l'adresse de son original ([Dl.source]) : la reprise, « vu » et la vidéothèque la
 * reconnaissent, et la lecture prend la copie du téléphone (plus rapide, et sans réseau).
 */
object Downloads {
    enum class State { WAITING, RUNNING, PAUSED, DONE, FAILED }

    /**
     * [source] : adresse de l'original (« content:// » d'un partage, ou celle d'un serveur multimédia) ; [light] :
     * version plus légère ; [bytes] et [total] : où en est la copie (octets), ou la conversion (pour mille dans
     * [bytes], [total] à 1000) ; [why] : la raison d'un échec, en clair.
     */
    data class Dl(
        val source: String, val name: String, val title: String, val poster: String?, val backdrop: String?,
        val series: String? = null, val season: Int? = null, val episode: Int? = null, val light: Boolean = false,
        val file: String, val state: State = State.WAITING, val bytes: Long = 0, val total: Long = 0, val why: String? = null,
        val at: Long = System.currentTimeMillis(), val durSec: Double? = null, val mime: String? = null,
    ) {
        val done: Boolean get() = state == State.DONE && File(file).exists()
        val fraction: Float get() = if (total > 0) (bytes.toFloat() / total).coerceIn(0f, 1f) else 0f
        /** Place prise sur le téléphone (octets). */
        val size: Long get() = File(file).takeIf { it.exists() }?.length() ?: File("$file.part").length()
        val url: String get() = android.net.Uri.fromFile(File(file)).toString()
    }

    private lateinit var app: Context
    private val _list = MutableStateFlow<List<Dl>>(emptyList())
    val list: StateFlow<List<Dl>> = _list
    private val index get() = File(app.filesDir, "downloads.json")

    fun init(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
        _list.value = runCatching {
            JSONArray(index.readText()).objects().map { read(it) }
        }.getOrDefault(emptyList())
            // Coupé en route (appli arrêtée) : à reprendre, pas « en cours ».
            .map { if (it.state == State.RUNNING) it.copy(state = State.WAITING) else it }
    }

    /** Dossier des vidéos téléchargées (propre à l'appli). */
    fun dir(): File = (app.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES) ?: File(app.filesDir, "movies")).apply { mkdirs() }

    /** Place libre là où vont les vidéos (octets). */
    fun freeBytes(): Long = runCatching { android.os.StatFs(dir().path).availableBytes }.getOrDefault(0L)

    fun of(source: String?): Dl? = source?.let { s -> _list.value.firstOrNull { it.source == s } }

    /** La copie du téléphone d'une vidéo du NAS, si elle est complète. */
    fun local(source: String?): Dl? = of(source)?.takeIf { it.done }

    /** L'original d'une vidéo lue depuis sa copie (pour noter la reprise et « vu » au bon endroit). */
    fun sourceOf(url: String): String? = if (!url.startsWith("file:") || !::app.isInitialized) null
        else _list.value.firstOrNull { it.url == url }?.source

    /** Une vidéo lue depuis sa copie, vue comme son original (historique, « Reprendre », épisode suivant). */
    fun original(m: com.rollandostudio.universaltvcast.cast.Media): com.rollandostudio.universaltvcast.cast.Media {
        val src = sourceOf(m.url) ?: return m
        return m.copy(url = src, nextUrl = m.nextUrl?.let { sourceOf(it) ?: it })
    }

    /** Ajoute (ou relance) un téléchargement ; l'appli s'occupe de le faire. */
    fun add(d: Dl) {
        _list.update { l -> listOf(d.copy(state = State.WAITING, why = null)) + l.filter { it.source != d.source } }
        save()
    }

    /**
     * Avancement seul (octets) : en mémoire tout de suite, sur le disque au plus 30 s après (pas à chaque seconde) ;
     * un changement d'état (fini, en pause, échec…) est écrit tout de suite.
     */
    fun update(source: String, f: (Dl) -> Dl) {
        var progressOnly = true
        _list.update { l -> l.map { d -> if (d.source == source) f(d).also { n -> progressOnly = n.copy(bytes = d.bytes, total = d.total) == d } else d } }
        if (progressOnly) writes.later { write() } else save()
    }

    /** Retire un téléchargement (fini ou non) et efface ses fichiers. */
    fun remove(source: String) {
        val d = of(source) ?: return
        _list.update { l -> l.filter { it.source != source } }
        runCatching { File(d.file).delete(); File(d.file + ".part").delete() }
        save()
    }

    /** Fichiers d'un nom tiré de la vidéo, sans caractère gênant, unique dans le dossier. */
    fun fileFor(name: String, light: Boolean, mime: String? = null): File {
        // Nom sans extension (serveurs multimédias : « Interstellar.2014.1080p.BluRay.x264 ») : d'après le type annoncé.
        val video = com.rollandostudio.universaltvcast.lan.Lan.kindOf(null, name) == com.rollandostudio.universaltvcast.lan.LanEntry.Kind.VIDEO
        val base = (if (video) name.substringBeforeLast('.') else name).replace(Regex("[^\\p{L}\\p{N} ._()-]"), "_").take(120)
        val ext = when {
            light -> "mp4"
            video -> name.substringAfterLast('.').lowercase()
            mime?.contains("matroska") == true -> "mkv"
            mime?.contains("mp4") == true -> "mp4"
            mime?.contains("avi") == true -> "avi"
            mime?.contains("mp2t") == true -> "ts"
            else -> "mkv"
        }
        var f = File(dir(), "$base.$ext"); var n = 2
        while (f.exists() || File(f.path + ".part").exists() || _list.value.any { it.file == f.path }) f = File(dir(), "$base ($n).$ext").also { n++ }
        return f
    }

    private val writes = DelayedWrite(30_000)

    private fun save() = writes.now { write() }

    /** Écrit tout de suite ce qui attend. */
    fun flush() = writes.flush()

    private fun write() {
        if (!::app.isInitialized) return
        val a = JSONArray()
        _list.value.forEach { d ->
            a.put(JSONObject().put("src", d.source).put("n", d.name).put("t", d.title).put("p", d.poster ?: "").put("b", d.backdrop ?: "")
                .put("s", d.series ?: "").put("sn", d.season ?: 0).put("ep", d.episode ?: 0).put("l", d.light).put("f", d.file)
                .put("st", d.state.name).put("by", d.bytes).put("to", d.total).put("w", d.why ?: "").put("at", d.at).put("du", d.durSec ?: 0.0).put("mi", d.mime ?: ""))
        }
        runCatching { Disk.writeAtomic(index, a.toString()) }
    }

    private fun read(o: JSONObject): Dl {
        fun s(k: String) = o.optString(k).ifEmpty { null }
        return Dl(o.getString("src"), o.getString("n"), o.getString("t"), s("p"), s("b"), s("s"), o.optInt("sn").takeIf { it > 0 },
            o.optInt("ep").takeIf { it > 0 }, o.optBoolean("l"), o.getString("f"),
            runCatching { State.valueOf(o.getString("st")) }.getOrDefault(State.WAITING), o.optLong("by"), o.optLong("to"), s("w"),
            o.optLong("at"), o.optDouble("du").takeIf { !it.isNaN() && it > 0 }, s("mi"))
    }
}
