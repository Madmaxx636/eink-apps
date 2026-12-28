package app.eink.calc;

import android.app.DatePickerDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;

import app.eink.core.Display;
import app.eink.core.IconButton;
import app.eink.core.InkPrefs;
import app.eink.core.Ui;

/** The loan, discount and date calculators. */
final class MoreTab extends Tab {
    private static final String[] NAMES = {"Loan", "Discount", "Dates"};

    private final LinearLayout[] results = new LinearLayout[1];
    private EditText[] fields;
    private TextView main, sub;
    private String copy = "";

    MoreTab(CalcActivity a) { super(a); }

    @Override View build() {
        int which = Math.max(0, Math.min(2, InkPrefs.getInt(a, "tool", 0)));
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        int p = Display.dp(a, 12);
        col.setPadding(p, p / 2, p, 0);
        LinearLayout choose = new LinearLayout(a);
        for (int i = 0; i < NAMES.length; i++) {
            final int n = i;
            TextView b = plain(NAMES[i], () -> { InkPrefs.put(a, "tool", n); a.rebuildTab(); });
            Ui.style(b, i == which);
            choose.addView(b, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        col.addView(choose, new LinearLayout.LayoutParams(-1, -2));
        if (which == 2) return dates(col);

        String[] labels = which == 0 ? new String[]{"Amount", "Interest % a year", "Years"}
                : new String[]{"Price", "Discount %", "Then % off", "Tax %"};
        String[] keys = which == 0 ? new String[]{"loanAmount", "loanRate", "loanYears"} : new String[]{"discPrice", "discOff", "discMore", "discTax"};
        String[] starts = which == 0 ? new String[]{"10000", "6", "5"} : new String[]{"100", "20", "0", "0"};
        fields = new EditText[labels.length];
        for (int i = 0; i < labels.length; i++) col.addView(field(labels[i], keys[i], starts[i], i, which), new LinearLayout.LayoutParams(-1, -2));
        int fixed = col.getChildCount();
        results(col);
        compute(which);
        return paged(col, fixed);
    }

    private LinearLayout field(String label, final String key, String start, int i, final int which) {
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(Ui.dimText(a, label, 14), new LinearLayout.LayoutParams(0, -2, 1f));
        EditText e = new EditText(a);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setText(InkPrefs.getStr(a, key, start));
        e.setSelectAllOnFocus(true);
        e.setSingleLine(true);
        e.setGravity(Gravity.END);
        e.setTextColor(Display.fg(a));
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(a, 18));
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) {}
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) {}
            @Override public void afterTextChanged(Editable s) { InkPrefs.put(a, key, s.toString()); compute(which); }
        });
        fields[i] = e;
        r.addView(e, new LinearLayout.LayoutParams(0, -2, 1f));
        return r;
    }

    private void results(LinearLayout col) {
        LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(-1, Display.line(a));
        line.topMargin = Display.dp(a, 8);
        col.addView(Ui.divider(a), line);
        main = Ui.text(a, "", 30, true);
        main.setGravity(Gravity.END);
        main.setPadding(0, Display.dp(a, 8), 0, Display.dp(a, 4));
        col.addView(main, new LinearLayout.LayoutParams(-1, -2));
        sub = Ui.dimText(a, "", 14);
        sub.setGravity(Gravity.END);
        col.addView(sub, new LinearLayout.LayoutParams(-1, -2));
        TextView b = plain("Copy result", () -> {
            if (copy.isEmpty()) return;
            ((ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("result", copy));
            Toast.makeText(a, "Copied " + copy, Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Display.dp(a, 8);
        col.addView(b, lp);
    }

    private TextView plain(String label, Runnable r) {
        TextView t = Ui.button(a, label, r);
        ((IconButton) t).setNoIcon(true);
        t.setMinWidth(0);
        return t;
    }

    private double num(int i) {
        String s = fields[i].getText().toString().trim().replace(',', '.');
        if (s.isEmpty()) return 0;
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return Double.NaN; }
    }

    private static String money(double v) { return String.format(Locale.getDefault(), "%,.2f", v); }

    private void compute(int which) {
        if (main == null || fields == null || fields[fields.length - 1] == null) return;
        if (which == 0) {
            int months = (int) Math.round(num(2) * 12);
            double pay = ToolMath.monthlyPayment(num(0), num(1), months);
            if (Double.isNaN(pay)) { main.setText("–"); sub.setText(""); copy = ""; return; }
            copy = String.format(Locale.ROOT, "%.2f", pay);
            main.setText(money(pay) + " a month");
            sub.setText(months + " payments · " + money(pay * months) + " in all · " + money(pay * months - num(0)) + " interest");
        } else {
            double price = num(0), out = ToolMath.discounted(price, num(1), num(2), num(3));
            if (Double.isNaN(out)) { main.setText("–"); sub.setText(""); copy = ""; return; }
            copy = String.format(Locale.ROOT, "%.2f", out);
            main.setText(money(out));
            double before = price * (1 + num(3) / 100);
            sub.setText("You save " + money(before - out) + (num(3) > 0 ? " · " + money(before) + " without the discount" : ""));
        }
    }

    // ---- dates ----

    private LocalDate date(String key, LocalDate fallback) {
        try { return LocalDate.parse(InkPrefs.getStr(a, key, "")); } catch (RuntimeException e) { return fallback; }
    }

    private View dates(LinearLayout col) {
        final LocalDate from = date("dateFrom", LocalDate.now()), to = date("dateTo", LocalDate.now().plusDays(30));
        DateTimeFormatter show = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM);
        col.addView(plain("From  " + from.format(show), () -> pick("dateFrom", from)), new LinearLayout.LayoutParams(-1, -2));
        col.addView(plain("To  " + to.format(show), () -> pick("dateTo", to)), new LinearLayout.LayoutParams(-1, -2));
        col.addView(plain("Set “From” to today", () -> { InkPrefs.put(a, "dateFrom", LocalDate.now().toString()); a.rebuildTab(); }),
                new LinearLayout.LayoutParams(-1, -2));
        int fixed = col.getChildCount();
        results(col);
        long days = ToolMath.days(from, to), abs = Math.abs(days);
        copy = String.valueOf(abs);
        main.setText(abs + (abs == 1 ? " day" : " days"));
        String span = ToolMath.span(from, to);           // under a month it only repeats the big number
        sub.setText((span.contains("month") || span.contains("year") ? span + "\n" : "") + abs / 7 + " weeks and " + abs % 7 + " days · " + ToolMath.weekdays(from, to) + " weekdays"
                + (days < 0 ? "\n“To” is before “From”" : ""));
        return paged(col, fixed);
    }

    private void pick(String key, LocalDate start) {
        new DatePickerDialog(a, android.R.style.Theme_Holo_Light_Dialog, (v, y, m, d) -> {
            InkPrefs.put(a, key, LocalDate.of(y, m + 1, d).toString());
            a.rebuildTab();
        }, start.getYear(), start.getMonthValue() - 1, start.getDayOfMonth()).show();
    }
}
