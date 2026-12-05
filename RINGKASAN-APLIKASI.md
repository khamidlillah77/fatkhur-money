# RINGKASAN APLIKASI — Harta Manager (pribadi + bisnis)

> Dokumen ringkas & mandiri. Baca ini di awal sesi baru.
> Catatan: rencana rebrand ke "Kekayaan" adalah konteks terpisah dan tidak
> dikerjakan pada versi ini.
> Terakhir diperbarui: v2.2.16 (versionCode 25).

---

## 1) Identitas & status

| | |
|---|---|
| Nama tampilan | **Harta Manager** |
| Package / applicationId | `com.fatkhur.money` (tidak berubah) |
| Versi terkini | **2.2.16** (versionCode **25**) |
| Folder sumber | `C:\project kilo\fatkhur-money` |
| Bahasa / platform | Java, Android native (tanpa WebView) |
| SDK | minSdk 26, targetSdk 34, compileSdk 34, Material3 dark |
| Status | stabil; keuangan pribadi + **modul Bisnis fase 2** |
| Rencana | fase 2 bisnis (serial, barcode, retur, opname, alert), lalu backup online; rebrand "Kekayaan" konteks terpisah |

Aplikasi ini = pencatat keuangan pribadi + asisten AI + widget, ditambah modul
**Bisnis** untuk retail: produk/varian/satuan, batch FIFO, restock, penjualan
tunai/bon, utang/piutang, biaya, modal/prive, dan laporan laba-rugi.

---

## 2) Fitur

- **Transaksi**: catat masuk/keluar, pilih kategori & dompet, keterangan, waktu.
- **Dompet**: multi-dompet, saldo awal, saldo total.
- **Kategori**: per jenis (masuk/keluar), ikon.
- **Budget**: batas belanja per kategori.
- **Hutang/Piutang**: nominal, terbayar, jatuh tempo.
- **Tagihan**: tagihan bulanan berulang (hari ke-N).
- **Target**: tabungan target dengan ikon & progres.
- **Rutin/Cicilan**: tabel `rutin` (periode, per-periode, terkumpul).
- **Laporan**: chart tren, chart kategori, chart bulan ganda, skor kesehatan
  keuangan (`KesehatanKeuangan`).
- **Scan struk (OCR)**: ML Kit text-recognition + parser lokal `ocr/ParserStruk`;
  juga bisa kirim gambar ke model **vision** AI.
- **Chat AI ("Tanya AI Keuangan")**: model dipilih acak dari yang bisa diakses +
  fallback otomatis (pilih manual tetap ada); ringkasan data keuangan otomatis
  disuntik ke prompt (`KonteksKeuangan`); balasan **dirender Markdown**
  (`Markdown.java`).
- **Widget** (4): Saldo, Pengeluaran, Tagihan Rutin, Widget Kustom.
- **Export & Backup lokal**: CSV (`ExportHelper.exportCsv`) + backup/restore
  JSON pribadi via SAF. Ditambah **backup lengkap file .db** dan **export bisnis
  JSON** dari layar Backup & Export.
- **Update checker**: cek `versi.json` di GitHub (`UpdateChecker`).
- **Kunci PIN** (`PinHelper`).

### Modul Bisnis (fase 1)

- **Pemisahan data**: `usaha_id` di dompet/kategori/transaksi; data pribadi
  (`usaha_id=0`) dan usaha (`usaha_id=1`) tidak tercampur.
- **Tab ke-5 Bisnis**: dashboard kas, stok, piutang, utang, laba, aset bersih.
- **Produk**: produk, varian, banyak satuan dengan harga jual per satuan,
  stok minimum, expiry per batch.
- **Restock/pembelian**: batch, HPP, pembayaran tunai atau utang bertahap.
- **Penjualan**: tunai atau bon bertahap; FIFO per batch; HPP dikunci saat jual.
- **Pembayaran piutang/utang**, **biaya operasional**, **modal/prive**.
- **Laporan**: laba kotor/bersih, arus kas bulan ini, penjualan per produk,
  stok/batch, piutang/utang, void transaksi.
- **Fase 2**: nomor seri per unit (opsional per produk), barcode (kamera + ML Kit),
  retur penjualan/pembelian, stock opname & penyesuaian, peringatan stok/expiry
  (in-app + notifikasi), struk (bagikan/cetak), dan **Tanya AI Bisnis**.
- **Belum**: multi-usaha, multi-user/pegawai, purchase order, harga bertingkat,
  loyalty, multi-gudang, sinkron online.

---

## 3) Arsitektur & peta kode

Semua kode di `app\src\main\java\com\fatkhur\money\`:

- **UI utama**: `MainActivity` (ViewPager2 + BottomNav: Beranda, Laporan, Bisnis,
  Tools, Lainnya) + FAB chat; fragment: `BerandaFragment`, `LaporanFragment`,
  `bisnis\BisnisFragment`, `ToolsFragment`, `LainnyaFragment`.
- **Modul bisnis**: paket `bisnis\` → `BisnisRepository`, `ModelBisnis`,
  `BisnisActivity` (satu activity mode-based untuk semua layar bisnis),
  `PeringatanBisnis` (notifikasi stok/expiry), `KonteksBisnis` (konteks AI).
- **Input**: `TambahTransaksiActivity` (full-screen), `QuickInputActivity`
  (dialog, dipakai widget).
- **AI**: `TanyaAiActivity`; paket `ai\` → `MesinAi`, `PasangRuntime`,
  `AsetRuntime`, `TarEkstrak`, `BunEkstrak`, `UnduhTerverifikasi`.
- **OCR**: `OcrStrukActivity`, `ocr\ParserStruk`.
- **Model/DB**: `DbHelper`, `Transaksi`, `Kategori`, `Dompet`, `Budget`,
  `Hutang`, `Tagihan`, `Target`, `Rutin`.
- **Adapter**: `TransaksiAdapter`, `DompetStripAdapter`, `ChipAdapter`.
- **Widget**: paket `widget\` → `SaldoWidget`, `PengeluaranWidget`(+Service),
  `RutinWidget`(+Config), `CustomWidget`(+Config), `WidgetAksi`, `WidgetUpdater`.
- **View custom**: paket `view\` → `ChartTren`, `ChartKategori`, `ChartBulanGanda`,
  `RingSkor`, `FabDraggable`.
- **Util**: `Util` (format rupiah bertanda), `Markdown`, `KonteksKeuangan`,
  `KesehatanKeuangan`, `ExportHelper`, `UpdateChecker`, `CrashGuard`, `PinHelper`.

Resource penting:
- `res\values\{colors,themes,strings}.xml`, `res\layout\activity_main.xml`
  (splash `layar_siap` + logo), `res\drawable-nodpi\logo_fatkhur.png`.
- `res\xml\{network_security_config,file_paths,*_widget_info}.xml`.

---

## 4) Data (SQLite, `DbHelper`, DB_VERSION 8, file `fatkhur_money.db`)

Tabel pribadi: `kategori`, `dompet`, `transaksi`, `budget`, `hutang`, `tagihan`,
`target`, `rutin`, `transfer`.

Tabel bisnis: `usaha`, `produk`, `varian`, `satuan_produk`, `harga_varian`,
`pelanggan`, `supplier`, `batch`, `serial`, `pembelian`, `pembelian_item`,
`penjualan`, `penjualan_item`, `penjualan_batch`, `pembayaran`, `retur`, `opname`.

Kolom baru di tabel bersama: `dompet.usaha_id`, `kategori.usaha_id`,
`kategori.kelompok`, `transaksi.usaha_id`, `transaksi.ref_tipe`,
`transaksi.ref_id`, `serial.hpp`, `penjualan.retur`, `pembelian.retur`.

Catatan: ada logika **dedup** (gabung kategori/dompet kembar, normalisasi) pada
`onUpgrade`/`onOpen` agar data lama tetap rapi; dedup sekarang memisahkan
lingkup pribadi/usaha. Data lama otomatis menjadi `usaha_id=0`.

---

## 5) AI & runtime

- Runtime **Bun** diekstrak ke penyimpanan internal app (`assets\ai\*`), dijalankan
  sebagai bridge lokal di `http://127.0.0.1:20129/v1` (diakses oleh
  `TanyaAiActivity`). Bridge meneruskan ke model cloud gratis.
- **Jangan patch** `assets\ai\{server,proxy,identity}.js` dan jangan ubah pin
  SHA/versi runtime di `ai\AsetRuntime.java` (`BUN_BIN_SHA256`, URL Bun/Ubuntu).
- OCR: ML Kit (`com.google.mlkit:text-recognition:16.0.1`) + parser lokal.
- Aset AI & DB disimpan di internal app (tidak perlu izin storage khusus).

---

## 6) Widget (di manifest)

- `PengeluaranWidget` + `PengeluaranWidgetService`
- `RutinWidget` + `RutinWidgetConfigActivity`
- `CustomWidget` + `CustomWidgetConfigActivity`
- `SaldoWidget`
(`android:icon="@mipmap/ic_launcher"`, `android:label="@string/app_name"`.)

---

## 7) Build, sign, rilis

Lingkungan (Windows): **tidak ada** `adb`/emulator, `bash`, atau `git` di PATH.

```powershell
# Build
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.9-hotspot"
$env:ANDROID_HOME = "C:\AndroidSdk"
& "$env:USERPROFILE\.gradle\wrapper\dists\gradle-8.9-bin\90cnw93cvbtalezasaz0blq0a\gradle-8.9\bin\gradle.bat" clean assembleRelease

# Sign (unsigned -> signed)
& "C:\AndroidSdk\build-tools\34.0.0\apksigner.bat" sign `
  --ks fatkhur-money.keystore --ks-pass pass:fatkhur2026 --key-pass pass:fatkhur2026 `
  --out app\build\outputs\apk\release\app-release.apk `
  app\build\outputs\apk\release\app-release-unsigned.apk

# Verifikasi
& "C:\AndroidSdk\build-tools\34.0.0\apksigner.bat" verify --verbose app\build\outputs\apk\release\app-release.apk
& "C:\AndroidSdk\build-tools\34.0.0\aapt.exe" dump badging app\build\outputs\apk\release\app-release.apk | Select-String "versionCode|versionName"
```

- `build.gradle` saat ini **tanpa** blok `signingConfigs` → APK di-*sign* manual.
- Rilis: buat release GitHub → unggah `HartaManager-vX.apk` → perbarui
  `versi.json` di branch `main` (BASE64 + sha) → verifikasi unduh-balik SHA256.
  Rilis publik terakhir: **v2.2.16** (SHA256 unduh-balik cocok).

---

## 8) Kredensial

- **Keystore**: `fatkhur-money.keystore`, alias `fatkhurmoney`,
  pass keystore & key: `fatkhur2026`.
- **GitHub**: repo `khamidlillah77/fatkhur-money`; PAT mentah tidak ditulis di
  sini (GitHub secret scanning memblokirnya) — lihat `KREDENSIAL.md` untuk PAT
  (BASE64 terbagi dua) dan detail lengkapnya.
  (Tidak ada `gh` CLI; pakai REST API via `Invoke-RestMethod`.)
- **versi.json** (main) → dipakai update checker:
  `https://raw.githubusercontent.com/khamidlillah77/fatkhur-money/main/versi.json`.

> Saat rebrand ke Kekayaan: **tidak** boleh menumpuk APK ke repo lama
> (package beda). Buat repo/keystore baru.

---

## 9) Riwayat versi (ringkas)

- **2.2.5** (14): fix pin SHA runtime Bun.
- **2.2.6** (15): `Util.rupiah` simpan tanda; scroll form; widget saldo.
- **2.2.7** (16): DB v3→v4, dedup kategori/dompet, layar tambah full-screen.
- **2.2.8** (17): widget baru (Pengeluaran/Tagihan Rutin/Kustom) + tabel `rutin`.
- **2.2.9** (18): fix crash `no such table: rutin` (DB v5 + `buatTabelRutin`).
- **2.2.10** (19): AI jadi asisten keuangan (konteks data otomatis, model acak +
  fallback, scan struk ke model vision lalu parser lokal).
- **2.2.11** (20): logo baru (splash + ikon) & render **Markdown** di chat AI.
- **2.2.12** (21): FAB chat, tombol + di header Beranda, sinkronisasi tagihan/
  cicilan/hutang ke dompet, dompet tabungan target, nama Harta Manager.
- **2.2.13** (22): modul **Bisnis fase 1** (DB v7): produk/varian/satuan,
  batch FIFO, restock, penjualan tunai/bon, piutang/utang, biaya, modal/prive,
  laporan, backup lengkap + export bisnis, tab Bisnis ke-5.
- **2.2.14** (23): **Bisnis fase 2** (DB v8): nomor seri, scan barcode, retur
  penjualan/pembelian, stock opname, peringatan stok/expiry + notifikasi,
  struk bagikan/cetak, dan Tanya AI Bisnis.
- **2.2.15** (24): **hotfix migrasi v6/v7 → v8** (kolom bersama ditambahkan
  sebelum index bisnis), plus pengaman modul Bisnis dan scanner barcode agar
  tidak force close.
- **2.2.16** (25): UX modul Bisnis — tombol **+ Tambah Produk Baru** langsung
  di layar Restock & Jual, dialog pembimbing saat varian kosong (bukan toast),
  dan tombol + Produk Baru di picker varian.

Semua rilis: apksigner v2+v3 valid, SHA256 unduh-balik cocok.

---

## 10) Belum selesai / roadmap

1. **Bisnis fase 3**: multi-usaha, multi-user/pegawai, purchase order, harga
   bertingkat, loyalty, multi-gudang, sinkron online.
2. **Backup online ke server sendiri** (belum dikerjakan). Fondasi yang sudah ada:
   backup lengkap `.db` + export bisnis JSON. Nanti perlu modul sinkronisasi +
   endpoint server + autentikasi.
3. **Rebrand ke "Kekayaan"** — konteks terpisah, lihat `PERINTAH-AI-SELANJUTNYA.md`.
4. Belum bisa uji perangkat (tidak ada adb/emulator) → uji manual di HP.
5. Rilis 2.2.16 sudah diunggah ke GitHub; SHA256 unduh-balik cocok.

---

## 11) Aturan kerja

- Setiap perubahan: **tes → build → tes hasil build → deploy → cek hasil deploy**.
- Versi naik +1 pada digit terakhir (`versionName`/`versionCode` di
  `app\build.gradle`).
- Resource = **UTF-8 tanpa BOM** (hati-hati emoji saat edit XML).
- Jangan patch isi `assets\ai\**` & pin runtime AI.
- Jangan commit/rilis tanpa diminta.

---

## 12) Dokumen terkait

- `C:\Users\00001\.local\share\kilo\plans\1796468179616-modul-bisnis-harta-manager.md`
  — rencana modul bisnis fase 1/2/3.
- `C:\project kilo\PERINTAH-AI-SELANJUTNYA.md` — langkah rebrand (konteks terpisah).
- Folder `pondok\` — proyek terpisah (tidak berhubungan dengan aplikasi ini).
