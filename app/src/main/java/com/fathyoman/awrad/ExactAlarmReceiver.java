package com.fathyoman.awrad;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 1.418: Android 12+ sends this when the user grants (or revokes) the exact-alarm permission.
 * Every reminder was armed inexactly while it was off, so arm them again exactly right now
 * instead of waiting for the next app start.
 */
public class ExactAlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            Data.init(context);
            Extras.init(context);
            Extras.rescheduleAll();
            HijriAlarm.rescheduleAll(context);
            PrayerAlerts.schedule(context);
            PrayerNotif.update(context);
            AwNext.refreshAll(context);
            Absence.reschedule(context);
            Data.log("exact alarm permission changed: rescheduled");
        } catch (Throwable ignored) {
        }
    }
}
