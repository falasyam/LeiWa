package com.falasyam.leiwa.ui.screens

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.falasyam.leiwa.camera.ColorGrading
import com.falasyam.leiwa.model.LeitzLookProfile
import com.falasyam.leiwa.model.WatermarkStyle
import androidx.compose.ui.res.stringResource
import com.falasyam.leiwa.R
import com.falasyam.leiwa.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DarkroomEditorScreen(
    imageUri: Uri,
    onBack: () -> Unit,
    onSaved: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var baseBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var exposure by remember { mutableStateOf(0f) }      // -50 .. +50
    var contrast by remember { mutableStateOf(1.0f) }    // 0.6 .. 1.6
    var addGrain by remember { mutableStateOf(false) }
    var addVignette by remember { mutableStateOf(false) }
    var addWatermark by remember { mutableStateOf(false) }
    var enableLightLeak by remember { mutableStateOf(false) }
    var enableFilmFrame35mm by remember { mutableStateOf(false) }
    var cropMode by remember { mutableStateOf("Asli") }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(imageUri) {
        baseBitmap = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openInputStream(imageUri)?.use { s ->
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    BitmapFactory.decodeStream(s, null, opts)
                }
            } catch (_: Exception) { null }
        }
    }

    val previewBitmap by produceState<Bitmap?>(null, baseBitmap, exposure, contrast, addGrain, addVignette, addWatermark, cropMode, enableLightLeak, enableFilmFrame35mm) {
        val src = baseBitmap ?: return@produceState
        value = withContext(Dispatchers.Default) {
            renderEditedBitmap(src, exposure, contrast, addGrain, addVignette, addWatermark, cropMode, enableLightLeak, enableFilmFrame35mm)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.darkroom_title), color = LeicaWhite) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.back), tint = LeicaWhite)
                    }
                },
                actions = {
                    IconButton(
                        enabled = !isSaving && previewBitmap != null,
                        onClick = {
                            val bmp = previewBitmap ?: return@IconButton
                            isSaving = true
                            scope.launch {
                                val name = withContext(Dispatchers.IO) { saveEditedPhoto(context, bmp, imageUri) }
                                isSaving = false
                                onSaved("Tersimpan: $name")
                            }
                        }
                    ) {
                        Icon(Icons.Default.Check, contentDescription = stringResource(R.string.save), tint = LeicaRed)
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
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(LeicaSurface),
                contentAlignment = Alignment.Center
            ) {
                previewBitmap?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(8.dp)
                    )
                } ?: CircularProgressIndicator(color = LeicaRed)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                Text("Exposure: ${exposure.toInt()}", color = LeicaWhite, fontSize = 12.sp)
                Slider(
                    value = exposure,
                    onValueChange = { exposure = it },
                    valueRange = -50f..50f,
                    colors = SliderDefaults.colors(thumbColor = LeicaRed, activeTrackColor = LeicaAmber)
                )

                Text("Contrast: ${"%.2f".format(contrast)}x", color = LeicaWhite, fontSize = 12.sp)
                Slider(
                    value = contrast,
                    onValueChange = { contrast = it },
                    valueRange = 0.6f..1.6f,
                    colors = SliderDefaults.colors(thumbColor = LeicaRed, activeTrackColor = LeicaWhite)
                )

                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Asli", "3:2", "4:3", "1:1").forEach { mode ->
                        FilterChip(
                            selected = cropMode == mode,
                            onClick = { cropMode = mode },
                            label = { Text(mode, fontSize = 11.sp) }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Grain", color = LeicaWhite, fontSize = 13.sp)
                    Switch(checked = addGrain, onCheckedChange = { addGrain = it })
                    Text("Vignette", color = LeicaWhite, fontSize = 13.sp)
                    Switch(checked = addVignette, onCheckedChange = { addVignette = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Watermark LeiWa Frame", color = LeicaWhite, fontSize = 13.sp)
                    Switch(checked = addWatermark, onCheckedChange = { addWatermark = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Light Leak Analog", color = LeicaWhite, fontSize = 13.sp)
                    Switch(checked = enableLightLeak, onCheckedChange = { enableLightLeak = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Bingkai Film 35mm", color = LeicaWhite, fontSize = 13.sp)
                    Switch(checked = enableFilmFrame35mm, onCheckedChange = { enableFilmFrame35mm = it })
                }
            }
        }
    }
}

private fun renderEditedBitmap(
    source: Bitmap,
    exposure: Float,
    contrast: Float,
    addGrain: Boolean,
    addVignette: Boolean,
    addWatermark: Boolean,
    cropMode: String,
    enableLightLeak: Boolean = false,
    enableFilmFrame35mm: Boolean = false
): Bitmap {
    val cropped = when (cropMode) {
        "3:2" -> centerCropRatio(source, 3f / 2f)
        "4:3" -> centerCropRatio(source, 4f / 3f)
        "1:1" -> centerCropRatio(source, 1f)
        else -> source
    }

    val t = (-0.5f * contrast + 0.5f) * 255f + exposure * 1.4f
    val matrix = ColorMatrix(
        floatArrayOf(
            contrast, 0f, 0f, 0f, t,
            0f, contrast, 0f, 0f, t,
            0f, 0f, contrast, 0f, t,
            0f, 0f, 0f, 1f, 0f
        )
    )
    val graded = Bitmap.createBitmap(cropped.width, cropped.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(graded)
    val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) }
    canvas.drawBitmap(cropped, 0f, 0f, paint)

    val stylized = ColorGrading.applyLeitzLook(
        source = graded,
        look = LeitzLookProfile.AUTHENTIC,
        applyVignette = addVignette,
        applyGrain = addGrain
    )

    val withAnalog = if (enableLightLeak || enableFilmFrame35mm) {
        ColorGrading.applyLightLeakAndFilmFrame(stylized, enableLightLeak, enableFilmFrame35mm)
    } else stylized

    return if (addWatermark) {
        ColorGrading.addLeicaWatermark(
            source = withAnalog,
            lensLabel = "LeiWa Darkroom",
            aperture = 2.0f,
            shutterDenominator = 250,
            iso = 100,
            lookName = "Edited",
            style = WatermarkStyle.WHITE_BAR,
            signature = "Shot on LeiWa"
        )
    } else stylized
}

private fun centerCropRatio(src: Bitmap, targetRatio: Float): Bitmap {
    val srcRatio = src.width.toFloat() / src.height.toFloat()
    val (cropW, cropH) = if (srcRatio > targetRatio) {
        (src.height * targetRatio).toInt() to src.height
    } else {
        src.width to (src.width / targetRatio).toInt()
    }
    val x = ((src.width - cropW) / 2).coerceAtLeast(0)
    val y = ((src.height - cropH) / 2).coerceAtLeast(0)
    return Bitmap.createBitmap(src, x, y, cropW.coerceAtLeast(1), cropH.coerceAtLeast(1))
}

private fun saveEditedPhoto(context: Context, bitmap: Bitmap, sourceUri: Uri): String {
    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val name = "LEICA_EDIT_${timestamp}.jpg"
    val tempFile = java.io.File(context.cacheDir, name)
    tempFile.outputStream().buffered(64 * 1024).use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
    }
    try {
        val dstExif = androidx.exifinterface.media.ExifInterface(tempFile.absolutePath)
        context.contentResolver.openInputStream(sourceUri)?.use { stream ->
            val srcExif = androidx.exifinterface.media.ExifInterface(stream)
            val tags = arrayOf(
                androidx.exifinterface.media.ExifInterface.TAG_MAKE,
                androidx.exifinterface.media.ExifInterface.TAG_MODEL,
                androidx.exifinterface.media.ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
                androidx.exifinterface.media.ExifInterface.TAG_F_NUMBER,
                androidx.exifinterface.media.ExifInterface.TAG_EXPOSURE_TIME,
                androidx.exifinterface.media.ExifInterface.TAG_FOCAL_LENGTH,
                androidx.exifinterface.media.ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
                androidx.exifinterface.media.ExifInterface.TAG_DATETIME,
                androidx.exifinterface.media.ExifInterface.TAG_DATETIME_ORIGINAL,
                androidx.exifinterface.media.ExifInterface.TAG_DATETIME_DIGITIZED,
                androidx.exifinterface.media.ExifInterface.TAG_METERING_MODE,
                androidx.exifinterface.media.ExifInterface.TAG_WHITE_BALANCE,
                androidx.exifinterface.media.ExifInterface.TAG_GPS_LATITUDE,
                androidx.exifinterface.media.ExifInterface.TAG_GPS_LATITUDE_REF,
                androidx.exifinterface.media.ExifInterface.TAG_GPS_LONGITUDE,
                androidx.exifinterface.media.ExifInterface.TAG_GPS_LONGITUDE_REF
            )
            tags.forEach { tag ->
                srcExif.getAttribute(tag)?.let { dstExif.setAttribute(tag, it) }
            }
        }
        dstExif.setAttribute(androidx.exifinterface.media.ExifInterface.TAG_SOFTWARE, "LeiWa Darkroom")
        dstExif.setAttribute(
            androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION,
            androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL.toString()
        )
        dstExif.saveAttributes()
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
