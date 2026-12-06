package com.fathyoman.awrad;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/** A section list page: the section banner on top, then its entries as
 *  stacked banners in the original order (drawer -> list -> topic). */
public class SectionActivity extends Activity {

    private FrameLayout fabRoot;
    private boolean fabShown;

    private static final String LIST_BG = "img/efae76f6c3f2b985090afa1f50900af8.webp";

    private String menuId;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            build();
        } catch (Throwable e) {
            Data.saveCrash(e);
            showFallback(e);
        }
    }

    private void showFallback(Throwable e) {
        try {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackgroundColor(0xFF101820);
            int pad = Ui.dp(this, 18);
            box.setPadding(pad, pad, pad, pad);
            box.addView(Ui.text(this, "تعذر فتح الصفحة", 20f, Ui.GOLD));
            TextView msg = Ui.text(this, String.valueOf(e), 12f, Ui.TEXT_LIGHT);
            msg.setTextIsSelectable(true);
            box.addView(msg);
            setContentView(box);
        } catch (Throwable ignored) {
        }
    }

    private void build() {
        Data.init(this);
        menuId = getIntent().getStringExtra("menu");
        final JSONArray items = Data.visibleChildren(menuId);
        JSONObject node = Data.menuNode(menuId);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        Bitmap pat = Img.get(this, LIST_BG);
        if (pat != null) {
            BitmapDrawable d = new BitmapDrawable(getResources(), pat);
            d.setTileModeXY(android.graphics.Shader.TileMode.REPEAT,
                    android.graphics.Shader.TileMode.REPEAT);
            column.setBackground(d);
        } else {
            column.setBackgroundColor(Ui.BG_DARK);
        }

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setCacheColorHint(0);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0x00000000));

        // 1.435 (Fathy): one font size for the whole list, measured on its longest title
        Banners.setListTitles(Banners.titlesOf(items));
        list.setAdapter(Banners.adapter(this, items, new Banners.Opener() {
            @Override
            public void open(JSONObject item) {
                openEntry(item);
            }
        }, new Banners.LongPress() {
            @Override
            public void longPress(JSONObject item) {
                if (Data.adminSessionActive()) {
                    AdminFab.entryMenu(SectionActivity.this, menuId, item,
                            new Runnable() {
                                @Override
                                public void run() {
                                    recreate();
                                }
                            });
                }
            }
        }, Data.cleanList(menuId)));
        column.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        FrameLayout wrap = new FrameLayout(this);
        wrap.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        fabRoot = wrap;
        StarFab.attach(this, wrap);
        fabShown = Data.adminSessionActive();
        setContentView(wrap);
        Data.log("section " + menuId + ": " + items.length() + " entries");
    }

    private void openEntry(JSONObject item) {
        String id = item.optString("id", "");
        JSONArray kids = item.optJSONArray("children");
        if (kids != null && kids.length() > 0) {
            Intent i = new Intent(this, SectionActivity.class);
            i.putExtra("menu", id);
            startActivity(i);
            return;
        }
        String page = item.optString("page", "");
        if (page.length() == 0 && id.equals("m43")) {
            page = "anfas";
        }
        if (page.length() > 0) {
            Intent i = new Intent(this, PageActivity.class);
            i.putExtra("top", true);
            i.putExtra("page", page);
            i.putExtra("banner", item.optString("title", ""));
            startActivity(i);
        }
    }

    /** Keeps the floating admin button in sync with the session state. */
    private void ensureFab() {
        if (fabRoot == null) {
            return;
        }
        if (Data.adminSessionActive() != fabShown) {
            fabShown = Data.adminSessionActive();
            recreate();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        ensureFab();
    }
}
