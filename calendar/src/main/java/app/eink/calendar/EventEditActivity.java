package app.eink.calendar;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.ContentUris;
import android.content.Intent;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.text.InputType;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import app.eink.core.Display;
import app.eink.core.IconButton;
import app.eink.core.InkActivity;
import app.eink.core.InkPrefs;
import app.eink.core.Ui;

/** Making and changing one event. */
public class EventEditActivity extends InkActivity {
    private static final String[] RULES = {"", "FREQ=DAILY", "FREQ=WEEKLY", "FREQ=MONTHLY", "FREQ=YEARLY"};
    private static final String[] RULE_NAMES = {"Does not repeat", "Every day", "Every week", "Every month", "Every year"};
    private static final int[] REMIND = {-1, 0, 10, 30, 60, 1440};
    private static final String[] REMIND_NAMES = {"No reminder", "When it starts", "10 minutes before", "30 minutes before", "1 hour before", "1 day before"};

    private EventStore.Details d, old;
    private final List<EventStore.Cal> calendars = new ArrayList<>();
    private EditText title, where, notes;
    private TextView allDayBtn, startDay, startTime, endDay, endTime, repeatBtn, remindBtn, calBtn;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        long id = getIntent().getLongExtra("id", 0);
        long begin = getIntent().getLongExtra("begin", System.currentTimeMillis()), end = getIntent().getLongExtra("end", begin + 3600000L);
        for (EventStore.Cal c : EventStore.calendars(this)) if (c.writable) calendars.add(c);

        if (id > 0) {
            old = EventStore.load(this, id, begin, end);
            if (old == null) { toast("That event is no longer there"); finish(); return; }
            d = EventStore.load(this, id, begin, end);
        } else {
            d = new EventStore.Details();
            d.start = begin;
            d.end = end;
            d.reminder = 10;
            long last = InkPrefs.sp(this).getLong("lastCalendar", -1);
            for (EventStore.Cal c : calendars) if (c.id == last) d.calendar = c.id;
            if (d.calendar == 0 && !calendars.isEmpty()) d.calendar = calendars.get(0).id;
        }

        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int p = Display.dp(this, 12);
        col.setPadding(p, p / 2, p, p);
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        title = field("Title", d.title, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        col.addView(title, new LinearLayout.LayoutParams(-1, -2));
        allDayBtn = button(() -> {
            d.allDay = !d.allDay;
            if (d.allDay) {
                d.start = midnight(d.start);
                d.end = Math.max(d.start, midnight(d.end - 1));
                d.end = plusDays(d.end, 1);
            } else {
                d.start = at(d.start, 9, 0);
                d.end = d.start + 3600000L;
            }
            draw();
        });
        col.addView(allDayBtn, new LinearLayout.LayoutParams(-1, -2));

        col.addView(Ui.dimText(this, "Starts", 13));
        LinearLayout s = new LinearLayout(this);
        startDay = button(() -> pickDay(true));
        startTime = button(() -> pickTime(true));
        s.addView(startDay, new LinearLayout.LayoutParams(0, -2, 2f));
        s.addView(startTime, new LinearLayout.LayoutParams(0, -2, 1f));
        col.addView(s, new LinearLayout.LayoutParams(-1, -2));
        col.addView(Ui.dimText(this, "Ends", 13));
        LinearLayout e = new LinearLayout(this);
        endDay = button(() -> pickDay(false));
        endTime = button(() -> pickTime(false));
        e.addView(endDay, new LinearLayout.LayoutParams(0, -2, 2f));
        e.addView(endTime, new LinearLayout.LayoutParams(0, -2, 1f));
        col.addView(e, new LinearLayout.LayoutParams(-1, -2));

        where = field("Place", d.where, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        col.addView(where, new LinearLayout.LayoutParams(-1, -2));
        notes = field("Notes", d.notes, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        notes.setSingleLine(false);
        col.addView(notes, new LinearLayout.LayoutParams(-1, -2));

        repeatBtn = button(() -> Ui.choose(this, "Repeat", RULE_NAMES, indexOf(RULES, d.rrule), i -> { d.rrule = RULES[i]; draw(); }));
        col.addView(repeatBtn, new LinearLayout.LayoutParams(-1, -2));
        remindBtn = button(() -> {
            int sel = -1;
            for (int i = 0; i < REMIND.length; i++) if (REMIND[i] == d.reminder) sel = i;
            Ui.choose(this, "Reminder", REMIND_NAMES, sel, i -> { d.reminder = REMIND[i]; draw(); });
        });
        col.addView(remindBtn, new LinearLayout.LayoutParams(-1, -2));
        calBtn = button(this::pickCalendar);
        col.addView(calBtn, new LinearLayout.LayoutParams(-1, -2));
        if (old != null && !old.rrule.isEmpty()) {
            TextView note = Ui.dimText(this, "This event repeats. Changing or deleting it affects every time it happens.", 13);
            note.setPadding(0, p / 2, 0, 0);
            col.addView(note);
        }
        if (old != null) {
            col.addView(button("Delete", () -> Ui.confirm(this, "Delete this event?",
                    old.rrule.isEmpty() ? "This cannot be undone." : "Every time it happens will be deleted. This cannot be undone.", "Delete", () -> {
                        if (!EventStore.delete(this, old.id)) toast("Could not delete it");
                        AgendaWidget.update(this);
                        finish();
                    })), new LinearLayout.LayoutParams(-1, -2));
            col.addView(button("Open in calendar app", () -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, old.id))
                            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, old.start).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, old.end));
                    finish();
                } catch (android.content.ActivityNotFoundException x) {
                    toast("No calendar app found");
                }
            }), new LinearLayout.LayoutParams(-1, -2));
        }

        setScreen(old == null ? "New event" : "Edit event", sv);
        addBarButton("Cancel", this::finish);
        addBarButton("Save", this::save);
        draw();
    }

    private EditText field(String hint, String value, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setInputType(type);
        e.setTextColor(Display.fg(this));
        e.setHintTextColor(0xFF777777);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, Display.sp(this, 17));
        return e;
    }

    private TextView button(Runnable r) { return button("", r); }

    private TextView button(String label, Runnable r) {
        TextView t = Ui.button(this, label, r);
        ((IconButton) t).setNoIcon(true);
        return t;
    }

    private static int indexOf(String[] a, String v) {
        for (int i = 0; i < a.length; i++) if (a[i].equals(v)) return i;
        return -1;
    }

    private static long at(long day, int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(day);
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, minute);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private static long midnight(long t) { return at(t, 0, 0); }

    private static long plusDays(long t, int n) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        c.add(Calendar.DAY_OF_MONTH, n);
        return c.getTimeInMillis();
    }

    private void pickDay(final boolean start) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(start ? d.start : d.allDay ? d.end - 1 : d.end);
        new DatePickerDialog(this, android.R.style.Theme_Holo_Light_Dialog, (v, y, m, day) -> {
            Calendar x = Calendar.getInstance();
            x.setTimeInMillis(start ? d.start : d.end);
            x.set(y, m, day);
            long length = d.end - d.start;
            if (start) {
                d.start = x.getTimeInMillis();
                d.end = d.start + length;               // moving the start keeps the length
            } else {
                d.end = d.allDay ? plusDays(midnight(x.getTimeInMillis()), 1) : x.getTimeInMillis();
                if (d.end <= d.start) d.end = d.allDay ? plusDays(d.start, 1) : d.start + 3600000L;
            }
            draw();
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void pickTime(final boolean start) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(start ? d.start : d.end);
        new TimePickerDialog(this, android.R.style.Theme_Holo_Light_Dialog, (v, h, m) -> {
            long length = d.end - d.start;
            if (start) {
                d.start = at(d.start, h, m);
                d.end = d.start + length;
            } else {
                d.end = at(d.end, h, m);
                if (d.end < d.start) d.end = plusDays(d.end, 1);
            }
            draw();
        }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), DateFormat.is24HourFormat(this)).show();
    }

    private void pickCalendar() {
        if (calendars.isEmpty()) { toast("A calendar on this phone will be made when you save"); return; }
        String[] names = new String[calendars.size()];
        int sel = -1;
        for (int i = 0; i < names.length; i++) {
            names[i] = label(calendars.get(i));
            if (calendars.get(i).id == d.calendar) sel = i;
        }
        Ui.choose(this, "Calendar", names, sel, i -> { d.calendar = calendars.get(i).id; draw(); });
    }

    private static String label(EventStore.Cal c) {
        return c.name + (c.account == null || c.account.equals(c.name) || c.account.equals("eink-local") ? "" : " (" + c.account + ")");
    }

    private void draw() {
        allDayBtn.setText("All day: " + (d.allDay ? "Yes" : "No"));
        int day = DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_ALL | DateUtils.FORMAT_SHOW_YEAR;
        startDay.setText(DateUtils.formatDateTime(this, d.start, day));
        endDay.setText(DateUtils.formatDateTime(this, d.allDay ? d.end - 1 : d.end, day));
        startTime.setText(DateFormat.getTimeFormat(this).format(new Date(d.start)));
        endTime.setText(DateFormat.getTimeFormat(this).format(new Date(d.end)));
        startTime.setVisibility(d.allDay ? android.view.View.GONE : android.view.View.VISIBLE);
        endTime.setVisibility(d.allDay ? android.view.View.GONE : android.view.View.VISIBLE);
        int r = indexOf(RULES, d.rrule);
        repeatBtn.setText(r < 0 ? "Repeats on a custom pattern" : RULE_NAMES[r]);
        String remind = d.reminder + " minutes before";
        for (int i = 0; i < REMIND.length; i++) if (REMIND[i] == d.reminder) remind = REMIND_NAMES[i];
        remindBtn.setText(remind);
        String cal = "This phone";
        for (EventStore.Cal c : calendars) if (c.id == d.calendar) cal = label(c);
        calBtn.setText("Calendar: " + cal);
    }

    private void save() {
        d.title = title.getText().toString().trim();
        d.where = where.getText().toString().trim();
        d.notes = notes.getText().toString();
        try {
            if (d.calendar == 0) d.calendar = EventStore.createLocal(this);
            if (d.calendar < 0 || !EventStore.save(this, d, old)) { toast("Could not save the event"); return; }
        } catch (RuntimeException e) {
            toast("Could not save the event: " + e.getMessage());
            return;
        }
        InkPrefs.sp(this).edit().putLong("lastCalendar", d.calendar).apply();
        AgendaWidget.update(this);
        finish();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    @Override protected void onLookChanged() { /* keep what has been typed */ }
}
