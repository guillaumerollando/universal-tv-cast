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
import kotlin.math.pow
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
        TUNNEL(R.string.viz_tunnel, R.string.viz_tunnel_desc),
        RINGS(R.string.viz_rings, R.string.viz_rings_desc), MANDALA(R.string.viz_mandala, R.string.viz_mandala_desc),
        FRACTAL(R.string.viz_fractal, R.string.viz_fractal_desc),
        HILLS(R.string.viz_hills, R.string.viz_hills_desc),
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
    /** Le battement, adouci (monte vite mais pas d'un coup, redescend lentement) : pour ce qui ne doit pas sursauter. */
    private var pulse = 0f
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
        pulse += (kick - pulse) * (if (kick > pulse) 0.3f else 0.08f)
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
        val st = if (style == Style.AUTO) Style.entries[(((System.currentTimeMillis() - start) / max(10_000L, autoMs)) % (Style.entries.size - 1)).toInt()] else style
        background(c, second)
        when (st) {
            Style.BARS -> bars(c, second)
            Style.CIRCLE -> circle(c, second)
            Style.WAVE -> wave(c, f?.wave, second)
            Style.HILLS -> hills(c, second)
            Style.STARS -> starfield(c, second)
            Style.RINGS -> rings(c, second)
            Style.TUNNEL -> tunnel(c)
            Style.MANDALA -> mandala(c)
            Style.FRACTAL -> fractal(c)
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
        // Cœur : il respire avec les basses et gonfle doucement sur les battements (plus de sursaut).
        val r = 150f + bass * 70f + pulse * 45f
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

    /**
     * 8. Tunnel : on file dans un tunnel qui prend des virages, dont les parois sont des points lumineux qui défilent
     * (comme les néons d'un tunnel routier). Chaque colonne de lumières suit une partie du spectre ; la vitesse suit
     * les basses ; brouillard au loin. Pas de lignes fines ni contrastées (elles fatiguent les yeux). Vif mais doux.
     */
    private var tunnelS = 0f
    /** Trajet du tunnel (en rayons du tunnel) : des virages lents et amples. */
    private fun tunnelX(s: Float) = sin(s * 0.16f) * 1.5f + sin(s * 0.07f) * 0.9f
    private fun tunnelY(s: Float) = cos(s * 0.12f) * 0.8f + sin(s * 0.05f) * 0.5f
    private fun tunnel(c: Canvas) {
        softSpectrum()
        val sc = W / 1280f
        tunnelS += 0.06f + bass * 0.14f + pulse * 0.05f
        val s0 = tunnelS
        val x0 = tunnelX(s0); val y0 = tunnelY(s0)
        val f = 620f * sc
        val step = 0.5f
        val first = kotlin.math.ceil(s0 / step) * step
        val cols = 16
        val spin = s0 * 0.08f
        val margin = 60f * sc
        p.style = Paint.Style.FILL
        // Du plus lointain au plus proche.
        for (k in 29 downTo 0) {
            val sw = first + k * step
            val d = sw - s0 + 0.3f
            val fog = (1f - d / 15f).coerceAtLeast(0f).toDouble().pow(1.4).toFloat()
            if (fog < 0.02f) continue
            val x = W / 2 + (tunnelX(sw) - x0) * f / d
            val y = H * 0.47f + (tunnelY(sw) - y0) * f / d
            val r = f / d
            for (j in 0 until cols) {
                val th = j * 2 * PI.toFloat() / cols + spin
                val u = kotlin.math.abs(j.toFloat() / cols * 2 - 1)
                val band = softAt(u * 0.85f * (n - 1))
                val rr = r * (1f - band * 0.12f)
                val px = x + cos(th) * rr; val py = y + sin(th) * rr
                if (px < -margin || px > W + margin || py < -margin || py > H + margin) continue
                val sz = max(1.5f, 9f / d * (0.6f + band)) * sc
                val col = pal(u * 0.8f)
                val al = fog * (0.35f + band * 0.65f)
                p.color = alpha(col, (al * 45).toInt()); c.drawCircle(px, py, sz * 2.2f, p)
                p.color = alpha(col, (al * 200).toInt()); c.drawCircle(px, py, sz, p)
            }
        }
    }

    /**
     * 9. Mandala : une rosace à huit branches dont chaque pétale suit une partie du spectre. Elle respire et ondule
     * comme une fleur dans l'eau : les couches tournent chacune à leur rythme, se tordent doucement, les pétales
     * se balancent et la symétrie se déforme un peu, même quand la musique est calme. Entre deux : vivant mais posé.
     */
    private var mandalaTurn = 0f
    /** Spectre adouci entre bandes voisines : des formes souples, pas hérissées par les aigus. */
    private val soft = FloatArray(n)
    private fun softSpectrum() {
        for (i in 0 until n) {
            var sum = 0f; var w = 0f
            for (j in -3..3) { val k = i + j; if (k in 0 until n) { val q = 4f - kotlin.math.abs(j); sum += smooth[k] * q; w += q } }
            soft[i] = sum / w
        }
    }
    /** Valeur du spectre adouci à la position [pos] (0..n-1), interpolée entre deux bandes. */
    private fun softAt(pos: Float): Float {
        val q = pos.coerceIn(0f, n - 1f); val i0 = q.toInt().coerceAtMost(n - 2); val fr = q - i0
        return soft[i0] * (1 - fr) + soft[i0 + 1] * fr
    }
    private fun mandala(c: Canvas) {
        val t = (System.currentTimeMillis() - start) / 1000f
        softSpectrum()
        val cx = W / 2 + sin(t * 0.21f) * 18f; val cy = H * 0.46f + cos(t * 0.17f) * 12f
        val sym = 8
        val layers = 5
        mandalaTurn += (1f / 25f) * (0.05f + bass * 0.12f)
        val breath = 1f + sin(t * 0.6f) * 0.04f + pulse * 0.06f
        for (l in layers - 1 downTo 0) {
            val base = (70f + l * 62f) * breath
            // Chaque couche tourne à sa vitesse et dans son sens, et se tord (les pétales s'enroulent un peu).
            val spin = mandalaTurn * (if (l % 2 == 0) 1f else -0.8f) * (1f + l * 0.15f) + sin(t * 0.25f + l) * 0.12f
            val twist = sin(t * 0.33f + l * 0.9f) * 0.22f
            path.reset()
            val steps = 240
            for (i in 0..steps) {
                val th = i * 2 * PI.toFloat() / steps
                // Position dans une branche (0..1, symétrique) → une bande du spectre.
                val u = ((th * sym / (2 * PI.toFloat())) % 1f).let { if (it > 0.5f) 1f - it else it } * 2f
                // Bande interpolée (pétales arrondis, pas hérissés).
                val pos = ((u * 0.8f + l * 0.05f) * (n - 1)).coerceIn(0f, n - 1f)
                val i0 = pos.toInt().coerceAtMost(n - 2); val fr = pos - i0
                val band = soft[i0] * (1 - fr) + soft[i0 + 1] * fr
                // Pétales qui se balancent, plus une houle lente qui casse la symétrie parfaite.
                val sway = sin(th * sym + t * (0.7f + l * 0.15f) + l) * (8f + band * 14f)
                val ripple = sin(th * sym * 2 - t * 1.1f + l * 1.7f) * (3f + band * 6f)
                val swell = sin(th * 3 + t * 0.4f + l * 2.1f) * (6f + l * 3f)
                val rr = base * (1f + band * (0.5f + l * 0.05f)) + sway + ripple + swell
                val a = th + spin + twist * (rr / 300f)
                val x = cx + cos(a) * rr; val y = cy + sin(a) * rr
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            val col = pal(l / (layers - 1f) + sin(t * 0.2f + l) * 0.1f)
            p.style = Paint.Style.FILL
            p.color = alpha(col, 30 + (bass * 30).toInt())
            c.drawPath(path, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 3f + bass * 3f
            p.color = alpha(mix(col, Color.WHITE, 0.25f), 200)
            c.drawPath(path, p)
        }
        p.style = Paint.Style.FILL
        glow(c, cx, cy, 36f + pulse * 26f + sin(t * 0.8f) * 6f, alpha(Color.WHITE, (80 + bass * 110).toInt()))
    }

    /**
     * 10. Fractale : une plongée sans fin dans l'ensemble de Mandelbrot, vers des coins riches en détails (vallée des
     * hippocampes, de l'éléphant…), plus vite sur les basses ; au bout de chaque plongée, fondu vers la suivante.
     *
     * Le calcul est lourd : il tourne sur des fils à part, en petit (192 à 320 px de large selon la vitesse du
     * téléphone), puis l'image est agrandie (rendu doux). Entre deux calculs, la dernière image est zoomée et tournée
     * à l'instant présent : la plongée reste fluide même si le téléphone ne calcule que dix images par seconde.
     */
    private class FracFrame(val bmp: android.graphics.Bitmap, val depth: Double, val rot: Double, val target: Int)
    @Volatile private var fracFront: FracFrame? = null
    private var fracOld: FracFrame? = null
    private var fracOldDepth = 0.0
    private var fracOldAlpha = 0f
    @Volatile private var fracDepth = 0.0
    @Volatile private var fracRot = 0.0
    @Volatile private var fracTarget = 0
    @Volatile private var fracHue = 0f
    @Volatile private var fracUsed = 0L
    private var fracWorker: Thread? = null
    private val fracPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val fracRect = android.graphics.RectF()

    private fun fractal(c: Canvas) {
        // Android 13 et plus : calcul par la carte graphique, en pleine définition (net, et léger pour le processeur).
        if (android.os.Build.VERSION.SDK_INT >= 33 && c.isHardwareAccelerated && gpuFailed.not()) {
            if (runCatching { fractalGpu(c) }.onFailure { gpuFailed = true; android.util.Log.i("TvCastViz", "fractale GPU impossible : ${it.message}") }.isSuccess) return
        }
        fracUsed = System.currentTimeMillis()
        fracHue = hueNow
        val speed = (0.2 + bass * 0.4 + pulse * 0.12) / 25.0
        fracDepth += speed
        fracRot += 0.04 / 25.0
        if (fracDepth >= FRAC_TARGETS[fracTarget][2]) {
            // Bout de la plongée : la suivante commence, la dernière image s'efface par-dessus.
            fracFront?.let { fracOld = it; fracOldDepth = fracDepth; fracOldAlpha = 1f }
            fracTarget = (fracTarget + 1) % FRAC_TARGETS.size
            fracDepth = 0.0
        }
        if (fracWorker?.isAlive != true) startFracWorker()
        val front = fracFront
        val ready = front != null && front.target == fracTarget
        if (ready) drawFrac(c, front!!, fracDepth, 255)
        fracOld?.let { o ->
            fracOldDepth += speed
            drawFrac(c, o, fracOldDepth, (fracOldAlpha * 255).toInt())
            if (ready) fracOldAlpha -= 1f / 40f
            if (fracOldAlpha <= 0f) fracOld = null
        }
    }

    // ---- Version carte graphique (AGSL) : chaque point de l'écran est calculé par la carte, à chaque image.
    private var gpuFailed = false

    /** Une plongée en cours (carte graphique) : son coin, sa profondeur, et son propre calcul. */
    private class Dive(val target: Int, var depth: Double, val shader: Any, val paint: Paint = Paint())
    private val dives = ArrayList<Dive>(2)
    private var nextTarget = 0

    /**
     * Un voyage sans fin : le zoom avance toujours (plus vite sur les basses). Quand une plongée approche de la limite
     * de précision, la suivante, déjà en train de zoomer dans un autre coin riche, apparaît par-dessus en fondu
     * enchaîné : le mouvement ne s'arrête jamais, seul le paysage se transforme. Environ une minute par coin.
     */
    @androidx.annotation.RequiresApi(33)
    private fun fractalGpu(c: Canvas) {
        fun newDive(): Dive {
            val t = nextTarget; nextTarget = (nextTarget + 1) % FRAC_TARGETS.size
            return Dive(t, GPU_START_DEPTH, android.graphics.RuntimeShader(MANDEL_AGSL))
        }
        if (dives.isEmpty()) dives += newDive()
        val step = (0.07 + bass * 0.16 + pulse * 0.05) / 25.0
        fracRot += 0.025 / 25.0
        for (d in dives) d.depth += step
        val first = dives[0]
        if (dives.size == 1 && first.depth >= GPU_MAX_DEPTH - GPU_FADE_DEPTH) dives += newDive()
        if (first.depth >= GPU_MAX_DEPTH && dives.size > 1) dives.removeAt(0)
        val hue = ((hueNow % 360f) + 360f) % 360f
        for ((n, d) in dives.withIndex()) {
            val a = if (n == 0) 1f else ((dives[0].depth - (GPU_MAX_DEPTH - GPU_FADE_DEPTH)) / GPU_FADE_DEPTH).toFloat().coerceIn(0f, 1f)
            // Fondu adouci (lent au début et à la fin).
            val e = a * a * (3 - 2 * a)
            val sh = d.shader as android.graphics.RuntimeShader
            val tg = FRAC_TARGETS[d.target]
            val depth = kotlin.math.min(d.depth, GPU_MAX_DEPTH + 0.2)
            sh.setFloatUniform("res", W, H)
            sh.setFloatUniform("center", tg[0].toFloat(), tg[1].toFloat())
            sh.setFloatUniform("scale", (1.6 * kotlin.math.exp(-depth)).toFloat())
            // Chaque plongée tourne un peu différemment (elles ne se superposent pas à l'identique pendant le fondu).
            val r = fracRot + d.target * 0.9
            sh.setFloatUniform("rot", kotlin.math.cos(r).toFloat(), kotlin.math.sin(r).toFloat())
            sh.setFloatUniform("maxIt", (80 + 38 * depth).toFloat().coerceAtMost(900f))
            sh.setFloatUniform("hue", hue)
            sh.setFloatUniform("glow", (0.6f + bass * 0.4f + pulse * 0.3f).coerceAtMost(1.2f))
            d.paint.shader = sh
            d.paint.alpha = (e * 255).toInt()
            if (d.paint.alpha > 0) c.drawRect(0f, 0f, W, H, d.paint)
        }
    }

    /** La dernière image calculée, zoomée et tournée pour l'instant présent ([depth]). */
    private fun drawFrac(c: Canvas, f: FracFrame, depth: Double, a: Int) {
        val k = kotlin.math.exp(depth - f.depth).toFloat().coerceIn(1f, 6f)
        val dr = ((fracRot - f.rot) * 180.0 / PI).toFloat()
        val s = H / f.bmp.height
        c.save()
        c.translate(W / 2, H / 2)
        c.rotate(-dr)
        c.scale(k, k)
        fracRect.set(-f.bmp.width * s / 2, -H / 2, f.bmp.width * s / 2, H / 2)
        fracPaint.alpha = a.coerceIn(0, 255)
        c.drawBitmap(f.bmp, null, fracRect, fracPaint)
        c.restore()
    }

    private fun startFracWorker() {
        fracWorker = Thread({
            val threads = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, 6)
            val pool = java.util.concurrent.Executors.newFixedThreadPool(threads)
            var level = 1
            var frames = 0
            try {
                // S'arrête tout seul deux secondes après la dernière image dessinée (autre visualiseur, ambiance finie).
                while (System.currentTimeMillis() - fracUsed < 2000) {
                    val w = FRAC_SIZES[level * 2]; val h = FRAC_SIZES[level * 2 + 1]
                    val d = fracDepth; val rot = fracRot; val tg = fracTarget
                    val t0 = System.nanoTime()
                    val px = IntArray(w * h)
                    mandel(px, w, h, FRAC_TARGETS[tg], d, rot, fracHue, pool, threads)
                    // Agrandie ×4 ici, en lissant (l'agrandissement final de la télé, lui, peut se faire sans lissage).
                    val small = android.graphics.Bitmap.createBitmap(px, w, h, android.graphics.Bitmap.Config.ARGB_8888)
                    fracFront = FracFrame(android.graphics.Bitmap.createScaledBitmap(small, w * 4, h * 4, true), d, rot, tg)
                    small.recycle()
                    val ms = (System.nanoTime() - t0) / 1_000_000
                    if (++frames % 150 == 0) android.util.Log.i("TvCastViz", "fractale : ${w}×$h en $ms ms, profondeur ${"%.1f".format(d)}")
                    // Taille du calcul selon le téléphone : plus fin s'il suit, plus grossier s'il peine (le zoom entre deux calculs
                    // garde la plongée fluide même à dix calculs par seconde : on privilégie la finesse).
                    if (ms > 110 && level > 0) level-- else if (ms < 45 && level < 2) level++
                    if (ms < 40) Thread.sleep(40 - ms)
                }
            } catch (e: Exception) {
                android.util.Log.i("TvCastViz", "fractale : ${e.message}")
            } finally { pool.shutdownNow() }
        }, "viz-fractal").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1; start() }
    }

    private fun mandel(px: IntArray, w: Int, h: Int, tg: DoubleArray, depth: Double, rot: Double, hue: Float,
                       pool: java.util.concurrent.ExecutorService, parts: Int) {
        val scale = 1.6 * kotlin.math.exp(-depth)
        val maxIt = (80 + 38 * depth).toInt()
        val cs = kotlin.math.cos(rot); val sn = kotlin.math.sin(rot)
        val cx = tg[0]; val cy = tg[1]
        // Palette douce (pas de fourmillement) qui suit la couleur vivante du moment.
        val lut = IntArray(64) { k ->
            val f = k / 64f
            Color.HSVToColor(floatArrayOf(((hue + f * 160f) % 360f + 360f) % 360f, 0.62f, 0.3f + 0.6f * (0.5f - 0.5f * cos(f * PI.toFloat() * 2))))
        }
        val inside = 0xFF06080E.toInt()
        val ln2 = kotlin.math.ln(2.0)
        val half = h / 2.0
        val eps = scale / half * 1e-3
        pool.invokeAll((0 until parts).map { b ->
            java.util.concurrent.Callable {
                for (y in b * h / parts until (b + 1) * h / parts) {
                    val yy = (y - half) / half * scale
                    var o = y * w
                    for (x in 0 until w) {
                        val xx = (x - w / 2.0) / half * scale
                        val cr = cx + xx * cs - yy * sn; val ci = cy + xx * sn + yy * cs
                        var zr = 0.0; var zi = 0.0; var zr2 = 0.0; var zi2 = 0.0; var k = 0
                        // Points de l'intérieur : la suite finit par boucler ; on le repère (méthode de Brent) au lieu
                        // de calculer jusqu'au bout (c'est là que part l'essentiel du temps).
                        var sr = 0.0; var si = 0.0; var lap = 8; var step = 0
                        while (k < maxIt && zr2 + zi2 < 256.0) {
                            zi = 2 * zr * zi + ci; zr = zr2 - zi2 + cr; zr2 = zr * zr; zi2 = zi * zi; k++
                            if (kotlin.math.abs(zr - sr) < eps && kotlin.math.abs(zi - si) < eps) { k = maxIt; break }
                            if (++step == lap) { step = 0; lap *= 2; sr = zr; si = zi }
                        }
                        px[o++] = if (k >= maxIt) inside else {
                            val mu = k + 1 - kotlin.math.ln(kotlin.math.ln(kotlin.math.sqrt(zr2 + zi2))) / ln2
                            lut[((mu * 0.8).toInt() % 64 + 64) % 64]
                        }
                    }
                }
            }
        })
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

    private companion object {
        /** Points de plongée (x, y, profondeur maximale) : des coins qui restent riches en détails jusqu'au bout. */
        val FRAC_TARGETS = arrayOf(
            doubleArrayOf(-0.743643887037158704752191506114774, 0.131825904205311970493132056385139, 13.5), // hippocampes
            doubleArrayOf(0.281717921930775, 0.5771052841488505, 14.0), // éléphants
            doubleArrayOf(-1.25066, 0.02012, 13.0), // antenne
            doubleArrayOf(-1.768778833, -0.001738996, 14.0), // pointe
            doubleArrayOf(-0.7746806106269039, -0.1374168856037867, 14.0), // spirales
        )
        const val GPU_MAX_DEPTH = 9.0
        /** Une plongée commence déjà dans les détails (pas sur la vue d'ensemble). */
        const val GPU_START_DEPTH = 2.5
        /** Durée du fondu enchaîné, en profondeur (≈ 5 à 8 s). */
        const val GPU_FADE_DEPTH = 0.7
        /** Mandelbrot sur la carte graphique : mêmes couleurs que le calcul sur le processeur. */
        const val MANDEL_AGSL = """
            uniform float2 res;
            uniform float2 center;
            uniform float scale;
            uniform float2 rot;
            uniform float maxIt;
            uniform float hue;
            uniform float glow;
            half3 hsv(float h, float s, float v) {
                float3 p = abs(fract(float3(h) + float3(1.0, 2.0 / 3.0, 1.0 / 3.0)) * 6.0 - 3.0);
                return half3(v * mix(float3(1.0), clamp(p - 1.0, 0.0, 1.0), s));
            }
            half4 main(float2 fc) {
                float2 p = (fc - res * 0.5) / (res.y * 0.5) * scale;
                float2 c = center + float2(p.x * rot.x - p.y * rot.y, p.x * rot.y + p.y * rot.x);
                float2 z = float2(0.0);
                float k = 0.0;
                float r2 = 0.0;
                for (int i = 0; i < 900; i++) {
                    if (k >= maxIt) { break; }
                    z = float2(z.x * z.x - z.y * z.y, 2.0 * z.x * z.y) + c;
                    k += 1.0;
                    r2 = dot(z, z);
                    if (r2 > 256.0) { break; }
                }
                // Intérieur : pas un aplat noir, mais un fond sombre et velouté aux couleurs du moment.
                if (r2 <= 256.0) {
                    float t = clamp(length(z) * 0.5, 0.0, 1.0);
                    return half4(hsv(fract(hue / 360.0 + 0.55 + t * 0.15), 0.55, (0.07 + 0.13 * t) * glow), 1.0);
                }
                float mu = k + 1.0 - log(log(sqrt(r2))) / log(2.0);
                float f = fract(mu * 0.8 / 64.0);
                half3 col = hsv(fract(hue / 360.0 + f * 160.0 / 360.0), 0.62, 0.3 + 0.6 * (0.5 - 0.5 * cos(f * 6.2831853)));
                return half4(col, 1.0);
            }
        """
        /** Tailles de calcul (largeur, hauteur) : grossière, normale, fine. */
        val FRAC_SIZES = intArrayOf(192, 108, 256, 144, 320, 180)
    }
}
