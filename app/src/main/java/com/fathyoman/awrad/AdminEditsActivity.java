package com.fathyoman.awrad;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * كل التعديلات: read-only list of every edit made in admin mode, gathered from
 * every screen, so the admin sees what he changed, on which page, from what to
 * what, and whether it already went out (اتصدّر) or is still waiting for a
 * network round (مستني نت).
 *
 * Deliberately read-only: deleting or undoing an edit happens on the screen it
 * was made on, and only after Fathy says so. Nothing here writes to the store.
 */
public class AdminEditsActivity extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 10));
        TextView title = new TextView(this);
        title.setText("كل التعديلات");
        title.setTextColor(Ui.GOLD);
        title.setTextSize(20);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(title);
        TextView close = new TextView(this);
        close.setText("رجوع");
        close.setTextColor(Ui.TEXT_DIM);
        close.setTextSize(15);
        close.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(close);
        root.addView(bar);

        ScrollView sc = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 30));
        sc.addView(list);
        root.addView(sc, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        fill(list);
    }

    private void fill(LinearLayout list) {
        JSONObject ov = Data.overlayRef();
        List<String> keys = AdminEditStore.screenKeys(ov);
        int total = AdminEditStore.countAll(ov);
        int pending = 0;
        for (int i = 0; i < keys.size(); i++) {
            JSONArray ops = AdminEditStore.list(ov, keys.get(i));
            for (int j = 0; j < ops.length(); j++) {
                JSONObject o = ops.optJSONObject(j);
                if (o != null && o.optLong("exp", 0) == 0) {
                    pending++;
                }
            }
        }
        list.addView(note(total == 0
                ? "لا يوجد تعديل بعد. افتح «تعديل أي عنصر» من وضع المشرف."
                : total + " تعديل على " + keys.size() + " شاشة · " + (total - pending)
                + " اتصدّر · " + pending + " لسه مستني نت"));

        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            JSONArray ops = AdminEditStore.list(ov, key);
            if (ops.length() == 0) {
                continue;
            }
            TextView h = new TextView(this);
            h.setText(screenLabel(key) + "  (" + ops.length() + ")");
            h.setTextColor(Ui.GOLD);
            h.setTextSize(16);
            h.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 6));
            list.addView(h);
            for (int j = 0; j < ops.length(); j++) {
                JSONObject o = ops.optJSONObject(j);
                if (o != null) {
                    list.addView(card(key, o));
                }
            }
        }

        int shipped = AdminEditStore.countAll(AdminEdit.shippedRoot());
        if (shipped > 0) {
            list.addView(note("تعديلات جاية مع المحتوى: " + shipped + " — مطبّقة على هذا الجهاز."));
        }
    }

    private View card(final String key, final JSONObject op) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(Ui.CARD);
        g.setCornerRadius(Ui.dp(this, 12));
        g.setStroke(Ui.dp(this, 1), 0x33E0B84A);
        box.setBackground(g);
        box.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        box.setLayoutParams(lp);

        String kind = op.optString("op", "");
        long exp = op.optLong("exp", 0);
        String st = op.optString("st", "");
        TextView head = new TextView(this);
        head.setTextSize(13);
        if ("fail".equals(st)) {
            head.setText(kindLabel(kind) + " · فشل");
            head.setTextColor(0xFFFF9B8A);
        } else if (exp > 0) {
            head.setText(kindLabel(kind) + " · اتصدّر واتطبق " + day(exp));
            head.setTextColor(0xFF7FD6B0);
        } else {
            head.setText(kindLabel(kind) + " · محفوظ على الجهاز");
            head.setTextColor(Ui.TEXT_DIM);
        }
        box.addView(head);

        if ("fail".equals(st)) {
            TextView again = new TextView(this);
            again.setText("إعادة إرسال");
            again.setTextColor(0xFFF3EAD2);
            again.setTextSize(14);
            again.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(0xFF123F39);
            bg.setCornerRadius(Ui.dp(this, 8));
            bg.setStroke(Ui.dp(this, 1), 0xFFE8C96A);
            again.setBackground(bg);
            again.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            alp.setMargins(0, Ui.dp(this, 8), 0, 0);
            again.setLayoutParams(alp);
            again.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    AdminEdit.resend(AdminEditsActivity.this, key, op.optString("id", ""));
                    recreate();
                }
            });
            box.addView(again);
        }

        if ("add".equals(kind)) {
            TextView t = new TextView(this);
            t.setText(plain(op.optString("html", op.optString("text", ""))));
            t.setTextColor(Ui.TEXT_LIGHT);
            t.setTextSize(16);
            t.setPadding(0, Ui.dp(this, 6), 0, 0);
            box.addView(t);
        } else if ("text".equals(kind)) {
            String before = plain(op.optString("orig", ""));
            String after = plain(op.optString("html", op.optString("text", "")));
            if (before.length() > 0) {
                TextView old = new TextView(this);
                old.setText("قبل: " + cut(before));
                old.setTextColor(Ui.TEXT_DIM);
                old.setTextSize(14);
                old.setPadding(0, Ui.dp(this, 6), 0, 0);
                box.addView(old);
            }
            TextView now = new TextView(this);
            now.setText("بعد: " + cut(after));
            now.setTextColor(Ui.TEXT_LIGHT);
            now.setTextSize(16);
            now.setPadding(0, Ui.dp(this, 3), 0, 0);
            box.addView(now);
        } else {
            TextView t = new TextView(this);
            t.setText("العنصر: " + cut(plain(op.optString("orig", ""))) + " (" + op.optString("sel", "") + ")");
            t.setTextColor(Ui.TEXT_DIM);
            t.setTextSize(13);
            t.setPadding(0, Ui.dp(this, 6), 0, 0);
            box.addView(t);
        }
        return box;
    }

    private TextView note(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Ui.TEXT_DIM);
        t.setTextSize(14);
        t.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6));
        return t;
    }

    private static String kindLabel(String kind) {
        if ("text".equals(kind)) {
            return "تعديل نص";
        }
        if ("hide".equals(kind) || "del".equals(kind)) {
            return "حذف";
        }
        if ("add".equals(kind)) {
            return "إضافة";
        }
        return kind;
    }

    private static String screenLabel(String key) {
        try {
            int i = key.indexOf(':');
            String kind = i < 0 ? "" : key.substring(0, i);
            String rest = i < 0 ? key : key.substring(i + 1);
            if ("page".equals(kind)) {
                return "صفحة " + rest;
            }
            if ("act".equals(kind)) {
                if ("MenuActivity".equals(rest)) {
                    return "الرئيسية";
                }
                if ("SectionActivity".equals(rest)) {
                    return "قسم";
                }
                if ("SettingsActivity".equals(rest)) {
                    return "الإعدادات";
                }
                return rest;
            }
            if ("web".equals(kind)) {
                String low = rest.toLowerCase(Locale.US);
                if (low.startsWith("awliya")) {
                    return "الأولياء وآل البيت";
                }
                if (low.startsWith("tools")) {
                    return "الأدوات";
                }
                if (low.startsWith("quran")) {
                    return "القرآن الكريم";
                }
                if (low.startsWith("library")) {
                    return "المكتبة";
                }
                if (low.startsWith("jawahir")) {
                    return "الجواهر الخمس";
                }
                if (low.startsWith("notebook")) {
                    return "المفكرة";
                }
                if (low.startsWith("sufi")) {
                    return "سلاسل التصوف";
                }
                return rest;
            }
        } catch (Throwable ignored) {
        }
        return key;
    }

    private static String day(long ts) {
        try {
            return new SimpleDateFormat("d MMM HH:mm", new Locale("ar")).format(new Date(ts));
        } catch (Throwable t) {
            return "";
        }
    }

    private static String cut(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 220 ? s.substring(0, 220) + "…" : s;
    }

    /** Web edits carry markup; the list shows the words. */
    static String plain(String html) {
        if (html == null) {
            return "";
        }
        String s = html.replaceAll("<br\\s*/?>", " ")
                .replaceAll("</(p|div|h1|h2|h3|li|tr)>", " ")
                .replaceAll("<[^>]*>", "")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"");
        return s.replaceAll("\\s+", " ").trim();
    }
}
