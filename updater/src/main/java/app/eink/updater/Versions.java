package app.eink.updater;

/** Version numbers such as "1.2" or "1.10.1", and the lines of a SHA256SUMS file. */
final class Versions {
    private Versions() {}

    static boolean newer(String candidate, String current) {
        String[] a = candidate.split("\\."), b = current.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = part(a, i), y = part(b, i);
            if (x != y) return x > y;
        }
        return false;
    }

    private static int part(String[] v, int i) {
        try {
            return i < v.length ? Integer.parseInt(v[i].trim()) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The checksum listed for a file, or null. */
    static String sum(String sums, String file) {
        for (String line : sums.split("\n")) {
            String[] w = line.trim().split("\\s+\\*?", 2);
            if (w.length == 2 && w[1].equals(file) && w[0].length() == 64) return w[0].toLowerCase(java.util.Locale.ROOT);
        }
        return null;
    }
}
