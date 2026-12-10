package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/** Edit one page: every text block, its background image, its audio, or restore it. */
public class PageAdminActivity extends Activity {

    private String pageId;
    private LinearLayout box;
    private final java.util.List<EditText> editors = new java.util.ArrayList<>();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Data.init(this);
        pageId = getIntent().getStringExtra("page");
        if (pageId == null) {
            finish();
            return;
        }
        build();
    }

    private void build() {
        JSONObject page = Data.page(pageId);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        head.setBackgroundColor(Ui.BG_DARK);
        int p = Ui.dp(this, 14);
        head.setPadding(p, p, p, p);
        TextView t = Ui.text(this, Data.pageLabel(pageId), 18f, Ui.TEXT_LIGHT);
        t.setTypeface(Data.typeface());
        head.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView back = Ui.textImg(this, "‹", 26f, Ui.GOLD);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        head.addView(back);
        root.addView(head);

        ScrollView scroll = new ScrollView(this);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 14);
        box.setPadding(pad, pad, pad, Ui.dp(this, 40));

        JSONArray texts = page.optJSONArray("texts");
        editors.clear();
        if (texts == null || texts.length() == 0) {
            TextView none = Ui.text(this, getString(R.string.empty_page), 14f, Ui.TEXT_DIM);
            box.addView(none);
            final EditText first = editor("");
            editors.add(first);
            box.addView(labelFor(getString(R.string.text_index) + " 1"));
            box.addView(first);
        } else {
            for (int i = 0; i < texts.length(); i++) {
                EditText e = editor(Data.text(pageId, i));
                editors.add(e);
                box.addView(labelFor(getString(R.string.text_index) + " " + (i + 1)
                        + (Data.isEdited(pageId, i) ? "  •  معدّل" : "")));
                box.addView(e);
            }
        }

        box.addView(buttons());
        scroll.addView(box);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private TextView labelFor(String s) {
        TextView tv = Ui.text(this, s, 13f, Ui.GOLD);
        tv.setTypeface(Data.typeface());
        tv.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        return tv;
    }

    private EditText editor(String value) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setTextSize(15f);
        e.setTextColor(0xFF111111);
        e.setBackgroundColor(0xFFF7F3E8);
        e.setTypeface(Data.typeface());
        e.setGravity(Gravity.RIGHT | Gravity.TOP);
        e.setTextDirection(View.TEXT_DIRECTION_RTL);
        e.setMinLines(6);
        e.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, Ui.dp(this, 8));
        e.setLayoutParams(lp);
        return e;
    }

    private View buttons() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, Ui.dp(this, 16), 0, 0);

        Button save = action(getString(R.string.save), 0xFFC9A227, 0xFF0B2545);
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                /* Fix #4: this said «اتحفظ» no matter what. Data.setText returns false for a locked
                   page or a write that did not land, so ask it and say what really happened, the
                   same rule the reader's inline save already follows. */
                if (Data.isPageLocked(pageId)) {
                    Toast.makeText(PageAdminActivity.this,
                            "الصفحة مقفولة — افتح التعديل من لوحة المشرف الأول", Toast.LENGTH_LONG).show();
                    return;
                }
                for (int i = 0; i < editors.size(); i++) {
                    String t = editors.get(i).getText().toString();
                    if (Data.setText(pageId, i, t)) {
                        continue;
                    }
                    Extras.saveDraft(pageId, i, t);
                    Extras.audit("page admin text save FAILED " + pageId + "#" + i
                            + " (" + t.length() + " chars)");
                    Toast.makeText(PageAdminActivity.this,
                            "تعذّر الحفظ — النص محفوظ كمسودة", Toast.LENGTH_LONG).show();
                    return;
                }
                for (int i = 0; i < editors.size(); i++) {
                    Extras.clearDraft(pageId, i);
                }
                Extras.markEdited(pageId);
                Toast.makeText(PageAdminActivity.this, R.string.saved, Toast.LENGTH_SHORT).show();
            }
        });
        col.addView(save);

        Button bg = action(getString(R.string.choose_image), 0xFF122F52, Ui.TEXT_LIGHT);
        bg.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                startActivityForResult(i, 11);
            }
        });
        col.addView(bg);

        Button audio = action(getString(R.string.choose_audio), 0xFF122F52, Ui.TEXT_LIGHT);
        audio.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("audio/*");
                startActivityForResult(i, 12);
            }
        });
        col.addView(audio);

        Button restore = action(getString(R.string.restore_page), 0xFF2A1A1A, 0xFFE06C6C);
        restore.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new ImgBuilder(PageAdminActivity.this)
                        .setTitle(getString(R.string.restore_page))
                        .setMessage(getString(R.string.restore_confirm))
                        .setPositiveButton(getString(R.string.ok), new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                Data.restorePage(pageId);
                                build();
                                Toast.makeText(PageAdminActivity.this, R.string.saved, Toast.LENGTH_SHORT).show();
                            }
                        })
                        .setNegativeButton(getString(R.string.cancel), null)
                        .show();
            }
        });
        col.addView(restore);
        return col;
    }

    private Button action(String label, int bg, int fg) {
        Button b = new ImgBtn(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(fg);
        b.setTypeface(Data.typeface());
        b.setBackground(Ui.pill(this, bg));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        b.setLayoutParams(lp);
        return b;
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        String ext = req == 11 ? "png" : "mp3";
        String mime = getContentResolver().getType(uri);
        if (mime != null) {
            int slash = mime.indexOf('/');
            if (slash > 0 && slash < mime.length() - 1) {
                ext = mime.substring(slash + 1).replace("mpeg", "mp3").replace("x-wav", "wav");
            }
        }
        String rel = Data.importFile(pageId, req == 11 ? "images" : "audio", uri, ext);
        if (rel != null && req == 12) {
            Data.setPageValue(pageId, "audioLabel", getString(R.string.audio));
        }
        Toast.makeText(this, rel != null ? R.string.saved : R.string.empty_page,
                Toast.LENGTH_SHORT).show();
    }
}
