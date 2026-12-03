package com.rollandostudio.universaltvcast.cast

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Ce qu'une scène sait du son à l'instant de l'image : temps (s), basses, battement, niveau, teinte vivante, spectre adouci. */
internal class Snd(val n: Int) {
    var t = 0f; var bass = 0f; var pulse = 0f; var kick = 0f; var level = 0f; var hue = 0f
    /** Secondes depuis le dernier battement net (pour les ondes et les coups de zoom qui partent du battement). */
    var beatAge = 9f
    /** 1 au battement, puis retombe en un quart de seconde environ. */
    val hit get() = kotlin.math.exp(-beatAge * 5f)
    val soft = FloatArray(n)
    /** Spectre adouci à la position [pos] (0 = grave, 1 = aigu), interpolé entre deux bandes. */
    fun band(pos: Float): Float {
        val q = pos.coerceIn(0f, 1f) * 0.85f * (n - 1); val i0 = q.toInt().coerceAtMost(n - 2); val fr = q - i0
        return soft[i0] * (1 - fr) + soft[i0 + 1] * fr
    }
}

/** Une scène de visualiseur ; [draw] rend false si elle ne peut pas se dessiner ici (carte graphique trop ancienne). */
internal abstract class Scene {
    abstract fun draw(c: Canvas, s: Snd): Boolean
}

/**
 * Scènes dessinées (tirées des maquettes `tools/visualiseurs-essais`). Chacune dessine dans les coordonnées de sa
 * maquette (2560 × 1440 ou 1280 × 720) : le canevas est mis à l'échelle de l'image envoyée (1920 × 1080).
 */
internal object VizScenes {
    fun make(st: Visualizer.Style): Scene? = when (st) {
        Visualizer.Style.SYNTHWAVE -> Synthwave()
        Visualizer.Style.DISCO -> Disco()
        Visualizer.Style.MEMPHIS -> Memphis()
        Visualizer.Style.JAPAN_SEA -> JapanSea()
        Visualizer.Style.CUTOUTS -> Cutouts()
        Visualizer.Style.JELLYFISH -> Jellyfish()
        else -> VizShaders.make(st)
    }
}

// ------------------------------------------------------------------------------------------------ outils communs

internal const val OUT_W = SlideStream.W.toFloat()
internal const val OUT_H = SlideStream.H.toFloat()

internal fun rgb(r: Int, g: Int, b: Int, a: Int = 255) = Color.argb(a.coerceIn(0, 255), r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
internal fun rgbf(r: Float, g: Float, b: Float, a: Float = 255f) = rgb(r.toInt(), g.toInt(), b.toInt(), a.toInt())
internal fun withA(c: Int, a: Int) = (c and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)
internal fun mixC(a: Int, b: Int, t: Float): Int {
    val k = t.coerceIn(0f, 1f)
    return rgbf(Color.red(a) * (1 - k) + Color.red(b) * k, Color.green(a) * (1 - k) + Color.green(b) * k, Color.blue(a) * (1 - k) + Color.blue(b) * k)
}
internal fun scaleC(c: Int, k: Float) = rgbf(Color.red(c) * k, Color.green(c) * k, Color.blue(c) * k, Color.alpha(c).toFloat())
internal fun hsvC(h: Float, s: Float, v: Float, a: Int = 255) = withA(Color.HSVToColor(floatArrayOf(((h % 360f) + 360f) % 360f, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))), a)

/** Base : canevas mis à l'échelle des coordonnées de la maquette ([w] × [h]). */
internal abstract class Drawn(val w: Float, val h: Float) : Scene() {
    protected val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    protected val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    protected val path = Path()
    protected val rect = RectF()
    override fun draw(c: Canvas, s: Snd): Boolean {
        c.save(); c.scale(OUT_W / w, OUT_H / h)
        // Respiration au battement : l'image entière avance d'un rien (comme une caméra qui encaisse le coup).
        val z = 1f + beatZoom * s.hit
        c.scale(z, z, w / 2, h / 2)
        try { scene(c, s) } finally { c.restore() }
        return true
    }
    abstract fun scene(c: Canvas, s: Snd)
    /** Ampleur du coup de zoom au battement (0 : aucun). */
    open val beatZoom = 0.014f

    protected fun oval(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, col: Int) { fill.color = col; rect.set(x0, y0, x1, y1); c.drawOval(rect, fill) }
    protected fun circ(c: Canvas, x: Float, y: Float, r: Float, col: Int) { fill.color = col; c.drawCircle(x, y, r, fill) }
    protected fun seg(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, col: Int, wd: Float) { line.color = col; line.strokeWidth = wd; c.drawLine(x0, y0, x1, y1, line) }
    protected fun poly(c: Canvas, pts: FloatArray, col: Int, closed: Boolean = true, stroke: Float = 0f) {
        path.reset(); path.moveTo(pts[0], pts[1])
        var i = 2; while (i < pts.size) { path.lineTo(pts[i], pts[i + 1]); i += 2 }
        if (closed) path.close()
        if (stroke > 0f) { line.color = col; line.strokeWidth = stroke; c.drawPath(path, line) } else { fill.color = col; c.drawPath(path, fill) }
    }
    protected fun vgrad(y0: Float, y1: Float, vararg stops: Pair<Float, Int>): Shader =
        LinearGradient(0f, y0, 0f, y1, stops.map { it.second }.toIntArray(), stops.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP)
}

// ------------------------------------------------------------------------------------------------ 1. Synthwave

/** Coucher de soleil néon des années 80 : montagnes = égaliseur, grille qui défile au rythme des basses. */
private class Synthwave : Drawn(2560f, 1440f) {
    val hor = h * 0.60f
    val sunR = (h * 0.27f).toInt().toFloat()
    val rnd = Random(4)
    val stars = Array(170) { floatArrayOf(rnd.nextFloat() * w, rnd.nextFloat() * hor * 0.85f, 1f + rnd.nextFloat() * 2.2f, rnd.nextFloat() * 6.28f) }
    val ridgeA = FloatArray(80) { rnd.nextFloat() }; val ridgeB = FloatArray(80) { rnd.nextFloat() }
    val sky = vgrad(0f, hor, 0f to rgb(14, 4, 34), 0.55f to rgb(70, 16, 92), 0.85f to rgb(170, 40, 120), 1f to rgb(255, 110, 90))
    val floorG = vgrad(hor, h, 0f to rgb(60, 10, 70), 0.25f to rgb(22, 4, 40), 1f to rgb(8, 2, 18))
    val skyPaint = Paint().apply { shader = sky }
    var phase = 0f

    fun noise(arr: FloatArray, x: Float): Float {
        val i = (x.toInt() % arr.size); val j = (i + 1) % arr.size; var f = x - x.toInt(); f = f * f * (3 - 2 * f)
        return arr[i] * (1 - f) + arr[j] * f
    }

    override fun scene(c: Canvas, s: Snd) {
        c.drawRect(0f, 0f, w, hor, skyPaint)
        fill.color = Color.WHITE; fill.shader = floorG; c.drawRect(0f, hor, w, h, fill); fill.shader = null
        for (st in stars) {
            val a = 90 + 120 * (0.5f + 0.5f * sin(s.t * 2.2f + st[3])) * (0.6f + s.level)
            circ(c, st[0], st[1], st[2], rgb(255, 230, 255, min(255f, a).toInt()))
        }
        val r = sunR * 0.9f * (1 + s.pulse * 0.035f + s.bass * 0.02f)
        val cx = w / 2; val cy = hor - sunR * 0.9f * 0.62f
        for (k in 14 downTo 1) circ(c, cx, cy, r * (1 + k * 0.06f), rgb(255, 80, 150, (6 + s.bass * 5).toInt()))
        c.save()
        path.reset(); path.addCircle(cx, cy, r, Path.Direction.CW); c.clipPath(path); c.clipRect(0f, 0f, w, hor)
        fill.color = Color.WHITE; fill.shader = vgrad(cy - sunR, cy + sunR, 0f to rgb(255, 236, 110), 0.45f to rgb(255, 150, 80), 1f to rgb(255, 40, 140))
        c.drawRect(cx - sunR, cy - sunR, cx + sunR, cy + sunR, fill); fill.shader = null
        // Bandes : on y revoit le ciel (le soleil est « découpé »).
        val sp = sunR * 0.13f; val off = (s.t * 0.35f) % 1f
        for (k in -3..8) {
            val yy = -sunR * 0.25f + (k + off) * sp
            val th = max(0f, (yy + sunR * 0.3f) / (sunR * 1.2f)) * sp * 0.72f
            if (th > 1) c.drawRect(0f, cy + yy - th / 2, w, cy + yy + th / 2, skyPaint)
        }
        c.restore()
        // Montagnes : la crête suit le spectre (graves au centre, aigus sur les côtés).
        val layers = arrayOf(Triple(ridgeA, floatArrayOf(0.10f, 0.11f), intArrayOf(rgb(36, 8, 64), rgb(90, 230, 255))),
            Triple(ridgeB, floatArrayOf(0.045f, 0.07f), intArrayOf(rgb(20, 4, 40), rgb(255, 70, 200))))
        for ((layer, ly) in layers.withIndex()) {
            val (ridge, hs, cols) = ly
            val pts = FloatArray(65 * 2)
            for (i in 0..64) {
                val x = i / 64f * w
                val pos = abs(x - w / 2) / (w / 2)
                val b = s.band(pos * 0.9f + layer * 0.05f)
                val hg = h * (hs[0] * (0.35f + 0.65f * noise(ridge, i * 0.22f + layer * 7)) + hs[1] * b * (1 - pos * 0.3f))
                pts[i * 2] = x; pts[i * 2 + 1] = hor - hg
            }
            path.reset(); path.moveTo(0f, hor)
            for (i in 0..64) path.lineTo(pts[i * 2], pts[i * 2 + 1])
            path.lineTo(w, hor); path.close()
            fill.color = cols[0]; c.drawPath(path, fill)
            poly(c, pts, withA(cols[1], 60), false, 16f)
            poly(c, pts, withA(cols[1], 230), false, 4f)
        }
        // Grille au sol.
        phase += (0.7f + s.bass * 2.2f + s.pulse * 0.8f) / 25f
        val glow = 0.55f + s.kick * 0.45f
        val col = rgb(255, 60, 210)
        line.strokeCap = Paint.Cap.BUTT
        for (i in -24..24) {
            val x1 = w / 2 + i * w * 0.09f
            seg(c, w / 2 + i * 6, hor, x1 + (x1 - w / 2) * 1.8f, h, withA(col, (60 * glow).toInt()), 12f)
            seg(c, w / 2 + i * 6, hor, x1 + (x1 - w / 2) * 1.8f, h, withA(col, (200 * glow).toInt()), 3f)
        }
        val f = phase % 1f
        for (k in 1..25) {
            val z = k - f; if (z <= 0.05f) continue
            val y = hor + (h - hor) * (0.9f / z); if (y > h) continue
            val a = min(1f, (y - hor) / (h * 0.12f))
            seg(c, 0f, y, w, y, withA(col, (60 * glow * a).toInt()), 14f)
            seg(c, 0f, y, w, y, withA(col, (220 * glow * a).toInt()), 3f)
        }
        seg(c, 0f, hor, w, hor, rgb(255, 180, 220, 200), 5f)
        line.strokeCap = Paint.Cap.ROUND
    }
}

// ------------------------------------------------------------------------------------------------ 3. Boule disco

private class Disco : Drawn(2560f, 1440f) {
    val rnd = Random(11)
    val spotCols = intArrayOf(rgb(255, 255, 255), rgb(255, 200, 240), rgb(180, 230, 255), rgb(255, 230, 160))
    val spots = Array(260) { floatArrayOf(-1.2f + rnd.nextFloat() * 1.95f, rnd.nextFloat() * 6.283f, rnd.nextInt(4).toFloat(), 0.6f + rnd.nextFloat() * 0.8f) }
    val floorCols = intArrayOf(rgb(255, 70, 170), rgb(60, 200, 255), rgb(255, 210, 60), rgb(150, 90, 255), rgb(60, 230, 150))
    val ballY = h * 0.20f; val ballR = h * 0.115f
    var rot = 0f
    var sweep = 0f

    override fun scene(c: Canvas, s: Snd) {
        val t = s.t
        rot += (0.35f + s.bass * 0.4f) / 25f
        sweep += (0.5f + s.bass * 2.2f + s.hit * 1.5f) / 25f
        c.drawColor(rgb(14, 10, 28))
        for (k in 10 downTo 1) { val rr = h * 0.9f * k / 10; oval(c, w / 2 - rr * 1.6f, h * 0.45f - rr, w / 2 + rr * 1.6f, h * 0.45f + rr, rgb(60, 20, 90, 8)) }
        val floorY = h * 0.70f
        for ((side, col) in listOf(-1 to rgb(255, 60, 180), 1 to rgb(60, 180, 255))) {
            val sx = w / 2 + side * w * 0.52f
            // Les projecteurs balaient en rythme : leur course avance avec les basses (et repart à chaque battement).
            val tx = w / 2 + sin(sweep * 1.0f + side * 1.3f) * w * 0.2f + side * -w * 0.05f
            val spread = w * (0.07f + s.bass * 0.04f)
            val a = (28 + s.kick * 40).toInt()
            poly(c, floatArrayOf(sx, h, tx - spread, -h * 0.1f, tx + spread, -h * 0.1f), withA(col, a))
            poly(c, floatArrayOf(sx, h, tx - spread * 0.4f, -h * 0.1f, tx + spread * 0.4f, -h * 0.1f), withA(col, a))
        }
        val flash = 0.55f + s.kick * 0.6f + s.bass * 0.2f
        for (sp in spots) {
            val a = sp[1] + rot
            val cc = cos(a); if (cc < 0.05f) continue
            val x = w / 2 + sin(a) * w * 0.62f / (0.35f + 0.65f * cc)
            val y = ballY + (sp[0] + 0.6f) * h * 0.55f
            if (y > floorY || x < -50 || x > w + 50) continue
            val r = (8 + 14 * (1 - cc)) * sp[3] * 2
            val al = min(1f, flash) * (0.35f + 0.65f * cc)
            val col = spotCols[sp[2].toInt()]
            circ(c, x, y, r * 2.4f, withA(col, (40 * al).toInt()))
            circ(c, x, y, r, withA(col, (235 * al).toInt()))
        }
        fill.color = rgb(10, 8, 20); c.drawRect(0f, floorY, w, h, fill)
        val rows = 6; val cols = 10
        for (i in 0 until rows) {
            val z0 = i.toFloat() / rows; val z1 = (i + 1f) / rows
            val y0 = floorY + (h - floorY) * z0.pow(1.5f); val y1 = floorY + (h - floorY) * z1.pow(1.5f)
            val w0 = w * (0.55f + 0.9f * z0.pow(1.5f)); val w1 = w * (0.55f + 0.9f * z1.pow(1.5f))
            for (j in 0 until cols) {
                val u0 = j.toFloat() / cols - 0.5f; val u1 = (j + 1f) / cols - 0.5f
                val b = s.band(min(1f, abs(u0 + 0.05f) * 1.6f + (rows - 1 - i).toFloat() / rows * 0.35f))
                val on = b > 0.18f + 0.28f * ((i * 7 + j * 3 + (t * 2).toInt()) % 5) / 5f || (s.hit > 0.5f && (i + j + (sweep * 3).toInt()) % 3 == 0)
                val col = floorCols[(i + j + (t * 1.5f).toInt()) % floorCols.size]
                val k = if (on) 0.45f + 0.55f * b else 0.16f
                val q = floatArrayOf(w / 2 + u0 * w0, y0, w / 2 + u1 * w0, y0, w / 2 + u1 * w1, y1, w / 2 + u0 * w1, y1)
                poly(c, q, scaleC(col, k)); poly(c, q, rgb(30, 20, 50), true, 4f)
            }
        }
        seg(c, w / 2, 0f, w / 2, ballY - ballR, rgb(120, 120, 140), 4f)
        for (k in 8 downTo 1) circ(c, w / 2, ballY, ballR * (1 + k * 0.1f), rgb(200, 200, 255, (6 + s.kick * 10).toInt()))
        circ(c, w / 2, ballY, ballR, rgb(40, 40, 60))
        val nl = 12; val no = 24
        for (i in 0 until nl) {
            val th0 = (-PI / 2 + i * PI / nl).toFloat(); val th1 = th0 + (PI / nl).toFloat()
            for (j in 0 until no) {
                val ph0 = (j * 2 * PI / no).toFloat() + rot; val ph1 = ph0 + (2 * PI / no).toFloat()
                if (cos((ph0 + ph1) / 2) <= 0) continue
                val q = FloatArray(8); var o = 0
                for ((th, ph) in listOf(th0 to ph0, th0 to ph1, th1 to ph1, th1 to ph0)) { q[o++] = w / 2 + ballR * cos(th) * sin(ph); q[o++] = ballY + ballR * sin(th) }
                val thm = (th0 + th1) / 2; val phm = (ph0 + ph1) / 2
                val nx = cos(thm) * sin(phm); val ny = sin(thm); val nz = cos(thm) * cos(phm)
                val lit = max(0f, -0.5f * nx - 0.6f * ny + 0.62f * nz)
                val sparkle = if ((i * 31 + j * 17 + (t * 8).toInt()) % 23 == 0 && s.level > 0.2f) 1f else 0f
                val v = min(255f, 70 + 160 * lit + 120 * sparkle).toInt()
                poly(c, q, rgb(v, v, min(255, v + 15))); poly(c, q, rgb(30, 30, 45), true, 2f)
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ 4. Memphis

private class Memphis : Drawn(2560f, 1440f) {
    val mint = rgb(172, 228, 212); val pink = rgb(247, 150, 186); val yellow = rgb(255, 214, 74); val blue = rgb(92, 140, 245)
    val lilac = rgb(190, 160, 245); val coral = rgb(255, 128, 96); val ink = rgb(22, 20, 28)
    val fills = intArrayOf(pink, yellow, blue, lilac, coral, mint)
    val kinds = arrayOf("zigzag", "triangle", "rond", "demi", "plus", "vague", "confetti", "rond")
    class Sh(val kind: String, val x: Float, val y: Float, val size: Float, val rot: Float, val spin: Float, val col: Int, val bp: Float, val ph: Float)
    val rnd = Random(33)
    val shapes = List(20) { i ->
        Sh(kinds[i % kinds.size], 0.08f + (i % 5) * 0.21f + (rnd.nextFloat() - 0.5f) * 0.1f, 0.14f + (i / 5) * 0.24f + (rnd.nextFloat() - 0.5f) * 0.1f,
            0.06f + rnd.nextFloat() * 0.04f, rnd.nextFloat() * 6.28f, (rnd.nextFloat() - 0.5f) * 0.5f, intArrayOf(pink, yellow, blue, coral, lilac)[(i * 2 + i / 5) % 5],
            rnd.nextFloat(), rnd.nextFloat() * 6.28f)
    }

    fun rotp(pts: FloatArray, cx: Float, cy: Float, a: Float): FloatArray {
        val cc = cos(a); val ss = sin(a); val o = FloatArray(pts.size)
        var i = 0; while (i < pts.size) { val x = pts[i]; val y = pts[i + 1]; o[i] = cx + x * cc - y * ss; o[i + 1] = cy + x * ss + y * cc; i += 2 }
        return o
    }

    override fun scene(c: Canvas, s: Snd) {
        val t = s.t
        c.drawColor(mint)
        oval(c, w * 0.58f, -h * 0.25f, w * 1.08f, h * 0.6f, pink)
        poly(c, floatArrayOf(0f, h * 0.78f, w * 0.45f, h * 0.62f, w * 0.45f, h * 0.72f, 0f, h * 0.9f), yellow)
        var gy = 0
        while (gy < h * 0.45f) { var gx = 0; while (gx < w * 0.32f) { circ(c, gx + 20f, gy + 20f, 4f, ink); gx += 34 }; gy += 34 }
        val lw = 9f
        for (sh in shapes) {
            val b = s.band(sh.bp)
            val pop = 1 + s.kick * 0.22f + b * 0.12f
            val sz = sh.size * h * pop
            val cx = sh.x * w + sin(t * 0.5f + sh.ph) * 18
            val cy = sh.y * h + cos(t * 0.6f + sh.ph) * 14 - s.kick * 18
            val a = sh.rot + sh.spin * t
            when (sh.kind) {
                "zigzag" -> {
                    val amp = sz * (0.35f + b * 0.5f)
                    val pts = FloatArray(14) { k -> if (k % 2 == 0) ((k / 2) / 6f - 0.5f) * sz * 3 else if ((k / 2) % 2 == 1) amp else -amp }
                    poly(c, rotp(pts, cx, cy, a), ink, false, lw + 4)
                }
                "vague" -> {
                    val amp = sz * (0.2f + b * 0.45f)
                    val pts = FloatArray(82) { k -> val i = k / 2; if (k % 2 == 0) (i / 40f - 0.5f) * sz * 3.2f else sin(i / 40f * 4 * PI.toFloat() + t * 3) * amp }
                    poly(c, rotp(pts, cx, cy, a), sh.col, false, lw * 2)
                }
                "triangle" -> { val q = rotp(floatArrayOf(0f, -sz, sz * 0.9f, sz * 0.6f, -sz * 0.9f, sz * 0.6f), cx, cy, a); poly(c, q, sh.col); poly(c, q, ink, true, lw) }
                "rond" -> {
                    circ(c, cx, cy, sz * 0.7f, sh.col); line.color = ink; line.strokeWidth = lw; c.drawCircle(cx, cy, sz * 0.7f, line)
                    circ(c, cx, cy, sz * 0.18f, ink)
                }
                "demi" -> {
                    rect.set(cx - sz, cy - sz, cx + sz, cy + sz); val deg = Math.toDegrees(a.toDouble()).toFloat()
                    fill.color = sh.col; c.drawArc(rect, deg, 180f, true, fill); line.color = ink; line.strokeWidth = lw; c.drawArc(rect, deg, 180f, true, line)
                }
                "plus" -> for (ang in floatArrayOf(a, a + PI.toFloat() / 2)) {
                    val q = rotp(floatArrayOf(-sz * 0.8f, -sz * 0.18f, sz * 0.8f, -sz * 0.18f, sz * 0.8f, sz * 0.18f, -sz * 0.8f, sz * 0.18f), cx, cy, ang)
                    poly(c, q, sh.col); poly(c, q, ink, true, lw)
                }
                else -> for (j in 0 until 5) {
                    val ang = a + j * 1.3f
                    val ox = cos(sh.ph + j * 2.1f) * sz * 1.4f; val oy = sin(sh.ph * 1.3f + j * 1.7f) * sz
                    val q = rotp(floatArrayOf(-sz * 0.45f, -sz * 0.12f, sz * 0.45f, -sz * 0.12f, sz * 0.45f, sz * 0.12f, -sz * 0.45f, sz * 0.12f), cx + ox, cy + oy, ang)
                    poly(c, q, fills[j % fills.size]); poly(c, q, ink, true, 5f)
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ 6. Mer japonaise

private class JapanSea : Drawn(2560f, 1440f) {
    val hor = (h * 0.42f).toInt().toFloat()
    val paper = rgb(241, 232, 212); val indigo = rgb(28, 44, 96); val blue = rgb(64, 112, 172); val skyBlue = rgb(120, 160, 205)
    val gold = rgb(214, 166, 64); val red = rgb(204, 52, 44); val prussian = rgb(36, 64, 120)
    val rnd = Random(7)
    val clouds = Array(5) { floatArrayOf(rnd.nextFloat(), 0.08f + rnd.nextFloat() * 0.22f, 0.10f + rnd.nextFloat() * 0.12f, 0.004f + rnd.nextFloat() * 0.008f) }
    /** Ciel « bokashi » des estampes : bleu de Prusse en haut, fondu dans le papier vers l'horizon. */
    val sky = Paint().apply { shader = LinearGradient(0f, 0f, 0f, hor * 0.62f, intArrayOf(withA(prussian, 150), withA(prussian, 0)), null, Shader.TileMode.CLAMP) }
    /** Grain du papier : quelques fibres fixes. */
    val fibers = Array(260) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), 6f + rnd.nextFloat() * 22f, rnd.nextFloat() * 6.28f) }
    /** Houle lissée : suit la musique en douceur (montée ~0,4 s, descente ~1,5 s), jamais image par image. */
    var swell = 0.4f

    override fun scene(c: Canvas, s: Snd) {
        val t = s.t
        c.drawColor(paper)
        c.drawRect(0f, 0f, w, hor, sky)
        line.strokeWidth = 1.6f; line.color = withA(rgb(160, 140, 110), 26)
        for (f in fibers) { val x = f[0] * w; val y = f[1] * h; c.drawLine(x, y, x + cos(f[3]) * f[2], y + sin(f[3]) * f[2], line) }
        val target = 0.4f + s.bass * 1.2f + s.pulse * 0.4f
        swell += (target - swell) * (if (target > swell) 0.1f else 0.027f)
        val sx = w * 0.72f; val sy = hor - h * 0.15f
        val r = h * 0.12f * (1 + (swell - 0.4f) * 0.04f)
        for (k in 6 downTo 1) circ(c, sx, sy, r * (1 + k * 0.08f), withA(red, 10))
        circ(c, sx, sy, r, red)
        // Mont Fuji au loin, à gauche : indigo, sommet enneigé aux pointes irrégulières.
        val fx = w * 0.2f; val fw = w * 0.17f; val fh = h * 0.16f
        poly(c, floatArrayOf(fx - fw, hor + 8, fx - fw * 0.16f, hor - fh, fx + fw * 0.16f, hor - fh, fx + fw, hor + 8), withA(indigo, 215))
        poly(c, floatArrayOf(fx - fw * 0.16f, hor - fh, fx + fw * 0.16f, hor - fh, fx + fw * 0.34f, hor - fh * 0.62f, fx + fw * 0.2f, hor - fh * 0.68f,
            fx + fw * 0.07f, hor - fh * 0.58f, fx - fw * 0.06f, hor - fh * 0.7f, fx - fw * 0.2f, hor - fh * 0.6f, fx - fw * 0.34f, hor - fh * 0.62f), paper)
        for (cl in clouds) {
            val cx = ((cl[0] + t * cl[3]) % 1.3f - 0.15f) * w
            for (j in 0 until 3) {
                val y = cl[1] * h + j * 22; val ww = cl[2] * w * (1 - j * 0.22f)
                fill.color = withA(indigo, 200); rect.set(cx - ww / 2 + j * 30, y - 7, cx + ww / 2 + j * 30, y + 7); c.drawRoundRect(rect, 7f, 7f, fill)
            }
        }
        fill.color = indigo; c.drawRect(0f, hor + 6, w, h, fill)
        val n = 17
        for (k in 0..n) {
            val z = (k + 1f) / (n + 1)
            val yb = hor + (h - hor) * z.pow(1.7f)
            val rk = 14 + 190 * z.pow(1.7f)
            val off = if (k % 2 == 1) rk else 0f
            val amp = (6 + 40 * z) * swell
            var x = -2 * rk + off - (t * 30 * z) % (2 * rk)
            while (x < w + 2 * rk) {
                val ph = x / w * 6f - t * 1.6f + k * 0.45f
                val y = yb + amp * sin(ph)
                val spark = s.band(0.2f + 0.7f * (x / w))
                val rings = intArrayOf(indigo, paper, blue, paper, if (spark > 0.42f) gold else skyBlue, paper, indigo)
                for ((i, col) in rings.withIndex()) {
                    val rr = rk * (1 - i.toFloat() / rings.size)
                    fill.color = col; rect.set(x - rr, y - rr, x + rr, y + rr); c.drawArc(rect, 180f, 180f, true, fill)
                    if (i == 0) c.drawRect(x - rr, y, x + rr, y + rk * 0.12f, fill)
                }
                x += 2 * rk
            }
        }
        // Reflet du soleil, par-dessus les vagues : de petits traits rouges et dorés qui scintillent sous lui.
        for (i in 0 until 9) {
            val z = (i + 1f) / 10f
            val y = hor + 14 + (h - hor) * 0.28f * z
            val half = r * (0.35f + 0.9f * z) * (0.75f + 0.25f * sin(t * 1.3f + i * 1.7f))
            val col = if (i % 2 == 0) red else gold
            seg(c, sx - half, y, sx + half, y, withA(col, (120 - i * 11).coerceAtLeast(25)), 5f + z * 6f)
        }
    }
}

// ------------------------------------------------------------------------------------------------ 7. Papiers découpés

private class Cutouts : Drawn(2560f, 1440f) {
    val blue = rgb(34, 62, 166); val coral = rgb(238, 108, 78); val yellow = rgb(250, 198, 56); val white = rgb(246, 240, 228)
    val black = rgb(24, 22, 30); val green = rgb(36, 140, 96); val pink = rgb(236, 150, 170)
    val cols = intArrayOf(white, coral, yellow, black, green, pink)
    class Sh(val kind: Int, val x: Float, val y: Float, val size: Float, val rot: Float, val spin: Float, val col: Int, val ph: Float,
             val dx: Float, val dy: Float, val bp: Float, val jit: FloatArray, val lobes: Int)
    val rnd = Random(21)
    val shapes = List(15) { i ->
        val kind = (i * 2 + i / 5) % 3
        Sh(kind, 0.1f + (i % 5) * 0.2f + (rnd.nextFloat() - 0.5f) * 0.1f, 0.17f + (i / 5) * 0.33f + (rnd.nextFloat() - 0.5f) * 0.12f,
            if (kind == 0) 0.15f + rnd.nextFloat() * 0.05f else 0.1f + rnd.nextFloat() * 0.05f, rnd.nextFloat() * 6.28f, (rnd.nextFloat() - 0.5f) * 0.24f,
            cols[i % cols.size], rnd.nextFloat() * 6.28f, (rnd.nextFloat() - 0.5f) * 0.008f, (rnd.nextFloat() - 0.5f) * 0.006f, rnd.nextFloat(),
            FloatArray(160) { rnd.nextFloat() * 2 - 1 }, 5 + rnd.nextInt(4))
    }

    override fun scene(c: Canvas, s: Snd) {
        val t = s.t
        c.drawColor(blue)
        fill.color = coral; c.drawRect(w * (0.58f + 0.02f * sin(t * 0.1f)), 0f, w, h * 0.55f, fill)
        fill.color = yellow; c.drawRect(0f, h * (0.68f + 0.02f * sin(t * 0.13f)), w * 0.36f, h, fill)
        for (sh in shapes) {
            val b = s.band(sh.bp)
            val size = sh.size * (1 + b * 0.22f + s.pulse * 0.05f)
            val cx = (((sh.x + sh.dx * t) % 1.1f + 1.1f) % 1.1f - 0.05f) * w
            val cy = (((sh.y + sh.dy * t) % 1.1f + 1.1f) % 1.1f - 0.05f) * h
            val rot = sh.rot + sh.spin * t + sin(t * 0.8f + sh.ph) * 0.15f * (0.5f + s.bass)
            val cr = cos(rot); val sr = sin(rot)
            val pts: FloatArray
            if (sh.kind == 0) {
                val len = size * h * 2.2f; val n = 40
                pts = FloatArray((n + 1) * 4)
                for (k in 0..n) {
                    val u = k.toFloat() / n
                    val sway = sin(u * 3 + t * 1.4f + sh.ph) * u * len * (0.08f + s.bass * 0.18f)
                    var wd = size * h * 0.42f * sin(PI.toFloat() * min(1f, u * 1.05f)).coerceAtLeast(0f).pow(0.7f) * (0.55f + 0.45f * abs(sin(u * sh.lobes * PI.toFloat())))
                    wd *= 1 + 0.04f * sh.jit[k]
                    val py = -u * len + len / 2
                    for ((idx, px) in listOf(k to sway - wd, (2 * n + 1 - k) to sway + wd)) {
                        pts[idx * 2] = cx + px * cr - py * sr; pts[idx * 2 + 1] = cy + px * sr + py * cr
                    }
                }
            } else {
                val n = 120; pts = FloatArray(n * 2)
                for (k in 0 until n) {
                    val th = k * 2 * PI.toFloat() / n
                    val f = if (sh.kind == 1) 0.45f + 0.55f * abs(cos(th * sh.lobes / 2)).pow(1.6f)
                    else 0.75f + 0.22f * sin(th * 3 + sh.ph) + 0.12f * sin(th * sh.lobes + t * 0.6f)
                    val r = size * h * (if (sh.kind == 1) 0.8f else 0.75f) * f * (1 + 0.025f * sh.jit[k])
                    pts[k * 2] = cx + cos(th + rot) * r; pts[k * 2 + 1] = cy + sin(th + rot) * r
                }
            }
            poly(c, pts, sh.col)
        }
    }
}

// ------------------------------------------------------------------------------------------------ 10. Méduses

private class Jellyfish : Drawn(2560f, 1440f) {
    val rnd = Random(41)
    val jcols = intArrayOf(rgb(255, 120, 220), rgb(120, 220, 255), rgb(190, 140, 255), rgb(120, 255, 210))
    class J(val x: Float, var y: Float, val r: Float, val col: Int, val ph: Float, val bp: Float, val sp: Float, val depth: Float)
    /** Vues de loin : nombreuses et petites, sur plusieurs plans (les lointaines plus pâles, plus lentes). */
    val jellies = List(20) { i ->
        val d = 0.35f + 0.65f * rnd.nextFloat()
        J(rnd.nextFloat(), rnd.nextFloat() * 1.3f, (0.03f + rnd.nextFloat() * 0.035f) * d, jcols[rnd.nextInt(4)], rnd.nextFloat() * 6.28f, rnd.nextFloat() * 0.6f,
            (0.012f + rnd.nextFloat() * 0.018f) * (0.5f + 0.5f * d), d)
    }.sortedBy { it.depth }
    val plank = Array(120) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat() * 6.28f) }
    val sea = vgrad(0f, h, 0f to rgb(10, 60, 110), 1f to rgb(2, 8, 26))

    override fun scene(c: Canvas, s: Snd) {
        val t = s.t
        fill.color = Color.WHITE; fill.shader = sea; c.drawRect(0f, 0f, w, h, fill); fill.shader = null
        for (k in 0 until 6) {
            val x0 = w * (0.1f + k * 0.17f) + sin(t * 0.2f + k) * w * 0.04f; val ww = w * 0.03f
            poly(c, floatArrayOf(x0 - ww, 0f, x0 + ww, 0f, x0 + ww * 4 + w * 0.1f, h, x0 - ww * 2 + w * 0.1f, h), rgb(150, 220, 255, 10))
        }
        for (pl in plank) {
            val a = 60 + 120 * max(0f, sin(t * 1.5f + pl[2] * 7)) * (0.5f + s.level)
            circ(c, (pl[0] + 0.01f * sin(t * 0.3f + pl[2])) * w, (((pl[1] - t * 0.01f) % 1f + 1f) % 1f) * h, 3f, rgb(200, 255, 240, min(255f, a).toInt()))
        }
        for (j in jellies) {
            val b = s.band(j.bp)
            val beat = 0.5f + 0.5f * sin(t * 2.4f + j.ph)
            val squeeze = beat * 0.18f + s.kick * 0.15f + b * 0.12f
            j.y -= (j.sp * (0.4f + squeeze * 3)) / 25f
            if (j.y < -0.2f) j.y += 1.4f
            val cx = (j.x + 0.03f * sin(t * 0.4f + j.ph)) * w; val cy = j.y * h
            val r = j.r * h; val rw = r * (1 - squeeze * 0.35f); val rh = r * (0.75f + squeeze * 0.25f)
            val glow = (0.55f + b * 0.6f + s.pulse * 0.2f) * (0.45f + 0.55f * j.depth)
            line.strokeWidth = 2f + 2f * j.depth
            for (k in 0 until 7) {
                val ox = (k / 6f - 0.5f) * rw * 1.5f
                val pts = FloatArray(32) { i -> val u = (i / 2) / 15f; if (i % 2 == 0) cx + ox + sin(u * 5 + t * 2.2f + k + j.ph) * r * 0.18f * u else cy + rh * 0.2f + u * r * (2.2f + 0.4f * sin(t + k)) }
                poly(c, pts, withA(j.col, (110 * min(1f, glow)).toInt()), false, 2f + 2f * j.depth)
            }
            for (k in 6 downTo 1) { val rr = 1 + k * 0.22f; oval(c, cx - rw * rr, cy - rh * rr, cx + rw * rr, cy + rh * 0.35f * rr, withA(j.col, (8 * glow).toInt())) }
            rect.set(cx - rw, cy - rh, cx + rw, cy + rh)
            fill.color = withA(j.col, (90 * min(1f, glow)).toInt()); c.drawArc(rect, 180f, 180f, false, fill)
            line.color = rgb(min(255, Color.red(j.col) + 60), min(255, Color.green(j.col) + 60), min(255, Color.blue(j.col) + 60), (230 * (0.5f + 0.5f * j.depth)).toInt()); line.strokeWidth = 2f + 4f * j.depth
            c.drawArc(rect, 180f, 180f, false, line)
            oval(c, cx - rw * 0.35f, cy - rh * 0.55f, cx + rw * 0.35f, cy - rh * 0.1f, rgb(255, 255, 255, (70 * min(1f, glow)).toInt()))
        }
        line.strokeWidth = 3f
        for (k in 0 until 18) {
            val bx = ((k * 0.137f + 0.02f * sin(t + k)) % 1f) * w
            val by = h - ((t * (0.05f + k % 4 * 0.02f) + k * 0.31f) % 1.1f) * h
            line.color = rgb(200, 240, 255, 150); c.drawCircle(bx, by, 5f + (k % 3) * 4, line)
        }
    }
}

/** Petit utilitaire pour les scènes (racine carrée sûre). */
internal fun sqrtp(v: Float) = sqrt(max(0f, v))
