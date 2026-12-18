package com.lightmeter.app

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.pow

// Keep each selection distinct by identity to reject queued samples from older targets.
internal class MeterTarget(val spot: SpotRegion? = null, guide: GuideBounds? = null) {
    val frame = guide.takeIf { spot == null }

    fun sample(
        y: ByteBuffer, rowStride: Int, pixelStride: Int,
        left: Int, top: Int, width: Int, height: Int, rotation: Int, mirrored: Boolean
    ): Double? {
        val inset = frame?.inCrop(width, height, rotation)
        val dx = inset?.left ?: 0
        val dy = inset?.top ?: 0
        return MultiPatternMeter.sample(
            y, rowStride, pixelStride, left + dx, top + dy,
            width - dx - (inset?.right ?: 0), height - dy - (inset?.bottom ?: 0),
            spot?.inCrop(rotation, mirrored)
        )
    }
}

internal object MultiPatternMeter {
    private const val GRID = 5
    private const val MAX_SAMPLES_PER_AXIS = GRID * 9
    private val spatialWeights = intArrayOf(
        1, 1, 1, 1, 1,
        1, 2, 2, 2, 1,
        1, 2, 4, 2, 1,
        1, 2, 2, 2, 1,
        1, 1, 1, 1, 1
    )
    private val relativeLight = DoubleArray(256) { code ->
        ((code.coerceIn(16, 235) - 16) / (118.0 - 16)).pow(2.2)
    }

    /**
     * Relative stops from middle gray (Y=118), positive for a brighter frame.
     * Assumes limited-range 8-bit Y (16..235) and approximates linear light with
     * gamma 2.2. Clipping bounds the estimate to -6..about +2.43 stops; neither
     * lost detail nor device-specific tone mapping can be recovered as absolute EV.
     *
     * Crop coordinates are pixels from the plane origin at y.position(). Returns
     * null for invalid geometry or an incomplete crop, without moving the buffer.
     */
    fun sample(
        y: ByteBuffer,
        rowStride: Int,
        pixelStride: Int,
        left: Int,
        top: Int,
        width: Int,
        height: Int,
        spot: SpotRegion? = null
    ): Double? {
        if (rowStride <= 0 || pixelStride <= 0 || left < 0 || top < 0 ||
            width <= 0 || height <= 0) return null

        // Check the whole crop, not just the sampled bytes. Final row padding is optional.
        val lastColumn = (left.toLong() + width - 1) * pixelStride
        if (lastColumn >= rowStride) return null
        val lastByte = (top.toLong() + height - 1) * rowStride + lastColumn
        if (lastByte >= y.remaining()) return null

        val origin = y.position() + top * rowStride + left * pixelStride
        if (spot != null) return sampleSpot(y, origin, rowStride, pixelStride, width, height, spot)
        val columns = minOf(width, MAX_SAMPLES_PER_AXIS)
        val rows = minOf(height, MAX_SAMPLES_PER_AXIS)
        val offsets = IntArray(columns) { midpoint(it, columns, width) * pixelStride }
        val zones = IntArray(columns) { midpoint(it, columns, GRID) }
        val light = DoubleArray(GRID * GRID)
        val counts = IntArray(GRID * GRID)
        for (row in 0 until rows) {
            val start = origin + midpoint(row, rows, height) * rowStride
            val zoneRow = midpoint(row, rows, GRID) * GRID
            for (column in 0 until columns) {
                val zone = zoneRow + zones[column]
                val code = y.get(start + offsets[column]).toInt() and 0xff
                light[zone] += relativeLight[code]
                counts[zone]++
            }
        }
        return weightedStops(light, counts)
    }

    // Sample the spot at full grid density. Test actual pixel centers so no
    // background from the bounding square leaks into the circular reading.
    private fun sampleSpot(
        y: ByteBuffer, origin: Int, rowStride: Int, pixelStride: Int,
        width: Int, height: Int, spot: SpotRegion
    ): Double? {
        val cx = spot.x * width
        val cy = spot.y * height
        val rx = spot.rx * width
        val ry = spot.ry * height
        val left = floor(cx - rx).toInt().coerceAtLeast(0)
        val top = floor(cy - ry).toInt().coerceAtLeast(0)
        val spanX = ceil(cx + rx).toInt().coerceAtMost(width) - left
        val spanY = ceil(cy + ry).toInt().coerceAtMost(height) - top
        val columns = minOf(spanX, MAX_SAMPLES_PER_AXIS)
        val rows = minOf(spanY, MAX_SAMPLES_PER_AXIS)
        var sum = 0.0
        var count = 0
        for (row in 0 until rows) {
            val py = top + midpoint(row, rows, spanY)
            val dy = (py + 0.5 - cy) / ry
            val start = origin + py * rowStride
            for (column in 0 until columns) {
                val px = left + midpoint(column, columns, spanX)
                val dx = (px + 0.5 - cx) / rx
                if (dx * dx + dy * dy > 1.0) continue
                sum += relativeLight[y.get(start + px * pixelStride).toInt() and 0xff]
                count++
            }
        }
        return if (count == 0) null else log2((sum / count).coerceAtLeast(1.0 / 64.0))
    }

    private fun midpoint(index: Int, count: Int, span: Int): Int {
        // Alternate exact ties between adjacent pixels to avoid sampling only odd columns/rows.
        val numerator = (2L * index + 1) * span
        return ((numerator - index % 2) / (2 * count)).toInt()
    }

    private fun weightedStops(light: DoubleArray, counts: IntArray): Double {
        // Average linear light within each zone, then compare zones in stops.
        var centerSum = 0.0
        var centerWeight = 0
        for (i in light.indices) {
            if (counts[i] == 0) continue
            val stops = log2((light[i] / counts[i]).coerceAtLeast(1.0 / 64.0))
            light[i] = stops
            if (spatialWeights[i] > 1) {
                val weight = spatialWeights[i] * counts[i]
                centerSum += weight * stops
                centerWeight += weight
            }
        }
        val center = centerSum / centerWeight
        var sum = 0.0
        var totalWeight = 0.0
        for (i in light.indices) {
            if (counts[i] == 0) continue
            val contrast = light[i] - center
            // Halve influence at these contrasts, most aggressively for backlit edges.
            val halfWeightStops = when {
                contrast < 0 -> 6.0
                spatialWeights[i] == 1 -> 2.0
                else -> 4.0
            }
            val weight = counts[i] * spatialWeights[i] / (1.0 + abs(contrast) / halfWeightStops)
            sum += weight * light[i]
            totalWeight += weight
        }
        return sum / totalWeight
    }
}
