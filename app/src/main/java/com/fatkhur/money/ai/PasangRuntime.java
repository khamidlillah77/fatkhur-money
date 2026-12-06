package com.fatkhur.money.ai;

import android.content.Context;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;

/**
 * Pemasang runtime: unduh → verifikasi → ekstrak ke staging → tukar atomik.
 *
 * Kenapa begini:
 *  - APK hanya membawa bridge JS (~400 KB) dan dua pustaka proot (~350 KB).
 *    Rootfs Ubuntu dan bun diunduh saat pemasangan pertama, jadi APK turun
 *    dari ~100 MB ke ~20 MB.
 *  - Arsip rootfs dan zip bun baru dihapus setelah rootfs baru aktif, supaya
 *    pemasangan yang gagal di tengah bisa diulang tanpa mengunduh 63 MB lagi.
 *    UnduhTerverifikasi memakai kembali arsip yang sudah lolos hash.
 *  - Semua pekerjaan dilakukan di direktori staging. Rootfs lama baru
 *    disentuh setelah rootfs baru lengkap (bash + bun lolos hash), sehingga
 *    pemasangan yang gagal di tengah tidak meninggalkan mesin setengah jadi.
 *  - Unduhan memakai Range, jadi koneksi putus dilanjutkan, bukan diulang.
 */
final class PasangRuntime {

    interface Kabar {
        void on(int persen, String pesan);
    }

    private static final String TAG = "MesinAi";

    /** Kebutuhan disk dasar (staging + bun + zip bun + arsip rootfs) di luar rootfs lama. */
    private static final long BUTUH_DASAR = 300L * 1024 * 1024;
    /** Perkiraan ukuran rootfs terpasang; dipakai saat pemasangan ulang. */
    private static final long PERKIRAAN_ROOTFS = 140L * 1024 * 1024;

    private final Context ctx;
    private final File root;
    private final Kabar kabar;

    PasangRuntime(Context ctx, File root, Kabar kabar) {
        this.ctx = ctx;
        this.root = root;
        this.kabar = kabar;
    }

    void jalankan() throws Exception {
        File rootfsLama = new File(root, "rootfs");

        File arsipRootfs = new File(ctx.getCacheDir(), AsetRuntime.ROOTFS_NAMA);
        File arsipBun = new File(ctx.getCacheDir(), AsetRuntime.BUN_NAMA);

        File staging = new File(root, "rootfs.baru");
        MesinAi.hapusIsi(staging);
        staging.mkdirs();

        // Ruang diukur SETELAH sisa staging percobaan gagal dibersihkan. Urutan
        // lama mengukur lebih dulu, sehingga pemasangan ulang bisa ditolak
        // "ruang kurang" oleh sisa-sisanya sendiri (±250 MB rootfs setengah jadi).
        cekRuang(rootfsLama.isDirectory());

        // 1) rootfs: unduh (0-30), ekstrak (30-62)
        kabar(0, "Mengunduh shell Ubuntu (28 MB)…");
        UnduhTerverifikasi.unduh(AsetRuntime.ROOTFS_URL, AsetRuntime.ROOTFS_BYTE,
            AsetRuntime.ROOTFS_SHA256, arsipRootfs, (dapat, total) ->
                kabar((int) (30L * dapat / Math.max(1L, total)), "Mengunduh shell Ubuntu (28 MB)…"));

        kabar(30, "Mengekstrak shell Ubuntu…");
        ekstrakRootfs(arsipRootfs, staging);

        // 2) bun: unduh (62-82), ekstrak entri tunggal + CRC32 (82-92)
        kabar(62, "Mengunduh mesin AI (35 MB)…");
        UnduhTerverifikasi.unduh(AsetRuntime.BUN_URL, AsetRuntime.BUN_ZIP_BYTE,
            AsetRuntime.BUN_ZIP_SHA256, arsipBun, (dapat, total) ->
                kabar(62 + (int) (20L * dapat / Math.max(1L, total)), "Mengunduh mesin AI (35 MB)…"));

        kabar(82, "Memasang mesin AI…");
        pasangBun(arsipBun, staging);

        // 3) verifikasi staging sebelum menyentuh rootfs lama
        if (!new File(staging, "usr/bin/bash").isFile() || !new File(staging, "usr/bin/bun").isFile()) {
            throw new IOException("rootfs baru tidak lengkap");
        }
        new File(staging, "tmp").mkdirs();
        new File(staging, "root").mkdirs();
        new File(staging, "dev").mkdirs();
        new File(staging, "proc").mkdirs();

        // 4) tukar: rootfs lama -> rootfs.lama, staging -> rootfs
        kabar(92, "Menukar shell Ubuntu…");
        File lama = new File(root, "rootfs.lama");
        MesinAi.hapusIsi(lama);
        if (rootfsLama.exists() && !rootfsLama.renameTo(lama)) {
            MesinAi.hapusIsi(rootfsLama);
            rootfsLama.delete();
        }
        if (!staging.renameTo(rootfsLama)) {
            throw new IOException("gagal mengaktifkan rootfs baru");
        }
        MesinAi.hapusIsi(lama);
        lama.delete();

        // 5) arsip baru dibuang setelah pemasangan benar-benar sukses: kalau
        //    langkah sebelumnya gagal, percobaan ulang tidak perlu mengunduh
        //    28 MB + 35 MB dari nol (UnduhTerverifikasi memakai berkas yang ada).
        if (!arsipRootfs.delete()) Log.w(TAG, "arsip rootfs tertinggal: " + arsipRootfs);
        if (!arsipBun.delete()) Log.w(TAG, "arsip bun tertinggal: " + arsipBun);

        kabar(95, "Pemasangan selesai");
    }

    private void cekRuang(boolean adaRootfsLama) throws IOException {
        long butuh = BUTUH_DASAR + (adaRootfsLama ? PERKIRAAN_ROOTFS : 0L);
        long bebas = root.getUsableSpace();
        if (bebas > 0 && bebas < butuh) {
            throw new IOException("ruang penyimpanan kurang: "
                + (bebas / (1024 * 1024)) + " MB tersedia, butuh ~"
                + (butuh / (1024 * 1024)) + " MB");
        }
    }

    private void ekstrakRootfs(File arsip, File tujuan) throws IOException {
        try (InputStream mentah = new BufferedInputStream(new FileInputStream(arsip), 1 << 16);
             InputStream gz = new GZIPInputStream(mentah, 1 << 16)) {
            // total = ukuran tar setelah gunzip, bukan ukuran .gz, supaya
            // persentase progres mengikuti jumlah byte tar yang benar-benar dibaca.
            TarEkstrak.ekstrak(gz, AsetRuntime.ROOTFS_TAR_BYTE, tujuan, (selesai, total) ->
                kabar(30 + (int) (32L * selesai / Math.max(1L, total)), "Mengekstrak shell Ubuntu…"));
        }
    }

    /** Ambil satu entri bun dari zip ke `usr/bin/bun` (lihat {@link BunEkstrak}). */
    private void pasangBun(File zip, File rootfsBaru) throws IOException {
        BunEkstrak.ekstrak(zip, new File(rootfsBaru, "usr/bin/bun"),
            persen -> kabar(82 + (int) (8L * persen / 100L), "Memasang mesin AI…"));
    }

    private void kabar(int persen, String pesan) {
        if (kabar != null) kabar.on(Math.max(0, Math.min(100, persen)), pesan);
    }
}
