package com.fathyoman.awrad;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * سجل الإصدارات: ملف السجل اللي جوه التطبيق، من إعدادات المشرف بس.
 *
 * كل بند فيه نوعه (طلب / تعديل / شيل / رجوع / إصلاح / قرار) وتاريخه ومصدره وحالته:
 * اتعمل في أنهي نسخة، ولا لسه، ولا وقع، ولا اتشال. البيانات في assets/version_log.json،
 * وبتتقرأ من الأصول أو من حزمة المحتوى المنزّلة زي باقي الأصول.
 *
 * زرارين: واحد بيحفظ الملف JSON وواحد بيحفظ نص مقروء، والاتنين بينزلوا على تليفون
 * المشرف نفسه. مفيش أي حاجة هنا بتظهر لمستخدم عادي: الشاشة بتقفل من غير جلسة مشرف.
 */
public class VersionLogActivity extends Activity {

    private static final int REQ_JSON = 81;
    private static final int REQ_TXT = 82;

    private JSONArray entries = new JSONArray();
    private String jsonText = "";
    private String readable = "";
    private String appVersion = "";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            Data.init(this);
            Theme.init(this);
        } catch (Throwable ignored) {
        }
        if (!Data.adminSessionActive()) {
            finish();
            return;
        }
        try {
            load();
            build();
        } catch (Throwable e) {
            Data.saveCrash(e);
            setContentView(Ui.text(this, "تعذر فتح السجل", 18f, Ui.GOLD));
        }
    }

    private void load() {
        try {
            appVersion = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable ignored) {
            appVersion = "";
        }
        String raw = "";
        try {
            raw = Data.readAsset("version_log.json");
        } catch (Throwable ignored) {
        }
        if (raw != null && raw.trim().length() > 0) {
            try {
                JSONObject root = new JSONObject(raw);
                JSONArray list = root.optJSONArray("entries");
                if (list != null) {
                    entries = list;
                }
            } catch (Throwable ignored) {
            }
        }
        jsonText = makeJson();
        readable = makeReadable();
    }

    private String stamp() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date());
    }

    private String makeJson() {
        try {
            JSONObject root = new JSONObject();
            root.put("app", "awrad");
            root.put("app_version", appVersion);
            root.put("saved_at", stamp());
            root.put("count", entries.length());
            root.put("entries", entries);
            return root.toString(2);
        } catch (Throwable e) {
            return "{}";
        }
    }

    private String makeReadable() {
        StringBuilder sb = new StringBuilder();
        sb.append("سجل الأوراد — ").append(entries.length()).append(" بند")
                .append(" — اتحفظ ").append(stamp()).append('\n');
        sb.append("النسخة اللي على التليفون: ").append(appVersion).append('\n');
        sb.append("========================================\n");
        Map<String, List<JSONObject>> groups = groups();
        for (Map.Entry<String, List<JSONObject>> g : groups.entrySet()) {
            sb.append('\n').append("إصدار ").append(g.getKey())
                    .append(" — ").append(g.getValue().size()).append(" بند\n");
            for (JSONObject e : g.getValue()) {
                sb.append("[").append(e.optString("type", "")).append("] ")
                        .append(e.optString("date", "")).append(" — ")
                        .append(e.optString("text", "")).append('\n');
                sb.append("    المصدر: ").append(e.optString("source", ""))
                        .append("   |   الحالة: ").append(e.optString("status", ""))
                        .append('\n');
            }
        }
        return sb.toString();
    }

    /** الإصدارات من الأحدث للأقدم، وكل بند بيفضل في مكانه جوه إصداره. */
    private Map<String, List<JSONObject>> groups() {
        List<String> order = new ArrayList<String>();
        Map<String, List<JSONObject>> out = new LinkedHashMap<String, List<JSONObject>>();
        for (int i = 0; i < entries.length(); i++) {
            JSONObject e = entries.optJSONObject(i);
            if (e == null) {
                continue;
            }
            String v = e.optString("version", "").trim();
            if (v.length() == 0) {
                v = "—";
            }
            List<JSONObject> l = out.get(v);
            if (l == null) {
                l = new ArrayList<JSONObject>();
                out.put(v, l);
                order.add(v);
            }
            l.add(e);
        }
        // الأحدث الأول: ترتيب تنازلي على نص الإصدار (2.00 قبل 1.498 قبل —)
        Map<String, List<JSONObject>> sorted = new LinkedHashMap<String, List<JSONObject>>();
        java.util.Collections.sort(order, new java.util.Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return b.compareTo(a);
            }
        });
        for (String v : order) {
            sorted.put(v, out.get(v));
        }
        return sorted;
    }

    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF131313);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 10));
        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_chev_left);
        back.setColorFilter(Ui.TEXT_LIGHT);
        back.setScaleType(ImageView.ScaleType.CENTER);
        back.setRotation(180f);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        TextView title = Ui.text(this, "سجل الإصدارات", 20f, Ui.TEXT_LIGHT);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMargins(Ui.dp(this, 10), 0, 0, 0);
        bar.addView(title, tlp);
        column.addView(bar);

        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 26));
        scroll.addView(box);
        column.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView summary = Ui.text(this, entries.length() + " بند — كل بند بنوعه وتاريخه ومصدره وحالته",
                13f, Ui.TEXT_DIM);
        box.addView(summary);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        buttons.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        buttons.addView(button("حفظ JSON", REQ_JSON, "application/json", "awrad-log-" + stamp() + ".json"));
        buttons.addView(button("حفظ نص مقروء", REQ_TXT, "text/plain", "awrad-log-" + stamp() + ".txt"));
        box.addView(buttons);

        for (Map.Entry<String, List<JSONObject>> g : groups().entrySet()) {
            TextView head = Ui.text(this, "إصدار " + g.getKey() + " — " + g.getValue().size() + " بند",
                    15f, Ui.GOLD);
            head.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            head.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 6));
            box.addView(head);
            for (JSONObject e : g.getValue()) {
                box.addView(card(e));
            }
        }
    }

    private TextView button(final String label, final int req, final String mime, final String name) {
        TextView b = Ui.text(this, label, 14f, Ui.TEXT_LIGHT);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Ui.dp(this, 14));
        bg.setColor(0xFF1E1F21);
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, Ui.dp(this, 8), 0);
        b.setLayoutParams(lp);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType(mime);
                i.putExtra(Intent.EXTRA_TITLE, name);
                try {
                    startActivityForResult(i, req);
                } catch (Throwable e) {
                    Toast.makeText(VersionLogActivity.this, "الجهاز مش بيدعم التنزيل ده",
                            Toast.LENGTH_LONG).show();
                }
            }
        });
        return b;
    }

    private View card(JSONObject e) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        c.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Ui.dp(this, 18));
        bg.setColor(0xFF1E1F21);
        c.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, Ui.dp(this, 8));
        c.setLayoutParams(lp);

        TextView top = Ui.text(this, e.optString("type", "") + "  ·  " + e.optString("date", ""),
                12.5f, Ui.GOLD);
        c.addView(top);
        TextView body = Ui.text(this, e.optString("text", ""), 15f, Ui.TEXT_LIGHT);
        body.setTypeface(Data.typeface());
        body.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        c.addView(body);
        String status = e.optString("status", "");
        int color = Ui.TEXT_DIM;
        if (status.startsWith("اتعمل") || status.startsWith("خلص")) {
            color = Ui.EMERALD;
        } else if (status.contains("لسه") || status.contains("موقوف") || status.contains("وقع")
                || status.contains("اتنسي")) {
            color = Ui.GOLD;
        }
        TextView foot = Ui.text(this, "المصدر: " + e.optString("source", "")
                + "   |   الحالة: " + status, 12.5f, color);
        c.addView(foot);
        return c;
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if ((req != REQ_JSON && req != REQ_TXT) || res != RESULT_OK || data == null
                || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        try {
            String body = req == REQ_JSON ? jsonText : readable;
            OutputStream out = getContentResolver().openOutputStream(uri);
            if (out == null) {
                Toast.makeText(this, "تعذر الكتابة", Toast.LENGTH_LONG).show();
                return;
            }
            out.write(body.getBytes("UTF-8"));
            out.flush();
            out.close();
            Toast.makeText(this, "تم حفظ السجل", Toast.LENGTH_LONG).show();
        } catch (Throwable e) {
            Toast.makeText(this, "تعذر حفظ السجل", Toast.LENGTH_LONG).show();
        }
    }
}
