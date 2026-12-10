package com.fathyoman.awrad;

/**
 * Runs on a laptop and in CI (build.sh): proves the OTA shell's guards without an
 * emulator, so a rule cannot regress quietly. Plain Java, no Android, no JUnit:
 * build.sh compiles OtaRules.java + this file with javac and runs it.
 *
 * Every line it prints is a rule being checked; the first wrong one throws and
 * fails the build.
 */
public final class OtaRulesTest {
    private OtaRulesTest() {
    }

    private static int checks = 0;

    private static void eq(String label, String want, String got) {
        checks++;
        if (!want.equals(got)) {
            throw new IllegalStateException(label + ": want " + want + " got " + got);
        }
        System.out.println("ok   " + label + " -> " + got);
    }

    public static void main(String[] args) {
        long app = 1385;
        long minNative = 1300;
        long base = 1400;

        eq("no bundle on the device", "bundled:absent",
                OtaRules.decide(false, base, minNative, 0, app));
        eq("bundle for this app", "bundle",
                OtaRules.decide(true, base, minNative, 0, app));
        eq("app exactly at minNative", "bundle",
                OtaRules.decide(true, base, minNative, 0, minNative));
        eq("app exactly at base", "bundle",
                OtaRules.decide(true, base, minNative, 0, base));
        eq("app older than minNative", "bundled:native",
                OtaRules.decide(true, base, minNative, 0, minNative - 1));
        eq("app newer than base (bundle is for an older app)", "bundled:base",
                OtaRules.decide(true, base, minNative, 0, base + 1));
        eq("one failed try is still allowed", "bundle",
                OtaRules.decide(true, base, minNative, 1, app));
        eq("two failed tries drop it", "bundled:tries",
                OtaRules.decide(true, base, minNative, OtaRules.MAX_TRIES, app));
        eq("absent beats every other rule", "bundled:absent",
                OtaRules.decide(false, 0, 0, 99, 0));

        checks++;
        if (!OtaRules.usable("bundle") || OtaRules.usable("bundled:base")) {
            throw new IllegalStateException("usable() disagrees with decide()");
        }
        System.out.println("ok   usable() only for the bundle verdict");

        eq("why(bundle)", "ok", OtaRules.why("bundle"));
        eq("why(bundled:base)", "base", OtaRules.why("bundled:base"));
        eq("why(null)", "null", OtaRules.why(null));

        checks++;
        if (OtaRules.BOOT_MS != 7000) {
            throw new IllegalStateException("the boot check must stay 7 seconds, got " + OtaRules.BOOT_MS);
        }
        System.out.println("ok   boot check is 7000 ms");

        System.out.println("OtaRulesTest: " + checks + " checks passed");
    }
}
