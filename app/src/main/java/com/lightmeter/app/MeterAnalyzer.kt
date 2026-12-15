package com.lightmeter.app

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy

/** Sample the unfiltered preview crop, independently of the UI overlay and Color/B/W. */
internal class MeterAnalyzer(
    private val onSample: (timestamp: Long, stops: Double) -> Unit
) : ImageAnalysis.Analyzer {
    private var lastSample = 0L

    override fun analyze(image: ImageProxy) {
        try {
            val timestamp = image.imageInfo.timestamp
            if (timestamp <= 0 || (lastSample != 0L && timestamp - lastSample < 180_000_000L)) return
            lastSample = timestamp
            val plane = image.planes.firstOrNull() ?: return
            val crop = image.cropRect
            val stops = MultiPatternMeter.sample(
                plane.buffer, plane.rowStride, plane.pixelStride,
                crop.left, crop.top, crop.width(), crop.height()
            ) ?: return
            onSample(timestamp, stops)
        } finally {
            image.close()
        }
    }
}
