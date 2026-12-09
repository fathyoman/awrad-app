package com.fathyoman.awrad;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Supervisor: how one page looks on three common screen widths, drawn from the same text
 * the reader gets. Read-only; nothing here touches the stored page.
 */
final class ScreenPreview {

    /** Widths in dp: a small phone, a normal phone, a small tablet. */
    private static final int[] WIDTHS_DP = {360, 411, 600};

    private ScreenPreview() {
    }

    static View build(Activity a, String pageId) {
        StringBuilder sb = new StringBuilder();
        int n = Data.blockCount(pageId);
        for (int i = 0; i < n; i++) {
            String t = Data.text(pageId, i);
            if (t.length() > 0) {
                sb.append(t).append("\n\n");
            }
        }
        return buildText(a, sb.toString(), null);
    }

    /**
     * 2.03 (Fathy 84708361 via main): the same three widths for text that is not saved yet -
     * the editor's own preview. Read-only, exactly like the page preview above it.
     */
    static View buildText(Activity a, String body, String lead) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(a, 8);
        box.setPadding(pad, pad, pad, pad);
        if (lead != null && lead.length() > 0) {
            TextView l = Ui.text(a, lead, 14f, Theme.text());
            l.setGravity(Gravity.START);
            box.addView(l);
        }
        if (body == null) {
            body = "";
        }
        if (body.length() > 1500) {
            body = body.substring(0, 1500) + "\n\n… (أول جزء من النص)";
        }
        if (body.trim().length() == 0) {
            TextView none = Ui.text(a, "مفيش نص في الجزء ده", 15f, Theme.textDim());
            box.addView(none);
            return box;
        }
        float density = a.getResources().getDisplayMetrics().density;
        for (int wDp : WIDTHS_DP) {
            int width = (int) (wDp * density);
            TextView head = Ui.text(a, wDp + " نقطة عرض", 13f, Theme.textDim());
            head.setGravity(Gravity.START);
            box.addView(head);
            ImageView iv = new ImageView(a);
            iv.setAdjustViewBounds(true);
            iv.setImageBitmap(render(body, width, density));
            box.addView(iv);
        }
        return box;
    }

    /** The page text laid out at one width, on the reader's own paper colour. */
    private static Bitmap render(String body, int width, float density) {
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(17f * density);
        paint.setColor(0xFF1A1A1A);
        try {
            paint.setTypeface(Data.typeface());
        } catch (Throwable ignored) {
        }
        int inner = Math.max(1, width - (int) (24 * density));
        StaticLayout sl = new StaticLayout(body, paint, inner,
                Layout.Alignment.ALIGN_NORMAL, 1.15f, 0f, false);
        int h = Math.max(1, sl.getHeight() + (int) (32 * density));
        Bitmap bm = Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        cv.drawColor(0xFFFDF8EC);
        cv.save();
        cv.translate((int) (12 * density), (int) (16 * density));
        sl.draw(cv);
        cv.restore();
        return bm;
    }
}
