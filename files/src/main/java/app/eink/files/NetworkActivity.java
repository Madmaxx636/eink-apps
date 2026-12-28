package app.eink.files;

import android.content.Intent;
import android.os.Bundle;
import android.os.Environment;
import android.text.InputType;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.eink.core.Display;
import app.eink.core.InkActivity;
import app.eink.core.PagedScroll;
import app.eink.core.Ui;

/** Shared folders on a NAS or computer: the saved servers, and browsing, copying to and from them. */
public class NetworkActivity extends Guarded {
    private static final String[] KINDS = {"Windows or Samba share (SMB)", "WebDAV (Nextcloud, many NAS boxes)", "FTP"};
    private static final String[] TYPES = {Remote.SMB, Remote.DAV, Remote.FTP};

    private final ExecutorService network = Executors.newSingleThreadExecutor();    // one request at a time per connection
    private PagedScroll list;
    private Remote.Server server;           // null while showing the list of servers
    private Remote remote;
    private String path = "";
    private List<Remote.Entry> entries = new ArrayList<>();
    private String message;
    private int generation;                 // answers for a server or folder already left are dropped

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        list = new PagedScroll(this);
        setScreen("Network", list);
        addBarButton("Back", this::back);
        addBarButton("More", this::more);
        draw();
    }

    @Override protected boolean onPage(int dir) { return list.turn(dir); }

    @Override public void onBackPressed() { back(); }

    private void back() {
        generation++;
        message = null;
        if (server == null) finish();
        else if (path.isEmpty()) {
            disconnect();
            server = null;
            draw();
        } else {
            path = path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : "";
            load();
        }
    }

    private void disconnect() {
        final Remote r = remote;
        remote = null;
        if (r != null) network.execute(r::close);
    }

    @Override protected void onDestroy() {
        disconnect();
        network.shutdown();
        super.onDestroy();
    }

    private static String title(Remote.Server s) { return s.name.isEmpty() ? s.host : s.name; }

    private void draw() {
        List<View> rows = new ArrayList<>();
        if (server == null) {
            List<Remote.Server> all = Servers.all(this);
            for (int i = 0; i < all.size(); i++) {
                final Remote.Server s = all.get(i);
                final int at = i;
                View r = Ui.row(this, title(s), s.type.toUpperCase(Locale.ROOT) + " · " + s.host + (s.path.isEmpty() ? "" : " · " + s.path), () -> {
                    server = s;
                    path = "";
                    entries = new ArrayList<>();
                    load();
                });
                r.setOnLongClickListener(v -> {
                    Ui.choose(this, title(s), new String[]{"Edit", "Remove"}, -1, k -> {
                        if (k == 0) edit(s, at);
                        else {
                            List<Remote.Server> now = Servers.all(this);
                            now.remove(at);
                            store(now);
                        }
                    });
                    return true;
                });
                rows.add(r);
                rows.add(Ui.divider(this));
            }
            rows.add(Ui.row(this, "+ Add a server", "A shared folder on a NAS or computer. Nothing is contacted until you open it.", this::add));
            list.setRows(rows);
            return;
        }
        rows.add(Ui.dimText(this, "  " + title(server) + "  /  " + path.replace("/", " / "), 13));
        rows.add(Ui.divider(this));
        if (message != null) rows.add(Ui.row(this, message, null, null));
        for (final Remote.Entry e : entries) {
            View r = Ui.row(this, (e.dir ? "📁 " : "") + e.name, e.dir ? null : FileOps.humanSize(e.size), () -> {
                if (e.dir) {
                    path = Remote.join(path, e.name);
                    entries = new ArrayList<>();
                    list.setPage(0);
                    load();
                } else open(e);
            });
            r.setOnLongClickListener(v -> { actions(e); return true; });
            rows.add(r);
            rows.add(Ui.divider(this));
        }
        if (message == null && entries.isEmpty()) rows.add(Ui.row(this, "This folder is empty", null, null));
        list.setRows(rows);
    }

    private interface Job { void run(Remote r) throws IOException; }

    /** Connects if need be, runs the job off the main thread, then shows the folder again. */
    private void run(String doing, Job job, Runnable after) {
        final Remote.Server s = server;
        final String folder = path;
        final int gen = generation;
        message = doing + "…";
        draw();
        InkActivity.working.incrementAndGet();
        network.execute(() -> {
            String err = null;
            List<Remote.Entry> found = null;
            try {
                if (gen == generation || job != null) {
                    if (remote == null) remote = Remote.open(s);
                    if (job != null) job.run(remote);
                    found = remote.list(folder);
                    found.removeIf(e -> !Remote.safeName(e.name));
                    java.util.Collections.sort(found, (a, c) -> a.dir != c.dir ? (a.dir ? -1 : 1) : a.name.compareToIgnoreCase(c.name));
                }
            } catch (IOException | RuntimeException e) {
                err = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                if (remote != null) { remote.close(); remote = null; }          // start afresh next time
            } finally {
                InkActivity.working.decrementAndGet();
            }
            final String er = err;
            final List<Remote.Entry> f = found;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (er != null) Toast.makeText(this, er, Toast.LENGTH_LONG).show();
                if (gen != generation || s != server || !folder.equals(path)) return;
                message = er;
                if (f != null) entries = f;
                draw();
                if (er == null && after != null) after.run();
            });
        });
    }

    private void load() {
        generation++;
        run("Loading", null, null);
    }

    /** Fetched into the cache, then shown here or handed to another app. */
    private void open(Remote.Entry e) {
        if (e.size > 200_000_000L) { toast("That file is large. Hold it and choose Save to phone."); return; }
        final File dir = new File(getExternalCacheDir(), "remote");
        final File[] got = {null};
        final String from = Remote.join(path, e.name);
        run("Opening " + e.name, r -> {
            if (dir.exists()) FileOps.delete(dir);          // only the file being looked at is kept
            if (!dir.mkdirs()) throw new IOException("Could not make room for the file");
            got[0] = r.download(from, e, dir);
        }, () -> {
            if (ViewerActivity.handles(got[0])) {
                startActivity(new Intent(this, ViewerActivity.class).putExtra("path", got[0].getAbsolutePath()));
                return;
            }
            Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(FileShare.uriFor(got[0]), FileOps.mime(got[0])).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try { startActivity(Intent.createChooser(i, "Open with")); }
            catch (android.content.ActivityNotFoundException x) { toast("No app can open this file"); }
        });
    }

    private void actions(Remote.Entry e) {
        final String at = Remote.join(path, e.name);
        Ui.choose(this, e.name, new String[]{"Save to phone (Downloads)", "Rename", "Delete"}, -1, i -> {
            if (i == 0) {
                File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                run("Copying " + e.name, r -> {
                    if (!downloads.isDirectory() && !downloads.mkdirs()) throw new IOException("No Downloads folder");
                    r.download(at, e, downloads);
                }, () -> toast("Saved to Downloads"));
            } else if (i == 1) Ui.prompt(this, "Rename", e.name, "Rename", name -> {
                if (!Remote.safeName(name)) { toast("That name will not work"); return; }
                String to = Remote.join(path, name);
                run("Renaming", r -> r.rename(at, to, e.dir), null);
            });
            else Ui.confirm(this, "Delete from the server?", e.name + " is deleted for good. The trash is only for files on this phone.", "Delete",
                    () -> run("Deleting", r -> r.deleteAll(at, e.dir), null));
        });
    }

    private void more() {
        if (server == null) { add(); return; }
        final int n = FilesActivity.clip.size();
        List<String> items = new ArrayList<>();
        items.add(n > 0 ? "Upload the " + n + " copied here" : "Upload (first Copy files in Files)");
        items.add("New folder");
        items.add("Refresh");
        Ui.choose(this, "Menu", items.toArray(new String[0]), -1, i -> {
            if (i == 0 && n > 0) {
                final List<File> files = new ArrayList<>(FilesActivity.clip);
                final String to = path;
                run("Uploading", r -> { for (File f : files) if (f.exists()) r.upload(f, to); }, () -> toast("Uploaded"));
            } else if (i == 1) Ui.prompt(this, "New folder", "", "Create", name -> {
                if (!Remote.safeName(name)) return;
                String at = Remote.join(path, name);
                run("Creating", r -> r.mkdir(at), null);
            });
            else if (i == 2) load();
        });
    }

    private void add() {
        Ui.choose(this, "Kind of server", KINDS, -1, i -> {
            Remote.Server s = new Remote.Server();
            s.type = TYPES[i];
            edit(s, -1);
        });
    }

    private void edit(final Remote.Server s, final int at) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Display.dp(this, 16);
        box.setPadding(p, p / 2, p, 0);
        boolean smb = s.type.equals(Remote.SMB), dav = s.type.equals(Remote.DAV);
        EditText name = field(box, "Name (optional)", s.name, InputType.TYPE_CLASS_TEXT);
        EditText host = field(box, "Address, such as 192.168.1.20", s.host, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText folder = field(box, smb ? "Shared folder name" : dav ? "Path, such as remote.php/dav/files/you" : "Folder (optional)", s.path,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText user = field(box, "User name (empty for guest)", s.user, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText pass = field(box, "Password", s.password, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        EditText port = field(box, "Port (empty for the usual one)", s.port > 0 ? String.valueOf(s.port) : "", InputType.TYPE_CLASS_NUMBER);
        final CheckBox https = new CheckBox(this);
        https.setText("Encrypted (HTTPS)");
        https.setChecked(s.https);
        https.setTextColor(Display.fg(this));
        if (dav) box.addView(https);
        if (s.type.equals(Remote.FTP)) box.addView(Ui.dimText(this, "FTP is not encrypted: the password and files can be read by others on the network.", 13));
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        android.app.AlertDialog dialog = Ui.dialog(this).setTitle(at < 0 ? "Add a server" : "Edit server").setView(sv).setPositiveButton("Save", (d, w) -> {
            s.name = name.getText().toString().trim();
            s.host = host.getText().toString().trim().replaceFirst("^[a-zA-Z]+://", "").replaceAll("/+$", "");
            s.path = folder.getText().toString().trim();
            s.user = user.getText().toString().trim();
            s.password = pass.getText().toString();
            s.https = https.isChecked();
            try { s.port = Integer.parseInt(port.getText().toString().trim()); } catch (NumberFormatException e) { s.port = 0; }
            if (s.host.isEmpty()) { toast("Enter the server's address"); return; }
            List<Remote.Server> all = Servers.all(this);
            if (at >= 0 && at < all.size()) all.set(at, s); else all.add(s);
            store(all);
        }).setNegativeButton("Cancel", null).create();
        // shrink above the keyboard, so Save stays reachable on a small screen
        dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dialog.show();
    }

    private EditText field(LinearLayout box, String hint, String value, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setText(value);
        e.setTextColor(Display.fg(this));
        e.setHintTextColor(0xFF777777);
        box.addView(e, new LinearLayout.LayoutParams(-1, -2));
        return e;
    }

    private void store(List<Remote.Server> all) {
        try { Servers.save(this, all); }
        catch (GeneralSecurityException e) { toast("Could not save the password safely: " + e.getMessage()); }
        draw();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
}
