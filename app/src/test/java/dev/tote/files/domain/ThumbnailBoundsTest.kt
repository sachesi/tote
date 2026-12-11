package dev.tote.files.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThumbnailBoundsTest {

    @Test
    fun validatesDimensionAndPixelCaps() {
        assertTrue(ThumbnailBounds.isValidSourceDimensions(4000, 3000))
        assertTrue(ThumbnailBounds.isValidSourceDimensions(16_384, 3_906))
        assertFalse(ThumbnailBounds.isValidSourceDimensions(0, 100))
        assertFalse(ThumbnailBounds.isValidSourceDimensions(16_385, 100))
        assertFalse(ThumbnailBounds.isValidSourceDimensions(10_000, 10_000))
        assertFalse(ThumbnailBounds.isValidSourceDimensions(Int.MAX_VALUE, Int.MAX_VALUE))
    }

    @Test
    fun calculatesPowerOfTwoSampleSize() {
        assertEquals(1, ThumbnailBounds.calculateSampleSize(200, 200, targetPx = 320))
        assertEquals(4, ThumbnailBounds.calculateSampleSize(1600, 1200, targetPx = 320))
        assertEquals(1, ThumbnailBounds.calculateSampleSize(0, 0, targetPx = 320))
    }
}
