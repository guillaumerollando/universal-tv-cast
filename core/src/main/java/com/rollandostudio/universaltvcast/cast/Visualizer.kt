package com.rollandostudio.universaltvcast.cast

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.annotation.StringRes
import com.rollandostudio.universaltvcast.core.R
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
class Visualizer(private val source: (Long) -> Spectrum.Frame?) {
    constructor(spectrum: Spectrum) : this(spectrum::at)

    /** Du plus réactif (qui bat au rythme) au plus calme (une ambiance lumineuse qui respire avec la musique). */
    enum class Style(@param:StringRes val label: Int, @param:StringRes val desc: Int) {
        BARS(R.string.viz_bars, R.string.viz_bars_desc), CIRCLE(R.string.viz_circle, R.string.viz_circle_desc),
        WAVE(R.string.viz_wave, R.string.viz_wave_desc), STARS(R.string.viz_stars, R.string.viz_stars_desc),
        TUNNEL(R.string.viz_tunnel, R.string.viz_tunnel_desc),
        RINGS(R.string.viz_rings, R.string.viz_rings_desc), MANDALA(R.string.viz_mandala, R.string.viz_mandala_desc),
        GROOVY(R.string.viz_groovy, R.string.viz_groovy_desc),
        HILLS(R.string.viz_hills, R.string.viz_hills_desc),
        LIGHTS(R.string.viz_lights, R.string.viz_lights_desc),
        // Scènes (voir VizScenes.kt et VizShaders.kt).
        SYNTHWAVE(R.string.viz_synthwave, R.string.viz_synthwave_desc), DISCO(R.string.viz_disco, R.string.viz_disco_desc),
        MEMPHIS(R.string.viz_memphis, R.string.viz_memphis_desc), JAPAN_SEA(R.string.viz_japan, R.string.viz_japan_desc),
        CUTOUTS(R.string.viz_cutouts, R.string.viz_cutouts_desc), STAINED_GLASS(R.string.viz_glass, R.string.viz_glass_desc),
        KALEIDO(R.string.viz_kaleido, R.string.viz_kaleido_desc), LAVA(R.string.viz_lava, R.string.viz_lava_desc),
        JELLYFISH(R.string.viz_jelly, R.string.viz_jelly_desc), MAGIC_FIRE(R.string.viz_magicfire, R.string.viz_magicfire_desc),
        NEBULA(R.string.viz_nebula, R.string.viz_nebula_desc),
        LIGHT_HEART(R.string.viz_heart, R.string.viz_heart_desc), LIGHT_DANCE(R.string.viz_dance, R.string.viz_dance_desc),
    }

    private val snd = Snd(Spectrum.BANDS)
    private val scenes = HashMap<Style, Scene?>()

    /**
     * Les visualiseurs choisis : un seul reste affiché ; plusieurs passent à tour de rôle, un toutes les [autoMs].
     * Changer la liste repart du premier style choisi qui suit celui affiché (pas de saut en arrière).
     */
    @Volatile var playlist: List<Style> = listOf(Style.BARS)
        set(v) {
            val list = v.ifEmpty { listOf(Style.BARS) }
            val cur = field.getOrNull(index)
            index = list.indexOf(cur).takeIf { it >= 0 } ?: 0
            field = list
        }
    @Volatile private var index = 0
    @Volatile private var shownAt = System.currentTimeMillis()
    /** Le style affiché en ce moment. */
    val current: Style get() = playlist.let { it[index.mod(it.size)] }
    /** Passe tout de suite au visualiseur suivant de la liste. */
    fun next() { index = (index + 1).mod(playlist.size); shownAt = System.currentTimeMillis() }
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
    private var centroidSm = 0.4f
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
        val f = source(pts)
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
        // Chaud ou froid selon le son, mais lissé (~1 s) : suivi image par image, la teinte clignotait sur les aigus.
        centroidSm += (centroid - centroidSm) * 0.05f
        hueNow = hue + (centroidSm - 0.4f) * 120f
        colA = pal(0f); colB = pal(1f)
        val second = colB
        if (playlist.size > 1 && System.currentTimeMillis() - shownAt >= max(10_000L, autoMs)) next()
        val st = current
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
            Style.GROOVY -> groovy(c)
            Style.LIGHTS -> lights(c, second)
            else -> {
                softSpectrum()
                snd.beatAge = if (kick > 0.5f && snd.kick <= 0.5f) 0f else snd.beatAge + 1f / 25f
                snd.t = (System.currentTimeMillis() - start) / 1000f; snd.bass = bass; snd.pulse = pulse; snd.kick = kick
                snd.level = level; snd.hue = ((hueNow % 360f) + 360f) % 360f; System.arraycopy(soft, 0, snd.soft, 0, n)
                val scene = if (scenes.containsKey(st)) scenes[st] else VizScenes.make(st).also { scenes[st] = it }
                // Une scène calculée par la carte graphique, sur un téléphone qui ne sait pas : les lumières à la place.
                if (scene == null || !runCatching { scene.draw(c, snd) }.onFailure { android.util.Log.i("TvCastViz", "scène $st : ${it.message}") }.getOrDefault(false)) {
                    if (scene != null) scenes[st] = null
                    lights(c, second)
                }
            }
        }
    }

    /** Fond : noir bleuté, avec une lueur de la couleur de l'appli qui respire avec les basses. */
    /** Basses très lissées (~1 s) pour la lueur du fond : suivie au battement, elle faisait flasher le centre. */
    private var bgBass = 0f
    private fun background(c: Canvas, second: Int) {
        c.drawColor(0xFF07080C.toInt())
        bgBass += (bass - bgBass) * 0.04f
        // Opaque et plein : avec un dégradé, Android garde la transparence de la dernière couleur du pinceau (le dernier
        // point du Tunnel, souvent presque invisible) → la lueur disparaissait une image sur deux par moments : un flash.
        p.color = Color.WHITE; p.style = Paint.Style.FILL
        p.shader = RadialGradient(W / 2, H * 0.55f, W * (0.55f + bgBass * 0.25f),
            intArrayOf(alpha(colA, (40 + 70 * bgBass).toInt()), alpha(second, 18), 0), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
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

    /**
     * 6. Anneaux : des cercles concentriques, chacun nourri par une partie du spectre, qui s'élargissent. Chaque
     * anneau a sa propre inertie (il monte en ~0,2 s et redescend en ~0,6 s) : il suit la musique sans à-coups.
     */
    private val ringV = FloatArray(8)
    private var ringKick = 0f
    private fun rings(c: Canvas, second: Int) {
        val cx = W / 2; val cy = H / 2
        p.style = Paint.Style.STROKE
        val groups = 8
        ringKick += (kick - ringKick) * (if (kick > ringKick) 0.3f else 0.07f)
        for (g in 0 until groups) {
            var v = 0f
            for (i in g * n / groups until (g + 1) * n / groups) v += smooth[i]
            v /= (n / groups)
            ringV[g] += (v - ringV[g]) * (if (v > ringV[g]) 0.22f else 0.07f)
            val e = ringV[g]
            val r = 50f + g * 60f + e * 130f + ringKick * (50f - g * 4f) + sin(phase * 1.3f + g) * 8f
            p.strokeWidth = 5f + e * 36f + ringKick * 6f
            p.color = alpha(pal(g / (groups - 1f)), (90 + e * 165).toInt())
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
    /**
     * Tunnel : spectre et vitesse avec de l'inertie (monte en ~0,25 s, redescend en ~1 s) : pas d'éclats plein écran
     * sur la drum and bass. Le jeu de lumière est local : à chaque battement, une douzaine de points tirés au hasard
     * s'allument en blanc chaud puis s'éteignent (~0,5 s) ; une basse forte fait naître au fond un anneau de lumière
     * qui file vers soi avec le tunnel ; la couleur change avec la profondeur ; la rotation accélère en douceur.
     */
    private val tunSm = FloatArray(n)
    private var tunSpeed = 0.08f
    private var tunSpin = 0f
    private var tunSpinSpeed = 0.005f
    private var tunPrevKick = 0f
    private var tunSparkAcc = 0f
    private var tunNoRing = 0f
    /** Étincelles : (anneau, colonne) → éclat (0 à 1). */
    private val sparks = HashMap<Long, Float>()
    /** Anneaux allumés : position (en profondeur) → éclat. */
    private val litRings = HashMap<Int, Float>()
    private val tunRnd = java.util.Random(5)
    private val rgbW = Color.rgb(255, 244, 220)
    private fun tunnel(c: Canvas) {
        softSpectrum()
        for (i in 0 until n) { val v = soft[i]; tunSm[i] += (v - tunSm[i]) * (if (v > tunSm[i]) 0.16f else 0.04f) }
        val sc = W / 1280f
        val target = 0.06f + bass * 0.14f + pulse * 0.05f
        tunSpeed += (target - tunSpeed) * 0.05f
        tunnelS += tunSpeed
        var treble = 0f; for (i in n * 2 / 3 until n) treble += tunSm[i]; treble /= (n - n * 2 / 3)
        tunSpinSpeed += ((0.004f + treble * 0.02f) - tunSpinSpeed) * 0.03f
        tunSpin += tunSpinSpeed
        val s0 = tunnelS
        val x0 = tunnelX(s0); val y0 = tunnelY(s0)
        val f = 620f * sc
        val step = 0.5f
        val first = kotlin.math.ceil(s0 / step) * step
        val cols = 16
        val spin = tunSpin
        val margin = 60f * sc
        // Battement : des étincelles éparses, et un anneau de lumière au fond sur une basse forte.
        val beat = kick > 0.5f && tunPrevKick <= 0.5f
        tunPrevKick = kick
        val firstIdx = kotlin.math.round(first / step).toInt()
        if (beat) {
            repeat(18) {
                val ring = firstIdx + 2 + tunRnd.nextInt(22)
                sparks[ring.toLong() * 64 + tunRnd.nextInt(cols)] = 1f
            }
            if (bass > 0.35f) litRings[firstIdx + 26] = 1f
        }
        // En continu aussi : des étincelles au fil de la musique (plus nombreuses quand elle donne), pour que le tunnel
        // ne retombe pas dans le noir quand les battements se font rares (passage sans grosse caisse nette).
        var energy = 0f; for (i in 0 until n) energy += tunSm[i]; energy /= n
        tunSparkAcc += (4f + energy * 22f + treble * 14f) / 25f
        while (tunSparkAcc >= 1f) {
            tunSparkAcc -= 1f
            val key = (firstIdx + 2 + tunRnd.nextInt(24)).toLong() * 64 + tunRnd.nextInt(cols)
            sparks[key] = max(sparks[key] ?: 0f, 0.55f + tunRnd.nextFloat() * 0.45f)
        }
        // Et un anneau de lumière de temps en temps, même sans battement net.
        tunNoRing += 1f / 25f
        if (litRings.isEmpty() && tunNoRing > 2.5f && energy > 0.2f) { litRings[firstIdx + 26] = 0.8f }
        if (litRings.isNotEmpty()) tunNoRing = 0f
        sparks.entries.removeAll { e -> e.setValue(e.value * 0.93f); e.value < 0.04f || (e.key / 64).toInt() < firstIdx }
        litRings.entries.removeAll { e -> e.setValue(e.value * 0.985f); e.value < 0.04f || e.key < firstIdx }
        p.style = Paint.Style.FILL
        // Du plus lointain au plus proche.
        for (k in 29 downTo 0) {
            val sw = first + k * step
            val idx = firstIdx + k
            val d = sw - s0 + 0.3f
            val fog = (1f - d / 15f).coerceAtLeast(0f).toDouble().pow(1.4).toFloat()
            if (fog < 0.02f) continue
            val x = W / 2 + (tunnelX(sw) - x0) * f / d
            val y = H * 0.47f + (tunnelY(sw) - y0) * f / d
            val r = f / d
            val lit = litRings[idx] ?: 0f
            for (j in 0 until cols) {
                val th = j * 2 * PI.toFloat() / cols + spin
                val u = kotlin.math.abs(j.toFloat() / cols * 2 - 1)
                val band = tunSm[(u * 0.85f * (n - 1)).toInt().coerceIn(0, n - 1)]
                val rr = r * (1f - band * 0.08f)
                val px = x + cos(th) * rr; val py = y + sin(th) * rr
                if (px < -margin || px > W + margin || py < -margin || py > H + margin) continue
                val spark = sparks[idx.toLong() * 64 + j] ?: 0f
                val glow = max(spark, lit * 0.8f)
                val sz = max(1.5f, 9f / d * (0.8f + band * 0.5f + glow * 1.6f)) * sc
                // La couleur glisse avec la profondeur : des bandes de teintes qui défilent vers soi.
                val col = pal(u * 0.6f + ((idx % 12) / 12f) * 0.5f)
                val al = fog * (0.55f + band * 0.35f)
                p.color = alpha(col, (al * 60).toInt()); c.drawCircle(px, py, sz * 2.2f, p)
                p.color = alpha(col, (al * 235).toInt()); c.drawCircle(px, py, sz, p)
                if (glow > 0.05f) {
                    // Éclat : un grand halo à la couleur du point, puis un cœur blanc chaud.
                    p.color = alpha(col, (fog * glow * 90).toInt()); c.drawCircle(px, py, sz * 5f, p)
                    p.color = alpha(mix(Color.WHITE, col, 0.35f), (fog * glow * 150).toInt()); c.drawCircle(px, py, sz * 2.6f, p)
                    p.color = alpha(rgbW, (fog * glow * 255).toInt()); c.drawCircle(px, py, sz * 1.1f, p)
                }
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
     * 10. Groovy : un soleil années 70, avec ses langues de couleur cernées d'encre qui ondulent et s'écoulent vers
     * soi pendant qu'on plonge dedans, sans fin. Les vagues se creusent et le zoom accélère sur les basses ; le
     * soleil bat avec la musique. Calculé point par point par la carte graphique (Android 13+), sinon en petit sur
     * le processeur.
     *
     * Le motif est périodique (2π) dans la profondeur et dans le temps : on les replie, le zoom dure à l'infini
     * sans perte de précision.
     */
    private var grooveZ = 0f
    private var grooveT = 0f
    private var grooveFailed = false
    private var grooveShader: Any? = null
    private val groovePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var grooveBmp: android.graphics.Bitmap? = null
    private var groovePx: IntArray? = null
    private val grooveRect = android.graphics.RectF()

    private fun groovy(c: Canvas) {
        val tau = 2 * PI.toFloat()
        grooveZ = (grooveZ + (0.22f + bass * 0.55f + pulse * 0.2f) / 25f) % tau
        grooveT = (grooveT + 1f / 25f) % (5 * tau) // sin(0,8 t) et sin(t) reviennent ensemble tous les 10π
        val amp = 0.32f + bass * 0.25f + pulse * 0.15f
        val sun = 0.10f + bass * 0.025f + pulse * 0.02f
        if (android.os.Build.VERSION.SDK_INT >= 33 && c.isHardwareAccelerated && !grooveFailed) {
            val ok = runCatching {
                val sh = (grooveShader as? android.graphics.RuntimeShader) ?: android.graphics.RuntimeShader(GROOVY_AGSL).also { grooveShader = it }
                sh.setFloatUniform("res", W, H)
                sh.setFloatUniform("z", grooveZ)
                sh.setFloatUniform("t", grooveT)
                sh.setFloatUniform("amp", amp)
                sh.setFloatUniform("sun", sun)
                groovePaint.shader = sh
                c.drawRect(0f, 0f, W, H, groovePaint)
            }.onFailure { grooveFailed = true; android.util.Log.i("TvCastViz", "groovy GPU impossible : ${it.message}") }.isSuccess
            if (ok) return
        }
        // Repli (Android 12 et moins) : même calcul, en 256 × 144, agrandi en lissant.
        val gw = 256; val gh = 144
        val px = groovePx ?: IntArray(gw * gh).also { groovePx = it }
        val bmp = grooveBmp ?: android.graphics.Bitmap.createBitmap(gw, gh, android.graphics.Bitmap.Config.ARGB_8888).also { grooveBmp = it }
        var o = 0
        for (y in 0 until gh) {
            val yy = (y - gh * 0.47f) / (gh / 2f)
            for (x in 0 until gw) {
                val xx = (x - gw / 2f) / (gh / 2f)
                px[o++] = grooveColor(xx, yy, grooveZ, grooveT, amp, sun)
            }
        }
        bmp.setPixels(px, 0, gw, 0, 0, gw, gh)
        groovePaint.shader = null
        grooveRect.set(0f, 0f, W, H)
        c.drawBitmap(bmp, null, grooveRect, groovePaint)
    }

    /** Couleur d'un point (repli processeur) : même formule que [GROOVY_AGSL]. */
    private fun grooveColor(x: Float, y: Float, z: Float, t: Float, amp: Float, sun: Float): Int {
        val r = kotlin.math.sqrt(x * x + y * y)
        if (r < sun) return if (r > sun - 0.012f) GROOVE_INK else GROOVE_PAL[4]
        val u = kotlin.math.ln(r) - z
        val th = kotlin.math.atan2(y, x)
        val s = (th + amp * sin(3f * u - t * 0.8f) + 0.18f * sin(7f * u + 2f * th + t)) * 10f / (2 * PI.toFloat()) + 0.35f * sin(5f * u + 3f * th)
        val f = s - kotlin.math.floor(s)
        val w = 0.07f + 0.03f * (1f - min(1f, r))
        if (f < w || f > 1f - w) return GROOVE_INK
        return GROOVE_PAL[((kotlin.math.floor(s).toInt() % 5) + 5) % 5]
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
        /** Couleurs de l'affiche groovy : rose, pervenche, turquoise, jaune, orange ; et l'encre des contours. */
        val GROOVE_PAL = intArrayOf(0xFFE87AAC.toInt(), 0xFF8094F0.toInt(), 0xFF6CBEB4.toInt(), 0xFFF4BE34.toInt(), 0xFFE2842C.toInt())
        val GROOVE_INK = 0xFF241A2E.toInt()
        /** Soleil groovy sur la carte graphique ; contours lissés (largeur d'un point à l'écran). */
        const val GROOVY_AGSL = """
            uniform float2 res;
            uniform float z;
            uniform float t;
            uniform float amp;
            uniform float sun;
            half3 palette(float k) {
                if (k < 0.5) { return half3(0.910, 0.478, 0.675); }
                if (k < 1.5) { return half3(0.502, 0.580, 0.941); }
                if (k < 2.5) { return half3(0.424, 0.745, 0.706); }
                if (k < 3.5) { return half3(0.957, 0.745, 0.204); }
                return half3(0.886, 0.518, 0.173);
            }
            half4 main(float2 fc) {
                half3 ink = half3(0.141, 0.102, 0.180);
                float2 p = (fc - float2(res.x * 0.5, res.y * 0.47)) / (res.y * 0.5);
                float r = length(p);
                float px = 2.0 / res.y;
                if (r < sun + px) {
                    float e = smoothstep(sun - 0.012 - px, sun - 0.012 + px, r);
                    return half4(mix(palette(4.0), ink, half(e)), 1.0);
                }
                float u = log(r) - z;
                float th = atan(p.y, p.x);
                float s = (th + amp * sin(3.0 * u - t * 0.8) + 0.18 * sin(7.0 * u + 2.0 * th + t)) * 10.0 / 6.2831853
                        + 0.35 * sin(5.0 * u + 3.0 * th);
                float f = fract(s);
                float w = 0.07 + 0.03 * (1.0 - min(1.0, r));
                // Largeur d'un point de l'écran mesurée en « bandes » (le motif se resserre vers le centre).
                float e = 1.6 * 10.0 / 6.2831853 * px / r;
                float edge = min(f, 1.0 - f);
                float inkAmt = 1.0 - smoothstep(w - e, w + e, edge);
                half3 col = palette(mod(floor(s), 5.0));
                return half4(mix(col, ink, half(inkAmt)), 1.0);
            }
        """
    }
}
