package com.falasyam.leiwa.camera.depth

import android.content.Context
import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import com.falasyam.leiwa.model.LeicaBokehSignature
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.abs

/**
 * Headless EGL14 offscreen OpenGL ES 2.0 renderer for Lightroom/GCam-style
 * gather-based 64-tap Golden-Angle circular disc bokeh.
 *
 * Advantages over CPU bokeh:
 * - Native hardware GL_LINEAR bilinear interpolation on photo, depth & mask (zero stair-stepping)
 * - Runs at high working resolution (up to 2048px) in GPU memory (avoids Java heap OOM)
 * - True circular bokeh balls with linear-light HDR highlight expansion, anti-bleed & cat's-eye
 */
object GpuBokehRenderer {

    private const val VERT_SHADER = """
        attribute vec2 aPosition;
        attribute vec2 aTexCoord;
        varying vec2 vTexCoord;
        void main() {
            vTexCoord = vec2(aTexCoord.x, 1.0 - aTexCoord.y);
            gl_Position = vec4(aPosition, 0.0, 1.0);
        }
    """

    private val QUAD_DATA = floatArrayOf(
        -1f, -1f, 0f, 0f,
         1f, -1f, 1f, 0f,
        -1f,  1f, 0f, 1f,
         1f,  1f, 1f, 1f
    )

    fun render(
        context: Context,
        source: Bitmap,
        depthMap: DepthMap?,
        subjectMask: FloatArray?,
        subjectMaskW: Int,
        subjectMaskH: Int,
        blurFactor: Float,
        signature: LeicaBokehSignature,
        swirlyBokeh: Boolean
    ): Bitmap? {
        if (depthMap == null && subjectMask == null) return null

        var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        var program = 0
        val texIds = IntArray(3)
        var scaledWork: Bitmap? = null

        return try {
            val origW = source.width
            val origH = source.height
            val maxDim = 2048f
            val scale = (maxDim / maxOf(origW, origH).toFloat()).coerceAtMost(1.0f)
            val rw = (origW * scale).toInt().coerceAtLeast(32)
            val rh = (origH * scale).toInt().coerceAtLeast(32)

            scaledWork = if (rw != origW || rh != origH) {
                Bitmap.createScaledBitmap(source, rw, rh, true)
            } else source

            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) return null
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return null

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
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == null) {
                return null
            }

            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (eglContext == EGL14.EGL_NO_CONTEXT) return null

            val pbufAttribs = intArrayOf(EGL14.EGL_WIDTH, rw, EGL14.EGL_HEIGHT, rh, EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreatePbufferSurface(display, configs[0], pbufAttribs, 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE) return null

            if (!EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext)) return null

            val fragSrc = context.assets.open("shaders/bokeh_disc_frag.glsl").bufferedReader().use { it.readText() }
            program = createProgram(VERT_SHADER, fragSrc)
            if (program == 0) return null

            GLES20.glViewport(0, 0, rw, rh)
            GLES20.glUseProgram(program)

            // Generate & upload 3 textures: color, depth, mask
            GLES20.glGenTextures(3, texIds, 0)

            // 0: Source photo RGBA
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texIds[0])
            setLinearClamp()
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, scaledWork, 0)

            // 1: Depth map (MiDaS) as LUMINANCE
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texIds[1])
            setLinearClamp()
            if (depthMap != null) {
                uploadFloatMapAsLuminance(depthMap.data, depthMap.width, depthMap.height)
            } else {
                uploadSingleByteLuminance(128)
            }

            // 2: Subject foreground mask (ML Kit) as LUMINANCE
            GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texIds[2])
            setLinearClamp()
            if (subjectMask != null && subjectMaskW > 0 && subjectMaskH > 0) {
                uploadFloatMapAsLuminance(subjectMask, subjectMaskW, subjectMaskH)
            } else {
                uploadSingleByteLuminance(0)
            }

            val focusDepth = computeFocusDepth(depthMap, subjectMask, subjectMaskW, subjectMaskH)
            val apertureScale = (0.70f + blurFactor * 1.15f).coerceIn(0.45f, 1.85f)
            val maxRadiusPx = (rw.coerceAtLeast(rh) * (0.008f + blurFactor * 0.020f)).coerceIn(8f, 44f)
            val catEye = if (swirlyBokeh || signature == LeicaBokehSignature.SWIRLY_50MM) 0.42f else 0.0f
            val swirl = if (swirlyBokeh || signature == LeicaBokehSignature.SWIRLY_50MM) 0.24f else 0.0f
            val rim = when (signature) {
                LeicaBokehSignature.SWIRLY_50MM -> 0.28f
                LeicaBokehSignature.PORTRAIT_75MM -> 0.16f
                LeicaBokehSignature.SOFT_90MM -> 0.06f
                else -> 0.12f
            }

            GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uColorTex"), 0)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uDepthTex"), 1)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uMaskTex"), 2)
            GLES20.glUniform2f(GLES20.glGetUniformLocation(program, "uTexelSize"), 1f / rw, 1f / rh)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uFocusDepth"), focusDepth)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uApertureScale"), apertureScale)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uMaxRadiusPx"), maxRadiusPx)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uHasMask"), if (subjectMask != null) 1f else 0f)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uHasDepth"), if (depthMap != null) 1f else 0f)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uCatEyeStrength"), catEye)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uRimStrength"), rim)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uSwirlStrength"), swirl)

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
            null
        } finally {
            if (scaledWork != null && scaledWork !== source && !scaledWork.isRecycled) {
                scaledWork.recycle()
            }
            if (texIds[0] != 0 || texIds[1] != 0 || texIds[2] != 0) {
                try { GLES20.glDeleteTextures(3, texIds, 0) } catch (_: Throwable) {}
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

    private fun computeFocusDepth(
        depthMap: DepthMap?,
        subjectMask: FloatArray?,
        maskW: Int,
        maskH: Int
    ): Float {
        if (depthMap == null) return 0.72f
        val dw = depthMap.width
        val dh = depthMap.height
        val dData = depthMap.data
        if (subjectMask != null && maskW > 0 && maskH > 0) {
            var sum = 0f
            var weight = 0f
            for (y in 0 until dh) {
                val my = ((y.toFloat() / dh) * (maskH - 1)).toInt().coerceIn(0, maskH - 1)
                for (x in 0 until dw) {
                    val mx = ((x.toFloat() / dw) * (maskW - 1)).toInt().coerceIn(0, maskW - 1)
                    val mw = subjectMask[my * maskW + mx]
                    if (mw > 0.65f) {
                        sum += dData[y * dw + x] * mw
                        weight += mw
                    }
                }
            }
            if (weight > 4f) return (sum / weight).coerceIn(0.30f, 0.98f)
        }
        var cSum = 0f
        var cCnt = 0
        for (y in (dh * 0.35f).toInt() until (dh * 0.65f).toInt()) {
            for (x in (dw * 0.35f).toInt() until (dw * 0.65f).toInt()) {
                cSum += dData[y * dw + x]
                cCnt++
            }
        }
        return if (cCnt > 0) (cSum / cCnt).coerceIn(0.35f, 0.98f) else 0.72f
    }

    private fun setLinearClamp() {
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    private fun uploadFloatMapAsLuminance(data: FloatArray, w: Int, h: Int) {
        val buf = ByteBuffer.allocateDirect(w * h)
        for (i in 0 until w * h) {
            val v = (data[i].coerceIn(0f, 1f) * 255f).toInt()
            buf.put(v.toByte())
        }
        buf.position(0)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_LUMINANCE, w, h, 0, GLES20.GL_LUMINANCE, GLES20.GL_UNSIGNED_BYTE, buf)
    }

    private fun uploadSingleByteLuminance(value: Int) {
        val buf = ByteBuffer.allocateDirect(1).apply { put(value.toByte()); position(0) }
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_LUMINANCE, 1, 1, 0, GLES20.GL_LUMINANCE, GLES20.GL_UNSIGNED_BYTE, buf)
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
