package com.fatkhur.money;

public class Kategori {
    public long id;
    public String nama;
    public String ikon;
    public int jenis; // 0 = pengeluaran, 1 = pemasukan

    public Kategori(long id, String nama, String ikon, int jenis) {
        this.id = id;
        this.nama = nama;
        this.ikon = ikon;
        this.jenis = jenis;
    }
}
