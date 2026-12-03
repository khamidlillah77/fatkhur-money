package com.fatkhur.money.ocr;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parser baris struk: memilah nama barang vs harga, dan buang baris non-item
 * (header toko, tanggal, total, kembalian, tunai, dll).
 */
public final class ParserStruk {

    public static class Item {
        public String nama;
        public long harga;
        public String barisAsli;

        Item(String nama, long harga, String barisAsli) {
            this.nama = nama;
            this.harga = harga;
            this.barisAsli = barisAsli;
        }
    }

    // Harga dengan pemisah ribuan: 15.000 / 15,000 / 15000 — dilarang di awal/akhir baris tanpa nama
    private static final Pattern POLA_HARGA = Pattern.compile("(\\d{1,3}(?:[.,]\\d{3})+|\\d{3,})");
    // Baris yang jelas bukan item
    private static final Pattern BARIS_BUKAN_ITEM = Pattern.compile(
        "(?i)(total|subtotal|sub total|kembalian|tunai|cash|change|bayar|non ?tunai|qris|debit|kredit|kartu|"
            + "tanggal|jam|kasir|nota|struk|invoice|receipt|terima ?kasih|thank|harga|qty|item|diskon|discount|"
            + "ppn|pb1|pajak|tax|npwp|no\\.|www\\.|http|\\.com|telp|telepon|alamat|point|poin|bonus|voucher|"
            + " member|grand|jumlah|sisa|dibayar|visa|master|e-money|flazz|brizzi|tapcash| saldo)");

    private ParserStruk() { }

    public static List<Item> parse(List<String> baris) {
        List<Item> out = new ArrayList<>();
        for (String b : baris) {
            String s = bersih(b);
            if (s.isEmpty()) continue;
            if (BARIS_BUKAN_ITEM.matcher(s).find()) continue;

            Matcher m = POLA_HARGA.matcher(s);
            long harga = -1;
            int mulaiHarga = -1;
            while (m.find()) {
                String angka = m.group(1).replaceAll("[.,]", "");
                long v = Long.parseLong(angka);
                if (v >= 100) { // harga struk minimal ratusan; buang angka qty kecil
                    harga = v;
                    mulaiHarga = m.start();
                }
            }
            if (harga <= 0 || mulaiHarga <= 0) continue;

            String nama = s.substring(0, mulaiHarga).replaceAll("[\\s.x*×=:\\-]+$", "").trim();
            if (nama.length() < 2) continue;
            if (nama.matches(".*\\d{2,}.*") && nama.length() < 4) continue; // mungkin kode, bukan nama

            out.add(new Item(nama, harga, s));
        }
        return out;
    }

    private static String bersih(String b) {
        return b.replace('\u00A0', ' ')
            .replace('|', ' ')
            .replaceAll("\\s+", " ")
            .trim();
    }
}
