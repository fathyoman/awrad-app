package com.fathyoman.awrad;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * «الشرح»: reads analysis/&lt;page_id&gt;.json (shipped assets first, content pack second) and shows
 * the overview, the titled sections, the virtue, the reading adab and the open questions of one
 * page, with the sources under each block. Sentences that start with «استنتاج:» are marked as our
 * own inference. Nothing here is typed religious text: the words come from the file, and harakat
 * outside ﴿﴾ are dropped on the way to the screen.
 *
 * 1.425 (Fathy): the explanation is no longer a separate screen behind a button. The same blocks
 * are drawn inside the wird page itself, under «معاني الكلمات», for every reader; the activity is
 * kept only as a thin wrapper around the shared renderer.
 */
public class ExplainActivity extends Activity {

    static final String EXTRA_PAGE = "page";
    private static final int BG = 0xFF0F1F1A;
    private static final int INK = 0xFFF5F0E1;
    private static final int GOLD = 0xFFC9A227;
    private static final int SRC = 0xFF8FB8A8;
    private static final int INFER = 0xFFE8A04C;
    /* 1.425 (Fathy): drawn inside the light wird page the explanation needs dark ink; the same
       renderer keeps its own light-on-dark colours when it opens as its own screen. */
    private static boolean LIGHT = false;
    private static int gold() { return LIGHT ? 0xFF8A5A00 : GOLD; }
    private static int ink() { return LIGHT ? 0xFF1A1A1A : INK; }
    private static int src() { return LIGHT ? 0xFF6B6257 : SRC; }
    private static int infer() { return LIGHT ? 0xFFB35300 : INFER; }

    /** true when a file for this page exists in the pack or the assets. */
    static boolean has(Context c, String pageId) {
        String path = pathOf(pageId);
        if (path == null) {
            return false;
        }
        try {
            if (Data.contentFile(path) != null) {
                return true;
            }
            InputStream in = c.getAssets().open(path);
            in.close();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static String pathOf(String pageId) {
        if (pageId == null || !pageId.matches("[A-Za-z0-9_\\-]{1,64}")) {
            return null;
        }
        return "analysis/" + pageId + ".json";
    }

    /** the page's analysis file, or null when it has none. */
    static JSONObject load(Context c, String pageId) {
        String path = pathOf(pageId);
        if (path == null) {
            return null;
        }
        try {
            InputStream in = Data.assetOpen(c, path);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            in.close();
            return new JSONObject(new String(out.toByteArray(), "UTF-8"));
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            Data.init(this);
            String id = getIntent().getStringExtra(EXTRA_PAGE);
            JSONObject root = load(this, id);
            if (root == null) {
                Toast.makeText(this, "لا شرح لهذه الصفحة", Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
            FrameLayout frame = new FrameLayout(this);
            frame.setBackgroundColor(BG);
            frame.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            ScrollView sv = new ScrollView(this);
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            int pad = Ui.dp(this, 16);
            box.setPadding(pad, Ui.dp(this, 28), pad, Ui.dp(this, 40));
            sv.addView(box, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
            frame.addView(sv, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            setContentView(frame);
            fill(this, box, root, id);
        } catch (Throwable e) {
            Data.saveCrash(e);
            Toast.makeText(this, "تعذر فتح الشرح", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    /** Draws one page's whole explanation into any container: the wird page uses this too. */
    static void fill(Context c, LinearLayout box, JSONObject root, String id) {
        fill(c, box, root, id, false);
    }

    static void fill(Context c, LinearLayout box, JSONObject root, String id, boolean light) {
        LIGHT = light;
        String title = first(root, "title");
        if (title == null) {
            title = Data.pageLabel(id);
        }
        addText(c, box, "الشرح: " + title, 22f, gold(), true, 0);
        group(c, box, "نظرة عامة", root.opt("overview"));
        JSONArray secs = root.optJSONArray("sections");
        if (secs != null) {
            for (int i = 0; i < secs.length(); i++) {
                group(c, box, null, secs.opt(i));
            }
        }
        group(c, box, "الفضل", root.opt("virtue"));
        group(c, box, "آداب القراءة", root.opt("reading_adab"));
        group(c, box, "أسئلة مفتوحة", root.opt("open_questions"));
        // 1.432 (Fathy): the heading reads «أسماء» only. The JSON key stays names_talismans.
        group(c, box, "أسماء", root.opt("names_talismans"));
    }

    /** one labelled group: a string, an object, or an array of either. */
    private static void group(Context c, LinearLayout box, String label, Object o) {
        if (o == null || o == JSONObject.NULL) {
            return;
        }
        // 1.430 (Fathy): an empty array is not null, so the label used to be drawn over nothing.
        if (o instanceof org.json.JSONArray && ((org.json.JSONArray) o).length() == 0) {
            return;
        }
        if (label != null) {
            addText(c, box, label, 19f, gold(), true, Ui.dp(c, 22));
        }
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) {
                block(c, box, a.opt(i), label != null);
            }
        } else {
            block(c, box, o, label != null);
        }
    }

    private static void block(Context c, LinearLayout box, Object o, boolean underLabel) {
        if (o instanceof String) {
            addBody(c, box, (String) o);
            return;
        }
        if (!(o instanceof JSONObject)) {
            return;
        }
        JSONObject j = (JSONObject) o;
        String t = first(j, "title", "heading", "span", "question", "name");
        if (t != null) {
            addText(c, box, t, underLabel ? 17f : 19f, underLabel ? ink() : gold(), true,
                    Ui.dp(c, underLabel ? 14 : 22));
        }
        String body = first(j, "text", "body", "content", "t", "a");
        if (body != null) {
            addBody(c, box, body);
        }
        String tried = first(j, "tried");
        if (tried != null) {
            addBody(c, box, "ما جرى البحث فيه: " + tried);
        }
        for (String k : new String[]{"items", "points", "paragraphs"}) {
            JSONArray a = j.optJSONArray(k);
            if (a != null) {
                for (int i = 0; i < a.length(); i++) {
                    block(c, box, a.opt(i), true);
                }
            }
        }
        sources(c, box, j);
    }

    private static void sources(Context c, LinearLayout box, JSONObject j) {
        Object s = j.opt("sources");
        if (s == null) {
            s = j.opt("source");
        }
        if (s == null) {
            s = j.opt("refs");
        }
        if (s == null || s == JSONObject.NULL) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        if (s instanceof JSONArray) {
            JSONArray a = (JSONArray) s;
            for (int i = 0; i < a.length(); i++) {
                Object e = a.opt(i);
                String line = e instanceof JSONObject
                        ? first((JSONObject) e, "name", "title", "text", "ref", "source") : String.valueOf(e);
                if (line != null && line.length() > 0) {
                    sb.append(sb.length() > 0 ? "؛ " : "").append(line);
                }
            }
        } else {
            sb.append(String.valueOf(s));
        }
        if (sb.length() > 0) {
            addText(c, box, "المصدر: " + sb, 14f, src(), false, Ui.dp(c, 4));
        }
    }

    private static String first(JSONObject j, String... keys) {
        for (String k : keys) {
            String v = j.optString(k, null);
            if (v != null && v.length() > 0 && !"null".equals(v)) {
                return v;
            }
        }
        return null;
    }

    private static void addText(Context c, LinearLayout box, String s, float sp, int color, boolean bold,
            int topPad) {
        TextView tv = new TextView(c);
        tv.setText(clean(s));
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setTypeface(Data.typeface(), bold ? Typeface.BOLD : Typeface.NORMAL);
        tv.setTextDirection(View.TEXT_DIRECTION_RTL);
        tv.setGravity(Gravity.START);
        tv.setLineSpacing(0f, 1.25f);
        tv.setPadding(0, topPad, 0, Ui.dp(c, 4));
        box.addView(tv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    /** body text; each «استنتاج:» sentence is coloured and labelled as our inference. */
    private static void addBody(Context c, LinearLayout box, String raw) {
        String s = clean(raw);
        SpannableStringBuilder sb = new SpannableStringBuilder(s);
        String mark = "استنتاج:";
        int from = 0;
        while (true) {
            int i = s.indexOf(mark, from);
            if (i < 0) {
                break;
            }
            int e = i + mark.length();
            while (e < s.length() && ".؟!\n".indexOf(s.charAt(e)) < 0) {
                e++;
            }
            if (e < s.length()) {
                e++;
            }
            sb.setSpan(new ForegroundColorSpan(infer()), i, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new StyleSpan(Typeface.BOLD), i, i + mark.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            from = e;
        }
        TextView tv = new TextView(c);
        tv.setText(sb);
        tv.setTextSize(Data.fontSize() > 0 ? Math.min(24f, Math.max(16f, Data.fontSize() * 0.8f)) : 18f);
        tv.setTextColor(ink());
        tv.setTypeface(Data.typeface());
        tv.setTextDirection(View.TEXT_DIRECTION_RTL);
        tv.setGravity(Gravity.START);
        tv.setLineSpacing(0f, 1.35f);
        tv.setPadding(0, Ui.dp(c, 6), 0, Ui.dp(c, 4));
        box.addView(tv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    /** drops harakat (U+064B-0652, U+0670) outside ﴿ ﴾; the same rule as the build gate. */
    static String clean(String s) {
        StringBuilder out = new StringBuilder(s.length());
        boolean inside = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\uFD3F') {
                inside = true;
            } else if (c == '\uFD3E') {
                inside = false;
            } else if (!inside && ((c >= '\u064B' && c <= '\u0652') || c == '\u0670')) {
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }
}
