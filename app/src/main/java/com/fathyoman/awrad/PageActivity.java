package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;

/** One content page: original background, original text blocks, audio, counters. */
public class PageActivity extends Activity {

    private FrameLayout fabRoot;
    private boolean fabShown;

    private ScrollView scrollView;
    private final Handler autoHandler = new Handler();
    private boolean autoScrolling;
    private int autoSpeed = 1;
    private static final int[] AUTO_STEP = {2, 5, 10};
    private static final int AUTO_TICK_MS = 40;
    private static final String PATTERN_IMG = "img/efae76f6c3f2b985090afa1f50900af8.webp";
    // Generic "تكبير الخط" art: never a reader banner, from any source
    // (asset, applied content pack, overlay edit, or intent extra). Fathy's rule:
    // the page's own title strip (menu-title image) shows instead.
    private static final String GENERIC_ART = "img/vgfd.webp";

    private String pageId;
    private JSONObject page;
    private boolean hasBgBitmap;
    private LinearLayout audioDock;
    private boolean hasAudio;
    private final List<MediaPlayer> players = new ArrayList<>();
    private final List<Handler> handlers = new ArrayList<>();

    // In-page (inline) editing: the block being edited is swapped for an EditText
    // right where it sits, and a small save/cancel/image bar floats over the page.
    private LinearLayout contentBox;
    private int renderedChars;
    private final java.util.Map<Integer, View> blockViews = new java.util.HashMap<>();
    private EditText inlineEditor;
    /** 2.03: the stored text this editor was opened on, so a save can prove it lands on the same block. */
    private String inlineOrig;
    private int inlineIndex = -1;
    private int pendingImageIndex = -1;
    private String pendingInlinePath = null;
    private LinearLayout editBar;
    private boolean previewMode;
    private static final int REQ_INLINE_IMAGE = 31;
    private static final int REQ_PDF = 34;
    private static final int REQ_REPLACE_IMAGE = 32;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            build();
        } catch (Throwable e) {
            Data.saveCrash(e);
            showPageFallback(e);
        }
    }

    private void showPageFallback(Throwable e) {
        try {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackgroundColor(0xFF101820);
            int pad = Ui.dp(this, 18);
            box.setPadding(pad, pad, pad, pad);
            TextView t = Ui.text(this, "تعذر فتح الصفحة", 20f, 0xFFC9A227);
            box.addView(t);
            TextView msg = Ui.text(this, String.valueOf(e), 12f, 0xFFF5F0E1);
            msg.setTextIsSelectable(true);
            box.addView(msg);
            setContentView(box);
        } catch (Throwable ignored) {
        }
    }

    private void build() {
        Data.init(this);
        Extras.init(this);
        if (Data.keepScreen()) {
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        pageId = getIntent().getStringExtra("page");
        previewMode = getIntent().getBooleanExtra("preview", false);
        if (pageId == null) {
            finish();
            return;
        }
        if (Data.isDeletedPage(pageId) && !Data.adminSessionActive()) {
            // the supervisor deleted this page together with its row: nothing left to open
            android.widget.Toast.makeText(this, "الصفحة دي اتشالت", android.widget.Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        page = Data.page(pageId);
        Extras.recordOpen(pageId);
        Extras2.savePosition(pageId, Extras2.position(pageId)); // marks this as the last page
        if (Data.fullscreenReader()) {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        Data.log("page open: " + pageId + (page == null ? " (missing)" : ""));
        if (page != null && page.optBoolean("webview", false)) {
            String url = page.optString("url", "");
            android.webkit.WebView wv = new android.webkit.WebView(this);
            wv.getSettings().setJavaScriptEnabled(true);
            wv.getSettings().setDomStorageEnabled(true);
            wv.getSettings().setTextZoom(100);
            wv.setWebViewClient(new android.webkit.WebViewClient() {
                @Override
                public android.webkit.WebResourceResponse shouldInterceptRequest(android.webkit.WebView v,
                        android.webkit.WebResourceRequest r) {
                    return WebContent.intercept(r);
                }
            });
            if (url.length() > 0) {
                wv.loadUrl(url);
            }
            setContentView(wv);
            return;
        }
        JSONArray audioList = page == null ? null : page.optJSONArray("audio");
        hasAudio = page != null && (page.optString("audioFile", "").length() > 0
                || (audioList != null && audioList.length() > 0));

        FrameLayout root = new FrameLayout(this);

        String bg = page.optString("bg", "");
        File overBg = Data.overlayFile(bg);
        Bitmap bgBitmap = null;
        if (overBg != null) {
            bgBitmap = decodeFileSampled(overBg.getAbsolutePath(), 1440);
        } else if (bg.length() > 0) {
            bgBitmap = decodeAsset(bg);
        }
        if (bgBitmap != null) {
            ImageView back = new ImageView(this);
            back.setScaleType(ImageView.ScaleType.FIT_XY);
            back.setImageBitmap(bgBitmap);
            root.addView(back, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scrollView = scroll;
        scroll.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, android.view.MotionEvent e) {
                reciteTouchMs = android.os.SystemClock.uptimeMillis();
                if (autoScrolling && e.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                    stopAutoScroll();
                }
                // 1.430 (Fathy): a tap anywhere outside the edit box saves the edit, the same as a
                // second tap on the pencil. Only the explicit cancel button throws it away.
                if (inlineEditor != null && e.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                    int[] loc = new int[2];
                    inlineEditor.getLocationOnScreen(loc);
                    float x = e.getRawX(), y = e.getRawY();
                    if (x < loc[0] || x > loc[0] + inlineEditor.getWidth()
                            || y < loc[1] || y > loc[1] + inlineEditor.getHeight()) {
                        saveInlineEdit();
                        return true;
                    }
                }
                if (narrOpen && narrFollow && NarrService.playing
                        && e.getAction() == android.view.MotionEvent.ACTION_MOVE) {
                    narrFollow = false;
                    narrRefresh();
                }
                return false;
            }
        });
        String scrollBg = Data.bgColor().length() > 0 ? Data.bgColor() : page.optString("bg", "");
        if (Data.goldenMode()) {
            // golden reading mode: deep night background, gold text (section 2)
            scrollBg = "#FF0D0E14";
        }
        if (scrollBg.startsWith("#")) {
            try {
                scroll.setBackgroundColor(Color.parseColor(scrollBg));
            } catch (Exception ignored) {
            }
        } else if (bgBitmap == null && page.optJSONArray("texts") != null
                && page.optJSONArray("texts").length() > 0) {
            // original reader: black text on light grey-blue
            scroll.setBackgroundColor(0xFFB0BEC5);
        } else if (bgBitmap == null && page.optJSONArray("images") != null
                && page.optJSONArray("images").length() > 0) {
            // photos page: dark green pattern, as in the original
            Bitmap pb = loadSampled("img/efae76f6c3f2b985090afa1f50900af8.webp", 256);
            if (pb != null) {
                BitmapDrawable pd = new BitmapDrawable(getResources(), pb);
                pd.setTileModeXY(android.graphics.Shader.TileMode.REPEAT,
                        android.graphics.Shader.TileMode.REPEAT);
                scroll.setBackground(pd);
            }
        }
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 8);
        /* 1.457 (audit 1.9): the page starts under the status bar, so the cover title was cut at
           the top edge. Inset the content by the status bar height - display only. */
        int statusBar = 0;
        try {
            int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) {
                statusBar = getResources().getDimensionPixelSize(id);
            }
        } catch (Throwable ignored) {
        }
        content.setPadding(pad, pad + statusBar, pad, Ui.dp(this, 90));
        if (isMushafPage()) {
            content.setBackgroundColor(0xFFFBF7EA);
        }
        scroll.addView(content);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        root.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        hasBgBitmap = bgBitmap != null;
        JSONArray textsArr0 = page.optJSONArray("texts");
        boolean hasTexts = (textsArr0 != null && textsArr0.length() > 0) || isMushafPage();
        if (hasTexts && bgBitmap != null) {
            // the original floats a light text panel over dark page art (a20)
            content.setBackgroundColor(0xFFCFD8DC);
        }
        // reader header: the page's own slim banner first; the menu-entry title
        // image is only a fallback, and image-only pages show no banner at all
        // every inner page shows the slim title strip: the page's own banner
        // first, then the menu-entry title image; the dark pattern is a
        // background, never a banner
        String banner = page.optString("banner", "");
        if (banner.length() == 0 || banner.equals(PATTERN_IMG) || banner.equals(GENERIC_ART)) {
            String extra = getIntent().getStringExtra("banner");
            banner = extra == null ? "" : extra;
        }
        if (banner.equals(GENERIC_ART)) {
            banner = "";
        }
        /* 1.422: two pages had another page's title image in the bar (Fathy: a mistake from building the app);
           the bar shows the first line of the poem as text instead */
        String barTxt = Data.barTitle(pageId);
        if (barTxt.length() > 0 && !isMushafPage()) {
            TextView bt = new TextView(this);
            bt.setText(barTxt);
            bt.setTextColor(0xFFE6DFC8);
            bt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
            bt.setTypeface(Data.typeface(), Typeface.BOLD);
            bt.setGravity(Gravity.CENTER);
            bt.setMaxLines(2);
            bt.setTextDirection(View.TEXT_DIRECTION_RTL);
            bt.setBackgroundColor(0xFF123A2E);
            int bp = Ui.dp(this, 12);
            bt.setPadding(bp, 0, bp, 0);
            bannerShownDp = 64;
            column.addView(bt, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 64)));
            banner = "";
        }
        if (banner.length() > 0 && !isMushafPage()) { // surah text pages: font bar only (Fathy 33166517)
            Bitmap bb = loadSampledOrOverlay(banner, 720);
            if (bb != null) {
                // slim title strip (Fathy, 29116198): fixed modest height on
                // every reader page, center-cropped so the calligraphy keeps
                // its middle band and never stretches
                ImageView bi = new ImageView(this);
                bi.setScaleType(ImageView.ScaleType.CENTER_CROP);
                bi.setImageBitmap(bb);
                // Fathy 33015394: a fixed 52dp center crop ate the top and sides of the title.
                // Default height now follows the image's own aspect at full width (admin
                // steps still override), so the whole word shows.
                int bhPx = Ui.dp(this, bannerH());
                if (!getSharedPreferences("awrad_ui", MODE_PRIVATE).contains("bh_" + pageId)
                        && bb.getWidth() > 0) {
                    int natural = (int) (getResources().getDisplayMetrics().widthPixels
                            * (float) bb.getHeight() / bb.getWidth());
                    bhPx = Math.max(Ui.dp(this, 64), Math.min(Ui.dp(this, 80), natural));
                    if (natural <= bhPx + Ui.dp(this, 2)) {
                        bi.setScaleType(ImageView.ScaleType.FIT_XY);
                    }
                }
                bannerShownDp = Math.round(bhPx / getResources().getDisplayMetrics().density);
                if (Data.adminSessionActive()) {
                    FrameLayout bf = new FrameLayout(this);
                    bf.addView(bi, new FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
                    LinearLayout ctl = new LinearLayout(this);
                    ctl.setOrientation(LinearLayout.HORIZONTAL);
                    ctl.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                    String[] lab = {"\u2212", "+"};
                    final int[] dl = {-8, 8};
                    for (int q = 0; q < 2; q++) {
                        TextView cb = sizeChip(lab[q]);
                        cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
                        final int dd = dl[q];
                        cb.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                stepBanner(dd);
                            }
                        });
                        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 32));
                        cl.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
                        ctl.addView(cb, cl);
                    }
                    FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                            Gravity.LEFT | Gravity.BOTTOM);
                    fl.setMargins(Ui.dp(this, 6), 0, 0, Ui.dp(this, 6));
                    bf.addView(ctl, fl);
                    LinearLayout ctl2 = new LinearLayout(this);
                    ctl2.setOrientation(LinearLayout.HORIZONTAL);
                    ctl2.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                    String[] lab2 = {"الخط \u2212", "الخط +"};
                    final int[] dl2 = {-2, 2};
                    for (int q = 0; q < 2; q++) {
                        TextView cb = sizeChip(lab2[q]);
                        cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                        final int dd = dl2[q];
                        cb.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                stepPageFont(dd);
                            }
                        });
                        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 32));
                        cl.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
                        ctl2.addView(cb, cl);
                    }
                    FrameLayout.LayoutParams fl2 = new FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                            Gravity.RIGHT | Gravity.BOTTOM);
                    fl2.setMargins(0, 0, Ui.dp(this, 6), Ui.dp(this, 6));
                    bf.addView(ctl2, fl2);
                    column.addView(bf, new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, bhPx));
                } else {
                    column.addView(bi, new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, bhPx));
                }
            }
        }
        if (hasTexts) {
            column.addView(fontRow(), new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, stripH())));
            if (Data.pageHasBlockSizes(pageId)) {
                column.addView(ownSizeNote(), new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 19)));
            }
        }
        column.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        int counters = INLINE_COUNTERS.containsKey(pageId) ? 0 : page.optInt("counters", 0);
        if (counters > 0) {
            content.addView(countersRow(counters));
        }

        contentBox = content;
        fillContent();
        applyFind();

        // restore the saved reading position (feature-list: حفظ آخر موضع قراءة)
        /* 1.422: a topic opened from the side menu starts at the top, not at the last reading position */
        final int savedPos = getIntent().getBooleanExtra("top", false) ? 0 : Extras2.position(pageId);
        if (savedPos > 0) {
            scrollView.post(new Runnable() {
                @Override
                public void run() {
                    scrollView.scrollTo(0, savedPos);
                }
            });
        }

        if (keepScrollPage != null && keepScrollPage.equals(pageId) && keepScrollY >= 0) {
            final int ky = keepScrollY;
            keepScrollPage = null;
            keepScrollY = -1;
            scrollView.post(new Runnable() {
                @Override
                public void run() {
                    scrollView.scrollTo(0, ky);
                }
            });
        }

        // auto-advance / sequential reading: react at the bottom of the page
        scrollView.getViewTreeObserver().addOnScrollChangedListener(
                new android.view.ViewTreeObserver.OnScrollChangedListener() {
                    @Override
                    public void onScrollChanged() {
                        View child = scrollView.getChildAt(0);
                        if (child == null) {
                            return;
                        }
                        int diff = child.getBottom()
                                - (scrollView.getHeight() + scrollView.getScrollY());
                        if (diff <= Ui.dp(PageActivity.this, 4)) {
                            onReachedBottom();
                        }
                    }
                });

        // audio dock at the bottom, hidden until the audio icon opens it
        audioDock = new LinearLayout(this);
        audioDock.setOrientation(LinearLayout.VERTICAL);
        audioDock.setGravity(Gravity.BOTTOM);
        String audioOverride = page.optString("audioFile", "");
        JSONArray audio = page.optJSONArray("audio");
        if (audioOverride.length() > 0) {
            audioDock.addView(audioBar(audioOverride, page.optString("audioLabel", "")));
        } else if (audio != null) {
            for (int i = 0; i < audio.length(); i++) {
                JSONObject a = audio.optJSONObject(i);
                if (a != null) {
                    audioDock.addView(audioBar(a.optString("file", ""), a.optString("label", "")));
                }
            }
        }
        if (hasAudio) {
            audioDock.setVisibility(View.GONE);
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            blp.gravity = Gravity.BOTTOM;
            root.addView(audioDock, blp);
        }

        buildNarrBar(root);
        fabRoot = root;
        if (!previewMode) {
            StarFab.attach(this, root); // preview: read-only, no supervisor tools
        }
        fabShown = Data.adminSessionActive();
        setContentView(root);
        setTitle("");
    }

    /**
     * 1.458: comparison form for page and bar titles: no diacritics, no tatweel, alef forms and
     * ya/ta-marbuta folded, spacing unified. Used only to decide which drawn line repeats a title.
     */
    private static String normTitle(String s) {
        if (s == null) {
            return "";
        }
        String t = s.replaceAll("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]", "");
        t = t.replace('\u0623', '\u0627').replace('\u0625', '\u0627').replace('\u0622', '\u0627')
                .replace('\u0671', '\u0627').replace('\u0649', '\u064A').replace('\u0629', '\u0647');
        return t.replaceAll("[ \\t\\u00A0\\u200E\\u200F]+", " ").trim();
    }

    // ============================================================ narration (read aloud)
    // Overlay only: the page's own views and texts are untouched; highlights are spans
    // on the existing TextViews and are removed again when playback moves on.

    private static final class Seg {
        int block;
        int off;
        int len;
        TextView tv;
        CharSequence orig;
        String sig = "";
    }

    private final List<Seg> segs = new ArrayList<>();
    private LinearLayout narrBar;
    private TextView narrStatus;
    private TextView narrDlBtn;
    private TextView narrSpeed;
    private TextView narrFollowChip;
    private ImageView narrPlay;
    private LinearLayout narrControls;
    private ImageView narrIcon;
    private boolean narrOpen;
    private boolean narrAligned;
    private boolean narrFollow = true;
    private boolean narrDling;
    private int narrDlPct;
    private String narrErr = "";
    private int narrLastScrolled = -2;
    private final Handler narrTick = new Handler();
    private static final float[] NARR_SPEEDS = {0.75f, 1f, 1.25f, 1.5f};
    private final NarrService.Listener narrListener = new NarrService.Listener() {
        @Override
        public void onState() {
            narrRefresh();
        }
    };

    private ImageView narrIconView(int res, int dp, int tint) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        iv.setColorFilter(tint);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int p = Ui.dp(this, dp);
        iv.setPadding(p, p, p, p);
        return iv;
    }

    private TextView narrChip(String s) {
        TextView t = Ui.text(this, s, 13f, 0xFFE0B84A);
        t.setTypeface(Data.typeface());
        t.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(Ui.dp(this, 14));
        g.setStroke(Ui.dp(this, 1), 0xAAE0B84A);
        g.setColor(0x22E0B84A);
        t.setBackground(g);
        t.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        return t;
    }

    /** Gold audio icon for the page strip; shown only when the page has narration. */
    private View narrStripIcon() {
        narrIcon = narrIconView(R.drawable.ic_nar_wave, 6, lum(effectiveBg()) > 140 ? 0xFF0E4A38 : 0xFFE0B84A);
        // always visible (Fathy 46272343); a page without audio answers with a short message
        narrIcon.setVisibility(View.VISIBLE);
        narrIcon.setContentDescription("قراءة بالصوت");
        narrIcon.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (hasAudio && audioDock != null && !Narr.has(PageActivity.this, pageId)) {
                    audioDock.setVisibility(audioDock.getVisibility() == View.GONE ? View.VISIBLE : View.GONE);
                    return;
                }
                if (audioDock != null && hasAudio) {
                    audioDock.setVisibility(View.GONE);
                }
                if (Narr.has(PageActivity.this, pageId)) {
                    narrSetOpen(!narrOpen);
                    if (narrOpen && !Narr.downloaded(PageActivity.this, pageId)) {
                        narrTapDownload(); // tap = download this page's audio, then it plays
                    }
                    return;
                }
                toast("جارٍ التحقق من الصوت…");
                Narr.refreshIndex(PageActivity.this, true, new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed()) {
                            return;
                        }
                        if (Narr.has(PageActivity.this, pageId)) {
                            narrSetOpen(true);
                            if (!Narr.downloaded(PageActivity.this, pageId)) {
                                narrTapDownload();
                            }
                        } else {
                            toast("الصوت غير متاح لهذه الصفحة بعد");
                        }
                    }
                });
            }
        });
        Narr.refreshIndex(this, false, null);
        return narrIcon;
    }

    private void buildNarrBar(FrameLayout root) {
        narrBar = new LinearLayout(this);
        narrBar.setOrientation(LinearLayout.VERTICAL);
        narrBar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFF062014);
        bg.setCornerRadii(new float[]{Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20), 0, 0, 0, 0});
        bg.setStroke(Ui.dp(this, 1), 0x88E0B84A);
        narrBar.setBackground(bg);
        narrBar.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 10));
        narrBar.setClickable(true);

        narrStatus = Ui.text(this, "", 13f, 0xFFF5F0E1);
        narrStatus.setTypeface(Data.typeface());
        narrStatus.setGravity(Gravity.CENTER);
        narrStatus.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        narrBar.addView(narrStatus, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        narrDlBtn = narrChip("تنزيل");
        narrDlBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.gravity = Gravity.CENTER_HORIZONTAL;
        dlp.topMargin = Ui.dp(this, 6);
        narrBar.addView(narrDlBtn, dlp);
        narrDlBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                narrStartDownload();
            }
        });

        narrControls = new LinearLayout(this);
        narrControls.setOrientation(LinearLayout.HORIZONTAL);
        narrControls.setGravity(Gravity.CENTER_VERTICAL);
        narrControls.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        ImageView close = narrIconView(R.drawable.ic_nar_close, 10, 0xFFB9C7BF);
        narrControls.addView(close, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                narrSetOpen(false);
            }
        });
        narrControls.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        ImageView prev = narrIconView(R.drawable.ic_nar_prev, 10, 0xFFF5F0E1);
        narrControls.addView(prev, new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46)));
        prev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                narrFollow = true;
                if (NarrService.loaded(pageId) && NarrService.cur >= 0) {
                    NarrService.prev(PageActivity.this);
                }
            }
        });
        narrPlay = narrIconView(R.drawable.ic_nar_play, 12, 0xFF062014);
        android.graphics.drawable.GradientDrawable pg = new android.graphics.drawable.GradientDrawable();
        pg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        pg.setColor(0xFFE0B84A);
        narrPlay.setBackground(pg);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56));
        plp.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        narrControls.addView(narrPlay, plp);
        narrPlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                narrFollow = true;
                narrToggle();
            }
        });
        ImageView next = narrIconView(R.drawable.ic_nar_next, 10, 0xFFF5F0E1);
        narrControls.addView(next, new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46)));
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                narrFollow = true;
                if (NarrService.loaded(pageId) && NarrService.cur >= 0) {
                    NarrService.next(PageActivity.this);
                }
            }
        });
        narrControls.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        narrSpeed = narrChip("1x");
        narrControls.addView(narrSpeed, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        narrSpeed.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int k = 0;
                for (int i = 0; i < NARR_SPEEDS.length; i++) {
                    if (Math.abs(NARR_SPEEDS[i] - NarrService.speed) < 0.01f) {
                        k = i;
                    }
                }
                NarrService.setSpeed(NARR_SPEEDS[(k + 1) % NARR_SPEEDS.length]);
            }
        });
        narrBar.addView(narrControls, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        narrFollowChip = narrChip("تتبع");
        narrFollowChip.setVisibility(View.GONE);
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        flp.bottomMargin = Ui.dp(this, 128);
        narrFollowChip.setBackgroundColor(0xEE062014);
        android.graphics.drawable.GradientDrawable fg = new android.graphics.drawable.GradientDrawable();
        fg.setCornerRadius(Ui.dp(this, 16));
        fg.setStroke(Ui.dp(this, 1), 0xFFE0B84A);
        fg.setColor(0xEE062014);
        narrFollowChip.setBackground(fg);
        narrFollowChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                narrFollow = true;
                narrLastScrolled = -2;
                narrRefresh();
            }
        });

        narrBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.BOTTOM;
        root.addView(narrBar, blp);
        root.addView(narrFollowChip, flp);
    }

    private void narrSetOpen(boolean open) {
        narrOpen = open;
        if (narrBar == null) {
            return;
        }
        narrBar.setVisibility(open ? View.VISIBLE : View.GONE);
        if (contentBox != null) {
            int b = Ui.dp(this, open ? 170 : 90);
            contentBox.setPadding(contentBox.getPaddingLeft(), contentBox.getPaddingTop(),
                    contentBox.getPaddingRight(), b);
        }
        if (open) {
            narrErr = "";
            narrFollow = true;
            narrLastScrolled = -2;
            if (Narr.downloaded(this, pageId)) {
                narrLoadNow();
            }
        } else {
            narrClearHighlights();
        }
        narrRefresh();
    }

    private void narrLoadNow() {
        if (!NarrService.load(this, pageId, Data.pageLabel(pageId))) {
            narrErr = "ملف الصوت تالف. نزّله تاني";
            return;
        }
        narrAligned = narrCheckAligned();
    }

    private final java.util.HashMap<Integer, int[]> narrMap = new java.util.HashMap<>();

    private static String sha256Hex(String body) throws Exception {
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        StringBuilder sb = new StringBuilder();
        for (byte x : md.digest(body.getBytes("UTF-8"))) {
            sb.append(String.format("%02x", x));
        }
        return sb.toString();
    }

    /** raw index -> index in the cleaned text (the cleaned text is the raw one with chars removed). */
    private static int[] narrBuildMap(String raw, String clean) {
        int[] m = new int[raw.length() + 1];
        int j = 0;
        for (int i = 0; i < raw.length(); i++) {
            m[i] = j;
            if (j < clean.length() && raw.charAt(i) == clean.charAt(j)) {
                j++;
            }
        }
        m[raw.length()] = j;
        return m;
    }

    private int narrPos(int block, int rawPos) {
        int[] m = narrMap.get(block);
        if (m == null) {
            return rawPos;
        }
        return m[Math.max(0, Math.min(rawPos, m.length - 1))];
    }

    /** Highlights need the on-screen text to be what was narrated. Some packs (emam, nasab) were
     *  narrated from the shipped raw text; the app shows it with marks removed, so offsets are remapped. */
    private boolean narrCheckAligned() {
        narrMap.clear();
        try {
            JSONArray bl = NarrService.man.optJSONArray("blocks");
            if (bl == null) {
                return false;
            }
            for (int i = 0; i < bl.length(); i++) {
                JSONObject b = bl.getJSONObject(i);
                int bi = b.getInt("b");
                String body = Data.text(pageId, bi);
                String want = b.optString("sha256", "");
                if (sha256Hex(body).equalsIgnoreCase(want)) {
                    continue;
                }
                String raw = Data.rawText(pageId, bi);
                if (raw.length() > 0 && sha256Hex(raw).equalsIgnoreCase(want)) {
                    narrMap.put(bi, narrBuildMap(raw, body));
                    continue;
                }
                return false;
            }
            return true;
        } catch (Throwable e) {
            return false;
        }
    }


    private void narrToggle() {
        if (!Narr.downloaded(this, pageId)) {
            narrStartDownload();
            return;
        }
        if (!NarrService.loaded(pageId)) {
            narrLoadNow();
        }
        if (!NarrService.loaded(pageId)) {
            narrRefresh();
            return;
        }
        if (NarrService.cur < 0) {
            int s = NarrService.savedPos(this, pageId);
            if (scrollView != null && scrollView.getScrollY() == 0 && s >= NarrService.count()) {
                s = 0;
            }
            NarrService.play(this, s);
        } else {
            NarrService.toggle(this);
        }
    }

    /** Wi-Fi: download at once. Mobile data: ask first (Fathy 46281985), then download on OK. */
    /** "إبلاغ عن عطل أو إضافة مقترح" (Fathy 46330795): the text goes to the admin inbox. */
    private void feedbackDialog() {
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setHint("اكتب العطل أو المقترح هنا");
        et.setHintTextColor(0x88F5F0E1);
        et.setTextColor(0xFFF5F0E1);
        et.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 17);
        et.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        et.setGravity(Gravity.TOP | Gravity.START);
        et.setMinLines(4);
        et.setMaxLines(8);
        et.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1000)});
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        new ImgBuilder(this).setTitle("إبلاغ عن عطل أو إضافة مقترح").setView(et)
                .setPositiveButton("موافق", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        String t = et.getText().toString().trim();
                        if (t.length() < 3) {
                            toast("اكتب رسالة أطول قليلًا");
                            return;
                        }
                        if (Feedback.coolingDown(PageActivity.this)) {
                            toast("استنى شوية قبل إرسال بلاغ تاني");
                            return;
                        }
                        Feedback.send(PageActivity.this, t, getPageId(), new Feedback.Done() {
                            @Override
                            public void done(boolean ok, String err, org.json.JSONArray items) {
                                toast(ok ? "وصلت رسالتك. جزاك الله خيرًا" : Feedback.errText(err));
                            }
                        });
                    }
                }).setNegativeButton("إلغاء", null).show();
    }

    private void narrTapDownload() {
        if (Data.onWifi(this)) {
            Narr.mobileOk = false;
            narrStartDownload();
            return;
        }
        ImgDialog.confirm(this, "تنزيل الصوت",
                "تأكد أنك متصل بالواي فاي. إذا كنت تريد تنزيل الصوت الآن على بيانات الهاتف فاضغط موافق.",
                "موافق", "إلغاء", new Runnable() {
                    @Override
                    public void run() {
                        Narr.mobileOk = true;
                        narrStartDownload();
                    }
                });
    }

    private void narrStartDownload() {
        if (narrDling) {
            return;
        }
        narrDling = true;
        narrDlPct = 0;
        narrErr = "";
        narrRefresh();
        final long total = Math.max(1, Narr.bytesOf(this, pageId));
        new Thread(new Runnable() {
            @Override
            public void run() {
                String err = "";
                try {
                    Narr.downloadPage(PageActivity.this, pageId, new Narr.Progress() {
                        @Override
                        public void bytes(long n) {
                            final int pct = (int) Math.min(99, n * 100 / total);
                            if (pct != narrDlPct) {
                                narrDlPct = pct;
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        narrRefresh();
                                    }
                                });
                            }
                        }
                    });
                } catch (Throwable e) {
                    err = "wifi-only".equals(e.getMessage())
                            ? "التنزيل مقصور على الواي فاي (من إعدادات الصوت)"
                            : "التنزيل مانجحش. اتأكد من النت وجرب تاني";
                    Data.log("narr dl: " + e);
                }
                Narr.mobileOk = false;
                final String fe = err;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        narrDling = false;
                        narrErr = fe;
                        if (!isDestroyed() && fe.length() == 0) {
                            narrLoadNow();
                            narrRefresh();
                            narrToggle();
                        } else if (!isDestroyed()) {
                            narrRefresh();
                        }
                    }
                });
            }
        }).start();
    }

    private static String narrClock(long ms) {
        long s = ms / 1000;
        return (s / 60) + ":" + String.format("%02d", s % 60);
    }

    private void narrRefresh() {
        if (narrBar == null || isDestroyed()) {
            return;
        }
        narrTick.removeCallbacksAndMessages(null);
        if (!narrOpen) {
            narrFollowChip.setVisibility(View.GONE);
            return;
        }
        boolean have = Narr.downloaded(this, pageId);
        boolean loaded = NarrService.loaded(pageId);
        narrDlBtn.setVisibility(!have && !narrDling ? View.VISIBLE : View.GONE);
        narrControls.setVisibility(have ? View.VISIBLE : View.GONE);
        if (!have) {
            if (narrDling) {
                narrStatus.setText("جاري التنزيل... " + narrDlPct + "%");
            } else if (narrErr.length() > 0) {
                narrStatus.setText(narrErr);
                narrDlBtn.setText("جرب تاني");
            } else {
                long b = Narr.bytesOf(this, pageId);
                narrStatus.setText("الصوت لازم يتنزل مرة واحدة على الموبايل"
                        + (b > 0 ? " (" + Narr.size(b) + ")" : ""));
                narrDlBtn.setText("تنزيل وتشغيل");
            }
            narrFollowChip.setVisibility(View.GONE);
            return;
        }
        if (!loaded) {
            narrLoadNow();
            loaded = NarrService.loaded(pageId);
        }
        boolean playing = loaded && NarrService.playing;
        narrPlay.setImageResource(playing ? R.drawable.ic_nar_pause : R.drawable.ic_nar_play);
        String sp = NarrService.speed == 1f ? "1x" : (NarrService.speed + "x");
        narrSpeed.setText(sp);
        if (!loaded) {
            narrStatus.setText(narrErr.length() > 0 ? narrErr : "");
            return;
        }
        int n = NarrService.count();
        int c = NarrService.cur;
        String st;
        if (c >= 0) {
            st = (c + 1) + " من " + n + "  ·  " + narrClock(NarrService.elapsedMs()) + " / "
                    + narrClock(NarrService.totalMs());
        } else {
            st = n + " مقطع  ·  " + narrClock(NarrService.totalMs());
        }
        if (!narrAligned) {
            st += "\nالنص اتعدّل عن المقروء، فالتظليل متوقف";
        }
        narrStatus.setText(st);
        narrFollowChip.setVisibility(!narrFollow && playing ? View.VISIBLE : View.GONE);
        narrHighlight();
        if (playing) {
            narrTick.postDelayed(new Runnable() {
                @Override
                public void run() {
                    narrRefresh();
                }
            }, 1000);
        }
    }

    private void narrClearHighlights() {
        for (Seg s : segs) {
            if (s.sig.length() > 0) {
                s.tv.setText(s.orig);
                s.sig = "";
            }
        }
    }

    private int[] narrOverlap(Seg s, JSONObject k) {
        if (k == null || k.optInt("b", 0) != s.block) {
            return null;
        }
        int a = Math.max(s.off, narrPos(s.block, k.optInt("start", 0)));
        int b = Math.min(s.off + s.len, narrPos(s.block, k.optInt("end", 0)));
        if (b <= a) {
            return null;
        }
        return new int[]{a - s.off, b - s.off};
    }

    private void narrHighlight() {
        if (!narrAligned || !NarrService.loaded(pageId)) {
            narrClearHighlights();
            return;
        }
        int c = NarrService.cur;
        if (c < 0) {
            narrClearHighlights();
            return;
        }
        JSONObject cur = NarrService.chunk(c);
        JSONObject nxt = NarrService.chunk(c + 1);
        Seg first = null;
        int firstLocal = 0;
        for (Seg s : segs) {
            int[] a = narrOverlap(s, cur);
            int[] b = narrOverlap(s, nxt);
            String sig = (a == null ? "-" : a[0] + "_" + a[1]) + "|" + (b == null ? "-" : b[0] + "_" + b[1]);
            if (a != null && first == null) {
                first = s;
                firstLocal = a[0];
            }
            if (sig.equals(s.sig) || (a == null && b == null && s.sig.length() == 0)) {
                continue;
            }
            if (a == null && b == null) {
                s.tv.setText(s.orig);
                s.sig = "";
                continue;
            }
            android.text.SpannableString sp = new android.text.SpannableString(s.orig);
            if (b != null) {
                sp.setSpan(new android.text.style.BackgroundColorSpan(0x26E0B84A), b[0], b[1],
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (a != null) {
                sp.setSpan(new android.text.style.BackgroundColorSpan(0x77E0B84A), a[0], a[1],
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            s.tv.setText(sp);
            s.sig = sig;
        }
        if (first != null && narrFollow && c != narrLastScrolled && scrollView != null) {
            narrLastScrolled = c;
            final Seg f = first;
            final int fl = firstLocal;
            scrollView.post(new Runnable() {
                @Override
                public void run() {
                    int y = 0;
                    View v = f.tv;
                    while (v != null && v != contentBox) {
                        y += v.getTop();
                        v = (View) v.getParent();
                    }
                    if (f.tv.getLayout() != null) {
                        y += f.tv.getLayout().getLineTop(f.tv.getLayout().getLineForOffset(
                                Math.min(fl, f.tv.length())));
                    }
                    scrollView.smoothScrollTo(0, Math.max(0, y - scrollView.getHeight() / 5));
                }
            });
        }
    }

    /** Tap a paragraph (while the player bar is open) to start reading from there. */
    private void narrJump(Seg s, float x, float y) {
        if (!narrOpen || !narrAligned || !NarrService.loaded(pageId)) {
            return;
        }
        int ch = s.tv.getOffsetForPosition(x, y);
        int pos = s.off + Math.max(0, Math.min(ch, s.len));
        for (int i = 0; i < NarrService.count(); i++) {
            JSONObject k = NarrService.chunk(i);
            if (k.optInt("b", 0) == s.block && pos >= narrPos(s.block, k.optInt("start", 0)) && pos < narrPos(s.block, k.optInt("end", 0))) {
                narrFollow = true;
                narrLastScrolled = -2;
                NarrService.play(this, i);
                return;
            }
        }
    }

    /** A banner uploaded from the phone lives in the overlay, not in the shipped assets. */
    private Bitmap loadSampledOrOverlay(String path, int reqW) {
        try {
            File f = Data.overlayFile(path);
            if (f != null) {
                BitmapFactory.Options probe = new BitmapFactory.Options();
                probe.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getAbsolutePath(), probe);
                int sample = 1;
                while (reqW > 0 && probe.outWidth / sample > reqW * 2) {
                    sample *= 2;
                }
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = sample;
                o.inPreferredConfig = Bitmap.Config.RGB_565;
                return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            }
        } catch (Throwable ignored) {
        }
        return loadSampled(path, reqW);
    }

    private Bitmap decodeAsset(String path) {
        java.io.InputStream in = null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            /* Fix #6: this read the APK's assets only, so a picture that arrived in a content pack
               never showed up. Data.assetOpen serves files/content first and the APK after it,
               the same rule every other reader uses. */
            in = Data.assetOpen(this, path);
            return BitmapFactory.decodeStream(in, null, o);
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private View textView(JSONObject t, final int index) {
        // A block appended by the on-device editor has no shipped style object, so t
        // (and style) can be null: every lookup below has to survive that.
        JSONObject style = null;
        if (t != null) {
            try {
                style = t.optJSONObject("style");
            } catch (Throwable ignored) {
            }
        }
        float padDp = style == null ? 8f : (float) style.optDouble("pad", 8);
        boolean center = (style != null && style.optBoolean("center", false)) || Data.textAlign() == 1;
        // 1.430 (Fathy): a block the reader aligned itself wins over the shipped centring.
        final int ownAlign = Data.align(pageId, index);
        if (ownAlign == 0) {
            center = false;
        } else if (ownAlign == 1) {
            center = true;
        }
        float size = Data.pageFontSize(pageId);
        if (size <= 0) {
            size = Data.fontSize();
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        String body;
        try {
            body = Data.text(pageId, index);
        } catch (Throwable e) {
            body = "";
        }
        if (body == null) {
            body = "";
        }
        // 189 of the 252 page texts end with 2..30 blank lines; drawn as they are they leave a
        // tall empty band above «معاني الكلمات» (the gap on الجوهرة النورانية). Trim the trailing
        // blank lines for display only: the stored text and the admin editor keep it as it is.
        body = body.replaceAll("[ \\t\\u00A0\\r\\n]+$", "");
        /* 1.457 (audit 1.9): «قال :» and «قالوا :» carry a space before the colon in the data.
           The stored text stays untouched; only what is drawn is cleaned. */
        body = body.replaceAll("[ \\t\\u00A0]+:", ":");
        if (index == 0) {
            /* 1.457 (audit 1.9): the page title is already in the cover image, and the same words
               were drawn again as the first line of the text. Drop that one line for display. */
            /* 1.458 (audit 1.9): the same words also sit in the reader's top bar, and 1.457 only
               compared them with the stored page title, so a page whose bar text differs kept the
               repeated line. Compare the first three lines against both the stored page title and
               the bar text, normalised; only the matching line goes, and only from what is drawn. */
            /* 1.459 (Main): a stored title only. Data.pageTitle falls back to a name built from the
               page's own first line (twasl, vbn have no stored title), and comparing against that
               deleted real text. With no stored title nothing is dropped. */
            java.util.List<String> wanted = new java.util.ArrayList<>();
            String tTitle = normTitle(Data.storedTitle(pageId));
            if (tTitle.length() >= 3) {
                wanted.add(tTitle);
            }
            String tBar = normTitle(Data.barTitle(pageId));
            if (tBar.length() >= 3 && !wanted.contains(tBar)) {
                wanted.add(tBar);
            }
            if (!wanted.isEmpty()) {
                String[] lines = body.split("\n", -1);
                StringBuilder kept = new StringBuilder();
                boolean firstKept = true;
                boolean dropped = false;
                int seen = 0;
                for (int i = 0; i < lines.length; i++) {
                    String lineNorm = normTitle(lines[i]);
                    if (!dropped && seen < 3 && lineNorm.length() > 0) {
                        seen++;
                        if (wanted.contains(lineNorm)) {
                            dropped = true;
                            continue;
                        }
                    }
                    if (!firstKept) {
                        kept.append('\n');
                    }
                    kept.append(lines[i]);
                    firstKept = false;
                }
                if (dropped) {
                    body = kept.toString();
                }
            }
        }
        // 1.428 (Fathy): the source pages carry long runs of spaces/NBSP right before a full
        // stop, so the TextView breaks the line and the dot ends up alone. Join the dot to the
        // word before it, and drop a line that holds nothing but a dot, for display only: the
        // stored text and the admin editor keep it as it is.
        body = body.replaceAll("[ \\t\\u00A0]{2,}\\.", ".");
        body = body.replaceAll("(?m)^[ \\t\\u00A0]*\\.[ \\t\\u00A0]*\\n", "");
        renderedChars += body.length();
        Data.log("render " + pageId + " #" + index + " len=" + body.length() + " head="
                + body.substring(0, Math.min(60, body.length())).replace('\n', '|'));
        boolean bold = style == null || style.optBoolean("bold", true);
        // 1.489: a block's own look from the published st|page|index item wins over the shipped one.
        JSONObject ownLook = Data.blockStyle(pageId, index);
        if (ownLook != null) {
            float ownSize = (float) ownLook.optDouble("s", 0);
            if (ownSize > 0) {
                size = ownSize;
            }
            if (ownLook.has("b")) {
                bold = ownLook.optInt("b", 0) == 1;
            }
        }
        int chunk = 12000;
        // split-long mode (section 2): render each paragraph as its own view
        java.util.List<String> pieces = new java.util.ArrayList<>();
        java.util.List<Integer> pieceStarts = new java.util.ArrayList<>();
        if (Data.splitLong() && body.contains("\n\n")
                && !(pageId.equals("a22") && index == 0 && body.indexOf("450 مره") >= 0)) {
            int sidx = 0;
            while (true) {
                int sj = body.indexOf("\n\n", sidx);
                String p = sj < 0 ? body.substring(sidx) : body.substring(sidx, sj);
                if (p.trim().length() > 0) {
                    pieces.add(p);
                    pieceStarts.add(sidx);
                }
                if (sj < 0) {
                    break;
                }
                sidx = sj + 2;
            }
        } else if (pageId.equals("a22") && index == 0 && body.indexOf("450 مره") >= 0) {
            // two pieces: up to the end of the "(450 مره)" line, then the rest; the counter goes between
            int ln = body.indexOf('\n', body.indexOf("450 مره"));
            if (ln < 0) {
                pieces.add(body);
                pieceStarts.add(0);
            } else {
                pieces.add(body.substring(0, ln));
                pieceStarts.add(0);
                pieces.add(body.substring(ln));
                pieceStarts.add(ln);
            }
        } else {
            pieces.add(body);
            pieceStarts.add(0);
        }
        int extraGap = Ui.dp(this, Data.paragraphSpacing());
        for (int pi = 0; pi < pieces.size(); pi++) {
            String piece = pieces.get(pi);
            int from = 0;
            while (from < piece.length() || from == 0) {
            int to = Math.min(piece.length(), from + chunk);
            if (to < piece.length()) {
                int br = piece.lastIndexOf('\n', to);
                if (br > from + 2000) {
                    to = br + 1;
                }
            }
            TextView tv = new TextView(this);
            tv.setTag("awrad_block"); // lets the spell checker (admin) scan + persist this block
            tv.setText(pageId.equals("anfas") ? styleAnfas(piece.substring(from, to)) : piece.substring(from, to));
            final Seg seg = new Seg();
            seg.block = index;
            seg.off = pieceStarts.get(pi) + from;
            seg.len = to - from;
            seg.tv = tv;
            seg.orig = tv.getText();
            segs.add(seg);
            final float[] lastTouch = new float[2];
            tv.setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View v, android.view.MotionEvent e) {
                    lastTouch[0] = e.getX();
                    lastTouch[1] = e.getY();
                    return false;
                }
            });
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
            tv.setTextColor(readerTextColor());
            if (ownLook != null) {
                String ownColor = ownLook.optString("c", "");
                if (ownColor.length() > 0) {
                    try {
                        tv.setTextColor(android.graphics.Color.parseColor(ownColor));
                    } catch (Throwable ignored) {
                    }
                }
            }
            tv.setTypeface(Data.typeface(), bold ? Typeface.BOLD : Typeface.NORMAL);
            tv.setTextDirection(View.TEXT_DIRECTION_RTL);
            int al = Data.textAlign();
            tv.setGravity(ownAlign == 2 ? (Gravity.LEFT | Gravity.TOP)
                    : (center ? Gravity.CENTER : (Gravity.RIGHT | Gravity.TOP)));
            if (al == 3 && android.os.Build.VERSION.SDK_INT >= 26) {
                tv.setJustificationMode(android.text.Layout.JUSTIFICATION_MODE_INTER_WORD);
            }
            tv.setLineSpacing(0f, Data.lineSpacing());
            tv.setTextIsSelectable(!Data.adminSessionActive());
            tv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    // admin session: tap the text and edit it right here, in place
                    if (Data.adminSessionActive()) {
                        startInlineEdit(index);
                    } else {
                        narrJump(seg, lastTouch[0], lastTouch[1]);
                    }
                }
            });
            int p = Ui.dp(this, padDp);
            tv.setPadding(p, p, p, p);
            tv.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    if (Data.adminSessionActive()) {
                        startInlineEdit(index);
                        return true;
                    }
                    return false;
                }
            });
            box.addView(tv);
            if (pageId.equals("a22") && index == 0 && piece.indexOf("450 مره") >= 0) {
                box.addView(inlineCounter(0, 450));
            }
            if (to >= piece.length()) {
                break;
            }
            from = to;
            }
            if (extraGap > 0 && pi < pieces.size() - 1) {
                View gap = new View(this);
                box.addView(gap, new LinearLayout.LayoutParams(1, extraGap));
            }
        }
        // paragraph spacing (section 2): extra air under the whole block
        if (extraGap > 0) {
            box.setPadding(0, 0, 0, extraGap / 2);
        }
        return box;
    }

    // ------------------------------------------------------------- page content

    /** مربعات ميزان الأسماء في أعلى صفحة الورد (صفحة فيها عدادات فقط). */
    private void addNameScaleBoxes() {
        try {
            if (getIntent().getBooleanExtra("nstest", false)) {
                NameScale.selfTest();
            }
            boolean wird = page != null
                    && (page.optInt("counters", 0) > 0 || INLINE_COUNTERS.containsKey(pageId));
            if (!wird && !getIntent().getBooleanExtra("nstest", false)) {
                return;
            }
            final String user = Data.username();
            if (user.length() == 0) {
                return;
            }
            NameScale.Match m = NameScale.cached(user);
            if (m == null) {
                NameScale.ensure(user, new Runnable() {
                    @Override
                    public void run() {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (!isFinishing() && !isDestroyed() && contentBox != null) {
                                    fillContent();
                                }
                            }
                        });
                    }
                });
                return;
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            row.setGravity(Gravity.CENTER);
            int p8 = Ui.dp(this, 8);
            for (int i = 0; i < m.names.length; i++) {
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER);
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setColor(Theme.cardTop());
                bg.setCornerRadius(Ui.dp(this, 10));
                bg.setStroke(Ui.dp(this, 1), Theme.GOLD);
                cell.setBackground(bg);
                cell.setPadding(p8, Ui.dp(this, 6), p8, Ui.dp(this, 6));
                TextView nm = Ui.text(this, m.names[i], 16f, Theme.GOLD);
                nm.setTypeface(Typeface.DEFAULT_BOLD);
                nm.setGravity(Gravity.CENTER);
                TextView w = Ui.text(this, String.valueOf(m.values[i]), 14f, 0xFF000000);
                w.setGravity(Gravity.CENTER);
                cell.addView(nm);
                cell.addView(w);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
                row.addView(cell, lp);
            }
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rl.setMargins(0, Ui.dp(this, 8), 0, Ui.dp(this, 10));
            contentBox.addView(row, rl);
        } catch (Throwable e) {
            Data.log("name scale boxes failed: " + e);
        }
    }

    /** Renders every text block (with any images inserted after it) and the photo list. */
    private void fillContent() {
        if (contentBox == null) {
            return;
        }
        contentBox.removeAllViews();
        // 1.494 (Fathy 80098286): the two name-scale boxes (الجبار 206 / الرؤوف 292)
        // are off. The method stays for the day he wants them back; nothing else draws them.
        gallery.clear();
        gallerySrc.clear();
        galleryIdx.clear();
        final int myGen = ++fillGen;
        int pendingPhotos = 0;
        if (Extras.readingMode()) {
            Extras.setReadingMode(false); // the hidden strip trapped font size (batch F)
        }
        try {
            JSONArray tx0 = page == null ? null : page.optJSONArray("texts");
            boolean bad = false;
            for (int q = 0; tx0 != null && q < tx0.length(); q++) {
                String orig = Data.originalText(pageId, q);
                if (Data.isEdited(pageId, q) && orig.length() >= 300
                        && Data.text(pageId, q).trim().length() < orig.length() / 10) {
                    bad = true;
                }
            }
            if (bad) {
                TextView warn = Ui.chip(this, "نص هذه الصفحة معدَّل ويبدو ناقصًا. اضغط هنا لاستعادة النص الأصلي", 0xFF7A1F1F);
                warn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Data.restorePage(pageId);
                        toast("تمت استعادة النص الأصلي");
                        recreateKeepingScroll();
                    }
                });
                contentBox.addView(warn, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            }
        } catch (Throwable ignored) {
        }

        blockViews.clear();
        segs.clear();
        narrLastScrolled = -2;
        renderedChars = 0;
        JSONArray texts = page == null ? null : page.optJSONArray("texts");
        if (texts != null) {
            for (int i = 0; i < texts.length(); i++) {
                Object el = texts.opt(i);
                View v = null;
                if (el instanceof JSONObject) {
                    v = textView((JSONObject) el, i);
                } else if (el instanceof String && ((String) el).length() > 0) {
                    // A block appended by the on-device editor: plain text, default style.
                    v = textView(null, i);
                }
                if (v != null) {
                    blockViews.put(i, v);
                    contentBox.addView(v);
                }
                addInlineImages(i);
                int tgt = inlineCounterTarget(i);
                if (tgt >= 0) {
                    contentBox.addView(inlineCounter(i, tgt));
                }
            }
        }
        if (isMushafPage()) {
            addQuranText();
        }
        JSONArray images = page == null ? null : page.optJSONArray("images");
        if (images != null && !isMushafPage()) {
            final boolean mushaf = isMushafPage();
            int photoW = mushaf ? getResources().getDisplayMetrics().widthPixels
                    : (int) (getResources().getDisplayMetrics().widthPixels * 0.85f);
            boolean admin = Data.adminSessionActive();
            for (int i = 0; i < images.length(); i++) {
                final String path = images.optString(i, "");
                if (path.length() == 0) {
                    continue;
                }
                final int index = i;
                JSONObject edit = Data.pageImageEdit(pageId, i);
                boolean deleted = edit != null && edit.optBoolean("deleted", false);
                String repl = edit == null ? "" : edit.optString("file", "");
                boolean placeholder = "img/default_image.webp".equals(path);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                        photoW, LinearLayout.LayoutParams.WRAP_CONTENT);
                ilp.gravity = Gravity.CENTER_HORIZONTAL;
                ilp.setMargins(0, mushaf ? 0 : Ui.dp(this, 8), 0, mushaf ? 0 : Ui.dp(this, 8));
                if (deleted) {
                    // Hidden for readers; admin sees a restorable stub (Fathy, 29362743).
                    if (admin) {
                        contentBox.addView(imageStub("صورة محذوفة - اضغط للاستعادة أو الاستبدال",
                                photoW, index, path), ilp);
                    }
                    continue;
                }
                if (placeholder) {
                    // The blank gray square: never show it to readers; admin taps to replace.
                    if (admin) {
                        contentBox.addView(imageStub("صورة فارغة - اضغط لرفع صورة",
                                photoW, index, path), ilp);
                    }
                    continue;
                }
                ImageView iv = new ImageView(this);
                iv.setAdjustViewBounds(true);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                File f = repl.length() > 0 ? Data.overlayFile(repl) : Data.overlayFile(path);
                if (f == null && !admin) {
                    // asset photo for a reader: decode off the UI thread, the page opens at once
                    pendingPhotos++;
                    final ImageView aiv = new ImageView(this);
                    aiv.setAdjustViewBounds(true);
                    aiv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    contentBox.addView(aiv, ilp);
                    final int photoReq = 900;
                    PHOTO_POOL.execute(new Runnable() {
                        @Override
                        public void run() {
                            final Bitmap ab = loadSampled(path, photoReq);
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    if (isFinishing() || isDestroyed() || myGen != fillGen) {
                                        return;
                                    }
                                    if (ab == null) {
                                        aiv.setVisibility(View.GONE);
                                        return;
                                    }
                                    aiv.setImageBitmap(ab);
                                    int pos = 0;
                                    while (pos < galleryIdx.size() && galleryIdx.get(pos) < index) {
                                        pos++;
                                    }
                                    if (galleryIdx.size() == gallery.size()) {
                                        gallery.add(pos, ab);
                                        gallerySrc.add(pos, "asset:" + path);
                                        galleryIdx.add(pos, index);
                                    }
                                    aiv.setOnClickListener(new View.OnClickListener() {
                                        @Override
                                        public void onClick(View v) {
                                            if (Data.adminSessionActive()) {
                                                imageMenu(index, path);
                                            } else {
                                                zoom(ab);
                                            }
                                        }
                                    });
                                }
                            });
                        }
                    });
                    continue;
                }
                Bitmap b = null;
                try {
                    b = f != null ? decodeFileSampled(f.getAbsolutePath(), 900)
                            : loadSampled(path, 900);
                } catch (Throwable ignored) {
                }
                if (b != null) {
                    iv.setImageBitmap(b);
                    final Bitmap zoomBmp = b;
                    gallery.add(b);
                    gallerySrc.add(f != null ? "file:" + f.getAbsolutePath() : "asset:" + path);
                    galleryIdx.add(index);
                    iv.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (Data.adminSessionActive()) {
                                imageMenu(index, path);
                            } else {
                                zoom(zoomBmp);
                            }
                        }
                    });
                    contentBox.addView(iv, ilp);
                }
            }
        }
        if (pageId.equals("nasab")) {
            addRelics();
        }
        addGharib();
        addNames();
        if (gallery.size() + pendingPhotos >= 3) {
            TextView dlAll = Ui.chip(this, "تنزيل كل الصور على الجهاز", 0xFF2E6F5E);
            dlAll.setGravity(Gravity.CENTER);
            dlAll.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (android.os.Build.VERSION.SDK_INT < 29) {
                        toast("حفظ الصور يحتاج أندرويد 10 أو أحدث");
                        return;
                    }
                    int ok = 0;
                    for (int q = 0; q < gallery.size(); q++) {
                        if (savePhoto(q)) {
                            ok++;
                        }
                    }
                    toast(ok > 0 ? "تم حفظ " + ok + " من " + gallery.size()
                            + " صورة في معرض الصور (Pictures/Awrad)" : "تعذر الحفظ");
                }
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            dlp.setMargins(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
            contentBox.addView(dlAll, 0, dlp);
        }
        boolean noTexts = texts == null || texts.length() == 0;
        boolean noImages = images == null || images.length() == 0;
        if (!noTexts && renderedChars == 0 && !Data.pageEdited(pageId)) {
            // A page that ships text but rendered none: say so instead of showing a blank
            // screen (this is what an unreadable asset or an invisible colour pair looked like).
            Data.log("page " + pageId + ": " + texts.length() + " blocks but no text rendered");
            TextView warn = Ui.textImg(this, "تعذر عرض نص هذه الصفحة. افتح شاشة المشرف ثم سجل الأخطاء وأرسل السطر الأخير.",
                    14f, 0xFF8D1B1B);
            warn.setGravity(Gravity.CENTER);
            warn.setPadding(0, Ui.dp(this, 24), 0, Ui.dp(this, 24));
            contentBox.addView(warn);
        }
        if (noTexts && noImages && !isMushafPage()) {
            if (scrollView != null) {
                scrollView.setBackgroundColor(0xFFB0BEC5);
            }
            TextView empty = Ui.text(this, getString(R.string.empty_page), 16f, 0xFF37474F);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, Ui.dp(this, 40), 0, 0);
            contentBox.addView(empty);
        }
        /* 1.492 (Fathy 77088178): the analysis is the last block of the page, under the wird
           text and under every block that follows it. It is read here, once, from the content
           pack, so it lands in the same place every time and after everything else; a page the
           pack has no analysis for draws nothing at all - no heading, no separator, no space. */
        /* 1.493: the analysis is read off the UI thread again, the way 1.448 did it, and kept in
           a small cache so a rebuilt page does not read and parse the same JSON on the main
           thread. The sequence guard drops a load a rebuilt page has already overtaken. */
        final String tId = pageId;
        final int tSeq = ++tahlilSeq;
        tahlilCacheSync();
        org.json.JSONObject cachedT;
        synchronized (TAHLIL_CACHE) { cachedT = TAHLIL_CACHE.get(tId); }
        if (cachedT != null) {
            try { addExplain(cachedT); } catch (Throwable e) { Data.log("tahlil: " + e); }
        } else if (ExplainActivity.has(this, tId)) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final org.json.JSONObject root = ExplainActivity.load(PageActivity.this, tId);
                    if (root != null) {
                        synchronized (TAHLIL_CACHE) { TAHLIL_CACHE.put(tId, root); }
                    }
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (root != null && tSeq == tahlilSeq && !isFinishing()
                                    && !isDestroyed() && contentBox != null) {
                                try { addExplain(root); } catch (Throwable e) { Data.log("tahlil: " + e); }
                            }
                        }
                    });
                }
            }, "tahlil-load").start();
        }
    }

    /**
     * "معاني الكلمات": dictionary meanings of the rare words of this wird, right under the
     * wird text inside the scrolling page. Every string comes from assets/gharib/<page>.json,
     * which a script fills verbatim from named dictionaries; nothing is typed by hand.
     * Hidden from readers until gharib/index.json says publish (admins always see it).
     */
    /**
     * 1.492 (Fathy 77088178): the page's analysis («التحليل») is the last block of the wird page,
     * under its text and everything that follows it, for every reader. It comes from the content
     * pack, tahlil/&lt;page&gt;.json, page by page. A page the pack has no analysis for draws no
     * section at all - no heading, no separator, no placeholder, no message.
     */
    /** 1.493: one parsed analysis per page, read once and reused on every rebuild. */
    private static final java.util.HashMap<String, org.json.JSONObject> TAHLIL_CACHE =
            new java.util.HashMap<String, org.json.JSONObject>();
    /**
     * 2.01 (Fathy 81926932 + 81942485): الكاش مربوط بإصدار حزمة المحتوى. قبل كده الصفحة اللي
     * اتفتحت قبل ما الحزمة تتحدّث كانت تفضل تعرض التحليل القديم من الكاش طول ما التطبيق شغال.
     */
    private static String tahlilCacheKey = null;

    /** بيفرّغ كاش التحليل لما إصدار المحتوى أو نسخة الأصول يتغير. */
    private static void tahlilCacheSync() {
        String key = Data.appliedContentVersion() + "/" + Data.contentBase();
        if (key.equals(tahlilCacheKey)) {
            return;
        }
        synchronized (TAHLIL_CACHE) {
            TAHLIL_CACHE.clear();
        }
        tahlilCacheKey = key;
    }
    /** bumped on every content build so a late load from an older build is dropped. */
    private int tahlilSeq;

    private void addExplain(org.json.JSONObject root) {
        try {
            if (root == null) {
                return;
            }
            View sep = new View(this);
            sep.setBackgroundColor(0x33C9A227);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1));
            slp.setMargins(0, Ui.dp(this, 20), 0, Ui.dp(this, 8));
            contentBox.addView(sep, slp);
            ExplainActivity.fill(this, contentBox, root, pageId, true);
        } catch (Throwable e) {
            Data.log("explain inline: " + e);
        }
    }

    private void addGharib() {
        try {
            boolean admin = Data.adminSessionActive() && !Extras.editLocked();
            boolean pub = false;
            try {
                pub = new org.json.JSONObject(Data.readAsset("gharib/index.json")).optBoolean("publish", false);
            } catch (Exception ignore) {
            }
            final org.json.JSONObject d = gharibData();
            if (d == null) {
                return;
            }
            // per-page publish: a page whose meanings were reviewed (rv=1) shows to readers on its own
            if (!pub && d.optInt("rv", 0) <= 0 && !Data.adminSessionActive()) {
                return;
            }
            JSONArray its = d.optJSONArray("items");
            // Fathy 61290447 + 61313551: readers get the block when the page has at least one
            // card, draft or not. A page that carries only the "unconfirmed" word list shows
            // nothing to a reader instead of a bare title. Admins still see everything.
            boolean anyCard = false;
            for (int i = 0; its != null && i < its.length(); i++) {
                if (its.optJSONObject(i) != null) {
                    anyCard = true;
                    break;
                }
            }
            if (!admin && !anyCard) {
                return;
            }
            Typeface tf = Data.typeface();
            float base = Data.fontSize();
            TextView ttl = Ui.text(this, "معاني الكلمات", base + 2f, 0xFF0E5A44);
            ttl.setTypeface(tf, Typeface.BOLD);
            ttl.setGravity(Gravity.CENTER);
            ttl.setPadding(Ui.dp(this, 12), Ui.dp(this, 28), Ui.dp(this, 12), Ui.dp(this, 8));
            contentBox.addView(ttl);
            if (admin) {
                TextView add = Ui.chip(this, "+ إضافة كلمة", 0xFF2E6F5E);
                add.setGravity(Gravity.CENTER);
                add.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        gharibAdd(null);
                    }
                });
                LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                alp.setMargins(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 6));
                contentBox.addView(add, alp);
                // 1.418 (Fathy 60048305): one button to show this page's meanings to readers or hide
                // them again. Saved like every other admin edit (overlay), so the auto-publish pack
                // carries rv to the other installs.
                final boolean shownNow = d.optInt("rv", 0) > 0;
                TextView pubBtn = Ui.chip(this, shownNow ? "إخفاء المعاني" : "إظهار المعاني", 0xFF8A5A00);
                pubBtn.setGravity(Gravity.CENTER);
                pubBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        try {
                            org.json.JSONObject cur = gharibData();
                            if (cur == null) {
                                return;
                            }
                            cur.put("rv", shownNow ? 0 : 1);
                            if (!shownNow) {
                                cur.put("draft", 0);
                            }
                            gharibSave(cur, shownNow ? "hide" : "show");
                        } catch (Throwable e) {
                            Data.log("gharib show/hide failed " + e);
                        }
                    }
                });
                LinearLayout.LayoutParams alp2 = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                alp2.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 6));
                contentBox.addView(pubBtn, alp2);
            }
            boolean anyQeel = false;
            for (int i = 0; its != null && i < its.length(); i++) {
                final int idx = i;
                org.json.JSONObject it = its.optJSONObject(i);
                if (it == null) {
                    continue;
                }
                // Fathy 61313551: every meaning shows to every reader, drafts included.
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setColor(0x14C6A35C);
                bg.setCornerRadius(Ui.dp(this, 12));
                bg.setStroke(Ui.dp(this, 1), 0x66C6A35C);
                card.setBackground(bg);
                card.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 10));
                TextView w = Ui.text(this, it.optString("w"), base, 0xFF8A5A00);
                w.setTypeface(tf, Typeface.BOLD);
                w.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                w.setTextDirection(View.TEXT_DIRECTION_RTL);
                card.addView(w);
                final boolean qeel = it.optBoolean("q", false);
                if (qeel) {
                    anyQeel = true;
                }
                TextView m = Ui.text(this, (qeel ? "قيل: " : "") + it.optString("m"), Math.max(14f, base - 2f), 0xFF2B2721);
                m.setTypeface(tf);
                m.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                m.setTextDirection(View.TEXT_DIRECTION_RTL);
                m.setLineSpacing(0, 1.35f);
                card.addView(m);
                if (m.getText().length() > 220) {
                    // long meaning: full text is kept, shown collapsed with an expander
                    final TextView mm = m;
                    mm.setMaxLines(4);
                    mm.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    final TextView more = Ui.textImg(this, "المزيد ▾", 14f, 0xFF0E5A44);
                    more.setTypeface(tf, Typeface.BOLD);
                    more.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                    more.setPadding(0, Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4));
                    more.setMinHeight(Ui.dp(this, 40));
                    more.setGravity(Gravity.CENTER_VERTICAL);
                    final boolean[] open = {false};
                    more.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            open[0] = !open[0];
                            mm.setMaxLines(open[0] ? 1000 : 4);
                            more.setText(open[0] ? "أقل ▴" : "المزيد ▾");
                        }
                    });
                    card.addView(more);
                }
                // Fathy: no source line on any card, whatever the source (1.491 review).
                if (admin) {
                    TextView ed = Ui.textImg(this, "تعديل ▾", 14f, 0xFF0E5A44);
                    ed.setTypeface(tf, Typeface.BOLD);
                    ed.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                    ed.setPadding(0, Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 4));
                    ed.setMinHeight(Ui.dp(this, 44));
                    ed.setGravity(Gravity.CENTER_VERTICAL);
                    ed.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            gharibCardMenu(idx);
                        }
                    });
                    card.addView(ed);
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.setMargins(Ui.dp(this, 12), Ui.dp(this, 5), Ui.dp(this, 12), Ui.dp(this, 5));
                contentBox.addView(card, lp);
            }
            if (anyQeel) {
                TextView dis = Ui.text(this, "هذه المعاني ناتجة من البحث في الإنترنت لتقريب المعنى للمريد، وهي اجتهاد من بعض الأحباب",
                        Math.max(14f, base - 4f), 0xFF7A6A52);
                dis.setTypeface(tf);
                dis.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                dis.setTextDirection(View.TEXT_DIRECTION_RTL);
                dis.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 4));
                contentBox.addView(dis);
            }
            // Fathy: the "غير مؤكد" line and its word list are gone from the page.
            // The words stay in the data (un) and in the admin tools; readers never see them.
            addGharibNotice(tf, base);
        } catch (Exception e) {
            Data.log("gharib " + pageId + ": " + e);
        }
    }

    /**
     * 1.414: Fathy's fixed notice "تنبيه وإيضاح", always the last thing under the word meanings of
     * every page that has them. Not editable and not deletable. The text is the resource
     * res/raw/gharib_notice.txt, copied from his message byte for byte.
     */
    private void addGharibNotice(Typeface tf, float base) {
        try {
            java.io.InputStream in = getResources().openRawResource(R.raw.gharib_notice);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
            }
            in.close();
            String body = bo.toString("UTF-8");
            LinearLayout card = new LinearLayout(this);
            card.setTag("gharibNotice");
            card.setOrientation(LinearLayout.VERTICAL);
            card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(0x14C6A35C);
            bg.setCornerRadius(Ui.dp(this, 12));
            bg.setStroke(Ui.dp(this, 1), 0x66C6A35C);
            card.setBackground(bg);
            card.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 12));
            // Fathy: the notice is not eight legal lines standing open at the bottom of every
            // page; it is one closed line that opens on a tap. The text itself is unchanged
            // (res/raw/gharib_notice.txt, his words byte for byte).
            final LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            head.setMinimumHeight(Ui.dp(this, 44));
            final TextView arrow = Ui.text(this, "▾", Math.max(14f, base - 4f), 0xFF8A5A00);
            arrow.setPadding(0, 0, Ui.dp(this, 8), 0);
            head.addView(arrow);
            TextView h = Ui.text(this, "تنبيه وإيضاح", base, 0xFF8A5A00);
            h.setTypeface(tf, Typeface.BOLD);
            h.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            h.setTextDirection(View.TEXT_DIRECTION_RTL);
            head.addView(h);
            card.addView(head);
            final TextView t = Ui.text(this, body, Math.max(14f, base - 3f), 0xFF2B2721);
            t.setTypeface(tf);
            t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            t.setTextDirection(View.TEXT_DIRECTION_RTL);
            t.setLineSpacing(0, 1.35f);
            t.setPadding(0, Ui.dp(this, 6), 0, 0);
            t.setVisibility(View.GONE);
            card.addView(t);
            View.OnClickListener noticeFold = new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean show = t.getVisibility() != View.VISIBLE;
                    t.setVisibility(show ? View.VISIBLE : View.GONE);
                    arrow.setText(show ? "▴" : "▾");
                }
            };
            head.setOnClickListener(noticeFold);
            card.setOnClickListener(noticeFold);
            // Fathy: the last card was ending under the floating star. The space under the block
            // is the star's own height plus its margin, so nothing is left behind the button.
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12),
                    Ui.dp(this, 24 + StarBtn.SIZE_DP));
            contentBox.addView(card, lp);
        } catch (Throwable e) {
            Data.log("gharib notice " + pageId + ": " + e);
        }
    }

    /**
     * "الأسماء": who the people and places named in this wird are, right under the word
     * meanings. Every string comes from assets/names/<page>.json, filled only from the app's
     * own texts; an entry with u=1 is unconfirmed and its card says غير مؤكد. Hidden from
     * readers until names/index.json says publish (admins always see it).
     */
    private void addNames() {
        try {
            boolean pub = false;
            try {
                pub = new org.json.JSONObject(Data.readAsset("names/index.json")).optBoolean("publish", false);
            } catch (Exception ignore) {
            }
            org.json.JSONObject d = null;
            try {
                d = new org.json.JSONObject(Data.readAsset("names/" + pageId + ".json"));
            } catch (Exception ignore) {
            }
            if (d == null) {
                return;
            }
            if (!pub && d.optInt("rv", 0) <= 0 && !Data.adminSessionActive()) {
                return;
            }
            JSONArray its = d.optJSONArray("items");
            if (its == null || its.length() == 0) {
                return;
            }
            Typeface tf = Data.typeface();
            float base = Data.fontSize();
            TextView ttl = Ui.text(this, "الأسماء", base + 2f, 0xFF0E5A44);
            ttl.setTypeface(tf, Typeface.BOLD);
            ttl.setGravity(Gravity.CENTER);
            ttl.setPadding(Ui.dp(this, 12), Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 8));
            contentBox.addView(ttl);
            for (int i = 0; i < its.length(); i++) {
                org.json.JSONObject it = its.optJSONObject(i);
                if (it == null) {
                    continue;
                }
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setColor(0x14C6A35C);
                bg.setCornerRadius(Ui.dp(this, 12));
                bg.setStroke(Ui.dp(this, 1), 0x66C6A35C);
                card.setBackground(bg);
                card.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 10));
                TextView w = Ui.text(this, it.optString("w"), base, 0xFF8A5A00);
                w.setTypeface(tf, Typeface.BOLD);
                w.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                w.setTextDirection(View.TEXT_DIRECTION_RTL);
                card.addView(w);
                TextView m = Ui.text(this, it.optString("m"), Math.max(14f, base - 2f), 0xFF2B2721);
                m.setTypeface(tf);
                m.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                m.setTextDirection(View.TEXT_DIRECTION_RTL);
                m.setLineSpacing(0, 1.35f);
                card.addView(m);
                // Fathy: no source line on any card (1.491 review).
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.setMargins(Ui.dp(this, 12), Ui.dp(this, 5), Ui.dp(this, 12), Ui.dp(this, 5));
                contentBox.addView(card, lp);
            }
        } catch (Exception e) {
            Data.log("names " + pageId + ": " + e);
        }
    }

    /** The meanings of this page: the admin's overlay copy when there is one, else the shipped asset. */
    private org.json.JSONObject gharibData() {
        try {
            org.json.JSONObject pages = Data.overlayRef().optJSONObject("pages");
            org.json.JSONObject po = pages == null ? null : pages.optJSONObject(pageId);
            org.json.JSONObject o = po == null ? null : po.optJSONObject("gharib");
            if (o != null) {
                return new org.json.JSONObject(o.toString());
            }
        } catch (Exception ignored) {
        }
        try {
            return new org.json.JSONObject(Data.readAsset("gharib/" + pageId + ".json"));
        } catch (Exception e) {
            try {
                org.json.JSONObject n = new org.json.JSONObject();
                n.put("items", new JSONArray());
                n.put("un", new JSONArray());
                return n;
            } catch (Exception e2) {
                return null;
            }
        }
    }

    private void gharibSave(org.json.JSONObject d, String what) {
        Data.setPageValue(pageId, "gharib", d);
        Extras.markEdited(pageId);
        Extras.audit("gharib " + what + " " + pageId);
        fillContent();
    }

    private static JSONArray without(JSONArray a, int skip) throws Exception {
        JSONArray r = new JSONArray();
        for (int i = 0; a != null && i < a.length(); i++) {
            if (i != skip) {
                r.put(a.get(i));
            }
        }
        return r;
    }

    private interface Vals {
        void ok(String[] v);
    }

    private void gharibForm(String title, String[] hints, String[] init, final Vals cb) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), 0);
        final android.widget.EditText[] es = new android.widget.EditText[hints.length];
        for (int i = 0; i < hints.length; i++) {
            android.widget.EditText e = new android.widget.EditText(this);
            e.setHint(hints[i]);
            e.setText(init[i]);
            e.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            e.setTextDirection(View.TEXT_DIRECTION_RTL);
            e.setGravity(Gravity.RIGHT);
            e.setTypeface(Data.typeface());
            if (i == 1 || hints.length == 1) {
                e.setMinLines(3);
                e.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            }
            es[i] = e;
            box.addView(e);
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        new ImgBuilder(this).setTitle(title).setView(sv)
                .setPositiveButton("حفظ", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface di, int w) {
                        String[] v = new String[es.length];
                        for (int i = 0; i < es.length; i++) {
                            v[i] = es[i].getText().toString().trim();
                        }
                        cb.ok(v);
                    }
                }).setNegativeButton("إلغاء", null).show();
    }

    private void gharibAdd(final String word) {
        gharibForm(word == null ? "إضافة كلمة" : "إضافة معنى", new String[]{"الكلمة", "المعنى", "المصدر"},
                new String[]{word == null ? "" : word, "", "المشرف"}, new Vals() {
                    @Override
                    public void ok(String[] v) {
                        if (v[0].length() == 0 || v[1].length() == 0) {
                            toast("الكلمة والمعنى مطلوبان");
                            return;
                        }
                        try {
                            org.json.JSONObject d = gharibData();
                            org.json.JSONObject it = new org.json.JSONObject();
                            it.put("w", v[0]);
                            it.put("f", new JSONArray().put(v[0]));
                            it.put("m", v[1]);
                            it.put("s", v[2].length() == 0 ? "المشرف" : v[2]);
                            d.getJSONArray("items").put(it);
                            if (word != null) {
                                JSONArray un = d.optJSONArray("un");
                                JSONArray nu = new JSONArray();
                                for (int i = 0; un != null && i < un.length(); i++) {
                                    if (!word.equals(un.optString(i))) {
                                        nu.put(un.optString(i));
                                    }
                                }
                                d.put("un", nu);
                            }
                            gharibSave(d, "add");
                        } catch (Exception e) {
                            toast("تعذر الحفظ");
                        }
                    }
                });
    }

    private void gharibCardMenu(final int idx) {
        new ImgBuilder(this).setTitle("البطاقة")
                .setItems(new String[]{"تعديل المعنى", "تعديل الكلمة والمصدر", "نقل إلى غير مؤكد", "حذف البطاقة"},
                        new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface di, int which) {
                                try {
                                    final org.json.JSONObject d = gharibData();
                                    final org.json.JSONObject it = d.getJSONArray("items").getJSONObject(idx);
                                    if (which == 0) {
                                        gharibForm("تعديل المعنى", new String[]{"المعنى"},
                                                new String[]{it.optString("m")}, new Vals() {
                                                    @Override
                                                    public void ok(String[] v) {
                                                        try {
                                                            if (v[0].length() == 0) {
                                                                return;
                                                            }
                                                            it.put("m", v[0]);
                                                            gharibSave(d, "edit");
                                                        } catch (Exception e) {
                                                            toast("تعذر الحفظ");
                                                        }
                                                    }
                                                });
                                    } else if (which == 1) {
                                        gharibForm("الكلمة والمصدر", new String[]{"الكلمة", "المصدر"},
                                                new String[]{it.optString("w"), it.optString("s")}, new Vals() {
                                                    @Override
                                                    public void ok(String[] v) {
                                                        try {
                                                            if (v[0].length() == 0) {
                                                                return;
                                                            }
                                                            it.put("w", v[0]);
                                                            it.put("s", v[1]);
                                                            gharibSave(d, "edit");
                                                        } catch (Exception e) {
                                                            toast("تعذر الحفظ");
                                                        }
                                                    }
                                                });
                                    } else if (which == 2) {
                                        JSONArray un = d.optJSONArray("un");
                                        if (un == null) {
                                            un = new JSONArray();
                                            d.put("un", un);
                                        }
                                        JSONArray f = it.optJSONArray("f");
                                        if (f == null || f.length() == 0) {
                                            un.put(it.optString("w"));
                                        } else {
                                            for (int i = 0; i < f.length(); i++) {
                                                un.put(f.optString(i));
                                            }
                                        }
                                        d.put("items", without(d.getJSONArray("items"), idx));
                                        gharibSave(d, "to-unsure");
                                    } else {
                                        d.put("items", without(d.getJSONArray("items"), idx));
                                        gharibSave(d, "delete");
                                    }
                                } catch (Exception e) {
                                    toast("تعذر التنفيذ");
                                }
                            }
                        }).show();
    }

    private void gharibUnMenu() {
        new ImgBuilder(this).setTitle("غير مؤكد")
                .setItems(new String[]{"إضافة معنى لكلمة من القائمة", "تعديل القائمة"},
                        new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface di, int which) {
                                try {
                                    final org.json.JSONObject d = gharibData();
                                    final JSONArray un = d.optJSONArray("un");
                                    if (which == 0) {
                                        if (un == null || un.length() == 0) {
                                            toast("القائمة فارغة");
                                            return;
                                        }
                                        final String[] ws = new String[un.length()];
                                        for (int i = 0; i < ws.length; i++) {
                                            ws[i] = un.optString(i);
                                        }
                                        new ImgBuilder(PageActivity.this).setTitle("اختر الكلمة")
                                                .setItems(ws, new android.content.DialogInterface.OnClickListener() {
                                                    @Override
                                                    public void onClick(android.content.DialogInterface d2, int k) {
                                                        gharibAdd(ws[k]);
                                                    }
                                                }).show();
                                    } else {
                                        StringBuilder sb = new StringBuilder();
                                        for (int i = 0; un != null && i < un.length(); i++) {
                                            sb.append(i > 0 ? "، " : "").append(un.optString(i));
                                        }
                                        gharibForm("قائمة غير مؤكد (تفصل بينها ،)", new String[]{"الكلمات"},
                                                new String[]{sb.toString()}, new Vals() {
                                                    @Override
                                                    public void ok(String[] v) {
                                                        try {
                                                            JSONArray nu = new JSONArray();
                                                            for (String x : v[0].split("[،,\\n]")) {
                                                                if (x.trim().length() > 0) {
                                                                    nu.put(x.trim());
                                                                }
                                                            }
                                                            d.put("un", nu);
                                                            gharibSave(d, "unsure-list");
                                                        } catch (Exception e) {
                                                            toast("تعذر الحفظ");
                                                        }
                                                    }
                                                });
                                    }
                                } catch (Exception e) {
                                    toast("تعذر التنفيذ");
                                }
                            }
                        }).show();
    }

    /** Small labeled stub the admin sees in place of a deleted or empty photo. */
    private View imageStub(String label, int photoW, final int index, final String path) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFF2B2721);
        bg.setCornerRadius(Ui.dp(this, 12));
        bg.setStroke(Ui.dp(this, 1), 0x66C6A35C);
        box.setBackground(bg);
        box.setMinimumHeight(Ui.dp(this, 88));
        TextView tv = Ui.textImg(this, label, 13f, 0xFFC6A35C);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        box.addView(tv);
        box.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                imageMenu(index, path);
            }
        });
        return box;
    }

    /** Admin menu on one photo: replace from gallery, delete, restore the original
     *  (Fathy, 29362743). Edits persist in the overlay like text edits; undo works. */
    private void imageMenu(final int index, final String path) {
        if (!Data.adminSessionActive()) {
            return;
        }
        if (Extras.editLocked()) {
            toast("التعديل مقفول. افتحه من مركز التحكم");
            return;
        }
        if (Data.isPageLocked(pageId)) {
            toast("الصفحة دي مقفولة. افتحها من قايمة الصفحة");
            return;
        }
        final JSONObject edit = Data.pageImageEdit(pageId, index);
        boolean deleted = edit != null && edit.optBoolean("deleted", false);
        boolean hasEdit = edit != null;
        final java.util.ArrayList<String> opts = new java.util.ArrayList<String>();
        opts.add("رفع صورة جديدة (استبدال)");
        opts.add(deleted ? "استعادة الصورة المحذوفة" : "حذف الصورة");
        if (hasEdit) {
            opts.add("استعادة الأصلية");
        }
        final String[] items = opts.toArray(new String[opts.size()]);
        new ImgBuilder(this)
                .setTitle("صورة " + (index + 1))
                .setItems(items, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        String choice = items[w];
                        if (choice.startsWith("رفع")) {
                            pendingImageIndex = index;
                            pendingInlinePath = null;
                            pickImage(REQ_REPLACE_IMAGE);
                        } else if (choice.startsWith("حذف")) {
                            new ImgBuilder(PageActivity.this)
                                    .setMessage("حذف هذه الصورة؟ (يمكن استعادتها لاحقا)")
                                    .setPositiveButton("حذف", new android.content.DialogInterface.OnClickListener() {
                                        @Override
                                        public void onClick(android.content.DialogInterface d2, int w2) {
                                            Data.setPageImageEdit(pageId, index, null, true);
                                            fillContent();
                                        }
                                    })
                                    .setNegativeButton("إلغاء", null)
                                    .show();
                        } else {
                            Data.clearPageImageEdit(pageId, index);
                            fillContent();
                        }
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    /** Admin menu on one inline image: replace keeps its exact position. */
    private void inlineImageMenu(final String path) {
        if (Extras.editLocked()) {
            toast("التعديل مقفول. افتحه من مركز التحكم");
            return;
        }
        final String[] items = {"رفع صورة جديدة (استبدال)", "حذف الصورة"};
        new ImgBuilder(this)
                .setItems(items, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        if (w == 0) {
                            pendingInlinePath = path;
                            pendingImageIndex = -1;
                            pickImage(REQ_REPLACE_IMAGE);
                        } else {
                            removeInlineImageConfirm(path);
                        }
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    /** Images the in-page editor inserted right after one text block. */
    /** Surah pages are scanned mushaf pages: the old app showed them full width, edge to edge, no gaps. */
    private boolean isMushafPage() {
        return pageId.equals("hooood") || pageId.equals("kahf") || pageId.equals("gds")
                || pageId.equals("yasenh") || pageId.equals("jhf") || pageId.equals("alrhman")
                || pageId.equals("bbbb") || pageId.equals("tabak");
    }

    private void addInlineImages(int afterBlock) {
        JSONArray list = Data.inlineImages(pageId, afterBlock);
        if (list == null || list.length() == 0) {
            return;
        }
        int w = (int) (getResources().getDisplayMetrics().widthPixels * 0.85f);
        for (int i = 0; i < list.length(); i++) {
            final String path = list.optString(i, "");
            if (path.length() == 0) {
                continue;
            }
            File f = Data.overlayFile(path);
            Bitmap b = null;
            try {
                b = f != null ? decodeFileSampled(f.getAbsolutePath(), 1200) : null;
            } catch (Throwable ignored) {
            }
            if (b == null) {
                continue;
            }
            ImageView iv = new ImageView(this);
            iv.setAdjustViewBounds(true);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageBitmap(b);
            final Bitmap inlineBmp = b;
            gallery.add(b);
            gallerySrc.add("file:" + f.getAbsolutePath());
            galleryIdx.add(Integer.MAX_VALUE);
            iv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (Data.adminSessionActive()) {
                        inlineImageMenu(path);
                    } else {
                        zoom(inlineBmp);
                    }
                }
            });
            if (Data.adminSessionActive()) {
                iv.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        removeInlineImageConfirm(path);
                        return true;
                    }
                });
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    w, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            lp.setMargins(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            contentBox.addView(iv, lp);
        }
    }

    private void removeInlineImageConfirm(final String path) {
        new ImgBuilder(this)
                .setMessage("حذف هذه الصورة؟")
                .setPositiveButton("حذف", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        Data.removeInlineImage(pageId, path);
                        page = Data.page(pageId);
                        fillContent();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    // ------------------------------------------------------------- inline edit

    /** Swaps one text block for an editable field in place and shows the save bar. */
    /** Supervisor: writes this page out as a PDF through the system file picker. */
    public void exportPdf() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/pdf");
        i.putExtra(Intent.EXTRA_TITLE, Data.pageLabel(pageId) + ".pdf");
        try {
            startActivityForResult(i, REQ_PDF);
        } catch (Throwable e) {
            toast("الجهاز مش بيدعم حفظ PDF");
        }
    }

    public void startInlineEdit(int index) {
        if (contentBox == null) {
            return;
        }
        if (inlineEditor != null) {
            saveInlineEdit();
        }
        if (Extras.editLocked()) {
            toast("التعديل مقفول. افتحه من مركز التحكم");
            return;
        }
        final int idx = index;
        EditText ed = new EditText(this);
        String draft = Extras.draft(pageId, idx);
        inlineOrig = Data.text(pageId, index);
        ed.setText(draft.length() > 0 ? draft : Data.text(pageId, index));
        ed.setTextSize(TypedValue.COMPLEX_UNIT_SP, Data.fontSize());
        try {
            ed.setTypeface(Data.typeface(), Typeface.NORMAL);
        } catch (Throwable ignored) {
        }
        ed.setTextColor(readerTextColor());
        ed.setTextDirection(View.TEXT_DIRECTION_RTL);
        ed.setGravity(Gravity.RIGHT | Gravity.TOP);
        ed.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        ed.setMinLines(4);
        ed.setLineSpacing(0f, Data.lineSpacing());
        android.graphics.drawable.GradientDrawable box = new android.graphics.drawable.GradientDrawable();
        box.setColor(0xFFF7F3E8);
        box.setCornerRadius(Ui.dp(this, 6));
        box.setStroke(Ui.dp(this, 2), 0xFFC9A227);
        ed.setBackground(box);
        int p = Ui.dp(this, 10);
        ed.setPadding(p, p, p, p);

        // 1.430 (Fathy): the editor fills the page and opens right-aligned, with a right / center /
        // left bar above it; the choice is stored with the edit.
        LinearLayout edWrap = new LinearLayout(this);
        edWrap.setOrientation(LinearLayout.VERTICAL);
        edWrap.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout edBar = new LinearLayout(this);
        edBar.setOrientation(LinearLayout.HORIZONTAL);
        edBar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        edBar.setGravity(Gravity.CENTER);
        final int[] alignOpts = {0, 1, 2};
        final String[] alignNames = {"يمين", "وسط", "شمال"};
        final EditText edRef = ed;
        final int alignIdx = idx;
        for (int ai = 0; ai < alignOpts.length; ai++) {
            final int aVal = alignOpts[ai];
            TextView ab = new TextView(this);
            ab.setText(alignNames[ai]);
            ab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            ab.setGravity(Gravity.CENTER);
            ab.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6));
            ab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    edRef.setGravity(aVal == 2 ? (Gravity.LEFT | Gravity.TOP)
                            : (aVal == 1 ? Gravity.CENTER : (Gravity.RIGHT | Gravity.TOP)));
                    Data.setAlign(pageId, alignIdx, aVal);
                }
            });
            edBar.addView(ab);
        }
        /* 2.03 (Fathy 84708361 via main): a preview of the text that is NOT saved yet, opened on
           purpose from the bar. It is not a step on the way to saving: leaving the editor still
           saves exactly as 1.439 left it. */
        TextView pv = new TextView(this);
        pv.setText("معاينة");
        pv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        pv.setGravity(Gravity.CENTER);
        pv.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6));
        pv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                previewInlineEdit();
            }
        });
        edBar.addView(pv);
        edWrap.addView(edBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        edWrap.addView(ed, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ed.setGravity(Data.align(pageId, index) == 2 ? (Gravity.LEFT | Gravity.TOP)
                : (Data.align(pageId, index) == 1 ? Gravity.CENTER : (Gravity.RIGHT | Gravity.TOP)));
        View old = blockViews.get(index);
        if (old != null && old.getParent() == contentBox) {
            int pos = contentBox.indexOfChild(old);
            contentBox.removeView(old);
            contentBox.addView(edWrap, pos, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            blockViews.remove(index);
        } else {
            contentBox.addView(edWrap, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        inlineEditor = ed;
        inlineIndex = index;
        // autosave: a half-written edit is kept as a draft and comes back if the
        // screen is closed or the app is killed before the save button is pressed
        ed.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                final String v = s.toString();
                draftHandler.removeCallbacks(draftTick);
                draftTick = new Runnable() {
                    @Override
                    public void run() {
                        Extras.saveDraft(pageId, idx, v);
                    }
                };
                draftHandler.postDelayed(draftTick, 1200);
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
            }
        });
        showEditBar();
        ed.requestFocus();
        try {
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager)
                    getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) {
                im.showSoftInput(ed, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            }
        } catch (Throwable ignored) {
        }
        if (scrollView != null) {
            final EditText focus = ed;
            scrollView.post(new Runnable() {
                @Override
                public void run() {
                    scrollView.requestChildFocus(focus, focus);
                }
            });
        }
    }

    /** Layout only for "الأنفس السبع": headings, label rows, ayat, du'a. Words are never changed. */
    private static final java.util.regex.Pattern AN_LABEL = java.util.regex.Pattern.compile(
            "^(عالمها|وسيرها|وحالها|وواردها|محلها|نورها:?)");
    private static final java.util.regex.Pattern AN_SUB = java.util.regex.Pattern.compile(
            "^(سبب التسمية والشرح:|حقيقة النفس ولازمة الذكر:|صفاتها وعيوبها|الذكر المخصص لعلاجها:|"
                    + "معنى الذكر \\([^)]*\\):|التوجه القائم بهذا الاسم( \\(الدعاء\\))?:)");

    private CharSequence styleAnfas(String body) {
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(body);
        int green = 0xFF0E5A44;
        int gold = 0xFF8A5A00;
        int pos = 0;
        String[] lines = body.split("\n", -1);
        for (String ln : lines) {
            int start = pos;
            int end = pos + ln.length();
            pos = end + 1;
            if (ln.length() == 0) {
                continue;
            }
            if (ln.startsWith("المقام ")) {
                sb.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), start, end, 0);
                sb.setSpan(new android.text.style.RelativeSizeSpan(1.22f), start, end, 0);
                sb.setSpan(new android.text.style.ForegroundColorSpan(green), start, end, 0);
                sb.setSpan(new android.text.style.AlignmentSpan.Standard(android.text.Layout.Alignment.ALIGN_CENTER),
                        start, end, 0);
                continue;
            }
            java.util.regex.Matcher m = AN_SUB.matcher(ln);
            if (m.find()) {
                int e = start + m.end();
                sb.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), start, e, 0);
                sb.setSpan(new android.text.style.ForegroundColorSpan(gold), start, e, 0);
                if (ln.startsWith("التوجه") && e < end) {
                    sb.setSpan(new android.text.style.BackgroundColorSpan(0x33E0B84A), e, end, 0);
                }
                continue;
            }
            if (ln.startsWith("كيف يعالجها الذكر")) {
                sb.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), start, end, 0);
                sb.setSpan(new android.text.style.ForegroundColorSpan(gold), start, end, 0);
                continue;
            }
            m = AN_LABEL.matcher(ln);
            if (m.find()) {
                int e = start + m.end();
                sb.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), start, e, 0);
                sb.setSpan(new android.text.style.ForegroundColorSpan(green), start, e, 0);
                continue;
            }
            int c = ln.indexOf(':');
            if (c > 0 && c < 28 && ln.indexOf('"') < 0 && !ln.startsWith("(")) {
                sb.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), start, start + c + 1, 0);
            }
        }
        // ayat between the ornate brackets
        int i = 0;
        while ((i = body.indexOf('\uFD3F', i)) >= 0) {
            int j = body.indexOf('\uFD3E', i);
            if (j < 0) {
                break;
            }
            sb.setSpan(new android.text.style.ForegroundColorSpan(0xFF0B6B3A), i, j + 1, 0);
            sb.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), i, j + 1, 0);
            i = j + 1;
        }
        return sb;
    }

    /** Photos of the Prophet's relics and places, from Fathy's HTML file (33171008), under the nasab page. */
    private void addRelics() {
        try {
            org.json.JSONObject d = new org.json.JSONObject(Data.readAsset("relics/relics.json"));
            JSONArray its = d.optJSONArray("items");
            if (its == null) {
                return;
            }
            Typeface tf = Data.typeface();
            TextView ttl = Ui.text(this, d.optString("title"), 24f, 0xFF0E5A44);
            ttl.setTypeface(tf, Typeface.BOLD);
            ttl.setGravity(Gravity.CENTER);
            ttl.setPadding(Ui.dp(this, 12), Ui.dp(this, 28), Ui.dp(this, 12), Ui.dp(this, 6));
            contentBox.addView(ttl);
            String note = d.optString("note");
            if (note.length() > 0) {
                TextView nt = Ui.text(this, note, 14f, 0xFF5A4620);
                nt.setTypeface(tf);
                nt.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                nt.setTextDirection(View.TEXT_DIRECTION_RTL);
                nt.setLineSpacing(0, 1.4f);
                nt.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 10));
                contentBox.addView(nt);
            }
            for (int i = 0; i < its.length(); i++) {
                org.json.JSONObject it = its.optJSONObject(i);
                if (it == null) {
                    continue;
                }
                if ("h".equals(it.optString("t"))) {
                    TextView h = Ui.text(this, it.optString("text"), 20f, 0xFF8A5A00);
                    h.setTypeface(tf, Typeface.BOLD);
                    h.setGravity(Gravity.CENTER);
                    h.setPadding(Ui.dp(this, 12), Ui.dp(this, 26), Ui.dp(this, 12), Ui.dp(this, 4));
                    contentBox.addView(h);
                    String sub = it.optString("sub");
                    if (sub.length() > 0) {
                        TextView sv = Ui.text(this, sub, 13f, 0xFF5A6B64);
                        sv.setGravity(Gravity.CENTER);
                        sv.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), Ui.dp(this, 6));
                        contentBox.addView(sv);
                    }
                    continue;
                }
                // صور الكروت تُفك خارج الـUI thread وبحجم مصغّر، والمكان محجوز مسبقًا
                final String imgPath = it.optString("img");
                if (imgPath.length() > 0) {
                    final FrameLayout slot = new FrameLayout(this);
                    LinearLayout.LayoutParams ilp2 = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    ilp2.setMargins(Ui.dp(this, 10), Ui.dp(this, 18), Ui.dp(this, 10), 0);
                    contentBox.addView(slot, ilp2);
                    final android.os.Handler ui = new android.os.Handler(getMainLooper());
                    Img.getSizedAsync(this, imgPath, 720, ui, new Img.Callback() {
                        @Override
                        public void on(final Bitmap bm) {
                            if (bm == null || isFinishing() || isDestroyed()) {
                                return;
                            }
                            ImageView iv = new ImageView(PageActivity.this);
                            iv.setAdjustViewBounds(true);
                            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                            iv.setImageBitmap(bm);
                            iv.setOnClickListener(new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    zoom(bm);
                                }
                            });
                            slot.addView(iv, new FrameLayout.LayoutParams(
                                    FrameLayout.LayoutParams.MATCH_PARENT,
                                    FrameLayout.LayoutParams.WRAP_CONTENT));
                        }
                    });
                }
                String t1 = it.optString("title");
                if (t1.length() > 0) {
                    TextView tv = Ui.text(this, t1, 18f, 0xFF111111);
                    tv.setTypeface(tf, Typeface.BOLD);
                    tv.setGravity(Gravity.CENTER);
                    tv.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), 0);
                    contentBox.addView(tv);
                }
                String cp = it.optString("cap");
                if (cp.length() > 0) {
                    TextView cv = Ui.text(this, cp, 16f, 0xFF222222);
                    cv.setTypeface(tf);
                    cv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                    cv.setTextDirection(View.TEXT_DIRECTION_RTL);
                    cv.setGravity(Gravity.CENTER);
                    cv.setLineSpacing(0, 1.4f);
                    cv.setPadding(Ui.dp(this, 14), Ui.dp(this, 2), Ui.dp(this, 14), 0);
                    contentBox.addView(cv);
                }
                String cr = it.optString("credit");
                if (cr.length() > 0) {
                    TextView crv = Ui.text(this, cr, 11f, 0xFF7A7A7A);
                    crv.setGravity(Gravity.CENTER);
                    crv.setTextDirection(View.TEXT_DIRECTION_LTR);
                    crv.setPadding(Ui.dp(this, 14), Ui.dp(this, 2), Ui.dp(this, 14), 0);
                    contentBox.addView(crv);
                }
            }
        } catch (Throwable e) {
            Data.log("relics: " + e);
        }
    }

    /** للمدقق الإملائي: صفحات السور خارج نطاقه تمامًا (Fathy 42596502). */
    int surahNumberForSpell() {
        return surahNumber();
    }

    private int surahNumber() {
        switch (pageId) {
            case "hooood": return 11;
            case "kahf": return 18;
            case "gds": return 32;
            case "yasenh": return 36;
            case "jhf": return 44;
            case "alrhman": return 55;
            case "bbbb": return 56;
            case "tabak": return 67;
            default: return 0;
        }
    }

    /** The surah pages show the app's own embedded Quran text (Fathy 33099666), not scanned images. */
    private void addQuranText() {
        int sn = surahNumber();
        if (sn == 0) {
            return;
        }
        try {
            Quran.init(this);
        } catch (Throwable ignored) {
        }
        float size = Data.pageFontSize(pageId);
        if (size <= 0) {
            size = Data.fontSize();
        }
        int ink = 0xFF111111;
        TextView name = Ui.text(this, "سورة " + Quran.surahName(sn), size + 8, 0xFF0E5A44);
        name.setTypeface(Data.typeface());
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 4));
        contentBox.addView(name);
        TextView meta = Ui.text(this, Quran.surahPlace(sn) + " \u00B7 " + Quran.surahAyat(sn)
                + " آية", 13f, 0xFF5A6B64);
        meta.setGravity(Gravity.CENTER);
        contentBox.addView(meta);
        if (Quran.hasBasmala(sn)) {
            TextView bas = Ui.text(this, Quran.ayah(1, 1), size + 2, 0xFF8A5A00);
            bas.setTypeface(Data.typeface());
            bas.setGravity(Gravity.CENTER);
            bas.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6));
            contentBox.addView(bas);
        }
        int n = Quran.surahAyat(sn);
        ayTv = new TextView[n + 2];
        ayOff = new int[n + 2];
        int chunk = 25;
        for (int a0 = 1; a0 <= n; a0 += chunk) {
            StringBuilder sb = new StringBuilder();
            for (int a = a0; a < a0 + chunk && a <= n; a++) {
                if (sb.length() > 0) {
                    sb.append(' ');
                }
                ayOff[a] = sb.length();
                sb.append(Quran.ayah(sn, a)).append(" \uFD3F").append(arabicDigits(a)).append("\uFD3E");
            }
            TextView tv = new TextView(this);
            tv.setText(sb.toString());
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
            tv.setTextColor(ink);
            tv.setTypeface(Data.typeface());
            tv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            tv.setTextDirection(View.TEXT_DIRECTION_RTL);
            tv.setLineSpacing(0, 1.6f);
            tv.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
            contentBox.addView(tv);
            for (int a = a0; a < a0 + chunk && a <= n; a++) {
                ayTv[a] = tv;
            }
        }
    }

    private static String arabicDigits(int n) {
        String d = "\u0660\u0661\u0662\u0663\u0664\u0665\u0666\u0667\u0668\u0669";
        StringBuilder b = new StringBuilder();
        for (char c : String.valueOf(n).toCharArray()) {
            b.append(d.charAt(c - '0'));
        }
        return b.toString();
    }

    private int bannerShownDp = 0;

    /** Height (dp) of the font strip under the banner; admin steps it per page (Fathy 33092600). */
    /* 1.490 (Fathy via Main): every rebuild of the page puts the reader back where they were
       standing. recreate() alone fell back to the saved reading position, and a page opened from
       the side menu carries top=true, so a size tap threw the reader back to the top. */
    private static int keepScrollY = -1;
    private static String keepScrollPage = null;

    private void recreateKeepingScroll() {
        if (scrollView != null && pageId != null) {
            keepScrollY = scrollView.getScrollY();
            keepScrollPage = pageId;
        }
        recreate();
    }

    private int stripH() {
        int v = getSharedPreferences("awrad_ui", MODE_PRIVATE).getInt("sh_" + pageId, 48);
        return Math.max(36, Math.min(96, v));
    }

    /* 1.490: the supervisor panel's «تكبير/تصغير شريط الخط» still owns the height of the font strip
       (sh_<pageId>); the in-page «الخط −/+» chips own the page's text size, in stepPageFont below. */
    public void stepStrip(int deltaDp) {
        int v = Math.max(36, Math.min(96, stripH() + deltaDp));
        getSharedPreferences("awrad_ui", MODE_PRIVATE).edit().putInt("sh_" + pageId, v).apply();
        recreateKeepingScroll();
    }

    /* 1.490 (Fathy via Main): «الخط −/+» on the page strip moves the page's own text size by two
       points a tap, not the strip height. The first tap starts from the size the page is drawn at
       (its own saved size, else the global one) and writes a page-level size, so the button keeps
       the last word over the global size. */
    public void stepPageFont(int deltaPt) {
        float base = Data.pageFontSize(pageId);
        if (base <= 0) {
            base = Data.fontSize();
        }
        float v = Math.max(14f, Math.min(44f, base + deltaPt));
        Data.setPageFontSize(pageId, v);
        toast("حجم خط الصفحة: " + (int) v);
        recreateKeepingScroll();
    }

    private int bannerH() {
        int v = getSharedPreferences("awrad_ui", MODE_PRIVATE).getInt("bh_" + pageId, 52);
        return Math.max(28, Math.min(240, v));
    }

    /** Admin: enlarge or shrink this page's top banner strip, saved per page. */
    public void stepBanner(int deltaDp) {
        int base = bannerShownDp > 0 ? bannerShownDp : bannerH();
        int v = Math.max(40, Math.min(240, base + deltaDp));
        getSharedPreferences("awrad_ui", MODE_PRIVATE).edit().putInt("bh_" + pageId, v).apply();
        recreateKeepingScroll();
    }

    public boolean isEditingInline() {
        return inlineEditor != null;
    }

    public void saveInlineEdit() {
        if (inlineEditor == null) {
            return;
        }
        /* 1.439 (Fathy): leaving the edit mode saves. No dialog, no condition, no exception for
           the supervisor: the pre-save wording review is a separate tool that is opened on
           purpose, never a step on the way to saving. */
        commitInlineEdit(inlineEditor.getText().toString(), inlineIndex);
    }

    private void commitInlineEdit(final String text, final int index) {
        closeInlineEditor();
        final String was = inlineOrig == null ? "" : inlineOrig;
        inlineOrig = null;
        /* 2.03 (Fathy 84708361): an edit only lands on the block it was opened on. If the stored
           text moved under the editor (a pack landed, or the block was edited somewhere else),
           the save stops and says so instead of writing over someone else's change. */
        final String now = Data.text(pageId, index);
        if (!now.equals(was)) {
            askLandedElsewhere(text, index, was, now);
            return;
        }
        /* 2.03: emptying a block that had text asks first. Every other save keeps the 1.439 rule
           exactly as it is: leaving the editor saves, with no dialog on the way. */
        if (was.trim().length() > 0 && text.trim().length() == 0) {
            askEraseBlock(text, index, was);
            return;
        }
        saveInlineText(text, index);
    }

    /** 2.03: the save itself, unchanged from 1.447 (a failed write keeps the text as a draft). */
    private void saveInlineText(String text, int index) {
        /* 1.447 (Fathy): the toast says the edit is saved only when the file on disk really
           holds it. A failed write keeps the text as a draft and says so. */
        boolean ok = Data.setText(pageId, index, text);
        if (!ok) {
            Extras.saveDraft(pageId, index, text);
            Extras.audit("text save FAILED " + pageId + "#" + index + " (" + text.length() + " chars)");
            page = Data.page(pageId);
            fillContent();
            toast("تعذّر الحفظ — النص محفوظ كمسودة، اضغط النص تاني وجرّب");
            return;
        }
        Extras.clearDraft(pageId, index);
        Extras.markEdited(pageId);
        Extras.audit("text saved " + pageId + "#" + index + " (" + text.length() + " chars)");
        page = Data.page(pageId);
        fillContent();
        toast("تم حفظ التعديل");
    }

    public void cancelInlineEdit() {
        if (inlineEditor == null) {
            return;
        }
        closeInlineEditor();
        page = Data.page(pageId);
        fillContent();
    }

    /** 2.03: the text in the editor as the reader will see it, before it is saved. Read-only. */
    private void previewInlineEdit() {
        if (inlineEditor == null) {
            return;
        }
        String draft = inlineEditor.getText().toString();
        String was = inlineOrig == null ? "" : inlineOrig;
        StringBuilder head = new StringBuilder();
        if (draft.trim().length() == 0) {
            head.append("المربع فاضي: لو سبت التحرير كده، الجزء ده هيتحفظ فاضي.\n\n");
        }
        head.append(draft.equals(was) ? "زي المحفوظ بالظبط، مفيش تغيير."
                : ("اللي هيتحفظ: " + draft.length() + " حرف، بدل " + was.length() + " حرف محفوظة."));
        ScrollView sv = new ScrollView(this);
        sv.addView(ScreenPreview.buildText(this, draft, head.toString()));
        new ImgBuilder(this)
                .setTitle("معاينة قبل الحفظ")
                .setView(sv)
                .setPositiveButton("رجوع للتحرير", null)
                .show();
    }

    /** 2.03: emptying a block that still has text - the one save that asks a word first. */
    private void askEraseBlock(final String text, final int index, String was) {
        new ImgBuilder(this)
                .setTitle("هتمسح النص الموجود")
                .setMessage("الجزء " + (index + 1) + " فيه " + was.length()
                        + " حرف، وهيتحفظ فاضي:\n\n"
                        + was.substring(0, Math.min(140, was.length())).replace('\n', ' '))
                .setPositiveButton("امسح", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        saveInlineText(text, index);
                    }
                })
                .setNegativeButton("رجوع عن التعديل", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        page = Data.page(pageId);
                        fillContent();
                        toast("اتلغى المسح. النص زي ما هو");
                    }
                })
                .setPositiveColor(0xFFB00020)
                .show();
    }

    /** 2.03: the block changed under the editor - say what is there now, and let him choose. */
    private void askLandedElsewhere(final String text, final int index, String was, String now) {
        new ImgBuilder(this)
                .setTitle("الجزء ده اتغيّر من مكان تاني")
                .setMessage("الجزء " + (index + 1) + " مش زي ما فتحته:\n\n"
                        + "اللي فتحته: " + head(was) + "\n\n"
                        + "اللي على الصفحة دلوقتي: " + head(now) + "\n\n"
                        + "اللي كتبته أنا: " + head(text))
                .setPositiveButton("سيب اللي على الصفحة", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        page = Data.page(pageId);
                        fillContent();
                        toast("اتلغى تعديلي. اللي على الصفحة زي ما هو");
                    }
                })
                .setNeutralButton("احفظ اللي أنا كتبته", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        saveInlineText(text, index);
                    }
                })
                .show();
    }

    /** A short, single-line head of a text, for the two guards above. */
    private static String head(String s) {
        String t = s == null ? "" : s.replace('\n', ' ').trim();
        if (t.length() == 0) {
            return "(فاضي)";
        }
        return t.length() <= 70 ? t : t.substring(0, 70) + "…";
    }

    // ---------------------------------------------------------------- spell checker persistence (admin)

    public String spellPageId() {
        return pageId;
    }

    /** {block index, offset of this TextView's text inside the block}, or null. */
    public int[] spellBlockOf(TextView tv) {
        for (Seg s : segs) {
            if (s.tv == tv) {
                return new int[]{s.block, s.off};
            }
        }
        return null;
    }

    /** Saves the corrected block text into the overlay so a later publish carries it. */
    public void spellPersistBlock(int block, String text) {
        Data.setText(pageId, block, text);
        Extras.markEdited(pageId);
        Extras.audit("spell fixes saved " + pageId + "#" + block + " (" + text.length() + " chars)");
    }

    private void closeInlineEditor() {
        inlineEditor = null;
        inlineIndex = -1;
        if (editBar != null) {
            editBar.setVisibility(View.GONE);
        }
        try {
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager)
                    getSystemService(INPUT_METHOD_SERVICE);
            View focus = getCurrentFocus();
            if (im != null && focus != null) {
                im.hideSoftInputFromWindow(focus.getWindowToken(), 0);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Small floating bar: save / cancel / insert image for the block being edited. */
    private void showEditBar() {
        if (editBar == null) {
            editBar = new LinearLayout(this);
            editBar.setOrientation(LinearLayout.HORIZONTAL);
            editBar.setGravity(Gravity.CENTER_VERTICAL);
            editBar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setColor(0xF20B2545);
            g.setCornerRadius(Ui.dp(this, 16));
            g.setStroke(Ui.dp(this, 1), 0xFFC9A227);
            editBar.setBackground(g);
            int p = Ui.dp(this, 6);
            editBar.setPadding(p, p, p, p);

            TextView label = Ui.text(this, "تعديل مباشر", 13f, 0xFFF5F0E1);
            label.setTypeface(Typeface.DEFAULT_BOLD);
            label.setSingleLine(true);
            editBar.addView(label, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            editBar.addView(barButton(R.drawable.ic_image, "إدراج صورة بعد هذا النص",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            pickInlineImage();
                        }
                    }));
            editBar.addView(barButton(R.drawable.ic_close, "إلغاء",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            cancelInlineEdit();
                        }
                    }));
            editBar.addView(barButton(R.drawable.ic_save, "حفظ",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            saveInlineEdit();
                        }
                    }));

            if (fabRoot != null) {
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
                lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                lp.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 84));
                fabRoot.addView(editBar, lp);
            }
        }
        editBar.setVisibility(View.VISIBLE);
    }

    /** Round icon-only bar button (no text labels, no icon fonts). */
    private View barButton(int icon, String desc, View.OnClickListener click) {
        ImageView b = new ImageView(this);
        b.setImageResource(icon);
        b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        b.setContentDescription(desc);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor(0xFF122F52);
        g.setStroke(Ui.dp(this, 1), 0x66C9A227);
        b.setBackground(g);
        int p = Ui.dp(this, 8);
        b.setPadding(p, p, p, p);
        b.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        lp.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        b.setLayoutParams(lp);
        return b;
    }

    private void pickInlineImage() {
        pickImage(REQ_INLINE_IMAGE);
    }

    private void pickImage(int req) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, req);
    }

    private String extOf(android.net.Uri uri) {
        String ext = "png";
        String mime = getContentResolver().getType(uri);
        if (mime != null) {
            int slash = mime.indexOf('/');
            if (slash > 0 && slash < mime.length() - 1) {
                ext = mime.substring(slash + 1).replace("jpeg", "jpg");
            }
        }
        return ext;
    }

    /** Reader strip: compact audio control on the right, size dropdown on the left. */
    private static final int[] FONT_SIZES = {16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34};

    /** Text colour that stays readable on the background the page actually gets.
     *  A reader-chosen pair (say white text on the light page, or a dark background
     *  preset with black text) used to render an apparently EMPTY page; this keeps the
     *  chosen colour unless it is too close to the background, then flips to the
     *  readable one. */
    private int readerTextColor() {
        int bg = effectiveBg();
        int chosen = Data.goldenMode() ? 0xFFE0B84A : Data.textColorInt();
        double diff = Math.abs(lum(chosen) - lum(bg));
        int out = diff >= 70 ? chosen : (lum(bg) > 140 ? 0xFF000000 : 0xFFF5F0E1);
        Data.log("page " + pageId + " colors bg=#" + Integer.toHexString(bg)
                + " text=#" + Integer.toHexString(out) + (out == chosen ? "" : " (contrast fix)"));
        return out;
    }

    private static int darker(int c, float f) {
        return Color.argb(255, (int) (Color.red(c) * f), (int) (Color.green(c) * f), (int) (Color.blue(c) * f));
    }

    private static double lum(int c) {
        return 0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c);
    }

    /** Colour the page body shows right under the strip, so the strip blends in. */
    private int effectiveBg() {
        if (Data.goldenMode()) {
            return 0xFF0D0E14;
        }
        String scrollBg = Data.bgColor().length() > 0 ? Data.bgColor() : page.optString("bg", "");
        if (scrollBg.startsWith("#")) {
            try {
                return Color.parseColor(scrollBg);
            } catch (Exception ignored) {
            }
        }
        JSONArray t = page.optJSONArray("texts");
        if (hasBgBitmap && t != null && t.length() > 0) {
            return 0xFFCFD8DC;
        }
        return 0xFFB0BEC5;
    }

    private TextView sizeChip(String label) {
        TextView c = new ImgText(this);
        c.setText(label);
        c.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        boolean lp = lum(effectiveBg()) > 140;
        c.setTextColor(lp ? 0xFF0E4A38 : 0xFFC9A227);
        c.setTypeface(Typeface.DEFAULT_BOLD);
        c.setGravity(Gravity.CENTER);
        c.setSingleLine(true);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(lp ? 0xFFEEF3F5 : 0xFF1A2634);
        g.setCornerRadius(Ui.dp(this, 8));
        g.setStroke(Ui.dp(this, 1), lp ? 0xFF0E4A38 : 0xFFC9A227);
        c.setBackground(g);
        return c;
    }

    /* 1.490 (Fathy via Main): A-/A+ write the same page-level size as «الخط −/+», two points a tap,
       so the two controls in the page never fight each other, and the number shows the size the page
       is actually drawn at rather than the global one. */
    private void stepFont(TextView value, int dir) {
        float base = Data.pageFontSize(pageId);
        if (base <= 0) {
            base = Data.fontSize();
        }
        float v = Math.max(14f, Math.min(44f, base + dir * 2));
        Data.setPageFontSize(pageId, v);
        value.setText(String.valueOf((int) v));
        recreateKeepingScroll();
    }

    /* 1.490 (Fathy via Main): a quiet line under the strip, no button, so the reader is not surprised
       that the page size buttons leave the blocks with their own size alone. */
    private View ownSizeNote() {
        TextView t = new TextView(this);
        t.setText("فيه أجزاء بمقاس خاص");
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        boolean lp = lum(effectiveBg()) > 140;
        t.setTextColor(lp ? 0xFF5B5B5B : 0xFF9FB3C8);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setBackgroundColor(lp ? darker(effectiveBg(), 0.9f) : 0xFF0E1622);
        return t;
    }

    private View fontRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        final boolean lightStrip = lum(effectiveBg()) > 140;
        // original look: a slightly deeper tone of the page colour with dark text; dark pages keep the navy strip
        final int stripColor = lightStrip ? darker(effectiveBg(), 0.9f) : 0xFF0E1622;
        row.setBackgroundColor(stripColor);
        row.setGravity(Gravity.CENTER_VERTICAL);

        row.addView(narrStripIcon(), new LinearLayout.LayoutParams(Ui.dp(this, 50), Ui.dp(this, 48)));

        final boolean surahPg = surahNumber() != 0;
        if (surahPg) {
            narrIcon.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    reciteToggle();
                }
            });
            row.addView(reciterChip(), new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1f));
        } else {
            View flex = new View(this);
            row.addView(flex, new LinearLayout.LayoutParams(0, 1, 1f));
        }

        // font-size control (Fathy, 29103145): obvious chips on a dark slim
        // strip - A- , current size (tap for the classic dropdown), A+ -
        // 1.490: A-/A+ persist a page-level size (Data.setPageFontSize), the same key the
        // strip's «الخط −/+» writes, and the number shows the size the page is drawn at
        final LinearLayout fontBox = new LinearLayout(this);
        fontBox.setOrientation(LinearLayout.HORIZONTAL);
        fontBox.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        fontBox.setGravity(Gravity.CENTER_VERTICAL);

        final TextView value = new ImgText(this);
        float effSize = Data.pageFontSize(pageId);
        if (effSize <= 0) {
            effSize = Data.fontSize();
        }
        value.setText(String.valueOf((int) effSize));
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        value.setTextColor(Data.goldenMode() || lum(effectiveBg()) <= 140 ? 0xFFF5F0E1 : 0xFF111111);
        value.setTypeface(Typeface.DEFAULT_BOLD);
        value.setSingleLine(true);
        value.setGravity(Gravity.CENTER);
        value.setMinWidth(Ui.dp(this, 42));

        final TextView minus = sizeChip("A-");
        final TextView plus = sizeChip("A+");
        minus.setContentDescription("تصغير الخط");
        plus.setContentDescription("تكبير الخط");
        value.setContentDescription("حجم الخط");

        /* 1.456 (stage 3): every chip in the strip is a 48dp touch target, not 38dp. */
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                Ui.dp(this, 50), Ui.dp(this, 48));
        clp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
        fontBox.addView(minus, clp);
        fontBox.addView(value, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(this, 48)));
        LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(
                Ui.dp(this, 50), Ui.dp(this, 48));
        clp2.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
        fontBox.addView(plus, clp2);

        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(this, 44));
        flp.setMargins(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        TextView fcap = new TextView(this);
        fcap.setText("تكبير الخط");
        fcap.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        fcap.setTextColor(lightStrip ? 0xFF111111 : 0xFFF5F0E1);
        fcap.setTypeface(Typeface.DEFAULT_BOLD);
        fcap.setGravity(Gravity.CENTER);
        if (surahPg && getResources().getConfiguration().screenWidthDp < 400) {
            fcap.setVisibility(View.GONE); // narrow screens: the caption gives way, the A-/A+ controls stay
        }
        row.addView(fcap, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(this, 44)));
        row.addView(fontBox, flp);
        final TextView ovf = sizeChip("\u22EF");
        ovf.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                android.widget.PopupMenu pm = new android.widget.PopupMenu(PageActivity.this, v);
                final boolean adm = Data.adminSessionActive();
                pm.getMenu().add(0, 1, 0, "إضافة إلى الورد اليومي");
                pm.getMenu().add(0, 2, 0, "علامة مرجعية");
                pm.getMenu().add(0, 3, 0, "ملاحظة على الصفحة");
                pm.getMenu().add(0, 4, 0, "تذكير يومي");
                pm.getMenu().add(0, 7, 0, "إبلاغ عن عطل أو إضافة مقترح");
                if (!adm) {
                    pm.getMenu().add(0, 5, 0, "مشاركة الصفحة");
                    pm.getMenu().add(0, 6, 0, "مشاركة فقرة");
                }
                pm.setOnMenuItemClickListener(new android.widget.PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(android.view.MenuItem it) {
                        switch (it.getItemId()) {
                            case 1: addToDailyWird(); break;
                            case 2:
                                boolean on = Extras2.toggleBookmark(getPageId());
                                toast(on ? "أضيفت إلى العلامات المرجعية" : "أزيلت من العلامات المرجعية");
                                break;
                            case 3: editNote(); break;
                            case 4: reminderDialog(); break;
                            case 5: sharePage(); break;
                            case 6: shareParagraphDialog(); break;
                            case 7: feedbackDialog(); break;
                            default: toggleReadingMode();
                        }
                        return true;
                    }
                });
                pm.show();
            }
        });
        // 1.425 (Fathy): the explanation is no longer a button that opens another screen - it is
        // drawn inside this page, under «معاني الكلمات», for every reader (see addExplain()).
        ovf.setContentDescription("خيارات الصفحة");
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                Ui.dp(this, 48), Ui.dp(this, 48));
        olp.setMargins(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0); // 1.456: the ⋯ no longer sits on the edge
        row.addView(ovf, olp);

        minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stepFont(value, -1);
            }
        });
        plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stepFont(value, 1);
            }
        });
        value.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                android.widget.PopupMenu menu = new android.widget.PopupMenu(PageActivity.this, value);
                for (int sz : FONT_SIZES) {
                    menu.getMenu().add(0, sz, 0, String.valueOf(sz));
                }
                menu.setOnMenuItemClickListener(new android.widget.PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(android.view.MenuItem item) {
                        Data.setPageFontSize(pageId, item.getItemId());
                        value.setText(String.valueOf(item.getItemId()));
                        recreateKeepingScroll();
                        return true;
                    }
                });
                menu.show();
            }
        });
        return row;
    }

    private Bitmap loadSampled(String path, int reqW) {
        try {
            // through Data so applied content packs win over shipped assets
            byte[] raw = Data.readAssetBytes(path);
            BitmapFactory.Options probe = new BitmapFactory.Options();
            probe.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(raw, 0, raw.length, probe);
            int sample = 1;
            while (reqW > 0 && probe.outWidth / sample > reqW * 2) {
                sample *= 2;
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
        } catch (Throwable e) {
            return null;
        }
    }

    /** Counters of the original app: a "سبح / إعادة" pair after these text blocks (block, target). */
    private static final java.util.Map<String, int[][]> INLINE_COUNTERS = new java.util.HashMap<String, int[][]>();

    static {
        // 2.04 (Fathy, 11 ديسمبر 2026، 09:26): العدادات رجعت جوه صفحة الوظيفة الإخلاصية زي ما كانت
        // قبل 1.430 (a416219d): ستة عدادات في wazefa وواحد في almotr. التراجع ده لصفحتين بس،
        // ومفيش أي حاجة تانية في الصفحة اتلمست.
        INLINE_COUNTERS.put("wazefa", new int[][]{{0, 66}, {2, 1}, {3, 100}, {4, 1}, {5, 1}, {6, 100}});
        INLINE_COUNTERS.put("almotr", new int[][]{{0, 129}});
    }

    private int inlineCounterTarget(int block) {
        int[][] spec = INLINE_COUNTERS.get(pageId);
        if (spec == null) {
            return -1;
        }
        for (int[] e : spec) {
            if (e[0] == block) {
                return e[1];
            }
        }
        return -1;
    }

    private TextView counterButton(String label, boolean primary) {
        TextView b = new ImgText(this);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(primary ? 0xFFFFFFFF : 0xFF0E4A38);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                primary ? new int[]{0xFF2FA37F, 0xFF0E5A44} : new int[]{0xFFF3EBD3, 0xFFDCCFA6});
        g.setCornerRadius(Ui.dp(this, 26));
        g.setStroke(Ui.dp(this, 2), primary ? 0xFFE0B84A : 0xFF0E5A44);
        b.setBackground(g);
        b.setElevation(Ui.dp(this, 3));
        return b;
    }

    /** Tap "سبح" = +1, "إعادة" = 0; saved per page and block. */
    private View inlineCounter(final int block, final int target) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 14));
        final SharedPreferences sp = getSharedPreferences("counters", MODE_PRIVATE);
        final String k = "i_" + pageId + "_" + block;
        final TextView num = new TextView(this);
        num.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        num.setTypeface(Typeface.DEFAULT_BOLD);
        num.setGravity(Gravity.CENTER);
        num.setTextColor(0xFF0E4A38);
        final TextView tgt = new TextView(this);
        tgt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        tgt.setGravity(Gravity.CENTER);
        tgt.setTextColor(0xFF4B6258);
        tgt.setText("من " + target);
        final Runnable show = new Runnable() {
            @Override
            public void run() {
                int n = sp.getInt(k, 0);
                num.setText(String.valueOf(n));
                num.setTextColor(n >= target ? 0xFFB8860B : 0xFF0E4A38);
            }
        };
        show.run();
        TextView go = counterButton("سبح", true);
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int n = sp.getInt(k, 0) + 1;
                sp.edit().putInt(k, n).apply();
                show.run();
                Extras.recordRound(pageId, 1);
                try {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                } catch (Throwable ignored) {
                }
            }
        });
        TextView reset = counterButton("إعادة", false);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sp.edit().putInt(k, 0).apply();
                show.run();
            }
        });
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER);
        mid.addView(num);
        mid.addView(tgt);
        row.addView(go, new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1f));
        row.addView(mid, new LinearLayout.LayoutParams(Ui.dp(this, 84), LinearLayout.LayoutParams.WRAP_CONTENT));
        row.addView(reset, new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1f));
        return row;
    }

    private View countersRow(int count) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView head = Ui.textImg(this, getString(R.string.reset), 13f, 0xCCFFFFFF);
        head.setTypeface(Data.typeface());

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        final SharedPreferences sp = getSharedPreferences("counters", MODE_PRIVATE);
        final List<TextView> chips = new ArrayList<>();
        String[] arabic = {"١", "٢", "٣", "٤", "٥", "٦", "٧", "٨", "٩", "٠"};
        for (int i = 0; i < count; i++) {
            final int idx = i;
            final TextView chip = Ui.chip(this, arabic[i % 10] + " · " + sp.getInt(key(idx), 0), 0xCC122F52);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
            chip.setLayoutParams(lp);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    int v2 = sp.getInt(key(idx), 0) + 1;
                    sp.edit().putInt(key(idx), v2).apply();
                    chip.setText(arabic[idx % 10] + " · " + v2);
                    Extras.recordRound(pageId, 1);
                }
            });
            chip.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    sp.edit().putInt(key(idx), 0).apply();
                    chip.setText(arabic[idx % 10] + " · 0");
                    return true;
                }
            });
            chips.add(chip);
            row.addView(chip);
        }
        head.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                for (int i = 0; i < chips.size(); i++) {
                    sp.edit().putInt(key(i), 0).apply();
                    chips.get(i).setText(("" + (i + 1)) + " · 0");
                }
            }
        });
        wrap.addView(row);
        wrap.addView(head);
        return wrap;
    }

    private String key(int i) {
        return "c_" + pageId + "_" + i;
    }

    private View audioBar(String path, String label) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setBackgroundColor(0xFF06182B);
        int p = Ui.dp(this, 8);
        bar.setPadding(p, p, p, p);

        final ImageButton play = new ImageButton(this);
        play.setImageResource(R.drawable.ic_play);
        play.setBackgroundColor(0xFFC9A227);
        bar.addView(play, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));

        final TextView time = Ui.text(this, "0:00", 12f, 0xFFF5F0E1);
        time.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        time.setTypeface(Typeface.DEFAULT);
        time.setSingleLine(true);
        bar.addView(time, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        final SeekBar seek = new SeekBar(this);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        bar.addView(seek, slp);

        if (label != null && label.length() > 0) {
            TextView l = Ui.text(this, label, 13f, 0xFFC9A227);
            l.setTypeface(Typeface.DEFAULT_BOLD);
            l.setSingleLine(true);
            l.setEllipsize(android.text.TextUtils.TruncateAt.END);
            l.setMaxWidth(Ui.dp(this, 120));
            l.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
            bar.addView(l, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        final MediaPlayer[] mp = new MediaPlayer[1];
        final Handler h = new Handler();
        handlers.add(h);
        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    if (mp[0] == null) {
                        MediaPlayer player = new MediaPlayer();
                        File f = Data.overlayFile(path);
                        if (f != null) {
                            FileInputStream in = new FileInputStream(f);
                            player.setDataSource(in.getFD());
                            in.close();
                        } else {
                            AssetFileDescriptor afd = getAssets().openFd(path);
                            player.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
                            afd.close();
                        }
                        player.prepare();
                        mp[0] = player;
                        players.add(player);
                        seek.setMax(player.getDuration());
                        player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                            @Override
                            public void onCompletion(MediaPlayer m) {
                                play.setImageResource(R.drawable.ic_play);
                                seek.setProgress(0);
                                time.setText("0:00");
                            }
                        });
                    }
                    if (mp[0].isPlaying()) {
                        mp[0].pause();
                        play.setImageResource(R.drawable.ic_play);
                    } else {
                        mp[0].start();
                        play.setImageResource(R.drawable.ic_pause);
                        tick(mp[0], seek, time, h);
                    }
                } catch (Exception e) {
                    play.setImageResource(R.drawable.ic_play);
                }
            }
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser && mp[0] != null) {
                    mp[0].seekTo(progress);
                    time.setText(fmt(progress));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
            }
        });
        return bar;
    }

    private void tick(final MediaPlayer player, final SeekBar seek, final TextView time, final Handler h) {
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    if (player != null && player.isPlaying()) {
                        seek.setProgress(player.getCurrentPosition());
                        time.setText(fmt(player.getCurrentPosition()));
                        h.postDelayed(this, 500);
                    }
                } catch (Exception ignored) {
                }
            }
        }, 500);
    }

    private String fmt(int ms) {
        int s = ms / 1000;
        return (s / 60) + ":" + String.format("%02d", s % 60);
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopAutoScroll();
        narrTick.removeCallbacksAndMessages(null);
        if (scrollView != null && pageId != null && !advancing) {
            Extras2.savePosition(pageId, scrollView.getScrollY());
        }
        for (MediaPlayer p : players) {
            try {
                if (p.isPlaying()) {
                    p.pause();
                }
            } catch (Exception ignored) {
            }
        }
    }

    /** Rebuilds the page when the admin session flips so the star button follows. */
    private void ensureFab() {
        if (fabRoot != null && Data.adminSessionActive() != fabShown) {
            fabShown = Data.adminSessionActive();
            recreateKeepingScroll();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        ensureFab();
        NarrService.setListener(narrListener);
        if (!narrOpen && NarrService.loaded(pageId) && NarrService.cur >= 0 && narrBar != null) {
            narrSetOpen(true);
        } else {
            narrRefresh();
        }
    }

    /** Editor-core accessors used by the floating admin button. */
    public String fabPageId() {
        return pageId;
    }

    /** وضع المشرف: the text block behind a tapped view, or -1 when the tap was not on a block.
     *  Lets the element editor hand a page's own text straight to the in-place editor that
     *  already exists (drafts, pre-save check, undo) instead of writing a second edit layer. */
    public int blockIndexFor(android.view.View v) {
        if (v == null) {
            return -1;
        }
        for (Integer k : blockViews.keySet()) {
            android.view.View b = blockViews.get(k);
            if (b == v || (b != null && b == v.getParent())) {
                return k;
            }
        }
        return -1;
    }

    /** Opened from search: highlight every match and scroll to the first one. */
    private void applyFind() {
        final String q = getIntent().getStringExtra("find");
        if (q == null || q.length() == 0 || scrollView == null) {
            return;
        }
        final String ql = q.toLowerCase();
        final TextView[] first = new TextView[1];
        final int[] firstAt = new int[]{-1};
        java.util.ArrayList<Integer> keys = new java.util.ArrayList<>(blockViews.keySet());
        java.util.Collections.sort(keys);
        for (int k : keys) {
            hlWalk(blockViews.get(k), ql, q.length(), first, firstAt);
        }
        if (first[0] == null) {
            return;
        }
        scrollView.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    TextView tv = first[0];
                    int y = 0;
                    View v = tv;
                    while (v != null && v != scrollView.getChildAt(0)) {
                        y += v.getTop();
                        v = (View) v.getParent();
                    }
                    if (tv.getLayout() != null && firstAt[0] >= 0) {
                        y += tv.getLayout().getLineTop(tv.getLayout().getLineForOffset(firstAt[0]));
                    }
                    scrollView.scrollTo(0, Math.max(0, y - Ui.dp(PageActivity.this, 140)));
                } catch (Throwable ignored) {
                }
            }
        }, 450);
    }

    private void hlWalk(View v, String ql, int len, TextView[] first, int[] firstAt) {
        if (v instanceof TextView && !(v instanceof android.widget.EditText)) {
            TextView tv = (TextView) v;
            CharSequence cs = tv.getText();
            String lo = cs == null ? "" : cs.toString().toLowerCase();
            int at = lo.indexOf(ql);
            if (at >= 0) {
                android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(cs);
                while (at >= 0) {
                    sb.setSpan(new android.text.style.BackgroundColorSpan(0xFFE4C76B), at, at + len, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new android.text.style.ForegroundColorSpan(0xFF06182B), at, at + len, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    at = lo.indexOf(ql, at + len);
                }
                tv.setText(sb, TextView.BufferType.SPANNABLE);
                if (first[0] == null) {
                    first[0] = tv;
                    firstAt[0] = lo.indexOf(ql);
                }
            }
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                hlWalk(g.getChildAt(i), ql, len, first, firstAt);
            }
        }
    }

    public int fabTextCount() {
        JSONArray t = page == null ? null : page.optJSONArray("texts");
        return t == null ? 0 : t.length();
    }

    public boolean isAutoScrolling() {
        return autoScrolling;
    }

    public void toggleAutoScroll() {
        if (autoScrolling) {
            stopAutoScroll();
            toast("توقف التمرير");
        } else {
            startAutoScroll();
            toast("بدأ التمرير البطيء - المس الشاشة للإيقاف");
        }
    }

    public void cycleAutoSpeed() {
        autoSpeed = (autoSpeed + 1) % AUTO_STEP.length;
        String name = autoSpeed == 0 ? "بطيء" : autoSpeed == 1 ? "متوسط" : "سريع";
        toast("سرعة التمرير: " + name);
    }

    public void copyPageText() {

        StringBuilder sb = new StringBuilder();
        JSONArray arr = page == null ? null : page.optJSONArray("texts");
        int n = arr == null ? 0 : arr.length();
        for (int i = 0; i < n; i++) {
            try {
                String t = Data.text(pageId, i);
                if (t != null) {
                    if (sb.length() > 0) {
                        sb.append("\n\n");
                    }
                    sb.append(t.trim());
                }
            } catch (Throwable ignored) {
            }
        }
        android.content.ClipboardManager cm =
                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(android.content.ClipData.newPlainText("page", sb.toString()));
        toast("تم نسخ محتوى الصفحة");
    }

    private void startAutoScroll() {
        if (scrollView == null) {
            return;
        }
        autoScrolling = true;
        autoHandler.postDelayed(autoTick, AUTO_TICK_MS);
    }

    private void stopAutoScroll() {
        autoScrolling = false;
        autoHandler.removeCallbacks(autoTick);
    }

    private final Runnable autoTick = new Runnable() {
        @Override
        public void run() {
            if (!autoScrolling || scrollView == null) {
                return;
            }
            scrollView.scrollBy(0, AUTO_STEP[autoSpeed]);
            autoHandler.postDelayed(this, AUTO_TICK_MS);
        }
    };

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        AdminFab.rowImageResult(this, req, res, data);
        if (req == REQ_PDF) {
            if (res != RESULT_OK || data == null || data.getData() == null) {
                return;
            }
            try {
                byte[] pdf = PdfExport.render(pageId, Data.pageLabel(pageId));
                java.io.OutputStream out = getContentResolver().openOutputStream(data.getData());
                if (out == null) {
                    toast("تعذر الحفظ");
                    return;
                }
                out.write(pdf);
                out.flush();
                out.close();
                toast("تم حفظ PDF");
            } catch (Throwable e) {
                toast("تعذر الحفظ");
            }
            return;
        }
        if (req == REQ_INLINE_IMAGE) {
            if (res != RESULT_OK || data == null || data.getData() == null) {
                return;
            }
            android.net.Uri uri = data.getData();
            String ext = extOf(uri);
            int after = inlineIndex < 0 ? 0 : inlineIndex;
            String rel = Data.addInlineImage(pageId, after, uri, ext);
            toast(rel != null ? "تمت إضافة الصورة" : "لم تتم الإضافة");
            if (rel != null) {
                page = Data.page(pageId);
                fillContent();
            }
            return;
        }
        if (req == REQ_REPLACE_IMAGE) {
            if (res != RESULT_OK || data == null || data.getData() == null) {
                return;
            }
            android.net.Uri uri = data.getData();
            if (pendingInlinePath != null) {
                boolean ok = Data.overwriteOverlayImage(pendingInlinePath, uri);
                toast(ok ? "تم استبدال الصورة" : "لم يتم الاستبدال");
                pendingInlinePath = null;
                if (ok) {
                    fillContent();
                }
                return;
            }
            if (pendingImageIndex >= 0) {
                String rel = Data.copyOverlayImage(pageId, "r" + pendingImageIndex, uri, extOf(uri));
                if (rel != null) {
                    Data.setPageImageEdit(pageId, pendingImageIndex, rel, false);
                    toast("تم استبدال الصورة");
                } else {
                    toast("لم يتم الاستبدال");
                }
                pendingImageIndex = -1;
                fillContent();
            }
            return;
        }
        if (req == StarFab.REQ_BANNER || req == StarFab.REQ_BG) {
            if (res != RESULT_OK || data == null || data.getData() == null) {
                return;
            }
            android.net.Uri uri = data.getData();
            String rel = Data.copyOverlayImage(pageId, req == StarFab.REQ_BANNER ? "bn" : "bg",
                    uri, extOf(uri));
            if (rel != null) {
                Data.setPageValue(pageId, req == StarFab.REQ_BANNER ? "banner" : "bg", rel);
                toast("تم الحفظ");
                recreate();
            } else {
                toast("لم يتم الحفظ");
            }
            return;
        }
        if (req != StarFab.REQ_IMAGE || res != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        android.net.Uri uri = data.getData();
        String ext = "png";
        String mime = getContentResolver().getType(uri);
        if (mime != null) {
            int slash = mime.indexOf('/');
            if (slash > 0 && slash < mime.length() - 1) {
                ext = mime.substring(slash + 1).replace("jpeg", "jpg");
            }
        }
        String rel = Data.addPageImage(pageId, uri, ext);
        toast(rel != null ? "تمت إضافة الصورة" : "لم تتم الإضافة");
        if (rel != null) {
            recreateKeepingScroll();
        }
    }

    @Override
    public void onBackPressed() {
        if (inlineEditor != null) {
            // 1.430 (Fathy): leaving the edit mode saves; only the explicit cancel button drops it.
            saveInlineEdit();
            return;
        }
        super.onBackPressed();
    }

    private void toast(String msg) {
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------- reader-side extras

    private final android.os.Handler draftHandler = new android.os.Handler();
    private Runnable draftTick;

    public boolean isFavorite() {
        return Extras.isFav(pageId);
    }

    /** «إضافة إلى الورد اليومي»: puts this page in the daily-wird queue, so the wird app shows a
     *  box named after the page (target 1) and that box opens this page again. */
    public void addToDailyWird() {
        if (pageId == null || pageId.length() == 0) {
            toast("الصفحة غير معروفة");
            return;
        }
        String label = Data.pageLabel(pageId);
        if (label == null || label.trim().length() == 0) {
            label = pageId;
        }
        label = label.trim();
        boolean queued = WirdAdd.add(this, pageId, label);
        toast(queued ? "أضيف إلى الورد اليومي: " + label
                : "في الورد اليومي بالفعل: " + label);
    }

    public String getPageId() {
        return pageId;
    }

    /** Pick one paragraph of this page and share it (section 2: مشاركة فقرة محددة). */
    public void shareParagraphDialog() {
        try {
            org.json.JSONArray texts = page == null ? null : page.optJSONArray("texts");
            if (texts == null || texts.length() == 0) {
                toast("لا يوجد نص في هذه الصفحة");
                return;
            }
            final java.util.List<String> blocks = new java.util.ArrayList<>();
            java.util.List<String> labels = new java.util.ArrayList<>();
            for (int i = 0; i < texts.length(); i++) {
                String t = Data.text(pageId, i);
                if (t == null || t.trim().length() == 0) {
                    continue;
                }
                blocks.add(t);
                String s = t.trim().replace('\n', ' ');
                labels.add(s.length() > 60 ? s.substring(0, 60) + "…" : s);
            }
            new ImgBuilder(this)
                    .setTitle("اختر الفقرة للمشاركة")
                    .setItems(labels.toArray(new String[0]),
                            new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d, int which) {
                                    Intent send = new Intent(Intent.ACTION_SEND);
                                    send.setType("text/plain");
                                    send.putExtra(Intent.EXTRA_TEXT,
                                            blocks.get(which) + "\n\n— " + Data.pageLabel(pageId));
                                    startActivity(Intent.createChooser(send, "مشاركة الفقرة"));
                                }
                            })
                    .show();
        } catch (Throwable e) {
            Data.saveCrash(e);
        }
    }

    public void toggleFavorite() {
        boolean on = Extras.toggleFav(pageId);
        Extras.audit((on ? "favourite added " : "favourite removed ") + pageId);
        toast(on ? "أضيفت إلى المفضلة" : "أزيلت من المفضلة");
    }

    public void editNote() {
        final EditText in = new EditText(this);
        in.setText(Extras.note(pageId));
        in.setTextDirection(View.TEXT_DIRECTION_RTL);
        in.setMinLines(3);
        in.setGravity(Gravity.RIGHT | Gravity.TOP);
        new ImgBuilder(this)
                .setTitle("ملاحظة على: " + Data.pageLabel(pageId))
                .setView(in)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        Extras.setNote(pageId, in.getText().toString());
                        toast("تم حفظ الملاحظة");
                    }
                })
                .setNeutralButton("حذف", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        Extras.setNote(pageId, "");
                        toast("تم حذف الملاحظة");
                    }
                })
                .setNegativeButton("إلغاء", null).show();
    }

    public void reminderDialog() {
        android.app.TimePickerDialog d = new android.app.TimePickerDialog(this,
                new android.app.TimePickerDialog.OnTimeSetListener() {
                    @Override
                    public void onTimeSet(android.widget.TimePicker view, int hour, int minute) {
                        Extras.setReminder(pageId, hour, minute, Data.pageLabel(pageId));
                        toast("تذكير يومي " + (hour < 10 ? "0" + hour : "" + hour) + ":"
                                + (minute < 10 ? "0" + minute : "" + minute));
                    }
                }, 6, 0, true);
        d.show();
    }

    public void sharePage() {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_SUBJECT, Data.pageLabel(pageId));
        i.putExtra(Intent.EXTRA_TEXT, Extras.pageTextForShare(pageId));
        startActivity(Intent.createChooser(i, "مشاركة الصفحة"));
    }

    public void toggleReadingMode() {
        boolean on = !Extras.readingMode();
        Extras.setReadingMode(on);
        toast(on ? "وضع القراءة: أخفيت شريط التحكم" : "وضع القراءة متوقف");
        recreateKeepingScroll();
    }

    /** Decodes a file with inSampleSize so a 4000px photo never lands full size in memory. */
    private static Bitmap decodeFileSampled(String path, int maxW) {
        try {
            BitmapFactory.Options probe = new BitmapFactory.Options(); // inSampleSize needs the bounds first
            probe.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, probe);
            int sample = 1;
            int w = probe.outWidth;
            while (maxW > 0 && w / (sample * 2) >= maxW) {
                sample *= 2;
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            return BitmapFactory.decodeFile(path, o);
        } catch (Throwable e) {
            Data.log("decode sampled failed: " + path + " " + e);
            return null;
        }
    }

    /** Full-screen view of a page image; tap to close. */
    private final java.util.List<Bitmap> gallery = new java.util.ArrayList<Bitmap>();
    private final java.util.List<String> gallerySrc = new java.util.ArrayList<String>();
    private final java.util.List<Integer> galleryIdx = new java.util.ArrayList<Integer>();
    private int fillGen;
    private static final java.util.concurrent.ExecutorService PHOTO_POOL =
            java.util.concurrent.Executors.newFixedThreadPool(3);

    /** Saves the original image bytes to Pictures/Awrad in the phone's gallery. */
    private boolean savePhoto(int idx) {
        try {
            if (android.os.Build.VERSION.SDK_INT < 29 || idx < 0 || idx >= gallerySrc.size()) {
                return false;
            }
            String src = gallerySrc.get(idx);
            byte[] raw;
            String name;
            if (src.startsWith("file:")) {
                File f = new File(src.substring(5));
                java.io.FileInputStream in = new java.io.FileInputStream(f);
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bo.write(buf, 0, n);
                }
                in.close();
                raw = bo.toByteArray();
                name = f.getName();
            } else {
                String a = src.substring(6);
                raw = Data.readAssetBytes(a);
                name = a.substring(a.lastIndexOf('/') + 1);
            }
            String lower = name.toLowerCase();
            String mime = lower.endsWith(".png") ? "image/png" : lower.endsWith(".webp") ? "image/webp"
                    : "image/jpeg";
            String base = name.indexOf('.') > 0 ? name.substring(0, name.lastIndexOf('.')) : name;
            String ext = mime.equals("image/png") ? ".png" : mime.equals("image/webp") ? ".webp" : ".jpg";
            android.content.ContentValues cv = new android.content.ContentValues();
            cv.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "awrad_" + pageId + "_" + base + ext);
            cv.put(android.provider.MediaStore.Images.Media.MIME_TYPE, mime);
            cv.put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Awrad");
            android.net.Uri u = getContentResolver().insert(
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (u == null) {
                return false;
            }
            java.io.OutputStream os = getContentResolver().openOutputStream(u);
            os.write(raw);
            os.close();
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    private void zoom(final Bitmap b0) {
        if (b0 == null) {
            return;
        }
        final int[] gi = {Math.max(0, gallery.indexOf(b0))};
        final Bitmap[] cur = {b0};
        final android.app.Dialog d = new android.app.Dialog(this,
                android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(0xFF000000);
        final ZoomImageView iv = new ZoomImageView(this);
        iv.setImageBitmap(b0);
        final TextView pos = Ui.chip(this, "", 0xAA101E30);
        pos.setTextDirection(View.TEXT_DIRECTION_LTR);
        frame.addView(iv, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        iv.setOnSingleTap(new Runnable() {
            @Override
            public void run() {
                d.dismiss();
            }
        });
        TextView closeChip = Ui.chip(this, "إغلاق", 0xAA101E30);
        FrameLayout.LayoutParams clp0 = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        clp0.gravity = Gravity.TOP | Gravity.START;
        clp0.setMargins(Ui.dp(this, 14), Ui.dp(this, 30), 0, 0);
        frame.addView(closeChip, clp0);
        closeChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                d.dismiss();
            }
        });
        // rotate chip (section 2: تدوير الصور)
        final int[] turns = {0};
        // swipe right = next photo, left = previous (Fathy, 33026539); only when not zoomed in
        if (gallery.size() > 1 && gallery.contains(b0)) {
            FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            plp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            plp.setMargins(0, Ui.dp(this, 30), 0, 0);
            frame.addView(pos, plp);
            pos.setText((gi[0] + 1) + " / " + gallery.size());
            iv.setOnSwipe(new ZoomImageView.SwipeListener() {
                @Override
                public void swipe(int dir) {
                    int n = gi[0] + dir;
                    if (n < 0 || n >= gallery.size()) {
                        return;
                    }
                    gi[0] = n;
                    cur[0] = gallery.get(n);
                    turns[0] = 0;
                    iv.setImageBitmap(cur[0]);
                    pos.setText((n + 1) + " / " + gallery.size());
                }
            });
        }
        TextView rotate = Ui.chip(this, "تدوير", 0xAA101E30);
        rotate.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_rotate, 0, 0, 0);
        rotate.setCompoundDrawablePadding(Ui.dp(this, 8));
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        rlp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        rlp.setMargins(0, 0, 0, Ui.dp(this, 24));
        frame.addView(rotate, rlp);
        rotate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                turns[0] = (turns[0] + 1) % 4;
                android.graphics.Matrix m = new android.graphics.Matrix();
                m.postRotate(turns[0] * 90f);
                Bitmap src = cur[0];
                Bitmap rotated = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
                iv.setImageBitmap(rotated);
            }
        });
        if (gallery.contains(b0)) {
            LinearLayout saveRow = new LinearLayout(this);
            saveRow.setOrientation(LinearLayout.HORIZONTAL);
            FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            slp.gravity = Gravity.BOTTOM | Gravity.START;
            slp.setMargins(Ui.dp(this, 14), 0, 0, Ui.dp(this, 76));
            TextView saveOne = Ui.chip(this, "حفظ الصورة", 0xAA101E30);
            saveOne.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    toast(savePhoto(gi[0]) ? "تم الحفظ في معرض الصور" : "تعذر الحفظ");
                }
            });
            TextView saveAll = Ui.chip(this, "حفظ كل الصور", 0xAA101E30);
            saveAll.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    int ok = 0;
                    for (int q = 0; q < gallery.size(); q++) {
                        if (savePhoto(q)) {
                            ok++;
                        }
                    }
                    toast(ok > 0 ? "تم حفظ " + ok + " صورة في معرض الصور (Pictures/Awrad)" : "تعذر الحفظ");
                }
            });
            LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            gap.setMargins(Ui.dp(this, 8), 0, 0, 0);
            saveRow.addView(saveOne);
            saveRow.addView(saveAll, gap);
            frame.addView(saveRow, slp);
        }
        d.setContentView(frame);
        d.show();
    }

    private long lastAdvance;

    /** Bottom of the page: auto-advance moves to the next page; combined with the
     *  slow-scroll pill this is the sequential reading mode (section 2). */
    private void onReachedBottom() {
        if (!Data.autoAdvance()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastAdvance < 2500) {
            return;
        }
        String next = nextPageId();
        if (next.length() == 0) {
            return;
        }
        lastAdvance = now;
        advancing = true; // onPause must not overwrite the reset position
        Intent i = new Intent(this, PageActivity.class);
        i.putExtra("page", next);
        startActivity(i);
        Theme.enter(this);
        finish();
    }

    /** The next page in the app's page order, or "" at the end. */
    private String nextPageId() {
        try {
            org.json.JSONArray ids = Data.pageIds();
            for (int i = 0; i < ids.length() - 1; i++) {
                if (pageId.equals(ids.optString(i))) {
                    return ids.optString(i + 1);
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private boolean advancing;

    @Override
    protected void onStop() {
        super.onStop();
        if (surahNumber() != 0 && !isChangingConfigurations() && Recite.isActive(surahNumber())) {
            Recite.stop();
        }
        // leaving this page stops its narration (back, home, other page); a locked screen does not
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        if (!isChangingConfigurations() && !advancing && pm != null && pm.isInteractive()
                && pageId != null && NarrService.loaded(pageId)) {
            NarrService.stopAll(this);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        narrTick.removeCallbacksAndMessages(null);
        NarrService.setListener(null);
        for (Handler h : handlers) {
            h.removeCallbacksAndMessages(null);
        }
        for (MediaPlayer p : players) {
            try {
                p.release();
            } catch (Exception ignored) {
            }
        }
        players.clear();
    }

    // ---------------- Quran recitation on surah pages
    private TextView[] ayTv;
    private int[] ayOff;
    private long reciteTouchMs;
    private TextView reciterTxt;
    private android.animation.ValueAnimator followAnim;

    private TextView reciterChip() {
        reciterTxt = new TextView(this);
        reciterTxt.setSingleLine(true);
        reciterTxt.setEllipsize(android.text.TextUtils.TruncateAt.END);
        reciterTxt.setGravity(Gravity.CENTER);
        reciterTxt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        reciterTxt.setTypeface(Typeface.DEFAULT_BOLD);
        reciterTxt.setMinWidth(Ui.dp(this, 48));
        reciterTxt.setContentDescription("القارئ");
        final boolean light = lum(effectiveBg()) > 140;
        reciterTxt.setTextColor(light ? 0xFF0E4A38 : 0xFFE0B84A);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(Ui.dp(this, 10));
        g.setStroke(Ui.dp(this, 1), light ? 0xFF0E4A38 : 0xFFE0B84A);
        reciterTxt.setBackground(g);
        reciterTxt.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        reciterTxt.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                reciterDialog();
            }
        });
        refreshReciterChip();
        return reciterTxt;
    }

    private void refreshReciterChip() {
        if (reciterTxt != null) {
            reciterTxt.setText(Recite.SHORT[Recite.picked(this)] + " \u25BE");
        }
    }

    private void reciteToggle() {
        final int s = surahNumber();
        final int n = Quran.surahAyat(s);
        if (Recite.isActive(s)) {
            if (Recite.isPlaying()) {
                Recite.pause();
            } else {
                Recite.resume();
            }
            return;
        }
        int r = Recite.playable(this, s, n);
        if (r < 0) {
            toast("لا يوجد تسجيل محمّل لهذه السورة. اختر القارئ ثم اضغط تحميل.");
            reciterDialog();
            return;
        }
        if (r != Recite.picked(this)) {
            toast("القارئ المختار غير محمّل، يُشغَّل " + Recite.SHORT[r]);
        }
        Recite.start(this, s, firstVisibleAyah(n), n, r, new Recite.Listener() {
            public void onAyah(int a) {
                followAyah(a);
            }

            public void onState(boolean playing) {
                if (narrIcon != null) {
                    narrIcon.setAlpha(playing ? 1f : 0.7f);
                }
            }
        });
    }

    private int firstVisibleAyah(int n) {
        if (scrollView == null || ayTv == null) {
            return 1;
        }
        int sy = scrollView.getScrollY();
        for (int a = 1; a <= n; a++) {
            if (ayTv[a] != null && ayahY(a) >= sy - Ui.dp(this, 8)) {
                return a;
            }
        }
        return 1;
    }

    private int ayahY(int a) {
        TextView tv = ayTv[a];
        android.text.Layout l = tv.getLayout();
        if (l == null) {
            return 0;
        }
        int y = l.getLineTop(l.getLineForOffset(Math.min(ayOff[a], Math.max(0, tv.getText().length() - 1)))) + tv.getPaddingTop();
        View v = tv;
        while (v != null && v != scrollView) {
            y += v.getTop();
            v = v.getParent() instanceof View ? (View) v.getParent() : null;
        }
        return y;
    }

    /** Keeps the ayah being recited in view with a slow glide; a manual scroll wins for two seconds. */
    private void followAyah(int a) {
        if (scrollView == null || ayTv == null || a >= ayTv.length || ayTv[a] == null) {
            return;
        }
        if (android.os.SystemClock.uptimeMillis() - reciteTouchMs < 2500) {
            return;
        }
        final int h = scrollView.getHeight();
        final int y = ayahY(a);
        final int from = scrollView.getScrollY();
        if (y > from + h * 0.12f && y < from + h * 0.55f) {
            return;
        }
        final int to = Math.max(0, y - Math.round(h * 0.25f));
        if (followAnim != null) {
            followAnim.cancel();
        }
        followAnim = android.animation.ValueAnimator.ofInt(from, to);
        followAnim.setDuration(Math.min(1400, 450 + Math.abs(to - from)));
        followAnim.setInterpolator(new android.view.animation.DecelerateInterpolator());
        followAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(android.animation.ValueAnimator va) {
                if (android.os.SystemClock.uptimeMillis() - reciteTouchMs < 400) {
                    va.cancel();
                    return;
                }
                scrollView.scrollTo(0, (Integer) va.getAnimatedValue());
            }
        });
        followAnim.start();
    }

    private void reciterDialog() {
        final int s = surahNumber();
        final int n = Quran.surahAyat(s);
        final android.app.AlertDialog[] dlg = new android.app.AlertDialog[1];
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 6));
        box.setBackgroundColor(Skin.c(0xFF0E1622));
        final int txt = Skin.text(0xFFF5F0E1), acc = Skin.accent(0xFFE0B84A), dim = Skin.dim(0xFFB9C7BF);
        TextView head = new TextView(this);
        head.setText("القارئ · سورة " + Quran.surahName(s));
        head.setTextColor(acc);
        head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setPadding(0, 0, 0, Ui.dp(this, 8));
        box.addView(head);
        final Runnable[] fill = new Runnable[1];
        fill[0] = new Runnable() {
            public void run() {
                while (box.getChildCount() > 1) {
                    box.removeViewAt(1);
                }
                for (int i = 0; i < Recite.NAME.length; i++) {
                    box.addView(reciterRow(i, s, n, txt, acc, dim, fill[0]));
                }
                TextView note = new TextView(PageActivity.this);
                note.setText("لا يُحمَّل شيء إلا بضغطك على تحميل.");
                note.setTextColor(dim);
                note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                note.setPadding(0, Ui.dp(PageActivity.this, 6), 0, 0);
                box.addView(note);
            }
        };
        fill[0].run();
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        dlg[0] = new android.app.AlertDialog.Builder(this).setView(sv).create();
        dlg[0].setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface d) {
                refreshReciterChip();
            }
        });
        dlg[0].show();
    }

    private View reciterRow(final int r, final int s, final int n, int txt, final int acc, int dim, final Runnable refresh) {
        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 52));
        row.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        final boolean sel = Recite.picked(this) == r;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView nm = new TextView(this);
        nm.setText((sel ? "\u25CF " : "\u25CB ") + Recite.NAME[r]);
        nm.setTextColor(sel ? acc : txt);
        nm.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        nm.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(nm);
        final TextView st = new TextView(this);
        st.setTextColor(dim);
        st.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        col.addView(st);
        row.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final TextView btn = new TextView(this);
        btn.setGravity(Gravity.CENTER);
        btn.setMinWidth(Ui.dp(this, 76));
        btn.setMinHeight(Ui.dp(this, 44));
        btn.setTextColor(acc);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(Ui.dp(this, 10));
        g.setStroke(Ui.dp(this, 1), acc);
        btn.setBackground(g);
        row.addView(btn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        nm.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Recite.pick(PageActivity.this, r);
                refreshReciterChip();
                refresh.run();
            }
        });
        if (Recite.downloaded(this, r, s, n)) {
            st.setText("محمّل \u2713 " + Recite.size(Recite.bytesOnDisk(this, r, s, n)));
            btn.setText("حذف");
            btn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (Recite.isActive(s)) {
                        Recite.stop();
                    }
                    Recite.delete(PageActivity.this, r, s, n);
                    refresh.run();
                }
            });
        } else {
            st.setText("جارٍ حساب الحجم…");
            btn.setText("تحميل");
            btn.setAlpha(0.5f);
            Recite.sizeOf(this, r, s, n, new Recite.Done() {
                public void run(long b) {
                    if (isDestroyed()) {
                        return;
                    }
                    if (b < 0) {
                        st.setText("غير متاح لهذه السورة");
                        btn.setVisibility(View.INVISIBLE);
                        return;
                    }
                    if (b == 0) {
                        st.setText("تعذّر معرفة الحجم (لا اتصال؟)");
                        return;
                    }
                    st.setText("الحجم " + Recite.size(b));
                    btn.setAlpha(1f);
                    btn.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            btn.setOnClickListener(null);
                            btn.setText("إلغاء");
                            btn.setOnClickListener(new View.OnClickListener() {
                                public void onClick(View v2) {
                                    Recite.cancelDownload();
                                }
                            });
                            Recite.download(PageActivity.this, r, s, n, new Recite.Progress() {
                                public void at(int d, int t) {
                                    st.setText("جارٍ التحميل " + (d * 100 / t) + "%");
                                }

                                public void end(boolean ok) {
                                    if (isDestroyed()) {
                                        return;
                                    }
                                    if (!ok) {
                                        toast("لم يكتمل التحميل");
                                    }
                                    refresh.run();
                                }
                            });
                        }
                    });
                }
            });
        }
        return row;
    }
}
