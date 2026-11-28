package com.rollandostudio.universaltvcast.cast

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.annotation.StringRes
import com.rollandostudio.universaltvcast.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Visualiseurs de musique de l'ambiance (pack soutien), dessinés à chaque image du flux envoyé à la télé, à partir du
 * [Spectrum] du son. Couleurs : une palette vivante qui part de la couleur de l'appli, dérive avec le temps, saute
 * un peu à chaque battement et penche vers le chaud ou le froid selon le son ; sur fond sombre.
 */
class Visualizer(private val spectrum: Spectrum) {
    /** Du plus réactif (qui bat au rythme) au plus calme (une ambiance lumineuse qui respire avec la musique). */
    enum class Style(@param:StringRes val label: Int, @param:StringRes val desc: Int) {
        BARS(R.string.viz_bars, R.string.viz_bars_desc), CIRCLE(R.string.viz_circle, R.string.viz_circle_desc),
        WAVE(R.string.viz_wave, R.string.viz_wave_desc), STARS(R.string.viz_stars, R.string.viz_stars_desc),
        RINGS(R.string.viz_rings, R.string.viz_rings_desc), HILLS(R.string.viz_hills, R.string.viz_hills_desc),
        LIGHTS(R.string.viz_lights, R.string.viz_lights_desc),
        /** Change de style à chaque « photo » (durée choisie). */
        AUTO(R.string.viz_auto, R.string.viz_auto_desc),
    }

    @Volatile var style = Style.BARS
    @Volatile var accent: Int = 0xFF16A3B8.toInt()
    @Volatile var autoMs = 60_000L

    private val W = SlideStream.W.toFloat()
    private val H = SlideStream.H.toFloat()
    private val n = Spectrum.BANDS
    /** Valeurs lissées (montée rapide, descente douce) et crêtes qui retombent lentement. */
    private val smooth = FloatArray(n)
    private val peaks = FloatArray(n)
    private var bass = 0f
    private var level = 0f
    private var phase = 0f
    private val start = System.currentTimeMillis()
    private var bassAvg = 0f
    /** 0..1 : un battement vient de tomber (retombe vite). */
    private var kick = 0f
    private var hue = 0f
    private var hueReady = false
    private var hueNow = hue
    private var colA = accent
    private var colB = accent

    /** Couleur de la palette du moment : [t] de 0 (teinte principale) à 1 (140° plus loin), vive et lumineuse. */
    private fun pal(t: Float): Int = Color.HSVToColor(floatArrayOf(((hueNow + t * 140f) % 360f + 360f) % 360f, 0.72f, 1f))

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowP = Paint(Paint.ANTI_ALIAS_FLAG)
    /** Halo lumineux (dégradé radial : le canevas matériel de l'encodeur ignore les flous). */
    private fun glow(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
        glowP.shader = RadialGradient(x, y, r * 1.6f, intArrayOf(color, alpha(color, ((color ushr 24) * 0.4f).toInt()), 0), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r * 1.6f, glowP)
    }
    private val path = Path()
    private val path2 = Path()
    private val stars = Array(420) { floatArrayOf(rnd(-1f, 1f), rnd(-1f, 1f), rnd(0.05f, 1f)) }
    private fun rnd(a: Float, b: Float) = a + (b - a) * Math.random().toFloat()

    /** Dessine l'image de l'instant [pts] (horloge du flux) ; [now] : l'heure, pour les mouvements. */
    fun draw(c: Canvas, pts: Long) {
        val f = spectrum.at(pts)
        val dt = 1f / 25f
        for (i in 0 until n) {
            val v = f?.bands?.get(i) ?: 0f
            smooth[i] = if (v > smooth[i]) smooth[i] + (v - smooth[i]) * 0.6f else smooth[i] - (smooth[i] - v) * 0.18f
            peaks[i] = max(smooth[i], peaks[i] - 0.012f)
        }
        val b = (smooth[0] + smooth[1] + smooth[2] + smooth[3] + smooth[4]) / 5f
        bass = if (b > bass) bass + (b - bass) * 0.5f else bass - (bass - b) * 0.12f
        level = level + ((f?.level ?: 0f) - level) * 0.2f
        phase += dt * (0.4f + bass * 2.5f)
        // Battement (« kick ») : les basses passent nettement au-dessus de leur moyenne récente.
        val raw = (0 until 5).sumOf { (f?.bands?.get(it) ?: 0f).toDouble() }.toFloat() / 5f
        bassAvg += (raw - bassAvg) * 0.04f
        kick = max(kick * 0.86f, ((raw - bassAvg * 1.18f) * 4f).coerceIn(0f, 1f))
        // Couleurs vivantes : la teinte de départ (celle de l'appli) dérive doucement, saute un peu à chaque battement,
        // et penche vers le chaud (basses) ou le froid (aigus) selon où se trouve l'énergie du son.
        var num = 0f; var den = 0f
        for (i in 0 until n) { num += smooth[i] * i; den += smooth[i] }
        val centroid = if (den > 0.01f) num / den / n else 0.5f
        if (!hueReady) { val h = FloatArray(3); Color.colorToHSV(accent, h); hue = h[0]; hueReady = true }
        hue = (hue + dt * 4f + kick * 1.2f) % 360f // ~4°/s, et ~8° de plus à chaque battement
        hueNow = hue + (centroid - 0.4f) * 120f
        colA = pal(0f); colB = pal(1f)
        val second = colB
        val st = if (style == Style.AUTO) Style.entries[(((System.currentTimeMillis() - start) / max(10_000L, autoMs)) % 7).toInt()] else style
        background(c, second)
        when (st) {
            Style.BARS -> bars(c, second)
            Style.CIRCLE -> circle(c, second)
            Style.WAVE -> wave(c, f?.wave, second)
            Style.HILLS -> hills(c, second)
            Style.STARS -> starfield(c, second)
            Style.RINGS -> rings(c, second)
            Style.LIGHTS, Style.AUTO -> lights(c, second)
        }
    }

    /** Fond : noir bleuté, avec une lueur de la couleur de l'appli qui respire avec les basses. */
    private fun background(c: Canvas, second: Int) {
        c.drawColor(0xFF07080C.toInt())
        p.shader = RadialGradient(W / 2, H * 0.55f, W * (0.55f + bass * 0.25f),
            intArrayOf(alpha(colA, (40 + 70 * bass).toInt()), alpha(second, 18), 0), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W, H, p)
        p.shader = null
    }

    /** 1. Barres : le spectre en colonnes arrondies, dégradé colA → complémentaire, reflet au sol, crêtes. */
    private fun bars(c: Canvas, second: Int) {
        val floor = H * 0.64f
        val gap = 10f
        val bw = (W - 240f - gap * (n - 1)) / n
        p.shader = LinearGradient(0f, floor - H * 0.55f, 0f, floor, second, colA, Shader.TileMode.CLAMP)
        for (i in 0 until n) {
            val x = 120f + i * (bw + gap)
            val h = 8f + smooth[i] * H * 0.55f
            c.drawRoundRect(x, floor - h, x + bw, floor, bw / 2, bw / 2, p)
        }
        p.shader = LinearGradient(0f, floor, 0f, floor + H * 0.2f, alpha(colA, 90), 0, Shader.TileMode.CLAMP)
        for (i in 0 until n) {
            val x = 120f + i * (bw + gap)
            val h = (8f + smooth[i] * H * 0.55f) * 0.35f
            c.drawRoundRect(x, floor + 6f, x + bw, floor + 6f + h, bw / 2, bw / 2, p)
        }
        p.shader = null
        p.color = Color.WHITE
        for (i in 0 until n) {
            val x = 120f + i * (bw + gap)
            c.drawRoundRect(x, floor - 8f - peaks[i] * H * 0.55f - 14f, x + bw, floor - 8f - peaks[i] * H * 0.55f - 6f, 4f, 4f, p)
        }
    }

    /** 2. Cercle : les bandes en rayons autour d'un disque qui bat avec les basses. */
    private fun circle(c: Canvas, second: Int) {
        val cx = W / 2; val cy = H * 0.46f
        val r = 140f + bass * 110f + kick * 90f
        glow(c, cx, cy, r, alpha(colA, 150))
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(cx, cy, r, intArrayOf(alpha(second, 220), alpha(colA, 230)), null, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r * 0.92f, p)
        p.shader = null
        p.strokeCap = Paint.Cap.ROUND
        val rays = n * 2
        for (k in 0 until rays) {
            val i = if (k < n) k else rays - 1 - k // symétrique
            val a = (k.toFloat() / rays) * 2 * PI.toFloat() - PI.toFloat() / 2 + phase * 0.25f
            val len = 16f + Math.pow(smooth[i].toDouble(), 0.8).toFloat() * 360f + kick * 50f
            p.strokeWidth = 13f
            p.color = pal(i.toFloat() / n)
            c.drawLine(cx + cos(a) * (r + 18f), cy + sin(a) * (r + 18f), cx + cos(a) * (r + 18f + len), cy + sin(a) * (r + 18f + len), p)
        }
    }

    /**
     * 3. Onde : des rubans lumineux qui ondulent (basses, médiums, aigus : un ruban chacun), effilés sur les bords.
     * Pas l'onde brute du son (elle change du tout au tout 25 fois par seconde) : une ondulation douce qui la suit.
     */
    private val waveAmp = FloatArray(6)
    private fun wave(c: Canvas, w: FloatArray?, second: Int) {
        val mid = H * 0.44f
        // Énergie de quatre parties du spectre, lissée encore (le ruban ne doit pas trembler).
        val R = waveAmp.size
        for (k in 0 until R) {
            val i0 = k * n / R; val i1 = (k + 1) * n / R
            var v = 0f; for (i in i0 until i1) v += smooth[i]; v /= (i1 - i0)
            waveAmp[k] += (v - waveAmp[k]) * (if (v > waveAmp[k]) 0.45f else 0.12f)
        }
        val t = (System.currentTimeMillis() - start) / 1000f
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        val steps = 160
        for (k in R - 1 downTo 0) {
            val freq = 1.2f + k * 0.7f
            val speed = 0.7f + k * 0.45f
            val amp = H * (0.03f + kotlin.math.sqrt(waveAmp[k]) * (0.40f - k * 0.035f) + kick * 0.05f)
            val col = pal(k / (R - 1f))
            for (layer in 1 downTo 0) {
                path.reset()
                for (i in 0..steps) {
                    val u = i.toFloat() / steps
                    val x = W * 0.04f + W * 0.92f * u
                    // Enveloppe : nulle aux bords, pleine au milieu (forme de fuseau).
                    val env = sin(PI.toFloat() * u)
                    val y = mid + env * env * amp * sin(u * freq * 2 * PI.toFloat() + t * speed + phase * 0.6f + k)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                p.strokeWidth = if (layer == 0) 4f + waveAmp[k] * 4f else 18f + waveAmp[k] * 20f
                p.color = if (layer == 0) alpha(mix(col, Color.WHITE, 0.35f), 235) else alpha(col, 70)
                c.drawPath(path, p)
            }
        }
        p.style = Paint.Style.FILL
    }

    /** 4. Collines : trois crêtes de spectre lissées, superposées, qui ondulent doucement. */
    private fun hills(c: Canvas, second: Int) {
        val layers = 3
        for (l in layers - 1 downTo 0) {
            path.reset()
            val base = H * (0.78f + l * 0.06f)
            path.moveTo(0f, H)
            path.lineTo(0f, base)
            val steps = n
            var px = 0f; var py = base
            for (i in 0..steps) {
                val x = W * i / steps
                val idx = min(n - 1, (i + l * 5) % n)
                val v = kotlin.math.sqrt(smooth[idx]) * (1f - l * 0.2f)
                val y = base - v * H * (0.45f - l * 0.06f) - sin(phase + i * 0.35f + l) * 18f
                val cx = (px + x) / 2
                path.quadTo(px, py, cx, (py + y) / 2)
                px = x; py = y
            }
            path.lineTo(W, py); path.lineTo(W, H); path.close()
            p.shader = LinearGradient(0f, base - H * 0.45f, 0f, H,
                alpha(mix(pal(l / 2f), Color.WHITE, 0.15f), 255 - l * 40), alpha(mix(colA, 0xFF07080C.toInt(), 0.85f), 255), Shader.TileMode.CLAMP)
            c.drawPath(path, p)
        }
        p.shader = null
    }

    /** 5. Étoiles : un voyage dans les étoiles, plus vite sur les basses ; les aigus les font scintiller. */
    private fun starfield(c: Canvas, second: Int) {
        val cx = W / 2; val cy = H / 2
        val speed = 0.004f + bass * 0.05f
        val treble = (smooth[n - 8] + smooth[n - 6] + smooth[n - 4]) / 3f
        p.strokeCap = Paint.Cap.ROUND
        for (s in stars) {
            val z0 = s[2]
            s[2] -= speed
            if (s[2] <= 0.02f) { s[0] = rnd(-1f, 1f); s[1] = rnd(-1f, 1f); s[2] = 1f; continue }
            val k = 0.5f / s[2]; val k0 = 0.5f / z0
            val x = cx + s[0] * W * k; val y = cy + s[1] * H * k
            val x0 = cx + s[0] * W * k0; val y0 = cy + s[1] * H * k0
            if (x < 0 || x > W || y < 0 || y > H) continue
            val bright = (0.25f + (1f - s[2]) * (0.9f + treble * 0.6f)).coerceIn(0f, 1f)
            p.strokeWidth = 2f + (1f - s[2]) * 6f
            p.color = alpha(mix(Color.WHITE, if (s[0] > 0) colA else second, 0.35f), (bright * 255).toInt())
            c.drawLine(x0, y0, x, y, p)
        }
        glow(c, cx, cy, 60f + bass * 90f, alpha(colA, (60 + bass * 120).toInt()))
    }

    /** 6. Anneaux : des cercles concentriques, chacun nourri par une partie du spectre, qui s'élargissent. */
    private fun rings(c: Canvas, second: Int) {
        val cx = W / 2; val cy = H / 2
        p.style = Paint.Style.STROKE
        val groups = 8
        for (g in 0 until groups) {
            var v = 0f
            for (i in g * n / groups until (g + 1) * n / groups) v += smooth[i]
            v /= (n / groups)
            val r = 50f + g * 60f + v * 130f + kick * (50f - g * 4f) + sin(phase * 1.3f + g) * 8f
            p.strokeWidth = 5f + v * 36f + kick * 6f
            p.color = alpha(pal(g / (groups - 1f)), (90 + v * 165).toInt())
            c.drawCircle(cx, cy, r, p)
        }
        p.style = Paint.Style.FILL
        glow(c, cx, cy, 40f + bass * 40f, alpha(Color.WHITE, (40 + bass * 160).toInt()))
    }

    /**
     * 7. Lumières : de grandes taches de lumière douces qui dérivent lentement, comme un éclairage d'ambiance ;
     * chacune s'allume avec une partie du spectre (basses, médiums, aigus). Le plus calme.
     */
    private val lightsPos = Array(6) { floatArrayOf(rnd(0.15f, 0.85f), rnd(0.2f, 0.8f), rnd(0f, 6.28f), rnd(0.05f, 0.12f)) }
    private fun lights(c: Canvas, second: Int) {
        val t = (System.currentTimeMillis() - start) / 1000f
        for ((k, l) in lightsPos.withIndex()) {
            // Partie du spectre propre à chaque lumière.
            val i0 = k * n / lightsPos.size; val i1 = (k + 1) * n / lightsPos.size
            var v = 0f; for (i in i0 until i1) v += smooth[i]; v /= (i1 - i0)
            val x = W * (l[0] + 0.12f * sin(t * l[3] + l[2]))
            val y = H * (l[1] + 0.10f * cos(t * l[3] * 1.3f + l[2]))
            val r = H * (0.28f + v * 0.25f)
            val col = pal(k / (lightsPos.size - 1f))
            glowP.shader = RadialGradient(x, y, r, intArrayOf(alpha(col, (50 + v * 150).toInt()), alpha(col, (20 + v * 50).toInt()), 0),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, glowP)
        }
    }

    private fun alpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(x: Int, s: Int) = (x shr s) and 0xFF
        fun m(s: Int) = (ch(a, s) * (1 - t) + ch(b, s) * t).toInt()
        return (0xFF shl 24) or (m(16) shl 16) or (m(8) shl 8) or m(0)
    }

    /** Couleur complémentaire (teinte décalée de 150°), un peu plus claire : elle répond à l'accent. */
    private fun complement(c: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[0] = (hsv[0] + 150f) % 360f
        hsv[1] = min(1f, hsv[1] * 0.9f); hsv[2] = min(1f, hsv[2] * 1.1f + 0.1f)
        return Color.HSVToColor(hsv)
    }
}
