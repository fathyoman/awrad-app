package com.fathyoman.awrad;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * The element edit layer: every edit the admin makes on any screen, as pure JSON.
 *
 * One entry per screen, one ordered list of ops per entry. A screen is either
 *  - "act:MenuActivity"          a native screen, elements addressed by child-index path, or
 *  - "page:wazefa"               a reader page, its text blocks keep using Overlay,
 *  - "web:awliya/index.html"     a web screen, elements addressed by a DOM selector.
 *
 * Ops are additive and independent of each other, so one broken entry can only
 * lose that one edit: text, hide, del (delete), add (a new text box or card).
 * Nothing here throws and nothing here touches Android, so tools/test_admin_edit
 * can exercise the exact same code headlessly.
 */
final class AdminEditStore {

    /** Top-level key inside overlay.json, next to "pages"/"titles"/"theme". */
    static final String KEY = "edit";
    static final int VERSION = 1;

    private AdminEditStore() {
    }

    // ------------------------------------------------------------------ shape

    private static JSONObject root(JSONObject overlay, boolean create) {
        if (overlay == null) {
            return null;
        }
        JSONObject r = overlay.optJSONObject(KEY);
        if (r == null && create) {
            r = new JSONObject();
            try {
                r.put("v", VERSION);
                r.put("screens", new JSONObject());
                overlay.put(KEY, r);
            } catch (Exception e) {
                return null;
            }
        }
        return r;
    }

    private static JSONObject screens(JSONObject overlay, boolean create) {
        JSONObject r = root(overlay, create);
        if (r == null) {
            // a shipped edits.json is already the inner object: {"v":1,"screens":{...}}
            r = overlay != null && overlay.optJSONObject("screens") != null ? overlay : null;
        }
        if (r == null) {
            return null;
        }
        JSONObject s = r.optJSONObject("screens");
        if (s == null && create) {
            s = new JSONObject();
            try {
                r.put("screens", s);
            } catch (Exception e) {
                return null;
            }
        }
        return s;
    }

    static boolean validScreen(String screen) {
        return screen != null && screen.length() > 3 && screen.length() < 160
                && screen.indexOf(':') > 0 && screen.indexOf('\n') < 0;
    }

    /** Every op on one screen, in the order it was made. Never null. */
    static JSONArray list(JSONObject overlay, String screen) {
        JSONArray out = new JSONArray();
        if (!validScreen(screen)) {
            return out;
        }
        JSONObject s = screens(overlay, false);
        JSONObject e = s == null ? null : s.optJSONObject(screen);
        JSONArray a = e == null ? null : e.optJSONArray("ops");
        if (a == null) {
            return out;
        }
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) {
                out.put(o);
            }
        }
        return out;
    }

    static int count(JSONObject overlay, String screen) {
        return list(overlay, screen).length();
    }

    static int countAll(JSONObject overlay) {
        int n = 0;
        for (String s : screenKeys(overlay)) {
            n += count(overlay, s);
        }
        return n;
    }

    /** Screen keys that carry at least one op, sorted. */
    static List<String> screenKeys(JSONObject overlay) {
        List<String> out = new ArrayList<String>();
        JSONObject s = screens(overlay, false);
        if (s == null) {
            return out;
        }
        java.util.Iterator<String> it = s.keys();
        while (it.hasNext()) {
            String k = it.next();
            JSONObject e = s.optJSONObject(k);
            JSONArray a = e == null ? null : e.optJSONArray("ops");
            if (a != null && a.length() > 0) {
                out.add(k);
            }
        }
        java.util.Collections.sort(out);
        return out;
    }

    // ------------------------------------------------------------------ write

    /** Adds one op. Returns its id, or null when the op was rejected. */
    static String put(JSONObject overlay, String screen, JSONObject op) {
        if (!validScreen(screen) || op == null) {
            return null;
        }
        String kind = op.optString("op", "");
        if (!"text".equals(kind) && !"hide".equals(kind) && !"del".equals(kind)
                && !"add".equals(kind) && !"image".equals(kind) && !"size".equals(kind)
                && !"move".equals(kind)) {
            return null;
        }
        try {
            JSONObject s = screens(overlay, true);
            if (s == null) {
                return null;
            }
            JSONObject e = s.optJSONObject(screen);
            if (e == null) {
                e = new JSONObject();
                e.put("ops", new JSONArray());
                s.put(screen, e);
            }
            JSONArray a = e.optJSONArray("ops");
            if (a == null) {
                a = new JSONArray();
                e.put("ops", a);
            }
            String id = nextId(e, "web:".equals(prefixOf(screen)) ? "w" : "n");
            op.put("id", id);
            op.put("ts", System.currentTimeMillis());
            a.put(op);
            return id;
        } catch (Exception ex) {
            return null;
        }
    }

    private static String prefixOf(String screen) {
        int i = screen.indexOf(':');
        return i < 0 ? "" : screen.substring(0, i + 1);
    }

    /** Ids never come back: a per-screen counter, so an undo log or an audit line can never be confused by a reused id. */
    private static String nextId(JSONObject screenObj, String prefix) {
        int n = screenObj.optInt("n", 0);
        JSONArray a = screenObj.optJSONArray("ops");
        if (a != null) {
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                String id = o == null ? "" : o.optString("id", "");
                if (id.startsWith(prefix)) {
                    try {
                        n = Math.max(n, Integer.parseInt(id.substring(prefix.length())));
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        try {
            screenObj.put("n", n + 1);
        } catch (Exception ignored) {
        }
        return prefix + (n + 1);
    }

    /**
     * Writes an op that describes a state rather than a step (size, position, the
     * picture on one element): a second edit of the same element replaces the
     * first instead of stacking, so the list never grows by dragging.
     */
    static String upsert(JSONObject overlay, String screen, JSONObject op) {
        if (!validScreen(screen) || op == null) {
            return null;
        }
        JSONObject old = null;
        JSONArray a = list(overlay, screen);
        String sig = sig(op);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && sig.equals(sig(o))) {
                old = o;
                break;
            }
        }
        if (old == null) {
            return put(overlay, screen, op);
        }
        try {
            java.util.Iterator<String> it = op.keys();
            while (it.hasNext()) {
                String k = it.next();
                old.put(k, op.get(k));
            }
            return old.optString("id", null);
        } catch (Exception e) {
            return null;
        }
    }

    /** The op with this id on this screen, or null. */
    static JSONObject get(JSONObject overlay, String screen, String id) {
        JSONArray a = list(overlay, screen);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && id != null && id.equals(o.optString("id", ""))) {
                return o;
            }
        }
        return null;
    }

    /** Removes one op. Returns true when something was removed. */
    static boolean remove(JSONObject overlay, String screen, String id) {
        if (!validScreen(screen) || id == null) {
            return false;
        }
        JSONObject s = screens(overlay, false);
        JSONObject e = s == null ? null : s.optJSONObject(screen);
        JSONArray a = e == null ? null : e.optJSONArray("ops");
        if (a == null) {
            return false;
        }
        JSONArray keep = new JSONArray();
        boolean removed = false;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) {
                continue;
            }
            if (id.equals(o.optString("id", ""))) {
                removed = true;
                continue;
            }
            keep.put(o);
        }
        if (!removed) {
            return false;
        }
        try {
            if (keep.length() == 0) {
                s.remove(screen);
            } else {
                e.put("ops", keep);
            }
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    /** Removes the newest op on this screen, returning it (null when the screen is clean). */
    static JSONObject removeLast(JSONObject overlay, String screen) {
        JSONArray a = list(overlay, screen);
        if (a.length() == 0) {
            return null;
        }
        JSONObject last = a.optJSONObject(a.length() - 1);
        String id = last == null ? null : last.optString("id", "");
        return remove(overlay, screen, id) ? last : null;
    }

    /** Drops every op on one screen. Returns how many were dropped. */
    static int clear(JSONObject overlay, String screen) {
        int n = count(overlay, screen);
        JSONObject s = screens(overlay, false);
        if (s != null && validScreen(screen)) {
            s.remove(screen);
        }
        return n;
    }

    /** True when any screen carries an op (used by the "edited" badge and by publish). */
    static boolean has(JSONObject overlay) {
        return countAll(overlay) > 0;
    }

    // ------------------------------------------------------------ shipped edits

    /**
     * The edits that came with a content pack (assets/admin/edits.json, which
     * WebContent already serves from files/content when a pack carries a newer
     * copy). Same shape as the local layer, so one applier reads both.
     */
    static JSONObject shipped(String json) {
        if (json == null || json.trim().length() == 0) {
            return new JSONObject();
        }
        try {
            JSONObject o = new JSONObject(json);
            return o.optJSONObject(KEY) != null ? o.getJSONObject(KEY) : o;
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /**
     * Stamps every op that has not been exported yet. The edits list then shows
     * "اتصدّر" for what already went out and "مستني نت" for the rest, without a
     * second record to keep in sync.
     */
    static int markExported(JSONObject overlay, long ts) {
        int n = 0;
        for (String screen : screenKeys(overlay)) {
            JSONArray a = list(overlay, screen);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null || o.optLong("exp", 0) > 0) {
                    continue;
                }
                try {
                    o.put("exp", ts);
                    n++;
                } catch (Exception ignored) {
                }
            }
        }
        return n;
    }

    /**
     * Records what happened when the app tried to apply one op: "ok" (it landed),
     * "fail" (the element was not there, or was not the one the op was made on).
     * The edits list shows the difference and offers a retry for "fail".
     */
    static boolean setStatus(JSONObject overlay, String screen, String id, String st) {
        JSONObject o = get(overlay, screen, id);
        if (o == null || id == null) {
            return false;
        }
        if (st.equals(o.optString("st", ""))) {
            return false;
        }
        try {
            o.put("st", st);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** One op's identity inside a screen: two ops with the same signature touch the same thing. */
    static String sig(JSONObject op) {
        if (op == null) {
            return "";
        }
        String kind = op.optString("op", "");
        if ("add".equals(kind)) {
            return kind + "|" + op.optString("parent", "") + "|" + op.optString("after", "");
        }
        return kind + "|" + op.optString("sel", "");
    }

    /**
     * Local edits over shipped ones: the phone's own edit of an element wins, a
     * shipped edit fills in everything the phone has not touched, and the phone's
     * own additions are kept. Never returns null.
     */
    static JSONArray merge(JSONArray shipped, JSONArray local) {
        JSONArray out = new JSONArray();
        java.util.HashSet<String> mine = new java.util.HashSet<String>();
        if (local != null) {
            for (int i = 0; i < local.length(); i++) {
                JSONObject o = local.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                out.put(o);
                mine.add(sig(o));
            }
        }
        if (shipped != null) {
            for (int i = 0; i < shipped.length(); i++) {
                JSONObject o = shipped.optJSONObject(i);
                if (o == null || mine.contains(sig(o))) {
                    continue;
                }
                out.put(o);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ export

    /**
     * Flattens every op into key -> canonical text, the shape Publish already
     * diffs and packs ("e|<screen>|<id>" -> "<op>|<sel or parent>|<payload>").
     * Kept beside Publish.items so a later batch can publish these edits the
     * same way page text is published today.
     */
    static java.util.TreeMap<String, String> items(JSONObject overlay) {
        java.util.TreeMap<String, String> out = new java.util.TreeMap<String, String>();
        for (String screen : screenKeys(overlay)) {
            JSONArray a = list(overlay, screen);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                String kind = o.optString("op", "");
                String key = "e|" + screen + "|" + o.optString("id", "");
                String val;
                if ("add".equals(kind)) {
                    val = kind + "|" + o.optString("parent", "") + "|"
                            + o.optString("after", "") + "|" + o.optString("kind", "text") + "|"
                            + o.optString("html", o.optString("text", ""));
                } else if ("image".equals(kind)) {
                    val = kind + "|" + o.optString("sel", "") + "|" + o.optString("rel", "");
                } else if ("size".equals(kind)) {
                    val = kind + "|" + o.optString("sel", "") + "|"
                            + o.optInt("w", -1) + "|" + o.optInt("h", -1);
                } else if ("move".equals(kind)) {
                    val = kind + "|" + o.optString("sel", "") + "|"
                            + o.optInt("tx", 0) + "|" + o.optInt("ty", 0);
                } else if ("text".equals(kind)) {
                    val = kind + "|" + o.optString("sel", "") + "|"
                            + o.optString("html", o.optString("text", ""));
                } else {
                    val = kind + "|" + o.optString("sel", "") + "|";
                }
                out.put(key, val);
            }
        }
        return out;
    }
}
