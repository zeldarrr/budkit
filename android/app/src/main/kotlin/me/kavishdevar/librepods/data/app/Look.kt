package me.kavishdevar.librepods.data.app

import androidx.annotation.FloatRange
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * How the app looks and feels, besides its colors. It had more settings before: what was saved of them is ignored, so
 * their names (corners, iconShape, listStyle, largeTitles, animatedShapes, font…) must not come back with another type.
 */
@Serializable
data class Look(
    val compact: Boolean = false,

    /** Without most of the animations. */
    @SerialName("motion")
    @Serializable(with = ReducedMotionSerializer::class)
    val reducedMotion: Boolean = false,

    @FloatRange(0.85, 1.3) val textScale: Float = 1f,

    val haptics: HapticLevel = HapticLevel.Strong,

    val bar: BarLook = BarLook(),

    val player: PlayerLook = PlayerLook()
)

/** The bar at the bottom, that leads to each part of the app. */
@Serializable
data class BarLook(
    val style: BarStyle = BarStyle.Floating,
    val labels: BarLabels = BarLabels.Selected,
    val shape: BarShape = BarShape.Pill,
    val color: BarColor = BarColor.Soft,
    val hidesOnScroll: Boolean = false
)

enum class BarStyle { Floating, Segments, Docked }

enum class BarLabels { Selected, Always, Never }

/** What marks the selected one. */
enum class BarShape { Pill, Cookie, Flower, Sun }

enum class BarColor { Soft, Vivid, Contrast }

/** The player that covers the screen, and the small one above the bar. */
@Serializable
data class PlayerLook(
    val cover: CoverShape = CoverShape.Rounded,
    val progress: ProgressStyle = ProgressStyle.Wavy,
    val background: PlayerBackground = PlayerBackground.Gradient
)

/** The disc turns. */
enum class CoverShape { Rounded, Disc, Cookie, Flower }

enum class ProgressStyle { Wavy, Thick, Thin }

enum class PlayerBackground { Gradient, Vivid, Plain }

/** How hard the phone answers to the finger. */
enum class HapticLevel {
    Off,
    Light,
    Strong
}

/** It was the name of a style: Expressive, Standard or Reduced. Who asked for fewer animations must still get them. */
internal object ReducedMotionSerializer : KSerializer<Boolean> {
    private const val REDUCED = "Reduced"
    private const val EXPRESSIVE = "Expressive"

    override val descriptor = PrimitiveSerialDescriptor("ReducedMotion", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Boolean) = encoder.encodeString(if (value) REDUCED else EXPRESSIVE)

    override fun deserialize(decoder: Decoder): Boolean = decoder.decodeString() == REDUCED
}
