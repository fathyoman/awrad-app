package com.fathyoman.awrad;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.widget.RemoteViews;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.List;

/** Home-screen widgets. Light: system update period only, values computed at refresh. */
public final class AwWidgets {
    private AwWidgets() {
    }

    static final String[] PN = {"الفجر", "الشروق", "الظهر", "العصر", "المغرب", "العشاء"};
    static final String ACT_TAP = "com.fathyoman.awrad.WIDGET_TAP";
    static final int GOLD = 0xFFE4C76B;

    static String ar(long n) {
        String s = String.valueOf(n);
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            b.append(c >= '0' && c <= '9' ? (char) ('\u0660' + (c - '0')) : c);
        }
        return b.toString();
    }

    static String arT(String hhmm) {
        return ar2(hhmm);
    }

    static String ar2(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            b.append(c >= '0' && c <= '9' ? (char) ('\u0660' + (c - '0')) : c);
        }
        return b.toString();
    }

    static void init(Context c) {
        Extras.init(c);
        Tasbeeh.init(c);
    }

    static double[] today() {
        return PrayerTimes.times(Calendar.getInstance(), Extras.cityLat(), Extras.cityLon());
    }

    /** {index, minutesLeft} of the next of the five prayers. */
    static int[] next() {
        Calendar now = Calendar.getInstance();
        double nowH = now.get(Calendar.HOUR_OF_DAY) + now.get(Calendar.MINUTE) / 60.0;
        double[] t = today();
        int[] ids = {0, 2, 3, 4, 5};
        for (int i : ids) {
            if (t[i] > nowH) {
                return new int[]{i, (int) Math.round((t[i] - nowH) * 60)};
            }
        }
        Calendar tm = Calendar.getInstance();
        tm.add(Calendar.DAY_OF_MONTH, 1);
        double f = PrayerTimes.times(tm, Extras.cityLat(), Extras.cityLon())[0];
        return new int[]{0, (int) Math.round((24 - nowH + f) * 60)};
    }

    static String left(int m) {
        int h = m / 60, mm = m % 60;
        if (h == 0) {
            return "بعد " + ar(mm) + " د";
        }
        return "بعد " + ar(h) + " س " + ar(mm) + " د";
    }

    static PendingIntent open(Context c, int req, Class<?> cls, String js) {
        Intent i = new Intent(c, cls);
        if (js != null) {
            i.putExtra("js", js);
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, req, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static PendingIntent openWeb(Context c, int req, String js) {
        return open(c, req, ToolsActivity.class, js);
    }

    abstract static class Base extends AppWidgetProvider {
        abstract RemoteViews build(Context c);

        PendingIntent tap(Context c) {
            return openWeb(c, 1, "sidebarGo('plus');AWP.go('pray')");
        }

        @Override
        public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
            /* 2.04 (Fathy): a widget can be updated before any screen opened, and Quran reads
               its surah list through the Context. Handing it over here is what keeps that first
               call from poisoning the process (see the guard in Quran.loadMeta). */
            try {
                Quran.init(c);
            } catch (Throwable ignored) {
            }
            for (int id : ids) {
                try {
                    RemoteViews v = build(c);
                    m.updateAppWidget(id, v);
                } catch (Throwable e) {
                    // keep the last good widget
                }
            }
        }

        @Override
        public void onReceive(Context c, Intent i) {
            if (ACT_TAP.equals(i.getAction())) {
                try {
                    init(c);
                    List<String> ids = Tasbeeh.ids();
                    if (!ids.isEmpty()) {
                        Tasbeeh.tap(ids.get(0), new boolean[1]);
                    }
                } catch (Throwable e) {
                    // ignore
                }
                AppWidgetManager m = AppWidgetManager.getInstance(c);
                onUpdate(c, m, m.getAppWidgetIds(new ComponentName(c, getClass())));
                return;
            }
            super.onReceive(c, i);
        }

        RemoteViews small(Context c, String t, String v, String s, String u, PendingIntent pi) {
            RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.w_small);
            fill(r, t, v, s, u, pi);
            return r;
        }

        RemoteViews wide(Context c, String t, String v, String s, String u, PendingIntent pi) {
            RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.w_wide);
            fill(r, t, v, s, u, pi);
            return r;
        }

        void fill(RemoteViews r, String t, String v, String s, String u, PendingIntent pi) {
            r.setTextViewText(R.id.t, t);
            r.setTextViewText(R.id.v, v);
            r.setTextViewText(R.id.s, s);
            r.setTextViewText(R.id.u, u);
            r.setOnClickPendingIntent(R.id.root, pi);
        }
    }

    public static class NextSmall extends Base {
        RemoteViews build(Context c) {
            init(c);
            int[] n = next();
            double[] t = today();
            return small(c, "الصلاة القادمة", PN[n[0]], ar2(PrayerTimes.hhmm(t[n[0]])), left(n[1]), tap(c));
        }
    }

    public static class NextWide extends Base {
        boolean square() {
            return false;
        }

        RemoteViews build(Context c) {
            return AwDial.build(c, square());
        }

        @Override
        public void onEnabled(Context c) {
            AwDial.schedule(c, true);
        }

        @Override
        public void onDisabled(Context c) {
            AwDial.schedule(c, false);
        }

        @Override
        public void onReceive(Context c, Intent i) {
            if (AwDial.ACT_TICK.equals(i.getAction())) {
                AwDial.refreshAll(c);
                return;
            }
            super.onReceive(c, i);
        }
    }

    public static class NextSquare extends NextWide {
        @Override
        boolean square() {
            return true;
        }

        @Override
        public void onEnabled(Context c) {
            AwDial.schedule(c, true);
        }
    }

    abstract static class Grid extends Base {
        RemoteViews list(Context c, int layout, int[] idx, String title) {
            init(c);
            RemoteViews r = new RemoteViews(c.getPackageName(), layout);
            int[] n = next();
            double[] t = today();
            r.setTextViewText(R.id.t, title + " · " + Extras.cityName());
            r.setTextViewText(R.id.s, ar2(Hijri.todayLine()));
            for (int k = 0; k < idx.length; k++) {
                int nid = c.getResources().getIdentifier("n" + k, "id", c.getPackageName());
                int hid = c.getResources().getIdentifier("h" + k, "id", c.getPackageName());
                int cid = c.getResources().getIdentifier("c" + k, "id", c.getPackageName());
                boolean hl = idx[k] == n[0];
                r.setTextViewText(nid, PN[idx[k]]);
                r.setTextViewText(hid, ar2(PrayerTimes.hhmm(t[idx[k]])));
                r.setTextColor(nid, hl ? Skin.c(0xFF06182B) : GOLD);
                r.setTextColor(hid, hl ? Skin.c(0xFF06182B) : Skin.c(0xFFF5F0E1));
                r.setInt(cid, "setBackgroundResource", hl ? R.drawable.w_chip_hl : R.drawable.w_chip);
            }
            r.setOnClickPendingIntent(R.id.root, tap(c));
            return r;
        }
    }

    public static class Times extends Grid {
        RemoteViews build(Context c) {
            return list(c, R.layout.w_times, new int[]{0, 2, 3, 4, 5}, "مواقيت الصلاة");
        }
    }

    public static class TimesLarge extends Grid {
        RemoteViews build(Context c) {
            return list(c, R.layout.w_list, new int[]{0, 1, 2, 3, 4, 5}, "مواقيت اليوم");
        }
    }

    public static class HijriCard extends Base {
        RemoteViews build(Context c) {
            init(c);
            int[] h = Hijri.today();
            return small(c, "التاريخ الهجري", ar(h[0]), Hijri.MONTHS[h[1] - 1] + " " + ar(h[2]),
                    ar2(Hijri.gregorianLine()), open(c, 5, CalendarActivity.class, null));
        }
    }

    public static class Wird extends Base {
        /* 2.04: نفس الويجت بقى بيخدم مصدرين: «يومي الروحاني» (البرنامج) وصفحة «وردي اليومي».
           مفتاح src بيقول مين آخر واحد دفع العدّاد، والضغطة بتفتح نفس المكان. */
        RemoteViews build(Context c) {
            init(c);
            android.content.SharedPreferences p = Extras.app().getSharedPreferences("awrad_widget", Context.MODE_PRIVATE);
            Calendar k = Calendar.getInstance();
            String day = k.get(Calendar.YEAR) + "-" + k.get(Calendar.DAY_OF_YEAR);
            int total = p.getInt("total", -1);
            boolean fromWird = "wird".equals(p.getString("src", ""));
            int done = day.equals(p.getString("day", "")) ? p.getInt("done", 0) : 0;
            String v = total < 0 ? "افتح المتابعة" : ar(done) + " / " + ar(total);
            String s = total <= 0 ? "" : ar(Math.round(done * 100f / total)) + "٪ أُنجز";
            PendingIntent pi = fromWird
                    ? openWeb(c, 6, "sidebarGo('wird')")
                    : openWeb(c, 6, "awOpenTool('awShowDashboard')");
            return small(c, fromWird ? "ورد النهاردة" : "ورد اليوم", v, s,
                    fromWird ? "وردي اليومي" : "يومي الروحاني", pi);
        }
    }

    /** 2.04: يحدّث ويجت الورد على الشاشة الرئيسية بعد ما صفحة الورد تدفع العدّاد. */
    static void refreshWird(Context c) {
        try {
            /* 2.04 (Fathy): the wird page pushes its counter here before any screen of ours is
               open, and the widget it rebuilds can ask Quran for a surah. Same guard as
               Base.onUpdate: hand the Context over before anything reads the surah list. */
            try {
                Quran.init(c);
            } catch (Throwable ignored) {
            }
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            ComponentName cn = new ComponentName(c, Wird.class);
            int[] ids = m.getAppWidgetIds(cn);
            if (ids == null || ids.length == 0) {
                return;
            }
            Wird w = new Wird();
            for (int id : ids) {
                try {
                    m.updateAppWidget(id, w.build(c));
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static class Dhikr extends Base {
        RemoteViews build(Context c) {
            init(c);
            List<JSONObject> all = Tasbeeh.all();
            String name = "افتح التسبيح";
            String sub = "";
            if (!all.isEmpty()) {
                JSONObject o = all.get(Calendar.getInstance().get(Calendar.DAY_OF_YEAR) % all.size());
                name = o.optString("name", name);
                sub = "الهدف " + ar(o.optInt("target", 0)) + " · عددت اليوم " + ar(Tasbeeh.today());
            }
            return wide(c, "ذكر اليوم", name, sub, "", open(c, 7, TasbeehActivity.class, null));
        }
    }

    public static class Qibla extends Base {
        RemoteViews build(Context c) {
            init(c);
            double la = Math.toRadians(Extras.cityLat()), lo = Math.toRadians(Extras.cityLon());
            double ka = Math.toRadians(21.4225), ko = Math.toRadians(39.8262);
            double d = ko - lo;
            double y = Math.sin(d) * Math.cos(ka);
            double x = Math.cos(la) * Math.sin(ka) - Math.sin(la) * Math.cos(ka) * Math.cos(d);
            double b = (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
            String[] dirs = {"شمال", "شمال شرق", "شرق", "جنوب شرق", "جنوب", "جنوب غرب", "غرب", "شمال غرب"};
            String dir = dirs[(int) Math.round(b / 45.0) % 8];
            return small(c, "اتجاه القبلة", ar(Math.round(b)) + "°", dir, Extras.cityName(), tap(c));
        }
    }

    public static class Counter extends Base {
        RemoteViews build(Context c) {
            init(c);
            List<String> ids = Tasbeeh.ids();
            String name = "لا توجد عدّادات";
            String v = "٠";
            String s = "";
            if (!ids.isEmpty()) {
                JSONObject o = Tasbeeh.find(ids.get(0));
                if (o != null) {
                    name = o.optString("name", "");
                    v = ar(o.optInt("count", 0));
                    s = "من " + ar(o.optInt("target", 0)) + " · جولات " + ar(o.optInt("rounds", 0));
                }
            }
            Intent i = new Intent().setClassName(c, "com.fathyoman.awrad.AwWidgets$Counter").setAction(ACT_TAP);
            PendingIntent pi = PendingIntent.getBroadcast(c, 9, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            return small(c, "المسبحة · اضغط للعد", v, s, name, pi);
        }
    }

    public static class Fasting extends Base {
        RemoteViews build(Context c) {
            init(c);
            Calendar k = Calendar.getInstance();
            int w = k.get(Calendar.DAY_OF_WEEK);
            int[] h = Hijri.today();
            String v, s = "";
            if (h[1] == 9) {
                v = "شهر رمضان";
            } else if (h[0] >= 13 && h[0] <= 15) {
                v = "اليوم من الأيام البيض";
            } else if (w == Calendar.MONDAY || w == Calendar.THURSDAY) {
                v = "اليوم يوم صيام";
            } else {
                int add = 0;
                int d = w;
                while (d != Calendar.MONDAY && d != Calendar.THURSDAY) {
                    d = d % 7 + 1;
                    add++;
                }
                v = "أقرب صيام " + (d == Calendar.MONDAY ? "الاثنين" : "الخميس");
                s = add == 1 ? "غدًا" : "بعد " + ar(add) + " أيام";
            }
            return wide(c, "تذكير الصيام", v, s, ar2(Hijri.todayLine()), open(c, 10, CalendarActivity.class, null));
        }
    }

    public static class Companion extends Base {
        RemoteViews build(Context c) {
            init(c);
            return small(c, "الرفيق الروحي", "ابدأ", "اضغط للفتح", "", open(c, 11, SufiGuideActivity.class, null));
        }
    }

    public static class GridW extends Base {
        RemoteViews build(Context c) {
            RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.w_grid);
            String[] lb = {"الرئيسية", "الصلاة", "الأوراد", "التسبيح", "القرآن", "التقويم", "المفضلة", "الختمة"};
            PendingIntent[] pi = {
                open(c, 20, MenuActivity.class, null),
                openWeb(c, 21, "sidebarGo('plus');AWP.go('pray')"),
                openWeb(c, 22, "sidebarGo('wird')"),
                open(c, 23, TasbeehActivity.class, null),
                open(c, 24, QuranActivity.class, null),
                open(c, 25, CalendarActivity.class, null),
                openWeb(c, 26, "awOpenTool('awShowFavorites')"),
                openWeb(c, 27, "awOpenTool('awShowKhatmaPlan')")};
            for (int i = 0; i < 8; i++) {
                int id = c.getResources().getIdentifier("g" + i, "id", c.getPackageName());
                r.setTextViewText(id, lb[i]);
                r.setOnClickPendingIntent(id, pi[i]);
            }
            return r;
        }
    }
}
