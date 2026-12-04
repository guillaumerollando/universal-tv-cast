package com.rollandostudio.universaltvcast.data

import com.rollandostudio.universaltvcast.lan.LanStore
import org.junit.Assert.assertEquals
import org.junit.Test

class ResumeTest {
    @Test fun cinqSecondesAvant() {
        assertEquals(595.0, Resume.at(600.0, 3600.0, finished = false), 0.0)
        assertEquals(25.0, Resume.at(30.0, 3600.0, finished = false), 0.0)
    }

    @Test fun debutSiArreteAvant30s() {
        assertEquals(0.0, Resume.at(29.9, 3600.0, finished = false), 0.0)
        assertEquals(0.0, Resume.at(0.0, 0.0, finished = false), 0.0)
    }

    @Test fun debutSiFini() {
        assertEquals(0.0, Resume.at(3500.0, 3600.0, finished = true), 0.0)
    }

    @Test fun dureeInconnue() {
        // Durée pas encore connue (direct, serveur muet) : on reprend quand même.
        assertEquals(115.0, Resume.at(120.0, 0.0, finished = false), 0.0)
    }

    @Test fun finiPresque() {
        // Film de 2 h : fini 5 min avant la fin ; épisode de 25 min : environ 8 % avant.
        assertEquals(true, Resume.finished(6900.0, 7200.0, false))
        assertEquals(false, Resume.finished(6800.0, 7200.0, false))
        assertEquals(true, Resume.finished(1400.0, 1500.0, false))
        assertEquals(true, Resume.finished(10.0, 0.0, true))
    }

    @Test fun memeRegleVusEtRecents() {
        val w = LanStore.Watch(600.0, 3600.0, false)
        val r = Recent("t", "u", null, emptyMap(), null, 0L, pos = 600.0, dur = 3600.0)
        assertEquals(595.0, w.resumeAt, 0.0)
        assertEquals(595.0, r.resumeAt, 0.0)
        assertEquals(0.0, LanStore.Watch(3590.0, 3600.0, false).resumeAt, 0.0)
        assertEquals(0.0, r.copy(pos = 20.0).resumeAt, 0.0)
    }
}
