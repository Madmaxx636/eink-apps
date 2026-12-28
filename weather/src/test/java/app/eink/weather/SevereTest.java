package app.eink.weather;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.List;

public class SevereTest {
    private static Forecast day() {
        Forecast f = new Forecast();
        f.hn = 30;
        f.hCode = new int[30];
        f.hGust = new double[30];
        f.hTime = new String[30];
        for (int i = 0; i < 30; i++) f.hTime[i] = String.format("2026-12-28T%02d:00", i % 24);
        f.windUnit = "km/h";
        return f;
    }

    @Test public void warnsOnceForEachKindInTheNextDay() {
        Forecast f = day();
        assertEquals(0, Severe.check(f).size());
        f.hCode[3] = 95;
        f.hCode[4] = 99;
        f.hGust[5] = 80;
        f.hCode[26] = 75;          // tomorrow, past the next 24 hours
        List<Severe.Warning> w = Severe.check(f);
        assertEquals(2, w.size());
        assertEquals("Thunderstorms", w.get(0).title);
        assertEquals(3, w.get(0).hour);
        assertEquals("Very strong wind", w.get(1).title);
    }

    @Test public void windThresholdFollowsTheUnit() {
        Forecast f = day();
        f.hGust[0] = 50;
        assertEquals(0, Severe.check(f).size());
        f.windUnit = "mph";
        assertEquals(1, Severe.check(f).size());
    }
}
