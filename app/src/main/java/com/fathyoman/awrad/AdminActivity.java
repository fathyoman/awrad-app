package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Admin area: page editing, menu management, app + content updates, password. */
public class AdminActivity extends Activity {



    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Data.init(this);
        getSharedPreferences("awrad", MODE_PRIVATE).edit().putBoolean("admin", true).apply();
        String mode = getIntent().getStringExtra("mode");
        if ("pages".equals(mode)) {
            showPages();
        } else {
            showRoot();
        }
    }

    private LinearLayout header(String title) {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        head.setBackgroundColor(Ui.BG_DARK);
        int p = Ui.dp(this, 14);
        head.setPadding(p, p, p, p);
        TextView t = Ui.text(this, title, 20f, Ui.TEXT_LIGHT);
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
        return head;
    }

    private void showRoot() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.gradient());
        root.addView(header(getString(R.string.admin_mode)));

        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 16);
        box.setPadding(pad, pad, pad, pad);

        box.addView(Ui.row(this, R.drawable.ic_text, getString(R.string.edit_texts),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Intent i = new Intent(AdminActivity.this, AdminActivity.class);
                        i.putExtra("mode", "pages");
                        startActivity(i);
                    }
                }));
        box.addView(Ui.row(this, R.drawable.ic_sort, getString(R.string.manage_menu),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(AdminActivity.this, MenuAdminActivity.class));
                    }
                }));
        box.addView(Ui.row(this, R.drawable.ic_plus, getString(R.string.add_page),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        addPageDialog();
                    }
                }));
        box.addView(Ui.row(this, R.drawable.ic_restore, "تحديث التطبيق",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        checkUpdates();
                    }
                }));
        box.addView(Ui.row(this, R.drawable.ic_info, "سجل الأخطاء والتشخيص",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new android.content.Intent(AdminActivity.this, LogActivity.class));
                    }
                }));

        box.addView(Ui.row(this, R.drawable.ic_shield, "النسخ الاحتياطي والحماية",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(AdminActivity.this, BackupActivity.class));
                    }
                }));
        box.addView(Ui.row(this, R.drawable.ic_lock, getString(R.string.password),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        changePassword();
                    }
                }));
        box.addView(Ui.row(this, R.drawable.ic_info,
                "مدة جلسة المشرف: " + Data.adminSessionMinutes() + " دقيقة",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        final String[] opts = {"30 دقيقة", "60 دقيقة", "120 دقيقة"};
                        new ImgBuilder(AdminActivity.this)
                                .setTitle("مدة جلسة المشرف")
                                .setItems(opts, new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int which) {
                                        int[] mins = {30, 60, 120};
                                        Data.setAdminSessionMinutes(mins[which]);
                                        Toast.makeText(AdminActivity.this, R.string.saved,
                                                Toast.LENGTH_SHORT).show();
                                        recreate();
                                    }
                                })
                                .show();
                    }
                }));
        box.addView(Ui.row(this, R.drawable.ic_lock, "إنهاء وضع المشرف",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Data.endAdminSession();
                        Toast.makeText(AdminActivity.this, "انتهى وضع المشرف",
                                Toast.LENGTH_SHORT).show();
                    }
                }));
        box.addView(Ui.row(this, R.drawable.ic_restore, "تراجع عن آخر تعديل",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (Data.undo()) {
                            Toast.makeText(AdminActivity.this, "تم التراجع",
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(AdminActivity.this, "لا يوجد تعديل للتراجع عنه",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                }));
        box.addView(Ui.row(this, R.drawable.ic_restore, getString(R.string.restore_all),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (Backup.isDangerLocked()) {
                            confirmDangerPassword();
                            return;
                        }
                        new ImgBuilder(AdminActivity.this)
                                .setTitle(getString(R.string.restore_all))
                                .setMessage(getString(R.string.restore_confirm))
                                .setPositiveButton(getString(R.string.ok), new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        Data.restoreAll();
                                        Backup.adminLog("استعادة كل الصفحات إلى أصلها");
                                        Toast.makeText(AdminActivity.this, R.string.saved, Toast.LENGTH_SHORT).show();
                                    }
                                })
                                .setNegativeButton(getString(R.string.cancel), null)
                                .show();
                    }
                }));
        scroll.addView(box);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        FrameLayout frame = new FrameLayout(this);
        frame.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        StarFab.attach(this, frame);
        setContentView(frame);
    }

    // ------------------------------------------------------------- updates

    private void checkUpdates() {
        if (Update.token(this).length() == 0) {
            askToken();
            return;
        }
        Toast.makeText(this, "جارٍ التحقق…", Toast.LENGTH_SHORT).show();
        Update.listArtifacts(this, new Update.Artifacts() {
            @Override
            public void done(List<Update.Artifact> list, String error) {
                if (error != null) {
                    Toast.makeText(AdminActivity.this, "تعذر التحقق: " + error, Toast.LENGTH_LONG).show();
                    if ("no-token".equals(error)) {
                        askToken();
                    }
                    return;
                }
                Update.Artifact apk = Update.newestApk(list);
                int baseRun = Update.packBase(AdminActivity.this, list);
                Update.Artifact content = Update.newestContent(list, baseRun);
                boolean newerApk = apk != null && apk.runId != Update.seenRun(AdminActivity.this);
                boolean newerContent = content != null && content.version > Data.appliedContentVersion();
                if (!newerApk && !newerContent) {
                    Toast.makeText(AdminActivity.this, "أنت على أحدث إصدار", Toast.LENGTH_SHORT).show();
                    return;
                }
                offer(apk, newerApk, content, newerContent);
            }
        });
    }

    private void offer(final Update.Artifact apk, boolean newerApk,
                       final Update.Artifact content, boolean newerContent) {
        final List<String> labels = new ArrayList<>();
        final List<Object[]> actions = new ArrayList<>();
        StringBuilder msg = new StringBuilder();
        if (newerApk) {
            labels.add("تحديث التطبيق  (بناء " + (apk.runId + 1000) + "، "
                    + Math.round(apk.sizeBytes / 1048576.0) + " م.ب)");
            actions.add(new Object[]{"apk", apk});
            msg.append("يوجد إصدار أحدث من التطبيق.\n");
        }
        if (newerContent) {
            labels.add("تحديث المحتوى فقط  (نسخة " + content.version + ")");
            actions.add(new Object[]{"content", content});
            msg.append("يوجد تحديث للنصوص والصور والصوت بدون إعادة تثبيت.\n");
        }
        new ImgBuilder(this)
                .setTitle("تحديث متاح")
                .setMessage(msg.toString().trim())
                .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Object[] pick = actions.get(which);
                        if ("apk".equals(pick[0])) {
                            installApk((Update.Artifact) pick[1]);
                        } else {
                            applyContent((Update.Artifact) pick[1]);
                        }
                    }
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void installApk(final Update.Artifact art) {
        Toast.makeText(this, "جارٍ تنزيل التطبيق…", Toast.LENGTH_SHORT).show();
        Update.downloadApk(this, art, new Update.FileResult() {
            @Override
            public void done(java.io.File file, String error) {
                if (file == null) {
                    Toast.makeText(AdminActivity.this, "تعذر التنزيل: " + error, Toast.LENGTH_LONG).show();
                    return;
                }
                /* Fix #9: the "seen" flag was written here, before the installer opened, and the
                   update row read it as "installed". Record what was really downloaded instead: the
                   versionCode inside this APK, so the next open can compare it with the phone. */
                int inApk = Update.archiveVersionCode(AdminActivity.this, file);
                if (inApk > 0) {
                    Update.setOfferedVersionCode(AdminActivity.this, inApk);
                }
                if (inApk > 0 && inApk <= Update.currentVersionCode(AdminActivity.this)) {
                    Toast.makeText(AdminActivity.this,
                            "الملف اللي اتنزّل مش أحدث من المثبّت (" + inApk + ")",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                Update.setSeenRun(AdminActivity.this, art.runId);
                Update.install(AdminActivity.this, file);
            }
        });
    }

    private void applyContent(final Update.Artifact art) {
        Toast.makeText(this, "جارٍ تنزيل المحتوى…", Toast.LENGTH_SHORT).show();
        Update.downloadContent(this, art, new Update.FileResult() {
            @Override
            public void done(java.io.File file, String error) {
                if (file == null) {
                    Toast.makeText(AdminActivity.this, "تعذر التحديث: " + error, Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(AdminActivity.this, "تم تحديث المحتوى", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void askToken() {
        final EditText input = new EditText(this);
        input.setHint("GitHub token (Actions: read)");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setSingleLine(false);
        new ImgBuilder(this)
                .setTitle("مفتاح التحديث")
                .setMessage("الصق مفتاح GitHub الخاص بالتحديث مرة واحدة. يُحفظ على الجهاز فقط ولا يظهر لأحد.")
                .setView(input)
                .setPositiveButton(getString(R.string.ok), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String t = input.getText().toString().trim();
                        if (t.length() > 10) {
                            Update.setToken(AdminActivity.this, t);
                            checkUpdates();
                        }
                    }
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    // ------------------------------------------------------------- pages

    private void addPageDialog() {
        final EditText input = new EditText(this);
        input.setHint("اسم الصفحة");
        input.setTypeface(Data.typeface());
        new ImgBuilder(this)
                .setTitle(getString(R.string.add_page))
                .setView(input)
                .setPositiveButton(getString(R.string.ok), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String name = input.getText().toString().trim();
                        if (name.length() == 0) {
                            name = "صفحة جديدة";
                        }
                        String id = Data.addPage(name);
                        if (id != null) {
                            try {
                                JSONArray menu = new JSONArray(Data.menu().toString());
                                JSONObject item = new JSONObject();
                                item.put("id", "m" + System.currentTimeMillis());
                                item.put("page", id);
                                item.put("title", "");
                                JSONObject g = new JSONObject();
                                g.put("h", 100);
                                g.put("mt", 6);
                                g.put("mb", 6);
                                item.put("geom", g);
                                menu.put(item);
                                Data.setMenu(menu);
                            } catch (Exception ignored) {
                            }
                            Toast.makeText(AdminActivity.this, R.string.saved, Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    /** قفل صلاحيات معينة (section 13): dangerous actions ask for the admin password. */
    private void confirmDangerPassword() {
        final EditText input = new EditText(this);
        input.setHint(getString(R.string.admin_hint));
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setGravity(Gravity.CENTER);
        new ImgBuilder(this)
                .setTitle(getString(R.string.password))
                .setView(input)
                .setPositiveButton(getString(R.string.ok), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        if (Pin.check(AdminActivity.this, input.getText().toString().trim())) {
                            Data.restoreAll();
                            Backup.adminLog("استعادة كل الصفحات إلى أصلها (بقفل)");
                            Toast.makeText(AdminActivity.this, R.string.saved, Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(AdminActivity.this, "كلمة سر غير صحيحة", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void changePassword() {
        Pin.changeDialog(this);
    }

    private void showPages() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG_DARK);
        root.addView(header(getString(R.string.edit_texts)));

        final EditText search = new EditText(this);
        search.setHint("بحث");
        search.setTextColor(Ui.TEXT_LIGHT);
        search.setHintTextColor(Ui.TEXT_DIM);
        search.setTypeface(Data.typeface());
        search.setBackgroundColor(0xFF122F52);
        int p = Ui.dp(this, 10);
        search.setPadding(p, p, p, p);
        root.addView(search);

        final List<String> ids = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        JSONArray all = Data.pageIds();
        for (int i = 0; i < all.length(); i++) {
            String id = all.optString(i);
            JSONObject pg = Data.page(id);
            boolean hasText = pg.optJSONArray("texts") != null && pg.optJSONArray("texts").length() > 0;
            if (!hasText && !pg.optBoolean("userPage", false)) {
                continue;
            }
            ids.add(id);
            labels.add(Data.pageLabel(id));
        }

        final List<Integer> shown = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            shown.add(i);
        }

        final ListView list = new ListView(this);
        list.setBackgroundColor(Ui.BG_DARK);
        final BaseAdapter adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return shown.size();
            }

            @Override
            public Object getItem(int position) {
                return shown.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convert, ViewGroup parent) {
                int idx = shown.get(position);
                TextView tv = Ui.text(AdminActivity.this, labels.get(idx), 16f, Ui.TEXT_LIGHT);
                tv.setTypeface(Data.typeface());
                tv.setPadding(Ui.dp(AdminActivity.this, 16), Ui.dp(AdminActivity.this, 14),
                        Ui.dp(AdminActivity.this, 16), Ui.dp(AdminActivity.this, 14));
                tv.setBackgroundColor(position % 2 == 0 ? 0xFF0E2743 : 0xFF0B2545);
                return tv;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Intent i = new Intent(AdminActivity.this, PageAdminActivity.class);
                i.putExtra("page", ids.get(shown.get(position)));
                startActivity(i);
            }
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String q = s.toString().trim();
                shown.clear();
                for (int i = 0; i < ids.size(); i++) {
                    if (q.length() == 0 || labels.get(i).contains(q) || ids.get(i).contains(q)) {
                        shown.add(i);
                    }
                }
                adapter.notifyDataSetChanged();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        root.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        FrameLayout frame = new FrameLayout(this);
        frame.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        StarFab.attach(this, frame);
        setContentView(frame);
    }
}
