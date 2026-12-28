package app.eink.weather;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Where the forecast's numbers come from. The Open-Meteo forecast is always fetched, because it has everything the
 * screens show (sunrise, UV, the week ahead). Choosing another source lays that service's hours on top of it.
 */
final class Sources {
    static final String BEST = "best";
    static final String[] IDS = {BEST, "met", "nws", "ecmwf_ifs025", "gfs_seamless", "icon_seamless", "gem_seamless"};
    static final String[] NAMES = {"Open-Meteo best match", "MET Norway", "US National Weather Service",
            "ECMWF", "GFS", "ICON", "GEM"};
    static final String[] ABOUT = {
            "Picks the best weather model for the place",
            "The Norwegian weather service, worldwide. Hour by hour for about 2½ days",
            "Official forecast, United States only. About 6 days",
            "European Centre model, through Open-Meteo",
            "US global model, through Open-Meteo",
            "German weather service model, through Open-Meteo",
            "Canadian model, through Open-Meteo"};

    /** One hour from a source, in metric units. A number it does not give is NaN, and a sky it does not give is -1. */
    static final class Hour {
        long at;                       // the start of the hour, in seconds since 1970
        double temp = Double.NaN, humidity = Double.NaN, dew = Double.NaN, wind = Double.NaN, gust = Double.NaN,
                dir = Double.NaN, pressure = Double.NaN, cloud = Double.NaN, precip = Double.NaN, prob = Double.NaN, uv = Double.NaN;
        int code = -1;
    }

    private Sources() {}

    static int index(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i;
        return 0;
    }

    static String name(String id) { return NAMES[index(id)]; }

    static List<Hour> fetch(String id, Api.Place p) throws IOException, JSONException {
        String at = String.format(Locale.ROOT, "%.4f,%.4f", p.lat, p.lon);
        if (id.equals("met"))
            return met(Api.get("https://api.met.no/weatherapi/locationforecast/2.0/complete?lat="
                    + at.substring(0, at.indexOf(',')) + "&lon=" + at.substring(at.indexOf(',') + 1)));
        if (id.equals("nws")) {
            if (!p.isUs()) throw new IOException("only covers the United States");
            String url = new JSONObject(Api.get("https://api.weather.gov/points/" + at)).getJSONObject("properties").getString("forecastHourly");
            return nws(Api.get(url + "?units=si"));
        }
        return model(Api.get("https://api.open-meteo.com/v1/forecast?latitude=" + p.lat + "&longitude=" + p.lon + "&models=" + id
                + "&timeformat=unixtime&forecast_days=8&hourly=temperature_2m,relative_humidity_2m,dew_point_2m,wind_speed_10m,"
                + "wind_gusts_10m,wind_direction_10m,pressure_msl,cloud_cover,precipitation,precipitation_probability,uv_index,weather_code"));
    }

    // ---- reading each service ----

    static List<Hour> model(String json) throws JSONException {
        JSONObject h = new JSONObject(json).getJSONObject("hourly");
        JSONArray t = h.getJSONArray("time");
        List<Hour> out = new ArrayList<>();
        for (int i = 0; i < t.length(); i++) {
            Hour x = new Hour();
            x.at = t.getLong(i);
            x.temp = item(h, "temperature_2m", i);
            x.humidity = item(h, "relative_humidity_2m", i);
            x.dew = item(h, "dew_point_2m", i);
            x.wind = item(h, "wind_speed_10m", i);
            x.gust = item(h, "wind_gusts_10m", i);
            x.dir = item(h, "wind_direction_10m", i);
            x.pressure = item(h, "pressure_msl", i);
            x.cloud = item(h, "cloud_cover", i);
            x.precip = item(h, "precipitation", i);
            x.prob = item(h, "precipitation_probability", i);
            x.uv = item(h, "uv_index", i);
            double code = item(h, "weather_code", i);
            if (!Double.isNaN(code)) x.code = (int) code;
            if (!Double.isNaN(x.temp)) out.add(x);
        }
        return out;
    }

    static List<Hour> met(String json) throws JSONException {
        JSONArray series = new JSONObject(json).getJSONObject("properties").getJSONArray("timeseries");
        List<Hour> out = new ArrayList<>();
        for (int i = 0; i < series.length(); i++) {
            JSONObject step = series.getJSONObject(i), data = step.getJSONObject("data");
            JSONObject hour = data.optJSONObject("next_1_hours");
            if (hour == null) continue;           // later in the forecast it only says something every six hours
            JSONObject now = data.getJSONObject("instant").getJSONObject("details"), rain = hour.optJSONObject("details");
            Hour x = new Hour();
            x.at = seconds(step.getString("time").replace("Z", "+00:00"));
            x.temp = now.optDouble("air_temperature");
            x.humidity = now.optDouble("relative_humidity");
            x.dew = now.optDouble("dew_point_temperature");
            x.wind = now.optDouble("wind_speed") * 3.6;               // it gives metres per second
            x.gust = now.optDouble("wind_speed_of_gust") * 3.6;
            x.dir = now.optDouble("wind_from_direction");
            x.pressure = now.optDouble("air_pressure_at_sea_level");
            x.cloud = now.optDouble("cloud_area_fraction");
            if (rain != null) {
                x.precip = rain.optDouble("precipitation_amount");
                x.prob = rain.optDouble("probability_of_precipitation");
            }
            JSONObject sum = hour.optJSONObject("summary");
            if (sum != null) x.code = symbol(sum.optString("symbol_code"));
            out.add(x);
        }
        return out;
    }

    static List<Hour> nws(String json) throws JSONException {
        JSONArray periods = new JSONObject(json).getJSONObject("properties").getJSONArray("periods");
        List<Hour> out = new ArrayList<>();
        for (int i = 0; i < periods.length(); i++) {
            JSONObject p = periods.getJSONObject(i);
            Hour x = new Hour();
            x.at = seconds(p.getString("startTime"));
            x.temp = p.optDouble("temperature");
            if ("F".equals(p.optString("temperatureUnit"))) x.temp = (x.temp - 32) * 5 / 9;
            x.humidity = value(p, "relativeHumidity");
            x.dew = value(p, "dewpoint");
            x.prob = value(p, "probabilityOfPrecipitation");
            String wind = p.optString("windSpeed");                  // "48 km/h", or "10 mph"
            String[] words = wind.split(" ");
            try {
                x.wind = Double.parseDouble(words[words.length - 2]) * (wind.endsWith("mph") ? 1.609344 : 1);
            } catch (RuntimeException ignored) {}
            x.dir = compass(p.optString("windDirection"));
            x.code = words(p.optString("shortForecast"));
            out.add(x);
        }
        return out;
    }

    private static double item(JSONObject o, String key, int i) {
        JSONArray a = o.optJSONArray(key);
        return a == null || a.isNull(i) ? Double.NaN : a.optDouble(i, Double.NaN);
    }

    private static double value(JSONObject p, String key) {
        JSONObject o = p.optJSONObject(key);
        return o == null || o.isNull("value") ? Double.NaN : o.optDouble("value", Double.NaN);
    }

    private static long seconds(String iso) throws JSONException {
        try {
            return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ROOT).parse(iso).getTime() / 1000;
        } catch (ParseException e) {
            throw new JSONException("Unreadable time " + iso);
        }
    }

    private static double compass(String d) {
        String[] points = {"N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW"};
        for (int i = 0; i < points.length; i++) if (points[i].equals(d)) return i * 22.5;
        return Double.NaN;
    }

    /** MET Norway's symbol names, as the WMO codes the app speaks. */
    static int symbol(String s) {
        if (s.isEmpty()) return -1;
        boolean light = s.startsWith("light"), heavy = s.startsWith("heavy");
        if (s.contains("thunder")) return 95;
        if (s.contains("sleet")) return 67;
        if (s.contains("snow")) return s.contains("showers") ? 85 : light ? 71 : heavy ? 75 : 73;
        if (s.contains("rain")) return s.contains("showers") ? (light ? 80 : heavy ? 82 : 81) : light ? 61 : heavy ? 65 : 63;
        if (s.startsWith("fog")) return 45;
        if (s.startsWith("partlycloudy")) return 2;
        if (s.startsWith("cloudy")) return 3;
        if (s.startsWith("fair")) return 1;
        return 0;
    }

    /** The National Weather Service describes the sky in words. */
    static int words(String s) {
        s = s.toLowerCase(Locale.ROOT);
        if (s.isEmpty()) return -1;
        if (s.contains("thunder")) return 95;
        if (s.contains("freezing") || s.contains("sleet") || s.contains("rain and snow")) return 66;
        boolean light = s.contains("light"), heavy = s.contains("heavy");
        if (s.contains("snow") || s.contains("flurries")) return s.contains("showers") ? 85 : light ? 71 : heavy ? 75 : 73;
        if (s.contains("drizzle")) return 51;
        if (s.contains("showers")) return light ? 80 : heavy ? 82 : 81;
        if (s.contains("rain")) return light ? 61 : heavy ? 65 : 63;
        if (s.contains("fog")) return 45;
        if (s.contains("partly")) return 2;
        if (s.contains("mostly cloudy") || s.startsWith("cloudy") || s.contains("overcast")) return 3;
        if (s.contains("mostly")) return 1;
        return 0;
    }

    // ---- laying a source over the base forecast ----

    /**
     * Writes the source's hours into the Open-Meteo forecast. Today's and later days are worked out again from the
     * hours only when the source covers all that is left of them; otherwise the base figures for the day stay.
     */
    static String overlay(String baseJson, List<Hour> hours, boolean imperial, long nowSeconds) throws JSONException {
        JSONObject o = new JSONObject(baseJson), h = o.getJSONObject("hourly");
        long offset = o.optLong("utc_offset_seconds");
        SimpleDateFormat utc = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.ROOT);
        utc.setTimeZone(TimeZone.getTimeZone("UTC"));
        Map<Long, Hour> byTime = new HashMap<>();
        for (Hour x : hours) byTime.put(x.at / 3600, x);

        JSONArray times = h.getJSONArray("time");
        long[] at = new long[times.length()];
        boolean[] replaced = new boolean[times.length()];
        for (int i = 0; i < at.length; i++) {
            try {
                at[i] = utc.parse(times.getString(i)).getTime() / 1000 - offset;
            } catch (ParseException e) {
                throw new JSONException("Unreadable time " + times.getString(i));
            }
            Hour x = byTime.get(at[i] / 3600);
            if (x == null) continue;
            replaced[i] = true;
            double old = item(h, "temperature_2m", i), t = temp(x.temp, imperial);
            put(h, "temperature_2m", i, t);
            // Sources give no comparable "feels like", so it moves by as much as the temperature did.
            if (!Double.isNaN(t) && !Double.isNaN(old)) put(h, "apparent_temperature", i, item(h, "apparent_temperature", i) + t - old);
            put(h, "relative_humidity_2m", i, x.humidity);
            put(h, "dew_point_2m", i, temp(x.dew, imperial));
            put(h, "wind_speed_10m", i, speed(x.wind, imperial));
            put(h, "wind_gusts_10m", i, speed(x.gust, imperial));
            put(h, "wind_direction_10m", i, x.dir);
            put(h, "pressure_msl", i, x.pressure);
            put(h, "cloud_cover", i, x.cloud);
            put(h, "precipitation", i, imperial ? x.precip / 25.4 : x.precip);
            put(h, "precipitation_probability", i, x.prob);
            put(h, "uv_index", i, x.uv);
            if (x.code >= 0) h.getJSONArray("weather_code").put(i, x.code);
        }

        // Right now: the source's figures for this hour.
        JSONObject c = o.getJSONObject("current");
        for (int i = 0; i < at.length; i++) {
            if (!replaced[i] || at[i] / 3600 != nowSeconds / 3600) continue;
            for (String k : new String[]{"temperature_2m", "apparent_temperature", "relative_humidity_2m", "dew_point_2m",
                    "wind_speed_10m", "wind_gusts_10m", "wind_direction_10m", "pressure_msl", "cloud_cover", "weather_code"}) {
                double v = item(h, k, i);
                if (!Double.isNaN(v)) c.put(k, v);
            }
        }

        JSONObject d = o.getJSONObject("daily");
        JSONArray days = d.getJSONArray("time");
        for (int day = 0; day < days.length(); day++) {
            String date = days.getString(day);
            List<Integer> all = new ArrayList<>();
            boolean covered = true, any = false;
            for (int i = 0; i < at.length; i++) {
                if (!times.getString(i).startsWith(date)) continue;
                all.add(i);
                if (at[i] + 3600 <= nowSeconds) continue;     // hours gone by need no forecast
                any = true;
                covered &= replaced[i];
            }
            if (!any || !covered) continue;
            put(d, "temperature_2m_max", day, most(h, "temperature_2m", all, 1));
            put(d, "temperature_2m_min", day, most(h, "temperature_2m", all, -1));
            put(d, "apparent_temperature_max", day, most(h, "apparent_temperature", all, 1));
            put(d, "apparent_temperature_min", day, most(h, "apparent_temperature", all, -1));
            put(d, "precipitation_probability_max", day, most(h, "precipitation_probability", all, 1));
            put(d, "wind_speed_10m_max", day, most(h, "wind_speed_10m", all, 1));
            put(d, "wind_gusts_10m_max", day, most(h, "wind_gusts_10m", all, 1));
            double sum = 0, worst = most(h, "weather_code", all, 1);
            for (int i : all) {
                double v = item(h, "precipitation", i);
                if (!Double.isNaN(v)) sum += v;
            }
            put(d, "precipitation_sum", day, sum);
            if (!Double.isNaN(worst)) d.getJSONArray("weather_code").put(day, (int) worst);
        }
        return o.toString();
    }

    private static double most(JSONObject h, String key, List<Integer> at, int sign) {
        double best = Double.NaN;
        for (int i : at) {
            double v = item(h, key, i);
            if (!Double.isNaN(v) && (Double.isNaN(best) || v * sign > best * sign)) best = v;
        }
        return best;
    }

    /** Leaves what was there if the source has nothing to say. */
    private static void put(JSONObject o, String key, int i, double v) throws JSONException {
        JSONArray a = o.optJSONArray(key);
        if (a != null && i < a.length() && !Double.isNaN(v)) a.put(i, Math.round(v * 100) / 100.0);
    }

    private static double temp(double c, boolean imperial) { return imperial ? c * 9 / 5 + 32 : c; }

    private static double speed(double kmh, boolean imperial) { return imperial ? kmh / 1.609344 : kmh; }
}
