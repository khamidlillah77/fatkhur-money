package com.fatkhur.money.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.view.View;
import android.widget.RemoteViews;

import com.fatkhur.money.R;
import com.fatkhur.money.Util;
import com.fatkhur.money.bisnis.BisnisActivity;
import com.fatkhur.money.bisnis.BisnisRepository;
import com.fatkhur.money.bisnis.ModelBisnis;

import java.util.Calendar;
import java.util.List;

/**
 * Widget ke-5: ringkasan modul Bisnis hari ini.
 * Semua angka dari BisnisRepository (ringkasan, stokMenipis, namaUsaha) —
 * tidak ada skema/query model baru.
 */
public class BisnisWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) {
            RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_bisnis);
            isiData(ctx, rv);
            mgr.updateAppWidget(id, rv);
        }
    }

    static void isiData(Context ctx, RemoteViews rv) {
        BisnisRepository repo = new BisnisRepository(ctx);
        if (!repo.adaUsaha()) {
            rv.setTextViewText(R.id.w_bisnis_nama, "Belum ada usaha");
            rv.setViewVisibility(R.id.w_bisnis_konten, View.GONE);
            rv.setViewVisibility(R.id.w_bisnis_kosong, View.VISIBLE);
            rv.setOnClickPendingIntent(R.id.w_bisnis_root,
                bukaBisnis(ctx, BisnisActivity.MODE_SETUP, 71));
            return;
        }
        rv.setViewVisibility(R.id.w_bisnis_konten, View.VISIBLE);
        rv.setViewVisibility(R.id.w_bisnis_kosong, View.GONE);
        rv.setTextViewText(R.id.w_bisnis_nama, repo.namaUsaha());

        ModelBisnis.Ringkasan r = repo.ringkasan();
        rv.setTextViewText(R.id.w_bisnis_penjualan, Util.rupiah(r.penjualanHariIni));

        // Jumlah transaksi & laba kotor HARI INI: Ringkasan hanya menyediakan
        // penjualan harian dan laba bulanan, jadi jendela hariannya dihitung
        // baca-saja lewat db() repository dengan pola query yang sama persis
        // seperti di BisnisRepository.ringkasan() (void=0, retur=0, sejak awal
        // hari; laba kotor = penjualan - HPP penjualan_item.hpp_total).
        long awalHari = awalHari();
        SQLiteDatabase db = repo.db();
        long jumlah = scalar(db,
            "SELECT COUNT(*) FROM penjualan WHERE void=0 AND retur=0 AND tanggal>=?", awalHari);
        long hpp = scalar(db,
            "SELECT COALESCE(SUM(pi.hpp_total),0) FROM penjualan_item pi "
                + "JOIN penjualan p ON p.id=pi.penjualan_id "
                + "WHERE p.void=0 AND p.retur=0 AND p.tanggal>=?", awalHari);
        rv.setTextViewText(R.id.w_bisnis_transaksi, jumlah + " transaksi hari ini");
        rv.setTextViewText(R.id.w_bisnis_laba,
            "Laba kotor " + Util.rupiah(r.penjualanHariIni - hpp));

        // Peringatan stok memakai aturan aplikasi yang sudah ada:
        // BisnisRepository.stokMenipis() (StokBaris.rendah(): qty <= stok_minimum).
        List<ModelBisnis.StokBaris> menipis = repo.stokMenipis();
        if (menipis.isEmpty()) {
            rv.setViewVisibility(R.id.w_bisnis_stok_baris, View.GONE);
        } else {
            long habis = 0;
            for (ModelBisnis.StokBaris s : menipis) if (s.qty <= 0) habis++;
            String teks = menipis.size() + " stok menipis";
            if (habis > 0) teks += " · " + habis + " habis";
            rv.setTextViewText(R.id.w_bisnis_stok, teks);
            rv.setViewVisibility(R.id.w_bisnis_stok_baris, View.VISIBLE);
            rv.setOnClickPendingIntent(R.id.w_bisnis_stok_baris,
                bukaBisnis(ctx, BisnisActivity.MODE_STOK, 72));
        }

        rv.setOnClickPendingIntent(R.id.w_bisnis_root,
            bukaBisnis(ctx, BisnisActivity.MODE_LAPORAN, 70));
    }

    private static PendingIntent bukaBisnis(Context ctx, String mode, int requestCode) {
        Intent i = BisnisActivity.intent(ctx, mode);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(ctx, requestCode, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static long scalar(SQLiteDatabase db, String sql, long arg) {
        Cursor c = db.rawQuery(sql, new String[]{String.valueOf(arg)});
        try { return c.moveToFirst() ? c.getLong(0) : 0; } finally { c.close(); }
    }

    /** Sama persis dengan BisnisRepository.awalHari(): tengah malam lokal hari ini. */
    private static long awalHari() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** Dipanggil dari app saat data berubah agar angka langsung segar. */
    public static void refresh(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, BisnisWidget.class));
        if (ids.length == 0) return;
        new BisnisWidget().onUpdate(ctx, mgr, ids);
    }
}
