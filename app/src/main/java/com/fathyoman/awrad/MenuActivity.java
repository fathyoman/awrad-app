package com.fathyoman.awrad;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/** Home: full-screen photo, black top bar (drawer, settings, admin, exit),
 *  the two section buttons at the bottom, and a hand-rolled side drawer
 *  (icon + left-edge swipe) with the original section banners in order. */
public class MenuActivity extends Activity {
    private android.widget.ListView drawerList;

    private static final String HOME_BG = "img/home_photo.jpg";
    private static final String DRAWER_HEADER = "img/ggf_4.webp";
    private static final String DRAWER_BG = "img/efae76f6c3f2b985090afa1f50900af8.webp";
    private static final String BTN_ADIYA = "img/bbvff.webp";   // أدعية اليوم والليلة المصطفويه
    private static final String BTN_FIQH = "img/ccgf.webp";     // احكام فقهية
    private static final String SECTION_ADIYA = "m56";          // -> yakoder
    private static final String SECTION_FIQH = "m83";           // -> ahkamfkhya

    private FrameLayout root;
    private boolean fabShown;
    private View dim;
    private LinearLayout panel;
    private int panelWidth;
    private boolean open;
    private boolean dragging;
    private float downX;
    private float downY;
    private float startTx;
    // لوحة اليوم drawer on the opposite (right) edge (Fathy 29044757)
    private BoardView boardView;
    private FrameLayout boardStack;

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        // only under real memory pressure: UI_HIDDEN (20) fires on every trip to the background
        if (level == TRIM_MEMORY_RUNNING_CRITICAL || level >= TRIM_MEMORY_MODERATE) {
            ToolsActivity.release();
        }
    }
    /** Drawer rows shown only in admin (مشرف) mode; the pages stay in the file. */
    private static final String[] ADMIN_ONLY = {"awShowLibrary", "('ruqyah')", "('tawakul')", "('wajib')"};

    static final String[] DRAWER_HIDDEN = {
            // القرآن الكريم خارج الدرج (42836904)؛ صف الأدوات والصفحة نفسها باقيان — احذفه من هنا يعُد
            "القرآن الكريم",
            // المفكرة الروحانية خارج الدرج (42844089)؛ زر «المفكرة» السفلي (دفتر الملاحظات) كما هو
            "المفكرة الروحانية",
            "خواطر مترابطة", "الوسوم والفلاتر", "ترتيب الرئيسية", "بحث شامل",
            "ربط العادات", "النقاط والمستويات", "تحدي الأسبوع", "ملخصك كصورة", "إيقاعك الأفضل",
            "كلمة اليوم واختبار", "خريطة المصحف", "وضع الانشغال", "شارك أسبوعك",
            "خريطة الالتزام", "حلقة جماعية", "المراجعة الذكية", "دفتر الامتنان", "تاريخ الطلاسم", "بطاقة ورد اليوم",
            // entry points Fathy removed later (42521791/42522466/42531888/42532485/42533863); code and stored data stay
            "مزاج الروح", "القبلة الدقيقة", "ورد وقت الشغل", "عدّاد الختمة", "أذكار بعد الصلاة",
            "بحث متقدم", "برنامج الأوراد",
            // rows removed from the side menu; their pages and stored data stay
            "متابعة الصلوات", "الأهداف والتحديات",
            // Fathy 59925310: «أذكار حسب الحالة» left the right drawer for the home screen
            "أذكار حسب الحالة"};

    static String[][] visibleTools() {
        java.util.ArrayList<String[]> out = new java.util.ArrayList<String[]>();
        if (Data.isRestrictedCopy()) {
            // نسخة منقولة: من الأدوات يبقى الورد اليومي فقط (تعليمة فتحي)
            for (String[] t : TOOLS) {
                if ("sidebarGo('wird')".equals(t[1])) {
                    out.add(t);
                }
            }
            return out.toArray(new String[0][]);
        }
        for (String[] t : TOOLS) {
            // rows Fathy moved out of the drawer (35226041); the code stays so they can come back
            boolean gone = false;
            for (String h : DRAWER_HIDDEN) {
                if (h.equals(t[0])) {
                    gone = true;
                }
            }
            if (!gone && DevMode.isDevOnlyTool(t[0]) && !DevMode.DEV_MODE) {
                gone = true;
            }
            if (gone) {
                continue;
            }
            // all rows restored (Fathy 34570632/34571939/34572696)
            if (Data.adminSessionActive()) {
                out.add(t);
                continue;
            }
            boolean hide = false;
            for (String k : ADMIN_ONLY) {
                if (t[1].contains(k)) {
                    hide = true;
                    break;
                }
            }
            if (!hide) {
                out.add(t);
            }
        }
        return out.toArray(new String[0][]);
    }

    static final String[][] TOOLS = {
            {"القرآن الكريم", "sidebarGoEso('quran')"},
            {"وردي اليومي", "sidebarGo('wird')"},
            {"الأذكار والتسبيح", "sidebarGo('dhikr')"},
            {"المفكرة الروحانية", "awOpenTool('awShowJournal')"},
            {"حفظ القرآن", "awOpenTool('awHubHifz')"},
            {"مواعيد الصلاة واتجاه القبلة", "sidebarGo('plus');AWP.go('pray')"},
            {"برنامج الأوراد", "awOpenTool('awShowPlanner')"},
            {"مكتبة الأوراد", "awOpenTool('awShowLibrary')"},
            {"بحث متقدم", "awOpenTool('awOpenSearch')"},
            {"المفضلة", "awOpenTool('awShowFavorites')"},
            {"متابعة الصلوات", "awOpenTool('awShowSalahTrack')"},
            {"أذكار بعد الصلاة", "awOpenTool('awShowPostSalah')"},
            {"الأهداف والتحديات", "awOpenTool('awShowGoals')"},
            {"تاريخ الطلاسم", "awOpenTool('awShowTalismanHistory')"},
            {"عدّاد الختمة", "awOpenTool('awShowKhatma')"},
            {"ورد وقت الشغل", "awOpenTool('awShowWorkWird')"},
            {"القبلة الدقيقة", "awOpenTool('awShowQibla2')"},
            {"أذكار حسب الحالة", "awOpenTool('awHubDhikr')"},
            {"حلقة جماعية", "awOpenTool('awShowCircle')"},
            {"بطاقة ورد اليوم", "awOpenTool('awShowWirdCard')"},
            {"التقويم الهجري", "awOpenTool('awShowHijriCal')"},
            {"خريطة الالتزام", "awOpenTool('awShowHeatmap')"},
            {"مزاج الروح", "awOpenTool('awShowMood')"},
            {"دفتر الامتنان", "awOpenTool('awShowGratitude')"},
            {"المراجعة الذكية", "awOpenTool('awShowSRS')"},
            {"خواطر مترابطة", "awOpenTool('awShowLinks')"},
            {"الوسوم والفلاتر", "awOpenTool('awShowTags')"},
            {"ترتيب الرئيسية", "awOpenTool('awShowHomeArrange')"},
            {"بحث شامل", "openAwCmd2()"},
            {"ربط العادات", "awOpenTool('awShowStacking')"},
            {"النقاط والمستويات", "awOpenTool('awShowXP')"},
            {"تحدي الأسبوع", "awOpenTool('awShowChallenge')"},
            {"ملخصك كصورة", "awOpenTool('awShowWrapped')"},
            {"إيقاعك الأفضل", "awOpenTool('awShowRhythm')"},
            {"كلمة اليوم واختبار", "awOpenTool('awShowWord')"},
            {"خريطة المصحف", "awOpenTool('awShowMushafMap')"},
            {"خلوة الأربعين", "awOpenTool('awShowKhalwa')"},
            {"وضع الانشغال", "awOpenTool('awShowBusy')"},
            {"شارك أسبوعك", "awOpenTool('awShowShareWeek')"},
    };


    /** Builds the today-board only when it is first needed. Returns true if it was just built. */
    private boolean ensureBoard() {
        if (boardView != null) {
            return false;
        }
        boardView = new BoardView(this);
        boardStack.addView(boardView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return true;
    }
    private LinearLayout rightHost;
    private LinearLayout colored;
    // 2.03 (Fathy 84694885): the right drawer's rows kept in fields, so a supervisor action
    // rebuilds the list where it stands instead of recreating the screen (the left drawer
    // already works that way since 1.490).
    private JSONArray rightItems;
    private String[][] rightTools;
    private Object[][] rightNat;
    private android.widget.ListView rightList;
    private TextView tabTopics;
    private TextView tabBoard;
    private TextView infoFast;
    private TextView infoHijri;
    private TextView infoGreg;
    private TextView infoOcc;

    private static String greetingNow() {
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        if (h < 5) {
            return "طابت ليلتك";
        }
        if (h < 12) {
            return "صباح الخير";
        }
        if (h < 17) {
            return "طاب يومك";
        }
        return "مساء الخير";
    }

    /** Light header of the right drawer: greeting, Hijri and Gregorian date, next occasion. */
    private View infoBlock() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        b.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 14));
        b.setBackground(new DrawerArt(Ui.dp(this, 22)));
        infoHijri = Ui.text(this, "", 25f, Skin.c(0xFFEBD38C));
        infoHijri.setTypeface(Data.typeface(), Typeface.BOLD);
        infoHijri.setShadowLayer(Ui.dp(this, 3), 0, Ui.dp(this, 1), Skin.c(0x66000000));
        b.addView(infoHijri);
        infoGreg = Ui.text(this, "", 13f, Skin.c(0xFFD3E2D6));
        infoGreg.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 8));
        b.addView(infoGreg);
        View hl = new View(this);
        hl.setBackgroundColor(Skin.c(0x33EBD38C));
        b.addView(hl, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        infoFast = Ui.text(this, "", 12.5f, Skin.c(0xFFBFE3C8));
        infoFast.setTypeface(Data.typeface());
        infoFast.setPadding(0, Ui.dp(this, 8), 0, 0);
        b.addView(infoFast);
        LinearLayout occRow = new LinearLayout(this);
        occRow.setOrientation(LinearLayout.HORIZONTAL);
        occRow.setGravity(Gravity.CENTER_VERTICAL);
        occRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        occRow.setPadding(0, Ui.dp(this, 10), 0, 0);
        ImageView sp = new ImageView(this);
        sp.setImageResource(R.drawable.ic_dr_sparkle);
        sp.setColorFilter(Skin.c(0xFFEBD38C));
        LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18));
        splp.setMargins(0, 0, Ui.dp(this, 8), 0);
        occRow.addView(sp, splp);
        infoOcc = Ui.text(this, "", 13.5f, Skin.c(0xFFE3EBDD));
        infoOcc.setTypeface(Data.typeface());
        occRow.addView(infoOcc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        infoPill = Ui.text(this, "", 12.5f, Skin.c(0xFFF3DC9A));
        infoPill.setTypeface(Typeface.DEFAULT_BOLD);
        infoPill.setGravity(Gravity.CENTER);
        GradientDrawable pb = new GradientDrawable();
        pb.setCornerRadius(Ui.dp(this, 14));
        pb.setColor(Skin.c(0x33EBD38C));
        pb.setStroke(Ui.dp(this, 1), Skin.c(0x88EBD38C));
        infoPill.setBackground(pb);
        infoPill.setPadding(Ui.dp(this, 12), Ui.dp(this, 5), Ui.dp(this, 12), Ui.dp(this, 5));
        occRow.addView(infoPill);
        occRow.setTag("occ");
        b.addView(occRow);
        refreshInfo();
        FrameLayout w = new FrameLayout(this);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(this, 2), Ui.dp(this, 12), Ui.dp(this, 2), Ui.dp(this, 6));
        w.addView(b, lp);
        return w;
    }

    private TextView infoPill;

    private final Runnable infoTick = new Runnable() {
        @Override
        public void run() {
            refreshInfo();
            if (rightHost != null) {
                rightHost.postDelayed(this, 20000);
            }
        }
    };

    private void refreshInfo() {
        if (infoHijri == null) {
            return;
        }
        try {
            java.util.GregorianCalendar gc = new java.util.GregorianCalendar();
            double lat = Extras.cityLat();
            double lon = Extras.cityLon();
            double sr = PrayerTimes.hour(gc, lat, lon, "sunrise");
            double ss = PrayerTimes.hour(gc, lat, lon, "maghrib");
            double nowH = gc.get(java.util.Calendar.HOUR_OF_DAY) + gc.get(java.util.Calendar.MINUTE) / 60.0
                    + gc.get(java.util.Calendar.SECOND) / 3600.0;
            boolean afterSunset = !Double.isNaN(ss) && nowH >= ss;
            boolean night = afterSunset || (!Double.isNaN(sr) && nowH < sr);
            int wd = (gc.get(java.util.Calendar.DAY_OF_WEEK) - java.util.Calendar.SUNDAY + 7) % 7;
            int[] hj = Hijri.today();
            if (afterSunset) {
                // the night belongs to the next day; the Hijri day starts at sunset
                gc.add(java.util.Calendar.DAY_OF_MONTH, 1);
                wd = (wd + 1) % 7;
                hj = Hijri.of(gc.get(java.util.Calendar.YEAR), gc.get(java.util.Calendar.MONTH) + 1,
                        gc.get(java.util.Calendar.DAY_OF_MONTH));
            }
            infoHijri.setText(AwWidgets.ar2((night ? "ليلة " : "نهار ") + Hijri.WEEKDAYS[wd]
                    + "  " + hj[0] + " " + Hijri.MONTHS[hj[1] - 1]));
            infoGreg.setText(Hijri.gregorianLine());
            String fast = "";
            if (hj[0] >= 13 && hj[0] <= 15) {
                fast = "من الأيام البيض: يُستحب صيامها";
            } else if (wd == 1 || wd == 4) {
                fast = "يُستحب صيام يوم " + Hijri.WEEKDAYS[wd];
            }
            infoFast.setText(fast);
            infoFast.setVisibility(fast.length() > 0 ? View.VISIBLE : View.GONE);
            String occ = Hijri.occasionToday();
            String pill = "";
            if (occ.length() == 0) {
                occ = Hijri.nextOccasion();
                java.util.regex.Matcher mm = java.util.regex.Pattern.compile("^(.*?)\\s*\\((بعد[^)]*)\\)\\s*$").matcher(occ);
                if (mm.find()) {
                    occ = mm.group(1);
                    pill = mm.group(2);
                }
            } else {
                pill = "اليوم";
            }
            infoOcc.setText(occ);
            infoPill.setText(pill);
            infoPill.setVisibility(pill.length() > 0 ? View.VISIBLE : View.GONE);
            View orow = (View) infoOcc.getParent();
            orow.setVisibility(occ.length() > 0 ? View.VISIBLE : View.GONE);
        } catch (Throwable ignored) {
        }
    }
    private int leftWidth;
    private boolean boardOpen;
    private boolean draggingBoard;
    private float startTxB;

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        try { PrayerNotif.update(this); } catch (Throwable ignored) { }
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        DevMode.on(this);
        try {
            build();
            Reminders.maybeShowSummary(this);
            // lock-screen prayer notification is ON by default (Fathy 46864664): ask for the permission once
            if (android.os.Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED
                    && !getSharedPreferences("pralert", 0).getBoolean("asked", false)) {
                getSharedPreferences("pralert", 0).edit().putBoolean("asked", true).apply();
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 80);
            }
        } catch (Throwable e) {
            Data.saveCrash(e);
            showFallback(e);
        }
    }

    private void showFallback(Throwable e) {
        try {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackgroundColor(Skin.c(0xFF101820));
            int pad = Ui.dp(this, 18);
            box.setPadding(pad, pad, pad, pad);
            box.addView(Ui.text(this, "تعذر فتح القائمة", 20f, Ui.GOLD));
            TextView msg = Ui.text(this, String.valueOf(e), 12f, Ui.TEXT_LIGHT);
            msg.setTextIsSelectable(true);
            box.addView(msg);
            TextView retry = Ui.chip(this, "المحاولة مرة أخرى", Ui.CARD);
            retry.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    recreate();
                }
            });
            box.addView(retry);
            setContentView(box);
        } catch (Throwable ignored) {
        }
    }

    private void build() {
        Data.init(this);

        root = new FrameLayout(this);
        root.setBackgroundColor(Skin.c(0xFF000000));

        // content column: top bar, then the photo between the bar and the screen
        // bottom, with the two section buttons overlaid at the bottom of the photo
        // (framing of the original home screen).
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        column.addView(topBar(), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 84))); // Fathy 49258519: bar about 1.5x taller

        FrameLayout photoFrame = new FrameLayout(this);
        column.addView(photoFrame, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        final ImageView bg = new ImageView(this);
        bg.setScaleType(ImageView.ScaleType.FIT_XY);
        bg.setBackgroundColor(Ui.BG_DARK);
        // خلفية الرئيسية تُفك خارج الـUI thread حتى لا تتأخر الشاشة الأولى
        final android.os.Handler ui = new android.os.Handler(getMainLooper());
        Img.getAsync(this, HOME_BG, ui, new Img.Callback() {
            @Override
            public void on(Bitmap photo) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (photo != null) {
                    bg.setImageBitmap(photo);
                    return;
                }
                Data.log("home: " + HOME_BG + " unavailable, falling back to img/ghg.webp");
                Img.getAsync(MenuActivity.this, "img/ghg.webp", ui, new Img.Callback() {
                    @Override
                    public void on(Bitmap b) {
                        if (b != null) {
                            bg.setImageBitmap(b);
                        } else {
                            Data.log("home: no background image decodable, using solid color");
                        }
                    }
                });
            }
        });
        photoFrame.addView(bg, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        buttons.setGravity(Gravity.CENTER);
        if (Data.isRestrictedCopy()) {
            // نسخة منقولة لشخص آخر: الرئيسية تعرض الصناديق الخمسة التي حددها
            // فتحي فقط (الخاتمة، الأبجدية، الجوهرة، الذخيرة، الورد اليومي)
            addRestrictedBoxes(photoFrame);
        } else {
            // Fathy 59925310: «أدعية اليوم والليلة الموصطفوية» رجعت إلى القائمة اليسرى،
            // و«أذكار حسب الحالة» أخذت مكانها (زر أسفل اليمين).
            buttons.addView(pillButtonTool("أذكار حسب الحالة", R.drawable.ic_dr_beads, "awOpenTool('awHubDhikr')"));
            buttons.addView(pillButton("احكام فقهية", R.drawable.ic_bookmark, SECTION_FIQH));
            equalizePillFonts(photoFrame, "أذكار حسب الحالة", "احكام فقهية");
        }
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        blp.setMargins(Ui.dp(this, 6), 0, Ui.dp(this, 6), Ui.dp(this, 22));
        photoFrame.addView(buttons, blp);
        // the star button rides above the pills, which grow upward with big fonts
        final FrameLayout rootRef = root;
        final LinearLayout btnRef = buttons;
        buttons.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                try {
                    View fab = rootRef.findViewWithTag("starfab");
                    if (fab == null) return;
                    int[] pb = new int[2]; btnRef.getLocationInWindow(pb);
                    int[] pr = new int[2]; rootRef.getLocationInWindow(pr);
                    int want = rootRef.getHeight() - (pb[1] - pr[1]) + Ui.dp(MenuActivity.this, 8);
                    FrameLayout.LayoutParams fl = (FrameLayout.LayoutParams) fab.getLayoutParams();
                    if (Math.abs(fl.bottomMargin - want) > 2) { fl.bottomMargin = want; fab.setLayoutParams(fl); }
                } catch (Throwable ignored) { }
            }
        });

        // 1.423: which of the three menu looks to draw (Fathy picks one)
        String mstyle = getIntent() == null ? null : getIntent().getStringExtra("menu_style");
        if (mstyle != null && mstyle.length() > 0) {
            Banners.menuStyle = mstyle;
        }
        buildDrawer();

        toolsLayer = new FrameLayout(this);
        toolsLayer.setBackgroundColor(Skin.c(0xFF04140E));
        toolsLayer.setClickable(true);
        toolsLayer.setTranslationX(ToolsActivity.PARK_X);
        root.addView(toolsLayer, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        StarFab.attach(this, root);
        fabShown = Data.adminSessionActive();
        setContentView(root);
        root.postDelayed(new Runnable() {
            @Override
            public void run() {
                // the home screen stayed up: this launch counts as good
                getSharedPreferences("awrad", MODE_PRIVATE).edit().putBoolean("launching", false).apply();
            }
        }, 4000);
        // لا تجهيز مسبق للأدوات هنا: أول فتح للأدوات هو الذي يجهّزها
        Data.log("home ready: " + Data.childrenOf(null).length() + " sections");
        checkForUpdates();
        showChangelogIfNew();
        {
            final android.content.Context ac = getApplicationContext();
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final int got = Publish.sync(ac);
                    if (got > 0) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                Toast.makeText(MenuActivity.this, "تم تحديث المحتوى", Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                }
            }).start();
        }
    }

    /** Shows "what is new" once after each app update. */
    private void showChangelogIfNew() {
        try {
            int vc = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
            android.content.SharedPreferences p = getSharedPreferences("awrad", MODE_PRIVATE);
            int seen = p.getInt("seenVersionCode", 0);
            if (seen == 0) {
                p.edit().putInt("seenVersionCode", vc).apply();
                return;
            }
            if (vc > seen) {
                p.edit().putInt("seenVersionCode", vc).apply();
                String text = Data.readAsset("changelog.txt");
                new ImgBuilder(this)
                        .setTitle("ما الجديد")
                        .setMessage(text)
                        .setPositiveButton("حسناً", null)
                        .show();
            }
        } catch (Throwable ignored) {
        }
    }

    /** Silent update check on home launch (only when the admin pasted a token once).
     *  Offers a small in-app content pack first, then a full app update. */
    /** Tap on "نسخة جديدة جاهزة": install the APK the background job already downloaded. */
    private boolean installReadyIfAsked(Intent in) {
        if (in == null || !in.getBooleanExtra("installReady", false)) {
            return false;
        }
        in.removeExtra("installReady");
        java.io.File f = new java.io.File(getCacheDir(), "awrad-update.apk");
        if (f.isFile() && f.length() > 1000000) {
            Update.install(this, f);
            return true;
        }
        return false;
    }

    private void checkForUpdates() {
        if (installReadyIfAsked(getIntent())) {
            return;
        }
        checkForUpdates(getIntent() != null && getIntent().getBooleanExtra("updPrompt", false));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (installReadyIfAsked(intent)) {
            return;
        }
        if (intent != null && intent.getBooleanExtra("updPrompt", false)) {
            checkForUpdates(true);
        }
    }

    /** force = opened from the update notification: ignore an earlier "later". */
    private void checkForUpdates(final boolean force) {
        UpdateJob.schedule(this);
        askNarrLater();
        if (UpdateService.running) {
            return;
        }
        checkPublicUpdate(force);
        if (Update.token(this).length() == 0) {
            return;
        }
        Update.recordCheck(this, "جارٍ الفحص…");
        Update.listArtifacts(this, new Update.Artifacts() {
            @Override
            public void done(java.util.List<Update.Artifact> list, String error) {
                if (error != null || list == null) {
                    Update.recordCheck(MenuActivity.this, "تعذر الفحص: " + (error == null ? "" : error));
                    return;
                }
                if (isFinishing()) {
                    return;
                }
                Update.recordCheck(MenuActivity.this, Update.describe(MenuActivity.this, list,
                        Update.packBase(MenuActivity.this, list)));
                int baseRun = Update.packBase(MenuActivity.this, list);
                final Update.Artifact content = Update.newestContent(list, baseRun);
                final Update.Artifact apk = Update.newestApk(list);
                boolean newerContent = content != null
                        && content.version > Data.appliedContentVersion()
                        && (force || !Update.dismissed(MenuActivity.this, "content", content.version));
                boolean codeChanged = content != null && content.codeFor.contains(baseRun);
                boolean newerApk = false; // تحديثات الـAPK كلها من القناة العامة (app-latest) لكل الأجهزة
                if (newerApk && content != null && !codeChanged && content.runId == apk.runId) {
                    newerApk = false;
                }
                // the app code changed: a content-only update would apply and show nothing new,
                // so offer the full app instead (this was the "updated but nothing changed" bug)
                if (newerApk && codeChanged) {
                    newerContent = false;
                }
                // once per version: a "later" answer is remembered for that exact version
                if (newerContent) {
                    promptUpdate("تحديث محتوى جديد متاح (صغير). تحديثه الآن؟", content, false);
                } else if (newerApk) {
                    promptUpdate("يوجد إصدار جديد من التطبيق. تحديثه الآن؟", apk, true);
                }
            }
        });
    }

    /** هاتف بلا توكن: يفحص القناة العامة ويعرض نافذة تحديث (تنزيل قابل للاستئناف + تحقق بصمة + تثبيت). */
    private void checkPublicUpdate(final boolean force) {
        final android.content.Context ctx = getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final org.json.JSONObject pub = UpdatePub.fetchInfo(ctx);
                final int vc = Update.currentVersionCode(ctx);
                if (pub == null) {
                    Update.recordCheck(ctx, UpdatePub.lastErr.length() > 0 ? UpdatePub.lastErr : "تعذر فحص القناة العامة");
                    return;
                }
                final int pvc = pub.optInt("versionCode");
                Update.recordCheck(ctx, pvc > vc ? "توجد نسخة أحدث (" + pvc + ")" : "أنت على أحدث نسخة");
                if (pvc <= vc) {
                    return;
                }
                if (!force && Update.dismissed(ctx, "pubapk", pvc)) {
                    return;
                }
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing()) {
                            return;
                        }
                        long mb = Math.max(1, pub.optLong("size") / 1048576L);
                        boolean wifi = UpdateJob.onWifi(MenuActivity.this);
                        final boolean ready = UpdatePub.shaOk(
                                new java.io.File(getCacheDir(), "awrad-update.apk"), pub.optString("sha256"));
                        new ImgBuilder(MenuActivity.this)
                                .setMessage(ready ? "النسخة الجديدة (" + pvc + ") منزّلة على هاتفك وجاهزة. تثبيتها الآن؟"
                                        : wifi ? "يوجد إصدار جديد من التطبيق (" + mb + " م.ب). تحديثه الآن؟"
                                        : "يوجد إصدار جديد من التطبيق حجمه " + mb + " م.ب. أنت على بيانات الجوال، والتنزيل سيستهلك من باقتك. تنزّله الآن بالبيانات؟")
                                .setPositiveButton(ready ? "تثبيت" : "تحديث", new android.content.DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(android.content.DialogInterface d, int w) {
                                        if (ready) {
                                            Update.install(MenuActivity.this,
                                                    new java.io.File(getCacheDir(), "awrad-update.apk"));
                                        } else {
                                            downloadPublic(pub);
                                        }
                                    }
                                })
                                .setNegativeButton("لاحقًا", new android.content.DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(android.content.DialogInterface d, int w) {
                                        Update.dismiss(ctx, "pubapk", pvc);
                                    }
                                })
                                .show();
                    }
                });
            }
        }).start();
    }

    private void downloadPublic(final org.json.JSONObject pub) {
        final android.app.AlertDialog dlg = new ImgBuilder(this)
                .setMessage("جارٍ التنزيل…")
                .setCancelable(false)
                .setNegativeButton("إخفاء", null)
                .show();
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        final boolean[] done = new boolean[1];
        final UpdateDl.PollState poll = new UpdateDl.PollState();
        final android.content.Context ctx = getApplicationContext();
        h.post(new Runnable() {
            @Override
            public void run() {
                if (done[0]) {
                    return;
                }
                String line = UpdateDl.statusLine(ctx, poll);
                if (line != null) {
                    dlg.setMessage(line);
                }
                h.postDelayed(this, 700);
            }
        });
        new Thread(new Runnable() {
            @Override
            public void run() {
                java.io.File f = new java.io.File(ctx.getCacheDir(), "awrad-update.apk");
                boolean ready = UpdatePub.shaOk(f, pub.optString("sha256"));
                boolean bg = false;
                if (!ready) {
                    long id = UpdateDl.enqueue(ctx, pub);
                    if (id == -1) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                done[0] = true;
                                try {
                                    dlg.dismiss();
                                } catch (Throwable ignored) {
                                }
                                Toast.makeText(MenuActivity.this,
                                        "تعذر بدء التنزيل — تحقق من الشبكة وأعد المحاولة",
                                        Toast.LENGTH_LONG).show();
                            }
                        });
                        return;
                    }
                    for (int k = 0; k < 600; k++) {
                        if (UpdatePub.shaOk(f, pub.optString("sha256"))) {
                            ready = true;
                            break;
                        }
                        if (ctx.getSharedPreferences("awrad", 0).getLong("dm_dl_id", -1) == -1) {
                            break;
                        }
                        try {
                            Thread.sleep(1000);
                        } catch (InterruptedException ie) {
                            break;
                        }
                    }
                    ready = ready || UpdatePub.shaOk(f, pub.optString("sha256"));
                    bg = !ready && ctx.getSharedPreferences("awrad", 0).getLong("dm_dl_id", -1) != -1;
                }
                final boolean ok = ready;
                final boolean stillBg = bg;
                final String err = UpdatePub.lastErr;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        done[0] = true;
                        try {
                            dlg.dismiss();
                        } catch (Throwable ignored) {
                        }
                        if (ok) {
                            Update.install(MenuActivity.this, new java.io.File(getCacheDir(), "awrad-update.apk"));
                        } else if (stillBg) {
                            Toast.makeText(MenuActivity.this, "التنزيل مستمر في الخلفية — سنعلمك عند اكتماله",
                                    Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(MenuActivity.this, err.length() > 0 ? err
                                            : "تعذر التنزيل — تحقق من الشبكة وأعد المحاولة",
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        }).start();
    }

    /** New read-aloud audio waiting for the user's yes/no: re-scan quietly, then ask once. */
    private void askNarrLater() {
        final android.content.Context ctx = getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    NarrNew.scan(ctx);
                } catch (Throwable ignored) {
                }
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!isFinishing()) {
                            NarrNew.ask(MenuActivity.this);
                        }
                    }
                });
            }
        }).start();
    }

    private void promptUpdate(String msg, final Update.Artifact art, final boolean isApk) {
        new ImgBuilder(this)
                .setMessage(msg)
                .setPositiveButton("تحديث", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        UpdateService.start(MenuActivity.this, art, isApk);
                        android.widget.Toast.makeText(MenuActivity.this,
                                "بدأ التنزيل في الخلفية، تقدر تكمل استخدام التطبيق", android.widget.Toast.LENGTH_LONG).show();
                        if (android.os.Build.VERSION.SDK_INT >= 33
                                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 78);
                        }
                        startDlBar();
                    }
                })
                .setNegativeButton("لاحقًا", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        Update.dismiss(MenuActivity.this, isApk ? "apk" : "content",
                                isApk ? art.runId : art.version);
                    }
                })
                .show();
    }

    private int g13(int n) { return Math.round(Ui.dp(this, n) * 1.13f); }

    private View topBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bar.setBackground(Skin.res(this, R.drawable.h_tbar));
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(g13(8), g13(4), g13(8), g13(4));

        ImageView burger = iconButton(R.drawable.ic_menu);
        burger.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleDrawer();
            }
        });
        burger.setContentDescription("القائمة");
        bar.addView(burger);

        TextView label = Ui.text(this, "القائمة", 27f, 0xFFF5F0E1);
        label.setSingleLine(true);
        label.setIncludeFontPadding(false);
        label.setTypeface(Data.typeface(), android.graphics.Typeface.BOLD);
                label.setPadding(g13(8), 0, 0, 0);
        bar.addView(label);

        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        // Obvious entry to the today board: a gold chip, opens the right drawer
        LinearLayout board = new LinearLayout(this);
        board.setOrientation(LinearLayout.HORIZONTAL);
        board.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable chipBg = new GradientDrawable();
        chipBg.setCornerRadius(g13(18));
        chipBg.setColor(Skin.c(0x33E0B84A));
        chipBg.setStroke(g13(1), 0xFFFFFFFF);
        board.setBackgroundResource(R.drawable.h_tring);
        ImageView boardIc = new ImageView(this);
        boardIc.setImageResource(R.drawable.ic_board);
        boardIc.setColorFilter(0xFFFFFFFF);
        board.addView(boardIc, new LinearLayout.LayoutParams(g13(24), g13(24)));
        board.setGravity(Gravity.CENTER);
        board.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!boardOpen) {
                    showRightTab(false);
                }
                toggleBoard();
            }
        });
        LinearLayout.LayoutParams chlp = new LinearLayout.LayoutParams(
                g13(48), g13(48));
        chlp.gravity = Gravity.CENTER_VERTICAL;
        chlp.setMargins(g13(4), 0, g13(4), 0);
        // grid chip removed (Fathy 36241114): the board opens by swiping from the right edge
        // second spacer: the chip sits in the middle of the free space, not hard against the icons

        ImageView admin = iconButton(R.drawable.ic_lock);
        admin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                askPassword();
            }
        });
        LinearLayout.LayoutParams adlp = new LinearLayout.LayoutParams(g13(48), g13(48));
        adlp.gravity = Gravity.CENTER_VERTICAL;
        adlp.setMargins(0, 0, g13(10), 0);
        bar.addView(admin, adlp);

        // فتحي: زر جنب القفل يفتح القايمة اللي في اليمين (نفس لوحة اليمين، على تبويب القائمة)
        ImageView rightList = iconButton(R.drawable.ic_board);
        rightList.setContentDescription("القائمة اليمنى");
        rightList.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!boardOpen) {
                    showRightTab(false);
                }
                toggleBoard();
            }
        });
        LinearLayout.LayoutParams rllp = new LinearLayout.LayoutParams(g13(48), g13(48));
        rllp.gravity = Gravity.CENTER_VERTICAL;
        rllp.setMargins(0, 0, g13(6), 0);
        bar.addView(rightList, rllp);

        // Fathy 42887825/42888458: bigger, bold, truly centered inside the pill
        TextView exit = Ui.textImg(this, "خروج", 23.5f, 0xFFFFFFFF);
        exit.setTypeface(Data.typeface(), android.graphics.Typeface.BOLD);
        exit.setGravity(Gravity.CENTER);
        exit.setIncludeFontPadding(false);
        exit.setPadding(g13(16), 0, g13(16), 0);
        GradientDrawable exBg = new GradientDrawable();
        exit.setBackgroundResource(R.drawable.h_tpill);
        exit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishAffinity();
            }
        });
        LinearLayout.LayoutParams exlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, g13(48));
        exlp.gravity = Gravity.CENTER_VERTICAL;
        exlp.setMargins(g13(4), 0, g13(10), 0);
        bar.addView(exit, exlp);
        return bar;
    }

    private ImageView iconButton(int res) {
        ImageView v = new ImageView(this);
        v.setImageResource(res);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int p = g13(9);
        v.setPadding(p, p, p, p);
        v.setColorFilter(0xFFF5F0E1);
        v.setBackgroundResource(R.drawable.h_tring);
        LinearLayout.LayoutParams ilp2 = new LinearLayout.LayoutParams(g13(48), g13(48));
        ilp2.setMargins(g13(4), 0, g13(4), 0);
        v.setLayoutParams(ilp2);
        return v;
    }

    /** Home of a transferred copy: the five boxes Fathy picked, nothing else. */
    private void addRestrictedBoxes(FrameLayout photoFrame) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        String[] ids = {"m20", "m18", "m15", "m16"};
        for (String rid : ids) {
            final JSONObject node = Data.menuNode(rid);
            if (node == null) {
                continue;
            }
            col.addView(Banners.row(this, node, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openEntry(node);
                }
            }));
        }
        col.addView(restrictedWirdBox());
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(Gravity.CENTER);
        wrap.addView(col, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.addView(wrap, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        photoFrame.addView(sv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** The fifth restricted box: «الورد اليومي», same plank look, opens the wird tool. */
    private View restrictedWirdBox() {
        int sh = getResources().getDisplayMetrics().heightPixels;
        int rowH = Math.max(Ui.dp(this, 40), (int) (sh * 0.072f));
        int gap = Math.max(Ui.dp(this, 1), (int) (sh * 0.0028f));
        FrameLayout row = new FrameLayout(this);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, rowH);
        lp.setMargins(0, gap, 0, gap);
        row.setLayoutParams(lp);
        View plank = new View(this);
        Bitmap pat = Img.get(this, "img/efae76f6c3f2b985090afa1f50900af8.webp");
        if (pat != null) {
            BitmapDrawable pd = new BitmapDrawable(getResources(), pat);
            pd.setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            plank.setBackground(pd);
        } else {
            plank.setBackgroundColor(Skin.c(0xFF1B3A2A));
        }
        row.addView(plank, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        TextView tv = new TextView(this);
        tv.setText("الورد اليومي");
        tv.setTextColor(Banners.letterColor());
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        tv.setTypeface(Data.typeface(), Typeface.BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setTextDirection(View.TEXT_DIRECTION_RTL);
        row.addView(tv, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openToolInline("sidebarGo('wird')");
            }
        });
        return row;
    }

    private View pillButton(String title, int icon, final String sectionId) {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(Skin.res(this, R.drawable.h_pill));
        ImageView ic = new ImageView(this);
        ic.setImageResource(icon);
        ic.setColorFilter(0xFFE4C76B);
        ic.setBackground(Skin.res(this, R.drawable.h_ring));
        int p = g13(11);
        ic.setPadding(p, p, p, p);
        pill.addView(ic, new LinearLayout.LayoutParams(g13(52), g13(52)));
        // the label is a cached picture drawn from the string: identical at any system font size;
        // 1.388: shrinks to two lines at most so narrow screens never clip it
        LabelView t = new LabelView(this, title, 16.5f, 0xFFF5F0E1, true, 2);
        t.setContentDescription(title);
        pill.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        // fixed equal height for both home pills (1.388): same size whatever the text length
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, g13(60), 1f);
        pill.setMinimumWidth(0);
        pill.setPadding(g13(10), g13(6), g13(10), g13(6));
        lp.setMargins(g13(5), 0, g13(5), 0);
        pill.setLayoutParams(lp);
        pill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSection(sectionId);
            }
        });
        return pill;
    }

    /** A home pill that runs a tools action instead of opening a menu section. */
    private View pillButtonTool(String title, int icon, final String js) {
        View v = pillButton(title, icon, null);
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                openToolInline(js);
            }
        });
        return v;
    }

    /** 1.388: بعد أول قياس يُفرض على الزرّين أصغر حجم خط وصل إليه أيٌّ منهما، فيتساويان تمامًا. */
    private static void equalizePillFonts(final View root, final String label1, final String label2) {
        root.post(new Runnable() {
            @Override
            public void run() {
                LabelView a = findLabel(root, label1);
                LabelView b = findLabel(root, label2);
                if (a == null || b == null) {
                    return;
                }
                float sa = a.getEffSize(), sb = b.getEffSize();
                if (sa <= 0 || sb <= 0) {
                    return;
                }
                float m = Math.min(sa, sb);
                a.setSizeDp(m);
                b.setSizeDp(m);
            }
        });
    }

    private static LabelView findLabel(View v, String label) {
        if (v instanceof LabelView && label.contentEquals(((LabelView) v).getLabel())) {
            return (LabelView) v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                LabelView f = findLabel(g.getChildAt(i), label);
                if (f != null) {
                    return f;
                }
            }
        }
        return null;
    }

    private View homeButton(String banner, final String sectionId) {
        ImageView iv = new ImageView(this);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Bitmap b = Img.get(this, banner);
        if (b != null) {
            iv.setImageBitmap(b);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        iv.setLayoutParams(lp);
        iv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSection(sectionId);
            }
        });
        return iv;
    }

    // ------------------------------------------------------------ drawer

    private void buildDrawer() {
        panelWidth = getResources().getDisplayMetrics().widthPixels * 4 / 5;
        leftWidth = getResources().getDisplayMetrics().widthPixels * 72 / 100;

        dim = new View(this);
        dim.setBackgroundColor(Skin.c(0x99000000));
        dim.setVisibility(View.GONE);
        dim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeDrawer();
                closeBoard();
            }
        });
        root.addView(dim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Drawer rebuilt in the style Fathy picked (29071348/29071572): flat
        // dark panel, compact header with close X, section caption, tinted
        // rounded rows, fixed bottom actions.
        colored = null;
        colored = new LinearLayout(this);
        colored.setOrientation(LinearLayout.VERTICAL);
        colored.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if (ThemeMenu.on()) {
            colored.setBackground(Skin.bg(this));
        } else {
            colored.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Skin.c(0xFF0B3A2D), Skin.c(0xFF072A20), Skin.c(0xFF04170F)}));
        }

        // ---- header: circle search icon + title/sub on the right, X on the left
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        head.setPadding(Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 10));

        ImageView lens = new ImageView(this);
        lens.setImageResource(R.drawable.ic_search);
        lens.setColorFilter(Ui.GOLD);
        lens.setScaleType(ImageView.ScaleType.CENTER);
        GradientDrawable lensBg = new GradientDrawable();
        lensBg.setShape(GradientDrawable.OVAL);
        lensBg.setColor(Skin.c(0xFF0F2A1E));
        lensBg.setStroke(Ui.dp(this, 1), Skin.c(0x66E0B84A));
        lens.setBackground(lensBg);
        lens.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeBoard();
                StarFab.globalSearch(MenuActivity.this);
            }
        });
        head.addView(lens, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = Ui.text(this, "القائمة الجانبية", 18f, Ui.TEXT_LIGHT);
        t1.setTypeface(Data.typeface(), Typeface.BOLD);
        titles.addView(t1);
        TextView t2 = Ui.text(this, "تنقل سريع وإدارة الأوراد", 12.5f, Skin.c(0xFFA9BFAE));
        t2.setTypeface(Data.typeface());
        titles.addView(t2);
        LinearLayout.LayoutParams ttlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ttlp.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        head.addView(titles, ttlp);

        ImageView close = new ImageView(this);
        close.setImageResource(R.drawable.ic_close);
        close.setColorFilter(Ui.TEXT_LIGHT);
        close.setScaleType(ImageView.ScaleType.CENTER);
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setCornerRadius(Ui.dp(this, 14));
        closeBg.setColor(Skin.c(0xFF123124));
        close.setBackground(closeBg);
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeBoard();
            }
        });
        head.addView(close, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        // header (search, title, X) removed from the right drawer (Fathy 33516464)

        View hair = new View(this);
        hair.setBackgroundColor(Skin.c(0x14FFFFFF));

        TextView caption = Ui.text(this, "التنقل", 13f, Skin.c(0xFFA9BFAE));
        caption.setTypeface(Data.typeface(), Typeface.BOLD);
        caption.setPadding(Ui.dp(this, 18), Ui.dp(this, 10), Ui.dp(this, 18), Ui.dp(this, 2));

        // ---- tinted rows: recycled ListView (only the visible rows are ever built)
        // topics that also sit in the left drawer are removed here (Fathy 33124138)
        rightItems = rightRowItems();
        rightTools = visibleTools();
        rightNat = nativeRows();
        android.widget.ListView rowsList = new android.widget.ListView(this);
        rightList = rowsList;
        rowsList.setDivider(null);
        rowsList.setDividerHeight(0);
        rowsList.setSelector(new android.graphics.drawable.ColorDrawable(Skin.c(0x00000000)));
        rowsList.setClipToPadding(false);
        final int fin = ThemeMenu.on() ? ThemeMenu.frameInset(this) : 0;
        rowsList.setPadding(Ui.dp(this, 14) + fin, Ui.dp(this, 0), Ui.dp(this, 14) + fin, Ui.dp(this, 4));
        rowsList.setVerticalScrollBarEnabled(false);
        rowsList.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if (ThemeMenu.on()) {
            rowsList.addHeaderView(ThemeMenu.header(this), null, false);
        }
        rowsList.addHeaderView(infoBlock(), null, false);
        rowsList.setAdapter(new android.widget.BaseAdapter() {
            @Override
            public int getCount() {
                return rightNat.length + rightTools.length + rightItems.length();
            }

            @Override
            public Object getItem(int p) {
                if (p < rightNat.length) {
                    return null;
                }
                p -= rightNat.length;
                return p < rightTools.length ? null
                        : rightItems.optJSONObject(p - rightTools.length);
            }

            @Override
            public long getItemId(int p) {
                return p;
            }

            @Override
            public View getView(int p, View convert, ViewGroup parent) {
                final boolean isNat = p < rightNat.length;
                final int p0 = p;
                rowPos = p0;
                if (!isNat) {
                    p -= rightNat.length;
                }
                final boolean tool = !isNat && p < rightTools.length;
                final JSONObject item = (isNat || tool) ? null
                        : rightItems.optJSONObject(p - rightTools.length);
                FrameLayout cell;
                if (convert instanceof FrameLayout) {
                    cell = (FrameLayout) convert;
                } else {
                    cell = new FrameLayout(MenuActivity.this);
                    cell.setLayoutParams(new android.widget.AbsListView.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(MenuActivity.this, 76)));
                    LinearLayout row = (LinearLayout) drawerRow(new JSONObject(), 0);
                    FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(MenuActivity.this, 66));
                    rp.setMargins(0, Ui.dp(MenuActivity.this, 6), 0, Ui.dp(MenuActivity.this, 6));
                    cell.addView(row, rp);
                }
                LinearLayout row = (LinearLayout) cell.getChildAt(0);
                if (isNat) {
                    drawerBindNative(row, rightNat[p0], p0);
                } else if (tool) {
                    drawerBindTool(row, rightTools[p], p);
                } else {
                    drawerBind(row, item, p);
                }
                return cell;
            }
        });
        colored.addView(rowsList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- fixed bottom actions
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bottom.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 14));
        View hair2 = new View(this);
        hair2.setBackgroundColor(Skin.c(0x14FFFFFF));
        bottom.addView(hair2, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));

        if (Data.adminSessionActive()) {
            LinearLayout add = bigDrawerButton("إضافة ورد جديد", R.drawable.ic_plus, Skin.c(0xFF2E9E6B), Skin.c(0xFF06231A));
            add.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    closeBoard();
                    StarFab.addPageDialog(MenuActivity.this);
                }
            });
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48));
            alp.setMargins(0, Ui.dp(this, 10), 0, 0);
            bottom.addView(add, alp);
            LinearLayout addSec = bigDrawerButton("إضافة قسم جديد", R.drawable.ic_add_page, Skin.c(0xFF2A8A7A), Skin.c(0xFF05201B));
            addSec.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    closeBoard();
                    StarFab.addSectionDialog(MenuActivity.this);
                }
            });
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48));
            slp.setMargins(0, Ui.dp(this, 10), 0, 0);
            bottom.addView(addSec, slp);
        }

        LinearLayout personal = new LinearLayout(this);
        personal.setOrientation(LinearLayout.HORIZONTAL);
        personal.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout nb = smallDrawerButton("المفكرة", R.drawable.ic_edit);
        nb.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeBoard();
                startActivity(new Intent(MenuActivity.this, NotebookActivity.class));
                Theme.enter(MenuActivity.this);
            }
        });
        GradientDrawable nbBg = new GradientDrawable();
        nbBg.setCornerRadius(Ui.dp(this, 26));
        nbBg.setColor(Skin.c(0x14E4C76B));
        nbBg.setStroke(Ui.dp(this, 1), Skin.c(0xCCE4C76B));
        nb.setBackground(nbBg);
        LinearLayout.LayoutParams nblp = new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1f);
        nblp.setMargins(0, 0, Ui.dp(this, 5), 0);
        personal.addView(nb, nblp);
        // Fathy 42856046: «بحث» pinned in the fixed bottom bar
        LinearLayout srch = smallDrawerButton("بحث", R.drawable.ic_dr_search);
        srch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeBoard();
                StarFab.globalSearch(MenuActivity.this);
            }
        });
        GradientDrawable srchBg = new GradientDrawable();
        srchBg.setCornerRadius(Ui.dp(this, 26));
        srchBg.setColor(Skin.c(0x14E4C76B));
        srchBg.setStroke(Ui.dp(this, 1), Skin.c(0xCCE4C76B));
        srch.setBackground(srchBg);
        LinearLayout.LayoutParams srchlp = new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1f);
        srchlp.setMargins(Ui.dp(this, 5), 0, Ui.dp(this, 5), 0);
        personal.addView(srch, srchlp);
        LinearLayout st = smallDrawerButton("الإعدادات", R.drawable.ic_gear);
        st.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeBoard();
                startActivity(new Intent(MenuActivity.this, SettingsActivity.class));
                Theme.enter(MenuActivity.this);
            }
        });
        GradientDrawable stBg = new GradientDrawable();
        stBg.setCornerRadius(Ui.dp(this, 26));
        stBg.setColor(Skin.c(0x14E4C76B));
        stBg.setStroke(Ui.dp(this, 1), Skin.c(0xCCE4C76B));
        st.setBackground(stBg);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1f);
        stlp.setMargins(Ui.dp(this, 5), 0, 0, 0);
        personal.addView(st, stlp);
        LinearLayout.LayoutParams perp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        perp.setMargins(0, Ui.dp(this, 10), 0, 0);
        bottom.addView(personal, perp);

        // «تنزيل الملحقات» (Fathy 46510183): زر كبير تحت الأزرار الثلاثة، يحمّل كل الصوتيات والكتب
        LinearLayout dlAll = new LinearLayout(this);
        dlAll.setOrientation(LinearLayout.HORIZONTAL);
        dlAll.setGravity(Gravity.CENTER);
        dlAll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable dlBg = new GradientDrawable();
        dlBg.setCornerRadius(Ui.dp(this, 28));
        dlBg.setColor(Skin.c(0xFF1F6B4F));
        dlBg.setStroke(Ui.dp(this, 1), Skin.c(0xCCE4C76B));
        dlAll.setBackground(dlBg);
        ImageView dlIc = new ImageView(this);
        dlIc.setImageResource(R.drawable.ic_scroll_down);
        dlIc.setColorFilter(Skin.c(0xFFF3E2A8));
        dlAll.addView(dlIc, new LinearLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26)));
        TextView dlTx = Ui.textImg(this, "تنزيل الملحقات", 18f, Skin.c(0xFFFFFFFF));
        dlTx.setContentDescription("تنزيل الملحقات");
        LinearLayout.LayoutParams dlTl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlTl.setMargins(Ui.dp(this, 10), 0, 0, 0);
        dlAll.addView(dlTx, dlTl);
        dlAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlAllTap();
            }
        });
        LinearLayout.LayoutParams dlLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 58));
        dlLp.setMargins(0, Ui.dp(this, 10), 0, 0);
        if (ThemeMenu.on()) {
            ThemeMenu.styleBottom(this, personal, nb, srch, st, dlAll, dlIc, dlTx, hair2);
            bottom.setPadding(Ui.dp(this, 14) + fin, Ui.dp(this, 8), Ui.dp(this, 14) + fin, Ui.dp(this, 14) + fin);
        }
        if (Skin.rich() == 3) {
            LinearLayout hr = new LinearLayout(this);
            hr.setOrientation(LinearLayout.HORIZONTAL);
            hr.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            hr.setGravity(Gravity.CENTER_VERTICAL);
            hr.addView(dlAll, new LinearLayout.LayoutParams(0, Ui.dp(this, 58), 1f));
            LinearLayout.LayoutParams slp3 = new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52));
            slp3.setMargins(Ui.dp(this, 8), 0, 0, 0);
            hr.addView(new ThemeMenu.Seal(this), slp3);
            bottom.addView(hr, dlLp);
        } else {
            bottom.addView(dlAll, dlLp);
        }

        LinearLayout fetch = bigDrawerButton("تحميل الأوراد المطلوبة", R.drawable.ic_scroll_down,
                Skin.c(0xFFB26A1B), Skin.c(0xFF2A1400));
        fetch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeBoard();
                if (Update.token(MenuActivity.this).length() == 0) {
                    Toast.makeText(MenuActivity.this,
                            "كل الأوراد محفوظة داخل التطبيق وتعمل دون إنترنت",
                            Toast.LENGTH_LONG).show();
                } else {
                    checkForUpdates();
                }
            }
        });
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48));
        flp.setMargins(0, Ui.dp(this, 10), 0, 0);
        // «تحميل الأوراد المطلوبة» removed from the drawer (Fathy 34396153); logic kept above, unused

        LinearLayout pair = new LinearLayout(this);
        pair.setOrientation(LinearLayout.HORIZONTAL);
        pair.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout settings = smallDrawerButton("الإعدادات", R.drawable.ic_gear);
        settings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeBoard();
                startActivity(new Intent(MenuActivity.this, SettingsActivity.class));
                Theme.enter(MenuActivity.this);
            }
        });
        // settings now lives only in the top bar (Fathy 34397062)
        LinearLayout log = smallDrawerButton("السجل", R.drawable.ic_history);
        log.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeBoard();
                startActivity(new Intent(MenuActivity.this, LogActivity.class));
            }
        });
        if (Data.adminSessionActive()) {
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f);
            pair.addView(log, llp);
        }
        LinearLayout.LayoutParams plp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp2.setMargins(0, Ui.dp(this, 10), 0, 0);
        if (Data.adminSessionActive()) {
            bottom.addView(pair, plp2);
        }
        colored.addView(bottom);

        buildLeftPlanks();

        // Right drawer: tabs (topics list / today board) over one stack.
        rightHost = new LinearLayout(this);
        rightHost.setOrientation(LinearLayout.VERTICAL);
        rightHost.setBackgroundColor(Skin.c(0xFF04140E));
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        tabs.setBackgroundColor(Skin.c(0xFF030E09));
        tabs.setVisibility(View.GONE); // the heavy board tab is gone: its info lives at the top of the list
        tabTopics = tabButton("التنقل", true);
        tabBoard = tabButton("القائمة", false);
        tabTopics.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showRightTab(false);
            }
        });
        tabBoard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showRightTab(true);
            }
        });
        tabs.addView(tabTopics, new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f));
        tabs.addView(tabBoard, new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f));
        rightHost.addView(tabs);
        FrameLayout stack = new FrameLayout(this);
        stack.addView(colored, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        boardStack = stack; // today board is built lazily on first use (fast launch / open)
        rightHost.addView(stack, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(panelWidth,
                FrameLayout.LayoutParams.MATCH_PARENT);
        rlp.gravity = Gravity.RIGHT;
        root.addView(rightHost, rlp);
        rightHost.setTranslationX(panelWidth);



    }

    static final int[] ROW_TINTS = {
            Skin.c(0xFF1B3A2A), Skin.c(0xFF1F4433), Skin.c(0xFF17382E), Skin.c(0xFF214A3A), Skin.c(0xFF1A3F36),
            Skin.c(0xFF244B35), Skin.c(0xFF153A30), Skin.c(0xFF1E4538), Skin.c(0xFF1B4032), Skin.c(0xFF20483A)};
    static final int[] ROW_ACCENTS = {
            Skin.c(0xFFE0B84A), Skin.c(0xFFD9CFA8), Skin.c(0xFF9FD8B8), Skin.c(0xFFE0B84A), Skin.c(0xFFBFE3CF),
            Skin.c(0xFFD9CFA8), Skin.c(0xFF8FD0AE), Skin.c(0xFFE0B84A), Skin.c(0xFFC9DDB5), Skin.c(0xFFEBD58A)};
    // Fathy 42837785: every drawer icon in the ic_dr_quran style (gold outline on rounded square)
    private static final int[] ROW_ICONS = {
            R.drawable.ic_dr_book, R.drawable.ic_dr_sparkle, R.drawable.ic_dr_grid,
            R.drawable.ic_dr_calendar, R.drawable.ic_dr_headphones, R.drawable.ic_dr_beads,
            R.drawable.ic_dr_bulb, R.drawable.ic_dr_search, R.drawable.ic_dr_bookmark,
            R.drawable.ic_dr_gear};

    /** One tinted rounded row: label on the right, colored icon at its side. */
    private int rowPos;

    private View drawerRow(final JSONObject item, int index) {
        final int tint = ROW_TINTS[index % ROW_TINTS.length];
        final int accent = ROW_ACCENTS[index % ROW_ACCENTS.length];

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Ui.dp(this, 14));
        bg.setColor(tint);
        row.setBackground(bg);
        row.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 12), 0);

        String title = Data.entryTitle(item, index);
        TextView t = Ui.text(this, title, 16f, Skin.c(0xFFF5F0E1));
        t.setTypeface(Data.typeface());
        t.setSingleLine(true);
        t.setTag("t");

        // batch-e3 (Fathy): icon on the LEFT (last child in RTL), label centered and filling
        ImageView ic = new ImageView(this);
        ic.setImageResource(ROW_ICONS[index % ROW_ICONS.length]);
        ic.setColorFilter(accent);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38));
        ilp.setMargins(0, 0, Ui.dp(this, 12), 0);
        ic.setTag("i");
        t.setGravity(Gravity.CENTER);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView chev = new ImageView(this);
        chev.setImageResource(R.drawable.ic_dr_chev);
        chev.setTag("c");
        chev.setVisibility(View.GONE);
        row.addView(chev, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        // 1.493 (Fathy): supervisor-only delete button on the row itself
        ImageView del = new ImageView(this);
        del.setImageResource(R.drawable.ic_close);
        del.setColorFilter(Skin.c(0xFFE06C6C));
        del.setTag("x");
        del.setVisibility(View.GONE);
        del.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26));
        dlp.setMargins(0, 0, Ui.dp(this, 6), 0);
        row.addView(del, dlp);
        row.addView(ic, ilp);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 66));
        lp.setMargins(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        row.setLayoutParams(lp);

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeDrawer();
                openEntry(item);
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (Data.adminSessionActive()) {
                    AdminFab.entryMenu(MenuActivity.this, null, item, null);
                }
                return true;
            }
        });
        return row;
    }

    /** Luxe drawer row: glass card, gold hairline, gold icon in a rounded square. Mushaf = light card, search = field. */
    private void styleDrawerRow(LinearLayout row, Object[] n) {
        styleDrawerRow(row, n, null);
    }

    private void styleDrawerRow(LinearLayout row, Object[] n, String lookKey) {
        int kind = 0; // 0 normal, 1 search, 2 mushaf
        if (n != null) {
            int k = (Integer) n[2];
            kind = k == 0 ? 1 : (k == 7 ? 2 : 0);
        }
        // supervisor per-box look (Fathy via parent): saved scale + color; default boxes grew a touch
        final float rs = lookKey == null ? 1f : Data.rowScale(lookKey);
        final int cc = lookKey == null ? 0 : Data.rowColor(lookKey);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Ui.dp(this, 18));
        TextView t = (TextView) row.findViewWithTag("t");
        ImageView ic = (ImageView) row.findViewWithTag("i");
        GradientDrawable sq = new GradientDrawable();
        sq.setCornerRadius(Ui.dp(this, 12));
        int p8 = Ui.dp(this, 8);
        ic.setPadding(p8, p8, p8, p8);
        if (kind == 2) {
            bg.setColor(cc != 0 ? cc : Skin.cardTop(0xFF16382C));
            bg.setStroke(Ui.dp(this, 1), Skin.edge(0x66D4B45A));
            sq.setCornerRadius(Ui.dp(this, 12));
            sq.setColor(Skin.cardBottom(0xFF0C241B));
            sq.setStroke(Ui.dp(this, 1), Skin.accent(0xFFD4B45A));
            ic.setBackground(sq);
            ic.setColorFilter(Skin.accent(0xFFD4B45A));
            android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder("المصحف\nتابع قراءتك من حيث توقفت");
            sb.setSpan(new android.text.style.RelativeSizeSpan(1.2f), 0, 6, 0);
            sb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, 6, 0);
            sb.setSpan(new android.text.style.RelativeSizeSpan(0.78f), 7, sb.length(), 0);
            sb.setSpan(new android.text.style.ForegroundColorSpan(Skin.dim(0xFFB9D6C4)), 7, sb.length(), 0);
            t.setSingleLine(false);
            t.setMaxLines(2);
            t.setGravity(Gravity.CENTER); // batch-e3
            t.setIncludeFontPadding(false);
            t.setLineSpacing(Ui.dp(this, 3), 1f);
            t.setText(sb);
            t.setTextColor(Skin.text(0xFFF5F0E1));
            t.setTextSize(15f * rs);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) ic.getLayoutParams();
            lp.width = Ui.dp(this, Math.round(37 * rs));
            lp.height = Ui.dp(this, Math.round(37 * rs));
            ic.setLayoutParams(lp);
            row.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        } else {
            // كل الصفوف مثل بطاقة المصحف (فتحي 42977880/42978312): بطاقة بيضاء بنفس المقاس والنص الداكن والبلاطة نفسها
            bg.setColor(cc != 0 ? cc : Skin.cardTop(0xFF16382C));
            bg.setStroke(Ui.dp(this, 1), Skin.edge(0x66D4B45A));
            sq.setColor(Skin.cardBottom(0xFF0C241B));
            sq.setStroke(Ui.dp(this, 1), Skin.accent(0xFFD4B45A));
            ic.setBackground(sq);
            ic.setColorFilter(Skin.accent(0xFFD4B45A));
            t.setSingleLine(true);
            t.setGravity(Gravity.CENTER); // batch-e3: label fills the box, centered
            t.setTextColor(Skin.text(0xFFF5F0E1));
            t.setTextSize(18f * rs); // batch-e3: larger label; supervisor scale multiplies
            t.setTypeface(Data.typeface(), android.graphics.Typeface.BOLD);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) ic.getLayoutParams();
            lp.width = Ui.dp(this, Math.round(37 * rs));
            lp.height = Ui.dp(this, Math.round(37 * rs));
            ic.setLayoutParams(lp);
            row.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        }
        View chv = row.findViewWithTag("c");
        if (chv != null) {
            chv.setVisibility(kind == 2 ? View.VISIBLE : View.GONE);
            ((ImageView) chv).setColorFilter(Skin.text(0xFFF5F0E1));
        }
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            row.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x33FFFFFF), bg, null));
        } else {
            row.setBackground(bg);
        }
        FrameLayout.LayoutParams rp = (FrameLayout.LayoutParams) row.getLayoutParams();
        // compact rows, about half, so 9+ stay visible; المصحف keeps its two-line card (49271225 via parent)
        boolean mushafCard = ((TextView) row.findViewWithTag("t")).getText().toString().startsWith("المصحف");
        rp.height = Ui.dp(this, Math.round(66 * rs)); // batch-e3: every box the size of المصحف
        row.setLayoutParams(rp);
        android.view.ViewParent cp = row.getParent();
        if (cp instanceof View) {
            ((View) cp).setLayoutParams(new android.widget.AbsListView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, Math.round(76 * rs))));
        }
        if (ThemeMenu.on()) {
            ThemeMenu.styleRow(this, row, rowPos, rs, kind);
            // 1.429 (Fathy): the plank look has no icon box; the small square peeking at the row's
            // left edge was this ImageView. Hide it instead of leaving an empty box.
            ImageView tic = (ImageView) row.findViewWithTag("i");
            if (tic != null) {
                tic.setVisibility(View.GONE);
            }
        }
    }

    /** Rebinds a recycled drawer row to one of the bundled tools (opens its web section). */
    private void drawerBindTool(LinearLayout row, final String[] t, int index) {
        styleDrawerRow(row, null);
        ((TextView) row.findViewWithTag("t")).setText(t[0]);
        ImageView ic = (ImageView) row.findViewWithTag("i");
        final boolean mushaf = "القرآن الكريم".equals(t[0]);
        ic.setImageResource(mushaf ? R.drawable.ic_dr_quran : ROW_ICONS[index % ROW_ICONS.length]);
        row.setAlpha(1f);
        View del = row.findViewWithTag("x");
        if (del != null) {
            del.setVisibility(View.GONE);
            del.setOnClickListener(null);
        }
        /* a tool row is app code, not a page: nothing here can delete or move it, and the
           supervisor hears that instead of tapping a row that answers nothing (84694885) */
        if (Data.adminSessionActive()) {
            row.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    Toast.makeText(MenuActivity.this,
                            "الصف ده أداة جوه التطبيق مش صفحة: مفيش له حذف ولا ترتيب من هنا.",
                            Toast.LENGTH_LONG).show();
                    return true;
                }
            });
            row.setLongClickable(true);
        } else {
            row.setOnLongClickListener(null);
            row.setLongClickable(false);
        }
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeDrawer();
                closeBoard();
                if (mushaf) {
                    runNative(7);
                    return;
                }
                openToolInline(t[1]);
            }
        });
    }

    /** The former today-board tiles, now plain rows at the top of the right drawer. */
    private String orderSig;

    private Object[][] nativeRows() {
        orderSig = DrawerOrder.sig(this);
        int[] ord = DrawerOrder.order(this);
        // Fathy 42554483: the notebook lives in the fixed bottom bar; drop its list row
        // Fathy 42598524: «أورادي شلها» — drop the أورادي row too; MyAwrad code+data stay
        // Fathy 42856046: «بحث» moved to the fixed bottom bar; drop its list row
        java.util.ArrayList<Object[]> rows = new java.util.ArrayList<Object[]>();
        for (int i = 0; i < ord.length; i++) {
            int k = ord[i];
            if (k == 11 || k == 10 || k == 0 || Data.nativeHidden(k)) {
                continue;
            }
            rows.add(new Object[]{DrawerOrder.name(k), DrawerOrder.icon(k), k});
        }
        // وضع المشرف: شاشة واحدة تجمع كل تعديل (فتحي)
        if (Data.adminSessionActive()) {
            rows.add(new Object[]{"كل التعديلات", R.drawable.ic_edit, 16});
        }
        Object[][] out = new Object[rows.size()][];
        rows.toArray(out);
        return out;
    }

    private void runNative(int k) {
        Class<?> c = null;
        switch (k) {
            case 0:
                StarFab.globalSearch(this);
                return;
            case 1: c = NotificationActivity.class; break;
            case 2:
                Skin.chooser(this);
                return;
            case 3: c = SettingsActivity.class; break;
            case 4: c = TasbeehActivity.class; break;
            case 5: c = CollectionsActivity.class; break;
            case 6: c = AudioLibraryActivity.class; break;
            case 7: c = QuranActivity.class; break;
            case 8: c = CalendarActivity.class; break;
            case 9: c = LibraryActivity.class; break;
            case 10: c = MyAwradActivity.class; break;
            case 11: c = NotebookActivity.class; break;
            case 12: c = AwliyaActivity.class; break;
            case 13: c = JihadActivity.class; break;
            case 14: c = IrshadActivity.class; break;
            case 16: c = AdminEditsActivity.class; break;
            default:
                Intent i = new Intent(this, LibraryActivity.class);
                i.putExtra("index", true);
                startActivity(i);
                Theme.enter(this);
                return;
        }
        startActivity(new Intent(this, c));
        Theme.enter(this);
    }

    private void drawerBindNative(LinearLayout row, final Object[] n, int index) {
        styleDrawerRow(row, n, "n" + (Integer) n[2]);
        if ((Integer) n[2] != 7) {
            ((TextView) row.findViewWithTag("t")).setText((String) n[0]);
        }
        ImageView ic = (ImageView) row.findViewWithTag("i");
        ic.setImageResource((Integer) n[1]);
        row.setAlpha(1f);
        /* a recycled cell may still carry the delete cross of the page row it showed before:
           clear it here, or the cross would delete that other row from under this one */
        View del = row.findViewWithTag("x");
        if (del != null) {
            del.setVisibility(View.GONE);
            del.setOnClickListener(null);
        }
        // supervisor: long-press this box for its own menu (Fathy 84694885)
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (Data.adminSessionActive()) {
                    AdminFab.drawerRowMenu(MenuActivity.this, "n" + (Integer) n[2], (String) n[0],
                            null, new Runnable() {
                                @Override
                                public void run() {
                                    refreshRightRows();
                                }
                            }, new AdminFab.RowMover() {
                                @Override
                                public boolean move(int delta) {
                                    return DrawerOrder.move(MenuActivity.this, (Integer) n[2], delta);
                                }
                            });
                }
                return true;
            }
        });
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeDrawer();
                closeBoard();
                runNative((Integer) n[2]);
            }
        });
    }

    /** Rebinds a recycled drawer row to another item. */
    private void drawerBind(LinearLayout row, final JSONObject item, final int index) {
        styleDrawerRow(row, null, "e" + item.optString("id"));
        ((TextView) row.findViewWithTag("t")).setText(Data.entryTitle(item, index));
        ImageView ic = (ImageView) row.findViewWithTag("i");
        ic.setImageResource(ROW_ICONS[index % ROW_ICONS.length]);
        View del = row.findViewWithTag("x");
        if (del != null) {
            if (Data.adminSessionActive()) {
                del.setVisibility(View.VISIBLE);
                del.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        final String rowId = "e" + item.optString("id");
                        new ImgBuilder(MenuActivity.this)
                                .setTitle("حذف: " + Data.entryTitle(item, index))
                                .setMessage(Data.finalDelete()
                                        ? "الحذف نهائي: الصف وصفحته بيتشالوا ومفيش نقطة تراجع ترجّعهم."
                                        : "الصف وصفحته بيتشالوا، وتقدر ترجّعهم من «رجوع لنقطة».")
                                .setPositiveButton("احذف", new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        boolean ok = Data.deleteEntryAndPage(rowId);
                                        Toast.makeText(MenuActivity.this,
                                                ok ? "اتحذف الصف وصفحته" : "مش قادر: الصفحة مستخدمة في صف تاني",
                                                Toast.LENGTH_SHORT).show();
                                        if (ok && !AdminFab.offerUndoAfterDelete(MenuActivity.this,
                                                Data.entryTitle(item, index), new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        refreshDrawerInPlace();
                                                    }
                                                })) {
                                            refreshDrawerInPlace();
                                        }
                                    }
                                })
                                .setNegativeButton("إلغاء", null)
                                .show();
                    }
                });
            } else {
                del.setVisibility(View.GONE);
                del.setOnClickListener(null);
            }
        }
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeDrawer();
                closeBoard();
                openEntry(item);
            }
        });
        /* the supervisor sees a hidden row dimmed here too, the same way the left drawer shows it */
        row.setAlpha(Data.adminSessionActive() && Data.isHidden(item.optString("id")) ? 0.4f : 1f);
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (Data.adminSessionActive()) {
                    // supervisor: this row's own menu - the same single long-press the left
                    // drawer answers to, with delete, move, hide and the box look on it
                    AdminFab.drawerRowMenu(MenuActivity.this, "e" + item.optString("id"),
                            Data.entryTitle(item, index), item, new Runnable() {
                                @Override
                                public void run() {
                                    refreshRightRows();
                                }
                            }, new AdminFab.RowMover() {
                                @Override
                                public boolean move(int delta) {
                                    return moveRightRow(item.optString("id"), delta);
                                }
                            });
                }
                return true;
            }
        });
    }

    /** Big colored bottom button (green add / orange fetch). */
    private LinearLayout bigDrawerButton(String label, int icon, int bgColor, int fgColor) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER);
        b.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Ui.dp(this, 14));
        bg.setColor(bgColor);
        b.setBackground(bg);
        ImageView ic = new ImageView(this);
        ic.setImageResource(icon);
        ic.setColorFilter(fgColor);
        b.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        TextView t = Ui.text(this, label, 15.5f, Skin.c(0xFFFFFFFF));
        t.setTypeface(Data.typeface(), Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMargins(Ui.dp(this, 8), 0, 0, 0);
        b.addView(t, tlp);
        return b;
    }

    /** Dark half-width bottom button (settings / log). */
    private LinearLayout smallDrawerButton(String label, int icon) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER);
        b.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Ui.dp(this, 14));
        bg.setColor(Skin.c(0xFF123124));
        b.setBackground(bg);
        ImageView ic = new ImageView(this);
        ic.setImageResource(icon);
        ic.setColorFilter(Skin.c(0xFFA9BFAE));
        b.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
        TextView t = Ui.text(this, label, 14.5f, Ui.TEXT_LIGHT);
        t.setTypeface(Data.typeface());
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMargins(Ui.dp(this, 8), 0, 0, 0);
        b.addView(t, tlp);
        return b;
    }

    private TextView tabButton(String label, boolean on) {
        TextView t = Ui.text(this, label, 15f, on ? Ui.GOLD : Skin.c(0xFFA9BFAE));
        t.setTypeface(Data.typeface(), Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private void showRightTab(boolean board) {
        boolean fresh = false;
        if (board) {
            fresh = ensureBoard();
        }
        if (boardView != null) {
            boardView.setVisibility(board ? View.VISIBLE : View.GONE);
        }
        colored.setVisibility(board ? View.GONE : View.VISIBLE);
        tabTopics.setTextColor(board ? Skin.c(0xFFA9BFAE) : Ui.GOLD);
        tabBoard.setTextColor(board ? Ui.GOLD : Skin.c(0xFFA9BFAE));
        if (board && !fresh) {
            boardView.refresh();
        }
    }

    /** Left drawer: the original plank list under the portrait header. */
    private void buildLeftPlanks() {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        panel.setBackgroundColor(Skin.c(0xFF04140E));
        ImageView head = new ImageView(this);
        head.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap hb = Img.get(this, "img/ggf_4.webp");
        if (hb != null) {
            head.setImageBitmap(hb);
        }
        android.widget.ListView list = new android.widget.ListView(this);
        // portrait is the first row of the list: it scrolls away with the planks (29810023)
        head.setLayoutParams(new android.widget.AbsListView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (leftWidth * 0.94f)));
        list.addHeaderView(head, null, false);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setCacheColorHint(0);
        list.setSelector(new android.graphics.drawable.ColorDrawable(Skin.c(0x00000000)));
        drawerList = list;
        buildDrawerAdapter(); // 1.453: the 100dp floor in Banners.row sets the drawer plank height
        panel.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(leftWidth,
                FrameLayout.LayoutParams.MATCH_PARENT);
        plp.gravity = Gravity.LEFT;
        root.addView(panel, plp);
        panel.setTranslationX(-leftWidth);
    }

    /** Drawer rows; rebuilt in place so a supervisor action never closes the drawer. */
    private void buildDrawerAdapter() {
        if (drawerList == null) {
            return;
        }
        drawerList.setAdapter(Banners.adapter(this, Data.leftChildren(), new Banners.Opener() {
            @Override
            public void open(JSONObject item) {
                closeDrawer();
                openEntry(item);
            }
        }, new Banners.LongPress() {
            @Override
            public void longPress(JSONObject item) {
                // supervisor: long-press a drawer row to move it up/down or delete it with its page
                if (Data.adminSessionActive()) {
                    AdminFab.entryMenu(MenuActivity.this, null, item, new Runnable() {
                        @Override
                        public void run() {
                            refreshDrawerInPlace();
                        }
                    });
                }
            }
        }, true, 0.104f, true, true));
    }

    /**
     * 1.490 (Fathy): after a supervisor action the drawer stays open where it was - the same
     * scroll position, the row gone from its place, no recreate and no jump to the home screen.
     */
    private void refreshDrawerInPlace() {
        if (drawerList == null) {
            return;
        }
        int first = drawerList.getFirstVisiblePosition();
        android.view.View top = drawerList.getChildAt(0);
        int off = top == null ? 0 : top.getTop();
        buildDrawerAdapter();
        drawerList.setSelectionFromTop(first, off);
        if (!open) {
            openDrawer();
        }
    }

    /** The right drawer's page rows: every top-level row the left drawer does not already carry. */
    private JSONArray rightRowItems() {
        JSONArray out = new JSONArray();
        JSONArray allTop = Data.visibleChildren(null);
        JSONArray inLeft = Data.leftChildren();
        java.util.HashSet<String> leftIds = new java.util.HashSet<String>();
        for (int q = 0; q < inLeft.length(); q++) {
            leftIds.add(inLeft.optJSONObject(q).optString("id"));
        }
        for (int q = 0; q < allTop.length(); q++) {
            JSONObject o = allTop.optJSONObject(q);
            if (o != null && !leftIds.contains(o.optString("id"))
                    && !"m56".equals(o.optString("id")) && !"m83".equals(o.optString("id"))) {
                out.put(o);
            }
        }
        return out;
    }

    /** 2.03 (Fathy 84694885): a supervisor action leaves the drawer where it is - the row moves
     *  or goes from its place and the list stays open, no recreate and no jump to the home screen. */
    private void refreshRightRows() {
        rightItems = rightRowItems();
        rightTools = visibleTools();
        rightNat = nativeRows();
        if (rightList != null && rightList.getAdapter() != null) {
            ((android.widget.BaseAdapter) rightList.getAdapter()).notifyDataSetChanged();
        }
    }

    /**
     * 2.03 (Fathy 84694885): one place up or down in the order this drawer shows, not in the
     * whole file. A row here sits among all the top-level rows, and most of those live in the
     * left drawer, so a plain step of one would walk past rows this list never shows and the
     * press would look like it did nothing.
     */
    private boolean moveRightRow(String id, int delta) {
        JSONArray shown = rightRowItems();
        int at = -1;
        for (int i = 0; i < shown.length(); i++) {
            JSONObject o = shown.optJSONObject(i);
            if (o != null && id.equals(o.optString("id"))) {
                at = i;
            }
        }
        if (at < 0) {
            return false;
        }
        int nb = at + delta;
        if (nb < 0 || nb >= shown.length()) {
            return false;
        }
        String other = shown.optJSONObject(nb).optString("id");
        JSONArray sibs = Data.childrenOf(null);
        int theirs = -1;
        for (int i = 0; i < sibs.length(); i++) {
            JSONObject o = sibs.optJSONObject(i);
            if (o != null && other.equals(o.optString("id"))) {
                theirs = i;
            }
        }
        if (theirs < 0) {
            return false;
        }
        /* moveEntryTo takes the 1-based place among the rows as they stand after this one leaves:
           right after the neighbour it swaps with, which is the same place in both directions */
        return Data.moveEntryTo(null, id, theirs + 1);
    }

    private void toggleBoard() {
        if (boardOpen) {
            closeBoard();
        } else {
            openBoard();
        }
    }

    private void openBoard() {
        getWindow().getDecorView().postDelayed(new Runnable() {
            @Override
            public void run() {
                if (toolsLayer != null) { ToolsActivity.inlinePrepare(MenuActivity.this, toolsLayer); } else { ToolsActivity.warm(getApplicationContext()); }
            }
        }, 700);
        boardOpen = true;
        refreshInfo();
        closeDrawer();
        if (boardView != null && boardView.getVisibility() == View.VISIBLE) {
            boardView.refresh();
        }
        dim.setVisibility(View.VISIBLE);
        rightHost.animate().translationX(0).setDuration(180).withLayer().start();
    }

    private void closeBoard() {
        boardOpen = false;
        rightHost.animate().translationX(panelWidth).setDuration(160).withLayer().start();
        dim.setVisibility(View.GONE);
    }

    private void toggleDrawer() {
        if (open) {
            closeDrawer();
        } else {
            openDrawer();
        }
    }

    private void starFabVisible(boolean on) {
        View f = root == null ? null : root.findViewWithTag("starfab");
        if (f != null) {
            f.setVisibility(on ? View.VISIBLE : View.GONE);
        }
    }

    private void openDrawer() {
        open = true;
        starFabVisible(Data.adminSessionActive()); // admin keeps the star over the drawer (33095112)
        dim.setVisibility(View.VISIBLE);
        panel.animate().translationX(0).setDuration(180).withLayer().start();
    }

    private void closeDrawer() {
        open = false;
        starFabVisible(true);
        panel.animate().translationX(-leftWidth).setDuration(160).withLayer().start();
        dim.setVisibility(View.GONE);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (panel == null || rightHost == null || ToolsActivity.sInlineOpen) {
            return super.dispatchTouchEvent(ev);
        }
        if (open || boardOpen) {
            int act = ev.getActionMasked();
            int sw = getResources().getDisplayMetrics().widthPixels;
            if (act == MotionEvent.ACTION_DOWN) {
                float x = ev.getX();
                outsideTap = (boardOpen && x < sw - panelWidth) || (open && !boardOpen && x > leftWidth);
                tapX = x;
                tapY = ev.getY();
            } else if (act == MotionEvent.ACTION_UP && outsideTap) {
                outsideTap = false;
                if (Math.abs(ev.getX() - tapX) < Ui.dp(this, 12) && Math.abs(ev.getY() - tapY) < Ui.dp(this, 12)) {
                    closeDrawer();
                    closeBoard();
                    return true;
                }
            } else if (act == MotionEvent.ACTION_CANCEL) {
                outsideTap = false;
            }
        }
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                startTx = panel.getTranslationX();
                startTxB = rightHost.getTranslationX();
                edgeTap = true; // 1.456: a tap inside the edge strip is not a drag
                dragging = !open && !boardOpen && downX < Ui.dp(this, 28);
                draggingBoard = !open && !boardOpen
                        && downX > getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 28);
                break;
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(ev.getX() - downX) > Ui.dp(this, 8)
                        || Math.abs(ev.getY() - downY) > Ui.dp(this, 8)) {
                    edgeTap = false;
                }
                if (dragging) {
                    float dx = ev.getX() - downX;
                    if (!open && Math.abs(dx) > Math.abs(ev.getY() - downY)) {
                        float tx = Math.min(0, Math.max(-leftWidth, startTx + dx));
                        panel.setTranslationX(tx);
                        dim.setVisibility(tx > -leftWidth ? View.VISIBLE : View.GONE);
                        return true;
                    }
                }
                if (draggingBoard) {
                    float dx = ev.getX() - downX;
                    if (!boardOpen && Math.abs(dx) > Math.abs(ev.getY() - downY)) {
                        float tx = Math.min(panelWidth, Math.max(0, startTxB + dx));
                        rightHost.setTranslationX(tx);
                        dim.setVisibility(tx < panelWidth ? View.VISIBLE : View.GONE);
                        return true;
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging && edgeTap) {
                    /* 1.456 (Fathy): the 28dp edge strip used to swallow a plain tap, so the ☰
                       button never got its click. A tap with no movement goes through. */
                    dragging = false;
                    break;
                }
                if (dragging) {
                    dragging = false;
                    if (panel.getTranslationX() > -leftWidth / 2f) {
                        openDrawer();
                    } else {
                        closeDrawer();
                    }
                    return true;
                }
                if (draggingBoard) {
                    draggingBoard = false;
                    if (rightHost.getTranslationX() < panelWidth / 2f) {
                        openBoard();
                    } else {
                        closeBoard();
                    }
                    return true;
                }
                break;
        }
        return super.dispatchTouchEvent(ev);
    }

    private boolean edgeTap;
    private boolean outsideTap;
    private float tapX, tapY;
    private FrameLayout toolsLayer;
    private View dlBar;
    private boolean dlBarPolling;
    private boolean resumedNow;

    /** Thin gold bar along the top edge while an update downloads; installs when it finishes.
     *  1.388: يتتبع أيضًا تنزيل القناة العامة (UpdateDl) الذي يبدأه زر التحديث. */
    void startDlBar() {
        if (dlBarPolling || root == null) {
            return;
        }
        dlBarPolling = true;
        if (dlBar == null) {
            dlBar = new View(this);
            dlBar.setBackgroundColor(Skin.c(0xFFE0B84A));
            root.addView(dlBar, new FrameLayout.LayoutParams(0, Ui.dp(this, 3), Gravity.TOP | Gravity.LEFT));
        }
        final android.os.Handler hh = new android.os.Handler();
        hh.post(new Runnable() {
            @Override
            public void run() {
                if (isDestroyed()) {
                    dlBarPolling = false;
                    return;
                }
                float pubFrac = UpdateDl.fraction(MenuActivity.this);
                android.content.SharedPreferences up = getSharedPreferences("awrad", 0);
                boolean pubActive = pubFrac >= 0f && pubFrac < 1f;
                boolean pubReady = pubFrac >= 1f
                        && up.getInt("dm_vc", 0) > Update.currentVersionCode(MenuActivity.this);
                boolean pubFailed = pubFrac == -2f;
                if (UpdateService.running || pubActive) {
                    int w = getResources().getDisplayMetrics().widthPixels;
                    int px;
                    if (UpdateService.running) {
                        long tot = Update.dlTotal;
                        px = tot > 0 ? (int) (w * Math.min(1.0, (double) Update.dlGot / tot)) : 0;
                    } else {
                        px = (int) (w * pubFrac);
                    }
                    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) dlBar.getLayoutParams();
                    lp.width = px;
                    dlBar.setLayoutParams(lp);
                    dlBar.setVisibility(View.VISIBLE);
                    hh.postDelayed(this, 700);
                } else if (pubReady) {
                    dlBar.setVisibility(View.GONE);
                    dlBarPolling = false;
                    if (resumedNow) {
                        installReadyIfAsked(new Intent().putExtra("installReady", true));
                    }
                } else if (pubFailed) {
                    dlBar.setVisibility(View.GONE);
                    dlBarPolling = false;
                    up.edit().remove("dm_dl_id").apply();
                    android.widget.Toast.makeText(MenuActivity.this,
                            "تعذر تنزيل التحديث — تحقق من الشبكة وأعد المحاولة",
                            android.widget.Toast.LENGTH_LONG).show();
                } else {
                    dlBar.setVisibility(View.GONE);
                    dlBarPolling = false;
                    String r = UpdateService.result;
                    if ("apk".equals(r) && resumedNow) {
                        UpdateService.result = "";
                        installReadyIfAsked(new Intent().putExtra("installReady", true));
                    } else if ("content".equals(r) || "error".equals(r)) {
                        UpdateService.result = "";
                        android.widget.Toast.makeText(MenuActivity.this, UpdateService.message,
                                android.widget.Toast.LENGTH_LONG).show();
                    }
                }
            }
        });
    }

    private void openToolInline(String js) {
        try {
            if (getSharedPreferences("awrad", MODE_PRIVATE).getBoolean("safe", false)) {
                throw new RuntimeException("safe mode");
            }
            ToolsActivity.sOnClosed = new Runnable() {
                @Override
                public void run() {
                    // closing a tool always returns to the right drawer, open over the home screen
                    try {
                        if (isDestroyed()) {
                            return;
                        }
                        showRightTab(false);
                        if (!boardOpen) {
                            openBoard();
                        } else {
                            dim.setVisibility(View.VISIBLE);
                            rightHost.setTranslationX(0);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            };
            ToolsActivity.inlineShow(this, toolsLayer, js);
        } catch (Throwable e) {
            // never lose the tap: fall back to the separate screen
            Data.log("inline tools failed: " + e);
            ToolsActivity.inlineDetach(this);
            Intent i = new Intent(this, ToolsActivity.class);
            i.putExtra(ToolsActivity.EXTRA_JS, js);
            startActivity(i);
        }
    }

    @Override
    protected void onPause() {
        resumedNow = false;
        try {
            if (rightHost != null) {
                rightHost.removeCallbacks(infoTick);
            }
        } catch (Throwable ignored) {
        }
        super.onPause();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        ToolsActivity.inlineResult(req, res, data);
        AdminFab.rowImageResult(this, req, res, data);
        super.onActivityResult(req, res, data);
    }

    @Override
    protected void onDestroy() {
        ToolsActivity.inlineDetach(this);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (ToolsActivity.sInlineOpen) {
            ToolsActivity.inlineClose();
        } else if (open) {
            closeDrawer();
        } else if (boardOpen) {
            closeBoard();
        } else {
            super.onBackPressed();
        }
    }

    // ------------------------------------------------------------ navigation

    void openEntry(JSONObject item) {
        String id = item.optString("id", "");
        JSONArray kids = item.optJSONArray("children");
        if (kids != null && kids.length() > 0) {
            openSection(id);
            return;
        }
        String page = item.optString("page", "");
        if (page.length() > 0) {
            Intent i = new Intent(this, PageActivity.class);
            i.putExtra("page", page);
            i.putExtra("top", true);
            i.putExtra("banner", Data.entryTitle(item, 0));
            startActivity(i);
        } else if (id.equals("m43")) {
            // "الأنفس السبع": a real page now (text supplied by Fathy, 33065556)
            Intent i = new Intent(this, PageActivity.class);
            i.putExtra("page", "anfas");
            i.putExtra("top", true);
            i.putExtra("banner", Data.entryTitle(item, 0));
            startActivity(i);
        }
    }

    private void openSection(String menuId) {
        Intent i = new Intent(this, SectionActivity.class);
        i.putExtra("menu", menuId);
        startActivity(i);
    }

    /** Keeps the floating admin button in sync with the session state. */
    private void ensureFab() {
        if (root == null) {
            return;
        }
        if (Data.adminSessionActive() != fabShown) {
            fabShown = Data.adminSessionActive();
            recreate();
        }
    }


    // ---- تنزيل الملحقات: صوتيات + كتب في خدمة أمامية بإشعار تقدّم وإلغاء ----
    private android.app.AlertDialog dlProg;

    private void dlAllTap() {
        if (Narr.dlRunning) {
            dlAllProgress();
            return;
        }
        Toast.makeText(this, "جارٍ حساب الحجم…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String err = null;
                java.util.List<JSONObject> miss = null;
                try {
                    Narr.refreshIndexBlocking(MenuActivity.this);
                    miss = DlAll.missingBooks(MenuActivity.this);
                } catch (Throwable e) {
                    err = "تعذر الاتصال. اتأكد من النت وجرب تاني";
                }
                if (err == null && Narr.index(MenuActivity.this) == null) {
                    err = "تعذر الاتصال. اتأكد من النت وجرب تاني";
                }
                final String fe = err;
                final int bn = miss == null ? 0 : miss.size();
                final long bb = miss == null ? 0 : DlAll.bytes(miss);
                final int an = fe == null ? Narr.missingCount(MenuActivity.this) : 0;
                final long ab = fe == null ? Narr.missingBytes(MenuActivity.this) : 0;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed()) {
                            return;
                        }
                        dlAllAsk(fe, an, ab, bn, bb);
                    }
                });
            }
        }).start();
    }

    private void dlAllAsk(String err, int an, long ab, int bn, final long bb) {
        if (err != null) {
            Toast.makeText(this, err, Toast.LENGTH_LONG).show();
            return;
        }
        if (an + bn == 0) {
            Toast.makeText(this, "كل الملحقات منزّلة بالفعل", Toast.LENGTH_LONG).show();
            return;
        }
        long total = ab + bb;
        long free = Narr.root(this).getUsableSpace();
        if (free < total + total / 20 + 200L * 1048576L) {
            ImgDialog.confirm(this, "المساحة غير كافية",
                    "حجم التنزيل " + Narr.size(total) + " والمتاح على الهاتف " + Narr.size(free)
                            + ". فرّغ مساحة ثم جرّب مرة أخرى.", "حسنًا", "إغلاق", null);
            return;
        }
        final String info = "الصوتيات: " + an + " ملف (" + Narr.size(ab) + ")\nالكتب: " + bn + " كتاب ("
                + Narr.size(bb) + ")\nالإجمالي: " + Narr.size(total)
                + "\nما نُزّل من قبل يتخطّاه، وإذا انقطع يكمل من حيث وقف.";
        final boolean wifi = Data.onWifi(this);
        ImgDialog.confirm(this, "تنزيل الملحقات",
                info + (wifi ? "" : "\n\nأنت على بيانات الهاتف. إذا أردت التنزيل الآن عليها فاضغط موافق، أو انتظر الواي فاي."),
                "موافق", "إلغاء", new Runnable() {
                    @Override
                    public void run() {
                        dlAllGo(bb, !wifi);
                    }
                });
    }

    private void dlAllGo(long bb, boolean mobile) {
        Narr.mobileOk = mobile;
        DlAll.setWantBooks(this, true);
        DlAll.bkTotal = bb;
        DlAll.bkDone = 0;
        DlAll.bkN = 0;
        DlAll.bkI = 0;
        DlAll.bkErr = "";
        NarrService.startDownloadAll(this);
        dlAllProgress();
    }

    private void dlAllProgress() {
        if (dlProg != null && dlProg.isShowing()) {
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = Ui.dp(this, 16);
        box.setPadding(p, p, p, p);
        final TextView msg = Ui.text(this, "جارٍ التجهيز…", 15f, Theme.text());
        msg.setGravity(Gravity.RIGHT);
        box.addView(msg);
        final android.widget.ProgressBar pb = new android.widget.ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        pb.setMax(1000);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 12));
        plp.setMargins(0, Ui.dp(this, 12), 0, Ui.dp(this, 8));
        box.addView(pb, plp);
        final TextView note = Ui.text(this, "يستمر التنزيل في الخلفية حتى لو أغلقت التطبيق، ويظهر تقدّمه في الإشعار.", 12.5f, Theme.text());
        note.setGravity(Gravity.RIGHT);
        box.addView(note);
        dlProg = new ImgBuilder(this).setTitle("تنزيل الملحقات").setView(box)
                .setPositiveButton("إخفاء", null)
                .setNegativeButton("إلغاء التنزيل", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        NarrService.cancelDownloadAll();
                        Toast.makeText(MenuActivity.this, "تم إلغاء التنزيل. ما نُزّل يبقى محفوظًا", Toast.LENGTH_LONG).show();
                    }
                }).create();
        dlProg.show();
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        h.post(new Runnable() {
            @Override
            public void run() {
                if (dlProg == null || !dlProg.isShowing() || isDestroyed()) {
                    return;
                }
                long tot = Narr.dlBytesTotal + DlAll.bkTotal;
                long done = Narr.dlBytes + DlAll.bkDone;
                pb.setProgress(tot > 0 ? (int) Math.min(1000, done * 1000 / tot) : 0);
                if (!Narr.dlRunning) {
                    dlProg.dismiss();
                    String e = Narr.dlError.length() > 0 ? Narr.dlError : DlAll.bkErr;
                    if (!Narr.dlCancel) {
                        Toast.makeText(MenuActivity.this, e.length() > 0 ? e : "تم تنزيل الملحقات", Toast.LENGTH_LONG).show();
                    }
                    return;
                }
                msg.setText(Narr.size(done) + " من " + Narr.size(tot) + "  (" + (tot > 0 ? done * 100 / tot : 0)
                        + "%)\nالكتب: " + DlAll.bkI + "/" + DlAll.bkN + "   الصوتيات: " + Narr.dlDone + "/" + Narr.dlTotal);
                h.postDelayed(this, 700);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        PrayerNotif.update(this);
        if (!Narr.dlRunning && NarrService.dlWanted(this) && Data.onWifi(this)) {
            Narr.mobileOk = false;
            NarrService.startDownloadAll(this); // resume an interrupted «تنزيل الملحقات» (Wi-Fi only)
        }
        resumedNow = true;
        ToolsActivity.pullWirdAdds(); // pages added to «الورد اليومي» from a page menu land here on the way back
        if (orderSig != null && !orderSig.equals(DrawerOrder.sig(this))) {
            recreate();
            return;
        }
        try {
            if (rightHost != null) {
                rightHost.removeCallbacks(infoTick);
                rightHost.post(infoTick);
            }
        } catch (Throwable ignored) {
        }
        if (UpdateService.running || !"".equals(UpdateService.result) || UpdateDl.fraction(this) >= 0f) {
            startDlBar();
        }
        ensureFab();
        // the app often stays alive for days: re-check on return, at most every 10 minutes
        if (System.currentTimeMillis() - Update.lastCheckAt(this) > 10L * 60 * 1000) {
            checkForUpdates(false);
        }
    }

    private void askPassword() {
        Pin.gate(this, new Runnable() {
            public void run() {
                Data.startAdminSession();
                Data.log("admin session started from home");
                android.widget.Toast.makeText(MenuActivity.this,
                        "جلسة المشرف فعالة لمدة " + Data.adminSessionMinutes()
                                + " دقيقة - الزر الذهبي معك في كل الشاشات",
                        android.widget.Toast.LENGTH_LONG).show();
                ensureFab();
            }
        });
    }
}
