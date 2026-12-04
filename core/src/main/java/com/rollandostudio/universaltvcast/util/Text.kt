package com.rollandostudio.universaltvcast.util

import java.text.Normalizer
import java.util.Locale

/**
 * Les petites règles d'écriture communes au moteur, au téléphone et à la télé : comparer des noms sans se soucier
 * des accents ni des majuscules, écrire un temps de lecture. Une seule version de chacune, pour toute l'appli.
 */
object Text {
    private val MARKS = Regex("\\p{M}+")
    private val NOT_ALNUM = Regex("[^a-z0-9]+")

    /** « Amélie » → « amelie » : sans accents, en minuscules (pour chercher et comparer). */
    fun fold(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "").lowercase(Locale.ROOT)

    /** Clé d'un nom de chaîne : « Canal+ Sport » → « canalplussport » (lettres et chiffres seulement). */
    fun key(s: String): String = fold(s).replace("+", "plus").replace(NOT_ALNUM, "")

    /** Les mots d'un nom, sans accents ni ponctuation : « L'Été meurtrier » → [l, ete, meurtrier]. */
    fun words(s: String): List<String> = fold(s).split(NOT_ALNUM).filter { it.isNotEmpty() }

    /** Position dans une vidéo, comme sur un lecteur : « 4:05 », « 1:02:33 ». */
    fun clock(sec: Double): String {
        val t = sec.toLong().coerceAtLeast(0)
        return if (t >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", t / 3600, t / 60 % 60, t % 60)
        else String.format(Locale.ROOT, "%d:%02d", t / 60, t % 60)
    }
}
