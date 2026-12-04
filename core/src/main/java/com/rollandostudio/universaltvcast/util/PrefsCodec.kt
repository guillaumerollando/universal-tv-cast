package com.rollandostudio.universaltvcast.util

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Les préférences d'Android en JSON, avec leur type (un nombre entier n'est pas un nombre long pour Android), pour la
 * sauvegarde et pour la recopie vers la télé : un seul format pour les deux.
 *
 * Une valeur : {"s": "…"}, {"b": true}, {"i": 1}, {"l": 1}, {"f": 1.5} ou {"set": ["…"]} (le format de la recopie,
 * que les télés déjà installées savent lire). Les sauvegardes d'avant ({"t": "s", "v": "…"}) restent lisibles.
 */
object PrefsCodec {
    fun encode(v: Any?): JSONObject? = when (v) {
        is String -> JSONObject().put("s", v)
        is Boolean -> JSONObject().put("b", v)
        is Int -> JSONObject().put("i", v)
        is Long -> JSONObject().put("l", v)
        is Float -> JSONObject().put("f", v.toDouble())
        is Set<*> -> JSONObject().put("set", JSONArray(v.map { it.toString() }))
        else -> null
    }

    /** Toutes les valeurs de [all] (préférences.all), sauf les clés [skip]. */
    fun encodeAll(all: Map<String, *>, skip: (String) -> Boolean = { false }): JSONObject = JSONObject().apply {
        all.forEach { (k, v) -> if (!skip(k)) encode(v)?.let { put(k, it) } }
    }

    /** La valeur, avec son type ; null : illisible. */
    fun decode(o: JSONObject): Any? = runCatching {
        if (o.has("t") && o.has("v")) when (o.getString("t")) { // sauvegardes d'avant
            "b" -> o.getBoolean("v")
            "i" -> o.getInt("v")
            "l" -> o.getLong("v")
            "f" -> o.getDouble("v").toFloat()
            "set" -> o.getJSONArray("v").strings().toSet()
            else -> o.optString("v")
        } else when {
            o.has("s") -> o.getString("s")
            o.has("b") -> o.getBoolean("b")
            o.has("i") -> o.getInt("i")
            o.has("l") -> o.getLong("l")
            o.has("f") -> o.getDouble("f").toFloat()
            o.has("set") -> o.getJSONArray("set").strings().toSet()
            else -> null
        }
    }.getOrNull()

    fun decodeAll(o: JSONObject): Map<String, Any> =
        o.keys().asSequence().mapNotNull { k -> o.optJSONObject(k)?.let { decode(it) }?.let { k to it } }.toMap()

    /** Écrit [v] (une valeur lue par [decode]) avec son type. */
    fun put(ed: SharedPreferences.Editor, k: String, v: Any) {
        when (v) {
            is String -> ed.putString(k, v)
            is Boolean -> ed.putBoolean(k, v)
            is Int -> ed.putInt(k, v)
            is Long -> ed.putLong(k, v)
            is Float -> ed.putFloat(k, v)
            is Set<*> -> ed.putStringSet(k, v.map { it.toString() }.toSet())
        }
    }

    private fun JSONArray.strings() = (0 until length()).map { getString(it) }
}
