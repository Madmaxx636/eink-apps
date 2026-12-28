package app.eink.weather;

import android.os.Bundle;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import app.eink.core.Display;
import app.eink.core.InkActivity;
import app.eink.core.InkPrefs;
import app.eink.core.PagedScroll;
import app.eink.core.Ui;

public class WeatherActivity extends InkActivity {
    private PagedScroll page;
    private final List<Api.Place> places = new ArrayList<>();
    private int idx;                       // HERE for "my location", else an index into places
    private static final int HERE = -1, REQ_LOCATION = 7;
    private Api.Place here;                // where the phone was last seen; null until location is used
    private Locator locator;
    private String loadingKey;             // the place being fetched, or null
    private boolean loading, naming;
    private String error;
    private TextView refreshBtn;
    private Forecast fc;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        page = new PagedScroll(this);
        setScreen("Weather", page);
        refreshBtn = addBarButton("Refresh", () -> fetch(true));
        addSettingsButton();
        locator = new Locator(this);
        loadPlaces();
    }

    @Override protected Class<? extends android.app.Activity> settingsClass() { return WeatherSettings.class; }

    @Override protected boolean onPage(int dir) { return page.turn(dir); }

    @Override protected void onResume() {
        super.onResume();
        if (idx == HERE) follow();
        if (current() == null) { render(); return; }
        long age = System.currentTimeMillis() - InkPrefs.sp(this).getLong("cacheTime", 0);
        boolean stale = age > InkPrefs.getInt(this, "maxAge", 30) * 60000L || !InkPrefs.getStr(this, "cacheKey", "").equals(cacheKey());
        if (stale) fetch(false); else render();
    }

    @Override protected void onPause() {
        locator.stop();
        super.onPause();
    }

    /** The place on screen: the phone's position or a saved city. Null if there is neither yet. */
    private Api.Place current() {
        if (idx == HERE) return here;
        return idx >= 0 && idx < places.size() ? places.get(idx) : null;
    }

    private boolean imperial() {
        String u = InkPrefs.getStr(this, "units", "auto");
        if (u.equals("auto")) {
            String c = Locale.getDefault().getCountry();
            return c.equals("US") || c.equals("LR") || c.equals("MM");
        }
        return u.equals("imperial");
    }

    private String source() { return InkPrefs.getStr(this, "source", Sources.BEST); }

    private String cacheKey() {
        Api.Place p = current();
        if (p == null) return "";
        return p.lat + "," + p.lon + "," + source() + imperial() + InkPrefs.getBool(this, "airQuality", true) + InkPrefs.getBool(this, "alerts", true);
    }

    // ---- places ----

    private void loadPlaces() {
        places.clear();
        try {
            JSONArray a = new JSONArray(InkPrefs.getStr(this, "places", "[]"));
            for (int i = 0; i < a.length(); i++) places.add(Api.Place.fromJson(a.getJSONObject(i)));
        } catch (JSONException ignored) {}
        try {
            String h = InkPrefs.getStr(this, "here", "");
            if (!h.isEmpty()) here = Api.Place.fromJson(new org.json.JSONObject(h));
        } catch (JSONException ignored) {}
        int saved = InkPrefs.getInt(this, "placeIdx", 0);
        idx = InkPrefs.getBool(this, "useHere", false) ? HERE : Math.max(0, Math.min(saved, places.size() - 1));
    }

    private void savePlaces() {
        JSONArray a = new JSONArray();
        try { for (Api.Place p : places) a.put(p.toJson()); } catch (JSONException ignored) {}
        InkPrefs.put(this, "places", a.toString());
        if (idx >= 0) InkPrefs.put(this, "placeIdx", idx);
        InkPrefs.put(this, "useHere", idx == HERE);
    }

    private void addCity() {
        Ui.prompt(this, "Add a city", "", "Search", q -> {
            if (q.isEmpty()) return;
            error = null;
            new Thread(() -> {
                try {
                    final List<Api.Place> found = Api.search(q);
                    runOnUiThread(() -> { if (!isDestroyed()) pickResult(found); });
                } catch (Exception e) {
                    runOnUiThread(() -> { if (!isDestroyed()) { error = "Could not search: " + e.getMessage(); render(); } });
                }
            }).start();
        });
    }

    private void pickResult(final List<Api.Place> found) {
        if (found.isEmpty()) { error = "No city found with that name"; render(); return; }
        String[] names = new String[found.size()];
        for (int i = 0; i < names.length; i++) names[i] = found.get(i).label();
        Ui.choose(this, "Which one?", names, -1, i -> {
            places.add(found.get(i));
            idx = places.size() - 1;
            savePlaces();
            fetch(true);
        });
    }

    private void placeMenu() {
        final List<String> names = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        names.add(here == null ? "◎ Use my location" : "◎ My location: " + here.name);
        actions.add(this::useLocation);
        for (int i = 0; i < places.size(); i++) {
            final int at = i;
            names.add(places.get(i).label());
            actions.add(() -> select(at));
        }
        names.add("+ Add a city");
        actions.add(this::addCity);
        if (idx == HERE && here != null) {
            names.add("Save this place as a city");
            actions.add(() -> {
                places.add(here);
                select(places.size() - 1);
            });
        }
        if (idx > 0) {
            names.add("↑ Move this city up");
            actions.add(() -> {
                places.add(idx - 1, places.remove(idx));
                idx--;
                savePlaces();
                render();
            });
        }
        if (idx >= 0 && idx < places.size()) {
            names.add("− Remove this city");
            actions.add(() -> Ui.confirm(this, "Remove city?", places.get(idx).label(), "Remove", () -> {
                places.remove(idx);
                idx = places.isEmpty() ? (here != null ? HERE : 0) : Math.max(0, idx - 1);
                savePlaces();
                if (idx == HERE) follow();
                if (current() == null) render(); else fetch(false);
            }));
        }
        Ui.choose(this, "Place", names.toArray(new String[0]), idx == HERE ? 0 : idx + 1, i -> actions.get(i).run());
    }

    private void select(int i) {
        locator.stop();
        idx = i;
        error = null;
        savePlaces();
        page.setPage(0);
        render();
        fetch(false);
    }

    // ---- the phone's location ----

    private void useLocation() {
        error = null;
        if (!Locator.granted(this)) {
            requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
            return;
        }
        idx = HERE;
        savePlaces();
        follow();
        render();
        if (here != null) fetch(false);
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code != REQ_LOCATION) return;
        if (Locator.granted(this)) useLocation();
        else {
            error = "Location was not allowed. You can allow it in Android Settings, under Apps, Weather, Permissions.";
            render();
        }
    }

    /** While "my location" is on screen: take the last known position, then keep listening. */
    private void follow() {
        if (!Locator.granted(this)) {
            error = "Location is not allowed. Tap the place name to try again.";
            return;
        }
        if (!locator.enabled()) {
            error = "Location is turned off on this phone.";
            return;
        }
        locator.start(this::moved);
        android.location.Location last = locator.lastKnown();
        if (last != null) moved(last);
    }

    private void moved(android.location.Location l) {
        if (idx != HERE || naming) return;
        final double la = Locator.round(l.getLatitude()), lo = Locator.round(l.getLongitude());
        if (here != null && Math.abs(here.lat - la) < 0.015 && Math.abs(here.lon - lo) < 0.015) return;
        naming = true;
        final boolean online = InkPrefs.getBool(this, "nameLookup", true);
        new Thread(() -> {
            final Api.Place p = Locator.describe(getApplicationContext(), la, lo, online);
            runOnUiThread(() -> {
                naming = false;
                if (isDestroyed()) return;
                here = p;
                try { InkPrefs.put(this, "here", p.toJson().toString()); } catch (JSONException ignored) {}
                if (idx != HERE) return;
                error = null;
                render();
                fetch(false);
            });
        }).start();
    }

    // ---- fetching ----

    private void fetch(final boolean force) {
        final Api.Place p = current();
        if (p == null) { render(); return; }
        final String key = cacheKey();
        if (loading && key.equals(loadingKey)) return;
        if (!force && InkPrefs.getStr(this, "cacheKey", "").equals(key)
                && System.currentTimeMillis() - InkPrefs.sp(this).getLong("cacheTime", 0) < 60000) { render(); return; }
        loading = true;
        loadingKey = key;
        error = null;
        refreshBtn.setText("Loading…");
        final boolean imp = imperial();
        final boolean wantAq = InkPrefs.getBool(this, "airQuality", true), wantAlerts = InkPrefs.getBool(this, "alerts", true) && p.isUs();
        final String source = source();
        render();
        new Thread(() -> {
            String json = null, aq = null, alerts = null, err = null, note = Sources.name(source);
            try { json = Api.forecast(p, imp); } catch (Exception e) { err = e.getMessage() == null ? "No connection" : e.getMessage(); }
            // Another source is laid over that forecast; if it fails, the forecast still shows and says so.
            if (json != null && !source.equals(Sources.BEST)) try {
                json = Sources.overlay(json, Sources.fetch(source, p), imp, System.currentTimeMillis() / 1000);
                if (source.equals("met")) note += " (after 2½ days: Open-Meteo)";
            } catch (Exception e) {
                note = Sources.name(source) + " " + (e.getMessage() != null && e.getMessage().startsWith("only") ? e.getMessage() : "did not answer")
                        + "; showing " + Sources.NAMES[0];
            }
            // These two are extras: if they fail the forecast still shows.
            if (json != null && wantAq) try { aq = Api.airQuality(p); } catch (Exception ignored) {}
            if (json != null && wantAlerts) try { alerts = Api.alerts(p); } catch (Exception ignored) {}
            final String j = json, a = aq, w = alerts, er = err, from = note;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (!key.equals(loadingKey)) return;     // another place was picked meanwhile; its own fetch will land
                loading = false;
                loadingKey = null;
                refreshBtn.setText("Refresh");
                if (!key.equals(cacheKey())) return;
                if (j != null) {
                    InkPrefs.sp(this).edit().putString("cache", j).putString("cacheAq", a).putString("cacheAlerts", w)
                            .putString("cacheNote", from).putString("cacheKey", key).putLong("cacheTime", System.currentTimeMillis()).apply();
                } else error = "Could not update: " + er;
                render();
            });
        }).start();
    }

    // ---- building blocks ----

    private static final int SIDE = 14;

    private View pad(View v, int top, int bottom) {
        v.setPadding(Display.dp(this, SIDE), Display.dp(this, top), Display.dp(this, SIDE), Display.dp(this, bottom));
        return v;
    }

    private TextView text(String s, float sp, boolean bold) { return Ui.text(this, s, sp, bold); }

    private TextView dim(String s, float sp) { return Ui.dimText(this, s, sp); }

    private View section(String title) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(title.toUpperCase(Locale.getDefault()), 12, true);
        t.setLetterSpacing(0.08f);
        pad(t, 14, 3);
        l.addView(t);
        l.addView(Ui.divider(this));
        l.setTag(PagedScroll.KEEP_WITH_NEXT);
        return l;
    }

    private String f0(double v) { return Double.isNaN(v) ? "–" : String.valueOf(Math.round(v)); }

    private String deg(double v) { return Double.isNaN(v) ? "–" : Math.round(v) + "°"; }

    private String windText(double speed, double dir, String unit) {
        return f0(speed) + " " + unit + (Double.isNaN(dir) ? "" : " " + compass(dir));
    }

    // ---- the screen ----

    private void render() {
        List<View> rows = new ArrayList<>();
        final Api.Place place = current();
        if (place == null) {
            if (idx == HERE && error == null) rows.add(Ui.row(this, "Finding where you are…", "This can take a minute outdoors, longer inside.", null));
            rows.add(Ui.row(this, "◎ Use my location", "Read only while Weather is open, and rounded to about a kilometre.", this::useLocation));
            rows.add(Ui.row(this, "+ Add a city", "Only the place you pick is sent to the weather service.", this::addCity));
            if (places.size() > 0) rows.add(Ui.row(this, "Saved cities", null, this::placeMenu));
            if (error != null) rows.add(Ui.row(this, error, null, null));
            page.setRows(rows);
            return;
        }

        TextView city = text((idx == HERE ? "◎ " : "") + place.name + "  ▾", 22, true);
        pad(city, 8, 0);
        city.setClickable(true);
        city.setOnClickListener(v -> placeMenu());
        city.setSingleLine(true);
        city.setEllipsize(android.text.TextUtils.TruncateAt.END);
        rows.add(city);
        TextView where = dim((idx == HERE ? "Your location · " : "") + place.label() + updatedText(), 12);
        pad(where, 0, 6);
        rows.add(where);

        if (error != null) rows.add(Ui.row(this, error, "Showing the last saved forecast", null));

        String json = InkPrefs.getStr(this, "cache", null);
        if (json == null || !InkPrefs.getStr(this, "cacheKey", "").equals(cacheKey())) {
            rows.add(Ui.row(this, loading ? "Loading…" : "No forecast yet", loading ? null : "Tap Refresh", null));
            page.setRows(rows);
            return;
        }
        try {
            fc = Forecast.parse(json, InkPrefs.getStr(this, "cacheAq", null), InkPrefs.getStr(this, "cacheAlerts", null));
        } catch (JSONException e) {
            rows.add(Ui.row(this, "The saved forecast could not be read", "Tap Refresh to load it again", null));
            page.setRows(rows);
            return;
        }
        final Forecast f = fc;
        boolean imp = imperial();

        // Now
        LinearLayout now = new LinearLayout(this);
        now.setGravity(Gravity.BOTTOM);
        TextView t = text(deg(f.temp), 44, true);
        now.addView(t, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(Display.dp(this, 12), 0, 0, Display.dp(this, 4));
        side.addView(text(Api.describe(f.code), 18, true));
        side.addView(dim("Feels like " + deg(f.feels) + "   Day " + deg(f.dMax[0]) + " / Night " + deg(f.dMin[0]), 13));
        now.addView(side, new LinearLayout.LayoutParams(0, -2, 1f));
        rows.add(pad(now, 2, 6));

        for (Forecast.Alert a : f.alerts) rows.add(alertRow(a));

        String sum = f.summary();
        String rain = !f.haveMinutely ? "" : f.rainInMinutes < 0 ? "No precipitation for at least 120 min."
                : f.rainInMinutes == 0 ? "Precipitation now." : "Precipitation starting in " + f.rainInMinutes + " min.";
        TextView summary = text((sum + " " + rain).trim(), 15, false);
        pad(summary, 4, 6);
        rows.add(summary);

        // Now: details in two columns
        rows.add(section("Right now"));
        String wu = f.windUnit.isEmpty() ? (imp ? "mph" : "km/h") : f.windUnit;
        String[][] pairs = {
                {"Wind", windText(f.wind, f.windDir, wu)}, {"Gusts", f0(f.gust) + " " + wu},
                {"Humidity", f0(f.humidity) + "%"}, {"Dew point", deg(f.dew)},
                {"Pressure", Double.isNaN(f.pressure) ? "–" : imp ? String.format(Locale.ROOT, "%.2f inHg", f.pressure * 0.02953) : f0(f.pressure) + " hPa"},
                {"Visibility", Double.isNaN(f.visibility) ? "–" : imp ? String.format(Locale.ROOT, "%.1f mi", f.visibility / 1609.34) : String.format(Locale.ROOT, "%.1f km", f.visibility / 1000)},
                {"Cloud cover", f0(f.cloud) + "%"}, {"UV index", (f.hUv.length > 0 && !Double.isNaN(f.hUv[0]) ? f0(f.hUv[0]) + " " + uvLevel(f.hUv[0]) : "–")},
                {"Rain today", Double.isNaN(f.dSum[0]) ? "–" : String.format(Locale.ROOT, imp ? "%.2f %s" : "%.1f %s", f.dSum[0], f.precipUnit.isEmpty() ? (imp ? "in" : "mm") : f.precipUnit)},
                {"Chance of rain", Double.isNaN(f.dProb[0]) ? "–" : f0(f.dProb[0]) + "%"},
                {"Sunrise", clock(f.sunrise[0])}, {"Sunset", clock(f.sunset[0])},
        };
        for (int i = 0; i < pairs.length; i += 2) rows.add(pairRow(pairs[i], pairs[i + 1]));

        // Hourly
        rows.add(section(Display.isEink(this) ? "Next 24 hours  (swipe sideways)" : "Next 24 hours"));
        rows.add(hourly(f));

        // Daily
        rows.add(section("Daily forecast  (tap a day for more)"));
        for (int i = 0; i < f.dn; i++) { rows.add(dayRow(f, i)); rows.add(Ui.divider(this)); }

        rows.add(section("Satellite"));
        rows.add(Ui.row(this, "Satellite image  ›", "A still picture from the NOAA GOES weather satellites. It does not move.",
                () -> startActivity(new android.content.Intent(this, SatelliteActivity.class)
                        .putExtra("lat", place.lat).putExtra("lon", place.lon).putExtra("name", place.name))));

        // Air and pollen
        boolean aqUs = aqUs();
        double aqi = aqUs ? f.aqiUs : f.aqiEu;
        boolean anyPollen = false;
        for (double p : f.pollen) if (!Double.isNaN(p)) anyPollen = true;
        if (!Double.isNaN(aqi) || anyPollen) {
            rows.add(section("Air and pollen"));
            if (!Double.isNaN(aqi)) {
                rows.add(pad(text("Air quality  " + f0(aqi) + "  " + aqName(aqi, aqUs) + (aqUs ? "  (US scale)" : "  (European scale)"), 15, true), 6, 0));
                rows.add(pad(dim("PM2.5 " + f0(f.pm25) + "   PM10 " + f0(f.pm10) + "   Ozone " + f0(f.ozone) + "   NO₂ " + f0(f.no2) + "   (µg/m³)", 13), 0, 6));
            }
            if (anyPollen) {
                StringBuilder b = new StringBuilder();
                for (int i = 0; i < f.pollen.length; i++) {
                    if (Double.isNaN(f.pollen[i])) continue;
                    if (b.length() > 0) b.append("   ");
                    b.append(f.pollenNames[i]).append(' ').append(f.pollen[i] <= 0 ? "none" : pollenLevel(f.pollen[i]).toLowerCase(Locale.ROOT));
                }
                rows.add(pad(text("Pollen  " + b, 14, false), 2, 6));
            }
        }

        rows.add(Ui.divider(this));
        rows.add(Ui.row(this, "Compare sources", "See what each weather service says, and pick one", this::compare));

        page.setRows(rows);
    }

    private void compare() {
        try {
            startActivity(new android.content.Intent(this, CompareActivity.class)
                    .putExtra("place", current().toJson().toString()).putExtra("imperial", imperial()));
        } catch (JSONException ignored) {}
    }

    /** When the forecast on screen was fetched, for the line under the place name. */
    private String updatedText() {
        long up = InkPrefs.sp(this).getLong("cacheTime", 0);
        if (up == 0 || !InkPrefs.getStr(this, "cacheKey", "").equals(cacheKey())) return "";
        return "\nUpdated " + DateUtils.formatDateTime(this, up,
                DateUtils.isToday(up) ? DateUtils.FORMAT_SHOW_TIME : DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_ALL)
                + "  ·  " + InkPrefs.getStr(this, "cacheNote", Sources.name(Sources.BEST));
    }

    private View pairRow(String[] a, String[] b) {
        LinearLayout r = new LinearLayout(this);
        pad(r, 3, 3);
        r.addView(cell(a), new LinearLayout.LayoutParams(0, -2, 1f));
        View second = b == null ? new View(this) : cell(b);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.leftMargin = Display.dp(this, 14);
        r.addView(second, lp);
        return r;
    }

    private View cell(String[] kv) {
        LinearLayout c = new LinearLayout(this);
        TextView k = dim(kv[0], 13);
        TextView v = text(kv[1], 14, true);
        v.setGravity(Gravity.END);
        v.setSingleLine(true);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(k, new LinearLayout.LayoutParams(-2, -2));
        c.addView(v, new LinearLayout.LayoutParams(0, -2, 1f));
        return c;
    }

    // ---- hourly: a small table, labels fixed on the left ----

    private View hourly(Forecast f) {
        int n = Math.min(f.hn, 24);
        boolean h24 = DateFormat.is24HourFormat(this);
        SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.ROOT), out = new SimpleDateFormat(h24 ? "HH:mm" : "h a", Locale.getDefault());
        boolean imp = imperial();
        String wu = f.windUnit.isEmpty() ? (imp ? "mph" : "km/h") : f.windUnit;
        String[] labels = {"Time", "Temp", "Feels", "Sky", "Rain", "Amount", "Wind (" + wu + ")", "Gusts", "UV"};

        // On e-ink, show as many whole columns as fit and move a page of them at a time, so none is ever cut off.
        int labelW = Display.dp(this, 74), minCol = Display.dp(this, 54);
        int avail = getResources().getDisplayMetrics().widthPixels - labelW - 2 * Display.dp(this, SIDE);
        int perPage = Math.max(3, avail / minCol);
        int colW = Display.isEink(this) ? avail / perPage : Display.dp(this, 58);

        LinearLayout row = new LinearLayout(this);
        LinearLayout left = column(labels, true, labelW, true);
        row.addView(left, new LinearLayout.LayoutParams(-2, -2));
        app.eink.core.SnapHScroll hs = new app.eink.core.SnapHScroll(this);
        if (Display.isEink(this)) hs.setPageWidth(colW * perPage);
        LinearLayout cols = new LinearLayout(this);
        for (int i = 0; i < n; i++) {
            String time;
            try { time = out.format(in.parse(f.hTime[i])); } catch (ParseException e) { time = f.hTime[i]; }
            String[] v = {time, deg(f.hTemp[i]), deg(f.hApp[i]), Api.shortName(f.hCode[i]),
                    Double.isNaN(f.hProb[i]) ? "–" : f0(f.hProb[i]) + "%",
                    Double.isNaN(f.hPrecip[i]) || f.hPrecip[i] <= 0 ? "–" : String.format(Locale.ROOT, imp ? "%.2f" : "%.1f", f.hPrecip[i]),
                    f0(f.hWind[i]) + (Double.isNaN(f.hDir[i]) ? "" : " " + compass(f.hDir[i])), f0(f.hGust[i]),
                    Double.isNaN(f.hUv[i]) ? "–" : f0(f.hUv[i])};
            cols.addView(column(v, i == 0, colW, false));
        }
        hs.addView(cols);
        row.addView(hs, new LinearLayout.LayoutParams(0, -2, 1f));
        pad(row, 4, 4);
        return row;
    }

    /** One column of the table. The first row and the left labels are bold. */
    private LinearLayout column(String[] cells, boolean boldAll, int width, boolean isLabel) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < cells.length; i++) {
            TextView t = i == 0 || boldAll ? text(cells[i], 13, true) : text(cells[i], 13, false);
            if (boldAll && i > 0) t.setTypeface(null, android.graphics.Typeface.NORMAL);
            if (isLabel) t.setTextColor(Display.dim(this));
            t.setSingleLine(true);
            t.setGravity(isLabel ? Gravity.START : Gravity.CENTER_HORIZONTAL);
            t.setPadding(0, Display.dp(this, 2), 0, Display.dp(this, 2));
            c.addView(t, new LinearLayout.LayoutParams(width, -2));
        }
        return c;
    }

    // ---- daily: two lines per day ----

    private View dayRow(final Forecast f, final int i) {
        boolean imp = imperial();
        String wu = f.windUnit.isEmpty() ? (imp ? "mph" : "km/h") : f.windUnit;
        String label, md = "";
        try {
            Date dt = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(f.dDate[i]);
            md = new SimpleDateFormat(DateFormat.getBestDateTimePattern(Locale.getDefault(), "Md"), Locale.getDefault()).format(dt);
            label = f.dDate[i].equals(f.today) ? "Today" : new SimpleDateFormat("EEE", Locale.getDefault()).format(dt);
        } catch (ParseException e) { label = f.dDate[i]; }

        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        pad(r, 6, 6);

        // line 1: the day, and high and low
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(text(label, 16, true), new LinearLayout.LayoutParams(-2, -2));
        TextView date = dim("  " + md, 13);
        top.addView(date, new LinearLayout.LayoutParams(0, -2, 1f));
        top.addView(text(deg(f.dMax[i]), 17, true), new LinearLayout.LayoutParams(-2, -2));
        top.addView(dim("  " + deg(f.dMin[i]), 15), new LinearLayout.LayoutParams(-2, -2));
        top.addView(dim("   ›", 16), new LinearLayout.LayoutParams(-2, -2));
        r.addView(top);

        // line 2: the weather, and how it feels
        LinearLayout mid = new LinearLayout(this);
        TextView sky = text(Api.describe(f.dCode[i]), 14, false);
        sky.setSingleLine(true);
        sky.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mid.addView(sky, new LinearLayout.LayoutParams(0, -2, 1f));
        mid.addView(dim("Feels " + deg(f.dAppMax[i]) + " / " + deg(f.dAppMin[i]), 13));
        r.addView(mid);

        // line 3: three small figures in even columns
        String rain = (Double.isNaN(f.dProb[i]) ? "–" : f0(f.dProb[i]) + "%")
                + (!Double.isNaN(f.dSum[i]) && f.dSum[i] > 0 ? "  " + String.format(Locale.ROOT, imp ? "%.2f" : "%.1f", f.dSum[i]) + (imp ? " in" : " mm") : "");
        String wind = f0(f.dWind[i]) + " " + compass(f.dDir[i]) + (Double.isNaN(f.dGust[i]) ? "" : " (" + f0(f.dGust[i]) + ")");
        double[] aq = aqUs() ? f.dAqiUs : f.dAqiEu;
        String last = !Double.isNaN(f.dUv[i]) ? "UV " + f0(f.dUv[i]) : "";
        if (i < aq.length && !Double.isNaN(aq[i])) last += (last.isEmpty() ? "" : "  ") + "AQI " + f0(aq[i]);
        LinearLayout facts = new LinearLayout(this);
        facts.setPadding(0, Display.dp(this, 3), 0, 0);
        String[] cells = {"Rain " + rain, "Wind " + wind, last};
        for (String c : cells) {
            TextView t = dim(c, 12);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            facts.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        r.addView(facts);

        r.setClickable(true);
        r.setOnClickListener(v -> startActivity(new android.content.Intent(this, DayActivity.class).putExtra("day", i)));
        return r;
    }

    // ---- warnings: plain text, boxed ----

    private View alertRow(final Forecast.Alert a) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Display.dp(this, 10);
        box.setPadding(p, p - 2, p, p - 2);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        boolean eink = Display.isEink(this), dark = Display.isDark(this);
        g.setCornerRadius(Display.dp(this, eink ? 2 : 8));
        if (eink) { g.setColor(Display.bg(this)); g.setStroke(Display.dp(this, 3), Display.fg(this)); }
        else g.setColor(dark ? 0xFF5C2420 : 0xFFFFDAD6);
        box.setBackground(g);
        int ink = eink ? Display.fg(this) : dark ? 0xFFFFDAD6 : 0xFF410002;
        TextView t1 = text("WARNING  " + a.event, 15, true);
        t1.setTextColor(ink);
        box.addView(t1);
        if (a.onset > 0 || a.ends > 0) {
            TextView t2 = text(alertTimes(a), 13, false);
            t2.setTextColor(ink);
            box.addView(t2);
        }
        box.setClickable(true);
        box.setOnClickListener(v -> {
            StringBuilder m = new StringBuilder();
            if (!a.headline.isEmpty()) m.append(a.headline).append("\n\n");
            if (!a.description.isEmpty()) m.append(a.description.replace("\n\n", "\u0000").replace("\n", " ").replace("\u0000", "\n\n")).append("\n\n");
            if (!a.instruction.isEmpty()) m.append(a.instruction.replace("\n", " ")).append("\n\n");
            if (!a.sender.isEmpty()) m.append(a.sender);
            Ui.dialog(this).setTitle(a.event).setMessage(m.toString().trim()).setPositiveButton("Close", null).show();
        });
        LinearLayout wrap = new LinearLayout(this);
        pad(wrap, 4, 4);
        wrap.addView(box, new LinearLayout.LayoutParams(-1, -2));
        return wrap;
    }

    private String alertTimes(Forecast.Alert a) {
        boolean h24 = DateFormat.is24HourFormat(this);
        String time = h24 ? "HH:mm" : "h:mm a";
        SimpleDateFormat full = new SimpleDateFormat("MMM d, " + time, Locale.getDefault()), only = new SimpleDateFormat(time, Locale.getDefault());
        if (a.onset > 0 && a.ends > 0)
            return full.format(new Date(a.onset)) + " — " + (sameDay(a.onset, a.ends) ? only : full).format(new Date(a.ends));
        return a.ends > 0 ? "Until " + full.format(new Date(a.ends)) : "From " + full.format(new Date(a.onset));
    }

    private static boolean sameDay(long a, long b) {
        java.util.Calendar x = java.util.Calendar.getInstance(), y = java.util.Calendar.getInstance();
        x.setTimeInMillis(a);
        y.setTimeInMillis(b);
        return x.get(java.util.Calendar.DAY_OF_YEAR) == y.get(java.util.Calendar.DAY_OF_YEAR) && x.get(java.util.Calendar.YEAR) == y.get(java.util.Calendar.YEAR);
    }

    private boolean aqUs() { return imperial(); }

    private String clock(String iso) {
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.ROOT).parse(iso);
            return new SimpleDateFormat(DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm a", Locale.getDefault()).format(d);
        } catch (ParseException e) {
            return "–";
        }
    }

    static String compass(double deg) {
        if (Double.isNaN(deg)) return "";
        String[] n = {"N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW"};
        return n[(int) Math.round(((deg % 360) + 360) % 360 / 22.5) % 16];
    }

    static String aqName(double v, boolean us) {
        if (us) return v <= 50 ? "Good" : v <= 100 ? "Moderate" : v <= 150 ? "Unhealthy for some" : v <= 200 ? "Unhealthy" : v <= 300 ? "Very unhealthy" : "Hazardous";
        return v <= 20 ? "Good" : v <= 40 ? "Fair" : v <= 60 ? "Moderate" : v <= 80 ? "Poor" : v <= 100 ? "Very poor" : "Extremely poor";
    }

    /** Rough bands for grains per cubic metre. */
    static String pollenLevel(double v) { return v < 20 ? "Low" : v < 50 ? "Moderate" : v < 200 ? "High" : "Very high"; }

    static String uvLevel(double v) { return v < 3 ? "Low" : v < 6 ? "Moderate" : v < 8 ? "High" : v < 11 ? "Very high" : "Extreme"; }

    /** Swipe left for the next place, right for the one before. "My location" comes before the saved cities. */
    @Override protected boolean onSwipe(int dir) {
        int first = here != null && Locator.granted(this) ? HERE : 0;
        int to = idx + dir;
        if (to < first || to >= places.size()) return false;
        if (to == HERE) useLocation(); else select(to);
        return true;
    }

    @Override protected boolean asksScreenType() { return true; }
}
