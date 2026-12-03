package com.fatkhur.money.widget;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

public final class WidgetUpdater {
    private WidgetUpdater() { }

    public static void updateAll(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        mgr.notifyAppWidgetViewDataChanged(
            mgr.getAppWidgetIds(new ComponentName(ctx, SaldoWidget.class)), 0);
        mgr.notifyAppWidgetViewDataChanged(
            mgr.getAppWidgetIds(new ComponentName(ctx, QuickInputWidget.class)), 0);
        SaldoWidget.refresh(ctx);
    }
}
