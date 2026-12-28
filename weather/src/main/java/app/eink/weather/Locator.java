package app.eink.weather;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/**
 * The phone's position, straight from Android's own location service (no Google services needed). It is only
 * read while the Weather screen is open, and rounded to about a kilometre before it leaves the phone.
 */
final class Locator implements LocationListener {
    interface Result { void found(Location l); }

    private final Context context;
    private final LocationManager manager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Result result;

    Locator(Context c) {
        context = c.getApplicationContext();
        manager = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
    }

    static boolean granted(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    /** True if location is switched on in the phone's settings. */
    boolean enabled() {
        if (manager == null) return false;
        for (String p : manager.getProviders(true)) if (!p.equals(LocationManager.PASSIVE_PROVIDER)) return true;
        return false;
    }

    /** The newest position any app has had recently, or null. */
    @SuppressWarnings("MissingPermission")
    Location lastKnown() {
        if (manager == null || !granted(context)) return null;
        Location best = null;
        for (String p : manager.getProviders(true)) {
            try {
                Location l = manager.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            } catch (SecurityException ignored) {
                // approximate-only permission does not cover every provider
            }
        }
        return best;
    }

    /** Listens for positions until stop(). A move of less than a kilometre is not reported twice. */
    @SuppressWarnings("MissingPermission")
    void start(Result r) {
        stop();
        if (manager == null || !granted(context)) return;
        result = r;
        for (String p : manager.getProviders(true)) {
            if (p.equals(LocationManager.PASSIVE_PROVIDER)) continue;
            try { manager.requestLocationUpdates(p, 60000L, 1000f, this, Looper.getMainLooper()); }
            catch (SecurityException | IllegalArgumentException ignored) {}
        }
    }

    void stop() {
        result = null;
        handler.removeCallbacksAndMessages(null);
        if (manager != null) manager.removeUpdates(this);
    }

    @Override public void onLocationChanged(Location l) { if (result != null) result.found(l); }
    // Android 10 and older call these; without them they would crash.
    @Override public void onStatusChanged(String p, int s, Bundle b) {}
    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) {}

    static double round(double d) { return Math.round(d * 100) / 100.0; }

    /**
     * The town at a position: first Android's own lookup, then OpenStreetMap's if the phone has none (common on
     * phones without Google services). Slow: call from a background thread. Never fails; at worst the name is
     * "My location".
     */
    static Api.Place describe(Context c, double lat, double lon, boolean allowOnline) {
        double la = round(lat), lo = round(lon);
        if (Geocoder.isPresent()) {
            try {
                @SuppressWarnings("deprecation")
                List<Address> list = new Geocoder(c, Locale.getDefault()).getFromLocation(la, lo, 1);
                if (list != null && !list.isEmpty()) {
                    Address a = list.get(0);
                    String town = first(a.getLocality(), a.getSubAdminArea(), a.getAdminArea());
                    if (town != null) return new Api.Place(town, a.getAdminArea(), a.getCountryName(), a.getCountryCode(), la, lo);
                }
            } catch (Exception ignored) {}
        }
        if (allowOnline) {
            try {
                JSONObject o = new JSONObject(Api.reverse(la, lo));
                JSONObject a = o.getJSONObject("address");
                String town = first(a.optString("city"), a.optString("town"), a.optString("village"), a.optString("municipality"), a.optString("county"));
                if (town != null) {
                    return new Api.Place(town, a.optString("state"), a.optString("country"),
                            a.optString("country_code").toUpperCase(Locale.ROOT), la, lo);
                }
            } catch (Exception ignored) {}
        }
        return new Api.Place("My location", "", "", "", la, lo);
    }

    private static String first(String... s) {
        for (String x : s) if (x != null && !x.isEmpty()) return x;
        return null;
    }
}
