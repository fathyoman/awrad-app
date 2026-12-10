package com.fathyoman.awrad;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * النسخ الاحتياطي والحماية (feature-list section 13).
 *
 * Backup payload = overlay edits (Data.exportOverlay) + every app
 * SharedPreferences namespace (favs, notes, reminders, tasbeeh, theme,
 * quran marks/plans, library index, notebook). Local copies rotate in
 * filesDir/backups/ (keep 7 = الاحتفاظ بنسخ متعددة); export/import goes
 * through SAF. Backups can be AES-256-GCM encrypted with a password
 * (PBKDF2, 60k iterations). File integrity: build.sh writes
 * assets/integrity.json (sha256 of every bundled text/quran asset) and
 * checkIntegrity() compares live bytes against it, which is also the
 * corrupted-file detection. Admin operations are logged (adminLog) and
 * dangerous actions can be locked behind the admin password
 * (isDangerLocked, enforced in AdminActivity). Original content stays
 * protected by the immutable-assets + overlay architecture plus this
 * integrity check; update integrity is the same check applied after a
 * content pack lands (verify_apk gates packs at build/CI time).
 */
public final class Backup {

    public static final String ENC_MAGIC = "AWENC1:";
    private static final int KEEP = 7;
    private static final long AUTO_EVERY_MS = 24L * 3600 * 1000;

    private static final String[] NAMESPACES = {
            "awrad", "awrad_extra", "awrad_board", "awrad_tasbeeh",
            "awrad_theme", "awrad_notebook", "awrad_mine", "awrad_publish", "awrad_library", "counters",
            // 1.417: goals and progress first, then the rest of what he edits by hand
            "awrad_jihad", "awrad_irshad", "narr", "awrad_drawer", "awrad_gems",
            "awrad_ui", "awrad_reader", "pralert", "awrad_widget", "awrad_bio",
    };

    private Backup() {
    }

    /** Tokens and API keys never enter a backup file, and are never restored from one. */
    static boolean isSecretKey(String k) {
        String l = k == null ? "" : k.toLowerCase();
        return l.contains("token") || l.contains("secret") || l.contains("password") || l.contains("apikey")
                || l.contains("api_key") || l.equals("gemini_key") || l.endsWith("_key");
    }

    /** One-time cleanup: removes secrets from backup copies written by older versions. */
    public static void scrubLocal() {
        try {
            if (prefs().getBoolean("scrubbed1", false)) {
                return;
            }
            for (File f : localBackups()) {
                try {
                    java.io.FileInputStream in = new java.io.FileInputStream(f);
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] b = new byte[8192];
                    int n;
                    while ((n = in.read(b)) > 0) {
                        bo.write(b, 0, n);
                    }
                    in.close();
                    String txt = new String(bo.toByteArray(), "UTF-8");
                    if (isEncrypted(txt)) {
                        continue;
                    }
                    JSONObject root = new JSONObject(txt);
                    JSONObject pd = root.optJSONObject("prefs");
                    if (pd == null) {
                        continue;
                    }
                    boolean ch = false;
                    java.util.Iterator<String> it = pd.keys();
                    while (it.hasNext()) {
                        JSONObject one = pd.optJSONObject(it.next());
                        if (one == null) {
                            continue;
                        }
                        java.util.List<String> del = new ArrayList<String>();
                        java.util.Iterator<String> ik = one.keys();
                        while (ik.hasNext()) {
                            String k = ik.next();
                            if (isSecretKey(k)) {
                                del.add(k);
                            }
                        }
                        for (String k : del) {
                            one.remove(k);
                            ch = true;
                        }
                    }
                    if (ch) {
                        FileOutputStream out = new FileOutputStream(f);
                        out.write(root.toString().getBytes("UTF-8"));
                        out.close();
                    }
                } catch (Throwable ignored) {
                }
            }
            prefs().edit().putBoolean("scrubbed1", true).apply();
        } catch (Throwable ignored) {
        }
    }

    private static SharedPreferences prefs() {
        return Extras.app().getSharedPreferences("awrad_backup", Context.MODE_PRIVATE);
    }

    static File dir() {
        File d = new File(Extras.app().getFilesDir(), "backups");
        if (!d.isDirectory()) {
            d.mkdirs();
        }
        return d;
    }

    // ------------------------------------------------------------------ make

    public static JSONObject makeBackup() {
        JSONObject root = new JSONObject();
        try {
            root.put("v", 1);
            root.put("ts", System.currentTimeMillis());
            root.put("owner", Data.ownerId());
            root.put("overlay", Data.exportOverlay());
            JSONObject prefsDump = new JSONObject();
            for (String ns : NAMESPACES) {
                JSONObject one = new JSONObject();
                Map<String, ?> all = Extras.app()
                        .getSharedPreferences(ns, Context.MODE_PRIVATE).getAll();
                for (Map.Entry<String, ?> e : all.entrySet()) {
                    if (isSecretKey(e.getKey())) {
                        continue;
                    }
                    Object v = e.getValue();
                    if (v instanceof Boolean) {
                        one.put(e.getKey(), "B" + v);
                    } else if (v instanceof Integer) {
                        one.put(e.getKey(), "I" + v);
                    } else if (v instanceof Long) {
                        one.put(e.getKey(), "L" + v);
                    } else if (v instanceof Float) {
                        one.put(e.getKey(), "F" + v);
                    } else if (v != null) {
                        one.put(e.getKey(), "S" + v);
                    }
                }
                prefsDump.put(ns, one);
            }
            root.put("prefs", prefsDump);
            // 2.04: بيانات صفحات الأدوات (localStorage) مع النسخة، مش SharedPreferences بس
            String webstore = WebStore.snapshot(Extras.app());
            if (webstore.length() > 0) {
                root.put("webstore", webstore);
            }
        } catch (Exception ignored) {
        }
        return root;
    }

    /** Validates a parsed backup before anything is restored. */
    public static boolean validate(JSONObject root) {
        return root != null && root.optInt("v") == 1 && root.has("prefs");
    }

    public static boolean restore(JSONObject root) {
        if (!validate(root)) {
            return false;
        }
        try {
            String owner = root.optString("owner", "");
            if (owner.length() > 0 && !owner.equals(Data.ownerId())) {
                // نسخة منقولة لشخص آخر (تعليمة فتحي): لا تُستعاد الإعدادات
                // الشخصية ولا تعديلات المشرف من النسخة؛ تبدأ هذه النسخة
                // صفرًا وتُقفل على صناديق الرئيسية الخمسة وبدون دعاء الخميس.
                // الأوراد المضافة أصلًا لا تدخل ملف النسخة (تُحفظ محليًا فقط).
                Data.setRestrictedCopy(true);
                adminLog("استيراد نسخة منقولة: تفعيل وضع النسخة المقيدة");
                return true;
            }
            String overlay = root.optString("overlay", "");
            if (!overlay.isEmpty() && !Data.importOverlay(overlay)) {
                return false;
            }
            JSONObject prefsDump = root.getJSONObject("prefs");
            for (String ns : NAMESPACES) {
                JSONObject one = prefsDump.optJSONObject(ns);
                if (one == null) {
                    continue;
                }
                SharedPreferences.Editor ed = Extras.app()
                        .getSharedPreferences(ns, Context.MODE_PRIVATE).edit();
                JSONArray keys = one.names();
                for (int i = 0; i < keys.length(); i++) {
                    String k = keys.getString(i);
                    if (isSecretKey(k)) {
                        continue;
                    }
                    String tv = one.getString(k);
                    if (tv.length() < 1) {
                        continue;
                    }
                    String val = tv.substring(1);
                    switch (tv.charAt(0)) {
                        case 'B':
                            ed.putBoolean(k, Boolean.parseBoolean(val));
                            break;
                        case 'I':
                            ed.putInt(k, Integer.parseInt(val));
                            break;
                        case 'L':
                            ed.putLong(k, Long.parseLong(val));
                            break;
                        case 'F':
                            ed.putFloat(k, Float.parseFloat(val));
                            break;
                        default:
                            ed.putString(k, val);
                    }
                }
                ed.apply();
            }
            // 2.04: الصفحة بتطبّق اللي اتخزن هنا أول ما تفتح
            String webstore = root.optString("webstore", "");
            if (webstore.length() > 0) {
                WebStore.setPending(Extras.app(), webstore);
            }
            adminLog("استعادة نسخة احتياطية كاملة");
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ local files

    public static File saveLocal(JSONObject backup) {
        try {
            String name = "backup-" + backup.optLong("ts") + ".awrad";
            File f = new File(dir(), name);
            FileOutputStream out = new FileOutputStream(f);
            out.write(backup.toString().getBytes("UTF-8"));
            out.close();
            rotate();
            return f;
        } catch (Exception e) {
            return null;
        }
    }

    private static void rotate() {
        File[] files = dir().listFiles();
        if (files == null || files.length <= KEEP) {
            return;
        }
        java.util.Arrays.sort(files, new java.util.Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(a.lastModified(), b.lastModified());
            }
        });
        for (int i = 0; i < files.length - KEEP; i++) {
            files[i].delete();
        }
    }

    public static List<File> localBackups() {
        List<File> out = new ArrayList<File>();
        File[] files = dir().listFiles();
        if (files == null) {
            return out;
        }
        java.util.Arrays.sort(files, new java.util.Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
        for (File f : files) {
            out.add(f);
        }
        return out;
    }

    /** نسخ احتياطي تلقائي: once per 24h, silent, kept locally. */
    public static void autoIfDue() {
        long last = prefs().getLong("lastAuto", 0);
        if (System.currentTimeMillis() - last < AUTO_EVERY_MS) {
            return;
        }
        if (saveLocal(makeBackup()) != null) {
            prefs().edit().putLong("lastAuto", System.currentTimeMillis()).apply();
        }
    }

    // ------------------------------------------------------------------ encryption

    public static boolean isEncrypted(String text) {
        return text != null && text.startsWith(ENC_MAGIC);
    }

    public static String encrypt(String plain, String password) throws Exception {
        SecureRandom rnd = new SecureRandom();
        byte[] salt = new byte[16];
        byte[] iv = new byte[12];
        rnd.nextBytes(salt);
        rnd.nextBytes(iv);
        SecretKeySpec key = derive(password, salt);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
        byte[] ct = c.doFinal(plain.getBytes("UTF-8"));
        byte[] blob = new byte[salt.length + iv.length + ct.length];
        System.arraycopy(salt, 0, blob, 0, salt.length);
        System.arraycopy(iv, 0, blob, salt.length, iv.length);
        System.arraycopy(ct, 0, blob, salt.length + iv.length, ct.length);
        return ENC_MAGIC + android.util.Base64.encodeToString(blob, android.util.Base64.NO_WRAP);
    }

    public static String decrypt(String text, String password) throws Exception {
        byte[] blob = android.util.Base64.decode(
                text.substring(ENC_MAGIC.length()), android.util.Base64.NO_WRAP);
        byte[] salt = new byte[16];
        byte[] iv = new byte[12];
        byte[] ct = new byte[blob.length - 28];
        System.arraycopy(blob, 0, salt, 0, 16);
        System.arraycopy(blob, 16, iv, 0, 12);
        System.arraycopy(blob, 28, ct, 0, ct.length);
        SecretKeySpec key = derive(password, salt);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
        return new String(c.doFinal(ct), "UTF-8");
    }

    private static SecretKeySpec derive(String password, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 60000, 256);
        byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).getEncoded();
        return new SecretKeySpec(key, "AES");
    }

    // ------------------------------------------------------------------ integrity

    /**
     * التحقق من سلامة الملفات / اكتشاف التالف: compares every bundled
     * asset's live sha256 against the build-time baseline in
     * assets/integrity.json. Returns the list of corrupted paths (empty =
     * sound). A missing baseline returns a single marker entry.
     */
    public static List<String> checkIntegrity(Context c) {
        List<String> bad = new ArrayList<String>();
        try {
            InputStream in = c.getAssets().open("integrity.json");
            byte[] buf = new byte[in.available()];
            int off = 0, n;
            while (off < buf.length && (n = in.read(buf, off, buf.length - off)) > 0) {
                off += n;
            }
            in.close();
            JSONObject base = new JSONObject(new String(buf, "UTF-8"));
            JSONArray paths = base.names();
            for (int i = 0; i < paths.length(); i++) {
                String path = paths.getString(i);
                try {
                    MessageDigest md = MessageDigest.getInstance("SHA-256");
                    InputStream fin = c.getAssets().open(path);
                    byte[] chunk = new byte[16384];
                    int r;
                    while ((r = fin.read(chunk)) > 0) {
                        md.update(chunk, 0, r);
                    }
                    fin.close();
                    StringBuilder sb = new StringBuilder();
                    for (byte b : md.digest()) {
                        sb.append(String.format("%02x", b));
                    }
                    if (!base.getString(path).equals(sb.toString())) {
                        bad.add(path);
                    }
                } catch (Exception e) {
                    bad.add(path);
                }
            }
        } catch (Exception e) {
            bad.add("(integrity.json)");
        }
        return bad;
    }

    // ------------------------------------------------------------------ admin log + locks

    public static void adminLog(String action) {
        try {
            JSONArray a = new JSONArray(prefs().getString("log", "[]"));
            JSONObject e = new JSONObject();
            e.put("ts", System.currentTimeMillis());
            e.put("action", action);
            a.put(e);
            while (a.length() > 200) {
                a.remove(0);
            }
            prefs().edit().putString("log", a.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static JSONArray adminLogEntries() {
        try {
            return new JSONArray(prefs().getString("log", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    /** قفل صلاحيات معينة: dangerous admin actions ask for the password. */
    public static boolean isDangerLocked() {
        return prefs().getBoolean("lockDanger", false);
    }

    public static void setDangerLocked(boolean on) {
        prefs().edit().putBoolean("lockDanger", on).apply();
    }

    public static String stamp(long ts) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(ts));
    }
}
