package com.localreader.offline;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.net.Uri;
import android.webkit.WebView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Comparator;

// A device-local shelf. Only book identifiers, display metadata and position labels are persisted.
final class KindleShelf {
    private static final String LIBRARY = "https://read.amazon.com/";
    private final Activity activity;
    private final WebView web;
    private final TextView heading;
    private final String script;
    private final SharedPreferences prefs;
    private boolean active;
    private int epoch;
    private String currentId = "";
    private String resumeId = "", resumeLabel = "";
    private long restoreUntil;
    private final Runnable poll = this::inspect;

    KindleShelf(Activity activity, WebView web, TextView heading, String script) {
        this.activity = activity;
        this.web = web;
        this.heading = heading;
        this.script = script;
        prefs = activity.getSharedPreferences("kindle_shelf", Activity.MODE_PRIVATE);
    }

    boolean hasBooks() { return !prefs.getAll().isEmpty(); }

    void start() {
        active = true;
        schedule(100);
    }

    void stop() {
        active = false;
        epoch++;
        web.removeCallbacks(poll);
    }

    void navigating() {
        epoch++;
        currentId = "";
        heading.setText("");
        schedule(350);
    }

    private void schedule(long delay) {
        web.removeCallbacks(poll);
        if (active) web.postDelayed(poll, delay);
    }

    private JSONObject book(String id) throws JSONException {
        return new JSONObject(prefs.getString(id, "{}"));
    }

    private void save(JSONObject incoming, boolean reading) throws JSONException {
        String id = incoming.optString("id");
        if (!id.matches("[A-Z0-9]{10}")) return;
        JSONObject row = book(id);
        String before = row.toString();
        row.put("id", id);
        for (String key : new String[]{"title", "author", "label"}) {
            String value = incoming.optString(key);
            if (!value.isEmpty()) row.put(key, value);
        }
        if (reading && (!before.equals(row.toString()) || !row.has("recent"))) {
            row.put("recent", System.currentTimeMillis());
        }
        String after = row.toString();
        if (!after.equals(before)) prefs.edit().putString(id, after).apply();
    }

    private void inspect() {
        if (!active) return;
        String url = web.getUrl();
        if (url == null || !"read.amazon.com".equals(Uri.parse(url).getHost())) {
            schedule(1200);
            return;
        }
        int ticket = epoch;
        boolean restoring = !resumeLabel.isEmpty() && android.os.SystemClock.uptimeMillis() < restoreUntil;
        String args = restoring ? "{id:" + JSONObject.quote(resumeId) + ",label:" + JSONObject.quote(resumeLabel) + "}" : "null";
        web.evaluateJavascript(script + "(" + args + ")", raw -> {
            if (!active || ticket != epoch) return;
            try {
                JSONObject snapshot = new JSONObject(raw);
                JSONArray books = snapshot.optJSONArray("books");
                if (books != null) {
                    currentId = "";
                    for (int i = 0; i < books.length(); i++) save(books.getJSONObject(i), false);
                    heading.setText(hasBooks() ? "Saved books are available in Library." : "");
                } else if (snapshot.has("id")) {
                    String id = snapshot.getString("id");
                    currentId = id;
                    boolean pending = id.equals(resumeId) && !resumeLabel.isEmpty();
                    String current = snapshot.optString("label");
                    if (pending && !current.equals(resumeLabel)) {
                        heading.setText("Saved place: " + resumeLabel + (current.isEmpty() ? "" : "   Current: " + current));
                        // Keep the bookmark until restored, or until the reader actively continues.
                        snapshot.remove("label");
                    } else {
                        if (pending) resumeLabel = "";
                        JSONObject old = book(id);
                        String title = snapshot.optString("title");
                        if (title.isEmpty()) title = old.optString("title", id);
                        heading.setText(title + (current.isEmpty() ? "" : "   ·   " + current));
                    }
                    save(snapshot, true);
                }
            } catch (JSONException ignored) {
                // Navigation or a partially mounted library will be sampled again.
            }
            schedule(1200);
        });
    }

    String activeBook() { return currentId; }

    int savedOffset(String id, String digest) {
        if (id.isEmpty()) return 0;
        try {
            JSONObject row = book(id);
            return digest.equals(row.optString("digest")) ? row.optInt("offset") : 0;
        } catch (JSONException ignored) { return 0; }
    }

    void saveOffset(String id, String digest, int offset) {
        if (id.isEmpty() || !id.equals(currentId)) return;
        try {
            JSONObject row = book(id);
            row.put("digest", digest).put("offset", offset).put("recent", System.currentTimeMillis());
            prefs.edit().putString(id, row.toString()).apply();
        } catch (JSONException ignored) {}
    }

    void continueHere() { resumeLabel = ""; }

    void show() {
        ArrayList<JSONObject> rows = new ArrayList<>();
        for (String id : prefs.getAll().keySet()) {
            try { rows.add(book(id)); } catch (JSONException ignored) {}
        }
        rows.sort(Comparator.comparingLong((JSONObject row) -> row.optLong("recent")).reversed()
                .thenComparing(row -> row.optString("title"), String.CASE_INSENSITIVE_ORDER));
        if (rows.isEmpty()) {
            web.loadUrl(LIBRARY);
            return;
        }
        String[] labels = new String[rows.size()];
        for (int i = 0; i < labels.length; i++) {
            JSONObject row = rows.get(i);
            labels[i] = row.optString("title", row.optString("id"));
            if (!row.optString("author").isEmpty()) labels[i] += "\n" + row.optString("author");
            if (!row.optString("label").isEmpty()) labels[i] += "\n" + row.optString("label");
        }
        new AlertDialog.Builder(activity).setTitle("Kindle library")
                .setItems(labels, (dialog, i) -> open(rows.get(i)))
                .setPositiveButton("Browse Amazon", (dialog, which) -> {
                    resumeLabel = "";
                    web.loadUrl(LIBRARY);
                }).setNegativeButton("Close", null).show();
    }

    private void open(JSONObject row) {
        resumeId = row.optString("id");
        resumeLabel = row.optString("label");
        restoreUntil = android.os.SystemClock.uptimeMillis() + 12000;
        try {
            row.put("recent", System.currentTimeMillis());
            prefs.edit().putString(resumeId, row.toString()).apply();
        } catch (JSONException ignored) {}
        web.loadUrl(LIBRARY + "?asin=" + Uri.encode(resumeId));
    }
}
