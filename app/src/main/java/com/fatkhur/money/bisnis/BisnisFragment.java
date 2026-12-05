package com.fatkhur.money.bisnis;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.fatkhur.money.R;
import com.fatkhur.money.TanyaAiActivity;
import com.fatkhur.money.Util;

import java.util.List;

public class BisnisFragment extends Fragment {

    private BisnisRepository repo;
    private LinearLayout konten;

    @Override
    public View onCreateView(@NonNull LayoutInflater inf, ViewGroup vg, Bundle s) {
        return inf.inflate(R.layout.page_bisnis, vg, false);
    }

    @Override
    public void onViewCreated(View v, Bundle s) {
        repo = new BisnisRepository(requireContext());
        konten = v.findViewById(R.id.konten_bisnis);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (konten == null || !isAdded()) return;
        try {
            render();
        } catch (Throwable e) {
            konten.removeAllViews();
            konten.addView(title("Bisnis", 22, R.color.on_surface));
            konten.addView(body("Gagal memuat modul bisnis: "
                + e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage())));
        }
    }

    private void render() {
        konten.removeAllViews();
        if (!repo.adaUsaha()) {
            renderSetupPrompt();
            return;
        }
        renderDashboard();
        cekPeringatan();
    }

    private void renderSetupPrompt() {
        if (!repo.adaUsaha()) {
            konten.addView(title("Bisnis", 24, R.color.on_surface));
            LinearLayout card = card();
            card.addView(body("Modul bisnis belum disiapkan. Buat usaha, dompet kas pertama, dan kategori dasar untuk mulai mencatat stok, penjualan, dan laba."));
            Button mulai = button("Mulai Setup Usaha");
            mulai.setOnClickListener(x -> startActivity(BisnisActivity.intent(requireContext(), BisnisActivity.MODE_SETUP)));
            card.addView(mulai);
            konten.addView(card);
        }
    }

    private void renderDashboard() {
        konten.addView(title("Bisnis · " + repo.namaUsaha(), 22, R.color.on_surface));
        ModelBisnis.Ringkasan r = repo.ringkasan();

        LinearLayout row1 = new LinearLayout(requireContext());
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(metric("Kas Usaha", Util.rupiah(r.kas)), weight());
        row1.addView(metric("Nilai Stok", Util.rupiah(r.nilaiStok)), weight());
        konten.addView(row1);

        LinearLayout row2 = new LinearLayout(requireContext());
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.addView(metric("Piutang", Util.rupiah(r.piutang)), weight());
        row2.addView(metric("Utang", Util.rupiah(r.utang)), weight());
        konten.addView(row2);

        LinearLayout row3 = new LinearLayout(requireContext());
        row3.setOrientation(LinearLayout.HORIZONTAL);
        row3.addView(metric("Laba Bulan Ini", Util.rupiah(r.labaBersihBulanIni)), weight());
        row3.addView(metric("Aset Bersih", Util.rupiah(r.asetBersih)), weight());
        konten.addView(row3);

        LinearLayout card = card();
        card.addView(body("Penjualan hari ini " + Util.rupiah(r.penjualanHariIni)
            + "\nPenjualan bulan ini " + Util.rupiah(r.penjualanBulanIni)
            + "\nLaba kotor " + Util.rupiah(r.labaKotorBulanIni)
            + "\nModal disetor " + Util.rupiah(r.modalDisetor)
            + " · Prive " + Util.rupiah(r.prive)));
        konten.addView(card);

        List<ModelBisnis.StokBaris> menipis = repo.stokMenipis();
        List<ModelBisnis.Batch> expiry = repo.batchExpiry(30);
        if (!menipis.isEmpty() || !expiry.isEmpty()) {
            LinearLayout warn = card();
            warn.addView(title("⚠ Peringatan", 16, R.color.on_surface));
            StringBuilder w = new StringBuilder();
            w.append("Stok menipis: ").append(menipis.size())
                .append(" · Expiry ≤30 hari: ").append(expiry.size());
            int n = 0;
            for (ModelBisnis.StokBaris s : menipis) {
                if (n++ >= 3) break;
                w.append("\n• ").append(s.produkNama)
                    .append(s.varianNama.isEmpty() ? "" : " · " + s.varianNama)
                    .append(": ").append(s.qty).append(" ").append(s.satuan);
            }
            for (ModelBisnis.Batch b : expiry) {
                if (n++ >= 6) break;
                w.append("\n• Exp ").append(Util.tanggal(b.tanggalExpiry)).append(": ").append(b.varianNama);
            }
            warn.addView(body(w.toString()));
            Button lihat = button("Lihat Stok");
            lihat.setOnClickListener(x -> startActivity(BisnisActivity.intent(requireContext(), BisnisActivity.MODE_STOK)));
            warn.addView(lihat);
            konten.addView(warn);
        }

        konten.addView(action("Jual", "Catat penjualan tunai atau bon", BisnisActivity.MODE_JUAL));
        konten.addView(action("Restock / Beli", "Tambah stok dan batch baru", BisnisActivity.MODE_RESTOCK));
        konten.addView(action("Produk", "Produk, varian, satuan, harga jual", BisnisActivity.MODE_PRODUK));
        konten.addView(action("Stok", "Stok per varian dan detail batch", BisnisActivity.MODE_STOK));
        konten.addView(action("Stok Opname", "Sesuaikan stok fisik dan selisih", BisnisActivity.MODE_OPNAME));
        konten.addView(action("Biaya Usaha", "Sewa, listrik, gaji, transport", BisnisActivity.MODE_BIAYA));
        konten.addView(action("Piutang & Utang", "Bon pelanggan dan utang supplier", BisnisActivity.MODE_BON));
        konten.addView(action("Pelanggan & Supplier", "Data kontak dan riwayat", BisnisActivity.MODE_KONTAK));
        konten.addView(action("Modal & Prive", "Pindah dana pribadi ↔ usaha", BisnisActivity.MODE_MODAL));
        konten.addView(action("Laporan Bisnis", "Laba-rugi, arus kas, transaksi", BisnisActivity.MODE_LAPORAN));
        konten.addView(action("Backup & Export", "Backup lengkap dan export data bisnis", BisnisActivity.MODE_BACKUP));
        LinearLayout ai = card();
        ai.setClickable(true);
        ai.setOnClickListener(x -> {
            Intent i = new Intent(requireContext(), TanyaAiActivity.class);
            i.putExtra(TanyaAiActivity.EXTRA_BISNIS, true);
            startActivity(i);
        });
        ai.addView(title("Tanya AI Bisnis", 16, R.color.on_surface));
        ai.addView(body("Tanya stok, laba, piutang, dan strategi usaha"));
        konten.addView(ai);
    }

    private void cekPeringatan() {
        if (!isAdded() || !repo.adaUsaha()) return;
        List<ModelBisnis.StokBaris> menipis = repo.stokMenipis();
        List<ModelBisnis.Batch> expiry = repo.batchExpiry(30);
        if (menipis.isEmpty() && expiry.isEmpty()) return;
        if (Build.VERSION.SDK_INT >= 33
            && requireContext().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 77);
        }
        PeringatanBisnis.tampilkan(requireContext(), menipis.size(), expiry.size());
    }

    private View action(String judul, String sub, String mode) {
        LinearLayout c = card();
        c.setClickable(true);
        c.setOnClickListener(x -> startActivity(BisnisActivity.intent(requireContext(), mode)));
        c.addView(title(judul, 16, R.color.on_surface));
        c.addView(body(sub));
        return c;
    }

    private View metric(String label, String value) {
        LinearLayout c = card();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        c.setLayoutParams(lp);
        c.addView(body(label));
        TextView v = title(value, 16, R.color.on_surface);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        c.addView(v);
        return c;
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(requireContext());
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.bg_kartu);
        c.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        c.setLayoutParams(lp);
        return c;
    }

    private TextView title(String text, int sp, int color) {
        TextView t = new TextView(requireContext());
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(requireContext().getColor(color));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView body(String text) {
        TextView t = new TextView(requireContext());
        t.setText(text);
        t.setTextSize(12);
        t.setTextColor(requireContext().getColor(R.color.muted));
        t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }

    private Button button(String text) {
        Button b = new Button(requireContext());
        b.setText(text);
        b.setAllCaps(false);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
            requireContext().getColor(R.color.primary)));
        b.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}