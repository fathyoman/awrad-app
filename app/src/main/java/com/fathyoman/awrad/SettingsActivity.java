package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

/** Settings, rebuilt in the clean grouped style Fathy approved on Nova
 *  (29046752): a plain top bar, small section captions, big rounded flat
 *  cards, icon rows with real switches, everything visible - no collapsing.
 *  Colors stay on the app's green/gold luxury palette. The admin block shows
 *  only while an admin session is active; everyone else sees the password
 *  entry only. */
public class SettingsActivity extends Activity {

    // Nova Settings look (Fathy, 29654864): flat #131313 page, #1E1F21 cards,
    // blue accents, light-blue fixed save button.
    private static int PAGE_BG = 0xFF04201B;
    private static int CARD_BG = 0xFF0B3B33;
    private static int CAPTION = 0xFFF1D98F;
    private static int ACCENT = 0xFFD8B45A;
    private static int SW_ON_TRACK = 0xFFB8862A;
    private static int SW_OFF_TRACK = 0xFF1C4A40;
    private static int SW_OFF_THUMB = 0xFF8FB3A5;
    private static int SW_ON_THUMB = 0xFFF6E3A6;

    private LinearLayout box;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        PAGE_BG = Skin.c(0xFF04201B);
        CARD_BG = Skin.c(0xFF0B3B33);
        CAPTION = Skin.c(0xFFF1D98F);
        ACCENT = Skin.c(0xFFD8B45A);
        SW_ON_TRACK = Skin.c(0xFFB8862A);
        SW_OFF_TRACK = Skin.c(0xFF1C4A40);
        SW_OFF_THUMB = Skin.c(0xFF8FB3A5);
        SW_ON_THUMB = Skin.c(0xFFF6E3A6);
        Data.init(this);
        Extras.init(this);
        Extras.ensureDefaults();
        Theme.init(this);

        FrameLayout root = new FrameLayout(this);
        android.graphics.drawable.Drawable skBg = Skin.bg(this);
        if (skBg != null) {
            root.setBackground(skBg);
        } else {
            root.setBackgroundColor(PAGE_BG);
        }

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        column.addView(bar());

        final ScrollView scroll = new ScrollView(this);
        scrollV = scroll;
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 14);
        box.setPadding(pad, 0, pad, Ui.dp(this, 24));
        scroll.addView(box);
        column.addView(scroll, new LinearLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        column.addView(saveBar());

        /* 1.411: الأقسام تُبنى لاحقًا؛ قبل ذلك كان adminShown=false فيرى onResume أن الجلسة (فعالة) تختلف فيعيد الإنشاء بلا نهاية */
        adminShown = Data.adminSessionActive();
        hero();
        // الأقسام تُبنى على دفعات بعد أول إطار بدل 161 صفًا مرة واحدة،
        // والترتيب كما هو (Fathy 42847110: الإشعارات أولًا).
        final Runnable[] steps = new Runnable[]{
                new Runnable() {
                    @Override
                    public void run() {
                        notifSection();
                        readingSection();
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        displaySection();
                        lookSection();
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        drawerOrderSection();
                        soundSection();
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        narrSection();
                        prayerAlertSection();
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        backupSection();
                        devSection();
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        adminShown = Data.adminSessionActive();
                        if (adminShown) {
                            adminSection();
                        } else {
                            adminLockedSection();
                        }
                        aboutSection();
                        updateSection(); // Fathy 42903891: update block at the end of the page
                        bottomBar();
                    }
                }
        };
        buildSections(steps, 0);

        FrameLayout frame = new FrameLayout(this);
        frame.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        StarFab.attach(this, frame);
        setContentView(frame);
        if (getIntent().getBooleanExtra("autoupdate", false)) {
            // quick-action «تحديث التطبيق» (Fathy 46609810): same as the settings button
            getIntent().removeExtra("autoupdate");
            scroll.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (isFinishing()) {
                        return;
                    }
                    try {
                        if (updStatus != null) {
                            updStatus.requestRectangleOnScreen(new android.graphics.Rect(0, -Ui.dp(SettingsActivity.this, 80),
                                    updStatus.getWidth(), updStatus.getHeight() + Ui.dp(SettingsActivity.this, 120)), true);
                        }
                    } catch (Throwable ignored) {
                    }
                    checkUpdate(3);
                }
            }, 500);
        }
        if (pendingY >= 0) {
            restoreY = pendingY;
            pendingY = -1;
        }
        if (restoreY >= 0) {
            final int y = restoreY;
            /* 1.422 (Fathy 63164742) saw the page jump up after «الأذان عند دخول الوقت», and the
               fix then re-applied the position until the first layout pass that matched. That pass
               can match a page that does not exist yet: the sections arrive in six posted batches
               (buildSections), so the page is still growing. So: re-apply for the whole window and
               stop when the window ends, not when a pass happens to agree. */

            final long until = android.os.SystemClock.uptimeMillis() + 3000;
            restoreUntil = until;
            scroll.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
                @Override
                public void onGlobalLayout() {
                    if (isFinishing() || isDestroyed()) {
                        scroll.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                        return;
                    }
                    if (scroll.getScrollY() != y) {
                        scroll.scrollTo(0, y);
                    }
                    if (android.os.SystemClock.uptimeMillis() > until) {
                        scroll.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                    }
                }
            });
            final android.os.Handler rh = new android.os.Handler(getMainLooper());
            for (int d : new int[]{200, 500, 1000, 1800, 2600}) {
                rh.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (!isFinishing() && !isDestroyed() && scroll.getScrollY() != y) {
                            scroll.scrollTo(0, y);
                        }
                    }
                }, d);
            }
        }
    }

    // -1 means "nothing to restore". Zero is a real position and is restored as zero: a rebuild
    // that happens while the page is at the top has to come back to the top. The old code saved
    // only above zero and then fell back to a static last position that was never allowed to
    // return to zero, so a rebuild could carry a scroll the user was no longer at.
    private static int pendingY = -1;
    private int restoreY = -1;
    private long restoreUntil;
    private ScrollView scrollV;

    /** Switches rebuild the page; keep the list where it was so it does not jump to the top. */
    @Override
    public void recreate() {
        if (scrollV != null) {
            int y = scrollV.getScrollY();
            // a second rebuild can land before the first one's restore has been applied, and the
            // live value is 0 only because the position is still on its way back: carry the
            // position that was asked for, not that transient zero
            if (y == 0 && restoreY > 0 && android.os.SystemClock.uptimeMillis() < restoreUntil) {
                y = restoreY;
            }
            pendingY = y;
        }
        super.recreate();
    }

    // ---------------------------------------------------------------- top bar

    private View bar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setBackgroundColor(PAGE_BG);
        bar.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 10));

        TextView title = Ui.text(this, "الإعدادات", 20f, Ui.TEXT_LIGHT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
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
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMargins(Ui.dp(this, 10), 0, 0, 0);
        bar.addView(title, tlp);
        return bar;
    }

    /** Gradient hero card: icon + title + subtitle, like the Nova settings banner. */
    private void hero() {
        FrameLayout h = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Skin.c(0xFF0E5446), Skin.c(0xFF0A3D35), Skin.c(0xFF06241F)});
        g.setCornerRadius(Ui.dp(this, 24));
        h.setBackground(g);
        View blob = new View(this);
        GradientDrawable bd = new GradientDrawable();
        bd.setShape(GradientDrawable.OVAL);
        bd.setColor(Skin.c(0x33FFFFFF));
        blob.setBackground(bd);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(Ui.dp(this, 110), Ui.dp(this, 110),
                Gravity.LEFT | Gravity.CENTER_VERTICAL);
        blp.setMargins(-Ui.dp(this, 20), 0, 0, 0);
        h.addView(blob, blp);
        ImageView star = new ImageView(this);
        star.setImageResource(R.drawable.ic_star);
        star.setColorFilter(Skin.c(0xFFF1D98F));
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64),
                Gravity.LEFT | Gravity.CENTER_VERTICAL);
        slp.setMargins(Ui.dp(this, 36), 0, 0, 0);
        h.addView(star, slp);
        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView t = Ui.text(this, "إعدادات الأوراد", 22f, Skin.c(0xFFFFFFFF));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        txt.addView(t);
        TextView st = Ui.text(this, "اضبط القراءة والصوت والتحديث زي ما تحب", 13f, Skin.c(0xFFB9C9BD));
        st.setTypeface(Data.typeface());
        st.setPadding(0, Ui.dp(this, 4), 0, 0);
        txt.addView(st);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        tlp.setMargins(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
        h.addView(txt, tlp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 112));
        lp.setMargins(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        box.addView(h, lp);
    }

    // ---------------------------------------------------------------- building blocks

    /** Section header: small colored rounded icon chip + bold label (Nova style). */
    private void sech(String label) {
        int icon = R.drawable.ic_gear;
        int color = Skin.c(0xFF9C7A2C);
        if (label.startsWith("القراءة")) { icon = R.drawable.ic_book; color = Skin.c(0xFF9C7A2C); }
        else if (label.startsWith("العرض")) { icon = R.drawable.ic_display; color = Skin.c(0xFF9C7A2C); }
        else if (label.startsWith("المظهر")) { icon = R.drawable.ic_palette; color = Skin.c(0xFF9C7A2C); }
        else if (label.startsWith("الصوت")) { icon = R.drawable.ic_speaker; color = Skin.c(0xFF9C7A2C); }
        else if (label.startsWith("الإشعارات")) { icon = R.drawable.ic_calendar; color = Skin.c(0xFF9C7A2C); }
        else if (label.startsWith("التسبيح")) { icon = R.drawable.ic_tasbeeh; color = Skin.c(0xFF9C7A2C); }
        else if (label.startsWith("النسخ")) { icon = R.drawable.ic_save; color = Skin.c(0xFF9C7A2C); }
        else if (label.startsWith("تحديث")) { icon = R.drawable.ic_restore; color = Skin.c(0xFF9C7A2C); }
        else if (label.startsWith("المشرف")) { icon = R.drawable.ic_shield; color = Skin.c(0xFF9C7A2C); }
        else if (label.startsWith("عن")) { icon = R.drawable.ic_info; color = Skin.c(0xFF9C7A2C); }
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ImageView chip = new ImageView(this);
        chip.setImageResource(icon);
        chip.setColorFilter(Skin.c(0xFFFFFFFF));
        chip.setScaleType(ImageView.ScaleType.CENTER);
        GradientDrawable cb = new GradientDrawable();
        cb.setCornerRadius(Ui.dp(this, 11));
        cb.setColor(color);
        chip.setBackground(cb);
        chip.setPadding(Ui.dp(this, 7), Ui.dp(this, 7), Ui.dp(this, 7), Ui.dp(this, 7));
        h.addView(chip, new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34)));
        TextView t = Ui.text(this, label, 16f, CAPTION);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.setMargins(Ui.dp(this, 10), 0, 0, 0);
        h.addView(t, tl);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(this, 4), Ui.dp(this, 22), 0, Ui.dp(this, 10));
        box.addView(h, lp);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Ui.dp(this, 22));
        bg.setColor(CARD_BG);
        card.setBackground(bg);
        int v = Ui.dp(this, 6);
        card.setPadding(0, v, 0, v);
        box.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return card;
    }

    /** One row: gold icon, title, optional dim subtitle, widget on the left. */
    private LinearLayout row(LinearLayout card, int iconRes, String title, String sub) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 13), Ui.dp(this, 16), Ui.dp(this, 13));

        ImageView ic = new ImageView(this);
        ic.setImageResource(iconRes);
        ic.setColorFilter(ACCENT);
        row.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));

        LinearLayout rt = new LinearLayout(this);
        rt.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(this, title, 16f, Ui.TEXT_LIGHT);
        t.setTypeface(Data.typeface());
        rt.addView(t);
        if (sub != null && sub.length() > 0) {
            TextView s = Ui.text(this, sub, 12.5f, Ui.TEXT_DIM);
            s.setTypeface(Data.typeface());
            s.setPadding(0, Ui.dp(this, 2), 0, 0);
            rt.addView(s);
        }
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rlp.setMargins(Ui.dp(this, 14), 0, Ui.dp(this, 10), 0);
        row.addView(rt, rlp);
        card.addView(row);
        return row;
    }

    /** Nova-style dropdown field: small gray label above a dark outlined box with the
     *  current value and a down chevron. The row's own click listener still opens the picker. */
    private void dropValue(LinearLayout row, String value) {
        View icon = row.getChildAt(0);
        LinearLayout rt = (LinearLayout) row.getChildAt(1);
        row.removeAllViews();
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.NO_GRAVITY);
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        TextView label = (TextView) rt.getChildAt(0);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        label.setTextColor(Skin.c(0xFFB9C9BD));
        rt.removeView(label);
        label.setPadding(Ui.dp(this, 2), 0, 0, Ui.dp(this, 6));
        row.addView(label);
        LinearLayout boxv = new LinearLayout(this);
        boxv.setOrientation(LinearLayout.HORIZONTAL);
        boxv.setGravity(Gravity.CENTER_VERTICAL);
        boxv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable ob = new GradientDrawable();
        ob.setCornerRadius(Ui.dp(this, 18));
        ob.setColor(Skin.c(0xFF062A24));
        ob.setStroke(Ui.dp(this, 1), Skin.c(0x33FFFFFF));
        boxv.setBackground(ob);
        boxv.setPadding(Ui.dp(this, 16), Ui.dp(this, 13), Ui.dp(this, 14), Ui.dp(this, 13));
        TextView v = Ui.text(this, value, 15f, Ui.TEXT_LIGHT);
        v.setTypeface(Data.typeface());
        v.setSingleLine(true);
        boxv.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView ch = new ImageView(this);
        ch.setImageResource(R.drawable.ic_chev_down);
        ch.setColorFilter(Skin.c(0xFFB9C9BD));
        boxv.addView(ch, new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
        row.addView(boxv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** Gold value text + chevron for rows that open a dialog or a screen. */
    private void addValue(LinearLayout row, String value, boolean navigates) {
        TextView v = Ui.text(this, value, 13.5f, Skin.c(0xFFE8EAED));
        v.setTypeface(Data.typeface());
        v.setSingleLine(true);
        row.addView(v);
        if (navigates) {
            ImageView ch = new ImageView(this);
            ch.setImageResource(R.drawable.ic_chev_left);
            ch.setColorFilter(Ui.TEXT_DIM);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18));
            lp.setMargins(Ui.dp(this, 6), 0, 0, 0);
            row.addView(ch, lp);
        }
    }

    /** A real switch, Nova-style: 48x28 rounded track, round thumb. */
    private View switchView(boolean on) {
        FrameLayout sw = new FrameLayout(this);
        GradientDrawable track = new GradientDrawable();
        track.setCornerRadius(Ui.dp(this, 14));
        track.setColor(on ? SW_ON_TRACK : SW_OFF_TRACK);
        sw.setBackground(track);
        View thumb = new View(this);
        GradientDrawable td = new GradientDrawable();
        td.setShape(GradientDrawable.OVAL);
        td.setColor(on ? SW_ON_THUMB : SW_OFF_THUMB);
        thumb.setBackground(td);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22));
        lp.gravity = Gravity.CENTER_VERTICAL | (on ? Gravity.LEFT : Gravity.RIGHT);
        int m = Ui.dp(this, 3);
        lp.setMargins(m, 0, m, 0);
        sw.addView(thumb, lp);
        sw.setLayoutParams(new ViewGroup.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 28)));
        return sw;
    }

    private void toggleRow(LinearLayout card, int icon, String title, String sub,
                           boolean on, final Runnable toggle) {
        LinearLayout row = row(card, icon, title, sub);
        row.addView(switchView(on));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggle.run();
                recreate();
            }
        });
    }

    /** Row that opens a screen (chevron) with a small dim subtitle. */
    private void navRow(LinearLayout card, int icon, String title, String sub,
                        View.OnClickListener click) {
        LinearLayout row = row(card, icon, title, sub);
        ImageView ch = new ImageView(this);
        ch.setImageResource(R.drawable.ic_chev_left);
        ch.setColorFilter(Ui.TEXT_DIM);
        row.addView(ch, new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
        row.setOnClickListener(click);
    }

    private View divider() {
        View d = new View(this);
        d.setBackgroundColor(Skin.c(0x10FFFFFF));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.setMargins(Ui.dp(this, 52), 0, Ui.dp(this, 16), 0);
        d.setLayoutParams(lp);
        return d;
    }

    // ---------------------------------------------------------------- sections

    private void readingSection() {
        sech("القراءة");
        LinearLayout card = card();

        LinearLayout size = row(card, R.drawable.ic_text, "حجم الخط الافتراضي",
                "يطبق على كل صفحات الأوراد");
        addValue(size, String.valueOf((int) Data.fontSize()), false);
        size.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                fontSizeDialog();
            }
        });
        card.addView(divider());

        LinearLayout font = row(card, R.drawable.ic_font, "نوع الخط", null);
        dropValue(font, Data.fontName());
        font.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                fontDialog();
            }
        });
        card.addView(divider());

        final String[] aligns = {"يمين", "وسط", "ضبط", "يسار"};
        LinearLayout align = row(card, R.drawable.ic_align_right, "محاذاة النص", null);
        dropValue(align, aligns[Data.textAlign()]);
        align.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickerDialog("محاذاة النص", aligns, Data.textAlign(), "إلغاء", new RowLead() {
                    @Override
                    public View lead(int idx) {
                        return new AlignIconView(SettingsActivity.this, idx);
                    }
                }, null, new OnPick() {
                    @Override
                    public void onPick(int which) {
                        Data.setTextAlign(which);
                        recreate();
                    }
                });
            }
        });
        card.addView(divider());

        LinearLayout color = row(card, R.drawable.ic_text, "لون النص", null);
        dropValue(color, Data.textColorName());
        color.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                colorDialog(true);
            }
        });
        card.addView(divider());

        LinearLayout bg = row(card, R.drawable.ic_palette, "لون الخلفية للنصوص", null);
        dropValue(bg, Data.bgName());
        bg.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                colorDialog(false);
            }
        });
        card.addView(divider());

        LinearLayout spacing = row(card, R.drawable.ic_sort, "تباعد الأسطر", null);
        dropValue(spacing, String.format("%.2f", Data.lineSpacing()));
        spacing.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                spacingDialog();
            }
        });

        // 1.428 (Fathy): the reader's slow-scroll speed, the same setting the reader's speed button writes
        card.addView(divider());
        LinearLayout scspd = row(card, R.drawable.ic_scroll_down, "سرعة التمرير", null);
        dropValue(scspd, scrollSpeedName(Data.scrollSpeedMs()));
        scspd.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                scrollSpeedDialog();
            }
        });

        TextView sample = new TextView(this);
        sample.setText("بِسْمِ اللَّهِ الرَّحْمَنِ الرَّحِيمِ");
        sample.setTextSize(TypedValue.COMPLEX_UNIT_SP, Data.fontSize());
        sample.setTextColor(Data.textColorInt());
        sample.setTypeface(Data.typeface(), Typeface.BOLD);
        sample.setGravity(Data.textAlign() == 1 ? Gravity.CENTER : Gravity.RIGHT);
        sample.setLineSpacing(0f, Data.lineSpacing());
        sample.setBackground(Ui.paperCard(this));
        if (android.graphics.Color.alpha(Data.textColorInt()) < 0xFF
                || Data.textColorInt() == Skin.c(0xFFFFFFFF)) {
            sample.setTextColor(Skin.c(0xFF1A1A1A));
        }
        int p = Ui.dp(this, 14);
        sample.setPadding(p, p, p, p);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMargins(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 12));
        card.addView(sample, slp);
    }

    private void displaySection() {
        sech("العرض");
        LinearLayout card = card();
        toggleRow(card, R.drawable.ic_display, "الوضع الليلي", null, Data.night(), new Runnable() {
            @Override
            public void run() {
                Data.setNight(!Data.night());
            }
        });
        card.addView(divider());
        toggleRow(card, R.drawable.ic_star, "الوضع الذهبي", null, Data.goldenMode(), new Runnable() {
            @Override
            public void run() {
                Data.setGoldenMode(!Data.goldenMode());
            }
        });
        card.addView(divider());
        toggleRow(card, R.drawable.ic_fullscreen, "ملء الشاشة أثناء القراءة", null,
                Data.fullscreenReader(), new Runnable() {
                    @Override
                    public void run() {
                        Data.setFullscreenReader(!Data.fullscreenReader());
                    }
                });
        card.addView(divider());
        toggleRow(card, R.drawable.ic_forward, "الانتقال التلقائي للصفحة التالية", null,
                Data.autoAdvance(), new Runnable() {
                    @Override
                    public void run() {
                        Data.setAutoAdvance(!Data.autoAdvance());
                    }
                });
        card.addView(divider());
        toggleRow(card, R.drawable.ic_copy, "تقسيم النصوص الطويلة", null, Data.splitLong(),
                new Runnable() {
                    @Override
                    public void run() {
                        Data.setSplitLong(!Data.splitLong());
                    }
                });
        card.addView(divider());
        toggleRow(card, R.drawable.ic_bulb, "إبقاء الشاشة مضاءة", null, Data.keepScreen(),
                new Runnable() {
                    @Override
                    public void run() {
                        Data.setKeepScreen(!Data.keepScreen());
                    }
                });
        card.addView(divider());
        LinearLayout spacing = row(card, R.drawable.ic_sort, "المسافة بين الفقرات", null);
        dropValue(spacing, Data.paragraphSpacing() + " نقطة");
        spacing.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                paraDialog();
            }
        });
    }

    private void buildSections(final Runnable[] steps, final int i) {
        if (i >= steps.length) {
            // every section is in: put the carried position back one more time, now that the
            // page has its final height, instead of trusting the first layout pass
            if (restoreY >= 0 && scrollV != null) {
                final int y = restoreY;
                scrollV.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!isFinishing() && !isDestroyed() && scrollV.getScrollY() != y) {
                            scrollV.scrollTo(0, y);
                        }
                    }
                });
            }
            return;
        }
        box.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                try {
                    steps[i].run();
                } catch (Throwable e) {
                    Data.log("settings section " + i + " failed: " + e);
                }
                buildSections(steps, i + 1);
            }
        }, i == 0 ? 0 : 16);
    }

    private void lookSection() {
        sech("المظهر");
        LinearLayout card = card();
        LinearLayout theme = row(card, R.drawable.ic_theme, "مظهر التطبيق",
                "خمسة مظاهر: الحالي وأربعة تصاميم جديدة");
        dropValue(theme, Skin.currentName());
        theme.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Skin.chooser(SettingsActivity.this);
            }
        });
        card.addView(divider());
        LinearLayout appThemesRow = row(card, R.drawable.ic_palette, "ثيمات التطبيق",
                "خمسة تصاميم جاهزة والأخضر الحالي");
        dropValue(appThemesRow, Skin.currentName());
        appThemesRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                themePicker();
            }
        });
    }

    /** The five designed looks plus the current green, one row each: its name, four of its own colours
     *  and a tick on the one in use. A tap applies the look through Skin.set, which writes the skin
     *  preference, so it holds after a restart and an app update. */
    private void themePicker() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 10));
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(0xFF0B1A17);
        panel.setCornerRadius(Ui.dp(this, 22));
        sv.setBackground(panel);

        TextView title = new TextView(this);
        title.setText("ثيمات التطبيق");
        title.setTextColor(0xFFF1D98F);
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        col.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView sub = new TextView(this);
        sub.setText("يُطبق فوراً على كل الشاشات ويبقى بعد إعادة التشغيل.");
        sub.setTextColor(0xFF9FB3A8);
        sub.setTextSize(12);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 6));
        col.addView(sub, new LinearLayout.LayoutParams(-1, -2));

        final String[] keys = {Skin.CLASSIC, Skin.ROYAL, Skin.CNIGHT, Skin.MANU, Skin.MARBLE, Skin.ZELLIGE};
        final String[] names = {"الأخضر الحالي (الافتراضي)", Skin.NAMES[1], Skin.NAMES[2], Skin.NAMES[3], Skin.NAMES[4], Skin.NAMES[5]};
        for (int i = 0; i < keys.length; i++) {
            final String k = keys[i];
            final boolean on = k.equals(Skin.current());
            LinearLayout rowView = new LinearLayout(this);
            rowView.setOrientation(LinearLayout.HORIZONTAL);
            rowView.setGravity(Gravity.CENTER_VERTICAL);
            rowView.setMinimumHeight(Ui.dp(this, 52));
            rowView.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
            GradientDrawable rb = new GradientDrawable();
            rb.setColor(on ? 0xFF16362B : 0xFF0F241E);
            rb.setCornerRadius(Ui.dp(this, 14));
            if (on) {
                rb.setStroke(Ui.dp(this, 1), 0xFFD9B45A);
            }
            rowView.setBackground(rb);

            TextView nm = new TextView(this);
            nm.setText(names[i]);
            nm.setTextColor(on ? 0xFFF1D98F : 0xFFE9F0E9);
            nm.setTextSize(13);
            nm.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            nm.setMaxLines(2);
            rowView.addView(nm, new LinearLayout.LayoutParams(0, -2, 1f));

            LinearLayout sw = new LinearLayout(this);
            sw.setOrientation(LinearLayout.HORIZONTAL);
            sw.setGravity(Gravity.CENTER_VERTICAL);
            int[] cols = themeSwatches(k);
            for (int s = 0; s < cols.length; s++) {
                View dot = new View(this);
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(cols[s]);
                g.setStroke(Ui.dp(this, 1), 0x40FFFFFF);
                dot.setBackground(g);
                LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(Ui.dp(this, 12), Ui.dp(this, 12));
                dl.leftMargin = Ui.dp(this, 4);
                sw.addView(dot, dl);
            }
            rowView.addView(sw, new LinearLayout.LayoutParams(-2, -2));

            TextView tick = new TextView(this);
            tick.setText(on ? "\u2713" : "");
            tick.setTextColor(0xFFD9B45A);
            tick.setTextSize(16);
            tick.setTypeface(Typeface.DEFAULT_BOLD);
            tick.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(Ui.dp(this, 22), -2);
            tl.leftMargin = Ui.dp(this, 8);
            rowView.addView(tick, tl);

            rowView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    d.dismiss();
                    Skin.set(k);
                    recreate();
                }
            });
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
            rl.topMargin = Ui.dp(this, 6);
            col.addView(rowView, rl);
        }
        sv.addView(col);
        d.setContentView(sv);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            d.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92f),
                    (int) (getResources().getDisplayMetrics().heightPixels * 0.8f));
        }
        d.show();
    }

    /** Four colours that stand for one look: its page, its raised surface, its accent and its text. */
    private int[] themeSwatches(String key) {
        Skin.T t = Skin.tok(key);
        if (t == null) {
            return new int[]{0xFF0E6B4F, 0xFF0A3A2C, 0xFFE0B84A, 0xFFF5F0E1};
        }
        return new int[]{t.s0, t.s2, t.accent, t.text};
    }

    // 42620251: سرعة التشغيل والتكرار انتقلوا لشريط تشغيل الصوت نفسه؛
    // هنا إعدادات عامة للصوت.
    private void soundSection() {
        sech("الصوت");
        LinearLayout card = card();
        toggleRow(card, R.drawable.ic_forward, "التشغيل التلقائي للمقطع التالي",
                "ينتقل للمقطع الذي يليه عند نهاية التشغيل", Data.audioAutoNext(), new Runnable() {
            @Override
            public void run() {
                Data.setAudioAutoNext(!Data.audioAutoNext());
            }
        });
        card.addView(divider());
        toggleRow(card, R.drawable.ic_speaker, "استمرار التشغيل خارج الصوتيات",
                "يكمل الصوت حتى بعد مغادرة صفحة الصوتيات", Data.audioKeepOnLeave(), new Runnable() {
            @Override
            public void run() {
                Data.setAudioKeepOnLeave(!Data.audioKeepOnLeave());
            }
        });
        card.addView(divider());
        toggleRow(card, R.drawable.ic_restore, "تنزيل الأصوات على الواي فاي فقط",
                "يمنع التنزيل على بيانات الهاتف", Data.wifiOnlyAudio(), new Runnable() {
            @Override
            public void run() {
                Data.setWifiOnlyAudio(!Data.wifiOnlyAudio());
            }
        });
    }

    private void notifSection() {
        sech("الإشعارات والتذكير");
        LinearLayout card = card();
        LinearLayout nameRow = row(card, R.drawable.ic_edit, "اسم المستخدم",
                Data.username().length() > 0 ? Data.username() : "غير محدد");
        addValue(nameRow, "تعديل", true);
        nameRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                askUsername();
            }
        });
        card.addView(divider());
        card.addView(divider());
        int on = 0;
        org.json.JSONArray a = Extras.notifs();
        for (int i = 0; i < a.length(); i++) {
            org.json.JSONObject o = a.optJSONObject(i);
            if (o != null && o.optBoolean("on", true)) {
                on++;
            }
        }
        LinearLayout list = row(card, R.drawable.ic_audio, "التذكيرات اليومية",
                "أوراد الصباح والمساء والنوم وما بعد الصلاة");
        addValue(list, on + " مُفعّل", true);
        list.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, NotificationActivity.class));
            }
        });
        card.addView(divider());
        navRow(card, R.drawable.ic_plus, "إضافة تذكير جديد", "وقت وصوت التنبيه من اختيارك",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this, NotificationActivity.class));
                    }
                });
        card.addView(divider());
        toggleRow(card, R.drawable.ic_audio, "إشعار الغياب",
                "لو التطبيق ما اتفتحش ٣ أيام يوصلك إشعار بصوت",
                Data.absenceOn(), new Runnable() {
                    @Override
                    public void run() {
                        Data.setAbsenceOn(!Data.absenceOn());
                        if (Data.absenceOn()) {
                            Absence.noteOpen(SettingsActivity.this);
                        } else {
                            Absence.arm(SettingsActivity.this, 0L);
                        }
                    }
                });
    }

    private void askUsername() {
        final EditText input = new EditText(this);
        input.setHint("اسم المستخدم");
        input.setText(Data.username());
        input.setTextDirection(View.TEXT_DIRECTION_RTL);
        new ImgBuilder(this)
                .setTitle("اسم المستخدم")
                .setMessage("يناديك به كل تنبيه، مثل:\nيا " + (Data.username().length() > 0 ? Data.username() : "فلان") + " اقرأ الجوهرة دلوقت، احنا الظهر")
                .setView(input)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        Data.setUsername(input.getText().toString());
                        ToolsActivity.refreshNames(); // the wird must show the new names at once
                        recreate();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void tasbeehSection() {
        sech("التسبيح والعدادات");
        LinearLayout card = card();
        navRow(card, R.drawable.ic_tasbeeh, "فتح السبحة والعدادات", "العدادات والجلسات والإحصائيات",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this, TasbeehActivity.class));
                    }
                });
        card.addView(divider());
        LinearLayout reset = row(card, R.drawable.ic_restore, "تصفير العدادات",
                "تعود كل العدادات إلى الصفر");
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new ImgBuilder(SettingsActivity.this)
                        .setTitle("تصفير العدادات")
                        .setMessage("تعود كل العدادات إلى الصفر. لا يتغير نص الصفحات.")
                        .setPositiveButton("تصفير", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                Data.resetCounters();
                                Toast.makeText(SettingsActivity.this, "تم التصفير",
                                        Toast.LENGTH_SHORT).show();
                            }
                        })
                        .setNegativeButton("إلغاء", null)
                        .show();
            }
        });
    }

    private void backupSection() {
        sech("مشاركة");
        LinearLayout card = card();
        navRow(card, R.drawable.ic_forward, "مشاركة التطبيق", "أرسل ملف التطبيق نفسه (بلا أي بيانات شخصية)",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        shareApp();
                    }
                });
        card.addView(divider());
        navRow(card, R.drawable.ic_forward, "مشاركة رابط التحميل", "رابط عام لآخر نسخة من التطبيق",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        UpdatePub.shareLink(SettingsActivity.this);
                    }
                });
        if (!(DevMode.on(this) || Data.adminSessionActive())) {
            return;
        }
        card.addView(divider());
        navRow(card, R.drawable.ic_save, "النسخ الاحتياطي والاستعادة",
                "استعادة وفحص سلامة الملفات (بلا تصدير)",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this, BackupActivity.class));
                    }
                });
        card.addView(divider());
        exportRow(card, "تنزيل الأذكار بصيغة TXT", "awExportText()");
        card.addView(divider());
        exportRow(card, "طباعة / حفظ PDF", "awExportPDF()");
    }

    private void exportRow(LinearLayout card, String title, final String js) {
        navRow(card, R.drawable.ic_save, title, null, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PairBar.openWeb(SettingsActivity.this, js);
            }
        });
    }

    // ---------------------------------------------------------------- update

    private TextView updStatus;
    private android.widget.EditText updInput;

    /** In-app update card, same pattern as the Nova page (Fathy, 29654386): hint,
     *  inline token field, saved status with last 4 chars, four buttons. */
    private void askNotifPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 77);
        }
    }

    // ------------------------------------------------------------ read-aloud packs
    private TextView narrInfo;
    private TextView narrBtnAll;
    private TextView narrBtnStop;
    private TextView narrBtnDel;
    private TextView narrGroups;
    private LinearLayout narrListBox;
    private final android.os.Handler narrPoll = new android.os.Handler();

    private void narrSection() {
        sech("الصوت: قراءة الأوراد بصوت");
        LinearLayout card = card();
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        inner.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        card.addView(inner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView hint = Ui.text(this, "كل ورد ليه أيقونة صوت ذهبية فوق. الصوت بيتنزل لما تضغطها، أو نزّل كل الأصوات مرة واحدة هنا وتسمعها بدون نت.",
                12.5f, Ui.TEXT_DIM);
        hint.setTypeface(Data.typeface());
        inner.addView(hint);
        narrInfo = Ui.text(this, "", 15f, ACCENT);
        narrInfo.setTypeface(Data.typeface());
        narrInfo.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 6));
        inner.addView(narrInfo);

        // 42623131 / 42624600: تنزيلات مفصولة + بحث وتنزيل عنصر واحد
        narrGroups = Ui.text(this, "", 12.5f, Ui.TEXT_DIM);
        narrGroups.setTypeface(Data.typeface());
        narrGroups.setPadding(0, 0, 0, Ui.dp(this, 8));
        inner.addView(narrGroups);

        LinearLayout r0 = new LinearLayout(this);
        r0.setOrientation(LinearLayout.HORIZONTAL);
        r0.addView(updBtn("تنزيل القصائد", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                narrAskGroup(true);
            }
        }));
        r0.addView(updBtn("تنزيل الأوراد", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                narrAskGroup(false);
            }
        }));
        inner.addView(r0);

        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        narrBtnAll = updBtn("تنزيل جميع الأصوات مرة واحدة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                narrAskAll();
            }
        });
        narrBtnStop = updBtn("إيقاف مؤقت", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                NarrService.cancelDownloadAll();
            }
        });
        r1.addView(narrBtnAll);
        r1.addView(narrBtnStop);
        inner.addView(r1);
        LinearLayout r2 = new LinearLayout(this);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        narrBtnDel = updBtn("حذف كل الأصوات المنزّلة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new ImgBuilder(SettingsActivity.this)
                        .setMessage("تحذف كل الأصوات المنزّلة من الموبايل؟ تقدر تنزلها تاني.")
                        .setPositiveButton("حذف", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                Narr.deleteAll(SettingsActivity.this);
                                narrUpdate();
                            }
                        }).setNegativeButton("إلغاء", null).show();
            }
        });
        r2.addView(narrBtnDel);
        inner.addView(r2);

        final EditText search = new EditText(this);
        search.setHint("ابحث باسم الورد أو القصيدة لتنزيلها وحدها…");
        search.setHintTextColor(Ui.TEXT_DIM);
        search.setTextColor(Ui.TEXT_LIGHT);
        search.setTextSize(14f);
        search.setTypeface(Data.typeface());
        search.setSingleLine(true);
        search.setGravity(Gravity.RIGHT);
        search.setBackgroundColor(0x00000000);
        search.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence c, int a, int b, int n) {
            }

            @Override
            public void onTextChanged(CharSequence c, int a, int b, int n) {
                narrRenderList(c.toString());
            }

            @Override
            public void afterTextChanged(android.text.Editable e) {
            }
        });
        inner.addView(search);
        narrListBox = new LinearLayout(this);
        narrListBox.setOrientation(LinearLayout.VERTICAL);
        narrListBox.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        inner.addView(narrListBox);
        Narr.refreshIndex(this, true, new Runnable() {
            @Override
            public void run() {
                narrUpdate();
            }
        });
        narrUpdate();
    }

    private String narrQuery = "";

    private java.util.List<String> narrGroupIds(boolean poems) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (String id : Narr.audioPageIds(this)) {
            if (Narr.isPoemId(id) == poems) {
                out.add(id);
            }
        }
        return out;
    }

    private void narrRenderGroups() {
        if (narrGroups == null) {
            return;
        }
        if (Narr.index(this) == null) {
            narrGroups.setText("");
            return;
        }
        java.util.List<String> w = narrGroupIds(false);
        java.util.List<String> q = narrGroupIds(true);
        int wm = Narr.missingCountIn(this, w), qm = Narr.missingCountIn(this, q);
        String ws = wm == 0 ? "الأوراد: كلها منزّلة ✓ (" + w.size() + ")"
                : "الأوراد: الباقي " + wm + " من " + w.size() + " (" + Narr.size(Narr.missingBytesIn(this, w)) + ")";
        String qs = qm == 0 ? "القصائد: كلها منزّلة ✓ (" + q.size() + ")"
                : "القصائد: الباقي " + qm + " من " + q.size() + " (" + Narr.size(Narr.missingBytesIn(this, q)) + ")";
        narrGroups.setText(ws + "\n" + qs);
    }

    private void narrRenderList(String query) {
        narrQuery = query == null ? "" : query.trim();
        if (narrListBox == null) {
            return;
        }
        narrListBox.removeAllViews();
        if (narrQuery.length() == 0 || Narr.index(this) == null) {
            return;
        }
        int shown = 0;
        for (final String id : Narr.audioPageIds(this)) {
            String label = Data.pageLabel(id);
            if (!label.contains(narrQuery)) {
                continue;
            }
            if (++shown > 40) {
                TextView more = Ui.text(this, "… نتائج أكثر، كمّل الكتابة", 12f, Ui.TEXT_DIM);
                more.setTypeface(Data.typeface());
                narrListBox.addView(more);
                break;
            }
            final boolean got = Narr.downloaded(this, id);
            org.json.JSONObject e = Narr.entry(this, id);
            long bytes = e == null ? 0 : e.optLong("bytes", 0);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));

            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView name = Ui.text(this, label, 14.5f, Ui.TEXT_LIGHT);
            name.setTypeface(Data.typeface());
            texts.addView(name);
            TextView size = Ui.textImg(this, bytes > 0 ? Narr.size(bytes) : "", 11.5f, Ui.TEXT_DIM);
            size.setTypeface(Data.typeface());
            texts.addView(size);
            row.addView(texts, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (got) {
                TextView ok = Ui.textImg(this, "منزّل ✓", 12.5f, Ui.EMERALD);
                ok.setTypeface(Data.typeface());
                row.addView(ok);
            } else if (!Narr.dlRunning) {
                TextView dl = Ui.chip(this, "تنزيل", Theme.withAlpha(Theme.accent(), 0x30));
                dl.setTextColor(Theme.text());
                dl.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (Data.wifiOnlyAudio() && !Data.onWifi(SettingsActivity.this)) {
                            Toast.makeText(SettingsActivity.this,
                                    "التنزيل مقصور على الواي فاي", Toast.LENGTH_LONG).show();
                            return;
                        }
                        java.util.ArrayList<String> one = new java.util.ArrayList<>();
                        one.add(id);
                        NarrService.startDownloadIds(SettingsActivity.this, one);
                        askNotifPermission();
                        narrUpdate();
                    }
                });
                row.addView(dl);
            }
            narrListBox.addView(row);
        }
        if (shown == 0) {
            TextView none = Ui.text(this, "لا توجد نتائج بهذا الاسم.", 12.5f, Ui.TEXT_DIM);
            none.setTypeface(Data.typeface());
            narrListBox.addView(none);
        }
    }

    private void narrAskGroup(final boolean poems) {
        if (Data.wifiOnlyAudio() && !Data.onWifi(this)) {
            Toast.makeText(this, "التنزيل مقصور على الواي فاي", Toast.LENGTH_LONG).show();
            return;
        }
        final java.util.List<String> ids = narrGroupIds(poems);
        int miss = Narr.missingCountIn(this, ids);
        if (Narr.index(this) == null) {
            narrUpdate();
            return;
        }
        if (miss == 0) {
            Toast.makeText(this, "كلها منزّلة بالفعل ✓", Toast.LENGTH_SHORT).show();
            return;
        }
        String msg = "الحجم: " + Narr.size(Narr.missingBytesIn(this, ids))
                + " (" + miss + " " + (poems ? "قصيدة" : "ورد") + ").\n"
                + "التنزيل بيكمل في الخلفية، ولو وقف تقدر تكمله من نفس المكان.";
        new ImgBuilder(this).setTitle(poems ? "تنزيل القصائد" : "تنزيل الأوراد").setMessage(msg)
                .setPositiveButton("ابدأ التنزيل", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        NarrService.startDownloadIds(SettingsActivity.this, ids);
                        askNotifPermission();
                        narrUpdate();
                    }
                }).setNegativeButton("إلغاء", null).show();
    }

    private void narrAskAll() {
        if (Data.wifiOnlyAudio() && !Data.onWifi(this)) {
            Toast.makeText(this, "التنزيل مقصور على الواي فاي", Toast.LENGTH_LONG).show();
            return;
        }
        long miss = Narr.missingBytes(this);
        if (Narr.index(this) == null || Narr.missingCount(this) == 0) {
            narrUpdate();
            return;
        }
        boolean metered = false;
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    getSystemService(CONNECTIVITY_SERVICE);
            metered = cm != null && cm.isActiveNetworkMetered();
        } catch (Throwable ignored) {
        }
        String msg = "الحجم: " + Narr.size(miss) + " (" + Narr.missingCount(this) + " ورد).\n"
                + (metered ? "انت على باقة الموبايل. الأفضل تنزل على الواي فاي.\n" : "الأفضل تكون على الواي فاي.\n")
                + "التنزيل بيكمل في الخلفية، ولو وقف تقدر تكمله من نفس المكان.";
        new ImgBuilder(this).setTitle("تنزيل جميع الأصوات").setMessage(msg)
                .setPositiveButton("ابدأ التنزيل", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        NarrService.startDownloadAll(SettingsActivity.this);
                        askNotifPermission();
                        narrUpdate();
                    }
                }).setNegativeButton("إلغاء", null).show();
    }

    private void narrUpdate() {
        if (narrInfo == null) {
            return;
        }
        narrPoll.removeCallbacksAndMessages(null);
        boolean run = Narr.dlRunning;
        int got = Narr.downloadedCount(this);
        long gb = Narr.downloadedBytes(this);
        long miss = Narr.missingBytes(this);
        StringBuilder sb = new StringBuilder();
        if (run) {
            int pct = Narr.dlBytesTotal > 0 ? (int) (Narr.dlBytes * 100 / Narr.dlBytesTotal) : 0;
            sb.append("جاري التنزيل: ").append(Narr.dlDone).append(" من ").append(Narr.dlTotal)
                    .append(" ورد (").append(pct).append("%)");
        } else if (Narr.index(this) == null) {
            sb.append("فهرس الأصوات لسه مش متاح. اتأكد من النت.");
        } else if (Narr.missingCount(this) == 0) {
            sb.append("كل الأصوات منزّلة (").append(got).append(" ورد، ").append(Narr.size(gb)).append(")");
        } else {
            sb.append("منزّل: ").append(got).append(" ورد (").append(Narr.size(gb)).append("). الباقي: ")
                    .append(Narr.size(miss)).append(" (").append(Narr.missingCount(this)).append(" ورد)");
        }
        if (!run && Narr.dlError.length() > 0) {
            sb.append("\n").append(Narr.dlError);
        }
        narrInfo.setText(sb.toString());
        narrRenderGroups();
        narrRenderList(narrQuery);
        narrBtnAll.setVisibility(run ? View.GONE : View.VISIBLE);
        narrBtnStop.setVisibility(run ? View.VISIBLE : View.GONE);
        narrBtnDel.setVisibility(got > 0 && !run && Data.adminSessionActive() ? View.VISIBLE : View.GONE);
        if (run) {
            narrPoll.postDelayed(new Runnable() {
                @Override
                public void run() {
                    narrUpdate();
                }
            }, 800);
        }
    }

    @Override
    protected void onDestroy() {
        updH.removeCallbacks(updPoll);
        if (isFinishing()) {
            pendingY = -1;
        }
        narrPoll.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void devSection() {
        sech("نسخة مطوّر");
        LinearLayout card = card();
        navRow(card, R.drawable.ic_bulb, "نسخة مطوّر",
                DevMode.on(this) ? "مفعّلة: الأقسام والمزايا الإضافية ظاهرة" : "عادية: اكتب كلمة السر لتفعيل النسخة المطوّرة",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        devDialog();
                    }
                });
    }

    private interface FormOk {
        /** returns an error text to keep the dialog open, or null to close it */
        String ok(String[] vals);
    }

    private TextView formBtn(String label, boolean filled, final android.view.View.OnClickListener click) {
        final int GOLDC = Skin.c(0xFFE0B84A);
        TextView b = new ImgText(this);
        b.setText(label);
        b.setTextSize(16);
        b.setTypeface(Data.typeface(), android.graphics.Typeface.BOLD);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(filled ? Skin.c(0xFF0B3D2E) : GOLDC);
        b.setBackground(filled ? rr(GOLDC, 0, 0, 16) : rr(Skin.c(0x22FFFFFF), Skin.c(0x88E0B84A), 1, 16));
        b.setPadding(Ui.dp(this, 10), Ui.dp(this, 13), Ui.dp(this, 10), Ui.dp(this, 13));
        b.setOnClickListener(click);
        return b;
    }

    /** Emerald and gold form card: title, calm description, bordered password fields with show/hide. */
    private void formDialog(String title, String desc, String[] hints, String okLabel, String extraLabel,
                            final Runnable extra, final FormOk cb) {
        final android.app.Dialog dlg = new android.app.Dialog(this);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        final int GOLDC = Skin.c(0xFFE0B84A);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pd = Ui.dp(this, 20);
        box.setPadding(pd, pd, pd, pd);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Skin.c(0xFF0F5132), Skin.c(0xFF0B3D2E)});
        bg.setCornerRadius(Ui.dp(this, 24));
        bg.setStroke(Ui.dp(this, 1), Skin.c(0x99E0B84A));
        box.setBackground(bg);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(GOLDC);
        t.setTextSize(20);
        t.setTypeface(Data.typeface(), android.graphics.Typeface.BOLD);
        t.setGravity(Gravity.RIGHT);
        box.addView(t);
        TextView d = new TextView(this);
        d.setText(desc);
        d.setTextColor(Skin.c(0xBBFFFFFF));
        d.setTextSize(14);
        d.setTypeface(Data.typeface());
        d.setGravity(Gravity.RIGHT);
        d.setLineSpacing(0, 1.25f);
        d.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 16));
        box.addView(d);
        final EditText[] fs = new EditText[hints.length];
        for (int i = 0; i < hints.length; i++) {
            LinearLayout wrap = new LinearLayout(this);
            wrap.setOrientation(LinearLayout.HORIZONTAL);
            wrap.setGravity(Gravity.CENTER_VERTICAL);
            wrap.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            wrap.setBackground(rr(Skin.c(0x33000000), Skin.c(0x66E0B84A), 1, 14));
            wrap.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 6), 0);
            final EditText e = new EditText(this);
            e.setHint(hints[i]);
            e.setHintTextColor(Skin.c(0x77FFFFFF));
            e.setTextColor(0xFFFFFFFF);
            e.setTextSize(16);
            e.setSingleLine(true);
            e.setBackground(null);
            e.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            e.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 14));
            fs[i] = e;
            wrap.addView(e, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            final TextView eye = new ImgText(this);
            eye.setText("إظهار");
            eye.setTextColor(GOLDC);
            eye.setTextSize(13);
            eye.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
            eye.setOnClickListener(new View.OnClickListener() {
                boolean shown;

                @Override
                public void onClick(View v) {
                    shown = !shown;
                    int sel = e.getSelectionEnd();
                    e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | (shown
                            ? android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                            : android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD));
                    e.setTypeface(Data.typeface());
                    e.setSelection(Math.max(0, sel));
                    eye.setText(shown ? "إخفاء" : "إظهار");
                }
            });
            wrap.addView(eye);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this, 10);
            box.addView(wrap, lp);
        }
        final TextView err = new TextView(this);
        err.setTextColor(Skin.c(0xFFFF8A80));
        err.setTextSize(14);
        err.setTypeface(Data.typeface());
        err.setGravity(Gravity.RIGHT);
        err.setVisibility(View.GONE);
        err.setPadding(0, 0, 0, Ui.dp(this, 8));
        box.addView(err);
        if (extraLabel != null) {
            LinearLayout.LayoutParams xl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            xl.topMargin = Ui.dp(this, 4);
            box.addView(formBtn(extraLabel, false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dlg.dismiss();
                    if (extra != null) {
                        extra.run();
                    }
                }
            }), xl);
        }
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rl.topMargin = Ui.dp(this, 10);
        box.addView(row, rl);
        if (okLabel != null) {
            LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            l1.leftMargin = Ui.dp(this, 5);
            row.addView(formBtn(okLabel, true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    String[] vals = new String[fs.length];
                    for (int i = 0; i < fs.length; i++) {
                        vals[i] = fs[i].getText().toString();
                    }
                    String m = cb.ok(vals);
                    if (m == null) {
                        dlg.dismiss();
                    } else {
                        err.setText(m);
                        err.setVisibility(View.VISIBLE);
                    }
                }
            }), l1);
        }
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        l2.rightMargin = Ui.dp(this, 5);
        row.addView(formBtn(okLabel == null ? "إغلاق" : "إلغاء", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
            }
        }), l2);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        dlg.setContentView(sv);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            dlg.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92f), -2);
            dlg.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        dlg.show();
    }

    private void devDialog() {
        if (DevMode.on(this)) {
            formDialog("نسخة مطوّر", "النسخة المطوّرة مفعّلة على هذا الجهاز.", new String[0],
                    "رجوع للنسخة العادية", null, null, new FormOk() {
                        @Override
                        public String ok(String[] v) {
                            DevMode.lock(SettingsActivity.this);
                            recreate();
                            return null;
                        }
                    });
            return;
        }
        if (!DevMode.isPlaceholder()) {
            Bio.gate(this, "dev", "نسخة مطوّر", new Runnable() {
                public void run() {
                    DevMode.unlockBio(SettingsActivity.this);
                    Toast.makeText(SettingsActivity.this, "تم تفعيل النسخة المطوّرة", Toast.LENGTH_SHORT).show();
                    recreate();
                }
            }, new Runnable() {
                public void run() {
                    devPasswordDialog();
                }
            });
            return;
        }
        devPasswordDialog();
    }

    private void devPasswordDialog() {
        formDialog("نسخة مطوّر",
                DevMode.isPlaceholder() ? "لم تُضبط كلمة السر بعد. اضغط إنشاء بصمة كلمة السر." : "اكتب كلمة السر لتفعيل النسخة المطوّرة.",
                new String[]{"كلمة السر"}, "فتح",
                DevMode.isPlaceholder() ? "إنشاء بصمة كلمة السر" : null,
                new Runnable() {
                    @Override
                    public void run() {
                        fingerprintDialog();
                    }
                }, new FormOk() {
                    @Override
                    public String ok(String[] v) {
                        if (DevMode.unlock(SettingsActivity.this, v[0])) {
                            Bio.arm(SettingsActivity.this, "dev");
                            Toast.makeText(SettingsActivity.this, "تم تفعيل النسخة المطوّرة", Toast.LENGTH_SHORT).show();
                            recreate();
                            return null;
                        }
                        return "كلمة السر غير صحيحة";
                    }
                });
    }

    private void fingerprintDialog() {
        formDialog("إنشاء بصمة كلمة السر",
                "كلمة السر لا تغادر هاتفك. تظهر بصمة مشفرة فقط.",
                new String[]{"كلمة السر التي تختارها", "تأكيد كلمة السر"}, "إنشاء", null, null, new FormOk() {
                    @Override
                    public String ok(String[] v) {
                        if (v[0].length() < 6) {
                            return "كلمة السر قصيرة (6 أحرف على الأقل)";
                        }
                        if (!v[0].equals(v[1])) {
                            return "كلمتا السر غير متطابقتين";
                        }
                        showVerifier(DevMode.makeVerifier(v[0]));
                        return null;
                    }
                });
    }

    private void showVerifier(final String v) {
        final android.app.Dialog dlg = new android.app.Dialog(this);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        final int GOLDC = Skin.c(0xFFE0B84A);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pd = Ui.dp(this, 20);
        box.setPadding(pd, pd, pd, pd);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Skin.c(0xFF0F5132), Skin.c(0xFF0B3D2E)});
        bg.setCornerRadius(Ui.dp(this, 24));
        bg.setStroke(Ui.dp(this, 1), Skin.c(0x99E0B84A));
        box.setBackground(bg);
        TextView t = new TextView(this);
        t.setText("البصمة");
        t.setTextColor(GOLDC);
        t.setTextSize(20);
        t.setTypeface(Data.typeface(), android.graphics.Typeface.BOLD);
        t.setGravity(Gravity.RIGHT);
        box.addView(t);
        TextView tv = new TextView(this);
        tv.setText(v);
        tv.setTextIsSelectable(true);
        tv.setTextColor(0xFFFFFFFF);
        tv.setTextSize(13);
        tv.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        tv.setBackground(rr(Skin.c(0x33000000), Skin.c(0x66E0B84A), 1, 14));
        tv.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = Ui.dp(this, 12);
        box.addView(tv, tl);
        LinearLayout row = new LinearLayout(this);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rl.topMargin = Ui.dp(this, 16);
        box.addView(row, rl);
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        l1.leftMargin = Ui.dp(this, 5);
        row.addView(formBtn("نسخ", true, new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("verifier", v));
                Toast.makeText(SettingsActivity.this, "تم النسخ", Toast.LENGTH_SHORT).show();
            }
        }), l1);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        l2.rightMargin = Ui.dp(this, 5);
        row.addView(formBtn("إغلاق", false, new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                dlg.dismiss();
            }
        }), l2);
        dlg.setContentView(box);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            dlg.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92f), -2);
        }
        dlg.show();
    }

    private void updateSection() {
        sech("تحديث الأوراد");
        LinearLayout card = card();
        toggleRow(card, R.drawable.ic_bulb, "إشعار التحديثات",
                "إشعار لما تنزل نسخة أو محتوى جديد، حتى والتطبيق مقفول", UpdateJob.enabled(this),
                new Runnable() {
                    @Override
                    public void run() {
                        boolean on = !UpdateJob.enabled(SettingsActivity.this);
                        UpdateJob.setEnabled(SettingsActivity.this, on);
                        if (on) {
                            askNotifPermission();
                        }
                    }
                });
        card.addView(divider());
        toggleRow(card, R.drawable.ic_scroll_down, "تحديث تلقائي بالواي فاي",
                "المحتوى يتحدث لوحده والنسخة الجديدة تتنزل في الخلفية لما تكون على واي فاي",
                UpdateJob.autoWifi(this), new Runnable() {
                    @Override
                    public void run() {
                        UpdateJob.setAutoWifi(SettingsActivity.this, !UpdateJob.autoWifi(SettingsActivity.this));
                    }
                });
        card.addView(divider());
        toggleRow(card, R.drawable.ic_scroll_down, "تحديث تلقائي بالبيانات",
                "نفس التحديث التلقائي بس لما تكون على باقة الموبايل (بيستهلك من الباقة)",
                UpdateJob.autoData(this), new Runnable() {
                    @Override
                    public void run() {
                        UpdateJob.setAutoData(SettingsActivity.this, !UpdateJob.autoData(SettingsActivity.this));
                    }
                });
        card.addView(divider());
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        inner.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        card.addView(inner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final boolean adm = DevMode.on(this) || Data.adminSessionActive();
        updVer = Ui.text(this, "الإصدار المثبت: " + Update.currentVersionCode(this)
                + " (" + Update.currentVersionName(this) + ")", 13f, ACCENT);
        updVer.setTypeface(Data.typeface());
        inner.addView(updVer);
        if (adm) {
        updLast = Ui.text(this, Update.lastCheckText(this), 12.5f, Ui.TEXT_DIM);
        updLast.setTypeface(Data.typeface());
        updLast.setPadding(0, Ui.dp(this, 4), 0, 0);
        inner.addView(updLast);
        TextView hint = Ui.text(this, "توكن GitHub (للقراءة بس: على مستودع awrad-app الصلاحية Actions read). بيتحفظ على الموبايل ده بس.",
                12.5f, Ui.TEXT_DIM);
        hint.setTypeface(Data.typeface());
        hint.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 8));
        inner.addView(hint);

        updInput = new android.widget.EditText(this);
        updInput.setHint("الصق التوكن هنا");
        updInput.setHintTextColor(Skin.c(0x668FA6BD));
        updInput.setTextColor(Ui.TEXT_LIGHT);
        updInput.setTextSize(14f);
        updInput.setSingleLine(true);
        updInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        GradientDrawable ibg = new GradientDrawable();
        ibg.setCornerRadius(Ui.dp(this, 16));
        ibg.setColor(Skin.c(0xFF062A24));
        ibg.setStroke(Ui.dp(this, 1), Skin.c(0x22FFFFFF));
        updInput.setBackground(ibg);
        updInput.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        inner.addView(updInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        }
        updStatus = Ui.text(this, "", 18f, Skin.c(0xFF4CAF7A));
        updStatus.setTypeface(Data.typeface(), android.graphics.Typeface.BOLD);
        updStatus.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 6));
        inner.addView(updStatus);
        LinearLayout r0 = btnRow(inner);
        TextView mainBtn = updBtn("تحديث التطبيق", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkUpdate(3);
            }
        });
        r0.addView(mainBtn);
        // modest bump for the whole update card (x1.12, keeps the user's own text scale), then a taller, larger main button
        bumpText(card, 1.12f);
        mainBtn.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, mainBtn.getTextSize() * 1.18f);
        mainBtn.setPadding(Ui.dp(this, 8), Ui.dp(this, 19), Ui.dp(this, 8), Ui.dp(this, 19));
        if (!adm) {
            return;
        }
        refreshTokenStatus();

        LinearLayout r1 = btnRow(inner);
        r1.addView(updBtn("حفظ التوكن", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String t = updInput.getText().toString().trim();
                if (t.length() < 10) {
                    setUpd("الصق التوكن الأول");
                    return;
                }
                Update.setToken(SettingsActivity.this, t);
                updInput.setText("");
                refreshTokenStatus();
                UpdateJob.schedule(SettingsActivity.this);
                askNotifPermission();
            }
        }));
        r1.addView(updBtn("تشيك على آخر نسخة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkUpdate(0);
            }
        }));
        LinearLayout r2 = btnRow(inner);
        r2.addView(updBtn("تحديث المحتوى بس (صغير)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkUpdate(2);
            }
        }));
        r2.addView(updBtn("حمّل وثبّت التطبيق كامل", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkUpdate(1);
            }
        }));
        LinearLayout r3 = btnRow(inner);
        r3.addView(updBtn("افتح التحميل", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openDownload();
            }
        }));
    }

    /** Scales every TextView under v by f, from its current pixel size (keeps whatever text scale is already applied). */
    private void bumpText(View v, float f) {
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, t.getTextSize() * f);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                bumpText(g.getChildAt(i), f);
            }
        }
    }

    private LinearLayout btnRow(LinearLayout parent) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        parent.addView(r, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return r;
    }

    private TextView updBtn(String label, View.OnClickListener click) {
        TextView b = Ui.textImg(this, label, 17f, Ui.TEXT_LIGHT);
        b.setTypeface(Data.typeface(), android.graphics.Typeface.BOLD);
        b.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Ui.dp(this, 16));
        bg.setColor(Skin.c(0xFF0F4A3F));
        b.setBackground(bg);
        b.setPadding(Ui.dp(this, 8), Ui.dp(this, 13), Ui.dp(this, 8), Ui.dp(this, 13));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        b.setLayoutParams(lp);
        b.setOnClickListener(click);
        return b;
    }

    private void refreshTokenStatus() {
        String t = Update.token(this);
        if (t.length() == 0) {
            updStatus.setTextColor(Skin.c(0xFFE0B84A));
            updStatus.setText("لا يوجد توكن محفوظ");
        } else {
            updStatus.setTextColor(Skin.c(0xFF4CAF7A));
            updStatus.setText("محفوظ على الموبايل (آخره " + t.substring(Math.max(0, t.length() - 4)) + ")");
        }
    }

    /** Installs the last downloaded APK if one is cached, else opens the repo's runs page. */
    private void openDownload() {
        java.io.File f = new java.io.File(getCacheDir(), "awrad-update.apk");
        if (f.exists() && f.length() > 0) {
            Update.install(this, f);
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(
                    "https://github.com/" + Update.OWNER + "/" + Update.REPO + "/actions")));
        } catch (Exception e) {
            setUpd("تعذر فتح الرابط");
        }
    }

    private void setUpd(String msg) {
        if (updStatus != null) {
            updStatus.setText(msg);
        }
    }

    private void tokenDialog() {
        final android.widget.EditText input = new android.widget.EditText(this);
        input.setHint("GitHub token (Actions: read)");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new ImgBuilder(this)
                .setTitle("رمز GitHub")
                .setMessage("الصق الرمز مرة واحدة. يحفظ على الجهاز فقط ولا يظهر لأحد.")
                .setView(input)
                .setPositiveButton("حفظ", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        String t = input.getText().toString().trim();
                        if (t.length() > 10) {
                            Update.setToken(SettingsActivity.this, t);
                            recreate();
                        } else {
                            Toast.makeText(SettingsActivity.this, "الرمز غير صالح", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    /** mode 0 = just check and report, 1 = download+install the full APK, 2 = content-only. */
    private void checkUpdate(final int mode) {
        // the manual button always checks right now, whatever the background schedule is
        if (mode == 3 || mode == 0) {
            final android.content.Context appc = getApplicationContext();
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Publish.sync(appc);
                    } catch (Throwable ignored) {
                    }
                    try {
                        NarrNew.scan(appc);
                    } catch (Throwable ignored) {
                    }
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (!isFinishing()) {
                                NarrNew.ask(SettingsActivity.this);
                            }
                        }
                    });
                }
            }).start();
        }
        {
            // القناة العامة (app-latest) هي مرجع تحديثات الـAPK لكل الأجهزة، بتوكن أو بلا
            setUpd("جارٍ الفحص…");
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final org.json.JSONObject pub = UpdatePub.fetchInfo(SettingsActivity.this);
                    final int vc = Update.currentVersionCode(SettingsActivity.this);
                    if (pub == null) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                setUpd(UpdatePub.lastErr.length() > 0 ? UpdatePub.lastErr : "تعذر فحص التحديث، حاول لاحقًا");
                            }
                        });
                        if (Update.token(SettingsActivity.this).length() > 0) {
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    legacyContentCheck(mode);
                                }
                            });
                        }
                        return;
                    }
                    final int pvc = pub.optInt("versionCode");
                    final String pvn = pub.optString("versionName");
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (updVer != null) {
                                updVer.setText("الإصدار المثبت: " + vc + " (" + Update.currentVersionName(SettingsActivity.this)
                                        + ") — أحدث نسخة منشورة: " + pvc + (pvn.length() > 0 ? " (" + pvn + ")" : ""));
                            }
                        }
                    });
                    if (pvc <= vc) {
                        // 1.390: المثبت يغطي المنشور — امسح أي حالة تنزيل قديمة وأظهر آخر نسخة
                        UpdateDl.clearIfInstalled(SettingsActivity.this);
                        Update.recordCheck(SettingsActivity.this, "أنت على آخر نسخة (" + pvc + ")");
                    } else {
                        Update.recordCheck(SettingsActivity.this, "توجد نسخة أحدث (" + pvc + ")");
                    }
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (updLast != null) {
                                updLast.setText(Update.lastCheckText(SettingsActivity.this));
                            }
                        }
                    });
                    if (pvc <= vc) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                setUpd("أنت على أحدث نسخة");
                            }
                        });
                        if (Update.token(SettingsActivity.this).length() > 0) {
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    legacyContentCheck(mode);
                                }
                            });
                        }
                        return;
                    }
                    if (mode != 3) {
                        final boolean cachedReady = UpdatePub.shaOk(
                                new java.io.File(getCacheDir(), "awrad-update.apk"), pub.optString("sha256"));
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                setUpd(cachedReady
                                        ? "النسخة الجديدة (" + pvc + ") منزّلة وجاهزة — اضغط تحديث التطبيق للتثبيت"
                                        : "فيه نسخة جديدة (" + pvc + ") — اضغط تحديث التطبيق");
                            }
                        });
                        return;
                    }
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            setUpd("جارٍ تنزيل النسخة الجديدة…");
                        }
                    });
                    final java.io.File f = new java.io.File(getCacheDir(), "awrad-update.apk");
                    boolean ready = UpdatePub.shaOk(f, pub.optString("sha256"));
                    boolean bg = false;
                    if (!ready) {
                        final UpdateDl.PollState pst = new UpdateDl.PollState();
                        long id = UpdateDl.enqueue(SettingsActivity.this, pub);
                        if (id == -1) {
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    setUpd("تعذر بدء التنزيل — تحقق من الشبكة وأعد المحاولة");
                                }
                            });
                            return;
                        }
                        for (int k = 0; k < 600 && !isFinishing(); k++) {
                            final String line = UpdateDl.statusLine(SettingsActivity.this, pst);
                            if (line != null) {
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        setUpd(line);
                                    }
                                });
                            }
                            if (UpdatePub.shaOk(f, pub.optString("sha256"))) {
                                ready = true;
                                break;
                            }
                            if (getSharedPreferences("awrad", 0).getLong("dm_dl_id", -1) == -1) {
                                break;
                            }
                            try {
                                Thread.sleep(1000);
                            } catch (InterruptedException ie) {
                                break;
                            }
                        }
                        ready = ready || UpdatePub.shaOk(f, pub.optString("sha256"));
                        bg = !ready && getSharedPreferences("awrad", 0).getLong("dm_dl_id", -1) != -1;
                    }
                    final boolean ok = ready;
                    final boolean stillBg = bg;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (stillBg) {
                                setUpd("التنزيل مستمر في الخلفية — سيصلك إشعار عند اكتماله");
                                return;
                            }
                            if (!ok) {
                                setUpd(UpdatePub.lastErr.length() > 0 ? UpdatePub.lastErr
                                        : "تعذر التنزيل — اضغط تحديث التطبيق لإعادة المحاولة");
                                return;
                            }
                            setUpd("اكتمل التنزيل، جارٍ فتح التثبيت…");
                            Update.install(SettingsActivity.this,
                                    new java.io.File(getCacheDir(), "awrad-update.apk"));
                        }
                    });
                }
            }).start();
        }
    }

    /** مسار التوكن القديم: حزم المحتوى الصغيرة فقط — تحديثات الـAPK كلها من القناة العامة (app-latest). */
    private void legacyContentCheck(final int mode) {
        setUpd(mode == 3 ? "جارٍ الفحص…" : "جارٍ التحقق…");
        Update.listArtifacts(this, new Update.Artifacts() {
            @Override
            public void done(java.util.List<Update.Artifact> list, String error) {
                Update.recordCheck(SettingsActivity.this, error != null ? "تعذر الفحص"
                        : Update.describe(SettingsActivity.this, list,
                                Update.packBase(SettingsActivity.this, list)));
                if (updLast != null) {
                    updLast.setText(Update.lastCheckText(SettingsActivity.this));
                }
                if (error != null) {
                    if (error.contains("401") || error.contains("403")) {
                        setUpd("التوكن مرفوض أو منتهي. الصق توكن جديد");
                    } else if (error.contains("404")) {
                        setUpd("لا صلاحية للمستودع. تحقق من صلاحيات التوكن");
                    } else if (error.contains("UnknownHost") || error.contains("Connect")
                            || error.contains("Timeout") || error.contains("Network")) {
                        setUpd("لا يوجد اتصال بالإنترنت");
                    } else {
                        setUpd("تعذر التحقق: " + error);
                    }
                    return;
                }
                int baseRun = Update.packBase(SettingsActivity.this, list);
                Update.Artifact apk = Update.newestApk(list);
                Update.Artifact content = Update.newestContent(list, baseRun);
                boolean newerContent = content != null && content.version > Data.appliedContentVersion();
                boolean codeChanged = content != null && content.codeFor.contains(baseRun);
                boolean newerApk = false; // تحديثات الـAPK كلها من القناة العامة (app-latest)
                // a content pack from the newest build with no code change means the APK adds nothing
                if (newerApk && content != null && !codeChanged && content.runId == apk.runId) {
                    newerApk = false;
                }
                if (!newerApk && !newerContent) {
                    setUpd(mode == 3 ? "أنت على أحدث نسخة" : "أنت على أحدث إصدار");
                    return;
                }
                if (mode == 3) {
                    if (newerApk) {
                        doInstall(apk);
                    } else {
                        doContent(content);
                    }
                    return;
                }
                if (mode == 2) {
                    if (newerContent) {
                        doContent(content);
                    } else {
                        setUpd("مفيش محتوى جديد صغير. فيه إصدار كامل جديد (" + Math.round(apk.sizeBytes / 1048576.0)
                                + " م.ب): استخدم تحميل التطبيق كامل");
                    }
                    return;
                }
                if (mode == 1) {
                    if (newerApk) {
                        doInstall(apk);
                    } else {
                        setUpd("مفيش إصدار كامل جديد. فيه تحديث محتوى صغير: استخدم تحديث المحتوى بس");
                    }
                    return;
                }
                StringBuilder msg = new StringBuilder();
                if (newerContent) {
                    msg.append("متاح تحديث محتوى صغير (نصوص وصور وصوت)");
                    if (codeChanged) {
                        msg.append("، وفيه كمان تغييرات في التطبيق نفسه تحتاج الإصدار الكامل");
                    }
                }
                if (newerApk) {
                    if (msg.length() > 0) {
                        msg.append("\n");
                    }
                    msg.append("متاح إصدار كامل جديد من التطبيق (")
                            .append(Math.round(apk.sizeBytes / 1048576.0)).append(" م.ب)");
                }
                setUpd(msg.toString());
                offerUpdate(newerApk ? apk : null, newerApk, content, newerContent);
            }
        });
    }

    private void offerUpdate(final Update.Artifact apk, boolean newerApk,
                             final Update.Artifact content, boolean newerContent) {
        final java.util.List<String> labels = new java.util.ArrayList<String>();
        final java.util.List<Object[]> actions = new java.util.ArrayList<Object[]>();
        if (newerApk) {
            labels.add("تنزيل وتثبيت التطبيق (" + Math.round(apk.sizeBytes / 1048576.0) + " م.ب)");
            actions.add(new Object[]{"apk", apk});
        }
        if (newerContent) {
            labels.add("تحديث المحتوى فقط (نسخة " + content.version + ")");
            actions.add(new Object[]{"content", content});
        }
        pickerDialog("تحديث متاح", labels.toArray(new String[0]), -1, "لاحقا", null, null,
                new OnPick() {
                    @Override
                    public void onPick(int which) {
                        Object[] pick = actions.get(which);
                        if ("apk".equals(pick[0])) {
                            doInstall((Update.Artifact) pick[1]);
                        } else {
                            doContent((Update.Artifact) pick[1]);
                        }
                    }
                });
    }

    private boolean autoInst;
    private final android.os.Handler updH = new android.os.Handler();
    private final Runnable updPoll = new Runnable() {
        @Override
        public void run() {
            if (UpdateService.running) {
                int pct = Update.dlTotal > 0 ? (int) Math.min(99, Update.dlGot * 100 / Update.dlTotal) : 0;
                setUpd((autoInst ? "بينزّل التحديث " : "بينزّل المحتوى ") + pct + "%");
                updH.postDelayed(this, 500);
                return;
            }
            String r = UpdateService.result;
            if ("apk".equals(r) && autoInst) {
                autoInst = false;
                java.io.File f = new java.io.File(getCacheDir(), "awrad-update.apk");
                if (f.exists() && f.length() > 0) {
                    setUpd("بيثبّت…");
                    Update.install(SettingsActivity.this, f);
                }
            } else if ("content".equals(r)) {
                setUpd("تم تحديث المحتوى");
            } else if ("error".equals(r)) {
                autoInst = false;
                setUpd(UpdateService.message);
            }
        }
    };

    private void doInstall(final Update.Artifact art) {
        UpdateService.start(this, art, true);
        autoInst = true;
        setUpd("فيه نسخة جديدة: بينزّل ثم يثبّت لوحده");
        askNotifPermission();
        if (android.os.Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(this, "اسمح بتثبيت التطبيقات من هذا المصدر عشان التثبيت يتم لوحده", Toast.LENGTH_LONG).show();
            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    android.net.Uri.parse("package:" + getPackageName())));
        }
        updH.removeCallbacks(updPoll);
        updH.postDelayed(updPoll, 500);
    }

    private void doContent(final Update.Artifact art) {
        UpdateService.start(this, art, false);
        autoInst = false;
        setUpd("فيه تحديث محتوى صغير: بينزّل ويتطبق لوحده");
        askNotifPermission();
        updH.removeCallbacks(updPoll);
        updH.postDelayed(updPoll, 500);
    }

    // ---------------------------------------------------------------- admin

    private boolean adminShown;
    private TextView updLast;
    private TextView updVer;

    @Override
    protected void onResume() {
        super.onResume();
        if (autoInst || UpdateService.running) {
            updH.removeCallbacks(updPoll);
            updH.post(updPoll);
        }
        if (updLast != null) {
            UpdateDl.clearIfInstalled(this);
            updLast.setText(Update.lastCheckText(this));
        }
        if (System.currentTimeMillis() - Update.lastCheckAt(this) > 60000) {
            checkUpdate(0);
        }
        if (Data.adminSessionActive()) {
            Data.startAdminSession(); // 1.412: الجلسة تتجدد ما دام فاتحًا الإعدادات
        }
        if (box != null && Data.adminSessionActive() != adminShown) {
            recreate();
        }
    }

    private long lastRenew;

    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        if (Data.adminSessionActive() && System.currentTimeMillis() - lastRenew > 30000) {
            lastRenew = System.currentTimeMillis();
            Data.startAdminSession();
        }
    }

    private void adminLockedSection() {
        sech("المشرف");
        LinearLayout card = card();
        LinearLayout enter = row(card, R.drawable.ic_lock, "تفعيل وضع المشرف",
                "أدوات الإدارة تظهر هنا بعد الدخول");
        addValue(enter, "كلمة المرور", true);
        enter.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                askPassword();
            }
        });
    }

    /** Flat main settings (Fathy, 29604415): admin mode is one entry here; its tools
     *  live on their own page (AdminHubActivity). */
    private void adminSection() {
        sech("المشرف");
        LinearLayout card = card();
        LinearLayout on = row(card, R.drawable.ic_lock, "وضع المشرف مفعّل",
                "جلسة فعالة لمدة " + Data.adminSessionMinutes() + " دقيقة");
        card.addView(divider());
        navRow(card, R.drawable.ic_folder, "مركز المشرف", "كل أدوات وصلاحيات المشرف",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this, AdminHubActivity.class));
                    }
                });
        card.addView(divider());
        navRow(card, R.drawable.ic_edit, "نص إشعار الغياب",
                "تعديل البيتين اللي بيوصلوا بعد ٣ أيام من غير فتح",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        editAbsenceText();
                    }
                });
        card.addView(divider());
        LinearLayout end = row(card, R.drawable.ic_close, "إنهاء وضع المشرف", null);
        end.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Data.endAdminSession();
                recreate();
            }
        });
    }

    private static final int NAME_C = 0xFF8FE3C2;

    /** One about paragraph; the Sheikh's name is coloured and bold, the wording is untouched. */
    private TextView aboutPara(String text, float sp, int color, boolean center, float spacing) {
        TextView t = new TextView(this);
        android.text.SpannableString sp2 = new android.text.SpannableString(text);
        String[] names = {"شيخنا", "أبو الإخلاص", "الشيخ"};
        for (int k = 0; k < names.length; k++) {
            int from = 0;
            while (true) {
                int at = text.indexOf(names[k], from);
                if (at < 0) {
                    break;
                }
                sp2.setSpan(new android.text.style.ForegroundColorSpan(Skin.c(NAME_C)), at, at + names[k].length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sp2.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), at, at + names[k].length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                from = at + names[k].length();
            }
        }
        t.setText(sp2);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        t.setTextAlignment(center ? View.TEXT_ALIGNMENT_CENTER : View.TEXT_ALIGNMENT_VIEW_START);
        t.setLineSpacing(0, spacing);
        t.setTextColor(Skin.c(color));
        t.setTextSize(sp);
        return t;
    }

    /** Soft rounded panel inside the about card, optional gold bar on the reading-start side. */
    private LinearLayout aboutPanel(LinearLayout card, int fill, int stroke, int topMarginDp) {
        LinearLayout pn = new LinearLayout(this);
        pn.setOrientation(LinearLayout.VERTICAL);
        pn.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Ui.dp(this, 16));
        bg.setColor(Skin.c(fill));
        if (stroke != 0) {
            bg.setStroke(Ui.dp(this, 1), Skin.c(stroke));
        }
        pn.setBackground(bg);
        pn.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, topMarginDp);
        card.addView(pn, lp);
        return pn;
    }

    private static boolean isDua(String s) {
        return s.startsWith("نسأل الله تعالى") || s.startsWith("اللهم ") || s.startsWith("وصلى الله");
    }

    private void aboutRule(LinearLayout card, int topDp, int botDp) {
        View ln = new View(this);
        ln.setBackgroundColor(Skin.c(0x55E0B84A));
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 2));
        ll.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        ll.topMargin = Ui.dp(this, topDp);
        ll.bottomMargin = Ui.dp(this, botDp);
        card.addView(ln, ll);
    }

    private void aboutSection() {
        sech("عن التطبيق");
        LinearLayout card = card();
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18));
        final int CREAM = 0xFFF5F0E1;
        final int GOLD = 0xFFE0B84A;
        String[] ps = AboutText.PARAS;
        int n = ps.length;
        for (int i = 0; i < n; i++) {
            String s = ps[i];
            boolean head = s.startsWith("يا أحباب الطريق");
            boolean last = i == n - 1;
            boolean unity = s.startsWith("وإنما الغاية من هذا العمل");
            boolean dua = isDua(s);
            if (i == 0) {
                // opening paragraph: a touch larger, with a gold bar before it
                TextView t = aboutPara(s, 16.5f, CREAM, false, 1.5f);
                card.addView(t, new LinearLayout.LayoutParams(-1, -2));
                aboutRule(card, 12, 4);
            } else if (head) {
                aboutRule(card, 14, 10);
                TextView t = aboutPara(s, 19, GOLD, true, 1.3f);
                t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
                card.addView(t, new LinearLayout.LayoutParams(-1, -2));
                View sp = new View(this);
                card.addView(sp, new LinearLayout.LayoutParams(-1, Ui.dp(this, 8)));
            } else if (unity) {
                LinearLayout pn = aboutPanel(card, 0x22E0B84A, 0x55E0B84A, 4);
                pn.addView(aboutPara(s, 15.5f, CREAM, false, 1.5f), new LinearLayout.LayoutParams(-1, -2));
            } else if (dua) {
                // the three closing du'as share one tinted panel
                LinearLayout pn = aboutPanel(card, 0x1AFFFFFF, 0x22FFFFFF, 10);
                int j = i;
                while (j < n - 1 && isDua(ps[j])) {
                    TextView d = aboutPara(ps[j], 15, CREAM, false, 1.5f);
                    LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, -2);
                    dl.bottomMargin = Ui.dp(this, (j + 1 < n - 1 && isDua(ps[j + 1])) ? 10 : 0);
                    pn.addView(d, dl);
                    j++;
                }
                i = j - 1;
            } else if (last) {
                aboutRule(card, 16, 10);
                TextView t = aboutPara(s, 13.5f, GOLD, true, 1.5f);
                card.addView(t, new LinearLayout.LayoutParams(-1, -2));
            } else {
                TextView t = aboutPara(s, 15, CREAM, false, 1.5f);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = Ui.dp(this, 10);
                card.addView(t, lp);
            }
        }
        if (DevMode.on(this) || Data.adminSessionActive()) {
            int vc = 0;
            try {
                vc = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
            } catch (Exception ignored) {
            }
            TextView v = new TextView(this);
            v.setText("v" + vc);
            v.setTextColor(Skin.c(0x88F5F0E1));
            v.setTextSize(10);
            v.setGravity(android.view.Gravity.CENTER);
            card.addView(v, new LinearLayout.LayoutParams(-1, -2));
        }
        /* سطر تشخيص صغير بلا أي زر: آخر فحص لقناة المحتوى ونتيجته */
        try {
            int vc2 = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
            TextView d = new TextView(this);
            d.setText("نسخة " + vc2 + " · محتوى " + Data.appliedContentVersion() + "\nآخر فحص للمحتوى: "
                    + ContentUpdater.lastCheckLabel(this));
            d.setTextColor(Skin.c(0x66F5F0E1));
            d.setTextSize(10);
            d.setGravity(android.view.Gravity.CENTER);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, -2);
            dl.topMargin = Ui.dp(this, 12);
            card.addView(d, dl);
        } catch (Throwable ignored) {
        }
    }

    // ---------------------------------------------------------------- bottom

    private void bottomBar() {
        sech("إعادة الضبط");
        LinearLayout card = card();
        LinearLayout r = row(card, R.drawable.ic_restore, "استعادة الإعدادات الافتراضية",
                "تعود إعدادات القراءة والعرض والصوت إلى الأصل");
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new ImgBuilder(SettingsActivity.this)
                        .setTitle("استعادة الافتراضات")
                        .setMessage("تعود كل إعدادات القراءة والعرض والصوت إلى الوضع الأصلي.")
                        .setPositiveButton("استعادة", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                Data.resetReaderSettings();
                                recreate();
                            }
                        })
                        .setNegativeButton("إلغاء", null)
                        .show();
            }
        });
    }

    /** Fixed full-width light-blue save button. Settings apply as you change them,
     *  so this confirms and closes. */
    private View saveBar() {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(PAGE_BG);
        wrap.setPadding(Ui.dp(this, 36), Ui.dp(this, 6), Ui.dp(this, 36), Ui.dp(this, 8));
        TextView b = Ui.textImg(this, "حفظ", 15f, Skin.c(0xFF2B1C02));
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Ui.dp(this, 28));
        g.setColor(Skin.c(0xFFE6C36A));
        b.setBackground(g);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Toast.makeText(SettingsActivity.this, "تم حفظ الإعدادات", Toast.LENGTH_SHORT).show();
                finish();
            }
        });
        wrap.addView(b, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 40)));
        return wrap;
    }

    // ---------------------------------------------------------------- dialogs

    // ---------------------------------------------------------------- shared slider
    // 42615530: نوافذ السلايدر بشكل واحد: مسار أثخن ومقبض ذهبي أكبر أسهل في السحب،
    // رقم القيمة يتحدث أثناء السحب، معاينة حية تحته، وزرّا حفظ/إلغاء بستايل التطبيق.

    private interface ValueLabel {
        String label(int progress);
    }

    private interface PreviewApply {
        void apply(int progress);
    }

    private interface OnSliderSave {
        void onSave(int progress);
    }

    private void previewCard(View v) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.dark() ? 0x14FFFFFF : 0xFFF0F4F3);
        bg.setCornerRadius(Ui.dp(this, 12));
        v.setBackground(bg);
        int pad = Ui.dp(this, 12);
        v.setPadding(pad, pad, pad, pad);
    }

    /** 1.428 (Fathy): 40 بطيء / 28 متوسط / 16 سريع - ms between the reader's 1px steps. */
    private static String scrollSpeedName(int ms) {
        return ms >= 32 ? "بطيء" : (ms <= 17 ? "سريع" : "متوسط");
    }

    private void scrollSpeedDialog() {
        final int[] opts = {40, 23, 12};
        final String[] names = {"بطيء", "متوسط", "سريع"};
        new android.app.AlertDialog.Builder(this)
                .setTitle("سرعة التمرير")
                .setItems(names, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int which) {
                        Data.setScrollSpeedMs(opts[which]);
                        recreate();
                    }
                })
                .show();
    }

    private void sliderDialog(String title, int max, int start,
                              final ValueLabel label, final View previewView,
                              final PreviewApply apply, final OnSliderSave save) {
        final boolean dark = Theme.dark();
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = Ui.dp(this, 20);
        wrap.setPadding(p, Ui.dp(this, 18), p, Ui.dp(this, 14));

        final TextView value = new TextView(this);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        value.setTextColor(ACCENT);
        value.setTypeface(Typeface.DEFAULT_BOLD);
        value.setGravity(Gravity.CENTER);
        wrap.addView(value);

        final SeekBar bar = new SeekBar(this);
        bar.setMax(max);
        bar.setProgress(start);
        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setColor(ACCENT);
        thumb.setSize(Ui.dp(this, 26), Ui.dp(this, 26));
        thumb.setStroke(Ui.dp(this, 2), dark ? 0xFF20242A : 0xFFFFFFFF);
        bar.setThumb(thumb);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setColor(dark ? 0x33FFFFFF : 0x22000000);
        trackBg.setCornerRadius(Ui.dp(this, 3));
        GradientDrawable trackFg = new GradientDrawable();
        trackFg.setColor(ACCENT);
        trackFg.setCornerRadius(Ui.dp(this, 3));
        android.graphics.drawable.ClipDrawable prog = new android.graphics.drawable.ClipDrawable(
                trackFg, Gravity.LEFT, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{trackBg, prog});
        layers.setId(0, android.R.id.background);
        layers.setId(1, android.R.id.progress);
        int th = Ui.dp(this, 6);
        layers.setLayerHeight(0, th);
        layers.setLayerHeight(1, th);
        layers.setLayerGravity(0, Gravity.CENTER_VERTICAL);
        layers.setLayerGravity(1, Gravity.CENTER_VERTICAL);
        bar.setProgressDrawable(layers);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.setMargins(0, Ui.dp(this, 12), 0, 0);
        wrap.addView(bar, slp);

        if (previewView != null) {
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            plp.setMargins(0, Ui.dp(this, 14), 0, 0);
            wrap.addView(previewView, plp);
        }

        final AlertDialog dialog = new ImgBuilder(this)
                .setTitle(title)
                .setView(wrap)
                .create();

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView cancel = new ImgText(this);
        cancel.setText("إلغاء");
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        cancel.setTypeface(Typeface.DEFAULT_BOLD);
        cancel.setTextColor(dark ? 0xFFEFEFEF : 0xFF1C2320);
        cancel.setGravity(Gravity.CENTER);
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(dark ? 0x14FFFFFF : 0x0F000000);
        cbg.setCornerRadius(Ui.dp(this, 24));
        cbg.setStroke(Ui.dp(this, 1), dark ? 0x44FFFFFF : 0x33000000);
        cancel.setBackground(cbg);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        clp.setMarginEnd(Ui.dp(this, 8));
        btns.addView(cancel, clp);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        TextView ok = new ImgText(this);
        ok.setText("حفظ");
        ok.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        ok.setTypeface(Typeface.DEFAULT_BOLD);
        ok.setTextColor(Skin.c(0xFF2B1C02));
        ok.setGravity(Gravity.CENTER);
        GradientDrawable obg = new GradientDrawable();
        obg.setColor(Skin.c(0xFFE6C36A));
        obg.setCornerRadius(Ui.dp(this, 24));
        ok.setBackground(obg);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        olp.setMarginStart(Ui.dp(this, 8));
        btns.addView(ok, olp);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save.onSave(bar.getProgress());
                dialog.dismiss();
            }
        });

        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 48));
        blp.setMargins(0, Ui.dp(this, 16), 0, 0);
        wrap.addView(btns, blp);

        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                value.setText(label.label(progress));
                if (apply != null) {
                    apply.apply(progress);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
            }
        });
        value.setText(label.label(start));
        if (apply != null) {
            apply.apply(start);
        }
        dialog.show();
    }

    private void fontSizeDialog() {
        final TextView pv = new TextView(this);
        pv.setText("بسم الله الرحمن الرحيم");
        pv.setTypeface(Data.typeface());
        pv.setTextColor(Theme.dark() ? 0xFFEFEFEF : 0xFF1C2320);
        pv.setGravity(Gravity.CENTER);
        previewCard(pv);
        sliderDialog("حجم الخط الافتراضي", 15, (int) ((Data.fontSize() - 14) / 2),
                new ValueLabel() {
                    @Override
                    public String label(int progress) {
                        return String.valueOf(14 + progress * 2);
                    }
                }, pv, new PreviewApply() {
                    @Override
                    public void apply(int progress) {
                        pv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f + progress * 2f);
                    }
                }, new OnSliderSave() {
                    @Override
                    public void onSave(int progress) {
                        Data.setFontSize(14f + progress * 2f);
                        recreate();
                    }
                });
    }

    private void paraDialog() {
        final LinearLayout pv = new LinearLayout(this);
        pv.setOrientation(LinearLayout.VERTICAL);
        int ink = Theme.dark() ? 0xFFEFEFEF : 0xFF1C2320;
        TextView a = new TextView(this);
        a.setText("بسم الله الرحمن الرحيم");
        a.setTypeface(Data.typeface());
        a.setTextColor(ink);
        a.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        a.setGravity(Gravity.RIGHT);
        final View spacer = new View(this);
        TextView b = new ImgText(this);
        b.setText("بسم الله الرحمن الرحيم");
        b.setTypeface(Data.typeface());
        b.setTextColor(ink);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        b.setGravity(Gravity.RIGHT);
        pv.addView(a);
        pv.addView(spacer, new LinearLayout.LayoutParams(1, 1));
        pv.addView(b);
        previewCard(pv);
        sliderDialog("المسافة بين الفقرات", 48, Data.paragraphSpacing(),
                new ValueLabel() {
                    @Override
                    public String label(int progress) {
                        return String.valueOf(progress);
                    }
                }, pv, new PreviewApply() {
                    @Override
                    public void apply(int progress) {
                        spacer.setLayoutParams(new LinearLayout.LayoutParams(1,
                                Ui.dp(SettingsActivity.this, Math.max(progress, 1))));
                    }
                }, new OnSliderSave() {
                    @Override
                    public void onSave(int progress) {
                        Data.setParagraphSpacing(progress);
                        recreate();
                    }
                });
    }

    // ---------------------------------------------------------------- dialogs

    // ---------------------------------------------------------------- shared picker
    // 42612345 / 42613409 / 42614198 / 42614954: قوائم الاختيار في الإعدادات كلها
    // بشكل واحد: صف مستقل بحواف ناعمة لكل خيار، المحدد عليه علامة صح وإطار مميز،
    // معاينة صغيرة عند اللزوم، والنافذة تتمرر لو طالت.

    private interface OnPick {
        void onPick(int which);
    }

    private interface RowStyler {
        void style(TextView tv, int idx, boolean sel);
    }

    private interface RowLead {
        View lead(int idx); // معاينة صغيرة في بداية الصف (اختياري)
    }

    private void pickerDialog(String title, final String[] names, final int current,
                              String cancel, final RowLead lead, final RowStyler styler,
                              final OnPick pick) {
        ScrollView scroller = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = Ui.dp(this, 10);
        content.setPadding(p, p, p, p);
        scroller.addView(content);
        final AlertDialog dialog = new ImgBuilder(this)
                .setTitle(title)
                .setView(scroller)
                .setNegativeButton(cancel, null)
                .create();
        boolean dark = Theme.dark();
        int rowBg = dark ? 0x16FFFFFF : 0xFFF0F4F3;
        int ink = dark ? 0xFFEFEFEF : 0xFF1C2320;
        int gap = Ui.dp(this, 8);
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            final boolean sel = idx == current;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(sel ? (dark ? 0x26D8B45A : 0x1FD8B45A) : rowBg);
            bg.setCornerRadius(Ui.dp(this, 14));
            if (sel) {
                bg.setStroke(Ui.dp(this, 2), ACCENT);
            }
            row.setBackground(bg);
            int ip = Ui.dp(this, 12);
            row.setPadding(ip, Ui.dp(this, 14), ip, Ui.dp(this, 14));

            if (lead != null) {
                View lv = lead.lead(idx);
                if (lv != null) {
                    LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                            Ui.dp(this, 26), Ui.dp(this, 26));
                    llp.setMarginEnd(Ui.dp(this, 10));
                    row.addView(lv, llp);
                }
            }
            TextView tv = new TextView(this);
            tv.setText(names[idx]);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f);
            tv.setTextColor(sel ? ACCENT : ink);
            tv.setGravity(Gravity.RIGHT);
            if (styler != null) {
                styler.style(tv, idx, sel);
            }
            row.addView(tv, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            if (sel) {
                TextView chk = new TextView(this);
                chk.setText("\u2713");
                chk.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
                chk.setTextColor(ACCENT);
                chk.setTypeface(null, Typeface.BOLD);
                chk.setPadding(Ui.dp(this, 10), 0, 0, 0);
                row.addView(chk);
            }
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pick.onPick(idx);
                    dialog.dismiss();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, gap);
            content.addView(row, lp);
        }
        dialog.show();
    }

    /** معاينة مصغرة لمحاذاة النص: ثلاثة أسطر توضح يمين/وسط/ضبط/يسار. */
    private static class AlignIconView extends View {
        private final int mode;
        private final android.graphics.Paint paint =
                new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        AlignIconView(android.content.Context c, int mode) {
            super(c);
            this.mode = mode;
            paint.setColor(0xFF9AA5A0);
            paint.setStrokeWidth(Ui.dp(c, 2));
            paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            int w = getWidth(), h = getHeight();
            float[] fracs = {1f, 0.68f, 0.84f};
            float y = h * 0.24f;
            float step = h * 0.26f;
            for (int li = 0; li < 3; li++) {
                float len = w * (mode == 2 ? 1f : fracs[li]);
                float x0;
                if (mode == 1) {
                    x0 = (w - len) / 2f;
                } else if (mode == 3) {
                    x0 = 0;
                } else {
                    x0 = w - len;
                }
                canvas.drawLine(x0, y, x0 + len, y, paint);
                y += step;
            }
        }
    }

    /** عينة لون دائرية لقوائم ألوان النص/الخلفية. */
    private static class SwatchView extends View {
        private final android.graphics.Paint fill =
                new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint ring =
                new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        SwatchView(android.content.Context c, int color) {
            super(c);
            fill.setStyle(android.graphics.Paint.Style.FILL);
            fill.setColor(color);
            ring.setStyle(android.graphics.Paint.Style.STROKE);
            ring.setStrokeWidth(Ui.dp(c, 1));
            ring.setColor(0x889AA5A0);
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            float r = Math.min(getWidth(), getHeight()) / 2f - ring.getStrokeWidth() - 1;
            canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, r, fill);
            canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, r, ring);
        }
    }

    private void fontDialog() {
        final String[] names = Data.FONT_NAMES;
        pickerDialog("نوع الخط", names, Data.fontIndex(), "إلغاء", null, new RowStyler() {
            @Override
            public void style(TextView tv, int idx, boolean sel) {
                tv.setText("بسم الله الرحمن الرحيم  ·  " + names[idx]);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f);
                try {
                    tv.setTypeface(Typeface.createFromAsset(getAssets(),
                            "fonts/" + Data.FONT_FILES[idx]));
                } catch (Throwable ignored) {
                }
            }
        }, new OnPick() {
            @Override
            public void onPick(int which) {
                Data.setFontIndex(which);
                recreate();
            }
        });
    }

    private void askPassword() {
        Pin.gate(this, new Runnable() {
            public void run() {
                Data.startAdminSession();
                Toast.makeText(SettingsActivity.this,
                        "تم تفعيل وضع المشرف لمدة " + Data.adminSessionMinutes() + " دقيقة",
                        Toast.LENGTH_SHORT).show();
                startActivity(new Intent(SettingsActivity.this, AdminHubActivity.class));
            }
        });
    }

    /** Admin edit of the absence notification text (Fathy, 42698221); empty resets to the bundled verses. */
    private void editAbsenceText() {
        final EditText input = new EditText(this);
        input.setText(Absence.currentText(this));
        input.setMinLines(3);
        input.setGravity(Gravity.TOP | Gravity.RIGHT);
        input.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        new ImgBuilder(this)
                .setTitle("نص إشعار الغياب")
                .setView(input)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        Data.setAbsenceText(input.getText().toString());
                        Toast.makeText(SettingsActivity.this, "تم الحفظ", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNeutralButton("استعادة الافتراضي", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        Data.setAbsenceText(null);
                        Toast.makeText(SettingsActivity.this, "رجع النص الافتراضي", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void spacingDialog() {
        final TextView pv = new TextView(this);
        pv.setText("بسم الله الرحمن الرحيم\nبسم الله الرحمن الرحيم\nبسم الله الرحمن الرحيم");
        pv.setTypeface(Data.typeface());
        pv.setTextColor(Theme.dark() ? 0xFFEFEFEF : 0xFF1C2320);
        pv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        pv.setGravity(Gravity.RIGHT);
        previewCard(pv);
        sliderDialog("تباعد الأسطر", 10, (int) ((Data.lineSpacing() - 1.0f) * 10),
                new ValueLabel() {
                    @Override
                    public String label(int progress) {
                        return String.format(java.util.Locale.US, "%.2f", 1.0f + progress / 10f);
                    }
                }, pv, new PreviewApply() {
                    @Override
                    public void apply(int progress) {
                        pv.setLineSpacing(0, 1.0f + progress / 10f);
                    }
                }, new OnSliderSave() {
                    @Override
                    public void onSave(int progress) {
                        Data.setLineSpacing(1.0f + progress / 10f);
                        recreate();
                    }
                });
    }

    private void colorDialog(final boolean text) {
        final String[] names = text ? Data.TEXT_COLORS : Data.BG_COLORS;
        pickerDialog(text ? "لون النص" : "لون الخلفية", names,
                text ? Data.textColorIndex() : Data.bgIndex(), "إلغاء", new RowLead() {
            @Override
            public View lead(int idx) {
                int c = text ? Data.textValueAt(idx) : Data.bgValueAt(idx);
                return new SwatchView(SettingsActivity.this, c);
            }
        }, null, new OnPick() {
            @Override
            public void onPick(int which) {
                if (text) {
                    Data.setTextColor(which);
                } else {
                    Data.setBg(which);
                }
                recreate();
            }
        });
    }

    // ------------------------------------------------------- prayer alerts
    private void prSet(String k, boolean v) {
        PrayerAlerts.sp(this).edit().putBoolean(k, v).apply();
        PrayerAlerts.schedule(this);
    }

    private void prSetInt(String k, int v) {
        PrayerAlerts.sp(this).edit().putInt(k, v).apply();
        PrayerAlerts.schedule(this);
        recreate();
    }

    private android.media.MediaPlayer pvMp;
    private android.speech.tts.TextToSpeech pvTts;
    private int pvType = -1; // العنصر الذي يعمل الآن (42630200)
    private Runnable pvRefresh;
    private android.widget.ProgressBar pvBar;
    private final android.os.Handler pvH = new android.os.Handler();
    private final Runnable pvTick = new Runnable() {
        @Override
        public void run() {
            try {
                if (pvMp != null && pvBar != null && pvMp.isPlaying()) {
                    pvBar.setProgress(pvMp.getCurrentPosition());
                    pvH.postDelayed(this, 250);
                }
            } catch (Throwable ignored) {
            }
        }
    };

    private void pvStop() {
        pvType = -1;
        pvH.removeCallbacks(pvTick);
        if (pvBar != null) {
            pvBar.setVisibility(View.GONE);
            pvBar = null;
        }
        try {
            if (pvMp != null) {
                pvMp.release();
            }
        } catch (Throwable ignored) {
        }
        pvMp = null;
        try {
            if (pvTts != null) {
                pvTts.stop();
            }
        } catch (Throwable ignored) {
        }
        if (pvRefresh != null) {
            pvRefresh.run();
        }
    }

    private void pvPlay(int type, android.widget.ProgressBar bar) {
        pvStop();
        pvType = type;
        pvBar = bar;
        try {
            if (type == PrayerAlerts.T_SPOKEN) {
                if (pvTts == null) {
                    pvTts = new android.speech.tts.TextToSpeech(this, new android.speech.tts.TextToSpeech.OnInitListener() {
                        @Override
                        public void onInit(int st) {
                            try {
                                pvTts.setLanguage(new java.util.Locale("ar"));
                                pvTts.setOnUtteranceProgressListener(
                                        new android.speech.tts.UtteranceProgressListener() {
                                            @Override
                                            public void onStart(String id) {
                                            }

                                            @Override
                                            public void onDone(String id) {
                                                pvH.post(new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        pvStop();
                                                    }
                                                });
                                            }

                                            @Override
                                            public void onError(String id) {
                                                onDone(id);
                                            }
                                        });
                                pvTts.speak(PrayerAlerts.spokenText(SettingsActivity.this, 1), android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "pv");
                            } catch (Throwable ignored) {
                            }
                        }
                    });
                } else {
                    pvTts.speak(PrayerAlerts.spokenText(this, 1), android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "pv");
                }
            } else if (type == PrayerAlerts.T_ADHAN) {
                String u = PrayerAlerts.adhanUri(this, false);
                if (u.length() == 0) {
                    pvStop();
                    android.widget.Toast.makeText(this, "اختر صوت الأذان أولاً", android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                pvMp = new android.media.MediaPlayer();
                pvMp.setDataSource(this, android.net.Uri.parse(u));
                pvMp.prepare();
                pvMp.start();
            } else if (type == PrayerAlerts.T_PLAIN) {
                pvMp = new android.media.MediaPlayer();
                pvMp.setDataSource(this, android.net.Uri.parse("android.resource://" + getPackageName() + "/" + R.raw.prayer_tone));
                pvMp.prepare();
                pvMp.start();
            }
            if (pvMp != null) {
                pvMp.setOnCompletionListener(new android.media.MediaPlayer.OnCompletionListener() {
                    @Override
                    public void onCompletion(android.media.MediaPlayer mp) {
                        pvStop();
                    }
                });
                if (pvBar != null && pvMp.getDuration() > 3000) {
                    pvBar.setMax(pvMp.getDuration());
                    pvBar.setProgress(0);
                    pvBar.setVisibility(View.VISIBLE);
                    pvH.postDelayed(pvTick, 250);
                }
            }
        } catch (Throwable e) {
            android.widget.Toast.makeText(this, "تعذّر تشغيل المعاينة", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private android.graphics.drawable.GradientDrawable rr(int fill, int stroke, int sw, float r) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(Ui.dp(this, r));
        if (sw > 0) {
            g.setStroke(Ui.dp(this, sw), stroke);
        }
        return g;
    }

    /** Emerald and gold picker: a radio card per option, optional preview button. */
    private void prSheet(String title, String[] items, String[] subs, final int[] vals, final String key,
                         int cur, final boolean preview) {
        final android.app.Dialog dlg = new android.app.Dialog(this);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        final int GOLDC = Skin.c(0xFFE0B84A);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pd = Ui.dp(this, 18);
        box.setPadding(pd, pd, pd, pd);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Skin.c(0xFF0F5132), Skin.c(0xFF0B3D2E)});
        bg.setCornerRadius(Ui.dp(this, 24));
        bg.setStroke(Ui.dp(this, 1), Skin.c(0x99E0B84A));
        box.setBackground(bg);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(GOLDC);
        t.setTextSize(19);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setPadding(Ui.dp(this, 4), 0, 0, Ui.dp(this, 4));
        box.addView(t);
        View line = new View(this);
        line.setBackgroundColor(Skin.c(0x55E0B84A));
        LinearLayout.LayoutParams lp0 = new LinearLayout.LayoutParams(-1, Ui.dp(this, 1));
        lp0.bottomMargin = Ui.dp(this, 10);
        box.addView(line, lp0);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        final TextView[] pbs = new TextView[items.length];
        final View[] cardVs = new View[items.length];
        final View[] radioVs = new View[items.length];
        final int[] curH = {cur};
        final boolean[] changedH = {false};
        final android.widget.ProgressBar[] bars = new android.widget.ProgressBar[items.length];
        for (int i = 0; i < items.length; i++) {
            final int ii = i;
            boolean sel = vals[i] == cur;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(android.view.Gravity.CENTER_VERTICAL);
            card.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
            card.setBackground(rr(sel ? Skin.c(0x33E0B84A) : Skin.c(0x22FFFFFF), sel ? GOLDC : Skin.c(0x33FFFFFF), sel ? 2 : 1, 16));
            cardVs[ii] = card;
            View radio = new View(this);
            android.graphics.drawable.GradientDrawable rd = new android.graphics.drawable.GradientDrawable();
            rd.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            rd.setColor(sel ? GOLDC : Skin.c(0x00000000));
            rd.setStroke(Ui.dp(this, 2), sel ? GOLDC : Skin.c(0x88E0B84A));
            radio.setBackground(rd);
            radioVs[ii] = radio;
            card.addView(radio, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
            LinearLayout tx = new LinearLayout(this);
            tx.setOrientation(LinearLayout.VERTICAL);
            TextView a = new TextView(this);
            a.setText(items[i]);
            a.setTextColor(Skin.c(0xFFF5F0E1));
            a.setTextSize(16);
            tx.addView(a);
            if (subs != null && subs[i] != null && subs[i].length() > 0) {
                TextView sb = new TextView(this);
                sb.setText(subs[i]);
                sb.setTextColor(Skin.c(0xFF9FB8AC));
                sb.setTextSize(12);
                tx.addView(sb);
            }
            // 42630200: شريط تقدم صغير يظهر مع الأصوات الطويلة
            android.widget.ProgressBar pg = new android.widget.ProgressBar(this, null,
                    android.R.attr.progressBarStyleHorizontal);
            pg.setVisibility(View.GONE);
            pg.setProgressTintList(android.content.res.ColorStateList.valueOf(GOLDC));
            pg.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Skin.c(0x33FFFFFF)));
            bars[ii] = pg;
            LinearLayout.LayoutParams pgl = new LinearLayout.LayoutParams(-1, Ui.dp(this, 4));
            pgl.topMargin = Ui.dp(this, 6);
            tx.addView(pg, pgl);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
            tl.leftMargin = Ui.dp(this, 12);
            tl.rightMargin = Ui.dp(this, 12);
            card.addView(tx, tl);
            if (preview && vals[i] != PrayerAlerts.T_SILENT) {
                final TextView pb = new ImgText(this);
                pb.setText("\u25B6");
                pb.setTextColor(Skin.c(0xFF0B3D2E));
                pb.setTextSize(14);
                pb.setGravity(android.view.Gravity.CENTER);
                pb.setBackground(rr(GOLDC, 0, 0, 20));
                pbs[ii] = pb;
                pb.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (pvType == vals[ii] && pvType != -1) {
                            pvStop(); // ضغطة ثانية = إيقاف
                        } else {
                            pvPlay(vals[ii], bars[ii]);
                        }
                        if (pvRefresh != null) {
                            pvRefresh.run();
                        }
                    }
                });
                card.addView(pb, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
            }
            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (preview && (vals[ii] == PrayerAlerts.T_ADHAN || vals[ii] == PrayerAlerts.T_PLAIN)) {
                        // edit 4: picking the adhan or the normal tone plays it right away; the sheet stays open
                        // so the sound is heard, the screen refreshes when the sheet closes
                        PrayerAlerts.sp(SettingsActivity.this).edit().putInt(key, vals[ii]).apply();
                        PrayerAlerts.schedule(SettingsActivity.this);
                        curH[0] = vals[ii];
                        changedH[0] = true;
                        pvPlay(vals[ii], bars[ii]);
                        if (pvRefresh != null) {
                            pvRefresh.run();
                        }
                        return;
                    }
                    pvStop();
                    dlg.dismiss();
                    prSetInt(key, vals[ii]);
                }
            });
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
            cl.bottomMargin = Ui.dp(this, 8);
            list.addView(card, cl);
        }
        pvRefresh = new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < items.length; i++) {
                    boolean playing = pvType != -1 && pvType == vals[i];
                    boolean sel0 = vals[i] == curH[0];
                    if (radioVs[i] != null) {
                        android.graphics.drawable.GradientDrawable rd2 = new android.graphics.drawable.GradientDrawable();
                        rd2.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                        rd2.setColor(sel0 ? GOLDC : Skin.c(0x00000000));
                        rd2.setStroke(Ui.dp(SettingsActivity.this, 2), sel0 ? GOLDC : Skin.c(0x88E0B84A));
                        radioVs[i].setBackground(rd2);
                    }
                    if (pbs[i] != null) {
                        pbs[i].setText(playing ? "\u25A0" : "\u25B6");
                    }
                    if (cardVs[i] != null) {
                        cardVs[i].setBackground(rr(
                                playing ? Skin.c(0x55E0B84A) : sel0 ? Skin.c(0x33E0B84A) : Skin.c(0x22FFFFFF),
                                (playing || sel0) ? GOLDC : Skin.c(0x33FFFFFF), (playing || sel0) ? 2 : 1, 16));
                    }
                }
            }
        };
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        dlg.setContentView(box);
        dlg.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface d) {
                pvStop(); // يقف فورًا مع قفل النافذة أو الرجوع
                pvRefresh = null;
                pvBar = null;
                if (changedH[0]) {
                    recreate();
                }
            }
        });
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            dlg.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92f), -2);
        }
        dlg.show();
    }

    private void prChoose(String title, String[] items, int[] vals, String key) {
        int cur = PrayerAlerts.sp(this).getInt(key, key.equals("lead") ? 15 : 0);
        prSheet(title, items, null, vals, key, cur, false);
    }

    private void prPick(int code) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("audio/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, code);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if ((req == 9001 || req == 9002) && res == RESULT_OK && data != null && data.getData() != null) {
            try {
                getContentResolver().takePersistableUriPermission(data.getData(), Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignored) {
            }
            PrayerAlerts.sp(this).edit().putString(req == 9001 ? "adhan" : "adhan_fajr", data.getData().toString()).remove(req == 9001 ? "adhan_v" : "adhan_v_fajr").apply();
            recreate();
        }
    }

    private void drawerOrderSection() {
        sech("القائمة الجانبية");
        LinearLayout card = card();
        LinearLayout r = row(card, R.drawable.ic_dr_shelf, "ترتيب القائمة", "غيّر ترتيب صفوف القائمة الجانبية");
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                DrawerOrder.show(SettingsActivity.this);
            }
        });
    }

    /** Shares the installed base APK (same file for every edition) through the system share sheet. */
    private void shareApp() {
        UpdatePub.shareApk(this);
    }

    private void prayerAlertSection() {
        sech("الإشعارات: تنبيه الصلاة");
        LinearLayout card = card();
        toggleRow(card, R.drawable.ic_star, "إشعار دائم بالصلاة القادمة", "اسم الصلاة ووقتها وعدّاد حي على شاشة القفل",
                PrayerNotif.on(this), new Runnable() {
                    @Override
                    public void run() {
                        boolean n = !PrayerNotif.on(SettingsActivity.this);
                        if (n) {
                            askNotifPermission();
                        }
                        PrayerNotif.set(SettingsActivity.this, n);
                    }
                });
        card.addView(divider());
        LinearLayout bat = row(card, R.drawable.ic_gear, "استثناء من توفير البطارية",
                "يمنع النظام من إيقاف الإشعار الدائم؛ اضغط واختر السماح");
        bat.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            android.net.Uri.parse("package:" + getPackageName())));
                } catch (Throwable e) {
                    try {
                        startActivity(new android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                    } catch (Throwable ignored) { }
                }
            }
        });
        card.addView(divider());
        toggleRow(card, R.drawable.ic_speaker, "تنبيه الصلاة", "تفعيل التنبيهات قبل الأذان وعند الأذان",
                PrayerAlerts.on(this), new Runnable() {
                    @Override
                    public void run() {
                        boolean n = !PrayerAlerts.on(SettingsActivity.this);
                        prSet("on", n);
                        if (n) {
                            askNotifPermission();
                        }
                    }
                });
        card.addView(divider());
        for (int k = 0; k < 5; k++) {
            final int kk = k;
            toggleRow(card, R.drawable.ic_calendar, "صلاة " + PrayerAlerts.NAMES[k], null,
                    PrayerAlerts.prayerOn(this, k), new Runnable() {
                        @Override
                        public void run() {
                            prSet("p" + kk, !PrayerAlerts.prayerOn(SettingsActivity.this, kk));
                        }
                    });
        }
        card.addView(divider());
        toggleRow(card, R.drawable.ic_speaker, "تنبيه قبل الأذان", "إشعار قبل موعد الصلاة بمدة تحددها",
                PrayerAlerts.early(this), new Runnable() {
                    @Override
                    public void run() {
                        prSet("early", !PrayerAlerts.early(SettingsActivity.this));
                    }
                });
        LinearLayout r1 = row(card, R.drawable.ic_gear, "مدة التنبيه قبل الأذان", null);
        addValue(r1, AwWidgets.ar2(PrayerAlerts.lead(this) + " دقيقة"), true);
        r1.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prChoose("مدة التنبيه", new String[]{"٥ دقائق", "١٠ دقائق", "١٥ دقيقة", "٢٠ دقيقة", "٣٠ دقيقة", "٤٥ دقيقة"},
                        new int[]{5, 10, 15, 20, 30, 45}, "lead");
            }
        });
        String[] tn = {"بالصوت المنطوق", "الأذان", "نغمة عادية", "بدون صوت"};
        LinearLayout r2 = row(card, R.drawable.ic_speaker, "نوع صوت التنبيه المبكر", null);
        addValue(r2, tn[PrayerAlerts.type(this)], true);
        r2.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prSheet("نوع صوت التنبيه", new String[]{"بالصوت المنطوق", "الأذان", "نغمة عادية", "بدون صوت"},
                        new String[]{"اقتربت صلاة ... لا خير في أمر ضيع الصلاة", "ملف الأذان الذي تختاره", "نغمة الإشعارات الافتراضية", "إشعار صامت فقط"},
                        new int[]{0, 1, 2, 3}, "type", PrayerAlerts.type(SettingsActivity.this), true);
            }
        });
        LinearLayout r2b = row(card, R.drawable.ic_speaker, "جملة التنبيه المنطوق", PrayerAlerts.spokenText(this, 1).replace(PrayerAlerts.NAMES[1], "{الصلاة}"));
        addValue(r2b, "تعديل", true);
        r2b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final EditText in = new EditText(SettingsActivity.this);
                in.setText(PrayerAlerts.sp(SettingsActivity.this).getString("spk", PrayerAlerts.SPK_DEFAULT));
                in.setHint("استخدم {الصلاة} مكان اسم الصلاة");
                in.setGravity(Gravity.RIGHT);
                new ImgBuilder(SettingsActivity.this).setTitle("جملة التنبيه المنطوق").setView(in)
                        .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                PrayerAlerts.sp(SettingsActivity.this).edit().putString("spk", in.getText().toString().trim()).apply();
                                recreate();
                            }
                        })
                        .setNeutralButton("الأصلية", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                PrayerAlerts.sp(SettingsActivity.this).edit().remove("spk").apply();
                                recreate();
                            }
                        })
                        .setNegativeButton("إلغاء", null).show();
            }
        });
        toggleRow(card, R.drawable.ic_speaker, "الأذان عند دخول الوقت", "تشغيل الأذان وقت الصلاة",
                PrayerAlerts.atTime(this), new Runnable() {
                    @Override
                    public void run() {
                        prSet("attime", !PrayerAlerts.atTime(SettingsActivity.this));
                    }
                });
        toggleRow(card, R.drawable.ic_speaker, "ختام الصلاة", "إشعار بعد الصلاة بنحو ١٥ دقيقة يفتح أذكار الختام",
                PrayerAlerts.post(this), new Runnable() {
                    @Override
                    public void run() {
                        prSet("post", !PrayerAlerts.post(SettingsActivity.this));
                    }
                });
        toggleRow(card, R.drawable.ic_speaker, "تذكير بعد الصلاة بساعة", "بعد مرور ساعة من وقت الصلاة: انت صليت ...؟",
                PrayerAlerts.postHour(this), new Runnable() {
                    @Override
                    public void run() {
                        prSet("posthr", !PrayerAlerts.postHour(SettingsActivity.this));
                    }
                });
        String[] sn = {"المنبّه", "الوسائط", "الإشعارات"};
        LinearLayout r3 = row(card, R.drawable.ic_speaker, "مستوى الصوت يتبع", null);
        addValue(r3, sn[PrayerAlerts.stream(this)], true);
        r3.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prChoose("مستوى الصوت", new String[]{"المنبّه", "الوسائط", "الإشعارات"}, new int[]{0, 1, 2}, "stream");
            }
        });
        card.addView(divider());
        String[] vn = new String[2];
        for (int q = 0; q < 2; q++) {
            String own = PrayerAlerts.sp(this).getString(q == 0 ? "adhan" : "adhan_fajr", "");
            String vid = PrayerAlerts.sp(this).getString(q == 0 ? "adhan_v" : "adhan_v_fajr", "");
            vn[q] = own.length() > 0 ? "ملف خاص" : "";
            if (vn[q].length() == 0) {
                for (String[] vv : AdhanSheet.VOICES) {
                    if (vv[0].equals(vid) && AdhanSheet.uriOf(this, vid).length() > 0) {
                        vn[q] = vv[1];
                    }
                }
            }
        }
        LinearLayout r4 = row(card, R.drawable.ic_save, "صوت الأذان", vn[0].length() == 0 ? "لم يُختر بعد، اختر صوتاً من القائمة" : vn[0]);
        addValue(r4, vn[0].length() == 0 ? "اختيار" : "تغيير", true);
        r4.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AdhanSheet(SettingsActivity.this, false, new Runnable() {
                    @Override
                    public void run() {
                        recreate();
                    }
                }, new Runnable() {
                    @Override
                    public void run() {
                        prPick(9001);
                    }
                }).show();
            }
        });
        LinearLayout r5 = row(card, R.drawable.ic_save, "أذان الفجر", vn[1].length() == 0 ? "نفس الأذان العام" : vn[1]);
        addValue(r5, vn[1].length() == 0 ? "اختيار" : "تغيير", true);
        r5.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AdhanSheet(SettingsActivity.this, true, new Runnable() {
                    @Override
                    public void run() {
                        recreate();
                    }
                }, new Runnable() {
                    @Override
                    public void run() {
                        prPick(9002);
                    }
                }).show();
            }
        });
        if (vn[0].length() > 0 || vn[1].length() > 0) {
            LinearLayout r6 = row(card, R.drawable.ic_restore, "إزالة اختيار الأذان", null);
            r6.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    PrayerAlerts.sp(SettingsActivity.this).edit().remove("adhan").remove("adhan_fajr")
                            .remove("adhan_v").remove("adhan_v_fajr").apply();
                    recreate();
                }
            });
        }
        if (!HijriAlarm.canExact(this)) {
            LinearLayout r7 = row(card, R.drawable.ic_gear, "السماح بالمنبّهات الدقيقة", "لضبط التنبيه على الدقيقة (أندرويد ١٢ فأعلى)");
            r7.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                android.net.Uri.parse("package:" + getPackageName())));
                    } catch (Throwable e) {
                        // not available
                    }
                }
            });
        }
    }
}
