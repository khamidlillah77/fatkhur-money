package com.fatkhur.money;

public class Rutin {
    public final long id;
    public final String nama;
    public final long target;
    public final int periode;       // 0 harian, 1 mingguan, 2 bulanan
    public final long perPeriode;
    public final long terkumpul;
    public final boolean selesai;
    public final long dompetId; // dompet default untuk membayar

    public Rutin(long id, String nama, long target, int periode, long perPeriode, long terkumpul,
                 int selesai, long dompetId) {
        this.id = id;
        this.nama = nama;
        this.target = target;
        this.periode = periode;
        this.perPeriode = perPeriode;
        this.terkumpul = terkumpul;
        this.selesai = selesai != 0;
        this.dompetId = dompetId;
    }

    public int persen() {
        if (target <= 0) return 0;
        return (int) Math.min(100, terkumpul * 100 / target);
    }

    public String labelPeriode() {
        return periode == 0 ? "harian" : periode == 1 ? "mingguan" : "bulanan";
    }
}
