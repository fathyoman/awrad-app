package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.pdf.PdfRenderer;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.HorizontalScrollView;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/**
 * قارئ الكتب الداخلي: يفتح كتب PDF عبر android.graphics.pdf.PdfRenderer
 * (دون إنترنت ودون تطبيقات خارجية) ويعرض الكتب النصية المستوردة مقسّمة
 * إلى صفحات. تنقّل بالأسهم أو الضغط على أطراف الشاشة، علامة مرجعية
 * وملاحظة لكل صفحة، وحفظ لموضع القراءة يُستأنف عند الفتح التالي.
 * ملاحظة صادقة: صفحات PDF تُرسم كصور على أندرويد، لذا البحث داخل نص
 * الكتاب متاح للكتب النصية فقط.
 */
public class BookReaderActivity extends Activity {

    public static final int TXT_LINES_PER_PAGE = 38;
    // Fathy 42898522: text books paginate by characters at paragraph breaks (PDF-like pages).
    public static final int TXT_CHARS_PER_PAGE = 1400;
    private static final int FONT_MIN = 14;
    private static final int FONT_MAX = 28;

    private JSONObject book;
    private int page; // 0-based
    private int pages;

    private ParcelFileDescriptor pfd;
    private PdfRenderer renderer;
    private List<String> txtPages;

    private TextView pageLabel;
    private int fontSize;
    private HorizontalScrollView hwrap;
    // batch-e5 (Fathy): PDF reads like a PDF reader — vertical stack of width-fitted pages,
    // lazy render window around the visible page, pinch/button zoom, horizontal pan when zoomed.
    private LinearLayout pdfStack;
    private FrameLayout[] pdfSlots;
    private ImageView[] pdfViews;
    private float[] pdfAspects;
    private final java.util.HashSet<Integer> pdfRendered = new java.util.HashSet<Integer>();
    private java.util.concurrent.ExecutorService pdfExec;
    private float pdfZoomScale = 1f;
    private float pendingZoom = 1f;
    private boolean pdfFirstRender = true;
    private ImageView markBtn;
    private TextView txtView;
    private ScrollView scroll;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            Data.init(this);
            Extras.init(this);
            Theme.init(this);
            book = Library.book(getIntent().getStringExtra("book"));
            if (book == null) {
                setContentView(Ui.text(this, "الكتاب غير موجود", 18f, Ui.GOLD));
                return;
            }
            pages = book.optInt("pages", 1);
            page = getIntent().getIntExtra("page", Library.position(id()));
            page = Math.max(0, Math.min(page, pages - 1));
            fontSize = getSharedPreferences("awrad_reader", 0).getInt("font", 18);
            openBook();
            build();
        } catch (Throwable e) {
            Data.saveCrash(e);
            setContentView(Ui.text(this, "تعذر فتح الكتاب", 18f, Ui.GOLD));
        }
    }

    private String id() {
        return book == null ? "" : book.optString("id");
    }

    private void openBook() throws Exception {
        File f = Library.bookFile(book);
        if (Library.TYPE_PDF.equals(book.optString("type"))) {
            pfd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
            renderer = new PdfRenderer(pfd);
            pages = renderer.getPageCount();
        } else {
            BufferedReader br = new BufferedReader(
                    new InputStreamReader(new FileInputStream(f), "UTF-8"));
            List<String> lines = new ArrayList<String>();
            String line;
            int blanks = 0;
            while ((line = br.readLine()) != null) {
                String t = line.trim();
                if (t.length() >= 3 && t.matches("[=\\-_*~#]+")) {
                    continue; // separator art between sections (===== etc.)
                }
                if (t.isEmpty()) {
                    blanks++;
                    if (blanks > 1) {
                        continue;
                    }
                } else {
                    blanks = 0;
                }
                lines.add(line);
            }
            br.close();
            txtPages = new ArrayList<String>();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < lines.size(); i++) {
                sb.append(lines.get(i)).append('\n');
                boolean paraBreak = lines.get(i).trim().isEmpty();
                if ((sb.length() >= TXT_CHARS_PER_PAGE && paraBreak)
                        || sb.length() >= TXT_CHARS_PER_PAGE * 2) {
                    txtPages.add(sb.toString().trim());
                    sb.setLength(0);
                }
            }
            if (sb.toString().trim().length() > 0 || txtPages.isEmpty()) {
                txtPages.add(sb.toString().trim());
            }
            pages = txtPages.size();
        }
        page = Math.max(0, Math.min(page, pages - 1));
    }

    private PdfPagerView pager;

    private void buildPager() {
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        pager = new PdfPagerView(this, renderer, pages, page, new PdfPagerView.Host() {
            @Override
            public void onPageChanged(int p) {
                page = p;
                Library.setPosition(id(), page);
            }

            @Override
            public void onMenu() {
                pagerMenu();
            }
        });
        pager.primeFirst(dm.widthPixels);
        setContentView(pager);
    }

    private void pagerMenu() {
        final String[] items = {"الذهاب إلى صفحة", "علامة على هذه الصفحة", "ملاحظة", "بحث", "العلامات"};
        new ImgBuilder(this)
                .setTitle((pager.getPage() + 1) + " / " + pages)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        page = pager.getPage();
                        if (w == 0) {
                            goToPageDialog();
                        } else if (w == 1) {
                            boolean on = Library.toggleMark(id(), page);
                            Toast.makeText(BookReaderActivity.this,
                                    on ? "أُضيفت علامة على الصفحة " + (page + 1)
                                            : "أُزيلت العلامة", Toast.LENGTH_SHORT).show();
                        } else if (w == 2) {
                            noteDialog();
                        } else if (w == 3) {
                            searchDialog();
                        } else {
                            marksDialog();
                        }
                    }
                })
                .show();
    }

    private void build() {
        if (renderer != null) {
            buildPager();
            return;
        }
        FrameLayout root = new FrameLayout(this);
        Theme.apply(root);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        column.addView(header());
        column.addView(toolbar());

        scroll = new ScrollView(this);
        FrameLayout content = new FrameLayout(this);
        hwrap = new HorizontalScrollView(this);
        pdfStack = new LinearLayout(this);
        pdfStack.setOrientation(LinearLayout.VERTICAL);
        hwrap.addView(pdfStack, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        content.addView(hwrap, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        txtView = Ui.text(this, "", 18f, Theme.text());
        txtView.setTypeface(Data.typeface());
        txtView.setGravity(Gravity.RIGHT);
        txtView.setLineSpacing(0, 1.35f);
        int pad = Ui.dp(this, 18);
        txtView.setPadding(pad, pad, pad, pad);
        content.addView(txtView);

        scroll.addView(content);
        attachGestures(content);
        column.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        if (renderer != null) {
            buildPdfSlots();
            scroll.getViewTreeObserver().addOnScrollChangedListener(
                    new android.view.ViewTreeObserver.OnScrollChangedListener() {
                        @Override
                        public void onScrollChanged() {
                            updatePdfCenter();
                        }
                    });
            scroll.getViewTreeObserver().addOnGlobalLayoutListener(
                    new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
                        @Override
                        public void onGlobalLayout() {
                            scroll.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                            relayoutPdfSlots();
                            renderPdfWindow();
                            scroll.scrollTo(0, pdfOffsetOf(page));
                        }
                    });
        }
        render();
    }

    private int pdfContentWidth() {
        int w = scroll != null ? scroll.getWidth() : 0;
        if (w <= 0) {
            w = getResources().getDisplayMetrics().widthPixels;
        }
        return Math.round(w * pdfZoomScale);
    }

    private void buildPdfSlots() {
        pdfAspects = new float[pages];
        java.util.Arrays.fill(pdfAspects, 1.4142f);
        pdfSlots = new FrameLayout[pages];
        pdfViews = new ImageView[pages];
        pdfStack.removeAllViews();
        int w = pdfContentWidth();
        int sep = Ui.dp(this, 8);
        for (int i = 0; i < pages; i++) {
            FrameLayout slot = new FrameLayout(this);
            ImageView iv = new ImageView(this);
            iv.setAdjustViewBounds(true);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            slot.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            TextView ph = Ui.text(this, "صفحة " + (i + 1), 13f, Theme.textDim());
            ph.setGravity(Gravity.CENTER);
            slot.addView(ph, new FrameLayout.LayoutParams(-1, -1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, Math.round(w * pdfAspects[i]));
            lp.bottomMargin = sep;
            pdfStack.addView(slot, lp);
            pdfSlots[i] = slot;
            pdfViews[i] = iv;
        }
        measurePdfAspects();
    }

    private void ensurePdfExec() {
        if (pdfExec == null) {
            pdfExec = java.util.concurrent.Executors.newSingleThreadExecutor();
        }
    }

    private void measurePdfAspects() {
        ensurePdfExec();
        pdfExec.execute(new Runnable() {
            @Override
            public void run() {
                final float[] measured = new float[pages];
                for (int i = 0; i < pages; i++) {
                    PdfRenderer.Page pg = null;
                    try {
                        pg = renderer.openPage(i);
                        measured[i] = pg.getHeight() / (float) pg.getWidth();
                    } catch (Throwable t) {
                        measured[i] = 1.4142f;
                    } finally {
                        if (pg != null) {
                            try {
                                pg.close();
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                }
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || pdfSlots == null) {
                            return;
                        }
                        pdfAspects = measured;
                        relayoutPdfSlots();
                        updatePdfCenter();
                    }
                });
            }
        });
    }

    private void relayoutPdfSlots() {
        if (pdfSlots == null) {
            return;
        }
        int w = pdfContentWidth();
        for (int i = 0; i < pdfSlots.length; i++) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) pdfSlots[i].getLayoutParams();
            if (lp != null) {
                lp.width = w;
                lp.height = Math.round(w * pdfAspects[i]);
                pdfSlots[i].setLayoutParams(lp);
            }
        }
    }

    private int pdfOffsetOf(int idx) {
        int sep = Ui.dp(this, 8);
        int w = pdfContentWidth();
        int y = 0;
        for (int i = 0; i < idx && i < pdfAspects.length; i++) {
            y += Math.round(w * pdfAspects[i]) + sep;
        }
        return y;
    }

    private void updatePdfCenter() {
        if (renderer == null || pdfSlots == null) {
            return;
        }
        int centerY = scroll.getScrollY() + scroll.getHeight() / 2;
        int sep = Ui.dp(this, 8);
        int w = pdfContentWidth();
        int y = 0;
        int idx = pages - 1;
        for (int i = 0; i < pages; i++) {
            int h = Math.round(w * pdfAspects[i]) + sep;
            if (centerY < y + h) {
                idx = i;
                break;
            }
            y += h;
        }
        if (idx != page) {
            page = idx;
            Library.setPosition(id(), page);
            pageLabel.setText((page + 1) + " / " + pages);
            markBtn.setColorFilter(Library.isMarked(id(), page) ? Theme.accent() : Theme.textDim());
        }
        renderPdfWindow();
    }

    private void renderPdfWindow() {
        if (pdfViews == null) {
            return;
        }
        ensurePdfExec();
        final int lo = Math.max(0, page - 2);
        final int hi = Math.min(pages - 1, page + 2);
        for (int i = 0; i < pages; i++) {
            if (i < lo || i > hi) {
                ImageView iv = pdfViews[i];
                if (iv != null && iv.getDrawable() != null) {
                    android.graphics.drawable.Drawable d = iv.getDrawable();
                    iv.setImageDrawable(null);
                    if (d instanceof android.graphics.drawable.BitmapDrawable) {
                        ((android.graphics.drawable.BitmapDrawable) d).getBitmap().recycle();
                    }
                }
                pdfRendered.remove(i);
            }
        }
        final int bw = Math.min(pdfContentWidth(), 2200);
        final float zoomTag = pdfZoomScale;
        for (int i = lo; i <= hi; i++) {
            final int idx = i;
            if (pdfRendered.contains(idx)) {
                continue;
            }
            pdfRendered.add(idx);
            pdfExec.execute(new Runnable() {
                @Override
                public void run() {
                    PdfRenderer.Page pg = null;
                    Bitmap bmp = null;
                    try {
                        pg = renderer.openPage(idx);
                        int w2 = Math.max(300, bw);
                        int h2 = Math.round(w2 * (pg.getHeight() / (float) pg.getWidth()));
                        bmp = Bitmap.createBitmap(w2, h2, Bitmap.Config.ARGB_8888);
                        bmp.eraseColor(0xFFFFFFFF);
                        pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    } catch (Throwable t) {
                        bmp = null;
                    } finally {
                        if (pg != null) {
                            try {
                                pg.close();
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    final Bitmap fb = bmp;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (zoomTag != pdfZoomScale || pdfViews == null || idx >= pdfViews.length
                                    || isFinishing()) {
                                if (fb != null) {
                                    fb.recycle();
                                }
                                return;
                            }
                            ImageView iv = pdfViews[idx];
                            if (iv != null && fb != null) {
                                iv.setImageBitmap(fb);
                            }
                        }
                    });
                }
            });
        }
    }

    private View header() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Ui.dp(this, 14);
        bar.setPadding(pad, Ui.dp(this, 12), pad, Ui.dp(this, 6));

        TextView t = Ui.text(this, book.optString("title"), 19f, Theme.text());
        t.setTypeface(Data.typeface());
        t.setMaxLines(1);
        bar.addView(t, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        pageLabel = Ui.text(this, "", 13f, Theme.textDim());
        pageLabel.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        pageLabel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goToPageDialog();
            }
        });
        bar.addView(pageLabel);
        return bar;
    }

    private View toolbar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setPadding(0, 0, 0, Ui.dp(this, 4));

        bar.addView(pagePill("السابقة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                go(page + 1);
            }
        }));
        bar.addView(pagePill("التالية", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                go(page - 1);
            }
        }));
        markBtn = tool(R.drawable.ic_bookmark, "علامة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean on = Library.toggleMark(id(), page);
                Toast.makeText(BookReaderActivity.this,
                        on ? "أُضيفت علامة على الصفحة " + (page + 1)
                                : "أُزيلت العلامة", Toast.LENGTH_SHORT).show();
                render();
            }
        });
        bar.addView(markBtn);
        bar.addView(tool(R.drawable.ic_edit, "ملاحظة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                noteDialog();
            }
        }));
        if (renderer == null) {
            bar.addView(tool(R.drawable.ic_plus, "تكبير", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    zoom(2);
                }
            }));
            bar.addView(tool(R.drawable.ic_minus, "تصغير", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    zoom(-2);
                }
            }));
        } else {
            // batch-e5: زرّا تكبير/تصغير للـPDF مثل القارئ الحقيقي
            bar.addView(tool(R.drawable.ic_plus, "تكبير", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pdfZoom(pdfZoomScale + 0.5f);
                }
            }));
            bar.addView(tool(R.drawable.ic_minus, "تصغير", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pdfZoom(pdfZoomScale - 0.5f);
                }
            }));
        }
        bar.addView(tool(R.drawable.ic_search, "بحث", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                searchDialog();
            }
        }));
        bar.addView(tool(R.drawable.ic_bookmark, "العلامات", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                marksDialog();
            }
        }));
        return bar;
    }

    private ImageView tool(int icon, String desc, View.OnClickListener click) {
        ImageView v = Ui.icon(this, icon, 24);
        v.setContentDescription(desc);
        int pad = Ui.dp(this, 12);
        v.setPadding(pad, pad, pad, pad);
        v.setColorFilter(Theme.text());
        v.setOnClickListener(click);
        return v;
    }

    private TextView pagePill(String label, View.OnClickListener click) {
        TextView b = Ui.textImg(this, label, 15f, Theme.text());
        b.setTypeface(Data.typeface(), android.graphics.Typeface.BOLD);
        b.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(Ui.dp(this, 14));
        bg.setColor(Theme.withAlpha(Theme.accent(), 0x30));
        bg.setStroke(Ui.dp(this, 1), Theme.withAlpha(Theme.accent(), 0x80));
        b.setBackground(bg);
        int hp = Ui.dp(this, 16), vp = Ui.dp(this, 7);
        b.setPadding(hp, vp, hp, vp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        b.setLayoutParams(lp);
        b.setOnClickListener(click);
        return b;
    }

    /** RTL paging: a swipe left moves to the next page, a swipe right goes back. */
    private void attachGestures(View target) {
        final GestureDetector gd = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                        if (renderer != null) {
                            return false; // batch-e5: التنقل بالتمرير الرأسي
                        }
                        if (Math.abs(vx) > Math.abs(vy) * 1.4f && Math.abs(vx) > 700) {
                            if (vx < 0) {
                                go(page + 1);
                            } else {
                                go(page - 1);
                            }
                            return true;
                        }
                        return false;
                    }

                    @Override
                    public boolean onDoubleTap(MotionEvent e) {
                        if (renderer != null) {
                            pdfZoom(pdfZoomScale > 1f ? 1f : 2f);
                            return true;
                        }
                        return false;
                    }
                });
        final ScaleGestureDetector sd = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScaleBegin(ScaleGestureDetector d) {
                        pendingZoom = pdfZoomScale;
                        return renderer != null;
                    }

                    @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        pendingZoom = pdfZoomScale * d.getScaleFactor();
                        return true;
                    }

                    @Override
                    public void onScaleEnd(ScaleGestureDetector d) {
                        float[] steps = {1f, 1.5f, 2f, 2.5f, 3f};
                        float best = 1f;
                        for (float st : steps) {
                            if (Math.abs(st - pendingZoom) < Math.abs(best - pendingZoom)) {
                                best = st;
                            }
                        }
                        pdfZoom(best);
                    }
                });
        target.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                sd.onTouchEvent(ev);
                gd.onTouchEvent(ev);
                return false; // vertical scrolling stays with the ScrollView
            }
        });
    }

    private void pdfZoom(float z) {
        if (renderer == null || pdfSlots == null) {
            return;
        }
        z = Math.max(1f, Math.min(3f, z));
        if (Math.abs(z - pdfZoomScale) < 0.01f) {
            return;
        }
        pdfZoomScale = z;
        pdfRendered.clear();
        relayoutPdfSlots();
        renderPdfWindow();
        final int target = pdfOffsetOf(page);
        scroll.post(new Runnable() {
            @Override
            public void run() {
                scroll.scrollTo(0, target);
            }
        });
    }

    private void goToPageDialog() {
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setGravity(Gravity.CENTER);
        e.setHint("رقم الصفحة (1 - " + pages + ")");
        new ImgBuilder(this)
                .setTitle("الذهاب إلى صفحة")
                .setView(e)
                .setPositiveButton("اذهب", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        try {
                            int n = Integer.parseInt(e.getText().toString().trim());
                            go(Math.max(0, Math.min(n - 1, pages - 1)));
                        } catch (Exception ignored) {
                        }
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void go(int p) {
        if (p < 0 || p >= pages) {
            return;
        }
        page = p;
        Library.setPosition(id(), page);
        if (pager != null) {
            pager.setPage(p);
            return;
        }
        if (renderer != null) {
            pageLabel.setText((page + 1) + " / " + pages);
            markBtn.setColorFilter(Library.isMarked(id(), page) ? Theme.accent() : Theme.textDim());
            renderPdfWindow();
            final int target = pdfOffsetOf(p);
            scroll.post(new Runnable() {
                @Override
                public void run() {
                    scroll.smoothScrollTo(0, target);
                }
            });
        } else {
            render();
        }
    }

    private void render() {
        if (pager != null) {
            return;
        }
        pageLabel.setText((page + 1) + " / " + pages);
        markBtn.setColorFilter(Library.isMarked(id(), page) ? Theme.accent() : Theme.textDim());
        boolean pdf = renderer != null;
        hwrap.setVisibility(pdf ? View.VISIBLE : View.GONE);
        txtView.setVisibility(pdf ? View.GONE : View.VISIBLE);
        if (pdf) {
            renderPdfWindow();
            if (pdfFirstRender) {
                pdfFirstRender = false;
                final int target = pdfOffsetOf(page);
                scroll.post(new Runnable() {
                    @Override
                    public void run() {
                        scroll.scrollTo(0, target);
                    }
                });
            }
        } else {
            scroll.scrollTo(0, 0);
            txtView.setTextSize(fontSize);
            txtView.setText(txtPages.get(page));
        }
    }

    private void zoom(int delta) {
        int f = fontSize + delta;
        if (f < FONT_MIN || f > FONT_MAX) {
            return;
        }
        fontSize = f;
        getSharedPreferences("awrad_reader", 0).edit().putInt("font", fontSize).apply();
        float frac = pages > 1 ? page / (float) pages : 0f;
        try {
            openBook();
        } catch (Exception ignored) {
        }
        page = Math.max(0, Math.min((int) (frac * pages), pages - 1));
        Library.setPosition(id(), page);
        render();
    }

    private void noteDialog() {
        final EditText e = new EditText(this);
        e.setHint("ملاحظة على الصفحة " + (page + 1));
        e.setHintTextColor(Theme.textDim());
        e.setTextColor(Theme.text());
        e.setTextSize(15f);
        e.setTypeface(Data.typeface());
        e.setMinLines(3);
        e.setGravity(Gravity.TOP | Gravity.RIGHT);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        e.setText(Library.pageNote(id(), page));
        new ImgBuilder(this)
                .setTitle("ملاحظة الصفحة " + (page + 1))
                .setView(e)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        Library.setPageNote(id(), page, e.getText().toString());
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void searchDialog() {
        if (renderer != null) {
            Toast.makeText(this,
                    "البحث داخل النص متاح للكتب النصية؛ صفحات PDF تُعرض كصور",
                    Toast.LENGTH_LONG).show();
            return;
        }
        final EditText e = new EditText(this);
        e.setHint("ابحث داخل الكتاب…");
        e.setHintTextColor(Theme.textDim());
        e.setTextColor(Theme.text());
        e.setSingleLine(true);
        new ImgBuilder(this)
                .setTitle("البحث داخل الكتاب")
                .setView(e)
                .setPositiveButton("بحث", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        List<Library.Hit> hits = Library.searchInBook(book,
                                e.getText().toString());
                        if (hits.isEmpty()) {
                            Toast.makeText(BookReaderActivity.this, "لا نتائج",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        final String[] labels = new String[hits.size()];
                        for (int i = 0; i < hits.size(); i++) {
                            labels[i] = "ص " + (hits.get(i).page + 1) + " · "
                                    + hits.get(i).excerpt;
                        }
                        final List<Library.Hit> finalHits = hits;
                        new ImgBuilder(BookReaderActivity.this)
                                .setTitle("النتائج (" + hits.size() + ")")
                                .setItems(labels, new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dd, int which) {
                                        go(finalHits.get(which).page);
                                    }
                                })
                                .show();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void marksDialog() {
        JSONArray marks = Library.marks(id());
        if (marks.length() == 0) {
            Toast.makeText(this, "لا علامات بعد", Toast.LENGTH_SHORT).show();
            return;
        }
        final int[] pagesArr = new int[marks.length()];
        String[] labels = new String[marks.length()];
        for (int i = 0; i < marks.length(); i++) {
            pagesArr[i] = marks.optJSONObject(i).optInt("page");
            labels[i] = "صفحة " + (pagesArr[i] + 1);
        }
        new ImgBuilder(this)
                .setTitle("العلامات المرجعية")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        go(pagesArr[which]);
                    }
                })
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (book != null && page >= 0) {
            Library.setPosition(id(), page);
        }
        // Teardown runs off the UI thread: pager.close() waits up to 500ms for the decode
        // tasks, and the renderer must only be closed after they have all finished.
        final PdfPagerView pg = pager;
        final java.util.concurrent.ExecutorService ex = pdfExec;
        final ImageView[] views = pdfViews;
        final PdfRenderer rnd = renderer;
        final ParcelFileDescriptor fd = pfd;
        pager = null;
        pdfExec = null;
        pdfViews = null;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (pg != null) {
                        pg.close();
                    }
                } catch (Throwable ignored) {
                }
                try {
                    if (ex != null) {
                        ex.shutdownNow();
                    }
                } catch (Throwable ignored) {
                }
                if (views != null) {
                    for (ImageView iv : views) {
                        try {
                            if (iv != null && iv.getDrawable() != null) {
                                android.graphics.drawable.Drawable d = iv.getDrawable();
                                iv.setImageDrawable(null);
                                if (d instanceof android.graphics.drawable.BitmapDrawable) {
                                    ((android.graphics.drawable.BitmapDrawable) d).getBitmap().recycle();
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }
                if (rnd != null) {
                    try {
                        synchronized (rnd) {
                            rnd.close();
                        }
                    } catch (Throwable ignored) {
                    }
                }
                try {
                    if (fd != null) {
                        fd.close();
                    }
                } catch (Throwable ignored) {
                }
            }
        }, "book-teardown");
        t.setDaemon(true);
        t.start();
    }
}
