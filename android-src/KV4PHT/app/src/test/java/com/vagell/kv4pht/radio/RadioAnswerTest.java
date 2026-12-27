package com.vagell.kv4pht.radio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.os.Looper;
import com.vagell.kv4pht.R;
import io.github.dkaukov.aprs.parser.Parser;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

/** What the app does when the radio does not do what it was asked. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class RadioAnswerTest {
    private RadioAudioService service;
    private final List<String> messages = new ArrayList<>();

    @Before public void setUp() {
        service = Robolectric.buildService(RadioAudioService.class).get();
        Shadows.shadowOf((Application) service.getApplicationContext())
            .grantPermissions(Manifest.permission.RECORD_AUDIO);
        service.handleHello(Protocol.Hello.builder().version(Protocol.FirmwareVersion.builder()
            .moduleType(Protocol.RfModuleType.RF_SA818_VHF).minRadioFreq(134f).maxRadioFreq(174f)
            .build()).build());
        Protocol.Sender sender = new Protocol.Sender(frame -> { }, false);
        ReflectionHelpers.setField(service, "hostToEsp32", sender);
        service.getRadioModule().attachSender(sender);
        service.getRadioModule().markTransportReady();
        service.setStation("N0CALL", false);
        service.setMode(RadioMode.RX);
        service.tuneToFreq("146.5200");
        service.setCallbacks(new RadioAudioService.RadioAudioServiceCallbacks() {
            @Override public void chatError(String text) { messages.add(text); }
        });
    }

    @After public void tearDown() {
        service.endPtt(); // Stops the capture thread.
    }

    private int sequence() {
        return service.getRadioModule().getDesiredSequence();
    }

    private void radioReports(int appliedSequence, Protocol.DeviceMode mode, int lastError) {
        ReflectionHelpers.callInstanceMethod(service, "handleDeviceState",
            ReflectionHelpers.ClassParameter.from(Protocol.DeviceState.class,
                Protocol.DeviceState.builder().appliedSequence(appliedSequence).mode(mode)
                    .lastError((byte) lastError).build()));
    }

    private static void pass(int seconds) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(seconds, TimeUnit.SECONDS);
    }

    private void sendPacketOn(float frequency) throws Exception {
        ReflectionHelpers.callInstanceMethod(service, "txAX25PacketOnFrequency",
            ReflectionHelpers.ClassParameter.from(com.vagell.kv4pht.javAX25.ax25.Packet.class, new com.vagell.kv4pht.javAX25.ax25.Packet(
                Parser.parse("N0CALL>APRS:>x").toAX25Frame())),
            ReflectionHelpers.ClassParameter.from(float.class, frequency));
    }

    @Test public void aPttTheRadioDoesNotFollowEnds() {
        service.startPtt();
        assertEquals(RadioMode.TX, service.getMode());
        pass(3);

        assertEquals(RadioMode.RX, service.getMode());
        assertEquals(List.of(service.getString(R.string.ptt_unanswered)), messages);
    }

    @Test public void aPttTheRadioFollowsStays() {
        service.startPtt();
        radioReports(sequence(), Protocol.DeviceMode.DEVICE_MODE_TX, 0);
        pass(5);

        assertEquals(RadioMode.TX, service.getMode());
        assertTrue(messages.isEmpty());
    }

    @Test public void aWaitingAprsPacketIsNamedAndPttIsNotEnded() throws Exception {
        sendPacketOn(144.8f);
        service.startPtt();
        pass(9);

        assertEquals(RadioMode.TX, service.getMode());
        assertEquals(List.of(service.getString(R.string.ptt_waits_for_packet)), messages);

        // The radio has taken the request and still does not transmit.
        radioReports(sequence(), Protocol.DeviceMode.DEVICE_MODE_RX, 0);
        pass(3);
        assertEquals(RadioMode.RX, service.getMode());
    }

    @Test public void aPacketOnTheTunedFrequencyIsNoExcuse() throws Exception {
        sendPacketOn(146.52f);
        service.startPtt();
        pass(3);

        assertEquals(RadioMode.RX, service.getMode());
    }

    @Test public void rejectedSettingsAreSaidOnceAndTuningAgainResends() {
        radioReports(sequence() - 1, Protocol.DeviceMode.DEVICE_MODE_RX, 1);
        radioReports(sequence() - 1, Protocol.DeviceMode.DEVICE_MODE_RX, 1);
        assertEquals(List.of(service.getString(R.string.settings_rejected)), messages);

        int before = sequence();
        service.tuneToFreq("146.5200");

        assertTrue(sequence() > before);
    }

    @Test public void tuningTheSameAgainSendsNothingWhenAllIsWell() {
        int before = sequence();
        service.tuneToFreq("146.5200");

        assertEquals(before, sequence());
    }

    @Test public void aPacketThatHasGoneOutIsNoLongerWaitedFor() throws Exception {
        sendPacketOn(144.8f);
        radioReports(sequence(), Protocol.DeviceMode.DEVICE_MODE_TX, 0);
        radioReports(sequence(), Protocol.DeviceMode.DEVICE_MODE_RX, 0);
        service.startPtt();
        pass(3);

        assertEquals(RadioMode.RX, service.getMode());
        assertEquals(List.of(service.getString(R.string.ptt_unanswered)), messages);
    }

    @Test public void theEndOfAPttSaysNothingAboutAWaitingPacket() throws Exception {
        service.startPtt();
        int keyed = sequence();
        radioReports(keyed, Protocol.DeviceMode.DEVICE_MODE_TX, 0);
        service.endPtt();
        sendPacketOn(144.8f); // Queued behind the end of the PTT.
        radioReports(keyed, Protocol.DeviceMode.DEVICE_MODE_TX, 0); // Still on its way.
        radioReports(keyed, Protocol.DeviceMode.DEVICE_MODE_RX, 0);
        service.startPtt();
        pass(3);

        assertEquals(RadioMode.TX, service.getMode());
    }

    @Test public void aDisconnectForgetsTheWaitingPacket() throws Exception {
        sendPacketOn(144.8f);
        ReflectionHelpers.callInstanceMethod(service, "closePortAndReset");

        assertEquals(Integer.valueOf(-1),
            ReflectionHelpers.<Integer>getField(service, "offChannelPacketSequence"));
    }

    @Test public void onARepeaterAPacketOnTheInputIsStillAnotherChannel() throws Exception {
        service.getRadioModule().setRxFrequency(145.6f);
        service.getRadioModule().setTxFrequency(145.0f);
        sendPacketOn(145.0f);
        service.startPtt();
        pass(3);

        assertEquals(RadioMode.TX, service.getMode());
    }
}
