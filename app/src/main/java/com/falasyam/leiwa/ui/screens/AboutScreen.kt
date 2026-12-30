package com.falasyam.leiwa.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.falasyam.leiwa.ui.theme.*
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    sensorDiagnostics: String = "Buka kamera terlebih dahulu untuk membaca info sensor.",
    onExportJson: () -> String = { "{}" },
    onImportJson: (String) -> Unit = {}
) {
    val context = LocalContext.current
    var showLogDialog by remember { mutableStateOf(false) }
    var logContent by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (!text.isNullOrBlank()) {
                    onImportJson(text)
                    statusMessage = "Konfigurasi & recipe berhasil diimpor."
                }
            } catch (e: Exception) {
                statusMessage = "Gagal impor: ${e.message}"
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Tentang LeiWa", color = LeicaWhite) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Kembali", tint = LeicaWhite)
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
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(LeicaRed, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("LeiWa", color = LeicaWhite, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            Spacer(Modifier.height(12.dp))
            Text("LeiWa Camera", color = LeicaWhite, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text("Versi ${com.falasyam.leiwa.BuildConfig.VERSION_NAME} • com.falasyam.leiwa", color = LeicaGray, fontSize = 12.sp)

            Spacer(Modifier.height(24.dp))
            Text(
                "Diagnostik Sensor Kamera",
                color = LeicaAmber,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Surface(
                color = LeicaSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    sensorDiagnostics,
                    color = LeicaWhite,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(12.dp)
                )
            }

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    val dir = File(context.getExternalFilesDir(null), "logs")
                    val latest = dir.listFiles()?.maxByOrNull { it.lastModified() }
                    logContent = if (latest != null) {
                        "File: ${latest.name}\n\n${latest.readText().take(2500)}"
                    } else {
                        "Tidak ada log crash tercatat."
                    }
                    showLogDialog = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = LeicaSurface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Lihat Log Crash Terbaru", color = LeicaWhite)
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val json = onExportJson()
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/json"
                            putExtra(Intent.EXTRA_TEXT, json)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Ekspor Konfigurasi LeiWa (.json)"))
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Export JSON", color = LeicaAmber, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Import JSON", color = LeicaWhite, fontSize = 12.sp)
                }
            }

            statusMessage?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = LeicaAmber, fontSize = 12.sp)
            }
        }
    }

    if (showLogDialog) {
        AlertDialog(
            onDismissRequest = { showLogDialog = false },
            containerColor = LeicaSurface,
            title = { Text("Log Crash Lokal", color = LeicaWhite) },
            text = {
                Text(logContent, color = LeicaGray, fontSize = 11.sp, lineHeight = 16.sp)
            },
            confirmButton = {
                TextButton(onClick = { showLogDialog = false }) {
                    Text("Tutup", color = LeicaRed)
                }
            }
        )
    }
}
