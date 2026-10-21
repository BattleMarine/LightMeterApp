package com.lightmeter.app

import org.junit.Assert.*
import org.junit.Test

class PreviewShutterBoundsTest {
    @Test fun wideSensorRangeKeepsBothExistingPreviewPolicyLimits() {
        val bounds = PreviewShutterBounds.fromSensorRange(1L, Long.MAX_VALUE)!!
        assertEquals(1_000L, bounds.minimumNanos)
        assertEquals(100_000_000L, bounds.maximumNanos)
        assertEquals(1_000L, bounds.clampNanos(1.0 / 2_000_000))
        assertEquals(100_000_000L, bounds.clampNanos(0.5))
    }

    @Test fun narrowerSensorRangeConstrainsBothRequestedAndFallbackShutters() {
        val bounds = PreviewShutterBounds.fromSensorRange(50_000L, 20_000_000L)!!
        assertEquals(50_000L, bounds.clampNanos(1.0 / 1_000_000))
        assertEquals(16_666_667L, bounds.clampNanos(1.0 / 60))
        assertEquals(20_000_000L, bounds.clampNanos(0.5))
        assertEquals(20_000_000L, bounds.clampNanos(0.06))
        assertEquals(50_000L, bounds.clampNanos(0.00001))
    }

    @Test fun partialOverlapUsesTheIntersectionRatherThanEitherWholeRange() {
        val lowerClipped = PreviewShutterBounds.fromSensorRange(1L, 20_000_000L)!!
        assertEquals(1_000L, lowerClipped.minimumNanos)
        assertEquals(20_000_000L, lowerClipped.maximumNanos)
        val upperClipped = PreviewShutterBounds.fromSensorRange(50_000L, 1_000_000_000L)!!
        assertEquals(50_000L, upperClipped.minimumNanos)
        assertEquals(100_000_000L, upperClipped.maximumNanos)
    }

    @Test fun missingOrMalformedSensorRangeDoesNotPermitManualExposure() {
        for ((lower, upper) in listOf(null to null, null to 10_000L, 1_000L to null,
            0L to 10_000L, -1L to 10_000L, 1_000L to 0L,
            1_000L to -1L, 20_000L to 10_000L)) {
            assertNull(PreviewShutterBounds.fromSensorRange(lower, upper))
        }
    }

    @Test fun disjointRangesDoNotRelaxPreviewPolicyOrRequestUnsupportedTimes() {
        assertNull(PreviewShutterBounds.fromSensorRange(1L, 999L))
        assertNull(PreviewShutterBounds.fromSensorRange(100_000_001L, 1_000_000_000L))
        assertNull(PreviewShutterBounds.fromSensorRange(Long.MAX_VALUE - 1L, Long.MAX_VALUE))
    }

    @Test fun aSingleSupportedTimeAtEitherPolicyBoundaryIsValid() {
        for ((lower, upper, expected) in listOf(
            Triple(1L, 1_000L, 1_000L),
            Triple(100_000_000L, Long.MAX_VALUE, 100_000_000L),
            Triple(7_000L, 7_000L, 7_000L)
        )) {
            val bounds = PreviewShutterBounds.fromSensorRange(lower, upper)!!
            assertEquals(expected, bounds.clampNanos(0.5))
            assertEquals(expected, bounds.clampNanos(1e-12))
        }
    }

    @Test fun nanosecondRoundingAndSecondsRoundTripStayInsideOddSensorBounds() {
        val bounds = PreviewShutterBounds.fromSensorRange(3_333_333L, 55_555_555L)!!
        for (seconds in listOf(1e-300, 0.0033333326, 1.0 / 60, 0.0555555554, 0.5, Double.MAX_VALUE)) {
            val nanos = bounds.clampNanos(seconds)
            assertTrue(nanos in 3_333_333L..55_555_555L)
            assertEquals(nanos, bounds.clampNanos(bounds.clampSeconds(seconds)))
        }
    }

    @Test fun restoredManualRequestsMustStillFitTheCurrentCameraRange() {
        val bounds = PreviewShutterBounds.fromSensorRange(50_000L, 20_000_000L)!!
        assertFalse(bounds.containsNanos(null))
        assertFalse(bounds.containsNanos(49_999L))
        assertTrue(bounds.containsNanos(50_000L))
        assertTrue(bounds.containsNanos(16_666_667L))
        assertTrue(bounds.containsNanos(20_000_000L))
        assertFalse(bounds.containsNanos(20_000_001L))
    }

    @Test fun diagnosticLimitFlagIncludesFasterAndSlowerDeviceLimits() {
        val bounds = PreviewShutterBounds.fromSensorRange(50_000L, 20_000_000L)!!
        assertTrue(bounds.limits(0.00001))
        assertFalse(bounds.limits(0.00005))
        assertFalse(bounds.limits(0.02))
        assertTrue(bounds.limits(0.03))
    }

    @Test fun invalidRequestedDurationsCannotProduceManualSensorValues() {
        val bounds = PreviewShutterBounds.fromSensorRange(1_000L, 100_000_000L)!!
        for (seconds in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.0, -1.0)) {
            assertThrows(IllegalArgumentException::class.java) { bounds.clampNanos(seconds) }
        }
    }
}
