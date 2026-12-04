package com.fathyoman.awrad;

import java.util.Calendar;

/**
 * Prayer instants for yesterday, today and tomorrow (ms since epoch), index = day*5 + prayer.
 *
 * Pure Java on purpose: the widgets, the alerts and the notification all read it, and
 * tools/tests/DstCheck runs it on a plain JVM to prove the DST-day behaviour.
 */
public final class PrayerClock {

    private PrayerClock() {
    }

    /** Sun times are Fajr, sunrise, Dhuhr, Asr, Maghrib, Isha; the five prayers are 0,2,3,4,5. */
    public static final int[] IDX = {0, 2, 3, 4, 5};

    public static long[] instantsFor(Calendar today, double lat, double lon) {
        long[] out = new long[15];
        for (int d = -1; d <= 1; d++) {
            Calendar c = (Calendar) today.clone();
            c.add(Calendar.DAY_OF_MONTH, d);
            double[] t = PrayerTimes.times(c, lat, lon);
            for (int k = 0; k < 5; k++) {
                // 1.416: set the wall-clock hour and minute instead of adding ms to midnight.
                // On a DST-start day midnight does not exist, so Calendar jumps 00:00 to 01:00
                // and every prayer came out one hour late (reviewer: Cairo, 2026-04-24).
                double hrs = t[IDX[k]];
                if (Double.isNaN(hrs) || hrs < 0) {
                    hrs = 0;
                }
                int h = (int) Math.floor(hrs);
                int mi = (int) Math.round((hrs - h) * 60.0);
                if (mi >= 60) {
                    mi -= 60;
                    h++;
                }
                Calendar p = (Calendar) c.clone();
                p.set(Calendar.HOUR_OF_DAY, h % 24);
                p.set(Calendar.MINUTE, mi);
                p.set(Calendar.SECOND, 0);
                p.set(Calendar.MILLISECOND, 0);
                out[(d + 1) * 5 + k] = p.getTimeInMillis();
            }
        }
        return out;
    }
}
