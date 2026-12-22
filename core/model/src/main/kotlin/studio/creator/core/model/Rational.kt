package studio.creator.core.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

/**
 * Exact rational number. All rates, frame rates and speed values use this type so that
 * values such as 2.652, 0.317 or 1.005 stay exact and never drift.
 */
@Serializable
data class Rational(val numerator: Long, val denominator: Long = 1L) : Comparable<Rational> {
    init {
        require(denominator > 0) { "denominator must be > 0" }
    }

    fun reduced(): Rational {
        if (numerator == 0L) return Rational(0L, 1L)
        val n = BigInteger.valueOf(numerator)
        val d = BigInteger.valueOf(denominator)
        val g = n.gcd(d).toLong()
        return Rational(numerator / g, denominator / g)
    }

    operator fun times(other: Rational): Rational = of(
        BigInteger.valueOf(numerator).multiply(BigInteger.valueOf(other.numerator)),
        BigInteger.valueOf(denominator).multiply(BigInteger.valueOf(other.denominator)),
    )

    operator fun div(other: Rational): Rational {
        require(other.numerator != 0L) { "division by zero" }
        return of(
            BigInteger.valueOf(numerator).multiply(BigInteger.valueOf(other.denominator)),
            BigInteger.valueOf(denominator).multiply(BigInteger.valueOf(other.numerator)),
        )
    }

    override fun compareTo(other: Rational): Int = BigInteger.valueOf(numerator)
        .multiply(BigInteger.valueOf(other.denominator))
        .compareTo(BigInteger.valueOf(other.numerator).multiply(BigInteger.valueOf(denominator)))

    fun toDouble(): Double = numerator.toDouble() / denominator.toDouble()

    /** Exact decimal text when the fraction is a terminating decimal, otherwise 9 decimals. */
    fun toDisplayString(): String {
        val exact = terminateIfPossible()
        val value = exact ?: BigDecimal(numerator).divide(BigDecimal(denominator), 9, RoundingMode.HALF_UP)
        val stripped = value.stripTrailingZeros()
        return if (stripped.scale() < 0) stripped.setScale(0).toPlainString() else stripped.toPlainString()
    }

    /** Returns the exact terminating decimal, or null when the expansion is repeating. */
    fun terminateIfPossible(): BigDecimal? {
        var d = denominator
        var twos = 0
        var fives = 0
        while (d % 2 == 0L) { d /= 2; twos++ }
        while (d % 5 == 0L) { d /= 5; fives++ }
        if (d != 1L) return null
        val scale = maxOf(twos, fives)
        val scaled = BigInteger.valueOf(numerator).multiply(BigInteger.TEN.pow(scale)).divide(BigInteger.valueOf(denominator))
        return BigDecimal(scaled, scale).stripTrailingZeros()
    }

    companion object {
        val ONE = Rational(1, 1)

        fun of(numerator: BigInteger, denominator: BigInteger): Rational {
            require(denominator.signum() != 0) { "zero denominator" }
            val n = if (denominator.signum() < 0) numerator.negate() else numerator
            val d = if (denominator.signum() < 0) denominator.negate() else denominator
            val g = n.gcd(d)
            val rn = n.divide(g)
            val rd = d.divide(g)
            require(rn.bitLength() < 63 && rd.bitLength() < 63) { "value is outside the representable range" }
            return Rational(rn.toLong(), rd.toLong())
        }

        fun fromBigDecimal(value: BigDecimal): Rational {
            val scale = value.scale()
            if (scale <= 0) return of(value.toBigIntegerExact(), BigInteger.ONE)
            return of(value.unscaledValue(), BigInteger.TEN.pow(scale))
        }

        /** Rounds (value * mul) / div to the nearest integer (half up). */
        fun mulDivRound(value: Long, mul: Long, div: Long): Long {
            require(div > 0) { "div must be > 0" }
            val d = BigInteger.valueOf(div)
            val n = BigInteger.valueOf(value).multiply(BigInteger.valueOf(mul))
            return n.add(d.shiftRight(1)).divide(d).longValueExact()
        }

        /** Rounds quantity * this rational to the nearest microsecond. */
        fun scaleMicros(quantityMicros: Long, rate: Rational): Long =
            mulDivRound(quantityMicros, rate.numerator, rate.denominator)
    }
}

sealed interface RateParseResult {
    data class Positive(val rate: Rational) : RateParseResult
    data object Zero : RateParseResult
    data class Invalid(val message: String) : RateParseResult
}

private val FRACTION_PATTERN = Regex("^\\s*(\\d+)\\s*/\\s*(\\d+)\\s*$")
private val DECIMAL_PATTERN = Regex("^[+-]?(\\d+(\\.\\d*)?|\\.\\d+)([eE][+-]?\\d+)?$")

/**
 * Parses a user-entered speed value. Accepts exact decimals (2.652, 0.317, 1.005) and
 * fractions (53/20). Zero is valid and means a hold (freeze) segment. Negative values are
 * rejected here: reverse playback is an explicit, separate mode.
 */
fun parseRate(raw: String): RateParseResult {
    val text = raw.trim()
    if (text.isEmpty()) return RateParseResult.Invalid("Enter a speed value.")
    FRACTION_PATTERN.matchEntire(text)?.let { match ->
        val num = match.groupValues[1].toBigIntegerOrNull()
            ?: return RateParseResult.Invalid("Fraction numerator is too large.")
        val den = match.groupValues[2].toBigIntegerOrNull()
            ?: return RateParseResult.Invalid("Fraction denominator is too large.")
        if (den.signum() == 0) return RateParseResult.Invalid("Denominator cannot be zero.")
        if (num.signum() == 0) return RateParseResult.Zero
        return try {
            RateParseResult.Positive(Rational.of(num, den))
        } catch (e: IllegalArgumentException) {
            RateParseResult.Invalid("Speed is outside the supported range.")
        }
    }
    if (!DECIMAL_PATTERN.matches(text)) {
        return RateParseResult.Invalid("Use a number like 1.25, 2.652 or a fraction like 53/20.")
    }
    val decimal = text.toBigDecimalOrNull()
        ?: return RateParseResult.Invalid("Use a number like 1.25, 2.652 or a fraction like 53/20.")
    if (decimal.signum() < 0) {
        return RateParseResult.Invalid("Speed must be zero or positive. Turn on Reverse for backwards playback.")
    }
    if (decimal.signum() == 0) return RateParseResult.Zero
    return try {
        RateParseResult.Positive(Rational.fromBigDecimal(decimal))
    } catch (e: IllegalArgumentException) {
        RateParseResult.Invalid("Speed is outside the supported range.")
    }
}
