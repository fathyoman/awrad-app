package com.fathyoman.awrad;

import android.app.Application;

/** Keeps the last crash on disk so the next launch can show what went wrong. */
public class AwradApp extends Application {
    private final java.util.WeakHashMap<android.app.Activity, Integer> skinOf = new java.util.WeakHashMap<android.app.Activity, Integer>();

    /** UI chrome size relative to the phone's own default density (Fathy 48286756: windows/cards/dialogs too big; 0.66 = about a third smaller, applied to every screen). */
    static final float CHROME_SCALE = 0.66f;

    /** Screens whose reading text (wird, Quran, books, awliya bios, adhkari web) must keep its full size. */
    static boolean readingProtected(android.content.Context c) {
        return c instanceof PageActivity || c instanceof QuranClassicActivity
                || c instanceof BookReaderActivity || c instanceof AwliyaActivity || c instanceof ToolsActivity;
    }

    /** Density pin per screen: chrome-only screens shrink wholesale; reading screens keep density so wird text is untouched. */
    static float scaleFor(android.app.Activity x) {
        return readingProtected(x) ? 1f : CHROME_SCALE;
    }

    /** Label text boost (accessibility): chrome screens render sp text 18% larger while their layout stays small. */
    static final float TEXT_BOOST = 1.18f;
    static float textScaleFor(android.app.Activity x) {
        return readingProtected(x) ? 1.0f : TEXT_BOOST;
    }

    /** Text-size factor for control labels inside reading screens. */
    static float viewTextScale(android.content.Context c) {
        return readingProtected(c) ? CHROME_SCALE * TEXT_BOOST : 1f;
    }

    /** View-level chrome scale used inside reading-protected screens (paddings, chips, control labels only). */
    static float viewChromeScale(android.content.Context c) {
        return readingProtected(c) ? CHROME_SCALE : 1f;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Skin.init(this);
        /* 2.04 (Fathy): the Quran needs the Context before anything can ask it for a surah
           name or an ayah, and the first asker can be a widget broadcast rather than a screen. */
        try { Quran.init(this); } catch (Throwable ignored) { }
        Publish.track(this);
        try { PrayerAlerts.schedule(this); } catch (Throwable ignored) { }
        // قناة المحتوى: مسح نسخة تالفة قبل أن تُخدَم، ثم فحص القناة في الخلفية (صامت تمامًا)
        /* 1.493: the pack is no longer thrown away because the app version moved; the base is the
           current version so the "other build" check cannot fire, and Data.contentBase() is not
           read before Data.init (that call used to throw and the whole check was skipped). */
        try { int vc0 = Update.currentVersionCode(this); ContentChannel.sanitize(getFilesDir(), vc0, vc0); } catch (Throwable ignored) { }
        try { ContentUpdater.checkAsync(this); } catch (Throwable ignored) { }
        registerActivityLifecycleCallbacks(new android.app.Application.ActivityLifecycleCallbacks() {
            // Fathy 42870090: the app ignores the system font scale and display
            // size; in-app font settings stay the only sizing control.
            public void onActivityPreCreated(android.app.Activity x, android.os.Bundle b) {
                try {
                    android.content.res.Configuration cfg = new android.content.res.Configuration(
                            x.getResources().getConfiguration());
                    cfg.fontScale = textScaleFor(x);
                    cfg.densityDpi = Math.round(android.util.DisplayMetrics.DENSITY_DEVICE_STABLE * scaleFor(x));
                    x.applyOverrideConfiguration(cfg);
                } catch (Throwable ignored) { }
            }
            public void onActivityCreated(android.app.Activity x, android.os.Bundle b) {
                skinOf.put(x, Skin.version());
                // applyOverrideConfiguration in onActivityPreCreated throws once the base context is attached
                // (emulator shots at font 2.0 showed the pin was not holding on Android 13): pin here on every version,
                // before the screen builds its views (Fathy 45884641 photo shows it was missed)
                if (true) {
                    try {
                        android.content.res.Resources r = x.getResources();
                        android.content.res.Configuration cfg = new android.content.res.Configuration(r.getConfiguration());
                        cfg.fontScale = textScaleFor(x);
                        cfg.densityDpi = Math.round(android.util.DisplayMetrics.DENSITY_DEVICE_STABLE * scaleFor(x));
                        r.updateConfiguration(cfg, r.getDisplayMetrics());
                    } catch (Throwable ignored) { }
                }
            }
            public void onActivityStarted(android.app.Activity x) { }
            public void onActivityResumed(final android.app.Activity x) {
                try { Absence.noteOpen(x); } catch (Throwable ignored) { }
                try { Backup.autoIfDue(); } catch (Throwable ignored) { }
                Integer sv = skinOf.get(x);
                if (sv != null && sv != Skin.version()) {
                    skinOf.put(x, Skin.version());
                    x.recreate();
                    return;
                }
                final android.view.View c = x.findViewById(android.R.id.content);
                if (c != null) {
                    c.post(new Runnable() {
                        public void run() { StarFab.ensure(x); }
                    });
                    // وضع المشرف: replay this screen's element edits (native and web) once it is built
                    c.postDelayed(new Runnable() {
                        public void run() {
                            try { AdminEdit.onResumed(x); } catch (Throwable ignored) { }
                        }
                    }, 120);
                }
            }
            public void onActivityPaused(android.app.Activity x) { }
            public void onActivityStopped(android.app.Activity x) { }
            public void onActivitySaveInstanceState(android.app.Activity x, android.os.Bundle b) { }
            public void onActivityDestroyed(android.app.Activity x) { }
        });
        /* 1.448 (speed): the two page JSONs are parsed on a worker; Data.init is synchronized, so
           any later caller waits for the finished root instead of parsing it on the UI thread. */
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Data.init(AwradApp.this);
                } catch (Throwable ignored) {
                }
            }
        }, "data-init").start();
        try {
            // 1.451: the parse is the worker's job now. Every activity calls Data.init itself
            // (synchronized, root != null returns at once), so nothing here waits for the JSON.
            Extras.init(this);
            Theme.init(this);
            Extras.rescheduleAll();
            Backup.scrubLocal();
            Backup.autoIfDue(); // النسخة اليومية التلقائية: مرة كل 24 ساعة، آخر 7 نسخ محلية
            Update.token(this); // moves an old read token out of the backed-up prefs
        } catch (Throwable ignored) {
        }
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread thread, Throwable error) {
                try {
                    Data.init(AwradApp.this);
                    Data.saveCrash(error);
                } catch (Throwable ignored) {
                }
                if (previous != null) {
                    previous.uncaughtException(thread, error);
                }
            }
        });
    }
}
