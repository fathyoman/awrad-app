package com.fathyoman.awrad;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** Shows the bundled "الأولياء وآل البيت" guide (with its images) full screen, offline. */
public class AwliyaActivity extends Activity {

    private android.view.View veil;

    private WebView w;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        w = new WebView(this);
        w.setBackgroundColor(Color.parseColor("#06201a"));
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setTextZoom(100);
        // fast first paint: text first, images right after the page is ready
        s.setLoadsImagesAutomatically(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        w.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return WebContent.intercept(r);
            }

            @Override
            public void onPageFinished(WebView v, String url) {
            Veil.hideOnDraw(v, veil);
                Skin.applyWeb(v);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String u = r.getUrl().toString();
                if (u.startsWith("file:///android_asset/") || u.startsWith("about:")
                        || u.startsWith("data:") || u.startsWith("blob:")) {
                    return false;
                }
                try {
                    Intent i = new Intent(Intent.ACTION_VIEW, r.getUrl());
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } catch (Exception e) {
                    // no handler
                }
                return true;
            }
        });
        FrameLayout wrap = new FrameLayout(this);
        wrap.addView(w, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        StarFab.attach(this, wrap);
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.addView(wrap, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        veil = Veil.make(this, "العروسية");
        frame.addView(veil, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(frame);
                w.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public void close() {
                runOnUiThread(new Runnable() {
                    public void run() {
                        finish();
                    }
                });
            }
            /** Admin-only card delete (edit A): ids kept in a local list that survives content packs and app updates. */
            /** 1.415: the three Sufi buttons that used to sit in the chains page now live inside this page. */
            @android.webkit.JavascriptInterface
            public void openMaqamat() {
                runOnUiThread(new Runnable() {
                    public void run() {
                        startActivity(new Intent(AwliyaActivity.this, SufiGuideActivity.class).putExtra("p", "maqamat"));
                    }
                });
            }

            @android.webkit.JavascriptInterface
            public void openGuide() {
                runOnUiThread(new Runnable() {
                    public void run() {
                        startActivity(new Intent(AwliyaActivity.this, SufiGuideActivity.class));
                    }
                });
            }

            @android.webkit.JavascriptInterface
            public void openChains() {
                runOnUiThread(new Runnable() {
                    public void run() {
                        Intent i = new Intent(AwliyaActivity.this, ToolsActivity.class);
                        i.putExtra(ToolsActivity.EXTRA_JS, "awOpenTool('awShowSufi')");
                        startActivity(i);
                    }
                });
            }

            @android.webkit.JavascriptInterface
            public boolean admin() {
                return Data.adminSessionActive();
            }

            @android.webkit.JavascriptInterface
            public String deleted() {
                return AwlDeleted.json(AwliyaActivity.this);
            }

            @android.webkit.JavascriptInterface
            public boolean del(String id) {
                return Data.adminSessionActive() && AwlDeleted.add(AwliyaActivity.this, id);
            }

            @android.webkit.JavascriptInterface
            public boolean restore(String id) {
                return Data.adminSessionActive() && AwlDeleted.remove(AwliyaActivity.this, id);
            }

            @android.webkit.JavascriptInterface
            public boolean restoreAll() {
                return Data.adminSessionActive() && AwlDeleted.clear(AwliyaActivity.this);
            }
        }, "AwlBridge");
        String id = getIntent().getStringExtra("id");
        w.loadUrl("file:///android_asset/awliya/index.html" + (id != null ? "#id=" + android.net.Uri.encode(id) : ""));
        final String[] dbgs = { getIntent().getStringExtra("js"), getIntent().getStringExtra("js2") };
        for (int k = 0; k < 2; k++) {
            final String dbg = dbgs[k];
            if (dbg == null) continue;
            w.postDelayed(new Runnable() {
                public void run() {
                    w.evaluateJavascript(dbg, new android.webkit.ValueCallback<String>() {
                        public void onReceiveValue(String v) {
                            android.util.Log.i("AWLDBG", String.valueOf(v));
                        }
                    });
                }
            }, 9000 + 8000 * k);
        }
    }

    @Override
    public void onBackPressed() {
        if (w == null) {
            super.onBackPressed();
            return;
        }
        w.evaluateJavascript("window.awlBack&&awlBack()", new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String v) {
                if (!"true".equals(v)) {
                    finish();
                }
            }
        });
    }

    @Override
    protected void onDestroy() {
        if (w != null) {
            w.destroy();
        }
        super.onDestroy();
    }
}
