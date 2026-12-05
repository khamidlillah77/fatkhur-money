package com.fatkhur.money;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import com.fatkhur.money.bisnis.BisnisRepository;
import com.fatkhur.money.bisnis.ModelBisnis;
import com.fatkhur.money.widget.WidgetUpdater;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Export CSV semua transaksi via SAF (buka di Excel/Spreadsheet). */
public final class ExportHelper {

    public static final int REQ_BIZ_JSON = 9101;
    public static final int REQ_FULL_BACKUP = 9102;
    public static final int REQ_FULL_RESTORE = 9103;

    private ExportHelper() { }

    public static void exportCsv(Context ctx) {
        Activity a = ctx instanceof Activity ? (Activity) ctx : null;
        if (a == null || a.isFinishing()) return;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/csv");
        i.putExtra(Intent.EXTRA_TITLE, "harta-manager.csv");
        a.startActivityForResult(i, 9001);
    }

    /** Dipanggil dari activity saat onActivityResult 9001. */
    public static void tulisCsv(Context ctx, Uri uri) {
        DbHelper db = DbHelper.get(ctx);
        StringBuilder sb = new StringBuilder("tanggal;jenis;kategori;dompet;keterangan;nominal\n");
        String[] jenis = {"keluar", "masuk"};
        for (Transaksi t : db.semuaTransaksi()) {
            sb.append(Util.tanggal(t.waktu).replace(';', ',')).append(';')
                .append(jenis[t.jenis]).append(';')
                .append(db.kategoriById(t.kategoriId).nama.replace(';', ',')).append(';')
                .append(db.dompetById(t.dompetId).nama.replace(';', ',')).append(';')
                .append('"').append(t.keterangan.replace("\"", "'")).append('"').append(';')
                .append(t.nominal).append('\n');
        }
        try (OutputStream os = ctx.getContentResolver().openOutputStream(uri)) {
            os.write(sb.toString().getBytes("UTF-8"));
            android.widget.Toast.makeText(ctx, "CSV tersimpan", android.widget.Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            android.widget.Toast.makeText(ctx, "Gagal menulis CSV", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    // ===== Backup JSON =====

    public static void backup(Context ctx) {
        Activity a = ctx instanceof Activity ? (Activity) ctx : null;
        if (a == null || a.isFinishing()) return;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "harta-manager-backup.json");
        a.startActivityForResult(i, 9002);
    }

    public static void restore(Context ctx) {
        Activity a = ctx instanceof Activity ? (Activity) ctx : null;
        if (a == null || a.isFinishing()) return;
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("application/json");
        a.startActivityForResult(Intent.createChooser(i, "Pilih file backup"), 9003);
    }

    public static void tulisBackup(Context ctx, Uri uri) {
        DbHelper db = DbHelper.get(ctx);
        StringBuilder sb = new StringBuilder("{\"transaksi\":[");
        boolean pertama = true;
        for (Transaksi t : db.semuaTransaksi()) {
            if (!pertama) sb.append(',');
            pertama = false;
            sb.append("{\"jenis\":").append(t.jenis)
                .append(",\"nominal\":").append(t.nominal)
                .append(",\"kategori\":\"").append(db.kategoriById(t.kategoriId).nama).append('"')
                .append(",\"ikon\":\"").append(db.kategoriById(t.kategoriId).ikon).append('"')
                .append(",\"dompet\":\"").append(db.dompetById(t.dompetId).nama).append('"')
                .append(",\"keterangan\":\"").append(t.keterangan.replace("\"", "'")).append('"')
                .append(",\"waktu\":").append(t.waktu).append('}');
        }
        sb.append("]}");
        try (OutputStream os = ctx.getContentResolver().openOutputStream(uri)) {
            os.write(sb.toString().getBytes("UTF-8"));
            android.widget.Toast.makeText(ctx, "Backup tersimpan", android.widget.Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            android.widget.Toast.makeText(ctx, "Gagal backup", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    /** Restore: cocokkan kategori/dompet by nama, buat kalau belum ada. */
    public static void bacaBackup(Context ctx, Uri uri) {
        try {
            StringBuilder sb = new StringBuilder();
            try (InputStream is = ctx.getContentResolver().openInputStream(uri);
                 BufferedReader r = new BufferedReader(new InputStreamReader(is, "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
            org.json.JSONObject root = new org.json.JSONObject(sb.toString());
            org.json.JSONArray arr = root.getJSONArray("transaksi");
            DbHelper db = DbHelper.get(ctx);
            int n = 0;
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.getJSONObject(i);
                long katId = cariBuatKategori(db, o.getString("kategori"), o.getString("ikon"), o.getInt("jenis"));
                long dpId = cariBuatDompet(db, o.getString("dompet"));
                db.tambahTransaksi(o.getInt("jenis"), o.getLong("nominal"), katId, dpId, o.optString("keterangan", ""));
                n++;
            }
            WidgetUpdater.updateAll(ctx);
            android.widget.Toast.makeText(ctx, "Restore " + n + " transaksi", android.widget.Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            android.widget.Toast.makeText(ctx, "Backup tidak valid", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private static long cariBuatKategori(DbHelper db, String nama, String ikon, int jenis) {
        long ada = db.cariKategoriId(nama, jenis);
        if (ada > 0) return ada;
        return db.tambahKategori(nama, ikon, jenis);
    }

    private static long cariBuatDompet(DbHelper db, String nama) {
        long ada = db.cariDompetId(nama);
        if (ada > 0) return ada;
        return db.tambahDompet(nama, 0);
    }

    // ===== Backup lengkap + export bisnis =====

    public static void exportBisnis(Context ctx) {
        Activity a = ctx instanceof Activity ? (Activity) ctx : null;
        if (a == null || a.isFinishing()) return;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "harta-manager-bisnis.json");
        a.startActivityForResult(i, REQ_BIZ_JSON);
    }

    public static void backupLengkap(Context ctx) {
        Activity a = ctx instanceof Activity ? (Activity) ctx : null;
        if (a == null || a.isFinishing()) return;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/octet-stream");
        i.putExtra(Intent.EXTRA_TITLE, "harta-manager-lengkap.db");
        a.startActivityForResult(i, REQ_FULL_BACKUP);
    }

    public static void restoreLengkap(Context ctx) {
        Activity a = ctx instanceof Activity ? (Activity) ctx : null;
        if (a == null || a.isFinishing()) return;
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("*/*");
        a.startActivityForResult(Intent.createChooser(i, "Pilih file backup .db"), REQ_FULL_RESTORE);
    }

    public static void tulisBisnis(Context ctx, Uri uri) {
        try {
            BisnisRepository repo = new BisnisRepository(ctx);
            JSONObject root = new JSONObject();
            ModelBisnis.Ringkasan r = repo.ringkasan();
            JSONObject ring = new JSONObject();
            ring.put("kas", r.kas);
            ring.put("nilaiStok", r.nilaiStok);
            ring.put("piutang", r.piutang);
            ring.put("utang", r.utang);
            ring.put("modalDisetor", r.modalDisetor);
            ring.put("prive", r.prive);
            ring.put("penjualanHariIni", r.penjualanHariIni);
            ring.put("penjualanBulanIni", r.penjualanBulanIni);
            ring.put("labaKotorBulanIni", r.labaKotorBulanIni);
            ring.put("labaBersihBulanIni", r.labaBersihBulanIni);
            ring.put("arusKasBulanIni", r.arusKasBulanIni);
            ring.put("asetBersih", r.asetBersih);
            root.put("ringkasan", ring);

            JSONArray stok = new JSONArray();
            for (ModelBisnis.StokBaris s : repo.stok()) {
                JSONObject o = new JSONObject();
                o.put("produk", s.produkNama);
                o.put("varian", s.varianNama);
                o.put("satuan", s.satuan);
                o.put("qty", s.qty);
                o.put("nilai", s.nilai);
                stok.put(o);
            }
            root.put("stok", stok);

            JSONArray jual = new JSONArray();
            for (ModelBisnis.Penjualan p : repo.penjualanTerbaru(500)) {
                JSONObject o = new JSONObject();
                o.put("nomor", p.nomor);
                o.put("pelanggan", p.pelangganNama);
                o.put("tanggal", p.tanggal);
                o.put("total", p.total);
                o.put("dibayar", p.dibayar);
                o.put("void", p.voided);
                jual.put(o);
            }
            root.put("penjualan", jual);

            JSONArray beli = new JSONArray();
            for (ModelBisnis.Pembelian p : repo.pembelianTerbaru(500)) {
                JSONObject o = new JSONObject();
                o.put("nomor", p.nomor);
                o.put("supplier", p.supplierNama);
                o.put("tanggal", p.tanggal);
                o.put("total", p.total);
                o.put("dibayar", p.dibayar);
                o.put("void", p.voided);
                beli.put(o);
            }
            root.put("pembelian", beli);

            JSONArray pelanggan = new JSONArray();
            for (ModelBisnis.Pelanggan p : repo.semuaPelanggan()) {
                JSONObject o = new JSONObject();
                o.put("nama", p.nama);
                o.put("telepon", p.telepon);
                o.put("catatan", p.catatan);
                pelanggan.put(o);
            }
            root.put("pelanggan", pelanggan);

            JSONArray supplier = new JSONArray();
            for (ModelBisnis.Supplier s : repo.semuaSupplier()) {
                JSONObject o = new JSONObject();
                o.put("nama", s.nama);
                o.put("telepon", s.telepon);
                o.put("catatan", s.catatan);
                supplier.put(o);
            }
            root.put("supplier", supplier);

            try (OutputStream os = ctx.getContentResolver().openOutputStream(uri)) {
                os.write(root.toString(2).getBytes("UTF-8"));
            }
            android.widget.Toast.makeText(ctx, "Export bisnis tersimpan", android.widget.Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            android.widget.Toast.makeText(ctx, "Gagal export bisnis", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    public static void tulisBackupLengkap(Context ctx, Uri uri) {
        try {
            DbHelper db = DbHelper.get(ctx);
            android.database.Cursor c = db.db().rawQuery("PRAGMA wal_checkpoint(FULL)", null);
            try { c.moveToFirst(); } finally { c.close(); }
            File file = ctx.getDatabasePath("fatkhur_money.db");
            try (InputStream is = new FileInputStream(file);
                 OutputStream os = ctx.getContentResolver().openOutputStream(uri)) {
                copy(is, os);
            }
            android.widget.Toast.makeText(ctx, "Backup lengkap tersimpan", android.widget.Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            android.widget.Toast.makeText(ctx, "Gagal backup lengkap", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    public static void bacaBackupLengkap(Context ctx, Uri uri) {
        File temp = new File(ctx.getCacheDir(), "restore-harta-manager.db");
        try (InputStream is = ctx.getContentResolver().openInputStream(uri);
             OutputStream os = new FileOutputStream(temp)) {
            copy(is, os);
        } catch (Exception e) {
            android.widget.Toast.makeText(ctx, "File backup tidak valid", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }

        try (InputStream cek = new FileInputStream(temp)) {
            byte[] head = new byte[16];
            int n = cek.read(head);
            String sig = n == 16 ? new String(head, StandardCharsets.ISO_8859_1) : "";
            if (!sig.startsWith("SQLite format 3")) {
                temp.delete();
                android.widget.Toast.makeText(ctx, "File bukan database Harta Manager", android.widget.Toast.LENGTH_LONG).show();
                return;
            }
        } catch (Exception e) {
            temp.delete();
            android.widget.Toast.makeText(ctx, "File backup tidak valid", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            android.database.sqlite.SQLiteDatabase cekDb =
                android.database.sqlite.SQLiteDatabase.openDatabase(temp.getPath(), null,
                    android.database.sqlite.SQLiteDatabase.OPEN_READONLY);
            int tabel = 0;
            android.database.Cursor c = cekDb.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table' AND name IN ('dompet','transaksi')", null);
            try { while (c.moveToNext()) tabel++; } finally { c.close(); }
            cekDb.close();
            if (tabel < 2) {
                temp.delete();
                android.widget.Toast.makeText(ctx, "File bukan backup Harta Manager", android.widget.Toast.LENGTH_LONG).show();
                return;
            }
        } catch (Exception e) {
            temp.delete();
            android.widget.Toast.makeText(ctx, "File backup tidak valid", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            DbHelper.tutup();
            File target = ctx.getDatabasePath("fatkhur_money.db");
            try (InputStream is = new FileInputStream(temp);
                 OutputStream os = new FileOutputStream(target)) {
                copy(is, os);
            }
            new File(target.getPath() + "-wal").delete();
            new File(target.getPath() + "-shm").delete();
            temp.delete();

            android.widget.Toast.makeText(ctx, "Restore berhasil. Membuka ulang…", android.widget.Toast.LENGTH_LONG).show();
            Intent i = new Intent(ctx, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            ctx.startActivity(i);
            if (ctx instanceof Activity) ((Activity) ctx).finishAffinity();
        } catch (Exception e) {
            DbHelper.get(ctx);
            android.widget.Toast.makeText(ctx, "Gagal restore: " + e.getMessage(), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private static void copy(InputStream is, OutputStream os) throws IOException {
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
    }
}
