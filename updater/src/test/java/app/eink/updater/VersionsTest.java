package app.eink.updater;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class VersionsTest {
    @Test public void comparesNumbersNotLetters() {
        assertTrue(Versions.newer("1.10", "1.9"));
        assertTrue(Versions.newer("1.1.1", "1.1"));
        assertFalse(Versions.newer("1.1", "1.1"));
        assertFalse(Versions.newer("1.0", "1.1"));
    }

    @Test public void findsTheRightChecksum() {
        String a = "a".repeat(64), b = "b".repeat(64);
        String sums = a + "  Clock-1.2.apk\n" + b + "  Clock-1.2-auto.apk\n";
        assertEquals(b, Versions.sum(sums, "Clock-1.2-auto.apk"));
        assertEquals(a, Versions.sum(sums, "Clock-1.2.apk"));
        assertNull(Versions.sum(sums, "Files-1.2.apk"));
    }
}
