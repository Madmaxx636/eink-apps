package app.eink.files;

import app.eink.core.InkActivity;

/** A screen behind the app's PIN: if the app has been away a while, it closes so that the PIN is asked for again. */
public abstract class Guarded extends InkActivity {
    @Override protected void onResume() {
        super.onResume();
        if (FilesPrefs.hasPin(this) && System.currentTimeMillis() - FilesActivity.lastActive > 30000) finish();
    }

    @Override protected void onPause() {
        if (!isFinishing() || System.currentTimeMillis() - FilesActivity.lastActive <= 30000) FilesActivity.lastActive = System.currentTimeMillis();
        super.onPause();
    }
}
