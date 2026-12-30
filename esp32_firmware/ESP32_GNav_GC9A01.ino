#include <WiFi.h>
#include <WebSocketsServer.h>
#include <TFT_eSPI.h>
#include <TJpg_Decoder.h>

const char* ssid = "HOTSPOT_HP_KAMU";
const char* password = "PASSWORD_HOTSPOT";

TFT_eSPI tft = TFT_eSPI();
WebSocketsServer webSocket = WebSocketsServer(81);

// Timer agar banner notifikasi tidak langsung tertimpa frame peta baru
unsigned long notifExpireTime = 0;
String activeNotifType = "";
String activeNotifSender = "";
String activeNotifBody = "";

bool tft_output(int16_t x, int16_t y, uint16_t w, uint16_t h, uint16_t* bitmap) {
  if (y >= tft.height()) return 0;
  tft.pushImage(x, y, w, h, bitmap);
  return 1;
}

void drawNotifBanner(String tipe, String pengirim, String isi) {
  // Posisi di y=36 agar jam polos di bagian atas tetap terlihat jelas
  tft.fillRoundRect(42, 36, 156, 40, 14, tipe == "CALL" ? TFT_DARKGREEN : TFT_NAVY);
  tft.drawRoundRect(42, 36, 156, 40, 14, TFT_WHITE);
  tft.setTextDatum(MC_DATUM);
  tft.setTextColor(TFT_YELLOW);
  tft.setTextSize(1);
  tft.drawString(pengirim.substring(0, 18), 120, 50);
  tft.setTextColor(TFT_WHITE);
  tft.drawString(isi.substring(0, 22), 120, 64);
}

void drawNavBanner(String dir, String jarak, String instruksi) {
  tft.fillRect(0, 174, 240, 66, TFT_BLACK);
  tft.setTextDatum(MC_DATUM);
  tft.setTextColor(TFT_YELLOW, TFT_BLACK);
  tft.setTextSize(2);
  tft.drawString(jarak, 120, 192);
  tft.setTextColor(TFT_WHITE, TFT_BLACK);
  tft.setTextSize(1);
  tft.drawString(instruksi.substring(0, 26), 120, 214);
}

void webSocketEvent(uint8_t num, WStype_t type, uint8_t * payload, size_t length) {
  switch (type) {
    case WStype_CONNECTED:
      tft.fillScreen(TFT_BLACK);
      break;
    case WStype_BIN:
      TJpgDec.drawJpg(0, 0, payload, length);
      // Gambar ulang banner notifikasi jika masih dalam masa tampil 3.5 detik
      if (millis() < notifExpireTime && activeNotifSender.length() > 0) {
        drawNotifBanner(activeNotifType, activeNotifSender, activeNotifBody);
      }
      break;
    case WStype_TEXT: {
      String msg = String((char*)payload);
      if (msg.startsWith("NOTIF|")) {
        int p1 = msg.indexOf('|', 6);
        int p2 = msg.indexOf('|', p1 + 1);
        activeNotifType = msg.substring(6, p1);
        activeNotifSender = msg.substring(p1 + 1, p2);
        activeNotifBody = msg.substring(p2 + 1);
        notifExpireTime = millis() + 3500;
        drawNotifBanner(activeNotifType, activeNotifSender, activeNotifBody);
      } else if (msg.startsWith("NAV|")) {
        int p1 = msg.indexOf('|', 4);
        int p2 = msg.indexOf('|', p1 + 1);
        drawNavBanner(msg.substring(4, p1), msg.substring(p1 + 1, p2), msg.substring(p2 + 1));
      }
      break;
    }
  }
}

void setup() {
  Serial.begin(115200);
  tft.init();
  tft.setRotation(0);
  tft.fillScreen(TFT_BLACK);

  TJpgDec.setJpgScale(1);
  TJpgDec.setSwapBytes(true);
  TJpgDec.setCallback(tft_output);

  WiFi.begin(ssid, password);
  while (WiFi.status() != WL_CONNECTED) {
    delay(500);
    Serial.print(".");
  }

  tft.fillScreen(TFT_BLACK);
  tft.setTextDatum(MC_DATUM);
  tft.setTextColor(TFT_GREEN, TFT_BLACK);
  tft.setTextSize(2);
  tft.drawString("IP ESP32:", 120, 90);
  tft.setTextColor(TFT_YELLOW, TFT_BLACK);
  tft.drawString(WiFi.localIP().toString(), 120, 125);
  tft.setTextColor(TFT_DARKGREY, TFT_BLACK);
  tft.setTextSize(1);
  tft.drawString("Port WebSocket: 81", 120, 155);

  webSocket.begin();
  webSocket.onEvent(webSocketEvent);
}

void loop() {
  webSocket.loop();
}
