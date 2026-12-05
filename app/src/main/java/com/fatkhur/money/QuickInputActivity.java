package com.fatkhur.money;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fatkhur.money.widget.WidgetUpdater;

/**
 * Activity transparan/mini untuk input cepat dari widget:
 * sudah tipe jenis (masuk/keluar), tinggal nominal + kategori, lalu simpan & tutup.
 */
public class QuickInputActivity extends AppCompatActivity {

    public static final String EXTRA_JENIS = "jenis";
    public static final int JENIS_KELUAR = DbHelper.JENIS_KELUAR;
    public static final int JENIS_MASUK = DbHelper.JENIS_MASUK;

    private DbHelper db;
    private ChipAdapter<Kategori> kategoriAdapter;
    private ChipAdapter<Dompet> dompetAdapter;
    private int jenis;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_tambah);

        db = DbHelper.get(this);
        jenis = getIntent().getIntExtra(EXTRA_JENIS, JENIS_KELUAR);

        setTitle(jenis == JENIS_MASUK ? "Pemasukan Cepat" : "Pengeluaran Cepat");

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
        findViewById(R.id.btn_simpan).setOnClickListener(v -> simpan());

        kategoriAdapter.submit(db.kategoriByJenis(jenis));
        dompetAdapter.submit(db.semuaDompet());
    }

    private void simpan() {
        EditText etNominal = findViewById(R.id.et_nominal);
        if (TextUtils.isEmpty(etNominal.getText())) {
            Toast.makeText(this, "Isi nominal dulu", Toast.LENGTH_SHORT).show();
            return;
        }
        long nominal;
        try {
            nominal = Long.parseLong(etNominal.getText().toString().trim());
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
        String ket = ((EditText) findViewById(R.id.et_keterangan)).getText().toString().trim();

        db.tambahTransaksi(jenis, nominal, k.id, d.id, ket);
        WidgetUpdater.updateAll(this);
        Toast.makeText(this, "Tersimpan", Toast.LENGTH_SHORT).show();
        finish();
    }
}
