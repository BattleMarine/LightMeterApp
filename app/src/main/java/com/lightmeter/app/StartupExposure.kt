package com.lightmeter.app

import kotlin.math.abs
import kotlin.math.roundToInt

internal data class ExposureReading(val aperture: Double, val seconds: Double, val iso: Int) {
    companion object {
        fun from(aperture: Double?, nanos: Long?, iso: Int?, postRawBoost: Int? = null): ExposureReading? {
            if (aperture == null || !aperture.isFinite() || aperture <= 0.0 ||
                nanos == null || nanos <= 0L || iso == null || iso <= 0) return null
            val effectiveIso = iso * ((postRawBoost ?: 100) / 100.0)
            if (effectiveIso < 1.0 || effectiveIso > Int.MAX_VALUE) return null
            return ExposureReading(aperture, nanos / 1_000_000_000.0, effectiveIso.roundToInt())
        }
    }
}

internal enum class PresetExposureRange { WITHIN, TOO_BRIGHT, TOO_DARK }

internal enum class ExposurePriority(val code: String) {
    APERTURE("A"), SHUTTER("S");

    companion object {
        fun restore(saved: String?): ExposurePriority = entries.firstOrNull { it.code == saved } ?: APERTURE
    }
}

internal data class ExposureSelection(
    val index: Int, val range: PresetExposureRange,
    val priority: ExposurePriority = ExposurePriority.APERTURE
)

internal data class ExpectedExposureRequest(
    val aeMode: Int,
    val nanos: Long? = null,
    val iso: Int? = null,
    val aperture: Float? = null,
    val compensation: Int? = null
) {
    // Only identify the submitted request. Actual sensor values may be clamped by hardware.
    fun matches(
        requestAeMode: Int?, resultAeMode: Int?, requestNanos: Long?, requestIso: Int?,
        requestAperture: Float?, requestCompensation: Int?
    ): Boolean = requestAeMode == aeMode && resultAeMode == aeMode &&
        (nanos == null || requestNanos == nanos) && (iso == null || requestIso == iso) &&
        (aperture == null || requestAperture == aperture) &&
        (compensation == null || requestCompensation == compensation)
}

internal class StartupAeProbe {
    var lastReading: ExposureReading? = null
        private set

    fun reset() { lastReading = null }

    fun observe(reading: ExposureReading?, converged: Boolean?): ExposureReading? {
        if (reading == null) return null
        lastReading = reading
        return reading.takeIf { converged == true }
    }
}

internal data class MeteringCards(val aperture: Double, val seconds: Double, val filmIso: Int)

/** One press is a transaction; cards are committed only after preview application succeeds. */
internal class OneShotMetering {
    enum class Stage { IDLE, MEASURING, APPLYING, RESTORING }
    var stage = Stage.IDLE
        private set
    var cards: MeteringCards? = null
        private set
    var priority = ExposurePriority.APERTURE
        private set
    private var selection: ExposureSelection? = null
    val busy: Boolean get() = stage != Stage.IDLE

    fun begin(settings: MeteringCards, ready: Boolean, selectedPriority: ExposurePriority = ExposurePriority.APERTURE): Boolean {
        if (!ready || busy) return false
        cards = settings
        priority = selectedPriority
        selection = null
        stage = Stage.MEASURING
        return true
    }

    fun observe(reading: ExposureReading?, converged: Boolean?, candidates: List<Double>): ExposureSelection? {
        if (reading == null || converged != true) return null
        return observeScene(reading.settingE(), candidates)
    }

    fun observeScene(scene: Double, candidates: List<Double>): ExposureSelection? {
        if (stage != Stage.MEASURING || !scene.isFinite()) return null
        val settings = cards ?: return null
        return StartupExposure.chooseScene(priority, scene, settings, candidates).also {
            selection = it
            stage = Stage.APPLYING
        }
    }

    fun applied(): ExposureSelection? {
        if (stage != Stage.APPLYING) return null
        return selection.also { cancel() }
    }

    fun restore(): Boolean {
        if (!busy) return false
        selection = null
        stage = Stage.RESTORING
        return true
    }

    fun restored(): Boolean {
        if (stage != Stage.RESTORING) return false
        cancel()
        return true
    }

    fun cancel() {
        stage = Stage.IDLE
        cards = null
        selection = null
    }
}

internal object StartupExposure {
    fun choose(priority: ExposurePriority, reading: ExposureReading, cards: MeteringCards,
               candidates: List<Double>): ExposureSelection = when (priority) {
        ExposurePriority.APERTURE -> chooseShutter(reading, cards.filmIso, cards.aperture, candidates)
        ExposurePriority.SHUTTER -> chooseAperture(reading, cards.filmIso, cards.seconds, candidates)
    }

    fun chooseAperture(reading: ExposureReading, filmIso: Int, seconds: Double,
                       candidates: List<Double>): ExposureSelection =
        chooseScene(ExposurePriority.SHUTTER, reading.settingE(),
            MeteringCards(reading.aperture, seconds, filmIso), candidates)

    fun chooseShutter(
        reading: ExposureReading,
        filmIso: Int,
        aperture: Double,
        candidates: List<Double>
    ): ExposureSelection = chooseScene(ExposurePriority.APERTURE, reading.settingE(),
        MeteringCards(aperture, reading.seconds, filmIso), candidates)

    fun chooseScene(priority: ExposurePriority, scene: Double, cards: MeteringCards,
                    candidates: List<Double>): ExposureSelection {
        require(scene.isFinite() && cards.filmIso > 0)
        require(candidates.isNotEmpty() && candidates.all { it.isFinite() && it > 0 })
        val settings = candidates.map { value ->
            when (priority) {
                ExposurePriority.APERTURE -> settingE(cards.aperture, value, cards.filmIso)
                ExposurePriority.SHUTTER -> settingE(value, cards.seconds, cards.filmIso)
            }
        }
        require(settings.all { it.isFinite() })
        val index = settings.indices.minBy { abs(settings[it] - scene) }
        val range = when {
            scene > settings.max() + 1e-6 -> PresetExposureRange.TOO_BRIGHT
            scene < settings.min() - 1e-6 -> PresetExposureRange.TOO_DARK
            else -> PresetExposureRange.WITHIN
        }
        return ExposureSelection(index, range, priority)
    }

    // An off-grid film speed is a temporary stop until the user moves the ISO dial.
    fun withFilmIso(values: List<Int>, filmIso: Int): List<Int> =
        if (filmIso in values) values else (values + filmIso).sorted()

    // Restore the exact film ISO, including values absent from the 1-stop preset.
    fun restoreFilmIso(saved: Int?, presets: List<List<Int>>): Pair<Int, Int> {
        val iso = saved?.takeIf { value -> presets.any { value in it } } ?: 100
        val preset = presets.indexOfFirst { iso in it }
        require(preset >= 0)
        return preset to presets[preset].indexOf(iso)
    }
}

/** Main-thread gate for superseded requests and frames arriving during a transition. */
internal class ExposureRequestGate {
    enum class Phase { IDLE, STARTUP_AE, REQUESTED_AE, MANUAL, AUTO_PREVIEW }
    var phase = Phase.IDLE
        private set
    var token = 0L
        private set
    private var applied = false
    private var frameFence = Long.MAX_VALUE

    fun keepsAppliedTint(next: Phase, plainAutoPreview: Boolean): Boolean =
        !plainAutoPreview && phase == next && (phase == Phase.MANUAL || phase == Phase.AUTO_PREVIEW)

    fun begin(next: Phase): Long {
        phase = next
        applied = false
        frameFence = Long.MAX_VALUE
        return ++token
    }

    fun applied(requestToken: Long, lastFrame: Long) {
        if (requestToken != token || phase == Phase.IDLE) return
        applied = true
        frameFence = lastFrame
    }

    fun accepts(requestToken: Long, frame: Long, requestMatches: Boolean): Boolean =
        requestToken == token && phase != Phase.IDLE && applied && frame > frameFence && requestMatches

    fun stop() { begin(Phase.IDLE) }
}
