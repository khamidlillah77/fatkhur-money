package com.fatkhur.money.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import com.fatkhur.money.DbHelper;
import com.fatkhur.money.QuickInputActivity;
import com.fatkhur.money.R;
import com.fatkhur.money.Util;

public class SaldoWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) {
            RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_saldo);
            isiData(ctx, rv);
            rv.setOnClickPendingIntent(R.id.btn_keluar,
                WidgetAksi.buka(ctx, QuickInputActivity.JENIS_KELUAR));
            rv.setOnClickPendingIntent(R.id.btn_masuk,
                WidgetAksi.buka(ctx, QuickInputActivity.JENIS_MASUK));
            mgr.updateAppWidget(id, rv);
        }
    }

    static void isiData(Context ctx, RemoteViews rv) {
        DbHelper db = DbHelper.get(ctx);
        rv.setTextViewText(R.id.w_saldo, Util.rupiah(db.totalSaldo()));
        rv.setTextViewText(R.id.w_keluar_bulan,
            "Keluar bulan ini: " + Util.rupiah(db.totalBulanIni()[1]));
        rv.setTextViewText(R.id.w_masuk_bulan,
            "Masuk bulan ini: " + Util.rupiah(db.totalBulanIni()[0]));
    }

    /** Dipanggil dari app saat data berubah agar angka langsung segar. */
    public static void refresh(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, SaldoWidget.class));
        if (ids.length == 0) return;
        new SaldoWidget().onUpdate(ctx, mgr, ids);
    }
}
