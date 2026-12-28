package app.eink.files;

import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/** A folder tree on another machine. Paths are relative to the server's starting folder, with "/" between names. */
abstract class Remote implements Closeable {
    static final String SMB = "smb", FTP = "ftp", DAV = "dav";

    static final class Server {
        String type = SMB, name = "", host = "", path = "", user = "", password = "";
        int port;                   // 0 for the usual one
        boolean https = true;       // WebDAV only

        /** Whether the password and files cross the network unencrypted. */
        boolean plain() { return type.equals(FTP) || (type.equals(DAV) && !https); }
    }

    static final class Entry {
        final String name;
        final boolean dir;
        final long size;

        Entry(String name, boolean dir, long size) { this.name = name; this.dir = dir; this.size = size; }
    }

    static Remote open(Server s) throws IOException {
        if (s.type.equals(FTP)) return new FtpRemote(s);
        if (s.type.equals(DAV)) return new DavRemote(s);
        return new SmbRemote(s);
    }

    static String join(String dir, String name) { return dir.isEmpty() ? name : dir + "/" + name; }

    /** A name from a server is only used as a file name here if it cannot climb out of the folder it goes in. */
    static boolean safeName(String n) { return !n.isEmpty() && !n.equals(".") && !n.equals("..") && !n.contains("/") && !n.contains("\\") && n.indexOf(0) < 0; }

    abstract List<Entry> list(String path) throws IOException;
    abstract void read(String path, OutputStream out) throws IOException;
    abstract void write(String path, InputStream in, long length) throws IOException;
    abstract void mkdir(String path) throws IOException;
    abstract void delete(String path, boolean dir) throws IOException;      // a folder must be empty
    abstract void rename(String from, String to, boolean dir) throws IOException;
    @Override public abstract void close();

    /** Copies a file or a whole folder from the server into a folder here, never over an existing file. */
    File download(String path, Entry e, File into) throws IOException {
        if (!safeName(e.name)) throw new IOException("The server sent a file name that cannot be used");
        File to = FileOps.freeName(into, e.name);
        if (e.dir) {
            if (!to.mkdirs()) throw new IOException("Could not create " + to.getName());
            for (Entry kid : list(path)) download(join(path, kid.name), kid, to);
        } else {
            File part = new File(into, "." + to.getName() + ".part");
            try (OutputStream out = new FileOutputStream(part)) {
                read(path, out);
            } catch (IOException x) {
                part.delete();
                throw x;
            }
            if (!part.renameTo(to)) throw new IOException("Could not save " + to.getName());
        }
        return to;
    }

    /** Copies a file or folder from here into a folder on the server. Refuses to replace anything there. */
    void upload(File f, String dir) throws IOException {
        for (Entry e : list(dir)) if (e.name.equalsIgnoreCase(f.getName())) throw new IOException("\"" + f.getName() + "\" is already on the server");
        send(f, join(dir, f.getName()));
    }

    private void send(File f, String to) throws IOException {
        if (f.isDirectory()) {
            mkdir(to);
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) if (!FileOps.isLink(k)) send(k, join(to, k.getName()));
        } else try (InputStream in = new FileInputStream(f)) {
            write(to, in, f.length());
        }
    }

    void deleteAll(String path, boolean dir) throws IOException {
        if (dir) for (Entry e : list(path)) if (safeName(e.name)) deleteAll(join(path, e.name), e.dir);
        delete(path, dir);
    }

    static void pipe(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[64 * 1024];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        out.flush();
    }
}
