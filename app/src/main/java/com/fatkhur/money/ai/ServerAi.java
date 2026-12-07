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
import java.util.Date;
import java.util.Locale;

/**
 * Jalur AI lewat SERVER pribadi pengguna (proxy AI di server Fathin).
 *
 * Kunci API penyedia (Gemini/Groq) tinggal di server — aplikasi TIDAK
 * menyimpan kunci apa pun dan pengguna tidak memasukkan apa pun. Aplikasi
 * hanya memanggil satu endpoint kompatibel-OpenAI milik pengguna:
 *
 *     POST {BASE_URL}/v1/chat/completions
 *     Authorization: Bearer {APP_TOKEN}
 *     body: {"model": MODEL, "messages": [...], "max_tokens": 800}
 *
 * OCR memakai endpoint pendamping POST {BASE_URL}/v1/ocr (gambar data
 * URL + prompt) — lihat {@link #ocrVision}.
 *
 * Format messages sama persis dengan jalur bridge lama (system/user/
 * assistant), jadi pembangunan prompt/konteks dan pemrosesan respons
 * (protokol aksi AksiAi → kartu konfirmasi) tidak berubah sama sekali.
 *
 * Mengganti alamat server/token final CUKUP mengubah konstanta di kelas
 * ini saja. Sejak v2.2.24 kelas ini adalah SATU-SATUNYA jalur AI aplikasi
 * (bridge lokal Bun/proot/OpenCode sudah dibuang; lihat ARSIP-BRIDGE.md
 * di branch arsip-bridge-opencode).
 */
public final class ServerAi {

    // =========================================================
    //  KONFIGURASI SERVER — SATU-SATUNYA TEMPAT YANG PERLU DIUBAH
    //  setelah server AI selesai disiapkan.
    // =========================================================

    /** Alamat dasar server AI pribadi (tanpa garis miring di akhir). */
    public static final String BASE_URL = "https://ai.fathin-server.my.id";

    /** Token aplikasi untuk header Authorization ke server sendiri. */
    public static final String APP_TOKEN = "f0b0bfba47141d98eaf4e58db34093b6103246d92225a3fb87b8c6aa6bbec037";

    /** Nama model yang diminta ke server (server yang menentukan rute akhirnya). */
    public static final String MODEL = "auto";

    // =========================================================

    private static final String PREF = "server_ai";
    private static final String K_TGL = "kuota_tanggal";
    private static final String K_PAKAI = "kuota_terpakai";
    private static final String K_BERITAHU = "kuota_habis_diberitahu";

    /** Batas jawaban berhasil jalur server per hari per perangkat. */
    public static final int KUOTA_HARIAN = 100;

    private static final int TIMEOUT_BACA_MS = 60_000;

    private ServerAi() { }

    /** true bila alamat server sudah diisi (bukan placeholder lagi). */
    public static boolean siap() {
        return BASE_URL != null && BASE_URL.startsWith("http")
            && !BASE_URL.contains("GANTI-DENGAN");
    }

    /** Hasil satu pemanggilan jalur server. */
    public static final class Hasil {
        /** Teks jawaban; null bila gagal. */
        public String jawab;
        /** Pesan error informatif bila gagal (tanpa token). */
        public String galat;
        /** true bila kegagalan adalah koneksi (bukan penolakan HTTP). */
        public boolean koneksi;
    }

    // =========================================================
    //  PEMBATAS HARIAN
    // =========================================================

    private static SharedPreferences pref(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static String hariIni() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    private static int terpakaiHariIni(Context ctx) {
        SharedPreferences p = pref(ctx);
        if (!hariIni().equals(p.getString(K_TGL, ""))) return 0;
        return p.getInt(K_PAKAI, 0);
    }

    /** Sisa kuota jalur server hari ini (reset otomatis berganti hari). */
    public static int sisaKuota(Context ctx) {
        return Math.max(0, KUOTA_HARIAN - terpakaiHariIni(ctx));
    }

    /** Catat satu jawaban BERHASIL dari jalur server. Kegagalan tidak dihitung. */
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
     * Kirim daftar pesan (format yang sama dengan jalur bridge) ke server AI.
     * Hasil pertama yang berhasil dikembalikan; bila gagal, {@code jawab}
     * null dan {@code galat} berisi pesan informatif (kode HTTP + pesan
     * server, atau sebab koneksi) — token tidak pernah masuk pesan/log.
     */
    public static Hasil tanya(JSONArray pesan) {
        return tanya(pesan, 800);
    }

    /** Varian dengan batas token jawaban sendiri (mis. OCR butuh lebih panjang). */
    public static Hasil tanya(JSONArray pesan, int maksToken) {
        try {
            JSONObject body = new JSONObject();
            body.put("model", MODEL);
            body.put("messages", pesan);
            body.put("max_tokens", maksToken);
            return prosesRespons(postHasil(BASE_URL + "/v1/chat/completions", body.toString()));
        } catch (Exception e) {
            Hasil h = new Hasil();
            h.galat = "Server AI gagal diproses (" + e.getClass().getSimpleName() + ").";
            return h;
        }
    }

    /**
     * OCR berbasis VISION lewat server: kirim GAMBAR (data URL base64)
     * beserta prompt ke endpoint khusus OCR server:
     *
     *     POST {BASE_URL}/v1/ocr
     *     Authorization: Bearer {APP_TOKEN}
     *     body: {"image": "<data URL base64>", "prompt": "<instruksi OCR>"}
     *
     * Respons berbentuk kompatibel-OpenAI (choices[0].message.content),
     * sama seperti {@link #tanya} — pemanggil mengurai isinya (JSON item).
     * Sejak v2.2.25 inilah jalur UTAMA OCR aplikasi; teks ML Kit hanya
     * cadangan bila endpoint ini gagal.
     */
    public static Hasil ocrVision(String dataUrl, String prompt) {
        try {
            JSONObject body = new JSONObject();
            body.put("image", dataUrl);
            body.put("prompt", prompt);
            return prosesRespons(postHasil(BASE_URL + "/v1/ocr", body.toString()));
        } catch (Exception e) {
            Hasil h = new Hasil();
            h.galat = "Server AI gagal diproses (" + e.getClass().getSimpleName() + ").";
            return h;
        }
    }

    /** Ubah respons HTTP mentah menjadi {@link Hasil} (dipakai chat & OCR vision). */
    private static Hasil prosesRespons(HasilHttp hh) {
        Hasil h = new Hasil();
        try {
            if (hh.galatKoneksi != null) {
                h.koneksi = true;
                h.galat = "Server AI tidak terjangkau — " + hh.galatKoneksi;
                return h;
            }
            if (hh.kode >= 400) {
                h.galat = "Server AI menolak (HTTP " + hh.kode + "): "
                    + saring(pesanErrorServer(hh.badan));
                return h;
            }
            JSONObject res = new JSONObject(hh.badan);
            JSONArray choices = res.optJSONArray("choices");
            if (choices == null || choices.length() == 0) {
                h.galat = "Server AI tidak memberi jawaban.";
                return h;
            }
            String teks = choices.getJSONObject(0).getJSONObject("message")
                .optString("content", "").trim();
            if (teks.isEmpty()) {
                h.galat = "Server AI menjawab kosong.";
                return h;
            }
            h.jawab = teks;
        } catch (Exception e) {
            h.galat = "Server AI gagal diproses (" + e.getClass().getSimpleName() + ").";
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

    private static HasilHttp postHasil(String url, String body) {
        HasilHttp h = new HasilHttp();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Authorization", "Bearer " + APP_TOKEN);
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
                return "alamat server tidak ditemukan. Periksa koneksi internet (WiFi/data), lalu coba lagi.";
            }
            if (t instanceof java.net.SocketTimeoutException) {
                return "koneksi kehabisan waktu. Server atau jaringan mungkin lambat — coba lagi sebentar lagi.";
            }
            if (t instanceof javax.net.ssl.SSLException) {
                return "koneksi aman gagal dibuat. Periksa internet dan pastikan tanggal/jam perangkat benar.";
            }
        }
        return "gangguan jaringan. Periksa koneksi internet, lalu coba lagi.";
    }

    /**
     * Ambil pesan error asli dari badan JSON server (bentuk kompatibel
     * OpenAI: {"error":{"message":"..."}}). Dibatasi ±220 karakter agar
     * gelembung chat tidak dibanjiri teks teknis.
     */
    private static String pesanErrorServer(String badan) {
        if (badan == null || badan.isEmpty()) return "tanpa keterangan dari server";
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

    /** Jaring pengaman: token aplikasi tidak boleh muncul di pesan yang ditampilkan. */
    private static String saring(String teks) {
        if (teks == null) return "";
        if (APP_TOKEN != null && !APP_TOKEN.isEmpty()) teks = teks.replace(APP_TOKEN, "***");
        return teks;
    }
}
