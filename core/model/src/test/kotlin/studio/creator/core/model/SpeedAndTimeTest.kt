package studio.creator.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedAndTimeTest {

    private fun clip(
        sourceIn: Long = 0L,
        sourceDuration: Long = 10_000_000L,
        speed: SpeedSpec = SpeedSpec.Constant(Rational.ONE),
        timelineDuration: Long = sourceDuration,
    ) = Clip(
        id = "c1",
        kind = ClipKind.COLOR,
        name = "test",
        timelineStartMicros = 0L,
        timelineDurationMicros = timelineDuration,
        sourceInMicros = sourceIn,
        sourceDurationMicros = sourceDuration,
        speed = speed,
    )

    @Test
    fun rateParsingKeepsExactDecimalPrecision() {
        val r = parseRate("2.652") as RateParseResult.Positive
        assertEquals(663L, r.rate.numerator)
        assertEquals(250L, r.rate.denominator)
        assertEquals("2.652", r.rate.toDisplayString())

        val slow = parseRate("0.317") as RateParseResult.Positive
        assertEquals(317L, slow.rate.numerator)
        assertEquals(1000L, slow.rate.denominator)

        val almost = parseRate("1.005") as RateParseResult.Positive
        assertEquals(201L, almost.rate.numerator)
        assertEquals(200L, almost.rate.denominator)
        assertEquals("1.005", almost.rate.toDisplayString())
    }

    @Test
    fun rateParsingAcceptsFractionsAndRejectsInvalidInput() {
        val frac = parseRate("53/20") as RateParseResult.Positive
        assertEquals("2.65", frac.rate.toDisplayString())

        assertTrue(parseRate("0") is RateParseResult.Zero)
        assertTrue(parseRate("-1.5") is RateParseResult.Invalid)
        assertTrue(parseRate("abc") is RateParseResult.Invalid)
        assertTrue(parseRate("") is RateParseResult.Invalid)
        assertTrue(parseRate("NaN") is RateParseResult.Invalid)
        assertTrue(parseRate("Infinity") is RateParseResult.Invalid)
        assertTrue(parseRate("1/0") is RateParseResult.Invalid)
    }

    @Test
    fun constantSpeedDurationAndSourceMapping() {
        val speed = SpeedSpec.Constant(parseRate("2.652").rate())
        // 10 s source at 2.652x -> 10_000_000 / 2.652 = 3_770_739.06... us
        val duration = TimeMaps.timelineDurationForConstant(10_000_000L, speed.rate)
        assertEquals(3_770_739L, duration)

        val c = clip(sourceDuration = 10_000_000L, speed = speed, timelineDuration = duration)
        assertEquals(0L, TimeMaps.sourceAt(c, 0L))
        // Half of the timeline covers half of the source window, within one microsecond.
        val half = TimeMaps.sourceAt(c, duration / 2)
        assertTrue(kotlin.math.abs(half - 5_000_000L) <= 2L)
        // Never past the source window.
        assertEquals(10_000_000L, TimeMaps.sourceAt(c, duration))
    }

    @Test
    fun slowMotionMapping() {
        val rate = parseRate("0.317").rate()
        val duration = TimeMaps.timelineDurationForConstant(10_000_000L, rate)
        assertEquals(31_545_741L, duration)
        val c = clip(sourceDuration = 10_000_000L, speed = SpeedSpec.Constant(rate), timelineDuration = duration)
        val atOneSecondSource = TimeMaps.sourceAt(c, 1_000_000L) // 1 s timeline = 0.317 s source
        assertEquals(317_000L, atOneSecondSource)
    }

    @Test
    fun tinyRateDifferenceDoesNotDriftOverOneHour() {
        val rate = parseRate("1.005").rate()
        val sourceDuration = 3_600_000_000L // 1 hour
        val duration = TimeMaps.timelineDurationForConstant(sourceDuration, rate)
        assertEquals(3_582_089_552L, duration)
        val c = clip(sourceDuration = sourceDuration, speed = SpeedSpec.Constant(rate), timelineDuration = duration)
        // End of timeline maps back to the end of the source within 1 microsecond.
        val end = TimeMaps.sourceAt(c, duration)
        assertTrue(kotlin.math.abs(end - sourceDuration) <= 1L)
    }

    @Test
    fun reversePlaysSourceBackwards() {
        val speed = SpeedSpec.Reverse(Rational(2, 1))
        val c = clip(sourceIn = 1_000_000L, sourceDuration = 10_000_000L, speed = speed, timelineDuration = 5_000_000L)
        assertEquals(11_000_000L, TimeMaps.sourceAt(c, 0L))
        assertEquals(1_000_000L, TimeMaps.sourceAt(c, 5_000_000L))
        assertEquals(6_000_000L, TimeMaps.sourceAt(c, 2_500_000L))
    }

    @Test
    fun holdFreezesAtSourceOffset() {
        val speed = SpeedSpec.Hold(sourceOffsetMicros = 2_000_000L)
        val c = clip(sourceDuration = 10_000_000L, speed = speed, timelineDuration = 4_000_000L)
        assertEquals(2_000_000L, TimeMaps.sourceAt(c, 0L))
        assertEquals(2_000_000L, TimeMaps.sourceAt(c, 3_999_999L))
    }

    @Test
    fun rampIntegratesExactSourceTime() {
        // 4 s ramp from 0.5x to 2.5x, linear: average rate is 1.5x -> 6 s of source.
        val ramp = SpeedSpec.Ramp(
            nodes = listOf(RampNode(0L, Rational(1, 2)), RampNode(4_000_000L, Rational(5, 2))),
            timelineDurationMicros = 4_000_000L,
        )
        assertEquals(6_000_000L, TimeMaps.sourceDelta(4_000_000L, ramp))
        // At 2 s the rate is 1.5x; average rate over [0, 2 s] is (0.5 + 1.5) / 2 = 1x -> 2 s of source.
        assertEquals(2_000_000L, TimeMaps.sourceDelta(2_000_000L, ramp))
        assertEquals(0L, TimeMaps.sourceDelta(0L, ramp))
    }

    @Test
    fun stretchRateFitsTargetDuration() {
        val rate = TimeMaps.rateToFit(6_000_000L, 2_000_000L)
        assertEquals(3L, rate.numerator)
        assertEquals(1L, rate.denominator)
    }

    @Test
    fun formatClockAndTimecode() {
        assertEquals("00:05.000", formatClock(Micros(5_000_000L)))
        assertEquals("01:00:00.000", formatClock(Micros(3_600_000_000L)))
        assertEquals("00:00:01:15", formatTimecode(Micros(1_500_000L), Rational(30)))
    }

    private fun RateParseResult.rate(): Rational = (this as RateParseResult.Positive).rate
}
