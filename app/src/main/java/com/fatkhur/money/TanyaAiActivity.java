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

import android.content.Intent;
import android.content.SharedPreferences;

import com.fatkhur.money.ai.MesinAiLangsung;
import com.fatkhur.money.asisten.AksiAi;
import com.fatkhur.money.asisten.BriefingHarian;
import com.fatkhur.money.asisten.ParserCepat;
import com.fatkhur.money.asisten.SimulasiCicilan;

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
        findViewById(R.id.chip_briefing).setOnClickListener(v -> tampilkanBriefing());
        findViewById(R.id.chip_simulasi).setOnClickListener(v -> tampilkanSimulasi());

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

        segarkanLabelKuota();

        chatAdapter.submit(new ArrayList<>());
        riwayat.add(new ChatAdapter.Pesan("ai", bisnis
            ? "Halo! 👋 Aku sudah membaca data bisnismu: kas, stok, penjualan, laba, piutang, dan utang. "
                + "Tanya soal harga jual, restock, atau strategi usaha."
            : "Halo! 👋 Aku sudah bisa membaca data keuanganmu. Tanya apa saja: cara nabung, atur budget, "
                + "lunasi hutang, atau kurangi pengeluaran."));
        chatAdapter.submit(riwayat);
    }

    @Override
    protected void onResume() {
        super.onResume();
        segarkanLabelKuota();
    }

    /**
     * Label kecil sisa kuota AI langsung di header. Hanya tampil bila ada
     * kunci BYOK terisi — tanpa kunci, jalur langsung tidak relevan.
     */
    private void segarkanLabelKuota() {
        TextView tv = findViewById(R.id.tv_kuota_langsung);
        if (tv == null) return;
        if (MesinAiLangsung.adaKunci(this)) {
            tv.setVisibility(View.VISIBLE);
            tv.setText("Sisa AI langsung hari ini: " + MesinAiLangsung.sisaKuota(this));
        } else {
            tv.setVisibility(View.GONE);
        }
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

    /** Chip Briefing: hitung lokal deterministik, tanpa memanggil model. */
    private void tampilkanBriefing() {
        eksekutor.execute(() -> {
            final String teks = BriefingHarian.teks(this);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                riwayat.add(new ChatAdapter.Pesan("ai", teks.isEmpty()
                    ? "Briefing hari ini kosong — tidak ada tagihan dekat jatuh tempo, stok aman, dan anggaran terkendali. 👍"
                    : teks));
                segarkanChat();
            });
        });
    }

    /** Chip Simulasi Cicilan: hitungan lokal deterministik, tanpa memanggil model. */
    private void tampilkanSimulasi() {
        eksekutor.execute(() -> {
            final String teks = SimulasiCicilan.teks(this);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                riwayat.add(new ChatAdapter.Pesan("ai", teks.isEmpty()
                    ? "Belum ada cicilan aktif yang bisa disimulasikan. Tambahkan dulu lewat menu Tagihan Rutin / Cicilan ya."
                    : teks));
                segarkanChat();
            });
        });
    }

    private void segarkanChat() {
        chatAdapter.submit(riwayat);
        ((RecyclerView) findViewById(R.id.rv_chat)).scrollToPosition(riwayat.size() - 1);
    }

    /** Tambahkan kartu-kartu konfirmasi aksi ke riwayat. */
    private void tambahKartuAksi(List<AksiAi.Usulan> daftar) {
        rapikanUsulan(daftar);
        for (AksiAi.Usulan u : daftar) {
            riwayat.add(new ChatAdapter.Pesan(u));
        }
        segarkanChat();
    }

    /**
     * Rapikan label usulan sebelum jadi kartu: kategori dipangkas ke inti
     * 1–2 kata dan diselaraskan ke nama kategori resmi; catatan dipangkas
     * ke frasa pendek. Lihat {@link AksiAi#rapikan}.
     */
    private void rapikanUsulan(List<AksiAi.Usulan> daftar) {
        DbHelper db = DbHelper.get(this);
        List<String> masuk = new ArrayList<>();
        for (Kategori k : db.kategoriByJenis(DbHelper.JENIS_MASUK)) masuk.add(k.nama);
        List<String> keluar = new ArrayList<>();
        for (Kategori k : db.kategoriByJenis(DbHelper.JENIS_KELUAR)) keluar.add(k.nama);
        for (AksiAi.Usulan u : daftar) AksiAi.rapikan(u, masuk, keluar);
    }

    private void kirim() {
        EditText et = findViewById(R.id.et_pertanyaan);
        String tanya = et.getText().toString().trim();
        if (TextUtils.isEmpty(tanya)) return;

        // Jalur cepat lokal: pola "nama nominal, nama nominal" langsung jadi
        // draf kartu konfirmasi — tanpa menunggu AI, tetap lewat konfirmasi.
        if (!ParserCepat.tampakSepertiPertanyaan(tanya)) {
            List<AksiAi.Usulan> cepat = ParserCepat.parse(tanya);
            if (!cepat.isEmpty()) {
                et.setText("");
                riwayat.add(new ChatAdapter.Pesan("user", tanya));
                riwayat.add(new ChatAdapter.Pesan("ai",
                    "Siap! Kubuatkan draf catatannya. Periksa nominalnya, lalu ketuk Simpan pada tiap kartu ya."));
                tambahKartuAksi(cepat);
                return;
            }
        }

        // Jalur langsung (kunci sendiri) bisa menjawab walau daftar model
        // bridge belum termuat — jangan blokir pengiriman hanya karena itu.
        boolean langsungSiap = MesinAiLangsung.adaKunci(this)
            && MesinAiLangsung.sisaKuota(this) > 0;
        if (!langsungSiap && modelsTersedia.isEmpty() && modelDipilih == null) {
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
            String galatTerakhir = null;
            boolean dariLangsung = false;

            // Kuota jalur langsung habis → beri tahu sekali sehari di chat,
            // lalu lanjut ke jalur bridge seperti biasa.
            boolean beriTahuKuota = false;
            if (MesinAiLangsung.adaKunci(this) && MesinAiLangsung.sisaKuota(this) <= 0
                    && MesinAiLangsung.perluBeriTahuHabis(this)) {
                MesinAiLangsung.tandaiBeriTahuHabis(this);
                beriTahuKuota = true;
            }

            // 1) Jalur langsung BYOK: Gemini → Groq (di dalam MesinAiLangsung).
            //    Responsnya melewati pemrosesan yang sama persis dengan jalur
            //    bridge di bawah (AksiAi.parse dsb. di thread UI).
            if (MesinAiLangsung.adaKunci(this) && MesinAiLangsung.sisaKuota(this) > 0) {
                MesinAiLangsung.Hasil hl = MesinAiLangsung.tanya(this, pesan);
                if (hl.jawab != null && !hl.jawab.isEmpty()) {
                    jawab = hl.jawab;
                    dipakai = hl.penyedia + " (" + hl.model + ")";
                    dariLangsung = true;
                    // Hanya jawaban berhasil yang mengurangi kuota.
                    MesinAiLangsung.catatBerhasil(this);
                } else {
                    galatTerakhir = hl.galat;
                }
            }

            // 2) Jalur bridge OpenCode lama, tidak berubah.
            if (jawab == null) {
                for (String m : urutanKandidat()) {
                    String j = chat(m, pesan);
                    if (j != null && !j.isEmpty()) {
                        dipakai = m;
                        jawab = j;
                        break;
                    }
                }
            }
            final String fDipakai = dipakai;
            final String fJawab = jawab;
            final String fGalat = galatTerakhir;
            final boolean fDariLangsung = dariLangsung;
            final boolean fBeriTahuKuota = beriTahuKuota;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!riwayat.isEmpty()) riwayat.remove(riwayat.size() - 1);
                if (fBeriTahuKuota) {
                    riwayat.add(new ChatAdapter.Pesan("ai",
                        "Kuota AI langsung hari ini sudah habis (maks "
                            + MesinAiLangsung.KUOTA_HARIAN + "). Sementara memakai jalur AI bawaan aplikasi ya."));
                }
                if (fJawab == null) {
                    // Cadangan lokal: pola "nama nominal" tetap bisa jadi draf
                    // kartu konfirmasi walau AI tidak bisa dihubungi.
                    List<AksiAi.Usulan> cadangan = ParserCepat.tampakSepertiPertanyaan(tanya)
                        ? new ArrayList<>() : ParserCepat.parse(tanya);
                    if (!cadangan.isEmpty()) {
                        riwayat.add(new ChatAdapter.Pesan("ai",
                            "AI sedang tidak bisa dihubungi, tapi kubuatkan draf dari pola teksmu. Periksa lalu ketuk Simpan ya."));
                        tambahKartuAksi(cadangan);
                    } else if (fGalat != null) {
                        // Jalur langsung sempat dicoba dan penyedia memberi
                        // sebab yang jelas — tampilkan itu, bukan pesan umum.
                        riwayat.add(new ChatAdapter.Pesan("ai",
                            "Gagal menjawab. " + fGalat
                                + " Jalur AI bawaan juga belum berhasil — coba lagi nanti, "
                                + "atau ketuk ikon muat ulang untuk memuat ulang model."));
                        segarkanChat();
                    } else {
                        riwayat.add(new ChatAdapter.Pesan("ai",
                            "Gagal menjawab. Coba lagi, atau ketuk ikon muat ulang untuk memuat ulang model."));
                        segarkanChat();
                    }
                } else {
                    // Pisahkan blok aksi terstruktur dari teks jawaban. Parsing
                    // gagal → jawaban tampil utuh sebagai teks biasa.
                    AksiAi.HasilParse hp = AksiAi.parse(fJawab);
                    String teksTampil = hp.teksBersih;
                    if (!hp.aksi.isEmpty() && teksTampil.isEmpty()) {
                        teksTampil = "Siap — ini usulannya. Periksa rinciannya, lalu ketuk Simpan bila sudah benar.";
                    }
                    riwayat.add(new ChatAdapter.Pesan("ai", teksTampil));
                    if (fDipakai != null) {
                        TextView st = findViewById(R.id.tv_status_model);
                        if (fDariLangsung) {
                            // Jawaban jalur langsung: chip model bridge tidak
                            // ikut berubah; header cukup menyebut penyedianya.
                            st.setText("Dijawab: " + fDipakai);
                            segarkanLabelKuota();
                        } else {
                            modelAdapter.setTerpilih(fDipakai);
                            if (!manual) modelDipilih = fDipakai;
                            st.setText("Dijawab: " + fDipakai + (manual ? " (manual)" : " (otomatis)"));
                        }
                    }
                    if (!hp.aksi.isEmpty()) {
                        rapikanUsulan(hp.aksi);
                        for (AksiAi.Usulan u : hp.aksi) {
                            riwayat.add(new ChatAdapter.Pesan(u));
                        }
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
            sys.put("content", sistem + AksiAi.instruksiPrompt(bisnis) + "\n\n" + konteks);
            pesan.put(sys);
            int mulai = Math.max(0, snapshot.size() - 12);
            for (int i = mulai; i < snapshot.size(); i++) {
                ChatAdapter.Pesan p = snapshot.get(i);
                if (p.usulan != null) {
                    // Wakili kartu aksi sebagai catatan asisten agar konteks nyambung.
                    JSONObject o = new JSONObject();
                    o.put("role", "assistant");
                    o.put("content", "[Usulan aksi: " + p.usulan.judul() + " — " + p.usulan.ringkasan().replace('\n', ';')
                        + (p.usulan.selesai ? " — status: " + p.usulan.statusTeks : " — menunggu konfirmasi pengguna") + "]");
                    pesan.put(o);
                    continue;
                }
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

    /**
     * Varian untuk CATATAN TULISAN TANGAN (mis. daftar belanja): item boleh
     * tanpa harga (harga 0) karena daftar tangan sering hanya berisi nama
     * barang/jumlah. Hasilnya tetap ditinjau pengguna di layar OCR sebelum
     * disimpan — tidak ada yang tersimpan otomatis.
     */
    public static void strukturkanCatatan(Bitmap bmp, List<String> baris, interfaceHasil callback) {
        eksekutorStatis.execute(() -> {
            String dataUrl = keDataUrl(bmp);
            List<String> kandidat = daftarModel();
            Collections.shuffle(kandidat);
            if (kandidat.size() > MAKS_COBA) kandidat = new ArrayList<>(kandidat.subList(0, MAKS_COBA));
            for (String m : kandidat) {
                List<ParserStrukHasil> out = strukturCatatanSatu(m, dataUrl, baris);
                if (out != null) {
                    final List<ParserStrukHasil> f = out;
                    UI_ST.post(() -> callback.onHasil(f));
                    return;
                }
            }
            UI_ST.post(() -> callback.onHasil(null));
        });
    }

    private static List<ParserStrukHasil> strukturCatatanSatu(String model, String dataUrl, List<String> baris) {
        try {
            JSONObject body = new JSONObject();
            body.put("model", model);
            JSONArray pesan = new JSONArray();
            JSONObject sys = new JSONObject();
            sys.put("role", "system");
            sys.put("content", "Kamu membaca foto CATATAN BELANJA TULISAN TANGAN. Identifikasi tiap "
                + "barang yang ditulis beserta harganya BILA tertulis (harga boleh 0 bila tidak ada). "
                + "Abaikan coretan dan tulisan yang bukan nama barang. "
                + "Jawab HANYA JSON array tanpa teks lain: [{\"nama\":\"...\",\"harga\":0}]");
            pesan.put(sys);

            JSONObject usr = new JSONObject();
            usr.put("role", "user");
            if (dataUrl != null) {
                JSONArray content = new JSONArray();
                JSONObject teks = new JSONObject();
                teks.put("type", "text");
                teks.put("text", "Ini foto catatan tulisan tangan. Teks OCR mentah sebagai bantuan:\n"
                    + new JSONArray(baris).toString());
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
                long harga = Math.max(0, o.optLong("harga", 0));
                if (nama.length() >= 2) out.add(new ParserStrukHasil(nama, harga));
            }
            return out.isEmpty() ? null : out;
        } catch (Exception e) {
            return null;
        }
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
            h.chip.setText(labelModel(m));
            boolean on = m.equals(terpilih);
            // Chip terpilih memakai drawable gradasi membulat — JANGAN pakai
            // R.color sebagai background (sudut membulatnya hilang).
            h.chip.setBackgroundResource(on ? R.drawable.bg_chip_aktif : R.drawable.bg_chip);
            h.chip.setTextColor(on ? android.graphics.Color.WHITE
                : h.chip.getContext().getColor(R.color.on_surface));
            h.chip.setOnClickListener(v -> pilihModel(m, true));
        }

        /** Label chip dipersingkat agar tidak terpotong menggantung di tepi layar. */
        private static String labelModel(String m) {
            String s = m == null ? "" : m;
            if (s.toLowerCase(java.util.Locale.ROOT).endsWith("-free")) {
                s = s.substring(0, s.length() - "-free".length());
            }
            if (s.length() > 22) s = s.substring(0, 21) + "…";
            return s;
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
            final AksiAi.Usulan usulan; // non-null → kartu konfirmasi aksi

            Pesan(String dari, String teks) {
                this.dari = dari;
                this.teks = teks;
                this.usulan = null;
            }

            Pesan(AksiAi.Usulan usulan) {
                this.dari = "aksi";
                this.teks = "";
                this.usulan = usulan;
            }
        }

        private final List<Pesan> data = new ArrayList<>();
        private final java.util.concurrent.ExecutorService eksekutorAksi =
            java.util.concurrent.Executors.newSingleThreadExecutor();

        void submit(List<Pesan> l) {
            data.clear();
            data.addAll(l);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            int layout = viewType == 0 ? R.layout.item_chat_user
                : viewType == 2 ? R.layout.item_chat_aksi
                : R.layout.item_chat_ai;
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(layout, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int pos) {
            ChatAdapter.Pesan p = data.get(pos);
            if (p.usulan != null) {
                ikatKartuAksi(h, p.usulan);
                return;
            }
            if ("ai".equals(p.dari)) {
                h.teks.setText(Markdown.rapi(p.teks));
                if (h.bagikan != null) {
                    h.bagikan.setOnClickListener(v -> {
                        Intent kirim = new Intent(Intent.ACTION_SEND);
                        kirim.setType("text/plain");
                        kirim.putExtra(Intent.EXTRA_TEXT, p.teks);
                        v.getContext().startActivity(Intent.createChooser(kirim, "Bagikan"));
                    });
                }
            } else {
                h.teks.setText(p.teks);
            }
        }

        /** Ikon vektor per tipe aksi untuk kepala kartu. */
        private static int ikonAksi(AksiAi.Usulan u) {
            switch (u.tipe) {
                case "transaksi":
                    return "masuk".equals(u.jenis) ? R.drawable.ic_aksi_masuk : R.drawable.ic_aksi_keluar;
                case "transfer": return R.drawable.ic_aksi_transfer;
                case "tagihan":  return R.drawable.ic_kat_tagihan;
                case "budget":   return R.drawable.ic_budget;
                case "stok":     return R.drawable.ic_biz_restock;
                case "bayar":    return R.drawable.ic_hutang;
                default:         return R.drawable.ic_kat_umum;
            }
        }

        /** Menu pemilih kategori resmi untuk chip pada kartu (transaksi & budget). */
        private void pilihKategoriKartu(Holder h, AksiAi.Usulan u) {
            if (u.selesai) return;
            android.content.Context ctx = h.aksiKategori.getContext();
            int jenis = (u.tipe.equals("transaksi") && "masuk".equals(u.jenis))
                ? DbHelper.JENIS_MASUK : DbHelper.JENIS_KELUAR;
            List<Kategori> daftar = DbHelper.get(ctx).kategoriByJenis(jenis);
            if (daftar.isEmpty()) return;
            android.widget.PopupMenu menu = new android.widget.PopupMenu(ctx, h.aksiKategori);
            for (Kategori k : daftar) menu.getMenu().add(k.nama);
            menu.setOnMenuItemClickListener(item -> {
                u.kategori = String.valueOf(item.getTitle());
                h.aksiKategori.setText(u.kategori + "  ▾");
                return true;
            });
            menu.show();
        }

        /** Ikat satu kartu konfirmasi aksi. Eksekusi HANYA dari tombol Simpan di sini. */
        private void ikatKartuAksi(Holder h, AksiAi.Usulan u) {
            h.aksiIkon.setImageResource(ikonAksi(u));
            h.aksiIkon.setColorFilter(h.itemView.getContext().getColor(R.color.primary));
            h.aksiJudul.setText(u.judul());

            boolean adaNominal = u.tipe.equals("transaksi") || u.tipe.equals("transfer")
                || u.tipe.equals("bayar") || u.tipe.equals("budget") || u.tipe.equals("stok");
            h.aksiBlokNominal.setVisibility(adaNominal ? View.VISIBLE : View.GONE);
            if (adaNominal) {
                h.aksiLabelNominal.setText(u.tipe.equals("stok") ? "HARGA SATUAN (RP)"
                    : u.tipe.equals("budget") ? "ANGGARAN BARU (RP)" : "NOMINAL (RP)");
                h.aksiNominal.setText(String.valueOf(u.tipe.equals("stok") ? u.hargaSatuan : u.nominal));
            }

            boolean adaKategori = u.tipe.equals("transaksi") || u.tipe.equals("budget");
            h.aksiBarisKategori.setVisibility(adaKategori ? View.VISIBLE : View.GONE);
            if (adaKategori) {
                h.aksiKategori.setText((u.kategori.isEmpty() ? "Pilih kategori" : u.kategori) + "  ▾");
                h.aksiKategori.setOnClickListener(v -> pilihKategoriKartu(h, u));
            }

            boolean adaDompet = !u.dompet.isEmpty()
                && (u.tipe.equals("transaksi") || u.tipe.equals("bayar") || u.tipe.equals("stok"));
            h.aksiDompet.setVisibility(adaDompet ? View.VISIBLE : View.GONE);
            if (adaDompet) h.aksiDompet.setText("Dompet: " + u.dompet);

            // Rincian khusus kartu: tidak mengulang nominal/kategori/dompet/
            // catatan yang sudah punya elemen sendiri (anti-duplikasi).
            String rincian = u.rincianKartu();
            h.aksiRincian.setVisibility(rincian.isEmpty() ? View.GONE : View.VISIBLE);
            if (!rincian.isEmpty()) h.aksiRincian.setText(rincian);

            boolean adaKet = !u.tipe.equals("tagihan") && !u.tipe.equals("budget");
            h.aksiBlokCatatan.setVisibility(adaKet ? View.VISIBLE : View.GONE);
            if (adaKet) h.aksiKet.setText(u.keterangan);

            boolean aktif = !u.selesai;
            h.aksiTombol.setVisibility(aktif ? View.VISIBLE : View.GONE);
            h.aksiNominal.setEnabled(aktif);
            h.aksiKet.setEnabled(aktif);
            h.aksiKategori.setEnabled(aktif);
            h.aksiStatus.setVisibility(u.selesai ? View.VISIBLE : View.GONE);
            if (u.selesai) h.aksiStatus.setText(u.statusTeks);

            h.aksiLewati.setOnClickListener(v -> {
                u.selesai = true;
                u.berhasil = false;
                u.statusTeks = "Dilewati — tidak disimpan.";
                notifyDataSetChanged();
            });
            h.aksiSimpan.setOnClickListener(v -> {
                // Terapkan edit pengguna dari kartu ke usulan.
                try {
                    if (adaNominal) {
                        long n = Long.parseLong(h.aksiNominal.getText().toString().trim());
                        if (u.tipe.equals("stok")) u.hargaSatuan = n; else u.nominal = n;
                    }
                } catch (Exception ignored) {
                    Toast.makeText(v.getContext(), "Nominal tidak valid", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (adaKet) u.keterangan = h.aksiKet.getText().toString().trim();
                h.aksiSimpan.setEnabled(false);
                h.aksiLewati.setEnabled(false);
                android.content.Context ctx = v.getContext();
                eksekutorAksi.execute(() -> {
                    String hasil;
                    boolean ok;
                    try {
                        hasil = AksiAi.eksekusi(ctx, u);
                        ok = true;
                    } catch (Exception e) {
                        hasil = "Gagal: " + e.getMessage();
                        ok = false;
                    }
                    final String fHasil = hasil;
                    final boolean fOk = ok;
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                        u.selesai = true;
                        u.berhasil = fOk;
                        u.statusTeks = (fOk ? "✓ " : "") + fHasil;
                        if (fOk) com.fatkhur.money.widget.WidgetUpdater.updateAll(ctx);
                        notifyDataSetChanged();
                    });
                });
            });
        }

        @Override
        public int getItemViewType(int position) {
            Pesan p = data.get(position);
            if (p.usulan != null) return 2;
            return "user".equals(p.dari) ? 0 : 1;
        }

        @Override
        public int getItemCount() {
            return data.size();
        }

        static class Holder extends RecyclerView.ViewHolder {
            TextView teks;
            TextView bagikan;
            android.widget.ImageView aksiIkon;
            TextView aksiJudul, aksiRincian, aksiStatus;
            TextView aksiLabelNominal, aksiKategori, aksiDompet;
            EditText aksiNominal, aksiKet;
            View aksiTombol;
            View aksiBlokNominal, aksiBarisKategori, aksiBlokCatatan;
            View aksiSimpan, aksiLewati;

            Holder(View v) {
                super(v);
                teks = v.findViewById(R.id.tv_chat);
                bagikan = v.findViewById(R.id.btn_bagikan);
                aksiIkon = v.findViewById(R.id.iv_aksi_ikon);
                aksiJudul = v.findViewById(R.id.tv_aksi_judul);
                aksiRincian = v.findViewById(R.id.tv_aksi_rincian);
                aksiStatus = v.findViewById(R.id.tv_aksi_status);
                aksiBlokNominal = v.findViewById(R.id.ll_aksi_nominal);
                aksiLabelNominal = v.findViewById(R.id.tv_aksi_nominal_label);
                aksiNominal = v.findViewById(R.id.et_aksi_nominal);
                aksiBarisKategori = v.findViewById(R.id.ll_aksi_kategori);
                aksiKategori = v.findViewById(R.id.tv_aksi_kategori);
                aksiDompet = v.findViewById(R.id.tv_aksi_dompet);
                aksiBlokCatatan = v.findViewById(R.id.ll_aksi_catatan);
                aksiKet = v.findViewById(R.id.et_aksi_keterangan);
                aksiTombol = v.findViewById(R.id.ll_aksi_tombol);
                aksiSimpan = v.findViewById(R.id.btn_aksi_simpan);
                aksiLewati = v.findViewById(R.id.btn_aksi_lewati);
            }
        }
    }
}
