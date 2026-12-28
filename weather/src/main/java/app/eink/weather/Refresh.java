package app.eink.weather;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.format.DateFormat;

import java.text.SimpleDateFormat;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import app.eink.core.InkPrefs;

/**
 * Updates the forecast about once an hour, only while there is a widget on the home screen or warnings are turned on.
 * It uses the place already saved: the phone's location is never read in the background.
 */
public class Refresh extends JobService {
    private static final int JOB = 7;

    static boolean notifyOn(Context c) { return InkPrefs.getBool(c, "notifySevere", false); }

    /** Starts or stops the hourly job to match what the user has turned on. */
    static void schedule(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (!notifyOn(c) && !WeatherWidget.placed(c)) {
            js.cancel(JOB);
            return;
        }
        if (js.getPendingJob(JOB) != null) return;
        js.schedule(new JobInfo.Builder(JOB, new ComponentName(c, Refresh.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(60 * 60000L).setPersisted(true).build());
    }

    /** Fetches now, then updates the widget and posts any new warning. Slow: call from a background thread. */
    static boolean run(Context c) {
        Api.Place p = Saved.place(c);
        if (p == null) return true;
        String key = Saved.cacheKey(c, p);
        Saved.Download d = Saved.download(c, p);
        if (d.json != null && key.equals(Saved.cacheKey(c, Saved.place(c)))) Saved.keep(c, d, key);
        WeatherWidget.update(c);
        if (d.json != null && notifyOn(c)) warn(c, p, d);
        return d.json != null;
    }

    private static void warn(Context c, Api.Place p, Saved.Download d) {
        try {
            String alerts = d.alerts;
            if (alerts == null && p.isUs()) alerts = Api.alerts(p);
            Forecast f = Forecast.parse(d.json, null, alerts);
            if (p.isUs()) {
                for (Forecast.Alert a : f.alerts) {
                    post(c, a.event + "|" + a.onset + "|" + p.name, a.event + " · " + p.name,
                            a.headline.isEmpty() ? a.description : a.headline);
                }
            } else for (Severe.Warning w : Severe.check(f)) {
                SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.ROOT),
                        out = new SimpleDateFormat(DateFormat.is24HourFormat(c) ? "EEE HH:mm" : "EEE h a", Locale.getDefault());
                String at = out.format(in.parse(f.hTime[w.hour]));
                post(c, w.key + "|" + p.name, w.title + " · " + p.name, "From about " + at + ". From the forecast, not an official warning.");
            }
        } catch (Exception ignored) {
            // No warning this time; the next run tries again.
        }
    }

    /** Each warning is shown once. */
    private static void post(Context c, String key, String title, String text) {
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        SharedPreferences sp = c.getSharedPreferences("severe", Context.MODE_PRIVATE);
        Set<String> shown = new HashSet<>(sp.getStringSet("shown", new HashSet<>()));
        if (shown.contains(key)) return;
        if (shown.size() > 100) shown.clear();
        shown.add(key);
        sp.edit().putStringSet("shown", shown).apply();
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("warnings", "Severe weather", NotificationManager.IMPORTANCE_HIGH));
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, WeatherActivity.class), PendingIntent.FLAG_IMMUTABLE);
        nm.notify(key.hashCode(), new Notification.Builder(c, "warnings").setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open).setAutoCancel(true).build());
    }

    @Override public boolean onStartJob(final JobParameters params) {
        new Thread(() -> {
            run(getApplicationContext());
            jobFinished(params, false);
        }).start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) { return false; }
}
