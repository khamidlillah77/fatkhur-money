package com.fatkhur.money.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import com.fatkhur.money.MainActivity;
import com.fatkhur.money.QuickInputActivity;
import com.fatkhur.money.R;

public class QuickActionsWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) {
            RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_quick_actions);
            rv.setOnClickPendingIntent(R.id.btn_keluar, buka(ctx, QuickInputActivity.JENIS_KELUAR));
            rv.setOnClickPendingIntent(R.id.btn_masuk, buka(ctx, QuickInputActivity.JENIS_MASUK));
            mgr.updateAppWidget(id, rv);
        }
    }

    static PendingIntent buka(Context ctx, int jenis) {
        return buka(ctx, jenis, jenis);
    }

    static PendingIntent buka(Context ctx, int jenis, int requestCode) {
        Intent i = new Intent(ctx, QuickInputActivity.class);
        i.putExtra(QuickInputActivity.EXTRA_JENIS, jenis);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(ctx, requestCode, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
