package com.fatkhur.money.bisnis;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

/** Notifikasi ringan untuk stok menipis / expiry. */
public final class PeringatanBisnis {

    private static final String CHANNEL = "bisnis_peringatan";
    private static final int ID = 9001;

    private PeringatanBisnis() { }

    public static void tampilkan(Context ctx, int stokMenipis, int expiryDekat) {
        try {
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
                        "Peringatan Bisnis", NotificationManager.IMPORTANCE_DEFAULT);
                    ch.setDescription("Stok menipis dan barang mendekati kedaluwarsa");
                    nm.createNotificationChannel(ch);
                }
            }

            Intent buka = BisnisActivity.intent(ctx, BisnisActivity.MODE_STOK);
            PendingIntent pi = PendingIntent.getActivity(ctx, ID, buka,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            Notification n = new NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Peringatan Bisnis")
                .setContentText(stokMenipis + " stok menipis · " + expiryDekat + " mendekati expiry")
                .setContentIntent(pi)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .build();
            nmc.notify(ID, n);
        } catch (Throwable ignored) {
            // izin notifikasi belum ada / perangkat tidak mendukung
        }
    }
}