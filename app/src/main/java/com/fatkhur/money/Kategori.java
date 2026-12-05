package com.fatkhur.money;

public class Kategori {
    public long id;
    public String nama;
    public String ikon;
    public int jenis; // 0 = pengeluaran, 1 = pemasukan
    public long usahaId; // 0 = pribadi, 1 = usaha
    public String kelompok; // umum, penjualan, pembelian, biaya, modal, prive, piutang, utang

    public Kategori(long id, String nama, String ikon, int jenis) {
        this(id, nama, ikon, jenis, 0, "umum");
    }

    public Kategori(long id, String nama, String ikon, int jenis, long usahaId, String kelompok) {
        this.id = id;
        this.nama = nama;
        this.ikon = ikon;
        this.jenis = jenis;
        this.usahaId = usahaId;
        this.kelompok = kelompok == null ? "umum" : kelompok;
    }
}
