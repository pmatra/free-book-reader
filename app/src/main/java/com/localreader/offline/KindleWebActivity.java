package com.localreader.offline;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.PixelCopy;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import android.net.Uri;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.webkit.*;
import android.widget.*;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class KindleWebActivity extends Activity {
    private static final String LIBRARY = "https://read.amazon.com/";
    private static final String KINDLE_VOICE = "kindle_voice";
    private WebView web;
    private TextView status;
    private KindleShelf shelf;
    private String spokenBook = "", spokenDigest = "";
    private int finalChunkStart;
    private boolean resumeAudio;
    private CheckBox continuous;
    private boolean awaitingNewText;
    private TextToSpeech speech;
    private final List<Voice> offlineVoices = new ArrayList<>();
    private Voice voice;
    private String script, lastPage = "";
    private int request;
    private TextRecognizer recognizer;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        LinearLayout controls = new LinearLayout(this);
        screen.addView(controls);
        button(controls, "Home", this::finish);
        button(controls, "Library", () -> { stopReading(); shelf.show(); });
        button(controls, "Read page", this::readPage);
        button(controls, "Stop", () -> {
            stopReading();
            status.setText("Stopped. Tap Read page to start again.");
        });
        continuous = new CheckBox(this);
        continuous.setText("Read next page automatically");
        screen.addView(continuous);
        status = new TextView(this);
        status.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        screen.addView(status);
        TextView bookHeading = new TextView(this);
        screen.addView(bookHeading);
        status.setText("Sign in to Amazon and open a book to test narration.");
        web = new WebView(this);
        screen.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(screen);
        try {
            script = asset(R.raw.kindle_page);
            shelf = new KindleShelf(this, web, bookHeading, asset(R.raw.kindle_library));
        } catch (IOException error) {
            finish();
            return;
        }
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        GestureDetector pageTaps = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }

            @Override public boolean onSingleTapConfirmed(MotionEvent event) {
                if (!hasWindowFocus() || isFinishing() || isDestroyed() || !isBookOpen()) return false;
                // Kindle uses the side margins for page turns and the top and bottom for its controls.
                float margin = 48 * getResources().getDisplayMetrics().density;
                if (event.getX() < web.getWidth() * 0.2f || event.getX() > web.getWidth() * 0.8f
                        || event.getY() < margin || event.getY() > web.getHeight() - margin) return false;
                showVoicePicker();
                return true;
            }
        });
        web.setOnTouchListener((view, event) -> {
            pageTaps.onTouchEvent(event);
            return false;
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest link) {
                return link.isForMainFrame() && !amazonSite(link.getUrl());
            }

            @Override public void onPageStarted(WebView view, String url, Bitmap icon) {
                stopReading();
                lastPage = "";
                shelf.navigating();
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest page, WebResourceError error) {
                if (page.isForMainFrame()) status.setText("Kindle could not load. Check your connection and tap Library.");
            }
        });
        speech = new TextToSpeech(this, result -> web.post(() -> configureVoice(result)));
        shelf.show();
    }

    private String asset(int resource) throws IOException {
        try (InputStream file = getResources().openRawResource(resource);
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            for (int count; (count = file.read(buffer)) != -1;) bytes.write(buffer, 0, count);
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private void button(LinearLayout controls, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(12);
        int padding = Math.round(4 * getResources().getDisplayMetrics().density);
        button.setPadding(padding, button.getPaddingTop(), padding, button.getPaddingBottom());
        button.setOnClickListener(view -> action.run());
        controls.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private static boolean amazonSite(Uri uri) {
        return "https".equals(uri.getScheme()) && (uri.getPort() == -1 || uri.getPort() == 443)
                && ("read.amazon.com".equals(uri.getHost()) || "www.amazon.com".equals(uri.getHost())
                || "amazon.com".equals(uri.getHost()));
    }

    private boolean kindleOrigin() {
        String url = web.getUrl();
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        return amazonSite(uri) && "read.amazon.com".equals(uri.getHost());
    }

    private boolean isBookOpen() {
        if (!kindleOrigin()) return false;
        Uri uri = Uri.parse(web.getUrl());
        List<String> path = uri.getPathSegments();
        return !shelf.activeBook().isEmpty() || uri.getQueryParameter("asin") != null
                || (!path.isEmpty() && ("reader".equals(path.get(0)) || "sample".equals(path.get(0))));
    }

    private void showVoicePicker() {
        AlertDialog.Builder picker = new AlertDialog.Builder(this).setTitle("Offline voice")
                .setNegativeButton("Close", null);
        if (offlineVoices.isEmpty()) {
            picker.setMessage("Install an offline voice in Android text-to-speech settings, then reopen the app.");
        } else {
            String[] labels = new String[offlineVoices.size()];
            for (int i = 0; i < labels.length; i++) {
                Voice option = offlineVoices.get(i);
                labels[i] = option.getLocale().getDisplayName() + " / " + option.getName();
            }
            picker.setSingleChoiceItems(labels, offlineVoices.indexOf(voice), (dialog, index) -> {
                Voice selected = offlineVoices.get(index);
                dialog.dismiss();
                if (selected.equals(voice)) return;
                if (speech.setVoice(selected) != TextToSpeech.SUCCESS) {
                    Toast.makeText(this, "Could not switch to this voice.", Toast.LENGTH_SHORT).show();
                    return;
                }
                stopReading();
                voice = selected;
                getSharedPreferences("reader", MODE_PRIVATE).edit()
                        .putString(KINDLE_VOICE, selected.getName()).apply();
                status.setText("Voice changed. Tap Read page to continue.");
            });
        }
        picker.show();
    }

    private void configureVoice(int result) {
        if (isDestroyed() || result != TextToSpeech.SUCCESS) return;
        Set<Voice> voices = speech.getVoices();
        if (voices == null) return;
        String homeVoice = getIntent().getStringExtra("voice");
        String preferred = getSharedPreferences("reader", MODE_PRIVATE).getString(KINDLE_VOICE, homeVoice);
        for (Voice option : voices) {
            if (!option.isNetworkConnectionRequired() && (option.getFeatures() == null
                    || !option.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))) {
                offlineVoices.add(option);
            }
        }
        offlineVoices.sort(Comparator.comparingInt((Voice option) -> {
            if (option.getName().equals(preferred)) return 0;
            if (option.getName().equals(homeVoice)) return 1;
            if (option.getLocale().equals(Locale.getDefault())) return 2;
            if (option.getLocale().getLanguage().equals(Locale.getDefault().getLanguage())) return 3;
            return 4;
        }).thenComparing(Voice::getName));
        for (Voice option : offlineVoices) {
            if (speech.setVoice(option) == TextToSpeech.SUCCESS) {
                voice = option;
                break;
            }
        }
        offlineVoices.sort(Comparator.comparing((Voice option) -> option.getLocale().getDisplayName())
                .thenComparing(Voice::getName));
        speech.setSpeechRate(getIntent().getFloatExtra("rate", 1f));
        speech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {
                runOnUiThread(() -> {
                    if (!id.startsWith(request + ":") || isDestroyed()) return;
                    String suffix = id.substring(id.indexOf(':') + 1);
                    int offset = suffix.equals("last") ? finalChunkStart : Integer.parseInt(suffix);
                    shelf.saveOffset(spokenBook, spokenDigest, offset);
                });
            }
            @Override public void onDone(String id) {
                runOnUiThread(() -> {
                    if (!isDestroyed() && id.equals(request + ":last")) {
                        shelf.saveOffset(spokenBook, spokenDigest, 0);
                        if (continuous.isChecked()) {
                            turnPage();
                            return;
                        }
                        status.setText("Page finished. Turn the Kindle page, then tap Read page.");
                    }
                });
            }
            @Override public void onError(String id) {
                runOnUiThread(() -> {
                    if (!isDestroyed() && id.startsWith(request + ":")) {
                        stopReading();
                        status.setText("The offline voice could not play this page.");
                    }
                });
            }
        });
    }

    private void turnPage() {
        int current = request;
        if (!isCurrent(current)) return;
        web.evaluateJavascript(script + "(true)", json -> {
            if (!isCurrent(current)) return;
            if (!"{\"turned\":true}".equals(json)) {
                status.setText("No available next-page control. Turn the page in Kindle to continue.");
                return;
            }
            awaitingNewText = true;
            status.setText("Waiting for the next Kindle page...");
            web.postDelayed(() -> {
                if (isCurrent(current) && continuous.isChecked()) detectPage();
            }, 1500);
        });
    }

    private void readPage() {
        stopReading();
        shelf.continueHere();
        resumeAudio = true;
        detectPage();
    }

    private void detectPage() {
        if (!kindleOrigin() || script == null) {
            status.setText("Open a book from the online Kindle library first.");
            return;
        }
        int current = request;
        status.setText("Checking the visible Kindle page...");
        web.evaluateJavascript(script + "(false)", json -> {
            if (!isCurrent(current)) return;
            try {
                JSONObject page = new JSONObject(json);
                String text = page.optString("text");
                if ("library".equals(page.optString("state"))) {
                    status.setText("Open a book from the online Kindle library first.");
                } else if ("image".equals(page.optString("state"))) {
                    byte[] jpeg = android.util.Base64.decode(page.getString("image"), android.util.Base64.DEFAULT);
                    Bitmap image = android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
                    if (image == null) scanVisiblePage(current);
                    else recognizeImage(current, image);
                } else if (text.isEmpty()) {
                    scanVisiblePage(current);
                } else {
                    readDetectedText(text, false);
                }
            } catch (JSONException | NullPointerException error) {
                status.setText("The page changed or is still loading. Tap Read page again.");
            }
        });
    }

    private boolean isCurrent(int current) {
        return !isDestroyed() && current == request && kindleOrigin();
    }

    private void scanVisiblePage(int current) {
        copyWindow(current, 0);
    }

    private void copyWindow(int current, int attempt) {
        if (!isCurrent(current)) return;
        Rect visible = new Rect();
        if (!web.getLocalVisibleRect(visible) || visible.width() < 2 || visible.height() < 2) {
            status.setText("The Kindle page is not visible. Open a book and try again.");
            return;
        }
        int[] location = new int[2];
        web.getLocationInWindow(location);
        visible.offset(location[0] - web.getScrollX(), location[1] - web.getScrollY());
        if (!visible.intersect(0, 0, getWindow().getDecorView().getWidth(), getWindow().getDecorView().getHeight())) {
            status.setText("The book is outside the visible window. Bring its page into view and retry.");
            return;
        }
        float scale = Math.min(1f, 1800f / Math.max(visible.width(), visible.height()));
        Bitmap image = Bitmap.createBitmap(Math.max(1, Math.round(visible.width() * scale)),
                Math.max(1, Math.round(visible.height() * scale)), Bitmap.Config.ARGB_8888);
        status.setText("Scanning the visible page on your device...");
        try {
            PixelCopy.request(getWindow(), visible, image, result -> {
                if (!isCurrent(current) || result != PixelCopy.SUCCESS) {
                    image.recycle();
                    if (isCurrent(current)) captureFailure(current, attempt, result);
                    return;
                }
                recognizeImage(current, image);
            }, new Handler(Looper.getMainLooper()));
        } catch (IllegalArgumentException error) {
            image.recycle();
            captureFailure(current, attempt, PixelCopy.ERROR_SOURCE_NO_DATA);
        }
    }

    private void captureFailure(int current, int attempt, int result) {
        boolean temporary = result == PixelCopy.ERROR_SOURCE_NO_DATA || result == PixelCopy.ERROR_TIMEOUT;
        if (temporary && attempt < 2) {
            web.postInvalidateOnAnimation();
            web.postDelayed(() -> copyWindow(current, attempt + 1), 250L * (1 + attempt));
            return;
        }
        String reason;
        switch (result) {
            case PixelCopy.ERROR_SOURCE_INVALID: reason = "unavailable or protected window"; break;
            case PixelCopy.ERROR_SOURCE_NO_DATA: reason = "no rendered frame"; break;
            case PixelCopy.ERROR_TIMEOUT: reason = "frame timed out"; break;
            case PixelCopy.ERROR_DESTINATION_INVALID: reason = "invalid target bitmap"; break;
            default: reason = "window copy error " + result;
        }
        status.setText("Page scan unavailable (" + reason + "). Try selecting a passage and tapping Read page.");
    }

    private void recognizeImage(int current, Bitmap image) {
        status.setText("Recognizing the Kindle page on your device...");
        if (recognizer == null) {
            recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        }
        recognizer.process(InputImage.fromBitmap(image, 0)).addOnCompleteListener(task -> {
            image.recycle();
            if (!isCurrent(current)) return;
            if (!task.isSuccessful()) {
                status.setText("The on-device page scan failed. Tap Read page to retry.");
                return;
            }
            String text = task.getResult().getText().trim().replaceAll("\\s+", " ");
            if (text.length() < 8) {
                status.setText("No readable text found. Wait for the book page to load and try again.");
            } else {
                readDetectedText(text, true);
            }
        });
    }

    private void readDetectedText(String text, boolean scanned) {
        if (voice == null) {
            status.setText("Page text found. Install an offline Android voice to listen.");
            return;
        }
        boolean repeated = text.equals(lastPage);
        if (awaitingNewText && repeated) {
            status.setText("The page text has not changed. Tap Read page when the next page is visible.");
            return;
        }
        awaitingNewText = false;
        lastPage = text;
        narrate(text, repeated, scanned);
    }

    private void narrate(String text, boolean repeated, boolean scanned) {
        status.setText(repeated ? "Reading the same detected text again."
                : "Reading " + text.length() + (scanned ? " scanned" : " detected") + " characters aloud.");
        int max = Math.min(900, TextToSpeech.getMaxSpeechInputLength());
        spokenBook = shelf.activeBook();
        spokenDigest = java.util.UUID.nameUUIDFromBytes(text.getBytes(StandardCharsets.UTF_8)).toString();
        int saved = resumeAudio ? shelf.savedOffset(spokenBook, spokenDigest) : 0;
        resumeAudio = false;
        for (int start = saved >= 0 && saved < text.length() ? saved : 0; start < text.length();) {
            int end = Math.min(start + max, text.length());
            if (end < text.length()) {
                int space = text.lastIndexOf(' ', end);
                if (space > start) end = space + 1;
                else if (Character.isLowSurrogate(text.charAt(end))) end--;
            }
            if (end == text.length()) finalChunkStart = start;
            String id = request + ":" + (end == text.length() ? "last" : start);
            if (speech.speak(text.substring(start, end), TextToSpeech.QUEUE_ADD, null, id)
                    != TextToSpeech.SUCCESS) {
                stopReading();
                status.setText("The offline voice could not play this page.");
                return;
            }
            start = end;
        }
    }

    private void stopReading() {
        request++;
        awaitingNewText = false;
        if (speech != null) speech.stop();
    }

    @Override protected void onStart() {
        super.onStart();
        if (shelf != null) shelf.start();
    }

    @Override protected void onStop() {
        if (shelf != null) shelf.stop();
        stopReading();
        super.onStop();
    }

    @Override public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        request++;
        if (speech != null) speech.shutdown();
        if (recognizer != null) recognizer.close();
        ((LinearLayout) web.getParent()).removeView(web);
        web.destroy();
        super.onDestroy();
    }
}
