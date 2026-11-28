package com.rollandostudio.universaltvcast.cast

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import java.util.Random
import kotlin.math.min
import kotlin.math.sin

/**
 * Scènes calculées point par point par la carte graphique (AGSL, Android 13 et plus) : vitrail, kaléidoscope,
 * aurore, lampe à lave, feu de camp, flammes magiques, slime qui dégouline, nuages de lumière. Sur un téléphone plus
 * ancien, [Scene.draw] rend false et le visualiseur dessine ses lumières à la place.
 *
 * Le spectre arrive dans le calcul sous forme d'une petite image (48 × 1) lue par `band(p)` (0 = grave, 1 = aigu).
 */
internal object VizShaders {
    fun make(st: Visualizer.Style): Scene? = when (st) {
        Visualizer.Style.STAINED_GLASS -> Gpu(GLASS)
        Visualizer.Style.KALEIDO -> Gpu(KALEIDO)
        Visualizer.Style.AURORA -> Gpu(AURORA)
        Visualizer.Style.LAVA -> Gpu(LAVA)
        Visualizer.Style.CAMPFIRE -> Gpu(CAMPFIRE, Embers(camp = true))
        Visualizer.Style.MAGIC_FIRE -> Gpu(MAGIC_FIRE, Embers(camp = false))
        Visualizer.Style.SLIME_DRIP -> Gpu(SLIME_DRIP)
        Visualizer.Style.NEBULA -> Gpu(FLUID.replace("KIND", "0.0"), flow = 1f)
        Visualizer.Style.LIGHT_INK -> Gpu(FLUID.replace("KIND", "1.0"), flow = 0.7f)
        Visualizer.Style.LIGHT_HEART -> Gpu(HEART, flow = 1.2f)
        Visualizer.Style.LIGHT_DANCE -> Gpu(DANCE, flow = 1f)
        else -> null
    }

    private class Gpu(val body: String, val overlay: Embers? = null, val flow: Float = 1f) : Scene() {
        private var shader: Any? = null
        private val paint = Paint()
        private val spec: Bitmap = Bitmap.createBitmap(48, 1, Bitmap.Config.ARGB_8888)
        private val px = IntArray(48)
        private var ft = 0f

        override fun draw(c: Canvas, s: Snd): Boolean {
            if (Build.VERSION.SDK_INT < 33 || !c.isHardwareAccelerated) return false
            gpu(c, s)
            overlay?.draw(c, s)
            return true
        }

        @RequiresApi(33)
        private fun gpu(c: Canvas, s: Snd) {
            val sh = (shader as? android.graphics.RuntimeShader) ?: android.graphics.RuntimeShader(PRE + body).also { shader = it }
            for (i in 0 until 48) { val v = (s.soft[i].coerceIn(0f, 1f) * 255).toInt(); px[i] = Color.argb(255, v, v, v) }
            spec.setPixels(px, 0, 48, 0, 0, 48, 1)
            sh.setInputShader("spec", BitmapShader(spec, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR })
            // Temps du « fluide » : le courant avance plus vite sur les basses.
            ft += (0.25f + s.bass * 1.1f + s.pulse * 0.4f) * flow / 25f
            sh.setFloatUniform("res", OUT_W, OUT_H)
            sh.setFloatUniform("t", s.t % 3600f)
            sh.setFloatUniform("ft", ft % 2000f)
            sh.setFloatUniform("bass", s.bass)
            sh.setFloatUniform("pulse", s.pulse)
            sh.setFloatUniform("kick", s.kick)
            sh.setFloatUniform("hue", s.hue)
            sh.setFloatUniform("beat", s.beatAge.coerceAtMost(9f))
            paint.shader = sh
            c.drawRect(0f, 0f, OUT_W, OUT_H, paint)
        }
    }

    /** Braises du feu de camp (et ses bûches), ou étincelles des flammes magiques ; en coordonnées 1280 × 720. */
    private class Embers(val camp: Boolean) {
        val rnd = Random(9)
        val p = ArrayList<FloatArray>()
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        fun draw(c: Canvas, s: Snd) {
            val w = 1280f; val h = 720f
            c.save(); c.scale(OUT_W / w, OUT_H / h)
            val n = (2 + s.bass * 6 + s.kick * 10).toInt()
            repeat(n) {
                p += if (camp) floatArrayOf(w / 2 + (rnd.nextFloat() - 0.5f) * 260, h * 0.78f, (rnd.nextFloat() - 0.5f) * 60, -120 - rnd.nextFloat() * 140, 1f + rnd.nextFloat() * 1.6f)
                else floatArrayOf(rnd.nextFloat() * w, h, (rnd.nextFloat() - 0.5f) * 40, -160 - rnd.nextFloat() * 160, 0.8f + rnd.nextFloat())
            }
            val it = p.iterator()
            while (it.hasNext()) {
                val e = it.next()
                e[0] += e[2] / 25f + sin(s.t * 3 + e[1] * 0.05f) * 0.8f; e[1] += e[3] / 25f; e[4] -= 1 / 25f
                if (e[4] <= 0 || e[1] < -10) { it.remove(); continue }
                fill.color = if (camp) rgb(255, 190, 80, (230 * min(1f, e[4])).toInt()) else rgb(200, 160, 255, (230 * min(1f, e[4])).toInt())
                c.drawCircle(e[0], e[1], 2.5f, fill)
            }
            if (camp) {
                for (lg in arrayOf(floatArrayOf(w / 2 - 150, h * 0.84f, w / 2 + 130, h * 0.76f), floatArrayOf(w / 2 - 130, h * 0.76f, w / 2 + 150, h * 0.84f))) {
                    line.color = rgb(58, 34, 24); line.strokeWidth = 34f; c.drawLine(lg[0], lg[1], lg[2], lg[3], line)
                    line.color = rgb(90, 54, 34); line.strokeWidth = 10f; c.drawLine(lg[0], lg[1] - 6, lg[2], lg[3] - 6, line)
                }
                fill.color = rgb(255, 120, 30, (120 + s.bass * 100).toInt()); c.drawOval(w / 2 - 60, h * 0.79f, w / 2 + 60, h * 0.83f, fill)
            }
            c.restore()
        }
    }

    /** Déclarations communes : son, bruit lissé, fbm, couleurs. */
    private const val PRE = """
        uniform shader spec;
        uniform float2 res;
        uniform float t;
        uniform float ft;
        uniform float bass;
        uniform float pulse;
        uniform float kick;
        uniform float hue;
        uniform float beat;   // secondes depuis le dernier battement
        float band(float p) { return spec.eval(float2(clamp(p, 0.0, 1.0) * 0.85 * 47.0 + 0.5, 0.5)).r; }
        float hash(float2 p) { p = fract(p * float2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
        float vnoise(float2 p) {
            float2 i = floor(p); float2 f = fract(p); float2 u = f * f * (3.0 - 2.0 * f);
            float a = hash(i); float b = hash(i + float2(1.0, 0.0)); float c = hash(i + float2(0.0, 1.0)); float d = hash(i + float2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }
        float fbm(float2 p) {
            float s = 0.0; float a = 0.5;
            for (int i = 0; i < 4; i++) { s += a * vnoise(p); p = float2(p.x * 1.6 + p.y * 1.2 + 3.1, -p.x * 1.2 + p.y * 1.6 + 1.7); a *= 0.5; }
            return s;
        }
        float3 hsv(float h, float s, float v) {
            float3 p = abs(fract(float3(h) + float3(1.0, 2.0 / 3.0, 1.0 / 3.0)) * 6.0 - 3.0);
            return v * mix(float3(1.0), clamp(p - 1.0, 0.0, 1.0), s);
        }
        float h2(float a, float b) { return hash(float2(a * 7.13 + 0.5, b * 3.71 + 0.25)); }
    """

    /** Vitrail : rosace dont chaque morceau de verre s'allume avec sa partie de la musique ; anneaux en sens contraires. */
    private const val GLASS = """
        float3 ringCol(float ri, float par) {
            if (ri < 0.5) { return float3(240.0, 200.0, 80.0) / 255.0; }
            if (ri < 1.5) { return par < 0.5 ? float3(196.0, 22.0, 52.0) / 255.0 : float3(236.0, 156.0, 24.0) / 255.0; }
            if (ri < 2.5) { return par < 0.5 ? float3(24.0, 64.0, 178.0) / 255.0 : float3(22.0, 156.0, 176.0) / 255.0; }
            if (ri < 3.5) { return par < 0.5 ? float3(12.0, 136.0, 84.0) / 255.0 : float3(126.0, 40.0, 158.0) / 255.0; }
            if (ri < 4.5) { return par < 0.5 ? float3(210.0, 70.0, 20.0) / 255.0 : float3(24.0, 64.0, 178.0) / 255.0; }
            return par < 0.5 ? float3(126.0, 40.0, 158.0) / 255.0 : float3(236.0, 156.0, 24.0) / 255.0;
        }
        void ring(float2 p, float r, float cnt, float sp, float off, float ri, inout float d1, inout float d2, inout float id) {
            if (cnt < 1.5) {
                float dd = length(p);
                if (dd < d1) { d2 = d1; d1 = dd; id = ri * 1000.0; } else if (dd < d2) { d2 = dd; }
                return;
            }
            float ang = atan(p.y, p.x);
            float j0 = floor((ang - t * sp) / 6.2831853 * cnt - off + 0.5);
            for (int k = -1; k <= 1; k++) {
                float j = j0 + float(k);
                float a = (j + off) * 6.2831853 / cnt + t * sp;
                float dd = length(p - r * float2(cos(a), sin(a)));
                if (dd < d1) { d2 = d1; d1 = dd; id = ri * 1000.0 + mod(j, cnt); } else if (dd < d2) { d2 = dd; }
            }
        }
        half4 main(float2 fc) {
            float2 p = (fc - res * 0.5) / (res.y * 0.5);
            float r = length(p);
            float flash = 1.0 + kick * 0.25 + bass * 0.15;
            float3 c;
            if (r > 0.965) {
                float g = max(0.0, 1.0 - (r - 0.93) / 1.2);
                c = float3(16.0 + 34.0 * g * flash, 14.0 + 22.0 * g * flash, 22.0 + 30.0 * g * flash) / 255.0;
            } else if (r > 0.93) {
                c = float3(22.0, 18.0, 26.0) / 255.0;
            } else {
                float d1 = 9.0; float d2 = 9.0; float id = 0.0;
                ring(p, 0.0, 1.0, 0.0, 0.0, 0.0, d1, d2, id);
                ring(p, 0.17, 8.0, 0.05, 0.0, 1.0, d1, d2, id);
                ring(p, 0.33, 8.0, -0.04, 0.5, 2.0, d1, d2, id);
                ring(p, 0.47, 16.0, 0.03, 0.0, 3.0, d1, d2, id);
                ring(p, 0.63, 16.0, -0.025, 0.5, 4.0, d1, d2, id);
                ring(p, 0.80, 24.0, 0.02, 0.0, 5.0, d1, d2, id);
                float edge = d2 - d1;
                if (edge < 0.018) {
                    float lead = 1.0 - edge / 0.018;
                    c = float3(20.0 + 30.0 * (1.0 - lead), 18.0 + 26.0 * (1.0 - lead), 24.0 + 30.0 * (1.0 - lead)) / 255.0;
                } else {
                    float ri = floor(id / 1000.0); float jj = id - ri * 1000.0;
                    float lum = 0.5 + 0.85 * band(ri / 5.0 * 0.9 + mod(jj, 4.0) * 0.02);
                    float wave = exp(-pow((r - beat * 1.4) / 0.07, 2.0)) * exp(-beat * 1.2);
                    float ray = exp(-pow((p.x * 0.8 + p.y * 0.6) - 1.6 * sin(t * 0.07), 2.0) / 0.05) * 0.35;
                    lum += wave * 0.9 + ray;
                    float k = lum * flash * (1.05 - 0.45 * min(1.0, d1 / 0.16));
                    float2 q = fc * 640.0 / res.x;
                    k *= 0.85 + 0.15 * sin(q.x * 0.21 + q.y * 0.17) * sin(q.y * 0.13 - q.x * 0.07);
                    c = ringCol(ri, mod(jj, 2.0)) * k;
                }
            }
            return half4(half3(c), 1.0);
        }
    """

    /** Kaléidoscope : perles de verre translucides recomposées en rosace à 8 branches. */
    private const val KALEIDO = """
        float3 col8(float i) {
            float k = mod(i, 8.0);
            if (k < 0.5) { return float3(255.0, 90.0, 120.0) / 255.0; }
            if (k < 1.5) { return float3(255.0, 200.0, 60.0) / 255.0; }
            if (k < 2.5) { return float3(70.0, 190.0, 255.0) / 255.0; }
            if (k < 3.5) { return float3(140.0, 255.0, 170.0) / 255.0; }
            if (k < 4.5) { return float3(190.0, 110.0, 255.0) / 255.0; }
            if (k < 5.5) { return float3(1.0); }
            if (k < 6.5) { return float3(255.0, 140.0, 60.0) / 255.0; }
            return float3(80.0, 255.0, 230.0) / 255.0;
        }
        half4 main(float2 fc) {
            float wedge = 3.14159265 / 8.0;
            float2 p = (fc - res * 0.5) / (res.y * 0.5);
            float r = length(p) * (1.0 - bass * 0.08 - pulse * 0.05 - 0.06 * exp(-beat * 6.0));
            float a = mod(atan(p.y, p.x) + t * 0.12, 2.0 * wedge);
            if (a > wedge) { a = 2.0 * wedge - a; }
            float u = r * cos(a); float v = r * sin(a);
            float3 c = float3(18.0 + 30.0 * r, 10.0 + 12.0 * r, 40.0 + 40.0 * r) / 255.0;
            for (int i = 0; i < 22; i++) {
                float fi = float(i);
                float orb = 0.08 + 1.67 * h2(fi, 1.0); float sp = -0.35 + 0.7 * h2(fi, 2.0); float ph = 6.28 * h2(fi, 3.0);
                float br = (0.06 + 0.14 * h2(fi, 4.0)) * (1.0 + band(h2(fi, 5.0)) * 0.6);
                float aa = ph + t * sp;
                float bx = orb + 0.22 * sin(aa * 0.7); float by = (0.5 + 0.5 * sin(aa)) * wedge * orb;
                float dd = length(float2(u - bx, v - by));
                if (dd < br + 0.012) {
                    float edge = clamp((br - dd) / 0.012, 0.0, 1.0);
                    float k = 0.65 + 0.45 * sqrt(max(0.0, 1.0 - dd / br));
                    float hl = max(0.0, 1.0 - length(float2(u - bx + br * 0.35, v - by + br * 0.35)) / (br * 0.35)) * 0.6;
                    float rim = dd > br * 0.88 ? 1.0 : 0.0;
                    float3 g = col8(fi) * k * (1.0 - 0.6 * rim) + hl;
                    c = mix(c, g, edge * 0.62);
                }
            }
            c += float3(1.0, 0.95, 0.9) * exp(-pow((r - beat * 1.6) / 0.05, 2.0)) * exp(-beat * 1.5) * 0.35;
            return half4(half3(c), 1.0);
        }
    """

    /** Aurore boréale au-dessus des montagnes, reflétée dans un lac. */
    private const val AURORA = """
        float mountain(float x) { return 0.78 + 0.05 * sin(x * 2.3 + 1.0) + 0.03 * sin(x * 5.7) + 0.015 * sin(x * 13.1); }
        float3 ribbon(float x, float y, float h, float ph, float k) {
            float base = h + 0.07 * sin(x * 4.1 + t * 0.22 + ph) + 0.035 * sin(x * 9.3 - t * 0.35 + ph * 2.0);
            float dy = base - y;
            if (dy <= -0.03) { return float3(0.0); }
            float bi = band(x);
            float height = 0.12 + 0.16 * bi + bass * 0.05;
            float prof = dy > 0.0 ? exp(-dy / height) : exp(dy / 0.008);
            float s = sin(x * 140.0 + 4.0 * sin(x * 11.0 + t * 0.6 + ph));
            float rays = 0.35 + 0.65 * s * s;
            float gaps = pow(max(0.0, 0.5 + 0.7 * sin(x * 2.7 + t * 0.12 + ph * 1.7)), 1.5);
            float surge = 1.0 + 0.8 * exp(-pow((x - beat * 0.9) / 0.1, 2.0)) * exp(-beat * 0.8);
            float inten = k * prof * rays * gaps * (0.3 + 0.8 * bi + 0.2 * pulse) * surge;
            float m = clamp(max(0.0, dy) / (height * 1.4), 0.0, 1.0);
            return mix(float3(70.0, 255.0, 150.0), float3(190.0, 70.0, 220.0), m) / 255.0 * inten;
        }
        float3 sky(float x, float y) {
            float3 c = float3(8.0 + 14.0 * y, 12.0 + 30.0 * y, 32.0 + 46.0 * y) / 255.0;
            float hs = hash(floor(float2(x * 640.0, y * 360.0)));
            if (hs > 0.9965 && y < 0.7) { c += float3(180.0, 180.0, 200.0) / 255.0 * (0.5 + 0.5 * sin(t * 3.0 + hs * 100.0)); }
            return c + ribbon(x, y, 0.50, 0.0, 0.75) + ribbon(x, y, 0.60, 2.1, 0.6) + ribbon(x, y, 0.42, 4.0, 0.45);
        }
        half4 main(float2 fc) {
            float x = fc.x / res.x; float y = fc.y / res.y;
            float lake = 0.88;
            float3 c;
            if (y < lake) {
                c = y > mountain(x) ? float3(6.0, 8.0, 16.0) / 255.0 : sky(x, y);
            } else {
                float ry = 0.66 - (y - lake - 0.03) * 3.0;
                float rx = x + 0.004 * sin(y * 300.0 + t * 2.0);
                if (y - lake < 0.03 + 0.01 * sin(x * 9.0)) { c = float3(5.0, 7.0, 14.0) / 255.0; }
                else { c = sky(rx, max(0.0, ry)) * float3(0.55, 0.55, 0.6) + float3(4.0, 6.0, 10.0) / 255.0; }
            }
            return half4(half3(c), 1.0);
        }
    """

    /** Lampe à lave : bulles de cire qui montent, fusionnent et gonflent avec la musique. */
    private const val LAVA = """
        half4 main(float2 fc) {
            float2 uv = fc / res.y; float y = uv.y; float W = res.x / res.y;
            float f = pow(0.045 / max(0.012, 1.02 - y), 2.0);
            for (int i = 0; i < 8; i++) {
                float fi = float(i);
                float bx = (0.1 + 0.8 * h2(fi, 1.0)) * W; float ax = (0.03 + 0.05 * h2(fi, 2.0)) * W;
                float sp = 0.07 + 0.08 * h2(fi, 3.0); float ph = 6.28 * h2(fi, 4.0);
                float r = (0.10 + 0.09 * h2(fi, 5.0)) * 0.62 * (1.0 + band(h2(fi, 6.0)) * 0.35 + pulse * 0.08);
                float2 c = float2(bx + ax * sin(t * 0.7 + ph * 1.3), 0.5 - 0.46 * sin(t * sp * 3.77 + ph));
                float2 d = uv - c; f += r * r / (dot(d, d) + 0.0001);
            }
            float bgt = pow(y, 1.6);
            float3 bg = float3(40.0 + 120.0 * bgt, 12.0 + 20.0 * bgt, 70.0 - 10.0 * bgt) / 255.0;
            float g = pow(clamp((f - 0.55) / 0.45, 0.0, 1.0), 2.0) * 0.35;
            float3 base = bg + float3(120.0, 30.0, 10.0) / 255.0 * g;
            float a = clamp((f - 0.93) / 0.14, 0.0, 1.0);
            float k = pow(max(0.0, 1.0 - 1.0 / max(f, 1.0)), 0.8) * 0.75 + y * 0.25;
            float3 wax = float3(228.0 + 27.0 * k, 62.0 + 118.0 * k, 48.0 + 22.0 * k) / 255.0;
            float3 col = mix(base, wax, a);
            float vx = abs(fc.x / res.x - 0.5) * 2.0;
            col *= 1.0 - 0.45 * vx * vx * vx;
            return half4(half3(col), 1.0);
        }
    """

    private const val RAMPS = """
        float3 fireRamp(float f) {
            f = clamp(f, 0.0, 1.0);
            if (f < 0.12) { return mix(float3(0.0), float3(120.0, 12.0, 6.0) / 255.0, f / 0.12); }
            if (f < 0.35) { return mix(float3(120.0, 12.0, 6.0), float3(220.0, 60.0, 10.0), (f - 0.12) / 0.23) / 255.0; }
            if (f < 0.6) { return mix(float3(220.0, 60.0, 10.0), float3(255.0, 160.0, 30.0), (f - 0.35) / 0.25) / 255.0; }
            if (f < 0.82) { return mix(float3(255.0, 160.0, 30.0), float3(255.0, 225.0, 110.0), (f - 0.6) / 0.22) / 255.0; }
            return mix(float3(255.0, 225.0, 110.0), float3(255.0, 250.0, 220.0), (f - 0.82) / 0.18) / 255.0;
        }
        float3 magicRamp(float f) {
            f = clamp(f, 0.0, 1.0);
            if (f < 0.12) { return mix(float3(0.0), float3(50.0, 0.0, 110.0) / 255.0, f / 0.12); }
            if (f < 0.35) { return mix(float3(50.0, 0.0, 110.0), float3(150.0, 30.0, 220.0), (f - 0.12) / 0.23) / 255.0; }
            if (f < 0.6) { return mix(float3(150.0, 30.0, 220.0), float3(240.0, 80.0, 210.0), (f - 0.35) / 0.25) / 255.0; }
            if (f < 0.82) { return mix(float3(240.0, 80.0, 210.0), float3(120.0, 220.0, 255.0), (f - 0.6) / 0.22) / 255.0; }
            return mix(float3(120.0, 220.0, 255.0), float3(240.0, 250.0, 255.0), (f - 0.82) / 0.18) / 255.0;
        }
    """

    /** Feu de camp : les flammes montent plus haut sur les basses (braises et bûches dessinées par-dessus). */
    private const val CAMPFIRE = RAMPS + """
        half4 main(float2 fc) {
            float u = (fc.x - res.x * 0.5) / res.y * 0.72; float py = fc.y / res.y; float v = (0.82 - py) * 0.8;
            float hmax = 0.42 + bass * 0.22 + pulse * 0.08 + 0.08 * exp(-beat * 4.0);
            float gl = pow(max(0.0, 1.0 - length(float2(u * 0.8, (py - 0.75) * 1.4)) / 0.8), 2.0) * (0.55 + bass * 0.3);
            float3 bg = float3(10.0 + 120.0 * gl, 8.0 + 50.0 * gl, 16.0 + 14.0 * gl) / 255.0;
            float hs = hash(floor(fc / 3.0));
            if (hs > 0.997 && py < 0.6) { bg += float3(0.7, 0.7, 0.8) * (0.4 + 0.6 * max(0.0, sin(t * 2.0 + hs * 40.0))) * (1.0 - gl); }
            if (v < -0.02 || v > hmax * 1.4 || abs(u) > 0.45) { return half4(half3(bg), 1.0); }
            float n = fbm(float2(u * 6.0, v * 5.0 - t * 3.2));
            float vv = max(0.0, v);
            float width = 0.20 * pow(max(0.0, 1.0 - vv / hmax), 0.6) + 0.02;
            float side = max(0.0, 1.0 - abs(u + (n - 0.5) * 0.12 * vv * 3.0) / width);
            float f = side * max(0.0, 1.0 - vv / hmax) * 1.5 + (n - 0.5) * 0.9 * side;
            f -= max(0.0, vv / hmax - 0.6) * 0.8;
            f = max(0.0, f);
            return half4(half3(mix(bg, fireRamp(f), min(1.0, f * 4.0))), 1.0);
        }
    """

    /** Flammes magiques : un mur de flammes violettes et bleues dont chaque endroit monte avec sa partie du spectre. */
    private const val MAGIC_FIRE = RAMPS + """
        half4 main(float2 fc) {
            float x = fc.x / res.x; float v = (res.y - fc.y) / res.y;
            float h = 0.16 + 0.6 * band(x) + pulse * 0.06 + 0.1 * exp(-beat * 4.0);
            float3 bg = float3(8.0 + 10.0 * v, 4.0, 18.0 + 20.0 * (1.0 - v)) / 255.0;
            if (v > h * 1.6) { return half4(half3(bg), 1.0); }
            float n = fbm(float2(x * 22.0, v * 3.2 - t * 3.0));
            float n2 = fbm(float2(x * 7.0 + 10.0, v * 2.0 - t * 1.6));
            float tongue = 0.5 + 0.5 * sin(x * 70.0 + (n2 - 0.5) * 8.0);
            float f = max(0.0, (1.0 - v / (h * (0.75 + 0.5 * tongue))) + (n - 0.5) * 0.8);
            return half4(half3(mix(bg, magicRamp(f), min(1.0, f * 4.0))), 1.0);
        }
    """

    /** Slime fluo qui dégouline : gouttes qui s'étirent, tombent et forment une flaque qui ondule. */
    private const val SLIME_DRIP = """
        half4 main(float2 fc) {
            float x = fc.x / res.y; float y = fc.y / res.y; float W = res.x / res.y;
            float f = pow(0.06 / max(0.005, y), 2.0);
            for (int i = 0; i < 11; i++) {
                float fi = float(i);
                float dx0 = (0.04 + 0.92 * h2(fi, 1.0)) * W; float ph = h2(fi, 2.0); float per = 3.0 + 3.0 * h2(fi, 3.0);
                float w = (0.025 + 0.025 * h2(fi, 4.0)) * (1.0 + band(h2(fi, 5.0)) * 0.5);
                float q = fract(t / per + ph);
                float ln; float by; float br;
                if (q < 0.6) { ln = 0.08 + pow(q / 0.6, 1.6) * 0.38; by = ln; br = w * 1.5; }
                else { float k = (q - 0.6) / 0.4; ln = 0.08 + (1.0 - k) * 0.1; by = 0.46 + k * k; br = w * 1.4; }
                float kk = 1.0 - y / ln;
                if (kk > 0.0) { float ddx = x - dx0; float ww = w * (0.45 + 0.55 * kk); f += ww * ww / (ddx * ddx + 0.0001) * 0.5 * min(1.0, kk * 4.0); }
                float2 d = float2(x - dx0, y - by); f += br * br / (dot(d, d) + 0.0001);
            }
            float surf = 0.83 - bass * 0.06 + 0.025 * exp(-beat * 2.5) * sin(x * 30.0 - beat * 18.0) + 0.015 * sin(x * 14.0 + t * 2.5) + 0.01 * sin(x * 31.0 - t * 3.3) - pulse * 0.02;
            float dp = y - surf;
            if (dp < 0.02) { f += pow(max(0.0, (dp + 0.04) / 0.04), 2.0); } else { f += 10.0; }
            float3 bg = float3(32.0 + 30.0 * y, 18.0 + 10.0 * y, 52.0 + 30.0 * y) / 255.0;
            float a = clamp((f - 0.92) / 0.16, 0.0, 1.0);
            float3 c;
            if (a > 0.0) {
                float core = clamp((f - 1.0) / 3.0, 0.0, 1.0);
                float ff = f;
                if (y > surf + 0.02) { core = max(0.0, 0.9 - (y - surf) * 4.0); ff = 1.5 + 0.4 * (0.5 + 0.5 * sin(x * 60.0 + sin(y * 40.0 - t * 2.0) * 3.0)); }
                float rim = max(0.0, 1.0 - abs(ff - 1.25) / 0.3);
                float3 col = float3(60.0 + 80.0 * core + 120.0 * rim, 220.0 + 30.0 * core + 30.0 * rim, 70.0 + 40.0 * core + 140.0 * rim) / 255.0;
                c = mix(bg, col, a);
            } else {
                float g = pow(max(0.0, (f - 0.5) / 0.42), 2.0) * 0.3;
                c = bg + float3(40.0, 120.0, 50.0) / 255.0 * g;
            }
            return half4(half3(c), 1.0);
        }
    """

    /** Couleur des nuages de lumière : deux teintes de la palette vivante, chaud sur les basses, froid sur les aigus. */
    private const val LIGHT = """
        float3 lightCol(float mixk, float dens, float3 bg) {
            float warm = (band(0.05) + band(0.15) + band(0.25)) / 3.0;
            float cool = (band(0.6) + band(0.75) + band(0.9)) / 3.0;
            float bright = 0.75 + pulse * 0.5 + 0.35 * exp(-beat * 5.0);
            float3 c1 = hsv((hue + (warm - cool) * 40.0) / 360.0, 0.85, 1.0) * 0.784;
            float3 c2 = hsv((hue + 75.0 + (cool - warm) * 40.0) / 360.0, 0.8, 1.0) * 0.784;
            float k = dens * bright * 1.45;
            float wht = max(0.0, k - 1.1) * 0.35;
            // Halo : la lumière déborde un peu autour des zones denses.
            return bg + mix(c1, c2, mixk) * (min(k, 1.3) + 0.25 * sqrt(max(0.0, dens))) + wht;
        }
    """

    /** Nébuleuse (KIND 0) et encre de lumière (KIND 1) : volutes qui s'enroulent comme de la fumée dans l'eau. */
    private const val FLUID = LIGHT + """
        half4 main(float2 fc) {
            float kind = KIND;
            float x = (fc.x - res.x * 0.5) / res.y; float y = (fc.y - res.y * 0.5) / res.y;
            float sc = kind < 0.5 ? 2.2 : 1.6;
            float2 q = float2(fbm(float2(x * sc + ft * 0.15, y * sc - ft * 0.1)), fbm(float2(x * sc + 5.2 - ft * 0.12, y * sc + 1.3 + ft * 0.08)));
            float2 r = float2(fbm(float2(x * sc + 4.0 * q.x + 1.7 + ft * 0.2, y * sc + 4.0 * q.y + 9.2)), fbm(float2(x * sc + 4.0 * q.x + 8.3, y * sc + 4.0 * q.y + 2.8 - ft * 0.15)));
            float f = fbm(float2(x * sc + 4.0 * r.x, y * sc + 4.0 * r.y));
            float dens; float3 bg;
            if (kind < 0.5) {
                float fall = pow(max(0.0, 1.0 - length(float2(x * 0.7, y)) / 0.72), 1.2);
                dens = max(0.0, f * 2.0 - 0.68) * 2.7 * fall;
                bg = float3(4.0, 4.0, 12.0) / 255.0;
                float hs = hash(floor(fc / 4.0));
                if (hs > 0.9975) { bg += float3(0.5) * (0.4 + 0.6 * max(0.0, sin(t * 2.0 + hs * 30.0))); }
            } else {
                float fall = max(0.0, 1.0 - length(float2(x * 0.55, y * 0.85)) / 0.9);
                dens = pow(max(0.0, f * 2.4 - 1.05), 0.8) * 2.4 * fall;
                bg = float3(6.0, 8.0, 18.0) / 255.0;
            }
            return half4(half3(lightCol(clamp(r.x * 1.4 - 0.2, 0.0, 1.0), dens, bg)), 1.0);
        }
    """

    /** Cœur lumineux : une étoile de lumière qui pulse sur les basses, entourée de volutes qui tournent. */
    private const val HEART = LIGHT + """
        half4 main(float2 fc) {
            float x = (fc.x - res.x * 0.5) / res.y; float y = (fc.y - res.y * 0.5) / res.y;
            float r = length(float2(x, y)); float a = atan(y, x);
            float ca = cos(a + ft * 0.25); float sa = sin(a + ft * 0.25);
            float qx = fbm(float2(ca * 1.4 + r * 2.0 + ft * 0.3, sa * 1.4 + r * 3.0 - ft * 0.6));
            float qy = fbm(float2(ca * 1.4 - r * 2.0 + 5.2, sa * 1.4 + r * 3.0 + 1.3 - ft * 0.5));
            float f = fbm(float2(ca * 1.2 + qx * 2.2 + r * 2.0 - ft * 0.7, sa * 1.2 + qy * 2.2));
            float core = pow(max(0.0, 1.0 - r / (0.12 + bass * 0.08 + pulse * 0.05)), 2.0);
            float dens = max(0.0, f * 1.8 - 0.45) * 1.3 * max(0.0, 1.0 - r * 1.25) + core * 1.4;
            return half4(half3(lightCol(clamp(r * 2.2 + qx * 0.5, 0.0, 1.0), dens, float3(4.0, 4.0, 12.0) / 255.0)), 1.0);
        }
    """

    /** Lumières dansantes : des voiles de lumière colorée qui ondulent sur tout l'écran, comme un fluide. */
    private const val DANCE = """
        half4 main(float2 fc) {
            float x = (fc.x - res.x * 0.5) / res.y; float y = (fc.y - res.y * 0.5) / res.y;
            float sc = 1.3;
            float2 q = float2(fbm(float2(x * sc + ft * 0.12, y * sc - ft * 0.08)), fbm(float2(x * sc + 5.2 - ft * 0.1, y * sc + 1.3 + ft * 0.07)));
            float2 r = float2(fbm(float2(x * sc + 3.5 * q.x + 1.7 + ft * 0.15, y * sc + 3.5 * q.y + 9.2)), fbm(float2(x * sc + 3.5 * q.x + 8.3, y * sc + 3.5 * q.y + 2.8 - ft * 0.12)));
            float f = fbm(float2(x * sc + 3.5 * r.x, y * sc + 3.5 * r.y));
            float bright = 0.8 + pulse * 0.45 + 0.3 * exp(-beat * 5.0);
            float k = smoothstep(0.18, 0.68, f);
            float3 c = hsv(hue / 360.0 + f * 0.55 + r.x * 0.3, 0.7, 0.22 + 0.9 * pow(k, 1.1) * bright);
            c += float3(1.0) * pow(max(0.0, k - 0.7), 2.0) * 2.0 * bright;
            return half4(half3(c), 1.0);
        }
    """
}
