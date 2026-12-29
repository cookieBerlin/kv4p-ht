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

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.slider.Slider;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.AppSetting;
import com.vagell.kv4pht.data.ChannelMemory;
import com.vagell.kv4pht.memories.AccessToneChoice;
import com.vagell.kv4pht.radio.AccessTone;
import com.vagell.kv4pht.radio.AccessToneSession;
import com.vagell.kv4pht.radio.AprsIndicator;
import com.vagell.kv4pht.radio.BeaconNotice;
import com.vagell.kv4pht.radio.FrequencyStepper;
import com.vagell.kv4pht.radio.MemoryStepper;
import com.vagell.kv4pht.radio.RadioAudioService;
import com.vagell.kv4pht.radio.RadioIndicator;
import com.vagell.kv4pht.radio.RadioMode;
import com.vagell.kv4pht.radio.VfoState;

import java.util.List;
import java.util.Map;

/**
 * The controls of the home screen for VFO A/B, up and down, squelch, the access tone and the two
 * lights. Call it on the main thread; {@link #refresh()} may be called from any.
 */
class MainRadioControls {
    /** What the controls need from the screen around them. */
    interface Host {
        @Nullable RadioAudioService service();
        /** -1 in VFO mode. */
        int activeMemoryId();
        String activeFrequency();
        List<ChannelMemory> shownMemories();
        /** Null in VFO mode. */
        @Nullable default ChannelMemory activeMemory() {
            for (ChannelMemory memory : shownMemories()) {
                if (memory.memoryId == activeMemoryId()) return memory;
            }
            return null;
        }
        void tuneToMemory(ChannelMemory memory);
        void stopScanning();
        void saveSetting(String name, String value);
        void showMessage(String message);
        void showBeaconNotice();
    }

    private final Activity activity;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final VfoState vfo = new VfoState();
    private final AprsIndicator aprs = new AprsIndicator();
    private final MaterialButton vfoA;
    private final MaterialButton vfoB;
    private final View stepDown;
    private final View stepUp;
    private final Slider squelch;
    private final TextView squelchValue;
    private final TextView radioLight;
    private final TextView aprsLight;
    private final MaterialButton toneButton;
    private boolean draggingSquelch;
    private boolean txActive;
    private boolean squelched;
    private boolean aprsEnabled = true;
    private boolean beaconing;
    private boolean digipeating;
    private boolean seedPending;
    private boolean beaconNoticeShown;
    private String toneHz;
    private String toneLengthMs;
    private String toneWaitMs;

    MainRadioControls(Activity activity, Host host) {
        this.activity = activity;
        this.host = host;
        vfoA = activity.findViewById(R.id.vfoAButton);
        vfoB = activity.findViewById(R.id.vfoBButton);
        stepDown = activity.findViewById(R.id.stepDownButton);
        stepUp = activity.findViewById(R.id.stepUpButton);
        squelch = activity.findViewById(R.id.homeSquelchSlider);
        squelchValue = activity.findViewById(R.id.squelchValue);
        radioLight = activity.findViewById(R.id.moduleStateLabel);
        aprsLight = activity.findViewById(R.id.aprsIndicator);
        toneButton = activity.findViewById(R.id.toneButton);
        attachListeners();
        MainLayout.apply(activity);
        render();
    }

    private void attachListeners() {
        vfoA.setOnClickListener(v -> selectVfo(VfoState.Slot.A));
        vfoB.setOnClickListener(v -> selectVfo(VfoState.Slot.B));
        HoldToRepeat.attach(stepDown, () -> step(-1));
        HoldToRepeat.attach(stepUp, () -> step(1));
        squelch.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override public void onStartTrackingTouch(Slider slider) {
                draggingSquelch = true;
            }

            @Override public void onStopTrackingTouch(Slider slider) {
                draggingSquelch = false;
                applySquelch((int) slider.getValue());
            }
        });
        squelch.addOnChangeListener((slider, value, fromUser) -> {
            if (!fromUser) return;
            showSquelch((int) value);
            // Keyboard and accessibility changes come without a touch to release.
            if (!draggingSquelch) applySquelch((int) value);
        });
        attachToneButton();
    }

    @SuppressLint("ClickableViewAccessibility") // The click listener serves accessibility services.
    private void attachToneButton() {
        toneButton.setOnTouchListener((view, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                view.setPressed(true);
                pressTone();
            } else if (event.getAction() == MotionEvent.ACTION_UP
                    || event.getAction() == MotionEvent.ACTION_CANCEL) {
                view.setPressed(false);
                releaseTone();
            }
            return true;
        });
        // Without a touch there is no release: the tone runs its set length.
        toneButton.setOnClickListener(v -> pressTone());
    }

    void applySettings(Map<String, String> settings) {
        vfo.restore(settings.get(AppSetting.SETTING_VFO_A_FREQUENCY),
            settings.get(AppSetting.SETTING_VFO_B_FREQUENCY),
            settings.get(AppSetting.SETTING_VFO_ACTIVE));
        toneHz = settings.get(AppSetting.SETTING_ACCESS_TONE_HZ);
        toneLengthMs = settings.get(AppSetting.SETTING_ACCESS_TONE_LENGTH_MS);
        toneWaitMs = settings.get(AppSetting.SETTING_ACCESS_TONE_WAIT_MS);
        aprsEnabled = !"false".equals(settings.get(AppSetting.SETTING_APRS_ENABLED));
        beaconing = Boolean.parseBoolean(settings.get(AppSetting.SETTING_APRS_BEACON_POSITION));
        digipeating = Boolean.parseBoolean(settings.get(AppSetting.SETTING_DIGIPEAT_PACKETS));
        if (seedPending) {
            seedPending = false;
            seedRadio();
        }
        RadioAudioService service = host.service();
        if (aprsEnabled && !beaconNoticeShown && service != null
                && BeaconNotice.isDue(service.getRadioType(), settings)) {
            beaconNoticeShown = true;
            host.showBeaconNotice();
        }
        render();
    }

    /** The radio is on a simplex frequency, however it got there. */
    void onTunedToFrequency(String frequency) {
        vfo.tuned(frequency);
        if (vfo.isRestored()) {
            host.saveSetting(vfoKey(vfo.active()), frequency);
        }
        render();
    }

    /** A radio without a stored configuration starts on the active VFO. */
    void seedRadio() {
        if (!vfo.isRestored()) {
            seedPending = true; // Until then the stored VFOs are unknown.
            return;
        }
        RadioAudioService service = host.service();
        if (service != null && !service.getRadioModule().hasRadioConfig()) {
            tune(service, vfo.active());
        }
        refresh();
    }

    void onModuleState(boolean txActive, boolean squelched) {
        this.txActive = txActive;
        this.squelched = squelched;
        render();
    }

    void onAprsPacket() {
        aprs.packet(SystemClock.uptimeMillis());
        render();
        aprsLight.postDelayed(this::render, AprsIndicator.FLASH_MS);
    }

    void onAccessToneEnded(AccessToneSession.Result result) {
        if (result == AccessToneSession.Result.STOPPED) {
            host.showMessage(activity.getString(R.string.access_tone_cut_short));
        } else if (result == AccessToneSession.Result.NOT_TRANSMITTING) {
            host.showMessage(activity.getString(R.string.access_tone_not_sent));
        }
        render();
    }

    /** VFO, steps and squelch belong to the voice screen. */
    void setVoiceScreen(boolean voice) {
        activity.findViewById(R.id.radioControls).setVisibility(voice ? View.VISIBLE : View.GONE);
    }

    void onConfigurationChanged(Configuration configuration) {
        MainLayout.apply(activity, configuration);
    }

    /** Posted, as callers change the screen before they have told the radio. */
    void refresh() {
        main.post(this::render);
    }

    private boolean isConnected(@Nullable RadioAudioService service) {
        if (service == null || !service.isRadioConnected()) return false;
        RadioMode mode = service.getMode();
        return mode == RadioMode.RX || mode == RadioMode.TX || mode == RadioMode.SCAN;
    }

    private static String vfoKey(VfoState.Slot slot) {
        return slot == VfoState.Slot.A
            ? AppSetting.SETTING_VFO_A_FREQUENCY : AppSetting.SETTING_VFO_B_FREQUENCY;
    }

    private void selectVfo(VfoState.Slot slot) {
        RadioAudioService service = host.service();
        if (!isConnected(service) || service.getMode() == RadioMode.TX) return;
        if (service.getMode() == RadioMode.SCAN) {
            host.stopScanning();
        }
        vfo.select(slot);
        host.saveSetting(AppSetting.SETTING_VFO_ACTIVE, slot.name());
        tune(service, slot);
        render();
    }

    private void tune(RadioAudioService service, VfoState.Slot slot) {
        service.tuneToFreq(vfo.frequency(slot, service.getMinRadioFreq(), service.getMaxRadioFreq()));
    }

    private void step(int direction) {
        RadioAudioService service = host.service();
        if (!isConnected(service) || service.getMode() != RadioMode.RX) return;
        float min = service.getMinRadioFreq();
        float max = service.getMaxRadioFreq();
        if (host.activeMemoryId() < 0) {
            if (!isKnownFrequency(host.activeFrequency())) return;
            boolean wide = "25kHz".equals(service.getRadioModule().getBandwidthLabel());
            service.tuneToFreq(FrequencyStepper.step(host.activeFrequency(), direction, wide, min, max));
            return;
        }
        ChannelMemory next = MemoryStepper.neighbour(
            host.shownMemories(), host.activeMemoryId(), direction, min, max);
        if (next != null) {
            host.tuneToMemory(next);
        }
    }

    private static boolean isKnownFrequency(String frequency) {
        try {
            return Float.parseFloat(frequency) > 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    void applySquelch(int value) {
        RadioAudioService service = host.service();
        if (service != null) {
            service.getRadioModule().setSquelch(value);
        }
        showSquelch(value);
    }

    private void pressTone() {
        RadioAudioService service = host.service();
        AccessTone tone = activeTone();
        if (tone == null || !isConnected(service) || service.isSendingAccessTone()) return;
        if (service.getMode() == RadioMode.SCAN) {
            host.stopScanning();
        }
        if (!service.isTxAllowed()) {
            host.showMessage(activity.getString(R.string.can_t_tx_outside_ham_band));
            return;
        }
        if (service.startAccessTone(tone)) {
            toneButton.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        }
        render();
    }

    /** The tone of the active memory, or else of the settings. */
    @Nullable
    private AccessTone activeTone() {
        ChannelMemory memory = host.activeMemoryId() < 0 ? null : host.activeMemory();
        return AccessToneChoice.of(toneHz, toneLengthMs, toneWaitMs, memory);
    }

    private void releaseTone() {
        RadioAudioService service = host.service();
        if (service != null) {
            service.stopAccessTone();
        }
    }

    private void showSquelch(int value) {
        setText(squelchValue, activity.getString(R.string.squelch_value, value));
    }

    private void render() {
        RadioAudioService service = host.service();
        boolean connected = isConnected(service);
        RadioMode mode = connected ? service.getMode() : null;
        boolean transmitting = mode == RadioMode.TX || (connected && txActive);
        boolean scanning = mode == RadioMode.SCAN;

        showVfo(vfoA, VfoState.Slot.A, R.string.vfo_a, connected && !transmitting);
        showVfo(vfoB, VfoState.Slot.B, R.string.vfo_b, connected && !transmitting);
        boolean idle = connected && !transmitting && !scanning;
        stepDown.setEnabled(idle);
        stepUp.setEnabled(idle);
        stepDown.setAlpha(idle ? 1f : 0.38f);
        stepUp.setAlpha(idle ? 1f : 0.38f);
        squelch.setEnabled(idle);
        // While scanning, the radio's squelch may be the scan's own.
        if (service != null && !draggingSquelch && !scanning) {
            int value = Math.min((int) squelch.getValueTo(), service.getRadioModule().getDesiredSquelch());
            squelch.setValue(value);
            showSquelch(value);
        }
        showRadioLight(RadioIndicator.of(connected, txActive, squelched));
        showAprsLight(service);
        showToneButton(service, connected);
    }

    private void showVfo(MaterialButton button, VfoState.Slot slot, int name, boolean enabled) {
        boolean active = host.activeMemoryId() < 0 && vfo.active() == slot;
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : 0.38f);
        button.setSelected(active);
        // A check mark besides the fill, so the active VFO does not show by colour alone.
        if (active) {
            button.setIconResource(R.drawable.ic_check);
        } else {
            button.setIcon(null);
        }
        setDescription(button, activity.getString(
            active ? R.string.vfo_active : R.string.vfo_inactive, activity.getString(name)));
    }

    private void showRadioLight(RadioIndicator state) {
        int dot = R.drawable.light_ring;
        int text = R.string.radio_light_idle_text;
        int description = R.string.radio_light_no_radio;
        switch (state) {
            case RX:
                dot = R.drawable.light_rx;
                text = R.string.radio_light_rx_text;
                description = R.string.radio_light_receiving;
                break;
            case TX:
                dot = R.drawable.light_tx;
                text = R.string.module_state_tx;
                description = R.string.radio_light_transmitting;
                break;
            case IDLE:
                text = R.string.module_state_squelched;
                description = R.string.radio_light_squelched;
                break;
            default:
                break;
        }
        showLight(radioLight, dot, text, description);
    }

    private void showAprsLight(@Nullable RadioAudioService service) {
        // Off as a whole, the light goes too; without permission to transmit, nothing is active.
        aprsLight.setVisibility(aprsEnabled ? View.VISIBLE : View.INVISIBLE);
        boolean allowed = service == null || service.canSendOnAir();
        boolean repliesPause = aprsEnabled && allowed && service != null && service.isRepeaterChannel();
        aprs.setActive(allowed && beaconing && !(service != null && service.isBeaconFrequencyMissing()),
            allowed && digipeating && !repliesPause);
        int dot = R.drawable.light_ring;
        int text = R.string.aprs_light_off_text;
        int description = R.string.aprs_light_off;
        switch (aprs.state(SystemClock.uptimeMillis())) {
            case ON:
                dot = R.drawable.light_on;
                text = R.string.aprs_light_text;
                description = R.string.aprs_light_on;
                break;
            case FLASH:
                dot = R.drawable.light_flash;
                text = R.string.aprs_light_text;
                description = R.string.aprs_light_packet;
                break;
            default:
                break;
        }
        String spoken = activity.getString(description);
        if (repliesPause) {
            text = R.string.aprs_light_no_replies_text;
            spoken += " " + activity.getString(R.string.aprs_repeater_pause);
        }
        showLight(aprsLight, dot, activity.getString(text), spoken);
    }

    private void showLight(TextView light, int dot, int text, int description) {
        showLight(light, dot, activity.getString(text), activity.getString(description));
    }

    private void showLight(TextView light, int dot, String text, String description) {
        if (!Integer.valueOf(dot).equals(light.getTag())) {
            light.setTag(dot);
            light.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, 0, 0, 0);
        }
        setText(light, text);
        setDescription(light, description);
    }

    // Setting the same text again would have TalkBack announce it again.
    private static void setText(TextView view, String text) {
        if (!text.contentEquals(view.getText())) {
            view.setText(text);
        }
    }

    private static void setDescription(View view, String description) {
        if (view.getContentDescription() == null
                || !description.contentEquals(view.getContentDescription())) {
            view.setContentDescription(description);
        }
    }

    private void showToneButton(@Nullable RadioAudioService service, boolean connected) {
        AccessTone tone = activeTone();
        boolean shown = tone != null && connected && service.canSendOnAir()
            && !service.isFreeDv2400bEnabled()
            && activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        toneButton.setVisibility(shown ? View.VISIBLE : View.GONE);
        if (!shown) return;
        setText(toneButton, activity.getString(R.string.access_tone_button, tone.frequency));
        setDescription(toneButton,
            activity.getString(R.string.access_tone_button_description, tone.frequency));
    }
}
