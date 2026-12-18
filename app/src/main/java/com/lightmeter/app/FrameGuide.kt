package com.lightmeter.app

import kotlin.math.ceil

internal enum class FrameGuide(val ratioText: String, private val ratio: Double?, film: String? = null) {
    OFF("OFF", null),
    SQUARE("1:1", 1.0, "6x6"),
    FORMAT_135("3:2", 3.0 / 2, "135"),
    FOUR_THIRDS("4:3", 4.0 / 3, "6x4.5"),
    FORMAT_6X7("7:6", 7.0 / 6, "6x7"),
    WIDE("16:9", 16.0 / 9);

    val label = if (film == null) ratioText else "$ratioText ($film)"

    companion object {
        fun restore(name: String?): FrameGuide = entries.firstOrNull { it.name == name } ?: OFF
    }

    fun bounds(width: Int, height: Int, footerClearance: Int = 0): GuideBounds? {
        if (ratio == null || width <= 0 || height <= 0) return null
        // Keep the same crop through AUTO and SPOT, even while their controls are hidden.
        val reserve = footerClearance.coerceIn(0, height / 2)
        val available = minOf(height * 0.90, height * 0.95 - reserve)
        val frameWidth = minOf(width * 0.90, available * ratio)
        val freeHeight = height - frameWidth / ratio
        val bottom = maxOf(freeHeight / 2, reserve.toDouble())
        return GuideBounds((1 - frameWidth / width) / 2, (freeHeight - bottom) / height, bottom / height)
    }
}

/** The two horizontal margins are equal, even when the frame moves up. */
internal data class GuideBounds(val insetX: Double, val insetY: Double, val bottomInset: Double) {
    // Undo the preview rotation. Front mirroring only swaps identical horizontal margins.
    fun inCrop(width: Int, height: Int, rotation: Int): CropInsets {
        val rotated = rotation == 90 || rotation == 270
        val horizontal = if (rotated) height else width
        val vertical = if (rotated) width else height
        // Round inward so pixels outside the guide cannot affect MULTI.
        val side = ceil(horizontal * insetX - 1e-9).toInt()
        val top = ceil(vertical * insetY - 1e-9).toInt()
        val bottom = ceil(vertical * bottomInset - 1e-9).toInt()
        return when (rotation) {
            90 -> CropInsets(top, side, bottom, side)
            180 -> CropInsets(side, bottom, side, top)
            270 -> CropInsets(bottom, side, top, side)
            else -> CropInsets(side, top, side, bottom)
        }
    }
}

internal data class CropInsets(val left: Int, val top: Int, val right: Int, val bottom: Int)
