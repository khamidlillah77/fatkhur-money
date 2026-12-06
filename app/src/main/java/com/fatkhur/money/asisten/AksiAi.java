package com.fatkhur.money.asisten;

import android.content.Context;

import com.fatkhur.money.DbHelper;
import com.fatkhur.money.Dompet;
import com.fatkhur.money.Hutang;
import com.fatkhur.money.Kategori;
import com.fatkhur.money.Tagihan;
import com.fatkhur.money.Util;
import com.fatkhur.money.bisnis.BisnisRepository;
import com.fatkhur.money.bisnis.ModelBisnis;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Protokol aksi terstruktur antara AI dan aplikasi.
 *
 * AI boleh MENGUSULKAN aksi dengan menulis blok:
 * <pre>
 * ```aksi
 * {"tipe":"transaksi","jenis":"keluar","nominal":50000,"kategori":"Bensin",
 *  "dompet":"Tunai","keterangan":"Beli bensin"}
 * ```
 * </pre>
 *
 * Aplikasi mem-parse blok itu dan menampilkannya sebagai KARTU KONFIRMASI.
 * Aksi TIDAK PERNAH dieksekusi dari teks AI langsung — hanya setelah pengguna
 * mengetuk tombol Simpan pada kartu, dan eksekusinya selalu lewat
 * DbHelper/BisnisRepository yang sudah ada. Bila satu blok pun gagal di-parse,
 * seluruh jawaban diperlakukan sebagai teks biasa (tanpa kartu, tanpa crash).
 */
public final class AksiAi {

    private AksiAi() { }

    // ===== Model usulan =====

    public static class Usulan {
        public String tipe;            // transaksi | transfer | tagihan | budget | stok | bayar
        public String jenis;           // transaksi: masuk/keluar; bayar: piutang/utang
        public String sumber;          // bayar: pribadi/bisnis
        public long nominal;           // transaksi/transfer/bayar: jumlah; budget: batas baru
        public String kategori = "";   // transaksi/budget: nama kategori
        public String dompet = "";     // nama dompet (transaksi/bayar/stok)
        public String dari = "";       // transfer: dompet asal
        public String ke = "";         // transfer: dompet tujuan
        public String nama = "";       // tagihan/bayar: nama target; stok: nama produk/varian
        public String keterangan = ""; // catatan bebas (bisa diedit di kartu)
        public long qty;               // stok
        public long hargaSatuan;       // stok
        public long dibayar = -1;      // stok: -1 = lunas (sebesar total)
        public String supplier = "";   // stok (opsional)

        // status kartu (diisi UI)
        public boolean selesai;
        public boolean berhasil;
        public String statusTeks = "";

        public String judul() {
            switch (tipe) {
                case "transaksi": return "keluar".equals(jenis) ? "Catat Pengeluaran" : "Catat Pemasukan";
                case "transfer":  return "Transfer Antar Dompet";
                case "tagihan":   return "Bayar Tagihan";
                case "budget":    return "Ubah Anggaran";
                case "stok":      return "Tambah Stok (Restock)";
                case "bayar":     return "piutang".equals(jenis) ? "Terima Pembayaran Piutang" : "Bayar Utang";
                default:          return "Aksi";
            }
        }

        /** Rincian yang ditampilkan di kartu konfirmasi. */
        public String ringkasan() {
            StringBuilder s = new StringBuilder();
            switch (tipe) {
                case "transaksi":
                    s.append("Nominal: ").append(Util.rupiah(nominal));
                    if (!kategori.isEmpty()) s.append("\nKategori: ").append(kategori);
                    if (!dompet.isEmpty()) s.append("\nDompet: ").append(dompet);
                    break;
                case "transfer":
                    s.append("Nominal: ").append(Util.rupiah(nominal));
                    s.append("\nDari: ").append(dari).append("\nKe: ").append(ke);
                    break;
                case "tagihan":
                    s.append("Tagihan: ").append(nama);
                    break;
                case "budget":
                    s.append("Kategori: ").append(kategori);
                    s.append("\nAnggaran baru: ").append(Util.rupiah(nominal)).append(" / bulan");
                    break;
                case "stok":
                    s.append("Produk: ").append(nama);
                    s.append("\nQty: ").append(qty).append(" × ").append(Util.rupiah(hargaSatuan));
                    s.append("\nTotal: ").append(Util.rupiah(qty * hargaSatuan));
                    s.append("\nDibayar: ").append(dibayar < 0 ? Util.rupiah(qty * hargaSatuan) + " (lunas)" : Util.rupiah(dibayar));
                    if (!dompet.isEmpty()) s.append("\nDompet usaha: ").append(dompet);
                    if (!supplier.isEmpty()) s.append("\nSupplier: ").append(supplier);
                    break;
                case "bayar":
                    s.append("piutang".equals(jenis) ? "Piutang: " : "Utang: ").append(nama);
                    s.append("\nJumlah: ").append(Util.rupiah(nominal));
                    s.append("\nSumber: ").append("bisnis".equals(sumber) ? "Bisnis" : "Pribadi");
                    if (!dompet.isEmpty()) s.append("\nDompet: ").append(dompet);
                    break;
                default:
                    break;
            }
            if (!keterangan.isEmpty()) s.append("\nCatatan: ").append(keterangan);
            return s.toString();
        }

        /**
         * Rincian khusus kartu konfirmasi: hanya baris yang TIDAK ditampilkan
         * lewat elemen khusus kartu (nominal besar, chip kategori, baris
         * dompet, kolom catatan) agar tidak ada duplikasi ringkasan-vs-kolom.
         */
        public String rincianKartu() {
            StringBuilder s = new StringBuilder();
            switch (tipe) {
                case "transfer":
                    s.append("Dari: ").append(dari).append("\nKe: ").append(ke);
                    break;
                case "tagihan":
                    s.append("Tagihan: ").append(nama);
                    break;
                case "budget":
                    s.append("Periode: per bulan");
                    break;
                case "stok":
                    s.append("Produk: ").append(nama);
                    s.append("\nQty: ").append(qty);
                    s.append("\nTotal: ").append(Util.rupiah(qty * hargaSatuan));
                    s.append("\nDibayar: ").append(dibayar < 0
                        ? Util.rupiah(qty * hargaSatuan) + " (lunas)" : Util.rupiah(dibayar));
                    if (!supplier.isEmpty()) s.append("\nSupplier: ").append(supplier);
                    break;
                case "bayar":
                    s.append("piutang".equals(jenis) ? "Piutang: " : "Utang: ").append(nama);
                    s.append("\nSumber: ").append("bisnis".equals(sumber) ? "Bisnis" : "Pribadi");
                    break;
                default:
                    break;
            }
            return s.toString();
        }
    }

    // ===== Perapian label (kategori & catatan) =====

    /**
     * Awalan kalimat perintah yang sering disalin AI/pengguna ke kolom
     * kategori/catatan. Diurutkan dari yang terpanjang agar awalan majemuk
     * ("dapat uang dari", "saya buat beli") terbuang utuh lebih dulu.
     * Pencocokan selalu pada batas kata (diikuti spasi / akhir teks),
     * sehingga kata sah seperti "Belanja" tidak ikut terpotong.
     */
    private static final String[] AWALAN_LABEL = {
        "dapat uang dari", "dapet uang dari", "terima uang dari",
        "saya buat beli", "aku buat beli", "saya buat bayar", "aku buat bayar",
        "saya buat", "aku buat", "uang dari",
        "saya beli", "aku beli", "saya bayar", "aku bayar",
        "saya dapat", "aku dapat", "saya terima", "aku terima",
        "buat beli", "untuk beli", "buat bayar", "untuk bayar",
        "habis beli", "abis beli", "habis bayar", "tolong catat",
        "saya", "aku", "dapat", "dapet", "terima", "tolong",
        "beli", "membeli", "bayar", "membayar",
        "buat", "untuk", "dari", "catat"
    };

    /**
     * Ambil INTI label: buang awalan kalimat perintah yang berulang, rapikan
     * spasi/tanda baca tepi, lalu batasi jumlah kata. Huruf pertama dijadikan
     * kapital. Contoh: "Dapat uang dari bonus" → "Bonus";
     * "Saya buat beli bensin" → "Bensin". Mengembalikan "" bila teks habis
     * terbuang (pemanggil mempertahankan nilai aslinya).
     */
    public static String intiLabel(String teks, int maksKata) {
        if (teks == null) return "";
        String s = teks.trim().replaceAll("\\s+", " ");
        s = s.replaceAll("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+$", "");
        boolean berubah = true;
        while (berubah && !s.isEmpty()) {
            berubah = false;
            String bawah = s.toLowerCase(Locale.ROOT);
            for (String aw : AWALAN_LABEL) {
                if (bawah.equals(aw)) {
                    s = "";
                    berubah = true;
                    break;
                }
                if (bawah.startsWith(aw + " ")) {
                    s = s.substring(aw.length()).trim();
                    berubah = true;
                    break;
                }
            }
        }
        if (s.isEmpty()) return "";
        String[] kata = s.split(" ");
        if (kata.length > maksKata) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < maksKata; i++) {
                if (i > 0) sb.append(' ');
                sb.append(kata[i]);
            }
            s = sb.toString();
        }
        return s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    /**
     * Cocokkan kandidat label ke nama kategori resmi yang sudah ada.
     * Urutan: sama persis → saling mengandung → ada kata yang sama.
     * Mengembalikan nama resmi, atau null bila tidak ada yang cocok.
     */
    public static String cocokkanKategori(String kandidat, List<String> daftarNama) {
        if (kandidat == null || kandidat.isEmpty() || daftarNama == null) return null;
        String k = kandidat.toLowerCase(Locale.ROOT);
        for (String nama : daftarNama) {
            if (nama.equalsIgnoreCase(kandidat)) return nama;
        }
        for (String nama : daftarNama) {
            String n = nama.toLowerCase(Locale.ROOT);
            if (n.length() >= 3 && (k.contains(n) || (k.length() >= 3 && n.contains(k)))) {
                return nama;
            }
        }
        String[] kataK = k.split(" ");
        for (String nama : daftarNama) {
            for (String wk : nama.toLowerCase(Locale.ROOT).split(" ")) {
                if (wk.length() < 3) continue;
                for (String kk : kataK) {
                    if (kk.equals(wk)) return nama;
                }
            }
        }
        return null;
    }

    /**
     * Rapikan kategori & catatan satu usulan SEBELUM kartu ditampilkan:
     * kategori dipangkas ke inti 1–2 kata lalu diselaraskan ke nama resmi
     * kategori yang ada (daftar masuk/keluar sesuai jenis); catatan dipangkas
     * ke frasa pendek, dan dibersihkan bila isinya sama persis dengan
     * kategori (menghindari duplikasi di kartu). Nominal & jenis aksi tidak
     * pernah disentuh di sini.
     */
    public static void rapikan(Usulan u, List<String> katMasuk, List<String> katKeluar) {
        if (u == null) return;
        if ((u.tipe.equals("transaksi") || u.tipe.equals("budget")) && !u.kategori.isEmpty()) {
            List<String> daftar = (u.tipe.equals("transaksi") && "masuk".equals(u.jenis))
                ? katMasuk : katKeluar;
            // 1) Buang awalan kalimat TANPA memangkas kata, lalu coba samakan
            //    ke kategori resmi — nama resmi yang panjang (mis. "Makan &
            //    Minum") tetap utuh dan dikenali.
            String intiPanjang = intiLabel(u.kategori, 99);
            String cocok = intiPanjang.isEmpty() ? null : cocokkanKategori(intiPanjang, daftar);
            if (cocok != null) {
                u.kategori = cocok;
            } else {
                // 2) Tak ada kategori resmi yang cocok → pangkas ke inti 1–2 kata.
                String inti = intiLabel(u.kategori, 2);
                if (!inti.isEmpty()) {
                    String cocok2 = cocokkanKategori(inti, daftar);
                    u.kategori = cocok2 != null ? cocok2 : inti;
                }
            }
        }
        if (!u.keterangan.isEmpty()) {
            String inti = intiLabel(u.keterangan, 5);
            if (!inti.isEmpty()) u.keterangan = inti;
            if (u.tipe.equals("transaksi") && u.keterangan.equalsIgnoreCase(u.kategori)) {
                // Catatan sama dengan kategori → kosongkan; saat eksekusi,
                // keterangan otomatis memakai nama kategori.
                u.keterangan = "";
            }
        }
    }

    public static class HasilParse {
        public final String teksBersih;
        public final List<Usulan> aksi;

        HasilParse(String teksBersih, List<Usulan> aksi) {
            this.teksBersih = teksBersih;
            this.aksi = aksi;
        }
    }

    // ===== Parsing =====

    /**
     * Cari blok ```aksi / ```json berisi objek bertipe aksi. Bila SEMUA blok
     * yang ditemukan valid → blok dibuang dari teks dan usulannya dikembalikan.
     * Bila ada satu saja yang rusak → kembalikan teks asli utuh tanpa aksi.
     */
    public static HasilParse parse(String jawaban) {
        List<Usulan> out = new ArrayList<>();
        if (jawaban == null) return new HasilParse("", out);
        StringBuilder bersih = new StringBuilder();
        int i = 0;
        boolean adaBlok = false;
        while (true) {
            int mulai = jawaban.indexOf("```", i);
            if (mulai < 0) {
                bersih.append(jawaban.substring(i));
                break;
            }
            int akhirBaris = jawaban.indexOf('\n', mulai);
            if (akhirBaris < 0) { // pagar tanpa isi: anggap teks biasa
                bersih.append(jawaban.substring(i));
                break;
            }
            String label = jawaban.substring(mulai + 3, akhirBaris).trim().toLowerCase(Locale.ROOT);
            int tutup = jawaban.indexOf("```", akhirBaris);
            if (tutup < 0) { // tidak tertutup: teks biasa
                bersih.append(jawaban.substring(i));
                break;
            }
            if (!label.equals("aksi") && !label.equals("json")) {
                // blok kode lain: salin utuh
                bersih.append(jawaban, i, tutup + 3);
                i = tutup + 3;
                continue;
            }
            String isi = jawaban.substring(akhirBaris + 1, tutup).trim();
            Usulan u = parseSatu(isi);
            if (u == null) {
                if (label.equals("aksi")) {
                    // Blok aksi yang rusak → jangan tebak; seluruh jawaban jadi teks biasa.
                    return new HasilParse(jawaban, new ArrayList<>());
                }
                // blok json bukan aksi: salin utuh
                bersih.append(jawaban, i, tutup + 3);
                i = tutup + 3;
                continue;
            }
            adaBlok = true;
            out.add(u);
            bersih.append(jawaban, i, mulai);
            i = tutup + 3;
        }
        if (!adaBlok) return new HasilParse(jawaban, out);
        return new HasilParse(bersih.toString().trim(), out);
    }

    private static Usulan parseSatu(String isi) {
        try {
            JSONObject o = new JSONObject(isi);
            String tipe = o.optString("tipe", "").trim().toLowerCase(Locale.ROOT);
            Usulan u = new Usulan();
            u.tipe = tipe;
            u.keterangan = o.optString("keterangan", o.optString("catatan", "")).trim();
            switch (tipe) {
                case "transaksi": {
                    String j = o.optString("jenis", "keluar").trim().toLowerCase(Locale.ROOT);
                    u.jenis = (j.equals("masuk") || j.equals("1") || j.equals("pemasukan")) ? "masuk" : "keluar";
                    u.nominal = o.optLong("nominal", 0);
                    u.kategori = o.optString("kategori", "").trim();
                    u.dompet = o.optString("dompet", "").trim();
                    return (u.nominal > 0) ? u : null;
                }
                case "transfer": {
                    u.nominal = o.optLong("nominal", 0);
                    u.dari = o.optString("dari", "").trim();
                    u.ke = o.optString("ke", "").trim();
                    return (u.nominal > 0 && !u.dari.isEmpty() && !u.ke.isEmpty()) ? u : null;
                }
                case "tagihan": {
                    u.nama = o.optString("nama", o.optString("tagihan", "")).trim();
                    return !u.nama.isEmpty() ? u : null;
                }
                case "budget": {
                    u.kategori = o.optString("kategori", "").trim();
                    u.nominal = o.optLong("batas", o.optLong("nominal", 0));
                    return (!u.kategori.isEmpty() && u.nominal > 0) ? u : null;
                }
                case "stok": {
                    u.nama = o.optString("produk", o.optString("nama", "")).trim();
                    u.qty = o.optLong("qty", o.optLong("jumlah", 0));
                    u.hargaSatuan = o.optLong("harga_satuan", o.optLong("harga", 0));
                    u.dibayar = o.has("dibayar") ? o.optLong("dibayar", -1) : -1;
                    u.dompet = o.optString("dompet", "").trim();
                    u.supplier = o.optString("supplier", "").trim();
                    return (!u.nama.isEmpty() && u.qty > 0 && u.hargaSatuan > 0) ? u : null;
                }
                case "bayar": {
                    String j = o.optString("jenis", o.optString("arah", "")).trim().toLowerCase(Locale.ROOT);
                    u.jenis = j.equals("piutang") ? "piutang" : "utang";
                    u.sumber = o.optString("sumber", "pribadi").trim().toLowerCase(Locale.ROOT);
                    u.nama = o.optString("nama", "").trim();
                    u.nominal = o.optLong("nominal", o.optLong("jumlah", 0));
                    u.dompet = o.optString("dompet", "").trim();
                    return (!u.nama.isEmpty() && u.nominal > 0) ? u : null;
                }
                default:
                    return null;
            }
        } catch (Exception e) {
            return null;
        }
    }

    // ===== Eksekusi (hanya dipanggil SETELAH konfirmasi pengguna) =====

    /** Jalankan aksi lewat repository yang ada. Balikan pesan sukses; lempar Exception berpesan ramah bila gagal. */
    public static String eksekusi(Context ctx, Usulan u) throws Exception {
        DbHelper db = DbHelper.get(ctx);
        switch (u.tipe) {
            case "transaksi": {
                int jenis = "masuk".equals(u.jenis) ? DbHelper.JENIS_MASUK : DbHelper.JENIS_KELUAR;
                long katId = u.kategori.isEmpty() ? 0 : db.cariKategoriId(u.kategori, jenis);
                if (katId <= 0) katId = kategoriCadangan(db, jenis);
                if (katId <= 0) throw new Exception("Kategori tidak ditemukan. Catat manual lewat menu transaksi ya.");
                long dompetId = resolveDompet(db, u.dompet);
                if (dompetId <= 0) throw new Exception("Belum ada dompet. Buat dompet dulu ya.");
                String ket = u.keterangan.isEmpty() ? namaKategori(db, katId) : u.keterangan;
                db.tambahTransaksi(jenis, u.nominal, katId, dompetId, ket);
                return "Transaksi tersimpan: " + ket + " " + Util.rupiah(u.nominal);
            }
            case "transfer": {
                long dariId = db.cariDompetId(u.dari);
                long keId = db.cariDompetId(u.ke);
                if (dariId <= 0 || keId <= 0) throw new Exception("Nama dompet tidak ditemukan.");
                if (dariId == keId) throw new Exception("Dompet asal dan tujuan sama.");
                boolean ok = db.transferDana(dariId, keId, u.nominal,
                    u.keterangan.isEmpty() ? "Transfer via Tanya AI" : u.keterangan);
                if (!ok) throw new Exception("Transfer gagal — saldo mungkin tidak cukup.");
                return "Transfer tersimpan: " + Util.rupiah(u.nominal) + " dari " + u.dari + " ke " + u.ke;
            }
            case "tagihan": {
                Tagihan target = null;
                for (Tagihan t : db.semuaTagihan()) {
                    if (t.nama.equalsIgnoreCase(u.nama) || t.nama.toLowerCase(Locale.ROOT)
                        .contains(u.nama.toLowerCase(Locale.ROOT))) { target = t; break; }
                }
                if (target == null) throw new Exception("Tagihan \"" + u.nama + "\" tidak ditemukan.");
                boolean ok = db.catatTagihan(target.id, db.kategoriTagihanId());
                if (!ok) throw new Exception("Gagal mencatat — saldo dompet untuk tagihan ini tidak cukup.");
                return "Tagihan " + target.nama + " tercatat dibayar " + Util.rupiah(target.nominal);
            }
            case "budget": {
                long katId = db.cariKategoriId(u.kategori, DbHelper.JENIS_KELUAR);
                if (katId <= 0) throw new Exception("Kategori pengeluaran \"" + u.kategori + "\" tidak ditemukan.");
                db.simpanBudget(katId, u.nominal);
                return "Anggaran " + u.kategori + " diubah menjadi " + Util.rupiah(u.nominal) + " / bulan";
            }
            case "stok": {
                return eksekusiStok(ctx, u);
            }
            case "bayar": {
                if ("bisnis".equals(u.sumber)) return eksekusiBayarBisnis(ctx, u);
                Hutang target = null;
                int jenisH = "piutang".equals(u.jenis) ? 1 : 0;
                for (Hutang h : db.semuaHutang()) {
                    if (h.jenis != jenisH) continue;
                    if (h.nominal - h.terbayar <= 0) continue;
                    if (h.nama.equalsIgnoreCase(u.nama) || h.nama.toLowerCase(Locale.ROOT)
                        .contains(u.nama.toLowerCase(Locale.ROOT))) { target = h; break; }
                }
                if (target == null) throw new Exception("Data " + u.jenis + " atas nama \"" + u.nama + "\" tidak ditemukan.");
                long jumlah = Math.min(u.nominal, Math.max(0, target.nominal - target.terbayar));
                db.bayarHutang(target.id, jumlah);
                return "Pembayaran tercatat: " + target.nama + " " + Util.rupiah(jumlah);
            }
            default:
                throw new Exception("Tipe aksi tidak dikenal.");
        }
    }

    private static String eksekusiStok(Context ctx, Usulan u) throws Exception {
        BisnisRepository repo = new BisnisRepository(ctx);
        if (!repo.adaUsaha()) throw new Exception("Belum ada usaha yang disiapkan.");
        ModelBisnis.Varian ketemu = null;
        String cari = u.nama.toLowerCase(Locale.ROOT);
        for (ModelBisnis.Varian v : repo.semuaVarian()) {
            String label = (v.produkNama + " " + v.nama).trim().toLowerCase(Locale.ROOT);
            String terbalik = (v.nama + " " + v.produkNama).trim().toLowerCase(Locale.ROOT);
            if (label.equals(cari) || terbalik.equals(cari) || v.produkNama.equalsIgnoreCase(u.nama)) {
                ketemu = v;
                break;
            }
        }
        if (ketemu == null) {
            for (ModelBisnis.Varian v : repo.semuaVarian()) {
                String label = (v.produkNama + " " + v.nama).trim().toLowerCase(Locale.ROOT);
                if (label.contains(cari)) { ketemu = v; break; }
            }
        }
        if (ketemu == null) throw new Exception("Produk \"" + u.nama + "\" tidak ditemukan di data bisnis.");
        if (ketemu.wajibSerial) throw new Exception("Produk ini memakai nomor seri — restock lewat menu Bisnis ya.");

        List<ModelBisnis.Satuan> satuan = repo.satuanByProduk(ketemu.produkId, ketemu.id);
        ModelBisnis.Satuan dasar = null;
        for (ModelBisnis.Satuan s : satuan) if (s.faktor == 1) { dasar = s; break; }
        if (dasar == null && !satuan.isEmpty()) dasar = satuan.get(0);
        if (dasar == null) throw new Exception("Satuan produk tidak ditemukan.");

        long dompetId = 0;
        if (!u.dompet.isEmpty()) dompetId = DbHelper.get(ctx).cariDompetUsahaId(u.dompet);
        if (dompetId <= 0) {
            List<Dompet> du = DbHelper.get(ctx).semuaDompetUsaha();
            if (!du.isEmpty()) dompetId = du.get(0).id;
        }
        if (dompetId <= 0) throw new Exception("Belum ada dompet usaha.");

        long supplierId = 0;
        if (!u.supplier.isEmpty()) {
            for (ModelBisnis.Supplier s : repo.semuaSupplier()) {
                if (s.nama.equalsIgnoreCase(u.supplier)) { supplierId = s.id; break; }
            }
        }

        long total = u.qty * u.hargaSatuan;
        long dibayar = u.dibayar < 0 ? total : Math.max(0, Math.min(u.dibayar, total));
        ModelBisnis.ItemBeli item = new ModelBisnis.ItemBeli(ketemu.id, dasar.id,
            ketemu.label(), dasar.nama, u.qty, dasar.faktor, u.hargaSatuan, 0, "");
        List<ModelBisnis.ItemBeli> items = new ArrayList<>();
        items.add(item);
        try {
            repo.restock(supplierId, dompetId, dibayar,
                u.keterangan.isEmpty() ? "Restock via Tanya AI" : u.keterangan, items);
        } catch (IllegalArgumentException e) {
            throw new Exception(e.getMessage());
        }
        return "Stok bertambah: " + ketemu.label() + " +" + u.qty + " (total " + Util.rupiah(total) + ")";
    }

    private static String eksekusiBayarBisnis(Context ctx, Usulan u) throws Exception {
        BisnisRepository repo = new BisnisRepository(ctx);
        if (!repo.adaUsaha()) throw new Exception("Belum ada usaha yang disiapkan.");
        long dompetId = 0;
        if (!u.dompet.isEmpty()) dompetId = DbHelper.get(ctx).cariDompetUsahaId(u.dompet);
        if (dompetId <= 0) {
            List<Dompet> du = DbHelper.get(ctx).semuaDompetUsaha();
            if (!du.isEmpty()) dompetId = du.get(0).id;
        }
        if (dompetId <= 0) throw new Exception("Belum ada dompet usaha.");
        String cari = u.nama.toLowerCase(Locale.ROOT);
        List<ModelBisnis.Bon> daftar = "piutang".equals(u.jenis) ? repo.piutang() : repo.utang();
        ModelBisnis.Bon target = null;
        for (ModelBisnis.Bon b : daftar) {
            if (b.nama.equalsIgnoreCase(u.nama) || b.nomor.equalsIgnoreCase(u.nama)
                || b.nama.toLowerCase(Locale.ROOT).contains(cari)) { target = b; break; }
        }
        if (target == null) throw new Exception("Bon " + u.jenis + " \"" + u.nama + "\" tidak ditemukan.");
        long jumlah = Math.min(u.nominal, Math.max(0, target.sisa()));
        String catatan = u.keterangan.isEmpty() ? "Via Tanya AI" : u.keterangan;
        if ("piutang".equals(u.jenis)) repo.bayarPiutang(target.id, jumlah, dompetId, catatan);
        else repo.bayarUtang(target.id, jumlah, dompetId, catatan);
        return "Pembayaran tercatat: " + target.nama + " " + Util.rupiah(jumlah);
    }

    private static long resolveDompet(DbHelper db, String nama) {
        if (nama != null && !nama.isEmpty()) {
            long id = db.cariDompetId(nama);
            if (id > 0) return id;
        }
        return db.dompetPertamaId();
    }

    private static long kategoriCadangan(DbHelper db, int jenis) {
        long id = db.cariKategoriId("Lainnya", jenis);
        if (id > 0) return id;
        List<Kategori> list = db.kategoriByJenis(jenis);
        return list.isEmpty() ? 0 : list.get(0).id;
    }

    private static String namaKategori(DbHelper db, long id) {
        Kategori k = db.kategoriById(id);
        return k != null ? k.nama : "Transaksi";
    }

    /** Instruksi protokol untuk system prompt (dipakai TanyaAiActivity). */
    public static String instruksiPrompt(boolean bisnis) {
        String s = "\n\nPROTOKOL AKSI (penting): Bila pengguna JELAS meminta mencatat/mengubah data, "
            + "kamu boleh MENGUSULKAN aksi dengan menulis blok persis seperti ini di akhir jawaban "
            + "(satu blok per aksi, boleh beberapa blok):\n"
            + "```aksi\n{\"tipe\":\"transaksi\",\"jenis\":\"keluar\",\"nominal\":50000,"
            + "\"kategori\":\"Bensin\",\"dompet\":\"Tunai\",\"keterangan\":\"Beli bensin\"}\n```\n"
            + "Tipe yang didukung: "
            + "\"transaksi\" (jenis masuk/keluar, nominal, kategori, dompet, keterangan), "
            + "\"transfer\" (nominal, dari, ke, keterangan), "
            + "\"tagihan\" (nama), "
            + "\"budget\" (kategori, batas), "
            + "\"stok\" (produk, qty, harga_satuan, dibayar opsional, dompet opsional, supplier opsional), "
            + "\"bayar\" (sumber pribadi/bisnis, jenis piutang/utang, nama, nominal, dompet opsional). "
            + "Pakai NAMA persis seperti di data (nama dompet, kategori, tagihan, produk). "
            + "ATURAN KATEGORI (wajib): kolom \"kategori\" hanya KATA KUNCI INTI 1-2 kata — "
            + "contoh BENAR: \"Bonus\", \"Bensin\", \"Makan\", \"Gaji\"; contoh SALAH: "
            + "\"Dapat uang dari bonus\" atau \"Saya buat beli bensin\" (itu kalimat pengguna, "
            + "bukan kategori). Bila ada nama kategori di DATA yang cocok, pakai nama persis itu. "
            + "ATURAN CATATAN (wajib): kolom \"keterangan\" cukup frasa pendek inti transaksinya "
            + "(maksimal 5 kata, mis. \"Beli bensin\" atau \"Bonus dari kantor\"), "
            + "jangan menyalin kalimat perintah pengguna. "
            + "Nominal selalu angka bulat rupiah tanpa titik/koma. "
            + "Aksi hanya USULAN: aplikasi akan menampilkan kartu konfirmasi dan pengguna yang memutuskan. "
            + "Jangan pernah mengklaim data sudah tersimpan/diubah. "
            + "Bila pengguna hanya bertanya/berdiskusi, JANGAN menulis blok aksi. "
            + "Di luar blok, tulis kalimat singkat yang menjelaskan usulanmu.";
        if (bisnis) {
            s += " Kamu juga bisa membuat DRAF pesan WhatsApp (mis. menagih piutang dengan sopan, "
                + "info stok, atau promo) bila diminta: tulis drafnya sebagai teks biasa yang siap disalin, "
                + "dan jangan mengklaim sudah mengirimnya.";
        }
        return s;
    }
}
