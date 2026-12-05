package com.fatkhur.money.ai;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Mesin AI lokal: shell Ubuntu (rootfs) + Bun + bridge.
 *
 * Kenapa begini:
 *  - Android 10+ (targetSdk 34) melarang exec berkas dari folder data (W^X).
 *    Satu-satunya tempat yang boleh exec adalah nativeLibraryDir, jadi proot
 *    dipaket sebagai libfathin_proot.so dan dieksekusi dari sana.
 *  - Proot di sini PIE (PT_INTERP /system/bin/linker64), jadi ia butuh loader
 *    pendamping libfathin_loader.so yang dialamatkan lewat PROOT_LOADER.
 *    Proot static lama gagal `execve("/usr/bin/env"): Permission denied`
 *    karena loader yang ditanamnya ditulis ke folder data lalu ditolak SELinux.
 *  - Bun ada di dalam rootfs, jadi loader glibc yang dibutuhkannya tersedia.
 *  - Rootfs dan bun TIDAK dibundel di APK. Keduanya diunduh sekali saat
 *    pemasangan pertama (lihat {@link PasangRuntime} dan {@link AsetRuntime}),
 *    sehingga APK tetap kecil dan isi artefak terverifikasi hash.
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
    /** Versi skema pemasangan. Naikkan bila format rootfs berubah agar
     *  pemasangan lama dibuang, bukan dipakai ulang. */
    private static final String PENANDA = ".pemasangan";
    private static final String PENANDA_ISI =
        "rootfs=2.2.5;layout=pax+symlink-relatif;aset=unduh;gate=crc32";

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
        File penanda = new File(root, PENANDA);
        if (!penanda.isFile()) return false;
        // Isi penanda harus cocok. Keberadaan berkas saja tidak cukup: pemasangan
        // 2.2.3 (rootfs dibundel) punya penanda, dan tanpa cek isi upgrade tidak
        // akan pernah memicu skema baru (unduh + swap).
        if (!PENANDA_ISI.equals(bacaPenanda(penanda))) return false;
        return new File(root, "rootfs/usr/bin/bash").exists()
            && new File(root, "rootfs/usr/bin/bun").exists()
            && new File(root, "bridge/server.js").exists();
    }

    private static String bacaPenanda(File f) {
        try (InputStream in = new java.io.FileInputStream(f)) {
            byte[] b = new byte[(int) Math.min(256, f.length())];
            int n = in.read(b);
            return n <= 0 ? null : new String(b, 0, n, "UTF-8").trim();
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean berjalan() {
        return proses != null && proses.isAlive() && serverHidup();
    }

    /** Dipakai pengunduh/ekstraktor untuk berhenti cepat saat {@link #hentikan()} dipanggil. */
    public static boolean dihentikan() {
        return dibatalkan.get();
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
        File penanda = new File(root, PENANDA);

        // Rootfs lama TIDAK dihapus di sini. Pemasang membangun rootfs baru di
        // sampingnya lalu menukar di akhir, sehingga unduhan yang gagal di
        // tengah tidak mematikan mesin yang sebelumnya sudah berjalan.

        // 1) rootfs + bun: unduh terverifikasi lalu ekstrak ke staging dan
        //    tukar atomik. Tidak ada aset 75 MB/107 MB di APK.
        PasangRuntime pemasang = new PasangRuntime(ctx, root,
            (persen, pesan) -> kirim(cb, persen, pesan));
        pemasang.jalankan();

        // 2) Bridge JS -> root/bridge
        kirim(cb, 96, "Memasang mesin AI…");
        File bridge = new File(root, "bridge");
        bridge.mkdirs();
        String[] js = {"server.js", "identity.js", "anthropic.js", "proxy.js", "panel.js",
            "egress-proxy.js", "token-budget.js", "transport-fingerprint.js"};
        for (String f : js) salinAset(ctx, "ai/" + f, new File(bridge, f));
        salinAset(ctx, "ai/package.json", new File(bridge, "package.json"));
        salinAset(ctx, "ai/transport-baseline.json", new File(bridge, "transport-baseline.json"));

        // 3) folder kerja proot + penanda terakhir (gerbang terpasang())
        File rootfs = new File(root, "rootfs");
        new File(root, "tmp").mkdirs();
        new File(rootfs, "tmp").mkdirs();
        new File(rootfs, "root").mkdirs();
        new File(rootfs, "dev").mkdirs();
        new File(rootfs, "proc").mkdirs();
        try (FileOutputStream out = new FileOutputStream(penanda)) {
            out.write(PENANDA_ISI.getBytes("UTF-8"));
        }
        kirim(cb, 99, "Pemasangan selesai");
    }

    private static void salinAset(Context ctx, String nama, File tujuan) throws Exception {
        tujuan.getParentFile().mkdirs();
        try (InputStream in = ctx.getAssets().open(nama);
             FileOutputStream out = new FileOutputStream(tujuan)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) != -1) { if (n > 0) out.write(buf, 0, n); }
        }
    }

    static void hapusIsi(File dir) {
        File[] isi = dir.listFiles();
        if (isi == null) return;
        for (File f : isi) {
            try {
                // Jangan pernah masuk lewat symlink: rootfs berisi `bin -> usr/bin`,
                // dan menelusurinya akan menghapus isi folder tujuan.
                if (java.nio.file.Files.isSymbolicLink(f.toPath())) {
                    f.delete();
                } else if (f.isDirectory()) {
                    hapusIsi(f);
                    f.delete();
                } else {
                    f.delete();
                }
            } catch (Exception ignored) { }
        }
    }

    // =========================================================
    //  MENJALANKAN
    // =========================================================

    private static void jalankan(Context ctx) throws Exception {
        File root = dirAi(ctx);
        File rootfs = new File(root, "rootfs");
        File bridge = new File(root, "bridge");
        File tmp = new File(root, "tmp");
        tmp.mkdirs();

        // proot + loader dijalankan dari nativeLibraryDir (satu-satunya yang boleh exec di Android 10+)
        File proot = cariLib(ctx, "libfathin_proot.so");
        File loader = cariLib(ctx, "libfathin_loader.so");
        if (proot == null) throw new IllegalStateException("libfathin_proot.so tidak ditemukan");
        if (loader == null) throw new IllegalStateException("libfathin_loader.so tidak ditemukan");

        // DNS guest: proot tidak menerjemahkan getaddrinfo Android, jadi /etc/resolv.conf
        // diisi server DNS jaringan aktif + cadangan publik, lalu di-bind ke guest.
        File resolver = new File(tmp, "resolv.conf");
        tulisResolver(resolver, ctx);

        List<String> cmd = new ArrayList<>();
        cmd.add(proot.getAbsolutePath());
        cmd.add("--kill-on-exit");
        cmd.add("--link2symlink");
        cmd.add("-0");
        // Path kanonik: /data/user/0 adalah symlink ke /data/data (atau sebaliknya
        // pada perangkat tertentu). Proot membandingkan path apa adanya, dan
        // root yang tidak kanonik membuat bind di dalam guest meleset.
        cmd.add("-r"); cmd.add(rootfs.getCanonicalPath());
        cmd.add("-b"); cmd.add("/dev");
        cmd.add("-b"); cmd.add("/proc");
        // /bin, /sbin, /lib adalah symlink di rootfs. Bila SELinux menolak
        // symlink saat ekstraksi, ketiganya tidak ada dan loader glibc tak
        // ditemukan. Bind hanya bila jalur guest benar-benar hilang, supaya
        // tidak ada bind ganda di atas symlink yang sudah valid.
        tambahBindBilaHilang(cmd, rootfs, "bin", "usr/bin");
        tambahBindBilaHilang(cmd, rootfs, "sbin", "usr/sbin");
        tambahBindBilaHilang(cmd, rootfs, "lib", "usr/lib");
        tambahBindBilaHilang(cmd, rootfs, "lib64", "usr/lib64");
        cmd.add("-b"); cmd.add(resolver.getAbsolutePath() + ":/etc/resolv.conf");
        cmd.add("-b"); cmd.add(bridge.getAbsolutePath() + ":/bridge");
        cmd.add("-w"); cmd.add("/bridge");
        // env
        cmd.add("/usr/bin/env");
        cmd.add("HOME=/root");
        cmd.add("PATH=/usr/local/bin:/usr/bin:/bin");
        cmd.add("HOST=127.0.0.1");
        cmd.add("PORT=" + PORT);
        cmd.add("TMPDIR=/tmp");
        cmd.add("BUN_INSTALL=/root/.bun");
        cmd.add("LANG=C.UTF-8");
        cmd.add("/usr/bin/bun");
        cmd.add("server.js");

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(root);
        pb.redirectErrorStream(true);
        // Environment Android diwarisi penuh ke proot dan bisa membingungkan
        // glibc di guest (LD_*, ANDROID_*, JAVA_HOME host). Kosongkan dulu,
        // isi hanya yang dibutuhkan mesin.
        java.util.Map<String, String> env = pb.environment();
        env.clear();
        env.put("PROOT_LOADER", loader.getAbsolutePath());
        env.put("PROOT_TMP_DIR", tmp.getAbsolutePath());
        env.put("PROOT_NO_SECCOMP", "1");
        env.put("HOME", "/root");
        env.put("PATH", "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin");
        env.put("LANG", "C.UTF-8");
        env.put("TMPDIR", "/tmp");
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

    /** Tambah `-b <rootfs>/<tujuan>:/<guest>` hanya bila jalur guest tidak
     *  menghasilkan direktori nyata (symlink ditolak atau menggantung) dan
     *  direktori tujuan benar-benar ada. */
    private static void tambahBindBilaHilang(List<String> cmd, File rootfs, String guest, String tujuan) {
        File jalurGuest = new File(rootfs, guest);
        // exists() mengikuti symlink: symlink menggantung bernilai false,
        // sehingga kasus itu ikut di-bind dan /bin tetap bisa dipakai.
        if (jalurGuest.isDirectory()) return;
        File asal = new File(rootfs, tujuan);
        if (!asal.isDirectory()) return;
        cmd.add("-b");
        cmd.add(asal.getAbsolutePath() + ":/" + guest);
    }

    /** Temukan pustaka native: hanya nativeLibraryDir (direktori satu-satunya yang executable di
     *  Android 10+). Cari rekursif; bila belum ada, ekstrak dari APK zip ke folder itu sendiri. */
    private static File cariLib(Context ctx, String nama) {
        String libDir = ctx.getApplicationInfo().nativeLibraryDir;
        if (libDir == null) return null;
        File libDirFile = new File(libDir);

        File found = cariRekursif(libDirFile, nama);
        if (found != null) {
            found.setExecutable(true, false);
            return found;
        }

        try {
            String apk = ctx.getApplicationInfo().sourceDir;
            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(apk)) {
                java.util.zip.ZipEntry ent = zip.getEntry("lib/arm64-v8a/" + nama);
                if (ent != null) {
                    libDirFile.mkdirs();
                    File out = new File(libDirFile, nama);
                    try (InputStream in = zip.getInputStream(ent);
                         FileOutputStream fos = new FileOutputStream(out)) {
                        byte[] buf = new byte[1 << 16];
                        int n;
                        while ((n = in.read(buf)) != -1) { if (n > 0) fos.write(buf, 0, n); }
                    }
                    out.setExecutable(true, false);
                    if (out.isFile()) return out;
                }
            }
        } catch (Exception ignored) { }

        return null;
    }

    private static File cariRekursif(File dir, String nama) {
        if (!dir.isDirectory()) return null;
        File[] isi = dir.listFiles();
        if (isi == null) return null;
        for (File f : isi) {
            if (f.isDirectory()) {
                File ketemu = cariRekursif(f, nama);
                if (ketemu != null) return ketemu;
            } else if (f.getName().equals(nama) && f.isFile()) {
                return f;
            }
        }
        return null;
    }

    /** /etc/resolv.conf guest: DNS jaringan aktif dulu, publik sebagai cadangan.
     *  Tanpa ini bun/unduhan di dalam sandbox gagal "Could not resolve host". */
    private static void tulisResolver(File tujuan, Context ctx) {
        Set<String> server = new LinkedHashSet<>();
        String search = "";
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                Network aktif = cm.getActiveNetwork();
                if (aktif != null) {
                    LinkProperties lp = cm.getLinkProperties(aktif);
                    kumpulkanDns(lp, server);
                    search = domain(lp);
                }
                for (Network n : cm.getAllNetworks()) {
                    if (n.equals(aktif)) continue;
                    kumpulkanDns(cm.getLinkProperties(n), server);
                }
            }
        } catch (Exception ignored) { }
        server.add("1.1.1.1");
        server.add("8.8.8.8");

        StringBuilder sb = new StringBuilder();
        if (!search.isEmpty()) sb.append("search ").append(search).append('\n');
        for (String s : server) sb.append("nameserver ").append(s).append('\n');
        try (FileOutputStream out = new FileOutputStream(tujuan)) {
            out.write(sb.toString().getBytes("UTF-8"));
        } catch (Exception ignored) { }
    }

    private static void kumpulkanDns(LinkProperties lp, Set<String> keluar) {
        if (lp == null) return;
        for (java.net.InetAddress a : lp.getDnsServers()) {
            if (a != null) keluar.add(a.getHostAddress());
        }
    }

    private static String domain(LinkProperties lp) {
        if (lp == null || lp.getDomains() == null) return "";
        return lp.getDomains().replace(',', ' ').trim();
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
            // /health murni lokal; /v1/models menyentuh upstream sehingga gagal
            // saat offline walau server sudah siap.
            c = (HttpURLConnection) new URL("http://127.0.0.1:" + PORT + "/health").openConnection();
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
