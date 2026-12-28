package app.eink.weather;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import app.eink.core.Display;
import app.eink.core.IconButton;
import app.eink.core.InkActivity;
import app.eink.core.InkPrefs;
import app.eink.core.Ui;

/**
 * The latest rain radar as one still picture. In the US it is the National Weather Service's own image; elsewhere it is
 * RainViewer's rain laid over an OpenStreetMap map around the chosen place.
 */
public class RadarActivity extends InkActivity {
    private static final int TILE = 256;

    private double lat, lon;
    private boolean us, wide, loading;
    private ImageView image;
    private TextView info, areaBtn;

    private static final class Picture {
        Bitmap map;
        String caption;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        lat = getIntent().getDoubleExtra("lat", 0);
        lon = getIntent().getDoubleExtra("lon", 0);
        us = getIntent().getBooleanExtra("us", false);
        wide = InkPrefs.getBool(this, "radarWide", false);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        info = Ui.dimText(this, "", 12);
        info.setPadding(Display.dp(this, 12), Display.dp(this, 6), Display.dp(this, 12), Display.dp(this, 6));
        col.addView(info, new LinearLayout.LayoutParams(-1, -2));
        image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        col.addView(image, new LinearLayout.LayoutParams(-1, 0, 1f));
        areaBtn = Ui.button(this, "", () -> {
            wide = !wide;
            InkPrefs.put(this, "radarWide", wide);
            load();
        });
        ((IconButton) areaBtn).setNoIcon(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        int m = Display.dp(this, 6);
        lp.setMargins(m, m, m, m);
        col.addView(areaBtn, lp);
        setScreen("Radar", col);
        addBarButton("Back", this::finish);
        addBarButton("Refresh", this::load);
        load();
    }

    private void load() {
        areaBtn.setText(wide ? (us ? "Showing the whole US. Tap for nearby" : "Wide view. Tap for nearby") : (us ? "Showing nearby. Tap for the whole US" : "Nearby. Tap for a wider view"));
        if (loading) return;
        loading = true;
        info.setText("Loading…");
        final boolean w = wide;
        new Thread(() -> {
            Picture p = null;
            String err = null;
            try {
                p = us ? nws(w) : rainViewer(w);
            } catch (Exception | OutOfMemoryError e) {
                err = e.getMessage() == null ? "No connection" : e.getMessage();
            }
            final Picture pic = p;
            final String er = err;
            runOnUiThread(() -> {
                loading = false;
                if (isDestroyed()) return;
                if (w != wide) { load(); return; }
                if (pic == null) { info.setText("Could not load the radar: " + er); return; }
                image.setImageBitmap(pic.map);
                info.setText(pic.caption);
                if (Display.isEink(this)) {
                    ColorMatrix cm = new ColorMatrix();
                    cm.setSaturation(0);
                    image.setColorFilter(new ColorMatrixColorFilter(cm));
                }
            });
        }).start();
    }

    private Picture nws(boolean whole) throws Exception {
        String station = "CONUS";
        if (!whole) station = new JSONObject(Api.get(String.format(Locale.ROOT, "https://api.weather.gov/points/%.4f,%.4f", lat, lon)))
                .getJSONObject("properties").getString("radarStation");
        if (!station.matches("[A-Z]{4,5}")) throw new IOException("No radar station for this place");
        Picture p = new Picture();
        p.map = bitmap("https://radar.weather.gov/ridge/standard/" + station + "_0.gif");
        p.caption = "National Weather Service radar · " + (whole ? "United States" : station)
                + ". The time it was taken is printed on the picture.";
        return p;
    }

    private Picture rainViewer(boolean far) throws Exception {
        JSONObject maps = new JSONObject(Api.get("https://api.rainviewer.com/public/weather-maps.json"));
        JSONArray past = maps.getJSONObject("radar").getJSONArray("past");
        JSONObject latest = past.getJSONObject(past.length() - 1);
        String frame = maps.getString("host") + latest.getString("path");

        int z = far ? 5 : 7, n = 1 << z;
        double rad = Math.toRadians(Math.max(-85, Math.min(85, lat)));
        double px = (lon + 180) / 360 * n * TILE;
        double py = (1 - Math.log(Math.tan(rad) + 1 / Math.cos(rad)) / Math.PI) / 2 * n * TILE;
        int size = 3 * TILE / 2;                         // the picture: the place in the middle
        double left = px - size / 2.0, top = py - size / 2.0;
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        for (int ty = (int) Math.floor(top / TILE); ty * TILE < top + size; ty++) {
            if (ty < 0 || ty >= n) continue;
            for (int tx = (int) Math.floor(left / TILE); tx * TILE < left + size; tx++) {
                int wx = Math.floorMod(tx, n);
                float x = (float) (tx * TILE - left), y = (float) (ty * TILE - top);
                paint.setAlpha(255);
                c.drawBitmap(bitmap("https://tile.openstreetmap.org/" + z + "/" + wx + "/" + ty + ".png"), x, y, paint);
                paint.setAlpha(190);
                c.drawBitmap(bitmap(frame + "/" + TILE + "/" + z + "/" + wx + "/" + ty + "/2/1_1.png"), x, y, paint);
            }
        }
        Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
        mark.setStyle(Paint.Style.STROKE);
        mark.setStrokeWidth(3);
        mark.setColor(0xFF000000);
        c.drawCircle(size / 2f, size / 2f, 7, mark);
        Picture p = new Picture();
        p.map = out;
        SimpleDateFormat f = new SimpleDateFormat(DateFormat.is24HourFormat(this) ? "MMM d, HH:mm" : "MMM d, h:mm a", Locale.getDefault());
        p.caption = "Radar " + f.format(new Date(latest.getLong("time") * 1000)) + " · RainViewer\nMap © OpenStreetMap contributors";
        return p;
    }

    private static Bitmap bitmap(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "eink-apps-weather (github.com/Madmaxx636/eink-apps)");
        try {
            if (c.getResponseCode() != 200) throw new IOException("Server said " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                for (int r; (r = in.read(buf)) > 0; ) {
                    bytes.write(buf, 0, r);
                    if (bytes.size() > 8_000_000) throw new IOException("The picture is too large");
                }
                Bitmap b = BitmapFactory.decodeByteArray(bytes.toByteArray(), 0, bytes.size());
                if (b == null) throw new IOException("That was not a picture");
                return b;
            }
        } finally {
            c.disconnect();
        }
    }

    @Override protected void onLookChanged() { recreate(); }
}
