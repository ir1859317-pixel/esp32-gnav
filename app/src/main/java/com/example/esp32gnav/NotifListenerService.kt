package com.example.esp32gnav

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class NotifListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return

        val pkg = sbn.packageName
        val extras = sbn.notification.extras
        val title = extras.getString(Notification.EXTRA_TITLE) ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() ?: ""
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString() ?: ""

        // 1. Tangkap notifikasi navigasi Google Maps (cek title, text, bigText, subText)
        if (pkg == "com.google.android.apps.maps" && NavState.gmapsVoiceEnabled.value) {
            val bestText = when {
                bigText.isNotBlank() -> bigText
                text.isNotBlank() -> text
                else -> subText
            }
            val combined = "$title $bestText".trim()
            if (combined.isNotEmpty()) {
                val guidance = parseGMapsInstruction(title, bestText)
                NavState.currentGuidance.value = guidance
                NavState.streamer?.sendNavigationInstruction(guidance)
            }
            return
        }

        if (!NavState.notifEnabled.value) return

        // 2. Filter WhatsApp
        if (pkg == "com.whatsapp" && NavState.waEnabled.value) {
            val msg = if (bigText.isNotBlank()) bigText else text
            if (msg.isNotEmpty()) {
                val sender = title.ifEmpty { "WhatsApp" }
                NavState.streamer?.sendNotification("NOTIF|WA|$sender|$msg")
            }
        }

        // 3. Filter Telepon Masuk
        val isCallApp = pkg.contains("dialer") || pkg.contains("incallui") || pkg.contains("telecom")
        if (isCallApp && NavState.callEnabled.value) {
            val caller = title.ifEmpty { "Panggilan" }
            NavState.streamer?.sendNotification("NOTIF|CALL|$caller|Panggilan masuk...")
        }
    }

    private fun parseGMapsInstruction(title: String, text: String): NavGuidance {
        val raw = "$title $text".lowercase()
        val dir = when {
            raw.contains("putar balik") || raw.contains("u-turn") -> "PUTAR"
            raw.contains("belok kiri") || raw.contains("turn left") -> "KIRI"
            raw.contains("belok kanan") || raw.contains("turn right") -> "KANAN"
            raw.contains("serong kiri") || raw.contains("keep left") -> "SERONG_KIRI"
            raw.contains("serong kanan") || raw.contains("keep right") -> "SERONG_KANAN"
            raw.contains("bundaran") || raw.contains("roundabout") -> "BUNDARAN"
            raw.contains("tiba") || raw.contains("arrived") -> "TUJUAN"
            else -> "LURUS"
        }

        val regexJarak = Regex("""(\d+[.,]?\d*\s?(m|km|meter))""", RegexOption.IGNORE_CASE)
        val distanceMatch = regexJarak.find("$title $text")?.value ?: "LIVE"

        val instruction = if (text.isNotBlank()) text else title
        return NavGuidance(
            direction = dir,
            distanceText = distanceMatch,
            instruction = instruction,
            streetName = title
        )
    }
}
