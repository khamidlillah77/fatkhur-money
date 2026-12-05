package com.fatkhur.money.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import com.fatkhur.money.Util;

import java.util.ArrayList;
import java.util.List;

/** Chart donut pengeluaran per kategori, digambar manual (tanpa library). */
public class ChartKategori extends View {

    // Palet redesign 2027: selaras mockup (ungu, tosca, kuning, merah muda, hijau)
    public static final int[] WARNA = {
        0xFF7C6CFF, 0xFF3EDCC8, 0xFFFFC24B, 0xFFFF6B7A, 0xFF3DD68C,
        0xFFA79BFF, 0xFF7BE3D0, 0xFFFFD98A, 0xFFFF9FB0, 0xFF74B9FF
    };

    public static class Potongan {
        public String nama;
        public long nilai;

        public Potongan(String nama, long nilai) {
            this.nama = nama;
            this.nilai = nilai;
        }
    }

    private final List<Potongan> data = new ArrayList<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public ChartKategori(Context c, AttributeSet a) {
        super(c, a);
    }

    public void setData(List<Potongan> d) {
        data.clear();
        data.addAll(d);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (data.isEmpty()) {
            paint.setColor(0xFF8B90A8);
            paint.setTextSize(34);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("Belum ada pengeluaran bulan ini", w / 2f, h / 2f, paint);
            return;
        }
        long total = 0;
        for (Potongan p : data) total += p.nilai;
        if (total <= 0) return;
        float size = Math.min(w, h);
        float stroke = size * 0.16f;
        float radius = (size - stroke) / 2f - 8;
        RectF oval = new RectF(w / 2f - radius, h / 2f - radius, w / 2f + radius, h / 2f + radius);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);

        float mulai = -90;
        for (int i = 0; i < data.size(); i++) {
            float sweep = data.get(i).nilai * 360f / total;
            if (sweep < 0.5f) continue;
            paint.setColor(WARNA[i % WARNA.length]);
            canvas.drawArc(oval, mulai, Math.max(sweep - 2, 0.5f), false, paint);
            mulai += sweep;
        }

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFEEF0F8);
        paint.setTextSize(size * 0.11f);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("Keluar", w / 2f, h / 2f - 4, paint);
        paint.setTextSize(size * 0.09f);
        paint.setColor(0xFF8B90A8);
        String t = Util.rupiah(total);
        canvas.drawText(t, w / 2f, h / 2f + size * 0.07f, paint);
    }
}
