package com.fathyoman.awrad;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.widget.RemoteViews;

import java.util.Calendar;

/** The two "next prayer" dial widgets (Fathy's designs 34630747..34675115), drawn natively. */
public final class AwDial {
    private AwDial() {
    }

    static final String ACT_TICK = "com.fathyoman.awrad.DIAL_TICK";
    static final String[] PN5 = {"الفجر", "الظهر", "العصر", "المغرب", "العشاء"};
    static final int[] IDX = {0, 2, 3, 4, 5};
    static final int ACCENT = 0xFFF2D9A0, SOFT = 0xFFC9D1F0, CREAM = 0xFFFFF6E0;

    /** Prayer instants (ms) for yesterday, today, tomorrow: index = day*5 + prayer. */
    static long[] instants() {
        long[] out = new long[15];
        for (int d = -1; d <= 1; d++) {
            Calendar c = Calendar.getInstance();
            c.add(Calendar.DAY_OF_MONTH, d);
            double[] t = PrayerTimes.times(c, Extras.cityLat(), Extras.cityLon());
            for (int k = 0; k < 5; k++) {
                // 1.416: set the wall-clock hour and minute instead of adding ms to midnight.
                // On a DST-start day midnight does not exist, so Calendar jumps 00:00 to 01:00
                // and every prayer came out one hour late (reviewer: Cairo, 2026-04-24).
                double hrs = t[IDX[k]];
                if (Double.isNaN(hrs) || hrs < 0) {
                    hrs = 0;
                }
                int h = (int) Math.floor(hrs);
                int mi = (int) Math.round((hrs - h) * 60.0);
                if (mi >= 60) {
                    mi -= 60;
                    h++;
                }
                Calendar p = (Calendar) c.clone();
                p.set(Calendar.HOUR_OF_DAY, h % 24);
                p.set(Calendar.MINUTE, mi);
                p.set(Calendar.SECOND, 0);
                p.set(Calendar.MILLISECOND, 0);
                out[(d + 1) * 5 + k] = p.getTimeInMillis();
            }
        }
        return out;
    }

    static String fmt12(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        int h = c.get(Calendar.HOUR_OF_DAY), m = c.get(Calendar.MINUTE);
        String ap = h >= 12 ? "م" : "ص";
        int h12 = h % 12 == 0 ? 12 : h % 12;
        return AwWidgets.ar2(h12 + ":" + (m < 10 ? "0" : "") + m + " " + ap);
    }

    static void txt(Canvas cv, String s, float rightX, float topY, TextPaint p, Layout.Alignment al, float width) {
        StaticLayout sl;
        int w = (int) Math.ceil(width > 0 ? width : p.measureText(s) + 4);
        if (Build.VERSION.SDK_INT >= 23) {
            sl = StaticLayout.Builder.obtain(s, 0, s.length(), p, w).setAlignment(al)
                    .setTextDirection(android.text.TextDirectionHeuristics.RTL).setIncludePad(false).build();
        } else {
            sl = new StaticLayout(s, p, w, al, 1f, 0f, false);
        }
        if (al == Layout.Alignment.ALIGN_CENTER && width <= 0) {
            rightX += w / 2f; // callers pass the centre x: a centred label hangs left of it otherwise and gets clipped
        }
        cv.save();
        cv.translate(rightX - w, topY);
        sl.draw(cv);
        cv.restore();
    }

    static TextPaint tp(Typeface tf, float size, int color, boolean bold) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(tf);
        p.setTextSize(size);
        p.setColor(color);
        p.setFakeBoldText(bold);
        return p;
    }

    /** Draws design at dp size (W x H) scaled by sc. Returns bitmap. */
    static Bitmap render(boolean square, int cur, long prevMs, long nextMs, long nowMs, boolean drawTime) {
        final float W = square ? 220 : 380, H = square ? 220 : 170;
        final float sc = square ? 2f : 2f;
        Bitmap bm = Bitmap.createBitmap((int) (W * sc), (int) (H * sc), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        cv.scale(sc, sc);
        Typeface serif = Data.typeface();
        Typeface sans = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        float r = square ? 34 : 32;
        RectF box = new RectF(0, 0, W, H);
        Path clip = new Path();
        clip.addRoundRect(box, r, r, Path.Direction.CW);
        cv.save();
        cv.clipPath(clip);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setShader(new LinearGradient(0, 0, W, H, new int[]{0xFF3345A6, 0xFF1C2670, 0xFF0D1344}, new float[]{0, 0.52f, 1}, Shader.TileMode.CLAMP));
        cv.drawRect(box, bg);
        // lattice, faded towards the middle
        Paint lp = new Paint(Paint.ANTI_ALIAS_FLAG);
        lp.setStyle(Paint.Style.STROKE);
        lp.setStrokeWidth(0.8f);
        lp.setColor(0x33F2D9A0);
        for (float x = 0; x < W + 36; x += 36) {
            for (float y = 0; y < H + 36; y += 36) {
                cv.drawRect(x + 9, y + 9, x + 27, y + 27, lp);
                cv.save();
                cv.rotate(45, x + 18, y + 18);
                cv.drawRect(x + 9, y + 9, x + 27, y + 27, lp);
                cv.restore();
                cv.drawLine(x, y + 18, x + 9, y + 18, lp);
                cv.drawLine(x + 27, y + 18, x + 36, y + 18, lp);
                cv.drawLine(x + 18, y, x + 18, y + 9, lp);
                cv.drawLine(x + 18, y + 27, x + 18, y + 36, lp);
            }
        }
        cv.restore();
        // frames
        Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
        fp.setStyle(Paint.Style.STROKE);
        fp.setColor(0xCCF2D9A0);
        fp.setStrokeWidth(1.5f);
        cv.drawRoundRect(new RectF(0.75f, 0.75f, W - 0.75f, H - 0.75f), r, r, fp);
        fp.setColor(0x4DF2D9A0);
        fp.setStrokeWidth(1f);
        cv.drawRoundRect(new RectF(6, 6, W - 6, H - 6), r - 6, r - 6, fp);
        // star diamonds (wide only: top/bottom, 177 from right)
        if (!square) {
            star(cv, W - 177 - 7, 7);
            star(cv, W - 177 - 7, H - 7);
        }
        float remain = Math.max(0, nextMs - nowMs);
        float frac = Math.min(1f, Math.max(0f, (nowMs - prevMs) / (float) Math.max(1, nextMs - prevMs)));
        String hijriDay, hijriYear, week, name, tnext, prevLine;
        int[] h = Hijri.today();
        Calendar cal = Calendar.getInstance();
        week = Hijri.WEEKDAYS[(cal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY + 7) % 7];
        hijriDay = AwWidgets.ar(h[0]) + " " + Hijri.MONTHS[h[1] - 1];
        hijriYear = week + " \u00b7 " + AwWidgets.ar(h[2]) + " هـ";
        name = PN5[cur % 5];
        tnext = fmt12(nextMs);
        prevLine = "السابقة: " + PN5[(cur + 4) % 5] + " " + fmt12(prevMs);
        if (!square) {
            // info column: x from 20..(380-20-128-14=218 right edge of info = W-20)
            float right = W - 20;
            crescent(cv, right - 13, 31, 13);
            TextPaint p1 = tp(serif, 18, ACCENT, true);
            txt(cv, hijriDay, right - 36, 14, p1, Layout.Alignment.ALIGN_OPPOSITE, 170);
            TextPaint p2 = tp(sans, 11, SOFT, false);
            txt(cv, hijriYear, right - 36, 38, p2, Layout.Alignment.ALIGN_OPPOSITE, 170);
            TextPaint p3 = tp(sans, 11, ACCENT, true);
            txt(cv, "الصلاة القادمة", right, 77, p3, Layout.Alignment.ALIGN_OPPOSITE, 200);
            TextPaint p4 = tp(serif, 44, CREAM, true);
            float nw = p4.measureText(name);
            txt(cv, name, right, 86, p4, Layout.Alignment.ALIGN_OPPOSITE, nw + 6);
            TextPaint p5 = tp(sans, 15, ACCENT, true);
            txt(cv, tnext, right - nw - 14, 114, p5, Layout.Alignment.ALIGN_OPPOSITE, 80);
            Paint dl = new Paint(Paint.ANTI_ALIAS_FLAG);
            dl.setColor(0x47F2D9A0);
            dl.setStrokeWidth(1f);
            cv.drawLine(20 + 128 + 14, 137, right, 137, dl);
            checkmark(cv, right - 7, 150, 6.5f);
            TextPaint p6 = tp(sans, 12, SOFT, false);
            txt(cv, prevLine, right - 22, 143, p6, Layout.Alignment.ALIGN_OPPOSITE, 200);
            dial(cv, 20 + 64, 85, 1f, frac, drawTime, remain, true);
        } else {
            crescent(cv, W / 2 - 78, 24, 9);
            TextPaint p1 = tp(serif, 16, ACCENT, true);
            float hw = p1.measureText(hijriDay + " " + AwWidgets.ar(h[2]));
            txt(cv, hijriDay + " " + AwWidgets.ar(h[2]), W / 2 + hw / 2 + 24, 14, p1, Layout.Alignment.ALIGN_OPPOSITE, hw + 6);
            dial(cv, W / 2, 15 + 22 + 52, 104f / 128f, frac, drawTime, remain, false);
            TextPaint a = tp(sans, 10.5f, ACCENT, true), b = tp(serif, 30, CREAM, true), c = tp(sans, 13, ACCENT, true);
            float wa = a.measureText("القادمة"), wb = b.measureText(name), wc = c.measureText(tnext);
            float tot = wa + wb + wc + 16;
            float rx = W / 2 + tot / 2;
            txt(cv, "القادمة", rx, 162, a, Layout.Alignment.ALIGN_OPPOSITE, wa + 4);
            txt(cv, name, rx - wa - 8, 152, b, Layout.Alignment.ALIGN_OPPOSITE, wb + 6);
            txt(cv, tnext, rx - wa - wb - 16, 162, c, Layout.Alignment.ALIGN_OPPOSITE, wc + 6);
            Paint dl = new Paint(Paint.ANTI_ALIAS_FLAG);
            dl.setColor(0x47F2D9A0);
            dl.setStrokeWidth(1f);
            cv.drawLine(16, 188, W - 16, 188, dl);
            TextPaint p6 = tp(sans, 11, SOFT, false);
            float pw = p6.measureText(prevLine);
            txt(cv, prevLine, W / 2 + pw / 2 + 8, 194, p6, Layout.Alignment.ALIGN_OPPOSITE, pw + 6);
            checkmark(cv, W / 2 - pw / 2 - 6, 200, 6f);
        }
        return bm;
    }

    static void star(Canvas cv, float cx, float cy) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(ACCENT);
        Path s = new Path();
        s.moveTo(cx, cy - 7);
        s.lineTo(cx + 2.2f, cy - 2.2f);
        s.lineTo(cx + 7, cy);
        s.lineTo(cx + 2.2f, cy + 2.2f);
        s.lineTo(cx, cy + 7);
        s.lineTo(cx - 2.2f, cy + 2.2f);
        s.lineTo(cx - 7, cy);
        s.lineTo(cx - 2.2f, cy - 2.2f);
        s.close();
        cv.drawPath(s, p);
    }

    private static void crescent(Canvas cv, float cx, float cy, float rad) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(ACCENT);
        p.setStrokeWidth(rad * 0.12f);
        p.setStrokeCap(Paint.Cap.ROUND);
        Path c = new Path();
        c.addCircle(cx, cy, rad * 0.85f, Path.Direction.CW);
        Path cut = new Path();
        cut.addCircle(cx + rad * 0.5f, cy - rad * 0.4f, rad * 0.75f, Path.Direction.CW);
        cv.save();
        cv.clipPath(cut, android.graphics.Region.Op.DIFFERENCE);
        cv.drawPath(c, p);
        cv.restore();
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        f.setColor(ACCENT);
        cv.drawCircle(cx + rad * 0.55f, cy - rad * 0.55f, rad * 0.14f, f);
    }

    private static void checkmark(Canvas cv, float cx, float cy, float s) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(SOFT);
        p.setStrokeWidth(1.6f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        Path c = new Path();
        c.moveTo(cx - s * 0.5f, cy);
        c.lineTo(cx - s * 0.1f, cy + s * 0.4f);
        c.lineTo(cx + s * 0.5f, cy - s * 0.35f);
        cv.drawPath(c, p);
    }

    /** Dial centred at cx,cy; k scales the 128-unit design. */
    private static void dial(Canvas cv, float cx, float cy, float k, float frac, boolean drawTime, float remainMs, boolean wide) {
        cv.save();
        cv.translate(cx, cy);
        cv.scale(k, k);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0x80F2D9A0);
        p.setStrokeWidth(3f);
        for (int i = 0; i < 60; i++) {
            double a = Math.PI * 2 * i / 60;
            float x1 = (float) (Math.cos(a) * 61), y1 = (float) (Math.sin(a) * 61);
            cv.drawPoint(x1, y1, p);
        }
        p.setStrokeWidth(1f);
        p.setColor(0x47F2D9A0);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(0x73070A28);
        cv.drawCircle(0, 0, 42, fill);
        cv.drawCircle(0, 0, 42, p);
        p.setStrokeWidth(6f);
        p.setColor(0x33F2D9A0);
        cv.drawCircle(0, 0, 52, p);
        RectF oval = new RectF(-52, -52, 52, 52);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setShader(new LinearGradient(-52, -52, 52, 52, 0xFFFFF0C8, 0xFFD6AA5A, Shader.TileMode.CLAMP));
        p.setColor(0xFFFFF0C8);
        float sweep = Math.max(2f, 360f * frac);
        cv.drawArc(oval, -90, sweep, false, p);
        p.setShader(null);
        double ang = Math.toRadians(-90 + sweep);
        float kx = (float) (Math.cos(ang) * 52), ky = (float) (Math.sin(ang) * 52);
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        g.setShader(new RadialGradient(kx, ky, 13, 0xE6FFF0C8, 0x00FFF0C8, Shader.TileMode.CLAMP));
        cv.drawCircle(kx, ky, 13, g);
        Paint kn = new Paint(Paint.ANTI_ALIAS_FLAG);
        kn.setColor(0xFFFFF0C8);
        cv.drawCircle(kx, ky, 7, kn);
        kn.setStyle(Paint.Style.STROKE);
        kn.setStrokeWidth(2f);
        kn.setColor(0xFF1C2670);
        cv.drawCircle(kx, ky, 7, kn);
        kn.setStyle(Paint.Style.FILL);
        kn.setColor(0xFFD6AA5A);
        cv.drawCircle(kx, ky, 2.4f, kn);
        // labels inside the dial
        TextPaint a = tp(Typeface.create("sans-serif-medium", Typeface.NORMAL), wide ? 10.5f : 9.5f, SOFT, false);
        float aw = a.measureText("المتبقي");
        txt(cv, "المتبقي", aw / 2 + 2, wide ? -27 : -26, a, Layout.Alignment.ALIGN_CENTER, aw + 4);
        if (wide) {
            TextPaint b = tp(Typeface.create("sans-serif-medium", Typeface.NORMAL), 10, SOFT, false);
            float bw = b.measureText("ساعة · دقيقة");
            txt(cv, "ساعة \u00b7 دقيقة", bw / 2 + 2, 20, b, Layout.Alignment.ALIGN_CENTER, bw + 4);
        }
        cv.restore();
    }

    // ---------------------------------------------------------------- update

    static RemoteViews build(Context c, boolean square) {
        AwWidgets.init(c);
        long now = System.currentTimeMillis();
        long[] t = instants();
        int ni = 0;
        for (int i = 0; i < t.length; i++) {
            if (t[i] > now) {
                ni = i;
                break;
            }
        }
        long next = t[ni], prev = t[Math.max(0, ni - 1)];
        int cur = ni % 5;
        boolean live = Build.VERSION.SDK_INT >= 24;
        Bitmap bm = render(square, cur, prev, next, now, !live);
        RemoteViews r = new RemoteViews(c.getPackageName(), square ? R.layout.w_dial_sq : R.layout.w_dial_wide);
        r.setImageViewBitmap(R.id.bg, bm);
        if (live) {
            r.setViewVisibility(R.id.ch, android.view.View.VISIBLE);
            r.setChronometerCountDown(R.id.ch, true);
            r.setChronometer(R.id.ch, SystemClock.elapsedRealtime() + (next - now), null, true);
        } else {
            r.setViewVisibility(R.id.ch, android.view.View.GONE);
        }
        r.setOnClickPendingIntent(R.id.root, AwWidgets.openWeb(c, square ? 31 : 30, "sidebarGo('plus');AWP.go('pray')"));
        return r;
    }

    /** Light refresh: one inexact alarm every ~10 min while a dial widget exists. */
    static void schedule(Context c, boolean on) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        Intent i = new Intent().setClassName(c, "com.fathyoman.awrad.AwWidgets$NextWide").setAction(ACT_TICK);
        PendingIntent pi = PendingIntent.getBroadcast(c, 40, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (on) {
            am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 600000L, 600000L, pi);
        } else {
            am.cancel(pi);
        }
    }

    static void refreshAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (String cls : new String[]{"AwWidgets$NextWide", "AwWidgets$NextSquare"}) {
            ComponentName cn = new ComponentName(c, "com.fathyoman.awrad." + cls);
            int[] ids = m.getAppWidgetIds(cn);
            for (int id : ids) {
                try {
                    m.updateAppWidget(id, build(c, cls.endsWith("Square")));
                } catch (Throwable e) {
                    // keep the last good widget
                }
            }
        }
    }
}
