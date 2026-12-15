package com.lightmeter.app

import org.junit.Assert.*
import org.junit.Test

class LiveMeterTest {
    private val meter = LiveMeter()
    private val exposure = ExposureReading(4.0, 1.0 / 125.0, 100)
    private val cards = MeteringCards(4.0, 1.0 / 125.0, 100)

    @Test fun postRawBoostChangesProcessedImageButNotFilm() {
        val raw = ExposureReading.from(4.0, 8_000_000L, 100)!!
        val processed = ExposureReading.from(4.0, 8_000_000L, 100, 200)!!
        assertEquals(1.0, raw.settingE() - processed.settingE(), 1e-8)
        assertEquals(200, processed.iso)
        assertEquals(raw, ExposureReading.from(4.0, 8_000_000L, 100, 100))
        assertNull(ExposureReading.from(4.0, 8_000_000L, 100, 0))
        assertEquals(1, StartupExposure.choose(ExposurePriority.APERTURE, processed, cards,
            listOf(0.008, 0.016)).index)
    }

    @Test fun onlySameFramePairsInEitherOrder() {
        assertNull(meter.offset(cards))
        assertFalse(meter.capture(10, exposure))
        assertFalse(meter.sample(11, 1.0))
        assertTrue(meter.sample(10, 0.0))
        assertEquals(0.0, meter.offset(cards)!!, 1e-8)
        assertTrue(meter.capture(11, exposure))
        assertEquals(1.0, meter.offset(cards)!!, 1e-8)
        assertFalse(meter.sample(10, -5.0))
        assertFalse(meter.capture(10, exposure))
        assertEquals(1.0, meter.offset(cards)!!, 1e-8)
    }

    @Test fun equivalentSensorSettingsDoNotShiftSceneAndCardsHaveCorrectSigns() {
        meter.capture(1, exposure)
        meter.sample(1, 0.0)
        meter.capture(2, exposure.copy(iso = 200))
        meter.sample(2, 1.0)
        assertEquals(0.0, meter.offset(cards)!!, 1e-8)
        assertEquals(-2.0, meter.offset(cards.copy(aperture = 8.0))!!, 1e-8)
        assertEquals(1.0, meter.offset(cards.copy(filmIso = 200))!!, 1e-8)
        assertEquals(-1.0, meter.offset(cards.copy(seconds = 1.0 / 250))!!, 1e-8)
    }

    @Test fun expiredOrInvalidPairsNeverProduceAReading() {
        meter.capture(10, exposure)
        meter.reset()
        assertFalse(meter.sample(10, 0.0))
        assertFalse(meter.sample(11, Double.NaN))
        assertFalse(meter.capture(11, exposure))
        for (t in 12L..65L) meter.capture(t, exposure)
        assertFalse(meter.sample(12, 3.0))
        assertNull(meter.offset(cards))
        assertTrue(meter.sample(65, -1.0))
        meter.reset()
        assertNull(meter.offset(cards))
    }

    @Test fun movementIsFilteredButLargeSceneChangesAreImmediate() {
        meter.sample(1, 0.0)
        meter.capture(1, exposure)
        meter.capture(2, exposure)
        meter.sample(2, -0.5)
        assertTrue(meter.offset(cards)!! in -0.49..-0.01)
        meter.sample(3, -4.0)
        meter.capture(3, exposure)
        assertEquals(-4.0, meter.offset(cards)!!, 1e-8)
    }

    @Test fun zeroCompensationAndSuccessiveIncrementsRespectLimits() {
        val step = 1.0 / 3.0
        assertEquals(3, compensationIndex(0, 1.0, step, -6, 6))
        assertEquals(6, compensationIndex(3, 1.0, step, -6, 6))
        assertEquals(6, compensationIndex(6, 0.0, step, -6, 6))
        assertEquals(3, compensationIndex(6, -1.0, step, -6, 6))
        assertEquals(-6, compensationIndex(-5, -1.0, step, -6, 6))
        assertEquals(0, compensationIndex(3, 1.0, 0.0, 0, 0))
        assertEquals(0, compensationIndex(0, 1.0, Double.NaN, 0, 0))
    }

    @Test fun offGridSpeedHasRealNeighborsUntilUserChangesFilm() {
        val preset = listOf(25, 50, 100, 200, 400)
        val withFilm = StartupExposure.withFilmIso(preset, 125)
        assertEquals(listOf(25, 50, 100, 125, 200, 400), withFilm)
        assertSame(preset, StartupExposure.withFilmIso(preset, 100))
        assertEquals(3, withFilm.indexOf(125))
        assertFalse(125 in preset)
    }
}
