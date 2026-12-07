package com.fatkhur.money;

import android.content.Context;
import android.content.Intent;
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

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.fatkhur.money.ai.ServerAi;
import com.fatkhur.money.asisten.AksiAi;
import com.fatkhur.money.asisten.BriefingHarian;
import com.fatkhur.money.asisten.ParserCepat;
import com.fatkhur.money.asisten.SimulasiCicilan;

/**
 * Tanya AI Keuangan — SATU-SATUNYA jalur AI adalah Server AI pribadi
 * pengguna (lihat {@link ServerAi}). Bridge lokal Bun/proot/OpenCode
 * sudah dibuang di v2.2.24 (diarsipkan di branch arsip-bridge-opencode,
 * berkas ARSIP-BRIDGE.md).
 *
 * Fitur:
 *  - Ringkasan data keuangan pengguna otomatis disuntik ke setiap pertanyaan.
 *  - Jawaban bisa memuat usulan aksi terstruktur → kartu konfirmasi (AksiAi).
 *  - Struk/catatan: GAMBAR dibaca model vision lewat Server AI
 *    (/v1/ocr); cadangan berlapis: teks ML Kit → Server AI → parser
 *    lokal, bila jalur vision tidak terjangkau.
 *  - Briefing, Simulasi Cicilan, dan Parser Cepat murni lokal (tanpa AI).
 */
public class TanyaAiActivity extends AppCompatActivity {

    public static final String EXTRA_BISNIS = "bisnis";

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

    private ChatAdapter chatAdapter;
    private final List<ChatAdapter.Pesan> riwayat = new ArrayList<>();
    private final ExecutorService eksekutor = Executors.newSingleThreadExecutor();
    private boolean bisnis;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_tanya_ai);
        bisnis = getIntent().getBooleanExtra(EXTRA_BISNIS, false);

        chatAdapter = new ChatAdapter();
        RecyclerView rvChat = findViewById(R.id.rv_chat);
        LinearLayoutManager lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(true);
        rvChat.setLayoutManager(lm);
        rvChat.setAdapter(chatAdapter);

        ((TextView) findViewById(R.id.tv_status_model)).setText("Server AI");

        findViewById(R.id.btn_kirim).setOnClickListener(v -> kirim());
        findViewById(R.id.btn_batal).setOnClickListener(v -> finish());
        findViewById(R.id.chip_briefing).setOnClickListener(v -> tampilkanBriefing());
        findViewById(R.id.chip_simulasi).setOnClickListener(v -> tampilkanSimulasi());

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

    /** Label kecil sisa kuota jalur server di header. */
    private void segarkanLabelKuota() {
        TextView tv = findViewById(R.id.tv_kuota_langsung);
        if (tv == null) return;
        if (ServerAi.siap()) {
            tv.setVisibility(View.VISIBLE);
            tv.setText("Sisa AI langsung hari ini: " + ServerAi.sisaKuota(this));
        } else {
            tv.setVisibility(View.GONE);
        }
    }

    /** Chip Briefing: hitung lokal deterministik, tanpa memanggil AI. */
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

    /** Chip Simulasi Cicilan: hitungan lokal deterministik, tanpa memanggil AI. */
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

        if (!ServerAi.siap()) {
            Toast.makeText(this, "Server AI belum dikonfigurasi", Toast.LENGTH_SHORT).show();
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
            String jawab = null;
            String galat = null;
            boolean kuotaHabis = ServerAi.sisaKuota(this) <= 0;
            boolean beriTahuKuota = false;
            if (kuotaHabis) {
                // Kuota jalur server habis → beri tahu sekali sehari di chat;
                // pertanyaan TIDAK dikirim ke server.
                if (ServerAi.perluBeriTahuHabis(this)) {
                    ServerAi.tandaiBeriTahuHabis(this);
                    beriTahuKuota = true;
                }
            } else {
                ServerAi.Hasil hs = ServerAi.tanya(pesan);
                if (hs.jawab != null && !hs.jawab.isEmpty()) {
                    jawab = hs.jawab;
                    // Hanya jawaban berhasil yang mengurangi kuota.
                    ServerAi.catatBerhasil(this);
                } else {
                    galat = hs.galat;
                }
            }
            final String fJawab = jawab;
            final String fGalat = galat;
            final boolean fKuotaHabis = kuotaHabis;
            final boolean fBeriTahuKuota = beriTahuKuota;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!riwayat.isEmpty()) riwayat.remove(riwayat.size() - 1);
                if (fBeriTahuKuota) {
                    riwayat.add(new ChatAdapter.Pesan("ai",
                        "Kuota AI server hari ini sudah habis (maks "
                            + ServerAi.KUOTA_HARIAN + " jawaban). Pertanyaanmu tidak dikirim ke server."));
                }
                if (fJawab == null) {
                    // Cadangan lokal: pola "nama nominal" tetap bisa jadi draf
                    // kartu konfirmasi walau server tidak bisa dihubungi.
                    List<AksiAi.Usulan> cadangan = ParserCepat.tampakSepertiPertanyaan(tanya)
                        ? new ArrayList<>() : ParserCepat.parse(tanya);
                    if (!cadangan.isEmpty()) {
                        riwayat.add(new ChatAdapter.Pesan("ai",
                            "Server AI sedang tidak bisa dihubungi, tapi kubuatkan draf dari pola teksmu. Periksa lalu ketuk Simpan ya."));
                        tambahKartuAksi(cadangan);
                    } else if (fKuotaHabis) {
                        riwayat.add(new ChatAdapter.Pesan("ai",
                            "Kuota AI server hari ini sudah habis. Coba lagi besok ya — untuk mencatat "
                                + "transaksi cepat, tulis saja polanya, mis. \"jajan 35rb, parkir 5rb\"."));
                        segarkanChat();
                    } else {
                        // Server memberi sebab yang jelas — tampilkan itu apa
                        // adanya, tanpa fallback lokal (sudah tidak ada).
                        riwayat.add(new ChatAdapter.Pesan("ai",
                            "Gagal menjawab. " + (fGalat != null ? fGalat
                                : "Server AI tidak bisa dihubungi.")
                                + " Periksa koneksi internet, lalu coba lagi."));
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
                    TextView st = findViewById(R.id.tv_status_model);
                    st.setText("Dijawab: Server AI");
                    segarkanLabelKuota();
                    if (!hp.aksi.isEmpty()) {
                        rapikanUsulan(hp.aksi);
                        for (AksiAi.Usulan u : hp.aksi) {
                            riwayat.add(new ChatAdapter.Pesan(u));
                        }
                    }
                    chatAdapter.submit(riwayat);
                    ((RecyclerView) findViewById(R.id.rv_chat)).scrollToPosition(riwayat.size() - 1);
                }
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

    // ===== OCR struk/catatan via Server AI (static) =====
    //
    // PENDEKATAN (v2.2.25): jalur UTAMA kembali ke VISION — gambar foto
    // dikirim ke endpoint /v1/ocr server dan model membaca gambarnya
    // langsung (lebih akurat daripada teks ML Kit). Format JSON hasil
    // sama persis dengan jalur teks, jadi penguraian & layar tinjau
    // tidak berubah. Rantai cadangan: vision gagal → teks ML Kit
    // disusun Server AI (metode strukturkan* di bawah) → ParserStruk
    // lokal. Prompt teks di bawah tetap dipakai jalur cadangan itu.

    private static final String PROMPT_STRUK_VISION = "Kamu parser struk belanja. Lihat GAMBAR "
        + "struk belanja yang diberikan. Identifikasi ITEM yang dibeli beserta harganya. "
        + "Abaikan: header toko, tanggal, jam, nomor telepon, total, kembalian, tunai, metode "
        + "bayar, pajak, poin. Harga item adalah harga yang tertera untuk item itu. "
        + "Jawab HANYA JSON array tanpa teks lain: [{\"nama\":\"...\",\"harga\":12345}]";

    private static final String PROMPT_CATATAN_VISION = "Kamu membaca CATATAN BELANJA TULISAN "
        + "TANGAN pada GAMBAR yang diberikan. Identifikasi tiap barang beserta harganya BILA "
        + "tertulis (harga boleh 0 bila tidak ada). Abaikan coretan dan tulisan yang bukan nama "
        + "barang. Jawab HANYA JSON array tanpa teks lain: [{\"nama\":\"...\",\"harga\":0}]";

    private static final String PROMPT_STRUK = "Kamu parser struk belanja. Berikut teks struk "
        + "hasil OCR (ML Kit); susunannya mungkin berantakan dan ada kata yang salah baca — "
        + "perbaiki dari konteksnya bila jelas. Identifikasi ITEM yang dibeli beserta harganya. "
        + "Abaikan: header toko, tanggal, jam, nomor telepon, total, kembalian, tunai, metode "
        + "bayar, pajak, poin. Harga item adalah angka terakhir pada barisnya. "
        + "Jawab HANYA JSON array tanpa teks lain: [{\"nama\":\"...\",\"harga\":12345}]";

    private static final String PROMPT_CATATAN = "Kamu membaca CATATAN BELANJA TULISAN TANGAN "
        + "yang sudah diubah menjadi teks oleh OCR (ML Kit); mungkin ada kata yang salah baca — "
        + "perbaiki dari konteksnya bila jelas. Identifikasi tiap barang beserta harganya BILA "
        + "tertulis (harga boleh 0 bila tidak ada). Abaikan coretan dan tulisan yang bukan nama "
        + "barang. Jawab HANYA JSON array tanpa teks lain: [{\"nama\":\"...\",\"harga\":0}]";

    /**
     * Jalur UTAMA OCR struk (v2.2.25): kirim GAMBAR struk ke endpoint
     * vision server (/v1/ocr) dan urai JSON item jawabannya. Jawaban
     * yang berhasil mengurangi kuota harian server, sama seperti chat.
     * Callback menerima null bila kuota habis, server gagal, gambar
     * gagal dikodekan, atau jawaban tidak bisa diurai — pemanggil jatuh
     * ke rantai cadangan (teks ML Kit → parser lokal).
     */
    public static void strukturkanStrukVision(Context ctx, Bitmap bmp, interfaceHasil callback) {
        final Context app = ctx.getApplicationContext();
        eksekutorStatis.execute(() -> {
            List<ParserStrukHasil> out = null;
            if (ServerAi.sisaKuota(app) > 0) {
                out = strukturViaVision(PROMPT_STRUK_VISION, bmp, true);
                if (out != null) ServerAi.catatBerhasil(app);
            }
            final List<ParserStrukHasil> f = out;
            UI_ST.post(() -> callback.onHasil(f));
        });
    }

    /**
     * Jalur UTAMA OCR catatan tulisan tangan (v2.2.25): sama seperti
     * {@link #strukturkanStrukVision} tetapi dengan prompt catatan —
     * item boleh tanpa harga (harga 0). Hasilnya tetap ditinjau
     * pengguna di layar OCR sebelum disimpan.
     */
    public static void strukturkanCatatanVision(Context ctx, Bitmap bmp, interfaceHasil callback) {
        final Context app = ctx.getApplicationContext();
        eksekutorStatis.execute(() -> {
            List<ParserStrukHasil> out = null;
            if (ServerAi.sisaKuota(app) > 0) {
                out = strukturViaVision(PROMPT_CATATAN_VISION, bmp, false);
                if (out != null) ServerAi.catatBerhasil(app);
            }
            final List<ParserStrukHasil> f = out;
            UI_ST.post(() -> callback.onHasil(f));
        });
    }

    /** Kirim gambar + prompt ke /v1/ocr server dan urai JSON array jawabannya. */
    private static List<ParserStrukHasil> strukturViaVision(String prompt, Bitmap bmp,
                                                              boolean hargaWajibPositif) {
        String dataUrl = keDataUrlJpeg(bmp);
        if (dataUrl == null) return null;
        ServerAi.Hasil hs = ServerAi.ocrVision(dataUrl, prompt);
        if (hs.jawab == null) return null;
        return uraiItem(hs.jawab, hargaWajibPositif);
    }

    /**
     * Kodekan bitmap menjadi data URL JPEG untuk endpoint vision:
     * sisi terpanjang diskalakan ke maks 1568px, kualitas JPEG 80.
     * Null bila pengodean gagal.
     */
    private static String keDataUrlJpeg(Bitmap bmp) {
        try {
            int w = bmp.getWidth();
            int h = bmp.getHeight();
            int terpanjang = Math.max(w, h);
            Bitmap pakai = bmp;
            if (terpanjang > 1568) {
                float skala = 1568f / terpanjang;
                pakai = Bitmap.createScaledBitmap(
                    bmp, Math.round(w * skala), Math.round(h * skala), true);
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            pakai.compress(Bitmap.CompressFormat.JPEG, 80, bos);
            return "data:image/jpeg;base64,"
                + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Susun item struk dari baris teks ML Kit lewat Server AI.
     * Callback menerima null bila server tidak terjangkau, kuota habis,
     * atau jawaban tidak bisa diurai — pemanggil jatuh ke parser lokal.
     */
    public static void strukturkanStruk(Context ctx, List<String> baris, interfaceHasil callback) {
        final Context app = ctx.getApplicationContext();
        eksekutorStatis.execute(() -> {
            List<ParserStrukHasil> out = null;
            if (ServerAi.sisaKuota(app) > 0) {
                out = strukturViaServer(PROMPT_STRUK, baris, true);
                if (out != null) ServerAi.catatBerhasil(app);
            }
            final List<ParserStrukHasil> f = out;
            UI_ST.post(() -> callback.onHasil(f));
        });
    }

    /**
     * Varian untuk CATATAN TULISAN TANGAN (mis. daftar belanja): item boleh
     * tanpa harga (harga 0) karena daftar tangan sering hanya berisi nama
     * barang/jumlah. Hasilnya tetap ditinjau pengguna di layar OCR sebelum
     * disimpan — tidak ada yang tersimpan otomatis.
     */
    public static void strukturkanCatatan(Context ctx, List<String> baris, interfaceHasil callback) {
        final Context app = ctx.getApplicationContext();
        eksekutorStatis.execute(() -> {
            List<ParserStrukHasil> out = null;
            if (ServerAi.sisaKuota(app) > 0) {
                out = strukturViaServer(PROMPT_CATATAN, baris, false);
                if (out != null) ServerAi.catatBerhasil(app);
            }
            final List<ParserStrukHasil> f = out;
            UI_ST.post(() -> callback.onHasil(f));
        });
    }

    /** Kirim prompt + baris OCR ke Server AI dan urai JSON array jawabannya. */
    private static List<ParserStrukHasil> strukturViaServer(String sistem, List<String> baris,
                                                            boolean hargaWajibPositif) {
        try {
            JSONArray pesan = new JSONArray();
            JSONObject sys = new JSONObject();
            sys.put("role", "system");
            sys.put("content", sistem);
            pesan.put(sys);
            JSONObject usr = new JSONObject();
            usr.put("role", "user");
            StringBuilder sb = new StringBuilder();
            for (String b : baris) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(b);
            }
            usr.put("content", sb.toString());
            pesan.put(usr);

            ServerAi.Hasil hs = ServerAi.tanya(pesan, 1500);
            if (hs.jawab == null) return null;
            return uraiItem(hs.jawab, hargaWajibPositif);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Urai jawaban model menjadi daftar item: cari JSON array di dalam
     * teks (pagar ```json dibuang), tiap elemen {nama, harga}. Dipakai
     * bersama oleh jalur vision dan jalur teks agar format hasil sama.
     * Null bila tidak ada item sah.
     */
    private static List<ParserStrukHasil> uraiItem(String jawab, boolean hargaWajibPositif) {
        try {
            String isi = jawab.replace("```json", "").replace("```", "").trim();
            int a = isi.indexOf('[');
            int b = isi.lastIndexOf(']');
            if (a < 0 || b <= a) return null;
            JSONArray arr = new JSONArray(isi.substring(a, b + 1));
            List<ParserStrukHasil> out = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String nama = o.optString("nama", "").trim();
                long harga = o.optLong("harga", 0);
                if (nama.length() < 2) continue;
                if (hargaWajibPositif) {
                    if (harga > 0) out.add(new ParserStrukHasil(nama, harga));
                } else {
                    out.add(new ParserStrukHasil(nama, Math.max(0, harga)));
                }
            }
            return out.isEmpty() ? null : out;
        } catch (Exception e) {
            return null;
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
