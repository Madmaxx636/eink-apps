package app.eink.notes;

import android.content.Context;
import android.widget.EditText;

/** An EditText that tells the screen when the cursor or selection moves, so the toolbar can follow it. */
final class RichEdit extends EditText {
    interface Listener { void onSelection(int a, int b); }

    private Listener listener;

    RichEdit(Context c) { super(c); }

    private android.graphics.Paint rule;

    /** Draws a ruled line under every line of writing, and on down the empty page, like a legal pad. */
    void setRuled(int color) {
        rule = new android.graphics.Paint();
        rule.setColor(color);
        rule.setStrokeWidth(Math.max(1, getResources().getDisplayMetrics().density));
    }

    @Override protected void onDraw(android.graphics.Canvas cv) {
        if (rule != null && getLayout() != null) {
            int bottom = getScrollY() + getHeight(), y = 0;
            for (int i = 0; i < getLineCount(); i++) {
                y = getLayout().getLineBaseline(i) + getTotalPaddingTop() + Math.round(3 * getResources().getDisplayMetrics().density);
                if (y >= getScrollY() && y <= bottom) cv.drawLine(getScrollX(), y, getScrollX() + getWidth(), y, rule);
            }
            int step = Math.max(8, Math.round(getLineHeight()));
            for (y += step; y <= bottom; y += step) cv.drawLine(getScrollX(), y, getScrollX() + getWidth(), y, rule);
        }
        super.onDraw(cv);
    }

    void setSelectionListener(Listener l) { listener = l; }

    @Override protected void onSelectionChanged(int a, int b) {
        super.onSelectionChanged(a, b);
        if (listener != null) listener.onSelection(a, b);
    }
}
