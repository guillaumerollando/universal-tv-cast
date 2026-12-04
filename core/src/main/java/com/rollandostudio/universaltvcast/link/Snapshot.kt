package com.rollandostudio.universaltvcast.link

import android.content.Context
import com.rollandostudio.universaltvcast.lan.LanStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Les réglages que le téléphone recopie vers la télé reliée : favoris, historique, dossiers du réseau (mots de passe
 * compris), listes de chaînes, sources, ambiances, style, pack soutien. Ce sont les préférences du moteur, telles
 * quelles (même code des deux côtés), sauf les mots de passe du réseau, rechiffrés par la télé.
 *
 * Sur la télé, une recopie reçue est gardée dans un fichier et appliquée au démarrage de l'appli, avant que le moteur
 * ne lise ses réglages ; l'appli redémarre d'elle-même si on n'est pas en train de regarder.
 */
object Snapshot {
    private val PREFS = listOf("library", "lan", "iptv", "xtream", "sources", "ambiance", "look", "videotheque", "profiles")
    private const val PENDING = "link-pending.json"

    fun export(ctx: Context): JSONObject {
        // Ce qui attend d'être écrit (avancement de la lecture) part d'abord : la copie est à jour.
        com.rollandostudio.universaltvcast.data.Library.flush(); LanStore.flush()
        val out = JSONObject()
        for (name in PREFS) {
            val o = JSONObject()
            ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (k, v) ->
                if (k.startsWith("pw:")) return@forEach
                val t = when (v) {
                    is String -> JSONObject().put("s", v)
                    is Boolean -> JSONObject().put("b", v)
                    is Int -> JSONObject().put("i", v)
                    is Long -> JSONObject().put("l", v)
                    is Float -> JSONObject().put("f", v.toDouble())
                    is Set<*> -> JSONObject().put("set", JSONArray(v.map { it.toString() }))
                    else -> null
                }
                t?.let { o.put(k, it) }
            }
            if (name == "lan") o.put("media", JSONObject().put("s", LanStore.mediaJson()))
            out.put(name, o)
        }
        out.put("pw", JSONObject(LanStore.exportPasswords() as Map<*, *>))
        val owned = ctx.getSharedPreferences("support", Context.MODE_PRIVATE).getBoolean("owned", false)
        out.put("pack", owned)
        // Les listes de chaînes elles-mêmes (fichiers M3U gardés par le téléphone, compressés), 6 Mo au plus.
        val files = JSONObject(); var total = 0L
        File(ctx.filesDir, "iptv").listFiles()?.sortedBy { it.length() }?.forEach { f ->
            if (total + f.length() > 6_000_000L) return@forEach
            total += f.length()
            files.put("iptv/" + f.name, Wire.b64(gzip(f.readBytes())))
        }
        out.put("files", files)
        return out
    }

    /** Fusion de deux historiques au format enregistré : une entrée par adresse, la plus récente (« time »). */
    private fun mergeJson(a: String, b: String): String {
        val all = (runCatching { JSONArray(a) }.getOrDefault(JSONArray()).let { x -> (0 until x.length()).map { x.getJSONObject(it) } } +
            runCatching { JSONArray(b) }.getOrDefault(JSONArray()).let { x -> (0 until x.length()).map { x.getJSONObject(it) } })
        val best = all.groupBy { it.optString("url") }.values.map { g -> g.maxBy { it.optLong("time") } }.sortedByDescending { it.optLong("time") }.take(60)
        return JSONArray(best).toString()
    }

    private fun gzip(b: ByteArray): ByteArray = java.io.ByteArrayOutputStream().also { o -> java.util.zip.GZIPOutputStream(o).use { it.write(b) } }.toByteArray()
    private fun gunzip(b: ByteArray): ByteArray = java.util.zip.GZIPInputStream(b.inputStream()).use { it.readBytes() }

    /** Télé : garde la recopie pour le prochain démarrage. */
    fun keep(ctx: Context, snap: JSONObject) = File(ctx.filesDir, PENDING).writeText(snap.toString())

    /** Télé, au démarrage, avant le moteur : applique la recopie gardée, s'il y en a une. */
    fun applyPending(ctx: Context): Boolean {
        val f = File(ctx.filesDir, PENDING)
        if (!f.exists()) return false
        val snap = runCatching { JSONObject(f.readText()) }.getOrNull()
        f.delete()
        snap ?: return false
        for (name in PREFS) {
            val o = snap.optJSONObject(name) ?: continue
            // L'historique de la télé n'est pas remplacé : il est fusionné avec celui du téléphone (le plus récent gagne).
            // De même pour ce qui a été vu, et où l'on en est, et pour la liste des profils (un par clé : chaque profil
            // a son historique et ses « vu ») : la télé garde ce qu'elle a vu elle-même.
            fun merged(k: String) = (name == "library" && (k == "recents" || k.startsWith("recents:"))) ||
                (name == "lan" && (k == "watched" || k.startsWith("watched:"))) || (name == "profiles" && k == "list")
            val tvOwn = ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all.filter { (k, v) -> merged(k) && v is String }.mapValues { it.value as String }
            val e = ctx.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            // Les mots de passe déjà enregistrés sur la télé restent ; le reste est remplacé par celui du téléphone.
            val keepPw = ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all.filterKeys { it.startsWith("pw:") }
            e.clear()
            keepPw.forEach { (k, v) -> e.putString(k, v as String) }
            o.keys().forEach { k ->
                val t = o.getJSONObject(k)
                when {
                    t.has("s") -> e.putString(k, t.getString("s"))
                    t.has("b") -> e.putBoolean(k, t.getBoolean("b"))
                    t.has("i") -> e.putInt(k, t.getInt("i"))
                    t.has("l") -> e.putLong(k, t.getLong("l"))
                    t.has("f") -> e.putFloat(k, t.getDouble("f").toFloat())
                    t.has("set") -> e.putStringSet(k, t.getJSONArray("set").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() })
                }
            }
            tvOwn.forEach { (k, tv) ->
                val phone = o.optJSONObject(k)?.optString("s")
                e.putString(k, when (name) {
                    "library" -> if (phone != null) mergeJson(tv, phone) else tv
                    "lan" -> LanStore.mergeWatchedJson(tv, phone)
                    else -> com.rollandostudio.universaltvcast.data.Profiles.mergeJson(tv, phone)
                })
            }
            e.commit()
        }
        snap.optJSONObject("files")?.let { files ->
            files.keys().forEach { k ->
                if (!k.startsWith("iptv/") || k.contains("..")) return@forEach
                File(ctx.filesDir, k).apply { parentFile?.mkdirs() }.writeBytes(gunzip(Wire.unb64(files.getString(k))))
            }
        }
        LanStore.init(ctx)
        LanStore.absorbMedia()
        snap.optJSONObject("pw")?.let { pw -> LanStore.importPasswords(pw.keys().asSequence().associateWith { pw.getString(it) }) }
        // Pack soutien pris sur le téléphone : il vaut aussi sur la télé (même personne, téléphone relié par code).
        // Retenu à part (« fromPhone ») : la vérification de la boutique de la télé ne doit pas le retirer.
        ctx.getSharedPreferences("support", Context.MODE_PRIVATE).edit().putBoolean("fromPhone", snap.optBoolean("pack"))
            .apply { if (snap.optBoolean("pack")) putBoolean("owned", true) }.commit()
        return true
    }
}
