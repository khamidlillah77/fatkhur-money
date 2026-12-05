package com.fatkhur.money.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.RemoteViews;

import com.fatkhur.money.DbHelper;
import com.fatkhur.money.R;
import com.fatkhur.money.Rutin;
import com.fatkhur.money.Util;

/** Widget tagihan rutin / cicilan: target, periode, progres, tombol bayar. */
public class RutinWidget extends AppWidgetProvider {

    public static final String ACTION_BAYAR = "com.fatkhur.money.ACTION_WIDGET_BAYAR";
    public static final String EXTRA_WIDGET_ID = "widget_id";

    static final String PREFS = "widget_prefs";
    static String keyRutin(int id) { return "rutin_" + id; }

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) mgr.updateAppWidget(id, build(ctx, id));
    }

    static RemoteViews build(Context ctx, int appWidgetId) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_rutin);
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long rutinId = sp.getLong(keyRutin(appWidgetId), 0L);
        Rutin r = rutinId > 0 ? DbHelper.get(ctx).rutinById(rutinId) : null;

        if (r == null) {
            rv.setTextViewText(R.id.w_rutin_nama, "Tagihan Rutin");
            rv.setTextViewText(R.id.w_rutin_sub, "Ketuk Atur untuk mengatur");
            rv.setTextViewText(R.id.w_rutin_nilai, "—");
            rv.setProgressBar(R.id.w_rutin_bar, 100, 0, false);
            rv.setViewVisibility(R.id.w_rutin_bayar, View.GONE);
            rv.setViewVisibility(R.id.w_rutin_lunas, View.GONE);
        } else {
            int persen = r.persen();
            rv.setTextViewText(R.id.w_rutin_nama, r.nama);
            rv.setViewVisibility(R.id.w_rutin_lunas, r.selesai ? View.VISIBLE : View.GONE);
            rv.setTextViewText(R.id.w_rutin_sub,
                "Cicilan " + Util.rupiah(r.perPeriode) + " / " + r.labelPeriode());
            rv.setTextViewText(R.id.w_rutin_nilai,
                Util.rupiah(r.terkumpul) + " / " + Util.rupiah(r.target) + "  (" + persen + "%)");
            rv.setProgressBar(R.id.w_rutin_bar, 100, persen, false);
            rv.setViewVisibility(R.id.w_rutin_bayar, r.selesai ? View.GONE : View.VISIBLE);
            Intent bayar = new Intent(ctx, RutinWidget.class)
                .setAction(ACTION_BAYAR).putExtra(EXTRA_WIDGET_ID, appWidgetId);
            rv.setOnClickPendingIntent(R.id.w_rutin_bayar,
                PendingIntent.getBroadcast(ctx, 30 + appWidgetId, bayar,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }

        rv.setOnClickPendingIntent(R.id.w_rutin_root, WidgetAksi.bukaApp(ctx));
        Intent cfg = new Intent(ctx, RutinWidgetConfigActivity.class);
        cfg.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
        rv.setOnClickPendingIntent(R.id.w_rutin_atur,
            PendingIntent.getActivity(ctx, 40 + appWidgetId, cfg,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return rv;
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
        if (ACTION_BAYAR.equals(intent.getAction())) {
            int id = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            long rutinId = sp.getLong(keyRutin(id), 0L);
            if (rutinId > 0) {
                DbHelper db = DbHelper.get(ctx);
                Rutin r = db.rutinById(rutinId);
                if (r != null && !r.selesai && r.perPeriode > 0) {
                    if (db.bayarRutin(rutinId, r.perPeriode, db.kategoriCicilanId()) <= 0) {
                        android.widget.Toast.makeText(ctx, "Saldo dompet tidak cukup", android.widget.Toast.LENGTH_SHORT).show();
                    }
                }
                WidgetUpdater.updateAll(ctx);
            }
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            if (id != AppWidgetManager.INVALID_APPWIDGET_ID) mgr.updateAppWidget(id, build(ctx, id));
        }
    }

    public static void refresh(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, RutinWidget.class));
        for (int id : ids) mgr.updateAppWidget(id, build(ctx, id));
    }
}
