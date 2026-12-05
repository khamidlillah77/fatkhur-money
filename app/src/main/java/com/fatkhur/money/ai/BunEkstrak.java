package com.fatkhur.money.ai;

import android.util.Log;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Ekstraksi satu entri `bun` dari zip rilis ke `usr/bin/bun`.
 *
 * Kenapa dipisah dari {@link PasangRuntime}:
 *  - Tidak menyentuh Context/unduhan, jadi bisa diuji di JVM dengan zip asli.
 *  - Integritas zip sudah dijamin di lapisan unduhan (ukuran + SHA-256 dipatok).
 *    Gate di sini menambah CRC32 entri dari central directory dan SHA-256 hasil
 *    ekstrak. Konstanta SHA-256 pernah salah ketik (65 karakter) sehingga
 *    perangkat sehat ditolak; sekarang konstantanya 64 karakter dan diuji di
 *    JVM terhadap zip rilis asli.
 *  - `read()` dibandingkan ke -1, bukan `> 0`. Loop `> 0` berhenti diam-diam
 *    bila stream pernah mengembalikan 0 dan menghasilkan berkas terpotong.
 */
final class BunEkstrak {

    interface Progres {
        void on(int persen);
    }

    private static final String TAG = "MesinAi";

    private BunEkstrak() { }

    static void ekstrak(File zip, File bin, Progres cb) throws IOException {
        bin.getParentFile().mkdirs();
        File sementara = new File(bin.getParentFile(), ".bun.part");
        sementara.delete();

        long crcDiharap;
        long crcNyata = -1L;
        long panjang = 0L;

        try (ZipFile z = new ZipFile(zip)) {
            ZipEntry e = z.getEntry(AsetRuntime.BUN_ENTRI);
            if (e == null) throw new IOException("entri bun tidak ada di arsip");
            if (e.getSize() >= 0 && e.getSize() != AsetRuntime.BUN_BIN_BYTE) {
                throw new IOException("ukuran bun di arsip menyimpang: " + e.getSize()
                    + " != " + AsetRuntime.BUN_BIN_BYTE);
            }
            crcDiharap = e.getCrc();

            CRC32 crc = new CRC32();
            try (InputStream in = new BufferedInputStream(z.getInputStream(e), 1 << 16);
                 FileOutputStream out = new FileOutputStream(sementara)) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (n == 0) continue;
                    panjang += n;
                    if (panjang > AsetRuntime.BUN_BIN_BYTE) {
                        throw new IOException("bun melebihi ukuran yang dipatok: " + panjang);
                    }
                    crc.update(buf, 0, n);
                    out.write(buf, 0, n);
                    if (cb != null) {
                        cb.on((int) (100L * panjang / AsetRuntime.BUN_BIN_BYTE));
                    }
                }
                out.getFD().sync();
                crcNyata = crc.getValue();
            }
        } catch (IOException e) {
            sementara.delete();
            throw e;
        }

        Log.i(TAG, "bun: panjang=" + panjang + " crc32=" + Long.toHexString(crcNyata)
            + " crc32_arsip=" + Long.toHexString(crcDiharap));

        if (panjang != AsetRuntime.BUN_BIN_BYTE) {
            sementara.delete();
            throw new IOException("ukuran bun tidak cocok: " + panjang
                + " != " + AsetRuntime.BUN_BIN_BYTE);
        }
        if (crcDiharap >= 0 && crcNyata != crcDiharap) {
            sementara.delete();
            throw new IOException("CRC32 bun tidak cocok: " + Long.toHexString(crcNyata)
                + " != " + Long.toHexString(crcDiharap));
        }
        String hash = sha256(sementara);
        if (!hash.equalsIgnoreCase(AsetRuntime.BUN_BIN_SHA256)) {
            sementara.delete();
            throw new IOException("SHA-256 bun tidak cocok: " + hash);
        }
        if (bin.exists() && !bin.delete()) {
            sementara.delete();
            throw new IOException("bun lama tidak bisa diganti: " + bin);
        }
        if (!sementara.renameTo(bin)) {
            sementara.delete();
            throw new IOException("gagal menaruh bun di rootfs");
        }
        bin.setExecutable(true, false);
    }

    private static String sha256(File f) throws IOException {
        java.security.MessageDigest md;
        try {
            md = java.security.MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new IOException("SHA-256 tidak tersedia");
        }
        try (InputStream in = new BufferedInputStream(new java.io.FileInputStream(f), 1 << 16)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (n > 0) md.update(buf, 0, n);
            }
        }
        StringBuilder sb = new StringBuilder(64);
        for (byte b : md.digest()) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
