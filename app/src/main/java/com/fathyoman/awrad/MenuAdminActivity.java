package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Reorder, delete and add top-level menu entries. Writes the overlay menu. */
public class MenuAdminActivity extends Activity {

    private JSONArray items;
    private BaseAdapter adapter;
    private ListView list;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Data.init(this);
        try {
            items = new JSONArray(Data.menu().toString());
        } catch (Exception e) {
            items = new JSONArray();
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        head.setBackgroundColor(Ui.BG_DARK);
        int p = Ui.dp(this, 14);
        head.setPadding(p, p, p, p);
        TextView t = Ui.text(this, getString(R.string.manage_menu), 18f, Ui.TEXT_LIGHT);
        t.setTypeface(Data.typeface());
        head.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView back = Ui.textImg(this, "‹", 26f, Ui.GOLD);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        head.addView(back);
        root.addView(head);

        list = new ListView(this);
        list.setBackgroundColor(Ui.BG);
        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return items.length();
            }

            @Override
            public Object getItem(int position) {
                return items.optJSONObject(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convert, ViewGroup parent) {
                JSONObject item = items.optJSONObject(position);
                LinearLayout row = new LinearLayout(MenuAdminActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                row.setBackgroundColor(position % 2 == 0 ? 0xFF0E2743 : 0xFF0B2545);
                int pad = Ui.dp(MenuAdminActivity.this, 10);
                row.setPadding(pad, pad, pad, pad);

                String label = item == null ? "" : labelOf(item);
                TextView tv = Ui.textImg(MenuAdminActivity.this, (position + 1) + ". " + label, 15f, Ui.TEXT_LIGHT);
                tv.setTypeface(Data.typeface());
                row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                final int idx = position;
                row.addView(mini("▲", new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        move(idx, -1);
                    }
                }));
                row.addView(mini("▼", new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        move(idx, 1);
                    }
                }));
                row.addView(mini("✕", new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        remove(idx);
                    }
                }));
                return row;
            }
        };
        list.setAdapter(adapter);
        // supervisor: hold a row and drag it up/down to reorder (the ▲▼ buttons stay as they are)
        list.setOnTouchListener(new View.OnTouchListener() {
            private float downY;
            private long downAt;
            private int from = -1;
            private boolean dragging;

            @Override
            public boolean onTouch(View v, android.view.MotionEvent e) {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        downY = e.getY();
                        downAt = System.currentTimeMillis();
                        from = list.pointToPosition((int) e.getX(), (int) e.getY());
                        dragging = false;
                        return false; // let a plain tap reach the row's own buttons
                    case android.view.MotionEvent.ACTION_MOVE:
                        if (!dragging) {
                            boolean held = System.currentTimeMillis() - downAt > 350;
                            boolean moved = Math.abs(e.getY() - downY) > Ui.dp(MenuAdminActivity.this, 18);
                            if (from < 0 || !held || !moved) {
                                return false;
                            }
                            dragging = true;
                            Data.saveUndo(); // one undo point for the whole drag
                        }
                        int to = list.pointToPosition((int) e.getX(), (int) e.getY());
                        if (to >= 0 && to != from) {
                            dragTo(from, to);
                            from = to;
                        }
                        return true;
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL:
                        boolean was = dragging;
                        dragging = false;
                        from = -1;
                        return was;
                    default:
                        return false;
                }
            }
        });
        root.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        Button add = new ImgBtn(this);
        add.setText(getString(R.string.add_page));
        add.setAllCaps(false);
        add.setTextColor(0xFF0B2545);
        add.setTypeface(Data.typeface());
        add.setBackground(Ui.pill(this, 0xFFC9A227));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        alp.setMargins(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 16));
        add.setLayoutParams(alp);
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickPage();
            }
        });
        root.addView(add);
        setContentView(root);
    }

    private TextView mini(String s, View.OnClickListener l) {
        TextView tv = Ui.textImg(this, s, 16f, Ui.GOLD);
        tv.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        tv.setOnClickListener(l);
        return tv;
    }

    private String labelOf(JSONObject item) {
        String page = item.optString("page", "");
        String name = item.optString("name", "");
        if (name.length() > 0) {
            return name;
        }
        if (item.optJSONArray("children") != null) {
            return "قائمة فرعية (" + item.optJSONArray("children").length() + ")";
        }
        if (page.length() > 0) {
            return Data.pageLabel(page);
        }
        return "بدون صفحة";
    }

    private void persist() {
        Data.setMenu(items);
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
    }

    private void move(int idx, int delta) {
        int target = idx + delta;
        if (target < 0 || target >= items.length()) {
            return;
        }
        try {
            JSONObject a = items.optJSONObject(idx);
            JSONObject b = items.optJSONObject(target);
            items.put(idx, b);
            items.put(target, a);
            persist();
        } catch (Exception ignored) {
        }
    }

    /** Moves the row at one position to another (used by the drag), saving once per crossing. */
    private void dragTo(int from, int to) {
        if (from < 0 || to < 0 || from >= items.length() || to >= items.length() || from == to) {
            return;
        }
        try {
            java.util.ArrayList<Object> order = new java.util.ArrayList<>();
            for (int i = 0; i < items.length(); i++) {
                order.add(items.get(i));
            }
            Object moving = order.remove(from);
            order.add(to, moving);
            JSONArray next = new JSONArray();
            for (Object o : order) {
                next.put(o);
            }
            items = next;
            persist();
        } catch (Exception ignored) {
        }
    }

    private void remove(int idx) {
        JSONArray next = new JSONArray();
        for (int i = 0; i < items.length(); i++) {
            if (i != idx) {
                next.put(items.optJSONObject(i));
            }
        }
        items = next;
        persist();
        Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show();
    }

    private void pickPage() {
        final JSONArray ids = Data.pageIds();
        final List<String> labels = new ArrayList<>();
        for (int i = 0; i < ids.length(); i++) {
            labels.add(Data.pageLabel(ids.optString(i)));
        }
        String[] arr = labels.toArray(new String[0]);
        new ImgBuilder(this)
                .setTitle(getString(R.string.add_page))
                .setItems(arr, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        try {
                            JSONObject item = new JSONObject();
                            item.put("id", "m" + System.currentTimeMillis());
                            item.put("page", ids.optString(which));
                            item.put("title", "");
                            JSONObject g = new JSONObject();
                            g.put("h", 100);
                            g.put("mt", 6);
                            g.put("mb", 6);
                            item.put("geom", g);
                            items.put(item);
                            persist();
                            Toast.makeText(MenuAdminActivity.this, R.string.saved, Toast.LENGTH_SHORT).show();
                        } catch (Exception ignored) {
                        }
                    }
                })
                .show();
    }
}
