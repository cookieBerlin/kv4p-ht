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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.content.Intent;
import android.net.Uri;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.view.menu.MenuBuilder;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.snackbar.Snackbar;
import com.vagell.kv4pht.R;
import androidx.lifecycle.MutableLiveData;
import com.vagell.kv4pht.data.AppSetting;
import com.vagell.kv4pht.data.ChannelMemory;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import com.vagell.kv4pht.radio.RadioAudioService;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import com.vagell.kv4pht.radio.RadioMode;
import com.vagell.kv4pht.radio.Protocol;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class MainActivityTest {
    @Test public void initialScrollFinishesOnlyAtActualBottom() {
        assertFalse(MainActivity.isAprsBottomVisible(20, 16, 400, 500));
        assertFalse(MainActivity.isAprsBottomVisible(20, 19, 600, 500));
        assertTrue(MainActivity.isAprsBottomVisible(20, 19, 500, 500));
        assertFalse(MainActivity.isAprsBottomVisible(0, RecyclerView.NO_POSITION, 0, 500));
    }

    @Test public void aprsListAtBottomAutoFollows() {
        assertTrue(MainActivity.isAprsBottomVisible(10, 9, 500, 500));
        assertTrue(MainActivity.isAprsBottomVisible(10, 9, 490, 500));
    }

    @Test public void aprsListAwayFromBottomKeepsReadingPosition() {
        assertFalse(MainActivity.isAprsBottomVisible(10, 6, 500, 500));
        assertFalse(MainActivity.isAprsBottomVisible(10, 7, 500, 500));
        assertFalse(MainActivity.isAprsBottomVisible(10, 8, 500, 500));
        assertFalse(MainActivity.isAprsBottomVisible(10, 9, 501, 500));
        assertFalse(MainActivity.isAprsBottomVisible(10, RecyclerView.NO_POSITION, 500, 500));
        assertFalse(MainActivity.isAprsBottomVisible(1, RecyclerView.NO_POSITION, 500, 500));
    }

    @Test public void manualBeaconShowsFrequencyErrorBeforeLocationLookup() throws Exception {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).get();
        activity.setContentView(R.layout.activity_main);
        Field callsign = MainActivity.class.getDeclaredField("callsign");
        callsign.setAccessible(true);
        callsign.set(activity, "VK3TEST");
        Field service = MainActivity.class.getDeclaredField("radioAudioService");
        service.setAccessible(true);
        service.set(activity, new RadioAudioService() {
            @Override public boolean canTransmitPositionBeacon() { return false; }
        });

        activity.singleBeaconButtonClicked(null);
        ShadowLooper.idleMainLooper();
        android.widget.TextView message = activity.findViewById(com.google.android.material.R.id.snackbar_text);
        assertEquals(activity.getString(R.string.can_t_tx_outside_ham_band), message.getText().toString());
    }

    @Test public void moreMenuItemsAreSplitIntoDividerGroups() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).get();
        MenuBuilder menu = new MenuBuilder(activity);
        activity.getMenuInflater().inflate(R.menu.more_menu, menu);

        Set<Integer> groupIds = new HashSet<>();
        for (int i = 0; i < menu.size(); i++) {
            groupIds.add(menu.getItem(i).getGroupId());
        }
        assertEquals(3, groupIds.size());
    }

    @Test public void communityHelpDialogOpensDiscordInvite() throws Exception {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).get();
        activity.setContentView(R.layout.activity_main);
        Method show = MainActivity.class.getDeclaredMethod("showCommunityHelpDialog");
        show.setAccessible(true);
        show.invoke(activity);
        ShadowLooper.idleMainLooper();

        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        android.widget.TextView message = dialog.findViewById(android.R.id.message);
        assertEquals(activity.getString(R.string.community_help_message), message.getText().toString());

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        Intent opened = Shadows.shadowOf(activity).getNextStartedActivity();
        assertNotNull(opened);
        assertEquals(Intent.ACTION_VIEW, opened.getAction());
        assertEquals(Uri.parse("https://kv4p.com/discord.html"), opened.getData());
    }

    @Test public void missingRadioSnackbarTracksBottomNavigation() throws Exception {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).get();
        activity.setContentView(R.layout.activity_main);
        Method show = MainActivity.class.getDeclaredMethod("showUSBSnackbar");
        show.setAccessible(true);
        show.invoke(activity);
        Field field = MainActivity.class.getDeclaredField("usbSnackbar");
        field.setAccessible(true);
        Snackbar snackbar = (Snackbar) field.get(activity);
        assertTrue(snackbar.isAnchorViewLayoutListenerEnabled());
    }

    @Test public void manualBeaconWithAllowedFrequencyRequestsLocation() throws Exception {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).get();
        activity.setContentView(R.layout.activity_main);
        Shadows.shadowOf(activity.getApplication()).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        Field callsign = MainActivity.class.getDeclaredField("callsign");
        callsign.setAccessible(true);
        callsign.set(activity, "VK3TEST");
        boolean[] sent = {false};
        Field service = MainActivity.class.getDeclaredField("radioAudioService");
        service.setAccessible(true);
        service.set(activity, new RadioAudioService() {
            @Override public boolean canTransmitPositionBeacon() { return true; }
            @Override public void sendPositionBeacon() { sent[0] = true; }
        });

        activity.singleBeaconButtonClicked(null);
        assertTrue(sent[0]);
    }

    @Test public void pttIsIgnoredWhileAnAccessToneRuns() throws Exception {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).get();
        activity.setContentView(R.layout.activity_main);
        List<String> calls = new ArrayList<>();
        boolean[] sending = {true};
        setField(activity, "radioAudioService", new RadioAudioService() {
            @Override public boolean isSendingAccessTone() { return sending[0]; }
            @Override public boolean isTxAllowed() { return true; }
            @Override public RadioMode getMode() { return RadioMode.TX; }
            @Override public void startPtt() { calls.add("start"); }
            @Override public void endPtt() { calls.add("end"); }
        });
        for (boolean sticky : new boolean[] {false, true}) {
            setField(activity, "stickyPTT", sticky);
            invoke(activity, "handlePttPress");
            sending[0] = false;
            invoke(activity, "handlePttRelease");
            ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
            sending[0] = true;
        }
        assertEquals(List.of(), calls);
    }

    private static void setField(MainActivity activity, String name, Object value) throws Exception {
        Field field = MainActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(activity, value);
    }

    private static void invoke(MainActivity activity, String name) throws Exception {
        Method method = MainActivity.class.getDeclaredMethod(name);
        method.setAccessible(true);
        method.invoke(activity);
    }

    @Test public void connectingToTheServiceShowsWhatTheRadioIsTunedTo() throws Exception {
        MainActivity activity = createdActivity();
        connect(activity, tunedService());

        assertEquals("146.5400", field(activity, "activeFrequencyStr"));
    }

    @Test public void theEndOfATransmissionReleasesThePttButton() throws Exception {
        MainActivity activity = createdActivity();
        RadioAudioService service = tunedService();
        connect(activity, service);
        activity.startPttUi(false);

        RadioAudioService.RadioAudioServiceCallbacks callbacks =
            ReflectionHelpers.getField(service, "callbacks");
        callbacks.txEnded();
        ShadowLooper.idleMainLooper();

        assertEquals(R.drawable.ptt_button, Shadows.shadowOf(
            activity.findViewById(R.id.pttButton).getBackground()).getCreatedFromResId());
    }

    private static MainActivity createdActivity() {
        Shadows.shadowOf((android.app.Application) org.robolectric.RuntimeEnvironment.getApplication())
            .grantPermissions("com.vagell.kv4pht.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION");
        return Robolectric.buildActivity(MainActivity.class).create().get();
    }

    /** A service whose radio was left on 146.540 MHz. */
    private static RadioAudioService tunedService() {
        RadioAudioService service = Robolectric.buildService(RadioAudioService.class).get();
        // Flag 1 is RADIO_CONFIG_VALID, which this package cannot name.
        ReflectionHelpers.callInstanceMethod(service.getRadioModule(), "seedFromDeviceState",
            ReflectionHelpers.ClassParameter.from(Protocol.DeviceState.class, Protocol.DeviceState.builder()
                .flags(1).memoryId(-1).freqRx(146.54f).freqTx(146.54f).build()));
        return service;
    }

    private static void connect(MainActivity activity, RadioAudioService service) throws Exception {
        setField(activity, "aprsMessagesObserved", true); // The unstarted service has no feed.
        android.content.ServiceConnection connection =
            (android.content.ServiceConnection) field(activity, "connection");
        connection.onServiceConnected(null, service.onBind(new Intent()));
        ShadowLooper.idleMainLooper();
    }

    private static Object field(MainActivity activity, String name) throws Exception {
        Field field = MainActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(activity);
    }

    /** A radio that is there, for a 2 m module. */
    public static class ConnectedService extends RadioAudioService {
        @Override public boolean isRadioConnected() { return true; }
        @Override public float getMinRadioFreq() { return 134f; }
        @Override public float getMaxRadioFreq() { return 174f; }
    }

    @Test public void editingTheActiveMemoryRetunes() throws Exception {
        MainActivity activity = startedActivity();
        RadioAudioService service = tunedToTheMemory(activity);

        store(activity, stored("145.7000", "88.5"));

        assertDesired(service, "getDesiredRxFrequency", 145.7f);
        assertDesired(service, "getDesiredTxFrequency", 145.1f);
        assertTrue(((Byte) ReflectionHelpers.callInstanceMethod(
            service.getRadioModule(), "getDesiredTxTone")) > 0);
        assertEquals("145.7000", field(activity, "activeFrequencyStr"));
    }

    @Test public void anEditDuringATransmissionRetunesAfterIt() throws Exception {
        MainActivity activity = startedActivity();
        RadioAudioService service = tunedToTheMemory(activity);
        mode(service, RadioMode.TX);

        store(activity, stored("145.7000", "None"));
        assertDesired(service, "getDesiredRxFrequency", 145.6f);

        mode(service, RadioMode.RX);
        callbacks(service).txEnded();
        ShadowLooper.idleMainLooper();
        assertDesired(service, "getDesiredRxFrequency", 145.7f);
    }

    @Test public void anEditDuringAScanRetunesWhenItStops() throws Exception {
        MainActivity activity = startedActivity();
        RadioAudioService service = tunedToTheMemory(activity);
        mode(service, RadioMode.SCAN);

        store(activity, stored("145.7000", "None"));
        assertDesired(service, "getDesiredRxFrequency", 145.6f);

        mode(service, RadioMode.RX);
        Method stop = MainActivity.class.getDeclaredMethod("setScanningUi", boolean.class);
        stop.setAccessible(true);
        stop.invoke(activity, false);
        ShadowLooper.idleMainLooper();
        assertDesired(service, "getDesiredRxFrequency", 145.7f);
    }

    @Test public void afterAReconnectTheDisplayShowsWhatTheRadioIsTunedTo() throws Exception {
        MainActivity activity = startedActivity();
        RadioAudioService service = tunedToTheMemory(activity);
        mode(service, RadioMode.STARTUP);
        store(activity, stored("145.7000", "None"));

        ReflectionHelpers.callInstanceMethod(service.getRadioModule(), "seedFromDeviceState",
            ReflectionHelpers.ClassParameter.from(Protocol.DeviceState.class, Protocol.DeviceState.builder()
                .flags(1).memoryId(7).freqRx(145.6f).freqTx(145.0f).build()));
        callbacks(service).initialDeviceStateReceived();
        ShadowLooper.idleMainLooper();

        assertEquals(-1, field(activity, "activeMemoryId"));
        assertEquals("145.6000", field(activity, "activeFrequencyStr"));
    }

    @Test public void anActiveMemoryMovedOutOfRangeShowsWhatIsStillTuned() throws Exception {
        MainActivity activity = startedActivity();
        RadioAudioService service = tunedToTheMemory(activity);

        store(activity, stored("439.0000", "None"));

        assertEquals(-1, field(activity, "activeMemoryId"));
        assertEquals("145.6000", field(activity, "activeFrequencyStr"));
        assertDesired(service, "getDesiredRxFrequency", 145.6f);
        assertDesired(service, "getDesiredTxFrequency", 145.6f);
    }

    @Test public void aStoredGroupThatNoLongerExistsFallsBackToAll() throws Exception {
        MainActivity activity = createdActivity();
        settle(activity);
        store(activity, stored("145.6000", "None"));

        applyGroup(activity, "Local");
        assertEquals("Local", field(activity, "selectedMemoryGroup"));
        applyGroup(activity, "Gone");

        assertEquals(null, field(activity, "selectedMemoryGroup"));
        android.widget.TextView selector = activity.findViewById(R.id.groupSelector);
        assertEquals(activity.getString(R.string.all_memories) + " ▼", selector.getText().toString());
    }

    private static ChannelMemory stored(String frequency, String txTone) {
        ChannelMemory memory = new ChannelMemory();
        memory.memoryId = 7;
        memory.name = "Relay";
        memory.group = "Local";
        memory.frequency = frequency;
        memory.offset = ChannelMemory.OFFSET_DOWN;
        memory.offsetKhz = 600;
        memory.txTone = txTone;
        memory.rxTone = "None";
        return memory;
    }

    /** The stored memories are only followed while the activity is visible. */
    private static MainActivity startedActivity() {
        createdActivity(); // Grants the permission.
        return Robolectric.buildActivity(MainActivity.class).create().start().get();
    }

    /** A connected activity whose radio is on the memory at 145.600 MHz. */
    private static RadioAudioService tunedToTheMemory(MainActivity activity) throws Exception {
        settle(activity);
        RadioAudioService service = Robolectric.buildService(ConnectedService.class).get();
        connect(activity, service);
        settle(activity);
        mode(service, RadioMode.RX);
        ChannelMemory memory = stored("145.6000", "None");
        store(activity, memory);
        service.tuneToMemory(memory);
        setField(activity, "activeMemoryId", 7);
        setField(activity, "activeFrequencyStr", "145.6000");
        assertDesired(service, "getDesiredTxFrequency", 145.0f);
        return service;
    }

    /** Waits until the loads and settings queued so far are done. */
    /**
     * Waits for what creating the activity started: the memories are loaded on one executor, which then has the
     * settings read on another. A late read would apply the stored group in the middle of a test.
     */
    private static void settle(MainActivity activity) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        ((MainViewModel) field(activity, "viewModel")).loadDataAsync(done::countDown);
        assertTrue(done.await(10, TimeUnit.SECONDS));
        ThreadPoolExecutor pool = (ThreadPoolExecutor) field(activity, "threadPoolExecutor");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (pool.getCompletedTaskCount() < pool.getTaskCount()) {
            assertTrue("Background work did not finish", System.nanoTime() < deadline);
            Thread.sleep(5);
        }
        ShadowLooper.idleMainLooper();
    }

    @SuppressWarnings("unchecked")
    private static void store(MainActivity activity, ChannelMemory memory) throws Exception {
        MainViewModel viewModel = (MainViewModel) field(activity, "viewModel");
        ((MutableLiveData<List<ChannelMemory>>) viewModel.getChannelMemories())
            .setValue(Collections.singletonList(memory));
        ShadowLooper.idleMainLooper();
    }

    private static void applyGroup(MainActivity activity, String group) throws Exception {
        Method apply = MainActivity.class.getDeclaredMethod("applyGroupSetting", Map.class);
        apply.setAccessible(true);
        apply.invoke(activity, Collections.singletonMap(AppSetting.SETTING_LAST_GROUP, group));
        ShadowLooper.idleMainLooper();
    }

    private static void mode(RadioAudioService service, RadioMode mode) {
        ReflectionHelpers.setField(RadioAudioService.class, service, "mode", mode);
    }

    private static RadioAudioService.RadioAudioServiceCallbacks callbacks(RadioAudioService service) {
        return ReflectionHelpers.getField(service, "callbacks");
    }

    private static void assertDesired(RadioAudioService service, String getter, float expected) {
        float actual = ReflectionHelpers.callInstanceMethod(service.getRadioModule(), getter);
        assertEquals(getter, expected, actual, 0.001f);
    }
}
