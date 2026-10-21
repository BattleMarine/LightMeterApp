package com.lightmeter.app

import org.junit.Assert.*
import org.junit.Test

class HalfStopShutterPresetTest {
    @Test fun appHalfStopLabelsAndValuesUseTheConfirmed21Shutters() {
        val expected = listOf(2, 3, 4, 6, 8, 10, 15, 20, 30, 45, 60,
            90, 125, 180, 250, 350, 500, 750, 1000, 1500, 2000)
        assertEquals(expected.map { "1/$it" }, HalfStopShutterPreset.labels)
        assertEquals(expected.size, HalfStopShutterPreset.seconds.size)
        expected.forEachIndexed { index, denominator ->
            assertEquals(1.0 / denominator, HalfStopShutterPreset.seconds[index], 1e-15)
        }
        assertTrue(HalfStopShutterPreset.seconds.zipWithNext().all { (a, b) -> a > b })
    }

    @Test fun autoMeteringSelectsNewHalfStopValuesFromTheSameListAsTheCard() {
        for (denominator in listOf(45, 90, 180, 350, 750, 1500)) {
            val selection = StartupExposure.chooseShutter(
                ExposureReading(4.0, 1.0 / denominator, 100), 100, 4.0,
                HalfStopShutterPreset.seconds
            )
            assertEquals("1/$denominator", HalfStopShutterPreset.labels[selection.index])
            assertEquals(PresetExposureRange.WITHIN, selection.range)
        }
    }
}
