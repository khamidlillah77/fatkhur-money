package com.fatkhur.money;

public class Dompet {
    public long id;
    public String nama;
    public long saldo; // dalam rupiah, dihitung dari transaksi + saldo awal
    public long saldoAwal;
    public long usahaId; // 0 = pribadi, 1 = usaha

    public Dompet(long id, String nama, long saldoAwal) {
        this(id, nama, saldoAwal, 0);
    }

    public Dompet(long id, String nama, long saldoAwal, long usahaId) {
        this.id = id;
        this.nama = nama;
        this.saldoAwal = saldoAwal;
        this.usahaId = usahaId;
    }

    public boolean usaha() {
        return usahaId > 0;
    }
}
