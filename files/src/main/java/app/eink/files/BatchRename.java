package app.eink.files;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Renaming several files at once. No Android classes, so it can be tested. */
final class BatchRename {
    static final int REPLACE = 0, PREFIX = 1, SUFFIX = 2, NUMBER = 3;

    private BatchRename() {}

    /** The new name for each file. Extensions are left alone, except that "find and replace" sees the whole name. */
    static List<String> names(List<File> files, int how, String a, String b) {
        List<String> out = new ArrayList<>();
        int width = String.valueOf(files.size()).length(), n = 0;
        for (File f : files) {
            String name = f.getName();
            int dot = f.isDirectory() ? -1 : name.lastIndexOf('.');
            String stem = dot > 0 ? name.substring(0, dot) : name, ext = dot > 0 ? name.substring(dot) : "";
            n++;
            switch (how) {
                case REPLACE: out.add(a.isEmpty() ? name : name.replace(a, b)); break;
                case PREFIX: out.add(a + name); break;
                case SUFFIX: out.add(stem + a + ext); break;
                default: out.add((a.isEmpty() ? "" : a + " ") + String.format(java.util.Locale.ROOT, "%0" + Math.max(2, width) + "d", n) + ext);
            }
        }
        return out;
    }

    /** Why these names cannot be used, or null if they can. */
    static String problem(List<File> files, List<String> names) {
        Set<String> targets = new HashSet<>(), moving = new HashSet<>();
        for (File f : files) moving.add(f.getAbsolutePath());
        for (int i = 0; i < files.size(); i++) {
            String name = names.get(i);
            if (name.trim().isEmpty() || name.contains("/") || name.equals(".") || name.equals("..")) return "\"" + name + "\" is not a usable name";
            File to = new File(files.get(i).getParentFile(), name);
            if (!targets.add(to.getAbsolutePath().toLowerCase(java.util.Locale.ROOT))) return "Two files would be called \"" + name + "\"";
            if (to.exists() && !moving.contains(to.getAbsolutePath()) && !to.getName().equalsIgnoreCase(files.get(i).getName()))
                return "\"" + name + "\" is already here";
        }
        return null;
    }

    /** Goes by way of temporary names, so files can swap names between themselves. */
    static void apply(List<File> files, List<String> names) throws IOException {
        String why = problem(files, names);
        if (why != null) throw new IOException(why);
        List<File> temps = new ArrayList<>();
        for (int i = 0; i < files.size(); i++) {
            File t = new File(files.get(i).getParentFile(), ".renaming-" + i + "-" + System.nanoTime());
            if (!files.get(i).renameTo(t)) {
                for (int k = 0; k < temps.size(); k++) temps.get(k).renameTo(files.get(k));
                throw new IOException("Could not rename " + files.get(i).getName());
            }
            temps.add(t);
        }
        for (int i = 0; i < files.size(); i++) {
            if (!temps.get(i).renameTo(new File(files.get(i).getParentFile(), names.get(i)))) {
                temps.get(i).renameTo(files.get(i));
                throw new IOException("Could not rename " + files.get(i).getName());
            }
        }
    }
}
