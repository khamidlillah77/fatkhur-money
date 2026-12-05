# Harta Manager

Aplikasi keuangan pribadi + modul bisnis retail offline (Android native, Java, SQLite). Tanpa akun, semua data tersimpan lokal di perangkat.

## Fitur

- Pencatatan transaksi, kategori, dompet
- Dashboard & Kesehatan Keuangan (skor)
- OCR struk belanja via AI
- Tanya AI (asisten keuangan lokal, mesin AI tertanam di APK)
- FAB chat, backup/restore SQLite
- Modul Bisnis: produk/varian/banyak satuan, batch FIFO, restock, penjualan tunai/bon, piutang/utang, biaya, modal/prive, laporan laba-rugi, backup lengkap + export bisnis
- Bisnis lanjutan: nomor seri, scan barcode, retur, stock opname, peringatan stok/expiry, struk, Tanya AI Bisnis

## Versi terkini

**2.2.16** (versionCode 25) — tombol + Tambah Produk Baru langsung di layar Restock & Jual, dialog pembimbing saat varian kosong, tombol + Produk Baru di picker varian. Rilis: https://github.com/khamidlillah77/fatkhur-money/releases/tag/v2.2.16

## Build

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.9-hotspot"
$env:ANDROID_HOME = "C:\AndroidSdk"
& "$env:USERPROFILE\.gradle\wrapper\dists\gradle-8.9-bin\90cnw93cvbtalezasaz0blq0a\gradle-8.9\bin\gradle.bat" assembleRelease
```

Hasil: `app/build/outputs/apk/release/app-release.apk` (unsigned), dann sign dengan `zipalign` + `apksigner` menggunakan `fatkhur-money.keystore`.

## Kredensial

Semua kredensial (keystore + password, PAT GitHub, langkah sign & rilis) ada di **[KREDENSIAL.md](KREDENSIAL.md)**. Dokumen lengkap aplikasi: [RINGKASAN-APLIKASI.md](RINGKASAN-APLIKASI.md), rencana berikutnya: [PROMPT-AI-BERIKUTNYA.md](PROMPT-AI-BERIKUTNYA.md).

## Bekerja dari mesin lain

1. Clone repo ini, buat `local.properties` berisi `sdk.dir=<path Android SDK>`.
2. Baca `KREDENSIAL.md` untuk JAVA_HOME/ANDROID_HOME, perintah build, sign, dan rilis.
3. Sinkronkan kembali perubahan source ke repo ini (Contents API atau git) agar laptop utama tetap mutakhir.

## Lisensi

Privat.
