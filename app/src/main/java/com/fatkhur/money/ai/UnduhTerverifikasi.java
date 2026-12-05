package com.fatkhur.money.ai;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.security.MessageDigest;

/**
 * Unduhan HTTPS yang dipatok ukuran + SHA-256.
 *
 * Kenapa begini:
 *  - APK tidak lagi membawa bun (107 MB) dan rootfs (75 MB). Keduanya diunduh
 *    sekali saat pemasangan pertama, lalu arsipnya dihapus.
 *  - Ukuran dan hash adalah konstanta: server tidak boleh mengubah isi
 *    artefak tanpa rilis aplikasi baru.
 *  - Unduhan yang terputus dilanjutkan dengan header Range, bukan diulang dari
 *    nol. Bila berkas parsial ternyata lebih besar dari yang dipatok, ia dibuang.
 *  - Hash dihitung setelah unduhan selesai; berkas yang tidak cocok dihapus
 *    sebelum ekstraksi, sehingga ekstraktor hanya pernah melihat data terverifikasi.
 */
public final class UnduhTerverifikasi {

    public interface Progres {
        void onProgres(long terunduh, long total);
    }

    private static final int TIMEOUT_SAMBUNG = 20_000;
    private static final int TIMEOUT_BACA = 60_000;
    private static final int PERCOBAAN_MAKS = 3;

    private UnduhTerverifikasi() { }

    public static void unduh(URI uri, long ukuran, String sha256, File tujuan, Progres cb)
            throws IOException {
        tujuan.getParentFile().mkdirs();

        if (tujuan.isFile()) {
            if (tujuan.length() == ukuran && sha256(tujuan).equalsIgnoreCase(sha256)) {
                if (cb != null) cb.onProgres(ukuran, ukuran);
                return;
            }
            if (tujuan.length() > ukuran) tujuan.delete();
        }

        IOException terakhir = null;
        for (int i = 1; i <= PERCOBAAN_MAKS; i++) {
            try {
                unduhSekali(uri, ukuran, tujuan, cb);
                long dapat = tujuan.length();
                if (dapat != ukuran) {
                    throw new IOException("ukuran tidak cocok: " + dapat + " != " + ukuran);
                }
                String nyata = sha256(tujuan);
                if (!nyata.equalsIgnoreCase(sha256)) {
                    tujuan.delete();
                    throw new IOException("SHA-256 tidak cocok: " + nyata);
                }
                return;
            } catch (IOException e) {
                terakhir = e;
                if (MesinAi.dihentikan()) throw new IOException("dibatalkan");
            }
        }
        throw terakhir == null ? new IOException("unduhan gagal") : terakhir;
    }

    private static void unduhSekali(URI uri, long ukuran, File tujuan, Progres cb)
            throws IOException {
        long sudah = tujuan.isFile() ? tujuan.length() : 0;

        HttpURLConnection c = (HttpURLConnection) uri.toURL().openConnection();
        try {
            c.setConnectTimeout(TIMEOUT_SAMBUNG);
            c.setReadTimeout(TIMEOUT_BACA);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setRequestProperty("User-Agent", "FatkhurMoney/2.2.5 (Android)");
            if (sudah > 0) c.setRequestProperty("Range", "bytes=" + sudah + "-");

            int kode = c.getResponseCode();
            if (kode == 416) {
                tujuan.delete();
                throw new IOException("server menolak rentang lanjutan");
            }
            if (kode != 200 && kode != 206) {
                throw new IOException("HTTP " + kode);
            }

            boolean lanjut = kode == 206 && sudah > 0;
            if (!lanjut) sudah = 0;

            try (InputStream in = new BufferedInputStream(c.getInputStream(), 1 << 16);
                 FileOutputStream out = new FileOutputStream(tujuan, lanjut)) {
                byte[] buf = new byte[1 << 16];
                long diterima = sudah;
                long lapor = System.currentTimeMillis();
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (n == 0) continue;
                    if (MesinAi.dihentikan()) throw new IOException("dibatalkan");
                    out.write(buf, 0, n);
                    diterima += n;
                    if (diterima > ukuran) {
                        throw new IOException("server mengirim melebihi ukuran yang dipatok");
                    }
                    long kini = System.currentTimeMillis();
                    if (cb != null && (kini - lapor >= 200 || diterima == ukuran)) {
                        lapor = kini;
                        cb.onProgres(diterima, ukuran);
                    }
                }
                out.getFD().sync();
            }
        } finally {
            c.disconnect();
        }
    }

    private static String sha256(File f) throws IOException {
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new IOException("SHA-256 tidak tersedia");
        }
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) != -1) { if (n > 0) md.update(buf, 0, n); }
        }
        StringBuilder sb = new StringBuilder(64);
        for (byte b : md.digest()) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
