package com.fathyoman.awrad;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.io.ByteArrayOutputStream;

/**
 * Supervisor: writes one page's text as a PDF the user can save or send.
 * Plain A4, the app's own typeface, no images and no colours, so the text stays searchable.
 */
final class PdfExport {

    private PdfExport() {
    }

    /** The page's text as PDF bytes (A4 at 72 dpi, one column, paginated by line). */
    static byte[] render(String pageId, String title) {
        final int w = 595;
        final int h = 842;
        final int margin = 42;
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(16f);
        paint.setColor(0xFF111111);
        try {
            paint.setTypeface(Data.typeface());
        } catch (Throwable ignored) {
        }
        StringBuilder all = new StringBuilder();
        if (title != null && title.length() > 0) {
            all.append(title).append("\n\n");
        }
        int n = Data.blockCount(pageId);
        for (int i = 0; i < n; i++) {
            String t = Data.text(pageId, i);
            if (t.length() > 0) {
                all.append(t).append("\n\n");
            }
        }
        String body = all.toString();
        PdfDocument doc = new PdfDocument();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            int number = 1;
            int start = 0;
            int usable = h - margin * 2;
            do {
                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(w, h, number).create();
                PdfDocument.Page page = doc.startPage(info);
                Canvas cv = page.getCanvas();
                cv.drawColor(0xFFFFFFFF);
                String rest = body.substring(start);
                StaticLayout sl = new StaticLayout(rest, paint, w - margin * 2,
                        Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false);
                int lines = 0;
                int used = 0;
                while (lines < sl.getLineCount()) {
                    int bottom = sl.getLineBottom(lines);
                    if (bottom - used > usable) {
                        break;
                    }
                    lines++;
                }
                if (lines == 0) {
                    lines = 1;
                }
                int end = sl.getLineEnd(lines - 1);
                if (end <= 0) {
                    end = rest.length();
                }
                String chunk = rest.substring(0, Math.min(end, rest.length()));
                StaticLayout one = new StaticLayout(chunk, paint, w - margin * 2,
                        Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false);
                cv.save();
                cv.translate(margin, margin);
                one.draw(cv);
                cv.restore();
                doc.finishPage(page);
                start += chunk.length();
                number++;
            } while (start < body.length() && number < 400);
            doc.writeTo(out);
        } catch (Throwable ignored) {
        } finally {
            doc.close();
        }
        return out.toByteArray();
    }
}
