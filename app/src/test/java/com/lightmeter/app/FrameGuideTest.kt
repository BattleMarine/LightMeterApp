package com.lightmeter.app

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer

class FrameGuideTest {
    @Test fun visibleGuidesShowOnlyTheAspectRatio() {
        val visible = FrameGuide.entries.filter { it.bounds(360, 480) != null }
        assertEquals(listOf("1:1", "3:2", "4:3", "7:6", "16:9"), visible.map { it.ratioText })
    }

    @Test fun optionsRestoreAndDefaultToFullView() {
        assertEquals(listOf("OFF", "1:1 (6x6)", "3:2 (135)", "4:3 (6x4.5)", "7:6 (6x7)", "16:9"),
            FrameGuide.entries.map { it.label })
        assertEquals(FrameGuide.OFF, FrameGuide.restore(null))
        assertEquals(FrameGuide.OFF, FrameGuide.restore("unknown"))
        for (guide in FrameGuide.entries) assertEquals(guide, FrameGuide.restore(guide.name))
        assertNull(FrameGuide.OFF.bounds(360, 480))
        assertNull(FrameGuide.WIDE.bounds(0, 480))
    }

    @Test fun allFramesFitAndSixBySevenIsLandscape() {
        val expected = mapOf(
            FrameGuide.SQUARE to 1.0, FrameGuide.FORMAT_135 to 1.5,
            FrameGuide.FOUR_THIRDS to 4.0 / 3, FrameGuide.FORMAT_6X7 to 7.0 / 6,
            FrameGuide.WIDE to 16.0 / 9
        )
        for ((w, h) in listOf(360 to 480, 1018 to 1349, 296 to 147, 400 to 400)) {
            for ((guide, ratio) in expected) {
                val bounds = guide.bounds(w, h)!!
                val width = (1 - 2 * bounds.insetX) * w
                val height = (1 - 2 * bounds.insetY) * h
                assertEquals(ratio, width / height, 1e-9)
                assertEquals(0.05, minOf(bounds.insetX, bounds.insetY), 1e-9)
                for (rotation in listOf(0, 90, 180, 270)) {
                    val swapped = rotation == 90 || rotation == 270
                    val inset = if (swapped) bounds.inCrop(h, w, rotation) else bounds.inCrop(w, h, rotation)
                    val actualWidth = w - (if (swapped) inset.top + inset.bottom else inset.left + inset.right)
                    val actualHeight = h - (if (swapped) inset.left + inset.right else inset.top + inset.bottom)
                    assertTrue(width - actualWidth in -1e-9..2.0)
                    assertTrue(height - actualHeight in -1e-9..2.0)
                }
            }
        }
    }

    @Test fun footerClearanceOnlyMovesFramesThatNeedItAndPreservesRatio() {
        for ((w, h) in listOf(296 to 158, 336 to 318, 336 to 422, 387 to 490)) {
            for (guide in FrameGuide.entries) {
                val normal = guide.bounds(w, h) ?: continue
                val fit = guide.bounds(w, h, 64)!!
                val ratio = (1 - 2 * normal.insetX) * w / ((1 - 2 * normal.insetY) * h)
                assertEquals(ratio, (1 - 2 * fit.insetX) * w / ((1 - fit.insetY - fit.bottomInset) * h), 1e-9)
                assertTrue(fit.bottomInset * h >= 64 - 1e-9)
                assertTrue(fit.insetY >= 0.05 - 1e-9)
                if (normal.bottomInset * h >= 64) assertEquals(normal, fit)
            }
        }
        assertNull(FrameGuide.OFF.bounds(336, 318, 64))
    }

    @Test fun displacedFrameMetersTheSameVisiblePixelsInEveryRotation() {
        // A 162px square starts at y=24, ends at y=186, leaving 64px below.
        val frame = FrameGuide.SQUARE.bounds(180, 250, 64)!!
        val cases = mapOf(0 to CropInsets(9, 24, 9, 64), 90 to CropInsets(24, 9, 64, 9),
            180 to CropInsets(9, 64, 9, 24), 270 to CropInsets(64, 9, 24, 9))
        for ((rotation, expected) in cases) {
            val w = if (rotation % 180 == 0) 180 else 250
            val h = if (w == 180) 250 else 180
            assertEquals(expected, frame.inCrop(w, h, rotation))
            val plane = ByteBuffer.wrap(ByteArray(w * h) { 235.toByte() })
            for (y in expected.top until h - expected.bottom) for (x in expected.left until w - expected.right) {
                plane.put(y * w + x, 118)
            }
            for (mirror in listOf(true, false)) {
                assertEquals(0.0, MeterTarget(guide = frame)
                    .sample(plane, w, 1, 0, 0, w, h, rotation, mirror)!!, 1e-9)
            }
        }
    }

    @Test fun rotatedGuideMetersOnlyInsideCropWhileSpotCanReadOutsideIt() {
        // 400 x 600 portrait preview, 3:2 frame spans x=20..380, y=180..420.
        // At 90 degrees the crop in the sensor is 240 x 360, with nonzero origin.
        val stride = 1256
        val left = 13
        val top = 7
        val plane = ByteBuffer.wrap(ByteArray(stride * (top + 400)) { 235.toByte() })
        for (y in 20 until 380) for (x in 180 until 420) {
            plane.put((top + y) * stride + (left + x) * 2, 118)
        }
        val frame = FrameGuide.FORMAT_135.bounds(400, 600)!!
        val outside = SpotRegion.inView(0.5, 0.12, 400, 600, SpotSize.SMALL)
        val inside = SpotRegion.inView(0.5, 0.5, 400, 600, SpotSize.MEDIUM)
        for (rotation in listOf(90, 270)) for (mirrored in listOf(false, true)) {
            fun read(target: MeterTarget) = target.sample(plane, stride, 2, left, top, 600, 400,
                rotation, mirrored)!!
            assertTrue(read(MeterTarget()) > 0.2)
            assertEquals(0.0, read(MeterTarget(guide = frame)), 1e-9)
            assertTrue(read(MeterTarget(outside, frame)) > 2.0)
            assertEquals(read(MeterTarget(outside)), read(MeterTarget(outside, frame)), 1e-9)
            assertEquals(0.0, read(MeterTarget(inside, frame)), 1e-9)
        }
    }

    @Test fun multiRedistributesAllZonesAcrossTheSelectedFrame() {
        val plane = ByteBuffer.wrap(ByteArray(400 * 600) { i ->
            (30 + (i % 400) / 5 + (i / 400) / 6).toByte()
        })
        val frame = FrameGuide.FORMAT_135.bounds(400, 600)
        val full = MultiPatternMeter.sample(plane, 400, 1, 0, 0, 400, 600)!!
        val cropped = MultiPatternMeter.sample(plane, 400, 1, 20, 180, 360, 240)!!
        for (rotation in listOf(0, 180)) {
            assertEquals(full, MeterTarget().sample(plane, 400, 1, 0, 0, 400, 600, rotation, false)!!, 1e-9)
            assertEquals(cropped, MeterTarget(guide = frame)
                .sample(plane, 400, 1, 0, 0, 400, 600, rotation, false)!!, 1e-9)
        }
    }
}
