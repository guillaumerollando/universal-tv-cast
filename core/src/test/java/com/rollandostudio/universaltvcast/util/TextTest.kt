package com.rollandostudio.universaltvcast.util

import org.junit.Assert.assertEquals
import org.junit.Test

class TextTest {
    @Test fun fold() = assertEquals("amelie et l'ete", Text.fold("Amélie et L'Été"))
    @Test fun key() = assertEquals("canalplussport1", Text.key("Canal+ Sport 1"))
    @Test fun words() = assertEquals(listOf("l", "ete", "meurtrier"), Text.words("L'Été meurtrier"))
    @Test fun clock() {
        assertEquals("4:05", Text.clock(245.0))
        assertEquals("1:02:33", Text.clock(3753.0))
        assertEquals("0:00", Text.clock(-3.0))
    }
}
