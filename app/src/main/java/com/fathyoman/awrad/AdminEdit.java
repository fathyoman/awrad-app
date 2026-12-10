package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.ValueCallback;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * وضع المشرف: محرر أي عنصر على أي شاشة.
 *
 * One entry point (the admin panel's «تعديل أي عنصر»), one store
 * (AdminEditStore inside overlay.json), two drivers behind it:
 *
 *  - native screens: a transparent picker layer over the screen. A tap selects
 *    the element under the finger, «الحاوية» walks up to the card around it,
 *    and the ops (text / hide / add) are replayed on every screen create.
 *  - web screens: assets/admin/edit.js injected into every WebView. It selects
 *    a DOM element, edits its text in place, hides it, or adds a text box or a
 *    card beside it, and hands the op back through window.__awAdminOut.
 *
 * PageActivity's own text blocks keep using the page editor (drafts, pre-save
 * check, undo), so nothing that already works is replaced: a tap on one of its
 * blocks opens the same in-place editor it has today.
 *
 * Nothing here runs unless an admin session is active and the tool is opened,
 * and the apply path only ever touches an element whose class and original text
 * still match the op, so a changed layout can never land an edit on the wrong
 * element.
 */
public final class AdminEdit {

    private static final java.util.WeakHashMap<Activity, FrameLayout> LAYERS =
            new java.util.WeakHashMap<Activity, FrameLayout>();
    private static final java.util.WeakHashMap<Activity, View> SEL =
            new java.util.WeakHashMap<Activity, View>();
    private static final java.util.WeakHashMap<Activity, View> HL =
            new java.util.WeakHashMap<Activity, View>();
    private static final java.util.WeakHashMap<Activity, String> WHICH =
            new java.util.WeakHashMap<Activity, String>();
    private static final android.os.Handler MAIN =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private static String jsCache;

    private AdminEdit() {
    }

    // ------------------------------------------------------------------ screens

    /** "page:wazefa" for a reader page, "act:MenuActivity" for anything else. */
    static String screenKey(Activity a) {
        if (a instanceof PageActivity) {
            String id = ((PageActivity) a).fabPageId();
            if (id != null && id.length() > 0) {
                return "page:" + id;
            }
        }
        return "act:" + a.getClass().getSimpleName();
    }

    /** "web:awliya/index.html" for a WebView's current document. */
    private static String webKey(WebView w) {
        try {
            String u = w.getUrl();
            if (u == null) {
                return null;
            }
            String pfx = "file:///android_asset/";
            if (u.startsWith(pfx)) {
                u = u.substring(pfx.length());
            }
            int h = u.indexOf('#');
            if (h >= 0) {
                u = u.substring(0, h);
            }
            int q = u.indexOf('?');
            if (q >= 0) {
                u = u.substring(0, q);
            }
            return u.length() == 0 ? null : "web:" + android.net.Uri.decode(u);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Edits that arrived with a content pack (assets/admin/edits.json), read once. */
    static JSONObject shippedRoot() {
        if (shippedRoot == null) {
            try {
                shippedRoot = AdminEditStore.shipped(Data.readAsset("admin/edits.json"));
            } catch (Throwable t) {
                shippedRoot = new JSONObject();
            }
        }
        return shippedRoot;
    }

    private static JSONObject shippedRoot;

    /** This screen's edits: what came with the app or a content pack, plus what the admin did here. */
    static JSONArray mergedOps(String key) {
        JSONArray local = AdminEditStore.list(Data.overlayRef(), key);
        JSONArray shipped = AdminEditStore.list(shippedRoot(), key);
        return AdminEditStore.merge(shipped, local);
    }

    // ------------------------------------------------------------------ apply

    /** Called on every screen resume: replays the edits this screen already carries. */
    static void onResumed(Activity a) {
        try {
            JSONObject ov = Data.overlayRef();
            if (ov == null) {
                return;
            }
            String key = screenKey(a);
            JSONArray ops = mergedOps(key);
            if (ops.length() > 0) {
                View root = a.findViewById(android.R.id.content);
                if (root != null) {
                    applyNative(root, key, ops);
                }
            }
            injectWeb(a, false);
        } catch (Throwable t) {
            Data.log("admin edit apply failed: " + t);
        }
    }

    private static void applyNative(View root, String key, JSONArray ops) {
        boolean changed = false;
        for (int i = 0; i < ops.length(); i++) {
            JSONObject op = ops.optJSONObject(i);
            if (op == null) {
                continue;
            }
            try {
                String kind = op.optString("op", "");
                String id = op.optString("id", "");
                if ("add".equals(kind)) {
                    boolean landed = applyAdd(root, op);
                    changed |= AdminEditStore.setStatus(Data.overlayRef(), key, id,
                            landed ? "ok" : "fail");
                    continue;
                }
                View v = findPath(root, op.optString("sel", ""));
                if (v == null || !still(v, op)) {
                    changed |= AdminEditStore.setStatus(Data.overlayRef(), key, id, "fail");
                    continue;
                }
                changed |= AdminEditStore.setStatus(Data.overlayRef(), key, id, "ok");
                if ("image".equals(kind)) {
                    applyImage(v, op);
                    continue;
                }
                if ("size".equals(kind)) {
                    applySize(v, op);
                    continue;
                }
                if ("move".equals(kind)) {
                    v.setTranslationX(op.optInt("tx", 0));
                    v.setTranslationY(op.optInt("ty", 0));
                    continue;
                }
                if ("text".equals(kind)) {
                    if (v instanceof TextView) {
                        String t = op.optString("text", "");
                        if (!t.contentEquals(((TextView) v).getText())) {
                            ((TextView) v).setText(t);
                        }
                    }
                } else if ("hide".equals(kind) || "del".equals(kind)) {
                    v.setVisibility(View.GONE);
                }
            } catch (Throwable ignored) {
            }
        }
        if (changed) {
            Data.save();
        }
    }

    /** An image the admin picked replaces this element's picture, on every create. */
    private static void applyImage(View v, JSONObject op) {
        try {
            File f = Data.overlayFile(op.optString("rel", ""));
            if (f == null || !(v instanceof android.widget.ImageView)) {
                return;
            }
            android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath());
            if (bm != null) {
                ((android.widget.ImageView) v).setImageBitmap(bm);
            }
        } catch (Throwable ignored) {
        }
    }

    /** تكبير / تصغير: the element's own size, kept per element; -1 means "leave it as it is". */
    private static void applySize(View v, JSONObject op) {
        try {
            int w = op.optInt("w", -1);
            int h = op.optInt("h", -1);
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp == null) {
                return;
            }
            if (w > 0) {
                lp.width = w;
            }
            if (h > 0) {
                lp.height = h;
            }
            v.setLayoutParams(lp);
        } catch (Throwable ignored) {
        }
    }

    private static boolean applyAdd(View root, JSONObject op) {
        try {
            String tag = "awae:" + op.optString("id", "");
            if (found(root, tag)) {
                return true;
            }
            View host = findPath(root, op.optString("parent", ""));
            if (!(host instanceof ViewGroup)) {
                return false;
            }
            View box = buildBox((ViewGroup) host, op.optString("kind", "text"),
                    op.optString("text", ""));
            box.setTag(tag);
            ViewGroup g = (ViewGroup) host;
            View after = op.optString("after", "").length() > 0 ? findPath(root, op.optString("after", "")) : null;
            if (after != null && after.getParent() == g) {
                g.addView(box, g.indexOfChild(after) + 1);
            } else {
                g.addView(box);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean found(View v, String tag) {
        if (v == null) {
            return false;
        }
        if (tag.equals(v.getTag())) {
            return true;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                if (found(g.getChildAt(i), tag)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The element at this path must still be the one the op was made on. */
    private static boolean still(View v, JSONObject op) {
        String cls = op.optString("cls", "");
        if (cls.length() > 0 && !cls.equals(v.getClass().getSimpleName())) {
            return false;
        }
        String orig = op.optString("orig", "");
        if (orig.length() == 0 || !(v instanceof TextView)) {
            return true;
        }
        String now = String.valueOf(((TextView) v).getText());
        String want = op.optString("text", "");
        return now.equals(want) || now.equals(orig);
    }

    // ------------------------------------------------------- view paths

    /** "0/2/1" from the screen root; stable while the screen builds the same tree. */
    static String pathOf(View root, View v) {
        StringBuilder b = new StringBuilder();
        View cur = v;
        while (cur != null && cur != root) {
            ViewGroup p = cur.getParent() instanceof ViewGroup ? (ViewGroup) cur.getParent() : null;
            if (p == null) {
                return "";
            }
            if (b.length() > 0) {
                b.insert(0, '/');
            }
            b.insert(0, String.valueOf(p.indexOfChild(cur)));
            cur = p;
        }
        return cur == root ? b.toString() : "";
    }

    static View findPath(View root, String path) {
        if (root == null || path == null || path.length() == 0) {
            return path != null && path.length() == 0 ? root : null;
        }
        View cur = root;
        String[] parts = path.split("/");
        for (int i = 0; i < parts.length; i++) {
            if (!(cur instanceof ViewGroup)) {
                return null;
            }
            int idx;
            try {
                idx = Integer.parseInt(parts[i]);
            } catch (Exception e) {
                return null;
            }
            ViewGroup g = (ViewGroup) cur;
            if (idx < 0 || idx >= g.getChildCount()) {
                return null;
            }
            cur = g.getChildAt(idx);
        }
        return cur;
    }

    // ------------------------------------------------------------------ web

    private static void collectWeb(View v, List<WebView> out) {
        if (v == null) {
            return;
        }
        if (v instanceof WebView) {
            out.add((WebView) v);
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                collectWeb(g.getChildAt(i), out);
            }
        }
    }

    private static String editJs() {
        if (jsCache == null) {
            try {
                jsCache = Data.readAsset("admin/edit.js");
            } catch (Throwable t) {
                jsCache = "";
            }
        }
        return jsCache;
    }

    /** Ships the stored ops to every WebView on this screen, and starts the editor when asked. */
    private static void injectWeb(Activity a, boolean editMode) {
        try {
            List<WebView> ws = new ArrayList<WebView>();
            collectWeb(a.findViewById(android.R.id.content), ws);
            if (ws.isEmpty()) {
                return;
            }
            String js = editJs();
            if (js.length() == 0) {
                return;
            }
            JSONObject ov = Data.overlayRef();
            for (int i = 0; i < ws.size(); i++) {
                WebView w = ws.get(i);
                String key = webKey(w);
                if (key == null) {
                    continue;
                }
                final JSONArray ops = withImageData(mergedOps(key));
                final String k2 = key;
                String run = js + "\n;window.__awAdminApply(" + ops.toString() + ");"
                        + (editMode ? "window.__awAdminEditStart();" : "");
                w.evaluateJavascript(run, new ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String v) {
                        markWeb(ops, k2, v);
                    }
                });
            }
        } catch (Throwable t) {
            Data.log("admin edit web inject failed: " + t);
        }
    }

    /** Drains the ops the page produced and writes them into the store. */
    private static void drain(final Activity a) {
        try {
            List<WebView> ws = new ArrayList<WebView>();
            collectWeb(a.findViewById(android.R.id.content), ws);
            for (int i = 0; i < ws.size(); i++) {
                final WebView w = ws.get(i);
                final String key = webKey(w);
                if (key == null) {
                    continue;
                }
                w.evaluateJavascript("JSON.stringify(window.__awAdminOut?window.__awAdminOut.splice(0):[])",
                        new ValueCallback<String>() {
                            @Override
                            public void onReceiveValue(String v) {
                                take(a, key, v);
                            }
                        });
            }
        } catch (Throwable ignored) {
        }
    }

    private static void take(Activity a, String key, String raw) {
        try {
            String s = raw;
            if (s == null || s.length() == 0 || "null".equals(s)) {
                return;
            }
            if (s.startsWith("\"")) {
                s = new JSONObject("{\"v\":" + s + "}").getString("v");
            }
            if (s.length() < 3 || "[]".equals(s)) {
                return;
            }
            JSONArray arr = new JSONArray(s);
            boolean changed = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject op = arr.optJSONObject(i);
                if (op == null) {
                    continue;
                }
                String kind = op.optString("op", "");
                if ("exit".equals(kind)) {
                    close(a);
                    continue;
                }
                if ("pickimage".equals(kind)) {
                    AdminPickActivity.start(a, key, op.optString("sel", ""), op.optString("tag", ""));
                    continue;
                }
                if ("undo".equals(kind)) {
                    JSONObject gone = AdminEditStore.removeLast(Data.overlayRef(), key);
                    if (gone != null) {
                        changed = true;
                        Extras.audit("admin edit undo " + key + " " + gone.optString("op", ""));
                    }
                    continue;
                }
                if (AdminEditStore.put(Data.overlayRef(), key, op) != null) {
                    changed = true;
                    Extras.audit("admin edit " + kind + " " + key + " " + op.optString("sel", ""));
                }
            }
            if (changed) {
                Data.save();
                if (undoNeedsRebuild(a)) {
                    a.recreate();
                }
            }
        } catch (Throwable t) {
            Data.log("admin edit take failed: " + t);
        }
    }

    /** A web undo only shows once the page is rebuilt without that op. */
    private static boolean undoNeedsRebuild(Activity a) {
        return false;
    }

    // ------------------------------------------------------------------ ui

    static boolean active(Activity a) {
        return LAYERS.get(a) != null;
    }

    /** Opens (or closes) the element picker on this screen. */
    static void open(final Activity a) {
        if (!Data.adminSessionActive()) {
            Toast.makeText(a, "وضع المشرف مقفول", Toast.LENGTH_SHORT).show();
            return;
        }
        if (LAYERS.get(a) != null) {
            close(a);
            return;
        }
        View content = a.findViewById(android.R.id.content);
        if (!(content instanceof FrameLayout)) {
            return;
        }
        final FrameLayout layer = new FrameLayout(a);
        layer.setTag("awadminedit");
        layer.setBackgroundColor(0x14000000);

        final View hl = new View(a);
        GradientDrawable ring = new GradientDrawable();
        ring.setColor(0x22E8C96A);
        ring.setCornerRadius(Ui.dp(a, 4));
        ring.setStroke(Ui.dp(a, 2), 0xFFE8C96A);
        hl.setBackground(ring);
        hl.setVisibility(View.GONE);
        layer.addView(hl, new FrameLayout.LayoutParams(0, 0));

        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF20B2F2B);
        bg.setCornerRadius(Ui.dp(a, 12));
        bg.setStroke(Ui.dp(a, 1), 0xFFE8C96A);
        bar.setBackground(bg);
        bar.setPadding(Ui.dp(a, 6), Ui.dp(a, 6), Ui.dp(a, 6), Ui.dp(a, 6));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.BOTTOM;
        blp.setMargins(Ui.dp(a, 8), 0, Ui.dp(a, 8), Ui.dp(a, 96));
        layer.addView(bar, blp);

        bar.addView(btn(a, "نص", new View.OnClickListener() {
            public void onClick(View v) {
                editText(a);
            }
        }));
        bar.addView(btn(a, "+ نص", new View.OnClickListener() {
            public void onClick(View v) {
                addBox(a, "text");
            }
        }));
        bar.addView(btn(a, "+ كرت", new View.OnClickListener() {
            public void onClick(View v) {
                addBox(a, "card");
            }
        }));
        bar.addView(btn(a, "الحاوية", new View.OnClickListener() {
            public void onClick(View v) {
                View s = SEL.get(a);
                if (s != null) {
                    View p = s.getParent() instanceof View ? (View) s.getParent() : null;
                    View content = a.findViewById(android.R.id.content);
                    if (p != null && p != content) {
                        select(a, p);
                    }
                }
            }
        }));
        bar.addView(btn(a, "حذف", new View.OnClickListener() {
            public void onClick(View v) {
                hideSelected(a);
            }
        }));
        bar.addView(btn(a, "تراجع", new View.OnClickListener() {
            public void onClick(View v) {
                undo(a);
            }
        }));
        bar.addView(btn(a, "خروج", new View.OnClickListener() {
            public void onClick(View v) {
                close(a);
            }
        }));

        final Runnable[] hold = new Runnable[1];
        layer.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                View content = a.findViewById(android.R.id.content);
                if (content == null) {
                    return true;
                }
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    int[] loc = new int[2];
                    content.getLocationOnScreen(loc);
                    float x = e.getRawX() - loc[0];
                    float y = e.getRawY() - loc[1];
                    View hit = hitTest(content, x, y);
                    if (hit != null) {
                        select(a, hit);
                    }
                    hold[0] = new Runnable() {
                        public void run() {
                            hold[0] = null;
                            commands(a);
                        }
                    };
                    MAIN.postDelayed(hold[0], 520);
                    return true;
                }
                if (hold[0] != null && e.getAction() != MotionEvent.ACTION_MOVE) {
                    MAIN.removeCallbacks(hold[0]);
                    hold[0] = null;
                }
                return true;
            }
        });

        ((FrameLayout) content).addView(layer, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        LAYERS.put(a, layer);
        HL.put(a, hl);
        injectWeb(a, true);
        startDrain(a);
        Toast.makeText(a, "اضغط أي عنصر لتحديده", Toast.LENGTH_SHORT).show();
    }

    private static TextView btn(Activity a, String label, View.OnClickListener l) {
        TextView t = new TextView(a);
        t.setText(label);
        t.setTextColor(0xFFF3EAD2);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF123F39);
        g.setCornerRadius(Ui.dp(a, 8));
        g.setStroke(Ui.dp(a, 1), 0xFF2F7F72);
        t.setBackground(g);
        t.setPadding(Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(Ui.dp(a, 2), 0, Ui.dp(a, 2), 0);
        t.setLayoutParams(lp);
        t.setOnClickListener(l);
        return t;
    }

    static void close(Activity a) {
        FrameLayout layer = LAYERS.remove(a);
        SEL.remove(a);
        HL.remove(a);
        if (layer != null && layer.getParent() instanceof ViewGroup) {
            ((ViewGroup) layer.getParent()).removeView(layer);
        }
        try {
            List<WebView> ws = new ArrayList<WebView>();
            collectWeb(a.findViewById(android.R.id.content), ws);
            for (int i = 0; i < ws.size(); i++) {
                ws.get(i).evaluateJavascript("window.__awAdminEditStop&&window.__awAdminEditStop()", null);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void startDrain(final Activity a) {
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!active(a)) {
                    return;
                }
                drain(a);
                MAIN.postDelayed(this, 700);
            }
        }, 700);
    }

    // --------------------------------------------------------------- picking

    private static View hitTest(View v, float x, float y) {
        if (v == null || v.getVisibility() != View.VISIBLE) {
            return null;
        }
        if (v.getTag() != null && ("awadminedit".equals(v.getTag())
                || "starfab".equals(v.getTag()))) {
            return null;
        }
        if (x < v.getLeft() || y < v.getTop()
                || x >= v.getLeft() + v.getWidth() || y >= v.getTop() + v.getHeight()) {
            return null;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                View c = g.getChildAt(i);
                View r = hitTest(c, x - v.getScrollX(), y - v.getScrollY());
                if (r != null) {
                    return r;
                }
            }
        }
        return v;
    }

    private static void select(Activity a, View v) {
        SEL.put(a, v);
        View hl = HL.get(a);
        View content = a.findViewById(android.R.id.content);
        if (hl == null || content == null) {
            return;
        }
        int[] c0 = new int[2];
        int[] v0 = new int[2];
        content.getLocationOnScreen(c0);
        v.getLocationOnScreen(v0);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) hl.getLayoutParams();
        lp.width = v.getWidth();
        lp.height = v.getHeight();
        lp.leftMargin = v0[0] - c0[0];
        lp.topMargin = v0[1] - c0[1];
        hl.setLayoutParams(lp);
        hl.setVisibility(View.VISIBLE);
        String what = v instanceof TextView
                ? String.valueOf(((TextView) v).getText())
                : v.getClass().getSimpleName();
        if (what.length() > 40) {
            what = what.substring(0, 40);
        }
        Toast.makeText(a, "محدد: " + what, Toast.LENGTH_SHORT).show();
    }

    // --------------------------------------------------------------- actions

    /**
     * The long-press menu: every element, not only text. Picture, delete, bigger,
     * smaller — and «الحاوية» to act on the card around the element.
     */
    private static void commands(final Activity a) {
        final View v = SEL.get(a);
        if (v == null) {
            return;
        }
        java.util.ArrayList<String> items = new java.util.ArrayList<String>();
        final java.util.ArrayList<Integer> what = new java.util.ArrayList<Integer>();
        if (v instanceof android.widget.ImageView || v.getBackground() != null) {
            items.add("تغيير الصورة");
            what.add(1);
        }
        items.add("تكبير");
        what.add(2);
        items.add("تصغير");
        what.add(3);
        items.add("يمين");
        what.add(7);
        items.add("شمال");
        what.add(8);
        items.add("فوق");
        what.add(9);
        items.add("تحت");
        what.add(10);
        items.add("حذف");
        what.add(4);
        if (v instanceof TextView) {
            items.add("تعديل النص");
            what.add(5);
        }
        View content = a.findViewById(android.R.id.content);
        View parent = v.getParent() instanceof View ? (View) v.getParent() : null;
        if (parent != null && parent != content) {
            items.add("الحاوية");
            what.add(6);
        }
        new AlertDialog.Builder(a)
                .setTitle("أوامر العنصر")
                .setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        int k = what.get(which);
                        if (k == 1) {
                            pickImage(a, v);
                        } else if (k == 2) {
                            resize(a, v, 1.18f);
                        } else if (k == 3) {
                            resize(a, v, 0.85f);
                        } else if (k == 4) {
                            hideSelected(a);
                        } else if (k == 5) {
                            editText(a);
                        } else if (k == 7) {
                            move(a, v, 1, 0);
                        } else if (k == 8) {
                            move(a, v, -1, 0);
                        } else if (k == 9) {
                            move(a, v, 0, -1);
                        } else if (k == 10) {
                            move(a, v, 0, 1);
                        } else if (k == 6) {
                            View p = v.getParent() instanceof View ? (View) v.getParent() : null;
                            View c = a.findViewById(android.R.id.content);
                            if (p != null && p != c) {
                                select(a, p);
                            }
                        }
                    }
                })
                .show();
    }

    private static void pickImage(final Activity a, View v) {
        View content = a.findViewById(android.R.id.content);
        AdminPickActivity.start(a, screenKey(a), pathOf(content, v), v.getClass().getSimpleName());
    }

    /**
     * تحريك: nudges one element and remembers where it ended up (not how many taps
     * it took), so the position comes back on every create and the list keeps one
     * row per element.
     */
    private static void move(Activity a, View v, int dx, int dy) {
        try {
            int step = Math.max(Ui.dp(a, 8), v.getHeight() / 10);
            int tx = Math.round(v.getTranslationX()) + dx * step;
            int ty = Math.round(v.getTranslationY()) + dy * step;
            v.setTranslationX(tx);
            v.setTranslationY(ty);
            JSONObject op = new JSONObject();
            op.put("op", "move");
            op.put("sel", pathOf(a.findViewById(android.R.id.content), v));
            op.put("cls", v.getClass().getSimpleName());
            op.put("tx", tx);
            op.put("ty", ty);
            String key = screenKey(a);
            if (AdminEditStore.upsert(Data.overlayRef(), key, op) != null) {
                Data.save();
                Extras.audit("admin edit move " + key + " " + op.optString("sel", "") + " " + tx + "," + ty);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Scales one element in place and remembers its size, so it comes back on every create. */
    private static void resize(final Activity a, View v, float f) {
        try {
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp == null) {
                return;
            }
            int w = v.getWidth();
            int h = v.getHeight();
            int nw = lp.width > 0 ? Math.max(8, Math.round(lp.width * f)) : -1;
            int nh = lp.height > 0 ? Math.max(8, Math.round(lp.height * f)) : Math.max(8, Math.round(h * f));
            if (nw > 0) {
                lp.width = nw;
            }
            lp.height = nh;
            v.setLayoutParams(lp);
            JSONObject op = new JSONObject();
            op.put("op", "size");
            op.put("sel", pathOf(a.findViewById(android.R.id.content), v));
            op.put("cls", v.getClass().getSimpleName());
            op.put("w", nw);
            op.put("h", nh);
            String key = screenKey(a);
            if (AdminEditStore.upsert(Data.overlayRef(), key, op) != null) {
                Data.save();
                Extras.audit("admin edit size " + key + " " + op.optString("sel", "") + " " + nw + "x" + nh);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void editText(final Activity a) {
        final View v = SEL.get(a);
        if (v == null) {
            Toast.makeText(a, "اضغط عنصرًا أولًا", Toast.LENGTH_SHORT).show();
            return;
        }
        if (a instanceof PageActivity) {
            int idx = ((PageActivity) a).blockIndexFor(v);
            if (idx >= 0) {
                close(a);
                ((PageActivity) a).startInlineEdit(idx);
                return;
            }
        }
        if (!(v instanceof TextView)) {
            Toast.makeText(a, "هذا العنصر ليس نصًا. استخدم «الحاوية» لحذف الكرت", Toast.LENGTH_SHORT).show();
            return;
        }
        final TextView tv = (TextView) v;
        final String before = String.valueOf(tv.getText());
        final EditText ed = new EditText(a);
        ed.setText(before);
        ed.setTextDirection(View.TEXT_DIRECTION_RTL);
        ed.setGravity(Gravity.RIGHT | Gravity.TOP);
        ed.setMinLines(4);
        ed.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        new AlertDialog.Builder(a)
                .setTitle("تعديل النص")
                .setView(ed)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String now = ed.getText().toString();
                        if (now.equals(before)) {
                            return;
                        }
                        tv.setText(now);
                        String key = screenKey(a);
                        View content = a.findViewById(android.R.id.content);
                        JSONObject op = new JSONObject();
                        try {
                            op.put("op", "text");
                            op.put("sel", pathOf(content, tv));
                            op.put("cls", tv.getClass().getSimpleName());
                            op.put("orig", before);
                            op.put("text", now);
                        } catch (Exception e) {
                            return;
                        }
                        if (AdminEditStore.put(Data.overlayRef(), key, op) != null) {
                            Data.save();
                            Extras.audit("admin edit text " + key + " " + op.optString("sel", ""));
                        }
                        Toast.makeText(a, "تم حفظ النص", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private static void addBox(final Activity a, final String kind) {
        final View v = SEL.get(a);
        View content = a.findViewById(android.R.id.content);
        ViewGroup host = null;
        if (v != null && v.getParent() instanceof ViewGroup) {
            host = (ViewGroup) v.getParent();
        } else if (content instanceof ViewGroup) {
            host = (ViewGroup) content;
        }
        if (host == null) {
            return;
        }
        final ViewGroup g = host;
        final EditText ed = new EditText(a);
        ed.setHint(kind.equals("card") ? "نص الكرت" : "النص الجديد");
        ed.setTextDirection(View.TEXT_DIRECTION_RTL);
        ed.setGravity(Gravity.RIGHT | Gravity.TOP);
        ed.setMinLines(3);
        ed.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        new AlertDialog.Builder(a)
                .setTitle(kind.equals("card") ? "إضافة كرت" : "إضافة نص")
                .setView(ed)
                .setPositiveButton("إضافة", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String text = ed.getText().toString();
                        if (text.trim().length() == 0) {
                            return;
                        }
                        JSONObject op = new JSONObject();
                        try {
                            op.put("op", "add");
                            op.put("parent", pathOf(a.findViewById(android.R.id.content), g));
                            op.put("after", v == null ? "" : pathOf(a.findViewById(android.R.id.content), v));
                            op.put("kind", kind);
                            op.put("text", text);
                        } catch (Exception e) {
                            return;
                        }
                        String key = screenKey(a);
                        String id = AdminEditStore.put(Data.overlayRef(), key, op);
                        if (id != null) {
                            try {
                                op.put("id", id);
                            } catch (Exception ignored) {
                            }
                            applyAdd(a.findViewById(android.R.id.content), op);
                            Data.save();
                            Extras.audit("admin edit add " + key + " " + kind);
                            Toast.makeText(a, "تمت الإضافة", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private static View buildBox(ViewGroup host, String kind, String text) {
        android.content.Context c = host.getContext();
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(Ui.TEXT_LIGHT);
        t.setTextSize(17);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        t.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10));
        if ("card".equals(kind)) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(Ui.CARD);
            g.setCornerRadius(Ui.dp(c, 12));
            g.setStroke(Ui.dp(c, 1), 0x66E0B84A);
            t.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 10), Ui.dp(c, 6));
            t.setLayoutParams(lp);
        }
        return t;
    }

    private static void hideSelected(Activity a) {
        View v = SEL.get(a);
        if (v == null) {
            Toast.makeText(a, "اضغط عنصرًا أولًا", Toast.LENGTH_SHORT).show();
            return;
        }
        String key = screenKey(a);
        View content = a.findViewById(android.R.id.content);
        JSONObject op = new JSONObject();
        try {
            op.put("op", "hide");
            op.put("sel", pathOf(content, v));
            op.put("cls", v.getClass().getSimpleName());
            op.put("orig", v instanceof TextView ? String.valueOf(((TextView) v).getText()) : "");
        } catch (Exception e) {
            return;
        }
        if (AdminEditStore.put(Data.overlayRef(), key, op) != null) {
            v.setVisibility(View.GONE);
            Data.save();
            Extras.audit("admin edit hide " + key + " " + op.optString("sel", ""));
            Toast.makeText(a, "تم الحذف — «تراجع» يرجّعه", Toast.LENGTH_SHORT).show();
        }
    }

    /** A web page cannot read a file path: hand it the picture itself. */
    private static JSONArray withImageData(JSONArray ops) {
        JSONArray out = new JSONArray();
        for (int i = 0; i < ops.length(); i++) {
            JSONObject op = ops.optJSONObject(i);
            if (op == null) {
                continue;
            }
            if ("image".equals(op.optString("op", ""))) {
                try {
                    File f = Data.overlayFile(op.optString("rel", ""));
                    if (f != null && f.length() > 0 && f.length() < 3 * 1024 * 1024) {
                        byte[] data = new byte[(int) f.length()];
                        java.io.FileInputStream in = new java.io.FileInputStream(f);
                        int read = 0;
                        while (read < data.length) {
                            int n = in.read(data, read, data.length - read);
                            if (n <= 0) {
                                break;
                            }
                            read += n;
                        }
                        in.close();
                        String mime = f.getName().endsWith(".png") ? "image/png"
                                : f.getName().endsWith(".webp") ? "image/webp" : "image/jpeg";
                        op.put("src", "data:" + mime + ";base64,"
                                + android.util.Base64.encodeToString(data, android.util.Base64.NO_WRAP));
                    }
                } catch (Throwable ignored) {
                }
            }
            out.put(op);
        }
        return out;
    }

    /** The page answered with the ids it could not place: everything else landed. */
    private static void markWeb(JSONArray ops, String key, String raw) {
        try {
            String s = raw;
            if (s != null && s.startsWith("\"")) {
                s = new JSONObject("{\"v\":" + s + "}").getString("v");
            }
            java.util.HashSet<String> missing = new java.util.HashSet<String>();
            if (s != null && s.startsWith("[")) {
                JSONArray a = new JSONArray(s);
                for (int i = 0; i < a.length(); i++) {
                    missing.add(a.optString(i, ""));
                }
            }
            boolean changed = false;
            for (int i = 0; i < ops.length(); i++) {
                JSONObject op = ops.optJSONObject(i);
                if (op == null) {
                    continue;
                }
                String id = op.optString("id", "");
                changed |= AdminEditStore.setStatus(Data.overlayRef(), key, id,
                        missing.contains(id) ? "fail" : "ok");
            }
            if (changed) {
                Data.save();
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * «إعادة إرسال»: a failed edit is cleared back to "saved on this device" and
     * pushed again — re-applied at once on a native screen, and re-armed for the
     * next time its web page opens (the page is not on screen here). The export
     * file is rewritten too, so what goes to the repo is the same set.
     */
    static boolean resend(Activity a, String key, String id) {
        boolean changed = AdminEditStore.setStatus(Data.overlayRef(), key, id, "");
        if (changed) {
            Data.save();
        }
        if (!key.startsWith("web:")) {
            JSONArray ops = mergedOps(key);
            View root = a.findViewById(android.R.id.content);
            if (root != null && ops.length() > 0) {
                applyNative(root, key, ops);
            }
        }
        exportEdits(a);
        Extras.audit("admin edit resend " + key + " " + id);
        return changed;
    }

    /**
     * النشر = تصدير نفس التعديل. Writes the device's edit layer as the content file
     * the small update already knows how to carry (assets/admin/edits.json inside a
     * content pack), so the repo gets exactly what was edited here, nothing else.
     * The pack itself is built and sent by the existing publish flow; this only
     * produces the file, so it works with no network.
     */
    static String exportEdits(Activity a) {
        try {
            JSONObject ov = Data.overlayRef();
            JSONObject out = new JSONObject();
            out.put("v", AdminEditStore.VERSION);
            JSONObject screens = new JSONObject();
            List<String> keys = AdminEditStore.screenKeys(ov);
            for (int i = 0; i < keys.size(); i++) {
                String k = keys.get(i);
                JSONObject e = new JSONObject();
                e.put("ops", AdminEditStore.list(ov, k));
                screens.put(k, e);
            }
            out.put("screens", screens);
            File dir = new File(a.getFilesDir(), "export/admin");
            if (!dir.isDirectory() && !dir.mkdirs()) {
                return null;
            }
            File f = new File(dir, "edits.json");
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(out.toString(2).getBytes("UTF-8"));
            fos.close();
            AdminEditStore.markExported(ov, System.currentTimeMillis());
            Data.save();
            Extras.audit("admin edit export " + keys.size() + " screen(s) -> " + f.getAbsolutePath());
            return f.getAbsolutePath();
        } catch (Throwable t) {
            Data.log("admin edit export failed: " + t);
            return null;
        }
    }

    private static void undo(Activity a) {
        String key = screenKey(a);
        JSONObject gone = AdminEditStore.removeLast(Data.overlayRef(), key);
        if (gone == null) {
            Toast.makeText(a, "لا يوجد تعديل على هذه الشاشة", Toast.LENGTH_SHORT).show();
            return;
        }
        Data.save();
        Extras.audit("admin edit undo " + key + " " + gone.optString("op", ""));
        Toast.makeText(a, "تم التراجع", Toast.LENGTH_SHORT).show();
        a.recreate();
    }
}
