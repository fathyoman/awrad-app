package com.fathyoman.awrad;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Pages the user asked to add to «الورد اليومي» from the page menu.
 *
 * PageActivity writes here (it has no WebView to talk to), and the daily-wird app reads the
 * queue through AwBridge.wirdAdds() the next time it is shown. The queue is emptied on read so
 * a page is added once; the wird app itself is what decides whether the page is already a box.
 */
public final class WirdAdd {

    private static final String PREFS = "awrad_wird_add";
    private static final String KEY = "pending";

    private WirdAdd() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Queues one page (id + its label). False when that page is already waiting in the queue. */
    public static boolean add(Context c, String pageId, String label) {
        if (c == null || pageId == null || pageId.length() == 0) {
            return false;
        }
        try {
            JSONArray a = new JSONArray(prefs(c).getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null && pageId.equals(o.optString("id"))) {
                    return false;
                }
            }
            a.put(new JSONObject().put("id", pageId).put("label", label == null ? "" : label));
            prefs(c).edit().putString(KEY, a.toString()).apply();
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /** The queued pages as a JSON array, left in place; the wird app acks what it added. */
    public static String peek(Context c) {
        if (c == null) {
            return "[]";
        }
        try {
            String raw = prefs(c).getString(KEY, "[]");
            return raw == null || raw.length() == 0 ? "[]" : raw;
        } catch (Throwable e) {
            return "[]";
        }
    }

    /** Drops the pages the wird app confirmed it added (comma separated ids). */
    public static void clear(Context c, String idsCsv) {
        if (c == null || idsCsv == null || idsCsv.length() == 0) {
            return;
        }
        try {
            java.util.HashSet<String> done = new java.util.HashSet<String>();
            for (String s : idsCsv.split(",")) {
                String t = s.trim();
                if (t.length() > 0) {
                    done.add(t);
                }
            }
            if (done.isEmpty()) {
                return;
            }
            JSONArray src = new JSONArray(prefs(c).getString(KEY, "[]"));
            JSONArray out = new JSONArray();
            for (int i = 0; i < src.length(); i++) {
                JSONObject o = src.optJSONObject(i);
                if (o != null && !done.contains(o.optString("id"))) {
                    out.put(o);
                }
            }
            if (out.length() == 0) {
                prefs(c).edit().remove(KEY).apply();
            } else {
                prefs(c).edit().putString(KEY, out.toString()).apply();
            }
        } catch (Throwable ignored) {
        }
    }

    /** The queued pages as a JSON array; the queue is emptied. */
    public static String take(Context c) {
        if (c == null) {
            return "[]";
        }
        try {
            String raw = prefs(c).getString(KEY, "[]");
            prefs(c).edit().remove(KEY).apply();
            if (raw == null || raw.length() == 0) {
                return "[]";
            }
            return raw;
        } catch (Throwable e) {
            return "[]";
        }
    }
}
