package com.fatkhur.money;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fatkhur.money.widget.WidgetUpdater;

import java.util.List;

public class MainActivity extends AppCompatActivity implements TransaksiAdapter.OnLongClick {

    private DbHelper db;
    private TransaksiAdapter adapter;
    private TextView tvSaldo, tvMasuk, tvKeluar, tvKosong;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        db = DbHelper.get(this);
        tvSaldo = findViewById(R.id.tv_saldo);
        tvMasuk = findViewById(R.id.tv_masuk_bulan);
        tvKeluar = findViewById(R.id.tv_keluar_bulan);
        tvKosong = findViewById(R.id.tv_kosong);
        RecyclerView rv = findViewById(R.id.rv_transaksi);

        adapter = new TransaksiAdapter(db, this);
        rv.setLayoutManager(new LinearLayoutManager(this));
        rv.setAdapter(adapter);

        findViewById(R.id.fab_tambah).setOnClickListener(v ->
            startActivity(new Intent(this, TambahTransaksiActivity.class)));

        UpdateChecker.cek(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        tvSaldo.setText(Util.rupiah(db.totalSaldo()));
        long[] bulan = db.totalBulanIni();
        tvMasuk.setText("▲ " + Util.rupiah(bulan[0]));
        tvKeluar.setText("▼ " + Util.rupiah(bulan[1]));

        List<Transaksi> list = db.semuaTransaksi();
        adapter.submit(list);
        boolean kosong = list.isEmpty();
        tvKosong.setVisibility(kosong ? View.VISIBLE : View.GONE);
        findViewById(R.id.rv_transaksi).setVisibility(kosong ? View.GONE : View.VISIBLE);
    }

    @Override
    public void onHapus(Transaksi t) {
        new AlertDialog.Builder(this)
            .setTitle("Hapus transaksi")
            .setMessage(Util.rupiah(t.nominal) + " — " + t.keterangan)
            .setPositiveButton("Hapus", (d, w) -> {
                db.hapusTransaksi(t.id);
                refresh();
                WidgetUpdater.updateAll(this);
                Toast.makeText(this, "Transaksi dihapus", Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("Batal", null)
            .show();
    }
}
