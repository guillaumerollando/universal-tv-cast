package com.rollandostudio.universaltvcast.data

/** Les notes ramenées sur 10, d'où qu'elles viennent : certaines sources la donnent sur 100 (« 74 » → 7,4). */
object Ratings {
    /** Sur 10, telle quelle (0 compris : pour trier). */
    fun scale(r: Double): Double = if (r > 10) r / 10 else r

    /** Sur 10 ; null si absente ou nulle (rien à afficher). */
    fun normalize(r: Double?): Double? = r?.let(::scale)?.takeIf { it > 0 }
}
