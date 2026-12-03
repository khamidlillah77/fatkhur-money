package com.fatkhur.money.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import java.util.List;

/** Grafik garis/area tren pengeluaran 6 bulan terakhir. */
public class ChartTren extends View {

    private List<Long> nilai; // 6 bulan, index 0 = 5 bulan lalu
    private final Paint garis = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint area = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint teks = new Paint(Paint.ANTI_ALIAS_FLAG);

    private static final String[] NAMA_BULAN = {"Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Ags", "Sep", "Okt", "Nov", "Des"};

    public ChartTren(Context c, AttributeSet a) {
        super(c, a);
    }

    public void setData(List<Long> n) {
        this.nilai = n;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        teks.setColor(0xFF8B90A8);
        teks.setTextSize(26);
        teks.setTextAlign(Paint.Align.CENTER);

        if (nilai == null || nilai.isEmpty()) {
            canvas.drawText("Belum ada data", w / 2f, h / 2f, teks);
            return;
        }
        long maks = 1;
        for (Long v : nilai) maks = Math.max(maks, v);

        float padBawah = 60, padAtas = 30;
        float lebarTersedia = w - 40;
        float langkah = nilai.size() > 1 ? lebarTersedia / (nilai.size() - 1) : lebarTersedia;

        Path path = new Path();
        float[] xs = new float[nilai.size()];
        float[] ys = new float[nilai.size()];
        for (int i = 0; i < nilai.size(); i++) {
            xs[i] = 20 + i * langkah;
            ys[i] = padAtas + (h - padBawah - padAtas) * (1f - nilai.get(i) / (float) maks);
            if (i == 0) path.moveTo(xs[i], ys[i]);
            else path.lineTo(xs[i], ys[i]);
        }

        // area
        Path areaPath = new Path(path);
        areaPath.lineTo(xs[xs.length - 1], h - padBawah);
        areaPath.lineTo(xs[0], h - padBawah);
        areaPath.close();
        area.setColor(0x336C5CE7);
        canvas.drawPath(areaPath, area);

        garis.setColor(0xFF6C5CE7);
        garis.setStyle(Paint.Style.STROKE);
        garis.setStrokeWidth(8);
        garis.setStrokeCap(Paint.Cap.ROUND);
        canvas.drawPath(path, garis);

        // titik + label
        java.util.Calendar cal = java.util.Calendar.getInstance();
        for (int i = 0; i < nilai.size(); i++) {
            garis.setStyle(Paint.Style.FILL);
            garis.setColor(0xFF00CEC9);
            canvas.drawCircle(xs[i], ys[i], 9, garis);
            cal.set(java.util.Calendar.DAY_OF_MONTH, 1);
            cal.add(java.util.Calendar.MONTH, -(nilai.size() - 1 - i));
            canvas.drawText(NAMA_BULAN[cal.get(java.util.Calendar.MONTH)], xs[i], h - 16, teks);
        }
    }
}
