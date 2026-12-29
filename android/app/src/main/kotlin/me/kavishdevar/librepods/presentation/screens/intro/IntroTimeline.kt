package me.kavishdevar.librepods.presentation.screens.intro

import me.kavishdevar.librepods.presentation.design.Feel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What a surface is made of, in the order of the shader. The first three are whole objects, with details painted by the shader.
 * The ones after the pebbles are for models where each detail is a surface of its own.
 *
 * @param color proportional to the light, not what a screen expects
 */
internal enum class Material(vararg val color: Float) {
    CASE(0.90f, 0.90f, 0.92f),
    BUD(0.90f, 0.90f, 0.92f),
    TIP(0.86f, 0.86f, 0.89f),
    /** The only one with colors of the theme. */
    PEBBLE(1f, 1f, 1f),
    /** The outside of the case, with its light. */
    SHELL(0.90f, 0.90f, 0.92f),
    WHITE(0.90f, 0.90f, 0.92f),
    RUBBER(0.86f, 0.86f, 0.89f),
    GLASS(0.010f, 0.010f, 0.013f),
    VENT(0.030f, 0.030f, 0.034f),
    METAL(0.62f, 0.63f, 0.66f),
    DARK(0.020f, 0.020f, 0.024f),
    LETTER(0.36f, 0.36f, 0.39f),
    GOLD(0.42f, 0.33f, 0.19f)
}

internal enum class Tint { PRIMARY, OPPOSITE, TERTIARY }

/** Something with a volume. [piece] is its place in [IntroModels.pieces], [tint] is only for the pebbles. */
internal class Solid(
    val piece: Int,
    val part: Part,
    val material: Material,
    val model: Matrix4,
    val tint: Tint? = null,
    val isMirrored: Boolean = false
)

/** What a flat square shows, in the order of the shader. */
internal enum class VeilKind { SHADOW, RAYS, HALO }

/** Something without a volume: a square that goes from -1 to 1, partly transparent. */
internal class Veil(val kind: VeilKind, val strength: Float, val model: Matrix4)

/**
 * The scene at a given moment.
 *
 * @param glow how much light comes out of the case, at [mouth]
 * @param led how bright the light in front of the case is
 * @param charged whether this light is green, from 0 to 1
 */
internal class IntroScene(
    val time: Float,
    val shadows: List<Veil>,
    val solids: List<Solid>,
    val lights: List<Veil>,
    val glow: Float,
    val mouth: Vector,
    val led: Float,
    val charged: Float,
    val zoom: Float
)

/** A ring that goes away from the middle. [size] is a part of half of the width of the stage. */
internal class Wave(val size: Float, val strength: Float, val petals: Int, val isTertiary: Boolean)

/** The big shape behind everything. [morph] is how many shapes it went through, [turn] is in radians. */
internal class Backdrop(val size: Float, val turn: Float, val morph: Float, val waves: List<Wave>)

/**
 * The AirPods come out of their case. Everything only depends on the time in seconds, there's nothing to keep from one frame
 * to the next one: any moment can be drawn directly, the last one too.
 *
 * One unit is one centimeter. The scene is [WIDTH] wide and [HEIGHT] high, and the middle is where the case lands.
 */
internal object IntroTimeline {
    private const val START = 0.15f
    const val LAND = 0.92f
    const val OPEN = 2.05f
    private const val OUT = 2.42f
    const val TITLE = 4.15f

    /** Everything is at its place, and only floats. */
    const val END = 5.6f

    /** Nothing moves anymore: a page that stays open must not empty the battery. */
    const val REST = 26f

    const val WIDTH = 9.6f
    const val HEIGHT = 10.4f

    /** The middle of what's shown at the end, that isn't where the case lands. */
    const val MIDDLE = -0.8f

    /** What's felt, and when. */
    val beats = listOf(
        LAND to Feel.LIMIT,
        1.62f to Feel.TICK, 1.74f to Feel.TICK, 1.86f to Feel.TICK, 1.98f to Feel.TICK,
        OPEN + 0.05f to Feel.CONFIRM,
        OUT + 0.35f to Feel.TICK, OUT + 0.46f to Feel.TICK,
        TITLE to Feel.DONE
    )

    fun backdrop(time: Float): Backdrop {
        val landed = time - LAND
        val bounce = if (landed > 0) 0.10f * exp(-5 * landed) * sin(14 * landed) else 0f
        return Backdrop(
            size = 0.80f * spring(time - 0.05f, 7f, 0.55f) + bounce + 0.20f * spring(time - OPEN, 8f, 0.45f),
            turn = 0.6f * spring(landed, 5f, 0.6f) + 1.1f * spring(time - OPEN, 4f, 0.6f) + 0.5f * spring(time - 3.6f, 4f, 0.7f),
            morph = spring(landed, 7f, 0.6f) + spring(time - OPEN, 7f, 0.6f) + spring(time - 3.6f, 6f, 0.65f),
            // two when it lands, one when it opens
            waves = listOf(wave(landed, 22, false), wave(landed - 0.13f, 22, false), wave(time - OPEN, 16, true))
        )
    }

    private fun wave(since: Float, petals: Int, isTertiary: Boolean): Wave {
        val k = (since / 0.95f).coerceIn(0f, 1f)
        return Wave(0.72f + 1.25f * (1 - (1 - k).pow(3)), if (k > 0) (1 - k).pow(1.6f) else 0f, petals, isTertiary)
    }

    /** How far something that appears at [start] is: 0 at first, 1 at the end, a bit more in between. */
    fun appearance(time: Float, start: Float) = spring(time - start, 9f, 0.55f)

    /** @param turn how the finger turns the scene, in radians around y and around x */
    fun scene(models: IntroModels, time: Float, turnY: Float = 0f, turnX: Float = 0f): IntroScene {
        // slow waves, that begin once everything is there and end before nothing moves anymore
        val floating = smoothstep(END - 1.2f, END + 0.6f, time) * (1 - smoothstep(REST - 4, REST, time))

        // the case falls in while it turns, bounces, is nervous, opens, and makes room for the buds
        val fall = spring(time - START, 6.4f, 0.72f)
        val turned = 1 - (1 - ((time - START) / 1.45f).coerceIn(0f, 1f)).pow(3)
        val look = spring(time - 1.45f, 8f, 0.7f)
        val away = spring(time - OUT - 0.85f, 4.6f, 0.82f)
        val landed = time - LAND
        val squash = if (landed > 0) 0.13f * exp(-5.5f * landed) * cos(17 * landed) * smoothstep(0f, 0.03f, landed) else 0f
        val nervous = smoothstep(1.45f, 2f, time) * (1 - smoothstep(OPEN, OPEN + 0.12f, time))
        val opened = time - OPEN
        val kick = if (opened > 0) 0.55f * exp(-6 * opened) * sin(13 * opened) else 0f
        val caseSize = lerp(1.18f, 0.98f, away) * (1 + 0.05f * nervous)
        val caseAt = Vector(
            0f,
            lerp(lerp(16f, 0f, fall), -3.35f, away) - kick + 0.10f * floating * sin(time * 1.3f),
            lerp(0f, -1.6f, away)
        )
        val caseTurn = Quaternion.around(0f, 0f, 1f, 0.055f * nervous * sin(time * 52) + 0.9f * (1 - fall) * (1 - turned)) *
            Quaternion.around(1f, 0f, 0f, lerp(lerp(0.10f, 0.62f, look), 0.50f, away)) *
            Quaternion.around(0f, 1f, 0f, -2.5f * PI.toFloat() * (1 - turned) - 0.38f * (1 - look) - 0.16f * away)
        val case = Matrix4.moved(caseAt) * Matrix4.turned(caseTurn) *
            Matrix4.scaled(caseSize * (1 + squash / 2), caseSize * (1 - squash), caseSize * (1 + squash / 2))
        val lid = case * Matrix4.moved(models.hinge) * Matrix4.turned(Quaternion.around(1f, 0f, 0f, -1.98f * spring(opened, 13f, 0.40f))) *
            Matrix4.moved(models.hinge * -1f)
        val mouth = case * Vector(0f, 1f, 0f)
        val up = Matrix4.turned(caseTurn) * Vector(0f, 1f, 0f)

        val solids = mutableListOf<Solid>()
        fun add(part: Part, model: Matrix4, isMirrored: Boolean = false) = models.of(part).forEach {
            solids += Solid(it, part, models.pieces[it].material, model, isMirrored = isMirrored)
        }
        add(Part.BASE, case)
        add(Part.LID, lid)
        val shadows = mutableListOf(
            Veil(
                VeilKind.SHADOW,
                0.5f * smoothstep(0.7f, 1f, fall),
                Matrix4.moved(caseAt + Vector(0.2f, -1f, -2f)) * Matrix4.scaled(4.9f * caseSize, 3.9f * caseSize, 1f)
            )
        )

        for (isRight in listOf(false, true)) {
            // the right one does the same in a mirror, a bit later
            val side = if (isRight) -1f else 1f
            val since = time - OUT - if (isRight) 0.11f else 0f
            val risen = smoothstep(0f, 0.62f, since)
            val gone = spring(since - 0.50f, 3.7f, 0.70f)
            val way = gone.coerceIn(0f, 1f)
            val dockTurn = caseTurn * if (isRight) models.dockTurn.mirrored() else models.dockTurn
            // it slides out along its stem, that leans in the case, then goes up
            val height = 3.5f * risen
            val slide = Matrix4.turned(dockTurn) * Vector(0f, 1f, 0f) - up
            val above = case * Vector(models.dock.x * side, models.dock.y, models.dock.z) + up * height + slide * (1 - exp(-height))
            val home = Vector(
                -2.12f * side,
                2.35f + (if (isRight) -0.18f else 0.12f) + floating * 0.16f * sin(time * 1.55f + if (isRight) 2.1f else 0f),
                1.3f
            )
            // once around each other, one above the other: they are too long to only go around
            val angle = (1 - way) * 2.3f * PI.toFloat()
            val arch = sin(PI.toFloat() * way)
            val at = lerp(above, home, gone) +
                Vector(-0.6f * arch * side * cos(angle), (0.6f + 1.1f * side) * arch, 1.8f * arch * side * sin(angle) + 2.1f * arch)

            val homeTurn = Quaternion.around(0f, 0f, 1f, (0.17f + 0.03f * floating * sin(time * 1.1f + side)) * side) *
                Quaternion.around(0f, 1f, 0f, (-0.34f + 0.10f * floating * sin(time * 0.8f + side)) * side) *
                Quaternion.around(1f, 0f, 0f, 0.12f)
            val spin = Quaternion.around(0f, 1f, 0f, (1 - gone) * 2 * PI.toFloat() * side * smoothstep(0.50f, 0.95f, since))
            val size = lerp(caseSize, 1.52f, gone)
            val bud = Matrix4.moved(at) * Matrix4.turned(spin * slerp(dockTurn, homeTurn, smoothstep(0f, 1f, way))) *
                Matrix4.scaled(size * side, size, size)

            add(Part.BUD, bud, isMirrored = isRight)
            add(if (isRight) Part.RIGHT else Part.LEFT, bud, isMirrored = isRight)
            shadows += Veil(
                VeilKind.SHADOW,
                0.42f * smoothstep(0.3f, 0.9f, way),
                Matrix4.moved(at + Vector(0.25f, -1.5f, -2.6f)) * Matrix4.scaled(2.7f, 3.7f, 1f)
            )
        }

        val shapes = models.of(Part.PEBBLE)
        pebbles.forEachIndexed { i, pebble ->
            val since = opened - 0.05f - 0.028f * (i * 5 % pebbles.size)
            if (since <= 0) return@forEachIndexed
            val gone = spring(since, 3.3f + 0.35f * (i % 4), 0.62f)
            val lift = 1.6f * sin(PI.toFloat() * gone.coerceIn(0f, 1f)) + 0.18f * floating * sin(time * (0.7f + 0.13f * (i % 5)) + i)
            val spin = Quaternion.around(sin(i * 2.4f), 0.8f, cos(i * 1.7f), 7.5f * (1 - exp(-1.05f * since)) + i)
            // they end more or less in front of who looks
            val homeTurn = Quaternion.around(0f, 0f, 1f, (pebble.tilt ?: (i * 1.3f)) + 0.35f * floating * sin(time * 0.4f + i)) *
                Quaternion.around(sin(i * 3.1f), cos(i * 2.2f), 0f, 0.55f)
            solids += Solid(
                shapes[pebble.shape],
                Part.PEBBLE,
                Material.PEBBLE,
                Matrix4.moved(lerp(mouth, pebble.at, gone) + Vector(0f, lift, 0f)) *
                    Matrix4.turned(slerp(spin, homeTurn, smoothstep(0.9f, 3f, since))) *
                    // never flat: there would be no telling where it faces
                    Matrix4.scaled(pebble.size * spring(since, 5.5f, 0.55f).coerceAtLeast(0.001f)),
                pebble.tint
            )
        }

        val burst = if (opened > 0) (opened / 0.10f).coerceAtMost(1f) * (0.22f + 0.95f * exp(-2 * opened)) else 0f
        val flash = if (opened > 0) exp(-7 * (opened - 0.06f).coerceAtLeast(0f)) else 0f
        val lights = listOf(
            // they start at the bottom of their square
            Veil(
                VeilKind.RAYS,
                0.55f * (burst - 0.18f).coerceAtLeast(0f),
                Matrix4.moved(mouth) * Matrix4.scaled(5.2f, 5.6f, 1f) * Matrix4.moved(0f, 0.98f, 0f)
            ),
            Veil(VeilKind.HALO, 0.55f * flash, Matrix4.moved(mouth + Vector(0f, 0.6f, 1.5f)) * Matrix4.scaled(6f))
        )

        // slower and slower, until the lid is about to open
        val blink = smoothstep(LAND + 0.1f, LAND + 0.2f, time) * (0.75f + 0.25f * cos(landed * 9 * (1 - smoothstep(1.9f, 2.2f, time))))

        val scene = IntroScene(
            time = time,
            shadows = shadows,
            solids = solids,
            lights = lights,
            glow = burst,
            mouth = mouth,
            led = blink,
            charged = smoothstep(1.80f, 1.95f, time),
            zoom = 1 + 0.10f * smoothstep(1.3f, 2f, time) * (1 - smoothstep(OUT, OUT + 0.8f, time)) + 0.05f * exp(-60 * landed * landed)
        )
        return if (turnX == 0f && turnY == 0f) scene else scene.turned(turnY, turnX)
    }

    /** The scene turns, not the camera: the light has to slide on it. */
    private fun IntroScene.turned(turnY: Float, turnX: Float): IntroScene {
        val turn = Matrix4.moved(0f, MIDDLE, 0f) *
            Matrix4.turned(Quaternion.around(1f, 0f, 0f, turnX) * Quaternion.around(0f, 1f, 0f, turnY)) *
            Matrix4.moved(0f, -MIDDLE, 0f)
        return IntroScene(
            time = time,
            shadows = shadows.map { Veil(it.kind, it.strength, turn * it.model) },
            solids = solids.map { Solid(it.piece, it.part, it.material, turn * it.model, it.tint, it.isMirrored) },
            lights = lights.map { Veil(it.kind, it.strength, turn * it.model) },
            glow = glow,
            mouth = turn * mouth,
            led = led,
            charged = charged,
            zoom = zoom
        )
    }

    /** One of the shapes that jump out of the case, and where it ends. The hearts have to be upright. */
    private class Pebble(x: Float, y: Float, z: Float, val size: Float, val shape: Int, val tint: Tint, val tilt: Float? = null) {
        val at = Vector(x, y, z)
    }

    private val pebbles = listOf(
        Pebble(-3.7f, 5.3f, -2.5f, 0.85f, 0, Tint.PRIMARY),
        Pebble(3.9f, 6.3f, -4.0f, 1.05f, 1, Tint.OPPOSITE),
        Pebble(-4.3f, 0.4f, -3.4f, 0.75f, 2, Tint.TERTIARY),
        Pebble(4.2f, 1.2f, -2.2f, 0.62f, 3, Tint.PRIMARY),
        Pebble(3.1f, -2.9f, 1.4f, 0.55f, 4, Tint.TERTIARY),
        Pebble(-3.4f, -3.7f, 0.6f, 0.66f, 5, Tint.OPPOSITE, tilt = 0.25f),
        Pebble(0.2f, 6.9f, -5.0f, 0.90f, 6, Tint.TERTIARY),
        Pebble(-1.9f, 7.6f, -1.0f, 0.42f, 3, Tint.OPPOSITE),
        Pebble(2.0f, 4.9f, -6.0f, 0.70f, 5, Tint.PRIMARY, tilt = -0.2f),
        Pebble(-4.6f, 3.0f, 1.2f, 0.36f, 4, Tint.PRIMARY),
        Pebble(4.5f, 3.9f, 0.8f, 0.34f, 0, Tint.TERTIARY),
        Pebble(4.4f, -5.0f, -3.0f, 0.80f, 2, Tint.PRIMARY),
        Pebble(-4.8f, -6.0f, -3.5f, 0.90f, 1, Tint.TERTIARY),
        Pebble(-4.6f, -1.7f, 0.4f, 0.34f, 6, Tint.OPPOSITE)
    )
}

/** From 0 to 1 with a spring that is let go at 0: it goes too far, and comes back. [damping] is below 1. */
private fun spring(since: Float, speed: Float, damping: Float): Float {
    if (since <= 0) return 0f
    val frequency = speed * sqrt(1 - damping * damping)
    return 1 - exp(-damping * speed * since) * (cos(frequency * since) + damping * speed / frequency * sin(frequency * since))
}

private fun smoothstep(start: Float, end: Float, at: Float): Float {
    val k = ((at - start) / (end - start)).coerceIn(0f, 1f)
    return k * k * (3 - 2 * k)
}
