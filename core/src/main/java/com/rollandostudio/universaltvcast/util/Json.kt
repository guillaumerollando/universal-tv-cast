package com.rollandostudio.universaltvcast.util

import org.json.JSONArray
import org.json.JSONObject

// Petites aides pour lire du JSON sans réécrire chaque fois « (0 until a.length()).map { a.getJSONObject(it) } ».

/** Les objets d'un tableau JSON (null : aucun). */
fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }

/** Les textes d'un tableau JSON (null : aucun). */
fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }

/** Un objet JSON « { clé: texte } » (en-têtes HTTP…) en table (null : vide). */
fun JSONObject?.toStringMap(): Map<String, String> =
    if (this == null) emptyMap() else keys().asSequence().associateWith { getString(it) }

/** Les objets d'un JSON « { clé: objet } », dans l'ordre des clés (ce qui n'est pas un objet est sauté). */
fun JSONObject.entryList(): List<Pair<String, JSONObject>> =
    keys().asSequence().mapNotNull { k -> optJSONObject(k)?.let { k to it } }.toList()
