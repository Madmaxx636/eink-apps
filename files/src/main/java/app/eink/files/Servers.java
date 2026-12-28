package app.eink.files;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The saved network servers. Passwords are encrypted with a key that stays in the phone's keystore, so a backup of
 * the app's settings does not give them away.
 */
final class Servers {
    private static final String KEY = "eink-files-servers";

    private Servers() {}

    static List<Remote.Server> all(Context c) {
        List<Remote.Server> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(c.getSharedPreferences("servers", Context.MODE_PRIVATE).getString("list", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Remote.Server s = new Remote.Server();
                s.type = o.getString("type");
                s.name = o.optString("name");
                s.host = o.optString("host");
                s.path = o.optString("path");
                s.user = o.optString("user");
                s.password = open(o.optString("pass"));
                s.port = o.optInt("port");
                s.https = o.optBoolean("https", true);
                out.add(s);
            }
        } catch (JSONException ignored) {}
        return out;
    }

    static void save(Context c, List<Remote.Server> list) throws GeneralSecurityException {
        JSONArray a = new JSONArray();
        try {
            for (Remote.Server s : list) a.put(new JSONObject().put("type", s.type).put("name", s.name).put("host", s.host).put("path", s.path)
                    .put("user", s.user).put("pass", seal(s.password)).put("port", s.port).put("https", s.https));
        } catch (JSONException ignored) {}
        c.getSharedPreferences("servers", Context.MODE_PRIVATE).edit().putString("list", a.toString()).apply();
    }

    private static SecretKey key() throws GeneralSecurityException {
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias(KEY)) return (SecretKey) ks.getKey(KEY, null);
        } catch (java.io.IOException e) {
            throw new GeneralSecurityException(e);
        }
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }

    private static String seal(String plain) throws GeneralSecurityException {
        if (plain.isEmpty()) return "";
        Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
        x.init(Cipher.ENCRYPT_MODE, key());
        byte[] iv = x.getIV(), sealed = x.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(sealed, Base64.NO_WRAP);
    }

    private static String open(String sealed) {
        int i = sealed.indexOf(':');
        if (i < 0) return "";
        try {
            Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
            x.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(sealed.substring(0, i), Base64.NO_WRAP)));
            return new String(x.doFinal(Base64.decode(sealed.substring(i + 1), Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            return "";              // restored onto another phone: the password has to be typed again
        }
    }
}
