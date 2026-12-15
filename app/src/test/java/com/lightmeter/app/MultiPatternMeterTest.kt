package com.lightmeter.app

import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class MultiPatternMeterTest {
    private fun measure(width: Int, height: Int, pixel: (Int, Int) -> Int): Double {
        val bytes = ByteArray(width * height) { pixel(it % width, it / width).toByte() }
        return MultiPatternMeter.sample(ByteBuffer.wrap(bytes), width, 1, 0, 0, width, height)!!
    }

    private fun uniform(code: Int) = measure(127, 83) { _, _ -> code }

    @Test fun grayIsZeroAndDoublingTheSignalAboveBlackAddsGammaStops() {
        assertEquals(0.0, uniform(118), 1e-9)
        assertEquals(-2.2, uniform(67), 1e-9)
        assertEquals(2.2, uniform(220), 1e-9)
        assertTrue(uniform(117) < 0.0)
        assertTrue(uniform(119) > 0.0)
    }

    @Test fun fullyClippedFramesHaveFiniteReadingsAtBothBounds() {
        assertEquals(-6.0, uniform(0), 1e-9)
        assertEquals(uniform(0), uniform(16), 1e-9)
        assertEquals(2.4252, uniform(255), 1e-4)
        assertEquals(uniform(255), uniform(235), 1e-9)
    }

    @Test fun tinyCropsDoNotNeedPopulatedOuterZones() {
        assertEquals(0.0, measure(1, 1) { _, _ -> 118 }, 1e-9)
        assertEquals(2.2, measure(2, 3) { _, _ -> 220 }, 1e-9)
    }

    @Test fun zonesAverageLightBeforeTakingTheLog() {
        // Half the pixels are black, so each zone loses one stop from Y=220.
        val stops = measure(10, 5) { x, _ -> if (x % 2 == 0) 16 else 220 }
        assertEquals(1.2, stops, 1e-9)
    }

    @Test fun downsamplingAlternatingColumnsDoesNotLockOntoOneParity() {
        for (phase in 0..1) {
            val stops = measure(90, 90) { x, _ -> if (x % 2 == phase) 16 else 220 }
            assertEquals(1.2, stops, 0.05)
        }
    }

    @Test fun sameSizeBrightPatchHasMoreInfluenceAtTheCenter() {
        val center = measure(100, 100) { x, y -> if (x in 40..59 && y in 40..59) 180 else 118 }
        val corner = measure(100, 100) { x, y -> if (x < 20 && y < 20) 180 else 118 }
        assertTrue(corner > 0.0)
        assertTrue(center > 2 * corner)
    }

    @Test fun brightBorderLiftsButDoesNotOverwhelmADarkCenter() {
        val backlit = measure(50, 50) { x, y -> if (x in 10..39 && y in 10..39) 90 else 255 }
        assertTrue(backlit > uniform(90))
        assertTrue(backlit < 0.0)
    }

    @Test fun isolatedHighlightsHaveDiminishingInfluenceWithoutBeingDiscarded() {
        fun corner(code: Int) = measure(5, 5) { x, y -> if (x == 0 && y == 0) code else 118 }
        assertTrue(corner(255) > corner(160))
        assertTrue(corner(255) / uniform(255) < corner(160) / uniform(160))
        assertTrue(corner(0) in -0.2..-0.01)
    }

    @Test fun positionedReadOnlyPlaneMatchesPackedCropWithoutNeedingFinalPadding() {
        val plane = ByteBuffer.allocateDirect(512)
        val origin = 5
        val rowStride = 40
        val pixelStride = 3
        val left = 2
        val top = 3
        fun index(x: Int, y: Int) = origin + (top + y) * rowStride + (left + x) * pixelStride
        val expected = measure(11, 7) { x, y ->
            val code = 40 + x * 14 + y * 8
            plane.put(index(x, y), code.toByte())
            code
        }
        val limit = index(10, 6) + 1
        val buffer = plane.asReadOnlyBuffer()
        buffer.position(origin)
        buffer.limit(limit)
        val actual = MultiPatternMeter.sample(buffer, rowStride, pixelStride, left, top, 11, 7)
        assertEquals(expected, actual!!, 1e-9)
        assertEquals(origin, buffer.position())
        assertEquals(limit, buffer.limit())
    }

    @Test fun rejectsTruncatedCropEvenIfMissingByteWouldNotBeSampled() {
        val buffer = ByteBuffer.allocate(20_000)
        buffer.position(5)
        buffer.limit(5 + 120 * 100 - 1)
        assertNull(MultiPatternMeter.sample(buffer, 120, 1, 0, 0, 120, 100))
        assertEquals(5, buffer.position())
        assertEquals(12_004, buffer.limit())
    }

    @Test fun rejectsInvalidStridesCoordinatesAndRowsThatWrap() {
        val y = ByteBuffer.allocate(128)
        for (invalid in listOf(0, -1)) {
            assertNull(MultiPatternMeter.sample(y, invalid, 1, 0, 0, 1, 1))
            assertNull(MultiPatternMeter.sample(y, 8, invalid, 0, 0, 1, 1))
            assertNull(MultiPatternMeter.sample(y, 8, 1, 0, 0, invalid, 1))
            assertNull(MultiPatternMeter.sample(y, 8, 1, 0, 0, 1, invalid))
        }
        assertNull(MultiPatternMeter.sample(y, 8, 1, -1, 0, 1, 1))
        assertNull(MultiPatternMeter.sample(y, 8, 1, 0, -1, 1, 1))
        assertNull(MultiPatternMeter.sample(y, 8, 2, 1, 0, 4, 3))
        assertNull(MultiPatternMeter.sample(ByteBuffer.allocate(0), 1, 1, 0, 0, 1, 1))
    }

    @Test fun largeInputsCannotWrapBackToReadableOffsets() {
        val y = ByteBuffer.allocate(64)
        val max = Int.MAX_VALUE
        assertNull(MultiPatternMeter.sample(y, max, max, max, 0, max, 1))
        assertNull(MultiPatternMeter.sample(y, max, 1, 0, max, 1, max))
        assertNull(MultiPatternMeter.sample(y, 4, 1, 0, 1 shl 30, 1, 1))
        assertNull(MultiPatternMeter.sample(y, 4, 4, 1 shl 30, 0, 1, 1))
    }
}
