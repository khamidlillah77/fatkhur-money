package com.fatkhur.money.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Mesin AI lokal yang tertanam penuh di APK: shell Ubuntu (rootfs) + Bun + bridge.
 *
 * Kenapa begini:
 *  - Android 10+ (targetSdk 34) melarang exec file dari folder data (W^X).
 *    Satu-satunya tempat yang boleh exec adalah nativeLibraryDir, jadi proot
 *    dipaket sebagai libproot.so dan dieksekusi dari sana.
 *  - proot aarch64 STATIC (tanpa libtermux-exec) membangun chroot Ubuntu sendiri.
 *  - Bun ada di dalam rootfs, jadi loader glibc yang dibutuhkannya tersedia.
 *
 * Semua berjalan di 127.0.0.1:20129 dan tidak pernah menampilkan shell.
 */
public final class MesinAi {

    public interface Status {
        /** progres: 0..100, pesan utk UI */
        void onProgres(int persen, String pesan);

        /** selesai: sukses=true berarti server benar-benar merespons */
        void onSelesai(boolean sukses, String pesan);
    }

    private static final String TAG = "MesinAi";
    private static final int PORT = 20129;

    private static Process proses;
    private static volatile boolean sedangJalan;
    private static final ExecutorService EKSEKUTOR = Executors.newSingleThreadExecutor();
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean dibatalkan = new AtomicBoolean(false);
    /** Callback yang menunggu hasil pemasangan yang sedang berjalan (mis. rotasi layar). */
    private static final List<Status> tertunda = new ArrayList<>();
    /** Cuplikan output proot/bun terakhir untuk pesan diagnostik. */
    private static final Deque<String> logBaris = new ArrayDeque<>();
    private static final int LOG_MAKS = 40;

    private MesinAi() { }

    public static File dirAi(Context ctx) {
        return new File(ctx.getFilesDir(), "ai");
    }

    public static boolean terpasang(Context ctx) {
        File root = dirAi(ctx);
        return new File(root, "rootfs/usr/bin/bash").exists()
            && new File(root, "rootfs/usr/bin/bun").exists()
            && new File(root, "bridge/server.js").exists();
    }

    public static boolean berjalan() {
        return proses != null && proses.isAlive() && serverHidup();
    }

    /** Mulai mesin. Idempoten & aman dipanggil berkali-kali (termasuk selama pemasangan). */
    public static synchronized void mulai(Context ctx, Status cb) {
        if (berjalan()) {
            kirim(cb, 100, "AI siap");
            UI.post(() -> cb.onSelesai(true, "siap"));
            return;
        }
        if (sedangJalan) {
            tertunda.add(cb);
            return;
        }
        sedangJalan = true;
        dibatalkan.set(false);
        final Context app = ctx.getApplicationContext();

        EKSEKUTOR.execute(() -> {
            // semua callback yang ingin diberitahu hasilnya (asli + yang tertunda selama pemasangan)
            List<Status> semua = new ArrayList<>();
            semua.add(cb);
            semua.addAll(tertunda);
            tertunda.clear();

            boolean sukses = false;
            String pesan = "AI siap";
            try {
                // 1. Pasang bila perlu
                if (!terpasang(app)) {
                    pasang(app, cb);
                }
                // 2. Jalankan
                kirim(cb, 80, "Menjalankan mesin AI…");
                jalankan(app);
                // 3. Tunggu benar-benar siap
                kirim(cb, 90, "Menunggu AI siap…");
                pesan = tungguSiap(120_000);
                sukses = pesan == null;
                if (!sukses) pesan = "AI gagal siap: " + pesan;
                else pesan = "AI siap";
            } catch (Throwable e) {
                Log.e(TAG, "gagal menyiapkan AI", e);
                pesan = "AI gagal: " + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : (" - " + e.getMessage()));
            }
            sedangJalan = false;
            final boolean s = sukses;
            final String p = pesan;
            UI.post(() -> {
                for (Status s2 : semua) s2.onSelesai(s, p);
            });
        });
    }

    private static void kirim(Status cb, int persen, String pesan) {
        if (cb != null) UI.post(() -> cb.onProgres(persen, pesan));
    }

    // =========================================================
    //  PEMASANGAN
    // =========================================================

    private static void pasang(Context ctx, Status cb) throws Exception {
        File root = dirAi(ctx);
        root.mkdirs();

        // 1) rootfs Ubuntu (tar) — AAPT2 telah dekompress .gz saat build, simpan sebagai .tar
        File rootfs = new File(root, "rootfs");
        if (!new File(rootfs, "usr/bin/bash").exists()) {
            kirim(cb, 5, "Menyiapkan shell Ubuntu…");
            hapusIsi(rootfs);
            rootfs.mkdirs();
            File tarFile = new File(root, "rootfs.tmp.tar");
            salinAset(ctx, "ai/rootfs.tar", tarFile);
            try (FileInputStream fis = new FileInputStream(tarFile)) {
                TarEkstrak.ekstrak(fis, rootfs, (done, total) ->
                    kirim(cb, 5 + (int) (45L * done / Math.max(1, total)),
                        "Menyiapkan shell Ubuntu…"));
            } finally {
                tarFile.delete();
            }
        }

        // 2) Bun (binary mentah, .gz sudah di-dekompress AAPT2 saat build)
        File bun = new File(rootfs, "usr/bin/bun");
        if (!bun.exists()) {
            kirim(cb, 55, "Memasang mesin AI…");
            File bunTmp = new File(root, "bun.tmp");
            salinAset(ctx, "ai/bun", bunTmp);
            bun.getParentFile().mkdirs();
            try (InputStream in = new FileInputStream(bunTmp);
                 FileOutputStream out = new FileOutputStream(bun)) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            } finally {
                bunTmp.delete();
            }
            bun.setExecutable(true, true);
        }

        // 3) Bridge JS -> root/bridge
        kirim(cb, 70, "Memasang mesin AI…");
        File bridge = new File(root, "bridge");
        bridge.mkdirs();
        String[] js = {"server.js", "identity.js", "anthropic.js", "proxy.js", "panel.js",
            "egress-proxy.js", "token-budget.js", "transport-fingerprint.js"};
        for (String f : js) salinAset(ctx, "ai/" + f, new File(bridge, f));
        salinAset(ctx, "ai/package.json", new File(bridge, "package.json"));
        salinAset(ctx, "ai/transport-baseline.json", new File(bridge, "transport-baseline.json"));

        // 4) folder kerja proot
        new File(root, "tmp").mkdirs();
        new File(rootfs, "tmp").mkdirs();
        new File(rootfs, "root").mkdirs();
        new File(rootfs, "dev").mkdirs();
        new File(rootfs, "proc").mkdirs();
        kirim(cb, 75, "Pemasangan selesai");
    }

    private static void salinAset(Context ctx, String nama, File tujuan) throws Exception {
        tujuan.getParentFile().mkdirs();
        try (InputStream in = ctx.getAssets().open(nama);
             OutputStream out = new FileOutputStream(tujuan)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }

    private static void hapusIsi(File dir) {
        File[] isi = dir.listFiles();
        if (isi == null) return;
        for (File f : isi) {
            if (f.isDirectory()) {
                hapusIsi(f);
                f.delete();
            } else {
                f.delete();
            }
        }
    }

    // =========================================================
    //  MENJALANKAN
    // =========================================================

    private static void jalankan(Context ctx) throws Exception {
        File root = dirAi(ctx);
        File rootfs = new File(root, "rootfs");
        File bridge = new File(root, "bridge");

        // proot dijalankan dari nativeLibraryDir (satu-satunya yang boleh exec di Android 10+)
        File proot = cariProot(ctx);
        if (proot == null) {
            throw new IllegalStateException("libproot.so tidak ditemukan");
        }

        List<String> cmd = new ArrayList<>();
        cmd.add(proot.getAbsolutePath());
        cmd.add("--link2symlink");
        cmd.add("-r"); cmd.add(rootfs.getAbsolutePath());
        cmd.add("-b"); cmd.add("/dev:/dev");
        cmd.add("-b"); cmd.add("/proc:/proc");
        cmd.add("-b"); cmd.add("/sys:/sys");
        cmd.add("-b"); cmd.add(bridge.getAbsolutePath() + ":/bridge");
        cmd.add("-w"); cmd.add("/bridge");
        // env
        cmd.add("/usr/bin/env");
        cmd.add("HOME=/root");
        cmd.add("PATH=/usr/local/bin:/usr/bin:/bin");
        cmd.add("HOST=127.0.0.1");
        cmd.add("PORT=" + PORT);
        cmd.add("TMPDIR=/tmp");
        cmd.add("PROOT_NO_SECCOMP=1");
        cmd.add("BUN_INSTALL=/root/.bun");
        cmd.add("/usr/bin/bun");
        cmd.add("server.js");

        File tmp = new File(root, "tmp");
        tmp.mkdirs();

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(root);
        pb.redirectErrorStream(true);
        pb.environment().put("PROOT_TMP_DIR", tmp.getAbsolutePath());
        pb.environment().put("PROOT_NO_SECCOMP", "1");
        Log.i(TAG, "menjalankan: " + String.join(" ", cmd));
        synchronized (logBaris) { logBaris.clear(); }
        proses = pb.start();

        // tangkap output (proot/bun) ke logcat + simpan cuplikan utk pesan gagal
        final InputStream out = proses.getInputStream();
        Thread t = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(out))) {
                String baris;
                int n = 0;
                while ((baris = r.readLine()) != null && n++ < 400) {
                    Log.i(TAG, "bun| " + baris);
                    synchronized (logBaris) {
                        logBaris.addLast(baris);
                        while (logBaris.size() > LOG_MAKS) logBaris.removeFirst();
                    }
                }
            } catch (Exception ignored) { }
        });
        t.setDaemon(true);
        t.start();
    }

    private static String cuplikanLog() {
        synchronized (logBaris) {
            if (logBaris.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            for (String s : logBaris) {
                if (sb.length() > 0) sb.append(" | ");
                sb.append(s.trim());
            }
            return sb.toString();
        }
    }

    /** Temukan libproot.so: hanya nativeLibraryDir (direktori satu-satunya yang executable di Android 10+).
     *  Cari rekursif; bila belum ada, ekstrak dari APK zip ke nativeLibraryDir itu sendiri. */
    private static File cariProot(Context ctx) {
        String libDir = ctx.getApplicationInfo().nativeLibraryDir;
        if (libDir == null) return null;
        File libDirFile = new File(libDir);

        // 1. Cari rekursif di nativeLibraryDir
        File found = cariProotRekursif(libDirFile, "libproot.so");
        if (found != null) {
            found.setExecutable(true, false);
            return found;
        }

        // 2. Fallback: ekstrak lib/arm64-v8a/libproot.so dari APK ke nativeLibraryDir (exec OK)
        try {
            String apk = ctx.getApplicationInfo().sourceDir;
            try (ZipFile zip = new ZipFile(apk)) {
                ZipEntry ent = zip.getEntry("lib/arm64-v8a/libproot.so");
                if (ent != null) {
                    libDirFile.mkdirs();
                    File out = new File(libDirFile, "libproot.so");
                    try (InputStream in = zip.getInputStream(ent);
                         FileOutputStream fos = new FileOutputStream(out)) {
                        byte[] buf = new byte[1 << 16];
                        int n;
                        while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
                    }
                    out.setExecutable(true, false);
                    if (out.exists() && out.isFile()) return out;
                }
            }
        } catch (Exception ignored) { }

        return null;
    }

    private static File cariProotRekursif(File dir, String nama) {
        if (!dir.isDirectory()) return null;
        File[] isi = dir.listFiles();
        if (isi == null) return null;
        for (File f : isi) {
            if (f.isDirectory()) {
                File ketemu = cariProotRekursif(f, nama);
                if (ketemu != null) return ketemu;
            } else if (f.getName().equals(nama) && f.isFile()) {
                return f;
            }
        }
        return null;
    }

    private static void salinAsetKe(Context ctx, String nama, File tujuan) throws Exception {
        tujuan.getParentFile().mkdirs();
        try (InputStream in = ctx.getAssets().open(nama);
             FileOutputStream out = new FileOutputStream(tujuan)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }

    /** null = siap; selain itu pesan kegagalan. */
    private static String tungguSiap(long batasMs) throws Exception {
        long mulai = System.currentTimeMillis();
        int tidur = 500;
        while (System.currentTimeMillis() - mulai < batasMs) {
            if (dibatalkan.get()) return "dibatalkan";
            if (proses == null) return "proses tidak ada";
            if (!proses.isAlive()) {
                Integer exit = null;
                try { exit = proses.exitValue(); } catch (Exception ignored) { }
                // beri waktu thread pembaca log menuntaskan sisa output
                try { Thread.sleep(400); } catch (InterruptedException ignored) { }
                String cuplik = cuplikanLog();
                return "proses berhenti (exit=" + exit + ")"
                    + (cuplik.isEmpty() ? "" : ": " + cuplik);
            }
            if (serverHidup()) return null;
            Thread.sleep(tidur);
            if (tidur < 2000) tidur += 250;
        }
        return "timeout " + (batasMs / 1000) + "s";
    }

    private static boolean serverHidup() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("http://127.0.0.1:" + PORT + "/v1/models").openConnection();
            c.setConnectTimeout(1200);
            c.setReadTimeout(2000);
            int code = c.getResponseCode();
            return code == 200;
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    public static void hentikan() {
        dibatalkan.set(true);
        if (proses != null) {
            try { proses.destroy(); } catch (Exception ignored) { }
            proses = null;
        }
    }
}
