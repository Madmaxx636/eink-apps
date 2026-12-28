package app.eink.files;

import com.hierynomus.msdtyp.AccessMask;
import com.hierynomus.msfscc.FileAttributes;
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation;
import com.hierynomus.mssmb2.SMB2CreateDisposition;
import com.hierynomus.mssmb2.SMB2CreateOptions;
import com.hierynomus.mssmb2.SMB2ShareAccess;
import com.hierynomus.security.bc.BCSecurityProvider;
import com.hierynomus.smbj.SMBClient;
import com.hierynomus.smbj.SmbConfig;
import com.hierynomus.smbj.auth.AuthenticationContext;
import com.hierynomus.smbj.share.DiskEntry;
import com.hierynomus.smbj.share.DiskShare;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Windows and Samba shares (SMB 2 and 3), using the smbj library. */
final class SmbRemote extends Remote {
    private final SMBClient client;
    private final DiskShare share;
    private final String base;          // folder inside the share, with backslashes

    SmbRemote(Server s) throws IOException {
        String path = s.path.replace('\\', '/').replaceAll("^/+|/+$", "");
        if (path.isEmpty()) throw new IOException("Enter the name of the shared folder");
        int slash = path.indexOf('/');
        base = slash < 0 ? "" : path.substring(slash + 1).replace('/', '\\');
        client = new SMBClient(SmbConfig.builder().withSecurityProvider(new BCSecurityProvider())
                .withTimeout(30, TimeUnit.SECONDS).withSoTimeout(60, TimeUnit.SECONDS).build());
        try {
            String user = s.user, domain = null;
            int at = user.indexOf('\\');
            if (at > 0) { domain = user.substring(0, at); user = user.substring(at + 1); }
            AuthenticationContext who = s.user.isEmpty() ? AuthenticationContext.guest() : new AuthenticationContext(user, s.password.toCharArray(), domain);
            share = (DiskShare) client.connect(s.host, s.port > 0 ? s.port : 445).authenticate(who)
                    .connectShare(slash < 0 ? path : path.substring(0, slash));
        } catch (IOException | RuntimeException e) {
            client.close();
            throw wrap(e);
        }
    }

    private static IOException wrap(Exception e) {
        String m = String.valueOf(e.getMessage());
        if (m.contains("STATUS_LOGON_FAILURE")) return new IOException("The user name or password was not accepted");
        if (m.contains("STATUS_BAD_NETWORK_NAME")) return new IOException("There is no shared folder of that name");
        if (m.contains("STATUS_ACCESS_DENIED")) return new IOException("The server does not allow that");
        return new IOException(m, e);
    }

    private String at(String path) {
        String p = path.replace('/', '\\');
        return base.isEmpty() ? p : p.isEmpty() ? base : base + "\\" + p;
    }

    @Override List<Entry> list(String path) throws IOException {
        try {
            List<Entry> out = new ArrayList<>();
            for (FileIdBothDirectoryInformation f : share.list(at(path))) {
                String n = f.getFileName();
                if (n.equals(".") || n.equals("..")) continue;
                out.add(new Entry(n, (f.getFileAttributes() & FileAttributes.FILE_ATTRIBUTE_DIRECTORY.getValue()) != 0, f.getEndOfFile()));
            }
            return out;
        } catch (RuntimeException e) {
            throw wrap(e);
        }
    }

    private com.hierynomus.smbj.share.File open(String path, boolean writing) {
        return share.openFile(at(path), EnumSet.of(writing ? AccessMask.GENERIC_WRITE : AccessMask.GENERIC_READ), null, SMB2ShareAccess.ALL,
                writing ? SMB2CreateDisposition.FILE_CREATE : SMB2CreateDisposition.FILE_OPEN, null);
    }

    @Override void read(String path, OutputStream out) throws IOException {
        try (com.hierynomus.smbj.share.File f = open(path, false); InputStream in = f.getInputStream()) {
            pipe(in, out);
        } catch (RuntimeException e) {
            throw wrap(e);
        }
    }

    @Override void write(String path, InputStream in, long length) throws IOException {
        try (com.hierynomus.smbj.share.File f = open(path, true); OutputStream out = f.getOutputStream()) {
            pipe(in, out);
        } catch (RuntimeException e) {
            throw wrap(e);
        }
    }

    @Override void mkdir(String path) throws IOException {
        try { share.mkdir(at(path)); } catch (RuntimeException e) { throw wrap(e); }
    }

    @Override void delete(String path, boolean dir) throws IOException {
        try {
            if (dir) share.rmdir(at(path), false); else share.rm(at(path));
        } catch (RuntimeException e) {
            throw wrap(e);
        }
    }

    @Override void rename(String from, String to, boolean dir) throws IOException {
        try (DiskEntry e = share.open(at(from), EnumSet.of(AccessMask.DELETE, AccessMask.GENERIC_READ), null, SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN, dir ? EnumSet.of(SMB2CreateOptions.FILE_DIRECTORY_FILE) : null)) {
            e.rename(at(to), false);
        } catch (RuntimeException e) {
            throw wrap(e);
        }
    }

    @Override public void close() {
        try { client.close(); } catch (RuntimeException ignored) {}
    }
}
