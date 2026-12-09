package com.fathyoman.awrad;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Handler;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

/** Launcher: the welcome picture for two seconds, then the home list. */
public class MainActivity extends Activity {

    private static final long SPLASH_MS = 2000L;
    private static final String SPLASH_ASSET = "img/splash.webp";
    private final Handler handler = new Handler();

    /**
     * متى ظهرت الصورة. ثابتة عشان اللف (rotation) ما يعيدش العد من الأول: النشاط بيتبني من
     * جديد وقت اللف، والثانيتين بتكمل من أول ما الصورة ظهرت. أي فتح جديد من الأيقونة
     * (savedInstanceState == null) بيبدأ العد من جديد.
     */
    private static long shownAt;

    private boolean went;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            Data.init(this);
            Theme.init(this);
            // الأدوات (6MB) لا تُحمّل على الرئيسية: تُجهَّز عند أول فتح لها فقط
        } catch (Throwable e) {
            Data.saveCrash(e);
        }
        // الصورة بتظهر لما التطبيق يتفتح من الأيقونة، وبتكمّل بعد اللف. الدخول من إشعار أو
        // لينك ما بيستناش. الحالة محفوظة في الـbundle، عشان إعادة الإنشاء في مسار من غير
        // صورة (لينك/إشعار) ما تطلّعش وميض صورة.
        boolean shown = state != null && state.getBoolean("splashShown", false);
        boolean showSplash = shown || (state == null && launchedFromIcon());
        if (!showSplash) {
            go();
            return;
        }
        if (state != null) {
            shownAt = state.getLong("splashAt", 0L);
        }
        if (shownAt == 0L) {
            shownAt = System.currentTimeMillis();
        }
        View pic = splash();
        if (pic == null) {
            // الصورة مش موجودة في الأصول: مش عطل. التطبيق بيفتح على القائمة على طول.
            go();
            return;
        }
        setContentView(pic);
        long left = SPLASH_MS - (System.currentTimeMillis() - shownAt);
        if (left < 0) {
            left = 0;
        }
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                go();
            }
        }, left);
    }

    /** هل الاتصال ده جاي من أيقونة التطبيق (ACTION_MAIN + CATEGORY_LAUNCHER)؟ */
    private boolean launchedFromIcon() {
        try {
            Intent it = getIntent();
            return it != null
                    && Intent.ACTION_MAIN.equals(it.getAction())
                    && it.hasCategory(Intent.CATEGORY_LAUNCHER);
        } catch (Throwable e) {
            return true; // مش متأكد ⇒ اعرض الصورة، ده السلوك الافتراضي
        }
    }

    /** الصورة على قد الشاشة (center crop) على لون الخلفية، من غير أي تحميل زيادة.
     *  ترجع null لو الصورة مش موجودة: الأصل ده بييجي من أرشيف الأصول وقت البناء، وغيابه
     *  مش عطل يستاهل شاشة كراش عند الإقلاع. */
    private View splash() {
        Bitmap bm = null;
        try {
            java.io.InputStream in = Data.assetOpen(this, SPLASH_ASSET);
            bm = BitmapFactory.decodeStream(in);
            in.close();
        } catch (Throwable t) {
            bm = null;
        }
        if (bm == null) {
            return null;
        }
        FrameLayout box = new FrameLayout(this);
        box.setBackgroundColor(0xFF0B2545);
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setImageBitmap(bm);
        box.addView(img, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return box;
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("splashShown", true);
        out.putLong("splashAt", shownAt);
    }

    @Override
    protected void onDestroy() {
        // مفيش نداء معلّق بيفضل شايل النشاط بعد ما يقفل (Handler leak)
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void go() {
        if (went) return;
        went = true;
        handler.removeCallbacksAndMessages(null);
        Data.log("splash done");
        try {
            // show the crash report once per crash (not on every launch, and never
            // after an update): the home screen always opens next
            if (Data.hasCrash()) {
                java.io.File cf = new java.io.File(getFilesDir(), "last-crash.txt");
                long stamp = cf.lastModified();
                android.content.SharedPreferences sp = getSharedPreferences("awrad", MODE_PRIVATE);
                if (stamp != sp.getLong("crashSeen", 0)) {
                    sp.edit().putLong("crashSeen", stamp).apply();
                    startActivity(new Intent(this, CrashActivity.class));
                    finish();
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            // launch guard: if the last start never reached "home is up", the next one
            // runs in safe mode (no tools pre-warm), until the next app version
            android.content.SharedPreferences lp = getSharedPreferences("awrad", MODE_PRIVATE);
            if (lp.getBoolean("launching", false)) {
                lp.edit().putBoolean("safe", true).apply();
            }
            lp.edit().putBoolean("launching", true).apply();
        } catch (Throwable ignored) {
        }
        try {
            // Always open on the main home with all drawers closed (Fathy
            // 29075959); the board is a drawer, never the launch screen.
            startActivity(new Intent(this, MenuActivity.class));
        } catch (Throwable e) {
            Data.saveCrash(e);
        }
        finish();
    }
}
