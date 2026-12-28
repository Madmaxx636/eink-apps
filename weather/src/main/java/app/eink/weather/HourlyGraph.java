package app.eink.weather;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import app.eink.core.Display;

/** The next 24 hours at a glance: temperature as a line, chance of rain as bars underneath. */
final class HourlyGraph extends View {
    private final double[] temp, rain;
    private final String[] hours;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    HourlyGraph(Context c, double[] temp, double[] rain, String[] hours) {
        super(c);
        this.temp = temp;
        this.rain = rain;
        this.hours = hours;
        setContentDescription("Graph of temperature and chance of rain for the next " + hours.length + " hours");
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Display.dp(getContext(), 170));
    }

    @Override protected void onDraw(Canvas c) {
        Context x = getContext();
        int n = hours.length;
        if (n < 2) return;
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (double t : temp) if (!Double.isNaN(t)) { lo = Math.min(lo, t); hi = Math.max(hi, t); }
        if (hi < lo) return;
        if (hi - lo < 4) { hi += 2; lo -= 2; }

        float text = Display.dp(x, 11), side = Display.dp(x, 16), step = (getWidth() - 2 * side) / (n - 1);
        float top = Display.dp(x, 20), lineEnd = Display.dp(x, 100), barTop = Display.dp(x, 112), barEnd = getHeight() - Display.dp(x, 20);
        paint.setTextSize(text);
        paint.setTextAlign(Paint.Align.CENTER);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Display.dim(x));
        for (int i = 0; i < n; i++) {
            if (Double.isNaN(rain[i]) || rain[i] <= 0) continue;
            float h = (float) (rain[i] / 100 * (barEnd - barTop));
            c.drawRect(side + i * step - step * 0.3f, barEnd - h, side + i * step + step * 0.3f, barEnd, paint);
        }
        paint.setStrokeWidth(Display.dp(x, 1));
        c.drawLine(side, barEnd, getWidth() - side, barEnd, paint);

        Path line = new Path();
        boolean started = false;
        for (int i = 0; i < n; i++) {
            if (Double.isNaN(temp[i])) continue;
            float px = side + i * step, py = (float) (lineEnd - (temp[i] - lo) / (hi - lo) * (lineEnd - top));
            if (started) line.lineTo(px, py); else line.moveTo(px, py);
            started = true;
        }
        paint.setColor(Display.fg(x));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Display.dp(x, 2));
        c.drawPath(line, paint);
        paint.setStyle(Paint.Style.FILL);

        int every = n > 16 ? 4 : 3;
        for (int i = 0; i < n; i += every) {
            float px = side + i * step;
            if (!Double.isNaN(temp[i])) {
                float py = (float) (lineEnd - (temp[i] - lo) / (hi - lo) * (lineEnd - top));
                paint.setColor(Display.fg(x));
                c.drawCircle(px, py, Display.dp(x, 3), paint);
                c.drawText(Math.round(temp[i]) + "°", px, py - Display.dp(x, 7), paint);
            }
            paint.setColor(Display.dim(x));
            c.drawText(hours[i], px, getHeight() - Display.dp(x, 6), paint);
            if (!Double.isNaN(rain[i]) && rain[i] >= 10) c.drawText(Math.round(rain[i]) + "%", px, barTop - Display.dp(x, 2), paint);
        }
    }
}
