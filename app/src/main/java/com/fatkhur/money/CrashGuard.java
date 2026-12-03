package com.fatkhur.money;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Menangkap crash, menyimpannya ke file, lalu menutup activity dengan aman
 * (bukan force close kosong). Saat app dibuka lagi, tawarkan lihat/salin laporan.
 */
public final class CrashGuard implements Thread.UncaughtExceptionHandler {

    private static final String FILE = "crash_terakhir.txt";
    private final Thread.UncaughtExceptionHandler bawaan;
    private final Context ctx;

    private CrashGuard(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.bawaan = Thread.getDefaultUncaughtExceptionHandler();
    }

    public static void pasang(Context ctx) {
        Thread.setDefaultUncaughtExceptionHandler(new CrashGuard(ctx));
    }

    @Override
    public void uncaughtException(Thread t, Throwable e) {
        try {
            StringWriter sw = new StringWriter();
            e.printStackTrace(new PrintWriter(sw));
            ctx.openFileOutput(FILE, Context.MODE_PRIVATE)
                .write(sw.toString().getBytes("UTF-8"));
        } catch (Exception ignored) { }
        if (bawaan != null) bawaan.uncaughtException(t, e);
    }

    /** Tampilkan dialog laporan crash jika ada (dipanggil dari MainActivity onCreate). */
    public static void tawarkanLaporan(Activity activity) {
        try {
            java.io.File f = activity.getFileStreamPath(FILE);
            if (!f.exists() || f.length() == 0) return;
            byte[] b = new byte[(int) Math.min(f.length(), 60000)];
            java.io.DataInputStream in = new java.io.DataInputStream(activity.openFileInput(FILE));
            in.readFully(b);
            in.close();
            final String isi = new String(b, "UTF-8");

            new androidx.appcompat.app.AlertDialog.Builder(activity)
                .setTitle("😕 Aplikasi sempat error")
                .setMessage("Laporan error tersimpan. Salin dan kirim ke pengembang agar bisa diperbaiki.")
                .setPositiveButton("Salin laporan", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("crash", isi));
                    android.widget.Toast.makeText(activity, "Laporan disalin", android.widget.Toast.LENGTH_SHORT).show();
                    f.delete();
                })
                .setNegativeButton("Hapus", (d, w) -> f.delete())
                .show();
        } catch (Exception ignored) { }
    }
}
