package com.fatkhur.money;

import android.content.Context;

import java.util.HashMap;
import java.util.List;

/**
 * Menyusun ringkasan data keuangan pengguna dalam bentuk teks, untuk disuntikkan
 * ke konteks AI (system prompt). Tujuannya agar AI bisa menjawab berdasarkan
 * data nyata: saldo, pemasukan/pengeluaran, budget, hutang, cicilan, target.
 *
 * Catatan privasi: teks ini dikirim ke model (cloud). Hanya ringkasan angka dan
 * nama kategori/tagihan — tidak ada nomor rekening atau data rahasia lain.
 */
public final class KonteksKeuangan {

    private KonteksKeuangan() { }

    public static String buat(Context ctx) {
        DbHelper db = DbHelper.get(ctx);
        StringBuilder s = new StringBuilder();
        s.append("=== DATA KEUANGAN PENGGUNA (per hari ini) ===\n");

        s.append("Total saldo: ").append(Util.rupiah(db.totalSaldo())).append("\n");

        List<Dompet> dompet = db.semuaDompet();
        if (!dompet.isEmpty()) {
            s.append("Saldo per dompet: ");
            for (int i = 0; i < dompet.size(); i++) {
                Dompet d = dompet.get(i);
                if (i > 0) s.append(", ");
                s.append(d.nama).append(" ").append(Util.rupiah(db.saldoDompet(d)));
            }
            s.append("\n");
        }

        long[] bulan = db.totalBulanIni();
        s.append("Bulan ini — pemasukan ").append(Util.rupiah(bulan[0]))
            .append(", pengeluaran ").append(Util.rupiah(bulan[1]))
            .append(", selisih ").append(Util.rupiah(bulan[0] - bulan[1])).append("\n");

        HashMap<Long, Long> perKat = db.pengeluaranPerKategoriBulanIni();
        if (!perKat.isEmpty()) {
            s.append("Pengeluaran bulan ini per kategori: ");
            boolean pertama = true;
            for (HashMap.Entry<Long, Long> e : perKat.entrySet()) {
                Kategori k = db.kategoriById(e.getKey());
                if (k == null || e.getValue() == null || e.getValue() <= 0) continue;
                if (!pertama) s.append(", ");
                s.append(k.nama).append(" ").append(Util.rupiah(e.getValue()));
                pertama = false;
            }
            s.append("\n");
        }

        List<Budget> budget = db.semuaBudget();
        if (!budget.isEmpty()) {
            s.append("Budget bulanan: ");
            boolean pertama = true;
            for (Budget b : budget) {
                Kategori k = db.kategoriById(b.kategoriId);
                if (k == null) continue;
                long pakai = perKat.containsKey(b.kategoriId) ? perKat.get(b.kategoriId) : 0;
                if (!pertama) s.append(", ");
                s.append(k.nama).append(" ").append(Util.rupiah(pakai)).append(" / ").append(Util.rupiah(b.batas));
                pertama = false;
            }
            s.append("\n");
        }

        List<Hutang> hutang = db.semuaHutang();
        if (!hutang.isEmpty()) {
            s.append("Hutang/piutang:\n");
            for (Hutang h : hutang) {
                s.append("  - ").append(h.jenis == 0 ? "Hutang" : "Piutang").append(" ").append(h.nama)
                    .append(": total ").append(Util.rupiah(h.nominal))
                    .append(", terbayar ").append(Util.rupiah(h.terbayar))
                    .append(", sisa ").append(Util.rupiah(Math.max(0, h.nominal - h.terbayar)));
                if (h.jatuhTempo > 0) s.append(", jatuh tempo ").append(Util.tanggal(h.jatuhTempo));
                s.append("\n");
            }
        }

        List<Tagihan> tagihan = db.semuaTagihan();
        if (!tagihan.isEmpty()) {
            s.append("Tagihan bulanan: ");
            boolean pertama = true;
            for (Tagihan t : tagihan) {
                if (!pertama) s.append(", ");
                s.append(t.nama).append(" ").append(Util.rupiah(t.nominal)).append(" tiap tgl ").append(t.hariKe);
                pertama = false;
            }
            s.append("\n");
        }

        List<Rutin> rutin = db.semuaRutin();
        if (!rutin.isEmpty()) {
            s.append("Tagihan rutin / cicilan:\n");
            for (Rutin r : rutin) {
                s.append("  - ").append(r.nama).append(": target ").append(Util.rupiah(r.target))
                    .append(", terkumpul ").append(Util.rupiah(r.terkumpul))
                    .append(" (").append(r.persen()).append("%)")
                    .append(", cicilan ").append(Util.rupiah(r.perPeriode)).append(" / ").append(r.labelPeriode());
                if (r.selesai) s.append(" [LUNAS]");
                s.append("\n");
            }
        }

        List<Target> target = db.semuaTarget();
        if (!target.isEmpty()) {
            s.append("Target tabungan:\n");
            for (Target t : target) {
                s.append("  - ").append(t.nama).append(": ").append(Util.rupiah(t.terkumpul))
                    .append(" / ").append(Util.rupiah(t.nominalTarget)).append(" (").append(t.persen()).append("%)");
                if (t.selesai) s.append(" [TERCAPAI]");
                s.append("\n");
            }
        }

        // Daftar nama persis untuk protokol aksi (AI harus memakai nama ini).
        List<Kategori> katKeluar = db.kategoriByJenis(DbHelper.JENIS_KELUAR);
        if (!katKeluar.isEmpty()) {
            s.append("Daftar kategori pengeluaran: ");
            boolean pertama = true;
            for (Kategori k : katKeluar) {
                if (!pertama) s.append(", ");
                s.append(k.nama);
                pertama = false;
            }
            s.append("\n");
        }
        List<Kategori> katMasuk = db.kategoriByJenis(DbHelper.JENIS_MASUK);
        if (!katMasuk.isEmpty()) {
            s.append("Daftar kategori pemasukan: ");
            boolean pertama = true;
            for (Kategori k : katMasuk) {
                if (!pertama) s.append(", ");
                s.append(k.nama);
                pertama = false;
            }
            s.append("\n");
        }

        // Simulasi cicilan deterministik (dihitung lokal; AI hanya menarasikan).
        try {
            String sim = com.fatkhur.money.asisten.SimulasiCicilan.teks(ctx);
            if (sim != null && !sim.isEmpty()) {
                s.append(sim.replace("🧮 Simulasi cicilan (dihitung dari data aplikasimu):",
                    "Simulasi cicilan (hitungan lokal, sebutkan angka ini persis bila ditanya):")).append("\n");
            }
        } catch (Exception ignored) { }

        List<Transaksi> terbaru = db.pengeluaranTerbaru(8);
        if (!terbaru.isEmpty()) {
            s.append("Pengeluaran terakhir:\n");
            for (Transaksi t : terbaru) {
                Kategori k = db.kategoriById(t.kategoriId);
                String ket = t.keterangan == null || t.keterangan.isEmpty()
                    ? (k != null ? k.nama : "?") : t.keterangan;
                if (ket.length() > 60) ket = ket.substring(0, 60) + "…";
                s.append("  - ").append(Util.tanggal(t.waktu)).append(" ").append(ket)
                    .append(" ").append(Util.rupiah(t.nominal)).append("\n");
            }
        }

        s.append("=== AKHIR DATA ===");
        return s.toString();
    }
}
