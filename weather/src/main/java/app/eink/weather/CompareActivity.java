package app.eink.weather;

import android.os.Bundle;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import app.eink.core.InkActivity;
import app.eink.core.InkPrefs;
import app.eink.core.PagedScroll;
import app.eink.core.Ui;

/** The same place according to every source, side by side. Tapping one makes it the source the app uses. */
public class CompareActivity extends InkActivity {
    private PagedScroll list;
    private final String[] lines = new String[Sources.IDS.length];
    private volatile boolean gone;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        list = new PagedScroll(this);
        setScreen("Compare sources", list);
        addBarButton("Back", this::finish);
        final Api.Place p;
        final boolean imperial = getIntent().getBooleanExtra("imperial", false);
        try {
            p = Api.Place.fromJson(new org.json.JSONObject(getIntent().getStringExtra("place")));
        } catch (Exception e) {
            finish();
            return;
        }
        draw();
        new Thread(() -> {
            String base = null;
            try { base = Api.forecast(p, imperial); } catch (Exception ignored) {}
            for (int i = 0; i < Sources.IDS.length && !gone; i++) {
                String line;
                try {
                    if (base == null) throw new java.io.IOException("No connection");
                    String id = Sources.IDS[i];
                    String json = id.equals(Sources.BEST) ? base
                            : Sources.overlay(base, Sources.fetch(id, p), imperial, System.currentTimeMillis() / 1000);
                    Forecast f = Forecast.parse(json, null, null);
                    int today = 0;
                    while (today < f.dn - 1 && !f.dDate[today].equals(f.today)) today++;
                    line = "Now " + Math.round(f.temp) + "°  " + Api.describe(f.code) + "\nToday " + Math.round(f.dMax[today]) + "° / "
                            + Math.round(f.dMin[today]) + "°" + (Double.isNaN(f.dProb[today]) ? "" : "   rain " + Math.round(f.dProb[today]) + "%");
                } catch (Exception e) {
                    line = "No answer: " + (e.getMessage() == null ? "no connection" : e.getMessage());
                }
                final int at = i;
                final String text = line;
                runOnUiThread(() -> {
                    lines[at] = text;
                    draw();
                });
            }
        }).start();
    }

    private void draw() {
        String chosen = InkPrefs.getStr(this, "source", Sources.BEST);
        List<View> rows = new ArrayList<>();
        for (int i = 0; i < Sources.IDS.length; i++) {
            final String id = Sources.IDS[i];
            rows.add(Ui.row(this, (id.equals(chosen) ? "● " : "○ ") + Sources.NAMES[i], lines[i] == null ? "Asking…" : lines[i], () -> {
                InkPrefs.put(this, "source", id);
                draw();
            }));
            rows.add(Ui.divider(this));
        }
        list.setRows(rows);
    }

    @Override protected boolean onPage(int dir) { return list.turn(dir); }

    @Override protected void onDestroy() {
        gone = true;
        super.onDestroy();
    }
}
