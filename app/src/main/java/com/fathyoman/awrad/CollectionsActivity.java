package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * المجموعات والتصنيفات (feature-list section 3): themed collections that
 * assemble themselves by matching the app's own pages (صباح، مساء، نوم، بعد
 * الصلاة، الجمعة، صلاة على النبي، استغفار، تهليل، أدعية...) plus personal
 * tags the user pins on any page. No content is invented - collections only
 * gather pages that already exist in the app.
 */
public class CollectionsActivity extends Activity {

    private LinearLayout box;
    private final Map<String, String> textCache = new LinkedHashMap<String, String>();

    /** name -> keywords that mark a page as part of the collection. */
    private static final String[][] THEMES = {
            {"أذكار الصباح", "صباح"},
            {"أذكار المساء", "مساء"},
            {"أذكار النوم", "النوم", "نوم"},
            {"بعد الصلاة", "بعد الصلاة", "أذكار الصلاة"},
            {"يوم الجمعة", "الجمعة"},
            {"الصلاة على النبي", "الصلاة على", "اللهم صل", "صلوا عليه", "الصلاة الإبراهيمية"},
            {"الاستغفار", "استغفر", "الاستغفار"},
            {"التهليل والتكبير", "لا إله إلا الله", "الله أكبر", "التكبير"},
            {"الأدعية", "دعاء", "الدعاء"},
            {"الرقى والتحصينات", "رقية", "الرقية", "تحصين", "المعوذتين"},
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            Data.init(this);
            Extras.init(this);
            Theme.init(this);
            build();
        } catch (Throwable e) {
            Data.saveCrash(e);
            setContentView(Ui.text(this, "تعذر فتح المجموعات", 18f, Ui.GOLD));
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

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Ui.dp(this, 14);
        bar.setPadding(pad, Ui.dp(this, 12), pad, Ui.dp(this, 6));
        TextView title = Ui.text(this, "المجموعات", 22f, Theme.text());
        title.setTypeface(Data.typeface());
        bar.addView(title);
        column.addView(bar);

        ScrollView scroll = new ScrollView(this);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(pad, Ui.dp(this, 4), pad, Ui.dp(this, 24));
        scroll.addView(box);
        column.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        StarFab.attach(this, root);
        showCollections();
    }

    // ------------------------------------------------------------- matching

    /** Pages whose label or full text contains any of the keywords. */
    private List<String> match(String[] keywords) {
        List<String> out = new ArrayList<String>();
        try {
            JSONArray ids = Data.pageIds();
            for (int i = 0; i < ids.length(); i++) {
                String id = ids.optString(i);
                if (id.length() == 0 || Data.isDeletedPage(id)) {
                    continue;
                }
                String text = pageText(id);
                for (String kw : keywords) {
                    if (text.contains(kw)) {
                        out.add(id);
                        break;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** Label + title + every text block of a page, cached per screen. */
    private String pageText(String id) {
        String cached = textCache.get(id);
        if (cached != null) {
            return cached;
        }
        StringBuilder hay = new StringBuilder(Data.pageLabel(id));
        JSONObject page = Data.page(id);
        if (page != null) {
            hay.append('\n').append(page.optString("title", ""));
            hay.append('\n').append(page.optString("name", ""));
        }
        for (int j = 0; j < 60; j++) {
            String block = Data.text(id, j);
            if (block.length() == 0) {
                break;
            }
            hay.append('\n').append(block);
        }
        String text = hay.toString();
        textCache.put(id, text);
        return text;
    }

    // ------------------------------------------------------------- ui

    private void showCollections() {
        box.removeAllViews();

        TextView lead = Ui.text(this, "مجموعات جاهزة من محتوى التطبيق نفسه، ووسومك الشخصية أسفلها.",
                13f, Theme.textDim());
        lead.setGravity(Gravity.RIGHT);
        box.addView(lead);

        for (final String[] theme : THEMES) {
            final List<String> pages = match(theme);
            if (pages.isEmpty()) {
                continue;
            }
            box.addView(collectionCard(theme[0], pages.size() + " صفحة",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            showPages(theme[0], pages);
                        }
                    }));
        }

        // personal tags
        TextView tagsTitle = Ui.text(this, "وسومي", 18f, Theme.text());
        tagsTitle.setTypeface(Data.typeface());
        tagsTitle.setGravity(Gravity.RIGHT);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.setMargins(0, Ui.dp(this, 18), 0, Ui.dp(this, 6));
        box.addView(tagsTitle, tlp);

        final JSONObject tags = Extras.readObj("page_tags");
        JSONArray names = tags.names();
        if (names == null || names.length() == 0) {
            TextView hint = Ui.text(this, "لا وسوم بعد. افتح وسمًا جديدًا واختر صفحاته.",
                    14f, Theme.textDim());
            hint.setGravity(Gravity.RIGHT);
            box.addView(hint);
        } else {
            for (int i = 0; i < names.length(); i++) {
                final String tag = names.optString(i);
                JSONArray arr = tags.optJSONArray(tag);
                final List<String> pages = new ArrayList<String>();
                if (arr != null) {
                    for (int j = 0; j < arr.length(); j++) {
                        String id = arr.optString(j);
                        if (id.length() > 0 && !Data.isDeletedPage(id)) {
                            pages.add(id);
                        }
                    }
                }
                box.addView(collectionCard("#" + tag, pages.size() + " صفحة",
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                showPages("#" + tag, pages);
                            }
                        }));
            }
        }

        TextView newTag = Ui.chip(this, "+ وسم جديد", Theme.withAlpha(Theme.accent(), 0x35));
        newTag.setTextColor(Theme.text());
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlp.setMargins(0, Ui.dp(this, 12), 0, 0);
        box.addView(newTag, nlp);
        newTag.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tagDialog();
            }
        });
    }

    private View collectionCard(String name, String meta, View.OnClickListener click) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(Theme.card(this));
        int pad = Ui.dp(this, 16);
        card.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
        card.setLayoutParams(lp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView nm = Ui.text(this, name, 17f, Theme.text());
        nm.setTypeface(Data.typeface());
        nm.setGravity(Gravity.RIGHT);
        col.addView(nm);
        TextView mt = Ui.text(this, meta, 13f, Theme.textDim());
        mt.setGravity(Gravity.RIGHT);
        col.addView(mt);
        card.addView(col, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = Ui.text(this, "‹", 24f, Theme.accent());
        card.addView(arrow);
        card.setOnClickListener(click);
        Theme.press(card);
        return card;
    }

    private void showPages(String title, List<String> pages) {
        box.removeAllViews();

        TextView back = Ui.chip(this, "‹ المجموعات", Theme.withAlpha(Theme.accent(), 0x25));
        back.setTextColor(Theme.text());
        box.addView(back);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showCollections();
            }
        });

        TextView head = Ui.text(this, title, 20f, Theme.text());
        head.setTypeface(Data.typeface());
        head.setGravity(Gravity.RIGHT);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hlp.setMargins(0, Ui.dp(this, 8), 0, Ui.dp(this, 6));
        box.addView(head, hlp);

        for (final String id : pages) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
            card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            card.setBackground(Theme.card(this));
            int pad = Ui.dp(this, 14);
            card.setPadding(pad, Ui.dp(this, 12), pad, Ui.dp(this, 12));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            card.setLayoutParams(lp);

            TextView nm = Ui.text(this, Data.pageLabel(id), 16f, Theme.text());
            nm.setTypeface(Data.typeface());
            nm.setGravity(Gravity.RIGHT);
            card.addView(nm, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent i = new Intent(CollectionsActivity.this, PageActivity.class);
                    i.putExtra("page", id);
                    startActivity(i);
                }
            });
            card.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    pageOptions(id);
                    return true;
                }
            });
            Theme.press(card);
            box.addView(card);
        }
    }

    /** Source info and similar pages for one page. */
    private void pageOptions(final String id) {
        String[] items = {"معلومات الصفحة", "صفحات مشابهة"};
        new ImgBuilder(this).setTitle(Data.pageLabel(id))
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            sourceInfo(id);
                        } else {
                            similar(id);
                        }
                    }
                }).show();
    }

    private void sourceInfo(String id) {
        JSONObject page = Data.page(id);
        StringBuilder b = new StringBuilder();
        b.append("الاسم: ").append(Data.pageLabel(id)).append("\n");
        b.append("المعرّف: ").append(id).append("\n");
        if (page != null) {
            JSONArray blocks = page.optJSONArray("texts");
            b.append("عدد الفقرات: ").append(blocks == null ? 0 : blocks.length()).append("\n");
            String audio = page.optString("audioFile", "");
            JSONArray audioList = page.optJSONArray("audio");
            int clips = audio.length() > 0 ? 1 : (audioList == null ? 0 : audioList.length());
            b.append("مقاطع صوتية: ").append(clips).append("\n");
        }
        new ImgBuilder(this).setTitle("معلومات الصفحة")
                .setMessage(b.toString())
                .setPositiveButton("إغلاق", null).show();
    }

    /** Pages sharing words with this page's label. */
    private void similar(String id) {
        String label = Data.pageLabel(id);
        List<String> keywords = new ArrayList<String>();
        for (String w : label.split("\\s+")) {
            if (w.length() >= 3) {
                keywords.add(w);
            }
        }
        List<String> out = new ArrayList<String>();
        if (!keywords.isEmpty()) {
            out = match(keywords.toArray(new String[0]));
            out.remove(id);
        }
        if (out.isEmpty()) {
            new ImgBuilder(this).setTitle("صفحات مشابهة")
                    .setMessage("لا توجد صفحات مشابهة.")
                    .setPositiveButton("إغلاق", null).show();
            return;
        }
        showPages("مشابهة لـ: " + label, out);
    }

    private void tagDialog() {
        final EditText in = new EditText(this);
        in.setHint("اسم الوسم (مثل: وردي اليومي)");
        in.setTextDirection(View.TEXT_DIRECTION_RTL);
        new ImgBuilder(this).setTitle("وسم جديد").setView(in)
                .setPositiveButton("إنشاء", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String name = in.getText().toString().trim();
                        if (name.length() == 0) {
                            return;
                        }
                        pickTagPages(name);
                    }
                })
                .setNegativeButton("إلغاء", null).show();
    }

    /** Multi-select page picker for a tag. */
    private void pickTagPages(final String tag) {
        final JSONArray ids = Data.pageIds();
        final List<String> real = new ArrayList<String>();
        for (int i = 0; i < ids.length(); i++) {
            String id = ids.optString(i);
            if (id.length() > 0 && !Data.isDeletedPage(id)) {
                real.add(id);
            }
        }
        final String[] labels = new String[real.size()];
        final boolean[] checked = new boolean[real.size()];
        JSONObject tags = Extras.readObj("page_tags");
        JSONArray existing = tags.optJSONArray(tag);
        for (int i = 0; i < real.size(); i++) {
            labels[i] = Data.pageLabel(real.get(i));
            if (existing != null) {
                for (int j = 0; j < existing.length(); j++) {
                    if (existing.optString(j).equals(real.get(i))) {
                        checked[i] = true;
                        break;
                    }
                }
            }
        }
        new ImgBuilder(this).setTitle("صفحات وسم " + tag)
                .setMultiChoiceItems(labels, checked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which, boolean isChecked) {
                        checked[which] = isChecked;
                    }
                })
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        JSONArray arr = new JSONArray();
                        for (int i = 0; i < real.size(); i++) {
                            if (checked[i]) {
                                arr.put(real.get(i));
                            }
                        }
                        JSONObject tags = Extras.readObj("page_tags");
                        try {
                            tags.put(tag, arr);
                        } catch (Exception ignored) {
                        }
                        Extras.writeObj("page_tags", tags);
                        showCollections();
                    }
                })
                .setNegativeButton("إلغاء", null).show();
    }
}
