# Fatkhur Money

Aplikasi pencatat keuangan pribadi offline (Android native, Java, SQLite). Tanpa akun, semua data tersimpan lokal di perangkat.

## Fitur

- Pencatatan transaksi, kategori, dompet
- Dashboard & Kesehatan Keuangan (skor)
- OCR struk belanja via AI
- Tanya AI (asisten keuangan lokal, mesin AI tertanam di APK)
- FAB drag, backup/restore SQLite

## Build

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.9-hotspot"
$env:ANDROID_HOME = "C:\AndroidSdk"
& "$env:USERPROFILE\.gradle\wrapper\dists\gradle-8.9-bin\90cnw93cvbtalezasaz0blq0a\gradle-8.9\bin\gradle.bat" assembleRelease
```

Hasil: `app/build/outputs/apk/release/app-release.apk` (unsigned), dann sign dengan `zipalign` + `apksigner` menggunakan `fatkhur-money.keystore`.

## Lisensi

Privat.
