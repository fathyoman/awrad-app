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

        box.addView(Ui.row(this, R.drawable.ic_display, "معاينة زي المستخدم",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        previewDialog();
                    }
                }));

        box.addView(Ui.row(this, R.drawable.ic_info, "اللي هيتنشر (من غير رفع)",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        new ImgBuilder(AdminAuditActivity.this)
                                .setTitle("اللي هيتنشر")
                                .setMessage(pendingSummary())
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
    private String pendingSummary() {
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

    private int len(JSONArray a) {
        return a == null ? 0 : a.length();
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
