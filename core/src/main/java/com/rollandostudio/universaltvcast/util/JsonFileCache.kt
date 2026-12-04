package com.rollandostudio.universaltvcast.util

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Un cache de réponses (TMDB, annuaire, Wikipédia, vidéos du réseau) gardé dans un fichier JSON à lui, plutôt que
 * dans une clé des préférences d'Android réécrite en entier à chaque réponse.
 *
 * - Au plus [max] entrées : au-delà, celle dont on s'est servi il y a le plus longtemps part.
 * - Lu au premier usage, sous verrou : aucun fil ne voit un cache vide pendant la lecture (et ne l'écrit pas ainsi).
 * - Écrit au plus toutes les [delayMs] ms, sur un fil à part ; [flush] écrit tout de suite.
 * - [legacy] : les données d'avant (préférences), reprises une seule fois à la première lecture puis effacées par
 *   [dropLegacy], une fois le fichier écrit. Les entrées du fichier passent avant.
 *
 * [file] null : rien sur le disque (moteur pas encore prêt, tests).
 */
class JsonFileCache(
    private val file: () -> File?,
    private val max: Int,
    private val delayMs: Long = 3000,
    private val legacy: (() -> List<Pair<String, JSONObject>>)? = null,
    private val dropLegacy: (() -> Unit)? = null,
) {
    private val map = object : LinkedHashMap<String, JSONObject>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, JSONObject>?) = size > max
    }
    private var loaded = false
    private val write = DelayedWrite(delayMs)

    /** La réponse gardée pour [key] (elle devient la plus récente). */
    operator fun get(key: String): JSONObject? = synchronized(map) { load(); map[key] }

    /** Sans compter comme un usage (l'ordre d'éviction ne bouge pas). */
    fun contains(key: String): Boolean = synchronized(map) { load(); map.containsKey(key) }

    operator fun set(key: String, value: JSONObject) {
        synchronized(map) { load(); map[key] = value }
        changed()
    }

    fun remove(key: String) {
        synchronized(map) { load(); map.remove(key) }
        changed()
    }

    val size: Int get() = synchronized(map) { load(); map.size }

    /** Une valeur gardée a été modifiée sur place : à écrire. */
    fun changed() = write.later { writeNow() }

    /** Écrit tout de suite ce qui attend. */
    fun flush() = write.flush()

    /** Oublie tout (fichier compris). */
    fun clear() {
        synchronized(map) { loaded = true; map.clear() }
        write.now { file()?.delete() }
    }

    /** Toutes les entrées, de la plus ancienne à la plus récente (copie). */
    fun entries(): List<Pair<String, JSONObject>> = synchronized(map) { load(); map.entries.map { it.key to it.value } }

    private fun load() {
        if (loaded) return
        // Pas encore de fichier (moteur pas prêt) : en mémoire seulement, on relira plus tard.
        val f = file() ?: return
        val disk = ArrayList<Pair<String, JSONObject>>()
        runCatching {
            if (f.exists()) {
                val a = JSONArray(f.readText())
                for (i in 0 until a.length()) a.getJSONArray(i).let { disk += it.getString(0) to it.getJSONObject(1) }
            }
        }
        val old = runCatching { legacy?.invoke() }.getOrNull().orEmpty()
        // Du plus ancien au plus récent : les données d'avant, le fichier, ce qui est déjà en mémoire (qui l'emporte).
        val mine = map.entries.map { it.key to it.value }
        map.clear()
        (old + disk + mine).forEach { (k, v) -> map.remove(k); map[k] = v }
        loaded = true
        if (legacy != null) {
            // Reprise des données d'avant : écrites tout de suite, puis effacées des préférences.
            if (old.isNotEmpty() && runCatching { Disk.writeAtomic(f, text()) }.isFailure) return
            runCatching { dropLegacy?.invoke() }
        }
    }

    private fun text(): String {
        val a = JSONArray()
        map.entries.forEach { (k, v) -> a.put(JSONArray().put(k).put(v)) }
        return a.toString()
    }

    private fun writeNow() {
        val f = file() ?: return
        // Jamais lu : écrire maintenant effacerait le fichier.
        if (!synchronized(map) { load(); loaded }) return
        // Une valeur modifiée par un autre fil pendant qu'on l'écrit : on réessaiera au prochain tour.
        val t = runCatching { synchronized(map) { text() } }.getOrElse { changed(); return }
        runCatching { Disk.writeAtomic(f, t) }
    }
}

/**
 * Un cache par langue (ou par autre clé) : la langue du téléphone change, on passe à son fichier à elle (celui de
 * l'autre langue est écrit avant).
 */
class JsonFileCacheByKey(private val make: (String) -> JsonFileCache) {
    @Volatile private var cur: Pair<String, JsonFileCache>? = null

    fun of(key: String): JsonFileCache {
        cur?.takeIf { it.first == key }?.let { return it.second }
        return synchronized(this) {
            cur?.takeIf { it.first == key }?.second ?: make(key).also { cur?.second?.flush(); cur = key to it }
        }
    }
}
