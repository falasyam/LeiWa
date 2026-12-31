package com.falasyam.leiwa.model

enum class CameraMode(val label: String) {
    VIDEO("VIDEO"),
    LEITZ_LOOK("LEITZ LOOK"),
    FOTO("FOTO"),
    FASTSHOT("FASTSHOT"),
    PRO("PRO"),
    POTRET("POTRET"),
    MALAM("MALAM"),
    PANORAMA("PANORAMA")
}

enum class FastshotDistance(val label: String, val focusValue: Float) {
    D_0_6("0.6m", 0.88f),
    D_1_2("1.2m", 0.65f),
    D_2_0("2.0m", 0.45f),
    D_5_0("5.0m", 0.22f),
    INFINITY("∞", 0.0f)
}

enum class LeitzLookProfile(val displayName: String, val contrast: Float, val saturation: Float) {
    AUTHENTIC("Leica Authentic", 1.15f, 0.92f),
    VIBRANT("Leica Vibrant", 1.20f, 1.18f),
    LEICA_BLUE("Leica Blue", 1.14f, 0.96f),
    LEICA_CHROME("Leica Chrome", 1.18f, 0.72f),
    BW_NAT("Leica BW NAT", 1.12f, 0.0f),
    MONOCHROM("Leitz Monochrom", 1.30f, 0.0f),
    MONOCHROM_HC("Monochrom HC", 1.65f, 0.0f),
    CINE_CLASSIC("Leitz Cine Classic", 1.10f, 0.85f),
    BLEACH_BYPASS("Bleach Bypass", 1.38f, 0.48f),
    TEAL_BRASS("Teal & Brass", 1.18f, 1.05f),
    CLASSIC_SEPIA("Classic Sepia", 1.16f, 0.35f),
    L_LOG("L-Log (Flat Cine)", 0.78f, 0.65f)
}

enum class LensSimulation(val label: String, val focalMm: Int, val maxAperture: Float, val zoomRatio: Float) {
    SUMMILUX_28("Summilux 28mm f/1.4", 28, 1.4f, 1.0f),
    SUMMICRON_35("Summicron 35mm f/2.0", 35, 2.0f, 1.25f),
    NOCTILUX_50("Noctilux 50mm f/0.95", 50, 0.95f, 1.78f),
    SUMMICRON_75("Summicron 75mm f/2.0", 75, 2.0f, 2.68f),
    SUMMARIT_90("Summarit 90mm f/2.4", 90, 2.4f, 3.21f)
}

enum class CameraLensFacing(val label: String) {
    BACK_MAIN("Main"),
    BACK_ULTRAWIDE("UW"),
    FRONT("Selfie")
}

enum class CaptureFormat(val label: String) {
    JPEG("JPEG"),
    RAW_DNG("DNG RAW"),
    RAW_PLUS_JPEG("DNG RAW + JPEG")
}

enum class LeicaShutterSoundType(val label: String) {
    STANDARD("Standard"),
    M3_CLOTH("M3 Cloth"),
    M6_CLASSIC("M6 Classic"),
    M11_BRASS("M11 Brass")
}

enum class MeteringMode(val label: String) {
    MATRIX("Matrix"),
    CENTER_WEIGHTED("Center"),
    SPOT("Spot")
}

enum class VideoSlowShutter(val label: String, val exposureNanos: Long) {
    AUTO("Auto", 0L),
    S_1_4("1/4s", 250_000_000L),
    S_1_8("1/8s", 125_000_000L),
    S_1_15("1/15s", 66_666_666L),
    S_1_24("1/24s", 41_666_666L),
    S_1_48("1/48s (180°)", 20_833_333L),
    S_1_60("1/60s", 16_666_666L)
}

enum class AspectRatioOption(val label: String, val ratio: Float) {
    RATIO_3_2("3:2 Leica Classic", 3f / 2f),
    RATIO_4_3("4:3 Standard", 4f / 3f),
    RATIO_16_9("16:9 Cinema", 16f / 9f),
    RATIO_1_1("1:1 Square", 1f)
}

data class VideoProfileOption(
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrate: Int,
    val label: String
) {
    val key: String get() = "${width}x${height}@${fps}"
}

enum class VideoResolution(val label: String, val width: Int, val height: Int, val bitrate: Int) {
    FHD_1080P("1080p • 24 FPS", 1920, 1080, 18_000_000),
    UHD_4K("4K • 24 FPS", 3840, 2160, 42_000_000)
}

enum class WatermarkFrameColor(val label: String) {
    WHITE("Putih"),
    BLACK("Hitam"),
    CREAM_ANALOG("Krem Analog")
}

enum class WatermarkPosition(val label: String) {
    BOTTOM("Bawah"),
    TOP("Atas")
}

enum class WatermarkFontStyle(val label: String) {
    CLASSIC_SERIF("Klasik Serif"),
    MODERN_SANS("Modern Sans"),
    MONO_TYPEWRITER("Monospace")
}

enum class WatermarkStyle(val label: String) {
    WHITE_BAR("Putih Klasik"),
    BLACK_BAR("Hitam Matte"),
    MINIMAL_CORNER("Pojok Minimalis"),
    GALLERY_FRAME("Leica Gallery"),
    RED_LINE("Red Line M"),
    CREAM_FILM("Krem Analog"),
    GLASS_OVERLAY("Film Stamp")
}

enum class MonochromOpticalFilter(val label: String) {
    NONE("Netral"),
    YELLOW("Kuning"),
    ORANGE("Oranye"),
    RED("Merah")
}

enum class MonochromToning(val label: String) {
    NEUTRAL("Netral"),
    WARM_SILVER("Warm Silver"),
    SELENIUM("Selenium")
}

enum class BlackMistFilter(val label: String) {
    OFF("Off"),
    QUARTER("1/4"),
    HALF("1/2")
}

enum class StarFilter(val label: String, val points: Int) {
    OFF("Off", 0),
    FOUR("4-Pt", 4),
    SIX("6-Pt", 6),
    EIGHT("8-Pt", 8)
}

enum class TakumarFlare(val label: String, val strength: Float) {
    OFF("Off", 0f),
    SOFT("Soft", 0.5f),
    STRONG("Strong", 1.0f)
}

enum class LeicaBokehSignature(val label: String) {
    STANDARD("Standar"),
    DOC_35MM_BW("35mm B&W"),
    SWIRLY_50MM("50mm Swirl"),
    PORTRAIT_75MM("75mm Potret"),
    SOFT_90MM("90mm Soft")
}

enum class GridOverlayOption(val label: String) {
    NONE("Off"),
    RULE_OF_THIRDS("3x3"),
    GOLDEN_RATIO("Golden"),
    SQUARE("1:1")
}

enum class IntervalTimerOption(val seconds: Int, val label: String) {
    OFF(0, "Off"),
    SEC_2(2, "2s"),
    SEC_5(5, "5s"),
    SEC_10(10, "10s")
}

enum class NightStackMode(val label: String, val frames: Int) {
    MFNR("MFNR 3F", 3),
    LIGHT_TRAIL("Light Trail 6F", 6),
    STAR_TRAIL("Star Trail 8F", 8)
}

enum class SelfTimerOption(val seconds: Int, val label: String) {
    OFF(0, "Off"),
    SEC_3(3, "3s"),
    SEC_10(10, "10s")
}

data class CameraSettings(
    val captureFormat: CaptureFormat = CaptureFormat.RAW_PLUS_JPEG,
    val aspectRatio: AspectRatioOption = AspectRatioOption.RATIO_3_2,
    val defaultLook: LeitzLookProfile = LeitzLookProfile.AUTHENTIC,
    val defaultLens: LensSimulation = LensSimulation.SUMMICRON_35,
    val videoResolution: VideoResolution = VideoResolution.UHD_4K,
    val selectedVideoWidth: Int = 3840,
    val selectedVideoHeight: Int = 2160,
    val selectedVideoFps: Int = 30,
    val videoEisEnabled: Boolean = true,
    val videoCinematicEnabled: Boolean = false,
    val leicaWatermarkEnabled: Boolean = true,
    val bokehSimulation: Boolean = true,
    val lensDistortionCorrection: Boolean = true,
    val classicVignette: Boolean = true,
    val filmGrainEnabled: Boolean = true,
    val toneCurveEnabled: Boolean = true,
    val viewfinderGrainEnabled: Boolean = true,
    val viewfinderVignetteEnabled: Boolean = true,
    val viewfinderToneCurveEnabled: Boolean = true,
    val audioGain: Float = 1.0f,
    val useExternalMic: Boolean = false,
    val watermarkStyle: WatermarkStyle = WatermarkStyle.WHITE_BAR,
    val watermarkSignature: String = "Shot on LeiWa",
    val watermarkBadgeText: String = "",
    val watermarkShowDate: Boolean = false,
    val watermarkShowGps: Boolean = false,
    val watermarkFrameColor: WatermarkFrameColor = WatermarkFrameColor.WHITE,
    val watermarkPosition: WatermarkPosition = WatermarkPosition.BOTTOM,
    val watermarkFontStyle: WatermarkFontStyle = WatermarkFontStyle.CLASSIC_SERIF,
    val slowMotionEnabled: Boolean = false,
    val customLutUri: String? = null,
    val volumeShutterEnabled: Boolean = true,
    val rgbHistogramEnabled: Boolean = true,
    val gridOverlay: GridOverlayOption = GridOverlayOption.RULE_OF_THIRDS,
    val meteringMode: MeteringMode = MeteringMode.MATRIX,
    val videoSlowShutter: VideoSlowShutter = VideoSlowShutter.AUTO,
    // Leica Gimmicks (all toggleable)
    val rangefinderPatchEnabled: Boolean = false,
    val dofScaleEnabled: Boolean = true,
    val leicaMdModeEnabled: Boolean = false,
    val vintageHalationEnabled: Boolean = false,
    val vintageSwirlyBokehEnabled: Boolean = false,
    val leicaShutterSoundType: LeicaShutterSoundType = LeicaShutterSoundType.M6_CLASSIC,
    val monochromFilter: MonochromOpticalFilter = MonochromOpticalFilter.ORANGE,
    val monochromToning: MonochromToning = MonochromToning.NEUTRAL,
    val blackMistFilter: BlackMistFilter = BlackMistFilter.OFF,
    val starFilter: StarFilter = StarFilter.OFF,
    val takumarFlare: TakumarFlare = TakumarFlare.OFF,
    val leicaBokehSignature: LeicaBokehSignature = LeicaBokehSignature.PORTRAIT_75MM,
    val lookIntensity: Float = 1.0f,
    val styleTone: Float = 0f,       // -1f..+1f (exposure/brightness curve)
    val styleTonality: Float = 0f,   // -1f..+1f (cool <-> warm)
    val styleTexture: Float = 0f,    // -1f..+1f (micro-contrast / sharpness)
    val autoStraightenEnabled: Boolean = false,
    val perspectiveControlEnabled: Boolean = false,
    val intervalTimer: IntervalTimerOption = IntervalTimerOption.OFF,
    val nightStackMode: NightStackMode = NightStackMode.MFNR,
    val framelinesEnabled: Boolean = true,
    val horizonLevelEnabled: Boolean = true,
    val focusPeakingEnabled: Boolean = false,
    val zebraPatternEnabled: Boolean = false,
    val liveHistogramEnabled: Boolean = true,
    val shutterSoundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val geotaggingEnabled: Boolean = false
)

data class CameraUiState(
    val currentMode: CameraMode = CameraMode.FOTO,
    val activeLook: LeitzLookProfile = LeitzLookProfile.AUTHENTIC,
    val activeLens: LensSimulation = LensSimulation.SUMMICRON_35,
    val lensFacing: CameraLensFacing = CameraLensFacing.BACK_MAIN,
    val selfTimer: SelfTimerOption = SelfTimerOption.OFF,
    val timerCountdown: Int = 0,
    val zoomRatio: Float = 1.25f,
    val iso: Int = 100,
    val shutterSpeedDenominator: Int = 250,
    val longExposureSeconds: Float = 0f, // 0 = pakai 1/shutterSpeedDenominator; 1..30 = Long Exposure; -1 = Bulb
    val exposureCompensation: Int = 0,
    val focusDistance: Float = 0.0f,
    val whiteBalanceKelvin: Int = 5200,
    val bracketingEnabled: Boolean = false,
    val portraitAperture: Float = 1.4f,
    val isManualMode: Boolean = false,
    val isRecordingVideo: Boolean = false,
    val recordingSeconds: Int = 0,
    val audioLevel: Float = 0f,
    val horizonAngleDegrees: Float = 0f,
    val pitchAngleDegrees: Float = 0f,
    val intervalRunning: Boolean = false,
    val intervalShotCount: Int = 0,
    val isBursting: Boolean = false,
    val burstShotCount: Int = 0,
    val isFrontFlashActive: Boolean = false,
    val isAeAfLocked: Boolean = false,
    val aeAfLockNormX: Float? = null,
    val aeAfLockNormY: Float? = null,
    val panoramaFrameCount: Int = 0,
    val isPanoramaCapturing: Boolean = false,
    val supportedVideoProfiles: List<VideoProfileOption> = emptyList(),
    val sensorDiagnostics: String = "Membaca kapabilitas sensor...",
    val customRecipes: List<CameraRecipe> = emptyList(),
    val isHorizonLevel: Boolean = true,
    val focusPoint: Pair<Float, Float>? = null, // Normalized 0..1
    val aeLocked: Boolean = false,
    val lastCapturedInfo: String? = null,
    val settings: CameraSettings = CameraSettings(),
    val flashEnabled: Boolean = false,
    val histogramBins: List<Float> = List(32) { 0.05f },
    val histogramRedBins: List<Float> = List(32) { 0.05f },
    val histogramGreenBins: List<Float> = List(32) { 0.05f },
    val histogramBlueBins: List<Float> = List(32) { 0.05f },
    val focusPeakingPoints: List<Pair<Float, Float>> = emptyList(),
    val zebraBlocks: List<Pair<Float, Float>> = emptyList()
)
