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

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowManager;
import android.widget.AutoCompleteTextView;
import android.widget.CompoundButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.ChannelMemory;
import com.vagell.kv4pht.memories.Coordinate;
import com.vagell.kv4pht.memories.MemoryOrder;
import com.vagell.kv4pht.memories.MemoryRules;
import com.vagell.kv4pht.memories.MemoryStore;
import com.vagell.kv4pht.radio.AccessTone;
import com.vagell.kv4pht.radio.RadioAudioService;
import com.vagell.kv4pht.radio.RadioServiceConnector;

import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Adds or edits a memory. */
public class AddEditMemoryActivity extends AppCompatActivity {
    public static final String EXTRA_GROUP = "selectedMemoryGroup";
    private static final String STATE_LOADED = "loaded";
    private static final int[] OFFSETS = {ChannelMemory.OFFSET_NONE, ChannelMemory.OFFSET_DOWN,
        ChannelMemory.OFFSET_UP};

    private boolean isAdd = true; // false means we're editing a memory, not adding
    private boolean isVhfRadio = true; // false means UHF radio
    private boolean loaded;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private ChannelMemory mMemory;
    private MainViewModel viewModel;
    private RadioServiceConnector serviceConnector;
    private RadioAudioService radioAudioService;
    private GroupChoice groupChoice;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        viewModel = new ViewModelProvider(this).get(MainViewModel.class);
        super.onCreate(savedInstanceState);
        if (NewerDataActivity.blocks(this)) return;
        serviceConnector = new RadioServiceConnector(this);
        setContentView(R.layout.activity_add_edit_memory);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        Bundle extras = getIntent().getExtras() == null ? new Bundle() : getIntent().getExtras();
        isAdd = !extras.containsKey("requestCode")
            || extras.getInt("requestCode") == MainActivity.REQUEST_ADD_MEMORY;
        isVhfRadio = extras.getBoolean("isVhfRadio", true);
        this.<TextView>findViewById(R.id.addEditToolbarTitle)
            .setText(isAdd ? R.string.add_memory_display : R.string.edit_memory);
        groupChoice = new GroupChoice(findViewById(R.id.editMemoryGroupTextInputEditText),
            findViewById(R.id.newGroupLayout), findViewById(R.id.editNewGroupTextInputEditText), true);
        populateChoices();
        // A recreated screen keeps what was typed.
        load(extras, savedInstanceState == null || !savedInstanceState.getBoolean(STATE_LOADED));
        watch(R.id.editFrequencyTextInputEditText, R.id.customOffsetTextInputEditText,
            R.id.editOffsetTextView);
    }

    private void populateChoices() {
        List<String> kinds = new ArrayList<>();
        for (String kind : MemoryKinds.ALL) {
            kinds.add(getString(MemoryKinds.name(kind)));
        }
        choices(R.id.editKindTextView, kinds);
        choices(R.id.editOffsetTextView, Arrays.asList(getString(R.string.offset_none),
            getString(R.string.offset_down), getString(R.string.offset_up)));
        choices(R.id.editToneTxTextView, ToneHelper.VALID_TONE_STRINGS);
        choices(R.id.editToneRxTextView, ToneHelper.VALID_TONE_STRINGS);
        choices(R.id.editAccessToneTextView, accessToneLabels());
        choices(R.id.editAccessToneLengthTextView, accessToneLengthLabels());
    }

    private List<String> accessToneLabels() {
        List<String> labels = new ArrayList<>();
        labels.add(getString(R.string.use_settings));
        labels.add(getString(R.string.access_tone_off));
        for (int hz : AccessTone.FREQUENCIES) {
            labels.add(getString(R.string.access_tone_hz, hz));
        }
        return labels;
    }

    private List<String> accessToneLengthLabels() {
        List<String> labels = new ArrayList<>();
        labels.add(getString(R.string.use_settings));
        for (int length : AccessTone.LENGTHS_MS) {
            labels.add(getString(R.string.access_tone_ms, length));
        }
        return labels;
    }

    private void choices(int viewId, List<String> items) {
        DropdownAdapter.set(findViewById(viewId), items);
    }

    /** Reads the memory and the groups; {@code fill} puts them into the fields. */
    private void load(Bundle extras, boolean fill) {
        executor.execute(() -> {
            MemoryStore store = new MemoryStore(viewModel.getAppDb());
            List<String> groups = MemoryOrder.groups(store.all());
            ChannelMemory memory = isAdd ? newMemory(extras)
                : viewModel.getAppDb().channelMemoryDao().getById(extras.getInt("memoryId"));
            runOnUiThread(() -> {
                if (memory == null) {
                    finish();
                    return;
                }
                mMemory = memory;
                String group = fill ? MemoryOrder.groupOf(memory) : groupChoice.group();
                groupChoice.show(groups, group);
                if (fill) {
                    show(memory, extras);
                }
                loaded = true;
                showNotes();
            });
        });
    }

    private ChannelMemory newMemory(Bundle extras) {
        ChannelMemory memory = new ChannelMemory();
        memory.name = extras.getString("name", "");
        memory.group = extras.getString(EXTRA_GROUP, "");
        memory.frequency = extras.getString("activeFrequencyStr", "");
        String offset = extras.getString("offset", "");
        memory.offset = "Down".equals(offset) ? ChannelMemory.OFFSET_DOWN
            : "Up".equals(offset) ? ChannelMemory.OFFSET_UP : ChannelMemory.OFFSET_NONE;
        memory.offsetKhz = isVhfRadio ? 600 : 5000;
        memory.txTone = extras.getString("tone", "None");
        memory.rxTone = "None";
        return memory;
    }

    private void show(ChannelMemory memory, Bundle extras) {
        text(R.id.editNameTextInputEditText, memory.name);
        choose(R.id.editKindTextView, getString(MemoryKinds.name(memory.kind)));
        text(R.id.editCommentTextInputEditText, memory.comment);
        text(R.id.editFrequencyTextInputEditText, memory.frequency);
        choose(R.id.editOffsetTextView, offsetLabel(memory.offset));
        text(R.id.customOffsetTextInputEditText, Integer.toString(memory.offsetKhz));
        choose(R.id.editToneTxTextView, memory.txTone == null ? "None" : memory.txTone);
        choose(R.id.editToneRxTextView, memory.rxTone == null ? "None" : memory.rxTone);
        this.<CompoundButton>findViewById(R.id.skipDuringScanSwitch).setChecked(memory.skipDuringScan);
        choose(R.id.editAccessToneTextView, memory.accessToneHz == null ? getString(R.string.use_settings)
            : memory.accessToneHz == 0 ? getString(R.string.access_tone_off)
            : getString(R.string.access_tone_hz, memory.accessToneHz));
        choose(R.id.editAccessToneLengthTextView, memory.accessToneLengthMs == null
            ? getString(R.string.use_settings)
            : getString(R.string.access_tone_ms, memory.accessToneLengthMs));
        char separator = DecimalFormatSymbols.getInstance().getDecimalSeparator();
        text(R.id.editLatitudeTextInputEditText, Coordinate.format(memory.latitude, separator));
        text(R.id.editLongitudeTextInputEditText, Coordinate.format(memory.longitude, separator));
    }

    private String offsetLabel(int offset) {
        return getString(offset == ChannelMemory.OFFSET_DOWN ? R.string.offset_down
            : offset == ChannelMemory.OFFSET_UP ? R.string.offset_up : R.string.offset_none);
    }

    private void text(int viewId, String value) {
        this.<TextInputEditText>findViewById(viewId).setText(value);
    }

    private void choose(int viewId, String value) {
        this.<AutoCompleteTextView>findViewById(viewId).setText(value, false);
    }

    private String entered(int viewId) {
        return this.<TextView>findViewById(viewId).getText().toString();
    }

    /** The place of the chosen text among the choices of a dropdown, or 0. */
    private int chosen(int viewId, List<String> choices) {
        return Math.max(0, choices.indexOf(entered(viewId)));
    }

    private int enteredOffset() {
        return OFFSETS[chosen(R.id.editOffsetTextView, Arrays.asList(getString(R.string.offset_none),
            getString(R.string.offset_down), getString(R.string.offset_up)))];
    }

    private void watch(int... viewIds) {
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                showNotes();
            }
        };
        for (int viewId : viewIds) {
            this.<TextView>findViewById(viewId).addTextChangedListener(watcher);
        }
    }

    /** Where the memory transmits, and whether the connected radio lists it. */
    private void showNotes() {
        int offset = enteredOffset();
        findViewById(R.id.customOffsetTextInputLayout)
            .setVisibility(offset == ChannelMemory.OFFSET_NONE ? View.GONE : View.VISIBLE);
        String frequency = MemoryRules.frequency(entered(R.id.editFrequencyTextInputEditText));
        int khz = MemoryRules.offsetKhz(entered(R.id.customOffsetTextInputEditText));
        ChannelMemory memory = new ChannelMemory();
        memory.frequency = frequency;
        memory.offset = offset;
        memory.offsetKhz = khz;
        note(R.id.transmitText, frequency == null || offset == ChannelMemory.OFFSET_NONE || khz < 0 ? null
            : getString(R.string.transmits_on, MemoryRules.format(MemoryRules.transmitFrequency(memory))));
        note(R.id.receptionNote, frequency == null ? null : receptionNote(memory));
    }

    private String receptionNote(ChannelMemory memory) {
        if (radioAudioService == null
                || radioAudioService.getRadioType() == RadioAudioService.RadioModuleType.UNKNOWN
                || MemoryRules.isReceivable(memory, radioAudioService.getMinRadioFreq(),
                    radioAudioService.getMaxRadioFreq())) {
            return null;
        }
        boolean uhf = radioAudioService.getRadioType() == RadioAudioService.RadioModuleType.UHF;
        return getString(R.string.reception_note, getString(uhf ? R.string.band_70cm : R.string.band_2m),
            getString(uhf ? R.string.band_2m : R.string.band_70cm));
    }

    private void note(int viewId, String text) {
        TextView view = findViewById(viewId);
        view.setText(text);
        view.setVisibility(text == null ? View.GONE : View.VISIBLE);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_LOADED, loaded);
    }

    @Override
    protected void onStart() {
        super.onStart();
        serviceConnector.bind(service -> {
            this.radioAudioService = service;
            runOnUiThread(this::showNotes);
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
        if (serviceConnector != null) serviceConnector.unbind();
    }

    @SuppressWarnings({"java:S1172", "javasecurity:S6384"}) // Called from XML; this only sets a fixed result code.
    public void cancelButtonClicked(View view) {
        setResult(Activity.RESULT_CANCELED);
        finish();
    }

    @SuppressWarnings({"java:S1172", "javasecurity:S6384"}) // Called from XML; result Intent is created locally.
    public void saveButtonClicked(View view) {
        if (!loaded || !validate()) {
            return;
        }
        ChannelMemory memory = mMemory;
        apply(memory);
        executor.execute(() -> {
            MemoryStore store = new MemoryStore(viewModel.getAppDb());
            Intent result = new Intent();
            if (isAdd) {
                store.insert(Collections.singletonList(memory));
            } else {
                store.update(memory);
                result.putExtra("memoryId", memory.memoryId);
            }
            setResult(Activity.RESULT_OK, result);
            finish();
        });
    }

    /** Marks the field with the first problem and shows it. */
    private boolean validate() {
        for (int layout : new int[] {R.id.nameLayout, R.id.frequencyLayout,
                R.id.customOffsetTextInputLayout, R.id.latitudeLayout, R.id.longitudeLayout}) {
            this.<TextInputLayout>findViewById(layout).setError(null);
        }
        MemoryRules.Problem problem = MemoryRules.problem(entered(R.id.editNameTextInputEditText),
            entered(R.id.editFrequencyTextInputEditText), enteredOffset(),
            entered(R.id.customOffsetTextInputEditText),
            Coordinate.parse(entered(R.id.editLatitudeTextInputEditText)),
            Coordinate.parse(entered(R.id.editLongitudeTextInputEditText)));
        if (problem == null) {
            return true;
        }
        switch (problem) {
            case NAME:
                error(R.id.nameLayout, R.string.error_name);
                break;
            case FREQUENCY:
                error(R.id.frequencyLayout, R.string.error_frequency);
                break;
            case OFFSET:
                error(R.id.customOffsetTextInputLayout, R.string.error_offset);
                break;
            case POSITION_PAIR:
                error(R.id.latitudeLayout, R.string.error_position_pair);
                break;
            case LATITUDE:
                error(R.id.latitudeLayout, R.string.error_latitude);
                break;
            default:
                error(R.id.longitudeLayout, R.string.error_longitude);
                break;
        }
        return false;
    }

    private void error(int layoutId, int message) {
        TextInputLayout layout = findViewById(layoutId);
        layout.setError(getString(message));
        layout.requestFocus();
        layout.requestRectangleOnScreen(new android.graphics.Rect(0, 0, layout.getWidth(), layout.getHeight()));
    }

    private void apply(ChannelMemory memory) {
        memory.name = entered(R.id.editNameTextInputEditText).trim();
        memory.kind = MemoryKinds.ALL[chosen(R.id.editKindTextView, kindNames())];
        memory.group = groupChoice.group();
        memory.comment = entered(R.id.editCommentTextInputEditText).trim();
        memory.frequency = MemoryRules.frequency(entered(R.id.editFrequencyTextInputEditText));
        memory.offset = enteredOffset();
        int khz = MemoryRules.offsetKhz(entered(R.id.customOffsetTextInputEditText));
        if (khz >= 0) {
            memory.offsetKhz = khz;
        }
        memory.txTone = entered(R.id.editToneTxTextView);
        memory.rxTone = entered(R.id.editToneRxTextView);
        memory.skipDuringScan = this.<CompoundButton>findViewById(R.id.skipDuringScanSwitch).isChecked();
        int tone = chosen(R.id.editAccessToneTextView, accessToneLabels());
        memory.accessToneHz = tone == 0 ? null : tone == 1 ? 0 : AccessTone.FREQUENCIES[tone - 2];
        int length = chosen(R.id.editAccessToneLengthTextView, accessToneLengthLabels());
        memory.accessToneLengthMs = length == 0 ? null : AccessTone.LENGTHS_MS[length - 1];
        memory.latitude = Coordinate.parse(entered(R.id.editLatitudeTextInputEditText));
        memory.longitude = Coordinate.parse(entered(R.id.editLongitudeTextInputEditText));
    }

    private List<String> kindNames() {
        List<String> names = new ArrayList<>();
        for (String kind : MemoryKinds.ALL) {
            names.add(getString(MemoryKinds.name(kind)));
        }
        return names;
    }
}
