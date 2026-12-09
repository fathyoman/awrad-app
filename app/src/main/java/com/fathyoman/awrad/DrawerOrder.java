package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The order of the native drawer rows, chosen in Settings and kept across launches. */
final class DrawerOrder {
    private DrawerOrder() {
    }

    private static final int[] DEFAULT = {12, 0, 4, 6, 7, 9, 11, 13, 14}; // 10 أورادي أُزيلت (42698524)؛ 7 = بطاقة المصحف البيضاء باقية (42879887: أزال عنصر القائمة السفلي فقط)

    static String name(int k) {
        switch (k) {
            case 0: return "بحث";
            case 4: return "التسبيح";
            case 6: return "الصوتيات";
            case 7: return "القرآن الكريم";
            case 12: return "الأولياء";
            case 8: return "التقويم";
            case 9: return "المكتبة";
            case 10: return "أورادي";
            case 13: return "جهاد النفس";
            case 14: return "إرشاد";
            default: return "المفكرة";
        }
    }

    static int icon(int k) {
        switch (k) {
            case 0: return R.drawable.ic_dr_search;
            case 4: return R.drawable.ic_dr_beads;
            case 6: return R.drawable.ic_dr_headphones;
            case 7: return R.drawable.ic_dr_quran;
            case 12: return R.drawable.ic_dr_dome;
            case 8: return R.drawable.ic_dr_calendar;
            case 9: return R.drawable.ic_dr_shelf;
            case 10: return R.drawable.ic_dr_bookmark;
            case 13: return R.drawable.ic_dr_sparkle;
            case 14: return R.drawable.ic_dr_book;
            default: return R.drawable.ic_dr_pencil;
        }
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("awrad_drawer", 0);
    }

    static String sig(Context c) {
        return sp(c).getString("order", "");
    }

    static int[] order(Context c) {
        java.util.ArrayList<Integer> out = new java.util.ArrayList<Integer>();
        String s = sig(c);
        if (s.length() > 0) {
            for (String p : s.split(",")) {
                try {
                    int k = Integer.parseInt(p.trim());
                    for (int d : DEFAULT) {
                        if (d == k && !out.contains(k)) {
                            out.add(k);
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }
        for (int d : DEFAULT) {
            if (!out.contains(d)) {
                out.add(d);
            }
        }
        // بطاقة المصحف (7) مثبّتة أول الدرج دائمًا (42879887)
        out.remove(Integer.valueOf(7));
        out.add(0, 7);
        int[] r = new int[out.size()];
        for (int i = 0; i < r.length; i++) {
            r[i] = out.get(i);
        }
        return r;
    }

    private static void save(Context c, int[] o) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < o.length; i++) {
            if (i > 0) {
                b.append(',');
            }
            b.append(o[i]);
        }
        sp(c).edit().putString("order", b.toString()).apply();
    }

    /**
     * 2.03 (Fathy 84694885): the supervisor moves a built-in row one place up or down from the
     * right drawer. Only the rows the drawer actually shows swap places, so a press always
     * moves something he can see; the mushaf card (7) stays pinned first.
     */
    static boolean move(Context c, int k, int delta) {
        int[] o = order(c);
        java.util.ArrayList<Integer> vis = new java.util.ArrayList<Integer>();
        for (int i = 0; i < o.length; i++) {
            if (o[i] == 0 || o[i] == 10 || o[i] == 11 || Data.nativeHidden(o[i])) {
                continue;
            }
            vis.add(o[i]);
        }
        int at = vis.indexOf(k);
        if (at < 0) {
            return false;
        }
        int to = at + delta;
        if (to < 0 || to >= vis.size() || k == 7 || vis.get(to) == 7) {
            return false;
        }
        int other = vis.get(to);
        int ia = -1;
        int ib = -1;
        for (int i = 0; i < o.length; i++) {
            if (o[i] == k) {
                ia = i;
            }
            if (o[i] == other) {
                ib = i;
            }
        }
        if (ia < 0 || ib < 0) {
            return false;
        }
        o[ia] = other;
        o[ib] = k;
        save(c, o);
        return true;
    }

    // 42618111: صف واضح لكل صفحة بأيقونتها، أسهم دائرية مريحة اللمس، الصف المتحرك
    // يُبرَز بلون مميز، وزرّا «الترتيب الأصلي» و«تم» بستايل باقي النوافذ.
    static void show(final Activity a) {
        final int[] o = order(a);
        final boolean dark = Theme.dark();
        final int ink = dark ? 0xFFEFEFEF : 0xFF1B1B1B;
        final int accent = Skin.c(0xFFD8B45A);
        final int[] lastMoved = {-1};

        final LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = Ui.dp(a, 12);
        list.setPadding(p, p, p, Ui.dp(a, 4));

        final Runnable[] fill = new Runnable[1];
        fill[0] = new Runnable() {
            @Override
            public void run() {
                list.removeAllViews();
                for (int i = 0; i < o.length; i++) {
                    final int idx = i;
                    LinearLayout r = new LinearLayout(a);
                    r.setOrientation(LinearLayout.HORIZONTAL);
                    r.setGravity(Gravity.CENTER_VERTICAL);
                    r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                    r.setPadding(Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 6));
                    boolean moved = idx == lastMoved[0];
                    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                    bg.setCornerRadius(Ui.dp(a, 12));
                    bg.setColor(moved ? (dark ? 0x2ED8B45A : 0x24B8862E)
                            : (idx % 2 == 0 ? (dark ? 0x0FFFFFFF : 0x08000000) : 0x00000000));
                    if (moved) {
                        bg.setStroke(Ui.dp(a, 1), accent);
                    }
                    r.setBackground(bg);

                    android.widget.ImageView ic = Ui.icon(a, icon(o[i]), 22);
                    r.addView(ic);

                    TextView t = Ui.textImg(a, name(o[i]), 17f, ink);
                    t.setTypeface(Data.typeface(), Typeface.BOLD);
                    t.setPadding(Ui.dp(a, 10), 0, 0, 0);
                    r.addView(t, new LinearLayout.LayoutParams(0,
                            android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                    r.addView(circle(a, "▲", idx > 0, accent, dark, new Runnable() {
                        @Override
                        public void run() {
                            int x = o[idx - 1];
                            o[idx - 1] = o[idx];
                            o[idx] = x;
                            lastMoved[0] = idx - 1;
                            save(a, o);
                            fill[0].run();
                        }
                    }));
                    r.addView(circle(a, "▼", idx < o.length - 1, accent, dark, new Runnable() {
                        @Override
                        public void run() {
                            int x = o[idx + 1];
                            o[idx + 1] = o[idx];
                            o[idx] = x;
                            lastMoved[0] = idx + 1;
                            save(a, o);
                            fill[0].run();
                        }
                    }));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.setMargins(0, 0, 0, Ui.dp(a, 6));
                    list.addView(r, lp);
                }
            }
        };
        fill[0].run();

        ScrollView sv = new ScrollView(a);
        sv.addView(list);

        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(sv, new LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final AlertDialog d = new ImgBuilder(a)
                .setTitle("ترتيب القائمة")
                .setView(wrap)
                .create();

        LinearLayout btns = new LinearLayout(a);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        btns.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 12));

        TextView reset = new ImgText(a);
        reset.setText("الترتيب الأصلي");
        reset.setTextSize(15f);
        reset.setTypeface(Typeface.DEFAULT_BOLD);
        reset.setTextColor(ink);
        reset.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable rbg = new android.graphics.drawable.GradientDrawable();
        rbg.setColor(dark ? 0x14FFFFFF : 0x0F000000);
        rbg.setCornerRadius(Ui.dp(a, 24));
        rbg.setStroke(Ui.dp(a, 1), dark ? 0x44FFFFFF : 0x33000000);
        reset.setBackground(rbg);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        rlp.setMarginEnd(Ui.dp(a, 8));
        btns.addView(reset, rlp);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sp(a).edit().remove("order").apply();
                int[] fresh = order(a);
                System.arraycopy(fresh, 0, o, 0, o.length);
                lastMoved[0] = -1;
                fill[0].run();
            }
        });

        TextView done = new ImgText(a);
        done.setText("تم");
        done.setTextSize(16f);
        done.setTypeface(Typeface.DEFAULT_BOLD);
        done.setTextColor(Skin.c(0xFF2B1C02));
        done.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable dbg = new android.graphics.drawable.GradientDrawable();
        dbg.setColor(Skin.c(0xFFE6C36A));
        dbg.setCornerRadius(Ui.dp(a, 24));
        done.setBackground(dbg);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        dlp.setMarginStart(Ui.dp(a, 8));
        btns.addView(done, dlp);
        done.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                d.dismiss();
            }
        });

        wrap.addView(btns, new LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 66)));
        d.show();
    }

    private static TextView circle(Activity a, String s, boolean on, int accent, boolean dark,
                                   final Runnable go) {
        TextView t = new ImgText(a);
        t.setText(s);
        t.setTextSize(16f);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(on ? accent : (dark ? 0x33FFFFFF : 0x22000000));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bg.setColor(on ? (dark ? 0x1FFFFFFF : 0x0F000000) : 0x00000000);
        t.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44));
        lp.setMarginStart(Ui.dp(a, 6));
        t.setLayoutParams(lp);
        if (on) {
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    go.run();
                }
            });
        }
        return t;
    }

    private static int ViewGroup_WRAP() {
        return android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
    }

    private static TextView arrow(Activity a, String s, boolean on, final Runnable go) {
        TextView t = new ImgText(a);
        t.setText(s);
        t.setTextSize(20f);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(on ? 0xFF173B30 : 0x33000000);
        t.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 44)));
        if (on) {
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    go.run();
                }
            });
        }
        return t;
    }
}
