package app.eink.files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class FileOpsTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private File write(File dir, String name, int size) throws IOException {
        File f = new File(dir, name);
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(new byte[size]); }
        return f;
    }

    private static String names(List<File> l) {
        StringBuilder b = new StringBuilder();
        for (File f : l) b.append(f.getName()).append(' ');
        return b.toString().trim();
    }

    @Test public void foldersFirstThenByNameOrSize() throws IOException {
        File d = tmp.newFolder("d");
        new File(d, "dir").mkdir();
        write(d, "b.txt", 30);
        write(d, "a.png", 10);
        write(d, ".hidden", 1);
        assertEquals("dir a.png b.txt", names(FileOps.list(d, "name", true, false)));
        assertEquals("dir b.txt a.png", names(FileOps.list(d, "size", false, false)));
        assertEquals(4, FileOps.list(d, "name", true, true).size());
    }

    @Test public void zipRoundTripAndUnsafeArchivesRefused() throws IOException {
        File d = tmp.newFolder("z");
        File zip = new File(d, "t.zip");
        FileOps.zip(Arrays.asList(write(d, "b.txt", 30)), zip);
        assertEquals(30, new File(FileOps.unzip(zip), "b.txt").length());

        File evil = new File(d, "evil.zip");
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(evil))) {
            z.putNextEntry(new ZipEntry("../escaped.txt"));
            z.write(1);
            z.closeEntry();
        }
        assertThrows(IOException.class, () -> FileOps.unzip(evil));
        assertFalse(new File(d.getParentFile(), "escaped.txt").exists());
    }

    @Test public void aFolderCannotBeCopiedIntoItself() throws IOException {
        File d = tmp.newFolder("c");
        assertThrows(IOException.class, () -> FileOps.copy(d, d));
    }
}
