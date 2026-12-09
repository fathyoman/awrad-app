package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Admin control centre: one screen that gathers the management tools that are not
 * tied to a single page - favourites, notes, reminders, statistics, search and
 * replace, the health report, sharing, protection, backup and reader themes.
 */
public class CenterActivity extends Activity {

    private static final int REQ_EXPORT = 51;
    private static final int REQ_IMPORT = 52;
    private static final int REQ_PACK = 53;
    private static final int REQ_AUDIO = 53;
    private static final int REQ_FONT = 54;
    private String pendingAudioPage;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Data.init(this);
        Extras.init(this);
        View v = build();
        FrameLayout wrap = new FrameLayout(this);
        wrap.addView(v, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        StarFab.attach(this, wrap);
        setContentView(wrap);
    }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.gradient());
        root.addView(header());

        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 16);
        box.setPadding(pad, pad, pad, Ui.dp(this, 30));

        group(box, "القراءة والاستخدام");
        box.addView(Ui.row(this, R.drawable.ic_star, "المفضلة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showFavs();
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_edit, "ملاحظاتي", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showNotes();
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_audio, "تذكيرات الأوراد", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showReminders();
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_info, "إحصاءات القراءة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showStats();
            }
        }));

        group(box, "المحتوى");
        box.addView(Ui.row(this, R.drawable.ic_search, "بحث واستبدال في صفحة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                findReplace();
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_text, "الصفحات المعدلة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showEdited();
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_book, "الصفحات الفارغة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showEmpty();
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_image, "صور غير مستخدمة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showUnused();
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_copy, "صور مكررة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showDuplicates();
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_shield, "التحقق من ملفات الأصل", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                verifyOriginals();
            }
        }));

        group(box, "المشاركة");
        box.addView(Ui.row(this, R.drawable.ic_forward, "مشاركة نص صفحة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickPage(new PagePick() {
                    @Override
                    public void onPick(String id) {
                        share(id);
                    }
                });
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_copy, "نسخ نص صفحة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickPage(new PagePick() {
                    @Override
                    public void onPick(String id) {
                        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                                getSystemService(CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("awrad",
                                Extras.pageTextForShare(id)));
                        toast("تم نسخ نص الصفحة");
                    }
                });
            }
        }));

        group(box, "الحماية");
        // Fathy 42558833: المدقق الإملائي — أداة مشرف تعمل بالإنترنت
        box.addView(Ui.row(this, R.drawable.ic_edit, "المدقق الإملائي (يحتاج إنترنت)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PairBar.openWeb(CenterActivity.this, "awOpenTool('awShowSpell')");
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_lock, "تغيير كلمة مرور المشرف", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                changePassword();
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_gear, "مدة جلسة المشرف", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sessionMinutes();
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_info, "سجل عمليات المشرف", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAudit();
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_shield_lock, "قفل التعديل مؤقتًا", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean locked = !Extras.editLocked();
                Extras.setEditLocked(locked);
                if (locked) {
                    Data.endAdminSession();
                }
                toast(locked ? "التعديل مقفول حتى تفتحه من هنا" : "التعديل متاح من جديد");
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_close, "إنهاء جلسة المشرف", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Data.endAdminSession();
                toast("انتهت جلسة المشرف");
                finish();
            }
        }));

        group(box, "النسخ الاحتياطي");
        box.addView(Ui.row(this, R.drawable.ic_save, "تصدير التعديلات", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/json");
                i.putExtra(Intent.EXTRA_TITLE, "awrad-edits.json");
                startActivityForResult(i, REQ_EXPORT);
            }
        }));
        /* 2.03 (Fathy 84708361): one file with the whole edit set - items and the pictures and
           audio they point at - in the same shape the publish pack uses, so the next build takes
           it once. No token, no network. */
        box.addView(Ui.row(this, R.drawable.ic_save, "تصدير حزمة التعديلات (ملف واحد)",
                new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/zip");
                i.putExtra(Intent.EXTRA_TITLE, "awrad-pack.zip");
                startActivityForResult(i, REQ_PACK);
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_restore, "استيراد التعديلات", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                startActivityForResult(i, REQ_IMPORT);
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_info, "حجم بيانات التعديلات", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog("حجم بيانات التعديلات",
                        "ملفات التعديلات والصور المضافة: " + Extras.human(Extras.overlaySize())
                                + "\nالصفحات المعدلة: " + Extras.editedCount()
                                + "\nالصور المضافة: " + countOverlayImages());
            }
        }));

        group(box, "التصميم");
        box.addView(Ui.row(this, R.drawable.ic_copy, "نسخ صفحة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickPage(new PagePick() {
                    @Override
                    public void onPick(String pageId) {
                        String id = Data.copyPage(pageId, "");
                        toast(id == null ? "تعذر النسخ" : "تم إنشاء النسخة في نهاية قائمة الصفحات");
                        if (id != null) {
                            Extras.audit("page copied from " + pageId + " to " + id);
                        }
                    }
                });
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_template, "صفحة جديدة من قالب", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                templateDialog();
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_compare, "مقارنة صفحة بالأصل", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickPage(new PagePick() {
                    @Override
                    public void onPick(String pageId) {
                        compareDialog(pageId);
                    }
                });
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_history, "سجل تعديلات صفحة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickPage(new PagePick() {
                    @Override
                    public void onPick(String pageId) {
                        historyDialog(pageId);
                    }
                });
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_audio, "إضافة صوت لصفحة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickPage(new PagePick() {
                    @Override
                    public void onPick(String pageId) {
                        pendingAudioPage = pageId;
                        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        i.setType("audio/*");
                        startActivityForResult(i, REQ_AUDIO);
                    }
                });
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_font, "إدارة الخطوط", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                fontsDialog();
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_theme, "إدارة الألوان", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                colorsDialog();
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_palette, "ثيمات جاهزة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                themes();
            }
        }));
        box.addView(Ui.row(this, R.drawable.ic_restore, "استعادة التصميم الأصلي", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Data.resetReaderSettings();
                toast("تمت استعادة إعدادات القراءة الأصلية");
            }
        }));

        scroll.addView(box);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private View header() {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        head.setBackground(Skin.res(this, R.drawable.h_tbar));
        int p = Ui.dp(this, 14);
        head.setPadding(p, p, p, p);
        TextView t = Ui.text(this, "مركز التحكم", 20f, 0xFFF5F0E1);
        t.setTypeface(Data.typeface());
        head.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView back = Ui.textImg(this, "‹", 26f, 0xFFE4C76B);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        head.addView(back);
        return head;
    }

    private void group(LinearLayout box, String name) {
        TextView t = Ui.text(this, name, 15f, Ui.GOLD);
        t.setTypeface(Data.typeface());
        t.setPadding(Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 4));
        box.addView(t);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void dialog(String title, String body) {
        TextView t = Ui.text(this, body, 16f, Ui.TEXT_LIGHT);
        t.setTextIsSelectable(true);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        new ImgBuilder(this).setTitle(title).setView(t)
                .setPositiveButton("حسنًا", null).show();
    }

    // ------------------------------------------- section 11: templates and tools

    private void templateDialog() {
        final String[] names = {"صفحة ورد", "صفحة دعاء", "صفحة فائدة"};
        final String[][] bodies = {
                {"بسم الله الرحمن الرحيم", "", "تم بحمد الله"},
                {"اللهم ", "", "آمين"},
                {"قال الإمام:\n", "", ""}};
        new ImgBuilder(this).setTitle("اختر القالب")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        final int t = which;
                        final EditText in = new EditText(CenterActivity.this);
                        in.setHint("اسم الصفحة الجديدة");
                        in.setTextDirection(View.TEXT_DIRECTION_RTL);
                        new ImgBuilder(CenterActivity.this).setTitle("اسم الصفحة")
                                .setView(in)
                                .setPositiveButton("إنشاء", new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d2, int w) {
                                        String name = in.getText().toString().trim();
                                        String id = Data.addPage(name.length() > 0 ? name : names[t]);
                                        if (id == null) {
                                            toast("تعذر الإنشاء");
                                            return;
                                        }
                                        for (int i = 0; i < bodies[t].length; i++) {
                                            if (bodies[t][i].length() > 0) {
                                                Data.setText(id, i, bodies[t][i]);
                                            }
                                        }
                                        Extras.audit("page from template " + names[t] + ": " + id);
                                        toast("أنشئت الصفحة من القالب");
                                    }
                                })
                                .setNegativeButton("إلغاء", null).show();
                    }
                }).show();
    }

    private void compareDialog(String pageId) {
        JSONArray texts = null;
        try {
            org.json.JSONObject p = Data.page(pageId);
            texts = p == null ? null : p.optJSONArray("texts");
        } catch (Throwable ignored) {
        }
        int n = texts == null ? 0 : texts.length();
        StringBuilder out = new StringBuilder();
        int diffs = 0;
        for (int i = 0; i < n; i++) {
            String now = Data.text(pageId, i);
            String orig = Data.originalText(pageId, i);
            if (now == null) {
                now = "";
            }
            if (orig == null) {
                orig = "";
            }
            if (!now.equals(orig)) {
                diffs++;
                out.append("المقطع ").append(i + 1).append(":\nالأصل: ")
                        .append(shorten(orig)).append("\nالحالي: ")
                        .append(shorten(now)).append("\n\n");
            }
        }
        String body = diffs == 0
                ? "هذه الصفحة مطابقة للأصل تمامًا."
                : diffs + " مقطع مختلف:\n\n" + out;
        dialog("مقارنة بالأصل - " + Data.pageLabel(pageId), body);
    }

    private static String shorten(String s) {
        String t = s.trim().replace('\n', ' ');
        return t.length() > 120 ? t.substring(0, 120) + "…" : t;
    }

    private void historyDialog(String pageId) {
        String tail = Extras.auditTail();
        StringBuilder out = new StringBuilder();
        String label = Data.pageLabel(pageId);
        for (String line : tail.split("\n")) {
            if (line.contains(pageId) || line.contains(label)) {
                out.append(line).append("\n");
            }
        }
        if (out.length() == 0) {
            out.append("لا عمليات مسجلة على هذه الصفحة بعد.");
        }
        String when = Extras.editedWhen(pageId);
        if (when.length() > 0) {
            out.append("\nآخر تعديل: ").append(when);
        }
        dialog("سجل التعديلات - " + label, out.toString());
    }

    private void fontsDialog() {
        java.util.List<String> fonts = Data.fonts();
        StringBuilder body = new StringBuilder("الخطوط المتاحة (").append(fonts.size()).append("):\n\n");
        int imported = 0;
        for (String f : fonts) {
            boolean imp = Data.isImportedFont(f);
            if (imp) {
                imported++;
            }
            body.append("• ").append(f).append(imp ? "  (مضاف)" : "").append("\n");
        }
        body.append("\nالمضافة: ").append(imported);
        TextView t = Ui.text(this, body.toString(), 15f, Ui.TEXT_LIGHT);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        new ImgBuilder(this).setTitle("إدارة الخطوط")
                .setView(t)
                .setPositiveButton("استيراد خط (TTF/OTF)", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        i.setType("*/*");
                        startActivityForResult(i, REQ_FONT);
                    }
                })
                .setNegativeButton("إغلاق", null)
                .show();
    }

    private void colorsDialog() {
        final String[] names = {"الذهبي الأصلي", "ذهبي فاتح", "نحاسي", "أخضر زمردي",
                "أزرق سماوي", "أحمر قرمزي", "بنفسجي", "استعادة الافتراضي"};
        final int[] values = {0xFFE0B84A, 0xFFF1D27A, 0xFFB87333, 0xFF2FBF8F,
                0xFF4FA3D1, 0xFF9E2B25, 0xFF7E57C2, 0};
        new ImgBuilder(this).setTitle("لون التمييز (يطبق على كل الشاشات)")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Theme.init(CenterActivity.this);
                        if (values[which] == 0) {
                            Theme.clearCustomAccent();
                        } else {
                            Theme.setCustomAccent(values[which]);
                        }
                        Extras.audit("accent set " + names[which]);
                        toast("حفظ اللون: " + names[which]);
                    }
                }).show();
    }

    // ------------------------------------------------------------- page picking

    private interface PagePick {
        void onPick(String id);
    }

    private void pickPage(final PagePick cb) {
        final JSONArray ids = Data.pageIds();
        final List<String> labels = new ArrayList<>();
        final List<String> real = new ArrayList<>();
        for (int i = 0; i < ids.length(); i++) {
            String id = ids.optString(i);
            labels.add(Data.pageLabel(id));
            real.add(id);
        }
        final EditText filter = new EditText(this);
        filter.setHint("اكتب للتصفية");
        filter.setTextDirection(View.TEXT_DIRECTION_RTL);
        final ArrayAdapter<String> adapter =
                new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, labels);
        final ListView list = new ListView(this);
        list.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        list.setAdapter(adapter);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(filter);
        box.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 320)));
        final AlertDialog d = new ImgBuilder(this).setTitle("اختر الصفحة")
                .setView(box).setNegativeButton("إلغاء", null).create();
        filter.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                String q = s.toString().trim();
                labels.clear();
                real.clear();
                for (int i = 0; i < ids.length(); i++) {
                    String id = ids.optString(i);
                    String label = Data.pageLabel(id);
                    if (q.length() == 0 || label.contains(q)) {
                        labels.add(label);
                        real.add(id);
                    }
                }
                adapter.notifyDataSetChanged();
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
            }
        });
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                d.dismiss();
                if (pos < real.size()) {
                    cb.onPick(real.get(pos));
                }
            }
        });
        d.show();
    }

    // ------------------------------------------------------------------ lists

    private void showList(String title, List<String> labels, List<String> ids, String empty) {
        if (labels.isEmpty()) {
            dialog(title, empty);
            return;
        }
        final List<String> real = ids;
        final ArrayAdapter<String> adapter =
                new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, labels);
        final ListView list = new ListView(this);
        list.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        list.setAdapter(adapter);
        final AlertDialog d = new ImgBuilder(this).setTitle(title)
                .setView(list).setNegativeButton("إغلاق", null).create();
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                d.dismiss();
                if (pos < real.size()) {
                    Intent i = new Intent(CenterActivity.this, PageActivity.class);
                    i.putExtra("page", real.get(pos));
                    startActivity(i);
                }
            }
        });
        d.show();
    }

    private void showFavs() {
        JSONArray a = Extras.favs();
        List<String> labels = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            String id = a.optString(i);
            labels.add(Data.pageLabel(id));
            ids.add(id);
        }
        showList("المفضلة", labels, ids, "لا توجد صفحات في المفضلة بعد. افتح صفحة واستخدم زر المفضلة.");
    }

    private void showNotes() {
        List<String> labels = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        for (String id : Extras.notedPages()) {
            String n = Extras.note(id);
            labels.add(Data.pageLabel(id) + " — " + (n.length() > 40 ? n.substring(0, 40) + "…" : n));
            ids.add(id);
        }
        showList("ملاحظاتي", labels, ids, "لا توجد ملاحظات بعد. من أي صفحة اضغط زر الملاحظة.");
    }

    private void showEdited() {
        List<String> labels = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        for (String id : Extras.editedPages()) {
            String when = Extras.editedWhen(id);
            labels.add(Data.pageLabel(id) + (when.length() > 0 ? "  (" + when + ")" : ""));
            ids.add(id);
        }
        showList("الصفحات المعدلة", labels, ids, "لا توجد صفحات معدلة.");
    }

    private void showEmpty() {
        List<String> labels = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        for (String id : Extras.emptyPages()) {
            labels.add(Data.pageLabel(id));
            ids.add(id);
        }
        showList("صفحات بلا نص ولا صور", labels, ids, "كل الصفحات فيها محتوى.");
    }

    private void showUnused() {
        final List<String> files = Extras.unusedImages();
        StringBuilder sb = new StringBuilder();
        sb.append(files.size()).append(" صورة غير مستخدمة في أي صفحة.\n");
        for (int i = 0; i < Math.min(40, files.size()); i++) {
            sb.append(files.get(i)).append('\n');
        }
        dialog("صور غير مستخدمة", sb.toString());
    }

    private void showDuplicates() {
        toast("جاري فحص الصور…");
        final List<String> dups = Extras.duplicateImages();
        StringBuilder sb = new StringBuilder();
        sb.append(dups.size()).append(" صورة مكررة.\n");
        for (int i = 0; i < Math.min(40, dups.size()); i++) {
            sb.append(dups.get(i)).append('\n');
        }
        dialog("صور مكررة", sb.toString());
    }

    private void verifyOriginals() {
        toast("جاري التحقق…");
        final String report = Data.verifyOriginals();
        dialog("ملفات الأصل", report);
        Extras.audit("verify originals: " + report);
    }

    private void showStats() {
        StringBuilder sb = new StringBuilder();
        sb.append("صفحات التطبيق: ").append(Data.pageIds().length()).append('\n');
        sb.append("صفحات معدلة: ").append(Extras.editedCount()).append('\n');
        sb.append("صفحات بلا محتوى: ").append(Extras.emptyPages().size()).append('\n');
        sb.append("جولات الأذكار المكتملة: ").append(Extras.totalRounds()).append('\n');
        sb.append("النصوص: ").append(Extras.human(Extras.assetSize("text"))).append('\n');
        sb.append("الصور: ").append(Extras.human(Extras.assetSize("img"))).append('\n');
        sb.append("الصوتيات: ").append(Extras.human(Extras.assetSize("audio"))).append('\n');
        sb.append("بيانات التعديلات: ").append(Extras.human(Extras.overlaySize())).append('\n');
        List<String[]> top = Extras.topPages(8);
        if (!top.isEmpty()) {
            sb.append("\nأكثر الصفحات فتحًا:\n");
            for (String[] row : top) {
                sb.append(Data.pageLabel(row[0])).append(" — ").append(row[1]).append('\n');
            }
        }
        dialog("إحصاءات القراءة", sb.toString());
    }

    // --------------------------------------------------------------- reminders

    private void showReminders() {
        final List<String> ids = Extras.remindedPages();
        List<String> labels = new ArrayList<>();
        for (String id : ids) {
            JSONObject r = Extras.reminder(id);
            String t = r == null ? "" : (two(r.optInt("h", 0)) + ":" + two(r.optInt("m", 0)));
            labels.add(t + "  —  " + Data.pageLabel(id));
        }
        labels.add("+ إضافة تذكير جديد");
        final ArrayAdapter<String> adapter =
                new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, labels);
        final ListView list = new ListView(this);
        list.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        list.setAdapter(adapter);
        final AlertDialog d = new ImgBuilder(this).setTitle("تذكيرات الأوراد")
                .setView(list).setNegativeButton("إغلاق", null).create();
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                d.dismiss();
                if (pos >= ids.size()) {
                    addReminder();
                    return;
                }
                final String pageId = ids.get(pos);
                new ImgBuilder(CenterActivity.this)
                        .setTitle(Data.pageLabel(pageId))
                        .setItems(new String[]{"تغيير الوقت", "حذف التذكير"},
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dlg, int which) {
                                        if (which == 0) {
                                            pickTime(pageId);
                                        } else {
                                            Extras.clearReminder(pageId);
                                            toast("تم حذف التذكير");
                                        }
                                    }
                                }).show();
            }
        });
        d.show();
    }

    private String two(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    private void addReminder() {
        pickPage(new PagePick() {
            @Override
            public void onPick(String id) {
                pickTime(id);
            }
        });
    }

    private void pickTime(final String pageId) {
        JSONObject r = Extras.reminder(pageId);
        int h = r == null ? 6 : r.optInt("h", 6);
        int m = r == null ? 0 : r.optInt("m", 0);
        new TimePickerDialog(this, new TimePickerDialog.OnTimeSetListener() {
            @Override
            public void onTimeSet(TimePicker view, int hour, int minute) {
                Extras.setReminder(pageId, hour, minute, Data.pageLabel(pageId));
                toast("تم ضبط التذكير يوميًا " + two(hour) + ":" + two(minute));
            }
        }, h, m, true).show();
    }

    // ------------------------------------------------------------ find replace

    private void findReplace() {
        pickPage(new PagePick() {
            @Override
            public void onPick(final String id) {
                LinearLayout box = new LinearLayout(CenterActivity.this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                int p = Ui.dp(CenterActivity.this, 12);
                box.setPadding(p, p, p, p);
                final EditText find = new EditText(CenterActivity.this);
                find.setHint("النص المطلوب");
                find.setTextDirection(View.TEXT_DIRECTION_RTL);
                final EditText repl = new EditText(CenterActivity.this);
                repl.setHint("البديل (اتركه فارغًا للحذف)");
                repl.setTextDirection(View.TEXT_DIRECTION_RTL);
                box.addView(find);
                box.addView(repl);
                new ImgBuilder(CenterActivity.this)
                        .setTitle(Data.pageLabel(id))
                        .setView(box)
                        .setPositiveButton("استبدال", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                int n = Extras.findReplace(id, find.getText().toString(),
                                        repl.getText().toString());
                                toast(n == 0 ? "لم يُعثر على النص" : "تم استبدال " + n + " موضعًا");
                            }
                        })
                        .setNegativeButton("إلغاء", null).show();
            }
        });
    }

    // ----------------------------------------------------------------- sharing

    private void share(String pageId) {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_SUBJECT, Data.pageLabel(pageId));
        i.putExtra(Intent.EXTRA_TEXT, Extras.pageTextForShare(pageId));
        startActivity(Intent.createChooser(i, "مشاركة الصفحة"));
    }

    // --------------------------------------------------------------- protection

    private void changePassword() {
        // Fathy 80242296: this used to write Data.setPassword, a store no gate reads, so it said
        // «تم تغيير كلمة المرور» and the old one kept working. It now changes the PIN itself.
        Pin.changeDialog(this);
    }

    private void sessionMinutes() {
        final EditText in = new EditText(this);
        in.setHint("عدد الدقائق");
        in.setInputType(InputType.TYPE_CLASS_NUMBER);
        in.setText(String.valueOf(Data.adminSessionMinutes()));
        new ImgBuilder(this).setTitle("مدة جلسة المشرف").setView(in)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        try {
                            int m = Integer.parseInt(in.getText().toString().trim());
                            if (m < 1) {
                                m = 1;
                            }
                            Data.setAdminSessionMinutes(m);
                            toast("مدة الجلسة " + m + " دقيقة");
                        } catch (Exception e) {
                            toast("رقم غير صالح");
                        }
                    }
                }).setNegativeButton("إلغاء", null).show();
    }

    private void showAudit() {
        String tail = Extras.auditTail();
        if (tail.trim().length() == 0) {
            dialog("سجل عمليات المشرف", "السجل فارغ.");
            return;
        }
        dialog("سجل عمليات المشرف", tail);
    }

    private int countOverlayImages() {
        try {
            java.io.File dir = new java.io.File(getFilesDir(), "overlay/img");
            String[] files = dir.list();
            return files == null ? 0 : files.length;
        } catch (Throwable e) {
            return 0;
        }
    }

    // ------------------------------------------------------------------ themes

    private void themes() {
        new ImgBuilder(this)
                .setTitle("ثيمات جاهزة")
                .setItems(new String[]{"فاتح (أصلي)", "ورقي دافئ", "ليلي داكن", "كحلي هادئ"},
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int which) {
                                applyTheme(which);
                            }
                        }).show();
    }

    private void applyTheme(int which) {
        if (which == 0) {
            Data.setBg(0);
            Data.setTextColor(0);
            Data.setNight(false);
            Data.setLineSpacing(1.35f);
        } else if (which == 1) {
            Data.setBg(2);
            Data.setTextColor(3);
            Data.setNight(false);
            Data.setLineSpacing(1.45f);
        } else if (which == 2) {
            Data.setBg(3);
            Data.setTextColor(4);
            Data.setNight(true);
            Data.setLineSpacing(1.5f);
        } else {
            Data.setBg(4);
            Data.setTextColor(4);
            Data.setNight(true);
            Data.setLineSpacing(1.4f);
        }
        Extras.audit("theme applied " + which);
        toast("تم تطبيق الثيم");
    }

    // -------------------------------------------------------------- backup I/O

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        android.net.Uri uri = data.getData();
        try {
            if (request == REQ_EXPORT) {
                java.io.OutputStream out = getContentResolver().openOutputStream(uri);
                out.write(Data.exportOverlay().getBytes("UTF-8"));
                out.close();
                Extras.audit("overlay exported");
                toast("تم تصدير التعديلات");
            } else if (request == REQ_PACK) {
                java.io.OutputStream out = getContentResolver().openOutputStream(uri);
                String err = Publish.exportPack(this, out);
                out.close();
                if (err == null) {
                    Extras.audit("overlay pack exported");
                    toast("تم تصدير حزمة التعديلات");
                } else {
                    toast(err);
                }
            } else if (request == REQ_AUDIO) {
                if (pendingAudioPage != null) {
                    String rel = Data.importFile(pendingAudioPage, "audio", uri, "mp3");
                    if (rel != null) {
                        Extras.audit("audio added to " + pendingAudioPage);
                        toast("أضيف الصوت إلى الصفحة");
                    } else {
                        toast("تعذر نسخ الصوت");
                    }
                    pendingAudioPage = null;
                }
            } else if (request == REQ_FONT) {
                String name = Data.importFont(uri, "");
                if (name.length() > 0) {
                    Extras.audit("font imported " + name);
                    toast("أضيف الخط، اختره من قائمة الخطوط في الإعدادات");
                } else {
                    toast("تعذر نسخ الخط");
                }
            } else if (request == REQ_IMPORT) {
                java.io.InputStream in = getContentResolver().openInputStream(uri);
                java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
                byte[] tmp = new byte[8192];
                int n;
                while ((n = in.read(tmp)) > 0) {
                    buf.write(tmp, 0, n);
                }
                in.close();
                if (Data.importOverlay(new String(buf.toByteArray(), "UTF-8"))) {
                    Extras.audit("overlay imported");
                    toast("تم استيراد التعديلات");
                } else {
                    toast("ملف غير صالح");
                }
            }
        } catch (Throwable e) {
            toast("تعذرت العملية");
        }
    }
}
