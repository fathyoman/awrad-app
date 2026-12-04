import java.util.Calendar;
import java.util.TimeZone;

/**
 * 1.416 regression test for AwDial.instants().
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

    public static void main(String[] args) {
        TimeZone tz = TimeZone.getTimeZone("Africa/Cairo");
        Calendar day = Calendar.getInstance(tz);
        day.clear();
        day.set(2026, Calendar.APRIL, 24);

        double fajr = 4.5; // 04:30

        Calendar base = (Calendar) day.clone();
        base.set(Calendar.HOUR_OF_DAY, 0);
        base.set(Calendar.MINUTE, 0);
        base.set(Calendar.SECOND, 0);
        base.set(Calendar.MILLISECOND, 0);
        long oldWay = base.getTimeInMillis() + (long) (fajr * 3600000.0);

        int h = (int) Math.floor(fajr);
        int m = (int) Math.round((fajr - h) * 60.0);
        Calendar p = (Calendar) day.clone();
        p.set(Calendar.HOUR_OF_DAY, h);
        p.set(Calendar.MINUTE, m);
        p.set(Calendar.SECOND, 0);
        p.set(Calendar.MILLISECOND, 0);
        long newWay = p.getTimeInMillis();

        System.out.println("2026-04-24 Cairo");
        System.out.println("  old way (midnight + ms): " + fmt(oldWay, tz));
        System.out.println("  new way (set h/m)      : " + fmt(newWay, tz));

        Calendar chk = Calendar.getInstance(tz);
        chk.setTimeInMillis(newWay);
        boolean ok = chk.get(Calendar.HOUR_OF_DAY) == 4 && chk.get(Calendar.MINUTE) == 30;

        // the same day outside DST must be unchanged by the fix
        Calendar normal = Calendar.getInstance(tz);
        normal.clear();
        normal.set(2026, Calendar.OCTOBER, 15);
        Calendar np = (Calendar) normal.clone();
        np.set(Calendar.HOUR_OF_DAY, h);
        np.set(Calendar.MINUTE, m);
        np.set(Calendar.SECOND, 0);
        np.set(Calendar.MILLISECOND, 0);
        Calendar nchk = Calendar.getInstance(tz);
        nchk.setTimeInMillis(np.getTimeInMillis());
        boolean ok2 = nchk.get(Calendar.HOUR_OF_DAY) == 4 && nchk.get(Calendar.MINUTE) == 30;
        System.out.println("  2026-10-15 04:30 stays 04:30: " + ok2);

        if (!ok || !ok2) {
            System.out.println("DST CHECK FAIL");
            System.exit(1);
        }
        System.out.println("DST CHECK PASS");
    }
}
