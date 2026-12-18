package com.lightmeter.app

import kotlin.math.roundToInt

/** Vertical dimensions in dp. The system insets are not part of the control panel. */
internal data class PanelLayout(
    val header: Int,
    val meter: Int,
    val card: Int,
    val cardGap: Int,
    val buttonGap: Int
) {
    companion object {
        const val BUTTON_HEIGHT = 50

        fun fit(height: Int, topInset: Int, bottomInset: Int): PanelLayout {
            // Aim for 54% video. Spend the available space on touch targets before whitespace.
            val budget = (height * 0.46).roundToInt() - topInset - bottomInset
            val fixed = 48 + 59 + 114 + 2 * 5 + 5 + 1 + BUTTON_HEIGHT
            val extra = (budget - fixed).coerceAtLeast(0)
            val card = 114 + extra.coerceAtMost(34)
            val spacing = (extra - 34).coerceIn(0, 49)
            val header = 48 + spacing * 6 / 49
            val meter = 59 + spacing * 8 / 49
            val cardGap = 5 + spacing * 13 / 49
            val buttonGap = 5 + spacing * 9 / 49
            return PanelLayout(header, meter, card, cardGap, buttonGap)
        }
    }
}
