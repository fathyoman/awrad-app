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

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * «التحليل»: one page's analysis, read from the content pack at tahlil/&lt;page_id&gt;.json.
 *
 * 1.492 (Fathy 77088178): the old explanations are gone - not shipped in the app, not read
 * from anywhere, and an old copy left in the content dir is deleted at start (Data.init).
 * The new analysis travels page by page in the content pack and carries only what the page
 * shows: an intro paragraph, then titled sections in file order.
 *
 *   {"page_id":"a444", "title":"…", "intro":"…",
 *    "sections":[{"title":"…","paragraphs":["…","…"]}]}
 *
 * RTL, the page's own typeface, no source line under anything. A page with no file shows no
 * section at all: no heading, no placeholder, no message.
 */
public class ExplainActivity extends Activity {

    static final String EXTRA_PAGE = "page";
    /** the pack directory that carries the per-page analysis */
    static final String DIR = "tahlil/";
    private static final int BG = 0xFF0F1F1A;
    private static final int INK = 0xFFF5F0E1;
    private static final int GOLD = 0xFFC9A227;
    private static final int INFER = 0xFFE8A04C;
    /* drawn inside the light wird page the explanation needs dark ink; the same renderer keeps
       its own light-on-dark colours when it opens as its own screen. */
    private static boolean LIGHT = false;
    private static int gold() { return LIGHT ? 0xFF8A5A00 : GOLD; }
    private static int ink() { return LIGHT ? 0xFF1A1A1A : INK; }
    private static int infer() { return LIGHT ? 0xFFB35300 : INFER; }

    /** true when the pack carries an analysis file for this page. */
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
        return DIR + pageId + ".json";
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
                // no analysis for this page: nothing to show, and nothing said about it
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
        addText(c, box, "التحليل: " + title, 22f, gold(), true, 0);
        // أول فقرة هي المقدمة: تظهر بلا عنوان، قبل أي قسم
        String intro = first(root, "intro");
        if (intro != null) {
            addBody(c, box, intro);
        }
        JSONArray secs = root.optJSONArray("sections");
        for (int i = 0; secs != null && i < secs.length(); i++) {
            section(c, box, secs.opt(i));
        }
    }

    /** one titled section: «title» then its paragraphs, in the order the file gives them. */
    private static void section(Context c, LinearLayout box, Object o) {
        if (o instanceof String) {
            addBody(c, box, (String) o);
            return;
        }
        if (!(o instanceof JSONObject)) {
            return;
        }
        JSONObject j = (JSONObject) o;
        String t = first(j, "title");
        if (t != null) {
            addText(c, box, t, 19f, gold(), true, Ui.dp(c, 22));
        }
        JSONArray ps = j.optJSONArray("paragraphs");
        for (int i = 0; ps != null && i < ps.length(); i++) {
            Object p = ps.opt(i);
            if (p instanceof String) {
                addBody(c, box, (String) p);
            }
        }
        // a section that carries one paragraph in «text» instead of a list
        String one = first(j, "text");
        if (one != null) {
            addBody(c, box, one);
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

    /**
     * drops harakat (U+064B-0652, U+0670) outside the quotes that carry the wird's own words:
     * ﴿ ﴾ for a verse and « » for a quoted passage. The tashkeel inside those guides the
     * reading, so it stays; outside them the old rule holds unchanged.
     * 1.492 (Fathy): «» joined ﴿﴾ because the new analysis quotes the wird text in «...».
     */
    static String clean(String s) {
        StringBuilder out = new StringBuilder(s.length());
        boolean inside = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\uFD3F' || c == '\u00AB') {
                inside = true;
            } else if (c == '\uFD3E' || c == '\u00BB') {
                inside = false;
            } else if (!inside && ((c >= '\u064B' && c <= '\u0652') || c == '\u0670')) {
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }
}
