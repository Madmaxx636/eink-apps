package app.eink.notes;

import static org.junit.Assert.assertEquals;

import android.text.SpannableStringBuilder;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import app.eink.notes.format.Doc;

/** Loading a document into the editor and saving it again must change nothing. Needs a device or emulator. */
@RunWith(AndroidJUnit4.class)
public class SpansTest {
    private static Doc.Run run(String text, boolean bold, boolean italic, float size) {
        Doc.Run r = new Doc.Run(text);
        r.bold = bold;
        r.italic = italic;
        r.size = size;
        return r;
    }

    @Test public void formattingDoesNotSpreadWhenReopened() {
        Doc d = new Doc();
        Doc.Para a = d.newPara();
        a.add(run("plain ", false, false, 1f));
        a.add(run("bold", true, false, 1f));
        a.add(run(" then ", false, false, 1f));
        a.add(run("big italic", false, true, 1.5f));
        a.add(run(" end", false, false, 1f));
        Doc.Para h = d.newPara();
        h.heading = 2;
        h.add(run("Heading", false, false, 1f));
        Doc.Para l = d.newPara();
        l.list = Doc.UL;
        l.add(run("item", true, false, 1f));
        d.newPara().add(run("after the list", false, false, 1f));

        Doc back = d;
        for (int i = 0; i < 3; i++) back = Spans.toDoc(new SpannableStringBuilder(Spans.toEditable(back, 40, 400)));
        assertEquals(DocJson.write(d), DocJson.write(back));
    }

    @Test public void checklistsAndTablesSurviveTheEditor() {
        Doc d = new Doc();
        Doc.Para a = d.newPara();
        a.list = Doc.DONE;
        a.add(run("done", false, false, 1f));
        Doc.Para t = d.newPara();
        t.table = new java.util.ArrayList<>();
        t.table.add(java.util.Arrays.asList("a", "b"));
        d.newPara().add(run("below", false, false, 1f));
        Doc back = d;
        for (int i = 0; i < 3; i++) back = Spans.toDoc(new SpannableStringBuilder(Spans.toEditable(back, 40, 400)));
        assertEquals(DocJson.write(d), DocJson.write(back));
    }
}
