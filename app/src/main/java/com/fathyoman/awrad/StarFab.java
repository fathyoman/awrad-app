package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * The global star button on every screen. Semi-transparent quick tools for
 * everyone (global search; copy and slow-scroll on reader pages); fully
 * opaque with the whole admin toolset while an admin session is active.
 */
public final class StarFab {

    private StarFab() {
    }

    public static final int REQ_IMAGE = 77;
    /** رفع ترويسة/خلفية من الهاتف داخل منتقي الفن نفسه (فتحي). */
    public static final int REQ_BANNER = 78;
    public static final int REQ_BG = 79;

    private static void clearFab(View v, int depth) {
        if (depth > 6 || !(v instanceof android.view.ViewGroup)) return;
        if (v instanceof android.widget.ScrollView || v instanceof android.widget.ListView) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            g.setClipToPadding(false);
            g.setPadding(g.getPaddingLeft(), g.getPaddingTop(), g.getPaddingRight(),
                    g.getPaddingBottom() + Ui.dp(v.getContext(), 150));
            return;
        }
        android.view.ViewGroup g = (android.view.ViewGroup) v;
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if ("starfab".equals(c.getTag())) continue;
            clearFab(c, depth + 1);
        }
    }

    /** Numeric PIN gate (Fathy 42876171); same admin session as before. */
    static void askAdminPassword(final Activity a) {
        Pin.gate(a, new Runnable() {
            public void run() {
                Data.startAdminSession();
                Toast.makeText(a, "تم تفعيل وضع المشرف لمدة " + Data.adminSessionMinutes() + " دقيقة",
                        Toast.LENGTH_SHORT).show();
                a.recreate();
            }
        });
    }

    public static void attach(final Activity a, FrameLayout root) {
        final boolean admin = Data.adminSessionActive();
        try {
            final FrameLayout rt = root;
            rt.post(new Runnable() { public void run() { clearFab(rt, 0); } });
        } catch (Throwable ignored) { }

        final LinearLayout wrap = new LinearLayout(a);
        wrap.setTag("starfab");
        wrap.setOrientation(LinearLayout.VERTICAL);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        // bottom-left, the single round button of the whole app (Fathy, batch D): clear of the dock
        lp.gravity = Gravity.LEFT | Gravity.BOTTOM;
        lp.setMargins(Ui.dp(a, 14), 0, 0, Ui.dp(a, 76));
        wrap.setContentDescription(admin ? "A" : "N");
        wrap.setLayoutParams(lp);

        // The panel scrolls: in admin mode the toolset is long, and every
        // button must stay reachable (Fathy, 28949567). The star below stays
        // fixed and collapses the panel.
        final android.widget.ScrollView scroller = new android.widget.ScrollView(a);
        scroller.setVisibility(View.GONE);
        final LinearLayout column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        scroller.addView(column);

        // ---------------- batch E: the round menu is exactly three pills (Fathy)
        final LinearLayout legacy = new LinearLayout(a);
        // Fathy 42851834: stopwatch / slow scroll / quick search leave admin mode
        // (they stay in the normal panel).
        if (!admin)
        column.addView(pill(a, R.drawable.ic_history, "ساعة إيقاف", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (ToolsActivity.webAvailable(a)) {
                    ToolsActivity.runWeb("(function(){var e=document.getElementById('aw54Timer');if(e)e.click();})()");
                } else {
                    stopwatch(a);
                }
            }
        }, null));
        if (!admin)
        column.addView(pill(a, R.drawable.ic_scroll_down, "تمرير بطيء", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (ToolsActivity.webAvailable(a)) {
                    ToolsActivity.runWeb("(function(){var e=document.getElementById('aw54Scroll');if(e)e.click();})()");
                } else {
                    AutoScroll.toggle(a);
                }
            }
        }, new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                AutoScroll.cycle(a);
                return true;
            }
        }));
        if (!admin)
        column.addView(pill(a, R.drawable.ic_search, "بحث سريع", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (ToolsActivity.webAvailable(a)) {
                    ToolsActivity.runWeb("(function(){var e=document.getElementById('awCmdBtn');if(e)e.click();})()");
                } else {
                    globalSearch(a);
                }
            }
        }, null));
        View settingsPill = pill(a, R.drawable.ic_gear, "الإعدادات", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                a.startActivity(new Intent(a, SettingsActivity.class));
            }
        }, null);
        // Fathy 42851834: in admin mode the buttons carry a reorder handle.
        if (admin) ordWrap(a, column, "الإعدادات", settingsPill);
        else column.addView(settingsPill);
        if (!admin) {
            column.addView(pill(a, R.drawable.ic_lock, "وضع المشرف", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    askAdminPassword(a);
                }
            }, null));
            // Fathy 46609810: same as «تحديث التطبيق» in settings (check now, download and install)
            column.addView(pill(a, R.drawable.ic_update, "تحديث التطبيق", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    // 1.388: ضغطة واحدة تفحص وتنزّل من مكانها (محتوى صغير أو APK كامل)
                    UpdateFlow.tap(a);
                }
            }, null));
        }
        // 1.413: seventh pill, after the six beads (the overflow goes to the side panel)
        column.addView(pill(a, R.drawable.ic_info, "تشخيص الصفحة", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Diag.show(a);
            }
        }, null));
        // ---------------- reader tools (always, admin or not)
        legacy.addView(header(a, "أدوات القراءة"));
        legacy.addView(pill(a, R.drawable.ic_search, "بحث شامل", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                globalSearch(a);
            }
        }, null));

        // Font size, reachable on every screen in normal AND admin mode
        // (Fathy, 29103145): same size scale as the reader strip, persisted.
        legacy.addView(pill(a, R.drawable.ic_font, "حجم الخط", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final int[] sizes = {17, 19, 21, 23, 25, 27, 30, 33, 36, 38};
                android.widget.PopupMenu menu = new android.widget.PopupMenu(a, v);
                for (int sz : sizes) {
                    menu.getMenu().add(0, sz, 0, String.valueOf(sz));
                }
                menu.setOnMenuItemClickListener(new android.widget.PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(android.view.MenuItem item) {
                        Data.setFontSize(item.getItemId());
                        a.recreate();
                        return true;
                    }
                });
                menu.show();
            }
        }, null));

        // ---------------- the tools page's own actions (the old round button inside the page)
        final LinearLayout webSec = new LinearLayout(a);
        webSec.setOrientation(LinearLayout.VERTICAL);
        webSec.setVisibility(View.GONE);
        webSec.addView(header(a, "أدوات الصفحة"));
        webSec.addView(webPill(a, R.drawable.ic_history, "ساعة إيقاف", "aw54Timer"));
        webSec.addView(webPill(a, R.drawable.ic_scroll_down, "تمرير بطيء", "aw54Scroll"));
        webSec.addView(webPill(a, R.drawable.ic_plus, "إضافة ذكر", "awFabAddBtn"));
        webSec.addView(webPill(a, R.drawable.ic_restore, "تصفير العدادات", "awFabResetBtn"));
        webSec.addView(webPill(a, R.drawable.ic_copy, "نسخ محتوى الصفحة", "awFabCopyPage"));
        webSec.addView(webPill(a, R.drawable.ic_copy, "نسخ محتوى التطبيق كله", "awFabCopyApp"));
        webSec.addView(webPill(a, R.drawable.ic_search, "بحث في الأدوات", "awSearchFabBtn"));
        webSec.addView(webPill(a, R.drawable.ic_search, "بحث سريع", "awCmdBtn"));
        webSec.addView(webPill(a, R.drawable.ic_save, "نسخ احتياطي", "awBackupBtn"));
        webSec.addView(webPill(a, R.drawable.ic_compare, "القبلة والبوصلة", "awQiblaFabBtn"));
        legacy.addView(webSec);

        if (a instanceof MenuActivity) {
            legacy.addView(pill(a, R.drawable.ic_edit, "حفظ التعديل", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ToolsActivity.saveEdits(a);
                }
            }, null));
        }

        if (a instanceof PageActivity) {
            final PageActivity pa = (PageActivity) a;
            if (pa.fabTextCount() > 0) {
                legacy.addView(pill(a, R.drawable.ic_scroll_down, "تمرير بطيء", false, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pa.toggleAutoScroll();
                    }
                }, new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        pa.cycleAutoSpeed();
                        return true;
                    }
                }));
                legacy.addView(pill(a, R.drawable.ic_display, "وضع القراءة", false, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pa.toggleReadingMode();
                    }
                }, null));
            }
            // Favorites stays out of developer mode for now (Fathy, 28953599).
            if (!admin) {
                legacy.addView(pill(a, R.drawable.ic_star, "المفضلة", false, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pa.toggleFavorite();
                    }
                }, null));
            }
            legacy.addView(pill(a, R.drawable.ic_bookmark, "علامة مرجعية", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean on = Extras2.toggleBookmark(pa.getPageId());
                    Toast.makeText(a, on ? "أضيفت إلى العلامات المرجعية"
                            : "أزيلت من العلامات المرجعية", Toast.LENGTH_SHORT).show();
                }
            }, null));
            legacy.addView(pill(a, R.drawable.ic_edit, "ملاحظة على الصفحة", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pa.editNote();
                }
            }, null));
            legacy.addView(pill(a, R.drawable.ic_audio, "تذكير يومي", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pa.reminderDialog();
                }
            }, null));
            // Share/publish stays out of developer mode (Fathy, 28950578):
            // it shows only in the normal reader toolbar.
            if (!admin && pa.fabTextCount() > 0) {
                legacy.addView(pill(a, R.drawable.ic_forward, "مشاركة الصفحة", false, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pa.sharePage();
                    }
                }, null));
                legacy.addView(pill(a, R.drawable.ic_forward, "مشاركة فقرة", false, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pa.shareParagraphDialog();
                    }
                }, null));
            }
        }

        if (admin) {
            column.addView(header(a, "أدوات المشرف"));
            ordWrap(a, column, "إنهاء الجلسة", pill(a, R.drawable.ic_close, "إنهاء الجلسة", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Data.endAdminSession();
                    Toast.makeText(a, "انتهت جلسة المشرف", Toast.LENGTH_SHORT).show();
                    a.recreate();
                }
            }, null));

            // Fathy 42595362/42596502: المدقق الإملائي يعمل على نص الصفحة الحالية (مشرف فقط)
            ordWrap(a, column, "المدقق الإملائي", pill(a, R.drawable.ic_edit, "المدقق الإملائي", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    SpellScan.run(a);
                }
            }, null));
            final LinearLayout more = new LinearLayout(a);
            more.setOrientation(LinearLayout.VERTICAL);
            more.setVisibility(View.GONE);
            if (a instanceof PageActivity) {
                final PageActivity pa = (PageActivity) a;
                ordWrap(a, column, "إزالة صفحة", pill(a, R.drawable.ic_trash, "إزالة صفحة", true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmDeletePage(a, pa.fabPageId());
                    }
                }, null));
            }
            ordWrap(a, column, "إضافة صفحة جديدة", pill(a, R.drawable.ic_add_page, "إضافة صفحة جديدة", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    addPageDialog(a);
                }
            }, null));
            if (a instanceof PageActivity) {
                final PageActivity pa = (PageActivity) a;
                ordWrap(a, column, "إضافة مربع جديد", pill(a, R.drawable.ic_plus, "إضافة مربع جديد", true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pa.startInlineEdit(pa.fabTextCount());
                    }
                }, null));
                ordWrap(a, column, "تكبير الشريط", pill(a, R.drawable.ic_text, "تكبير الشريط", true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pa.stepBanner(12);
                    }
                }, null));
                ordWrap(a, column, "تصغير الشريط", pill(a, R.drawable.ic_text, "تصغير الشريط", true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pa.stepBanner(-12);
                    }
                }, null));
                ordWrap(a, column, "تكبير شريط الخط", pill(a, R.drawable.ic_text, "تكبير شريط الخط", true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pa.stepStrip(6);
                    }
                }, null));
                ordWrap(a, column, "تصغير شريط الخط", pill(a, R.drawable.ic_text, "تصغير شريط الخط", true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pa.stepStrip(-6);
                    }
                }, null));
                ordWrap(a, column, "تعديل النص", pill(a, R.drawable.ic_edit, "تعديل النص", true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pa.startInlineEdit(0);
                    }
                }, null));
            }
            ordWrap(a, column, "حفظ التعديلات في النسخة بالكامل", pill(a, R.drawable.ic_save, "حفظ التعديلات في النسخة بالكامل", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (a instanceof PageActivity && ((PageActivity) a).isEditingInline()) {
                        ((PageActivity) a).saveInlineEdit();
                    }
                    if (a instanceof MenuActivity) {
                        ToolsActivity.saveEdits(a);
                    }
                    a.startActivity(new Intent(a, PublishActivity.class));
                }
            }, null));
            column.addView(pill(a, R.drawable.ic_gear, "المزيد من أدوات المشرف", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    more.setVisibility(more.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                }
            }, null));
            column.addView(more);

            if (a instanceof PageActivity) {
                final PageActivity pa = (PageActivity) a;
                moreAdd(more, pill(a, R.drawable.ic_edit, "تعديل النص", true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        // in-page editing: the text stays in front of him
                        pa.startInlineEdit(0);
                    }
                }, null));
                moreAdd(more, pill(a, R.drawable.ic_plus, "إضافة مربع جديد", true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pa.startInlineEdit(pa.fabTextCount());
                    }
                }, null));
                moreAdd(more, pill(a, R.drawable.ic_image, "إضافة صورة", true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        i.setType("image/*");
                        a.startActivityForResult(i, REQ_IMAGE);
                    }
                }, null));
                moreAdd(more, pill(a, R.drawable.ic_palette, "تغيير البانر", true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AdminFab.bannerPicker(a, pa.fabPageId());
                    }
                }, null));
                moreAdd(more, pill(a, R.drawable.ic_display, "تغيير خلفية الصفحة", true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AdminFab.backgroundPicker(a, pa.fabPageId());
                    }
                }, null));
                moreAdd(more, pill(a, R.drawable.ic_text, "حجم خط هذه الصفحة", true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AdminFab.pageFontSizePicker(pa, pa.fabPageId());
                    }
                }, null));
                moreAdd(more, pill(a, R.drawable.ic_trash, "حذف الصفحة", true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmDeletePage(a, pa.fabPageId());
                    }
                }, null));
            }
            if (a instanceof MenuActivity || a instanceof SectionActivity) {
                moreAdd(more, pill(a, R.drawable.ic_add_page, "إضافة قسم جديد", true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        addSectionDialog(a);
                    }
                }, null));
            }
            moreAdd(more, pill(a, R.drawable.ic_add_page, "إضافة صفحة جديدة", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    addPageDialog(a);
                }
            }, null));
            if (a instanceof MenuActivity || a instanceof SectionActivity) {
                moreAdd(more, pill(a, R.drawable.ic_sort, "إخفاء / إعادة تسمية / ترتيب", true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.startActivity(new Intent(a, MenuAdminActivity.class));
                    }
                }, null));
            }
            moreAdd(more, pill(a, R.drawable.ic_restore, "تراجع", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (Data.canUndo() && Data.undo()) {
                        Toast.makeText(a, "تم التراجع", Toast.LENGTH_SHORT).show();
                        a.recreate();
                    } else {
                        Toast.makeText(a, "لا يوجد ما يمكن التراجع عنه", Toast.LENGTH_SHORT).show();
                    }
                }
            }, null));
            moreAdd(more, pill(a, R.drawable.ic_gear, "مركز التحكم", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    a.startActivity(new Intent(a, CenterActivity.class));
                }
            }, null));
            moreAdd(more, pill(a, R.drawable.ic_shield, "شاشة المشرف", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    a.startActivity(new Intent(a, AdminActivity.class));
                }
            }, null));

            // وضع المشرف: أدوات جديدة تُضاف بعد كل أداة قائمة، ولا تحلّ محل أي واحدة منها.
            // توضع هنا في آخر الشجرة عشان ترتيب الأدوات القديمة (يمين/شمال) يفضل زي ما هو بالحرف.
            ordWrap(a, column, "تعديل أي عنصر", pill(a, R.drawable.ic_edit, "تعديل أي عنصر", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    AdminEdit.open(a);
                }
            }, null));
            ordWrap(a, column, "تصدير التعديلات", pill(a, R.drawable.ic_save, "تصدير التعديلات", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    String p = AdminEdit.exportEdits(a);
                    Toast.makeText(a, p == null ? "لا يوجد تعديل للتصدير" : "تم التصدير: " + p,
                            Toast.LENGTH_LONG).show();
                }
            }, null));
        }

        applyFabOrder(column);
        selChip = null;

        if (admin) { attachAdminTree(a, root, column); return; }

        // one look on every page: the green/gold bead string (admin keeps its red tree).
        // Any pills past the bead slots stay reachable in the side scroll panel inside attachQuranBeads.
        attachQuranBeads(a, root, column);
        return;

    }

    /** Red translucent admin tree, original controls/listeners retained. */
    private static void attachAdminTree(final Activity a, FrameLayout root, LinearLayout column) {
        final FrameLayout wrap=new FrameLayout(a);wrap.setTag("starfab");wrap.setContentDescription("A");
        final int red=0xA86B3034,gold=0xFFE8CF93;
        final android.widget.ScrollView scroll=new android.widget.ScrollView(a);
        final LinearLayout tree=new LinearLayout(a);tree.setOrientation(LinearLayout.VERTICAL);
        final int width=Math.min(268,(int)(a.getResources().getDisplayMetrics().widthPixels/a.getResources().getDisplayMetrics().density)-28);
        int i=0;
        while(column.getChildCount()>0){
            final View item=column.getChildAt(0);column.removeViewAt(0);
            final boolean right=(i++%2)==1;
            if(item instanceof LinearLayout && item.getContentDescription()!=null){
                LinearLayout chip=(LinearLayout)item;chip.setOrientation(LinearLayout.VERTICAL);chip.setMinimumWidth(0);chip.setGravity(Gravity.CENTER);chip.setBackgroundColor(Color.TRANSPARENT);chip.setPadding(0,0,0,0);
                if(chip.getChildCount()>0 && chip.getChildAt(0) instanceof android.widget.ImageView){
                    android.widget.ImageView icon=(android.widget.ImageView)chip.getChildAt(0);icon.setColorFilter(gold);
                    GradientDrawable key=new GradientDrawable();key.setColor(red);key.setCornerRadius(Ui.dp(a,12));key.setStroke(Ui.dp(a,1),0xB0E8CF93);icon.setBackground(key);
                    LinearLayout.LayoutParams kp=new LinearLayout.LayoutParams(Ui.dp(a,40),Ui.dp(a,40));kp.bottomMargin=Ui.dp(a,1);icon.setLayoutParams(kp);icon.setPadding(Ui.dp(a,10),Ui.dp(a,10),Ui.dp(a,10),Ui.dp(a,10));
                }
                if(chip.getChildCount()>1 && chip.getChildAt(1) instanceof TextView){
                    TextView label=(TextView)chip.getChildAt(1);label.setTextColor(gold);label.setTextSize(11);label.setSingleLine(false);label.setMaxLines(2);label.setGravity(Gravity.CENTER);label.setPadding(3,1,3,1);
                    GradientDrawable lb=new GradientDrawable();lb.setColor(red);lb.setCornerRadius(Ui.dp(a,4));label.setBackground(lb);label.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));
                }
                FrameLayout row=new FrameLayout(a){final android.graphics.Paint p=new android.graphics.Paint(3);
                    protected void dispatchDraw(android.graphics.Canvas c){float d=getResources().getDisplayMetrics().density;float mid=getWidth()/2f,y=Ui.dp(a,21),x=right?getWidth()-Ui.dp(a,50):Ui.dp(a,50);p.setColor(0xB0E8CF93);p.setStrokeWidth(d*1.5f);c.drawLine(mid,0,mid,getHeight(),p);android.graphics.Path path=new android.graphics.Path();path.moveTo(mid,y+Ui.dp(a,12));path.quadTo(mid,y,x,y);p.setStyle(android.graphics.Paint.Style.STROKE);c.drawPath(path,p);p.setStyle(android.graphics.Paint.Style.FILL);p.setColor(gold);c.drawCircle(mid,y+Ui.dp(a,12),d*3,p);super.dispatchDraw(c);}};
                FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(Ui.dp(a,width/2-4),-2);cp.gravity=right?Gravity.RIGHT:Gravity.LEFT;cp.setMargins(Ui.dp(a,1),Ui.dp(a,1),Ui.dp(a,1),Ui.dp(a,2));row.addView(chip,cp);
                tree.addView(row,new LinearLayout.LayoutParams(-1,-2));
            }else{
                // Nested admin controls retain their own expanding/collapsing behavior.
                tree.addView(item,new LinearLayout.LayoutParams(-1,-2));
            }
        }
        scroll.addView(tree);scroll.setVisibility(View.GONE);scroll.setFillViewport(false);
        int maxH=(int)(a.getResources().getDisplayMetrics().heightPixels*.66f);
        FrameLayout.LayoutParams sc=new FrameLayout.LayoutParams(Ui.dp(a,width),maxH);sc.bottomMargin=Ui.dp(a,78);sc.gravity=Gravity.BOTTOM;wrap.addView(scroll,sc);
        android.widget.ImageView key=new android.widget.ImageView(a);key.setImageResource(R.drawable.ic_lock);key.setColorFilter(gold);key.setScaleType(android.widget.ImageView.ScaleType.CENTER);key.setContentDescription("Admin menu");
        StarBtn bg=new StarBtn(a,true);key.setBackground(bg);key.setColorFilter(bg.iconColor());
        key.setAlpha(1f);FrameLayout.LayoutParams kp=new FrameLayout.LayoutParams(Ui.dp(a,StarBtn.SIZE_DP),Ui.dp(a,StarBtn.SIZE_DP));kp.gravity=Gravity.BOTTOM|Gravity.LEFT;key.setPadding(Ui.dp(a,16),Ui.dp(a,16),Ui.dp(a,16),Ui.dp(a,16));wrap.addView(key,kp);
        key.setOnClickListener(new View.OnClickListener(){public void onClick(View v){scroll.setVisibility(scroll.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);}});
        FrameLayout.LayoutParams wp=new FrameLayout.LayoutParams(Ui.dp(a,width),maxH+Ui.dp(a,78));wp.gravity=Gravity.BOTTOM|Gravity.LEFT;wp.leftMargin=Ui.rdp(a,4);wp.bottomMargin=Ui.rdp(a,4);root.addView(wrap,wp);
    }

    /** Quran-only bead string. Reuses the original chips and their listeners. */
    private static void attachQuranBeads(final Activity a, FrameLayout root, LinearLayout column) {
        final FrameLayout wrap = new FrameLayout(a);
        wrap.setTag("starfab");
        wrap.setLayoutDirection(View.LAYOUT_DIRECTION_LTR); // Arabic phones are RTL: keep beads on the drawn string
        wrap.setContentDescription(Data.adminSessionActive() ? "A" : "N");
        final int green = 0xCC0B3D3A, gold = 0xFFE8CF93;
        int screenH = (int)(a.getResources().getDisplayMetrics().heightPixels / a.getResources().getDisplayMetrics().density);
        final float scale = Math.min(1f, Math.max(.52f, (screenH - 210f) / 470f));
        final int panelH = Math.round(440 * .78f * scale + 30);
        final FrameLayout panel = new FrameLayout(a);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(Ui.dp(a, 80), Ui.dp(a, panelH));
        pp.bottomMargin = Ui.dp(a, 28);
        pp.gravity = Gravity.BOTTOM|Gravity.LEFT;
        wrap.addView(panel, pp);
        // 1.415: non-admin string carries 7 round beads (the diagnostics icon is the seventh); admin keeps its 6 slots
        final int slots = Data.adminSessionActive() ? 6 : 7;
        final float[][] points = new float[slots][2];
        float[] ts = slots == 7 ? new float[]{.12f,.26f,.4f,.54f,.68f,.82f,.96f} : new float[]{.17f,.34f,.5f,.65f,.8f,.95f};
        for(int i=0;i<slots;i++) points[i] = beadPoint(ts[i], scale);
        float minD = 999f;
        for(int i=0;i<slots-1;i++) minD = Math.min(minD, (float)Math.hypot(points[i][0]-points[i+1][0], points[i][1]-points[i+1][1]));
        final int bead = Math.max(38, Math.min(44, Math.round(minD) - 2));
        final int beadIn = Math.round(bead * .75f);
        View chain = new View(a) {
            final android.graphics.Paint paint = new android.graphics.Paint(3);
            @Override protected void onDraw(android.graphics.Canvas canvas) {
                float d = getResources().getDisplayMetrics().density;
                canvas.save(); canvas.scale(d,d); canvas.translate(0,25);
                android.graphics.Path path = new android.graphics.Path();
                for(int i=0;i<=40;i++){float[] q0=beadPoint(i/40f,scale); if(i==0)path.moveTo(q0[0],q0[1]); else path.lineTo(q0[0],q0[1]);}
                paint.setStyle(android.graphics.Paint.Style.STROKE); paint.setStrokeWidth(1.3f); paint.setColor(gold);
                canvas.drawPath(path,paint);
                for(int i=1;i<60;i++) {
                    float t=i/60f; boolean hidden=false;
                    for(float[] pt:points) { float[] q=beadPoint(t,scale); if(Math.hypot(q[0]-pt[0],q[1]-pt[1])<bead*.58f)hidden=true; }
                    if(hidden) continue;
                    float[] q=beadPoint(t,scale);
                    paint.setStyle(android.graphics.Paint.Style.FILL); paint.setColor(0xC017665D); canvas.drawCircle(q[0],q[1],4.2f,paint);
                    paint.setStyle(android.graphics.Paint.Style.STROKE); paint.setStrokeWidth(.7f);paint.setColor(gold);canvas.drawCircle(q[0],q[1],4.2f,paint);
                }
                canvas.restore();
            }
        };
        chain.setAlpha(1f);
        panel.addView(chain,new FrameLayout.LayoutParams(-1,-1));
        final java.util.ArrayList<View> beads = new java.util.ArrayList<View>();
        final View[] scrollChip = new View[1];
        int n=Math.min(Data.adminSessionActive() ? 4 : 7,column.getChildCount());
        for(int i=0;i<n;i++) {
            final View chip=column.getChildAt(0); column.removeViewAt(0);
            if(chip instanceof LinearLayout) {
                LinearLayout c=(LinearLayout)chip;
                for(int j=1;j<c.getChildCount();j++)c.getChildAt(j).setVisibility(View.GONE);
                c.setMinimumWidth(0);c.setPadding(0,0,0,0);c.setGravity(Gravity.CENTER);
                android.widget.ImageView iv=(android.widget.ImageView)c.getChildAt(0);
                iv.setBackground(null);iv.setColorFilter(gold);iv.setPadding(7,7,7,7);
                iv.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(a,beadIn),Ui.dp(a,beadIn)));
            }
            GradientDrawable bg=new GradientDrawable();bg.setShape(GradientDrawable.OVAL);
            bg.setColors(new int[]{0xCC2A8F86,green});bg.setGradientType(GradientDrawable.RADIAL_GRADIENT);
            bg.setGradientCenter(.35f,.3f);bg.setGradientRadius(Ui.dp(a,40));bg.setStroke(Ui.dp(a,1),gold);
            chip.setBackground(bg); if(android.os.Build.VERSION.SDK_INT>=26) chip.setTooltipText(chip.getContentDescription());
            int k=i;
            FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(Ui.dp(a,bead),Ui.dp(a,bead));
            bp.gravity=Gravity.TOP|Gravity.LEFT;bp.leftMargin=Ui.dp(a,points[k][0]-bead/2f);bp.topMargin=Ui.dp(a,points[k][1]-bead/2f+25);
            panel.addView(chip,bp);beads.add(0,chip);
            chip.setOnTouchListener(new View.OnTouchListener(){ public boolean onTouch(View v,android.view.MotionEvent e){
                if(e.getAction()==0){v.animate().scaleX(.9f).scaleY(.9f).alpha(.75f).setDuration(90).start();}
                if(e.getAction()==1){panel.postDelayed(new Runnable(){public void run(){panel.setVisibility(View.GONE);}},350);}
                if(e.getAction()==1||e.getAction()==3){v.animate().scaleX(1).scaleY(1).alpha(1).setDuration(120).start();}
                return false;
            }});
            if("تمرير بطيء".equals(String.valueOf(chip.getContentDescription()))){
                scrollChip[0]=chip;
            }
        }
        // Admin mode retains every additional original control in its scrollable panel.
        if(column.getChildCount()>0){
            if(column.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup)column.getParent()).removeView(column);
            android.widget.ScrollView extra=new android.widget.ScrollView(a); extra.addView(column);
            FrameLayout.LayoutParams ep=new FrameLayout.LayoutParams(Ui.dp(a,220),Ui.dp(a,panelH));ep.gravity=Gravity.TOP|Gravity.LEFT;ep.leftMargin=Ui.dp(a,155);
            panel.addView(extra,ep);
            pp.width=Ui.dp(a,Math.min(375,(int)(a.getResources().getDisplayMetrics().widthPixels/a.getResources().getDisplayMetrics().density)-20));
        }
        final View tassel=new View(a){final android.graphics.Paint p=new android.graphics.Paint(3);
            protected void onDraw(android.graphics.Canvas c){float d=getResources().getDisplayMetrics().density;c.save();c.scale(d,d);p.setColor(gold);android.graphics.Path q=new android.graphics.Path();q.moveTo(13,0);q.lineTo(8,17);q.lineTo(18,17);q.close();c.drawPath(q,p);c.drawCircle(13,22,4,p);c.restore();}};
        FrameLayout.LayoutParams tp=new FrameLayout.LayoutParams(Ui.dp(a,28),Ui.dp(a,30));tp.gravity=Gravity.TOP|Gravity.LEFT;tp.leftMargin=Ui.dp(a,16);tp.topMargin=0;
        tassel.setAlpha(1f);panel.addView(tassel,tp);tassel.setPivotX(Ui.dp(a,13));tassel.setPivotY(0);
        panel.setAlpha(.92f); // 49506785 (via parent): menu was too transparent; a bit more opaque
        panel.setVisibility(View.GONE);
        final android.widget.ImageView star=new android.widget.ImageView(a);star.setImageResource(R.drawable.ic_star);star.setColorFilter(gold);star.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        StarBtn sb=new StarBtn(a,false);star.setBackground(sb);star.setColorFilter(sb.iconColor());star.setPadding(Ui.dp(a,14),Ui.dp(a,14),Ui.dp(a,14),Ui.dp(a,14));
        star.setContentDescription("أزرار النجمة");
        FrameLayout.LayoutParams sp=new FrameLayout.LayoutParams(Ui.dp(a,StarBtn.SIZE_DP),Ui.dp(a,StarBtn.SIZE_DP));sp.gravity=Gravity.BOTTOM|Gravity.LEFT;
        star.setAlpha(1f); // 49258519 (via parent): big solid star like the target home
        wrap.addView(star,sp);
        final Runnable[] autoClose=new Runnable[1];autoClose[0]=new Runnable(){public void run(){panel.setVisibility(View.GONE);}};
        final View.OnClickListener starToggle=new View.OnClickListener(){public void onClick(View v){
            if(AutoScroll.justStopped()) return;
            boolean open=panel.getVisibility()==View.VISIBLE;panel.setVisibility(open?View.GONE:View.VISIBLE);
            panel.removeCallbacks(autoClose[0]);
            if(!open)panel.postDelayed(autoClose[0],7000);
            if(!open){
                for(int i=0;i<beads.size();i++){View b=beads.get(i);b.animate().cancel();b.setTranslationY(Ui.dp(a,22));b.setAlpha(0);b.animate().translationY(0).alpha(1).setStartDelay(i*35).setDuration(160).start();}
                android.animation.ObjectAnimator swing=android.animation.ObjectAnimator.ofFloat(tassel,"rotation",0,12,-7,3,0);swing.setDuration(420);swing.start();
            }
            star.animate().scaleX(.92f).scaleY(.92f).setDuration(70).withEndAction(new Runnable(){public void run(){star.animate().scaleX(1).scaleY(1).setDuration(100).start();}}).start();
        }};
        star.setOnClickListener(starToggle);
        // عند بدء التمرير: المروحة تُغلق والنجمة نفسها تصير زرّ التمرير/الإيقاف، وتعود نجمةً عند التوقف.
        if(scrollChip[0]!=null){
            scrollChip[0].setOnClickListener(new View.OnClickListener(){ public void onClick(View v){
                panel.setVisibility(View.GONE);
                if(ToolsActivity.webAvailable(a)){
                    final String js="(function(){var e=document.getElementById('aw54Scroll');if(e)e.click();})()";
                    ToolsActivity.runWeb(js);
                    star.setImageResource(R.drawable.ic_scroll_down);
                    star.setContentDescription("إيقاف التمرير");
                    star.setOnClickListener(new View.OnClickListener(){ public void onClick(View v2){
                        ToolsActivity.runWeb(js);
                        star.setImageResource(R.drawable.ic_star);
                        star.setContentDescription("أزرار النجمة");
                        star.setOnClickListener(starToggle);
                    }});
                    watchWebScroll(star, starToggle);
                    return;
                }
                AutoScroll.toggle(a);
                if(AutoScroll.running()){
                    star.setImageResource(R.drawable.ic_scroll_down);
                    star.setContentDescription("إيقاف التمرير");
                    star.setOnClickListener(new View.OnClickListener(){ public void onClick(View v2){
                        AutoScroll.stop();
                    }});
                    AutoScroll.onStop=new Runnable(){ public void run(){
                        star.setImageResource(R.drawable.ic_star);
                        star.setContentDescription("أزرار النجمة");
                        star.setOnClickListener(starToggle);
                    }};
                }
            }});
        }
        FrameLayout.LayoutParams wp=new FrameLayout.LayoutParams(pp.width,Ui.dp(a,panelH+41));wp.gravity=Gravity.BOTTOM|Gravity.LEFT;wp.leftMargin=Ui.dp(a,14);wp.bottomMargin=Ui.dp(a,76);
        if(!(a instanceof MenuActivity)){ // 15% smaller on every other page too (MenuActivity gets it from its density)
            wrap.setPivotX(0);wrap.setPivotY(Ui.dp(a,panelH+41));wrap.setScaleX(1f);wrap.setScaleY(1f);
        }
        root.addView(wrap,wp);
    }

    private static float[] beadPoint(float t,float scale){return new float[]{29+6f*(float)Math.sin(t*6.2832f),440f*.78f*(1-t)*scale};}

    /** صفحة الأدوات تُوقف تمريرها من داخل الويب: راقب حالتها وأعد النجمة عند توقفها. */
    private static void watchWebScroll(final android.widget.ImageView star, final View.OnClickListener starToggle) {
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        final Runnable[] poll = new Runnable[1];
        poll[0] = new Runnable(){ public void run(){
            CharSequence cd = star.getContentDescription();
            if (cd == null || !"إيقاف التمرير".contentEquals(cd)) return;
            ToolsActivity.runWebCb("(function(){var b=document.getElementById('awScrollFab');return (b&&b.textContent.trim()==='❚❚')?'1':'0'})()", new android.webkit.ValueCallback<String>(){
                public void onReceiveValue(String v){
                    CharSequence cd2 = star.getContentDescription();
                    if (cd2 == null || !"إيقاف التمرير".contentEquals(cd2)) return;
                    if (v != null && v.contains("1")) {
                        h.postDelayed(poll[0], 1500);
                    } else {
                        star.setImageResource(R.drawable.ic_star);
                        star.setContentDescription("أزرار النجمة");
                        star.setOnClickListener(starToggle);
                    }
                }
            });
        }};
        h.postDelayed(poll[0], 1500);
    }

    private static void moreAdd(LinearLayout more, View v) {
        CharSequence d = v.getContentDescription();
        if (d != null) {
            String x = d.toString();
            if (x.equals("تعديل النص") || x.equals("إضافة مربع جديد") || x.equals("حذف الصفحة")
                    || x.equals("إضافة صفحة جديدة")) {
                return;
            }
        }
        more.addView(v);
    }

    /** Small native stopwatch chip (batch E): tap = pause/resume, long press = close. */
    public static void stopwatch(final Activity a) {
        final android.view.ViewGroup root = (android.view.ViewGroup) a.findViewById(android.R.id.content);
        View old = root.findViewWithTag("swatch");
        if (old != null) {
            root.removeView(old);
            return;
        }
        final TextView t = new ImgText(a);
        t.setTag("swatch");
        t.setTextColor(Skin.c(0xFFFFFFFF));
        t.setTextSize(18f);
        t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        t.setPadding(Ui.dp(a, 18), Ui.dp(a, 8), Ui.dp(a, 18), Ui.dp(a, 8));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Ui.dp(a, 22));
        bg.setColor(Skin.c(0xF01B2A41));
        bg.setStroke(Ui.dp(a, 1), Skin.c(0x669FE8FA));
        t.setBackground(bg);
        t.setElevation(Ui.dp(a, 10));
        t.setText("00:00");
        final long[] st = {System.currentTimeMillis(), 0};
        final boolean[] run = {true};
        final android.os.Handler hd = new android.os.Handler(android.os.Looper.getMainLooper());
        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (t.getParent() == null) {
                    return;
                }
                if (run[0]) {
                    long s = (System.currentTimeMillis() - st[0]) / 1000;
                    t.setText(String.format(java.util.Locale.US, "%02d:%02d", s / 60, s % 60));
                }
                hd.postDelayed(this, 500);
            }
        };
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (run[0]) {
                    st[1] = System.currentTimeMillis();
                    run[0] = false;
                } else {
                    st[0] += System.currentTimeMillis() - st[1];
                    run[0] = true;
                }
            }
        });
        t.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                root.removeView(t);
                return true;
            }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.topMargin = Ui.dp(a, 70);
        root.addView(t, lp);
        hd.post(tick);
    }

    /** A chip that clicks one of the tools page's own buttons (by element id), then closes nothing. */
    private static View webPill(final Activity a, int icon, String label, final String elementId) {
        return pill(a, icon, label, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ToolsActivity.runWeb("(function(){var e=document.getElementById('" + elementId
                        + "');if(e)e.click();})()");
            }
        }, null);
    }

    /** Re-attaches the button on screens that never had one, and when the admin state changed. */
    private static final java.util.WeakHashMap<View, Boolean> PADDED = new java.util.WeakHashMap<View, Boolean>();

    /** Gives every scrolling admin/settings screen bottom room so the floating button never covers its last buttons. */
    private static void padScrolls(Activity a, ViewGroup g) {
        if (a instanceof PageActivity || a instanceof MenuActivity || a instanceof SectionActivity) {
            return;
        }
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v instanceof android.widget.ScrollView) {
                if (!PADDED.containsKey(v)) {
                    PADDED.put(v, Boolean.TRUE);
                    android.widget.ScrollView sv = (android.widget.ScrollView) v;
                    sv.setClipToPadding(false);
                    sv.setPadding(sv.getPaddingLeft(), sv.getPaddingTop(), sv.getPaddingRight(),
                            sv.getPaddingBottom() + Ui.dp(a, 96));
                }
            } else if (v instanceof ViewGroup && !(v instanceof android.webkit.WebView)) {
                padScrolls(a, (ViewGroup) v);
            }
        }
    }

    // ---- large-font safety net (Fathy 45884641): any fixed-height box whose text
    // needs more room grows (its old height becomes the minimum), nothing is clipped.
    private static final java.util.WeakHashMap<View, Boolean> WATCHED = new java.util.WeakHashMap<View, Boolean>();

    static void watchFixed(final FrameLayout root) {
        if (WATCHED.containsKey(root)) return;
        WATCHED.put(root, Boolean.TRUE);
        final Runnable pass = new Runnable() {
            public void run() { try { growFixed(root, 0); } catch (Throwable ignored) { } }
        };
        root.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
            public void onGlobalLayout() {
                root.removeCallbacks(pass);
                root.postDelayed(pass, 250);
            }
        });
        root.postDelayed(pass, 250);
    }

    private static boolean noMeasure(View v) {
        return v instanceof android.widget.ImageView || v instanceof android.widget.ScrollView
                || v instanceof android.widget.HorizontalScrollView || v instanceof android.widget.AbsListView
                || v instanceof android.webkit.WebView || v instanceof android.widget.ProgressBar;
    }

    private static boolean hasText(View v, int depth) {
        if (depth > 8) return false;
        if (noMeasure(v)) return false;
        if (v instanceof TextView) return ((TextView) v).getText() != null && ((TextView) v).getText().length() > 0;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (hasText(g.getChildAt(i), depth + 1)) return true;
        }
        return false;
    }

    private static boolean hasScroller(View v, int depth) {
        if (depth > 8) return false;
        if (v instanceof android.widget.ScrollView || v instanceof android.widget.HorizontalScrollView
                || v instanceof android.widget.AbsListView || v instanceof android.webkit.WebView) return true;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (hasScroller(g.getChildAt(i), depth + 1)) return true;
        }
        return false;
    }

    private static void growFixed(View v, int depth) {
        if (depth > 16 || v == null || v.getVisibility() == View.GONE || noMeasure(v)) return;
        if ("starfab".equals(v.getTag())) return;
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp != null && lp.height > 0 && v.getWidth() > 0 && hasText(v, 0) && !hasScroller(v, 0)) {
            int old = lp.height;
            v.measure(View.MeasureSpec.makeMeasureSpec(v.getWidth(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            if (v.getMeasuredHeight() > old + 2) {
                v.setMinimumHeight(old);
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                v.setLayoutParams(lp);
                v.requestLayout();
                return;
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) growFixed(g.getChildAt(i), depth + 1);
        }
    }

    static void ensure(Activity a) {
        try {
            // 49528709 (via parent): no star in the mushaf reader - nothing is editable there;
            // its auto-scroll stays on the page's own floating buttons (#ftScroll).
            if (a instanceof MainActivity || a instanceof CrashActivity || a instanceof QuranActivity) {
                return;
            }
            View content = a.findViewById(android.R.id.content);
            if (!(content instanceof FrameLayout)) {
                return;
            }
            FrameLayout root = (FrameLayout) content;
            padScrolls(a, root);
            watchFixed(root);
            View old = root.findViewWithTag("starfab");
            String now = Data.adminSessionActive() ? "A" : "N";
            if (old != null && now.equals(String.valueOf(old.getContentDescription()))) {
                return;
            }
            if (old != null) {
                if (a instanceof MenuActivity || a instanceof PageActivity || a instanceof SectionActivity) {
                    return; // these rebuild themselves when the admin state changes
                }
                root.removeView(old);
            }
            attach(a, root);
        } catch (Throwable ignored) {
        }
    }

    /** Small group caption so his tools and the app's tools read as groups. */
    private static View header(Activity a, String label) {
        TextView t = new ImgText(a);
        t.setText(label);
        t.setTextSize(11f);
        t.setTextColor(Skin.c(0xFFE0B84A));
        t.setTypeface(Data.typeface());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(a, 4), Ui.dp(a, 6), 0, Ui.dp(a, 4));
        t.setLayoutParams(lp);
        return t;
    }

    /** Labeled chip: drawn vector icon + its Arabic name, so every button says
     *  what it does. Admin chips are tinted gold to stand apart from the
     *  reader's own tools. */
    private static View pill(Activity a, int icon, String label, boolean adminTool,
                             View.OnClickListener click, View.OnLongClickListener longClick) {
        LinearLayout chip = new LinearLayout(a);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        GradientDrawable pd = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                adminTool ? new int[]{Skin.c(0xF0553F14), Skin.c(0xF03A2C0E)}
                        : new int[]{Skin.c(0xF0143F3C), Skin.c(0xF00B2531)});
        pd.setCornerRadius(Ui.dp(a, 26));
        pd.setStroke(Ui.dp(a, 1), adminTool ? Skin.c(0xCCE0B84A) : Skin.c(0x88E8CF93));
        chip.setBackground(pd);
        chip.setContentDescription(label);

        android.widget.ImageView iv = new android.widget.ImageView(a);
        iv.setImageResource(icon);
        iv.setColorFilter(adminTool ? Skin.c(0xFFF3D98A) : Color.WHITE);
        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        // batch-e2 (Fathy): fan icons larger and clearer — bigger medal, brighter edge
        int ip = Ui.dp(a, adminTool ? 5 : 7);
        iv.setPadding(ip, ip, ip, ip);
        GradientDrawable medal = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                adminTool ? new int[]{Skin.c(0xFF9A7822), Skin.c(0xFF5C440E)}
                        : new int[]{Skin.c(0xFF2AA79B), Skin.c(0xFF14606E)});
        medal.setShape(GradientDrawable.OVAL);
        medal.setStroke(Ui.dp(a, 1), Skin.c(0xCCE8CF93));
        iv.setBackground(medal);
        int isz = Ui.dp(a, adminTool ? 36 : 46);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(isz, isz);
        ilp.setMargins(Ui.dp(a, 4), 0, Ui.dp(a, 2), 0);
        chip.addView(iv, ilp);
        chip.setMinimumWidth(Ui.dp(a, adminTool ? 150 : 170));

        TextView tv = new TextView(a);
        tv.setText(label);
        // Fathy 33030508: labels were 11sp and clipped ("ساع"): big, bold, plain system font
        tv.setTextSize(adminTool ? 14f : 17f);
        tv.setTextColor(adminTool ? Skin.c(0xFFF8E4A0) : Skin.c(0xFFFFFFFF));
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setSingleLine(true);
        tv.setEllipsize(null);
        tv.setPadding(Ui.dp(a, 4), 0, Ui.dp(a, 16), 0);
        chip.addView(tv);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(a, adminTool ? 38 : 48));
        lp.setMargins(0, 0, 0, Ui.dp(a, 8));
        chip.setLayoutParams(lp);
        chip.setOnClickListener(click);
        if (longClick != null) {
            chip.setOnLongClickListener(longClick);
        }
        return chip;
    }

    // Fathy 42851834: admin pills carry a small reorder mark ("⋮⋮"); tapping the
    // marks of two pills swaps them and the order is saved (fabOrderV1).
    private static View selChip;

    private static void ordWrap(final Activity a, final LinearLayout column, String key, View pillView) {
        pillView.setTag("fab:" + key);
        TextView h = new ImgText(a);
        h.setText("\u22EE\u22EE");
        h.setTextSize(12f);
        h.setTextColor(Skin.c(0xCCE0B84A));
        h.setPadding(Ui.dp(a, 2), 0, Ui.dp(a, 6), 0);
        h.setContentDescription("\u062a\u0631\u062a\u064a\u0628");
        final View chip = pillView;
        h.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { onHandleTap(a, chip); }
        });
        ((LinearLayout) pillView).addView(h);
        column.addView(pillView);
    }

    private static void onHandleTap(Activity a, View chip) {
        if (selChip == chip) { chip.setAlpha(1f); selChip = null; return; }
        if (selChip == null) {
            selChip = chip;
            chip.setAlpha(0.55f);
            Toast.makeText(a, "\u0627\u0636\u063a\u0637 \u0639\u0644\u0627\u0645\u0629 \u062a\u0631\u062a\u064a\u0628 \u0632\u0631 \u0622\u062e\u0631 \u0644\u0644\u062a\u0628\u062f\u064a\u0644", Toast.LENGTH_SHORT).show();
            return;
        }
        ViewGroup ra = (ViewGroup) selChip.getParent();
        ViewGroup rb = (ViewGroup) chip.getParent();
        selChip.setAlpha(1f);
        if (ra != null && rb != null && ra != rb) {
            int ia = ra.indexOfChild(selChip), ib = rb.indexOfChild(chip);
            ViewGroup.LayoutParams la = selChip.getLayoutParams();
            ViewGroup.LayoutParams lb = chip.getLayoutParams();
            ra.removeView(selChip);
            rb.removeView(chip);
            ra.addView(chip, ia, la);
            rb.addView(selChip, ib, lb);
            saveFabOrder(chip);
        }
        selChip = null;
    }

    private static void saveFabOrder(View chip) {
        ViewParent row = chip.getParent();
        if (row == null) return;
        ViewParent tp = row.getParent();
        if (!(tp instanceof ViewGroup)) return;
        ViewGroup tree = (ViewGroup) tp;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tree.getChildCount(); i++) {
            View r = tree.getChildAt(i);
            if (r instanceof ViewGroup && ((ViewGroup) r).getChildCount() > 0) {
                Object t = ((ViewGroup) r).getChildAt(0).getTag();
                if (t instanceof String && ((String) t).startsWith("fab:")) {
                    if (sb.length() > 0) sb.append('|');
                    sb.append(((String) t).substring(4));
                }
            }
        }
        Data.setFabOrder(sb.toString());
    }

    private static void applyFabOrder(LinearLayout column) {
        String saved = Data.fabOrder();
        if (saved.length() == 0) return;
        final String[] ord = saved.split("\\|");
        java.util.ArrayList<View> tagged = new java.util.ArrayList<>();
        int first = -1;
        for (int i = 0; i < column.getChildCount(); i++) {
            View c = column.getChildAt(i);
            Object t = c.getTag();
            if (t instanceof String && ((String) t).startsWith("fab:")) {
                if (first < 0) first = i;
                tagged.add(c);
            }
        }
        if (tagged.size() < 2) return;
        java.util.Collections.sort(tagged, new java.util.Comparator<View>() {
            @Override
            public int compare(View x, View y) { return pos(x) - pos(y); }
            int pos(View v) {
                String k = ((String) v.getTag()).substring(4);
                for (int i = 0; i < ord.length; i++) if (ord[i].equals(k)) return i;
                return ord.length;
            }
        });
        for (int i = 0; i < tagged.size(); i++) column.removeView(tagged.get(i));
        for (int i = 0; i < tagged.size(); i++) column.addView(tagged.get(i), first + i);
    }

    // ------------------------------------------------------------ global search

    public static void globalSearch(final Activity a) {
        SearchUi.open(a);
    }

    static void globalSearchOld(final Activity a) {
        final LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(a, 12);
        box.setPadding(pad, pad, pad, pad);

        final EditText input = new EditText(a);
        input.setHint("اكتب كلمة للبحث في كل الأوراد");
        input.setTextDirection(View.TEXT_DIRECTION_RTL);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        box.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        final ArrayList<String> labels = new ArrayList<>();
        final ArrayList<String> pageIds = new ArrayList<>();
        final ArrayList<String> banners = new ArrayList<>();
        final ArrayAdapter<String> adapter = new ArrayAdapter<>(a,
                android.R.layout.simple_list_item_1, labels);
        final ListView list = new ListView(a);
        list.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        list.setAdapter(adapter);
        box.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(a, 340)));

        final AlertDialog dialog = new ImgBuilder(a).setView(box).create();

        final int[] seq = new int[]{0};
        final Runnable run = new Runnable() {
            @Override
            public void run() {
                final String qq = input.getText().toString();
                search(qq, labels, pageIds, banners);
                adapter.notifyDataSetChanged();
                final int mySeq = ++seq[0];
                final String q2 = qq.trim().toLowerCase();
                if (q2.length() < 2) {
                    return;
                }
                String js = "(function(){try{var q=" + JSONObject.quote(q2)
                        + ";return JSON.stringify(awAllCards().filter(function(x){return String(x.card.text||'').toLowerCase().indexOf(q)>=0||String(x.sectionName||'').toLowerCase().indexOf(q)>=0}).slice(0,30).map(function(x){return {t:String(x.card.text||'').slice(0,140),s:String(x.sectionName||''),i:String(x.sectionId),c:x.card.count||0,g:x.card.target||0}}))}catch(e){return '[]'}})()";
                ToolsActivity.evalJs(js, new android.webkit.ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String r) {
                        try {
                            if (r == null || mySeq != seq[0]) {
                                return;
                            }
                            Object v = new org.json.JSONTokener(r).nextValue();
                            JSONArray arr = new JSONArray(String.valueOf(v));
                            if (arr.length() == 0) {
                                return;
                            }
                            while (pageIds.size() < labels.size()) {
                                pageIds.add("");
                                banners.add("");
                            }
                            labels.add("\u2014 من أذكاري (" + arr.length() + ") \u2014");
                            pageIds.add("");
                            banners.add("");
                            for (int k = 0; k < arr.length(); k++) {
                                JSONObject o = arr.optJSONObject(k);
                                labels.add(o.optString("t") + "\n" + o.optString("s") + " \u00b7 "
                                        + o.optInt("c") + "/" + o.optInt("g"));
                                pageIds.add("web:" + o.optString("i"));
                                banners.add("");
                            }
                            adapter.notifyDataSetChanged();
                        } catch (Throwable ignored) {
                        }
                    }
                });
            }
        };
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent e) {
                run.run();
                return true;
            }
        });
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                if (pos >= pageIds.size() || pageIds.get(pos).length() == 0) {
                    return;
                }
                if (pageIds.get(pos).startsWith("web:")) {
                    PairBar.openWeb(a, "try{awOpenFoundSection(" + JSONObject.quote(pageIds.get(pos).substring(4)) + ")}catch(e){}");
                    dialog.dismiss();
                    return;
                }
                Intent i = new Intent(a, PageActivity.class);
                i.putExtra("page", pageIds.get(pos));
                i.putExtra("banner", banners.get(pos));
                a.startActivity(i);
                dialog.dismiss();
            }
        });
        try {
            ToolsActivity.warm(a.getApplicationContext());
        } catch (Throwable ignored) {
        }
        dialog.show();
    }

    private static void search(String q, ArrayList<String> labels, ArrayList<String> pageIds,
                               ArrayList<String> banners) {
        labels.clear();
        pageIds.clear();
        banners.clear();
        q = q == null ? "" : q.trim();
        if (q.length() < 2) {
            labels.add("اكتب حرفين على الأقل");
            return;
        }
        Map<String, String> titles = menuTitles();
        JSONArray ids = Data.pageIds();
        int shown = 0;
        for (int i = 0; i < ids.length() && shown < 80; i++) {
            String pid = ids.optString(i);
            JSONObject pg = Data.page(pid);
            if (pg == null) {
                continue;
            }
            JSONArray texts = pg.optJSONArray("texts");
            int tn = texts == null ? 0 : texts.length();
            int hits = 0;
            String snippet = "";
            for (int t = 0; t < tn; t++) {
                String body;
                try {
                    body = Data.text(pid, t);
                } catch (Throwable e) {
                    body = "";
                }
                if (body == null) {
                    continue;
                }
                int at = body.indexOf(q);
                while (at >= 0) {
                    hits++;
                    if (snippet.length() == 0) {
                        int from = Math.max(0, at - 30);
                        int to = Math.min(body.length(), at + q.length() + 30);
                        snippet = body.substring(from, to).replace('\n', ' ');
                    }
                    at = body.indexOf(q, at + q.length());
                }
            }
            if (hits > 0) {
                String name = pg.optString("name", "");
                String shownTitle = name.length() > 0 ? name : Data.pageTitle(pid);
                if (Data.looksLikePath(shownTitle)) {
                    shownTitle = "…" + snippet + "…";
                }
                labels.add(shownTitle + "  (" + hits + ")");
                pageIds.add(pid);
                String title = titles.get(pid);
                banners.add(title == null ? "" : title);
                shown++;
            }
        }
        if (labels.isEmpty()) {
            labels.add("لا نتائج");
        }
    }

    static Map<String, String> menuTitles() {
        Map<String, String> out = new HashMap<>();
        try {
            JSONObject root = new JSONObject(new String(Data.readAssetBytes("pages2.json"), "UTF-8"));
            collectTitles(root.optJSONArray("menu"), out);
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void collectTitles(JSONArray arr, Map<String, String> out) {
        if (arr == null) {
            return;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject e = arr.optJSONObject(i);
            if (e == null) {
                continue;
            }
            String pg = e.optString("page", "");
            if (pg.length() > 0) {
                out.put(pg, e.optString("title", ""));
            }
            collectTitles(e.optJSONArray("children"), out);
        }
    }

    // ------------------------------------------------------------ new page

    static void addPageDialog(final Activity a) {
        final EditText input = new EditText(a);
        input.setHint("اسم الصفحة الجديدة");
        input.setTextDirection(View.TEXT_DIRECTION_RTL);
        int pad = Ui.dp(a, 16);
        input.setPadding(pad, pad, pad, pad);
        new ImgBuilder(a)
                .setTitle("إضافة صفحة جديدة")
                .setView(input)
                .setPositiveButton("إضافة", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String name = input.getText().toString().trim();
                        String id = name.length() == 0 ? null : Data.addPage(name);
                        if (id == null) {
                            Toast.makeText(a, "لم تتم الإضافة", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        Toast.makeText(a, "تمت إضافة الصفحة", Toast.LENGTH_SHORT).show();
                        Intent i = new Intent(a, PageActivity.class);
                        i.putExtra("page", id);
                        a.startActivity(i);
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private static void confirmDeletePage(final android.app.Activity a, final String pid) {
        new ImgBuilder(a)
                .setTitle("حذف الصفحة")
                .setMessage("تختفي الصفحة من القوائم. الأصل محفوظ ويمكن استرجاعه من نسخة احتياطية.")
                .setPositiveButton("حذف", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        final String pt = Data.pageTitle(pid);
                        Data.deletePage(pid);
                        Toast.makeText(a, "تم حذف الصفحة", Toast.LENGTH_SHORT).show();
                        if (!AdminFab.offerUndoAfterDelete(a, pt, null)) {
                            a.recreate();
                        }
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    static void addSectionDialog(final android.app.Activity a) {
        final android.widget.EditText e = new android.widget.EditText(a);
        e.setHint("اسم القسم");
        new ImgBuilder(a)
                .setTitle("قسم جديد")
                .setView(e)
                .setPositiveButton("إضافة", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        String name = e.getText().toString().trim();
                        if (name.length() == 0) {
                            return;
                        }
                        String id = Data.addSection(name);
                        Toast.makeText(a, id == null ? "لم تتم الإضافة" : "أُضيف القسم",
                                Toast.LENGTH_SHORT).show();
                        a.recreate();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }
}
