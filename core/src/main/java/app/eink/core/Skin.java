package app.eink.core;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;

import java.util.Random;

/**
 * The "Natural" theme: each app looks like the real thing it replaces. Ink Pad is a yellow legal pad, Calendar a wall
 * calendar, Calculator a black desk calculator, Clock a wooden clock with brass keys, Weather a newspaper page and
 * Files a manila folder. Everything is drawn here in code; there are no image files.
 */
public final class Skin {
    enum Deco { STITCH, RINGS, PLASTIC, WOOD, RULES, TAB }

    public final int bg, fg, dim, accent, rule, header, headerText;
    public final boolean dark;
    final Deco deco;
    private final int face, faceText;

    private Skin(boolean dark, int bg, int fg, int dim, int accent, int rule, int header, int headerText, int face, int faceText, Deco deco) {
        this.dark = dark; this.bg = bg; this.fg = fg; this.dim = dim; this.accent = accent; this.rule = rule;
        this.header = header; this.headerText = headerText; this.face = face; this.faceText = faceText; this.deco = deco;
    }

    private static final Skin PAD = new Skin(false, 0xFFFCF1A2, 0xFF1F2A44, 0xFF5C5836, 0xFF1F4E9C, 0x665B8FC4,
            0xFF6B3F1F, 0xFFF7E9C6, 0xFFF6EAC8, 0xFF2B1B0C, Deco.STITCH);
    private static final Skin WALL = new Skin(false, 0xFFFBF7EC, 0xFF222222, 0xFF6E6A5E, 0xFFB3261E, 0x40222222,
            0xFFB3261E, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF222222, Deco.RINGS);
    private static final Skin DESK = new Skin(true, 0xFF232326, 0xFFF0EDE4, 0xFFA8A59C, 0xFFE08A2E, 0x40F0EDE4,
            0xFF151517, 0xFFCFCFD6, 0xFF47474D, 0xFFFFFFFF, Deco.PLASTIC);
    private static final Skin WOODEN = new Skin(true, 0xFF4A2F1D, 0xFFF8EDD6, 0xFFD3BF9C, 0xFFE3BC62, 0x55F8EDD6,
            0xFF33200F, 0xFFF3DFA9, 0xFFD2AF5E, 0xFF2A1A0C, Deco.WOOD);
    private static final Skin PRINT = new Skin(false, 0xFFECE9DE, 0xFF1C1C1A, 0xFF55524A, 0xFF7A1F1F, 0x66222220,
            0xFFECE9DE, 0xFF141412, 0xFFF9F7F0, 0xFF1C1C1A, Deco.RULES);
    private static final Skin FOLDER = new Skin(false, 0xFFEDDCAC, 0xFF2E2616, 0xFF6B5D3C, 0xFF8A5A14, 0x552E2616,
            0xFFB98C4C, 0xFF20160A, 0xFFF8EEC9, 0xFF2E2616, Deco.TAB);

    public static Skin of(Context c) {
        String p = c.getPackageName();
        if (p.endsWith(".calendar")) return WALL;
        if (p.endsWith(".calculator")) return DESK;
        if (p.endsWith(".clock")) return WOODEN;
        if (p.endsWith(".weather")) return PRINT;
        if (p.endsWith(".files")) return FOLDER;
        return PAD;
    }

    /** Headings are set the way the real thing would print them. */
    Typeface titleFace() {
        if (deco == Deco.PLASTIC) return Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
        if (deco == Deco.RINGS || deco == Deco.TAB) return Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
        return Typeface.create(Typeface.SERIF, Typeface.BOLD);
    }

    // ---- surfaces ----

    /** The paper, plastic or wood behind a screen. */
    public Drawable page(Context c) { return new Surface(c, this, false); }

    /** The strip behind the title and the bar buttons. */
    public Drawable header(Context c) { return new Surface(c, this, true); }

    private static int shade(int color, float f) {
        int r = Math.min(255, Math.round(((color >> 16) & 255) * f));
        int g = Math.min(255, Math.round(((color >> 8) & 255) * f));
        int b = Math.min(255, Math.round((color & 255) * f));
        return (color & 0xFF000000) | r << 16 | g << 8 | b;
    }

    /** A button that looks like it can be pushed: a lit face sitting on its own shadow. */
    Drawable button(Context c, CharSequence label, boolean down) {
        int fill = faceFor(label);
        GradientDrawable under = new GradientDrawable();
        under.setColor(shade(fill, 0.55f));
        GradientDrawable top = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                down ? new int[]{shade(fill, 0.72f), shade(fill, 0.86f)} : new int[]{shade(fill, 1.12f), shade(fill, 0.92f)});
        top.setStroke(Math.max(1, Display.dp(c, 0.7f)), shade(fill, 0.62f));
        float radius = Display.dp(c, deco == Deco.WOOD ? 18 : 7);
        under.setCornerRadius(radius);
        top.setCornerRadius(radius);
        LayerDrawable l = new LayerDrawable(new Drawable[]{under, top});
        int lift = Display.dp(c, 2.5f);
        l.setLayerInset(0, 0, lift, 0, 0);
        l.setLayerInset(1, 0, down ? lift : 0, 0, down ? 0 : lift);
        return l;
    }

    int textOn(CharSequence label) {
        int fill = faceFor(label);
        int light = ((fill >> 16 & 255) * 3 + (fill >> 8 & 255) * 6 + (fill & 255)) / 10;
        return light > 140 ? (deco == Deco.PLASTIC ? 0xFF111111 : faceText) : 0xFFFFFFFF;
    }

    /** A desk calculator has dark number keys, silver operators, a red clear key and an orange equals. */
    private int faceFor(CharSequence label) {
        if (deco != Deco.PLASTIC) return face;
        String k = String.valueOf(label);
        if (k.equals("C") || k.equals("⌫")) return 0xFFA9352E;
        if (k.equals("=")) return 0xFFD9822B;
        if (k.length() == 1 && "÷×−+".contains(k)) return 0xFF9C9CA4;
        return face;
    }

    /** The calculator's grey-green liquid crystal window. */
    public static Drawable lcd(Context c) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF98AC86, 0xFFB2C49E});
        g.setCornerRadius(Display.dp(c, 6));
        g.setStroke(Display.dp(c, 3), 0xFF0C0C0D);
        return g;
    }

    public static final int LCD_TEXT = 0xFF16210F;

    /** A little manila folder, for the folders in Files. */
    public static Drawable folderIcon(Context c) {
        final float dp = c.getResources().getDisplayMetrics().density;
        Drawable d = new Drawable() {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override public void draw(Canvas cv) {
                float l = getBounds().left, t = getBounds().top;
                p.setColor(0xFF8F6B30);
                cv.drawRoundRect(new RectF(l, t + 2 * dp, l + 12 * dp, t + 9 * dp), 2 * dp, 2 * dp, p);
                cv.drawRoundRect(new RectF(l, t + 5 * dp, l + 26 * dp, t + 21 * dp), 2 * dp, 2 * dp, p);
                p.setColor(0xFFD9AE62);
                cv.drawRoundRect(new RectF(l + dp, t + 8 * dp, l + 25 * dp, t + 20 * dp), 1.5f * dp, 1.5f * dp, p);
            }

            @Override public void setAlpha(int alpha) {}
            @Override public void setColorFilter(ColorFilter f) {}
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
        d.setBounds(0, 0, Math.round(26 * dp), Math.round(22 * dp));
        return d;
    }

    // ---- the drawing ----

    private static Bitmap grain;

    /** A small tile of faint speckles, the tooth of paper or the texture of plastic. */
    private static Bitmap grain() {
        if (grain == null) {
            Random r = new Random(7);
            int n = 128;
            int[] px = new int[n * n];
            for (int i = 0; i < px.length; i++) {
                int a = r.nextInt(16);
                px[i] = r.nextBoolean() ? a << 24 : a << 24 | 0xFFFFFF;
            }
            grain = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
        }
        return grain;
    }

    private static final class Surface extends Drawable {
        private final Skin s;
        private final boolean header;
        private final float dp;
        private final Paint fill = new Paint(), speckle = new Paint(), line = new Paint(Paint.ANTI_ALIAS_FLAG);

        Surface(Context c, Skin s, boolean header) {
            this.s = s;
            this.header = header;
            dp = c.getResources().getDisplayMetrics().density;
            speckle.setShader(new BitmapShader(grain(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
            fill.setColor(header ? s.header : s.bg);
        }

        @Override public void draw(Canvas cv) {
            Rect b = getBounds();
            cv.drawRect(b, fill);
            if (s.deco == Deco.WOOD) woodGrain(cv, b);
            cv.drawRect(b, speckle);
            if (header) decorate(cv, b);
            else if (s.deco == Deco.STITCH) {           // the double red margin line of a legal pad
                line.setColor(0x99C0392B);
                line.setStrokeWidth(dp);
                cv.drawLine(b.left + 6 * dp, b.top, b.left + 6 * dp, b.bottom, line);
                cv.drawLine(b.left + 9 * dp, b.top, b.left + 9 * dp, b.bottom, line);
            }
        }

        private void woodGrain(Canvas cv, Rect b) {
            Random r = new Random(11);                  // always the same plank
            line.setStyle(Paint.Style.STROKE);
            Path p = new Path();
            for (float y = b.top; y < b.bottom; y += (5 + r.nextInt(12)) * dp) {
                line.setColor(r.nextBoolean() ? 0x30000000 : 0x18FFD9A0);
                line.setStrokeWidth((1 + r.nextInt(3)) * dp);
                float wave = (r.nextInt(9) - 4) * dp;
                p.reset();
                p.moveTo(b.left, y);
                p.cubicTo(b.left + b.width() * 0.33f, y + wave, b.left + b.width() * 0.66f, y - wave, b.right, y + wave / 2);
                cv.drawPath(p, line);
            }
            line.setStyle(Paint.Style.FILL);
        }

        private void decorate(Canvas cv, Rect b) {
            line.setStyle(Paint.Style.FILL);
            line.setPathEffect(null);
            switch (s.deco) {
                case STITCH:
                    line.setColor(0xB0F7E9C6);
                    for (float x = b.left + 4 * dp; x < b.right - 4 * dp; x += 9 * dp) cv.drawRect(x, b.bottom - 3.5f * dp, x + 5 * dp, b.bottom - 2.5f * dp, line);
                    break;
                case RINGS:
                    for (float x = b.left + 14 * dp; x < b.right - 8 * dp; x += 26 * dp) {
                        line.setColor(0xFF5E120E);                    // the hole in the paper
                        cv.drawCircle(x, b.top + 9 * dp, 3.4f * dp, line);
                        line.setColor(0xFFD8D8DC);                    // and the wire loop through it
                        cv.drawRoundRect(new RectF(x - 2 * dp, b.top, x + 2 * dp, b.top + 10 * dp), 2 * dp, 2 * dp, line);
                    }
                    break;
                case RULES:
                    line.setColor(s.fg);
                    cv.drawRect(b.left + 6 * dp, b.bottom - 4 * dp, b.right - 6 * dp, b.bottom - 3 * dp, line);
                    cv.drawRect(b.left + 6 * dp, b.bottom - 2 * dp, b.right - 6 * dp, b.bottom, line);
                    break;
                case TAB:
                    line.setColor(s.bg);                // the next folder's tab peeking up along the lower edge
                    Path tab = new Path();
                    float w = Math.min(b.width() * 0.45f, 180 * dp);
                    tab.moveTo(b.left, b.bottom);
                    tab.lineTo(b.left + 8 * dp, b.bottom - 6 * dp);
                    tab.lineTo(b.left + w, b.bottom - 6 * dp);
                    tab.lineTo(b.left + w + 10 * dp, b.bottom);
                    tab.close();
                    cv.drawPath(tab, line);
                    break;
                case PLASTIC:
                    line.setColor(0x66CFCFD6);
                    cv.drawRect(b.left, b.bottom - 1.5f * dp, b.right, b.bottom, line);
                    break;
                default:
                    line.setColor(0x99D2AF5E);          // a brass strip
                    cv.drawRect(b.left, b.bottom - 2 * dp, b.right, b.bottom, line);
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }
}
