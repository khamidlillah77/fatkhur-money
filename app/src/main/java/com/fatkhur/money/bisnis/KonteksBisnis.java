package com.fatkhur.money.bisnis;

import android.content.Context;

import com.fatkhur.money.Util;

import java.util.List;

/** Ringkasan data bisnis untuk konteks AI. Hanya dipakai saat pengguna membuka
 *  "Tanya AI Bisnis", sehingga data pribadi tetap terpisah. */
public final class KonteksBisnis {

    private KonteksBisnis() { }

    public static String buat(Context ctx) {
        BisnisRepository repo = new BisnisRepository(ctx);
        if (!repo.adaUsaha()) {
            return "=== DATA BISNIS ===\nBelum ada usaha yang disiapkan.\n=== AKHIR DATA BISNIS ===";
        }
        StringBuilder s = new StringBuilder("=== DATA BISNIS (per hari ini) ===\n");
        s.append("Nama usaha: ").append(repo.namaUsaha()).append("\n");

        ModelBisnis.Ringkasan r = repo.ringkasan();
        s.append("Kas usaha: ").append(Util.rupiah(r.kas)).append("\n");
        s.append("Nilai stok: ").append(Util.rupiah(r.nilaiStok)).append("\n");
        s.append("Piutang: ").append(Util.rupiah(r.piutang))
            .append(", utang: ").append(Util.rupiah(r.utang)).append("\n");
        s.append("Penjualan hari ini: ").append(Util.rupiah(r.penjualanHariIni))
            .append(", bulan ini: ").append(Util.rupiah(r.penjualanBulanIni)).append("\n");
        s.append("Laba kotor bulan ini: ").append(Util.rupiah(r.labaKotorBulanIni))
            .append(", laba bersih: ").append(Util.rupiah(r.labaBersihBulanIni)).append("\n");
        s.append("Arus kas bulan ini: ").append(Util.rupiah(r.arusKasBulanIni)).append("\n");
        s.append("Modal disetor: ").append(Util.rupiah(r.modalDisetor))
            .append(", prive: ").append(Util.rupiah(r.prive)).append("\n");
        s.append("Aset bersih usaha: ").append(Util.rupiah(r.asetBersih)).append("\n");

        List<ModelBisnis.StokBaris> menipis = repo.stokMenipis();
        if (!menipis.isEmpty()) {
            s.append("Stok menipis:\n");
            int n = 0;
            for (ModelBisnis.StokBaris b : menipis) {
                if (n++ >= 8) break;
                s.append("  - ").append(b.produkNama)
                    .append(b.varianNama.isEmpty() ? "" : " · " + b.varianNama)
                    .append(": ").append(b.qty).append(" ").append(b.satuan).append("\n");
            }
        }

        List<ModelBisnis.PenjualanVarian> top = repo.penjualanPerVarianBulanIni();
        if (!top.isEmpty()) {
            s.append("Penjualan per produk bulan ini:\n");
            int n = 0;
            for (ModelBisnis.PenjualanVarian p : top) {
                if (n++ >= 10) break;
                s.append("  - ").append(p.produkNama)
                    .append(p.varianNama.isEmpty() ? "" : " · " + p.varianNama)
                    .append(": ").append(p.qtyDasar).append(" ").append(p.satuanDasar)
                    .append(", omzet ").append(Util.rupiah(p.omzet))
                    .append(", laba kotor ").append(Util.rupiah(p.labaKotor())).append("\n");
            }
        }

        List<ModelBisnis.Bon> piutang = repo.piutang();
        if (!piutang.isEmpty()) {
            s.append("Piutang pelanggan:\n");
            int n = 0;
            for (ModelBisnis.Bon b : piutang) {
                if (n++ >= 10) break;
                s.append("  - ").append(b.nama).append(": sisa ").append(Util.rupiah(b.sisa())).append("\n");
            }
        }
        List<ModelBisnis.Bon> utang = repo.utang();
        if (!utang.isEmpty()) {
            s.append("Utang supplier:\n");
            int n = 0;
            for (ModelBisnis.Bon b : utang) {
                if (n++ >= 10) break;
                s.append("  - ").append(b.nama).append(": sisa ").append(Util.rupiah(b.sisa())).append("\n");
            }
        }
        s.append("=== AKHIR DATA BISNIS ===");
        return s.toString();
    }
}