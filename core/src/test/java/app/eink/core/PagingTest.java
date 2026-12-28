package app.eink.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;
import java.util.Random;

public class PagingTest {
    private static final int SPACER = 12;

    @Test public void everyRowShownOnceAndNoPageOverflows() {
        Random r = new Random(7);
        for (int t = 0; t < 5000; t++) {
            int n = r.nextInt(60), h = 200 + r.nextInt(900);
            int[] rows = new int[n];
            boolean[] keep = new boolean[n];
            for (int i = 0; i < n; i++) {
                rows[i] = r.nextInt(100) < 45 ? 1 + r.nextInt(3) : 40 + r.nextInt(220);
                keep[i] = rows[i] > SPACER && r.nextInt(8) == 0;
            }
            int next = 0;
            for (Paging.Page p : Paging.plan(rows, keep, h, SPACER)) {
                assertTrue(p.from < p.to);
                int real = 0;
                for (int i = p.from; i < p.to; i++) if (rows[i] > SPACER) real++;
                assertTrue("overflow", Paging.used(rows, p) <= h || real == 1);
                for (int i = p.from; i < p.to; i++) {
                    if (rows[i] <= SPACER) continue;
                    while (rows[next] <= SPACER) next++;
                    assertEquals("row skipped or repeated", next, i);
                    next++;
                }
            }
            while (next < n && rows[next] <= SPACER) next++;
            assertEquals("rows left over", n, next);
        }
    }

    @Test public void headingMovesToThePageWithItsRows() {
        int[] rows = {100, 100, 40, 100};                    // row 2 is a heading
        boolean[] keep = {false, false, true, false};
        List<Paging.Page> pages = Paging.plan(rows, keep, 250, SPACER);
        assertEquals(2, pages.size());
        assertEquals(2, pages.get(0).to);
        assertEquals(2, pages.get(1).from);
    }

    @Test public void aLoneDividerNeverMakesAPage() {
        assertEquals(1, Paging.plan(new int[]{100, 2}, 100, SPACER).size());
        assertEquals(0, Paging.plan(new int[]{2, 2}, 100, SPACER).size());
    }
}
