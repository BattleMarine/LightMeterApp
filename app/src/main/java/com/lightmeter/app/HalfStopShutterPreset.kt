package com.lightmeter.app

/** Shared by the actual half-stop card and its regression tests. */
internal object HalfStopShutterPreset {
    private val denominators = listOf(
        2, 3, 4, 6, 8, 10, 15, 20, 30, 45, 60,
        90, 125, 180, 250, 350, 500, 750, 1000, 1500, 2000
    )
    val labels: List<String> = denominators.map { "1/$it" }
    val seconds: List<Double> = denominators.map { 1.0 / it }
}
