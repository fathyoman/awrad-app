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
        items.add("شكل البلوك (عريض/حجم/لون/محاذاة)");
        items.add("مسح بلوك");
        items.add("تحريك بلوك لأعلى");
        items.add("تحريك بلوك لأسفل");
        items.add("إضافة عنوان");
        items.add("إضافة دعاء");
        items.add("إضافة فاصل");
        items.add("تغيير ترويسة الصفحة من المكتبة");
        items.add("تغيير خلفية الصفحة من المكتبة");
        items.add("إعادة تسمية الصفحة");
        items.add(Data.isPageLocked(pid) ? "فك قفل الصفحة" : "قفل الصفحة");
        items.add("دمج صفحة تانية في الصفحة دي");
        items.add("انسخ محتوى الصفحة دي إلى صفحة تانية");
        items.add(hideLabel);
        if (undoLabel != null) {
            items.add(undoLabel);
        }
        items.add("استعادة الصفحة الأصلية");
        items.add(Data.wirdDoneToday(pid) ? "شيل علامة خلصت الورد النهاردة" : "خلصت الورد النهاردة");
        items.add("مشاركة الصفحة كصورة");
        items.add("تصدير الصفحة PDF");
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
                        } else if (choice.equals("شكل البلوك (عريض/حجم/لون/محاذاة)")) {
                            stylePicker(a);
                        } else if (choice.equals("مسح بلوك")) {
                            pickBlockThen(a, "مسح بلوك", 1);
                        } else if (choice.equals("تحريك بلوك لأعلى")) {
                            pickBlockThen(a, "تحريك بلوك لأعلى", 2);
                        } else if (choice.equals("تحريك بلوك لأسفل")) {
                            pickBlockThen(a, "تحريك بلوك لأسفل", 3);
                        } else if (choice.equals("إضافة عنوان")) {
                            Data.addBlock(pid, "عنوان");
                            Toast.makeText(a, "أُضيف عنوان في آخر الصفحة", Toast.LENGTH_SHORT).show();
                            a.recreate();
                        } else if (choice.equals("إضافة دعاء")) {
                            Data.addBlock(pid, "اللهم ");
                            Toast.makeText(a, "أُضيف بلوك دعاء في آخر الصفحة", Toast.LENGTH_SHORT).show();
                            a.recreate();
                        } else if (choice.equals("إضافة فاصل")) {
                            Data.addBlock(pid, "————");
                            Toast.makeText(a, "أُضيف فاصل في آخر الصفحة", Toast.LENGTH_SHORT).show();
                            a.recreate();
                        } else if (choice.equals("تغيير ترويسة الصفحة من المكتبة")) {
                            artPicker(a, pid, "banner");
                        } else if (choice.equals("تغيير خلفية الصفحة من المكتبة")) {
                            artPicker(a, pid, "bg");
                        } else if (choice.equals("قفل الصفحة") || choice.equals("فك قفل الصفحة")) {
                            boolean lock = choice.equals("قفل الصفحة");
                            Data.setPageLocked(pid, lock);
                            Toast.makeText(a, lock ? "اتقفلت الصفحة" : "اتفتحت الصفحة",
                                    Toast.LENGTH_SHORT).show();
                        } else if (choice.equals("إعادة تسمية الصفحة")) {
                            renameDialog(a, pid, a);
                        } else if (choice.equals("دمج صفحة تانية في الصفحة دي")) {
                            pickPage(a, "اختار الصفحة اللي تتدمج", new PagePick() {
                                @Override
                                public void picked(String from) {
                                    mergeDialog(a, from, pid);
                                }
                            });
                        } else if (choice.equals("انسخ محتوى الصفحة دي إلى صفحة تانية")) {
                            pickPage(a, "اختار الصفحة الهدف", new PagePick() {
                                @Override
                                public void picked(String to) {
                                    copyDialog(a, pid, to);
                                }
                            });
                        } else if (choice.startsWith("إخفاء") || choice.startsWith("إظهار")) {
                            Data.setHidden(pid, !Data.isHidden(pid));
                            Toast.makeText(a, Data.isHidden(pid) ? "أُخفيت الصفحة" : "ظهرت الصفحة",
                                    Toast.LENGTH_SHORT).show();
                        } else if (choice.equals("تراجع عن آخر تعديل")) {
                            if (Data.undo()) {
                                a.recreate();
                            }
                        } else if (choice.startsWith("خلصت الورد") || choice.startsWith("شيل علامة")) {
                            boolean done = choice.startsWith("خلصت");
                            Data.setWirdDoneToday(pid, done);
                            Toast.makeText(a, done ? "اتسجلت خلصت الورد النهاردة" : "اتشالت علامة النهاردة",
                                    Toast.LENGTH_SHORT).show();
                        } else if (choice.equals("مشاركة الصفحة كصورة")) {
                            PageImage.share(a, pid);
                        } else if (choice.equals("تصدير الصفحة PDF")) {
                            a.exportPdf();
                            return;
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

    /** Picks a block and applies one of: 1 clear, 2 move up, 3 move down. */
    private static void pickBlockThen(final PageActivity a, final String title, final int what) {
        final String pid = a.fabPageId();
        final int n = Data.blockCount(pid);
        if (n == 0) {
            Toast.makeText(a, "لا توجد بلوكات في هذه الصفحة", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] items = new String[n];
        for (int i = 0; i < n; i++) {
            String head = Data.text(pid, i);
            items[i] = "الجزء " + (i + 1) + ": "
                    + head.substring(0, Math.min(24, head.length())).replace('\n', ' ');
        }
        new ImgBuilder(a)
                .setTitle(title)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, final int which) {
                        if (what == 1) {
                            /* 2.03 (Fathy 84708361): «مسح بلوك» is the second way text used to
                               go without a word. A block that still has text asks first; an empty
                               one goes straight, and the undo point is the same one
                               Data.deleteBlock already leaves. */
                            final String was = Data.text(pid, which);
                            if (was.trim().length() == 0) {
                                Data.deleteBlock(pid, which);
                                Toast.makeText(a, "تم. التراجع متاح.", Toast.LENGTH_SHORT).show();
                                a.recreate();
                                return;
                            }
                            new ImgBuilder(a)
                                    .setTitle("مسح الجزء " + (which + 1) + "؟")
                                    .setMessage("فيه " + was.length()
                                            + " حرف وهيتشال من الصفحة:\n\n"
                                            + was.substring(0, Math.min(140, was.length()))
                                                    .replace('\n', ' '))
                                    .setPositiveButton("امسح", new DialogInterface.OnClickListener() {
                                        @Override
                                        public void onClick(DialogInterface d2, int w2) {
                                            boolean ok = Data.deleteBlock(pid, which);
                                            Toast.makeText(a, ok ? "تم. التراجع متاح." : "مش هينفع",
                                                    Toast.LENGTH_SHORT).show();
                                            if (ok) {
                                                a.recreate();
                                            }
                                        }
                                    })
                                    .setNegativeButton("إلغاء", null)
                                    .setPositiveColor(0xFFB00020)
                                    .show();
                            return;
                        }
                        boolean ok = Data.moveBlock(pid, which, what == 2 ? -1 : 1);
                        Toast.makeText(a, ok ? "تم. التراجع متاح." : "مش هينفع",
                                Toast.LENGTH_SHORT).show();
                        if (ok) {
                            a.recreate();
                        }
                    }
                })
                .show();
    }

    /** 1.489: per-block look, stored as data and published as st|page|index. */
    private static void stylePicker(final PageActivity a) {
        final String pid = a.fabPageId();
        final int n = Data.blockCount(pid);
        if (n == 0) {
            Toast.makeText(a, "لا توجد بلوكات في هذه الصفحة", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] items = new String[n];
        for (int i = 0; i < n; i++) {
            String head = Data.text(pid, i);
            items[i] = "الجزء " + (i + 1) + ": "
                    + head.substring(0, Math.min(24, head.length())).replace('\n', ' ');
        }
        new ImgBuilder(a)
                .setTitle("شكل البلوك")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        styleMenu(a, pid, which);
                    }
                })
                .show();
    }

    private static void styleMenu(final PageActivity a, final String pid, final int idx) {
        JSONObject st = Data.blockStyle(pid, idx);
        int b = st == null ? -1 : (st.has("b") ? st.optInt("b", 0) : -1);
        float sz = st == null ? 0 : (float) st.optDouble("s", 0);
        String col = st == null ? "" : st.optString("c", "");
        int al = Data.align(pid, idx);
        String[] items = {
                "عريض: " + (b == -1 ? "زي الأصل" : (b == 1 ? "مفعّل" : "مقفول")),
                "الحجم: " + (sz <= 0 ? "زي الأصل" : ((int) sz) + " نقطة"),
                "اللون: " + (col.length() == 0 ? "زي الأصل" : col),
                "المحاذاة: " + (al == 1 ? "وسط" : (al == 2 ? "شمال" : "يمين")),
                "مسح شكل البلوك"};
        new ImgBuilder(a)
                .setTitle("الجزء " + (idx + 1))
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        JSONObject cur = Data.blockStyle(pid, idx);
                        JSONObject next;
                        try {
                            next = cur == null ? new JSONObject() : new JSONObject(cur.toString());
                        } catch (Throwable e) {
                            next = new JSONObject();
                        }
                        if (which == 3) {
                            Data.setAlign(pid, idx, (Data.align(pid, idx) + 1) % 3);
                        } else {
                            try {
                                if (which == 0) {
                                    int b = next.has("b") ? next.optInt("b", 0) : -1;
                                    int nb = b == -1 ? 1 : (b == 1 ? 0 : -1);
                                    if (nb == -1) {
                                        next.remove("b");
                                    } else {
                                        next.put("b", nb);
                                    }
                                } else if (which == 1) {
                                    float sz = (float) next.optDouble("s", 0);
                                    if (sz <= 0) {
                                        sz = Data.pageFontSize(pid) > 0 ? Data.pageFontSize(pid) : Data.fontSize();
                                    }
                                    sz = sz + 1;
                                    if (sz > 40) {
                                        sz = 12;
                                    }
                                    next.put("s", sz);
                                } else if (which == 2) {
                                    String[] cols = {"", "#2E5A3C", "#6B4A1E", "#8C2B2B", "#1F3F6B"};
                                    int at = 0;
                                    for (int i = 0; i < cols.length; i++) {
                                        if (cols[i].equals(next.optString("c", ""))) {
                                            at = i;
                                        }
                                    }
                                    at = (at + 1) % cols.length;
                                    if (cols[at].length() == 0) {
                                        next.remove("c");
                                    } else {
                                        next.put("c", cols[at]);
                                    }
                                }
                            } catch (Throwable ignored) {
                            }
                            Data.setBlockStyle(pid, idx, which == 4 ? null : next);
                        }
                        Toast.makeText(a, "تم. التراجع متاح.", Toast.LENGTH_SHORT).show();
                        a.recreate();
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

    /* 2.00 (Fathy 81926932 + 81942485): الألوان والأحجام والعدادات تختار من أزرار وقوايم،
       مش تتكتب بالإيد. الحقل نفسه بيفضل موجود للحالة اللي مش في القايمة. */
    private static final String[] COLOR_NAMES = {"لون التطبيق", "أخضر داكن", "كحلي", "عنابي",
            "بنفسجي داكن", "بني", "رمادي مزرق", "ذهبي"};
    private static final String[] COLOR_VALUES = {"", "#16382C", "#1F3A5F", "#5B2333",
            "#3E2A56", "#4A3728", "#2F4858", "#C9A227"};
    private static final String[] SIZE_NAMES = {"حجم التطبيق", "14", "16", "18", "20", "24", "28", "32"};
    private static final String[] SIZE_VALUES = {"", "14", "16", "18", "20", "24", "28", "32"};
    private static final String[] PCT_NAMES = {"40", "60", "80", "100", "120", "150", "180", "200", "220"};
    private static final String[] PCT_VALUES = {"40", "60", "80", "100", "120", "150", "180", "200", "220"};

    /** صف أزرار أفقي، كل زر بيكتب قيمته في الحقل. */
    private static android.view.View pickRow(final Activity a, String[] labels, final String[] values,
            final EditText target) {
        android.widget.HorizontalScrollView sc = new android.widget.HorizontalScrollView(a);
        android.widget.LinearLayout row = new android.widget.LinearLayout(a);
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        for (int i = 0; i < labels.length; i++) {
            final String v = values[i];
            android.widget.Button b = new android.widget.Button(a);
            b.setText(labels[i]);
            b.setTextSize(12);
            b.setAllCaps(false);
            b.setMinimumWidth(0);
            b.setMinimumHeight(0);
            int px = Ui.dp(a, 6);
            b.setPadding(px, 0, px, 0);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View x) {
                    target.setText(v);
                }
            });
            row.addView(b);
        }
        sc.addView(row);
        return sc;
    }

    /** الحقل ومعه صف أزراره فوقه. */
    private static android.view.View fieldWithPicks(final Activity a, EditText target,
            String[] labels, String[] values) {
        android.widget.LinearLayout box = new android.widget.LinearLayout(a);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.addView(pickRow(a, labels, values, target));
        box.addView(target);
        return box;
    }

    /** أزرار − و+ و«تلقائي» لرقم. */
    private static android.view.View fieldWithStep(final Activity a, final EditText target) {
        android.widget.LinearLayout box = new android.widget.LinearLayout(a);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        android.widget.LinearLayout row = new android.widget.LinearLayout(a);
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        String[] labels = {"\u2212", "+", "تلقائي"};
        for (int i = 0; i < labels.length; i++) {
            final int which = i;
            android.widget.Button b = new android.widget.Button(a);
            b.setText(labels[i]);
            b.setTextSize(14);
            b.setAllCaps(false);
            b.setMinimumWidth(0);
            b.setMinimumHeight(0);
            int px = Ui.dp(a, 10);
            b.setPadding(px, 0, px, 0);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View x) {
                    if (which == 2) {
                        target.setText("");
                        return;
                    }
                    int v = 0;
                    try {
                        v = Integer.parseInt(target.getText().toString().trim());
                    } catch (Exception ignored) {
                    }
                    if (v == 0) {
                        v = 1;
                    }
                    v = which == 0 ? Math.max(0, v - 1) : v + 1;
                    target.setText(String.valueOf(v));
                }
            });
            row.addView(b);
        }
        box.addView(row);
        box.addView(target);
        return box;
    }

    /** Supervisor: the row title's own colour and size; both empty puts the app's look back. */
    private static void labelDialog(final Activity a, final String id, final Runnable refresh) {
        android.widget.LinearLayout box = new android.widget.LinearLayout(a);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        final EditText col = new EditText(a);
        col.setHint("اللون مثل #C9A227، وفاضي = لون التطبيق");
        int c = Data.rowLabelColor(id);
        if (c != 0) {
            col.setText(String.format("#%06X", 0xFFFFFF & c));
        }
        final EditText siz = new EditText(a);
        siz.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        siz.setHint("حجم الاسم بالنقطة (10 إلى 48)، وفاضي = حجم التطبيق");
        int s = Data.rowLabelSize(id);
        if (s > 0) {
            siz.setText(String.valueOf(s));
        }
        box.addView(pickRow(a, COLOR_NAMES, COLOR_VALUES, col));
        box.addView(col);
        box.addView(pickRow(a, SIZE_NAMES, SIZE_VALUES, siz));
        box.addView(siz);
        new ImgBuilder(a)
                .setTitle("لون اسم الصف وحجمه")
                .setView(box)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        int color = 0;
                        String t = col.getText().toString().trim();
                        if (t.length() > 0) {
                            try {
                                color = android.graphics.Color.parseColor(
                                        t.startsWith("#") ? t : "#" + t);
                            } catch (Exception ignored) {
                                color = 0;
                            }
                        }
                        int size = 0;
                        try {
                            size = Integer.parseInt(siz.getText().toString().trim());
                        } catch (Exception ignored) {
                        }
                        Data.setRowLabelColor(id, color);
                        Data.setRowLabelSize(id, size);
                        if (refresh != null) {
                            refresh.run();
                        } else {
                            a.recreate();
                        }
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    /** Supervisor: the row picture's own scale in percent, separate from the row height. */
    private static void imageSizeDialog(final Activity a, final String id, final Runnable refresh) {
        final EditText e = new EditText(a);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        e.setGravity(android.view.Gravity.CENTER);
        int cur = Data.rowImageSize(id);
        e.setText(String.valueOf(cur > 0 ? cur : 100));
        e.setHint("النسبة: 100 زي الأصل، من 40 لـ220");
        int pad = Ui.dp(a, 14);
        e.setPadding(pad, pad, pad, pad);
        new ImgBuilder(a)
                .setTitle("حجم صورة الصف")
                .setView(fieldWithPicks(a, e, PCT_NAMES, PCT_VALUES))
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        int pct = 100;
                        try {
                            pct = Integer.parseInt(e.getText().toString().trim());
                        } catch (Exception ignored) {
                        }
                        Data.setRowImageSize(id, pct);
                        if (refresh != null) {
                            refresh.run();
                        } else {
                            a.recreate();
                        }
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    /** Supervisor: the row shows this number instead of its position; empty puts the position back. */
    private static void numberDialog(final Activity a, final String id, final Runnable refresh) {
        final EditText e = new EditText(a);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        e.setGravity(android.view.Gravity.CENTER);
        int cur = Data.rowNumber(id);
        if (cur > 0) {
            e.setText(String.valueOf(cur));
        }
        e.setHint("الرقم اللي يظهر على الصف");
        int pad = Ui.dp(a, 14);
        e.setPadding(pad, pad, pad, pad);
        new ImgBuilder(a)
                .setTitle("تعديل العدد")
                .setView(fieldWithStep(a, e))
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        int n = 0;
                        try {
                            String t = e.getText().toString().trim();
                            n = t.length() == 0 ? 0 : Integer.parseInt(t);
                        } catch (Exception ignored) {
                        }
                        Data.setRowNumber(id, n);
                        if (refresh != null) {
                            refresh.run();
                        } else {
                            a.recreate();
                        }
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    // ---------------------------------------------------------------- row picture

    static final int REQ_ROW_IMAGE = 41;
    private static String pendingRowImage;

    /** Opens the phone's picture picker for one row; the result comes back through rowImageResult. */
    private static void startRowImagePick(Activity a, String rowId) {
        pendingRowImage = rowId;
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            a.startActivityForResult(i, REQ_ROW_IMAGE);
        } catch (Throwable e) {
            pendingRowImage = null;
            Toast.makeText(a, "مفيش تطبيق صور", Toast.LENGTH_SHORT).show();
        }
    }

    static final int REQ_ROW_BACK = 42;
    private static String pendingRowBack;

    /** 1.490: opens the phone's picture picker for one row's background (rb|<rowId>). */
    private static void startRowBackPick(Activity a, String rowId) {
        pendingRowBack = rowId;
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            a.startActivityForResult(i, REQ_ROW_BACK);
        } catch (Throwable e) {
            pendingRowBack = null;
            Toast.makeText(a, "مفيش تطبيق صور", Toast.LENGTH_SHORT).show();
        }
    }

    /** Called from onActivityResult by the screens that show rows. */
    public static void rowImageResult(Activity a, int req, int res, Intent data) {
        if (req != REQ_ROW_IMAGE && req != REQ_ROW_BACK) {
            return;
        }
        final boolean back = req == REQ_ROW_BACK;
        String rid = back ? pendingRowBack : pendingRowImage;
        if (back) {
            pendingRowBack = null;
        } else {
            pendingRowImage = null;
        }
        if (rid == null || res != Activity.RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        android.net.Uri uri = data.getData();
        String ext = "png";
        String mime = a.getContentResolver().getType(uri);
        if (mime != null && mime.indexOf('/') > 0 && mime.indexOf('/') < mime.length() - 1) {
            String e = mime.substring(mime.indexOf('/') + 1).toLowerCase(java.util.Locale.US);
            if (e.equals("jpeg") || e.equals("jpg") || e.equals("png") || e.equals("webp")) {
                ext = e;
            }
        }
        String rel = Data.saveRowImage(rid, uri, ext, back ? "back" : "row");
        if (rel == null) {
            Toast.makeText(a, "مقدرتش أقرا الصورة", Toast.LENGTH_SHORT).show();
            return;
        }
        if (back) {
            Data.setRowBack(rid, rel);
            Toast.makeText(a, "اتغيرت خلفية الزرار. التراجع متاح.", Toast.LENGTH_SHORT).show();
        } else {
            Data.setRowImage(rid, rel);
            Toast.makeText(a, "اتغيرت صورة الصف. التراجع متاح.", Toast.LENGTH_SHORT).show();
        }
        a.recreate();
    }

    // ---------------------------------------------------------------- entries

    /** 2.00 (Fathy 81926932 + 81942485): نقل الصف أو القسم تحت أب تاني من قايمة الأقسام. */
    private static void moveToSection(final Activity a, final String parentId, final String id,
            final Runnable refresh) {
        final java.util.List<String> ids = new java.util.ArrayList<String>();
        final java.util.List<String> names = new java.util.ArrayList<String>();
        ids.add(null);
        names.add("الجذر (أول الدرج)");
        collectSections(Data.menu(), 0, id, ids, names);
        final String[] arr = names.toArray(new String[0]);
        new ImgBuilder(a)
                .setTitle("نقل إلى")
                .setItems(arr, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        String target = ids.get(which);
                        boolean same = (target == null && parentId == null)
                                || (target != null && target.equals(parentId));
                        if (same) {
                            Toast.makeText(a, "الصف في المكان ده أصلًا", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        boolean ok = Data.moveEntryAcross(parentId, target, id);
                        Toast.makeText(a, ok ? "اتنقل. التراجع متاح." : "مقدرتش أنقل الصف",
                                Toast.LENGTH_SHORT).show();
                        if (ok) {
                            if (refresh != null) {
                                refresh.run();
                            } else {
                                a.recreate();
                            }
                        }
                    }
                })
                .show();
    }

    /** كل الأقسام اللي ينفع النقل تحتها، ما عدا الصف نفسه وكل اللي جواه. */
    private static void collectSections(JSONArray arr, int depth, String skip,
            java.util.List<String> ids, java.util.List<String> names) {
        if (arr == null) {
            return;
        }
        java.util.List<String> inside = Data.subtreeIds(skip);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String cid = o.optString("id", "");
            JSONArray kids = o.optJSONArray("children");
            if (cid.length() == 0 || cid.equals(skip) || inside.contains(cid)) {
                continue;
            }
            if (kids != null && kids.length() > 0) {
                StringBuilder nm = new StringBuilder();
                for (int k = 0; k < depth; k++) {
                    nm.append("— ");
                }
                nm.append(Data.entryTitle(o, 0));
                ids.add(cid);
                names.add(nm.toString());
                collectSections(kids, depth + 1, skip, ids, names);
            }
        }
    }

    /**
     * 2.00 (Fathy 81926932 + 81942485): «الرجوع بعد حذف صفحة» — the way back comes with the
     * delete itself, not only from «رجوع لنقطة». Returns false when there is no undo point
     * (الحذف النهائي on, or nothing stored) and the caller refreshes as usual.
     */
    public static boolean offerUndoAfterDelete(final Activity a, final String what,
            final Runnable refresh) {
        if (Data.finalDelete() || !Data.canUndo()) {
            return false;
        }
        new ImgBuilder(a)
                .setTitle("اتحذف: " + what)
                .setMessage("تحب ترجّعه؟ «رجوع» بيرجّع الصفحة ونصها وصفها زي ما كانوا.")
                .setPositiveButton("رجوع", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        boolean ok = Data.undo();
                        Toast.makeText(a, ok ? "رجع زي ما كان" : "مش قادر أرجّع",
                                Toast.LENGTH_SHORT).show();
                        if (refresh != null) {
                            refresh.run();
                        } else {
                            a.recreate();
                        }
                    }
                })
                .setNegativeButton("خلاص", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (refresh != null) {
                            refresh.run();
                        } else {
                            a.recreate();
                        }
                    }
                })
                .show();
        return true;
    }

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
        items.add("نقل إلى قسم آخر");
        items.add(Data.isPinned(id) ? "إلغاء التثبيت" : "تثبيت في الأعلى");
        items.add("نسخ الصف");
        items.add("صف جديد تحته");
        if (Data.canUndo()) {
            items.add("تراجع عن آخر تعديل");
        }
        items.add("تعديل العدد");
        items.add("حجم صورة الصف");
        items.add("لون اسم الصف وحجمه");
        if (Data.rowImage(id) != null) {
            items.add("استعادة صورة الصف");
        } else {
            items.add("غيّر صورة الصف");
        }
        items.add(Data.rowBack(id) != null ? "استعادة خلفية الزرار" : "تغيير خلفية الزرار");
        items.add("حذف الصف والصفحة");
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
                        } else if (choice.equals("نقل إلى قسم آخر")) {
                            moveToSection(a, parentId, id, refresh);
                            return;
                        } else if (choice.equals("تثبيت في الأعلى") || choice.equals("إلغاء التثبيت")) {
                            Data.setPinned(id, choice.equals("تثبيت في الأعلى"));
                        } else if (choice.equals("تراجع عن آخر تعديل")) {
                            Data.undo();
                        } else if (choice.equals("نسخ الصف")) {
                            String nid = Data.copyRowEntry(parentId, id);
                            Toast.makeText(a, nid != null ? "اتنسخ الصف تحت الأصل"
                                    : "مقدرتش أنسخ الصف", Toast.LENGTH_SHORT).show();
                        } else if (choice.equals("صف جديد تحته")) {
                            String nid = Data.addRowBelow(parentId, id);
                            Toast.makeText(a, nid != null ? "اتضاف صف جديد تحت الصف"
                                    : "مقدرتش أضيف الصف", Toast.LENGTH_SHORT).show();
                        } else if (choice.equals("لون اسم الصف وحجمه")) {
                            labelDialog(a, id, refresh);
                            return;
                        } else if (choice.equals("حجم صورة الصف")) {
                            imageSizeDialog(a, id, refresh);
                            return;
                        } else if (choice.equals("تعديل العدد")) {
                            numberDialog(a, id, refresh);
                            return;
                        } else if (choice.equals("غيّر صورة الصف")) {
                            startRowImagePick(a, id);
                        } else if (choice.equals("استعادة صورة الصف")) {
                            Data.setRowImage(id, null);
                            Toast.makeText(a, "رجعت صورة الصف الأصلية. التراجع متاح.",
                                    Toast.LENGTH_SHORT).show();
                            if (refresh != null) {
                                refresh.run();
                            }
                        } else if (choice.equals("تغيير خلفية الزرار")) {
                            startRowBackPick(a, id);
                        } else if (choice.equals("استعادة خلفية الزرار")) {
                            Data.setRowBack(id, null);
                            Toast.makeText(a, "رجعت خلفية الزرار الأصلية. التراجع متاح.",
                                    Toast.LENGTH_SHORT).show();
                        } else if (choice.equals("حذف الصف والصفحة")) {
                            deleteRowDialog(a, item, refresh);
                            return;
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

    /** Supervisor: delete a drawer row and the page it opens, naming any other row that uses that page. */
    public static void deleteRowDialog(final Activity a, final JSONObject item, final Runnable refresh) {
        final String rowId = item.optString("id", "");
        final String pid = item.optString("page", "");
        final String title = Data.entryTitle(item, 0);
        final java.util.List<String> mine = Data.subtreeIds(rowId);
        /* 1.490 (review): a section carries its children with it, so every page in the subtree is
           checked, not only the row's own page - otherwise a child page another row still opens
           would be deleted from under that row. */
        java.util.List<String> blocked = new java.util.ArrayList<>();
        for (String sid : mine) {
            String sp = Data.rowPage(sid);
            if (sp.length() == 0) {
                continue;
            }
            java.util.List<String> refs = Data.referrersToPage(sp, mine);
            if (refs.size() > 0) {
                String label = Data.entryTitle(Data.menuNode(sid), 0);
                blocked.add("صفحة «" + Data.pageLabel(sp) + "» (صف «" + label + "») مفتوحة من: "
                        + join(refs));
            }
        }
        if (blocked.size() > 0) {
            StringBuilder bm = new StringBuilder();
            for (String one : blocked) {
                if (bm.length() > 0) {
                    bm.append('\n');
                }
                bm.append("• ").append(one);
            }
            bm.append("\nاحذف الصف التاني الأول، وبعدين ارجع للصف ده.");
            new ImgBuilder(a)
                    .setTitle("مش هينفع الحذف")
                    .setMessage(bm.toString())
                    .setPositiveButton("تم", null)
                    .show();
            return;
        }
        String msg;
        if (pid.length() == 0) {
            msg = "«" + title + "» قسم فيه " + Math.max(0, mine.size() - 1)
                    + " صف تحته. هيختفي هو وكل اللي تحته، وصفحاتهم تتشال من القوائم.";
        } else {
            msg = "«" + title + "» بيفتح صفحة فيها " + Data.pageCharCount(pid)
                    + " حرف. الصف والصفحة هيتشالوا من التطبيق.";
        }
        msg += " تقدر ترجع بالتراجع.";
        new ImgBuilder(a)
                .setTitle("حذف الصف والصفحة")
                .setMessage(msg)
                .setPositiveButton("حذف", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (!Data.deleteEntryAndPage(rowId)) {
                            Toast.makeText(a, "مش هينفع الحذف: صفحة من الصف ده مفتوحة من صف تاني.",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (!offerUndoAfterDelete(a, title, refresh)) {
                            Toast.makeText(a, "تم الحذف.", Toast.LENGTH_LONG).show();
                            if (refresh != null) {
                                refresh.run();
                            } else {
                                a.recreate();
                            }
                        }
                    }
                })
                .setNegativeButton("إلغاء", null)
                .setPositiveColor(0xFFB00020)
                .show();
    }

    private static String join(java.util.List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) {
            if (sb.length() > 0) {
                sb.append("، ");
            }
            sb.append(s);
        }
        return sb.toString();
    }

    /** Called with the page the supervisor picked from the full page list. */
    private interface PagePick {
        void picked(String pageId);
    }

    /** Lists every page by its reader title and hands back the chosen id. */
    private static void pickPage(final Activity a, final String title, final PagePick cb) {
        final org.json.JSONArray ids = Data.pageIds();
        if (ids.length() == 0) {
            Toast.makeText(a, "لا توجد صفحات", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[ids.length()];
        for (int i = 0; i < ids.length(); i++) {
            labels[i] = Data.pageLabel(ids.optString(i));
        }
        new ImgBuilder(a)
                .setTitle(title)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        cb.picked(ids.optString(which));
                    }
                })
                .show();
    }

    /** Supervisor: fold one page into another, its rows repointed, the emptied page dropped. */
    private static void mergeDialog(final Activity a, final String from, final String to) {
        if (from.equals(to)) {
            Toast.makeText(a, "دي نفس الصفحة", Toast.LENGTH_SHORT).show();
            return;
        }
        new ImgBuilder(a)
                .setTitle("دمج صفحتين")
                .setMessage("نص «" + Data.pageLabel(from) + "» (" + Data.blockCount(from)
                        + " جزء) هيتضاف في آخر «" + Data.pageLabel(to)
                        + "»، وصفوف الصفحة المختارة هتشاور على الصفحة دي، والصفحة المختارة تتشال من القوايم. التراجع متاح.")
                .setPositiveButton("دمج", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        boolean ok = Data.mergePages(from, to);
                        Toast.makeText(a, ok ? "تم الدمج. التراجع متاح." : "مش هينفع",
                                Toast.LENGTH_LONG).show();
                        a.recreate();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    /** Supervisor: copy one page's text onto another (replace or append), one undo step. */
    private static void copyDialog(final Activity a, final String from, final String to) {
        if (from.equals(to)) {
            Toast.makeText(a, "دي نفس الصفحة", Toast.LENGTH_SHORT).show();
            return;
        }
        final DialogInterface.OnClickListener doCopy = new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int which) {
                boolean append = which == DialogInterface.BUTTON_NEUTRAL;
                boolean ok = Data.copyPageInto(from, to, append, true);
                Toast.makeText(a, ok ? "تم النسخ. التراجع متاح." : "مش هينفع",
                        Toast.LENGTH_LONG).show();
                a.recreate();
            }
        };
        new ImgBuilder(a)
                .setTitle("نسخ صفحة")
                .setMessage("«" + Data.pageLabel(from) + "» فيها " + Data.blockCount(from)
                        + " جزء، و«" + Data.pageLabel(to) + "» فيها " + Data.blockCount(to)
                        + " جزء. «استبدال» بيشيل نص الهدف، و«إضافة» بتحط المنسوخ في آخره. الترويسة والخلفية وحجم الخط بيتنسخوا معاها. التراجع متاح."
                        + (Data.pageEdited(to) ? "\n\nخد بالك: الصفحة الهدف فيها تعديلات يدوية، والاستبدال هيشيلها." : ""))
                .setPositiveButton("استبدال", doCopy)
                .setNeutralButton("إضافة في آخر الهدف", doCopy)
                .setNegativeButton("إلغاء", null)
                .show();
    }

    /** Supervisor: resize / recolor one drawer box, saved per box (Fathy 49528709-era edit via parent). */
    public static void rowLookDialog(final Activity a, final String key, final String title,
            final Runnable refresh) {
        final String[] items = {"تكبير المربع", "تصغير المربع", "تغيير اللون", "إعادة الافتراضي",
                "حذف الصف والصفحة"};
        new ImgBuilder(a)
                .setTitle(title)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == items.length - 1) {
                            deleteRowWithPage(a, key, title, refresh);
                            return;
                        }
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
                .setItemColors(new int[]{0, 0, 0, 0, 0xFFE06C6C})
                .show();
    }

    /**
     * Supervisor: the same delete the admin tools offer, reached from the drawer row's own
     * menu. A row that lives in the menu loses itself and its page (Data.deleteEntryAndPage,
     * which refuses when another row still opens that page and which leaves an undo point
     * unless «الحذف النهائي» is on). A built-in row has no page of its own to delete, so it
     * leaves the drawer instead and says so.
     */
    public static void deleteRowWithPage(final Activity a, final String key, final String title,
            final Runnable refresh) {
        /* 2.03 (Fathy 84694885): a row comes in by its look key - "n<kind>" for a built-in row
           and "e<id>" for a row that lives in the menu - while the tree knows only the bare id.
           Looking up "e<id>" found nothing, so every delete of a menu row from here was refused
           as "not known" and the row stayed. Strip the prefix first. */
        final boolean builtIn = key.startsWith("n");
        final String rowId = builtIn ? key.substring(1)
                : (key.startsWith("e") ? key.substring(1) : key);
        if (!builtIn && Data.menuNode(rowId) == null) {
            Toast.makeText(a, "مش قادر: الصف ده مش معروف", Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder m = new StringBuilder();
        if (builtIn) {
            m.append("«").append(title).append("» صف أصلي في التطبيق: بيتشال من الدرج ومالوش طريق تاني، ")
                    .append("ونص صفحته مش بيتمسح.");
        } else {
            m.append("«").append(title).append("» وصفحته بيتشالوا.");
        }
        m.append("\n\n").append(Data.finalDelete()
                ? "الحذف نهائي: مفيش نقطة تراجع ترجّعهم."
                : "تقدر ترجّعهم من «رجوع لنقطة».");
        new ImgBuilder(a)
                .setTitle("حذف: " + title)
                .setMessage(m.toString())
                .setPositiveButton("احذف", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        boolean ok;
                        if (builtIn) {
                            if (!Data.finalDelete()) {
                                Data.saveUndo();
                            }
                            Data.setNativeHidden(Integer.parseInt(rowId), true);
                            ok = true;
                        } else {
                            ok = Data.deleteEntryAndPage(rowId);
                        }
                        if (!ok) {
                            Toast.makeText(a, "مش قادر: الصفحة مستخدمة في صف تاني",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        Toast.makeText(a, "اتحذف الصف وصفحته", Toast.LENGTH_SHORT).show();
                        if (!offerUndoAfterDelete(a, title, refresh)) {
                            if (refresh != null) {
                                refresh.run();
                            } else {
                                a.recreate();
                            }
                        }
                    }
                })
                .setPositiveColor(0xFF8B2E2E)
                .setNegativeButton("إلغاء", null)
                .show();
    }

    public static void rowColorDialog(final Activity a, final String key, final String title,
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

    // ---------------------------------------------------------------- right drawer rows

    /** A right-drawer row moved by one visible place: true when it actually moved. */
    public interface RowMover {
        boolean move(int delta);
    }

    /**
     * 2.03 (Fathy 84694885 + 84708361): one menu for a row in the right drawer, reached with the
     * same single long-press the left drawer already answers to. Only what makes sense on one
     * row is here - move it, hide it, restyle it, delete it - because a row has no page of its
     * own to merge or copy into. A built-in row (key "n" + the row kind) has no page: its delete
     * takes the row out of the drawer, leaves its screen alone and carries the same undo point
     * as every other delete. The mushaf card is pinned first, so it gets no move items.
     */
    public static void drawerRowMenu(final Activity a, final String key, final String title,
            final JSONObject item, final Runnable refresh, final RowMover mover) {
        final boolean builtIn = item == null;
        final boolean pinned = "n7".equals(key);
        java.util.List<String> items = new java.util.ArrayList<String>();
        if (!pinned) {
            items.add("تحريك لأعلى");
            items.add("تحريك لأسفل");
        }
        if (!builtIn) {
            items.add(Data.isHidden(item.optString("id")) ? "إظهار في القائمة" : "إخفاء من القائمة");
        }
        items.add("تغيير لون الخلفية");
        items.add("حجم المربع");
        if (builtIn) {
            items.add("حذف من القائمة");
        } else {
            items.add("إدارة العنصر (كل الخيارات)");
            items.add("حذف الصف والصفحة");
        }
        final String[] arr = items.toArray(new String[0]);
        int[] colors = new int[arr.length];
        colors[arr.length - 1] = 0xFFE06C6C;
        new ImgBuilder(a)
                .setTitle(title)
                .setItems(arr, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        String choice = arr[which];
                        if (choice.equals("تحريك لأعلى") || choice.equals("تحريك لأسفل")) {
                            boolean moved = mover != null
                                    && mover.move(choice.equals("تحريك لأعلى") ? -1 : 1);
                            if (!moved) {
                                Toast.makeText(a, "الصف مش هينفع يتحرك أكتر من كده",
                                        Toast.LENGTH_SHORT).show();
                            }
                            if (refresh != null) {
                                refresh.run();
                            }
                        } else if (choice.startsWith("إخفاء") || choice.startsWith("إظهار")) {
                            boolean hide = choice.startsWith("إخفاء");
                            Data.setHidden(item.optString("id"), hide);
                            Toast.makeText(a, hide ? "الصف اتخفى من القوائم" : "الصف رجع للقوائم",
                                    Toast.LENGTH_SHORT).show();
                            if (refresh != null) {
                                refresh.run();
                            }
                        } else if (choice.equals("تغيير لون الخلفية")) {
                            rowColorDialog(a, key, title, refresh);
                        } else if (choice.equals("حجم المربع")) {
                            rowLookDialog(a, key, title, refresh);
                        } else if (choice.equals("إدارة العنصر (كل الخيارات)")) {
                            entryMenu(a, null, item, refresh);
                        } else if (choice.equals("حذف الصف والصفحة")) {
                            deleteRowDialog(a, item, refresh);
                        } else if (choice.equals("حذف من القائمة")) {
                            deleteRowWithPage(a, key, title, refresh);
                        }
                    }
                })
                .setItemColors(colors)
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
