package com.fathyoman.awrad;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/**
 * Supervisor: search, a read-only report of the menu against the pages, a preview of what
 * users will get, a full backup downloaded to the phone, and the dated edit log with a
 * return to any point. Nothing here writes the publish path: the preview and the report
 * only read the local layer.
 */
public class AdminAuditActivity extends Activity {

    private static final int REQ_EXPORT = 71;

    private LinearLayout box;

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
            setContentView(Ui.text(this, "تعذر فتح الفحص", 18f, Ui.GOLD));
        }
    }

    private void build() {
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        Theme.apply(root);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(column, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Ui.dp(this, 14);
        bar.setPadding(pad, Ui.dp(this, 12), pad, Ui.dp(this, 6));
        TextView t = Ui.text(this, "بحث وفحص ومعاينة", 22f, Theme.text());
        t.setTypeface(Data.typeface());
        bar.addView(t);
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
        showHome();
    }

    private void showHome() {
        box.removeAllViews();

        box.addView(Ui.row(this, R.drawable.ic_search, "بحث في الكتاب كله",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        SearchUi.open(AdminAuditActivity.this);
                    }
                }));

        box.addView(Ui.row(this, R.drawable.ic_search, "بحث واستبدال في الكتاب كله",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        replaceDialog();
                    }
                }));

        box.addView(Ui.row(this, R.drawable.ic_lock, "شوف التطبيق كمستخدم (5 دقايق)",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Data.startUserView(5);
                        Toast.makeText(AdminAuditActivity.this,
                                "أدوات المشرف اتقفلت 5 دقايق، والجلسة لسه شغالة.",
                                Toast.LENGTH_LONG).show();
                        startActivity(new Intent(AdminAuditActivity.this, MenuActivity.class));
                        finish();
                    }
                }));

        box.addView(Ui.row(this, R.drawable.ic_display, "معاينة زي المستخدم",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        previewDialog();
                    }
                }));

        box.addView(Ui.row(this, R.drawable.ic_info, "اللي هيتنشر ومقارنة بالمنشور",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        new ImgBuilder(AdminAuditActivity.this)
                                .setTitle("اللي هيتنشر (مقارنة بالمنشور)")
                                .setMessage(pendingDetail(AdminAuditActivity.this))
                                .setPositiveButton("تم", null)
                                .show();
                    }
                }));

        box.addView(Ui.row(this, R.drawable.ic_scroll_down, "صفحات مالهاش صف",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pagesWithoutRowDialog();
                    }
                }));

        box.addView(Ui.row(this, R.drawable.ic_close, "صفوف بتشاور على صفحة مش موجودة",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        danglingRowsDialog();
                    }
                }));

        box.addView(Ui.row(this, R.drawable.ic_display, "معاينة على مقاسات شاشات",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        previewPicker();
                    }
                }));

        box.addView(Ui.row(this, R.drawable.ic_star, "سجل خلصت الورد (بالأيام)",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        wirdLogPicker();
                    }
                }));

        box.addView(Ui.row(this, R.drawable.ic_info, "تقرير الأسبوع",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        new ImgBuilder(AdminAuditActivity.this)
                                .setTitle("تقرير الأسبوع")
                                .setMessage(weeklyReport())
                                .setPositiveButton("تم", null)
                                .show();
                    }
                }));

        box.addView(Ui.row(this, R.drawable.ic_history, "تاريخ الصفحة والرجوع",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        historyPagePicker();
                    }
                }));

        box.addView(Ui.row(this, R.drawable.ic_save, "تنزيل نسخة كاملة على التليفون",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        exportDialog();
                    }
                }));

        box.addView(Ui.row(this, R.drawable.ic_history, "سجل التعديلات بالتاريخ والرجوع لنقطة",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        historyDialog();
                    }
                }));
    }

    // ------------------------------------------------------------------ replace

    private void replaceDialog() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 12);
        form.setPadding(pad, pad, pad, pad);
        final android.widget.EditText find = new android.widget.EditText(this);
        find.setHint("الكلمة المطلوبة");
        find.setTextDirection(View.TEXT_DIRECTION_RTL);
        find.setTextColor(Theme.text());
        final android.widget.EditText repl = new android.widget.EditText(this);
        repl.setHint("البديل (سيبه فاضي لو عايز تشيلها)");
        repl.setTextDirection(View.TEXT_DIRECTION_RTL);
        repl.setTextColor(Theme.text());
        form.addView(find);
        form.addView(repl);
        new ImgBuilder(this)
                .setTitle("بحث واستبدال في الكتاب كله")
                .setView(form)
                .setPositiveButton("استبدال", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        final String f = find.getText().toString();
                        final String r = repl.getText().toString();
                        if (f.length() == 0) {
                            Toast.makeText(AdminAuditActivity.this, "اكتب الكلمة الأول",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        final int n = Data.countInBook(f);
                        if (n == 0) {
                            Toast.makeText(AdminAuditActivity.this, "مش موجودة في أي صفحة",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        new ImgBuilder(AdminAuditActivity.this)
                                .setTitle("تأكيد الاستبدال")
                                .setMessage("«" + f + "» موجودة " + n
                                        + " مرة في الكتاب كله. تتبدل بـ«"
                                        + (r.length() == 0 ? "فراغ" : r)
                                        + "» في كل الصفحات؟ التراجع متاح.")
                                .setPositiveButton("نفّذ", new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d2, int w2) {
                                        int[] res = Data.replaceInBook(f, r);
                                        Toast.makeText(AdminAuditActivity.this,
                                                "اتغيّر " + res[0] + " جزء، و" + res[1]
                                                        + " استبدال. التراجع متاح.",
                                                Toast.LENGTH_LONG).show();
                                    }
                                })
                                .setNegativeButton("إلغاء", null)
                                .show();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    // -------------------------------------------------------------- preview / pending

    private void previewDialog() {
        final JSONArray ids = Data.pageIds();
        if (ids.length() == 0) {
            Toast.makeText(this, "لا توجد صفحات", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[ids.length()];
        for (int i = 0; i < ids.length(); i++) {
            labels[i] = Data.pageLabel(ids.optString(i));
        }
        new ImgBuilder(this)
                .setTitle("معاينة زي المستخدم")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        String id = ids.optString(which);
                        startActivity(new Intent(AdminAuditActivity.this, PageActivity.class)
                                .putExtra("page", id)
                                .putExtra("preview", true));
                    }
                })
                .show();
    }

    /** What the local layer carries right now, counted without any network call. */
    static String pendingSummary() {
        StringBuilder sb = new StringBuilder();
        try {
            JSONObject ov = Data.overlayRef();
            JSONObject pages = ov.optJSONObject("pages");
            JSONObject added = ov.optJSONObject("added");
            sb.append("صفحات معدّلة: ").append(pages == null ? 0 : pages.length()).append('\n');
            sb.append("صفحات جديدة: ").append(added == null ? 0 : added.length()).append('\n');
            sb.append("صفحات محذوفة: ").append(len(ov.optJSONArray("deleted"))).append('\n');
            sb.append("صفوف مخفية: ").append(len(ov.optJSONArray("hidden"))).append('\n');
            sb.append("صفوف محذوفة: ").append(len(ov.optJSONArray("removed"))).append('\n');
            sb.append("صفوف مثبّتة: ").append(len(ov.optJSONArray("pinned"))).append('\n');
            sb.append("ترتيب القايمة متغيّر: ")
                    .append(ov.optJSONArray("menu") == null ? "لأ" : "أيوه").append('\n');
        } catch (Throwable e) {
            sb.append("تعذر الحساب");
        }
        return sb.toString();
    }

    /** Every pending item, grouped and named, compared with the last published pack. */
    static String pendingDetail(android.content.Context c) {
        StringBuilder sb = new StringBuilder();
        sb.append(pendingSummary()).append('\n');
        JSONObject applied = null;
        try {
            applied = new JSONObject(c.getSharedPreferences("awrad_publish", MODE_PRIVATE)
                    .getString("appliedMap", "{}"));
        } catch (Throwable ignored) {
        }
        java.util.TreeMap<String, String> now = Publish.items(Data.overlayRef());
        java.util.List<String> edited = new java.util.ArrayList<>();
        java.util.List<String> added = new java.util.ArrayList<>();
        java.util.List<String> dropped = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, String> e : now.entrySet()) {
            String was = applied == null ? null : applied.optString(e.getKey(), null);
            if (was == null) {
                added.add(itemLabel(e.getKey()));
            } else if (!was.equals(sha256(e.getValue()))) {
                edited.add(itemLabel(e.getKey()));
            }
        }
        if (applied != null) {
            java.util.Iterator<String> it = applied.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (!now.containsKey(k)) {
                    dropped.add(itemLabel(k));
                }
            }
        }
        sb.append('\n').append("معدّل عندك ومش منشور: ").append(edited.size()).append('\n');
        appendList(sb, edited, 20);
        sb.append('\n').append("جديد لسه ما اتنشرش: ").append(added.size()).append('\n');
        appendList(sb, added, 20);
        sb.append('\n').append("هيتشال من المنشور: ").append(dropped.size()).append('\n');
        appendList(sb, dropped, 20);
        return sb.toString();
    }

    static void appendList(StringBuilder sb, java.util.List<String> items, int max) {
        for (int i = 0; i < Math.min(max, items.size()); i++) {
            sb.append("• ").append(items.get(i)).append('\n');
        }
        if (items.size() > max) {
            sb.append("… و").append(items.size() - max).append(" غيرهم").append('\n');
        }
    }

    /** A readable name for one publish key (t|page|index, p|page|field, m|list, ...). */
    static String itemLabel(String key) {
        String[] part = key.split("\\|", 3);
        try {
            if ("t".equals(part[0]) && part.length == 3) {
                return "نص «" + Data.pageLabel(part[1]) + "» جزء " + (Integer.parseInt(part[2]) + 1);
            }
            if ("p".equals(part[0]) && part.length == 3) {
                return "إعداد «" + Data.pageLabel(part[1]) + "» (" + part[2] + ")";
            }
            if ("a".equals(part[0]) && part.length > 1) {
                return "صفحة جديدة: " + Data.pageLabel(part[1]);
            }
            if ("ti".equals(part[0]) && part.length > 1) {
                return "عنوان: " + part[1];
            }
            if ("m".equals(part[0]) && part.length > 1) {
                return "القايمة والترتيب (" + part[1] + ")";
            }
            if ("th".equals(part[0]) && part.length > 1) {
                return "الثيم (" + part[1] + ")";
            }
            if ("f".equals(part[0])) {
                return "ترتيب الأزرار";
            }
        } catch (Throwable ignored) {
        }
        return key;
    }

    static String sha256(String text) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(text.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Throwable e) {
            return "";
        }
    }

    static int len(JSONArray a) {
        return a == null ? 0 : a.length();
    }

    /**
     * 1.490 (Fathy via Main): the pre-publish gate. Names every problem the content carries right
     * now, using the same checks as the audit screens; "" means nothing to warn about.
     */
    static String prePublishCheck(android.content.Context c) {
        StringBuilder sb = new StringBuilder();
        try {
            JSONArray empty = Data.emptyPages();
            JSONArray dangling = Data.rowsWithMissingPage();
            JSONArray noRow = Data.pagesWithoutRow();
            JSONArray missing = Data.missingImageRefs();
            if (empty.length() > 0) {
                sb.append("صفحات فاضية (مفيش نص): ").append(empty.length()).append('\n');
                listNames(sb, empty, 12);
                sb.append('\n');
            }
            if (dangling.length() > 0) {
                sb.append("صفوف بتشاور على صفحة ناقصة: ").append(dangling.length()).append('\n');
                for (int i = 0; i < Math.min(12, dangling.length()); i++) {
                    JSONObject o = dangling.optJSONObject(i);
                    if (o != null) {
                        sb.append("• ").append(o.optString("label")).append(" ← ")
                                .append(o.optString("page")).append('\n');
                    }
                }
                if (dangling.length() > 12) {
                    sb.append("… و").append(dangling.length() - 12).append(" غيرهم\n");
                }
                sb.append('\n');
            }
            if (missing.length() > 0) {
                sb.append("صور مسارها مش موجود: ").append(missing.length()).append('\n');
                for (int i = 0; i < Math.min(12, missing.length()); i++) {
                    JSONObject o = missing.optJSONObject(i);
                    if (o != null) {
                        sb.append("• ").append(o.optString("label")).append(" (").append(o.optString("rel"))
                                .append(")\n");
                    }
                }
                if (missing.length() > 12) {
                    sb.append("… و").append(missing.length() - 12).append(" غيرهم\n");
                }
                sb.append('\n');
            }
            if (noRow.length() > 0) {
                sb.append("صفحات مالهاش صف: ").append(noRow.length()).append('\n');
                listNames(sb, noRow, 12);
                sb.append('\n');
            }
            if (sb.length() == 0) {
                return "";
            }
            sb.append("النشر مش هيتمنع، القرار ليك.");
        } catch (Throwable e) {
            return "";
        }
        return sb.toString();
    }

    private static void listNames(StringBuilder sb, JSONArray list, int max) {
        for (int i = 0; i < Math.min(max, list.length()); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o != null) {
                sb.append("• ").append(o.optString("label")).append('\n');
            }
        }
        if (list.length() > max) {
            sb.append("… و").append(list.length() - max).append(" غيرهم\n");
        }
    }

    // ------------------------------------------------------------------ reports

    private void pagesWithoutRowDialog() {
        JSONArray list = Data.pagesWithoutRow();
        if (list.length() == 0) {
            Toast.makeText(this, "كل صفحة ليها صف", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] items = new String[list.length()];
        final JSONArray ids = list;
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            items[i] = o == null ? "" : o.optString("label");
        }
        new ImgBuilder(this)
                .setTitle("صفحات مالهاش صف (" + list.length() + ")")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        JSONObject o = ids.optJSONObject(which);
                        if (o != null) {
                            startActivity(new Intent(AdminAuditActivity.this, PageActivity.class)
                                    .putExtra("page", o.optString("id")));
                        }
                    }
                })
                .show();
    }

    private void danglingRowsDialog() {
        JSONArray list = Data.rowsWithMissingPage();
        if (list.length() == 0) {
            Toast.makeText(this, "مفيش صف بيشاور على صفحة ناقصة", Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append("• ").append(o.optString("label")).append(" ← ").append(o.optString("page"));
        }
        new ImgBuilder(this)
                .setTitle("صفوف بتشاور على صفحة ناقصة (" + list.length() + ")")
                .setMessage(sb.toString())
                .setPositiveButton("تم", null)
                .show();
    }

    // ------------------------------------------------------------------ wird log + week

    private void wirdLogPicker() {
        final JSONArray ids = Data.pageIds();
        if (ids.length() == 0) {
            Toast.makeText(this, "لا توجد صفحات", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[ids.length()];
        for (int i = 0; i < ids.length(); i++) {
            String id = ids.optString(i);
            int streak = Data.wirdStreak(id);
            labels[i] = Data.pageLabel(id) + (streak > 0 ? "  ·  " + streak + " يوم ورا بعض" : "");
        }
        new ImgBuilder(this)
                .setTitle("سجل خلصت الورد")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        showWirdLog(ids.optString(which));
                    }
                })
                .show();
    }

    private void previewPicker() {
        final JSONArray ids = Data.pageIds();
        if (ids.length() == 0) {
            Toast.makeText(this, "لا توجد صفحات", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[ids.length()];
        for (int i = 0; i < ids.length(); i++) {
            labels[i] = Data.pageLabel(ids.optString(i));
        }
        new ImgBuilder(this)
                .setTitle("معاينة على مقاسات شاشات")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        String pid = ids.optString(which);
                        android.widget.ScrollView sc = new android.widget.ScrollView(AdminAuditActivity.this);
                        sc.addView(ScreenPreview.build(AdminAuditActivity.this, pid));
                        new ImgBuilder(AdminAuditActivity.this)
                                .setTitle(Data.pageLabel(pid))
                                .setView(sc)
                                .setPositiveButton("تم", null)
                                .show();
                    }
                })
                .show();
    }

    private void showWirdLog(String pageId) {
        JSONArray days = Data.wirdDoneDays(pageId);
        StringBuilder sb = new StringBuilder();
        sb.append("أيام اتسجلت فيها «خلصت الورد»: ").append(days.length()).append('\n');
        sb.append("أيام ورا بعض: ").append(Data.wirdStreak(pageId)).append('\n');
        if (Data.wirdDoneToday(pageId)) {
            sb.append("النهاردة: مسجّل ✓\n");
        } else {
            sb.append("النهاردة: لسه\n");
        }
        sb.append('\n');
        for (int i = 0; i < Math.min(30, days.length()); i++) {
            sb.append("• ").append(days.optString(i)).append('\n');
        }
        new ImgBuilder(this)
                .setTitle("«" + Data.pageLabel(pageId) + "»")
                .setMessage(sb.toString())
                .setPositiveButton("تم", null)
                .show();
    }

    /** What changed in the last seven days, and what still needs a look. */
    private String weeklyReport() {
        StringBuilder sb = new StringBuilder();
        long weekAgo = System.currentTimeMillis() - 7L * 24 * 3600 * 1000;
        JSONArray hist = Data.pageHistory(null);
        java.util.LinkedHashSet<String> pages = new java.util.LinkedHashSet<>();
        int edits = 0;
        for (int i = 0; i < hist.length(); i++) {
            JSONObject e = hist.optJSONObject(i);
            if (e == null || e.optLong("ts") < weekAgo) {
                continue;
            }
            edits++;
            String pid = e.optString("page", "");
            if (pid.length() > 0 && pages.size() < 60) {
                pages.add(pid);
            }
        }
        sb.append("آخر 7 أيام\n");
        sb.append("تعديلات نص مسجّلة: ").append(edits).append('\n');
        sb.append("صفحات اتعدلت: ").append(pages.size()).append('\n');
        for (String pid : pages) {
            sb.append("• ").append(Data.pageLabel(pid)).append('\n');
        }
        sb.append('\n').append("محتاج مراجعة\n");
        sb.append("صفحات مالهاش صف: ").append(Data.pagesWithoutRow().length()).append('\n');
        sb.append("صفوف بتشاور على صفحة ناقصة: ").append(Data.rowsWithMissingPage().length()).append('\n');
        sb.append("نسخ محلية للرجوع: ").append(Backup.localBackups().size()).append('\n');
        sb.append('\n').append("حالة النشر\n").append(pendingSummary());
        return sb.toString();
    }

    // ------------------------------------------------------------------ page history

    private void historyPagePicker() {
        final JSONArray ids = Data.pageIds();
        if (ids.length() == 0) {
            Toast.makeText(this, "لا توجد صفحات", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[ids.length()];
        for (int i = 0; i < ids.length(); i++) {
            labels[i] = Data.pageLabel(ids.optString(i));
        }
        new ImgBuilder(this)
                .setTitle("تاريخ أي صفحة؟")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        showHistory(ids.optString(which));
                    }
                })
                .show();
    }

    private void showHistory(final String pageId) {
        final JSONArray hist = Data.pageHistory(pageId);
        if (hist.length() == 0) {
            Toast.makeText(this, "مفيش تعديلات مسجّلة على الصفحة دي", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] items = new String[hist.length()];
        for (int i = 0; i < hist.length(); i++) {
            JSONObject e = hist.optJSONObject(i);
            if (e == null) {
                items[i] = "";
                continue;
            }
            String after = e.optString("after", "").replace('\n', ' ');
            items[i] = Backup.stamp(e.optLong("ts")) + " · " + whatChanged(e) + " · "
                    + after.substring(0, Math.min(28, after.length()));
        }
        new ImgBuilder(this)
                .setTitle("تاريخ «" + Data.pageLabel(pageId) + "»")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        final JSONObject e = hist.optJSONObject(which);
                        if (e == null) {
                            return;
                        }
                        String before = e.optString("before", "").replace('\n', ' ');
                        final boolean locked = Data.isPageLocked(e.optString("page", ""));
                        /* 2.03 (Fathy 84708361): a change that is not a text block has no text
                           to go back to, so it is shown as before/after and nothing more. */
                        if (!isTextEdit(e)) {
                            new ImgBuilder(AdminAuditActivity.this)
                                    .setTitle("اللي اتغيّر: " + whatChanged(e))
                                    .setMessage("قبل:\n" + headOf(before)
                                            + "\n\nبعد:\n" + headOf(e.optString("after", "")
                                                    .replace('\n', ' ')))
                                    .setPositiveButton("تم", null)
                                    .show();
                            return;
                        }
                        String note = locked
                                ? "\n\nالصفحة مقفولة، أفتحها وأرجّع التعديل وأقفلها تاني؟" : "";
                        new ImgBuilder(AdminAuditActivity.this)
                                .setTitle("رجوع لهذا التعديل")
                                .setMessage("الجزء " + (e.optInt("index", 0) + 1)
                                        + " هيرجع للنص اللي كان قبل التعديل:\n"
                                        + before.substring(0, Math.min(120, before.length()))
                                        + note)
                                .setPositiveButton(locked ? "افتح وأرجّع" : "رجوع",
                                        new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d2, int w2) {
                                        boolean ok = locked ? Data.revertPageEditUnlocking(e)
                                                : Data.revertPageEdit(e);
                                        Toast.makeText(AdminAuditActivity.this,
                                                ok ? "تم الرجوع" : "مش هينفع",
                                                Toast.LENGTH_LONG).show();
                                    }
                                })
                                .setNegativeButton("إلغاء", null)
                                .show();
                    }
                })
                .show();
    }

    /** 2.03: a readable name for what a recorded key touched. */
    private static String whatChanged(JSONObject e) {
        String key = e.optString("key", "");
        if (key.length() == 0 || key.startsWith("t|")) {
            return "الجزء " + (e.optInt("index", 0) + 1);
        }
        if (key.startsWith("p|")) {
            String f = key.substring(key.lastIndexOf('|') + 1);
            if ("banner".equals(f)) {
                return "ترويسة الصفحة";
            }
            if ("bg".equals(f)) {
                return "خلفية الصفحة";
            }
            return "خاصية الصفحة: " + f;
        }
        if (key.startsWith("st|")) {
            return "شكل بلوك";
        }
        if (key.startsWith("a|")) {
            return "صفحة مضافة";
        }
        if (key.startsWith("ti|")) {
            return "عنوان";
        }
        if (key.startsWith("m|menu")) {
            return "ترتيب الصفوف";
        }
        if (key.startsWith("m|hidden")) {
            return "صفوف مخفية";
        }
        if (key.startsWith("m|pinned")) {
            return "صفوف مثبتة";
        }
        if (key.startsWith("m|deleted") || key.startsWith("m|removed")) {
            return "صفوف محذوفة";
        }
        if (key.startsWith("ri|")) {
            return "صورة صف";
        }
        if (key.startsWith("rb|")) {
            return "خلفية صف";
        }
        if (key.startsWith("r")) {
            return "شكل صف";
        }
        if (key.startsWith("th|")) {
            return "ثيم";
        }
        if (key.startsWith("f|")) {
            return "ترتيب الأزرار";
        }
        return key;
    }

    /** True for a recorded text-block edit, the only kind that can be put back in one tap. */
    private static boolean isTextEdit(JSONObject e) {
        String key = e.optString("key", "");
        return key.length() == 0 || key.startsWith("t|");
    }

    private static String headOf(String s) {
        String t = s == null ? "" : s.trim();
        if (t.length() == 0) {
            return "(فاضي)";
        }
        return t.length() <= 90 ? t : t.substring(0, 90) + "…";
    }

    // ------------------------------------------------------------------ backup out

    private void exportDialog() {
        new ImgBuilder(this)
                .setTitle("نسخة كاملة على التليفون")
                .setMessage("هتتنزّل نسخة واحدة فيها التعديلات والإعدادات والقايمة، تقدر تحتفظ بيها أو ترجّعها بعدين.")
                .setPositiveButton("تنزيل", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        i.setType("application/json");
                        i.putExtra(Intent.EXTRA_TITLE,
                                "awrad-backup-" + Backup.stamp(System.currentTimeMillis()) + ".json");
                        try {
                            startActivityForResult(i, REQ_EXPORT);
                        } catch (Throwable e) {
                            Toast.makeText(AdminAuditActivity.this, "الجهاز مش بيدعم التنزيل ده",
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_EXPORT || res != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        try {
            String json = Backup.makeBackup().toString();
            OutputStream out = getContentResolver().openOutputStream(uri);
            if (out == null) {
                Toast.makeText(this, "تعذر الكتابة", Toast.LENGTH_LONG).show();
                return;
            }
            out.write(json.getBytes("UTF-8"));
            out.flush();
            out.close();
            Toast.makeText(this, "تم تنزيل النسخة", Toast.LENGTH_LONG).show();
        } catch (Throwable e) {
            Toast.makeText(this, "تعذر تنزيل النسخة", Toast.LENGTH_LONG).show();
        }
    }

    // ------------------------------------------------------------------ history

    private void historyDialog() {
        List<File> local = Backup.localBackups();
        final JSONArray log = Backup.adminLogEntries();
        StringBuilder sb = new StringBuilder();
        if (log != null && log.length() > 0) {
            int n = Math.min(log.length(), 40);
            for (int i = n - 1; i >= 0; i--) {
                JSONObject e = log.optJSONObject(i);
                if (e == null) {
                    continue;
                }
                String action = e.optString("action", "");
                if (action.length() > 0) {
                    sb.append("• ").append(Backup.stamp(e.optLong("ts"))).append(" — ")
                            .append(action).append('\n');
                }
            }
        }
        String head = sb.length() == 0 ? "مفيش عمليات مسجّلة بعد." : sb.toString();
        if (local.isEmpty()) {
            new ImgBuilder(this)
                    .setTitle("سجل التعديلات")
                    .setMessage(head + "\n\nمفيش نسخ محلية للرجوع لها بعد.")
                    .setPositiveButton("تم", null)
                    .show();
            return;
        }
        String[] items = new String[local.size() + 1];
        items[0] = "آخر العمليات المسجّلة";
        for (int i = 0; i < local.size(); i++) {
            File f = local.get(i);
            items[i + 1] = "رجوع لنقطة " + Backup.stamp(f.lastModified())
                    + " · " + (f.length() / 1024) + " ك.ب";
        }
        final List<File> files = local;
        new ImgBuilder(this)
                .setTitle("سجل التعديلات والرجوع لنقطة")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            new ImgBuilder(AdminAuditActivity.this)
                                    .setTitle("آخر العمليات")
                                    .setMessage(head)
                                    .setPositiveButton("تم", null)
                                    .show();
                            return;
                        }
                        confirmRestore(files.get(which - 1));
                    }
                })
                .show();
    }

    private void confirmRestore(final File f) {
        new ImgBuilder(this)
                .setTitle("رجوع لنقطة")
                .setMessage("رجوع للنسخة المحفوظة " + Backup.stamp(f.lastModified())
                        + "؟ التعديلات الحالية بعد النقطة دي بتتشال.")
                .setPositiveButton("رجوع", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        String text = readFile(f);
                        if (text == null) {
                            Toast.makeText(AdminAuditActivity.this, "تعذر قراءة النسخة",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        try {
                            boolean ok = Backup.restore(new JSONObject(text));
                            Toast.makeText(AdminAuditActivity.this,
                                    ok ? "تم الرجوع. أعد فتح التطبيق." : "النسخة غير صالحة",
                                    Toast.LENGTH_LONG).show();
                        } catch (Throwable e) {
                            Toast.makeText(AdminAuditActivity.this, "النسخة غير صالحة",
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private String readFile(File f) {
        try {
            InputStream in = new FileInputStream(f);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] tmp = new byte[8192];
            int n;
            while ((n = in.read(tmp)) > 0) {
                buf.write(tmp, 0, n);
            }
            in.close();
            return new String(buf.toByteArray(), "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }
}
