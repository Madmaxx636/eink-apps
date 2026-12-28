package app.eink.calendar;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract.Calendars;
import android.provider.CalendarContract.Events;
import android.provider.CalendarContract.Instances;
import android.provider.CalendarContract.Reminders;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

import app.eink.core.CalEvents;

/** Reading and writing single events in the phone's calendar database. */
final class EventStore {
    static final class Cal {
        long id;
        String name, account;
        boolean writable;
    }

    /** One event as the editor sees it. Times are local; an all-day event runs from midnight to the midnight after it. */
    static final class Details {
        long id, calendar, start, end;
        String title = "", where = "", notes = "", rrule = "";
        boolean allDay;
        int reminder = -1;              // minutes before, or -1 for none
    }

    private EventStore() {}

    static List<Cal> calendars(Context c) {
        List<Cal> out = new ArrayList<>();
        String[] cols = {Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.CALENDAR_ACCESS_LEVEL};
        try (Cursor q = c.getContentResolver().query(Calendars.CONTENT_URI, cols, null, null, Calendars.CALENDAR_DISPLAY_NAME)) {
            while (q != null && q.moveToNext()) {
                Cal x = new Cal();
                x.id = q.getLong(0);
                x.name = q.getString(1) == null ? "Calendar" : q.getString(1);
                x.account = q.getString(2);
                x.writable = q.getInt(3) >= Calendars.CAL_ACCESS_CONTRIBUTOR;
                out.add(x);
            }
        }
        return out;
    }

    /** A phone with no accounts has no calendar at all, so make one that stays on the phone. */
    static long createLocal(Context c) {
        String account = "eink-local";
        Uri uri = Calendars.CONTENT_URI.buildUpon().appendQueryParameter(android.provider.CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                .appendQueryParameter(Calendars.ACCOUNT_NAME, account)
                .appendQueryParameter(Calendars.ACCOUNT_TYPE, android.provider.CalendarContract.ACCOUNT_TYPE_LOCAL).build();
        ContentValues v = new ContentValues();
        v.put(Calendars.ACCOUNT_NAME, account);
        v.put(Calendars.ACCOUNT_TYPE, android.provider.CalendarContract.ACCOUNT_TYPE_LOCAL);
        v.put(Calendars.NAME, "This phone");
        v.put(Calendars.CALENDAR_DISPLAY_NAME, "This phone");
        v.put(Calendars.CALENDAR_COLOR, 0xFF555555);
        v.put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER);
        v.put(Calendars.OWNER_ACCOUNT, account);
        v.put(Calendars.VISIBLE, 1);
        v.put(Calendars.SYNC_EVENTS, 1);
        v.put(Calendars.CALENDAR_TIME_ZONE, TimeZone.getDefault().getID());
        Uri made = c.getContentResolver().insert(uri, v);
        return made == null ? -1 : ContentUris.parseId(made);
    }

    /** The event, with its times as they are for the occurrence that was tapped. Null if it has gone. */
    static Details load(Context c, long id, long begin, long end) {
        String[] cols = {Events.CALENDAR_ID, Events.TITLE, Events.EVENT_LOCATION, Events.DESCRIPTION, Events.RRULE, Events.ALL_DAY};
        Details d = new Details();
        try (Cursor q = c.getContentResolver().query(ContentUris.withAppendedId(Events.CONTENT_URI, id), cols, null, null, null)) {
            if (q == null || !q.moveToFirst()) return null;
            d.id = id;
            d.calendar = q.getLong(0);
            d.title = text(q, 1);
            d.where = text(q, 2);
            d.notes = text(q, 3);
            d.rrule = text(q, 4);
            d.allDay = q.getInt(5) != 0;
        }
        d.start = begin;
        d.end = end;
        try (Cursor q = c.getContentResolver().query(Reminders.CONTENT_URI, new String[]{Reminders.MINUTES},
                Reminders.EVENT_ID + "=?", new String[]{String.valueOf(id)}, Reminders.MINUTES)) {
            if (q != null && q.moveToFirst()) d.reminder = Math.max(0, q.getInt(0));
        }
        return d;
    }

    private static String text(Cursor q, int i) { return q.getString(i) == null ? "" : q.getString(i); }

    /**
     * Saves a new event (old == null) or changes one. A repeating event is changed as a whole series: its first
     * occurrence moves by as much as the occurrence being edited did.
     */
    static boolean save(Context c, Details d, Details old) {
        ContentResolver r = c.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(Events.CALENDAR_ID, d.calendar);
        v.put(Events.TITLE, d.title);
        v.put(Events.EVENT_LOCATION, d.where);
        v.put(Events.DESCRIPTION, d.notes);
        v.put(Events.ALL_DAY, d.allDay ? 1 : 0);
        long start = d.allDay ? utcDay(d.start) : d.start, end = d.allDay ? utcDay(d.end) : d.end;
        if (old != null && !old.rrule.isEmpty()) {
            long first = -1;
            try (Cursor q = r.query(ContentUris.withAppendedId(Events.CONTENT_URI, old.id), new String[]{Events.DTSTART}, null, null, null)) {
                if (q != null && q.moveToFirst()) first = q.getLong(0);
            }
            if (first >= 0 && !d.rrule.isEmpty()) {
                long length = end - start;
                start = first + (start - (old.allDay ? utcDay(old.start) : old.start));
                end = start + length;
            }
        }
        v.put(Events.DTSTART, start);
        v.put(Events.EVENT_TIMEZONE, d.allDay ? "UTC" : TimeZone.getDefault().getID());
        if (d.rrule.isEmpty()) {
            v.put(Events.DTEND, end);
            v.putNull(Events.DURATION);
            v.putNull(Events.RRULE);
        } else {
            v.put(Events.RRULE, d.rrule);
            v.put(Events.DURATION, d.allDay ? "P" + Math.max(1, (end - start) / 86400000L) + "D" : "PT" + Math.max(0, (end - start) / 1000) + "S");
            v.putNull(Events.DTEND);
        }
        long id;
        if (old == null) {
            Uri made = r.insert(Events.CONTENT_URI, v);
            if (made == null) return false;
            id = ContentUris.parseId(made);
        } else {
            id = old.id;
            if (old.calendar == d.calendar) v.remove(Events.CALENDAR_ID);
            if (r.update(ContentUris.withAppendedId(Events.CONTENT_URI, id), v, null, null) == 0) return false;
        }
        if (old == null || old.reminder != d.reminder) {
            r.delete(Reminders.CONTENT_URI, Reminders.EVENT_ID + "=?", new String[]{String.valueOf(id)});
            if (d.reminder >= 0) {
                ContentValues m = new ContentValues();
                m.put(Reminders.EVENT_ID, id);
                m.put(Reminders.MINUTES, d.reminder);
                m.put(Reminders.METHOD, Reminders.METHOD_ALERT);
                r.insert(Reminders.CONTENT_URI, m);
            }
        }
        return true;
    }

    static boolean delete(Context c, long id) {
        return c.getContentResolver().delete(ContentUris.withAppendedId(Events.CONTENT_URI, id), null, null) > 0;
    }

    /** Midnight UTC on the same date as this local time, which is how all-day events are stored. */
    private static long utcDay(long local) {
        java.util.Calendar l = java.util.Calendar.getInstance();
        l.setTimeInMillis(local);
        java.util.Calendar u = java.util.Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        u.clear();
        u.set(l.get(java.util.Calendar.YEAR), l.get(java.util.Calendar.MONTH), l.get(java.util.Calendar.DAY_OF_MONTH));
        return u.getTimeInMillis();
    }

    /** Events from a year back to two years ahead whose title, place or notes contain the words; upcoming ones first. */
    static List<CalEvents.Event> search(Context c, String words) {
        long now = System.currentTimeMillis(), day = 86400000L;
        Uri.Builder b = Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(b, now - 365 * day);
        ContentUris.appendId(b, now + 730 * day);
        String like = "%" + words.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        String where = Instances.TITLE + " LIKE ? ESCAPE '\\' OR " + Instances.EVENT_LOCATION + " LIKE ? ESCAPE '\\' OR "
                + Instances.DESCRIPTION + " LIKE ? ESCAPE '\\'";
        String[] cols = {Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.EVENT_LOCATION};
        List<CalEvents.Event> ahead = new ArrayList<>(), behind = new ArrayList<>();
        try (Cursor q = c.getContentResolver().query(b.build(), cols, where, new String[]{like, like, like}, Instances.BEGIN + " ASC")) {
            while (q != null && q.moveToNext() && ahead.size() < 100) {
                CalEvents.Event e = new CalEvents.Event();
                e.id = q.getLong(0);
                e.title = q.getString(1);
                e.begin = q.getLong(2);
                e.end = q.getLong(3);
                e.allDay = q.getInt(4) != 0;
                e.where = q.getString(5);
                if (e.allDay) {
                    e.begin = CalEvents.utcDayToLocal(e.begin);
                    e.end = CalEvents.utcDayToLocal(e.end);
                }
                if (e.end >= now) ahead.add(e);
                else behind.add(0, e);
            }
        }
        ahead.addAll(behind.subList(0, Math.min(50, behind.size())));
        return ahead;
    }
}
