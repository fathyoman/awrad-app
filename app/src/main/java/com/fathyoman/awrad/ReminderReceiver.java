package com.fathyoman.awrad;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import org.json.JSONObject;

/** Fires one saved reminder: title and text come from the reminder list in Settings. */
public class ReminderReceiver extends BroadcastReceiver {

    public static final String CHANNEL = "awrad-reminders-v2"; // قناة صوتية عالية الأهمية (42626747)
    public static final String ACTION_SNOOZE = "com.fathyoman.awrad.REMIND_SNOOZE";
    public static final String ACTION_SNOOZE_FIRE = "com.fathyoman.awrad.REMIND_SNOOZE_FIRE";

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            Data.init(context);
            Extras.init(context);
            String action = intent == null ? "" : intent.getAction();
            String id = intent == null ? null : intent.getStringExtra("id");
            if (id == null || id.length() == 0) {
                return;
            }
            // a snoozed reminder fires without re-checking its day filters
            boolean snoozed = ACTION_SNOOZE_FIRE.equals(action);
            if (ACTION_SNOOZE.equals(action)) {
                snooze(context, intent, id);
                return;
            }
            JSONObject o = Extras.notif(id);
            if (o == null && snoozed && intent.getStringExtra("title") != null) {
                // 1.416: a one-time reminder deletes its entry once shown, but the notification it
                // posted still offers snooze - the alarm carries the words so the snooze can fire
                o = new JSONObject();
                o.put("id", id);
                o.put("title", intent.getStringExtra("title"));
                o.put("text", intent.getStringExtra("text") == null ? "" : intent.getStringExtra("text"));
                o.put("page", intent.getStringExtra("page") == null ? "" : intent.getStringExtra("page"));
                String sndExtra = intent.getStringExtra("snd");
                if (sndExtra != null) {
                    o.put("snd", sndExtra);
                }
            }
            if (o == null || !o.optBoolean("on", true)) {
                return;
            }
            if (Reminders.paused(context) && !snoozed) {
                // 1.417: alarms are one-shots, so a reminder that fires while notifications are
                // paused must still arm tomorrow's occurrence instead of dying here
                Extras.scheduleAll();
                return; // إيقاف مؤقت لكل التنبيهات
            }
            if (!snoozed && !Reminders.matchesToday(o)) {
                Extras.scheduleAll(); // quiet today, but keep the daily re-arm going
                return;
            }
            String title = Reminders.substituteName(o.optString("title", "تذكير"));
            String text = o.optString("text", "");
            if (Reminders.hasNameToken(title) || Reminders.hasNameToken(text)) {
                text = Reminders.substituteName(text);
            } else {
                text = Reminders.personalize(text);
            }
            String page = o.optString("page", "");

            NotificationManager nm =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
                return;
            }
            // 42626747: الصوت لكل تذكير؛ الفاضي يتبع الإعداد العام
            String snd = o.optString("snd", "");
            final int sndMode = "on".equals(snd) ? 0 : "silent".equals(snd) ? 1
                    : "vibrate".equals(snd) ? 2 : Reminders.sound(context);
            String channel = sndMode == 1 ? Reminders.CHANNEL_SILENT
                    : sndMode == 2 ? Reminders.CHANNEL_VIBRATE : CHANNEL;
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel def = new NotificationChannel(CHANNEL, "تذكير الأوراد",
                        NotificationManager.IMPORTANCE_HIGH);
                def.setBypassDnd(true); // يصوّت في وضع عدم الإزعاج لو الإذن متاح
                nm.createNotificationChannel(def);
                NotificationChannel silent = new NotificationChannel(Reminders.CHANNEL_SILENT,
                        "تذكير الأوراد (صامت)", NotificationManager.IMPORTANCE_LOW);
                silent.setSound(null, null);
                nm.createNotificationChannel(silent);
                NotificationChannel vibrate = new NotificationChannel(Reminders.CHANNEL_VIBRATE,
                        "تذكير الأوراد (اهتزاز)", NotificationManager.IMPORTANCE_DEFAULT);
                vibrate.setSound(null, null);
                nm.createNotificationChannel(vibrate);
            }
            Notification n = buildFor(context, o, id, sndMode, title, text, channel, page, false);
            if (n != null) {
                nm.notify(id.hashCode(), n);
            }
            Extras.audit("notification shown " + id);
            // 1.416: a one-time reminder is done once shown; the entry goes, the notification stays
            if (o.optString("date", "").length() > 0) {
                Extras.removeNotifQuiet(id);
            }
            // prayer times shift daily, so arm the next occurrence right away
            Extras.scheduleAll();
        } catch (Throwable e) {
            Data.log("reminder failed: " + e);
        }
    }

    /** Notification sound choice for one reminder entry (its own snd wins over the global setting). */
    static int sndModeFor(Context context, JSONObject o) {
        String snd = o.optString("snd", "");
        return "on".equals(snd) ? 0 : "silent".equals(snd) ? 1
                : "vibrate".equals(snd) ? 2 : Reminders.sound(context);
    }

    /**
     * 1.416: renaming a reminder must update a notification that is already on screen, and
     * deleting or switching one off must take it down - the reviewer saw the old name stay.
     * Silent no-op when nothing is showing for that id.
     */
    static void refreshIfShown(Context context, String id) {
        try {
            NotificationManager nm =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
                return;
            }
            boolean shown = false;
            if (Build.VERSION.SDK_INT >= 23) {
                android.service.notification.StatusBarNotification[] live = nm.getActiveNotifications();
                for (int i = 0; live != null && i < live.length; i++) {
                    if (live[i] != null && live[i].getId() == id.hashCode()) {
                        shown = true;
                        break;
                    }
                }
            }
            if (!shown) {
                return;
            }
            JSONObject o = Extras.notif(id);
            if (o == null || !o.optBoolean("on", true)) {
                nm.cancel(id.hashCode());
                return;
            }
            int sndMode = sndModeFor(context, o);
            String channel = sndMode == 1 ? Reminders.CHANNEL_SILENT
                    : sndMode == 2 ? Reminders.CHANNEL_VIBRATE : CHANNEL;
            String title = Reminders.substituteName(o.optString("title", "تذكير"));
            String text = o.optString("text", "");
            if (Reminders.hasNameToken(title) || Reminders.hasNameToken(text)) {
                text = Reminders.substituteName(text);
            } else {
                text = Reminders.personalize(text);
            }
            Notification n = buildFor(context, o, id, sndMode, title, text, channel,
                    o.optString("page", ""), true);
            if (n != null) {
                nm.notify(id.hashCode(), n);
            }
        } catch (Throwable e) {
            Data.log("reminder refresh failed " + id + ": " + e);
        }
    }

    /** Builds one reminder notification; shared by the alarm receiver and by refreshIfShown. */
    private static Notification buildFor(Context context, JSONObject o, String id, int sndMode,
                                         String title, String text, String channel, String page,
                                         boolean quiet) {
        Intent open;
        if (page != null && page.length() > 0) {
            open = new Intent(context, PageActivity.class);
            open.putExtra("page", page);
        } else {
            open = new Intent(context, MainActivity.class);
        }
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pi = PendingIntent.getActivity(context, id.hashCode(), open, flags);

        Intent snooze = new Intent(context, ReminderReceiver.class);
        snooze.setAction(ACTION_SNOOZE);
        snooze.putExtra("id", id);
        snooze.putExtra("title", title);
        snooze.putExtra("text", text);
        snooze.putExtra("page", page == null ? "" : page);
        snooze.putExtra("snd", o.optString("snd", ""));
        PendingIntent snoozePi = PendingIntent.getBroadcast(context,
                (id + "#snz").hashCode(), snooze, flags);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(context, channel);
        } else {
            b = new Notification.Builder(context);
        }
        b.setSmallIcon(R.drawable.ic_stat_awrad).setColor(0xFF0B7A5A)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .addAction(new Notification.Action.Builder(null, "تأجيل ١٠ دقائق",
                        snoozePi).build());
        if (sndMode == 2 || sndMode == 0) {
            b.setVibrate(new long[]{0, 200, 100, 200});
        }
        if (Build.VERSION.SDK_INT < 26 && sndMode == 0) {
            b.setPriority(Notification.PRIORITY_HIGH);
        }
        // 1.416: renaming a reminder re-posts the same notification; it must not buzz again
        b.setOnlyAlertOnce(quiet);
        return b.build();
    }

    /** Re-arms the same reminder ten minutes from now, bypassing its day filters. */
    private void snooze(Context context, Intent from, String id) {
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager)
                    context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(id.hashCode());
            }
            Intent i = new Intent(context, ReminderReceiver.class);
            i.setAction(ACTION_SNOOZE_FIRE);
            i.putExtra("id", id);
            // 1.416: carry the words forward so the snooze still works after a one-time entry is gone
            if (from != null) {
                i.putExtra("title", from.getStringExtra("title"));
                i.putExtra("text", from.getStringExtra("text"));
                i.putExtra("page", from.getStringExtra("page"));
                i.putExtra("snd", from.getStringExtra("snd"));
            }
            PendingIntent pi = PendingIntent.getBroadcast(context, (id + "#snzfire").hashCode(), i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            android.app.AlarmManager am =
                    (android.app.AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (am != null) {
                am.set(android.app.AlarmManager.RTC_WAKEUP,
                        System.currentTimeMillis() + 10 * 60_000L, pi);
            }
        } catch (Throwable e) {
            Data.log("snooze failed: " + e);
        }
    }
}
