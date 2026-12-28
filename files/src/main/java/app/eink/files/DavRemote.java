package app.eink.files;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.xml.parsers.DocumentBuilderFactory;

/**
 * WebDAV, as offered by Nextcloud and many NAS boxes. Speaks HTTP itself because Android's own client refuses the
 * WebDAV methods. One connection per request keeps it simple.
 */
final class DavRemote extends Remote {
    private final Server s;
    private final String base;          // "/remote.php/dav/files/me", already encoded, no trailing slash

    DavRemote(Server server) throws IOException {
        s = server;
        StringBuilder b = new StringBuilder();
        for (String part : s.path.split("/")) if (!part.isEmpty()) b.append('/').append(encode(part));
        base = b.toString();
        list("");           // fails now, not later, if the address or password is wrong
    }

    static String encode(String name) {
        StringBuilder b = new StringBuilder();
        for (byte x : name.getBytes(StandardCharsets.UTF_8)) {
            char c = (char) (x & 0xff);
            if (c < 128 && (Character.isLetterOrDigit(c) || "-_.~".indexOf(c) >= 0)) b.append(c);
            else b.append(String.format(Locale.ROOT, "%%%02X", x & 0xff));
        }
        return b.toString();
    }

    private String url(String path, boolean dir) {
        StringBuilder b = new StringBuilder(base);
        for (String part : path.split("/")) if (!part.isEmpty()) b.append('/').append(encode(part));
        if (dir || b.length() == 0) b.append('/');
        return b.toString();
    }

    private int port() { return s.port > 0 ? s.port : s.https ? 443 : 80; }

    private Socket connect() throws IOException {
        Socket plain = new Socket();
        plain.connect(new InetSocketAddress(s.host, port()), 10000);
        plain.setSoTimeout(60000);
        if (!s.https) return plain;
        SSLSocket tls = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(plain, s.host, port(), true);
        SSLParameters p = tls.getSSLParameters();
        p.setEndpointIdentificationAlgorithm("HTTPS");           // the certificate must be for this host
        tls.setSSLParameters(p);
        tls.startHandshake();
        return tls;
    }

    /** Sends one request. A successful response body goes to `into`; anything else becomes an exception. */
    private void request(String method, String url, String headers, InputStream body, long length, OutputStream into) throws IOException {
        if (headers.contains("\n\n") || s.host.contains("\r") || s.host.contains("\n")) throw new IOException("Bad request");
        try (Socket sock = connect()) {
            OutputStream out = sock.getOutputStream();
            StringBuilder h = new StringBuilder(method).append(' ').append(url).append(" HTTP/1.1\r\nHost: ").append(s.host);
            if (s.port > 0) h.append(':').append(s.port);
            h.append("\r\nUser-Agent: eink-apps-files\r\nConnection: close\r\nContent-Length: ").append(Math.max(0, length)).append("\r\n");
            if (!s.user.isEmpty()) h.append("Authorization: Basic ").append(java.util.Base64.getEncoder()
                    .encodeToString((s.user + ":" + s.password).getBytes(StandardCharsets.UTF_8))).append("\r\n");
            h.append(headers).append("\r\n");
            out.write(h.toString().getBytes(StandardCharsets.UTF_8));
            if (body != null) pipe(body, out);
            out.flush();

            InputStream in = new BufferedInputStream(sock.getInputStream());
            String status;
            int code;
            boolean chunked;
            long size;
            do {
                status = line(in);
                String[] parts = status.split(" ", 3);
                if (parts.length < 2 || !parts[0].startsWith("HTTP/")) throw new IOException("That is not a web server");
                try { code = Integer.parseInt(parts[1]); } catch (NumberFormatException e) { throw new IOException("That is not a web server"); }
                chunked = false;
                size = -1;
                for (String l; !(l = line(in)).isEmpty(); ) {
                    String low = l.toLowerCase(Locale.ROOT);
                    if (low.startsWith("content-length:")) size = Long.parseLong(low.substring(15).trim());
                    if (low.startsWith("transfer-encoding:") && low.contains("chunked")) chunked = true;
                }
            } while (code == 100);
            if (code == 401) throw new IOException("The user name or password was not accepted");
            if (code == 404) throw new IOException("Not found on the server");
            if (code == 412) throw new IOException("Something with that name is already there");
            if (code >= 300 && code < 400) throw new IOException("The server redirected; check the address and folder");
            if (code < 200 || code >= 300) throw new IOException("The server said " + status.substring(status.indexOf(' ') + 1));
            if (into == null || code == 204) return;
            if (chunked) {
                while (true) {
                    String l = line(in).split(";")[0].trim();
                    long n = Long.parseLong(l, 16);
                    if (n == 0) break;
                    copy(in, into, n);
                    line(in);
                }
            } else if (size >= 0) copy(in, into, size);
            else pipe(in, into);
        } catch (NumberFormatException e) {
            throw new IOException("The server's reply could not be read");
        }
    }

    private static void copy(InputStream in, OutputStream out, long n) throws IOException {
        byte[] b = new byte[64 * 1024];
        while (n > 0) {
            int got = in.read(b, 0, (int) Math.min(b.length, n));
            if (got < 0) throw new IOException("The connection was cut off");
            out.write(b, 0, got);
            n -= got;
        }
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        for (int c; (c = in.read()) != '\n'; ) {
            if (c < 0) throw new IOException("The connection was cut off");
            if (c != '\r') b.write(c);
            if (b.size() > 16000) throw new IOException("The server's reply could not be read");
        }
        return new String(b.toByteArray(), StandardCharsets.UTF_8);
    }

    @Override List<Entry> list(String path) throws IOException {
        ByteArrayOutputStream xml = new ByteArrayOutputStream() {
            @Override public synchronized void write(byte[] b, int off, int len) {
                if (size() + len > 8_000_000) throw new IllegalStateException("That folder is too large to list");
                super.write(b, off, len);
            }
        };
        String ask = "<?xml version=\"1.0\"?><propfind xmlns=\"DAV:\"><prop><resourcetype/><getcontentlength/></prop></propfind>";
        byte[] bytes = ask.getBytes(StandardCharsets.UTF_8);
        String url = url(path, true);
        try {
            request("PROPFIND", url, "Depth: 1\r\nContent-Type: application/xml\r\n", new ByteArrayInputStream(bytes), bytes.length, xml);
            return parse(xml.toByteArray(), url);
        } catch (IllegalStateException e) {
            throw new IOException(e.getMessage());
        }
    }

    /** The folder itself is in the answer too; it is the one whose address is the one asked for. */
    static List<Entry> parse(byte[] xml, String asked) throws IOException {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setExpandEntityReferences(false);
            String text = new String(xml, StandardCharsets.UTF_8);
            if (text.contains("<!DOCTYPE")) throw new IOException("The server's reply could not be read");
            NodeList all = f.newDocumentBuilder().parse(new ByteArrayInputStream(xml)).getElementsByTagNameNS("DAV:", "response");
            String self = trim(decode(asked));
            List<Entry> out = new ArrayList<>();
            for (int i = 0; i < all.getLength(); i++) {
                Element r = (Element) all.item(i);
                NodeList href = r.getElementsByTagNameNS("DAV:", "href");
                if (href.getLength() == 0) continue;
                String p = href.item(0).getTextContent().trim();
                int scheme = p.indexOf("://");
                if (scheme >= 0) p = p.substring(Math.max(0, p.indexOf('/', scheme + 3)));
                p = trim(decode(p));
                if (p.equals(self)) continue;
                boolean dir = r.getElementsByTagNameNS("DAV:", "collection").getLength() > 0;
                long size = 0;
                NodeList len = r.getElementsByTagNameNS("DAV:", "getcontentlength");
                if (len.getLength() > 0) try { size = Long.parseLong(len.item(0).getTextContent().trim()); } catch (NumberFormatException ignored) {}
                String name = p.substring(p.lastIndexOf('/') + 1);
                if (!name.isEmpty()) out.add(new Entry(name, dir, size));
            }
            return out;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("The server's reply could not be read");
        }
    }

    private static String trim(String p) { return p.replaceAll("/+$", ""); }

    private static String decode(String p) throws IOException {
        return URLDecoder.decode(p.replace("+", "%2B"), "UTF-8");
    }

    @Override void read(String path, OutputStream out) throws IOException { request("GET", url(path, false), "", null, 0, out); }

    @Override void write(String path, InputStream in, long length) throws IOException {
        request("PUT", url(path, false), "If-None-Match: *\r\n", in, length, null);
    }

    @Override void mkdir(String path) throws IOException { request("MKCOL", url(path, true), "", null, 0, null); }

    @Override void delete(String path, boolean dir) throws IOException { request("DELETE", url(path, dir), "", null, 0, null); }

    @Override void rename(String from, String to, boolean dir) throws IOException {
        String dest = (s.https ? "https://" : "http://") + s.host + (s.port > 0 ? ":" + s.port : "") + url(to, dir);
        request("MOVE", url(from, dir), "Destination: " + dest + "\r\nOverwrite: F\r\n", null, 0, null);
    }

    @Override public void close() {}
}
