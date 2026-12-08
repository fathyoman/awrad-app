package com.fathyoman.awrad;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Drop-in for AlertDialog.Builder whose buttons and list rows are pictures of their labels
 * (Fathy 46259739, 46261797). The system dialog draws button text with the system font scale,
 * which clips at large sizes; this one draws every label at a fixed dp size, wraps, scrolls.
 * It returns a real AlertDialog subclass so existing code (getButton, dismiss) keeps working.
 */
public final class ImgBuilder {
    private final Context ctx;
    private CharSequence title;
    private CharSequence message;
    private View view;
    private boolean cancelable = true;
    private CharSequence pos, neg, neu;
    private DialogInterface.OnClickListener posL, negL, neuL;
    private CharSequence[] items;
    private int[] itemColors;
    private DialogInterface.OnClickListener itemsL;
    private ListAdapter adapter;
    private boolean[] checked;
    private DialogInterface.OnMultiChoiceClickListener multiL;
    private DialogInterface.OnDismissListener dismissL;
    private DialogInterface.OnCancelListener cancelL;
    private Integer posFill;

    public ImgBuilder(Context c) {
        ctx = c;
    }

    public ImgBuilder setTitle(CharSequence t) { title = t; return this; }
    public ImgBuilder setTitle(int r) { title = ctx.getString(r); return this; }
    public ImgBuilder setMessage(CharSequence m) { message = m; return this; }
    public ImgBuilder setMessage(int r) { message = ctx.getString(r); return this; }
    public ImgBuilder setView(View v) { view = v; return this; }
    public ImgBuilder setCancelable(boolean b) { cancelable = b; return this; }
    public ImgBuilder setPositiveButton(CharSequence t, DialogInterface.OnClickListener l) { pos = t; posL = l; return this; }
    public ImgBuilder setNegativeButton(CharSequence t, DialogInterface.OnClickListener l) { neg = t; negL = l; return this; }
    public ImgBuilder setNeutralButton(CharSequence t, DialogInterface.OnClickListener l) { neu = t; neuL = l; return this; }
    public ImgBuilder setPositiveButton(int r, DialogInterface.OnClickListener l) { return setPositiveButton(ctx.getString(r), l); }

    /** Fill colour of the positive button; the default is the green used everywhere else. */
    public ImgBuilder setPositiveColor(int color) { posFill = color; return this; }
    public ImgBuilder setNegativeButton(int r, DialogInterface.OnClickListener l) { return setNegativeButton(ctx.getString(r), l); }
    public ImgBuilder setItems(CharSequence[] it, DialogInterface.OnClickListener l) { items = it; itemsL = l; return this; }
    /** Per-item text colour, 0 = the normal cream; used to mark a destructive row. */
    public ImgBuilder setItemColors(int[] c) { itemColors = c; return this; }
    public ImgBuilder setAdapter(ListAdapter a, DialogInterface.OnClickListener l) { adapter = a; itemsL = l; return this; }
    public ImgBuilder setMultiChoiceItems(CharSequence[] it, boolean[] c, DialogInterface.OnMultiChoiceClickListener l) {
        items = it; checked = c; multiL = l; return this;
    }
    public ImgBuilder setOnDismissListener(DialogInterface.OnDismissListener l) { dismissL = l; return this; }
    public ImgBuilder setOnCancelListener(DialogInterface.OnCancelListener l) { cancelL = l; return this; }

    public AlertDialog create() {
        final Alert d = new Alert(ctx);
        d.setCancelable(cancelable);
        if (dismissL != null) d.setOnDismissListener(dismissL);
        if (cancelL != null) d.setOnCancelListener(cancelL);
        d.root = build(d);
        return d;
    }

    public AlertDialog show() {
        AlertDialog d = create();
        d.show();
        return d;
    }

    private int dp(float v) { return Ui.dp(ctx, v); }

    private View build(final Alert d) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1E1F21);
        bg.setCornerRadius(dp(20));
        bg.setStroke(dp(1), 0x66C6A35C);
        box.setBackground(bg);
        box.setPadding(dp(16), dp(14), dp(16), dp(12));
        if (title != null && title.length() > 0) {
            TextView t = new TextView(ctx);
            t.setText(title);
            t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
            t.setTextColor(0xFFE4C76B);
            t.setTypeface(Data.typeface(), android.graphics.Typeface.BOLD);
            t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            t.setGravity(Gravity.START);
            t.setPadding(0, 0, 0, dp(8));
            box.addView(t);
        }
        LinearLayout mid = new LinearLayout(ctx);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if (message != null && message.length() > 0) {
            TextView m = new TextView(ctx);
            m.setText(message);
            m.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
            m.setTextColor(0xFFF5F0E1);
            m.setTypeface(Data.typeface());
            m.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            m.setGravity(Gravity.START);
            m.setLineSpacing(0, 1.25f);
            m.setPadding(0, dp(4), 0, dp(8));
            mid.addView(m);
        }
        if (view != null) {
            if (view.getParent() instanceof ViewGroup) {
                ((ViewGroup) view.getParent()).removeView(view);
            }
            mid.addView(view, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (items != null) {
            for (int i = 0; i < items.length; i++) {
                final int idx = i;
                if (multiL != null) {
                    final ImgText r = row(prefix(checked != null && checked[i]) + items[i]);
                    final CharSequence label = items[i];
                    r.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (checked != null) checked[idx] = !checked[idx];
                            r.setText(prefix(checked != null && checked[idx]) + label);
                            multiL.onClick(d, idx, checked != null && checked[idx]);
                        }
                    });
                    mid.addView(r, rowLp());
                } else {
                    ImgText r = row(String.valueOf(items[i]));
                    if (itemColors != null && i < itemColors.length && itemColors[i] != 0) {
                        r.setTextColor(itemColors[i]);
                    }
                    r.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            d.dismiss();
                            if (itemsL != null) itemsL.onClick(d, idx);
                        }
                    });
                    mid.addView(r, rowLp());
                }
            }
        }
        ScrollView sv = new ScrollView(ctx);
        sv.addView(mid);
        if (adapter != null) {
            ListView lv = new ListView(ctx);
            lv.setAdapter(adapter);
            lv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            lv.setDivider(new ColorDrawable(0x22FFFFFF));
            lv.setDividerHeight(1);
            lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
                @Override
                public void onItemClick(AdapterView<?> p, View v, int pos2, long id) {
                    d.dismiss();
                    if (itemsL != null) itemsL.onClick(d, pos2);
                }
            });
            mid.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    Math.max(dp(200), ctx.getResources().getDisplayMetrics().heightPixels / 2)));
        }
        box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        if (pos != null || neg != null || neu != null) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            row.setPadding(0, dp(8), 0, 0);
            if (pos != null) d.bPos = addBtn(row, d, pos, posL, AlertDialog.BUTTON_POSITIVE,
                    posFill == null ? 0xFF2E6F5E : posFill);
            if (neu != null) d.bNeu = addBtn(row, d, neu, neuL, AlertDialog.BUTTON_NEUTRAL, 0xFF3A3326);
            if (neg != null) d.bNeg = addBtn(row, d, neg, negL, AlertDialog.BUTTON_NEGATIVE, 0xFF3A3326);
            box.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return box;
    }

    private static String prefix(boolean on) { return on ? "☑  " : "☐  "; }

    private LinearLayout.LayoutParams rowLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(3), 0, dp(3));
        return lp;
    }

    private ImgText row(String label) {
        ImgText r = new ImgText(ctx);
        r.setText(label);
        r.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        r.setTextColor(0xFFF5F0E1);
        r.setTypeface(Data.typeface(), android.graphics.Typeface.BOLD);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        r.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        r.setMinimumHeight(dp(52));
        r.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF2A2B2E);
        g.setCornerRadius(dp(12));
        r.setBackground(g);
        r.setContentDescription(label);
        return r;
    }

    private Button addBtn(LinearLayout row, final Alert d, CharSequence label,
                          final DialogInterface.OnClickListener l, final int which, int fill) {
        ImgBtn b = new ImgBtn(ctx);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        b.setTextColor(0xFFF5F0E1);
        b.setTypeface(Data.typeface(), android.graphics.Typeface.BOLD);
        b.setGravity(Gravity.CENTER);
        b.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        b.setMinimumHeight(dp(56));
        b.setMinHeight(dp(56));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(14));
        g.setStroke(dp(1), 0x88C6A35C);
        b.setBackground(g);
        b.setContentDescription(label);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (l != null) l.onClick(d, which);
                d.dismiss();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        row.addView(b, lp);
        return b;
    }

    /** The dialog itself: a real AlertDialog so getButton/dismiss keep working. */
    static final class Alert extends AlertDialog {
        View root;
        Button bPos, bNeg, bNeu;

        Alert(Context c) {
            super(c);
        }

        @Override
        public Button getButton(int which) {
            return which == BUTTON_POSITIVE ? bPos : which == BUTTON_NEGATIVE ? bNeg : bNeu;
        }

        @Override
        protected void onCreate(Bundle b) {
            requestWindowFeature(Window.FEATURE_NO_TITLE);
            super.onCreate(b);
            setContentView(root);
            Window w = getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                android.util.DisplayMetrics dm = getContext().getResources().getDisplayMetrics();
                w.setLayout(Math.min(dm.widthPixels - Ui.dp(getContext(), 24), Ui.dp(getContext(), 440)),
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
                w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
        }
    }
}
