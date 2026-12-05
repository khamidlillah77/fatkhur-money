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

    public static final String EXTRA_ID = "id_edit";

    private DbHelper db;
    private ChipAdapter<Kategori> kategoriAdapter;
    private ChipAdapter<Dompet> dompetAdapter;
    private int jenis = DbHelper.JENIS_KELUAR;
    private long idEdit = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_tambah);

        db = DbHelper.get(this);
        idEdit = getIntent().getLongExtra(EXTRA_ID, -1);

        Transaksi lama = null;
        try {
            lama = idEdit > 0 ? db.transaksiById(idEdit) : null;
        } catch (Exception e) {
            idEdit = -1; // data edit rusak: masuk mode tambah biasa, jangan crash
        }
        if (lama != null) jenis = lama.jenis;

        TabLayout tabs = findViewById(R.id.tabs_jenis);
        tabs.addTab(tabs.newTab().setText("Pengeluaran"));
        tabs.addTab(tabs.newTab().setText("Pemasukan"));
        tabs.selectTab(tabs.getTabAt(jenis));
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
        kategoriAdapter = new ChipAdapter<>(
            k -> IkonKategori.drawableUntuk(k.ikon) != 0 ? k.nama : k.ikon + " " + k.nama,
            k -> { },
            k -> IkonKategori.drawableUntuk(k.ikon));
        rvK.setAdapter(kategoriAdapter);

        RecyclerView rvD = findViewById(R.id.rv_dompet);
        rvD.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        dompetAdapter = new ChipAdapter<>(d -> d.nama, d -> { },
            d -> IkonKategori.drawableDompet(d.nama));
        rvD.setAdapter(dompetAdapter);

        findViewById(R.id.btn_batal).setOnClickListener(v -> finish());
        findViewById(R.id.btn_scan_struk).setOnClickListener(v ->
            startActivity(new android.content.Intent(this, OcrStrukActivity.class)));
        findViewById(R.id.btn_simpan).setOnClickListener(v -> simpan());

        muatKategori();
        dompetAdapter.submit(db.semuaDompet());

        if (lama != null) {
            setTitle("Edit Transaksi");
            ((android.widget.EditText) findViewById(R.id.et_nominal)).setText(String.valueOf(lama.nominal));
            ((android.widget.EditText) findViewById(R.id.et_keterangan)).setText(lama.keterangan);
            pilihKategori(lama.kategoriId);
            pilihDompet(lama.dompetId);
        }
    }

    private void pilihKategori(long id) {
        List<Kategori> l = db.kategoriByJenis(jenis);
        int idx = 0;
        for (int i = 0; i < l.size(); i++) if (l.get(i).id == id) idx = i;
        kategoriAdapter.submitAt(l, idx);
    }

    private void pilihDompet(long id) {
        List<Dompet> l = db.semuaDompet();
        int idx = 0;
        for (int i = 0; i < l.size(); i++) if (l.get(i).id == id) idx = i;
        dompetAdapter.submitAt(l, idx);
    }

    private void muatKategori() {
        List<Kategori> list;
        try {
            list = db.kategoriByJenis(jenis);
        } catch (Exception e) {
            list = new java.util.ArrayList<>();
        }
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
        if (k == null || k.id <= 0 || d == null) {
            Toast.makeText(this, "Pilih kategori dan dompet", Toast.LENGTH_SHORT).show();
            return;
        }
        String ket = ((android.widget.EditText) findViewById(R.id.et_keterangan)).getText().toString().trim();

        try {
            if (idEdit > 0 && db.transaksiById(idEdit) != null) {
                db.updateTransaksi(idEdit, jenis, nominal, k.id, d.id, ket);
                Toast.makeText(this, "Diubah", Toast.LENGTH_SHORT).show();
            } else {
                db.tambahTransaksi(jenis, nominal, k.id, d.id, ket);
                Toast.makeText(this, "Tersimpan", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Gagal menyimpan data", Toast.LENGTH_SHORT).show();
            return;
        }
        WidgetUpdater.updateAll(this);
        finish();
    }
}
