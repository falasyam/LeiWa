package com.falasyam.leiwa.camera.gl

import android.content.Context
import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import com.falasyam.leiwa.model.StarFilter
import com.falasyam.leiwa.model.TakumarFlare
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Headless EGL14 offscreen OpenGL ES 2.0 processor for Star Filter (4/6/8-point)
 * and Super Takumar Vintage Flare on still photos.
 *
 * Runs 100% on the GPU (no large Java heap IntArray/FloatArray allocations),
 * avoiding OutOfMemoryError on high-resolution images.
 */
object GpuOpticsRenderer {

    private const val VERT_SHADER = """
        attribute vec2 aPosition;
        attribute vec2 aTexCoord;
        varying vec2 vTexCoord;
        void main() {
            vTexCoord = aTexCoord;
            gl_Position = vec4(aPosition, 0.0, 1.0);
        }
    """

    private val QUAD_DATA = floatArrayOf(
        -1f, -1f, 0f, 0f,
         1f, -1f, 1f, 0f,
        -1f,  1f, 0f, 1f,
         1f,  1f, 1f, 1f
    )

    fun apply(
        context: Context,
        source: Bitmap,
        starFilter: StarFilter,
        takumarFlare: TakumarFlare
    ): Bitmap {
        if (starFilter == StarFilter.OFF && takumarFlare == TakumarFlare.OFF) return source

        var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        var program = 0
        val texIds = IntArray(1)
        var work: Bitmap? = null

        return try {
            val origW = source.width
            val origH = source.height
            val maxDim = 2048f
            val scale = (maxDim / maxOf(origW, origH).toFloat()).coerceAtMost(1.0f)
            val rw = (origW * scale).toInt().coerceAtLeast(32)
            val rh = (origH * scale).toInt().coerceAtLeast(32)

            work = if (rw != origW || rh != origH) {
                Bitmap.createScaledBitmap(source, rw, rh, true)
            } else source

            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) return source
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return source

            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0) || configs[0] == null) {
                return source
            }

            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (eglContext == EGL14.EGL_NO_CONTEXT) return source

            val pbufAttribs = intArrayOf(EGL14.EGL_WIDTH, rw, EGL14.EGL_HEIGHT, rh, EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreatePbufferSurface(display, configs[0], pbufAttribs, 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE) return source

            if (!EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext)) return source

            val fragSrc = context.assets.open("shaders/optics_fx_frag.glsl").bufferedReader().use { it.readText() }
            program = createProgram(VERT_SHADER, fragSrc)
            if (program == 0) return source

            GLES20.glViewport(0, 0, rw, rh)
            GLES20.glUseProgram(program)

            GLES20.glGenTextures(1, texIds, 0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texIds[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, work, 0)

            GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uTexture"), 0)
            GLES20.glUniform2f(GLES20.glGetUniformLocation(program, "uTexelSize"), 1f / rw, 1f / rh)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uStarPoints"), starFilter.points.toFloat())
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uTakumarFlare"), takumarFlare.strength)

            val vb: FloatBuffer = ByteBuffer.allocateDirect(QUAD_DATA.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply { put(QUAD_DATA); position(0) }

            val posLoc = GLES20.glGetAttribLocation(program, "aPosition")
            val texLoc = GLES20.glGetAttribLocation(program, "aTexCoord")
            vb.position(0)
            GLES20.glEnableVertexAttribArray(posLoc)
            GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 16, vb)
            vb.position(2)
            GLES20.glEnableVertexAttribArray(texLoc)
            GLES20.glVertexAttribPointer(texLoc, 2, GLES20.GL_FLOAT, false, 16, vb)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glFinish()

            val pixelBuf = ByteBuffer.allocateDirect(rw * rh * 4).order(ByteOrder.nativeOrder())
            GLES20.glReadPixels(0, 0, rw, rh, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixelBuf)
            pixelBuf.rewind()

            val result = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
            result.copyPixelsFromBuffer(pixelBuf)
            result
        } catch (_: Throwable) {
            source
        } finally {
            if (work != null && work !== source && !work.isRecycled) {
                work.recycle()
            }
            if (texIds[0] != 0) {
                try { GLES20.glDeleteTextures(1, texIds, 0) } catch (_: Throwable) {}
            }
            if (program != 0) {
                try { GLES20.glDeleteProgram(program) } catch (_: Throwable) {}
            }
            if (display != EGL14.EGL_NO_DISPLAY) {
                try {
                    EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, eglSurface)
                    if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, eglContext)
                    EGL14.eglTerminate(display)
                } catch (_: Throwable) {}
            }
        }
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private fun createProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertSrc)
        if (vs == 0) return 0
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc)
        if (fs == 0) { GLES20.glDeleteShader(vs); return 0 }
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }
}
