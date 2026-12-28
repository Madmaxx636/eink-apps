package app.eink.files;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.os.Bundle;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import app.eink.core.Display;
import app.eink.core.InkActivity;
import app.eink.core.InkPrefs;

/** Shows a text file a page at a time, or a picture that can be zoomed and swiped through. */
public class ViewerActivity extends InkActivity {
    private static final int TEXT_LIMIT = 400_000;

    private File file;
    private PageView pages;
    private ZoomView picture;

    static boolean isImage(File f) {
        String n = f.getName().toLowerCase(Locale.ROOT);
        return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".gif") || n.endsWith(".webp")
                || n.endsWith(".bmp") || n.endsWith(".heic") || n.endsWith(".heif");
    }

    static boolean isText(File f) {
        String n = f.getName().toLowerCase(Locale.ROOT);
        for (String e : new String[]{".txt", ".md", ".log", ".csv", ".json", ".xml", ".ini", ".conf", ".cfg", ".yml", ".yaml", ".toml",
                ".java", ".kt", ".py", ".js", ".ts", ".c", ".h", ".cpp", ".sh", ".css", ".html", ".htm", ".srt", ".properties", ".gradle"}) {
            if (n.endsWith(e)) return true;
        }
        return false;
    }

    static boolean handles(File f) { return isImage(f) || isText(f); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        file = new File(b != null ? b.getString("path") : getIntent().getStringExtra("path"));
        show();
        if (b != null && pages != null) pages.start = b.getInt("at");
    }

    private void show() {
        pages = null;
        picture = null;
        View content;
        if (isImage(file)) content = picture = new ZoomView(this, load(file));
        else {
            String text;
            try { text = read(file); } catch (IOException e) { text = "Could not read this file: " + e.getMessage(); }
            content = pages = new PageView(this, text);
        }
        setScreen(file.getName(), content);
        addBarButton("Back", this::finish);
        if (pages != null) {
            addBarButton("A−", () -> size(-2));
            addBarButton("A+", () -> size(2));
        }
        addBarButton("Open with", () -> {
            Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(FileShare.uriFor(file), FileOps.mime(file)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try { startActivity(Intent.createChooser(i, "Open with")); }
            catch (android.content.ActivityNotFoundException e) { Toast.makeText(this, "No app can open this file", Toast.LENGTH_SHORT).show(); }
        });
    }

    @Override protected void onSaveInstanceState(Bundle o) {
        super.onSaveInstanceState(o);
        o.putString("path", file.getAbsolutePath());
        if (pages != null) o.putInt("at", pages.start);
    }

    private void size(int d) {
        InkPrefs.put(this, "viewerSize", Math.max(10, Math.min(32, InkPrefs.getInt(this, "viewerSize", 16) + d)));
        if (pages != null) pages.resize();
    }

    private static String read(File f) throws IOException {
        byte[] buf = new byte[(int) Math.min(f.length(), TEXT_LIMIT)];
        int got = 0;
        try (InputStream in = new FileInputStream(f)) {
            for (int n; got < buf.length && (n = in.read(buf, got, buf.length - got)) > 0; ) got += n;
        }
        String s = new String(buf, 0, got, StandardCharsets.UTF_8).replace("\r\n", "\n");
        if (s.indexOf(0) >= 0) return "This file is not text. Use “Open with” to open it in another app.";
        if (f.length() > TEXT_LIMIT) s += "\n\n— Only the first " + TEXT_LIMIT / 1000 + " KB is shown —";
        return s.isEmpty() ? "(This file is empty)" : s;
    }

    /** Decoded no larger than about twice the screen, and turned the way the camera meant. */
    private Bitmap load(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        int most = 2 * Math.max(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels), sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / sample > most) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap b = null;
        try {
            b = BitmapFactory.decodeFile(f.getPath(), o);
            int turn = new ExifInterface(f.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
            int degrees = turn == 6 ? 90 : turn == 3 ? 180 : turn == 8 ? 270 : 0;
            if (b != null && degrees != 0) {
                Matrix m = new Matrix();
                m.postRotate(degrees);
                b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            }
        } catch (IOException | OutOfMemoryError ignored) {}
        if (b == null) Toast.makeText(this, "Could not open this picture", Toast.LENGTH_SHORT).show();
        return b;
    }

    @Override protected boolean onPage(int dir) { return pages != null && pages.turn(dir); }

    /** Swipe turns the page of a text, or moves to the next picture in the folder. */
    @Override protected boolean onSwipe(int dir) {
        if (pages != null) return pages.turn(dir);
        if (picture == null || picture.zoomed()) return false;
        File[] all = file.getParentFile().listFiles(x -> x.isFile() && isImage(x));
        if (all == null) return false;
        List<File> list = new ArrayList<>(java.util.Arrays.asList(all));
        java.util.Collections.sort(list, (a, c) -> a.getName().compareToIgnoreCase(c.getName()));
        int i = list.indexOf(file) + dir;
        if (i < 0 || i >= list.size()) return false;
        file = list.get(i);
        show();
        return true;
    }

    /** One screenful of a long text: no scrolling, so nothing smears on e-ink. */
    private static final class PageView extends View {
        private final String text;
        private final TextPaint paint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        private StaticLayout layout;
        int start;              // the character the page begins with, so it survives a change of size

        PageView(Context c, String text) {
            super(c);
            this.text = text;
            setContentDescription(text.length() > 2000 ? text.substring(0, 2000) : text);
        }

        private int pad() { return Display.dp(getContext(), 12); }

        private StaticLayout layout() {
            int w = getWidth() - 2 * pad();
            if (layout == null && w > 0) {
                paint.setColor(Display.fg(getContext()));
                paint.setTextSize(Display.dp(getContext(), InkPrefs.getInt(getContext(), "viewerSize", 16)));
                layout = StaticLayout.Builder.obtain(text, 0, text.length(), paint, w).build();
            }
            return layout;
        }

        void resize() { layout = null; invalidate(); }

        private int room() { return getHeight() - 2 * pad() - Display.dp(getContext(), 16); }

        /** The line after the last one that fits on a page starting at this line. */
        private int end(int first) {
            int i = first;
            while (i < layout.getLineCount() && layout.getLineBottom(i) - layout.getLineTop(first) <= room()) i++;
            return Math.max(i, first + 1);
        }

        boolean turn(int dir) {
            if (layout() == null) return false;
            int first = layout.getLineForOffset(start);
            if (dir > 0) {
                int next = end(first);
                if (next >= layout.getLineCount()) return false;
                start = layout.getLineStart(next);
            } else {
                if (first == 0) return false;
                int i = first - 1;
                while (i > 0 && layout.getLineTop(first) - layout.getLineTop(i - 1) <= room()) i--;
                start = layout.getLineStart(i);
            }
            invalidate();
            return true;
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) { layout = null; }

        private float downX, downY;

        @Override public boolean onTouchEvent(MotionEvent e) {      // a tap on the right goes on, on the left goes back
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { downX = e.getX(); downY = e.getY(); }
            else if (e.getActionMasked() == MotionEvent.ACTION_UP && e.getEventTime() - e.getDownTime() < 300
                    && Math.abs(e.getX() - downX) + Math.abs(e.getY() - downY) < Display.dp(getContext(), 16)) turn(e.getX() > getWidth() / 3f ? 1 : -1);
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            if (layout() == null) return;
            int first = layout.getLineForOffset(start), last = end(first);
            c.save();
            c.translate(pad(), pad() - layout.getLineTop(first));
            c.clipRect(0, layout.getLineTop(first), layout.getWidth(), layout.getLineBottom(last - 1));
            layout.draw(c);
            c.restore();
            paint.setTextSize(Display.dp(getContext(), 11));
            String where = Math.round(100f * layout.getLineEnd(last - 1) / Math.max(1, text.length())) + "%";
            c.drawText(where, getWidth() - pad() - paint.measureText(where), getHeight() - Display.dp(getContext(), 6), paint);
            paint.setTextSize(Display.dp(getContext(), InkPrefs.getInt(getContext(), "viewerSize", 16)));
        }
    }

    /** A picture fitted to the screen; pinch or double-tap to zoom, drag to move around. */
    private static final class ZoomView extends FrameLayout {
        private final Bitmap bitmap;
        private final ScaleGestureDetector pinch;
        private float zoom = 1, dx, dy, lastX, lastY;
        private long lastTap;

        ZoomView(Context c, Bitmap b) {
            super(c);
            bitmap = b;
            setWillNotDraw(false);
            setContentDescription("Picture");
            pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector d) {
                    zoom = Math.max(1, Math.min(8, zoom * d.getScaleFactor()));
                    invalidate();
                    return true;
                }
            });
        }

        boolean zoomed() { return zoom > 1.01f; }

        @Override public boolean onTouchEvent(MotionEvent e) {
            pinch.onTouchEvent(e);
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                if (e.getEventTime() - lastTap < 300) { zoom = zoomed() ? 1 : 3; invalidate(); }
                lastTap = e.getEventTime();
            } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && zoomed() && e.getPointerCount() == 1 && !pinch.isInProgress()) {
                dx += e.getX() - lastX;
                dy += e.getY() - lastY;
                invalidate();
            }
            lastX = e.getX();
            lastY = e.getY();
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            if (bitmap == null) return;
            float fit = Math.min((float) getWidth() / bitmap.getWidth(), (float) getHeight() / bitmap.getHeight()), s = fit * zoom;
            float w = bitmap.getWidth() * s, h = bitmap.getHeight() * s;
            float mx = Math.max(0, (w - getWidth()) / 2), my = Math.max(0, (h - getHeight()) / 2);
            dx = Math.max(-mx, Math.min(mx, dx));
            dy = Math.max(-my, Math.min(my, dy));
            Matrix m = new Matrix();
            m.postScale(s, s);
            m.postTranslate((getWidth() - w) / 2 + dx, (getHeight() - h) / 2 + dy);
            c.drawBitmap(bitmap, m, new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
        }
    }
}
