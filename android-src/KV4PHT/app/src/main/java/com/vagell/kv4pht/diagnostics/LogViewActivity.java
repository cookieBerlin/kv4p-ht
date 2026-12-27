package com.vagell.kv4pht.diagnostics;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.Spinner;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.vagell.kv4pht.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * The live view of the log: the last 500 lines, then what comes, gathered four times a second. It
 * only works while it is open (ADR-0059).
 */
public class LogViewActivity extends AppCompatActivity {
    private static final int FIRST_LINES = 500;
    private static final int FIRST_CHARS = 200_000;
    private static final long GATHER_MS = 250;
    private static final String PREFERENCES = "logView";

    private final LiveLog log = new LiveLog();
    private final Queue<String> incoming = new ConcurrentLinkedQueue<>();
    private final Consumer<String> listener = incoming::add;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<String> categories = new ArrayList<>();
    private ArrayAdapter<String> lines;
    private ArrayAdapter<String> categoryChoices;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private int starts;
    private boolean loaded;
    private boolean paused;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_log_view);
        setTitle(R.string.live_view);
        lines = new ArrayAdapter<>(this, R.layout.log_line, new ArrayList<>());
        this.<ListView>findViewById(R.id.logLines).setAdapter(lines);
        setUpFilter();
        findViewById(R.id.pauseButton).setOnClickListener(this::togglePause);
        findViewById(R.id.copyButton).setOnClickListener(v -> copy());
    }

    @Override protected void onStart() {
        super.onStart();
        final int start = ++starts;
        loaded = false;
        log.clear();
        show();
        // Reading the files and waiting for the writer stay off the screen's thread.
        worker.execute(() -> {
            incoming.clear();
            String[] before = DiagnosticLog.store().follow(FIRST_CHARS, listener).split("\n");
            handler.post(() -> showFirst(start, before));
        });
        handler.postDelayed(this::gather, GATHER_MS);
    }

    private void showFirst(int start, String[] before) {
        if (start != starts) {
            return;
        }
        for (int i = Math.max(0, before.length - FIRST_LINES); i < before.length; i++) {
            if (!before[i].isEmpty()) {
                log.add(before[i]);
            }
        }
        loaded = true;
        show();
    }

    @Override protected void onStop() {
        starts++;
        // Behind the reading, so that it cannot add the listener again afterwards.
        worker.execute(() -> DiagnosticLog.store().removeListener(listener));
        handler.removeCallbacksAndMessages(null);
        super.onStop();
    }

    @Override protected void onDestroy() {
        worker.shutdown();
        super.onDestroy();
    }

    private void gather() {
        boolean changed = false;
        // What comes while the file is read waits, so that the order stays.
        for (String line = loaded ? incoming.poll() : null; line != null; line = incoming.poll()) {
            log.add(line);
            changed = true;
        }
        if (changed && !paused) {
            show();
        }
        handler.postDelayed(this::gather, GATHER_MS);
    }

    private void show() {
        lines.setNotifyOnChange(false);
        lines.clear();
        lines.addAll(log.shown());
        lines.notifyDataSetChanged();
        for (String category : log.categories()) {
            if (!categories.contains(category)) {
                categories.add(category);
                categoryChoices.add(category);
            }
        }
    }

    private void setUpFilter() {
        SharedPreferences saved = getSharedPreferences(PREFERENCES, MODE_PRIVATE);
        Spinner level = findViewById(R.id.levelFilter);
        level.setAdapter(spinnerAdapter(new ArrayList<>(List.of(getString(R.string.log_all_levels),
            getString(R.string.log_info), getString(R.string.log_warnings), getString(R.string.log_errors)))));
        level.setSelection(saved.getInt("level", 0));
        String category = saved.getString("category", "");
        List<String> choices = new ArrayList<>();
        choices.add(getString(R.string.log_all_categories));
        if (!category.isEmpty()) {
            choices.add(category);
            categories.add(category);
        }
        categoryChoices = spinnerAdapter(choices);
        Spinner categorySpinner = findViewById(R.id.categoryFilter);
        categorySpinner.setAdapter(categoryChoices);
        categorySpinner.setSelection(category.isEmpty() ? 0 : 1);
        this.<EditText>findViewById(R.id.logSearch).setText(saved.getString("query", ""));

        AdapterView.OnItemSelectedListener changed = new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                applyFilter();
            }

            @Override public void onNothingSelected(AdapterView<?> parent) {
                // A spinner always has a selection.
            }
        };
        level.setOnItemSelectedListener(changed);
        categorySpinner.setOnItemSelectedListener(changed);
        this.<EditText>findViewById(R.id.logSearch).addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                // Only the result matters.
            }

            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                // Only the result matters.
            }

            @Override public void afterTextChanged(Editable text) {
                applyFilter();
            }
        });
        applyFilter();
    }

    private ArrayAdapter<String> spinnerAdapter(List<String> items) {
        ArrayAdapter<String> adapter =
            new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return adapter;
    }

    private void applyFilter() {
        int level = this.<Spinner>findViewById(R.id.levelFilter).getSelectedItemPosition();
        int chosen = this.<Spinner>findViewById(R.id.categoryFilter).getSelectedItemPosition();
        String category = chosen > 0 ? categoryChoices.getItem(chosen) : "";
        String query = this.<EditText>findViewById(R.id.logSearch).getText().toString();
        log.filter(LogLevel.values()[Math.max(0, level)], category, query);
        getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
            .putInt("level", Math.max(0, level)).putString("category", category)
            .putString("query", query).apply();
        findViewById(R.id.filterOn).setVisibility(log.isFiltered() ? View.VISIBLE : View.GONE);
        if (lines != null) {
            show();
        }
    }

    private void togglePause(View button) {
        paused = !paused;
        ((MaterialButton) button).setText(paused ? R.string.log_resume : R.string.log_pause);
        if (!paused) {
            show();
        }
    }

    private void copy() {
        getSystemService(ClipboardManager.class).setPrimaryClip(
            ClipData.newPlainText("kv4p HT log", String.join("\n", log.shown())));
    }
}
