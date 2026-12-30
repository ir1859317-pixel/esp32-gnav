package com.example.esp32gnav

import kotlinx.coroutines.flow.MutableStateFlow

data class NavGuidance(
    val direction: String = "LURUS",
    val distanceText: String = "0 m",
    val instruction: String = "Siap navigasi",
    val streetName: String = ""
)

object NavState {
    var streamer: MapStreamer? = null
    val deviceIp = MutableStateFlow("")
    val isConnected = MutableStateFlow(false)
    val connectionStatus = MutableStateFlow("")

    val notifEnabled = MutableStateFlow(true)
    val callEnabled = MutableStateFlow(true)
    val waEnabled = MutableStateFlow(true)
    val gmapsVoiceEnabled = MutableStateFlow(true)

    val currentGuidance = MutableStateFlow(NavGuidance())
}
