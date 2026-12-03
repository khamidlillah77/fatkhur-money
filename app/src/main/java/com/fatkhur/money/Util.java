package com.fatkhur.money;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public class Util {
    private static final NumberFormat NF = NumberFormat.getIntegerInstance(new Locale("id", "ID"));
    private static final SimpleDateFormat TANGGAL =
        new SimpleDateFormat("d MMM yyyy · HH:mm", new Locale("id", "ID"));

    public static String rupiah(long nominal) {
        return "Rp " + NF.format(Math.abs(nominal));
    }

    public static String tanggal(long waktu) {
        Calendar now = Calendar.getInstance();
        Calendar t = Calendar.getInstance();
        t.setTimeInMillis(waktu);
        if (sameDay(now, t)) {
            return new SimpleDateFormat("HH:mm", new Locale("id", "ID")).format(new Date(waktu));
        }
        now.add(Calendar.DAY_OF_MONTH, -1);
        if (sameDay(now, t)) return "Kemarin";
        return TANGGAL.format(new Date(waktu));
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
            && a.get(Calendar.MONTH) == b.get(Calendar.MONTH)
            && a.get(Calendar.DAY_OF_MONTH) == b.get(Calendar.DAY_OF_MONTH);
    }
}
