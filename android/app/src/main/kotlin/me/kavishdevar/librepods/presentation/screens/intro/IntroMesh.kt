package me.kavishdevar.librepods.presentation.screens.intro

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.graphics.shapes.RoundedPolygon
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** What moves together, in the order of the file. The pebbles are made here, one for each shape. */
internal enum class Part { BASE, LID, BUD, LEFT, RIGHT, PEBBLE }

/** One surface of a [part]. [Part.BUD] is the left one, the other one is its reflection, except what's written on them. */
internal class Piece(val part: Part, val material: Material, val mesh: IntroMesh)

/**
 * Everything that has a volume.
 *
 * @param hinge what the lid turns around
 * @param dock where the left bud is in the case
 * @param dockTurn how it's turned there
 */
internal class IntroModels(val hinge: Vector, val dock: Vector, val dockTurn: Quaternion, val pieces: List<Piece>) {
    private val places = pieces.indices.groupBy { pieces[it].part }

    /** Where the surfaces of this part are in [pieces]. */
    fun of(part: Part) = places[part].orEmpty()
}

/**
 * A surface made of triangles, as the graphics chip reads it.
 *
 * @param vertices [STRIDE] bytes each, only made of shorts: 3 for the place in parts of [scale], 1 for how much light gets
 * there, 3 for where it faces, 1 for nothing
 * @param indices the corners of the triangles, as shorts
 */
internal class IntroMesh(val vertices: ByteBuffer, val indices: ByteBuffer, val scale: Float) {
    val vertexCount get() = vertices.capacity() / STRIDE
    val indexCount get() = indices.capacity() / Short.SIZE_BYTES

    companion object {
        const val STRIDE = 16

        /** @param models the file made by tools/intro_models.py */
        fun all(models: InputStream): IntroModels {
            val file = ByteBuffer.wrap(models.use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
            fun vector() = Vector(file.getFloat(), file.getFloat(), file.getFloat())
            val hinge = vector()
            val dock = vector()
            val dockTurn = Quaternion(file.getFloat(), file.getFloat(), file.getFloat(), file.getFloat())
            val pebbles = pebbleShapes.map { Piece(Part.PEBBLE, Material.PEBBLE, pebble(outline(it))) }
            return IntroModels(hinge, dock, dockTurn, read(file) + pebbles)
        }

        private fun read(file: ByteBuffer): List<Piece> {
            return List(file.getInt()) {
                val part = Part.entries[file.getInt()]
                val material = Material.entries[file.getInt()]
                val vertexCount = file.getInt()
                val indexCount = file.getInt()
                val scale = file.getFloat()
                val vertices = file.take(vertexCount * STRIDE)
                val indices = file.take(indexCount * Short.SIZE_BYTES)
                if (indexCount % 2 == 1) file.position(file.position() + Short.SIZE_BYTES)
                Piece(part, material, IntroMesh(vertices, indices, scale))
            }
        }

        /** OpenGL only reads what isn't in the memory of Java. All phones are little endian, like the file. */
        private fun ByteBuffer.take(size: Int): ByteBuffer {
            val part = duplicate().apply { limit(position() + size) }
            position(position() + size)
            return buffer(size).put(part).apply { rewind() }
        }

        private fun buffer(size: Int) = ByteBuffer.allocateDirect(size).order(ByteOrder.LITTLE_ENDIAN)

        @OptIn(ExperimentalMaterial3ExpressiveApi::class)
        private val pebbleShapes
            get() = listOf(
                MaterialShapes.Cookie9Sided,
                MaterialShapes.Clover4Leaf,
                MaterialShapes.Sunny,
                MaterialShapes.SoftBurst,
                MaterialShapes.Cookie6Sided,
                MaterialShapes.Heart,
                MaterialShapes.Pill
            )

        // ---- a shape of Material becomes a pebble: flat in front and behind, round at the edge

        private const val OUTLINE = 96
        private const val RINGS = 14
        private const val THICKNESS = 0.30f
        private const val EDGE = 0.34f
        private const val PEBBLE_SCALE = 1.2f

        /** Points at the same distance from each other all around [shape], from -1 to 1, counterclockwise with y up. */
        private fun outline(shape: RoundedPolygon): List<FloatArray> {
            val fine = shape.cubics.flatMap { cubic ->
                List(16) { i ->
                    val t = i / 16f
                    val a = (1 - t).pow(3)
                    val b = 3 * t * (1 - t).pow(2)
                    val c = 3 * t * t * (1 - t)
                    val d = t * t * t
                    // the shapes of Material fill a square from 0 to 1, with y down
                    val x = a * cubic.anchor0X + b * cubic.control0X + c * cubic.control1X + d * cubic.anchor1X
                    val y = a * cubic.anchor0Y + b * cubic.control0Y + c * cubic.control1Y + d * cubic.anchor1Y
                    floatArrayOf(2 * x - 1, 1 - 2 * y)
                }
            }
            val area = fine.indices.sumOf { i ->
                val (ax, ay) = fine[i]
                val (bx, by) = fine[(i + 1) % fine.size]
                (ax * by - bx * ay).toDouble()
            }
            val points = if (area < 0) fine.reversed() else fine

            val lengths = points.indices.map { i ->
                val next = points[(i + 1) % points.size]
                hypot(next[0] - points[i][0], next[1] - points[i][1])
            }
            val step = lengths.sum() / OUTLINE
            var index = 0
            var before = 0f
            return List(OUTLINE) { i ->
                while (index < points.lastIndex && before + lengths[index] < i * step) before += lengths[index++]
                val k = if (lengths[index] == 0f) 0f else ((i * step - before) / lengths[index]).coerceIn(0f, 1f)
                val next = points[(index + 1) % points.size]
                floatArrayOf(lerp(points[index][0], next[0], k), lerp(points[index][1], next[1], k))
            }
        }

        private fun pebble(outline: List<FloatArray>): IntroMesh {
            fun distance(x: Float, y: Float): Float {
                var best = Float.MAX_VALUE
                for (i in outline.indices) {
                    val a = outline[i]
                    val b = outline[(i + 1) % OUTLINE]
                    val dx = b[0] - a[0]
                    val dy = b[1] - a[1]
                    val t = (((x - a[0]) * dx + (y - a[1]) * dy) / (dx * dx + dy * dy)).coerceIn(0f, 1f)
                    val ex = x - a[0] - t * dx
                    val ey = y - a[1] - t * dy
                    best = min(best, ex * ex + ey * ey)
                }
                return sqrt(best)
            }

            fun height(x: Float, y: Float): Float {
                val k = 1 - min(distance(x, y) / EDGE, 1f)
                return THICKNESS * (1 - k.pow(2.2f)).pow(1 / 2.2f)
            }

            // both sides are the same, so only one is computed. The rings are closer to each other near the edge
            val half = (RINGS + 1) * OUTLINE
            val vertices = buffer(2 * half * STRIDE)
            for (ring in 0..RINGS) {
                val k = ring / RINGS.toFloat()
                val radius = 1 - (0.12f * k + 0.88f * k * k)
                for (i in 0 until OUTLINE) {
                    val x = outline[i][0] * radius
                    val y = outline[i][1] * radius
                    val facing = if (ring == 0) {
                        val before = outline[(i + OUTLINE - 1) % OUTLINE]
                        val after = outline[(i + 1) % OUTLINE]
                        Vector(after[1] - before[1], before[0] - after[0], 0f)
                    } else {
                        val e = 0.02f
                        Vector((height(x - e, y) - height(x + e, y)) / (2 * e), (height(x, y - e) - height(x, y + e)) / (2 * e), 1f)
                    }.normalized()
                    val z = if (ring == 0) 0f else height(x, y)
                    vertices.putVertex(ring * OUTLINE + i, Vector(x, y, z), facing)
                    vertices.putVertex(half + ring * OUTLINE + i, Vector(x, y, -z), Vector(facing.x, facing.y, -facing.z))
                }
            }

            val indices = buffer(2 * RINGS * OUTLINE * 6 * Short.SIZE_BYTES)
            fun triangle(a: Int, b: Int, c: Int) {
                indices.putShort(a.toShort()).putShort(b.toShort()).putShort(c.toShort())
            }
            for (ring in 0 until RINGS) for (i in 0 until OUTLINE) {
                val a = ring * OUTLINE + i
                val b = ring * OUTLINE + (i + 1) % OUTLINE
                val c = a + OUTLINE
                val d = b + OUTLINE
                triangle(a, b, c)
                triangle(c, b, d)
                // seen from the other side
                triangle(half + a, half + c, half + b)
                triangle(half + c, half + d, half + b)
            }
            indices.rewind()
            return IntroMesh(vertices, indices, PEBBLE_SCALE)
        }

        private fun ByteBuffer.putVertex(index: Int, at: Vector, facing: Vector) {
            fun put(place: Int, value: Float) = putShort(index * STRIDE + place * Short.SIZE_BYTES, (value * Short.MAX_VALUE).roundToInt().toShort())
            put(0, at.x / PEBBLE_SCALE)
            put(1, at.y / PEBBLE_SCALE)
            put(2, at.z / PEBBLE_SCALE)
            put(3, 1f)
            put(4, facing.x)
            put(5, facing.y)
            put(6, facing.z)
        }
    }
}
