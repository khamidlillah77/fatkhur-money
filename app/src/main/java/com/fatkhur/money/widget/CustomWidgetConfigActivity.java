package com.fatkhur.money.widget;

import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.fatkhur.money.Budget;
import com.fatkhur.money.DbHelper;
import com.fatkhur.money.Kategori;
import com.fatkhur.money.R;
import com.fatkhur.money.Target;
import com.fatkhur.money.Util;

import java.util.List;

/** Konfigurasi widget kustom: budget bulanan atau target tabungan. */
public class CustomWidgetConfigActivity extends AppCompatActivity {

    private int appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private DbHelper db;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setResult(RESULT_CANCELED);
        Bundle ex = getIntent().getExtras();
        if (ex != null) {
            appWidgetId = ex.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        }
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return; }
        db = DbHelper.get(this);

        new AlertDialog.Builder(this)
            .setTitle("Tampilkan apa?")
            .setItems(new String[]{"📊 Budget bulanan kategori", "🎯 Target tabungan"}, (d, w) -> {
                if (w == 0) pilihBudget();
                else pilihTarget();
            })
            .setOnCancelListener(d -> finish())
            .show();
    }

    private void pilihBudget() {
        List<Kategori> kat = db.kategoriByJenis(DbHelper.JENIS_KELUAR);
        if (kat.isEmpty()) {
            Toast.makeText(this, "Belum ada kategori", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        String[] nama = new String[kat.size()];
        for (int i = 0; i < kat.size(); i++) nama[i] = kat.get(i).ikon + " " + kat.get(i).nama;
        new AlertDialog.Builder(this)
            .setTitle("Pilih kategori")
            .setItems(nama, (d, w) -> pastikanBudget(kat.get(w)))
            .setOnCancelListener(d -> finish())
            .show();
    }

    private void pastikanBudget(Kategori k) {
        for (Budget b : db.semuaBudget()) {
            if (b.kategoriId == k.id) { simpan(0, k.id); return; }
        }
        EditText et = new EditText(this);
        et.setHint("Batas per bulan, contoh 1000000");
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        new AlertDialog.Builder(this)
            .setTitle("Budget: " + k.ikon + " " + k.nama)
            .setView(et)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    long n = Long.parseLong(et.getText().toString().trim());
                    if (n <= 0) throw new NumberFormatException();
                    db.simpanBudget(k.id, n);
                    simpan(0, k.id);
                } catch (NumberFormatException e) {
                    Toast.makeText(this, "Nominal tidak valid", Toast.LENGTH_SHORT).show();
                    finish();
                }
            })
            .setNegativeButton("Batal", (d, w) -> finish())
            .setOnCancelListener(d -> finish())
            .show();
    }

    private void pilihTarget() {
        List<Target> l = db.semuaTarget();
        if (l.isEmpty()) {
            Toast.makeText(this, "Belum ada target tabungan", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        String[] nama = new String[l.size()];
        for (int i = 0; i < l.size(); i++) nama[i] = l.get(i).ikon + " " + l.get(i).nama;
        new AlertDialog.Builder(this)
            .setTitle("Pilih target")
            .setItems(nama, (d, w) -> simpan(1, l.get(w).id))
            .setOnCancelListener(d -> finish())
            .show();
    }

    private void simpan(int mode, long ref) {
        SharedPreferences sp = getSharedPreferences(CustomWidget.PREFS, MODE_PRIVATE);
        sp.edit().putInt(CustomWidget.keyMode(appWidgetId), mode)
            .putLong(CustomWidget.keyRef(appWidgetId), ref).apply();
        AppWidgetManager mgr = AppWidgetManager.getInstance(this);
        mgr.updateAppWidget(appWidgetId, CustomWidget.build(this, appWidgetId));
        Intent res = new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
        setResult(RESULT_OK, res);
        finish();
    }
}
