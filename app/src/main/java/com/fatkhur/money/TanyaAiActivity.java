package com.fatkhur.money;

import android.os.Bundle;
import android.text.TextUtils;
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
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import android.content.SharedPreferences;

/**
 * Tanya AI Keuangan — memakai server AI lokal (bridge di 127.0.0.1:20129).
 * Pengguna hanya melihat pilihan model + tombol refresh; server berjalan otomatis.
 */
public class TanyaAiActivity extends AppCompatActivity {

    private static final String BASE = "http://127.0.0.1:20129/v1";
    private static final String PREF = "tanya_ai";

    private static final String SISTEM = "Kamu asisten keuangan pribadi dalam aplikasi Fatkhur Money. "
        + "Jawab SINGKAT, praktis, dan dalam Bahasa Indonesia. Fokus pada saran keuangan: nabung, budget, hutang, pengeluaran. "
        + "Gunakan poin-poin bila membantu. Jangan menyebut nama aplikasi lain.";

    private ModelAdapter modelAdapter;
    private ChatAdapter chatAdapter;
    private String modelDipilih;
    private final List<ChatAdapter.Pesan> riwayat = new ArrayList<>();
    private final ExecutorService eksekutor = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_tanya_ai);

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

        findViewById(R.id.btn_refresh_model).setOnClickListener(v -> muatModel());
        findViewById(R.id.btn_kirim).setOnClickListener(v -> kirim());
        findViewById(R.id.btn_batal).setOnClickListener(v -> finish());

        // Mesin AI sudah disiapkan saat app dibuka. Pastikan saja.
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
        riwayat.add(new ChatAdapter.Pesan("ai",
            "Halo! 👋 Tanya apa saja soal keuangmu: cara nabung, atur budget, lunasi hutang, atau kurangi pengeluaran."));
        chatAdapter.submit(riwayat);
    }

    private void muatModel() {
        TextView status = findViewById(R.id.tv_status_model);
        status.setText("Memuat daftar model…");
        eksekutor.execute(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(BASE + "/models").openConnection();
                c.setConnectTimeout(5000);
                c.setReadTimeout(5000);
                List<String> models = new ArrayList<>();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                    JSONArray arr = new JSONObject(sb.toString()).getJSONArray("data");
                    for (int i = 0; i < arr.length(); i++) models.add(arr.getJSONObject(i).getString("id"));
                } finally {
                    c.disconnect();
                }
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (models.isEmpty()) {
                        status.setText("Tidak ada model. Tekan ↻ untuk coba lagi.");
                        return;
                    }
                    modelAdapter.submit(models);
                    if (modelDipilih == null || !models.contains(modelDipilih)) {
                        pilihModel(models.get(0));
                    } else {
                        modelAdapter.setTerpilih(modelDipilih);
                        status.setText("Model: " + modelDipilih);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    status.setText("Server AI belum siap. Tekan ↻ untuk coba lagi.");
                });
            }
        });
    }

    private void pilihModel(String model) {
        modelDipilih = model;
        modelAdapter.setTerpilih(model);
        getSharedPreferences(PREF, MODE_PRIVATE).edit().putString("model", model).apply();
        TextView status = findViewById(R.id.tv_status_model);
        status.setText("Model: " + model);
    }

    private void kirim() {
        EditText et = findViewById(R.id.et_pertanyaan);
        String tanya = et.getText().toString().trim();
        if (TextUtils.isEmpty(tanya)) return;
        if (modelDipilih == null) {
            Toast.makeText(this, "Pilih model dulu", Toast.LENGTH_SHORT).show();
            return;
        }
        et.setText("");
        riwayat.add(new ChatAdapter.Pesan("user", tanya));
        riwayat.add(new ChatAdapter.Pesan("ai", "⏳ sedang berpikir…"));
        chatAdapter.submit(riwayat);
        ((RecyclerView) findViewById(R.id.rv_chat)).scrollToPosition(riwayat.size() - 1);

        final String model = modelDipilih;
        eksekutor.execute(() -> {
            String jawab = tanyaAi(model, tanya);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                // ganti "sedang berpikir…" dengan jawaban
                if (!riwayat.isEmpty()) riwayat.remove(riwayat.size() - 1);
                riwayat.add(new ChatAdapter.Pesan("ai",
                    jawab == null ? "⚠️ Gagal menjawab. Cek koneksi lalu coba lagi." : jawab));
                chatAdapter.submit(riwayat);
                ((RecyclerView) findViewById(R.id.rv_chat)).scrollToPosition(riwayat.size() - 1);
            });
        });
    }

    private String tanyaAi(String model, String tanya) {
        try {
            JSONObject body = new JSONObject();
            body.put("model", model);
            JSONArray pesan = new JSONArray();
            JSONObject sys = new JSONObject();
            sys.put("role", "system");
            sys.put("content", SISTEM);
            pesan.put(sys);
            // kirim maksimal 10 pesan terakhir agar hemat
            int mulai = Math.max(0, riwayat.size() - 11);
            for (int i = mulai; i < riwayat.size() - 1; i++) { // buang "sedang berpikir…"
                ChatAdapter.Pesan p = riwayat.get(i);
                JSONObject o = new JSONObject();
                o.put("role", "ai".equals(p.dari) ? "assistant" : "user");
                o.put("content", p.teks);
                pesan.put(o);
            }
            JSONObject terakhir = new JSONObject();
            terakhir.put("role", "user");
            terakhir.put("content", tanya);
            pesan.put(terakhir);
            body.put("messages", pesan);
            body.put("max_tokens", 800);

            HttpURLConnection c = (HttpURLConnection) new URL(BASE + "/chat/completions").openConnection();
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/json");
            c.setConnectTimeout(10000);
            c.setReadTimeout(120000);
            c.setDoOutput(true);
            try (java.io.OutputStream os = c.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(
                code >= 400 ? c.getErrorStream() : c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            } finally {
                c.disconnect();
            }
            if (code >= 400) return null;
            JSONObject res = new JSONObject(sb.toString());
            return res.getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content").trim();
        } catch (Exception e) {
            return null;
        }
    }

    // ===== OCR struk via AI (static helper) =====

    /**
     * Kirim baris OCR mentah ke AI lokal; balikan JSON array [{nama, harga}].
     * Mengembalikan null bila gagal (pemanggil fallback ke parser lokal).
     */
    public static void strukturkanStruk(java.util.List<String> baris, interfaceHasil callback) {
        eksekutorStatis.execute(() -> {
            try {
                JSONArray arr = new JSONArray();
                for (String b : baris) arr.put(b);
                JSONObject body = new JSONObject();
                body.put("model", "deepseek-v4.1-flash-free");
                JSONArray pesan = new JSONArray();
                JSONObject sys = new JSONObject();
                sys.put("role", "system");
                sys.put("content", "Kamu parser struk belanja. Input: baris teks OCR struk. "
                    + "Tugas: identifikasi ITEM yang dibeli dengan harganya. Abaikan: header toko, tanggal, jam, "
                    + "nomor telepon, total, kembalian, tunai, metode bayar, pajak, poin. "
                    + "Harga item adalah angka TERAKHIR di baris item. "
                    + "Jawab HANYA JSON array tanpa teks lain: [{\"nama\":\"...\",\"harga\":12345}]");
                pesan.put(sys);
                JSONObject usr = new JSONObject();
                usr.put("role", "user");
                usr.put("content", arr.toString());
                pesan.put(usr);
                body.put("messages", pesan);
                body.put("max_tokens", 1500);

                HttpURLConnection c = (HttpURLConnection)
                    new URL("http://127.0.0.1:20129/v1/chat/completions").openConnection();
                c.setRequestMethod("POST");
                c.setRequestProperty("Content-Type", "application/json");
                c.setConnectTimeout(10000);
                c.setReadTimeout(120000);
                c.setDoOutput(true);
                try (java.io.OutputStream os = c.getOutputStream()) {
                    os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(
                    c.getResponseCode() >= 400 ? c.getErrorStream() : c.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                }
                c.disconnect();
                if (c.getResponseCode() >= 400) {
                    UI_ST.post(() -> callback.onHasil(null));
                    return;
                }
                String isi = new JSONObject(sb.toString()).getJSONArray("choices")
                    .getJSONObject(0).getJSONObject("message").getString("content");
                // buang pembungkus ```json ... ``` bila ada
                isi = isi.replace("```json", "").replace("```", "").trim();
                JSONArray hasil = new JSONArray(isi);
                List<ParserStrukHasil> out = new ArrayList<>();
                for (int i = 0; i < hasil.length(); i++) {
                    JSONObject o = hasil.getJSONObject(i);
                    out.add(new ParserStrukHasil(o.optString("nama", ""), o.optLong("harga", 0)));
                }
                List<ParserStrukHasil> finalOut = out;
                UI_ST.post(() -> callback.onHasil(finalOut));
            } catch (Exception e) {
                UI_ST.post(() -> callback.onHasil(null));
            }
        });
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
            h.chip.setOnClickListener(v -> pilihModel(m));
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
            h.teks.setText(data.get(pos).teks);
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
