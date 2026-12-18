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
    /* -v2 ids: a channel keeps the sound it was created with, so a build that changes the sound
       has to create new channels and delete the old ones, or installed phones never hear it. */
    static final String CH_QUIET = "awrad-pr-quiet-v2", CH_PLAIN = "awrad-pr-plain-v2", CH_TONE = "awrad-pr-tone-v2";
    private static final String[] OLD_CHANNELS = {"awrad-pr-quiet", "awrad-pr-plain", "awrad-pr-tone"};
    /** The sound decides when the alert ends. This is only a ceiling for a player that never calls back. */
    private static final long CEILING_MS = 10 * 60 * 1000L;
    /** onDone can arrive before the engine's last buffer reaches the speaker on some TTS builds. */
    private static final long TTS_TAIL_MS = 2000L;
    /** A plain alert's sound is the notification channel's, played by the system; this only ends the service. */
    private static final long PLAIN_SETTLE_MS = 4000L;

    private MediaPlayer mp;
    private TextToSpeech tts;
    /* 2.04 (Fathy 18 ديسمبر): «صوت التنبيه بيقطع بعد جملة ويسكت». onDone من محرك الصوت
       بييجي كتير قبل ما الصوت يخلص سماع، والخدمة كانت بتقفل على طول بعده، فالـTTS بيتقفل
       في نص الجملة التانية. الحل: أرضية زمنية محسوبة من طول النص (مش مؤقت ثابت) الخدمة
       ما تقفلش قبلها، وonDone بيستنى باقي الأرضية بدل ما يقفل فورًا. */
    private int speechGen;
    private long speechStartMs;
    private long speechFloorMs;
    private final Handler h = new Handler();
    private int lastStartId;
    private boolean done;
    private final Runnable finishNow = new Runnable() {
        @Override
        public void run() {
            finish();
        }
    };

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
        /* A new alert replaces the one that is playing: release it here, on purpose, instead of
           overwriting the field and letting the first callback close the second sound. */
        lastStartId = startId;
        releaseAudio();
        h.removeCallbacksAndMessages(null);
        done = false;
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
            Data.log("prayer alert: adhan sound unavailable for " + name + ", played a plain tone instead");
        }
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            for (String old : OLD_CHANNELS) {
                try {
                    nm.deleteNotificationChannel(old);
                } catch (Throwable ignored) {
                }
            }
            NotificationChannel q = new NotificationChannel(CH_QUIET, "تنبيه الصلاة (صوت التطبيق)", NotificationManager.IMPORTANCE_LOW);
            q.setSound(null, null);
            q.setBypassDnd(true);
            nm.createNotificationChannel(q);
            NotificationChannel pl = new NotificationChannel(CH_PLAIN, "تنبيه الصلاة (نغمة)", NotificationManager.IMPORTANCE_HIGH);
            pl.setBypassDnd(true);
            nm.createNotificationChannel(pl);
            NotificationChannel tc = new NotificationChannel(CH_TONE, "تنبيه الصلاة (الجملة بصوت)", NotificationManager.IMPORTANCE_HIGH);
            tc.setSound(toneUri, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            tc.setBypassDnd(true);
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
        int id = notifyId(k, pre, post, hr);
        try {
            startForeground(id, b.build());
        } catch (Throwable e) {
            // foreground not allowed: fall back to a plain notification
            nm.notify(id, b.build());
        }
        /* One ceiling, and it is not the normal path: every sound below ends itself. The old code
           closed the service on a fixed 4 / 25 second timer whatever was still playing, which is
           what cut the sentence in the middle. */
        h.postDelayed(finishNow, CEILING_MS);
        if (type == PrayerAlerts.T_SILENT && (pre || post)) {
            h.postDelayed(finishNow, 3000);
        } else if (plain) {
            h.postDelayed(finishNow, PLAIN_SETTLE_MS);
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
        final int gen = ++speechGen;
        /* The engine is handed to the listener through a holder: onInit cannot see the local
           before it is assigned, and the field may already belong to a newer alert. */
        final TextToSpeech[] self = new TextToSpeech[1];
        final TextToSpeech eng = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int st) {
                final TextToSpeech me = self[0];
                if (me == null) {
                    Data.log("prayer voice: engine init before it was published, nothing to do");
                    return;
                }
                try {
                    /* A newer alert already took over: this engine must not touch the field. */
                    if (gen != speechGen) {
                        try { me.shutdown(); } catch (Throwable ignored) { }
                        return;
                    }
                    if (st != TextToSpeech.SUCCESS) {
                        Data.log("prayer voice: engine init failed (" + st + "), falling back to the tone");
                        beep();
                        return;
                    }
                    int r = me.setLanguage(new Locale("ar"));
                    if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                        Data.log("prayer voice: no Arabic voice on this device, falling back to the tone");
                        beep();
                        return;
                    }
                    me.setAudioAttributes(attrs());
                    me.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        @Override
                        public void onStart(String id) {
                            Data.log("prayer voice: start " + id);
                        }

                        @Override
                        public void onDone(String id) {
                            /* onDone means the engine finished synthesising/queueing, not that the
                               speaker finished. Wait out the rest of the floor before closing. */
                            long elapsed = android.os.SystemClock.elapsedRealtime() - speechStartMs;
                            long left = speechFloorMs + TTS_TAIL_MS - elapsed;
                            Data.log("prayer voice: done " + id + " after " + elapsed + "ms, floor "
                                    + speechFloorMs + "ms, closing in " + Math.max(0, left) + "ms");
                            if (left <= 0) {
                                finishNow.run();
                            } else {
                                h.postDelayed(finishNow, left);
                            }
                        }

                        @Override
                        public void onError(String id) {
                            Data.log("prayer voice: error " + id);
                            finish();
                        }
                    });
                    Bundle p = new Bundle();
                    speechStartMs = android.os.SystemClock.elapsedRealtime();
                    /* ~9 حرف/ثانية للتلاوة العربية، بحد أدنى 3 ثواني: الأرضية دي هي اللي بتمنع
                       القطع بعد أول جملة. 110ms لكل حرف تعادل 9 حروف في الثانية. */
                    speechFloorMs = Math.max(3000L, phrase.length() * 110L);
                    Data.log("prayer voice: speaking " + phrase.length() + " chars, floor " + speechFloorMs + "ms");
                    me.speak(phrase, TextToSpeech.QUEUE_FLUSH, p, "awpr");
                    h.postDelayed(finishNow, speechFloorMs + TTS_TAIL_MS);
                } catch (Throwable e) {
                    Data.log("prayer voice: speak threw " + e);
                    beep();
                }
            }
        });
        self[0] = eng;
        tts = eng;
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

    /** Stops whatever is playing, on purpose. Used when a new alert replaces the one on screen. */
    private void releaseAudio() {
        try {
            if (mp != null) {
                mp.release();
            }
        } catch (Throwable ignored) {
        }
        mp = null;
        try {
            if (tts != null) {
                tts.shutdown();
            }
        } catch (Throwable ignored) {
        }
        tts = null;
    }

    /** A different id for every prayer and every kind: one alert must never replace another's sound. */
    private static int notifyId(int k, boolean pre, boolean post, boolean hr) {
        if (post) {
            return 4420 + k;
        }
        if (hr) {
            return 4430 + k;
        }
        return pre ? 4400 + k : 4410 + k;
    }

    private void finish() {
        if (done) {
            return;
        }
        done = true;
        h.removeCallbacksAndMessages(null);
        releaseAudio();
        stopForeground(false);
        stopSelf(lastStartId);
    }

    @Override
    public void onDestroy() {
        done = true;
        h.removeCallbacksAndMessages(null);
        releaseAudio();
        super.onDestroy();
    }
}
