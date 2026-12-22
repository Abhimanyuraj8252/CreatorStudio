package studio.creator.core.model

import kotlinx.serialization.Serializable
import kotlin.math.roundToLong

/**
 * Authoritative time unit of the editor: integer microseconds.
 * Never accumulate floating point seconds in the timeline model.
 */
@Serializable
@JvmInline
value class Micros(val value: Long) : Comparable<Micros> {
    operator fun plus(other: Micros): Micros = Micros(value + other.value)
    operator fun minus(other: Micros): Micros = Micros(value - other.value)
    operator fun times(factor: Long): Micros = Micros(value * factor)

    override fun compareTo(other: Micros): Int = value.compareTo(other.value)

    fun clamped(min: Micros, max: Micros): Micros = Micros(value.coerceIn(min.value, max.value))

    companion object {
        val ZERO = Micros(0L)

        fun ofSeconds(seconds: Double): Micros = Micros((seconds * 1_000_000.0).roundToLong())
        fun ofMillis(ms: Long): Micros = Micros(ms * 1_000L)
        const val PER_SECOND: Long = 1_000_000L
    }
}

/** Formats a time as mm:ss.mmm (hours added when needed). */
fun formatClock(time: Micros): String {
    val negative = time.value < 0
    val totalMs = kotlin.math.abs(time.value) / 1000
    val ms = totalMs % 1000
    val totalSeconds = totalMs / 1000
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3600
    val core = if (hours > 0) {
        "%02d:%02d:%02d.%03d".format(hours, minutes, seconds, ms)
    } else {
        "%02d:%02d.%03d".format(minutes, seconds, ms)
    }
    return if (negative) "-$core" else core
}

/** Formats a time as HH:MM:SS:FF using the project frame rate. */
fun formatTimecode(time: Micros, fps: Rational): String {
    val safe = time.value.coerceAtLeast(0L)
    val framesPerSecond = fps.takeIf { it.numerator > 0 } ?: Rational(30)
    val totalFrames = BigIntegerMath.mulDivRound(safe, framesPerSecond.numerator, framesPerSecond.denominator * Micros.PER_SECOND)
    val fpsWhole = (framesPerSecond.numerator / framesPerSecond.denominator).coerceAtLeast(1)
    val ff = totalFrames % fpsWhole
    val totalSeconds = totalFrames / fpsWhole
    val ss = totalSeconds % 60
    val mm = (totalSeconds / 60) % 60
    val hh = totalSeconds / 3600
    return "%02d:%02d:%02d:%02d".format(hh, mm, ss, ff)
}

internal object BigIntegerMath {
    fun mulDivRound(value: Long, mul: Long, div: Long): Long {
        require(div > 0) { "div must be > 0" }
        val n = java.math.BigInteger.valueOf(value).multiply(java.math.BigInteger.valueOf(mul))
        val d = java.math.BigInteger.valueOf(div)
        return n.add(d.shiftRight(1)).divide(d).longValueExact()
    }
}
