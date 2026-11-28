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
        Visualizer.Style.PIXEL_CITY -> PixelCity()
        Visualizer.Style.DISCO -> Disco()
        Visualizer.Style.MEMPHIS -> Memphis()
        Visualizer.Style.NEONS -> Neons()
        Visualizer.Style.JAPAN_SEA -> JapanSea()
        Visualizer.Style.CUTOUTS -> Cutouts()
        Visualizer.Style.HIFI -> Hifi()
        Visualizer.Style.FIREFLIES -> Fireflies()
        Visualizer.Style.JELLYFISH -> Jellyfish()
        Visualizer.Style.CLOUDS -> Clouds()
        Visualizer.Style.POMPOMS -> Pompoms()
        Visualizer.Style.SLIMES -> Slimes()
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

// ------------------------------------------------------------------------------------------------ 2. Ville en pixels

/** Ville 8 bits : immeubles en égaliseur, fenêtres qui s'allument, étoile filante sur les battements, voitures. */
private class PixelCity : Scene() {
    val pw = 320; val ph = 180
    val bmp: Bitmap = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
    val bc = Canvas(bmp)
    val p = Paint() // sans lissage : de vrais pixels
    val up = Paint() // agrandissement sans filtre
    val dst = RectF(0f, 0f, OUT_W, OUT_H)
    val sky = intArrayOf(rgb(14, 12, 40), rgb(22, 18, 60), rgb(36, 24, 84), rgb(60, 32, 104), rgb(96, 44, 120), rgb(140, 60, 128))
    val rnd = Random(9)
    val stars = Array(70) { floatArrayOf(rnd.nextInt(pw).toFloat(), rnd.nextInt((ph * 0.55f).toInt()).toFloat(), rnd.nextFloat()) }
    val win = intArrayOf(rgb(255, 214, 102), rgb(255, 170, 80), rgb(130, 220, 255), rgb(255, 120, 200))
    class B(val x: Int, val w: Int, val hgt: Float, val seed: Float, val roof: Int)
    fun build(seed: Long, wmin: Int, wmax: Int): List<B> {
        val r = Random(seed); val out = ArrayList<B>(); var x = -4
        while (x < pw + 4) { val w = wmin + r.nextInt(wmax - wmin + 1); out += B(x, w, 0.3f + 0.7f * r.nextFloat(), r.nextFloat(), r.nextInt(4)); x += w + r.nextInt(3) }
        return out
    }
    val far = build(3, 10, 18); val near = build(8, 14, 26)
    var shoot: IntArray? = null

    fun rect(x0: Int, y0: Int, x1: Int, y1: Int, col: Int) { p.color = col; bc.drawRect(x0.toFloat(), y0.toFloat(), (x1 + 1).toFloat(), (y1 + 1).toFloat(), p) }
    fun frac(v: Double) = (v - floor(v)).toFloat()

    override fun draw(c: Canvas, s: Snd): Boolean {
        val t = s.t
        val bh = (ph * 0.75f / sky.size).toInt() + 1
        bc.drawColor(sky.last())
        for ((i, col) in sky.withIndex()) rect(0, i * bh, pw, (i + 1) * bh, col)
        for (st in stars) if (sin(t * 3 + st[2] * 30) > -0.3f) rect(st[0].toInt(), st[1].toInt(), st[0].toInt(), st[1].toInt(), rgb(255, 255, 220))
        p.isAntiAlias = false
        p.color = rgb(250, 240, 200); bc.drawOval(250f, 18f, 273f, 41f, p)
        p.color = sky[1]; bc.drawOval(244f, 14f, 267f, 37f, p)
        if (shoot == null && s.kick > 0.6f) shoot = intArrayOf(40 + rnd.nextInt(180), 5 + rnd.nextInt(35), 0)
        shoot?.let { sh ->
            for (j in 0 until 10) { val x = sh[0] + sh[2] * 4 - j; val y = sh[1] + sh[2] * 2 - j / 2; rect(x, y, x, y, if (j < 3) rgb(255, 255, 255) else rgb(180, 180, 255)) }
            sh[2]++; if (sh[2] > 23) shoot = null
        }
        val ground = ph - 22
        for ((layer, bl) in listOf(far, near).withIndex()) {
            val col = if (layer == 0) rgb(34, 26, 70) else rgb(16, 14, 34)
            val amp = if (layer == 0) 30 else 44; val base = if (layer == 0) 38 else 24
            for (b in bl) {
                val pos = ((b.x + b.w / 2f) / pw).coerceIn(0f, 1f)
                val lv = s.band(if (layer == 1) abs(pos - 0.5f) * 1.8f else pos)
                val hh = (base + b.hgt * amp + lv * (if (layer == 1) 26 else 18)).toInt()
                val top = ground - hh
                rect(b.x, top, b.x + b.w, ground, col)
                if (b.roof == 1) rect(b.x + b.w / 2 - 1, top - 6, b.x + b.w / 2, top, col)
                if (b.roof == 2) { val pa = Path(); pa.moveTo(b.x.toFloat(), top.toFloat()); pa.lineTo(b.x + b.w / 2f, top - 5f); pa.lineTo((b.x + b.w).toFloat(), top.toFloat()); pa.close(); p.color = col; bc.drawPath(pa, p) }
                val wc = win[(b.seed * 4).toInt() % 4]
                var wy = top + 3
                while (wy < ground - 3) {
                    var wx = b.x + 2
                    while (wx < b.x + b.w - 2) {
                        val hsh = frac(sin(wx * 12.9 + wy * 78.2 + b.seed * 100.0) * 43758.5)
                        if (hsh < 0.25f + lv * 0.75f && sin(t * 0.7f + hsh * 50) > -0.6f) rect(wx, wy, wx + 1, wy + 1, if (layer == 1) wc else scaleC(wc, 0.6f))
                        wx += 3
                    }
                    wy += 4
                }
            }
        }
        rect(0, ground, pw, ph, rgb(24, 22, 30))
        var x = 0
        while (x < pw) { val xx = Math.floorMod(x - (t * 40).toInt(), pw); rect(xx, ground + 10, xx + 5, ground + 10, rgb(200, 190, 120)); x += 12 }
        for (k in 0 until 4) {
            val cx = ((k * 97 + t * (60 + 25 * k) * (1 + s.bass)) % (pw + 40) - 20).toInt()
            rect(cx, ground + 4, cx + 10, ground + 7, rgb(90, 90, 140)); rect(cx + 10, ground + 5, cx + 10, ground + 5, rgb(255, 255, 200)); rect(cx, ground + 5, cx, ground + 5, rgb(255, 60, 60))
        }
        for (k in 0 until 3) {
            val cx = (pw - ((k * 131 + t * (50 + 30 * k) * (1 + s.bass)) % (pw + 40) - 20)).toInt()
            rect(cx, ground + 13, cx + 10, ground + 16, rgb(140, 60, 90)); rect(cx, ground + 14, cx, ground + 14, rgb(255, 255, 200)); rect(cx + 10, ground + 14, cx + 10, ground + 14, rgb(255, 60, 60))
        }
        c.drawBitmap(bmp, null, dst, up)
        return true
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

// ------------------------------------------------------------------------------------------------ 5. Néons

private class Neons : Drawn(2560f, 1440f) {
    val wall: Bitmap = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888).also { bm ->
        val cv = Canvas(bm); cv.scale(0.5f, 0.5f); val r = Random(77); val p = Paint()
        cv.drawColor(rgb(20, 16, 20))
        val bw = 120; val bh = 46
        for (row in 0..(1440 / bh)) {
            val off = if (row % 2 == 1) bw / 2 else 0
            for (col in -1..(2560 / bw + 1)) {
                val x = col * bw + off; val y = row * bh; val v = r.nextInt(13) - 6
                p.color = rgb(44 + v, 26 + v / 2, 30 + v / 2); cv.drawRect(x + 4f, y + 4f, x + bw - 4f, y + bh - 4f, p)
            }
        }
    }
    val src = RectF(0f, 0f, w, h)
    class Sign(val kind: String, val x: Float, val y: Float, val sz: Float, val col: Int, val bp: Float, val glitchy: Boolean)
    val signs = listOf(Sign("heart", 0.18f, 0.32f, 0.17f, rgb(255, 60, 150), 0.05f, false), Sign("bolt", 0.42f, 0.30f, 0.16f, rgb(255, 220, 60), 0.25f, true),
        Sign("note", 0.66f, 0.33f, 0.15f, rgb(60, 220, 255), 0.45f, false), Sign("star", 0.86f, 0.30f, 0.13f, rgb(190, 90, 255), 0.65f, false),
        Sign("wave", 0.30f, 0.74f, 0.13f, rgb(80, 255, 160), 0.15f, false), Sign("ring", 0.72f, 0.74f, 0.12f, rgb(255, 130, 60), 0.85f, false))

    fun shapes(k: String, cx: Float, cy: Float, s: Float, t: Float, b: Float): List<FloatArray> = when (k) {
        "heart" -> listOf(FloatArray(162) { i -> val a = (i / 2) * 2 * PI.toFloat() / 80; if (i % 2 == 0) cx + s * 0.95f * sin(a).pow(3) else cy + s * 0.1f - s * 0.95f * (13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a)) / 16 })
        "bolt" -> listOf(floatArrayOf(0.2f, -1f, -0.45f, 0.1f, 0.05f, 0.1f, -0.2f, 1f, 0.5f, -0.2f, 0f, -0.2f, 0.2f, -1f).let { a -> FloatArray(a.size) { i -> if (i % 2 == 0) cx + a[i] * s else cy + a[i] * s } })
        "star" -> listOf(FloatArray(24) { i -> val k2 = (i / 2) % 10; val ang = -PI.toFloat() / 2 + k2 * PI.toFloat() / 5; val rr = s * (if (k2 % 2 == 0) 1f else 0.45f); if (i % 2 == 0) cx + cos(ang) * rr else cy + sin(ang) * rr })
        "wave" -> listOf(FloatArray(82) { i -> val j = i / 2; if (i % 2 == 0) cx + (j / 40f - 0.5f) * s * 3 else cy + sin(j / 40f * 4 * PI.toFloat() + t * 3) * s * 0.35f })
        "ring" -> { val rr = s * (0.8f + b * 0.15f); listOf(FloatArray(122) { i -> val a = (i / 2) * 2 * PI.toFloat() / 60; if (i % 2 == 0) cx + cos(a) * rr else cy + sin(a) * rr }) }
        else -> {
            val out = ArrayList<FloatArray>()
            out += floatArrayOf(cx - s * 0.45f, cy + s * 0.55f, cx - s * 0.45f, cy - s * 0.7f, cx + s * 0.55f, cy - s * 0.9f, cx + s * 0.55f, cy + s * 0.35f)
            for ((hx, hy) in listOf(cx - s * 0.62f to cy + s * 0.6f, cx + s * 0.38f to cy + s * 0.4f))
                out += FloatArray(62) { i -> val a = (i / 2) * 2 * PI.toFloat() / 30; if (i % 2 == 0) hx + cos(a) * s * 0.2f else hy + sin(a) * s * 0.14f }
            out
        }
    }

    var chase = 0
    var prevHit = 0f

    override fun scene(c: Canvas, s: Snd) {
        val t = s.t
        if (s.hit > 0.9f && prevHit <= 0.9f) chase = (chase + 1) % signs.size
        prevHit = s.hit
        c.drawBitmap(wall, null, src, null)
        for ((idx, sg) in signs.withIndex()) {
            val cx = sg.x * w + sin(t * 0.5f + idx * 1.7f) * 6; val cy = sg.y * h + cos(t * 0.4f + idx) * 5
            val sz = sg.sz * h * (1 + (if (idx == chase) s.hit * 0.08f else 0f))
            val b = s.band(sg.bp)
            var on = 0.12f + b * 0.95f + (if (idx == chase) s.hit * 0.9f else 0f)
            if (sg.glitchy && sin(t * 13.7f) * sin(t * 3.1f) > 0.82f) on *= 0.15f
            on = min(1f, on)
            for (k in 8 downTo 1) { val rr = sz * (0.6f + k * 0.28f); oval(c, cx - rr * 1.3f, cy - rr, cx + rr * 1.3f, cy + rr, withA(sg.col, (7 * on).toInt())) }
            val core = rgbf(Color.red(sg.col) * (0.5f + 0.5f * on) + 127.5f * on, Color.green(sg.col) * (0.5f + 0.5f * on) + 127.5f * on, Color.blue(sg.col) * (0.5f + 0.5f * on) + 127.5f * on)
            for (pts in shapes(sg.kind, cx, cy, sz, t, b)) {
                poly(c, pts, withA(sg.col, (40 * on).toInt()), false, 40f)
                poly(c, pts, withA(sg.col, (110 * on).toInt()), false, 18f)
                poly(c, pts, withA(core, (120 + 135 * on).toInt()), false, 7f)
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ 6. Mer japonaise

private class JapanSea : Drawn(2560f, 1440f) {
    val hor = (h * 0.42f).toInt().toFloat()
    val paper = rgb(241, 232, 212); val indigo = rgb(28, 44, 96); val blue = rgb(64, 112, 172); val skyBlue = rgb(120, 160, 205)
    val gold = rgb(214, 166, 64); val red = rgb(204, 52, 44)
    val rnd = Random(7)
    val clouds = Array(5) { floatArrayOf(rnd.nextFloat(), 0.08f + rnd.nextFloat() * 0.22f, 0.10f + rnd.nextFloat() * 0.12f, 0.004f + rnd.nextFloat() * 0.008f) }

    override fun scene(c: Canvas, s: Snd) {
        val t = s.t
        c.drawColor(paper)
        val sx = w * 0.72f; val sy = hor - h * 0.15f
        val r = h * 0.12f * (1 + s.bass * 0.05f + s.pulse * 0.04f)
        for (k in 6 downTo 1) circ(c, sx, sy, r * (1 + k * 0.08f), withA(red, 10))
        circ(c, sx, sy, r, red)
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
            val amp = (6 + 40 * z) * (0.4f + s.bass * 1.2f + s.pulse * 0.4f)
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

// ------------------------------------------------------------------------------------------------ 8. Hi-fi rétro

private class Hifi : Drawn(2560f, 1440f) {
    override val beatZoom = 0.006f
    val wood: Bitmap = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888).also { bm ->
        val cv = Canvas(bm); cv.scale(0.25f, 0.25f); val r = Random(5); val p = Paint().apply { strokeWidth = 3f }
        var y = 0
        while (y < 1440) { val v = (14 * sin(y * 0.031f) + 8 * sin(y * 0.173f + 1) + r.nextInt(9) - 4).toInt(); p.color = rgb(96 + v, 58 + v / 2, 32 + v / 3); cv.drawLine(0f, y.toFloat(), 2560f, y.toFloat(), p); y += 3 }
    }
    val src = RectF(0f, 0f, w, h)
    var rot = 0f
    val needles = FloatArray(2); val peaks = FloatArray(16)
    val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 40f; typeface = android.graphics.Typeface.DEFAULT_BOLD; color = rgb(60, 44, 30) }

    fun vu(c: Canvas, x0: Float, y0: Float, vw: Float, vh: Float, v: Float) {
        fill.color = rgb(30, 26, 24); rect.set(x0 - 10, y0 - 10, x0 + vw + 10, y0 + vh + 10); c.drawRoundRect(rect, 18f, 18f, fill)
        fill.color = rgb(250, 214, 140); rect.set(x0, y0, x0 + vw, y0 + vh); c.drawRoundRect(rect, 12f, 12f, fill)
        for (k in 6 downTo 1) { val rr = k / 6f; oval(c, x0 + vw / 2 - vw * 0.5f * rr, y0 + vh * 0.9f - vh * 0.9f * rr, x0 + vw / 2 + vw * 0.5f * rr, y0 + vh * 0.9f + vh * 0.4f * rr, rgb(255, 236, 180, 30)) }
        val cx = x0 + vw / 2; val cy = y0 + vh * 1.05f; val r = vh * 0.82f
        line.strokeCap = Paint.Cap.BUTT
        for (i in 0..20) {
            val a = Math.toRadians(-145.0 + i * 5.5).toFloat(); val r1 = r * (if (i % 5 != 0) 0.86f else 0.8f)
            seg(c, cx + cos(a) * r1, cy + sin(a) * r1, cx + cos(a) * r, cy + sin(a) * r, if (i > 14) rgb(200, 30, 30) else rgb(40, 30, 24), if (i % 5 == 0) 5f else 3f)
        }
        rect.set(cx - r, cy - r, cx + r, cy + r)
        line.color = rgb(40, 30, 24); line.strokeWidth = 3f; c.drawArc(rect, -145f, 110f, false, line)
        line.color = rgb(200, 30, 30); line.strokeWidth = 9f; c.drawArc(rect, -62f, 27f, false, line)
        line.strokeCap = Paint.Cap.ROUND
        c.drawText("VU", x0 + vw / 2 - 26, y0 + vh * 0.62f, txt)
        val a = Math.toRadians(-145.0 + 110 * v).toFloat()
        seg(c, cx, cy, cx + cos(a) * r * 0.98f, cy + sin(a) * r * 0.98f, rgb(20, 16, 14), 5f)
        circ(c, cx, cy, 16f, rgb(30, 26, 24))
    }

    override fun scene(c: Canvas, s: Snd) {
        c.drawBitmap(wood, null, src, null)
        val px = w * 0.25f; val py = h * 0.52f; val pr = h * 0.36f
        fill.color = rgb(26, 24, 26); rect.set(px - pr * 1.25f, py - pr * 1.2f, px + pr * 1.35f, py + pr * 1.2f); c.drawRoundRect(rect, 30f, 30f, fill)
        circ(c, px, py, pr * 1.04f, rgb(70, 70, 74)); circ(c, px, py, pr, rgb(14, 14, 16))
        for (k in 0 until 28) { line.color = if (k % 2 == 1) rgb(34, 34, 38) else rgb(22, 22, 26); line.strokeWidth = 3f; c.drawCircle(px, py, pr * (0.4f + 0.58f * k / 28), line) }
        rect.set(px - pr, py - pr, px + pr, py + pr); fill.color = rgb(255, 255, 255, 22)
        c.drawArc(rect, -60f, 25f, true, fill); c.drawArc(rect, 120f, 25f, true, fill)
        rot += (33.3f / 60) * 2 * PI.toFloat() / 25f
        val lr = pr * 0.34f
        circ(c, px, py, lr, hsvC(s.hue, 0.6f, 0.9f))
        line.color = rgb(255, 255, 255, 180); line.strokeWidth = 8f
        rect.set(px - lr * 0.75f, py - lr * 0.75f, px + lr * 0.75f, py + lr * 0.75f)
        for (k in 0 until 3) c.drawArc(rect, Math.toDegrees((rot + k * 2.1f).toDouble()).toFloat(), 50f, false, line)
        circ(c, px, py, 10f, rgb(200, 200, 200))
        val ax = px + pr * 1.15f; val ay = py - pr * 0.95f
        circ(c, ax, ay, 34f, rgb(150, 150, 156))
        val hx = px + pr * 0.55f; val hy = py + pr * 0.35f
        poly(c, floatArrayOf(ax, ay, ax + 10, ay + pr * 0.9f, hx, hy), rgb(190, 190, 196), false, 14f)
        fill.color = rgb(60, 60, 66); c.drawRect(hx - 24, hy - 14, hx + 18, hy + 22, fill)
        val ax0 = w * 0.52f; val ay0 = h * 0.14f; val ax1 = w * 0.97f; val ay1 = h * 0.86f
        fill.color = rgb(186, 188, 192); rect.set(ax0, ay0, ax1, ay1); c.drawRoundRect(rect, 24f, 24f, fill)
        var y = ay0 + 10
        line.strokeCap = Paint.Cap.BUTT
        while (y < ay1 - 10) { seg(c, ax0 + 10, y, ax1 - 10, y, rgb(176, 178, 184), 2f); y += 6 }
        line.strokeCap = Paint.Cap.ROUND
        val lo = min(1f, s.bass * 1.1f + s.pulse * 0.2f)
        var hi = 0f; for (i in 0 until 8) hi += s.band(0.5f + i * 0.05f); hi = min(1f, hi / 8 * 1.2f)
        needles[0] += (lo - needles[0]) * 0.25f; needles[1] += (hi - needles[1]) * 0.25f
        val vw = (ax1 - ax0 - 120) / 2
        vu(c, ax0 + 40, ay0 + 40, vw, h * 0.26f, needles[0]); vu(c, ax0 + 80 + vw, ay0 + 40, vw, h * 0.26f, needles[1])
        val bx0 = ax0 + 40; val by1 = ay1 - 50; val cols = 16; val segs = 12
        val cw = (ax1 - ax0 - 80) / cols; val sh = h * 0.30f / segs
        fill.color = rgb(20, 20, 24); c.drawRect(bx0 - 10, by1 - sh * segs - 14, ax1 - 30, by1 + 10, fill)
        for (col in 0 until cols) {
            val v = s.band(col / (cols - 1f))
            peaks[col] = max(v, peaks[col] - 0.015f)
            for (sg in 0 until segs) {
                val lit = v >= (sg + 1f) / segs; val pk = abs(peaks[col] - (sg + 1f) / segs) < 0.5f / segs
                val cc = if (sg < 8) rgb(60, 230, 90) else if (sg < 10) rgb(250, 210, 50) else rgb(250, 60, 50)
                val x = bx0 + col * cw; val yy = by1 - (sg + 1) * sh
                fill.color = scaleC(cc, if (lit || pk) 1f else 0.12f); c.drawRect(x + 3, yy + 3, x + cw - 3, yy + sh - 3, fill)
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ 9. Lucioles

private class Fireflies : Drawn(2560f, 1440f) {
    val rnd = Random(17)
    class Fly(val x: Float, val y: Float, val ph: Float, val sp: Float, val bp: Float, val sz: Float)
    val flies = List(110) { Fly(rnd.nextFloat(), 0.25f + rnd.nextFloat() * 0.65f, rnd.nextFloat() * 6.28f, 0.02f + rnd.nextFloat() * 0.04f, rnd.nextFloat(), 0.7f + rnd.nextFloat() * 0.7f) }
    val grassCols = intArrayOf(rgb(18, 46, 40), rgb(14, 36, 34), rgb(24, 58, 46))
    val grass = Array(260) { floatArrayOf(-0.02f + rnd.nextFloat() * 1.04f, 0.10f + rnd.nextFloat() * 0.2f, rnd.nextFloat() * 6.28f, rnd.nextInt(3).toFloat()) }
    val trees = Array(9) { floatArrayOf(rnd.nextFloat(), 0.12f + rnd.nextFloat() * 0.1f, 0.05f + rnd.nextFloat() * 0.04f) }
    val sky = vgrad(0f, h, 0f to rgb(8, 12, 34), 1f to rgb(26, 44, 60))

    fun drawFlies(c: Canvas, s: Snd, front: Boolean) {
        val t = s.t
        for (f in flies) {
            if ((f.y > 0.7f) != front) continue
            val x = ((f.x + sin(t * f.sp * 6 + f.ph) * 0.04f + t * f.sp * 0.15f) % 1f) * w
            val y = (f.y + sin(t * f.sp * 9 + f.ph * 2) * 0.03f) * h
            val glow = min(1f, max(0f, sin(t * 2.2f + f.ph * 5)) * 0.4f + s.band(f.bp) * 0.9f + s.kick * 0.3f)
            if (glow < 0.05f) continue
            val r = 7.5f * f.sz * 2
            for (k in 5 downTo 1) circ(c, x, y, r * (1 + k * 1.1f), rgb(200, 255, 120, (10 * glow).toInt()))
            circ(c, x, y, r, rgb(240, 255, 170, (240 * glow).toInt()))
        }
    }

    override fun scene(c: Canvas, s: Snd) {
        val t = s.t
        fill.color = Color.WHITE; fill.shader = sky; c.drawRect(0f, 0f, w, h, fill); fill.shader = null
        val mx = w * 0.18f; val my = h * 0.18f
        for (k in 10 downTo 1) circ(c, mx, my, h * 0.05f * (1 + k * 0.25f), rgb(220, 230, 255, 6))
        circ(c, mx, my, h * 0.05f, rgb(240, 240, 225))
        val hor = h * 0.62f
        for (tr in trees) { val cx = tr[0] * w; oval(c, cx - tr[2] * w, hor - tr[1] * h, cx + tr[2] * w, hor + tr[1] * h * 0.3f, rgb(12, 24, 30)) }
        fill.color = rgb(12, 26, 28); c.drawRect(0f, hor, w, h, fill)
        drawFlies(c, s, false)
        for (g in grass) {
            val bx = g[0] * w; val len = g[1] * h
            val bend = (sin(t * 1.1f + g[2] + g[0] * 3) * 0.5f + 0.5f) * (0.15f + s.bass * 0.45f) * len
            val pts = FloatArray(14) { i -> val u = (i / 2) / 6f; if (i % 2 == 0) bx + bend * u * u else h - u * len }
            poly(c, pts, grassCols[g[3].toInt()], false, 6f)
        }
        drawFlies(c, s, true)
    }
}

// ------------------------------------------------------------------------------------------------ 10. Méduses

private class Jellyfish : Drawn(2560f, 1440f) {
    val rnd = Random(41)
    val jcols = intArrayOf(rgb(255, 120, 220), rgb(120, 220, 255), rgb(190, 140, 255), rgb(120, 255, 210))
    class J(val x: Float, var y: Float, val r: Float, val col: Int, val ph: Float, val bp: Float, val sp: Float)
    val jellies = List(9) { i -> J(0.08f + i * 0.105f + (rnd.nextFloat() - 0.5f) * 0.06f, 0.15f + rnd.nextFloat() * 0.95f, 0.07f + rnd.nextFloat() * 0.07f, jcols[rnd.nextInt(4)], rnd.nextFloat() * 6.28f, rnd.nextFloat() * 0.6f, 0.012f + rnd.nextFloat() * 0.018f) }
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
            if (j.y < -0.3f) j.y += 1.6f
            val cx = (j.x + 0.03f * sin(t * 0.4f + j.ph)) * w; val cy = j.y * h
            val r = j.r * h; val rw = r * (1 - squeeze * 0.35f); val rh = r * (0.75f + squeeze * 0.25f)
            val glow = 0.55f + b * 0.6f + s.pulse * 0.2f
            for (k in 0 until 7) {
                val ox = (k / 6f - 0.5f) * rw * 1.5f
                val pts = FloatArray(32) { i -> val u = (i / 2) / 15f; if (i % 2 == 0) cx + ox + sin(u * 5 + t * 2.2f + k + j.ph) * r * 0.18f * u else cy + rh * 0.2f + u * r * (2.2f + 0.4f * sin(t + k)) }
                poly(c, pts, withA(j.col, (110 * min(1f, glow)).toInt()), false, 4f)
            }
            for (k in 6 downTo 1) { val rr = 1 + k * 0.22f; oval(c, cx - rw * rr, cy - rh * rr, cx + rw * rr, cy + rh * 0.35f * rr, withA(j.col, (8 * glow).toInt())) }
            rect.set(cx - rw, cy - rh, cx + rw, cy + rh)
            fill.color = withA(j.col, (90 * min(1f, glow)).toInt()); c.drawArc(rect, 180f, 180f, false, fill)
            line.color = rgb(min(255, Color.red(j.col) + 60), min(255, Color.green(j.col) + 60), min(255, Color.blue(j.col) + 60), 230); line.strokeWidth = 6f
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

// ------------------------------------------------------------------------------------------------ 11. Nuages barbe à papa

/** Nuages moelleux pastel : chaque nuage est préparé une fois (avec son flou), puis glisse, gonfle et rebondit. */
private class Clouds : Drawn(1280f, 720f) {
    val rnd = Random(12)
    val sky = vgrad(0f, h, 0f to rgb(255, 196, 222), 0.55f to rgb(214, 190, 255), 1f to rgb(255, 222, 196))
    class Cl(val layer: Int, val x: Float, val y: Float, val size: Float, val bmp: Bitmap, val ox: Float, val oy: Float, val base: Float, val bp: Float, val ph: Float)
    val clouds: List<Cl>
    val bp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    val rainbow = intArrayOf(rgb(255, 150, 150), rgb(255, 210, 140), rgb(255, 250, 160), rgb(170, 240, 170), rgb(160, 200, 255), rgb(200, 170, 255))
    val spark = Array(40) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat() * 6.28f) }

    init {
        val tints = intArrayOf(rgb(255, 255, 255), rgb(255, 236, 246), rgb(246, 238, 255))
        val list = ArrayList<Cl>()
        for (layer in 0 until 3) for (k in 0 until 4) {
            val r = Random((layer * 10 + k).toLong())
            val n = 6 + r.nextInt(4)
            val puffs = List(n) { i -> val u = i / (n - 1f) - 0.5f; floatArrayOf(u * 2.2f + (r.nextFloat() - 0.5f) * 0.3f, -abs(cos(u * 2.6f)) * 0.55f + (r.nextFloat() - 0.5f) * 0.2f, 0.45f + r.nextFloat() * 0.35f) }
            val size = (0.05f + layer * 0.03f) * (0.85f + rnd.nextFloat() * 0.35f)
            val sz = size * h * 1.6f
            val blur = 3f + (2 - layer) * 2
            val bw = (sz * 4.6f + blur * 6).toInt(); val bh = (sz * 3.2f + blur * 6).toInt()
            val bm = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val cv = Canvas(bm); val ox = bw / 2f; val oy = bh * 0.62f
            val pp = Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL) }
            val tint = tints[rnd.nextInt(3)]
            for (pf in puffs) { val rr = pf[2] * sz; pp.color = rgb(206, 170, 230); cv.drawOval(ox + pf[0] * sz - rr, oy + pf[1] * sz - rr + rr * 0.18f, ox + pf[0] * sz + rr, oy + pf[1] * sz + rr + rr * 0.18f, pp) }
            for (pf in puffs) { val rr = pf[2] * sz; pp.color = tint; cv.drawOval(ox + pf[0] * sz - rr, oy + pf[1] * sz - rr, ox + pf[0] * sz + rr, oy + pf[1] * sz + rr * 0.92f, pp) }
            val hp = Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(blur + 6, BlurMaskFilter.Blur.NORMAL); color = rgb(255, 255, 255, 150) }
            for (pf in puffs) { val rr = pf[2] * sz * 0.55f; val cx = ox + pf[0] * sz - pf[2] * sz * 0.2f; val cy = oy + pf[1] * sz - pf[2] * sz * 0.25f; cv.drawOval(cx - rr, cy - rr, cx + rr, cy + rr, hp) }
            list += Cl(layer, rnd.nextFloat() * 1.3f, 0.22f + layer * 0.24f + (rnd.nextFloat() - 0.5f) * 0.12f, size, bm, ox, oy, sz, rnd.nextFloat() * 0.8f, rnd.nextFloat() * 6.28f)
        }
        clouds = list
    }

    override fun scene(c: Canvas, s: Snd) {
        val t = s.t
        fill.color = Color.WHITE; fill.shader = sky; c.drawRect(0f, 0f, w, h, fill); fill.shader = null
        line.strokeCap = Paint.Cap.BUTT
        for ((i, col) in rainbow.withIndex()) {
            val rr = h * (0.95f - i * 0.035f); rect.set(w * 0.7f - rr, h * 1.05f - rr, w * 0.7f + rr, h * 1.05f + rr)
            line.color = withA(col, 70); line.strokeWidth = h * 0.035f; c.drawArc(rect, 200f, 130f, false, line)
        }
        line.strokeCap = Paint.Cap.ROUND
        for (layer in 0 until 3) for (cl in clouds) {
            if (cl.layer != layer) continue
            val b = s.band(cl.bp)
            val x = ((cl.x + t * (0.008f + layer * 0.01f)) % 1.4f - 0.2f) * w
            val y = cl.y * h - s.kick * 14 * (layer + 1) * 0.5f - sin(t * 1.3f + cl.ph) * 6
            val k = 1 + b * 0.25f + s.pulse * 0.06f
            rect.set(x - cl.ox * k, y - cl.oy * k, x + (cl.bmp.width - cl.ox) * k, y + (cl.bmp.height - cl.oy) * k)
            c.drawBitmap(cl.bmp, null, rect, bp)
        }
        line.strokeWidth = 2f
        for (sp in spark) {
            val a = max(0f, sin(t * 2.5f + sp[2] * 4)) * (0.4f + s.level); if (a < 0.1f) continue
            val cx = sp[0] * w; val cy = sp[1] * h * 0.9f; val r = 4 + 6 * a
            line.color = rgb(255, 255, 255, (220 * min(1f, a)).toInt())
            c.drawLine(cx - r, cy, cx + r, cy, line); c.drawLine(cx, cy - r, cx, cy + r, line)
        }
    }
}

// ------------------------------------------------------------------------------------------------ 12. Pompons

/** Boules de poils pastel préparées une fois (poils flous), qui sautent sur les battements, s'étirent et s'écrasent. */
private class Pompoms : Drawn(2560f, 1440f) {
    val floor = h * 0.80f
    val rnd = Random(23)
    val cols = intArrayOf(rgb(255, 170, 200), rgb(170, 230, 210), rgb(200, 180, 255), rgb(255, 220, 140), rgb(160, 210, 255), rgb(255, 190, 160))
    class P(val x: Float, val r: Float, val bmp: Bitmap, val bp: Float, val delay: Float) { var y = 0f; var vy = 0f; var sq = 0f; var wig = 0f }
    val poms: List<P>
    val bg = vgrad(0f, h, 0f to rgb(255, 236, 244), 1f to rgb(236, 226, 255))
    val bpaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    var prevKick = 0f
    val pending = ArrayList<Triple<P, FloatArray, Float>>()

    init {
        poms = List(6) { i ->
            val r = h * (0.09f + rnd.nextFloat() * 0.04f)
            val size = (r * 2.5f).toInt()
            val bm = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); val cv = Canvas(bm); val cx = size / 2f
            val col = cols[i]
            val pp = Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(2.6f, BlurMaskFilter.Blur.NORMAL) }
            pp.color = scaleC(col, 0.92f); cv.drawCircle(cx, cx, r * 0.8f, pp)
            pp.strokeWidth = 7f; pp.strokeCap = Paint.Cap.ROUND
            for (k in 0 until 900) {
                val a = rnd.nextFloat() * 2 * PI.toFloat(); val ln = 0.7f + rnd.nextFloat() * 0.38f; val tw = (rnd.nextFloat() - 0.5f) * 1.2f
                val aa = a + tw * 0.2f
                val light = 0.85f + 0.3f * (-sin(a) * 0.6f - cos(a) * 0.3f + 0.4f) + (ln - 1) * 0.6f
                pp.color = rgbf(min(255f, Color.red(col) * light + 30), min(255f, Color.green(col) * light + 30), min(255f, Color.blue(col) * light + 30), 150f)
                cv.drawLine(cx + cos(a) * r * 0.15f, cx + sin(a) * r * 0.15f, cx + cos(aa) * r * ln, cx + sin(aa) * r * ln, pp)
            }
            P(w * (0.1f + i * 0.16f), r, bm, 0.3f + rnd.nextFloat() * 0.7f, i * 0.07f)
        }
    }

    override fun scene(c: Canvas, s: Snd) {
        val t = s.t
        fill.color = Color.WHITE; fill.shader = bg; c.drawRect(0f, 0f, w, h, fill); fill.shader = null
        fill.color = rgb(244, 214, 232); c.drawRect(0f, floor, w, h, fill)
        if (s.kick > 0.45f && prevKick <= 0.45f) for (p in poms) pending += Triple(p, floatArrayOf(p.delay), 0.75f + s.bass * 0.6f)
        prevKick = s.kick
        val it = pending.iterator()
        while (it.hasNext()) { val (p, d, v) = it.next(); d[0] -= 1 / 25f; if (d[0] <= 0) { if (p.y <= 0.001f) p.vy = v * h * 0.9f; it.remove() } }
        for (p in poms) {
            p.vy -= h * 3.2f / 25f; p.y += p.vy / 25f
            if (p.y < 0) { if (p.vy < -h * 0.2f) p.sq = min(0.35f, -p.vy / h * 0.12f); p.y = 0f; p.vy = 0f }
            p.sq *= 0.82f
            val stretch = min(0.18f, abs(p.vy) / h * 0.06f)
            val sx = 1 + p.sq - stretch * 0.5f; val sy = 1 - p.sq + stretch
            val r = p.r; val cx = p.x; val cy = floor - r * sy - p.y
            val shw = max(0.3f, 1 - p.y / (h * 0.4f))
            oval(c, cx - r * shw, floor - r * 0.12f * shw, cx + r * shw, floor + r * 0.12f * shw, rgb(200, 150, 190, (90 * shw).toInt()))
            // Les poils frémissent avec les aigus : petite rotation qui tremble.
            val b = s.band(p.bp)
            val half = p.bmp.width / 2f
            c.save(); c.translate(cx, cy); c.rotate(sin(t * 9 + p.x) * 4 * (0.3f + b)); c.scale(sx * (1 + 0.05f * b), sy * (1 + 0.05f * b))
            rect.set(-half, -half, half, half); c.drawBitmap(p.bmp, null, rect, bpaint); c.restore()
            val ey = cy - r * 0.1f * sy
            for (ex in floatArrayOf(cx - r * 0.25f * sx, cx + r * 0.25f * sx)) {
                oval(c, ex - r * 0.09f, ey - r * 0.13f, ex + r * 0.09f, ey + r * 0.13f, rgb(40, 30, 50))
                oval(c, ex - r * 0.05f, ey - r * 0.08f, ex + r * 0.01f, ey - r * 0.02f, rgb(255, 255, 255))
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ 13. Slimes rebondissants

private class Slimes : Drawn(2560f, 1440f) {
    val cols = intArrayOf(rgb(110, 230, 120), rgb(90, 200, 255), rgb(255, 120, 200), rgb(255, 200, 70), rgb(180, 130, 255))
    val rnd = Random(31)
    class S(val x: Float, val r: Float, val col: Int, val delay: Float, val bp: Float) { var y = 0f; var vy = 0f; var sq = 0f; var wv = 0f }
    val slimes = List(5) { i -> S(w * (0.12f + i * 0.19f), h * (0.11f + rnd.nextFloat() * 0.04f), cols[i], i * 0.05f, 0.1f + i * 0.18f) }
    val meadow = vgrad(0f, h, 0f to rgb(150, 210, 255), 1f to rgb(220, 240, 255))
    var prev = 0f
    val pending = ArrayList<Triple<S, FloatArray, Float>>()

    override fun scene(c: Canvas, s: Snd) {
        val t = s.t
        fill.color = Color.WHITE; fill.shader = meadow; c.drawRect(0f, 0f, w, h, fill); fill.shader = null
        val floor = h * 0.80f
        oval(c, -w * 0.2f, h * 0.62f, w * 0.6f, h * 1.3f, rgb(130, 210, 120))
        oval(c, w * 0.4f, h * 0.6f, w * 1.2f, h * 1.3f, rgb(110, 196, 110))
        fill.color = rgb(96, 180, 96); c.drawRect(0f, floor, w, h, fill)
        if (s.kick > 0.45f && prev <= 0.45f) for (p in slimes) pending += Triple(p, floatArrayOf(p.delay), 0.7f + s.bass * 0.55f)
        prev = s.kick
        val it = pending.iterator()
        while (it.hasNext()) { val (p, d, v) = it.next(); d[0] -= 1 / 25f; if (d[0] <= 0) { if (p.y <= 0.001f) { p.vy = v * h; p.sq = -0.25f }; it.remove() } }
        for (p in slimes) {
            p.vy -= h * 3.4f / 25f; p.y += p.vy / 25f
            if (p.y < 0) { if (p.vy < -h * 0.2f) { p.sq = min(0.45f, -p.vy / h * 0.18f); p.wv += 0.9f }; p.y = 0f; p.vy = 0f }
            // Ressort gélatineux : l'écrasement oscille et s'amortit.
            p.wv += (-p.sq * 60 - p.wv * 6) / 25f; p.sq += p.wv / 25f
            val b = s.band(p.bp)
            val jig = sin(t * 14 + p.x) * 0.02f * b
            val sx = 1 + p.sq * 0.8f + jig; val sy = 1 - p.sq - jig
            val r = p.r; val cx = p.x; val base = floor - p.y
            val hg = r * 1.5f * sy; val wd = r * 1.2f * sx
            val shw = max(0.3f, 1 - p.y / (h * 0.4f))
            oval(c, cx - wd * shw, floor - 10 * shw, cx + wd * shw, floor + 10 * shw, rgb(40, 100, 40, (110 * shw).toInt()))
            val pts = FloatArray(120)
            for (k in 0 until 60) {
                val a = k / 60f * 2 * PI.toFloat(); val ca = cos(a); val sa = sin(a)
                val rr = 1 + 0.08f * sin(a * 3 + t * 4) * b
                val px: Float; val py: Float
                if (sa > 0) { px = ca * wd * rr * (1 + 0.1f * sa); py = base - hg * 0.32f + sa * hg * 0.32f }
                else { px = ca * wd * rr * (1 - 0.12f * sa * sa); py = base - hg * 0.32f + sa * hg * 0.68f * rr }
                pts[k * 2] = cx + px; pts[k * 2 + 1] = py
            }
            poly(c, pts, withA(p.col, 215)); poly(c, pts, scaleC(p.col, 0.7f), true, 6f)
            val hx = cx - wd * 0.38f; val hy = base - hg * 0.7f
            oval(c, hx - wd * 0.18f, hy - hg * 0.12f, hx + wd * 0.18f, hy + hg * 0.12f, rgb(255, 255, 255, 190))
            oval(c, hx + wd * 0.22f, hy - hg * 0.05f, hx + wd * 0.3f, hy + hg * 0.03f, rgb(255, 255, 255, 170))
            val ey = base - hg * 0.42f
            for (ex in floatArrayOf(cx - wd * 0.25f, cx + wd * 0.25f)) {
                oval(c, ex - r * 0.08f, ey - r * 0.13f, ex + r * 0.08f, ey + r * 0.13f, rgb(30, 30, 40))
                oval(c, ex - r * 0.05f, ey - r * 0.1f, ex, ey - r * 0.04f, rgb(255, 255, 255))
            }
            rect.set(cx - r * 0.18f, ey + r * 0.02f, cx + r * 0.18f, ey + r * 0.24f)
            line.color = rgb(30, 30, 40); line.strokeWidth = 6f; c.drawArc(rect, 20f, 140f, false, line)
        }
    }
}

/** Petit utilitaire pour les scènes (racine carrée sûre). */
internal fun sqrtp(v: Float) = sqrt(max(0f, v))
