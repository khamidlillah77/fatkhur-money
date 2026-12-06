package com.fatkhur.money.ai;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Jalur AI langsung (BYOK — Bring Your Own Key): memanggil API resmi Gemini
 * dan Groq lewat HTTPS langsung dari aplikasi, memakai kunci API milik
 * pengguna sendiri yang dimasukkan di Pengaturan (Lainnya → AI Langsung).
 *
 * Jalur ini LAPISAN BARU di samping bridge OpenCode/proot ({@link MesinAi}):
 * tidak butuh runtime yang diunduh, tidak menyentuh assets/ai, dan bila
 * gagal total pemanggil jatuh kembali ke jalur lama seperti biasa.
 *
 * Urutan percobaan di {@link #tanya}: Gemini (kunci terisi) → Groq (kunci
 * terisi) → null, pemanggil melanjutkan ke bridge lama.
 *
 * Keamanan: kunci hanya disimpan di SharedPreferences privat aplikasi dan
 * TIDAK pernah ditulis ke log, pesan error, atau backup (fitur backup
 * JSON/.db tidak membaca SharedPreferences sama sekali). Pesan error dari
 * penyedia disaring dari kemungkinan memuat kunci sebelum ditampilkan.
 */
public final class MesinAiLangsung {

    private static final String PREF = "ai_langsung";
    private static final String K_GEMINI = "kunci_gemini";
    private static final String K_GROQ = "kunci_groq";
    private static final String K_TGL = "kuota_tanggal";
    private static final String K_PAKAI = "kuota_terpakai";
    private static final String K_BERITAHU = "kuota_habis_diberitahu";

    /** Batas jawaban berhasil jalur langsung per hari per perangkat. */
    public static final int KUOTA_HARIAN = 100;

    private static final String[] MODEL_GEMINI = {"gemini-2.5-flash", "gemini-2.5-flash-lite"};
    private static final String[] MODEL_GROQ = {"llama-3.3-70b-versatile", "openai/gpt-oss-120b"};

    private static final int TIMEOUT_BACA_MS = 60_000;

    private MesinAiLangsung() { }

    /** Hasil satu putaran pemanggilan jalur langsung. */
    public static final class Hasil {
        /** Teks jawaban; null bila semua penyedia gagal. */
        public String jawab;
        /** "Gemini" / "Groq" — penyedia yang menjawab. */
        public String penyedia;
        /** Model yang menjawab. */
        public String model;
        /** Pesan error informatif terakhir bila gagal (tanpa kunci API). */
        public String galat;
        /** true bila kegagalan terakhir adalah koneksi (bukan penolakan HTTP). */
        public boolean koneksi;
    }

    // =========================================================
    //  KUNCI API
    // =========================================================

    private static SharedPreferences pref(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static String kunciGemini(Context ctx) {
        return pref(ctx).getString(K_GEMINI, "").trim();
    }

    public static String kunciGroq(Context ctx) {
        return pref(ctx).getString(K_GROQ, "").trim();
    }

    public static boolean adaKunci(Context ctx) {
        return !kunciGemini(ctx).isEmpty() || !kunciGroq(ctx).isEmpty();
    }

    /** Simpan kunci dari layar Pengaturan. String kosong = kunci dihapus. */
    public static void simpanKunci(Context ctx, String gemini, String groq) {
        pref(ctx).edit()
            .putString(K_GEMINI, gemini == null ? "" : gemini.trim())
            .putString(K_GROQ, groq == null ? "" : groq.trim())
            .apply();
    }

    // =========================================================
    //  PEMBATAS HARIAN
    // =========================================================

    private static String hariIni() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    private static int terpakaiHariIni(Context ctx) {
        SharedPreferences p = pref(ctx);
        if (!hariIni().equals(p.getString(K_TGL, ""))) return 0;
        return p.getInt(K_PAKAI, 0);
    }

    /** Sisa kuota jalur langsung hari ini (reset otomatis berganti hari). */
    public static int sisaKuota(Context ctx) {
        return Math.max(0, KUOTA_HARIAN - terpakaiHariIni(ctx));
    }

    /** Catat satu jawaban BERHASIL dari jalur langsung. Kegagalan tidak dihitung. */
    public static void catatBerhasil(Context ctx) {
        SharedPreferences p = pref(ctx);
        int n = hariIni().equals(p.getString(K_TGL, "")) ? p.getInt(K_PAKAI, 0) : 0;
        p.edit()
            .putString(K_TGL, hariIni())
            .putInt(K_PAKAI, n + 1)
            .putBoolean(K_BERITAHU, false)
            .apply();
    }

    /** true bila pengguna belum diberi tahu (hari ini) bahwa kuota habis. */
    public static boolean perluBeriTahuHabis(Context ctx) {
        SharedPreferences p = pref(ctx);
        if (!hariIni().equals(p.getString(K_TGL, ""))) return true;
        return !p.getBoolean(K_BERITAHU, false);
    }

    public static void tandaiBeriTahuHabis(Context ctx) {
        pref(ctx).edit()
            .putString(K_TGL, hariIni())
            .putBoolean(K_BERITAHU, true)
            .apply();
    }

    // =========================================================
    //  PEMANGGILAN
    // =========================================================

    /**
     * Coba jawab memakai jalur langsung. {@code pesan} adalah daftar pesan
     * gaya OpenAI yang dibangun pemanggil (elemen pertama role "system"
     * berisi prompt sistem + konteks; sisanya user/assistant).
     *
     * Urutan: Gemini (model utama lalu cadangan) → Groq (idem). Hasil
     * pertama yang berhasil dikembalikan; bila semua gagal, {@code jawab}
     * null dan {@code galat} berisi pesan informatif terakhir.
     */
    public static Hasil tanya(Context ctx, JSONArray pesan) {
        Hasil terakhir = new Hasil();
        terakhir.galat = "Jalur langsung tidak tersedia.";

        // Pisahkan prompt sistem + konteks dari riwayat percakapan.
        StringBuilder sistem = new StringBuilder();
        List<String[]> riwayat = new ArrayList<>(); // [peran, isi]
        try {
            for (int i = 0; i < pesan.length(); i++) {
                JSONObject o = pesan.getJSONObject(i);
                String peran = o.optString("role", "user");
                String isi = o.optString("content", "");
                if ("system".equals(peran)) {
                    if (sistem.length() > 0) sistem.append("\n\n");
                    sistem.append(isi);
                } else {
                    riwayat.add(new String[]{peran, isi});
                }
            }
        } catch (Exception e) {
            terakhir.galat = "Pesan tidak bisa disiapkan untuk jalur langsung.";
            return terakhir;
        }

        String kg = kunciGemini(ctx);
        if (!kg.isEmpty()) {
            for (String model : MODEL_GEMINI) {
                Hasil h = panggilGemini(kg, model, sistem.toString(), riwayat);
                if (h.jawab != null) return h;
                terakhir = h;
            }
        }
        String kq = kunciGroq(ctx);
        if (!kq.isEmpty()) {
            for (String model : MODEL_GROQ) {
                Hasil h = panggilGroq(kq, model, pesan);
                if (h.jawab != null) return h;
                terakhir = h;
            }
        }
        return terakhir;
    }

    // ----- Gemini -----

    private static Hasil panggilGemini(String kunci, String model, String sistem,
                                       List<String[]> riwayat) {
        Hasil h = new Hasil();
        h.penyedia = "Gemini";
        h.model = model;
        try {
            JSONObject body = new JSONObject();
            if (!sistem.isEmpty()) {
                JSONObject si = new JSONObject();
                JSONArray parts = new JSONArray();
                parts.put(new JSONObject().put("text", sistem));
                si.put("parts", parts);
                body.put("systemInstruction", si);
            }
            JSONArray contents = new JSONArray();
            for (String[] r : riwayat) {
                JSONObject o = new JSONObject();
                o.put("role", "assistant".equals(r[0]) ? "model" : "user");
                JSONArray parts = new JSONArray();
                parts.put(new JSONObject().put("text", r[1]));
                o.put("parts", parts);
                contents.put(o);
            }
            if (contents.length() == 0) {
                h.galat = "Gemini: tidak ada pesan untuk dikirim.";
                return h;
            }
            body.put("contents", contents);
            body.put("generationConfig", new JSONObject().put("maxOutputTokens", 800));

            String url = "https://generativelanguage.googleapis.com/v1beta/models/"
                + model + ":generateContent";
            HasilHttp hh = postHasil(url,
                new String[][]{{"x-goog-api-key", kunci}}, body.toString());
            if (hh.galatKoneksi != null) {
                h.koneksi = true;
                h.galat = "Gemini tidak terjangkau — " + hh.galatKoneksi;
                return h;
            }
            if (hh.kode >= 400) {
                h.galat = "Gemini menolak (HTTP " + hh.kode + "): "
                    + saring(pesanErrorPenyedia(hh.badan), kunci);
                return h;
            }
            JSONObject res = new JSONObject(hh.badan);
            JSONArray cand = res.optJSONArray("candidates");
            if (cand == null || cand.length() == 0) {
                String sebab = "";
                JSONObject pf = res.optJSONObject("promptFeedback");
                if (pf != null && pf.optString("blockReason", "").length() > 0) {
                    sebab = " (" + pf.optString("blockReason") + ")";
                }
                h.galat = "Gemini tidak memberi jawaban" + sebab + ".";
                return h;
            }
            JSONObject content = cand.getJSONObject(0).optJSONObject("content");
            StringBuilder sb = new StringBuilder();
            if (content != null) {
                JSONArray parts = content.optJSONArray("parts");
                if (parts != null) {
                    for (int i = 0; i < parts.length(); i++) {
                        sb.append(parts.getJSONObject(i).optString("text", ""));
                    }
                }
            }
            String teks = sb.toString().trim();
            if (teks.isEmpty()) {
                h.galat = "Gemini menjawab kosong.";
                return h;
            }
            h.jawab = teks;
        } catch (Exception e) {
            h.galat = "Gemini gagal diproses (" + e.getClass().getSimpleName() + ").";
        }
        return h;
    }

    // ----- Groq -----

    private static Hasil panggilGroq(String kunci, String model, JSONArray pesan) {
        Hasil h = new Hasil();
        h.penyedia = "Groq";
        h.model = model;
        try {
            JSONObject body = new JSONObject();
            body.put("model", model);
            body.put("messages", pesan);
            body.put("max_tokens", 800);
            HasilHttp hh = postHasil("https://api.groq.com/openai/v1/chat/completions",
                new String[][]{{"Authorization", "Bearer " + kunci}}, body.toString());
            if (hh.galatKoneksi != null) {
                h.koneksi = true;
                h.galat = "Groq tidak terjangkau — " + hh.galatKoneksi;
                return h;
            }
            if (hh.kode >= 400) {
                h.galat = "Groq menolak (HTTP " + hh.kode + "): "
                    + saring(pesanErrorPenyedia(hh.badan), kunci);
                return h;
            }
            JSONObject res = new JSONObject(hh.badan);
            JSONArray choices = res.optJSONArray("choices");
            if (choices == null || choices.length() == 0) {
                h.galat = "Groq tidak memberi jawaban.";
                return h;
            }
            String teks = choices.getJSONObject(0).getJSONObject("message")
                .optString("content", "").trim();
            if (teks.isEmpty()) {
                h.galat = "Groq menjawab kosong.";
                return h;
            }
            h.jawab = teks;
        } catch (Exception e) {
            h.galat = "Groq gagal diproses (" + e.getClass().getSimpleName() + ").";
        }
        return h;
    }

    // =========================================================
    //  HTTP + ERROR
    // =========================================================

    private static final class HasilHttp {
        int kode = -1;
        String badan;
        /** Non-null bila permintaan gagal di level koneksi (bukan respons HTTP). */
        String galatKoneksi;
    }

    private static HasilHttp postHasil(String url, String[][] headers, String body) {
        HasilHttp h = new HasilHttp();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/json");
            for (String[] hd : headers) c.setRequestProperty(hd[0], hd[1]);
            c.setConnectTimeout(10_000);
            c.setReadTimeout(TIMEOUT_BACA_MS);
            c.setDoOutput(true);
            try (OutputStream os = c.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }
            h.kode = c.getResponseCode();
            InputStream in = h.kode >= 400 ? c.getErrorStream() : c.getInputStream();
            h.badan = bacaSemua(in);
        } catch (Exception e) {
            h.galatKoneksi = pesanKoneksi(e);
        } finally {
            if (c != null) c.disconnect();
        }
        return h;
    }

    private static String bacaSemua(InputStream in) throws Exception {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
        }
        return sb.toString();
    }

    /** Petakan kegagalan koneksi menjadi sebab yang bisa ditindaklanjuti. */
    private static String pesanKoneksi(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof java.net.UnknownHostException) {
                return "alamat penyedia tidak ditemukan. Periksa koneksi internet (WiFi/data), lalu coba lagi.";
            }
            if (t instanceof java.net.SocketTimeoutException) {
                return "koneksi kehabisan waktu. Jaringan mungkin lambat — coba lagi sebentar lagi.";
            }
            if (t instanceof javax.net.ssl.SSLException) {
                return "koneksi aman gagal dibuat. Periksa internet dan pastikan tanggal/jam perangkat benar.";
            }
        }
        return "gangguan jaringan. Periksa koneksi internet, lalu coba lagi.";
    }

    /**
     * Ambil pesan error asli dari badan JSON penyedia. Kedua penyedia memakai
     * bentuk yang sama: {"error":{"message":"..."}}. Dibatasi ±220 karakter
     * agar gelembung chat tidak dibanjiri teks teknis.
     */
    private static String pesanErrorPenyedia(String badan) {
        if (badan == null || badan.isEmpty()) return "tanpa keterangan dari penyedia";
        try {
            JSONObject err = new JSONObject(badan).optJSONObject("error");
            if (err != null) {
                String m = err.optString("message", "").trim();
                if (!m.isEmpty()) return potong(m);
            }
        } catch (Exception ignored) { }
        return potong(badan.trim());
    }

    private static String potong(String s) {
        return s.length() > 220 ? s.substring(0, 220) + "…" : s;
    }

    /** Jaring pengaman: kunci API tidak boleh muncul di pesan yang ditampilkan. */
    private static String saring(String teks, String kunci) {
        if (teks == null) return "";
        if (kunci != null && !kunci.isEmpty()) teks = teks.replace(kunci, "***");
        return teks;
    }
}
