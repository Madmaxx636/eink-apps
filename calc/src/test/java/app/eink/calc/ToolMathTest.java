package app.eink.calc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;

public class ToolMathTest {
    @Test public void loans() {
        assertEquals(193.33, ToolMath.monthlyPayment(10000, 6, 60), 0.005);
        assertEquals(100, ToolMath.monthlyPayment(1200, 0, 12), 0.0001);
        assertTrue(Double.isNaN(ToolMath.monthlyPayment(1000, 5, 0)));
    }

    @Test public void discounts() {
        assertEquals(72, ToolMath.discounted(100, 20, 10, 0), 0.0001);
        assertEquals(88, ToolMath.discounted(100, 20, 0, 10), 0.0001);
    }

    @Test public void dates() {
        LocalDate a = LocalDate.of(2026, 1, 31), b = LocalDate.of(2027, 3, 2);
        assertEquals(395, ToolMath.days(a, b));
        assertEquals("1 year, 1 month, 2 days", ToolMath.span(a, b));
        assertEquals(ToolMath.span(a, b), ToolMath.span(b, a));
        // Monday 5 January 2026 to the Monday two weeks later: ten working days
        assertEquals(10, ToolMath.weekdays(LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 19)));
        assertEquals(0, ToolMath.weekdays(LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 12)));
    }
}
