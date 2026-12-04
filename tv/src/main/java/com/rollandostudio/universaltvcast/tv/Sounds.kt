package com.rollandostudio.universaltvcast.tv

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Les petits sons de l'interface, comme sur Netflix : un son très discret quand la sélection passe d'un élément à
 * l'autre, deux notes qui montent pour OK, deux qui descendent pour Retour. Doux et « éthérés », comme les dégradés de
 * l'appli ; fabriqués par `tools/sons/sons.py`, ambiance « souffle » choisie par Guillaume (res/raw/ui_*.ogg). Coupables dans les réglages.
 *
 * Le son de déplacement ne joue que juste après une flèche de la télécommande : pas quand l'appli place elle-même la
 * sélection (arrivée sur un écran, retour sur la vignette quittée).
 */
object UiSounds {
    private const val PREFS = "tv_ui"
    private var pool: SoundPool? = null
    private var move = 0; private var select = 0; private var back = 0
    private var prefs: android.content.SharedPreferences? = null

    var on by mutableStateOf(true)
        private set

    /** Dernière flèche de la télécommande (horloge système), voir [TvActivity.dispatchKeyEvent]. */
    @Volatile var lastArrow = 0L
    private var lastMove = 0L

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        on = prefs!!.getBoolean("sounds", true)
        pool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
            .also { p ->
                move = p.load(ctx, R.raw.ui_move, 1)
                select = p.load(ctx, R.raw.ui_select, 1)
                back = p.load(ctx, R.raw.ui_back, 1)
            }
    }

    fun toggle(v: Boolean) { on = v; prefs?.edit()?.putBoolean("sounds", v)?.apply() }

    fun move() {
        val now = SystemClock.uptimeMillis()
        // Flèche maintenue (défilement rapide) : pas plus d'un son toutes les 70 ms.
        if (now - lastArrow > 350 || now - lastMove < 70) return
        lastMove = now
        play(move, 0.7f)
    }

    fun select() = play(select, 0.8f)
    fun back() = play(back, 0.7f)

    private fun play(id: Int, vol: Float) {
        if (on && id != 0) pool?.play(id, vol, vol, 1, 0, 1f)
    }
}
