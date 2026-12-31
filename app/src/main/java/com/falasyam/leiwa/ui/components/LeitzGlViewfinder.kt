package com.falasyam.leiwa.ui.components

import android.graphics.SurfaceTexture
import android.opengl.GLSurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.falasyam.leiwa.camera.gl.LeitzGlRenderer
import com.falasyam.leiwa.model.BlackMistFilter
import com.falasyam.leiwa.model.LeitzLookProfile
import com.falasyam.leiwa.model.LensSimulation
import com.falasyam.leiwa.model.MonochromOpticalFilter
import com.falasyam.leiwa.model.MonochromToning
import com.falasyam.leiwa.model.StarFilter
import com.falasyam.leiwa.model.TakumarFlare

@Composable
fun LeitzGlViewfinder(
    modifier: Modifier = Modifier,
    activeLook: LeitzLookProfile,
    activeLens: LensSimulation = LensSimulation.SUMMICRON_35,
    lookIntensity: Float = 1.0f,
    monochromFilter: MonochromOpticalFilter = MonochromOpticalFilter.ORANGE,
    monochromToning: MonochromToning = MonochromToning.NEUTRAL,
    blackMistFilter: BlackMistFilter = BlackMistFilter.OFF,
    starFilter: StarFilter = StarFilter.OFF,
    takumarFlare: TakumarFlare = TakumarFlare.OFF,
    customLutUri: String? = null,
    enableVignette: Boolean,
    enableGrain: Boolean,
    enableToneCurve: Boolean,
    enableFocusPeaking: Boolean = false,
    enableZebra: Boolean = false,
    enableHalation: Boolean = false,
    enableSwirlyBokeh: Boolean = false,
    onSurfaceReady: (SurfaceTexture) -> Unit
) {
    val context = LocalContext.current
    val renderer = remember {
        LeitzGlRenderer(context, onSurfaceReady)
    }

    renderer.activeLook = activeLook
    renderer.activeLens = activeLens
    renderer.lookIntensity = lookIntensity
    renderer.monochromFilter = monochromFilter
    renderer.monochromToning = monochromToning
    renderer.blackMistFilter = blackMistFilter
    renderer.starFilter = starFilter
    renderer.takumarFlare = takumarFlare
    renderer.customLutUri = customLutUri
    renderer.enableVignette = enableVignette
    renderer.enableGrain = enableGrain
    renderer.enableToneCurve = enableToneCurve
    renderer.enableFocusPeaking = enableFocusPeaking
    renderer.enableZebra = enableZebra
    renderer.enableHalation = enableHalation
    renderer.enableSwirlyBokeh = enableSwirlyBokeh

    DisposableEffect(Unit) {
        onDispose {
            renderer.release()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            GLSurfaceView(ctx).apply {
                setEGLContextClientVersion(2)
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            }
        }
    )
}
