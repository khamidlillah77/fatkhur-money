package com.fatkhur.money;

public class Budget {
    public long id;
    public long kategoriId;
    public long batas; // per bulan, rupiah

    public Budget(long id, long kategoriId, long batas) {
        this.id = id;
        this.kategoriId = kategoriId;
        this.batas = batas;
    }
}
