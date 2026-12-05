package com.fatkhur.money;

public class Target {
    public final long id;
    public final String nama;
    public final String ikon;
    public final long nominalTarget;
    public final long terkumpul;
    public final boolean selesai;
    public final long dompetId; // dompet tabungan khusus target ini

    public Target(long id, String nama, String ikon, long nominalTarget, long terkumpul, int selesai, long dompetId) {
        this.id = id;
        this.nama = nama;
        this.ikon = ikon;
        this.nominalTarget = nominalTarget;
        this.terkumpul = terkumpul;
        this.selesai = selesai != 0;
        this.dompetId = dompetId;
    }

    public int persen() {
        if (nominalTarget <= 0) return 0;
        return (int) Math.min(100, terkumpul * 100 / nominalTarget);
    }
}
