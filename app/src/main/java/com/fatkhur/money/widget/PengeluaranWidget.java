package com.fatkhur.money.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.RemoteViews;

import com.fatkhur.money.DbHelper;
import com.fatkhur.money.MainActivity;
import com.fatkhur.money.QuickInputActivity;
import com.fatkhur.money.R;
import com.fatkhur.money.Util;

/** Widget pengeluaran: total bulan ini + daftar pengeluaran + tombol tambah. */
public class PengeluaranWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) mgr.updateAppWidget(id, build(ctx, id));
    }

    static RemoteViews build(Context ctx, int appWidgetId) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_pengeluaran);
        rv.setTextViewText(R.id.w_pen_total, Util.rupiah(DbHelper.get(ctx).totalBulanIni()[1]));

        Intent svc = new Intent(ctx, PengeluaranWidgetService.class);
        svc.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
        svc.setData(Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME)));
        rv.setRemoteAdapter(R.id.w_pen_list, svc);
        rv.setEmptyView(R.id.w_pen_list, R.id.w_pen_kosong);

        Intent item = new Intent(ctx, MainActivity.class);
        rv.setPendingIntentTemplate(R.id.w_pen_list, PendingIntent.getActivity(ctx, 10, item,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        rv.setOnClickPendingIntent(R.id.w_pen_tambah,
            WidgetAksi.buka(ctx, QuickInputActivity.JENIS_KELUAR, 11));
        return rv;
    }

    public static void refresh(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, PengeluaranWidget.class));
        if (ids.length == 0) return;
        for (int id : ids) mgr.updateAppWidget(id, build(ctx, id));
        mgr.notifyAppWidgetViewDataChanged(ids, R.id.w_pen_list);
    }
}
