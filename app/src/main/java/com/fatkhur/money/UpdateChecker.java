package com.fatkhur.money;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.appcompat.app.AlertDialog;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Cek versi terbaru dari versi.json di GitHub.
 * Jika ada versi lebih baru, tawarkan unduh via browser (bukan unduh dalam app).
 */
public final class UpdateChecker {

    private static final String URL_VERSI =
        "https://raw.githubusercontent.com/khamidlillah77/fatkhur-money/main/versi.json";

    private static final ExecutorService EKSEKUTOR = Executors.newSingleThreadExecutor();
    private static final Handler UI = new Handler(Looper.getMainLooper());

    private UpdateChecker() { }

    /** Dipanggil dari onCreate activity utama. Tenang kalau offline. */
    public static void cek(Activity activity) {
        EKSEKUTOR.execute(() -> {
            try {
                JSONObject j = ambilJson();
                if (j == null) return;
                int codeBaru = j.getInt("versionCode");
                String namaVersi = j.getString("versiTerbaru");
                String catatan = j.optString("catatan", "");
                String urlApk = j.getString("urlApk");

                if (codeBaru > BuildConfig.VERSION_CODE) {
                    UI.post(() -> tawarkan(activity, namaVersi, catatan, urlApk));
                }
            } catch (Exception ignored) {
                // offline / JSON rusak: abaikan saja
            }
        });
    }

    private static JSONObject ambilJson() throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(URL_VERSI).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        try {
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
            return new JSONObject(sb.toString());
        } finally {
            c.disconnect();
        }
    }

    private static void tawarkan(Activity activity, String versi, String catatan, String urlApk) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        new AlertDialog.Builder(activity)
            .setTitle("Update tersedia: v" + versi)
            .setMessage(catatan.isEmpty()
                ? "Versi baru tersedia. Unduh lewat browser?"
                : catatan + "\n\nUnduh lewat browser?")
            .setPositiveButton("Buka Browser", (d, w) -> {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(urlApk));
                activity.startActivity(i);
            })
            .setNegativeButton("Nanti", null)
            .show();
    }
}
