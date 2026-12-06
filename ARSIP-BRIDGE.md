# ARSIP — Metode Bridge AI Lokal (Bun + proot + OpenCode)

Dokumen ini mengarsipkan metode AI **bridge lokal** yang dipakai Harta Manager
sampai versi 2.2.23 (terakhir di commit `d096d9b`, branch `redesign-tahap-1`).
Branch `arsip-bridge-opencode` ini adalah titik terakhir kode bridge masih
utuh. Di branch utama metode ini **dibuang mulai v2.2.24** dan satu-satunya
jalur AI yang tersisa adalah Server AI (`ai.fathin-server.my.id`).

## Kenapa dipensiunkan (2026-12-06)

- Bridge mengandalkan model gratis pihak ketiga (OpenCode) yang bisa mati
  serentak tanpa pesan jelas — insiden "Gagal menjawab" massal pada
  2026-12-06 membuktikan Harta & Kekayaan lumpuh bersamaan padahal kode
  aplikasi sehat.
- Server AI pribadi (proxy di server Fathin, rantai Gemini → Groq →
  OpenRouter → ApiVault, kunci penyedia di server) terbukti jalan di HP
  pengguna pada v2.2.23 dan jauh lebih andal; semua pengaturan penyedia
  cukup diubah di server tanpa rilis aplikasi.
- Beban bridge besar: unduhan runtime ±63 MB saat pemasangan pertama,
  proses proot/Bun yang harus dirawat, dan permukaan kegagalan yang luas
  (DNS guest, W^X, port lokal, hash artefak).

## Arsitektur bridge (cara kerjanya dulu)

```
Aplikasi Android
  └─ MesinAi ──HTTP──▶ 127.0.0.1:20129  (bridge Bun: server.js / OpenCode)
                          │ berjalan di dalam proot (rootfs Ubuntu arm64)
                          └─▶ model gratis upstream (lewat proxy/egress JS)
```

- Android 10+ (targetSdk 34) melarang exec berkas dari folder data (W^X);
  satu-satunya tempat yang boleh exec adalah `nativeLibraryDir`. Karena itu
  proot dipaket sebagai pustaka native `libfathin_proot.so` (PIE) dan
  dijalankan lewat loader pendamping `libfathin_loader.so`
  (`PROOT_LOADER`), dengan `PROOT_NO_SECCOMP=1`.
- Di dalam proot: rootfs Ubuntu base 24.04 arm64 + **Bun** menjalankan
  `bridge/server.js` (OpenCode) yang mengekspos API kompatibel-OpenAI di
  `http://127.0.0.1:20129/v1` (`/health`, `/v1/models`,
  `/v1/chat/completions`).
- DNS guest tidak otomatis: `MesinAi.tulisResolver()` menulis
  `/etc/resolv.conf` dari DNS jaringan aktif + cadangan publik, lalu
  di-bind ke guest.
- Aplikasi TIDAK pernah menampilkan shell; semua lewat HTTP loopback.
  Cleartext ke loopback diizinkan khusus lewat
  `res/xml/network_security_config.xml` (pengecualian 127.0.0.1/localhost).

## Komponen (berkas yang dibuang di v2.2.24)

Java — paket `com.fatkhur.money.ai`:
- `MesinAi.java` — orkestrasi: pemasangan, menjalankan proot, tunggu siap,
  pesan error ramah (`pesanRamah`), `terpasang()` berdasar isi penanda
  `.pemasangan` (`rootfs=2.2.5;layout=pax+symlink-relatif;aset=unduh;gate=crc32`).
- `PasangRuntime.java` — unduh → verifikasi → ekstrak ke staging → tukar
  atomik; rootfs lama tidak disentuh sampai rootfs baru lolos hash.
- `AsetRuntime.java` — identitas artefak yang dipatok (URL + ukuran +
  SHA-256): rootfs `ubuntu-base-24.04.3-base-arm64.tar.gz`
  (29.865.086 byte) dari cdimage.ubuntu.com, dan Bun v1.4.2
  `bun-linux-aarch64` (zip 36.602.920 byte; biner 79.420.872 byte) dari
  GitHub releases oven-sh/bun. Tidak pernah memakai "latest".
- `UnduhTerverifikasi.java` — pengunduh dengan resume Range + verifikasi
  ukuran/SHA-256/CRC32, coba ulang berjenjang.
- `BunEkstrak.java`, `TarEkstrak.java` — ekstraktor zip/tar (pax + symlink
  relatif) untuk staging rootfs.

Aset & native:
- `app/src/main/assets/ai/*.js` — bridge JS yang disalin ke
  `files/ai/bridge/` saat pemasangan: `server.js`, `identity.js`,
  `anthropic.js`, `proxy.js`, `panel.js`, `egress-proxy.js`,
  `token-budget.js`, `transport-fingerprint.js`, `gate-drill.js`,
  `verify.js`, `package.json`, `transport-baseline.json`.
- `app/src/main/jniLibs/arm64-v8a/libfathin_proot.so` +
  `libfathin_loader.so` (±350 KB) — alasan `android:extractNativeLibs="true"`
  di manifest dan `packagingOptions.jniLibs.useLegacyPackaging = true`
  di `app/build.gradle`.

Pemakai di aplikasi:
- `MainActivity.siapkanMesinAi()` — gerbang layar persiapan
  (`layar_siap` di `activity_main.xml`: progres, tombol Coba lagi /
  "Lanjut tanpa AI", preferensi `ai/gate_dilewati`).
- `TanyaAiActivity` — chat ke `BASE = http://127.0.0.1:20129/v1`, chip
  pemilih model (`rv_model` + `ModelAdapter`, daftar dari `/v1/models`,
  pilihan manual/otomatis tersimpan di SharedPreferences `tanya_ai`),
  fallback acak sampai 5 model (`MAKS_COBA`), dan OCR vision: gambar struk
  (data URL JPEG) + teks ML Kit dikirim ke model bridge.
- `OcrStrukActivity.parseDenganAi()` — memanggil `MesinAi.mulai()` dulu,
  lalu `TanyaAiActivity.strukturkanStruk/strukturkanCatatan`.

## Alur pemasangan runtime (dulu)

1. Peluncuran pertama: `MainActivity` menahan dashboard di layar persiapan.
2. `MesinAi.mulai()` → belum terpasang → `PasangRuntime`: cek ruang kosong,
   unduh rootfs (±30 MB) + zip Bun (±37 MB) — total unduhan ±63–67 MB —
   verifikasi hash, ekstrak ke staging, tukar atomik, salin bridge JS,
   tulis penanda `.pemasangan`.
3. `MesinAi.jalankan()`: bunuh proses lama pemegang port 20129, susun
   perintah proot (bind /dev, /proc, resolv.conf, bridge), jalankan
   `/usr/bin/bun server.js`, tunggu `/health` menjawab (batas 120 detik).

## Cara menghidupkan lagi

1. `git checkout arsip-bridge-opencode` — seluruh kode bridge ada di titik
   ini (head `d096d9b` + commit dokumen ini).
2. Untuk mengembalikan ke branch aktif: kembalikan berkas-berkas pada
   daftar komponen di atas dari branch ini (Java `ai/*` selain
   `ServerAi.java`, `assets/ai/`, `jniLibs/`), ditambah potongan pemakai
   yang dibuang di v2.2.24: gerbang `siapkanMesinAi()` + `layar_siap`,
   chip model + fallback bridge di `TanyaAiActivity`, pemanggilan
   `MesinAi.mulai()` di `OcrStrukActivity`, dan pengecualian cleartext
   loopback di `network_security_config.xml`.
3. Ingat prasyaratnya: `extractNativeLibs="true"`,
   `useLegacyPackaging = true`, dan unduhan runtime ±63 MB saat pertama
   jalan — serta bahwa model gratis upstream-nya memang yang dulu mati.

## Penggantinya

`com.fatkhur.money.ai.ServerAi` — POST `{BASE_URL}/v1/chat/completions`
(Bearer token aplikasi) ke proxy pribadi di server Fathin
(`https://ai.fathin-server.my.id`). Format `messages` sama persis dengan
bridge, jadi prompt/konteks dan protokol aksi (AksiAi → kartu konfirmasi)
tidak berubah; OCR memakai teks ML Kit sebagai masukan ServerAi (tanpa
vision) sejak v2.2.24.
