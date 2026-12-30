package com.example.esp32gnav

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color(0xFF0E0E10),
                    surface = Color(0xFF1A1A1F),
                    primary = Color(0xFF3B82F6)
                )
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    GNavApp()
                }
            }
        }
    }
}

@Composable
fun GNavApp() {
    val isConnected by NavState.isConnected.collectAsState()
    val deviceIp by NavState.deviceIp.collectAsState()
    var currentTab by remember { mutableStateOf(0) }

    if (!isConnected && deviceIp.isEmpty()) {
        AddDeviceScreen(onDeviceAdded = { ip ->
            NavState.connectionStatus.value = "Menghubungkan ke $ip..."
            NavState.deviceIp.value = ip
            val streamer = MapStreamer(ip)
            NavState.streamer = streamer
            streamer.connect { status ->
                NavState.connectionStatus.value = status
                NavState.isConnected.value = status.contains("Terhubung")
            }
        })
    } else {
        Scaffold(
            bottomBar = {
                NavigationBar(containerColor = Color(0xFF141418)) {
                    NavigationBarItem(
                        selected = currentTab == 0,
                        onClick = { currentTab = 0 },
                        icon = { Icon(Icons.Default.LocationOn, contentDescription = null) },
                        label = { Text("Maps") }
                    )
                    NavigationBarItem(
                        selected = currentTab == 1,
                        onClick = { currentTab = 1 },
                        icon = { Icon(Icons.Default.Notifications, contentDescription = null) },
                        label = { Text("Notif") }
                    )
                }
            }
        ) { padding ->
            Box(modifier = Modifier.padding(padding).fillMaxSize()) {
                if (currentTab == 0) DashboardMapScreen() else NotificationSettingsScreen()
            }
        }
    }
}

@Composable
fun AddDeviceScreen(onDeviceAdded: (String) -> Unit) {
    var ipText by remember { mutableStateOf("192.168.43.") }
    val lastStatus by NavState.connectionStatus.collectAsState()

    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(Color(0xFF1A1A1F))
                .border(2.dp, Color(0xFF3B82F6), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Box(modifier = Modifier.size(16.dp).clip(CircleShape).background(Color(0xFF3B82F6)))
        }

        Spacer(modifier = Modifier.height(28.dp))
        Text("Tambahkan Perangkat", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            "Masukkan IP yang tampil di layar bulat ESP32.",
            fontSize = 14.sp,
            color = Color.Gray
        )

        Spacer(modifier = Modifier.height(28.dp))
        OutlinedTextField(
            value = ipText,
            onValueChange = { ipText = it },
            label = { Text("IP Address ESP32") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        if (lastStatus.startsWith("Gagal")) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(lastStatus, fontSize = 12.sp, color = Color(0xFFEF4444), textAlign = TextAlign.Center)
        }

        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = { if (ipText.isNotBlank()) onDeviceAdded(ipText.trim()) },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("+ Add Device", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun DashboardMapScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val isConnected by NavState.isConnected.collectAsState()
    val ip by NavState.deviceIp.collectAsState()
    val connStatus by NavState.connectionStatus.collectAsState()
    val guidance by NavState.currentGuidance.collectAsState()

    var isStreaming by remember { mutableStateOf(false) }
    var lastCoord by remember { mutableStateOf("Menunggu sinyal GPS...") }
    val locationHelper = remember { LocationHelper(context) }

    val presets = listOf(
        NavGuidance("LURUS", "500 m", "Terus lurus ikuti jalan"),
        NavGuidance("KANAN", "100 m", "Dalam 100 m belok kanan"),
        NavGuidance("KIRI", "50 m", "Dalam 50 m belok kiri"),
        NavGuidance("SERONG_KANAN", "150 m", "Tetap di jalur kanan"),
        NavGuidance("SERONG_KIRI", "200 m", "Ambil jalur kiri"),
        NavGuidance("PUTAR", "80 m", "Dalam 80 m putar balik"),
        NavGuidance("BUNDARAN", "120 m", "Di bundaran, ambil pintu keluar ke-2"),
        NavGuidance("TUJUAN", "0 m", "Anda telah sampai di tujuan")
    )

    fun startStreaming() {
        isStreaming = true
        lastCoord = "Mencari lokasi..."
        locationHelper.startUpdates(intervalMs = 2000L) { lat, lon ->
            lastCoord = String.format("%.5f, %.5f", lat, lon)
            scope.launch {
                NavState.streamer?.sendMapFrame(lat, lon, zoom = 16, guidance = NavState.currentGuidance.value)
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) startStreaming() else lastCoord = "Izin lokasi ditolak"
    }

    DisposableEffect(Unit) {
        onDispose { locationHelper.stopUpdates() }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (isConnected) Color(0xFF22C55E) else Color(0xFFEF4444))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (isConnected) "Terhubung • $ip" else connStatus.ifEmpty { "Menghubungkan..." },
                    fontSize = 13.sp,
                    color = Color.LightGray
                )
            }
            TextButton(onClick = {
                locationHelper.stopUpdates()
                isStreaming = false
                NavState.streamer?.disconnect()
                NavState.deviceIp.value = ""
                NavState.isConnected.value = false
                NavState.connectionStatus.value = ""
            }) {
                Text(if (isConnected) "Ganti" else "Batal", fontSize = 13.sp)
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Box(
            modifier = Modifier
                .size(210.dp)
                .clip(CircleShape)
                .background(Color(0xFF1A1A1F))
                .border(3.dp, if (isStreaming) Color(0xFF3B82F6) else Color(0xFF2E2E36), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(20.dp)
            ) {
                Text(
                    guidance.distanceText,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFACC15)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    guidance.instruction,
                    fontSize = 12.sp,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(lastCoord, fontSize = 10.sp, color = Color.Gray)
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text("Tes Aba-aba Ala Google Maps", fontSize = 12.sp, color = Color.Gray)
        Spacer(modifier = Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(presets) { item ->
                FilterChip(
                    selected = guidance.direction == item.direction,
                    onClick = {
                        NavState.currentGuidance.value = item
                        NavState.streamer?.sendNavigationInstruction(item)
                    },
                    label = { Text(item.direction.replace("_", " "), fontSize = 11.sp) }
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = {
                if (isStreaming) {
                    locationHelper.stopUpdates()
                    isStreaming = false
                    lastCoord = "Stream dihentikan"
                } else {
                    val hasFine = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.ACCESS_FINE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
                    val hasCoarse = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.ACCESS_COARSE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasFine || hasCoarse) {
                        startStreaming()
                    } else {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isStreaming) Color(0xFFEF4444) else Color(0xFF3B82F6)
            )
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                if (isStreaming) "Hentikan Stream" else "Mulai Live Map",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun NotificationSettingsScreen() {
    val context = LocalContext.current
    val notifEnabled by NavState.notifEnabled.collectAsState()
    val callEnabled by NavState.callEnabled.collectAsState()
    val waEnabled by NavState.waEnabled.collectAsState()
    val gmapsEnabled by NavState.gmapsVoiceEnabled.collectAsState()

    Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
        Text("Notifikasi Layar", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(modifier = Modifier.height(6.dp))
        Text("Pilih notifikasi yang ingin diteruskan ke ESP32.", fontSize = 13.sp, color = Color.Gray)

        Spacer(modifier = Modifier.height(24.dp))

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A1F))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Teruskan Notifikasi", fontWeight = FontWeight.SemiBold, color = Color.White)
                    Text("Master sakelar notifikasi", fontSize = 12.sp, color = Color.Gray)
                }
                Switch(checked = notifEnabled, onCheckedChange = { NavState.notifEnabled.value = it })
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A1F))
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Aba-aba Google Maps", color = Color.White)
                    Switch(checked = gmapsEnabled, onCheckedChange = { NavState.gmapsVoiceEnabled.value = it })
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = Color(0xFF2B2B33))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Telepon Masuk", color = if (notifEnabled) Color.White else Color.DarkGray)
                    Switch(
                        checked = callEnabled && notifEnabled,
                        enabled = notifEnabled,
                        onCheckedChange = { NavState.callEnabled.value = it }
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = Color(0xFF2B2B33))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Chat WhatsApp", color = if (notifEnabled) Color.White else Color.DarkGray)
                    Switch(
                        checked = waEnabled && notifEnabled,
                        enabled = notifEnabled,
                        onCheckedChange = { NavState.waEnabled.value = it }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        OutlinedButton(
            onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("Buka Izin Akses Notifikasi HP")
        }
    }
}
