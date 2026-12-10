package com.fathyoman.awrad;

/**
 * The rules that decide whether a downloaded page bundle may be shown instead of
 * the copy inside the apk.
 *
 * Pure Java with no Android imports on purpose: tools/test/OtaRulesTest.java runs
 * this on a laptop and in CI (build.sh compiles it and fails the build when a rule
 * regresses), so the guard is proved by a test and not by hope.
 *
 * The vocabulary matches the Nova shell (nvOta* keys, "base"/"minNative" against
 * the app's own versionCode) so the two projects read the same way.
 *
 * Batch scope: structure and guards only. Nothing is moved out of the apk and
 * OtaShell.ENABLED stays false, so today every call ends in "bundled:...".
 */
final class OtaRules {
    private OtaRules() {
    }

    /** Two tries at most: a bundle that fails twice is dropped and the apk copy wins. */
    static final int MAX_TRIES = 2;

    /** How long the shell waits for the page to come up before it falls back. */
    static final long BOOT_MS = 7000;

    /** The verdict when the bundle may be used. */
    static final String BUNDLE = "bundle";

    /**
     * @param present       a bundle artifact is on the device
     * @param base          the app version the bundle was built for (it must not be newer than the app)
     * @param minNative     the oldest app version that may use it
     * @param tries         failed tries already recorded for this artifact
     * @param appVersionCode the versionCode the app is running as
     * @return "bundle" when the bundle may be used, else "bundled:<why>"
     */
    static String decide(boolean present, long base, long minNative, int tries, long appVersionCode) {
        if (!present) {
            return "bundled:absent";
        }
        if (tries >= MAX_TRIES) {
            return "bundled:tries";
        }
        if (appVersionCode < minNative) {
            return "bundled:native";
        }
        if (appVersionCode > base) {
            return "bundled:base";
        }
        return BUNDLE;
    }

    static boolean usable(String verdict) {
        return BUNDLE.equals(verdict);
    }

    /** "bundled:base" -> "base"; "bundle" -> "ok"; null -> "null". */
    static String why(String verdict) {
        if (verdict == null) {
            return "null";
        }
        int i = verdict.indexOf(':');
        return i < 0 ? "ok" : verdict.substring(i + 1);
    }
}
