package com.fatkhur.money.view;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * FAB yang bisa digeser: geser pakai translationX/Y (tidak dikontrak parent),
 * snap ke tepi kiri/kanan, posisi tersimpan, dan klik tetap berfungsi.
 *
 * Kenapa dulu gagal: onTouch mengembalikan false saat ACTION_DOWN, sehingga
 * View tidak menerima ACTION_MOVE/UP sama sekali. Sekarang DOWN dikonsumsi,
 * dan performClick() dipanggil manual bila user hanya mengetuk.
 */
public final class FabDraggable {

    private static final String PREF = "fab_posisi";

    public static void pasang(View fab) {
        if (fab == null) return;
        final Context ctx = fab.getContext();
        final SharedPreferences p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        final int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();

        final float[] turunX = {0}, turunY = {0};
        final float[] geserAwalX = {0}, geserAwalY = {0};
        final boolean[] geser = {false};

        // pulihkan posisi tersimpan saat layout siap
        fab.post(() -> {
            float tx = p.getFloat("tx", Float.NaN);
            float ty = p.getFloat("ty", Float.NaN);
            if (!Float.isNaN(tx) && !Float.isNaN(ty)) {
                fab.setTranslationX(tx);
                fab.setTranslationY(ty);
            }
        });

        fab.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    turunX[0] = ev.getRawX();
                    turunY[0] = ev.getRawY();
                    geserAwalX[0] = v.getTranslationX();
                    geserAwalY[0] = v.getTranslationY();
                    geser[0] = false;
                    v.animate().cancel();
                    return true; // WAJIB konsumsi agar MOVE/UP diterima

                case MotionEvent.ACTION_MOVE: {
                    float dx = ev.getRawX() - turunX[0];
                    float dy = ev.getRawY() - turunY[0];
                    if (!geser[0] && Math.hypot(dx, dy) > slop) geser[0] = true;
                    if (geser[0]) {
                        v.setTranslationX(geserAwalX[0] + dx);
                        v.setTranslationY(geserAwalY[0] + dy);
                    }
                    return true;
                }

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    if (geser[0]) {
                        snapKeTepi(v, p);
                    } else {
                        v.performClick(); // ketukan biasa = buka form
                    }
                    return true;
                }
            }
            return false;
        });
    }

    /** Snap ke sisi kiri/kanan terdekat dan simpan posisi. */
    private static void snapKeTepi(View v, SharedPreferences p) {
        View induk = (View) v.getParent();
        if (induk == null) return;
        int lebarInduk = induk.getWidth();
        int tinggiInduk = induk.getHeight();
        int w = v.getWidth();
        int h = v.getHeight();
        float margin = 16f;

        // posisi absolut FAB di parent (layout + translation)
        float kiri = v.getLeft() + v.getTranslationX();
        float atas = v.getTop() + v.getTranslationY();

        // batasi di dalam induk
        float minX = margin;
        float maxX = lebarInduk - w - margin;
        float minY = margin;
        float maxY = tinggiInduk - h - margin;
        kiri = Math.max(minX, Math.min(kiri, maxX));
        atas = Math.max(minY, Math.min(atas, maxY));

        // snap horizontal ke tepi terdekat
        float tengah = kiri + w / 2f;
        float tujuanX = tengah < lebarInduk / 2f ? minX : maxX;

        // translation yg dibutuhkan agar kiri = tujuanX, atas = atas
        float tx = tujuanX - v.getLeft();
        float ty = atas - v.getTop();

        v.animate().translationX(tx).translationY(ty).setDuration(160).start();
        p.edit().putFloat("tx", tx).putFloat("ty", ty).apply();
    }
}
