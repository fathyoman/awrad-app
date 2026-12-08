package com.fathyoman.awrad;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Admin screen: write token + repo, publish changed items, roll back the last publish. */
public class PublishActivity extends Activity {

    private TextView status;
    private TextView tokenState;
    private TextView badge;
    private TextView pending;
    private boolean busy;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            Data.init(this);
            Extras.init(this);
            Theme.init(this);
            build();
            if (getIntent().getBooleanExtra("go", false)) {
                doPublish();
            }
        } catch (Throwable e) {
            Data.saveCrash(e);
            setContentView(Ui.text(this, "تعذر فتح شاشة النشر", 18f, Ui.GOLD));
        }
    }

    private LinearLayout.LayoutParams lp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        return p;
    }

    private void build() {
        FrameLayout root = new FrameLayout(this);
        Theme.apply(root);
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 16);
        box.setPadding(pad, pad, pad, pad);
        sv.addView(box);
        root.addView(sv, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        TextView t = Ui.text(this, "النشر للمستخدمين", 22f, Theme.text());
        t.setTypeface(Data.typeface());
        box.addView(t, lp());
        badge = Ui.chip(this, "✓ تم حفظ التوكن", 0xFF1E7F5C);
        badge.setGravity(Gravity.CENTER);
        box.addView(badge, lp());
        TextView info = Ui.text(this, "تعديلاتك على النصوص والأقسام الجديدة تُرفع كحزمة صغيرة، وتصل لكل المستخدمين عبر التحديث التلقائي. تعديلات المستخدم الشخصية وأوراده ومفكرته لا يمسّها شيء.",
                13f, Theme.textDim());
        info.setGravity(Gravity.RIGHT);
        box.addView(info, lp());

        final EditText repo = new EditText(this);
        repo.setSingleLine(true);
        repo.setText(Publish.repo(this));
        repo.setHint("المستودع العام (owner/name)");
        box.addView(repo, lp());
        final EditText token = new EditText(this);
        token.setSingleLine(true);
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setHint(Publish.writeToken(this).length() > 0 ? "رمز الكتابة محفوظ (ألصق رمزًا جديدًا لتغييره)"
                : "ألصق رمز الكتابة (Contents: write)");
        box.addView(token, lp());
        final EditText token2 = new EditText(this);
        token2.setSingleLine(true);
        token2.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token2.setHint("إضافة توكن إضافي (مثلا يشمل awrad-books) دون استبدال الحالي");
        box.addView(token2, lp());
        tokenState = Ui.text(this, "", 14f, Theme.text());
        tokenState.setGravity(Gravity.RIGHT);
        box.addView(tokenState, lp());
        TextView save = Ui.chip(this, "حفظ الإعدادات", Theme.withAlpha(Theme.accent(), 0x35));
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Publish.setRepo(PublishActivity.this, repo.getText().toString());
                if (token.getText().toString().trim().length() > 0) {
                    Publish.setWriteToken(PublishActivity.this, token.getText().toString());
                    token.setText("");
                }
                if (token2.getText().toString().trim().length() > 0) {
                    Publish.setExtraToken(PublishActivity.this, token2.getText().toString());
                    token2.setText("");
                }
                status.setText("تم حفظ الإعدادات على هذا الجهاز فقط");
                refreshToken();
                // a token changed: re-check right away which token works for each repo (no manual test needed)
                work("أتحقق من صلاحيات التوكن لكل مستودع…", new java.util.concurrent.Callable<String>() {
                    @Override
                    public String call() {
                        return Publish.testConnection(PublishActivity.this);
                    }
                });
            }
        });
        box.addView(save, lp());

        TextView test = Ui.chip(this, "اختبر الاتصال", Theme.withAlpha(Theme.accent(), 0x35));
        test.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                work("أختبر الاتصال…", new java.util.concurrent.Callable<String>() {
                    @Override
                    public String call() {
                        return Publish.testConnection(PublishActivity.this);
                    }
                });
            }
        });
        box.addView(test, lp());

        pending = Ui.text(this, "", 15f, Ui.GOLD);
        pending.setGravity(Gravity.RIGHT);
        box.addView(pending, lp());

        /* 1.490 (Fathy via Main): the two views that were only reachable from the audit screen -
           what is about to be published, and rolling the last publish back - on the publish screen. */
        TextView whatWill = Ui.chip(this, "اللي هيتنشر", Theme.withAlpha(Theme.accent(), 0x35));
        whatWill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new ImgBuilder(PublishActivity.this)
                        .setTitle("اللي هيتنشر")
                        .setMessage(AdminAuditActivity.pendingDetail(PublishActivity.this))
                        .setPositiveButton("تم", null)
                        .show();
            }
        });
        box.addView(whatWill, lp());
        TextView undoLast = Ui.chip(this, "تراجع عن آخر نشر", 0x55B03030);
        undoLast.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new ImgBuilder(PublishActivity.this)
                        .setTitle("تراجع عن آخر نشر")
                        .setMessage("هيترجع آخر نشر اتعمل، والتغيير يوصل للمستخدمين مع التحديث التلقائي. متأكد؟")
                        .setPositiveButton("تراجع", new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface d, int w) {
                                doRollback();
                            }
                        })
                        .setNegativeButton("إلغاء", null)
                        .show();
            }
        });
        box.addView(undoLast, lp());
        /* 1.490 (Fathy via Main): the check lives here as a tool the supervisor presses himself.
           The publish path itself is untouched - ending the session publishes straight away. */
        TextView check = Ui.chip(this, "افحص قبل النشر", Theme.withAlpha(Theme.accent(), 0x35));
        check.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                runCheck();
            }
        });
        box.addView(check, lp());
        status = Ui.text(this, "", 14f, Theme.text());
        status.setGravity(Gravity.RIGHT);
        box.addView(status, lp());

        TextView go = Ui.chip(this, "انشر الآن", 0xFF2E9E6B);
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doPublish();
            }
        });
        box.addView(go, lp());
        TextView books = Ui.chip(this, "انشر كتب مكتبتي الجديدة", 0xFF2E9E6B);
        books.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doBooks();
            }
        });
        box.addView(books, lp());
        TextView apk = Ui.chip(this, "انشر نسخة التطبيق الحالية للمستخدمين", 0xFF2E9E6B);
        apk.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doApk();
            }
        });
        box.addView(apk, lp());
        final TextView auto = Ui.chip(this, "النشر التلقائي للمستخدمين: أفحص…", 0xFF2E6F5E);
        box.addView(auto, lp());
        new Thread(new Runnable() {
            @Override
            public void run() {
                final Boolean on = UpdatePub.autoEnabled();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        auto.setText(on == null ? "النشر التلقائي: تعذّر الفحص (اضغط للمحاولة)"
                                : on.booleanValue() ? "النشر التلقائي: يعمل (اضغط للإيقاف)"
                                : "النشر التلقائي: متوقف (اضغط للتشغيل)");
                        auto.setTag(on);
                    }
                });
            }
        }).start();
        auto.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final Object cur = auto.getTag();
                final boolean target = cur instanceof Boolean ? !((Boolean) cur).booleanValue() : false;
                if (!(cur instanceof Boolean)) {
                    Toast.makeText(PublishActivity.this, "تعذّر معرفة الحالة الحالية، حاول بعد قليل", Toast.LENGTH_SHORT).show();
                    return;
                }
                auto.setText("أحفظ…");
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final String err = UpdatePub.setAuto(PublishActivity.this, target);
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (err == null) {
                                    auto.setTag(Boolean.valueOf(target));
                                    auto.setText(target ? "النشر التلقائي: يعمل (اضغط للإيقاف)"
                                            : "النشر التلقائي: متوقف (اضغط للتشغيل)");
                                } else {
                                    auto.setText("فشل الحفظ: " + err);
                                }
                            }
                        });
                    }
                }).start();
            }
        });
        TextView sync = Ui.chip(this, "افحص تحديثات المحتوى الآن", Theme.withAlpha(Theme.accent(), 0x35));
        sync.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doSync();
            }
        });
        box.addView(sync, lp());
        refresh();
    }

    private void refreshToken() {
        if (badge != null) {
            badge.setVisibility(Publish.hasToken(this) ? View.VISIBLE : View.GONE);
        }
        if (Publish.hasToken(this)) {
            String ts = Publish.writeToken(this).length() > 0
                    ? "التوكن محفوظ (آخره " + Publish.tokenTail(this) + ")" : "لا يوجد توكن أساسي";
            if (Publish.extraToken(this).length() > 0) {
                ts += "\nالتوكن الإضافي محفوظ (آخره " + Publish.extraTail(this) + ")";
            }
            tokenState.setText(ts);
            tokenState.setTextColor(0xFF2FBF8F);
        } else {
            tokenState.setText("لا يوجد توكن محفوظ");
            tokenState.setTextColor(Ui.GOLD);
        }
    }

    private void refresh() {
        refreshToken();
        String as = Publish.autoStatus(this);
        pending.setText("تغييرات لم تُنشر: " + Publish.pendingCount(this)
                + "   ·   إصدار المحتوى: " + Publish.appliedVersion(this)
                + (as.length() > 0 ? "\n" + as : ""));
    }

    private void work(final String start, final java.util.concurrent.Callable<String> job) {
        if (busy) {
            return;
        }
        busy = true;
        status.setText(start);
        new Thread(new Runnable() {
            @Override
            public void run() {
                String r;
                try {
                    r = job.call();
                } catch (Exception e) {
                    r = "تعذر الإكمال";
                }
                final String res = r;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        busy = false;
                        status.setText(res);
                        refresh();
                    }
                });
            }
        }).start();
    }

    private void doPublish() {
        work("بدأ النشر…", new java.util.concurrent.Callable<String>() {
            @Override
            public String call() {
                String err = Publish.publish(PublishActivity.this, new Publish.Progress() {
                    @Override
                    public void say(final String s) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                status.setText(s);
                            }
                        });
                    }
                });
                return err == null ? "تم النشر. سيصل المستخدمين مع التحديث التلقائي." : err;
            }
        });
    }

    /**
     * 1.490 (Fathy via Main): a stand-alone check. It only reports - it never publishes and it
     * never stands between the supervisor and the publish button.
     */
    private void runCheck() {
        if (busy) {
            return;
        }
        status.setText("أفحص الحزمة…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String warn;
                try {
                    warn = AdminAuditActivity.prePublishCheck(PublishActivity.this);
                } catch (Throwable e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            status.setText("تعذر إتمام الفحص");
                        }
                    });
                    return;
                }
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        status.setText(warn.length() == 0 ? "الفحص: مفيش مشاكل" : "الفحص: فيه مشاكل، التفاصيل في الرسالة");
                        new ImgBuilder(PublishActivity.this)
                                .setTitle("فحص قبل النشر")
                                .setMessage(warn.length() == 0
                                        ? "مفيش مشاكل: كل الصفحات المعدّلة فيها نص، وكل صف بيشاور على صفحة موجودة، وكل الصور اللي بترفع مع الحزمة موجودة."
                                        : warn)
                                .setPositiveButton("تم", null)
                                .show();
                    }
                });
            }
        }).start();
    }

    private void doRollback() {
        work("أتراجع…", new java.util.concurrent.Callable<String>() {
            @Override
            public String call() {
                String err = Publish.rollback(PublishActivity.this, null);
                return err == null ? "تم التراجع عن آخر نشر" : err;
            }
        });
    }

    private void doBooks() {
        work("أجهّز الكتب…", new java.util.concurrent.Callable<String>() {
            @Override
            public String call() {
                String err = PublishBooks.publish(PublishActivity.this, new Publish.Progress() {
                    @Override
                    public void say(final String s) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                status.setText(s);
                            }
                        });
                    }
                });
                return err == null ? "تم نشر الكتب. تظهر للمستخدمين في «تنزيل الكتب» وتصلهم بشارة تنبيه." : err;
            }
        });
    }

    private void doApk() {
        work("أجهّز نسخة التطبيق…", new java.util.concurrent.Callable<String>() {
            @Override
            public String call() {
                String err = UpdatePub.publishApk(PublishActivity.this, new Publish.Progress() {
                    @Override
                    public void say(final String s) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                status.setText(s);
                            }
                        });
                    }
                });
                return err == null ? "تم نشر النسخة. ستصل المستخدمين بالتحديث التلقائي بلا أي توكن." : err;
            }
        });
    }

    private void doSync() {
        work("أفحص…", new java.util.concurrent.Callable<String>() {
            @Override
            public String call() {
                int n = Publish.sync(PublishActivity.this);
                return n < 0 ? Publish.lastError(PublishActivity.this)
                        : n == 0 ? "المحتوى محدّث" : "تم تحديث المحتوى (" + n + ")";
            }
        });
    }
}
