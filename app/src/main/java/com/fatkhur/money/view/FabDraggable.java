package com.fatkhur.money.view;

import android.app.Activity;
import android.content.SharedPreferences;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;

import androidx.recyclerview.widget.RecyclerView;

/**
 * FAB yang bisa digeser (drag) ke posisi mana pun di layar, posisinya tersimpan,
 * dan otomatis meredup saat RecyclerView di-scroll ke bawah.
 */
public final class FabDraggable {

    private static final String PREF = "fab_posisi";

    public static void pasang(View fab, RecyclerView target) {
        if (!(fab.getContext() instanceof Activity)) return; // butuh activity utk prefs; jangan crash
        Activity act = (Activity) fab.getContext();
        SharedPreferences p = act.getSharedPreferences(PREF, Activity.MODE_PRIVATE);
        final float[] dx = {0};
        final float[] dy = {0};
        final boolean[] digeser = {false};
        final float[] xAwal = {0};
        final float[] yAwal = {0};

        // Pulihkan posisi tersimpan setelah layout siap
        fab.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                fab.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                float x = p.getFloat("x", -1);
                float y = p.getFloat("y", -1);
                if (x >= 0 && y >= 0) {
                    int lebar = fab.getRootView().getWidth();
                    int tinggi = fab.getRootView().getHeight();
                    fab.setX(Math.max(0, Math.min(x, lebar - fab.getWidth())));
                    fab.setY(Math.max(0, Math.min(y, tinggi - fab.getHeight())));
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

        // Drag: bedakan klik vs geser dari jarak
        fab.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dx[0] = fab.getX() - ev.getRawX();
                    dy[0] = fab.getY() - ev.getRawY();
                    xAwal[0] = ev.getRawX();
                    yAwal[0] = ev.getRawY();
                    digeser[0] = false;
                    return false;
                case MotionEvent.ACTION_MOVE: {
                    float jarak = (float) Math.hypot(ev.getRawX() - xAwal[0], ev.getRawY() - yAwal[0]);
                    if (jarak > 12) {
                        digeser[0] = true;
                        float nx = ev.getRawX() + dx[0];
                        float ny = ev.getRawY() + dy[0];
                        float maksX = v.getRootView().getWidth() - v.getWidth() - 8;
                        float maksY = v.getRootView().getHeight() - v.getHeight() - 180; // jangan ke nav bar
                        v.setX(Math.max(8, Math.min(nx, maksX)));
                        v.setY(Math.max(8, Math.min(ny, maksY)));
                    }
                    return digeser[0];
                }
                case MotionEvent.ACTION_UP:
                    if (digeser[0]) {
                        // snap ke sisi kiri/kanan terdekat
                        float tengah = v.getX() + v.getWidth() / 2f;
                        float sisi = tengah < v.getRootView().getWidth() / 2f
                            ? 16 : v.getRootView().getWidth() - v.getWidth() - 16;
                        v.animate().x(sisi).setDuration(180).start();
                        p.edit().putFloat("x", sisi).putFloat("y", v.getY()).apply();
                        return true;
                    }
                    return false; // biarkan click listener jalan
                default:
                    return false;
            }
        });
    }
}
