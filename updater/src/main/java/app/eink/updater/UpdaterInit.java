package app.eink.updater;

import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;

import app.eink.core.SettingsActivity;

/** Starts the updater as the app starts, so no app code has to know whether this build has one. */
public class UpdaterInit extends ContentProvider {
    @Override public boolean onCreate() {
        Updater.watch((Application) getContext().getApplicationContext());
        SettingsActivity.extra = Updater::settingsRows;
        return true;
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
