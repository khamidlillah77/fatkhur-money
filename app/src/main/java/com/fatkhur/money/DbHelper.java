package com.fatkhur.money;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;

public class DbHelper extends SQLiteOpenHelper {
    private static final String DB_NAME = "fatkhur_money.db";
    private static final int DB_VERSION = 8;

    public static final int JENIS_KELUAR = 0;
    public static final int JENIS_MASUK = 1;

    private static DbHelper instance;

    public static synchronized DbHelper get(Context ctx) {
        if (instance == null) instance = new DbHelper(ctx.getApplicationContext());
        return instance;
    }

    /** Akses database untuk repository modul bisnis. */
    public SQLiteDatabase db() {
        return getWritableDatabase();
    }

    /** Tutup koneksi agar file DB bisa diganti saat restore penuh. */
    public static synchronized void tutup() {
        if (instance != null) {
            try { instance.close(); } catch (Exception ignored) { }
            instance = null;
        }
    }

    private DbHelper(Context ctx) {
        super(ctx, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS kategori(id INTEGER PRIMARY KEY AUTOINCREMENT, nama TEXT NOT NULL, ikon TEXT NOT NULL, jenis INTEGER NOT NULL, usaha_id INTEGER NOT NULL DEFAULT 0, kelompok TEXT NOT NULL DEFAULT 'umum')");
        db.execSQL("CREATE TABLE IF NOT EXISTS dompet(id INTEGER PRIMARY KEY AUTOINCREMENT, nama TEXT NOT NULL, saldo_awal INTEGER NOT NULL DEFAULT 0, usaha_id INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS transaksi(id INTEGER PRIMARY KEY AUTOINCREMENT, jenis INTEGER NOT NULL, nominal INTEGER NOT NULL, kategori_id INTEGER NOT NULL, dompet_id INTEGER NOT NULL, keterangan TEXT, waktu INTEGER NOT NULL, usaha_id INTEGER NOT NULL DEFAULT 0, ref_tipe TEXT DEFAULT '', ref_id INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS budget(id INTEGER PRIMARY KEY AUTOINCREMENT, kategori_id INTEGER NOT NULL, batas INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS hutang(id INTEGER PRIMARY KEY AUTOINCREMENT, jenis INTEGER NOT NULL, nama TEXT NOT NULL, nominal INTEGER NOT NULL, terbayar INTEGER NOT NULL DEFAULT 0, keterangan TEXT, jatuh_tempo INTEGER NOT NULL DEFAULT 0, waktu INTEGER NOT NULL, dompet_id INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS tagihan(id INTEGER PRIMARY KEY AUTOINCREMENT, nama TEXT NOT NULL, nominal INTEGER NOT NULL, hari_ke INTEGER NOT NULL, terakhir_dicatat INTEGER NOT NULL DEFAULT 0, dompet_id INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS target(id INTEGER PRIMARY KEY AUTOINCREMENT, nama TEXT NOT NULL, ikon TEXT NOT NULL DEFAULT '🎯', nominal_target INTEGER NOT NULL, terkumpul INTEGER NOT NULL DEFAULT 0, selesai INTEGER NOT NULL DEFAULT 0, dompet_id INTEGER NOT NULL DEFAULT 0)");
        buatTabelRutin(db);
        buatTabelTransfer(db);
        // Tambah kolom bersama dulu (DB lama), baru buat index/tabel bisnis.
        perbaikiKolom(db);
        buatTabelBisnis(db);
        perbaikiKolom(db);

        if (hitung(db, "kategori") == 0) seedKategori(db);
        if (hitung(db, "dompet") == 0) seedDompet(db);
        isiDompetDefaultLama(db);
        rapikanDuplikat(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
        onCreate(db);
    }

    @Override
    public void onOpen(SQLiteDatabase db) {
        super.onOpen(db);
        // Pastikan tabel baru ada + gabung data kembar setiap DB dibuka; idempoten & murah.
        try {
            buatTabelRutin(db);
            buatTabelTransfer(db);
            // Kolom bersama harus ada sebelum index bisnis dibuat.
            perbaikiKolom(db);
            buatTabelBisnis(db);
            perbaikiKolom(db);
            rapikanDuplikat(db);
        } catch (Exception ignored) { }
    }

    /** Pastikan tabel rutin ada (juga untuk DB lama yang tak menjalankan onUpgrade). */
    private void buatTabelRutin(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS rutin(id INTEGER PRIMARY KEY AUTOINCREMENT, nama TEXT NOT NULL, target INTEGER NOT NULL, periode INTEGER NOT NULL DEFAULT 0, per_periode INTEGER NOT NULL DEFAULT 0, terkumpul INTEGER NOT NULL DEFAULT 0, mulai INTEGER NOT NULL DEFAULT 0, selesai INTEGER NOT NULL DEFAULT 0, dompet_id INTEGER NOT NULL DEFAULT 0)");
    }

    /** Perpindahan uang antar dompet. Sengaja terpisah dari transaksi agar
     *  tidak dihitung sebagai pemasukan/pengeluaran di laporan. */
    private void buatTabelTransfer(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS transfer(id INTEGER PRIMARY KEY AUTOINCREMENT, dari_id INTEGER NOT NULL, ke_id INTEGER NOT NULL, nominal INTEGER NOT NULL, keterangan TEXT DEFAULT '', waktu INTEGER NOT NULL DEFAULT 0)");
    }

    /** Tabel modul bisnis. Dibuat terpisah agar DbHelper pribadi tetap ringkas. */
    private void buatTabelBisnis(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS usaha(id INTEGER PRIMARY KEY AUTOINCREMENT, nama TEXT NOT NULL, alamat TEXT DEFAULT '', telepon TEXT DEFAULT '', created_at INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS produk(id INTEGER PRIMARY KEY AUTOINCREMENT, usaha_id INTEGER NOT NULL DEFAULT 1, nama TEXT NOT NULL, kategori TEXT DEFAULT '', satuan_dasar TEXT NOT NULL, punya_varian INTEGER NOT NULL DEFAULT 0, wajib_serial INTEGER NOT NULL DEFAULT 0, pakai_expiry INTEGER NOT NULL DEFAULT 0, aktif INTEGER NOT NULL DEFAULT 1, created_at INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS varian(id INTEGER PRIMARY KEY AUTOINCREMENT, produk_id INTEGER NOT NULL, sku TEXT DEFAULT '', nama_varian TEXT DEFAULT '', barcode TEXT DEFAULT '', stok_minimum INTEGER NOT NULL DEFAULT 0, aktif INTEGER NOT NULL DEFAULT 1)");
        db.execSQL("CREATE TABLE IF NOT EXISTS satuan_produk(id INTEGER PRIMARY KEY AUTOINCREMENT, produk_id INTEGER NOT NULL, nama TEXT NOT NULL, faktor_ke_dasar INTEGER NOT NULL DEFAULT 1, is_dasar INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS harga_varian(id INTEGER PRIMARY KEY AUTOINCREMENT, varian_id INTEGER NOT NULL, satuan_id INTEGER NOT NULL, harga_jual INTEGER NOT NULL DEFAULT 0, UNIQUE(varian_id, satuan_id))");
        db.execSQL("CREATE TABLE IF NOT EXISTS pelanggan(id INTEGER PRIMARY KEY AUTOINCREMENT, nama TEXT NOT NULL, telepon TEXT DEFAULT '', catatan TEXT DEFAULT '', aktif INTEGER NOT NULL DEFAULT 1)");
        db.execSQL("CREATE TABLE IF NOT EXISTS supplier(id INTEGER PRIMARY KEY AUTOINCREMENT, nama TEXT NOT NULL, telepon TEXT DEFAULT '', catatan TEXT DEFAULT '', aktif INTEGER NOT NULL DEFAULT 1)");
        db.execSQL("CREATE TABLE IF NOT EXISTS batch(id INTEGER PRIMARY KEY AUTOINCREMENT, varian_id INTEGER NOT NULL, kode_batch TEXT DEFAULT '', qty_awal INTEGER NOT NULL DEFAULT 0, qty_sisa INTEGER NOT NULL DEFAULT 0, hpp_per_dasar INTEGER NOT NULL DEFAULT 0, hpp_total INTEGER NOT NULL DEFAULT 0, hpp_terpakai INTEGER NOT NULL DEFAULT 0, tanggal_masuk INTEGER NOT NULL DEFAULT 0, tanggal_expiry INTEGER NOT NULL DEFAULT 0, supplier_id INTEGER NOT NULL DEFAULT 0, pembelian_item_id INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS serial(id INTEGER PRIMARY KEY AUTOINCREMENT, varian_id INTEGER NOT NULL, batch_id INTEGER NOT NULL DEFAULT 0, nomor_seri TEXT DEFAULT '', status INTEGER NOT NULL DEFAULT 0, tanggal_masuk INTEGER NOT NULL DEFAULT 0, penjualan_item_id INTEGER NOT NULL DEFAULT 0, catatan TEXT DEFAULT '', hpp INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS pembelian(id INTEGER PRIMARY KEY AUTOINCREMENT, usaha_id INTEGER NOT NULL DEFAULT 1, supplier_id INTEGER NOT NULL DEFAULT 0, nomor TEXT DEFAULT '', tanggal INTEGER NOT NULL DEFAULT 0, total INTEGER NOT NULL DEFAULT 0, dibayar INTEGER NOT NULL DEFAULT 0, dompet_id INTEGER NOT NULL DEFAULT 0, void INTEGER NOT NULL DEFAULT 0, retur INTEGER NOT NULL DEFAULT 0, catatan TEXT DEFAULT '')");
        db.execSQL("CREATE TABLE IF NOT EXISTS pembelian_item(id INTEGER PRIMARY KEY AUTOINCREMENT, pembelian_id INTEGER NOT NULL, varian_id INTEGER NOT NULL, satuan_id INTEGER NOT NULL, qty INTEGER NOT NULL DEFAULT 0, faktor INTEGER NOT NULL DEFAULT 1, qty_dasar INTEGER NOT NULL DEFAULT 0, harga_satuan INTEGER NOT NULL DEFAULT 0, subtotal INTEGER NOT NULL DEFAULT 0, batch_id INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS penjualan(id INTEGER PRIMARY KEY AUTOINCREMENT, usaha_id INTEGER NOT NULL DEFAULT 1, pelanggan_id INTEGER NOT NULL DEFAULT 0, nomor TEXT DEFAULT '', tanggal INTEGER NOT NULL DEFAULT 0, total INTEGER NOT NULL DEFAULT 0, dibayar INTEGER NOT NULL DEFAULT 0, dompet_id INTEGER NOT NULL DEFAULT 0, void INTEGER NOT NULL DEFAULT 0, retur INTEGER NOT NULL DEFAULT 0, catatan TEXT DEFAULT '')");
        db.execSQL("CREATE TABLE IF NOT EXISTS penjualan_item(id INTEGER PRIMARY KEY AUTOINCREMENT, penjualan_id INTEGER NOT NULL, varian_id INTEGER NOT NULL, satuan_id INTEGER NOT NULL, qty INTEGER NOT NULL DEFAULT 0, faktor INTEGER NOT NULL DEFAULT 1, qty_dasar INTEGER NOT NULL DEFAULT 0, harga_satuan INTEGER NOT NULL DEFAULT 0, subtotal INTEGER NOT NULL DEFAULT 0, hpp_total INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS penjualan_batch(id INTEGER PRIMARY KEY AUTOINCREMENT, penjualan_item_id INTEGER NOT NULL, batch_id INTEGER NOT NULL, qty_dasar INTEGER NOT NULL DEFAULT 0, hpp_total INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS pembayaran(id INTEGER PRIMARY KEY AUTOINCREMENT, arah TEXT NOT NULL, ref_id INTEGER NOT NULL, tanggal INTEGER NOT NULL DEFAULT 0, nominal INTEGER NOT NULL DEFAULT 0, dompet_id INTEGER NOT NULL DEFAULT 0, catatan TEXT DEFAULT '')");
        db.execSQL("CREATE TABLE IF NOT EXISTS retur(id INTEGER PRIMARY KEY AUTOINCREMENT, tipe TEXT NOT NULL, ref_id INTEGER NOT NULL, tanggal INTEGER NOT NULL DEFAULT 0, total INTEGER NOT NULL DEFAULT 0, dompet_id INTEGER NOT NULL DEFAULT 0, catatan TEXT DEFAULT '')");
        db.execSQL("CREATE TABLE IF NOT EXISTS opname(id INTEGER PRIMARY KEY AUTOINCREMENT, varian_id INTEGER NOT NULL, tanggal INTEGER NOT NULL DEFAULT 0, qty_sistem INTEGER NOT NULL DEFAULT 0, qty_aktual INTEGER NOT NULL DEFAULT 0, selisih INTEGER NOT NULL DEFAULT 0, nilai INTEGER NOT NULL DEFAULT 0, catatan TEXT DEFAULT '')");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_transaksi_usaha ON transaksi(usaha_id, waktu)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_dompet_usaha ON dompet(usaha_id)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_kategori_usaha ON kategori(usaha_id, jenis)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_varian_produk ON varian(produk_id)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_satuan_produk ON satuan_produk(produk_id)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_batch_varian ON batch(varian_id, tanggal_masuk)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_penjualan_tanggal ON penjualan(tanggal)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_pembelian_tanggal ON pembelian(tanggal)");
    }

    /** Tambah kolom yang hilang pada tabel lama (database versi lawan) supaya query tidak crash. */
    private void perbaikiKolom(SQLiteDatabase db) {
        tambahKolom(db, "transaksi", "keterangan", "TEXT DEFAULT ''");
        tambahKolom(db, "transaksi", "waktu", "INTEGER DEFAULT 0");
        tambahKolom(db, "transaksi", "dompet_id", "INTEGER DEFAULT 0");
        tambahKolom(db, "hutang", "jenis", "INTEGER DEFAULT 0");
        tambahKolom(db, "hutang", "nama", "TEXT DEFAULT ''");
        tambahKolom(db, "hutang", "nominal", "INTEGER DEFAULT 0");
        tambahKolom(db, "hutang", "terbayar", "INTEGER DEFAULT 0");
        tambahKolom(db, "hutang", "keterangan", "TEXT DEFAULT ''");
        tambahKolom(db, "hutang", "jatuh_tempo", "INTEGER DEFAULT 0");
        tambahKolom(db, "hutang", "waktu", "INTEGER DEFAULT 0");
        tambahKolom(db, "tagihan", "hari_ke", "INTEGER DEFAULT 1");
        tambahKolom(db, "tagihan", "terakhir_dicatat", "INTEGER DEFAULT 0");
        tambahKolom(db, "dompet", "saldo_awal", "INTEGER DEFAULT 0");
        tambahKolom(db, "kategori", "jenis", "INTEGER DEFAULT 0");
        tambahKolom(db, "budget", "batas", "INTEGER DEFAULT 0");
        tambahKolom(db, "rutin", "nama", "TEXT DEFAULT ''");
        tambahKolom(db, "rutin", "target", "INTEGER DEFAULT 0");
        tambahKolom(db, "rutin", "periode", "INTEGER DEFAULT 0");
        tambahKolom(db, "rutin", "per_periode", "INTEGER DEFAULT 0");
        tambahKolom(db, "rutin", "terkumpul", "INTEGER DEFAULT 0");
        tambahKolom(db, "rutin", "mulai", "INTEGER DEFAULT 0");
        tambahKolom(db, "rutin", "selesai", "INTEGER DEFAULT 0");
        tambahKolom(db, "rutin", "dompet_id", "INTEGER NOT NULL DEFAULT 0");
        tambahKolom(db, "tagihan", "dompet_id", "INTEGER NOT NULL DEFAULT 0");
        tambahKolom(db, "hutang", "dompet_id", "INTEGER NOT NULL DEFAULT 0");
        tambahKolom(db, "target", "dompet_id", "INTEGER NOT NULL DEFAULT 0");
        tambahKolom(db, "dompet", "usaha_id", "INTEGER NOT NULL DEFAULT 0");
        tambahKolom(db, "kategori", "usaha_id", "INTEGER NOT NULL DEFAULT 0");
        tambahKolom(db, "kategori", "kelompok", "TEXT NOT NULL DEFAULT 'umum'");
        tambahKolom(db, "transaksi", "usaha_id", "INTEGER NOT NULL DEFAULT 0");
        tambahKolom(db, "transaksi", "ref_tipe", "TEXT DEFAULT ''");
        tambahKolom(db, "transaksi", "ref_id", "INTEGER NOT NULL DEFAULT 0");
        tambahKolom(db, "serial", "hpp", "INTEGER NOT NULL DEFAULT 0");
        tambahKolom(db, "pembelian", "retur", "INTEGER NOT NULL DEFAULT 0");
        tambahKolom(db, "penjualan", "retur", "INTEGER NOT NULL DEFAULT 0");
    }

    /** Data lama belum punya dompet default: pakai dompet pertama agar konsisten. */
    private void isiDompetDefaultLama(SQLiteDatabase db) {
        long id = 0;
        Cursor c = db.rawQuery("SELECT id FROM dompet WHERE usaha_id=0 ORDER BY id LIMIT 1", null);
        try { if (c.moveToFirst()) id = c.getLong(0); } finally { c.close(); }
        if (id <= 0) return;
        db.execSQL("UPDATE tagihan SET dompet_id=? WHERE dompet_id=0", new Object[]{id});
        db.execSQL("UPDATE rutin SET dompet_id=? WHERE dompet_id=0", new Object[]{id});
        db.execSQL("UPDATE hutang SET dompet_id=? WHERE dompet_id=0", new Object[]{id});
    }

    /** Gabung kategori/dompet kembar (nama sama walau beda spasi/besar-kecil),
     *  pindahkan transaksi ke id terkecil, lalu hapus kembarannya.
     *  Idempoten: aman dipanggil berkali-kali. Kategori dibedakan per jenis. */
    private void rapikanDuplikat(SQLiteDatabase db) {
        gabungKategoriKembar(db);
        gabungDompetKembar(db);
        db.execSQL("DELETE FROM budget WHERE kategori_id NOT IN (SELECT id FROM kategori)");
    }

    private void gabungKategoriKembar(SQLiteDatabase db) {
        HashMap<String, Long> utama = new HashMap<>();
        List<long[]> kembar = new ArrayList<>();
        Cursor c = db.rawQuery("SELECT id, jenis, nama, usaha_id, kelompok FROM kategori ORDER BY id", null);
        try {
            while (c.moveToNext()) {
                long id = c.getLong(0);
                String kunci = c.getLong(3) + "|" + c.getInt(1) + "|" + normal(c.getString(4)) + "|" + normal(c.getString(2));
                Long u = utama.get(kunci);
                if (u == null) utama.put(kunci, id);
                else kembar.add(new long[]{id, u});
            }
        } finally { c.close(); }
        for (long[] p : kembar) {
            db.execSQL("UPDATE transaksi SET kategori_id=? WHERE kategori_id=?", new Object[]{p[1], p[0]});
            db.execSQL("UPDATE budget SET kategori_id=? WHERE kategori_id=?", new Object[]{p[1], p[0]});
            db.execSQL("DELETE FROM kategori WHERE id=?", new Object[]{p[0]});
        }
    }

    private void gabungDompetKembar(SQLiteDatabase db) {
        HashMap<String, Long> utama = new HashMap<>();
        List<long[]> kembar = new ArrayList<>();
        Cursor c = db.rawQuery("SELECT id, nama, usaha_id FROM dompet ORDER BY id", null);
        try {
            while (c.moveToNext()) {
                long id = c.getLong(0);
                String kunci = c.getLong(2) + "|" + normal(c.getString(1));
                Long u = utama.get(kunci);
                if (u == null) utama.put(kunci, id);
                else kembar.add(new long[]{id, u});
            }
        } finally { c.close(); }
        for (long[] p : kembar) {
            // pindahkan transaksi & transfer kembar ke dompet utama
            db.execSQL("UPDATE transaksi SET dompet_id=? WHERE dompet_id=?", new Object[]{p[1], p[0]});
            db.execSQL("UPDATE transfer SET dari_id=? WHERE dari_id=?", new Object[]{p[1], p[0]});
            db.execSQL("UPDATE transfer SET ke_id=? WHERE ke_id=?", new Object[]{p[1], p[0]});
            db.execSQL("UPDATE tagihan SET dompet_id=? WHERE dompet_id=?", new Object[]{p[1], p[0]});
            db.execSQL("UPDATE rutin SET dompet_id=? WHERE dompet_id=?", new Object[]{p[1], p[0]});
            db.execSQL("UPDATE hutang SET dompet_id=? WHERE dompet_id=?", new Object[]{p[1], p[0]});
            db.execSQL("UPDATE target SET dompet_id=? WHERE dompet_id=?", new Object[]{p[1], p[0]});
            // warisi saldo_awal terbesar (bila pengguna pernah mengubah salah satu)
            db.execSQL("UPDATE dompet SET saldo_awal=(SELECT MAX(saldo_awal) FROM dompet WHERE id IN (?,?)) WHERE id=?",
                new Object[]{p[0], p[1], p[1]});
            db.execSQL("DELETE FROM dompet WHERE id=?", new Object[]{p[0]});
        }
    }

    private static String normal(String s) {
        return s == null ? "" : s.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private void tambahKolom(SQLiteDatabase db, String tabel, String kolom, String definisi) {
        java.util.Set<String> ada = new java.util.HashSet<>();
        Cursor c = null;
        try {
            c = db.rawQuery("PRAGMA table_info(" + tabel + ")", null);
            while (c.moveToNext()) ada.add(c.getString(1));
        } catch (Exception ignored) {
            return;
        } finally {
            if (c != null) c.close();
        }
        if (ada.contains(kolom)) return;
        try {
            db.execSQL("ALTER TABLE " + tabel + " ADD COLUMN " + kolom + " " + definisi);
        } catch (Exception ignored) {
            // kolom sudah ditambah proses lain / tabel tidak ada: aman diabaikan
        }
    }

    private long hitung(SQLiteDatabase db, String tabel) {
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + tabel, null);
        long n = 0;
        try { if (c.moveToFirst()) n = c.getLong(0); } finally { c.close(); }
        return n;
    }

    private void seedKategori(SQLiteDatabase db) {
        Object[][] k = {
            {"Makan & Minum", "🍜", JENIS_KELUAR},
            {"Transportasi", "🛵", JENIS_KELUAR},
            {"Belanja", "🛒", JENIS_KELUAR},
            {"Tagihan", "🧾", JENIS_KELUAR},
            {"Hiburan", "🎬", JENIS_KELUAR},
            {"Kesehatan", "💊", JENIS_KELUAR},
            {"Pendidikan", "📚", JENIS_KELUAR},
            {"Lainnya", "📦", JENIS_KELUAR},
            {"Gaji", "💼", JENIS_MASUK},
            {"Bonus", "🎁", JENIS_MASUK},
            {"Usaha", "🏪", JENIS_MASUK},
            {"Lainnya", "💰", JENIS_MASUK},
        };
        for (Object[] row : k) {
            ContentValues cv = new ContentValues();
            cv.put("nama", (String) row[0]);
            cv.put("ikon", (String) row[1]);
            cv.put("jenis", (Integer) row[2]);
            cv.put("usaha_id", 0);
            cv.put("kelompok", "umum");
            db.insert("kategori", null, cv);
        }
    }

    private void seedDompet(SQLiteDatabase db) {
        String[][] d = {{"Tunai", "0"}, {"Bank", "0"}, {"E-Wallet", "0"}};
        for (String[] row : d) {
            ContentValues cv = new ContentValues();
            cv.put("nama", row[0]);
            cv.put("saldo_awal", Long.parseLong(row[1]));
            cv.put("usaha_id", 0);
            db.insert("dompet", null, cv);
        }
    }

    // ===== Transaksi =====

    public long tambahTransaksi(int jenis, long nominal, long kategoriId, long dompetId, String keterangan) {
        ContentValues cv = new ContentValues();
        cv.put("jenis", jenis);
        cv.put("nominal", nominal);
        cv.put("kategori_id", kategoriId);
        cv.put("dompet_id", dompetId);
        cv.put("keterangan", keterangan == null ? "" : keterangan);
        cv.put("waktu", System.currentTimeMillis());
        return getWritableDatabase().insert("transaksi", null, cv);
    }

    public void hapusTransaksi(long id) {
        getWritableDatabase().delete("transaksi", "id=?", new String[]{String.valueOf(id)});
    }

    public Transaksi transaksiById(long id) {
        Cursor c = getReadableDatabase().rawQuery("SELECT * FROM transaksi WHERE id=?", new String[]{String.valueOf(id)});
        try {
            if (c.moveToFirst()) return new Transaksi(c.getLong(0), c.getInt(1), c.getLong(2),
                c.getLong(3), c.getLong(4), c.getString(5), c.getLong(6));
        } finally {
            c.close();
        }
        return null;
    }

    public void updateTransaksi(long id, int jenis, long nominal, long kategoriId, long dompetId, String keterangan) {
        ContentValues cv = new ContentValues();
        cv.put("jenis", jenis);
        cv.put("nominal", nominal);
        cv.put("kategori_id", kategoriId);
        cv.put("dompet_id", dompetId);
        cv.put("keterangan", keterangan == null ? "" : keterangan);
        getWritableDatabase().update("transaksi", cv, "id=?", new String[]{String.valueOf(id)});
    }

    public List<Transaksi> semuaTransaksi() {
        return queryTransaksi("SELECT * FROM transaksi WHERE usaha_id=0 ORDER BY waktu DESC, id DESC LIMIT 200", null);
    }

    public List<Transaksi> queryTransaksi(String sql, String[] args) {
        List<Transaksi> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(sql, args);
        try {
            while (c.moveToNext()) {
                out.add(new Transaksi(
                    c.getLong(0), c.getInt(1), c.getLong(2),
                    c.getLong(3), c.getLong(4), c.getString(5), c.getLong(6)));
            }
        } finally {
            c.close();
        }
        return out;
    }

    public long totalSaldo() {
        long total = 0;
        for (Dompet d : semuaDompet()) total += saldoDompet(d);
        return total;
    }

    public long totalSaldoUsaha() {
        long total = 0;
        for (Dompet d : semuaDompetUsaha()) total += saldoDompet(d);
        return total;
    }

    public long saldoDompet(Dompet d) {
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT COALESCE(SUM(CASE WHEN jenis=1 THEN nominal ELSE -nominal END),0) FROM transaksi WHERE dompet_id=?",
            new String[]{String.valueOf(d.id)});
        long delta = 0;
        try { if (c.moveToFirst()) delta = c.getLong(0); } finally { c.close(); }

        long pindah = 0;
        try {
            Cursor t = getReadableDatabase().rawQuery(
                "SELECT COALESCE((SELECT SUM(nominal) FROM transfer WHERE ke_id=?),0)"
                    + " - COALESCE((SELECT SUM(nominal) FROM transfer WHERE dari_id=?),0)",
                new String[]{String.valueOf(d.id), String.valueOf(d.id)});
            try { if (t.moveToFirst()) pindah = t.getLong(0); } finally { t.close(); }
        } catch (Exception ignored) {
            // tabel transfer belum ada (DB lama): anggap belum ada perpindahan
        }
        return d.saldoAwal + delta + pindah;
    }

    public long saldoDompetById(long id) {
        Dompet d = dompetById(id);
        return d.id > 0 ? saldoDompet(d) : 0;
    }

    public long dompetPertamaId() {
        List<Dompet> d = semuaDompet();
        return d.isEmpty() ? 0 : d.get(0).id;
    }

    /** Catat perpindahan uang antar dompet (tidak mengurangi total saldo &
     *  tidak muncul sebagai pemasukan/pengeluaran di laporan). */
    public boolean transferDana(long dariId, long keId, long nominal, String keterangan) {
        if (dariId <= 0 || keId <= 0 || dariId == keId || nominal <= 0) return false;
        if (saldoDompetById(dariId) < nominal) return false;
        ContentValues cv = new ContentValues();
        cv.put("dari_id", dariId);
        cv.put("ke_id", keId);
        cv.put("nominal", nominal);
        cv.put("keterangan", keterangan == null ? "" : keterangan);
        cv.put("waktu", System.currentTimeMillis());
        return getWritableDatabase().insert("transfer", null, cv) > 0;
    }

    /** index 0 = masuk, 1 = keluar, bulan berjalan. */
    public long[] totalBulanIni() {
        long[] out = new long[2];
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT jenis, COALESCE(SUM(nominal),0) FROM transaksi WHERE waktu>=? AND usaha_id=0 GROUP BY jenis",
            new String[]{String.valueOf(awalBulan())});
        try {
            while (c.moveToNext()) {
                if (c.getInt(0) == JENIS_MASUK) out[0] = c.getLong(1);
                else out[1] = c.getLong(1);
            }
        } finally {
            c.close();
        }
        return out;
    }

    /** index 0 = masuk, 1 = keluar, i bulan lalu (0 = bulan berjalan). */
    public long[] totalBulanKeLalu(int i) {
        Calendar awal = Calendar.getInstance();
        awal.add(Calendar.MONTH, -i);
        awal.set(Calendar.DAY_OF_MONTH, 1);
        nol(awal);
        Calendar akhir = (Calendar) awal.clone();
        akhir.add(Calendar.MONTH, 1);
        long[] out = new long[2];
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT jenis, COALESCE(SUM(nominal),0) FROM transaksi WHERE waktu>=? AND waktu<? AND usaha_id=0 GROUP BY jenis",
            new String[]{String.valueOf(awal.getTimeInMillis()), String.valueOf(akhir.getTimeInMillis())});
        try {
            while (c.moveToNext()) {
                if (c.getInt(0) == JENIS_MASUK) out[0] = c.getLong(1);
                else out[1] = c.getLong(1);
            }
        } finally {
            c.close();
        }
        return out;
    }

    public long totalKeluarBulanLalu(int i) {
        Calendar awal = Calendar.getInstance();
        awal.add(Calendar.MONTH, -i);
        awal.set(Calendar.DAY_OF_MONTH, 1);
        nol(awal);
        Calendar akhir = (Calendar) awal.clone();
        akhir.add(Calendar.MONTH, 1);
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT COALESCE(SUM(nominal),0) FROM transaksi WHERE jenis=0 AND waktu>=? AND waktu<? AND usaha_id=0",
            new String[]{String.valueOf(awal.getTimeInMillis()), String.valueOf(akhir.getTimeInMillis())});
        long out = 0;
        try { if (c.moveToFirst()) out = c.getLong(0); } finally { c.close(); }
        return out;
    }

    private static long awalBulan() {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.DAY_OF_MONTH, 1);
        nol(cal);
        return cal.getTimeInMillis();
    }

    private static void nol(Calendar cal) {
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
    }

    // ===== Kategori =====

    public List<Kategori> kategoriByJenis(int jenis) {
        List<Kategori> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id, nama, ikon, jenis, usaha_id, kelompok FROM kategori WHERE jenis=? AND usaha_id=0 ORDER BY id",
            new String[]{String.valueOf(jenis)});
        try {
            while (c.moveToNext()) out.add(new Kategori(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3), c.getLong(4), c.getString(5)));
        } finally {
            c.close();
        }
        return out;
    }

    public List<Kategori> kategoriUsahaByJenis(int jenis) {
        List<Kategori> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id, nama, ikon, jenis, usaha_id, kelompok FROM kategori WHERE jenis=? AND usaha_id>0 ORDER BY id",
            new String[]{String.valueOf(jenis)});
        try {
            while (c.moveToNext()) out.add(new Kategori(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3), c.getLong(4), c.getString(5)));
        } finally {
            c.close();
        }
        return out;
    }

    public List<Kategori> kategoriUsahaByKelompok(String kelompok) {
        List<Kategori> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id, nama, ikon, jenis, usaha_id, kelompok FROM kategori WHERE usaha_id>0 AND kelompok=? ORDER BY id",
            new String[]{kelompok});
        try {
            while (c.moveToNext()) out.add(new Kategori(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3), c.getLong(4), c.getString(5)));
        } finally {
            c.close();
        }
        return out;
    }

    public Kategori kategoriById(long id) {
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id, nama, ikon, jenis, usaha_id, kelompok FROM kategori WHERE id=?",
            new String[]{String.valueOf(id)});
        try {
            if (c.moveToFirst()) return new Kategori(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3), c.getLong(4), c.getString(5));
        } finally {
            c.close();
        }
        return new Kategori(0, "?", "❓", 0);
    }

    // ===== Dompet =====

    public List<Dompet> semuaDompet() {
        List<Dompet> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery("SELECT id, nama, saldo_awal, usaha_id FROM dompet WHERE usaha_id=0 ORDER BY id", null);
        try {
            while (c.moveToNext()) out.add(new Dompet(c.getLong(0), c.getString(1), c.getLong(2), c.getLong(3)));
        } finally {
            c.close();
        }
        return out;
    }

    public List<Dompet> semuaDompetUsaha() {
        List<Dompet> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery("SELECT id, nama, saldo_awal, usaha_id FROM dompet WHERE usaha_id>0 ORDER BY id", null);
        try {
            while (c.moveToNext()) out.add(new Dompet(c.getLong(0), c.getString(1), c.getLong(2), c.getLong(3)));
        } finally {
            c.close();
        }
        return out;
    }

    public Dompet dompetById(long id) {
        Cursor c = getReadableDatabase().rawQuery("SELECT id, nama, saldo_awal, usaha_id FROM dompet WHERE id=?",
            new String[]{String.valueOf(id)});
        try {
            if (c.moveToFirst()) return new Dompet(c.getLong(0), c.getString(1), c.getLong(2), c.getLong(3));
        } finally {
            c.close();
        }
        return new Dompet(0, "?", 0);
    }

    // ===== Budget =====

    public List<Budget> semuaBudget() {
        List<Budget> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery("SELECT id, kategori_id, batas FROM budget ORDER BY id", null);
        try {
            while (c.moveToNext()) out.add(new Budget(c.getLong(0), c.getLong(1), c.getLong(2)));
        } finally {
            c.close();
        }
        return out;
    }

    public void simpanBudget(long kategoriId, long batas) {
        SQLiteDatabase db = getWritableDatabase();
        if (batas <= 0) {
            db.delete("budget", "kategori_id=?", new String[]{String.valueOf(kategoriId)});
            return;
        }
        ContentValues cv = new ContentValues();
        cv.put("kategori_id", kategoriId);
        cv.put("batas", batas);
        long ada = 0;
        Cursor c = db.rawQuery("SELECT id FROM budget WHERE kategori_id=?", new String[]{String.valueOf(kategoriId)});
        try { if (c.moveToFirst()) ada = c.getLong(0); } finally { c.close(); }
        if (ada > 0) db.update("budget", cv, "id=?", new String[]{String.valueOf(ada)});
        else db.insert("budget", null, cv);
    }

    /** Pengeluaran bulan ini per kategori: kategoriId -> total. */
    public HashMap<Long, Long> pengeluaranPerKategoriBulanIni() {
        HashMap<Long, Long> out = new HashMap<>();
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT kategori_id, COALESCE(SUM(nominal),0) FROM transaksi WHERE jenis=0 AND waktu>=? AND usaha_id=0 GROUP BY kategori_id",
            new String[]{String.valueOf(awalBulan())});
        try {
            while (c.moveToNext()) out.put(c.getLong(0), c.getLong(1));
        } finally {
            c.close();
        }
        return out;
    }

    // ===== Hutang / Piutang =====

    public List<Hutang> semuaHutang() {
        List<Hutang> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id, jenis, nama, nominal, terbayar, keterangan, jatuh_tempo, waktu, dompet_id FROM hutang ORDER BY waktu DESC", null);
        try {
            while (c.moveToNext()) {
                out.add(new Hutang(c.getLong(0), c.getInt(1), c.getString(2), c.getLong(3),
                    c.getLong(4), c.getString(5), c.getLong(6), c.getLong(7), c.getLong(8)));
            }
        } finally {
            c.close();
        }
        return out;
    }

    public Hutang hutangById(long id) {
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id, jenis, nama, nominal, terbayar, keterangan, jatuh_tempo, waktu, dompet_id FROM hutang WHERE id=?",
            new String[]{String.valueOf(id)});
        try {
            if (c.moveToFirst()) {
                return new Hutang(c.getLong(0), c.getInt(1), c.getString(2), c.getLong(3),
                    c.getLong(4), c.getString(5), c.getLong(6), c.getLong(7), c.getLong(8));
            }
        } finally {
            c.close();
        }
        return null;
    }

    public long tambahHutang(int jenis, String nama, long nominal, String keterangan, long jatuhTempo, long dompetId) {
        ContentValues cv = new ContentValues();
        cv.put("jenis", jenis);
        cv.put("nama", nama);
        cv.put("nominal", nominal);
        cv.put("terbayar", 0);
        cv.put("keterangan", keterangan == null ? "" : keterangan);
        cv.put("jatuh_tempo", jatuhTempo);
        cv.put("waktu", System.currentTimeMillis());
        cv.put("dompet_id", dompetId);
        return getWritableDatabase().insert("hutang", null, cv);
    }

    public void bayarHutang(long id, long jumlah) {
        getWritableDatabase().execSQL("UPDATE hutang SET terbayar = MIN(terbayar + ?, nominal) WHERE id=?",
            new Object[]{jumlah, id});
    }

    /** Lunaskan hutang/piutang: potong/tambah dompet default + catat transaksi.
     *  @return nominal yang dilunaskan, 0 bila gagal (mis. saldo kurang). */
    public long lunaskanHutang(long id, long kategoriId) {
        Hutang h = hutangById(id);
        if (h == null) return 0;
        long sisa = h.nominal - h.terbayar;
        if (sisa <= 0) return 0;
        long dompet = h.dompetId > 0 ? h.dompetId : dompetPertamaId();
        if (dompet <= 0) return 0;
        if (h.jenis == 0 && saldoDompetById(dompet) < sisa) return 0;
        tambahTransaksi(h.jenis == 0 ? JENIS_KELUAR : JENIS_MASUK, sisa, kategoriId, dompet,
            (h.jenis == 0 ? "Pelunasan hutang: " : "Pelunasan piutang: ") + h.nama);
        getWritableDatabase().execSQL("UPDATE hutang SET terbayar = nominal WHERE id=?", new Object[]{id});
        return sisa;
    }

    public void hapusHutang(long id) {
        getWritableDatabase().delete("hutang", "id=?", new String[]{String.valueOf(id)});
    }

    // ===== Tagihan rutin =====

    public List<Tagihan> semuaTagihan() {
        List<Tagihan> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id, nama, nominal, hari_ke, terakhir_dicatat, dompet_id FROM tagihan ORDER BY hari_ke", null);
        try {
            while (c.moveToNext()) {
                out.add(new Tagihan(c.getLong(0), c.getString(1), c.getLong(2), c.getInt(3), c.getLong(4), c.getLong(5)));
            }
        } finally {
            c.close();
        }
        return out;
    }

    public Tagihan tagihanById(long id) {
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id, nama, nominal, hari_ke, terakhir_dicatat, dompet_id FROM tagihan WHERE id=?",
            new String[]{String.valueOf(id)});
        try {
            if (c.moveToFirst()) {
                return new Tagihan(c.getLong(0), c.getString(1), c.getLong(2), c.getInt(3), c.getLong(4), c.getLong(5));
            }
        } finally {
            c.close();
        }
        return null;
    }

    public long tambahTagihan(String nama, long nominal, int hariKe, long dompetId) {
        ContentValues cv = new ContentValues();
        cv.put("nama", nama);
        cv.put("nominal", nominal);
        cv.put("hari_ke", hariKe);
        cv.put("terakhir_dicatat", 0);
        cv.put("dompet_id", dompetId);
        return getWritableDatabase().insert("tagihan", null, cv);
    }

    public long kategoriTagihanId() {
        long id = cariKategoriId("Tagihan", JENIS_KELUAR);
        return id > 0 ? id : tambahKategori("Tagihan", "🧾", JENIS_KELUAR);
    }

    public long kategoriCicilanId() {
        long id = cariKategoriId("Cicilan", JENIS_KELUAR);
        return id > 0 ? id : tambahKategori("Cicilan", "💳", JENIS_KELUAR);
    }

    /** Catat pembayaran tagihan bulanan: potong dompet default & simpan transaksi. */
    public boolean catatTagihan(long id, long kategoriId) {
        Tagihan t = tagihanById(id);
        if (t == null || t.nominal <= 0) return false;
        long dompet = t.dompetId > 0 ? t.dompetId : dompetPertamaId();
        if (dompet <= 0 || saldoDompetById(dompet) < t.nominal) return false;
        tambahTransaksi(JENIS_KELUAR, t.nominal, kategoriId, dompet, "Tagihan: " + t.nama);
        tandaiTagihanTercatat(id);
        return true;
    }

    public void tandaiTagihanTercatat(long id) {
        ContentValues cv = new ContentValues();
        cv.put("terakhir_dicatat", System.currentTimeMillis());
        getWritableDatabase().update("tagihan", cv, "id=?", new String[]{String.valueOf(id)});
    }

    public void hapusTagihan(long id) {
        getWritableDatabase().delete("tagihan", "id=?", new String[]{String.valueOf(id)});
    }

    // ===== Target tabungan =====

    public List<Target> semuaTarget() {
        List<Target> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id, nama, ikon, nominal_target, terkumpul, selesai, dompet_id FROM target ORDER BY selesai, id DESC", null);
        try {
            while (c.moveToNext()) {
                out.add(new Target(c.getLong(0), c.getString(1), c.getString(2),
                    c.getLong(3), c.getLong(4), c.getInt(5), c.getLong(6)));
            }
        } finally {
            c.close();
        }
        return out;
    }

    public Target targetById(long id) {
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id, nama, ikon, nominal_target, terkumpul, selesai, dompet_id FROM target WHERE id=?",
            new String[]{String.valueOf(id)});
        try {
            if (c.moveToFirst()) {
                return new Target(c.getLong(0), c.getString(1), c.getString(2),
                    c.getLong(3), c.getLong(4), c.getInt(5), c.getLong(6));
            }
        } finally {
            c.close();
        }
        return null;
    }

    /** Target tabungan otomatis mendapat dompet sendiri ("Tabungan · nama"). */
    public long tambahTarget(String nama, String ikon, long nominalTarget) {
        long dompet = tambahDompetUnik("Tabungan · " + nama, 0);
        ContentValues cv = new ContentValues();
        cv.put("nama", nama);
        cv.put("ikon", ikon);
        cv.put("nominal_target", nominalTarget);
        cv.put("terkumpul", 0);
        cv.put("selesai", 0);
        cv.put("dompet_id", dompet);
        return getWritableDatabase().insert("target", null, cv);
    }

    private void ubahDompetTarget(long id, long dompetId) {
        ContentValues cv = new ContentValues();
        cv.put("dompet_id", dompetId);
        getWritableDatabase().update("target", cv, "id=?", new String[]{String.valueOf(id)});
    }

    /** Setor tabungan: pindahkan uang dari dompet sumber ke dompet target.
     *  @return nominal yang benar-benar disetor (dibatasi sisa target), 0 bila gagal. */
    public long setorTarget(long id, long jumlah, long sumberDompetId) {
        Target t = targetById(id);
        if (t == null || jumlah <= 0) return 0;
        long sisa = t.nominalTarget - t.terkumpul;
        if (sisa <= 0) return 0;
        long n = Math.min(jumlah, sisa);

        long tujuan = t.dompetId;
        if (tujuan <= 0 || dompetById(tujuan).id <= 0) {
            tujuan = tambahDompetUnik("Tabungan · " + t.nama, 0);
            if (tujuan <= 0) return 0;
            ubahDompetTarget(id, tujuan);
        }
        if (sumberDompetId <= 0 || sumberDompetId == tujuan) return 0;
        if (!transferDana(sumberDompetId, tujuan, n, "Setor tabungan: " + t.nama)) return 0;

        getWritableDatabase().execSQL(
            "UPDATE target SET terkumpul = MIN(terkumpul + ?, nominal_target), selesai = (terkumpul + ? >= nominal_target) WHERE id=?",
            new Object[]{n, n, id});
        return n;
    }

    public void hapusTarget(long id) {
        getWritableDatabase().delete("target", "id=?", new String[]{String.valueOf(id)});
    }

    // ===== Kelola dompet & kategori =====

    public long tambahDompet(String nama, long saldoAwal) {
        long ada = cariDompetId(nama);
        if (ada > 0) return ada;
        ContentValues cv = new ContentValues();
        cv.put("nama", nama);
        cv.put("saldo_awal", saldoAwal);
        cv.put("usaha_id", 0);
        return getWritableDatabase().insert("dompet", null, cv);
    }

    /** Selalu buat dompet baru; bila nama sudah dipakai, beri akhiran angka. */
    public long tambahDompetUnik(String nama, long saldoAwal) {
        String dasar = nama == null || nama.trim().isEmpty() ? "Dompet" : nama.trim();
        String kandidat = dasar;
        int n = 2;
        while (cariDompetId(kandidat) > 0) {
            kandidat = dasar + " " + n;
            n++;
        }
        ContentValues cv = new ContentValues();
        cv.put("nama", kandidat);
        cv.put("saldo_awal", saldoAwal);
        cv.put("usaha_id", 0);
        return getWritableDatabase().insert("dompet", null, cv);
    }

    public long tambahDompetUsaha(String nama, long saldoAwal) {
        ContentValues cv = new ContentValues();
        cv.put("nama", nama);
        cv.put("saldo_awal", saldoAwal);
        cv.put("usaha_id", 1);
        return getWritableDatabase().insert("dompet", null, cv);
    }

    /** id dompet bernama sama (abaikan spasi/besar-kecil); 0 bila tak ada. */
    public long cariDompetId(String nama) {
        if (nama == null) return 0;
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id FROM dompet WHERE LOWER(TRIM(nama))=LOWER(TRIM(?)) AND usaha_id=0 ORDER BY id LIMIT 1",
            new String[]{nama});
        try { if (c.moveToFirst()) return c.getLong(0); } finally { c.close(); }
        return 0;
    }

    public long cariDompetUsahaId(String nama) {
        if (nama == null) return 0;
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id FROM dompet WHERE LOWER(TRIM(nama))=LOWER(TRIM(?)) AND usaha_id>0 ORDER BY id LIMIT 1",
            new String[]{nama});
        try { if (c.moveToFirst()) return c.getLong(0); } finally { c.close(); }
        return 0;
    }

    public void ubahDompet(long id, String nama, long saldoAwal) {
        ContentValues cv = new ContentValues();
        cv.put("nama", nama);
        cv.put("saldo_awal", saldoAwal);
        getWritableDatabase().update("dompet", cv, "id=?", new String[]{String.valueOf(id)});
    }

    public void hapusDompet(long id) {
        getWritableDatabase().delete("dompet", "id=?", new String[]{String.valueOf(id)});
    }

    public long tambahKategori(String nama, String ikon, int jenis) {
        long ada = cariKategoriId(nama, jenis);
        if (ada > 0) return ada;
        ContentValues cv = new ContentValues();
        cv.put("nama", nama);
        cv.put("ikon", ikon);
        cv.put("jenis", jenis);
        cv.put("usaha_id", 0);
        cv.put("kelompok", "umum");
        return getWritableDatabase().insert("kategori", null, cv);
    }

    public long tambahKategoriUsaha(String nama, String ikon, int jenis, String kelompok) {
        long ada = cariKategoriUsahaId(nama, jenis);
        if (ada > 0) return ada;
        ContentValues cv = new ContentValues();
        cv.put("nama", nama);
        cv.put("ikon", ikon);
        cv.put("jenis", jenis);
        cv.put("usaha_id", 1);
        cv.put("kelompok", kelompok == null ? "umum" : kelompok);
        return getWritableDatabase().insert("kategori", null, cv);
    }

    /** id kategori bernama+jenis sama (abaikan spasi/besar-kecil); 0 bila tak ada. */
    public long cariKategoriId(String nama, int jenis) {
        if (nama == null) return 0;
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id FROM kategori WHERE LOWER(TRIM(nama))=LOWER(TRIM(?)) AND jenis=? AND usaha_id=0 ORDER BY id LIMIT 1",
            new String[]{nama, String.valueOf(jenis)});
        try { if (c.moveToFirst()) return c.getLong(0); } finally { c.close(); }
        return 0;
    }

    public long cariKategoriUsahaId(String nama, int jenis) {
        if (nama == null) return 0;
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id FROM kategori WHERE LOWER(TRIM(nama))=LOWER(TRIM(?)) AND jenis=? AND usaha_id>0 ORDER BY id LIMIT 1",
            new String[]{nama, String.valueOf(jenis)});
        try { if (c.moveToFirst()) return c.getLong(0); } finally { c.close(); }
        return 0;
    }

    public void ubahKategori(long id, String nama, String ikon) {
        ContentValues cv = new ContentValues();
        cv.put("nama", nama);
        cv.put("ikon", ikon);
        getWritableDatabase().update("kategori", cv, "id=?", new String[]{String.valueOf(id)});
    }

    public void hapusKategori(long id) {
        getWritableDatabase().delete("kategori", "id=?", new String[]{String.valueOf(id)});
    }

    // ===== Tagihan rutin / cicilan (target + periode + bayar) =====

    public List<Rutin> semuaRutin() {
        List<Rutin> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id, nama, target, periode, per_periode, terkumpul, selesai, dompet_id FROM rutin ORDER BY selesai, id DESC", null);
        try {
            while (c.moveToNext()) {
                out.add(new Rutin(c.getLong(0), c.getString(1), c.getLong(2), c.getInt(3),
                    c.getLong(4), c.getLong(5), c.getInt(6), c.getLong(7)));
            }
        } finally {
            c.close();
        }
        return out;
    }

    public Rutin rutinById(long id) {
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id, nama, target, periode, per_periode, terkumpul, selesai, dompet_id FROM rutin WHERE id=?",
            new String[]{String.valueOf(id)});
        try {
            if (c.moveToFirst()) {
                return new Rutin(c.getLong(0), c.getString(1), c.getLong(2), c.getInt(3),
                    c.getLong(4), c.getLong(5), c.getInt(6), c.getLong(7));
            }
        } finally {
            c.close();
        }
        return null;
    }

    public long tambahRutin(String nama, long target, int periode, long perPeriode, long dompetId) {
        ContentValues cv = new ContentValues();
        cv.put("nama", nama);
        cv.put("target", target);
        cv.put("periode", periode);
        cv.put("per_periode", perPeriode);
        cv.put("terkumpul", 0);
        cv.put("mulai", System.currentTimeMillis());
        cv.put("selesai", 0);
        cv.put("dompet_id", dompetId);
        return getWritableDatabase().insert("rutin", null, cv);
    }

    /** Bayar cicilan: potong dompet default, catat pengeluaran, tambah progres.
     *  @return nominal yang dibayar (dibatasi sisa target), 0 bila gagal. */
    public long bayarRutin(long id, long jumlah, long kategoriId) {
        Rutin r = rutinById(id);
        if (r == null || jumlah <= 0) return 0;
        long sisa = r.target - r.terkumpul;
        if (sisa <= 0) return 0;
        long n = Math.min(jumlah, sisa);
        long dompet = r.dompetId > 0 ? r.dompetId : dompetPertamaId();
        if (dompet <= 0 || saldoDompetById(dompet) < n) return 0;
        tambahTransaksi(JENIS_KELUAR, n, kategoriId, dompet, "Cicilan: " + r.nama);
        getWritableDatabase().execSQL(
            "UPDATE rutin SET terkumpul = MIN(terkumpul + ?, target), selesai = (terkumpul + ? >= target) WHERE id=?",
            new Object[]{n, n, id});
        return n;
    }

    public void hapusRutin(long id) {
        getWritableDatabase().delete("rutin", "id=?", new String[]{String.valueOf(id)});
    }

    /** Pengeluaran terbaru (jenis keluar), untuk daftar di widget. */
    public List<Transaksi> pengeluaranTerbaru(int limit) {
        return queryTransaksi(
            "SELECT * FROM transaksi WHERE jenis=0 AND usaha_id=0 ORDER BY waktu DESC, id DESC LIMIT " + Math.max(1, limit), null);
    }
}
