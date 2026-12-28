package app.eink.weather;

import static org.junit.Assert.assertEquals;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class SourcesTest {
    private static String base() {
        return "{\"utc_offset_seconds\":3600,\"current\":{\"temperature_2m\":50,\"apparent_temperature\":45},"
                + "\"hourly\":{\"time\":[\"1970-01-02T00:00\",\"1970-01-02T01:00\"],\"temperature_2m\":[50,52],"
                + "\"apparent_temperature\":[45,47],\"precipitation\":[0,0],\"weather_code\":[0,0]},"
                + "\"daily\":{\"time\":[\"1970-01-02\"],\"temperature_2m_max\":[60],\"temperature_2m_min\":[40],"
                + "\"precipitation_sum\":[9],\"weather_code\":[0]}}";
    }

    private static Sources.Hour hour(long at, double temp, double mm) {
        Sources.Hour h = new Sources.Hour();
        h.at = at;
        h.temp = temp;
        h.precip = mm;
        h.code = 61;
        return h;
    }

    private static final long MIDNIGHT = 86400 - 3600;   // 00:00 on 2 January, one hour east of Greenwich

    @Test public void sourceReplacesHoursNowAndTheDay() throws Exception {
        List<Sources.Hour> hours = new ArrayList<>();
        hours.add(hour(MIDNIGHT, 0, 25.4));
        hours.add(hour(MIDNIGHT + 3600, 10, 0));
        JSONObject o = new JSONObject(Sources.overlay(base(), hours, true, MIDNIGHT));
        assertEquals(32, o.getJSONObject("current").getDouble("temperature_2m"), 0.01);
        assertEquals(27, o.getJSONObject("current").getDouble("apparent_temperature"), 0.01);   // moved with the temperature
        assertEquals(50, o.getJSONObject("daily").getJSONArray("temperature_2m_max").getDouble(0), 0.01);
        assertEquals(1, o.getJSONObject("daily").getJSONArray("precipitation_sum").getDouble(0), 0.01);
        assertEquals(61, o.getJSONObject("daily").getJSONArray("weather_code").getInt(0));
    }

    @Test public void halfCoveredDayKeepsItsOwnFigures() throws Exception {
        List<Sources.Hour> hours = new ArrayList<>();
        hours.add(hour(MIDNIGHT, 0, 0));
        JSONObject o = new JSONObject(Sources.overlay(base(), hours, false, MIDNIGHT));
        assertEquals(60, o.getJSONObject("daily").getJSONArray("temperature_2m_max").getDouble(0), 0.01);
        assertEquals(52, o.getJSONObject("hourly").getJSONArray("temperature_2m").getDouble(1), 0.01);
    }

    @Test public void wordsAndSymbolsBecomeCodes() {
        assertEquals(61, Sources.words("Slight Chance Light Rain"));
        assertEquals(3, Sources.words("Mostly Cloudy"));
        assertEquals(1, Sources.words("Mostly Sunny"));
        assertEquals(2, Sources.symbol("partlycloudy_night"));
        assertEquals(95, Sources.symbol("lightrainandthunder"));
    }
}
