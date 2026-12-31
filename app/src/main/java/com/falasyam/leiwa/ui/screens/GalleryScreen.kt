package com.falasyam.leiwa.ui.screens

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import com.falasyam.leiwa.camera.ContactSheetGenerator
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.exifinterface.media.ExifInterface
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.compose.ui.res.stringResource
import com.falasyam.leiwa.R
import com.falasyam.leiwa.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MediaItem(
    val uri: Uri,
    val name: String,
    val isVideo: Boolean,
    val isRaw: Boolean,
    val dateAdded: Long
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(onBack: () -> Unit, onEditPhoto: (Uri) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var selectedFilter by remember { mutableStateOf("Semua") }
    var multiSelectMode by remember { mutableStateOf(false) }
    var selectedUris by remember { mutableStateOf<Set<Uri>>(emptySet()) }
    var showCompareOverlay by remember { mutableStateOf(false) }
    var sheetStatus by remember { mutableStateOf<String?>(null) }
    val prefs = remember { context.getSharedPreferences("leiwa_curation", Context.MODE_PRIVATE) }
    var ratings by remember {
        mutableStateOf(
            prefs.all.mapNotNull { (k, v) -> (v as? Int)?.let { k to it } }.toMap()
        )
    }
    fun setRating(name: String, stars: Int) {
        val next = stars.coerceIn(0, 3)
        prefs.edit().putInt(name, next).apply()
        ratings = ratings + (name to next)
    }
    val filteredItems = remember(items, selectedFilter, ratings) {
        when (selectedFilter) {
            "Foto" -> items.filter { !it.isVideo && !it.isRaw }
            "Video" -> items.filter { it.isVideo }
            "RAW" -> items.filter { it.isRaw }
            "Favorit" -> items.filter { (ratings[it.name] ?: 0) > 0 }
            else -> items
        }
    }
    var selectedIndex by remember { mutableStateOf<Int?>(null) }
    var showExifDialog by remember { mutableStateOf(false) }
    var exifSummary by remember { mutableStateOf("") }

    androidx.activity.compose.BackHandler(enabled = selectedIndex != null) {
        selectedIndex = null
    }

    fun refreshGallery() {
        items = loadLeicaMedia(context)
    }

    LaunchedEffect(Unit) {
        items = withContext(Dispatchers.IO) { loadLeicaMedia(context) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.gallery_title), color = LeicaWhite) },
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
        Column(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            // Category Filter Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = multiSelectMode,
                    onClick = {
                        multiSelectMode = !multiSelectMode
                        if (!multiSelectMode) selectedUris = emptySet()
                    },
                    label = { Text(if (multiSelectMode) "Selesai (${selectedUris.size})" else "Contact Sheet", fontSize = 10.sp) }
                )
                if (multiSelectMode && selectedUris.isNotEmpty()) {
                    Button(
                        onClick = {
                            val list = selectedUris.toList()
                            scope.launch {
                                val saved = withContext(Dispatchers.IO) { ContactSheetGenerator.generateAndSave(context, list) }
                                sheetStatus = if (saved != null) "Tersimpan: $saved" else "Gagal membuat Contact Sheet"
                                multiSelectMode = false
                                selectedUris = emptySet()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = LeicaRed),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                    ) {
                        Text("Buat", fontSize = 10.sp, color = LeicaWhite)
                    }
                    if (selectedUris.size in 2..4) {
                        Button(
                            onClick = { showCompareOverlay = true },
                            colors = ButtonDefaults.buttonColors(containerColor = LeicaAmber),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                        ) {
                            Text("Bandingkan", fontSize = 10.sp, color = Color.Black)
                        }
                    }
                }
                listOf("Semua", "Favorit", "Foto", "Video", "RAW").forEach { tab ->
                    FilterChip(
                        selected = selectedFilter == tab,
                        onClick = { selectedFilter = tab },
                        label = { Text(tab, fontSize = 11.sp) }
                    )
                }
            }
            Box(modifier = Modifier.fillMaxSize()) {
                if (filteredItems.isEmpty()) {
                Text(
                    "Belum ada foto/video/RAW di DCIM/LeicaCam",
                    color = LeicaGray,
                    fontSize = 14.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(filteredItems) { index, item ->
                        val stars = ratings[item.name] ?: 0
                        MediaThumb(item = item, stars = stars, onClick = { selectedIndex = index })
                    }
                }
            }

            selectedIndex?.let { startIndex ->
                if (filteredItems.isNotEmpty()) {
                    val safeStart = startIndex.coerceIn(0, filteredItems.lastIndex)
                    val pagerState = rememberPagerState(initialPage = safeStart) { filteredItems.size }
                    val currentItem = filteredItems[pagerState.currentPage]

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.98f))
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize()
                        ) { page ->
                            val item = filteredItems[page]
                            if (item.isVideo) {
                                ExoVideoPlayerView(uri = item.uri)
                            } else {
                                ZoomableImageViewer(uri = item.uri, isRaw = item.isRaw)
                            }
                        }

                        // Top Bar
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.65f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${pagerState.currentPage + 1} / ${filteredItems.size} • ${currentItem.name}",
                                color = LeicaWhite,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { selectedIndex = null }) {
                                Icon(Icons.Default.Close, contentDescription = "Tutup", tint = LeicaWhite)
                            }
                        }

                        // Bottom Stacked Container (EXIF strip above Action Bar — no overlap)
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.80f))
                        ) {
                            // EXIF Strip
                            val exifStripText by produceState("Membaca EXIF...", currentItem.uri) {
                                value = withContext(Dispatchers.IO) { readExifStrip(context, currentItem) }
                            }
                            Text(
                                text = exifStripText,
                                color = LeicaAmber,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                            HorizontalDivider(color = LeicaBorder)
                            // Action Bar + Star Curation (0..3 stars)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp, horizontal = 12.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val currentStars = ratings[currentItem.name] ?: 0
                                IconButton(onClick = { setRating(currentItem.name, (currentStars + 1) % 4) }) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            if (currentStars > 0) Icons.Default.Star else Icons.Default.StarBorder,
                                            contentDescription = "Favorit",
                                            tint = if (currentStars > 0) LeicaAmber else LeicaGray
                                        )
                                        if (currentStars > 0) {
                                            Text("$currentStars", color = LeicaAmber, fontSize = 10.sp)
                                        }
                                    }
                                }
                                if (!currentItem.isVideo) {
                                    IconButton(onClick = {
                                        exifSummary = readExifInfo(context, currentItem.uri, currentItem.name)
                                        showExifDialog = true
                                    }) {
                                        Icon(Icons.Default.Info, contentDescription = "EXIF", tint = LeicaWhite)
                                    }
                                }
                                if (!currentItem.isVideo && !currentItem.isRaw) {
                                    IconButton(onClick = { onEditPhoto(currentItem.uri) }) {
                                        Icon(Icons.Default.Edit, contentDescription = "Quick Darkroom", tint = LeicaAmber)
                                    }
                                    IconButton(onClick = {
                                        scope.launch(Dispatchers.IO) {
                                            try {
                                                val src = context.contentResolver.openInputStream(currentItem.uri)?.use {
                                                    android.graphics.BitmapFactory.decodeStream(it)
                                                } ?: return@launch
                                                val dateStr = java.text.SimpleDateFormat("yyyy.MM.dd HH:mm", java.util.Locale.US).format(java.util.Date())
                                                val framed = com.falasyam.leiwa.camera.ColorGrading.addCustomLeicaWatermark(
                                                    source = src,
                                                    lensLabel = "LeiWa",
                                                    lookLabel = "Re-export",
                                                    signature = "Shot on LeiWa",
                                                    extraDate = dateStr
                                                )
                                                val name = "LEICA_WM_${System.currentTimeMillis()}.jpg"
                                                val vals = android.content.ContentValues().apply {
                                                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                                                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                                                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                                                        put(MediaStore.Images.Media.RELATIVE_PATH, "${android.os.Environment.DIRECTORY_DCIM}/LeicaCam")
                                                    }
                                                }
                                                val outUri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, vals)
                                                if (outUri != null) {
                                                    context.contentResolver.openOutputStream(outUri)?.use { out ->
                                                        framed.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, out)
                                                    }
                                                }
                                                framed.recycle()
                                                if (src != framed) src.recycle()
                                                withContext(Dispatchers.Main) {
                                                    sheetStatus = "Salinan watermark tersimpan: $name"
                                                    refreshGallery()
                                                }
                                            } catch (_: Exception) {}
                                        }
                                    }) {
                                        Icon(Icons.Default.CropOriginal, contentDescription = "Re-export Watermark", tint = LeicaWhite)
                                    }
                                }
                                IconButton(onClick = { shareMedia(context, currentItem) }) {
                                    Icon(Icons.Default.Share, contentDescription = "Bagikan", tint = LeicaWhite)
                                }
                                IconButton(onClick = {
                                    try {
                                        // Delete item and any paired RAW/JPEG sharing the exact same timestamp base name
                                        val base = currentItem.name.substringBeforeLast(".")
                                        items.filter { it.name.substringBeforeLast(".") == base }.forEach { paired ->
                                            try { context.contentResolver.delete(paired.uri, null, null) } catch (_: Exception) {}
                                        }
                                        selectedIndex = null
                                        refreshGallery()
                                    } catch (_: Exception) {}
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = LeicaRed)
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }

    if (showCompareOverlay && selectedUris.size in 2..4) {
        ComparisonGridOverlay(
            uris = selectedUris.toList().take(4),
            onClose = { showCompareOverlay = false }
        )
    }

    if (showExifDialog) {
        AlertDialog(
            onDismissRequest = { showExifDialog = false },
            containerColor = LeicaSurface,
            title = { Text("Detail EXIF", color = LeicaWhite) },
            text = { Text(exifSummary, color = LeicaGray, fontSize = 13.sp, lineHeight = 20.sp) },
            confirmButton = {
                TextButton(onClick = { showExifDialog = false }) {
                    Text(stringResource(R.string.close), color = LeicaRed)
                }
            }
        )
    }
}

@Composable
private fun ComparisonGridOverlay(
    uris: List<Uri>,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var scale by remember { mutableStateOf(1f) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }

    BackHandler { onClose() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(LeicaSurface)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Perbandingan (${uris.size}) • Zoom ${"%.1f".format(scale)}x",
                color = LeicaAmber,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Reset",
                    color = LeicaWhite,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clickable {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Text(
                    text = "Tutup",
                    color = LeicaRed,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable { onClose() }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        val rows = uris.chunked(2)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val next = (scale * zoom).coerceIn(1f, 5f)
                        scale = next
                        if (next > 1f) {
                            offsetX += pan.x
                            offsetY += pan.y
                        } else {
                            offsetX = 0f
                            offsetY = 0f
                        }
                    }
                },
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            rows.forEach { rowUris ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    rowUris.forEachIndexed { idx, uri ->
                        val bmp by produceState<android.graphics.Bitmap?>(null, uri) {
                            value = withContext(Dispatchers.IO) {
                                try {
                                    context.contentResolver.openInputStream(uri)?.use {
                                        BitmapFactory.decodeStream(it)
                                    }
                                } catch (_: Exception) { null }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(Color(0xFF101010)),
                            contentAlignment = Alignment.Center
                        ) {
                            bmp?.let { b ->
                                Image(
                                    bitmap = b.asImageBitmap(),
                                    contentDescription = "Compare ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer(
                                            scaleX = scale,
                                            scaleY = scale,
                                            translationX = offsetX,
                                            translationY = offsetY
                                        )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaThumb(item: MediaItem, stars: Int = 0, onClick: () -> Unit) {
    val context = LocalContext.current
    val bitmap by produceState<android.graphics.Bitmap?>(null, item.uri) {
        if (!item.isVideo) {
            value = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(item.uri)?.use { stream ->
                        val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                        BitmapFactory.decodeStream(stream, null, opts)
                    }
                } catch (_: Exception) { null }
            }
        }
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .background(LeicaSurfaceVariant)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        when {
            item.isVideo -> {
                Icon(Icons.Default.PlayCircle, contentDescription = "Video", tint = LeicaWhite, modifier = Modifier.size(36.dp))
                BadgeTag("MP4", LeicaAmber, Modifier.align(Alignment.BottomEnd))
            }
            item.isRaw -> {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap!!.asImageBitmap(),
                        contentDescription = "RAW Preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Default.RawOn, contentDescription = "RAW DNG", tint = LeicaAmber, modifier = Modifier.size(40.dp))
                }
                BadgeTag("DNG", LeicaRed, Modifier.align(Alignment.BottomEnd))
            }
            else -> {
                bitmap?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        if (stars > 0) {
            BadgeTag("★".repeat(stars), LeicaAmber, Modifier.align(Alignment.TopStart))
        }
    }
}

@Composable
private fun BadgeTag(label: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(4.dp)
            .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(3.dp))
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Text(label, color = color, fontSize = 9.sp)
    }
}

@Composable
private fun ZoomableImageViewer(uri: Uri, isRaw: Boolean) {
    val context = LocalContext.current
    var scale by remember { mutableStateOf(1f) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }

    val bitmap by produceState<android.graphics.Bitmap?>(null, uri) {
        if (!isRaw) {
            value = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    }
                } catch (_: Exception) { null }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1f, 4f)
                    scale = newScale
                    if (newScale > 1f) {
                        offsetX += pan.x
                        offsetY += pan.y
                    } else {
                        offsetX = 0f
                        offsetY = 0f
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (isRaw) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.RawOn, contentDescription = null, tint = LeicaAmber, modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(8.dp))
                Text("File RAW DNG (Buka di Lightroom untuk edit penuh)", color = LeicaGray, fontSize = 12.sp)
            }
        } else {
            bitmap?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offsetX,
                            translationY = offsetY
                        )
                )
            }
        }
    }
}

@Composable
private fun ExoVideoPlayerView(uri: Uri) {
    val context = LocalContext.current
    val exoPlayer = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(ExoMediaItem.fromUri(uri))
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(Unit) {
        onDispose { exoPlayer.release() }
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                player = exoPlayer
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}

private fun shareMedia(context: Context, item: MediaItem) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = when {
            item.isVideo -> "video/mp4"
            item.isRaw -> "image/x-adobe-dng"
            else -> "image/jpeg"
        }
        putExtra(Intent.EXTRA_STREAM, item.uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Bagikan ${item.name}"))
}

private fun readExifInfo(context: Context, uri: Uri, name: String): String {
    return try {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val exif = ExifInterface(stream)
            val make = exif.getAttribute(ExifInterface.TAG_MAKE) ?: "-"
            val model = exif.getAttribute(ExifInterface.TAG_MODEL) ?: "-"
            val iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY) ?: "-"
            val exposure = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME) ?: "-"
            val aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER) ?: "-"
            val latLong = exif.latLong
            val gps = if (latLong != null) "${"%.5f".format(latLong[0])}, ${"%.5f".format(latLong[1])}" else "Tidak ada"
            "File: $name\nKamera: $make $model\nISO: $iso\nShutter: $exposure\nAperture: f/$aperture\nGPS: $gps"
        } ?: "Tidak dapat membaca EXIF"
    } catch (e: Exception) {
        "Gagal membaca EXIF: ${e.message}"
    }
}

private fun loadLeicaMedia(context: Context): List<MediaItem> {
    val list = mutableListOf<MediaItem>()

    val imgProj = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.DATE_ADDED)
    context.contentResolver.query(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        imgProj,
        "${MediaStore.Images.Media.DISPLAY_NAME} LIKE ?",
        arrayOf("LEICA_%"),
        "${MediaStore.Images.Media.DATE_ADDED} DESC"
    )?.use { c ->
        val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
        val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
        val dateCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
        while (c.moveToNext()) {
            val name = c.getString(nameCol)
            list.add(
                MediaItem(
                    uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(idCol)),
                    name = name,
                    isVideo = false,
                    isRaw = name.endsWith(".dng", ignoreCase = true),
                    dateAdded = c.getLong(dateCol)
                )
            )
        }
    }

    val vidProj = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DATE_ADDED)
    context.contentResolver.query(
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        vidProj,
        "${MediaStore.Video.Media.DISPLAY_NAME} LIKE ?",
        arrayOf("LEITZ_CINE_%"),
        "${MediaStore.Video.Media.DATE_ADDED} DESC"
    )?.use { c ->
        val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
        val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
        val dateCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
        while (c.moveToNext()) {
            list.add(
                MediaItem(
                    uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, c.getLong(idCol)),
                    name = c.getString(nameCol),
                    isVideo = true,
                    isRaw = false,
                    dateAdded = c.getLong(dateCol)
                )
            )
        }
    }

    return list.sortedByDescending { it.dateAdded }
}


private fun readExifStrip(context: Context, item: MediaItem): String {
    if (item.isVideo) return "${item.name}  •  MP4 Video"
    if (item.isRaw) return "${item.name}  •  RAW DNG"
    return try {
        context.contentResolver.openInputStream(item.uri)?.use { stream ->
            val exif = ExifInterface(stream)
            val fNum = exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" } ?: "f/--"
            val exp = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.toDoubleOrNull()?.let { t ->
                if (t >= 1.0) "${t.toInt()}s" else "1/${(1.0 / t).toInt()}s"
            } ?: "1/--s"
            val iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { "ISO $it" } ?: "ISO --"
            val fl = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)?.let { raw ->
                val parts = raw.split("/")
                if (parts.size == 2) "${(parts[0].toDouble() / parts[1].toDouble()).toInt()}mm" else "${raw}mm"
            } ?: "35mm"
            "${item.name}  •  $fNum  •  $exp  •  $iso  •  $fl"
        } ?: "${item.name}  •  JPEG"
    } catch (_: Exception) {
        "${item.name}  •  JPEG"
    }
}
