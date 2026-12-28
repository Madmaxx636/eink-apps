package app.eink.clock;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.text.format.DateFormat;

import java.util.Date;

import app.eink.core.InkPrefs;

/** A daily nudge to go to bed, which says how long there is until the next alarm. */
final class Bedtime {
    private Bedtime() {}

    static boolean on(Context c) { return InkPrefs.getBool(c, "bedOn", false); }
    static int hour(Context c) { return InkPrefs.getInt(c, "bedH", 22); }
    static int minute(Context c) { return InkPrefs.getInt(c, "bedM", 30); }

    static void set(Context c, boolean on, int hour, int minute) {
        InkPrefs.put(c, "bedOn", on);
        InkPrefs.put(c, "bedH", hour);
        InkPrefs.put(c, "bedM", minute);
        Scheduler.bedtime(c);
    }

    /** The next time the reminder is due. */
    static long next(Context c) {
        Alarm a = new Alarm();
        a.hour = hour(c);
        a.minute = minute(c);
        a.days = Alarm.ALL_DAYS;
        return a.nextTrigger(System.currentTimeMillis());
    }

    static void remind(Context c) {
        long now = System.currentTimeMillis(), alarm = Long.MAX_VALUE;
        for (Alarm a : AlarmStore.all(c)) if (a.enabled) alarm = Math.min(alarm, a.nextTrigger(now));
        String text = "";
        if (alarm - now < 16 * 3600000L) {
            long mins = (alarm - now) / 60000;
            text = "Next alarm " + DateFormat.getTimeFormat(c).format(new Date(alarm)) + ", in " + mins / 60 + " h " + mins % 60 + " min";
        }
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("bedtime", "Bedtime reminder", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(c, 3, new Intent(c, ClockActivity.class).putExtra("tab", ClockActivity.TAB_ALARMS),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        nm.notify(88, new Notification.Builder(c, "bedtime").setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("Time for bed").setContentText(text).setContentIntent(open).setAutoCancel(true).build());
    }
}
