package com.fatkhur.money.asisten;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.fatkhur.money.MainActivity;

import java.util.Calendar;

/**
 * Notifikasi briefing pagi harian (±07.00) memakai AlarmManager bawaan
 * Android — tanpa dependensi baru. Isi notifikasi = {@link BriefingHarian}
 * yang dihitung lokal saat alarm berbunyi. Hanya berbunyi bila ada isi
 * briefing dan belum pernah dikirim hari ini.
 */
public class BriefingReceiver extends BroadcastReceiver {

    private static final String CHANNEL = "briefing_harian";
    private static final int ID_NOTIF = 9002;
    private static final int KODE_ALARM = 7701;
    private static final String PREF = "briefing_harian";

    /** Jadwalkan (idempoten) alarm harian ±07.00. Aman dipanggil berkali-kali. */
    public static void jadwalkan(Context ctx) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Calendar c = Calendar.getInstance();
            c.set(Calendar.HOUR_OF_DAY, 7);
            c.set(Calendar.MINUTE, 0);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            if (c.getTimeInMillis() <= System.currentTimeMillis()) {
                c.add(Calendar.DAY_OF_MONTH, 1);
            }
            am.setInexactRepeating(AlarmManager.RTC_WAKEUP, c.getTimeInMillis(),
                AlarmManager.INTERVAL_DAY, pendingIntent(ctx));
        } catch (Exception ignored) {
            // perangkat membatasi alarm: aplikasi tetap normal tanpa notifikasi pagi
        }
    }

    private static PendingIntent pendingIntent(Context ctx) {
        Intent i = new Intent(ctx, BriefingReceiver.class);
        return PendingIntent.getBroadcast(ctx, KODE_ALARM, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        try {
            SharedPreferences p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            String hariIni = String.valueOf(System.currentTimeMillis() / 86_400_000L);
            if (hariIni.equals(p.getString("terakhir", ""))) return; // sudah dikirim hari ini

            String ringkas = BriefingHarian.ringkas(ctx);
            if (ringkas == null || ringkas.isEmpty()) return;

            if (Build.VERSION.SDK_INT >= 33
                && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
                return;
            }
            NotificationManagerCompat nmc = NotificationManagerCompat.from(ctx);
            if (!nmc.areNotificationsEnabled()) return;

            if (Build.VERSION.SDK_INT >= 26) {
                NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) {
                    NotificationChannel ch = new NotificationChannel(CHANNEL,
                        "Briefing Pagi", NotificationManager.IMPORTANCE_DEFAULT);
                    ch.setDescription("Ringkasan tagihan, stok, dan keuangan setiap pagi");
                    nm.createNotificationChannel(ch);
                }
            }

            Intent buka = new Intent(ctx, MainActivity.class);
            buka.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(ctx, ID_NOTIF, buka,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            Notification n = new NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("☀️ Briefing pagi")
                .setContentText(ringkas)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(
                    BriefingHarian.teks(ctx)))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
            nmc.notify(ID_NOTIF, n);
            p.edit().putString("terakhir", hariIni).apply();
        } catch (Throwable ignored) {
            // notifikasi bersifat tambahan; jangan pernah mengganggu
        }
    }
}
