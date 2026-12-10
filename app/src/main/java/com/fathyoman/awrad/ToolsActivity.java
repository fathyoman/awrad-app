package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.MutableContextWrapper;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;

import org.json.JSONObject;

/**
 * Hosts the full tools app (the earlier single-file Awrad web app, bundled offline in
 * assets/tools/index.html). One WebView is created and loaded in the background ahead of time
 * (warm), so tapping a menu row only runs a small "go to this section" call: no page load,
 * no flash. The jump is a function in the page itself, called once the page said it is ready.
 */
public class ToolsActivity extends Activity {
    /** Fathy 56404193: the name-scale boxes live inside the wird card as the same capsules as
     *  السنة/الشهر/هدف/العمر (class mchip, small label + bold value). Java sets window.__awNames first. */
    static final String NAMES_JS =
            "(function(){var d=window.__awNames;if(!d||!d.length)return;"
            + "var chips=document.querySelectorAll('[data-mchip]');if(!chips.length)return;"
            + "var row=null;for(var i=0;i<chips.length;i++){var p=chips[i].parentNode;"
            + "if(p&&p.offsetParent!==null){row=p;break}}if(!row)return;"
            + "var old=row.querySelectorAll('[data-awname]');for(var j=0;j<old.length;j++)old[j].parentNode.removeChild(old[j]);"
            + "for(var k=0;k<d.length;k++){var s=document.createElement('span');s.className='mchip mp-green';"
            + "s.setAttribute('data-awname','1');var sm=document.createElement('small');sm.textContent=d[k].n;"
            + "var b=document.createElement('b');b.textContent=String(d[k].v);s.appendChild(sm);s.appendChild(b);"
            + "row.appendChild(s)}})();";

    /** Tells the day-wird frame the names changed, so it recomputes at once instead of at its 2.5s timer. */
    static final String NAMES_NOTIFY_JS =
            "(function(){try{var f=document.getElementById('wirdFrame');"
            + "if(f&&f.contentWindow)f.contentWindow.postMessage({type:'aw:names'},'*');}catch(e){}})();";

    /** Re-pushes the name-scale match after the user edits his name (nothing used to call this). */
    static void refreshNames() {
        final WebView v = sWeb;
        if (v == null) {
            return;
        }
        v.post(new Runnable() {
            @Override
            public void run() {
                pushNames(v);
            }
        });
    }

    /** Pushes the user's name-scale match into the wird card capsules, computing it if needed. */
    static void pushNames(final WebView v) {
        try {
            final String user = Data.username();
            if (user == null || user.length() == 0) {
                return;
            }
            NameScale.Match m = NameScale.cached(user);
            if (m == null) {
                NameScale.ensure(user, new Runnable() {
                    @Override
                    public void run() {
                        if (sWeb != null) {
                            sWeb.post(new Runnable() {
                                @Override
                                public void run() {
                                    pushNames(sWeb);
                                }
                            });
                        }
                    }
                });
                return;
            }
            StringBuilder sb = new StringBuilder("window.__awNames=[");
            for (int i = 0; i < m.names.length; i++) {
                if (i > 0) {
                    sb.append(',');
                }
                sb.append("{\"n\":").append(JSONObject.quote(m.names[i]))
                        .append(",\"v\":").append(m.values[i]).append('}');
            }
            sb.append("];");
            v.evaluateJavascript(sb.toString() + NAMES_JS + NAMES_NOTIFY_JS, null);
        } catch (Throwable ignored) {
        }
    }

    static final String TIP_FIX = "(function(){var t=document.getElementById('daySurahTip');if(!t||t.__awFix)return;t.__awFix=1;\nfunction adm(){try{return !!(window.AwBridge&&AwBridge.isAdmin&&AwBridge.isAdmin())}catch(e){return false}}\nfunction nz(s){return String(s).replace(/\\s+/g,' ').trim()}\nfunction fix(){\n if(!adm()){if(t.style.display!=='none')t.style.display='none';return}\n if(t.style.display==='none')t.style.display='block';\n var l=t.querySelectorAll('li');\n for(var i=0;i<l.length;i++){var li=l[i],b=li.firstElementChild;if(!b||b.tagName!=='B')continue;var br=b.nextSibling;if(!br||br.nodeName!=='BR')continue;\n  var n=br.nextSibling,rest='',ns=[];while(n){rest+=n.textContent;ns.push(n);n=n.nextSibling}\n  if(rest&&nz(rest)===nz(b.textContent)){br.parentNode.removeChild(br);for(var k=0;k<ns.length;k++)ns[k].parentNode.removeChild(ns[k])}}\n}\nfix();try{new MutationObserver(fix).observe(t,{childList:true,subtree:true})}catch(e){}\nsetInterval(fix,2500);\n})();";
    static final String EXTRA_JS = "js";
    private static final int BG = 0xFF04140E;
    private static final int REQ_FILE = 7311;

    private static WebView sWeb;

    /** The home screen runs at a smaller density; tools text must keep its size, so zoom the text back up. */
    private static void keepTextSize(android.app.Activity a) {
        try {
            // Read the ratio from the WebView's own pinned context, not the host Activity.
            // The host screen runs at 0.66 density, and reading it set textZoom 152 on the
            // inline path, which is not the 1.404 state (measured: dpi 420, fontScale 1.0,
            // textZoom 100). The pinned context reports the device density, so r = 1 -> 100.
            android.content.Context c = sWeb != null ? sWeb.getContext() : a;
            float r = c.getResources().getDisplayMetrics().densityDpi
                    / (float) android.util.DisplayMetrics.DENSITY_DEVICE_STABLE;
            sWeb.getSettings().setTextZoom(r < .99f ? Math.round(100f / r) : 100);
        } catch (Throwable ignored) { }
    }

    /** The tools page must render at the phone's own density and font scale, whatever screen hosts it.
     *  MenuActivity pins density to 0.66 and fontScale to 1.18 for its chrome; without this pin the
     *  page text comes out ~1.8x and overlaps (Fathy 56430292 / prayer page in 1.405).
     *  Central: every host screen goes through this wrapper, so a new screen cannot forget the pin. */
    private static final class PinnedCtx extends MutableContextWrapper {
        private Context pinned;

        PinnedCtx(Context base) {
            super(base);
        }

        @Override
        public void setBaseContext(Context base) {
            super.setBaseContext(base);
            pinned = null;
        }

        private Context pin() {
            Context b = getBaseContext();
            if (b == null) {
                return null;
            }
            if (pinned == null) {
                try {
                    android.content.res.Configuration cfg = new android.content.res.Configuration(
                            b.getResources().getConfiguration());
                    cfg.fontScale = 1f;
                    cfg.densityDpi = android.util.DisplayMetrics.DENSITY_DEVICE_STABLE;
                    pinned = b.createConfigurationContext(cfg);
                } catch (Throwable e) {
                    pinned = b;
                }
            }
            return pinned;
        }

        @Override
        public android.content.res.Resources getResources() {
            Context p = pin();
            return p == null ? super.getResources() : p.getResources();
        }

        @Override
        public android.content.res.AssetManager getAssets() {
            Context p = pin();
            return p == null ? super.getAssets() : p.getAssets();
        }
    }


    /** Diagnostics for the 1.405 page-scale regression: what the WebView really renders at. */
    static void logMetrics(String where, WebView w) {
        try {
            android.util.DisplayMetrics dm = w.getResources().getDisplayMetrics();
            float fs = w.getResources().getConfiguration().fontScale;
            String m = "AWTOOLS " + where + " densityDpi=" + dm.densityDpi
                    + " density=" + dm.density + " scaled=" + dm.scaledDensity
                    + " fontScale=" + fs + " textZoom=" + w.getSettings().getTextZoom();
            android.util.Log.i("AWRTOOLS", m);
            Data.log(m);
        } catch (Throwable e) {
            android.util.Log.i("AWRTOOLS", "logMetrics failed " + e);
        }
    }

    private static MutableContextWrapper sCtx;
    private static boolean sReady;
    private static ToolsActivity sCur;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private ValueCallback<Uri[]> chooser;
    static ValueCallback<Uri[]> sChooser;

    /** Runs JS in the warm tools page (UI thread). Calls back with null when it is not ready. */
    static void evalJs(String js, final ValueCallback<String> cb) {
        try {
            if (sWeb != null && sReady) {
                sWeb.evaluateJavascript(js, cb);
                return;
            }
        } catch (Throwable ignored) {
        }
        cb.onReceiveValue(null);
    }

    /** Pulls the pages queued from the page menu into the daily-wird app, when it is loaded. */
    static void pullWirdAdds() {
        try {
            if (sWeb != null && sReady) {
                sWeb.evaluateJavascript(
                        "try{window.awWirdPullAdds&&window.awWirdPullAdds()}catch(e){}", null);
            }
        } catch (Throwable ignored) {
        }
    }

    static Activity sInline;
    static FrameLayout sLayer;
    static boolean sInlineOpen;
    static String sPending;

    static Activity host() {
        return sInline != null ? sInline : sCur;
    }

    /** Opens the tools app inline over the home screen: no new activity, no cover fade.
     *  The page stays attached (invisible) so a tap only runs the section jump. */
    static void inlineShow(final Activity a, FrameLayout layer, String js) {
        warm(a.getApplicationContext());
        sInline = a;
        sLayer = layer;
        sCtx.setBaseContext(a);
        keepTextSize(a);
        logMetrics("host", sWeb);
        if (sWeb.getParent() != layer) {
            if (sWeb.getParent() instanceof ViewGroup) {
                ((ViewGroup) sWeb.getParent()).removeView(sWeb);
            }
            layer.addView(sWeb, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        sWeb.setAlpha(1f);
        sWeb.onResume();
        sInlineOpen = true;
        sPending = js;
        sT0 = android.os.SystemClock.uptimeMillis();
        showSpinner(layer);
        layer.setTranslationX(0f);
        layer.setVisibility(View.VISIBLE);
        if (sReady) {
            inlineRun();
        }
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (sInlineOpen) {
                    inlineReveal();
                }
            }
        }, 900);
    }

    /** Loads the page and parks it (invisible, paused) in the layer ahead of the first tap. */
    static void inlinePrepare(Activity a, FrameLayout layer) {
        try {
            inlinePrepare0(a, layer);
        } catch (Throwable e) {
            Data.log("tools prepare failed: " + e);
        }
    }

    private static void inlinePrepare0(Activity a, FrameLayout layer) {
        if (sInlineOpen || sCur != null) {
            return;
        }
        warm(a.getApplicationContext());
        sInline = a;
        sLayer = layer;
        sCtx.setBaseContext(a);
        keepTextSize(a);
        logMetrics("host", sWeb);
        if (sWeb.getParent() != layer) {
            if (sWeb.getParent() instanceof ViewGroup) {
                ((ViewGroup) sWeb.getParent()).removeView(sWeb);
            }
            layer.addView(sWeb, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            sWeb.setAlpha(1f);
        }
    }

    static void inlineRun() {
        if (sPending == null || sWeb == null) {
            inlineReveal();
            return;
        }
        String code = sPending;
        sPending = null;
        sWeb.evaluateJavascript("window.__awGo(" + JSONObject.quote(code) + ");", null);
        sWeb.postDelayed(new Runnable() { public void run() { pushNames(sWeb); } }, 600);
    }

    /** Saves whatever box is being edited on the open tools page (star menu: حفظ التعديل). */
    static void saveEdits(final Activity a) {
        if (!sInlineOpen || sWeb == null) {
            android.widget.Toast.makeText(a, "لا يوجد تعديل مفتوح", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        String js = "(function(){var n=0;function go(d){try{"
                + "d.querySelectorAll('.aw-geb-save:not(.hidden)').forEach(function(b){b.click();n++;});"
                + "d.querySelectorAll('[contenteditable=\"true\"]').forEach(function(e){"
                + "e.dispatchEvent(new Event('input',{bubbles:true}));n++;});}catch(e){}}"
                + "go(document);"
                + "try{window.dispatchEvent(new Event('pagehide'));}catch(e){}return n;})()";
        sWeb.evaluateJavascript(js, new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String v) {
                boolean none = v == null || v.equals("0") || v.equals("null");
                android.widget.Toast.makeText(a, none ? "لا يوجد تعديل مفتوح" : "تم حفظ التعديل",
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });
    }

    static long sT0;
    static final float PARK_X = 12000f;

    /** True when the tools page is the thing on screen (its own actions apply). */
    static boolean webAvailable(Activity a) {
        return sWeb != null && ((a instanceof MenuActivity && sInlineOpen) || a instanceof ToolsActivity);
    }

    static void runWeb(String js) {
        if (sWeb != null) {
            sWeb.evaluateJavascript(js, null);
        }
    }

    static void runWebCb(String js, ValueCallback<String> cb) {
        if (sWeb != null) {
            sWeb.evaluateJavascript(js, cb);
        }
    }

    static void inlineReveal() {
        if (sT0 != 0) {
            Data.log("tools open: " + (android.os.SystemClock.uptimeMillis() - sT0) + " ms to reveal");
            sT0 = 0;
        }
        if (sWeb != null) {
            sWeb.setAlpha(1f);
        }
        hideSpinner();
    }

    private static FrameLayout sSpin;

    /** Opaque native cover with a spinner: instant feedback on the tap, and the page underneath
     *  keeps drawing at full alpha so it can paint its first frame while covered. */
    private static void showSpinner(FrameLayout layer) {
        try {
            if (sSpin == null || sSpin.getContext() != layer.getContext()) {
                FrameLayout c = new FrameLayout(layer.getContext());
                c.setBackgroundColor(0xFF04140E);
                android.widget.ProgressBar p = new android.widget.ProgressBar(layer.getContext());
                p.setIndeterminate(true);
                p.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xFFD5B36A));
                int d = (int) (44 * layer.getResources().getDisplayMetrics().density);
                FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(d, d);
                plp.gravity = android.view.Gravity.CENTER;
                c.addView(p, plp);
                sSpin = c;
            }
            if (sSpin.getParent() instanceof ViewGroup) {
                ((ViewGroup) sSpin.getParent()).removeView(sSpin);
            }
            layer.addView(sSpin, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            sSpin.setVisibility(View.VISIBLE);
        } catch (Throwable ignored) {
        }
    }

    private static void hideSpinner() {
        try {
            if (sSpin != null) {
                sSpin.setVisibility(View.GONE);
            }
        } catch (Throwable ignored) {
        }
    }

    static Runnable sOnClosed;

    static void inlineClose() {
        if (!sInlineOpen) {
            return;
        }
        sInlineOpen = false;
        hideSpinner();
        Compass.stop();
        if (sWeb != null) {
            sWeb.setAlpha(1f);
            sWeb.onPause();
        }
        if (sLayer != null) {
            // parked off-screen but still VISIBLE: the page keeps its surface and raster, so the next
            // open does not have to re-draw a 5 MB page from nothing
            sLayer.setTranslationX(PARK_X);
        }
        if (sOnClosed != null) {
            Runnable r = sOnClosed;
            sOnClosed = null;
            MAIN.post(r);
        }
    }

    static void inlineDetach(Activity a) {
        if (sInline == a) {
            if (sWeb != null && sWeb.getParent() instanceof ViewGroup) {
                ((ViewGroup) sWeb.getParent()).removeView(sWeb);
            }
            if (sCtx != null) {
                sCtx.setBaseContext(a.getApplicationContext());
            }
            sInline = null;
            sLayer = null;
            sInlineOpen = false;
        }
    }

    static void inlineResult(int req, int res, Intent data) {
        if (req == REQ_FILE && sChooser != null) {
            sChooser.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            sChooser = null;
        }
    }
    private View cover;
    private String pending;

    /** Creates and loads the page in the background if that has not happened yet. */
    static void warm(Context app) {
        if (sWeb != null) {
            return;
        }
        sCtx = new PinnedCtx(app.getApplicationContext());
        sReady = false;
        WebView w = new WebView(sCtx);
        w.setBackgroundColor(BG);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        // جسر النسخة الاحتياطية: localStorage بتاع الصفحة يوصل لملف النسخة (2.04)
        w.addJavascriptInterface(new WebStore.Bridge(app), "AwStore");
        s.setAllowFileAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setTextZoom(100);
        logMetrics("warm", w);
        // pinch zoom up to 200% (the page allows it in its viewport meta); no +/- buttons on screen
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        w.addJavascriptInterface(new Bridge(), "AwBridge");
        w.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return WebContent.intercept(r);
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                android.util.Log.i("AWRTOOLS", "AWRTOOLS page=" + url + " title=" + v.getTitle()
                        + " dpi=" + v.getResources().getDisplayMetrics().densityDpi
                        + " fontScale=" + v.getResources().getConfiguration().fontScale
                        + " textZoom=" + v.getSettings().getTextZoom() + " scrollY=" + v.getScrollY());
                logMetrics("finished", v);
                Skin.applyWeb(v);
                v.evaluateJavascript(TIP_FIX, null);
                pushNames(v); // Fathy 46630690: day-wird box admin only, duplicate line removed
                pullWirdAdds(); // a page added from the menu is queued while this page is off screen
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String u = r.getUrl().toString();
                if (u.startsWith("file:///android_asset/") || u.startsWith("about:")
                        || u.startsWith("blob:") || u.startsWith("data:")) {
                    return false;
                }
                try {
                    Intent i = new Intent(Intent.ACTION_VIEW, r.getUrl());
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    v.getContext().startActivity(i);
                } catch (Exception e) {
                    // no handler
                }
                return true;
            }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onJsAlert(WebView v, String url, String msg, final JsResult r) {
                if (host() == null) {
                    r.confirm();
                    return true;
                }
                new ImgBuilder(host()).setMessage(msg)
                        .setPositiveButton("حسنًا", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int x) {
                                r.confirm();
                            }
                        }).setOnCancelListener(new DialogInterface.OnCancelListener() {
                            public void onCancel(DialogInterface d) {
                                r.cancel();
                            }
                        }).show();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView v, String url, String msg, final JsResult r) {
                if (host() == null) {
                    r.cancel();
                    return true;
                }
                new ImgBuilder(host()).setMessage(msg)
                        .setPositiveButton("موافق", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int x) {
                                r.confirm();
                            }
                        }).setNegativeButton("إلغاء", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int x) {
                                r.cancel();
                            }
                        }).setOnCancelListener(new DialogInterface.OnCancelListener() {
                            public void onCancel(DialogInterface d) {
                                r.cancel();
                            }
                        }).show();
                return true;
            }

            @Override
            public boolean onJsPrompt(WebView v, String url, String msg, String def,
                    final JsPromptResult r) {
                if (host() == null) {
                    r.cancel();
                    return true;
                }
                final EditText in = new EditText(host());
                in.setText(def == null ? "" : def);
                new ImgBuilder(host()).setMessage(msg).setView(in)
                        .setPositiveButton("موافق", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int x) {
                                r.confirm(in.getText().toString());
                            }
                        }).setNegativeButton("إلغاء", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int x) {
                                r.cancel();
                            }
                        }).setOnCancelListener(new DialogInterface.OnCancelListener() {
                            public void onCancel(DialogInterface d) {
                                r.cancel();
                            }
                        }).show();
                return true;
            }

            @Override
            public boolean onConsoleMessage(ConsoleMessage m) {
                try {
                    if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                        Diag.jsError(m.message(), m.sourceId(), m.lineNumber());
                    }
                } catch (Throwable ignored) {
                }
                return true;
            }

            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb,
                    FileChooserParams p) {
                Activity a = host();
                if (a == null) {
                    return false;
                }
                if (sChooser != null) {
                    sChooser.onReceiveValue(null);
                }
                sChooser = cb;
                try {
                    a.startActivityForResult(p.createIntent(), REQ_FILE);
                } catch (Exception e) {
                    sChooser = null;
                    return false;
                }
                return true;
            }
        });
        sWeb = w;
        loadWhenReady(w);
    }

    /** يحمّل الصفحة بعد انتهاء فحص المحتوى الجاري (بحد أقصى 8 ثوانٍ)، فتُفتح دائمًا
     *  بالحزمة المثبّتة بدل حزمة قديمة تحتاج إعادة تشغيل العملية. */
    private static void loadWhenReady(final WebView w) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                ContentUpdater.waitForCheck(8000);
                w.post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            w.loadUrl("file:///android_asset/tools/index.html");
                        } catch (Throwable ignored) {
                        }
                    }
                });
            }
        }, "aw-page-load").start();
    }

    /** بعد تثبيت حزمة محتوى جديدة: الصفحة المحمّلة تُحدَّث في مكانها. */
    static void contentInstalled() {
        final WebView w = sWeb;
        if (w == null) {
            return;
        }
        w.post(new Runnable() {
            @Override
            public void run() {
                try {
                    w.reload();
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private static boolean sPre;

    /**
     * The daily-wird and daily-wisdom sections each live in a big iframe that used to be built the first
     * time they were opened (the slow part). Build both in the background, a few seconds after the page is
     * ready and one after the other, so opening them is only a show/hide. Same look; also logs open timings.
     */
    static void prewarmSections() {
        if (sPre || sWeb == null) {
            return;
        }
        sPre = true;
        try {
            java.io.InputStream in = sWeb.getContext().getResources().openRawResource(R.raw.awpatch);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
            }
            in.close();
            final String patch = bo.toString("UTF-8");
            MAIN.postDelayed(new Runnable() {
                @Override
                public void run() {
                    evalJs(patch + ";1", new ValueCallback<String>() {
                        @Override
                        public void onReceiveValue(String v) {
                        }
                    });
                }
            }, 1200);
        } catch (Throwable ignored) {
        }
        final String hook = "(function(){if(window.__awt)return;window.__awt=1;var o=window.switchTab;"
                + "if(typeof o!=='function')return;window.switchTab=function(t){var s=performance.now();"
                + "var a=(typeof wirdFrameLoaded!=='undefined'&&wirdFrameLoaded);"
                + "var r=o.apply(this,arguments);requestAnimationFrame(function(){requestAnimationFrame(function(){"
                + "console.log('AWT '+t+' '+Math.round(performance.now()-s)+'ms wirdPre='+a);});});return r;};})();1";
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                evalJs(hook + ";try{ensureWirdFrame()}catch(e){};1", new ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String v) {
                    }
                });
            }
        }, 3500);
    }

    /** Frees the warm page (low memory). Not while it is on screen. */
    static void release() {
        if (sWeb != null && sCur == null && !sInlineOpen) {
            try {
                sWeb.destroy();
            } catch (Throwable ignored) {
            }
            sWeb = null;
            sReady = false;
            sPre = false;
        }
    }

    /** Called by the page (JS thread). */
    static class Bridge {
        /** 2.04: محرك صوت واحد للصفحة (سماع الورد). */
        private static android.speech.tts.TextToSpeech sTts;

        @JavascriptInterface
        public String favPages() {
            try {
                org.json.JSONArray src = Extras.favs(), out = new org.json.JSONArray();
                for (int i = 0; i < src.length(); i++) {
                    String id = src.optString(i);
                    out.put(new org.json.JSONObject().put("id", id).put("label", Data.pageLabel(id)));
                }
                return out.toString();
            } catch (Throwable e) {
                return "[]";
            }
        }

        @JavascriptInterface
        public void favOpen(final String id) {
            final Activity a = host();
            if (a == null) {
                return;
            }
            a.runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        a.startActivity(new Intent(a, PageActivity.class).putExtra("page", id));
                    } catch (Throwable ignored) { }
                }
            });
        }

        @JavascriptInterface
        public void favRemove(String id) {
            try {
                if (Extras.isFav(id)) {
                    Extras.toggleFav(id);
                }
            } catch (Throwable ignored) { }
        }

        /** «إضافة إلى الورد اليومي»: the pages PageActivity queued, as [{id,label}].
         *  The queue is left in place until the wird app acks the page it added. */
        @JavascriptInterface
        public String wirdAdds() {
            try {
                Activity a = host();
                return WirdAdd.peek(a != null ? a : Extras.app());
            } catch (Throwable e) {
                return "[]";
            }
        }

        /** The wird app added (or already had) this page: drop it from the queue. */
        @JavascriptInterface
        public void wirdAddsAck(String ids) {
            try {
                Activity a = host();
                WirdAdd.clear(a != null ? a : Extras.app(), ids);
            } catch (Throwable ignored) {
            }
        }

        /** Opens one page from a box on the daily-wird page; back returns to the wird page. */
        @JavascriptInterface
        public void wirdOpen(final String id) {
            final Activity a = host();
            if (a == null || id == null || id.length() == 0) {
                return;
            }
            a.runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        a.startActivity(new Intent(a, PageActivity.class).putExtra("page", id));
                    } catch (Throwable ignored) { }
                }
            });
        }

        @JavascriptInterface
        public String locFix() {
            return GeoLoc.snapshot(host());
        }

        @JavascriptInterface
        public boolean compassStart() {
            try {
                return Compass.start(Extras.app());
            } catch (Throwable e) {
                return false;
            }
        }

        @JavascriptInterface
        public void compassStop() {
            Compass.stop();
        }

        @JavascriptInterface
        public void planProgress(int done, int total) {
            try {
                java.util.Calendar k = java.util.Calendar.getInstance();
                Extras.app().getSharedPreferences("awrad_widget", Context.MODE_PRIVATE).edit()
                        .putInt("done", done).putInt("total", total)
                        .putString("day", k.get(java.util.Calendar.YEAR) + "-" + k.get(java.util.Calendar.DAY_OF_YEAR))
                        .putString("src", "planner").apply();
                AwWidgets.refreshWird(Extras.app());
            } catch (Throwable e) {
                // ignore
            }
        }

        /** 2.04: عدّاد النهاردة من صفحة «وردي اليومي» — يغذّي ويجت «ورد النهاردة». */
        @JavascriptInterface
        public void wirdProgress(int done, int total) {
            try {
                java.util.Calendar k = java.util.Calendar.getInstance();
                Extras.app().getSharedPreferences("awrad_widget", Context.MODE_PRIVATE).edit()
                        .putInt("done", done).putInt("total", total)
                        .putString("day", k.get(java.util.Calendar.YEAR) + "-" + k.get(java.util.Calendar.DAY_OF_YEAR))
                        .putString("src", "wird").apply();
                AwWidgets.refreshWird(Extras.app());
            } catch (Throwable e) {
                // ignore
            }
        }

        /** 2.04: سماع الورد — نفس محرك الصوت (TextToSpeech) اللي بيقرأ تنبيه الصلاة. */
        @JavascriptInterface
        public void speak(final String text) {
            final Activity a = host();
            if (a == null || text == null || text.trim().length() == 0) {
                return;
            }
            final String t = text.trim();
            a.runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        if (sTts == null) {
                            sTts = new android.speech.tts.TextToSpeech(a, new android.speech.tts.TextToSpeech.OnInitListener() {
                                public void onInit(int st) {
                                    try {
                                        if (st != android.speech.tts.TextToSpeech.SUCCESS || sTts == null) {
                                            return;
                                        }
                                        try {
                                            sTts.setLanguage(new java.util.Locale("ar"));
                                        } catch (Throwable ignored) {
                                        }
                                        sTts.speak(t, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "awwird");
                                    } catch (Throwable ignored) {
                                    }
                                }
                            });
                        } else {
                            sTts.speak(t, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "awwird");
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
        }

        @JavascriptInterface
        public void speakStop() {
            final Activity a = host();
            if (a == null) {
                return;
            }
            a.runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        if (sTts != null) {
                            sTts.stop();
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
        }

        @JavascriptInterface
        public void openSurah(final int n) {
            try {
                final Activity a = host();
                if (a != null) {
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            Intent i = new Intent(a, QuranActivity.class);
                            i.putExtra("surah", n);
                            a.startActivity(i);
                        }
                    });
                }
            } catch (Throwable ignored) {
            }
        }

        @JavascriptInterface
        public void openSufi() {
            try {
                final Activity a = host();
                if (a != null) {
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            a.startActivity(new Intent(a, SufiGuideActivity.class));
                        }
                    });
                }
            } catch (Throwable ignored) {
            }
        }

        @JavascriptInterface
        public void publish() {
            try {
                final Activity a = host();
                if (a != null) {
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            a.startActivity(new Intent(a, PublishActivity.class));
                        }
                    });
                }
            } catch (Throwable ignored) {
            }
        }

        @JavascriptInterface
        public void openMaqamat() {
            try {
                final Activity a = host();
                if (a != null) {
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            a.startActivity(new Intent(a, SufiGuideActivity.class).putExtra("p", "maqamat"));
                        }
                    });
                }
            } catch (Throwable ignored) {
            }
        }

        /** Arms system alarms for the Hijri reminders; returns exact / inexact / error. */
        @JavascriptInterface
        public String hjAlarms(String json) {
            try {
                return HijriAlarm.set(host() != null ? host().getApplicationContext() : Extras.app(), json);
            } catch (Throwable e) {
                return "error";
            }
        }

        /** 1.414: timed notification for one wird (id = wird id). weekdaysCsv uses Calendar days (1 = Sunday); empty = every day. */
        @JavascriptInterface
        public String wirdRemind(String id, String title, int hour, int minute, String weekdaysCsv, String date) {
            try {
                org.json.JSONObject o = Extras.makeNotif("wird:" + id, title == null ? "" : title,
                        "حان وقت ورد: " + (title == null ? "" : title), "clock", 0, hour, minute, "");
                if (weekdaysCsv != null && weekdaysCsv.trim().length() > 0) {
                    org.json.JSONArray a = new org.json.JSONArray();
                    for (String p : weekdaysCsv.split(",")) {
                        a.put(Integer.parseInt(p.trim()));
                    }
                    o.put("weekdays", a);
                }
                if (date != null && date.length() > 0) {
                    o.put("date", date);
                }
                Extras.putNotif(o);
                return "ok";
            } catch (Throwable e) {
                return "error";
            }
        }

        @JavascriptInterface
        public void wirdRemindClear(String id) {
            try {
                Extras.removeNotif("wird:" + id);
            } catch (Throwable ignored) {
            }
        }

        /** Asks for the notification permission (Android 13+). Returns granted / asked / denied. */
        @JavascriptInterface
        public String hjPerm() {
            try {
                final Activity a = host();
                if (a == null) {
                    return "denied";
                }
                if (Build.VERSION.SDK_INT >= 33) {
                    if (a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                            != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        MAIN.post(new Runnable() {
                            @Override
                            public void run() {
                                a.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 79);
                            }
                        });
                        return "asked";
                    }
                }
                return "granted";
            } catch (Throwable e) {
                return "denied";
            }
        }

        /** Opens the system screen where exact alarms can be allowed (Android 12 and 13). */
        @JavascriptInterface
        public void hjExactSettings() {
            try {
                final Activity a = host();
                if (a != null && Build.VERSION.SDK_INT >= 31) {
                    a.startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            android.net.Uri.parse("package:" + a.getPackageName())));
                }
            } catch (Throwable ignored) {
            }
        }

        @JavascriptInterface
        public void ready() {
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    sReady = true;
                    if (sInlineOpen) {
                        inlineRun();
                    } else if (sCur != null) {
                        sCur.runPending();
                    }
                }
            });
        }

        @JavascriptInterface
        public boolean isAdmin() {
            try {
                return Data.adminSessionActive();
            } catch (Throwable e) {
                return false;
            }
        }

        /** True on a copy transferred to another person (restricted home, no Thursday dua). */
        @JavascriptInterface
        public boolean restrictedCopy() {
            try {
                return Data.isRestrictedCopy();
            } catch (Throwable e) {
                return false;
            }
        }

        @JavascriptInterface
        public void openMyAwrad() {
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    Activity a = sInline != null ? sInline : sCur;
                    if (a != null) {
                        a.startActivity(new Intent(a, MyAwradActivity.class));
                    }
                }
            });
        }

        @JavascriptInterface
        public void shown() {
            prewarmSections();
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    if (sInlineOpen) {
                        inlineReveal();
                    } else if (sCur != null) {
                        sCur.reveal();
                    }
                }
            });
        }

        @JavascriptInterface
        public void close() {
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    if (sInlineOpen) {
                        inlineClose();
                    } else if (sCur != null) {
                        sCur.finish();
                    }
                }
            });
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        sCur = this;
        pending = getIntent().getStringExtra(EXTRA_JS);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        warm(getApplicationContext());
        if (sWeb.getParent() instanceof ViewGroup) {
            ((ViewGroup) sWeb.getParent()).removeView(sWeb);
        }
        sCtx.setBaseContext(this);
        keepTextSize(this);
        logMetrics("activity", sWeb);
        root.addView(sWeb, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // Same colour as the page: hides the page for the instant the section switches.
        cover = new View(this);
        cover.setBackgroundColor(BG);
        root.addView(cover, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        sWeb.onResume();
        if (sReady) {
            runPending();
        }
        // Safety: never leave the cover up.
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                reveal();
            }
        }, 4000);
    }

    private void runPending() {
        if (pending == null || sWeb == null) {
            reveal();
            return;
        }
        String code = pending;
        pending = null;
        sWeb.evaluateJavascript("window.__awGo(" + JSONObject.quote(code) + ");", null);
        sWeb.postDelayed(new Runnable() { public void run() { pushNames(sWeb); } }, 600);
    }

    private void reveal() {
        if (cover != null && cover.getVisibility() == View.VISIBLE) {
            cover.animate().alpha(0f).setDuration(140).withEndAction(new Runnable() {
                @Override
                public void run() {
                    if (cover != null) {
                        cover.setVisibility(View.GONE);
                    }
                }
            }).start();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE && chooser != null) {
            chooser.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            chooser = null;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    protected void onPause() {
        super.onPause();
        Compass.stop();
        if (sWeb != null) {
            sWeb.onPause();
        }
    }

    @Override
    protected void onResume() {
        Skin.applyWeb(sWeb);
        super.onResume();
        if (sWeb != null) {
            sWeb.onResume();
        }
        pullWirdAdds();
        // the page may still be finishing its load when the user comes back: pull once more
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                pullWirdAdds();
            }
        }, 1500);
    }

    @Override
    protected void onDestroy() {
        if (sCur == this) {
            sCur = null;
        }
        if (sWeb != null && sWeb.getParent() instanceof ViewGroup) {
            ((ViewGroup) sWeb.getParent()).removeView(sWeb);
        }
        if (sCtx != null) {
            sCtx.setBaseContext(getApplicationContext());
        }
        super.onDestroy();
    }
}
