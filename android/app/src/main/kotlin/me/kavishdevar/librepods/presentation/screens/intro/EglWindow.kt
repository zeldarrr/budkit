package me.kavishdevar.librepods.presentation.screens.intro

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.view.Surface

/** Lets the thread that creates it draw on [surface] with OpenGL ES 3. It has to be closed by the same thread. */
internal class EglWindow(surface: Surface) : AutoCloseable {
    private val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private var context = EGL14.EGL_NO_CONTEXT
    private var window = EGL14.EGL_NO_SURFACE

    init {
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "no EGL: ${error()}" }
        try {
            // smooth edges and a precise depth if possible
            val config = config(depth = 24, samples = 4) ?: config(depth = 16, samples = 4) ?: config(depth = 16, samples = 0)
                ?: error("no configuration: ${error()}")
            context = EGL14.eglCreateContext(
                display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0
            )
            check(context != EGL14.EGL_NO_CONTEXT) { "no context: ${error()}" }
            window = EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
            check(window != EGL14.EGL_NO_SURFACE) { "no window: ${error()}" }
            check(EGL14.eglMakeCurrent(display, window, window, context)) { "can't draw: ${error()}" }
        } catch (e: RuntimeException) {
            close()
            throw e
        }
    }

    private fun config(depth: Int, samples: Int): EGLConfig? {
        val wanted = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, depth,
            EGL14.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0,
            EGL14.EGL_SAMPLES, samples,
            EGL14.EGL_NONE
        )
        val found = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val isFound = EGL14.eglChooseConfig(display, wanted, 0, found, 0, 1, count, 0) && count[0] > 0
        return if (isFound) found[0] else null
    }

    /** Shows what was drawn. False once the surface is gone. */
    fun show(): Boolean = EGL14.eglSwapBuffers(display, window)

    override fun close() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (window != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, window)
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
        // the rest of the app also uses this display: it's only released once nobody does anymore
        EGL14.eglTerminate(display)
    }

    private fun error() = "0x" + Integer.toHexString(EGL14.eglGetError())
}
