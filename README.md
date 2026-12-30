# ESP32 G-Nav v1.1 (Fixed & GitHub-Ready)

Perbaikan pada versi ini:
- Hanya ada satu `MapStreamer.kt` (tidak ada duplikat class).
- Jam digital `HH:mm` polos tanpa border & tanpa background pill, tepat di tengah atas dengan bayangan halus.
- **LRU Tile Cache** (24 tile) di `MapStreamer.kt` agar hemat kuota dan tidak terkena rate-limit OpenStreetMap.
- `NotifListenerService.kt` kini membaca `EXTRA_BIG_TEXT` dan `EXTRA_SUB_TEXT` untuk akurasi aba-aba Google Maps & pesan WhatsApp.
- `MainActivity.kt` menampilkan status koneksi WebSocket yang jelas dan tombol **Batal** jika gagal terhubung.
- Firmware `ESP32_GNav_GC9A01.ino` menggunakan timer **3.5 detik** agar banner notifikasi tidak tertimpa frame peta baru.

## Cara Build APK Otomatis via GitHub
1. Upload semua isi folder ini (termasuk `.github/workflows/build-apk.yml`) ke repository GitHub baru.
2. Buka tab **Actions** → workflow **Build Android APK** akan berjalan otomatis.
3. Setelah selesai, download artifact **`ESP32-GNav-debug-apk`** lalu ekstrak dan instal `app-debug.apk`.
