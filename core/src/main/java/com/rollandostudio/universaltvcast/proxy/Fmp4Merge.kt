package com.rollandostudio.universaltvcast.proxy

import com.rollandostudio.universaltvcast.proxy.Bytes.Box
import com.rollandostudio.universaltvcast.proxy.Bytes.boxes
import com.rollandostudio.universaltvcast.proxy.Bytes.u32
import com.rollandostudio.universaltvcast.proxy.Bytes.u64
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * Recolle le son à l'image pour les vidéos « MP4 par morceaux » (CMAF : Arte, et beaucoup de sites) quand le site les
 * sert à part. Les télés DLNA qui ne lisent pas le HLS reçoivent alors un seul MP4 fragmenté avec les deux pistes.
 *
 * - l'en-tête : la boîte `moov` de l'image, à laquelle on ajoute la piste du son (renumérotée) et son `trex` ;
 * - chaque morceau : les fragments `moof`/`mdat` de l'image, puis ceux du son, piste renumérotée dans `tfhd`,
 *   numéros de séquence (`mfhd`) qui se suivent. Rien n'est réencodé ni recopié en mémoire au-delà d'un morceau.
 */
class Fmp4Merge {
    private var audioId = 2
    private var seq = 1


    private fun putInt(b: ByteArray, at: Int, v: Int) { ByteBuffer.wrap(b, at, 4).putInt(v) }
    private fun getInt(b: ByteArray, at: Int) = ByteBuffer.wrap(b, at, 4).int

    private fun box(type: String, vararg parts: ByteArray): ByteArray {
        val len = 8 + parts.sumOf { it.size }
        val out = ByteArrayOutputStream(len)
        out.write(ByteBuffer.allocate(4).putInt(len).array())
        out.write(type.toByteArray(Charsets.ISO_8859_1))
        parts.forEach(out::write)
        return out.toByteArray()
    }

    private fun slice(b: ByteArray, x: Box) = b.copyOfRange(x.start, x.end)

    /** Numéro de piste de `tkhd` (version 0 : après 8 octets de dates ; version 1 : après 16). */
    private fun tkhdIdAt(b: ByteArray, tkhd: Box) = tkhd.body + 4 + if (b[tkhd.body].toInt() == 1) 16 else 8

    /** En-tête fusionné (ftyp + moov à deux pistes). Null si l'un des deux en-têtes est illisible. */
    fun init(video: ByteArray, audio: ByteArray): ByteArray? {
        val vTop = boxes(video)
        val aTop = boxes(audio)
        val vMoov = vTop.firstOrNull { it.type == "moov" } ?: return null
        val aMoov = aTop.firstOrNull { it.type == "moov" } ?: return null
        val vKids = boxes(video, vMoov.body, vMoov.end)
        val aKids = boxes(audio, aMoov.body, aMoov.end)
        val aTrak = aKids.firstOrNull { it.type == "trak" } ?: return null
        val aMvex = aKids.firstOrNull { it.type == "mvex" } ?: return null
        val aTrex = boxes(audio, aMvex.body, aMvex.end).firstOrNull { it.type == "trex" } ?: return null

        // Numéro libre pour le son : après les pistes de l'image.
        val vIds = vKids.filter { it.type == "trak" }.mapNotNull { t ->
            boxes(video, t.body, t.end).firstOrNull { it.type == "tkhd" }?.let { getInt(video, tkhdIdAt(video, it)) }
        }
        audioId = (vIds.maxOrNull() ?: 1) + 1

        val trak = slice(audio, aTrak)
        boxes(trak, 8, trak.size).firstOrNull { it.type == "tkhd" }?.let { putInt(trak, tkhdIdAt(trak, it), audioId) }
        val trex = slice(audio, aTrex)
        putInt(trex, 12, audioId)

        val moov = ByteArrayOutputStream()
        for (k in vKids) {
            val bytes = slice(video, k)
            when (k.type) {
                // next_track_ID : les 4 derniers octets de mvhd.
                "mvhd" -> { putInt(bytes, bytes.size - 4, audioId + 1); moov.write(bytes) }
                "mvex" -> {
                    val inner = ByteArrayOutputStream()
                    boxes(video, k.body, k.end).forEach { inner.write(slice(video, it)) }
                    inner.write(trex)
                    moov.write(box("mvex", inner.toByteArray()))
                }
                "pssh" -> Unit
                else -> moov.write(bytes)
            }
            // La piste du son, juste après la dernière piste de l'image.
            if (k.type == "trak" && k === vKids.last { it.type == "trak" }) moov.write(trak)
        }
        val out = ByteArrayOutputStream()
        vTop.firstOrNull { it.type == "ftyp" }?.let { out.write(slice(video, it)) }
        out.write(box("moov", moov.toByteArray()))
        return out.toByteArray()
    }

    /** Fragments d'un morceau (moof + mdat), séquence renumérotée ; [asAudio] : piste du son renumérotée. */
    private fun fragments(b: ByteArray, asAudio: Boolean, out: ByteArrayOutputStream) {
        for (x in boxes(b)) {
            when (x.type) {
                "moof" -> {
                    val m = slice(b, x)
                    for (k in boxes(m, 8, m.size)) {
                        if (k.type == "mfhd") putInt(m, k.body + 4, seq++)
                        if (k.type == "traf" && asAudio) {
                            boxes(m, k.body, k.end).firstOrNull { it.type == "tfhd" }?.let { putInt(m, it.body + 4, audioId) }
                        }
                    }
                    out.write(m)
                }
                "mdat" -> out.write(b, x.start, x.size)
                // styp, sidx, prft, emsg… : inutiles une fois recollés.
                else -> Unit
            }
        }
    }

    /** Un morceau d'image et le son qui couvre la même durée, l'un après l'autre. */
    fun merge(video: ByteArray, audio: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(video.size + audio.size)
        fragments(video, false, out)
        if (audio.isNotEmpty()) fragments(audio, true, out)
        return out.toByteArray()
    }
}

/**
 * Horloge continue pour un MP4 fragmenté assemblé de morceaux HLS : après une coupure (publicité, pré-roll), le temps
 * de départ des fragments (`tfdt`) repart d'ailleurs ; on le décale pour qu'il suive le morceau précédent, piste par
 * piste (chacune a sa propre échelle de temps, lue dans l'en-tête).
 */
class Fmp4Clock {
    private val timescale = HashMap<Int, Long>()
    private val offset = HashMap<Int, Long>()
    private val nextStart = HashMap<Int, Long>()

    /** Boîtes filles de [from, to). */
    private fun kids(b: ByteArray, from: Int, to: Int) = boxes(b, from, to)

    /** Lit l'échelle de temps de chaque piste dans un en-tête (moov → trak → tkhd + mdia/mdhd). */
    fun init(b: ByteArray) {
        for (top in kids(b, 0, b.size).filter { it.type == "moov" }) for (trak in kids(b, top.body, top.end).filter { it.type == "trak" }) {
            val k = kids(b, trak.body, trak.end)
            val tkhd = k.firstOrNull { it.type == "tkhd" } ?: continue
            val id = u32(b, tkhd.body + 4 + if (b[tkhd.body].toInt() == 1) 16 else 8).toInt()
            val mdia = k.firstOrNull { it.type == "mdia" } ?: continue
            val mdhd = kids(b, mdia.body, mdia.end).firstOrNull { it.type == "mdhd" } ?: continue
            timescale[id] = u32(b, mdhd.body + 4 + if (b[mdhd.body].toInt() == 1) 16 else 8)
        }
    }

    /** Morceau suivant ([seconds] : sa durée) ; [discontinuity] : il suit une coupure. Modifie [data] sur place. */
    fun process(data: ByteArray, seconds: Double, discontinuity: Boolean): ByteArray {
        val seen = HashSet<Int>()
        for (moof in kids(data, 0, data.size).filter { it.type == "moof" }) for (traf in kids(data, moof.body, moof.end).filter { it.type == "traf" }) {
            val k = kids(data, traf.body, traf.end)
            val tfhd = k.firstOrNull { it.type == "tfhd" } ?: continue
            val tfdt = k.firstOrNull { it.type == "tfdt" } ?: continue
            val id = u32(data, tfhd.body + 4).toInt()
            val v1 = data[tfdt.body].toInt() == 1
            val at = tfdt.body + 4
            val base = if (v1) u64(data, at) else u32(data, at)
            if (discontinuity && id !in seen) nextStart[id]?.let { offset[id] = it - base }
            val moved = base + (offset[id] ?: 0L)
            if (v1) java.nio.ByteBuffer.wrap(data, at, 8).putLong(moved)
            else java.nio.ByteBuffer.wrap(data, at, 4).putInt(moved.coerceIn(0, 0xFFFFFFFFL).toInt())
            if (id !in seen) {
                seen += id
                timescale[id]?.let { ts -> nextStart[id] = moved + (seconds * ts).toLong() }
            }
        }
        return data
    }
}
