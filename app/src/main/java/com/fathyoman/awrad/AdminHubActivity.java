package com.fathyoman.awrad;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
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

/** Dedicated admin center page: every admin tool in one flat card, opened from the
 *  single admin entry in Settings (Fathy, 29604415). */
public class AdminHubActivity extends Activity {

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Data.init(this);
        Theme.init(this);
        if (!Data.adminSessionActive()) {
            finish();
            return;
        }
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF131313);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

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
        TextView title = Ui.text(this, "مركز المشرف", 20f, Ui.TEXT_LIGHT);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams tlp0 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp0.setMargins(Ui.dp(this, 10), 0, 0, 0);
        bar.addView(title, tlp0);
        column.addView(bar);

        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 26));
        scroll.addView(box);
        column.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Ui.dp(this, 22));
        bg.setColor(0xFF1E1F21);
        card.setBackground(bg);
        card.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        box.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        add(card, R.drawable.ic_shield, "شاشة المشرف", "تعديل الصفحات والتحديثات", AdminActivity.class);
        add(card, R.drawable.ic_gear, "مركز التحكم", "الإحصائيات والأدوات العامة", CenterActivity.class);
        add(card, R.drawable.ic_scroll_down, "النشر للمستخدمين", "ارفع تعديلاتك لتصل كل التطبيقات", PublishActivity.class);
        add(card, R.drawable.ic_sort, "إدارة الأقسام والقوائم", "إخفاء وإعادة تسمية وترتيب", MenuAdminActivity.class);
        add(card, R.drawable.ic_search, "بحث وفحص ومعاينة", "بحث، تقارير، معاينة، نسخة كاملة، رجوع لنقطة", AdminAuditActivity.class);
        add(card, R.drawable.ic_forward, "بلاغات ومقترحات", "ما يرسله المستخدمون من داخل التطبيق", FeedbackActivity.class);
        add(card, R.drawable.ic_history, "سجل المشرف والتشخيص", "سجل العمليات وآخر الأخطاء", LogActivity.class);
        add(card, R.drawable.ic_scroll_down, "محتوى الصفحات", "النسخة المنزّلة، فحص القناة، الرجوع للأصول", ContentAdminActivity.class);

        LinearLayout pwRow = row(card, R.drawable.ic_shield, "كلمة سر المشرف",
                Data.DEFAULT_PASSWORD.equals(Data.password()) ? "الافتراضية 1234 — غيّرها" : "مضبوطة");
        pwRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final android.widget.EditText et = new android.widget.EditText(AdminHubActivity.this);
                et.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
                et.setGravity(Gravity.CENTER);
                new ImgBuilder(AdminHubActivity.this)
                        .setTitle("كلمة سر المشرف")
                        .setMessage("تُطلب عند فتح وضع المشرف. أربع حروف على الأقل.")
                        .setView(et)
                        .setPositiveButton("حفظ", new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface d, int w) {
                                String p = et.getText().toString().trim();
                                if (p.length() < 4) {
                                    Toast.makeText(AdminHubActivity.this, "أربع حروف على الأقل", Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                Data.setPassword(p);
                                Toast.makeText(AdminHubActivity.this, "اتحفظت كلمة سر المشرف", Toast.LENGTH_SHORT).show();
                                recreate();
                            }
                        })
                        .setNegativeButton("إلغاء", null)
                        .show();
            }
        });
        LinearLayout devRow = row(card, R.drawable.ic_shield, "كلمة سر وضع المطور",
                DevMode.noPassword(this) ? "مش مضبوطة — وضع المطور مقفول" : "مضبوطة");
        devRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final android.widget.EditText et = new android.widget.EditText(AdminHubActivity.this);
                et.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
                et.setGravity(Gravity.CENTER);
                new ImgBuilder(AdminHubActivity.this)
                        .setTitle("كلمة سر وضع المطور")
                        .setMessage("هي اللي تفتح وضع المطور، بدل الكلمة المبنية في النسخة.")
                        .setView(et)
                        .setPositiveButton("حفظ", new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface d, int w) {
                                String p = et.getText().toString().trim();
                                if (p.length() < 4) {
                                    Toast.makeText(AdminHubActivity.this, "أربع حروف على الأقل", Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                DevMode.setPassword(AdminHubActivity.this, p);
                                Toast.makeText(AdminHubActivity.this, "اتحفظت كلمة سر وضع المطور", Toast.LENGTH_SHORT).show();
                                recreate();
                            }
                        })
                        .setNegativeButton("إلغاء", null)
                        .show();
            }
        });
        final boolean fdOn = Data.finalDelete();
        LinearLayout fdRow = row(card, R.drawable.ic_close, "حذف نهائي",
                fdOn ? "شغّال: المحذوف مابيرجعش" : "مقفول: المحذوف يرجع بالتراجع");
        fdRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new ImgBuilder(AdminHubActivity.this)
                        .setTitle(Data.finalDelete() ? "إلغاء الحذف النهائي" : "تشغيل الحذف النهائي")
                        .setMessage("لما يكون شغّال، حذف أي صف بيشيل صفحته ومابيسيبش نقطة تراجع ترجّعه.")
                        .setPositiveButton("تمام", new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface d, int w) {
                                Data.setFinalDelete(!Data.finalDelete());
                                recreate();
                            }
                        })
                        .setNegativeButton("إلغاء", null)
                        .show();
            }
        });
        LinearLayout shr = row(card, R.drawable.ic_forward, "مشاركة التطبيق", "آخر نسخة منشورة عبر المشاركة، بلا توكنات");
        shr.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                UpdatePub.shareApk(AdminHubActivity.this);
            }
        });
        LinearLayout exit = row(card, R.drawable.ic_close, "إنهاء وضع المشرف", null);
        exit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Data.endAdminSession();
                Toast.makeText(AdminHubActivity.this, "انتهى وضع المشرف", Toast.LENGTH_SHORT).show();
                finish();
            }
        });

        FrameLayout frame = new FrameLayout(this);
        frame.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(frame);
    }

    private void add(LinearLayout card, int icon, String t, String s, final Class<?> target) {
        LinearLayout r = row(card, icon, t, s);
        ImageView ch = new ImageView(this);
        ch.setImageResource(R.drawable.ic_chev_left);
        ch.setColorFilter(Ui.TEXT_DIM);
        r.addView(ch, new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(AdminHubActivity.this, target));
            }
        });
        View d = new View(this);
        d.setBackgroundColor(0x10FFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.setMargins(Ui.dp(this, 52), 0, Ui.dp(this, 16), 0);
        card.addView(d, lp);
    }

    private LinearLayout row(LinearLayout card, int iconRes, String title, String sub) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 13), Ui.dp(this, 16), Ui.dp(this, 13));
        ImageView ic = new ImageView(this);
        ic.setImageResource(iconRes);
        ic.setColorFilter(0xFF8AB4F8);
        row.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        LinearLayout rt = new LinearLayout(this);
        rt.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(this, title, 16f, Ui.TEXT_LIGHT);
        t.setTypeface(Data.typeface());
        rt.addView(t);
        if (sub != null) {
            TextView st = Ui.text(this, sub, 12.5f, Ui.TEXT_DIM);
            st.setTypeface(Data.typeface());
            rt.addView(st);
        }
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rlp.setMargins(Ui.dp(this, 14), 0, Ui.dp(this, 10), 0);
        row.addView(rt, rlp);
        card.addView(row);
        return row;
    }
}
