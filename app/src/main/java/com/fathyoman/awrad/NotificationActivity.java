package com.fathyoman.awrad;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/** Settings > notifications: the reminder list, each one editable, plus the prayer bases. */
public class NotificationActivity extends Activity {

    private static final int REQ_PERM = 61;
    private LinearLayout listBox;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Data.init(this);
        Extras.init(this);
        Theme.init(this);
        Extras.ensureDefaults();
        Reminders.seed();
        setContentView(build());
        askPermissionOnce();
    }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.gradient());
        root.addView(header());

        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 16);
        box.setPadding(pad, pad, pad, Ui.dp(this, 30));

        // 1.418 (Fathy 60042762): reminders are armed exact to the chosen minute now, so the old
        // "may be delayed a few minutes (inexact)" wording was no longer true. Prayer alerts stay
        // exact only while the system allows exact alarms, and the sentence says so.
        TextView note = Ui.text(this, "التنبيهات تعمل على الجهاز بدون إنترنت. التذكيرات تُضبط على الدقيقة التي "
                + "تختارها بالضبط. أما تنبيهات الصلاة فقد يؤخرها أندرويد قليلًا إذا لم يُسمح "
                + "بالمنبّهات الدقيقة من إعدادات النظام.", 13f, Ui.TEXT_DIM);
        note.setTypeface(Data.typeface());
        note.setPadding(0, 0, 0, Ui.dp(this, 8));
        box.addView(note);

        // 42624990/42626747: زر «إضافة تذكير جديد» واضح في أول الصفحة
        android.widget.TextView addBtn = Ui.textImg(this, "+ إضافة تذكير جديد", 16f, Ui.GOLD);
        addBtn.setTypeface(Data.typeface(), android.graphics.Typeface.BOLD);
        addBtn.setGravity(android.view.Gravity.CENTER);
        android.graphics.drawable.GradientDrawable abg = new android.graphics.drawable.GradientDrawable();
        abg.setColor(0x14E6C36A);
        abg.setCornerRadius(Ui.dp(this, 14));
        abg.setStroke(Ui.dp(this, 1), 0x99E6C36A);
        addBtn.setBackground(abg);
        addBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                edit(null);
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 50));
        alp.setMargins(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        box.addView(addBtn, alp);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(listBox);


        box.addView(Ui.row(this, R.drawable.ic_pause,
                Reminders.paused(this) ? "التنبيهات موقوفة مؤقتًا - المس للاستئناف"
                        : "إيقاف التنبيهات مؤقتًا",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Reminders.setPaused(NotificationActivity.this,
                                !Reminders.paused(NotificationActivity.this));
                        setContentView(build());
                    }
                }));

        String[] sounds = {"الافتراضي", "صامت", "اهتزاز فقط"};
        box.addView(Ui.row(this, R.drawable.ic_audio,
                "صوت التنبيه: " + sounds[Reminders.sound(this)],
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pickSound();
                    }
                }));

        TextView ph = Ui.text(this, "مواقيت الصلاة", 15f, Ui.GOLD);
        ph.setTypeface(Data.typeface());
        ph.setPadding(Ui.dp(this, 6), Ui.dp(this, 18), Ui.dp(this, 6), Ui.dp(this, 4));
        box.addView(ph);

        TextView phNote = Ui.text(this, "الأوقات تُحسب على الجهاز بدون إنترنت بطريقة الهيئة المصرية العامة "
                + "للمساحة (الفجر ١٩.٥، العشاء ١٧.٥، العصر قياسي). التذكيرات المربوطة بالصلاة تُحسب من "
                + "هذه الأوقات + الدقائق التي تحددها.", 13f, Ui.TEXT_DIM);
        phNote.setTypeface(Data.typeface());
        phNote.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), Ui.dp(this, 6));
        box.addView(phNote);

        LinearLayout cityRow = Ui.row(this, R.drawable.ic_info, "المدينة: " + Extras.cityName(),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pickCity();
                    }
                });
        box.addView(cityRow);

        String[][] shown = {{"fajr", "الفجر"}, {"sunrise", "الشروق"}, {"dhuhr", "الظهر"},
                {"asr", "العصر"}, {"maghrib", "المغرب"}, {"isha", "العشاء"}};
        java.util.Calendar now = java.util.Calendar.getInstance();
        for (String[] row : shown) {
            double h = PrayerTimes.hour(now, Extras.cityLat(), Extras.cityLon(), row[0]);
            TextView t = Ui.text(this, row[1] + "  " + PrayerTimes.hhmm(h), 15f, Ui.TEXT_LIGHT);
            t.setTypeface(Data.typeface());
            t.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
            box.addView(t);
        }

        scroll.addView(box);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        refreshList();
        return root;
    }

    private void pickSound() {
        String[] sounds = {"الافتراضي", "صامت", "اهتزاز فقط"};
        new ImgBuilder(this).setTitle("صوت التنبيه")
                .setItems(sounds, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Reminders.setSound(NotificationActivity.this, which);
                        if (which == 0) {
                            previewSound();
                            offerDndAccess();
                        }
                        setContentView(build());
                    }
                })
                .setNeutralButton("تجربة الصوت", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        previewSound();
                    }
                }).show();
    }

    /** يعزف صوت التنبيه الافتراضي ليجربه المستخدم قبل الحفظ (42626747). */
    private void previewSound() {
        try {
            android.media.Ringtone rt = android.media.RingtoneManager.getRingtone(this,
                    android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION));
            if (rt != null) {
                rt.play();
            }
        } catch (Throwable ignored) {
        }
    }

    /** وضع الصامت/عدم الإزعاج يحتاج إذنًا من النظام؛ نعرض فتحه مرة واحدة (42626747). */
    private void offerDndAccess() {
        try {
            if (android.os.Build.VERSION.SDK_INT < 23) {
                return;
            }
            android.app.NotificationManager nm =
                    (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null || nm.isNotificationPolicyAccessGranted()
                    || getSharedPreferences("awrad", 0).getBoolean("dndAsked", false)) {
                return;
            }
            getSharedPreferences("awrad", 0).edit().putBoolean("dndAsked", true).apply();
            new ImgBuilder(this)
                    .setTitle("الصوت في وضع الصامت")
                    .setMessage("لو عايز التنبيه يصوّت والموبايل صامت أو في وضع عدم الإزعاج، "
                            + "افتح إعدادات النظام واسمح للتطبيق بالوصول لعدم الإزعاج.")
                    .setPositiveButton("فتح الإعدادات", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) {
                            try {
                                startActivity(new Intent(
                                        android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
                            } catch (Throwable ignored) {
                            }
                        }
                    })
                    .setNegativeButton("لاحقًا", null).show();
        } catch (Throwable ignored) {
        }
    }

    private View header() {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        head.setBackground(Skin.res(this, R.drawable.h_tbar));
        int p = Ui.dp(this, 14);
        head.setPadding(p, p, p, p);
        TextView t = Ui.text(this, "الإشعارات والتذكيرات", 20f, 0xFFF5F0E1);
        t.setTypeface(Data.typeface());
        head.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView back = Ui.textImg(this, "‹", 26f, 0xFFE4C76B);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        head.addView(back);
        return head;
    }

    private void refreshList() {
        listBox.removeAllViews();
        JSONArray a = Extras.notifs();
        int shownCount = 0;
        for (int i = 0; i < a.length(); i++) {
            final JSONObject o = a.optJSONObject(i);
            if (o == null) {
                continue;
            }
            final String id = o.optString("id");
            // 1.416: wird reminders belong to the wird page (it sets and clears them there);
            // listing them here let him edit them into something the wird page could not clear
            if (id.startsWith("wird:")) {
                continue;
            }
            shownCount++;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setBackground(Ui.card(this));
            int p = Ui.dp(this, 14);
            row.setPadding(p, p, p, p);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            LinearLayout.LayoutParams outer = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            outer.setMargins(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            row.setLayoutParams(outer);

            final boolean on0 = o.optBoolean("on", true);
            row.setAlpha(on0 ? 1f : 0.55f);

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            top.setGravity(android.view.Gravity.CENTER_VERTICAL);

            TextView title = Ui.text(this, o.optString("title", ""), 18f, Ui.TEXT_LIGHT);
            title.setTypeface(Data.typeface(), android.graphics.Typeface.BOLD);
            top.addView(title, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout tgl = new LinearLayout(this);
            tgl.setOrientation(LinearLayout.VERTICAL);
            tgl.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            final android.widget.Switch sw = new android.widget.Switch(this);
            sw.setChecked(on0);
            tgl.addView(sw);
            final TextView state = Ui.text(this, on0 ? "مفعّل" : "متوقف", 11f,
                    on0 ? Ui.EMERALD : Ui.TEXT_DIM);
            state.setTypeface(Data.typeface());
            tgl.addView(state);
            top.addView(tgl);
            row.addView(top);

            TextView sub = Ui.text(this, Extras.notifSummary(o), 14f, on0 ? Ui.GOLD : Ui.TEXT_DIM);
            sub.setTypeface(Data.typeface());
            sub.setPadding(0, Ui.dp(this, 4), 0, 0);
            row.addView(sub);

            String body = o.optString("text", "");
            if (body.length() > 0) {
                TextView text = Ui.text(this, body, 13f, Ui.TEXT_DIM);
                text.setTypeface(Data.typeface());
                text.setPadding(0, Ui.dp(this, 2), 0, 0);
                row.addView(text);
            }

            sw.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Extras.setNotifEnabled(id, sw.isChecked());
                    if (sw.isChecked()) {
                        askPermissionOnce();
                    }
                    refreshList();
                }
            });

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    edit(o);
                }
            });
            row.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    new ImgBuilder(NotificationActivity.this)
                            .setTitle("حذف التذكير")
                            .setMessage(o.optString("title", ""))
                            .setPositiveButton("حذف", new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d, int w) {
                                    Extras.removeNotif(id);
                                    refreshList();
                                }
                            })
                            .setNegativeButton("إلغاء", null).show();
                    return true;
                }
            });
            listBox.addView(row);
        }
        if (shownCount == 0) {
            TextView empty = Ui.text(this, "لا توجد تذكيرات.", 14f, Ui.TEXT_DIM);
            empty.setTypeface(Data.typeface());
            listBox.addView(empty);
        }
    }

    /** Edit or create one reminder. */
    private void edit(final JSONObject existing) {
        final String id = existing == null
                ? "n" + System.currentTimeMillis()
                : existing.optString("id");
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = Ui.dp(this, 12);
        box.setPadding(p, p, p, p);

        final EditText title = new EditText(this);
        title.setHint("العنوان (مثال: الوظيفة الإخلاصية)");
        title.setTextDirection(View.TEXT_DIRECTION_RTL);
        title.setText(existing == null ? "" : existing.optString("title"));
        box.addView(title);

        final EditText text = new EditText(this);
        text.setHint("نص التنبيه");
        text.setTextDirection(View.TEXT_DIRECTION_RTL);
        text.setText(existing == null ? "" : existing.optString("text"));
        box.addView(text);

        final String[] modes = {"clock", "fajr", "dhuhr", "asr", "maghrib", "isha"};
        final String[] modeNames = {"وقت محدد", "بعد الفجر", "بعد الظهر", "بعد العصر",
                "بعد المغرب", "بعد العشاء"};
        int cur = 0;
        String curMode = existing == null ? "clock" : existing.optString("mode", "clock");
        for (int i = 0; i < modes.length; i++) {
            if (modes[i].equals(curMode)) {
                cur = i;
            }
        }
        final int[] modeIndex = {cur};
        final TextView modeRow = Ui.textImg(this, "نوع الوقت: " + modeNames[cur], 15f, Ui.GOLD);
        modeRow.setTypeface(Data.typeface());
        modeRow.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        modeRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new ImgBuilder(NotificationActivity.this)
                        .setTitle("نوع الوقت")
                        .setItems(modeNames, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int which) {
                                modeIndex[0] = which;
                                modeRow.setText("نوع الوقت: " + modeNames[which]);
                            }
                        }).show();
            }
        });
        box.addView(modeRow);

        final int[] clock = {existing == null ? 7 : existing.optInt("h", 7),
                existing == null ? 0 : existing.optInt("m", 0)};
        final TextView timeRow = Ui.textImg(this, "الوقت: " + two(clock[0]) + ":" + two(clock[1]), 15f, Ui.TEXT_LIGHT);
        timeRow.setTypeface(Data.typeface());
        timeRow.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        timeRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new TimePickerDialog(NotificationActivity.this,
                        new TimePickerDialog.OnTimeSetListener() {
                            @Override
                            public void onTimeSet(TimePicker view, int h, int m) {
                                clock[0] = h;
                                clock[1] = m;
                                timeRow.setText("الوقت: " + two(h) + ":" + two(m));
                            }
                        }, clock[0], clock[1], true).show();
            }
        });
        box.addView(timeRow);

        final String[] sndVals = {"", "on", "silent", "vibrate"};
        final String[] sndNames = {"يتبع الإعداد العام", "صوت", "صامت", "اهتزاز فقط"};
        int scur = 0;
        String scurV = existing == null ? "" : existing.optString("snd", "");
        for (int i = 0; i < sndVals.length; i++) {
            if (sndVals[i].equals(scurV)) {
                scur = i;
            }
        }
        final int[] sndIndex = {scur};
        final TextView sndRow = Ui.textImg(this, "الصوت: " + sndNames[scur], 15f, Ui.GOLD);
        sndRow.setTypeface(Data.typeface());
        sndRow.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        sndRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new ImgBuilder(NotificationActivity.this)
                        .setTitle("صوت التذكير")
                        .setItems(sndNames, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int which) {
                                sndIndex[0] = which;
                                sndRow.setText("الصوت: " + sndNames[which]);
                            }
                        }).show();
            }
        });
        box.addView(sndRow);

        final EditText offset = new EditText(this);
        offset.setHint("عدد الدقائق بعد الصلاة (مثال: 30)");
        offset.setInputType(InputType.TYPE_CLASS_NUMBER);
        offset.setText(String.valueOf(existing == null ? 30 : existing.optInt("offset", 30)));
        box.addView(offset);

        new ImgBuilder(this)
                .setTitle(existing == null ? "تذكير جديد" : "تعديل التذكير")
                .setView(box)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        int off = 30;
                        try {
                            off = Integer.parseInt(offset.getText().toString().trim());
                        } catch (Exception ignored) {
                        }
                        String page = existing == null ? "" : existing.optString("page", "");
                        JSONObject o = Extras.makeNotif(id, title.getText().toString().trim(),
                                text.getText().toString().trim(), modes[modeIndex[0]], off,
                                clock[0], clock[1], page);
                        try {
                            o.put("snd", sndVals[sndIndex[0]]);
                        } catch (Throwable ignored) {
                        }
                        Extras.putNotif(o);
                        refreshList();
                        askPermissionOnce();
                    }
                })
                .setNegativeButton("إلغاء", null).show();
    }

    /** Egyptian cities, or manual coordinates. */
    private void pickCity() {
        final String[] items = new String[PrayerTimes.CITIES.length + 1];
        System.arraycopy(PrayerTimes.CITIES, 0, items, 0, PrayerTimes.CITIES.length);
        items[PrayerTimes.CITIES.length] = "إحداثيات يدوية";
        new ImgBuilder(this)
                .setTitle("المدينة")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which < PrayerTimes.CITIES.length) {
                            double[] c = PrayerTimes.COORDS[which];
                            Extras.setCity(PrayerTimes.CITIES[which], c[0], c[1]);
                            setContentView(build());
                        } else {
                            manualCoords();
                        }
                    }
                }).show();
    }

    private void manualCoords() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        final EditText lat = new EditText(this);
        lat.setHint("خط العرض (مثال: 30.7885)");
        lat.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                | InputType.TYPE_NUMBER_FLAG_SIGNED);
        lat.setText(String.valueOf(Extras.cityLat()));
        final EditText lon = new EditText(this);
        lon.setHint("خط الطول (مثال: 31.0019)");
        lon.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                | InputType.TYPE_NUMBER_FLAG_SIGNED);
        lon.setText(String.valueOf(Extras.cityLon()));
        box.addView(lat);
        box.addView(lon);
        new ImgBuilder(this).setTitle("إحداثيات يدوية").setView(box)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        try {
                            double a = Double.parseDouble(lat.getText().toString().trim());
                            double b = Double.parseDouble(lon.getText().toString().trim());
                            Extras.setCity("إحداثيات يدوية", a, b);
                            setContentView(build());
                        } catch (Exception e) {
                            Toast.makeText(NotificationActivity.this, "قيمة غير صالحة",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("إلغاء", null).show();
    }

    private String two(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    private void askPermissionOnce() {
        if (Build.VERSION.SDK_INT < 33) {
            return;
        }
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_PERM);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] granted) {
        super.onRequestPermissionsResult(code, perms, granted);
        if (code == REQ_PERM && granted.length > 0 && granted[0] != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "بدون إذن الإشعارات لن يظهر التنبيه", Toast.LENGTH_LONG).show();
        }
    }
}
