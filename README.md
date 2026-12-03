# Fatkhur Money

Aplikasi keuangan pribadi Android — offline, tanpa iklan, tanpa backend.

## Fitur
- Catat pemasukan/pengeluaran, multi-dompet (Tunai/Bank/E-Wallet)
- 12 kategori bawaan dengan ikon emoji
- **3 widget**: aksi cepat, saldo + aksi, input langsung dari layar utama
- **OCR struk** (ML Kit, on-device): scan struk → otomatis memilah nama barang & harga, buang baris non-item (total, tunai, kembalian, dll)
- SQLite lokal murni, data tidak pernah keluar dari HP

## Update aplikasi
App mengecek `versi.json` di repo ini (GitHub Pages/raw). Kalau ada versi lebih baru, muncul dialog update yang membuka **browser** ke halaman release untuk unduh APK.

## Build
```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.9-hotspot"
$env:ANDROID_HOME = "C:\AndroidSdk"
gradle assembleRelease
```
APK hasil: `app/build/outputs/apk/release/` — sign manual dengan keystore lokal (tidak disimpan di repo).
