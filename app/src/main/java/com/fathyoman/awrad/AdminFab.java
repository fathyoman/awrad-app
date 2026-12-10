package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/** One floating admin button on every screen while the timed admin session is
 *  active. Reader pages get in-place page actions; home and section screens get
 *  section actions; long-press on any list row gets per-entry actions. */
public final class AdminFab {
    private AdminFab() {
    }

    public static void attach(final Activity a, FrameLayout root) {
        if (root == null || !Data.adminSessionActive()) {
            return;
        }
        TextView fab = new ImgText(a);
        fab.setText("✦");
        fab.setTextSize(22f);
        fab.setTextColor(0xFF08131F);
        fab.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Ui.GOLD);
        g.setStroke(Ui.dp(a, 1), 0xFFFFE9A8);
        fab.setBackground(g);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                Ui.dp(a, 52), Ui.dp(a, 52), Gravity.BOTTOM | Gravity.START);
        lp.setMargins(Ui.dp(a, 16), 0, 0, Ui.dp(a, 16));
        root.addView(fab, lp);
        fab.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (a instanceof PageActivity) {
                    pageMenu((PageActivity) a);
                } else {
                    listMenu(a);
                }
            }
        });
    }

    // ---------------------------------------------------------------- page

    private static void pageMenu(final PageActivity a) {
        final String pid = a.fabPageId();
        String hideLabel = Data.isHidden(pid) ? "إظهار الصفحة في القوائم" : "إخفاء الصفحة من القوائم";
        String undoLabel = Data.canUndo() ? "تراجع عن آخر تعديل" : null;
        java.util.List<String> items = new java.util.ArrayList<>();
        items.add("تعديل نص");
        items.add("إضافة نص جديد");
        items.add("تغيير ترويسة الصفحة من المكتبة");
        items.add("تغيير خلفية الصفحة من المكتبة");
        items.add("إعادة تسمية الصفحة");
        items.add(hideLabel);
        if (undoLabel != null) {
            items.add(undoLabel);
        }
        items.add("استعادة الصفحة الأصلية");
        items.add("شاشة المشرف");
        final String[] arr = items.toArray(new String[0]);
        new ImgBuilder(a)
                .setTitle("تحرير الصفحة")
                .setItems(arr, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        String choice = arr[which];
                        if (choice.equals("تعديل نص")) {
                            pickBlock(a);
                        } else if (choice.equals("إضافة نص جديد")) {
                            a.startInlineEdit(a.fabTextCount());
                        } else if (choice.equals("تغيير ترويسة الصفحة من المكتبة")) {
                            artPicker(a, pid, "banner");
                        } else if (choice.equals("تغيير خلفية الصفحة من المكتبة")) {
                            artPicker(a, pid, "bg");
                        } else if (choice.equals("إعادة تسمية الصفحة")) {
                            renameDialog(a, pid, a);
                        } else if (choice.startsWith("إخفاء") || choice.startsWith("إظهار")) {
                            Data.setHidden(pid, !Data.isHidden(pid));
                            Toast.makeText(a, Data.isHidden(pid) ? "أُخفيت الصفحة" : "ظهرت الصفحة",
                                    Toast.LENGTH_SHORT).show();
                        } else if (choice.equals("تراجع عن آخر تعديل")) {
                            if (Data.undo()) {
                                a.recreate();
                            }
                        } else if (choice.equals("استعادة الصفحة الأصلية")) {
                            Data.restorePage(pid);
                            a.recreate();
                        } else {
                            a.startActivity(new Intent(a, PageAdminActivity.class)
                                    .putExtra("page", pid));
                        }
                    }
                })
                .show();
    }

    private static void pickBlock(final PageActivity a) {
        int n = a.fabTextCount();
        if (n == 0) {
            Toast.makeText(a, "لا توجد نصوص في هذه الصفحة", Toast.LENGTH_SHORT).show();
            return;
        }
        if (n == 1) {
            a.startInlineEdit(0);
            return;
        }
        String[] items = new String[n];
        for (int i = 0; i < n; i++) {
            String head = Data.text(a.fabPageId(), i);
            items[i] = "الجزء " + (i + 1) + ": "
                    + head.substring(0, Math.min(24, head.length())).replace('\n', ' ');
        }
        new ImgBuilder(a)
                .setTitle("اختر الجزء")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        a.startInlineEdit(which);
                    }
                })
                .show();
    }

    public static void editBlock(final PageActivity a, final int index) {
        final EditText e = new EditText(a);
        e.setMinLines(5);
        e.setGravity(Gravity.TOP | Gravity.START);
        e.setTextDirection(View.TEXT_DIRECTION_RTL);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        e.setText(Data.text(a.fabPageId(), index));
        int pad = Ui.dp(a, 14);
        e.setPadding(pad, pad, pad, pad);
        new ImgBuilder(a)
                .setTitle(index < a.fabTextCount() ? "تعديل النص" : "نص جديد")
                .setView(e)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        Data.setText(a.fabPageId(), index, e.getText().toString().trim());
                        a.recreate();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    /** Opens the banner art picker (used by the global star button). */
    public static void bannerPicker(Activity a, String pid) {
        artPicker(a, pid, "banner");
    }

    public static void backgroundPicker(Activity a, String pid) {
        artPicker(a, pid, "bg");
    }

    /** Reader size for one page only (0 = the reader default). */
    public static void pageFontSizePicker(final PageActivity a, final String pid) {
        final float[] sizes = {0f, 17f, 19f, 21f, 23f, 25f, 27f, 30f, 33f, 36f, 38f};
        String[] labels = new String[sizes.length];
        labels[0] = "حجم القارئ الافتراضي";
        for (int i = 1; i < sizes.length; i++) {
            labels[i] = String.valueOf((int) sizes[i]);
        }
        new ImgBuilder(a)
                .setTitle("حجم خط هذه الصفحة")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Data.setPageFontSize(pid, sizes[which]);
                        a.recreate();
                    }
                })
                .show();
    }

    /** Grid picker of the shipped banner/background art; writes page.banner/bg. */
    private static void artPicker(final Activity a, final String pid, final String key) {
        final JSONArray art = Data.artLibrary();
        GridLayout grid = new GridLayout(a);
        // فتحي: صورة واحدة في كل صف بعرض الشاشة، والقايمة بتنزل — مش thumbnail صغير
        grid.setColumnCount(1);
        int pad = Ui.dp(a, 8);
        grid.setPadding(pad, pad, pad, pad);
        int cell = Math.max(Ui.dp(a, 200),
                a.getResources().getDisplayMetrics().widthPixels - Ui.dp(a, 76));

        TextView none = new ImgText(a);
        none.setText("بدون");
        none.setGravity(Gravity.CENTER);
        none.setTextColor(0xFFDDDDDD);
        GradientDrawable nb = new GradientDrawable();
        nb.setColor(0xFF22303A);
        nb.setCornerRadius(Ui.dp(a, 8));
        none.setBackground(nb);
        GridLayout.LayoutParams nlp = new GridLayout.LayoutParams();
        nlp.width = cell;
        nlp.height = Ui.dp(a, 72);
        nlp.setMargins(pad, pad, pad, pad);
        grid.addView(none, nlp);

        // رفع صورة من الهاتف من نفس الشاشة (فتحي): الزر فوق الشبكة، والاختيار بيرجع لـPageActivity
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView upload = new TextView(a);
        upload.setText("رفع من الهاتف");
        upload.setGravity(Gravity.CENTER);
        upload.setTextColor(0xFFF3EAD2);
        upload.setTextSize(16);
        GradientDrawable ub = new GradientDrawable();
        ub.setColor(0xFF123F39);
        ub.setCornerRadius(Ui.dp(a, 10));
        ub.setStroke(Ui.dp(a, 1), 0xFFE8C96A);
        upload.setBackground(ub);
        upload.setPadding(pad, Ui.dp(a, 12), pad, Ui.dp(a, 12));
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ulp.setMargins(pad, pad, pad, pad);
        box.addView(upload, ulp);
        ScrollView gridScroll = new ScrollView(a);
        gridScroll.addView(grid);
        int maxH = (int) (a.getResources().getDisplayMetrics().heightPixels * 0.58f);
        box.addView(gridScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, maxH));

        final AlertDialog dialog = new ImgBuilder(a)
                .setTitle(key.equals("banner") ? "اختر الترويسة" : "اختر الخلفية")
                .setView(box)
                .setNegativeButton("إلغاء", null)
                .create();

        upload.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("image/*");
                    dialog.dismiss();
                    a.startActivityForResult(i, key.equals("banner")
                            ? StarFab.REQ_BANNER : StarFab.REQ_BG);
                } catch (Throwable t) {
                    Toast.makeText(a, "لا يوجد تطبيق لاختيار الصور", Toast.LENGTH_SHORT).show();
                }
            }
        });

        none.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Data.setPageValue(pid, key, "");
                dialog.dismiss();
                a.recreate();
            }
        });

        for (int i = 0; i < art.length(); i++) {
            final String path = art.optString(i);
            ImageView iv = new ImageView(a);
            // فتحي: الصورة على حجمها — بعرض الشاشة وبنسبتها الأصلية، من غير قص
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setAdjustViewBounds(true);
            Bitmap b = Img.getSized(a, path, cell);
            if (b == null) {
                continue;
            }
            iv.setImageBitmap(b);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = cell;
            lp.height = GridLayout.LayoutParams.WRAP_CONTENT;
            lp.setMargins(pad, pad, pad, pad);
            grid.addView(iv, lp);
            iv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Data.setPageValue(pid, key, path);
                    dialog.dismiss();
                    a.recreate();
                }
            });
        }
        dialog.show();
    }

    private static void renameDialog(final Activity a, final String id, final Activity refresh) {
        final EditText e = new EditText(a);
        e.setHint("الاسم الجديد");
        String cur = Data.customTitle(id);
        if (cur != null) {
            e.setText(cur);
        }
        int pad = Ui.dp(a, 14);
        e.setPadding(pad, pad, pad, pad);
        new ImgBuilder(a)
                .setTitle("إعادة التسمية")
                .setView(e)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        Data.setCustomTitle(id, e.getText().toString().trim());
                        if (refresh != null) {
                            refresh.recreate();
                        }
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    // ---------------------------------------------------------------- entries

    /** Long-press menu for one list entry during an admin session. */
    public static void entryMenu(final Activity a, final String parentId, final JSONObject item,
            final Runnable refresh) {
        final String id = item.optString("id");
        String hideLabel = Data.isHidden(id) ? "إظهار" : "إخفاء";
        java.util.List<String> items = new java.util.ArrayList<>();
        items.add("إعادة تسمية");
        items.add(hideLabel);
        items.add("نقل لأعلى");
        items.add("نقل لأسفل");
        items.add(Data.isPinned(id) ? "إلغاء التثبيت" : "تثبيت في الأعلى");
        if (Data.canUndo()) {
            items.add("تراجع عن آخر تعديل");
        }
        final String[] arr = items.toArray(new String[0]);
        new ImgBuilder(a)
                .setTitle("إدارة العنصر")
                .setItems(arr, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        String choice = arr[which];
                        if (choice.equals("إعادة تسمية")) {
                            renameDialog(a, id, a);
                        } else if (choice.equals("إخفاء") || choice.equals("إظهار")) {
                            Data.setHidden(id, !Data.isHidden(id));
                        } else if (choice.equals("نقل لأعلى")) {
                            Data.moveEntry(parentId, id, -1);
                        } else if (choice.equals("نقل لأسفل")) {
                            Data.moveEntry(parentId, id, +1);
                        } else if (choice.equals("تثبيت في الأعلى") || choice.equals("إلغاء التثبيت")) {
                            Data.setPinned(id, choice.equals("تثبيت في الأعلى"));
                        } else if (choice.equals("تراجع عن آخر تعديل")) {
                            Data.undo();
                        }
                        if (refresh != null) {
                            refresh.run();
                        } else {
                            a.recreate();
                        }
                    }
                })
                .show();
    }

    /** Supervisor: resize / recolor one drawer box, saved per box (Fathy 49528709-era edit via parent). */
    public static void rowLookDialog(final Activity a, final String key, final String title,
            final Runnable refresh) {
        final String[] items = {"تكبير المربع", "تصغير المربع", "تغيير اللون", "إعادة الافتراضي"};
        new ImgBuilder(a)
                .setTitle(title)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        float s = Data.rowScale(key);
                        if (which == 0 || which == 1) {
                            s = which == 0 ? Math.min(1.6f, s + 0.15f) : Math.max(0.7f, s - 0.15f);
                            Data.setRowLook(key, s, Data.rowColor(key));
                            if (refresh != null) {
                                refresh.run();
                            } else {
                                a.recreate();
                            }
                            return;
                        }
                        if (which == 2) {
                            rowColorDialog(a, key, title, refresh);
                            return;
                        }
                        Data.setRowLook(key, 1f, 0);
                        if (refresh != null) {
                            refresh.run();
                        } else {
                            a.recreate();
                        }
                    }
                })
                .show();
    }

    private static void rowColorDialog(final Activity a, final String key, final String title,
            final Runnable refresh) {
        final String[] names = {"الافتراضي", "أخضر داكن", "كحلي", "عنابي", "بنفسجي داكن", "بني", "رمادي مزرق"};
        final int[] colors = {0, 0xFF16382C, 0xFF1F3A5F, 0xFF5B2333, 0xFF3E2A56, 0xFF4A3728, 0xFF2F4858};
        new ImgBuilder(a)
                .setTitle("لون: " + title)
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Data.setRowLook(key, Data.rowScale(key), colors[which]);
                        if (refresh != null) {
                            refresh.run();
                        } else {
                            a.recreate();
                        }
                    }
                })
                .show();
    }

    // ---------------------------------------------------------------- lists

    private static void listMenu(final Activity a) {
        java.util.List<String> items = new java.util.ArrayList<>();
        items.add("ترتيب وإدارة الأقسام");
        if (Data.canUndo()) {
            items.add("تراجع عن آخر تعديل");
        }
        items.add("شاشة المشرف");
        items.add("إنهاء وضع المشرف");
        final String[] arr = items.toArray(new String[0]);
        new ImgBuilder(a)
                .setTitle("وضع المشرف")
                .setItems(arr, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        String choice = arr[which];
                        if (choice.equals("ترتيب وإدارة الأقسام")) {
                            a.startActivity(new Intent(a, MenuAdminActivity.class));
                        } else if (choice.equals("تراجع عن آخر تعديل")) {
                            if (Data.undo()) {
                                a.recreate();
                            }
                        } else if (choice.equals("شاشة المشرف")) {
                            a.startActivity(new Intent(a, AdminActivity.class));
                        } else {
                            Data.endAdminSession();
                            a.recreate();
                        }
                    }
                })
                .show();
        Toast.makeText(a, "اضغط مطولاً على أي عنصر في القائمة لإدارته", Toast.LENGTH_LONG).show();
    }
}
