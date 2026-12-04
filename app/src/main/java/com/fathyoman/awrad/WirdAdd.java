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
