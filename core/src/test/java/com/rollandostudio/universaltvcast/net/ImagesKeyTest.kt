package com.rollandostudio.universaltvcast.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ImagesKeyTest {
    /** Une affiche en vignette et la même en grand sont deux images distinctes (en mémoire comme sur le disque). */
    @Test fun keyIncludesSize() {
        val u = "https://images.metahub.space/poster/medium/tt0111161/img"
        assertNotEquals(Images.key(u, 200), Images.key(u, 1280))
        assertEquals(Images.key(u, 400), Images.key(u, 400))
        // Même forme que le nom des fichiers du disque (« taille|adresse »), gardée telle quelle.
        assertEquals("400|$u", Images.key(u, 400))
    }
}
