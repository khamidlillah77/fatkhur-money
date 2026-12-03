package com.fatkhur.money.view;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Point;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import androidx.recyclerview.widget.RecyclerView;

/**
 * FAB yang bisa digeser (drag) ke posisi mana pun di layar, posisinya tersimpan,
 * dan otomatis meredup saat RecyclerView di-scroll ke bawah.
 * Posisi diatur lewat margin (bukan setX) agar tidak dikontrak CoordinatorLayout.
 */
public final class FabDraggable {

    private static final String PREF = "fab_posisi";

    public static void pasang(View fab, RecyclerView target) {
        if (!(fab.getContext() instanceof Activity)) return;
        Activity act = (Activity) fab.getContext();
        SharedPreferences p = act.getSharedPreferences(PREF, Activity.MODE_PRIVATE);
        final float[] xAwal = {0};
        final float[] yAwal = {0};
        final int[] marginAwal = {0, 0};
        final boolean[] digeser = {false};

        // Pulihkan posisi tersimpan setelah layout siap
        fab.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                fab.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                int x = (int) p.getFloat("x", -1);
                int y = (int) p.getFloat("y", -1);
                if (x >= 0 && y >= 0) {
                    ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) fab.getLayoutParams();
                    Point layar = new Point();
                    act.getWindowManager().getDefaultDisplay().getSize(layar);
                    lp.leftMargin = 0;
                    lp.rightMargin = Math.max(8, layar.x - x - fab.getWidth());
                    lp.bottomMargin = Math.max(8, layar.y - y - fab.getHeight());
                    lp.topMargin = 0;
                    setGravityBottomEnd(lp);
                    fab.setLayoutParams(lp);
                }
            }
        });

        // Meredup saat scroll ke bawah, kembali saat naik
        target.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView rv, int ddx, int ddy) {
                if (ddy > 6) {
                    fab.animate().alpha(0.3f).scaleX(0.85f).scaleY(0.85f).setDuration(200).start();
                } else if (ddy < -6) {
                    fab.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).start();
                }
            }
        });

        // Drag: bedakan klik vs geser dari jarak; posisi via margin
        fab.setOnTouchListener((v, ev) -> {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
            Point layar = new Point();
            act.getWindowManager().getDefaultDisplay().getSize(layar);
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    xAwal[0] = ev.getRawX();
                    yAwal[0] = ev.getRawY();
                    int[] lokasi = new int[2];
                    v.getLocationOnScreen(lokasi);
                    marginAwal[0] = lokasi[0];
                    marginAwal[1] = lokasi[1];
                    digeser[0] = false;
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    return false;
                case MotionEvent.ACTION_MOVE: {
                    float jarak = (float) Math.hypot(ev.getRawX() - xAwal[0], ev.getRawY() - yAwal[0]);
                    if (jarak > 12 || digeser[0]) {
                        digeser[0] = true;
                        int kananBaru = (int) (layar.x - marginAwal[0] - v.getWidth() - (ev.getRawX() - xAwal[0]));
                        int bawahBaru = (int) (layar.y - marginAwal[1] - v.getHeight() - (ev.getRawY() - yAwal[0]));
                        lp.leftMargin = 0;
                        lp.topMargin = 0;
                        lp.rightMargin = Math.max(8, Math.min(kananBaru, layar.x - v.getWidth() - 8));
                        lp.bottomMargin = Math.max(8, Math.min(bawahBaru, layar.y - v.getHeight() - 120));
                        setGravityBottomEnd(lp);
                        v.setLayoutParams(lp);
                    }
                    return digeser[0];
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (digeser[0]) {
                        // snap ke sisi kiri/kanan terdekat
                        int tengah = marginAwal[0] + v.getWidth() / 2 - lp.rightMargin
                            + (int) (ev.getRawX() - xAwal[0]);
                        boolean keKiri = tengah < layar.x / 2f;
                        p.edit().putFloat("x", keKiri ? 16f : layar.x - v.getWidth() - 16f)
                            .putFloat("y", layar.y - lp.bottomMargin - v.getHeight()).apply();
                        // snap via margin juga
                        int[] l2 = new int[2];
                        v.getLocationOnScreen(l2);
                        lp.leftMargin = 0;
                        lp.rightMargin = (int) (keKiri ? layar.x - 16 - v.getWidth() : 16);
                        setGravityBottomEnd(lp);
                        v.setLayoutParams(lp);
                        return true;
                    }
                    return false; // biarkan click listener jalan
                default:
                    return false;
            }
        });
    }

    /** Set gravity kanan-bawah pada LayoutParams apa pun (MarginLayoutParams tidak punya field gravity). */
    private static void setGravityBottomEnd(ViewGroup.MarginLayoutParams lp) {
        try {
            java.lang.reflect.Field f = lp.getClass().getField("gravity");
            f.setInt(lp, android.view.Gravity.RIGHT | android.view.Gravity.BOTTOM);
        } catch (Exception ignored) {
            // LayoutParams tanpa gravity: margin tetap bekerja
        }
    }
}

