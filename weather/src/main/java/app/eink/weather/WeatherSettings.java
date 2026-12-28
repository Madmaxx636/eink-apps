package app.eink.weather;

import android.widget.LinearLayout;

import app.eink.core.InkPrefs;
import app.eink.core.SettingsActivity;
import app.eink.core.Ui;

public class WeatherSettings extends SettingsActivity {
    @Override protected void extraRows(LinearLayout col) {
        final String[] ids = {"auto", "metric", "imperial"};
        final String[] names = {"Automatic (from your language)", "Metric: °C, km/h, mm", "Imperial: °F, mph, inches"};
        int idx = Math.max(0, java.util.Arrays.asList(ids).indexOf(InkPrefs.getStr(this, "units", "auto")));
        final int sel = idx;
        add(Ui.row(this, "Units", names[idx], () ->
                Ui.choose(this, "Units", names, sel, i -> { InkPrefs.put(this, "units", ids[i]); recreate(); })));

        String source = InkPrefs.getStr(this, "source", Sources.BEST);
        final int si = Sources.index(source);
        final String[] sources = new String[Sources.IDS.length];
        for (int i = 0; i < sources.length; i++) sources[i] = Sources.NAMES[i] + ". " + Sources.ABOUT[i];
        add(Ui.row(this, "Forecast source", sources[si], () ->
                Ui.choose(this, "Forecast source", sources, si, i -> { InkPrefs.put(this, "source", Sources.IDS[i]); recreate(); })));

        boolean aq = InkPrefs.getBool(this, "airQuality", true);
        add(Ui.row(this, "Air quality and pollen", (aq ? "On" : "Off") + ". Asks air-quality-api.open-meteo.com for the city's coordinates.", () -> {
            InkPrefs.put(this, "airQuality", !InkPrefs.getBool(this, "airQuality", true));
            InkPrefs.put(this, "cacheKey", "");
            recreate();
        }));
        boolean al = InkPrefs.getBool(this, "alerts", true);
        add(Ui.row(this, "Weather warnings (US only)", (al ? "On" : "Off") + ". Asks api.weather.gov, the National Weather Service, for the city's coordinates.", () -> {
            InkPrefs.put(this, "alerts", !InkPrefs.getBool(this, "alerts", true));
            InkPrefs.put(this, "cacheKey", "");
            recreate();
        }));

        boolean lookup = InkPrefs.getBool(this, "nameLookup", true);
        add(Ui.row(this, "Look up the town name online", (lookup ? "On" : "Off") + ". Only used for My location, when the phone cannot name it itself: "
                + "asks nominatim.openstreetmap.org with the rounded coordinates.", () -> {
            InkPrefs.put(this, "nameLookup", !InkPrefs.getBool(this, "nameLookup", true));
            recreate();
        }));

        add(Ui.row(this, "Data sources", "Forecast and air quality: Open-Meteo.com; MET Norway (api.met.no) or weather.gov when chosen as the source. US warnings: weather.gov. Satellite: NOAA. Town names: your phone or OpenStreetMap.", null));

        final int[] mins = {15, 30, 60, 180};
        final String[] minNames = {"15 minutes", "30 minutes", "1 hour", "3 hours"};
        int cur = InkPrefs.getInt(this, "maxAge", 30), mi = 1;
        for (int i = 0; i < mins.length; i++) if (mins[i] == cur) mi = i;
        final int msel = mi;
        add(Ui.row(this, "Refresh when older than", minNames[mi] + ". Only happens when you open the app.", () ->
                Ui.choose(this, "Refresh when older than", minNames, msel, i -> { InkPrefs.put(this, "maxAge", mins[i]); recreate(); })));
    }
}
