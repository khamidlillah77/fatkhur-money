package com.fatkhur.money.bisnis;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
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
            konten.addView(labelKecil("MODUL BISNIS"));
            konten.addView(title("Bisnis", 24, R.color.on_surface));
            LinearLayout card = card();
            card.addView(ikonTile(R.drawable.ic_kat_usaha, R.color.accent, 44, 24));
            card.addView(body("Modul bisnis belum disiapkan. Buat usaha, dompet kas pertama, dan kategori dasar untuk mulai mencatat stok, penjualan, dan laba."));
            Button mulai = button("Mulai Setup Usaha");
            mulai.setOnClickListener(x -> startActivity(BisnisActivity.intent(requireContext(), BisnisActivity.MODE_SETUP)));
            card.addView(mulai);
            konten.addView(card);
        }
    }

    private void renderDashboard() {
        konten.addView(labelKecil("MODUL BISNIS"));
        konten.addView(title(repo.namaUsaha(), 24, R.color.on_surface));
        ModelBisnis.Ringkasan r = repo.ringkasan();

        // KPI kaca 2x2 mengikuti mockup dashboard Bisnis.
        LinearLayout row1 = new LinearLayout(requireContext());
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(metric(R.drawable.ic_biz_kas, R.color.accent,
            "Kas Usaha", Util.rupiah(r.kas), "Aset bersih " + Util.rupiah(r.asetBersih),
            R.color.on_surface), weight());
        row1.addView(metric(R.drawable.ic_biz_jual, R.color.primary_light,
            "Penjualan Hari Ini", Util.rupiah(r.penjualanHariIni), "Bulan ini " + Util.rupiah(r.penjualanBulanIni),
            R.color.on_surface), weight());
        konten.addView(row1);

        LinearLayout row2 = new LinearLayout(requireContext());
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.addView(metric(R.drawable.ic_biz_stok, R.color.warning,
            "Nilai Stok", Util.rupiah(r.nilaiStok), "Piutang " + Util.rupiah(r.piutang),
            R.color.on_surface), weight());
        row2.addView(metric(R.drawable.ic_biz_laba, R.color.income,
            "Laba Bulan Ini", Util.rupiah(r.labaBersihBulanIni), "Laba kotor " + Util.rupiah(r.labaKotorBulanIni),
            R.color.income), weight());
        konten.addView(row2);

        LinearLayout card = card();
        card.addView(body("Piutang " + Util.rupiah(r.piutang)
            + "\nUtang " + Util.rupiah(r.utang)
            + "\nArus kas bulan ini " + Util.rupiah(r.arusKasBulanIni)
            + "\nModal disetor " + Util.rupiah(r.modalDisetor)
            + " · Prive " + Util.rupiah(r.prive)));
        konten.addView(card);

        List<ModelBisnis.StokBaris> menipis = repo.stokMenipis();
        List<ModelBisnis.Batch> expiry = repo.batchExpiry(30);
        if (!menipis.isEmpty() || !expiry.isEmpty()) {
            LinearLayout warn = warnCard();
            LinearLayout head = new LinearLayout(requireContext());
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            ImageView wIkon = new ImageView(requireContext());
            wIkon.setImageResource(R.drawable.ic_biz_peringatan);
            wIkon.setImageTintList(ColorStateList.valueOf(requireContext().getColor(R.color.warning)));
            head.addView(wIkon, new LinearLayout.LayoutParams(dp(20), dp(20)));
            TextView wJudul = title("Peringatan Stok", 16, R.color.warning);
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            wlp.setMargins(dp(8), 0, 0, 0);
            head.addView(wJudul, wlp);
            warn.addView(head);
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

        konten.addView(action(R.drawable.ic_biz_jual, R.color.accent, "Jual", "Catat penjualan tunai atau bon", BisnisActivity.MODE_JUAL));
        konten.addView(action(R.drawable.ic_biz_restock, R.color.primary_light, "Restock / Beli", "Tambah stok dan batch baru", BisnisActivity.MODE_RESTOCK));
        konten.addView(action(R.drawable.ic_biz_produk, R.color.warning, "Produk", "Produk, varian, satuan, harga jual", BisnisActivity.MODE_PRODUK));
        konten.addView(action(R.drawable.ic_biz_stok, R.color.accent, "Stok", "Stok per varian dan detail batch", BisnisActivity.MODE_STOK));
        konten.addView(action(R.drawable.ic_biz_opname, R.color.primary_light, "Stok Opname", "Sesuaikan stok fisik dan selisih", BisnisActivity.MODE_OPNAME));
        konten.addView(action(R.drawable.ic_biz_biaya, R.color.expense, "Biaya Usaha", "Sewa, listrik, gaji, transport", BisnisActivity.MODE_BIAYA));
        konten.addView(action(R.drawable.ic_biz_bon, R.color.warning, "Piutang & Utang", "Bon pelanggan dan utang supplier", BisnisActivity.MODE_BON));
        konten.addView(action(R.drawable.ic_biz_kontak, R.color.accent, "Pelanggan & Supplier", "Data kontak dan riwayat", BisnisActivity.MODE_KONTAK));
        konten.addView(action(R.drawable.ic_biz_modal, R.color.primary_light, "Modal & Prive", "Setor modal dan tarik prive", BisnisActivity.MODE_MODAL));
        konten.addView(action(R.drawable.ic_biz_laba, R.color.income, "Laporan Bisnis", "Laba-rugi, arus kas, transaksi", BisnisActivity.MODE_LAPORAN));
        konten.addView(action(R.drawable.ic_unduh, R.color.primary_light, "Backup & Export", "Backup lengkap dan export data bisnis", BisnisActivity.MODE_BACKUP));
        LinearLayout ai = card();
        ai.setClickable(true);
        ai.setOnClickListener(x -> {
            Intent i = new Intent(requireContext(), TanyaAiActivity.class);
            i.putExtra(TanyaAiActivity.EXTRA_BISNIS, true);
            startActivity(i);
        });
        LinearLayout aiRow = new LinearLayout(requireContext());
        aiRow.setOrientation(LinearLayout.HORIZONTAL);
        aiRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tile = new LinearLayout(requireContext());
        tile.setGravity(Gravity.CENTER);
        tile.setBackgroundResource(R.drawable.bg_ikon_aksi);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(44), dp(44));
        tlp.setMargins(0, 0, dp(12), 0);
        tile.setLayoutParams(tlp);
        ImageView aiIkon = new ImageView(requireContext());
        aiIkon.setImageResource(R.drawable.ic_ai);
        aiIkon.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        tile.addView(aiIkon, new LinearLayout.LayoutParams(dp(24), dp(24)));
        aiRow.addView(tile);
        LinearLayout aiTeks = new LinearLayout(requireContext());
        aiTeks.setOrientation(LinearLayout.VERTICAL);
        aiTeks.addView(title("Tanya AI Bisnis", 16, R.color.on_surface));
        aiTeks.addView(body("Tanya stok, laba, piutang, dan strategi usaha"));
        aiRow.addView(aiTeks);
        ai.addView(aiRow);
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

    private View action(int ikon, int warna, String judul, String sub, String mode) {
        LinearLayout c = card();
        c.setClickable(true);
        c.setOnClickListener(x -> startActivity(BisnisActivity.intent(requireContext(), mode)));
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(ikonTile(ikon, warna, 44, 24));
        LinearLayout teks = new LinearLayout(requireContext());
        teks.setOrientation(LinearLayout.VERTICAL);
        teks.addView(title(judul, 15, R.color.on_surface));
        teks.addView(body(sub));
        row.addView(teks, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        ImageView panah = new ImageView(requireContext());
        panah.setImageResource(R.drawable.ic_chevron_kanan);
        panah.setImageTintList(ColorStateList.valueOf(requireContext().getColor(R.color.muted)));
        row.addView(panah, new LinearLayout.LayoutParams(dp(18), dp(18)));
        c.addView(row);
        return c;
    }

    private View metric(int ikon, int warna, String label, String value, String sub, int warnaValue) {
        LinearLayout c = card();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        c.setLayoutParams(lp);
        LinearLayout head = new LinearLayout(requireContext());
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(ikonTile(ikon, warna, 30, 17));
        TextView l = body(label);
        l.setPadding(dp(2), 0, 0, 0);
        head.addView(l);
        c.addView(head);
        TextView v = title(value, 17, warnaValue);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(0, dp(6), 0, 0);
        c.addView(v);
        c.addView(body(sub));
        return c;
    }

    /** Tile ikon vektor dengan wadah membulat (bg_ikon_kategori), gaya tahap 1/2. */
    private LinearLayout ikonTile(int drawable, int warna, int ukuran, int ikon) {
        LinearLayout tile = new LinearLayout(requireContext());
        tile.setGravity(Gravity.CENTER);
        tile.setBackgroundResource(R.drawable.bg_ikon_kategori);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(ukuran), dp(ukuran));
        lp.setMargins(0, 0, dp(10), 0);
        tile.setLayoutParams(lp);
        ImageView iv = new ImageView(requireContext());
        iv.setImageResource(drawable);
        iv.setImageTintList(ColorStateList.valueOf(requireContext().getColor(warna)));
        tile.addView(iv, new LinearLayout.LayoutParams(dp(ikon), dp(ikon)));
        return tile;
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

    /** Kartu banner peringatan: kaca amber sesuai mockup. */
    private LinearLayout warnCard() {
        LinearLayout c = new LinearLayout(requireContext());
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.bg_peringatan);
        c.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        c.setLayoutParams(lp);
        return c;
    }

    private TextView labelKecil(String text) {
        TextView t = new TextView(requireContext());
        t.setText(text);
        t.setTextSize(11);
        t.setLetterSpacing(0.12f);
        t.setTextColor(requireContext().getColor(R.color.muted));
        t.setPadding(0, dp(4), 0, 0);
        return t;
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
