package com.lightmeter.app

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt

/** Log exposure settings normalized to ISO 100, not the brightness of the scene. */
internal fun settingE(aperture: Double, seconds: Double, iso: Int): Double =
    log2(aperture * aperture / seconds) - log2(iso / 100.0)

internal fun ExposureReading.settingE() = settingE(aperture, seconds, iso)

// Compensation requests set an absolute index. The physical reading already contains
// the effect of the last applied index, so only the additional residual is converted.
internal fun compensationIndex(
    applied: Int, residual: Double, step: Double, lower: Int, upper: Int
): Int {
    if (!step.isFinite() || step <= 0.0 || !residual.isFinite() || lower > upper) return 0
    return (applied + residual / step).roundToInt().coerceIn(lower, upper)
}

/**
 * CameraX images and Camera2 results may arrive in either order. Only join the
 * same capture, never a nearby sensor value across a manual exposure transition.
 * All methods run on the UI thread. No images are retained.
 */
internal class LiveMeter {
    private data class Capture(val setting: Double, val autoCandidate: Boolean)
    private val captures = linkedMapOf<Long, Capture>()
    private val samples = linkedMapOf<Long, Double>()
    private var lastTimestamp = 0L
    var scene: Double? = null
        private set
    var autoScene: Double? = null
        private set

    fun reset() {
        captures.clear()
        samples.clear()
        scene = null
        autoScene = null
        lastTimestamp = 0L
    }

    fun capture(timestamp: Long, exposure: ExposureReading, autoCandidate: Boolean = false): Boolean {
        val setting = exposure.settingE()
        if (timestamp <= lastTimestamp || !setting.isFinite()) return false
        captures[timestamp] = Capture(setting, autoCandidate)
        if (captures.size > 48) captures.remove(captures.keys.first())
        return receive(timestamp)
    }

    fun sample(timestamp: Long, stops: Double): Boolean {
        if (timestamp <= lastTimestamp || !stops.isFinite()) return false
        samples[timestamp] = stops
        if (samples.size > 48) samples.remove(samples.keys.first())
        return receive(timestamp)
    }

    fun offset(cards: MeteringCards): Double? =
        scene?.minus(settingE(cards.aperture, cards.seconds, cards.filmIso))

    private fun receive(timestamp: Long): Boolean {
        val capture = captures[timestamp] ?: return false
        val stops = samples.remove(timestamp) ?: return false
        captures.remove(timestamp)
        // Positive offsets mean more light than the meter reference. Filter the
        // scene estimate, never the user's dial movement.
        val measured = capture.setting + stops
        autoScene = measured.takeIf { capture.autoCandidate }
        val prior = scene
        scene = if (capture.autoCandidate || prior == null || abs(measured - prior) >= 1.0 ||
            timestamp - lastTimestamp > 1_000_000_000L) measured
        else prior + 0.4 * (measured - prior)
        lastTimestamp = timestamp
        return true
    }
}
