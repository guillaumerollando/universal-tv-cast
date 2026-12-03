package com.rollandostudio.universaltvcast.cast

import android.content.Context
import com.rollandostudio.universaltvcast.data.Look
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.rollandostudio.universaltvcast.R
import java.io.ByteArrayOutputStream

/**
 * Écran d'attente affiché sur la télé entre deux vidéos, à la fin d'une vidéo ou quand on arrête :
 * la télé reste sur le lecteur au lieu de repartir sur sa dernière source (HDMI…), et la vidéo suivante
 * démarre plus vite. Image 1920 × 1080 dessinée sur le téléphone, aux couleurs de l'appli.
 */
object IdleScreen {
    private var cached: Pair<String, ByteArray>? = null // (ce qui est affiché, image)

    /**
     * L'écran d'attente, selon le style choisi (pack soutien) : classique, photo ou message, avec le message perso.
     * Toujours une image fixe (la télé refuse qu'on la remplace pendant qu'elle l'affiche).
     */
    fun jpeg(ctx: Context): ByteArray {
        val look = com.rollandostudio.universaltvcast.data.Look
        val style = look.idleNow()
        val accent = look.accentNow().argb.toInt()
        val custom = look.messageNow()
        val photos = look.photos.value
        val photo = if (style == com.rollandostudio.universaltvcast.data.Look.Idle.PHOTO) photos.firstOrNull() else null
        val line = custom.ifEmpty { ctx.getString(R.string.tv_idle_line) }
        val bg = look.clockBg.value
        val key = "$style|$bg|$accent|$line|${photo?.name}"
        cached?.let { (k, b) -> if (k == key) return b }
        val bytes = when {
            // Sans texte choisi : l'exemple proposé dans le champ (« Bienvenue à la maison ! »), plutôt qu'une consigne.
            style == com.rollandostudio.universaltvcast.data.Look.Idle.MESSAGE -> message(ctx, accent, custom.ifEmpty { ctx.getString(R.string.style_message_hint) }, bg)
            photo != null -> photo(ctx, photo, accent, custom)
            else -> classic(ctx, line, accent)
        }
        cached = key to bytes
        return bytes
    }

    private fun fonts(ctx: Context): Pair<Typeface, Typeface> =
        (runCatching { ResourcesCompat.getFont(ctx, R.font.inter_display_extrabold) }.getOrNull() ?: Typeface.DEFAULT_BOLD) to
            (runCatching { ResourcesCompat.getFont(ctx, R.font.inter_regular) }.getOrNull() ?: Typeface.DEFAULT)

    private fun encode(bmp: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun alpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a shl 24)

    /**
     * Message (pack soutien) : le texte choisi en grand, centré, sur le fond [bg] à la couleur d'accent. Une image
     * fixe : elle dit ce qu'elle montre (l'ancienne horloge se figeait, la télé refusant une nouvelle image par minute).
     * Pas de signature du studio : c'est l'écran de ceux qui ont soutenu l'appli.
     */
    private fun message(ctx: Context, accent: Int, text: String, bg: Look.ClockBg): ByteArray {
        val w = 1920; val h = 1080
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        when (bg) {
            Look.ClockBg.BLACK -> c.drawColor(0xFF000000.toInt())
            Look.ClockBg.GRADIENT -> {
                p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), intArrayOf(mix(accent, 0xFF0B0C0F.toInt(), 0.55f), 0xFF0B0C0F.toInt(), mix(accent, 0xFF000000.toInt(), 0.8f)),
                    floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            }
            Look.ClockBg.GLOW -> {
                c.drawColor(0xFF0B0C0F.toInt())
                p.shader = RadialGradient(w / 2f, h * 0.45f, 1100f, intArrayOf(alpha(accent, 0x55), alpha(accent, 0)), null, Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            }
        }
        p.shader = null
        val (display, _) = fonts(ctx)
        // Le plus grand corps qui tienne en trois lignes au plus, dans 80 % de la largeur.
        val tp = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(display, Typeface.BOLD); color = 0xFFFFFFFF.toInt(); letterSpacing = -0.01f
        }
        val maxW = (w * 0.8f).toInt()
        var size = 190f
        var layout: android.text.StaticLayout
        while (true) {
            tp.textSize = size
            layout = android.text.StaticLayout.Builder.obtain(text, 0, text.length, tp, maxW)
                .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER).setLineSpacing(0f, 1.05f).build()
            if ((layout.lineCount <= 3 && layout.height < h * 0.6f) || size <= 70f) break
            size -= 10f
        }
        // Un trait de la couleur d'accent sous le texte.
        val top = (h - layout.height) / 2f - 30f
        c.save(); c.translate((w - maxW) / 2f, top); layout.draw(c); c.restore()
        p.color = accent; p.strokeWidth = 8f; p.strokeCap = Paint.Cap.ROUND
        val ly = top + layout.height + 70f
        c.drawLine(w / 2f - 70f, ly, w / 2f + 70f, ly, p)
        return encode(bmp)
    }

    /** Mélange [a] avec [b] ([t] = part de [b]). */
    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(x: Int, sh: Int) = (x shr sh) and 0xFF
        fun m(sh: Int) = (ch(a, sh) * (1 - t) + ch(b, sh) * t).toInt()
        return (0xFF shl 24) or (m(16) shl 16) or (m(8) shl 8) or m(0)
    }

    /** Une photo du téléphone en plein écran, assombrie en bas pour le message. */
    private fun photo(ctx: Context, f: java.io.File, accent: Int, message: String): ByteArray {
        val w = 1920; val h = 1080
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFF000000.toInt())
        val src = android.graphics.BitmapFactory.decodeFile(f.path)
        if (src != null) {
            // Remplit l'écran (recadrage au centre).
            val scale = maxOf(w.toFloat() / src.width, h.toFloat() / src.height)
            val dw = src.width * scale; val dh = src.height * scale
            c.drawBitmap(src, null, RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
            src.recycle()
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, h * 0.55f, 0f, h.toFloat(), 0x00000000, 0xCC000000.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null
        val (_, regular) = fonts(ctx)
        var y = h - 90f
        if (message.isNotEmpty()) {
            p.typeface = regular; p.textSize = 52f; p.color = 0xFFFFFFFF.toInt()
            c.drawText(message, 90f, y, p)
            y -= 80f
        }
        // Petite marque de l'appli, en bas à droite, à la couleur d'accent.
        val logo = ResourcesCompat.getDrawable(ctx.resources, R.drawable.ic_logo, null)?.mutate()
        logo?.let { it.setTint(accent); it.alpha = 210; it.setBounds(w - 150, h - 150, w - 80, h - 80); it.draw(c) }
        return encode(bmp)
    }

    /** L'écran d'origine (lueurs, logo, « Universal TV Cast »), à la couleur d'accent. */
    private fun classic(ctx: Context, line: String, accent: Int): ByteArray {
        val w = 1920
        val h = 1080
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFF0F1115.toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Lueurs de la couleur d'accent (haut gauche) et turquoise (bas droite), comme la carte d'accueil.
        p.shader = RadialGradient(260f, 120f, 1100f, intArrayOf(alpha(accent, 0x66), alpha(accent, 0)), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = RadialGradient(1700f, 1000f, 1000f, intArrayOf(0x5539A89A, 0x0039A89A), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null
        // Ondes de diffusion discrètes en bas à droite.
        p.style = Paint.Style.STROKE
        p.strokeWidth = 14f
        p.color = 0x14FFFFFF
        for (i in 1..4) {
            val r = 260f * i
            c.drawArc(RectF(w + 60f - r, h + 60f - r, w + 60f + r, h + 60f + r), 180f, 90f, false, p)
        }
        p.style = Paint.Style.FILL

        // Logo.
        val logo = ResourcesCompat.getDrawable(ctx.resources, R.drawable.ic_logo, null)?.mutate()
        val cx = w / 2f
        logo?.let {
            it.setTint(accent)
            it.setBounds((cx - 90).toInt(), 250, (cx + 90).toInt(), 430)
            it.draw(c)
        }
        val display = runCatching { ResourcesCompat.getFont(ctx, R.font.inter_display_extrabold) }.getOrNull() ?: Typeface.DEFAULT_BOLD
        val regular = runCatching { ResourcesCompat.getFont(ctx, R.font.inter_regular) }.getOrNull() ?: Typeface.DEFAULT
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.create(display, Typeface.BOLD)
        p.textSize = 40f
        p.letterSpacing = 0.35f
        p.color = accent
        c.drawText("UNIVERSAL", cx + 7f, 520f, p)
        p.letterSpacing = -0.02f
        p.textSize = 150f
        p.shader = LinearGradient(0f, 560f, 0f, 700f, 0xFFFFFFFF.toInt(), 0xFFECE7E1.toInt(), Shader.TileMode.CLAMP)
        c.drawText("TV Cast", cx, 680f, p)
        p.shader = null
        p.typeface = regular
        p.textSize = 44f
        p.letterSpacing = 0.01f
        p.color = 0xFFBDB6AD.toInt()
        c.drawText(line, cx, 800f, p)
        // Signature du studio en bas, petite et discrète (le logo, à défaut le nom).
        val studio = runCatching { android.graphics.BitmapFactory.decodeResource(ctx.resources, R.drawable.rollando_studio) }.getOrNull()
        if (studio != null) {
            val lw = 180f
            val lh = lw * studio.height / studio.width
            val sp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = 150 }
            // « by » devant le logo, posé sur la ligne de « Rollando. » ; l'ensemble est centré.
            p.textSize = 30f
            p.textAlign = Paint.Align.LEFT
            p.color = Color.argb(150, 255, 255, 255)
            val byW = p.measureText("by")
            val gap = 14f
            val left = cx - (byW + gap + lw) / 2
            val top = h - 60f - lh
            c.drawText("by", left, top + lh * 0.6f, p)
            c.drawBitmap(studio, null, RectF(left + byW + gap, top, left + byW + gap + lw, h - 60f), sp)
            studio.recycle()
        } else {
            p.textSize = 30f
            p.color = Color.argb(110, 255, 255, 255)
            c.drawText("by Rollando Studio", cx, h - 70f, p)
        }

        return encode(bmp)
    }
}
