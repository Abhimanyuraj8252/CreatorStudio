package studio.creator.core.model

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

@Serializable
enum class Easing {
    LINEAR,
    HOLD,
    EASE_IN,
    EASE_OUT,
    EASE_IN_OUT,
    SINE_IN_OUT,
    QUAD_IN,
    QUAD_OUT,
    QUAD_IN_OUT,
    CUBIC_IN,
    CUBIC_OUT,
    CUBIC_IN_OUT,
    BACK_OUT,
    ELASTIC_OUT,
    BOUNCE_OUT,
}

object EasingFunctions {
    /** Maps progress t in [0, 1] to eased progress. */
    fun apply(easing: Easing, t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return when (easing) {
            Easing.LINEAR -> x
            Easing.HOLD -> 0f
            Easing.EASE_IN -> cubicBezierY(x, 0.42f, 0f, 1f, 1f)
            Easing.EASE_OUT -> cubicBezierY(x, 0f, 0f, 0.58f, 1f)
            Easing.EASE_IN_OUT -> cubicBezierY(x, 0.42f, 0f, 0.58f, 1f)
            Easing.SINE_IN_OUT -> (1f - kotlin.math.cos(x * PI).toFloat()) / 2f
            Easing.QUAD_IN -> x * x
            Easing.QUAD_OUT -> 1f - (1f - x) * (1f - x)
            Easing.QUAD_IN_OUT -> if (x < 0.5f) 2f * x * x else 1f - (-2f * x + 2f).pow(2) / 2f
            Easing.CUBIC_IN -> x * x * x
            Easing.CUBIC_OUT -> 1f - (1f - x).pow(3)
            Easing.CUBIC_IN_OUT -> if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f
            Easing.BACK_OUT -> {
                val c1 = 1.70158f
                val c3 = c1 + 1f
                1f + c3 * (x - 1f).pow(3) + c1 * (x - 1f).pow(2)
            }
            Easing.ELASTIC_OUT -> {
                if (x == 0f || x == 1f) x
                else 2f.pow(-10f * x) * sin((x * 10f - 0.75f) * (2f * PI.toFloat() / 3f)) + 1f
            }
            Easing.BOUNCE_OUT -> {
                val n1 = 7.5625f
                val d1 = 2.75f
                var v = x
                v = when {
                    v < 1f / d1 -> n1 * v * v
                    v < 2f / d1 -> { v -= 1.5f / d1; n1 * v * v + 0.75f }
                    v < 2.5f / d1 -> { v -= 2.25f / d1; n1 * v * v + 0.9375f }
                    else -> { v -= 2.625f / d1; n1 * v * v + 0.984375f }
                }
                v
            }
        }
    }

    /** Cubic-bezier easing solved by bisection on the x axis. */
    fun cubicBezierY(x: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        fun bezier(t: Float, a: Float, b: Float): Float {
            val u = 1f - t
            return 3f * u * u * t * a + 3f * u * t * t * b + t * t * t
        }
        var lo = 0f
        var hi = 1f
        var t = x
        repeat(24) {
            t = (lo + hi) / 2f
            if (bezier(t, x1, x2) < x) lo = t else hi = t
        }
        return bezier(t, y1, y2)
    }
}

@Serializable
data class Keyframe(
    val timeMicros: Long,
    val value: Float,
    val easing: Easing = Easing.LINEAR,
) : Comparable<Keyframe> {
    override fun compareTo(other: Keyframe): Int = timeMicros.compareTo(other.timeMicros)
}

/** Animated scalar property. Keyframes are kept sorted by time; one value per timestamp. */
@Serializable
data class KeyframeTrack(val keyframes: List<Keyframe> = emptyList()) {

    fun valueAt(timeMicros: Long): Float? {
        if (keyframes.isEmpty()) return null
        val sorted = keyframes.sortedBy { it.timeMicros }
        if (timeMicros <= sorted.first().timeMicros) return sorted.first().value
        if (timeMicros >= sorted.last().timeMicros) return sorted.last().value
        for (i in 0 until sorted.size - 1) {
            val a = sorted[i]
            val b = sorted[i + 1]
            if (timeMicros >= a.timeMicros && timeMicros <= b.timeMicros) {
                val span = (b.timeMicros - a.timeMicros).toFloat()
                if (span <= 0f) return b.value
                val progress = (timeMicros - a.timeMicros).toFloat() / span
                val eased = EasingFunctions.apply(a.easing, progress)
                return a.value + (b.value - a.value) * eased
            }
        }
        return sorted.last().value
    }

    /** Adds a keyframe, replacing any keyframe at the same timestamp. */
    fun withKeyframe(keyframe: Keyframe): KeyframeTrack =
        KeyframeTrack(keyframes.filterNot { it.timeMicros == keyframe.timeMicros } + keyframe)

    fun withoutKeyframeAt(timeMicros: Long): KeyframeTrack =
        KeyframeTrack(keyframes.filterNot { it.timeMicros == timeMicros })

    companion object {
        fun of(vararg keyframes: Keyframe): KeyframeTrack = KeyframeTrack(keyframes.toList())
    }
}
