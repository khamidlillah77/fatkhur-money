package com.fatkhur.money.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Mesin AI lokal yang tertanam di APK:
 * - aset: rootfs Ubuntu (arm64), proot, bun, dan source opencode-free-bridge
 * - saat pertama: ekstrak rootfs ke filesDir/ai, pasang bun & bridge
 * - jalankan: proot rootfs /bun server.js (mendengar 127.0.0.1:20129 di dalam proot,
 *   dipetakan ke port lokal app lewat PROOT_PORT)
 * Semua otomatis & tersembunyi: app hanya memakai http://127.0.0.1:20129/v1.
 */
public final class MesinAi {

    public interface Siap {
        void onHasil(boolean sukses, String pesan);
    }

    private static final int PORT = 20129;
    private static Process proses;
    private static boolean sedangMulai;
    private static final ExecutorService EKSEKUTOR = Executors.newSingleThreadExecutor();
    private static final Handler UI = new Handler(Looper.getMainLooper());

    private MesinAi() { }

    public static File dirAi(Context ctx) {
        return new File(ctx.getFilesDir(), "ai");
    }

    public static boolean sudahTerpasang(Context ctx) {
        return new File(dirAi(ctx), "rootfs/usr/bin/bash").exists()
            && new File(dirAi(ctx), "bun").exists()
            && new File(dirAi(ctx), "bridge/server.js").exists();
    }

    /** Mulai mesin (pasang bila perlu). Idempoten. */
    public static synchronized void mulai(Context ctx, Siap siap) {
        if (proses != null && proses.isAlive()) {
            siap.onHasil(true, "berjalan");
            return;
        }
        if (sedangMulai) return;
        sedangMulai = true;
        final Context app = ctx.getApplicationContext();
        EKSEKUTOR.execute(() -> {
            String hasil;
            try {
                if (!sudahTerpasang(app)) pasang(app);
                jalankanProses(app);
                hasil = tungguSiap(40_000);
            } catch (Exception e) {
                hasil = "gagal: " + e.getMessage();
            }
            final String pesan = hasil;
            sedangMulai = false;
            UI.post(() -> siap.onHasil(pesan == null, pesan == null ? "siap" : pesan));
        });
    }

    /** Ekstrak aset ke filesDir/ai. */
    private static void pasang(Context ctx) throws Exception {
        File root = dirAi(ctx);
        root.mkdirs();

        // 1. rootfs
        File rootfs = new File(root, "rootfs");
        if (!new File(rootfs, "usr/bin/bash").exists()) {
            rootfs.mkdirs();
            ekstrakTarGz(ctx, "ai/rootfs.tar.gz", rootfs);
        }

        // 2. bun + proot + bridge source
        File bun = new File(root, "bun");
        if (!bun.exists()) {
            File bunGz = new File(root, "bun.gz");
            if (!bunGz.exists()) salinAset(ctx, "ai/bun.gz", bunGz);
            try (java.util.zip.GZIPInputStream gz = new java.util.zip.GZIPInputStream(new java.io.FileInputStream(bunGz));
                 FileOutputStream out = new FileOutputStream(bun)) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = gz.read(buf)) > 0) out.write(buf, 0, n);
            }
            bunGz.delete();
        }
        File proot = new File(root, "proot");
        if (!proot.exists()) salinAset(ctx, "ai/proot", proot);

        File bridge = new File(root, "bridge");
        bridge.mkdirs();
        String[] js = {"server.js", "identity.js", "anthropic.js", "proxy.js", "panel.js",
            "egress-proxy.js", "token-budget.js", "transport-fingerprint.js",
            "gate-drill.js", "verify.js"};
        for (String f : js) salinAset(ctx, "ai/" + f, new File(bridge, f));
        salinAset(ctx, "ai/package.json", new File(bridge, "package.json"));
        salinAset(ctx, "ai/transport-baseline.json", new File(bridge, "transport-baseline.json"));
    }

    private static void salinAset(Context ctx, String nama, File tujuan) throws Exception {
        tujuan.getParentFile().mkdirs();
        try (InputStream in = ctx.getAssets().open(nama);
             FileOutputStream out = new FileOutputStream(tujuan)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        tujuan.setExecutable(true, false);
    }

    private static void ekstrakTarGz(Context ctx, String namaAset, File tujuan) throws Exception {
        File tarGz = new File(tujuan.getParentFile(), "rootfs.tmp.tar.gz");
        salinAset(ctx, namaAset, tarGz);
        // proot di Android tidak bisa dieksekusi langsung utk ekstrak; pakai busybox? Gunakan Java GZIP+Tar manual.
        try (java.util.zip.GZIPInputStream gz = new java.util.zip.GZIPInputStream(new java.io.FileInputStream(tarGz))) {
            bacaTar(gz, tujuan);
        }
        tarGz.delete();
    }

    /** Tar reader minimal (ustar): file, direktori, dan symlink sebagai file kosong. */
    private static void bacaTar(InputStream in, File tujuan) throws Exception {
        byte[] header = new byte[512];
        while (true) {
            int dibaca = 0;
            while (dibaca < 512) {
                int n = in.read(header, dibaca, 512 - dibaca);
                if (n < 0) return;
                dibaca += n;
            }
            boolean kosong = true;
            for (byte b : header) if (b != 0) { kosong = false; break; }
            if (kosong) return;

            String nama = string(header, 0, 100).trim();
            if (nama.startsWith("./")) nama = nama.substring(2);
            String ukuranStr = string(header, 124, 12).trim();
            long ukuran = ukuranStr.isEmpty() ? 0 : Long.parseLong(ukuranStr.replace(" ", ""), 8);
            int tipe = header[156];

            if (nama.isEmpty() || nama.contains("..")) {
                lewati(in, ukuran);
                continue;
            }
            File out = new File(tujuan, nama);
            if (tipe == '5' || nama.endsWith("/")) {
                out.mkdirs();
                continue;
            }
            if (tipe == '2' || tipe == '1' || tipe == '6') { // symlink/hardlink/fifo: buat file kosong
                out.getParentFile().mkdirs();
                new FileOutputStream(out).close();
                lewati(in, ukuran);
                continue;
            }
            // file biasa ('0' atau '\0')
            out.getParentFile().mkdirs();
            try (FileOutputStream fos = new FileOutputStream(out)) {
                byte[] buf = new byte[1 << 16];
                long sisa = ukuran;
                while (sisa > 0) {
                    int n = in.read(buf, 0, (int) Math.min(buf.length, sisa));
                    if (n < 0) break;
                    fos.write(buf, 0, n);
                    sisa -= n;
                }
            }
            if (nama.startsWith("usr/bin/") || nama.startsWith("bin/") || nama.startsWith("usr/lib/")) {
                out.setExecutable(true, false);
            }
            lewati(in, ((512 - (ukuran % 512)) % 512));
        }
    }

    private static String string(byte[] b, int off, int len) {
        StringBuilder sb = new StringBuilder();
        for (int i = off; i < off + len; i++) {
            if (b[i] == 0) break;
            sb.append((char) (b[i] & 0xFF));
        }
        return sb.toString();
    }

    private static void lewati(InputStream in, long n) throws Exception {
        while (n > 0) {
            long l = in.skip(n);
            if (l <= 0) in.read();
            n -= Math.max(l, 1);
        }
    }

    /** Jalankan: proot -0 rootfs /bridge-bun server.js */
    private static void jalankanProses(Context ctx) throws Exception {
        File root = dirAi(ctx);
        File rootfs = new File(root, "rootfs");
        File proot = new File(root, "proot");
        File bun = new File(root, "bun");
        File bridge = new File(root, "bridge");

        proot.setExecutable(true, false);
        bun.setExecutable(true, false);

        ProcessBuilder pb = new ProcessBuilder(
            proot.getAbsolutePath(),
            "-0",
            "-r", rootfs.getAbsolutePath(),
            "-b", "/proc", "/proc",
            "-b", "/dev", "/dev",
            "-b", bridge.getAbsolutePath(), "/bridge",
            "-b", bun.getAbsolutePath(), "/usr/bin/bun",
            "-w", "/bridge",
            "/usr/bin/bun", "server.js"
        );
        pb.environment().put("HOME", "/root");
        pb.environment().put("PATH", "/usr/bin:/bin");
        pb.environment().put("HOST", "127.0.0.1");
        pb.environment().put("PORT", String.valueOf(PORT));
        pb.environment().put("PROOT_TMP_DIR", new File(root, "tmp").getAbsolutePath());
        pb.environment().put("TMPDIR", new File(root, "tmp").getAbsolutePath());
        new File(root, "tmp").mkdirs();
        pb.redirectErrorStream(true);
        proses = pb.start();

        // hisap output agar tidak macet
        final InputStream out = proses.getInputStream();
        Thread t = new Thread(() -> {
            byte[] buf = new byte[4096];
            try { while (out.read(buf) > 0) { } } catch (Exception ignored) { }
        });
        t.setDaemon(true);
        t.start();
    }

    /** Tunggu sampai /v1/models merespons. Return null = siap, selain itu pesan error. */
    private static String tungguSiap(long batasMs) throws Exception {
        long mulai = System.currentTimeMillis();
        while (System.currentTimeMillis() - mulai < batasMs) {
            if (proses == null || !proses.isAlive()) {
                return "proses berhenti lebih awal";
            }
            try {
                HttpURLConnection c = (HttpURLConnection)
                    new URL("http://127.0.0.1:" + PORT + "/v1/models").openConnection();
                c.setConnectTimeout(1500);
                c.setReadTimeout(1500);
                int code = c.getResponseCode();
                c.disconnect();
                if (code == 200) return null;
            } catch (Exception ignored) { }
            Thread.sleep(1000);
        }
        return "timeout menunggu server AI";
    }

    public static boolean berjalan() {
        return proses != null && proses.isAlive();
    }

    public static void hentikan() {
        if (proses != null) {
            proses.destroy();
            proses = null;
        }
    }
}
