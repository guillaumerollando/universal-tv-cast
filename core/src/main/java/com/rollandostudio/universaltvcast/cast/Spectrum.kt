package com.rollandostudio.universaltvcast.cast

import android.media.MediaCodec
import android.media.MediaFormat
import android.util.Log
import java.util.concurrent.ArrayBlockingQueue
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Ce que « voit » le visualiseur de l'ambiance : le son de la radio (ou de « Ma musique »), décodé sur le téléphone,
 * découpé en [BANDS] bandes de fréquences (grave → aigu, échelle logarithmique) et en une courte forme d'onde.
 *
 * Chaque mesure est rangée à l'heure du flux (PTS 90 kHz) de son morceau de son : l'image dessinée à l'instant t prend
 * la mesure de t ; image et son restent donc calés sur la télé, même si le son arrive en avance.
 */
class Spectrum(private val streamType: Int) {
    companion object {
        const val BANDS = 48
        const val WAVE = 256
        private const val N = 2048
        private const val TAG = "TvCastSpectrum"
    }

    class Frame(val pts: Long, val bands: FloatArray, val wave: FloatArray, val level: Float)

    private val input = ArrayBlockingQueue<Pair<ByteArray, Long>>(200)
    private val frames = ArrayDeque<Frame>()
    private val lock = Object()
    @Volatile private var running = true
    private var codec: MediaCodec? = null

    // Fenêtre de Hann et tables de la FFT, préparées une fois.
    private val hann = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / (N - 1))).toFloat() }
    private val re = FloatArray(N)
    private val im = FloatArray(N)
    private val ring = FloatArray(N)
    private var ringPos = 0
    private var rate = 44100
    private var channels = 2
    /** Gain automatique : la plus forte valeur récente (chaque radio a son volume). */
    private var peak = 1e-3f
    private var waveAmp = 0.05f

    init { Thread({ loop() }, "ambiance-spectrum").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }.start() }

    /** Une trame son (MP3 ou AAC ADTS) à l'instant [pts] ; ignorée si le décodage prend du retard. */
    fun feed(frame: ByteArray, pts: Long) { input.offer(frame to pts) }

    fun stop() { running = false; input.offer(ByteArray(0) to -1L) }

    @Volatile private var resetAsked = false
    /** Une autre radio prend la suite : décodeur neuf (l'ancien peut rester muet sur le nouveau flux, sans erreur). */
    fun reset() { resetAsked = true }
    private var pending: Pair<ByteArray, Long>? = null

    /** La mesure la plus récente qui ne soit pas plus tardive que [pts] (l'instant de l'image à dessiner). */
    fun at(pts: Long): Frame? = synchronized(lock) {
        var best: Frame? = null
        for (f in frames) { if (f.pts <= pts) best = f else break }
        best ?: frames.firstOrNull()
    }

    private fun open(first: ByteArray?): MediaCodec {
        if (streamType == 0x03) {
            val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_MPEG, 44100, 2)
            return MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_MPEG).apply { configure(f, null, null, 0); start() }
        }
        // AAC : le décodeur d'Android ne lit pas toujours les en-têtes ADTS tout seul (il restait muet sur NIA, Caprice…).
        // On lui donne la configuration tirée de l'en-tête de la première trame, puis les trames sans leur en-tête.
        val h = first ?: throw IllegalStateException("pas encore de trame")
        val obj = ((h[2].toInt() shr 6) and 3) + 1
        val sf = (h[2].toInt() shr 2) and 0xF
        val ch = ((h[2].toInt() and 1) shl 2) or ((h[3].toInt() shr 6) and 3)
        val rates = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)
        val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rates.getOrElse(sf) { 44100 }, max(1, ch))
        f.setByteBuffer("csd-0", java.nio.ByteBuffer.wrap(byteArrayOf(((obj shl 3) or (sf shr 1)).toByte(), (((sf and 1) shl 7) or (ch shl 3)).toByte())))
        return MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply { configure(f, null, null, 0); start() }
    }

    /** Une trame AAC sans son en-tête ADTS (7 octets, 9 avec contrôle d'erreur) ; MP3 : telle quelle. */
    private fun payload(d: ByteArray): Pair<Int, Int> {
        if (streamType == 0x03 || d.size < 9 || (d[0].toInt() and 0xFF) != 0xFF || (d[1].toInt() and 0xF0) != 0xF0) return 0 to d.size
        val hl = if ((d[1].toInt() and 1) == 1) 7 else 9
        return hl to d.size - hl
    }

    /**
     * Décode le son au fil de l'eau. Un décodeur qui bute (trame abîmée après une coupure de la radio, changement de
     * format) est refait aussitôt : l'analyse ne doit jamais s'arrêter tant que l'ambiance tourne.
     */
    private fun loop() {
        val info = MediaCodec.BufferInfo()
        var failures = 0
        while (running) {
            // AAC : il faut une première trame pour connaître le format.
            if (streamType != 0x03 && pending == null) {
                val first = input.take()
                if (!running || first.second < 0) break
                pending = first
            }
            val c = runCatching { open(pending?.first) }.getOrElse { Log.i(TAG, "décodeur indisponible : ${it.message}"); Thread.sleep(1000); continue }
            codec = c
            // Trames données au décodeur depuis sa dernière sortie : trop, il est muet (bloqué sans erreur) → refait.
            var silent = 0
            try {
                while (running) {
                    val (data, pts) = pending?.also { pending = null } ?: input.take()
                    if (!running || pts < 0) break
                    if (resetAsked) { resetAsked = false; pending = data to pts; break }
                    if (++silent > 80) {
                        AmbLog.add("analyse du son muette : décodeur refait")
                        pending = data to pts
                        break
                    }
                    val inIdx = c.dequeueInputBuffer(20_000)
                    if (inIdx >= 0) {
                        val buf = c.getInputBuffer(inIdx)!!
                        buf.clear()
                        val (off, len) = payload(data)
                        val n = min(len, buf.remaining())
                        buf.put(data, off, n)
                        // L'heure du flux (90 kHz) passe dans le décodeur sous forme de µs.
                        c.queueInputBuffer(inIdx, 0, n, pts * 100 / 9, 0)
                    }
                    while (true) {
                        val out = c.dequeueOutputBuffer(info, 0)
                        if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                            val of = c.outputFormat
                            rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            continue
                        }
                        if (out < 0) break
                        val ob = c.getOutputBuffer(out)!!
                        ob.position(info.offset); ob.limit(info.offset + info.size)
                        val pcm = ob.asShortBuffer()
                        val samples = pcm.remaining() / max(1, channels)
                        for (i in 0 until samples) {
                            var s = 0f
                            for (ch in 0 until channels) s += pcm.get(i * channels + ch)
                            ring[ringPos] = s / (channels * 32768f)
                            ringPos = (ringPos + 1) % N
                        }
                        c.releaseOutputBuffer(out, false)
                        analyse(info.presentationTimeUs * 9 / 100)
                        failures = 0; silent = 0
                    }
                }
            } catch (e: Exception) {
                if (running) Log.i(TAG, "décodeur refait après : ${e.message}")
                failures++
                if (failures > 3) Thread.sleep(500L * min(failures, 10))
            } finally {
                runCatching { c.stop() }; runCatching { c.release() }
                codec = null
            }
        }
    }

    /** Spectre et forme d'onde des [N] derniers échantillons, rangés à l'instant [pts]. */
    private fun analyse(pts: Long) {
        var sum = 0f
        for (i in 0 until N) {
            val v = ring[(ringPos + i) % N]
            re[i] = v * hann[i]; im[i] = 0f
            sum += v * v
        }
        val level = sqrt(sum / N)
        fft(re, im)
        val bands = FloatArray(BANDS)
        val lo = ln(40.0); val hi = ln(min(16000.0, rate / 2.0))
        for (b in 0 until BANDS) {
            val f0 = kotlin.math.exp(lo + (hi - lo) * b / BANDS)
            val f1 = kotlin.math.exp(lo + (hi - lo) * (b + 1) / BANDS)
            val i0 = max(1, (f0 * N / rate).toInt()); val i1 = max(i0 + 1, (f1 * N / rate).toInt())
            var m = 0f
            for (i in i0 until min(i1, N / 2)) m = max(m, sqrt(re[i] * re[i] + im[i] * im[i]))
            // Un peu plus de poids aux aigus (naturellement plus faibles), puis échelle « oreille » (racine).
            bands[b] = sqrt(m * (1f + 1.5f * b / BANDS))
        }
        val top = bands.max()
        peak = max(top, peak * 0.995f).coerceAtLeast(0.05f)
        for (b in 0 until BANDS) bands[b] = (bands[b] / peak).coerceIn(0f, 1f)
        // Forme d'onde : les WAVE derniers points, sous-échantillonnés.
        // Forme d'onde : les 512 derniers échantillons (un point sur deux), recentrés (sans la dérive des basses).
        val raw = FloatArray(WAVE) { ring[(ringPos + N - WAVE * 2 + it * 2) % N] }
        val mean = raw.average().toFloat()
        // Gain automatique : l'onde occupe environ 80 % de la hauteur, sans être écrêtée, quel que soit le volume.
        var amp = 0f; for (v in raw) amp = max(amp, kotlin.math.abs(v - mean))
        waveAmp = max(amp, waveAmp * 0.97f).coerceAtLeast(0.02f)
        val wave = FloatArray(WAVE) { ((raw[it] - mean) * 0.8f / waveAmp).coerceIn(-1f, 1f) }
        val f = Frame(pts, bands, wave, (level * 4f).coerceIn(0f, 1f))
        synchronized(lock) {
            // Son recalé en arrière (radio reconnectée) : les anciennes mesures ne sont plus dans l'ordre.
            if (frames.isNotEmpty() && frames.last().pts > pts) frames.clear()
            frames.addLast(f)
            while (frames.size > 400) frames.removeFirst() // ~10 s
        }
    }

    /** FFT radix 2, en place. */
    private fun fft(x: FloatArray, y: FloatArray) {
        val n = x.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { val t = x[i]; x[i] = x[j]; x[j] = t; val u = y[i]; y[i] = y[j]; y[j] = u }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang).toFloat(); val wi = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var cr = 1f; var ci = 0f
                for (k in 0 until len / 2) {
                    val a = i + k; val b = a + len / 2
                    val tr = x[b] * cr - y[b] * ci; val ti = x[b] * ci + y[b] * cr
                    x[b] = x[a] - tr; y[b] = y[a] - ti
                    x[a] += tr; y[a] += ti
                    val nr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = nr
                }
                i += len
            }
            len = len shl 1
        }
    }
}
