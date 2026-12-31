package com.falasyam.leiwa.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.hardware.camera2.*
import android.hardware.camera2.params.ColorSpaceTransform
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.RggbChannelVector
import android.hardware.camera2.params.SessionConfiguration
import android.location.Location
import android.location.LocationManager
import android.media.Image
import android.media.ImageReader
import android.media.MediaActionSound
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import android.view.OrientationEventListener
import android.view.Surface
import android.view.TextureView
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import com.falasyam.leiwa.camera.audio.AudioGainRecorder
import com.falasyam.leiwa.camera.audio.VideoAudioMuxer
import com.falasyam.leiwa.camera.depth.DepthBokehRenderer
import com.falasyam.leiwa.camera.depth.DepthEstimator
import com.falasyam.leiwa.camera.depth.GpuBokehRenderer
import com.falasyam.leiwa.camera.gl.GlMediaCodecVideoRecorder
import com.falasyam.leiwa.camera.gl.GlVideoFilterBridge
import com.falasyam.leiwa.camera.gl.GpuOpticsRenderer
import com.falasyam.leiwa.model.*
import com.falasyam.leiwa.util.VideoDebugLogger
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.pow

class Camera2Manager(
    private val context: Context,
    private val onStatusMessage: (String) -> Unit,
    private val onCapabilitiesReady: (List<VideoProfileOption>, String) -> Unit = { _, _ -> },
    private val onThumbnailUpdated: (Bitmap) -> Unit = {}
) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val shutterSound = MediaActionSound()

    private val subjectSegmenter by lazy {
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundConfidenceMask()
            .build()
        SubjectSegmentation.getClient(options)
    }

    private val depthEstimator by lazy {
        DepthEstimator(context)
    }

    private var cameraId: String? = null
    private var characteristics: CameraCharacteristics? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewRequestBuilder: CaptureRequest.Builder? = null
    private var jpegImageReader: ImageReader? = null
    private var rawImageReader: ImageReader? = null
    private var latestRawResult: TotalCaptureResult? = null
    private var mediaRecorder: MediaRecorder? = null
    private var glVideoFilterBridge: GlVideoFilterBridge? = null
    private var glMediaCodecRecorder: GlMediaCodecVideoRecorder? = null
    private var videoDebugLogger: VideoDebugLogger? = null
    private var audioGainRecorder: AudioGainRecorder? = null
    private var pendingVideoTempFile: File? = null
    private var pendingAudioTempFile: File? = null
    private var pendingFinalVideoFile: File? = null
    private var recordingOrientationDegrees: Int = 90
    private var activeAudioGain: Float = 1.0f
    private var isRecording = false
    private var activeVideoFile: File? = null
    private var currentTextureView: TextureView? = null
    private var currentLensFacing: CameraLensFacing = CameraLensFacing.BACK_MAIN

    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var sensorArraySize: Rect? = null
    private var supportsRaw: Boolean = false
    private var supportsManualSensor: Boolean = false
    private var previewSize: Size = Size(1920, 1080)
    private var useLogicalZoomForUltrawide: Boolean = false
    private var ultrawideZoomRatio: Float = 0.6f
    private var manualWbActive: Boolean = false
    private var cameraOpenRetryCount: Int = 0
    @Volatile private var deviceOrientationDegrees: Int = 0
    private val orientationListener = object : OrientationEventListener(context) {
        override fun onOrientationChanged(orientation: Int) {
            if (orientation == ORIENTATION_UNKNOWN) return
            deviceOrientationDegrees = ((orientation + 45) / 90 * 90) % 360
        }
    }

    private fun getCaptureOrientationDegrees(): Int {
        val sensorOrientation = characteristics?.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        return if (currentLensFacing == CameraLensFacing.FRONT) {
            (sensorOrientation - deviceOrientationDegrees + 360) % 360
        } else {
            (sensorOrientation + deviceOrientationDegrees) % 360
        }
    }

    init {
        shutterSound.load(MediaActionSound.SHUTTER_CLICK)
        shutterSound.load(MediaActionSound.START_VIDEO_RECORDING)
        shutterSound.load(MediaActionSound.STOP_VIDEO_RECORDING)
    }

    fun startBackgroundThread() {
        if (backgroundThread != null) return
        backgroundThread = HandlerThread("LeicaCameraThread").also { it.start() }
        backgroundHandler = Handler(backgroundThread!!.looper)
    }

    fun stopBackgroundThread() {
        backgroundThread?.quitSafely()
        try {
            backgroundThread?.join()
            backgroundThread = null
            backgroundHandler = null
        } catch (e: InterruptedException) {
            Log.e("Camera2Manager", "Error stopping thread", e)
        }
    }

    @SuppressLint("MissingPermission")
    fun openCamera(textureView: TextureView, facing: CameraLensFacing = currentLensFacing) {
        currentTextureView = textureView
        currentLensFacing = facing
        startBackgroundThread()
        if (orientationListener.canDetectOrientation()) {
            orientationListener.enable()
        }

        // Close any previous camera session before switching lens
        val hadOpenCamera = cameraDevice != null || captureSession != null
        captureSession?.close()
        captureSession = null
        cameraDevice?.close()
        cameraDevice = null

        cameraId = findCameraIdForFacing(facing)
        val id = cameraId ?: run {
            onStatusMessage("Kamera ${facing.label} tidak ditemukan")
            return
        }

        characteristics = cameraManager.getCameraCharacteristics(id)
        sensorArraySize = characteristics?.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
        val caps = characteristics?.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
        supportsRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
        supportsManualSensor = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)

        setupImageReaders()

        val profiles = getSupportedVideoProfiles()
        val diagnostics = getSensorDiagnostics()
        mainHandler.post { onCapabilitiesReady(profiles, diagnostics) }

        val openAction = Runnable {
            try {
                cameraManager.openCamera(id, object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        cameraOpenRetryCount = 0
                        cameraDevice = camera
                        createPreviewSession(textureView)
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        camera.close()
                        cameraDevice = null
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        camera.close()
                        cameraDevice = null
                        val isTransient = error == CameraDevice.StateCallback.ERROR_CAMERA_IN_USE ||
                            error == CameraDevice.StateCallback.ERROR_MAX_CAMERAS_IN_USE ||
                            error == CameraDevice.StateCallback.ERROR_CAMERA_DISABLED
                        if (isTransient && cameraOpenRetryCount < 1) {
                            cameraOpenRetryCount++
                            backgroundHandler?.postDelayed({
                                if (cameraDevice == null && currentTextureView === textureView) {
                                    openCamera(textureView, facing)
                                }
                            }, 400L)
                            return
                        }
                        cameraOpenRetryCount = 0
                        val reason = when (error) {
                            CameraDevice.StateCallback.ERROR_CAMERA_IN_USE -> "sedang dipakai aplikasi lain"
                            CameraDevice.StateCallback.ERROR_MAX_CAMERAS_IN_USE -> "batas kamera aktif tercapai"
                            CameraDevice.StateCallback.ERROR_CAMERA_DISABLED -> "dinonaktifkan sementara / izin privasi"
                            CameraDevice.StateCallback.ERROR_CAMERA_DEVICE -> "error perangkat kamera"
                            CameraDevice.StateCallback.ERROR_CAMERA_SERVICE -> "error layanan kamera"
                            else -> "kode $error"
                        }
                        onStatusMessage("Error kamera ($error): $reason")
                    }
                }, backgroundHandler)
            } catch (e: Exception) {
                onStatusMessage("Gagal membuka kamera: ${e.message}")
            }
        }

        if (hadOpenCamera) {
            backgroundHandler?.postDelayed(openAction, 150L) ?: openAction.run()
        } else {
            openAction.run()
        }
    }

    private data class BackCameraInfo(
        val id: String,
        val minFocal: Float,
        val hFovDeg: Float,
        val zoomLower: Float
    )

    private fun computeHorizontalFovDeg(chars: CameraCharacteristics, focal: Float): Float {
        val phys = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return 70f
        if (focal <= 0f || phys.width <= 0f) return 70f
        return Math.toDegrees(2.0 * kotlin.math.atan((phys.width / (2.0 * focal)).toDouble())).toFloat()
    }

    private fun findCameraIdForFacing(facing: CameraLensFacing): String? {
        val backCameras = mutableListOf<BackCameraInfo>()
        var frontCameraId: String? = null
        useLogicalZoomForUltrawide = false

        for (id in cameraManager.cameraIdList) {
            val chars = try {
                cameraManager.getCameraCharacteristics(id)
            } catch (_: Exception) {
                continue
            }
            val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
            if (!caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE)) continue
            if (caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MONOCHROME)) continue

            val lensFacing = chars.get(CameraCharacteristics.LENS_FACING)
            val minFocal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.minOrNull() ?: 4.0f
            val hFov = computeHorizontalFovDeg(chars, minFocal)
            val zLower = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.lower ?: 1.0f
            } else 1.0f

            if (lensFacing == CameraCharacteristics.LENS_FACING_FRONT && frontCameraId == null) {
                frontCameraId = id
            } else if (lensFacing == CameraCharacteristics.LENS_FACING_BACK) {
                backCameras.add(BackCameraInfo(id, minFocal, hFov, zLower))
            }
        }

        if (backCameras.isEmpty()) {
            for (id in cameraManager.cameraIdList) {
                val chars = try { cameraManager.getCameraCharacteristics(id) } catch (_: Exception) { continue }
                val lensFacing = chars.get(CameraCharacteristics.LENS_FACING)
                val minFocal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.minOrNull() ?: 4.0f
                val hFov = computeHorizontalFovDeg(chars, minFocal)
                val zLower = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.lower ?: 1.0f
                } else 1.0f
                if (lensFacing == CameraCharacteristics.LENS_FACING_BACK) backCameras.add(BackCameraInfo(id, minFocal, hFov, zLower))
                else if (lensFacing == CameraCharacteristics.LENS_FACING_FRONT && frontCameraId == null) frontCameraId = id
            }
        }

        // Standard main lens: prefer non-UW camera (FOV < 92 deg) with widest standard angle (~65-85 deg)
        val mainCam = backCameras
            .filter { it.hFovDeg < 92f }
            .maxByOrNull { it.hFovDeg }
            ?: backCameras.maxByOrNull { it.minFocal }

        // Distinct physical UW lens: widest FOV >= 92 deg OR clearly shorter focal length (< 0.78x main)
        val uwCam = backCameras
            .filter { it.id != mainCam?.id }
            .filter { it.hFovDeg >= 92f || (mainCam != null && it.minFocal < mainCam.minFocal * 0.78f) }
            .maxByOrNull { it.hFovDeg }

        val chosen = when (facing) {
            CameraLensFacing.FRONT -> frontCameraId ?: mainCam?.id
            CameraLensFacing.BACK_ULTRAWIDE -> {
                if (uwCam != null) {
                    onStatusMessage("Lensa UW: ID ${uwCam.id} (${"%.1f".format(uwCam.minFocal)}mm, ${uwCam.hFovDeg.toInt()}°)")
                    uwCam.id
                } else if (mainCam != null && mainCam.zoomLower < 0.9f) {
                    useLogicalZoomForUltrawide = true
                    ultrawideZoomRatio = mainCam.zoomLower
                    onStatusMessage("Lensa UW (Logical): ${"%.2f".format(mainCam.zoomLower)}x")
                    mainCam.id
                } else {
                    onStatusMessage("Lensa UW tidak terdeteksi, memakai Main")
                    mainCam?.id
                }
            }
            CameraLensFacing.BACK_MAIN -> {
                if (mainCam != null) {
                    onStatusMessage("Lensa Main: ID ${mainCam.id} (${"%.1f".format(mainCam.minFocal)}mm, ${mainCam.hFovDeg.toInt()}°)")
                }
                mainCam?.id
            }
        }
        return chosen
    }

    private fun chooseOptimalPreviewSize(textureView: TextureView): Size {
        val map = characteristics?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?: return Size(1920, 1080)
        val sizes = map.getOutputSizes(SurfaceTexture::class.java)?.toList()
            ?: return Size(1920, 1080)
        val targetRatio = 4f / 3f
        val candidates = sizes.filter { it.width in 640..1920 && it.height in 480..1440 }
        return candidates
            .minByOrNull { kotlin.math.abs((it.width.toFloat() / it.height.toFloat()) - targetRatio) * 1000f - it.width.toFloat() * 0.01f }
            ?: sizes.firstOrNull { it.width <= 1920 }
            ?: Size(1920, 1080)
    }

    fun configurePreviewTransform(textureView: TextureView, viewWidth: Int, viewHeight: Int) {
        if (viewWidth <= 0 || viewHeight <= 0) return
        val bufW = previewSize.width.toFloat()
        val bufH = previewSize.height.toFloat()
        val sensorOrientation = characteristics?.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        val swapped = (sensorOrientation == 90 || sensorOrientation == 270)
        val rotatedW = if (swapped) bufH else bufW
        val rotatedH = if (swapped) bufW else bufH

        val viewRatio = viewWidth.toFloat() / viewHeight.toFloat()
        val bufferRatio = rotatedW / rotatedH
        val (scaleX, scaleY) = if (bufferRatio > viewRatio) {
            (bufferRatio / viewRatio) to 1f
        } else {
            1f to (viewRatio / bufferRatio)
        }

        val matrix = Matrix()
        matrix.setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
        mainHandler.post { textureView.setTransform(matrix) }
    }

    private fun setupImageReaders() {
        jpegImageReader?.close()
        jpegImageReader = null
        rawImageReader?.close()
        rawImageReader = null

        val map = characteristics?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return
        val jpegSize = map.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.width * it.height }
            ?: Size(4000, 3000)
        jpegImageReader = ImageReader.newInstance(jpegSize.width, jpegSize.height, ImageFormat.JPEG, 4)

        if (supportsRaw) {
            val rawSize = map.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { it.width * it.height }
            if (rawSize != null) {
                rawImageReader = ImageReader.newInstance(rawSize.width, rawSize.height, ImageFormat.RAW_SENSOR, 2)
            }
        }
    }

    private fun createPreviewSession(textureView: TextureView) {
        val camera = cameraDevice ?: return
        val texture = textureView.surfaceTexture ?: return
        previewSize = chooseOptimalPreviewSize(textureView)
        texture.setDefaultBufferSize(previewSize.width, previewSize.height)
        configurePreviewTransform(textureView, textureView.width, textureView.height)
        val previewSurface = Surface(texture)

        val surfaces = mutableListOf(previewSurface)
        jpegImageReader?.surface?.let { surfaces.add(it) }
        rawImageReader?.surface?.let { surfaces.add(it) }

        previewRequestBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(previewSurface)
            set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val targetZoom = if (currentLensFacing == CameraLensFacing.BACK_ULTRAWIDE && useLogicalZoomForUltrawide) {
                    ultrawideZoomRatio
                } else {
                    1.0f
                }
                val zRange = characteristics?.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
                if (zRange != null) {
                    set(CaptureRequest.CONTROL_ZOOM_RATIO, targetZoom.coerceIn(zRange.lower, zRange.upper))
                }
            }
        }

        configureSession(camera, surfaces, object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                captureSession = session
                updatePreview()
            }

            override fun onConfigureFailed(session: CameraCaptureSession) {
                onStatusMessage("Gagal konfigurasi sesi kamera")
            }
        })
    }

    private fun configureSession(
        camera: CameraDevice,
        surfaces: List<Surface>,
        callback: CameraCaptureSession.StateCallback
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val configs = surfaces.map { OutputConfiguration(it) }
            val sessionConfig = SessionConfiguration(
                SessionConfiguration.SESSION_REGULAR,
                configs,
                context.mainExecutor,
                callback
            )
            camera.createCaptureSession(sessionConfig)
        } else {
            @Suppress("DEPRECATION")
            camera.createCaptureSession(surfaces, callback, backgroundHandler)
        }
    }

    private fun kelvinToRggb(kelvin: Int): RggbChannelVector {
        // Normalized around neutral daylight (~5200K) with green ALWAYS fixed at 1.0f
        // to prevent green cast on Pixel Tensor & HAL3 sensors.
        val k = kelvin.coerceIn(2500, 9000).toFloat()
        val delta = (k - 5200f) / 3800f // ~ -0.71 (warm) to +1.0 (cool)
        val rGain = (1.0f + delta * 0.55f).coerceIn(0.65f, 1.85f)
        val bGain = (1.0f - delta * 0.55f).coerceIn(0.65f, 1.85f)
        return RggbChannelVector(rGain, 1.0f, 1.0f, bGain)
    }

    fun setManualWbActive(active: Boolean) {
        manualWbActive = active
    }

    fun applyManualParameters(
        isManual: Boolean,
        iso: Int,
        shutterDenominator: Int,
        ev: Int,
        focusDistance: Float,
        whiteBalanceKelvin: Int,
        zoomRatio: Float,
        flashEnabled: Boolean,
        meteringMode: MeteringMode = MeteringMode.MATRIX,
        longExposureSeconds: Float = 0f
    ) {
        val builder = previewRequestBuilder ?: return
        // Metering Mode Region helper
        sensorArraySize?.let { rect ->
            val regionSize = when (meteringMode) {
                MeteringMode.SPOT -> (minOf(rect.width(), rect.height()) * 0.08f).toInt()
                MeteringMode.CENTER_WEIGHTED -> (minOf(rect.width(), rect.height()) * 0.35f).toInt()
                MeteringMode.MATRIX -> 0
            }
            if (regionSize > 0) {
                val cx = rect.width() / 2
                val cy = rect.height() / 2
                val mRect = MeteringRectangle(cx - regionSize, cy - regionSize, regionSize * 2, regionSize * 2, MeteringRectangle.METERING_WEIGHT_MAX)
                builder.set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(mRect))
            }
        }
        val chars = characteristics
        if (isManual && supportsManualSensor) {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
            val isoRange = chars?.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            val safeIso = if (isoRange != null) iso.coerceIn(isoRange.lower, isoRange.upper) else iso.coerceIn(50, 3200)
            builder.set(CaptureRequest.SENSOR_SENSITIVITY, safeIso)

            val rawExpNanos = if (longExposureSeconds > 0f) {
                (longExposureSeconds * 1_000_000_000L).toLong()
            } else if (longExposureSeconds < 0f) {
                100_000_000L // Cap live preview at 1/10s to prevent viewfinder freeze
            } else {
                1_000_000_000L / max(1, shutterDenominator)
            }
            val expRange = chars?.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            val previewCap = 100_000_000L // 1/10s max for smooth live preview
            val safeExp = rawExpNanos
                .coerceAtMost(previewCap)
                .let { if (expRange != null) it.coerceIn(expRange.lower, expRange.upper) else it.coerceAtLeast(100_000L) }
            builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, safeExp)

            val minFocusDist = chars?.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
            if (minFocusDist > 0f) {
                builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
                builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, focusDistance.coerceIn(0f, minFocusDist))
            } else {
                builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            }

            if (manualWbActive) {
                builder.set(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_OFF)
                val deviceCcm = latestRawResult?.get(CaptureResult.COLOR_CORRECTION_TRANSFORM)
                if (deviceCcm != null) {
                    builder.set(CaptureRequest.COLOR_CORRECTION_MODE, CameraMetadata.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
                    builder.set(CaptureRequest.COLOR_CORRECTION_TRANSFORM, deviceCcm)
                }
                builder.set(CaptureRequest.COLOR_CORRECTION_GAINS, kelvinToRggb(whiteBalanceKelvin))
            } else {
                builder.set(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_AUTO)
                builder.set(CaptureRequest.COLOR_CORRECTION_MODE, CameraMetadata.COLOR_CORRECTION_MODE_FAST)
            }
        } else {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
            val evRange = chars?.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
            val safeEv = if (evRange != null) ev.coerceIn(evRange.lower, evRange.upper) else ev
            builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, safeEv)
            builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            builder.set(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_AUTO)
        }

        builder.set(
            CaptureRequest.FLASH_MODE,
            if (flashEnabled) CameraMetadata.FLASH_MODE_TORCH else CameraMetadata.FLASH_MODE_OFF
        )

        val effectiveZoom = if (currentLensFacing == CameraLensFacing.BACK_ULTRAWIDE && useLogicalZoomForUltrawide) {
            ultrawideZoomRatio
        } else {
            zoomRatio
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val zRange = chars?.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            if (zRange != null) {
                builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, effectiveZoom.coerceIn(zRange.lower, zRange.upper))
            }
        } else {
            sensorArraySize?.let { rect ->
                val clampedZoom = effectiveZoom.coerceIn(1.0f, 5.0f)
                val cropW = (rect.width() / clampedZoom).toInt()
                val cropH = (rect.height() / clampedZoom).toInt()
                val left = (rect.width() - cropW) / 2
                val top = (rect.height() - cropH) / 2
                builder.set(CaptureRequest.SCALER_CROP_REGION, Rect(left, top, left + cropW, top + cropH))
            }
        }

        updatePreview()
    }

    fun tapToFocus(nx: Float, ny: Float, lockAe: Boolean, meteringMode: MeteringMode = MeteringMode.MATRIX) {
        val builder = previewRequestBuilder ?: return
        val session = captureSession ?: return
        val rect = sensorArraySize ?: return

        val x = (nx.coerceIn(0f, 1f) * rect.width()).toInt()
        val y = (ny.coerceIn(0f, 1f) * rect.height()).toInt()
        val afHalf = (minOf(rect.width(), rect.height()) * 0.08f).toInt()
        val aeHalf = when (meteringMode) {
            MeteringMode.SPOT -> (minOf(rect.width(), rect.height()) * 0.05f).toInt()
            MeteringMode.CENTER_WEIGHTED -> (minOf(rect.width(), rect.height()) * 0.16f).toInt()
            MeteringMode.MATRIX -> (minOf(rect.width(), rect.height()) * 0.12f).toInt()
        }
        val afRect = MeteringRectangle(
            (x - afHalf).coerceAtLeast(0),
            (y - afHalf).coerceAtLeast(0),
            afHalf * 2,
            afHalf * 2,
            MeteringRectangle.METERING_WEIGHT_MAX
        )
        val aeRect = MeteringRectangle(
            (x - aeHalf).coerceAtLeast(0),
            (y - aeHalf).coerceAtLeast(0),
            aeHalf * 2,
            aeHalf * 2,
            MeteringRectangle.METERING_WEIGHT_MAX
        )

        builder.set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(afRect))
        builder.set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(aeRect))
        builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_AUTO)
        builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
        builder.set(CaptureRequest.CONTROL_AE_LOCK, lockAe)

        try {
            session.capture(builder.build(), null, backgroundHandler)
            builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_IDLE)
            updatePreview()
        } catch (e: Exception) {
            Log.e("Camera2Manager", "Tap-to-focus error", e)
        }
    }

    @SuppressLint("MissingPermission")
    private fun getLastKnownLocationSafe(): Location? {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        } catch (_: Exception) {
            null
        }
    }


    /**
     * Queries real device Camera2 hardware capabilities for supported video resolutions & FPS.
     */
    fun getSupportedVideoProfiles(): List<VideoProfileOption> {
        val chars = characteristics ?: return defaultVideoProfiles()
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return defaultVideoProfiles()
        val sizes = map.getOutputSizes(MediaRecorder::class.java)?.toList() ?: emptyList()
        val fpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.toList() ?: emptyList()
        val maxFps = fpsRanges.maxOfOrNull { it.upper } ?: 30

        val candidateFps = buildList {
            add(24)
            add(30)
            if (maxFps >= 60) add(60)
            if (maxFps >= 120) add(120)
        }.filter { it <= maxFps }

        val standardResolutions = listOf(
            Triple(3840, 2160, "4K UHD"),
            Triple(2560, 1440, "2K QHD"),
            Triple(1920, 1080, "1080p FHD"),
            Triple(1280, 720, "720p HD")
        )

        val profiles = mutableListOf<VideoProfileOption>()
        for ((w, h, tag) in standardResolutions) {
            val supported = sizes.any { it.width == w && it.height == h }
            if (supported) {
                for (fps in candidateFps) {
                    val baseBitrate = when {
                        w >= 3840 -> 38_000_000
                        w >= 2560 -> 24_000_000
                        w >= 1920 -> 14_000_000
                        else -> 8_000_000
                    }
                    val bitrate = (baseBitrate * (fps / 30.0)).toInt().coerceIn(6_000_000, 80_000_000)
                    profiles.add(VideoProfileOption(w, h, fps, bitrate, "$tag • ${fps}fps"))
                }
            }
        }
        return if (profiles.isNotEmpty()) profiles else defaultVideoProfiles()
    }

    private fun defaultVideoProfiles(): List<VideoProfileOption> = listOf(
        VideoProfileOption(1920, 1080, 24, 12_000_000, "1080p FHD • 24fps"),
        VideoProfileOption(1920, 1080, 30, 14_000_000, "1080p FHD • 30fps"),
        VideoProfileOption(1280, 720, 30, 8_000_000, "720p HD • 30fps")
    )

    fun getSensorDiagnostics(): String {
        val id = cameraId ?: return "Kamera belum dibuka"
        val chars = characteristics ?: return "Karakteristik tidak tersedia"
        val isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val minFocus = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE)
        val lensIds = cameraManager.cameraIdList.joinToString(", ")
        val hwLevel = when (chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
            else -> "LEGACY"
        }
        val profilesCount = getSupportedVideoProfiles().size
        val depthStatus = if (depthEstimator.isAvailable) "MiDaS Small TFLite (Aktif)" else "ML Kit + Guided Filter"
        val zoomRangeStr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val zr = chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            if (zr != null) "${"%.2f".format(zr.lower)}x - ${"%.1f".format(zr.upper)}x" else "1.0x"
        } else {
            "Legacy crop"
        }
        val lensDetails = cameraManager.cameraIdList.joinToString("; ") { cid ->
            try {
                val c = cameraManager.getCameraCharacteristics(cid)
                val f = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.minOrNull()
                val dir = if (c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT) "F" else "B"
                "$cid($dir:${f?.let { "%.2f".format(it) } ?: "?"}mm)"
            } catch (_: Exception) { cid }
        }
        return buildString {
            appendLine("Camera ID Aktif: $id (${currentLensFacing.label})")
            appendLine("Semua Lensa: $lensDetails")
            appendLine("Hardware Level: $hwLevel • Manual Sensor: ${if (supportsManualSensor) "Ya" else "Tidak"}")
            appendLine("Dukungan RAW DNG: ${if (supportsRaw) "Ya" else "Tidak"}")
            appendLine("Rentang ISO: ${isoRange?.lower ?: "?"} - ${isoRange?.upper ?: "?"}")
            appendLine("Zoom Ratio Range: $zoomRangeStr (UW logical: ${if (useLogicalZoomForUltrawide) "Ya" else "Tidak"})")
            appendLine("Preview Buffer: ${previewSize.width}x${previewSize.height}")
            appendLine("Min Focus Dist: ${minFocus ?: 0f} dioptri")
            appendLine("Profil Video Terdeteksi: $profilesCount opsi")
            appendLine("Engine Depth Bokeh: $depthStatus")
        }
    }

    @Volatile private var glPreviewSurfaceTexture: SurfaceTexture? = null

    fun setGlSurfaceTexture(surfaceTexture: SurfaceTexture) {
        glPreviewSurfaceTexture = surfaceTexture
    }

    fun getActivePreviewSurface(fallbackTextureView: TextureView?): Surface? {
        glPreviewSurfaceTexture?.let {
            it.setDefaultBufferSize(1920, 1080)
            return Surface(it)
        }
        return fallbackTextureView?.surfaceTexture?.let {
            it.setDefaultBufferSize(1920, 1080)
            Surface(it)
        }
    }

    @Volatile private var aeAfLocked: Boolean = false

    fun lockAeAfAtPoint(normX: Float, normY: Float) {
        val builder = previewRequestBuilder ?: return
        val session = captureSession ?: return
        val arraySize = sensorArraySize ?: return
        try {
            val cx = (normX.coerceIn(0f, 1f) * arraySize.width()).toInt()
            val cy = (normY.coerceIn(0f, 1f) * arraySize.height()).toInt()
            val half = (minOf(arraySize.width(), arraySize.height()) * 0.08f).toInt().coerceAtLeast(40)
            val rect = MeteringRectangle(
                (cx - half).coerceAtLeast(0),
                (cy - half).coerceAtLeast(0),
                (half * 2).coerceAtMost(arraySize.width()),
                (half * 2).coerceAtMost(arraySize.height()),
                MeteringRectangle.METERING_WEIGHT_MAX
            )
            builder.set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(rect))
            builder.set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(rect))
            builder.set(CaptureRequest.CONTROL_AE_LOCK, true)
            builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_AUTO)
            builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
            aeAfLocked = true
            session.setRepeatingRequest(builder.build(), null, backgroundHandler)
        } catch (_: Exception) {}
    }

    fun supportsHighSpeedSlowMotion(): Boolean {
        val chars = characteristics ?: return false
        val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: return false
        return caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO)
    }

    fun setAeAfLock(locked: Boolean) {
        aeAfLocked = locked
        val builder = previewRequestBuilder ?: return
        val session = captureSession ?: return
        try {
            builder.set(CaptureRequest.CONTROL_AE_LOCK, locked)
            if (locked) {
                builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_AUTO)
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
            } else {
                builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_CANCEL)
            }
            session.setRepeatingRequest(builder.build(), null, backgroundHandler)
        } catch (_: Exception) {}
    }

    private fun updatePreview() {
        val session = captureSession ?: return
        val builder = previewRequestBuilder ?: return
        try {
            session.setRepeatingRequest(builder.build(), null, backgroundHandler)
        } catch (e: Exception) {
            Log.e("Camera2Manager", "Preview update error", e)
        }
    }

    // ---- VIDEO RECORDING (4K / 1080p 24fps + 180° shutter + EIS/OIS) ----
    @SuppressLint("MissingPermission")
    fun startVideoRecording(
        resolution: VideoResolution,
        eisEnabled: Boolean,
        useExternalMic: Boolean,
        audioGain: Float = 1.0f,
        videoWidth: Int = 3840,
        videoHeight: Int = 2160,
        videoFps: Int = 30,
        videoBitrate: Int = 38_000_000,
        videoSlowShutter: VideoSlowShutter = VideoSlowShutter.AUTO,
        slowMotionEnabled: Boolean = false,
        activeLook: LeitzLookProfile = LeitzLookProfile.AUTHENTIC,
        activeLens: LensSimulation = LensSimulation.SUMMICRON_35,
        lookIntensity: Float = 1.0f,
        monochromFilter: MonochromOpticalFilter = MonochromOpticalFilter.ORANGE,
        monochromToning: MonochromToning = MonochromToning.NEUTRAL,
        blackMistFilter: BlackMistFilter = BlackMistFilter.OFF,
        customLutUri: String? = null,
        enableVignette: Boolean = true,
        enableGrain: Boolean = true,
        enableToneCurve: Boolean = true,
        enableHalation: Boolean = false,
        enableSwirlyBokeh: Boolean = false,
        enableCinematic: Boolean = false,
        starFilter: StarFilter = StarFilter.OFF,
        takumarFlare: TakumarFlare = TakumarFlare.OFF,
        shutterSoundEnabled: Boolean,
        onStarted: () -> Unit,
        onError: (String) -> Unit
    ) {
        val camera = cameraDevice ?: return onError("Kamera belum siap")
        val tv = currentTextureView ?: return onError("Viewfinder belum siap")
        val texture = tv.surfaceTexture ?: return onError("Surface tidak tersedia")

        try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "LeicaCam").apply { mkdirs() }
            val finalVideoFile = File(outDir, "LEITZ_CINE_${timestamp}.mp4")
            activeAudioGain = audioGain
            recordingOrientationDegrees = getCaptureOrientationDegrees()

            val logger = VideoDebugLogger(context)
            videoDebugLogger = logger

            val supportedFpsRanges = characteristics
                ?.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                ?.toList()
                ?: emptyList()
            val maxNormalFps = supportedFpsRanges.maxOfOrNull { it.upper } ?: videoFps
            val targetFps = if (slowMotionEnabled) {
                maxNormalFps.coerceAtLeast(videoFps).coerceAtMost(60)
            } else {
                videoFps.coerceAtMost(maxNormalFps)
            }

            // Fix #2: Keep TextureView transform synced with video buffer aspect ratio
            previewSize = Size(videoWidth, videoHeight)
            texture.setDefaultBufferSize(videoWidth, videoHeight)
            configurePreviewTransform(tv, tv.width, tv.height)
            val previewSurface = Surface(texture)

            // Primary path (Grafika-style): explicit MediaCodec + MediaMuxer + EGL14 with
            // strictly relative timestamps starting at 0 + full GLSL filter bake-in.
            val videoTempFile = File(outDir, "TMP_VID_${timestamp}.mp4")
            val audioTempFile = File(outDir, "TMP_AUD_${timestamp}.m4a")
            val codecRecorder = GlMediaCodecVideoRecorder(
                context = context,
                outputFile = videoTempFile,
                width = videoWidth,
                height = videoHeight,
                fps = targetFps,
                bitrate = videoBitrate,
                orientationHint = 0,
                deviceOrientationDegrees = deviceOrientationDegrees,
                activeLook = activeLook,
                activeLens = activeLens,
                lookIntensity = lookIntensity,
                monochromFilter = monochromFilter,
                monochromToning = monochromToning,
                blackMistFilter = blackMistFilter,
                customLutUri = customLutUri,
                enableVignette = enableVignette,
                enableGrain = enableGrain,
                enableToneCurve = enableToneCurve,
                enableHalation = enableHalation,
                enableSwirlyBokeh = false, // Avoid warping full-frame video; swirly bokeh is for portrait stills
                enableCinematic = enableCinematic,
                starFilter = starFilter,
                takumarFlare = takumarFlare,
                logger = logger
            )
            val codecSurface = codecRecorder.prepare()
            val recorderSurface: Surface
            if (codecSurface != null) {
                logger.log("Using GlMediaCodecVideoRecorder primary path")
                recordingOrientationDegrees = 0 // Pixels are already baked upright by GL
                glMediaCodecRecorder = codecRecorder
                mediaRecorder = null
                glVideoFilterBridge = null
                pendingVideoTempFile = videoTempFile
                pendingAudioTempFile = audioTempFile
                pendingFinalVideoFile = finalVideoFile
                activeVideoFile = finalVideoFile
                audioGainRecorder = AudioGainRecorder(
                    outputFile = audioTempFile,
                    useExternalMic = useExternalMic,
                    gainFactor = audioGain
                )
                recorderSurface = codecSurface
            } else {
                // Safe native fallback: direct Camera2 -> MediaRecorder.surface (no EGL bridge)
                logger.error("GlMediaCodecVideoRecorder unavailable, falling back to direct MediaRecorder")
                glMediaCodecRecorder = null
                glVideoFilterBridge = null
                val useGainMux = kotlin.math.abs(audioGain - 1.0f) > 0.05f
                val videoTargetFile = if (useGainMux) {
                    videoTempFile.also { pendingVideoTempFile = it }
                } else {
                    pendingVideoTempFile = null
                    finalVideoFile
                }
                pendingAudioTempFile = if (useGainMux) audioTempFile else null
                pendingFinalVideoFile = finalVideoFile
                activeVideoFile = finalVideoFile

                mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    MediaRecorder(context)
                } else {
                    @Suppress("DEPRECATION")
                    MediaRecorder()
                }.apply {
                    if (!useGainMux) {
                        setAudioSource(if (useExternalMic) MediaRecorder.AudioSource.CAMCORDER else MediaRecorder.AudioSource.MIC)
                    }
                    setVideoSource(MediaRecorder.VideoSource.SURFACE)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setOutputFile(videoTargetFile.absolutePath)
                    setVideoEncodingBitRate(videoBitrate)
                    setVideoFrameRate(targetFps)
                    setVideoSize(videoWidth, videoHeight)
                    setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                    if (!useGainMux) {
                        setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                        setAudioSamplingRate(48000)
                        setAudioEncodingBitRate(192000)
                    }
                    setOrientationHint(recordingOrientationDegrees)
                    prepare()
                }
                audioGainRecorder = if (useGainMux) {
                    AudioGainRecorder(
                        outputFile = audioTempFile,
                        useExternalMic = useExternalMic,
                        gainFactor = audioGain
                    )
                } else null
                recorderSurface = mediaRecorder!!.surface
            }

            val bestFpsRange = supportedFpsRanges.firstOrNull { it.lower == targetFps && it.upper == targetFps }
                ?: supportedFpsRanges.firstOrNull { it.upper == targetFps }
                ?: supportedFpsRanges.minByOrNull { kotlin.math.abs(it.upper - targetFps) }

            previewRequestBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                addTarget(previewSurface)
                addTarget(recorderSurface)
                set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val targetZoom = if (currentLensFacing == CameraLensFacing.BACK_ULTRAWIDE && useLogicalZoomForUltrawide) {
                        ultrawideZoomRatio
                    } else {
                        1.0f
                    }
                    val zRange = characteristics?.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
                    if (zRange != null) {
                        set(CaptureRequest.CONTROL_ZOOM_RATIO, targetZoom.coerceIn(zRange.lower, zRange.upper))
                    }
                }
                set(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    if (eisEnabled) CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON
                    else CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                )
                if (videoSlowShutter != VideoSlowShutter.AUTO && supportsManualSensor) {
                    val expRange = characteristics?.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                    val safeExp = if (expRange != null) {
                        videoSlowShutter.exposureNanos.coerceIn(expRange.lower, expRange.upper)
                    } else {
                        videoSlowShutter.exposureNanos
                    }
                    set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
                    set(CaptureRequest.SENSOR_EXPOSURE_TIME, safeExp)
                } else {
                    set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
                }
                bestFpsRange?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
            }

            configureSession(camera, listOf(previewSurface, recorderSurface), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    captureSession = session
                    glMediaCodecRecorder?.markRecordingStarted()
                    mediaRecorder?.start()
                    glVideoFilterBridge?.markRecordingStarted()
                    audioGainRecorder?.start()
                    isRecording = true
                    updatePreview()
                    videoDebugLogger?.log("CameraCaptureSession configured & recording started")
                    if (shutterSoundEnabled) shutterSound.play(MediaActionSound.START_VIDEO_RECORDING)
                    mainHandler.post { onStarted() }
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                    videoDebugLogger?.error("CameraCaptureSession.onConfigureFailed")
                    videoDebugLogger?.flushToDisk()
                    videoDebugLogger = null
                    glMediaCodecRecorder?.stopAndRelease()
                    glMediaCodecRecorder = null
                    glVideoFilterBridge?.release()
                    glVideoFilterBridge = null
                    try { mediaRecorder?.release() } catch (_: Exception) {}
                    mediaRecorder = null
                    audioGainRecorder = null
                    mainHandler.post { onError("Gagal memulai sesi rekam ${resolution.label}") }
                }
            })
        } catch (e: Exception) {
            videoDebugLogger?.error("startVideoRecording exception", e)
            videoDebugLogger?.flushToDisk()
            videoDebugLogger = null
            glMediaCodecRecorder?.stopAndRelease()
            glMediaCodecRecorder = null
            glVideoFilterBridge?.release()
            glVideoFilterBridge = null
            try { mediaRecorder?.release() } catch (_: Exception) {}
            mediaRecorder = null
            audioGainRecorder = null
            onError("Error rekam video: ${e.message}")
        }
    }

    fun getLiveAudioLevel(): Float {
        return try {
            val gainRec = audioGainRecorder
            if (isRecording && gainRec != null) {
                gainRec.currentLevel
            } else if (isRecording && mediaRecorder != null) {
                (mediaRecorder!!.maxAmplitude / 32767f).coerceIn(0f, 1f)
            } else 0f
        } catch (_: Exception) {
            0f
        }
    }

    fun stopVideoRecording(shutterSoundEnabled: Boolean, onSaved: (String) -> Unit) {
        if (!isRecording) return
        val tempVid = pendingVideoTempFile
        val tempAud = pendingAudioTempFile
        val finalVid = pendingFinalVideoFile ?: activeVideoFile
        pendingVideoTempFile = null
        pendingAudioTempFile = null
        pendingFinalVideoFile = null
        val muxOrientation = recordingOrientationDegrees
        val activeLogger = videoDebugLogger
        videoDebugLogger = null
        try {
            activeLogger?.log("stopVideoRecording() called")
            glMediaCodecRecorder?.stopAndRelease()
            glMediaCodecRecorder = null
            glVideoFilterBridge?.release()
            glVideoFilterBridge = null
            try {
                mediaRecorder?.stop()
            } catch (stopErr: Exception) {
                Log.w("Camera2Manager", "MediaRecorder stop warning", stopErr)
            }
            try { mediaRecorder?.reset() } catch (_: Exception) {}
            try { mediaRecorder?.release() } catch (_: Exception) {}
            mediaRecorder = null
            audioGainRecorder?.stop()
            audioGainRecorder = null
            if (shutterSoundEnabled) shutterSound.play(MediaActionSound.STOP_VIDEO_RECORDING)

            if (finalVid != null) {
                Thread {
                    val fileToExport = if (tempVid != null && tempAud != null && tempVid.exists() && tempAud.exists()) {
                        val muxed = VideoAudioMuxer.muxVideoAndAudio(tempVid, tempAud, finalVid, muxOrientation)
                        activeLogger?.log("Final A/V mux result=$muxed, vidBytes=${tempVid.length()}, audBytes=${tempAud.length()}, outBytes=${finalVid.length()}")
                        if (muxed) {
                            tempVid.delete()
                            tempAud.delete()
                            finalVid
                        } else {
                            tempAud.delete()
                            tempVid
                        }
                    } else {
                        tempVid?.takeIf { it.exists() } ?: finalVid
                    }
                    activeLogger?.flushToDisk()
                    if (fileToExport.exists() && fileToExport.length() > 0L) {
                        val savedName = exportVideoToMediaStore(fileToExport)
                        mainHandler.post { onSaved("Video tersimpan: $savedName") }
                    } else {
                        mainHandler.post { onSaved("Video terlalu pendek, gagal disimpan") }
                    }
                }.start()
            }
        } catch (e: Exception) {
            activeLogger?.error("stopVideoRecording exception", e)
            activeLogger?.flushToDisk()
            onSaved("Gagal menyimpan video: ${e.message}")
        } finally {
            isRecording = false
            currentTextureView?.let { createPreviewSession(it) }
        }
    }

    private fun exportVideoToMediaStore(file: File): String {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/LeicaCam")
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            try {
                val retriever = android.media.MediaMetadataRetriever()
                retriever.setDataSource(file.absolutePath)
                retriever.getFrameAtTime(0)?.let { frame ->
                    val thumb = Bitmap.createScaledBitmap(frame, 128, 128, true)
                    mainHandler.post { onThumbnailUpdated(thumb) }
                }
                retriever.release()
            } catch (_: Exception) {}
            context.contentResolver.openOutputStream(uri)?.use { out ->
                file.inputStream().buffered(64 * 1024).use { input -> input.copyTo(out, 64 * 1024) }
            }
            file.delete()
        }
        return file.name
    }

    // ---- PHOTO CAPTURE + BKT + AI SUBJECT BOKEH + WATERMARK + GPS EXIF ----
    fun capturePhoto(
        look: LeitzLookProfile,
        lens: LensSimulation,
        format: CaptureFormat,
        isManual: Boolean,
        iso: Int,
        shutterDenominator: Int,
        focusDistance: Float,
        whiteBalanceKelvin: Int,
        bracketingEnabled: Boolean,
        applyPortraitBokeh: Boolean,
        portraitAperture: Float,
        isNightMode: Boolean,
        nightStackMode: NightStackMode = NightStackMode.MFNR,
        classicVignette: Boolean,
        filmGrainEnabled: Boolean,
        customLutUri: String? = null,
        aspectRatio: AspectRatioOption = AspectRatioOption.RATIO_3_2,
        meteringMode: MeteringMode = MeteringMode.MATRIX,
        longExposureSeconds: Float = 0f,
        watermarkEnabled: Boolean,
        watermarkStyle: WatermarkStyle,
        watermarkSignature: String,
        watermarkFrameColor: WatermarkFrameColor = WatermarkFrameColor.WHITE,
        watermarkPosition: WatermarkPosition = WatermarkPosition.BOTTOM,
        watermarkFontStyle: WatermarkFontStyle = WatermarkFontStyle.CLASSIC_SERIF,
        watermarkBadgeText: String = "",
        watermarkShowDate: Boolean = false,
        watermarkShowGps: Boolean = false,
        toneCurveEnabled: Boolean = true,
        vintageHalationEnabled: Boolean = false,
        vintageSwirlyBokehEnabled: Boolean = false,
        lensDistortionCorrection: Boolean = true,
        monochromFilter: MonochromOpticalFilter = MonochromOpticalFilter.ORANGE,
        monochromToning: MonochromToning = MonochromToning.NEUTRAL,
        blackMistFilter: BlackMistFilter = BlackMistFilter.OFF,
        starFilter: StarFilter = StarFilter.OFF,
        takumarFlare: TakumarFlare = TakumarFlare.OFF,
        leicaBokehSignature: LeicaBokehSignature = LeicaBokehSignature.PORTRAIT_75MM,
        lookIntensity: Float = 1.0f,
        styleTone: Float = 0f,
        styleTonality: Float = 0f,
        styleTexture: Float = 0f,
        autoStraightenEnabled: Boolean = false,
        perspectiveControlEnabled: Boolean = false,
        horizonAngleDegrees: Float = 0f,
        pitchAngleDegrees: Float = 0f,
        shutterSoundEnabled: Boolean,
        geotaggingEnabled: Boolean,
        onSaved: (String) -> Unit
    ) {
        val camera = cameraDevice ?: return
        val session = captureSession ?: return
        val jpegReader = jpegImageReader ?: return

        if (shutterSoundEnabled) {
            shutterSound.play(MediaActionSound.SHUTTER_CLICK)
        }

        val location = if (geotaggingEnabled) getLastKnownLocation() else null
        val sharedTimestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val nightStackFrames = if (isNightMode && !bracketingEnabled) nightStackMode.frames else 1
        val nightBuffers = if (nightStackFrames > 1) mutableListOf<ByteArray>() else null

        jpegReader.setOnImageAvailableListener({ reader ->
            val image = reader.acquireNextImage() ?: return@setOnImageAvailableListener
            val buffer = image.planes[0].buffer
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            image.close()

            val finalBytes: ByteArray
            val stackedOverride: Bitmap?
            if (nightBuffers != null) {
                nightBuffers.add(bytes)
                if (nightBuffers.size < nightStackFrames) return@setOnImageAvailableListener
                stackedOverride = if (nightStackMode == NightStackMode.MFNR) {
                    averageNightFrames(nightBuffers)
                } else {
                    lightenNightFrames(nightBuffers)
                }
                finalBytes = nightBuffers.first()
            } else {
                stackedOverride = null
                finalBytes = bytes
            }

            processAndSaveJpeg(
                bytes = finalBytes,
                stackedBitmap = stackedOverride,
                look = look,
                lens = lens,
                iso = iso,
                shutterDenominator = shutterDenominator,
                applyBokeh = applyPortraitBokeh,
                aperture = portraitAperture,
                classicVignette = classicVignette,
                filmGrainEnabled = filmGrainEnabled,
                customLutUri = customLutUri,
                aspectRatio = aspectRatio,
                meteringMode = meteringMode,
                longExposureSeconds = longExposureSeconds,
                watermarkEnabled = watermarkEnabled,
                watermarkStyle = watermarkStyle,
                watermarkSignature = watermarkSignature,
                watermarkFrameColor = watermarkFrameColor,
                watermarkPosition = watermarkPosition,
                watermarkFontStyle = watermarkFontStyle,
                watermarkBadgeText = watermarkBadgeText,
                watermarkShowDate = watermarkShowDate,
                watermarkShowGps = watermarkShowGps,
                toneCurveEnabled = toneCurveEnabled,
                vintageHalationEnabled = vintageHalationEnabled,
                vintageSwirlyBokehEnabled = vintageSwirlyBokehEnabled,
                monochromFilter = monochromFilter,
                monochromToning = monochromToning,
                blackMistFilter = blackMistFilter,
                starFilter = starFilter,
                takumarFlare = takumarFlare,
                leicaBokehSignature = leicaBokehSignature,
                lookIntensity = lookIntensity,
                styleTone = styleTone,
                styleTonality = styleTonality,
                styleTexture = styleTexture,
                autoStraightenEnabled = autoStraightenEnabled,
                perspectiveControlEnabled = perspectiveControlEnabled,
                horizonAngleDegrees = horizonAngleDegrees,
                pitchAngleDegrees = pitchAngleDegrees,
                sharedTimestamp = sharedTimestamp,
                location = location,
                onSaved = onSaved
            )
        }, backgroundHandler)

        rawImageReader?.setOnImageAvailableListener({ reader ->
            val image = reader.acquireNextImage() ?: return@setOnImageAvailableListener
            val chars = characteristics
            val result = latestRawResult
            if (chars != null && result != null) {
                val rawName = saveDngImage(image, chars, result, sharedTimestamp)
                onSaved("RAW Tersimpan: $rawName")
            }
            image.close()
        }, backgroundHandler)

        val requests = mutableListOf<CaptureRequest>()
        val evSteps = when {
            isNightMode && !bracketingEnabled -> List(nightStackMode.frames) { 0 }
            bracketingEnabled && !isManual -> listOf(-2, 0, 2)
            else -> listOf(0)
        }

        for (evOffset in evSteps) {
            val builder = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
            builder.addTarget(jpegReader.surface)
            if (!bracketingEnabled && (format == CaptureFormat.RAW_DNG || format == CaptureFormat.RAW_PLUS_JPEG) && supportsRaw) {
                rawImageReader?.surface?.let { builder.addTarget(it) }
            }

            val chars = characteristics
            if (isNightMode && supportsManualSensor) {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
                val isoRange = chars?.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
                val safeIso = if (isoRange != null) iso.coerceAtLeast(800).coerceIn(isoRange.lower, isoRange.upper) else iso.coerceAtLeast(800)
                val expRange = chars?.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                val safeExp = if (expRange != null) (1_000_000_000L / 4L).coerceIn(expRange.lower, expRange.upper) else 1_000_000_000L / 4L
                builder.set(CaptureRequest.SENSOR_SENSITIVITY, safeIso)
                builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, safeExp)
                builder.set(CaptureRequest.NOISE_REDUCTION_MODE, CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY)
            } else if (isManual && supportsManualSensor) {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
                val isoRange = chars?.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
                val safeIso = if (isoRange != null) iso.coerceIn(isoRange.lower, isoRange.upper) else iso.coerceIn(50, 3200)
                builder.set(CaptureRequest.SENSOR_SENSITIVITY, safeIso)
                val rawExpNanos = if (longExposureSeconds > 0f) {
                    (longExposureSeconds * 1_000_000_000L).toLong()
                } else if (longExposureSeconds < 0f) {
                    30_000_000_000L // Bulb mode max 30s safe cap
                } else {
                    1_000_000_000L / max(1, shutterDenominator)
                }
                val expRange = chars?.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                val safeExp = if (expRange != null) rawExpNanos.coerceIn(expRange.lower, expRange.upper) else rawExpNanos.coerceAtLeast(100_000L)
                builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, safeExp)
                val minFocusDist = chars?.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
                if (minFocusDist > 0f) {
                    builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
                    builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, focusDistance.coerceIn(0f, minFocusDist))
                } else {
                    builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                }
                if (manualWbActive) {
                    builder.set(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_OFF)
                    val deviceCcm = latestRawResult?.get(CaptureResult.COLOR_CORRECTION_TRANSFORM)
                    if (deviceCcm != null) {
                        builder.set(CaptureRequest.COLOR_CORRECTION_MODE, CameraMetadata.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
                        builder.set(CaptureRequest.COLOR_CORRECTION_TRANSFORM, deviceCcm)
                    }
                    builder.set(CaptureRequest.COLOR_CORRECTION_GAINS, kelvinToRggb(whiteBalanceKelvin))
                } else {
                    builder.set(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_AUTO)
                    builder.set(CaptureRequest.COLOR_CORRECTION_MODE, CameraMetadata.COLOR_CORRECTION_MODE_FAST)
                }
            } else {
                builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                val evRange = chars?.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
                val safeEv = if (evRange != null) evOffset.coerceIn(evRange.lower, evRange.upper) else evOffset
                builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, safeEv)
            }

            // Ensure captured photo matches active lens zoom (including logical UW < 1.0x)
            val effectiveZoom = if (currentLensFacing == CameraLensFacing.BACK_ULTRAWIDE && useLogicalZoomForUltrawide) {
                ultrawideZoomRatio
            } else {
                lens.zoomRatio
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val zRange = chars?.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
                if (zRange != null) {
                    builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, effectiveZoom.coerceIn(zRange.lower, zRange.upper))
                }
            } else {
                sensorArraySize?.let { rect ->
                    val clampedZoom = effectiveZoom.coerceIn(1.0f, 5.0f)
                    val cropW = (rect.width() / clampedZoom).toInt()
                    val cropH = (rect.height() / clampedZoom).toInt()
                    val left = (rect.width() - cropW) / 2
                    val top = (rect.height() - cropH) / 2
                    builder.set(CaptureRequest.SCALER_CROP_REGION, Rect(left, top, left + cropW, top + cropH))
                }
            }

            builder.set(CaptureRequest.JPEG_ORIENTATION, getCaptureOrientationDegrees())

            if (location != null) {
                builder.set(CaptureRequest.JPEG_GPS_LOCATION, location)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val modes = chars?.get(CameraCharacteristics.DISTORTION_CORRECTION_AVAILABLE_MODES) ?: intArrayOf()
                val desired = if (lensDistortionCorrection) {
                    CameraMetadata.DISTORTION_CORRECTION_MODE_HIGH_QUALITY
                } else {
                    CameraMetadata.DISTORTION_CORRECTION_MODE_OFF
                }
                if (modes.contains(desired)) {
                    builder.set(CaptureRequest.DISTORTION_CORRECTION_MODE, desired)
                }
            }
            builder.set(CaptureRequest.JPEG_QUALITY, 96.toByte())
            requests.add(builder.build())
        }

        val captureCallback = object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(
                session: CameraCaptureSession,
                request: CaptureRequest,
                result: TotalCaptureResult
            ) {
                latestRawResult = result
            }
        }

        if (requests.size > 1) {
            session.captureBurst(requests, captureCallback, backgroundHandler)
        } else {
            session.capture(requests.first(), captureCallback, backgroundHandler)
        }
    }

    private fun averageNightFrames(frames: List<ByteArray>): Bitmap? {
        if (frames.isEmpty()) return null
        val bitmaps = frames.mapNotNull {
            try { ColorGrading.decodeWithCorrectOrientation(it) } catch (_: Exception) { null }
        }
        if (bitmaps.isEmpty()) return null
        if (bitmaps.size == 1) return bitmaps.first()
        val w = bitmaps.first().width
        val h = bitmaps.first().height
        val count = bitmaps.size
        val accR = IntArray(w * h)
        val accG = IntArray(w * h)
        val accB = IntArray(w * h)
        val rowBuf = IntArray(w)
        bitmaps.forEachIndexed { idx, bmp ->
            val src = if (bmp.width == w && bmp.height == h) bmp else Bitmap.createScaledBitmap(bmp, w, h, true)
            for (y in 0 until h) {
                src.getPixels(rowBuf, 0, w, 0, y, w, 1)
                val off = y * w
                for (x in 0 until w) {
                    val p = rowBuf[x]
                    accR[off + x] += (p shr 16) and 0xFF
                    accG[off + x] += (p shr 8) and 0xFF
                    accB[off + x] += p and 0xFF
                }
            }
            if (src !== bmp) src.recycle()
            if (idx > 0) bmp.recycle()
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until h) {
            val off = y * w
            for (x in 0 until w) {
                rowBuf[x] = Color.rgb(
                    (accR[off + x] / count).coerceIn(0, 255),
                    (accG[off + x] / count).coerceIn(0, 255),
                    (accB[off + x] / count).coerceIn(0, 255)
                )
            }
            out.setPixels(rowBuf, 0, w, 0, y, w, 1)
        }
        bitmaps.first().recycle()
        return out
    }

    /**
     * Memory-safe Lighten / Max blend stacker for Light Trail & Star Trail photography.
     * Keeps the brightest value at every pixel across all captured frames so moving car
     * headlights and stars carve crisp luminous trails on a dark sky.
     */
    private fun lightenNightFrames(frames: List<ByteArray>): Bitmap? {
        if (frames.isEmpty()) return null
        val first = try { ColorGrading.decodeWithCorrectOrientation(frames.first()) } catch (_: Exception) { return null }
        val w = first.width
        val h = first.height
        val out = first.copy(Bitmap.Config.ARGB_8888, true)
        first.recycle()

        val outRow = IntArray(w)
        val srcRow = IntArray(w)
        for (idx in 1 until frames.size) {
            val bmp = try { ColorGrading.decodeWithCorrectOrientation(frames[idx]) } catch (_: Exception) { continue }
            val src = if (bmp.width == w && bmp.height == h) bmp else Bitmap.createScaledBitmap(bmp, w, h, true)
            for (y in 0 until h) {
                out.getPixels(outRow, 0, w, 0, y, w, 1)
                src.getPixels(srcRow, 0, w, 0, y, w, 1)
                for (x in 0 until w) {
                    val a = outRow[x]
                    val b = srcRow[x]
                    val r = maxOf((a shr 16) and 0xFF, (b shr 16) and 0xFF)
                    val g = maxOf((a shr 8) and 0xFF, (b shr 8) and 0xFF)
                    val bl = maxOf(a and 0xFF, b and 0xFF)
                    outRow[x] = Color.rgb(r, g, bl)
                }
                out.setPixels(outRow, 0, w, 0, y, w, 1)
            }
            if (src !== bmp) src.recycle()
            bmp.recycle()
        }
        return out
    }

    private fun processAndSaveJpeg(
        bytes: ByteArray,
        stackedBitmap: Bitmap? = null,
        look: LeitzLookProfile,
        lens: LensSimulation,
        iso: Int,
        shutterDenominator: Int,
        applyBokeh: Boolean,
        aperture: Float,
        classicVignette: Boolean,
        filmGrainEnabled: Boolean,
        customLutUri: String? = null,
        aspectRatio: AspectRatioOption = AspectRatioOption.RATIO_3_2,
        meteringMode: MeteringMode = MeteringMode.MATRIX,
        longExposureSeconds: Float = 0f,
        watermarkEnabled: Boolean,
        watermarkStyle: WatermarkStyle,
        watermarkSignature: String,
        watermarkFrameColor: WatermarkFrameColor = WatermarkFrameColor.WHITE,
        watermarkPosition: WatermarkPosition = WatermarkPosition.BOTTOM,
        watermarkFontStyle: WatermarkFontStyle = WatermarkFontStyle.CLASSIC_SERIF,
        watermarkBadgeText: String = "",
        watermarkShowDate: Boolean = false,
        watermarkShowGps: Boolean = false,
        toneCurveEnabled: Boolean = true,
        vintageHalationEnabled: Boolean = false,
        vintageSwirlyBokehEnabled: Boolean = false,
        monochromFilter: MonochromOpticalFilter = MonochromOpticalFilter.ORANGE,
        monochromToning: MonochromToning = MonochromToning.NEUTRAL,
        blackMistFilter: BlackMistFilter = BlackMistFilter.OFF,
        starFilter: StarFilter = StarFilter.OFF,
        takumarFlare: TakumarFlare = TakumarFlare.OFF,
        leicaBokehSignature: LeicaBokehSignature = LeicaBokehSignature.PORTRAIT_75MM,
        lookIntensity: Float = 1.0f,
        styleTone: Float = 0f,
        styleTonality: Float = 0f,
        styleTexture: Float = 0f,
        autoStraightenEnabled: Boolean = false,
        perspectiveControlEnabled: Boolean = false,
        horizonAngleDegrees: Float = 0f,
        pitchAngleDegrees: Float = 0f,
        sharedTimestamp: String? = null,
        location: Location?,
        onSaved: (String) -> Unit
    ) {
        val rawDecoded = stackedBitmap ?: ColorGrading.decodeWithCorrectOrientation(bytes)
        // Guarantee photo orientation matches physical device rotation (landscape vs portrait)
        // even if a camera HAL ignores or delays JPEG_ORIENTATION.
        val isHeldLandscape = deviceOrientationDegrees == 90 || deviceOrientationDegrees == 270
        val decoded = if (isHeldLandscape && rawDecoded.height > rawDecoded.width) {
            val angle = if (deviceOrientationDegrees == 90) 90f else -90f
            val m = Matrix().apply { postRotate(angle) }
            val rotated = Bitmap.createBitmap(rawDecoded, 0, 0, rawDecoded.width, rawDecoded.height, m, true)
            if (rotated !== rawDecoded) rawDecoded.recycle()
            rotated
        } else if (!isHeldLandscape && rawDecoded.width > rawDecoded.height) {
            val angle = if (deviceOrientationDegrees == 180) -90f else 90f
            val m = Matrix().apply { postRotate(angle) }
            val rotated = Bitmap.createBitmap(rawDecoded, 0, 0, rawDecoded.width, rawDecoded.height, m, true)
            if (rotated !== rawDecoded) rawDecoded.recycle()
            rotated
        } else {
            rawDecoded
        }
        val straightened = if (autoStraightenEnabled) ColorGrading.straightenBitmap(decoded, horizonAngleDegrees) else decoded
        val oriented = if (perspectiveControlEnabled) ColorGrading.perspectiveCorrectBitmap(straightened, pitchAngleDegrees) else straightened
        val effectiveAperture = if (applyBokeh) aperture else lens.maxAperture
        val graded = ColorGrading.applyLeitzLookWithOptionalLut(
            context,
            ColorGrading.cropToAspectRatio(oriented, aspectRatio.ratio),
            look,
            customLutUri,
            classicVignette,
            filmGrainEnabled,
            applyToneCurve = toneCurveEnabled,
            applyHalation = vintageHalationEnabled,
            monochromFilter = monochromFilter,
            lookIntensity = lookIntensity,
            aperture = effectiveAperture,
            blackMistFilter = blackMistFilter,
            monochromToning = monochromToning,
            lens = lens,
            styleTone = styleTone,
            styleTonality = styleTonality,
            styleTexture = styleTexture
        )

        val applyWatermark: (Bitmap, Float) -> Bitmap = { bmp, ap ->
            val useCustom = watermarkFrameColor != WatermarkFrameColor.WHITE ||
                watermarkPosition != WatermarkPosition.BOTTOM ||
                watermarkFontStyle != WatermarkFontStyle.CLASSIC_SERIF ||
                watermarkShowDate || watermarkShowGps || watermarkBadgeText.isNotBlank()
            if (useCustom) {
                val extraDate = if (watermarkShowDate) {
                    SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.US).format(Date())
                } else null
                val extraGps = if (watermarkShowGps && location != null) {
                    "${"%.4f".format(Locale.US, location.latitude)}, ${"%.4f".format(Locale.US, location.longitude)}"
                } else null
                ColorGrading.addCustomLeicaWatermark(
                    bmp, lens.label, look.displayName, watermarkSignature,
                    watermarkFrameColor, watermarkPosition, watermarkFontStyle,
                    extraDate = extraDate, extraGps = extraGps, badgeText = watermarkBadgeText
                )
            } else {
                ColorGrading.addLeicaWatermark(bmp, lens.label, ap, shutterDenominator, iso, look.displayName, watermarkStyle, watermarkSignature)
            }
        }

        val srcExif = try {
            ExifInterface(java.io.ByteArrayInputStream(bytes))
        } catch (_: Exception) {
            null
        }
        val captureResult = latestRawResult
        val resolvedIso = srcExif?.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
            ?: captureResult?.get(CaptureResult.SENSOR_SENSITIVITY)?.toString()
            ?: iso.toString()
        val resolvedAperture = srcExif?.getAttribute(ExifInterface.TAG_F_NUMBER)
            ?: captureResult?.get(CaptureResult.LENS_APERTURE)?.let { "%.2f".format(Locale.US, it) }
            ?: "%.2f".format(Locale.US, if (applyBokeh) aperture else lens.maxAperture)
        val resolvedExposure = srcExif?.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)
            ?: captureResult?.get(CaptureResult.SENSOR_EXPOSURE_TIME)?.let { (it / 1_000_000_000.0).toString() }
            ?: when {
                longExposureSeconds > 0f -> longExposureSeconds.toDouble().toString()
                shutterDenominator > 0 -> (1.0 / shutterDenominator.toDouble()).toString()
                else -> "0.004"
            }
        val resolvedFocalRational = srcExif?.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)
            ?: captureResult?.get(CaptureResult.LENS_FOCAL_LENGTH)?.let { "${(it * 100f).toInt()}/100" }
            ?: "${lens.focalMm * 100}/100"
        val resolvedFocal35mm = lens.focalMm.toString()
        val resolvedDateTime = srcExif?.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
            ?: srcExif?.getAttribute(ExifInterface.TAG_DATETIME)
            ?: SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date())
        val lookTag = buildString {
            append("Look=${look.displayName} (${(lookIntensity * 100).toInt()}%)")
            append(" | Lens=${lens.label}")
            if (blackMistFilter != BlackMistFilter.OFF) append(" | BlackMist=${blackMistFilter.label}")
            if (starFilter != StarFilter.OFF) append(" | Star=${starFilter.label}")
            if (takumarFlare != TakumarFlare.OFF) append(" | TakumarFlare=${takumarFlare.label}")
            if (look == LeitzLookProfile.MONOCHROM || look == LeitzLookProfile.MONOCHROM_HC || look == LeitzLookProfile.BW_NAT) {
                append(" | MonoFilter=${monochromFilter.label} | Toning=${monochromToning.label}")
            }
            if (applyBokeh) append(" | Bokeh=${leicaBokehSignature.label} f/${"%.1f".format(Locale.US, aperture)}")
            if (styleTone != 0f || styleTonality != 0f || styleTexture != 0f) {
                append(" | Style(T:${(styleTone * 100).toInt()},Tn:${(styleTonality * 100).toInt()},Tx:${(styleTexture * 100).toInt()})")
            }
            if (perspectiveControlEnabled) append(" | PerspectiveCtrl=ON")
        }
        val exifMeta = PhotoExifMetadata(
            iso = resolvedIso,
            fNumber = resolvedAperture,
            exposureTime = resolvedExposure,
            focalLengthRational = resolvedFocalRational,
            focalLength35mm = resolvedFocal35mm,
            dateTime = resolvedDateTime,
            meteringMode = when (meteringMode) {
                MeteringMode.SPOT -> "3"
                MeteringMode.CENTER_WEIGHTED -> "2"
                MeteringMode.MATRIX -> "5"
            },
            whiteBalance = if (manualWbActive) "1" else "0",
            imageDescription = "${look.displayName} • ${lens.label}",
            userComment = lookTag
        )

        if (applyBokeh) {
            val sigSwirl = vintageSwirlyBokehEnabled || leicaBokehSignature == LeicaBokehSignature.SWIRLY_50MM
            val bokehInput = if (leicaBokehSignature == LeicaBokehSignature.DOC_35MM_BW) {
                ColorGrading.applyLeitzLook(
                    graded, LeitzLookProfile.MONOCHROM_HC,
                    applyVignette = true, applyGrain = true, applyToneCurve = false,
                    monochromFilter = MonochromOpticalFilter.ORANGE
                )
            } else {
                graded
            }
            applyAiSubjectBokeh(bokehInput, aperture, sigSwirl, leicaBokehSignature) { bokehBitmap ->
                val styled = if (leicaBokehSignature == LeicaBokehSignature.SOFT_90MM) {
                    ColorGrading.applySoftFocusGlow(bokehBitmap, intensity = 0.28f)
                } else bokehBitmap
                val fxBitmap = GpuOpticsRenderer.apply(context, styled, starFilter, takumarFlare)
                val finalBitmap = if (watermarkEnabled) applyWatermark(fxBitmap, aperture) else fxBitmap
                val thumb = createSquareThumbnail(finalBitmap)
                mainHandler.post { onThumbnailUpdated(thumb) }
                val name = writeBitmapToMediaStore(finalBitmap, look, location, exifMeta, sharedTimestamp)
                onSaved("Potret ${leicaBokehSignature.label}: $name")
            }
        } else {
            val baseBitmap = if (vintageSwirlyBokehEnabled) {
                applySwirlyEdgeOverlay(graded)
            } else graded
            val fxBitmap = GpuOpticsRenderer.apply(context, baseBitmap, starFilter, takumarFlare)
            val finalBitmap = if (watermarkEnabled) applyWatermark(fxBitmap, lens.maxAperture) else fxBitmap
            val thumb = createSquareThumbnail(finalBitmap)
            mainHandler.post { onThumbnailUpdated(thumb) }
            val name = writeBitmapToMediaStore(finalBitmap, look, location, exifMeta, sharedTimestamp)
            onSaved("Tersimpan: $name (${look.displayName})")
        }
    }

    /**
     * Generates a true optical bokeh layer with round luminous bokeh balls (Circle of Confusion discs):
     * 1. Converts to linear light and smoothly melts the base background (no muddy fringes).
     * 2. Expands bright specular lights (streetlights, neon, fairy lights) with HDR-like energy
     *    and scatters them using a real 2D circular aperture disc kernel (plus subtle optical rim
     *    & optional tangential cat's-eye deformation near frame corners).
     */
    private fun createCreamyBokehBackground(
        source: Bitmap,
        blurFactor: Float,
        enableCatEye: Boolean = false,
        fgMask: FloatArray? = null,
        fgMaskW: Int = 0,
        fgMaskH: Int = 0
    ): Bitmap {
        val w = source.width
        val h = source.height
        val maxDim = 960f
        val downScale = (maxDim / maxOf(w, h).toFloat()).coerceAtMost(1.0f)
        val dw = (w * downScale).toInt().coerceAtLeast(32)
        val dh = (h * downScale).toInt().coerceAtLeast(32)
        val n = dw * dh

        val work = Bitmap.createScaledBitmap(source, dw, dh, true)
        val pixels = IntArray(n)
        work.getPixels(pixels, 0, dw, 0, 0, dw, dh)

        // Optional anti-bleed foreground mask resampled to bokeh working resolution
        val bgWeight = if (fgMask != null && fgMaskW > 0 && fgMaskH > 0) {
            val resampled = DepthBokehRenderer.resampleMap(fgMask, fgMaskW, fgMaskH, dw, dh)
            FloatArray(n) { i -> (1f - resampled[i]).coerceIn(0.06f, 1.0f) }
        } else null

        // Fast sRGB -> linear LUT (gamma 2.2)
        val toLin = FloatArray(256) { i -> Math.pow((i / 255.0), 2.2).toFloat() }
        val rLin = FloatArray(n)
        val gLin = FloatArray(n)
        val bLin = FloatArray(n)
        val lumaSrgb = FloatArray(n)

        for (i in 0 until n) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            rLin[i] = toLin[r]
            gLin[i] = toLin[g]
            bLin[i] = toLin[b]
            lumaSrgb[i] = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
        }

        // Base creamy background: weighted separable box blur in linear light (suppresses subject halo bleed)
        val baseRadius = (2 + (blurFactor * blurFactor * 12f).toInt()).coerceIn(2, 14)
        val rTmp = FloatArray(n)
        val gTmp = FloatArray(n)
        val bTmp = FloatArray(n)
        val wTmp = FloatArray(n)
        val rBase = FloatArray(n) { i -> rLin[i] * (bgWeight?.get(i) ?: 1f) }
        val gBase = FloatArray(n) { i -> gLin[i] * (bgWeight?.get(i) ?: 1f) }
        val bBase = FloatArray(n) { i -> bLin[i] * (bgWeight?.get(i) ?: 1f) }
        val wBase = FloatArray(n) { i -> bgWeight?.get(i) ?: 1f }
        val passes = if (blurFactor > 0.45f) 2 else 1

        repeat(passes) {
            for (y in 0 until dh) {
                val off = y * dw
                var rs = 0f; var gs = 0f; var bs = 0f; var ws = 0f
                val initEnd = baseRadius.coerceAtMost(dw - 1)
                for (x in 0..initEnd) {
                    val idx = off + x
                    rs += rBase[idx]; gs += gBase[idx]; bs += bBase[idx]; ws += wBase[idx]
                }
                for (x in 0 until dw) {
                    val idx = off + x
                    val inv = if (ws > 0.0001f) 1f / ws else 1f
                    rTmp[idx] = rs * inv; gTmp[idx] = gs * inv; bTmp[idx] = bs * inv; wTmp[idx] = 1f
                    val addX = x + baseRadius + 1
                    if (addX < dw) {
                        val ai = off + addX
                        rs += rBase[ai]; gs += gBase[ai]; bs += bBase[ai]; ws += wBase[ai]
                    }
                    val remX = x - baseRadius
                    if (remX >= 0) {
                        val ri = off + remX
                        rs -= rBase[ri]; gs -= gBase[ri]; bs -= bBase[ri]; ws -= wBase[ri]
                    }
                }
            }
            for (x in 0 until dw) {
                var rs = 0f; var gs = 0f; var bs = 0f; var ws = 0f
                val initEnd = baseRadius.coerceAtMost(dh - 1)
                for (y in 0..initEnd) {
                    val idx = y * dw + x
                    rs += rTmp[idx]; gs += gTmp[idx]; bs += bTmp[idx]; ws += wTmp[idx]
                }
                for (y in 0 until dh) {
                    val idx = y * dw + x
                    val inv = if (ws > 0.0001f) 1f / ws else 1f
                    rBase[idx] = rs * inv; gBase[idx] = gs * inv; bBase[idx] = bs * inv; wBase[idx] = 1f
                    val addY = y + baseRadius + 1
                    if (addY < dh) {
                        val ai = addY * dw + x
                        rs += rTmp[ai]; gs += gTmp[ai]; bs += bTmp[ai]; ws += wTmp[ai]
                    }
                    val remY = y - baseRadius
                    if (remY >= 0) {
                        val ri = remY * dw + x
                        rs -= rTmp[ri]; gs -= gTmp[ri]; bs -= bTmp[ri]; ws -= wTmp[ri]
                    }
                }
            }
        }

        // True 2D circular bokeh ball scatter (stride = 1 so no dot/grid pattern when zoomed in)
        val discRadius = (4 + (blurFactor * blurFactor * 14f).toInt()).coerceIn(4, 18)
        val rDisc = rBase.copyOf()
        val gDisc = gBase.copyOf()
        val bDisc = bBase.copyOf()

        // Precompute circular aperture kernel offsets & anti-aliased edge + subtle rim weights
        val kDx = ArrayList<Int>()
        val kDy = ArrayList<Int>()
        val kW = ArrayList<Float>()
        val invR = 1f / discRadius.toFloat()
        var kernelWeightSum = 0f
        for (dy in -discRadius..discRadius) {
            for (dx in -discRadius..discRadius) {
                val dist = kotlin.math.sqrt((dx * dx + dy * dy).toFloat())
                if (dist <= discRadius + 0.5f) {
                    val nd = dist * invR
                    val edgeAA = ((discRadius + 0.5f - dist) / 1.0f).coerceIn(0f, 1f)
                    val rim = if (nd in 0.78f..0.99f) 1.16f else 0.96f
                    val wt = edgeAA * rim
                    kDx.add(dx)
                    kDy.add(dy)
                    kW.add(wt)
                    kernelWeightSum += wt
                }
            }
        }
        val normScale = if (kernelWeightSum > 0f) 1f / kernelWeightSum else 1f
        val kCount = kDx.size
        val cx = dw * 0.5f
        val cy = dh * 0.5f
        val maxRad = kotlin.math.sqrt(cx * cx + cy * cy).coerceAtLeast(1f)
        val threshold = 0.68f
        val invRange = 1f / (1f - threshold)

        for (y in 0 until dh) {
            val rowOff = y * dw
            for (x in 0 until dw) {
                val i = rowOff + x
                // Suppress bright foreground highlights from blooming outward onto the background
                val bgW = bgWeight?.get(i) ?: 1f
                if (bgW < 0.25f) continue
                val luma = lumaSrgb[i]
                if (luma > threshold) {
                    val excess = ((luma - threshold) * invRange).coerceIn(0f, 1f)
                    val boost = excess * excess * 4.2f * bgW * normScale
                    val er = rLin[i] * boost
                    val eg = gLin[i] * boost
                    val eb = bLin[i] * boost

                    if (enableCatEye) {
                        val rx = x - cx
                        val ry = y - cy
                        val rNorm = (kotlin.math.sqrt(rx * rx + ry * ry) / maxRad).coerceIn(0f, 1f)
                        val squash = 1f - rNorm * rNorm * 0.42f
                        val invLen = 1f / kotlin.math.sqrt(rx * rx + ry * ry).coerceAtLeast(1f)
                        val ux = rx * invLen
                        val uy = ry * invLen
                        for (k in 0 until kCount) {
                            val ox = kDx[k].toFloat()
                            val oy = kDy[k].toFloat()
                            val radialProj = ox * ux + oy * uy
                            val sx = x + (ox - ux * radialProj * (1f - squash)).toInt()
                            val sy = y + (oy - uy * radialProj * (1f - squash)).toInt()
                            if (sx in 0 until dw && sy in 0 until dh) {
                                val di = sy * dw + sx
                                val wt = kW[k]
                                rDisc[di] += er * wt
                                gDisc[di] += eg * wt
                                bDisc[di] += eb * wt
                            }
                        }
                    } else {
                        for (k in 0 until kCount) {
                            val sx = x + kDx[k]
                            val sy = y + kDy[k]
                            if (sx in 0 until dw && sy in 0 until dh) {
                                val di = sy * dw + sx
                                val wt = kW[k]
                                rDisc[di] += er * wt
                                gDisc[di] += eg * wt
                                bDisc[di] += eb * wt
                            }
                        }
                    }
                }
            }
        }

        // Gentle filmic highlight roll-off & linear -> sRGB output
        val invGamma = 1.0 / 2.2
        for (i in 0 until n) {
            val rv = rDisc[i] / (1f + rDisc[i] * 0.24f)
            val gv = gDisc[i] / (1f + gDisc[i] * 0.24f)
            val bv = bDisc[i] / (1f + bDisc[i] * 0.24f)
            val r = (Math.pow(rv.coerceIn(0f, 1f).toDouble(), invGamma) * 255.0).toInt().coerceIn(0, 255)
            val g = (Math.pow(gv.coerceIn(0f, 1f).toDouble(), invGamma) * 255.0).toInt().coerceIn(0, 255)
            val b = (Math.pow(bv.coerceIn(0f, 1f).toDouble(), invGamma) * 255.0).toInt().coerceIn(0, 255)
            pixels[i] = Color.rgb(r, g, b)
        }

        work.setPixels(pixels, 0, dw, 0, 0, dw, dh)
        val upscaled = Bitmap.createScaledBitmap(work, w, h, true)
        if (upscaled !== work) work.recycle()
        return upscaled
    }

    /**
     * Subtle, realistic Petzval / Helios 44-2 tangential swirl.
     * Keeps the center frame crisp and gently stretches out-of-focus edge highlights
     * along circular arcs without exaggerating or warping the whole image.
     */
    private fun applyOpticalSwirl(source: Bitmap, strength: Float = 0.65f): Bitmap {
        val w = source.width
        val h = source.height
        val maxDim = 720f
        val downScale = (maxDim / maxOf(w, h).toFloat()).coerceAtMost(1.0f)
        val dw = (w * downScale).toInt().coerceAtLeast(32)
        val dh = (h * downScale).toInt().coerceAtLeast(32)

        val work = Bitmap.createScaledBitmap(source, dw, dh, true)
        val srcPx = IntArray(dw * dh)
        val outPx = IntArray(dw * dh)
        work.getPixels(srcPx, 0, dw, 0, 0, dw, dh)

        val cx = dw * 0.5f
        val cy = dh * 0.5f
        val maxR = kotlin.math.sqrt(cx * cx + cy * cy).coerceAtLeast(1f)
        val innerR = 0.34f
        val maxAngleRad = 0.052f * strength.coerceIn(0.2f, 1.2f)
        val taps = 9
        val halfTaps = taps / 2

        for (y in 0 until dh) {
            val dy = y - cy
            val rowOff = y * dw
            for (x in 0 until dw) {
                val dx = x - cx
                val r = kotlin.math.sqrt(dx * dx + dy * dy)
                val normR = (r / maxR).coerceIn(0f, 1f)
                if (normR <= innerR) {
                    outPx[rowOff + x] = srcPx[rowOff + x]
                    continue
                }
                val edge = ((normR - innerR) / (1f - innerR)).coerceIn(0f, 1f)
                val angleSpan = maxAngleRad * edge * edge
                val stepAngle = angleSpan / halfTaps

                var rSum = 0f
                var gSum = 0f
                var bSum = 0f
                var wSum = 0f

                for (k in -halfTaps..halfTaps) {
                    val theta = k * stepAngle
                    val cosT = kotlin.math.cos(theta)
                    val sinT = kotlin.math.sin(theta)
                    val sx = (cx + dx * cosT - dy * sinT).toInt().coerceIn(0, dw - 1)
                    val sy = (cy + dx * sinT + dy * cosT).toInt().coerceIn(0, dh - 1)
                    val p = srcPx[sy * dw + sx]
                    val pr = (p shr 16) and 0xFF
                    val pg = (p shr 8) and 0xFF
                    val pb = p and 0xFF
                    val luma = (0.299f * pr + 0.587f * pg + 0.114f * pb) / 255f
                    val wt = 1f + luma * luma * 1.4f
                    rSum += pr * wt
                    gSum += pg * wt
                    bSum += pb * wt
                    wSum += wt
                }
                outPx[rowOff + x] = Color.rgb(
                    (rSum / wSum).toInt().coerceIn(0, 255),
                    (gSum / wSum).toInt().coerceIn(0, 255),
                    (bSum / wSum).toInt().coerceIn(0, 255)
                )
            }
        }

        work.setPixels(outPx, 0, dw, 0, 0, dw, dh)
        val upscaled = Bitmap.createScaledBitmap(work, w, h, true)
        if (upscaled !== work) work.recycle()
        return upscaled
    }

    private fun smoothConfidenceMask(rawMask: java.nio.FloatBuffer, w: Int, h: Int): FloatArray {
        val raw = FloatArray(w * h) { rawMask.get(it).coerceIn(0f, 1f) }
        val tmp = FloatArray(w * h)
        val out = FloatArray(w * h)
        val r = 2
        // Horizontal 5-tap smoothing removes jagged pixel edges around hair & shoulders
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var sum = 0f
                var cnt = 0
                val x0 = (x - r).coerceAtLeast(0)
                val x1 = (x + r).coerceAtMost(w - 1)
                for (xx in x0..x1) {
                    sum += raw[row + xx]
                    cnt++
                }
                tmp[row + x] = sum / cnt
            }
        }
        // Vertical 5-tap smoothing
        for (y in 0 until h) {
            val y0 = (y - r).coerceAtLeast(0)
            val y1 = (y + r).coerceAtMost(h - 1)
            for (x in 0 until w) {
                var sum = 0f
                var cnt = 0
                for (yy in y0..y1) {
                    sum += tmp[yy * w + x]
                    cnt++
                }
                out[y * w + x] = sum / cnt
            }
        }
        return out
    }

    private fun applySwirlyEdgeOverlay(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val cx = w / 2f
        val cy = h / 2f
        val radius = minOf(w, h) * 0.48f

        val swirledBg = applyOpticalSwirl(source, strength = 0.95f)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val oCanvas = Canvas(out)
        oCanvas.drawBitmap(swirledBg, 0f, 0f, null)

        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        val grad = RadialGradient(
            cx, cy, radius,
            intArrayOf(Color.WHITE, Color.WHITE, Color.TRANSPARENT),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        oCanvas.saveLayer(0f, 0f, w.toFloat(), h.toFloat(), Paint())
        oCanvas.drawCircle(cx, cy, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = grad })
        maskPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        oCanvas.drawBitmap(source, 0f, 0f, maskPaint)
        oCanvas.restore()

        swirledBg.recycle()
        return out
    }

    private fun createSquareThumbnail(source: Bitmap, size: Int = 128): Bitmap {
        val side = minOf(source.width, source.height)
        val x = (source.width - side) / 2
        val y = (source.height - side) / 2
        val square = Bitmap.createBitmap(source, x, y, side, side)
        val scaled = Bitmap.createScaledBitmap(square, size, size, true)
        if (square != source && square != scaled) square.recycle()
        return scaled
    }

    private fun applyAiSubjectBokeh(
        source: Bitmap,
        aperture: Float,
        swirlyBokeh: Boolean = false,
        signature: LeicaBokehSignature = LeicaBokehSignature.PORTRAIT_75MM,
        onComplete: (Bitmap) -> Unit
    ) {
        val inputImage = InputImage.fromBitmap(source, 0)
        subjectSegmenter.process(inputImage)
            .addOnSuccessListener { result ->
                val rawMask = result.foregroundConfidenceMask
                val w = source.width
                val h = source.height
                val sigScale = when (signature) {
                    LeicaBokehSignature.PORTRAIT_75MM -> 1.05f
                    LeicaBokehSignature.SOFT_90MM -> 0.90f
                    LeicaBokehSignature.SWIRLY_50MM -> 0.95f
                    LeicaBokehSignature.DOC_35MM_BW -> 0.72f
                    LeicaBokehSignature.STANDARD -> 0.85f
                }
                val blurFactor = (((8.0f - aperture) / 7.05f) * sigScale).coerceIn(0.08f, 1.0f)

                // Downsample ML Kit mask immediately on read so we never allocate a 43 MB+ FloatArray
                val maxMaskDim = 768f
                val mScale = (maxMaskDim / maxOf(w, h).toFloat()).coerceAtMost(1.0f)
                val mw = (w * mScale).toInt().coerceAtLeast(32)
                val mh = (h * mScale).toInt().coerceAtLeast(32)
                val subjectMask = rawMask?.let { buf ->
                    val arr = FloatArray(mw * mh)
                    for (my in 0 until mh) {
                        val sy = ((my.toFloat() / mh) * (h - 1)).toInt().coerceIn(0, h - 1)
                        val sOff = sy * w
                        val dOff = my * mw
                        for (mx in 0 until mw) {
                            val sx = ((mx.toFloat() / mw) * (w - 1)).toInt().coerceIn(0, w - 1)
                            arr[dOff + mx] = buf.get(sOff + sx).coerceIn(0f, 1f)
                        }
                    }
                    arr
                }

                // Move heavy MiDaS + Guided Filter + Bokeh rendering off the main thread
                val runner: () -> Unit = {
                    try {
                        val depthMap = depthEstimator.estimateDepth(source)
                        // Fast, high-res GPU Path: EGL14 offscreen 64-tap Golden-Angle disc bokeh shader
                        val gpuOut = if (depthMap != null || subjectMask != null) {
                            GpuBokehRenderer.render(
                                context = context,
                                source = source,
                                depthMap = depthMap,
                                subjectMask = subjectMask,
                                subjectMaskW = mw,
                                subjectMaskH = mh,
                                blurFactor = blurFactor,
                                signature = signature,
                                swirlyBokeh = swirlyBokeh
                            )
                        } else null
                        if (gpuOut != null) {
                            onComplete(gpuOut)
                        } else if (depthMap != null) {
                            val lightBlur = createCreamyBokehBackground(source, (blurFactor * 0.38f).coerceIn(0.08f, 1.0f), enableCatEye = swirlyBokeh, fgMask = subjectMask, fgMaskW = mw, fgMaskH = mh)
                            val medBlur = createCreamyBokehBackground(source, (blurFactor * 0.72f).coerceIn(0.12f, 1.0f), enableCatEye = swirlyBokeh, fgMask = subjectMask, fgMaskW = mw, fgMaskH = mh)
                            val strongBase = createCreamyBokehBackground(source, blurFactor, enableCatEye = swirlyBokeh, fgMask = subjectMask, fgMaskW = mw, fgMaskH = mh)
                            val strongBlur = if (swirlyBokeh) {
                                applyOpticalSwirl(strongBase, strength = 0.55f + blurFactor * 0.35f)
                            } else strongBase

                            val out = DepthBokehRenderer.renderDepthBokeh(
                                source = source,
                                depthMap = depthMap,
                                subjectMask = subjectMask,
                                subjectMaskW = mw,
                                subjectMaskH = mh,
                                blurFactor = blurFactor,
                                lightBlur = lightBlur,
                                medBlur = medBlur,
                                strongBlur = strongBlur
                            )
                            lightBlur.recycle()
                            medBlur.recycle()
                            if (strongBlur !== strongBase) strongBase.recycle()
                            strongBlur.recycle()
                            onComplete(out)
                        } else if (subjectMask == null) {
                            onComplete(applyRadialBokehFallback(source, aperture, swirlyBokeh))
                        } else {
                            val creamyBg = createCreamyBokehBackground(source, blurFactor, enableCatEye = swirlyBokeh, fgMask = subjectMask, fgMaskW = mw, fgMaskH = mh)
                            val blurred = if (swirlyBokeh) {
                                applyOpticalSwirl(creamyBg, strength = 0.55f + blurFactor * 0.35f)
                            } else creamyBg
                            val out = DepthBokehRenderer.renderMaskBokeh(
                                source = source,
                                blurred = blurred,
                                subjectMask = subjectMask,
                                subjectMaskW = mw,
                                subjectMaskH = mh
                            )
                            if (blurred !== creamyBg) creamyBg.recycle()
                            blurred.recycle()
                            onComplete(out)
                        }
                    } catch (_: OutOfMemoryError) {
                        System.gc()
                        onComplete(source)
                    } catch (_: Exception) {
                        onComplete(applyRadialBokehFallback(source, aperture, swirlyBokeh))
                    }
                }
                val bg = backgroundHandler
                if (bg != null) {
                    bg.post(runner)
                } else {
                    Thread(runner, "BokehWorker").start()
                }
            }
            .addOnFailureListener {
                val bg = backgroundHandler
                val fallback = { onComplete(applyRadialBokehFallback(source, aperture, swirlyBokeh)) }
                if (bg != null) bg.post(fallback) else Thread(fallback, "BokehFallback").start()
            }
    }

    private fun applyRadialBokehFallback(
        source: Bitmap,
        aperture: Float,
        swirlyBokeh: Boolean = false
    ): Bitmap {
        val blurFactor = ((8.0f - aperture) / 7.05f).coerceIn(0.12f, 1.0f)
        val creamyBg = createCreamyBokehBackground(source, blurFactor)
        val blurred = if (swirlyBokeh) {
            applyOpticalSwirl(creamyBg, strength = 0.75f + blurFactor * 0.45f)
        } else {
            creamyBg
        }
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawBitmap(blurred, 0f, 0f, null)

        val cx = source.width / 2f
        val cy = source.height / 2f
        val radius = minOf(source.width, source.height) * 0.45f

        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        val alphaGradient = RadialGradient(
            cx, cy, radius,
            intArrayOf(Color.WHITE, Color.WHITE, Color.TRANSPARENT),
            floatArrayOf(0f, 0.50f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.saveLayer(0f, 0f, source.width.toFloat(), source.height.toFloat(), Paint())
        canvas.drawCircle(cx, cy, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = alphaGradient })
        maskPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(source, 0f, 0f, maskPaint)
        canvas.restore()

        if (blurred !== creamyBg) creamyBg.recycle()
        blurred.recycle()
        return result
    }

    private data class PhotoExifMetadata(
        val iso: String,
        val fNumber: String,
        val exposureTime: String,
        val focalLengthRational: String,
        val focalLength35mm: String,
        val dateTime: String,
        val meteringMode: String,
        val whiteBalance: String,
        val imageDescription: String = "",
        val userComment: String = ""
    )

    private fun writeBitmapToMediaStore(
        bitmap: Bitmap,
        look: LeitzLookProfile,
        location: Location?,
        meta: PhotoExifMetadata? = null,
        sharedTimestamp: String? = null
    ): String {
        val timestamp = sharedTimestamp ?: SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val name = "LEICA_${timestamp}.jpg"
        val tempFile = File(context.cacheDir, name)
        tempFile.outputStream().buffered(64 * 1024).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }

        try {
            val exif = ExifInterface(tempFile.absolutePath)
            exif.setAttribute(ExifInterface.TAG_MAKE, "Leica Camera AG")
            exif.setAttribute(ExifInterface.TAG_MODEL, "Leica M Android (${look.displayName})")
            exif.setAttribute(ExifInterface.TAG_SOFTWARE, "LeiWa Camera")
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            exif.setAttribute(ExifInterface.TAG_IMAGE_WIDTH, bitmap.width.toString())
            exif.setAttribute(ExifInterface.TAG_IMAGE_LENGTH, bitmap.height.toString())
            meta?.let { m ->
                exif.setAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, m.iso)
                exif.setAttribute(ExifInterface.TAG_F_NUMBER, m.fNumber)
                exif.setAttribute(ExifInterface.TAG_EXPOSURE_TIME, m.exposureTime)
                exif.setAttribute(ExifInterface.TAG_FOCAL_LENGTH, m.focalLengthRational)
                exif.setAttribute(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, m.focalLength35mm)
                exif.setAttribute(ExifInterface.TAG_DATETIME, m.dateTime)
                exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, m.dateTime)
                exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, m.dateTime)
                exif.setAttribute(ExifInterface.TAG_METERING_MODE, m.meteringMode)
                exif.setAttribute(ExifInterface.TAG_WHITE_BALANCE, m.whiteBalance)
                if (m.imageDescription.isNotBlank()) {
                    exif.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, m.imageDescription)
                }
                if (m.userComment.isNotBlank()) {
                    exif.setAttribute(ExifInterface.TAG_USER_COMMENT, m.userComment)
                }
            }
            if (location != null) {
                exif.setGpsInfo(location)
            }
            exif.saveAttributes()
        } catch (_: Exception) {}

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/LeicaCam")
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                tempFile.inputStream().use { input -> input.copyTo(out) }
            }
        }
        tempFile.delete()
        return name
    }

    @SuppressLint("MissingPermission")
    private fun getLastKnownLocation(): Location? {
        return try {
            locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        } catch (_: Exception) {
            null
        }
    }

    private fun saveDngImage(
        image: Image,
        chars: CameraCharacteristics,
        result: TotalCaptureResult,
        sharedTimestamp: String? = null
    ): String {
        val timestamp = sharedTimestamp ?: SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val name = "LEICA_${timestamp}.dng"

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/LeicaCam")
            }
        }

        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            val dngCreator = DngCreator(chars, result)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                dngCreator.writeImage(out, image)
            }
            dngCreator.close()
        }
        return name
    }

    fun closeCamera() {
        orientationListener.disable()
        if (isRecording) {
            try { mediaRecorder?.stop() } catch (_: Exception) {}
            mediaRecorder?.release()
            mediaRecorder = null
            isRecording = false
        }
        captureSession?.close()
        captureSession = null
        cameraDevice?.close()
        cameraDevice = null
        jpegImageReader?.close()
        rawImageReader?.close()
        shutterSound.release()
        stopBackgroundThread()
    }
}
