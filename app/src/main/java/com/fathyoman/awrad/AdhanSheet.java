package com.fathyoman.awrad;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** In-app adhan voices: download on demand, preview, pick. Emerald and gold, all code-drawn. */
final class AdhanSheet {
    // Source: archive.org item "adhan.notifications" (Public Domain Mark 1.0 per the item metadata).
    static final String BASE = "https://archive.org/download/adhan.notifications/";
    static final String[][] VOICES = {
            {"qatami", "ناصر القطامي", "Nasser_al_Qatami_Adhan.mp3", "هادئ ومؤثر", "0"},
            {"imadi", "أحمد العمادي", "Ahmed_al_Imadi_Adhan.mp3", "صوت دافئ", "0"},
            {"hamathani", "ماجد الحمذاني", "Majed_al_Hamathani_Adhan.mp3", "صوت رخيم", "0"},
            {"slimane", "مختار حاج سليمان", "Mokhtar_Hadj_Slimane_Adhan.mp3", "صوت خاشع", "0"},
            {"afasy", "مشاري العفاسي (للفجر)", "Mishary_Rashid_al_Afasy_Fajr_Adhan.mp3", "أذان الفجر", "1"},
    };

    private static final int GOLD = 0xFFE0B84A;
    private final Activity a;
    private final boolean fajr;
    private final Runnable changed;
    private final Runnable pick;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Dialog dlg;
    private LinearLayout list;
    private MediaPlayer mp;
    private final java.util.HashSet<String> busy = new java.util.HashSet<String>();
    private String playing = "";

    AdhanSheet(Activity a, boolean fajr, Runnable changed, Runnable pickOwn) {
        this.a = a;
        this.fajr = fajr;
        this.changed = changed;
        this.pick = pickOwn;
    }

    static File file(Context c, String name) {
        File d = new File(c.getFilesDir(), "adhan");
        d.mkdirs();
        return new File(d, name);
    }

    /** "", "ok" or "short": a file below the size floor is a broken download, not a missing one. */
    static String state(Context c, String id) {
        for (String[] v : VOICES) {
            if (v[0].equals(id)) {
                File f = file(c, v[2]);
                if (!f.exists()) {
                    return "";
                }
                return f.length() > 50000 ? "ok" : "short";
            }
        }
        return "";
    }

    static String uriOf(Context c, String id) {
        for (String[] v : VOICES) {
            if (v[0].equals(id)) {
                File f = file(c, v[2]);
                if (f.exists() && f.length() > 50000) {
                    return android.net.Uri.fromFile(f).toString();
                }
            }
        }
        return "";
    }

    private int dp(float v) {
        return Ui.dp(a, v);
    }

    private GradientDrawable rr(int fill, int stroke, int sw, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(r));
        if (sw > 0) {
            g.setStroke(dp(sw), stroke);
        }
        return g;
    }

    private String curId() {
        return PrayerAlerts.sp(a).getString(fajr ? "adhan_v_fajr" : "adhan_v", "");
    }

    private boolean ownSet() {
        return PrayerAlerts.sp(a).getString(fajr ? "adhan_fajr" : "adhan", "").length() > 0;
    }

    void show() {
        dlg = new Dialog(a);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(18), dp(18), dp(18), dp(14));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF0F5132, 0xFF0B3D2E});
        bg.setCornerRadius(dp(24));
        bg.setStroke(dp(1), 0x99E0B84A);
        box.setBackground(bg);
        TextView t = new TextView(a);
        t.setText(fajr ? "أذان الفجر" : "صوت الأذان");
        t.setTextColor(GOLD);
        t.setTextSize(19);
        t.setTypeface(t.getTypeface(), Typeface.BOLD);
        box.addView(t);
        TextView s = new TextView(a);
        s.setText("يُحمَّل الصوت عند اختياره، ثم يعمل بدون إنترنت");
        s.setTextColor(0xFF9FB8AC);
        s.setTextSize(12);
        s.setPadding(0, dp(2), 0, dp(6));
        box.addView(s);
        View line = new View(a);
        line.setBackgroundColor(0x55E0B84A);
        LinearLayout.LayoutParams l0 = new LinearLayout.LayoutParams(-1, dp(1));
        l0.bottomMargin = dp(10);
        box.addView(line, l0);
        list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(a);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        dlg.setContentView(box);
        dlg.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface d) {
                stop();
            }
        });
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(0));
            dlg.getWindow().setLayout((int) (a.getResources().getDisplayMetrics().widthPixels * 0.92f), -2);
        }
        render();
        dlg.show();
    }

    private void stop() {
        try {
            if (mp != null) {
                mp.release();
            }
        } catch (Throwable ignored) {
        }
        mp = null;
        playing = "";
    }

    private View card(String title, String sub, boolean sel, String btnText, View.OnClickListener btn, View.OnClickListener tap) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(12), dp(12), dp(12), dp(12));
        c.setBackground(rr(sel ? 0x33E0B84A : 0x22FFFFFF, sel ? GOLD : 0x33FFFFFF, sel ? 2 : 1, 16));
        View radio = new View(a);
        GradientDrawable rd = new GradientDrawable();
        rd.setShape(GradientDrawable.OVAL);
        rd.setColor(sel ? GOLD : 0);
        rd.setStroke(dp(2), sel ? GOLD : 0x88E0B84A);
        radio.setBackground(rd);
        c.addView(radio, new LinearLayout.LayoutParams(dp(20), dp(20)));
        LinearLayout tx = new LinearLayout(a);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView x = new TextView(a);
        x.setText(title);
        x.setTextColor(0xFFF5F0E1);
        x.setTextSize(16);
        tx.addView(x);
        if (sub != null && sub.length() > 0) {
            TextView y = new TextView(a);
            y.setText(sub);
            y.setTextColor(0xFF9FB8AC);
            y.setTextSize(12);
            tx.addView(y);
        }
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.leftMargin = dp(12);
        tl.rightMargin = dp(12);
        c.addView(tx, tl);
        if (btnText != null) {
            TextView b = new ImgText(a);
            b.setText(btnText);
            b.setTextColor(0xFF0B3D2E);
            b.setTextSize(13);
            b.setTypeface(b.getTypeface(), Typeface.BOLD);
            b.setGravity(Gravity.CENTER);
            b.setBackground(rr(GOLD, 0, 0, 20));
            b.setOnClickListener(btn);
            c.addView(b, new LinearLayout.LayoutParams(btnText.length() > 2 ? dp(64) : dp(40), dp(40)));
        }
        c.setOnClickListener(tap);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
        cl.bottomMargin = dp(8);
        c.setLayoutParams(cl);
        return c;
    }

    private void render() {
        list.removeAllViews();
        final String cur = curId();
        if (fajr) {
            boolean sel = cur.length() == 0 && !ownSet();
            list.addView(card("نفس الأذان العام", "يُستخدم الصوت المختار للصلوات", sel, null, null, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    PrayerAlerts.sp(a).edit().remove("adhan_v_fajr").remove("adhan_fajr").apply();
                    done();
                }
            }));
        }
        for (final String[] v : VOICES) {
            final String st = state(a, v[0]);
            final boolean ok = st.equals("ok");
            final boolean shortFile = st.equals("short");
            boolean sel = ok && cur.equals(v[0]) && !ownSet();
            boolean b = busy.contains(v[0]);
            String sub = v[3] + (ok ? "  \u2022  محمّل" : shortFile ? "  \u2022  الملف ناقص، نزّله تاني" : "");
            String btnText = b ? "..." : (ok ? (playing.equals(v[0]) ? "\u25A0" : "\u25B6") : shortFile ? "إصلاح" : "تحميل");
            final String id = v[0];
            View.OnClickListener act = new View.OnClickListener() {
                @Override
                public void onClick(View x) {
                    if (busy.contains(id)) {
                        return;
                    }
                    if (state(a, id).equals("ok")) {
                        togglePlay(id);
                    } else {
                        download(v, false);
                    }
                }
            };
            View.OnClickListener tap = new View.OnClickListener() {
                @Override
                public void onClick(View x) {
                    if (busy.contains(id)) {
                        return;
                    }
                    if (state(a, id).equals("ok")) {
                        choose(id);
                    } else {
                        download(v, true);
                    }
                }
            };
            list.addView(card(v[1], sub, sel, btnText, act, tap));
        }
        list.addView(card("ملف من جهازك", ownSet() ? "تم اختيار ملف خاص" : "اختياري", ownSet(), null, null, new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                stop();
                dlg.dismiss();
                pick.run();
            }
        }));
    }

    private void choose(String id) {
        PrayerAlerts.sp(a).edit().putString(fajr ? "adhan_v_fajr" : "adhan_v", id)
                .remove(fajr ? "adhan_fajr" : "adhan").apply();
        done();
    }

    private void done() {
        stop();
        dlg.dismiss();
        changed.run();
    }

    private void togglePlay(String id) {
        boolean same = playing.equals(id);
        stop();
        if (same) {
            render();
            return;
        }
        try {
            mp = new MediaPlayer();
            mp.setDataSource(a, android.net.Uri.parse(uriOf(a, id)));
            mp.prepare();
            mp.start();
            playing = id;
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer m) {
                    playing = "";
                    render();
                }
            });
        } catch (Throwable e) {
            Toast.makeText(a, "تعذّر تشغيل المعاينة", Toast.LENGTH_SHORT).show();
        }
        render();
    }

    private void download(final String[] v, final boolean thenChoose) {
        busy.add(v[0]);
        render();
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                File part = file(a, v[2] + ".part");
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(BASE + v[2]).openConnection();
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(30000);
                    c.setInstanceFollowRedirects(true);
                    InputStream in = c.getInputStream();
                    FileOutputStream out = new FileOutputStream(part);
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                    out.close();
                    in.close();
                    ok = part.length() > 50000 && part.renameTo(file(a, v[2]));
                } catch (Throwable e) {
                    ok = false;
                }
                if (!ok) {
                    part.delete();
                }
                final boolean fok = ok;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        busy.remove(v[0]);
                        if (!fok) {
                            Toast.makeText(a, "تعذّر التحميل، تحقق من الإنترنت", Toast.LENGTH_LONG).show();
                        }
                        if (dlg != null && dlg.isShowing()) {
                            if (fok && thenChoose) {
                                choose(v[0]);
                            } else {
                                render();
                            }
                        }
                    }
                });
            }
        }).start();
    }
}
