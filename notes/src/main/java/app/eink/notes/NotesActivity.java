package app.eink.notes;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.Toast;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import app.eink.core.InkActivity;
import app.eink.core.PagedScroll;
import app.eink.core.Ui;
import app.eink.notes.format.Doc;

public class NotesActivity extends InkActivity {
    private static final int REQ_IMPORT = 41, REQ_BACKUP = 42, REQ_RESTORE = 43;

    private String folder;                 // the folder being shown; null means every document

    private PagedScroll list;
    private String query = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        list = new PagedScroll(this);
        setScreen("Ink Pad", list);
        addBarButton("New", () -> open(null));
        addBarButton("More", this::more);
        // A document opened from a file manager or another app is imported as a new note.
        Intent in = getIntent();
        if (b == null && Intent.ACTION_VIEW.equals(in.getAction()) && in.getData() != null) importUri(in.getData(), in.getType());
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override protected boolean onPage(int dir) { return list.turn(dir); }

    private void more() {
        final String[] items = {"Search all documents", "Open a document (.docx, .odt, .html, .txt)", "Folders",
                "Back up all documents", "Restore from a backup", "Settings"};
        Ui.choose(this, "Ink Pad", items, -1, i -> {
            if (i == 0) Ui.prompt(this, "Search all documents", query, "Search", q -> { query = q; refresh(); });
            else if (i == 1) {
                Intent c = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                        .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                "application/vnd.oasis.opendocument.text", "text/plain", "text/html", "text/markdown"});
                startActivityForResult(c, REQ_IMPORT);
            } else if (i == 2) chooseFolder();
            else if (i == 3) {
                String day = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(new java.util.Date());
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/zip").putExtra(Intent.EXTRA_TITLE, "inkpad-backup-" + day + ".zip"), REQ_BACKUP);
            } else if (i == 4) startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/zip"), REQ_RESTORE);
            else startActivity(new Intent(this, NotesSettings.class));
        });
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != Activity.RESULT_OK || data == null || data.getData() == null) return;
        if (req == REQ_IMPORT) importUri(data.getData(), data.getType());
        else if (req == REQ_BACKUP || req == REQ_RESTORE) backup(data.getData(), req == REQ_BACKUP);
    }

    private void importUri(final Uri uri, final String mime) {
        Toast.makeText(this, "Opening…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String err = null, newId = null;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new java.io.IOException("Could not open the file");
                Doc d = Importer.read(displayName(uri), mime != null ? mime : getContentResolver().getType(uri), in);
                newId = NoteStore.newId();
                NoteStore.save(this, newId, d);
            } catch (Exception e) {
                err = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            final String er = err, id = newId;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (er != null) Toast.makeText(this, "Could not open it: " + er, Toast.LENGTH_LONG).show();
                else { refresh(); open(id); }
            });
        }).start();
    }

    private void backup(final Uri uri, final boolean out) {
        Toast.makeText(this, out ? "Backing up…" : "Restoring…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String message;
            try {
                if (out) {
                    try (java.io.OutputStream o = getContentResolver().openOutputStream(uri, "wt")) {
                        message = "Backed up " + Backup.write(this, o) + " documents. The file is not encrypted.";
                    }
                } else try (InputStream in = getContentResolver().openInputStream(uri)) {
                    int n = Backup.read(this, in);
                    message = n == 0 ? "Nothing new in that backup" : "Restored " + n + (n == 1 ? " document" : " documents");
                }
            } catch (Exception e) {
                message = (out ? "Could not back up: " : "Could not restore: ") + e.getMessage();
            }
            final String m = message;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                Toast.makeText(this, m, Toast.LENGTH_LONG).show();
                refresh();
            });
        }).start();
    }

    private void chooseFolder() {
        final List<String> names = Folders.names(this);
        final List<String> items = new ArrayList<>();
        items.add("All documents");
        items.addAll(names);
        items.add("+ New folder");
        Ui.choose(this, "Folders", items.toArray(new String[0]), folder == null ? 0 : names.indexOf(folder) + 1, i -> {
            if (i == items.size() - 1) Ui.prompt(this, "New folder", "", "Create", name -> {
                if (name.isEmpty()) return;
                Folders.add(this, name);
                folder = name;
                refresh();
            });
            else {
                folder = i == 0 ? null : names.get(i - 1);
                refresh();
            }
        });
    }

    /** Puts one document in a folder, a new one, or none. */
    private void move(final NoteStore.Note n) {
        final List<String> items = new ArrayList<>(Folders.names(this));
        items.add(0, "No folder");
        items.add("+ New folder");
        String in = Folders.of(this, n.id);
        Ui.choose(this, "Move to", items.toArray(new String[0]), in == null ? 0 : items.indexOf(in), i -> {
            if (i == items.size() - 1) Ui.prompt(this, "New folder", "", "Move", name -> {
                if (!name.isEmpty()) Folders.set(this, n.id, name);
                refresh();
            });
            else {
                Folders.set(this, n.id, i == 0 ? null : items.get(i));
                refresh();
            }
        });
    }

    private String displayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (RuntimeException ignored) {}
        return uri.getLastPathSegment();
    }

    private void open(String id) {
        Intent i = new Intent(this, EditorActivity.class);
        if (id != null) i.putExtra("id", id);
        else if (folder != null) i.putExtra("folder", folder);
        if (id != null && !query.isEmpty()) i.putExtra("find", query);
        startActivity(i);
    }

    private java.util.Set<String> pinned() {
        return new java.util.HashSet<>(app.eink.core.InkPrefs.sp(this).getStringSet("pinned", new java.util.HashSet<>()));
    }

    /** Hold a document for these. */
    private void noteMenu(final NoteStore.Note n) {
        final java.util.Set<String> pins = pinned();
        final boolean on = pins.contains(n.id);
        Ui.choose(this, n.title(), new String[]{on ? "Unpin" : "Pin to the top", "Make a copy", "Share text", "Delete", "Move to folder"}, -1, i -> {
            if (i == 4) { move(n); return; }
            if (i == 0) {
                if (on) pins.remove(n.id); else pins.add(n.id);
                app.eink.core.InkPrefs.sp(this).edit().putStringSet("pinned", pins).apply();
                refresh();
            } else if (i == 1) {
                NoteStore.save(this, NoteStore.newId(), NoteStore.load(this, n.id));
                refresh();
            } else if (i == 2) {
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, n.text), "Share text"));
            } else Ui.confirm(this, "Delete document?", "\"" + n.title() + "\" will be deleted. This cannot be undone.", "Delete", () -> {
                NoteStore.delete(this, n.id);
                Folders.set(this, n.id, null);
                refresh();
            });
        });
    }

    private void refresh() {
        List<View> rows = new ArrayList<>();
        if (!query.isEmpty()) {
            rows.add(Ui.row(this, "Showing notes with \"" + query + "\"", "Tap to clear", () -> { query = ""; refresh(); }));
            rows.add(Ui.divider(this));
        }
        List<NoteStore.Note> notes = NoteStore.all(this, query);
        // A search looks everywhere; otherwise only the chosen folder is shown.
        final java.util.Map<String, String> filed = Folders.map(this);
        if (folder != null && !Folders.names(this).contains(folder)) folder = null;
        if (query.isEmpty() && (folder != null || !Folders.names(this).isEmpty())) {
            rows.add(Ui.row(this, (folder == null ? "All documents" : "📁 " + folder) + "  ▾", null, this::chooseFolder));
            rows.add(Ui.divider(this));
        }
        if (query.isEmpty() && folder != null) notes.removeIf(n -> !folder.equals(filed.get(n.id)));
        if (notes.isEmpty()) {
            rows.add(Ui.row(this, query.isEmpty() ? "No documents yet" : "Nothing found",
                    query.isEmpty() ? "Tap New to write one, or More to open a Word or OpenDocument file" : null, null));
        }
        // Pinned documents stay at the top, each group newest first.
        final java.util.Set<String> pinned = pinned();
        java.util.Collections.sort(notes, (x, y) -> Boolean.compare(pinned.contains(y.id), pinned.contains(x.id)));
        for (final NoteStore.Note n : notes) {
            String when = DateUtils.formatDateTime(this, n.modified,
                    DateUtils.isToday(n.modified) ? DateUtils.FORMAT_SHOW_TIME : DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH);
            String prev = n.preview();
            if (!query.isEmpty()) {          // show the words around what was found
                String flat = n.text.replaceAll("\\s+", " ");
                int hit = flat.toLowerCase(java.util.Locale.ROOT).indexOf(query.toLowerCase(java.util.Locale.ROOT));
                if (hit >= 0) prev = (hit > 30 ? "…" : "") + flat.substring(Math.max(0, hit - 30));
            }
            if (prev.length() > 80) prev = prev.substring(0, 80) + "…";
            if (folder == null && filed.containsKey(n.id)) prev = filed.get(n.id) + "  ·  " + prev;
            View r = Ui.row(this, (pinned.contains(n.id) ? "★ " : "") + n.title(), when + (prev.isEmpty() ? "" : "  ·  " + prev), () -> open(n.id));
            r.setOnLongClickListener(v -> {
                noteMenu(n);
                return true;
            });
            rows.add(r);
            rows.add(Ui.divider(this));
        }
        list.setRows(rows);
    }

    @Override protected boolean asksScreenType() { return true; }

    /** Notes stay behind the app lock when one is set in Settings. */
    @Override protected boolean usesAppLock() { return true; }
}
