package com.fathyoman.awrad;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Supervisor: turns one page into a ready-to-post image (title + text on the reader's paper
 * colour) and hands it to the system share sheet. Read-only for the stored page.
 */
final class PageImage {

    private static final int WIDTH = 1080;
    private static final int MAX_HEIGHT = 6000;

    private PageImage() {
    }

    static String pageText(String pageId) {
        StringBuilder sb = new StringBuilder();
        int n = Data.blockCount(pageId);
        for (int i = 0; i < n; i++) {
            String t = Data.text(pageId, i);
            if (t.length() > 0) {
                sb.append(t).append("\n\n");
            }
        }
        return sb.toString().trim();
    }

    /** Draws the page at a fixed width, shrinking the type until the image fits. */
    static Bitmap render(Activity a, String pageId) {
        float density = a.getResources().getDisplayMetrics().density;
        String title = Data.pageLabel(pageId);
        String body = pageText(pageId);
        TextPaint head = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        head.setColor(0xFF2E5A3C);
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xFF1A1A1A);
        try {
            head.setTypeface(Data.typeface());
            paint.setTypeface(Data.typeface());
        } catch (Throwable ignored) {
        }
        int padX = (int) (56 * density);
        int inner = WIDTH - padX * 2;
        head.setTextSize(46f * density);
        float size = 40f * density;
        StaticLayout titleLayout = new StaticLayout(title, head, inner,
                Layout.Alignment.ALIGN_CENTER, 1.1f, 0f, false);
        StaticLayout bodyLayout;
        while (true) {
            paint.setTextSize(size);
            bodyLayout = new StaticLayout(body, paint, inner,
                    Layout.Alignment.ALIGN_NORMAL, 1.35f, 0f, false);
            int total = (int) (40 * density) + titleLayout.getHeight() + (int) (32 * density)
                    + bodyLayout.getHeight() + (int) (56 * density);
            if (total <= MAX_HEIGHT || size <= 20f * density) {
                break;
            }
            size -= 2f * density;
        }
        int height = (int) (40 * density) + titleLayout.getHeight() + (int) (32 * density)
                + bodyLayout.getHeight() + (int) (56 * density);
        Bitmap bm = Bitmap.createBitmap(WIDTH, Math.max(height, 200), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        cv.drawColor(0xFFFDF8EC);
        cv.save();
        cv.translate(padX, (int) (40 * density));
        titleLayout.draw(cv);
        cv.translate(0, titleLayout.getHeight() + (int) (32 * density));
        bodyLayout.draw(cv);
        cv.restore();
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(0xFFCFC3A5);
        line.setStrokeWidth(2f * density);
        cv.drawLine(padX, bm.getHeight() - (int) (40 * density),
                WIDTH - padX, bm.getHeight() - (int) (40 * density), line);
        return bm;
    }

    /** Writes the image to the cache folder the app's own provider serves, and shares it. */
    static void share(Activity a, String pageId) {
        String body = pageText(pageId);
        if (body.length() == 0) {
            android.widget.Toast.makeText(a, "الصفحة دي مالهاش نص", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        File out = null;
        try {
            Bitmap bm = render(a, pageId);
            out = new File(a.getCacheDir(), "page-share-" + System.currentTimeMillis() + ".png");
            FileOutputStream fos = new FileOutputStream(out);
            bm.compress(Bitmap.CompressFormat.PNG, 100, fos);
            fos.close();
        } catch (Throwable e) {
            android.widget.Toast.makeText(a, "مقدرتش أجهز الصورة", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        Uri uri = Uri.parse("content://" + ApkProvider.AUTHORITY + "/" + out.getName());
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("image/png");
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.putExtra(Intent.EXTRA_SUBJECT, Data.pageLabel(pageId));
        send.putExtra(Intent.EXTRA_TEXT, Data.pageLabel(pageId));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            a.startActivity(Intent.createChooser(send, "مشاركة الصفحة كصورة"));
        } catch (Throwable e) {
            android.widget.Toast.makeText(a, "مفيش تطبيق يقدر يشارك الصورة", android.widget.Toast.LENGTH_SHORT).show();
        }
    }
}
