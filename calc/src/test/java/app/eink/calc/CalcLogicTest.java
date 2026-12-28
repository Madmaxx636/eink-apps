package app.eink.calc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

public class CalcLogicTest {
    private static String eval(String s) {
        try { return Expr.eval(s, true); } catch (Expr.Error e) { return "error"; }
    }

    @Test public void expressions() {
        String[][] cases = {{"1+2×3", "7"}, {"(1+2)×3", "9"}, {"2(3+4)", "14"}, {"200+10%", "220"}, {"50%", "0.5"}, {"2^3^2", "512"},
                {"sin(30)", "0.5"}, {"sin(180)", "0"}, {"5!", "120"}, {"√(16)", "4"}, {"0.1+0.2", "0.3"}, {"1÷0", "error"},
                {"3×−2", "-6"}, {"log(1000)", "3"}, {"(2+3", "5"}, {"1÷3", "0.333333333333"}};
        for (String[] c : cases) assertEquals(c[0], c[1], eval(c[0]));
    }

    @Test public void signKey() {
        assertEquals("5+(−3)", Edit.negateLast("5+3"));
        assertEquals("5+3", Edit.negateLast("5+(−3)"));
        assertEquals("5+", Edit.negateLast("5+"));
    }

    @Test public void tips() {
        TipMath t = TipMath.compute(86.40, 18, 4, TipMath.ROUND_EACH);
        assertEquals(26, t.perPerson, 1e-9);
        assertEquals(104, t.total, 1e-9);
        assertEquals(120, TipMath.compute(100, 20, 0, TipMath.ROUND_NONE).perPerson, 1e-9);
    }

    @Test public void unitsRoundTrip() {
        for (Units.Kind k : Units.KINDS)
            for (Units.Unit a : k.units)
                for (Units.Unit b : k.units)
                    assertEquals(a.symbol + b.symbol, 12.5, Units.convert(k, b, a, Units.convert(k, a, b, 12.5)), 1e-6);
    }

    @Test public void currencies() {
        Map<String, Double> rates = new HashMap<>();
        rates.put("USD", 1.10);
        rates.put("GBP", 0.85);
        assertEquals(110, RateMath.convert(85, "GBP", "USD", rates), 1e-9);
        assertTrue(Double.isNaN(RateMath.convert(1, "USD", "XXX", rates)));
    }
}
