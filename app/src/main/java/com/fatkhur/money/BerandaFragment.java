package com.fatkhur.money;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fatkhur.money.bisnis.BisnisRepository;
import com.fatkhur.money.bisnis.ModelBisnis;
import com.fatkhur.money.widget.WidgetUpdater;

import java.util.List;

public class BerandaFragment extends Fragment implements TransaksiAdapter.OnLongClick, TransaksiAdapter.OnClick {

    private DbHelper db;
    private TransaksiAdapter adapter;
    private DompetStripAdapter stripAdapter;

    @Override
    public View onCreateView(@NonNull LayoutInflater inf, ViewGroup vg, Bundle s) {
        return inf.inflate(R.layout.page_beranda, vg, false);
    }

    @Override
    public void onViewCreated(View v, Bundle s) {
        db = DbHelper.get(requireContext());
        adapter = new TransaksiAdapter(db, this, this);
        RecyclerView rv = v.findViewById(R.id.rv_transaksi);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setAdapter(adapter);

        RecyclerView rvStrip = v.findViewById(R.id.rv_dompet_strip);
        rvStrip.setLayoutManager(new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        stripAdapter = new DompetStripAdapter(db);
        rvStrip.setAdapter(stripAdapter);

        v.findViewById(R.id.aksi_keluar).setOnClickListener(x ->
            startActivity(new Intent(requireContext(), QuickInputActivity.class)
                .putExtra(QuickInputActivity.EXTRA_JENIS, QuickInputActivity.JENIS_KELUAR)));
        v.findViewById(R.id.aksi_masuk).setOnClickListener(x ->
            startActivity(new Intent(requireContext(), QuickInputActivity.class)
                .putExtra(QuickInputActivity.EXTRA_JENIS, QuickInputActivity.JENIS_MASUK)));
        v.findViewById(R.id.aksi_scan).setOnClickListener(x ->
            startActivity(new Intent(requireContext(), OcrStrukActivity.class)));
        v.findViewById(R.id.btn_tambah_kecil).setOnClickListener(x ->
            startActivity(new Intent(requireContext(), TambahTransaksiActivity.class)));
        v.findViewById(R.id.aksi_buka_usaha).setOnClickListener(x -> {
            if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).bukaTabBisnis();
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getView() == null || db == null || !isAdded()) return;
        try {
            TextView saldo = getView().findViewById(R.id.tv_saldo);
            TextView masuk = getView().findViewById(R.id.tv_masuk_bulan);
            TextView keluar = getView().findViewById(R.id.tv_keluar_bulan);

            saldo.setText(Util.rupiah(db.totalSaldo()));
            long[] b = db.totalBulanIni();
            masuk.setText(Util.rupiah(b[0]));
            keluar.setText(Util.rupiah(b[1]));

            List<Transaksi> list = db.semuaTransaksi();
            adapter.submit(list);
            boolean kosong = list.isEmpty();
            getView().findViewById(R.id.tv_kosong).setVisibility(kosong ? View.VISIBLE : View.GONE);
            getView().findViewById(R.id.rv_transaksi).setVisibility(kosong ? View.GONE : View.VISIBLE);
            stripAdapter.submit(db.semuaDompet());

            muatKesehatan();
            muatUsaha();
            muatBriefing();
        } catch (Exception ignored) {
            // DB bermasalah: jangan crash
        }
    }

    /** Kartu Briefing Hari Ini — dihitung lokal (asisten), ketuk → Tanya AI. */
    private void muatBriefing() {
        View card = getView().findViewById(R.id.card_briefing);
        if (card == null) return;
        String teks = com.fatkhur.money.asisten.BriefingHarian.teks(requireContext());
        if (teks == null || teks.isEmpty()) {
            card.setVisibility(View.GONE);
            return;
        }
        // Buang baris judul dari teks chat; kartu sudah punya judul sendiri.
        String isi = teks.replaceFirst("^☀️ Briefing hari ini:\\s*", "");
        ((TextView) getView().findViewById(R.id.tv_briefing_isi)).setText(isi);
        card.setVisibility(View.VISIBLE);
        card.setOnClickListener(x -> startActivity(new Intent(requireContext(), TanyaAiActivity.class)));
    }

    private void muatUsaha() {
        View card = getView().findViewById(R.id.card_usaha);
        if (card == null) return;
        BisnisRepository repo = new BisnisRepository(requireContext());
        if (!repo.adaUsaha()) {
            card.setVisibility(View.GONE);
            return;
        }
        ModelBisnis.Ringkasan r = repo.ringkasan();
        card.setVisibility(View.VISIBLE);
        ((TextView) getView().findViewById(R.id.tv_usaha_judul)).setText("Usaha · " + repo.namaUsaha());
        ((TextView) getView().findViewById(R.id.tv_usaha_ringkas)).setText(
            "Kas " + Util.rupiah(r.kas) + " · Stok " + Util.rupiah(r.nilaiStok)
                + " · Piutang " + Util.rupiah(r.piutang) + " · Utang " + Util.rupiah(r.utang)
                + " · Laba bulan ini " + Util.rupiah(r.labaBersihBulanIni));
        ((TextView) getView().findViewById(R.id.tv_usaha_aset)).setText(
            "Aset bersih usaha " + Util.rupiah(r.asetBersih)
                + " · Total kekayaan " + Util.rupiah(db.totalSaldo() + r.asetBersih));
    }

    private void muatKesehatan() {
        KesehatanKeuangan.Hasil h = KesehatanKeuangan.hitung(db);
        View v = getView();
        com.fatkhur.money.view.RingSkor ring = v.findViewById(R.id.ring_skor);
        TextView label = v.findViewById(R.id.tv_kesehatan_label);
        TextView tips = v.findViewById(R.id.tv_kesehatan_tips);
        ProgressBar pTab = v.findViewById(R.id.pb_komponen_tabungan);
        ProgressBar pKon = v.findViewById(R.id.pb_komponen_konsisten);
        ProgressBar pHut = v.findViewById(R.id.pb_komponen_hutang);
        ProgressBar pCad = v.findViewById(R.id.pb_komponen_cadangan);

        int warna = android.graphics.Color.parseColor(h.warnaHex);
        ring.setSkor(h.skor, warna);
        label.setText(h.skor + " · " + h.label);
        label.setTextColor(warna);
        tips.setText(h.pesan);
        pTab.setProgress(h.poinTabungan);
        pKon.setProgress(h.poinKonsisten);
        pHut.setProgress(h.poinHutang);
        pCad.setProgress(h.poinCadangan);
        android.content.res.ColorStateList tint = android.content.res.ColorStateList.valueOf(warna);
        pTab.setProgressTintList(tint);
        pKon.setProgressTintList(tint);
        pHut.setProgressTintList(tint);
        pCad.setProgressTintList(tint);
    }

    @Override
    public void onPilih(Transaksi t) {
        if (!isAdded()) return;
        new androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle(Util.rupiah(t.nominal))
            .setMessage(t.keterangan.isEmpty() ? "(tanpa keterangan)" : t.keterangan)
            .setPositiveButton("Edit", (d, w) -> {
                Intent i = new Intent(requireContext(), TambahTransaksiActivity.class);
                i.putExtra(TambahTransaksiActivity.EXTRA_ID, t.id);
                startActivity(i);
            })
            .setNegativeButton("Tutup", null)
            .show();
    }

    @Override
    public void onHapus(Transaksi t) {
        new androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle("Hapus transaksi")
            .setMessage(Util.rupiah(t.nominal) + " — " + t.keterangan)
            .setPositiveButton("Hapus", (d, w) -> {
                db.hapusTransaksi(t.id);
                onResume();
                WidgetUpdater.updateAll(requireContext());
            })
            .setNegativeButton("Batal", null)
            .show();
    }
}
