package com.fathyoman.awrad;

import android.app.AlertDialog;
import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.GregorianCalendar;

/**
 * التنبيهات الذكية (feature-list section 6): seeds the religious reminder
 * set on top of the existing reminder store, and adds the fire-time filters
 * those reminders need - weekday filters (Friday, Monday/Thursday), Hijri
 * date filters (white days, Ashura, Arafah, Shawwal, Hijri month starts,
 * Ramadan nights), plus the pause-all switch and the notification sound
 * choice. Alarms stay daily one-shots; the filter is evaluated when the
 * alarm fires, so a Friday reminder simply stays quiet on other days.
 */
public final class Reminders {

    public static final String CHANNEL_DEFAULT = ReminderReceiver.CHANNEL;
    public static final String CHANNEL_SILENT = "awrad-reminders-silent";
    public static final String CHANNEL_VIBRATE = "awrad-reminders-vibrate";

    private Reminders() {
    }

    // ------------------------------------------------------------- prefs

    public static boolean paused(Context c) {
        return c.getSharedPreferences("awrad", Context.MODE_PRIVATE)
                .getBoolean("notifPaused", false);
    }

    public static void setPaused(Context c, boolean on) {
        c.getSharedPreferences("awrad", Context.MODE_PRIVATE)
                .edit().putBoolean("notifPaused", on).apply();
    }

    /** 0 default sound, 1 silent, 2 vibrate only. */
    public static int sound(Context c) {
        return c.getSharedPreferences("awrad", Context.MODE_PRIVATE)
                .getInt("notifSound", 0);
    }

    public static void setSound(Context c, int v) {
        c.getSharedPreferences("awrad", Context.MODE_PRIVATE)
                .edit().putInt("notifSound", v).apply();
    }

    public static boolean openSummary(Context c) {
        return c.getSharedPreferences("awrad", Context.MODE_PRIVATE)
                .getBoolean("openSummary", true);
    }

    public static void setOpenSummary(Context c, boolean on) {
        c.getSharedPreferences("awrad", Context.MODE_PRIVATE)
                .edit().putBoolean("openSummary", on).apply();
    }

    public static String channelFor(Context c) {
        switch (sound(c)) {
            case 1:
                return CHANNEL_SILENT;
            case 2:
                return CHANNEL_VIBRATE;
            default:
                return CHANNEL_DEFAULT;
        }
    }

    // ------------------------------------------------------------- username

    /** Token a reminder text can carry where the saved username belongs. */
    public static final String NAME_TOKEN = "{name}";

    public static boolean hasNameToken(String s) {
        return s != null && s.contains(NAME_TOKEN);
    }

    /** Replaces {name} with the saved username; empty string when none is set. */
    public static String substituteName(String s) {
        if (s == null) {
            return "";
        }
        if (!s.contains(NAME_TOKEN)) {
            return s;
        }
        return s.replace(NAME_TOKEN, Data.username()).replaceAll("  +", " ").trim();
    }

    /**
     * Every notification addresses him by the saved username (Fathy, 40611804):
     * his "يا فتحي ..." wording in front of the body, unless the text already
     * carries a {name} token. Untouched when no username is set.
     */
    public static String personalize(String s) {
        if (s == null) {
            return "";
        }
        if (s.contains(NAME_TOKEN)) {
            return substituteName(s);
        }
        String name = Data.username();
        if (name.length() == 0 || s.trim().length() == 0) {
            return s;
        }
        return "يا " + name + " " + s;
    }

    // ------------------------------------------------------------- seeding

    /** Adds the section-6 reminder set once; each can be edited or disabled in the list. */
    public static void seed() {
        Context c = Extras.app();
        if (c == null) {
            return;
        }
        if (c.getSharedPreferences("awrad", Context.MODE_PRIVATE)
                .getBoolean("smartRemindersMade", false)) {
            migrateDayBefore(c);
            return;
        }
        c.getSharedPreferences("awrad", Context.MODE_PRIVATE)
                .edit().putBoolean("smartRemindersMade", true).apply();

        put(Extras.makeNotif("smart:morning", "أذكار الصباح", "حان وقت أذكار الصباح",
                "clock", 0, 6, 0, ""), null, null);
        put(Extras.makeNotif("smart:evening", "أذكار المساء", "حان وقت أذكار المساء",
                "asr", 15, 16, 0, ""), null, null);
        put(Extras.makeNotif("smart:sleep", "أذكار النوم", "لا تنس أذكار النوم",
                "clock", 0, 22, 30, ""), null, null);
        put(Extras.makeNotif("smart:postprayer", "أذكار ما بعد الصلاة", "أذكار ما بعد الصلاة",
                "dhuhr", 10, 12, 30, ""), null, null);
        put(Extras.makeNotif("smart:friday", "يوم الجمعة",
                "الجمعة: سورة الكهف والإكثار من الصلاة على النبي",
                "clock", 0, 9, 0, ""), new int[]{Calendar.FRIDAY}, null);
        put(Extras.makeNotif("smart:monthu", "صيام الاثنين والخميس", "يستحب صيام اليوم",
                "clock", 0, 8, 0, ""), new int[]{Calendar.MONDAY, Calendar.THURSDAY}, null);
        put(Extras.makeNotif("smart:white", "الأيام البيض", "غدًا من الأيام البيض - يستحب صيامه",
                "clock", 0, 9, 0, ""), null, "white", true);
        put(Extras.makeNotif("smart:ashura", "صيام عاشوراء", "غدًا عاشوراء - يستحب صيامه",
                "clock", 0, 9, 0, ""), null, "1:9", true);
        put(Extras.makeNotif("smart:arafah", "صيام يوم عرفة", "غدًا يوم عرفة - يستحب صيامه لغير الحاج",
                "clock", 0, 9, 0, ""), null, "12:9", true);
        put(Extras.makeNotif("smart:shawwal", "ستة أيام من شوال", "من صام رمضان ثم أتبعه ستاً من شوال",
                "clock", 0, 9, 0, ""), null, "10range");
        put(Extras.makeNotif("smart:monthstart", "بداية الشهر الهجري", "غدًا بداية شهر هجري جديد",
                "clock", 0, 9, 0, ""), null, "monthStart", true);
        put(Extras.makeNotif("smart:ramadan", "ليالي رمضان", "ليلة من ليالي رمضان - قيام وقرآن",
                "clock", 0, 21, 0, ""), null, "ramadanNights");
    }

    /* The seeded set already exists on installed phones, so the new shape has to be written into
       them once. Only a field that still carries the old seeded value is changed: a time or a
       text Fathy edited himself stays his. */
    private static final String[][] OCCASIONS = {
            // id, old text, new text, old h, old m, old hijri, new hijri
            {"smart:white", "اليوم من الأيام البيض - يستحب صيامه", "غدًا من الأيام البيض - يستحب صيامه", "8", "0", "white", "white"},
            {"smart:ashura", "غدًا عاشوراء - يستحب صيامه", "غدًا عاشوراء - يستحب صيامه", "20", "0", "1:9", "1:9"},
            {"smart:arafah", "غدًا يوم عرفة - يستحب صيامه لغير الحاج", "غدًا يوم عرفة - يستحب صيامه لغير الحاج", "20", "0", "12:8", "12:9"},
            {"smart:monthstart", "بدأ شهر هجري جديد", "غدًا بداية شهر هجري جديد", "8", "30", "monthStart", "monthStart"},
    };

    private static void migrateDayBefore(Context c) {
        if (c.getSharedPreferences("awrad", Context.MODE_PRIVATE)
                .getBoolean("smartDayBeforeMade", false)) {
            return;
        }
        JSONArray a = Extras.notifs();
        for (String[] row : OCCASIONS) {
            JSONObject o = null;
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.optJSONObject(i);
                if (x != null && row[0].equals(x.optString("id"))) {
                    o = x;
                }
            }
            if (o == null) {
                continue;
            }
            try {
                if (row[1].equals(o.optString("text", ""))) {
                    o.put("text", row[2]);
                }
                if (row[3].equals(o.optString("h", "")) && row[4].equals(o.optString("m", ""))) {
                    o.put("h", 9);
                    o.put("m", 0);
                }
                if (row[5].equals(o.optString("hijri", ""))) {
                    o.put("hijri", row[6]);
                }
                o.put("dayBefore", true);
                Extras.putNotif(o);
            } catch (Exception e) {
                Data.log("day-before migration failed " + row[0] + ": " + e);
            }
        }
        c.getSharedPreferences("awrad", Context.MODE_PRIVATE)
                .edit().putBoolean("smartDayBeforeMade", true).apply();
        Data.log("occasion reminders moved to the day before at 09:00");
    }

    private static void put(JSONObject o, int[] weekdays, String hijri) {
        put(o, weekdays, hijri, false);
    }

    /** dayBefore: the filter is checked against tomorrow's Hijri date (Fathy's requirement). */
    private static void put(JSONObject o, int[] weekdays, String hijri, boolean dayBefore) {
        try {
            if (dayBefore) {
                o.put("dayBefore", true);
            }
            if (weekdays != null) {
                JSONArray a = new JSONArray();
                for (int d : weekdays) {
                    a.put(d);
                }
                o.put("weekdays", a);
            }
            if (hijri != null) {
                o.put("hijri", hijri);
            }
            o.put("on", false); // seeded disabled; he enables what he wants
        } catch (Exception ignored) {
        }
        Extras.putNotif(o);
    }

    // ------------------------------------------------------------- filters

    /** True when this entry's weekday filter matches today (no filter = true). */
    private static boolean weekdayMatches(JSONObject o) {
        JSONArray days = o.optJSONArray("weekdays");
        if (days == null || days.length() == 0) {
            return true;
        }
        int today = Calendar.getInstance().get(Calendar.DAY_OF_WEEK);
        for (int i = 0; i < days.length(); i++) {
            if (days.optInt(i) == today) {
                return true;
            }
        }
        return false;
    }

    /** True when this entry's Hijri filter matches today's Hijri date. */
    private static boolean hijriMatches(JSONObject o) {
        String f = o.optString("hijri", "");
        if (f.length() == 0) {
            return true;
        }
        int[] h = Hijri.today();
        if (o.optBoolean("dayBefore", false)) {
            /* Fathy: an occasion reminder must arrive the DAY BEFORE, at 09:00, and say "tomorrow".
               So the Hijri filter is read on tomorrow's date, not today's. */
            java.util.Calendar t = java.util.Calendar.getInstance();
            t.add(java.util.Calendar.DAY_OF_YEAR, 1);
            h = Hijri.of(t.get(java.util.Calendar.YEAR), t.get(java.util.Calendar.MONTH) + 1,
                    t.get(java.util.Calendar.DAY_OF_MONTH));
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
            // six days of Shawwal: the month of Shawwal itself
            return h[1] == 10 && h[0] >= 2;
        }
        if (f.contains(":")) {
            try {
                String[] p = f.split(":");
                return h[1] == Integer.parseInt(p[0]) && h[0] == Integer.parseInt(p[1]);
            } catch (Exception e) {
                return false;
            }
        }
        return true;
    }

    /** Whether the reminder should actually notify when its alarm fires today. */
    public static boolean matchesToday(JSONObject o) {
        String only = o.optString("date", "");
        if (only.length() > 0) {
            // 1.414: a one-time wird reminder is bound to its own day.
            // 1.416: if its time had already passed when it was created, the alarm lands on the
            // next day - it must still fire there instead of being silently lost (reviewer, 220).
            String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                    .format(new java.util.Date());
            if (only.compareTo(today) > 0) {
                return false; // still in the future: nothing to show yet
            }
        }
        return weekdayMatches(o) && hijriMatches(o);
    }

    // ------------------------------------------------------------- open summary

    /** Once-a-day awrad summary when the app opens (feature-list: عرض ملخص الأوراد). */
    public static void maybeShowSummary(final android.app.Activity activity) {
        // the daily welcome card is removed for good (Fathy 46712803, after 309/310): never shown on any path
        if (true) {
            return;
        }
        try {
            if (!openSummary(activity)) {
                return;
            }
            String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                    .format(new java.util.Date());
            String last = activity.getSharedPreferences("awrad", Context.MODE_PRIVATE)
                    .getString("lastSummary", "");
            if (today.equals(last)) {
                return;
            }
            activity.getSharedPreferences("awrad", Context.MODE_PRIVATE)
                    .edit().putString("lastSummary", today).apply();

            showWelcome(activity);
        } catch (Throwable e) {
            Data.log("open summary failed: " + e);
        }
    }

    /** Salawat shown on the welcome card, copied word for word from the app itself:
     *  [0] Tasbeeh default counter, [1] wazefa/s4.txt, [2] wazefa/s5.txt. One per day. */
    private static final String[] WELCOME_SALAWAT = {
            "\u0627\u0644\u0644\u0647\u0645 \u0635\u0644 \u0639\u0644\u0649 \u0645\u062d\u0645\u062f",
            "\u0627\u0644\u0644\u0647\u0645 \u0635\u0644 \u0639\u0644\u0649 \u0633\u064a\u062f\u0646\u0627 \u0645\u062d\u0645\u062f \u0627\u0644\u0647 \u0648\u0635\u062d\u0628\u0647 \u0648\u0633\u0644\u0645",
            "\u0627\u0644\u0644\u0647\u0645 \u0635\u0644 \u0648\u0633\u0644\u0645 \u0648\u0628\u0627\u0631\u0643 \u0639\u0644\u0649 \u0633\u064a\u062f\u0646\u0627 \u0645\u062d\u0645\u062f \u0627\u0644\u0635\u0627\u062f\u0642 \u0627\u0644\u0627\u0645\u064a\u0646 \u0648\u0639\u0644\u0649 \u0627\u0644\u0647 \u0648\u0635\u062d\u0628\u0647 \u0648\u0633\u0644\u0645 \u0641\u0649 \u0643\u0644 \u0648\u0642\u062a \u0648\u062d\u064a\u0646"
    };

    private static android.widget.TextView wtext(Context c, String s, float sp, int color, boolean center) {
        android.widget.TextView t = Ui.text(c, s, sp, color);
        t.setTypeface(Data.typeface());
        t.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
        t.setTextDirection(android.view.View.TEXT_DIRECTION_RTL);
        if (center) {
            t.setGravity(android.view.Gravity.CENTER);
        }
        return t;
    }


    private static android.widget.TextView wtextBtn(Context c, String s, float sp, int color, boolean center) {
        android.widget.TextView t = Ui.textImg(c, s, sp, color);
        t.setTypeface(Data.typeface());
        t.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
        t.setTextDirection(android.view.View.TEXT_DIRECTION_RTL);
        if (center) {
            t.setGravity(android.view.Gravity.CENTER);
        }
        return t;
    }

    private static android.view.View wline(Context c, int w) {
        android.view.View v = new android.view.View(c);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x00D8B45A, 0xFFD8B45A, 0x00D8B45A});
        v.setBackground(g);
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                Ui.dp(c, w), Ui.dp(c, 1));
        lp.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        lp.setMargins(0, Ui.dp(c, 12), 0, Ui.dp(c, 12));
        v.setLayoutParams(lp);
        return v;
    }

    private static android.widget.LinearLayout wchip(Context c, String label, String value) {
        android.widget.LinearLayout ch = new android.widget.LinearLayout(c);
        ch.setOrientation(android.widget.LinearLayout.VERTICAL);
        ch.setGravity(android.view.Gravity.CENTER);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0x33000000);
        g.setCornerRadius(Ui.dp(c, 12));
        g.setStroke(Ui.dp(c, 1), 0x55D8B45A);
        ch.setBackground(g);
        int p = Ui.dp(c, 8);
        ch.setPadding(p, p, p, p);
        ch.addView(wtext(c, value, 17f, 0xFFF6E3A6, true));
        ch.addView(wtext(c, label, 12f, 0xFF9DB8AC, true));
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(Ui.dp(c, 3), 0, Ui.dp(c, 3), 0);
        ch.setLayoutParams(lp);
        return ch;
    }

    /** The daily welcome card: date, a salawat line, then the day's numbers. */
    private static void showWelcome(final android.app.Activity activity) {
        if (true) {
            return;
        }
        Quran.init(activity);
        Tasbeeh.init(activity);
        Context c = activity;
        final android.app.Dialog dlg = new android.app.Dialog(activity);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        android.widget.LinearLayout card = new android.widget.LinearLayout(c);
        card.setOrientation(android.widget.LinearLayout.VERTICAL);
        card.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        card.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Skin.c(0xFF0E4A40), Skin.c(0xFF04201B)});
        bg.setCornerRadius(Ui.dp(c, 22));
        bg.setStroke(Ui.dp(c, 2), 0xFFD8B45A);
        card.setBackground(bg);
        int pad = Ui.dp(c, 18);
        card.setPadding(pad, Ui.dp(c, 16), pad, pad);

        card.addView(wtext(c, "\u2726", 22f, 0xFFD8B45A, true));
        card.addView(wtext(c, Hijri.todayLine(), 19f, 0xFFF6E3A6, true));
        card.addView(wtext(c, Hijri.gregorianLine(), 13f, 0xFF9DB8AC, true));
        card.addView(wline(c, 180));

        int day = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_YEAR);
        android.widget.TextView salawat = wtext(c, WELCOME_SALAWAT[day % WELCOME_SALAWAT.length],
                20f, 0xFFF5F0E1, true);
        salawat.setLineSpacing(0f, 1.3f);
        card.addView(salawat);
        card.addView(wline(c, 180));

        java.util.Calendar now = java.util.Calendar.getInstance();
        double fajr = PrayerTimes.hour(now, Extras.cityLat(), Extras.cityLon(), "fajr");
        double maghrib = PrayerTimes.hour(now, Extras.cityLat(), Extras.cityLon(), "maghrib");
        android.widget.LinearLayout row1 = new android.widget.LinearLayout(c);
        row1.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        row1.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
        row1.addView(wchip(c, "\u0627\u0644\u0641\u062c\u0631", PrayerTimes.hhmm(fajr)));
        row1.addView(wchip(c, "\u0627\u0644\u0645\u063a\u0631\u0628", PrayerTimes.hhmm(maghrib)));
        card.addView(row1, new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT));

        android.widget.LinearLayout row2 = new android.widget.LinearLayout(c);
        row2.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        row2.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
        android.widget.LinearLayout.LayoutParams r2 = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        r2.setMargins(0, Ui.dp(c, 8), 0, 0);
        row2.addView(wchip(c, "\u0635\u0641\u062d\u0627\u062a \u0627\u0644\u064a\u0648\u0645",
                Extras2.opensToday() + " / " + Data.dailyGoal()));
        row2.addView(wchip(c, "\u062a\u0633\u0628\u064a\u062d\u0627\u062a \u0627\u0644\u064a\u0648\u0645",
                String.valueOf(Tasbeeh.today())));
        card.addView(row2, r2);

        String occasion = Hijri.occasionToday();
        String next = Hijri.nextOccasion();
        String extra = occasion.length() > 0 ? occasion
                : next.length() > 0 ? "\u0627\u0644\u0645\u0646\u0627\u0633\u0628\u0629 \u0627\u0644\u0642\u0627\u062f\u0645\u0629: " + next : "";
        if (extra.length() > 0) {
            android.widget.TextView t = wtext(c, extra, 14f, 0xFFD8B45A, true);
            t.setPadding(0, Ui.dp(c, 12), 0, 0);
            card.addView(t);
        }
        int[] qpos = Quran.position();
        if (qpos != null) {
            android.widget.TextView t = wtext(c, "\u0642\u0631\u0627\u0621\u062a\u0643 \u0641\u064a \u0627\u0644\u0645\u0635\u062d\u0641: "
                    + Quran.surahName(qpos[0]) + " \u0622\u064a\u0629 " + qpos[1], 13f, 0xFF9DB8AC, true);
            t.setPadding(0, Ui.dp(c, 6), 0, 0);
            card.addView(t);
        }

        android.widget.TextView ok = wtextBtn(c, "\u0627\u0644\u062d\u0645\u062f \u0644\u0644\u0647", 17f, 0xFF04201B, true);
        android.graphics.drawable.GradientDrawable okBg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFFB8862A, 0xFFF1D98F, 0xFFB8862A});
        okBg.setCornerRadius(Ui.dp(c, 22));
        ok.setBackground(okBg);
        ok.setPadding(Ui.dp(c, 36), Ui.dp(c, 10), Ui.dp(c, 36), Ui.dp(c, 10));
        ok.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                dlg.dismiss();
            }
        });
        android.widget.LinearLayout.LayoutParams okLp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        okLp.setMargins(0, Ui.dp(c, 16), 0, 0);
        card.addView(ok, okLp);

        android.widget.ScrollView sv = new android.widget.ScrollView(c);
        sv.addView(card);
        dlg.setContentView(sv);
        android.view.Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
            w.setLayout((int) (dm.widthPixels * 0.9f), android.view.WindowManager.LayoutParams.WRAP_CONTENT);
            w.setWindowAnimations(android.R.style.Animation_Dialog);
        }
        dlg.show();
    }

    /** Human label of an entry's filter for the list rows, "" when none. */
    public static String filterLabel(JSONObject o) {
        StringBuilder b = new StringBuilder();
        JSONArray days = o.optJSONArray("weekdays");
        if (days != null && days.length() > 0) {
            b.append(" · ");
            for (int i = 0; i < days.length(); i++) {
                if (i > 0) {
                    b.append(" و");
                }
                int d = days.optInt(i);
                b.append(Hijri.WEEKDAYS[(d - Calendar.SUNDAY + 7) % 7]);
            }
        }
        String f = o.optString("hijri", "");
        if (f.length() > 0) {
            b.append(" · ");
            if ("white".equals(f)) {
                b.append("الأيام البيض");
            } else if ("monthStart".equals(f)) {
                b.append("أول كل شهر هجري");
            } else if ("ramadanNights".equals(f)) {
                b.append("ليالي رمضان");
            } else if ("10range".equals(f)) {
                b.append("شوال");
            } else if (f.contains(":")) {
                String[] p = f.split(":");
                try {
                    b.append(Hijri.MONTHS[Integer.parseInt(p[0]) - 1]).append(" ")
                            .append(Integer.parseInt(p[1]));
                } catch (Exception e) {
                    b.append(f);
                }
            }
        }
        return b.toString();
    }
}
