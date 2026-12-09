package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Map;

/**
 * شاشة المكتبة العلمية والروحانية: الأقسام الاثنا عشر، استيراد كتب PDF/TXT
 * من ملفات المستخدم، فهرس المؤلفات والمراجع مرتبًا حسب المؤلف، البحث في
 * العناوين والملاحظات وداخل الكتب النصية، وبطاقة كل كتاب ببيانات المصدر
 * والطبعة وعلاماته وملاحظاته. القارئ الداخلي في BookReaderActivity.
 * المكتبة تبدأ فارغة عمدًا: لا يُضاف أي محتوى إلا باستيراد المستخدم.
 */
public class LibraryActivity extends Activity {

    private static final int REQ_IMPORT = 77;

    private LinearLayout box;
    private String cat; // null = home (shelves), else a shelf key
    private boolean index; // فهرس المؤلفات والمراجع view
    private boolean adv; // بحث متقدم view
    private WebView web; // صفحة الوراق (42609878)
    private java.util.List<JSONObject> remote; // كتب فهرس التنزيل (awrad-books)
    private boolean loadingDl;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        t0 = System.currentTimeMillis();
        try {
            Data.init(this);
            Extras.init(this);
            Theme.init(this);
            cat = getIntent().getStringExtra("cat");
            index = getIntent().getBooleanExtra("index", false);
            build();
        } catch (Throwable e) {
            Data.saveCrash(e);
            setContentView(Ui.text(this, "تعذر فتح المكتبة", 18f, Ui.GOLD));
        }
    }

    private FrameLayout veil;
    private long t0;

    private void build() {
        FrameLayout root = new FrameLayout(this);
        Theme.apply(root);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // the home page (WebView) draws its own header, buttons and actions; other modes keep the native header
        if (index || cat != null || adv) {
            column.addView(header());
        }

        web = null;
        if (!index && cat == null && !adv) {
            // الرئيسية: صفحة «مكتبة الوراق» داخل WebView. النافذة تُعرض أولاً ثم يُبنى الـ WebView
            // وتُحمّل الصفحة بعد أول إطار، حتى لا يتأخر ظهور الشاشة ببنائه.
            setContentView(root);
            Data.log("lib t frame=" + (System.currentTimeMillis() - t0));
            // إطار فوري: عنوان ومؤشر تحميل يظهران قبل الرف بدل شاشة بيضاء
            veil = new FrameLayout(this);
            veil.setBackgroundColor(Theme.bgTop());
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setGravity(Gravity.CENTER);
            box.addView(Ui.text(this, "المكتبة", 20f, Theme.GOLD));
            box.addView(new android.widget.ProgressBar(this));
            veil.addView(box, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER));
            root.addView(veil, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            StarFab.attach(this, root);
            final LinearLayout colRef = column;
            root.post(new Runnable() {
                @Override
                public void run() {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    Data.log("lib t webview=" + (System.currentTimeMillis() - t0));
                    WebView w = new WebView(LibraryActivity.this);
                    web = w;
                    android.webkit.WebSettings st = w.getSettings();
                    st.setJavaScriptEnabled(true);
                    st.setDomStorageEnabled(true);
                    st.setTextZoom(100);
                    w.setWebViewClient(new WebViewClient() {
                        @Override
                        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest r) {
                            return WebContent.intercept(r);
                        }

                        @Override
                        public void onPageFinished(WebView view, String url) {
                            Data.log("lib t page=" + (System.currentTimeMillis() - t0));
                            injectLib();
                            Skin.applyWeb(view);
                        }
                    });
                    w.addJavascriptInterface(new LibBridge(), "AwLib");
                    colRef.addView(w, new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
                    w.loadUrl("file:///android_asset/library/warraq.html");
                }
            });
            // الرف يعرض أيضًا كتب فهرس التنزيل حتى لا يبدو فارغًا (42832077)
            if (remote == null) {
                BookCatalog.fetchIndex(this, new BookCatalog.IndexCb() {
                    @Override
                    public void on(java.util.List<JSONObject> items, String err) {
                        if (remote == null) {
                            remote = new java.util.ArrayList<JSONObject>();
                        }
                        remote.clear();
                        remote.addAll(items);
                        precacheCovers();
                        injectLib();
                    }
                });
            }
            return;
        }

        ScrollView scroll = new ScrollView(this);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 14);
        box.setPadding(pad, Ui.dp(this, 4), pad, Ui.dp(this, 24));
        scroll.addView(box);
        column.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        StarFab.attach(this, root);

        if (index) {
            showIndex();
        } else if (cat != null) {
            showShelf();
        } else {
            showAdvSearch();
        }
    }

    /** بيانات المكتبة الحقيقية لصفحة الوراق: الرفوف والكتب وقائمة القراءة والوضع الليلي. */
    /** Library effects run only while the shelf page is on screen: off when a book opens, another screen covers it, or the app goes to background. */
    private void fx(boolean on) {
        if (web == null) {
            return;
        }
        try {
            web.evaluateJavascript("try{awLibFx(" + on + ")}catch(e){}", null);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onPause() {
        fx(false);
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        fx(true);
    }

    @Override
    protected void onStop() {
        fx(false);
        super.onStop();
    }

    private void injectLib() {
        if (web == null) {
            return;
        }
        try {
            JSONObject data = new JSONObject();
            JSONArray shelves = new JSONArray();
            for (Library.Cat c : Library.cats()) {
                if (Library.count(c.key) == 0) {
                    continue;
                }
                JSONObject sh = new JSONObject();
                sh.put("id", c.key);
                sh.put("n", c.label);
                shelves.put(sh);
            }
            JSONArray books = new JSONArray();
            for (JSONObject b : Library.books()) {
                String id = b.optString("id");
                JSONObject o = new JSONObject();
                o.put("id", id);
                o.put("t", b.optString("title"));
                o.put("a", b.optString("author"));
                o.put("cat", b.optString("cat"));
                o.put("k", Library.catLabel(b.optString("cat")));
                o.put("ed", b.optString("edition"));
                o.put("src", b.optString("source"));
                o.put("pages", b.optInt("pages"));
                o.put("type", b.optString("type"));
                o.put("m", Library.marks(id).length());
                o.put("nt", Library.notesCount(id));
                o.put("cv", b.optString("cover"));
                o.put("cvid", b.optString("cid"));
                books.put(o);
            }
            // كتب الفهرس غير المنزّلة تظهر على الرف بشارة تنزيل (42832077)
            JSONArray rem = new JSONArray();
            if (remote != null) {
                for (JSONObject b : remote) {
                    String cid = b.optString("id");
                    boolean dl = false;
                    for (JSONObject lb : Library.books()) {
                        if (cid.equals(lb.optString("cid"))) {
                            dl = true;
                            break;
                        }
                    }
                    if (dl) {
                        continue;
                    }
                    JSONObject o = new JSONObject();
                    o.put("id", cid);
                    o.put("t", b.optString("title"));
                    o.put("a", b.optString("author"));
                    o.put("cat", b.optString("cat"));
                    o.put("k", Library.catLabel(b.optString("cat")));
                    o.put("sz", b.optLong("size"));
                    o.put("at", b.optString("desc").length() > 0 ? b.optString("desc") : b.optString("attr"));
                    o.put("ed", b.optString("edition"));
                    o.put("src", b.optString("source"));
                    o.put("cv", b.optString("cover"));
                    o.put("cvid", cid);
                    o.put("r", true);
                    rem.put(o);
                    boolean have = false;
                    for (int i = 0; i < shelves.length(); i++) {
                        if (shelves.getJSONObject(i).optString("id").equals(b.optString("cat"))) {
                            have = true;
                            break;
                        }
                    }
                    if (!have) {
                        for (Library.Cat c : Library.cats()) {
                            if (c.key.equals(b.optString("cat"))) {
                                JSONObject sh = new JSONObject();
                                sh.put("id", c.key);
                                sh.put("n", c.label);
                                shelves.put(sh);
                                break;
                            }
                        }
                    }
                }
            }
            data.put("remote", rem);
            data.put("shelves", shelves);
            data.put("books", books);
            data.put("saved", new JSONArray(Library.readingList()));
            data.put("dark", Theme.dark());
            data.put("admin", Data.adminSessionActive());
            // ثيم التطبيق الحالي: الصفحة ترث ألوان الإعدادات بدل لوحتها القديمة
            JSONObject th = new JSONObject();
            th.put("bgT", hex(Theme.bgTop()));
            th.put("bgB", hex(Theme.bgBottom()));
            th.put("cardT", hex(Theme.cardTop()));
            th.put("cardB", hex(Theme.cardBottom()));
            th.put("fg", hex(Theme.text()));
            th.put("dim", hex(Theme.textDim()));
            th.put("acc", hex(Theme.accent()));
            th.put("gold", hex(Theme.GOLD));
            String fn = Data.themeString("font", "yyyy.ttf");
            java.io.File imp = new java.io.File(getFilesDir(), "fonts/" + fn);
            th.put("font", imp.exists() ? "file://" + imp.getAbsolutePath()
                    : "file:///android_asset/fonts/" + fn);
            data.put("theme", th);
            web.evaluateJavascript("try{awLibInit(" + data.toString() + ")}catch(e){}", null);
            Data.log("lib t inject=" + (System.currentTimeMillis() - t0) + " json=" + data.toString().length());
            // طبقة التحميل تُشال بردّ من الصفحة نفسها بعد الرسم، لا بمؤقت
            web.evaluateJavascript("try{requestAnimationFrame(function(){requestAnimationFrame("
                    + "function(){try{AwLib.ready()}catch(e){}})})}catch(e){try{AwLib.ready()}catch(e){}}", null);
            // سرعة: الكروت خارج الشاشة لا تُحسب ولا تُرسم، والصور تُفك عند الحاجة فقط
            web.evaluateJavascript("try{"
                    + "var st=document.createElement('style');"
                    + "st.textContent='.bk{content-visibility:auto;contain-intrinsic-size:auto 260px;"
                    + "contain:layout style paint}.srow,.board{contain:layout style paint}"
                    + "img{content-visibility:auto}';"
                    + "document.head.appendChild(st);"
                    + "for(var i=0;i<document.images.length;i++){var e=document.images[i];"
                    + "e.loading='lazy';e.decoding='async';}"
                    + "}catch(e){}", null);
        } catch (Throwable e) {
            Data.log("lib inject: " + e);
        }
    }

    /** جسر صفحة الوراق: فتح القارئ، بطاقة بيانات الكتاب (مشرف)، وحفظ قائمة القراءة. */
    private class LibBridge {
        /** تصل من الصفحة بعد ما الرف يرسم أول إطار فعلي. */
        @JavascriptInterface
        public void ready() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (veil != null) {
                        veil.setVisibility(View.GONE);
                    }
                }
            });
        }

        /** edit 5 page actions: back, import, download books (with the download-all confirmation), index, advanced search, new book. */
        @JavascriptInterface
        public void back() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    finish();
                }
            });
        }

        @JavascriptInterface
        public void importBook() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "text/plain"});
                    startActivityForResult(i, REQ_IMPORT);
                }
            });
        }

        @JavascriptInterface
        public void downloadBooks() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    BookCatalog.show(LibraryActivity.this, new Runnable() {
                        @Override
                        public void run() {
                            build();
                        }
                    });
                }
            });
        }

        @JavascriptInterface
        public void index() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    LibraryActivity.this.index = true;
                    build();
                }
            });
        }

        @JavascriptInterface
        public void adv() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    LibraryActivity.this.adv = true;
                    build();
                }
            });
        }

        @JavascriptInterface
        public void newBook() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (Data.adminSessionActive()) {
                        newBookDialog();
                    }
                }
            });
        }

        @JavascriptInterface
        public void open(final String id) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Intent i = new Intent(LibraryActivity.this, BookReaderActivity.class);
                    i.putExtra("book", id);
                    startActivity(i);
                }
            });
        }

        @JavascriptInterface
        public void edit(final String id) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    for (JSONObject b : Library.books()) {
                        if (id != null && id.equals(b.optString("id"))) {
                            bookSheet(b);
                            return;
                        }
                    }
                }
            });
        }

        @JavascriptInterface
        public void saveList(final String json) {
            Library.setReadingList(json);
        }

        /** lib-107: مسار الغلاف المخزّن محليًا لكتاب فهرس، أو فارغًا قبل اكتمال جلبه. */
        @JavascriptInterface
        public String coverPath(String id) {
            java.io.File f = coverFile(id);
            return f.isFile() && f.length() > 0 ? "file://" + f.getAbsolutePath() : "";
        }

        /** batch-e4 (Fathy): ضغطة على كتاب غير منزّل: نزّله بتقدّم واضح ثم افتحه فورًا. */
        @JavascriptInterface
        public void openSmart(final String id) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (loadingDl || remote == null) {
                        return;
                    }
                    for (final JSONObject b : remote) {
                        if (id == null || !id.equals(b.optString("id"))) {
                            continue;
                        }
                        loadingDl = true;
                        final android.app.ProgressDialog pd = new android.app.ProgressDialog(LibraryActivity.this);
                        pd.setTitle("تنزيل «" + b.optString("title") + "»");
                        pd.setMessage("جاري التنزيل…");
                        pd.setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL);
                        pd.setMax(100);
                        pd.setCancelable(false);
                        pd.show();
                        final long total = b.optLong("size");
                        final android.os.Handler hh = new android.os.Handler(android.os.Looper.getMainLooper());
                        BookCatalog.downloadBook(LibraryActivity.this, b, new Narr.Progress() {
                            @Override
                            public void bytes(final long n) {
                                hh.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (total > 0) {
                                            pd.setProgress((int) Math.min(100, n * 100 / total));
                                            pd.setMessage((n / 1048576L) + " من " + (total / 1048576L) + " م.ب");
                                        } else {
                                            pd.setMessage("جاري التنزيل… (" + (n / 1048576L) + " م.ب)");
                                        }
                                    }
                                });
                            }
                        }, new Runnable() {
                            @Override
                            public void run() {
                                loadingDl = false;
                                try {
                                    pd.dismiss();
                                } catch (Throwable ignored) {
                                }
                                String localId = null;
                                for (JSONObject lb : Library.books()) {
                                    if (b.optString("id").equals(lb.optString("cid"))) {
                                        localId = lb.optString("id");
                                        break;
                                    }
                                }
                                if (localId != null) {
                                    injectLib();
                                    Intent i = new Intent(LibraryActivity.this, BookReaderActivity.class);
                                    i.putExtra("book", localId);
                                    startActivity(i);
                                } else {
                                    injectLib();
                                    if (web != null) {
                                        web.evaluateJavascript("try{awLibBusyDone('" + id + "')}catch(e){}", null);
                                    }
                                }
                            }
                        });
                        return;
                    }
                }
            });
        }

        @JavascriptInterface
        public void download(final String id) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (loadingDl || remote == null) {
                        return;
                    }
                    for (final JSONObject b : remote) {
                        if (id != null && id.equals(b.optString("id"))) {
                            loadingDl = true;
                            Toast.makeText(LibraryActivity.this, "جاري تنزيل «" + b.optString("title") + "»...",
                                    Toast.LENGTH_SHORT).show();
                            BookCatalog.downloadBook(LibraryActivity.this, b, new Runnable() {
                                @Override
                                public void run() {
                                    loadingDl = false;
                                    injectLib();
                                    // حدّد النسخة المحلية بعد التنزيل
                                    for (JSONObject lb : Library.books()) {
                                        if (b.optString("id").equals(lb.optString("cid"))) {
                                            if (web != null) {
                                                web.evaluateJavascript("try{awLibSelect('"
                                                        + lb.optString("id") + "')}catch(e){}", null);
                                            }
                                            break;
                                        }
                                    }
                                }
                            });
                            return;
                        }
                    }
                }
            });
        }
    }

    /** lib-107: أغلفة الفهرس تجلب مرة واحدة وتُخزّن في الكاش؛ الأرشيف يخدم صورًا صغيرة. */
    private java.io.File coverFile(String id) {
        return new java.io.File(getCacheDir(), "covers/"
                + String.valueOf(id == null ? "" : id).replaceAll("[^A-Za-z0-9._-]", "_") + ".img");
    }

    private volatile boolean coversRunning;

    private void precacheCovers() {
        if (coversRunning || remote == null) {
            return;
        }
        coversRunning = true;
        final java.util.List<JSONObject> snap = new java.util.ArrayList<JSONObject>(remote);
        new Thread(new Runnable() {
            @Override
            public void run() {
                for (final JSONObject b : snap) {
                    final String cid = b.optString("id");
                    String url = b.optString("cover");
                    if (cid.length() == 0 || url.length() == 0) {
                        continue;
                    }
                    final java.io.File f = coverFile(cid);
                    if (f.isFile() && f.length() > 0) {
                        continue;
                    }
                    try {
                        f.getParentFile().mkdirs();
                        java.io.File tmp = new java.io.File(f.getParentFile(), f.getName() + ".tmp");
                        Narr.fetch(url, tmp, null);
                        if (tmp.length() > 1000) {
                            tmp.renameTo(f);
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    if (web != null) {
                                        web.evaluateJavascript("try{awLibCover('" + cid
                                                + "','file://" + f.getAbsolutePath() + "')}catch(e){}", null);
                                    }
                                }
                            });
                        } else {
                            tmp.delete();
                        }
                    } catch (Throwable e) {
                        Data.log("cover " + cid + ": " + e);
                    }
                }
                coversRunning = false;
            }
        }, "awrad-covers").start();
    }

    private static String hex(int c) {
        return String.format("#%06X", 0xFFFFFF & c);
    }

    /** وضع البحث المتقدم: خانة البحث القديمة (عناوين + ملاحظات + داخل الكتب النصية). */
    private void showAdvSearch() {
        box.removeAllViews();
        addSearchRow();
        TextView hint = Ui.text(this,
                "البحث هنا يشمل العناوين والملاحظات وداخل الكتب النصية، ويفتح النتيجة على صفحتها.",
                13f, Theme.textDim());
        hint.setGravity(Gravity.RIGHT);
        hint.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 10));
        box.addView(hint);
    }

    private View header() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Ui.dp(this, 14);
        bar.setPadding(pad, Ui.dp(this, 12), pad, Ui.dp(this, 2));
        outer.addView(bar);

        String title = index ? "فهرس المؤلفات والمراجع"
                : adv ? "بحث متقدم"
                : cat != null ? Library.catLabel(cat) : "المكتبة";
        TextView t = Ui.text(this, title, 22f, Theme.text());
        t.setTypeface(Data.typeface());
        bar.addView(t, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (cat != null || index || adv) {
            TextView back = Ui.chip(this, "المكتبة", Theme.withAlpha(Theme.accent(), 0x25));
            back.setTextColor(Theme.text());
            back.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    cat = null;
                    index = false;
                    adv = false;
                    build();
                }
            });
            bar.addView(back);
        } else {
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = new LinearLayout(this);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            chips.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            chips.setPadding(pad, 0, pad, Ui.dp(this, 6));
            hs.addView(chips);
            outer.addView(hs);
            bar = chips;
            TextView add = Ui.chip(this, "+ استيراد كتاب", Theme.withAlpha(Theme.accent(), 0x35));
            add.setTextColor(Theme.text());
            if (Data.adminSessionActive()) {
                TextView create = Ui.chip(this, "+ كتاب جديد", Theme.withAlpha(Theme.accent(), 0x35));
                create.setTextColor(Theme.text());
                create.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        newBookDialog();
                    }
                });
                chips.addView(create);
            }
            add.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    i.putExtra(Intent.EXTRA_MIME_TYPES,
                            new String[]{"application/pdf", "text/plain"});
                    startActivityForResult(i, REQ_IMPORT);
                }
            });
            bar.addView(add);
            TextView dl = Ui.chip(this, "\u062a\u0646\u0632\u064a\u0644 \u0627\u0644\u0643\u062a\u0628", Theme.withAlpha(Theme.accent(), 0x35));
            dl.setTextColor(Theme.text());
            dl.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    BookCatalog.show(LibraryActivity.this, new Runnable() {
                        @Override
                        public void run() {
                            build();
                        }
                    });
                }
            });
            bar.addView(dl);
            TextView ix = Ui.chip(this, "الفهرس", Theme.withAlpha(Theme.accent(), 0x35));
            ix.setTextColor(Theme.text());
            ix.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    index = true;
                    build();
                }
            });
            bar.addView(ix);
            TextView as = Ui.chip(this, "بحث متقدم", Theme.withAlpha(Theme.accent(), 0x35));
            as.setTextColor(Theme.text());
            as.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    adv = true;
                    build();
                }
            });
            bar.addView(as);
        }
        return outer;
    }

    // ------------------------------------------------------------------ home

    private void addSearchRow() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.card(this));
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 12);
        card.setPadding(pad, Ui.dp(this, 4), pad, Ui.dp(this, 4));

        final EditText q = new EditText(this);
        q.setHint("ابحث في المكتبة…");
        q.setHintTextColor(Theme.textDim());
        q.setTextColor(Theme.text());
        q.setTextSize(15f);
        q.setTypeface(Data.typeface());
        q.setBackgroundColor(0x00000000);
        q.setSingleLine(true);
        q.setInputType(InputType.TYPE_CLASS_TEXT);
        card.addView(q, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView go = Ui.chip(this, "بحث", Theme.withAlpha(Theme.accent(), 0x35));
        go.setTextColor(Theme.text());
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSearch(q.getText().toString());
            }
        });
        card.addView(go);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 8), 0, Ui.dp(this, 10));
        box.addView(card, lp);
    }

    private void showSearch(String query) {
        box.removeAllViews();
        TextView back = Ui.chip(this, "‹ رجوع", Theme.withAlpha(Theme.accent(), 0x25));
        back.setTextColor(Theme.text());
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                build();
            }
        });
        box.addView(back);

        String trimmed = query == null ? "" : query.trim();
        if (trimmed.isEmpty()) {
            return;
        }

        List<Library.Hit> hits = Library.searchLibrary(trimmed);
        int insideCount = 0;
        for (JSONObject b : Library.books()) {
            List<Library.Hit> in = Library.searchInBook(b, trimmed);
            for (Library.Hit h : in) {
                hits.add(h);
                insideCount++;
            }
        }

        TextView res = Ui.text(this,
                hits.isEmpty() ? "لا نتائج لـ «" + trimmed + "»"
                        : "النتائج: " + hits.size()
                        + (insideCount > 0 ? " (منها " + insideCount + " داخل الكتب)" : ""),
                14f, Theme.textDim());
        res.setGravity(Gravity.RIGHT);
        res.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6));
        box.addView(res);

        for (final Library.Hit h : hits) {
            String label = h.bookTitle + (h.page > 0 ? " · ص " + (h.page + 1) : "");
            LinearLayout card = resultCard(label, h.excerpt, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent i = new Intent(LibraryActivity.this, BookReaderActivity.class);
                    i.putExtra("book", h.bookId);
                    i.putExtra("page", h.page);
                    startActivity(i);
                }
            });
            box.addView(card);
        }
    }

    private LinearLayout resultCard(String title, String sub, View.OnClickListener click) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.card(this));
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 14);
        card.setPadding(pad, Ui.dp(this, 12), pad, Ui.dp(this, 12));

        TextView t = Ui.text(this, title, 16f, Theme.text());
        t.setTypeface(Data.typeface());
        t.setGravity(Gravity.RIGHT);
        card.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = Ui.text(this, sub, 13f, Theme.textDim());
            s.setGravity(Gravity.RIGHT);
            card.addView(s);
        }
        if (click != null) {
            card.setOnClickListener(click);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
        card.setLayoutParams(lp);
        return card;
    }

    // ------------------------------------------------------------------ shelf

    private void showShelf() {
        box.removeAllViews();
        List<JSONObject> books = Library.booksIn(cat);
        if (books.isEmpty()) {
            TextView empty = Ui.text(this, "لا كتب في هذا القسم بعد.", 15f, Theme.textDim());
            empty.setGravity(Gravity.RIGHT);
            empty.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
            box.addView(empty);
        }
        for (final JSONObject b : books) {
            String author = b.optString("author").trim();
            String sub = (author.isEmpty() ? "بدون مؤلف محدد" : author)
                    + " · " + b.optInt("pages") + " صفحة"
                    + (Library.TYPE_PDF.equals(b.optString("type")) ? " · PDF" : " · نصي");
            box.addView(resultCard(b.optString("title"), sub, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    bookSheet(b);
                }
            }));
        }
    }

    /** بطاقة الكتاب: بيانات المصدر والطبعة + الإجراءات. */
    private void bookSheet(final JSONObject b) {
        final String id = b.optString("id");
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        final EditText title = field(fields, "العنوان", b.optString("title"));
        final EditText author = field(fields, "المؤلف", b.optString("author"));
        final EditText source = field(fields, "المصدر", b.optString("source"));
        final EditText edition = field(fields, "الطبعة", b.optString("edition"));

        String info = "القسم: " + Library.catLabel(b.optString("cat"))
                + " · الصفحات: " + b.optInt("pages")
                + " · العلامات: " + Library.marks(id).length()
                + " · الملاحظات: " + Library.noteCount(id);

        if (b.optString("attr").length() > 0) {
            TextView at = new TextView(this);
            at.setText(b.optString("attr"));
            at.setTextSize(12f);
            at.setPadding(0, Ui.dp(this, 10), 0, 0);
            at.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            fields.addView(at);
        }
        ImgBuilder bld = new ImgBuilder(this)
                .setTitle(info)
                .setView(fields)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        try {
                            b.put("title", title.getText().toString().trim());
                            b.put("author", author.getText().toString().trim());
                            b.put("source", source.getText().toString().trim());
                            b.put("edition", edition.getText().toString().trim());
                            Library.saveBook(b);
                        } catch (Exception ignored) {
                        }
                        build();
                    }
                })
                .setNeutralButton("قراءة", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        Intent i = new Intent(LibraryActivity.this, BookReaderActivity.class);
                        i.putExtra("book", id);
                        startActivity(i);
                    }
                });
        if (Data.adminSessionActive()) {
            bld.setNegativeButton("حذف", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int w) {
                    new ImgBuilder(LibraryActivity.this)
                            .setTitle("حذف هذا الكتاب؟")
                            .setMessage(b.optString("title")
                                    + "\n\nالملف بيتشال من المكتبة ومن تخزين التطبيق، "
                                    + "والعلامات والملاحظات وموضع القراءة بيتشالوا معاه. "
                                    + "الحذف نهائي ومفيش تراجع.")
                            .setNegativeButton("إلغاء", null)
                            .setPositiveButton("حذف", new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d2, int w2) {
                                    Library.deleteBook(id);
                                    Toast.makeText(LibraryActivity.this, "حُذف الكتاب",
                                            Toast.LENGTH_SHORT).show();
                                    build();
                                }
                            }).show();
                }
            });
        }
        bld.show();
    }

    private EditText field(LinearLayout box, String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(Theme.textDim());
        e.setTextColor(Theme.text());
        e.setTextSize(15f);
        e.setTypeface(Data.typeface());
        e.setSingleLine(true);
        e.setText(value);
        box.addView(e);
        return e;
    }

    // ------------------------------------------------------------------ index

    private void showIndex() {
        box.removeAllViews();
        Map<String, List<JSONObject>> byAuthor = Library.byAuthor();
        if (byAuthor.isEmpty()) {
            TextView empty = Ui.text(this, "لا مؤلفات بعد. استورد كتابًا أولًا.",
                    15f, Theme.textDim());
            empty.setGravity(Gravity.RIGHT);
            empty.setPadding(0, Ui.dp(this, 12), 0, 0);
            box.addView(empty);
            return;
        }
        for (Map.Entry<String, List<JSONObject>> e : byAuthor.entrySet()) {
            TextView head = Ui.text(this, e.getKey() + " (" + e.getValue().size() + ")",
                    17f, Theme.accent());
            head.setTypeface(Data.typeface());
            head.setGravity(Gravity.RIGHT);
            head.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
            box.addView(head);
            for (final JSONObject b : e.getValue()) {
                box.addView(resultCard(b.optString("title"),
                        Library.catLabel(b.optString("cat"))
                                + (b.optString("edition").isEmpty() ? ""
                                : " · " + b.optString("edition")),
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                bookSheet(b);
                            }
                        }));
            }
        }
    }

    // ------------------------------------------------------------------ import

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQ_IMPORT || result != RESULT_OK || data == null
                || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        String name = "book";
        try {
            Cursor c = getContentResolver().query(uri, null, null, null, null);
            if (c != null) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0 && c.moveToFirst()) {
                    name = c.getString(idx);
                }
                c.close();
            }
        } catch (Exception ignored) {
        }
        final String fname = name;
        pickCat(cat, new CatPick() {
            @Override
            public void onPick(String key) {
                finishImport(uri, fname, key);
            }
        });
    }

    private void finishImport(Uri uri, String name, String pickedCat) {
        String id = Library.importBook(this, uri, name, pickedCat);
        if (id == null) {
            Toast.makeText(this, "تعذر الاستيراد: الملف ليس PDF أو نصًا صالحًا",
                    Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, "أُضيف الكتاب إلى المكتبة", Toast.LENGTH_SHORT).show();
        final JSONObject b = Library.book(id);
        if (b == null) {
            build();
            return;
        }
        if (!Data.adminSessionActive()) {
            bookSheet(b); // املأ المؤلف والمصدر والطبعة فورًا
            return;
        }
        new ImgBuilder(this)
                .setTitle("الكتاب ده للمستخدم العام ولا للمطور؟")
                .setCancelable(false)
                .setPositiveButton("للمستخدم العام", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        try {
                            b.put("vis", "pub");
                        } catch (Exception ignored) {
                        }
                        Library.saveBook(b);
                        bookSheet(b);
                    }
                })
                .setNegativeButton("للمطور والمشرف فقط", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        try {
                            b.put("vis", "dev");
                        } catch (Exception ignored) {
                        }
                        Library.saveBook(b);
                        bookSheet(b);
                    }
                })
                .show();
    }

    // ------------------------------------------------------------------ sections & create

    private interface CatPick {
        void onPick(String key);
    }

    private void pickCat(String current, final CatPick cb) {
        final java.util.List<Library.Cat> cats = Library.cats();
        String[] labels = new String[cats.size() + 1];
        for (int i = 0; i < cats.size(); i++) {
            labels[i] = cats.get(i).label;
        }
        labels[cats.size()] = "+ قسم جديد…";
        new ImgBuilder(this)
                .setTitle("قسم الكتاب")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        if (w == cats.size()) {
                            newCatDialog(cb);
                        } else {
                            cb.onPick(cats.get(w).key);
                        }
                    }
                })
                .show();
    }

    private void newCatDialog(final CatPick cb) {
        final EditText input = new EditText(this);
        input.setHint("اسم القسم الجديد");
        input.setGravity(Gravity.RIGHT);
        new ImgBuilder(this)
                .setTitle("قسم جديد")
                .setView(input)
                .setPositiveButton("إضافة", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String name = input.getText().toString().trim();
                        if (name.length() == 0) {
                            return;
                        }
                        cb.onPick(Library.addCat(name));
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    /** Fathy 42907129: create a book inside the app (admin); lands on the shelf at once. */
    private void newBookDialog() {
        final LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 16);
        fields.setPadding(pad, pad / 2, pad, 0);

        final EditText title = new EditText(this);
        title.setHint("عنوان الكتاب");
        title.setGravity(Gravity.RIGHT);
        fields.addView(title);

        final EditText author = new EditText(this);
        author.setHint("المؤلف (اختياري)");
        author.setGravity(Gravity.RIGHT);
        fields.addView(author);

        final TextView catBtn = Ui.chip(this, "القسم: " + Library.catLabel(Library.CATS[0].key),
                Theme.withAlpha(Theme.accent(), 0x35));
        catBtn.setTextColor(Theme.text());
        final String[] picked = { Library.CATS[0].key };
        catBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickCat(picked[0], new CatPick() {
                    @Override
                    public void onPick(String key) {
                        picked[0] = key;
                        catBtn.setText("القسم: " + Library.catLabel(key));
                    }
                });
            }
        });
        fields.addView(catBtn);

        final EditText text = new EditText(this);
        text.setHint("نص الكتاب");
        text.setGravity(Gravity.TOP | Gravity.RIGHT);
        text.setMinLines(8);
        fields.addView(text);

        new ImgBuilder(this)
                .setTitle("كتاب جديد")
                .setView(new ScrollView(this) {{ addView(fields); }})
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String t = title.getText().toString().trim();
                        String body = text.getText().toString().trim();
                        if (t.length() == 0 || body.length() == 0) {
                            Toast.makeText(LibraryActivity.this,
                                    "العنوان والنص مطلوبان", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        String id = Library.createBook(t, author.getText().toString(), picked[0], body);
                        Toast.makeText(LibraryActivity.this,
                                id != null ? "أُضيف الكتاب إلى المكتبة" : "تعذر إنشاء الكتاب",
                                Toast.LENGTH_SHORT).show();
                        build();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }
    @Override
    protected void onDestroy() {
        try {
            if (web != null) {
                web.stopLoading();
                web.loadUrl("about:blank");
                web.destroy();
                web = null;
            }
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

}
