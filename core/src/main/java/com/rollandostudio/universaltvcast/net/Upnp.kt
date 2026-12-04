package com.rollandostudio.universaltvcast.net

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Le langage commun des appareils du réseau (UPnP) : recherche SSDP, commandes SOAP, descriptions XML. Partagé par
 * les télés (DLNA « MediaRenderer ») et les serveurs multimédias (« MediaServer »).
 */
object Upnp {
    const val SSDP_ADDR = "239.255.255.250"
    private val LOCATION = Regex("(?im)^location:\\s*(\\S+)")

    /**
     * Recherche SSDP pendant [timeoutMs] : la demande part trois fois (toutes les 1,2 s) pour chacune des [targets],
     * et chaque réponse est remise à [onReply] (texte, adresse de l'appareil).
     */
    fun search(targets: List<String>, timeoutMs: Long, onReply: (String, String?) -> Unit) {
        DatagramSocket(null).use { sock ->
            sock.reuseAddress = true
            sock.bind(InetSocketAddress(Net.localIp()?.let { InetAddress.getByName(it) }, 0))
            sock.soTimeout = 300
            val group = InetAddress.getByName(SSDP_ADDR)
            val start = System.currentTimeMillis()
            var rounds = 0
            val buf = ByteArray(8192)
            while (System.currentTimeMillis() - start < timeoutMs) {
                if (rounds < 3 && System.currentTimeMillis() - start >= rounds * 1200L) {
                    for (st in targets) {
                        val msg = ("M-SEARCH * HTTP/1.1\r\nHOST: $SSDP_ADDR:1900\r\nMAN: \"ssdp:discover\"\r\n" +
                            "MX: 2\r\nST: $st\r\nUSER-AGENT: Android UPnP/1.0 UniversalTVCast/1.0\r\n\r\n").toByteArray()
                        runCatching { sock.send(DatagramPacket(msg, msg.size, group, 1900)) }
                    }
                    rounds++
                }
                val p = DatagramPacket(buf, buf.size)
                try { sock.receive(p) } catch (_: SocketTimeoutException) { continue }
                onReply(String(p.data, 0, p.length), p.address?.hostAddress)
            }
        }
    }

    /** Adresse de la description annoncée dans un message SSDP (« LOCATION: … »). */
    fun location(text: String): String? = LOCATION.find(text)?.groupValues?.get(1)?.trim()

    /** Commande SOAP [action] au service [type] : (code HTTP, texte de la réponse, erreur comprise). */
    fun soap(url: String, type: String, action: String, args: List<Pair<String, String>>, readTimeout: Int): Pair<Int, String> {
        val body = buildString {
            append("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
            append("<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" ")
            append("s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>")
            append("<u:$action xmlns:u=\"$type\">")
            for ((k, v) in args) append("<$k>").append(esc(v)).append("</$k>")
            append("</u:$action></s:Body></s:Envelope>")
        }.toByteArray()
        return Http.post(url, body, mapOf(
            "Content-Type" to "text/xml; charset=\"utf-8\"",
            "SOAPACTION" to "\"$type#$action\"",
        ), connectTimeout = 5000, readTimeout = readTimeout)
    }

    /** Document XML (description d'appareil, DIDL-Lite), sans espaces de noms ni entités externes. */
    fun xml(bytes: ByteArray): Document = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = false
        isExpandEntityReferences = false
    }.newDocumentBuilder().parse(ByteArrayInputStream(bytes))

    /** Texte de la première balise [tag] sous [e], tel quel ; null si elle n'y est pas. */
    fun text(e: Element, tag: String): String? {
        val n = e.getElementsByTagName(tag)
        return if (n.length > 0) n.item(0).textContent else null
    }

    /** Texte échappé d'une réponse SOAP (le DIDL-Lite d'un « Browse », la liste des formats d'une télé). */
    fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&apos;", "'").replace("&amp;", "&")

    fun esc(s: String) = buildString(s.length + 16) {
        for (c in s) when (c) {
            '&' -> append("&amp;"); '<' -> append("&lt;"); '>' -> append("&gt;")
            '"' -> append("&quot;"); '\'' -> append("&apos;"); else -> append(c)
        }
    }
}
