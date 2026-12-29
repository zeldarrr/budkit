package me.kavishdevar.librepods

import me.kavishdevar.librepods.presentation.screens.intro.IntroMesh
import me.kavishdevar.librepods.presentation.screens.intro.IntroScene
import me.kavishdevar.librepods.presentation.screens.intro.IntroTimeline
import me.kavishdevar.librepods.presentation.screens.intro.Part
import me.kavishdevar.librepods.presentation.screens.intro.Solid
import me.kavishdevar.librepods.presentation.screens.intro.Vector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

class IntroTest {
    private val models = IntroMesh.all(File("src/main/res/raw/intro_models.bin").inputStream())

    private val origin = Vector(0f, 0f, 0f)
    private fun Solid.at() = model * origin
    private fun sceneAt(time: Float, turnY: Float = 0f, turnX: Float = 0f) = IntroTimeline.scene(models, time, turnY, turnX)
    private fun IntroScene.buds() = solids.filter { it.part == Part.BUD }.distinctBy { it.isMirrored }.map { it.at() }

    @Test
    fun `nothing jumps from one frame to the next one`() {
        val step = 1 / 240f
        var before = sceneAt(0f)
        for (i in 1..(IntroTimeline.REST / step).toInt() + 10) {
            val scene = sceneAt(i * step)
            // the pebbles appear one by one, with no size at first
            scene.solids.zip(before.solids).filter { (now, old) -> now.piece == old.piece }.forEach { (now, old) ->
                val moved = (now.at() - old.at()).length()
                assertTrue("${now.material} moved by $moved at ${scene.time}", moved < 0.75f)
            }
            val sizes = scene.solids.filter { it.part != Part.PEBBLE }.zip(before.solids).map { (now, old) -> abs(now.model.values[5] - old.model.values[5]) }
            assertTrue("something turned or grew at once at ${scene.time}", sizes.all { it < 0.35f })
            before = scene
        }
    }

    @Test
    fun `the buds are in the case until it opens, and in front of it at the end`() {
        val closed = sceneAt(IntroTimeline.OPEN)
        val case = closed.solids.first().at()
        // half of the case is 3.1 wide, and bigger at that moment
        closed.buds().forEach { assertTrue("a bud is ${(it - case).length()} away", (it - case).length() < 2.8f) }

        val (left, right) = sceneAt(IntroTimeline.REST).buds()
        assertTrue(left.x < -1 && right.x > 1)
        val end = sceneAt(IntroTimeline.REST).solids.first().at()
        assertTrue(left.y > end.y + 4 && left.z > end.z)
    }

    @Test
    fun `nothing moves anymore at the end`() {
        val a = sceneAt(IntroTimeline.REST)
        val b = sceneAt(IntroTimeline.REST + 7)
        a.solids.zip(b.solids).forEach { (one, other) -> one.model.values.zip(other.model.values).forEach { (x, y) -> assertEquals(x, y, 0.001f) } }
    }

    @Test
    fun `everything stays in what the camera sees`() {
        // it's 26 away, and draws from 10 to 50
        for (i in 0..600) sceneAt(i / 60f, turnY = 1.3f, turnX = 0.65f).solids.forEach {
            assertTrue("${it.material} at ${it.at().z}", it.at().z < 13 && it.at().z > -22)
        }
    }

    @Test
    fun `the surfaces are whole, and face outside`() {
        listOf(Part.BASE, Part.LID, Part.BUD).forEach { assertTrue("no $it", models.of(it).isNotEmpty()) }
        assertEquals(7, models.of(Part.PEBBLE).size)
        models.pieces.map { it.mesh }.forEachIndexed { number, mesh ->
            val vertices = mesh.vertices
            val indices = mesh.indices.asShortBuffer()
            fun vector(vertex: Int, from: Int) = Vector(
                vertices.getShort(vertex * IntroMesh.STRIDE + from) / 32767f,
                vertices.getShort(vertex * IntroMesh.STRIDE + from + 2) / 32767f,
                vertices.getShort(vertex * IntroMesh.STRIDE + from + 4) / 32767f
            )
            repeat(mesh.vertexCount) {
                val facing = vector(it, 8)
                assertEquals(1f, sqrt(facing.x * facing.x + facing.y * facing.y + facing.z * facing.z), 0.01f)
            }
            var wrong = 0
            for (i in 0 until mesh.indexCount step 3) {
                val (a, b, c) = List(3) { indices[i + it].toInt() and 0xffff }.onEach { assertTrue(it < mesh.vertexCount) }
                val across = (vector(b, 0) - vector(a, 0)) cross (vector(c, 0) - vector(a, 0))
                val facing = vector(a, 8) + vector(b, 8) + vector(c, 8)
                if (across.x * facing.x + across.y * facing.y + across.z * facing.z < 0) wrong++
            }
            assertTrue("$wrong triangles of mesh $number are inside out", wrong <= mesh.indexCount / 3 / 200)
        }
    }
}
