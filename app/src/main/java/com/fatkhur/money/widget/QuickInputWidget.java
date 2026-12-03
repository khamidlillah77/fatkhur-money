package com.fatkhur.money.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.RemoteViews;
import android.widget.Toast;

import com.fatkhur.money.DbHelper;
import com.fatkhur.money.QuickInputActivity;
import com.fatkhur.money.R;
import com.fatkhur.money.Util;

public class QuickInputWidget extends AppWidgetProvider {

    public static final String ACTION_SIMPAN = "com.fatkhur.money.ACTION_WIDGET_SIMPAN";
    public static final String EXTRA_JENIS = "jenis";
    public static final String EXTRA_NOMINAL = "nominal";

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) {
            RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_quick_input);
            rv.setOnClickPendingIntent(R.id.btn_keluar,
                QuickActionsWidget.buka(ctx, QuickInputActivity.JENIS_KELUAR, 20));
            rv.setOnClickPendingIntent(R.id.btn_masuk,
                QuickActionsWidget.buka(ctx, QuickInputActivity.JENIS_MASUK, 21));
            rv.setOnClickPendingIntent(R.id.btn_simpan,
                PendingIntent.getBroadcast(ctx, 22,
                    new Intent(ctx, QuickInputWidget.class).setAction(ACTION_SIMPAN),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            mgr.updateAppWidget(id, rv);
        }
    }

    /**
     * Catatan: EditText di widget tidak bisa dibaca langsung dari RemoteViews.
     * Tombol Simpan membuka QuickInputActivity mini yang sudah menerima nominal via EXTRA_NOMINAL
     * tidak memungkinkan — jadi Simpan dari widget membuka dialog input cepat.
     * Untuk input tanpa buka app sama sekali, gunakan tombol Keluar/Masuk di widget ini
     * (dialog transparan, 1 layar, auto-close).
     */
    @Override
    public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
        if (ACTION_SIMPAN.equals(intent.getAction())) {
            // EditText widget tidak bisa dibaca via broadcast RemoteViews;
            // buka layar input mini (transparan, cepat) untuk isi nominal.
            Intent i = new Intent(ctx, QuickInputActivity.class);
            i.putExtra(QuickInputActivity.EXTRA_JENIS, DbHelper.JENIS_KELUAR);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        }
    }
}
