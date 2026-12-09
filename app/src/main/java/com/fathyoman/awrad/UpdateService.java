package com.fathyoman.awrad;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.io.File;

/** Downloads an app or content update in a foreground service: it keeps going when the
 *  app is left or closed, shows progress in the notification, and resumes (HTTP Range,
 *  .part file) after a lost connection. */
public class UpdateService extends Service {

    public static volatile boolean running;
    /** "" while running, "apk" or "content" when finished OK, "error" after a failure. */
    public static volatile String result = "";
    public static volatile String message = "";

    private static final String CHANNEL = "awrad_update_dl";
    private static final int ID = 7104;
    private static final int ID_DONE = 7105;
    private final Handler h = new Handler(Looper.getMainLooper());
    private Runnable ticker;

    public static void start(Context c, Update.Artifact art, boolean isApk) {
        if (running) {
            return;
        }
        running = true;
        result = "";
        message = "";
        Update.dlGot = 0;
        Update.dlTotal = art.sizeBytes;
        Intent i = new Intent(c, UpdateService.class);
        i.putExtra("id", art.id);
        i.putExtra("apk", isApk);
        i.putExtra("version", art.version);
        i.putExtra("runId", art.runId);
        i.putExtra("size", art.sizeBytes);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                c.startForegroundService(i);
            } else {
                c.startService(i);
            }
        } catch (Throwable e) {
            running = false;
            result = "error";
            message = "تعذر بدء التنزيل في الخلفية";
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent in, int flags, int startId) {
        if (in == null || !in.hasExtra("id")) {
            running = false;
            stopSelf();
            return START_NOT_STICKY;
        }
        final long id = in.getLongExtra("id", 0);
        final boolean isApk = in.getBooleanExtra("apk", true);
        final int version = in.getIntExtra("version", 0);
        final long runId = in.getLongExtra("runId", 0);
        final Context app = getApplicationContext();
        try {
            startForeground(ID, notif("جارٍ تنزيل التحديث", 0, true));
        } catch (Throwable ignored) {
        }
        ticker = new Runnable() {
            @Override
            public void run() {
                if (!running) {
                    return;
                }
                int pct = Update.dlTotal > 0 ? (int) Math.min(99, Update.dlGot * 100 / Update.dlTotal) : 0;
                try {
                    ((NotificationManager) getSystemService(NOTIFICATION_SERVICE))
                            .notify(ID, notif("جارٍ تنزيل التحديث " + pct + "%", pct, true));
                } catch (Throwable ignored) {
                }
                h.postDelayed(this, 1000);
            }
        };
        h.postDelayed(ticker, 1000);
        new Thread(new Runnable() {
            @Override
            public void run() {
                String err = null;
                try {
                    File zip = Update.downloadResumable(app, "https://api.github.com/repos/" + Update.OWNER + "/"
                                    + Update.REPO + "/actions/artifacts/" + id + "/zip",
                            new File(app.getCacheDir(), "awrad-artifact-" + id + ".zip"), 200);
                    if (isApk) {
                        File out = new File(app.getCacheDir(), "awrad-update.apk");
                        if (!Update.extractEntry2(zip, out, ".apk", null)) {
                            throw new Exception("BADZIP no apk in artifact");
                        }
                        zip.delete();
                        Update.setSeenRun(app, runId);
                    } else {
                        File tmp = new File(app.getCacheDir(), "awrad-content.zip");
                        // 2.01 (Fathy 81926932 + 81942485): الأساس من apk.json (run) مش vc - 1010
                        String want = "pack-b" + Update.packBase(app, null);
                        if (!Update.extractEntry2(zip, tmp, null, want)) {
                            throw new Exception("BADZIP no pack for this build in artifact");
                        }
                        zip.delete();
                        err = Data.applyContentPack(tmp);
                        if (err == null) {
                            Data.setAppliedContentVersion(version);
                            Data.setContentBase(Update.currentVersionCode(app));
                        }
                    }
                } catch (Exception e) {
                    err = Update.friendly(e);
                }
                final String fe = err;
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        finish(isApk, fe);
                    }
                });
            }
        }).start();
        return START_NOT_STICKY;
    }

    private void finish(boolean isApk, String err) {
        running = false;
        h.removeCallbacksAndMessages(null);
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        stopForeground(true);
        if (err != null) {
            result = "error";
            message = err;
            nm.notify(ID_DONE, done("تعذر إكمال التحديث", err, false));
        } else if (isApk) {
            result = "apk";
            message = "تم التنزيل. اضغط للتثبيت";
            nm.notify(ID_DONE, done("تم تنزيل التحديث", "اضغط هنا للتثبيت", true));
        } else {
            result = "content";
            message = "تم تحديث المحتوى";
            nm.notify(ID_DONE, done("تم تحديث المحتوى", "", false));
        }
        stopSelf();
    }

    private void channel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) {
                nm.createNotificationChannel(new NotificationChannel(CHANNEL, "تنزيل التحديثات",
                        NotificationManager.IMPORTANCE_LOW));
            }
        }
    }

    private Notification.Builder builder() {
        channel();
        return Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
    }

    private PendingIntent openMenu(boolean install) {
        Intent open = new Intent(this, MenuActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (install) {
            open.putExtra("installReady", true);
        }
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getActivity(this, install ? 11 : 12, open, fl);
    }

    private Notification notif(String title, int pct, boolean ongoing) {
        Notification.Builder b = builder();
        b.setSmallIcon(R.drawable.ic_audio).setContentTitle(title).setOngoing(ongoing)
                .setOnlyAlertOnce(true).setContentIntent(openMenu(false));
        b.setProgress(100, pct, pct == 0);
        return b.build();
    }

    private Notification done(String title, String text, boolean install) {
        Notification.Builder b = builder();
        b.setSmallIcon(R.drawable.ic_audio).setContentTitle(title).setContentText(text)
                .setAutoCancel(true).setContentIntent(openMenu(install));
        return b.build();
    }
}
