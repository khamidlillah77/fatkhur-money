package com.fatkhur.money.ai;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Ekstraktor tar (ustar/GNU/PAX) dua-pass untuk rootfs Ubuntu.
 *
 * Poin penting:
 *  - Header PAX ('x'/'g') tidak pernah ditulis sebagai berkas; isinya dibaca
 *    hanya untuk override `path=`/`linkpath=`.
 *  - Symlink absolut di dalam guest (`/usr/bin/mawk`) dibuat sebagai symlink
 *    RELATIF terhadap lokasi host (`../../usr/bin/mawk`). Symlink relatif
 *    berlaku sama di host maupun di dalam proot; menyimpan path absolut akan
 *    menunjuk filesystem Android dan rusak.
 *  - Hardlink dicoba `link(2)`, bila ditolak SELinux berkas disalin.
 *  - Permission diambil dari header tar (bukan daftar prefiks), karena bash,
 *    bun, dan semua binary di rootfs butuh bit exec.
 */
public final class TarEkstrak {

    public interface Progres {
        void onProgres(long done, long total);
    }

    static final class Tautan {
        final File lokasi;
        final String target;
        final boolean keras;

        Tautan(File lokasi, String target, boolean keras) {
            this.lokasi = lokasi;
            this.target = target;
            this.keras = keras;
        }
    }

    private final List<Tautan> tunda = new ArrayList<>();
    private final List<Object[]> modeDir = new ArrayList<>();
    private final Set<String> sudahAda = new HashSet<>();

    private TarEkstrak() { }

    public static void ekstrak(InputStream in, File tujuan, Progres cb) throws IOException {
        ekstrak(in, -1L, tujuan, cb);
    }

    public static void ekstrak(InputStream in, long total, File tujuan, Progres cb) throws IOException {
        TarEkstrak e = new TarEkstrak();
        e.jalankan(in, total, tujuan, cb);
    }

    private void jalankan(InputStream in, long total, File tujuan, Progres cb) throws IOException {
        tujuan.mkdirs();
        byte[] header = new byte[512];
        long totalTerkirim = 0;
        String longName = null;
        String longLink = null;
        String paxPath = null;
        String paxLink = null;

        while (true) {
            int dibaca = bacaPenuh(in, header, 512);
            if (dibaca < 512) break;
            if (kosong(header)) break;

            int tipe = header[156] & 0xFF;
            long ukuran = oktal(header, 124, 12);
            totalTerkirim += 512;

            if (tipe == 'L') {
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
            if (tipe == 'x' || tipe == 'g') {
                String isi = bacaTeks(in, ukuran);
                lewati(in, padding(ukuran));
                totalTerkirim += ukuran + padding(ukuran);
                String p = nilaiPax(isi, "path");
                if (p != null) paxPath = p;
                String l = nilaiPax(isi, "linkpath");
                if (l != null) paxLink = l;
                continue;
            }

            String nama = paxPath != null ? paxPath : (longName != null ? longName : nama(header, 0, 100));
            if (paxPath == null && longName == null) {
                String prefiks = nama(header, 345, 155);
                if (!prefiks.isEmpty()) nama = prefiks + "/" + nama;
            }
            String tautan = paxLink != null ? paxLink : (longLink != null ? longLink : nama(header, 157, 100));
            int mode = (int) oktal(header, 100, 8);
            longName = null;
            longLink = null;
            paxPath = null;
            paxLink = null;

            nama = rapikan(nama);
            if (nama == null) {
                lewati(in, ukuran + padding(ukuran));
                totalTerkirim += ukuran + padding(ukuran);
                continue;
            }

            File keluar = new File(tujuan, nama);
            if (!sudahAda.add(nama)) {
                lewati(in, ukuran + padding(ukuran));
                totalTerkirim += ukuran + padding(ukuran);
                continue;
            }

            switch (tipe) {
                case '5':
                    keluar.mkdirs();
                    modeDir.add(new Object[]{keluar, mode});
                    break;

                case '2':
                    tunda.add(new Tautan(keluar, tautan, false));
                    break;

                case '1':
                    tunda.add(new Tautan(keluar, tautan, true));
                    break;

                case '6':
                    keluar.getParentFile().mkdirs();
                    if (!keluar.exists()) new FileOutputStream(keluar).close();
                    break;

                case '0':
                case 0:
                case '7':
                default:
                    keluar.getParentFile().mkdirs();
                    if (keluar.isDirectory()) break;
                    if (ukuran > 0) {
                        tulisFile(in, keluar, ukuran);
                        terapkanMode(keluar, mode, false);
                    } else {
                        if (!keluar.exists()) new FileOutputStream(keluar).close();
                        terapkanMode(keluar, mode, false);
                    }
                    break;
            }
            lewati(in, padding(ukuran));
            totalTerkirim += ukuran + padding(ukuran);
            if (cb != null) cb.onProgres(totalTerkirim, total > 0 ? total : totalTerkirim + 1024);
        }

        for (Tautan t : tunda) {
            if (t.keras) pasangHardlink(t.lokasi, t.target, tujuan);
            else pasangSymlink(t.lokasi, t.target, tujuan);
        }
        tunda.clear();

        for (Object[] d : modeDir) {
            terapkanMode((File) d[0], (Integer) d[1], true);
        }
        modeDir.clear();
        sudahAda.clear();
    }

    private void pasangHardlink(File lokasi, String target, File root) {
        lokasi.getParentFile().mkdirs();
        File sumber = new File(root, rapikan(target) == null ? target : rapikan(target));
        try {
            if (sumber.isFile()) {
                Files.createLink(lokasi.toPath(), sumber.toPath());
                return;
            }
        } catch (Exception ignored) { }
        try {
            if (sumber.isFile()) {
                Files.copy(sumber.toPath(), lokasi.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } else {
                lokasi.mkdirs();
            }
        } catch (Exception ignored) { }
    }

    private void pasangSymlink(File lokasi, String target, File root) {
        lokasi.getParentFile().mkdirs();
        if (Files.isSymbolicLink(lokasi.toPath())) return;
        if (lokasi.exists()) return;

        String bersih = target.replace("//", "/");
        File targetAbs;
        if (bersih.startsWith("/")) {
            targetAbs = new File(root, bersih.substring(1));
        } else {
            targetAbs = new File(lokasi.getParentFile(), bersih);
        }

        try {
            Path induk = lokasi.getParentFile().toPath();
            Path rel = induk.relativize(targetAbs.toPath());
            Files.createSymbolicLink(lokasi.toPath(), rel);
            return;
        } catch (Exception ignored) { }

        // Symlink ditolak filesystem. Menyalin direktori besar (usr/bin) akan
        // menggandakan rootfs, jadi hanya berkas biasa yang boleh disalin.
        if (targetAbs.isFile()) {
            try {
                Files.copy(targetAbs.toPath(), lokasi.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception ignored) { }
        }
    }

    private static void terapkanMode(File f, int mode, boolean direktori) {
        int bit = mode & 0777;
        bit |= direktori ? 0700 : 0600;
        StringBuilder teks = new StringBuilder(9);
        String aksara = "rwxrwxrwx";
        for (int i = 0; i < 9; i++) teks.append((bit & (1 << (8 - i))) != 0 ? aksara.charAt(i) : '-');
        try {
            Set<PosixFilePermission> perm = PosixFilePermissions.fromString(teks.toString());
            Files.setPosixFilePermissions(f.toPath(), perm);
        } catch (Exception ignored) {
            if ((bit & 0100) != 0) f.setExecutable(true, false);
            if ((bit & 0400) != 0) f.setReadable(true, false);
        }
    }

    // ==================== helper ====================

    private static String nilaiPax(String isi, String kunci) {
        String awalan = kunci + "=";
        for (String baris : isi.split("\n")) {
            int spasi = baris.indexOf(' ');
            String isiBaris = spasi >= 0 ? baris.substring(spasi + 1) : baris;
            if (isiBaris.startsWith(awalan)) {
                String v = isiBaris.substring(awalan.length());
                while (v.endsWith("\n") || v.endsWith("\r") || v.endsWith("\u0000")) {
                    v = v.substring(0, v.length() - 1);
                }
                return v.isEmpty() ? null : v;
            }
        }
        return null;
    }

    private static void tulisFile(InputStream in, File keluar, long ukuran) throws IOException {
        try (FileOutputStream out = new FileOutputStream(keluar)) {
            byte[] buf = new byte[1 << 16];
            long sisa = ukuran;
            while (sisa > 0) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, sisa));
                if (n < 0) break;
                if (n == 0) continue;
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
            if (r == 0) continue;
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
            if (r == 0) continue;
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
