package com.fathyoman.awrad;

import android.app.Activity;
import android.content.Context;
import android.widget.Toast;

import org.json.JSONObject;

/** 1.388: the floating update button — one tap checks, then pulls whichever update
 *  applies: a small content-only pack when only assets changed, the full APK when
 *  native code changed. Downloads run in the background (direct in-app download with
 *  the 1.387 fallback, no hard dependence on DownloadManager) and the home screen
 *  shows a thin progress bar while they run. */
public final class UpdateFlow {
    private static volatile boolean busy;

    private UpdateFlow() {
    }

    public static void tap(final Activity act) {
        if (busy || UpdateService.running) {
            Toast.makeText(act, "التحديث يعمل بالفعل — انتظر اكتماله", Toast.LENGTH_SHORT).show();
            return;
        }
        busy = true;
        Toast.makeText(act, "جارٍ فحص التحديثات…", Toast.LENGTH_SHORT).show();
        final Context ctx = act.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    check(act, ctx);
                } catch (Throwable t) {
                    toast(act, "تعذر فحص التحديث، حاول لاحقًا");
                } finally {
                    busy = false;
                }
            }
        }, "awrad-upd-tap").start();
    }

    private static void check(final Activity act, final Context ctx) {
        // 1) القناة العامة: مرجع تحديثات الـAPK لكل الأجهزة
        final JSONObject pub = UpdatePub.fetchInfo(ctx);
        final int vc = Update.currentVersionCode(ctx);
        final boolean newerApk = pub != null && pub.optInt("versionCode") > vc;
        if (pub != null && !newerApk) {
            UpdateDl.clearIfInstalled(ctx);
        }
        Update.recordCheck(ctx, pub == null
                ? (UpdatePub.lastErr.length() > 0 ? UpdatePub.lastErr : "تعذر فحص القناة العامة")
                : newerApk ? "توجد نسخة أحدث (" + pub.optInt("versionCode") + ")" : "أنت على أحدث نسخة");
        // 2) حزم المحتوى الصغيرة (لمن عنده توكن القراءة)
        Update.Artifact content = null;
        boolean codeChanged = false;
        if (Update.token(ctx).length() > 0) {
            try {
                java.util.List<Update.Artifact> list = Update.fetch(Update.token(ctx));
                int baseRun = Update.packBase(ctx, list);
                content = Update.newestContent(list, baseRun);
                codeChanged = content != null && content.codeFor.contains(baseRun);
            } catch (Exception ignored) {
            }
        }
        final Update.Artifact contentF = content;
        final boolean newerContent = content != null
                && content.version > Data.appliedContentVersion() && !codeChanged;
        if (newerApk) {
            apkBranch(act, ctx, pub);
        } else if (newerContent) {
            act.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (act.isFinishing()) {
                        return;
                    }
                    Toast.makeText(act, "جارٍ تنزيل تحديث المحتوى (صغير) في الخلفية…",
                            Toast.LENGTH_LONG).show();
                    UpdateService.start(act, contentF, false);
                    if (act instanceof MenuActivity) {
                        ((MenuActivity) act).startDlBar();
                    }
                }
            });
        } else if (pub == null) {
            toast(act, UpdatePub.lastErr.length() > 0 ? UpdatePub.lastErr : "تعذر فحص التحديث، حاول لاحقًا");
        } else {
            toast(act, "أنت على أحدث نسخة");
        }
    }

    private static void apkBranch(final Activity act, final Context ctx, final JSONObject pub) {
        final java.io.File cached = new java.io.File(ctx.getCacheDir(), "awrad-update.apk");
        if (UpdatePub.shaOk(cached, pub.optString("sha256"))) {
            act.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (!act.isFinishing()) {
                        Update.install(act, cached);
                    }
                }
            });
            return;
        }
        final boolean wifi = UpdateJob.onWifi(ctx);
        final long mb = Math.max(1, pub.optLong("size") / 1048576L);
        if (wifi) {
            startApkDownload(act, ctx, pub);
            return;
        }
        // mobile data: 56MB costs the user — one confirmation before downloading
        act.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (act.isFinishing()) {
                    return;
                }
                new ImgBuilder(act)
                        .setMessage("يوجد إصدار جديد من التطبيق حجمه " + mb
                                + " م.ب. أنت على بيانات الجوال، والتنزيل سيستهلك من باقتك. تنزّله الآن بالبيانات؟")
                        .setPositiveButton("تنزيل", new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface d, int w) {
                                startApkDownload(act, ctx, pub);
                            }
                        })
                        .setNegativeButton("لاحقًا", null)
                        .show();
            }
        });
    }

    private static void startApkDownload(final Activity act, final Context ctx, final JSONObject pub) {
        long id = UpdateDl.enqueue(ctx, pub);
        final boolean ok = id != -1;
        act.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(act, ok
                                ? "بدأ تنزيل النسخة الجديدة في الخلفية — سنعلمك عند اكتمالها"
                        : "تعذر بدء التنزيل — تحقق من الشبكة وأعد المحاولة",
                        Toast.LENGTH_LONG).show();
                if (ok && act instanceof MenuActivity) {
                    ((MenuActivity) act).startDlBar();
                }
            }
        });
    }

    private static void toast(final Activity act, final String msg) {
        act.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!act.isFinishing()) {
                    Toast.makeText(act, msg, Toast.LENGTH_LONG).show();
                }
            }
        });
    }
}
