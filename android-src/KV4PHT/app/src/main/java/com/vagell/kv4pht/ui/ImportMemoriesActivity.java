/*
kv4p HT (see http://kv4p.com)
Copyright (C) 2024 Vance Vagell

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program. If not, see <http://www.gnu.org/licenses/>.
*/

package com.vagell.kv4pht.ui;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.widget.AutoCompleteTextView;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.AppDatabase;
import com.vagell.kv4pht.data.ChannelMemory;
import com.vagell.kv4pht.memories.DarcImport;
import com.vagell.kv4pht.memories.MemoryOrder;
import com.vagell.kv4pht.memories.MemoryStore;
import com.vagell.kv4pht.memories.RepeaterBookImport;
import com.vagell.kv4pht.memories.RepeaterImport;
import com.vagell.kv4pht.radio.AccessTone;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Adds repeaters from a list exported in the browser: file, what it would add, target group. */
public class ImportMemoriesActivity extends AppCompatActivity {
    private static final String TAG = "ImportMemories";
    private static final String EXTRA_DARC = "darc";
    private static final String STATE_FILE = "file";
    private static final String STATE_IMPORTING = "importing";
    /** Far more than a list of all repeaters of a country. */
    private static final int MAX_BYTES = 5 * 1024 * 1024;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ActivityResultLauncher<String[]> picker = registerForActivityResult(
        new ActivityResultContracts.OpenDocument(), uri -> {
            if (uri != null) {
                read(uri, true);
            }
        });
    private boolean darc;
    private Uri file;
    private String csv;
    private List<ChannelMemory> existing = new ArrayList<>();
    private RepeaterImport.Preview preview;
    private volatile int previewRequest;
    private boolean importing;
    private GroupChoice groupChoice;

    static Intent intent(Context context, boolean darc) {
        return new Intent(context, ImportMemoriesActivity.class).putExtra(EXTRA_DARC, darc);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (NewerDataActivity.blocks(this)) return;
        if (savedInstanceState != null && savedInstanceState.getBoolean(STATE_IMPORTING)) {
            finish(); // The screen before this one is storing the memories.
            return;
        }
        setContentView(R.layout.activity_import_memories);
        darc = getIntent().getBooleanExtra(EXTRA_DARC, false);
        this.<TextView>findViewById(R.id.importTitle)
            .setText(darc ? R.string.import_darc : R.string.import_repeaterbook);
        this.<TextView>findViewById(R.id.importInstructions).setText(
            darc ? R.string.import_instructions_darc : R.string.import_instructions_repeaterbook);
        TextView link = findViewById(R.id.importLink);
        link.setText(darc ? R.string.open_darc : R.string.open_repeaterbook);
        link.setOnClickListener(v -> openLink(
            darc ? "https://relaislisten.darc.de" : "https://www.repeaterbook.com"));
        findViewById(R.id.importChooseFile).setOnClickListener(v -> picker.launch(new String[] {
            "text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream"}));
        findViewById(R.id.importCancel).setOnClickListener(v -> finish());
        findViewById(R.id.importButton).setOnClickListener(v -> importMemories());
        findViewById(R.id.importToneChoice).setVisibility(darc ? View.VISIBLE : View.GONE);
        groupChoice = new GroupChoice(findViewById(R.id.importGroup),
            findViewById(R.id.importNewGroupLayout), findViewById(R.id.importNewGroup), false);
        setUpToneChoices();
        watchChoices();
        if (savedInstanceState != null) {
            Uri saved = savedInstanceState.getParcelable(STATE_FILE);
            if (saved != null) {
                read(saved, false);
            }
        }
    }

    private void setUpToneChoices() {
        List<String> tones = new ArrayList<>();
        for (int hz : AccessTone.FREQUENCIES) {
            tones.add(getString(R.string.access_tone_hz, hz));
        }
        List<String> lengths = new ArrayList<>();
        for (int length : AccessTone.LENGTHS_MS) {
            lengths.add(getString(R.string.access_tone_ms, length));
        }
        AutoCompleteTextView tone = findViewById(R.id.importTone);
        DropdownAdapter.set(tone, tones);
        AutoCompleteTextView length = findViewById(R.id.importToneLength);
        DropdownAdapter.set(length, lengths);
        tone.setText(getString(R.string.access_tone_hz, RepeaterImport.Tone.STANDARD.hz), false);
        length.setText(getString(R.string.access_tone_ms, RepeaterImport.Tone.STANDARD.lengthMs), false);
    }

    private void watchChoices() {
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                groupChoice.showNewGroup();
                showPreview();
            }
        };
        for (int id : new int[] {R.id.importGroup, R.id.importNewGroup, R.id.importTone,
                R.id.importToneLength}) {
            this.<TextView>findViewById(id).addTextChangedListener(watcher);
        }
        for (int id : new int[] {R.id.importInGroup, R.id.importSetTone}) {
            this.<CompoundButton>findViewById(id).setOnCheckedChangeListener((button, checked) -> showPreview());
        }
    }

    private void openLink(String address) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(address)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, address, Toast.LENGTH_LONG).show();
        }
    }

    /** Reads the file and the stored memories; {@code fresh} names a new group after the file. */
    private void read(Uri uri, boolean fresh) {
        executor.execute(() -> {
            String text = null;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in != null) {
                    text = RepeaterImport.text(bytes(in));
                }
            } catch (IOException | SecurityException e) {
                Log.w(TAG, "Cannot read the chosen file", e);
            }
            String name = displayName(uri);
            List<ChannelMemory> stored = new MemoryStore(
                AppDatabase.getInstance(getApplicationContext())).all();
            String read = text;
            runOnUiThread(() -> {
                file = uri;
                show(name, read, stored, fresh);
            });
        });
    }

    private static byte[] bytes(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int count = in.read(buffer); count >= 0; count = in.read(buffer)) {
            out.write(buffer, 0, count);
            if (out.size() > MAX_BYTES) {
                throw new IOException("The file is too large");
            }
        }
        return out.toByteArray();
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(
                uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && cursor.getString(0) != null) {
                return cursor.getString(0);
            }
        } catch (SecurityException | IllegalArgumentException e) {
            Log.w(TAG, "Cannot name the chosen file", e);
        }
        return uri.getLastPathSegment() == null ? "" : uri.getLastPathSegment();
    }

    void show(String name, @Nullable String text, List<ChannelMemory> stored, boolean fresh) {
        csv = text;
        existing = stored;
        TextView fileName = findViewById(R.id.importFileName);
        fileName.setText(getString(R.string.file_name, name));
        fileName.setVisibility(View.VISIBLE);
        if (fresh) {
            int dot = name.lastIndexOf('.');
            groupChoice.show(MemoryOrder.groups(stored), dot > 0 ? name.substring(0, dot) : name);
        } else {
            // The fields restore what was chosen; only the choices need to come back.
            String chosen = groupChoice.group();
            groupChoice.show(MemoryOrder.groups(stored), chosen);
        }
        showPreview();
    }

    private String targetGroup() {
        return this.<CompoundButton>findViewById(R.id.importInGroup).isChecked() ? groupChoice.group() : "";
    }

    @Nullable
    private RepeaterImport.Tone tone() {
        if (!darc || !this.<CompoundButton>findViewById(R.id.importSetTone).isChecked()) {
            return null;
        }
        String hz = this.<EditText>findViewById(R.id.importTone).getText().toString();
        String length = this.<EditText>findViewById(R.id.importToneLength).getText().toString();
        int chosenHz = RepeaterImport.Tone.STANDARD.hz;
        for (int value : AccessTone.FREQUENCIES) {
            if (getString(R.string.access_tone_hz, value).equals(hz)) {
                chosenHz = value;
            }
        }
        int chosenLength = RepeaterImport.Tone.STANDARD.lengthMs;
        for (int value : AccessTone.LENGTHS_MS) {
            if (getString(R.string.access_tone_ms, value).equals(length)) {
                chosenLength = value;
            }
        }
        return new RepeaterImport.Tone(chosenHz, chosenLength);
    }

    private void showPreview() {
        boolean inGroup = this.<CompoundButton>findViewById(R.id.importInGroup).isChecked();
        findViewById(R.id.importGroupLayout).setVisibility(inGroup ? View.VISIBLE : View.GONE);
        if (inGroup) {
            groupChoice.showNewGroup();
        } else {
            findViewById(R.id.importNewGroupLayout).setVisibility(View.GONE);
        }
        boolean setTone = this.<CompoundButton>findViewById(R.id.importSetTone).isChecked();
        findViewById(R.id.importToneLayout).setVisibility(setTone ? View.VISIBLE : View.GONE);
        findViewById(R.id.importToneLengthLayout).setVisibility(setTone ? View.VISIBLE : View.GONE);

        preview = null; // Until the one for these choices is there.
        findViewById(R.id.importButton).setEnabled(false);
        int request = ++previewRequest;
        String text = csv;
        String group = targetGroup();
        if (text == null) {
            showResult(null, inGroup, group);
            return;
        }
        List<ChannelMemory> stored = existing;
        RepeaterImport.Tone chosenTone = tone();
        executor.execute(() -> {
            if (request != previewRequest) {
                return; // Typing went on.
            }
            RepeaterImport.Preview result = darc ? DarcImport.preview(text, group, stored, chosenTone)
                : RepeaterBookImport.preview(text, group, stored);
            runOnUiThread(() -> {
                if (request == previewRequest) {
                    showResult(result, inGroup, group);
                }
            });
        });
    }

    private void showResult(@Nullable RepeaterImport.Preview result, boolean inGroup, String group) {
        preview = result;
        TextView error = findViewById(R.id.importError);
        error.setVisibility(file != null && preview == null ? View.VISIBLE : View.GONE);
        error.setText(csv == null ? R.string.cannot_read_file
            : darc ? R.string.not_darc : R.string.not_repeaterbook);
        findViewById(R.id.importResult).setVisibility(preview == null ? View.GONE : View.VISIBLE);
        if (preview != null) {
            this.<TextView>findViewById(R.id.importSummary).setText(ImportText.summary(getResources(), preview));
        }
        findViewById(R.id.importButton).setEnabled(
            preview != null && !preview.isEmpty() && (!inGroup || !group.isEmpty()));
    }

    private void importMemories() {
        RepeaterImport.Preview chosen = preview;
        if (chosen == null) {
            return;
        }
        importing = true;
        findViewById(R.id.importButton).setEnabled(false);
        String message = ImportText.done(getResources(), chosen);
        executor.execute(() -> {
            new MemoryStore(AppDatabase.getInstance(getApplicationContext())).apply(chosen);
            runOnUiThread(() -> {
                Toast.makeText(getApplicationContext(), message, Toast.LENGTH_LONG).show();
                finish();
            });
        });
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putParcelable(STATE_FILE, file);
        outState.putBoolean(STATE_IMPORTING, importing);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }
}
