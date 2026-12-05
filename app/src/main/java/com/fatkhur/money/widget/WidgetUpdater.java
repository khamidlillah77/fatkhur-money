package com.fatkhur.money.widget;

import android.content.Context;

public final class WidgetUpdater {
    private WidgetUpdater() { }

    /** Segarkan semua widget setelah data berubah. */
    public static void updateAll(Context ctx) {
        SaldoWidget.refresh(ctx);
        PengeluaranWidget.refresh(ctx);
        RutinWidget.refresh(ctx);
        CustomWidget.refresh(ctx);
    }
}
