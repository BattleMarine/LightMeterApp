package com.lightmeter.app

import kotlin.math.PI
import kotlin.math.sqrt

internal enum class SpotSize(val areaFraction: Double) {
    SMALL(0.01), MEDIUM(0.025), LARGE(0.05);

    companion object {
        fun restore(name: String?): SpotSize = entries.firstOrNull { it.name == name } ?: MEDIUM
    }
}

/** Coordinates relative to the visible crop, not to the full sensor. */
@ConsistentCopyVisibility
internal data class SpotRegion private constructor(
    val x: Double, val y: Double, val rx: Double, val ry: Double
) {
    companion object {
        fun inView(x: Double, y: Double, width: Int, height: Int, size: SpotSize): SpotRegion {
            require(width > 0 && height > 0 && x.isFinite() && y.isFinite())
            val radius = minOf(sqrt(width.toDouble() * height * size.areaFraction / PI),
                minOf(width, height) / 2.0)
            val rx = radius / width
            val ry = radius / height
            return SpotRegion(x.coerceIn(rx, 1 - rx), y.coerceIn(ry, 1 - ry), rx, ry)
        }
    }

    // Undo the front preview mirror, then CameraX's clockwise display rotation.
    fun inCrop(rotation: Int, mirrored: Boolean): SpotRegion {
        val u = if (mirrored) 1 - x else x
        return when (rotation) {
            0 -> SpotRegion(u, y, rx, ry)
            90 -> SpotRegion(y, 1 - u, ry, rx)
            180 -> SpotRegion(1 - u, 1 - y, rx, ry)
            270 -> SpotRegion(1 - y, u, ry, rx)
            else -> error("Unexpected image rotation: $rotation")
        }
    }
}

// Identity separates queued samples even across MULTI -> SPOT -> MULTI.
internal class MeterTarget(val spot: SpotRegion? = null)
