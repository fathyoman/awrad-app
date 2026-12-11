package com.fathyoman.awrad;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * القرآن الكريم (feature-list section 8): the full mushaf, offline, from
 * bundled assets. Text is Tanzil's Uthmani quran-uthmani.txt (CC BY 3.0),
 * verified 114 surahs / 6236 ayat (sha256 recorded in MASTER.md); tafsir is
 * التفسير الميسّر (King Fahd Complex, freely distributed), verified 1:1 with
 * the same 6236 ayat. Nothing here is typed by hand: everything is parsed
 * programmatically from those two files at build time.
 *
 * Assets: quran/quran.txt.gz ("s|a|text" lines), quran/tafsir.txt.gz
 * ("s|a|text" lines), quran/meta.json (surah names + counts + juz starts).
 * Tafsir is split into per-surah cache files on first use so reading one
 * surah never holds the whole book in memory.
 */
public final class Quran {

    public static final int AYAT_TOTAL = 6236;
    public static final int SURAHS = 114;
    public static final int JUZS = 30;

    private static Context app;
    private static JSONObject meta;                 // parsed meta.json
    private static String[][] ayat;                 // [surah-1][ayah-1] -> text
    private static boolean textLoaded;

    private Quran() {
    }

    public static void init(Context c) {
        app = c.getApplicationContext();
    }

    // ------------------------------------------------------------- meta

    private static synchronized void loadMeta() {
        if (meta != null) {
            return;
        }
        /* 2.04 (Fathy): a widget reaches the surah list before any screen opened.
           AwWidgets.Base.onUpdate runs on a broadcast and calls build(), and W5Quran asks for
           Quran.position / surahAyat / surahName / ayah from there, while Quran.init has not
           been called yet. That call threw on app.getAssets(), the catch below stored an empty
           meta, and meta != null then made the empty one permanent for the rest of the process:
           surahAyat() answered 0 for all 114 surahs and loadText() built 114 empty arrays, so
           every surah read empty until the app was killed. Without a Context there is nothing
           to read yet, so leave meta null and let the first call after init load it. */
        if (app == null) {
            return;
        }
        try {
            InputStream in = app.getAssets().open("quran/meta.json");
            meta = new JSONObject(readAll(in));
        } catch (Exception e) {
            meta = new JSONObject();
        }
    }

    /** The surahs array, or null when the meta is not readable yet (no Context, no assets). */
    private static JSONArray surahs() {
        loadMeta();
        return meta == null ? null : meta.optJSONArray("surahs");
    }

    public static String surahName(int surah) {
        JSONArray s = surahs();
        JSONObject o = s == null ? null : s.optJSONObject(surah - 1);
        return o == null ? ("سورة " + surah) : o.optString("name");
    }

    public static int surahAyat(int surah) {
        JSONArray s = surahs();
        JSONObject o = s == null ? null : s.optJSONObject(surah - 1);
        return o == null ? 0 : o.optInt("ayat");
    }

    /** "مكية" or "مدنية". */
    public static String surahPlace(int surah) {
        JSONArray s = surahs();
        JSONObject o = s == null ? null : s.optJSONObject(surah - 1);
        if (o == null) {
            return "";
        }
        return "makkah".equals(o.optString("place")) ? "مكية" : "مدنية";
    }

    /** [surah, ayah] where the given juz (1..30) starts. */
    public static int[] juzStart(int juz) {
        loadMeta();
        JSONArray j = meta == null ? null : meta.optJSONArray("juz");
        JSONArray one = j == null ? null : j.optJSONArray(juz - 1);
        if (one == null) {
            return new int[]{1, 1};
        }
        return new int[]{one.optInt(0), one.optInt(1)};
    }

    /** The juz containing (surah, ayah). */
    public static int juzOf(int surah, int ayah) {
        int out = 1;
        for (int j = 1; j <= JUZS; j++) {
            int[] st = juzStart(j);
            if (surah > st[0] || (surah == st[0] && ayah >= st[1])) {
                out = j;
            } else {
                break;
            }
        }
        return out;
    }

    /** Absolute ayah number (1..6236) across the whole mushaf, for plans. */
    public static int absoluteOf(int surah, int ayah) {
        int n = 0;
        for (int s = 1; s < surah; s++) {
            n += surahAyat(s);
        }
        return n + ayah;
    }

    /** [surah, ayah] for an absolute ayah number. */
    public static int[] fromAbsolute(int absolute) {
        int n = Math.max(1, Math.min(absolute, AYAT_TOTAL));
        for (int s = 1; s <= SURAHS; s++) {
            int c = surahAyat(s);
            if (n <= c) {
                return new int[]{s, n};
            }
            n -= c;
        }
        return new int[]{114, 6};
    }

    // ------------------------------------------------------------- text

    private static synchronized void loadText() {
        if (textLoaded) {
            return;
        }
        /* 2.04 (Fathy): the same guard as loadMeta, for the same reason. Building the arrays
           before the meta can be read sizes every surah at 0 ayat, so not one line of the text
           file is stored, and textLoaded then keeps that empty mushaf for the rest of the
           process even after Quran.init arrives. Leaving textLoaded false lets the next call
           after init load the real text. */
        if (app == null) {
            return;
        }
        loadMeta();
        if (meta == null) {
            return;
        }
        ayat = new String[SURAHS][];
        for (int s = 1; s <= SURAHS; s++) {
            ayat[s - 1] = new String[surahAyat(s)];
        }
        try {
            InputStream raw = app.getAssets().open("quran/quran.txt.gz");
            BufferedReader r = new BufferedReader(new InputStreamReader(
                    new GZIPInputStream(raw), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                int p1 = line.indexOf('|');
                int p2 = line.indexOf('|', p1 + 1);
                if (p1 < 0 || p2 < 0) {
                    continue;
                }
                int s = Integer.parseInt(line.substring(0, p1));
                int a = Integer.parseInt(line.substring(p1 + 1, p2));
                String text = line.substring(p2 + 1);
                if (s >= 1 && s <= SURAHS && a >= 1 && a <= ayat[s - 1].length) {
                    ayat[s - 1][a - 1] = text;
                }
            }
            r.close();
        } catch (Exception e) {
            Data.log("quran text load failed: " + e);
        }
        textLoaded = true;
    }

    public static String ayah(int surah, int a) {
        loadText();
        if (ayat == null || surah < 1 || surah > SURAHS || ayat[surah - 1] == null
                || a < 1 || a > ayat[surah - 1].length) {
            return "";
        }
        String t = ayat[surah - 1][a - 1];
        return t == null ? "" : t;
    }

    /** Basmala handling: for surahs other than 1 and 9 the basmala opens the page. */
    public static boolean hasBasmala(int surah) {
        return surah != 1 && surah != 9;
    }

    // ------------------------------------------------------------- tafsir

    private static File tafsirDir() {
        File d = new File(app.getFilesDir(), "tafsir");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    /** Inflates the bundled tafsir once and splits it into per-surah cache files. */
    private static synchronized void splitTafsir() {
        File marker = new File(tafsirDir(), "done");
        if (marker.exists()) {
            return;
        }
        try {
            Map<Integer, StringBuilder> bySurah = new LinkedHashMap<Integer, StringBuilder>();
            InputStream raw = app.getAssets().open("quran/tafsir.txt.gz");
            BufferedReader r = new BufferedReader(new InputStreamReader(
                    new GZIPInputStream(raw), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                int p1 = line.indexOf('|');
                if (p1 < 0) {
                    continue;
                }
                int s = Integer.parseInt(line.substring(0, p1));
                StringBuilder b = bySurah.get(s);
                if (b == null) {
                    b = new StringBuilder();
                    bySurah.put(s, b);
                }
                b.append(line, p1 + 1, line.length()).append('\n');
            }
            r.close();
            for (Map.Entry<Integer, StringBuilder> e : bySurah.entrySet()) {
                FileOutputStream out = new FileOutputStream(new File(tafsirDir(), e.getKey() + ".txt"));
                out.write(e.getValue().toString().getBytes("UTF-8"));
                out.close();
            }
            new FileOutputStream(marker).close();
        } catch (Exception e) {
            Data.log("tafsir split failed: " + e);
        }
    }

    /** Tafsir of one ayah, "" when unavailable. */
    public static String tafsir(int surah, int ayah) {
        splitTafsir();
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(
                    new FileInputStream(new File(tafsirDir(), surah + ".txt")), "UTF-8"));
            String line;
            String want = ayah + "|";
            while ((line = r.readLine()) != null) {
                if (line.startsWith(want)) {
                    r.close();
                    return line.substring(want.length());
                }
            }
            r.close();
        } catch (Exception ignored) {
        }
        return "";
    }

    // ------------------------------------------------------------- search

    /** Strips harakat, tatweel and waqf marks; unifies alef/hamza/taa forms. */
    public static String normalize(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x064B && c <= 0x065F) {
                continue; // harakat
            }
            if (c == 0x0670 || c == 0x0640) {
                continue; // superscript alef, tatweel
            }
            if (c >= 0x06D6 && c <= 0x06ED) {
                continue; // waqf marks
            }
            switch (c) {
                case 0x0623: case 0x0625: case 0x0671: case 0x0672: case 0x0673:
                    c = 0x0627; // alef forms -> alef
                    break;
                case 0x0629: case 0x06C3:
                    c = 0x0647; // taa marbuta -> haa
                    break;
                case 0x0649: case 0x06CC:
                    c = 0x064A; // alef maqsura -> yaa
                    break;
                case 0x0624:
                    c = 0x0648; // waw hamza -> waw
                    break;
                case 0x0626:
                    c = 0x064A; // yaa hamza -> yaa
                    break;
                default:
                    break;
            }
            b.append(c);
        }
        return b.toString();
    }

    public static class Hit {
        public int surah;
        public int ayah;
        public String text;
    }

    /** Finds ayat whose normalized text contains the normalized query. */
    public static List<Hit> search(String query, int max) {
        loadText();
        List<Hit> out = new ArrayList<Hit>();
        if (ayat == null) {
            return out; // text not readable yet (no Context): an empty result, not a crash
        }
        String q = normalize(query).trim();
        if (q.length() < 2) {
            return out;
        }
        for (int s = 1; s <= SURAHS && out.size() < max; s++) {
            int n = ayat[s - 1].length;
            for (int a = 1; a <= n; a++) {
                String t = ayat[s - 1][a - 1];
                if (t != null && normalize(t).contains(q)) {
                    Hit h = new Hit();
                    h.surah = s;
                    h.ayah = a;
                    h.text = t;
                    out.add(h);
                    if (out.size() >= max) {
                        break;
                    }
                }
            }
        }
        return out;
    }

    /** Ayat with strongly overlapping vocabulary (المتشابهات). */
    public static List<Hit> similar(int surah, int ayah, int max) {
        loadText();
        List<Hit> out = new ArrayList<Hit>();
        if (ayat == null) {
            return out; // text not readable yet (no Context): an empty result, not a crash
        }
        String base = normalize(ayah(surah, ayah));
        HashSet<String> words = new HashSet<String>();
        for (String w : base.split("\\s+")) {
            if (w.length() >= 2) {
                words.add(w);
            }
        }
        if (words.size() < 3) {
            return out;
        }
        for (int s = 1; s <= SURAHS && out.size() < max; s++) {
            int n = ayat[s - 1].length;
            for (int a = 1; a <= n; a++) {
                if (s == surah && a == ayah) {
                    continue;
                }
                String t = ayat[s - 1][a - 1];
                if (t == null) {
                    continue;
                }
                String[] ws = normalize(t).split("\\s+");
                int shared = 0;
                for (String w : ws) {
                    if (words.contains(w)) {
                        shared++;
                    }
                }
                double ratio = (double) shared / Math.max(words.size(), ws.length);
                if (ratio >= 0.6 && shared >= 3) {
                    Hit h = new Hit();
                    h.surah = s;
                    h.ayah = a;
                    h.text = t;
                    out.add(h);
                    if (out.size() >= max) {
                        break;
                    }
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------- personal state

    private static String key(int surah, int ayah) {
        return surah + ":" + ayah;
    }

    public static void savePosition(int surah, int ayah) {
        try {
            JSONObject o = new JSONObject();
            o.put("s", surah);
            o.put("a", ayah);
            o.put("at", System.currentTimeMillis());
            Extras.writeObj("quran_pos", o);
        } catch (Exception ignored) {
        }
    }

    /** [surah, ayah] of the last reading position, or null. */
    public static int[] position() {
        JSONObject o = Extras.readObj("quran_pos");
        int s = o.optInt("s");
        int a = o.optInt("a");
        if (s < 1) {
            return null;
        }
        return new int[]{s, Math.max(1, a)};
    }

    public static String note(int surah, int ayah) {
        return Extras.readObj("quran_notes").optString(key(surah, ayah));
    }

    public static void setNote(int surah, int ayah, String text) {
        try {
            JSONObject o = Extras.readObj("quran_notes");
            if (text == null || text.trim().length() == 0) {
                o.remove(key(surah, ayah));
            } else {
                o.put(key(surah, ayah), text.trim());
            }
            Extras.writeObj("quran_notes", o);
        } catch (Exception ignored) {
        }
    }

    public static boolean marked(int surah, int ayah) {
        JSONArray arr = marks();
        String k = key(surah, ayah);
        for (int i = 0; i < arr.length(); i++) {
            if (arr.optString(i).equals(k)) {
                return true;
            }
        }
        return false;
    }

    public static void toggleMark(int surah, int ayah) {
        JSONArray arr = marks();
        JSONArray out = new JSONArray();
        String k = key(surah, ayah);
        boolean found = false;
        for (int i = 0; i < arr.length(); i++) {
            String v = arr.optString(i);
            if (v.equals(k)) {
                found = true;
            } else {
                out.put(v);
            }
        }
        if (!found) {
            out.put(k);
        }
        Extras.writeRaw("quran_marks", out.toString());
    }

    public static JSONArray marks() {
        try {
            return new JSONArray(Extras.readRaw("quran_marks", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    // ------------------------------------------------------------- khatma plan

    /** Plan: target days from plan start; progress rides on the reading position. */
    public static void setKhatmaPlan(int days, long startMillis) {
        try {
            JSONObject o = new JSONObject();
            o.put("days", days);
            o.put("start", startMillis);
            Extras.writeObj("quran_khatma", o);
        } catch (Exception ignored) {
        }
    }

    public static JSONObject khatmaPlan() {
        return Extras.readObj("quran_khatma");
    }

    /** Ayat per day needed to finish in the plan's days, from the current position. */
    public static int khatmaDaily() {
        JSONObject o = khatmaPlan();
        int days = o.optInt("days");
        if (days < 1) {
            return 0;
        }
        long start = o.optLong("start", System.currentTimeMillis());
        int dayIndex = (int) ((System.currentTimeMillis() - start) / 86_400_000L);
        int remaining = Math.max(1, days - Math.max(0, dayIndex));
        int[] pos = position();
        int done = pos == null ? 0 : absoluteOf(pos[0], pos[1]);
        int left = AYAT_TOTAL - done;
        return left <= 0 ? 0 : (int) Math.ceil((double) left / remaining);
    }

    // ------------------------------------------------------------- hifz

    /** Memorized ranges as JSON array of {s, a1, a2, at}. */
    public static JSONArray hifzRanges() {
        try {
            return new JSONArray(Extras.readRaw("quran_hifz", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    public static void addHifz(int surah, int a1, int a2) {
        try {
            JSONArray arr = hifzRanges();
            JSONObject o = new JSONObject();
            o.put("s", surah);
            o.put("a1", Math.min(a1, a2));
            o.put("a2", Math.max(a1, a2));
            o.put("at", System.currentTimeMillis());
            arr.put(o);
            Extras.writeRaw("quran_hifz", arr.toString());
        } catch (Exception ignored) {
        }
    }

    public static void removeHifz(int index) {
        try {
            JSONArray arr = hifzRanges();
            JSONArray out = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                if (i != index) {
                    out.put(arr.get(i));
                }
            }
            Extras.writeRaw("quran_hifz", out.toString());
        } catch (Exception ignored) {
        }
    }

    /** Count of memorized ayat across all ranges. */
    public static int hifzCount() {
        JSONArray arr = hifzRanges();
        int n = 0;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) {
                n += o.optInt("a2") - o.optInt("a1") + 1;
            }
        }
        return n;
    }

    /** Stamps a review of range index now (مراجعة المحفوظ). */
    public static void reviewedHifz(int index) {
        try {
            JSONArray arr = hifzRanges();
            JSONObject o = arr.optJSONObject(index);
            if (o != null) {
                o.put("reviewed", System.currentTimeMillis());
                Extras.writeRaw("quran_hifz", arr.toString());
            }
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------- helpers

    private static String readAll(InputStream in) throws Exception {
        StringBuilder b = new StringBuilder();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        String line;
        while ((line = r.readLine()) != null) {
            b.append(line).append('\n');
        }
        r.close();
        return b.toString();
    }

    /** Related awrad pages for an ayah: keyword match over page labels. */
    public static List<String> relatedPages(int surah, int ayah) {
        List<String> out = new ArrayList<String>();
        String[] words = normalize(ayah(surah, ayah)).split("\\s+");
        List<String> distinctive = new ArrayList<String>();
        for (String w : words) {
            if (w.length() >= 4 && !distinctive.contains(w)) {
                distinctive.add(w);
            }
            if (distinctive.size() >= 3) {
                break;
            }
        }
        if (distinctive.isEmpty()) {
            return out;
        }
        try {
            JSONArray ids = Data.pageIds();
            for (int i = 0; i < ids.length() && out.size() < 5; i++) {
                String id = ids.optString(i);
                if (id.length() == 0 || Data.isDeletedPage(id)) {
                    continue;
                }
                String label = normalize(Data.pageLabel(id));
                for (String w : distinctive) {
                    if (label.contains(w)) {
                        out.add(id);
                        break;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }
}
