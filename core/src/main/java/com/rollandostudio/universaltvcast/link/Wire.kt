package com.rollandostudio.universaltvcast.link

import android.util.Base64
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Ce que le téléphone et la télé s'échangent sur le Wi-Fi de la maison, sans serveur ni compte :
 *  - trames : 4 octets de longueur, puis un objet JSON (UTF-8) ;
 *  - liaison : chacun envoie sa clé publique (ECDH P-256), la clé commune en est tirée (HKDF-SHA256), et le
 *    téléphone prouve qu'il a vu le code affiché par la télé (HMAC de ce code avec la clé commune). Une écoute du
 *    réseau ne révèle rien ; la télé limite les essais de code ;
 *  - ensuite, chaque message est chiffré et authentifié (AES-GCM) avec la clé gardée de part et d'autre.
 */
object Wire {
    const val SERVICE = "_tvcastlink._tcp."
    private val rnd = SecureRandom()
    private const val MAX = 8 * 1024 * 1024

    fun write(out: DataOutputStream, o: JSONObject) {
        val b = o.toString().toByteArray(Charsets.UTF_8)
        out.writeInt(b.size); out.write(b); out.flush()
    }

    fun read(inp: DataInputStream): JSONObject {
        val n = inp.readInt()
        require(n in 1..MAX) { "trame trop longue" }
        val b = ByteArray(n); inp.readFully(b)
        return JSONObject(String(b, Charsets.UTF_8))
    }

    fun b64(b: ByteArray): String = Base64.encodeToString(b, Base64.NO_WRAP)
    fun unb64(s: String): ByteArray = Base64.decode(s, Base64.NO_WRAP)

    fun keyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    /** Clé commune (32 octets) tirée des deux clés publiques. */
    fun shared(mine: KeyPair, theirs: ByteArray): ByteArray {
        val pub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(theirs))
        val secret = KeyAgreement.getInstance("ECDH").apply { init(mine.private); doPhase(pub, true) }.generateSecret()
        return hkdf(secret, "tvcast-link-v1".toByteArray())
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)

    private fun hkdf(ikm: ByteArray, info: ByteArray): ByteArray {
        val prk = hmac(ByteArray(32), ikm)
        return hmac(prk, info + byteArrayOf(1))
    }

    /** Preuve qu'on a vu le code de la télé. */
    fun proof(key: ByteArray, code: String): String = b64(hmac(key, ("pair:$code").toByteArray()))

    fun seal(key: ByteArray, o: JSONObject): JSONObject {
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)) }
        return JSONObject().put("iv", b64(iv)).put("ct", b64(c.doFinal(o.toString().toByteArray(Charsets.UTF_8))))
    }

    fun open(key: ByteArray, o: JSONObject): JSONObject {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, unb64(o.getString("iv"))))
        }
        return JSONObject(String(c.doFinal(unb64(o.getString("ct"))), Charsets.UTF_8))
    }

    fun randomId(): String = ByteArray(9).also { rnd.nextBytes(it) }.let { b64(it).replace('/', '_').replace('+', '-') }
}
