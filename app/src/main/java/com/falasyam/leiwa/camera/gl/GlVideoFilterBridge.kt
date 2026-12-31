package com.falasyam.leiwa.camera.gl

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.falasyam.leiwa.camera.ColorGrading
import com.falasyam.leiwa.camera.CubeLut
import com.falasyam.leiwa.camera.CubeLutParser
import com.falasyam.leiwa.model.BlackMistFilter
import com.falasyam.leiwa.model.LeitzLookProfile
import com.falasyam.leiwa.model.LensSimulation
import com.falasyam.leiwa.model.MonochromOpticalFilter
import com.falasyam.leiwa.model.MonochromToning
import com.falasyam.leiwa.model.StarFilter
import com.falasyam.leiwa.model.TakumarFlare
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dedicated offscreen EGL14 + GLES 2.0 video filter bridge.
 *
 * Receives raw Camera2 frames on an OES SurfaceTexture, applies the full Leica GLSL
 * fragment shader (3x3 color matrix, offset, lookIntensity, Monochrom filter/toning,
 * Black Mist, Halation, Vignette, luminance-aware Grain, ToneCurve, optional .cube LUT),
 * and renders straight into MediaRecorder's input Surface so effects are baked into the MP4.
 */
class GlVideoFilterBridge(
    private val context: Context,
    private val width: Int,
    private val height: Int,
    private val encoderSurface: Surface,
    private val activeLook: LeitzLookProfile,
    private val activeLens: LensSimulation = LensSimulation.SUMMICRON_35,
    private val lookIntensity: Float = 1.0f,
    private val monochromFilter: MonochromOpticalFilter = MonochromOpticalFilter.ORANGE,
    private val monochromToning: MonochromToning = MonochromToning.NEUTRAL,
    private val blackMistFilter: BlackMistFilter = BlackMistFilter.OFF,
    private val customLutUri: String? = null,
    private val enableVignette: Boolean = true,
    private val enableGrain: Boolean = true,
    private val enableToneCurve: Boolean = true,
    private val enableHalation: Boolean = false,
    private val enableSwirlyBokeh: Boolean = false,
    private val enableCinematic: Boolean = false,
    private val starFilter: StarFilter = StarFilter.OFF,
    private val takumarFlare: TakumarFlare = TakumarFlare.OFF
) : SurfaceTexture.OnFrameAvailableListener {

    private var glThread: HandlerThread? = null
    private var glHandler: Handler? = null

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var programId = 0
    private var oesTextureId = 0
    private var lutTextureId = 0
    private var loadedLutSize = 0f

    private var inputSurfaceTexture: SurfaceTexture? = null
    @Volatile var inputSurface: Surface? = null
        private set

    @Volatile private var running = false
    @Volatile private var recordingStarted = false
    private var lastPtsNs = -1L
    private val texMatrix = FloatArray(16)
    private val glColorMatrix3 = FloatArray(9)
    private val glColorOffset3 = FloatArray(3)

    private val quadVertices = floatArrayOf(
        -1f, -1f, 0f, 0f,
         1f, -1f, 1f, 0f,
        -1f,  1f, 0f, 1f,
         1f,  1f, 1f, 1f
    )
    private val vertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(quadVertices.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(quadVertices)
            position(0)
        }

    // Shader locations
    private var aPositionLoc = -1
    private var aTexCoordLoc = -1
    private var uTexMatrixLoc = -1
    private var uContrastLoc = -1
    private var uSaturationLoc = -1
    private var uLookIntensityLoc = -1
    private var uColorMatrixLoc = -1
    private var uColorOffsetLoc = -1
    private var uMonochromToningLoc = -1
    private var uIsMonochromLoc = -1
    private var uBlackMistLoc = -1
    private var uLensGlowLoc = -1
    private var uVignetteStrengthLoc = -1
    private var uLutTexLoc = -1
    private var uHasLutLoc = -1
    private var uLutSizeLoc = -1
    private var uEnableVignetteLoc = -1
    private var uEnableGrainLoc = -1
    private var uEnableToneCurveLoc = -1
    private var uEnableFocusPeakingLoc = -1
    private var uEnableZebraLoc = -1
    private var uEnableHalationLoc = -1
    private var uEnableSwirlyBokehLoc = -1
    private var uEnableCinematicLoc = -1
    private var uStarPointsLoc = -1
    private var uTakumarFlareLoc = -1
    private var uTimeLoc = -1

    fun start(): Surface? {
        val thread = HandlerThread("LeiWaGlVideoEncoder").apply { start() }
        val handler = Handler(thread.looper)
        glThread = thread
        glHandler = handler

        val readyLatch = CountDownLatch(1)
        val ok = AtomicBoolean(false)

        handler.post {
            val initialized = initGl()
            ok.set(initialized)
            if (initialized) {
                running = true
            }
            readyLatch.countDown()
        }

        readyLatch.await(3, TimeUnit.SECONDS)
        return if (ok.get()) inputSurface else {
            release()
            null
        }
    }

    private fun initGl(): Boolean {
        return try {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) return false
            val version = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false

            val eglRecordableAndroid = 0x3142
            val attribList = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                eglRecordableAndroid, 1,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0) || configs[0] == null) {
                return false
            }

            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (eglContext == EGL14.EGL_NO_CONTEXT) return false

            val surfAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], encoderSurface, surfAttribs, 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE) return false

            if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) return false

            val vertSrc = context.assets.open("shaders/leitz_oes_vert.glsl").bufferedReader().use { it.readText() }
            val fragSrc = context.assets.open("shaders/leitz_oes_frag.glsl").bufferedReader().use { it.readText() }
            programId = createProgram(vertSrc, fragSrc)
            if (programId == 0) return false

            aPositionLoc = GLES20.glGetAttribLocation(programId, "aPosition")
            aTexCoordLoc = GLES20.glGetAttribLocation(programId, "aTexCoord")
            uTexMatrixLoc = GLES20.glGetUniformLocation(programId, "uTexMatrix")
            uContrastLoc = GLES20.glGetUniformLocation(programId, "uContrast")
            uSaturationLoc = GLES20.glGetUniformLocation(programId, "uSaturation")
            uLookIntensityLoc = GLES20.glGetUniformLocation(programId, "uLookIntensity")
            uColorMatrixLoc = GLES20.glGetUniformLocation(programId, "uColorMatrix")
            uColorOffsetLoc = GLES20.glGetUniformLocation(programId, "uColorOffset")
            uMonochromToningLoc = GLES20.glGetUniformLocation(programId, "uMonochromToning")
            uIsMonochromLoc = GLES20.glGetUniformLocation(programId, "uIsMonochrom")
            uBlackMistLoc = GLES20.glGetUniformLocation(programId, "uBlackMist")
            uLensGlowLoc = GLES20.glGetUniformLocation(programId, "uLensGlow")
            uVignetteStrengthLoc = GLES20.glGetUniformLocation(programId, "uVignetteStrength")
            uLutTexLoc = GLES20.glGetUniformLocation(programId, "uLutTex")
            uHasLutLoc = GLES20.glGetUniformLocation(programId, "uHasLut")
            uLutSizeLoc = GLES20.glGetUniformLocation(programId, "uLutSize")
            uEnableVignetteLoc = GLES20.glGetUniformLocation(programId, "uEnableVignette")
            uEnableGrainLoc = GLES20.glGetUniformLocation(programId, "uEnableGrain")
            uEnableToneCurveLoc = GLES20.glGetUniformLocation(programId, "uEnableToneCurve")
            uEnableFocusPeakingLoc = GLES20.glGetUniformLocation(programId, "uEnableFocusPeaking")
            uEnableZebraLoc = GLES20.glGetUniformLocation(programId, "uEnableZebra")
            uEnableHalationLoc = GLES20.glGetUniformLocation(programId, "uEnableHalation")
            uEnableSwirlyBokehLoc = GLES20.glGetUniformLocation(programId, "uEnableSwirlyBokeh")
            uEnableCinematicLoc = GLES20.glGetUniformLocation(programId, "uEnableCinematic")
            uStarPointsLoc = GLES20.glGetUniformLocation(programId, "uStarPoints")
            uTakumarFlareLoc = GLES20.glGetUniformLocation(programId, "uTakumarFlare")
            uTimeLoc = GLES20.glGetUniformLocation(programId, "uTime")

            val textures = IntArray(1)
            GLES20.glGenTextures(1, textures, 0)
            oesTextureId = textures[0]
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

            // Preload optional .cube 3D LUT atlas once
            if (!customLutUri.isNullOrBlank()) {
                val lut: CubeLut? = CubeLutParser.parseFromUri(context, customLutUri)
                if (lut != null) {
                    val atlas = lut.to2DAtlasBitmap()
                    val ids = IntArray(1)
                    GLES20.glGenTextures(1, ids, 0)
                    lutTextureId = ids[0]
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTextureId)
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
                    GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, atlas, 0)
                    atlas.recycle()
                    loadedLutSize = lut.size.toFloat()
                }
            }

            // Precompute color matrix (3x3 column-major) + offset
            val m = ColorGrading.buildColorMatrix(activeLook, monochromFilter, monochromToning).array
            glColorMatrix3[0] = m[0]; glColorMatrix3[1] = m[5]; glColorMatrix3[2] = m[10]
            glColorMatrix3[3] = m[1]; glColorMatrix3[4] = m[6]; glColorMatrix3[5] = m[11]
            glColorMatrix3[6] = m[2]; glColorMatrix3[7] = m[7]; glColorMatrix3[8] = m[12]
            glColorOffset3[0] = m[4] / 255f
            glColorOffset3[1] = m[9] / 255f
            glColorOffset3[2] = m[14] / 255f

            val st = SurfaceTexture(oesTextureId).apply {
                setDefaultBufferSize(width, height)
                setOnFrameAvailableListener(this@GlVideoFilterBridge, glHandler)
            }
            inputSurfaceTexture = st
            inputSurface = Surface(st)
            true
        } catch (e: Throwable) {
            Log.e("GlVideoFilterBridge", "initGl failed", e)
            false
        }
    }

    fun markRecordingStarted() {
        lastPtsNs = -1L
        recordingStarted = true
    }

    override fun onFrameAvailable(surfaceTexture: SurfaceTexture?) {
        if (!running) return
        val st = inputSurfaceTexture ?: return
        try {
            st.updateTexImage()
            // Do not submit buffers to MediaRecorder before mediaRecorder.start() has returned
            if (!recordingStarted) return
            st.getTransformMatrix(texMatrix)

            GLES20.glViewport(0, 0, width, height)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            GLES20.glUseProgram(programId)

            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)

            if (lutTextureId != 0 && loadedLutSize > 1f) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTextureId)
                if (uLutTexLoc >= 0) GLES20.glUniform1i(uLutTexLoc, 1)
                if (uHasLutLoc >= 0) GLES20.glUniform1f(uHasLutLoc, 1f)
                if (uLutSizeLoc >= 0) GLES20.glUniform1f(uLutSizeLoc, loadedLutSize)
            } else {
                if (uHasLutLoc >= 0) GLES20.glUniform1f(uHasLutLoc, 0f)
                if (uLutSizeLoc >= 0) GLES20.glUniform1f(uLutSizeLoc, 0f)
            }

            val isMono = activeLook == LeitzLookProfile.MONOCHROM || activeLook == LeitzLookProfile.MONOCHROM_HC || activeLook == LeitzLookProfile.BW_NAT
            val (tonR, tonG, tonB) = when (monochromToning) {
                MonochromToning.NEUTRAL -> Triple(1.0f, 1.0f, 1.0f)
                MonochromToning.WARM_SILVER -> Triple(1.06f, 1.01f, 0.92f)
                MonochromToning.SELENIUM -> Triple(0.99f, 0.96f, 1.05f)
            }
            val blackMistAmount = when (blackMistFilter) {
                BlackMistFilter.OFF -> 0f
                BlackMistFilter.QUARTER -> 0.25f
                BlackMistFilter.HALF -> 0.50f
            }
            val lensGlow = when (activeLens) {
                LensSimulation.NOCTILUX_50 -> 0.34f
                LensSimulation.SUMMILUX_28 -> 0.14f
                else -> 0f
            }
            val vigStrength = when (activeLens) {
                LensSimulation.NOCTILUX_50 -> 0.95f
                LensSimulation.SUMMILUX_28 -> 0.72f
                LensSimulation.SUMMICRON_35 -> 0.55f
                LensSimulation.SUMMICRON_75 -> 0.45f
                LensSimulation.SUMMARIT_90 -> 0.38f
            }

            if (uTexMatrixLoc >= 0) GLES20.glUniformMatrix4fv(uTexMatrixLoc, 1, false, texMatrix, 0)
            if (uContrastLoc >= 0) GLES20.glUniform1f(uContrastLoc, activeLook.contrast)
            if (uSaturationLoc >= 0) GLES20.glUniform1f(uSaturationLoc, activeLook.saturation)
            if (uLookIntensityLoc >= 0) GLES20.glUniform1f(uLookIntensityLoc, lookIntensity.coerceIn(0f, 1f))
            if (uColorMatrixLoc >= 0) GLES20.glUniformMatrix3fv(uColorMatrixLoc, 1, false, glColorMatrix3, 0)
            if (uColorOffsetLoc >= 0) GLES20.glUniform3f(uColorOffsetLoc, glColorOffset3[0], glColorOffset3[1], glColorOffset3[2])
            if (uMonochromToningLoc >= 0) GLES20.glUniform3f(uMonochromToningLoc, tonR, tonG, tonB)
            if (uIsMonochromLoc >= 0) GLES20.glUniform1f(uIsMonochromLoc, if (isMono) 1f else 0f)
            if (uBlackMistLoc >= 0) GLES20.glUniform1f(uBlackMistLoc, blackMistAmount)
            if (uLensGlowLoc >= 0) GLES20.glUniform1f(uLensGlowLoc, lensGlow)
            if (uVignetteStrengthLoc >= 0) GLES20.glUniform1f(uVignetteStrengthLoc, vigStrength)
            if (uEnableVignetteLoc >= 0) GLES20.glUniform1f(uEnableVignetteLoc, if (enableVignette) 1f else 0f)
            if (uEnableGrainLoc >= 0) GLES20.glUniform1f(uEnableGrainLoc, if (enableGrain) 1f else 0f)
            if (uEnableToneCurveLoc >= 0) GLES20.glUniform1f(uEnableToneCurveLoc, if (enableToneCurve) 1f else 0f)
            if (uEnableFocusPeakingLoc >= 0) GLES20.glUniform1f(uEnableFocusPeakingLoc, 0f)
            if (uEnableZebraLoc >= 0) GLES20.glUniform1f(uEnableZebraLoc, 0f)
            if (uEnableHalationLoc >= 0) GLES20.glUniform1f(uEnableHalationLoc, if (enableHalation) 1f else 0f)
            if (uEnableSwirlyBokehLoc >= 0) GLES20.glUniform1f(uEnableSwirlyBokehLoc, if (enableSwirlyBokeh) 1f else 0f)
            if (uEnableCinematicLoc >= 0) GLES20.glUniform1f(uEnableCinematicLoc, if (enableCinematic) 1f else 0f)
            if (uStarPointsLoc >= 0) GLES20.glUniform1f(uStarPointsLoc, starFilter.points.toFloat())
            if (uTakumarFlareLoc >= 0) GLES20.glUniform1f(uTakumarFlareLoc, takumarFlare.strength)
            if (uTimeLoc >= 0) GLES20.glUniform1f(uTimeLoc, (SystemClock.uptimeMillis() % 10000L) / 1000f)

            vertexBuffer.position(0)
            GLES20.glEnableVertexAttribArray(aPositionLoc)
            GLES20.glVertexAttribPointer(aPositionLoc, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer)

            vertexBuffer.position(2)
            GLES20.glEnableVertexAttribArray(aTexCoordLoc)
            GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            GLES20.glDisableVertexAttribArray(aPositionLoc)
            GLES20.glDisableVertexAttribArray(aTexCoordLoc)

            // Use strictly monotonic CLOCK_MONOTONIC (System.nanoTime) instead of SurfaceTexture
            // BOOTTIME timestamp, which causes ~1-hour durations & black frames in MediaRecorder.
            val nowNs = System.nanoTime()
            val ptsNs = if (lastPtsNs >= 0L && nowNs <= lastPtsNs) lastPtsNs + 1_000L else nowNs
            lastPtsNs = ptsNs
            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ptsNs)
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        } catch (e: Throwable) {
            Log.e("GlVideoFilterBridge", "onFrameAvailable error", e)
        }
    }

    fun release() {
        recordingStarted = false
        running = false
        val handler = glHandler
        val thread = glThread
        glHandler = null
        glThread = null

        val cleanup = {
            try { inputSurface?.release() } catch (_: Throwable) {}
            inputSurface = null
            try { inputSurfaceTexture?.release() } catch (_: Throwable) {}
            inputSurfaceTexture = null

            if (oesTextureId != 0) {
                try { GLES20.glDeleteTextures(1, intArrayOf(oesTextureId), 0) } catch (_: Throwable) {}
                oesTextureId = 0
            }
            if (lutTextureId != 0) {
                try { GLES20.glDeleteTextures(1, intArrayOf(lutTextureId), 0) } catch (_: Throwable) {}
                lutTextureId = 0
            }
            if (programId != 0) {
                try { GLES20.glDeleteProgram(programId) } catch (_: Throwable) {}
                programId = 0
            }
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                try {
                    EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                    if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                    EGL14.eglTerminate(eglDisplay)
                } catch (_: Throwable) {}
            }
            eglSurface = EGL14.EGL_NO_SURFACE
            eglContext = EGL14.EGL_NO_CONTEXT
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }

        if (handler != null && thread != null && thread.isAlive) {
            val done = CountDownLatch(1)
            handler.post {
                cleanup()
                done.countDown()
            }
            done.await(2, TimeUnit.SECONDS)
            thread.quitSafely()
        } else {
            cleanup()
        }
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e("GlVideoFilterBridge", "Shader compile error: ${GLES20.glGetShaderInfoLog(shader)}")
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private fun createProgram(vertexSource: String, fragmentSource: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        if (vs == 0) return 0
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        if (fs == 0) { GLES20.glDeleteShader(vs); return 0 }
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        val status = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e("GlVideoFilterBridge", "Program link error: ${GLES20.glGetProgramInfoLog(program)}")
            GLES20.glDeleteProgram(program)
            return 0
        }
        return program
    }
}
