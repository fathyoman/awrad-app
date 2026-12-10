package com.fathyoman.awrad;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Locale;

/** Plays one prayer alert (spoken, adhan or plain) with a notification, then stops. */
public class PrayerAlertService extends Service {
    static final String CH_QUIET = "awrad-pr-quiet", CH_PLAIN = "awrad-pr-plain", CH_TONE = "awrad-pr-tone";
    private MediaPlayer mp;
    private TextToSpeech tts;
    private final Handler h = new Handler();
    private boolean done;

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    private AudioAttributes attrs() {
        int s = PrayerAlerts.stream(this);
        int u = s == PrayerAlerts.S_MEDIA ? AudioAttributes.USAGE_MEDIA
                : s == PrayerAlerts.S_NOTIF ? AudioAttributes.USAGE_NOTIFICATION : AudioAttributes.USAGE_ALARM;
        return new AudioAttributes.Builder().setUsage(u)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
    }

    @Override
    public int onStartCommand(Intent in, int flags, int startId) {
        int k = in == null ? 0 : in.getIntExtra("k", 0);
        boolean pre = in == null || in.getBooleanExtra("pre", true);
        if (k < 0 || k > 4) {
            k = 0;
        }
        String name = PrayerAlerts.NAMES[k];
        boolean post = in != null && in.getBooleanExtra("post", false);
        boolean hr = in != null && in.getBooleanExtra("hr", false);
        int type = (post || hr) ? (PrayerAlerts.type(this) == PrayerAlerts.T_SILENT ? PrayerAlerts.T_SILENT : PrayerAlerts.T_PLAIN)
                : pre ? PrayerAlerts.type(this) : PrayerAlerts.T_ADHAN;
        String title;
        String text;
        if (hr) {
            // Fathy (40611804): one hour after the prayer - "فتحي، انت صليت العصر؟"
            String u = Data.username();
            title = (u.length() > 0 ? u + "، " : "") + "انت صليت " + name + "؟";
            text = "الصلاة الصلاة، لا خير في أمر ضيع الصلاة";
        } else {
            title = pre ? "اقتربت صلاة " + name : "حان وقت صلاة " + name;
            if (post) {
                title = "ختام الصلاة";
            }
            text = post ? "بعد صلاة " + name + " · اضغط لأذكار الختام" : pre ? "بعد " + AwWidgets.ar2(String.valueOf(PrayerAlerts.lead(this))) + " دقيقة" : "حيّ على الصلاة";
            title = Reminders.substituteName(title);
            text = Reminders.personalize(text);
            if (pre && !post && type == PrayerAlerts.T_PLAIN) {
                // edit 3 (Fathy's exact words): with the normal tone, the early alert's text is this sentence
                text = "الصلاة الصلاة لا خير في امرئ ضيع الصلاة";
            }
        }
        boolean plain = type == PrayerAlerts.T_PLAIN;
        // Fathy's approved voice clip is the fixed sound of the normal-tone early alert (edit 3)
        final boolean tone = plain && pre && !post && !hr;
        final android.net.Uri toneUri = android.net.Uri.parse("android.resource://" + getPackageName() + "/" + R.raw.prayer_tone);
        String uri = PrayerAlerts.adhanUri(this, k == 0);
        if (type == PrayerAlerts.T_ADHAN && uri.length() == 0) {
            plain = true; // no adhan file chosen yet: plain alert instead of silence
        }
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel q = new NotificationChannel(CH_QUIET, "تنبيه الصلاة (صوت التطبيق)", NotificationManager.IMPORTANCE_LOW);
            q.setSound(null, null);
            nm.createNotificationChannel(q);
            nm.createNotificationChannel(new NotificationChannel(CH_PLAIN, "تنبيه الصلاة (نغمة)", NotificationManager.IMPORTANCE_HIGH));
            NotificationChannel tc = new NotificationChannel(CH_TONE, "تنبيه الصلاة (الجملة بصوت)", NotificationManager.IMPORTANCE_HIGH);
            tc.setSound(toneUri, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            nm.createNotificationChannel(tc);
        }
        Intent open = post ? new Intent(this, PostPrayerActivity.class).putExtra("k", k)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                : new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int pf = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent pi = PendingIntent.getActivity(this, post ? 20 + k : hr ? 40 + k : 5, open, pf);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, tone ? CH_TONE : plain ? CH_PLAIN : CH_QUIET) : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_stat_awrad).setColor(0xFF0B7A5A).setContentTitle(title).setContentText(text)
                .setAutoCancel(true).setContentIntent(pi);
        if (Build.VERSION.SDK_INT < 26 && plain) {
            if (tone) {
                b.setPriority(Notification.PRIORITY_HIGH).setSound(toneUri)
                        .setDefaults(Notification.DEFAULT_VIBRATE | Notification.DEFAULT_LIGHTS);
            } else {
                b.setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_ALL);
            }
        }
        try {
            startForeground(post ? 4420 + k : hr ? 4430 + k : 4410, b.build());
        } catch (Throwable e) {
            // foreground not allowed: fall back to a plain notification
            nm.notify(post ? 4420 + k : hr ? 4430 + k : 4410, b.build());
        }
        // الصوت بيقف لما يخلص مش بعد وقت ثابت: المدة دي حد أمان بس.
        // (كانت 25 ثانية للكل و6 دقايق للأذان، فأي تنبيه أطول من كده كان بيتقطع في نصه ويسكت)
        final long cap = type == PrayerAlerts.T_ADHAN && !plain ? 12 * 60000L : 3 * 60000L;
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                finish();
            }
        }, cap);
        if (type == PrayerAlerts.T_SILENT && (pre || post)) {
            plain = false;
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    finish();
                }
            }, 3000);
        } else if (plain) {
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    finish();
                }
            }, 4000);
        } else if (type == PrayerAlerts.T_ADHAN) {
            playFile(uri);
        } else {
            speak(pre && !post && !hr && type == PrayerAlerts.T_SPOKEN ? PrayerAlerts.spokenText(this, k) : title);
        }
        return START_NOT_STICKY;
    }

    private void playFile(String uri) {
        try {
            mp = new MediaPlayer();
            mp.setAudioAttributes(attrs());
            mp.setDataSource(this, Uri.parse(uri));
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer m) {
                    finish();
                }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer m, int w, int e) {
                    finish();
                    return true;
                }
            });
            mp.prepare();
            // نهاية الصوت بقت من طول الملف نفسه، مش من مؤقت ثابت
            final int dur = mp.getDuration();
            if (dur > 0) {
                h.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        finish();
                    }
                }, dur + 2500L);
            }
            mp.start();
        } catch (Throwable e) {
            Data.log("adhan play: " + e);
            finish();
        }
    }

    private void speak(final String phrase) {
        tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int st) {
                try {
                    if (st != TextToSpeech.SUCCESS) {
                        beep();
                        return;
                    }
                    int r = tts.setLanguage(new Locale("ar"));
                    if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                        beep();
                        return;
                    }
                    tts.setAudioAttributes(attrs());
                    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        @Override
                        public void onStart(String id) {
                        }

                        @Override
                        public void onDone(String id) {
                            finish();
                        }

                        @Override
                        public void onError(String id) {
                            finish();
                        }
                    });
                    Bundle p = new Bundle();
                    tts.speak(phrase, TextToSpeech.QUEUE_FLUSH, p, "awpr");
                } catch (Throwable e) {
                    beep();
                }
            }
        });
    }

    /** No Arabic voice on the device: short system notification tone instead. */
    private void beep() {
        try {
            mp = new MediaPlayer();
            mp.setAudioAttributes(attrs());
            mp.setDataSource(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION));
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer m) {
                    finish();
                }
            });
            mp.prepare();
            mp.start();
        } catch (Throwable e) {
            finish();
        }
    }

    private void finish() {
        if (done) {
            return;
        }
        done = true;
        try {
            if (mp != null) {
                mp.release();
            }
            if (tts != null) {
                tts.shutdown();
            }
        } catch (Throwable ignored) {
        }
        stopForeground(false);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        done = true;
        try {
            if (mp != null) {
                mp.release();
            }
            if (tts != null) {
                tts.shutdown();
            }
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }
}
