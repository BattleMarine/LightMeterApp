package com.lightmeter.app

import kotlin.math.roundToLong

/** Intersection of the device's nanosecond range and the preview shutter policy. */
internal class PreviewShutterBounds private constructor(
    val minimumNanos: Long,
    val maximumNanos: Long
) {
    fun containsNanos(nanos: Long?): Boolean = nanos != null && nanos in minimumNanos..maximumNanos

    fun clampNanos(seconds: Double): Long {
        require(seconds.isFinite() && seconds > 0.0)
        return (seconds * 1_000_000_000.0).roundToLong().coerceIn(minimumNanos, maximumNanos)
    }

    fun clampSeconds(seconds: Double): Double = clampNanos(seconds) / 1_000_000_000.0

    fun limits(seconds: Double): Boolean =
        seconds < minimumNanos / 1_000_000_000.0 || seconds > maximumNanos / 1_000_000_000.0

    companion object {
        // Unknown, malformed or disjoint ranges cannot authorize a manual sensor request.
        fun fromSensorRange(lowerNanos: Long?, upperNanos: Long?): PreviewShutterBounds? {
            if (lowerNanos == null || upperNanos == null || lowerNanos <= 0L ||
                upperNanos <= 0L || lowerNanos > upperNanos) return null
            val minimum = maxOf(1_000L, lowerNanos)
            val maximum = minOf(100_000_000L, upperNanos)
            return if (minimum <= maximum) PreviewShutterBounds(minimum, maximum) else null
        }
    }
}
