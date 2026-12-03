package com.fatkhur.money.widget;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

import com.fatkhur.money.widget.QuickActionsWidget;
import com.fatkhur.money.widget.SaldoWidget;
import com.fatkhur.money.widget.QuickInputWidget;

public final class WidgetUpdater {
    private WidgetUpdater() { }

    public static void updateAll(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        mgr.notifyAppWidgetViewDataChanged(
            mgr.getAppWidgetIds(new ComponentName(ctx, SaldoWidget.class)), 0);
        mgr.notifyAppWidgetViewDataChanged(
            mgr.getAppWidgetIds(new ComponentName(ctx, QuickInputWidget.class)), 0);
        // Saldo widget perlu re-render angka
        SaldoWidget.refresh(ctx);
    }

    /** Intent yang mengirim perintah simpan transaksi dari widget. */
    public static Intent simpanIntent(Context ctx, int jenis, long nominal) {
        Intent i = new Intent(ctx, QuickInputWidget.class);
        i.setAction(QuickInputWidget.ACTION_SIMPAN);
        i.putExtra(QuickInputWidget.EXTRA_JENIS, jenis);
        i.putExtra(QuickInputWidget.EXTRA_NOMINAL, nominal);
        return i;
    }
}
