package com.localreader.offline;

import android.content.Context;
import android.content.SharedPreferences;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import org.json.JSONException;
import org.json.JSONObject;

/** Android writes these settings to the app-private shared_prefs/book_positions.xml. */
final class BookPositions {
    private final SharedPreferences prefs;

    BookPositions(Context context) {
        prefs = context.getSharedPreferences("book_positions", Context.MODE_PRIVATE);
    }

    static String localKey(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder key = new StringBuilder("local.");
            for (byte b : digest) key.append(Character.forDigit((b & 255) >> 4, 16))
                    .append(Character.forDigit(b & 15, 16));
            return key.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    int local(String key, int length, int fallback) {
        return Math.max(0, Math.min(length, prefs.getInt(key, fallback)));
    }

    void saveLocal(String key, int offset) {
        if (!key.isEmpty()) prefs.edit().putInt(key, offset).apply();
    }

    JSONObject kindle(String id) throws JSONException {
        return new JSONObject(prefs.getString("kindle." + id, "{}"));
    }

    void saveKindle(String id, JSONObject row) {
        String key = "kindle." + id;
        String value = row.toString();
        if (!value.equals(prefs.getString(key, null))) prefs.edit().putString(key, value).apply();
    }
}
