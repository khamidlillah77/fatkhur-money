package com.fatkhur.money;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import com.fatkhur.money.widget.WidgetUpdater;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;

/** Export CSV semua transaksi via SAF (buka di Excel/Spreadsheet). */
public final class ExportHelper {

    private ExportHelper() { }

    public static void exportCsv(Context ctx) {
        Activity a = ctx instanceof Activity ? (Activity) ctx : null;
        if (a == null || a.isFinishing()) return;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/csv");
        i.putExtra(Intent.EXTRA_TITLE, "fatkhur-money.csv");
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
        i.putExtra(Intent.EXTRA_TITLE, "fatkhur-money-backup.json");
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
        for (Kategori k : db.kategoriByJenis(jenis)) {
            if (k.nama.equals(nama)) return k.id;
        }
        android.content.ContentValues cv = new android.content.ContentValues();
        cv.put("nama", nama);
        cv.put("ikon", ikon);
        cv.put("jenis", jenis);
        return db.getWritableDatabase().insert("kategori", null, cv);
    }

    private static long cariBuatDompet(DbHelper db, String nama) {
        for (Dompet d : db.semuaDompet()) {
            if (d.nama.equals(nama)) return d.id;
        }
        android.content.ContentValues cv = new android.content.ContentValues();
        cv.put("nama", nama);
        cv.put("saldo_awal", 0);
        return db.getWritableDatabase().insert("dompet", null, cv);
    }
}
