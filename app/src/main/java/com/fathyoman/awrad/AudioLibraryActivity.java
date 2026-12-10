package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * مكتبة الصوتيات (feature-list section 5): every clip in the app in one
 * place, favorites, named playlists, repeat modes, counted repetitions, and a
 * sleep timer. Playback runs through Player and the foreground AudioService.
 */
public class AudioLibraryActivity extends Activity implements Player.Listener {

    private LinearLayout box;
    private TextView nowPlaying;
    private ImageView playPause;
    private SeekBar seek;
    private TextView time;
    private int tab; // 0 all, 1 favorites, 2 playlists

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            Data.init(this);
            Extras.init(this);
            Theme.init(this);
            tab = getIntent().getIntExtra("tab", 0);
            build();
            Player.setListener(this);
        } catch (Throwable e) {
            Data.saveCrash(e);
            setContentView(Ui.text(this, "تعذر فتح الصوتيات", 18f, Ui.GOLD));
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
        column.addView(tabs());

        ScrollView scroll = new ScrollView(this);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 14);
        box.setPadding(pad, Ui.dp(this, 4), pad, Ui.dp(this, 20));
        scroll.addView(box);
        column.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        column.addView(playerBar());
        setContentView(root);
        StarFab.attach(this, root);
        showTab();
    }

    private View header() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Ui.dp(this, 16);
        bar.setPadding(pad, Ui.dp(this, 16), pad, Ui.dp(this, 8));

        ImageView mark = Ui.icon(this, R.drawable.ic_audio, 22);
        mark.setColorFilter(GOLD);
        mark.setBackground(circle(0x26E0B84A, 0x66E0B84A));
        mark.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        bar.addView(mark, new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        TextView title = Ui.text(this, "مكتبة الصوتيات", 22f, 0xFFF6E3A6);
        title.setTypeface(Data.typeface(), Typeface.BOLD);
        title.setGravity(Gravity.RIGHT);
        col.addView(title);
        TextView sub = Ui.text(this, "كل ما تسمعه في التطبيق في مكان واحد", 12f, Theme.textDim());
        sub.setGravity(Gravity.RIGHT);
        col.addView(sub);
        bar.addView(col, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        ImageView timer = Ui.icon(this, R.drawable.ic_history, 20);
        timer.setColorFilter(GOLD);
        timer.setBackground(circle(0x1AFFFFFF, 0x33FFFFFF));
        timer.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        timer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sleepDialog();
            }
        });
        bar.addView(timer, new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42)));
        // 2.04: مجلد الأصوات — تصدير zip واستيراده (قرار فتحي)
        ImageView pack = Ui.icon(this, R.drawable.ic_folder, 20);
        pack.setColorFilter(GOLD);
        pack.setBackground(circle(0x1AFFFFFF, 0x33FFFFFF));
        pack.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        pack.setContentDescription("مجلد الأصوات");
        pack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                soundsPackDialog();
            }
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42));
        plp.setMargins(0, 0, Ui.dp(this, 8), 0);
        bar.addView(pack, plp);
        return bar;
    }

    /** 2.04: تصدير/استيراد مجلد الأصوات كـzip. */
    private void soundsPackDialog() {
        final String[] items = new String[]{
                "تصدير الأصوات (" + SoundsPack.count(this) + " ملف) في zip",
                "استيراد أصوات من zip"};
        new AlertDialog.Builder(this)
                .setTitle("مجلد الأصوات")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            SoundsPack.askExport(AudioLibraryActivity.this);
                        } else {
                            SoundsPack.askImport(AudioLibraryActivity.this);
                        }
                    }
                })
                .show();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        if (request == SoundsPack.REQ_EXPORT) {
            int n = SoundsPack.writeZip(this, data.getData());
            Toast.makeText(this, n >= 0 ? ("اتصدّر " + n + " ملف") : "تعذر التصدير", Toast.LENGTH_SHORT).show();
        } else if (request == SoundsPack.REQ_IMPORT) {
            int n = SoundsPack.readZip(this, data.getData());
            Toast.makeText(this, n >= 0 ? ("اتضاف " + n + " ملف") : "تعذر الاستيراد", Toast.LENGTH_SHORT).show();
        }
    }

    static final int GOLD = 0xFFE0B84A;

    private android.graphics.drawable.GradientDrawable circle(int fill, int stroke) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor(fill);
        g.setStroke(Ui.dp(this, 1), stroke);
        return g;
    }

    private android.graphics.drawable.GradientDrawable luxCard(boolean strong) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                strong ? new int[]{0xFF1B3A63, 0xFF0F2038} : new int[]{0xFF162B4A, 0xFF0D1B30});
        g.setCornerRadius(Ui.dp(this, 18));
        g.setStroke(Ui.dp(this, 1), strong ? 0x99E0B84A : 0x40E0B84A);
        return g;
    }

    private View sectionTitle(String text) {
        TextView t = Ui.text(this, text, 15f, GOLD);
        t.setTypeface(Data.typeface(), Typeface.BOLD);
        t.setGravity(Gravity.RIGHT);
        t.setPadding(Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 4));
        return t;
    }

    private View goldButton(String label, final Runnable run) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER);
        b.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFFC99A2E, 0xFFEBCB6B});
        g.setCornerRadius(Ui.dp(this, 16));
        b.setBackground(g);
        ImageView ic = Ui.icon(this, R.drawable.ic_play, 18);
        ic.setColorFilter(0xFF1A1405);
        b.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        TextView t = Ui.text(this, label, 15f, 0xFF1A1405);
        t.setTypeface(Data.typeface(), Typeface.BOLD);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tl.setMargins(Ui.dp(this, 8), 0, 0, 0);
        b.addView(t, tl);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 48));
        lp.setMargins(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        b.setLayoutParams(lp);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                run.run();
            }
        });
        return b;
    }

    private View tabs() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), Ui.dp(this, 4));
        row.addView(tabChip(0, "الكل"));
        row.addView(tabChip(1, "المفضلة"));
        row.addView(tabChip(2, "القوائم"));
        return row;
    }

    private TextView tabChip(final int which, String label) {
        TextView c = Ui.textImg(this, label, 14.5f, tab == which ? 0xFF1A1405 : 0xFFD9DEE8);
        c.setTypeface(Data.typeface(), Typeface.BOLD);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(Ui.dp(this, 20));
        if (tab == which) {
            g.setColor(GOLD);
        } else {
            g.setColor(0x14FFFFFF);
            g.setStroke(Ui.dp(this, 1), 0x33FFFFFF);
        }
        c.setBackground(g);
        c.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        c.setLayoutParams(lp);
        c.setGravity(Gravity.CENTER);
        c.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tab = which;
                build();
            }
        });
        return c;
    }

    // ------------------------------------------------------------- lists

    private void showTab() {
        box.removeAllViews();
        if (tab == 0) {
            showAll();
        } else if (tab == 1) {
            showFavorites();
        } else {
            showPlaylists();
        }
    }

    private void showAll() {
        final List<JSONObject> all = Player.library();
        final List<String> narr = narrPages();
        if (all.isEmpty() && narr.isEmpty()) {
            TextView empty = Ui.text(this, "لا توجد مقاطع صوتية بعد. نزّل القراءة الصوتية من الإعدادات وهتظهر هنا.",
                    15f, Theme.textDim());
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, Ui.dp(this, 30), 0, 0);
            box.addView(empty);
            return;
        }
        if (!all.isEmpty()) {
            box.addView(goldButton("تشغيل الكل (" + all.size() + " مقطعًا)", new Runnable() {
                @Override
                public void run() {
                    Player.play(AudioLibraryActivity.this, all, 0);
                }
            }));
            for (int i = 0; i < all.size(); i++) {
                box.addView(itemRow(all, i));
            }
        }
        if (!narr.isEmpty()) {
            box.addView(sectionTitle("القراءة الصوتية للصفحات (" + narr.size() + ")"));
            box.addView(goldButton("تشغيل كل القراءات", new Runnable() {
                @Override
                public void run() {
                    List<JSONObject> q = new ArrayList<JSONObject>();
                    for (String id : narr) {
                        q.addAll(narrChunks(id));
                    }
                    if (!q.isEmpty()) {
                        Player.play(AudioLibraryActivity.this, q, 0);
                    }
                }
            }));
            for (final String id : narr) {
                box.addView(narrRow(id));
            }
        }
    }

    /** Pages whose narration pack is on the phone, in the app's page order. */
    private List<String> narrPages() {
        List<String> out = new ArrayList<String>();
        try {
            JSONArray ids = Data.pageIds();
            for (int i = 0; i < ids.length(); i++) {
                String id = ids.optString(i);
                if (id.length() > 0 && !Data.isDeletedPage(id) && Narr.downloaded(this, id)) {
                    out.add(id);
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** One queue entry per narration chunk of a page, labelled with the page title. */
    private List<JSONObject> narrChunks(String id) {
        List<JSONObject> out = new ArrayList<JSONObject>();
        try {
            java.io.File dir = Narr.dir(this, id);
            java.io.InputStream in = new java.io.FileInputStream(new java.io.File(dir, "manifest.json"));
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
            }
            in.close();
            JSONArray ch = new JSONObject(bo.toString("UTF-8")).getJSONArray("chunks");
            String label = Data.pageLabel(id);
            for (int i = 0; i < ch.length(); i++) {
                JSONObject it = new JSONObject();
                it.put("pageId", id);
                it.put("file", new java.io.File(dir, ch.getJSONObject(i).getString("file")).getAbsolutePath());
                it.put("label", ch.length() > 1 ? label + " (" + (i + 1) + "/" + ch.length() + ")" : label);
                out.add(it);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private View narrRow(final String id) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(luxCard(false));
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
        card.setLayoutParams(lp);
        ImageView ic = Ui.icon(this, R.drawable.ic_play, 18);
        ic.setColorFilter(GOLD);
        ic.setBackground(circle(0x26E0B84A, 0x66E0B84A));
        ic.setPadding(Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9));
        card.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 12), 0, 0, 0);
        TextView t = Ui.text(this, Data.pageLabel(id), 16f, 0xFFF5F0E1);
        t.setTypeface(Data.typeface());
        t.setGravity(Gravity.RIGHT);
        col.addView(t);
        TextView sub = Ui.text(this, "قراءة صوتية", 12f, Theme.textDim());
        sub.setGravity(Gravity.RIGHT);
        col.addView(sub);
        card.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                List<JSONObject> q = narrChunks(id);
                if (!q.isEmpty()) {
                    Player.play(AudioLibraryActivity.this, q, 0);
                }
            }
        });
        Theme.press(card);
        return card;
    }

    private void showFavorites() {
        final List<JSONObject> favs = new ArrayList<JSONObject>();
        JSONArray keys = Player.favorites();
        for (int i = 0; i < keys.length(); i++) {
            JSONObject item = Player.itemForKey(keys.optString(i));
            if (item != null) {
                favs.add(item);
            }
        }
        if (favs.isEmpty()) {
            TextView empty = Ui.text(this, "لا مفضلة بعد. اضغط نجمة أي مقطع لإضافته.",
                    15f, Theme.textDim());
            empty.setGravity(Gravity.CENTER);
            box.addView(empty);
            return;
        }
        box.addView(goldButton("تشغيل المفضلة (" + favs.size() + ")", new Runnable() {
            @Override
            public void run() {
                Player.play(AudioLibraryActivity.this, favs, 0);
            }
        }));
        for (int i = 0; i < favs.size(); i++) {
            box.addView(itemRow(favs, i));
        }
    }

    private void showPlaylists() {
        final JSONObject lists = Extras.readObj("audio_playlists");
        box.addView(goldButton("قائمة تشغيل جديدة", new Runnable() {
            @Override
            public void run() {
                playlistDialog(null, null);
            }
        }));

        JSONArray names = lists.names();
        if (names == null || names.length() == 0) {
            TextView hint = Ui.text(this, "القوائم تجمع مقاطع من المكتبة باسم واحد: قائمة للنوم، لما بعد الصلاة، للسيارة...",
                    14f, Theme.textDim());
            hint.setGravity(Gravity.RIGHT);
            box.addView(hint);
            return;
        }
        for (int i = 0; i < names.length(); i++) {
            final String name = names.optString(i);
            final JSONArray keys = lists.optJSONArray(name);
            final int count = keys == null ? 0 : keys.length();

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
            card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            card.setBackground(luxCard(false));
            int pad = Ui.dp(this, 16);
            card.setPadding(pad, pad, pad, pad);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            card.setLayoutParams(lp);

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView nm = Ui.text(this, name, 17f, Theme.text());
            nm.setTypeface(Data.typeface());
            nm.setGravity(Gravity.RIGHT);
            col.addView(nm);
            TextView meta = Ui.text(this, count + " مقطعًا", 13f, Theme.textDim());
            meta.setGravity(Gravity.RIGHT);
            col.addView(meta);
            card.addView(col, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView play = Ui.chip(this, "تشغيل", Theme.withAlpha(Theme.accent(), 0x30));
            play.setTextColor(Theme.text());
            card.addView(play);
            play.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    playPlaylist(name);
                }
            });
            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    playPlaylist(name);
                }
            });
            card.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    playlistOptions(name);
                    return true;
                }
            });
            Theme.press(card);
            box.addView(card);
        }
    }

    private void playPlaylist(String name) {
        JSONObject lists = Extras.readObj("audio_playlists");
        JSONArray keys = lists.optJSONArray(name);
        List<JSONObject> items = new ArrayList<JSONObject>();
        if (keys != null) {
            for (int i = 0; i < keys.length(); i++) {
                JSONObject item = Player.itemForKey(keys.optString(i));
                if (item != null) {
                    items.add(item);
                }
            }
        }
        if (items.isEmpty()) {
            Toast.makeText(this, "القائمة فارغة - أضف مقاطع من المكتبة", Toast.LENGTH_SHORT).show();
            return;
        }
        Player.play(this, items, 0);
    }

    private void playlistOptions(final String name) {
        String[] items = {"إضافة مقاطع من المكتبة", "إعادة التسمية", "حذف القائمة"};
        new ImgBuilder(this).setTitle(name)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            addToPlaylistDialog(name);
                        } else if (which == 1) {
                            playlistDialog(name, null);
                        } else {
                            JSONObject lists = Extras.readObj("audio_playlists");
                            lists.remove(name);
                            Extras.writeObj("audio_playlists", lists);
                            showTab();
                        }
                    }
                }).show();
    }

    private void addToPlaylistDialog(final String name) {
        final List<JSONObject> all = Player.library();
        final String[] labels = new String[all.size()];
        final boolean[] checked = new boolean[all.size()];
        JSONObject lists = Extras.readObj("audio_playlists");
        JSONArray existing = lists.optJSONArray(name);
        for (int i = 0; i < all.size(); i++) {
            JSONObject item = all.get(i);
            labels[i] = item.optString("label");
            String key = item.optString("pageId") + "|" + item.optString("file");
            if (existing != null) {
                for (int j = 0; j < existing.length(); j++) {
                    if (existing.optString(j).equals(key)) {
                        checked[i] = true;
                        break;
                    }
                }
            }
        }
        new ImgBuilder(this).setTitle("مقاطع قائمة " + name)
                .setMultiChoiceItems(labels, checked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which, boolean isChecked) {
                        checked[which] = isChecked;
                    }
                })
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        JSONArray keys = new JSONArray();
                        for (int i = 0; i < all.size(); i++) {
                            if (checked[i]) {
                                JSONObject item = all.get(i);
                                keys.put(item.optString("pageId") + "|" + item.optString("file"));
                            }
                        }
                        JSONObject lists = Extras.readObj("audio_playlists");
                        try {
                            lists.put(name, keys);
                        } catch (Exception ignored) {
                        }
                        Extras.writeObj("audio_playlists", lists);
                        showTab();
                    }
                })
                .setNegativeButton("إلغاء", null).show();
    }

    private void playlistDialog(final String renameFrom, String unused) {
        final EditText in = new EditText(this);
        in.setHint("اسم القائمة");
        in.setTextDirection(View.TEXT_DIRECTION_RTL);
        if (renameFrom != null) {
            in.setText(renameFrom);
        }
        new ImgBuilder(this)
                .setTitle(renameFrom == null ? "قائمة جديدة" : "إعادة التسمية")
                .setView(in)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String name = in.getText().toString().trim();
                        if (name.length() == 0) {
                            return;
                        }
                        JSONObject lists = Extras.readObj("audio_playlists");
                        try {
                            if (renameFrom != null && !renameFrom.equals(name)) {
                                JSONArray moved = lists.optJSONArray(renameFrom);
                                lists.remove(renameFrom);
                                if (moved != null) {
                                    lists.put(name, moved);
                                }
                            } else if (renameFrom == null && !lists.has(name)) {
                                lists.put(name, new JSONArray());
                            }
                        } catch (Exception ignored) {
                        }
                        Extras.writeObj("audio_playlists", lists);
                        showTab();
                    }
                })
                .setNegativeButton("إلغاء", null).show();
    }

    private View itemRow(final List<JSONObject> list, final int pos) {
        final JSONObject item = list.get(pos);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(luxCard(false));
        int pad = Ui.dp(this, 12);
        card.setPadding(pad, Ui.dp(this, 10), pad, Ui.dp(this, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
        card.setLayoutParams(lp);

        ImageView lead = Ui.icon(this, R.drawable.ic_audio, 18);
        lead.setColorFilter(GOLD);
        lead.setBackground(circle(0x26E0B84A, 0x66E0B84A));
        lead.setPadding(Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        llp.setMargins(0, 0, Ui.dp(this, 12), 0);
        card.addView(lead, llp);

        TextView label = Ui.text(this, item.optString("label"), 16f, 0xFFF5F0E1);
        label.setTypeface(Data.typeface());
        label.setGravity(Gravity.RIGHT);
        card.addView(label, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final ImageView fav = Ui.icon(this, Player.isFavorite(item)
                ? R.drawable.ic_star : R.drawable.ic_star_off, 20);
        fav.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Player.toggleFavorite(item);
                fav.setImageResource(Player.isFavorite(item)
                        ? R.drawable.ic_star : R.drawable.ic_star_off);
            }
        });
        card.addView(fav);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Player.play(AudioLibraryActivity.this, list, pos);
            }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                itemOptions(item);
                return true;
            }
        });
        Theme.press(card);
        return card;
    }

    private void itemOptions(final JSONObject item) {
        String[] items = {"تشغيله مرة واحدة", "تكراره عددًا من المرات", "إضافة إلى قائمة",
                Player.isFavorite(item) ? "إزالة من المفضلة" : "إضافة إلى المفضلة"};
        new ImgBuilder(this).setTitle(item.optString("label"))
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0: {
                                List<JSONObject> one = new ArrayList<JSONObject>();
                                one.add(item);
                                Player.play(AudioLibraryActivity.this, one, 0);
                                break;
                            }
                            case 1:
                                roundsDialog(item);
                                break;
                            case 2:
                                pickPlaylist(item);
                                break;
                            case 3:
                                Player.toggleFavorite(item);
                                showTab();
                                break;
                            default:
                                break;
                        }
                    }
                }).show();
    }

    /** Counted repetitions: plays the clip N times in a row. */
    private void roundsDialog(final JSONObject item) {
        final EditText in = new EditText(this);
        in.setInputType(InputType.TYPE_CLASS_NUMBER);
        in.setHint("مثال: 7");
        in.setGravity(Gravity.CENTER);
        new ImgBuilder(this).setTitle("كم مرة يتكرر؟").setView(in)
                .setPositiveButton("تشغيل", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        int rounds = 1;
                        try {
                            rounds = Math.max(1, Integer.parseInt(in.getText().toString().trim()));
                        } catch (Exception ignored) {
                        }
                        List<JSONObject> queue = new ArrayList<JSONObject>();
                        for (int i = 0; i < rounds; i++) {
                            queue.add(item);
                        }
                        Player.play(AudioLibraryActivity.this, queue, 0);
                    }
                })
                .setNegativeButton("إلغاء", null).show();
    }

    private void pickPlaylist(final JSONObject item) {
        final JSONObject lists = Extras.readObj("audio_playlists");
        final JSONArray names = lists.names();
        if (names == null || names.length() == 0) {
            Toast.makeText(this, "أنشئ قائمة أولًا من تبويب القوائم", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[names.length()];
        for (int i = 0; i < names.length(); i++) {
            labels[i] = names.optString(i);
        }
        new ImgBuilder(this).setTitle("إضافة إلى...")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        String name = names.optString(which);
                        JSONArray keys = lists.optJSONArray(name);
                        if (keys == null) {
                            keys = new JSONArray();
                        }
                        String key = item.optString("pageId") + "|" + item.optString("file");
                        for (int i = 0; i < keys.length(); i++) {
                            if (keys.optString(i).equals(key)) {
                                return; // already in
                            }
                        }
                        keys.put(key);
                        try {
                            lists.put(name, keys);
                        } catch (Exception ignored) {
                        }
                        Extras.writeObj("audio_playlists", lists);
                        Toast.makeText(AudioLibraryActivity.this, "أُضيف إلى " + name,
                                Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }

    // ------------------------------------------------------------- player bar

    private View playerBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setBackground(luxCard(true));
        int pad = Ui.dp(this, 12);
        bar.setPadding(pad, Ui.dp(this, 10), pad, Ui.dp(this, 10));
        LinearLayout.LayoutParams barlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        barlp.setMargins(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 10));
        bar.setLayoutParams(barlp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        nowPlaying = Ui.text(this, "لا يوجد تشغيل", 14.5f, 0xFFF6E3A6);
        nowPlaying.setTypeface(Data.typeface());
        nowPlaying.setSingleLine(true);
        nowPlaying.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nowPlaying.setGravity(Gravity.RIGHT);
        row.addView(nowPlaying, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        ImageView prev = Ui.icon(this, R.drawable.ic_back, 20);
        prev.setColorFilter(GOLD);
        prev.setBackground(circle(0x1AFFFFFF, 0x33FFFFFF));
        prev.setPadding(Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9));
        prev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Player.prev(AudioLibraryActivity.this);
            }
        });
        row.addView(prev, new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)));

        playPause = Ui.icon(this, R.drawable.ic_play, 26);
        playPause.setColorFilter(0xFF1A1405);
        playPause.setBackground(circle(GOLD, 0xFFF6E3A6));
        playPause.setPadding(Ui.dp(this, 11), Ui.dp(this, 11), Ui.dp(this, 11), Ui.dp(this, 11));
        playPause.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Player.toggle(AudioLibraryActivity.this);
            }
        });
        LinearLayout.LayoutParams pplp = new LinearLayout.LayoutParams(
                Ui.dp(this, 50), Ui.dp(this, 50));
        pplp.setMargins(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        row.addView(playPause, pplp);

        ImageView next = Ui.icon(this, R.drawable.ic_forward, 20);
        next.setColorFilter(GOLD);
        next.setBackground(circle(0x1AFFFFFF, 0x33FFFFFF));
        next.setPadding(Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9));
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Player.next(AudioLibraryActivity.this);
            }
        });
        row.addView(next, new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)));

        TextView repeatBtn = Ui.chip(this, repeatLabel(), 0x26E0B84A);
        repeatBtn.setTextColor(0xFFF6E3A6);
        repeatBtn.setTextSize(12f);
        repeatBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Player.setRepeat((Player.repeat() + 1) % 3);
                ((TextView) v).setText(repeatLabel());
            }
        });
        row.addView(repeatBtn);
        final float[] steps = {0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f};
        final TextView speedBtn = Ui.chip(this, speedLabel(Data.audioSpeed()), 0x26E0B84A);
        speedBtn.setTextColor(0xFFF6E3A6);
        speedBtn.setTextSize(12f);
        speedBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                float cur = Data.audioSpeed();
                int k = 1;
                for (int i = 0; i < steps.length; i++) {
                    if (Math.abs(steps[i] - cur) < 0.01f) {
                        k = i;
                    }
                }
                float nx = steps[(k + 1) % steps.length];
                Player.setSpeedStep(nx);
                speedBtn.setText(speedLabel(nx));
            }
        });
        row.addView(speedBtn);
        bar.addView(row);

        LinearLayout seekRow = new LinearLayout(this);
        seekRow.setOrientation(LinearLayout.HORIZONTAL);
        seekRow.setGravity(Gravity.CENTER_VERTICAL);
        seek = new SeekBar(this);
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(GOLD));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(GOLD));
        seek.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x33FFFFFF));
        seekRow.addView(seek, new LinearLayout.LayoutParams(0, Ui.dp(this, 30), 1f));
        time = Ui.text(this, "", 12f, Theme.textDim());
        time.setTypeface(Typeface.DEFAULT);
        seekRow.addView(time);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) {
                    Player.seekTo(progress);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
            }
        });
        bar.addView(seekRow);
        return bar;
    }

    private static String speedLabel(float f) {
        String t = f == (int) f ? String.valueOf((int) f) : String.valueOf(f);
        return t + "x";
    }

    @Override
    protected void onStop() {
        super.onStop();
        // leaving the library (home, another page, app closed) stops the audio; a locked screen does not
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        if (!Data.audioKeepOnLeave() && !isChangingConfigurations() && pm != null && pm.isInteractive()) {
            Player.stop(this);
        }
    }

    private String repeatLabel() {
        switch (Player.repeat()) {
            case Player.REPEAT_ALL:
                return "تكرار الكل";
            case Player.REPEAT_ONE:
                return "تكرار المقطع";
            default:
                return "بدون تكرار";
        }
    }

    private void sleepDialog() {
        String[] items = {"بدون مؤقت", "بعد ١٥ دقيقة", "بعد ٣٠ دقيقة", "بعد ٤٥ دقيقة", "بعد ساعة"};
        final int[] mins = {0, 15, 30, 45, 60};
        new ImgBuilder(this).setTitle("مؤقت النوم")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Player.sleepAfter(mins[which]);
                        if (mins[which] > 0) {
                            Toast.makeText(AudioLibraryActivity.this,
                                    "سيتوقف التشغيل بعد " + mins[which] + " دقيقة",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                }).show();
    }

    // ------------------------------------------------------------- listener

    @Override
    public void onTrack(final JSONObject item, final int index, final boolean playing) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                nowPlaying.setText(item == null ? "لا يوجد تشغيل"
                        : item.optString("label") + (Player.size() > 1
                        ? "  (" + (index + 1) + "/" + Player.size() + ")" : ""));
                playPause.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
            }
        });
    }

    @Override
    public void onProgress(final int pos, final int dur) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (dur > 0) {
                    int pp = Math.max(0, Math.min(pos, dur));
                    seek.setMax(dur);
                    seek.setProgress(pp);
                    time.setText(fmt(pp) + " / " + fmt(dur));
                } else {
                    seek.setMax(1);
                    seek.setProgress(0);
                    time.setText("");
                }
            }
        });
    }

    private static String fmt(int ms) {
        int s = ms / 1000;
        return (s / 60) + ":" + String.format(java.util.Locale.US, "%02d", s % 60);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (box != null) {
            try {
                showTab();
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (Player.playing() == false) {
            Player.setListener(null);
        }
        super.onDestroy();
    }
}
