package com.fatkhur.money.asisten;

import android.content.Context;

import com.fatkhur.money.DbHelper;
import com.fatkhur.money.Rutin;
import com.fatkhur.money.Util;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Simulasi cicilan yang dihitung LOKAL dan deterministik dari data Rutin
 * (di aplikasi ini "cicilan" = entri Rutin: target total, cicilan per periode,
 * jumlah terkumpul). AI hanya menarasikan angka dari hitungan ini.
 *
 * Catatan kejujuran angka: data Rutin tidak menyimpan suku bunga, jadi
 * simulasi melaporkan penghematan WAKTU (periode & perkiraan tanggal lunas),
 * bukan bunga. Bila kelak ada data bunga, rumusnya tinggal ditambah di sini.
 */
public final class SimulasiCicilan {

    private SimulasiCicilan() { }

    public static final long[] EKSTRA_BULANAN = {100_000L, 200_000L, 500_000L};

    public static class Hasil {
        public Rutin rutin;
        public long sisa;
        public long kaliSekarang;
        public long tanggalLunasSekarang;
        /** per ekstra bulanan: [ekstra, kaliBaru, periodeDihemat, tanggalLunasBaru] */
        public final List<long[]> perEkstra = new ArrayList<>();
    }

    public static List<Hasil> hitung(Context ctx) {
        List<Hasil> out = new ArrayList<>();
        try {
            DbHelper db = DbHelper.get(ctx);
            for (Rutin r : db.semuaRutin()) {
                if (r.selesai || r.perPeriode <= 0) continue;
                long sisa = r.target - r.terkumpul;
                if (sisa <= 0) continue;
                Hasil h = new Hasil();
                h.rutin = r;
                h.sisa = sisa;
                h.kaliSekarang = ceilDiv(sisa, r.perPeriode);
                h.tanggalLunasSekarang = tambahPeriode(System.currentTimeMillis(), r.periode, h.kaliSekarang);
                for (long ekstraBulan : EKSTRA_BULANAN) {
                    long ekstraPer = ekstraPerPeriode(ekstraBulan, r.periode);
                    if (ekstraPer <= 0) continue;
                    long kaliBaru = ceilDiv(sisa, r.perPeriode + ekstraPer);
                    h.perEkstra.add(new long[]{ekstraBulan, kaliBaru, h.kaliSekarang - kaliBaru,
                        tambahPeriode(System.currentTimeMillis(), r.periode, kaliBaru)});
                }
                out.add(h);
            }
        } catch (Exception ignored) {
            // simulasi tambahan; gagal = kosong
        }
        return out;
    }

    /** Ringkasan teks semua cicilan aktif (untuk chip chat & konteks AI). "" bila tak ada. */
    public static String teks(Context ctx) {
        List<Hasil> semua = hitung(ctx);
        if (semua.isEmpty()) return "";
        StringBuilder s = new StringBuilder("🧮 Simulasi cicilan (dihitung dari data aplikasimu):\n");
        for (Hasil h : semua) {
            s.append("• ").append(h.rutin.nama).append(": sisa ").append(Util.rupiah(h.sisa))
                .append(", cicilan ").append(Util.rupiah(h.rutin.perPeriode)).append("/").append(h.rutin.labelPeriode())
                .append(" → ").append(h.kaliSekarang).append("× lagi, lunas ±")
                .append(Util.tanggal(h.tanggalLunasSekarang)).append("\n");
            for (long[] e : h.perEkstra) {
                if (e[2] <= 0) continue;
                s.append("   +").append(Util.rupiah(e[0])).append("/bulan → ")
                    .append(e[1]).append("× lagi (hemat ").append(e[2]).append(" periode), lunas ±")
                    .append(Util.tanggal(e[3])).append("\n");
            }
        }
        s.append("Catatan: data cicilan di aplikasi tidak memuat bunga, jadi yang dihemat adalah waktu lunas, bukan bunga.");
        return s.toString();
    }

    private static long ceilDiv(long a, long b) {
        return (a + b - 1) / b;
    }

    /** Ekstra per bulan → ekstra per periode cicilan. */
    private static long ekstraPerPeriode(long ekstraBulan, int periode) {
        switch (periode) {
            case 0: return Math.max(1, ekstraBulan / 30);       // harian
            case 1: return Math.max(1, ekstraBulan * 7 / 30);   // mingguan
            default: return ekstraBulan;                        // bulanan
        }
    }

    private static long tambahPeriode(long dariMs, int periode, long kali) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(dariMs);
        switch (periode) {
            case 0: c.add(Calendar.DAY_OF_MONTH, (int) kali); break;
            case 1: c.add(Calendar.DAY_OF_MONTH, (int) (kali * 7)); break;
            default: c.add(Calendar.MONTH, (int) kali); break;
        }
        return c.getTimeInMillis();
    }
}
