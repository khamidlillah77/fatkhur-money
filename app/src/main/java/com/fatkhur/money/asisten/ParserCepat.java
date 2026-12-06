package com.fatkhur.money.asisten;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parser lokal sederhana pola "nama + nominal" untuk input super cepat,
 * mis. "jajan 35rb, parkir 5rb, bensin 50rb" → 3 usulan transaksi keluar.
 *
 * Dipakai sebagai jalur cepat/cadangan: hasilnya SELALU berupa usulan
 * {@link AksiAi.Usulan} yang tetap harus dikonfirmasi pengguna di kartu.
 *
 * Aturan nominal (kebiasaan catat cepat di Indonesia):
 *  - "35rb" / "35 ribu" / "35k"  → 35.000
 *  - "1,5jt" / "2jt" / "1.5 juta" → 1.500.000 / 2.000.000
 *  - "Rp50.000" / "50.000"       → 50.000 (titik = pemisah ribuan)
 *  - "50000"                     → 50.000 (angka penuh)
 *  - angka polos < 1000 ("parkir 5") dianggap ribuan → 5.000
 */
public final class ParserCepat {

    private ParserCepat() { }

    private static final Pattern POLA_JUTA =
        Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(jt|juta)\\b");
    private static final Pattern POLA_RIBU =
        Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(rb|ribu|k)\\b");
    private static final Pattern POLA_RP =
        Pattern.compile("rp\\s*(\\d{1,3}(?:\\.\\d{3})+|\\d+)");
    private static final Pattern POLA_RIBUAN_BERTITIK =
        Pattern.compile("\\b(\\d{1,3}(?:\\.\\d{3})+)\\b");
    private static final Pattern POLA_ANGKA =
        Pattern.compile("\\b(\\d{3,})\\b");
    private static final Pattern POLA_ANGKA_KECIL =
        Pattern.compile("\\b(\\d{1,3})\\b");

    /** Kata yang menandakan pesan adalah pertanyaan, bukan perintah catat. */
    public static boolean tampakSepertiPertanyaan(String teks) {
        if (teks == null) return true;
        String t = teks.trim().toLowerCase(Locale.ROOT);
        if (t.contains("?")) return true;
        String[] kata = {"berapa", "bagaimana", "gimana", "kenapa", "mengapa", "apakah",
            "apa ", "kapan", "siapa", "saran", "jelaskan", "tolong hitung", "bandingkan",
            "lebih baik", "sebaiknya", "menurutmu", "pendapat"};
        for (String k : kata) if (t.startsWith(k) || t.contains(" " + k)) return true;
        return false;
    }

    /** Urai teks bebas menjadi usulan transaksi. Kosong bila tak ada pola yang cocok. */
    public static List<AksiAi.Usulan> parse(String teks) {
        List<AksiAi.Usulan> out = new ArrayList<>();
        if (teks == null) return out;
        String[] segmen = teks.split("[,;\\n]|\\s+dan\\s+", -1);
        for (String seg : segmen) {
            AksiAi.Usulan u = parseSegmen(seg.trim());
            if (u != null) out.add(u);
        }
        return out;
    }

    private static AksiAi.Usulan parseSegmen(String seg) {
        if (seg.isEmpty() || seg.length() > 80) return null;
        String bawah = seg.toLowerCase(Locale.ROOT);
        long nominal = 0;
        int[] rentang = null; // [mulai, akhir) token nominal di string bawah

        Matcher m = POLA_JUTA.matcher(bawah);
        if (m.find()) {
            nominal = Math.round(Double.parseDouble(m.group(1).replace(',', '.')) * 1_000_000d);
            rentang = new int[]{m.start(), m.end()};
        }
        if (rentang == null) {
            m = POLA_RIBU.matcher(bawah);
            if (m.find()) {
                nominal = Math.round(Double.parseDouble(m.group(1).replace(',', '.')) * 1_000d);
                rentang = new int[]{m.start(), m.end()};
            }
        }
        if (rentang == null) {
            m = POLA_RP.matcher(bawah);
            if (m.find()) {
                nominal = parseAngka(m.group(1));
                rentang = new int[]{m.start(), m.end()};
            }
        }
        if (rentang == null) {
            m = POLA_RIBUAN_BERTITIK.matcher(bawah);
            if (m.find()) {
                nominal = parseAngka(m.group(1));
                rentang = new int[]{m.start(), m.end()};
            }
        }
        if (rentang == null) {
            m = POLA_ANGKA.matcher(bawah);
            if (m.find()) {
                nominal = parseAngka(m.group(1));
                rentang = new int[]{m.start(), m.end()};
            }
        }
        if (rentang == null) {
            m = POLA_ANGKA_KECIL.matcher(bawah);
            if (m.find()) {
                nominal = parseAngka(m.group(1)) * 1_000L; // slang: "parkir 5" = Rp5.000
                rentang = new int[]{m.start(), m.end()};
            }
        }
        if (rentang == null || nominal <= 0) return null;

        String nama = (seg.substring(0, rentang[0]) + " " + seg.substring(rentang[1])).trim();
        nama = nama.replaceAll("\\s+", " ")
            .replaceAll("^(buat|untuk|beli|bayar|rp)\\s+", "").trim();
        if (nama.length() < 2) return null;
        nama = nama.substring(0, 1).toUpperCase(Locale.ROOT) + nama.substring(1);

        AksiAi.Usulan u = new AksiAi.Usulan();
        u.tipe = "transaksi";
        String nb = nama.toLowerCase(Locale.ROOT);
        u.jenis = (nb.contains("gaji") || nb.contains("masuk") || nb.contains("terima")
            || nb.contains("dapat") || nb.contains("bonus")) ? "masuk" : "keluar";
        u.nominal = nominal;
        // Label cukup intinya (1–2 kata), sama seperti usulan dari AI;
        // penyelarasan ke nama kategori resmi dilakukan AksiAi.rapikan di UI.
        String inti = AksiAi.intiLabel(nama, 2);
        u.kategori = inti.isEmpty() ? nama : inti;
        u.keterangan = u.kategori;
        return u;
    }

    private static long parseAngka(String s) {
        try {
            return Long.parseLong(s.replace(".", "").replace(",", ""));
        } catch (Exception e) {
            return 0;
        }
    }
}
