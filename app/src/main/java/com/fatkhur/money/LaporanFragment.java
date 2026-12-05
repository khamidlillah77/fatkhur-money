package com.fatkhur.money;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fatkhur.money.view.ChartBulanGanda;
import com.fatkhur.money.view.ChartKategori;
import com.fatkhur.money.view.ChartTren;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;

public class LaporanFragment extends Fragment {

    private DbHelper db;
    private ItemLegendaAdapter legendaAdapter;
    private android.app.Activity activityForResult;

    @Override
    public View onCreateView(@NonNull LayoutInflater inf, ViewGroup vg, Bundle s) {
        return inf.inflate(R.layout.page_laporan, vg, false);
    }

    @Override
    public void onViewCreated(View v, Bundle s) {
        db = DbHelper.get(requireContext());
        legendaAdapter = new ItemLegendaAdapter();
        RecyclerView rv = v.findViewById(R.id.rv_legenda);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setAdapter(legendaAdapter);

        v.findViewById(R.id.btn_export_csv).setOnClickListener(x -> ExportHelper.exportCsv(requireContext()));
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getView() == null || db == null || !isAdded()) return;

        try {
            muatSemua();
        } catch (Exception ignored) {
            // DB bermasalah: tampil kosong, jangan crash
        }
    }

    private void muatSemua() {
        HashMap<Long, Long> perKategori = db.pengeluaranPerKategoriBulanIni();
        List<ChartKategori.Potongan> potongan = new ArrayList<>();
        List<ItemLegenda> legenda = new ArrayList<>();
        List<Kategori> semuaKat = db.kategoriByJenis(DbHelper.JENIS_KELUAR);
        HashMap<Long, Kategori> mapKat = new HashMap<>();
        for (Kategori k : semuaKat) mapKat.put(k.id, k);

        List<ChartKategori.Potongan> urut = new ArrayList<>();
        for (HashMap.Entry<Long, Long> e : perKategori.entrySet()) {
            Kategori k = mapKat.get(e.getKey());
            // Redesign 2027: nama bersih tanpa emoji (ikon digantikan titik + bar berwarna)
            urut.add(new ChartKategori.Potongan(k == null ? "?" : k.nama, e.getValue()));
        }
        urut.sort((a, b) -> Long.compare(b.nilai, a.nilai));

        long terbesar = urut.isEmpty() ? 0 : urut.get(0).nilai;
        for (int i = 0; i < Math.min(urut.size(), ChartKategori.WARNA.length); i++) {
            potongan.add(urut.get(i));
            int persen = terbesar > 0 ? (int) Math.round(urut.get(i).nilai * 100.0 / terbesar) : 0;
            legenda.add(new ItemLegenda(ChartKategori.WARNA[i], urut.get(i).nama, Util.rupiah(urut.get(i).nilai), persen));
        }

        ((ChartKategori) getView().findViewById(R.id.chart_kategori)).setData(potongan);
        legendaAdapter.submit(legenda);

        // tren 6 bulan
        List<Long> tren = new ArrayList<>();
        for (int i = 5; i >= 0; i--) tren.add(db.totalKeluarBulanLalu(i));
        ((ChartTren) getView().findViewById(R.id.chart_tren)).setData(tren);

        // pemasukan vs pengeluaran 6 bulan
        List<Long> masuk6 = new ArrayList<>();
        List<Long> keluar6 = new ArrayList<>();
        for (int i = 5; i >= 0; i--) {
            long[] mk = db.totalBulanKeLalu(i);
            masuk6.add(mk[0]);
            keluar6.add(mk[1]);
        }
        ((ChartBulanGanda) getView().findViewById(R.id.chart_bulan_ganda)).setData(masuk6, keluar6);

        // kesehatan keuangan
        KesehatanKeuangan.Hasil h = KesehatanKeuangan.hitung(db);
        TextView tvSkor = getView().findViewById(R.id.tv_kesehatan_skor);
        TextView tvLabel = getView().findViewById(R.id.tv_kesehatan_label);
        TextView tvPesan = getView().findViewById(R.id.tv_kesehatan_pesan);
        TextView tvDetail = getView().findViewById(R.id.tv_kesehatan_detail);
        ProgressBar pb = getView().findViewById(R.id.pb_kesehatan);

        int warna = android.graphics.Color.parseColor(h.warnaHex);
        tvSkor.setText(String.valueOf(h.skor));
        tvSkor.setTextColor(warna);
        tvLabel.setText(h.label);
        tvLabel.setTextColor(warna);
        // Ring skor gradasi ungu ke tosca; pb memakai drawable gradasi (tanpa tint)
        ((com.fatkhur.money.view.RingSkor) getView().findViewById(R.id.ring_kesehatan)).setSkorGradasi(h.skor);
        pb.setProgress(h.skor);
        tvPesan.setText(h.pesan);
        tvDetail.setText("Tabungan bulan ini: " + Util.rupiah(h.tabunganBulanIni)
            + " (" + Math.round(h.rasioTabungan * 100) + "% dari pemasukan)"
            + "\nDana darurat: bertahan ±" + h.hariCadangan + " hari dari saldo");
    }

    static class ItemLegenda {
        final int warna;
        final String nama;
        final String nilai;
        final int persen; // proporsi terhadap kategori terbesar (untuk lebar bar)

        ItemLegenda(int w, String n, String v, int p) {
            warna = w;
            nama = n;
            nilai = v;
            persen = p;
        }
    }

    static class ItemLegendaAdapter extends RecyclerView.Adapter<LaporanFragment.HolderLegenda> {
        private final List<ItemLegenda> data = new ArrayList<>();

        void submit(List<ItemLegenda> l) {
            data.clear();
            data.addAll(l);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public HolderLegenda onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            return new HolderLegenda(LayoutInflater.from(p.getContext()).inflate(R.layout.item_legenda, p, false));
        }

        @Override
        public void onBindViewHolder(@NonNull HolderLegenda h, int pos) {
            ItemLegenda it = data.get(pos);
            h.dot.getBackground().setTint(it.warna);
            h.nama.setText(it.nama);
            h.nilai.setText(it.nilai);
            h.bar.setProgress(it.persen);
            h.bar.setProgressTintList(android.content.res.ColorStateList.valueOf(it.warna));
        }

        @Override
        public int getItemCount() {
            return data.size();
        }
    }

    static class HolderLegenda extends RecyclerView.ViewHolder {
        View dot;
        TextView nama, nilai;
        ProgressBar bar;

        HolderLegenda(View v) {
            super(v);
            dot = v.findViewById(R.id.dot_warna);
            nama = v.findViewById(R.id.tv_legenda_nama);
            nilai = v.findViewById(R.id.tv_legenda_nilai);
            bar = v.findViewById(R.id.pb_legenda);
        }
    }
}
