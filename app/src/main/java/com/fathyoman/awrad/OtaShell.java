package com.fathyoman.awrad;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

/**
 * The small shell that sits in front of the pages: if a page bundle was downloaded
 * it decides whether that bundle may be shown, and otherwise the pages inside the
 * apk win.
 *
 * Batch scope (Fathy, learnings batch): structure and guards only. Nothing is moved
 * out of the apk and {@link #ENABLED} is false, so the app behaves exactly as it
 * does today. What this batch does prove is the part that must be right before any
 * page ever travels this way: the compatibility rule, the two-try limit, the boot
 * timeout, and a recorded reason for every fallback.
 *
 * Key names match the Nova shell so the two projects can be read side by side:
 *   nvOtaArt  the bundle artifact on the device (file name, empty = none)
 *   nvOtaBase the app version the bundle was built for
 *   nvOtaMin  the oldest app version allowed to use it
 *   nvOtaVer  the bundle's own content version
 *   nvOtaTry  failed tries recorded for this artifact
 *   nvOtaWhy  the reason for the last decision, so a wrong one is visible on the phone
 */
final class OtaShell {
    private static final String TAG = "AWOta";
    private static final String PREF = "awrad_ota";

    /** False in this batch: no page is ever served from a bundle yet. */
    static final boolean ENABLED = false;

    private OtaShell() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, 0);
    }

    /** The app's own versionCode, or 0 when the package manager cannot say. */
    private static long appVersionCode(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
        } catch (Throwable e) {
            return 0;
        }
    }

    /**
     * Reads the stored state, applies the rules, records the reason and logs one line.
     * Returns the verdict from {@link OtaRules} ("bundle" or "bundled:why").
     */
    static String check(Context c) {
        SharedPreferences p = sp(c);
        String art = p.getString("nvOtaArt", "");
        long base = p.getLong("nvOtaBase", 0);
        long minNative = p.getLong("nvOtaMin", 0);
        int tries = p.getInt("nvOtaTry", 0);
        long ver = p.getLong("nvOtaVer", 0);
        long app = appVersionCode(c);
        String verdict = OtaRules.decide(art != null && art.length() > 0, base, minNative, tries, app);
        if (!ENABLED && OtaRules.usable(verdict)) {
            // The guards passed but the shell is off in this batch: say so instead of
            // silently pretending the bundle was used.
            verdict = "bundled:disabled";
        }
        p.edit().putString("nvOtaWhy", OtaRules.why(verdict)).apply();
        Log.i(TAG, "why=" + OtaRules.why(verdict) + " art=" + (art == null || art.length() == 0 ? "none" : art)
                + " base=" + base + " min=" + minNative + " ver=" + ver + " tries=" + tries
                + " app=" + app + " enabled=" + ENABLED);
        return verdict;
    }

    /** True only when the shell is on and the rules allow the bundle. Counts the try. */
    static boolean useBundle(Context c) {
        if (!ENABLED) {
            return false;
        }
        String verdict = check(c);
        if (!OtaRules.usable(verdict)) {
            return false;
        }
        SharedPreferences p = sp(c);
        p.edit().putInt("nvOtaTry", p.getInt("nvOtaTry", 0) + 1).apply();
        return true;
    }

    /** The fallback path: the bundled pages win, and the reason is kept. */
    static void drop(Context c, String why) {
        sp(c).edit().putString("nvOtaWhy", why == null ? "dropped" : why).apply();
        Log.i(TAG, "fallback to the bundled pages: " + why);
    }

    /** One line for a diagnostics screen or a bug report. */
    static String state(Context c) {
        SharedPreferences p = sp(c);
        return "enabled=" + ENABLED
                + " art=" + p.getString("nvOtaArt", "none")
                + " base=" + p.getLong("nvOtaBase", 0)
                + " min=" + p.getLong("nvOtaMin", 0)
                + " ver=" + p.getLong("nvOtaVer", 0)
                + " tries=" + p.getInt("nvOtaTry", 0)
                + " why=" + p.getString("nvOtaWhy", "none");
    }
}
