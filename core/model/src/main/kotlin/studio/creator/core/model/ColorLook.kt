package studio.creator.core.model

import kotlinx.serialization.Serializable

/** Built-in colour looks for photo and video clips. */
@Serializable
enum class LookPreset { NONE, VIVID, WARM, COOL, MONO, FILM, FADE }

/**
 * Colour grade in shader units. The GPU shader applies the grade in this order:
 * channel gain, contrast, brightness, then saturation.
 */
data class ResolvedLook(
    val brightness: Float,
    val contrast: Float,
    val saturation: Float,
    val gainRed: Float,
    val gainGreen: Float,
    val gainBlue: Float,
) {
    companion object {
        val IDENTITY = ResolvedLook(0f, 1f, 1f, 1f, 1f, 1f)
    }
}

object ColorLooks {
    const val MIN_BRIGHTNESS = -0.5f
    const val MAX_BRIGHTNESS = 0.5f
    const val MIN_CONTRAST = 0.5f
    const val MAX_CONTRAST = 2f
    const val MIN_SATURATION = 0f
    const val MAX_SATURATION = 2f
    const val MIN_WARMTH = -1f
    const val MAX_WARMTH = 1f

    /** True when the four user adjustments are finite and inside their limits. */
    fun isValid(brightness: Float, contrast: Float, saturation: Float, warmth: Float): Boolean =
        brightness.isFinite() && brightness in MIN_BRIGHTNESS..MAX_BRIGHTNESS &&
            contrast.isFinite() && contrast in MIN_CONTRAST..MAX_CONTRAST &&
            saturation.isFinite() && saturation in MIN_SATURATION..MAX_SATURATION &&
            warmth.isFinite() && warmth in MIN_WARMTH..MAX_WARMTH

    /**
     * Combines a preset with the user adjustments. Out-of-range values are clamped, so this
     * never throws on old or hand-edited project files. The preset can push contrast and
     * saturation a little past the user limits, which the shader accepts.
     */
    fun resolve(preset: LookPreset, brightness: Float, contrast: Float, saturation: Float, warmth: Float): ResolvedLook {
        var add = brightness.coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS)
        var c = contrast.coerceIn(MIN_CONTRAST, MAX_CONTRAST)
        var s = saturation.coerceIn(MIN_SATURATION, MAX_SATURATION)
        var w = warmth.coerceIn(MIN_WARMTH, MAX_WARMTH)
        when (preset) {
            LookPreset.NONE -> Unit
            LookPreset.VIVID -> {
                s *= 1.45f
                c *= 1.12f
            }
            LookPreset.WARM -> w += 0.35f
            LookPreset.COOL -> w -= 0.35f
            LookPreset.MONO -> {
                s = 0f
                c *= 1.05f
            }
            LookPreset.FILM -> {
                c *= 0.92f
                s *= 0.9f
                w += 0.18f
                add -= 0.02f
            }
            LookPreset.FADE -> {
                c *= 0.85f
                s *= 0.85f
                add += 0.06f
            }
        }
        val wc = w.coerceIn(MIN_WARMTH, MAX_WARMTH)
        return ResolvedLook(
            brightness = add.coerceIn(-0.75f, 0.75f),
            contrast = c.coerceIn(0.3f, 2.5f),
            saturation = s.coerceIn(0f, 3f),
            gainRed = (1f + 0.18f * wc).coerceIn(0.5f, 1.5f),
            gainGreen = 1f,
            gainBlue = (1f - 0.18f * wc).coerceIn(0.5f, 1.5f),
        )
    }

    /** True when the resolved grade leaves every pixel unchanged. */
    fun isIdentity(look: ResolvedLook): Boolean =
        look.brightness == 0f && look.contrast == 1f && look.saturation == 1f &&
            look.gainRed == 1f && look.gainGreen == 1f && look.gainBlue == 1f
}
