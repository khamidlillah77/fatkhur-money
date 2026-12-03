package com.fatkhur.money.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import java.util.List;

/**
 * Grafik batang ganda: pengeluaran & pemasukan berdampingan per bulan (6 bulan terakhir).
 */
public class ChartBulanGanda extends View {

    private List<Long> masuk;
    private List<Long> keluar;

    private final Paint pKeluar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pMasuk = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pTeks = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGaris = new Paint(Paint.ANTI_ALIAS_FLAG);

    private static final String[] BULAN = {"Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Ags", "Sep", "Okt", "Nov", "Des"};

    public ChartBulanGanda(Context c, AttributeSet a) {
        super(c, a);
        pTeks.setColor(0xFF7B8099);
        pTeks.setTextSize(24);
        pTeks.setTextAlign(Paint.Align.CENTER);
        pGaris.setColor(0x33FFFFFF);
        pGaris.setStrokeWidth(2);
    }

    public void setData(List<Long> masuk, List<Long> keluar) {
        this.masuk = masuk;
        this.keluar = keluar;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (masuk == null || masuk.isEmpty() || keluar == null || keluar.size() < masuk.size()) return;

        long maks = 1;
        for (int i = 0; i < masuk.size(); i++) {
            maks = Math.max(maks, Math.max(masuk.get(i), keluar.get(i)));
        }

        float padBawah = 56, padAtas = 20;
        float area = h - padBawah - padAtas;
        int n = masuk.size();
        float langkahGrup = w / n;
        float lebarBatang = Math.min(28, langkahGrup * 0.28f);

        // garis bantu
        for (int g = 1; g <= 3; g++) {
            float y = padAtas + area * g / 3f;
            canvas.drawLine(0, y, w, y, pGaris);
        }

        java.util.Calendar cal = java.util.Calendar.getInstance();
        for (int i = 0; i < n; i++) {
            float cx = langkahGrup * i + langkahGrup / 2f;

            float tinggiM = area * masuk.get(i) / maks;
            float tinggiK = area * keluar.get(i) / maks;

            float xM = cx - lebarBatang - 3;
            float xK = cx + 3;

            RectF rm = new RectF(xM, padAtas + area - tinggiM, xM + lebarBatang, padAtas + area);
            RectF rk = new RectF(xK, padAtas + area - tinggiK, xK + lebarBatang, padAtas + area);

            pMasuk.setColor(0xFF3DD68C);
            canvas.drawRoundRect(rm, 6, 6, pMasuk);
            pKeluar.setColor(0xFFFF6B7A);
            canvas.drawRoundRect(rk, 6, 6, pKeluar);

            cal.set(java.util.Calendar.DAY_OF_MONTH, 1);
            cal.add(java.util.Calendar.MONTH, -(n - 1 - i));
            canvas.drawText(BULAN[cal.get(java.util.Calendar.MONTH)], cx, h - 26, pTeks);
        }

        // legenda
        float ly = h - 6;
        pMasuk.setColor(0xFF3DD68C);
        canvas.drawCircle(w / 2f - 70, ly, 7, pMasuk);
        canvas.drawText("Masuk", w / 2f - 55, ly + 8, pTeks);
        pKeluar.setColor(0xFFFF6B7A);
        canvas.drawCircle(w / 2f + 10, ly, 7, pKeluar);
        canvas.drawText("Keluar", w / 2f + 25, ly + 8, pTeks);
    }
}
