package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * «جهاد النفس» — ذكر الأنفس السبع. Every name, شرح, صفات, ذكر, معنى and
 * توجيه is read from Fathy's own final text, shipped byte-verbatim at
 * assets/text/jihad/nafs.txt and sliced by Anfas; nothing religious is typed
 * in code. The user logs dated counts («ما تم ذكره») that pile up toward the
 * required count of the current soul (default 100,000, the number stated in
 * the text itself); reaching it shows the promotion message and unlocks the
 * next soul. Progress persists, and the page resumes on the current soul. In
 * admin mode every field (name/sections/target) is editable; edits are
 * overrides layered on the bundled text.
 */
public class JihadActivity extends Activity {

    private LinearLayout box;
    private boolean inSoul;
    private int soul;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            Data.init(this);
            Extras.init(this);
            Theme.init(this);
            build();
            int which = getIntent().getIntExtra("soul", -1);
            if (getIntent().getBooleanExtra("list", false)) {
                showList();
            } else if (which >= 0 && which < Anfas.count(this)) {
                showSoul(which);
            } else {
                // يُستأنف من النفس الحالية لا من الأولى
                showSoul(Jihad.current(this));
            }
        } catch (Throwable e) {
            Data.saveCrash(e);
            setContentView(Ui.text(this, "تعذر فتح جهاد النفس", 18f, Ui.GOLD));
        }
    }

    private void build() {
        FrameLayout root = new FrameLayout(this);
        Theme.apply(root);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        column.addView(header());
        ScrollView scroll = new ScrollView(this);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 14);
        box.setPadding(pad, Ui.dp(this, 6), pad, Ui.dp(this, 30));
        scroll.addView(box);
        column.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        StarFab.attach(this, root);
    }

    private View header() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Ui.dp(this, 14);
        bar.setPadding(pad, Ui.dp(this, 12), pad, Ui.dp(this, 8));

        TextView title = Ui.text(this, "جهاد النفس", 22f, Theme.text());
        title.setTypeface(Data.typeface());
        bar.addView(title, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        ImageView list = Ui.icon(this, R.drawable.ic_board, 22);
        list.setContentDescription("الأنفس السبع");
        list.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showList();
            }
        });
        bar.addView(list);
        return bar;
    }

    @Override
    public void onBackPressed() {
        if (inSoul) {
            showList();
            return;
        }
        super.onBackPressed();
    }

    // ---------------------------------------------------------------- the seven

    private void showList() {
        inSoul = false;
        box.removeAllViews();

        String intro = Anfas.intro(this);
        if (intro.length() > 0) {
            LinearLayout card = card();
            TextView t = Ui.text(this, intro, 15f, Theme.text());
            t.setTypeface(Data.typeface());
            t.setLineSpacing(0, 1.25f);
            card.addView(t);
            box.addView(card, cardLp());
        }

        int cur = Jihad.current(this);
        for (int i = 0; i < Anfas.count(this); i++) {
            final int idx = i;
            boolean open = Jihad.unlocked(this, i);
            boolean done = Jihad.done(this, i);

            LinearLayout card = card();
            if (idx == cur && !done) {
                card.setBackground(Theme.goldFrame(this));
            }
            card.setOrientation(LinearLayout.VERTICAL);

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

            TextView name = Ui.text(this, Jihad.name(this, i), 18f,
                    open ? Theme.text() : Theme.textDim());
            name.setTypeface(Data.typeface(), Typeface.BOLD);
            top.addView(name, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView state = Ui.text(this, done ? "✓" : (open ? "" : "مقفولة 🔒"), 14f,
                    done ? Theme.accent() : Theme.textDim());
            top.addView(state);
            card.addView(top);

            if (open) {
                String dk = Jihad.dhikr(this, i);
                if (dk.length() > 0) {
                    TextView d = Ui.text(this, dk, 16f, Theme.accent());
                    d.setTypeface(Data.typeface(), Typeface.BOLD);
                    d.setPadding(0, Ui.dp(this, 4), 0, 0);
                    card.addView(d);
                }

                int tot = Jihad.total(this, i);
                int tgt = Jihad.target(this, i);
                TextView prog = Ui.text(this, tot + " / " + tgt, 13f, Theme.textDim());
                prog.setPadding(0, Ui.dp(this, 6), 0, 0);
                card.addView(prog);
                card.addView(bar(tgt <= 0 ? 0 : Math.min(1f, tot / (float) tgt)),
                        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 8)));
            } else {
                TextView lock = Ui.text(this, "تُفتح بعد إتمام عدد النفس السابقة", 13f, Theme.textDim());
                lock.setPadding(0, Ui.dp(this, 4), 0, 0);
                card.addView(lock);
            }

            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (Jihad.unlocked(JihadActivity.this, idx)) {
                        showSoul(idx);
                    } else {
                        Toast.makeText(JihadActivity.this, "أكمل النفس السابقة أولًا",
                                Toast.LENGTH_SHORT).show();
                    }
                }
            });
            Theme.press(card);
            box.addView(card, cardLp());
        }
    }

    // ---------------------------------------------------------------- one soul

    private void showSoul(final int i) {
        inSoul = true;
        soul = i;
        box.removeAllViews();

        // heading + admin edit
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        head.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));

        ImageView back = Ui.icon(this, R.drawable.ic_back, 22);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showList();
            }
        });
        head.addView(back);

        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(Ui.dp(this, 10), 0, 0, 0);
        Anfas.Soul s = Anfas.soul(this, i);
        TextView ord = Ui.text(this, s.heading == null ? "" : s.heading, 13f, Theme.textDim());
        names.addView(ord);
        TextView nm = Ui.text(this, Jihad.name(this, i), 20f, Theme.text());
        nm.setTypeface(Data.typeface(), Typeface.BOLD);
        names.addView(nm);
        head.addView(names, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (Data.adminSessionActive()) {
            ImageView jump = Ui.icon(this, R.drawable.ic_dropdown, 22);
            jump.setContentDescription("انتقال يدوي (مشرف)");
            jump.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    jumpDialog();
                }
            });
            LinearLayout.LayoutParams jlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            jlp.setMarginStart(Ui.dp(this, 10));
            head.addView(jump, jlp);

            ImageView edit = Ui.icon(this, R.drawable.ic_edit, 22);
            edit.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    editDialog(i);
                }
            });
            head.addView(edit);
        }
        box.addView(head);

        // الذكر — الاسم المخصص بارزًا فوق الأقسام
        String dk = Jihad.dhikr(this, i);
        if (dk.length() > 0) {
            LinearLayout card = card();
            card.setBackground(Theme.goldFrame(this));
            TextView lbl = Ui.text(this, "الذكر", 13f, Theme.textDim());
            card.addView(lbl);
            TextView d = Ui.text(this, dk, 26f, Theme.accent());
            d.setTypeface(Data.typeface(), Typeface.BOLD);
            d.setGravity(Gravity.CENTER);
            d.setPadding(0, Ui.dp(this, 6), 0, 0);
            card.addView(d);
            box.addView(card, cardLp());
        }

        // الأقسام القابلة للطي: الشرح، الصفات، الذكر، معنى الذكر، التوجيه
        box.addView(fold("الشرح", Jihad.desc(this, i), true), cardLp());
        box.addView(fold("الصفات", Jihad.sifat(this, i), false), cardLp());
        box.addView(fold("الذكر وكيف يعالجها", Jihad.dhikrSec(this, i), false), cardLp());
        box.addView(fold("معنى الذكر", Jihad.meaning(this, i), false), cardLp());
        box.addView(fold("التوجيه", Jihad.guide(this, i), false), cardLp());

        // أبيات البوصيري في النفس (من البردة) — نص أرسله فتحي (42685362)
        String bs = Jihad.busiri(this, i);
        if (bs.length() > 0) {
            box.addView(fold("أبيات البوصيري في النفس (من البردة)", bs, false), cardLp());
        }

        // إضافات ملف الباحث (مميزة باسم المصدر) وعلامات المنام تحت عنوانها الخاص
        String[][] extras = Anfas.adds(this, i);
        if (extras.length > 0) {
            LinearLayout card = foldHead("إضافات");
            ViewGroup bodyWrap = (ViewGroup) card.getTag();
            for (String[] x : extras) {
                if (x == null) {
                    continue;
                }
                bodyWrap.addView(addBlock(x[0], x[1], x[2]));
            }
            box.addView(card, cardLp());
        }
        String[] dr = Anfas.dreams(this, i);
        if (dr != null) {
            LinearLayout card = foldHead("علامات المنام");
            ViewGroup bodyWrap = (ViewGroup) card.getTag();
            bodyWrap.addView(addBlock("ما يراه صاحب هذه النفس في المنام — وليست شرطًا للانتقال",
                    dr[0], dr[1]));
            box.addView(card, cardLp());
        }

        // ما تم ذكره
        box.addView(counterCard(i), cardLp());

        // السجل
        JSONArray log = Jihad.entries(this, i);
        if (log.length() > 0) {
            LinearLayout card = card();
            TextView lbl = Ui.text(this, "السجل", 13f, Theme.textDim());
            card.addView(lbl);
            int run = 0;
            for (int k = 0; k < log.length(); k++) {
                final JSONObject o = log.optJSONObject(k);
                if (o == null) {
                    continue;
                }
                run += o.optInt("n", 0);
                final int pos = k;
                LinearLayout r = new LinearLayout(this);
                r.setOrientation(LinearLayout.HORIZONTAL);
                r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                r.setPadding(0, Ui.dp(this, 6), 0, 0);
                TextView n = Ui.text(this, String.valueOf(o.optInt("n", 0)), 16f, Theme.text());
                n.setTypeface(Data.typeface(), Typeface.BOLD);
                r.addView(n, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                TextView dt = Ui.text(this, o.optString("d", "") + "  ·  المجموع " + run,
                        13f, Theme.textDim());
                r.addView(dt);
                r.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        new ImgBuilder(JihadActivity.this)
                                .setMessage("حذف هذا التسجيل؟")
                                .setPositiveButton("حذف", new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dd, int w) {
                                        Jihad.removeEntry(JihadActivity.this, soul, pos);
                                        showSoul(soul);
                                    }
                                })
                                .setNegativeButton("إلغاء", null)
                                .show();
                        return true;
                    }
                });
                card.addView(r);
            }
            box.addView(card, cardLp());
        }
    }

    private LinearLayout counterCard(final int i) {
        final LinearLayout card = card();
        TextView lbl = Ui.text(this, "ما تم ذكره", 15f, Theme.text());
        lbl.setTypeface(Data.typeface(), Typeface.BOLD);
        card.addView(lbl);

        final int tot = Jihad.total(this, i);
        final int tgt = Jihad.target(this, i);
        TextView prog = Ui.text(this, "المجموع " + tot + " من " + tgt
                + (tgt > 0 ? "  ·  الباقي " + Math.max(0, tgt - tot) : ""), 13f, Theme.textDim());
        prog.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 6));
        card.addView(prog);
        card.addView(bar(tgt <= 0 ? 0 : Math.min(1f, tot / (float) tgt)),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 8)));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 10), 0, 0);

        final EditText in = new EditText(this);
        in.setInputType(InputType.TYPE_CLASS_NUMBER);
        in.setHint("مثلا: 10000");
        in.setHintTextColor(Theme.textDim());
        in.setTextColor(Theme.text());
        in.setGravity(Gravity.CENTER);
        in.setBackground(fieldBg());
        row.addView(in, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f));

        TextView add = new ImgText(this);
        add.setText("تسجيل");
        add.setTextSize(16f);
        add.setTypeface(Typeface.DEFAULT_BOLD);
        add.setTextColor(Skin.c(0xFF2B1C02));
        add.setGravity(Gravity.CENTER);
        GradientDrawable abg = new GradientDrawable();
        abg.setColor(Theme.accent());
        abg.setCornerRadius(Ui.dp(this, 23));
        add.setBackground(abg);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(Ui.dp(this, 96), Ui.dp(this, 46));
        alp.setMarginStart(Ui.dp(this, 10));
        row.addView(add, alp);
        Theme.press(add);

        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int n = Jihad.parseCount(in.getText().toString());
                if (n <= 0) {
                    Toast.makeText(JihadActivity.this, "اكتب عددًا صحيحًا", Toast.LENGTH_SHORT).show();
                    return;
                }
                int before = Jihad.total(JihadActivity.this, i);
                int now = Jihad.add(JihadActivity.this, i, n);
                int target = Jihad.target(JihadActivity.this, i);
                if (target > 0 && before < target && now >= target) {
                    promoted(i);
                } else {
                    showSoul(i);
                }
            }
        });
        card.addView(row);
        return card;
    }

    /** Admin-only manual jump between souls (Fathy 42667038/42668290). Never
     *  touches the count logs; only sets the soul the page opens on. */
    private void jumpDialog() {
        int n = Anfas.count(this);
        final String[] items = new String[n];
        for (int i = 0; i < n; i++) {
            String st = Jihad.done(this, i) ? " ✓" : (i == Jihad.current(this) ? " (الحالية)" : "");
            items[i] = Jihad.name(this, i) + st;
        }
        new ImgBuilder(this)
                .setTitle("انتقال يدوي (مشرف)")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Jihad.setCurrent(JihadActivity.this, which);
                        showSoul(which);
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    /** Fathy's wording (42659709): shown once the required count is complete. */
    private void promoted(final int i) {
        final boolean last = i + 1 >= Anfas.count(this);
        new ImgBuilder(this)
                .setMessage(last ? "اكتمل العدد المطلوب — انتهت الأنفس السبع"
                        : "لقد من الله عليك بالترقي وانتقال نفسك إلى ذكر النفس التي بعدها")
                .setPositiveButton(last ? "تم" : "فتح النفس التالية", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        if (last) {
                            Jihad.clearCurrent(JihadActivity.this);
                            showList();
                        } else {
                            Jihad.setCurrent(JihadActivity.this, i + 1);
                            showSoul(i + 1);
                        }
                    }
                })
                .setCancelable(false)
                .show();
    }

    // ---------------------------------------------------------------- admin edit

    private void editDialog(final int i) {
        final LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = Ui.dp(this, 14);
        col.setPadding(p, p, p, Ui.dp(this, 4));

        final EditText name = field("الاسم", Jihad.override(this, i, "name"), Jihad.name(this, i), false);
        final EditText dhikr = field("الذكر", Jihad.override(this, i, "dhikr"), Jihad.dhikr(this, i), false);
        final EditText target = field("العدد المطلوب",
                String.valueOf(Jihad.target(this, i)),
                String.valueOf(Jihad.DEFAULT_TARGET), true);
        final EditText desc = field("الشرح", Jihad.override(this, i, "desc"), "", false);
        final EditText sifat = field("الصفات", Jihad.override(this, i, "sifat"), "", false);
        final EditText dhikrSec = field("الذكر وكيف يعالجها", Jihad.override(this, i, "dhikrsec"), "", false);
        final EditText meaning = field("معنى الذكر", Jihad.override(this, i, "meaning"), "", false);
        final EditText guide = field("التوجيه", Jihad.override(this, i, "guide"), "", false);
        final EditText busiri = field("أبيات البوصيري", Jihad.override(this, i, "busiri"), "", false);

        col.addView(wrap("الاسم", name));
        col.addView(wrap("الذكر", dhikr));
        col.addView(wrap("العدد المطلوب", target));
        col.addView(wrap("الشرح (فارغ = نص الملف)", desc));
        col.addView(wrap("الصفات (فارغ = نص الملف)", sifat));
        col.addView(wrap("الذكر وكيف يعالجها (فارغ = نص الملف)", dhikrSec));
        col.addView(wrap("معنى الذكر (فارغ = نص الملف)", meaning));
        col.addView(wrap("التوجيه (فارغ = نص الملف)", guide));
        if (i == 0) {
            col.addView(wrap("أبيات البوصيري (فارغ = النص المرسل)", busiri));
        }

        ScrollView sv = new ScrollView(this);
        sv.addView(col);

        new ImgBuilder(this)
                .setTitle("تعديل محتوى النفس")
                .setView(sv)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        Jihad.put(JihadActivity.this, i, "name", name.getText().toString().trim());
                        Jihad.put(JihadActivity.this, i, "dhikr", dhikr.getText().toString().trim());
                        Jihad.put(JihadActivity.this, i, "desc", desc.getText().toString().trim());
                        Jihad.put(JihadActivity.this, i, "sifat", sifat.getText().toString().trim());
                        Jihad.put(JihadActivity.this, i, "dhikrsec", dhikrSec.getText().toString().trim());
                        Jihad.put(JihadActivity.this, i, "meaning", meaning.getText().toString().trim());
                        Jihad.put(JihadActivity.this, i, "guide", guide.getText().toString().trim());
                        Jihad.put(JihadActivity.this, i, "busiri", busiri.getText().toString().trim());
                        int t = Jihad.parseCount(target.getText().toString());
                        if (t > 0) {
                            Jihad.target(JihadActivity.this, i, t);
                        }
                        showSoul(i);
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private LinearLayout wrap(String label, View f) {
        LinearLayout w = new LinearLayout(this);
        w.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(this, label, 13f, Theme.textDim());
        t.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        w.addView(t);
        w.addView(f, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return w;
    }

    private EditText field(String label, String value, String hint, boolean number) {
        EditText e = new EditText(this);
        e.setInputType(number ? InputType.TYPE_CLASS_NUMBER
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        e.setText(value);
        if (hint.length() > 0) {
            e.setHint(hint);
        }
        e.setHintTextColor(Theme.textDim());
        e.setTextColor(Theme.text());
        e.setBackground(fieldBg());
        e.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        return e;
    }

    // ---------------------------------------------------------------- chrome

    /** Collapsible container whose body callers fill (إضافات / علامات المنام). */
    private LinearLayout foldHead(String label) {
        final LinearLayout card = card();
        final LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        final TextView arrow = Ui.text(this, "◂", 15f, Theme.accent());
        head.addView(arrow);
        TextView t = Ui.text(this, label, 15f, Theme.accent());
        t.setTypeface(Data.typeface(), Typeface.BOLD);
        t.setPadding(Ui.dp(this, 8), 0, 0, 0);
        head.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(head);

        final LinearLayout bodyWrap = new LinearLayout(this);
        bodyWrap.setOrientation(LinearLayout.VERTICAL);
        bodyWrap.setVisibility(View.GONE);
        card.addView(bodyWrap);
        card.setTag(bodyWrap);

        head.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean show = bodyWrap.getVisibility() != View.VISIBLE;
                bodyWrap.setVisibility(show ? View.VISIBLE : View.GONE);
                arrow.setText(show ? "▾" : "◂");
            }
        });
        return card;
    }

    /** One researcher-file addition: title, source line, verbatim body. */
    private View addBlock(String title, String src, String body) {
        LinearLayout w = new LinearLayout(this);
        w.setOrientation(LinearLayout.VERTICAL);
        w.setPadding(0, Ui.dp(this, 8), 0, 0);
        TextView t = Ui.text(this, title, 14f, Theme.text());
        t.setTypeface(Data.typeface(), Typeface.BOLD);
        w.addView(t);
        TextView b = Ui.text(this, body, 14.5f, Theme.text());
        b.setTypeface(Data.typeface());
        b.setLineSpacing(0, 1.25f);
        b.setPadding(0, Ui.dp(this, 4), 0, 0);
        w.addView(b);
        return w;
    }

    /** A collapsible section: gold title row with ▸/▾, body underneath. */
    private LinearLayout fold(String label, String body, boolean open) {
        final LinearLayout card = card();
        final LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        final TextView arrow = Ui.text(this, open ? "▾" : "◂", 15f, Theme.accent());
        head.addView(arrow);
        TextView t = Ui.text(this, label, 15f, Theme.accent());
        t.setTypeface(Data.typeface(), Typeface.BOLD);
        t.setPadding(Ui.dp(this, 8), 0, 0, 0);
        head.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(head);

        final TextView b = Ui.text(this, body.length() > 0 ? body : "—", 15f,
                body.length() > 0 ? Theme.text() : Theme.textDim());
        b.setTypeface(Data.typeface());
        b.setLineSpacing(0, 1.25f);
        b.setPadding(0, Ui.dp(this, 8), 0, 0);
        b.setVisibility(open ? View.VISIBLE : View.GONE);
        card.addView(b);

        head.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean show = b.getVisibility() != View.VISIBLE;
                b.setVisibility(show ? View.VISIBLE : View.GONE);
                arrow.setText(show ? "▾" : "◂");
            }
        });
        return card;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(Theme.card(this));
        int pad = Ui.dp(this, 14);
        card.setPadding(pad, Ui.dp(this, 12), pad, Ui.dp(this, 12));
        return card;
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, Ui.dp(this, 10));
        return lp;
    }

    private GradientDrawable fieldBg() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Theme.withAlpha(Theme.text(), 0x0C));
        g.setCornerRadius(Ui.dp(this, 12));
        g.setStroke(Ui.dp(this, 1), Theme.withAlpha(Theme.accent(), 0x55));
        return g;
    }

    /** A rounded progress track with an accent fill; width set after layout. */
    private View bar(final float frac) {
        final FrameLayout track = new FrameLayout(this);
        GradientDrawable tbg = new GradientDrawable();
        tbg.setColor(Theme.withAlpha(Theme.text(), 0x14));
        tbg.setCornerRadius(Ui.dp(this, 4));
        track.setBackground(tbg);

        final View fill = new View(this);
        GradientDrawable fbg = new GradientDrawable();
        fbg.setColor(Theme.accent());
        fbg.setCornerRadius(Ui.dp(this, 4));
        fill.setBackground(fbg);
        track.addView(fill);

        track.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                track.getViewTreeObserver().removeOnPreDrawListener(this);
                int w = track.getWidth();
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) fill.getLayoutParams();
                lp.width = Math.max(frac > 0 ? Ui.dp(JihadActivity.this, 8) : 0, (int) (w * frac));
                lp.height = FrameLayout.LayoutParams.MATCH_PARENT;
                fill.setLayoutParams(lp);
                return true;
            }
        });
        return track;
    }
}
