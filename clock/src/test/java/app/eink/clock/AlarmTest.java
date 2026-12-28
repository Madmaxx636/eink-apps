package app.eink.clock;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Calendar;
import java.util.TimeZone;

public class AlarmTest {
    private static long at(int month, int day, int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(2027, month - 1, day, hour, minute);
        return c.getTimeInMillis();
    }

    @Test public void nextRingAcrossDaysAndDaylightSaving() {
        TimeZone before = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
        try {
            Alarm a = new Alarm();
            a.hour = 7;
            a.minute = 30;
            assertEquals(at(3, 4, 7, 30), a.nextTrigger(at(3, 4, 6, 0)));
            assertEquals(at(3, 5, 7, 30), a.nextTrigger(at(3, 4, 7, 30)));
            a.days = Alarm.WEEKDAYS;                                        // 5 March 2027 is a Friday
            assertEquals(at(3, 8, 7, 30), a.nextTrigger(at(3, 5, 20, 0)));
            a.days = 0;                                                     // clocks go forward on 14 March
            assertEquals(at(3, 14, 7, 30), a.nextTrigger(at(3, 13, 8, 0)));
        } finally {
            TimeZone.setDefault(before);
        }
    }
}
