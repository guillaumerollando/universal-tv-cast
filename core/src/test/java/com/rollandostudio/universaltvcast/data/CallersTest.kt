package com.rollandostudio.universaltvcast.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallersTest {
    private val cert = "certificat de Contrechamp".toByteArray()
    private val other = "autre certificat".toByteArray()
    private val print = Callers.sha256(cert)

    @Test fun empreinteCommeKeytool() {
        // SHA-256 de « abc » (exemple connu), en majuscules séparées par « : ».
        assertEquals("BA:78:16:BF:8F:01:CF:EA:41:41:40:DE:5D:AE:22:23:B0:03:61:A3:96:17:7A:9C:B4:10:FF:61:F2:00:15:AD",
            Callers.sha256("abc".toByteArray()))
    }

    @Test fun seulementLesEmpreintesConnues() {
        assertTrue(Callers.trusted(listOf(cert), setOf(print)))
        assertFalse(Callers.trusted(listOf(other), setOf(print)))
        // Plusieurs signataires : tous doivent être connus.
        assertFalse(Callers.trusted(listOf(cert, other), setOf(print)))
        // Aucun certificat, ou aucune empreinte connue : refusé.
        assertFalse(Callers.trusted(emptyList(), setOf(print)))
        assertFalse(Callers.trusted(listOf(cert), emptySet()))
    }

    @Test fun cleDeDebugSeulementEnDebogage() {
        val debugKey = "FA:C6:17:45:DC:09:03:78:6F:B9:ED:E6:2A:96:2B:39:9F:73:48:F0:BB:6F:89:9B:83:32:66:75:91:03:3B:9C"
        assertTrue(debugKey in Callers.allowed(debug = true))
        assertFalse(debugKey in Callers.allowed(debug = false))
        assertFalse(Callers.allowed(debug = false).any { it.isBlank() })
    }
}
