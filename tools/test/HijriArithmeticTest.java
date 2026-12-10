package com.fathyoman.awrad;

import java.util.Calendar;
import java.util.GregorianCalendar;

/**
 * Review item #1, proven by arithmetic instead of by a phone: the Hijri date must
 * never reach a thirteenth month, and every day must advance by exactly one.
 *
 * It keeps the 1.495 arithmetic (oldOf) next to the shipped one (Hijri.of) so the
 * proof can be re-run after any later change to Hijri.java, not just read once in
 * a message. Plain Java, no Android: javac Hijri.java + this file, then java.
 *
 * Every failure line names #1.
 */
public final class HijriArithmeticTest {

    private static final double EPOCH = 1948439.5;
    private static int failures = 0;

    private static void ok(String m) {
        System.out.println("ok   #1 " + m);
    }

    private static void bad(String m) {
        System.out.println("FAIL #1 " + m);
        failures++;
    }

    /** The 1.495 arithmetic, verbatim: (y*10631)/30 as the year start, unbounded walk. */
    private static boolean leap(int y) {
        return (((y * 11) + 14) % 30) < 11;
    }

    private static int monthDays(int y, int m) {
        if (m % 2 == 1) {
            return 30;
        }
        if (m != 12) {
            return 29;
        }
        return leap(y) ? 30 : 29;
    }

    private static int oldDaysOfYears(int y) {
        return (y * 10631) / 30;
    }

    private static double g2jd(int y, int m, int d) {
        int a = (14 - m) / 12;
        int yy = y + 4800 - a;
        int mm = m + 12 * a - 3;
        return d + ((153 * mm + 2) / 5) + 365L * yy + yy / 4 - yy / 100 + yy / 400 - 32045;
    }

    private static int[] oldOf(int gy, int gm, int gd) {
        double jd = g2jd(gy, gm, gd);
        int days = (int) Math.floor(jd - EPOCH) + 1;
        int year = (int) ((30.0 * (days - 1) + 10646.0) / 10631.0);
        int firstDay = oldDaysOfYears(year - 1) + 1;
        int dayOfYear = days - firstDay + 1;
        int month = 1;
        int mdays;
        while (dayOfYear > (mdays = monthDays(year, month))) {
            dayOfYear -= mdays;
            month++;
        }
        return new int[]{dayOfYear, month, year};
    }

    public static void main(String[] args) {
        int[][] named = {{2025, 6, 26}, {2027, 6, 5}, {2028, 5, 24}, {2030, 5, 3}};
        for (int[] d : named) {
            int[] old = oldOf(d[0], d[1], d[2]);
            int[] now = Hijri.of(d[0], d[1], d[2]);
            String day = d[0] + "-" + d[1] + "-" + d[2];
            if (old[1] > 12) {
                ok(day + ": the 1.495 arithmetic reached month " + old[1] + " (the crash day)");
            } else {
                ok(day + ": the 1.495 arithmetic stayed inside the year, kept as a comparison");
            }
            if (now[1] < 1 || now[1] > 12 || now[0] < 1 || now[0] > 30) {
                bad(day + ": the shipped arithmetic returned " + now[0] + "/" + now[1] + "/" + now[2]);
            } else {
                ok(day + ": the shipped arithmetic returns " + now[0] + " "
                        + Hijri.MONTHS[now[1] - 1] + " " + now[2]);
            }
        }

        int total = 0;
        int outside = 0;
        int steps = 0;
        int[] prev = null;
        Calendar c = new GregorianCalendar(2020, Calendar.JANUARY, 1);
        while (c.get(Calendar.YEAR) <= 2035) {
            int y = c.get(Calendar.YEAR);
            int m = c.get(Calendar.MONTH) + 1;
            int d = c.get(Calendar.DAY_OF_MONTH);
            int[] h = Hijri.of(y, m, d);
            total++;
            if (h[1] < 1 || h[1] > 12 || h[0] < 1 || h[0] > 30) {
                outside++;
                if (outside <= 5) {
                    bad(y + "-" + m + "-" + d + ": " + h[0] + "/" + h[1] + "/" + h[2]);
                }
            }
            if (prev != null) {
                boolean one = (h[1] == prev[1] && h[2] == prev[2] && h[0] == prev[0] + 1)
                        || (h[1] == prev[1] + 1 && h[2] == prev[2] && h[0] == 1)
                        || (prev[1] == 12 && h[1] == 1 && h[2] == prev[2] + 1 && h[0] == 1);
                if (!one) {
                    steps++;
                    if (steps <= 5) {
                        bad(y + "-" + m + "-" + d + ": the date did not advance by one day ("
                                + prev[0] + "/" + prev[1] + "/" + prev[2] + " -> "
                                + h[0] + "/" + h[1] + "/" + h[2] + ")");
                    }
                }
            }
            prev = h;
            c.add(Calendar.DAY_OF_MONTH, 1);
        }
        if (outside == 0) {
            ok("2020-2035 (" + total + " days): no month outside 1..12 and no day outside 1..30");
        } else {
            bad("2020-2035: " + outside + " day(s) outside the calendar");
        }
        if (steps == 0) {
            ok("2020-2035: every day advances by exactly one day, including the year boundaries");
        } else {
            bad("2020-2035: " + steps + " day(s) where the date did not advance by exactly one");
        }

        if (failures > 0) {
            System.out.println("Hijri arithmetic: FAIL (" + failures + ")");
            System.exit(1);
        }
        System.out.println("Hijri arithmetic: PASS");
    }
}
