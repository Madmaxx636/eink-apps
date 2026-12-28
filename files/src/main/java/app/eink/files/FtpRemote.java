package app.eink.files;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Plain FTP in passive mode. Nothing is encrypted, which the app says when such a server is added. */
final class FtpRemote extends Remote {
    private final Socket control = new Socket();
    private final BufferedReader in;
    private final OutputStream out;
    private final String host, base;

    FtpRemote(Server s) throws IOException {
        host = s.host;
        try {
            control.connect(new InetSocketAddress(host, s.port > 0 ? s.port : 21), 10000);
            control.setSoTimeout(60000);
            in = new BufferedReader(new InputStreamReader(control.getInputStream(), StandardCharsets.UTF_8));
            out = control.getOutputStream();
            expect(reply(), 220);
            int code = command("USER " + (s.user.isEmpty() ? "anonymous" : s.user)).code;
            if (code == 331) code = command("PASS " + (s.user.isEmpty() ? "anonymous@" : s.password)).code;
            if (code != 230) throw new IOException("The user name or password was not accepted");
            command("OPTS UTF8 ON");
            expect(command("TYPE I"), 200);
            Reply pwd = expect(command("PWD"), 257);
            Matcher m = Pattern.compile("\"(.*)\"").matcher(pwd.text);
            String start = m.find() ? m.group(1) : "/";
            String p = s.path.replaceAll("/+$", "");
            String b = p.startsWith("/") ? p : (start.endsWith("/") ? start : start + "/") + p;
            base = b.length() > 1 ? b.replaceAll("/+$", "") : "/";
        } catch (IOException e) {
            close();
            throw e;
        }
    }

    private static final class Reply {
        int code;
        String text;
    }

    private Reply reply() throws IOException {
        String line = in.readLine();
        if (line == null || line.length() < 3) throw new IOException("The server closed the connection");
        StringBuilder all = new StringBuilder(line);
        if (line.length() > 3 && line.charAt(3) == '-') {            // several lines, ending "123 "
            String end = line.substring(0, 3) + " ";
            do {
                line = in.readLine();
                if (line == null) throw new IOException("The server closed the connection");
                all.append('\n').append(line);
            } while (!line.startsWith(end));
        }
        Reply r = new Reply();
        r.text = all.toString();
        try { r.code = Integer.parseInt(r.text.substring(0, 3)); } catch (NumberFormatException e) { throw new IOException("That is not an FTP server"); }
        return r;
    }

    private Reply command(String c) throws IOException {
        if (c.indexOf('\r') >= 0 || c.indexOf('\n') >= 0) throw new IOException("That name has a line break in it");
        out.write((c + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
        return reply();
    }

    private static Reply expect(Reply r, int... codes) throws IOException {
        for (int c : codes) if (r.code == c) return r;
        throw new IOException("The server said: " + r.text);
    }

    private String at(String path) { return path.isEmpty() ? base : (base.equals("/") ? "/" : base + "/") + path; }

    /** A second connection for the data, always to the same machine whatever address the server suggests. */
    private Socket data() throws IOException {
        Reply r = command("EPSV");
        int port;
        Matcher m = Pattern.compile("\\(\\|\\|\\|(\\d+)\\|\\)").matcher(r.text);
        if (r.code == 229 && m.find()) port = Integer.parseInt(m.group(1));
        else {
            r = expect(command("PASV"), 227);
            m = Pattern.compile("(\\d+),(\\d+),(\\d+),(\\d+),(\\d+),(\\d+)").matcher(r.text);
            if (!m.find()) throw new IOException("The server's reply could not be read");
            port = Integer.parseInt(m.group(5)) * 256 + Integer.parseInt(m.group(6));
        }
        Socket s = new Socket();
        s.connect(new InetSocketAddress(host, port), 10000);
        s.setSoTimeout(60000);
        return s;
    }

    @Override List<Entry> list(String path) throws IOException {
        Reply r;
        List<String> lines = new ArrayList<>();
        boolean machine = true;
        Socket d = data();
        try {
            r = command("MLSD " + at(path));
            if (r.code == 500 || r.code == 502) {          // an old server without MLSD
                d.close();
                machine = false;
                d = data();
                r = command("LIST " + at(path));
            }
            expect(r, 125, 150);
            BufferedReader br = new BufferedReader(new InputStreamReader(d.getInputStream(), StandardCharsets.UTF_8));
            for (String l; (l = br.readLine()) != null; ) lines.add(l);
        } finally {
            d.close();
        }
        expect(reply(), 226, 250);
        List<Entry> found = new ArrayList<>();
        for (String l : lines) {
            Entry e = machine ? parseMlsd(l) : parseList(l);
            if (e != null && !e.name.equals(".") && !e.name.equals("..")) found.add(e);
        }
        return found;
    }

    /** "type=file;size=12; name" */
    static Entry parseMlsd(String line) {
        int sp = line.indexOf(' ');
        if (sp < 0) return null;
        String facts = line.substring(0, sp).toLowerCase(Locale.ROOT);
        if (facts.contains("type=cdir") || facts.contains("type=pdir")) return null;
        long size = 0;
        for (String f : facts.split(";")) if (f.startsWith("size=")) try { size = Long.parseLong(f.substring(5)); } catch (NumberFormatException ignored) {}
        return new Entry(line.substring(sp + 1), facts.contains("type=dir"), size);
    }

    /** The "ls -l" layout most servers without MLSD use. */
    static Entry parseList(String line) {
        Matcher m = Pattern.compile("^([-dl])\\S+\\s+\\d+\\s+\\S+\\s+\\S+\\s+(\\d+)\\s+\\S+\\s+\\d+\\s+[\\d:]+ (.+)$").matcher(line);
        if (!m.find() || m.group(1).equals("l")) return null;
        return new Entry(m.group(3), m.group(1).equals("d"), Long.parseLong(m.group(2)));
    }

    @Override void read(String path, OutputStream to) throws IOException {
        try (Socket d = data()) {
            expect(command("RETR " + at(path)), 125, 150);
            pipe(d.getInputStream(), to);
        }
        expect(reply(), 226, 250);
    }

    @Override void write(String path, InputStream from, long length) throws IOException {
        try (Socket d = data()) {
            expect(command("STOR " + at(path)), 125, 150);
            pipe(from, d.getOutputStream());
        }
        expect(reply(), 226, 250);
    }

    @Override void mkdir(String path) throws IOException { expect(command("MKD " + at(path)), 257, 250); }

    @Override void delete(String path, boolean dir) throws IOException { expect(command((dir ? "RMD " : "DELE ") + at(path)), 250, 200); }

    @Override void rename(String from, String to, boolean dir) throws IOException {
        expect(command("RNFR " + at(from)), 350);
        expect(command("RNTO " + at(to)), 250, 200);
    }

    @Override public void close() {
        try { control.close(); } catch (IOException ignored) {}
    }
}
