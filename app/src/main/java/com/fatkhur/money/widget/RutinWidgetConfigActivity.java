package com.fatkhur.money.widget;

import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.fatkhur.money.DbHelper;
import com.fatkhur.money.Dompet;
import com.fatkhur.money.R;
import com.fatkhur.money.Rutin;
import com.fatkhur.money.Util;

import java.util.List;

/** Konfigurasi widget tagihan rutin: pilih atau buat tagihan. */
public class RutinWidgetConfigActivity extends AppCompatActivity {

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
        pilihRutin();
    }

    private void pilihRutin() {
        List<Rutin> list = db.semuaRutin();
        String[] nama = new String[list.size() + 1];
        for (int i = 0; i < list.size(); i++) {
            Rutin r = list.get(i);
            nama[i] = r.nama + " · " + Util.rupiah(r.terkumpul) + "/" + Util.rupiah(r.target);
        }
        nama[list.size()] = "＋ Tagihan rutin baru";
        new AlertDialog.Builder(this)
            .setTitle("Pilih tagihan rutin")
            .setItems(nama, (d, w) -> {
                if (w == list.size()) dialogBaru();
                else simpan(list.get(w).id);
            })
            .setOnCancelListener(d -> finish())
            .show();
    }

    private void dialogBaru() {
        View v = getLayoutInflater().inflate(R.layout.dialog_rutin, null, false);
        EditText nama = v.findViewById(R.id.et_r_nama);
        EditText target = v.findViewById(R.id.et_r_target);
        EditText per = v.findViewById(R.id.et_r_per);
        Spinner sp = v.findViewById(R.id.sp_r_periode);
        sp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
            new String[]{"Harian", "Mingguan", "Bulanan"}));
        Spinner spDompet = v.findViewById(R.id.sp_r_dompet);
        List<Dompet> dompet = db.semuaDompet();
        String[] namaDompet = new String[dompet.size()];
        for (int i = 0; i < dompet.size(); i++) namaDompet[i] = "👛 " + dompet.get(i).nama;
        spDompet.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, namaDompet));
        new AlertDialog.Builder(this)
            .setView(v)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    String n = nama.getText().toString().trim();
                    long t = Long.parseLong(target.getText().toString().trim());
                    long p = Long.parseLong(per.getText().toString().trim());
                    if (n.isEmpty() || t <= 0) throw new NumberFormatException();
                    int posD = spDompet.getSelectedItemPosition();
                    long dompetId = posD >= 0 && posD < dompet.size() ? dompet.get(posD).id : 0;
                    simpan(db.tambahRutin(n, t, sp.getSelectedItemPosition(), p, dompetId));
                } catch (NumberFormatException e) {
                    Toast.makeText(this, "Isi nama & nominal dengan benar", Toast.LENGTH_SHORT).show();
                    finish();
                }
            })
            .setNegativeButton("Batal", (d, w) -> finish())
            .setOnCancelListener(d -> finish())
            .show();
    }

    private void simpan(long rutinId) {
        SharedPreferences sp = getSharedPreferences(RutinWidget.PREFS, MODE_PRIVATE);
        sp.edit().putLong(RutinWidget.keyRutin(appWidgetId), rutinId).apply();
        AppWidgetManager mgr = AppWidgetManager.getInstance(this);
        mgr.updateAppWidget(appWidgetId, RutinWidget.build(this, appWidgetId));
        Intent res = new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
        setResult(RESULT_OK, res);
        finish();
    }
}
