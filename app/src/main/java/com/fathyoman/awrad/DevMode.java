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

    /** PLACEHOLDER: no password works until the real verifier is baked here. */
    static final String VERIFIER = "PLACEHOLDER";
    static final int ROUNDS = 20000;
    /** The verifier created on this phone (Settings > نسخة مطوّر > إنشاء بصمة كلمة السر). */
    private static final String KEY_VERIFIER = "verifier";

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
            DEV_MODE = sp(c).getBoolean("on", false) && !isPlaceholder(c);
            loaded = true;
        }
        return DEV_MODE;
    }

    /** The verifier this install uses: the one he created on the phone, else the baked one. */
    static String verifier(Context c) {
        String v = sp(c).getString(KEY_VERIFIER, "");
        return v != null && v.indexOf('$') > 0 ? v : VERIFIER;
    }

    static boolean isPlaceholder(Context c) {
        return verifier(c).indexOf('$') < 0;
    }

    /**
     * Stores the verifier created on this phone, and does not return until it is on
     * disk. commit(), not apply(): the screen says the password was saved and a kill
     * right after must not lose it (learnings batch, docs/DECISIONS.md). Before this
     * the created password was never stored anywhere, so it could not unlock anything
     * and did not survive a restart.
     */
    static boolean setVerifier(Context c, String v) {
        if (v == null || v.indexOf('$') <= 0) {
            return false;
        }
        boolean ok = sp(c).edit().putString(KEY_VERIFIER, v).commit();
        loaded = false;
        return ok;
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
        String ver = verifier(c);
        int i = ver.indexOf('$');
        if (i < 0 || pw == null || pw.length() == 0) {
            return false;
        }
        String salt = ver.substring(0, i);
        String want = ver.substring(i + 1);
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
        if (isPlaceholder(c)) {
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
