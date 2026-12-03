package com.fatkhur.money.ocr;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parser baris struk: item = nama + harga (angka TERAKHIR di baris).
 * Buang: header toko, tanggal, jam, nomor telepon, kode item, total/kembalian, dll.
 */
public final class ParserStruk {

    public static class Item {
        public String nama;
        public long harga;
        public String barisAsli;

        public Item(String nama, long harga, String barisAsli) {
            this.nama = nama;
            this.harga = harga;
            this.barisAsli = barisAsli;
        }
    }

    /** Angka harga: 15.000 / 15,000 / 15000 / 15.000,00 */
    private static final Pattern POLA_ANGKA = Pattern.compile("\\d{1,3}(?:[.,]\\d{3})+(?:[.,]\\d{2})?|\\d{3,}(?:[.,]\\d{2})?|\\d");

    /** Baris yang jelas bukan item. */
    private static final Pattern BARIS_BUKAN_ITEM = Pattern.compile(
        "(?i)(^\\s*(total|sub\\s*total|kembalian|tunai|cash|change|bayar|non\\s?tunai|qris|debit|kredit|kartu|"
            + "tanggal|jam|kasir|nota|struk|invoice|receipt|terima\\s?kasih|thank|harga|qty|item|diskon|discount|"
            + "ppn|pb1|pajak|tax|npwp|no\\.?|www\\.|http|\\.com|telp|telepon|tel\\.?|alamat|point|poin|bonus|voucher|"
            + "member|grand|jumlah|sisa|dibayar|visa|master|e-?money|flazz|brizzi|tapcash|saldo|lunas|kembali|"
            + "gofood|grabfood|shopee|tokopedia|gopay|ovo|dana|linkaja|cashback|rounded|pembulatan))");

    /** Nomor telepon: 021-xxxx, +62xxx, 08xxx panjang, (021) xxx */
    private static final Pattern POLA_TELEPON = Pattern.compile(
        "(\\+?62|0)\\s?[\\d\\s\\-()]{7,}");

    private ParserStruk() { }

    public static List<Item> parse(List<String> baris) {
        List<Item> out = new ArrayList<>();
        for (String b : baris) {
            String s = bersih(b);
            if (s.length() < 3) continue;
            if (BARIS_BUKAN_ITEM.matcher(s).find()) continue;
            if (POLA_TELEPON.matcher(s).matches() || kandunganTelepon(s)) continue;

            // cari SEMUA angka; harga = angka TERAKHIR yang layak sebagai harga
            Matcher m = POLA_ANGKA.matcher(s);
            long harga = -1;
            int mulaiHarga = -1;
            while (m.find()) {
                long v = keAngka(m.group());
                // harga struk wajar: >= 100 dan bukan angka "jam/tanggal" panjang aneh
                if (v >= 100) {
                    harga = v;
                    mulaiHarga = m.start();
                }
            }
            if (harga <= 0 || mulaiHarga <= 0) continue;

            String nama = s.substring(0, mulaiHarga).replaceAll("[\\s.x*X*=:\\-–—]+$", "").trim();
            // buang kode murni angka / terlalu pendek / sisa angka di nama
            if (nama.length() < 2) continue;
            if (nama.matches("^[\\d\\s\\-./#]+$")) continue;           // kode numerik
            if (nama.matches(".*\\d{4,}.*")) continue;                 // ada angka panjang = kemungkinan kode/HP
            int huruf = 0;
            for (char c : nama.toCharArray()) if (Character.isLetter(c)) huruf++;
            if (huruf < 2) continue;                                   // minimal 2 huruf

            out.add(new Item(nama, harga, s));
        }
        return out;
    }

    /** "081234567890", "021-5551234", "(021) 555 1234" di tengah teks → buang barisnya. */
    private static boolean kandunganTelepon(String s) {
        Matcher m = Pattern.compile("(?:\\+?62|0)8\\d{7,12}").matcher(s);
        if (m.find()) return true;
        Matcher m2 = Pattern.compile("\\( ?0\\d{1,3} ?\\)\\s?[\\d\\s-]{6,}").matcher(s);
        return m2.find();
    }

    /** "15.000" → 15000 ; "15.000,50" → 15000 (desimal dibuang) ; "15000" → 15000 */
    private static long keAngka(String raw) {
        // pola Eropa/Indo: titik ribuan, koma desimal
        if (raw.contains(",") && raw.contains(".")) raw = raw.replaceAll("\\.", "").replaceAll(",.*$", "");
        else if (raw.contains(",")) {
            // "15,000" ambigu: 2-3 digit setelah koma dianggap desimal bila hanya 2 digit
            String[] p = raw.split(",");
            if (p.length == 2 && p[1].length() == 2) raw = p[0];
            else raw = raw.replace(",", "");
        } else raw = raw.replace(".", "");
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String bersih(String b) {
        return b.replace('\u00A0', ' ')
            .replace('|', ' ')
            .replaceAll("\\s+", " ")
            .trim();
    }
}
