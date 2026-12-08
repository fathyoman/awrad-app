package com.fathyoman.awrad;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * القرآن الكريم: the offline reader (design from Quran-Offline-Beautiful-2.html, supplied by the owner).
 * The reader page is a template in res/raw; the text is NOT the file's copy but the app's own
 * Tanzil Uthmani text (with waqf marks) from assets/quran, injected here off the UI thread.
 * Audio per ayah streams from everyayah.com, so it needs internet. Position syncs to Quran.savePosition.
 */
public class QuranActivity extends Activity {

    private android.view.View veil;
    private WebView web;
    private long t0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        t0 = System.currentTimeMillis();
        Quran.init(this);
        getWindow().setStatusBarColor(0xFF0B3D3A);
        getWindow().setNavigationBarColor(0xFF0B3D3A);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0B3D3A);
        web = new WebView(this);
        web.setBackgroundColor(0xFFF7F4EF);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setTextZoom(100);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setAllowFileAccess(false);
        web.addJavascriptInterface(new Br(), "AwQ");
        final String dbgJs = getIntent().getStringExtra("js");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return WebContent.intercept(r);
            }

            @Override
            public void onPageFinished(WebView v, String url) {
            Veil.hideOnDraw(v, veil);
                android.util.Log.i("AWQ", "pageFinished ms=" + (System.currentTimeMillis() - t0));
                if (dbgJs != null && dbgJs.length() > 0) {
                    v.evaluateJavascript(dbgJs, null);
                }
            }
        });
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.addView(root, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        veil = Veil.make(this, "القرآن");
        frame.addView(veil, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(frame);
        final int s0 = getIntent().getIntExtra("surah", 0);
        final int a0 = getIntent().getIntExtra("ayah", 0);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final String html = build(s0, a0);
                    android.util.Log.i("AWQ", "built ms=" + (System.currentTimeMillis() - t0));
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (web != null) {
                                web.loadDataWithBaseURL("https://quran.awrad.local/", html, "text/html", "UTF-8", null);
                                android.util.Log.i("AWQ", "open->load ms=" + (System.currentTimeMillis() - t0));
                            }
                        }
                    });
                } catch (Throwable e) {
                    android.util.Log.e("AWQ", "build failed", e);
                }
            }
        }).start();
    }

    private String raw(int id) throws Exception {
        InputStream in = getResources().openRawResource(id);
        ByteArrayOutputStream bo = new ByteArrayOutputStream(1 << 16);
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            bo.write(buf, 0, n);
        }
        in.close();
        return bo.toString("UTF-8");
    }

    /**
     * 1.416: the built page used to be cached under one fixed name, so a phone that opened the
     * reader on 1.372-1.374 kept rendering that old page (bottom "استمع للسورة" pill, no listen
     * button in the surah card) after every update, including 1.413. The cache name now carries
     * a hash of the template inside the APK, so a new template always rebuilds and old files go.
     */
    private String tplKey() {
        try {
            byte[] t = raw(R.raw.quran_tpl).getBytes("UTF-8");
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest(t);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                sb.append(String.format("%02x", h[i]));
            }
            return sb.toString();
        } catch (Throwable e) {
            return "v4";
        }
    }

    private String build(int s0, int a0) throws Exception {
        // the reader page with the text injected is cached once (about 1 MB), so later opens just read a file
        String key = tplKey();
        java.io.File cache = new java.io.File(getCacheDir(), "quran_reader_" + key + ".html");
        dropOldCaches(cache);
        String tpl;
        if (cache.exists() && cache.length() > 100000) {
            java.io.FileInputStream fi = new java.io.FileInputStream(cache);
            ByteArrayOutputStream bo = new ByteArrayOutputStream((int) cache.length());
            byte[] buf = new byte[65536];
            int n;
            while ((n = fi.read(buf)) > 0) {
                bo.write(buf, 0, n);
            }
            fi.close();
            tpl = bo.toString("UTF-8");
        } else {
            tpl = buildTemplate();
            try {
                java.io.File tmp = new java.io.File(getCacheDir(), "quran_reader_v2.tmp");
                java.io.FileOutputStream fo = new java.io.FileOutputStream(tmp);
                fo.write(tpl.getBytes("UTF-8"));
                fo.close();
                tmp.renameTo(cache);
            } catch (Throwable ignored) {
            }
        }
        int[] pos = Quran.position();
        return tpl.replace("__P__", pos == null ? "null" : "[" + pos[0] + "," + pos[1] + "]")
                .replace("__S0__", String.valueOf(Math.max(0, Math.min(114, s0))))
                .replace("__A0__", String.valueOf(Math.max(0, a0)))
                .replace("__SCSPD__", String.valueOf(Data.scrollSpeedMs()));
    }

    /** Removes reader pages built from an older template (any quran_reader_* that is not the live one). */
    private void dropOldCaches(java.io.File keep) {
        try {
            java.io.File[] fs = getCacheDir().listFiles();
            if (fs == null) {
                return;
            }
            for (int i = 0; i < fs.length; i++) {
                String n = fs[i].getName();
                if (n.startsWith("quran_reader_") && !fs[i].equals(keep)) {
                    fs[i].delete();
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private String buildTemplate() throws Exception {
        String tpl = raw(R.raw.quran_tpl);
        JSONArray meta = new JSONArray(raw(R.raw.qmeta));
        JSONArray all = new JSONArray();
        for (int s = 1; s <= meta.length(); s++) {
            JSONObject m = meta.getJSONObject(s - 1);
            JSONObject o = new JSONObject();
            o.put("n", m.getString("n"));
            o.put("e", m.getString("e"));
            o.put("t", m.getString("t"));
            o.put("ty", m.getString("ty"));
            JSONArray a = new JSONArray();
            int c = m.getInt("c");
            for (int i = 1; i <= c; i++) {
                String t = Quran.ayah(s, i);
                a.put(t == null ? "" : t);
            }
            o.put("a", a);
            all.put(o);
        }
        String json = all.toString().replace("</", "<\\/");
        /* 1.442: __SCSPD__ is NOT substituted here any more - this template is cached to disk, so a
           baked value froze the reader on whatever the speed was the first time. It is substituted
           in build(), on every open, from the current setting. */
        return tpl.replace("__QDATA__", json);
    }

    private volatile boolean dlRun;
    private volatile String dlFolder = "";
    private volatile String dlErr = "";
    private int[] counts;

    private java.io.File aDir(String folder) {
        return new java.io.File(getFilesDir(), "qaudio/" + folder);
    }

    private boolean okFolder(String f) {
        return f != null && f.matches("[A-Za-z0-9_\\-]{1,60}");
    }

    private int[] ayahCounts() {
        if (counts == null) {
            try {
                JSONArray meta = new JSONArray(raw(R.raw.qmeta));
                int[] c = new int[114];
                for (int i = 0; i < 114; i++) {
                    c[i] = meta.getJSONObject(i).getInt("c");
                }
                counts = c;
            } catch (Throwable e) {
                counts = new int[0];
            }
        }
        return counts;
    }

    private String dlInfoJson(String folder) {
        int files = 0;
        long bytes = 0;
        java.io.File[] fs = aDir(folder).listFiles();
        if (fs != null) {
            for (java.io.File x : fs) {
                if (x.getName().endsWith(".mp3") && x.length() > 0) {
                    files++;
                    bytes += x.length();
                }
            }
        }
        try {
            JSONObject o = new JSONObject();
            o.put("folder", folder);
            o.put("files", files);
            o.put("bytes", bytes);
            o.put("running", dlRun && folder.equals(dlFolder));
            o.put("err", dlRun ? "" : dlErr);
            return o.toString();
        } catch (Throwable e) {
            return "{}";
        }
    }

    private void pushInfo(final String folder) {
        final String js = "window.dlProg&&dlProg(" + JSONObject.quote(dlInfoJson(folder)) + ")";
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (web != null) {
                    web.evaluateJavascript(js, null);
                }
            }
        });
    }

    private boolean fetchOne(String folder, int s, int a) {
        String name = String.format(java.util.Locale.US, "%03d%03d", s, a);
        java.io.File dir = aDir(folder);
        dir.mkdirs();
        java.io.File out = new java.io.File(dir, name + ".mp3");
        if (out.exists() && out.length() > 0) {
            return true;
        }
        java.io.File part = new java.io.File(dir, name + ".part");
        for (int tries = 0; tries < 3 && dlRun; tries++) {
            java.net.HttpURLConnection c = null;
            try {
                c = (java.net.HttpURLConnection) new java.net.URL("https://everyayah.com/data/" + folder + "/" + name + ".mp3").openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(20000);
                if (c.getResponseCode() != 200) {
                    continue;
                }
                InputStream in = c.getInputStream();
                java.io.FileOutputStream fo = new java.io.FileOutputStream(part);
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    fo.write(buf, 0, n);
                }
                fo.close();
                in.close();
                if (part.length() > 0 && part.renameTo(out)) {
                    return true;
                }
            } catch (Throwable e) {
                // retry
            } finally {
                if (c != null) {
                    c.disconnect();
                }
            }
        }
        part.delete();
        return false;
    }

    private class Br {
        /** 1.428: a speed picked inside the reader is the same setting the settings screen shows. */
        @JavascriptInterface
        public void setScrollSpeed(int ms) {
            Data.setScrollSpeedMs(ms);
        }

        @JavascriptInterface
        public void openKhatma() {
            try {
                android.content.Intent i = new android.content.Intent(QuranActivity.this, ToolsActivity.class);
                i.putExtra(ToolsActivity.EXTRA_JS, "awShowKhatmaPlan()");
                startActivity(i);
            } catch (Throwable ignored) {
            }
        }

        @JavascriptInterface
        public String b64(String folder, int s, int a) {
            try {
                if (!okFolder(folder)) {
                    return "";
                }
                java.io.File f = new java.io.File(aDir(folder), String.format(java.util.Locale.US, "%03d%03d.mp3", s, a));
                if (!f.exists() || f.length() == 0 || f.length() > 4000000) {
                    return "";
                }
                java.io.FileInputStream fi = new java.io.FileInputStream(f);
                byte[] data = new byte[(int) f.length()];
                int off = 0;
                while (off < data.length) {
                    int n = fi.read(data, off, data.length - off);
                    if (n <= 0) {
                        break;
                    }
                    off += n;
                }
                fi.close();
                return off == data.length ? android.util.Base64.encodeToString(data, android.util.Base64.NO_WRAP) : "";
            } catch (Throwable e) {
                return "";
            }
        }

        @JavascriptInterface
        public String dlInfo(String folder) {
            return okFolder(folder) ? dlInfoJson(folder) : "{}";
        }

        @JavascriptInterface
        public void dlStart(final String folder) {
            if (!okFolder(folder) || dlRun) {
                return;
            }
            dlRun = true;
            dlFolder = folder;
            dlErr = "";
            new Thread(new Runnable() {
                @Override
                public void run() {
                    int[] c = ayahCounts();
                    int done = 0;
                    try {
                        outer:
                        for (int s = 1; s <= c.length; s++) {
                            for (int a = 1; a <= c[s - 1]; a++) {
                                if (!dlRun) {
                                    break outer;
                                }
                                if (!fetchOne(folder, s, a)) {
                                    if (dlRun) {
                                        dlErr = "انقطع التنزيل، تأكد من الاتصال ثم تابع";
                                    }
                                    dlRun = false;
                                    break outer;
                                }
                                if (++done % 25 == 0) {
                                    pushInfo(folder);
                                }
                            }
                        }
                    } catch (Throwable e) {
                        dlErr = "تعذّر التنزيل";
                    }
                    dlRun = false;
                    pushInfo(folder);
                }
            }).start();
        }

        @JavascriptInterface
        public void dlPause() {
            dlRun = false;
        }

        @JavascriptInterface
        public void dlRemove(String folder) {
            if (!okFolder(folder) || dlRun) {
                return;
            }
            java.io.File[] fs = aDir(folder).listFiles();
            if (fs != null) {
                for (java.io.File x : fs) {
                    x.delete();
                }
            }
            pushInfo(folder);
        }

        @JavascriptInterface
        public void pos(int s, int a) {
            try {
                if (s >= 1 && s <= 114) {
                    Quran.savePosition(s, a);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (web == null) {
            super.onBackPressed();
            return;
        }
        web.evaluateJavascript("(function(){try{if(view!=='home'){go('home');return 1}}catch(e){}return 0})()",
                new android.webkit.ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String v) {
                        if (!"1".equals(v)) {
                            finish();
                        }
                    }
                });
    }

    @Override
    protected void onDestroy() {
        dlRun = false;
        if (web != null) {
            web.loadUrl("about:blank");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
