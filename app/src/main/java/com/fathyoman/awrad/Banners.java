package com.fathyoman.awrad;

import android.app.Activity;
import android.graphics.Bitmap;
import java.io.File;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/** Renders menu entries as their original calligraphy banner images,
 *  width fit, height by image aspect - no stretching, original order. */
public final class Banners {

    public interface Opener {
        void open(JSONObject item);
    }

    public interface LongPress {
        void longPress(JSONObject item);
    }

    private Banners() {
    }

    private static final String LIST_PATTERN = "img/efae76f6c3f2b985090afa1f50900af8.webp";

    // ---- themed banner planks (Fathy 43087858 + 43089404) --------------------
    // The original banner lettering is extracted as a luminance mask and tinted
    // with a muted grey that follows the theme, over a code-drawn dark plank
    // (radial gradient + the same pattern, tinted). Planks stay dark and
    // low-saturation in every look; the classic look reproduces the shipped
    // images. Composed bitmaps are cached per banner and skin version.
    private static android.util.LruCache<String, Bitmap> plankCache;
    private static Bitmap patMask;

    private static int lerpC(int a, int b, float f) {
        return Color.argb(255,
                (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * f),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * f),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f));
    }

    private static int muteCap(int col, float satF, float valF, float minV, float maxV) {
        float[] hsv = new float[3];
        Color.colorToHSV(col, hsv);
        hsv[1] *= satF;
        hsv[2] = Math.min(maxV, Math.max(minV, hsv[2] * valF));
        return Color.HSVToColor(hsv);
    }

    private static int mute(int col, float satF, float valF) {
        float[] hsv = new float[3];
        Color.colorToHSV(col, hsv);
        hsv[1] *= satF;
        hsv[2] *= valF;
        return Color.HSVToColor(hsv);
    }

    private static int lum(int p) {
        return (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000;
    }

    /** White bitmap whose alpha is the source's luminance above the plank's background. */
    private static Bitmap lumMask(Bitmap src, int t0, int t1, int cap) {
        int w = src.getWidth(), h = src.getHeight();
        int[] px = new int[w * h];
        src.getPixels(px, 0, w, 0, 0, w, h);
        for (int i = 0; i < px.length; i++) {
            int al = (lum(px[i]) - t0) * cap / Math.max(1, t1 - t0);
            al = al < 0 ? 0 : al > cap ? cap : al;
            px[i] = (al << 24) | 0xFFFFFF;
        }
        Bitmap m = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        m.setPixels(px, 0, w, 0, 0, w, h);
        return m;
    }

    private static Bitmap patternMask(Activity a) {
        if (patMask != null) {
            return patMask;
        }
        Bitmap pat = Img.get(a, LIST_PATTERN);
        if (pat == null) {
            return null;
        }
        Bitmap half = Bitmap.createScaledBitmap(pat, pat.getWidth() / 2, pat.getHeight() / 2, true);
        patMask = lumMask(half, 42, 120, 90);
        return patMask;
    }

    /** Muted grey lettering tone for the active look (never pure white). */
    static int letterColor() {
        if (Skin.classic()) {
            return 0xFF8A8F90; // measured from the shipped banners (RGB 138,143,144)
        }
        int c = lerpC(0xFF8A8F90, Skin.text(0xFFF5F0E1), 0.22f);
        if (lum(c) < 112) {
            c = lerpC(c, 0xFFE8E8E8, 0.45f);
        }
        return c;
    }

    /** The banner as a themed plank: code-drawn muted dark base + original lettering, tinted. */
    /** 1.489: the picture the supervisor picked for this row, read from the overlay folder. */
    static Bitmap rowOwnPic(String rowId, int maxW) {
        return overlayPic(Data.rowImage(rowId), maxW);
    }

    /** 1.490: the picture the supervisor picked as this row's background (rb|<rowId>). */
    static Bitmap rowBackPic(String rowId, int maxW) {
        return overlayPic(Data.rowBack(rowId), maxW);
    }

    static Bitmap overlayPic(String rel, int maxW) {
        if (rel == null) {
            return null;
        }
        File f = Data.overlayFile(rel);
        if (f == null) {
            return null;
        }
        try {
            android.graphics.BitmapFactory.Options b = new android.graphics.BitmapFactory.Options();
            b.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath(), b);
            int sample = 1;
            while (maxW > 0 && b.outWidth / sample > maxW * 2 && sample < 8) {
                sample *= 2;
            }
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap out = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (out == null) {
                return null;
            }
            if (maxW > 0 && out.getWidth() > maxW) {
                out = Bitmap.createScaledBitmap(out, maxW,
                        Math.max(1, maxW * out.getHeight() / out.getWidth()), true);
            }
            return out;
        } catch (Throwable e) {
            Data.log("row pic failed " + rel + " " + e);
            return null;
        }
    }

    static Bitmap plank(Activity a, String title) {
        if (plankCache == null) {
            plankCache = plankCacheBytes();
        }
        String key = title + "@" + Skin.version();
        Bitmap hit = plankCache.get(key);
        if (hit != null) {
            return hit;
        }
        Bitmap banner = title.length() == 0 ? null : Img.get(a, title);
        int w = banner == null ? 559 : banner.getWidth();
        int h = banner == null ? 169 : banner.getHeight();
        Bitmap out = base(a, w, h);
        Canvas cv = new Canvas(out);
        if (banner != null) {
            Paint lp = new Paint();
            lp.setColorFilter(new PorterDuffColorFilter(letterColor(), PorterDuff.Mode.SRC_IN));
            cv.drawBitmap(lumMask(banner, 85, 150, 255), 0, 0, lp);
        }
        plankCache.put(key, out);
        return out;
    }

    /** The plank base alone: code-drawn muted dark wood, the same for every row and every skin. */
    static Bitmap base(Activity a, int w, int h) {
        final int center, edge, stroke;
        if (Skin.classic()) {
            center = 0xFF2E6450;
            edge = 0xFF0C1E22;
            stroke = 0xFF427A64;
        } else {
            center = muteCap(Skin.cardTop(0xFF2E6450), 0.55f, 0.8f, 0.16f, 0.42f);
            edge = muteCap(Skin.cardBottom(0xFF0C1E22), 0.5f, 0.5f, 0.08f, 0.22f);
            stroke = lerpC(center, 0xFFFFFFFF, 0.22f);
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new RadialGradient(w / 2f, h * 0.42f, (float) Math.hypot(w, h) * 0.62f,
                center, edge, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, p);
        p.setShader(null);
        Bitmap pm = patternMask(a);
        if (pm != null) {
            Paint pp = new Paint();
            pp.setColorFilter(new PorterDuffColorFilter(stroke, PorterDuff.Mode.SRC_IN));
            cv.drawBitmap(pm, null, new Rect(0, 0, w, h), pp);
        }
        p.setShader(new LinearGradient(0, h * 0.55f, 0, h, 0x00000000, 0x22000000,
                Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, p);
        p.setShader(null);
        return out;
    }

    /** The drawer rows that carry no banner image: the same plank, the title drawn on it in the
     *  banners' own face and grey, two lines at most, never an ellipsis (Fathy: rows stay images). */
    static Bitmap drawnRow(Activity a, String title) {
        int w = 559, h = 169;
        if (drawnCache == null) {
            drawnCache = plankCacheBytes();
        }
        String key = title + "@" + Skin.version();
        Bitmap hit = drawnCache.get(key);
        if (hit != null) {
            return hit;
        }
        Bitmap out = base(a, w, h);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(TextPlank.face(a, menuStyle));
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(letterColor());
        p.setShadowLayer(3f, 0f, 2f, 0xCC000000);
        p.setSubpixelText(true);
        float maxW = w - 2 * 16f;
        float size = 96f;
        java.util.List<String> lines = null;
        for (int k = 0; k < 40 && size > 44f; k++) {
            p.setTextSize(size);
            lines = TextPlank.wrap(p, title, maxW);
            boolean over = false;
            for (int i = 0; i < lines.size(); i++) {
                if (p.measureText(lines.get(i)) > maxW) {
                    over = true;
                    break;
                }
            }
            Paint.FontMetrics fmk = p.getFontMetrics();
            float lhk = (fmk.descent - fmk.ascent) * 0.96f;
            /* 1.453: the height has to fit as well - two lines at 96px are taller than the
               canvas, so the first line was cut at the top and the second at the bottom. */
            if (!over && lines.size() <= 2 && lhk * lines.size() <= h - 24f) {
                break;
            }
            size -= 3f;
        }
        if (lines != null && lines.size() > 0) {
            Paint.FontMetrics fm = p.getFontMetrics();
            float lh = (fm.descent - fm.ascent) * 0.96f;
            float y = (h - lh * lines.size()) / 2f - fm.ascent;
            for (int i = 0; i < lines.size(); i++) {
                cv.drawText(lines.get(i), w / 2f, y, p);
                y += lh;
            }
        }
        drawnCache.put(key, out);
        return out;
    }

    /** 1.453 (Fathy 2:46 PM): the drawer plank drawn at the row's own pixel size - same base,
     *  same face, one title size for the whole list, and the text measured to fit both the width
     *  and the height so nothing is cut. */
    /* 1.471 (Main, Fathy "استبدل"): a row whose own title image has its lettering burned in
       too small to read next to the banners is drawn as a plank instead, in that image's own
       background colour. The image stays in the package, the page text is untouched - this
       is display only. */
    private static final java.util.Map<String, Integer> DRAWN_INSTEAD = new java.util.HashMap<String, Integer>();

    static {
        DRAWN_INSTEAD.put("vggf", 0xFF06111B);
        DRAWN_INSTEAD.put("wast5", 0xFF112F2B);
        DRAWN_INSTEAD.put("wast6", 0xFF112F2B);
        DRAWN_INSTEAD.put("gguiu", 0xFF0C2125);
        DRAWN_INSTEAD.put("m57", 0xFF0C2125);
        DRAWN_INSTEAD.put("wasl1", 0xFF122E2C);
        DRAWN_INSTEAD.put("wasl2", 0xFF122E2C);
        DRAWN_INSTEAD.put("wasl3", 0xFF122E2C);
    }

    /* 1.478 (Main): every drawn row has to sit in the banners' green family. A row whose own
       image gave a dark colour reads darker than its neighbours (vggf was 0xFF06111B, luma 15),
       so anything under the family's floor falls back to the shared default instead. */
    private static final int DRAWN_DEFAULT = 0xFF112F2B;
    private static final int DRAWN_MIN_LUMA = 30;

    /* 1.486 (Fathy 76161626): «ومن أوراده» is the one drawer row that reads a step bigger and bold
       than its neighbours. Every other drawn row keeps the single size layPlank settles on. */
    private static final String BIG_ROW = "\u0648\u0645\u0646 \u0623\u0648\u0631\u0627\u062f\u0647";

    private static int drawnTint(String pageId, String rowId) {
        Integer tint = DRAWN_INSTEAD.containsKey(pageId)
                ? DRAWN_INSTEAD.get(pageId) : DRAWN_INSTEAD.get(rowId);
        if (tint == null) return 0;
        int c = tint.intValue();
        int luma = (int) (0.2126 * ((c >> 16) & 0xFF)
                + 0.7152 * ((c >> 8) & 0xFF) + 0.0722 * (c & 0xFF));
        return luma < DRAWN_MIN_LUMA ? DRAWN_DEFAULT : c;
    }

    /* 1.473 (Main): a drawn row with no text title falls back to the title its own row is
       labelled with, so it never drops back to painting the original image. */
    private static final java.util.Map<String, String> DRAWN_TEXT = new java.util.HashMap<String, String>();

    static {
        DRAWN_TEXT.put("vggf", "ومن أوراده");
        DRAWN_TEXT.put("wast5", "آداب المريد مع إخوانه");
        DRAWN_TEXT.put("wast6", "آداب المريد مع نفسه");
        DRAWN_TEXT.put("gguiu", "الخامسة والسادسة والسابعة");
        DRAWN_TEXT.put("wasl1", "وصل");
        DRAWN_TEXT.put("wasl2", "وصل");
        DRAWN_TEXT.put("wasl3", "وصل");
        DRAWN_TEXT.put("m57", "أدعية اليوم والليلة الموصطفوية");
    }

    static Bitmap drawerRow(Activity a, String title, int w, int h) {
        return drawerRow(a, title, w, h, 0);
    }

    static Bitmap drawerRow(Activity a, String title, int w, int h, int tint) {
        return drawerRow(a, title, w, h, tint, 0, 0);
    }

    /** 1.490: the drawn row takes the supervisor's own title colour (rl|) and size (rf|) when set. */
    static Bitmap drawerRow(Activity a, String title, int w, int h, int tint, int color, int sizeDp) {
        if (w <= 0 || h <= 0) {
            return null;
        }
        if (drawnCache == null) {
            drawnCache = plankCacheBytes();
        }
        String key = "d" + w + "x" + h + ":" + tint + ":" + color + ":" + sizeDp + ":"
                + title + "@" + Skin.version();
        Bitmap hit = drawnCache.get(key);
        if (hit != null) {
            return hit;
        }
        Bitmap out = base(a, w, h);
        Canvas cv = new Canvas(out);
        /* 1.477 (Main): every drawn row takes the banners' colour family. A drawn row with no
           colour of its own (the section rows) was coming out flat navy and stood out against its
           green neighbours. 155 keeps the wood pattern and the gradient visible. */
        int fill = tint != 0 ? tint : 0xFF112F2B;
        Paint tp = new Paint();
        tp.setColor(fill);
        tp.setAlpha(155);
        cv.drawRect(0, 0, w, h, tp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(TextPlank.face(a, menuStyle));
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(color != 0 ? color : letterColor());
        p.setShadowLayer(3f, 0f, 2f, 0xCC000000);
        p.setSubpixelText(true);
        boolean big = BIG_ROW.equals(title == null ? "" : title.trim());
        if (big) {
            p.setFakeBoldText(true);
        }
        /* 1.486: the big row also gets a wider box to fit in (3% padding instead of 6%), so the
           larger size survives the same fit rule: at most two lines, no overflow, ellipsis last. */
        float padX = big ? Math.max(Ui.dp(a, 10), w * 0.03f) : Math.max(Ui.dp(a, 18), w * 0.06f);
        float maxW = w - 2 * padX;
        float margin = Math.max(Ui.dp(a, 8), h * 0.10f);
        /* 1.460 (Main): the drawn planks read at the banners' own weight. Measured on the drawer
           banners (559x169, drawn in the 100dp row): their titles carry 28-52dp of ink (48, 52, 85,
           88 px of the 169), a 26dp plank title carried 31dp - that is why the drawn rows looked
           smaller. 30dp carries 36dp of ink, inside that band.
           1.460b (Main): the size is kept as large as the title allows - 30dp, then 28dp, then
           26dp, two lines; when even 26dp needs three lines that one row grows taller instead of
           cutting the title, and the ellipsis is the very last resort. */
        Plank pl = sizeDp > 0
                ? layPlank(a, p, title, maxW, new float[]{Ui.dp(a, sizeDp)})
                : (big
                ? layPlank(a, p, title, maxW, new float[]{Ui.dp(a, 34), Ui.dp(a, 32), Ui.dp(a, 30)})
                : layPlank(a, p, title, maxW));
        java.util.List<String> lines = pl.lines;
        if (lines != null && lines.size() > 0) {
            Paint.FontMetrics fm = p.getFontMetrics();
            float lh = (fm.descent - fm.ascent) * 0.96f;
            float y = (h - lh * lines.size()) / 2f - fm.ascent;
            for (int i = 0; i < lines.size(); i++) {
                cv.drawText(lines.get(i), w / 2f, y, p);
                y += lh;
            }
        }
        drawnCache.put(key, out);
        return out;
    }

    /** 1.460b: the laid-out title of one drawn plank: the size it settled on and its lines. */
    static final class Plank {
        float size;
        java.util.List<String> lines;
        boolean ellipsised;
    }

    /* 1.461b (Main): laid-out planks are cached by title and width - the drawer has hundreds of rows
       and laying every title out again on each scroll was wasted work. */
    private static android.util.LruCache<String, Plank> plankLayouts;

    private static android.util.LruCache<String, Plank> plankLayouts() {
        if (plankLayouts == null) {
            plankLayouts = new android.util.LruCache<String, Plank>(512);
        }
        return plankLayouts;
    }

    /** 1.461b (Main): 30dp two lines, then 28dp, then 26dp - never below 24dp - and only when none
     *  of those holds the title in two lines is it cut with an ellipsis. One height for every row. */
    static Plank layPlank(Activity a, Paint p, String title, float maxW) {
        String cacheKey = Math.round(maxW) + "|" + title;
        Plank cached = plankLayouts().get(cacheKey);
        if (cached != null) {
            p.setTextSize(cached.size);
            return cached;
        }
        Plank made = layPlankUncached(a, p, title, maxW);
        plankLayouts().put(cacheKey, made);
        return made;
    }

    /** 1.486: the same layout with the sizes tried in order, for the one row that reads bigger. */
    static Plank layPlank(Activity a, Paint p, String title, float maxW, float[] cand) {
        String cacheKey = Math.round(maxW) + "|" + Math.round(cand[0]) + "|" + title;
        Plank cached = plankLayouts().get(cacheKey);
        if (cached != null) {
            p.setTextSize(cached.size);
            return cached;
        }
        Plank made = layPlankUncached(a, p, title, maxW, cand);
        plankLayouts().put(cacheKey, made);
        return made;
    }

    private static Plank layPlankUncached(Activity a, Paint p, String title, float maxW) {
        return layPlankUncached(a, p, title, maxW,
                new float[]{Ui.dp(a, 30), Ui.dp(a, 28), Ui.dp(a, 26)});
    }

    private static Plank layPlankUncached(Activity a, Paint p, String title, float maxW, float[] cand) {
        /* 1.468 (Main): one size for every drawn row - no per-row size difference. 30dp two lines,
           then 28, then 26 (floor 24), and only then an ellipsis. 1.486: the big row brings its own
           three sizes. */
        Plank last = null;
        for (int c = 0; c < cand.length; c++) {
            float size = cand[c];
            p.setTextSize(size);
            java.util.List<String> ln = TextPlank.wrap(p, title, maxW);
            boolean over = false;
            for (int i = 0; i < ln.size(); i++) {
                if (p.measureText(ln.get(i)) > maxW) {
                    over = true;
                    break;
                }
            }
            Plank pl = new Plank();
            pl.size = size;
            pl.lines = ln;
            if (!over && ln.size() <= 2) {
                return pl;
            }
            last = pl;
        }
        p.setTextSize(last.size);
        java.util.List<String> ln = last.lines;
        boolean cut = ln.size() > 2;
        if (cut) {
            ln = new java.util.ArrayList<String>(ln.subList(0, 2));
        }
        for (int i = 0; i < ln.size(); i++) {
            String line = ln.get(i);
            boolean lastLine = i == ln.size() - 1;
            if (p.measureText(line) > maxW || (cut && lastLine)) {
                ln.set(i, ellipsize(p, line, maxW, cut && lastLine));
            }
        }
        last.lines = ln;
        last.ellipsised = cut;
        return last;
    }

    /** 1.460: cut a plank line that cannot fit, with a single ellipsis, at the fixed title size. */
    private static String ellipsize(Paint p, String s, float maxW, boolean force) {
        String ell = "\u2026";
        if (!force && p.measureText(s) <= maxW) {
            return s;
        }
        String t = s;
        while (t.length() > 0 && p.measureText(t + ell) > maxW) {
            t = t.substring(0, t.length() - 1).trim();
        }
        return t.length() == 0 ? ell : t + ell;
    }

    private static android.util.LruCache<String, Bitmap> drawnCache;

    /** 1.454 (review): the drawn planks are cached by BYTES, not by entry count. A row plank is
     *  ~780x260 px (~810KB), so 32 of them was ~25MB on top of the page images. The cap is an
     *  eighth of the heap, never more than 8MB. Evicted bitmaps are not recycled: a row that is
     *  still on screen holds one, and recycling it would throw when it is drawn. */
    /** The plank base for one row size, shared by every row that shows a banner over it. */
    static Bitmap baseRow(Activity a, int w, int h) {
        if (rowBaseCache == null) {
            rowBaseCache = new android.util.LruCache<String, Bitmap>(4) {
                @Override
                protected int sizeOf(String key, Bitmap b) {
                    return b == null ? 0 : b.getByteCount() / 1024;
                }
            };
        }
        String key = w + "x" + h + "@" + Skin.version();
        Bitmap hit = rowBaseCache.get(key);
        if (hit != null) {
            return hit;
        }
        Bitmap made = base(a, w, h);
        rowBaseCache.put(key, made);
        return made;
    }

    private static android.util.LruCache<String, Bitmap> rowBaseCache;

    static android.util.LruCache<String, Bitmap> plankCacheBytes() {
        int maxKb = (int) Math.min(8 * 1024, Runtime.getRuntime().maxMemory() / 1024 / 8);
        return new android.util.LruCache<String, Bitmap>(maxKb) {
            @Override
            protected int sizeOf(String key, Bitmap b) {
                return b == null ? 0 : b.getByteCount() / 1024;
            }
        };
    }

    /** 1.423: side-menu look, Fathy's reference (63666330): heavy Arabic face, light grey, soft shadow,
     *  one tall green ornamental plank per row, title wrapped to two lines. Three near variants to pick from. */
    /* 1.423 final: Fathy picked v2 (bigger text, stronger shadow) - message 64343718. */
    public static String menuStyle = "v2";

    static class TextPlank extends View {
        private final String title;
        private final boolean section;
        private Bitmap bmp;
        private static android.util.LruCache<String, Bitmap> cache;

        private final int baseH;

        TextPlank(Activity a, String t, boolean isSection) {
            this(a, t, isSection, 0);
        }

        TextPlank(Activity a, String t, boolean isSection, int minH) {
            super(a);
            title = t == null ? "" : t;
            section = isSection;
            baseH = minH;
        }

        /** The row's own height follows its text: one line keeps the designed height, two lines grow. */
        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            if (w <= 0) {
                w = getResources().getDisplayMetrics().widthPixels;
            }
            int need = baseH;
            if (title.length() > 0 && w > 0) {
                float d = getResources().getDisplayMetrics().density;
                Lay lay = layout((Activity) getContext(), menuStyle, section, title, w);
                if (lay.lines != null && lay.lines.size() > 0) {
                    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                    p.setTypeface(face((Activity) getContext(), menuStyle));
                    p.setTextSize(lay.size);
                    Paint.FontMetrics fm = p.getFontMetrics();
                    float lh = (fm.descent - fm.ascent) * 0.98f;
                    need = Math.max(baseH, Math.round(lh * lay.lines.size() + 2 * padY(d)));
                }
            }
            int hMode = MeasureSpec.getMode(hSpec);
            int h = need;
            if (hMode == MeasureSpec.EXACTLY) {
                h = MeasureSpec.getSize(hSpec);
            } else if (hMode == MeasureSpec.AT_MOST) {
                int cap = MeasureSpec.getSize(hSpec);
                if (cap > 0 && need > cap) {
                    h = cap;
                }
            }
            setMeasuredDimension(w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            if (bmp == null || bmp.getWidth() != w || bmp.getHeight() != h) {
                bmp = build((Activity) getContext(), title, section, w, h);
            }
            if (bmp != null) {
                c.drawBitmap(bmp, 0, 0, null);
            }
        }

        private static Typeface tfMenu;
        private static String tfMenuStyle;

        /* 1.423 perf (shadow team 5): one Typeface per style, created once - not per row draw. */
        private static Typeface face(Activity a, String style) {
            if (tfMenu != null && style.equals(tfMenuStyle)) {
                return tfMenu;
            }
            String path = "v3".equals(style) ? "menufonts/boutros.ttf" : "menufonts/jazeera_bold.otf";
            Typeface t;
            try {
                t = Typeface.createFromAsset(a.getAssets(), path);
            } catch (Throwable e) {
                t = Data.typeface();
            }
            tfMenu = t;
            tfMenuStyle = style;
            return t;
        }

        /* One plank background per row size, shared by every row: the pattern fill and the two
           gradients are identical for all rows of the same height. */
        private static Bitmap bgBmp;
        private static int bgW, bgH, bgSkin = -1;

        private static Bitmap bg(Activity a, int w, int h) {
            if (bgBmp != null && bgW == w && bgH == h && bgSkin == Skin.version()) {
                return bgBmp;
            }
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            Bitmap pat = Img.get(a, LIST_PATTERN);
            if (pat != null) {
                Paint bp = new Paint();
                bp.setShader(new android.graphics.BitmapShader(pat,
                        android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT));
                cv.drawRect(0, 0, w, h, bp);
            } else {
                Paint bgp = new Paint();
                bgp.setColor(Skin.c(0xFF1B3A2A));
                cv.drawRect(0, 0, w, h, bgp);
            }
            Paint sh = new Paint();
            sh.setShader(new android.graphics.LinearGradient(0, 0, 0, h,
                    new int[]{0x33000000, 0x00000000, 0x44000000}, null,
                    android.graphics.Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, w, h, sh);
            Paint edge = new Paint();
            edge.setColor(0x660A1A12);
            cv.drawRect(0, 0, w, Math.max(2, Ui.dp(a, 2)), edge);
            cv.drawRect(0, h - Math.max(2, Ui.dp(a, 2)), w, h, edge);
            bgBmp = out;
            bgW = w;
            bgH = h;
            bgSkin = Skin.version();
            return out;
        }

        /* Fitted text layout: the shrink loop runs once per title, not on every draw. */
        static class Lay {
            float size;
            java.util.List<String> lines;
        }

        private static final java.util.HashMap<String, Lay> layCache = new java.util.HashMap<String, Lay>();

        private static float padX(float d) {
            return 18f * d;
        }

        private static float padY(float d) {
            return 7f * d;
        }

        /* 1.425 (Fathy on 1.424): the row used to be one fixed height, so a two-line title was cut
           off at the top and bottom and ran into the row below. The title now lays out at a fixed
           size, wraps to at most two lines inside a real side margin, shrinks only as far as it
           must to fit the width, and ends in an ellipsis rather than losing words; the row itself
           measures to the text (see onMeasure), so nothing is ever clipped. */
        private static Lay layout(Activity a, String style, boolean section, String title, int w) {
            float d = a.getResources().getDisplayMetrics().density;
            String lk = style + "|" + section + "|" + title + "|" + w + "|" + d;
            Lay hit = layCache.get(lk);
            if (hit != null) {
                return hit;
            }
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setTypeface(face(a, style));
            /* 1.423: sizes measured off Fathy's reference (63666330). */
            float size0 = (section ? 68f : 50f) * d;
            if ("v2".equals(style)) {
                size0 = (section ? 72f : 54f) * d;
            }
            float maxW = w - 2 * padX(d);
            int maxLines = 2;
            final float floor = size0 * 0.5f;
            float size = size0;
            java.util.List<String> lines = null;
            for (int k = 0; k < 120; k++) {
                p.setTextSize(size);
                lines = wrap(p, title, maxW);
                boolean over = false;
                for (String ln : lines) {
                    if (p.measureText(ln) > maxW) {
                        over = true;
                        break;
                    }
                }
                if ((!over && lines.size() <= maxLines) || size <= floor) {
                    break;
                }
                size -= 1f * d;
            }
            if (lines != null && lines.size() > maxLines) {
                java.util.List<String> kept = new java.util.ArrayList<String>(lines.subList(0, maxLines));
                StringBuilder rest = new StringBuilder(kept.get(maxLines - 1));
                for (int i = maxLines; i < lines.size(); i++) {
                    rest.append(' ').append(lines.get(i));
                }
                p.setTextSize(size);
                kept.set(maxLines - 1, ellipsize(p, rest.toString(), maxW));
                lines = kept;
            }
            Lay out = new Lay();
            out.size = size;
            out.lines = lines;
            if (layCache.size() > 400) {
                layCache.clear();
            }
            layCache.put(lk, out);
            return out;
        }

        /** Last resort for a line that still does not fit: cut it at the width and end in an ellipsis. */
        private static String ellipsize(Paint p, String s, float maxW) {
            if (p.measureText(s) <= maxW) {
                return s;
            }
            int n = s.length();
            while (n > 1) {
                n--;
                String t = s.substring(0, n).trim() + "\u2026";
                if (p.measureText(t) <= maxW) {
                    return t;
                }
            }
            return "\u2026";
        }

        static Bitmap build(Activity a, String title, boolean section, int w, int h) {
            if (cache == null) {
                /* 12MB cap measured in bytes - the old cache counted entries only, so 64 rows of
                   777x295 bitmaps could hold ~60MB and still thrash while scrolling. */
                cache = new android.util.LruCache<String, Bitmap>(12 * 1024 * 1024) {
                    @Override
                    protected int sizeOf(String k, Bitmap b) {
                        return b.getByteCount();
                    }
                };
            }
            final String style = menuStyle;
            String key = style + "|" + section + "|" + title + "|" + w + "x" + h + "@" + Skin.version();
            Bitmap hit = cache.get(key);
            if (hit != null) {
                return hit;
            }
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            cv.drawBitmap(bg(a, w, h), 0, 0, null);
            if (title.length() > 0) {
                Lay lay = layout(a, style, section, title, w);
                if (lay.lines != null) {
                    float d = a.getResources().getDisplayMetrics().density;
                    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                    p.setTypeface(face(a, style));
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setColor(0xFFD5DCD8);
                    if ("v2".equals(style)) {
                        p.setColor(0xFFE6EBE7);
                    }
                    p.setShadowLayer(("v2".equals(style) ? 4f : 2f) * d, 0f, 1.5f * d, 0xCC000000);
                    p.setSubpixelText(true);
                    p.setTextSize(lay.size);
                    Paint.FontMetrics fm = p.getFontMetrics();
                    float lh = (fm.descent - fm.ascent) * 0.98f;
                    float total = lh * lay.lines.size();
                    float y = (h - total) / 2f - fm.ascent;
                    for (String ln : lay.lines) {
                        cv.drawText(ln, w / 2f, y, p);
                        y += lh;
                    }
                }
            }
            cache.put(key, out);
            return out;
        }

        private static java.util.List<String> wrap(Paint p, String text, float maxW) {
            java.util.List<String> out = new java.util.ArrayList<String>();
            String[] words = text.trim().split("\\s+");
            StringBuilder cur = new StringBuilder();
            for (String wd : words) {
                String next = cur.length() == 0 ? wd : cur + " " + wd;
                if (p.measureText(next) <= maxW || cur.length() == 0) {
                    cur.setLength(0);
                    cur.append(next);
                } else {
                    out.add(cur.toString());
                    cur.setLength(0);
                    cur.append(wd);
                }
            }
            if (cur.length() > 0) {
                out.add(cur.toString());
            }
            return out;
        }
    }

    /** 1.490: a row's own height - the published value from the pack first, then this phone's. */
    /** 1.490: the small gold number a row carries (its position, or the supervisor's own number). */
    static TextView numberBadge(Activity a, int n) {
        TextView b = new ImgText(a);
        b.setText(String.valueOf(n));
        b.setTextSize(14f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(Skin.c(0xFF101E30));
        b.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable bg2 = new android.graphics.drawable.GradientDrawable();
        bg2.setColor(Skin.c(0xF0E0B84A));
        bg2.setCornerRadius(Ui.dp(a, 4));
        bg2.setStroke(Ui.dp(a, 1), Skin.c(0xFF101E30));
        b.setBackground(bg2);
        return b;
    }

    static int savedRowDp(Activity a, String rid) {
        int v = Data.rowHeight(rid);
        if (v <= 0) {
            v = a.getSharedPreferences("awrad_ui", Activity.MODE_PRIVATE).getInt("drow_" + rid, 0);
        }
        return v >= 40 && v <= 260 ? v : 0;
    }

    public static View row(Activity a, JSONObject item, View.OnClickListener click) {
        return row(a, item, click, false);
    }

    public static View row(Activity a, JSONObject item, View.OnClickListener click, boolean clean) {
        return row(a, item, click, clean, 0.072f);
    }

    public static View row(Activity a, JSONObject item, View.OnClickListener click, boolean clean,
            float rowFrac) {
        return row(a, item, click, clean, rowFrac, null);
    }

    /** onResize != null: admin sees -/+ chips that change this row's height (saved per row id). */
    public static View row(final Activity a, JSONObject item, View.OnClickListener click, boolean clean,
            float rowFrac, final Runnable onResize) {
        return row(a, item, click, clean, rowFrac, onResize, false);
    }

    /** imgRows (the drawer): the row is the original banner image itself, aspect kept, no text on top. */
    public static View row(final Activity a, JSONObject item, View.OnClickListener click, boolean clean,
            float rowFrac, final Runnable onResize, final boolean imgRows) {
        // original list look: full-width planks, fixed height, dark wood gaps
        int sh = a.getResources().getDisplayMetrics().heightPixels;
        /* 1.453 (Fathy 2:46 PM): the drawer's planks get a 100dp floor so the title has room
           above and below instead of sitting on the row's edge. */
        int rowH = Math.max(Ui.dp(a, imgRows ? 100 : 40), (int) (sh * rowFrac));
        final String rid = item == null ? "" : item.optString("id", "");
        final android.content.SharedPreferences rp = a.getSharedPreferences("awrad_ui", Activity.MODE_PRIVATE);
        final int baseDp = Math.round(rowH / a.getResources().getDisplayMetrics().density);
        /* 1.490 (Fathy via Main): a row keeps its own height again. The value that came with the
           pack (rh|<rowId>) wins, then this phone's own drow_<rowId>, and a row with neither takes
           the default height. Rows nobody can resize (no id, no resize hook) are left alone. */
        final int ovDp = (rid.length() == 0 || (!imgRows && onResize == null)) ? 0 : savedRowDp(a, rid);
        if (ovDp > 0) {
            rowH = Ui.dp(a, ovDp);
        }
        final int curDp = ovDp > 0 ? ovDp : baseDp;
        int gap = Math.max(Ui.dp(a, 1), (int) (sh * 0.0028f)); // very small gaps (Fathy 43068890)
        FrameLayout row = new FrameLayout(a);
        /* 1.490: the row's own background picture (rb|<rowId>) sits behind the row, separate from
           the row picture (ri|<rowId>). */
        Bitmap rbk = rowBackPic(rid, a.getResources().getDisplayMetrics().widthPixels);
        if (rbk != null) {
            android.graphics.drawable.BitmapDrawable bd =
                    new android.graphics.drawable.BitmapDrawable(a.getResources(), rbk);
            bd.setGravity(Gravity.FILL);
            row.setBackgroundDrawable(bd);
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, rowH);
        lp.setMargins(0, gap, 0, gap);
        if (clean) {
            /* 1.423 (Fathy 63315931): the row stays an IMAGE - drawn once into a bitmap at the row's own
               pixel size, so a phone with the system font scaled to the maximum shows it unchanged -
               but every row now has the same plank size, the same Amiri face and the same text size,
               and a long title wraps inside the image instead of shrinking or being cut. */
            String pgc = item == null ? "" : item.optString("page", "");
            String idc = item == null ? "" : item.optString("id", "");
            String tc = pgc.length() > 0 ? Data.pageTitle(pgc) : Data.sectionTitle(idc);
            if (tc == null || tc.length() == 0) {
                tc = DRAWN_TEXT.containsKey(pgc) ? DRAWN_TEXT.get(pgc) : DRAWN_TEXT.get(idc);
            }
            boolean isSec = item != null && item.optJSONArray("children") != null
                    && item.optJSONArray("children").length() > 0;
            String imgc = item == null ? "" : item.optString("title", "");
            /* 1.489 (Fathy): a row the supervisor gave its own picture keeps that picture. */
            String ownRowPic = Data.rowImage(idc);
            if (ownRowPic != null) {
                imgc = ownRowPic;
            }
            Bitmap own = null;
            boolean isBanner = false;
            int rowW = 0;
            if (imgRows) {
                rowW = a.getResources().getDisplayMetrics().widthPixels * 72 / 100;
                /* 1.455 (Fathy: "عايزها زي الصور اللي باقات موجوده بالظبط"): a row that has its own
                   banner keeps that exact image - it is only fitted inside the row instead of being
                   stretched by FIT_XY, and the plank base fills the leftover so there is no seam. */
                boolean drawnInstead = DRAWN_INSTEAD.containsKey(pgc) || DRAWN_INSTEAD.containsKey(idc);
                if (ownRowPic != null) {
                    own = rowOwnPic(idc, rowW);
                    isBanner = own != null;
                    /* 1.490 (review): the row takes the picked picture's own proportions. This sat
                       inside the else-branch before, where ownRowPic is always null, so it never
                       ran. A very tall picture is capped so the row cannot run off the screen. */
                    if (ovDp > 0) {
                        rowH = Ui.dp(a, ovDp); // the supervisor's height wins over the picture's own
                        lp.height = rowH;
                    } else if (own != null && own.getWidth() > 0) {
                        rowH = Math.max(Ui.dp(a, 40), rowW * own.getHeight() / own.getWidth());
                        rowH = Math.min(rowH, sh * 45 / 100);
                        lp.height = rowH;
                    }
                } else if (imgc.length() > 0 && !drawnInstead) {
                    own = Img.getSized(a, imgc, rowW);
                    isBanner = own != null;
                }
                /* A topic with no banner keeps the code-drawn plank, now at the banners' weight. */
                if (own == null && tc != null && tc.length() > 0) {
                    /* 1.493: a saved row height (rh|rowId or drow_) can be shorter than the drawn
                       title needs, which cut the text. A drawn row gets a floor; banner rows are
                       untouched because they only scale inside the row. */
                    int needH = Math.max(Ui.dp(a, 72), rowH);
                    own = drawerRow(a, tc, rowW, needH, drawnTint(pgc, idc),
                            Data.rowLabelColor(idc), Data.rowLabelSize(idc));
                }
            }
            View tp;
            if (own != null) {
                /* Fathy: the drawer rows are the original banner images - the title is inside the
                   image, so nothing is drawn over it. FIT_CENTER keeps every banner's own aspect,
                   and the plank base behind it covers the rest of the row with no seam. */
                ImageView iv = new ImageView(a);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setImageBitmap(own);
                /* 1.490: the row picture's own scale (rs|<rowId>), separate from the row height */
                int rpc = Data.rowImageSize(idc);
                if (rpc > 0 && rpc != 100) {
                    float rk = rpc / 100f;
                    iv.setScaleX(rk);
                    iv.setScaleY(rk);
                }
                if (isBanner && rowW > 0) {
                    iv.setBackgroundDrawable(new android.graphics.drawable.BitmapDrawable(
                            a.getResources(), baseRow(a, rowW, rowH)));
                }
                tp = iv;
            } else {
                tp = new TextPlank(a, tc, isSec, rowH);
            }
            /* 1.423: every row is a drawn bitmap, so the title rides on the row as its
               contentDescription - TalkBack reads it and the row's own click opens it. */
            if (tc != null && tc.length() > 0) {
                row.setContentDescription(tc);
                tp.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            }
            FrameLayout.LayoutParams clp = own != null ? lp
                    : new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    (ovDp > 0 || imgRows) ? rowH : FrameLayout.LayoutParams.WRAP_CONTENT);
            clp.setMargins(0, gap, 0, gap);
            row.addView(tp, clp);
        } else {
            // themed plank: original lettering mask tinted over a code-drawn
            // muted dark base, so the boxes follow the active look (43089404)
            ImageView iv = new ImageView(a);
            iv.setScaleType(ImageView.ScaleType.FIT_XY);
            String title = item == null ? "" : item.optString("title", "");
            boolean hasBanner = title.length() > 0 && Img.get(a, title) != null;
            iv.setImageBitmap(plank(a, title));
            if (title.length() > 0) {
                row.setContentDescription(title);
                iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            }
            row.addView(iv, lp);
            if (!hasBanner) {
                // admin-added entries have no banner image: same plank, Amiri text
                String pg = item == null ? "" : item.optString("page", "");
                String id = item == null ? "" : item.optString("id", "");
                String t = pg.length() > 0 ? Data.pageTitle(pg) : Data.sectionTitle(id);
                TextView tv = new TextView(a);
                tv.setText(t);
                tv.setTextColor(letterColor());
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
                tv.setTypeface(Data.typeface(), Typeface.BOLD);
                tv.setGravity(Gravity.CENTER);
                tv.setSingleLine(false);
                tv.setMaxLines(2);
                tv.setTextDirection(View.TEXT_DIRECTION_RTL);
                int hp = Ui.dp(a, 16);
                tv.setPadding(hp, 0, hp, 0);
                row.addView(tv, lp);
            }
        }
        if (item != null) {
            String id = item.optString("id");
            if (Data.isHidden(id)) {
                row.setAlpha(0.4f);
            }
            if (Data.pageEdited(id)) {
                // small gold "edited" marker, top-start corner
                View dot = new View(a);
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                g.setColor(Ui.GOLD);
                dot.setBackground(g);
                FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                        Ui.dp(a, 10), Ui.dp(a, 10),
                        android.view.Gravity.TOP | android.view.Gravity.START);
                dlp.setMargins(Ui.dp(a, 6), gap + Ui.dp(a, 4), 0, 0);
                row.addView(dot, dlp);
            }
        }
        if (onResize != null && rid.length() > 0 && Data.adminSessionActive()) {
            android.widget.LinearLayout ctl = new android.widget.LinearLayout(a);
            ctl.setOrientation(android.widget.LinearLayout.VERTICAL);
            String[] lab = {"+", "\u2212"};
            final int[] dl = {12, -12};
            for (int q = 0; q < 2; q++) {
                android.widget.TextView cb = new ImgText(a);
                cb.setText(lab[q]);
                cb.setTextSize(18f);
                cb.setTextColor(Skin.c(0xFFF8E4A0));
                cb.setGravity(android.view.Gravity.CENTER);
                android.graphics.drawable.GradientDrawable cg = new android.graphics.drawable.GradientDrawable();
                cg.setColor(Skin.c(0xCC101E30));
                cg.setCornerRadius(Ui.dp(a, 8));
                cg.setStroke(Ui.dp(a, 1), Skin.c(0xFFC9A227));
                cb.setBackground(cg);
                final int dd = dl[q];
                final FrameLayout frow = row;
                cb.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        /* 1.490: read the height as it stands now, not the one this row was built
                           with, so five taps are five steps even without a rebuild. */
                        int cur = Data.rowHeight(rid);
                        if (cur <= 0) {
                            cur = rp.getInt("drow_" + rid, 0);
                        }
                        if (cur <= 0) {
                            cur = curDp;
                        }
                        int nv = Math.max(40, Math.min(260, cur + dd));
                        rp.edit().putInt("drow_" + rid, nv).apply();
                        Data.setRowHeight(rid, nv); // in the overlay, so it publishes as rh|rowId
                        /* the row takes its new height where it stands: the drawer stays open and
                           the scroll position stays put, with no rebuild of the list */
                        View tp = frow.getChildAt(0);
                        if (tp != null && tp.getLayoutParams() != null) {
                            ViewGroup.LayoutParams p = tp.getLayoutParams();
                            p.height = Ui.dp(a, nv);
                            tp.setLayoutParams(p);
                            frow.requestLayout();
                        }
                    }
                });
                android.widget.LinearLayout.LayoutParams cl = new android.widget.LinearLayout.LayoutParams(
                        Ui.dp(a, 34), Ui.dp(a, 26));
                cl.setMargins(0, Ui.dp(a, 2), 0, Ui.dp(a, 2));
                ctl.addView(cb, cl);
            }
            FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                    android.view.Gravity.LEFT | android.view.Gravity.CENTER_VERTICAL);
            fl.setMargins(Ui.dp(a, 4), 0, 0, 0);
            row.addView(ctl, fl);
        }
        if (onResize != null && rid.length() > 0 && Data.adminSessionActive()) {
            JSONArray sib = Data.leftChildren();
            int idx = 0;
            for (int i = 0; i < sib.length(); i++) {
                JSONObject so = sib.optJSONObject(i);
                if (so != null && rid.equals(so.optString("id"))) {
                    idx = i + 1;
                }
            }
            final int total = sib.length();
            /* 1.490: a number the supervisor wrote himself wins over the row's own position. */
            final int ownNo = Data.rowNumber(rid);
            TextView badge = numberBadge(a, ownNo > 0 ? ownNo : idx);
            badge.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    final android.widget.EditText et = new android.widget.EditText(a);
                    et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                    et.setGravity(Gravity.CENTER);
                    new ImgBuilder(a)
                            .setTitle("رقم الزر (1 إلى " + total + ")")
                            .setView(et)
                            .setPositiveButton("نقل", new android.content.DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(android.content.DialogInterface di, int w) {
                                    try {
                                        int n = Integer.parseInt(et.getText().toString().trim());
                                        JSONArray ls = Data.leftChildren();
                                        n = Math.max(1, Math.min(ls.length(), n));
                                        String tid = ls.optJSONObject(n - 1).optString("id");
                                        JSONArray full = Data.visibleChildren(null);
                                        int fp = n;
                                        for (int q = 0; q < full.length(); q++) {
                                            if (tid.equals(full.optJSONObject(q).optString("id"))) {
                                                fp = q + 1;
                                            }
                                        }
                                        if (Data.moveEntryTo(null, rid, fp)) {
                                            onResize.run();
                                        }
                                    } catch (Exception ignored) {
                                    }
                                }
                            })
                            .setNegativeButton("إلغاء", null)
                            .show();
                }
            });
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                    Ui.dp(a, 30), Ui.dp(a, 26), Gravity.RIGHT | Gravity.TOP);
            blp.setMargins(0, Ui.dp(a, 4), Ui.dp(a, 6), 0);
            row.addView(badge, blp);
        }
        /* 1.490: the supervisor's own number shows on the row for everyone, not only in an admin
           session - it is a label, it does not change the row's order. */
        if (rid.length() > 0 && !Data.adminSessionActive()) {
            int ownNo2 = Data.rowNumber(rid);
            if (ownNo2 > 0) {
                FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(
                        Ui.dp(a, 30), Ui.dp(a, 26), Gravity.RIGHT | Gravity.TOP);
                nlp.setMargins(0, Ui.dp(a, 4), Ui.dp(a, 6), 0);
                row.addView(numberBadge(a, ownNo2), nlp);
            }
        }
        if (click != null) {
            row.setOnClickListener(click);
        }
        return row;
    }

    public static BaseAdapter adapter(final Activity a, final JSONArray items, final Opener opener) {
        return adapter(a, items, opener, null);
    }

    public static BaseAdapter adapter(final Activity a, final JSONArray items, final Opener opener,
            final LongPress longPress) {
        return adapter(a, items, opener, longPress, false);
    }

    public static BaseAdapter adapter(final Activity a, final JSONArray items, final Opener opener,
            final LongPress longPress, final boolean clean) {
        return adapter(a, items, opener, longPress, clean, 0.072f);
    }

    public static BaseAdapter adapter(final Activity a, final JSONArray items, final Opener opener,
            final LongPress longPress, final boolean clean, final float rowFrac) {
        return adapter(a, items, opener, longPress, clean, rowFrac, false);
    }

    public static BaseAdapter adapter(final Activity a, final JSONArray items, final Opener opener,
            final LongPress longPress, final boolean clean, final float rowFrac, final boolean resizable) {
        return adapter(a, items, opener, longPress, clean, rowFrac, resizable, false);
    }

    public static BaseAdapter adapter(final Activity a, final JSONArray items, final Opener opener,
            final LongPress longPress, final boolean clean, final float rowFrac, final boolean resizable,
            final boolean imgRows) {
        final JSONArray[] cur = {items};
        return new BaseAdapter() {
            @Override
            public int getCount() {
                return cur[0] == null ? 0 : cur[0].length();
            }

            @Override
            public Object getItem(int position) {
                return position;
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convert, ViewGroup parent) {
                final JSONObject item = cur[0].optJSONObject(position);
                /* 1.448 (speed): a drawer row is reused while scrolling - only the bitmap and the
                   click target change, no new FrameLayout/ImageView per row. */
                if (imgRows && convert instanceof FrameLayout && "imgrow".equals(convert.getTag())
                        && ((FrameLayout) convert).getChildCount() == 1
                        && ((FrameLayout) convert).getChildAt(0) instanceof ImageView) {
                    final FrameLayout rv = (FrameLayout) convert;
                    final ImageView iv = (ImageView) rv.getChildAt(0);
                    String title = item == null ? "" : item.optString("title", "");
                    String pg = item == null ? "" : item.optString("page", "");
                    String id = item == null ? "" : item.optString("id", "");
                    String t = pg.length() > 0 ? Data.pageTitle(pg) : Data.sectionTitle(id);
                    if (t == null || t.length() == 0) {
                        t = DRAWN_TEXT.containsKey(pg) ? DRAWN_TEXT.get(pg) : DRAWN_TEXT.get(id);
                    }
                    /* 1.461b (Main): a recycled row recomputes its size from the screen, never from
                       the view it inherited. rv.getHeight()/getWidth() carried the previous row's
                       size, so a row could come back at another row's height or scale, cut or
                       squashed. Title size, ellipsis, scale type and height are all set here. */
                    int wpx = a.getResources().getDisplayMetrics().widthPixels * 72 / 100;
                    int hpx = Math.max(Ui.dp(a, 100),
                            (int) (a.getResources().getDisplayMetrics().heightPixels * rowFrac));
                    boolean drawnInstead = DRAWN_INSTEAD.containsKey(pg) || DRAWN_INSTEAD.containsKey(id);
                    Bitmap own = (title.length() > 0 && !drawnInstead) ? Img.getSized(a, title, wpx) : null;
                    boolean isBanner = own != null;
                    if (own == null && t != null && t.length() > 0) {
                        own = drawerRow(a, t, wpx, hpx, drawnTint(pg, id));
                    }
                    if (own != null) {
                        /* 1.464 (review): the fresh row puts the image in with a gap above and
                           below it (row(), clp.setMargins(0, gap, 0, gap)); this path set no
                           margins, so a recycled row was 2*gap shorter and its planks touched the
                           ones around it. Same gap, same margins, same height here. */
                        int gapR = Math.max(Ui.dp(a, 1),
                                (int) (a.getResources().getDisplayMetrics().heightPixels * 0.0028f));
                        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT, hpx);
                        ilp.setMargins(0, gapR, 0, gapR);
                        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                        iv.setLayoutParams(ilp);
                        iv.setBackgroundDrawable(isBanner
                                ? new android.graphics.drawable.BitmapDrawable(
                                a.getResources(), baseRow(a, wpx, hpx)) : null);
                        iv.setImageBitmap(own);
                        if (t != null && t.length() > 0) {
                            rv.setContentDescription(t);
                        }
                        rv.setAlpha(item != null && Data.isHidden(item.optString("id")) ? 0.4f : 1f);
                        final JSONObject it = item;
                        rv.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                if (it != null && opener != null) {
                                    opener.open(it);
                                }
                            }
                        });
                        if (longPress != null) {
                            rv.setOnLongClickListener(new View.OnLongClickListener() {
                                @Override
                                public boolean onLongClick(View view) {
                                    if (it != null) {
                                        longPress.longPress(it);
                                    }
                                    return true;
                                }
                            });
                        }
                        return rv;
                    }
                }
                View v = row(a, item, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (item != null && opener != null) {
                            opener.open(item);
                        }
                    }
                }, clean, rowFrac, resizable ? new Runnable() {
                    @Override
                    public void run() {
                        cur[0] = Data.leftChildren();
                        notifyDataSetChanged();
                    }
                } : null, imgRows);
                if (longPress != null) {
                    v.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override
                        public boolean onLongClick(View view) {
                            if (item != null) {
                                longPress.longPress(item);
                            }
                            return true;
                        }
                    });
                }
                if (imgRows) {
                    v.setTag("imgrow");
                }
                return v;
            }
        };
    }
}
