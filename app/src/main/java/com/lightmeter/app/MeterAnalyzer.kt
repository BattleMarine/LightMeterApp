package com.lightmeter.app

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy

/** Sample the unfiltered preview crop, independently of the UI overlay and Color/B/W. */
internal class MeterAnalyzer(
    private val mirrored: Boolean,
    private val currentTarget: () -> MeterTarget,
    private val onSample: (target: MeterTarget, timestamp: Long, stops: Double) -> Unit
) : ImageAnalysis.Analyzer {
    private var lastSample = 0L
    private var lastTarget: MeterTarget? = null

    override fun analyze(image: ImageProxy) {
        try {
            val timestamp = image.imageInfo.timestamp
            val target = currentTarget()
            if (timestamp <= 0 || (target === lastTarget && timestamp - lastSample < 180_000_000L)) return
            lastTarget = target
            lastSample = timestamp
            val plane = image.planes.firstOrNull() ?: return
            val crop = image.cropRect
            val stops = MultiPatternMeter.sample(
                plane.buffer, plane.rowStride, plane.pixelStride,
                crop.left, crop.top, crop.width(), crop.height(),
                target.spot?.inCrop(image.imageInfo.rotationDegrees, mirrored)
            ) ?: return
            onSample(target, timestamp, stops)
        } finally {
            image.close()
        }
    }
}
