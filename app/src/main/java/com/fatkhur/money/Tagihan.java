package com.fatkhur.money;

public class Tagihan {
    public long id;
    public String nama;
    public long nominal;
    public int hariKe; // tanggal jadwal tiap bulan (1..28)
    public long terakhirDicatat; // epoch millis, 0 = belum pernah

    public Tagihan(long id, String nama, long nominal, int hariKe, long terakhirDicatat) {
        this.id = id;
        this.nama = nama;
        this.nominal = nominal;
        this.hariKe = hariKe;
        this.terakhirDicatat = terakhirDicatat;
    }
}
