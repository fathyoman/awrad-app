package com.fathyoman.awrad;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Reader-side features that live beside the content overlay: favourites, private notes,
 * daily reminders, reading counters, drafts, an audit trail and the local health report.
 * Everything is stored on the device and works without a network.
 */
public final class Extras {

    private static Context ctx;

    /** The application context, for helpers that need prefs without an activity. */
    public static Context app() {
        return ctx;
    }

    private Extras() {
    }

    public static void init(Context c) {
        if (c != null) {
            ctx = c.getApplicationContext();
        }
    }

    private static SharedPreferences prefs() {
        return ctx.getSharedPreferences("awrad_extra", Context.MODE_PRIVATE);
    }

    private static JSONObject obj(String key) {
        try {
            return new JSONObject(prefs().getString(key, "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static void put(String key, JSONObject value) {
        prefs().edit().putString(key, value.toString()).apply();
    }

    // Package-visible raw accessors (used by Extras2).
    static String readRaw(String key, String def) {
        return prefs().getString(key, def);
    }

    static void writeRaw(String key, String value) {
        prefs().edit().putString(key, value).apply();
    }

    static JSONObject readObj(String key) {
        return obj(key);
    }

    static void writeObj(String key, JSONObject value) {
        put(key, value);
    }

    // ------------------------------------------------------------------ favourites

    public static boolean isFav(String pageId) {
        JSONArray a = favs();
        for (int i = 0; i < a.length(); i++) {
            if (pageId.equals(a.optString(i))) {
                return true;
            }
        }
        return false;
    }

    public static JSONArray favs() {
        try {
            return new JSONArray(prefs().getString("favs", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    /** Returns true when the page is a favourite afterwards. */
    public static boolean toggleFav(String pageId) {
        JSONArray a = favs();
        JSONArray out = new JSONArray();
        boolean had = false;
        for (int i = 0; i < a.length(); i++) {
            String id = a.optString(i);
            if (pageId.equals(id)) {
                had = true;
            } else {
                out.put(id);
            }
        }
        if (!had) {
            out.put(pageId);
        }
        prefs().edit().putString("favs", out.toString()).apply();
        return !had;
    }

    // ---------------------------------------------------------------------- notes

    public static String note(String pageId) {
        return obj("notes").optString(pageId, "");
    }

    public static boolean hasNote(String pageId) {
        return note(pageId).trim().length() > 0;
    }

    public static void setNote(String pageId, String text) {
        JSONObject o = obj("notes");
        try {
            if (text == null || text.trim().length() == 0) {
                o.remove(pageId);
            } else {
                o.put(pageId, text.trim());
            }
        } catch (Exception ignored) {
        }
        put("notes", o);
        audit(text == null || text.trim().length() == 0 ? "note cleared " + pageId
                : "note saved " + pageId);
    }

    public static List<String> notedPages() {
        List<String> out = new ArrayList<>();
        JSONObject o = obj("notes");
        Iterator<String> it = o.keys();
        while (it.hasNext()) {
            out.add(it.next());
        }
        return out;
    }

    // ----------------------------------------------------------------- reminders

    /**
     * Reminders are a small list, not one fixed slot: each has a title, a text, an on/off
     * switch and either a clock time or an offset after Fajr / Dhuhr / Maghrib. The three
     * prayer times are user-set (a real prayer-time feed needs a network), so the offsets
     * are honest approximations until he chooses a source.
     */
    public static JSONArray notifs() {
        try {
            return new JSONArray(prefs().getString("notifs", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private static void saveNotifs(JSONArray a) {
        prefs().edit().putString("notifs", a.toString()).apply();
    }

    public static JSONObject makeNotif(String id, String title, String text, String mode,
                                       int offset, int hour, int minute, String page) {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("title", title);
            o.put("text", text);
            o.put("mode", mode);
            o.put("offset", offset);
            o.put("h", hour);
            o.put("m", minute);
            o.put("on", true);
            o.put("page", page == null ? "" : page);
        } catch (Exception ignored) {
        }
        return o;
    }

    public static JSONObject notif(String id) {
        JSONArray a = notifs();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && id.equals(o.optString("id"))) {
                return o;
            }
        }
        return null;
    }

    public static void putNotif(JSONObject entry) {
        JSONArray a = notifs();
        JSONArray out = new JSONArray();
        String id = entry.optString("id");
        boolean replaced = false;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && id.equals(o.optString("id"))) {
                out.put(entry);
                replaced = true;
            } else if (o != null) {
                out.put(o);
            }
        }
        if (!replaced) {
            out.put(entry);
        }
        saveNotifs(out);
        scheduleAll();
        // 1.416: a reminder already on screen follows the new name instead of keeping the old one
        ReminderReceiver.refreshIfShown(ctx, id);
        audit("notification saved " + id + " " + entry.optString("title"));
    }

    public static void removeNotif(String id) {
        JSONArray a = notifs();
        JSONArray out = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !id.equals(o.optString("id"))) {
                out.put(o);
            }
        }
        saveNotifs(out);
        cancel(id);
        cancelSnooze(id); // 1.417: a snoozed reminder has its own alarm; deleting it must take that down too
        // 1.416: every delete path also takes down the notification it already posted
        clearShown(id);
        audit("notification removed " + id);
    }

    public static void setNotifEnabled(String id, boolean on) {
        JSONObject o = notif(id);
        if (o == null) {
            return;
        }
        try {
            o.put("on", on);
        } catch (Exception ignored) {
        }
        if (!on) {
            clearShown(id); // 1.416: switching a reminder off removes its posted notification
        }
        putNotif(o);
    }

    private static String two(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    /** First-run defaults: the four reminders he asked for. */
    public static void ensureDefaults() {
        if (ctx == null || prefs().getBoolean("defaultsMade", false)) {
            return;
        }
        prefs().edit().putBoolean("defaultsMade", true).apply();
        JSONArray a = notifs();
        a.put(makeNotif("fajr", "الوظيفة الإخلاصية", "حان وقت الوظيفة الإخلاصية بعد الفجر",
                "fajr", 30, 5, 30, ""));
        a.put(makeNotif("gawhara", "الجوهرة", "حان وقت الجوهرة بعد الظهر",
                "dhuhr", 30, 12, 30, ""));
        a.put(makeNotif("maghrib", "الوظيفة الإخلاصية", "حان وقت الوظيفة الإخلاصية بعد المغرب",
                "maghrib", 30, 18, 30, ""));
        a.put(makeNotif("daily", "الورد اليومي", "وقت الورد اليومي",
                "clock", 0, 7, 0, ""));
        saveNotifs(a);
        scheduleAll();
        audit("default notifications created");
    }

    // ------------------------------------------------------------- prayer times

    public static String cityName() {
        return prefs().getString("city", "طنطا");
    }

    public static double cityLat() {
        try {
            return Double.parseDouble(prefs().getString("lat", "30.7885"));
        } catch (Exception e) {
            return 30.7885;
        }
    }

    public static double cityLon() {
        try {
            return Double.parseDouble(prefs().getString("lon", "31.0019"));
        } catch (Exception e) {
            return 31.0019;
        }
    }

    public static void setCity(String name, double lat, double lon) {
        prefs().edit().putString("city", name).putString("lat", String.valueOf(lat))
                .putString("lon", String.valueOf(lon)).apply();
        scheduleAll();
        audit("city set " + name + " " + lat + "," + lon);
    }

    /** Today's prayer time for a key, as {hour, minute} in the device time zone. */
    public static int[] prayerBase(String key) {
        double h = PrayerTimes.hour(java.util.Calendar.getInstance(), cityLat(), cityLon(), key);
        if (Double.isNaN(h)) {
            h = 6;
        }
        int total = (int) Math.round(h * 60.0);
        total = ((total % 1440) + 1440) % 1440;
        return new int[]{total / 60, total % 60};
    }

    public static String prayerName(String key) {
        if ("fajr".equals(key)) {
            return "الفجر";
        }
        if ("dhuhr".equals(key)) {
            return "الظهر";
        }
        if ("asr".equals(key)) {
            return "العصر";
        }
        if ("maghrib".equals(key)) {
            return "المغرب";
        }
        if ("isha".equals(key)) {
            return "العشاء";
        }
        return "وقت محدد";
    }

    /** "بعد الفجر +٣٠ د" or "٠٧:٠٠" for the list rows. */
    public static String notifSummary(JSONObject o) {
        String mode = o.optString("mode", "clock");
        if ("clock".equals(mode)) {
            return two(o.optInt("h", 7)) + ":" + two(o.optInt("m", 0)) + Reminders.filterLabel(o);
        }
        int[] base = prayerBase(mode);
        int total = base[0] * 60 + base[1] + o.optInt("offset", 30);
        total = ((total % 1440) + 1440) % 1440;
        return "بعد " + prayerName(mode) + " +" + o.optInt("offset", 30) + " د  ("
                + two(total / 60) + ":" + two(total % 60) + ")" + Reminders.filterLabel(o);
    }

    /** Next fire time in millis for one entry. */
    public static long nextTrigger(JSONObject o) {
        int hour;
        int minute;
        String mode = o.optString("mode", "clock");
        if ("clock".equals(mode)) {
            hour = o.optInt("h", 7);
            minute = o.optInt("m", 0);
        } else {
            int[] base = prayerBase(mode);
            int total = base[0] * 60 + base[1] + o.optInt("offset", 30);
            total = ((total % 1440) + 1440) % 1440;
            hour = total / 60;
            minute = total % 60;
        }
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(java.util.Calendar.HOUR_OF_DAY, hour);
        c.set(java.util.Calendar.MINUTE, minute);
        c.set(java.util.Calendar.SECOND, 0);
        if (c.getTimeInMillis() <= System.currentTimeMillis()) {
            c.add(java.util.Calendar.DAY_OF_YEAR, 1);
        }
        return c.getTimeInMillis();
    }

    private static PendingIntent notifIntent(String id) {
        Intent i = new Intent(ctx, ReminderReceiver.class);
        i.setAction("com.fathyoman.awrad.REMIND");
        i.putExtra("id", id);
        return PendingIntent.getBroadcast(ctx, id.hashCode(), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** 1.416: removes a fired one-time reminder without taking down the notification it just posted. */
    public static void removeNotifQuiet(String id) {
        JSONArray a = notifs();
        JSONArray out = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !id.equals(o.optString("id"))) {
                out.put(o);
            }
        }
        saveNotifs(out);
        cancel(id);
        audit("one-time reminder finished " + id);
    }

    /** 1.417: the snooze alarm is a separate PendingIntent (ReminderReceiver, request code
     *  (id+"#snzfire").hashCode(), action REMIND_SNOOZE_FIRE). removeNotif cancels it so a wird
     *  deleted inside its ten-minute snooze window does not fire from the words the alarm carries.
     *  removeNotifQuiet deliberately does not call this: a one-time reminder that just fired still
     *  offers snooze, and that must keep working. */
    private static void cancelSnooze(String id) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) {
                return;
            }
            Intent i = new Intent(ctx, ReminderReceiver.class);
            i.setAction(ReminderReceiver.ACTION_SNOOZE_FIRE);
            i.putExtra("id", id);
            PendingIntent pi = PendingIntent.getBroadcast(ctx, (id + "#snzfire").hashCode(), i,
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            if (pi != null) {
                am.cancel(pi);
            }
        } catch (Throwable ignored) {
        }
    }

    /** 1.416: cancels a reminder notification that is currently on screen (no-op otherwise). */
    static void clearShown(String id) {
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(id.hashCode());
            }
        } catch (Throwable ignored) {
        }
    }

    private static void cancel(String id) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            am.cancel(notifIntent(id));
        }
    }

    /** Re-arms every enabled reminder. 1.418: exact to the minute (armExact below); the old
     *  "inexact on purpose" note described 1.417 and is no longer true. */
    public static void scheduleAll() {
        if (ctx == null) {
            return;
        }
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        JSONArray a = notifs();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String id = o.optString("id");
            cancel(id);
            if (!o.optBoolean("on", true)) {
                continue;
            }
            try {
                // one alarm at the next occurrence; the receiver re-arms for the following
                // day, which keeps a prayer-relative reminder correct as the times shift
                // 1.418 (Fathy 60042762): exact to the minute like prayer alerts, not inexact.
                // USE_EXACT_ALARM is in the manifest, so exact is allowed everywhere; if the
                // platform still refuses (exact alarms revoked on 31/32) fall back to inexact.
                armExact(am, nextTrigger(o), notifIntent(id));
            } catch (Throwable e) {
                Data.log("reminder schedule failed " + id + ": " + e);
            }
        }
    }

    /** 1.418: same arming rule as PrayerAlerts.arm(), exact first. */
    private static void armExact(AlarmManager am, long ts, PendingIntent p) {
        if (Build.VERSION.SDK_INT >= 23) {
            boolean exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
            if (exact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ts, p);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ts, p);
            }
        } else {
            am.setExact(AlarmManager.RTC_WAKEUP, ts, p);
        }
    }

    /** Kept for the page-level reminder button: one reminder bound to a page. */
    public static JSONObject reminder(String pageId) {
        JSONArray a = notifs();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && pageId.equals(o.optString("page"))) {
                return o;
            }
        }
        return null;
    }

    public static List<String> remindedPages() {
        List<String> out = new ArrayList<>();
        JSONArray a = notifs();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optBoolean("on", true) && o.optString("page").length() > 0) {
                out.add(o.optString("page"));
            }
        }
        return out;
    }

    public static void setReminder(String pageId, int hour, int minute, String label) {
        JSONObject old = reminder(pageId);
        String id = old == null ? "page:" + pageId : old.optString("id");
        putNotif(makeNotif(id, label == null || label.length() == 0 ? Data.pageLabel(pageId) : label,
                "تذكير بقراءة " + Data.pageLabel(pageId), "clock", 0, hour, minute, pageId));
    }

    public static void clearReminder(String pageId) {
        JSONObject old = reminder(pageId);
        if (old != null) {
            removeNotif(old.optString("id"));
        }
    }

    /** Called at start-up and after a reboot. */
    public static void rescheduleAll() {
        ensureDefaults();
        scheduleAll();
    }

    // ------------------------------------------------------------- reading counts

    public static void recordOpen(String pageId) {
        if (ctx == null || pageId == null) {
            return;
        }
        JSONObject o = obj("opens");
        try {
            o.put(pageId, o.optInt(pageId, 0) + 1);
        } catch (Exception ignored) {
        }
        put("opens", o);
        JSONObject last = obj("lastOpen");
        try {
            last.put(pageId, System.currentTimeMillis());
        } catch (Exception ignored) {
        }
        put("lastOpen", last);
    }

    public static int opens(String pageId) {
        return obj("opens").optInt(pageId, 0);
    }

    public static long lastOpen(String pageId) {
        return obj("lastOpen").optLong(pageId, 0);
    }

    /** One completed round of a dhikr counter. */
    public static void recordRound(String pageId, int done) {
        JSONObject o = obj("reads");
        try {
            o.put(pageId, o.optInt(pageId, 0) + Math.max(1, done));
        } catch (Exception ignored) {
        }
        put("reads", o);
    }

    public static int rounds(String pageId) {
        return obj("reads").optInt(pageId, 0);
    }

    public static int totalRounds() {
        JSONObject o = obj("reads");
        Iterator<String> it = o.keys();
        int sum = 0;
        while (it.hasNext()) {
            sum += o.optInt(it.next(), 0);
        }
        return sum;
    }

    public static List<String[]> topPages(int limit) {
        JSONObject o = obj("opens");
        List<String[]> rows = new ArrayList<>();
        Iterator<String> it = o.keys();
        while (it.hasNext()) {
            String id = it.next();
            rows.add(new String[]{id, String.valueOf(o.optInt(id, 0))});
        }
        java.util.Collections.sort(rows, new java.util.Comparator<String[]>() {
            @Override
            public int compare(String[] a, String[] b) {
                return Integer.parseInt(b[1]) - Integer.parseInt(a[1]);
            }
        });
        return rows.size() > limit ? rows.subList(0, limit) : rows;
    }

    // ------------------------------------------------------------- edit timestamps

    public static void markEdited(String pageId) {
        JSONObject o = obj("editedAt");
        try {
            o.put(pageId, System.currentTimeMillis());
        } catch (Exception ignored) {
        }
        put("editedAt", o);
    }

    public static long editedAt(String pageId) {
        return obj("editedAt").optLong(pageId, 0);
    }

    public static String editedWhen(String pageId) {
        long t = editedAt(pageId);
        if (t == 0) {
            return "";
        }
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(t));
    }

    // ------------------------------------------------------------------- drafts

    public static void saveDraft(String pageId, int index, String text) {
        JSONObject o = obj("drafts");
        try {
            o.put(pageId + "#" + index, text == null ? "" : text);
        } catch (Exception ignored) {
        }
        put("drafts", o);
    }

    public static String draft(String pageId, int index) {
        return obj("drafts").optString(pageId + "#" + index, "");
    }

    public static boolean hasDraft(String pageId, int index) {
        return draft(pageId, index).length() > 0;
    }

    public static void clearDraft(String pageId, int index) {
        JSONObject o = obj("drafts");
        o.remove(pageId + "#" + index);
        put("drafts", o);
    }

    // ---------------------------------------------------------------- audit trail

    private static File auditFile() {
        return new File(ctx.getFilesDir(), "audit.log");
    }

    public static void audit(String line) {
        if (ctx == null || line == null) {
            return;
        }
        try {
            String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date());
            FileOutputStream out = new FileOutputStream(auditFile(), true);
            out.write((ts + "  " + line + "\n").getBytes("UTF-8"));
            out.close();
        } catch (Throwable ignored) {
        }
    }

    public static String auditTail() {
        try {
            File f = auditFile();
            if (!f.exists()) {
                return "";
            }
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            byte[] b = new byte[(int) f.length()];
            int n = in.read(b);
            in.close();
            String all = new String(b, 0, Math.max(0, n), "UTF-8");
            String[] lines = all.split("\n");
            StringBuilder sb = new StringBuilder();
            int from = Math.max(0, lines.length - 200);
            for (int i = from; i < lines.length; i++) {
                sb.append(lines[i]).append('\n');
            }
            return sb.toString();
        } catch (Throwable e) {
            return "";
        }
    }

    public static void clearAudit() {
        try {
            auditFile().delete();
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------ find and replace

    /** Replaces inside every text block of one page. Returns the number of replacements. */
    public static int findReplace(String pageId, String find, String replace) {
        if (find == null || find.length() == 0) {
            return 0;
        }
        JSONObject p = Data.page(pageId);
        JSONArray texts = p == null ? null : p.optJSONArray("texts");
        int n = texts == null ? 0 : texts.length();
        int count = 0;
        for (int i = 0; i < n; i++) {
            String t = Data.text(pageId, i);
            if (t == null || t.indexOf(find) < 0) {
                continue;
            }
            int c = 0;
            int at = 0;
            while ((at = t.indexOf(find, at)) >= 0) {
                c++;
                at += find.length();
            }
            count += c;
            Data.setText(pageId, i, t.replace(find, replace == null ? "" : replace));
        }
        if (count > 0) {
            Data.saveUndo();
            markEdited(pageId);
            audit("replace " + count + " in " + pageId);
        }
        return count;
    }

    // ------------------------------------------------------------------- sharing

    public static String pageTextForShare(String pageId) {
        StringBuilder sb = new StringBuilder();
        sb.append(Data.pageLabel(pageId)).append("\n\n");
        JSONObject p = Data.page(pageId);
        JSONArray texts = p == null ? null : p.optJSONArray("texts");
        int n = texts == null ? 0 : texts.length();
        for (int i = 0; i < n; i++) {
            String t = Data.text(pageId, i);
            if (t == null || t.trim().length() == 0) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("\n\n");
            }
            sb.append(t.trim());
        }
        sb.append("\n\n").append(Data.appName());
        return sb.toString();
    }

    // ------------------------------------------------------------ edit lock

    public static boolean editLocked() {
        return prefs().getBoolean("editLocked", false);
    }

    public static void setEditLocked(boolean on) {
        prefs().edit().putBoolean("editLocked", on).apply();
        audit(on ? "editing locked" : "editing unlocked");
    }

    // -------------------------------------------------------------- reading mode

    public static boolean readingMode() {
        return prefs().getBoolean("reading", false);
    }

    public static void setReadingMode(boolean on) {
        prefs().edit().putBoolean("reading", on).apply();
    }

    // ------------------------------------------------------------- local health

    /** Pages that ship neither text nor images (they render the empty-page notice). */
    public static List<String> emptyPages() {
        List<String> out = new ArrayList<>();
        JSONArray ids = Data.pageIds();
        for (int k = 0; k < ids.length(); k++) {
            String id = ids.optString(k);
            JSONObject p = Data.page(id);
            if (p == null) {
                continue;
            }
            JSONArray t = p.optJSONArray("texts");
            JSONArray im = p.optJSONArray("images");
            boolean noText = t == null || t.length() == 0;
            boolean noImg = im == null || im.length() == 0;
            if (noText && noImg) {
                out.add(id);
            }
        }
        return out;
    }

    /** Images in the shipped assets that no page refers to any more. */
    public static List<String> unusedImages() {
        List<String> out = new ArrayList<>();
        try {
            java.util.HashSet<String> used = new java.util.HashSet<>();
            JSONObject pages = new JSONObject(Data.readAsset("pages2.json")).optJSONObject("pages");
            if (pages != null) {
                Iterator<String> it = pages.keys();
                while (it.hasNext()) {
                    JSONObject p = pages.optJSONObject(it.next());
                    if (p == null) {
                        continue;
                    }
                    used.add(p.optString("banner", ""));
                    used.add(p.optString("bg", ""));
                    JSONArray im = p.optJSONArray("images");
                    if (im != null) {
                        for (int i = 0; i < im.length(); i++) {
                            used.add(im.optString(i));
                        }
                    }
                }
            }
            JSONArray lib = Data.artLibrary();
            for (int i = 0; i < lib.length(); i++) {
                used.add(lib.optString(i));
            }
            String[] files = ctx.getAssets().list("img");
            if (files != null) {
                for (String f : files) {
                    if (!used.contains("img/" + f)) {
                        out.add(f);
                    }
                }
            }
        } catch (Throwable e) {
            Data.log("unused images scan failed: " + e);
        }
        return out;
    }

    /** Images that are byte-identical to another one (same size and same sha256). */
    public static List<String> duplicateImages() {
        List<String> out = new ArrayList<>();
        try {
            String[] files = ctx.getAssets().list("img");
            if (files == null) {
                return out;
            }
            java.util.HashMap<String, String> seen = new java.util.HashMap<>();
            for (String f : files) {
                byte[] b = Data.readAssetBytes("img/" + f);
                String h = Data.sha256(b);
                String prev = seen.put(h, f);
                if (prev != null) {
                    out.add(prev + " = " + f);
                }
            }
        } catch (Throwable e) {
            Data.log("duplicate scan failed: " + e);
        }
        return out;
    }

    public static long dirSize(File f) {
        if (f == null || !f.exists()) {
            return 0;
        }
        if (f.isFile()) {
            return f.length();
        }
        long sum = 0;
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                sum += dirSize(k);
            }
        }
        return sum;
    }

    public static long overlaySize() {
        long size = dirSize(new File(ctx.getFilesDir(), "overlay"));
        try {
            size += ctx.getFilesDir().length();
        } catch (Throwable ignored) {
        }
        return size;
    }

    public static long assetSize(String dir) {
        long sum = 0;
        try {
            String[] files = ctx.getAssets().list(dir);
            if (files == null) {
                return 0;
            }
            for (String f : files) {
                java.io.InputStream in = ctx.getAssets().open(dir + "/" + f);
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    sum += n;
                }
                in.close();
            }
        } catch (Throwable ignored) {
        }
        return sum;
    }

    public static String human(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return (bytes / 1024) + " KB";
        }
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    public static int editedCount() {
        int n = 0;
        JSONArray ids = Data.pageIds();
        for (int k = 0; k < ids.length(); k++) {
            if (Data.pageEdited(ids.optString(k))) {
                n++;
            }
        }
        return n;
    }

    public static List<String> editedPages() {
        List<String> out = new ArrayList<>();
        JSONArray ids = Data.pageIds();
        for (int k = 0; k < ids.length(); k++) {
            String id = ids.optString(k);
            if (Data.pageEdited(id)) {
                out.add(id);
            }
        }
        return out;
    }
}

// ============================================================================
// Phase 1 additions: bookmarks, recent pages, today's opens, reading position
// (feature-list sections 1 and 2).
// ============================================================================

class Extras2 {

    private Extras2() {
    }

    // ------------------------------------------------------------- bookmarks

    public static boolean isBookmarked(String pageId) {
        JSONArray a = bookmarks();
        for (int i = 0; i < a.length(); i++) {
            if (pageId.equals(a.optString(i))) {
                return true;
            }
        }
        return false;
    }

    public static JSONArray bookmarks() {
        try {
            return new JSONArray(Extras.readRaw("bookmarks", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    /** Returns true when the page is bookmarked afterwards. */
    public static boolean toggleBookmark(String pageId) {
        JSONArray a = bookmarks();
        JSONArray out = new JSONArray();
        boolean had = false;
        for (int i = 0; i < a.length(); i++) {
            String id = a.optString(i);
            if (pageId.equals(id)) {
                had = true;
            } else {
                out.put(id);
            }
        }
        if (!had) {
            out.put(pageId);
        }
        Extras.writeRaw("bookmarks", out.toString());
        return !had;
    }

    // --------------------------------------------------------------- recents

    /** Page ids ordered by last open, newest first, capped at 12. */
    public static List<String> recents() {
        org.json.JSONObject last = Extras.readObj("lastOpen");
        List<String[]> rows = new ArrayList<>();
        Iterator<String> it = last.keys();
        while (it.hasNext()) {
            String id = it.next();
            rows.add(new String[]{id, String.valueOf(last.optLong(id, 0))});
        }
        java.util.Collections.sort(rows, new java.util.Comparator<String[]>() {
            @Override
            public int compare(String[] a, String[] b) {
                return Long.compare(Long.parseLong(b[1]), Long.parseLong(a[1]));
            }
        });
        List<String> out = new ArrayList<>();
        for (int i = 0; i < rows.size() && i < 12; i++) {
            out.add(rows.get(i)[0]);
        }
        return out;
    }

    /** Distinct pages opened since local midnight. */
    public static int opensToday() {
        org.json.JSONObject last = Extras.readObj("lastOpen");
        java.util.Calendar mid = java.util.Calendar.getInstance();
        mid.set(java.util.Calendar.HOUR_OF_DAY, 0);
        mid.set(java.util.Calendar.MINUTE, 0);
        mid.set(java.util.Calendar.SECOND, 0);
        mid.set(java.util.Calendar.MILLISECOND, 0);
        long start = mid.getTimeInMillis();
        int n = 0;
        Iterator<String> it = last.keys();
        while (it.hasNext()) {
            if (last.optLong(it.next(), 0) >= start) {
                n++;
            }
        }
        return n;
    }

    // ------------------------------------------------------ reading position

    public static void savePosition(String pageId, int scrollY) {
        org.json.JSONObject o = Extras.readObj("positions");
        try {
            o.put(pageId, scrollY);
        } catch (Exception ignored) {
        }
        Extras.writeObj("positions", o);
        Extras.writeRaw("lastPage", pageId == null ? "" : pageId);
    }

    public static int position(String pageId) {
        return Extras.readObj("positions").optInt(pageId, 0);
    }

    public static String lastPage() {
        return Extras.readRaw("lastPage", "");
    }
}
