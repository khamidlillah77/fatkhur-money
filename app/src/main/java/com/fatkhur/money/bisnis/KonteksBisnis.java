package com.fatkhur.money.bisnis;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.fatkhur.money.Util;

import java.util.ArrayList;
import java.util.HashMap;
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
            s.append("Penjualan per produk bulan ini (dengan margin):\n");
            int n = 0;
            for (ModelBisnis.PenjualanVarian p : top) {
                if (n++ >= 10) break;
                long margin = p.omzet > 0 ? Math.round(p.labaKotor() * 100.0 / p.omzet) : 0;
                s.append("  - ").append(p.produkNama)
                    .append(p.varianNama.isEmpty() ? "" : " · " + p.varianNama)
                    .append(": ").append(p.qtyDasar).append(" ").append(p.satuanDasar)
                    .append(", omzet ").append(Util.rupiah(p.omzet))
                    .append(", laba kotor ").append(Util.rupiah(p.labaKotor()))
                    .append(", margin ").append(margin).append("%\n");
            }
        }

        // Stok lambat: masih ada stok tapi tidak terjual ≥30 hari (dihitung lokal).
        try {
            List<String> lambat = stokLambat(repo);
            if (!lambat.isEmpty()) {
                s.append("Stok lambat (tidak bergerak ≥30 hari, modal tertahan):\n");
                for (String l : lambat) s.append("  - ").append(l).append("\n");
            }
        } catch (Exception ignored) { }

        // Daftar varian (nama persis untuk usulan restock).
        try {
            List<ModelBisnis.StokBaris> semuaStok = repo.stok();
            if (!semuaStok.isEmpty()) {
                s.append("Daftar produk & stok saat ini: ");
                int n = 0;
                for (ModelBisnis.StokBaris b : semuaStok) {
                    if (n++ >= 25) break;
                    if (n > 1) s.append("; ");
                    s.append(b.produkNama)
                        .append(b.varianNama.isEmpty() ? "" : " · " + b.varianNama)
                        .append(" (").append(b.qty).append(" ").append(b.satuan).append(")");
                }
                s.append("\n");
            }
        } catch (Exception ignored) { }

        List<ModelBisnis.Bon> piutang = repo.piutang();
        if (!piutang.isEmpty()) {
            s.append("Piutang pelanggan (dengan umur):\n");
            int n = 0;
            long now = System.currentTimeMillis();
            for (ModelBisnis.Bon b : piutang) {
                if (n++ >= 10) break;
                long umur = Math.max(0, (now - b.tanggal) / 86_400_000L);
                s.append("  - ").append(b.nama).append(": sisa ").append(Util.rupiah(b.sisa()))
                    .append(", sudah ").append(umur).append(" hari").append("\n");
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

    /**
     * Varian berstok yang penjualan terakhirnya ≥30 hari lalu (atau belum
     * pernah terjual), diurutkan dari modal tertahan terbesar. Maks 8 baris.
     */
    private static List<String> stokLambat(BisnisRepository repo) {
        List<String> out = new ArrayList<>();
        SQLiteDatabase sqldb = repo.db();
        HashMap<Long, Long> jualTerakhir = new HashMap<>();
        Cursor c = sqldb.rawQuery(
            "SELECT pi.varian_id, MAX(p.tanggal) FROM penjualan_item pi "
                + "JOIN penjualan p ON p.id=pi.penjualan_id "
                + "WHERE p.void=0 AND p.retur=0 GROUP BY pi.varian_id", null);
        try {
            while (c.moveToNext()) jualTerakhir.put(c.getLong(0), c.getLong(1));
        } finally {
            c.close();
        }
        long batas = System.currentTimeMillis() - 30L * 86_400_000L;
        List<ModelBisnis.StokBaris> kandidat = new ArrayList<>();
        for (ModelBisnis.StokBaris b : repo.stok()) {
            if (b.qty <= 0) continue;
            Long terakhir = jualTerakhir.get(b.varianId);
            if (terakhir == null || terakhir < batas) kandidat.add(b);
        }
        kandidat.sort((a, b) -> Long.compare(b.nilai, a.nilai));
        for (ModelBisnis.StokBaris b : kandidat) {
            if (out.size() >= 8) break;
            Long terakhir = jualTerakhir.get(b.varianId);
            String kapan = terakhir == null ? "belum pernah terjual"
                : "terakhir terjual " + ((System.currentTimeMillis() - terakhir) / 86_400_000L) + " hari lalu";
            out.add(b.produkNama + (b.varianNama.isEmpty() ? "" : " · " + b.varianNama)
                + ": stok " + b.qty + " " + b.satuan + ", modal tertahan " + Util.rupiah(b.nilai)
                + ", " + kapan);
        }
        return out;
    }
}