package com.falasyam.leiwa.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.falasyam.leiwa.model.CameraSettings
import androidx.compose.ui.res.stringResource
import com.falasyam.leiwa.R
import com.falasyam.leiwa.model.GridOverlayOption
import com.falasyam.leiwa.model.AspectRatioOption
import com.falasyam.leiwa.model.IntervalTimerOption
import com.falasyam.leiwa.model.MeteringMode
import com.falasyam.leiwa.model.LeicaShutterSoundType
import com.falasyam.leiwa.model.WatermarkFontStyle
import com.falasyam.leiwa.model.WatermarkFrameColor
import com.falasyam.leiwa.model.WatermarkPosition
import com.falasyam.leiwa.util.TempCacheCleaner
import com.falasyam.leiwa.model.VideoSlowShutter
import com.falasyam.leiwa.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: CameraSettings,
    onUpdateSettings: (CameraSettings) -> Unit,
    supportedVideoProfiles: List<com.falasyam.leiwa.model.VideoProfileOption> = emptyList(),
    onBack: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val lutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            onUpdateSettings(settings.copy(customLutUri = uri.toString()))
        }
    }
    var signatureDraft by remember(settings.watermarkSignature) { mutableStateOf(settings.watermarkSignature) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Pengaturan Kamera", color = LeicaWhite) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.back), tint = LeicaWhite)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = LeicaBlack)
            )
        },
        containerColor = LeicaBlack
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            SectionHeader("FORMAT & KUALITAS GAMBAR")
            Text("Format Pemotretan", color = LeicaWhite, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                com.falasyam.leiwa.model.CaptureFormat.entries.forEach { fmt ->
                    FilterChip(
                        selected = settings.captureFormat == fmt,
                        onClick = { onUpdateSettings(settings.copy(captureFormat = fmt)) },
                        label = { Text(fmt.label, fontSize = 11.sp) }
                    )
                }
            }
            InfoRow("Rasio Aspek Default", settings.aspectRatio.label)
            Text("Look Default Saat Buka Kamera", color = LeicaWhite, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                com.falasyam.leiwa.model.LeitzLookProfile.entries.take(3).forEach { look ->
                    FilterChip(
                        selected = settings.defaultLook == look,
                        onClick = { onUpdateSettings(settings.copy(defaultLook = look)) },
                        label = { Text(look.displayName.split(" ").last(), fontSize = 10.sp) }
                    )
                }
            }
            Text("Lensa Default Saat Buka Kamera", color = LeicaWhite, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                com.falasyam.leiwa.model.LensSimulation.entries.take(3).forEach { lens ->
                    FilterChip(
                        selected = settings.defaultLens == lens,
                        onClick = { onUpdateSettings(settings.copy(defaultLens = lens)) },
                        label = { Text("${lens.focalMm}mm", fontSize = 10.sp) }
                    )
                }
            }
            ToggleRow("Watermark Frame EXIF Leica", settings.leicaWatermarkEnabled) {
                onUpdateSettings(settings.copy(leicaWatermarkEnabled = it))
            }
            if (settings.leicaWatermarkEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    com.falasyam.leiwa.model.WatermarkStyle.entries.forEach { style ->
                        val active = settings.watermarkStyle == style
                        FilterChip(
                            selected = active,
                            onClick = { onUpdateSettings(settings.copy(watermarkStyle = style)) },
                            label = { Text(style.label, fontSize = 11.sp) }
                        )
                    }
                }
                OutlinedTextField(
                    value = signatureDraft,
                    onValueChange = {
                        signatureDraft = it
                        onUpdateSettings(settings.copy(watermarkSignature = it))
                    },
                    label = { Text("Teks Signature Watermark", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().clickable { lutPicker.launch(arrayOf("*/*")) }.padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Impor Custom LUT (.cube)", color = LeicaWhite, fontSize = 15.sp)
                Text(if (settings.customLutUri != null) "Terpasang" else "Pilih File", color = LeicaAmber, fontSize = 12.sp)
            }
            ToggleRow("Resolusi Video 4K 24fps", settings.videoResolution == com.falasyam.leiwa.model.VideoResolution.UHD_4K) { is4k ->
                onUpdateSettings(
                    settings.copy(
                        videoResolution = if (is4k) com.falasyam.leiwa.model.VideoResolution.UHD_4K
                        else com.falasyam.leiwa.model.VideoResolution.FHD_1080P,
                        selectedVideoWidth = if (is4k) 3840 else 1920,
                        selectedVideoHeight = if (is4k) 2160 else 1080,
                        selectedVideoFps = 24
                    )
                )
            }

            val videoProfiles = if (supportedVideoProfiles.isNotEmpty()) supportedVideoProfiles else listOf(
                com.falasyam.leiwa.model.VideoProfileOption(3840, 2160, 30, 38_000_000, "4K UHD • 30fps"),
                com.falasyam.leiwa.model.VideoProfileOption(3840, 2160, 24, 32_000_000, "4K UHD • 24fps"),
                com.falasyam.leiwa.model.VideoProfileOption(1920, 1080, 60, 24_000_000, "1080p FHD • 60fps"),
                com.falasyam.leiwa.model.VideoProfileOption(1920, 1080, 30, 14_000_000, "1080p FHD • 30fps"),
                com.falasyam.leiwa.model.VideoProfileOption(1920, 1080, 24, 12_000_000, "1080p FHD • 24fps"),
                com.falasyam.leiwa.model.VideoProfileOption(1280, 720, 30, 8_000_000, "720p HD • 30fps")
            )
            Text("Resolusi & FPS Video (Sesuai Hardware HP)", color = LeicaAmber, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                videoProfiles.chunked(2).forEach { rowProfiles ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowProfiles.forEach { profile ->
                            val selected = settings.selectedVideoWidth == profile.width &&
                                settings.selectedVideoHeight == profile.height &&
                                settings.selectedVideoFps == profile.fps
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    onUpdateSettings(
                                        settings.copy(
                                            videoResolution = if (profile.width >= 3840) com.falasyam.leiwa.model.VideoResolution.UHD_4K
                                            else com.falasyam.leiwa.model.VideoResolution.FHD_1080P,
                                            selectedVideoWidth = profile.width,
                                            selectedVideoHeight = profile.height,
                                            selectedVideoFps = profile.fps
                                        )
                                    )
                                },
                                label = { Text(profile.label, fontSize = 11.sp) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (rowProfiles.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            
            Text("Rasio Crop Foto (Viewfinder & Hasil)", color = LeicaWhite, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AspectRatioOption.entries.forEach { ratio ->
                    FilterChip(
                        selected = settings.aspectRatio == ratio,
                        onClick = { onUpdateSettings(settings.copy(aspectRatio = ratio)) },
                        label = { Text(ratio.label.split(" ").first(), fontSize = 11.sp) }
                    )
                }
            }

            Text("Metering Mode (Pengukuran Cahaya)", color = LeicaWhite, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MeteringMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.meteringMode == mode,
                        onClick = { onUpdateSettings(settings.copy(meteringMode = mode)) },
                        label = { Text(mode.label, fontSize = 11.sp) }
                    )
                }
            }

            Text("Video Slow Shutter", color = LeicaAmber, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                VideoSlowShutter.entries.take(4).forEach { opt ->
                    FilterChip(
                        selected = settings.videoSlowShutter == opt,
                        onClick = { onUpdateSettings(settings.copy(videoSlowShutter = opt)) },
                        label = { Text(opt.label, fontSize = 10.sp) }
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                VideoSlowShutter.entries.drop(4).forEach { opt ->
                    FilterChip(
                        selected = settings.videoSlowShutter == opt,
                        onClick = { onUpdateSettings(settings.copy(videoSlowShutter = opt)) },
                        label = { Text(opt.label, fontSize = 10.sp) }
                    )
                }
            }

            ToggleRow("Stabilisasi Video (EIS)", settings.videoEisEnabled) {
                onUpdateSettings(settings.copy(videoEisEnabled = it))
            }

            SectionHeader("SIMULASI LENSA & OPTIK LEICA")
            InfoRow("Profil Lensa Default", settings.defaultLens.label)
            ToggleRow("Leica Bokeh Simulation", settings.bokehSimulation) {
                onUpdateSettings(settings.copy(bokehSimulation = it))
            }
            ToggleRow("Koreksi Distorsi Lensa", settings.lensDistortionCorrection) {
                onUpdateSettings(settings.copy(lensDistortionCorrection = it))
            }
            ToggleRow("Simulasi Vignette Klasik", settings.classicVignette) {
                onUpdateSettings(settings.copy(classicVignette = it))
            }
            ToggleRow("Film Grain (Foto)", settings.filmGrainEnabled) {
                onUpdateSettings(settings.copy(filmGrainEnabled = it))
            }
            ToggleRow("Tone Curve Leica (Foto)", settings.toneCurveEnabled) {
                onUpdateSettings(settings.copy(toneCurveEnabled = it))
            }
            Text("Filter Black Mist (Difusi Highlight)", color = LeicaWhite, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.falasyam.leiwa.model.BlackMistFilter.entries.forEach { bm ->
                    FilterChip(
                        selected = settings.blackMistFilter == bm,
                        onClick = { onUpdateSettings(settings.copy(blackMistFilter = bm)) },
                        label = { Text(bm.label, fontSize = 11.sp) }
                    )
                }
            }

            SectionHeader("EFEK REAL-TIME VIEWFINDER")
            ToggleRow("Film Grain di Viewfinder", settings.viewfinderGrainEnabled) {
                onUpdateSettings(settings.copy(viewfinderGrainEnabled = it))
            }
            ToggleRow("Vignette di Viewfinder", settings.viewfinderVignetteEnabled) {
                onUpdateSettings(settings.copy(viewfinderVignetteEnabled = it))
            }
            ToggleRow("Tone Curve di Viewfinder", settings.viewfinderToneCurveEnabled) {
                onUpdateSettings(settings.copy(viewfinderToneCurveEnabled = it))
            }

            SectionHeader("AUDIO & MIKROFON VIDEO")
            ToggleRow("Gunakan Mikrofon Eksternal", settings.useExternalMic) {
                onUpdateSettings(settings.copy(useExternalMic = it))
            }
            Text("Audio Gain: ${"%.1f".format(settings.audioGain)}x", color = LeicaGray, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            Slider(
                value = settings.audioGain,
                onValueChange = { onUpdateSettings(settings.copy(audioGain = it)) },
                valueRange = 0.5f..2.0f,
                colors = SliderDefaults.colors(thumbColor = LeicaRed, activeTrackColor = LeicaAmber)
            )

            SectionHeader("BANTUAN & GRID VIEWFINDER")
            ToggleRow("Framelines Leica M", settings.framelinesEnabled) {
                onUpdateSettings(settings.copy(framelinesEnabled = it))
            }
            ToggleRow("Horizon Level (Sensor Dinamis)", settings.horizonLevelEnabled) {
                onUpdateSettings(settings.copy(horizonLevelEnabled = it))
            }
            ToggleRow("Auto-Straighten (Luruskan Foto Otomatis)", settings.autoStraightenEnabled) {
                onUpdateSettings(settings.copy(autoStraightenEnabled = it))
            }
            ToggleRow("Focus Peaking (Merah)", settings.focusPeakingEnabled) {
                onUpdateSettings(settings.copy(focusPeakingEnabled = it))
            }
            ToggleRow("Zebra Pattern (Clipping)", settings.zebraPatternEnabled) {
                onUpdateSettings(settings.copy(zebraPatternEnabled = it))
            }
            ToggleRow("Histogram Live", settings.liveHistogramEnabled) {
                onUpdateSettings(settings.copy(liveHistogramEnabled = it))
            }
            ToggleRow("Histogram RGB (3 Channel)", settings.rgbHistogramEnabled) {
                onUpdateSettings(settings.copy(rgbHistogramEnabled = it))
            }
            Text(stringResource(R.string.grid_overlay_label), color = LeicaWhite, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GridOverlayOption.entries.forEach { opt ->
                    FilterChip(
                        selected = settings.gridOverlay == opt,
                        onClick = { onUpdateSettings(settings.copy(gridOverlay = opt)) },
                        label = { Text(opt.label, fontSize = 11.sp) }
                    )
                }
            }
            Text(stringResource(R.string.interval_timer_label), color = LeicaWhite, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IntervalTimerOption.entries.forEach { opt ->
                    FilterChip(
                        selected = settings.intervalTimer == opt,
                        onClick = { onUpdateSettings(settings.copy(intervalTimer = opt)) },
                        label = { Text(opt.label, fontSize = 11.sp) }
                    )
                }
            }
            
            HorizontalDivider(color = LeicaBorder, modifier = Modifier.padding(vertical = 8.dp))
            Text("Karakter & Gimmick Leica M", color = LeicaRed, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            ToggleRow("Rangefinder Split-Image Patch (MF)", settings.rangefinderPatchEnabled) {
                onUpdateSettings(settings.copy(rangefinderPatchEnabled = it))
            }
            ToggleRow("Skala DoF & Hyperfocal Bar", settings.dofScaleEnabled) {
                onUpdateSettings(settings.copy(dofScaleEnabled = it))
            }
            ToggleRow("Mode Leica M-D (Layar Preview Mati)", settings.leicaMdModeEnabled) {
                onUpdateSettings(settings.copy(leicaMdModeEnabled = it))
            }
            ToggleRow("Vintage Halation Glow (Sorotan Malam)", settings.vintageHalationEnabled) {
                onUpdateSettings(settings.copy(vintageHalationEnabled = it))
            }
            ToggleRow("Vintage Swirly Bokeh (Pinggir Frame)", settings.vintageSwirlyBokehEnabled) {
                onUpdateSettings(settings.copy(vintageSwirlyBokehEnabled = it))
            }
            Text("Suara Shutter Mekanis", color = LeicaWhite, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LeicaShutterSoundType.entries.forEach { sound ->
                    FilterChip(
                        selected = settings.leicaShutterSoundType == sound,
                        onClick = { onUpdateSettings(settings.copy(leicaShutterSoundType = sound)) },
                        label = { Text(sound.label, fontSize = 10.sp) }
                    )
                }
            }
            HorizontalDivider(color = LeicaBorder, modifier = Modifier.padding(vertical = 8.dp))

            Text("Kustomisasi Watermark & Bingkai", color = LeicaAmber, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WatermarkFrameColor.entries.forEach { fc ->
                    FilterChip(
                        selected = settings.watermarkFrameColor == fc,
                        onClick = { onUpdateSettings(settings.copy(watermarkFrameColor = fc)) },
                        label = { Text(fc.label, fontSize = 10.sp) }
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WatermarkPosition.entries.forEach { pos ->
                    FilterChip(
                        selected = settings.watermarkPosition == pos,
                        onClick = { onUpdateSettings(settings.copy(watermarkPosition = pos)) },
                        label = { Text(pos.label, fontSize = 10.sp) }
                    )
                }
                WatermarkFontStyle.entries.forEach { fs ->
                    FilterChip(
                        selected = settings.watermarkFontStyle == fs,
                        onClick = { onUpdateSettings(settings.copy(watermarkFontStyle = fs)) },
                        label = { Text(fs.label.split(" ").first(), fontSize = 10.sp) }
                    )
                }
            }

            ToggleRow("Slow-Motion High-Speed (120/240fps jika didukung)", settings.slowMotionEnabled) {
                onUpdateSettings(settings.copy(slowMotionEnabled = it))
            }

            Spacer(Modifier.height(8.dp))
            var cleanupMsg by remember { mutableStateOf<String?>(null) }
            val ctx = androidx.compose.ui.platform.LocalContext.current
            OutlinedButton(
                onClick = {
                    val res = TempCacheCleaner.cleanAll(ctx)
                    val kb = res.bytesFreed / 1024
                    cleanupMsg = "Dibersihkan: ${res.filesDeleted} file ($kb KB)"
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Bersihkan Cache & Log Lama", color = LeicaAmber, fontSize = 12.sp)
            }
            cleanupMsg?.let { Text(it, color = LeicaGray, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp)) }

            ToggleRow("Tombol Volume sebagai Shutter", settings.volumeShutterEnabled) {
                onUpdateSettings(settings.copy(volumeShutterEnabled = it))
            }

            SectionHeader("SISTEM & PREFERENSI ANDROID")
            ToggleRow("Suara Shutter Leica M", settings.shutterSoundEnabled) {
                onUpdateSettings(settings.copy(shutterSoundEnabled = it))
            }
            ToggleRow("Haptic Feedback (Dial Mekanis)", settings.hapticsEnabled) {
                onUpdateSettings(settings.copy(hapticsEnabled = it))
            }
            ToggleRow("Lokasi GPS (Geotagging EXIF)", settings.geotaggingEnabled) {
                onUpdateSettings(settings.copy(geotaggingEnabled = it))
            }
            InfoRow("Penyimpanan Utama", "Internal / DCIM / LeicaCam")

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenAbout() }
                    .padding(vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Tentang Aplikasi & Lisensi", color = LeicaWhite, fontSize = 15.sp)
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = LeicaGray)
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        color = LeicaGray,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp)
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = LeicaWhite, fontSize = 15.sp)
        Text(value, color = LeicaGray, fontSize = 13.sp)
    }
    HorizontalDivider(color = LeicaBorder, thickness = 0.5.dp)
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = LeicaWhite, fontSize = 15.sp)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = LeicaWhite, checkedTrackColor = LeicaRed)
        )
    }
    HorizontalDivider(color = LeicaBorder, thickness = 0.5.dp)
}
