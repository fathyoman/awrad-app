package com.fathyoman.awrad;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.util.List;

/**
 * Hourly background check for a newer build or content pack. When one exists (and was
 * not announced before) it posts a system notification; tapping it opens the app's
 * update dialog. Silent without a token, without network, or when switched off in
 * Settings. Android and some makers (Xiaomi/MIUI, etc.) may delay or skip background
 * work to save battery; the launch-time prompt stays as the safety net.
 */
public class UpdateJob extends JobService {

    static final int JOB_ID = 4711;
    static final String CHANNEL = "awrad_updates";
    static final int NOTIF_ID = 4712;

    public static boolean enabled(Context c) {
        return c.getSharedPreferences("awrad", Context.MODE_PRIVATE).getBoolean("updNotify", true);
    }

    /** Auto-update over Wi-Fi (default on, as the old single switch was). */
    public static boolean autoWifi(Context c) {
        SharedPreferences p = c.getSharedPreferences("awrad", Context.MODE_PRIVATE);
        return p.getBoolean("autoWifi", p.getBoolean("autoUpdate", true));
    }

    /** Auto-update over mobile data (default off, to save the user's data). */
    public static boolean autoData(Context c) {
        return c.getSharedPreferences("awrad", Context.MODE_PRIVATE).getBoolean("autoData", false);
    }

    public static void setAutoWifi(Context c, boolean on) {
        c.getSharedPreferences("awrad", Context.MODE_PRIVATE).edit().putBoolean("autoWifi", on).apply();
    }

    public static void setAutoData(Context c, boolean on) {
        c.getSharedPreferences("awrad", Context.MODE_PRIVATE).edit().putBoolean("autoData", on).apply();
    }

    static boolean hasNet(Context c) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    c.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Throwable e) {
            return true;
        }
    }

    /** True when the current network is Wi-Fi or another unmetered link (not mobile data). */
    static boolean onWifi(Context c) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                return false;
            }
            if (Build.VERSION.SDK_INT >= 23) {
                android.net.Network n = cm.getActiveNetwork();
                android.net.NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
                if (nc == null) {
                    return false;
                }
                return nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
                        || nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
                        || (!nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)
                        && nc.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED));
            }
            android.net.NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected() && ni.getType() != android.net.ConnectivityManager.TYPE_MOBILE;
        } catch (Throwable e) {
            return false;
        }
    }

    /** Auto-update allowed on the network in use right now (Wi-Fi vs mobile data choices). */
    public static boolean autoEnabled(Context c) {
        return onWifi(c) ? autoWifi(c) : autoData(c);
    }

    /** Downloads (resuming) and applies a content pack with no user step. */
    private static boolean applyContentSilently(Context c, Update.Artifact art, int baseRun, int vc) {
        try {
            java.io.File zip = Update.downloadResumable(c, "https://api.github.com/repos/" + Update.OWNER + "/"
                    + Update.REPO + "/actions/artifacts/" + art.id + "/zip",
                    new java.io.File(c.getCacheDir(), "awrad-artifact-" + art.id + ".zip"), 12);
            java.io.File tmp = new java.io.File(c.getCacheDir(), "awrad-content.zip");
            if (!Update.extractEntry2(zip, tmp, null, "pack-b" + baseRun)) {
                return false;
            }
            //noinspection ResultOfMethodCallIgnored
            zip.delete();
            Data.init(c);
            String err = Data.applyContentPack(tmp);
            if (err != null) {
                return false;
            }
            Data.setAppliedContentVersion(art.version);
            Data.setContentBase(vc);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /** Downloads the new APK in the background; installing still needs the user's tap. */
    private static boolean downloadApkQuietly(Context c, Update.Artifact art) {
        try {
            java.io.File zip = Update.downloadResumable(c, "https://api.github.com/repos/" + Update.OWNER + "/"
                    + Update.REPO + "/actions/artifacts/" + art.id + "/zip",
                    new java.io.File(c.getCacheDir(), "awrad-artifact-" + art.id + ".zip"), 12);
            java.io.File out = new java.io.File(c.getCacheDir(), "awrad-update.apk");
            if (!Update.extractEntry2(zip, out, ".apk", null)) {
                return false;
            }
            //noinspection ResultOfMethodCallIgnored
            zip.delete();
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    public static void setEnabled(Context c, boolean on) {
        c.getSharedPreferences("awrad", Context.MODE_PRIVATE).edit().putBoolean("updNotify", on).apply();
        schedule(c);
    }

    /** Admin phone: it holds the publish write token or the read token of the private repo. */
    static boolean isAdminVersion(Context c) {
        try {
            return Publish.hasToken(c) || Update.token(c).length() > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Arms (or cancels) the periodic job. Cheap and idempotent: call on launch and after changes. */
    public static void schedule(Context c) {
        try {
            JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) {
                return;
            }
            if (!enabled(c)) {
                js.cancel(JOB_ID);
                return;
            }
            // Fathy 45307857: weekly in the normal user version, hourly in the admin version
            final long want = isAdminVersion(c) ? 60L * 60L * 1000L : 7L * 24L * 60L * 60L * 1000L;
            for (JobInfo j : js.getAllPendingJobs()) {
                if (j.getId() == JOB_ID) {
                    if (j.isPeriodic() && j.getIntervalMillis() == want) {
                        return; // already armed with the right period
                    }
                    js.cancel(JOB_ID);
                    break;
                }
            }
            JobInfo.Builder b = new JobInfo.Builder(JOB_ID, new ComponentName(c, UpdateJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .setPeriodic(want);
            js.schedule(b.build());
        } catch (Throwable ignored) {
        }
    }

    @Override
    public boolean onStartJob(final JobParameters params) {
        final Context ctx = getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    check(ctx);
                } catch (Throwable ignored) {
                }
                jobFinished(params, false);
            }
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }

    private static void check(Context c) throws Exception {
        if (!enabled(c)) {
            return;
        }
        {
            // light content (text, layout, menu, theme) syncs on Wi-Fi and mobile data alike
            int got = Publish.sync(c);
            if (got > 0) {
                notifyText(c, "تم تحديث المحتوى");
            }
        }
        // بصمة فهرس الكتب: تنبيه لمرة واحدة عند وصول كتب جديدة (تُنزَّل عند الطلب فقط).
        try {
            String fp = PublishBooks.remoteFingerprint(c);
            if (fp.length() > 0) {
                SharedPreferences bp = c.getSharedPreferences("awrad", Context.MODE_PRIVATE);
                String old = bp.getString("books_index_sha", "");
                if (!fp.equals(old)) {
                    bp.edit().putString("books_index_sha", fp).apply();
                    if (old.length() > 0) {
                        notifyText(c, "وصلت كتب جديدة في المكتبة");
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            NarrNew.notifyIfNew(c, NarrNew.scan(c));
        } catch (Throwable ignored) {
        }
        String t = Update.token(c);
        {
            // القناة العامة (app-latest) هي مرجع تحديثات الـAPK لكل الأجهزة، بتوكن أو بلا
            try {
                org.json.JSONObject pub = UpdatePub.fetchInfo(c);
                int vc = Update.currentVersionCode(c);
                if (pub != null && pub.optInt("versionCode") > vc) {
                    java.io.File cached = new java.io.File(c.getCacheDir(), "awrad-update.apk");
                    boolean ready = UpdatePub.shaOk(cached, pub.optString("sha256"));
                    boolean enqueued = false;
                    if (!ready && autoEnabled(c)) {
                        enqueued = UpdateDl.enqueue(c, pub) != -1;
                    }
                    SharedPreferences p = c.getSharedPreferences("awrad", Context.MODE_PRIVATE);
                    int pvc = pub.optInt("versionCode");
                    if (p.getLong("notified_pubapk", -1) != pvc) {
                        boolean posted = notifyText(c, ready
                                ? "اكتمل تنزيل النسخة الجديدة — اضغط هنا لتثبيتها الآن"
                                : enqueued
                                ? "بدأ تنزيل النسخة الجديدة في الخلفية — سنعلمك عند اكتمالها"
                                : "فيه نسخة جديدة من التطبيق (" + Math.max(1, pub.optLong("size") / 1048576L)
                                + " م.ب) — افتح التطبيق وأكّد التنزيل", ready);
                        if (posted) {
                            p.edit().putLong("notified_pubapk", pvc).apply();
                        }
                    }
                }
                Update.recordCheck(c, pub == null ? "القناة العامة: لا توجد نسخة منشورة بعد"
                        : "القناة العامة: آخر نسخة " + pub.optInt("versionCode"));
            } catch (Throwable e) {
                Update.recordCheck(c, "تعذر فحص القناة العامة");
            }
        }
        if (t.length() == 0) {
            return;
        }
        List<Update.Artifact> list;
        try {
            list = Update.fetch(t);
        } catch (Exception e) {
            Update.recordCheck(c, "تعذر الفحص في الخلفية: " + e.getClass().getSimpleName());
            throw e;
        }
        Update.recordCheck(c, Update.describe(c, list, Update.packBase(c, list)));
        SharedPreferences p = c.getSharedPreferences("awrad", Context.MODE_PRIVATE);
        int vc = Update.currentVersionCode(c);
        int baseRun = Update.packBase(c, list);
        Update.Artifact content = Update.newestContent(list, baseRun);
        Update.Artifact apk = Update.newestApk(list);
        boolean newerContent = content != null && content.version > p.getInt("contentVersion", 0);
        boolean codeChanged = content != null && content.codeFor.contains(baseRun);
        boolean newerApk = false; // تحديثات الـAPK كلها من القناة العامة (app-latest) لكل الأجهزة
        if (newerApk && content != null && !codeChanged && content.runId == apk.runId) {
            newerApk = false;
        }
        if (newerApk && codeChanged) {
            newerContent = false;
        }
        boolean auto = autoEnabled(c);
        String text;
        long id;
        String key;
        Intent open = new Intent(c, MenuActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        open.putExtra("updPrompt", true);
        if (newerContent) {
            id = content.version;
            key = "notified_content";
            if (p.getLong(key, -1) == id) {
                return;
            }
            if (auto && applyContentSilently(c, content, baseRun, vc)) {
                text = "تم تحديث المحتوى";
                open.removeExtra("updPrompt");
            } else {
                text = "فيه محتوى جديد صغير جاهز للتحديث";
            }
        } else if (newerApk) {
            id = apk.runId;
            key = "notified_apk";
            if (p.getLong(key, -1) == id) {
                return;
            }
            if (auto && downloadApkQuietly(c, apk)) {
                text = "نسخة جديدة جاهزة، اضغط للتثبيت";
                open.removeExtra("updPrompt");
                open.putExtra("installReady", true);
                p.edit().putLong("apkReadyRun", apk.runId).apply();
            } else {
                text = "فيه نسخة جديدة من التطبيق جاهزة";
            }
        } else {
            return;
        }
        p.edit().putLong(key, id).apply(); // once per version, even without notification permission
        if (Build.VERSION.SDK_INT >= 33
                && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return;
        }
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "تحديثات الأوراد",
                    NotificationManager.IMPORTANCE_DEFAULT));
        }
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pi = PendingIntent.getActivity(c, NOTIF_ID, open, flags);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_stat_awrad).setColor(0xFF0B7A5A)
                .setContentTitle("تحديث الأوراد")
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(pi);
        nm.notify(NOTIF_ID, b.build());
    }

    static boolean notifyText(Context c, String text) {
        return notifyText(c, text, false);
    }

    /** installReady: الضغطة تفتح التثبيت مباشرة بدل مجرد فتح التطبيق. تُعيد true لو نُشر الإشعار فعلًا. */
    static boolean notifyText(Context c, String text, boolean installReady) {
        try {
            if (Build.VERSION.SDK_INT >= 33
                    && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                return false;
            }
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
                return false;
            }
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel(CHANNEL, "تحديثات الأوراد",
                        NotificationManager.IMPORTANCE_DEFAULT));
            }
            Intent open = new Intent(c, MenuActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            if (installReady) {
                open.putExtra("installReady", true);
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) {
                flags |= PendingIntent.FLAG_IMMUTABLE;
            }
            PendingIntent pi = PendingIntent.getActivity(c, NOTIF_ID + 1, open, flags);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);
            b.setSmallIcon(R.drawable.ic_stat_awrad).setColor(0xFF0B7A5A).setContentTitle("تحديث الأوراد").setContentText(text)
                    .setAutoCancel(true).setContentIntent(pi);
            nm.notify(NOTIF_ID + 1, b.build());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static void notifyNarr(Context c, String text) {
        try {
            if (Build.VERSION.SDK_INT >= 33
                    && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                return;
            }
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
                return;
            }
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel(CHANNEL, "تحديثات الأوراد",
                        NotificationManager.IMPORTANCE_DEFAULT));
            }
            Intent open = new Intent(c, MenuActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            open.putExtra("narrConsent", true);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) {
                flags |= PendingIntent.FLAG_IMMUTABLE;
            }
            PendingIntent pi = PendingIntent.getActivity(c, NOTIF_ID + 2, open, flags);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);
            b.setSmallIcon(R.drawable.ic_stat_awrad).setColor(0xFF0B7A5A).setContentTitle("صوت جديد").setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(text))
                    .setAutoCancel(true).setContentIntent(pi);
            nm.notify(NOTIF_ID + 2, b.build());
        } catch (Throwable ignored) {
        }
    }
}
