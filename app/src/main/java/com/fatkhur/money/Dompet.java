package com.fatkhur.money;

public class Dompet {
    public long id;
    public String nama;
    public long saldo; // dalam rupiah, dihitung dari transaksi + saldo awal
    public long saldoAwal;

    public Dompet(long id, String nama, long saldoAwal) {
        this.id = id;
        this.nama = nama;
        this.saldoAwal = saldoAwal;
    }
}
