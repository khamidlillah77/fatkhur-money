package com.fatkhur.money.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.RemoteViews;

import com.fatkhur.money.Budget;
import com.fatkhur.money.DbHelper;
import com.fatkhur.money.Kategori;
import com.fatkhur.money.R;
import com.fatkhur.money.Target;
import com.fatkhur.money.Util;

/** Widget kustom: bisa menampilkan budget bulanan atau target tabungan. */
public class CustomWidget extends AppWidgetProvider {

    static final String PREFS = RutinWidget.PREFS;
    static String keyMode(int id) { return "cus_mode_" + id; }
    static String keyRef(int id) { return "cus_ref_" + id; }

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) mgr.updateAppWidget(id, build(ctx, id));
    }

    static RemoteViews build(Context ctx, int appWidgetId) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_custom);
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int mode = sp.getInt(keyMode(appWidgetId), 0);
        long ref = sp.getLong(keyRef(appWidgetId), 0L);
        DbHelper db = DbHelper.get(ctx);

        if (mode == 0) {
            Budget b = null;
            for (Budget x : db.semuaBudget()) if (x.kategoriId == ref) { b = x; break; }
            if (b == null) {
                kosong(rv, "BUDGET BULANAN", "Pilih kategori budget");
            } else {
                Kategori k = db.kategoriById(b.kategoriId);
                long pakai = db.pengeluaranPerKategoriBulanIni().getOrDefault(b.kategoriId, 0L);
                int persen = (int) Math.min(100, pakai * 100 / Math.max(1, b.batas));
                rv.setTextViewText(R.id.w_cus_label, "BUDGET · " + k.nama);
                rv.setTextViewText(R.id.w_cus_nama, Util.rupiah(pakai) + " / " + Util.rupiah(b.batas));
                rv.setTextViewText(R.id.w_cus_nilai, "Sisa " + Util.rupiah(Math.max(0, b.batas - pakai)));
                rv.setTextViewText(R.id.w_cus_sub, persen + "% terpakai bulan ini");
                rv.setProgressBar(R.id.w_cus_bar, 100, persen, false);
            }
        } else {
            Target t = null;
            for (Target x : db.semuaTarget()) if (x.id == ref) { t = x; break; }
            if (t == null) {
                kosong(rv, "TARGET TABUNGAN", "Pilih target tabungan");
            } else {
                int persen = t.persen();
                rv.setTextViewText(R.id.w_cus_label, "TARGET TABUNGAN");
                rv.setTextViewText(R.id.w_cus_nama, t.nama);
                rv.setViewVisibility(R.id.w_cus_lunas, t.selesai ? android.view.View.VISIBLE : android.view.View.GONE);
                rv.setTextViewText(R.id.w_cus_nilai, Util.rupiah(t.terkumpul) + " / " + Util.rupiah(t.nominalTarget));
                rv.setTextViewText(R.id.w_cus_sub, persen + "% tercapai");
                rv.setProgressBar(R.id.w_cus_bar, 100, persen, false);
            }
        }

        rv.setOnClickPendingIntent(R.id.w_cus_root, WidgetAksi.bukaApp(ctx));
        Intent cfg = new Intent(ctx, CustomWidgetConfigActivity.class);
        cfg.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
        rv.setOnClickPendingIntent(R.id.w_cus_atur,
            PendingIntent.getActivity(ctx, 50 + appWidgetId, cfg,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return rv;
    }

    private static void kosong(RemoteViews rv, String label, String sub) {
        rv.setTextViewText(R.id.w_cus_label, label);
        rv.setTextViewText(R.id.w_cus_nama, "Ketuk Atur untuk mengatur");
        rv.setViewVisibility(R.id.w_cus_lunas, android.view.View.GONE);
        rv.setTextViewText(R.id.w_cus_nilai, "—");
        rv.setTextViewText(R.id.w_cus_sub, sub);
        rv.setProgressBar(R.id.w_cus_bar, 100, 0, false);
    }

    public static void refresh(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, CustomWidget.class));
        for (int id : ids) mgr.updateAppWidget(id, build(ctx, id));
    }
}
