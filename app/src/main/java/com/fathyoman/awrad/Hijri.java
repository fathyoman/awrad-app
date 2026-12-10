package com.fathyoman.awrad;

import java.util.Calendar;
import java.util.GregorianCalendar;

/**
 * Offline Hijri date (feature-list section 1: التاريخ الهجري والمناسبات).
 * Arithmetic (civil) Islamic calendar: 30-year cycle, 11 leap years.
 * Can drift a day from sighting-based calendars, so the screen labels it
 * "تقريبي".
 */
public final class Hijri {

    private static final double ISLAMIC_EPOCH = 1948439.5; // Julian day of 1 Muharram 1 AH

    public static final String[] MONTHS = {
            "محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة",
            "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"};

    public static final String[] WEEKDAYS = {
            "الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت"};

    private Hijri() {
    }

    /** [day, month(1-12), year] of the Hijri date for the given Gregorian day. */
    public static int[] of(int gy, int gm, int gd) {
        double jd = gregorianToJd(gy, gm, gd);
        int days = (int) Math.floor(jd - ISLAMIC_EPOCH) + 1;
        int year = (int) ((30.0 * (days - 1) + 10646.0) / 10631.0);
        int dayOfYear = days - startOfYear(year) + 1;
        int month = 1;
        /* Fix #1: this walk used to run off the end of the year. monthDays(year, 13) returns 30
           (13 is odd), so nothing stopped it, the month index reached 13 on the last day of some
           years, and every caller that printed MONTHS[month - 1] crashed there. Two changes: the
           year start is the canonical one (below), which makes the twelve months add up to the
           same year length the year formula produces, and the walk rolls into the next year the
           moment month passes 12 instead of reading a thirteenth month. */
        while (dayOfYear > monthDays(year, month)) {
            dayOfYear -= monthDays(year, month);
            month++;
            if (month > 12) {
                month = 1;
                year++;
            }
        }
        return new int[]{dayOfYear, month, year};
    }

    public static int[] today() {
        GregorianCalendar g = new GregorianCalendar();
        return of(g.get(Calendar.YEAR), g.get(Calendar.MONTH) + 1, g.get(Calendar.DAY_OF_MONTH));
    }

    public static String format(int[] dmy) {
        return dmy[0] + " " + MONTHS[dmy[1] - 1] + " " + dmy[2] + " هـ";
    }

    public static String todayLine() {
        GregorianCalendar g = new GregorianCalendar();
        String week = WEEKDAYS[(g.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY + 7) % 7];
        return week + "، " + format(today());
    }

    public static String gregorianLine() {
        GregorianCalendar g = new GregorianCalendar();
        return g.get(Calendar.DAY_OF_MONTH) + "/" + (g.get(Calendar.MONTH) + 1)
                + "/" + g.get(Calendar.YEAR) + " م";
    }

    private static boolean leap(int year) {
        return (((year * 11) + 14) % 30) < 11;
    }

    private static int monthDays(int year, int month) {
        if (month % 2 == 1) {
            return 30;
        }
        if (month != 12) {
            return 29;
        }
        return leap(year) ? 30 : 29;
    }

    /**
     * Day counter value of 1 Muharram of the given year: (year-1)*354 + floor((3 + 11*year)/30) + 1.
     * 1.495 used (years * 10631) / 30 here, which is the same series with the wrong offset: it put
     * the year boundary a day away from where the twelve month lengths put it, so the month walk
     * could end on a day the year does not have. With this start the two agree exactly.
     */
    private static int startOfYear(int year) {
        return 354 * (year - 1) + (3 + 11 * year) / 30 + 1;
    }

    private static double gregorianToJd(int y, int m, int d) {
        int a = (14 - m) / 12;
        int yy = y + 4800 - a;
        int mm = m + 12 * a - 3;
        return d + ((153 * mm + 2) / 5) + 365L * yy + yy / 4 - yy / 100 + yy / 400 - 32045;
    }

    // ------------------------------------------------------------- occasions

    /**
     * Fixed-date Islamic occasions: [month, day, name]. Off tonight/tomorrow
     * matching is done on the Hijri date of the coming days.
     */
    /** Fixed-date Islamic occasions as [month, day]. */
    public static final int[][] OCCASIONS = {
            {1, 1}, {1, 10}, {3, 12}, {7, 27}, {8, 15},
            {9, 1}, {9, 27}, {10, 1}, {12, 9}, {12, 10},
    };

    /** The occasion matching today's Hijri date, or "" when none. */
    public static String occasionToday() {
        int[] t = today();
        return occasionName(t[1], t[0]);
    }

    public static String occasionName(int month, int day) {
        for (int[] o : OCCASIONS) {
            if (o[0] == month && o[1] == day) {
                switch (month * 100 + day) {
                    case 101: return "رأس السنة الهجرية";
                    case 110: return "يوم عاشوراء";
                    case 312: return "المولد النبوي الشريف";
                    case 727: return "ليلة الإسراء والمعراج";
                    case 815: return "ليلة النصف من شعبان";
                    case 901: return "بداية شهر رمضان";
                    case 927: return "ليلة القدر";
                    case 1001: return "عيد الفطر المبارك";
                    case 1209: return "يوم عرفة";
                    case 1210: return "عيد الأضحى المبارك";
                    default: return "";
                }
            }
        }
        return "";
    }

    /** The next upcoming occasion within the coming 40 days, or "" when none. */
    public static String nextOccasion() {
        GregorianCalendar g = new GregorianCalendar();
        for (int i = 1; i <= 40; i++) {
            g.add(Calendar.DAY_OF_MONTH, 1);
            int[] h = of(g.get(Calendar.YEAR), g.get(Calendar.MONTH) + 1,
                    g.get(Calendar.DAY_OF_MONTH));
            String name = occasionName(h[1], h[0]);
            if (name.length() > 0) {
                return name + " (" + (i == 1 ? "غدًا" : "بعد " + i + " يوم") + ")";
            }
        }
        return "";
    }
}
