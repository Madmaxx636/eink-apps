package app.eink.clock;

import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import app.eink.core.Display;
import app.eink.core.PagedScroll;
import app.eink.core.Ui;

/** Countdowns that ring through the same alarm service, so they work with the screen off and the app closed. */
final class TimerTab extends Tab {
    private PagedScroll list;
    private final List<Timers.Countdown> timers = new ArrayList<>();
    private final List<TextView> times = new ArrayList<>(), ends = new ArrayList<>();
    private int drawn;

    TimerTab(ClockActivity a) { super(a); }

    @Override View build() {
        list = new PagedScroll(a);
        draw();
        return list;
    }

    @Override void onShow() { draw(); }

    @Override boolean onPage(int dir) { return list != null && list.turn(dir); }

    private static String fmt(long ms) {
        long s = (ms + 999) / 1000, h = s / 3600, m = s / 60 % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s % 60) : String.format(Locale.ROOT, "%02d:%02d", m, s % 60);
    }

    private void draw() {
        timers.clear();
        timers.addAll(Timers.all(a));
        drawn = timers.size();
        times.clear();
        ends.clear();
        List<View> rows = new ArrayList<>();
        int p = Display.dp(a, 12);

        for (final Timers.Countdown t : timers) {
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(p, Display.dp(a, 6), p, Display.dp(a, 8));
            if (!t.name.isEmpty()) {
                TextView n = Ui.text(a, t.name, 16, true);
                n.setGravity(Gravity.CENTER);
                card.addView(n, new LinearLayout.LayoutParams(-1, -2));
            }
            TextView big = Ui.text(a, "", timers.size() > 1 ? 40 : 60, true);
            big.setGravity(Gravity.CENTER);
            big.setSingleLine(true);
            card.addView(big, new LinearLayout.LayoutParams(-1, -2));
            TextView when = Ui.dimText(a, "", 14);
            when.setGravity(Gravity.CENTER);
            card.addView(when, new LinearLayout.LayoutParams(-1, -2));
            if (!a.live()) big.setOnClickListener(v -> tick());
            times.add(big);
            ends.add(when);
            LinearLayout btns = new LinearLayout(a);
            btns.setPadding(0, Display.dp(a, 6), 0, 0);
            btns.addView(Ui.button(a, t.running() ? "Pause" : "Resume", () -> {
                if (t.running()) Timers.pause(a, t.id); else Timers.resume(a, t.id);
                changed();
            }), w());
            btns.addView(Ui.button(a, "+1 min", () -> { Timers.add(a, t.id, 60000); changed(); }), w());
            btns.addView(Ui.button(a, "Cancel", () -> { Timers.remove(a, t.id); changed(); }), w());
            card.addView(btns, new LinearLayout.LayoutParams(-1, -2));
            rows.add(card);
            rows.add(Ui.divider(a));
        }

        TextView head = Ui.text(a, timers.isEmpty() ? "Start a timer" : "Start another", 18, true);
        head.setGravity(Gravity.CENTER);
        head.setPadding(0, p, 0, Display.dp(a, 6));
        head.setTag(PagedScroll.KEEP_WITH_NEXT);
        rows.add(head);

        for (final Timers.Preset preset : Timers.presets(a)) {
            TextView b = Ui.button(a, preset.name + "  ·  " + fmt(preset.ms), () -> start(preset.name, preset.ms));
            b.setMinHeight(Display.dp(a, 48));
            b.setOnLongClickListener(v -> {
                Ui.confirm(a, "Delete preset?", preset.name, "Delete", () -> { Timers.preset(a, preset.name, 0); draw(); });
                return true;
            });
            rows.add(inset(b));
        }
        int[] mins = {1, 3, 5, 10, 15, 30};
        LinearLayout row = null;
        for (int i = 0; i < mins.length; i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(a);
                row.setPadding(p, 0, p, Display.dp(a, 6));
                rows.add(row);
            }
            final int m = mins[i];
            TextView b = Ui.button(a, m + " min", () -> start("", m * 60000L));
            b.setMinHeight(Display.dp(a, 52));
            LinearLayout.LayoutParams lp = w();
            lp.rightMargin = Display.dp(a, 4);
            row.addView(b, lp);
        }
        TextView custom = Ui.button(a, "Set your own time", this::custom);
        custom.setMinHeight(Display.dp(a, 52));
        Ui.style(custom, true);
        rows.add(inset(custom));
        list.setRows(rows);
        tick();
    }

    private View inset(View v) {
        LinearLayout l = new LinearLayout(a);
        int p = Display.dp(a, 12);
        l.setPadding(p, 0, p, Display.dp(a, 6));
        l.addView(v, new LinearLayout.LayoutParams(-1, -2));
        return l;
    }

    private LinearLayout.LayoutParams w() { return new LinearLayout.LayoutParams(0, -2, 1f); }

    private void changed() {
        draw();
        a.rescheduleTicks();
    }

    private void custom() {
        LinearLayout box = new LinearLayout(a);
        box.setGravity(Gravity.CENTER);
        final NumberPicker h = picker(0, 23, 0), m = picker(0, 59, 5), s = picker(0, 59, 0);
        for (NumberPicker np : new NumberPicker[]{h, m, s}) box.addView(np, new LinearLayout.LayoutParams(Display.dp(a, 72), -2));
        TextView l = Ui.dimText(a, "hours       minutes      seconds", 12);
        final EditText name = new EditText(a);
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.setHint("Name (needed to save it)");
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(a, 15));
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = Display.dp(a, 16);
        wrap.setPadding(p, 0, p, 0);
        wrap.addView(box);
        wrap.addView(l);
        wrap.addView(name, new LinearLayout.LayoutParams(-1, -2));
        Ui.dialog(a).setTitle("Timer length").setView(wrap).setPositiveButton("Start", (d, w) -> {
            long ms = ((h.getValue() * 60L + m.getValue()) * 60 + s.getValue()) * 1000;
            if (ms > 0) start(name.getText().toString().trim(), ms);
        }).setNeutralButton("Save preset", (d, w) -> {
            long ms = ((h.getValue() * 60L + m.getValue()) * 60 + s.getValue()) * 1000;
            String n = name.getText().toString().trim();
            if (ms > 0) Timers.preset(a, n.isEmpty() ? fmt(ms) : n, ms);
            draw();
        }).setNegativeButton("Cancel", null).show();
    }

    private NumberPicker picker(int min, int max, int val) {
        NumberPicker np = new NumberPicker(a);
        np.setMinValue(min);
        np.setMaxValue(max);
        np.setValue(val);
        np.setFormatter(v -> String.format(Locale.ROOT, "%02d", v));
        return np;
    }

    private void start(String name, long ms) {
        Timers.start(a, name, ms);
        a.askNotifications();
        list.setPage(0);
        changed();
    }

    @Override void tick() {
        if (list == null) return;
        if (Timers.all(a).size() != drawn) { draw(); return; }   // one finished while this screen was open
        long now = System.currentTimeMillis();
        SimpleDateFormat at = new SimpleDateFormat(a.is24() ? "HH:mm" : "h:mm a", Locale.getDefault());
        for (int i = 0; i < timers.size() && i < times.size(); i++) {
            Timers.Countdown t = timers.get(i);
            times.get(i).setText(fmt(t.remaining(now)));
            ends.get(i).setText(!t.running() ? "Paused" : "Rings at " + at.format(new Date(t.end)) + (a.live() ? "" : ". Tap the time to update it"));
        }
    }

    /** With live time on it counts every second. Off, it refreshes each minute, or when you tap. */
    @Override long nextTick() {
        long now = System.currentTimeMillis(), step = a.live() ? 1000 : 60000, soonest = -1;
        for (Timers.Countdown t : Timers.all(a)) {
            if (!t.running()) continue;
            long until = Math.max(50, t.end - now + 100);          // always wake right as one ends
            soonest = soonest < 0 ? until : Math.min(soonest, until);
        }
        return soonest < 0 ? -1 : Math.min(soonest, step - now % step + 5);
    }
}
