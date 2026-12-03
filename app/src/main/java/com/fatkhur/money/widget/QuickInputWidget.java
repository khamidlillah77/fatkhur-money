package com.fatkhur.money.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.widget.EditText;
import android.widget.RemoteViews;
import android.widget.Toast;

import com.fatkhur.money.DbHelper;
import com.fatkhur.money.QuickInputActivity;
import com.fatkhur.money.R;

public class QuickInputWidget extends AppWidgetProvider {

    public static final String ACTION_SIMPAN = "com.fatkhur.money.ACTION_WIDGET_SIMPAN";
    public static final String EXTRA_JENIS = "jenis";
    public static final String EXTRA_NOMINAL = "nominal";

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) {
            RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_quick_input);
            rv.setOnClickPendingIntent(R.id.btn_keluar,
                QuickActionsWidget.buka(ctx, QuickInputActivity.JENIS_KELUAR));
            rv.setOnClickPendingIntent(R.id.btn_masuk,
                QuickActionsWidget.buka(ctx, QuickInputActivity.JENIS_MASUK));
            // Simpan langsung dari widget: teks nominal dibaca saat tombol ditekan
            rv.setOnClickPendingIntent(R.id.btn_simpan,
                PendingIntent.getBroadcast(ctx, 0,
                    new Intent(ctx, QuickInputWidget.class).setAction(ACTION_SIMPAN),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            mgr.updateAppWidget(id, rv);
        }
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
        if (!ACTION_SIMPAN.equals(intent.getAction())) return;

        int jenis = intent.getIntExtra(EXTRA_JENIS, QuickInputActivity.JENIS_KELUAR);
        long nominal = intent.getLongExtra(EXTRA_NOMINAL, 0);
        if (nominal <= 0) {
            Toast.makeText(ctx, "Nominal kosong", Toast.LENGTH_SHORT).show();
            return;
        }
        DbHelper db = DbHelper.get(ctx);
        long kategoriId = pilihKategori(db, jenis);
        long dompetId = pilihDompet(db);
        db.tambahTransaksi(jenis, nominal, kategoriId, dompetId, "Dari widget");
        WidgetUpdater.updateAll(ctx);
        Toast.makeText(ctx, (jenis == 0 ? "Keluar " : "Masuk ") + com.fatkhur.money.Util.rupiah(nominal),
            Toast.LENGTH_SHORT).show();
    }

    private long pilihKategori(DbHelper db, int jenis) {
        java.util.List<com.fatkhur.money.Kategori> list = db.kategoriByJenis(jenis);
        return list.isEmpty() ? 0 : list.get(0).id;
    }

    private long pilihDompet(DbHelper db) {
        java.util.List<com.fatkhur.money.Dompet> list = db.semuaDompet();
        return list.isEmpty() ? 0 : list.get(0).id;
    }
}
