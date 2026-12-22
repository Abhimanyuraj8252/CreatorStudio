package studio.creator.core.model

import kotlinx.serialization.Serializable

/** System font families available to text clips. */
@Serializable
enum class TextFont(val label: String) {
    SANS("Sans"),
    DISPLAY("Black"),
    SERIF("Serif"),
    MONO("Mono"),
}

/**
 * Full visual style of a text clip. The style is stored on the clip and applied by the preview
 * and by the MP4 export, so both show the same result.
 */
@Serializable
data class TextStyleSpec(
    val font: TextFont = TextFont.SANS,
    val bold: Boolean = true,
    val italic: Boolean = false,
    /** Size multiplier of the base text size (base is ~8.5% of the canvas short side). */
    val scale: Float = 1f,
    /** Fill colour of the letters. */
    val colorArgb: Long = 0xFFFFFFFF,
    /** Outline colour; used only when [strokeWidth] is greater than zero. */
    val strokeArgb: Long = 0xFF000000,
    /** Outline width relative to the font size; 0 means no outline. */
    val strokeWidth: Float = 0f,
    /** Box colour behind the text; 0 means no box. */
    val bgArgb: Long = 0L,
    /** Horizontal centre of the text block as a fraction of the canvas width (0..1). */
    val posX: Float = 0.5f,
    /** Vertical centre of the text block as a fraction of the canvas height (0..1). */
    val posY: Float = 0.5f,
) {
    fun isValid(): Boolean =
        scale.isFinite() && scale in MIN_SCALE..MAX_SCALE &&
            strokeWidth.isFinite() && strokeWidth in 0f..MAX_STROKE &&
            posX.isFinite() && posX in 0f..1f &&
            posY.isFinite() && posY in 0f..1f

    companion object {
        const val MIN_SCALE = 0.4f
        const val MAX_SCALE = 3f
        const val MAX_STROKE = 0.3f
        val DEFAULT = TextStyleSpec()
    }
}

/** A named text style the user can pick in one tap. */
data class TextStylePreset(val name: String, val spec: TextStyleSpec)

/** Built-in text styles, from plain caption to outlined and highlighted titles. */
object TextStylePresets {
    val all: List<TextStylePreset> = listOf(
        TextStylePreset(
            "Classic",
            TextStyleSpec(font = TextFont.SANS, bold = true, scale = 1f, colorArgb = 0xFFFFFFFF),
        ),
        TextStylePreset(
            "Bold",
            TextStyleSpec(font = TextFont.DISPLAY, bold = true, scale = 1.15f, colorArgb = 0xFFFFFFFF),
        ),
        TextStylePreset(
            "Outline",
            TextStyleSpec(
                font = TextFont.SANS,
                bold = true,
                scale = 1.05f,
                colorArgb = 0xFFFFFFFF,
                strokeArgb = 0xFF101014,
                strokeWidth = 0.12f,
            ),
        ),
        TextStylePreset(
            "Highlight",
            TextStyleSpec(
                font = TextFont.SANS,
                bold = true,
                scale = 1f,
                colorArgb = 0xFF101014,
                strokeWidth = 0f,
                bgArgb = 0xFFFFD23F,
            ),
        ),
        TextStylePreset(
            "Neon",
            TextStyleSpec(
                font = TextFont.DISPLAY,
                bold = true,
                scale = 1.1f,
                colorArgb = 0xFFB6F4FF,
                strokeArgb = 0xFF2D6BFF,
                strokeWidth = 0.1f,
            ),
        ),
        TextStylePreset(
            "Caption",
            TextStyleSpec(
                font = TextFont.SANS,
                bold = true,
                scale = 0.8f,
                colorArgb = 0xFFFFFFFF,
                strokeArgb = 0xFF101014,
                strokeWidth = 0.1f,
                posY = 0.82f,
            ),
        ),
        TextStylePreset(
            "Title",
            TextStyleSpec(
                font = TextFont.DISPLAY,
                bold = true,
                scale = 1.5f,
                colorArgb = 0xFFFFD23F,
                strokeArgb = 0xFF101014,
                strokeWidth = 0.08f,
                posY = 0.22f,
            ),
        ),
        TextStylePreset(
            "Note",
            TextStyleSpec(
                font = TextFont.SERIF,
                bold = false,
                italic = true,
                scale = 0.9f,
                colorArgb = 0xFFF2E9DA,
                strokeWidth = 0f,
                bgArgb = 0xCC141922,
                posY = 0.5f,
            ),
        ),
    )

    fun named(name: String): TextStylePreset? = all.firstOrNull { it.name == name }

    /** Fill colour swatches shown in the Text panel. */
    val colors: List<Long> = listOf(
        0xFFFFFFFF, 0xFF101014, 0xFFFFD23F, 0xFFFF5A5F,
        0xFFFF7AB6, 0xFF6EA8FF, 0xFF4CD97B, 0xFF35D0E0,
    )
}
