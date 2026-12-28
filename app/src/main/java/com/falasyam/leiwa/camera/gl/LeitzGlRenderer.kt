package com.falasyam.leiwa.camera.gl

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.EGL14
import android.opengl.EGLConfig as E14Config
import android.opengl.EGLContext as E14Context
import android.opengl.EGLDisplay as E14Display
import android.opengl.EGLSurface as E14Surface
import android.opengl.EGLExt
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.SystemClock
import com.falasyam.leiwa.model.LeitzLookProfile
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
    @Volatile var enableVignette: Boolean = true
    @Volatile var enableGrain: Boolean = true
    @Volatile var enableToneCurve: Boolean = true
    @Volatile var enableFocusPeaking: Boolean = false
    @Volatile var enableZebra: Boolean = false
    @Volatile var enableHalation: Boolean = false
    @Volatile var enableSwirlyBokeh: Boolean = false
    @Volatile var isRecordingVideo: Boolean = false
    @Volatile var videoInputSurface: android.view.Surface? = null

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
    private var uEnableVignetteLoc = 0
    private var uEnableGrainLoc = 0
    private var uEnableToneCurveLoc = 0
    private var uEnableFocusPeakingLoc = 0
    private var uEnableZebraLoc = 0
    private var uEnableHalationLoc = 0
    private var uEnableSwirlyBokehLoc = 0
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
        uEnableVignetteLoc = GLES20.glGetUniformLocation(programId, "uEnableVignette")
        uEnableGrainLoc = GLES20.glGetUniformLocation(programId, "uEnableGrain")
        uEnableToneCurveLoc = GLES20.glGetUniformLocation(programId, "uEnableToneCurve")
        uEnableFocusPeakingLoc = GLES20.glGetUniformLocation(programId, "uEnableFocusPeaking")
        uEnableZebraLoc = GLES20.glGetUniformLocation(programId, "uEnableZebra")
        uEnableHalationLoc = GLES20.glGetUniformLocation(programId, "uEnableHalation")
        uEnableSwirlyBokehLoc = GLES20.glGetUniformLocation(programId, "uEnableSwirlyBokeh")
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

        GLES20.glUniformMatrix4fv(uTexMatrixLoc, 1, false, texMatrix, 0)
        GLES20.glUniform1f(uContrastLoc, activeLook.contrast)
        GLES20.glUniform1f(uSaturationLoc, activeLook.saturation)
        GLES20.glUniform1f(uEnableVignetteLoc, if (enableVignette) 1f else 0f)
        GLES20.glUniform1f(uEnableGrainLoc, if (enableGrain) 1f else 0f)
        GLES20.glUniform1f(uEnableToneCurveLoc, if (enableToneCurve) 1f else 0f)
        GLES20.glUniform1f(uEnableFocusPeakingLoc, if (enableFocusPeaking) 1f else 0f)
        GLES20.glUniform1f(uEnableZebraLoc, if (enableZebra) 1f else 0f)
        GLES20.glUniform1f(uEnableHalationLoc, if (enableHalation) 1f else 0f)
        GLES20.glUniform1f(uEnableSwirlyBokehLoc, if (enableSwirlyBokeh) 1f else 0f)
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

    fun release() {
        surfaceTexture?.release()
        surfaceTexture = null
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
