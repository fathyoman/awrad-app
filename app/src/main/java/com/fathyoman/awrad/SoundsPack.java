package com.fathyoman.awrad;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * مجلد الأصوات اللي المستخدم بيضيفه (2.04، قرار فتحي): تصدير zip واحد واستيراده من غير واي فاي.
 *
 * الأصوات المضافة بتتخزن في files/overlay/audio (Data.importFile سطر 1660-1681 بيكتب هناك
 * وبيحفظ المسار في صفحته كـaudioFile)، فالتصدير بياخد نفس المجلد بأسماء الملفات الأصلية،
 * والاستيراد بيرجّع كل ملف لمكانه بنفس الاسم. أسماء فيها / أو .. بتتخطّى.
 */
final class SoundsPack {
    static final int REQ_EXPORT = 9101;
    static final int REQ_IMPORT = 9102;

    private SoundsPack() {
    }

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "overlay/audio");
        if (!d.isDirectory()) {
            //noinspection ResultOfMethodCallIgnored
            d.mkdirs();
        }
        return d;
    }

    static int count(Context c) {
        File[] f = dir(c).listFiles();
        int n = 0;
        if (f != null) {
            for (File one : f) {
                if (one.isFile()) {
                    n++;
                }
            }
        }
        return n;
    }

    static void askExport(Activity a) {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/zip");
        i.putExtra(Intent.EXTRA_TITLE, "awrad-sounds.zip");
        a.startActivityForResult(i, REQ_EXPORT);
    }

    static void askImport(Activity a) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/zip");
        a.startActivityForResult(i, REQ_IMPORT);
    }

    /** بيكتب كل ملفات المجلد في zip بأسمائها. بيرجّع العدد أو -1. */
    static int writeZip(Context c, Uri out) {
        int n = 0;
        try {
            OutputStream os = c.getContentResolver().openOutputStream(out);
            if (os == null) {
                return -1;
            }
            ZipOutputStream z = new ZipOutputStream(os);
            File[] files = dir(c).listFiles();
            if (files != null) {
                for (File f : files) {
                    if (!f.isFile()) {
                        continue;
                    }
                    z.putNextEntry(new ZipEntry(f.getName()));
                    FileInputStream in = new FileInputStream(f);
                    byte[] buf = new byte[8192];
                    int r;
                    while ((r = in.read(buf)) > 0) {
                        z.write(buf, 0, r);
                    }
                    in.close();
                    z.closeEntry();
                    n++;
                }
            }
            z.close();
        } catch (Exception e) {
            Data.log("sounds zip out: " + e);
            return -1;
        }
        return n;
    }

    /** بيرجّع كل ملف لمكانه بنفس الاسم. بيرجّع العدد أو -1. */
    static int readZip(Context c, Uri in) {
        int n = 0;
        try {
            InputStream is = c.getContentResolver().openInputStream(in);
            if (is == null) {
                return -1;
            }
            ZipInputStream z = new ZipInputStream(is);
            ZipEntry e;
            byte[] buf = new byte[8192];
            while ((e = z.getNextEntry()) != null) {
                String name = e.getName();
                if (name == null || name.endsWith("/")) {
                    continue;
                }
                int slash = name.lastIndexOf('/');
                if (slash >= 0) {
                    name = name.substring(slash + 1);
                }
                if (name.length() == 0 || name.contains("..")) {
                    continue;
                }
                File dst = new File(dir(c), name);
                FileOutputStream o = new FileOutputStream(dst);
                int r;
                while ((r = z.read(buf)) > 0) {
                    o.write(buf, 0, r);
                }
                o.close();
                z.closeEntry();
                n++;
            }
            z.close();
        } catch (Exception e) {
            Data.log("sounds zip in: " + e);
            return -1;
        }
        return n;
    }
}
