package app.eink.notes;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import app.eink.core.InkPrefs;

/** Which folder each document is in. A document is in one folder or none. */
final class Folders {
    private Folders() {}

    /** {"names": [...], "in": {"documentId": "folder"}} */
    static JSONObject data(Context c) {
        try {
            return new JSONObject(InkPrefs.getStr(c, "folders", "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    static Map<String, String> map(Context c) {
        Map<String, String> out = new HashMap<>();
        JSONObject in = data(c).optJSONObject("in");
        if (in == null) return out;
        for (Iterator<String> i = in.keys(); i.hasNext(); ) {
            String id = i.next();
            out.put(id, in.optString(id));
        }
        return out;
    }

    static List<String> names(Context c) {
        TreeSet<String> all = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        JSONArray n = data(c).optJSONArray("names");
        for (int i = 0; n != null && i < n.length(); i++) all.add(n.optString(i));
        all.addAll(map(c).values());
        return new ArrayList<>(all);
    }

    static String of(Context c, String id) { return map(c).get(id); }

    static void add(Context c, String name) { save(c, names(c), map(c), name); }

    static void set(Context c, String id, String folder) {
        List<String> names = names(c);
        Map<String, String> in = map(c);
        if (folder == null) in.remove(id);
        else in.put(id, folder);
        save(c, names, in, folder);
    }

    private static void save(Context c, List<String> names, Map<String, String> in, String extra) {
        if (extra != null && !names.contains(extra)) names.add(extra);
        try {
            InkPrefs.put(c, "folders", new JSONObject().put("names", new JSONArray(names)).put("in", new JSONObject(in)).toString());
        } catch (JSONException ignored) {}
    }
}
