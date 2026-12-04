package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.view.Gravity;
import android.webkit.ValueCallback;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONTokener;

import java.io.File;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.Date;

/** 1.413: تشخيص الصفحة الحالية من قائمة النجمة. محلي بالكامل، يُنسخ بزر. */
final class Diag {
    private static final ArrayDeque<String> JSERR = new ArrayDeque<>();
    private static final int MAX = 30;

    static void jsError(String msg, String src, int line) {
        try {
            synchronized (JSERR) {
                String s = new Date().toString().substring(11, 19) + "  " + msg + "  @" + shortSrc(src) + ":" + line;
                if (s.length() > 300) {
                    s = s.substring(0, 300);
                }
                JSERR.addFirst(s);
                while (JSERR.size() > MAX) {
                    JSERR.removeLast();
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static String shortSrc(String src) {
        if (src == null) {
            return "";
        }
        int i = src.lastIndexOf('/');
        return i >= 0 ? src.substring(i + 1) : src;
    }

    private static String pageHash(Activity a) {
        try {
            File base = ContentChannel.base(a.getFilesDir());
            InputStream in;
            String where;
            if (ContentChannel.usable(base)) {
                File f = new File(base, "tools/index.html");
                in = new java.io.FileInputStream(f);
                where = "محتوى منزّل";
            } else {
                in = a.getAssets().open("tools/index.html");
                where = "داخل الـAPK";
            }
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
            in.close();
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) {
                sb.append(String.format("%02x", b));
            }
            return sb.substring(0, 12) + " (" + where + ")";
        } catch (Throwable t) {
            return "غير متاح: " + t.getClass().getSimpleName();
        }
    }

    private static String head(Activity a) {
        StringBuilder b = new StringBuilder();
        b.append("الصفحة: ").append(a.getClass().getSimpleName()).append('\n');
        b.append("إصدار التطبيق: ").append(Update.currentVersionName(a)).append(" (").append(Update.currentVersionCode(a)).append(")\n");
        b.append("نسخة المحتوى المطبّقة: ").append(Data.appliedContentVersion()).append('\n');
        try {
            File base = ContentChannel.base(a.getFilesDir());
            b.append("محتوى منزّل صالح: ").append(ContentChannel.usable(base)).append(" نسخة ").append(ContentChannel.version(base)).append('\n');
        } catch (Throwable ignored) {
        }
        b.append("هاش صفحة الأدوات: ").append(pageHash(a)).append('\n');
        b.append("وضع المشرف: ").append(Data.adminSessionActive()).append('\n');
        return b.toString();
    }

    private static String errors() {
        StringBuilder b = new StringBuilder();
        synchronized (JSERR) {
            b.append("أخطاء JS الأخيرة (").append(JSERR.size()).append("):\n");
            if (JSERR.isEmpty()) {
                b.append("  لا يوجد\n");
            }
            for (String s : JSERR) {
                b.append("  ").append(s).append('\n');
            }
        }
        return b.toString();
    }

    private static final String JS = "(function(){try{var o={href:location.href.slice(0,120),title:document.title};"
            + "o.currentSectionId=(typeof currentSectionId!=='undefined')?currentSectionId:null;"
            + "var vis=function(e){var r=e.getBoundingClientRect();return r.width>0&&r.height>0&&r.bottom>0&&r.top<innerHeight};"
            + "o.openViews=[].slice.call(document.querySelectorAll('[id$=\"View\"],[id$=\"Page\"]')).filter(function(e){return e.offsetParent!==null}).map(function(e){return e.id}).slice(0,20);"
            + "o.visible=[].slice.call(document.querySelectorAll('[id]')).filter(vis).slice(0,40).map(function(e){var r=e.getBoundingClientRect();return e.id+' <'+e.tagName.toLowerCase()+'> '+Math.round(r.width)+'x'+Math.round(r.height)+(e.disabled?' disabled':'')});"
            + "var f=document.getElementById('wirdFrame');try{var d=f&&f.contentDocument;if(d){o.wird={cards:d.querySelectorAll('.card').length,done:d.querySelectorAll('.card.done').length,editingBoxes:d.querySelectorAll('.aw-text-edit').length}}}catch(e){o.wird='n/a'}"
            + "return JSON.stringify(o,null,1)}catch(e){return 'js diag error: '+e}})()";

    static void show(final Activity a) {
        final String top = head(a);
        final String errs = errors();
        if (a instanceof ToolsActivity) {
            final boolean[] done = {false};
            ToolsActivity.runWebCb(JS, new ValueCallback<String>() {
                @Override
                public void onReceiveValue(String v) {
                    if (done[0]) {
                        return;
                    }
                    done[0] = true;
                    String s;
                    try {
                        Object o = new JSONTokener(v).nextValue();
                        s = String.valueOf(o);
                    } catch (Throwable t) {
                        s = String.valueOf(v);
                    }
                    dialog(a, top + "\n" + errs + "\nحالة الصفحة الظاهرة:\n" + s);
                }
            });
            a.getWindow().getDecorView().postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (!done[0]) {
                        done[0] = true;
                        dialog(a, top + "\n" + errs + "\n(الصفحة لم تردّ على فحص العناصر)");
                    }
                }
            }, 2500);
        } else {
            dialog(a, top + "\n" + errs);
        }
    }

    private static void dialog(final Activity a, final String text) {
        if (a.isFinishing()) {
            return;
        }
        TextView tv = new TextView(a);
        try{android.util.Log.i("AwDiag", text.replace('\n',' | '));}catch(Throwable ignored){}
        tv.setText(text);
        tv.setTextIsSelectable(true);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(11);
        tv.setGravity(Gravity.START);
        tv.setTextDirection(android.view.View.TEXT_DIRECTION_LTR);
        int p = Ui.dp(a, 12);
        tv.setPadding(p, p, p, p);
        ScrollView sv = new ScrollView(a);
        sv.addView(tv);
        new AlertDialog.Builder(a)
                .setTitle("تشخيص الصفحة")
                .setView(sv)
                .setPositiveButton("نسخ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(ClipData.newPlainText("diag", text));
                        Toast.makeText(a, "تم النسخ", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("إغلاق", null)
                .show();
    }
}
