package app.eink.weather;

import java.util.ArrayList;
import java.util.List;

/**
 * Picks out rough weather in the next day from the forecast numbers. Used for places the US National Weather Service
 * does not cover, where there is no official warning to pass on.
 */
final class Severe {
    static final class Warning {
        final String key, title;
        final int hour;                  // index into the forecast's hours ahead

        Warning(String key, String title, int hour) { this.key = key; this.title = title; this.hour = hour; }
    }

    private Severe() {}

    static List<Warning> check(Forecast f) {
        double gale = f.windUnit.equals("mph") ? 47 : f.windUnit.equals("m/s") ? 21 : f.windUnit.equals("kn") ? 41 : 75;
        String[] titles = {"Thunderstorms", "Freezing rain", "Heavy snow", "Heavy rain", "Very strong wind"};
        int[] first = {-1, -1, -1, -1, -1};
        for (int i = 0; i < Math.min(f.hn, 24); i++) {
            int c = f.hCode[i];
            boolean[] is = {c >= 95, c == 56 || c == 57 || c == 66 || c == 67, c == 75 || c == 86, c == 65 || c == 82,
                    !Double.isNaN(f.hGust[i]) && f.hGust[i] >= gale};
            for (int k = 0; k < is.length; k++) if (is[k] && first[k] < 0) first[k] = i;
        }
        List<Warning> out = new ArrayList<>();
        for (int k = 0; k < titles.length; k++) {
            if (first[k] >= 0) out.add(new Warning(titles[k] + "|" + f.hTime[first[k]].substring(0, 10), titles[k], first[k]));
        }
        return out;
    }
}
