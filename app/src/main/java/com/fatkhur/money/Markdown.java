package com.fatkhur.money;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Perender Markdown ringan untuk balon chat AI.
 *
 * Mendukung: heading (#..######), tebal (**..** / __..__), miring (*..* / _.._),
 * coret (~~..~~), kode inline (`..`) dan blok kode (```), daftar berpoin (-, *, +)
 * serta daftar bernomor (1. / 1)).
 */
public final class Markdown {

    private Markdown() {
    }

    private static final Pattern POLA_HEADING = Pattern.compile("^(#{1,6})\\s+(.*)$");
    private static final Pattern POLA_POIN = Pattern.compile("^(\\s*)([-*+])\\s+(.*)$");
    private static final Pattern POLA_NOMOR = Pattern.compile("^(\\s*)(\\d+)[.)]\\s+(.*)$");

    private static final int WARNA_KODE = 0x33FFFFFF;

    public static CharSequence rapi(String sumber) {
        SpannableStringBuilder keluar = new SpannableStringBuilder();
        if (sumber == null) {
            return keluar;
        }
        String bersih = sumber.replace("\r\n", "\n").replace('\r', '\n');
        String[] baris = bersih.split("\n", -1);
        boolean dalamKode = false;

        for (String asli : baris) {
            String trim = asli.trim();

            if (trim.startsWith("```")) {
                dalamKode = !dalamKode;
                continue;
            }

            if (dalamKode) {
                int awal = keluar.length();
                keluar.append(asli);
                keluar.setSpan(new TypefaceSpan("monospace"), awal, keluar.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                keluar.setSpan(new BackgroundColorSpan(WARNA_KODE), awal, keluar.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                keluar.append("\n");
                continue;
            }

            Matcher heading = POLA_HEADING.matcher(trim);
            if (heading.matches()) {
                int level = heading.group(1).length();
                int awal = keluar.length();
                inline(keluar, heading.group(2));
                keluar.setSpan(new StyleSpan(Typeface.BOLD), awal, keluar.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                keluar.setSpan(new RelativeSizeSpan(1.0f + (7 - level) * 0.05f), awal,
                        keluar.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                keluar.append("\n");
                continue;
            }

            Matcher poin = POLA_POIN.matcher(asli);
            if (poin.matches()) {
                keluar.append(indentasi(poin.group(1))).append("•  ");
                inline(keluar, poin.group(3));
                keluar.append("\n");
                continue;
            }

            Matcher nomor = POLA_NOMOR.matcher(asli);
            if (nomor.matches()) {
                keluar.append(indentasi(nomor.group(1)))
                        .append(nomor.group(2)).append(". ");
                inline(keluar, nomor.group(3));
                keluar.append("\n");
                continue;
            }

            inline(keluar, asli);
            keluar.append("\n");
        }

        if (keluar.length() > 0 && keluar.charAt(keluar.length() - 1) == '\n') {
            keluar.delete(keluar.length() - 1, keluar.length());
        }
        return keluar;
    }

    private static String indentasi(String spasi) {
        if (spasi == null || spasi.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < spasi.length(); i++) {
            sb.append(spasi.charAt(i) == '\t' ? "    " : " ");
        }
        return sb.toString();
    }

    private static void inline(SpannableStringBuilder keluar, String s) {
        int i = 0;
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);

            if (c == '`') {
                int j = s.indexOf('`', i + 1);
                if (j > i) {
                    int awal = keluar.length();
                    keluar.append(s, i + 1, j);
                    keluar.setSpan(new TypefaceSpan("monospace"), awal, keluar.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    keluar.setSpan(new BackgroundColorSpan(WARNA_KODE), awal, keluar.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    keluar.setSpan(new RelativeSizeSpan(0.95f), awal, keluar.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = j + 1;
                    continue;
                }
            }

            if (s.startsWith("**", i) || s.startsWith("__", i)) {
                String penanda = s.substring(i, i + 2);
                int j = s.indexOf(penanda, i + 2);
                if (j > i) {
                    int awal = keluar.length();
                    keluar.append(s, i + 2, j);
                    keluar.setSpan(new StyleSpan(Typeface.BOLD), awal, keluar.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = j + 2;
                    continue;
                }
            }

            if (s.startsWith("~~", i)) {
                int j = s.indexOf("~~", i + 2);
                if (j > i) {
                    int awal = keluar.length();
                    keluar.append(s, i + 2, j);
                    keluar.setSpan(new StrikethroughSpan(), awal, keluar.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = j + 2;
                    continue;
                }
            }

            if (c == '*' || c == '_') {
                int j = s.indexOf(c, i + 1);
                if (j > i) {
                    int awal = keluar.length();
                    keluar.append(s, i + 1, j);
                    keluar.setSpan(new StyleSpan(Typeface.ITALIC), awal, keluar.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = j + 1;
                    continue;
                }
            }

            keluar.append(c);
            i++;
        }
    }
}
