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
    private static final int MANAGE_VOICES = 2;
    private final ExecutorService imports = Executors.newSingleThreadExecutor();
    private final List<Voice> voices = new ArrayList<>();
    private TextToSpeech speech;
    private TextView title, passage, status;
    private Spinner enginePicker, voicePicker;
    private final List<String> engineNames = new ArrayList<>();
    private String engineName;
    private int engineRequest;
    private Button play, preview;
    private String book = "";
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
        screen.addView(label("Offline Reader", 29));

        LinearLayout sources = row(screen);
        button(sources, "Import file", this::pickBook);
        button(sources, "Kindle account", this::kindle);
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

        screen.addView(label("Speech engine", 14));
        enginePicker = new Spinner(this);
        enginePicker.setContentDescription("Speech engine");
        screen.addView(enginePicker);

        LinearLayout voiceActions = row(screen);
        button(voiceActions, "Manage voices", this::manageVoices);
        preview = button(voiceActions, "Preview", this::previewVoice);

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
        restore();
        display();
        loadEngine(settings().getString("engine", ""));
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
        position = Math.max(0, Math.min(book.length(), settings().getInt("position", 0)));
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

    private void kindle() {
        new AlertDialog.Builder(this)
                .setTitle("Kindle account")
                .setMessage("Sign in on Amazon to find eligible EPUB or PDF downloads. Then use Import file here. For books available only inside Kindle, open the book in Kindle and look under Aa > More > Assistive Reader.")
                .setPositiveButton("Open Amazon", (dialog, which) -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse("https://www.amazon.com/hz/mycd/digital-console/contentlist/booksAll/dateDsc")));
                    } catch (ActivityNotFoundException error) {
                        status.setText("Open Manage Your Content and Devices in your browser.");
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void pickBook() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                .addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(picker, PICK_BOOK);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == MANAGE_VOICES) loadEngine(engineName);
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
        position = 0;
        settings().edit().putString("title", name).putInt("position", position).apply();
        title.setText(name);
        status.setText("Book imported");
        display();
    }

    private void loadEngine(String name) {
        pause();
        if (speech != null) speech.shutdown();
        engineName = name;
        voices.clear();
        voicePicker.setAdapter(adapter(Collections.emptyList()));
        display();
        status.setText("Loading offline voices...");
        int request = ++engineRequest;
        speech = new TextToSpeech(this, result -> getWindow().getDecorView().post(() -> {
            if (isDestroyed() || request != engineRequest) return;
            setupEngines();
            if (request == engineRequest) setupVoices(result);
        }), name.isEmpty() ? null : name);
    }

    private void setupEngines() {
        List<String> labels = new ArrayList<>();
        labels.add("Android default");
        engineNames.clear();
        engineNames.add("");
        List<TextToSpeech.EngineInfo> installed = new ArrayList<>(speech.getEngines());
        installed.sort(Comparator.comparing(info -> info.label, String.CASE_INSENSITIVE_ORDER));
        for (TextToSpeech.EngineInfo info : installed) {
            labels.add(info.label);
            engineNames.add(info.name);
        }
        int selected = engineNames.indexOf(engineName);
        if (selected < 0) {
            settings().edit().remove("engine").apply();
            loadEngine("");
            return;
        }
        enginePicker.setOnItemSelectedListener(null);
        enginePicker.setAdapter(adapter(labels));
        enginePicker.setSelection(selected);
        enginePicker.setOnItemSelectedListener(new Selection() {
            @Override public void selected(int index) {
                String choice = engineNames.get(index);
                if (choice.equals(engineName)) return;
                settings().edit().putString("engine", choice).apply();
                loadEngine(choice);
            }
        });
    }

    private void manageVoices() {
        pause();
        new AlertDialog.Builder(this)
                .setTitle("Manage voices")
                .setMessage("Download voice data for the selected engine. You can install additional speech engines separately and select them here.")
                .setPositiveButton("Install voice data", (dialog, which) -> installVoiceData())
                .setNegativeButton("Close", null)
                .show();
    }

    private void installVoiceData() {
        String selected = engineName;
        if (selected.isEmpty() && speech != null) selected = speech.getDefaultEngine();
        Intent install = new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA);
        if (selected != null && !selected.isEmpty()) install.setPackage(selected);
        try {
            startActivityForResult(install, MANAGE_VOICES);
        } catch (ActivityNotFoundException | SecurityException error) {
            new AlertDialog.Builder(this)
                    .setMessage("Open Android settings and search for Text-to-speech output. Voice downloads depend on the speech engine.")
                    .setPositiveButton("Open settings", (dialog, which) -> startActivityForResult(
                            new Intent(android.provider.Settings.ACTION_SETTINGS), MANAGE_VOICES))
                    .setNegativeButton("Close", null)
                    .show();
        }
    }

    private void previewVoice() {
        pause();
        int index = voicePicker.getSelectedItemPosition();
        if (index < 0 || index >= voices.size()) return;
        int limit = Math.min(end, position + 160);
        if (limit < end && Character.isLowSurrogate(book.charAt(limit))) limit--;
        String sample = book.isEmpty() || position == book.length()
                ? "This is a preview of the selected voice. You can also import a book to hear a sample from it."
                : book.substring(position, limit);
        if (!applyVoice(index) || speech.speak(sample, TextToSpeech.QUEUE_FLUSH, null,
                "preview-" + generation) != TextToSpeech.SUCCESS) voiceError();
    }

    private boolean applyVoice(int index) {
        return speech.setVoice(voices.get(index)) == TextToSpeech.SUCCESS
                && speech.setSpeechRate(rate) == TextToSpeech.SUCCESS;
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
        voicePicker.setOnItemSelectedListener(null);
        voicePicker.setAdapter(adapter(labels));
        String voiceKey = engineName.isEmpty() ? "voice" : "voice:" + engineName;
        String saved = settings().getString(voiceKey, "");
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
                if (index < voices.size()) settings().edit().putString(voiceKey, voices.get(index).getName()).apply();
            }
        });
        status.setText(voices.isEmpty() ? "Install an offline voice in Android text-to-speech settings."
                : "Offline voices ready");
        speech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {}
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
                    if ((playing && id.equals(Integer.toString(generation)))
                            || id.equals("preview-" + generation)) voiceError();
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
        preview.setEnabled(!voices.isEmpty());
        play.setEnabled(!book.isEmpty() && !voices.isEmpty());
        play.setText(playing ? "Pause" : "Play");
    }

    private void savePosition() {
        settings().edit().putInt("position", position).apply();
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
        display();
        int index = voicePicker.getSelectedItemPosition();
        if (index < 0 || index >= voices.size() || !applyVoice(index)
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
