package com.localreader.offline;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.speech.tts.*;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;


import java.util.*;
import java.util.concurrent.*;

public final class ReaderActivity extends Activity {
    private static final int PICK_BOOK = 1;
    private final ExecutorService imports = Executors.newSingleThreadExecutor();
    private final List<Voice> voices = new ArrayList<>();
    private TextToSpeech speech;
    private TextView title, passage, status;
    private Spinner voicePicker;
    private Button play;
    private String book = "", bookKey = "";
    private BookPositions positions;
    private int spokenOffset;
    private int position, end, generation, importRequest;
    private boolean playing;
    private float rate = 1f;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        int padding = Math.round(20 * getResources().getDisplayMetrics().density);
        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setPadding(padding, padding, padding, padding);
        screen.setBackgroundColor(Color.rgb(246, 244, 236));
        setContentView(screen);
        LinearLayout heading = row(screen);
        heading.addView(label("Free Book Reader", 26), new LinearLayout.LayoutParams(0, -2, 2));
        button(heading, "Licenses", () -> {
            android.webkit.WebView notices = new android.webkit.WebView(this);
            notices.loadUrl("file:///android_asset/licenses.html");
            new AlertDialog.Builder(this).setTitle("Licenses").setView(notices)
                    .setPositiveButton("Close", null).show();
        });

        LinearLayout sources = row(screen);
        button(sources, "Import file", this::pickBook);
        button(sources, "Kindle library", this::openKindle);
        title = label("", 21);
        screen.addView(title);
        status = label("Loading offline voices...", 14);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        screen.addView(status);

        ScrollView reader = new ScrollView(this);
        passage = label("", 20);
        passage.setTextIsSelectable(true);
        reader.addView(passage);
        screen.addView(reader, new LinearLayout.LayoutParams(-1, 0, 1));

        screen.addView(label("Offline voice", 14));
        voicePicker = new Spinner(this);
        screen.addView(voicePicker);
        Spinner speeds = new Spinner(this);
        screen.addView(speeds);
        speeds.setContentDescription("Reading speed");
        speeds.setAdapter(adapter(Arrays.asList("0.75x speed", "1x speed", "1.25x speed", "1.5x speed", "2x speed")));
        speeds.setSelection(1);
        speeds.setOnItemSelectedListener(new Selection() {
            @Override public void selected(int index) {
                rate = new float[]{.75f, 1f, 1.25f, 1.5f, 2f}[index];
            }
        });

        LinearLayout controls = row(screen);
        button(controls, "Previous", () -> move(false));
        play = button(controls, "Play", this::toggle);
        button(controls, "Next", () -> move(true));
        positions = new BookPositions(this);
        restore();
        display();
        speech = new TextToSpeech(this, result -> getWindow().getDecorView().post(
                () -> setupVoices(result)));
        receive(getIntent());
    }

    private android.content.SharedPreferences settings() {
        return getSharedPreferences("reader", MODE_PRIVATE);
    }

    private void restore() {
        File saved = new File(getFilesDir(), "book.txt");
        try {
            if (saved.isFile()) book = new String(new android.util.AtomicFile(saved).readFully(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            status.setText("The saved book could not be opened.");
        }
        if (!book.isEmpty()) {
            bookKey = BookPositions.localKey(book);
            position = positions.local(bookKey, book.length(), settings().getInt("position", 0));
            positions.saveLocal(bookKey, position);
        }
        title.setText(book.isEmpty() ? "Choose a book to listen" : settings().getString("title", "Imported book"));
    }

    private TextView label(String text, int size) {
        TextView view = new TextView(this);
        view.setTextColor(Color.rgb(32, 44, 40));
        view.setTextSize(size);
        view.setText(text);
        return view;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout row = new LinearLayout(this);
        parent.addView(row);
        return row;
    }

    private Button button(LinearLayout row, String text, Runnable action) {
        Button button = new Button(this);
        button.setText(text);
        row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private ArrayAdapter<String> adapter(List<String> labels) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return adapter;
    }

    private void openKindle() {
        pause();
        Intent kindle = new Intent(this, KindleWebActivity.class);
        int selected = voicePicker.getSelectedItemPosition();
        if (selected >= 0 && selected < voices.size()) {
            kindle.putExtra("voice", voices.get(selected).getName());
        }
        kindle.putExtra("rate", rate);
        startActivity(kindle);
    }

    private void pickBook() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                .addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(picker, PICK_BOOK);
    }

        @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PICK_BOOK && result == RESULT_OK && data != null) open(data.getData());
    }

    private void receive(Intent intent) {
        if (!Intent.ACTION_SEND.equals(intent.getAction())) return;
        android.os.Parcelable stream = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        if (stream instanceof Uri) open((Uri) stream);
        setIntent(new Intent(this, ReaderActivity.class));
    }

    private void open(Uri uri) {
        if (uri == null) return;
        pause();
        int request = ++importRequest;
        status.setText("Importing book...");
        imports.execute(() -> {
            try {
                String name = "Imported book";
                try (Cursor info = getContentResolver().query(uri,
                        new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                    if (info != null && info.moveToFirst() && info.getString(0) != null) name = info.getString(0);
                }
                String text = BookText.read(getContentResolver(), uri, name, getCacheDir()).trim();
                if (text.isEmpty()) throw new IOException("This file contains no readable text.");
                String fileName = name;
                runOnUiThread(() -> finishImport(request, fileName, text));
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (!isDestroyed() && request == importRequest) {
                        status.setText(error instanceof IOException && error.getMessage() != null
                                ? error.getMessage() : "This book could not be opened. Try an unprotected EPUB or PDF.");
                    }
                });
            }
        });
    }

    private void finishImport(int request, String name, String text) {
        if (isDestroyed() || request != importRequest) return;
        android.util.AtomicFile file = new android.util.AtomicFile(new File(getFilesDir(), "book.txt"));
        FileOutputStream output = null;
        try {
            output = file.startWrite();
            output.write(text.getBytes(StandardCharsets.UTF_8));
            file.finishWrite(output);
        } catch (IOException error) {
            file.failWrite(output);
            status.setText("Unable to save the imported book.");
            return;
        }
        pause();
        book = text;
        bookKey = BookPositions.localKey(text);
        position = positions.local(bookKey, text.length(), 0);
        settings().edit().putString("title", name).putInt("position", position).apply();
        title.setText(name);
        status.setText("Book imported");
        display();
    }

    private void setupVoices(int result) {
        if (isDestroyed() || speech == null) return;
        Set<Voice> installed = result == TextToSpeech.SUCCESS ? speech.getVoices() : null;
        if (installed != null) {
            for (Voice voice : installed) {
                if (!voice.isNetworkConnectionRequired()
                        && (voice.getFeatures() == null
                        || !voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))) {
                    voices.add(voice);
                }
            }
        }
        voices.sort(Comparator.comparing((Voice voice) -> voice.getLocale().getDisplayName())
                .thenComparing(Voice::getName));
        List<String> labels = new ArrayList<>();
        for (Voice voice : voices) labels.add(voice.getLocale().getDisplayName() + " / " + voice.getName());
        voicePicker.setAdapter(adapter(labels));
        String saved = settings().getString("voice", "");
        int selected = 0;
        for (int i = 0; i < voices.size(); i++) {
            if (voices.get(i).getLocale().equals(Locale.getDefault())) selected = i;
        }
        for (int i = 0; i < voices.size(); i++) {
            if (voices.get(i).getName().equals(saved)) selected = i;
        }
        voicePicker.setSelection(selected);
        voicePicker.setOnItemSelectedListener(new Selection() {
            @Override public void selected(int index) {
                settings().edit().putString("voice", voices.get(index).getName()).apply();
            }
        });
        status.setText(voices.isEmpty() ? "Install an offline voice in Android text-to-speech settings."
                : "Offline voices ready");
        speech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {}
            @Override public void onRangeStart(String id, int start, int finish, int frame) {
                runOnUiThread(() -> {
                    if (playing && id.equals(Integer.toString(generation))) {
                        spokenOffset = Math.min(end, position + start);
                        positions.saveLocal(bookKey, spokenOffset);
                    }
                });
            }
            @Override public void onDone(String id) {
                runOnUiThread(() -> {
                    if (!playing || !id.equals(Integer.toString(generation))) return;
                    position = end;
                    savePosition();
                    display();
                    if (position < book.length()) speak();
                    else pause();
                });
            }
            @Override public void onError(String id) {
                runOnUiThread(() -> {
                    if (playing && id.equals(Integer.toString(generation))) voiceError();
                });
            }
        });
        display();
    }

    private static int boundary(String text, int start) {
        int limit = Math.min(text.length(), start + Math.min(650, TextToSpeech.getMaxSpeechInputLength()));
        if (limit == text.length()) return limit;
        int end = limit;
        while (end > start + 200 && !Character.isWhitespace(text.charAt(end))) end--;
        if (end <= start + 200) {
            return Character.isLowSurrogate(text.charAt(limit)) ? limit - 1 : limit;
        }
        return end + 1;
    }

    private void display() {
        end = boundary(book, position);
        passage.setText(book.isEmpty() ? "Import an EPUB, text PDF, or TXT file."
                : position == book.length() ? "End of book" : book.substring(position, end));
        play.setEnabled(!book.isEmpty() && !voices.isEmpty());
        play.setText(playing ? "Pause" : "Play");
    }

    private void savePosition() {
        positions.saveLocal(bookKey, position);
    }

    private void move(boolean forward) {
        boolean resume = playing;
        pause();
        if (forward) {
            position = end;
        } else {
            int previous = 0;
            for (int start = 0; start < position;) {
                previous = start;
                start = boundary(book, start);
            }
            position = previous;
        }
        savePosition();
        display();
        if (resume && position < book.length()) {
            playing = true;
            speak();
        }
    }

    private void toggle() {
        if (playing) {
            pause();
            return;
        }
        if (position == book.length()) {
            position = 0;
            savePosition();
        }
        playing = true;
        speak();
    }

    private void speak() {
        spokenOffset = position;
        display();
        int index = voicePicker.getSelectedItemPosition();
        if (index < 0 || speech.setVoice(voices.get(index)) != TextToSpeech.SUCCESS
                || speech.setSpeechRate(rate) != TextToSpeech.SUCCESS
                || speech.speak(book.substring(position, end), TextToSpeech.QUEUE_FLUSH,
                null, Integer.toString(++generation)) != TextToSpeech.SUCCESS) {
            voiceError();
        }
    }

    private void voiceError() {
        pause();
        status.setText("This voice could not play. Try another installed offline voice.");
    }

    private void pause() {
        if (playing && position < end) position = Math.max(position, spokenOffset);
        playing = false;
        generation++;
        if (speech != null) speech.stop();
        display();
    }

    @Override protected void onDestroy() {
        playing = false;
        imports.shutdownNow();
        if (speech != null) speech.shutdown();
        super.onDestroy();
    }

    private abstract static class Selection implements android.widget.AdapterView.OnItemSelectedListener {
        abstract void selected(int index);
        @Override public void onItemSelected(AdapterView<?> parent, View view, int index, long id) {
            selected(index);
        }
        @Override public void onNothingSelected(AdapterView<?> parent) {}
    }
}
