package com.fathyoman.awrad;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * قناة محتوى الصفحات (بدون تحديث APK): تُنزّل zip صغيرًا يحتوي مجلد tools، تتحقق منه،
 * وتضعه في files/content، فيُخدَم كل مسار file:///android_asset/&lt;path&gt; من هناك أولًا
 * (WebContent + Data.contentFile) بدل الأصول داخل الـAPK.
 *
 * قواعد لا تُكسَر:
 *  - أي فشل في أي خطوة = لا شيء يتغيّر، والصفحة تُحمّل من الأصول، بلا أي رسالة للمستخدم.
 *  - لا نستبدل النسخة العاملة إلا بعد أن تكتمل الجديدة وتُتحقق بالكامل.
 *  - النسخة العاملة السابقة تبقى في content.prev للرجوع.
 *  - ملف ok داخل المحتوى يحمل بصمة tools/index.html؛ اختلافها = المحتوى غير صالح ⇒ أصول.
 *  - الأصول داخل الـAPK لا تُمسّ أبدًا، وهي المرجع عند أي شك.
 *
 * لا يعتمد على أندرويد (java.io فقط) حتى يُختبر على الحاسب بنفس المنطق الذي يعمل على الجهاز.
 */
final class ContentChannel {

    /** المسار الذي يطلبه WebView؛ يُخدَم من المحتوى المنزّل إن كان صالحًا. */
    static final String INDEX_PATH = "tools/index.html";
    static final String ASSET_INDEX = "file:///android_asset/tools/index.html";

    private ContentChannel() {
    }

    static File base(File filesDir) {
        return new File(filesDir, "content");
    }

    static File prev(File base) {
        return new File(base.getParentFile(), "content.prev");
    }

    static File incoming(File base) {
        return new File(base.getParentFile(), "content.new");
    }

    static File indexFile(File base) {
        return new File(base, INDEX_PATH);
    }

    private static File okFile(File base) {
        return new File(base, "ok");
    }

    private static File versionFile(File base) {
        return new File(base, "version");
    }

    /** بصمة SHA-256 للملف، أو "" عند تعذّر القراءة. */
    static String sha256(File f) {
        try {
            if (f == null || !f.isFile()) {
                return "";
            }
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            InputStream in = new FileInputStream(f);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
            in.close();
            StringBuilder sb = new StringBuilder();
            for (byte x : md.digest()) {
                sb.append(String.format("%02x", x));
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static String readFirstLine(File f) {
        try {
            InputStream in = new FileInputStream(f);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            int c;
            while ((c = in.read()) > 0 && c != '\n' && out.size() < 4096) {
                out.write(c);
            }
            in.close();
            return new String(out.toByteArray(), "UTF-8").trim();
        } catch (Throwable t) {
            return "";
        }
    }

    /**
     * صحيح فقط لو فيه محتوى مكتمل ومطابق لبصمته.
     * مجلد قديم بلا ملف ok (نُزّل بنظام ما قبل 1.408) يبقى مقبولًا كما كان.
     */
    static boolean usable(File base) {
        try {
            if (base == null || !base.isDirectory()) {
                return false;
            }
            File idx = indexFile(base);
            if (!idx.isFile() || idx.length() <= 0) {
                return false;
            }
            File ok = okFile(base);
            if (!ok.isFile()) {
                return true; // محتوى قديم مسموح به كما هو (سلوك ما قبل هذه القناة)
            }
            String want = readFirstLine(ok);
            if (want.length() == 0) {
                return false;
            }
            return want.equalsIgnoreCase(sha256(idx));
        } catch (Throwable t) {
            return false;
        }
    }

    /** المسار الذي يُحمّله WebView فعليًا: المحتوى المنزّل إن كان صالحًا، وإلا الأصول. */
    static String indexUrl(File base) {
        try {
            if (usable(base)) {
                return indexFile(base).toURI().toString();
            }
        } catch (Throwable t) {
            // ignore
        }
        return ASSET_INDEX;
    }

    /** رقم نسخة المحتوى المثبّتة، أو 0. */
    static int version(File base) {
        if (!usable(base)) {
            return 0;
        }
        try {
            return Integer.parseInt(readFirstLine(versionFile(base)));
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * عند بدء التشغيل:
     *  1) محتوى من هذه القناة بصمته لا تطابق (تلف أو نسخة ناقصة) ⇒ يُمسح، فترجع الأصول.
     *  2) تغيّر نسخة الـAPK منذ تثبيت المحتوى ⇒ يُمسح أيضًا، حتى لا يحجب محتوى قديم
     *     إصلاحًا جاء داخل الـAPK الجديد.
     */
    static void sanitize(File filesDir, int appVersionCode, int contentBase) {
        try {
            File base = base(filesDir);
            if (base.isDirectory()) {
                boolean tampered = okFile(base).isFile() && !usable(base);
                boolean otherBuild = contentBase > 0 && appVersionCode > 0 && contentBase != appVersionCode;
                if (tampered || otherBuild) {
                    deleteTree(base);
                    deleteTree(prev(base));
                }
            }
            deleteTree(incoming(base));
        } catch (Throwable t) {
            // ignore
        }
    }

    /**
     * يثبّت zip محتوى بعد التحقق. يرجع null عند النجاح، أو سببًا نصيًا عند الرفض.
     * عند أي رفض تبقى النسخة العاملة السابقة كما هي (أو تبقى الأصول إن لم توجد).
     */
    static String install(File base, File zip, String expectZipSha, int version) {
        File tmp = incoming(base);
        try {
            if (zip == null || !zip.isFile() || zip.length() == 0) {
                return "zip missing";
            }
            String got = sha256(zip);
            if (expectZipSha == null || expectZipSha.length() == 0 || !expectZipSha.equalsIgnoreCase(got)) {
                return "zip sha mismatch";
            }
            deleteTree(tmp);
            if (!tmp.mkdirs() && !tmp.isDirectory()) {
                return "cannot create incoming dir";
            }
            if (!unzip(zip, tmp)) {
                deleteTree(tmp);
                return "unzip failed";
            }
            File idx = new File(tmp, INDEX_PATH);
            if (!idx.isFile() || idx.length() <= 0) {
                deleteTree(tmp);
                return "index.html missing";
            }
            String idxSha = sha256(idx);
            if (idxSha.length() == 0) {
                deleteTree(tmp);
                return "index.html unreadable";
            }
            // علامة الصلاحية داخل النسخة الجديدة قبل التبديل
            if (!writeText(new File(tmp, "ok"), idxSha) || !writeText(new File(tmp, "version"), String.valueOf(version))) {
                deleteTree(tmp);
                return "cannot write marker";
            }
            // تبديل: prev ← current، current ← new
            deleteTree(prev(base));
            if (base.isDirectory() && !base.renameTo(prev(base))) {
                deleteTree(tmp);
                return "cannot rotate current";
            }
            if (!tmp.renameTo(base)) {
                if (prev(base).isDirectory()) {
                    prev(base).renameTo(base); // رجوع للنسخة العاملة
                }
                deleteTree(tmp);
                return "cannot promote incoming";
            }
            return null;
        } catch (Throwable t) {
            deleteTree(tmp);
            return "install error: " + t.getClass().getSimpleName();
        }
    }

    /**
     * Fix #7: files/content has one writer. A pack that arrives through the admin or update path is
     * a whole snapshot, so it goes through the same rotate the channel uses: prev <- current,
     * content.new -> current, and the markers the channel reads are written into the new copy
     * before the swap, so usable()/version() and the content admin screen describe what is really
     * on the phone instead of reporting "no content". The caller has already verified every file in
     * content.new against its manifest. Returns null on success, else the reason.
     */
    static String installSnapshot(File filesDir, int version) {
        File base = base(filesDir);
        File tmp = incoming(base);
        File old = prev(base);
        try {
            if (!tmp.isDirectory()) {
                return "no incoming content";
            }
            File idx = indexFile(tmp);
            if (idx.isFile() && idx.length() > 0) {
                String idxSha = sha256(idx);
                if (idxSha.length() == 0 || !writeText(new File(tmp, "ok"), idxSha)) {
                    deleteTree(tmp);
                    return "cannot write marker";
                }
            }
            // Never write a 0 version: version() reads 0 as "no content" and the channel would
            // then think nothing is installed. Absent marker keeps the meaning it has today.
            if (version > 0 && !writeText(new File(tmp, "version"), String.valueOf(version))) {
                deleteTree(tmp);
                return "cannot write marker";
            }
            deleteTree(old);
            if (base.isDirectory() && !base.renameTo(old)) {
                deleteTree(tmp);
                return "cannot rotate current";
            }
            if (!tmp.renameTo(base)) {
                if (old.isDirectory()) {
                    old.renameTo(base);
                }
                deleteTree(tmp);
                return "cannot promote incoming";
            }
            deleteTree(old);
            return null;
        } catch (Throwable t) {
            return "install error: " + t.getClass().getSimpleName();
        }
    }

    /** يمسح المحتوى المنزّل بالكامل، فترجع الصفحة لأصول الـAPK. */
    static void wipe(File filesDir) {
        try {
            File base = base(filesDir);
            deleteTree(base);
            deleteTree(prev(base));
            deleteTree(incoming(base));
            File z = new File(filesDir, "content.zip");
            //noinspection ResultOfMethodCallIgnored
            z.delete();
        } catch (Throwable t) {
            // ignore
        }
    }

    // ---------------------------------------------------------------- helpers

    private static boolean writeText(File f, String s) {
        try {
            FileOutputStream out = new FileOutputStream(f);
            out.write((s + "\n").getBytes("UTF-8"));
            out.close();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean unzip(File zip, File into) {
        try {
            ZipInputStream in = new ZipInputStream(new FileInputStream(zip));
            ZipEntry e;
            byte[] buf = new byte[65536];
            while ((e = in.getNextEntry()) != null) {
                String name = e.getName();
                if (name == null || name.length() == 0) {
                    continue;
                }
                if (name.indexOf("..") >= 0 || name.startsWith("/") || name.indexOf(':') >= 0) {
                    in.close();
                    return false;
                }
                File out = new File(into, name);
                if (e.isDirectory()) {
                    //noinspection ResultOfMethodCallIgnored
                    out.mkdirs();
                    continue;
                }
                File parent = out.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                    in.close();
                    return false;
                }
                OutputStream os = new FileOutputStream(out);
                int n;
                while ((n = in.read(buf)) > 0) {
                    os.write(buf, 0, n);
                }
                os.close();
                in.closeEntry();
            }
            in.close();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static void deleteTree(File f) {
        try {
            if (f == null || !f.exists()) {
                return;
            }
            File[] kids = f.listFiles();
            if (kids != null) {
                for (File k : kids) {
                    deleteTree(k);
                }
            }
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        } catch (Throwable t) {
            // ignore
        }
    }
}
