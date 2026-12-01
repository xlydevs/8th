package com.xly.u_8th

import com.xly.u_8th.data.ArtSquare
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtSquareTest {
    @Test fun squareArtIsKept() {
        assertFalse(ArtSquare.needsCrop(720, 720))
        assertFalse(ArtSquare.needsCrop(1000, 990))
        assertFalse(ArtSquare.needsCrop(0, 0))
    }

    @Test fun targetSideIsCenterSquareCappedAt1200() {
        org.junit.Assert.assertEquals(720, ArtSquare.targetSide(1280, 720))
        org.junit.Assert.assertEquals(1200, ArtSquare.targetSide(3000, 3000))
        org.junit.Assert.assertEquals(500, ArtSquare.targetSide(500, 640))
    }

    @Test fun widescreenThumbnailIsCropped() {
        assertTrue(ArtSquare.needsCrop(1280, 720))
        assertTrue(ArtSquare.needsCrop(480, 360))
        assertTrue(ArtSquare.needsCrop(600, 800))
    }
}
