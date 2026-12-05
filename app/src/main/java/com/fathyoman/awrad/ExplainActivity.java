package com.fathyoman.awrad;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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
 * «شاشة الشرح»: reads analysis/&lt;page_id&gt;.json (content pack first, shipped assets second)
 * and shows the overview, the titled sections, the virtue, the reading adab and the open
 * questions of one page, with the sources under each block. Sentences that start with
 * «استنتاج:» are marked as our own inference. Nothing here is typed religious text: the
 * words come from the file, and harakat outside ﴿﴾ are dropped on the way to the screen.
 */
public class ExplainActivity extends Activity {

    static final String EXTRA_PAGE = "page";
    private static final int BG = 0xFF0F1F1A;
    private static final int INK = 0xFFF5F0E1;
    private static final int GOLD = 0xFFC9A227;
    private static final int SRC = 0xFF8FB8A8;
    private static final int INFER = 0xFFE8A04C;

    private LinearLayout box;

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

    private static String pathOf(String pageId) {
        if (pageId == null || !pageId.matches("[A-Za-z0-9_\\-]{1,64}")) {
            return null;
        }
        return "analysis/" + pageId + ".json";
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            Data.init(this);
            String id = getIntent().getStringExtra(EXTRA_PAGE);
            String path = pathOf(id);
            JSONObject root = null;
            if (path != null) {
                InputStream in = Data.assetOpen(this, path);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                in.close();
                root = new JSONObject(new String(out.toByteArray(), "UTF-8"));
            }
            if (root == null) {
                Toast.makeText(this, "لا شرح لهذه الصفحة", Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
            build(id, root);
        } catch (Throwable e) {
            Data.saveCrash(e);
            Toast.makeText(this, "تعذر فتح الشرح", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void build(String id, JSONObject root) {
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(BG);
        frame.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ScrollView sv = new ScrollView(this);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 16);
        box.setPadding(pad, Ui.dp(this, 28), pad, Ui.dp(this, 40));
        sv.addView(box, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        frame.addView(sv, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(frame);

        String title = first(root, "title");
        if (title == null) {
            title = Data.pageLabel(id);
        }
        addText("الشرح: " + title, 22f, GOLD, true, 0);
        group("نظرة عامة", root.opt("overview"));
        JSONArray secs = root.optJSONArray("sections");
        if (secs != null) {
            for (int i = 0; i < secs.length(); i++) {
                group(null, secs.opt(i));
            }
        }
        group("الفضل", root.opt("virtue"));
        group("آداب القراءة", root.opt("reading_adab"));
        group("أسئلة مفتوحة", root.opt("open_questions"));
        group("أسماء وطلاسم", root.opt("names_talismans"));
    }

    /** one labelled group: a string, an object, or an array of either. */
    private void group(String label, Object o) {
        if (o == null || o == JSONObject.NULL) {
            return;
        }
        if (label != null) {
            addText(label, 19f, GOLD, true, Ui.dp(this, 22));
        }
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) {
                block(a.opt(i), label != null);
            }
        } else {
            block(o, label != null);
        }
    }

    private void block(Object o, boolean underLabel) {
        if (o instanceof String) {
            addBody((String) o);
            return;
        }
        if (!(o instanceof JSONObject)) {
            return;
        }
        JSONObject j = (JSONObject) o;
        String t = first(j, "title", "heading", "span", "question", "name");
        if (t != null) {
            addText(t, underLabel ? 17f : 19f, underLabel ? INK : GOLD, true, Ui.dp(this, underLabel ? 14 : 22));
        }
        String body = first(j, "text", "body", "content", "t", "a");
        if (body != null) {
            addBody(body);
        }
        String tried = first(j, "tried");
        if (tried != null) {
            addBody("ما جرى البحث فيه: " + tried);
        }
        for (String k : new String[]{"items", "points", "paragraphs"}) {
            JSONArray a = j.optJSONArray(k);
            if (a != null) {
                for (int i = 0; i < a.length(); i++) {
                    block(a.opt(i), true);
                }
            }
        }
        sources(j);
    }

    private void sources(JSONObject j) {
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
            addText("المصدر: " + sb, 14f, SRC, false, Ui.dp(this, 4));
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

    private void addText(String s, float sp, int color, boolean bold, int topPad) {
        TextView tv = new TextView(this);
        tv.setText(clean(s));
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setTypeface(Data.typeface(), bold ? Typeface.BOLD : Typeface.NORMAL);
        tv.setTextDirection(View.TEXT_DIRECTION_RTL);
        tv.setGravity(Gravity.START);
        tv.setLineSpacing(0f, 1.25f);
        tv.setPadding(0, topPad, 0, Ui.dp(this, 4));
        box.addView(tv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    /** body text; each «استنتاج:» sentence is coloured and labelled as our inference. */
    private void addBody(String raw) {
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
            sb.setSpan(new ForegroundColorSpan(INFER), i, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new StyleSpan(Typeface.BOLD), i, i + mark.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            from = e;
        }
        TextView tv = new TextView(this);
        tv.setText(sb);
        tv.setTextSize(Data.fontSize() > 0 ? Math.min(24f, Math.max(16f, Data.fontSize() * 0.8f)) : 18f);
        tv.setTextColor(INK);
        tv.setTypeface(Data.typeface());
        tv.setTextDirection(View.TEXT_DIRECTION_RTL);
        tv.setGravity(Gravity.START);
        tv.setLineSpacing(0f, 1.35f);
        tv.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 4));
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
