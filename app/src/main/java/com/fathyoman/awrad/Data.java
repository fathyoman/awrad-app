package com.fathyoman.awrad;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.graphics.Typeface;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Loads the shipped page data (assets/pages.json + assets/manifest.json + assets/text/*)
 * and keeps every edit the admin makes in an on-device overlay. The shipped files are
 * never modified: restoring drops the overlay entry, so the original bytes always win.
 */
public final class Data {

    public static final String DEFAULT_PASSWORD = "213193";

    private static Context app;
    private static SharedPreferences prefs;
    private static JSONObject root = null;      // assets/pages.json
    private static JSONObject overlay = null;   // files/overlay/overlay.json
    private static JSONObject theme = null;     // merged theme
    private static File overlayFile;
    private static File undoDir;
    /** How many edits the admin can step back through. */
    private static final int UNDO_DEPTH = 10;
    private static File overlayDir;
    private static Typeface face;
    private static String faceName;

    private Data() {
    }

    public static synchronized void init(Context c) {
        if (root != null) {
            return;
        }
        app = c.getApplicationContext();
        prefs = app.getSharedPreferences("awrad", Context.MODE_PRIVATE);
        // Fathy 46335023/46339285: wird pages open in the original look (black text on the original
        // light blue-grey) by default. Once, move every phone back to it; the golden mode and the
        // colour choices stay available in settings and are kept after this one reset.
        if (!prefs.getBoolean("lookOriginalV1", false)) {
            prefs.edit().putBoolean("goldenMode", false).putInt("bgIndex", 0)
                    .putInt("textColorIndex", 0).putBoolean("lookOriginalV1", true).apply();
        }
        overlayDir = new File(app.getFilesDir(), "overlay");
        //noinspection ResultOfMethodCallIgnored
        overlayDir.mkdirs();
        overlayFile = new File(overlayDir, "overlay.json");
        undoDir = new File(overlayDir, "undo");
        // 1.492 (Fathy 77088178): the old page explanations are gone from the app and nothing
        // reads them any more. A copy an older content pack installed sits in
        // files/content/analysis and would never be shown; delete it once so no old text is
        // left on the device. The new analysis is files/content/tahlil/<page>.json.
        File oldAnalysis = new File(new File(app.getFilesDir(), "content"), "analysis");
        if (oldAnalysis.exists()) {
            deleteRec(oldAnalysis);
        }
        try {
            try {
            root = new JSONObject(readAsset("pages2.json"));
            // v2 content carries pages+theme but no menu/appName; fill missing keys from v1
            try {
                JSONObject v1 = new JSONObject(readAsset("pages.json"));
                Iterator<String> kit = v1.keys();
                while (kit.hasNext()) {
                    String k = kit.next();
                    if (!root.has(k)) {
                        root.put(k, v1.get(k));
                    }
                }
            } catch (Exception ignored) {
            }
        } catch (Exception e) {
            root = new JSONObject(readAsset("pages.json"));
        }
        } catch (Exception e) {
            root = new JSONObject();
        }
        overlay = readJsonFile(overlayFile);
        if (overlay.length() == 0) {
            // 1.417: a save that died between rename and copy leaves the previous content in
            // overlay.tmp; read it rather than starting from an empty overlay
            overlay = readJsonFile(new File(overlayDir, "overlay.tmp"));
        }
        noticeBaseline = overlay.toString();
        theme = mergeTheme();
        int vc = 0;
        try {
            vc = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionCode;
        } catch (Exception ignored) {
        }
        if (contentBase() != vc) {
            /* 1.493 (Fathy): an app update no longer wipes the content pack. The pack stays where
               it is and keeps working; ContentUpdater still fetches a newer one by version, and
               ContentChannel drops it only when it is unusable. */
            setContentBase(vc);
            // a crash report from an older build must not greet the first launch of a new one
            clearCrash();
            app.getSharedPreferences("awrad", 0).edit().putBoolean("safe", false).putBoolean("launching", false).apply();
        }
    }

    // ---------------------------------------------------------------- assets

    /* 1.474 (Main): the app's own title file is read from the APK only. A content pack may carry
       an older titles.json, and it was overriding the shipped row titles (that is why a drawn row
       could come back with no text title at all). Content still comes from the pack. */
    private static boolean apkOnlyAsset(String path) {
        return "titles.json".equals(path);
    }

    public static String readAsset(String path) throws Exception {
        // applied content packs win over the shipped assets, except the app's own title file
        if (!apkOnlyAsset(path) && contentFile(path) != null) {
            return new String(readAssetBytes(path), "UTF-8");
        }
        AssetManager am = app.getAssets();
        InputStream in = am.open(path);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        in.close();
        return new String(out.toByteArray(), "UTF-8");
    }

    public static byte[] readAssetBytes(String path) throws Exception {
        File over = contentFile(path);
        if (over != null) {
            java.io.FileInputStream fin = new java.io.FileInputStream(over);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = fin.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            fin.close();
            return out.toByteArray();
        }
        InputStream in = app.getAssets().open(path);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        in.close();
        return out.toByteArray();
    }

    // ---------------------------------------------------------------- overlay

    private static JSONObject readJsonFile(File f) {
        try {
            if (!f.exists() || f.length() == 0) {
                return new JSONObject();
            }
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            in.close();
            return new JSONObject(new String(out.toByteArray(), "UTF-8"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** Writes the overlay; true only when the file on disk really holds what we wrote. */
    public static synchronized boolean save() {
        boolean ok = false;
        try {
            byte[] bytes = overlay.toString().getBytes("UTF-8");
            File tmp = new File(overlayDir, "overlay.tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            out.write(bytes);
            out.flush();
            out.getFD().sync();
            out.close();
            // 1.417: the live file was deleted before the rename, so a crash in between lost the
            // whole overlay. Rename over it; only if that fails fall back to delete + copy.
            if (!tmp.renameTo(overlayFile)) {
                if (overlayFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    overlayFile.delete();
                }
                if (!tmp.renameTo(overlayFile)) {
                    FileInputStream in = new FileInputStream(tmp);
                    FileOutputStream fo = new FileOutputStream(overlayFile);
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        fo.write(buf, 0, n);
                    }
                    in.close();
                    fo.close();
                }
            }
            ok = savedBytesOk(bytes.length);
        } catch (Exception e) {
            log("overlay save failed: " + e);
            ok = false;
        }
        if (ok) {
            // 2.00 (Fathy 81926932): a short word to the supervisor after any change lands.
            noticeIfChanged();
            /* 2.03 (Fathy 84708361): the before/after record of what this save changed, taken
               from the same flattening the publish pack uses. Only while a supervisor session is
               on: sync and publish write the overlay too, and those are not his edits. */
            try {
                if (adminSessionActive()) {
                    noteOverlayDiff(Publish.items(overlay));
                }
            } catch (Throwable ignored) {
            }
            /* every successful save of any kind - text, image, page, block - reaches the
               auto-publish, so an admin edit is published within a minute (Fathy). */
            try {
                Publish.onSaved();
            } catch (Throwable ignored) {
            }
        }
        return ok;
    }

    /** Reads the overlay back: the size must match and the file must parse as JSON. */
    private static boolean savedBytesOk(int expectLen) {
        try {
            if (overlayFile == null || !overlayFile.isFile() || overlayFile.length() != expectLen) {
                return false;
            }
            JSONObject back = readJsonFile(overlayFile);
            return back.length() > 0 || overlay.length() == 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Local backup of the admin edits right before an update touches content or installs. */
    public static void safetyBackup() {
        try {
            if (hasOverlay()) {
                Backup.saveLocal(Backup.makeBackup());
            }
        } catch (Throwable ignored) {
        }
    }

    /** Live overlay object (publish / sync read and patch it, then call save()). */
    public static JSONObject overlayRef() {
        return overlay;
    }

    public static boolean hasOverlay() {
        return overlay != null && overlay.length() > 0;
    }

    public static void restoreAll() {
        overlay = new JSONObject();
        save();
        theme = mergeTheme();
    }

    // ---------------------------------------------------------------- theme

    private static JSONObject mergeTheme() {
        JSONObject base;
        try {
            base = new JSONObject(root.optJSONObject("theme") != null
                    ? root.optJSONObject("theme").toString() : "{}");
        } catch (Exception e) {
            base = new JSONObject();
        }
        JSONObject over = overlay.optJSONObject("theme");
        if (over != null) {
            Iterator<String> it = over.keys();
            while (it.hasNext()) {
                String k = it.next();
                try {
                    base.put(k, over.get(k));
                } catch (Exception ignored) {
                }
            }
        }
        return base;
    }

    /** Re-merges the theme after published values were applied. */
    public static void refreshTheme() {
        theme = mergeTheme();
    }

    public static JSONObject theme() {
        return theme;
    }

    public static String themeString(String key, String def) {
        String v = theme.optString(key, def);
        return v == null || v.length() == 0 ? def : v;
    }

    public static void setThemeValue(String key, Object value) {
        try {
            JSONObject t = overlay.optJSONObject("theme");
            if (t == null) {
                t = new JSONObject();
                overlay.put("theme", t);
            }
            t.put(key, value);
            save();
            theme = mergeTheme();
        } catch (Exception ignored) {
        }
    }

    public static void clearThemeValue(String key) {
        JSONObject t = overlay.optJSONObject("theme");
        if (t != null) {
            t.remove(key);
            save();
            theme = mergeTheme();
        }
    }

    // ------------------------------------------------- transferred copy
    // Fathy: a copy transferred to another person (backup imported on a
    // different install) runs restricted: only five boxes on the home, no
    // Thursday dua, and personal data starts from zero.

    /** Stable per-install id, created once on first run. */
    public static String ownerId() {
        String id = prefs.getString("ownerId", "");
        if (id.length() == 0) {
            id = java.util.UUID.randomUUID().toString();
            prefs.edit().putString("ownerId", id).apply();
        }
        return id;
    }

    /** Marks/unmarks this install as a copy transferred to another person. */
    public static void setRestrictedCopy(boolean on) {
        prefs.edit().putBoolean("restrictedCopy", on).apply();
    }

    public static boolean restrictedCopyFlag() {
        return prefs.getBoolean("restrictedCopy", false);
    }

    /** Restricted view of the app; an open admin session sees everything. */
    public static boolean isRestrictedCopy() {
        return restrictedCopyFlag() && !adminSessionActive();
    }

    /** The only home boxes a transferred copy keeps (Fathy's list). */
    private static final String[] RESTRICTED_MENU = {"m20", "m18", "m15", "m16"};

    static boolean restrictedAllowed(String id) {
        for (String r : RESTRICTED_MENU) {
            if (r.equals(id)) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- menu

    public static JSONArray menu() {
        JSONArray m = overlay.optJSONArray("menu");
        if (m != null) {
            return m;
        }
        JSONArray r = root.optJSONArray("menu");
        return r == null ? new JSONArray() : r;
    }

    public static void setMenu(JSONArray arr) {
        try {
            overlay.put("menu", arr);
            save();
        } catch (Exception ignored) {
        }
    }


    /**
     * 2.00 (Fathy 81926932 + 81942485): ينقل صف أو قسم تحت أب تاني، مش فوق وتحت بس.
     * الأب null = الجذر. بيرفض النقل لو الهدف هو العنصر نفسه أو أي حاجة جواه.
     */
    public static boolean moveEntryAcross(String fromParent, String toParent, String entryId) {
        if (entryId == null || entryId.length() == 0) {
            return false;
        }
        if (toParent != null && (toParent.equals(entryId) || subtreeIds(entryId).contains(toParent))) {
            return false;
        }
        try {
            JSONArray copy = new JSONArray(menu().toString());
            JSONArray from = fromParent == null ? copy : kidsIn(copy, fromParent);
            JSONArray to = toParent == null ? copy : kidsIn(copy, toParent);
            if (from == null || to == null || from == to) {
                return false;
            }
            JSONObject moved = null;
            for (int i = 0; i < from.length(); i++) {
                JSONObject o = from.optJSONObject(i);
                if (o != null && entryId.equals(o.optString("id"))) {
                    moved = o;
                    break;
                }
            }
            if (moved == null) {
                return false;
            }
            saveUndo();
            JSONArray rest = new JSONArray();
            for (int i = 0; i < from.length(); i++) {
                JSONObject o = from.optJSONObject(i);
                if (o == null || !entryId.equals(o.optString("id"))) {
                    rest.put(from.get(i));
                }
            }
            to.put(moved);
            if (fromParent == null) {
                setMenu(rest);
            } else {
                JSONObject p = findNode(copy, fromParent);
                if (p == null) {
                    return false;
                }
                p.put("children", rest);
                setMenu(copy);
            }
            return true;
        } catch (Exception ignored) {
        }
        return false;
    }

    /** أبناء عقدة داخل نسخة من القايمة (مش النسخة الحية). */
    private static JSONArray kidsIn(JSONArray arr, String id) {
        JSONObject n = findNode(arr, id);
        return n == null ? null : n.optJSONArray("children");
    }

    /** Finds a menu node's children by its id (walks the whole tree). */
    public static JSONArray childrenOf(String id) {
        if (id == null) {
            return menu();
        }
        JSONObject node = findNode(menu(), id);
        if (node == null) {
            return new JSONArray();
        }
        JSONArray kids = node.optJSONArray("children");
        return kids == null ? new JSONArray() : kids;
    }

    private static JSONObject findNode(JSONArray arr, String id) {
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            if (id.equals(o.optString("id"))) {
                return o;
            }
            JSONArray kids = o.optJSONArray("children");
            if (kids != null) {
                JSONObject hit = findNode(kids, id);
                if (hit != null) {
                    return hit;
                }
            }
        }
        return null;
    }

    public static JSONObject menuNode(String id) {
        return id == null ? null : findNode(menu(), id);
    }

    // ---------------------------------------------------------------- pages

    public static JSONArray pageIds() {
        JSONArray out = new JSONArray();
        JSONObject pages = root.optJSONObject("pages");
        if (pages == null) {
            return out;
        }
        Iterator<String> it = pages.keys();
        List<String> ids = new ArrayList<>();
        while (it.hasNext()) {
            ids.add(it.next());
        }
        java.util.Collections.sort(ids);
        JSONObject added = overlay.optJSONObject("added");
        if (added != null) {
            Iterator<String> ai = added.keys();
            while (ai.hasNext()) {
                ids.add(ai.next());
            }
        }
        for (String s : ids) {
            if (!isDeletedPage(s)) {
                out.put(s);
            }
        }
        return out;
    }

    public static JSONObject page(String id) {
        JSONObject base = null;
        JSONObject pages = root == null ? null : root.optJSONObject("pages");
        if (pages != null) {
            base = pages.optJSONObject(id);
        }
        JSONObject added = overlay == null ? null : overlay.optJSONObject("added");
        if (base == null && added != null) {
            base = added.optJSONObject(id);
        }
        // Merge per index so editing one block never hides the rest, keeps every block's
        // shipped style, and appends blocks beyond the base list. Null-safe by design.
        JSONObject merged = Overlay.mergePage(base, Overlay.pageOver(overlay, id));
        if ("anfas".equals(id)) {
            // a stale content pack or old page list can leave this page without its text block:
            // fall back to the bundled text file so it never opens blank (Fathy 33168192)
            JSONArray tx = merged.optJSONArray("texts");
            if (tx == null || tx.length() == 0) {
                try {
                    JSONObject blk = new JSONObject();
                    blk.put("file", "text/anfas/s0.txt");
                    JSONObject st = new JSONObject();
                    st.put("size", 22.0);
                    st.put("color", "#FF000000");
                    st.put("pad", 8.0);
                    st.put("bold", false);
                    blk.put("style", st);
                    JSONArray arr = new JSONArray();
                    arr.put(blk);
                    merged.put("texts", arr);
                    if (!merged.has("bg") || merged.isNull("bg")) {
                        merged.put("bg", "#ffcfd8dc");
                    }
                } catch (Exception ignored) {
                }
            }
        }
        return merged;
    }

    private static JSONObject titlesRoot = null;

    private static JSONObject titles() {
        if (titlesRoot == null) {
            try {
                titlesRoot = new JSONObject(readAsset("titles.json"));
            } catch (Throwable e) {
                titlesRoot = new JSONObject();
            }
        }
        return titlesRoot;
    }

    /** Arabic display title of a page: the shipped titles.json map first
     *  (OCR'd from the original calligraphy strips), then an admin-renamed
     *  menu title, then the class-derived label. Never a raw id or an image
     *  path on screen. */
    public static String pageTitle(String id) {
        /* 1.475 (review): the order is Fathy's own rename from the admin overlay first, then the
           shipped titles.json, then the menu row title, then the class label. pageTitle never read
           customTitle at all, so a page renamed from admin kept showing the old title in the
           drawer. The image-path guard only rejects a menu row title that is a file name - a title
           Fathy typed is never a path, so his rename always wins. */
        String c = customTitle(id);
        if (c != null && c.length() > 0 && !looksLikePath(c)) {
            return c;
        }
        JSONObject pages = titles().optJSONObject("pages");
        String t = pages == null ? "" : pages.optString(id, "");
        if (t.length() > 0) {
            return t;
        }
        t = menuTitleOf(menu(), id);
        if (t.length() > 0 && !looksLikePath(t)) {
            return t;
        }
        return pageLabel(id);
    }

    /** Readable Arabic label for any menu entry: page title, section title, a real
     *  text title, else "قسم N" - never an image path (Fathy, 29700075). */
    public static String entryTitle(JSONObject item, int index) {
        if (item == null) {
            return "قسم " + (index + 1);
        }
        String pg = item.optString("page", "");
        String id = item.optString("id", "");
        String t = "";
        if (pg.length() > 0) {
            try {
                t = pageTitle(pg);
            } catch (Throwable ignored) {
            }
        }
        if (t.length() == 0 || looksLikePath(t)) {
            t = sectionTitle(id);
        }
        if (t.length() == 0 || looksLikePath(t)) {
            String raw = item.optString("title", "");
            t = looksLikePath(raw) ? "" : raw;
        }
        if (t.length() == 0) {
            t = "قسم " + (index + 1);
        }
        return t;
    }

    public static boolean looksLikePath(String t) {
        if (t == null) {
            return false;
        }
        String l = t.toLowerCase();
        return l.startsWith("img/") || l.endsWith(".webp") || l.endsWith(".png") || l.endsWith(".jpg");
    }

    /** Arabic title of a menu node (section), from titles.json. */
    public static String sectionTitle(String menuId) {
        /* 1.476 (review): a section row has no page, so a rename from the item manager was
           ignored here - sectionTitle only read titles.json. Fathy's rename comes first. */
        String c = customTitle(menuId);
        if (c != null && c.length() > 0 && !looksLikePath(c)) {
            return c;
        }
        JSONObject secs = titles().optJSONObject("sections");
        return secs == null ? "" : secs.optString(menuId, "");
    }

    /** Lists whose original title strips are visually inconsistent (mixed
     *  calligraphy sizes, faint art): their rows render as uniform clean
     *  text planks instead of the original images. */
    public static boolean cleanList(String menuId) {
        org.json.JSONArray c = titles().optJSONArray("cleanLists");
        if (c == null || menuId == null) {
            return false;
        }
        for (int i = 0; i < c.length(); i++) {
            if (menuId.equals(c.optString(i))) {
                return true;
            }
        }
        return false;
    }

    private static String menuTitleOf(JSONArray items, String pageId) {
        if (items == null) {
            return "";
        }
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o == null) {
                continue;
            }
            if (pageId.equals(o.optString("page", ""))) {
                String t = o.optString("title", "");
                if (t.length() > 0) {
                    return t;
                }
            }
            String t = menuTitleOf(o.optJSONArray("children"), pageId);
            if (t.length() > 0) {
                return t;
            }
        }
        return "";
    }

    /** A page with no entry in titles.json is named by the first line of its own text (Main 09:22):
     *  a short line without brackets, trailing colon dropped. "" when there is none. */
    private static String firstLineTitle(String id) {
        try {
            String body = text(id, 0);
            if (body == null) {
                return "";
            }
            int nl = body.indexOf('\n');
            String l = (nl < 0 ? body : body.substring(0, nl)).trim();
            while (l.endsWith(":") || l.endsWith("\uFF1A") || l.endsWith(" ")) {
                l = l.substring(0, l.length() - 1);
            }
            if (l.length() == 0 || l.length() > 70 || l.indexOf('(') >= 0 || l.indexOf('\uFD3F') >= 0) {
                return "";
            }
            return l;
        } catch (Throwable e) {
            return "";
        }
    }

    /** 1.422: bar title typed as text for pages whose bar image belonged to another page (first line of the poem, no tashkeel). */
    public static String barTitle(String id) {
        JSONObject bar = titles().optJSONObject("bar");
        String fromMap = bar == null ? "" : bar.optString(id, "");
        if (fromMap.length() > 0) {
            return fromMap;
        }
        if ("gtii".equals(id)) {
            return "كرم الله من جاء";
        }
        if ("anwar".equals(id)) {
            return "انوار الحق";
        }
        return "";
    }

    /** 1.458: a title that is stored for this page - titles.json pages map, then the menu row -
     *  and never one derived from the page's own first line (firstLineTitle). "" when the page has
     *  no stored title, so a page named after its first line never loses that line on display. */
    public static String storedTitle(String id) {
        JSONObject pages = titles().optJSONObject("pages");
        String t = pages == null ? "" : pages.optString(id, "");
        if (t.length() > 0) {
            return t;
        }
        t = menuTitleOf(menu(), id);
        if (t.length() > 0 && !t.startsWith("img/")) {
            return t;
        }
        return "";
    }

    public static String pageLabel(String id) {
        JSONObject tp = titles().optJSONObject("pages");
        String known = tp == null ? "" : tp.optString(id, "");
        if (known.length() > 0) {
            return known;
        }
        JSONObject p = page(id);
        String cls = p.optString("class", "");
        if (cls.length() == 0) {
            return p.optString("name", id);
        }
        if (p.optString("name", "").length() == 0) {
            String own = firstLineTitle(id);
            if (own.length() > 0) {
                return own;
            }
        }
        String s = cls;
        int dot = s.lastIndexOf('.');
        if (dot >= 0) {
            s = s.substring(dot + 1);
        }
        s = s.replace("Activity", "");
        if (s.length() == 0) {
            return id;
        }
        String custom = p.optString("name", "");
        return custom.length() > 0 ? custom : s;
    }

    /** Text of one block of a page: overlay first, then the original asset bytes. */
    /** The shipped asset text of a block exactly as stored (no render-time cleaning); "" if edited or missing. */
    public static String rawText(String pageId, int index) {
        if (Overlay.textAt(overlay, pageId, index) != null) {
            return "";
        }
        try {
            JSONArray texts = page(pageId).optJSONArray("texts");
            JSONObject t = texts == null ? null : texts.optJSONObject(index);
            String file = t == null ? null : t.optString("file", null);
            return file == null ? "" : readAsset(file);
        } catch (Exception e) {
            return "";
        }
    }

    public static String text(String pageId, int index) {
        String edited = Overlay.textAt(overlay, pageId, index);
        if (edited != null) {
            return stripHashes(pageId, cleanMarks(edited));
        }
        JSONObject p = page(pageId);
        JSONArray texts = p.optJSONArray("texts");
        if (texts == null || index >= texts.length()) {
            return "";
        }
        JSONObject t = texts.optJSONObject(index);
        String file = t == null ? null : t.optString("file", null);
        if (file == null) {
            return "";
        }
        try {
            return stripHashes(pageId, cleanMarks(readAsset(file)));
        } catch (Exception e) {
            return "";
        }
    }

    /** Drops leftover "$" marker lines from the source texts (7 pages carry
     *  them, e.g. a555/a666/a88): a line holding only $ and spaces is a
     *  stray marker from the original data, never real content. The shipped
     *  asset bytes stay untouched; this only cleans what renders. */
    /** emam page: the "###" marker runs in the original data are dropped at render (Fathy 33495677). */
    private static String stripHashes(String pageId, String body) {
        if (body == null || !"emam".equals(pageId) || body.indexOf("###") < 0) {
            return body;
        }
        String[] lines = body.split("\n", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i];
            if (l.indexOf("###") >= 0) {
                String r = l.replaceAll("#{3,}", "");
                if (r.trim().length() == 0) {
                    continue;
                }
                l = r;
            }
            if (sb.length() > 0 || i > 0) {
                sb.append('\n');
            }
            sb.append(l);
        }
        return sb.toString();
    }

    private static String cleanMarks(String body) {
        if (body == null) {
            return body;
        }
        // U+FFFD replacement characters (broken bytes in the original data, e.g. the
        // wives list on nasab) draw as black diamonds with a question mark: drop them at render.
        if (body.indexOf('\uFFFD') >= 0) {
            body = body.replace("\uFFFD", "");
        }
        if (body.indexOf('$') < 0) {
            return body;
        }
        String[] lines = body.split("\n", -1);
        StringBuilder sb = new StringBuilder(body.length());
        for (String ln : lines) {
            boolean marker = ln.indexOf('$') >= 0 && ln.replace("$", "").trim().length() == 0;
            if (marker) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(ln);
        }
        return sb.toString();
    }

    public static boolean isEdited(String pageId, int index) {
        return Overlay.isEdited(overlay, pageId, index);
    }

    /** Original shipped text of one block, ignoring every overlay edit (compare view). */
    public static String originalText(String pageId, int index) {
        try {
            JSONObject pages = root == null ? null : root.optJSONObject("pages");
            JSONObject p = pages == null ? null : pages.optJSONObject(pageId);
            if (p == null) {
                return "";
            }
            JSONArray texts = p.optJSONArray("texts");
            if (texts == null || index >= texts.length()) {
                return "";
            }
            Object el = texts.opt(index);
            if (el instanceof String) {
                return (String) el;
            }
            JSONObject t = texts.optJSONObject(index);
            String file = t == null ? null : t.optString("file", null);
            return file == null ? "" : readAsset(file);
        } catch (Exception e) {
            return "";
        }
    }

    /** Copies a page (with its effective edits) into a new user page. Returns the new id. */
    public static String copyPage(String sourceId, String name) {
        try {
            JSONObject src = page(sourceId);
            if (src == null) {
                return null;
            }
            String id = addPage(name == null || name.length() == 0
                    ? pageLabel(sourceId) + " (نسخة)" : name);
            if (id == null) {
                return null;
            }
            JSONArray texts = src.optJSONArray("texts");
            if (texts != null) {
                JSONArray out = new JSONArray();
                for (int i = 0; i < texts.length(); i++) {
                    out.put(text(sourceId, i));
                }
                JSONObject added = overlay.optJSONObject("added");
                JSONObject np = added == null ? null : added.optJSONObject(id);
                if (np != null) {
                    np.put("texts", out);
                    String bg = src.optString("bg", "");
                    if (bg.length() > 0) {
                        np.put("bg", bg);
                    }
                    String banner = src.optString("banner", "");
                    if (banner.length() > 0) {
                        np.put("banner", banner);
                    }
                }
            }
            save();
            return id;
        } catch (Exception e) {
            log("copyPage failed: " + e);
            return null;
        }
    }

    // ---------------------------------------------------------------- wird done log

    private static String today() {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
        return f.format(new java.util.Date());
    }

    private static JSONObject wirdLog() {
        try {
            return new JSONObject(prefs.getString("wirdDone", "{}"));
        } catch (Throwable e) {
            return new JSONObject();
        }
    }

    /** Marks today as done for this wird (or clears it when done is false). */
    public static void setWirdDoneToday(String pageId, boolean done) {
        if (pageId == null || pageId.length() == 0) {
            return;
        }
        try {
            JSONObject all = wirdLog();
            JSONArray days = all.optJSONArray(pageId);
            JSONArray next = new JSONArray();
            String t = today();
            for (int i = 0; days != null && i < days.length(); i++) {
                String d = days.optString(i);
                if (d.length() > 0 && !d.equals(t)) {
                    next.put(d);
                }
            }
            if (done) {
                next.put(t);
            }
            all.put(pageId, next);
            prefs.edit().putString("wirdDone", all.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    public static boolean wirdDoneToday(String pageId) {
        JSONArray days = wirdLog().optJSONArray(pageId);
        for (int i = 0; days != null && i < days.length(); i++) {
            if (today().equals(days.optString(i))) {
                return true;
            }
        }
        return false;
    }

    /** Days this wird was marked done, newest first. */
    public static JSONArray wirdDoneDays(String pageId) {
        JSONArray out = new JSONArray();
        JSONArray days = wirdLog().optJSONArray(pageId);
        java.util.List<String> list = new java.util.ArrayList<>();
        for (int i = 0; days != null && i < days.length(); i++) {
            String d = days.optString(i);
            if (d.length() > 0) {
                list.add(d);
            }
        }
        java.util.Collections.sort(list);
        for (int i = list.size() - 1; i >= 0; i--) {
            out.put(list.get(i));
        }
        return out;
    }

    /** How many days in a row this wird was marked done, counting back from today. */
    public static int wirdStreak(String pageId) {
        java.util.Set<String> days = new java.util.HashSet<>();
        JSONArray a = wirdDoneDays(pageId);
        for (int i = 0; i < a.length(); i++) {
            days.add(a.optString(i));
        }
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
        java.util.Calendar c = java.util.Calendar.getInstance();
        int streak = 0;
        for (int i = 0; i < 3650; i++) {
            String d = f.format(c.getTime());
            if (days.contains(d)) {
                streak++;
            } else if (i > 0) {
                break;
            }
            c.add(java.util.Calendar.DAY_OF_MONTH, -1);
        }
        return streak;
    }

    // ---------------------------------------------------------------- blocks

    /** Empties one block of a page (the block stays as a cleared marker, undo restores it). */
    public static boolean deleteBlock(String pageId, int index) {
        if (pageId == null || index < 0 || index >= blockCount(pageId)) {
            return false;
        }
        return setText(pageId, index, "");
    }

    /** Swaps a block with its neighbour: the text moves, the block's own style stays where it is. */
    public static boolean moveBlock(String pageId, int index, int delta) {
        int n = blockCount(pageId);
        int to = index + delta;
        if (pageId == null || index < 0 || index >= n || to < 0 || to >= n) {
            return false;
        }
        String a = text(pageId, index);
        String b = text(pageId, to);
        boolean ok = setText(pageId, index, b);
        ok = setText(pageId, to, a) && ok;
        return ok;
    }

    /** Appends one block of text at the end of a page. */
    public static boolean addBlock(String pageId, String text) {
        if (pageId == null || text == null || text.length() == 0) {
            return false;
        }
        return setText(pageId, blockCount(pageId), text);
    }

    // ---------------------------------------------------------------- page lock

    /** A locked page refuses every text change until the supervisor unlocks it. */
    public static boolean isPageLocked(String pageId) {
        if (pageId == null) {
            return false;
        }
        try {
            JSONArray a = new JSONArray(prefs.getString("lockedPages", "[]"));
            for (int i = 0; i < a.length(); i++) {
                if (pageId.equals(a.optString(i))) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static void setPageLocked(String pageId, boolean locked) {
        if (pageId == null) {
            return;
        }
        try {
            JSONArray a = new JSONArray(prefs.getString("lockedPages", "[]"));
            JSONArray next = new JSONArray();
            for (int i = 0; i < a.length(); i++) {
                if (!pageId.equals(a.optString(i))) {
                    next.put(a.optString(i));
                }
            }
            if (locked) {
                next.put(pageId);
            }
            prefs.edit().putString("lockedPages", next.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    /** True when the new text reached the disk. */
    public static boolean setText(String pageId, int index, String text) {
        if (isPageLocked(pageId)) {
            return false;
        }
        saveUndo();
        Overlay.setText(overlay, pageId, index, text);
        /* 2.03: the before/after record is written from save() itself, for every kind of edit
           (Publish.items), so a text edit is no longer recorded here as well and nothing that
           is not text goes unrecorded. */
        return save();
    }

    /** Dated page history: what was changed, when, and the text it replaced. */
    private static final int HIST_KEEP = 400;

    /** The overlay flattened the way the publish pack reads it, as of the last successful save. */
    private static java.util.TreeMap<String, String> histBase = null;

    /**
     * 2.03 (Fathy 84708361): what exactly changed, for every edit - text, banner, background,
     * block style, row picture or look, menu order, hidden/pinned/deleted rows - not text only.
     * It rides on the same flattening the publish pack already uses (Publish.items), so the app
     * keeps one definition of "an edit", not two.
     */
    private static void noteOverlayDiff(java.util.TreeMap<String, String> after) {
        try {
            if (histBase == null) {
                histBase = after;
                return;
            }
            java.util.TreeMap<String, String> before = histBase;
            histBase = after;
            java.util.TreeSet<String> keys = new java.util.TreeSet<String>();
            keys.addAll(before.keySet());
            keys.addAll(after.keySet());
            JSONArray add = new JSONArray();
            for (String k : keys) {
                String b = before.get(k);
                String a = after.get(k);
                if (b == null ? a == null : b.equals(a)) {
                    continue;
                }
                JSONObject e = new JSONObject();
                e.put("ts", System.currentTimeMillis());
                e.put("key", k);
                e.put("page", pageOfKey(k));
                if (k.startsWith("t|")) {
                    try {
                        e.put("index", Integer.parseInt(k.substring(k.lastIndexOf('|') + 1)));
                    } catch (Throwable ignored) {
                    }
                }
                e.put("before", b == null ? "" : plain(b));
                e.put("after", a == null ? "" : plain(a));
                add.put(e);
                if (add.length() >= 60) {
                    break;
                }
            }
            if (add.length() == 0) {
                return;
            }
            JSONArray hist = new JSONArray(prefs.getString("pageHist", "[]"));
            for (int i = 0; i < add.length(); i++) {
                hist.put(add.getJSONObject(i));
            }
            while (hist.length() > HIST_KEEP) {
                hist.remove(0);
            }
            prefs.edit().putString("pageHist", hist.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    /** The page a pack key belongs to: t|page|index, p|page|field, st|page|index, a|id, ti|id. */
    private static String pageOfKey(String k) {
        try {
            int i = k.indexOf('|');
            if (i < 0) {
                return "";
            }
            String rest = k.substring(i + 1);
            int j = rest.indexOf('|');
            return j < 0 ? rest : rest.substring(0, j);
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** A pack value is canonical JSON; the history shows the words, not the quoting. */
    private static String plain(String canon) {
        try {
            if (canon == null) {
                return "";
            }
            if (canon.startsWith("\"")) {
                return String.valueOf(new org.json.JSONTokener(canon).nextValue());
            }
            return canon;
        } catch (Throwable ignored) {
            return canon;
        }
    }

    /** Recorded edits newest first; pageId null gives the whole book. */
    public static JSONArray pageHistory(String pageId) {
        JSONArray out = new JSONArray();
        try {
            JSONArray a = new JSONArray(prefs.getString("pageHist", "[]"));
            for (int i = a.length() - 1; i >= 0; i--) {
                JSONObject e = a.optJSONObject(i);
                if (e != null && (pageId == null || pageId.equals(e.optString("page")))) {
                    out.put(e);
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** Puts one block back to the text it had before a recorded edit. */
    public static boolean revertPageEdit(JSONObject e) {
        if (e == null) {
            return false;
        }
        String pid = e.optString("page", "");
        int idx = e.optInt("index", -1);
        if (pid.length() == 0 || idx < 0) {
            return false;
        }
        return setText(pid, idx, e.optString("before", ""));
    }

    /**
     * 1.490 (Fathy): a locked page can still go back through its history - the lock is opened for
     * the revert alone and put back at once, so the page is never left unlocked by accident.
     */
    public static boolean revertPageEditUnlocking(JSONObject e) {
        if (e == null) {
            return false;
        }
        String pid = e.optString("page", "");
        if (pid.length() == 0) {
            return false;
        }
        boolean locked = isPageLocked(pid);
        if (locked) {
            setPageLocked(pid, false);
        }
        boolean ok = revertPageEdit(e);
        if (locked) {
            setPageLocked(pid, true);
        }
        return ok;
    }

    /** 1.430 (Fathy): the block's own alignment, 0 right / 1 center / 2 left. */
    public static int align(String pageId, int index) {
        return Overlay.alignAt(overlay, pageId, index);
    }

    public static void setAlign(String pageId, int index, int a) {
        saveUndo();
        Overlay.setAlign(overlay, pageId, index, a);
        save();
    }

    /** 1.489: a row's own picture, picked from the phone, published as ri|<rowId>. */
    public static String rowImage(String rowId) {
        try {
            JSONObject rows = overlay.optJSONObject("rows");
            if (rows == null || rowId == null || rowId.length() == 0) {
                return null;
            }
            String rel = rows.optString(rowId, "");
            return rel.length() == 0 ? null : rel;
        } catch (Throwable e) {
            return null;
        }
    }

    /**
     * 1.489: stores a picked picture for a row, scaled so the long side is at most 1440px.
     * JPEG 88 normally, PNG when the file may carry transparency.
     */
    public static String saveRowImage(String rowId, Uri uri, String ext) {
        return saveRowImage(rowId, uri, ext, "row");
    }

    /** 1.490: the same scaling and storage with a tag in the file name, so a row picture and a row
     *  background never overwrite each other. */
    public static String saveRowImage(String rowId, Uri uri, String ext, String tag) {
        try {
            File dir = new File(overlayDir, "images");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            InputStream in = app.getContentResolver().openInputStream(uri);
            if (in == null) {
                return null;
            }
            android.graphics.BitmapFactory.decodeStream(in, null, bounds);
            in.close();
            int sample = 1;
            while (bounds.outWidth / sample > 2880 || bounds.outHeight / sample > 2880) {
                sample *= 2;
            }
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = sample;
            o.inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888;
            in = app.getContentResolver().openInputStream(uri);
            if (in == null) {
                return null;
            }
            android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeStream(in, null, o);
            in.close();
            if (b == null) {
                return null;
            }
            int longSide = Math.max(b.getWidth(), b.getHeight());
            if (longSide > 1440) {
                float k = 1440f / longSide;
                b = android.graphics.Bitmap.createScaledBitmap(b,
                        Math.max(1, Math.round(b.getWidth() * k)),
                        Math.max(1, Math.round(b.getHeight() * k)), true);
            }
            boolean alpha = "png".equals(ext) || "webp".equals(ext);
            String name = rowId + "_" + tag + "_" + System.currentTimeMillis()
                    + (alpha ? ".png" : ".jpg");
            File dst = new File(dir, name);
            FileOutputStream fos = new FileOutputStream(dst);
            b.compress(alpha ? android.graphics.Bitmap.CompressFormat.PNG
                    : android.graphics.Bitmap.CompressFormat.JPEG, alpha ? 100 : 88, fos);
            fos.close();
            return "overlay/images/" + name;
        } catch (Throwable e) {
            return null;
        }
    }

    public static void setRowImage(String rowId, String rel) {
        if (rowId == null || rowId.length() == 0) {
            return;
        }
        saveUndo();
        try {
            JSONObject rows = overlay.optJSONObject("rows");
            if (rows == null) {
                rows = new JSONObject();
                overlay.put("rows", rows);
            }
            if (rel == null || rel.length() == 0) {
                rows.remove(rowId);
            } else {
                rows.put(rowId, rel);
            }
        } catch (Throwable ignored) {
        }
        save();
    }

    /** 1.490: the row title's own colour (0 = the app's), published as rl|<rowId>. */
    public static int rowLabelColor(String rowId) {
        try {
            JSONObject o = overlay.optJSONObject("rowL");
            if (o == null || rowId == null || rowId.length() == 0) {
                return 0;
            }
            return o.optInt(rowId, 0);
        } catch (Throwable e) {
            return 0;
        }
    }

    public static void setRowLabelColor(String rowId, int color) {
        rowLabelPut("rowL", rowId, color);
    }

    /** 1.490: the row title's own size in dp (0 = the app's ladder), published as rf|<rowId>. */
    public static int rowLabelSize(String rowId) {
        try {
            JSONObject o = overlay.optJSONObject("rowF");
            if (o == null || rowId == null || rowId.length() == 0) {
                return 0;
            }
            int v = o.optInt(rowId, 0);
            return v >= 10 && v <= 48 ? v : 0;
        } catch (Throwable e) {
            return 0;
        }
    }

    public static void setRowLabelSize(String rowId, int dp) {
        rowLabelPut("rowF", rowId, dp >= 10 && dp <= 48 ? dp : 0);
    }

    /** One overlay map entry for a row's title look; 0 clears it. */
    private static void rowLabelPut(String map, String rowId, int v) {
        if (rowId == null || rowId.length() == 0) {
            return;
        }
        saveUndo();
        try {
            JSONObject o = overlay.optJSONObject(map);
            if (o == null) {
                o = new JSONObject();
                overlay.put(map, o);
            }
            if (v == 0) {
                o.remove(rowId);
            } else {
                o.put(rowId, v);
            }
        } catch (Throwable ignored) {
        }
        save();
    }

    /** 1.490: the row picture's own scale in percent (0 = not set, 100 = as drawn), as rs|<rowId>. */
    public static int rowImageSize(String rowId) {
        try {
            JSONObject o = overlay.optJSONObject("rowS");
            if (o == null || rowId == null || rowId.length() == 0) {
                return 0;
            }
            int v = o.optInt(rowId, 0);
            return v >= 40 && v <= 220 ? v : 0;
        } catch (Throwable e) {
            return 0;
        }
    }

    /** 1.490: stores the row picture's scale in the overlay so it publishes with the next pack. */
    public static void setRowImageSize(String rowId, int pct) {
        if (rowId == null || rowId.length() == 0) {
            return;
        }
        saveUndo();
        try {
            JSONObject o = overlay.optJSONObject("rowS");
            if (o == null) {
                o = new JSONObject();
                overlay.put("rowS", o);
            }
            if (pct <= 0) {
                o.remove(rowId);
            } else {
                o.put(rowId, Math.max(40, Math.min(220, pct)));
            }
        } catch (Throwable ignored) {
        }
        save();
    }

    /** 1.490: a row's own background picture (published as rb|<rowId>), separate from ri|<rowId>. */
    public static String rowBack(String rowId) {
        try {
            JSONObject o = overlay.optJSONObject("rowB");
            if (o == null || rowId == null || rowId.length() == 0) {
                return null;
            }
            String rel = o.optString(rowId, "");
            return rel.length() == 0 ? null : rel;
        } catch (Throwable e) {
            return null;
        }
    }

    /** 1.490: stores the row background in the overlay so it publishes with the next pack. */
    public static void setRowBack(String rowId, String rel) {
        if (rowId == null || rowId.length() == 0) {
            return;
        }
        saveUndo();
        try {
            JSONObject o = overlay.optJSONObject("rowB");
            if (o == null) {
                o = new JSONObject();
                overlay.put("rowB", o);
            }
            if (rel == null || rel.length() == 0) {
                o.remove(rowId);
            } else {
                o.put(rowId, rel);
            }
        } catch (Throwable ignored) {
        }
        save();
    }

    /** 1.490: the number a row shows instead of its position (0 = show the position), as rn|<rowId>. */
    public static int rowNumber(String rowId) {
        try {
            JSONObject o = overlay.optJSONObject("rowN");
            if (o == null || rowId == null || rowId.length() == 0) {
                return 0;
            }
            return Math.max(0, o.optInt(rowId, 0));
        } catch (Throwable e) {
            return 0;
        }
    }

    /** 1.490: stores the row's own number in the overlay so it publishes with the next pack. */
    public static void setRowNumber(String rowId, int n) {
        if (rowId == null || rowId.length() == 0) {
            return;
        }
        saveUndo();
        try {
            JSONObject o = overlay.optJSONObject("rowN");
            if (o == null) {
                o = new JSONObject();
                overlay.put("rowN", o);
            }
            if (n <= 0) {
                o.remove(rowId);
            } else {
                o.put(rowId, n);
            }
        } catch (Throwable ignored) {
        }
        save();
    }

    /** 1.490: a side-menu row's own height in dp (0 = default), published as rh|<rowId>. */
    public static int rowHeight(String rowId) {
        try {
            JSONObject h = overlay.optJSONObject("rowH");
            if (h == null || rowId == null || rowId.length() == 0) {
                return 0;
            }
            int v = h.optInt(rowId, 0);
            return v >= 40 && v <= 260 ? v : 0;
        } catch (Throwable e) {
            return 0;
        }
    }

    /** 1.490: stores a row height in the overlay so it publishes with the next pack. 0 clears it. */
    public static void setRowHeight(String rowId, int dp) {
        if (rowId == null || rowId.length() == 0) {
            return;
        }
        saveUndo();
        try {
            JSONObject h = overlay.optJSONObject("rowH");
            if (h == null) {
                h = new JSONObject();
                overlay.put("rowH", h);
            }
            if (dp <= 0) {
                h.remove(rowId);
            } else {
                h.put(rowId, Math.max(40, Math.min(260, dp)));
            }
        } catch (Throwable ignored) {
        }
        save();
    }

    /** 1.489: a block's own look (bold / size / colour), published as st|page|index. */
    public static JSONObject blockStyle(String pageId, int index) {
        try {
            JSONObject all = overlay.optJSONObject("styles");
            JSONObject po = all == null ? null : all.optJSONObject(pageId);
            return po == null ? null : po.optJSONObject(String.valueOf(index));
        } catch (Throwable e) {
            return null;
        }
    }

    /** True when at least one block of this page carries its own size - a deliberate override that
     *  the page-level size buttons leave alone, so the reader is told about it. */
    public static boolean pageHasBlockSizes(String pageId) {
        try {
            JSONObject all = overlay.optJSONObject("styles");
            JSONObject po = all == null ? null : all.optJSONObject(pageId);
            if (po == null) {
                return false;
            }
            java.util.Iterator<String> it = po.keys();
            while (it.hasNext()) {
                JSONObject o = po.optJSONObject(it.next());
                if (o != null && o.optDouble("s", 0) > 0) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** Passing null (or an empty object) puts the block back to the shipped look. */
    public static void setBlockStyle(String pageId, int index, JSONObject st) {
        if (pageId == null || index < 0) {
            return;
        }
        saveUndo();
        try {
            JSONObject all = overlay.optJSONObject("styles");
            if (all == null) {
                all = new JSONObject();
                overlay.put("styles", all);
            }
            JSONObject po = all.optJSONObject(pageId);
            if (po == null) {
                po = new JSONObject();
                all.put(pageId, po);
            }
            if (st == null || st.length() == 0) {
                po.remove(String.valueOf(index));
            } else {
                po.put(String.valueOf(index), st);
            }
        } catch (Throwable ignored) {
        }
        save();
    }

    /** True when any per-page overlay edit exists on this device. */
    public static boolean hasEdits() {
        JSONObject pages = overlay.optJSONObject("pages");
        return pages != null && pages.length() > 0;
    }

    /** Ids of pages that carry an overlay edit (for per-page restore, section 13). */
    public static java.util.List<String> editedPageIds() {
        java.util.List<String> out = new java.util.ArrayList<String>();
        JSONObject pages = overlay.optJSONObject("pages");
        if (pages != null) {
            Iterator<String> it = pages.keys();
            while (it.hasNext()) {
                out.add(it.next());
            }
        }
        java.util.Collections.sort(out);
        return out;
    }

    public static void restorePage(String pageId) {
        saveUndo();
        JSONObject pages = overlay.optJSONObject("pages");
        if (pages != null) {
            pages.remove(pageId);
            if (pages.length() == 0) {
                overlay.remove("pages");
            }
            save();
        }
    }

    /** Copies a picked file into the overlay and points the page at it. */
    public static String importFile(String pageId, String kind, Uri uri, String ext) {
        try {
            String name = pageId + "_" + System.currentTimeMillis() + "." + ext;
            File dir = new File(overlayDir, kind);
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            File dst = new File(dir, name);
            InputStream in = app.getContentResolver().openInputStream(uri);
            if (in == null) {
                return null;
            }
            OutputStream out = new FileOutputStream(dst);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.close();
            in.close();
            String rel = "overlay/" + kind + "/" + name;
            setPageValue(pageId, kind.equals("images") ? "bg" : "audioFile", rel);
            return rel;
        } catch (Exception e) {
            return null;
        }
    }

    /** Copies a picked image into the overlay and appends it to the page's image list. */
    public static String addPageImage(String pageId, Uri uri, String ext) {
        try {
            String name = pageId + "_" + System.currentTimeMillis() + "." + ext;
            File dir = new File(overlayDir, "images");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            File dst = new File(dir, name);
            InputStream in = app.getContentResolver().openInputStream(uri);
            if (in == null) {
                return null;
            }
            OutputStream out = new FileOutputStream(dst);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.close();
            in.close();
            String rel = "overlay/images/" + name;
            JSONObject pg = page(pageId);
            JSONArray imgs = pg == null ? null : pg.optJSONArray("images");
            JSONArray merged = new JSONArray();
            if (imgs != null) {
                for (int i = 0; i < imgs.length(); i++) {
                    merged.put(imgs.optString(i));
                }
            }
            merged.put(rel);
            setPageValue(pageId, "images", merged);
            return rel;
        } catch (Exception e) {
            return null;
        }
    }

    /** Images inserted right after one text block by the in-page editor. */
    public static JSONArray inlineImages(String pageId, int afterBlock) {
        JSONObject o = Overlay.pageOver(overlay, pageId);
        JSONObject map = o == null ? null : o.optJSONObject("inline");
        JSONArray arr = map == null ? null : map.optJSONArray(String.valueOf(afterBlock));
        return arr == null ? new JSONArray() : arr;
    }

    /** Copies a picked image into the overlay and places it after one text block. */
    public static String addInlineImage(String pageId, int afterBlock, Uri uri, String ext) {
        try {
            String name = pageId + "_i" + afterBlock + "_" + System.currentTimeMillis() + "." + ext;
            File dir = new File(overlayDir, "images");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            File dst = new File(dir, name);
            InputStream in = app.getContentResolver().openInputStream(uri);
            if (in == null) {
                return null;
            }
            OutputStream out = new FileOutputStream(dst);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.close();
            in.close();
            String rel = "overlay/images/" + name;
            saveUndo();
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
            JSONObject map = o.optJSONObject("inline");
            if (map == null) {
                map = new JSONObject();
                o.put("inline", map);
            }
            JSONArray arr = map.optJSONArray(String.valueOf(afterBlock));
            JSONArray next = new JSONArray();
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    next.put(arr.optString(i, ""));
                }
            }
            next.put(rel);
            map.put(String.valueOf(afterBlock), next);
            save();
            return rel;
        } catch (Exception e) {
            return null;
        }
    }

    /** Per-image admin edits on a page's own photo list, persisted like text
     *  edits: pageOver.imageEdits = { "0": {"file": rel} | {"deleted": true} }.
     *  Restore-original removes the entry (Fathy, 29362743). */
    public static JSONObject pageImageEdit(String pageId, int index) {
        JSONObject o = Overlay.pageOver(overlay, pageId);
        JSONObject map = o == null ? null : o.optJSONObject("imageEdits");
        return map == null ? null : map.optJSONObject(String.valueOf(index));
    }

    public static void setPageImageEdit(String pageId, int index, String rel, boolean deleted) {
        saveUndo();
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
            JSONObject map = o.optJSONObject("imageEdits");
            if (map == null) {
                map = new JSONObject();
                o.put("imageEdits", map);
            }
            JSONObject entry = new JSONObject();
            if (rel != null && rel.length() > 0) {
                entry.put("file", rel);
            }
            if (deleted) {
                entry.put("deleted", true);
            }
            map.put(String.valueOf(index), entry);
            save();
        } catch (Exception ignored) {
        }
    }

    public static void clearPageImageEdit(String pageId, int index) {
        saveUndo();
        try {
            JSONObject o = Overlay.pageOver(overlay, pageId);
            JSONObject map = o == null ? null : o.optJSONObject("imageEdits");
            if (map == null) {
                return;
            }
            map.remove(String.valueOf(index));
            if (map.length() == 0) {
                o.remove("imageEdits");
            }
            save();
        } catch (Exception ignored) {
        }
    }

    /** Copies a picked image into the overlay without attaching it anywhere. */
    public static String copyOverlayImage(String pageId, String tag, Uri uri, String ext) {
        try {
            String name = pageId + "_" + tag + "_" + System.currentTimeMillis() + "." + ext;
            File dir = new File(overlayDir, "images");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            File dst = new File(dir, name);
            InputStream in = app.getContentResolver().openInputStream(uri);
            if (in == null) {
                return null;
            }
            OutputStream out = new FileOutputStream(dst);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.close();
            in.close();
            return "overlay/images/" + name;
        } catch (Exception e) {
            return null;
        }
    }

    /** Overwrites the bytes of an existing overlay image, keeping its position. */
    public static boolean overwriteOverlayImage(String rel, Uri uri) {
        try {
            File f = overlayFile(rel);
            if (f == null) {
                return false;
            }
            InputStream in = app.getContentResolver().openInputStream(uri);
            if (in == null) {
                return false;
            }
            OutputStream out = new FileOutputStream(f);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.close();
            in.close();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Drops one inline image from every block of a page. */
    public static void removeInlineImage(String pageId, String path) {
        try {
            saveUndo();
            JSONObject pages = overlay.optJSONObject("pages");
            JSONObject o = pages == null ? null : pages.optJSONObject(pageId);
            JSONObject map = o == null ? null : o.optJSONObject("inline");
            if (map == null) {
                return;
            }
            java.util.Iterator<String> it = map.keys();
            while (it.hasNext()) {
                String key = it.next();
                JSONArray arr = map.optJSONArray(key);
                if (arr == null) {
                    continue;
                }
                JSONArray next = new JSONArray();
                for (int i = 0; i < arr.length(); i++) {
                    String v = arr.optString(i, "");
                    if (!path.equals(v)) {
                        next.put(v);
                    }
                }
                if (next.length() == 0) {
                    map.remove(key);
                } else {
                    map.put(key, next);
                }
            }
            if (map.length() == 0) {
                o.remove("inline");
            }
            save();
        } catch (Exception ignored) {
        }
    }

    public static void setPageValue(String pageId, String key, Object value) {
        saveUndo();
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
            o.put(key, value);
            save();
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------- admin tools

    /** One-level undo: snapshot the overlay before each admin mutation. */
    // ------------------------------------------------------- after-edit notice (supervisor)

    /** Overlay text as last written, so the notice only shows when something really changed. */
    private static String noticeBaseline = null;
    /** Last time the notice showed, so a burst of writes shows one and not five. */
    private static long noticeAt = 0L;

    /** One short word to the supervisor that a change landed (Fathy 81926932). */
    public static void editDone(final String what) {
        if (app == null || !adminSessionActive()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - noticeAt < 900L) {
            return;
        }
        noticeAt = now;
        final String msg = (what == null || what.length() == 0)
                ? "اتحفظ التعديل — فيه «تراجع»"
                : "اتحفظ: " + what + " — فيه «تراجع»";
        try {
            new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
                public void run() {
                    try {
                        android.widget.Toast.makeText(app, msg, android.widget.Toast.LENGTH_SHORT).show();
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable ignored) {
        }
    }

    /** Called from save(): the supervisor hears about it only when the overlay really changed. */
    private static void noticeIfChanged() {
        try {
            String now = overlay.toString();
            String was = noticeBaseline;
            noticeBaseline = now;
            if (was != null && !was.equals(now)) {
                editDone(null);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Keeps the last UNDO_DEPTH pre-edit snapshots on disk (u1 = newest). */
    public static void saveUndo() {
        try {
            if (undoDir == null) {
                return;
            }
            if (!undoDir.isDirectory() && !undoDir.mkdirs()) {
                return;
            }
            for (int i = UNDO_DEPTH - 1; i >= 1; i--) {
                File from = new File(undoDir, "u" + i + ".json");
                if (from.isFile()) {
                    File to = new File(undoDir, "u" + (i + 1) + ".json");
                    //noinspection ResultOfMethodCallIgnored
                    to.delete();
                    //noinspection ResultOfMethodCallIgnored
                    from.renameTo(to);
                }
            }
            File tmp = new File(undoDir, "u1.tmp");
            FileOutputStream o = new FileOutputStream(tmp);
            o.write(overlay.toString().getBytes("UTF-8"));
            o.flush();
            o.getFD().sync();
            o.close();
            File f = new File(undoDir, "u1.json");
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(f);
        } catch (Throwable ignored) {
        }
    }

    /** How many undo steps are stored right now. */
    public static int undoDepth() {
        int n = 0;
        if (undoDir != null) {
            for (int i = 1; i <= UNDO_DEPTH; i++) {
                if (new File(undoDir, "u" + i + ".json").isFile()) {
                    n++;
                }
            }
        }
        return n;
    }

    public static boolean canUndo() {
        if (undoDepth() > 0) {
            return true;
        }
        return prefs.getString("undoOverlay", "").length() > 0;
    }

    /** Steps back one edit; each call walks one snapshot further (up to UNDO_DEPTH). */
    public static boolean undo() {
        try {
            if (undoDir != null) {
                for (int i = 1; i <= UNDO_DEPTH; i++) {
                    File f = new File(undoDir, "u" + i + ".json");
                    if (!f.isFile()) {
                        continue;
                    }
                    JSONObject snap = readJsonFile(f);
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                    if (snap.length() == 0) {
                        continue;
                    }
                    overlay = snap;
                    save();
                    theme = mergeTheme();
                    return true;
                }
            }
            String snap = prefs.getString("undoOverlay", "");
            if (snap.length() == 0) {
                return false;
            }
            overlay = new JSONObject(snap);
            prefs.edit().remove("undoOverlay").apply();
            save();
            theme = mergeTheme();
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /** Pages/sections hidden from the lists (still reachable for the admin). */
    /** Per-box drawer look (Fathy: supervisor resizes/recolors the menu boxes). key: n<kind> / e<id>. */
    public static float rowScale(String key) {
        return prefs.getFloat("rowS_" + key, 1f);
    }

    public static int rowColor(String key) {
        return prefs.getInt("rowC_" + key, 0);
    }

    public static void setRowLook(String key, float scale, int color) {
        scale = Math.round(scale * 100f) / 100f;
        if (scale == 1f && color == 0) {
            prefs.edit().remove("rowS_" + key).remove("rowC_" + key).apply();
        } else {
            prefs.edit().putFloat("rowS_" + key, scale).putInt("rowC_" + key, color).apply();
        }
        editDone(null);
    }

    public static boolean isHidden(String id) {
        JSONArray h = overlay.optJSONArray("hidden");
        if (h == null) {
            return false;
        }
        for (int i = 0; i < h.length(); i++) {
            if (id.equals(h.optString(i))) {
                return true;
            }
        }
        return false;
    }

    public static void setHidden(String id, boolean hide) {
        saveUndo();
        setHiddenNoUndo(id, hide);
        save();
    }

    /** The work of setHidden without its own undo snapshot (callers snapshot once themselves). */
    private static void setHiddenNoUndo(String id, boolean hide) {
        try {
            JSONArray h = overlay.optJSONArray("hidden");
            if (h == null) {
                h = new JSONArray();
                overlay.put("hidden", h);
            }
            JSONArray next = new JSONArray();
            for (int i = 0; i < h.length(); i++) {
                if (!id.equals(h.optString(i))) {
                    next.put(h.optString(i));
                }
            }
            if (hide) {
                next.put(id);
            }
            overlay.put("hidden", next);
        } catch (Exception ignored) {
        }
    }

    /** Children with hidden entries removed (admin session sees everything). */
    public static JSONArray visibleChildren(String parentId) {
        JSONArray all = childrenOf(parentId);
        // a row the supervisor deleted is gone for everyone, supervisor mode included;
        // «تراجع عن آخر تعديل» puts it back (its page stays out of the lists meanwhile)
        JSONArray kids = new JSONArray();
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i);
            if (o == null || isRemoved(o.optString("id"))) {
                continue;
            }
            kids.put(o);
        }
        if (adminSessionActive()) {
            return kids;
        }
        if (isRestrictedCopy()) {
            JSONArray kept = new JSONArray();
            for (int i = 0; i < kids.length(); i++) {
                JSONObject o = kids.optJSONObject(i);
                if (o != null && restrictedAllowed(o.optString("id"))) {
                    kept.put(o);
                }
            }
            return kept;
        }
        JSONArray pinned = new JSONArray();
        JSONArray rest = new JSONArray();
        for (int i = 0; i < kids.length(); i++) {
            JSONObject o = kids.optJSONObject(i);
            if (o == null || isHidden(o.optString("id"))
                    || isDeletedPage(o.optString("page", ""))) {
                continue;
            }
            if (isPinned(o.optString("id"))) {
                pinned.put(o);
            } else {
                rest.put(o);
            }
        }
        for (int i = 0; i < rest.length(); i++) {
            pinned.put(rest.opt(i));
        }
        return pinned;
    }

    /** Left drawer list: the visible top-level rows minus «احكام فقهية», which lives only on the home screen. */
    public static JSONArray leftChildren() {
        JSONArray all = visibleChildren(null);
        JSONArray out = new JSONArray();
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i);
            String id = o == null ? "" : o.optString("id");
            // Fathy 59925310: «أدعية اليوم والليلة الموصطفوية» (m56) back in the left drawer;
            // «احكام فقهية» (m83) stays a home-screen button only.
            if (id.equals("m83")) {
                continue;
            }
            out.put(o);
        }
        return out;
    }

    /** True when the admin pinned this entry to the top of its list. */
    public static boolean isPinned(String id) {
        JSONArray a = overlay.optJSONArray("pinned");
        if (a == null || id == null) {
            return false;
        }
        for (int i = 0; i < a.length(); i++) {
            if (id.equals(a.optString(i))) {
                return true;
            }
        }
        return false;
    }

    public static void setPinned(String id, boolean pin) {
        saveUndo();
        try {
            JSONArray a = overlay.optJSONArray("pinned");
            if (a == null) {
                a = new JSONArray();
                overlay.put("pinned", a);
            }
            JSONArray next = new JSONArray();
            for (int i = 0; i < a.length(); i++) {
                if (!id.equals(a.optString(i))) {
                    next.put(a.optString(i));
                }
            }
            if (pin) {
                next.put(id);
            }
            if (next.length() == 0) {
                overlay.remove("pinned");
            } else {
                overlay.put("pinned", next);
            }
            save();
        } catch (Exception ignored) {
        }
    }

    /** True when the admin deleted this page (the shipped bytes are untouched). */
    public static boolean isDeletedPage(String id) {
        JSONArray a = overlay.optJSONArray("deleted");
        if (a == null || id == null) {
            return false;
        }
        for (int i = 0; i < a.length(); i++) {
            if (id.equals(a.optString(i))) {
                return true;
            }
        }
        return false;
    }

    /** True when the supervisor deleted this drawer row (its page goes too; undo restores both). */
    public static boolean isRemoved(String id) {
        JSONArray a = overlay.optJSONArray("removed");
        if (a == null || id == null) {
            return false;
        }
        for (int i = 0; i < a.length(); i++) {
            if (id.equals(a.optString(i))) {
                return true;
            }
        }
        return false;
    }

    private static void setRemovedNoUndo(String id) {
        if (id == null || id.length() == 0 || isRemoved(id)) {
            return;
        }
        try {
            JSONArray a = overlay.optJSONArray("removed");
            if (a == null) {
                a = new JSONArray();
                overlay.put("removed", a);
            }
            a.put(id);
        } catch (Exception ignored) {
        }
    }

    /** Per-page body size set by the admin, or 0 for the reader default. */
    public static float pageFontSize(String pageId) {
        JSONObject o = Overlay.pageOver(overlay, pageId);
        if (o == null) {
            return 0f;
        }
        double v = o.optDouble("fontSize", 0);
        return v >= 14 && v <= 44 ? (float) v : 0f;
    }

    public static void setPageFontSize(String pageId, float v) {
        if (v < 14f || v > 44f) {
            JSONObject pages = overlay.optJSONObject("pages");
            JSONObject o = pages == null ? null : pages.optJSONObject(pageId);
            if (o != null) {
                saveUndo();
                o.remove("fontSize");
                save();
            }
            return;
        }
        setPageValue(pageId, "fontSize", (double) v);
    }

    /** Adds a brand-new top-level section (no shipped entry behind it). */
    public static String addSection(String name) {
        try {
            String id = "sec" + System.currentTimeMillis();
            JSONArray copy = new JSONArray(menu().toString());
            JSONObject node = new JSONObject();
            node.put("id", id);
            node.put("name", name);
            node.put("children", new JSONArray());
            copy.put(node);
            saveUndo();
            setMenu(copy);
            return id;
        } catch (Exception e) {
            return null;
        }
    }

    /** Custom display title for an entry (admin rename). */
    public static String customTitle(String id) {
        JSONObject t = overlay.optJSONObject("titles");
        if (t == null) {
            return null;
        }
        String v = t.optString(id, "");
        return v.length() == 0 ? null : v;
    }

    public static void setCustomTitle(String id, String name) {
        saveUndo();
        try {
            JSONObject t = overlay.optJSONObject("titles");
            if (t == null) {
                t = new JSONObject();
                overlay.put("titles", t);
            }
            /* 1.476 (review): the drawer's item manager renames by the row id (m1) while
               pageTitle() looks the title up by the page id (mokadma), so a rename from the drawer
               never reached the page title. Store it under the page id the row opens as well. */
            String pg = "";
            try {
                JSONObject node = findNode(menu(), id);
                if (node != null) {
                    pg = node.optString("page", "");
                }
            } catch (Throwable ignored) {
            }
            if (name == null || name.length() == 0) {
                t.remove(id);
                if (pg.length() > 0 && !pg.equals(id)) {
                    t.remove(pg);
                }
            } else {
                t.put(id, name);
                if (pg.length() > 0 && !pg.equals(id)) {
                    t.put(pg, name);
                }
            }
            save();
        } catch (Exception ignored) {
        }
    }

    /** True when the page has any overlay edit (text, banner, bg, audio). */
    public static boolean pageEdited(String id) {
        JSONObject p = overlay.optJSONObject("pages");
        return p != null && p.has(id);
    }

    /** Moves an entry up/down among its siblings; persists the whole tree. */
    public static boolean moveEntry(String parentId, String entryId, int delta) {
        try {
            JSONArray copy = new JSONArray(menu().toString());
            JSONArray siblings = copy;
            if (parentId != null) {
                JSONObject node = findNode(copy, parentId);
                if (node == null) {
                    return false;
                }
                siblings = node.optJSONArray("children");
            }
            if (siblings == null) {
                return false;
            }
            for (int i = 0; i < siblings.length(); i++) {
                JSONObject o = siblings.optJSONObject(i);
                if (o != null && entryId.equals(o.optString("id"))) {
                    int j = i + delta;
                    if (j < 0 || j >= siblings.length()) {
                        return false;
                    }
                    saveUndo();
                    siblings.put(i, siblings.getJSONObject(j));
                    siblings.put(j, o);
                    setMenu(copy);
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    /** Moves an entry to a 1-based position among its siblings; persists the tree. */
    public static boolean moveEntryTo(String parentId, String entryId, int pos1) {
        try {
            JSONArray copy = new JSONArray(menu().toString());
            JSONArray siblings = copy;
            if (parentId != null) {
                JSONObject node = findNode(copy, parentId);
                if (node == null) {
                    return false;
                }
                siblings = node.optJSONArray("children");
            }
            if (siblings == null) {
                return false;
            }
            int from = -1;
            for (int i = 0; i < siblings.length(); i++) {
                JSONObject o = siblings.optJSONObject(i);
                if (o != null && entryId.equals(o.optString("id"))) {
                    from = i;
                }
            }
            if (from < 0) {
                return false;
            }
            int to = Math.max(0, Math.min(siblings.length() - 1, pos1 - 1));
            if (to == from) {
                return false;
            }
            java.util.ArrayList<Object> list = new java.util.ArrayList<>();
            for (int i = 0; i < siblings.length(); i++) {
                list.add(siblings.get(i));
            }
            Object mv = list.remove(from);
            list.add(to, mv);
            saveUndo();
            JSONArray out = new JSONArray();
            for (Object o : list) {
                out.put(o);
            }
            if (parentId == null) {
                setMenu(out);
            } else {
                JSONObject node = findNode(copy, parentId);
                node.put("children", out);
                setMenu(copy);
            }
            return true;
        } catch (Exception ignored) {
        }
        return false;
    }

    /** The whole overlay as JSON text (backup export). */
    public static String exportOverlay() {
        try {
            return overlay.toString(2);
        } catch (Exception e) {
            return overlay.toString();
        }
    }

    /** Replaces the overlay from a backup; returns false on invalid data. */
    public static boolean importOverlay(String json) {
        try {
            JSONObject o = new JSONObject(json);
            saveUndo();
            overlay = o;
            save();
            theme = mergeTheme();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Distinct banner/background image paths referenced by shipped pages. */
    public static JSONArray artLibrary() {
        JSONArray out = new JSONArray();
        java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
        JSONObject pages = root.optJSONObject("pages");
        if (pages != null) {
            Iterator<String> it = pages.keys();
            while (it.hasNext()) {
                JSONObject p = pages.optJSONObject(it.next());
                if (p == null) {
                    continue;
                }
                for (String key : new String[]{"banner", "bg"}) {
                    String v = p.optString(key, "");
                    if (v.startsWith("img/") && seen.add(v)) {
                        out.put(v);
                    }
                }
            }
        }
        return out;
    }

    /** Absolute path of an overlay file, or null. */
    public static File overlayFile(String rel) {
        if (rel == null || !rel.startsWith("overlay/")) {
            return null;
        }
        File f = new File(app.getFilesDir(), rel);
        return f.exists() ? f : null;
    }

    public static String addPage(String name) {
        try {
            /* 1.490: the random tail keeps a deep copy (several pages in the same millisecond)
               from reusing one id. Nothing reads the id format, only its uniqueness. */
            String id = "user" + System.currentTimeMillis() + (int) (Math.random() * 900 + 100);
            JSONObject added = overlay.optJSONObject("added");
            if (added == null) {
                added = new JSONObject();
                overlay.put("added", added);
            }
            JSONObject p = new JSONObject();
            p.put("class", "");
            p.put("name", name);
            p.put("bg", Data.themeString("drawerBg", ""));
            p.put("texts", new JSONArray());
            p.put("userPage", true);
            added.put(id, p);
            save();
            return id;
        } catch (Exception e) {
            return null;
        }
    }

    public static void deletePage(String id) {
        saveUndo();
        deletePageInner(id, true);
        save();
    }

    /** Supervisor: deletes one drawer row together with the page(s) it opens, as one undoable step. */
    /** The page a menu row opens, or "" when the row is a section. */
    public static String rowPage(String rowId) {
        JSONObject n = menuNode(rowId);
        return n == null ? "" : n.optString("page", "");
    }

    /**
     * 1.490 (review): refuses when a page in the row's subtree is still opened by a row outside
     * it, so no screen can delete a page from under another row.
     */
    /** 1.493 (Fathy): "حذف نهائي" — a delete does not leave an undo point behind. */
    public static boolean finalDelete() {
        return prefs.getBoolean("finalDelete", false);
    }

    public static void setFinalDelete(boolean v) {
        prefs.edit().putBoolean("finalDelete", v).apply();
    }

    /**
     * A built-in drawer row the supervisor deleted. It lives in the overlay like every other
     * edit, so saveUndo/undo restore it with the rest; the row's own page is app code and is
     * not deleted, only its way in.
     */
    public static boolean nativeHidden(int k) {
        JSONArray a = overlay.optJSONArray("hiddenNatives");
        if (a == null) {
            return false;
        }
        for (int i = 0; i < a.length(); i++) {
            if (a.optInt(i, -1) == k) {
                return true;
            }
        }
        return false;
    }

    public static void setNativeHidden(int k, boolean v) {
        JSONArray a = overlay.optJSONArray("hiddenNatives");
        JSONArray out = new JSONArray();
        if (a != null) {
            for (int i = 0; i < a.length(); i++) {
                int x = a.optInt(i, -1);
                if (x >= 0 && x != k) {
                    out.put(x);
                }
            }
        }
        if (v) {
            out.put(k);
        }
        try {
            overlay.put("hiddenNatives", out);
        } catch (Exception ignored) {
        }
        save();
    }

    public static boolean deleteEntryAndPage(String rowId) {
        java.util.List<String> mine = subtreeIds(rowId);
        if (mine.isEmpty()) {
            return false;
        }
        for (String id : mine) {
            String pg = rowPage(id);
            if (pg.length() > 0 && !referrersToPage(pg, mine).isEmpty()) {
                return false;
            }
        }
        if (!finalDelete()) {
            saveUndo();
        }
        for (String id : mine) {
            JSONObject n = menuNode(id);
            String pg = n == null ? "" : n.optString("page", "");
            if (pg.length() > 0) {
                deletePageInner(pg, false);
            }
        }
        setRemovedNoUndo(rowId);
        save();
        return true;
    }

    /** 1.490: puts a new node right below `afterId` among the same siblings. */
    public static boolean insertNodeAfter(String parentId, String afterId, JSONObject node) {
        try {
            JSONArray copy = new JSONArray(menu().toString());
            JSONArray siblings = copy;
            if (parentId != null && parentId.length() > 0) {
                JSONObject p = findNode(copy, parentId);
                if (p == null) {
                    return false;
                }
                siblings = p.optJSONArray("children");
                if (siblings == null) {
                    siblings = new JSONArray();
                    p.put("children", siblings);
                }
            }
            int at = siblings.length();
            for (int i = 0; i < siblings.length(); i++) {
                JSONObject o = siblings.optJSONObject(i);
                if (o != null && afterId.equals(o.optString("id"))) {
                    at = i + 1;
                }
            }
            java.util.ArrayList<Object> list = new java.util.ArrayList<>();
            for (int i = 0; i < siblings.length(); i++) {
                list.add(siblings.get(i));
            }
            list.add(at, node);
            JSONArray out = new JSONArray();
            for (Object o : list) {
                out.put(o);
            }
            if (parentId == null || parentId.length() == 0) {
                setMenu(out);
            } else {
                JSONObject p = findNode(copy, parentId);
                p.put("children", out);
                setMenu(copy);
            }
            return true;
        } catch (Exception ignored) {
        }
        return false;
    }

    /** 1.490: copies a row, its subtree and every page under it; the copy sits right below. */
    public static String copyRowEntry(String parentId, String rowId) {
        try {
            JSONObject src = menuNode(rowId);
            if (src == null) {
                return null;
            }
            String title = entryTitle(src, 0);
            if (title == null || title.trim().length() == 0) {
                title = "صف";
            }
            saveUndo();
            JSONObject copy = copyNode(src, title + " (نسخة)");
            if (copy == null || !insertNodeAfter(parentId, rowId, copy)) {
                return null;
            }
            save();
            return copy.optString("id");
        } catch (Exception e) {
            log("copyRowEntry failed: " + e);
            return null;
        }
    }

    /** One node of a copy: new id, new page with the same effective content, same row look. */
    private static JSONObject copyNode(JSONObject src, String name) throws Exception {
        String srcId = src.optString("id", "");
        String id = "cp" + System.currentTimeMillis() + (int) (Math.random() * 900 + 100);
        JSONObject out = new JSONObject(src.toString());
        out.put("id", id);
        out.put("name", name);
        String oldPage = src.optString("page", "");
        if (oldPage.length() > 0) {
            String np = copyPage(oldPage, name);
            if (np == null) {
                return null;
            }
            out.put("page", np);
            /* the row's own look travels with the copy; the number does not, because it is the
               row's label, not its content */
            copyRowKey("rows", srcId, id);
            copyRowKey("rowB", srcId, id);
            copyRowKey("rowH", srcId, id);
        }
        JSONArray kids = src.optJSONArray("children");
        if (kids != null && kids.length() > 0) {
            JSONArray nk = new JSONArray();
            for (int i = 0; i < kids.length(); i++) {
                JSONObject k = kids.optJSONObject(i);
                if (k == null) {
                    continue;
                }
                JSONObject kc = copyNode(k, entryTitle(k, 0));
                if (kc != null) {
                    nk.put(kc);
                }
            }
            out.put("children", nk);
        }
        return out;
    }

    /** Copies one overlay row map entry (picture / background / height) from one row id to another. */
    private static void copyRowKey(String map, String fromId, String toId) {
        try {
            JSONObject o = overlay.optJSONObject(map);
            if (o == null || fromId.length() == 0) {
                return;
            }
            Object v = o.opt(fromId);
            if (v == null) {
                return;
            }
            o.put(toId, v);
        } catch (Throwable ignored) {
        }
    }

    /** 1.490: a brand-new empty row right below this one. */
    public static String addRowBelow(String parentId, String rowId) {
        try {
            saveUndo();
            String pid = addPage("صف جديد");
            if (pid == null) {
                return null;
            }
            JSONObject node = new JSONObject();
            node.put("id", "nw" + System.currentTimeMillis());
            node.put("name", "صف جديد");
            node.put("page", pid);
            node.put("children", new JSONArray());
            if (!insertNodeAfter(parentId, rowId, node)) {
                return null;
            }
            save();
            return node.optString("id");
        } catch (Exception e) {
            log("addRowBelow failed: " + e);
            return null;
        }
    }

    /** Ids of a menu row and everything under it; empty when the row is not in the menu. */
    public static java.util.List<String> subtreeIds(String rowId) {
        java.util.List<String> out = new java.util.ArrayList<>();
        JSONObject node = menuNode(rowId);
        if (node != null) {
            collectIds(node, out);
        }
        return out;
    }

    private static void collectIds(JSONObject node, java.util.List<String> out) {
        String id = node.optString("id", "");
        if (id.length() > 0 && !out.contains(id)) {
            out.add(id);
        }
        JSONArray kids = node.optJSONArray("children");
        if (kids == null) {
            return;
        }
        for (int i = 0; i < kids.length(); i++) {
            JSONObject o = kids.optJSONObject(i);
            if (o != null) {
                collectIds(o, out);
            }
        }
    }

    /** Titles of the rows outside `except` that open this page, so a delete can stop and name them. */
    public static java.util.List<String> referrersToPage(String pageId, java.util.List<String> except) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (pageId != null && pageId.length() > 0) {
            collectReferrers(menu(), pageId, except, out);
        }
        return out;
    }

    private static void collectReferrers(JSONArray arr, String pageId, java.util.List<String> except,
            java.util.List<String> out) {
        if (arr == null) {
            return;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String id = o.optString("id", "");
            boolean skip = except != null && except.contains(id);
            if (!skip && pageId.equals(o.optString("page", ""))) {
                String t = entryTitle(o, i);
                if (!out.contains(t)) {
                    out.add(t);
                }
            }
            collectReferrers(o.optJSONArray("children"), pageId, except, out);
        }
    }

    /** How many times a literal string appears in the whole book (all pages, all blocks). */
    public static int countInBook(String find) {
        if (find == null || find.length() == 0) {
            return 0;
        }
        int hits = 0;
        JSONArray ids = pageIds();
        for (int i = 0; i < ids.length(); i++) {
            String pid = ids.optString(i);
            int n = blockCount(pid);
            for (int b = 0; b < n; b++) {
                String t = text(pid, b);
                int from = 0;
                while (true) {
                    int at = t.indexOf(find, from);
                    if (at < 0) {
                        break;
                    }
                    hits++;
                    from = at + find.length();
                }
            }
        }
        return hits;
    }

    /** Replaces a literal string everywhere in the book; returns {blocks changed, replacements}. */
    public static int[] replaceInBook(String find, String repl) {
        if (find == null || find.length() == 0) {
            return new int[]{0, 0};
        }
        saveUndo();
        int blocks = 0;
        int hits = 0;
        JSONArray ids = pageIds();
        for (int i = 0; i < ids.length(); i++) {
            String pid = ids.optString(i);
            int n = blockCount(pid);
            for (int b = 0; b < n; b++) {
                String t = text(pid, b);
                if (t.length() == 0 || t.indexOf(find) < 0) {
                    continue;
                }
                StringBuilder sb = new StringBuilder();
                int from = 0;
                while (true) {
                    int at = t.indexOf(find, from);
                    if (at < 0) {
                        sb.append(t.substring(from));
                        break;
                    }
                    sb.append(t, from, at).append(repl == null ? "" : repl);
                    from = at + find.length();
                    hits++;
                }
                Overlay.setText(overlay, pid, b, sb.toString());
                blocks++;
            }
        }
        if (blocks > 0) {
            save();
        }
        return new int[]{blocks, hits};
    }

    /** Readable characters on a page (every block), for the supervisor's delete dialog. */
    public static int pageCharCount(String pageId) {
        try {
            JSONArray tx = page(pageId).optJSONArray("texts");
            if (tx == null) {
                return 0;
            }
            int n = 0;
            for (int i = 0; i < tx.length(); i++) {
                n += text(pageId, i).length();
            }
            return n;
        } catch (Throwable e) {
            return 0;
        }
    }

    // ---------------------------------------------------------------- merge / copy / audit

    /** Blocks of a page as the reader sees them (overlay merged over the shipped page). */
    public static int blockCount(String pageId) {
        JSONArray tx = page(pageId).optJSONArray("texts");
        return tx == null ? 0 : tx.length();
    }

    private static JSONObject overlayPage(String pageId) throws Exception {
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
        return o;
    }

    /**
     * Supervisor: appends every block of one page to the end of another, then points that page's
     * rows at the target and drops the emptied page. One undo snapshot for the whole step.
     */
    public static boolean mergePages(String fromId, String toId) {
        if (fromId == null || toId == null || fromId.equals(toId)
                || isPageLocked(fromId) || isPageLocked(toId)) {
            return false;
        }
        saveUndo();
        int base = blockCount(toId);
        int n = blockCount(fromId);
        for (int i = 0; i < n; i++) {
            String t = text(fromId, i);
            if (i == 0 && t.length() > 0) {
                t = "\n" + t; // joining two pages needs an explicit break
            }
            Overlay.setText(overlay, toId, base + i, t);
        }
        repointRows(fromId, toId);
        deletePageInner(fromId, false);
        save();
        return true;
    }

    /**
     * Supervisor: copies one page's text onto another - replace the target's blocks or append them -
     * optionally with the banner, background and body size. One undo snapshot for the whole step.
     */
    public static boolean copyPageInto(String fromId, String toId, boolean append, boolean withLook) {
        if (fromId == null || toId == null || fromId.equals(toId)
                || isPageLocked(toId)) {
            return false;
        }
        saveUndo();
        int n = blockCount(fromId);
        if (!append) {
            int old = blockCount(toId);
            for (int i = 0; i < old; i++) {
                Overlay.setText(overlay, toId, i, "");
            }
        }
        int base = append ? blockCount(toId) : 0;
        for (int i = 0; i < n; i++) {
            String t = text(fromId, i);
            if (append && i == 0 && t.length() > 0) {
                t = "\n" + t;
            }
            Overlay.setText(overlay, toId, base + i, t);
        }
        if (withLook) {
            try {
                JSONObject src = page(fromId);
                JSONObject dst = overlayPage(toId);
                for (String f : new String[]{"banner", "bg"}) {
                    if (src.has(f) && !src.isNull(f)) {
                        dst.put(f, src.opt(f));
                    }
                }
                float fs = pageFontSize(fromId);
                if (fs > 0) {
                    dst.put("fontSize", (double) fs);
                }
            } catch (Exception ignored) {
            }
        }
        save();
        return true;
    }

    /** Points every row that opens one page at another (two rows may share the target: that is fine). */
    private static void repointRows(String fromId, String toId) {
        try {
            JSONArray copy = new JSONArray(menu().toString());
            repoint(copy, fromId, toId);
            setMenu(copy);
        } catch (Exception ignored) {
        }
    }

    private static void repoint(JSONArray arr, String fromId, String toId) {
        if (arr == null) {
            return;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            if (fromId.equals(o.optString("page", ""))) {
                try {
                    o.put("page", toId);
                } catch (Exception ignored) {
                }
            }
            repoint(o.optJSONArray("children"), fromId, toId);
        }
    }

    /** Pages no row opens (read-only report). */
    public static JSONArray pagesWithoutRow() {
        JSONArray out = new JSONArray();
        java.util.Set<String> used = new java.util.HashSet<>();
        collectPages(menu(), used);
        JSONArray ids = pageIds();
        for (int i = 0; i < ids.length(); i++) {
            String id = ids.optString(i);
            if (used.contains(id) || isDeletedPage(id)) {
                continue;
            }
            try {
                JSONObject o = new JSONObject();
                o.put("id", id);
                o.put("label", pageLabel(id));
                out.put(o);
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    private static void collectPages(JSONArray arr, java.util.Set<String> out) {
        if (arr == null) {
            return;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String p = o.optString("page", "");
            if (p.length() > 0) {
                out.add(p);
            }
            collectPages(o.optJSONArray("children"), out);
        }
    }

    /** Rows that point at a page which no longer exists (read-only report). */
    /** 1.490: pages the supervisor can have emptied (edited or added) that carry no text at all. */
    public static JSONArray emptyPages() {
        JSONArray out = new JSONArray();
        try {
            JSONArray ids = new JSONArray();
            JSONObject pages = overlay.optJSONObject("pages");
            if (pages != null) {
                java.util.Iterator<String> it = pages.keys();
                while (it.hasNext()) {
                    ids.put(it.next());
                }
            }
            JSONObject added = overlay.optJSONObject("added");
            if (added != null) {
                java.util.Iterator<String> it = added.keys();
                while (it.hasNext()) {
                    ids.put(it.next());
                }
            }
            for (int i = 0; i < ids.length(); i++) {
                String id = ids.optString(i);
                JSONObject pg = page(id);
                JSONArray tx = pg == null ? null : pg.optJSONArray("texts");
                int n = tx == null ? 0 : tx.length();
                boolean has = false;
                for (int k = 0; k < n; k++) {
                    String t = text(id, k);
                    if (t != null && t.trim().length() > 0) {
                        has = true;
                        break;
                    }
                }
                if (!has) {
                    JSONObject o = new JSONObject();
                    o.put("id", id);
                    o.put("label", pageLabel(id));
                    out.put(o);
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** 1.490: overlay pictures the content points at that are not on this phone. */
    public static JSONArray missingImageRefs() {
        JSONArray out = new JSONArray();
        try {
            java.util.LinkedHashMap<String, String> refs = new java.util.LinkedHashMap<>();
            JSONObject rows = overlay.optJSONObject("rows");
            if (rows != null) {
                java.util.Iterator<String> it = rows.keys();
                while (it.hasNext()) {
                    String rid = it.next();
                    refs.put(rows.optString(rid, ""), "صورة الصف «" + rowName(rid) + "»");
                }
            }
            JSONObject rowB = overlay.optJSONObject("rowB");
            if (rowB != null) {
                java.util.Iterator<String> it = rowB.keys();
                while (it.hasNext()) {
                    String rid = it.next();
                    refs.put(rowB.optString(rid, ""), "خلفية الصف «" + rowName(rid) + "»");
                }
            }
            collectPageRefs(overlay.optJSONObject("pages"), refs);
            collectPageRefs(overlay.optJSONObject("added"), refs);
            for (java.util.Map.Entry<String, String> e : refs.entrySet()) {
                String rel = e.getKey();
                if (rel == null || !rel.startsWith("overlay/")) {
                    continue;
                }
                File f = overlayFile(rel);
                if (f == null || !f.exists()) {
                    JSONObject o = new JSONObject();
                    o.put("label", e.getValue());
                    o.put("rel", rel);
                    out.put(o);
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static String rowName(String rid) {
        JSONObject n = menuNode(rid);
        return n == null ? rid : entryTitle(n, 0);
    }

    private static void collectPageRefs(JSONObject pages, java.util.LinkedHashMap<String, String> refs) {
        if (pages == null) {
            return;
        }
        java.util.Iterator<String> it = pages.keys();
        while (it.hasNext()) {
            String pid = it.next();
            JSONObject o = pages.optJSONObject(pid);
            if (o == null) {
                continue;
            }
            String banner = o.optString("banner", "");
            if (banner.length() > 0) {
                refs.put(banner, "بانر صفحة «" + pageLabel(pid) + "»");
            }
            String bg = o.optString("bg", "");
            if (bg.length() > 0) {
                refs.put(bg, "خلفية صفحة «" + pageLabel(pid) + "»");
            }
        }
    }

    /** 2.01 (Fathy 81926932 + 81942485): صفحة نصها أقل من كده بتتحسب ناقصة في التشخيص. */
    public static final int SHORT_PAGE_CHARS = 80;

    /**
     * 2.01 (Fathy 81926932 + 81942485): «محتوى الصفحات» بقى تشخيص فعلي. بيرجّع قايمة مشاكل،
     * كل واحدة {kind, page, label, note, open}، مرتّبة زي ما فتحي طلب:
     * notext (صفحة بلا نص) / norow (صفحة بلا صف في الدرج) / missingpage (صف بيشاور على صفحة
     * مش موجودة) / short (نصها أقل من الحد) / orphantitle (مدخل في titles.json من غير صفحة).
     * open = الصفحة موجودة، يعني السطر ينفع يتفتح.
     */
    public static JSONArray pageDiagnostics() {
        JSONArray out = new JSONArray();
        try {
            JSONArray ids = pageIds();
            java.util.Set<String> have = new java.util.HashSet<>();
            java.util.List<String> noRow = new java.util.ArrayList<>();
            java.util.List<String> shortOnes = new java.util.ArrayList<>();
            java.util.List<String> emptyOnes = new java.util.ArrayList<>();
            for (int i = 0; i < ids.length(); i++) {
                String id = ids.optString(i);
                if (id.length() == 0) {
                    continue;
                }
                have.add(id);
                int chars = pageCharCount(id);
                if (chars == 0) {
                    emptyOnes.add(id);
                } else if (chars < SHORT_PAGE_CHARS || shortVsOriginal(id, chars) > 0) {
                    shortOnes.add(id);
                }
                if (referrersToPage(id, new java.util.ArrayList<String>()).isEmpty()) {
                    noRow.add(id);
                }
            }
            for (String id : emptyOnes) {
                out.put(diag("notext", id, pageTitle(id), "مفيش فيها أي نص", true));
            }
            for (String id : noRow) {
                out.put(diag("norow", id, pageTitle(id), "مفيش صف في الدرج بيفتحها", true));
            }
            JSONArray miss = rowsWithMissingPage();
            for (int i = 0; i < miss.length(); i++) {
                JSONObject o = miss.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                String pg = o.optString("page");
                String lbl = o.optString("label");
                out.put(diag("missingpage", pg, lbl, "الصف «" + lbl + "» بيفتح صفحة مش موجودة: " + pg,
                        false));
            }
            for (String id : shortOnes) {
                int chars = pageCharCount(id);
                int orig = shortVsOriginal(id, chars);
                out.put(diag("short", id, pageTitle(id),
                        orig > 0
                                ? "نصها " + chars + " حرف من " + orig + " (أقل من العُشر)"
                                : "نصها " + chars + " حرف بس",
                        true));
            }
            JSONObject tp = titles().optJSONObject("pages");
            if (tp != null) {
                Iterator<String> it = tp.keys();
                while (it.hasNext()) {
                    String id = it.next();
                    if (!have.contains(id) && !isDeletedPage(id)) {
                        out.put(diag("orphantitle", id, tp.optString(id),
                                "عنوان في titles.json من غير صفحة: " + id, false));
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /**
     * نص الصفحة اتقصّ لأقل من عُشره؟ بيرجّع طول الأصل لما آه (نفس شرط PageActivity اللي
     * بيطلّع شريط «يبدو ناقصًا»)، و0 لما لأ. أقصر من الحد الثابت بيتحسب بره الدالة دي.
     */
    private static int shortVsOriginal(String pageId, int chars) {
        try {
            JSONArray tx = page(pageId).optJSONArray("texts");
            int orig = 0;
            for (int i = 0; tx != null && i < tx.length(); i++) {
                orig += originalText(pageId, i).length();
            }
            if (orig >= 300 && chars < orig / 10) {
                return orig;
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private static JSONObject diag(String kind, String page, String label, String note,
            boolean open) {
        JSONObject o = new JSONObject();
        try {
            o.put("kind", kind);
            o.put("page", page == null ? "" : page);
            o.put("label", label == null || label.length() == 0 ? (page == null ? "" : page) : label);
            o.put("note", note);
            o.put("open", open && pageExists(page));
        } catch (Throwable ignored) {
        }
        return o;
    }

    /** عنوان النوع اللي بيتكتب فوق كل مجموعة في شاشة «محتوى الصفحات». */
    public static String diagKindLabel(String kind) {
        if ("notext".equals(kind)) {
            return "صفحة بلا نص";
        }
        if ("norow".equals(kind)) {
            return "صفحة بلا صف في الدرج";
        }
        if ("missingpage".equals(kind)) {
            return "صف بيشاور على صفحة مش موجودة";
        }
        if ("short".equals(kind)) {
            return "صفحة نصها أقل من حد معين";
        }
        if ("orphantitle".equals(kind)) {
            return "مدخل في titles.json من غير صفحة";
        }
        return kind;
    }

    public static boolean pageExists(String id) {
        if (id == null || id.length() == 0) {
            return false;
        }
        JSONArray ids = pageIds();
        for (int i = 0; i < ids.length(); i++) {
            if (id.equals(ids.optString(i))) {
                return true;
            }
        }
        return false;
    }

    public static JSONArray rowsWithMissingPage() {
        JSONArray out = new JSONArray();
        java.util.Set<String> have = new java.util.HashSet<>();
        JSONArray ids = pageIds();
        for (int i = 0; i < ids.length(); i++) {
            have.add(ids.optString(i));
        }
        missingRows(menu(), have, out);
        return out;
    }

    private static void missingRows(JSONArray arr, java.util.Set<String> have, JSONArray out) {
        if (arr == null) {
            return;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String p = o.optString("page", "");
            if (p.length() > 0 && !have.contains(p)) {
                try {
                    JSONObject e = new JSONObject();
                    e.put("id", o.optString("id"));
                    e.put("page", p);
                    e.put("label", entryTitle(o, i));
                    out.put(e);
                } catch (Exception ignored) {
                }
            }
            missingRows(o.optJSONArray("children"), have, out);
        }
    }

    private static void deletePageInner(String id, boolean hideEntries) {
        JSONObject added = overlay.optJSONObject("added");
        if (added != null) {
            added.remove(id);
            if (added.length() == 0) {
                overlay.remove("added");
            }
        }
        restorePage(id);
        try {
            JSONArray del = overlay.optJSONArray("deleted");
            if (del == null) {
                del = new JSONArray();
                overlay.put("deleted", del);
            }
            del.put(id);
        } catch (Exception ignored) {
        }
        // take its menu entries out of the lists too, so nothing opens an empty page
        if (hideEntries) {
            hideEntriesForPage(null, id);
        }
    }

    private static void hideEntriesForPage(String parentId, String pageId) {
        JSONArray kids = childrenOf(parentId);
        for (int i = 0; i < kids.length(); i++) {
            JSONObject o = kids.optJSONObject(i);
            if (o == null) {
                continue;
            }
            if (pageId.equals(o.optString("page", ""))) {
                setHiddenNoUndo(o.optString("id"), true);
            }
            if (o.optJSONArray("children") != null) {
                hideEntriesForPage(o.optString("id"), pageId);
            }
        }
    }

    // ---------------------------------------------------------------- prefs

    /** Body font size in sp, the value the original page control shows. */
    // ---- app log ----
    private static final java.util.ArrayDeque<String> LOG = new java.util.ArrayDeque<>();
    private static final int LOG_MAX = 300;

    public static void log(String line) {
        try {
            synchronized (LOG) {
                LOG.addFirst(new java.util.Date().toString().substring(11, 19) + "  " + line);
                while (LOG.size() > LOG_MAX) {
                    LOG.removeLast();
                }
            }
            // the file write moved off the UI thread; writes are coalesced (only the latest tail is written)
            if (LOG_PENDING.compareAndSet(false, true)) {
                LOG_WRITER.execute(new Runnable() {
                    @Override
                    public void run() {
                        LOG_PENDING.set(false);
                        try {
                            java.io.FileOutputStream out = new java.io.FileOutputStream(
                                    new java.io.File(app.getFilesDir(), "app-log.txt"), false);
                            out.write(logTail().getBytes("UTF-8"));
                            out.close();
                        } catch (Throwable ignored) {
                        }
                    }
                });
            }
        } catch (Throwable ignored) {
        }
    }

    private static final java.util.concurrent.atomic.AtomicBoolean LOG_PENDING =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    private static final java.util.concurrent.ExecutorService LOG_WRITER =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    public static String logTail() {
        StringBuilder b = new StringBuilder();
        synchronized (LOG) {
            for (String line : LOG) {
                b.append(line).append('\n');
            }
        }
        return b.toString();
    }

    public static void clearLog() {
        synchronized (LOG) {
            LOG.clear();
        }
        try {
            new java.io.File(app.getFilesDir(), "app-log.txt").delete();
        } catch (Throwable ignored) {
        }
    }

    public static String appName() {
        try {
            return themeString("appName", "الأوراد الإخلاصية");
        } catch (Throwable e) {
            return "الأوراد الإخلاصية";
        }
    }

    // ---- crash log ----
    public static void saveCrash(Throwable error) {
        try {
            java.io.StringWriter sw = new java.io.StringWriter();
            java.io.PrintWriter pw = new java.io.PrintWriter(sw);
            error.printStackTrace(pw);
            pw.flush();
            java.io.File f = new java.io.File(app.getFilesDir(), "last-crash.txt");
            java.io.FileOutputStream out = new java.io.FileOutputStream(f);
            out.write(("time: " + new java.util.Date() + "\n").getBytes("UTF-8"));
            out.write(sw.toString().getBytes("UTF-8"));
            out.close();
            log("crash: " + error);
        } catch (Throwable ignored) {
        }
    }

    public static boolean hasCrash() {
        try {
            java.io.File f = new java.io.File(app.getFilesDir(), "last-crash.txt");
            return f.exists() && f.length() > 0;
        } catch (Throwable e) {
            return false;
        }
    }

    public static String readCrash() {
        try {
            java.io.File f = new java.io.File(app.getFilesDir(), "last-crash.txt");
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            byte[] buf = new byte[(int) f.length()];
            int n = in.read(buf);
            in.close();
            return n > 0 ? new String(buf, 0, n, "UTF-8") : "";
        } catch (Throwable e) {
            return "";
        }
    }

    public static void clearCrash() {
        try {
            new java.io.File(app.getFilesDir(), "last-crash.txt").delete();
        } catch (Throwable ignored) {
        }
    }

    // ---- reader settings ----
    public static final String[] TEXT_COLORS = {"أسود", "رمادي داكن", "أزرق داكن", "بني", "أبيض", "ذهبي",
            "أخضر داكن", "كحلي", "بنفسجي داكن", "تركوازي داكن", "عنابي", "برتقالي داكن"};
    private static final String[] TEXT_VALUES = {"#FF000000", "#FF1A1A1A", "#FF0B2545", "#FF5D4037",
            "#FFFFFFFF", "#FFC9A227", "#FF4E8A5C", "#FF4A6FA5", "#FF7E57C2", "#FF26A69A",
            "#FFA0505E", "#FFD97B3F"};
    public static final String[] BG_COLORS = {"الخلفية الأصلية", "أبيض", "ورقي", "ليلي", "كحلي",
            "كريمي دافئ", "رمادي فاتح", "أخضر ليلي داكن", "بني داكن", "أزرق ليلي", "ورق قديم"};
    private static final String[] BG_VALUES = {"", "#FFFFFFFF", "#FFF5EFE0", "#FF101820", "#FF0B2545",
            "#FFEFE3CF", "#FFF0F0F0", "#FF16211B", "#FF241A12", "#FF131C26", "#FFF2E4C4"};

    public static int textColorIndex() {
        return prefs.getInt("textColorIndex", 0);
    }

    public static String textColor() {
        return TEXT_VALUES[Math.max(0, Math.min(TEXT_VALUES.length - 1, textColorIndex()))];
    }

    public static int textColorInt() {
        try {
            return android.graphics.Color.parseColor(textColor());
        } catch (Exception e) {
            return android.graphics.Color.BLACK;
        }
    }

    public static String textColorName() {
        return TEXT_COLORS[Math.max(0, Math.min(TEXT_COLORS.length - 1, textColorIndex()))];
    }

    public static void setTextColor(int index) {
        prefs.edit().putInt("textColorIndex", index).apply();
    }

    public static int bgIndex() {
        return prefs.getInt("bgIndex", 0);
    }

    public static String bgColor() {
        return BG_VALUES[Math.max(0, Math.min(BG_VALUES.length - 1, bgIndex()))];
    }

    public static String bgName() {
        return BG_COLORS[Math.max(0, Math.min(BG_COLORS.length - 1, bgIndex()))];
    }

    /** قيمة لون النص رقم i (لمعاينة الاختيار في قائمة الألوان). */
    static int textValueAt(int i) {
        try {
            return android.graphics.Color.parseColor(
                    TEXT_VALUES[Math.max(0, Math.min(TEXT_VALUES.length - 1, i))]);
        } catch (Throwable e) {
            return 0xFF000000;
        }
    }

    /** قيمة لون الخلفية رقم i؛ «الأصلية» بلا لون محفوظ فيظهر رمادي محايد. */
    static int bgValueAt(int i) {
        String v = BG_VALUES[Math.max(0, Math.min(BG_VALUES.length - 1, i))];
        try {
            return v.length() == 0 ? 0xFF8A8F87 : android.graphics.Color.parseColor(v);
        } catch (Throwable e) {
            return 0xFF8A8F87;
        }
    }

    public static void setBg(int index) {
        prefs.edit().putInt("bgIndex", index).apply();
    }

    public static boolean night() {
        return prefs.getBoolean("night", false);
    }

    public static void setNight(boolean on) {
        prefs.edit().putBoolean("night", on).apply();
    }

    public static float lineSpacing() {
        return prefs.getFloat("lineSpacing", 1.35f);
    }

    public static void setLineSpacing(float v) {
        prefs.edit().putFloat("lineSpacing", v).apply();
    }

    /** 1.428 (Fathy): the Quran reader's slow-scroll step in ms between 1px steps (40/28/16). */
    public static int scrollSpeedMs() {
        int ms = prefs.getInt("scrollSpeedMs", 35);
        // 1.441: the old 40/28/16 ladder never changed the real speed; move a saved value onto
        // the new 60/35/15 ladder so the stored setting and the reader agree.
        if (ms == 60) return 40;
        if (ms == 35) return 23;
        if (ms == 15) return 12;
        if (ms == 28) return 23;
        if (ms == 16) return 12;
        return ms;
    }

    public static void setScrollSpeedMs(int ms) {
        prefs.edit().putInt("scrollSpeedMs", ms <= 0 ? 23 : ms).apply();
    }

    public static boolean keepScreen() {
        return prefs.getBoolean("keepScreen", false);
    }

    public static void setKeepScreen(boolean on) {
        prefs.edit().putBoolean("keepScreen", on).apply();
    }

    // ---- Phase 1 reader prefs (feature-list section 2) ----

    /** Extra spacing between paragraphs, in dp. */
    public static int paragraphSpacing() {
        return prefs.getInt("paraSpacing", 0);
    }

    public static void setParagraphSpacing(int dp) {
        prefs.edit().putInt("paraSpacing", Math.max(0, Math.min(48, dp))).apply();
    }

    /** Golden reading mode: dark background, gold text, one toggle. */
    public static boolean goldenMode() {
        return prefs.getBoolean("goldenMode", false);
    }

    public static void setGoldenMode(boolean on) {
        prefs.edit().putBoolean("goldenMode", on).apply();
    }

    /** Absence reminder (Fathy, 42698221): on by default, count of fires since last open. */
    public static boolean absenceOn() {
        return prefs.getBoolean("absenceOn", true);
    }

    public static void setAbsenceOn(boolean on) {
        prefs.edit().putBoolean("absenceOn", on).apply();
    }

    /** Escalation stage 0..3 (gaps 3/5/7 days then stop); persists across opens. */
    public static int absenceStage() {
        return prefs.getInt("absenceStage", 0);
    }

    public static void setAbsenceStage(int n) {
        prefs.edit().putInt("absenceStage", n).apply();
    }

    /** Absolute time (ms) the pending absence alarm is armed for; 0 = none. */
    public static long absenceAt() {
        return prefs.getLong("absenceAt", 0L);
    }

    public static void setAbsenceAt(long at) {
        prefs.edit().putLong("absenceAt", at).apply();
    }

    /** Admin override for the absence notification text; null falls back to the bundled asset. */
    public static String absenceText() {
        return prefs.getString("absenceText", null);
    }

    public static void setAbsenceText(String t) {
        if (t == null || t.trim().length() == 0) {
            prefs.edit().remove("absenceText").apply();
        } else {
            prefs.edit().putString("absenceText", t).apply();
        }
    }

    public static boolean fullscreenReader() {
        return prefs.getBoolean("fullscreenReader", false);
    }

    public static void setFullscreenReader(boolean on) {
        prefs.edit().putBoolean("fullscreenReader", on).apply();
    }

    /** Auto-advance to the next page when the reader reaches the bottom. */
    public static boolean autoAdvance() {
        return prefs.getBoolean("autoAdvance", false);
    }

    public static void setAutoAdvance(boolean on) {
        prefs.edit().putBoolean("autoAdvance", on).apply();
    }

    /** Split long text blocks at paragraph boundaries when rendering. */
    public static boolean splitLong() {
        return prefs.getBoolean("splitLong", true);
    }

    public static void setSplitLong(boolean on) {
        prefs.edit().putBoolean("splitLong", on).apply();
    }

    /** Simple home mode: the day board replaces the classic photo home. */
    public static boolean simpleHome() {
        return prefs.getBoolean("simpleHome", false);
    }

    public static void setSimpleHome(boolean on) {
        prefs.edit().putBoolean("simpleHome", on).apply();
    }

    /** Page id chosen as the daily-wird card target on the board. */
    public static String dailyWirdPage() {
        return prefs.getString("dailyWirdPage", "");
    }

    public static void setDailyWirdPage(String pageId) {
        prefs.edit().putString("dailyWirdPage", pageId == null ? "" : pageId).apply();
    }

    /** Daily reading goal in pages, for the board's progress bar. */
    public static int dailyGoal() {
        return prefs.getInt("dailyGoal", 5);
    }

    public static void setDailyGoal(int n) {
        prefs.edit().putInt("dailyGoal", Math.max(1, Math.min(50, n))).apply();
    }

    public static float audioSpeed() {
        return prefs.getFloat("audioSpeed", 1f);
    }

    public static void setAudioSpeed(float v) {
        prefs.edit().putFloat("audioSpeed", v).apply();
    }

    public static int audioRepeat() {
        return prefs.getInt("audioRepeat", 0);
    }

    public static void setAudioRepeat(int v) {
        prefs.edit().putInt("audioRepeat", v).apply();
    }

    /** الانتقال التلقائي للمقطع التالي في الصوتيات (42620251). */
    public static boolean audioAutoNext() {
        return prefs.getBoolean("audioAutoNext", true);
    }

    public static void setAudioAutoNext(boolean v) {
        prefs.edit().putBoolean("audioAutoNext", v).apply();
    }

    /** استمرار الصوت بعد مغادرة صفحة الصوتيات (42620251). */
    public static boolean audioKeepOnLeave() {
        return prefs.getBoolean("audioKeepOnLeave", false);
    }

    public static void setAudioKeepOnLeave(boolean v) {
        prefs.edit().putBoolean("audioKeepOnLeave", v).apply();
    }

    /** قصر تنزيل الأصوات على الواي فاي (42620251). */
    public static boolean wifiOnlyAudio() {
        return prefs.getBoolean("wifiOnlyAudio", false);
    }

    public static void setWifiOnlyAudio(boolean v) {
        prefs.edit().putBoolean("wifiOnlyAudio", v).apply();
    }

    /** هل الشبكة الحالية واي فاي؟ (لا شبكة = ليست واي فاي). */
    public static boolean onWifi(android.content.Context c) {
        try {
            android.net.ConnectivityManager cm =
                    (android.net.ConnectivityManager) c.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
            android.net.NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected()
                    && ni.getType() == android.net.ConnectivityManager.TYPE_WIFI;
        } catch (Throwable e) {
            return false;
        }
    }

    // ------------------------------------------- وصف الشبكة (VPN فوق Wi-Fi ليس "مفيش Wi-Fi")

    /** نوع الشبكة الفعّالة: wifi/cell/eth/vpn/other/none، و"-metered" لو مقنطرة. */
    public static String networkLabel(android.content.Context c) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    c.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                return "none";
            }
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                android.net.Network n = cm.getActiveNetwork();
                android.net.NetworkCapabilities caps = n == null ? null : cm.getNetworkCapabilities(n);
                if (caps == null || !caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    return "none";
                }
                StringBuilder t = new StringBuilder();
                transport(t, caps, android.net.NetworkCapabilities.TRANSPORT_WIFI, "wifi");
                transport(t, caps, android.net.NetworkCapabilities.TRANSPORT_CELLULAR, "cell");
                transport(t, caps, android.net.NetworkCapabilities.TRANSPORT_ETHERNET, "eth");
                transport(t, caps, android.net.NetworkCapabilities.TRANSPORT_VPN, "vpn");
                String s = t.length() == 0 ? "other" : t.toString();
                return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                        ? s : s + "-metered";
            }
            android.net.NetworkInfo ni = cm.getActiveNetworkInfo();
            if (ni == null || !ni.isConnected()) {
                return "none";
            }
            return ni.getType() == android.net.ConnectivityManager.TYPE_WIFI ? "wifi" : "cell";
        } catch (Throwable t) {
            return "none";
        }
    }

    private static void transport(StringBuilder b, android.net.NetworkCapabilities caps, int tr, String name) {
        if (caps.hasTransport(tr)) {
            if (b.length() > 0) {
                b.append('+');
            }
            b.append(name);
        }
    }

    /** فيه اتصال بالإنترنت الآن؟ VPN فوق Wi-Fi يُحسب اتصالًا. */
    public static boolean connected(android.content.Context c) {
        return !"none".equals(networkLabel(c));
    }

    /**
     * الشبكة غير مقنطرة: Wi-Fi متصل وصالح، حتى لو VPN فوقه.
     * الـVPN بيخفي نوع الشبكة الفعّالة، فنسأل عن أي شبكة Wi-Fi صالحة بدل نوع الشبكة الفعّالة.
     */
    public static boolean unmeteredNow(android.content.Context c) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    c.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                return false;
            }
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                android.net.Network n = cm.getActiveNetwork();
                android.net.NetworkCapabilities caps = n == null ? null : cm.getNetworkCapabilities(n);
                if (caps != null
                        && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                        && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    return true;
                }
                android.net.Network[] all = cm.getAllNetworks();
                if (all != null) {
                    for (android.net.Network x : all) {
                        android.net.NetworkCapabilities cx = cm.getNetworkCapabilities(x);
                        if (cx != null
                                && cx.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
                                && cx.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                            // بدون شرط VALIDATED: خلف VPN كثيرًا ما يفشل فحص الاتصال للـWi-Fi نفسه فلا يُعلَّم صالحًا
                            return true;
                        }
                    }
                }
                return false;
            }
            android.net.NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected()
                    && ni.getType() == android.net.ConnectivityManager.TYPE_WIFI;
        } catch (Throwable t) {
            return false;
        }
    }

    public static String repeatName() {
        String[] n = {"إيقاف", "تكرار الصفحة", "تكرار المقطع"};
        return n[Math.max(0, Math.min(2, audioRepeat()))];
    }

    public static void resetCounters() {
        app.getSharedPreferences("counters", Context.MODE_PRIVATE).edit().clear().apply();
    }

    public static float fontSize() {
        return prefs.getFloat("fontSize", 22f);
    }

    public static void setFontSize(float v) {
        if (v < 14f) {
            v = 14f;
        }
        if (v > 44f) {
            v = 44f;
        }
        prefs.edit().putFloat("fontSize", v).apply();
    }

    /** Reader text alignment: 0 = right (default), 1 = centered. */
    public static int textAlign() {
        return prefs.getInt("textAlign", 0);
    }

    public static void setTextAlign(int v) {
        prefs.edit().putInt("textAlign", v).apply();
    }

    /** Bundled reader fonts (assets/fonts). Index 0 is the original app font. */
    public static final String[] FONT_FILES = {"yyyy.ttf", "aaa.ttf", "fffff.ttf", "gggg.otf",
            "iii.ttf", "kkk.ttf", "lll.ttf", "mmm.ttf", "pppp.otf", "wwww.otf"};
    public static final String[] FONT_NAMES = {"الخط الأصلي", "خط ٢", "خط ٣", "خط ٤", "خط ٥",
            "خط ٦", "خط ٧", "خط ٨", "خط ٩", "خط ١٠"};

    public static String fontFile() {
        return themeString("font", "yyyy.ttf");
    }

    public static int fontIndex() {
        String f = fontFile();
        for (int i = 0; i < FONT_FILES.length; i++) {
            if (FONT_FILES[i].equals(f)) {
                return i;
            }
        }
        return 0;
    }

    public static String fontName() {
        return FONT_NAMES[fontIndex()];
    }

    public static void setFontIndex(int i) {
        if (i <= 0) {
            clearThemeValue("font");
        } else {
            setThemeValue("font", FONT_FILES[Math.min(i, FONT_FILES.length - 1)]);
        }
    }

    /** Restores every reader/display/sound setting to its shipped default. */
    public static void resetReaderSettings() {
        prefs.edit()
                .remove("textColorIndex").remove("bgIndex").remove("night")
                .remove("lineSpacing").remove("keepScreen").remove("audioSpeed")
                .remove("audioRepeat").remove("fontSize").remove("textScale")
                .remove("textAlign").apply();
        clearThemeValue("font");
    }

    public static float textScale() {
        return prefs.getFloat("textScale", 1.0f);
    }

    public static void setTextScale(float v) {
        prefs.edit().putFloat("textScale", v).apply();
    }

    /** The admin password is a PIN in Pin.java; this text store had no reader and is gone. */

    /** The name every notification addresses him by (Fathy, 40611804). */
    public static String username() {
        return prefs.getString("username", "").trim();
    }

    public static void setUsername(String name) {
        prefs.edit().putString("username", name == null ? "" : name.trim()).apply();
    }

    // Fathy 42851834: saved order of the admin panel buttons ('|'-joined labels).
    public static String fabOrder() {
        return prefs.getString("fabOrderV1", "");
    }

    public static void setFabOrder(String v) {
        prefs.edit().putString("fabOrderV1", v == null ? "" : v).apply();
    }

    /** Starts the timed in-app admin session (editor button shows on every screen). */
    public static void startAdminSession() {
        prefs.edit().putLong("adminUntil",
                System.currentTimeMillis() + adminSessionMinutes() * 60000L).apply();
    }

    public static boolean adminSessionActive() {
        // «شوف التطبيق كمستخدم» hides every supervisor tool for a few minutes without ending the session
        return !userViewActive() && System.currentTimeMillis() < prefs.getLong("adminUntil", 0);
    }

    /** Supervisor preview: the app behaves like a user's until this moment (the session is kept). */
    public static void startUserView(int minutes) {
        prefs.edit().putLong("userViewUntil", System.currentTimeMillis() + minutes * 60000L).apply();
    }

    public static boolean userViewActive() {
        return System.currentTimeMillis() < prefs.getLong("userViewUntil", 0);
    }

    public static void endUserView() {
        prefs.edit().remove("userViewUntil").apply();
    }

    public static void endAdminSession() {
        prefs.edit().putLong("adminUntil", 0).apply();
    }

    public static int adminSessionMinutes() {
        return prefs.getInt("adminMinutes", 60);
    }

    public static void setAdminSessionMinutes(int m) {
        prefs.edit().putInt("adminMinutes", Math.max(5, m)).apply();
    }

    public static Typeface typeface() {
        String name = themeString("font", "yyyy.ttf");
        if (face != null && name.equals(faceName)) {
            return face;
        }
        try {
            File imported = new File(app.getFilesDir(), "fonts/" + name);
            if (imported.exists()) {
                face = Typeface.createFromFile(imported);
            } else {
                face = Typeface.createFromAsset(app.getAssets(), "fonts/" + name);
            }
            faceName = name;
        } catch (Exception e) {
            face = Typeface.DEFAULT;
            faceName = name;
        }
        return face;
    }

    public static List<String> fonts() {
        List<String> out = new ArrayList<>();
        try {
            String[] list = app.getAssets().list("fonts");
            if (list != null) {
                for (String s : list) {
                    out.add(s);
                }
            }
        } catch (Exception ignored) {
        }
        // admin-imported fonts live in files/fonts (feature-list section 11)
        try {
            File dir = new File(app.getFilesDir(), "fonts");
            File[] extra = dir.listFiles();
            if (extra != null) {
                for (File f : extra) {
                    if (f.isFile() && !out.contains(f.getName())) {
                        out.add(f.getName());
                    }
                }
            }
        } catch (Exception ignored) {
        }
        java.util.Collections.sort(out);
        return out;
    }

    /** Copies an admin-picked font file into files/fonts; returns its file name. */
    public static String importFont(android.net.Uri uri, String name) {
        try {
            if (name == null || name.trim().length() == 0) {
                name = "font-" + System.currentTimeMillis() + ".ttf";
            }
            name = name.replaceAll("[^A-Za-z0-9_.-]", "_");
            File dir = new File(app.getFilesDir(), "fonts");
            dir.mkdirs();
            File out = new File(dir, name);
            java.io.InputStream in = app.getContentResolver().openInputStream(uri);
            java.io.FileOutputStream fos = new java.io.FileOutputStream(out);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                fos.write(buf, 0, n);
            }
            fos.close();
            in.close();
            return name;
        } catch (Exception e) {
            log("importFont failed: " + e);
            return "";
        }
    }

    public static boolean deleteImportedFont(String name) {
        try {
            File f = new File(app.getFilesDir(), "fonts/" + name);
            if (f.exists()) {
                if (name.equals(themeString("font", "yyyy.ttf"))) {
                    clearThemeValue("font");
                }
                return f.delete();
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    public static boolean isImportedFont(String name) {
        return new File(app.getFilesDir(), "fonts/" + name).exists();
    }

    // ---------------------------------------------------------------- verify

    public static String sha256(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** Re-hashes every shipped text against manifest.json. Returns "ok" or a mismatch report. */
    public static String verifyOriginals() {
        try {
            JSONObject manifest = new JSONObject(readAsset("manifest.json"));
            String rootWanted = manifest.optString("_root", "");
            List<String> lines = new ArrayList<>();
            int checked = 0;
            int bad = 0;
            StringBuilder report = new StringBuilder();
            Iterator<String> it = manifest.keys();
            List<String> ids = new ArrayList<>();
            while (it.hasNext()) {
                String k = it.next();
                if (!k.startsWith("_")) {
                    ids.add(k);
                }
            }
            java.util.Collections.sort(ids);
            for (String id : ids) {
                JSONArray arr = manifest.optJSONArray(id);
                if (arr == null) {
                    continue;
                }
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject rec = arr.optJSONObject(i);
                    if (rec == null) {
                        continue;
                    }
                    String file = rec.optString("file");
                    String want = rec.optString("sha256");
                    String got = sha256(readAssetBytes(file));
                    checked++;
                    if (!want.equals(got)) {
                        bad++;
                        if (report.length() < 400) {
                            report.append(file).append(" ");
                        }
                    }
                    lines.add(file + "  " + got);
                }
            }
            java.util.Collections.sort(lines);
            StringBuilder blob = new StringBuilder();
            for (String l : lines) {
                blob.append(l).append('\n');
            }
            String rootGot = sha256(blob.toString().getBytes("UTF-8"));
            String res = checked + " files, " + bad + " mismatch";
            if (rootWanted.length() > 0 && !rootWanted.equals(rootGot)) {
                res += ", root differs";
            }
            return bad == 0 ? res : res + " (" + report + ")";
        } catch (Exception e) {
            return "check failed: " + e;
        }
    }

    // ---------------------------------------------------------------- content packs

    /** files/content overrides the shipped assets (official content updates). */
    public static File contentFile(String path) {
        if (path == null || app == null) {
            return null;
        }
        File f = new File(new File(app.getFilesDir(), "content"), path);
        return f.isFile() ? f : null;
    }

    /** assets with the applied content update taking precedence (files/content first). */
    public static java.io.InputStream assetOpen(android.content.Context c, String path) throws java.io.IOException {
        java.io.File f = contentFile(path);
        if (f != null) {
            return new java.io.FileInputStream(f);
        }
        return c.getAssets().open(path);
    }

    public static boolean hasContent() {
        File dir = new File(app.getFilesDir(), "content");
        return dir.isDirectory() && dir.list() != null && dir.list().length > 0;
    }

    public static int appliedContentVersion() {
        return prefs.getInt("contentVersion", 0);
    }

    public static void setAppliedContentVersion(int v) {
        prefs.edit().putInt("contentVersion", v).apply();
    }

    public static int contentBase() {
        return prefs.getInt("contentBase", -1);
    }

    public static void setContentBase(int v) {
        prefs.edit().putInt("contentBase", v).apply();
    }

    public static void clearContent() {
        deleteRec(new File(app.getFilesDir(), "content"));
        setAppliedContentVersion(0);
    }

    private static void deleteRec(File f) {
        if (f == null || !f.exists()) {
            return;
        }
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                deleteRec(k);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    private static byte[] zipEntry(java.util.zip.ZipFile zf, java.util.zip.ZipEntry e) throws Exception {
        if (e == null) {
            return null;
        }
        InputStream in = zf.getInputStream(e);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        in.close();
        return out.toByteArray();
    }

    /** Delta pack (pack.json + only the changed files): every listed file is checked
     *  against its sha256 and the root, then the files replace the installed content.
     *  Failures name the file class (texts / images / audio / data). */
    private static String applyDeltaPack(java.util.zip.ZipFile zf, JSONObject pack) throws Exception {
        JSONArray files = pack.optJSONArray("files");
        if (files == null || files.length() == 0) {
            return "empty pack";
        }
        int badText = 0, badImg = 0, badAudio = 0, badData = 0, missing = 0;
        StringBuilder blob = new StringBuilder();
        for (int i = 0; i < files.length(); i++) {
            JSONObject rec = files.optJSONObject(i);
            if (rec == null) {
                continue;
            }
            String path = rec.optString("path");
            String want = rec.optString("sha256");
            blob.append(path).append("  ").append(want).append('\n');
            byte[] data = zipEntry(zf, zf.getEntry(path));
            if (data == null) {
                missing++;
                continue;
            }
            if (!want.equals(sha256(data))) {
                if (path.startsWith("text/")) {
                    badText++;
                } else if (path.startsWith("img/")) {
                    badImg++;
                } else if (path.startsWith("audio/")) {
                    badAudio++;
                } else {
                    badData++;
                }
            }
        }
        int bad = badText + badImg + badAudio + badData;
        if (missing > 0 || bad > 0) {
            return "checksum mismatch: texts " + badText + ", images " + badImg + ", audio " + badAudio
                    + ", data " + badData + ", missing " + missing;
        }
        String wantRoot = pack.optString("root", "");
        if (wantRoot.length() > 0 && !wantRoot.equals(sha256(blob.toString().getBytes("UTF-8")))) {
            return "pack root mismatch";
        }
        File newDir = new File(app.getFilesDir(), "content.new");
        deleteRec(newDir);
        //noinspection ResultOfMethodCallIgnored
        newDir.mkdirs();
        for (int i = 0; i < files.length(); i++) {
            String path = files.optJSONObject(i).optString("path");
            byte[] data = zipEntry(zf, zf.getEntry(path));
            File out = new File(newDir, path);
            File parent = out.getParentFile();
            if (parent != null) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            FileOutputStream fos = new FileOutputStream(out);
            fos.write(data);
            fos.close();
        }
        File cur = new File(app.getFilesDir(), "content");
        deleteRec(cur);
        return newDir.renameTo(cur) ? null : "could not install pack";
    }

    /**
     * Verifies a content pack against its own manifest (per-file sha256 + root) and,
     * only if everything matches, swaps it in. Returns null on success, else the reason.
     */
    public static String applyContentPack(File pack) {
        safetyBackup();
        java.util.zip.ZipFile zf = null;
        try {
            zf = new java.util.zip.ZipFile(pack);
            byte[] pbytes = zf.getEntry("pack.json") == null ? null : zipEntry(zf, zf.getEntry("pack.json"));
            if (pbytes != null) {
                return applyDeltaPack(zf, new JSONObject(new String(pbytes, "UTF-8")));
            }
            byte[] mbytes = zipEntry(zf, zf.getEntry("manifest.json"));
            if (mbytes == null) {
                return "no manifest in pack";
            }
            JSONObject manifest = new JSONObject(new String(mbytes, "UTF-8"));
            String wantRoot = manifest.optString("_root", "");
            List<String> lines = new ArrayList<>();
            int bad = 0;
            int checked = 0;
            Iterator<String> it = manifest.keys();
            List<String> ids = new ArrayList<>();
            while (it.hasNext()) {
                String k = it.next();
                if (!k.startsWith("_")) {
                    ids.add(k);
                }
            }
            java.util.Collections.sort(ids);
            for (String id : ids) {
                JSONArray arr = manifest.optJSONArray(id);
                if (arr == null) {
                    continue;
                }
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject rec = arr.optJSONObject(i);
                    if (rec == null) {
                        continue;
                    }
                    String file = rec.optString("file");
                    String want = rec.optString("sha256");
                    byte[] data = zipEntry(zf, zf.getEntry(file));
                    checked++;
                    if (data == null) {
                        bad++;
                        continue;
                    }
                    String got = sha256(data);
                    if (!want.equals(got)) {
                        bad++;
                    }
                    lines.add(file + "  " + got);
                }
            }
            java.util.Collections.sort(lines);
            StringBuilder blob = new StringBuilder();
            for (String l : lines) {
                blob.append(l).append('\n');
            }
            String rootGot = sha256(blob.toString().getBytes("UTF-8"));
            if (checked == 0) {
                return "empty pack";
            }
            if (bad > 0) {
                return "checksum mismatch on " + bad + " file(s) (full manifest pack)";
            }
            if (wantRoot.length() > 0 && !wantRoot.equals(rootGot)) {
                return "manifest root mismatch";
            }

            File newDir = new File(app.getFilesDir(), "content.new");
            deleteRec(newDir);
            //noinspection ResultOfMethodCallIgnored
            newDir.mkdirs();
            java.util.Enumeration<? extends java.util.zip.ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                java.util.zip.ZipEntry e = en.nextElement();
                if (e.isDirectory()) {
                    continue;
                }
                byte[] data = zipEntry(zf, e);
                File out = new File(newDir, e.getName());
                File parent = out.getParentFile();
                if (parent != null) {
                    //noinspection ResultOfMethodCallIgnored
                    parent.mkdirs();
                }
                FileOutputStream fos = new FileOutputStream(out);
                fos.write(data);
                fos.close();
            }
            File cur = new File(app.getFilesDir(), "content");
            deleteRec(cur);
            if (!newDir.renameTo(cur)) {
                return "could not install pack";
            }
            return null;
        } catch (Exception e) {
            return e.getClass().getSimpleName() + ": " + e.getMessage();
        } finally {
            try {
                if (zf != null) {
                    zf.close();
                }
            } catch (Exception ignored) {
            }
        }
    }
}
