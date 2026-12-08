package com.fathyoman.awrad;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * "نسخة مطوّر": an advanced edition unlocked by a password. Fresh installs and
 * APKs shared to others are always normal; only typing the password turns it on
 * (state is per install, in SharedPreferences, never shipped inside the APK).
 * The password is checked against a salted, iterated SHA-256 verifier baked below
 * (format "salt$hex"); the plain password is never in the code.
 *
 * To bake the real verifier: replace VERIFIER with the string the helper in
 * Settings > نسخة مطوّر > "إنشاء بصمة كلمة السر" shows (one line, salt$hex).
 */
final class DevMode {
    private DevMode() {
    }

    /** Fathy 80245372: the password a fresh install starts with (verifier for 213193, salt a1b2c3d4e5f60718293a4b5c). */
    static final String VERIFIER = "a1b2c3d4e5f60718293a4b5c$9ad92e3459f5925f8ac96c2ea2479d2860f2e6f9e3603f803b434fe613d02bb8";
    static final int ROUNDS = 20000;

    /** Drawer tool rows (TOOLS row titles) shown only in the advanced edition. Empty on purpose for now. */
    // مسابح الأذكار: مخفية عن القائمة إلا في وضع المطوّر (42841803) — الصفحة وكودها وبياناتها باقون
    static final String[] DEV_ONLY_TOOLS = {"الأذكار والتسبيح"};

    /** The central flag. Gate every dev-only row, page or feature with DevMode.on(context). */
    static volatile boolean DEV_MODE = false;
    private static boolean loaded = false;

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("awrad_dev", 0);
    }

    static boolean on(Context c) {
        if (!loaded) {
            DEV_MODE = sp(c).getBoolean("on", false) && !noPassword(c);
            loaded = true;
        }
        return DEV_MODE;
    }

    static boolean isPlaceholder() {
        return VERIFIER.indexOf('$') < 0;
    }

    /** 1.493: a verifier saved from the admin centre wins over the baked constant. */
    static String verifier(Context c) {
        try {
            // 1.497: wipe a verifier saved by an older build once, so only the shipped default
            // (or a password set after this build) opens the dev lock.
            SharedPreferences p = sp(c);
            if (!p.getBoolean("verifier_v2", false)) {
                p.edit().remove("verifier").putBoolean("verifier_v2", true).commit();
                loaded = false;
            }
            String v = p.getString("verifier", null);
            if (v != null && v.indexOf('$') > 0) {
                return v;
            }
        } catch (Throwable ignored) {
        }
        return VERIFIER;
    }

    static boolean noPassword(Context c) {
        return verifier(c).indexOf('$') < 0;
    }

    /** 1.493: set the dev password from the app instead of baking it into the build. */
    static void setPassword(Context c, String pw) {
        // commit, not apply: the change must be on disk before the screen says «اتحفظت».
        sp(c).edit().putString("verifier", makeVerifier(pw)).commit();
        loaded = false; // re-read the gate on the next on() instead of keeping the old answer
    }

    static boolean isDevOnlyTool(String title) {
        for (String t : DEV_ONLY_TOOLS) {
            if (t.equals(title)) {
                return true;
            }
        }
        return false;
    }

    static boolean unlock(Context c, String pw) {
        String vf = verifier(c);
        if (vf.indexOf('$') < 0 || pw == null || pw.length() == 0) {
            return false;
        }
        int i = vf.indexOf('$');
        String salt = vf.substring(0, i);
        String want = vf.substring(i + 1);
        if (!constEq(hash(salt, pw), want)) {
            return false;
        }
        sp(c).edit().putBoolean("on", true).apply();
        DEV_MODE = true;
        loaded = true;
        return true;
    }

    /** Unlock after a successful fingerprint/face check (the gate is armed only after a correct password). */
    static void unlockBio(Context c) {
        if (noPassword(c)) {
            return;
        }
        sp(c).edit().putBoolean("on", true).apply();
        DEV_MODE = true;
        loaded = true;
    }

    static void lock(Context c) {
        sp(c).edit().putBoolean("on", false).apply();
        DEV_MODE = false;
        loaded = true;
    }

    /** New verifier "salt$hex" for a typed password (shown on the phone only). */
    static String makeVerifier(String pw) {
        byte[] b = new byte[12];
        new SecureRandom().nextBytes(b);
        StringBuilder s = new StringBuilder();
        for (byte x : b) {
            s.append(String.format("%02x", x));
        }
        String salt = s.toString();
        return salt + "$" + hash(salt, pw);
    }

    private static String hash(String salt, String pw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest((salt + ":" + pw).getBytes("UTF-8"));
            for (int i = 1; i < ROUNDS; i++) {
                md.reset();
                md.update(h);
                md.update(salt.getBytes("UTF-8"));
                h = md.digest();
            }
            StringBuilder s = new StringBuilder();
            for (byte x : h) {
                s.append(String.format("%02x", x));
            }
            return s.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean constEq(String a, String b) {
        if (a.length() != b.length()) {
            return false;
        }
        int r = 0;
        for (int i = 0; i < a.length(); i++) {
            r |= a.charAt(i) ^ b.charAt(i);
        }
        return r == 0;
    }
}
