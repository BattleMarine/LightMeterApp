package com.lightmeter.app

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import kotlin.math.PI

class SpotRegionTest {
    @Test fun savedSizeRestoresAndDefaultsToMedium() {
        assertEquals(SpotSize.MEDIUM, SpotSize.restore(null))
        assertEquals(SpotSize.MEDIUM, SpotSize.restore("unknown"))
        for (size in SpotSize.entries) assertEquals(size, SpotSize.restore(size.name))
    }

    @Test fun selectedPercentOfVisibleAreaEvenAtCorners() {
        val areas = mapOf(SpotSize.SMALL to 0.01, SpotSize.MEDIUM to 0.025, SpotSize.LARGE to 0.05)
        for ((w, h) in listOf(360 to 480, 1080 to 1295, 296 to 147, 400 to 750)) {
            for (x in listOf(0.0, 0.5, 1.0)) for (y in listOf(0.0, 0.5, 1.0)) {
                for ((size, area) in areas) {
                    val spot = SpotRegion.inView(x, y, w, h, size)
                    assertEquals(area, PI * spot.rx * spot.ry, 1e-9)
                    assertEquals(spot.rx * w, spot.ry * h, 1e-9)
                    assertTrue(spot.x in spot.rx..(1 - spot.rx))
                    assertTrue(spot.y in spot.ry..(1 - spot.ry))
                }
            }
        }
    }

    @Test fun largerSpotsIncludeBrighterRingsAroundTheSameCenter() {
        val width = 320
        val height = 240
        val frame = ByteBuffer.wrap(ByteArray(width * height) { i ->
            val dx = (i % width) + 0.5 - width / 2
            val dy = (i / width) + 0.5 - height / 2
            val area = PI * (dx * dx + dy * dy) / (width * height)
            when {
                area <= 0.01 -> 118
                area <= 0.025 -> 155.toByte()
                area <= 0.05 -> 210.toByte()
                else -> 16
            }
        })
        fun read(size: SpotSize): Double {
            val spot = SpotRegion.inView(0.5, 0.5, width, height, size)
            return MultiPatternMeter.sample(frame, width, 1, 0, 0, width, height, spot)!!
        }
        assertEquals(0.0, read(SpotSize.SMALL), 1e-9)
        val medium = read(SpotSize.MEDIUM)
        assertTrue(medium > 0.0)
        assertTrue(read(SpotSize.LARGE) > medium)
    }

    @Test fun undoDisplayRotationAndFrontPreviewMirror() {
        val view = SpotRegion.inView(0.25, 0.35, 300, 500, SpotSize.MEDIUM)
        val rear = listOf(0.25 to 0.35, 0.35 to 0.75, 0.75 to 0.65, 0.65 to 0.25)
        val front = listOf(0.75 to 0.35, 0.35 to 0.25, 0.25 to 0.65, 0.65 to 0.75)
        for (mirrored in listOf(false, true)) {
            for ((i, point) in (if (mirrored) front else rear).withIndex()) {
                val crop = view.inCrop(90 * i, mirrored)
                assertEquals(point.first, crop.x, 1e-9)
                assertEquals(point.second, crop.y, 1e-9)
                assertEquals(if (i % 2 == 0) view.rx else view.ry, crop.rx, 1e-9)
                assertEquals(if (i % 2 == 0) view.ry else view.rx, crop.ry, 1e-9)
            }
        }
    }

    @Test fun noContributionFromOutsideCircleIncludingBoundingBoxCorners() {
        val width = 320
        val height = 240
        val stride = 698
        val left = 13
        val top = 9
        val origin = 11
        val buffer = ByteBuffer.wrap(ByteArray(origin + stride * (height + top)) { 235.toByte() })
        buffer.position(origin)
        val region = SpotRegion.inView(0.25, 0.25, height, width, SpotSize.LARGE).inCrop(90, false)
        val radiusSquared = width * height * 0.05 / PI
        for (y in 0 until height) for (x in 0 until width) {
            val dx = x + 0.5 - 80
            val dy = y + 0.5 - 180
            if (dx * dx + dy * dy <= radiusSquared) {
                buffer.put(origin + (y + top) * stride + (x + left) * 2, 118)
            }
        }
        fun read(spot: SpotRegion?) = MultiPatternMeter.sample(
            buffer.asReadOnlyBuffer(), stride, 2, left, top, width, height, spot
        )
        assertEquals(0.0, read(region)!!, 1e-9)
        assertTrue(read(null)!! > 1.0)
        assertTrue(read(SpotRegion.inView(1.0, 0.0, width, height, SpotSize.SMALL))!! > 2.0)
        buffer.limit(origin + (top + height - 1) * stride + 2 * (left + width - 1))
        assertNull(read(region))
    }

    @Test fun noSampleDoesNotSilentlyMeterTheBackground() {
        val corner = SpotRegion.inView(0.0, 0.0, 2, 2, SpotSize.SMALL)
        assertNull(MultiPatternMeter.sample(ByteBuffer.allocate(4), 2, 1, 0, 0, 2, 2, corner))
    }
}
