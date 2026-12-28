package app.eink.notes.format;

/** Plain text in and out. Lists keep their markers so nothing is lost. */
public final class TxtFormat {
    private TxtFormat() {}

    public static String write(Doc d) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (int i = 0; i < d.paras.size(); i++) {
            Doc.Para p = d.paras.get(i);
            if (i > 0) b.append('\n');
            if (Doc.OL.equals(p.list)) b.append(++n).append(". "); else n = 0;
            if (Doc.UL.equals(p.list)) b.append("• ");
            if (Doc.TODO.equals(p.list)) b.append("[ ] ");
            if (Doc.DONE.equals(p.list)) b.append("[x] ");
            if (p.table != null) {
                for (int y = 0; y < p.table.size(); y++) {
                    if (y > 0) b.append('\n');
                    b.append('|');
                    for (String cell : p.table.get(y)) b.append(' ').append(cell.replace('\n', ' ').replace('|', '/')).append(" |");
                }
                continue;
            }
            b.append(p.text());
        }
        return b.toString();
    }

    public static Doc read(String text) {
        Doc d = new Doc();
        Doc.Para table = null;
        for (String line : text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1)) {
            String t = line.trim();
            if (t.length() > 2 && t.startsWith("|") && t.endsWith("|")) {          // | a | b | is a table row
                if (table == null) {
                    table = d.newPara();
                    table.table = new java.util.ArrayList<>();
                }
                if (t.matches("[|:\\- ]+")) continue;                               // Markdown's line under the headings
                java.util.List<String> row = new java.util.ArrayList<>();
                for (String cell : t.substring(1, t.length() - 1).split("\\|", -1)) row.add(cell.trim());
                table.table.add(row);
                continue;
            }
            table = null;
            Doc.Para p = d.newPara();
            p.add(new Doc.Run(line));
        }
        return d;
    }
}
