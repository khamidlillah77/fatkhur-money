package com.fatkhur.money;

public class Hutang {
    public long id;
    public int jenis; // 0 = hutang (kita berutang), 1 = piutang (kita dipinjami)
    public String nama;
    public long nominal;
    public long terbayar;
    public String keterangan;
    public long jatuhTempo; // 0 = tidak ada
    public long waktu;
    public long dompetId; // dompet default untuk pelunasan

    public Hutang(long id, int jenis, String nama, long nominal, long terbayar, String keterangan,
                  long jatuhTempo, long waktu, long dompetId) {
        this.id = id;
        this.jenis = jenis;
        this.nama = nama;
        this.nominal = nominal;
        this.terbayar = terbayar;
        this.keterangan = keterangan;
        this.jatuhTempo = jatuhTempo;
        this.waktu = waktu;
        this.dompetId = dompetId;
    }
}
