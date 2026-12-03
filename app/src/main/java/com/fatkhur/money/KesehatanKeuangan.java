package com.fatkhur.money;

/**
 * Analisis kesehatan keuangan berdasarkan pola 3 bulan terakhir.
 * Skor 0-100 dari 4 komponen:
 * - Rasio tabungan (50 poin): (masuk-keluar)/masuk bulan ini
 * - Konsistensi (20 poin): pengeluaran bulan ini vs rata-rata 2 bulan lalu
 * - Beban hutang (15 poin): hutang aktif vs pendapatan bulanan
 * - Cadangan dana (15 poin): total saldo vs pengeluaran bulanan (dana darurat)
 */
public final class KesehatanKeuangan {

    public static class Hasil {
        public int skor;
        public String label;
        public String warnaHex;
        public String pesan;
        public double rasioTabungan; // 0..1
        public long tabunganBulanIni;
        public int hariCadangan; // berapa hari bertahan dari saldo
        public int poinTabungan;   // maks 50
        public int poinKonsisten;  // maks 20
        public int poinHutang;     // maks 15
        public int poinCadangan;   // maks 15
    }

    private KesehatanKeuangan() { }

    public static Hasil hitung(DbHelper db) {
        long masuk = db.totalBulanIni()[0];
        long keluar = db.totalBulanIni()[1];
        long bulanLalu = db.totalKeluarBulanLalu(1);
        long duaBulanLalu = db.totalKeluarBulanLalu(2);
        long saldo = db.totalSaldo();

        Hasil h = new Hasil();

        // 1. Rasio tabungan (50)
        double rasio = masuk > 0 ? (double)(masuk - keluar) / masuk : 0;
        h.rasioTabungan = Math.max(0, rasio);
        int poinTabungan = (int) Math.round(Math.max(0, Math.min(1, rasio)) * 50);
        h.poinTabungan = poinTabungan;

        // 2. Konsistensi pengeluaran (20)
        long rataLalu = (bulanLalu + duaBulanLalu) / 2;
        int poinKonsisten = 14; // default bagus jika tidak ada pembanding
        if (rataLalu > 0 && keluar > 0) {
            double naik = (double) keluar / rataLalu;
            if (naik <= 1.0) poinKonsisten = 20;
            else if (naik <= 1.2) poinKonsisten = 14;
            else if (naik <= 1.5) poinKonsisten = 8;
            else poinKonsisten = 3;
        }

        // 3. Beban hutang (15)
        long totalHutang = 0;
        for (Hutang t : db.semuaHutang()) {
            if (t.jenis == 0) totalHutang += (t.nominal - t.terbayar);
        }
        int poinHutang = 15;
        if (masuk > 0 && totalHutang > 0) {
            double beban = (double) totalHutang / masuk;
            if (beban <= 0.5) poinHutang = 15;
            else if (beban <= 1.5) poinHutang = 10;
            else if (beban <= 3.0) poinHutang = 5;
            else poinHutang = 0;
        } else if (totalHutang > 0 && masuk <= 0) {
            poinHutang = 7;
        }

        // 4. Cadangan dana darurat (15): saldo menutup berapa hari pengeluaran
        long keluarHarian = Math.max(keluar / 30, bulanLalu / 30);
        h.hariCadangan = keluarHarian > 0 ? (int) (saldo / keluarHarian) : (saldo > 0 ? 90 : 0);
        int poinCadangan;
        if (h.hariCadangan >= 90) poinCadangan = 15;
        else if (h.hariCadangan >= 30) poinCadangan = 11;
        else if (h.hariCadangan >= 14) poinCadangan = 7;
        else if (h.hariCadangan > 0) poinCadangan = 3;
        else poinCadangan = 0;

        h.skor = poinTabungan + poinKonsisten + poinHutang + poinCadangan;
        h.poinKonsisten = poinKonsisten;
        h.poinHutang = poinHutang;
        h.poinCadangan = poinCadangan;
        h.tabunganBulanIni = Math.max(0, masuk - keluar);

        if (h.skor >= 80) {
            h.label = "Sangat Sehat";
            h.warnaHex = "#3DD68C";
            h.pesan = "Keuanganmu dalam kondisi prima. Pertahankan dan mulai pikirkan investasi.";
        } else if (h.skor >= 60) {
            h.label = "Sehat";
            h.warnaHex = "#8BC34A";
            h.pesan = "Cukup sehat. Perbaiki rasio tabungan untuk mencapai kondisi prima.";
        } else if (h.skor >= 40) {
            h.label = "Cukup";
            h.warnaHex = "#FFC24B";
            h.pesan = "Perlu perhatian. Coba kurangi 1-2 kategori pengeluaran terbesar.";
        } else if (h.skor >= 20) {
            h.label = "Waspada";
            h.warnaHex = "#FF9F43";
            h.pesan = "Pengeluaranmu mendekati atau melebihi pemasukan. Susun budget ketat.";
        } else {
            h.label = "Kritis";
            h.warnaHex = "#FF6B7A";
            h.pesan = "Kondisi kritis: utang menumpuk atau saldo habis. Prioritaskan lunasi hutang kecil.";
        }
        return h;
    }
}
