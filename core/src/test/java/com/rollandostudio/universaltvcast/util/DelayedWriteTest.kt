package com.rollandostudio.universaltvcast.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

class DelayedWriteTest {
    @Test fun plusieursDemandesUneSeuleEcriture() {
        val out = CopyOnWriteArrayList<Int>()
        val w = DelayedWrite(100)
        for (i in 1..20) w.later { out += i }
        assertEquals(emptyList<Int>(), out.toList()) // rien tout de suite
        val end = System.currentTimeMillis() + 3000
        while (out.isEmpty() && System.currentTimeMillis() < end) Thread.sleep(10)
        Thread.sleep(200)
        assertEquals(listOf(20), out.toList()) // la dernière, une seule fois
    }

    @Test fun maintenantRemplaceCeQuiAttend() {
        val out = CopyOnWriteArrayList<String>()
        val w = DelayedWrite(100)
        w.later { out += "ancien" }
        w.now { out += "neuf" }
        Thread.sleep(300)
        assertEquals(listOf("neuf"), out.toList())
        assertFalse(w.waiting)
    }

    @Test fun flushEcritCeQuiAttend() {
        val out = CopyOnWriteArrayList<String>()
        val w = DelayedWrite(60_000)
        w.later { out += "a" }
        w.flush()
        assertEquals(listOf("a"), out.toList())
        w.flush()
        assertEquals(listOf("a"), out.toList())
    }
}
