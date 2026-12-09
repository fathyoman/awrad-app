package com.fathyoman.awrad;

import android.app.Activity;
import android.content.Context;
import android.widget.Toast;

import org.json.JSONObject;

/** the floating update button — one tap checks, then pulls whichever update applies:
 *  a small content pack when only content changed, the full APK when the code changed.
 *
 *  2.02: the pack now comes from the public channel (content.json in content-latest), the
 *  same one ContentUpdater already fetches silently at launch. The old branch read Actions
 *  artifacts with a read token, which no workflow produces any more, so the button never
 *  saw a pack at all. Downloads run in the background (direct in-app download with the
 *  1.387 fallback, no hard dependence on DownloadManager) and the home screen shows a thin
 *  progress bar while they run. */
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

    /** 2.02: the pack first, the apk second. The pack decides for itself whether this phone
     *  may take it (minVersionCode in content.json), so a phone on an older build falls
     *  through to the apk branch without any rule written here. */
    private static void check(final Activity act, final Context ctx) {
        // 1) الحزمة الأول. لو اتثبتت، بنكمل لفحص الـAPK برضه: ممكن يكون فيه الاتنين،
        //    والمستخدم مش المفروض يدوس تاني عشان يعرف.
        final boolean packed = contentBranch(act, ctx);
        if (packed) {
            Update.recordCheck(ctx, "تم تحديث المحتوى (" + Data.appliedContentVersion() + ")");
            toast(act, "تم تحديث المحتوى");
        }
        // 2) القناة العامة: مرجع تحديثات الـAPK لكل الأجهزة
        final JSONObject pub = UpdatePub.fetchInfo(ctx);
        final int vc = Update.currentVersionCode(ctx);
        final boolean newerApk = pub != null && pub.optInt("versionCode") > vc;
        if (pub != null && !newerApk) {
            UpdateDl.clearIfInstalled(ctx);
        }
        if (newerApk) {
            Update.recordCheck(ctx, "توجد نسخة أحدث (" + pub.optInt("versionCode") + ")");
            apkBranch(act, ctx, pub);
            return;
        }
        if (pub == null) {
            Update.recordCheck(ctx, UpdatePub.lastErr.length() > 0 ? UpdatePub.lastErr : "تعذر فحص القناة العامة");
            toast(act, UpdatePub.lastErr.length() > 0 ? UpdatePub.lastErr : "تعذر فحص التحديث، حاول لاحقًا");
            return;
        }
        if (packed) {
            // قلنا للمستخدم إن المحتوى اتحدث؛ مش محتاجين نقول كمان «مفيش أحدث»
            return;
        }
        // مفيش حزمة ومفيش APK: نقول سبب آخر فحص للمحتوى (مفيش أحدث، أو محتاج نسخة أحدث)
        final String why = ContentUpdater.lastCheckText(ctx);
        Update.recordCheck(ctx, why);
        toast(act, why);
        android.util.Log.i("awrad-upd", "pack check: " + ContentUpdater.lastCheckLabel(ctx));
    }

    /** Fetches and installs the public content pack.
     *  Returns true only when a newer pack was really installed during this call. */
    private static boolean contentBranch(final Activity act, final Context ctx) {
        final int before = Data.appliedContentVersion();
        try {
            ContentUpdater.check(ctx, true, new PackProgress(act), new PackAsk(act));
        } catch (Throwable ignored) {
        }
        // المقارنة قبل/بعد: installedThisProcess() مش بيتصفّر، فأول تثبيت في عمر العملية بيفضل
        // صحيح للأبد ومش يصلح يسأل "هل اتثبت في الضغطة دي".
        return Data.appliedContentVersion() > before;
    }

    /** مؤشر التقدّم. الحوار بيتعمل على خيط الواجهة أول ما التنزيل يبدأ فعلاً: قبل كده كان
     *  بيتعمل في بانى الدالة على الخيط الخلفي، وnew ProgressDialog هناك بترمي
     *  RuntimeException (Can't create handler inside thread ... Looper.prepare) فالزرار
     *  كله كان بيموت على التوست. */
    private static final class PackProgress implements ContentUpdater.Progress {
        private final Activity act;
        private final android.os.Handler ui =
                new android.os.Handler(android.os.Looper.getMainLooper());
        private android.app.ProgressDialog dlg;

        PackProgress(Activity a) {
            act = a;
        }

        @Override
        public void onBegin(long total) {
            ui.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (act.isFinishing()) {
                            return;
                        }
                        dlg = new android.app.ProgressDialog(act);
                        dlg.setMessage("جارٍ تنزيل تحديث المحتوى…");
                        dlg.setCancelable(false);
                        dlg.show();
                    } catch (Throwable t) {
                        dlg = null;
                    }
                }
            });
        }

        @Override
        public void onBytes(final long done, final long total) {
            if (total <= 0) {
                return;
            }
            ui.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (dlg != null) {
                            dlg.setMessage("جارٍ تنزيل تحديث المحتوى… "
                                    + (done * 100 / total) + "%");
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
        }

        @Override
        public void onEnd() {
            ui.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (dlg != null) {
                            dlg.dismiss();
                        }
                    } catch (Throwable ignored) {
                    }
                    dlg = null;
                }
            });
        }
    }

    /** الحزمة الكبيرة على بيانات الجوال: نفس سؤال مسار الـAPK بالحرف. الخيط اللي بيسأل خيط
     *  خلفي، فالسؤال بيتعرض على خيط الواجهة والجواب بينتظر هنا. */
    private static final class PackAsk implements ContentUpdater.Ask {
        private final Activity act;

        PackAsk(Activity a) {
            act = a;
        }

        @Override
        public boolean allow(long size) {
            final long mb = Math.max(1, size / 1048576L);
            final java.util.concurrent.CountDownLatch gate =
                    new java.util.concurrent.CountDownLatch(1);
            final boolean[] yes = {false};
            act.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (act.isFinishing()) {
                            gate.countDown();
                            return;
                        }
                        new ImgBuilder(act)
                                .setMessage("تحديث المحتوى حجمه " + mb
                                        + " م.ب. أنت على بيانات الجوال، والتنزيل سيستهلك من باقتك. تنزّله الآن بالبيانات؟")
                                .setPositiveButton("تنزيل", new android.content.DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(android.content.DialogInterface d, int w) {
                                        yes[0] = true;
                                        gate.countDown();
                                    }
                                })
                                .setNegativeButton("لاحقًا", new android.content.DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(android.content.DialogInterface d, int w) {
                                        gate.countDown();
                                    }
                                })
                                .show();
                    } catch (Throwable t) {
                        gate.countDown();
                    }
                }
            });
            try {
                gate.await(60, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return yes[0];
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
