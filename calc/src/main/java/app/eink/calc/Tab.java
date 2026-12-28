package app.eink.calc;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import app.eink.core.PagedScroll;

/** One screen of the calculator app. */
abstract class Tab {
    protected final CalcActivity a;

    Tab(CalcActivity a) { this.a = a; }

    abstract View build();

    void onShow() {}

    /**
     * Splits a column: the first `fixed` views (the field being typed in) stay put, and the rest go on pages, so
     * nothing is cut off on e-ink. The typing field must not be on a page: turning or resizing would take the
     * cursor out of it.
     */
    protected View paged(LinearLayout column, int fixed) {
        int side = column.getPaddingLeft();
        List<View> rows = new ArrayList<>();
        while (column.getChildCount() > fixed) {
            View v = column.getChildAt(fixed);
            column.removeViewAt(fixed);
            LinearLayout wrap = new LinearLayout(a);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setPadding(side, 0, side, 0);
            wrap.addView(v, v.getLayoutParams());
            if (v instanceof TextView && !v.isClickable()) wrap.setTag(PagedScroll.KEEP_WITH_NEXT);   // a heading
            rows.add(wrap);
        }
        PagedScroll pages = new PagedScroll(a);
        pages.setRows(rows);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(column, new LinearLayout.LayoutParams(-1, -2));
        root.addView(pages, new LinearLayout.LayoutParams(-1, 0, 1f));
        return root;
    }
}
