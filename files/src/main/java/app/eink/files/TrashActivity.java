package app.eink.files;

import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import app.eink.core.InkActivity;
import app.eink.core.PagedScroll;
import app.eink.core.Ui;

/** What has been deleted: put it back, or get rid of it for good. */
public class TrashActivity extends Guarded {
    private PagedScroll list;
    private boolean busy;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        list = new PagedScroll(this);
        setScreen("Trash", list);
        addBarButton("Back", this::finish);
        addBarButton("Empty", () -> Ui.confirm(this, "Empty the trash?", "Everything in it is deleted for good.", "Empty",
                () -> work(() -> { for (Trash.Item it : items()) Trash.purge(it); }, null)));
        draw();
    }

    private List<Trash.Item> items() {
        List<Trash.Item> all = new ArrayList<>(Trash.list(android.os.Environment.getExternalStorageDirectory()));
        for (FilesActivity.Vol v : FilesActivity.volumes(this)) all.addAll(Trash.list(v.dir));
        java.util.Collections.sort(all, (a, c) -> Long.compare(c.when, a.when));
        return all;
    }

    private void draw() {
        List<View> rows = new ArrayList<>();
        for (final Trash.Item it : items()) {
            File was = new File(it.original);
            String size = it.file.isDirectory() ? "Folder" : FileOps.humanSize(it.file.length());
            rows.add(Ui.row(this, was.getName(), size + "   deleted " + DateUtils.getRelativeTimeSpanString(it.when, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
                    + "\nfrom " + was.getParent(), () -> Ui.choose(this, was.getName(), new String[]{"Restore", "Delete for good"}, -1, i -> {
                        if (i == 0) work(() -> Trash.restore(it), "Put back");
                        else Ui.confirm(this, "Delete for good?", was.getName(), "Delete", () -> work(() -> Trash.purge(it), null));
                    })));
            rows.add(Ui.divider(this));
        }
        if (rows.isEmpty()) rows.add(Ui.row(this, "The trash is empty", null, null));
        list.setRows(rows);
    }

    private interface Task { void run() throws IOException; }

    private void work(Task t, String done) {
        if (busy) return;
        busy = true;
        InkActivity.working.incrementAndGet();
        new Thread(() -> {
            String err = null;
            try { t.run(); } catch (IOException e) { err = e.getMessage(); }
            finally { InkActivity.working.decrementAndGet(); }
            final String er = err;
            runOnUiThread(() -> {
                busy = false;
                if (isDestroyed()) return;
                if (er != null) Toast.makeText(this, er, Toast.LENGTH_LONG).show();
                else if (done != null) Toast.makeText(this, done, Toast.LENGTH_SHORT).show();
                draw();
            });
        }).start();
    }

    @Override protected boolean onPage(int dir) { return list.turn(dir); }
}
