package app.eink.calendar;

import android.Manifest;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.widget.RemoteViews;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import app.eink.core.CalEvents;

/** The next few events on the home screen. */
public class AgendaWidget extends AppWidgetProvider {
    private static final int[] LINES = {R.id.line1, R.id.line2, R.id.line3, R.id.line4, R.id.line5, R.id.line6};

    static void update(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, AgendaWidget.class));
        if (ids.length > 0) m.updateAppWidget(ids, views(c));
    }

    private static RemoteViews views(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        long now = System.currentTimeMillis();
        v.setTextViewText(R.id.head, DateUtils.formatDateTime(c, now, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_ALL));
        List<String> lines = new ArrayList<>();
        if (c.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) lines.add("Open Calendar to allow access");
        else {
            long today = CalEvents.startOfDay(now);
            for (CalEvents.Event e : CalEvents.load(c, today, now + 30 * 86400000L)) {
                if (lines.size() >= LINES.length) break;
                if (e.end < now || (e.allDay && e.end <= today)) continue;
                long day = CalEvents.startOfDay(Math.max(e.begin, now));
                String when = day == today ? "" : DateUtils.formatDateTime(c, day, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_ALL) + " ";
                if (!e.allDay && e.begin >= today) when += DateFormat.getTimeFormat(c).format(new Date(e.begin)) + " ";
                else if (day == today) when = "Today ";
                lines.add(when + " " + (e.title == null || e.title.isEmpty() ? "(No title)" : e.title));
            }
            if (lines.isEmpty()) lines.add("Nothing in the next 30 days");
        }
        for (int i = 0; i < LINES.length; i++) v.setTextViewText(LINES[i], i < lines.size() ? lines.get(i) : "");
        v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, 0, new Intent(c, CalendarActivity.class), PendingIntent.FLAG_IMMUTABLE));
        return v;
    }

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { m.updateAppWidget(ids, views(c)); }

    @Override public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (Intent.ACTION_PROVIDER_CHANGED.equals(a) || Intent.ACTION_TIME_CHANGED.equals(a) || Intent.ACTION_TIMEZONE_CHANGED.equals(a)) update(c);
        else super.onReceive(c, i);
    }
}
