package me.kavishdevar.librepods.data.app

import androidx.annotation.FloatRange
import kotlinx.serialization.Serializable

/** How the app looks, besides its colors. */
@Serializable
data class Look(
    val corners: Corners = Corners.Round,
    val iconShape: IconShape = IconShape.Mixed,
    val listStyle: ListStyle = ListStyle.Segmented,
    val compact: Boolean = false,
    val largeTitles: Boolean = false,
    val motion: MotionStyle = MotionStyle.Expressive,
    // whether shapes slowly turn behind the main picture of a page
    val animatedShapes: Boolean = true,

    val font: AppFont = AppFont.GoogleSansFlex,
    /** The roundness of the ends of the letters. */
    @FloatRange(0.0, 100.0) val fontRoundness: Float = 100f,
    /** In percent. */
    @FloatRange(75.0, 130.0) val fontWidth: Float = 100f,
    @FloatRange(400.0, 1000.0) val titleWeight: Float = 700f,
    @FloatRange(0.85, 1.3) val textScale: Float = 1f
)

enum class Corners(val scale: Float) {
    Sharp(0.25f),
    Soft(0.6f),
    Round(1f),
    ExtraRound(1.35f)
}

enum class IconShape {
    /** Each icon has its own. */
    Mixed,
    Circle,
    Square,
    Cookie,
    Clover,
    Sunny,
    Pill,
    Gem
}

enum class ListStyle {
    /** A small gap between the items. */
    Segmented,
    /** The items of a group are in one card. */
    Card,
    /** Each item is on its own. */
    Separate
}

enum class MotionStyle {
    /** Things bounce a little. */
    Expressive,
    Standard,
    /** Without most of the animations. */
    Reduced
}

enum class AppFont {
    GoogleSansFlex,
    System
}
