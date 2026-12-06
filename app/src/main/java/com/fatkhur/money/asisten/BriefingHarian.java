package com.fatkhur.money.asisten;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.fatkhur.money.Budget;
import com.fatkhur.money.DbHelper;
import com.fatkhur.money.Dompet;
import com.fatkhur.money.Hutang;
import com.fatkhur.money.Kategori;
import com.fatkhur.money.Tagihan;
import com.fatkhur.money.Util;
import com.fatkhur.money.bisnis.BisnisRepository;
import com.fatkhur.money.bisnis.ModelBisnis;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * Briefing harian yang dihitung LOKAL dan deterministik (tanpa AI):
 *  - tagihan jatuh tempo hari ini / ≤3 hari / sudah lewat & belum dicatat
 *  - piutang pribadi lewat jatuh tempo; piutang bisnis tertua (≥14 hari)
 *  - stok menipis / habis (aturan aplikasi: StokBaris.rendah())
 *  - penjualan kemarin vs rata-rata harian 28 hari sebelumnya
 *  - anggaran yang sudah terpakai ≥80%
 *  - anomali: pengeluaran kategori 7 hari terakhir > 2,5× rata-rata mingguan
 *    4 minggu sebelumnya (lantai Rp50rb agar tidak berisik)
 *  - proyeksi arus kas: hanya bila arus bersih bulan berjalan negatif dan
 *    datanya cukup (≥5 hari berjalan); tidak mengarang bila data kurang.
 *
 * Semua kegagalan → daftar kosong (aplikasi tetap normal tanpa briefing).
 */
public final class BriefingHarian {

    private BriefingHarian() { }

    private static final long LANTAI_ANOMALI = 50_000L;
    private static final long AMBANG_SALDO = 100_000L;

    public static List<String> hitung(Context ctx) {
        List<String> out = new ArrayList<>();
        try {
            DbHelper db = DbHelper.get(ctx);
            Calendar now = Calendar.getInstance();
            tagihan(db, now, out);
            piutangPribadi(db, now, out);
            anggaran(db, out);
            anomali(db, now, out);
            proyeksi(db, now, out);
            bisnis(ctx, now, out);
        } catch (Exception ignored) {
            // briefing bersifat tambahan; gagal = kosong
        }
        return out;
    }

    /** Briefing sebagai teks siap tampil (chat / notifikasi). "" bila kosong. */
    public static String teks(Context ctx) {
        List<String> baris = hitung(ctx);
        if (baris.isEmpty()) return "";
        StringBuilder s = new StringBuilder("☀️ Briefing hari ini:\n");
        for (String b : baris) s.append("• ").append(b).append("\n");
        return s.toString().trim();
    }

    /** Satu-dua baris pertama untuk notifikasi. "" bila kosong. */
    public static String ringkas(Context ctx) {
        List<String> baris = hitung(ctx);
        if (baris.isEmpty()) return "";
        String s = baris.get(0);
        if (baris.size() > 1) s += " · " + baris.get(1);
        if (baris.size() > 2) s += " · +" + (baris.size() - 2) + " lainnya";
        return s;
    }

    // ===== Komponen =====

    private static void tagihan(DbHelper db, Calendar now, List<String> out) {
        int hariIni = now.get(Calendar.DAY_OF_MONTH);
        Calendar awalBulan = (Calendar) now.clone();
        awalBulan.set(Calendar.DAY_OF_MONTH, 1);
        awalBulan.set(Calendar.HOUR_OF_DAY, 0);
        awalBulan.set(Calendar.MINUTE, 0);
        awalBulan.set(Calendar.SECOND, 0);
        awalBulan.set(Calendar.MILLISECOND, 0);
        for (Tagihan t : db.semuaTagihan()) {
            if (t.terakhirDicatat >= awalBulan.getTimeInMillis()) continue; // sudah dicatat bulan ini
            int sisa = t.hariKe - hariIni;
            if (sisa < 0) {
                out.add("Tagihan " + t.nama + " (" + Util.rupiah(t.nominal) + ") sudah lewat "
                    + (-sisa) + " hari dan belum dicatat");
            } else if (sisa == 0) {
                out.add("Tagihan " + t.nama + " (" + Util.rupiah(t.nominal) + ") jatuh tempo HARI INI");
            } else if (sisa <= 3) {
                out.add("Tagihan " + t.nama + " (" + Util.rupiah(t.nominal) + ") jatuh tempo "
                    + sisa + " hari lagi");
            }
        }
    }

    private static void piutangPribadi(DbHelper db, Calendar now, List<String> out) {
        long nowMs = now.getTimeInMillis();
        for (Hutang h : db.semuaHutang()) {
            if (h.jenis != 1 || h.jatuhTempo <= 0 || h.jatuhTempo >= nowMs) continue;
            long sisa = h.nominal - h.terbayar;
            if (sisa <= 0) continue;
            long hari = (nowMs - h.jatuhTempo) / 86_400_000L;
            out.add("Piutang " + h.nama + " " + Util.rupiah(sisa) + " sudah lewat jatuh tempo "
                + hari + " hari");
        }
    }

    private static void anggaran(DbHelper db, List<String> out) {
        HashMap<Long, Long> pakai = db.pengeluaranPerKategoriBulanIni();
        for (Budget b : db.semuaBudget()) {
            if (b.batas <= 0) continue;
            long p = pakai.containsKey(b.kategoriId) ? pakai.get(b.kategoriId) : 0;
            long persen = p * 100 / b.batas;
            if (persen < 80) continue;
            Kategori k = db.kategoriById(b.kategoriId);
            String nama = k != null ? k.nama : "Kategori";
            if (persen >= 100) {
                out.add("Anggaran " + nama + " MELEWATI batas: " + Util.rupiah(p)
                    + " dari " + Util.rupiah(b.batas));
            } else {
                out.add("Anggaran " + nama + " sudah terpakai " + persen + "% ("
                    + Util.rupiah(p) + " dari " + Util.rupiah(b.batas) + ")");
            }
        }
    }

    private static void anomali(DbHelper db, Calendar now, List<String> out) {
        long akhir = now.getTimeInMillis();
        long mulai7 = akhir - 7L * 86_400_000L;
        long mulai35 = akhir - 35L * 86_400_000L;
        HashMap<Long, Long> tujuh = jumlahPerKategori(db.db(), mulai7, akhir);
        HashMap<Long, Long> sebelumnya = jumlahPerKategori(db.db(), mulai35, mulai7);
        for (HashMap.Entry<Long, Long> e : tujuh.entrySet()) {
            long v7 = e.getValue() == null ? 0 : e.getValue();
            if (v7 < LANTAI_ANOMALI) continue;
            long vPrev = sebelumnya.containsKey(e.getKey()) ? sebelumnya.get(e.getKey()) : 0;
            double rataMingguan = vPrev / 4.0;
            if (rataMingguan <= 0) continue; // kategori baru: tidak cukup pembanding
            if (v7 > 2.5 * rataMingguan) {
                Kategori k = db.kategoriById(e.getKey());
                String nama = k != null ? k.nama : "Kategori";
                out.add("Pengeluaran " + nama + " melonjak: " + Util.rupiah(v7)
                    + " dalam 7 hari (biasanya ±" + Util.rupiah(Math.round(rataMingguan)) + "/minggu)");
            }
        }
    }

    private static HashMap<Long, Long> jumlahPerKategori(SQLiteDatabase sqldb, long dari, long sampai) {
        HashMap<Long, Long> out = new HashMap<>();
        Cursor c = sqldb.rawQuery(
            "SELECT kategori_id, COALESCE(SUM(nominal),0) FROM transaksi "
                + "WHERE jenis=0 AND usaha_id=0 AND waktu>=? AND waktu<? GROUP BY kategori_id",
            new String[]{String.valueOf(dari), String.valueOf(sampai)});
        try {
            while (c.moveToNext()) out.put(c.getLong(0), c.getLong(1));
        } finally {
            c.close();
        }
        return out;
    }

    private static void proyeksi(DbHelper db, Calendar now, List<String> out) {
        int hariBerjalan = now.get(Calendar.DAY_OF_MONTH);
        if (hariBerjalan < 5) return;
        long[] bulan = db.totalBulanIni();
        long bersih = bulan[0] - bulan[1];
        if (bersih >= 0) return;
        double bakarPerHari = (double) -bersih / hariBerjalan;
        if (bakarPerHari <= 0) return;
        Dompet utama = null;
        long saldoUtama = -1;
        for (Dompet d : db.semuaDompet()) {
            long s = db.saldoDompet(d);
            if (s > saldoUtama) { saldoUtama = s; utama = d; }
        }
        if (utama == null || saldoUtama <= AMBANG_SALDO) return;
        long hari = Math.round((saldoUtama - AMBANG_SALDO) / bakarPerHari);
        if (hari <= 0 || hari > 45) return;
        Calendar perkiraan = (Calendar) now.clone();
        perkiraan.add(Calendar.DAY_OF_MONTH, (int) hari);
        out.add("Proyeksi: dengan pola bulan ini, saldo " + utama.nama + " (" + Util.rupiah(saldoUtama)
            + ") bisa menipis di bawah " + Util.rupiah(AMBANG_SALDO) + " sekitar "
            + Util.tanggal(perkiraan.getTimeInMillis()));
    }

    private static void bisnis(Context ctx, Calendar now, List<String> out) {
        BisnisRepository repo = new BisnisRepository(ctx);
        if (!repo.adaUsaha()) return;

        // stok menipis / habis
        List<ModelBisnis.StokBaris> menipis = repo.stokMenipis();
        if (!menipis.isEmpty()) {
            int habis = 0;
            for (ModelBisnis.StokBaris s : menipis) if (s.qty <= 0) habis++;
            StringBuilder sb = new StringBuilder();
            sb.append("Stok: ").append(menipis.size()).append(" produk menipis");
            if (habis > 0) sb.append(", ").append(habis).append(" HABIS");
            ModelBisnis.StokBaris p = menipis.get(0);
            sb.append(" — mis. ").append(p.produkNama)
                .append(p.varianNama.isEmpty() ? "" : " · " + p.varianNama)
                .append(" sisa ").append(p.qty).append(" ").append(p.satuan);
            out.add(sb.toString());
        }

        // penjualan kemarin vs rata-rata harian 28 hari sebelumnya
        SQLiteDatabase sqldb = repo.db();
        Calendar km = (Calendar) now.clone();
        km.set(Calendar.HOUR_OF_DAY, 0); km.set(Calendar.MINUTE, 0);
        km.set(Calendar.SECOND, 0); km.set(Calendar.MILLISECOND, 0);
        long awalKemarin = km.getTimeInMillis() - 86_400_000L;
        long awalHariIni = km.getTimeInMillis();
        long kemarin = scalar(sqldb,
            "SELECT COALESCE(SUM(total),0) FROM penjualan WHERE void=0 AND retur=0 AND tanggal>=? AND tanggal<?",
            awalKemarin, awalHariIni);
        long total28 = scalar(sqldb,
            "SELECT COALESCE(SUM(total),0) FROM penjualan WHERE void=0 AND retur=0 AND tanggal>=? AND tanggal<?",
            awalKemarin - 28L * 86_400_000L, awalKemarin);
        if (total28 > 0) {
            double rata = total28 / 28.0;
            if (rata > 0) {
                long persen = Math.round(kemarin * 100.0 / rata) - 100;
                out.add(String.format(Locale.ROOT,
                    "Penjualan kemarin %s (%s dari rata-rata harian %s)",
                    Util.rupiah(kemarin),
                    (persen >= 0 ? "+" : "") + persen + "%",
                    Util.rupiah(Math.round(rata))));
            }
        }

        // piutang bisnis tertua
        ModelBisnis.Bon tertua = null;
        for (ModelBisnis.Bon b : repo.piutang()) {
            if (tertua == null || b.tanggal < tertua.tanggal) tertua = b;
        }
        if (tertua != null) {
            long umur = (now.getTimeInMillis() - tertua.tanggal) / 86_400_000L;
            if (umur >= 14) {
                out.add("Piutang bisnis tertua: " + tertua.nama + " " + Util.rupiah(tertua.sisa())
                    + ", sudah " + umur + " hari belum lunas");
            }
        }
    }

    private static long scalar(SQLiteDatabase sqldb, String sql, long a, long b) {
        Cursor c = sqldb.rawQuery(sql, new String[]{String.valueOf(a), String.valueOf(b)});
        try {
            return c.moveToFirst() ? c.getLong(0) : 0;
        } finally {
            c.close();
        }
    }
}
