package com.fatkhur.money;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fatkhur.money.widget.WidgetUpdater;

import java.util.Calendar;
import java.util.List;

public class LainnyaFragment extends Fragment {

    private DbHelper db;
    private HutangAdapter adapter;

    @Override
    public View onCreateView(@NonNull LayoutInflater inf, ViewGroup vg, Bundle s) {
        return inf.inflate(R.layout.page_lainnya, vg, false);
    }

    @Override
    public void onViewCreated(View v, Bundle s) {
        db = DbHelper.get(requireContext());

        adapter = new HutangAdapter();
        RecyclerView rv = v.findViewById(R.id.rv_hutang);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setAdapter(adapter);

        v.findViewById(R.id.btn_tambah_hutang).setOnClickListener(x -> dialogHutang(0));
        v.findViewById(R.id.btn_tambah_piutang).setOnClickListener(x -> dialogHutang(1));
        v.findViewById(R.id.btn_pin).setOnClickListener(x -> PinHelper.dialogPin(requireContext()));
        v.findViewById(R.id.btn_backup).setOnClickListener(x -> ExportHelper.backup(requireContext()));
        v.findViewById(R.id.btn_restore).setOnClickListener(x -> ExportHelper.restore(requireContext()));
        v.findViewById(R.id.btn_export_csv2).setOnClickListener(x -> ExportHelper.exportCsv(requireContext()));

        TextView tv = v.findViewById(R.id.tv_versi);
        tv.setText("Fatkhur Money v" + BuildConfig.VERSION_NAME);
    }

    @Override
    public void onResume() {
        super.onResume();
        adapter.submit(db.semuaHutang());
    }

    private void dialogHutang(int jenis) {
        View v = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_hutang, null, false);
        EditText nama = v.findViewById(R.id.et_h_nama);
        EditText nominal = v.findViewById(R.id.et_h_nominal);
        EditText ket = v.findViewById(R.id.et_h_ket);
        EditText tempo = v.findViewById(R.id.et_h_tempo);
        ((TextView) v.findViewById(R.id.tv_h_judul)).setText(jenis == 0 ? "Hutang Baru (saya berutang)" : "Piutang Baru (saya dipinjami)");

        new AlertDialog.Builder(requireContext())
            .setView(v)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    long n = Long.parseLong(nominal.getText().toString().trim());
                    long jatuh = 0;
                    try {
                        int hari = Integer.parseInt(ket.getText().toString().trim());
                        if (hari > 0) {
                            Calendar c = Calendar.getInstance();
                            c.add(Calendar.DAY_OF_MONTH, hari);
                            jatuh = c.getTimeInMillis();
                        }
                    } catch (Exception ignored) { }
                    db.tambahHutang(jenis, nama.getText().toString().trim(), n, "", jatuh);
                    adapter.submit(db.semuaHutang());
                } catch (NumberFormatException e) {
                    Toast.makeText(requireContext(), "Nominal tidak valid", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private class HutangAdapter extends RecyclerView.Adapter<HutangHolder> {
        private final List<Hutang> data = new java.util.ArrayList<>();
        private android.content.Context ctx;

        void submit(List<Hutang> l) {
            data.clear();
            data.addAll(l);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public HutangHolder onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            ctx = p.getContext();
            return new HutangHolder(LayoutInflater.from(ctx).inflate(R.layout.item_hutang, p, false));
        }

        @Override
        public void onBindViewHolder(@NonNull HutangHolder h, int pos) {
            Hutang t = data.get(pos);
            boolean piutang = t.jenis == 1;
            long sisa = t.nominal - t.terbayar;

            h.ikon.setText(piutang ? "💚" : "❤️");
            h.nama.setText(t.nama + (piutang ? " (dipinjami)" : " (hutang)"));
            String sub = Util.rupiah(sisa) + " tersisa dari " + Util.rupiah(t.nominal);
            if (t.jatuhTempo > 0) sub += " · tempo " + Util.tanggal(t.jatuhTempo);
            h.sub.setText(sub);
            h.bayar.setOnClickListener(x -> {
                if (sisa <= 0 || !isAdded()) return;
                db.bayarHutang(t.id, sisa);
                // catat pengeluaran/pemasukan nyata ke transaksi
                if (piutang) {
                    db.tambahTransaksi(DbHelper.JENIS_MASUK, sisa, kategoriLainnyaMasuk(), dompetPertama(), "Pelunasan piutang: " + t.nama);
                } else {
                    db.tambahTransaksi(DbHelper.JENIS_KELUAR, sisa, kategoriLainnyaKeluar(), dompetPertama(), "Pelunasan hutang: " + t.nama);
                }
                WidgetUpdater.updateAll(ctx);
                Toast.makeText(ctx, "Lunas: " + Util.rupiah(sisa), Toast.LENGTH_SHORT).show();
                adapter.submit(db.semuaHutang());
            });
            h.itemView.setOnLongClickListener(x -> {
                if (!isAdded()) return true;
                new AlertDialog.Builder(requireContext())
                    .setTitle("Hapus")
                    .setMessage(t.nama)
                    .setPositiveButton("Hapus", (d, w) -> { db.hapusHutang(t.id); adapter.submit(db.semuaHutang()); })
                    .setNegativeButton("Batal", null)
                    .show();
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return data.size();
        }
    }

    static class HutangHolder extends RecyclerView.ViewHolder {
        TextView ikon, nama, sub;
        View bayar;

        HutangHolder(View v) {
            super(v);
            ikon = v.findViewById(R.id.tv_h_ikon);
            nama = v.findViewById(R.id.tv_h_nama);
            sub = v.findViewById(R.id.tv_h_sub);
            bayar = v.findViewById(R.id.btn_bayar);
        }
    }

    private long kategoriLainnyaKeluar() {
        List<Kategori> l = db.kategoriByJenis(DbHelper.JENIS_KELUAR);
        return l.isEmpty() ? 0 : l.get(l.size() - 1).id;
    }

    private long kategoriLainnyaMasuk() {
        List<Kategori> l = db.kategoriByJenis(DbHelper.JENIS_MASUK);
        return l.isEmpty() ? 0 : l.get(l.size() - 1).id;
    }

    private long dompetPertama() {
        List<Dompet> d = db.semuaDompet();
        return d.isEmpty() ? 0 : d.get(0).id;
    }
}
