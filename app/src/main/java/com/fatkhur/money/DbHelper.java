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
    private static final int DB_VERSION = 3;

    public static final int JENIS_KELUAR = 0;
    public static final int JENIS_MASUK = 1;

    private static DbHelper instance;

    public static synchronized DbHelper get(Context ctx) {
        if (instance == null) instance = new DbHelper(ctx.getApplicationContext());
        return instance;
    }

    private DbHelper(Context ctx) {
        super(ctx, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS kategori(id INTEGER PRIMARY KEY AUTOINCREMENT, nama TEXT NOT NULL, ikon TEXT NOT NULL, jenis INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS dompet(id INTEGER PRIMARY KEY AUTOINCREMENT, nama TEXT NOT NULL, saldo_awal INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS transaksi(id INTEGER PRIMARY KEY AUTOINCREMENT, jenis INTEGER NOT NULL, nominal INTEGER NOT NULL, kategori_id INTEGER NOT NULL, dompet_id INTEGER NOT NULL, keterangan TEXT, waktu INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS budget(id INTEGER PRIMARY KEY AUTOINCREMENT, kategori_id INTEGER NOT NULL, batas INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS hutang(id INTEGER PRIMARY KEY AUTOINCREMENT, jenis INTEGER NOT NULL, nama TEXT NOT NULL, nominal INTEGER NOT NULL, terbayar INTEGER NOT NULL DEFAULT 0, keterangan TEXT, jatuh_tempo INTEGER NOT NULL DEFAULT 0, waktu INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS tagihan(id INTEGER PRIMARY KEY AUTOINCREMENT, nama TEXT NOT NULL, nominal INTEGER NOT NULL, hari_ke INTEGER NOT NULL, terakhir_dicatat INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS target(id INTEGER PRIMARY KEY AUTOINCREMENT, nama TEXT NOT NULL, ikon TEXT NOT NULL DEFAULT '🎯', nominal_target INTEGER NOT NULL, terkumpul INTEGER NOT NULL DEFAULT 0, selesai INTEGER NOT NULL DEFAULT 0)");

        if (hitung(db, "kategori") == 0) seedKategori(db);
        if (hitung(db, "dompet") == 0) seedDompet(db);
        perbaikiKolom(db);
        bersihkanDuplikat(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
        onCreate(db);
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
    }

    /** Hapus duplikat kategori/dompet lama; pindahkan transaksi ke yang pertama. */
    private void bersihkanDuplikat(SQLiteDatabase db) {
        // arahkan transaksi ke kategori/dompet ber-id terkecil dengan nama sama (SEBELUM hapus duplikat)
        db.execSQL("UPDATE transaksi SET kategori_id=(SELECT MIN(k.id) FROM kategori k WHERE k.nama=(SELECT nama FROM kategori WHERE id=transaksi.kategori_id) AND k.jenis=transaksi.jenis)");
        db.execSQL("UPDATE transaksi SET dompet_id=(SELECT MIN(d.id) FROM dompet d WHERE d.nama=(SELECT nama FROM dompet WHERE id=transaksi.dompet_id))");
        db.execSQL("UPDATE budget SET kategori_id=(SELECT MIN(k.id) FROM kategori k WHERE k.nama=(SELECT nama FROM kategori WHERE id=budget.kategori_id) AND k.jenis=0)");
        // lalu hapus duplikatnya
        db.execSQL("DELETE FROM kategori WHERE id NOT IN (SELECT MIN(id) FROM kategori GROUP BY nama, jenis)");
        db.execSQL("DELETE FROM dompet WHERE id NOT IN (SELECT MIN(id) FROM dompet GROUP BY nama)");
        db.execSQL("DELETE FROM budget WHERE kategori_id NOT IN (SELECT id FROM kategori)");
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
            db.insert("kategori", null, cv);
        }
    }

    private void seedDompet(SQLiteDatabase db) {
        String[][] d = {{"Tunai", "0"}, {"Bank", "0"}, {"E-Wallet", "0"}};
        for (String[] row : d) {
            ContentValues cv = new ContentValues();
            cv.put("nama", row[0]);
            cv.put("saldo_awal", Long.parseLong(row[1]));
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
        return queryTransaksi("SELECT * FROM transaksi ORDER BY waktu DESC, id DESC LIMIT 200", null);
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

    public long saldoDompet(Dompet d) {
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT COALESCE(SUM(CASE WHEN jenis=1 THEN nominal ELSE -nominal END),0) FROM transaksi WHERE dompet_id=?",
            new String[]{String.valueOf(d.id)});
        long delta = 0;
        try { if (c.moveToFirst()) delta = c.getLong(0); } finally { c.close(); }
        return d.saldoAwal + delta;
    }

    /** index 0 = masuk, 1 = keluar, bulan berjalan. */
    public long[] totalBulanIni() {
        long[] out = new long[2];
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT jenis, COALESCE(SUM(nominal),0) FROM transaksi WHERE waktu>=? GROUP BY jenis",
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
            "SELECT jenis, COALESCE(SUM(nominal),0) FROM transaksi WHERE waktu>=? AND waktu<? GROUP BY jenis",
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
            "SELECT COALESCE(SUM(nominal),0) FROM transaksi WHERE jenis=0 AND waktu>=? AND waktu<?",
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
            "SELECT id, nama, ikon, jenis FROM kategori WHERE jenis=? ORDER BY id",
            new String[]{String.valueOf(jenis)});
        try {
            while (c.moveToNext()) out.add(new Kategori(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3)));
        } finally {
            c.close();
        }
        return out;
    }

    public Kategori kategoriById(long id) {
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id, nama, ikon, jenis FROM kategori WHERE id=?",
            new String[]{String.valueOf(id)});
        try {
            if (c.moveToFirst()) return new Kategori(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3));
        } finally {
            c.close();
        }
        return new Kategori(0, "?", "❓", 0);
    }

    // ===== Dompet =====

    public List<Dompet> semuaDompet() {
        List<Dompet> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery("SELECT id, nama, saldo_awal FROM dompet ORDER BY id", null);
        try {
            while (c.moveToNext()) out.add(new Dompet(c.getLong(0), c.getString(1), c.getLong(2)));
        } finally {
            c.close();
        }
        return out;
    }

    public Dompet dompetById(long id) {
        Cursor c = getReadableDatabase().rawQuery("SELECT id, nama, saldo_awal FROM dompet WHERE id=?",
            new String[]{String.valueOf(id)});
        try {
            if (c.moveToFirst()) return new Dompet(c.getLong(0), c.getString(1), c.getLong(2));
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
            "SELECT kategori_id, COALESCE(SUM(nominal),0) FROM transaksi WHERE jenis=0 AND waktu>=? GROUP BY kategori_id",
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
            "SELECT id, jenis, nama, nominal, terbayar, keterangan, jatuh_tempo, waktu FROM hutang ORDER BY waktu DESC", null);
        try {
            while (c.moveToNext()) {
                out.add(new Hutang(c.getLong(0), c.getInt(1), c.getString(2), c.getLong(3),
                    c.getLong(4), c.getString(5), c.getLong(6), c.getLong(7)));
            }
        } finally {
            c.close();
        }
        return out;
    }

    public long tambahHutang(int jenis, String nama, long nominal, String keterangan, long jatuhTempo) {
        ContentValues cv = new ContentValues();
        cv.put("jenis", jenis);
        cv.put("nama", nama);
        cv.put("nominal", nominal);
        cv.put("terbayar", 0);
        cv.put("keterangan", keterangan == null ? "" : keterangan);
        cv.put("jatuh_tempo", jatuhTempo);
        cv.put("waktu", System.currentTimeMillis());
        return getWritableDatabase().insert("hutang", null, cv);
    }

    public void bayarHutang(long id, long jumlah) {
        getWritableDatabase().execSQL("UPDATE hutang SET terbayar = MIN(terbayar + ?, nominal) WHERE id=?",
            new Object[]{jumlah, id});
    }

    public void hapusHutang(long id) {
        getWritableDatabase().delete("hutang", "id=?", new String[]{String.valueOf(id)});
    }

    // ===== Tagihan rutin =====

    public List<Tagihan> semuaTagihan() {
        List<Tagihan> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT id, nama, nominal, hari_ke, terakhir_dicatat FROM tagihan ORDER BY hari_ke", null);
        try {
            while (c.moveToNext()) {
                out.add(new Tagihan(c.getLong(0), c.getString(1), c.getLong(2), c.getInt(3), c.getLong(4)));
            }
        } finally {
            c.close();
        }
        return out;
    }

    public long tambahTagihan(String nama, long nominal, int hariKe) {
        ContentValues cv = new ContentValues();
        cv.put("nama", nama);
        cv.put("nominal", nominal);
        cv.put("hari_ke", hariKe);
        cv.put("terakhir_dicatat", 0);
        return getWritableDatabase().insert("tagihan", null, cv);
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
            "SELECT id, nama, ikon, nominal_target, terkumpul, selesai FROM target ORDER BY selesai, id DESC", null);
        try {
            while (c.moveToNext()) {
                out.add(new Target(c.getLong(0), c.getString(1), c.getString(2),
                    c.getLong(3), c.getLong(4), c.getInt(5)));
            }
        } finally {
            c.close();
        }
        return out;
    }

    public long tambahTarget(String nama, String ikon, long nominalTarget) {
        ContentValues cv = new ContentValues();
        cv.put("nama", nama);
        cv.put("ikon", ikon);
        cv.put("nominal_target", nominalTarget);
        cv.put("terkumpul", 0);
        cv.put("selesai", 0);
        return getWritableDatabase().insert("target", null, cv);
    }

    public void setorTarget(long id, long jumlah) {
        getWritableDatabase().execSQL(
            "UPDATE target SET terkumpul = MIN(terkumpul + ?, nominal_target), selesai = (terkumpul + ? >= nominal_target) WHERE id=?",
            new Object[]{jumlah, jumlah, id});
    }

    public void hapusTarget(long id) {
        getWritableDatabase().delete("target", "id=?", new String[]{String.valueOf(id)});
    }

    // ===== Kelola dompet & kategori =====

    public long tambahDompet(String nama, long saldoAwal) {
        ContentValues cv = new ContentValues();
        cv.put("nama", nama);
        cv.put("saldo_awal", saldoAwal);
        return getWritableDatabase().insert("dompet", null, cv);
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
        ContentValues cv = new ContentValues();
        cv.put("nama", nama);
        cv.put("ikon", ikon);
        cv.put("jenis", jenis);
        return getWritableDatabase().insert("kategori", null, cv);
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
}
