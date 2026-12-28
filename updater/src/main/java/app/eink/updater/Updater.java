package app.eink.updater;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

import app.eink.core.InkActivity;
import app.eink.core.Ui;

/**
 * Looks at the newest GitHub release once a day when the app is opened, downloads this app's APK if it is newer, checks
 * it against the release's SHA256SUMS, and installs it. Android only accepts it if it is signed with the same key.
 * Nothing about the user is sent: it is a plain download.
 */
final class Updater {
    private static final String RELEASES = "https://api.github.com/repos/Madmaxx636/eink-apps/releases/latest";
    private static final long DAY = 24 * 60 * 60 * 1000L;

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static int started;
    private static Activity front;
    private static boolean busy, asked;

    private Updater() {}

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("updater", Context.MODE_PRIVATE); }

    private static boolean auto(Context c) { return prefs(c).getBoolean("auto", true); }

    private static File apk(Context c) { return new File(c.getCacheDir(), "update.apk"); }

    private static String installed(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "0";
        }
    }

    /** The version that has been downloaded and checked and is waiting to be installed, or null. */
    private static String ready(Context c) {
        String v = prefs(c).getString("ready", null);
        if (v != null && Versions.newer(v, installed(c)) && apk(c).isFile()) return v;
        if (v != null) {                       // installed already, or the file is gone
            prefs(c).edit().remove("ready").apply();
            apk(c).delete();
        }
        return null;
    }

    static void watch(Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityStarted(Activity a) { started++; }

            @Override public void onActivityResumed(Activity a) {
                front = a;
                if (!(a instanceof InkActivity) || !auto(a)) return;
                String v = ready(a);
                if (v != null) {
                    // Where Android will not ask, it is installed on the way out instead.
                    if (!quiet(a) && !asked) offer(a, v);
                } else if (System.currentTimeMillis() - prefs(a).getLong("checked", 0) > DAY) check(a, false);
            }

            @Override public void onActivityStopped(Activity a) {
                started = Math.max(0, started - 1);
                if (started > 0 || a.isChangingConfigurations()) return;
                final Context c = a.getApplicationContext();
                // A moment's grace, then only if the user really has left and nothing is going on.
                main.postDelayed(() -> {
                    if (started == 0 && auto(c) && ready(c) != null && quiet(c) && !inUse(c)) install(c);
                }, 3000);
            }

            @Override public void onActivityPaused(Activity a) { if (front == a) front = null; }
            @Override public void onActivityCreated(Activity a, Bundle b) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            @Override public void onActivityDestroyed(Activity a) {}
        });
    }

    /** A copy still running, or an alarm ringing: restarting the app now would cut it off. */
    private static boolean inUse(Context c) {
        if (InkActivity.working.get() > 0) return true;
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        for (ActivityManager.RunningServiceInfo s : am.getRunningServices(20))          // only ever lists our own
            if (s.foreground && s.service.getPackageName().equals(c.getPackageName())) return true;
        return false;
    }

    /** Android 12 and later install an app's own update without asking, once it has installed it before. */
    private static boolean quiet(Context c) {
        if (Build.VERSION.SDK_INT < 31 || prefs(c).getBoolean("mustAsk", false)) return false;
        try {
            return c.getPackageName().equals(c.getPackageManager().getInstallSourceInfo(c.getPackageName()).getInstallingPackageName());
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private static void offer(Activity a, String v) {
        if (a.isFinishing() || a.isDestroyed()) return;
        asked = true;
        Ui.dialog(a).setTitle("Version " + v + " is ready")
                .setMessage("It has been downloaded and checked. Installing closes the app for a moment; your data stays.")
                .setPositiveButton("Install", (d, w) -> install(a.getApplicationContext()))
                .setNegativeButton("Later", null)
                .show();
    }

    static void install(Context c) {
        File f = apk(c);
        try {
            PackageInstaller pi = c.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(c.getPackageName());
            if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
            int id = pi.createSession(params);
            try (PackageInstaller.Session s = pi.openSession(id)) {
                try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite("app", 0, f.length())) {
                    copy(in, out);
                    s.fsync(out);
                }
                // Android fills in the result, so this one has to be changeable.
                int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, InstallReceiver.class), flags).getIntentSender());
            }
        } catch (IOException | RuntimeException e) {
            say(c, "Could not install the update: " + e.getMessage());
        }
    }

    /** Android wants the user to agree. That can only be asked while the app is on screen. */
    static void confirm(Context c, Intent ask) {
        if (front != null) front.startActivity(ask);
        else prefs(c).edit().putBoolean("mustAsk", true).apply();     // ask next time the app is open
    }

    static void say(Context c, String message) {
        main.post(() -> Toast.makeText(c.getApplicationContext(), message, Toast.LENGTH_LONG).show());
    }

    // ---- looking and downloading ----

    static void check(final Activity a, final boolean told) {
        if (busy) return;
        busy = true;
        final Context c = a.getApplicationContext();
        prefs(c).edit().putLong("checked", System.currentTimeMillis()).apply();
        new Thread(() -> {
            String message;
            String found = null;
            try {
                found = download(c);
                message = found == null ? "This is the newest version" : "Version " + found + " is ready";
            } catch (Exception e) {
                message = "Could not check for updates: " + (e.getMessage() == null ? "no connection" : e.getMessage());
            }
            final String m = message, v = found;
            main.post(() -> {
                busy = false;
                if (v != null && (told || !quiet(c)) && front != null) {
                    asked = false;
                    offer(front, v);
                } else if (told) say(c, m);
            });
        }).start();
    }

    /** Downloads and checks the newer version, returning its number, or null if there is none. */
    private static String download(Context c) throws Exception {
        String url = RELEASES;
        // Test builds can be aimed at a server on the development computer.
        if ((c.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) url = prefs(c).getString("url", RELEASES);
        JSONObject release = new JSONObject(text(url));
        String version = release.getString("tag_name").replaceFirst("^v", "");
        if (!Versions.newer(version, installed(c))) return null;
        if (version.equals(ready(c))) return version;

        String name = label(c.getPackageName()) + "-" + version + "-auto.apk", apkUrl = null, sumsUrl = null;
        JSONArray assets = release.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject x = assets.getJSONObject(i);
            if (x.getString("name").equals(name)) apkUrl = x.getString("browser_download_url");
            if (x.getString("name").equals("SHA256SUMS")) sumsUrl = x.getString("browser_download_url");
        }
        if (apkUrl == null || sumsUrl == null) throw new IOException("the release has no download for this app");
        String want = Versions.sum(text(sumsUrl), name);
        if (want == null) throw new IOException("the release has no checksum for this app");

        File part = new File(c.getCacheDir(), "update.part");
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        HttpURLConnection con = open(apkUrl);
        try (InputStream in = con.getInputStream(); OutputStream out = new FileOutputStream(part)) {
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) {
                sha.update(b, 0, n);
                out.write(b, 0, n);
            }
        } finally {
            con.disconnect();
        }
        StringBuilder got = new StringBuilder();
        for (byte x : sha.digest()) got.append(String.format(java.util.Locale.ROOT, "%02x", x));
        PackageInfo p = c.getPackageManager().getPackageArchiveInfo(part.getPath(), 0);
        if (!got.toString().equals(want) || p == null || !p.packageName.equals(c.getPackageName())) {
            part.delete();
            throw new IOException("the download did not match its checksum");
        }
        if (!part.renameTo(apk(c))) throw new IOException("could not save the download");
        prefs(c).edit().putString("ready", version).apply();
        return version;
    }

    static String label(String pkg) {
        switch (pkg.substring(pkg.lastIndexOf('.') + 1)) {
            case "inkpad": return "InkPad";
            case "weather": return "Weather";
            case "clock": return "Clock";
            case "calculator": return "Calculator";
            case "calendar": return "Calendar";
            default: return "Files";
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "eink-apps-updater");
        if (c.getResponseCode() != 200) {
            int code = c.getResponseCode();
            c.disconnect();
            throw new IOException("the server said " + code);
        }
        return c;
    }

    private static String text(String url) throws IOException {
        HttpURLConnection c = open(url);
        try (InputStream in = c.getInputStream()) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            copy(in, out);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[16384];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
    }

    static List<View> settingsRows(Activity a, Runnable redraw) {
        List<View> rows = new ArrayList<>();
        boolean on = auto(a);
        rows.add(Ui.row(a, "Automatic updates", (on ? "On" : "Off") + ". Looks at github.com once a day when the app is opened.", () -> {
            prefs(a).edit().putBoolean("auto", !auto(a)).apply();
            redraw.run();
        }));
        rows.add(Ui.row(a, "Check for updates now", "You have version " + installed(a), () -> {
            say(a, "Checking…");
            check(a, true);
        }));
        return rows;
    }
}
