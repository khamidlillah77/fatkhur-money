package com.fatkhur.money.view;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Ring skor kesehatan keuangan ala aplikasi fintech modern (Revolut/Cleo):
 * lingkaran gradient dengan ujung bulat, angka skor di tengah, animasi mengisi.
 */
public class RingSkor extends View {

    private float skor = 0f;      // 0..100
    private float tampil = 0f;    // animasi
    private int warna = 0xFF3DD68C;
    private boolean modeGradasi = false; // redesign 2027: gradasi ungu ke tosca

    private final Paint pTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pUjung = new Paint(Paint.ANTI_ALIAS_FLAG);

    public RingSkor(Context c, AttributeSet a) {
        super(c, a);
        pTrack.setStyle(Paint.Style.STROKE);
        pRing.setStyle(Paint.Style.STROKE);
        pRing.setStrokeCap(Paint.Cap.ROUND);
    }

    /** Mode gradasi merek: ungu #7C6CFF ke tosca #3EDCC8 (dipakai di Laporan). */
    public void setSkorGradasi(float nilai) {
        modeGradasi = true;
        setSkor(nilai, 0xFF3EDCC8);
    }

    public void setSkor(float nilai, int warnaBaru) {
        skor = Math.max(0, Math.min(100, nilai));
        warna = warnaBaru;
        ValueAnimator anim = ValueAnimator.ofFloat(0f, skor);
        anim.setDuration(900);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> {
            tampil = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        float size = Math.min(w, h);
        float stroke = size * 0.13f;
        float radius = (size - stroke) / 2f - 4;
        float cx = w / 2f, cy = h / 2f;
        RectF oval = new RectF(cx - radius, cy - radius, cx + radius, cy + radius);

        pTrack.setStrokeWidth(stroke);
        pTrack.setColor(0x22FFFFFF);
        canvas.drawArc(oval, 0, 360, false, pTrack);

        float sweep = 360f * tampil / 100f;
        if (sweep > 0.5f) {
            pRing.setStrokeWidth(stroke);
            if (modeGradasi) {
                SweepGradient gradasi = new SweepGradient(cx, cy,
                    new int[]{0xFF7C6CFF, 0xFF3EDCC8, 0xFF7C6CFF}, null);
                android.graphics.Matrix m = new android.graphics.Matrix();
                m.setRotate(-90, cx, cy);
                gradasi.setLocalMatrix(m);
                pRing.setShader(gradasi);
            } else {
                pRing.setShader(new SweepGradient(cx, cy, warna, warna & 0x66FFFFFF | (warna & 0xFF000000)));
            }
            canvas.drawArc(oval, -90, sweep, false, pRing);
            pRing.setShader(null);

            // ujung bulat menyala
            pUjung.setColor(warna);
            double rad = Math.toRadians(-90 + sweep);
            float ux = cx + radius * (float) Math.cos(rad);
            float uy = cy + radius * (float) Math.sin(rad);
            canvas.drawCircle(ux, uy, stroke / 2f, pUjung);
        }
        pRing.setShader(null);
    }
}
