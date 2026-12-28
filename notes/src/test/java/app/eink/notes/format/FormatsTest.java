package app.eink.notes.format;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

public class FormatsTest {
    static Doc sample() {
        Doc d = new Doc();
        Doc.Para h = d.newPara();
        h.heading = 1;
        h.add(new Doc.Run("Title & <more>"));
        Doc.Para p = d.newPara();
        Doc.Run a = new Doc.Run("Bold ");
        a.bold = true;
        p.add(a);
        Doc.Run b = new Doc.Run("big serif");
        b.size = 1.5f;
        b.family = "serif";
        p.add(b);
        Doc.Para l = d.newPara();
        l.list = Doc.UL;
        l.add(new Doc.Run("bullet"));
        Doc.Para n = d.newPara();
        n.list = Doc.OL;
        n.align = Doc.CENTER;
        n.add(new Doc.Run("number"));
        return d;
    }

    private static String shape(Doc d) {
        StringBuilder s = new StringBuilder();
        for (Doc.Para p : d.paras) {
            s.append(p.list).append(p.align).append(p.heading).append(':');
            for (Doc.Run r : p.runs) {
                s.append('[').append(r.text);
                if (p.heading == 0) s.append(r.bold).append(r.size).append(r.family);
                s.append(']');
            }
            s.append('\n');
        }
        return s.toString();
    }

    @Test public void wordFileRoundTrip() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DocxWriter.write(sample(), out);
        assertEquals(shape(sample()), shape(DocxReader.read(new ByteArrayInputStream(out.toByteArray()))));
    }

    @Test public void openDocumentRoundTrip() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        OdtWriter.write(sample(), out);
        assertEquals(shape(sample()), shape(OdtReader.read(new ByteArrayInputStream(out.toByteArray()))));
    }

    private static Doc listsAndTable() {
        Doc d = new Doc();
        Doc.Para a = d.newPara();
        a.list = Doc.TODO;
        a.add(new Doc.Run("milk"));
        Doc.Para b = d.newPara();
        b.list = Doc.DONE;
        b.add(new Doc.Run("eggs"));
        Doc.Para t = d.newPara();
        t.table = new java.util.ArrayList<>();
        t.table.add(java.util.Arrays.asList("Item", "Price & tax"));
        t.table.add(java.util.Arrays.asList("Tea", ""));
        d.newPara().add(new Doc.Run("after"));
        return d;
    }

    private static void assertKept(Doc back) {
        back.checksFromText();
        assertEquals(Doc.TODO, back.paras.get(0).list);
        assertEquals("milk", back.paras.get(0).text());
        assertEquals(Doc.DONE, back.paras.get(1).list);
        assertEquals("[[Item, Price & tax], [Tea, ]]", back.paras.get(2).table.toString());
        assertEquals("after", back.paras.get(3).text());
    }

    @Test public void checklistsAndTablesSurviveFiles() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DocxWriter.write(listsAndTable(), out);
        assertKept(DocxReader.read(new ByteArrayInputStream(out.toByteArray())));
        out.reset();
        OdtWriter.write(listsAndTable(), out);
        assertKept(OdtReader.read(new ByteArrayInputStream(out.toByteArray())));
        assertKept(TxtFormat.read(TxtFormat.write(listsAndTable())));
    }
}
