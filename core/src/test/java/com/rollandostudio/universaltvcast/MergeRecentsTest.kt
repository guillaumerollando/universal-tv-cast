package com.rollandostudio.universaltvcast

import com.rollandostudio.universaltvcast.data.Library
import com.rollandostudio.universaltvcast.data.Recent
import org.junit.Assert.assertEquals
import org.junit.Test

/** Historiques du téléphone et de la télé reliée : une entrée par vidéo, la plus récente gagne. */
class MergeRecentsTest {
    private fun r(url: String, time: Long, pos: Double) = Recent(title = url, url = url, mime = null, headers = emptyMap(), pageUrl = null, time = time, pos = pos)

    @Test fun laPlusRecenteGagne() {
        val phone = listOf(r("a", 100, 10.0), r("b", 50, 5.0))
        val tv = listOf(r("a", 200, 900.0), r("c", 150, 30.0))
        val m = Library.mergeRecentLists(phone, tv)
        assertEquals(listOf("a", "c", "b"), m.map { it.url })
        assertEquals(900.0, m.first().pos, 0.0)
    }

    @Test fun rienDeLAutreCote() {
        val phone = listOf(r("a", 100, 10.0))
        assertEquals(phone, Library.mergeRecentLists(phone, emptyList()))
    }
}
