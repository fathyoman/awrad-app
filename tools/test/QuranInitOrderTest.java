import com.fathyoman.awrad.Quran;

import java.lang.reflect.Field;

/**
 * 2.04 (Fathy): a Quran call that arrives before Quran.init must not poison the process.
 *
 * The bug it pins down: AwWidgets.Base.onUpdate builds a widget on a broadcast, and the
 * W5Quran gem asks for Quran.position / surahAyat / surahName / ayah from there, while
 * Quran.init had not run yet (AwradApp.onCreate did not call it). loadMeta threw on
 * app.getAssets(), the catch stored an empty JSONObject, and because meta != null after
 * that, the empty one stayed for the rest of the process: surahAyat() answered 0 for all
 * 114 surahs and loadText() sized every surah at 0 ayat, so the whole mushaf read empty
 * until the app was killed.
 *
 * What is checked here: the pre-init calls are safe (no throw, documented fallbacks) and
 * they leave meta / textLoaded / ayat exactly as they were, so the first call after init
 * can still load the real files.
 *
 * Plain Java plus reflection, no Android: compile against the app classes and android.jar,
 * like tools/test_admin_edit.java does.
 *
 *   javac -cp "$ANDROID_HOME/platforms/android-33/android.jar:build/classes" \
 *         -d /tmp/qa tools/test/QuranInitOrderTest.java
 *   java  -cp "$ANDROID_HOME/platforms/android-33/android.jar:build/classes:/tmp/qa" \
 *         QuranInitOrderTest
 *
 * Every failure line names the bug.
 */
public final class QuranInitOrderTest {

    private static int failures = 0;

    private static void ok(String m) {
        System.out.println("ok   " + m);
    }

    private static void bad(String m) {
        System.out.println("FAIL " + m);
        failures++;
    }

    private static void check(String m, boolean cond) {
        if (cond) {
            ok(m);
        } else {
            bad(m);
        }
    }

    private static Object state(String field) throws Exception {
        Field f = Quran.class.getDeclaredField(field);
        f.setAccessible(true);
        return f.get(null);
    }

    public static void main(String[] args) throws Exception {
        // A fresh process: init has not run, so app is null.
        check("app is null before init", state("app") == null);
        check("meta starts null", state("meta") == null);
        check("text starts unloaded", Boolean.FALSE.equals(state("textLoaded")));
        check("ayat starts unbuilt", state("ayat") == null);

        // Exactly what a widget asks for before any screen opened.
        String name = "";
        int ayat = -1;
        String ayah = null;
        boolean threw = false;
        try {
            int s = 18; // the W5Quran fallback surah: Quran.position() needs Extras, so it is not
                        // part of this check; the meta reads below are what poisoned the process
            name = Quran.surahName(s);
            ayat = Quran.surahAyat(s);
            ayah = Quran.ayah(s, 1);
            Quran.surahPlace(s);
            Quran.juzStart(1);
            Quran.juzOf(s, 1);
            Quran.absoluteOf(s, 1);
            Quran.fromAbsolute(1);
        } catch (Throwable t) {
            threw = true;
            bad("a pre-init call threw: " + t);
        }
        check("no pre-init call threw", !threw);

        // The fallbacks the widgets draw with: a placeholder name, zero ayat, empty text.
        check("surahName falls back to the number", name.startsWith("سورة "));
        check("surahAyat answers 0 before init", ayat == 0);
        check("ayah answers empty before init", ayah != null && ayah.length() == 0);

        // The state the old code destroyed, and the reason every surah stayed empty.
        check("meta is still null (not stored empty)", state("meta") == null);
        check("text is still marked unloaded", Boolean.FALSE.equals(state("textLoaded")));
        check("ayat was not built empty", state("ayat") == null);

        // A second round must behave the same: the guard is not a one-shot.
        try {
            Quran.surahName(2);
            Quran.ayah(2, 1);
            Quran.surahAyat(2);
        } catch (Throwable t) {
            bad("a second pre-init call threw: " + t);
        }
        check("meta still null after a second round", state("meta") == null);
        check("text still unloaded after a second round", Boolean.FALSE.equals(state("textLoaded")));

        System.out.println(failures == 0
                ? "PASS: a call before init leaves the state untouched"
                : "FAILED: " + failures);
        System.exit(failures == 0 ? 0 : 1);
    }
}
