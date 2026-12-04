package com.fathyoman.awrad;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.pdf.PdfRenderer;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.OverScroller;

import java.util.HashMap;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * PDF viewer (1.415): one continuous vertical scroll of width-fitted pages, no side or top/bottom bars,
 * pinch / double-tap zoom, pan while zoomed. Keeps decoded bitmaps for the pages around the centre;
 * all decoding runs on one background thread (PdfRenderer allows one open page at a time).
 * The first page is decoded synchronously by the caller via {@link #primeFirst}.
 */
public class PdfPagerView extends View {

    public interface Host {
        void onPageChanged(int page);
        void onMenu();
    }

    private static final float MAX_ZOOM = 4f;
    private static final float RENDER_SCALE = 1.3f;

    private final PdfRenderer renderer;
    private final int pages;
    private final Host host;
    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private final Object lock = new Object();
    private final float[] aspect; // height / width per page, 0 = unknown
    private final HashMap<Integer, Bitmap> cache = new HashMap<Integer, Bitmap>();
    private final HashSet<Integer> inflight = new HashSet<Integer>();
    private Bitmap hi;
    private final java.util.HashSet<Integer> failed = new java.util.HashSet<Integer>();
    private int hiPage = -1;
    private float hiZoom = 0f;
    private boolean hiBusy;
    private boolean closed;

    // the viewport top is "aPage + aFrac of that page's height" (survives aspect ratios being learned late)
    private int aPage;
    private float aFrac;
    private int curPage;
    private float zoom = 1f, panX;
    private int renderW = 0;

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint blank = new Paint();
    private final Paint chip = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chipTx = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();
    private final RectF resetR = new RectF();
    private final float gap;

    private final ScaleGestureDetector sgd;
    private final GestureDetector gd;
    private final OverScroller fl;
    private ValueAnimator anim;
    private boolean scaling;
    private long t0 = android.os.SystemClock.elapsedRealtime();
    private boolean timed;
    private String why = "open";

    public PdfPagerView(Context c, PdfRenderer r, int pageCount, int startPage, Host h) {
        super(c);
        renderer = r;
        pages = pageCount;
        host = h;
        aPage = Math.max(0, Math.min(startPage, pages - 1));
        curPage = aPage;
        aFrac = 0f;
        aspect = new float[pages];
        gap = 2f * c.getResources().getDisplayMetrics().density;
        fl = new OverScroller(c);
        blank.setColor(0xFFFFFFFF);
        chip.setColor(0xCC222222);
        chipTx.setColor(0xFFFFFFFF);
        chipTx.setTextAlign(Paint.Align.CENTER);
        chipTx.setTextSize(13f * c.getResources().getDisplayMetrics().density);
        setBackgroundColor(0xFFE9E5DB);
        sgd = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScaleBegin(ScaleGestureDetector d) {
                cancelAnim();
                fl.forceFinished(true);
                scaling = true;
                return true;
            }

            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoomAbout(zoom * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }

            @Override
            public void onScaleEnd(ScaleGestureDetector d) {
                scaling = false;
                if (zoom < 1.02f) {
                    zoomAbout(1f, getWidth() / 2f, getHeight() / 2f);
                    panX = 0;
                }
                if (zoom < 1.4f) {
                    dropHi();
                } else {
                    wantHi();
                }
                invalidate();
            }
        });
        gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                fl.forceFinished(true);
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (zoom > 1.05f) {
                    animateZoom(1f, e.getX(), e.getY());
                } else {
                    animateZoom(2.5f, e.getX(), e.getY());
                }
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                if (!scaling && host != null) {
                    host.onMenu();
                }
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                if (zoom > 1.05f && resetR.contains(e.getX(), e.getY())) {
                    animateZoom(1f, getWidth() / 2f, getHeight() / 2f);
                    return true;
                }
                return false;
            }

            @Override
            public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                if (scaling) {
                    return true;
                }
                cancelAnim();
                panX = clampPanX(panX - dx);
                setSy(sy() + dy / zoom);
                afterMove();
                invalidate();
                return true;
            }

            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (scaling) {
                    return true;
                }
                cancelAnim();
                float maxY = Math.max(0f, totalH() * zoom - getHeight());
                fl.forceFinished(true);
                fl.fling(0, Math.round(sy() * zoom), 0, Math.round(-vy), 0, 0, 0, Math.round(maxY));
                flinging = true;
                postInvalidateOnAnimation();
                return true;
            }
        });
        gd.setIsLongpressEnabled(true);
    }

    /** Decode the first page on the calling thread so the screen opens with content. */
    public void primeFirst(int widthPx) {
        renderW = Math.round(widthPx * RENDER_SCALE);
        Bitmap b = decode(aPage, renderW);
        if (b != null) {
            synchronized (lock) {
                cache.put(aPage, b);
            }
        }
    }

    public int getPage() {
        return curPage;
    }

    public void setPage(int p) {
        p = Math.max(0, Math.min(p, pages - 1));
        fl.forceFinished(true);
        cancelAnim();
        aPage = p;
        aFrac = 0f;
        why = "goto";
        timed = false;
        t0 = android.os.SystemClock.elapsedRealtime();
        afterMove();
        invalidate();
    }

    public void close() {
        closed = true;
        cancelAnim();
        exec.shutdownNow();
        try {
            exec.awaitTermination(500, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
        }
        synchronized (lock) {
            cache.clear();
            failed.clear();
            hi = null;
        }
    }

    // ---- decode ----

    private Bitmap decode(int idx, int wpx) {
        synchronized (renderer) {
            PdfRenderer.Page pg = null;
            try {
                pg = renderer.openPage(idx);
                int pw = pg.getWidth(), ph = pg.getHeight();
                if (pw <= 0 || ph <= 0) {
                    return null;
                }
                aspect[idx] = ph / (float) pw;
                int w = Math.max(200, Math.min(wpx, 3000));
                int h = Math.round(w * aspect[idx]);
                Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                bmp.eraseColor(0xFFFFFFFF);
                pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return bmp;
            } catch (Throwable t) {
                return null;
            } finally {
                if (pg != null) {
                    try {
                        pg.close();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
    }

    private void want(final int idx) {
        if (idx < 0 || idx >= pages || closed || renderW <= 0) {
            return;
        }
        synchronized (lock) {
            if (cache.containsKey(idx) || inflight.contains(idx) || failed.contains(idx)) {
                return;
            }
            inflight.add(idx);
        }
        try {
            exec.execute(new Runnable() {
                @Override
                public void run() {
                    final Bitmap b = closed ? null : decode(idx, renderW);
                    post(new Runnable() {
                        @Override
                        public void run() {
                            synchronized (lock) {
                                inflight.remove(idx);
                                if (b != null && !closed && Math.abs(idx - curPage) <= 2) {
                                    cache.put(idx, b);
                                } else if (b == null && !closed) {
                                    failed.add(idx);
                                }
                            }
                            invalidate();
                        }
                    });
                }
            });
        } catch (Throwable ignored) {
        }
    }

    /** After any move: refresh the centre page, keep the cache window around it and tell the host. */
    private void afterMove() {
        // (flinging is cleared in computeScroll when the fling stops)
        int c = centerPage();
        if (c != curPage) {
            curPage = c;
            synchronized (lock) {
                java.util.Iterator<Integer> it = cache.keySet().iterator();
                while (it.hasNext()) {
                    if (Math.abs(it.next() - curPage) > 2) {
                        it.remove();
                    }
                }
                hi = null;
                hiPage = -1;
            }
            if (host != null) {
                host.onPageChanged(curPage);
            }
        }
        want(curPage);
        want(curPage + 1);
        want(curPage - 1);
        want(curPage + 2);
        if (zoom >= 1.4f) {
            wantHi();
        }
    }

    /** Frees the sharp bitmap (up to ~50MB) as soon as it can no longer be drawn. */
    private void dropHi() {
        synchronized (lock) {
            if (hi != null) {
                try {
                    hi.recycle();
                } catch (Throwable ignored) {
                }
            }
            hi = null;
            hiPage = -1;
            hiZoom = 0f;
        }
    }

    private void wantHi() {
        if (zoom < 1.4f || hiBusy || closed || renderW <= 0) {
            return;
        }
        final float z = Math.min(zoom, 2.5f);
        if (hiPage == curPage && hiZoom >= z - 0.01f) {
            return;
        }
        final int idx = curPage;
        final int w = Math.round(getWidth() * z * 1.2f);
        hiBusy = true;
        try {
            exec.execute(new Runnable() {
                @Override
                public void run() {
                    final Bitmap b = closed ? null : decode(idx, w);
                    post(new Runnable() {
                        @Override
                        public void run() {
                            hiBusy = false;
                            if (b != null && idx == curPage && !closed && zoom >= 1.4f) {
                                synchronized (lock) {
                                    hi = b;
                                    hiPage = idx;
                                    hiZoom = z;
                                }
                            } else if (b != null) {
                                b.recycle();
                            }
                            invalidate();
                        }
                    });
                }
            });
        } catch (Throwable ignored) {
            hiBusy = false;
        }
    }

    // ---- geometry (document units = pixels at zoom 1, pages fitted to the view width) ----

    private float asp(int idx) {
        float a = idx >= 0 && idx < pages ? aspect[idx] : 0f;
        return a > 0 ? a : 1.4142f;
    }

    private float pageH(int idx) {
        return getWidth() * asp(idx);
    }

    private float docTop(int idx) {
        float t = 0f;
        for (int i = 0; i < idx; i++) {
            t += pageH(i) + gap;
        }
        return t;
    }

    private float totalH() {
        return docTop(pages) - gap;
    }

    private float sy() {
        return docTop(aPage) + aFrac * pageH(aPage);
    }

    private void setSy(float v) {
        float max = Math.max(0f, totalH() - getHeight() / zoom);
        v = Math.max(0f, Math.min(max, v));
        float t = 0f;
        for (int i = 0; i < pages; i++) {
            float h = pageH(i);
            if (v < t + h + gap || i == pages - 1) {
                aPage = i;
                aFrac = h > 0 ? Math.max(0f, Math.min(1f, (v - t) / h)) : 0f;
                return;
            }
            t += h + gap;
        }
    }

    private int centerPage() {
        float v = sy() + getHeight() / (2f * zoom);
        float t = 0f;
        for (int i = 0; i < pages; i++) {
            float h = pageH(i);
            if (v < t + h + gap) {
                return i;
            }
            t += h + gap;
        }
        return pages > 0 ? pages - 1 : 0;
    }

    private float clampPanX(float v) {
        float m = Math.max(0f, (getWidth() * zoom - getWidth()) / 2f);
        return Math.max(-m, Math.min(m, v));
    }

    /** Zoom keeping the document point under (fx, fy) where it is. */
    private void zoomAbout(float z, float fx, float fy) {
        z = Math.max(1f, Math.min(MAX_ZOOM, z));
        float w = getWidth();
        float left = (w - w * zoom) / 2f + panX;
        float docX = (fx - left) / zoom;
        float docY = sy() + fy / zoom;
        zoom = z;
        float nleft = fx - docX * zoom;
        panX = clampPanX(nleft - (w - w * zoom) / 2f);
        setSy(docY - fy / zoom);
        afterMove();
        invalidate();
    }

    private void cancelAnim() {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
    }

    private void animateZoom(final float z1, final float fx, final float fy) {
        cancelAnim();
        final float z0 = zoom;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(180);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                float f = (Float) a.getAnimatedValue();
                zoomAbout(z0 + (z1 - z0) * f, fx, fy);
                if (f >= 1f) {
                    if (zoom < 1.4f) {
                        dropHi();
                    } else {
                        wantHi();
                    }
                }
            }
        });
        anim.start();
    }

    // ---- input ----

    private boolean flinging;

    @Override
    public void computeScroll() {
        if (fl.computeScrollOffset()) {
            setSy(fl.getCurrY() / zoom);
            afterMove();
            postInvalidateOnAnimation();
        } else if (flinging) {
            flinging = false;
            if (zoom >= 1.4f) {
                wantHi();
            }
            invalidate();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        sgd.onTouchEvent(ev);
        if (!scaling) {
            gd.onTouchEvent(ev);
        }
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        if ((a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) && zoom > 1.05f) {
            wantHi();
        }
        return true;
    }

    // ---- draw ----

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        if (renderW <= 0) {
            renderW = Math.round(w * RENDER_SCALE);
        }
        panX = clampPanX(panX);
        afterMove();
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float top = sy();
        float t = docTop(aPage);
        float left = (w - w * zoom) / 2f + panX;
        boolean drewCurrent = false;
        for (int i = aPage; i < pages; i++) {
            float ph = pageH(i);
            float y0 = (t - top) * zoom;
            if (y0 > h) {
                break;
            }
            float y1 = y0 + ph * zoom;
            if (y1 >= 0) {
                Bitmap b;
                synchronized (lock) {
                    b = (i == curPage && hi != null && hiPage == i && zoom > 1.3f) ? hi : cache.get(i);
                }
                dst.set(left, y0, left + w * zoom, y1);
                if (b == null) {
                    c.drawRect(dst, blank);
                } else {
                    c.drawBitmap(b, null, dst, paint);
                }
                if (i == curPage && b != null) {
                    drewCurrent = true;
                }
            }
            t += ph + gap;
        }
        if (!timed && drewCurrent) {
            timed = true;
            android.util.Log.i("PDFPAGE", why + " page=" + curPage + " ms=" + (android.os.SystemClock.elapsedRealtime() - t0));
        }
        if (zoom > 1.05f) {
            float d = getResources().getDisplayMetrics().density;
            float rw = 56 * d, rh = 32 * d;
            resetR.set(w - rw - 10 * d, h - rh - 10 * d, w - 10 * d, h - 10 * d);
            c.drawRoundRect(resetR, 16 * d, 16 * d, chip);
            c.drawText("1\u00d7", resetR.centerX(), resetR.centerY() + 5 * d, chipTx);
        }
    }
}
