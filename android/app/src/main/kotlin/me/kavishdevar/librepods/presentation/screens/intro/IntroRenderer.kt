package me.kavishdevar.librepods.presentation.screens.intro

import android.content.res.Resources
import android.opengl.GLES30
import androidx.annotation.RawRes
import androidx.compose.ui.graphics.Color
import me.kavishdevar.librepods.R
import kotlin.math.atan
import kotlin.math.pow

/** The colors of the theme that the scene is made of. */
internal data class IntroColors(val primary: Color, val opposite: Color, val tertiary: Color, val isDark: Boolean) {
    /** What comes out of the case. It has to be pale: a dark color would dirty a white page instead of lighting it. */
    val light get() = if (isDark) primary else opposite
}

/**
 * What to draw.
 *
 * @param middle where the middle of the scene is, in pixels from the top
 * @param unit how many pixels one centimeter of the scene takes
 */
internal data class IntroFrame(
    val time: Float,
    val turnY: Float,
    val turnX: Float,
    val width: Int,
    val height: Int,
    val middle: Float,
    val unit: Float,
    val colors: IntroColors
)

/** Draws the scene in the current OpenGL context. What it creates goes away with this context. */
internal class IntroRenderer(resources: Resources) {
    private val solid = Program(resources, R.raw.intro_solid_vertex, R.raw.intro_solid_fragment)
    private val flat = Program(resources, R.raw.intro_flat_vertex, R.raw.intro_flat_fragment)
    private val meshes = IntroMesh.all(resources.openRawResource(R.raw.intro_models)).map(::upload)

    /** The square of the veils has no buffer: the shader knows its corners. */
    private val square = IntArray(1).also { GLES30.glGenVertexArrays(1, it, 0) }[0]

    init {
        GLES30.glEnable(GLES30.GL_BLEND)
        // the colors are already multiplied by their opacity
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
    }

    fun draw(frame: IntroFrame) {
        val scene = IntroTimeline.scene(frame.time, frame.turnY, frame.turnX)
        val distance = DISTANCE / scene.zoom
        val angle = 2 * atan(frame.height / 2f / frame.unit / DISTANCE)
        // moved after the perspective: the case is always seen from the front, wherever it is on the page
        val camera = Matrix4.moved(0f, 1 - 2 * frame.middle / frame.height, 0f) *
            Matrix4.perspective(angle, frame.width / frame.height.toFloat(), near = 10f, far = 50f) *
            Matrix4.moved(0f, 0f, -distance)

        GLES30.glViewport(0, 0, frame.width, frame.height)
        GLES30.glDepthMask(true)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)

        drawVeils(scene.shadows, scene, camera, frame.colors)
        drawSolids(scene, camera, distance, frame.colors)
        drawVeils(scene.lights, scene, camera, frame.colors)
    }

    private fun drawSolids(scene: IntroScene, camera: Matrix4, distance: Float, colors: IntroColors) = with(solid) {
        use()
        GLES30.glDepthMask(true)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        set("camera", camera)
        set("eye", 0f, 0f, distance)
        set("rimLeft", colors.primary.toLight())
        set("rimRight", colors.tertiary.toLight())
        set("glow", colors.light.toLight().vivid().map { it * scene.glow * 1.5f })
        set("glowPlace", scene.mouth.x, scene.mouth.y, scene.mouth.z)
        // orange, then green once it's about to open
        set("led", lerp(1f, 0.02f, scene.charged), lerp(0.28f, 1f, scene.charged), lerp(0.01f, 0.30f, scene.charged), scene.led)
        set("opacity", 1f)

        for (thing in scene.solids) {
            val mesh = meshes[thing.mesh]
            // in a mirror, the triangles turn the other way
            GLES30.glFrontFace(if (thing.isMirrored) GLES30.GL_CW else GLES30.GL_CCW)
            set("model", thing.model)
            GLES30.glUniformMatrix3fv(at("normals"), 1, false, thing.model.forNormals(), 0)
            set("size", mesh.scale)
            set("kind", thing.material.ordinal)
            set("color", colors.of(thing.tint))
            GLES30.glBindVertexArray(mesh.id)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, mesh.indexCount, GLES30.GL_UNSIGNED_SHORT, 0)
        }
    }

    private fun drawVeils(veils: List<Veil>, scene: IntroScene, camera: Matrix4, colors: IntroColors) = with(flat) {
        use()
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glBindVertexArray(square)
        set("camera", camera)
        set("time", scene.time)
        set("color", colors.light.toLight().vivid())
        set("color2", (if (colors.isDark) colors.tertiary else colors.light).toLight().vivid())

        for (veil in veils) {
            if (veil.strength < 0.004f) continue
            // the halo is a reflection of the camera, it's in front of everything
            if (veil.kind == VeilKind.HALO) GLES30.glDisable(GLES30.GL_DEPTH_TEST) else GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            // light added to white doesn't show, so the rays cover the page of a light theme
            set("cover", if (veil.kind == VeilKind.RAYS && !colors.isDark) 1f else 0f)
            set("model", veil.model)
            set("kind", veil.kind.ordinal)
            set("strength", veil.strength)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    private fun IntroColors.of(tint: Tint) = when (tint) {
        Tint.WHITE -> floatArrayOf(0.86f, 0.86f, 0.88f)
        Tint.SOFT -> floatArrayOf(0.80f, 0.80f, 0.84f)
        Tint.PRIMARY -> primary.toLight()
        Tint.OPPOSITE -> opposite.toLight()
        Tint.TERTIARY -> tertiary.toLight()
    }

    private class Uploaded(val id: Int, val indexCount: Int, val scale: Float)

    private fun upload(mesh: IntroMesh): Uploaded {
        val array = IntArray(1)
        val buffers = IntArray(2)
        GLES30.glGenVertexArrays(1, array, 0)
        GLES30.glGenBuffers(2, buffers, 0)
        GLES30.glBindVertexArray(array[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, buffers[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, mesh.vertices.capacity(), mesh.vertices, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, buffers[1])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, mesh.indices.capacity(), mesh.indices, GLES30.GL_STATIC_DRAW)
        // the place, where it faces, and how much light gets there
        listOf(3 to 0, 3 to 8, 1 to 6).forEachIndexed { index, (count, offset) ->
            GLES30.glEnableVertexAttribArray(index)
            GLES30.glVertexAttribPointer(index, count, GLES30.GL_SHORT, true, IntroMesh.STRIDE, offset)
        }
        GLES30.glBindVertexArray(0)
        return Uploaded(array[0], mesh.indexCount, mesh.scale)
    }

    private companion object {
        /** From far away, like the photos of products: what's in front doesn't get much bigger. */
        const val DISTANCE = 26f
    }
}

/** The colors of a screen aren't proportional to the light it makes. */
private fun Color.toLight() = floatArrayOf(red.pow(2.2f), green.pow(2.2f), blue.pow(2.2f))

private fun FloatArray.map(transform: (Float) -> Float) = FloatArray(size) { transform(this[it]) }

/** The colors of a dark theme are pale, a light of this color would look white. */
private fun FloatArray.vivid(): FloatArray {
    val gray = 0.30f * this[0] + 0.59f * this[1] + 0.11f * this[2]
    return map { (gray + (it - gray) * 2.6f).coerceAtLeast(0.02f) }
}

private class Program(resources: Resources, @RawRes vertex: Int, @RawRes fragment: Int) {
    private val id = GLES30.glCreateProgram()
    private val places = HashMap<String, Int>()

    init {
        val shaders = listOf(
            shader(GLES30.GL_VERTEX_SHADER, resources.text(vertex)),
            shader(GLES30.GL_FRAGMENT_SHADER, resources.text(fragment))
        )
        shaders.forEach { GLES30.glAttachShader(id, it) }
        GLES30.glLinkProgram(id)
        val status = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, status, 0)
        check(status[0] != 0) { "shaders don't go together: ${GLES30.glGetProgramInfoLog(id)}" }
        shaders.forEach(GLES30::glDeleteShader)
    }

    private fun Resources.text(@RawRes resource: Int) = openRawResource(resource).bufferedReader().use { it.readText() }

    private fun shader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        check(status[0] != 0) { "a shader is refused: ${GLES30.glGetShaderInfoLog(shader)}" }
        return shader
    }

    fun use() = GLES30.glUseProgram(id)

    fun at(name: String) = places.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }

    fun set(name: String, value: Int) = GLES30.glUniform1i(at(name), value)
    fun set(name: String, value: Float) = GLES30.glUniform1f(at(name), value)
    fun set(name: String, x: Float, y: Float, z: Float) = GLES30.glUniform3f(at(name), x, y, z)
    fun set(name: String, x: Float, y: Float, z: Float, w: Float) = GLES30.glUniform4f(at(name), x, y, z, w)
    fun set(name: String, value: FloatArray) = GLES30.glUniform3f(at(name), value[0], value[1], value[2])
    fun set(name: String, value: Matrix4) = GLES30.glUniformMatrix4fv(at(name), 1, false, value.values, 0)
}
