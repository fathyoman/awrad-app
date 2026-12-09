package com.fathyoman.awrad;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * فحص قناة المحتوى العامة (بدون توكن) وتنزيل تحديث الصفحات.
 *
 * content.json في إصدار content-latest من مستودع القناة:
 *   { "version": 3, "url": "https://.../tools.zip", "sha256": "...", "size": 1234567, "minVersionCode": 1408 }
 *
 * كل شيء هنا صامت: أي فشل (شبكة، حجم، بصمة، zip ناقص) لا يغيّر شيئًا ولا يُظهر رسالة.
 * التثبيت يسري من التشغيل التالي للصفحة، ولا يُعاد تحميل الصفحة أثناء الاستخدام.
 */
final class ContentUpdater {

    private static final String MANIFEST =
            "https://github.com/fathyoman/awrad-updates/releases/download/content-latest/content.json";
    private static final long MAX_ZIP = 40L * 1024 * 1024;
    /** حزمة بهذا الحجم أو أصغر تنزل حتى على بيانات الموبايل؛ الأكبر تستنى Wi-Fi أو زر المشرف. */
    private static final long MAX_METERED = 5L * 1024 * 1024;
    private static final long MAX_MANIFEST = 64L * 1024;

    /** تنزيل واحد بس في المرة: الفحص الصامت عند فتح التطبيق (AwradApp:50) وزرار التحديث
     *  ممكن يبدأوا في نفس اللحظة، وبدون القفل ده الـ3.2 ميجا بتنزل مرتين. */
    private static final Object LOCK = new Object();

    /** تقدّم التنزيل، عشان الزرار يعرض نسبة بدل ما التنزيل يبقى صامت. */
    interface Progress {
        void onBytes(long done, long total);

        /** بداية التنزيل الفعلي (بعد المانيفست وقرار النسخة). */
        default void onBegin(long total) {
        }

        /** نهاية التنزيل، نجح أو فشل: مكان إقفال المؤشر. */
        default void onEnd() {
        }
    }

    /** تأكيد المستخدم قبل تنزيل أكبر من MAX_METERED على شبكة مقنطرة (مسار الزرار). */
    interface Ask {
        boolean allow(long size);
    }

    private ContentUpdater() {
    }

    /** يبدأ الفحص في الخلفية مرة واحدة لكل تشغيل. لا يرمي أي استثناء. */
    static void checkAsync(final Context c) {
        if (c == null) {
            return;
        }
        try {
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        check(c.getApplicationContext());
                    } catch (Throwable ignored) {
                    } finally {
                        sThread = null;
                    }
                }
            }, "aw-content");
            t.setDaemon(true);
            sThread = t;
            t.start();
        } catch (Throwable ignored) {
            sThread = null;
        }
    }

    // ------------------------------------------- حالة الفحص: انتظار التحميل + سطر التشخيص

    /** خيط الفحص الجاري، لتنتظر الصفحة انتهاءه بدل فتح حزمة قديمة. */
    private static volatile Thread sThread;
    /** آخر نسخة محتوى ثُبّتت في هذه العملية، أو 0. */
    private static volatile int sInstalledNow;

    /** ينتظر فحص المحتوى الجاري حتى ms، ويرجع فورًا لو مفيش فحص. */
    static void waitForCheck(long ms) {
        Thread t = sThread;
        if (t == null) {
            return;
        }
        try {
            t.join(Math.max(1, ms));
        } catch (Throwable ignored) {
        }
    }

    static int installedThisProcess() {
        return sInstalledNow;
    }

    /** يسجّل نتيجة كل فحص (الوقت والسبب) في الإعدادات: صامت للمستخدم، ظاهر لنا. */
    private static void mark(Context c, String code) {
        try {
            c.getSharedPreferences("awrad", 0).edit()
                    .putLong("contentCheckAt", System.currentTimeMillis())
                    .putString("contentCheckResult", code).apply();
        } catch (Throwable ignored) {
        }
    }

    /** سطر شاشة المشرف: آخر فحص ونتيجته. */
    static String lastCheckLabel(Context c) {
        long at = 0;
        String code = "";
        try {
            android.content.SharedPreferences p = c.getSharedPreferences("awrad", 0);
            at = p.getLong("contentCheckAt", 0);
            code = p.getString("contentCheckResult", "");
        } catch (Throwable ignored) {
        }
        if (at <= 0) {
            return "لم يُفحص بعد";
        }
        String when;
        try {
            when = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                    .format(new java.util.Date(at));
        } catch (Throwable e) {
            when = String.valueOf(at);
        }
        return when + " · " + textOf(code);
    }

    /** نص آخر فحص بعربي، من غير وقت: للزرار والرسائل القصيرة. */
    static String lastCheckText(Context c) {
        try {
            return textOf(c.getSharedPreferences("awrad", 0).getString("contentCheckResult", ""));
        } catch (Throwable t) {
            return textOf("");
        }
    }

    private static String textOf(String code) {
        if (code == null || code.length() == 0) {
            return "missing";
        }
        if (code.startsWith("ok:")) {
            return "ثُبّت المحتوى " + code.substring(3);
        }
        if (code.startsWith("no-net:")) {
            return "لا شبكة (" + code.substring(7) + ")";
        }
        if (code.startsWith("metered:")) {
            return "شبكة مقنطرة (" + code.substring(8) + ") - الحزمة ما نزلتش";
        }
        if (code.equals("manifest-fail")) {
            return "فشل تنزيل content.json";
        }
        if (code.equals("min-version")) {
            return "فيه تحديث محتوى محتاج نسخة أحدث من التطبيق";
        }
        if (code.equals("already-current")) {
            return "أنت على أحدث نسخة";
        }
        if (code.equals("too-big")) {
            return "الحزمة أكبر من الحد";
        }
        if (code.equals("download-fail")) {
            return "فشل تنزيل الحزمة";
        }
        if (code.startsWith("install-reject:")) {
            return "رفض التثبيت: " + code.substring(15);
        }
        if (code.startsWith("error:")) {
            return "استثناء: " + code.substring(6);
        }
        return code;
    }

    static void check(Context c) {
        check(c, false, null);
    }

    /**
     * manual = فحص من زر المشرف. المانيفست (بضع مئات بايت) بينزل على أي شبكة.
     * الحزمة الكبيرة على شبكة مقنطرة بتحتاج تأكيد المستخدم (Ask) زي مسار الـAPK؛ الفحص
     * الصامت عند فتح التطبيق (ask == null) بيستنى شبكة غير مقنطرة زي ما كان.
     */
    static void check(Context c, boolean manual) {
        check(c, manual, null);
    }

    static void check(Context c, boolean manual, Progress p) {
        check(c, manual, p, null);
    }

    static void check(Context c, boolean manual, Progress p, Ask ask) {
        synchronized (LOCK) {
            checkLocked(c, manual, p, ask);
        }
    }

    private static void checkLocked(Context c, boolean manual, Progress p, Ask ask) {
        try {
            String net = Data.networkLabel(c);
            if (!Data.connected(c)) {
                // لا شبكة أصلًا. الـVPN فوق Wi-Fi مش الحالة دي.
                mark(c, "no-net:" + net);
                return;
            }
            byte[] mb = get(MANIFEST, MAX_MANIFEST);
            if (mb == null) {
                mark(c, "manifest-fail");
                return;
            }
            JSONObject m = new JSONObject(new String(mb, "UTF-8"));
            int version = m.optInt("version", 0);
            String url = m.optString("url", "");
            String sha = m.optString("sha256", "");
            long size = m.optLong("size", 0);
            int minVc = m.optInt("minVersionCode", 0);
            if (version <= 0 || url.length() == 0 || sha.length() == 0) {
                mark(c, "manifest-fail");
                return;
            }
            if (minVc > 0 && Update.currentVersionCode(c) < minVc) {
                mark(c, "min-version");
                return; // المحتوى يحتاج APK أحدث
            }
            File base = ContentChannel.base(c.getFilesDir());
            if (version <= ContentChannel.version(base) || version <= Data.appliedContentVersion()) {
                mark(c, "already-current");
                return;
            }
            if (size > MAX_ZIP) {
                mark(c, "too-big");
                return;
            }
            if (size > MAX_METERED && !Data.unmeteredNow(c)) {
                // المانيفست نزل (بايتات). حزمة كبيرة على شبكة مقنطرة بتستنى تأكيد المستخدم
                // زي مسار الـAPK بالظبط. الفحص الصامت (ask == null) بيستنى Wi-Fi.
                if (ask == null || !ask.allow(size)) {
                    mark(c, "metered:" + net);
                    return;
                }
            }
            File zip = new File(c.getFilesDir(), "content.zip");
            if (p != null) {
                try {
                    p.onBegin(size);
                } catch (Throwable ignored) {
                }
            }
            boolean got;
            try {
                got = download(url, zip, MAX_ZIP, p);
            } finally {
                if (p != null) {
                    try {
                        p.onEnd();
                    } catch (Throwable ignored) {
                    }
                }
            }
            if (!got) {
                //noinspection ResultOfMethodCallIgnored
                zip.delete();
                mark(c, "download-fail");
                return;
            }
            String err = ContentChannel.install(base, zip, sha, version);
            //noinspection ResultOfMethodCallIgnored
            zip.delete();
            if (err == null) {
                Data.setAppliedContentVersion(version);
                Data.setContentBase(Update.currentVersionCode(c));
                sInstalledNow = version;
                mark(c, "ok:" + version);
                ToolsActivity.contentInstalled();
            } else {
                mark(c, "install-reject:" + err);
            }
        } catch (Throwable t) {
            mark(c, "error:" + t.getClass().getSimpleName());
        }
    }

    private static boolean download(String url, File out, long max, Progress p) {
        InputStream in = null;
        FileOutputStream os = null;
        try {
            HttpURLConnection cn = open(url);
            if (cn == null) {
                return false;
            }
            long len = cn.getContentLength();
            if (len > max) {
                cn.disconnect();
                return false;
            }
            in = cn.getInputStream();
            os = new FileOutputStream(out);
            byte[] buf = new byte[65536];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > max) {
                    cn.disconnect();
                    return false;
                }
                os.write(buf, 0, n);
                if (p != null && (total >> 16) != ((total - n) >> 16)) {
                    try {
                        p.onBytes(total, len > 0 ? len : max);
                    } catch (Throwable ignored) {
                    }
                }
            }
            os.close();
            os = null;
            in.close();
            in = null;
            cn.disconnect();
            return total > 0;
        } catch (Throwable t) {
            return false;
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (Throwable ignored) {
            }
            try {
                if (os != null) {
                    os.close();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static byte[] get(String url, long max) {
        InputStream in = null;
        try {
            HttpURLConnection cn = open(url);
            if (cn == null) {
                return null;
            }
            in = cn.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > max) {
                    cn.disconnect();
                    return null;
                }
            }
            in.close();
            in = null;
            cn.disconnect();
            return out.toByteArray();
        } catch (Throwable t) {
            return null;
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static HttpURLConnection open(String url) {
        try {
            HttpURLConnection cn = (HttpURLConnection) new URL(url).openConnection();
            cn.setConnectTimeout(15000);
            cn.setReadTimeout(30000);
            cn.setInstanceFollowRedirects(true);
            cn.setRequestProperty("User-Agent", "awrad-android");
            // 2.02: نفس اللي UpdatePub.getSmall بيعمله. بدونها ممكن جيت هَب يخدم نسخة قديمة
            // من content.json من الكاش، فالحزمة الجديدة توصل متأخرة أو ما توصلش.
            cn.setRequestProperty("Cache-Control", "no-cache");
            int code = cn.getResponseCode();
            if (code < 200 || code >= 300) {
                cn.disconnect();
                return null;
            }
            return cn;
        } catch (Throwable t) {
            return null;
        }
    }
}
