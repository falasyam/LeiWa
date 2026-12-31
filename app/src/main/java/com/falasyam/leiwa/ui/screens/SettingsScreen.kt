package com.falasyam.leiwa.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.falasyam.leiwa.R
import com.falasyam.leiwa.model.*
import com.falasyam.leiwa.ui.theme.*
import com.falasyam.leiwa.util.TempCacheCleaner

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: CameraSettings,
    onUpdateSettings: (CameraSettings) -> Unit,
    supportedVideoProfiles: List<VideoProfileOption> = emptyList(),
    onBack: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val context = LocalContext.current
    val lutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            onUpdateSettings(settings.copy(customLutUri = uri.toString()))
        }
    }
    var signatureDraft by remember(settings.watermarkSignature) { mutableStateOf(settings.watermarkSignature) }
    var badgeDraft by remember(settings.watermarkBadgeText) { mutableStateOf(settings.watermarkBadgeText) }
    var cleanupMsg by remember { mutableStateOf<String?>(null) }

    val videoProfiles = remember(supportedVideoProfiles) {
        if (supportedVideoProfiles.isNotEmpty()) supportedVideoProfiles else listOf(
            VideoProfileOption(3840, 2160, 30, 38_000_000, "4K UHD • 30fps"),
            VideoProfileOption(3840, 2160, 24, 32_000_000, "4K UHD • 24fps"),
            VideoProfileOption(1920, 1080, 60, 24_000_000, "1080p FHD • 60fps"),
            VideoProfileOption(1920, 1080, 30, 14_000_000, "1080p FHD • 30fps"),
            VideoProfileOption(1920, 1080, 24, 12_000_000, "1080p FHD • 24fps"),
            VideoProfileOption(1280, 720, 30, 8_000_000, "720p HD • 30fps")
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(LeicaRed)
                        )
                        Column {
                            Text(
                                "Pengaturan",
                                color = LeicaWhite,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "LEIWA M • CONTROL SYSTEM",
                                color = LeicaGray,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.2.sp
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.Default.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = LeicaWhite
                        )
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
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Expressive Leica Quick Status Strip
            Surface(
                color = LeicaSurface,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, LeicaBorder, RoundedCornerShape(22.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QuickSpecPill("FORMAT", settings.captureFormat.label.replace("DNG RAW + ", "RAW+"))
                    QuickSpecPill("RASIO", settings.aspectRatio.label.split(" ").first())
                    QuickSpecPill("LOOK", settings.defaultLook.displayName.split(" ").last())
                    QuickSpecPill(
                        "VIDEO",
                        "${if (settings.selectedVideoHeight >= 2160) "4K" else "${settings.selectedVideoHeight}p"}/${settings.selectedVideoFps}"
                    )
                }
            }

            // 1. WATERMARK & LIVE PREVIEW
            SettingsGroupCard(
                icon = Icons.Default.Palette,
                title = "Watermark & Bingkai Leica",
                subtitle = "Live preview sesuai gaya, warna & signature aktif"
            ) {
                ToggleRow(
                    label = "Aktifkan Watermark Frame",
                    description = "Tambahkan bingkai EXIF Leica pada hasil foto",
                    checked = settings.leicaWatermarkEnabled
                ) {
                    onUpdateSettings(settings.copy(leicaWatermarkEnabled = it))
                }
                AnimatedVisibility(visible = settings.leicaWatermarkEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Spacer(Modifier.height(2.dp))
                        // Live Interactive Watermark Preview
                        WatermarkLivePreview(
                            style = settings.watermarkStyle,
                            frameColor = settings.watermarkFrameColor,
                            position = settings.watermarkPosition,
                            fontStyle = settings.watermarkFontStyle,
                            signature = signatureDraft.ifBlank { "Shot on LeiWa" },
                            lensLabel = settings.defaultLens.label,
                            lookLabel = settings.defaultLook.displayName
                        )

                        SettingLabel("Gaya Watermark")
                        ScrollableChipRow {
                            WatermarkStyle.entries.forEach { style ->
                                LeicaChip(
                                    label = style.label,
                                    selected = settings.watermarkStyle == style,
                                    onClick = { onUpdateSettings(settings.copy(watermarkStyle = style)) }
                                )
                            }
                        }

                        SettingLabel("Warna Bingkai Custom")
                        ScrollableChipRow {
                            WatermarkFrameColor.entries.forEach { fc ->
                                LeicaChip(
                                    label = fc.label,
                                    selected = settings.watermarkFrameColor == fc,
                                    onClick = { onUpdateSettings(settings.copy(watermarkFrameColor = fc)) }
                                )
                            }
                        }

                        SettingLabel("Posisi & Tipografi")
                        ScrollableChipRow {
                            WatermarkPosition.entries.forEach { pos ->
                                LeicaChip(
                                    label = pos.label,
                                    selected = settings.watermarkPosition == pos,
                                    onClick = { onUpdateSettings(settings.copy(watermarkPosition = pos)) }
                                )
                            }
                            WatermarkFontStyle.entries.forEach { fs ->
                                LeicaChip(
                                    label = fs.label.split(" ").first(),
                                    selected = settings.watermarkFontStyle == fs,
                                    onClick = { onUpdateSettings(settings.copy(watermarkFontStyle = fs)) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = signatureDraft,
                            onValueChange = {
                                signatureDraft = it
                                onUpdateSettings(settings.copy(watermarkSignature = it))
                            },
                            label = { Text("Teks Signature", fontSize = 12.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = LeicaRed,
                                unfocusedBorderColor = LeicaBorder,
                                focusedLabelColor = LeicaRed,
                                unfocusedLabelColor = LeicaGray,
                                focusedTextColor = LeicaWhite,
                                unfocusedTextColor = LeicaWhite,
                                cursorColor = LeicaRed
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = badgeDraft,
                            onValueChange = {
                                badgeDraft = it.take(12)
                                onUpdateSettings(settings.copy(watermarkBadgeText = badgeDraft))
                            },
                            label = { Text("Badge Teks Custom (opsional, mis. M11)", fontSize = 12.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = LeicaRed,
                                unfocusedBorderColor = LeicaBorder,
                                focusedLabelColor = LeicaRed,
                                unfocusedLabelColor = LeicaGray,
                                focusedTextColor = LeicaWhite,
                                unfocusedTextColor = LeicaWhite,
                                cursorColor = LeicaRed
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        ToggleRow("Tampilkan Tanggal & Jam", "Cetak timestamp di baris watermark", settings.watermarkShowDate) {
                            onUpdateSettings(settings.copy(watermarkShowDate = it))
                        }
                        ToggleRow("Tampilkan Koordinat GPS", "Cetak lat/lon bila Geotagging aktif", settings.watermarkShowGps) {
                            onUpdateSettings(settings.copy(watermarkShowGps = it))
                        }
                    }
                }
            }

            // 2. FORMAT, LENSA & WARNA
            SettingsGroupCard(
                icon = Icons.Default.CameraAlt,
                title = "Format, Lensa & Warna",
                subtitle = "Output sensor, profil warna, dan filter optik"
            ) {
                SettingLabel("Format Pemotretan")
                ScrollableChipRow {
                    CaptureFormat.entries.forEach { fmt ->
                        LeicaChip(
                            label = fmt.label,
                            selected = settings.captureFormat == fmt,
                            onClick = { onUpdateSettings(settings.copy(captureFormat = fmt)) }
                        )
                    }
                }

                SettingLabel("Rasio Aspek Default")
                ScrollableChipRow {
                    AspectRatioOption.entries.forEach { ratio ->
                        LeicaChip(
                            label = ratio.label.split(" ").first(),
                            selected = settings.aspectRatio == ratio,
                            onClick = { onUpdateSettings(settings.copy(aspectRatio = ratio)) }
                        )
                    }
                }

                SettingLabel("Look Default Saat Buka Kamera")
                ScrollableChipRow {
                    LeitzLookProfile.entries.forEach { look ->
                        LeicaChip(
                            label = look.displayName.replace("Leica ", "").replace("Leitz ", ""),
                            selected = settings.defaultLook == look,
                            onClick = { onUpdateSettings(settings.copy(defaultLook = look)) }
                        )
                    }
                }

                SettingLabel("Lensa Default Saat Buka Kamera")
                ScrollableChipRow {
                    LensSimulation.entries.forEach { lens ->
                        LeicaChip(
                            label = "${lens.focalMm}mm",
                            selected = settings.defaultLens == lens,
                            onClick = { onUpdateSettings(settings.copy(defaultLens = lens)) }
                        )
                    }
                }

                SettingLabel("Filter Black Mist (Difusi Highlight)")
                ScrollableChipRow {
                    BlackMistFilter.entries.forEach { bm ->
                        LeicaChip(
                            label = bm.label,
                            selected = settings.blackMistFilter == bm,
                            onClick = { onUpdateSettings(settings.copy(blackMistFilter = bm)) }
                        )
                    }
                }

                SettingLabel("Star Filter (Cross-Screen GPU)")
                ScrollableChipRow {
                    StarFilter.entries.forEach { sf ->
                        LeicaChip(
                            label = sf.label,
                            selected = settings.starFilter == sf,
                            onClick = { onUpdateSettings(settings.copy(starFilter = sf)) }
                        )
                    }
                }

                SettingLabel("Super Takumar Vintage Flare (GPU)")
                ScrollableChipRow {
                    TakumarFlare.entries.forEach { fl ->
                        LeicaChip(
                            label = fl.label,
                            selected = settings.takumarFlare == fl,
                            onClick = { onUpdateSettings(settings.copy(takumarFlare = fl)) }
                        )
                    }
                }

                SettingLabel("Filter Optik Monochrom")
                ScrollableChipRow {
                    MonochromOpticalFilter.entries.forEach { f ->
                        LeicaChip(
                            label = f.label,
                            selected = settings.monochromFilter == f,
                            onClick = { onUpdateSettings(settings.copy(monochromFilter = f)) }
                        )
                    }
                }

                SettingLabel("Toning Darkroom Monochrom")
                ScrollableChipRow {
                    MonochromToning.entries.forEach { t ->
                        LeicaChip(
                            label = t.label,
                            selected = settings.monochromToning == t,
                            onClick = { onUpdateSettings(settings.copy(monochromToning = t)) }
                        )
                    }
                }

                HorizontalDivider(color = LeicaBorder.copy(alpha = 0.6f), thickness = 0.5.dp, modifier = Modifier.padding(vertical = 4.dp))

                ToggleRow("Bokeh Simulasi Potret", "Aktifkan AI Subject Segmentation", settings.bokehSimulation) {
                    onUpdateSettings(settings.copy(bokehSimulation = it))
                }
                ToggleRow("Koreksi Distorsi Lensa", "Optimasi geometri hardware", settings.lensDistortionCorrection) {
                    onUpdateSettings(settings.copy(lensDistortionCorrection = it))
                }
                ToggleRow("Vignette Klasik", "Gelap sudut optik mengikuti aperture", settings.classicVignette) {
                    onUpdateSettings(settings.copy(classicVignette = it))
                }
                ToggleRow("Film Grain Analog", "Tekstur butir film halus", settings.filmGrainEnabled) {
                    onUpdateSettings(settings.copy(filmGrainEnabled = it))
                }
                ToggleRow("Tone Curve Leica (Foto)", "Shadow dalam & highlight roll-off", settings.toneCurveEnabled) {
                    onUpdateSettings(settings.copy(toneCurveEnabled = it))
                }
                ToggleRow("Vintage Halation Glow", "Pendaran hangat di sorotan malam", settings.vintageHalationEnabled) {
                    onUpdateSettings(settings.copy(vintageHalationEnabled = it))
                }
                ToggleRow("Vintage Swirly Bokeh", "Karakter swirl halus Helios/Petzval", settings.vintageSwirlyBokehEnabled) {
                    onUpdateSettings(settings.copy(vintageSwirlyBokehEnabled = it))
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { lutPicker.launch(arrayOf("*/*")) }
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Impor Custom LUT (.cube)", color = LeicaWhite, fontSize = 14.sp)
                        Text(
                            if (settings.customLutUri != null) "LUT kustom terpasang" else "Belum ada file LUT dipilih",
                            color = LeicaGray,
                            fontSize = 11.sp
                        )
                    }
                    Text(
                        if (settings.customLutUri != null) "Ganti" else "Pilih",
                        color = LeicaAmber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // 3. VIDEO & AUDIO
            SettingsGroupCard(
                icon = Icons.Default.Videocam,
                title = "Video & Audio",
                subtitle = "Resolusi, frame rate, stabilisasi & gain mikrofon"
            ) {
                ToggleRow("Resolusi Video 4K 24fps", "Aktifkan profil UHD 24fps sinematik", settings.videoResolution == VideoResolution.UHD_4K) { is4k ->
                    onUpdateSettings(
                        settings.copy(
                            videoResolution = if (is4k) VideoResolution.UHD_4K else VideoResolution.FHD_1080P,
                            selectedVideoWidth = if (is4k) 3840 else 1920,
                            selectedVideoHeight = if (is4k) 2160 else 1080,
                            selectedVideoFps = 24
                        )
                    )
                }

                SettingLabel("Resolusi & FPS Video (Hardware)")
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                                videoResolution = if (profile.width >= 3840) VideoResolution.UHD_4K else VideoResolution.FHD_1080P,
                                                selectedVideoWidth = profile.width,
                                                selectedVideoHeight = profile.height,
                                                selectedVideoFps = profile.fps
                                            )
                                        )
                                    },
                                    label = { Text(profile.label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = LeicaRed.copy(alpha = 0.22f),
                                        selectedLabelColor = LeicaWhite,
                                        labelColor = LeicaGray
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        borderColor = LeicaBorder,
                                        selectedBorderColor = LeicaRed
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowProfiles.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                SettingLabel("Video Slow Shutter")
                ScrollableChipRow {
                    VideoSlowShutter.entries.forEach { opt ->
                        LeicaChip(
                            label = opt.label,
                            selected = settings.videoSlowShutter == opt,
                            onClick = { onUpdateSettings(settings.copy(videoSlowShutter = opt)) }
                        )
                    }
                }

                ToggleRow("Stabilisasi Video (EIS)", "Haluskan guncangan saat merekam", settings.videoEisEnabled) {
                    onUpdateSettings(settings.copy(videoEisEnabled = it))
                }
                ToggleRow("Slow-Motion High-Speed", "120/240fps jika didukung sensor", settings.slowMotionEnabled) {
                    onUpdateSettings(settings.copy(slowMotionEnabled = it))
                }
                ToggleRow("Gunakan Mikrofon Eksternal", "Prioritaskan input camcorder/ext mic", settings.useExternalMic) {
                    onUpdateSettings(settings.copy(useExternalMic = it))
                }

                Column(modifier = Modifier.padding(top = 4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Audio Gain Digital", color = LeicaWhite, fontSize = 14.sp)
                        Text(
                            "${"%.1f".format(settings.audioGain)}x",
                            color = LeicaAmber,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Slider(
                        value = settings.audioGain,
                        onValueChange = { onUpdateSettings(settings.copy(audioGain = it)) },
                        valueRange = 0.5f..2.0f,
                        colors = SliderDefaults.colors(thumbColor = LeicaRed, activeTrackColor = LeicaAmber)
                    )
                }
            }

            // 4. VIEWFINDER & RANGEFINDER M
            SettingsGroupCard(
                icon = Icons.Default.Tune,
                title = "Viewfinder & Rangefinder M",
                subtitle = "Bantuan fokus, overlay komposisi & efek real-time"
            ) {
                ToggleRow("Framelines Leica M", "Dual brightlines dinamis 28–90mm", settings.framelinesEnabled) {
                    onUpdateSettings(settings.copy(framelinesEnabled = it))
                }
                ToggleRow("Rangefinder Split-Image Patch", "Garis fokus MF sejajar di tengah", settings.rangefinderPatchEnabled) {
                    onUpdateSettings(settings.copy(rangefinderPatchEnabled = it))
                }
                ToggleRow("Skala DoF & Hyperfocal Bar", "Tampilkan jarak tajam di mode Pro", settings.dofScaleEnabled) {
                    onUpdateSettings(settings.copy(dofScaleEnabled = it))
                }
                ToggleRow("Mode Leica M-D", "Layar preview mati ala kamera analog", settings.leicaMdModeEnabled) {
                    onUpdateSettings(settings.copy(leicaMdModeEnabled = it))
                }
                ToggleRow("Horizon Level (Sensor)", "Waterpass 2-sumbu real-time", settings.horizonLevelEnabled) {
                    onUpdateSettings(settings.copy(horizonLevelEnabled = it))
                }
                ToggleRow("Auto-Straighten Foto", "Luruskan otomatis saat menyimpan", settings.autoStraightenEnabled) {
                    onUpdateSettings(settings.copy(autoStraightenEnabled = it))
                }
                ToggleRow("Perspective Control (Keystone)", "Luruskan garis vertikal gedung ala Leica Q3", settings.perspectiveControlEnabled) {
                    onUpdateSettings(settings.copy(perspectiveControlEnabled = it))
                }
                ToggleRow("Focus Peaking (Merah)", "Tandai tepi tajam saat fokus manual", settings.focusPeakingEnabled) {
                    onUpdateSettings(settings.copy(focusPeakingEnabled = it))
                }
                ToggleRow("Highlight Blinkies (Zebra)", "Kedip merah pada area overexposure", settings.zebraPatternEnabled) {
                    onUpdateSettings(settings.copy(zebraPatternEnabled = it))
                }
                ToggleRow("Histogram Kurva Live", "Grafik eksposur real-time", settings.liveHistogramEnabled) {
                    onUpdateSettings(settings.copy(liveHistogramEnabled = it))
                }
                ToggleRow("Histogram RGB 3-Channel", "Pisahkan kanal merah, hijau & biru", settings.rgbHistogramEnabled) {
                    onUpdateSettings(settings.copy(rgbHistogramEnabled = it))
                }
                ToggleRow("Grain di Viewfinder", null, settings.viewfinderGrainEnabled) {
                    onUpdateSettings(settings.copy(viewfinderGrainEnabled = it))
                }
                ToggleRow("Vignette di Viewfinder", null, settings.viewfinderVignetteEnabled) {
                    onUpdateSettings(settings.copy(viewfinderVignetteEnabled = it))
                }
                ToggleRow("Tone Curve di Viewfinder", null, settings.viewfinderToneCurveEnabled) {
                    onUpdateSettings(settings.copy(viewfinderToneCurveEnabled = it))
                }

                SettingLabel("Metering Mode (Pengukuran Cahaya)")
                ScrollableChipRow {
                    MeteringMode.entries.forEach { mode ->
                        LeicaChip(
                            label = mode.label,
                            selected = settings.meteringMode == mode,
                            onClick = { onUpdateSettings(settings.copy(meteringMode = mode)) }
                        )
                    }
                }

                SettingLabel(stringResource(R.string.grid_overlay_label))
                ScrollableChipRow {
                    GridOverlayOption.entries.forEach { opt ->
                        LeicaChip(
                            label = opt.label,
                            selected = settings.gridOverlay == opt,
                            onClick = { onUpdateSettings(settings.copy(gridOverlay = opt)) }
                        )
                    }
                }

                SettingLabel(stringResource(R.string.interval_timer_label))
                ScrollableChipRow {
                    IntervalTimerOption.entries.forEach { opt ->
                        LeicaChip(
                            label = opt.label,
                            selected = settings.intervalTimer == opt,
                            onClick = { onUpdateSettings(settings.copy(intervalTimer = opt)) }
                        )
                    }
                }
            }

            // 5. MEKANIS & SISTEM
            SettingsGroupCard(
                icon = Icons.Default.Info,
                title = "Mekanis & Sistem",
                subtitle = "Suara shutter, haptik, GPS, penyimpanan & diagnostik"
            ) {
                SettingLabel("Karakter Suara Shutter")
                ScrollableChipRow {
                    LeicaShutterSoundType.entries.forEach { sound ->
                        LeicaChip(
                            label = sound.label,
                            selected = settings.leicaShutterSoundType == sound,
                            onClick = { onUpdateSettings(settings.copy(leicaShutterSoundType = sound)) }
                        )
                    }
                }

                ToggleRow("Suara Shutter Leica M", null, settings.shutterSoundEnabled) {
                    onUpdateSettings(settings.copy(shutterSoundEnabled = it))
                }
                ToggleRow("Haptic Feedback (Dial Mekanis)", null, settings.hapticsEnabled) {
                    onUpdateSettings(settings.copy(hapticsEnabled = it))
                }
                ToggleRow("Tombol Volume sebagai Shutter", null, settings.volumeShutterEnabled) {
                    onUpdateSettings(settings.copy(volumeShutterEnabled = it))
                }
                ToggleRow("Lokasi GPS (Geotagging EXIF)", null, settings.geotaggingEnabled) {
                    onUpdateSettings(settings.copy(geotaggingEnabled = it))
                }

                InfoRow("Penyimpanan Utama", "DCIM / LeicaCam")

                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        val res = TempCacheCleaner.cleanAll(context)
                        val kb = res.bytesFreed / 1024
                        cleanupMsg = "Dibersihkan: ${res.filesDeleted} file ($kb KB)"
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        Icons.Default.CleaningServices,
                        contentDescription = null,
                        tint = LeicaAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Bersihkan Cache & Log Lama", color = LeicaAmber, fontSize = 12.sp)
                }
                cleanupMsg?.let {
                    Text(it, color = LeicaGreen, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                }

                HorizontalDivider(color = LeicaBorder.copy(alpha = 0.6f), thickness = 0.5.dp, modifier = Modifier.padding(vertical = 8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenAbout() }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Tentang Aplikasi & Diagnostik", color = LeicaWhite, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Info sensor, log crash & export/import JSON", color = LeicaGray, fontSize = 11.sp)
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = LeicaGray)
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun WatermarkLivePreview(
    style: WatermarkStyle,
    frameColor: WatermarkFrameColor,
    position: WatermarkPosition,
    fontStyle: WatermarkFontStyle,
    signature: String,
    lensLabel: String,
    lookLabel: String
) {
    val isCustomBar = frameColor != WatermarkFrameColor.WHITE ||
        position != WatermarkPosition.BOTTOM ||
        fontStyle != WatermarkFontStyle.CLASSIC_SERIF

    val barBg by animateColorAsState(
        targetValue = when {
            isCustomBar -> when (frameColor) {
                WatermarkFrameColor.WHITE -> Color.White
                WatermarkFrameColor.BLACK -> Color(0xFF101010)
                WatermarkFrameColor.CREAM_ANALOG -> Color(0xFFF5EFE0)
            }
            style == WatermarkStyle.BLACK_BAR || style == WatermarkStyle.RED_LINE -> Color(0xFF0D0D0D)
            style == WatermarkStyle.CREAM_FILM -> Color(0xFFF4EFE2)
            else -> Color.White
        },
        animationSpec = tween(180),
        label = "wmBarBg"
    )
    val fgColor = if (
        (isCustomBar && frameColor == WatermarkFrameColor.BLACK) ||
        (!isCustomBar && (style == WatermarkStyle.BLACK_BAR || style == WatermarkStyle.RED_LINE))
    ) Color.White else Color(0xFF1B1A18)
    val subColor = if (fgColor == Color.White) Color(0xFFA0A0A5) else Color(0xFF6B655D)
    val fontFamily = when (fontStyle) {
        WatermarkFontStyle.CLASSIC_SERIF -> FontFamily.Serif
        WatermarkFontStyle.MODERN_SANS -> FontFamily.SansSerif
        WatermarkFontStyle.MONO_TYPEWRITER -> FontFamily.Monospace
    }

    val isOverlayStyle = !isCustomBar && (style == WatermarkStyle.MINIMAL_CORNER || style == WatermarkStyle.GLASS_OVERLAY)
    val isGallery = !isCustomBar && style == WatermarkStyle.GALLERY_FRAME
    val isRedLine = !isCustomBar && style == WatermarkStyle.RED_LINE

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isGallery) Color.White else Color(0xFF1A1A1D),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, LeicaBorder, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(if (isGallery) 8.dp else 0.dp)) {
            if (isCustomBar && position == WatermarkPosition.TOP) {
                PreviewBar(barBg, fgColor, subColor, fontFamily, signature, lensLabel, lookLabel, isRedLine = false)
            }

            // Mock photo canvas representing a moody street frame
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF1A222B), Color(0xFF3E332B), Color(0xFF18181A))
                        )
                    )
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        "PREVIEW",
                        color = LeicaAmber,
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp
                    )
                }

                if (isOverlayStyle) {
                    if (style == WatermarkStyle.GLASS_OVERLAY) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0x990E0E10))
                                .border(0.75.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(modifier = Modifier.size(6.dp).background(LeicaRed, CircleShape))
                            Text(
                                "$signature  •  f/2.0  1/250s  ISO 100",
                                color = Color.White,
                                fontSize = 8.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Text(
                            "$signature • $lensLabel • f/2.0 • 1/250s • ISO 100",
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 8.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp)
                        )
                    }
                }
            }

            if (!isOverlayStyle && !(isCustomBar && position == WatermarkPosition.TOP)) {
                PreviewBar(barBg, fgColor, subColor, fontFamily, signature, lensLabel, lookLabel, isRedLine = isRedLine)
            }
        }
    }
}

@Composable
private fun PreviewBar(
    bg: Color,
    fg: Color,
    sub: Color,
    fontFamily: FontFamily,
    signature: String,
    lensLabel: String,
    lookLabel: String,
    isRedLine: Boolean
) {
    Column(modifier = Modifier.fillMaxWidth().background(bg)) {
        if (isRedLine) {
            Box(modifier = Modifier.fillMaxWidth().height(2.dp).background(LeicaRed))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(modifier = Modifier.size(11.dp).background(LeicaRed, CircleShape))
                Column {
                    Text(
                        lensLabel,
                        color = fg,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = fontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "$signature • $lookLabel",
                        color = sub,
                        fontSize = 8.sp,
                        fontFamily = fontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                "f/2.0  1/250s  ISO 100",
                color = fg,
                fontSize = 8.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun QuickSpecPill(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label,
            color = LeicaGray,
            fontSize = 8.sp,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.sp
        )
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            color = LeicaWhite,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
    }
}

@Composable
private fun SettingsGroupCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = LeicaSurface,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(0.75.dp, LeicaBorder.copy(alpha = 0.8f), RoundedCornerShape(22.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(LeicaSurfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = LeicaRed, modifier = Modifier.size(18.dp))
                }
                Column {
                    Text(title, color = LeicaWhite, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(subtitle, color = LeicaGray, fontSize = 11.sp)
                }
            }
            content()
        }
    }
}

@Composable
private fun SettingLabel(text: String) {
    Text(
        text = text,
        color = LeicaAmber,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.4.sp,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
    )
}

@Composable
private fun ScrollableChipRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
private fun LeicaChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontSize = 11.sp, maxLines = 1) },
        shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = LeicaRed.copy(alpha = 0.22f),
            selectedLabelColor = LeicaWhite,
            labelColor = LeicaGray
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = LeicaBorder,
            selectedBorderColor = LeicaRed
        )
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = LeicaWhite, fontSize = 14.sp)
        Text(value, color = LeicaGray, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun ToggleRow(
    label: String,
    description: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, color = LeicaWhite, fontSize = 14.sp)
            if (description != null) {
                Text(description, color = LeicaGray, fontSize = 11.sp)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = LeicaWhite,
                checkedTrackColor = LeicaRed,
                uncheckedThumbColor = LeicaGray,
                uncheckedTrackColor = LeicaSurfaceVariant,
                uncheckedBorderColor = LeicaBorder
            )
        )
    }
}
