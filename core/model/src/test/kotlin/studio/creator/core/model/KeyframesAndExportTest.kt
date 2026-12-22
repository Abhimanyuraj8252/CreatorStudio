package studio.creator.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyframesAndExportTest {

    @Test
    fun interpolationLinearAndHold() {
        val track = KeyframeTrack.of(
            Keyframe(0L, 0f, Easing.LINEAR),
            Keyframe(1_000_000L, 100f, Easing.LINEAR),
            Keyframe(2_000_000L, 200f, Easing.HOLD),
            Keyframe(3_000_000L, 400f, Easing.LINEAR),
        )
        assertEquals(0f, track.valueAt(0L)!!, 0.001f)
        assertEquals(50f, track.valueAt(500_000L)!!, 0.001f)
        // The easing of the left keyframe drives the segment to the next keyframe.
        assertEquals(150f, track.valueAt(1_500_000L)!!, 0.001f)
        // HOLD holds the value of the left keyframe until the next one.
        assertEquals(200f, track.valueAt(2_900_000L)!!, 0.001f)
        assertEquals(400f, track.valueAt(3_000_000L)!!, 0.001f)
        // Outside the range the edge values are clamped.
        assertEquals(0f, track.valueAt(-10L)!!, 0.001f)
        assertEquals(400f, track.valueAt(9_000_000L)!!, 0.001f)
    }

    @Test
    fun easingEndpointsAreExact() {
        for (e in Easing.entries) {
            if (e == Easing.HOLD) continue
            assertEquals("start of $e", 0f, EasingFunctions.apply(e, 0f), 0.001f)
            assertEquals("end of $e", 1f, EasingFunctions.apply(e, 1f), 0.001f)
        }
    }

    @Test
    fun withKeyframeReplacesSameTimestampAndKeepsOrder() {
        val track = KeyframeTrack()
            .withKeyframe(Keyframe(2_000L, 1f))
            .withKeyframe(Keyframe(1_000L, 0f))
            .withKeyframe(Keyframe(2_000L, 5f))
        assertEquals(2, track.keyframes.size)
        assertEquals(1_000L, track.keyframes[0].timeMicros)
        assertEquals(5f, track.keyframes[1].value, 0.001f)
        assertEquals(1, track.withoutKeyframeAt(1_000L).keyframes.size)
    }

    @Test
    fun clipAnimatedValueUsesLocalTimelineTime() {
        val clip = ProjectFactory.starterClip(startMicros = 1_000_000L, durationMicros = 2_000_000L)
            .copy(keyframes = mapOf("opacity" to KeyframeTrack.of(Keyframe(0L, 0f), Keyframe(2_000_000L, 1f))))
        assertEquals(0f, clip.animatedValue("opacity", 1_000_000L, 1f), 0.001f)
        assertEquals(0.5f, clip.animatedValue("opacity", 2_000_000L, 1f), 0.001f)
        assertEquals(0.9f, clip.animatedValue("missing", 1_500_000L, 0.9f), 0.001f)
    }

    @Test
    fun sizeEstimateMatchesSpecifiedExample() {
        // 10 minutes at 2 Mbps video + 128 kbps audio = 159.6 MB before container overhead.
        val settings = ExportSettings(width = 1280, height = 720, videoBitrateBps = 2_000_000, audioBitrateBps = 128_000)
        val duration = Micros(600_000_000L)
        val payload = ExportPlanner.estimatePayloadBytes(duration.value, settings)
        assertEquals(159_600_000L, payload)
        assertEquals(159.6, ExportPlanner.bytesToMegabytes(payload), 0.0001)

        // 1 hour at the same rates = 957.6 MB.
        val hour = ExportPlanner.estimatePayloadBytes(3_600_000_000L, settings)
        assertEquals(957_600_000L, hour)
        assertEquals(957.6, ExportPlanner.bytesToMegabytes(hour), 0.0001)

        val total = ExportPlanner.estimateTotalBytes(duration.value, settings)
        assertTrue(total > payload)
        assertEquals(payload + ExportPlanner.estimateMuxOverheadBytes(payload), total)
    }

    @Test
    fun targetSizeBitrateIsConsistentAndRejectsImpossibleTargets() {
        val settings = ExportSettings(width = 1920, height = 1080, videoBitrateBps = 5_000_000)
        val duration = 60_000_000L
        val targetBytes = 30_000_000L // 30 MB for 60 s
        val videoBps = ExportPlanner.videoBitrateForTargetBytes(duration, settings, targetBytes)
        assertNotNull(videoBps)
        // ~4 Mbps video after audio and overhead reserve.
        assertTrue(videoBps!! in 3_800_000L..3_950_000L)
        assertNull(ExportPlanner.videoBitrateForTargetBytes(duration, settings, 1_000L))
        assertNull(ExportPlanner.videoBitrateForTargetBytes(0L, settings, targetBytes))
    }

    @Test
    fun smartBitrateScalesWithResolutionAndCodec() {
        val hd = ExportPlanner.smartBitrateBps(1920, 1080, Rational(30))
        val sd = ExportPlanner.smartBitrateBps(1280, 720, Rational(30))
        val hd60 = ExportPlanner.smartBitrateBps(1920, 1080, Rational(60))
        val hevc = ExportPlanner.smartBitrateBps(1920, 1080, Rational(30), VideoCodec.HEVC)
        assertTrue(hd > sd)
        assertTrue(hd60 > hd)
        assertTrue(hevc < hd)
        assertTrue(hd in 800_000..60_000_000)
    }
}
