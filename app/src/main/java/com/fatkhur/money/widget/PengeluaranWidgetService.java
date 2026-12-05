package com.fatkhur.money.widget;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import com.fatkhur.money.DbHelper;
import com.fatkhur.money.IkonKategori;
import com.fatkhur.money.Kategori;
import com.fatkhur.money.R;
import com.fatkhur.money.Transaksi;
import com.fatkhur.money.Util;

import java.util.ArrayList;
import java.util.List;

/** Sumber daftar pengeluaran untuk widget. */
public class PengeluaranWidgetService extends RemoteViewsService {

    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new Factory(getApplicationContext());
    }

    static class Factory implements RemoteViewsService.RemoteViewsFactory {
        private final Context ctx;
        private List<Transaksi> data = new ArrayList<>();

        Factory(Context ctx) { this.ctx = ctx; }

        @Override public void onCreate() { }

        @Override public void onDataSetChanged() {
            try { data = DbHelper.get(ctx).pengeluaranTerbaru(25); }
            catch (Exception e) { data = new ArrayList<>(); }
        }

        @Override public void onDestroy() { }
        @Override public int getCount() { return data.size(); }

        @Override public RemoteViews getViewAt(int position) {
            if (position < 0 || position >= data.size()) return null;
            Transaksi t = data.get(position);
            Kategori k = DbHelper.get(ctx).kategoriById(t.kategoriId);
            RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.item_widget_pengeluaran);
            // Ikon kategori dari DB (emoji) dipetakan ke vektor saat render, pola IkonKategori.
            int ikonRes = IkonKategori.drawableUntuk(k.ikon);
            if (ikonRes != 0) {
                rv.setImageViewResource(R.id.w_item_gambar, ikonRes);
                rv.setViewVisibility(R.id.w_item_gambar, View.VISIBLE);
                rv.setViewVisibility(R.id.w_item_ikon, View.GONE);
            } else {
                rv.setTextViewText(R.id.w_item_ikon, k.ikon);
                rv.setViewVisibility(R.id.w_item_ikon, View.VISIBLE);
                rv.setViewVisibility(R.id.w_item_gambar, View.GONE);
            }
            rv.setTextViewText(R.id.w_item_judul,
                t.keterangan == null || t.keterangan.isEmpty() ? k.nama : t.keterangan);
            rv.setTextViewText(R.id.w_item_sub, k.nama + " · " + Util.tanggal(t.waktu));
            rv.setTextViewText(R.id.w_item_nilai, "−" + Util.rupiah(t.nominal));
            rv.setOnClickFillInIntent(R.id.w_item_root, new Intent());
            return rv;
        }

        @Override public RemoteViews getLoadingView() { return null; }
        @Override public int getViewTypeCount() { return 1; }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean hasStableIds() { return false; }
    }
}
