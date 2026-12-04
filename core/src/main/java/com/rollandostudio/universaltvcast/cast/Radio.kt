package com.rollandostudio.universaltvcast.cast

import android.util.Log
import com.rollandostudio.universaltvcast.net.Http
import org.json.JSONArray
import java.io.InputStream
import java.net.HttpURLConnection

/**
 * Radios en ligne pour l'ambiance, trouvées dans l'annuaire libre Radio Browser (radio-browser.info, sans clé ni
 * compte) par style, et leur son glissé tel quel dans le flux vidéo de l'ambiance ([SlideStream]) : pas de
 * réencodage, les trames MP3 ou AAC sont découpées et calées sur l'horloge de la vidéo.
 */
object Radio {
    private const val TAG = "TvCastRadio"
    private const val UA = "UniversalTVCast/1.0 (+https://rollandostudio.com)"
    /** Les « TOP 100 », « # … » : des compilations bruyantes, pas une ambiance. */
    private val NOISY_NAME = Regex("^[#_\\-\\s*]")
    private val STREAM_TITLE = Regex("StreamTitle='(.*?)';")

    /**
     * Une radio : nom, adresse du flux (et, trouvée par recherche, son pays et son logo). [meta] : identifiant
     * Radio France du titre en cours (leurs flux ne le portent pas, voir [RfTitles]).
     */
    data class Station(val name: String, val url: String, val country: String? = null, val logo: String? = null, val meta: Int? = null)

    /**
     * Recherche d'une radio par son nom dans l'annuaire (« Mes radios » : on choisit la sienne), les plus écoutées
     * d'abord ; MP3 ou AAC seulement (ce que l'ambiance sait glisser dans la vidéo sans réencoder).
     */
    fun search(name: String): List<Station> {
        val q = name.trim()
        val cc = java.util.Locale.getDefault().country.uppercase()
        val enc = java.net.URLEncoder.encode(q, "UTF-8")
        // Les radios du pays du téléphone d'abord, puis le monde ; seulement celles dont le nom contient vraiment ce
        // qu'on cherche (l'annuaire remonte des « TOP 100 DJ CHARTS » qui glissent tous les mots dans leur nom).
        val local = if (cc.length == 2) query("stations/search?name=$enc&countrycode=$cc&order=clickcount&reverse=true&limit=30&hidebroken=true") else emptyList()
        val world = query("stations/search?name=$enc&order=clickcount&reverse=true&limit=60&hidebroken=true")
        val words = fold(q).split(' ').filter { it.isNotBlank() }
        return (local + world)
            .filter { st -> val n = fold(st.name); words.all { n.contains(it) } && !NOISY_NAME.containsMatchIn(st.name) }
            .distinctBy { fold(it.name) }.take(40)
    }

    private fun fold(s: String) = com.rollandostudio.universaltvcast.util.Text.fold(s)

    /**
     * L'annuaire a plusieurs serveurs ; « all » en tire un au hasard, parfois en panne : on essaie les autres avant
     * de renoncer. Null si aucun ne répond.
     */
    private val MIRRORS = listOf("all.api.radio-browser.info", "de1.api.radio-browser.info", "de2.api.radio-browser.info", "fi1.api.radio-browser.info")
    @Volatile private var goodMirror = MIRRORS[0]
    private fun api(path: String): JSONArray? {
        for (h in listOf(goodMirror) + MIRRORS.filter { it != goodMirror }) {
            val a = runCatching {
                val c = Http.open("https://$h/json/$path", mapOf("User-Agent" to UA), connectTimeout = 5000, readTimeout = 8000)
                try { JSONArray(c.inputStream.use { String(it.readBytes()) }) } finally { c.disconnect() }
            }.onFailure { Log.i(TAG, "annuaire $h : ${it.message}") }.getOrNull()
            if (a != null) { goodMirror = h; return a }
        }
        return null
    }

    private fun query(path: String): List<Station> = runCatching {
        val a = api(path) ?: return@runCatching emptyList()
        (0 until a.length()).mapNotNull { i ->
            val o = a.getJSONObject(i)
            val codec = o.optString("codec").uppercase()
            if (codec != "MP3" && codec != "AAC" && codec != "AAC+") return@mapNotNull null
            val url = o.optString("url_resolved").ifBlank { o.optString("url") }.takeIf { it.startsWith("http") } ?: return@mapNotNull null
            val n = o.optString("name").trim().ifBlank { return@mapNotNull null }
            Station(n, url, o.optString("country").ifBlank { null }, o.optString("favicon").takeIf { it.startsWith("http") })
        }
    }.onFailure { Log.i(TAG, "annuaire : ${it.message}") }.getOrDefault(emptyList())

    /** Les réponses de l'annuaire par style, gardées 6 h (relancer l'ambiance ne repasse pas par l'annuaire). */
    private val byTag = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<Station>>>()

    /**
     * Les radios les plus écoutées d'un style dans l'annuaire (MP3 ou AAC, au moins 96 kb/s, sans les flux signalés en
     * panne) ; liste vide si l'annuaire ne répond pas.
     */
    fun stations(tags: List<String>): List<Station> {
        val out = LinkedHashMap<String, Station>()
        for (tag in tags) {
            val cached = byTag[tag]?.takeIf { System.currentTimeMillis() - it.first < 6 * 3600_000L }?.second
            val found = cached ?: runCatching {
                val a = api("stations/bytag/${java.net.URLEncoder.encode(tag, "UTF-8")}?order=clickcount&reverse=true&limit=40&hidebroken=true")
                    ?: return@runCatching null
                val list = ArrayList<Station>()
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    val codec = o.optString("codec").uppercase()
                    if (codec != "MP3" && codec != "AAC" && codec != "AAC+") continue
                    if (o.optInt("bitrate") in 1..95) continue
                    val url = o.optString("url_resolved").ifBlank { o.optString("url") }
                    if (!url.startsWith("http")) continue
                    val name = o.optString("name").trim().ifBlank { continue }
                    if (name.contains("christmas", true) || name.contains("xmas", true)) continue
                    // Les « TOP 100 », « # … » : des compilations bruyantes, pas une ambiance.
                    if (NOISY_NAME.containsMatchIn(name)) continue
                    list += Station(name, url)
                }
                list.also { byTag[tag] = System.currentTimeMillis() to it }
            }.onFailure { Log.i(TAG, "annuaire ($tag) : ${it.message}") }.getOrNull().orEmpty()
            found.forEach { out.putIfAbsent(it.name.lowercase(), it) }
        }
        return out.values.toList()
    }

    /**
     * D'abord les radios choisies ([safe], une par une, dans l'ordre), puis seulement les autres ([rest]) si aucune ne
     * répond : une radio de l'annuaire plus rapide à répondre ne passe jamais devant celles qu'on a choisies.
     */
    fun openPreferred(safe: List<Station>, rest: List<Station>, accept: (Feed) -> Boolean = { true }): Feed? {
        for (st in safe) Feed.open(st)?.let { f -> if (accept(f)) return f else f.stop() }
        return openFirst(rest.filter { r -> safe.none { it.url == r.url } }, accept)
    }

    /**
     * La première radio de [candidates] qui envoie vraiment du son (MP3 ou AAC reconnu, pas seulement « 200 OK ») et
     * qu'[accept] veut bien : trois essais à la fois, dans l'ordre de la liste, pour ne pas attendre une radio muette
     * 20 s avant de passer à la suivante. Les autres connexions ouvertes sont refermées. Null si aucune ne répond.
     */
    fun openFirst(candidates: List<Station>, accept: (Feed) -> Boolean = { true }): Feed? {
        if (candidates.isEmpty()) return null
        val winner = java.util.concurrent.atomic.AtomicReference<Feed?>(null)
        val left = java.util.concurrent.atomic.AtomicInteger(candidates.size)
        val done = java.util.concurrent.CountDownLatch(1)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(3) { r -> Thread(r, "radio-open").apply { isDaemon = true } }
        for (st in candidates) pool.execute {
            if (winner.get() == null) {
                val f = Feed.open(st)?.let { f -> if (accept(f)) f else { f.stop(); null } }
                if (f != null && !winner.compareAndSet(null, f)) f.stop()
            }
            if (winner.get() != null || left.decrementAndGet() == 0) done.countDown()
        }
        done.await(90, java.util.concurrent.TimeUnit.SECONDS)
        pool.shutdown()
        return winner.get()
    }

    /**
     * Le son d'une radio, en continu vers [stream]. Démarré par [open] (qui dit si c'est du MP3 ou de l'AAC),
     * puis [run] jusqu'à l'arrêt du flux ou de la radio ; se reconnecte seul après une coupure.
     */
    class Feed internal constructor(val station: Station, private var conn: HttpURLConnection?, private var input: InputStream, val streamType: Int,
                                    /** Fréquence du son (44 100, 48 000…) ; 0 : inconnue. */
                                    val sampleRate: Int = 0) {
        /**
         * Même format que [o] : même codage (MP3 / AAC) et même fréquence. Seulement alors une radio peut prendre la
         * suite d'une autre dans le même flux : sinon le décodeur de la télé (et l'analyse du son des visualiseurs)
         * se dérègle, et l'image finit par saccader.
         */
        fun sameFormat(o: Feed) = streamType == o.streamType && (sampleRate == 0 || o.sampleRate == 0 || sampleRate == o.sampleRate)
        @Volatile private var stopped = false
        /** Le morceau qui passe (« Artiste - Titre »), quand la radio le dit ; null sinon. */
        @Volatile var onTitle: ((String) -> Unit)? = null
        private val relay: (String) -> Unit = { t -> onTitle?.invoke(t) }
        fun stop() { stopped = true; runCatching { input.close() }; runCatching { conn?.disconnect() } }
        val isStopped: Boolean get() = stopped
        internal fun relayTitle(t: String) = relay(t)
        /** Pour une source locale (« Ma musique ») : annonce le morceau qui commence. */
        internal fun title(t: String) = relay(t)

        companion object {
            /** Se connecte et reconnaît le format (MP3 : 0x03, AAC : 0x0F) ; null si la radio ne répond pas. */
            fun open(st: Station): Feed? = runCatching {
                val c = Http.open(st.url, mapOf("User-Agent" to UA, "Icy-MetaData" to "1"), connectTimeout = 8000, readTimeout = 15_000)
                if (c.responseCode !in 200..299) { c.disconnect(); return@runCatching null }
                val titles = TitleBox()
                val ins = java.io.BufferedInputStream(Icy.wrap(c, titles), 64 * 1024)
                ins.mark(16 * 1024)
                val head = ByteArray(8 * 1024)
                var n = 0
                while (n < head.size) { val k = ins.read(head, n, head.size - n); if (k < 0) break; n += k }
                ins.reset()
                val type = Frames.detect(head, n) ?: run { c.disconnect(); return@runCatching null }
                val rate = Frames.next(head, 0, n, type)?.rate ?: 0
                Feed(st, c, ins, type, rate).also { f -> titles.target = f.relay; st.meta?.let { RfTitles.follow(it, f) } }
            }.onFailure { Log.i(TAG, "${st.name} : ${it.message}") }.getOrNull()
        }

        /** Lit les trames et les envoie au flux, calées sur son horloge (un peu d'avance, jamais trop). */
        fun run(stream: SlideStream) {
            val buf = ByteArray(256 * 1024)
            var len = 0
            var pts = -1L
            var failures = 0
            while (!stopped && stream.alive) {
                try {
                    val k = input.read(buf, len, buf.size - len)
                    if (k < 0) throw java.io.EOFException()
                    len += k
                    var off = 0
                    while (true) {
                        val f = Frames.next(buf, off, len, streamType) ?: break
                        if (f.start + f.length > len) break // trame coupée : on attend la suite
                        val now = stream.ptsNow()
                        if (now < 0) { off = f.start + f.length; continue } // la vidéo n'a pas commencé
                        // Départ (ou retard après une coupure) : on se recale juste devant l'image.
                        // Le son ne recule jamais : une radio qui prend la suite d'une autre (choisie, ou après une
                        // coupure) repart de là où la précédente s'est arrêtée. Un son qui recule désynchronise la
                        // télé (elle cale l'image sur le son) : l'image saccade.
                        if (pts < 0) pts = maxOf(now + 18_000, stream.audioEnd)
                        else if (pts < now - 27_000) pts = maxOf(now + 18_000, stream.audioEnd)
                        stream.audio(buf.copyOfRange(f.start, f.start + f.length), pts)
                        pts += f.samples * 90_000L / f.rate
                        stream.audioEnd = pts
                        off = f.start + f.length
                        // Pas plus de 1,5 s d'avance (la radio envoie souvent une réserve d'un coup au départ) : la télé
                        // n'a pas à garder des secondes de son d'avance en mémoire.
                        val ahead = pts - stream.ptsNow()
                        if (ahead > 135_000) Thread.sleep((ahead - 90_000) / 90)
                    }
                    if (off > 0) { System.arraycopy(buf, off, buf, 0, len - off); len -= off }
                    if (len == buf.size) len = 0 // pas une seule trame reconnue : on repart de zéro
                    failures = 0
                } catch (e: Exception) {
                    if (stopped || !stream.alive) break
                    // Source locale finie ou cassée : rien à reconnecter.
                    if (conn == null || ++failures > 6) { Log.i(TAG, "${station.name} : fin (${e.message})"); break }
                    Log.i(TAG, "${station.name} : coupure (${e.message}), reconnexion")
                    Thread.sleep(1500L * failures)
                    runCatching {
                        conn?.disconnect()
                        conn = Http.open(station.url, mapOf("User-Agent" to UA, "Icy-MetaData" to "1"), connectTimeout = 8000, readTimeout = 15_000)
                        input = java.io.BufferedInputStream(Icy.wrap(conn!!, TitleBox().also { it.target = relay }), 64 * 1024)
                        len = 0
                    }
                }
            }
            stop()
        }
    }

    /** Où envoyer le titre lu dans le flux (le [Feed] n'existe pas encore quand la connexion s'ouvre). */
    internal class TitleBox { @Volatile var target: ((String) -> Unit)? = null }

    /**
     * Le titre du morceau, glissé dans le flux par la radio (protocole « ICY », que presque toutes les radios en ligne
     * parlent) : tous les « icy-metaint » octets de son, un petit bloc « StreamTitle='Artiste - Titre'; ». On le retire
     * du son et on le transmet ; une radio qui ne l'envoie pas est lue telle quelle.
     */
    internal object Icy {
        fun wrap(c: HttpURLConnection, box: TitleBox): InputStream {
            val every = c.getHeaderField("icy-metaint")?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: return c.inputStream
            return Stream(c.inputStream, every, box)
        }

        private class Stream(private val src: InputStream, private val every: Int, private val box: TitleBox) : InputStream() {
            private var left = every
            private var last: String? = null
            override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 0xFF }
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (left == 0) { meta(); left = every }
                val n = src.read(b, off, minOf(len, left))
                if (n > 0) left -= n
                return n
            }
            private fun meta() {
                val size = src.read().takeIf { it >= 0 } ?: return
                if (size == 0) return
                val block = ByteArray(size * 16)
                var got = 0
                while (got < block.size) { val k = src.read(block, got, block.size - got); if (k < 0) break; got += k }
                val text = String(block, 0, got, Charsets.UTF_8).trimEnd('\u0000')
                val title = STREAM_TITLE.find(text)?.groupValues?.get(1)?.trim().orEmpty()
                if (title.isNotEmpty() && title != last) { last = title; box.target?.invoke(title) }
            }
            override fun close() = src.close()
        }
    }

    /** Découpage des trames MP3 (MPEG audio couche III) et AAC (ADTS). */
    internal object Frames {
        class Frame(val start: Int, val length: Int, val samples: Int, val rate: Int)

        private val MP3_RATES = arrayOf(intArrayOf(44100, 48000, 32000), intArrayOf(22050, 24000, 16000), intArrayOf(11025, 12000, 8000))
        private val MP3_KBPS_V1 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
        private val MP3_KBPS_V2 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
        private val AAC_RATES = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

        /** MP3 (0x03) ou AAC ADTS (0x0F) : trois trames d'affilée bien formées ; null sinon. */
        fun detect(b: ByteArray, n: Int): Int? {
            for (type in intArrayOf(0x03, 0x0F)) {
                var off = 0
                var ok = 0
                while (ok < 3) {
                    val f = next(b, off, n, type) ?: break
                    if (f.start + f.length > n) break
                    if (ok > 0 && f.start != off) { ok = 0 } // pas collée à la précédente : faux départ
                    ok++
                    off = f.start + f.length
                }
                if (ok >= 3) return type
            }
            return null
        }

        /** Prochaine trame à partir de [from] (cherche l'en-tête), ou null s'il n'y en a pas avant [to]. */
        fun next(b: ByteArray, from: Int, to: Int, type: Int): Frame? {
            var i = from
            while (i + 7 <= to) {
                if (b[i] == 0xFF.toByte() && (b[i + 1].toInt() and 0xE0) == 0xE0) {
                    val f = if (type == 0x0F) adts(b, i) else mp3(b, i)
                    if (f != null) return f
                }
                i++
            }
            return null
        }

        private fun mp3(b: ByteArray, i: Int): Frame? {
            val h1 = b[i + 1].toInt() and 0xFF; val h2 = b[i + 2].toInt() and 0xFF
            val ver = (h1 ushr 3) and 3 // 3 : MPEG-1, 2 : MPEG-2, 0 : MPEG-2.5
            val layer = (h1 ushr 1) and 3
            if (ver == 1 || layer != 1) return null // couche III seulement
            val br = (h2 ushr 4) and 15; val sr = (h2 ushr 2) and 3; val pad = (h2 ushr 1) and 1
            if (br == 0 || br == 15 || sr == 3) return null
            val v1 = ver == 3
            val rate = MP3_RATES[if (v1) 0 else if (ver == 2) 1 else 2][sr]
            val kbps = (if (v1) MP3_KBPS_V1 else MP3_KBPS_V2)[br]
            val len = (if (v1) 144 else 72) * kbps * 1000 / rate + pad
            return if (len < 24) null else Frame(i, len, if (v1) 1152 else 576, rate)
        }

        private fun adts(b: ByteArray, i: Int): Frame? {
            val h1 = b[i + 1].toInt() and 0xFF
            if ((h1 and 0xF6) != 0xF0) return null // synchro 0xFFF, couche 00
            val sr = ((b[i + 2].toInt() and 0xFF) ushr 2) and 15
            if (sr >= AAC_RATES.size) return null
            val len = ((b[i + 3].toInt() and 3) shl 11) or ((b[i + 4].toInt() and 0xFF) shl 3) or ((b[i + 5].toInt() and 0xFF) ushr 5)
            val blocks = (b[i + 6].toInt() and 3) + 1
            return if (len < 7) null else Frame(i, len, 1024 * blocks, AAC_RATES[sr])
        }
    }

    /**
     * Titre en cours des radios Radio France (FIP, France Musique), dont les flux n'envoient pas le titre : lu dans
     * leur annonce publique du direct (api.radiofrance.fr/livemeta, sans clé), au rythme qu'elle indique (10 s à 1 min),
     * tant que la radio joue. Seul l'identifiant de la radio est envoyé.
     */
    internal object RfTitles {
        fun follow(id: Int, f: Feed) {
            Thread({
                var last: String? = null
                Thread.sleep(2000) // le temps que l'ambiance branche son écouteur de titres
                while (!f.isStopped) {
                    var wait = 30_000L
                    runCatching {
                        val c = Http.open("https://api.radiofrance.fr/livemeta/live/$id/webrf_fip_player", mapOf("User-Agent" to UA), connectTimeout = 8000, readTimeout = 8000)
                        val o = try { org.json.JSONObject(c.inputStream.use { String(it.readBytes()) }) } finally { c.disconnect() }
                        wait = o.optLong("delayToRefresh", 30_000L).coerceIn(10_000L, 60_000L)
                        val now = o.optJSONObject("now")
                        val title = now?.optString("firstLine")?.trim().orEmpty()
                        val artist = now?.optString("secondLine")?.trim().orEmpty()
                        // « Le direct » (entre deux morceaux, ou une émission) : pas un morceau.
                        if (title.isNotEmpty() && !title.equals("Le direct", true) && now?.isNull("songUuid") == false) {
                            val t = if (artist.isNotEmpty()) "$artist - $title" else title
                            if (t != last) { last = t; f.relayTitle(t) }
                        }
                    }.onFailure { Log.i(TAG, "titre Radio France : ${it.message}") }
                    val end = System.currentTimeMillis() + wait
                    while (!f.isStopped && System.currentTimeMillis() < end) Thread.sleep(1000)
                }
            }, "radio-titres").apply { isDaemon = true }.start()
        }
    }
}
