package app.eink.weather;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

import app.eink.core.InkPrefs;

/** What the screen, the widget and the background check all read from storage: the place, the units and the last forecast. */
final class Saved {
    private Saved() {}

    /** The place last on screen, or null. */
    static Api.Place place(Context c) {
        try {
            if (InkPrefs.getBool(c, "useHere", false)) {
                String h = InkPrefs.getStr(c, "here", "");
                return h.isEmpty() ? null : Api.Place.fromJson(new JSONObject(h));
            }
            JSONArray a = new JSONArray(InkPrefs.getStr(c, "places", "[]"));
            if (a.length() == 0) return null;
            return Api.Place.fromJson(a.getJSONObject(Math.max(0, Math.min(InkPrefs.getInt(c, "placeIdx", 0), a.length() - 1))));
        } catch (JSONException e) {
            return null;
        }
    }

    static boolean imperial(Context c) {
        String u = InkPrefs.getStr(c, "units", "auto");
        if (!u.equals("auto")) return u.equals("imperial");
        String country = Locale.getDefault().getCountry();
        return country.equals("US") || country.equals("LR") || country.equals("MM");
    }

    static String source(Context c) { return InkPrefs.getStr(c, "source", Sources.BEST); }

    /** Identifies what a saved forecast was made for, so one for another place or unit is not shown. */
    static String cacheKey(Context c, Api.Place p) {
        if (p == null) return "";
        return p.lat + "," + p.lon + "," + source(c) + imperial(c) + InkPrefs.getBool(c, "airQuality", true) + InkPrefs.getBool(c, "alerts", true);
    }

    /** The last forecast for the current place, or null if there is none. */
    static Forecast forecast(Context c) {
        Api.Place p = place(c);
        String json = InkPrefs.getStr(c, "cache", null);
        if (p == null || json == null || !InkPrefs.getStr(c, "cacheKey", "").equals(cacheKey(c, p))) return null;
        try {
            return Forecast.parse(json, InkPrefs.getStr(c, "cacheAq", null), InkPrefs.getStr(c, "cacheAlerts", null));
        } catch (JSONException e) {
            return null;
        }
    }

    static long time(Context c) { return InkPrefs.sp(c).getLong("cacheTime", 0); }

    /** One download of everything about a place. Slow: call from a background thread. */
    static final class Download {
        String json, aq, alerts, error, note;
    }

    static Download download(Context c, Api.Place p) {
        boolean imp = imperial(c);
        boolean wantAq = InkPrefs.getBool(c, "airQuality", true), wantAlerts = InkPrefs.getBool(c, "alerts", true) && p.isUs();
        String source = source(c);
        Download d = new Download();
        d.note = Sources.name(source);
        try { d.json = Api.forecast(p, imp); } catch (Exception e) { d.error = e.getMessage() == null ? "No connection" : e.getMessage(); }
        // Another source is laid over that forecast; if it fails, the forecast still shows and says so.
        if (d.json != null && !source.equals(Sources.BEST)) try {
            d.json = Sources.overlay(d.json, Sources.fetch(source, p), imp, System.currentTimeMillis() / 1000);
            if (source.equals("met")) d.note += " (after 2½ days: Open-Meteo)";
        } catch (Exception e) {
            d.note = Sources.name(source) + " " + (e.getMessage() != null && e.getMessage().startsWith("only") ? e.getMessage() : "did not answer")
                    + "; showing " + Sources.NAMES[0];
        }
        // These two are extras: if they fail the forecast still shows.
        if (d.json != null && wantAq) try { d.aq = Api.airQuality(p); } catch (Exception ignored) {}
        if (d.json != null && wantAlerts) try { d.alerts = Api.alerts(p); } catch (Exception ignored) {}
        return d;
    }

    static void keep(Context c, Download d, String key) {
        InkPrefs.sp(c).edit().putString("cache", d.json).putString("cacheAq", d.aq).putString("cacheAlerts", d.alerts)
                .putString("cacheNote", d.note).putString("cacheKey", key).putLong("cacheTime", System.currentTimeMillis()).apply();
    }
}
