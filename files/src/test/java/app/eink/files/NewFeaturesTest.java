package app.eink.files;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

public class NewFeaturesTest {
    private static File file(File dir, String name, String text) throws IOException {
        File f = new File(dir, name);
        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return f;
    }

    private static String read(File f) throws IOException { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    @Test public void trashKeepsAndRestoresWithoutOverwriting() throws Exception {
        File volume = Files.createTempDirectory("vol").toFile(), dir = new File(volume, "docs");
        assertTrue(dir.mkdir());
        File a = file(dir, "a.txt", "one");
        Trash.put(a, volume);
        assertFalse(a.exists());
        List<Trash.Item> in = Trash.list(volume);
        assertEquals(1, in.size());
        assertEquals(a.getAbsolutePath(), in.get(0).original);
        assertTrue(Trash.inTrash(in.get(0).file));
        file(dir, "a.txt", "two");                                  // the name has been taken again meanwhile
        File back = Trash.restore(in.get(0));
        assertEquals("a (1).txt", back.getName());
        assertEquals("one", read(back));
        assertEquals("two", read(a));
        assertTrue(Trash.list(volume).isEmpty());

        Trash.put(dir, volume);
        Trash.purgeOlderThan(volume, 60000);
        assertEquals(1, Trash.list(volume).size());
        Trash.purge(Trash.list(volume).get(0));
        assertTrue(Trash.list(volume).isEmpty());
    }

    @Test public void batchRename() throws Exception {
        File d = Files.createTempDirectory("ren").toFile();
        List<File> two = Arrays.asList(file(d, "IMG_1.jpg", "1"), file(d, "IMG_2.jpg", "2"));
        assertEquals("[Trip 01.jpg, Trip 02.jpg]", BatchRename.names(two, BatchRename.NUMBER, "Trip", "").toString());
        assertEquals("[IMG_1 old.jpg, IMG_2 old.jpg]", BatchRename.names(two, BatchRename.SUFFIX, " old", "").toString());
        assertNotNull(BatchRename.problem(two, Arrays.asList("x", "x")));
        file(d, "taken", "");
        assertNotNull(BatchRename.problem(two, Arrays.asList("taken", "y")));
        BatchRename.apply(two, Arrays.asList("IMG_2.jpg", "IMG_1.jpg"));      // swapping names
        assertEquals("2", read(new File(d, "IMG_1.jpg")));
        assertEquals("1", read(new File(d, "IMG_2.jpg")));
    }

    @Test public void readingServerListings() throws Exception {
        assertEquals("a b.txt", FtpRemote.parseMlsd("type=file;size=12;modify=20260101000000; a b.txt").name);
        assertTrue(FtpRemote.parseMlsd("type=dir; sub").dir);
        assertNull(FtpRemote.parseMlsd("type=cdir; ."));
        Remote.Entry e = FtpRemote.parseList("-rw-r--r--   1 me  staff      4096 Jan  5 09:30 notes of mine.txt");
        assertEquals("notes of mine.txt", e.name);
        assertEquals(4096, e.size);
        String xml = "<d:multistatus xmlns:d=\"DAV:\">"
                + "<d:response><d:href>/dav/My%20Files/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>"
                + "<d:response><d:href>https://nas/dav/My%20Files/a%2Bb+c.txt</d:href><d:propstat><d:prop><d:resourcetype/><d:getcontentlength>7</d:getcontentlength></d:prop></d:propstat></d:response>"
                + "</d:multistatus>";
        List<Remote.Entry> l = DavRemote.parse(xml.getBytes(StandardCharsets.UTF_8), "/dav/My%20Files/");
        assertEquals(1, l.size());
        assertEquals("a+b+c.txt", l.get(0).name);
        assertEquals(7, l.get(0).size);
        assertFalse(Remote.safeName(".."));
        assertFalse(Remote.safeName("a/b"));
    }
}
