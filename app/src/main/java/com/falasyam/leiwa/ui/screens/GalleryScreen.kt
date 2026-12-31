package com.falasyam.leiwa.ui.screens

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.exifinterface.media.ExifInterface
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.falasyam.leiwa.R
import com.falasyam.leiwa.camera.ColorGrading
import com.falasyam.leiwa.camera.ContactSheetGenerator
import com.falasyam.leiwa.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
            "Favorit" -> items.filter { (ratings[it.name] ?: 0) > 0 }
            "Foto" -> items.filter { !it.isVideo && !it.isRaw }
            "Video" -> items.filter { it.isVideo }
            "RAW" -> items.filter { it.isRaw }
            else -> items
        }
    }

    var selectedIndex by remember { mutableStateOf<Int?>(null) }
    var showExifDialog by remember { mutableStateOf(false) }
    var exifSummary by remember { mutableStateOf("") }

    BackHandler(enabled = true) {
        when {
            showCompareOverlay -> showCompareOverlay = false
            selectedIndex != null -> selectedIndex = null
            multiSelectMode -> {
                multiSelectMode = false
                selectedUris = emptySet()
            }
            else -> onBack()
        }
    }

    fun refreshGallery() {
        scope.launch {
            items = withContext(Dispatchers.IO) { loadLeicaMedia(context) }
        }
    }

    LaunchedEffect(Unit) { refreshGallery() }

    when {
        // 1. Fullscreen 2–4 Photo Comparison View (strict vertical Column — zero overlap)
        showCompareOverlay && selectedUris.size in 2..4 -> {
            ComparisonGridOverlay(
                uris = selectedUris.toList().take(4),
                onClose = { showCompareOverlay = false }
            )
        }

        // 2. Fullscreen Media Viewer (strict vertical Column — zero overlap)
        selectedIndex != null && filteredItems.isNotEmpty() -> {
            val safeStart = selectedIndex!!.coerceIn(0, filteredItems.lastIndex)
            val pagerState = rememberPagerState(initialPage = safeStart) { filteredItems.size }
            val currentItem = filteredItems[pagerState.currentPage]
            val currentStars = ratings[currentItem.name] ?: 0
            val exifStripText by produceState("Membaca EXIF...", currentItem.uri) {
                value = withContext(Dispatchers.IO) { readExifStrip(context, currentItem) }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0A0A0A))
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Fixed Top Bar
                Surface(color = LeicaSurface, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(onClick = { selectedIndex = null }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Kembali", tint = LeicaWhite)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(LeicaRed)
                                )
                                Text(
                                    text = "${pagerState.currentPage + 1} / ${filteredItems.size}",
                                    color = LeicaWhite,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace
                                )
                                if (currentItem.isRaw) {
                                    InlineBadge("RAW", LeicaAmber)
                                } else if (currentItem.isVideo) {
                                    InlineBadge("MP4", LeicaRed)
                                }
                            }
                            Text(
                                text = currentItem.name,
                                color = LeicaGray,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        // Star Rating Pill in Header
                        Surface(
                            color = if (currentStars > 0) LeicaAmber.copy(alpha = 0.16f) else LeicaSurfaceVariant,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .border(
                                    1.dp,
                                    if (currentStars > 0) LeicaAmber.copy(alpha = 0.7f) else LeicaBorder,
                                    RoundedCornerShape(16.dp)
                                )
                                .clickable { setRating(currentItem.name, (currentStars + 1) % 4) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (currentStars > 0) Icons.Default.Star else Icons.Default.StarBorder,
                                    contentDescription = "Rating",
                                    tint = if (currentStars > 0) LeicaAmber else LeicaGray,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (currentStars > 0) "$currentStars" else "—",
                                    color = if (currentStars > 0) LeicaAmber else LeicaGray,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = LeicaBorder.copy(alpha = 0.7f), thickness = 0.5.dp)

                // Dedicated Media Canvas (never overlapped by top or bottom bars)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(Color(0xFF0A0A0A))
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
                }

                // Optional Non-Overlapping Status Toast Strip
                sheetStatus?.let { msg ->
                    Surface(color = LeicaAmber.copy(alpha = 0.16f), modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(msg, color = LeicaAmber, fontSize = 11.sp, modifier = Modifier.weight(1f))
                            Text(
                                "OK",
                                color = LeicaWhite,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { sheetStatus = null }
                            )
                        }
                    }
                }

                HorizontalDivider(color = LeicaBorder.copy(alpha = 0.7f), thickness = 0.5.dp)

                // Fixed Bottom EXIF Strip + M3 Action Bar
                Surface(color = LeicaSurface, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = exifStripText,
                            color = LeicaAmber,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                        HorizontalDivider(color = LeicaBorder.copy(alpha = 0.5f), thickness = 0.5.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!currentItem.isVideo) {
                                ViewerActionButton(
                                    icon = Icons.Default.Info,
                                    label = "EXIF",
                                    tint = LeicaWhite
                                ) {
                                    exifSummary = readExifInfo(context, currentItem.uri, currentItem.name)
                                    showExifDialog = true
                                }
                            }
                            if (!currentItem.isVideo && !currentItem.isRaw) {
                                ViewerActionButton(
                                    icon = Icons.Default.Tune,
                                    label = "Edit",
                                    tint = LeicaAmber
                                ) {
                                    onEditPhoto(currentItem.uri)
                                }
                                ViewerActionButton(
                                    icon = Icons.Default.CropOriginal,
                                    label = "Frame",
                                    tint = LeicaWhite
                                ) {
                                    scope.launch(Dispatchers.IO) {
                                        try {
                                            val src = context.contentResolver.openInputStream(currentItem.uri)?.use {
                                                BitmapFactory.decodeStream(it)
                                            } ?: return@launch
                                            val dateStr = SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.US).format(Date())
                                            val framed = ColorGrading.addCustomLeicaWatermark(
                                                source = src,
                                                lensLabel = "LeiWa",
                                                lookLabel = "Re-export",
                                                signature = "Shot on LeiWa",
                                                extraDate = dateStr
                                            )
                                            val name = "LEICA_WM_${System.currentTimeMillis()}.jpg"
                                            val vals = ContentValues().apply {
                                                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                                                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/LeicaCam")
                                                }
                                            }
                                            val outUri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, vals)
                                            if (outUri != null) {
                                                context.contentResolver.openOutputStream(outUri)?.use { out ->
                                                    framed.compress(Bitmap.CompressFormat.JPEG, 92, out)
                                                }
                                            }
                                            framed.recycle()
                                            if (src !== framed) src.recycle()
                                            withContext(Dispatchers.Main) {
                                                sheetStatus = "Salinan watermark: $name"
                                                refreshGallery()
                                            }
                                        } catch (_: Exception) {}
                                    }
                                }
                            }
                            ViewerActionButton(
                                icon = Icons.Default.Share,
                                label = "Bagi",
                                tint = LeicaWhite
                            ) {
                                shareMedia(context, currentItem)
                            }
                            ViewerActionButton(
                                icon = Icons.Default.DeleteOutline,
                                label = "Hapus",
                                tint = LeicaRed
                            ) {
                                try {
                                    val base = currentItem.name.substringBeforeLast(".")
                                    items.filter { it.name.substringBeforeLast(".") == base }.forEach { paired ->
                                        try { context.contentResolver.delete(paired.uri, null, null) } catch (_: Exception) {}
                                    }
                                    selectedIndex = null
                                    refreshGallery()
                                } catch (_: Exception) {}
                            }
                        }
                    }
                }
            }
        }

        // 3. Main Gallery Grid View (M3 Scaffold × Leica Aesthetic)
        else -> {
            Scaffold(
                containerColor = LeicaBlack,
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
                                        text = if (multiSelectMode) "${selectedUris.size} Dipilih" else "Galeri",
                                        color = LeicaWhite,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "DCIM/LeicaCam • ${filteredItems.size} ITEM",
                                        color = LeicaGray,
                                        fontSize = 9.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = {
                                if (multiSelectMode) {
                                    multiSelectMode = false
                                    selectedUris = emptySet()
                                } else {
                                    onBack()
                                }
                            }) {
                                Icon(
                                    imageVector = if (multiSelectMode) Icons.Default.Close else Icons.Default.ArrowBack,
                                    contentDescription = stringResource(R.string.back),
                                    tint = LeicaWhite
                                )
                            }
                        },
                        actions = {
                            IconButton(onClick = {
                                multiSelectMode = !multiSelectMode
                                if (!multiSelectMode) selectedUris = emptySet()
                            }) {
                                Icon(
                                    imageVector = if (multiSelectMode) Icons.Default.Checklist else Icons.Default.SelectAll,
                                    contentDescription = "Pilih Banyak",
                                    tint = if (multiSelectMode) LeicaAmber else LeicaWhite
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = LeicaSurface)
                    )
                },
                bottomBar = {
                    // Dedicated Multi-Select Action Bar (never overlaps the grid!)
                    if (multiSelectMode) {
                        Surface(
                            color = LeicaSurface,
                            tonalElevation = 3.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                        ) {
                            Column {
                                HorizontalDivider(color = LeicaBorder.copy(alpha = 0.7f), thickness = 0.5.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FilledTonalButton(
                                        onClick = {
                                            val list = selectedUris.toList()
                                            scope.launch {
                                                val saved = withContext(Dispatchers.IO) {
                                                    ContactSheetGenerator.generateAndSave(context, list)
                                                }
                                                sheetStatus = if (saved != null) "Tersimpan: $saved" else "Gagal membuat Contact Sheet"
                                                multiSelectMode = false
                                                selectedUris = emptySet()
                                            }
                                        },
                                        enabled = selectedUris.isNotEmpty(),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = LeicaRed,
                                            contentColor = LeicaWhite
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.GridView, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Contact Sheet", fontSize = 12.sp, maxLines = 1)
                                    }
                                    FilledTonalButton(
                                        onClick = { showCompareOverlay = true },
                                        enabled = selectedUris.size in 2..4,
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = LeicaAmber,
                                            contentColor = Color.Black
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.Compare, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Bandingkan", fontSize = 12.sp, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            ) { padding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    // Clean Single-Row Filter Strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(LeicaSurface)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf("Semua", "Favorit", "Foto", "Video", "RAW").forEach { tab ->
                            FilterChip(
                                selected = selectedFilter == tab,
                                onClick = { selectedFilter = tab },
                                label = { Text(tab, fontSize = 12.sp) },
                                shape = RoundedCornerShape(10.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = LeicaRed.copy(alpha = 0.22f),
                                    selectedLabelColor = LeicaWhite,
                                    containerColor = LeicaSurfaceVariant,
                                    labelColor = LeicaGray
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selectedFilter == tab,
                                    borderColor = LeicaBorder,
                                    selectedBorderColor = LeicaRed
                                )
                            )
                        }
                    }

                    HorizontalDivider(color = LeicaBorder.copy(alpha = 0.6f), thickness = 0.5.dp)

                    // Inline Status Banner (non-overlapping)
                    sheetStatus?.let { msg ->
                        Surface(
                            color = LeicaAmber.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(msg, color = LeicaAmber, fontSize = 11.sp, modifier = Modifier.weight(1f))
                                Text(
                                    "Tutup",
                                    color = LeicaWhite,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { sheetStatus = null }
                                )
                            }
                        }
                    }

                    if (filteredItems.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = LeicaSurfaceVariant,
                                modifier = Modifier.size(64.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.PhotoLibrary,
                                        contentDescription = null,
                                        tint = LeicaGray,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "Belum ada media",
                                color = LeicaWhite,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Foto, video, dan DNG di DCIM/LeicaCam akan muncul di sini.",
                                color = LeicaGray,
                                fontSize = 12.sp
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            contentPadding = PaddingValues(6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(filteredItems, key = { _, it -> it.uri.toString() }) { index, item ->
                                val stars = ratings[item.name] ?: 0
                                val isSelected = selectedUris.contains(item.uri)
                                MediaThumb(
                                    item = item,
                                    stars = stars,
                                    multiSelectMode = multiSelectMode,
                                    isSelected = isSelected,
                                    onClick = {
                                        if (multiSelectMode) {
                                            selectedUris = if (isSelected) selectedUris - item.uri else selectedUris + item.uri
                                        } else {
                                            selectedIndex = index
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExifDialog) {
        AlertDialog(
            onDismissRequest = { showExifDialog = false },
            containerColor = LeicaSurface,
            shape = RoundedCornerShape(20.dp),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(LeicaRed)
                    )
                    Text("Detail EXIF", color = LeicaWhite, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
            },
            text = {
                Text(
                    exifSummary,
                    color = LeicaWhite.copy(alpha = 0.88f),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { showExifDialog = false }) {
                    Text(stringResource(R.string.close), color = LeicaRed, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

@Composable
private fun ViewerActionButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .defaultMinSize(minWidth = 52.dp, minHeight = 48.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Text(text = label, color = tint, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
private fun InlineBadge(label: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.18f),
        shape = RoundedCornerShape(4.dp)
    ) {
        Text(
            text = label,
            color = color,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0A))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Surface(color = LeicaSurface, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(LeicaAmber))
                    Text(
                        text = "Perbandingan (${uris.size}) • ${"%.1f".format(scale)}x",
                        color = LeicaWhite,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { scale = 1f; offsetX = 0f; offsetY = 0f }) {
                        Text("Reset", color = LeicaAmber, fontSize = 12.sp)
                    }
                    TextButton(onClick = onClose) {
                        Text("Tutup", color = LeicaRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        HorizontalDivider(color = LeicaBorder.copy(alpha = 0.7f), thickness = 0.5.dp)

        val rows = uris.chunked(2)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(2.dp)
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
            rows.forEachIndexed { rIdx, rowUris ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    rowUris.forEachIndexed { cIdx, uri ->
                        val slotNumber = rIdx * 2 + cIdx + 1
                        val bmp by produceState<Bitmap?>(null, uri) {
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
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF141414)),
                            contentAlignment = Alignment.Center
                        ) {
                            bmp?.let { b ->
                                Image(
                                    bitmap = b.asImageBitmap(),
                                    contentDescription = "Compare $slotNumber",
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
                            BadgeTag("#$slotNumber", LeicaWhite, Modifier.align(Alignment.TopStart))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaThumb(
    item: MediaItem,
    stars: Int = 0,
    multiSelectMode: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, item.uri) {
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
            .clip(RoundedCornerShape(6.dp))
            .background(LeicaSurfaceVariant)
            .border(
                width = if (isSelected) 2.dp else 0.5.dp,
                color = if (isSelected) LeicaRed else LeicaBorder.copy(alpha = 0.5f),
                shape = RoundedCornerShape(6.dp)
            )
            .clickable(onClick = onClick)
    ) {
        when {
            item.isVideo -> {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color(0xFF1A1A1A)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.PlayCircleFilled, contentDescription = null, tint = LeicaWhite.copy(alpha = 0.85f), modifier = Modifier.size(34.dp))
                }
                BadgeTag("MP4", LeicaRed, Modifier.align(Alignment.BottomEnd))
            }
            item.isRaw -> {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color(0xFF181818)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("DNG", color = LeicaAmber, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                }
                BadgeTag("RAW", LeicaAmber, Modifier.align(Alignment.BottomEnd))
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
        if (stars > 0 && !multiSelectMode) {
            BadgeTag("★".repeat(stars), LeicaAmber, Modifier.align(Alignment.TopStart))
        }
        if (multiSelectMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) LeicaRed else Color.Black.copy(alpha = 0.55f))
                    .border(1.5.dp, if (isSelected) LeicaRed else Color.White, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
private fun BadgeTag(label: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(5.dp)
            .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp)
    ) {
        Text(label, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun ZoomableImageViewer(uri: Uri, isRaw: Boolean) {
    val context = LocalContext.current
    var scale by remember { mutableStateOf(1f) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }

    val bitmap by produceState<Bitmap?>(null, uri) {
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
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("DNG", color = LeicaAmber, fontSize = 24.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Text("File RAW siap dibuka di Lightroom / Darkroom", color = LeicaGray, fontSize = 12.sp)
            }
        } else {
            bitmap?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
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
            } ?: CircularProgressIndicator(color = LeicaRed)
        }
    }
}

@Composable
private fun ExoVideoPlayerView(uri: Uri) {
    val context = LocalContext.current
    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(ExoMediaItem.fromUri(uri))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = true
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
            val comment = exif.getAttribute(ExifInterface.TAG_USER_COMMENT)
            val latLong = exif.latLong
            val gps = if (latLong != null) "${"%.5f".format(latLong[0])}, ${"%.5f".format(latLong[1])}" else "Tidak ada"
            buildString {
                append("File     : $name\n")
                append("Kamera   : $make $model\n")
                append("ISO      : $iso\n")
                append("Shutter  : $exposure\n")
                append("Aperture : f/$aperture\n")
                append("GPS      : $gps")
                if (!comment.isNullOrBlank()) {
                    append("\n\n$comment")
                }
            }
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
    if (item.isVideo) return "MP4 Video"
    if (item.isRaw) return "RAW DNG"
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
            "$fNum  •  $exp  •  $iso  •  $fl"
        } ?: "JPEG"
    } catch (_: Exception) {
        "JPEG"
    }
}
