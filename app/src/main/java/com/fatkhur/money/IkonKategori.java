package com.fatkhur.money;

import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;

import java.util.HashMap;
import java.util.Map;

/**
 * Redesign 2027 tahap 1 — pemetaan ikon kategori/dompet.
 *
 * Database lama menyimpan ikon kategori sebagai emoji (kolom kategori.ikon).
 * Kelas ini memetakan emoji tersebut ke vector drawable baru SAAT RENDER,
 * sehingga data lama tetap tampil modern tanpa migrasi/reset data.
 * Emoji yang tidak dikenal dikembalikan sebagai teks emoji seperti sebelumnya.
 */
public final class IkonKategori {

    private IkonKategori() {
    }

    private static final Map<String, Integer> PETA = new HashMap<>();

    static {
        // Kategori bawaan (seed DbHelper)
        pasang(R.drawable.ic_kat_makan, "🍜", "🍔", "🍕", "🍲", "🍽", "☕", "🧋", "🍰");
        pasang(R.drawable.ic_kat_transport, "🛵", "🚗", "🚙", "🚌", "🚆", "✈️", "⛽", "🚲");
        pasang(R.drawable.ic_kat_belanja, "🛒", "🛍", "👕", "👟", "💄");
        pasang(R.drawable.ic_kat_tagihan, "🧾", "💡", "📶", "🏠", "🚿", "🔌");
        pasang(R.drawable.ic_kat_hiburan, "🎬", "🎮", "🎵", "🎭", "📺", "🎲");
        pasang(R.drawable.ic_kat_kesehatan, "💊", "🏥", "❤️", "🩺", "💉", "🏋️", "🧘");
        pasang(R.drawable.ic_kat_pendidikan, "📚", "🎓", "✏️", "📖", "🖊");
        pasang(R.drawable.ic_kat_paket, "📦", "🗂", "🧺");
        pasang(R.drawable.ic_kat_gaji, "💼", "🧑‍💼", "🏢");
        pasang(R.drawable.ic_kat_bonus, "🎁", "🏆", "⭐", "🎉");
        pasang(R.drawable.ic_kat_usaha, "🏪", "🏬", "🛠", "🧰");
        pasang(R.drawable.ic_kat_uang, "💰", "💵", "💳", "🏦", "🪙", "💸", "📈", "🐷");
        // Kategori bisnis (seed BisnisRepository, tersimpan di DB sebagai emoji)
        pasang(R.drawable.ic_aksi_masuk, "📥");
        pasang(R.drawable.ic_aksi_keluar, "📤");
        pasang(R.drawable.ic_kat_uang, "🚪");
        pasang(R.drawable.ic_target, "🎯", "🏝", "🚀", "🌱");
        pasang(R.drawable.ic_kat_umum, "❓", "🔖", "🙏", "🐾", "❤");
    }

    private static void pasang(@DrawableRes int drawable, String... emoji) {
        for (String e : emoji) PETA.put(normalisasi(e), drawable);
    }

    /** Buang variation selector & pemisah ZWJ agar kunci emoji konsisten. */
    private static String normalisasi(String emoji) {
        if (emoji == null) return "";
        return emoji.replace("\uFE0F", "").replace("\u200D", "").trim();
    }

    /** @return id drawable untuk emoji, atau 0 bila tidak ada pemetaan. */
    @DrawableRes
    public static int drawableUntuk(String emoji) {
        Integer d = PETA.get(normalisasi(emoji));
        return d == null ? 0 : d;
    }

    /** Ikon dompet berdasarkan nama dompet (dompet tidak punya kolom ikon). */
    @DrawableRes
    public static int drawableDompet(String nama) {
        if (nama == null) return R.drawable.ic_kat_uang;
        String n = nama.toLowerCase();
        if (n.contains("bank") || n.contains("bca") || n.contains("bri") || n.contains("bni")
            || n.contains("mandiri") || n.contains("rekening")) return R.drawable.ic_dompet_bank;
        if (n.contains("wallet") || n.contains("dana") || n.contains("ovo") || n.contains("gopay")
            || n.contains("shopee") || n.contains("hp") || n.contains("digital")) return R.drawable.ic_dompet_ewallet;
        if (n.contains("tunai") || n.contains("cash") || n.contains("kas")) return R.drawable.ic_dompet_tunai;
        return R.drawable.ic_kat_uang;
    }

    /**
     * Tampilkan ikon kategori: pakai ImageView vektor bila emoji terpetakan,
     * selain itu tampilkan TextView emoji seperti perilaku lama.
     * Wadah (background kedua view) di-tint lembut oleh pemanggil bila perlu.
     */
    public static void tampilkan(ImageView gambar, TextView teks, String emoji) {
        int d = drawableUntuk(emoji);
        if (d != 0) {
            gambar.setImageResource(d);
            gambar.setVisibility(View.VISIBLE);
            teks.setVisibility(View.GONE);
        } else {
            gambar.setVisibility(View.GONE);
            teks.setVisibility(View.VISIBLE);
            teks.setText(emoji == null ? "📦" : emoji);
        }
    }
}
