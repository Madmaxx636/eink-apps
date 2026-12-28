package app.eink.notes;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import app.eink.core.Display;
import app.eink.core.IconButton;
import app.eink.core.Ui;

/** A table is filled in here, as a grid of boxes, and drawn in the document when done. */
final class TableDialog {
    interface Done { void table(List<List<String>> cells); }

    private TableDialog() {}

    static void show(final Activity a, List<List<String>> start, final Done done) {
        final List<List<EditText>> boxes = new ArrayList<>();
        final LinearLayout grid = new LinearLayout(a);
        grid.setOrientation(LinearLayout.VERTICAL);
        int columns = 1;
        for (List<String> row : start) columns = Math.max(columns, row.size());
        for (List<String> row : start) addRow(a, grid, boxes, columns, row);

        LinearLayout tools = new LinearLayout(a);
        String[] names = {"+ Row", "+ Column", "− Row", "− Column"};
        Runnable[] acts = {
                () -> addRow(a, grid, boxes, boxes.get(0).size(), null),
                () -> {
                    if (boxes.get(0).size() >= 8) return;
                    for (int y = 0; y < boxes.size(); y++) {
                        EditText e = box(a, "");
                        boxes.get(y).add(e);
                        ((LinearLayout) grid.getChildAt(y)).addView(e);
                    }
                },
                () -> {
                    if (boxes.size() < 2) return;
                    boxes.remove(boxes.size() - 1);
                    grid.removeViewAt(grid.getChildCount() - 1);
                },
                () -> {
                    if (boxes.get(0).size() < 2) return;
                    for (int y = 0; y < boxes.size(); y++) {
                        EditText e = boxes.get(y).remove(boxes.get(y).size() - 1);
                        ((LinearLayout) grid.getChildAt(y)).removeView(e);
                    }
                }};
        for (int i = 0; i < names.length; i++) {
            TextView b = Ui.button(a, names[i], acts[i]);
            ((IconButton) b).setNoIcon(true);
            b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Display.sp(a, 12));
            tools.addView(b, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        LinearLayout all = new LinearLayout(a);
        all.setOrientation(LinearLayout.VERTICAL);
        int p = Display.dp(a, 10);
        all.setPadding(p, p, p, 0);
        all.addView(tools);
        HorizontalScrollView across = new HorizontalScrollView(a);
        across.addView(grid);
        ScrollView down = new ScrollView(a);
        down.addView(across);
        all.addView(down);

        AlertDialog d = Ui.dialog(a).setTitle("Table").setView(all).setPositiveButton("Done", (x, w) -> {
            List<List<String>> out = new ArrayList<>();
            for (List<EditText> row : boxes) {
                List<String> r = new ArrayList<>();
                for (EditText e : row) r.add(e.getText().toString());
                out.add(r);
            }
            done.table(out);
        }).setNegativeButton("Cancel", null).create();
        d.show();
    }

    private static void addRow(Activity a, LinearLayout grid, List<List<EditText>> boxes, int columns, List<String> values) {
        if (boxes.size() >= 60) return;
        LinearLayout line = new LinearLayout(a);
        List<EditText> row = new ArrayList<>();
        for (int x = 0; x < columns; x++) {
            EditText e = box(a, values != null && x < values.size() ? values.get(x) : "");
            row.add(e);
            line.addView(e);
        }
        boxes.add(row);
        grid.addView(line);
    }

    private static EditText box(Activity a, String text) {
        EditText e = new EditText(a);
        e.setText(text);
        e.setMinWidth(Display.dp(a, 90));
        e.setMaxWidth(Display.dp(a, 160));
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Display.sp(a, 15));
        return e;
    }
}
