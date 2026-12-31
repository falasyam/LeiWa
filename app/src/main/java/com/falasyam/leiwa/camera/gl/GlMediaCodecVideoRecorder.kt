package com.falasyam.leiwa.camera.gl

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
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
import com.falasyam.leiwa.util.VideoDebugLogger
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Grafika-style explicit MediaCodec + MediaMuxer + EGL14 video recorder with real-time
 * Leica GLSL shader rendering and strictly relative timestamps starting from 0.
 *
 * Replaces MediaRecorder.surface bridging to avoid clock-domain mismatch (~1hr durations)
 * and silent black frames on Android 15-17 / Mali GPUs (Pixel 6a).
 */
class GlMediaCodecVideoRecorder(
    private val context: Context,
    private val outputFile: File,
    private val width: Int,
    private val height: Int,
    private val fps: Int,
    private val bitrate: Int,
    private val orientationHint: Int,
    private val deviceOrientationDegrees: Int = 0,
    private val activeLook: LeitzLookProfile,
    private val activeLens: LensSimulation,
    private val lookIntensity: Float,
    private val monochromFilter: MonochromOpticalFilter,
    private val monochromToning: MonochromToning,
    private val blackMistFilter: BlackMistFilter,
    private val customLutUri: String?,
    private val enableVignette: Boolean,
    private val enableGrain: Boolean,
    private val enableToneCurve: Boolean,
    private val enableHalation: Boolean,
    private val enableSwirlyBokeh: Boolean,
    private val enableCinematic: Boolean,
    private val starFilter: StarFilter,
    private val takumarFlare: TakumarFlare,
    private val logger: VideoDebugLogger
) : SurfaceTexture.OnFrameAvailableListener {

    private var glThread: HandlerThread? = null
    private var glHandler: Handler? = null

    private var codec: MediaCodec? = null
    private var encoderInputSurface: Surface? = null
    private var muxer: MediaMuxer? = null
    private var videoTrackIndex = -1
    private var muxerStarted = false
    private val bufferInfo = MediaCodec.BufferInfo()

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var programId = 0
    private var oesTextureId = 0
    private var lutTextureId = 0
    private var loadedLutSize = 0f

    private var inputSurfaceTexture: SurfaceTexture? = null
    @Volatile var cameraInputSurface: Surface? = null
        private set

    @Volatile private var running = false
    @Volatile private var recordingActive = false
    private var firstFrameNs = -1L
    private var lastPtsNs = -1L
    private var renderedFrames = 0L
    private var encodedSamples = 0L
    private var firstEncodedPtsUs = -1L
    private var lastEncodedPtsUs = -1L

    private val texMatrix = FloatArray(16)
    private val glColorMatrix3 = FloatArray(9)
    private val glColorOffset3 = FloatArray(3)

    // Match output dimensions & texCoord rotation directly to physical phone orientation
    // so orientationHint=0 works universally without double-rotation or squashing.
    // On Android Camera2, SurfaceTexture.getTransformMatrix already rotates the sensor buffer
    // into natural portrait space, so portrait uses standard UVs on (short x long) and
    // landscape rotates UVs by 90/270 deg on (long x short).
    private val isDeviceLandscape = deviceOrientationDegrees == 90 || deviceOrientationDegrees == 270
    private val outWidth = if (isDeviceLandscape) maxOf(width, height) else minOf(width, height)
    private val outHeight = if (isDeviceLandscape) minOf(width, height) else maxOf(width, height)

    private val quadVertices = when (deviceOrientationDegrees) {
        90 -> floatArrayOf(
            // Landscape left (top of phone points left)
            -1f, -1f, 1f, 0f,
             1f, -1f, 1f, 1f,
            -1f,  1f, 0f, 0f,
             1f,  1f, 0f, 1f
        )
        270 -> floatArrayOf(
            // Landscape right (top of phone points right)
            -1f, -1f, 0f, 1f,
             1f, -1f, 0f, 0f,
            -1f,  1f, 1f, 1f,
             1f,  1f, 1f, 0f
        )
        180 -> floatArrayOf(
            // Portrait upside-down
            -1f, -1f, 1f, 1f,
             1f, -1f, 0f, 1f,
            -1f,  1f, 1f, 0f,
             1f,  1f, 0f, 0f
        )
        else -> floatArrayOf(
            // Portrait upright (0 deg)
            -1f, -1f, 0f, 0f,
             1f, -1f, 1f, 0f,
            -1f,  1f, 0f, 1f,
             1f,  1f, 1f, 1f
        )
    }
    private val vertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(quadVertices.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply { put(quadVertices); position(0) }

    // Shader locations
    private var aPositionLoc = -1
    private var aTexCoordLoc = -1
    private var sTextureLoc = -1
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

    fun prepare(): Surface? {
        logger.log("prepare(): cam=${width}x${height} -> out=${outWidth}x${outHeight} @ ${fps}fps, bitrate=$bitrate, devRot=$deviceOrientationDegrees, look=${activeLook.name}")
        val thread = HandlerThread("LeiWaVideoCodecGL").apply { start() }
        val handler = Handler(thread.looper)
        glThread = thread
        glHandler = handler

        val latch = CountDownLatch(1)
        val ok = AtomicBoolean(false)

        handler.post {
            val initialized = initEncoderAndGl()
            ok.set(initialized)
            if (initialized) running = true
            latch.countDown()
        }

        val completed = latch.await(4, TimeUnit.SECONDS)
        if (!completed || !ok.get()) {
            logger.error("prepare() failed (completed=$completed, ok=${ok.get()})")
            stopAndRelease()
            return null
        }
        return cameraInputSurface
    }

    fun markRecordingStarted() {
        firstFrameNs = -1L
        lastPtsNs = -1L
        recordingActive = true
        logger.log("markRecordingStarted(): recordingActive=true")
    }

    private fun initEncoderAndGl(): Boolean {
        return try {
            // 1. Explicit H.264 MediaCodec encoder with Surface input matching final upright dimensions
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, outWidth, outHeight).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = encoder.createInputSurface()
            encoder.start()
            codec = encoder
            encoderInputSurface = surface
            logger.log("MediaCodec started: ${encoder.name}")

            // 2. Dedicated MediaMuxer (pixels are already rotated upright, so orientationHint = 0)
            val m = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            logger.log("MediaMuxer created: ${outputFile.name}, out=${outWidth}x${outHeight}, orientationHint=0")

            // 3. EGL14 context bound to MediaCodec input surface
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) {
                logger.error("EGL_NO_DISPLAY")
                return false
            }
            val ver = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, ver, 0, ver, 1)) {
                logger.error("eglInitialize failed: 0x${Integer.toHexString(EGL14.eglGetError())}")
                return false
            }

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
                logger.error("eglChooseConfig failed: 0x${Integer.toHexString(EGL14.eglGetError())}")
                return false
            }

            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (eglContext == EGL14.EGL_NO_CONTEXT) {
                logger.error("eglCreateContext failed: 0x${Integer.toHexString(EGL14.eglGetError())}")
                return false
            }

            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE) {
                logger.error("eglCreateWindowSurface failed: 0x${Integer.toHexString(EGL14.eglGetError())}")
                return false
            }

            if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                logger.error("eglMakeCurrent failed: 0x${Integer.toHexString(EGL14.eglGetError())}")
                return false
            }
            logger.log("EGL initialized: v${ver[0]}.${ver[1]}, GL_RENDERER=${GLES20.glGetString(GLES20.GL_RENDERER)}, GL_VERSION=${GLES20.glGetString(GLES20.GL_VERSION)}")

            // 4. Shaders
            val vertSrc = context.assets.open("shaders/leitz_oes_vert.glsl").bufferedReader().use { it.readText() }
            val fragSrc = context.assets.open("shaders/leitz_oes_frag.glsl").bufferedReader().use { it.readText() }
            programId = createProgram(vertSrc, fragSrc)
            if (programId == 0) return false

            aPositionLoc = GLES20.glGetAttribLocation(programId, "aPosition")
            aTexCoordLoc = GLES20.glGetAttribLocation(programId, "aTexCoord")
            sTextureLoc = GLES20.glGetUniformLocation(programId, "sTexture")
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
            logger.log("Shader linked OK: programId=$programId, aPos=$aPositionLoc, aTex=$aTexCoordLoc, sTex=$sTextureLoc")

            // 5. OES external texture for Camera2 frames
            val tex = IntArray(1)
            GLES20.glGenTextures(1, tex, 0)
            oesTextureId = tex[0]
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            checkGlError("createOesTexture")

            // 6. Always bind a GL_TEXTURE_2D to unit 1 (real LUT or 1x1 dummy).
            // Strict Mali-G78 GLES spec throws GL_INVALID_OPERATION (0x502) if
            // samplerExternalOES (sTexture) and sampler2D (uLutTex) share unit 0,
            // even when the sampler2D branch is skipped at runtime.
            val lutIds = IntArray(1)
            GLES20.glGenTextures(1, lutIds, 0)
            lutTextureId = lutIds[0]
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTextureId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            val loadedLut: CubeLut? = if (!customLutUri.isNullOrBlank()) {
                CubeLutParser.parseFromUri(context, customLutUri)
            } else null
            if (loadedLut != null) {
                val atlas = loadedLut.to2DAtlasBitmap()
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, atlas, 0)
                atlas.recycle()
                loadedLutSize = loadedLut.size.toFloat()
                logger.log("Loaded .cube LUT size=${loadedLut.size} on unit 1")
            } else {
                val dummy = ByteBuffer.allocateDirect(4).apply {
                    put(byteArrayOf(0, 0, 0, 255.toByte()))
                    position(0)
                }
                GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, 1, 1, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, dummy)
                loadedLutSize = 0f
                logger.log("Bound 1x1 dummy GL_TEXTURE_2D on unit 1 (no LUT)")
            }
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            checkGlError("createLutTexture")

            // 7. Color matrix 3x3 column-major + offset
            val cm = ColorGrading.buildColorMatrix(activeLook, monochromFilter, monochromToning).array
            glColorMatrix3[0] = cm[0]; glColorMatrix3[1] = cm[5]; glColorMatrix3[2] = cm[10]
            glColorMatrix3[3] = cm[1]; glColorMatrix3[4] = cm[6]; glColorMatrix3[5] = cm[11]
            glColorMatrix3[6] = cm[2]; glColorMatrix3[7] = cm[7]; glColorMatrix3[8] = cm[12]
            glColorOffset3[0] = cm[4] / 255f
            glColorOffset3[1] = cm[9] / 255f
            glColorOffset3[2] = cm[14] / 255f

            val st = SurfaceTexture(oesTextureId).apply {
                setDefaultBufferSize(width, height)
                setOnFrameAvailableListener(this@GlMediaCodecVideoRecorder, glHandler)
            }
            inputSurfaceTexture = st
            cameraInputSurface = Surface(st)
            true
        } catch (e: Throwable) {
            logger.error("initEncoderAndGl failed", e)
            false
        }
    }

    override fun onFrameAvailable(surfaceTexture: SurfaceTexture?) {
        if (!running) return
        val st = inputSurfaceTexture ?: return
        try {
            if (EGL14.eglGetCurrentContext() != eglContext) {
                EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
            }

            st.updateTexImage()
            if (!recordingActive) return
            st.getTransformMatrix(texMatrix)
            if (renderedFrames == 0L) {
                logger.log("texMatrix=${texMatrix.joinToString(",") { "%.2f".format(it) }}")
            }

            // Drain encoder output BEFORE pushing next frame to keep pipeline flowing
            drainEncoder(endOfStream = false)

            GLES20.glViewport(0, 0, outWidth, outHeight)
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            GLES20.glUseProgram(programId)

            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
            if (sTextureLoc >= 0) GLES20.glUniform1i(sTextureLoc, 0)

            // Always keep uLutTex on unit 1 so it never shares unit 0 with samplerExternalOES sTexture
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTextureId)
            if (uLutTexLoc >= 0) GLES20.glUniform1i(uLutTexLoc, 1)
            if (loadedLutSize > 1f) {
                if (uHasLutLoc >= 0) GLES20.glUniform1f(uHasLutLoc, 1f)
                if (uLutSizeLoc >= 0) GLES20.glUniform1f(uLutSizeLoc, loadedLutSize)
            } else {
                if (uHasLutLoc >= 0) GLES20.glUniform1f(uHasLutLoc, 0f)
                if (uLutSizeLoc >= 0) GLES20.glUniform1f(uLutSizeLoc, 0f)
            }
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)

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

            if (renderedFrames == 0L) checkGlError("firstFrameDraw")

            // Strictly relative monotonic timestamp starting from 0 ns
            val nowNs = System.nanoTime()
            if (firstFrameNs < 0L) firstFrameNs = nowNs
            var ptsNs = (nowNs - firstFrameNs).coerceAtLeast(0L)
            if (lastPtsNs >= 0L && ptsNs <= lastPtsNs) ptsNs = lastPtsNs + 1_000L
            lastPtsNs = ptsNs

            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ptsNs)
            val swapped = EGL14.eglSwapBuffers(eglDisplay, eglSurface)
            if (!swapped) {
                logger.error("eglSwapBuffers failed on frame $renderedFrames: 0x${Integer.toHexString(EGL14.eglGetError())}")
            }
            renderedFrames++
            if (renderedFrames == 1L || renderedFrames % 60L == 0L) {
                logger.log("frame=$renderedFrames, ptsMs=${ptsNs / 1_000_000L}, encoded=$encodedSamples")
            }
        } catch (e: Throwable) {
            logger.error("onFrameAvailable error on frame $renderedFrames", e)
        }
    }

    private fun drainEncoder(endOfStream: Boolean) {
        val encoder = codec ?: return
        val m = muxer ?: return
        if (endOfStream) {
            logger.log("drainEncoder(EOS): signaling end of input stream")
            try { encoder.signalEndOfInputStream() } catch (e: Exception) { logger.error("signalEndOfInputStream", e) }
        }

        val timeoutUs = if (endOfStream) 10_000L else 0L
        var emptyLoops = 0
        while (true) {
            val outIdx = encoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!endOfStream || ++emptyLoops > 20) break
            } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (muxerStarted) {
                    logger.error("Format changed twice!")
                } else {
                    val newFormat = encoder.outputFormat
                    videoTrackIndex = m.addTrack(newFormat)
                    m.start()
                    muxerStarted = true
                    logger.log("Muxer started with format: $newFormat")
                }
            } else if (outIdx >= 0) {
                val outBuf = encoder.getOutputBuffer(outIdx)
                if (outBuf != null) {
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                        bufferInfo.size = 0
                    }
                    if (bufferInfo.size > 0 && muxerStarted) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        m.writeSampleData(videoTrackIndex, outBuf, bufferInfo)
                        if (firstEncodedPtsUs < 0L) firstEncodedPtsUs = bufferInfo.presentationTimeUs
                        lastEncodedPtsUs = bufferInfo.presentationTimeUs
                        encodedSamples++
                    }
                }
                encoder.releaseOutputBuffer(outIdx, false)
                if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                    logger.log("Encoder EOS reached")
                    break
                }
            } else {
                break
            }
        }
    }

    fun stopAndRelease() {
        val wasRecording = recordingActive
        recordingActive = false
        running = false
        val handler = glHandler
        val thread = glThread
        glHandler = null
        glThread = null

        val cleanup = {
            if (wasRecording) {
                try { drainEncoder(endOfStream = true) } catch (e: Exception) { logger.error("final drain error", e) }
            }
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            codec = null
            if (muxerStarted) {
                try { muxer?.stop() } catch (e: Exception) { logger.error("muxer.stop error", e) }
            }
            try { muxer?.release() } catch (_: Exception) {}
            muxer = null
            muxerStarted = false

            try { cameraInputSurface?.release() } catch (_: Exception) {}
            cameraInputSurface = null
            try { inputSurfaceTexture?.release() } catch (_: Exception) {}
            inputSurfaceTexture = null
            try { encoderInputSurface?.release() } catch (_: Exception) {}
            encoderInputSurface = null

            if (oesTextureId != 0) {
                try { GLES20.glDeleteTextures(1, intArrayOf(oesTextureId), 0) } catch (_: Exception) {}
                oesTextureId = 0
            }
            if (lutTextureId != 0) {
                try { GLES20.glDeleteTextures(1, intArrayOf(lutTextureId), 0) } catch (_: Exception) {}
                lutTextureId = 0
            }
            if (programId != 0) {
                try { GLES20.glDeleteProgram(programId) } catch (_: Exception) {}
                programId = 0
            }
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                try {
                    EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                    if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                    EGL14.eglTerminate(eglDisplay)
                } catch (_: Exception) {}
            }
            eglSurface = EGL14.EGL_NO_SURFACE
            eglContext = EGL14.EGL_NO_CONTEXT
            eglDisplay = EGL14.EGL_NO_DISPLAY

            val durMs = if (firstEncodedPtsUs >= 0L && lastEncodedPtsUs >= firstEncodedPtsUs) {
                (lastEncodedPtsUs - firstEncodedPtsUs) / 1000L
            } else 0L
            logger.log("Summary: rendered=$renderedFrames, encoded=$encodedSamples, durationMs=$durMs, fileBytes=${outputFile.length()}")
            logger.flushToDisk()
        }

        if (handler != null && thread != null && thread.isAlive) {
            val done = CountDownLatch(1)
            handler.post {
                cleanup()
                done.countDown()
            }
            done.await(4, TimeUnit.SECONDS)
            thread.quitSafely()
        } else {
            cleanup()
        }
    }

    private fun checkGlError(op: String) {
        val err = GLES20.glGetError()
        if (err != GLES20.GL_NO_ERROR) {
            logger.error("GL error at $op: 0x${Integer.toHexString(err)}")
        }
    }

    private fun compileShader(type: Int, src: String, label: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            logger.error("Shader compile failed ($label): ${GLES20.glGetShaderInfoLog(shader)}")
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private fun createProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertSrc, "vert")
        if (vs == 0) return 0
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc, "frag")
        if (fs == 0) { GLES20.glDeleteShader(vs); return 0 }
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            logger.error("Program link failed: ${GLES20.glGetProgramInfoLog(prog)}")
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }
}
