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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;
import com.google.android.material.slider.Slider;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.AppSetting;
import com.vagell.kv4pht.data.ChannelMemory;
import com.vagell.kv4pht.radio.AccessTone;
import com.vagell.kv4pht.radio.AccessToneSession;
import com.vagell.kv4pht.radio.RadioAudioService;
import com.vagell.kv4pht.radio.RadioMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class MainRadioControlsTest {
    private MainActivity activity;
    private MainRadioControls controls;
    private final FakeService service = new FakeService();
    private final Map<String, String> saved = new HashMap<>();
    private final List<String> messages = new ArrayList<>();
    private final List<ChannelMemory> memories = new ArrayList<>();
    private RadioAudioService connected = service;
    private int memoryId = -1;
    private String frequency = "145.5000";
    private ChannelMemory tunedMemory;
    private int notices;

    private static final class FakeService extends RadioAudioService {
        RadioMode mode = RadioMode.RX;
        final List<String> tuned = new ArrayList<>();
        final List<String> tones = new ArrayList<>();
        boolean sendingTone;
        boolean canSend = true;
        boolean onRepeater;
        MainRadioControls controls;

        @Override public RadioMode getMode() { return mode; }
        @Override public boolean isRadioConnected() { return true; }
        @Override public boolean canSendOnAir() { return canSend; }
        @Override public boolean isRepeaterChannel() { return onRepeater; }
        @Override public RadioModuleType getRadioType() { return RadioModuleType.VHF; }
        @Override public float getMinRadioFreq() { return 134f; }
        @Override public float getMaxRadioFreq() { return 174f; }
        @Override public boolean isTxAllowed() { return true; }
        @Override public void tuneToFreq(String frequency) {
            tuned.add(frequency);
            controls.onTunedToFrequency(frequency);
        }
        @Override public boolean startAccessTone(AccessTone tone) {
            sendingTone = true;
            mode = RadioMode.TX;
            tones.add("start " + tone.frequency);
            return true;
        }
        @Override public boolean isSendingAccessTone() { return sendingTone; }
        @Override public void stopAccessTone() {
            if (!sendingTone) return;
            sendingTone = false;
            mode = RadioMode.RX;
            tones.add("stop");
        }
    }

    @Before public void setUp() {
        activity = Robolectric.buildActivity(MainActivity.class).get();
        activity.setContentView(R.layout.activity_main);
        Shadows.shadowOf(activity.getApplication()).grantPermissions(Manifest.permission.RECORD_AUDIO);
        controls = new MainRadioControls(activity, new MainRadioControls.Host() {
            @Override public RadioAudioService service() { return connected; }
            @Override public int activeMemoryId() { return memoryId; }
            @Override public String activeFrequency() { return frequency; }
            @Override public List<ChannelMemory> shownMemories() { return memories; }
            @Override public void tuneToMemory(ChannelMemory memory) { tunedMemory = memory; }
            @Override public void stopScanning() { service.mode = RadioMode.RX; }
            @Override public void saveSetting(String name, String value) { saved.put(name, value); }
            @Override public void showMessage(String message) { messages.add(message); }
            @Override public void showBeaconNotice() { notices++; }
        });
        service.controls = controls;
    }

    private void load(String... pairs) {
        Map<String, String> settings = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) settings.put(pairs[i], pairs[i + 1]);
        controls.applySettings(settings);
        ShadowLooper.idleMainLooper();
    }

    private <T extends View> T view(int id) {
        return activity.findViewById(id);
    }

    @Test public void controlsAreDisabledWithoutARadio() {
        connected = null;
        load();
        for (int id : new int[] {R.id.vfoAButton, R.id.vfoBButton, R.id.stepDownButton,
                R.id.stepUpButton, R.id.homeSquelchSlider}) {
            assertFalse(view(id).isEnabled());
        }
        assertEquals(View.GONE, view(R.id.toneButton).getVisibility());
        assertEquals(activity.getString(R.string.radio_light_no_radio),
            view(R.id.moduleStateLabel).getContentDescription());
    }

    @Test public void switchingTheVfoTunesItAndStoresIt() {
        load(AppSetting.SETTING_VFO_A_FREQUENCY, "145.5000",
            AppSetting.SETTING_VFO_B_FREQUENCY, "145.6000");
        assertTrue(view(R.id.vfoAButton).isSelected());

        view(R.id.vfoBButton).performClick();

        assertEquals(List.of("145.6000"), service.tuned);
        assertTrue(view(R.id.vfoBButton).isSelected());
        assertFalse(view(R.id.vfoAButton).isSelected());
        assertEquals("B", saved.get(AppSetting.SETTING_VFO_ACTIVE));
        assertEquals("145.6000", saved.get(AppSetting.SETTING_VFO_B_FREQUENCY));
    }

    @Test public void noVfoIsShownAsActiveOnAMemory() {
        memoryId = 3;
        load();
        assertFalse(view(R.id.vfoAButton).isSelected());
        assertFalse(view(R.id.vfoBButton).isSelected());
    }

    @Test public void upAndDownStepTheFrequencyInVfoMode() {
        load();
        view(R.id.stepUpButton).performClick();
        frequency = "145.5000";
        view(R.id.stepDownButton).performClick();
        assertEquals(List.of("145.5250", "145.4750"), service.tuned);
    }

    @Test public void upAndDownStepTheShownMemoriesInMemoryMode() {
        for (int id = 1; id <= 3; id++) {
            ChannelMemory memory = new ChannelMemory();
            memory.memoryId = id;
            memory.frequency = "145.5000";
            memories.add(memory);
        }
        memoryId = 3;
        load();
        view(R.id.stepUpButton).performClick();
        assertEquals(1, tunedMemory.memoryId);
    }

    @Test public void steppingAndSquelchAreDisabledWhileScanningOrTransmitting() {
        load();
        service.mode = RadioMode.SCAN;
        controls.refresh();
        ShadowLooper.idleMainLooper();
        assertFalse(view(R.id.stepUpButton).isEnabled());
        assertFalse(view(R.id.homeSquelchSlider).isEnabled());
        service.mode = RadioMode.TX;
        controls.refresh();
        ShadowLooper.idleMainLooper();
        assertFalse(view(R.id.stepUpButton).isEnabled());
        assertFalse(view(R.id.homeSquelchSlider).isEnabled());
        assertFalse(view(R.id.vfoBButton).isEnabled());
    }

    @Test public void squelchSliderShowsAndSetsTheRadioSquelch() {
        service.getRadioModule().setSquelch(3);
        load();
        Slider slider = view(R.id.homeSquelchSlider);
        assertEquals(3f, slider.getValue(), 0f);
        controls.applySquelch(5);
        assertEquals(5, service.getRadioModule().getDesiredSquelch());
        assertEquals(activity.getString(R.string.squelch_value, 5),
            ((TextView) view(R.id.squelchValue)).getText().toString());
    }

    @Test public void radioLightShowsReceiveAndTransmit() {
        load();
        TextView light = view(R.id.moduleStateLabel);
        controls.onModuleState(false, false);
        assertEquals("RX", light.getText().toString());
        controls.onModuleState(true, false);
        assertEquals("TX", light.getText().toString());
        controls.onModuleState(false, true);
        assertEquals("SQL", light.getText().toString());
        assertEquals(activity.getString(R.string.radio_light_squelched), light.getContentDescription());
    }

    @Test public void aprsLightIsOnWhileBeaconingOrDigipeating() {
        load();
        TextView light = view(R.id.aprsIndicator);
        assertEquals(activity.getString(R.string.aprs_light_off), light.getContentDescription());
        load(AppSetting.SETTING_DIGIPEAT_PACKETS, "true");
        assertEquals(activity.getString(R.string.aprs_light_on), light.getContentDescription());
        controls.onAprsPacket();
        assertEquals(activity.getString(R.string.aprs_light_packet), light.getContentDescription());
    }

    private void touch(View view, int action) {
        MotionEvent event = MotionEvent.obtain(0, 0, action, 1, 1, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    @Test public void theToneButtonUsesTheToneOfTheActiveMemory() {
        ChannelMemory memory = new ChannelMemory();
        memory.memoryId = 4;
        memory.accessToneHz = 1000;
        memories.add(memory);
        memoryId = 4;
        load(AppSetting.SETTING_ACCESS_TONE_HZ, "1750");
        View tone = view(R.id.toneButton);
        tone.performClick();
        assertEquals(List.of("start 1000"), service.tones);

        memory.accessToneHz = 0;
        controls.refresh();
        ShadowLooper.idleMainLooper();
        assertEquals(View.GONE, tone.getVisibility());
    }

    @Test public void theToneButtonSendsWhileHeld() {
        load(AppSetting.SETTING_ACCESS_TONE_HZ, "1750");
        View tone = view(R.id.toneButton);
        assertEquals(View.VISIBLE, tone.getVisibility());

        touch(tone, MotionEvent.ACTION_DOWN);
        touch(tone, MotionEvent.ACTION_UP);

        assertEquals(List.of("start 1750", "stop"), service.tones);
    }

    @Test public void releasingAfterTheToneHasEndedChangesNothing() {
        load(AppSetting.SETTING_ACCESS_TONE_HZ, "1750");
        View tone = view(R.id.toneButton);
        touch(tone, MotionEvent.ACTION_DOWN);
        service.sendingTone = false;
        service.mode = RadioMode.RX;
        touch(tone, MotionEvent.ACTION_UP);
        assertEquals(List.of("start 1750"), service.tones);
    }

    @Test public void aCutOrUnsentToneIsReported() {
        load();
        controls.onAccessToneEnded(AccessToneSession.Result.STOPPED);
        controls.onAccessToneEnded(AccessToneSession.Result.NOT_TRANSMITTING);
        controls.onAccessToneEnded(AccessToneSession.Result.FINISHED);
        assertEquals(List.of(activity.getString(R.string.access_tone_cut_short),
            activity.getString(R.string.access_tone_not_sent)), messages);
    }

    @Test public void stepsDoNothingWhileTheFrequencyIsUnknown() {
        load();
        frequency = "0.0000";
        view(R.id.stepUpButton).performClick();
        view(R.id.stepDownButton).performClick();
        assertTrue(service.tuned.isEmpty());
    }

    @Test public void seedingBeforeTheSettingsAreLoadedKeepsTheStoredVfo() {
        controls.seedRadio();
        ShadowLooper.idleMainLooper();
        assertTrue(service.tuned.isEmpty());

        load(AppSetting.SETTING_VFO_A_FREQUENCY, "146.7000");

        assertEquals(List.of("146.7000"), service.tuned);
    }

    @Test public void theBeaconNoticeIsShownOnce() {
        String[] upgraded = {AppSetting.SETTING_APRS_BEACON_POSITION, "true",
            AppSetting.SETTING_APRS_VHF_BEACON_FREQUENCY, "Current"};
        load(upgraded);
        load(upgraded);
        assertEquals(1, notices);
    }

    @Test public void renderingAgainLeavesUnchangedTextAlone() {
        load(AppSetting.SETTING_ACCESS_TONE_HZ, "1750");
        int[] changes = {0};
        for (int id : new int[] {R.id.squelchValue, R.id.moduleStateLabel, R.id.aprsIndicator,
                R.id.toneButton}) {
            this.<TextView>view(id).addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { changes[0]++; }
                @Override public void afterTextChanged(android.text.Editable s) { }
            });
        }
        controls.refresh();
        ShadowLooper.idleMainLooper();
        assertEquals(0, changes[0]);
    }

    @Test public void withoutPermissionToTransmitThereIsNoToneButtonAndNoActiveBeacon() {
        service.canSend = false;
        load(AppSetting.SETTING_ACCESS_TONE_HZ, "1750", AppSetting.SETTING_APRS_BEACON_POSITION, "true",
            AppSetting.SETTING_DIGIPEAT_PACKETS, "true");

        assertEquals(View.GONE, activity.findViewById(R.id.toneButton).getVisibility());
        assertEquals(activity.getString(R.string.aprs_light_off),
            activity.findViewById(R.id.aprsIndicator).getContentDescription());
    }

    @Test public void aprsSwitchedOffHidesItsLightAndAsksNothingAboutBeacons() {
        load(AppSetting.SETTING_APRS_ENABLED, "false", AppSetting.SETTING_APRS_BEACON_POSITION, "true");

        assertEquals(View.INVISIBLE, activity.findViewById(R.id.aprsIndicator).getVisibility());
        assertEquals(0, notices);
    }

    @Test public void withoutPermissionToTransmitAMemorysOwnToneIsNoButtonEither() {
        ChannelMemory memory = new ChannelMemory();
        memory.memoryId = 4;
        memory.accessToneHz = 1000;
        memories.add(memory);
        memoryId = 4;
        service.canSend = false;
        load();

        // The service refuses the tone itself too, see TransmitBlockingTest.
        assertEquals(View.GONE, activity.findViewById(R.id.toneButton).getVisibility());
    }

    @Test public void onARepeaterTheAprsLightSaysThatAutomaticRepliesPause() {
        service.onRepeater = true;
        load(AppSetting.SETTING_DIGIPEAT_PACKETS, "true");

        TextView light = activity.findViewById(R.id.aprsIndicator);
        assertEquals(activity.getString(R.string.aprs_light_no_replies_text), light.getText().toString());
        assertTrue(light.getContentDescription().toString()
            .contains(activity.getString(R.string.aprs_repeater_pause)));
    }
}
