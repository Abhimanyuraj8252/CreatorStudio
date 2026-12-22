package studio.creator.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.math.BigInteger

@Serializable
sealed interface SpeedSpec {
    /** Constant forward playback at an exact positive rate. */
    @Serializable
    @SerialName("constant")
    data class Constant(val rate: Rational) : SpeedSpec

    /** Constant backwards playback at an exact positive rate. */
    @Serializable
    @SerialName("reverse")
    data class Reverse(val rate: Rational) : SpeedSpec

    /** Freeze: hold the source frame at [sourceOffsetMicros] for the whole clip duration. */
    @Serializable
    @SerialName("hold")
    data class Hold(val sourceOffsetMicros: Long = 0L) : SpeedSpec

    /** Variable speed ramp. Nodes are (timeline offset, rate) and must start at offset 0. */
    @Serializable
    @SerialName("ramp")
    data class Ramp(
        val nodes: List<RampNode>,
        val timelineDurationMicros: Long,
    ) : SpeedSpec
}

@Serializable
data class RampNode(val offsetMicros: Long, val rate: Rational)

/** Exact arithmetic helper (arbitrary precision fraction). */
internal data class Frac(val num: BigInteger, val den: BigInteger) {
    operator fun plus(other: Frac): Frac = Frac(num.multiply(other.den).add(other.num.multiply(den)), den.multiply(other.den))
    operator fun minus(other: Frac): Frac = Frac(num.multiply(other.den).subtract(other.num.multiply(den)), den.multiply(other.den))
    operator fun times(other: Frac): Frac = Frac(num.multiply(other.num), den.multiply(other.den))
    operator fun div(other: Frac): Frac = Frac(num.multiply(other.den), den.multiply(other.num))
    fun toLongMicros(): Long {
        val rounded = if (num.signum() >= 0) num.add(den.shiftRight(1)) else num.subtract(den.shiftRight(1))
        return rounded.divide(den).longValueExact()
    }

    companion object {
        fun of(value: Long): Frac = Frac(BigInteger.valueOf(value), BigInteger.ONE)
        fun of(rate: Rational): Frac = Frac(BigInteger.valueOf(rate.numerator), BigInteger.valueOf(rate.denominator))
    }
}

/**
 * Single source of truth for mapping between timeline time and source time.
 * Preview and export must both call these functions.
 */
object TimeMaps {

    /** Rate of a ramp at a timeline offset (clamped to the first/last node outside the range). */
    fun rampRateAt(ramp: SpeedSpec.Ramp, timelineOffsetMicros: Long): Rational {
        val nodes = ramp.nodes.sortedBy { it.offsetMicros }
        if (nodes.isEmpty()) return Rational.ONE
        if (timelineOffsetMicros <= nodes.first().offsetMicros) return nodes.first().rate
        if (timelineOffsetMicros >= nodes.last().offsetMicros) return nodes.last().rate
        for (i in 0 until nodes.size - 1) {
            val a = nodes[i]
            val b = nodes[i + 1]
            if (timelineOffsetMicros >= a.offsetMicros && timelineOffsetMicros <= b.offsetMicros) {
                if (b.offsetMicros == a.offsetMicros) return b.rate
                val t = timelineOffsetMicros - a.offsetMicros
                val span = b.offsetMicros - a.offsetMicros
                val r = Frac.of(a.rate) + (Frac.of(b.rate) - Frac.of(a.rate)) * Frac.of(t) / Frac.of(span)
                return Rational.of(r.num, r.den)
            }
        }
        return nodes.last().rate
    }

    /** Source time distance travelled during [0, timelineOffset] for a speed ramp. */
    fun rampSourceDelta(ramp: SpeedSpec.Ramp, timelineOffsetMicros: Long): Long {
        if (timelineOffsetMicros <= 0L) return 0L
        val nodes = ramp.nodes.sortedBy { it.offsetMicros }
        if (nodes.isEmpty()) return timelineOffsetMicros
        var acc = Frac.of(0L)
        var t = timelineOffsetMicros
        for (i in 0 until nodes.size - 1) {
            val a = nodes[i]
            val b = nodes[i + 1]
            if (t <= a.offsetMicros) break
            val end = minOf(t, b.offsetMicros)
            val dt = Frac.of(end - a.offsetMicros)
            if (dt.num.signum() <= 0) continue
            val r0 = Frac.of(a.rate)
            val rEnd = if (b.offsetMicros == a.offsetMicros) {
                Frac.of(b.rate)
            } else {
                r0 + (Frac.of(b.rate) - r0) * dt / Frac.of(b.offsetMicros - a.offsetMicros)
            }
            acc = acc + (r0 + rEnd) * dt / Frac.of(2L)
        }
        val last = nodes.last()
        if (t > last.offsetMicros) {
            acc = acc + Frac.of(last.rate) * Frac.of(t - last.offsetMicros)
        }
        return acc.toLongMicros()
    }

    /** Source time distance travelled during [0, timelineOffset]. */
    fun sourceDelta(timelineOffsetMicros: Long, speed: SpeedSpec): Long {
        if (timelineOffsetMicros <= 0L) return 0L
        return when (speed) {
            is SpeedSpec.Constant -> Rational.scaleMicros(timelineOffsetMicros, speed.rate)
            is SpeedSpec.Reverse -> Rational.scaleMicros(timelineOffsetMicros, speed.rate)
            is SpeedSpec.Hold -> 0L
            is SpeedSpec.Ramp -> rampSourceDelta(speed, timelineOffsetMicros)
        }
    }

    /** Source time for a timeline offset inside a clip. Result is clamped to the source window. */
    fun sourceAt(clip: Clip, timelineOffsetMicros: Long): Long {
        val offset = timelineOffsetMicros.coerceIn(0L, clip.timelineDurationMicros)
        val delta = sourceDelta(offset, clip.speed)
        val raw = when (val speed = clip.speed) {
            is SpeedSpec.Reverse -> clip.sourceInMicros + clip.sourceDurationMicros - delta
            is SpeedSpec.Hold -> clip.sourceInMicros + speed.sourceOffsetMicros.coerceIn(0L, clip.sourceDurationMicros)
            else -> clip.sourceInMicros + delta
        }
        return raw.coerceIn(clip.sourceInMicros, clip.sourceInMicros + clip.sourceDurationMicros)
    }

    /** Timeline duration for a constant-rate or reverse speed. */
    fun timelineDurationForConstant(sourceDurationMicros: Long, rate: Rational): Long =
        Rational.mulDivRound(sourceDurationMicros, rate.denominator, rate.numerator)

    /** Timeline duration produced by a speed spec. Hold and Ramp keep the supplied duration. */
    fun timelineDurationFor(sourceDurationMicros: Long, speed: SpeedSpec, explicitDurationMicros: Long = 0L): Long =
        when (speed) {
            is SpeedSpec.Constant -> timelineDurationForConstant(sourceDurationMicros, speed.rate)
            is SpeedSpec.Reverse -> timelineDurationForConstant(sourceDurationMicros, speed.rate)
            is SpeedSpec.Hold -> explicitDurationMicros.coerceAtLeast(1_000L)
            is SpeedSpec.Ramp -> speed.timelineDurationMicros.coerceAtLeast(1_000L)
        }

    /** Rate that fits the source window into a target timeline duration (stretch-to-duration). */
    fun rateToFit(sourceDurationMicros: Long, targetTimelineMicros: Long): Rational {
        require(sourceDurationMicros > 0) { "source duration must be > 0" }
        require(targetTimelineMicros > 0) { "target duration must be > 0" }
        return Rational(sourceDurationMicros, targetTimelineMicros).reduced()
    }

    /** Longest source position reachable inside the clip's timeline duration. */
    fun sourceSpanUsed(clip: Clip): Long = sourceDelta(clip.timelineDurationMicros, clip.speed)
}
