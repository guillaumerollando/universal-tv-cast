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
        Visualizer.Style.LAVA -> Gpu(LAVA)
        Visualizer.Style.MAGIC_FIRE -> Gpu(MAGIC_FIRE, Embers(camp = false))
        Visualizer.Style.NEBULA -> Gpu(AURORA, flow = 1f)
        Visualizer.Style.LIGHT_HEART -> Gpu(HEART, flow = 1.2f)
        Visualizer.Style.LIGHT_DANCE -> Gpu(DANCE, flow = 1.5f)
        else -> null
    }

    private class Gpu(val body: String, val overlay: Embers? = null, val flow: Float = 1f) : Scene() {
        private var shader: Any? = null
        private val paint = Paint()
        private val spec: Bitmap = Bitmap.createBitmap(48, 1, Bitmap.Config.ARGB_8888)
        private val px = IntArray(48)
        private var ft = 0f
        private var spd = 0.4f
        private var env = 0f
        private var hi = 0f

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
            // Temps du « fluide » : le courant avance plus vite sur les basses ; sa vitesse change en douceur (~1 s),
            // jamais d'une image à l'autre (sinon le mouvement accroche).
            val target0 = (0.25f + s.bass * 1.1f + s.pulse * 0.4f) * flow
            spd += (target0 - spd) * 0.04f
            ft += spd / 25f
            sh.setFloatUniform("res", OUT_W, OUT_H)
            sh.setFloatUniform("t", s.t % 7200f)
            sh.setFloatUniform("ft", ft)
            sh.setFloatUniform("bass", s.bass)
            sh.setFloatUniform("pulse", s.pulse)
            sh.setFloatUniform("kick", s.kick)
            sh.setFloatUniform("hue", s.hue)
            sh.setFloatUniform("beat", s.beatAge.coerceAtMost(9f))
            val target = (s.kick * 0.8f + s.pulse * 0.4f).coerceIn(0f, 1f)
            env += (target - env) * (if (target > env) 0.16f else 0.027f)
            sh.setFloatUniform("env", env)
            hi += ((s.soft[33] + s.soft[40]) * 0.5f - hi) * 0.06f
            sh.setFloatUniform("hi", hi)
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
        uniform float env;    // battements lissés : monte en ~0,25 s, retombe en ~1,5 s (jamais de saut)
        uniform float hi;     // aigus lissés (~0,7 s)
        float band(float p) { return spec.eval(float2(clamp(p, 0.0, 1.0) * 0.85 * 47.0 + 0.5, 0.5)).r; }
        float hash(float2 p) { p = fract(p * float2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
        float vnoise(float2 p) {
            float2 i = floor(p); float2 f = fract(p); float2 u = f * f * (3.0 - 2.0 * f);
            // Coins du treillis ramenés dans [0, 289) : le hasard reste précis même loin de l'origine (sinon : des traits).
            float2 i0 = mod(i, 289.0); float2 i1 = mod(i + 1.0, 289.0);
            float a = hash(i0); float b = hash(float2(i1.x, i0.y)); float c = hash(float2(i0.x, i1.y)); float d = hash(i1);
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

    /**
     * Vitrail : rosace éclairée par derrière, dont chaque morceau de verre s'allume avec sa partie de la musique, et qui
     * projette de grands faisceaux colorés dans une pièce brumeuse (plus forts sur les basses, éclat au battement).
     */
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
            float j0 = floor((ang - ft * sp * 3.0) / 6.2831853 * cnt - off + 0.5);
            for (int k = -1; k <= 1; k++) {
                float j = j0 + float(k);
                float a = (j + off) * 6.2831853 / cnt + ft * sp * 3.0;
                float dd = length(p - r * float2(cos(a), sin(a)));
                if (dd < d1) { d2 = d1; d1 = dd; id = ri * 1000.0 + mod(j, cnt); } else if (dd < d2) { d2 = dd; }
            }
        }
        // Couleur d'un anneau de la rosace vu dans la direction ang (sans le plomb) : pour les faisceaux.
        float3 ringLight(float ang, float cnt, float sp, float off, float ri) {
            float x = (ang - ft * sp * 3.0) / 6.2831853 * cnt - off + 0.5;
            float j = mod(floor(x), cnt);
            float gap = smoothstep(0.5, 0.38, abs(fract(x) - 0.5));
            float lum = 0.3 + 2.2 * band(ri / 5.0 * 0.9 + mod(j, 4.0) * 0.03);
            return ringCol(ri, mod(j, 2.0)) * lum * gap;
        }
        float3 glass(float2 p, float flash) {
            float r = length(p);
            if (r > 0.965) { return float3(0.0); }
            if (r > 0.93) { return float3(22.0, 18.0, 26.0) / 255.0; }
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
                return float3(20.0 + 30.0 * (1.0 - lead), 18.0 + 26.0 * (1.0 - lead), 24.0 + 30.0 * (1.0 - lead)) / 255.0;
            }
            float ri = floor(id / 1000.0); float jj = id - ri * 1000.0;
            float lum = 0.35 + 2.0 * band(ri / 5.0 * 0.9 + mod(jj, 4.0) * 0.03);
            // Lumière qui enfle avec la musique et ondule doucement du centre vers le bord (jamais de retour à zéro).
            float wave = env * (0.5 + 0.5 * sin(r * 10.0 - ft * 4.0));
            lum += wave * 1.0;
            float k = lum * flash * (1.05 - 0.45 * min(1.0, d1 / 0.16));
            float2 q = p * 300.0;
            k *= 0.85 + 0.15 * sin(q.x * 0.21 + q.y * 0.17) * sin(q.y * 0.13 - q.x * 0.07);
            float3 g = ringCol(ri, mod(jj, 2.0));
            return (g * k * 1.15 + float3(0.18) * max(0.0, k - 1.0) + g * 0.08) * 1.15;
        }
        half4 main(float2 fc) {
            float2 p = (fc - res * 0.5) / (res.y * 0.5);
            float flash = 0.85 + env * 0.6 + bass * 0.25;
            // Rosace en haut de la nef, comme dans une cathédrale : la lumière descend vers le sol.
            const float W = 0.34;
            float2 C = float2(0.0, -0.5);
            float2 q = p - C;
            float r = length(q);
            if (r < W * 0.965) { return half4(half3(glass(q / W, flash)), 1.0); }
            float ang = atan(q.y, q.x);
            float2 dir = q / r;
            float d = r - W;
            // Couleur du verre traversé dans cette direction.
            float3 L = float3(240.0, 200.0, 80.0) / 255.0 * 0.5;
            L += ringLight(ang, 8.0, 0.05, 0.0, 1.0);
            L += ringLight(ang, 16.0, 0.03, 0.0, 3.0);
            L += ringLight(ang, 24.0, 0.02, 0.0, 5.0) * 1.3;
            L *= 1.0 / 2.8;
            // Grands faisceaux divins : sept colonnes de lumière qui descendent et balaient la nef, chacune portée par
            // sa partie de la musique (presque éteinte quand elle se tait, aveuglante quand elle donne).
            float shafts = 0.0;
            float3 tint = float3(0.0);
            for (int i = 0; i < 7; i++) {
                float fi = float(i);
                float a0 = 1.5708 + (fi - 3.0) * 0.36 + sin(ft * (0.17 + fi * 0.031) + fi * 2.3) * 0.22;
                float da = abs(ang - a0);
                float lv = band(0.03 + fi * 0.125);
                float w = 0.035 + 0.06 * lv + 0.02 * env;
                float prof = smoothstep(w, w * 0.1, da) + 0.25 * smoothstep(w * 3.0, w, da);
                float k = prof * (0.04 + 4.0 * lv * lv + 0.6 * env);
                shafts += k;
                tint += k * hsv(fract(0.08 + fi * 0.137 + ft * 0.01), 0.45, 1.0);
            }
            float3 beamCol = mix(tint / max(shafts, 0.001), float3(1.0, 0.92, 0.75), 0.45) * 0.6 + L * 0.6;
            // Fins rayons, et lumière qui coule vers le bas (plus vite quand ça s'emballe).
            float rays = 0.45 + 1.1 * pow(vnoise(float2(ang * 40.0, ft * 0.4)), 2.0);
            float flow = 0.6 + 0.4 * sin(d * 11.0 - ft * 6.0 + vnoise(dir * 7.0) * 6.0);
            // Brume qui dérive : la lumière l'accroche par endroits.
            float haze = 0.4 + 1.0 * fbm(p * 1.6 + float2(ft * 0.08, -ft * 0.05));
            float fall = exp(-d * 0.45);
            float3 c = float3(5.0, 4.0, 10.0) / 255.0;
            c += beamCol * shafts * rays * flow * haze * fall * 0.9;
            // Lueur de la rosace tout autour d'elle, qui enfle avec la musique.
            c += L * exp(-d * (7.0 - 4.0 * env)) * (0.35 + 1.0 * env) * flash;
            // Au battement, une onde de lumière part de la rosace et descend dans la nef.
            float wv = d - beat * 1.8;
            c += beamCol * min(shafts, 2.0) * exp(-wv * wv * 25.0) * exp(-beat * 1.2) * (0.4 + kick * 1.6) * 1.2;
            // Le sol : la lumière s'y pose en flaques.
            float floor0 = smoothstep(0.55, 1.0, p.y);
            c += beamCol * shafts * floor0 * (0.35 + 0.4 * haze) * fall;
            // Poussières qui scintillent dans les faisceaux.
            float2 g = p * 90.0 + float2(t * 0.6, t * 2.0);
            float2 gi = floor(g);
            float h = hash(mod(gi, 289.0));
            if (h > 0.975) {
                float2 o = float2(hash(mod(gi + 7.0, 289.0)), hash(mod(gi + 13.0, 289.0)));
                float dd = length(fract(g) - o);
                float tw = 0.5 + 0.5 * sin(t * 3.0 + h * 60.0);
                c += float3(1.0, 0.95, 0.85) * smoothstep(0.22, 0.0, dd) * tw * min(1.5, shafts * fall);
            }
            // Bords de la nef dans le noir.
            c *= 1.0 - 0.6 * smoothstep(0.8, 1.9, abs(p.x));
            // Tons doux : les plus fortes lumières saturent sans brûler.
            c = float3(1.0) - exp(-c * 1.3);
            if (r < W) { c = float3(22.0, 18.0, 26.0) / 255.0; }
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
            // Couleur : la rampe « magique » tournée selon la teinte vivante (elle dérive avec la musique).
            float3 col = magicRamp(f);
            float sh = hue / 360.0 - 0.75 + x * 0.15;
            float3 tinted = hsv(sh + f * 0.3, 0.85 * (1.0 - pow(clamp(f, 0.0, 1.0), 3.0)), min(1.0, f * 1.7)) + float3(1.0) * pow(max(0.0, f - 0.8), 2.0) * 3.0;
            col = mix(col, tinted, 0.75);
            return half4(half3(mix(bg, col, min(1.0, f * 4.0))), 1.0);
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

    /**
     * Aurore boréale (« Nébuleuse ») : trois rideaux de lumière, verts en bas et violets en haut, qui ondulent
     * au-dessus de montagnes sombres sous un ciel étoilé. Ils montent et brillent avec la musique ; à chaque battement,
     * une vague de lumière court le long des rideaux ; leurs rayons verticaux bougent avec le courant.
     */
    private const val AURORA = """
        half4 main(float2 fc) {
            float X = fc.x / res.y; float Y = 1.0 - fc.y / res.y;
            float3 col = mix(float3(0.02, 0.05, 0.10), float3(0.0, 0.01, 0.035), Y);
            float hs = hash(floor(fc / 3.0));
            if (hs > 0.9975) { col += float3(0.55) * (0.5 + 0.5 * sin(t * 1.5 + hs * 40.0)) * smoothstep(0.25, 0.6, Y); }
            float wave = env;
            for (int i = 0; i < 3; i++) {
                float fi = float(i);
                float wav = fbm(float2(X * (0.8 + fi * 0.35) + ft * 0.06 * (1.0 + fi * 0.5) + fi * 7.0, ft * 0.07 + fi * 3.0));
                float y0 = 0.36 + fi * 0.11 + (wav - 0.5) * 0.34 + 0.035 * sin(X * 3.0 + ft * 0.5 + fi * 2.0);
                float d = Y - y0;
                float h = 0.16 + 0.22 * band(0.08 + fi * 0.28) + bass * 0.10;
                float curtain = d < 0.0 ? exp(d * 70.0) : exp(-d / h);
                float rays = pow(0.35 + 0.65 * fbm(float2(X * 26.0 + wav * 7.0 + fi * 11.0, ft * 0.8 + fi * 5.0)), 1.7);
                float run = exp(-pow(fract(X * 0.22 - ft * 0.12 - fi * 0.31) * 5.0 - 2.5, 2.0) * 2.0);
                float k = curtain * rays * (0.45 + pulse * 0.55 + 0.25 * band(0.5) + 0.9 * wave * run);
                float hh = 0.36 + (hue / 360.0 - 0.5) * 0.08 - fi * 0.03;
                float3 c = mix(hsv(hh, 0.85, 1.0), hsv(hh + 0.42, 0.65, 1.0), smoothstep(0.0, h * 1.4, d));
                col += c * k * 0.85;
            }
            float m = 0.15 + 0.07 * fbm(float2(X * 1.6, 3.0)) + 0.025 * fbm(float2(X * 7.0, 1.0));
            if (Y < m) { col = float3(0.008, 0.012, 0.025) + col * 0.06; }
            return half4(half3(col), 1.0);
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

    /**
     * Lumières dansantes : des voiles de lumière colorée qui ondulent sur tout l'écran, comme un fluide. À chaque
     * battement, un tourbillon naît à un endroit tiré au hasard : le fluide y tourne vite puis se calme (~1 s) ; un
     * second, plus doux, suit les aigus. Le courant général accélère avec les basses.
     */
    private const val DANCE = """
        float2 swirl(float2 p, float2 c, float amt, float rad) {
            float2 d = p - c; float k = amt * exp(-dot(d, d) / rad);
            float cs = cos(k); float sn = sin(k);
            return c + float2(d.x * cs - d.y * sn, d.x * sn + d.y * cs);
        }
        half4 main(float2 fc) {
            float x = (fc.x - res.x * 0.5) / res.y; float y = (fc.y - res.y * 0.5) / res.y;
            // Deux tourbillons qui se promènent lentement (jamais de saut) ; leur force suit la musique, lissée.
            float2 c1 = float2(0.6 * sin(t * 0.13 + 1.0), 0.32 * sin(t * 0.17 + 2.0));
            float2 c2 = float2(0.55 * sin(t * 0.11 + 4.0), 0.3 * cos(t * 0.19));
            float2 p = swirl(float2(x, y), c1, 2.4 * env, 0.07);
            p = swirl(p, c2, 1.2 * hi + 0.8 * env, 0.10);
            float sc = 1.3;
            float2 q = float2(fbm(float2(p.x * sc + ft * 0.12, p.y * sc - ft * 0.08)), fbm(float2(p.x * sc + 5.2 - ft * 0.1, p.y * sc + 1.3 + ft * 0.07)));
            float2 r = float2(fbm(float2(p.x * sc + 3.5 * q.x + 1.7 + ft * 0.15, p.y * sc + 3.5 * q.y + 9.2)), fbm(float2(p.x * sc + 3.5 * q.x + 8.3, p.y * sc + 3.5 * q.y + 2.8 - ft * 0.12)));
            float f = fbm(float2(p.x * sc + 3.5 * r.x, p.y * sc + 3.5 * r.y));
            float2 d1 = float2(x, y) - c1;
            float local = 0.3 * env * exp(-dot(d1, d1) / 0.08);
            float bright = 0.8 + 0.45 * env + local;
            float k = smoothstep(0.18, 0.68, f);
            float3 c = hsv(hue / 360.0 + f * 0.55 + r.x * 0.3, 0.7, 0.22 + 0.9 * pow(k, 1.1) * bright);
            c += float3(1.0) * pow(max(0.0, k - 0.7), 2.0) * 2.0 * bright;
            return half4(half3(c), 1.0);
        }
    """
}
