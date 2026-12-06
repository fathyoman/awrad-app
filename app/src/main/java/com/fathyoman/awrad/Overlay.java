package com.fathyoman.awrad;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Iterator;

/**
 * Pure-JSON overlay logic: the on-device edit layer merged over the shipped page data.
 * Deliberately free of Android types so tools/test_overlay.java can exercise the exact
 * same code headlessly (save -> reopen -> edit) against the real pages2.json.
 *
 * Rules kept here:
 *  - a block is edited when its overlay entry is a non-empty String (the editor writes
 *    "" for the untouched indices, so "" must never be read as "cleared");
 *  - the merged "texts" array never holds nulls: shipped blocks stay JSONObjects (with
 *    their original style object, so alignment/padding/bold survive an edit), blocks the
 *    editor appended stay plain Strings;
 *  - nothing here throws: a malformed overlay degrades to the shipped page.
 */
final class Overlay {

    /**
     * Stored for a block the editor emptied on purpose. The editor writes "" for the
     * untouched indices (so "" must never read as "cleared"), and this marker keeps
     * "cleared" distinct from "not edited" without touching overlays already on devices.
     */
    static final String CLEARED = "\u0000";

    private Overlay() {
    }

    /** The overlay entry for one page, or null when the page has no edits. */
    static JSONObject pageOver(JSONObject overlay, String pageId) {
        if (overlay == null || pageId == null) {
            return null;
        }
        JSONObject pages = overlay.optJSONObject("pages");
        return pages == null ? null : pages.optJSONObject(pageId);
    }

    /** Edited text for one block, or null when that block is not edited. */
    static String textAt(JSONObject overlay, String pageId, int index) {
        JSONObject o = pageOver(overlay, pageId);
        if (o == null) {
            return null;
        }
        JSONArray texts = o.optJSONArray("texts");
        if (texts == null || index < 0 || index >= texts.length()) {
            return null;
        }
        Object v = texts.opt(index);
        if (v instanceof String) {
            String s = (String) v;
            if (CLEARED.equals(s)) {
                return "";
            }
            if (s.length() > 0) {
                return s;
            }
        }
        return null;
    }

    static boolean isEdited(JSONObject overlay, String pageId, int index) {
        return textAt(overlay, pageId, index) != null;
    }

    /** Writes one block's text, keeping the array index-aligned with the shipped blocks. */
    static void setText(JSONObject overlay, String pageId, int index, String text) {
        if (overlay == null || pageId == null || index < 0) {
            return;
        }
        try {
            JSONObject pages = overlay.optJSONObject("pages");
            if (pages == null) {
                pages = new JSONObject();
                overlay.put("pages", pages);
            }
            JSONObject o = pages.optJSONObject(pageId);
            if (o == null) {
                o = new JSONObject();
                pages.put(pageId, o);
            }
            JSONArray texts = o.optJSONArray("texts");
            int n = Math.max(index + 1, texts == null ? 0 : texts.length());
            JSONArray next = new JSONArray();
            for (int i = 0; i < n; i++) {
                if (i == index) {
                    // an emptied block keeps its own marker so reopening does not restore it
                    next.put(text == null || text.length() == 0 ? CLEARED : text);
                } else {
                    next.put(texts == null || i >= texts.length() ? "" : texts.optString(i, ""));
                }
            }
            o.put("texts", next);
        } catch (Exception ignored) {
        }
    }

    /** 1.430 (Fathy): a block's own alignment: 0 right (default), 1 center, 2 left. */
    static int alignAt(JSONObject overlay, String pageId, int index) {
        JSONObject o = pageOver(overlay, pageId);
        if (o == null) {
            return 0;
        }
        JSONObject al = o.optJSONObject("align");
        if (al == null) {
            return 0;
        }
        return al.optInt(String.valueOf(index), 0);
    }

    static void setAlign(JSONObject overlay, String pageId, int index, int a) {
        if (overlay == null || pageId == null || index < 0) {
            return;
        }
        try {
            JSONObject pages = overlay.optJSONObject("pages");
            if (pages == null) {
                pages = new JSONObject();
                overlay.put("pages", pages);
            }
            JSONObject o = pages.optJSONObject(pageId);
            if (o == null) {
                o = new JSONObject();
                pages.put(pageId, o);
            }
            JSONObject al = o.optJSONObject("align");
            if (al == null) {
                al = new JSONObject();
                o.put("align", al);
            }
            al.put(String.valueOf(index), a);
        } catch (Exception ignored) {
        }
    }

    /** Per-index merge: keeps every shipped block's style object, appends new blocks. */
    static JSONArray mergeTexts(JSONArray baseArr, JSONArray overArr) {
        JSONArray out = new JSONArray();
        int bn = baseArr == null ? 0 : baseArr.length();
        int on = overArr == null ? 0 : overArr.length();
        int n = Math.max(bn, on);
        for (int i = 0; i < n; i++) {
            Object baseEl = i < bn ? baseArr.opt(i) : null;
            Object overEl = i < on ? overArr.opt(i) : null;
            boolean edited = overEl instanceof String && ((String) overEl).length() > 0;
            try {
                if (baseEl instanceof JSONObject) {
                    JSONObject block;
                    try {
                        block = new JSONObject(baseEl.toString());
                    } catch (Exception e) {
                        block = new JSONObject();
                    }
                    if (edited) {
                        block.put("edited", true);
                    }
                    out.put(i, block);
                } else if (edited) {
                    // A block the editor appended: plain text, no shipped style.
                    out.put(i, overEl);
                } else if (baseEl != null) {
                    out.put(i, baseEl);
                }
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    /** Shipped page + its overlay entry, merged. Never returns null. */
    static JSONObject mergePage(JSONObject base, JSONObject over) {
        JSONObject merged;
        try {
            merged = base == null ? new JSONObject() : new JSONObject(base.toString());
        } catch (Exception e) {
            merged = new JSONObject();
        }
        if (over == null) {
            return merged;
        }
        Iterator<String> it = over.keys();
        while (it.hasNext()) {
            String k = it.next();
            Object v = over.opt(k);
            if (v == null || v == JSONObject.NULL) {
                continue;
            }
            try {
                if ("texts".equals(k)) {
                    // only a real array replaces the shipped block list; a malformed value is ignored
                    if (v instanceof JSONArray) {
                        merged.put("texts", mergeTexts(merged.optJSONArray("texts"), (JSONArray) v));
                    }
                    continue;
                }
                merged.put(k, v);
            } catch (Exception ignored) {
            }
        }
        return merged;
    }
}
