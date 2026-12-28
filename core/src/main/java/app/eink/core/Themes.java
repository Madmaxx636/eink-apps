package app.eink.core;

import android.content.Context;

/** The looks offered in Settings and on first launch. Each is a screen type plus, on normal screens, its colors. */
final class Themes {
    static final String[] NAMES = {
            "White",
            "Black",
            "Natural: looks like the real thing",
            "Follow the system: white or black",
            "E-ink: pages, no animation",
            "E-ink, inverted: white on black"};
    private static final String[] MODE = {"normal", "normal", "normal", "normal", "eink", "eink"};
    private static final String[] COLORS = {"light", "dark", "natural", "system", "light", "dark"};

    private Themes() {}

    /** Which of NAMES is in use now. */
    static int current(Context c) {
        boolean eink = Display.isEink(c);
        if (eink) return Display.isDark(c) ? 5 : 4;
        String t = InkPrefs.getStr(c, InkPrefs.THEME, "system");
        for (int i = 0; i < 4; i++) if (COLORS[i].equals(t)) return i;
        return 3;
    }

    static void apply(Context c, int i) {
        InkPrefs.put(c, InkPrefs.MODE, MODE[i]);
        InkPrefs.put(c, InkPrefs.THEME, COLORS[i]);
    }
}
