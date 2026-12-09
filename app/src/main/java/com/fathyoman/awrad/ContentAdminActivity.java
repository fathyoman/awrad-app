package com.fathyoman.awrad;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;

/**
 * شاشة المشرف: تشخيص الصفحات (كل صفحة عندها مشكلة في سطر، والدوس عليه بيفتحها)، وحالة محتوى
 * الصفحات المنزّل، وفحص القناة الآن، والرجوع للأصول.
 * 2.01 (Fathy 81926932 + 81942485): الشاشة بقت تشخيص فعلي بدل عنوان وزرّين — القايمة كلها من
 * Data.pageDiagnostics() وبتتقرأ من الملفات نفسها زي باقي الشاشة.
 * محتاجة بناء + مراجعة صورة قبل أي نشر: اتكتبت بلا compile وبلا فحص بصري.
 */
public class ContentAdminActivity extends Activity {

    private TextView body;
    private TextView issuesHead;
    private LinearLayout issues;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sc = new ScrollView(this);
        sc.setBackgroundColor(0xFF121315);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = Ui.dp(this, 18);
        box.setPadding(p, p, p, p);
        sc.addView(box, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        TextView t = new TextView(this);
        t.setText("محتوى الصفحات");
        t.setTextColor(0xFFF2F2F2);
        t.setTextSize(20);
        box.addView(t);

        issuesHead = new TextView(this);
        issuesHead.setTextColor(0xFFE0B64A);
        issuesHead.setTextSize(15);
        issuesHead.setTypeface(Typeface.DEFAULT_BOLD);
        issuesHead.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 2));
        box.addView(issuesHead);

        issues = new LinearLayout(this);
        issues.setOrientation(LinearLayout.VERTICAL);
        issues.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.addView(issues);

        body = new TextView(this);
        body.setTextColor(0xFFB9BCC2);
        body.setTextSize(13);
        body.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 12));
        body.setTextIsSelectable(true);
        box.addView(body);

        Button check = new Button(this);
        check.setText("افحص القناة الآن");
        check.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Toast.makeText(ContentAdminActivity.this, "جاري الفحص…", Toast.LENGTH_SHORT).show();
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            ContentUpdater.check(ContentAdminActivity.this, true);
                        } catch (Throwable ignored) {
                        }
                        new Handler(Looper.getMainLooper()).post(new Runnable() {
                            @Override
                            public void run() {
                                refresh();
                            }
                        });
                    }
                }).start();
            }
        });
        box.addView(check);

        Button wipe = new Button(this);
        wipe.setText("امسح المحتوى وارجع للأصول");
        wipe.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ContentChannel.wipe(getFilesDir());
                Data.setAppliedContentVersion(0);
                refresh();
                Toast.makeText(ContentAdminActivity.this, "رجع للأصول داخل الـAPK", Toast.LENGTH_SHORT).show();
            }
        });
        box.addView(wipe);

        setContentView(sc);
        refresh();
    }

    private void refresh() {
        refreshIssues();
        StringBuilder s = new StringBuilder();
        File dir = getFilesDir();
        File base = ContentChannel.base(dir);
        File prev = ContentChannel.prev(base);
        s.append("نسخة المحتوى المثبتة: ").append(ContentChannel.version(base)).append('\n');
        s.append("contentVersion في الإعدادات: ").append(Data.appliedContentVersion()).append('\n');
        s.append("نسخة الـAPK عند التثبيت: ").append(Data.contentBase())
                .append("   نسخة الـAPK الآن: ").append(Update.currentVersionCode(this)).append('\n');
        s.append("المسار الذي يُحمّل الآن: ").append(ContentChannel.indexUrl(base)).append('\n');
        s.append("بصمة tools/index.html في المحتوى: ")
                .append(shortSha(ContentChannel.sha256(ContentChannel.indexFile(base)))).append('\n');
        s.append("نسخة احتياطية سابقة (content.prev): ")
                .append(prev.isDirectory() ? shortSha(ContentChannel.sha256(ContentChannel.indexFile(prev))) : "لا توجد")
                .append('\n');
        s.append("مجلد المحتوى: ").append(base.isDirectory() ? base.getAbsolutePath() : "غير موجود").append('\n');
        s.append("صالح للاستخدام: ").append(ContentChannel.usable(base) ? "نعم" : "لا (أصول)").append('\n');
        s.append("آخر فحص للقناة: ").append(ContentUpdater.lastCheckLabel(ContentAdminActivity.this)).append('\n');
        body.setText(s.toString());
    }

    /**
     * قايمة المشاكل: عنوان لكل نوع، وتحته سطر لكل صفحة — «الاسم — المشكلة». الدوس على سطر
     * صفحتها موجودة بيفتحها؛ سطر صف بيشاور على صفحة مش موجودة أو عنوان بلا صفحة بيتكتب رمادي
     * ومش بيفتح حاجة.
     */
    private void refreshIssues() {
        issues.removeAllViews();
        JSONArray list = Data.pageDiagnostics();
        int pages = Data.pageIds().length();
        issuesHead.setText(list.length() == 0
                ? "مشاكل الصفحات: مفيش مشكلة في " + pages + " صفحة"
                : "مشاكل الصفحات: " + list.length() + " في " + pages + " صفحة");
        String lastKind = "";
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String kind = o.optString("kind");
            if (!kind.equals(lastKind)) {
                lastKind = kind;
                TextView h = new TextView(this);
                h.setText(Data.diagKindLabel(kind));
                h.setTextColor(0xFFE0B64A);
                h.setTextSize(14);
                h.setTypeface(Typeface.DEFAULT_BOLD);
                h.setGravity(Gravity.RIGHT);
                h.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
                issues.addView(h);
            }
            final String page = o.optString("page");
            final boolean open = o.optBoolean("open", false);
            TextView row = new TextView(this);
            row.setText((open ? "› " : "• ") + o.optString("label") + " — " + o.optString("note"));
            row.setTextColor(open ? 0xFFE8EAEE : 0xFF9AA0A8);
            row.setTextSize(13);
            row.setGravity(Gravity.RIGHT);
            row.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 7));
            if (open) {
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Intent i = new Intent(ContentAdminActivity.this, PageActivity.class);
                        i.putExtra("page", page);
                        startActivity(i);
                    }
                });
            }
            issues.addView(row);
        }
    }

    private static String shortSha(String h) {
        if (h == null || h.length() == 0) {
            return "missing";
        }
        return h.length() > 16 ? h.substring(0, 16) + "…" : h;
    }
}
