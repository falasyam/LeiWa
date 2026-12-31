package com.falasyam.leiwa.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.falasyam.leiwa.model.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "leiwa_settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val CAPTURE_FORMAT = stringPreferencesKey("capture_format")
        val DEFAULT_LOOK = stringPreferencesKey("default_look")
        val DEFAULT_LENS = stringPreferencesKey("default_lens")
        val WATERMARK = booleanPreferencesKey("watermark_enabled")
        val VIDEO_4K = booleanPreferencesKey("video_4k_enabled")
        val VIDEO_WIDTH = intPreferencesKey("video_width")
        val VIDEO_HEIGHT = intPreferencesKey("video_height")
        val VIDEO_FPS = intPreferencesKey("video_fps")
        val VIDEO_EIS = booleanPreferencesKey("video_eis_enabled")
        val VIDEO_CINEMATIC = booleanPreferencesKey("video_cinematic_enabled")
        val BOKEH = booleanPreferencesKey("bokeh_enabled")
        val DISTORTION = booleanPreferencesKey("distortion_correction")
        val VIGNETTE = booleanPreferencesKey("classic_vignette")
        val FILM_GRAIN = booleanPreferencesKey("film_grain_enabled")
        val TONE_CURVE = booleanPreferencesKey("tone_curve_enabled")
        val VIEWFINDER_GRAIN = booleanPreferencesKey("viewfinder_grain_enabled")
        val VIEWFINDER_VIGNETTE = booleanPreferencesKey("viewfinder_vignette_enabled")
        val VIEWFINDER_TONE_CURVE = booleanPreferencesKey("viewfinder_tone_curve_enabled")
        val FRAMELINES = booleanPreferencesKey("framelines_enabled")
        val HORIZON = booleanPreferencesKey("horizon_enabled")
        val PEAKING = booleanPreferencesKey("focus_peaking")
        val ZEBRA = booleanPreferencesKey("zebra_pattern")
        val HISTOGRAM = booleanPreferencesKey("live_histogram")
        val SHUTTER_SOUND = booleanPreferencesKey("shutter_sound")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
        val GEOTAG = booleanPreferencesKey("geotagging_enabled")
        val AUDIO_GAIN = floatPreferencesKey("audio_gain")
        val EXTERNAL_MIC = booleanPreferencesKey("external_mic")
        val WATERMARK_STYLE = stringPreferencesKey("watermark_style")
        val WATERMARK_SIGNATURE = stringPreferencesKey("watermark_signature")
        val WATERMARK_BADGE_TEXT = stringPreferencesKey("watermark_badge_text")
        val WATERMARK_SHOW_DATE = booleanPreferencesKey("watermark_show_date")
        val WATERMARK_SHOW_GPS = booleanPreferencesKey("watermark_show_gps")
        val CUSTOM_LUT_URI = stringPreferencesKey("custom_lut_uri")
        val VOLUME_SHUTTER = booleanPreferencesKey("volume_shutter")
        val RGB_HISTOGRAM = booleanPreferencesKey("rgb_histogram")
        val GRID_OVERLAY = stringPreferencesKey("grid_overlay")
        val METERING_MODE = stringPreferencesKey("metering_mode")
        val ASPECT_RATIO = stringPreferencesKey("aspect_ratio")
        val VIDEO_SLOW_SHUTTER = stringPreferencesKey("video_slow_shutter")
        val RANGEFINDER_PATCH = booleanPreferencesKey("rangefinder_patch")
        val DOF_SCALE = booleanPreferencesKey("dof_scale")
        val LEICA_MD_MODE = booleanPreferencesKey("leica_md_mode")
        val VINTAGE_HALATION = booleanPreferencesKey("vintage_halation")
        val VINTAGE_SWIRLY = booleanPreferencesKey("vintage_swirly")
        val LEICA_SHUTTER_SOUND = stringPreferencesKey("leica_shutter_sound")
        val MONOCHROM_FILTER = stringPreferencesKey("monochrom_filter")
        val MONOCHROM_TONING = stringPreferencesKey("monochrom_toning")
        val BLACK_MIST_FILTER = stringPreferencesKey("black_mist_filter")
        val STAR_FILTER = stringPreferencesKey("star_filter")
        val TAKUMAR_FLARE = stringPreferencesKey("takumar_flare")
        val BOKEH_SIGNATURE = stringPreferencesKey("leica_bokeh_signature")
        val LOOK_INTENSITY = floatPreferencesKey("look_intensity")
        val STYLE_TONE = floatPreferencesKey("style_tone")
        val STYLE_TONALITY = floatPreferencesKey("style_tonality")
        val STYLE_TEXTURE = floatPreferencesKey("style_texture")
        val AUTO_STRAIGHTEN = booleanPreferencesKey("auto_straighten_enabled")
        val PERSPECTIVE_CONTROL = booleanPreferencesKey("perspective_control_enabled")
        val WATERMARK_FRAME_COLOR = stringPreferencesKey("watermark_frame_color")
        val WATERMARK_POSITION = stringPreferencesKey("watermark_position")
        val WATERMARK_FONT_STYLE = stringPreferencesKey("watermark_font_style")
        val SLOW_MOTION_ENABLED = booleanPreferencesKey("slow_motion_enabled")
        val INTERVAL_TIMER = stringPreferencesKey("interval_timer")
        val NIGHT_STACK_MODE = stringPreferencesKey("night_stack_mode")
        val CUSTOM_RECIPES = stringPreferencesKey("custom_recipes_serialized")
    }

    val settingsFlow: Flow<CameraSettings> = context.dataStore.data.map { prefs ->
        CameraSettings(
            captureFormat = prefs[Keys.CAPTURE_FORMAT]?.let { n -> CaptureFormat.entries.find { it.name == n } } ?: CaptureFormat.RAW_PLUS_JPEG,
            defaultLook = prefs[Keys.DEFAULT_LOOK]?.let { n -> LeitzLookProfile.entries.find { it.name == n } } ?: LeitzLookProfile.AUTHENTIC,
            defaultLens = prefs[Keys.DEFAULT_LENS]?.let { n -> LensSimulation.entries.find { it.name == n } } ?: LensSimulation.SUMMICRON_35,
            leicaWatermarkEnabled = prefs[Keys.WATERMARK] ?: true,
            videoResolution = if (prefs[Keys.VIDEO_4K] == false) VideoResolution.FHD_1080P else VideoResolution.UHD_4K,
            selectedVideoWidth = prefs[Keys.VIDEO_WIDTH] ?: 3840,
            selectedVideoHeight = prefs[Keys.VIDEO_HEIGHT] ?: 2160,
            selectedVideoFps = prefs[Keys.VIDEO_FPS] ?: 30,
            videoEisEnabled = prefs[Keys.VIDEO_EIS] ?: true,
            videoCinematicEnabled = prefs[Keys.VIDEO_CINEMATIC] ?: false,
            bokehSimulation = prefs[Keys.BOKEH] ?: true,
            lensDistortionCorrection = prefs[Keys.DISTORTION] ?: true,
            classicVignette = prefs[Keys.VIGNETTE] ?: true,
            filmGrainEnabled = prefs[Keys.FILM_GRAIN] ?: true,
            toneCurveEnabled = prefs[Keys.TONE_CURVE] ?: true,
            viewfinderGrainEnabled = prefs[Keys.VIEWFINDER_GRAIN] ?: true,
            viewfinderVignetteEnabled = prefs[Keys.VIEWFINDER_VIGNETTE] ?: true,
            viewfinderToneCurveEnabled = prefs[Keys.VIEWFINDER_TONE_CURVE] ?: true,
            framelinesEnabled = prefs[Keys.FRAMELINES] ?: true,
            horizonLevelEnabled = prefs[Keys.HORIZON] ?: true,
            focusPeakingEnabled = prefs[Keys.PEAKING] ?: false,
            zebraPatternEnabled = prefs[Keys.ZEBRA] ?: false,
            liveHistogramEnabled = prefs[Keys.HISTOGRAM] ?: true,
            shutterSoundEnabled = prefs[Keys.SHUTTER_SOUND] ?: true,
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            geotaggingEnabled = prefs[Keys.GEOTAG] ?: false,
            audioGain = prefs[Keys.AUDIO_GAIN] ?: 1.0f,
            useExternalMic = prefs[Keys.EXTERNAL_MIC] ?: false,
            watermarkStyle = prefs[Keys.WATERMARK_STYLE]?.let { name -> WatermarkStyle.entries.find { it.name == name } } ?: WatermarkStyle.WHITE_BAR,
            watermarkSignature = prefs[Keys.WATERMARK_SIGNATURE] ?: "Shot on LeiWa",
            watermarkBadgeText = prefs[Keys.WATERMARK_BADGE_TEXT] ?: "",
            watermarkShowDate = prefs[Keys.WATERMARK_SHOW_DATE] ?: false,
            watermarkShowGps = prefs[Keys.WATERMARK_SHOW_GPS] ?: false,
            customLutUri = prefs[Keys.CUSTOM_LUT_URI],
            volumeShutterEnabled = prefs[Keys.VOLUME_SHUTTER] ?: true,
            rgbHistogramEnabled = prefs[Keys.RGB_HISTOGRAM] ?: true,
            gridOverlay = prefs[Keys.GRID_OVERLAY]?.let { n -> GridOverlayOption.entries.find { it.name == n } } ?: GridOverlayOption.RULE_OF_THIRDS,
            meteringMode = prefs[Keys.METERING_MODE]?.let { n -> MeteringMode.entries.find { it.name == n } } ?: MeteringMode.MATRIX,
            aspectRatio = prefs[Keys.ASPECT_RATIO]?.let { n -> AspectRatioOption.entries.find { it.name == n } } ?: AspectRatioOption.RATIO_3_2,
            videoSlowShutter = prefs[Keys.VIDEO_SLOW_SHUTTER]?.let { n -> VideoSlowShutter.entries.find { it.name == n } } ?: VideoSlowShutter.AUTO,
            rangefinderPatchEnabled = prefs[Keys.RANGEFINDER_PATCH] ?: false,
            dofScaleEnabled = prefs[Keys.DOF_SCALE] ?: true,
            leicaMdModeEnabled = prefs[Keys.LEICA_MD_MODE] ?: false,
            vintageHalationEnabled = prefs[Keys.VINTAGE_HALATION] ?: false,
            vintageSwirlyBokehEnabled = prefs[Keys.VINTAGE_SWIRLY] ?: false,
            leicaShutterSoundType = prefs[Keys.LEICA_SHUTTER_SOUND]?.let { n -> LeicaShutterSoundType.entries.find { it.name == n } } ?: LeicaShutterSoundType.M6_CLASSIC,
            monochromFilter = prefs[Keys.MONOCHROM_FILTER]?.let { n -> MonochromOpticalFilter.entries.find { it.name == n } } ?: MonochromOpticalFilter.ORANGE,
            monochromToning = prefs[Keys.MONOCHROM_TONING]?.let { n -> MonochromToning.entries.find { it.name == n } } ?: MonochromToning.NEUTRAL,
            blackMistFilter = prefs[Keys.BLACK_MIST_FILTER]?.let { n -> BlackMistFilter.entries.find { it.name == n } } ?: BlackMistFilter.OFF,
            starFilter = prefs[Keys.STAR_FILTER]?.let { n -> StarFilter.entries.find { it.name == n } } ?: StarFilter.OFF,
            takumarFlare = prefs[Keys.TAKUMAR_FLARE]?.let { n -> TakumarFlare.entries.find { it.name == n } } ?: TakumarFlare.OFF,
            leicaBokehSignature = prefs[Keys.BOKEH_SIGNATURE]?.let { n -> LeicaBokehSignature.entries.find { it.name == n } } ?: LeicaBokehSignature.PORTRAIT_75MM,
            lookIntensity = (prefs[Keys.LOOK_INTENSITY] ?: 1.0f).coerceIn(0f, 1f),
            styleTone = (prefs[Keys.STYLE_TONE] ?: 0f).coerceIn(-1f, 1f),
            styleTonality = (prefs[Keys.STYLE_TONALITY] ?: 0f).coerceIn(-1f, 1f),
            styleTexture = (prefs[Keys.STYLE_TEXTURE] ?: 0f).coerceIn(-1f, 1f),
            autoStraightenEnabled = prefs[Keys.AUTO_STRAIGHTEN] ?: false,
            perspectiveControlEnabled = prefs[Keys.PERSPECTIVE_CONTROL] ?: false,
            watermarkFrameColor = prefs[Keys.WATERMARK_FRAME_COLOR]?.let { n -> WatermarkFrameColor.entries.find { it.name == n } } ?: WatermarkFrameColor.WHITE,
            watermarkPosition = prefs[Keys.WATERMARK_POSITION]?.let { n -> WatermarkPosition.entries.find { it.name == n } } ?: WatermarkPosition.BOTTOM,
            watermarkFontStyle = prefs[Keys.WATERMARK_FONT_STYLE]?.let { n -> WatermarkFontStyle.entries.find { it.name == n } } ?: WatermarkFontStyle.CLASSIC_SERIF,
            slowMotionEnabled = prefs[Keys.SLOW_MOTION_ENABLED] ?: false,
            intervalTimer = prefs[Keys.INTERVAL_TIMER]?.let { n -> IntervalTimerOption.entries.find { it.name == n } } ?: IntervalTimerOption.OFF,
            nightStackMode = prefs[Keys.NIGHT_STACK_MODE]?.let { n -> NightStackMode.entries.find { it.name == n } } ?: NightStackMode.MFNR
        )
    }

    val customRecipesFlow: Flow<List<CameraRecipe>> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.CUSTOM_RECIPES] ?: return@map emptyList()
        raw.split(";;").mapNotNull { entry ->
            val p = entry.split("|")
            if (p.size >= 8) {
                val look = LeitzLookProfile.entries.find { it.name == p[2] } ?: LeitzLookProfile.AUTHENTIC
                CameraRecipe(
                    id = p[0],
                    name = p[1],
                    look = look,
                    iso = p[3].toIntOrNull() ?: 100,
                    shutterDenominator = p[4].toIntOrNull() ?: 250,
                    wbKelvin = p[5].toIntOrNull() ?: 5200,
                    grainEnabled = p[6].toBoolean(),
                    vignetteEnabled = p[7].toBoolean()
                )
            } else null
        }
    }

    suspend fun saveCustomRecipes(recipes: List<CameraRecipe>) {
        val serialized = recipes.joinToString(";;") { r ->
            listOf(r.id, r.name, r.look.name, r.iso, r.shutterDenominator, r.wbKelvin, r.grainEnabled, r.vignetteEnabled).joinToString("|")
        }
        context.dataStore.edit { prefs -> prefs[Keys.CUSTOM_RECIPES] = serialized }
    }

    fun exportToJson(settings: CameraSettings, recipes: List<CameraRecipe>): String {
        val root = org.json.JSONObject()
        val sObj = org.json.JSONObject().apply {
            put("videoWidth", settings.selectedVideoWidth)
            put("videoHeight", settings.selectedVideoHeight)
            put("videoFps", settings.selectedVideoFps)
            put("videoEisEnabled", settings.videoEisEnabled)
            put("watermarkEnabled", settings.leicaWatermarkEnabled)
            put("watermarkStyle", settings.watermarkStyle.name)
            put("watermarkSignature", settings.watermarkSignature)
            put("classicVignette", settings.classicVignette)
            put("filmGrainEnabled", settings.filmGrainEnabled)
            put("toneCurveEnabled", settings.toneCurveEnabled)
            put("viewfinderGrainEnabled", settings.viewfinderGrainEnabled)
            put("viewfinderVignetteEnabled", settings.viewfinderVignetteEnabled)
            put("viewfinderToneCurveEnabled", settings.viewfinderToneCurveEnabled)
            put("gridOverlay", settings.gridOverlay.name)
            put("intervalTimer", settings.intervalTimer.name)
            put("audioGain", settings.audioGain.toDouble())
            put("useExternalMic", settings.useExternalMic)
            put("volumeShutterEnabled", settings.volumeShutterEnabled)
            put("rgbHistogramEnabled", settings.rgbHistogramEnabled)
            put("geotaggingEnabled", settings.geotaggingEnabled)
            put("hapticsEnabled", settings.hapticsEnabled)
        }
        root.put("settings", sObj)
        val rArr = org.json.JSONArray()
        recipes.forEach { r ->
            rArr.put(org.json.JSONObject().apply {
                put("id", r.id)
                put("name", r.name)
                put("look", r.look.name)
                put("iso", r.iso)
                put("shutterDenominator", r.shutterDenominator)
                put("wbKelvin", r.wbKelvin)
                put("grainEnabled", r.grainEnabled)
                put("vignetteEnabled", r.vignetteEnabled)
            })
        }
        root.put("recipes", rArr)
        return root.toString(2)
    }

    suspend fun importFromJson(json: String): Pair<CameraSettings?, List<CameraRecipe>> {
        return try {
            val root = org.json.JSONObject(json)
            val sObj = root.optJSONObject("settings")
            val importedSettings = sObj?.let {
                CameraSettings(
                    selectedVideoWidth = it.optInt("videoWidth", 3840),
                    selectedVideoHeight = it.optInt("videoHeight", 2160),
                    selectedVideoFps = it.optInt("videoFps", 30),
                    videoEisEnabled = it.optBoolean("videoEisEnabled", true),
                    leicaWatermarkEnabled = it.optBoolean("watermarkEnabled", true),
                    watermarkStyle = WatermarkStyle.entries.find { w -> w.name == it.optString("watermarkStyle") } ?: WatermarkStyle.WHITE_BAR,
                    watermarkSignature = it.optString("watermarkSignature", "Shot on LeiWa"),
                    classicVignette = it.optBoolean("classicVignette", true),
                    filmGrainEnabled = it.optBoolean("filmGrainEnabled", true),
                    toneCurveEnabled = it.optBoolean("toneCurveEnabled", true),
                    viewfinderGrainEnabled = it.optBoolean("viewfinderGrainEnabled", true),
                    viewfinderVignetteEnabled = it.optBoolean("viewfinderVignetteEnabled", true),
                    viewfinderToneCurveEnabled = it.optBoolean("viewfinderToneCurveEnabled", true),
                    gridOverlay = GridOverlayOption.entries.find { g -> g.name == it.optString("gridOverlay") } ?: GridOverlayOption.RULE_OF_THIRDS,
                    intervalTimer = IntervalTimerOption.entries.find { t -> t.name == it.optString("intervalTimer") } ?: IntervalTimerOption.OFF,
                    audioGain = it.optDouble("audioGain", 1.0).toFloat(),
                    useExternalMic = it.optBoolean("useExternalMic", false),
                    volumeShutterEnabled = it.optBoolean("volumeShutterEnabled", true),
                    rgbHistogramEnabled = it.optBoolean("rgbHistogramEnabled", true),
                    geotaggingEnabled = it.optBoolean("geotaggingEnabled", false),
                    hapticsEnabled = it.optBoolean("hapticsEnabled", true)
                )
            }
            val importedRecipes = mutableListOf<CameraRecipe>()
            val rArr = root.optJSONArray("recipes")
            if (rArr != null) {
                for (i in 0 until rArr.length()) {
                    val o = rArr.getJSONObject(i)
                    importedRecipes.add(
                        CameraRecipe(
                            id = o.optString("id", "imp_${System.currentTimeMillis()}_$i"),
                            name = o.optString("name", "Imported ${i + 1}"),
                            look = LeitzLookProfile.entries.find { l -> l.name == o.optString("look") } ?: LeitzLookProfile.AUTHENTIC,
                            iso = o.optInt("iso", 100),
                            shutterDenominator = o.optInt("shutterDenominator", 250),
                            wbKelvin = o.optInt("wbKelvin", 5200),
                            grainEnabled = o.optBoolean("grainEnabled", true),
                            vignetteEnabled = o.optBoolean("vignetteEnabled", true)
                        )
                    )
                }
            }
            if (importedSettings != null) saveSettings(importedSettings)
            if (importedRecipes.isNotEmpty()) saveCustomRecipes(importedRecipes)
            Pair(importedSettings, importedRecipes)
        } catch (_: Exception) {
            Pair(null, emptyList())
        }
    }

    suspend fun saveSettings(s: CameraSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.CAPTURE_FORMAT] = s.captureFormat.name
            prefs[Keys.DEFAULT_LOOK] = s.defaultLook.name
            prefs[Keys.DEFAULT_LENS] = s.defaultLens.name
            prefs[Keys.WATERMARK] = s.leicaWatermarkEnabled
            prefs[Keys.VIDEO_4K] = (s.videoResolution == VideoResolution.UHD_4K)
            prefs[Keys.VIDEO_WIDTH] = s.selectedVideoWidth
            prefs[Keys.VIDEO_HEIGHT] = s.selectedVideoHeight
            prefs[Keys.VIDEO_FPS] = s.selectedVideoFps
            prefs[Keys.VIDEO_EIS] = s.videoEisEnabled
            prefs[Keys.VIDEO_CINEMATIC] = s.videoCinematicEnabled
            prefs[Keys.BOKEH] = s.bokehSimulation
            prefs[Keys.DISTORTION] = s.lensDistortionCorrection
            prefs[Keys.VIGNETTE] = s.classicVignette
            prefs[Keys.FILM_GRAIN] = s.filmGrainEnabled
            prefs[Keys.TONE_CURVE] = s.toneCurveEnabled
            prefs[Keys.VIEWFINDER_GRAIN] = s.viewfinderGrainEnabled
            prefs[Keys.VIEWFINDER_VIGNETTE] = s.viewfinderVignetteEnabled
            prefs[Keys.VIEWFINDER_TONE_CURVE] = s.viewfinderToneCurveEnabled
            prefs[Keys.FRAMELINES] = s.framelinesEnabled
            prefs[Keys.HORIZON] = s.horizonLevelEnabled
            prefs[Keys.PEAKING] = s.focusPeakingEnabled
            prefs[Keys.ZEBRA] = s.zebraPatternEnabled
            prefs[Keys.HISTOGRAM] = s.liveHistogramEnabled
            prefs[Keys.SHUTTER_SOUND] = s.shutterSoundEnabled
            prefs[Keys.HAPTICS] = s.hapticsEnabled
            prefs[Keys.GEOTAG] = s.geotaggingEnabled
            prefs[Keys.AUDIO_GAIN] = s.audioGain
            prefs[Keys.EXTERNAL_MIC] = s.useExternalMic
            prefs[Keys.WATERMARK_STYLE] = s.watermarkStyle.name
            prefs[Keys.WATERMARK_SIGNATURE] = s.watermarkSignature
            prefs[Keys.WATERMARK_BADGE_TEXT] = s.watermarkBadgeText
            prefs[Keys.WATERMARK_SHOW_DATE] = s.watermarkShowDate
            prefs[Keys.WATERMARK_SHOW_GPS] = s.watermarkShowGps
            if (s.customLutUri != null) prefs[Keys.CUSTOM_LUT_URI] = s.customLutUri else prefs.remove(Keys.CUSTOM_LUT_URI)
            prefs[Keys.VOLUME_SHUTTER] = s.volumeShutterEnabled
            prefs[Keys.RGB_HISTOGRAM] = s.rgbHistogramEnabled
            prefs[Keys.GRID_OVERLAY] = s.gridOverlay.name
            prefs[Keys.METERING_MODE] = s.meteringMode.name
            prefs[Keys.ASPECT_RATIO] = s.aspectRatio.name
            prefs[Keys.VIDEO_SLOW_SHUTTER] = s.videoSlowShutter.name
            prefs[Keys.RANGEFINDER_PATCH] = s.rangefinderPatchEnabled
            prefs[Keys.DOF_SCALE] = s.dofScaleEnabled
            prefs[Keys.LEICA_MD_MODE] = s.leicaMdModeEnabled
            prefs[Keys.VINTAGE_HALATION] = s.vintageHalationEnabled
            prefs[Keys.VINTAGE_SWIRLY] = s.vintageSwirlyBokehEnabled
            prefs[Keys.LEICA_SHUTTER_SOUND] = s.leicaShutterSoundType.name
            prefs[Keys.MONOCHROM_FILTER] = s.monochromFilter.name
            prefs[Keys.MONOCHROM_TONING] = s.monochromToning.name
            prefs[Keys.BLACK_MIST_FILTER] = s.blackMistFilter.name
            prefs[Keys.STAR_FILTER] = s.starFilter.name
            prefs[Keys.TAKUMAR_FLARE] = s.takumarFlare.name
            prefs[Keys.BOKEH_SIGNATURE] = s.leicaBokehSignature.name
            prefs[Keys.LOOK_INTENSITY] = s.lookIntensity
            prefs[Keys.STYLE_TONE] = s.styleTone
            prefs[Keys.STYLE_TONALITY] = s.styleTonality
            prefs[Keys.STYLE_TEXTURE] = s.styleTexture
            prefs[Keys.AUTO_STRAIGHTEN] = s.autoStraightenEnabled
            prefs[Keys.PERSPECTIVE_CONTROL] = s.perspectiveControlEnabled
            prefs[Keys.WATERMARK_FRAME_COLOR] = s.watermarkFrameColor.name
            prefs[Keys.WATERMARK_POSITION] = s.watermarkPosition.name
            prefs[Keys.WATERMARK_FONT_STYLE] = s.watermarkFontStyle.name
            prefs[Keys.SLOW_MOTION_ENABLED] = s.slowMotionEnabled
            prefs[Keys.INTERVAL_TIMER] = s.intervalTimer.name
            prefs[Keys.NIGHT_STACK_MODE] = s.nightStackMode.name
        }
    }
}
