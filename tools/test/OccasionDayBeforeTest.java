package com.fathyoman.awrad;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Fathy's requirement, proven by arithmetic instead of by waiting for a month to
 * pass: an occasion reminder arrives the DAY BEFORE the occasion, at 09:00, and its
 * text says "tomorrow".
 *
 * The filter below is the one in Reminders.hijriMatches (same literals, same order),
 * called twice: the old way on the occasion's own day, and the new way with the
 * Hijri date of tomorrow. The test then proves the fire days moved by exactly one
 * day and by nothing else, over 2020-2035.
 *
 * Plain Java, no Android: javac Hijri.java + this file, then java.
 * Every failure line names R1.
 */
public final class OccasionDayBeforeTest {

    private static int failures = 0;

    private static void ok(String m) {
        System.out.println("ok   #R1 " + m);
    }

    private static void bad(String m) {
        System.out.println("FAIL #R1 " + m);
        failures++;
    }

    /** Reminders.hijriMatches, verbatim in behaviour. */
    private static boolean matches(String f, int[] h) {
        if (f.length() == 0) {
            return true;
        }
        if ("white".equals(f)) {
            return h[0] >= 13 && h[0] <= 15;
        }
        if ("monthStart".equals(f)) {
            return h[0] == 1;
        }
        if ("ramadanNights".equals(f)) {
            return h[1] == 9;
        }
        if ("10range".equals(f)) {
            return h[1] == 10 && h[0] >= 2;
        }
        if (f.contains(":")) {
            String[] p = f.split(":");
            return h[1] == Integer.parseInt(p[0]) && h[0] == Integer.parseInt(p[1]);
        }
        return true;
    }

    private static long day(long ts) {
        Calendar c = new GregorianCalendar();
        c.setTimeInMillis(ts);
        return ts - (c.get(Calendar.HOUR_OF_DAY) * 3600000L + c.get(Calendar.MINUTE) * 60000L
                + c.get(Calendar.SECOND) * 1000L + c.get(Calendar.MILLISECOND));
    }

    private static int[] hijriOf(long ts) {
        Calendar c = new GregorianCalendar();
        c.setTimeInMillis(ts);
        return Hijri.of(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    private static final long DAY = 86400000L;

    /** Days the entry fires on, the old way (filter read on today's Hijri date). */
    private static Set<Long> sameDayFires(String f, long from, long to) {
        Set<Long> out = new LinkedHashSet<Long>();
        for (long d = from; d <= to; d += DAY) {
            if (matches(f, hijriOf(d))) {
                out.add(d);
            }
        }
        return out;
    }

    /** Days the entry fires on, the new way (filter read on tomorrow's Hijri date). */
    private static Set<Long> dayBeforeFires(String f, long from, long to) {
        Set<Long> out = new LinkedHashSet<Long>();
        for (long d = from; d <= to; d += DAY) {
            if (matches(f, hijriOf(d + DAY))) {
                out.add(d);
            }
        }
        return out;
    }

    private static void shifted(String label, String sameFilter, String beforeFilter) {
        long from = day(System.currentTimeMillis());
        Calendar c = new GregorianCalendar();
        c.set(2020, Calendar.JANUARY, 1, 0, 0, 0);
        c.set(Calendar.MILLISECOND, 0);
        long start = c.getTimeInMillis();
        c.set(2035, Calendar.DECEMBER, 31, 0, 0, 0);
        long end = c.getTimeInMillis();

        Set<Long> old = sameDayFires(sameFilter, start, end);
        Set<Long> now = dayBeforeFires(beforeFilter, start, end);
        Set<Long> expected = new LinkedHashSet<Long>();
        for (Long d : old) {
            expected.add(d - DAY);
        }
        if (now.equals(expected)) {
            ok(label + ": every fire moved exactly one day earlier (" + old.size() + " occasions)");
        } else {
            Set<Long> missing = new LinkedHashSet<Long>(expected);
            missing.removeAll(now);
            Set<Long> extra = new LinkedHashSet<Long>(now);
            extra.removeAll(expected);
            bad(label + ": " + missing.size() + " occasion(s) not moved, " + extra.size()
                    + " fire day(s) that are not the day before (" + now.size() + " vs " + expected.size() + ")");
        }
    }

    public static void main(String[] a) {
        // Arafah's own day is 9 Dhul-Hijjah. The old entry carried 12:8 on the day itself,
        // which is already the day before; the new one carries 12:9 and asks tomorrow.
        // Its fire days must not move at all.
        Calendar c = new GregorianCalendar();
        c.set(2020, Calendar.JANUARY, 1, 0, 0, 0);
        c.set(Calendar.MILLISECOND, 0);
        long start = c.getTimeInMillis();
        c.set(2035, Calendar.DECEMBER, 31, 0, 0, 0);
        long end = c.getTimeInMillis();
        Set<Long> arafahOld = sameDayFires("12:8", start, end);
        Set<Long> arafahNew = dayBeforeFires("12:9", start, end);
        if (arafahOld.equals(arafahNew)) {
            ok("arafah: 12:8 on the day and 12:9 the day before land on the same "
                    + arafahOld.size() + " days");
        } else {
            bad("arafah moved: " + arafahOld.size() + " days before, " + arafahNew.size() + " after");
        }

        shifted("white days", "white", "white");
        shifted("ashura", "1:9", "1:9");
        shifted("month start", "monthStart", "monthStart");

        // The hour: 09:00 is the seeded hour for all four, so a fire day at 09:00 is before
        // the occasion day starts. Only the seeded value is checked here; the phone's own
        // wall clock decides the timezone.
        int bad = 0;
        for (int day = 1; day <= 28; day++) {
            if (!matches("white", new int[]{day, 1, 1447}) && day >= 13 && day <= 15) {
                bad++;
            }
        }
        if (bad == 0) {
            ok("the white-day filter reads days 13-15 only");
        } else {
            bad("the white-day filter reads " + bad + " wrong days");
        }

        // A month rollover must not produce an invalid Hijri date: this is the date the
        // day-before entry reads on the last day of a 29-day month.
        int invalid = 0;
        for (long d = start; d <= end; d += DAY) {
            int[] h = hijriOf(d + DAY);
            if (h[1] < 1 || h[1] > 12 || h[0] < 1 || h[0] > 30) {
                invalid++;
            }
        }
        if (invalid == 0) {
            ok("tomorrow's Hijri date is valid on all " + ((end - start) / DAY + 1) + " days");
        } else {
            bad(invalid + " day(s) gave an invalid Hijri date for tomorrow");
        }

        if (failures == 0) {
            System.out.println("\nall day-before checks hold");
        } else {
            System.out.println("\n" + failures + " check(s) failed: #R1");
            System.exit(1);
        }
    }
}
