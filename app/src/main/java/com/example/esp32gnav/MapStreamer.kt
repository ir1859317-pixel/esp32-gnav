package com.example.esp32gnav

import android.graphics.*
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.*
import okio.ByteString.Companion.toByteString
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.*

class MapStreamer(private val espIp: String) {
    private val client = OkHttpClient()
    private var webSocket: WebSocket? = null
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    // Cache maksimal 24 tile peta di RAM agar hemat kuota & tidak terkena rate-limit OSM
    private val tileCache = LruCache<String, Bitmap>(24)

    fun connect(onStatus: (String) -> Unit) {
        val request = Request.Builder().url("ws://$espIp:81").build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                onStatus("Terhubung")
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onStatus("Gagal: ${t.message ?: "Periksa IP & Hotspot"}")
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                onStatus("Terputus")
            }
        })
    }

    fun disconnect() {
        webSocket?.close(1000, "Selesai")
        webSocket = null
    }

    fun sendNotification(payload: String) {
        webSocket?.send(payload)
    }

    fun sendNavigationInstruction(guidance: NavGuidance) {
        val payload = "NAV|${guidance.direction}|${guidance.distanceText}|${guidance.instruction}"
        webSocket?.send(payload)
    }

    private fun latLonToTile(lat: Double, lon: Double, zoom: Int): Triple<Int, Int, Pair<Int, Int>> {
        val n = 2.0.pow(zoom)
        val xFloat = (lon + 180.0) / 360.0 * n
        val latRad = Math.toRadians(lat)
        val yFloat = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n

        val tileX = xFloat.toInt()
        val tileY = yFloat.toInt()
        val pixelX = ((xFloat - tileX) * 256).toInt()
        val pixelY = ((yFloat - tileY) * 256).toInt()
        return Triple(tileX, tileY, Pair(pixelX, pixelY))
    }

    private fun loadTileBitmap(zoom: Int, tileX: Int, tileY: Int): Bitmap? {
        val key = "$zoom/$tileX/$tileY"
        tileCache.get(key)?.let { return it }

        val tileUrl = "https://tile.openstreetmap.org/$zoom/$tileX/$tileY.png"
        val conn = URL(tileUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 5000
        conn.readTimeout = 5000
        conn.setRequestProperty("User-Agent", "ESP32-GNav-DIY/1.1")
        val bmp = BitmapFactory.decodeStream(conn.inputStream)
        if (bmp != null) {
            tileCache.put(key, bmp)
        }
        return bmp
    }

    suspend fun sendMapFrame(
        lat: Double,
        lon: Double,
        zoom: Int = 16,
        guidance: NavGuidance = NavState.currentGuidance.value
    ) {
        withContext(Dispatchers.IO) {
            try {
                val (tileX, tileY, offset) = latLonToTile(lat, lon, zoom)
                val rawBitmap = loadTileBitmap(zoom, tileX, tileY) ?: return@withContext

                val outBitmap = Bitmap.createBitmap(240, 240, Bitmap.Config.RGB_565)
                val canvas = Canvas(outBitmap)

                val drawX = 120f - offset.first
                val drawY = 120f - offset.second
                canvas.drawBitmap(rawBitmap, drawX, drawY, null)

                // Jam digital polos tanpa border & tanpa background, tepat di tengah atas
                val currentTime = timeFormat.format(Date())
                val clockTextPaint = Paint().apply {
                    color = Color.WHITE
                    textSize = 14f
                    textAlign = Paint.Align.CENTER
                    isAntiAlias = true
                    typeface = Typeface.DEFAULT_BOLD
                    setShadowLayer(4f, 0f, 1f, Color.argb(200, 0, 0, 0))
                }
                canvas.drawText(currentTime, 120f, 22f, clockTextPaint)

                // Marker posisi GPS di tengah
                val markerPaint = Paint().apply {
                    color = Color.parseColor("#3B82F6")
                    isAntiAlias = true
                    style = Paint.Style.FILL
                }
                val borderPaint = Paint().apply {
                    color = Color.WHITE
                    isAntiAlias = true
                    style = Paint.Style.STROKE
                    strokeWidth = 4f
                }
                canvas.drawCircle(120f, 120f, 9f, markerPaint)
                canvas.drawCircle(120f, 120f, 9f, borderPaint)

                // Bar aba-aba bawah
                val bgPaint = Paint().apply { color = Color.argb(215, 14, 14, 16) }
                canvas.drawRect(0f, 174f, 240f, 240f, bgPaint)

                val distPaint = Paint().apply {
                    color = Color.parseColor("#FACC15")
                    textSize = 20f
                    textAlign = Paint.Align.CENTER
                    isAntiAlias = true
                    typeface = Typeface.DEFAULT_BOLD
                }
                canvas.drawText(guidance.distanceText, 120f, 198f, distPaint)

                val infoPaint = Paint().apply {
                    color = Color.WHITE
                    textSize = 13f
                    textAlign = Paint.Align.CENTER
                    isAntiAlias = true
                }
                val label = if (guidance.instruction.length > 26) {
                    guidance.instruction.take(25) + "..."
                } else {
                    guidance.instruction
                }
                canvas.drawText(label, 120f, 218f, infoPaint)

                val stream = ByteArrayOutputStream()
                outBitmap.compress(Bitmap.CompressFormat.JPEG, 65, stream)
                webSocket?.send(stream.toByteArray().toByteString())
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}
