# PROMPT UNTUK AI BERIKUTNYA

Tempel seluruh isi blok di bawah ini ke sesi/chat baru.

---

## PROMPT

Kamu melanjutkan pengembangan **Aplikasi Administrasi Pondok Pesantren Islamy Salafy Nurul Huda (PISNH)** di komputer Windows ini.

### LANGKAH PERTAMA (wajib, sebelum melakukan apa pun)

1. Baca **`C:\project kilo\RINGKASAN-PROYEK.md`** sampai habis. Dokumen itu berisi ringkasan lengkap: letak folder, versi terkini, tahap proyek, server produksi, domain, SSH, Tailscale, keystore + password, isi `.env`, jebakan yang pernah terjadi, konvensi kode, daftar API, navigasi Android, dan checklist.
2. Baca **`C:\project kilo\AGENTS.md`**.
3. Baru kerjakan permintaan saya. Jangan mengarang fakta yang tidak ada di dokumen atau di kode; kalau tidak yakin, periksa berkasnya.

### KONDISI TERKINI (per 23 November 2026)

- Web: `2.12.31` (`pondok/src/lib/versi.ts`, `pondok/package.json`).
- APK: `versionName 2.12.31`, `versionCode 51` (`pondok-apk/app/build.gradle`).
- Status: sudah **live di produksi** dan berjalan normal.
- Web/API: `C:\project kilo\pondok` — Next.js 16 App Router, React 19, TypeScript, SQLite `node:sqlite`.
- Android: `C:\project kilo\pondok-apk` — **native Java murni, tanpa WebView**, 36 berkas `.java`.
- Produksi: `https://pondok.fathin-server.my.id`, SSH `root@192.168.1.20`, service `pondok.service`, DB `/opt/pondok/data/pondok.db`.
- Server: **SSD 110 GB** (`/dev/sda2`), Armbian 26.11.3, Node **v22.23.5**. eMMC lama 6,7 GB tidak dipakai lagi.
- Data produksi: **santri 48**, users 9 (sudah dikonfirmasi pemilik, 23 Nov 2026).
- **SSH kini memakai password user `root` = `fathin`** — kunci lama hilang saat OS dipasang ulang; pasang ulang `id_ed25519.pub` ke `/root/.ssh/authorized_keys` bila ingin tanpa password.

### ATURAN KERJA (tidak boleh dilanggar)

1. Setiap perubahan wajib melewati: **tes → build → tes hasil build → deploy → cek hasil deploy**. Jangan berhenti di "sudah saya ubah". Jangan deploy kalau salah satu langkah gagal.
2. Versi naik **hanya digit terakhir**, di tiga tempat: `pondok-apk/app/build.gradle` (`versionName` + `versionCode`), `pondok/src/lib/versi.ts`, `pondok/package.json`.
3. **Jangan asal build dan deploy.** Klaim "sudah benar" wajib disertai bukti nyata: status HTTP, isi PDF, hash SHA256, jumlah baris database, isi `classes.dex`, atau keluaran perintah.
4. Sebelum deploy yang menyentuh skema atau data: backup DB produksi dengan `VACUUM INTO` (bukan `cp` file `.db` saja, karena data terbaru bisa masih di `-wal`).
5. Jangan pernah menghapus atau menimpa data produksi tanpa backup yang bisa dipulihkan.
6. Jangan tampilkan pesan seperti "Anda tidak berhak" / "hanya dapat melihat". Kalau tidak berhak: sembunyikan tombol/menunya. Kalau boleh lihat tapi tidak boleh ubah: jangan tampilkan tombol ubah.

### LINGKUNGAN (jangan diasumsikan lain)

- Windows, **PowerShell 5.1**.
- **`git` tidak ada di PATH** — proyek ini bukan repo git. Jangan mencoba `git status/diff/commit`.
- **`bash`/WSL tidak tersedia** — `npm run deploy` selalu gagal. Deploy manual lewat `ssh`/`scp`.
- **Emulator Android tidak bisa jalan** dan `adb devices` kosong. Uji UI APK hanya bisa manual di HP fisik; verifikasi otomatis terbatas pada kompilasi, metadata APK, tanda tangan, dan inspeksi dex.
- PowerShell 5.1 mudah rusak pada tanda kutip dan `$()` di dalam perintah `ssh`. Untuk perintah remote yang rumit: **tulis berkas skrip, `scp` ke server, jalankan**, jangan menumpuk escape di satu baris.
- Jangan pakai `Set-Content` untuk berkas berisi karakter non-ASCII (bisa jadi mojibake). Pakai tool edit/write.

### PERINTAH PENTING

Build web:

```powershell
cd C:\project kilo\pondok
npx tsc --noEmit
npm run lint
npm run build
```

Build APK:

```powershell
cd C:\project kilo\pondok-apk
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.9-hotspot"
$env:ANDROID_HOME = "C:\AndroidSdk"
& "$env:USERPROFILE\.gradle\wrapper\dists\gradle-8.9-bin\90cnw93cvbtalezasaz0blq0a\gradle-8.9\bin\gradle.bat" assembleRelease
```

Verifikasi APK:

```powershell
& "C:\AndroidSdk\build-tools\34.0.0\aapt.exe" dump badging "app\build\outputs\apk\release\app-release.apk" | Select-String "versionCode|versionName"
& "C:\AndroidSdk\build-tools\34.0.0\apksigner.bat" verify --verbose "app\build\outputs\apk\release\app-release.apk"
(Get-FileHash "app\build\outputs\apk\release\app-release.apk" -Algorithm SHA256).Hash
```

Deploy APK (WAJIB dua folder di server):

```powershell
Copy-Item "pondok-apk\app\build\outputs\apk\release\app-release.apk" "pondok\public\apk\AdministrasiPondok-v<versi>-code<kode>.apk" -Force
scp "pondok\public\apk\AdministrasiPondok-v<versi>-code<kode>.apk" root@192.168.1.20:/opt/pondok/app/public/apk/
ssh root@192.168.1.20 "cp /opt/pondok/app/public/apk/AdministrasiPondok-v<versi>-code<kode>.apk /opt/pondok/app/.next/standalone/public/apk/ && systemctl is-active pondok"
```

Deploy web: kirim source (tanpa `node_modules`, `.next`, `data`), lalu di server jalankan `npm ci`, `systemctl stop pondok`, `rm -rf .next`, `NODE_OPTIONS=--max-old-space-size=1400 npm run build`, salin `public` dan `.next/static` ke `.next/standalone`, `systemctl start pondok`. Langkah rinci ada di `RINGKASAN-PROYEK.md` §10.2. **Jangan** mengirim hasil `.next` dari Windows.

Verifikasi produksi:

```powershell
(Invoke-WebRequest "https://pondok.fathin-server.my.id/api/apk/versi" -UseBasicParsing).Content
ssh root@192.168.1.20 "systemctl is-active pondok"
```

Unduh balik `/api/apk`, SHA256 harus identik dengan APK lokal, dan `aapt dump badging` harus menunjukkan versi baru.

### KONVENSI YANG SUDAH DISEPAKATI

- **Absensi diniyah = per PEKAN, Sabtu–Jumat.** Satu record per santri per pekan pada tanggal awal pekan; API menormalkan tanggal apa pun ke awal pekan.
- **Hari libur bukan status absensi.** Tabel `kalender_libur` terpisah; hari libur tidak dihitung hadir/alpha/belum absen.
- **Izin lintas asrama hanya untuk MELIHAT.** Hak ubah tetap terbatas asrama peran (`filterAsrama` untuk baca, `asramaTulis` untuk ubah).
- **Kolom opsional dikirim sebagai string kosong `""`, bukan `null`**, agar APK lama tidak menampilkan teks `"null"`. Di APK ada `Ui.aman()` sebagai pengaman.
- **API ubah santri = partial update.** Hanya ubah kolom yang benar-benar dikirim di body; jangan menulis semua kolom.
- **Pelanggaran**: `jenis` teks bebas, `tingkat` ∈ ringan/sedang/berat; penanganan di tabel `pelanggaran_tindakan` (selesai bila ada `selesai = 1`).
- Pemilih santri di APK memakai `PemilihSantri` (pencarian nama/NIS/kamar, mode pilih-satu dan multi-pilih).

### JEBAKAN YANG SUDAH PERNAH TERJADI (jangan diulang)

- `toISOString()` menggeser tanggal ke UTC (WIB = UTC+7) → pakai `tanggalLokal()` di `src/lib/format.ts`.
- `JSONObject.optString(k, "")` mengembalikan teks `"null"` untuk JSON null → pakai `Ui.aman()`.
- `Ui.ABU` sebagai latar sekaligus warna teks → tulisan tak terlihat.
- `Ui.tombol()` membawa `MATCH_PARENT`; kalau dipakai dalam baris, set `WRAP_CONTENT`.
- Membuat instance layar baru saat mengganti filter → state kembali ke default; perbarui state di instance yang sama.
- `/api/apk` menyajikan berkas **paling baru menurut mtime**; `/api/apk/versi` memilih **versi tertinggi** dari nama. Jaga penamaan konsisten.
- `/tmp` server adalah tmpfs kecil; bersihkan sisa arsip kalau penuh.
- Disk server kini **4% terpakai** dari SSD 110 GB (sebelumnya eMMC 6,7 GB hampir penuh) — ruang build tidak lagi masalah.
- Setelah OS dipasang ulang, `cloudflared`/`tailscale` hilang; config dipulihkan dari eMMC lama. Kalau domain mati lagi, cek `/etc/cloudflared/config.yml` + `/var/lib/tailscale/tailscaled.state`.

### KEAMANAN

`RINGKASAN-PROYEK.md` memuat password keystore, sidik jari, dan kunci env. **Jangan** mengunggahnya ke layanan online, jangan menempelkannya ke pihak ketiga, dan jangan memasukkannya ke repo publik.

### CARA MENJAWAB

- Bahasa Indonesia, langsung ke inti, tanpa basa-basi.
- Laporkan hasil dengan bukti: perintah yang dijalankan dan keluarannya, status HTTP, hash, jumlah baris DB.
- Kalau ada yang ambigu atau berisiko merusak data, tanyakan dulu — tapi jangan bertanya untuk hal yang sudah jelas di dokumen atau kode.
- Jangan mengaku selesai kalau deployment belum diverifikasi.

### TUGAS SAYA SEKARANG

<!-- tulis permintaanmu di sini -->

---

## Catatan pemakaian

- Ganti bagian **"TUGAS SAYA SEKARANG"** dengan permintaan baru.
- Kalau sesi baru tidak menemukan dokumen, pastikan folder kerja `C:\project kilo`.
- Setelah menyelesaikan perubahan besar, perbarui `RINGKASAN-PROYEK.md` (versi, tahap, dan jebakan baru).
