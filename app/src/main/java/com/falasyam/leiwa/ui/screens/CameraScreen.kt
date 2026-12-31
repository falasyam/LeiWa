package com.falasyam.leiwa.ui.screens

import android.graphics.Bitmap
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.os.Build
import android.view.OrientationEventListener
import android.view.TextureView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.falasyam.leiwa.camera.ColorGrading
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.falasyam.leiwa.model.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import com.falasyam.leiwa.ui.components.MechanicalDial
import com.falasyam.leiwa.ui.theme.*

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CameraScreen(
    state: CameraUiState,
    onTextureViewReady: (TextureView) -> Unit,
    onModeSelected: (CameraMode) -> Unit,
    onLookSelected: (LeitzLookProfile) -> Unit,
    onLensSelected: (LensSimulation) -> Unit,
    onIsoChanged: (Int) -> Unit,
    onShutterChanged: (Int) -> Unit,
    onEvChanged: (Int) -> Unit,
    onFocusChanged: (Float) -> Unit,
    onPortraitApertureChanged: (Float) -> Unit,
    onToggleFlash: () -> Unit,
    onShutterClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGallery: () -> Unit,
    onSwitchLensFacing: () -> Unit,
    onWbChanged: (Int) -> Unit,
    onToggleBkt: () -> Unit,
    onCycleTimer: () -> Unit,
    onTapToFocus: (Float, Float) -> Unit,
    onPinchZoom: (Float) -> Unit,
    onApplyRecipe: (CameraRecipe) -> Unit = {},
    onSaveRecipe: (String) -> Unit = {},
    onDeleteRecipe: (CameraRecipe) -> Unit = {},
    onRenameRecipe: (CameraRecipe, String) -> Unit = { _, _ -> },
    onToggleInterval: () -> Unit = {},
    onBurstStart: () -> Unit = {},
    onBurstStop: () -> Unit = {},
    onLongExposureChange: (Float) -> Unit = {},
    onMeteringChange: (com.falasyam.leiwa.model.MeteringMode) -> Unit = {},
    onToggleAeAfLock: () -> Unit = {},
    onLockAeAfAtPoint: (Float, Float) -> Unit = { _, _ -> },
    onAspectRatioChange: (AspectRatioOption) -> Unit = {},
    onTextureViewSizeChanged: (TextureView, Int, Int) -> Unit = { _, _, _ -> },
    onVideoProfileSelected: (VideoProfileOption) -> Unit = {},
    latestThumbnail: Bitmap? = null,
    panoramaFrameCount: Int = 0,
    onPanoramaCaptureFrame: () -> Unit = {},
    onPanoramaStitch: () -> Unit = {},
    onPanoramaReset: () -> Unit = {},
    onToggleGrain: () -> Unit = {},
    onMonochromFilterChange: (MonochromOpticalFilter) -> Unit = {},
    onShareRecipe: (CameraRecipe) -> Unit = {},
    onLookIntensityChange: (Float) -> Unit = {},
    shutterBlink: Boolean = false,
    liveBokehPreview: Bitmap? = null,
    onBlackMistFilterChange: (BlackMistFilter) -> Unit = {},
    onStarFilterChange: (StarFilter) -> Unit = {},
    onTakumarFlareChange: (TakumarFlare) -> Unit = {},
    onBokehSignatureChange: (LeicaBokehSignature) -> Unit = {},
    onVideoSlowShutterChanged: (VideoSlowShutter) -> Unit = {},
    onToggleVideoCinematic: () -> Unit = {},
    onPhotoStyleChanged: (Float, Float, Float) -> Unit = { _, _, _ -> },
    onNightStackModeChange: (NightStackMode) -> Unit = {},
    onToggleWatermark: () -> Unit = {}
) {
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    var deviceUiRotation by remember { mutableStateOf(0f) }
    val animatedUiRotation by animateFloatAsState(
        targetValue = deviceUiRotation,
        animationSpec = tween(durationMillis = 220),
        label = "uiIconRotation"
    )
    DisposableEffect(context) {
        val listener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                val snapped = ((orientation + 45) / 90 * 90) % 360
                deviceUiRotation = when (snapped) {
                    90 -> -90f
                    180 -> 180f
                    270 -> 90f
                    else -> 0f
                }
            }
        }
        if (listener.canDetectOrientation()) listener.enable()
        onDispose { listener.disable() }
    }
    val isDeviceLandscape = kotlin.math.abs(deviceUiRotation) == 90f
    var managingRecipe by remember { mutableStateOf<CameraRecipe?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var showAspectMenu by remember { mutableStateOf(false) }
    var isAdjustingMf by remember { mutableStateOf(false) }
    var evSliderKey by remember { mutableStateOf(0) }
    var showFocusEv by remember { mutableStateOf(false) }
    var showCinemaScopeGuide by remember { mutableStateOf(false) }
    var rackFocusA by remember { mutableStateOf(0.15f) }
    var rackFocusB by remember { mutableStateOf(0.85f) }
    var rackAtB by remember { mutableStateOf(false) }
    var isPullingFocus by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(state.focusPoint, evSliderKey) {
        if (state.focusPoint != null) {
            showFocusEv = true
            delay(4500L)
            showFocusEv = false
        } else {
            showFocusEv = false
        }
    }

    val avgSceneLuma = remember(state.histogramBins) {
        val bins = state.histogramBins
        if (bins.isEmpty()) 0.5f else {
            var wSum = 0f
            var sum = 0f
            for (i in bins.indices) {
                val pos = i.toFloat() / (bins.size - 1).coerceAtLeast(1)
                wSum += bins[i] * pos
                sum += bins[i]
            }
            if (sum > 0.001f) wSum / sum else 0.5f
        }
    }
    val animatedFrameScale by animateFloatAsState(
        targetValue = (28f / state.activeLens.focalMm.coerceAtLeast(28)).coerceIn(0.32f, 1.0f),
        animationSpec = tween(durationMillis = 240),
        label = "framelineScale"
    )
    val shutterBlackoutAlpha by animateFloatAsState(
        targetValue = if (shutterBlink) 0.92f else 0f,
        animationSpec = tween(durationMillis = if (shutterBlink) 45 else 110),
        label = "shutterBlackout"
    )
    val blinkTransition = rememberInfiniteTransition(label = "highlightBlinkies")
    val blinkAlpha by blinkTransition.animateFloat(
        initialValue = 0.14f,
        targetValue = 0.56f,
        animationSpec = infiniteRepeatable(animation = tween(420), repeatMode = RepeatMode.Reverse),
        label = "blinkAlpha"
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LeicaBlack)
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(LeicaRed)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = when (state.currentMode) {
                        CameraMode.PRO -> "PRO"
                        CameraMode.VIDEO -> if (state.isRecordingVideo) "REC ${formatTime(state.recordingSeconds)}" else "LEITZ CINE"
                        CameraMode.LEITZ_LOOK -> "LEITZ LOOKS"
                        CameraMode.FASTSHOT -> "FASTSHOT"
                        CameraMode.POTRET -> "POTRET"
                        CameraMode.MALAM -> "MALAM (1/4s)"
                        CameraMode.PANORAMA -> "PANORAMA"
                        CameraMode.FOTO -> "LEICA M"
                    },
                    color = if (state.isRecordingVideo) LeicaRed else LeicaWhite,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    letterSpacing = 1.sp
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .border(1.dp, LeicaBorder, RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    val resLabel = when {
                        state.settings.selectedVideoHeight >= 2160 -> "4K"
                        state.settings.selectedVideoHeight >= 1440 -> "2K"
                        else -> "${state.settings.selectedVideoHeight}p"
                    }
                    Text(
                        text = if (state.currentMode == CameraMode.VIDEO) "$resLabel • ${state.settings.selectedVideoFps}fps" else state.settings.captureFormat.label,
                        color = LeicaGray,
                        fontSize = 10.sp
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    Text(
                        text = if (state.currentMode == CameraMode.VIDEO) {
                            if (isDeviceLandscape) "16:9" else "9:16"
                        } else state.settings.aspectRatio.label.split(" ").first(),
                        color = LeicaAmber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .graphicsLayer { rotationZ = animatedUiRotation }
                            .clip(RoundedCornerShape(4.dp))
                            .border(1.dp, LeicaBorder, RoundedCornerShape(4.dp))
                            .clickable(enabled = state.currentMode != CameraMode.VIDEO) { showAspectMenu = true }
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                    DropdownMenu(
                        expanded = showAspectMenu,
                        onDismissRequest = { showAspectMenu = false },
                        modifier = Modifier.background(LeicaSurface)
                    ) {
                        AspectRatioOption.entries.forEach { ratio ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        ratio.label,
                                        color = if (state.settings.aspectRatio == ratio) LeicaAmber else LeicaWhite,
                                        fontSize = 13.sp
                                    )
                                },
                                onClick = {
                                    showAspectMenu = false
                                    onAspectRatioChange(ratio)
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = {
                    if (state.settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCycleTimer()
                }, modifier = Modifier.size(36.dp).graphicsLayer { rotationZ = animatedUiRotation }) {
                    Icon(
                        imageVector = Icons.Default.Timer,
                        contentDescription = "Timer",
                        tint = if (state.selfTimer != SelfTimerOption.OFF) LeicaAmber else LeicaWhite
                    )
                }
                if (state.selfTimer != SelfTimerOption.OFF) {
                    Text(state.selfTimer.label, color = LeicaAmber, fontSize = 10.sp)
                }
                IconButton(onClick = onToggleFlash, modifier = Modifier.size(36.dp).graphicsLayer { rotationZ = animatedUiRotation }) {
                    Icon(
                        imageVector = if (state.flashEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                        contentDescription = "Flash",
                        tint = if (state.flashEnabled) LeicaAmber else LeicaWhite
                    )
                }
                IconButton(onClick = onOpenSettings, modifier = Modifier.size(36.dp).graphicsLayer { rotationZ = animatedUiRotation }) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Pengaturan",
                        tint = LeicaWhite
                    )
                }
            }
        }

        // Viewfinder Area
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (zoom != 1f) {
                            onPinchZoom(zoom)
                        }
                    }
                }
                .pointerInput(state.activeLook) {
                    var dragTotal = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dragTotal = 0f },
                        onHorizontalDrag = { _, dragAmount -> dragTotal += dragAmount },
                        onDragEnd = {
                            if (kotlin.math.abs(dragTotal) > 90f) {
                                val looks = LeitzLookProfile.entries
                                val cur = looks.indexOf(state.activeLook).coerceAtLeast(0)
                                val next = if (dragTotal < 0f) (cur + 1) % looks.size else (cur - 1 + looks.size) % looks.size
                                if (state.settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onLookSelected(looks[next])
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { offset ->
                            if (state.settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            val nx = (offset.x / size.width).coerceIn(0f, 1f)
                            val ny = (offset.y / size.height).coerceIn(0f, 1f)
                            onTapToFocus(nx, ny)
                        },
                        onLongPress = { offset ->
                            if (state.settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            val nx = (offset.x / size.width).coerceIn(0f, 1f)
                            val ny = (offset.y / size.height).coerceIn(0f, 1f)
                            onLockAeAfAtPoint(nx, ny)
                        }
                    )
                }
        ) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).also { tv ->
                        tv.surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(
                                surface: android.graphics.SurfaceTexture,
                                width: Int,
                                height: Int
                            ) {
                                onTextureViewReady(tv)
                            }
                            override fun onSurfaceTextureSizeChanged(
                                surface: android.graphics.SurfaceTexture,
                                width: Int,
                                height: Int
                            ) {
                                onTextureViewSizeChanged(tv, width, height)
                            }
                            override fun onSurfaceTextureDestroyed(surface: android.graphics.SurfaceTexture) = true
                            override fun onSurfaceTextureUpdated(surface: android.graphics.SurfaceTexture) {}
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
                update = { tv ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val cm = ColorGrading.buildColorMatrix(
                            state.activeLook,
                            state.settings.monochromFilter,
                            state.settings.monochromToning
                        )
                        if (state.settings.styleTone != 0f || state.settings.styleTonality != 0f || state.settings.styleTexture != 0f) {
                            val toneOff = state.settings.styleTone.coerceIn(-1f, 1f) * 26f
                            val warm = state.settings.styleTonality.coerceIn(-1f, 1f)
                            val texC = 1f + state.settings.styleTexture.coerceIn(-1f, 1f) * 0.18f
                            val texOff = (-0.5f * texC + 0.5f) * 255f
                            cm.postConcat(
                                android.graphics.ColorMatrix(
                                    floatArrayOf(
                                        texC * (1f + warm * 0.08f), 0f, 0f, 0f, texOff + toneOff,
                                        0f, texC, 0f, 0f, texOff + toneOff,
                                        0f, 0f, texC * (1f - warm * 0.08f), 0f, texOff + toneOff,
                                        0f, 0f, 0f, 1f, 0f
                                    )
                                )
                            )
                        }
                        if (state.settings.viewfinderToneCurveEnabled) {
                            val c = 1.08f
                            val t = (-0.5f * c + 0.5f) * 255f
                            cm.postConcat(
                                android.graphics.ColorMatrix(
                                    floatArrayOf(
                                        c, 0f, 0f, 0f, t,
                                        0f, c, 0f, 0f, t,
                                        0f, 0f, c, 0f, t,
                                        0f, 0f, 0f, 1f, 0f
                                    )
                                )
                            )
                        }
                        val filter = ColorMatrixColorFilter(cm)
                        tv.setRenderEffect(RenderEffect.createColorFilterEffect(filter))
                    }
                }
            )

            // Live Portrait Bokeh Preview Overlay (real-time soft outer blur, crisp center subject)
            if (state.currentMode == CameraMode.POTRET && state.settings.bokehSimulation && !state.settings.leicaMdModeEnabled && liveBokehPreview != null) {
                val strengthAlpha = ((8.0f - state.portraitAperture) / 7.05f).coerceIn(0.15f, 0.88f)
                Image(
                    bitmap = liveBokehPreview.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = strengthAlpha,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Overlays: Framelines, Dynamic Horizon Level, Focus Peaking, Zebra Pattern
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Live Viewfinder Black Mist & Halation Diffusion Preview
                if (state.settings.blackMistFilter != BlackMistFilter.OFF || state.settings.vintageHalationEnabled) {
                    val mistAlpha = when (state.settings.blackMistFilter) {
                        BlackMistFilter.HALF -> 0.14f
                        BlackMistFilter.QUARTER -> 0.08f
                        BlackMistFilter.OFF -> 0f
                    }
                    if (mistAlpha > 0f) {
                        drawRect(
                            color = Color(0xFFF6F2E8).copy(alpha = mistAlpha),
                            size = size
                        )
                    }
                    if (state.settings.vintageHalationEnabled) {
                        drawRect(
                            brush = androidx.compose.ui.graphics.Brush.radialGradient(
                                colors = listOf(Color(0xFFFF7A45).copy(alpha = 0.07f), Color.Transparent),
                                center = Offset(size.width / 2f, size.height * 0.45f),
                                radius = maxOf(size.width, size.height) * 0.65f
                            ),
                            size = size
                        )
                    }
                }

                // Real-time Viewfinder Vignette Overlay (toggleable in Settings)
                if (state.settings.viewfinderVignetteEnabled) {
                    val vRadius = maxOf(size.width, size.height) * 0.72f
                    drawRect(
                        brush = androidx.compose.ui.graphics.Brush.radialGradient(
                            colors = listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.55f)),
                            center = Offset(size.width / 2f, size.height / 2f),
                            radius = vRadius
                        ),
                        size = size
                    )
                }

                // Real-time Viewfinder Film Grain Overlay (toggleable in Settings)
                if (state.settings.viewfinderGrainEnabled) {
                    val step = 18.dp.toPx()
                    var gx = 0f
                    while (gx < size.width) {
                        var gy = 0f
                        while (gy < size.height) {
                            val hash = ((gx * 37f + gy * 17f).toInt() % 100)
                            if (hash in 0..18) {
                                drawCircle(
                                    color = if (hash % 2 == 0) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.10f),
                                    radius = 1.2f,
                                    center = Offset(gx, gy)
                                )
                            }
                            gy += step
                        }
                        gx += step
                    }
                }

                // Dynamic Grid Overlay (Rule of Thirds / Golden Ratio / Square)
                when (state.settings.gridOverlay) {
                    GridOverlayOption.RULE_OF_THIRDS -> {
                        val gc = Color.White.copy(alpha = 0.28f)
                        drawLine(gc, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), 1.dp.toPx())
                        drawLine(gc, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), 1.dp.toPx())
                        drawLine(gc, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), 1.dp.toPx())
                        drawLine(gc, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), 1.dp.toPx())
                    }
                    GridOverlayOption.GOLDEN_RATIO -> {
                        val gc = LeicaAmber.copy(alpha = 0.35f)
                        val p1 = 0.382f
                        val p2 = 0.618f
                        drawLine(gc, Offset(size.width * p1, 0f), Offset(size.width * p1, size.height), 1.dp.toPx())
                        drawLine(gc, Offset(size.width * p2, 0f), Offset(size.width * p2, size.height), 1.dp.toPx())
                        drawLine(gc, Offset(0f, size.height * p1), Offset(size.width, size.height * p1), 1.dp.toPx())
                        drawLine(gc, Offset(0f, size.height * p2), Offset(size.width, size.height * p2), 1.dp.toPx())
                    }
                    GridOverlayOption.SQUARE -> {
                        val side = minOf(size.width, size.height)
                        val left = (size.width - side) / 2f
                        val top = (size.height - side) / 2f
                        drawRect(Color.White.copy(alpha = 0.55f), Offset(left, top), Size(side, side), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                    }
                    GridOverlayOption.NONE -> {}
                }

                // 2-Axis Pitch Indicator dot (center cross)
                if (state.settings.horizonLevelEnabled) {
                    val pitchOffsetY = (state.pitchAngleDegrees * 2.2f).coerceIn(-60f, 60f)
                    val dotColor = if (state.isHorizonLevel) Color(0xFF34C759) else LeicaAmber
                    drawCircle(dotColor, radius = 4.dp.toPx(), center = Offset(size.width / 2f, size.height / 2f + pitchOffsetY))
                }

                // Blinking Highlight Warning Overlay (Blinkies for blown highlights)
                if (state.settings.zebraPatternEnabled) {
                    val block = 10.dp.toPx()
                    state.zebraBlocks.forEach { (nx, ny) ->
                        drawRect(
                            color = LeicaRed.copy(alpha = blinkAlpha),
                            topLeft = Offset(nx * size.width, ny * size.height),
                            size = Size(block, block)
                        )
                    }
                }

                // Focus Peaking Overlay (Red edge highlights)
                if (state.settings.focusPeakingEnabled) {
                    state.focusPeakingPoints.forEach { (nx, ny) ->
                        drawCircle(
                            color = LeicaRed.copy(alpha = 0.85f),
                            radius = 2.5f,
                            center = Offset(nx * size.width, ny * size.height)
                        )
                    }
                }

                // Framelines Leica M (Dimmed outside-frame preview + Parallax shift + Dual Brightlines)
                if (state.settings.framelinesEnabled) {
                    val baseMargin = 20.dp.toPx()
                    val parallaxShift = state.focusDistance.coerceIn(0f, 1f) * 8.dp.toPx()
                    // Leica Q3/M11 dimmed outside-frame border when cropping to 35/50/75/90mm
                    if (animatedFrameScale < 0.96f) {
                        val pW = (size.width - baseMargin * 2f) * animatedFrameScale
                        val pH = (size.height - baseMargin * 2f) * animatedFrameScale
                        val pLeft = ((size.width - pW) / 2f + parallaxShift * 0.5f).coerceIn(0f, size.width)
                        val pTop = ((size.height - pH) / 2f + parallaxShift * 0.5f).coerceIn(0f, size.height)
                        val pRight = (pLeft + pW).coerceIn(0f, size.width)
                        val pBottom = (pTop + pH).coerceIn(0f, size.height)
                        val dim = Color.Black.copy(alpha = 0.38f)
                        drawRect(dim, Offset(0f, 0f), Size(size.width, pTop))
                        drawRect(dim, Offset(0f, pBottom), Size(size.width, (size.height - pBottom).coerceAtLeast(0f)))
                        drawRect(dim, Offset(0f, pTop), Size(pLeft, (pBottom - pTop).coerceAtLeast(0f)))
                        drawRect(dim, Offset(pRight, pTop), Size((size.width - pRight).coerceAtLeast(0f), (pBottom - pTop).coerceAtLeast(0f)))
                    }
                    val pairs = listOf(
                        animatedFrameScale to 0.85f,
                        when (state.activeLens.focalMm) {
                            28 -> (28f / 90f) to 0.38f
                            35 -> (28f / 75f) to 0.38f
                            50 -> (28f / 90f) to 0.38f
                            else -> 0f to 0f
                        }
                    )
                    pairs.forEachIndexed { idx, (scale, alpha) ->
                        if (scale > 0.1f) {
                            val innerW = (size.width - baseMargin * 2f) * scale
                            val innerH = (size.height - baseMargin * 2f) * scale
                            val pOffset = if (idx == 0) parallaxShift * 0.5f else 0f
                            val left = (size.width - innerW) / 2f + pOffset
                            val top = (size.height - innerH) / 2f + pOffset
                            val right = left + innerW
                            val bottom = top + innerH
                            val len = (30.dp.toPx() * scale).coerceAtLeast(12.dp.toPx())
                            val color = if (idx == 0) Color.White.copy(alpha = alpha) else LeicaAmber.copy(alpha = alpha)
                            val strokeW = if (idx == 0) 2.dp.toPx() else 1.2.dp.toPx()
                            drawLine(color, Offset(left, top), Offset(left + len, top), strokeWidth = strokeW)
                            drawLine(color, Offset(left, top), Offset(left, top + len), strokeWidth = strokeW)
                            drawLine(color, Offset(right, top), Offset(right - len, top), strokeWidth = strokeW)
                            drawLine(color, Offset(right, top), Offset(right, top + len), strokeWidth = strokeW)
                            drawLine(color, Offset(left, bottom), Offset(left + len, bottom), strokeWidth = strokeW)
                            drawLine(color, Offset(left, bottom), Offset(left, bottom - len), strokeWidth = strokeW)
                            drawLine(color, Offset(right, bottom), Offset(right - len, bottom), strokeWidth = strokeW)
                            drawLine(color, Offset(right, bottom), Offset(right, bottom - len), strokeWidth = strokeW)
                        }
                    }
                }

                // Dynamic Horizon Level (Waterpass driven by accelerometer)
                if (state.settings.horizonLevelEnabled) {
                    val cy = size.height / 2f
                    val cx = size.width / 2f
                    val levelColor = if (state.isHorizonLevel) LeicaGreen else Color.White.copy(alpha = 0.7f)
                    rotate(degrees = -state.horizonAngleDegrees, pivot = Offset(cx, cy)) {
                        drawLine(levelColor, Offset(cx - 80.dp.toPx(), cy), Offset(cx - 18.dp.toPx(), cy), strokeWidth = 2.5f)
                        drawLine(levelColor, Offset(cx + 18.dp.toPx(), cy), Offset(cx + 80.dp.toPx(), cy), strokeWidth = 2.5f)
                    }
                    drawCircle(levelColor, radius = 3.dp.toPx(), center = Offset(cx, cy))
                }
            }

            // Exact Aspect Ratio Crop Mask (matches saved Photo aspectRatio or active Video resolution ratio)
            if (state.currentMode != CameraMode.PANORAMA && !state.settings.leicaMdModeEnabled) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val rawRatio = if (state.currentMode == CameraMode.VIDEO) {
                        val vw = state.settings.selectedVideoWidth.toFloat().coerceAtLeast(1f)
                        val vh = state.settings.selectedVideoHeight.toFloat().coerceAtLeast(1f)
                        vw / vh
                    } else {
                        state.settings.aspectRatio.ratio
                    }
                    // Because MainActivity is locked to portrait coordinates (width < height),
                    // the physical frame's long edge always lies along the Android vertical axis:
                    // - Held upright (portrait)  -> 2:3 / 3:4 / 9:16 (tall to your eyes)
                    // - Held sideways (landscape) -> 3:2 / 4:3 / 16:9 (wide to your eyes!)
                    val targetRatio = if (rawRatio == 1f) 1f else minOf(rawRatio, 1f / rawRatio)
                    val viewRatio = size.width / size.height.coerceAtLeast(1f)
                    val maskColor = Color.Black.copy(alpha = 0.88f)
                    val borderColor = Color.White.copy(alpha = 0.24f)
                    val strokeW = 1.dp.toPx()

                    if (targetRatio > viewRatio + 0.01f) {
                        // Letterbox top & bottom
                        val frameH = size.width / targetRatio
                        val barH = ((size.height - frameH) / 2f).coerceAtLeast(0f)
                        drawRect(maskColor, Offset(0f, 0f), Size(size.width, barH))
                        drawRect(maskColor, Offset(0f, size.height - barH), Size(size.width, barH))
                        drawLine(borderColor, Offset(0f, barH), Offset(size.width, barH), strokeWidth = strokeW)
                        drawLine(borderColor, Offset(0f, size.height - barH), Offset(size.width, size.height - barH), strokeWidth = strokeW)
                    } else if (targetRatio < viewRatio - 0.01f) {
                        // Pillarbox left & right
                        val frameW = size.height * targetRatio
                        val barW = ((size.width - frameW) / 2f).coerceAtLeast(0f)
                        drawRect(maskColor, Offset(0f, 0f), Size(barW, size.height))
                        drawRect(maskColor, Offset(size.width - barW, 0f), Size(barW, size.height))
                        drawLine(borderColor, Offset(barW, 0f), Offset(barW, size.height), strokeWidth = strokeW)
                        drawLine(borderColor, Offset(size.width - barW, 0f), Offset(size.width - barW, size.height), strokeWidth = strokeW)
                    }
                }
            }

            // 2.39:1 Cinemascope Guide Bars (VIDEO mode, adapts to portrait vs landscape rotation)
            if (state.currentMode == CameraMode.VIDEO && (showCinemaScopeGuide || state.settings.videoCinematicEnabled)) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val barColor = Color.Black.copy(alpha = 0.62f)
                    val lineColor = LeicaAmber.copy(alpha = 0.65f)
                    val strokeW = 1.dp.toPx()
                    if (isDeviceLandscape) {
                        // Phone held sideways in locked-portrait coordinates -> draw vertical bars left/right
                        val targetWidth = size.height / 2.39f
                        if (targetWidth < size.width) {
                            val barW = (size.width - targetWidth) / 2f
                            drawRect(barColor, Offset(0f, 0f), Size(barW, size.height))
                            drawRect(barColor, Offset(size.width - barW, 0f), Size(barW, size.height))
                            drawLine(lineColor, Offset(barW, 0f), Offset(barW, size.height), strokeWidth = strokeW)
                            drawLine(lineColor, Offset(size.width - barW, 0f), Offset(size.width - barW, size.height), strokeWidth = strokeW)
                        }
                    } else {
                        val targetHeight = size.width / 2.39f
                        if (targetHeight < size.height) {
                            val barH = (size.height - targetHeight) / 2f
                            drawRect(barColor, Offset(0f, 0f), Size(size.width, barH))
                            drawRect(barColor, Offset(0f, size.height - barH), Size(size.width, barH))
                            drawLine(lineColor, Offset(0f, barH), Offset(size.width, barH), strokeWidth = strokeW)
                            drawLine(lineColor, Offset(0f, size.height - barH), Offset(size.width, size.height - barH), strokeWidth = strokeW)
                        }
                    }
                }
            }

            // Tap-to-Focus Leica Square Indicator + Vertical EV Touch Slider
            state.focusPoint?.let { (nx, ny) ->
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val boxW = constraints.maxWidth.toFloat()
                    val boxH = constraints.maxHeight.toFloat()
                    val color = if (state.aeLocked) LeicaAmber else LeicaRed

                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val fx = nx * size.width
                        val fy = ny * size.height
                        val half = 26.dp.toPx()
                        drawRect(
                            color = color,
                            topLeft = Offset(fx - half, fy - half),
                            size = Size(half * 2, half * 2),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                        )
                        drawCircle(color = color, radius = 3.dp.toPx(), center = Offset(fx, fy))
                    }

                    if (showFocusEv && !state.settings.leicaMdModeEnabled) {
                        val evNormalized = ((state.exposureCompensation.coerceIn(-3, 3) + 3) / 6f)
                        val placeLeft = nx > 0.72f
                        val sliderOffsetX = with(androidx.compose.ui.platform.LocalDensity.current) {
                            ((nx * boxW) + (if (placeLeft) -54.dp.toPx() else 36.dp.toPx())).coerceIn(8.dp.toPx(), (boxW - 34.dp.toPx()).coerceAtLeast(8.dp.toPx())).toDp()
                        }
                        val sliderOffsetY = with(androidx.compose.ui.platform.LocalDensity.current) {
                            ((ny * boxH) - 62.dp.toPx()).coerceIn(12.dp.toPx(), (boxH - 136.dp.toPx()).coerceAtLeast(12.dp.toPx())).toDp()
                        }
                        var evAccum by remember(state.focusPoint) { mutableStateOf(0f) }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .offset(x = sliderOffsetX, y = sliderOffsetY)
                                .width(28.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black.copy(alpha = 0.50f))
                                .padding(vertical = 6.dp)
                                .pointerInput(state.focusPoint) {
                                    detectVerticalDragGestures(
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            evSliderKey++
                                            evAccum -= dragAmount
                                            val stepPx = 22f
                                            if (kotlin.math.abs(evAccum) >= stepPx) {
                                                val steps = (evAccum / stepPx).toInt()
                                                evAccum -= steps * stepPx
                                                val nextEv = (state.exposureCompensation + steps).coerceIn(-3, 3)
                                                if (nextEv != state.exposureCompensation) {
                                                    if (state.settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onEvChanged(nextEv)
                                                }
                                            }
                                        }
                                    )
                                }
                        ) {
                            Text(
                                text = if (state.exposureCompensation > 0) "+${state.exposureCompensation}" else "${state.exposureCompensation}",
                                color = LeicaAmber,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(78.dp)
                                    .background(Color.White.copy(alpha = 0.32f), RoundedCornerShape(1.dp))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WbSunny,
                                    contentDescription = "EV",
                                    tint = LeicaAmber,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .align(Alignment.BottomCenter)
                                        .offset(y = (-evNormalized * 62f).dp)
                                )
                            }
                        }
                    }
                }
            }

            // Top-Center non-overlapping stack (Auto Night, Burst, Audio Meter, Toast)
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp, start = 76.dp, end = 76.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if ((state.currentMode == CameraMode.FOTO || state.currentMode == CameraMode.LEITZ_LOOK || state.currentMode == CameraMode.FASTSHOT) &&
                    avgSceneLuma < 0.24f && !state.settings.leicaMdModeEnabled && !state.isBursting
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black.copy(alpha = 0.65f))
                            .border(1.dp, LeicaAmber.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                            .clickable { onModeSelected(CameraMode.MALAM) }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "☾ Saran: Mode Malam",
                            color = LeicaAmber,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                if (state.isBursting) {
                    Box(
                        modifier = Modifier
                            .background(LeicaRed, RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("BURST • ${state.burstShotCount}", color = LeicaWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (state.currentMode == CameraMode.VIDEO && state.isRecordingVideo) {
                    Row(
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("L/R", color = LeicaGray, fontSize = 10.sp)
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .width(84.dp)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(LeicaSurfaceVariant)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(state.audioLevel.coerceIn(0.05f, 1f))
                                    .background(if (state.audioLevel > 0.8f) LeicaRed else LeicaGreen)
                            )
                        }
                    }
                }
                state.lastCapturedInfo?.let { msg ->
                    Box(
                        modifier = Modifier
                            .background(LeicaSurface.copy(alpha = 0.92f), RoundedCornerShape(6.dp))
                            .border(1.dp, LeicaRed, RoundedCornerShape(6.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(msg, color = LeicaWhite, fontSize = 10.sp, maxLines = 1)
                    }
                }
            }

            // Self-Timer Countdown Overlay
            if (state.timerCountdown > 0) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${state.timerCountdown}",
                        color = LeicaWhite.copy(alpha = 0.9f),
                        fontSize = 86.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Screen Flash / Front Ring Light Overlay
            if (state.isFrontFlashActive) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFFFF4E0).copy(alpha = 0.92f))
                )
            }

            // Burst Shot Badge moved into TopCenter stack (prevents overlap)

            // Time-Lapse pill moved into TopStart stack (prevents overlap with exposure readout)


            // Mode Leica M-D (Pure Analog Shooting — Screen Off Preview)
            if (state.settings.leicaMdModeEnabled) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0A0A0A)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("LEICA M-D MODE", color = LeicaRed, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Spacer(Modifier.height(10.dp))
                        Text("ISO ${state.iso} • 1/${state.shutterSpeedDenominator}s", color = LeicaWhite, fontSize = 18.sp, fontWeight = FontWeight.Light)
                        Spacer(Modifier.height(6.dp))
                        Text("Layar preview dimatikan • Fokus pada momen", color = LeicaGray, fontSize = 11.sp)
                        Text("Lihat hasil di Galeri", color = LeicaAmber, fontSize = 11.sp)
                    }
                }
            }

            // Split-Image / Coincident Rangefinder Patch (center of viewfinder)
            if (state.settings.rangefinderPatchEnabled && !state.settings.leicaMdModeEnabled) {
                val offsetPx = ((state.focusDistance - 0.5f) * 20f)
                val isAligned = kotlin.math.abs(offsetPx) < 1.5f
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(width = 76.dp, height = 46.dp)
                        .background(if (isAligned) Color(0x2830D158) else Color(0x28FFF3C4), RoundedCornerShape(4.dp))
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val midY = size.height / 2f
                        val frameColor = if (isAligned) LeicaGreen.copy(alpha = 0.85f) else LeicaAmber.copy(alpha = 0.7f)
                        drawRect(frameColor, style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                        drawLine(Color.White.copy(alpha = 0.75f), Offset(size.width / 2f + offsetPx, 2f), Offset(size.width / 2f + offsetPx, midY), 1.5.dp.toPx())
                        drawLine(frameColor, Offset(size.width / 2f - offsetPx, midY), Offset(size.width / 2f - offsetPx, size.height - 2f), 1.5.dp.toPx())
                    }
                }
            }

            // DoF Scale moved into BottomCenter non-overlapping stack

            // AE/AF Lock Indicator Badge (Amber)
            if (state.isAeAfLocked) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .background(LeicaAmber, RoundedCornerShape(16.dp))
                        .clickable { onToggleAeAfLock() }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AE/AF LOCK", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                        .clickable { onToggleAeAfLock() }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AE/AF", color = LeicaWhite, fontSize = 10.sp)
                }
            }

            // Live Histogram Widget (Bottom-Left)
            if (state.settings.liveHistogramEnabled) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 14.dp, bottom = 46.dp)
                        .size(width = 110.dp, height = 44.dp)
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                        .border(0.5.dp, LeicaBorder, RoundedCornerShape(4.dp))
                        .padding(4.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        fun drawCurve(bins: List<Float>, fillColor: Color, strokeColor: Color) {
                            if (bins.size < 2) return
                            val stepX = size.width / (bins.size - 1).toFloat()
                            val linePath = Path()
                            val fillPath = Path()
                            val firstY = size.height - bins[0].coerceIn(0f, 1f) * size.height
                            linePath.moveTo(0f, firstY)
                            fillPath.moveTo(0f, size.height)
                            fillPath.lineTo(0f, firstY)
                            for (i in 1 until bins.size) {
                                val prevX = (i - 1) * stepX
                                val prevY = size.height - bins[i - 1].coerceIn(0f, 1f) * size.height
                                val curX = i * stepX
                                val curY = size.height - bins[i].coerceIn(0f, 1f) * size.height
                                val midX = (prevX + curX) * 0.5f
                                linePath.quadraticBezierTo(prevX, prevY, midX, (prevY + curY) * 0.5f)
                                fillPath.quadraticBezierTo(prevX, prevY, midX, (prevY + curY) * 0.5f)
                            }
                            val lastY = size.height - bins.last().coerceIn(0f, 1f) * size.height
                            linePath.lineTo(size.width, lastY)
                            fillPath.lineTo(size.width, lastY)
                            fillPath.lineTo(size.width, size.height)
                            fillPath.close()
                            drawPath(fillPath, color = fillColor)
                            drawPath(linePath, color = strokeColor, style = Stroke(width = 1.dp.toPx()))
                        }
                        if (state.settings.rgbHistogramEnabled) {
                            drawCurve(state.histogramRedBins, Color.Red.copy(alpha = 0.25f), Color.Red.copy(alpha = 0.78f))
                            drawCurve(state.histogramGreenBins, Color.Green.copy(alpha = 0.22f), Color.Green.copy(alpha = 0.78f))
                            drawCurve(state.histogramBlueBins, Color.Cyan.copy(alpha = 0.25f), Color.Cyan.copy(alpha = 0.78f))
                        } else {
                            drawCurve(state.histogramBins, LeicaWhite.copy(alpha = 0.28f), LeicaWhite.copy(alpha = 0.9f))
                        }
                    }
                }
            }

            // Live Audio Meter moved into TopCenter stack (prevents overlap)

            // Shutter Blackout Simulation Overlay (~80ms physical leaf-shutter blink)
            if (shutterBlackoutAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = shutterBlackoutAlpha))
                )
            }

            // Classic Leica M Exposure Meter Scale (-2 .. 0 .. +2) on right edge
            if (!state.settings.leicaMdModeEnabled) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 8.dp)
                        .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    val evVal = state.exposureCompensation.coerceIn(-4, 4)
                    listOf(2, 1, 0, -1, -2).forEach { tick ->
                        val active = (tick * 2 == evVal) || (tick == 0 && kotlin.math.abs(evVal) <= 1)
                        val color = when {
                            tick == 0 && active -> LeicaGreen
                            active -> LeicaRed
                            else -> Color.White.copy(alpha = 0.35f)
                        }
                        Box(
                            modifier = Modifier
                                .width(if (tick == 0) 10.dp else 6.dp)
                                .height(2.dp)
                                .background(color)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    // Quick EV dial buttons directly in viewfinder (-1 / 0 / +1 EV)
                    listOf(2 to "+1", 0 to "0", -2 to "-1").forEach { (step, label) ->
                        val selected = state.exposureCompensation == step
                        Text(
                            text = label,
                            color = if (selected) LeicaAmber else LeicaGray,
                            fontSize = 8.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .clickable { onEvChanged(step) }
                                .padding(vertical = 1.dp)
                        )
                    }
                }
            }

            // Magnified 2x Focus Loupe badge while dragging MF slider
            if (isAdjustingMf && state.currentMode == CameraMode.PRO && !state.settings.leicaMdModeEnabled) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(88.dp)
                        .border(1.5.dp, LeicaAmber, RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.25f), RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Text(
                        text = "2× MF ${"%.2f".format(state.focusDistance)}",
                        color = LeicaAmber,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            }

            // Tabular Classic Leica Exposure Readout Bar (top-start of viewfinder)
            if (!state.settings.leicaMdModeEnabled) {
                val ssText = when {
                    state.longExposureSeconds < 0f -> "BULB"
                    state.longExposureSeconds > 0f -> "${state.longExposureSeconds.toInt()}s"
                    else -> "1/${state.shutterSpeedDenominator}"
                }
                val evText = if (state.exposureCompensation >= 0) "+${state.exposureCompensation / 2f}" else "${state.exposureCompensation / 2f}"
                // Top-Start non-overlapping stack (Exposure Readout + Time-Lapse Pill)
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 10.dp, top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "$ssText   f/${"%.1f".format(state.activeLens.maxAperture)}   ISO ${state.iso}   ${evText}EV",
                        color = LeicaWhite.copy(alpha = 0.9f),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.6.sp,
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.50f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                    if (state.settings.intervalTimer.seconds > 0) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color.Black.copy(alpha = 0.65f))
                                .clickable { onToggleInterval() }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(if (state.intervalRunning) LeicaRed else LeicaAmber, CircleShape)
                            )
                            Text(
                                text = if (state.intervalRunning) "STOP TL (${state.intervalShotCount})" else "START TL (${state.settings.intervalTimer.label})",
                                color = LeicaWhite,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Bottom-Center non-overlapping stack (DoF Scale in PRO + Lens Simulation Badge)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (state.settings.dofScaleEnabled && state.currentMode == CameraMode.PRO && !state.settings.leicaMdModeEnabled) {
                    val fMm = state.activeLens.focalMm.toFloat()
                    val ap = state.activeLens.maxAperture.coerceAtLeast(0.95f)
                    val hyperfocalM = ((fMm * fMm) / (ap * 0.03f)) / 1000f
                    val focusDistM = (0.7f + (1f - state.focusDistance.coerceIn(0f, 1f)) * 9.3f)
                    Column(
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(modifier = Modifier.width(196.dp).height(12.dp)) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val y = size.height / 2f
                                drawLine(LeicaGray.copy(alpha = 0.55f), Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx())
                                val needleX = (state.focusDistance.coerceIn(0f, 1f)) * size.width
                                val spread = ((ap / 8f) * 38f).coerceIn(10f, 44f)
                                drawLine(LeicaAmber.copy(alpha = 0.65f), Offset((needleX - spread).coerceAtLeast(0f), y), Offset((needleX + spread).coerceAtMost(size.width), y), 4.dp.toPx())
                                drawLine(LeicaRed, Offset(needleX, 0f), Offset(needleX, size.height), 2.dp.toPx())
                            }
                        }
                        Text("∞    5m    3m    2m    1.2m    0.7m", color = LeicaAmber, fontSize = 8.sp, letterSpacing = 0.8.sp)
                        Text(
                            "${state.activeLens.focalMm}mm • f/${"%.1f".format(ap)} • H:${"%.1f".format(hyperfocalM)}m • D:${if (focusDistM >= 9.5f) "∞" else "${"%.1f".format(focusDistM)}m"}",
                            color = LeicaWhite,
                            fontSize = 9.sp
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = state.activeLens.label,
                        color = LeicaWhite,
                        fontSize = 11.sp
                    )
                }
            }
        }

        // Dedicated Quick Optical & Watermark Strip (zero overlap with viewfinder/histogram/lens badge)
        if (!state.settings.leicaMdModeEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF101010))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (state.settings.leicaWatermarkEnabled) "WM:ON" else "WM:OFF",
                    color = if (state.settings.leicaWatermarkEnabled) Color.Black else LeicaGray,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (state.settings.leicaWatermarkEnabled) LeicaAmber else LeicaSurfaceVariant)
                        .border(1.dp, if (state.settings.leicaWatermarkEnabled) LeicaAmber else LeicaBorder, RoundedCornerShape(4.dp))
                        .clickable {
                            if (state.settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleWatermark()
                        }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                )
                Text(
                    text = state.activeLook.displayName.split(" ").last(),
                    color = LeicaAmber,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(LeicaSurfaceVariant)
                        .border(1.dp, LeicaBorder, RoundedCornerShape(4.dp))
                        .clickable {
                            val quick = listOf(
                                LeitzLookProfile.AUTHENTIC,
                                LeitzLookProfile.VIBRANT,
                                LeitzLookProfile.LEICA_BLUE,
                                LeitzLookProfile.LEICA_CHROME,
                                LeitzLookProfile.BW_NAT,
                                LeitzLookProfile.MONOCHROM,
                                LeitzLookProfile.MONOCHROM_HC
                            )
                            val nextIdx = (quick.indexOf(state.activeLook) + 1) % quick.size
                            onLookSelected(quick[nextIdx])
                        }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                )
                Text(
                    text = if (state.settings.filmGrainEnabled) "GRN" else "grn",
                    color = if (state.settings.filmGrainEnabled) LeicaWhite else LeicaGray,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(LeicaSurfaceVariant)
                        .border(1.dp, if (state.settings.filmGrainEnabled) LeicaRed else LeicaBorder, RoundedCornerShape(4.dp))
                        .clickable { onToggleGrain() }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                )
                Text(
                    text = if (state.focusDistance >= 0.9f) "MACRO" else "macro",
                    color = if (state.focusDistance >= 0.9f) LeicaBlack else LeicaGray,
                    fontSize = 10.sp,
                    fontWeight = if (state.focusDistance >= 0.9f) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (state.focusDistance >= 0.9f) LeicaAmber else LeicaSurfaceVariant)
                        .border(1.dp, if (state.focusDistance >= 0.9f) LeicaAmber else LeicaBorder, RoundedCornerShape(4.dp))
                        .clickable {
                            if (state.settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onFocusChanged(if (state.focusDistance >= 0.9f) 0.0f else 0.95f)
                        }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                )
                Text(
                    text = "BM:${state.settings.blackMistFilter.label}",
                    color = if (state.settings.blackMistFilter != BlackMistFilter.OFF) LeicaAmber else LeicaGray,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(LeicaSurfaceVariant)
                        .border(1.dp, if (state.settings.blackMistFilter != BlackMistFilter.OFF) LeicaAmber else LeicaBorder, RoundedCornerShape(4.dp))
                        .clickable {
                            val all = BlackMistFilter.entries
                            val next = all[(all.indexOf(state.settings.blackMistFilter) + 1) % all.size]
                            onBlackMistFilterChange(next)
                        }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                )
                Text(
                    text = "★:${state.settings.starFilter.label}",
                    color = if (state.settings.starFilter != StarFilter.OFF) LeicaAmber else LeicaGray,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(LeicaSurfaceVariant)
                        .border(1.dp, if (state.settings.starFilter != StarFilter.OFF) LeicaAmber else LeicaBorder, RoundedCornerShape(4.dp))
                        .clickable {
                            val all = StarFilter.entries
                            val next = all[(all.indexOf(state.settings.starFilter) + 1) % all.size]
                            onStarFilterChange(next)
                        }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                )
                Text(
                    text = "FLR:${state.settings.takumarFlare.label}",
                    color = if (state.settings.takumarFlare != TakumarFlare.OFF) LeicaAmber else LeicaGray,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(LeicaSurfaceVariant)
                        .border(1.dp, if (state.settings.takumarFlare != TakumarFlare.OFF) LeicaAmber else LeicaBorder, RoundedCornerShape(4.dp))
                        .clickable {
                            val all = TakumarFlare.entries
                            val next = all[(all.indexOf(state.settings.takumarFlare) + 1) % all.size]
                            onTakumarFlareChange(next)
                        }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                )
                if (state.activeLook == LeitzLookProfile.MONOCHROM || state.activeLook == LeitzLookProfile.MONOCHROM_HC || state.activeLook == LeitzLookProfile.BW_NAT) {
                    Text(
                        text = "F:${state.settings.monochromFilter.label}",
                        color = LeicaAmber,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(LeicaSurfaceVariant)
                            .border(1.dp, LeicaAmber, RoundedCornerShape(4.dp))
                            .clickable {
                                val filters = MonochromOpticalFilter.entries
                                val next = filters[(filters.indexOf(state.settings.monochromFilter) + 1) % filters.size]
                                onMonochromFilterChange(next)
                            }
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Dynamic Controls Panel
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(LeicaBlack)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LensSimulation.entries.forEach { lens ->
                    val selected = lens == state.activeLens
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (selected) LeicaSurfaceVariant else Color.Transparent)
                            .border(1.dp, if (selected) LeicaWhite else LeicaBorder, RoundedCornerShape(6.dp))
                            .clickable { onLensSelected(lens) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "${lens.focalMm}mm",
                            color = if (selected) LeicaWhite else LeicaGray,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            when (state.currentMode) {
                CameraMode.PRO -> ProControlsPanel(
                    state, onIsoChanged, onShutterChanged, onEvChanged,
                    onFocusChanged = { d ->
                        isAdjustingMf = true
                        onFocusChanged(d)
                    },
                    onFocusChangeFinished = { isAdjustingMf = false },
                    onWbChanged = onWbChanged,
                    onToggleBkt = onToggleBkt,
                    onMeteringChange = onMeteringChange,
                    onLongExposureChange = onLongExposureChange,
                    onToggleAeAfLock = onToggleAeAfLock
                )
                CameraMode.POTRET -> PortraitControlsPanel(state, onPortraitApertureChanged, onBokehSignatureChange)
                CameraMode.LEITZ_LOOK -> QuickLookStrip(
                    state, onLookSelected, onApplyRecipe, onSaveRecipe,
                    onManageRecipe = { recipe ->
                        renameDraft = recipe.name
                        managingRecipe = recipe
                    },
                    onLookIntensityChange = onLookIntensityChange,
                    onPhotoStyleChanged = onPhotoStyleChanged
                )
                CameraMode.FOTO -> QuickLookStrip(
                    state, onLookSelected, onApplyRecipe, onSaveRecipe,
                    onManageRecipe = { recipe ->
                        renameDraft = recipe.name
                        managingRecipe = recipe
                    },
                    onLookIntensityChange = onLookIntensityChange,
                    onPhotoStyleChanged = onPhotoStyleChanged
                )
                CameraMode.FASTSHOT -> FastshotControlsStrip(
                    state = state,
                    onDistanceSelected = { dist ->
                        if (state.settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onFocusChanged(dist.focusValue)
                    },
                    onLensSelected = { lens ->
                        if (state.settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onLensSelected(lens)
                    }
                )
                CameraMode.VIDEO -> VideoControlsStrip(
                    state = state,
                    onVideoProfileSelected = onVideoProfileSelected,
                    onVideoSlowShutterChanged = onVideoSlowShutterChanged,
                    onToggleVideoCinematic = {
                        if (!state.settings.videoCinematicEnabled) showCinemaScopeGuide = true
                        onToggleVideoCinematic()
                    },
                    showCinemaScopeGuide = showCinemaScopeGuide,
                    onToggleCinemaScopeGuide = { showCinemaScopeGuide = !showCinemaScopeGuide },
                    rackFocusA = rackFocusA,
                    rackFocusB = rackFocusB,
                    rackAtB = rackAtB,
                    isPullingFocus = isPullingFocus,
                    onSetRackA = {
                        rackFocusA = state.focusDistance.coerceIn(0f, 1f)
                        if (state.settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onSetRackB = {
                        rackFocusB = state.focusDistance.coerceIn(0f, 1f)
                        if (state.settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onPullFocus = {
                        if (!isPullingFocus) {
                            val start = if (rackAtB) rackFocusB else rackFocusA
                            val end = if (rackAtB) rackFocusA else rackFocusB
                            rackAtB = !rackAtB
                            isPullingFocus = true
                            coroutineScope.launch {
                                val steps = 28
                                for (i in 0..steps) {
                                    val t = i.toFloat() / steps
                                    val eased = t * t * (3f - 2f * t)
                                    onFocusChanged((start + (end - start) * eased).coerceIn(0f, 1f))
                                    delay(50L)
                                }
                                isPullingFocus = false
                            }
                        }
                    }
                )
                CameraMode.PANORAMA -> PanoramaControlsStrip(
                    frameCount = panoramaFrameCount,
                    onCaptureFrame = onPanoramaCaptureFrame,
                    onStitch = onPanoramaStitch,
                    onReset = onPanoramaReset
                )
                CameraMode.MALAM -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(LeicaSurface, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "Mode Malam • Gunakan tripod / tahan stabil",
                        color = LeicaAmber,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        NightStackMode.entries.forEach { m ->
                            val selected = state.settings.nightStackMode == m
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (selected) LeicaAmber else LeicaSurfaceVariant)
                                    .border(1.dp, if (selected) LeicaAmber else LeicaBorder, RoundedCornerShape(6.dp))
                                    .clickable {
                                        if (state.settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onNightStackModeChange(m)
                                    }
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = m.label,
                                    color = if (selected) Color.Black else LeicaWhite,
                                    fontSize = 10.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Mode Carousel
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally)
            ) {
                CameraMode.entries.forEach { mode ->
                    val active = mode == state.currentMode
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { onModeSelected(mode) }
                    ) {
                        Text(
                            text = mode.label,
                            color = if (active) LeicaWhite else LeicaGray,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                        )
                        if (active) {
                            Spacer(Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(LeicaRed)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Bottom Shutter Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .graphicsLayer { rotationZ = animatedUiRotation }
                        .clip(RoundedCornerShape(8.dp))
                        .background(LeicaSurfaceVariant)
                        .border(1.dp, LeicaBorder, RoundedCornerShape(8.dp))
                        .clickable { onOpenGallery() },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = latestThumbnail,
                        transitionSpec = {
                            (fadeIn(tween(220)) + scaleIn(initialScale = 0.72f, animationSpec = tween(220)))
                                .togetherWith(fadeOut(tween(150)))
                        },
                        label = "galleryThumbAnim"
                    ) { thumb ->
                        if (thumb != null) {
                            Image(
                                bitmap = thumb.asImageBitmap(),
                                contentDescription = "Galeri",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = "Galeri", tint = LeicaWhite)
                        }
                    }
                }

                // Shutter / Record Toggle Button
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .border(3.dp, LeicaWhite, CircleShape)
                        .padding(if (state.isRecordingVideo) 18.dp else 5.dp)
                        .clip(if (state.isRecordingVideo) RoundedCornerShape(6.dp) else CircleShape)
                        .background(LeicaRed)
                        .pointerInput(state.activeLook) {
                    var dragTotal = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dragTotal = 0f },
                        onHorizontalDrag = { _, dragAmount -> dragTotal += dragAmount },
                        onDragEnd = {
                            if (kotlin.math.abs(dragTotal) > 90f) {
                                val looks = LeitzLookProfile.entries
                                val cur = looks.indexOf(state.activeLook).coerceAtLeast(0)
                                val next = if (dragTotal < 0f) (cur + 1) % looks.size else (cur - 1 + looks.size) % looks.size
                                if (state.settings.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onLookSelected(looks[next])
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onShutterClick() },
                        onLongPress = { onBurstStart() },
                        onPress = {
                            if (state.settings.hapticsEnabled) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            tryAwaitRelease()
                            if (state.isBursting) onBurstStop()
                        }
                    )
                }
                )

                Box(
                    modifier = Modifier
                        .graphicsLayer { rotationZ = animatedUiRotation }
                        .clip(RoundedCornerShape(8.dp))
                        .background(LeicaSurfaceVariant)
                        .border(1.dp, LeicaBorder, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { onSwitchLensFacing() }
                    ) {
                        Icon(Icons.Default.Cameraswitch, contentDescription = "Ganti Lensa", tint = LeicaWhite, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(state.lensFacing.label, color = LeicaWhite, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }

    managingRecipe?.let { recipe ->
        AlertDialog(
            onDismissRequest = { managingRecipe = null },
            containerColor = LeicaSurface,
            title = { Text("Kelola Recipe", color = LeicaWhite) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = renameDraft,
                        onValueChange = { renameDraft = it },
                        label = { Text("Nama Recipe", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = { onShareRecipe(recipe) }) {
                        Text("Bagikan Recipe (.json)", color = LeicaWhite, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = renameDraft.trim()
                    if (clean.isNotEmpty()) onRenameRecipe(recipe, clean)
                    managingRecipe = null
                }) {
                    Text("Simpan", color = LeicaAmber)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    onDeleteRecipe(recipe)
                    managingRecipe = null
                }) {
                    Text("Hapus", color = LeicaRed)
                }
            }
        )
    }
}

private fun formatTime(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return "%02d:%02d".format(m, s)
}

@Composable
private fun ProControlsPanel(
    state: CameraUiState,
    onIsoChanged: (Int) -> Unit,
    onShutterChanged: (Int) -> Unit,
    onEvChanged: (Int) -> Unit,
    onFocusChanged: (Float) -> Unit,
    onWbChanged: (Int) -> Unit,
    onToggleBkt: () -> Unit,
    onMeteringChange: (MeteringMode) -> Unit = {},
    onLongExposureChange: (Float) -> Unit = {},
    onToggleAeAfLock: () -> Unit = {},
    onFocusChangeFinished: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LeicaSurface, RoundedCornerShape(8.dp))
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("ISO: ${state.iso}", color = LeicaAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            val ssLabel = when {
                state.longExposureSeconds > 0f -> "${state.longExposureSeconds.toInt()}s"
                state.longExposureSeconds < 0f -> "BULB"
                else -> "1/${state.shutterSpeedDenominator}s"
            }
            Text("SS: $ssLabel", color = LeicaWhite, fontSize = 12.sp)
            Text("EV: ${state.exposureCompensation}", color = LeicaWhite, fontSize = 12.sp)
            Text("WB: ${state.whiteBalanceKelvin}K", color = LeicaWhite, fontSize = 11.sp)
            Text(
                text = if (state.bracketingEnabled) "BKT ON" else "BKT OFF",
                color = if (state.bracketingEnabled) LeicaRed else LeicaGray,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { onToggleBkt() }
            )
            Text(
                text = "M:${state.settings.meteringMode.label}",
                color = LeicaAmber,
                fontSize = 11.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .border(1.dp, LeicaBorder, RoundedCornerShape(4.dp))
                    .clickable {
                        val all = MeteringMode.entries
                        val next = all[(all.indexOf(state.settings.meteringMode) + 1) % all.size]
                        onMeteringChange(next)
                    }
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
            Text(
                text = if (state.longExposureSeconds == 0f) "LE:Off" else if (state.longExposureSeconds < 0f) "LE:Bulb" else "LE:${state.longExposureSeconds.toInt()}s",
                color = if (state.longExposureSeconds != 0f) LeicaRed else LeicaGray,
                fontSize = 11.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .border(1.dp, LeicaBorder, RoundedCornerShape(4.dp))
                    .clickable {
                        val steps = listOf(0f, 1f, 4f, 8f, -1f)
                        val idx = steps.indexOfFirst { it == state.longExposureSeconds }.takeIf { it >= 0 } ?: 0
                        onLongExposureChange(steps[(idx + 1) % steps.size])
                    }
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
            Text(
                text = if (state.isAeAfLocked) "AE/AF LOCK" else "AE/AF",
                color = if (state.isAeAfLocked) LeicaAmber else LeicaGray,
                fontSize = 11.sp,
                fontWeight = if (state.isAeAfLocked) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .border(1.dp, if (state.isAeAfLocked) LeicaAmber else LeicaBorder, RoundedCornerShape(4.dp))
                    .clickable { onToggleAeAfLock() }
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }
        val isoStops = listOf(50, 100, 200, 400, 800, 1600, 3200)
        val isoIdx = isoStops.indexOfFirst { it >= state.iso }.takeIf { it >= 0 } ?: 1
        MechanicalDial(
            title = "ISO",
            options = isoStops.map { it.toString() },
            selectedIndex = isoIdx,
            onSelect = { onIsoChanged(isoStops[it]) }
        )
        Spacer(Modifier.height(4.dp))
        val ssStops = listOf(15, 30, 60, 125, 250, 500, 1000, 2000, 4000)
        val ssIdx = ssStops.indexOfFirst { it >= state.shutterSpeedDenominator }.takeIf { it >= 0 } ?: 4
        MechanicalDial(
            title = "Shutter",
            options = ssStops.map { "1/$it" },
            selectedIndex = ssIdx,
            onSelect = { onShutterChanged(ssStops[it]) }
        )
        Slider(
            value = state.whiteBalanceKelvin.toFloat(),
            onValueChange = { onWbChanged(it.toInt()) },
            valueRange = 2800f..8000f,
            colors = SliderDefaults.colors(thumbColor = LeicaAmber, activeTrackColor = LeicaAmber)
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Zone:", color = LeicaGray, fontSize = 10.sp)
            listOf("1.2m" to 0.85f, "2m" to 0.65f, "3m" to 0.45f, "∞" to 0.0f).forEach { (label, dist) ->
                val active = kotlin.math.abs(state.focusDistance - dist) < 0.06f
                Text(
                    text = label,
                    color = if (active) LeicaBlack else LeicaAmber,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (active) LeicaAmber else Color.Transparent)
                        .border(1.dp, LeicaBorder, RoundedCornerShape(4.dp))
                        .clickable { onFocusChanged(dist) }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        Slider(
            value = state.focusDistance,
            onValueChange = onFocusChanged,
            onValueChangeFinished = onFocusChangeFinished,
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(thumbColor = LeicaGreen, activeTrackColor = LeicaGreen)
        )
    }
}

@Composable
private fun PortraitControlsPanel(
    state: CameraUiState,
    onApertureChange: (Float) -> Unit,
    onBokehSignatureChange: (LeicaBokehSignature) -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LeicaSurface, RoundedCornerShape(8.dp))
            .padding(10.dp)
    ) {
        Text(
            text = "Master Lens: ${state.settings.leicaBokehSignature.label}  •  f/${"%.1f".format(state.portraitAperture)}",
            color = LeicaWhite,
            fontSize = 12.sp
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LeicaBokehSignature.entries.forEach { sig ->
                val active = state.settings.leicaBokehSignature == sig
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (active) LeicaRed else LeicaSurfaceVariant)
                        .border(1.dp, if (active) LeicaRed else LeicaBorder, RoundedCornerShape(5.dp))
                        .clickable { onBokehSignatureChange(sig) }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                ) {
                    Text(sig.label, color = LeicaWhite, fontSize = 10.sp)
                }
            }
        }
        Slider(
            value = state.portraitAperture,
            onValueChange = onApertureChange,
            valueRange = 0.95f..8.0f,
            colors = SliderDefaults.colors(thumbColor = LeicaRed, activeTrackColor = LeicaRed)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickLookStrip(
    state: CameraUiState,
    onLookSelected: (LeitzLookProfile) -> Unit,
    onApplyRecipe: (CameraRecipe) -> Unit = {},
    onSaveRecipe: (String) -> Unit = {},
    onManageRecipe: (CameraRecipe) -> Unit = {},
    onLookIntensityChange: (Float) -> Unit = {},
    onPhotoStyleChanged: (Float, Float, Float) -> Unit = { _, _, _ -> }
) {
    var showSaveDialog by remember { mutableStateOf(false) }
    var showStyleSliders by remember { mutableStateOf(false) }
    var recipeName by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LeitzLookProfile.entries.forEach { look ->
            val selected = look == state.activeLook
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (selected) LeicaRed else LeicaSurfaceVariant)
                    .clickable { onLookSelected(look) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(look.displayName, color = LeicaWhite, fontSize = 11.sp)
            }
        }
        state.customRecipes.forEach { recipe ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(LeicaSurface)
                    .border(1.dp, LeicaAmber, RoundedCornerShape(6.dp))
                    .combinedClickable(
                        onClick = { onApplyRecipe(recipe) },
                        onLongClick = { onManageRecipe(recipe) }
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(recipe.name, color = LeicaAmber, fontSize = 11.sp)
            }
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .border(1.dp, LeicaBorder, RoundedCornerShape(6.dp))
                .clickable {
                    recipeName = "${state.activeLook.displayName.split(" ").last()} ${state.customRecipes.size + 1}"
                    showSaveDialog = true
                }
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text("+ Recipe", color = LeicaWhite, fontSize = 11.sp)
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "Look ${(state.settings.lookIntensity * 100).toInt()}%",
            color = LeicaGray,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace
        )
        Slider(
            value = state.settings.lookIntensity,
            onValueChange = onLookIntensityChange,
            valueRange = 0f..1f,
            modifier = Modifier.weight(1f).height(22.dp),
            colors = SliderDefaults.colors(thumbColor = LeicaAmber, activeTrackColor = LeicaAmber)
        )
        val hasStyle = state.settings.styleTone != 0f || state.settings.styleTonality != 0f || state.settings.styleTexture != 0f
        Text(
            text = "Style",
            color = if (showStyleSliders || hasStyle) Color.Black else LeicaWhite,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(if (showStyleSliders || hasStyle) LeicaAmber else LeicaSurfaceVariant)
                .border(1.dp, if (showStyleSliders || hasStyle) LeicaAmber else LeicaBorder, RoundedCornerShape(4.dp))
                .clickable { showStyleSliders = !showStyleSliders }
                .padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
    if (showStyleSliders) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(LeicaSurface, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("LEICA PHOTOGRAPHIC STYLES", color = LeicaAmber, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Reset",
                    color = LeicaGray,
                    fontSize = 9.sp,
                    modifier = Modifier.clickable { onPhotoStyleChanged(0f, 0f, 0f) }
                )
            }
            StyleMiniSlider("Tone", state.settings.styleTone) {
                onPhotoStyleChanged(it, state.settings.styleTonality, state.settings.styleTexture)
            }
            StyleMiniSlider("Tonality", state.settings.styleTonality) {
                onPhotoStyleChanged(state.settings.styleTone, it, state.settings.styleTexture)
            }
            StyleMiniSlider("Texture", state.settings.styleTexture) {
                onPhotoStyleChanged(state.settings.styleTone, state.settings.styleTonality, it)
            }
        }
    }
    }
    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            containerColor = LeicaSurface,
            title = { Text("Simpan Recipe", color = LeicaWhite) },
            text = {
                OutlinedTextField(
                    value = recipeName,
                    onValueChange = { recipeName = it },
                    label = { Text("Nama Recipe", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = recipeName.trim()
                    if (clean.isNotEmpty()) onSaveRecipe(clean)
                    showSaveDialog = false
                }) { Text("Simpan", color = LeicaAmber) }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("Batal", color = LeicaGray) }
            }
        )
    }
}

@Composable
private fun VideoControlsStrip(
    state: CameraUiState,
    onVideoProfileSelected: (VideoProfileOption) -> Unit = {},
    onVideoSlowShutterChanged: (VideoSlowShutter) -> Unit = {},
    onToggleVideoCinematic: () -> Unit = {},
    showCinemaScopeGuide: Boolean = false,
    onToggleCinemaScopeGuide: () -> Unit = {},
    rackFocusA: Float = 0.15f,
    rackFocusB: Float = 0.85f,
    rackAtB: Boolean = false,
    isPullingFocus: Boolean = false,
    onSetRackA: () -> Unit = {},
    onSetRackB: () -> Unit = {},
    onPullFocus: () -> Unit = {}
) {
    var showProfileMenu by remember { mutableStateOf(false) }
    var showSlowShutterMenu by remember { mutableStateOf(false) }
    val profiles = if (state.supportedVideoProfiles.isNotEmpty()) state.supportedVideoProfiles else listOf(
        VideoProfileOption(3840, 2160, 30, 38_000_000, "4K UHD • 30fps"),
        VideoProfileOption(3840, 2160, 24, 32_000_000, "4K UHD • 24fps"),
        VideoProfileOption(1920, 1080, 60, 24_000_000, "1080p FHD • 60fps"),
        VideoProfileOption(1920, 1080, 30, 14_000_000, "1080p FHD • 30fps"),
        VideoProfileOption(1920, 1080, 24, 12_000_000, "1080p FHD • 24fps"),
        VideoProfileOption(1280, 720, 30, 8_000_000, "720p HD • 30fps")
    )
    val resLabel = when {
        state.settings.selectedVideoHeight >= 2160 -> "4K"
        state.settings.selectedVideoHeight >= 1440 -> "2K"
        else -> "${state.settings.selectedVideoHeight}p"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LeicaSurface, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Interactive Slow Shutter Selector right in Video mode
            Box {
                val ssLabel = if (state.settings.videoSlowShutter == VideoSlowShutter.AUTO) {
                    "SS: Auto ▾"
                } else {
                    "SS: ${state.settings.videoSlowShutter.label.substringBefore(" ")} ▾"
                }
                Text(
                    text = ssLabel,
                    color = if (state.settings.videoSlowShutter != VideoSlowShutter.AUTO) LeicaAmber else LeicaGray,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .border(
                            1.dp,
                            if (state.settings.videoSlowShutter != VideoSlowShutter.AUTO) LeicaAmber else LeicaBorder,
                            RoundedCornerShape(4.dp)
                        )
                        .clickable(enabled = !state.isRecordingVideo) { showSlowShutterMenu = true }
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                )
                DropdownMenu(
                    expanded = showSlowShutterMenu,
                    onDismissRequest = { showSlowShutterMenu = false },
                    modifier = Modifier.background(LeicaSurface)
                ) {
                    VideoSlowShutter.entries.forEach { ss ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    ss.label,
                                    color = if (state.settings.videoSlowShutter == ss) LeicaAmber else LeicaWhite,
                                    fontSize = 13.sp
                                )
                            },
                            onClick = {
                                showSlowShutterMenu = false
                                onVideoSlowShutterChanged(ss)
                            }
                        )
                    }
                }
            }
            Box {
                Text(
                    if (state.isRecordingVideo) "MEREKAM • ${formatTime(state.recordingSeconds)}"
                    else "$resLabel • ${state.settings.selectedVideoFps}fps ▾",
                    color = if (state.isRecordingVideo) LeicaRed else LeicaWhite,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .border(1.dp, if (state.isRecordingVideo) LeicaRed else LeicaBorder, RoundedCornerShape(4.dp))
                        .clickable(enabled = !state.isRecordingVideo) { showProfileMenu = true }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
                DropdownMenu(
                    expanded = showProfileMenu,
                    onDismissRequest = { showProfileMenu = false },
                    modifier = Modifier.background(LeicaSurface)
                ) {
                    profiles.forEach { profile ->
                        val selected = state.settings.selectedVideoWidth == profile.width &&
                            state.settings.selectedVideoHeight == profile.height &&
                            state.settings.selectedVideoFps == profile.fps
                        DropdownMenuItem(
                            text = {
                                Text(
                                    profile.label,
                                    color = if (selected) LeicaAmber else LeicaWhite,
                                    fontSize = 13.sp
                                )
                            },
                            onClick = {
                                showProfileMenu = false
                                onVideoProfileSelected(profile)
                            }
                        )
                    }
                }
            }
            Text("Stereo 48kHz", color = LeicaAmber, fontSize = 12.sp)
        }

        // Cinematic Toggle, Cinema Guide (2.39:1) & Rack Focus (Focus Pull A <-> B)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "CINE",
                    color = if (state.settings.videoCinematicEnabled) Color.White else LeicaWhite,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (state.settings.videoCinematicEnabled) LeicaRed else LeicaSurfaceVariant)
                        .border(1.dp, if (state.settings.videoCinematicEnabled) LeicaRed else LeicaBorder, RoundedCornerShape(4.dp))
                        .clickable(enabled = !state.isRecordingVideo) { onToggleVideoCinematic() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
                Text(
                    text = "2.39:1",
                    color = if (showCinemaScopeGuide) Color.Black else LeicaWhite,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (showCinemaScopeGuide) LeicaAmber else LeicaSurfaceVariant)
                        .border(1.dp, if (showCinemaScopeGuide) LeicaAmber else LeicaBorder, RoundedCornerShape(4.dp))
                        .clickable { onToggleCinemaScopeGuide() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "A ${(rackFocusA * 100).toInt()}%",
                    color = LeicaWhite,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(LeicaSurfaceVariant)
                        .border(1.dp, LeicaBorder, RoundedCornerShape(4.dp))
                        .clickable { onSetRackA() }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                )
                Text(
                    text = "B ${(rackFocusB * 100).toInt()}%",
                    color = LeicaWhite,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(LeicaSurfaceVariant)
                        .border(1.dp, LeicaBorder, RoundedCornerShape(4.dp))
                        .clickable { onSetRackB() }
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                )
                Text(
                    text = if (isPullingFocus) "PULL..." else if (rackAtB) "B→A" else "A→B",
                    color = LeicaWhite,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (isPullingFocus) LeicaRed else LeicaSurfaceVariant)
                        .border(1.dp, if (isPullingFocus) LeicaRed else LeicaAmber, RoundedCornerShape(4.dp))
                        .clickable(enabled = !isPullingFocus) { onPullFocus() }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun StyleMiniSlider(
    label: String,
    value: Float,
    onChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            color = LeicaWhite,
            fontSize = 10.sp,
            modifier = Modifier.width(52.dp)
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = -1f..1f,
            colors = SliderDefaults.colors(
                thumbColor = LeicaAmber,
                activeTrackColor = LeicaAmber,
                inactiveTrackColor = LeicaBorder
            ),
            modifier = Modifier.weight(1f).height(20.dp)
        )
        val pct = (value * 100).toInt()
        Text(
            text = if (pct > 0) "+$pct" else "$pct",
            color = if (pct != 0) LeicaAmber else LeicaGray,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.width(34.dp)
        )
    }
}

@Composable
private fun FastshotControlsStrip(
    state: CameraUiState,
    onDistanceSelected: (FastshotDistance) -> Unit,
    onLensSelected: (LensSimulation) -> Unit
) {
    val activeDist = FastshotDistance.entries.minByOrNull {
        kotlin.math.abs(it.focusValue - state.focusDistance)
    } ?: FastshotDistance.D_2_0
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LeicaSurface, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ZONE FOCUS • ${activeDist.label}",
                color = LeicaAmber,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "AF LOCKED • INSTANT",
                color = LeicaRed,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
        // Hyperfocal distance presets
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FastshotDistance.entries.forEach { d ->
                val selected = d == activeDist
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) LeicaAmber else LeicaSurfaceVariant)
                        .border(1.dp, if (selected) LeicaAmber else LeicaBorder, RoundedCornerShape(6.dp))
                        .clickable { onDistanceSelected(d) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = d.label,
                        color = if (selected) Color.Black else LeicaWhite,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
        // Quick Street Focal Length selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                LensSimulation.SUMMILUX_28,
                LensSimulation.SUMMICRON_35,
                LensSimulation.NOCTILUX_50,
                LensSimulation.SUMMICRON_75
            ).forEach { lens ->
                val selected = state.activeLens == lens
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) LeicaRed.copy(alpha = 0.22f) else LeicaSurfaceVariant)
                        .border(1.dp, if (selected) LeicaRed else LeicaBorder, RoundedCornerShape(6.dp))
                        .clickable { onLensSelected(lens) }
                        .padding(vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${lens.focalMm}mm",
                        color = if (selected) LeicaRed else LeicaWhite,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

@Composable
private fun PanoramaControlsStrip(
    frameCount: Int,
    onCaptureFrame: () -> Unit,
    onStitch: () -> Unit,
    onReset: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(LeicaSurface, RoundedCornerShape(8.dp))
            .padding(10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Frame: $frameCount",
            color = LeicaAmber,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "+ Ambil",
                color = LeicaWhite,
                fontSize = 11.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(LeicaSurfaceVariant)
                    .border(1.dp, LeicaBorder, RoundedCornerShape(4.dp))
                    .clickable { onCaptureFrame() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
            Text(
                text = "Gabung",
                color = if (frameCount >= 2) LeicaWhite else LeicaGray,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (frameCount >= 2) LeicaRed else LeicaSurfaceVariant)
                    .clickable(enabled = frameCount >= 2) { onStitch() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
            if (frameCount > 0) {
                Text(
                    text = "Reset",
                    color = LeicaGray,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .border(1.dp, LeicaBorder, RoundedCornerShape(4.dp))
                        .clickable { onReset() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
