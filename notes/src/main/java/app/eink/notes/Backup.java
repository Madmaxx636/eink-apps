package app.eink.notes;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import app.eink.core.InkPrefs;

/** Every document, with its folder and pin, in one zip file. Restoring only adds: nothing already here is overwritten. */
final class Backup {
    private static final int MAX = 20 * 1024 * 1024;

    private Backup() {}

    static int write(Context c, OutputStream out) throws IOException {
        if (out == null) throw new IOException("Could not open the file");
        List<NoteStore.Note> notes = NoteStore.all(c, "");
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            for (NoteStore.Note n : notes) put(z, "notes/" + n.id + ".ink", DocJson.write(NoteStore.load(c, n.id)));
            put(z, "folders.json", Folders.data(c).toString());
            put(z, "pins.txt", String.join("\n", InkPrefs.sp(c).getStringSet("pinned", new HashSet<>())));
        }
        return notes.size();
    }

    static int read(Context c, InputStream in) throws IOException {
        if (in == null) throw new IOException("Could not open the file");
        int added = 0, seen = 0;
        JSONObject folders = null;
        Set<String> pins = new HashSet<>(InkPrefs.sp(c).getStringSet("pinned", new HashSet<>()));
        java.util.Map<String, String> renamed = new java.util.HashMap<>();
        try (ZipInputStream z = new ZipInputStream(in)) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                String name = e.getName();
                if (name.startsWith("notes/") && name.endsWith(".ink")) {
                    seen++;
                    String id = name.substring(6, name.length() - 4).replaceAll("[^A-Za-z0-9]", ""), text = text(z);
                    boolean here = NoteStore.exists(c, id);
                    if (here && DocJson.write(NoteStore.load(c, id)).equals(text)) continue;
                    String as = here ? NoteStore.newId() : id;          // changed since the backup: keep both
                    renamed.put(id, as);
                    try {
                        NoteStore.save(c, as, DocJson.read(text));
                        added++;
                    } catch (org.json.JSONException bad) {
                        throw new IOException("A document in the backup is damaged");
                    }
                } else if (name.equals("folders.json")) {
                    try { folders = new JSONObject(text(z)); } catch (org.json.JSONException ignored) {}
                } else if (name.equals("pins.txt")) {
                    for (String id : text(z).split("\n")) if (!id.isEmpty()) pins.add(renamed.containsKey(id) ? renamed.get(id) : id);
                }
            }
        }
        if (seen == 0 && folders == null) throw new IOException("This is not an Ink Pad backup");
        JSONObject filed = folders == null ? null : folders.optJSONObject("in");
        if (filed != null) for (Iterator<String> i = filed.keys(); i.hasNext(); ) {
            String id = i.next(), as = renamed.get(id);
            if (as != null) Folders.set(c, as, filed.optString(id));
        }
        InkPrefs.sp(c).edit().putStringSet("pinned", pins).apply();
        return added;
    }

    private static void put(ZipOutputStream z, String name, String text) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(text.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    private static String text(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) > 0; ) {
            out.write(b, 0, n);
            if (out.size() > MAX) throw new IOException("A file in the backup is too large");
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
