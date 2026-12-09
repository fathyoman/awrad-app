package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Publish from the app. The admin's overlay edits (changed items only) are packed into a
 * numbered JSON pack and uploaded with a write token that lives only in this phone's
 * private storage, to a PUBLIC updates repo (manifest.json + packs/N.json + files/N/*).
 * Every other phone reads the manifest without any token, verifies each pack's sha256,
 * and applies the items one by one: an item the user edited himself is never replaced,
 * and personal data (notebook, own awrad, counters) is never touched.
 *
 * Item keys: t|page|index (text block), p|page|field (other page field), a|id (added
 * page), ti|id (title). Values are canonical JSON, compared by sha256.
 */
public final class Publish {

    public static final String DEFAULT_REPO = "fathyoman/awrad-updates";
    private static final String BRANCH = "main";
    private static final Pattern FILE_REF = Pattern.compile("overlay/[A-Za-z0-9_./-]+");

    public interface Progress {
        void say(String text);
    }

    private Publish() {
    }

    // ----------------------------------------------------------------- state

    private static SharedPreferences state(Context c) {
        return c.getSharedPreferences("awrad_publish", Context.MODE_PRIVATE);
    }

    private static SharedPreferences secret(Context c) {
        return c.getSharedPreferences("awrad_pubkey", Context.MODE_PRIVATE); // not in backups
    }

    public static String writeToken(Context c) {
        return secret(c).getString("token", "");
    }

    public static void setWriteToken(Context c, String t) {
        SharedPreferences.Editor ed = secret(c).edit().putString("token", t == null ? "" : t.trim());
        for (String k : new java.util.ArrayList<String>(secret(c).getAll().keySet())) {
            if (k.startsWith("pick")) {
                ed.remove(k);
            }
        }
        ed.apply();
    }

    /** Extra token (e.g. one that also covers awrad-books). Kept next to the main one, never in backups. */
    public static String extraToken(Context c) {
        return secret(c).getString("token2", "");
    }

    public static void setExtraToken(Context c, String t) {
        secret(c).edit().putString("token2", t == null ? "" : t.trim()).apply();
        SharedPreferences.Editor ed = secret(c).edit();
        for (String k : new java.util.ArrayList<String>(secret(c).getAll().keySet())) {
            if (k.startsWith("pick")) {
                ed.remove(k);
            }
        }
        ed.apply();
    }

    public static String extraTail(Context c) {
        String t = extraToken(c);
        return t.length() <= 4 ? "" : t.substring(t.length() - 4);
    }

    /** True when this phone holds any publish token (it is the admin phone). */
    public static boolean hasToken(Context c) {
        return writeToken(c).length() > 0 || extraToken(c).length() > 0;
    }

    /** Real write check of a token on a repo: 1 can write, 0 reaches it without write, -1 no access, -2 network.
     *  GitHub's "permissions.push" describes the user, not the token, so it is not trusted. The write check
     *  asks to create a ref with an impossible sha: a token with write rights is refused with 422 (bad sha),
     *  one without gets 403/404. Nothing is ever created. */
    static int probe(String token, String repo) {
        try {
            Resp r = http("GET", "https://api.github.com/repos/" + repo, token, null);
            if (r.code != 200) {
                return -1;
            }
            JSONObject body = new JSONObject();
            body.put("ref", "refs/heads/awrad-probe-nowrite");
            body.put("sha", "0000000000000000000000000000000000000000");
            Resp w = http("POST", "https://api.github.com/repos/" + repo + "/git/refs", token,
                    body.toString().getBytes("UTF-8"));
            if (w.code == 422 || w.code == 409 || w.code == 201) {
                return 1;
            }
            return 0;
        } catch (Exception e) {
            return -2;
        }
    }

    /** The token that can write to this repo: the main one, or the extra one when only that works.
     *  The choice is remembered per repo until a token changes. */
    public static String tokenFor(Context c, String repo) {
        String a = writeToken(c);
        String b = extraToken(c);
        if (b.length() == 0) {
            return a;
        }
        if (a.length() == 0) {
            return b;
        }
        SharedPreferences sp = secret(c);
        String pk = "pick_" + repo;
        String pick = sp.getString(pk, "");
        if ("1".equals(pick)) {
            return a;
        }
        if ("2".equals(pick)) {
            return b;
        }
        int pa = probe(a, repo);
        if (pa == 1) {
            sp.edit().putString(pk, "1").apply();
            return a;
        }
        int pb = probe(b, repo);
        if (pb == 1) {
            sp.edit().putString(pk, "2").apply();
            return b;
        }
        return a; // nothing proven (offline or no access): the main token, as before
    }

    public static String repo(Context c) {
        return secret(c).getString("repo", DEFAULT_REPO);
    }

    public static void setRepo(Context c, String r) {
        String v = r == null ? "" : r.trim();
        secret(c).edit().putString("repo", v.length() == 0 ? DEFAULT_REPO : v).apply();
    }

    public static int appliedVersion(Context c) {
        return state(c).getInt("applied", 0);
    }

    private static JSONObject obj(Context c, String key) {
        try {
            return new JSONObject(state(c).getString(key, "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static void putObj(Context c, String key, JSONObject o) {
        state(c).edit().putString(key, o.toString()).apply();
    }

    public static boolean canRollback(Context c) {
        return obj(c, "lastInverse").has("n");
    }

    // ----------------------------------------------------------------- utils

    static String sha256(byte[] b) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(b);
            StringBuilder sb = new StringBuilder();
            for (byte x : d) {
                sb.append(String.format("%02x", x));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** Canonical JSON text (sorted keys) so equal values always hash equal. */
    static String canon(Object v) {
        try {
            if (v instanceof JSONObject) {
                JSONObject o = (JSONObject) v;
                TreeMap<String, Object> m = new TreeMap<String, Object>();
                Iterator<String> it = o.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    m.put(k, o.get(k));
                }
                StringBuilder sb = new StringBuilder("{");
                boolean first = true;
                for (java.util.Map.Entry<String, Object> e : m.entrySet()) {
                    if (!first) {
                        sb.append(',');
                    }
                    first = false;
                    sb.append(JSONObject.quote(e.getKey())).append(':').append(canon(e.getValue()));
                }
                return sb.append('}').toString();
            }
            if (v instanceof JSONArray) {
                JSONArray a = (JSONArray) v;
                StringBuilder sb = new StringBuilder("[");
                for (int i = 0; i < a.length(); i++) {
                    if (i > 0) {
                        sb.append(',');
                    }
                    sb.append(canon(a.get(i)));
                }
                return sb.append(']').toString();
            }
            if (v instanceof String) {
                return JSONObject.quote((String) v);
            }
            return String.valueOf(v);
        } catch (Exception e) {
            return "null";
        }
    }

    /** Flattens the publishable part of the overlay into key -> canonical value text. */
    static TreeMap<String, String> items(JSONObject overlay) {
        TreeMap<String, String> out = new TreeMap<String, String>();
        try {
            JSONObject pages = overlay.optJSONObject("pages");
            if (pages != null) {
                Iterator<String> it = pages.keys();
                while (it.hasNext()) {
                    String pid = it.next();
                    JSONObject po = pages.optJSONObject(pid);
                    if (po == null) {
                        continue;
                    }
                    Iterator<String> fk = po.keys();
                    while (fk.hasNext()) {
                        String f = fk.next();
                        Object val = po.get(f);
                        if ("texts".equals(f) && val instanceof JSONArray) {
                            JSONArray t = (JSONArray) val;
                            for (int i = 0; i < t.length(); i++) {
                                String s = t.optString(i, "");
                                if (s.length() > 0) {
                                    out.put("t|" + pid + "|" + i, canon(s));
                                }
                            }
                        } else {
                            out.put("p|" + pid + "|" + f, canon(val));
                        }
                    }
                }
            }
            JSONObject added = overlay.optJSONObject("added");
            if (added != null) {
                Iterator<String> it = added.keys();
                while (it.hasNext()) {
                    String id = it.next();
                    out.put("a|" + id, canon(added.get(id)));
                }
            }
            JSONObject titles = overlay.optJSONObject("titles");
            if (titles != null) {
                Iterator<String> it = titles.keys();
                while (it.hasNext()) {
                    String id = it.next();
                    out.put("ti|" + id, canon(titles.get(id)));
                }
            }
            // admin-owned layout: side menu order, hidden/pinned entries, theme values, panel button order
            String[] lists = {"menu", "hidden", "pinned", "deleted", "removed"};
            for (String ln : lists) {
                JSONArray la = overlay.optJSONArray(ln);
                if (la != null) {
                    out.put("m|" + ln, canon(la));
                }
            }
            JSONObject rows = overlay.optJSONObject("rows");
            if (rows != null) {
                Iterator<String> it = rows.keys();
                while (it.hasNext()) {
                    String rid = it.next();
                    String rel = rows.optString(rid, "");
                    if (rel.length() > 0) {
                        out.put("ri|" + rid, rel);
                    }
                }
            }
            JSONObject rowL = overlay.optJSONObject("rowL");
            if (rowL != null) {
                Iterator<String> it = rowL.keys();
                while (it.hasNext()) {
                    String rid = it.next();
                    int lv = rowL.optInt(rid, 0);
                    if (lv != 0) {
                        out.put("rl|" + rid, String.valueOf(lv));
                    }
                }
            }
            JSONObject rowF = overlay.optJSONObject("rowF");
            if (rowF != null) {
                Iterator<String> it = rowF.keys();
                while (it.hasNext()) {
                    String rid = it.next();
                    int fv = rowF.optInt(rid, 0);
                    if (fv > 0) {
                        out.put("rf|" + rid, String.valueOf(fv));
                    }
                }
            }
            JSONObject rowS = overlay.optJSONObject("rowS");
            if (rowS != null) {
                Iterator<String> it = rowS.keys();
                while (it.hasNext()) {
                    String rid = it.next();
                    int sv = rowS.optInt(rid, 0);
                    if (sv > 0) {
                        out.put("rs|" + rid, String.valueOf(sv));
                    }
                }
            }
            JSONObject rowB = overlay.optJSONObject("rowB");
            if (rowB != null) {
                Iterator<String> it = rowB.keys();
                while (it.hasNext()) {
                    String rid = it.next();
                    String rel = rowB.optString(rid, "");
                    if (rel.length() > 0) {
                        out.put("rb|" + rid, canon(rel));
                    }
                }
            }
            JSONObject rowN = overlay.optJSONObject("rowN");
            if (rowN != null) {
                Iterator<String> it = rowN.keys();
                while (it.hasNext()) {
                    String rid = it.next();
                    int nv = rowN.optInt(rid, 0);
                    if (nv > 0) {
                        out.put("rn|" + rid, String.valueOf(nv));
                    }
                }
            }
            JSONObject rowH = overlay.optJSONObject("rowH");
            if (rowH != null) {
                Iterator<String> it = rowH.keys();
                while (it.hasNext()) {
                    String rid = it.next();
                    int hv = rowH.optInt(rid, 0);
                    if (hv > 0) {
                        out.put("rh|" + rid, String.valueOf(hv));
                    }
                }
            }
            JSONObject styles = overlay.optJSONObject("styles");
            if (styles != null) {
                Iterator<String> it = styles.keys();
                while (it.hasNext()) {
                    String pid = it.next();
                    JSONObject po = styles.optJSONObject(pid);
                    if (po == null) {
                        continue;
                    }
                    Iterator<String> ik = po.keys();
                    while (ik.hasNext()) {
                        String idx = ik.next();
                        out.put("st|" + pid + "|" + idx, canon(po.get(idx)));
                    }
                }
            }
            JSONObject theme = overlay.optJSONObject("theme");
            if (theme != null) {
                Iterator<String> it = theme.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    out.put("th|" + k, canon(theme.get(k)));
                }
            }
            String fo = Data.fabOrder();
            if (fo != null && fo.length() > 0) {
                out.put("f|fab", canon(fo));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static Object parse(String canonText) throws Exception {
        return new JSONTokener(canonText).nextValue();
    }

    private static List<String> fileRefs(String canonText) {
        List<String> out = new ArrayList<String>();
        Matcher m = FILE_REF.matcher(canonText.replace("\\/", "/"));
        while (m.find()) {
            if (!out.contains(m.group())) {
                out.add(m.group());
            }
        }
        return out;
    }

    // ----------------------------------------------------------------- http

    static final class Resp {
        int code;
        byte[] body;
    }

    static Resp http(String method, String url, String token, byte[] body) throws Exception {
        Exception last = null;
        for (int attempt = 0; attempt < 4; attempt++) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(20000);
                c.setReadTimeout(40000);
                c.setRequestMethod(method);
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setRequestProperty("User-Agent", "awrad-app");
                if (token != null && token.length() > 0) {
                    c.setRequestProperty("Authorization", "Bearer " + token);
                }
                if (body != null) {
                    c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", "application/json");
                    c.getOutputStream().write(body);
                }
                Resp r = new Resp();
                r.code = c.getResponseCode();
                InputStream in = r.code >= 400 ? c.getErrorStream() : c.getInputStream();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                if (in != null) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                    in.close();
                }
                r.body = out.toByteArray();
                if (r.code >= 500 && attempt < 3) {
                    Thread.sleep(2000L << attempt);
                    continue;
                }
                return r;
            } catch (java.io.IOException e) {
                last = e;
                Thread.sleep(2000L << attempt);
            }
        }
        throw new Exception("NET " + (last == null ? "" : last.getMessage()));
    }

    static String errorText(Exception e) {
        String m = String.valueOf(e.getMessage());
        if (m.startsWith("NET")) {
            return "انقطع الاتصال، حاول مرة أخرى";
        }
        if (m.startsWith("HTTP 401") || m.startsWith("HTTP 403")) {
            return "الرمز غير صالح أو ليس له صلاحية الكتابة على المستودع";
        }
        if (m.startsWith("HTTP 404")) {
            return "المستودع غير موجود، راجع الاسم والرمز";
        }
        if (m.startsWith("HTTP 409") || m.startsWith("HTTP 422")) {
            return "تعارض أثناء الرفع، أعد المحاولة";
        }
        return "تعذر النشر: " + m;
    }

    static String rawUrl(String repo, String path) {
        return "https://raw.githubusercontent.com/" + repo + "/" + BRANCH + "/" + path
                + "?t=" + System.currentTimeMillis();
    }

    // ----------------------------------------------------------------- upload

    static String putFile(String repo, String token, String path, byte[] data, String msg)
            throws Exception {
        String api = "https://api.github.com/repos/" + repo + "/contents/" + path;
        for (int round = 0; round < 3; round++) {
            Resp g = http("GET", api + "?ref=" + BRANCH, token, null);
            String sha = null;
            if (g.code == 200) {
                sha = new JSONObject(new String(g.body, "UTF-8")).optString("sha");
            } else if (g.code != 404) {
                throw new Exception("HTTP " + g.code);
            }
            JSONObject req = new JSONObject();
            req.put("message", msg);
            req.put("content", android.util.Base64.encodeToString(data, android.util.Base64.NO_WRAP));
            req.put("branch", BRANCH);
            if (sha != null) {
                req.put("sha", sha);
            }
            Resp p = http("PUT", api, token, req.toString().getBytes("UTF-8"));
            if (p.code == 200 || p.code == 201) {
                return sha;
            }
            if (p.code != 409 && p.code != 422) {
                throw new Exception("HTTP " + p.code);
            }
        }
        throw new Exception("HTTP 409");
    }

    private static JSONObject readManifest(String repo, String token) throws Exception {
        Resp g = http("GET", "https://api.github.com/repos/" + repo + "/contents/manifest.json?ref=" + BRANCH,
                token, null);
        if (g.code == 404) {
            return new JSONObject().put("version", 0).put("packs", new JSONArray());
        }
        if (g.code != 200) {
            throw new Exception("HTTP " + g.code);
        }
        String b64 = new JSONObject(new String(g.body, "UTF-8")).optString("content").replace("\n", "");
        byte[] raw = android.util.Base64.decode(b64, android.util.Base64.DEFAULT);
        return new JSONObject(new String(raw, "UTF-8"));
    }

    /** What would be published right now (count of changed items). */
    public static int pendingCount(Context c) {
        return diff(c, items(Data.overlayRef()), obj(c, "adminBase")).length();
    }

    private static JSONObject diff(Context c, TreeMap<String, String> cur, JSONObject base) {
        JSONObject out = new JSONObject();
        try {
            for (java.util.Map.Entry<String, String> e : cur.entrySet()) {
                if (!e.getValue().equals(base.optString(e.getKey(), null))) {
                    out.put(e.getKey(), new JSONObject().put("op", "set").put("v", parse(e.getValue())));
                }
            }
            Iterator<String> it = base.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (!cur.containsKey(k)) {
                    out.put(k, new JSONObject().put("op", "del"));
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** Publishes the changed items (blocking; call from a worker thread). Returns null on success. */
    public static synchronized String publish(Context c, Progress p) {
        try {
            String token = tokenFor(c, repo(c));
            if (token.length() == 0) {
                return "ألصق رمز الكتابة أولًا في شاشة النشر";
            }
            String repo = repo(c);
            TreeMap<String, String> cur = items(Data.overlayRef());
            JSONObject base = obj(c, "adminBase");
            JSONObject changes = diff(c, cur, base);
            if (changes.length() == 0) {
                return "لا توجد تغييرات جديدة للنشر";
            }
            say(p, "أجهّز الحزمة…");
            JSONObject inverse = new JSONObject();
            JSONObject files = new JSONObject();
            JSONObject fileMap = obj(c, "fileMap");
            Iterator<String> it = changes.keys();
            List<String> keys = new ArrayList<String>();
            while (it.hasNext()) {
                keys.add(it.next());
            }
            Collections.sort(keys);
            for (String k : keys) {
                String old = base.optString(k, null);
                inverse.put(k, old == null ? new JSONObject().put("op", "del")
                        : new JSONObject().put("op", "set").put("v", parse(old)));
            }
            JSONObject manifest = readManifest(repo, token);
            int n = manifest.optInt("version") + 1;
            int idx = 0;
            for (String k : keys) {
                JSONObject ch = changes.getJSONObject(k);
                if (!"set".equals(ch.optString("op"))) {
                    continue;
                }
                for (String rel : fileRefs(canon(ch.get("v")))) {
                    if (files.has(rel)) {
                        continue;
                    }
                    File f = Data.overlayFile(rel);
                    if (f == null) {
                        continue;
                    }
                    byte[] data = readAll(f);
                    String sh = sha256(data);
                    JSONObject known = fileMap.optJSONObject(rel);
                    String url;
                    if (known != null && sh.equals(known.optString("sha256"))) {
                        url = known.optString("url");
                    } else {
                        idx++;
                        url = "files/" + n + "/" + sh.substring(0, 12) + "-" + f.getName();
                        say(p, "أرفع الملفات (" + idx + ")…");
                        putFile(repo, token, url, data, "awrad file " + n);
                    }
                    files.put(rel, new JSONObject().put("url", url).put("sha256", sh));
                    fileMap.put(rel, new JSONObject().put("url", url).put("sha256", sh));
                }
            }
            JSONObject pack = new JSONObject().put("n", n).put("items", changes).put("files", files);
            byte[] packBytes = pack.toString().getBytes("UTF-8");
            say(p, "أرفع الحزمة " + n + "…");
            putFile(repo, token, "packs/" + n + ".json", packBytes, "awrad pack " + n);
            JSONArray packs = manifest.optJSONArray("packs");
            if (packs == null) {
                packs = new JSONArray();
            }
            packs.put(new JSONObject().put("n", n).put("file", "packs/" + n + ".json")
                    .put("sha256", sha256(packBytes)).put("size", packBytes.length)
                    .put("ts", System.currentTimeMillis()).put("items", changes.length()));
            manifest.put("version", n).put("packs", packs);
            say(p, "أنشر الإصدار…");
            putFile(repo, token, "manifest.json", manifest.toString(2).getBytes("UTF-8"), "awrad manifest " + n);

            JSONObject nb = new JSONObject();
            for (java.util.Map.Entry<String, String> e : cur.entrySet()) {
                nb.put(e.getKey(), e.getValue());
            }
            putObj(c, "adminBase", nb);
            putObj(c, "fileMap", fileMap);
            putObj(c, "lastInverse", new JSONObject().put("n", n).put("items", inverse));
            JSONObject am = obj(c, "appliedMap");
            for (String k : keys) {
                if (cur.containsKey(k)) {
                    am.put(k, sha256(cur.get(k).getBytes("UTF-8")));
                } else {
                    am.remove(k);
                }
            }
            putObj(c, "appliedMap", am);
            if (state(c).getInt("applied", 0) == n - 1) {
                state(c).edit().putInt("applied", n).apply();
            }
            return null;
        } catch (Exception e) {
            return errorText(e);
        }
    }

    /**
     * 2.03 (Fathy 84708361 via main): the same pack publish() uploads, written to one file on the
     * phone instead. Same keys (t|page|index, p|page|field, a|id, ti|id, m|, ri|, st| ...), same
     * {n, items, files} shape, same sha256 per file, and the overlay files the items point at
     * travel inside the same file. No token, no network, nothing uploaded.
     *
     * items carries every edit the overlay holds - what a build needs once - not only what
     * changed since the last publish.
     */
    public static synchronized String exportPack(Context c, java.io.OutputStream out) {
        try {
            TreeMap<String, String> cur = items(Data.overlayRef());
            if (cur.isEmpty()) {
                return "مفيش تعديلات تتصدّر";
            }
            JSONObject itemsJson = new JSONObject();
            for (java.util.Map.Entry<String, String> e : cur.entrySet()) {
                itemsJson.put(e.getKey(),
                        new JSONObject().put("op", "set").put("v", parse(e.getValue())));
            }
            JSONObject filesJson = new JSONObject();
            java.util.LinkedHashMap<String, byte[]> blobs =
                    new java.util.LinkedHashMap<String, byte[]>();
            for (java.util.Map.Entry<String, String> e : cur.entrySet()) {
                for (String rel : fileRefs(e.getValue())) {
                    if (blobs.containsKey(rel)) {
                        continue;
                    }
                    File f = Data.overlayFile(rel);
                    if (f == null || !f.isFile()) {
                        continue;
                    }
                    byte[] data = readAll(f);
                    blobs.put(rel, data);
                    filesJson.put(rel, new JSONObject().put("sha256", sha256(data))
                            .put("size", data.length).put("path", "files/" + rel));
                }
            }
            JSONObject pack = new JSONObject().put("n", appliedVersion(c) + 1)
                    .put("items", itemsJson).put("files", filesJson)
                    .put("ts", System.currentTimeMillis())
                    .put("kind", "awrad-overlay-pack");
            java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(out);
            zip.putNextEntry(new java.util.zip.ZipEntry("pack.json"));
            zip.write(pack.toString(2).getBytes("UTF-8"));
            zip.closeEntry();
            for (java.util.Map.Entry<String, byte[]> e : blobs.entrySet()) {
                zip.putNextEntry(new java.util.zip.ZipEntry("files/" + e.getKey()));
                zip.write(e.getValue());
                zip.closeEntry();
            }
            zip.finish();
            zip.flush();
            return null;
        } catch (Exception e) {
            return errorText(e);
        }
    }

    /** Unpublishes the last publish by publishing its inverse, and reverts it on this phone. */
    public static String rollback(Context c, Progress p) {
        try {
            String token = writeToken(c);
            JSONObject last = obj(c, "lastInverse");
            if (token.length() == 0 || !last.has("n")) {
                return "لا يوجد نشر سابق للتراجع عنه";
            }
            String repo = repo(c);
            JSONObject inverse = last.getJSONObject("items");
            JSONObject fileMap = obj(c, "fileMap");
            JSONObject files = new JSONObject();
            Iterator<String> it = inverse.keys();
            while (it.hasNext()) {
                JSONObject ch = inverse.getJSONObject(it.next());
                if ("set".equals(ch.optString("op"))) {
                    for (String rel : fileRefs(canon(ch.get("v")))) {
                        JSONObject known = fileMap.optJSONObject(rel);
                        if (known != null) {
                            files.put(rel, known);
                        }
                    }
                }
            }
            say(p, "أتراجع عن آخر نشر…");
            JSONObject manifest = readManifest(repo, token);
            int n = manifest.optInt("version") + 1;
            JSONObject pack = new JSONObject().put("n", n).put("items", inverse).put("files", files);
            byte[] bytes = pack.toString().getBytes("UTF-8");
            putFile(repo, token, "packs/" + n + ".json", bytes, "awrad rollback " + n);
            JSONArray packs = manifest.optJSONArray("packs");
            if (packs == null) {
                packs = new JSONArray();
            }
            packs.put(new JSONObject().put("n", n).put("file", "packs/" + n + ".json")
                    .put("sha256", sha256(bytes)).put("size", bytes.length)
                    .put("ts", System.currentTimeMillis()).put("items", inverse.length())
                    .put("rollback", last.optInt("n")));
            manifest.put("version", n).put("packs", packs);
            putFile(repo, token, "manifest.json", manifest.toString(2).getBytes("UTF-8"), "awrad manifest " + n);

            Data.safetyBackup();
            JSONObject base = obj(c, "adminBase");
            JSONObject am = obj(c, "appliedMap");
            suppress = true;
            synchronized (Data.class) {
                Iterator<String> k2 = inverse.keys();
                while (k2.hasNext()) {
                    String k = k2.next();
                    JSONObject ch = inverse.getJSONObject(k);
                    if ("set".equals(ch.optString("op"))) {
                        String text = canon(ch.get("v"));
                        setItem(k, ch.get("v"));
                        base.put(k, text);
                        am.put(k, sha256(text.getBytes("UTF-8")));
                    } else {
                        delItem(k);
                        base.remove(k);
                        am.remove(k);
                    }
                }
                Data.save();
            }
            suppress = false;
            putObj(c, "adminBase", base);
            putObj(c, "appliedMap", am);
            state(c).edit().remove("lastInverse").apply();
            if (state(c).getInt("applied", 0) == n - 1) {
                state(c).edit().putInt("applied", n).apply();
            }
            return null;
        } catch (Exception e) {
            return errorText(e);
        }
    }

    /** Harmless GET on the repo with the saved token; returns a ready Arabic message. */
    public static String testConnection(Context c) {
        if (!hasToken(c)) {
            return "لا يوجد توكن محفوظ";
        }
        String[] repos = {repo(c), "fathyoman/awrad-books"};
        String[] names = {"التحديثات", "الكتب"};
        StringBuilder sb = new StringBuilder();
        String main = writeToken(c);
        String extra = extraToken(c);
        for (int i = 0; i < repos.length; i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(names[i]).append(" (").append(repos[i]).append("): ");
            int pa = main.length() > 0 ? probe(main, repos[i]) : -9;
            int pb = extra.length() > 0 ? probe(extra, repos[i]) : -9;
            if (pa == -2 || pb == -2) {
                sb.append("انقطع الاتصال أثناء الاختبار");
            } else if (pa == 1) {
                sb.append("يعمل بالتوكن الأساسي");
            } else if (pb == 1) {
                sb.append("يعمل بالتوكن الإضافي");
            } else if (pa == 0 || pb == 0) {
                sb.append("يصل للمستودع لكن بلا صلاحية الكتابة (فعّل Contents: Read and write)");
            } else {
                sb.append("لا يصل إليه أي توكن (غير مصرّح أو منتهي أو المستودع غير مختار)");
            }
        }
        // re-pick after the test so publishing uses what was just proven
        SharedPreferences.Editor ed = secret(c).edit();
        for (String k : new java.util.ArrayList<String>(secret(c).getAll().keySet())) {
            if (k.startsWith("pick")) {
                ed.remove(k);
            }
        }
        ed.apply();
        for (String r : repos) {
            tokenFor(c, r);
        }
        return sb.toString();
    }

    public static String tokenTail(Context c) {
        String t = writeToken(c);
        return t.length() <= 4 ? "" : t.substring(t.length() - 4);
    }

    private static void say(Progress p, String s) {
        if (p != null) {
            p.say(s);
        }
    }

    private static byte[] readAll(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        in.close();
        return out.toByteArray();
    }

    // ----------------------------------------------------------------- apply on any phone

    private static void setItem(String key, Object v) throws Exception {
        JSONObject ov = Data.overlayRef();
        String[] part = key.split("\\|", 3);
        if ("t".equals(part[0])) {
            Overlay.setText(ov, part[1], Integer.parseInt(part[2]), (String) v);
        } else if ("p".equals(part[0])) {
            JSONObject pages = sub(ov, "pages");
            sub(pages, part[1]).put(part[2], v);
        } else if ("a".equals(part[0])) {
            sub(ov, "added").put(part[1], v);
        } else if ("ti".equals(part[0])) {
            sub(ov, "titles").put(part[1], v);
        } else if ("m".equals(part[0]) && v instanceof JSONArray) {
            ov.put(part[1], v);
        } else if ("th".equals(part[0])) {
            sub(ov, "theme").put(part[1], v);
        } else if ("f".equals(part[0]) && v instanceof String) {
            Data.setFabOrder((String) v);
        } else if ("ri".equals(part[0]) && v instanceof String) {
            sub(ov, "rows").put(part[1], v);
        } else if ("st".equals(part[0]) && v instanceof JSONObject) {
            sub(sub(ov, "styles"), part[1]).put(part[2], v);
        } else if ("rh".equals(part[0]) && v instanceof Number) {
            sub(ov, "rowH").put(part[1], Integer.valueOf(((Number) v).intValue()));
        } else if ("rn".equals(part[0]) && v instanceof Number) {
            sub(ov, "rowN").put(part[1], Integer.valueOf(((Number) v).intValue()));
        } else if ("rb".equals(part[0]) && v instanceof String) {
            sub(ov, "rowB").put(part[1], v);
        } else if ("rs".equals(part[0]) && v instanceof Number) {
            sub(ov, "rowS").put(part[1], Integer.valueOf(((Number) v).intValue()));
        } else if ("rl".equals(part[0]) && v instanceof Number) {
            sub(ov, "rowL").put(part[1], Integer.valueOf(((Number) v).intValue()));
        } else if ("rf".equals(part[0]) && v instanceof Number) {
            sub(ov, "rowF").put(part[1], Integer.valueOf(((Number) v).intValue()));
        }
    }

    private static void delItem(String key) throws Exception {
        JSONObject ov = Data.overlayRef();
        String[] part = key.split("\\|", 3);
        if ("t".equals(part[0])) {
            JSONObject po = ov.optJSONObject("pages") == null ? null : ov.getJSONObject("pages").optJSONObject(part[1]);
            JSONArray t = po == null ? null : po.optJSONArray("texts");
            int i = Integer.parseInt(part[2]);
            if (t != null && i < t.length()) {
                t.put(i, "");
            }
        } else if ("p".equals(part[0])) {
            JSONObject po = ov.optJSONObject("pages") == null ? null : ov.getJSONObject("pages").optJSONObject(part[1]);
            if (po != null) {
                po.remove(part[2]);
            }
        } else if ("a".equals(part[0])) {
            if (ov.optJSONObject("added") != null) {
                ov.getJSONObject("added").remove(part[1]);
            }
        } else if ("ti".equals(part[0])) {
            if (ov.optJSONObject("titles") != null) {
                ov.getJSONObject("titles").remove(part[1]);
            }
        } else if ("m".equals(part[0])) {
            ov.remove(part[1]);
        } else if ("th".equals(part[0])) {
            if (ov.optJSONObject("theme") != null) {
                ov.getJSONObject("theme").remove(part[1]);
            }
        } else if ("f".equals(part[0])) {
            Data.setFabOrder("");
        } else if ("ri".equals(part[0])) {
            if (ov.optJSONObject("rows") != null) {
                ov.getJSONObject("rows").remove(part[1]);
            }
        } else if ("st".equals(part[0])) {
            JSONObject so = ov.optJSONObject("styles") == null ? null : ov.getJSONObject("styles").optJSONObject(part[1]);
            if (so != null) {
                so.remove(part[2]);
            }
        } else if ("rh".equals(part[0])) {
            if (ov.optJSONObject("rowH") != null) {
                ov.getJSONObject("rowH").remove(part[1]);
            }
        } else if ("rn".equals(part[0])) {
            if (ov.optJSONObject("rowN") != null) {
                ov.getJSONObject("rowN").remove(part[1]);
            }
        } else if ("rb".equals(part[0])) {
            if (ov.optJSONObject("rowB") != null) {
                ov.getJSONObject("rowB").remove(part[1]);
            }
        } else if ("rs".equals(part[0])) {
            if (ov.optJSONObject("rowS") != null) {
                ov.getJSONObject("rowS").remove(part[1]);
            }
        } else if ("rl".equals(part[0])) {
            if (ov.optJSONObject("rowL") != null) {
                ov.getJSONObject("rowL").remove(part[1]);
            }
        } else if ("rf".equals(part[0])) {
            if (ov.optJSONObject("rowF") != null) {
                ov.getJSONObject("rowF").remove(part[1]);
            }
        }
    }

    private static JSONObject sub(JSONObject o, String k) throws Exception {
        JSONObject s = o.optJSONObject(k);
        if (s == null) {
            s = new JSONObject();
            o.put(k, s);
        }
        return s;
    }

    /**
     * Downloads and applies every published pack newer than this phone's version.
     * Returns the number of items applied, or -1 on a network / integrity failure
     * (message in lastError). Items the user edited himself are skipped.
     */
    private static final long HEAVY_FILE = 1048576L;

    /** Content-Length of a URL via HEAD; -1 when unknown (then the file counts as light). */
    private static long headSize(String url) {
        try {
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setRequestMethod("HEAD");
            h.setConnectTimeout(15000);
            h.setReadTimeout(15000);
            h.setRequestProperty("User-Agent", "awrad-app");
            long n = h.getContentLengthLong();
            h.disconnect();
            return n;
        } catch (Throwable t) {
            return -1;
        }
    }

    public static synchronized int sync(Context c) {
        state(c).edit().remove("lastError").apply();
        try {
            String repo = repo(c);
            Resp m = http("GET", rawUrl(repo, "manifest.json"), null, null);
            if (m.code == 404) {
                return 0;
            }
            if (m.code != 200) {
                throw new Exception("HTTP " + m.code);
            }
            JSONObject manifest = new JSONObject(new String(m.body, "UTF-8"));
            int have = state(c).getInt("applied", 0);
            JSONArray packs = manifest.optJSONArray("packs");
            if (packs == null || manifest.optInt("version") <= have) {
                return 0;
            }
            int applied = 0;
            boolean backedUp = false;
            for (int i = 0; i < packs.length(); i++) {
                JSONObject rec = packs.getJSONObject(i);
                int n = rec.optInt("n");
                if (n <= have) {
                    continue;
                }
                Resp pr = http("GET", rawUrl(repo, rec.optString("file")), null, null);
                if (pr.code != 200) {
                    throw new Exception("HTTP " + pr.code);
                }
                if (!sha256(pr.body).equals(rec.optString("sha256"))) {
                    throw new Exception("BAD checksum for update " + n);
                }
                JSONObject pack = new JSONObject(new String(pr.body, "UTF-8"));
                JSONObject files = pack.optJSONObject("files");
                if (files != null) {
                    Iterator<String> fk = files.keys();
                    while (fk.hasNext()) {
                        String rel = fk.next();
                        JSONObject fr = files.getJSONObject(rel);
                        File dest = new File(c.getFilesDir(), rel);
                        if (dest.exists() && sha256(readAll(dest)).equals(fr.optString("sha256"))) {
                            continue;
                        }
                        if (!UpdateJob.onWifi(c) && !UpdateJob.autoData(c)
                                && headSize(rawUrl(repo, fr.optString("url"))) > HEAVY_FILE) {
                            // a large image on mobile data waits for Wi-Fi; light items already applied stay
                            state(c).edit().putBoolean("heavyWaiting", true).apply();
                            return applied;
                        }
                        Resp fb = http("GET", rawUrl(repo, fr.optString("url")), null, null);
                        if (fb.code != 200 || !sha256(fb.body).equals(fr.optString("sha256"))) {
                            throw new Exception("BAD file in update " + n);
                        }
                        File parent = dest.getParentFile();
                        if (parent != null) {
                            parent.mkdirs();
                        }
                        FileOutputStream fo = new FileOutputStream(dest);
                        fo.write(fb.body);
                        fo.close();
                    }
                }
                if (!backedUp) {
                    Data.safetyBackup();
                    backedUp = true;
                }
                applied += applyItems(c, pack.optJSONObject("items"));
                have = n;
                state(c).edit().putInt("applied", n).apply();
            }
            return applied;
        } catch (Exception e) {
            String msg = String.valueOf(e.getMessage());
            state(c).edit().putString("lastError", msg.startsWith("NET") ? "انقطع الاتصال"
                    : msg.startsWith("BAD") ? "فشل التحقق من سلامة التحديث" : "تعذر فحص التحديثات").apply();
            return -1;
        }
    }

    public static String lastError(Context c) {
        return state(c).getString("lastError", "");
    }

    private static int applyItems(Context c, JSONObject items) throws Exception {
        if (items == null) {
            return 0;
        }
        int applied = 0;
        JSONObject am = obj(c, "appliedMap");
        suppress = true;
        synchronized (Data.class) {
            TreeMap<String, String> now = items(Data.overlayRef());
            Iterator<String> it = items.keys();
            while (it.hasNext()) {
                String k = it.next();
                JSONObject ch = items.getJSONObject(k);
                String cur = now.get(k);
                String curHash = cur == null ? null : sha256(cur.getBytes("UTF-8"));
                String prev = am.optString(k, null);
                boolean untouched = cur == null || (prev != null && prev.equals(curHash));
                if ("set".equals(ch.optString("op"))) {
                    String text = canon(ch.get("v"));
                    String h = sha256(text.getBytes("UTF-8"));
                    if (h.equals(curHash)) {
                        am.put(k, h);
                        continue;
                    }
                    if (!untouched) {
                        continue; // the user edited this item himself: his edit stays
                    }
                    setItem(k, ch.get("v"));
                    am.put(k, h);
                    applied++;
                } else {
                    if (cur != null && untouched) {
                        delItem(k);
                        applied++;
                    }
                    if (untouched) {
                        am.remove(k);
                    }
                }
            }
            if (applied > 0) {
                Data.save();
                Data.refreshTheme();
            }
        }
        suppress = false;
        putObj(c, "appliedMap", am);
        return applied;
    }

    // ----------------------------------------------------------------- UI hook

    private static Activity top;
    private static boolean showing;
    private static volatile boolean suppress;
    private static final android.os.Handler H = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final Runnable OFFER = new Runnable() {
        @Override
        public void run() {
            offer(top);
        }
    };

    /** Called once from Application.onCreate: remembers the visible activity. */
    public static void track(android.app.Application app) {
        appCtx = app.getApplicationContext();
        app.registerActivityLifecycleCallbacks(new android.app.Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityResumed(Activity a) {
                top = a;
                appCtx = a.getApplicationContext();
                if (autoOn() && System.currentTimeMillis() - lastKick > 180000L) {
                    lastKick = System.currentTimeMillis();
                    autoSchedule(8000L); // catches edits made while offline or before the last launch
                }
            }

            @Override
            public void onActivityPaused(Activity a) {
                if (top == a) {
                    top = null;
                }
            }

            @Override
            public void onActivityCreated(Activity a, android.os.Bundle b) {
            }

            @Override
            public void onActivityStarted(Activity a) {
            }

            @Override
            public void onActivityStopped(Activity a) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity a, android.os.Bundle b) {
            }

            @Override
            public void onActivityDestroyed(Activity a) {
            }
        });
    }

    /** Every overlay save lands here (Data.save): after an admin edit, ask about publishing. */
    public static void onSaved() {
        if (suppress) {
            return;
        }
        if (autoOn()) {
            autoSchedule(20000L); // debounce: a burst of edits becomes one publish
            return;
        }
        H.removeCallbacks(OFFER);
        H.postDelayed(OFFER, 1200);
    }

    // ----------------------------------------------------------------- automatic publishing (admin phone only)

    private static Context appCtx;
    private static volatile boolean autoRunning;
    private static volatile boolean booksDirty;
    private static int autoFails;
    private static long lastKick;

    /** Only the phone that holds the write token publishes by itself. */
    static boolean autoOn() {
        try {
            return appCtx != null && hasToken(appCtx)
                    && state(appCtx).getBoolean("autoPub", true);
        } catch (Throwable t) {
            return false;
        }
    }

    static void booksChanged() {
        booksDirty = true;
        if (autoOn()) {
            autoSchedule(20000L);
        }
    }

    private static void autoSchedule(long delay) {
        H.removeCallbacks(AUTO);
        H.postDelayed(AUTO, delay);
    }

    /** Human status for the publish screen: last automatic result. */
    static String autoStatus(Context c) {
        SharedPreferences s = state(c);
        String t = s.getString("autoStatus", "");
        long at = s.getLong("autoStatusAt", 0);
        if (t.length() == 0) {
            return autoOn() ? "النشر التلقائي يعمل" : "";
        }
        return "النشر التلقائي: " + t + (at > 0 ? " (" + new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                .format(new java.util.Date(at)) + ")" : "");
    }

    private static void setAutoStatus(String t) {
        if (appCtx != null) {
            state(appCtx).edit().putString("autoStatus", t).putLong("autoStatusAt", System.currentTimeMillis()).apply();
        }
    }

    private static void toast(final String t) {
        H.post(new Runnable() {
            @Override
            public void run() {
                try {
                    android.widget.Toast.makeText(appCtx, t, android.widget.Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private static final Runnable AUTO = new Runnable() {
        @Override
        public void run() {
            if (!autoOn()) {
                return;
            }
            if (autoRunning) {
                autoSchedule(15000L);
                return;
            }
            autoRunning = true;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    boolean retry = false;
                    try {
                        Context c = appCtx;
                        if (!UpdateJob.hasNet(c)) {
                            setAutoStatus("بانتظار الإنترنت");
                            retry = true;
                            return;
                        }
                        String err = publish(c, null);
                        boolean published = err == null;
                        if (err != null && err.startsWith("لا توجد تغييرات")) {
                            err = null;
                        }
                        if (err == null && booksDirty) {
                            String be = PublishBooks.publish(c, null);
                            if (be == null || be.startsWith("لا توجد كتب جديدة")) {
                                booksDirty = false;
                                published = published || be == null;
                            } else {
                                err = be;
                            }
                        }
                        if (err == null) {
                            autoFails = 0;
                            setAutoStatus(published ? "تم نشر آخر تعديل للمستخدمين" : "كل التعديلات منشورة");
                            if (published) {
                                toast("تم نشر تعديلك للمستخدمين");
                            }
                        } else {
                            retry = true;
                            if (autoFails++ == 0) {
                                toast("تعذّر النشر الآن، سيعاد تلقائيًا");
                            }
                            setAutoStatus("تعذّر: " + err + " — يعاد تلقائيًا");
                        }
                    } catch (Throwable t) {
                        retry = true;
                        setAutoStatus("تعذّر النشر، يعاد تلقائيًا");
                    } finally {
                        autoRunning = false;
                        if (retry) {
                            autoSchedule(Math.min(30L * 60000L, 30000L << Math.min(autoFails, 6)));
                        }
                    }
                }
            }).start();
        }
    };

    private static String stateKey(Context c) {
        TreeMap<String, String> cur = items(Data.overlayRef());
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, String> e : cur.entrySet()) {
            sb.append(e.getKey()).append('=').append(e.getValue()).append('\n');
        }
        return sha256(sb.toString().getBytes());
    }

    /** Asks "publish this update?" when there are unpublished admin changes. */
    public static void offer(final Activity a) {
        try {
            if (a == null || a instanceof PublishActivity || showing || a.isFinishing()
                    || !Data.adminSessionActive()) {
                return;
            }
            int n = pendingCount(a);
            final String key = stateKey(a);
            if (n == 0 || key.equals(state(a).getString("laterKey", ""))) {
                return;
            }
            final boolean noToken = !hasToken(a);
            ImgBuilder b = new ImgBuilder(a)
                    .setTitle("هل تنشر هذا التحديث للمستخدمين؟")
                    .setMessage(noToken ? "لازم تضيف التوكن الأول" : "التغييرات الجديدة: " + n)
                    .setNegativeButton("لاحقًا", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) {
                            state(a).edit().putString("laterKey", key).apply();
                        }
                    })
                    .setPositiveButton(noToken ? "افتح بطاقة النشر" : "نشر", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) {
                            Intent i = new Intent(a, PublishActivity.class);
                            if (!noToken) {
                                i.putExtra("go", true);
                            }
                            a.startActivity(i);
                        }
                    });
            AlertDialog dlg = b.create();
            dlg.setOnCancelListener(new DialogInterface.OnCancelListener() {
                @Override
                public void onCancel(DialogInterface d) {
                    state(a).edit().putString("laterKey", key).apply();
                }
            });
            dlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
                @Override
                public void onDismiss(DialogInterface d) {
                    showing = false;
                }
            });
            showing = true;
            dlg.show();
        } catch (Throwable ignored) {
            showing = false;
        }
    }
}
