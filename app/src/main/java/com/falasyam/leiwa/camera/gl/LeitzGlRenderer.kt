package com.falasyam.leiwa.camera.gl

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLUtils
import android.opengl.EGL14
import android.opengl.EGLConfig as E14Config
import android.opengl.EGLContext as E14Context
import android.opengl.EGLDisplay as E14Display
import android.opengl.EGLSurface as E14Surface
import android.opengl.EGLExt
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.SystemClock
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
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class LeitzGlRenderer(
    private val context: Context,
    private val onSurfaceReady: (SurfaceTexture) -> Unit
) : GLSurfaceView.Renderer, SurfaceTexture.OnFrameAvailableListener {

    private var programId = 0
    private var textureId = 0
    private var surfaceTexture: SurfaceTexture? = null
    private val texMatrix = FloatArray(16)
    @Volatile private var frameAvailable = false

    @Volatile var activeLook: LeitzLookProfile = LeitzLookProfile.AUTHENTIC
    @Volatile var activeLens: LensSimulation = LensSimulation.SUMMICRON_35
    @Volatile var lookIntensity: Float = 1.0f
    @Volatile var monochromFilter: MonochromOpticalFilter = MonochromOpticalFilter.ORANGE
    @Volatile var monochromToning: MonochromToning = MonochromToning.NEUTRAL
    @Volatile var blackMistFilter: BlackMistFilter = BlackMistFilter.OFF
    @Volatile var starFilter: StarFilter = StarFilter.OFF
    @Volatile var takumarFlare: TakumarFlare = TakumarFlare.OFF
    @Volatile var customLutUri: String? = null
    @Volatile var enableVignette: Boolean = true
    @Volatile var enableGrain: Boolean = true
    @Volatile var enableToneCurve: Boolean = true
    @Volatile var enableFocusPeaking: Boolean = false
    @Volatile var enableZebra: Boolean = false
    @Volatile var enableHalation: Boolean = false
    @Volatile var enableSwirlyBokeh: Boolean = false
    @Volatile var isRecordingVideo: Boolean = false
    @Volatile var videoInputSurface: android.view.Surface? = null

    private var lutTextureId = 0
    private var loadedLutUri: String? = null
    private var loadedLutSize = 0f
    private val glColorMatrix3 = FloatArray(9)
    private val glColorOffset3 = FloatArray(3)

    @Volatile var recordingFrameCount: Long = 0L

    fun beginSharedEglRecording(surface: android.view.Surface) {
        videoInputSurface = surface
        isRecordingVideo = true
        recordingFrameCount = 0L
    }


    // Shared EGL14 WindowSurface encoder for baked-in shader video recording
    private var eglDisplay: E14Display = EGL14.EGL_NO_DISPLAY
    private var eglEncoderContext: E14Context = EGL14.EGL_NO_CONTEXT
    private var eglEncoderSurface: E14Surface = EGL14.EGL_NO_SURFACE

    fun initSharedEglEncoderSurface(inputSurface: android.view.Surface): Boolean {
        return try {
            val sharedContext = EGL14.eglGetCurrentContext()
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            EGL14.eglInitialize(eglDisplay, version, 0, version, 1)

            val attribList = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<E14Config>(1)
            val numConfigs = IntArray(1)
            EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0)
            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglEncoderContext = EGL14.eglCreateContext(eglDisplay, configs[0], sharedContext, ctxAttribs, 0)
            val surfAttribs = intArrayOf(EGL14.EGL_NONE)
            eglEncoderSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], inputSurface, surfAttribs, 0)
            videoInputSurface = inputSurface
            isRecordingVideo = true
            recordingFrameCount = 0L
            true
        } catch (_: Exception) {
            false
        }
    }

    fun swapEncoderFrame(timestampNanos: Long) {
        if (!isRecordingVideo || eglEncoderSurface == EGL14.EGL_NO_SURFACE) return
        try {
            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglEncoderSurface, timestampNanos)
            EGL14.eglSwapBuffers(eglDisplay, eglEncoderSurface)
            recordingFrameCount++
        } catch (_: Exception) {}
    }

    fun releaseSharedEglEncoderSurface() {
        isRecordingVideo = false
        videoInputSurface = null
        if (eglEncoderSurface != EGL14.EGL_NO_SURFACE) {
            EGL14.eglDestroySurface(eglDisplay, eglEncoderSurface)
            eglEncoderSurface = EGL14.EGL_NO_SURFACE
        }
        if (eglEncoderContext != EGL14.EGL_NO_CONTEXT) {
            EGL14.eglDestroyContext(eglDisplay, eglEncoderContext)
            eglEncoderContext = EGL14.EGL_NO_CONTEXT
        }
    }

    fun endSharedEglRecording() {
        isRecordingVideo = false
        videoInputSurface = null
    }

    fun setRecordingSurface(surface: android.view.Surface?, enabled: Boolean) {
        videoInputSurface = surface
        isRecordingVideo = enabled
    }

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

    private var aPositionLoc = 0
    private var aTexCoordLoc = 0
    private var uTexMatrixLoc = 0
    private var uContrastLoc = 0
    private var uSaturationLoc = 0
    private var uLookIntensityLoc = 0
    private var uColorMatrixLoc = 0
    private var uColorOffsetLoc = 0
    private var uMonochromToningLoc = 0
    private var uIsMonochromLoc = 0
    private var uBlackMistLoc = 0
    private var uLensGlowLoc = 0
    private var uVignetteStrengthLoc = 0
    private var uLutTexLoc = 0
    private var uHasLutLoc = 0
    private var uLutSizeLoc = 0
    private var uEnableVignetteLoc = 0
    private var uEnableGrainLoc = 0
    private var uEnableToneCurveLoc = 0
    private var uEnableFocusPeakingLoc = 0
    private var uEnableZebraLoc = 0
    private var uEnableHalationLoc = 0
    private var uEnableSwirlyBokehLoc = 0
    private var uStarPointsLoc = 0
    private var uTakumarFlareLoc = 0
    private var uTimeLoc = 0

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        val vertSrc = context.assets.open("shaders/leitz_oes_vert.glsl").bufferedReader().use { it.readText() }
        val fragSrc = context.assets.open("shaders/leitz_oes_frag.glsl").bufferedReader().use { it.readText() }
        programId = createProgram(vertSrc, fragSrc)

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
        uStarPointsLoc = GLES20.glGetUniformLocation(programId, "uStarPoints")
        uTakumarFlareLoc = GLES20.glGetUniformLocation(programId, "uTakumarFlare")
        uTimeLoc = GLES20.glGetUniformLocation(programId, "uTime")

        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        textureId = textures[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        val st = SurfaceTexture(textureId)
        st.setOnFrameAvailableListener(this)
        surfaceTexture = st
        onSurfaceReady(st)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        val st = surfaceTexture ?: return
        synchronized(this) {
            if (frameAvailable) {
                st.updateTexImage()
                st.getTransformMatrix(texMatrix)
                frameAvailable = false
            }
        }

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(programId)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)

        // Always keep uLutTex on unit 1 so it never shares unit 0 with samplerExternalOES sTexture
        syncLutTextureIfNeeded()
        GLES20.glUniform1i(uLutTexLoc, 1)
        if (lutTextureId != 0 && loadedLutSize > 1f) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTextureId)
            GLES20.glUniform1f(uHasLutLoc, 1f)
            GLES20.glUniform1f(uLutSizeLoc, loadedLutSize)
        } else {
            GLES20.glUniform1f(uHasLutLoc, 0f)
            GLES20.glUniform1f(uLutSizeLoc, 0f)
        }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)

        // Convert Android 4x5 row-major ColorMatrix to GLES 3x3 column-major + offset
        val m = ColorGrading.buildColorMatrix(activeLook, monochromFilter).array
        glColorMatrix3[0] = m[0]; glColorMatrix3[1] = m[5]; glColorMatrix3[2] = m[10]
        glColorMatrix3[3] = m[1]; glColorMatrix3[4] = m[6]; glColorMatrix3[5] = m[11]
        glColorMatrix3[6] = m[2]; glColorMatrix3[7] = m[7]; glColorMatrix3[8] = m[12]
        glColorOffset3[0] = m[4] / 255f
        glColorOffset3[1] = m[9] / 255f
        glColorOffset3[2] = m[14] / 255f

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

        GLES20.glUniformMatrix4fv(uTexMatrixLoc, 1, false, texMatrix, 0)
        GLES20.glUniform1f(uContrastLoc, activeLook.contrast)
        GLES20.glUniform1f(uSaturationLoc, activeLook.saturation)
        GLES20.glUniform1f(uLookIntensityLoc, lookIntensity.coerceIn(0f, 1f))
        GLES20.glUniformMatrix3fv(uColorMatrixLoc, 1, false, glColorMatrix3, 0)
        GLES20.glUniform3f(uColorOffsetLoc, glColorOffset3[0], glColorOffset3[1], glColorOffset3[2])
        GLES20.glUniform3f(uMonochromToningLoc, tonR, tonG, tonB)
        GLES20.glUniform1f(uIsMonochromLoc, if (isMono) 1f else 0f)
        GLES20.glUniform1f(uBlackMistLoc, blackMistAmount)
        GLES20.glUniform1f(uLensGlowLoc, lensGlow)
        GLES20.glUniform1f(uVignetteStrengthLoc, vigStrength)
        GLES20.glUniform1f(uEnableVignetteLoc, if (enableVignette) 1f else 0f)
        GLES20.glUniform1f(uEnableGrainLoc, if (enableGrain) 1f else 0f)
        GLES20.glUniform1f(uEnableToneCurveLoc, if (enableToneCurve) 1f else 0f)
        GLES20.glUniform1f(uEnableFocusPeakingLoc, if (enableFocusPeaking) 1f else 0f)
        GLES20.glUniform1f(uEnableZebraLoc, if (enableZebra) 1f else 0f)
        GLES20.glUniform1f(uEnableHalationLoc, if (enableHalation) 1f else 0f)
        GLES20.glUniform1f(uEnableSwirlyBokehLoc, if (enableSwirlyBokeh) 1f else 0f)
        if (uStarPointsLoc >= 0) GLES20.glUniform1f(uStarPointsLoc, starFilter.points.toFloat())
        if (uTakumarFlareLoc >= 0) GLES20.glUniform1f(uTakumarFlareLoc, takumarFlare.strength)
        GLES20.glUniform1f(uTimeLoc, (SystemClock.uptimeMillis() % 10000L) / 1000f)

        vertexBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aPositionLoc)
        GLES20.glVertexAttribPointer(aPositionLoc, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer)

        vertexBuffer.position(2)
        GLES20.glEnableVertexAttribArray(aTexCoordLoc)
        GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        if (isRecordingVideo && videoInputSurface != null) {
            recordingFrameCount++
        }

        GLES20.glDisableVertexAttribArray(aPositionLoc)
        GLES20.glDisableVertexAttribArray(aTexCoordLoc)
    }

    override fun onFrameAvailable(surfaceTexture: SurfaceTexture?) {
        synchronized(this) {
            frameAvailable = true
        }
    }

    private fun syncLutTextureIfNeeded() {
        val uri = customLutUri
        if (uri == loadedLutUri) return
        loadedLutUri = uri
        if (lutTextureId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(lutTextureId), 0)
            lutTextureId = 0
            loadedLutSize = 0f
        }
        if (uri.isNullOrBlank()) return
        val lut: CubeLut = CubeLutParser.parseFromUri(context, uri) ?: return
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

    fun release() {
        surfaceTexture?.release()
        surfaceTexture = null
        if (lutTextureId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(lutTextureId), 0)
            lutTextureId = 0
            loadedLutSize = 0f
        }
        if (programId != 0) {
            GLES20.glDeleteProgram(programId)
            programId = 0
        }
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        return shader
    }

    private fun createProgram(vertexSource: String, fragmentSource: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        return program
    }
}
