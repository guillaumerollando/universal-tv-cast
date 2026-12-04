package com.rollandostudio.universaltvcast.util

import org.json.JSONObject

/** Les objets d'un JSON « { clé: objet } », dans l'ordre des clés (ce qui n'est pas un objet est sauté). */
fun JSONObject.entryList(): List<Pair<String, JSONObject>> =
    keys().asSequence().mapNotNull { k -> optJSONObject(k)?.let { k to it } }.toList()
