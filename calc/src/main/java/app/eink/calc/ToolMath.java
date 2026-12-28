package app.eink.calc;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;

/** The sums behind the loan, discount and date tools. No Android classes, so they can be tested on a plain JVM. */
final class ToolMath {
    private ToolMath() {}

    /** The monthly payment on a loan repaid in equal instalments, or NaN if the figures make no sense. */
    static double monthlyPayment(double amount, double yearlyPercent, int months) {
        if (!(amount > 0) || !(yearlyPercent >= 0) || months <= 0) return Double.NaN;
        double r = yearlyPercent / 100 / 12;
        if (r == 0) return amount / months;
        return amount * r / (1 - Math.pow(1 + r, -months));
    }

    /** The price after a discount, a second discount taken from what is left, then tax. */
    static double discounted(double price, double off, double extraOff, double tax) {
        return price * (1 - off / 100) * (1 - extraOff / 100) * (1 + tax / 100);
    }

    static long days(LocalDate from, LocalDate to) { return ChronoUnit.DAYS.between(from, to); }

    /** "1 year, 2 months, 3 days", whichever way round the two dates are. */
    static String span(LocalDate a, LocalDate b) {
        Period p = a.isAfter(b) ? Period.between(b, a) : Period.between(a, b);
        StringBuilder s = new StringBuilder();
        add(s, p.getYears(), "year");
        add(s, p.getMonths(), "month");
        add(s, p.getDays(), "day");
        return s.length() == 0 ? "The same day" : s.toString();
    }

    private static void add(StringBuilder s, int n, String unit) {
        if (n != 0) s.append(s.length() > 0 ? ", " : "").append(n).append(' ').append(unit).append(n == 1 ? "" : "s");
    }

    /** Monday to Friday, counting from the first date up to but not including the second. */
    static long weekdays(LocalDate a, LocalDate b) {
        if (a.isAfter(b)) { LocalDate t = a; a = b; b = t; }
        long total = days(a, b), n = total / 7 * 5;
        for (LocalDate d = a.plusDays(total / 7 * 7); d.isBefore(b); d = d.plusDays(1)) {
            if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY) n++;
        }
        return n;
    }
}
