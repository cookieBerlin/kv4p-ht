/*
kv4p HT (see http://kv4p.com)
Copyright (C) 2024 Vance Vagell

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/

package com.vagell.kv4pht.ui;

import android.app.Activity;
import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.ServiceConnection;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.IBinder;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.*;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import androidx.lifecycle.ViewModelProvider;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.slider.Slider;

import static com.google.android.material.snackbar.Snackbar.LENGTH_LONG;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.vagell.kv4pht.BuildConfig;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.AprsFeedPolicy;
import com.vagell.kv4pht.data.AppSetting;
import com.vagell.kv4pht.data.PhysicalButtonSetting;
import com.vagell.kv4pht.radio.AccessTone;
import com.vagell.kv4pht.radio.BeaconFrequency;
import com.vagell.kv4pht.diagnostics.LogActivity;
import com.vagell.kv4pht.radio.RadioAudioService;
import com.vagell.kv4pht.radio.TransmitPermission;
import com.vagell.kv4pht.repeaterbook.RepeaterBookTokenStore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public class SettingsActivity extends AppCompatActivity {
    private static final String TAG = SettingsActivity.class.getSimpleName();
    private static final int[] APRS_ICON_CHOICE_RESOURCES = {
            R.string.aprs_icon_phone, R.string.aprs_icon_person, R.string.aprs_icon_house,
            R.string.aprs_icon_bicycle, R.string.aprs_icon_car, R.string.aprs_icon_jeep,
            R.string.aprs_icon_truck, R.string.aprs_icon_motorcycle, R.string.aprs_icon_van,
            R.string.aprs_icon_rv, R.string.aprs_icon_18_wheeler, R.string.aprs_icon_glider,
            R.string.aprs_icon_small_aircraft, R.string.aprs_icon_helicopter,
            R.string.aprs_icon_sailboat, R.string.aprs_icon_motorboat
    };
    private static final APRSIconType[] APRS_ICON_TYPES = {
            APRSIconType.T_PHONE, APRSIconType.T_PERSON, APRSIconType.T_HOUSE,
            APRSIconType.T_BICYCLE, APRSIconType.T_CAR, APRSIconType.T_JEEP,
            APRSIconType.T_TRUCK, APRSIconType.T_MOTORCYCLE, APRSIconType.T_VAN,
            APRSIconType.T_RV, APRSIconType.T_18_WHEELER, APRSIconType.T_GLIDER,
            APRSIconType.T_SMALL_AIRCRAFT, APRSIconType.T_HELICOPTER,
            APRSIconType.T_SAILBOAT, APRSIconType.T_MOTORBOAT
    };
    private final ExecutorService threadPoolExecutor = Executors.newSingleThreadExecutor();
    private MainViewModel viewModel = null;
    private boolean hasHighLowPowerSwitch = false;
    private int firmwareVersion = -1;
    public static final String EXTRA_RF_POWER_HIGH = "rfPowerHigh";
    public static final String EXTRA_FREEDV_2400B_ENABLED = "freeDv2400bEnabled";
    public static final String EXTRA_BANDWIDTH = "bandwidth";
    public static final String EXTRA_SQUELCH = "squelch";
    public static final String EXTRA_FILTER_PRE = "filterPre";
    public static final String EXTRA_FILTER_HIGH = "filterHigh";
    public static final String EXTRA_FILTER_LOW = "filterLow";
    public static final String EXTRA_APRS_ICON = "aprsIcon";
    public static final String EXTRA_SHOW_BEACON = "showBeacon";

    private RadioAudioService radioAudioService = null;
    private boolean radioAudioServiceBound = false;
    private boolean doneClicked = false;
    private String repeaterBookApiKey = null;

    private int initialSquelch = 0;
    private boolean initialEmphasis = false;
    private boolean initialHighpass = false;
    private boolean initialLowpass = false;

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            radioAudioService = ((RadioAudioService.RadioBinder) service).getService();
            radioAudioServiceBound = true;
            Log.d(TAG, "RadioAudioService bound for live updates");
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            radioAudioService = null;
            radioAudioServiceBound = false;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (NewerDataActivity.blocks(this)) return;
        viewModel = new ViewModelProvider(this).get(MainViewModel.class);
        hasHighLowPowerSwitch = getIntent().getBooleanExtra("hasHighLowPowerSwitch", false);
        firmwareVersion = getIntent().getIntExtra("firmwareVersion", -1);

        initialSquelch = getIntent().getIntExtra(EXTRA_SQUELCH, 0);
        initialEmphasis = getIntent().getBooleanExtra(EXTRA_FILTER_PRE, false);
        initialHighpass = getIntent().getBooleanExtra(EXTRA_FILTER_HIGH, false);
        initialLowpass = getIntent().getBooleanExtra(EXTRA_FILTER_LOW, false);

        setContentView(R.layout.activity_settings);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        populateOriginalValues(() -> {
            attachListeners();
            attachLiveListeners();
        });
        populateBandwidths();
        populateMinFrequencies();
        populateMaxFrequencies();
        populateMicGainOptions();
        populateAprsOptions();
        populateAprsFrequencies();
        populateAccessToneOptions();
        populateAprsIcons();
        populateRadioOptions();
        populateVersions();
        populatePhysicalButtonOptions();
    }

    @Override
    protected void onStart() {
        super.onStart();
        try {
            Intent intent = new Intent(this, RadioAudioService.class);
            bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE);
        } catch (Exception e) {
            Log.e(TAG, "Error binding to RadioAudioService", e);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!doneClicked) {
            revertSettings();
        }
        if (radioAudioServiceBound) {
            unbindService(serviceConnection);
            radioAudioServiceBound = false;
        }
    }

    private void revertSettings() {
        if (radioAudioService != null && radioAudioService.isRadioConnected()) {
            radioAudioService.getRadioModule().beginUpdate();
            try {
                radioAudioService.getRadioModule().setSquelch(initialSquelch);
                radioAudioService.getRadioModule().setFilters(initialEmphasis, initialHighpass, initialLowpass);
            } finally {
                radioAudioService.getRadioModule().endUpdate();
            }
            Log.d(TAG, "Reverted radio settings");
        }
    }

    private void attachLiveListeners() {
        Slider squelchSlider = findViewById(R.id.squelchSlider);
        squelchSlider.addOnChangeListener((slider, value, fromUser) -> {
            if (fromUser && radioAudioService != null && radioAudioService.isRadioConnected()) {
                radioAudioService.getRadioModule().setSquelch((int) value);
            }
        });

        CompoundButton.OnCheckedChangeListener filterListener = (buttonView, isChecked) -> {
            if (radioAudioService != null && radioAudioService.isRadioConnected()) {
                applyFiltersLive();
            }
        };

        ((Switch) findViewById(R.id.emphasisSwitch)).setOnCheckedChangeListener(filterListener);
        ((Switch) findViewById(R.id.highpassSwitch)).setOnCheckedChangeListener(filterListener);
        ((Switch) findViewById(R.id.lowpassSwitch)).setOnCheckedChangeListener(filterListener);
    }

    private void applyFiltersLive() {
        boolean emphasis = ((Switch) findViewById(R.id.emphasisSwitch)).isChecked();
        boolean highpass = ((Switch) findViewById(R.id.highpassSwitch)).isChecked();
        boolean lowpass = ((Switch) findViewById(R.id.lowpassSwitch)).isChecked();
        radioAudioService.getRadioModule().setFilters(emphasis, highpass, lowpass);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        threadPoolExecutor.shutdown();
    }

    private void setDropdownOptions(int viewId, List<String> options) {
        this.<AutoCompleteTextView>findViewById(viewId)
            .setAdapter(new ArrayAdapter<>(this, R.layout.dropdown_item, options));
    }

    private void populateBandwidths() {
        setDropdownOptions(R.id.bandwidthTextView, List.of(getString(R.string.wide), getString(R.string.narrow)));
    }

    private void populateMinFrequencies() {
        setDropdownOptions(R.id.min2mFreqTextView, List.of("144MHz"));
        setDropdownOptions(R.id.min70cmFreqTextView, List.of("420MHz", "430MHz"));
    }

    private void populateMaxFrequencies() {
        setDropdownOptions(R.id.max2mFreqTextView, List.of("148MHz", "146MHz"));
        setDropdownOptions(R.id.max70cmFreqTextView, List.of("450MHz", "440MHz"));
    }

    private void populateMicGainOptions() {
        setDropdownOptions(R.id.micGainBoostTextView, List.of("None", "Low", "Med", "High"));
    }

    private void populateAprsOptions() {
        setDropdownOptions(R.id.aprsPositionAccuracyTextView, List.of("Exact", "Approx"));
        setDropdownOptions(R.id.aprsDestinationFilterTextView, List.of(
            getString(R.string.aprs_show_all), getString(R.string.aprs_only_mine)));
    }

    private void populateAccessToneOptions() {
        populateAccessTone(R.id.accessToneTextView, R.string.access_tone_hz, AccessTone.FREQUENCIES,
            AppSetting.SETTING_ACCESS_TONE_HZ, getString(R.string.access_tone_off));
        populateAccessTone(R.id.accessToneLengthTextView, R.string.access_tone_ms, AccessTone.LENGTHS_MS,
            AppSetting.SETTING_ACCESS_TONE_LENGTH_MS, null);
        populateAccessTone(R.id.accessToneWaitTextView, R.string.access_tone_ms, AccessTone.WAITS_MS,
            AppSetting.SETTING_ACCESS_TONE_WAIT_MS, null);
    }

    /** A dropdown of numbers; {@code off}, if given, is the first choice and stands for 0. */
    private void populateAccessTone(int viewId, int format, int[] values, String setting, String off) {
        List<String> labels = new ArrayList<>();
        List<String> stored = new ArrayList<>();
        if (off != null) {
            labels.add(off);
            stored.add("0");
        }
        for (int value : values) {
            labels.add(getString(format, value));
            stored.add(Integer.toString(value));
        }
        setDropdownOptions(viewId, labels);
        this.<AutoCompleteTextView>findViewById(viewId).setOnItemClickListener(
            (parent, view, position, id) -> saveAppSettingAsync(setting, stored.get(position)));
    }

    /** Scrolls to the beacon frequency, for those who come from the notice about it. */
    private void showBeaconSetting() {
        View field = findViewById(R.id.aprsVhfBeaconFreqTextView);
        field.post(() -> field.requestRectangleOnScreen(
            new Rect(0, 0, field.getWidth(), field.getHeight()), true));
    }

    private void showAccessTone(Map<String, String> settings) {
        AccessTone tone = AccessTone.fromSettings(settings.get(AppSetting.SETTING_ACCESS_TONE_HZ),
            settings.get(AppSetting.SETTING_ACCESS_TONE_LENGTH_MS),
            settings.get(AppSetting.SETTING_ACCESS_TONE_WAIT_MS));
        setDropdownValue(R.id.accessToneTextView, tone == null ? getString(R.string.access_tone_off)
            : getString(R.string.access_tone_hz, tone.frequency));
        // Length and wait can be set before a tone is chosen.
        AccessTone timing = AccessTone.fromSettings("1", settings.get(AppSetting.SETTING_ACCESS_TONE_LENGTH_MS),
            settings.get(AppSetting.SETTING_ACCESS_TONE_WAIT_MS));
        setDropdownValue(R.id.accessToneLengthTextView, getString(R.string.access_tone_ms, timing.lengthMs));
        setDropdownValue(R.id.accessToneWaitTextView, getString(R.string.access_tone_ms, timing.waitMs));
    }

    private void populateAprsFrequencies() {
        setDropdownOptions(R.id.aprsVhfBeaconFreqTextView, List.of(
            getString(R.string.current),
            getString(R.string.freq_144_3900),
            getString(R.string.freq_144_5750),
            getString(R.string.freq_144_6400),
            getString(R.string.freq_144_6600),
            getString(R.string.freq_144_8000),
            getString(R.string.freq_145_1750),
            getString(R.string.freq_145_8250)
        ));
        setDropdownOptions(R.id.aprsUhfBeaconFreqTextView, List.of(
            getString(R.string.current),
            getString(R.string.freq_432_5000),
            getString(R.string.freq_432_5750),
            getString(R.string.freq_433_8000),
            getString(R.string.freq_439_1000)
        ));
    }

    private void populateAprsIcons() {
        setDropdownOptions(R.id.aprsIconTextView, List.of(
                getString(R.string.aprs_icon_phone),
                getString(R.string.aprs_icon_person),
                getString(R.string.aprs_icon_house),
                getString(R.string.aprs_icon_bicycle),
                getString(R.string.aprs_icon_car),
                getString(R.string.aprs_icon_jeep),
                getString(R.string.aprs_icon_truck),
                getString(R.string.aprs_icon_motorcycle),
                getString(R.string.aprs_icon_van),
                getString(R.string.aprs_icon_rv),
                getString(R.string.aprs_icon_18_wheeler),
                getString(R.string.aprs_icon_glider),
                getString(R.string.aprs_icon_small_aircraft),
                getString(R.string.aprs_icon_helicopter),
                getString(R.string.aprs_icon_sailboat),
                getString(R.string.aprs_icon_motorboat)
        ));
    }

    private void populateRadioOptions() {
        setDropdownOptions(R.id.voiceModeTextView,
            Arrays.asList(getResources().getStringArray(R.array.voice_mode_options)));

        AutoCompleteTextView rfPowerTextView = findViewById(R.id.rfPowerTextView);
        rfPowerTextView.setThreshold(1);
        if (hasHighLowPowerSwitch) {
            rfPowerTextView.setEnabled(true);
            rfPowerTextView.setFocusable(true);
            rfPowerTextView.setClickable(true);
            setDropdownOptions(R.id.rfPowerTextView, Arrays.asList(getResources().getStringArray(R.array.rf_power_options)));
        } else {
            rfPowerTextView.setEnabled(false);
            rfPowerTextView.setFocusable(false);
            rfPowerTextView.setClickable(false);
            rfPowerTextView.setAdapter(null);
            // Set default text to first item
            rfPowerTextView.setText(getResources().getStringArray(R.array.rf_power_options)[0], false);
        }
    }

    private void populateVersions() {
        TextView appVersionTextView = findViewById(R.id.settings_app_version);
        appVersionTextView.setText(appVersionTextView.getText() + " " + BuildConfig.VERSION_NAME);

        TextView firmwareVersionTextView = findViewById(R.id.settings_firmware_version);
        firmwareVersionTextView.setText(firmwareVersionTextView.getText() + " " +
                (firmwareVersion == -1 ? "unknown" : Integer.toString(firmwareVersion)));
    }

    private void setTextIfPresent(Map<String, String> settings, String key, int viewId) {
        if (settings.containsKey(key)) {
            this.<TextInputEditText>findViewById(viewId).setText(settings.get(key));
        }
    }

    private void setSwitchIfPresent(Map<String, String> settings, String key, int viewId) {
        if (settings.containsKey(key)) {
            this.<Switch>findViewById(viewId).setChecked(Boolean.parseBoolean(settings.get(key)));
        }
    }

    private void setDropdownIfPresent(Map<String, String> settings, String key, int viewId) {
        if (settings.containsKey(key)) {
            setDropdownValue(viewId, settings.get(key));
        }
    }

    private void setDropdownValue(int viewId, String value) {
        this.<AutoCompleteTextView>findViewById(viewId).setText(value, false);
    }

    /** Shows the frequency beacons go to, without storing it as the user's choice. */
    private void showBeaconFrequency(int viewId, int hintId, String frequency) {
        if (frequency == null) {
            setDropdownValue(viewId, getString(R.string.beacon_frequency_not_set));
        } else if (BeaconFrequency.isTunedChannel(frequency)) {
            setDropdownValue(viewId, getString(R.string.current));
        } else {
            setDropdownValue(viewId, frequency);
        }
        showBeaconHint(hintId, frequency);
    }

    private void showBeaconHint(int hintId, String frequency) {
        TextView hint = findViewById(hintId);
        if (frequency == null) {
            hint.setText(R.string.beacon_frequency_missing);
        } else if (BeaconFrequency.isTunedChannel(frequency)) {
            hint.setText(R.string.beacon_tuned_channel_warning);
        }
        hint.setVisibility(frequency == null || BeaconFrequency.isTunedChannel(frequency)
            ? View.VISIBLE : View.GONE);
    }

    private void setDropdownIfPresent(Map<String, String> settings, String key, int viewId, String suffix) {
        if (settings.containsKey(key)) {
            this.<AutoCompleteTextView>findViewById(viewId)
                .setText(String.format("%s%s", settings.get(key), suffix), false);
        }
    }

    private void populateOriginalValues(Runnable callback) {
        threadPoolExecutor.execute(() -> {
            final Map<String, String> settings = viewModel.getAppDb().appSettingDao().getAll().stream()
                .collect(Collectors.toMap(AppSetting::getName, AppSetting::getValue));
            runOnUiThread(() -> {
                String mhz = getString(R.string.mhz);
                setTextIfPresent(settings, AppSetting.SETTING_CALLSIGN, R.id.callsignTextInputEditText);
                setSwitchIfPresent(settings, AppSetting.SETTING_LISTEN_ONLY, R.id.listenOnlySwitch);
                setSwitchIfPresent(settings, AppSetting.SETTING_APRS_ENABLED, R.id.aprsPageSwitch);
                showStationWarning();
                showAprsSection();
                setSwitchIfPresent(settings, AppSetting.SETTING_STICKY_PTT, R.id.stickyPTTSwitch);
                setPhysicalButtonAction(R.id.physicalButton1Action,
                    settings.get(PhysicalButtonSetting.BUTTON_1));
                setPhysicalButtonAction(R.id.physicalButton2Action,
                    settings.get(PhysicalButtonSetting.BUTTON_2));
                setSwitchIfPresent(settings, AppSetting.SETTING_DISABLE_ANIMATIONS, R.id.noAnimationsSwitch);
                setSwitchIfPresent(settings, AppSetting.SETTING_APRS_BEACON_POSITION, R.id.aprsPositionSwitch);
                String vhfBeaconFrequency = settings.get(AppSetting.SETTING_APRS_VHF_BEACON_FREQUENCY);
                if (vhfBeaconFrequency == null) {
                    // Fall back to the pre-split setting for databases that have not migrated yet.
                    vhfBeaconFrequency = settings.get(AppSetting.SETTING_APRS_BEACON_FREQUENCY);
                }
                showBeaconFrequency(R.id.aprsVhfBeaconFreqTextView, R.id.aprsVhfBeaconHint,
                    BeaconFrequency.resolve(vhfBeaconFrequency, RadioAudioService.RadioModuleType.VHF));
                showBeaconFrequency(R.id.aprsUhfBeaconFreqTextView, R.id.aprsUhfBeaconHint,
                    BeaconFrequency.resolve(settings.get(AppSetting.SETTING_APRS_UHF_BEACON_FREQUENCY),
                        RadioAudioService.RadioModuleType.UHF));
                showAccessTone(settings);
                if (getIntent().getBooleanExtra(EXTRA_SHOW_BEACON, false)) {
                    showBeaconSetting();
                }
                setDropdownIfPresent(settings, AppSetting.SETTING_APRS_POSITION_ACCURACY, R.id.aprsPositionAccuracyTextView);
                setDropdownIfPresent(settings, AppSetting.SETTING_APRS_ICON, R.id.aprsIconTextView);
                this.<AutoCompleteTextView>findViewById(R.id.aprsDestinationFilterTextView).setText(
                    destinationFilterLabel(
                        settings.get(AppSetting.SETTING_APRS_DESTINATION_FILTER)), false);
                this.<Switch>findViewById(R.id.aprsRetryMessagesSwitch).setChecked(
                    Boolean.parseBoolean(settings.getOrDefault(
                        AppSetting.SETTING_APRS_RETRY_MESSAGES, "true")));
                setSwitchIfPresent(settings, AppSetting.SETTING_DIGIPEAT_PACKETS, R.id.digipeatPacketsSwitch);
                setSwitchIfPresent(settings, AppSetting.SETTING_APRS_IGATE, R.id.aprsIgateSwitch);
                setSwitchIfPresent(settings, AppSetting.SETTING_APRS_IS_DISPLAY,
                    R.id.aprsIsDisplaySwitch);
                setRadioSettingsFromIntent();
                setDropdownIfPresent(settings, AppSetting.SETTING_MIN_2_M_TX_FREQ, R.id.min2mFreqTextView, mhz);
                setDropdownIfPresent(settings, AppSetting.SETTING_MAX_2_M_TX_FREQ, R.id.max2mFreqTextView, mhz);
                setDropdownIfPresent(settings, AppSetting.SETTING_MIN_70_CM_TX_FREQ, R.id.min70cmFreqTextView, mhz);
                setDropdownIfPresent(settings, AppSetting.SETTING_MAX_70_CM_TX_FREQ, R.id.max70cmFreqTextView, mhz);
                setDropdownIfPresent(settings, AppSetting.SETTING_MIC_GAIN_BOOST, R.id.micGainBoostTextView);
                String savedApiKey = settings.get(AppSetting.SETTING_REPEATERBOOK_API_TOKEN);
                repeaterBookApiKey = (savedApiKey == null || savedApiKey.trim().isEmpty())
                        ? null : savedApiKey.trim();
                callback.run();
            });
        });
    }

    private void setRadioSettingsFromIntent() {
        this.<Slider>findViewById(R.id.squelchSlider).setValue(getIntent().getIntExtra(EXTRA_SQUELCH, 0));
        this.<Switch>findViewById(R.id.emphasisSwitch).setChecked(getIntent().getBooleanExtra(EXTRA_FILTER_PRE, false));
        this.<Switch>findViewById(R.id.highpassSwitch).setChecked(getIntent().getBooleanExtra(EXTRA_FILTER_HIGH, false));
        this.<Switch>findViewById(R.id.lowpassSwitch).setChecked(getIntent().getBooleanExtra(EXTRA_FILTER_LOW, false));
        this.<AutoCompleteTextView>findViewById(R.id.bandwidthTextView)
            .setText(getIntent().getStringExtra(EXTRA_BANDWIDTH) != null ? getIntent().getStringExtra(EXTRA_BANDWIDTH) : getString(R.string.wide), false);

        String[] powerOptions = getResources().getStringArray(R.array.rf_power_options);
        if (powerOptions.length > 0) {
            this.<AutoCompleteTextView>findViewById(R.id.rfPowerTextView)
                .setText(powerOptions[getIntent().getBooleanExtra(EXTRA_RF_POWER_HIGH, true) ? 0 : Math.min(1, powerOptions.length - 1)], false);
        }

        String[] voiceModeOptions = getResources().getStringArray(R.array.voice_mode_options);
        if (voiceModeOptions.length > 0) {
            this.<AutoCompleteTextView>findViewById(R.id.voiceModeTextView)
                .setText(voiceModeOptions[getIntent().getBooleanExtra(EXTRA_FREEDV_2400B_ENABLED, false)
                    ? Math.min(1, voiceModeOptions.length - 1) : 0], false);
        }
    }

    private String destinationFilterLabel(String value) {
        if (value != null && AprsFeedPolicy.DESTINATION_MINE.equalsIgnoreCase(value)) {
            return getString(R.string.aprs_only_mine);
        }
        return getString(R.string.aprs_show_all);
    }

    public void closedCaptionsButtonClicked(View view) { // NOSONAR S1172: XML onClick signature requires View.
        try {
            startActivity(new Intent("com.android.settings.action.live_caption"));
        } catch (ActivityNotFoundException anfe) {
            CharSequence snackbarMsg = "This phone model doesn't support closed captions";
            Snackbar ccSnackbar = Snackbar.make(findViewById(R.id.settingsTopLevelView), snackbarMsg, LENGTH_LONG)
                    .setBackgroundTint(Color.rgb(140, 20, 0)).setActionTextColor(Color.WHITE).setTextColor(Color.WHITE);

            // Make the text of the snackbar larger.
            TextView snackbarActionTextView = (TextView) ccSnackbar.getView().findViewById(com.google.android.material.R.id.snackbar_action);
            snackbarActionTextView.setTextSize(20);
            TextView snackbarTextView = ccSnackbar.getView().findViewById(com.google.android.material.R.id.snackbar_text);
            snackbarTextView.setTextSize(20);

            ccSnackbar.show();
        }
    }

    public void doneButtonClicked(View view) { // NOSONAR S1172: XML onClick signature requires View.
        doneClicked = true;
        Intent data = new Intent()
            .putExtra(EXTRA_RF_POWER_HIGH, isHighPowerSelected())
            .putExtra(EXTRA_FREEDV_2400B_ENABLED, isFreeDv2400bSelected())
            .putExtra(EXTRA_BANDWIDTH, this.<AutoCompleteTextView>findViewById(R.id.bandwidthTextView).getText().toString().trim())
            .putExtra(EXTRA_SQUELCH, (int) this.<Slider>findViewById(R.id.squelchSlider).getValue())
            .putExtra(EXTRA_FILTER_PRE, this.<Switch>findViewById(R.id.emphasisSwitch).isChecked())
            .putExtra(EXTRA_FILTER_HIGH, this.<Switch>findViewById(R.id.highpassSwitch).isChecked())
            .putExtra(EXTRA_FILTER_LOW, this.<Switch>findViewById(R.id.lowpassSwitch).isChecked());
        setResult(Activity.RESULT_OK, data);
        finish();
    }

    private boolean isHighPowerSelected() {
        String[] powerOptions = getResources().getStringArray(R.array.rf_power_options);
        String selected = this.<AutoCompleteTextView>findViewById(R.id.rfPowerTextView).getText().toString().trim();
        return powerOptions.length == 0 || selected.equals(powerOptions[0]);
    }

    private boolean isFreeDv2400bSelected() {
        String[] voiceModeOptions = getResources().getStringArray(R.array.voice_mode_options);
        String selected = this.<AutoCompleteTextView>findViewById(R.id.voiceModeTextView).getText().toString().trim();
        return voiceModeOptions.length > 1 && selected.equals(voiceModeOptions[1]);
    }

    private void attachTextView(int viewId, Consumer<String> onTextChanged) {
        TextView view = findViewById(viewId);
        view.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                // NOOP
            }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                // NOOP
            }
            @Override public void afterTextChanged(Editable s) {
                onTextChanged.accept(s.toString().trim());
            }
        });
    }

    private String extractPrefix(String text) {
        return (text != null && text.length() >= 3) ? text.substring(0, 3) : text;
    }

    private void attachSwitch(int id, Consumer<Boolean> onChange) {
        ((Switch) findViewById(id)).setOnCheckedChangeListener((buttonView, isChecked) -> onChange.accept(isChecked));
    }

    private void populatePhysicalButtonOptions() {
        List<String> actions = List.of(
            getString(R.string.physical_button_ptt),
            getString(R.string.physical_button_open_sq),
            getString(R.string.physical_button_beacon));
        setDropdownOptions(R.id.physicalButton1Action, actions);
        setDropdownOptions(R.id.physicalButton2Action, actions);
    }

    private void setPhysicalButtonAction(int id, String action) {
        int label = R.string.physical_button_ptt;
        if (PhysicalButtonSetting.OPEN_SQ.equals(action)) {
            label = R.string.physical_button_open_sq;
        } else if (PhysicalButtonSetting.BEACON.equals(action)) {
            label = R.string.physical_button_beacon;
        }
        this.<AutoCompleteTextView>findViewById(id).setText(
            getString(label), false);
    }

    private void attachPhysicalButtonAction(int id, String setting) {
        this.<AutoCompleteTextView>findViewById(id).setOnItemClickListener((parent, view, position, itemId) -> {
            String action = PhysicalButtonSetting.PTT;
            if (position == 1) {
                action = PhysicalButtonSetting.OPEN_SQ;
            } else if (position == 2) {
                action = PhysicalButtonSetting.BEACON;
            }
            saveAppSettingAsync(setting, action);
        });
    }

    private void attachListeners() {
        attachTextView(R.id.callsignTextInputEditText, text -> setCallsign(text.toUpperCase()));
        attachSwitch(R.id.listenOnlySwitch, this::setListenOnly);
        attachSwitch(R.id.aprsPageSwitch, this::setAprsPage);
        attachTextView(R.id.aprsPositionAccuracyTextView, this::setAprsPositionAccuracy);
        attachTextView(R.id.aprsIconTextView, this::setAprsIcon);
        attachTextView(R.id.aprsDestinationFilterTextView, this::setAprsDestinationFilter);
        attachSwitch(R.id.aprsRetryMessagesSwitch, this::setAprsRetryMessages);
        attachTextView(R.id.min2mFreqTextView, text -> setMin2mTxFreq(extractPrefix(text)));
        attachTextView(R.id.max2mFreqTextView, text -> setMax2mTxFreq(extractPrefix(text)));
        attachTextView(R.id.min70cmFreqTextView, text -> setMin70cmTxFreq(extractPrefix(text)));
        attachTextView(R.id.max70cmFreqTextView, text -> setMax70cmTxFreq(extractPrefix(text)));
        attachTextView(R.id.micGainBoostTextView, this::setMicGainBoost);
        attachSwitch(R.id.stickyPTTSwitch, this::setStickyPTT);
        attachPhysicalButtonAction(R.id.physicalButton1Action, PhysicalButtonSetting.BUTTON_1);
        attachPhysicalButtonAction(R.id.physicalButton2Action, PhysicalButtonSetting.BUTTON_2);
        attachSwitch(R.id.noAnimationsSwitch, this::setNoAnimations);
        attachSwitch(R.id.aprsPositionSwitch, this::setAprsBeaconPosition);
        attachTextView(R.id.aprsVhfBeaconFreqTextView, this::setAprsVhfBeaconFrequency);
        attachTextView(R.id.aprsUhfBeaconFreqTextView, this::setAprsUhfBeaconFrequency);
        attachSwitch(R.id.digipeatPacketsSwitch, this::setDigipeatPackets);
        attachSwitch(R.id.aprsIgateSwitch, this::setAprsIgate);
        attachSwitch(R.id.aprsIsDisplaySwitch, this::setAprsIsDisplay);
    }

    private void saveAppSettingAsync(String key, String value) {
        threadPoolExecutor.execute(() -> viewModel.getAppDb().saveAppSetting(key, value));
    }

    private void setAprsBeaconPosition(boolean enabled) {
        saveAppSettingAsync(AppSetting.SETTING_APRS_BEACON_POSITION, Boolean.toString(enabled));
        if (enabled && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        if (radioAudioService != null) {
            radioAudioService.setAprsBeaconPosition(enabled);
        }
    }

    private void setAprsVhfBeaconFrequency(String freq) {
        String frequency = normalizeBeaconFrequency(freq);
        showBeaconHint(R.id.aprsVhfBeaconHint, frequency);
        saveAppSettingAsync(AppSetting.SETTING_APRS_VHF_BEACON_FREQUENCY, frequency);
        if (radioAudioService != null) {
            radioAudioService.setAprsVhfBeaconFrequency(frequency);
        }
    }

    private void setAprsUhfBeaconFrequency(String freq) {
        String frequency = normalizeBeaconFrequency(freq);
        showBeaconHint(R.id.aprsUhfBeaconHint, frequency);
        saveAppSettingAsync(AppSetting.SETTING_APRS_UHF_BEACON_FREQUENCY, frequency);
        if (radioAudioService != null) {
            radioAudioService.setAprsUhfBeaconFrequency(frequency);
        }
    }

    private String normalizeBeaconFrequency(String freq) {
        return getString(R.string.current).equals(freq) ? BeaconFrequency.TUNED : freq;
    }

    private void setAprsPositionAccuracy(String accuracy) {
        saveAppSettingAsync(AppSetting.SETTING_APRS_POSITION_ACCURACY, accuracy);
        if (radioAudioService != null) {
            radioAudioService.setAprsPositionAccuracy(accuracy.equals(getString(R.string.exact))
                ? RadioAudioService.APRS_POSITION_EXACT
                : RadioAudioService.APRS_POSITION_APPROX);
        }
    }

    private void setAprsIcon(String icon) {
        saveAppSettingAsync(AppSetting.SETTING_APRS_ICON, icon);
        if (radioAudioService != null) {
            radioAudioService.setAprsPositionIcon(getAPRSIconFromSettingChoice(getResources(), icon));
        }
    }

    private void setAprsDestinationFilter(String destinationFilter) {
        String value = getString(R.string.aprs_only_mine).equals(destinationFilter)
            ? AprsFeedPolicy.DESTINATION_MINE : AprsFeedPolicy.DESTINATION_ALL;
        saveAppSettingAsync(AppSetting.SETTING_APRS_DESTINATION_FILTER, value);
        if (radioAudioService != null) {
            radioAudioService.setAprsDestinationFilter(value);
        }
    }

    private void setAprsRetryMessages(boolean enabled) {
        saveAppSettingAsync(AppSetting.SETTING_APRS_RETRY_MESSAGES, Boolean.toString(enabled));
        if (radioAudioService != null) radioAudioService.setAprsRetryMessagesEnabled(enabled);
    }

    private void setAprsIgate(boolean enabled) {
        saveAppSettingAsync(AppSetting.SETTING_APRS_IGATE, Boolean.toString(enabled));
        if (radioAudioService != null) radioAudioService.setAprsIgateEnabled(enabled);
    }

    private void setAprsIsDisplay(boolean enabled) {
        saveAppSettingAsync(AppSetting.SETTING_APRS_IS_DISPLAY, Boolean.toString(enabled));
        if (radioAudioService != null) radioAudioService.setAprsIsDisplayEnabled(enabled);
    }

    private void setMin2mTxFreq(String freq) {
        saveAppSettingAsync(AppSetting.SETTING_MIN_2_M_TX_FREQ, freq);
    }

    private void setMax2mTxFreq(String freq) {
        saveAppSettingAsync(AppSetting.SETTING_MAX_2_M_TX_FREQ, freq);
    }

    private void setMin70cmTxFreq(String freq) {
        saveAppSettingAsync(AppSetting.SETTING_MIN_70_CM_TX_FREQ, freq);
    }

    private void setMax70cmTxFreq(String freq) {
        saveAppSettingAsync(AppSetting.SETTING_MAX_70_CM_TX_FREQ, freq);
    }

    private void setMicGainBoost(String level) {
        saveAppSettingAsync(AppSetting.SETTING_MIC_GAIN_BOOST, level);
    }

    private void setRepeaterBookApiKey(String apiKey) {
        String trimmedKey = apiKey == null ? "" : apiKey.trim();
        repeaterBookApiKey = trimmedKey.isEmpty() ? null : trimmedKey;
        threadPoolExecutor.execute(() -> {
            if (trimmedKey.isEmpty()) {
                RepeaterBookTokenStore.clearToken(viewModel.getAppDb());
            } else {
                RepeaterBookTokenStore.saveToken(viewModel.getAppDb(), trimmedKey);
            }
        });
    }

    public void manageMemoriesButtonClicked(View view) { // NOSONAR S1172: XML onClick signature requires View.
        startActivity(new Intent(this, ManageMemoriesActivity.class));
    }

    /**
     * Shows a dialog for viewing and editing the RepeaterBook API key. The key is
     * stored in Room like every other setting, so it can be copied to another device.
     */
    public void repeaterBookApiKeyButtonClicked(View view) { // NOSONAR S1172: XML onClick signature requires View.
        View content = getLayoutInflater().inflate(R.layout.dialog_repeaterbook_api_key, null);
        TextInputEditText apiKeyEditText = content.findViewById(R.id.repeaterBookApiKeyEditText);
        apiKeyEditText.setText(repeaterBookApiKey == null ? "" : repeaterBookApiKey);

        AlertDialog apiKeyDialog = new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.repeaterbook_api_key)
            .setView(content)
            .setNegativeButton(R.string.cancel_display, (dialog, which) -> dialog.dismiss())
            .setPositiveButton(R.string.save_display, (dialog, which) -> {
                CharSequence editedKey = apiKeyEditText.getText();
                setRepeaterBookApiKey(editedKey == null ? "" : editedKey.toString());
            })
            .create();

        // Let the dialog fill the screen width so a full API key fits on one line.
        apiKeyDialog.setOnShowListener(dialog -> {
            Window window = apiKeyDialog.getWindow();
            if (window != null) {
                window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.WRAP_CONTENT);
            }
        });
        apiKeyDialog.show();
    }

    private void setCallsign(String callsign) {
        saveAppSettingAsync(AppSetting.SETTING_CALLSIGN, callsign);
        applyStation();
    }

    public void whatsNewClicked(View view) { // NOSONAR S1172: XML onClick signature requires View.
        startActivity(new Intent(this, ChangelogActivity.class));
    }

    public void loggingClicked(View view) { // NOSONAR S1172: XML onClick signature requires View.
        startActivity(new Intent(this, LogActivity.class));
    }

    private void setListenOnly(boolean listenOnly) {
        saveAppSettingAsync(AppSetting.SETTING_LISTEN_ONLY, Boolean.toString(listenOnly));
        applyStation();
    }

    /** At once, so that removing the callsign or listening only ends a transmission. */
    private void applyStation() {
        showStationWarning();
        if (radioAudioService != null) {
            radioAudioService.setStation(enteredCallsign(), isListenOnlyChecked());
        }
    }

    private String enteredCallsign() {
        return String.valueOf(this.<TextInputEditText>findViewById(R.id.callsignTextInputEditText).getText());
    }

    private boolean isListenOnlyChecked() {
        return this.<Switch>findViewById(R.id.listenOnlySwitch).isChecked();
    }

    private void showStationWarning() {
        findViewById(R.id.stationWarning).setVisibility(
            TransmitPermission.needsStationSetup(enteredCallsign(), isListenOnlyChecked())
                ? View.VISIBLE : View.GONE);
    }

    private void setAprsPage(boolean enabled) {
        saveAppSettingAsync(AppSetting.SETTING_APRS_ENABLED, Boolean.toString(enabled));
        showAprsSection();
        if (radioAudioService != null) {
            radioAudioService.setAprsEnabled(enabled);
        }
    }

    private void showAprsSection() {
        findViewById(R.id.aprsSettingsSection).setVisibility(
            this.<Switch>findViewById(R.id.aprsPageSwitch).isChecked() ? View.VISIBLE : View.GONE);
    }

    private void setStickyPTT(boolean enabled) {
        saveAppSettingAsync(AppSetting.SETTING_STICKY_PTT, Boolean.toString(enabled));
    }

    private void setNoAnimations(boolean enabled) {
        saveAppSettingAsync(AppSetting.SETTING_DISABLE_ANIMATIONS, Boolean.toString(enabled));
    }

    private void setDigipeatPackets(boolean enabled) {
        saveAppSettingAsync(AppSetting.SETTING_DIGIPEAT_PACKETS, Boolean.toString(enabled));
        if (radioAudioService != null) {
            radioAudioService.setDigipeatPackets(enabled);
        }
    }

    public static APRSIconType getAPRSIconFromSettingChoice(Resources resources, String choice) {
        if (choice != null) {
            for (int i = 0; i < APRS_ICON_CHOICE_RESOURCES.length; i++) {
                if (resources.getString(APRS_ICON_CHOICE_RESOURCES[i]).equals(choice)) {
                    return APRS_ICON_TYPES[i];
                }
            }
        }
        return APRSIconType.T_PHONE;
    }
}
