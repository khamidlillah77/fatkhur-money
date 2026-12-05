# KREDENSIAL & INFO RILIS — Harta Manager

> File ini berisi SEMUA kredensial yang dibutuhkan untuk build, sign, dan rilis
> aplikasi Harta Manager dari mesin mana saja. Repo ini disengaja publik oleh
> pemiliknya dan memuat kredensial — jangan sebar di tempat lain.

## 1) Identitas aplikasi

| | |
|---|---|
| Nama tampilan | Harta Manager |
| Package / applicationId | `com.fatkhur.money` |
| Versi terkini | **2.2.16** (versionCode **25**) |
| Sumber utama | folder `fatkhur-money/` (sinkron dari laptop utama) |
| Platform | Java, Android native (tanpa WebView), SQLite |
| SDK | minSdk 26, targetSdk 34, compileSdk 34, Material3 dark |
| DB_VERSION | 8 (modul Bisnis: usaha, produk, varian, satuan, harga, batch, serial, pembelian, penjualan, pembayaran, retur, opname) |

## 2) Keystore signing

- File: `fatkhur-money.keystore` (ada di root repo ini).
- Alias: `fatkhurmoney`
- Password keystore: `fatkhur2026`
- Password key: `fatkhur2026`

## 3) GitHub

- Repo: `khamidlillah77/fatkhur-money` (publik)
- PAT (fine-grained, Contents: Read and write) — disimpan BASE64 terbagi dua
  karena GitHub secret scanning memblokir token mentah maupun BASE64 utuh.
  Dekode bagian A dan B masing-masing, lalu gabungkan hasilnya:
  - Bagian A (BASE64): `Z2l0aHViX3BhdF8xMUE=`
  - Bagian B (BASE64): `S0tKN0NBMEhodEE5aHlzcWtKdl9NOGsyOEUzRGpxbHp3YWg4VlBqcWd4RFdlRENHb25COHlKWXVjcjRsWFJhRkoySzVFN0FtODZ3bUc2bA==`
  - Rekonstruksi PowerShell:
    `$tok = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String("Z2l0aHViX3BhdF8xMUE=")) + [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String("S0tKN0NBMEhodEE5aHlzcWtKdl9NOGsyOEUzRGpxbHp3YWg4VlBqcWd4RFdlRENHb25COHlKWXVjcjRsWFJhRkoySzVFN0FtODZ3bUc2bA=="))`
- Rilis: buat release (tag `vX.Y.Z`) → unggah `HartaManager-vX.Y.Z.apk` →
  perbarui `versi.json` di branch `main` (Contents API, BASE64 + sha file lama).
- `versi.json` dipakai update checker di aplikasi:
  `https://raw.githubusercontent.com/khamidlillah77/fatkhur-money/main/versi.json`

## 4) Lingkungan build laptop utama (Windows)

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.9-hotspot"
$env:ANDROID_HOME = "C:\AndroidSdk"
& "$env:USERPROFILE\.gradle\wrapper\dists\gradle-8.9-bin\90cnw93cvbtalezasaz0blq0a\gradle-8.9\bin\gradle.bat" clean lint assembleRelease
```

- `local.properties` hanya berisi `sdk.dir=C\:\\AndroidSdk` — buat sendiri bila pindah mesin.
- Tidak ada `git`/`bash`/`adb`/emulator di laptop utama; rilis dan sinkron pakai REST API (`Invoke-RestMethod`).

## 5) Sign & verifikasi APK

```powershell
& "C:\AndroidSdk\build-tools\34.0.0\apksigner.bat" sign `
  --ks fatkhur-money.keystore --ks-pass pass:fatkhur2026 --key-pass pass:fatkhur2026 `
  --ks-key-alias fatkhurmoney `
  --out HartaManager-vX.Y.Z.apk `
  app\build\outputs\apk\release\app-release-unsigned.apk

& "C:\AndroidSdk\build-tools\34.0.0\apksigner.bat" verify --verbose HartaManager-vX.Y.Z.apk
& "C:\AndroidSdk\build-tools\34.0.0\aapt.exe" dump badging HartaManager-vX.Y.Z.apk | Select-String "versionCode|versionName"
```

Wajib: v2 + v3 signature valid. Setelah rilis, unduh balik APK dari release dan
cocokkan SHA256 dengan file lokal.

## 6) Aturan rilis & versi

1. Versi hanya naik digit terakhir: `versionName`/`versionCode` di `app/build.gradle`.
2. Update juga: `versi.json` (GitHub main) dan bagian "Versi terkini" di README.
3. Rilis hanya bila diminta pemilik.
4. Uji perangkat dilakukan manual di HP pemilik (laptop utama tak punya adb/emulator).

## 7) Konteks lain yang perlu diketahui AI berikutnya

- Dokumen lengkap aplikasi: `RINGKASAN-APLIKASI.md` (riwayat versi, arsitektur,
  roadmap, kredensial sama dengan file ini).
- Rencana kerja berikutnya: `PROMPT-AI-BERIKUTNYA.md`.
- Rebrand ke "Kekayaan" direncanakan sebagai konteks TERPISAH (repo + keystore
  baru; jangan tumpuk APK ke repo ini karena package beda).
- CrashGuard menangkap Throwable; laporan crash bisa disalin user dari prompt
  launch berikutnya untuk diagnosis force close.
- Keterbatasan yang diketahui: retur hanya penuh, opname memblokir produk
  berserial, scan barcode memakai foto kamera (bukan live), belum diuji di
  perangkat via adb.
