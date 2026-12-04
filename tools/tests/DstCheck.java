import com.fathyoman.awrad.PrayerClock;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * 1.416/1.417 regression test: it calls the app's own PrayerClock.instantsFor().
 *
 * Egypt starts DST at 00:00 on the last Friday of April, so midnight does not exist on
 * 2026-04-24: Calendar.set(HOUR_OF_DAY, 0) lands on 01:00 and adding the prayer offset as
 * milliseconds pushed every prayer one hour late (the reviewer's finding). The fix sets the
 * wall-clock hour and minute per prayer instead of adding ms to midnight.
 */
public class DstCheck {

    static String fmt(long ms, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(ms);
        return String.format("%04d-%02d-%02d %02d:%02d", c.get(Calendar.YEAR),
                c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    static int minutesOfDay(long ms, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(ms);
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    /** Fajr (index 5 = today, prayer 0) as minutes after local midnight for one date. */
    static int fajr(TimeZone tz, int y, int mo, int d) {
        Calendar day = Calendar.getInstance(tz);
        day.clear();
        day.set(y, mo, d);
        return minutesOfDay(PrayerClock.instantsFor(day, 30.79, 31.00)[5], tz);
    }

    public static void main(String[] args) {
        TimeZone tz = TimeZone.getTimeZone("Africa/Cairo");
        TimeZone.setDefault(tz);

        // Egypt: DST starts 00:00 on the last Friday of April and ends at the end of the last
        // Thursday of October. Midnight does not exist on those days, which is what broke the
        // old "midnight + milliseconds" arithmetic (every prayer came out one hour late).
        // The sun moves a minute or two a day, so a day that sits an hour off its neighbours is
        // exactly the defect.
        int before = fajr(tz, 2026, Calendar.APRIL, 23);
        int day = fajr(tz, 2026, Calendar.APRIL, 24);
        int after = fajr(tz, 2026, Calendar.APRIL, 25);
        // the clock jumps forward an hour that night, so the prayer must land ~60 min later
        // than the day before (the old bug made it ~120)
        boolean ok = Math.abs((day - before) - 60) <= 5;
        System.out.println("Fajr 2026-04-23 " + before / 60 + ":" + String.format("%02d", before % 60)
                + " | 04-24 " + day / 60 + ":" + String.format("%02d", day % 60)
                + " | 04-25 " + after / 60 + ":" + String.format("%02d", after % 60)
                + "  (DST start: +60 min vs the day before, tolerance 5)");

        int ob = fajr(tz, 2026, Calendar.OCTOBER, 28);
        int od = fajr(tz, 2026, Calendar.OCTOBER, 29);
        int oa = fajr(tz, 2026, Calendar.OCTOBER, 30);
        // the clock falls back an hour that night, so the day after lands ~60 min earlier
        boolean ok2 = Math.abs((oa - od) + 60) <= 5;
        System.out.println("Fajr 2026-10-28 " + ob / 60 + ":" + String.format("%02d", ob % 60)
                + " | 10-29 " + od / 60 + ":" + String.format("%02d", od % 60)
                + " | 10-30 " + oa / 60 + ":" + String.format("%02d", oa % 60)
                + "  (DST end: -60 min vs the day before, tolerance 5)");

        if (!ok || !ok2) {
            System.out.println("DST CHECK FAIL");
            System.exit(1);
        }
        System.out.println("DST CHECK PASS");
    }
}
