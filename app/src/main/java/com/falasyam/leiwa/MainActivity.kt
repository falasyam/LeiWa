package com.falasyam.leiwa

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import android.view.TextureView
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import com.falasyam.leiwa.camera.Camera2Manager
import com.falasyam.leiwa.data.SettingsRepository
import kotlinx.coroutines.launch
import com.falasyam.leiwa.camera.ImageAnalyzer
import com.falasyam.leiwa.model.CameraMode
import com.falasyam.leiwa.model.CameraUiState
import com.falasyam.leiwa.sensor.HorizonLevelSensor
import com.falasyam.leiwa.ui.screens.AboutScreen
import com.falasyam.leiwa.model.CameraLensFacing
import com.falasyam.leiwa.model.CameraRecipe
import com.falasyam.leiwa.model.IntervalTimerOption
import com.falasyam.leiwa.model.SelfTimerOption
import com.falasyam.leiwa.ui.screens.CameraScreen
import android.net.Uri
import com.falasyam.leiwa.ui.screens.DarkroomEditorScreen
import com.falasyam.leiwa.ui.screens.GalleryScreen
import com.falasyam.leiwa.ui.screens.SettingsScreen
import com.falasyam.leiwa.ui.theme.LeicaCameraTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var cameraManager: Camera2Manager
    private lateinit var horizonSensor: HorizonLevelSensor
    private var activeTextureView: TextureView? = null
    private var volumeShutterAction: (() -> Unit)? = null
    private var volumeShutterEnabledFlag: Boolean = true

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (volumeShutterEnabledFlag && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            volumeShutterAction?.invoke()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.falasyam.leiwa.util.CrashLogger.install(this)

        setContent {
            LeicaCameraTheme {
                val settingsRepo = remember { SettingsRepository(this@MainActivity) }
                val coroutineScope = rememberCoroutineScope()
                val initialModeName = intent?.getStringExtra("leiwa_mode")
                val initialMode = CameraMode.entries.find { it.name == initialModeName } ?: CameraMode.FOTO
                var uiState by remember { mutableStateOf(CameraUiState(currentMode = initialMode)) }

                LaunchedEffect(Unit) {
                    settingsRepo.customRecipesFlow.collect { savedRecipes ->
                        uiState = uiState.copy(customRecipes = savedRecipes)
                    }
                }
                var appliedDefaults by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    settingsRepo.settingsFlow.collect { savedSettings ->
                        volumeShutterEnabledFlag = savedSettings.volumeShutterEnabled
                        if (!appliedDefaults) {
                            appliedDefaults = true
                            uiState = uiState.copy(
                                settings = savedSettings,
                                activeLook = savedSettings.defaultLook,
                                activeLens = savedSettings.defaultLens
                            )
                        } else {
                            uiState = uiState.copy(settings = savedSettings)
                        }
                    }
                }
                var currentScreen by remember { mutableStateOf("camera") }
                var editingUri by remember { mutableStateOf<Uri?>(null) }
                var latestThumbnail by remember { mutableStateOf<android.graphics.Bitmap?>(null) }

                LaunchedEffect(Unit) {
                    val thumb = withContext(Dispatchers.IO) {
                        try {
                            val proj = arrayOf(
                                android.provider.MediaStore.Images.Media._ID,
                                android.provider.MediaStore.Images.Media.DATE_ADDED
                            )
                            val sort = "${android.provider.MediaStore.Images.Media.DATE_ADDED} DESC"
                            contentResolver.query(
                                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                proj,
                                "${android.provider.MediaStore.Images.Media.RELATIVE_PATH} LIKE ?",
                                arrayOf("%LeicaCam%"),
                                sort
                            )?.use { c ->
                                if (c.moveToFirst()) {
                                    val id = c.getLong(0)
                                    val uri = android.content.ContentUris.withAppendedId(
                                        android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                        id
                                    )
                                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                                        contentResolver.loadThumbnail(uri, android.util.Size(128, 128), null)
                                    } else null
                                } else null
                            }
                        } catch (_: Exception) {
                            null
                        }
                    }
                    if (thumb != null && latestThumbnail == null) {
                        latestThumbnail = thumb
                    }
                }

                LaunchedEffect(uiState.lastCapturedInfo) {
                    if (uiState.lastCapturedInfo != null) {
                        delay(2200)
                        uiState = uiState.copy(lastCapturedInfo = null)
                    }
                }

                remember {
                    cameraManager = Camera2Manager(
                        context = this@MainActivity,
                        onStatusMessage = { msg ->
                            runOnUiThread {
                                uiState = uiState.copy(lastCapturedInfo = msg)
                            }
                        },
                        onCapabilitiesReady = { profiles, diagnostics ->
                            uiState = uiState.copy(
                                supportedVideoProfiles = profiles,
                                sensorDiagnostics = diagnostics
                            )
                        },
                        onThumbnailUpdated = { thumb ->
                            latestThumbnail = thumb
                        }
                    )
                    horizonSensor = HorizonLevelSensor(this@MainActivity) { angle, _, isLevel ->
                        uiState = uiState.copy(horizonAngleDegrees = angle, isHorizonLevel = isLevel)
                    }
                    true
                }

                LaunchedEffect(Unit) {
                    horizonSensor.start()
                }

                // Live Frame Analysis loop (Histogram, Focus Peaking, Zebra)
                LaunchedEffect(
                    currentScreen,
                    uiState.settings.liveHistogramEnabled,
                    uiState.settings.focusPeakingEnabled,
                    uiState.settings.zebraPatternEnabled
                ) {
                    while (currentScreen == "camera") {
                        delay(280)
                        val tv = activeTextureView
                        val s = uiState.settings
                        if (tv != null && tv.isAvailable && (s.liveHistogramEnabled || s.focusPeakingEnabled || s.zebraPatternEnabled)) {
                            val bmp = tv.getBitmap(160, 120)
                            if (bmp != null) {
                                val res = withContext(Dispatchers.Default) {
                                    ImageAnalyzer.analyzeFrame(
                                        bitmap = bmp,
                                        computeHistogram = s.liveHistogramEnabled,
                                        computePeaking = s.focusPeakingEnabled,
                                        computeZebra = s.zebraPatternEnabled
                                    )
                                }
                                bmp.recycle()
                                uiState = uiState.copy(
                                    histogramBins = res.histogramBins,
                                    histogramRedBins = res.redBins,
                                    histogramGreenBins = res.greenBins,
                                    histogramBlueBins = res.blueBins,
                                    focusPeakingPoints = res.peakingPoints,
                                    zebraBlocks = res.zebraBlocks
                                )
                            }
                        }
                    }
                }

                // Burst Shot Shooting Loop
                LaunchedEffect(uiState.isBursting) {
                    if (uiState.isBursting) {
                        var count = 0
                        while (uiState.isBursting && count < 20) {
                            count++
                            if (uiState.settings.shutterSoundEnabled) com.falasyam.leiwa.camera.audio.LeicaShutterSoundPlayer.play(uiState.settings.leicaShutterSoundType)
                                cameraManager.capturePhoto(
                                look = uiState.activeLook,
                                lens = uiState.activeLens,
                                format = uiState.settings.captureFormat,
                                isManual = uiState.isManualMode,
                                iso = uiState.iso,
                                shutterDenominator = uiState.shutterSpeedDenominator,
                                focusDistance = uiState.focusDistance,
                                whiteBalanceKelvin = uiState.whiteBalanceKelvin,
                                bracketingEnabled = false,
                                applyPortraitBokeh = false,
                                portraitAperture = uiState.portraitAperture,
                                isNightMode = false,
                                classicVignette = uiState.settings.classicVignette,
                                filmGrainEnabled = uiState.settings.filmGrainEnabled,
                                customLutUri = uiState.settings.customLutUri,
                                    aspectRatio = uiState.settings.aspectRatio,
                                    meteringMode = uiState.settings.meteringMode,
                                    longExposureSeconds = uiState.longExposureSeconds,
                                watermarkEnabled = uiState.settings.leicaWatermarkEnabled,
                                watermarkStyle = uiState.settings.watermarkStyle,
                                watermarkSignature = uiState.settings.watermarkSignature,
                                shutterSoundEnabled = uiState.settings.shutterSoundEnabled,
                                geotaggingEnabled = uiState.settings.geotaggingEnabled,
                                onSaved = { info ->
                                    runOnUiThread { uiState = uiState.copy(burstShotCount = count, lastCapturedInfo = "Burst #$count: $info") }
                                }
                            )
                            delay(250L)
                        }
                        uiState = uiState.copy(isBursting = false)
                    }
                }

                // Interval Time-Lapse Shooting Loop
                LaunchedEffect(uiState.intervalRunning, uiState.settings.intervalTimer) {
                    val sec = uiState.settings.intervalTimer.seconds
                    if (uiState.intervalRunning && sec > 0) {
                        while (uiState.intervalRunning) {
                            if (uiState.settings.shutterSoundEnabled) com.falasyam.leiwa.camera.audio.LeicaShutterSoundPlayer.play(uiState.settings.leicaShutterSoundType)
                                cameraManager.capturePhoto(
                                look = uiState.activeLook,
                                lens = uiState.activeLens,
                                format = uiState.settings.captureFormat,
                                isManual = uiState.isManualMode,
                                iso = uiState.iso,
                                shutterDenominator = uiState.shutterSpeedDenominator,
                                focusDistance = uiState.focusDistance,
                                whiteBalanceKelvin = uiState.whiteBalanceKelvin,
                                bracketingEnabled = false,
                                applyPortraitBokeh = uiState.currentMode == CameraMode.POTRET && uiState.settings.bokehSimulation,
                                portraitAperture = uiState.portraitAperture,
                                isNightMode = uiState.currentMode == CameraMode.MALAM,
                                classicVignette = uiState.settings.classicVignette,
                                filmGrainEnabled = uiState.settings.filmGrainEnabled,
                                customLutUri = uiState.settings.customLutUri,
                                    aspectRatio = uiState.settings.aspectRatio,
                                    meteringMode = uiState.settings.meteringMode,
                                    longExposureSeconds = uiState.longExposureSeconds,
                                watermarkEnabled = uiState.settings.leicaWatermarkEnabled,
                                watermarkStyle = uiState.settings.watermarkStyle,
                                watermarkSignature = uiState.settings.watermarkSignature,
                                shutterSoundEnabled = uiState.settings.shutterSoundEnabled,
                                geotaggingEnabled = uiState.settings.geotaggingEnabled,
                                onSaved = { info ->
                                    runOnUiThread {
                                        uiState = uiState.copy(
                                            lastCapturedInfo = "TL #${uiState.intervalShotCount + 1}: $info",
                                            intervalShotCount = uiState.intervalShotCount + 1
                                        )
                                    }
                                }
                            )
                            delay(sec * 1000L)
                        }
                    }
                }

                // Self-Timer Countdown Loop
                LaunchedEffect(uiState.timerCountdown) {
                    if (uiState.timerCountdown > 0) {
                        delay(1000)
                        val next = uiState.timerCountdown - 1
                        uiState = uiState.copy(timerCountdown = next)
                        if (next == 0) {
                            if (uiState.settings.shutterSoundEnabled) com.falasyam.leiwa.camera.audio.LeicaShutterSoundPlayer.play(uiState.settings.leicaShutterSoundType)
                                cameraManager.capturePhoto(
                                look = uiState.activeLook,
                                lens = uiState.activeLens,
                                format = uiState.settings.captureFormat,
                                isManual = uiState.isManualMode,
                                iso = uiState.iso,
                                shutterDenominator = uiState.shutterSpeedDenominator,
                                focusDistance = uiState.focusDistance,
                                whiteBalanceKelvin = uiState.whiteBalanceKelvin,
                                bracketingEnabled = uiState.bracketingEnabled,
                                applyPortraitBokeh = uiState.currentMode == CameraMode.POTRET && uiState.settings.bokehSimulation,
                                portraitAperture = uiState.portraitAperture,
                                isNightMode = uiState.currentMode == CameraMode.MALAM,
                                classicVignette = uiState.settings.classicVignette,
                                filmGrainEnabled = uiState.settings.filmGrainEnabled,
                                    customLutUri = uiState.settings.customLutUri,
                                    aspectRatio = uiState.settings.aspectRatio,
                                    meteringMode = uiState.settings.meteringMode,
                                    longExposureSeconds = uiState.longExposureSeconds,
                                watermarkEnabled = uiState.settings.leicaWatermarkEnabled,
                                    watermarkStyle = uiState.settings.watermarkStyle,
                                    watermarkSignature = uiState.settings.watermarkSignature,
                                shutterSoundEnabled = uiState.settings.shutterSoundEnabled,
                                geotaggingEnabled = uiState.settings.geotaggingEnabled,
                                onSaved = { info ->
                                    runOnUiThread { uiState = uiState.copy(lastCapturedInfo = info) }
                                }
                            )
                        }
                    }
                }

                // Video Recording Timer & Live Audio Meter
                LaunchedEffect(uiState.isRecordingVideo) {
                    var elapsedMs = 0L
                    while (uiState.isRecordingVideo) {
                        delay(150)
                        elapsedMs += 150
                        uiState = uiState.copy(
                            recordingSeconds = (elapsedMs / 1000).toInt(),
                            audioLevel = cameraManager.getLiveAudioLevel()
                        )
                    }
                }

                var hasCameraPermission by remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    )
                }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { perms ->
                    hasCameraPermission = perms[Manifest.permission.CAMERA] == true
                }

                LaunchedEffect(Unit) {
                    if (!hasCameraPermission) {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.CAMERA,
                                Manifest.permission.RECORD_AUDIO,
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                }

                when (currentScreen) {
                    "camera" -> CameraScreen(
                        state = uiState,
                        onTextureViewReady = { tv ->
                            activeTextureView = tv
                            if (hasCameraPermission && ::cameraManager.isInitialized) {
                                cameraManager.openCamera(tv)
                            }
                        },
                        onModeSelected = { mode ->
                            val isManual = mode == CameraMode.PRO
                            if (!isManual) cameraManager.setManualWbActive(false)
                            uiState = uiState.copy(currentMode = mode, isManualMode = isManual)
                            cameraManager.applyManualParameters(
                                isManual = isManual,
                                iso = uiState.iso,
                                shutterDenominator = uiState.shutterSpeedDenominator,
                                ev = uiState.exposureCompensation,
                                focusDistance = uiState.focusDistance,
                                whiteBalanceKelvin = uiState.whiteBalanceKelvin,
                                zoomRatio = uiState.activeLens.zoomRatio,
                                flashEnabled = uiState.flashEnabled,
                                meteringMode = uiState.settings.meteringMode,
                                longExposureSeconds = uiState.longExposureSeconds
                            )
                        },
                        onLookSelected = { look -> uiState = uiState.copy(activeLook = look) },
                        onLensSelected = { lens ->
                            uiState = uiState.copy(activeLens = lens)
                            cameraManager.applyManualParameters(
                                isManual = uiState.isManualMode,
                                iso = uiState.iso,
                                shutterDenominator = uiState.shutterSpeedDenominator,
                                ev = uiState.exposureCompensation,
                                focusDistance = uiState.focusDistance,
                                whiteBalanceKelvin = uiState.whiteBalanceKelvin,
                                zoomRatio = lens.zoomRatio,
                                flashEnabled = uiState.flashEnabled
                            )
                        },
                        onIsoChanged = { iso ->
                            uiState = uiState.copy(iso = iso)
                            cameraManager.applyManualParameters(
                                isManual = true,
                                iso = iso,
                                shutterDenominator = uiState.shutterSpeedDenominator,
                                ev = uiState.exposureCompensation,
                                focusDistance = uiState.focusDistance,
                                whiteBalanceKelvin = uiState.whiteBalanceKelvin,
                                zoomRatio = uiState.activeLens.zoomRatio,
                                flashEnabled = uiState.flashEnabled
                            )
                        },
                        onShutterChanged = { ss ->
                            uiState = uiState.copy(shutterSpeedDenominator = ss)
                            cameraManager.applyManualParameters(
                                isManual = true,
                                iso = uiState.iso,
                                shutterDenominator = ss,
                                ev = uiState.exposureCompensation,
                                focusDistance = uiState.focusDistance,
                                whiteBalanceKelvin = uiState.whiteBalanceKelvin,
                                zoomRatio = uiState.activeLens.zoomRatio,
                                flashEnabled = uiState.flashEnabled
                            )
                        },
                        onEvChanged = { ev -> uiState = uiState.copy(exposureCompensation = ev) },
                        onFocusChanged = { focus -> uiState = uiState.copy(focusDistance = focus) },
                        onPortraitApertureChanged = { ap -> uiState = uiState.copy(portraitAperture = ap) },
                        onToggleFlash = {
                            val next = !uiState.flashEnabled
                            uiState = uiState.copy(flashEnabled = next)
                            cameraManager.applyManualParameters(
                                isManual = uiState.isManualMode,
                                iso = uiState.iso,
                                shutterDenominator = uiState.shutterSpeedDenominator,
                                ev = uiState.exposureCompensation,
                                focusDistance = uiState.focusDistance,
                                whiteBalanceKelvin = uiState.whiteBalanceKelvin,
                                zoomRatio = uiState.activeLens.zoomRatio,
                                flashEnabled = next
                            )
                        },
                        onShutterClick = {
                            if (uiState.currentMode == CameraMode.VIDEO) {
                                if (uiState.isRecordingVideo) {
                                    cameraManager.stopVideoRecording(uiState.settings.shutterSoundEnabled) { info ->
                                        runOnUiThread {
                                            uiState = uiState.copy(isRecordingVideo = false, recordingSeconds = 0, lastCapturedInfo = info)
                                        }
                                    }
                                } else {
                                    cameraManager.startVideoRecording(
                                        resolution = uiState.settings.videoResolution,
                                        eisEnabled = uiState.settings.videoEisEnabled,
                                        useExternalMic = uiState.settings.useExternalMic,
                                        audioGain = uiState.settings.audioGain,
                                        videoWidth = uiState.settings.selectedVideoWidth,
                                        videoHeight = uiState.settings.selectedVideoHeight,
                                        videoFps = uiState.settings.selectedVideoFps,
                                        videoSlowShutter = uiState.settings.videoSlowShutter,
                                        slowMotionEnabled = uiState.settings.slowMotionEnabled,
                                        videoBitrate = uiState.supportedVideoProfiles.find {
                                            it.width == uiState.settings.selectedVideoWidth &&
                                            it.height == uiState.settings.selectedVideoHeight &&
                                            it.fps == uiState.settings.selectedVideoFps
                                        }?.bitrate ?: 38_000_000,
                                        shutterSoundEnabled = uiState.settings.shutterSoundEnabled,
                                        onStarted = {
                                            uiState = uiState.copy(isRecordingVideo = true, recordingSeconds = 0)
                                        },
                                        onError = { err ->
                                            uiState = uiState.copy(lastCapturedInfo = err)
                                        }
                                    )
                                }
                            } else if (uiState.selfTimer != SelfTimerOption.OFF && uiState.timerCountdown == 0) {
                                uiState = uiState.copy(timerCountdown = uiState.selfTimer.seconds)
                            } else if (uiState.lensFacing == CameraLensFacing.FRONT && uiState.flashEnabled) {
                                coroutineScope.launch {
                                    uiState = uiState.copy(isFrontFlashActive = true)
                                    delay(350L)
                                    if (uiState.settings.shutterSoundEnabled) com.falasyam.leiwa.camera.audio.LeicaShutterSoundPlayer.play(uiState.settings.leicaShutterSoundType)
                                cameraManager.capturePhoto(
                                        look = uiState.activeLook,
                                        lens = uiState.activeLens,
                                        format = uiState.settings.captureFormat,
                                        isManual = uiState.isManualMode,
                                        iso = uiState.iso,
                                        shutterDenominator = uiState.shutterSpeedDenominator,
                                        focusDistance = uiState.focusDistance,
                                        whiteBalanceKelvin = uiState.whiteBalanceKelvin,
                                        bracketingEnabled = uiState.bracketingEnabled,
                                        applyPortraitBokeh = uiState.currentMode == CameraMode.POTRET && uiState.settings.bokehSimulation,
                                        portraitAperture = uiState.portraitAperture,
                                        isNightMode = uiState.currentMode == CameraMode.MALAM,
                                        classicVignette = uiState.settings.classicVignette,
                                        filmGrainEnabled = uiState.settings.filmGrainEnabled,
                                        customLutUri = uiState.settings.customLutUri,
                                        aspectRatio = uiState.settings.aspectRatio,
                                        meteringMode = uiState.settings.meteringMode,
                                        longExposureSeconds = uiState.longExposureSeconds,
                                        watermarkEnabled = uiState.settings.leicaWatermarkEnabled,
                                        watermarkStyle = uiState.settings.watermarkStyle,
                                        watermarkSignature = uiState.settings.watermarkSignature,
                                        shutterSoundEnabled = uiState.settings.shutterSoundEnabled,
                                        geotaggingEnabled = uiState.settings.geotaggingEnabled,
                                        onSaved = { info -> runOnUiThread { uiState = uiState.copy(lastCapturedInfo = info, isFrontFlashActive = false) } }
                                    )
                                }
                            } else {
                                if (uiState.settings.shutterSoundEnabled) com.falasyam.leiwa.camera.audio.LeicaShutterSoundPlayer.play(uiState.settings.leicaShutterSoundType)
                                cameraManager.capturePhoto(
                                    look = uiState.activeLook,
                                    lens = uiState.activeLens,
                                    format = uiState.settings.captureFormat,
                                    isManual = uiState.isManualMode,
                                    iso = uiState.iso,
                                    shutterDenominator = uiState.shutterSpeedDenominator,
                                    focusDistance = uiState.focusDistance,
                                    whiteBalanceKelvin = uiState.whiteBalanceKelvin,
                                    bracketingEnabled = uiState.bracketingEnabled,
                                    applyPortraitBokeh = uiState.currentMode == CameraMode.POTRET && uiState.settings.bokehSimulation,
                                    portraitAperture = uiState.portraitAperture,
                                    isNightMode = uiState.currentMode == CameraMode.MALAM,
                                    classicVignette = uiState.settings.classicVignette,
                                    filmGrainEnabled = uiState.settings.filmGrainEnabled,
                                    customLutUri = uiState.settings.customLutUri,
                                    aspectRatio = uiState.settings.aspectRatio,
                                    meteringMode = uiState.settings.meteringMode,
                                    longExposureSeconds = uiState.longExposureSeconds,
                                    watermarkEnabled = uiState.settings.leicaWatermarkEnabled,
                                    watermarkStyle = uiState.settings.watermarkStyle,
                                    watermarkSignature = uiState.settings.watermarkSignature,
                                    watermarkFrameColor = uiState.settings.watermarkFrameColor,
                                    watermarkPosition = uiState.settings.watermarkPosition,
                                    watermarkFontStyle = uiState.settings.watermarkFontStyle,
                                    toneCurveEnabled = uiState.settings.toneCurveEnabled,
                                    vintageHalationEnabled = uiState.settings.vintageHalationEnabled,
                                    vintageSwirlyBokehEnabled = uiState.settings.vintageSwirlyBokehEnabled,
                                    lensDistortionCorrection = uiState.settings.lensDistortionCorrection,
                                    shutterSoundEnabled = uiState.settings.shutterSoundEnabled,
                                    geotaggingEnabled = uiState.settings.geotaggingEnabled,
                                    onSaved = { info ->
                                        runOnUiThread {
                                            uiState = uiState.copy(lastCapturedInfo = info)
                                        }
                                    }
                                )
                            }
                        },
                        onOpenSettings = { currentScreen = "settings" },
                        onOpenGallery = { currentScreen = "gallery" },
                        onSwitchLensFacing = {
                            val next = when (uiState.lensFacing) {
                                CameraLensFacing.BACK_MAIN -> CameraLensFacing.BACK_ULTRAWIDE
                                CameraLensFacing.BACK_ULTRAWIDE -> CameraLensFacing.FRONT
                                CameraLensFacing.FRONT -> CameraLensFacing.BACK_MAIN
                            }
                            uiState = uiState.copy(lensFacing = next, zoomRatio = 1.0f)
                            activeTextureView?.let { tv -> cameraManager.openCamera(tv, next) }
                        },
                        onWbChanged = { kelvin ->
                            cameraManager.setManualWbActive(true)
                            uiState = uiState.copy(whiteBalanceKelvin = kelvin)
                            cameraManager.applyManualParameters(
                                isManual = true,
                                iso = uiState.iso,
                                shutterDenominator = uiState.shutterSpeedDenominator,
                                ev = uiState.exposureCompensation,
                                focusDistance = uiState.focusDistance,
                                whiteBalanceKelvin = kelvin,
                                zoomRatio = uiState.activeLens.zoomRatio,
                                flashEnabled = uiState.flashEnabled,
                                meteringMode = uiState.settings.meteringMode,
                                longExposureSeconds = uiState.longExposureSeconds
                            )
                        },
                        onToggleBkt = {
                            uiState = uiState.copy(bracketingEnabled = !uiState.bracketingEnabled)
                        },
                        onCycleTimer = {
                            val next = when (uiState.selfTimer) {
                                SelfTimerOption.OFF -> SelfTimerOption.SEC_3
                                SelfTimerOption.SEC_3 -> SelfTimerOption.SEC_10
                                SelfTimerOption.SEC_10 -> SelfTimerOption.OFF
                            }
                            uiState = uiState.copy(selfTimer = next)
                        },
                        onTapToFocus = { nx, ny ->
                            val lock = !uiState.aeLocked
                            uiState = uiState.copy(focusPoint = Pair(nx, ny), aeLocked = lock)
                            cameraManager.tapToFocus(nx, ny, lock)
                        },
                        onApplyRecipe = { recipe ->
                            uiState = uiState.copy(
                                activeLook = recipe.look,
                                iso = recipe.iso,
                                shutterSpeedDenominator = recipe.shutterDenominator,
                                whiteBalanceKelvin = recipe.wbKelvin,
                                settings = uiState.settings.copy(
                                    filmGrainEnabled = recipe.grainEnabled,
                                    classicVignette = recipe.vignetteEnabled,
                                    viewfinderGrainEnabled = recipe.grainEnabled,
                                    viewfinderVignetteEnabled = recipe.vignetteEnabled
                                )
                            )
                        },
                        onToggleInterval = {
                            val next = !uiState.intervalRunning
                            uiState = uiState.copy(intervalRunning = next, intervalShotCount = if (next) 0 else uiState.intervalShotCount)
                        },
                        onBurstStart = {
                            uiState = uiState.copy(isBursting = true, burstShotCount = 0)
                        },
                        onBurstStop = {
                            uiState = uiState.copy(isBursting = false)
                        },
                        onDeleteRecipe = { target ->
                            val updated = uiState.customRecipes.filterNot { it.id == target.id }
                            uiState = uiState.copy(customRecipes = updated, lastCapturedInfo = "Recipe dihapus: ${target.name}")
                            coroutineScope.launch { settingsRepo.saveCustomRecipes(updated) }
                        },
                        onRenameRecipe = { target, newName ->
                            val updated = uiState.customRecipes.map { if (it.id == target.id) it.copy(name = newName) else it }
                            uiState = uiState.copy(customRecipes = updated, lastCapturedInfo = "Recipe diubah: $newName")
                            coroutineScope.launch { settingsRepo.saveCustomRecipes(updated) }
                        },
                        onLongExposureChange = { sec ->
                            uiState = uiState.copy(longExposureSeconds = sec, isManualMode = true)
                        },
                        onLockAeAfAtPoint = { nx, ny ->
                            cameraManager.lockAeAfAtPoint(nx, ny)
                            uiState = uiState.copy(isAeAfLocked = true, aeAfLockNormX = nx, aeAfLockNormY = ny, lastCapturedInfo = "AE/AF Terkunci di titik")
                        },
                        onToggleAeAfLock = {
                            val next = !uiState.isAeAfLocked
                            cameraManager.setAeAfLock(next)
                            uiState = uiState.copy(isAeAfLocked = next, lastCapturedInfo = if (next) "AE/AF Terkunci" else "AE/AF Dibuka")
                        },
                        onMeteringChange = { m ->
                            val updated = uiState.settings.copy(meteringMode = m)
                            uiState = uiState.copy(settings = updated)
                            coroutineScope.launch { settingsRepo.saveSettings(updated) }
                        },
                        onGlSurfaceReady = { surfaceTexture ->
                            cameraManager.setGlSurfaceTexture(surfaceTexture)
                            uiState = uiState.copy(
                                supportedVideoProfiles = cameraManager.getSupportedVideoProfiles(),
                                sensorDiagnostics = cameraManager.getSensorDiagnostics()
                            )
                        },
                        onAspectRatioChange = { ratio ->
                            val updated = uiState.settings.copy(aspectRatio = ratio)
                            uiState = uiState.copy(settings = updated)
                            coroutineScope.launch { settingsRepo.saveSettings(updated) }
                        },
                        onTextureViewSizeChanged = { tv, w, h ->
                            if (::cameraManager.isInitialized) {
                                cameraManager.configurePreviewTransform(tv, w, h)
                            }
                        },
                        onVideoProfileSelected = { profile ->
                            val updated = uiState.settings.copy(
                                videoResolution = if (profile.width >= 3840) com.falasyam.leiwa.model.VideoResolution.UHD_4K
                                else com.falasyam.leiwa.model.VideoResolution.FHD_1080P,
                                selectedVideoWidth = profile.width,
                                selectedVideoHeight = profile.height,
                                selectedVideoFps = profile.fps
                            )
                            uiState = uiState.copy(settings = updated, lastCapturedInfo = "Video: ${profile.label}")
                            coroutineScope.launch { settingsRepo.saveSettings(updated) }
                        },
                        latestThumbnail = latestThumbnail,
                        onSaveRecipe = { recipeName ->
                            val newRecipe = CameraRecipe(
                                id = "custom_${System.currentTimeMillis()}",
                                name = recipeName,
                                look = uiState.activeLook,
                                iso = uiState.iso,
                                shutterDenominator = uiState.shutterSpeedDenominator,
                                wbKelvin = uiState.whiteBalanceKelvin,
                                grainEnabled = uiState.settings.filmGrainEnabled,
                                vignetteEnabled = uiState.settings.classicVignette
                            )
                            val updated = uiState.customRecipes + newRecipe
                            uiState = uiState.copy(customRecipes = updated, lastCapturedInfo = "Recipe disimpan: $recipeName")
                            coroutineScope.launch { settingsRepo.saveCustomRecipes(updated) }
                        },
                        onPinchZoom = { zoomFactor ->
                            val nextZoom = (uiState.zoomRatio * zoomFactor).coerceIn(1.0f, 5.0f)
                            uiState = uiState.copy(zoomRatio = nextZoom)
                            cameraManager.applyManualParameters(
                                isManual = uiState.isManualMode,
                                iso = uiState.iso,
                                shutterDenominator = uiState.shutterSpeedDenominator,
                                ev = uiState.exposureCompensation,
                                focusDistance = uiState.focusDistance,
                                whiteBalanceKelvin = uiState.whiteBalanceKelvin,
                                zoomRatio = nextZoom,
                                flashEnabled = uiState.flashEnabled
                            )
                        }
                    )

                    "settings" -> SettingsScreen(
                        settings = uiState.settings,
                        supportedVideoProfiles = uiState.supportedVideoProfiles,
                        onUpdateSettings = { updated ->
                            uiState = uiState.copy(settings = updated)
                            coroutineScope.launch { settingsRepo.saveSettings(updated) }
                        },
                        onBack = { currentScreen = "camera" },
                        onOpenAbout = { currentScreen = "about" }
                    )

                    "gallery" -> GalleryScreen(
                        onBack = { currentScreen = "camera" },
                        onEditPhoto = { uri ->
                            editingUri = uri
                            currentScreen = "darkroom"
                        }
                    )
                    "darkroom" -> editingUri?.let { uri ->
                        DarkroomEditorScreen(
                            imageUri = uri,
                            onBack = { currentScreen = "gallery" },
                            onSaved = { msg ->
                                uiState = uiState.copy(lastCapturedInfo = msg)
                                currentScreen = "gallery"
                            }
                        )
                    }
                    "about" -> AboutScreen(
                        onBack = { currentScreen = "settings" },
                        sensorDiagnostics = uiState.sensorDiagnostics,
                        onExportJson = { settingsRepo.exportToJson(uiState.settings, uiState.customRecipes) },
                        onImportJson = { jsonStr ->
                            coroutineScope.launch {
                                val (newSettings, newRecipes) = settingsRepo.importFromJson(jsonStr)
                                uiState = uiState.copy(
                                    settings = newSettings ?: uiState.settings,
                                    customRecipes = if (newRecipes.isNotEmpty()) newRecipes else uiState.customRecipes
                                )
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::horizonSensor.isInitialized) horizonSensor.stop()
        if (::cameraManager.isInitialized) cameraManager.closeCamera()
    }
}
