package com.fathyoman.awrad;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Self-update over GitHub Actions artifacts of the private repo, the same model the
 * Nova app uses: the admin pastes a read-only token once, the app asks the Actions API
 * for the newest non-expired artifact, and only offers an update when that run differs
 * from the last one it installed.
 *
 *   Awrad-apk                     full app build
 *   Awrad-content-v<N>-b<base>    content-only pack (texts, images, audio)
 *
 * 2.01 (Fathy 81926932 + 81942485): versionCode بقى من version.txt (2.00 = 2000) مش من رقم التشغيل،
 * فكل حساب كان بيعتمد على run + 1010 أو versionCode - 1010 بقى غلط. رقم التشغيل بيتقرا من
 * apk.json المنشور (packBase)، ومقارنة النسخ بقت على versionCode اللي في apk.json نفسه.
 */
public final class Update {

    public static final String OWNER = "fathyoman";
    public static final String REPO = "awrad-app";
    private static final String API = "https://api.github.com/repos/" + OWNER + "/" + REPO;
    private static final String APK_NAME = "Awrad-apk";
    private static final String CONTENT_PREFIX = "Awrad-content-v";

    public static class Artifact {
        public long id;
        public String name = "";
        public long runId;
        /** Workflow run_number of the producing run (0 = unknown). من 2.00 رقم النسخة من version.txt
         *  مش runNumber + 1010، فالأساس بيتقرا من apk.json (Update.packBase). */
        public int runNumber;
        public long sizeBytes;
        public String createdAt = "";
        public String runUrl = "";
        public int version;
        public int base;
        /** Builds this content artifact has a pack for; codeFor = those where code also changed. */
        public java.util.ArrayList<Integer> bases = new java.util.ArrayList<Integer>();
        public java.util.HashSet<Integer> codeFor = new java.util.HashSet<Integer>();
    }

    public interface Artifacts {
        void done(List<Artifact> list, String error);
    }

    public interface FileResult {
        void done(File file, String error);
    }

    private Update() {
    }

    // ------------------------------------------------------------- token

    /** Read token lives in awrad_pubkey (excluded from every backup); the old "awrad" copy is moved once. */
    public static String token(Context c) {
        android.content.SharedPreferences sec = c.getSharedPreferences("awrad_pubkey", Context.MODE_PRIVATE);
        android.content.SharedPreferences old = c.getSharedPreferences("awrad", Context.MODE_PRIVATE);
        String o = old.getString("ghToken", "");
        if (o.length() > 0) {
            if (sec.getString("ghToken", "").length() == 0) {
                sec.edit().putString("ghToken", o).commit();
            }
            old.edit().remove("ghToken").commit();
        }
        return sec.getString("ghToken", "");
    }

    public static void setToken(Context c, String t) {
        c.getSharedPreferences("awrad", Context.MODE_PRIVATE).edit().remove("ghToken").apply();
        c.getSharedPreferences("awrad_pubkey", Context.MODE_PRIVATE).edit().putString("ghToken", t.trim()).apply();
    }

    /** apk.json المنشور آخر مرة اتقرأ في فحص خلفي (versionCode + run). */
    private static volatile JSONObject pubInfo = null;

    public static long seenRun(Context c) {
        return c.getSharedPreferences("awrad", Context.MODE_PRIVATE).getLong("seenRun", 0);
    }

    /** versionCode inside the APK that was last offered by the update row, or 0. */
    public static int offeredVersionCode(Context c) {
        return c.getSharedPreferences("awrad", Context.MODE_PRIVATE).getInt("offeredVersionCode", 0);
    }

    public static void setOfferedVersionCode(Context c, int vc) {
        c.getSharedPreferences("awrad", Context.MODE_PRIVATE).edit()
                .putInt("offeredVersionCode", vc).apply();
    }

    /** versionCode written inside a downloaded APK file, read without installing it. 0 = unknown. */
    public static int archiveVersionCode(Context c, java.io.File apk) {
        try {
            android.content.pm.PackageInfo pi = c.getPackageManager()
                    .getPackageArchiveInfo(apk.getAbsolutePath(), 0);
            return pi == null ? 0 : pi.versionCode;
        } catch (Throwable t) {
            return 0;
        }
    }

    public static void setSeenRun(Context c, long runId) {
        c.getSharedPreferences("awrad", Context.MODE_PRIVATE).edit().putLong("seenRun", runId).apply();
    }

    public static int currentVersionCode(Context a) {
        try {
            return a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    public static String currentVersionName(Activity a) {
        try {
            return a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    // ------------------------------------------------------------- artifacts

    /** Synchronous artifact list (network): used by the UI path and the background job. */
    public static List<Artifact> fetch(String t) throws Exception {
        List<Artifact> out = new ArrayList<>();
        String body = get(API + "/actions/artifacts?per_page=100", t);
                    JSONArray arr = new JSONObject(body).optJSONArray("artifacts");
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.optJSONObject(i);
                            if (o == null || o.optBoolean("expired", false)) {
                                continue;
                            }
                            Artifact a = new Artifact();
                            a.id = o.optLong("id");
                            a.name = o.optString("name", "");
                            a.sizeBytes = o.optLong("size_in_bytes");
                            a.createdAt = o.optString("created_at", "");
                            JSONObject run = o.optJSONObject("workflow_run");
                            if (run != null) {
                                a.runId = run.optLong("id");
                                a.runUrl = run.optString("html_url", "");
                            }
                            parseName(a);
                            out.add(a);
                        }
                    }
                    Collections.sort(out, new Comparator<Artifact>() {
                        @Override
                        public int compare(Artifact x, Artifact y) {
                            return y.createdAt.compareTo(x.createdAt);
                        }
                    });
                    // 2.01 (Fathy 81926932 + 81942485): apk.json المنشور مرة واحدة في نفس الفحص
                    // الخلفي، وبعدها packBase وapkNewer بيقروا منه بلا شبكة.
                    try {
                        JSONObject info = UpdatePub.fetchInfo(null);
                        if (info != null) {
                            pubInfo = info;
                        }
                    } catch (Throwable ignored) {
                    }
                    Artifact newest = newestApk(out);
                    if (newest != null && newest.runId > 0) {
                        try {
                            newest.runNumber = new JSONObject(
                                    get(API + "/actions/runs/" + newest.runId, t)).optInt("run_number", 0);
                        } catch (Exception ignored) {
                        }
                    }
        return out;
    }

    public static void listArtifacts(final Activity activity, final Artifacts cb) {
        final String t = token(activity);
        if (t.length() == 0) {
            cb.done(null, "no-token");
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                List<Artifact> out = new ArrayList<>();
                String error = null;
                try {
                    out = fetch(t);
                } catch (Exception e) {
                    error = e.getClass().getSimpleName() + ": " + e.getMessage();
                }
                final List<Artifact> fo = out;
                final String fe = error;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        cb.done(fo, fe);
                    }
                });
            }
        }).start();
    }

    private static void parseName(Artifact a) {
        if (a.name.startsWith(CONTENT_PREFIX)) {
            String rest = a.name.substring(CONTENT_PREFIX.length());
            int dash = rest.indexOf("-b");
            try {
                a.version = Integer.parseInt(dash > 0 ? rest.substring(0, dash) : rest);
                if (dash > 0) {
                    for (String part : rest.substring(dash + 2).split("_")) {
                        boolean code = part.endsWith("c");
                        int b = Integer.parseInt(code ? part.substring(0, part.length() - 1) : part);
                        a.bases.add(b);
                        if (code) {
                            a.codeFor.add(b);
                        }
                    }
                    if (!a.bases.isEmpty()) {
                        a.base = a.bases.get(0);
                    }
                }
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * True when this APK artifact is newer than the installed build. 2.01 (Fathy 81926932 +
     * 81942485): المقارنة بقت على versionCode اللي في apk.json المنشور، مش على run + 1010 —
     * من 2.00 رقم النسخة 2000 ورقم التشغيل 510، فـ510+1010=1520 < 2000 والتطبيق كان بيقول
     * لأي حد «أنت على آخر نسخة» ومش بيعرضله أي تحديث.
     */
    public static boolean apkNewer(Context a, Artifact apk) {
        if (apk == null) {
            return false;
        }
        int vc = currentVersionCode(a);
        int pub = publishedVersionCode(a);
        if (pub > 0) {
            return pub > vc;
        }
        /* Fix #9: seenRun used to stand for "installed", but it was written before the installer
           screen even opened, so a download that was cancelled or never installed made the row say
           "you are on the latest". What decides now is the versionCode inside the APK that was
           actually offered, against the versionCode the phone really has. seenRun keeps only the
           meaning it can honestly carry: this build was offered once. */
        if (apk.runId == seenRun(a) && offeredVersionCode(a) > 0) {
            return offeredVersionCode(a) > vc;
        }
        if (vc >= 1500) {
            // رقم النسخة مش من رقم التشغيل خلاص: مفيش طرح ينفع، فالمقياس هو آخر تشغيل شافه الجهاز
            return apk.runId != seenRun(a);
        }
        if (apk.runNumber > 0) {
            return apk.runNumber + 1010 > vc;
        }
        return apk.runId != seenRun(a);
    }

    /**
     * 2.01 (Fathy 81926932 + 81942485): رقم التشغيل اللي البناء كتبه جوه الـAPK (assets/buildrun.txt،
     * build.sh بيكتبه). ده الأدق: كل جهاز بياخد رقم تشغيل البناء اللي هو عليه، مش اللي منشور في
     * apk.json. 0 = الملف مش موجود (نسخة 2.00 اتبنت قبل التغيير) أو بناء محلي.
     */
    public static int embeddedRun(Context c) {
        if (c == null) {
            return 0;
        }
        try {
            InputStream in = c.getAssets().open("buildrun.txt");
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[64];
            int n;
            while ((n = in.read(buf)) > 0) {
                o.write(buf, 0, n);
                if (o.size() > 256) {
                    break;
                }
            }
            in.close();
            return Integer.parseInt(new String(o.toByteArray(), "UTF-8").trim());
        } catch (Throwable t) {
            return 0;
        }
    }

    /** رقم النسخة المنشور في apk.json (0 لو مش متاح). */
    public static int publishedVersionCode(Context a) {
        JSONObject info = pubInfo;
        if (info == null && android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            info = UpdatePub.fetchInfo(a);   // شبكة: في الخلفية بس، الشاشة بتقرا من pubInfo
        }
        return info == null ? 0 : info.optInt("versionCode", 0);
    }

    /**
     * رقم تشغيل البناء المركّب = أساس اختيار حزمة المحتوى (pack-b&lt;رقم التشغيل&gt;) ومقارنة
     * الـcodeFor. 2.01 (Fathy 81926932 + 81942485): كان versionCode - 1010، وده صح في 1.x بس.
     * الترتيب: (1) رقم التشغيل المكتوب جوه الـAPK نفسه — الأدق، كل جهاز بيقرا بناءه،
     * (2) بناء قديم (versionCode أقل من 1500) = نفس الطرح القديم، (3) apk.json المنشور لما
     * الملف جوه الـAPK ما يكونش موجود (نسخ 2.00 المبنية قبل التغيير ده)، (4) رقم تشغيل الـartifact.
     */
    public static int packBase(Context c, List<Artifact> list) {
        int mine = embeddedRun(c);
        if (mine > 0) {
            return mine;
        }
        int vc = currentVersionCode(c);
        if (vc > 0 && vc < 1500) {
            return vc - 1010;
        }
        JSONObject info = pubInfo;
        if (info == null && android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            info = UpdatePub.fetchInfo(c);   // شبكة: في الخلفية بس
        }
        int run = info == null ? 0 : info.optInt("run", 0);
        if (run > 0) {
            return run;
        }
        Artifact apk = list == null ? null : newestApk(list);
        return apk == null ? 0 : apk.runNumber;
    }

    // ------------------------------------------------------------- last check status

    public static void recordCheck(Context c, String msg) {
        c.getSharedPreferences("awrad", Context.MODE_PRIVATE).edit()
                .putLong("lastCheckAt", System.currentTimeMillis())
                .putString("lastCheckMsg", msg).apply();
    }

    public static long lastCheckAt(Context c) {
        return c.getSharedPreferences("awrad", Context.MODE_PRIVATE).getLong("lastCheckAt", 0);
    }

    public static String lastCheckText(Context c) {
        long at = lastCheckAt(c);
        if (at == 0) {
            return "آخر فحص: لم يتم بعد";
        }
        return "آخر فحص: " + new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                .format(new java.util.Date(at)) + " - "
                + c.getSharedPreferences("awrad", Context.MODE_PRIVATE).getString("lastCheckMsg", "");
    }

    public static String describe(Context c, List<Artifact> list, int baseRun) {
        Artifact apk = newestApk(list);
        Artifact content = newestContent(list, baseRun);
        if (apkNewer(c, apk)) {
            int pub = publishedVersionCode(c);
            return "نسخة أحدث متاحة (" + (pub > 0 ? pub : apk.runNumber) + ")، أنت على " + currentVersionCode(c);
        }
        if (content != null && content.version > Data.appliedContentVersion()) {
            return "محتوى جديد متاح";
        }
        return "أنت على آخر نسخة (" + currentVersionCode(c) + ")";
    }

    public static boolean dismissed(Context c, String key, long id) {
        return c.getSharedPreferences("awrad", Context.MODE_PRIVATE).getLong("dismissed_" + key, -1) == id;
    }

    public static void dismiss(Context c, String key, long id) {
        c.getSharedPreferences("awrad", Context.MODE_PRIVATE).edit().putLong("dismissed_" + key, id).apply();
    }

    public static Artifact newestApk(List<Artifact> list) {
        for (Artifact a : list) {
            if (a.name.equals(APK_NAME)) {
                return a;
            }
        }
        return null;
    }

    public static Artifact newestContent(List<Artifact> list, int baseRun) {
        Artifact best = null;
        for (Artifact a : list) {
            if (!a.name.startsWith(CONTENT_PREFIX) || !a.bases.contains(baseRun)) {
                continue;
            }
            if (best == null || a.version > best.version) {
                best = a;
            }
        }
        return best;
    }

    // ------------------------------------------------------------- download

    /** Downloads the artifact zip and pulls the first .apk out of it. */
    public static void downloadApk(final Activity activity, final Artifact art, final FileResult cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                File out = null;
                String error = null;
                try {
                    File zip = downloadResumable(activity, API + "/actions/artifacts/" + art.id + "/zip",
                            new File(activity.getCacheDir(), "awrad-artifact-" + art.id + ".zip"), 80);
                    out = new File(activity.getCacheDir(), "awrad-update.apk");
                    if (!extractEntry(zip, out, ".apk", null)) {
                        throw new Exception("BADZIP no apk in artifact");
                    }
                    //noinspection ResultOfMethodCallIgnored
                    zip.delete();
                } catch (Exception e) {
                    error = friendly(e);
                    out = null;
                }
                final File f = out;
                final String fe = error;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        cb.done(f, fe);
                    }
                });
            }
        }).start();
    }

    /** Downloads a content pack artifact and verifies/installs it. */
    public static void downloadContent(final Activity activity, final Artifact art, final FileResult cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                File out = null;
                String error = null;
                try {
                    File zip = downloadResumable(activity, API + "/actions/artifacts/" + art.id + "/zip",
                            new File(activity.getCacheDir(), "awrad-artifact-" + art.id + ".zip"), 80);
                    File tmp = new File(activity.getCacheDir(), "awrad-content.zip");
                    String want = "pack-b" + packBase(activity, null);
                    if (!extractEntry(zip, tmp, null, want)) {
                        throw new Exception("BADZIP no pack for this build in artifact");
                    }
                    //noinspection ResultOfMethodCallIgnored
                    zip.delete();
                    error = Data.applyContentPack(tmp);
                    if (error == null) {
                        Data.setAppliedContentVersion(art.version);
                        Data.setContentBase(currentVersionCode(activity));
                        out = tmp;
                    }
                } catch (Exception e) {
                    error = friendly(e);
                }
                final File f = out;
                final String fe = error;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        cb.done(f, fe);
                    }
                });
            }
        }).start();
    }

    public static void install(Activity activity, File apk) {
        Data.safetyBackup();
        if (Build.VERSION.SDK_INT >= 26 && !activity.getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(activity, "اسمح بتثبيت التطبيقات من هذا المصدر", Toast.LENGTH_LONG).show();
            Intent s = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(s);
            return;
        }
        Uri uri = Uri.parse("content://" + ApkProvider.AUTHORITY + "/" + apk.getName());
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        activity.startActivity(i);
    }

    // ------------------------------------------------------------- http


    // ------------------------------------------------- resumable download

    public interface Progress {
        void update(String text);
    }

    /** Optional listener for download status ("37%", "النت قطع، هكمل..."); called on the UI thread. */
    public static volatile Progress progress;
    public static volatile long dlGot;
    public static volatile long dlTotal;

    private static void say(final Context a, final String text) {
        final Progress p = progress;
        if (p == null) {
            return;
        }
        new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                p.update(text);
            }
        });
    }

    /** Arabic, human wording for a failed download or update. */
    public static String friendly(Exception e) {
        String m = String.valueOf(e.getMessage());
        if (m.startsWith("HTTP 401") || m.startsWith("HTTP 403")) {
            return "التوكن مرفوض أو منتهي. الصق توكن جديد في الإعدادات";
        }
        if (m.startsWith("HTTP 404") || m.startsWith("HTTP 410")) {
            return "النسخة دي اتمسحت من GitHub (انتهت صلاحيتها). اعمل تشيك تاني";
        }
        if (m.startsWith("BADZIP")) {
            return "الملف المحمّل ناقص أو غير صالح. هنحمله من الأول مرة تانية";
        }
        return "النت قطع. اضغط تحديث تاني وهكمل من حيث وقف";
    }

    private static boolean sameApiHost(String url) {
        try {
            return "api.github.com".equalsIgnoreCase(new URL(url).getHost());
        } catch (Exception e) {
            return false;
        }
    }

    /** Opens url following redirects by hand: the token only goes to api.github.com, never to
     *  the blob host the artifact download redirects to. Returns a connection with a status of
     *  200, 206 or 416. */
    private static HttpURLConnection openFollow(String url, String token, long from) throws Exception {
        String cur = url;
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(cur).openConnection();
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "AwradApp");
            c.setRequestProperty("Accept-Encoding", "identity");
            if (sameApiHost(cur)) {
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
                if (token != null && token.length() > 0) {
                    c.setRequestProperty("Authorization", "Bearer " + token);
                }
            }
            if (from > 0) {
                c.setRequestProperty("Range", "bytes=" + from + "-");
            }
            int code = c.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null || loc.length() == 0) {
                    throw new Exception("HTTP " + code + " no location");
                }
                cur = new URL(new URL(cur), loc).toString();
                continue;
            }
            if (code == 200 || code == 206 || code == 416) {
                return c;
            }
            c.disconnect();
            throw new Exception("HTTP " + code);
        }
        throw new Exception("too many redirects");
    }

    /** Downloads to dest keeping a .part file, resuming with HTTP Range and retrying with
     *  backoff. The signed blob URL is re-resolved on every attempt (it expires). */
    public static File downloadResumable(Context act, String apiUrl, File dest, int maxAttempts) throws Exception {
        File part = new File(dest.getPath() + ".part");
        String t = token(act);
        Exception last = null;
        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            try {
                if (attempt > 0) {
                    say(act, "النت قطع... بحاول تاني (محاولة " + (attempt + 1) + ")");
                    Thread.sleep(Math.min(30000L, 2000L << Math.min(attempt - 1, 4)));
                }
                long have = part.exists() ? part.length() : 0;
                HttpURLConnection c = openFollow(apiUrl, t, have);
                int code = c.getResponseCode();
                if (code == 416) {
                    c.disconnect();
                    if (have > 0) {
                        break; // already complete on disk
                    }
                    throw new Exception("HTTP 416");
                }
                long total;
                boolean append;
                if (code == 206) {
                    String cr = c.getHeaderField("Content-Range");
                    total = cr != null && cr.indexOf('/') > 0 ? Long.parseLong(cr.substring(cr.indexOf('/') + 1).trim()) : -1;
                    append = true;
                } else {
                    total = c.getContentLength();
                    append = false;
                    have = 0;
                }
                InputStream in = c.getInputStream();
                FileOutputStream fos = new FileOutputStream(part, append);
                byte[] buf = new byte[32768];
                long got = have;
                int lastPct = -1;
                int n;
                try {
                    while ((n = in.read(buf)) > 0) {
                        fos.write(buf, 0, n);
                        got += n;
                        dlGot = got;
                        if (total > 0) {
                            dlTotal = total;
                        }
                        if (total > 0) {
                            int pct = (int) (got * 100 / total);
                            if (pct != lastPct) {
                                lastPct = pct;
                                say(act, "جارٍ التحميل " + pct + "% (" + (got / 1048576) + " من " + (total / 1048576) + " م.ب)");
                            }
                        }
                    }
                } finally {
                    fos.close();
                    in.close();
                    c.disconnect();
                }
                if (total > 0 && got < total) {
                    throw new java.io.IOException("short read");
                }
                last = null;
                break;
            } catch (Exception e) {
                last = e;
                String m = String.valueOf(e.getMessage());
                if (m.startsWith("HTTP 401") || m.startsWith("HTTP 403") || m.startsWith("HTTP 404")
                        || m.startsWith("HTTP 410")) {
                    throw e;
                }
            }
        }
        if (last != null) {
            throw last;
        }
        if (dest.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dest.delete();
        }
        if (!part.renameTo(dest)) {
            throw new Exception("could not finish download");
        }
        return dest;
    }

    public static boolean extractEntry2(File zip, File out, String suffix, String namePrefix) throws Exception {
        return extractEntry(zip, out, suffix, namePrefix);
    }

    /** Copies the first zip entry matching suffix (or name prefix) to out. A damaged zip is
     *  removed so the next try starts from scratch. */
    private static boolean extractEntry(File zip, File out, String suffix, String namePrefix) throws Exception {
        java.util.zip.ZipFile zf = null;
        try {
            zf = new java.util.zip.ZipFile(zip);
            java.util.Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String n = e.getName();
                boolean hit = !e.isDirectory() && ((suffix != null && n.toLowerCase().endsWith(suffix))
                        || (namePrefix != null && (n.equals(namePrefix + ".zip") || n.equals(namePrefix + "-code.zip"))));
                if (!hit) {
                    continue;
                }
                InputStream in = zf.getInputStream(e);
                FileOutputStream fos = new FileOutputStream(out);
                byte[] buf = new byte[32768];
                int k;
                while ((k = in.read(buf)) > 0) {
                    fos.write(buf, 0, k);
                }
                fos.close();
                in.close();
                return true;
            }
            return false;
        } catch (java.util.zip.ZipException ze) {
            //noinspection ResultOfMethodCallIgnored
            zip.delete();
            throw new Exception("BADZIP " + ze.getMessage());
        } finally {
            if (zf != null) {
                try {
                    zf.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** Picks pack-b<base>[-code].zip for this phone's build out of the content artifact. */
    private static byte[] packEntry(byte[] zip, int base) throws Exception {
        ZipInputStream in = new ZipInputStream(new java.io.ByteArrayInputStream(zip));
        ZipEntry e;
        String want = "pack-b" + base;
        while ((e = in.getNextEntry()) != null) {
            String n = e.getName();
            if (e.isDirectory() || !(n.equals(want + ".zip") || n.equals(want + "-code.zip"))) {
                continue;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int k;
            while ((k = in.read(buf)) > 0) {
                out.write(buf, 0, k);
            }
            in.close();
            return out.toByteArray();
        }
        in.close();
        return null;
    }

    private static byte[] firstEntry(byte[] zip, String suffix) throws Exception {
        ZipInputStream in = new ZipInputStream(new java.io.ByteArrayInputStream(zip));
        ZipEntry e;
        while ((e = in.getNextEntry()) != null) {
            if (e.isDirectory() || !e.getName().toLowerCase().endsWith(suffix)) {
                continue;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            in.close();
            return out.toByteArray();
        }
        in.close();
        return null;
    }

    private static String get(String url, String token) throws Exception {
        return new String(getBytes(url, token), "UTF-8");
    }

    private static byte[] getBytes(String url, String token) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(120000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        c.setRequestProperty("User-Agent", "AwradApp");
        if (token != null && token.length() > 0) {
            c.setRequestProperty("Authorization", "Bearer " + token);
        }
        int code = c.getResponseCode();
        if (code != 200) {
            throw new Exception("HTTP " + code);
        }
        InputStream in = c.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        in.close();
        c.disconnect();
        return out.toByteArray();
    }
}
