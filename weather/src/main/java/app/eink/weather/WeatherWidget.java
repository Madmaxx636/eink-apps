package app.eink.weather;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.text.format.DateFormat;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** The current weather on the home screen, drawn from the last saved forecast. */
public class WeatherWidget extends AppWidgetProvider {
    static boolean placed(Context c) {
        return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, WeatherWidget.class)).length > 0;
    }

    static void update(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, WeatherWidget.class));
        if (ids.length > 0) m.updateAppWidget(ids, views(c));
    }

    private static RemoteViews views(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        Api.Place p = Saved.place(c);
        Forecast f = Saved.forecast(c);
        if (f == null) {
            v.setTextViewText(R.id.temp, "–");
            v.setTextViewText(R.id.sky, "Open Weather");
            v.setTextViewText(R.id.range, p == null ? "to pick a place" : "to load the forecast");
            v.setTextViewText(R.id.place, p == null ? "" : p.name);
        } else {
            v.setTextViewText(R.id.temp, deg(f.temp));
            v.setTextViewText(R.id.sky, Api.describe(f.code));
            String rain = f.dn > 0 && !Double.isNaN(f.dProb[0]) ? "  ·  rain " + Math.round(f.dProb[0]) + "%" : "";
            if (f.dn > 0) v.setTextViewText(R.id.range, "H " + deg(f.dMax[0]) + "  L " + deg(f.dMin[0]) + rain);
            SimpleDateFormat at = new SimpleDateFormat(DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm a", Locale.getDefault());
            v.setTextViewText(R.id.place, p.name + "  ·  " + at.format(new Date(Saved.time(c))));
        }
        v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, 0, new Intent(c, WeatherActivity.class), PendingIntent.FLAG_IMMUTABLE));
        return v;
    }

    private static String deg(double d) { return Double.isNaN(d) ? "–" : Math.round(d) + "°"; }

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        m.updateAppWidget(ids, views(c));
        Refresh.schedule(c);
        if (System.currentTimeMillis() - Saved.time(c) < 30 * 60000L) return;
        final PendingResult pending = goAsync();
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try { Refresh.run(app); } finally { pending.finish(); }
        }).start();
    }

    @Override public void onDisabled(Context c) { Refresh.schedule(c); }
}
