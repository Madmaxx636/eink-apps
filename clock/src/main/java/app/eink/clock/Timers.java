package app.eink.clock;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import app.eink.core.InkPrefs;

/** The countdown timers, any number at once, and the named lengths saved for reuse. */
final class Timers {
    static final class Countdown {
        int id;
        String name = "";
        long total, end, left;      // end is the wall-clock time it rings; while paused it is 0 and left is what remains

        boolean running() { return end > 0; }

        long remaining(long now) { return running() ? Math.max(0, end - now) : left; }
    }

    static final class Preset {
        final String name;
        final long ms;

        Preset(String name, long ms) { this.name = name; this.ms = ms; }
    }

    private Timers() {}

    static List<Countdown> all(Context c) {
        migrate(c);
        List<Countdown> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(InkPrefs.getStr(c, "timers", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Countdown t = new Countdown();
                t.id = o.getInt("id");
                t.name = o.optString("n");
                t.total = o.optLong("t");
                t.end = o.optLong("e");
                t.left = o.optLong("l");
                out.add(t);
            }
        } catch (JSONException ignored) {}
        return out;
    }

    private static void write(Context c, List<Countdown> list) {
        JSONArray a = new JSONArray();
        try {
            for (Countdown t : list) a.put(new JSONObject().put("id", t.id).put("n", t.name).put("t", t.total).put("e", t.end).put("l", t.left));
        } catch (JSONException ignored) {}
        InkPrefs.put(c, "timers", a.toString());
    }

    /** Version 1.0 kept a single timer in its own settings; carry it over. */
    private static void migrate(Context c) {
        SharedPreferences sp = InkPrefs.sp(c);
        long end = sp.getLong("timerEnd", 0), left = sp.getLong("timerLeft", 0);
        if (end == 0 && left == 0) return;
        sp.edit().remove("timerEnd").remove("timerLeft").apply();
        Scheduler.cancelTimer(c, 0);
        Countdown t = start(c, "", Math.max(1000, end > 0 ? end - System.currentTimeMillis() : left));
        if (end == 0) pause(c, t.id);
    }

    private static Countdown find(List<Countdown> list, int id) {
        for (Countdown t : list) if (t.id == id) return t;
        return null;
    }

    static Countdown start(Context c, String name, long ms) {
        List<Countdown> list = all(c);
        Countdown t = new Countdown();
        t.id = InkPrefs.getInt(c, "timerSeq", 0) % 5000 + 1;
        InkPrefs.put(c, "timerSeq", t.id);
        t.name = name;
        t.total = ms;
        t.end = System.currentTimeMillis() + ms;
        list.add(t);
        write(c, list);
        Scheduler.setTimer(c, t.id, t.end);
        return t;
    }

    static void pause(Context c, int id) {
        List<Countdown> list = all(c);
        Countdown t = find(list, id);
        if (t == null || !t.running()) return;
        t.left = Math.max(1000, t.end - System.currentTimeMillis());
        t.end = 0;
        write(c, list);
        Scheduler.cancelTimer(c, id);
    }

    static void resume(Context c, int id) {
        List<Countdown> list = all(c);
        Countdown t = find(list, id);
        if (t == null || t.running()) return;
        t.end = System.currentTimeMillis() + t.left;
        t.left = 0;
        write(c, list);
        Scheduler.setTimer(c, id, t.end);
    }

    static void add(Context c, int id, long ms) {
        List<Countdown> list = all(c);
        Countdown t = find(list, id);
        if (t == null) return;
        if (t.running()) t.end += ms; else t.left += ms;
        t.total += ms;
        write(c, list);
        if (t.running()) Scheduler.setTimer(c, id, t.end);
    }

    /** Cancelled, or it has rung. */
    static Countdown remove(Context c, int id) {
        List<Countdown> list = all(c);
        Countdown t = find(list, id);
        if (t == null) return null;
        list.remove(t);
        write(c, list);
        Scheduler.cancelTimer(c, id);
        return t;
    }

    static List<Preset> presets(Context c) {
        List<Preset> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(InkPrefs.getStr(c, "presets", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(new Preset(a.getJSONObject(i).getString("n"), a.getJSONObject(i).getLong("ms")));
        } catch (JSONException ignored) {}
        return out;
    }

    /** Saving under a name already used replaces it; ms of 0 deletes it. */
    static void preset(Context c, String name, long ms) {
        List<Preset> list = presets(c);
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).name.equalsIgnoreCase(name)) list.remove(i);
        if (ms > 0) list.add(new Preset(name, ms));
        JSONArray a = new JSONArray();
        try {
            for (Preset p : list) a.put(new JSONObject().put("n", p.name).put("ms", p.ms));
        } catch (JSONException ignored) {}
        InkPrefs.put(c, "presets", a.toString());
    }
}
