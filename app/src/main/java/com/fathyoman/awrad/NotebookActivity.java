package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/**
 * شاشة المفكرة: صفحة «مفكرتي» التي أرسلها فتحي (42581194 / 42582071) داخل WebView.
 * ملاحظاتها تُحفظ في IndexedDB الخاص بالتطبيق (تبقى بعد إعادة التشغيل)، وتُستورد
 * ملاحظات المفكرة القديمة إليها مرة واحدة عبر الجسر أدناه. قفل الرقم السري القديم
 * ما زال يحمي الشاشة قبل فتح الصفحة.
 */
public class NotebookActivity extends Activity {

    private LinearLayout box;
    private boolean unlocked;
    private WebView web;
    private String pendingExport;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            Data.init(this);
            Extras.init(this);
            Theme.init(this);
            unlocked = !Notebook.hasPin();
            build();
        } catch (Throwable e) {
            Data.saveCrash(e);
            setContentView(Ui.text(this, "تعذر فتح المفكرة", 18f, Ui.GOLD));
        }
    }

    private Drawable nbBg() {
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0D3B33, 0xFF0A2A26, 0xFF12352C});
        GradientDrawable glow1 = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0x332DD4BF, 0x00000000});
        GradientDrawable glow2 = new GradientDrawable(GradientDrawable.Orientation.BR_TL,
                new int[]{0x2AE3B04B, 0x00000000});
        return new LayerDrawable(new Drawable[]{base, glow1, glow2});
    }

    private GradientDrawable nbGold() {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xF22A8F86, 0xF20B3D3A});
        d.setCornerRadius(Ui.dp(this, 20));
        d.setStroke(Ui.dp(this, 1), 0xCCE6C36A);
        return d;
    }

    private void build() {
        FrameLayout root = new FrameLayout(this);
        Theme.apply(root);
        root.setBackground(nbBg());

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        column.addView(header());

        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 14);
        box.setPadding(pad, Ui.dp(this, 4), pad, Ui.dp(this, 24));
        column.addView(box, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        StarFab.attach(this, root);

        if (!unlocked) {
            showLock();
        } else {
            showWeb();
        }
    }

    private View header() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Ui.dp(this, 14);
        bar.setPadding(pad, Ui.dp(this, 12), pad, Ui.dp(this, 6));

        TextView t = Ui.text(this, "مفكرتي", 22f, 0xFFF3DC9A);
        t.setTypeface(Data.typeface());
        bar.addView(t, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (unlocked && Notebook.hasPin()) {
            TextView lock = Ui.chip(this, "قفل", 0);
            lock.setBackground(nbGold());
            lock.setTextColor(0xFFF3DC9A);
            lock.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    unlocked = false;
                    build();
                }
            });
            bar.addView(lock);
        }
        return bar;
    }

    // ------------------------------------------------------------------ lock

    private void showLock() {
        web = null;
        box.removeAllViews();
        int pd = Ui.dp(this, 14);
        box.setPadding(pd, Ui.dp(this, 4), pd, Ui.dp(this, 24));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        GradientDrawable cardBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xF2144438, 0xF20B2823});
        cardBg.setCornerRadius(Ui.dp(this, 18));
        cardBg.setStroke(Ui.dp(this, 1), 0x73E6C36A);
        card.setBackground(cardBg);
        int pad = Ui.dp(this, 24);
        card.setPadding(pad, pad, pad, pad);

        card.addView(Ui.icon(this, R.drawable.ic_shield_lock, 48));
        TextView t = Ui.text(this, "المفكرة مقفلة", 18f, 0xFFF3DC9A);
        t.setTypeface(Data.typeface());
        t.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        card.addView(t);

        final EditText pin = new EditText(this);
        pin.setHint("الرقم السري");
        pin.setHintTextColor(Theme.textDim());
        pin.setTextColor(Theme.text());
        pin.setGravity(Gravity.CENTER);
        pin.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        card.addView(pin, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView open = Ui.chip(this, "فتح", 0);
        open.setBackground(nbGold());
        open.setTextColor(0xFFF3DC9A);
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Notebook.checkPin(pin.getText().toString())) {
                    unlocked = true;
                    build();
                } else {
                    Toast.makeText(NotebookActivity.this, "رقم غير صحيح",
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 14), 0, 0);
        card.addView(open, lp);

        TextView setPin = Ui.chip(this, Notebook.hasPin() ? "تغيير الرقم السري" : "ضبط رقم سري", 0);
        setPin.setBackground(nbGold());
        setPin.setTextColor(0xFFF3DC9A);
        setPin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pinDialog();
            }
        });
        card.addView(setPin, lp);

        LinearLayout.LayoutParams outer = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        outer.setMargins(0, Ui.dp(this, 40), 0, 0);
        box.addView(card, outer);
    }

    private void pinDialog() {
        final EditText pin = new EditText(this);
        pin.setHint(Notebook.hasPin() ? "رقم سري جديد" : "اختر رقمًا سريًا");
        pin.setHintTextColor(Theme.textDim());
        pin.setTextColor(Theme.text());
        pin.setGravity(Gravity.CENTER);
        pin.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD);

        ImgBuilder b = new ImgBuilder(this)
                .setTitle("الرقم السري للمفكرة")
                .setMessage("يُحفظ الرقم مشفّرًا (هاش) ولا يمكن استرجاعه؛ من ينساه لن يستطيع فتح المفكرة.")
                .setView(pin)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String p = pin.getText().toString().trim();
                        if (p.length() < 4) {
                            Toast.makeText(NotebookActivity.this,
                                    "أربعة أرقام على الأقل", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        Notebook.setPin(p);
                        Toast.makeText(NotebookActivity.this, "ضُبط الرقم السري",
                                Toast.LENGTH_SHORT).show();
                        build();
                    }
                })
                .setNegativeButton("إلغاء", null);
        if (Notebook.hasPin()) {
            b.setNeutralButton("إزالة القفل", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int w) {
                    Notebook.clearPin();
                    Toast.makeText(NotebookActivity.this, "أُزيل القفل",
                            Toast.LENGTH_SHORT).show();
                    build();
                }
            });
        }
        b.show();
    }

    // ------------------------------------------------------------------ web page

    private void showWeb() {
        box.removeAllViews();
        // 42843305: الصفحة تملأ الشاشة — بلا حواف خارجية حول محرر المفكرة
        box.setPadding(0, 0, 0, 0);
        WebView w = new WebView(this);
        web = w;
        android.webkit.WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setTextZoom(100);
        s.setDomStorageEnabled(true); // IndexedDB: تبقى الملاحظات بعد إغلاق التطبيق
        w.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return WebContent.intercept(r);
            }
        });
        w.addJavascriptInterface(new NbBridge(), "AwNB");
        w.loadUrl("file:///android_asset/tools/mufakkira.html");
        box.addView(w, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
    }

    /** المدقق الإملائي من قائمة النجمة داخل صفحة المفكرة: يعدّل الحقول فعليًا ثم تُحفظ. */
    void runSpellCheck() {
        if (web == null) {
            Toast.makeText(this, "افتح المفكرة أولًا", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            String js = Data.readAsset("tools/spell_page.js");
            web.evaluateJavascript(js + "\n;try{awSpellPage()}catch(e){}", null);
        } catch (Throwable e) {
            Data.log("spell-nb: " + e);
            Toast.makeText(this, "تعذر تشغيل المدقق", Toast.LENGTH_SHORT).show();
        }
    }

    /** جسر الاستيراد لمرة واحدة: يعيد ملاحظات المفكرة القديمة كما هي مخزنة. */
    private class NbBridge {
        @JavascriptInterface
        public String oldNotes() {
            try {
                JSONArray out = new JSONArray();
                List<JSONObject> all = Notebook.notes();
                for (JSONObject n : all) {
                    out.put(n);
                }
                return out.toString();
            } catch (Throwable e) {
                return "[]";
            }
        }

        /** تصدير المفكرة كلها كملف نصي UTF-8 يختار مكانه المستخدم (مثل المفكرة القديمة). */
        @JavascriptInterface
        public void exportText(final String text) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    pendingExport = text;
                    try {
                        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        i.setType("text/plain");
                        i.putExtra(Intent.EXTRA_TITLE, "مفكرتي.txt");
                        startActivityForResult(i, 4417);
                    } catch (Throwable e) {
                        pendingExport = null;
                        Toast.makeText(NotebookActivity.this, "تعذر التصدير",
                                Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }

        /** خواطر المفكرة السابقة: شاشة الخواطر القديمة في مركز الأدوات. */
        @JavascriptInterface
        public void openJournal() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Intent i = new Intent(NotebookActivity.this, ToolsActivity.class);
                        i.putExtra(ToolsActivity.EXTRA_JS, "awOpenTool('awShowJournal')");
                        startActivity(i);
                    } catch (Throwable ignored) {
                    }
                }
            });
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 4417) {
            return;
        }
        String text = pendingExport;
        pendingExport = null;
        if (res != RESULT_OK || data == null || data.getData() == null || text == null) {
            return;
        }
        try {
            java.io.OutputStream os = getContentResolver().openOutputStream(data.getData());
            os.write(text.getBytes("UTF-8"));
            os.close();
            Toast.makeText(this, "تم تصدير المفكرة", Toast.LENGTH_SHORT).show();
        } catch (Throwable e) {
            Toast.makeText(this, "تعذر حفظ الملف", Toast.LENGTH_SHORT).show();
        }
    }
    @Override
    protected void onDestroy() {
        try {
            if (web != null) {
                web.stopLoading();
                web.loadUrl("about:blank");
                web.destroy();
                web = null;
            }
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

}
