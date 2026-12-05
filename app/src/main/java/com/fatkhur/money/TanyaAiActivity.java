package com.fatkhur.money;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Base64;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import android.content.SharedPreferences;

/**
 * Tanya AI Keuangan — memakai server AI lokal (bridge di 127.0.0.1:20129).
 *
 * Fitur:
 *  - Ringkasan data keuangan pengguna otomatis disuntik ke setiap pertanyaan.
 *  - Pilih model: manual (ketuk chip) atau otomatis (acak dari model yang bisa
 *    diakses). Bila model gagal, otomatis dicoba model lain (fallback).
 *  - Struk: gambar dikirim ke model (vision) dengan fallback ke model lain,
 *    lalu ke parser lokal bila semua gagal.
 */
public class TanyaAiActivity extends AppCompatActivity {

    public static final String EXTRA_BISNIS = "bisnis";

    private static final String BASE = "http://127.0.0.1:20129/v1";
    private static final String PREF = "tanya_ai";
    private static final int MAKS_COBA = 5;

    private static final String SISTEM = "Kamu asisten keuangan pribadi di aplikasi Harta Manager. "
        + "Jawab SINGKAT, praktis, dan dalam Bahasa Indonesia. Fokus pada saran keuangan: nabung, budget, "
        + "hutang, pengeluaran. Gunakan poin-poin bila membantu. Jangan menyebut nama aplikasi lain. "
        + "Jawab berdasarkan DATA KEUANGAN pengguna di bawah. Sebut angka konkret bila relevan, "
        + "jangan mengarang angka, dan bila data kurang sebutkan info apa yang dibutuhkan.";

    private static final String SISTEM_BISNIS = "Kamu asisten bisnis retail di aplikasi Harta Manager. "
        + "Jawab SINGKAT, praktis, dan dalam Bahasa Indonesia. Fokus pada stok, HPP FIFO, harga jual, "
        + "penjualan tunai/bon, piutang/utang, laba-rugi, modal/prive, dan arus kas usaha. "
        + "Gunakan poin-poin bila membantu. Jangan menyebut nama aplikasi lain. "
        + "Jawab berdasarkan DATA BISNIS di bawah. Sebut angka konkret bila relevan, jangan mengarang angka, "
        + "dan jangan mencampur angka pribadi dengan angka bisnis.";

    private ModelAdapter modelAdapter;
    private ChatAdapter chatAdapter;
    private String modelDipilih;
    private boolean manual; // true = pengguna memilih model sendiri
    private final List<String> modelsTersedia = new ArrayList<>();
    private final List<ChatAdapter.Pesan> riwayat = new ArrayList<>();
    private final ExecutorService eksekutor = Executors.newSingleThreadExecutor();
    private boolean bisnis;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_tanya_ai);
        bisnis = getIntent().getBooleanExtra(EXTRA_BISNIS, false);

        modelAdapter = new ModelAdapter();
        RecyclerView rvModel = findViewById(R.id.rv_model);
        rvModel.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        rvModel.setAdapter(modelAdapter);

        chatAdapter = new ChatAdapter();
        RecyclerView rvChat = findViewById(R.id.rv_chat);
        LinearLayoutManager lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(true);
        rvChat.setLayoutManager(lm);
        rvChat.setAdapter(chatAdapter);

        SharedPreferences p = getSharedPreferences(PREF, MODE_PRIVATE);
        modelDipilih = p.getString("model", null);
        manual = p.getBoolean("manual", false);

        findViewById(R.id.btn_refresh_model).setOnClickListener(v -> muatModel());
        findViewById(R.id.btn_kirim).setOnClickListener(v -> kirim());
        findViewById(R.id.btn_batal).setOnClickListener(v -> finish());

        if (!com.fatkhur.money.ai.MesinAi.berjalan()) {
            TextView st = findViewById(R.id.tv_status_model);
            st.setText("Menyiapkan AI…");
            com.fatkhur.money.ai.MesinAi.mulai(this, new com.fatkhur.money.ai.MesinAi.Status() {
                @Override
                public void onProgres(int persen, String pesan) {
                    if (!isFinishing()) st.setText(pesan);
                }

                @Override
                public void onSelesai(boolean sukses, String pesan) {
                    muatModel();
                }
            });
        }
        muatModel();

        chatAdapter.submit(new ArrayList<>());
        riwayat.add(new ChatAdapter.Pesan("ai", bisnis
            ? "Halo! 👋 Aku sudah membaca data bisnismu: kas, stok, penjualan, laba, piutang, dan utang. "
                + "Tanya soal harga jual, restock, atau strategi usaha."
            : "Halo! 👋 Aku sudah bisa membaca data keuanganmu. Tanya apa saja: cara nabung, atur budget, "
                + "lunasi hutang, atau kurangi pengeluaran."));
        chatAdapter.submit(riwayat);
    }

    private void muatModel() {
        TextView status = findViewById(R.id.tv_status_model);
        status.setText("Memuat daftar model…");
        eksekutor.execute(() -> {
            List<String> models = daftarModel();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (models.isEmpty()) {
                    status.setText("Tidak ada model. Ketuk ikon muat ulang untuk coba lagi.");
                    return;
                }
                modelsTersedia.clear();
                modelsTersedia.addAll(models);
                modelAdapter.submit(models);
                if (manual && modelDipilih != null && models.contains(modelDipilih)) {
                    modelAdapter.setTerpilih(modelDipilih);
                    status.setText("Model: " + modelDipilih + " (manual)");
                } else {
                    manual = false;
                    pilihModel(models.get(new java.util.Random().nextInt(models.size())), false);
                }
            });
        });
    }

    private void pilihModel(String model, boolean manualBaru) {
        manual = manualBaru;
        modelDipilih = model;
        modelAdapter.setTerpilih(model);
        getSharedPreferences(PREF, MODE_PRIVATE).edit()
            .putString("model", model).putBoolean("manual", manualBaru).apply();
        TextView status = findViewById(R.id.tv_status_model);
        status.setText("Model: " + model + (manualBaru ? " (manual)" : " (otomatis)"));
    }

    /** Urutan kandidat model: manual dulu (bila ada), sisanya diacak. */
    private List<String> urutanKandidat() {
        List<String> all = new ArrayList<>(modelsTersedia);
        if (all.isEmpty() && modelDipilih != null) all.add(modelDipilih);
        Collections.shuffle(all);
        if (manual && modelDipilih != null && all.remove(modelDipilih)) {
            all.add(0, modelDipilih);
        }
        if (all.size() > MAKS_COBA) all = new ArrayList<>(all.subList(0, MAKS_COBA));
        return all;
    }

    private void kirim() {
        EditText et = findViewById(R.id.et_pertanyaan);
        String tanya = et.getText().toString().trim();
        if (TextUtils.isEmpty(tanya)) return;
        if (modelsTersedia.isEmpty() && modelDipilih == null) {
            Toast.makeText(this, "Model belum siap", Toast.LENGTH_SHORT).show();
            return;
        }
        et.setText("");
        riwayat.add(new ChatAdapter.Pesan("user", tanya));
        riwayat.add(new ChatAdapter.Pesan("ai", "Sedang berpikir…"));
        chatAdapter.submit(riwayat);
        ((RecyclerView) findViewById(R.id.rv_chat)).scrollToPosition(riwayat.size() - 1);

        final List<ChatAdapter.Pesan> snapshot = new ArrayList<>(riwayat);
        eksekutor.execute(() -> {
            JSONArray pesan = susunPesan(snapshot);
            String dipakai = null;
            String jawab = null;
            for (String m : urutanKandidat()) {
                String j = chat(m, pesan);
                if (j != null && !j.isEmpty()) {
                    dipakai = m;
                    jawab = j;
                    break;
                }
            }
            final String fDipakai = dipakai;
            final String fJawab = jawab;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!riwayat.isEmpty()) riwayat.remove(riwayat.size() - 1);
                if (fJawab == null) {
                    riwayat.add(new ChatAdapter.Pesan("ai",
                        "Gagal menjawab. Coba lagi, atau ketuk ikon muat ulang untuk memuat ulang model."));
                } else {
                    riwayat.add(new ChatAdapter.Pesan("ai", fJawab));
                    if (fDipakai != null) {
                        modelAdapter.setTerpilih(fDipakai);
                        if (!manual) modelDipilih = fDipakai;
                        TextView st = findViewById(R.id.tv_status_model);
                        st.setText("Dijawab: " + fDipakai + (manual ? " (manual)" : " (otomatis)"));
                    }
                }
                chatAdapter.submit(riwayat);
                ((RecyclerView) findViewById(R.id.rv_chat)).scrollToPosition(riwayat.size() - 1);
            });
        });
    }

    private JSONArray susunPesan(List<ChatAdapter.Pesan> snapshot) {
        JSONArray pesan = new JSONArray();
        try {
            JSONObject sys = new JSONObject();
            sys.put("role", "system");
            String sistem = bisnis ? SISTEM_BISNIS : SISTEM;
            String konteks = bisnis
                ? com.fatkhur.money.bisnis.KonteksBisnis.buat(this)
                : KonteksKeuangan.buat(this);
            sys.put("content", sistem + "\n\n" + konteks);
            pesan.put(sys);
            int mulai = Math.max(0, snapshot.size() - 12);
            for (int i = mulai; i < snapshot.size(); i++) {
                ChatAdapter.Pesan p = snapshot.get(i);
                if ("ai".equals(p.dari) && p.teks.startsWith("Sedang berpikir")) continue; // placeholder
                JSONObject o = new JSONObject();
                o.put("role", "ai".equals(p.dari) ? "assistant" : "user");
                o.put("content", p.teks);
                pesan.put(o);
            }
        } catch (Exception ignored) { }
        return pesan;
    }

    private String chat(String model, JSONArray pesan) {
        try {
            JSONObject body = new JSONObject();
            body.put("model", model);
            body.put("messages", pesan);
            body.put("max_tokens", 800);
            String hasil = post(BASE + "/chat/completions", body.toString(), 120000);
            if (hasil == null) return null;
            JSONObject res = new JSONObject(hasil);
            String content = res.getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").optString("content", "");
            return content == null || content.trim().isEmpty() ? null : content.trim();
        } catch (Exception e) {
            return null;
        }
    }

    // ===== OCR struk via AI vision (static) =====

    /** Ambil daftar model dari bridge lokal. Kosong bila gagal. */
    public static List<String> daftarModel() {
        List<String> out = new ArrayList<>();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(BASE + "/models").openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
            JSONArray arr = new JSONObject(sb.toString()).getJSONArray("data");
            for (int i = 0; i < arr.length(); i++) out.add(arr.getJSONObject(i).getString("id"));
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.disconnect();
        }
        return out;
    }

    /**
     * Kirim gambar struk + teks OCR ke model (vision) dengan fallback ke beberapa
     * model; balikan JSON array [{nama, harga}]. null bila semua model gagal.
     */
    public static void strukturkanStruk(Bitmap bmp, List<String> baris, interfaceHasil callback) {
        eksekutorStatis.execute(() -> {
            String dataUrl = keDataUrl(bmp);
            List<String> kandidat = daftarModel();
            Collections.shuffle(kandidat);
            if (kandidat.size() > MAKS_COBA) kandidat = new ArrayList<>(kandidat.subList(0, MAKS_COBA));
            for (String m : kandidat) {
                List<ParserStrukHasil> out = strukturSatu(m, dataUrl, baris);
                if (out != null) {
                    final List<ParserStrukHasil> f = out;
                    UI_ST.post(() -> callback.onHasil(f));
                    return;
                }
            }
            UI_ST.post(() -> callback.onHasil(null));
        });
    }

    private static List<ParserStrukHasil> strukturSatu(String model, String dataUrl, List<String> baris) {
        try {
            JSONObject body = new JSONObject();
            body.put("model", model);
            JSONArray pesan = new JSONArray();
            JSONObject sys = new JSONObject();
            sys.put("role", "system");
            sys.put("content", "Kamu parser struk belanja dari gambar. Baca struk pada gambar dan "
                + "identifikasi ITEM yang dibeli beserta harganya. Abaikan: header toko, tanggal, jam, "
                + "nomor telepon, total, kembalian, tunai, metode bayar, pajak, poin. "
                + "Harga item adalah angka terakhir pada barisnya. "
                + "Jawab HANYA JSON array tanpa teks lain: [{\"nama\":\"...\",\"harga\":12345}]");
            pesan.put(sys);

            JSONObject usr = new JSONObject();
            usr.put("role", "user");
            if (dataUrl != null) {
                JSONArray content = new JSONArray();
                JSONObject teks = new JSONObject();
                teks.put("type", "text");
                teks.put("text", "Ini gambar struk. Teks OCR mentah sebagai bantuan:\n" + new JSONArray(baris).toString());
                content.put(teks);
                JSONObject img = new JSONObject();
                img.put("type", "image_url");
                JSONObject url = new JSONObject();
                url.put("url", dataUrl);
                img.put("image_url", url);
                content.put(img);
                usr.put("content", content);
            } else {
                usr.put("content", new JSONArray(baris).toString());
            }
            pesan.put(usr);
            body.put("messages", pesan);
            body.put("max_tokens", 1500);

            String hasil = post(BASE + "/chat/completions", body.toString(), 120000);
            if (hasil == null) return null;
            String isi = new JSONObject(hasil).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").optString("content", "");
            isi = isi.replace("```json", "").replace("```", "").trim();
            int a = isi.indexOf('[');
            int b = isi.lastIndexOf(']');
            if (a < 0 || b <= a) return null;
            JSONArray arr = new JSONArray(isi.substring(a, b + 1));
            List<ParserStrukHasil> out = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String nama = o.optString("nama", "").trim();
                long harga = o.optLong("harga", 0);
                if (harga > 0 && nama.length() >= 2) out.add(new ParserStrukHasil(nama, harga));
            }
            return out.isEmpty() ? null : out;
        } catch (Exception e) {
            return null;
        }
    }

    private static String keDataUrl(Bitmap bmp) {
        if (bmp == null) return null;
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.JPEG, 80, bos);
            return "data:image/jpeg;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        }
    }

    /** POST JSON ke bridge lokal; balikan isi respons, atau null bila HTTP >= 400. */
    private static String post(String url, String body, int bacaTimeoutMs) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/json");
            c.setConnectTimeout(10000);
            c.setReadTimeout(bacaTimeoutMs);
            c.setDoOutput(true);
            try (OutputStream os = c.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(
                code >= 400 ? c.getErrorStream() : c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
            return code >= 400 ? null : sb.toString();
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    public static class ParserStrukHasil {
        public final String nama;
        public final long harga;

        public ParserStrukHasil(String nama, long harga) {
            this.nama = nama;
            this.harga = harga;
        }
    }

    public interface interfaceHasil {
        void onHasil(List<ParserStrukHasil> hasil);
    }

    private static final ExecutorService eksekutorStatis = Executors.newSingleThreadExecutor();
    private static final android.os.Handler UI_ST = new android.os.Handler(android.os.Looper.getMainLooper());

    // ===== Adapter model =====

    private class ModelAdapter extends RecyclerView.Adapter<ModelAdapter.Holder> {
        private final List<String> data = new ArrayList<>();
        private String terpilih;

        void submit(List<String> l) {
            data.clear();
            data.addAll(l);
            notifyDataSetChanged();
        }

        void setTerpilih(String m) {
            terpilih = m;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_chip, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int pos) {
            String m = data.get(pos);
            h.chip.setText(m);
            boolean on = m.equals(terpilih);
            h.chip.setBackgroundResource(on ? R.color.primary : R.drawable.bg_chip);
            h.chip.setOnClickListener(v -> pilihModel(m, true));
        }

        @Override
        public int getItemCount() {
            return data.size();
        }

        class Holder extends RecyclerView.ViewHolder {
            TextView chip;

            Holder(View v) {
                super(v);
                chip = v.findViewById(R.id.tv_chip);
            }
        }
    }

    // ===== Adapter chat =====

    static class ChatAdapter extends RecyclerView.Adapter<ChatAdapter.Holder> {

        static class Pesan {
            final String dari; // "user" / "ai"
            final String teks;

            Pesan(String dari, String teks) {
                this.dari = dari;
                this.teks = teks;
            }
        }

        private final List<Pesan> data = new ArrayList<>();

        void submit(List<Pesan> l) {
            data.clear();
            data.addAll(l);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            int layout = viewType == 0 ? R.layout.item_chat_user : R.layout.item_chat_ai;
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(layout, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int pos) {
            ChatAdapter.Pesan p = data.get(pos);
            if ("ai".equals(p.dari)) {
                h.teks.setText(Markdown.rapi(p.teks));
            } else {
                h.teks.setText(p.teks);
            }
        }

        @Override
        public int getItemViewType(int position) {
            return "user".equals(data.get(position).dari) ? 0 : 1;
        }

        @Override
        public int getItemCount() {
            return data.size();
        }

        static class Holder extends RecyclerView.ViewHolder {
            TextView teks;

            Holder(View v) {
                super(v);
                teks = v.findViewById(R.id.tv_chat);
            }
        }
    }
}
