package com.fatkhur.money;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

public class DbHelper extends SQLiteOpenHelper {
    private static final String DB_NAME = "fatkhur_money.db";
    private static final int DB_VERSION = 1;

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
        db.execSQL("CREATE TABLE kategori(id INTEGER PRIMARY KEY AUTOINCREMENT, nama TEXT NOT NULL, ikon TEXT NOT NULL, jenis INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE dompet(id INTEGER PRIMARY KEY AUTOINCREMENT, nama TEXT NOT NULL, saldo_awal INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE transaksi(id INTEGER PRIMARY KEY AUTOINCREMENT, jenis INTEGER NOT NULL, nominal INTEGER NOT NULL, kategori_id INTEGER NOT NULL, dompet_id INTEGER NOT NULL, keterangan TEXT, waktu INTEGER NOT NULL)");

        seedKategori(db);
        seedDompet(db);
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

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
        // v1: belum ada migrasi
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

    /** Total saldo semua dompet: saldo awal + masuk - keluar. */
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

    /** Total masuk/keluar bulan berjalan. index 0 = masuk, 1 = keluar. */
    public long[] totalBulanIni() {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.DAY_OF_MONTH, 1);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        long awal = cal.getTimeInMillis();

        long[] out = new long[2];
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT jenis, COALESCE(SUM(nominal),0) FROM transaksi WHERE waktu>=? GROUP BY jenis",
            new String[]{String.valueOf(awal)});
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
}
