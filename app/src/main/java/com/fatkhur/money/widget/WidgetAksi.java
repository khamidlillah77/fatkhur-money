package com.fatkhur.money.widget;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import com.fatkhur.money.MainActivity;
import com.fatkhur.money.QuickInputActivity;

/** PendingIntent bersama untuk tombol widget. */
final class WidgetAksi {

    private WidgetAksi() { }

    static PendingIntent buka(Context ctx, int jenis) {
        return buka(ctx, jenis, jenis);
    }

    static PendingIntent buka(Context ctx, int jenis, int requestCode) {
        Intent i = new Intent(ctx, QuickInputActivity.class);
        i.putExtra(QuickInputActivity.EXTRA_JENIS, jenis);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(ctx, requestCode, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static PendingIntent bukaApp(Context ctx) {
        Intent i = new Intent(ctx, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(ctx, 99, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
