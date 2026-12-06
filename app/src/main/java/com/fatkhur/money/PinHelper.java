package com.fatkhur.money;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

/** PIN keamanan opsional: disimpan hash sederhana di SharedPreferences. */
public final class PinHelper {

    private static final String PREF = "keamanan";
    private static final String KEY = "pin_hash";

    private PinHelper() { }

    public static boolean adaPin(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).contains(KEY);
    }

    public static boolean cocok(Context ctx, String pin) {
        String h = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, "");
        return h.equals(hash(pin));
    }

    public static void simpanPin(Context ctx, String pin) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(KEY, hash(pin)).apply();
    }

    public static void hapusPin(Context ctx) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().remove(KEY).apply();
    }

    private static String hash(String s) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] b = md.digest(("fm$" + s).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(s.hashCode());
        }
    }

    /** Gaya kolom isian PIN mengikuti bahasa kaca redesign (tampilan saja). */
    private static void gayaKolomPin(EditText et, boolean tengah) {
        et.setBackgroundResource(R.drawable.bg_kartu);
        int pad = (int) (16 * et.getResources().getDisplayMetrics().density + 0.5f);
        et.setPadding(pad, pad, pad, pad);
        et.setTextColor(et.getResources().getColor(R.color.on_surface, null));
        et.setHintTextColor(et.getResources().getColor(R.color.muted, null));
        et.setTextSize(18);
        if (tengah) et.setGravity(android.view.Gravity.CENTER);
    }

    /** Dialog atur/hapus PIN (dipanggil dari halaman Lainnya). */
    public static void dialogPin(Context ctx) {
        if (adaPin(ctx)) {
            new AlertDialog.Builder(ctx)
                .setTitle("PIN aktif")
                .setMessage("Hapus PIN keamanan?")
                .setPositiveButton("Hapus PIN", (d, w) -> {
                    hapusPin(ctx);
                    Toast.makeText(ctx, "PIN dihapus", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Batal", null)
                .show();
            return;
        }
        EditText et = new EditText(ctx);
        et.setHint("PIN 4-8 angka");
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        gayaKolomPin(et, false);
        new AlertDialog.Builder(ctx)
            .setTitle("Atur PIN")
            .setView(et)
            .setPositiveButton("Simpan", (d, w) -> {
                String p = et.getText().toString().trim();
                if (p.length() < 4 || p.length() > 8) {
                    Toast.makeText(ctx, "PIN harus 4-8 angka", Toast.LENGTH_SHORT).show();
                    return;
                }
                simpanPin(ctx, p);
                Toast.makeText(ctx, "PIN disimpan", Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    /** Layar kunci: tampil saat app dibuka jika PIN aktif. */
    public static void kunciJikaAda(androidx.appcompat.app.AppCompatActivity activity, Runnable setelahBuka) {
        if (!adaPin(activity)) {
            setelahBuka.run();
            return;
        }
        EditText et = new EditText(activity);
        et.setHint("Masukkan PIN");
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        gayaKolomPin(et, true);
        AlertDialog d = new AlertDialog.Builder(activity)
            .setIcon(R.drawable.ic_kunci)
            .setTitle("Harta Manager Terkunci")
            .setView(et)
            .setCancelable(false)
            .setPositiveButton("Buka", null)
            .create();
        d.setOnShowListener(di -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (cocok(activity, et.getText().toString().trim())) {
                d.dismiss();
                setelahBuka.run();
            } else {
                Toast.makeText(activity, "PIN salah", Toast.LENGTH_SHORT).show();
            }
        }));
        d.show();
    }
}
