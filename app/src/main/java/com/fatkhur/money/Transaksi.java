package com.fatkhur.money;

public class Transaksi {
    public long id;
    public int jenis; // 0 = pengeluaran, 1 = pemasukan
    public long nominal;
    public long kategoriId;
    public long dompetId;
    public String keterangan;
    public long waktu; // epoch millis

    public Transaksi(long id, int jenis, long nominal, long kategoriId, long dompetId, String keterangan, long waktu) {
        this.id = id;
        this.jenis = jenis;
        this.nominal = nominal;
        this.kategoriId = kategoriId;
        this.dompetId = dompetId;
        this.keterangan = keterangan;
        this.waktu = waktu;
    }
}
