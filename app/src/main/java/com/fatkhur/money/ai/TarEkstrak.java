package com.fatkhur.money.ai;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ekstraktor tar (ustar/GNU) dua-pass:
 *  - Pass 1: tulis semua file & direktori; symlink dikumpulkan dulu.
 *  - Pass 2: resolve symlink. Coba symlink asli; bila filesystem menolak,
 *    ubah symlink ke target dalam-tree menjadi salinan (file/direktori).
 *
 * Urutan penting: symlink (/bin -> usr/bin) bisa muncul SEBELUM targetnya,
 * jadi resolusi dilakukan setelah semua file diolah.
 */
public final class TarEkstrak {

    public interface Progres {
        void onProgres(long done, long total);
    }

    static final class Tautan {
        final File lokasi;
        final String target;

        Tautan(File lokasi, String target) {
            this.lokasi = lokasi;
            this.target = target;
        }
    }

    private final List<Tautan> tunda = new ArrayList<>();

    private TarEkstrak() { }

    public static void ekstrak(InputStream in, File tujuan, Progres cb) throws IOException {
        TarEkstrak e = new TarEkstrak();
        e.jalankan(in, tujuan, cb);
    }

    private void jalankan(InputStream in, File tujuan, Progres cb) throws IOException {
        tujuan.mkdirs();
        byte[] header = new byte[512];
        long totalTerkirim = 0;
        String longName = null;
        String longLink = null;

        while (true) {
            int dibaca = bacaPenuh(in, header, 512);
            if (dibaca < 512) break;
            if (kosong(header)) break;

            int tipe = header[156] & 0xFF;
            long ukuran = oktal(header, 124, 12);
            totalTerkirim += 512;

            if (tipe == 'L') { // GNU long name
                longName = bacaTeks(in, ukuran);
                lewati(in, padding(ukuran));
                totalTerkirim += ukuran + padding(ukuran);
                continue;
            }
            if (tipe == 'K') {
                longLink = bacaTeks(in, ukuran);
                lewati(in, padding(ukuran));
                totalTerkirim += ukuran + padding(ukuran);
                continue;
            }

            String nama = longName != null ? longName : nama(header, 0, 100);
            String prefiks = longName != null ? "" : nama(header, 345, 155);
            if (!prefiks.isEmpty()) nama = prefiks + "/" + nama;
            String tautan = longLink != null ? longLink : nama(header, 157, 100);
            longName = null;
            longLink = null;

            nama = rapikan(nama);
            if (nama == null) {
                lewati(in, ukuran + padding(ukuran));
                totalTerkirim += ukuran + padding(ukuran);
                continue;
            }

            File keluar = new File(tujuan, nama);

            switch (tipe) {
                case '5': // direktori
                    keluar.mkdirs();
                    break;

                case '2': // symlink: TUNDA sampai semua file selesai
                    tunda.add(new Tautan(keluar, tautan));
                    break;

                case '1': // hardlink: tunda juga
                    tunda.add(new Tautan(keluar, tautan));
                    break;

                case '6': // fifo/device placeholder
                    keluar.getParentFile().mkdirs();
                    if (!keluar.exists()) new FileOutputStream(keluar).close();
                    break;

                case '0':
                case 0:
                case '7':
                default:
                    keluar.getParentFile().mkdirs();
                    if (keluar.exists() && keluar.isDirectory()) break;
                    if (ukuran > 0) {
                        tulisFile(in, keluar, ukuran);
                        tandaiExec(nama, keluar);
                    } else {
                        if (!keluar.exists()) new FileOutputStream(keluar).close();
                    }
                    break;
            }
            lewati(in, padding(ukuran));
            totalTerkirim += ukuran + padding(ukuran);
            if (cb != null) cb.onProgres(totalTerkirim, totalTerkirim + 1024);
        }

        // Pass 2: resolve symlink setelah semua file ada
        for (Tautan t : tunda) {
            resolve(t.lokasi, t.target, tujuan);
        }
        tunda.clear();
    }

    /** Resolve satu tautan ke target dalam-tree. */
    private void resolve(File lokasi, String target, File root) {
        if (Files.isSymbolicLink(lokasi.toPath())) {
            try { Files.delete(lokasi.toPath()); } catch (Exception ignored) { }
        }

        File targetAbs;
        String bersih = target.replace("//", "/");
        if (bersih.startsWith("/")) {
            targetAbs = new File(root, bersih.substring(1));
        } else {
            targetAbs = new File(lokasi.getParentFile(), bersih);
        }

        // coba symlink asli dulu (umumnya bisa di getFilesDir)
        try {
            Path p = lokasi.toPath();
            Files.createSymbolicLink(p, Paths(lokasi, target, bersih));
            return;
        } catch (Exception ignored) { }

        // fallback: salin target (file / direktori) ke lokasi
        try {
            copyResolved(targetAbs, lokasi);
        } catch (Exception ignored) { }
    }

    private Path Paths(File lokasi, String target, String bersih) {
        // jaga-jaga agar target absolut tidak menunjuk ke luar chroot:
        // selalu buat relatif ke akar ekstraksi (guna path tar, rootfs ubuntu relatif).
        return java.nio.file.Paths.get(bersih.startsWith("/") ? bersih.substring(1) : bersih);
    }

    private void copyResolved(File src, File dst) {
        try {
            if (src.isDirectory()) {
                dst.mkdirs();
                File[] isi = src.listFiles();
                if (isi != null) for (File c : isi) copyResolved(c, new File(dst, c.getName()));
            } else if (src.isFile()) {
                dst.getParentFile().mkdirs();
                Files.copy(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } else {
                dst.mkdirs();
            }
        } catch (Exception ignored) { }
    }

    private static void tandaiExec(String nama, File f) {
        if (nama.startsWith("usr/bin/") || nama.startsWith("bin/")
            || nama.startsWith("usr/sbin/") || nama.startsWith("sbin/")
            || nama.startsWith("usr/lib/") || nama.startsWith("lib/")
            || nama.startsWith("usr/local/")) {
            f.setExecutable(true, true);
        }
    }

    // ==================== helper ====================

    private static void tulisFile(InputStream in, File keluar, long ukuran) throws IOException {
        try (FileOutputStream out = new FileOutputStream(keluar)) {
            byte[] buf = new byte[1 << 16];
            long sisa = ukuran;
            while (sisa > 0) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, sisa));
                if (n < 0) break;
                out.write(buf, 0, n);
                sisa -= n;
            }
        }
    }

    private static String nama(byte[] b, int off, int len) {
        StringBuilder sb = new StringBuilder();
        for (int i = off; i < off + len && i < b.length; i++) {
            if (b[i] == 0) break;
            sb.append((char) (b[i] & 0xFF));
        }
        return sb.toString();
    }

    private static long oktal(byte[] b, int off, int len) {
        if ((b[off] & 0x80) != 0) {
            long v = b[off] & 0x7F;
            for (int i = 1; i < len; i++) v = (v << 8) | (b[off + i] & 0xFF);
            return v;
        }
        long v = 0;
        for (int i = off; i < off + len; i++) {
            char c = (char) (b[i] & 0xFF);
            if (c == 0 || c == ' ') continue;
            if (c < '0' || c > '7') continue;
            v = (v << 3) + (c - '0');
        }
        return v;
    }

    private static String rapikan(String nama) {
        if (nama == null) return null;
        String s = nama.trim();
        while (s.startsWith("./")) s = s.substring(2);
        while (s.startsWith("/")) s = s.substring(1);
        if (s.isEmpty() || s.contains("..")) return null;
        return s;
    }

    private static int bacaPenuh(InputStream in, byte[] buf, int n) throws IOException {
        int sudah = 0;
        while (sudah < n) {
            int r = in.read(buf, sudah, n - sudah);
            if (r < 0) break;
            sudah += r;
        }
        return sudah;
    }

    private static boolean kosong(byte[] header) {
        for (byte b : header) if (b != 0) return false;
        return true;
    }

    private static long padding(long ukuran) {
        return (512 - (ukuran % 512)) % 512;
    }

    private static void lewati(InputStream in, long n) throws IOException {
        long sisa = n;
        byte[] buf = new byte[8192];
        while (sisa > 0) {
            int r = in.read(buf, 0, (int) Math.min(buf.length, sisa));
            if (r < 0) break;
            sisa -= r;
        }
    }

    private static String bacaTeks(InputStream in, long ukuran) throws IOException {
        byte[] b = new byte[(int) Math.min(ukuran, 65536)];
        int sudah = bacaPenuh(in, b, b.length);
        int akhir = 0;
        while (akhir < sudah && b[akhir] != 0) akhir++;
        if (ukuran > b.length) lewati(in, ukuran - b.length);
        return new String(b, 0, akhir, "UTF-8");
    }
}
