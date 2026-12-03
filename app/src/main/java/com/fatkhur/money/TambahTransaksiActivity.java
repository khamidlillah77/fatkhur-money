package com.fatkhur.money;

import android.os.Bundle;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.tabs.TabLayout;

import com.fatkhur.money.widget.WidgetUpdater;

import java.util.List;

public class TambahTransaksiActivity extends AppCompatActivity {

    private DbHelper db;
    private ChipAdapter<Kategori> kategoriAdapter;
    private ChipAdapter<Dompet> dompetAdapter;
    private int jenis = DbHelper.JENIS_KELUAR;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_tambah);

        db = DbHelper.get(this);

        TabLayout tabs = findViewById(R.id.tabs_jenis);
        tabs.addTab(tabs.newTab().setText("Pengeluaran"));
        tabs.addTab(tabs.newTab().setText("Pemasukan"));
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                jenis = tab.getPosition();
                muatKategori();
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) { }
            @Override public void onTabReselected(TabLayout.Tab tab) { }
        });

        RecyclerView rvK = findViewById(R.id.rv_kategori);
        rvK.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        kategoriAdapter = new ChipAdapter<>(k -> k.ikon + " " + k.nama, k -> { });
        rvK.setAdapter(kategoriAdapter);

        RecyclerView rvD = findViewById(R.id.rv_dompet);
        rvD.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        dompetAdapter = new ChipAdapter<>(d -> "👛 " + d.nama, d -> { });
        rvD.setAdapter(dompetAdapter);

        findViewById(R.id.btn_batal).setOnClickListener(v -> finish());
        findViewById(R.id.btn_scan_struk).setOnClickListener(v ->
            startActivity(new android.content.Intent(this, OcrStrukActivity.class)));
        findViewById(R.id.btn_simpan).setOnClickListener(v -> simpan());

        muatKategori();
        dompetAdapter.submit(db.semuaDompet());
    }

    private void muatKategori() {
        List<Kategori> list = db.kategoriByJenis(jenis);
        if (list.isEmpty()) list.add(new Kategori(0, "Lainnya", "📦", jenis));
        kategoriAdapter.submit(list);
    }

    private void simpan() {
        CharSequence csNominal = ((android.widget.EditText) findViewById(R.id.et_nominal)).getText();
        if (TextUtils.isEmpty(csNominal)) {
            Toast.makeText(this, "Isi nominal dulu", Toast.LENGTH_SHORT).show();
            return;
        }
        long nominal;
        try {
            nominal = Long.parseLong(csNominal.toString().trim());
        } catch (NumberFormatException e) {
            Toast.makeText(this, "Nominal tidak valid", Toast.LENGTH_SHORT).show();
            return;
        }
        if (nominal <= 0) {
            Toast.makeText(this, "Nominal harus lebih dari 0", Toast.LENGTH_SHORT).show();
            return;
        }
        Kategori k = kategoriAdapter.selected();
        Dompet d = dompetAdapter.selected();
        if (k == null || d == null) {
            Toast.makeText(this, "Pilih kategori dan dompet", Toast.LENGTH_SHORT).show();
            return;
        }
        String ket = ((android.widget.EditText) findViewById(R.id.et_keterangan)).getText().toString().trim();

        db.tambahTransaksi(jenis, nominal, k.id, d.id, ket);
        WidgetUpdater.updateAll(this);
        Toast.makeText(this, "Tersimpan", Toast.LENGTH_SHORT).show();
        finish();
    }
}
