package app.eink.files;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Deleted files wait in a hidden folder at the top of the same storage, so putting one there is instant. Each sits in
 * its own numbered folder, with a small note beside it saying where it came from. No Android classes, so it can be tested.
 */
final class Trash {
    static final String DIR = ".eink-trash";

    static final class Item {
        File file;              // where it is now
        String original;        // where it was
        long when;
    }

    private Trash() {}

    static boolean inTrash(File f) {
        String p = f.getAbsolutePath() + "/";
        return p.contains("/" + DIR + "/");
    }

    static void put(File f, File volume) throws IOException {
        File dir = new File(volume, DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Could not make the trash folder");
        File nomedia = new File(dir, ".nomedia");                 // keeps trashed photos out of the gallery
        if (!nomedia.exists()) nomedia.createNewFile();
        long now = System.currentTimeMillis();
        File slot = new File(dir, String.valueOf(now));
        for (int i = 1; slot.exists(); i++) slot = new File(dir, now + "-" + i);
        if (!slot.mkdir()) throw new IOException("Could not use the trash folder");
        String from = f.getAbsolutePath();
        Files.write(new File(dir, slot.getName() + ".from").toPath(), from.getBytes(StandardCharsets.UTF_8));
        if (!f.renameTo(new File(slot, f.getName()))) FileOps.move(f, slot);
    }

    /** Newest first. */
    static List<Item> list(File volume) {
        List<Item> out = new ArrayList<>();
        File[] slots = new File(volume, DIR).listFiles(File::isDirectory);
        if (slots == null) return out;
        for (File slot : slots) {
            File[] in = slot.listFiles();
            if (in == null || in.length == 0) continue;
            Item it = new Item();
            it.file = in[0];
            try {
                it.original = new String(Files.readAllBytes(new File(slot.getParentFile(), slot.getName() + ".from").toPath()), StandardCharsets.UTF_8);
            } catch (IOException e) {
                it.original = new File(volume, in[0].getName()).getAbsolutePath();
            }
            try {
                it.when = Long.parseLong(slot.getName().split("-")[0]);
            } catch (NumberFormatException e) {
                it.when = slot.lastModified();
            }
            out.add(it);
        }
        java.util.Collections.sort(out, (a, b) -> Long.compare(b.when, a.when));
        return out;
    }

    /** Puts it back where it was. If something else has that name now, it gets a numbered name beside it. */
    static File restore(Item it) throws IOException {
        File was = new File(it.original), parent = was.getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("Could not recreate " + parent);
        File to = was.exists() ? FileOps.freeName(parent, was.getName()) : was;
        if (!it.file.renameTo(to)) throw new IOException("Could not put " + was.getName() + " back");
        forget(it);
        return to;
    }

    /** Deletes one item for good. */
    static void purge(Item it) throws IOException {
        FileOps.delete(it.file);
        forget(it);
    }

    private static void forget(Item it) {
        File slot = it.file.getParentFile();
        new File(slot.getParentFile(), slot.getName() + ".from").delete();
        slot.delete();
    }

    static void purgeOlderThan(File volume, long age) throws IOException {
        for (Item it : list(volume)) if (System.currentTimeMillis() - it.when > age) purge(it);
    }
}
