package com.lightmeter.app

import org.junit.Assert.*
import org.junit.Test

class PanelLayoutTest {
    private fun PanelLayout.video(available: Int) =
        available - header - meter - card - 2 * cardGap - 1 - buttonGap - PanelLayout.BUTTON_HEIGHT

    @Test fun typicalPhonesLeaveHalfToFiftyFivePercentForVideo() {
        for (height in listOf(640, 693, 780, 800, 832, 891)) {
            val sizes = PanelLayout.fit(height, 0, 32)
            assertTrue(sizes.video(height - 32).toDouble() / height in 0.50..0.55)
        }
    }

    @Test fun insetsReduceSpacingBeforeCardHeight() {
        val roomy = PanelLayout.fit(891, 0, 32)
        val smaller = PanelLayout.fit(891, 28, 48)
        assertEquals(148, roomy.card)
        assertEquals(roomy.card, smaller.card)
        assertTrue(roomy.cardGap > smaller.cardGap)
        assertTrue(smaller.video(891 - 28 - 48) >= 891 / 2)
    }

    @Test fun shortAndTallWindowsKeepControlsUsable() {
        assertEquals(50, PanelLayout.BUTTON_HEIGHT)
        for (height in 480..1150) {
            val sizes = PanelLayout.fit(height, 0, 32)
            assertTrue(sizes.card in 114..148)
            assertTrue(sizes.header in 48..54)
            assertTrue(sizes.meter in 59..67)
            assertTrue(sizes.cardGap in 5..18)
            assertTrue(sizes.video(height - 32) >= 150)
        }
    }
}
