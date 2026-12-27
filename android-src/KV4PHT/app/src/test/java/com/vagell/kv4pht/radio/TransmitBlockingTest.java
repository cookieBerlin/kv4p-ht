package com.vagell.kv4pht.radio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import androidx.room.Room;
import com.vagell.kv4pht.data.AppDatabase;
import com.vagell.kv4pht.data.AprsFeedRepository;
import com.vagell.kv4pht.data.AprsHistory;
import com.vagell.kv4pht.data.PhysicalButtonSetting;
import com.vagell.kv4pht.data.RoomAprsRepository;
import com.vagell.kv4pht.javAX25.ax25.Packet;
import io.github.dkaukov.aprs.AprsController;
import io.github.dkaukov.aprs.AprsSource;
import io.github.dkaukov.aprs.BeaconData;
import io.github.dkaukov.aprs.parser.APRSPacket;
import io.github.dkaukov.aprs.parser.Parser;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

/** Every way to transmit, with and without permission (ADR-0047, ADR-0066). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class TransmitBlockingTest {
    private RadioAudioService service;
    private final List<byte[]> onAir = new ArrayList<>();
    private ScheduledExecutorService executor;
    private AppDatabase database;

    @Before public void setUp() {
        service = Robolectric.buildService(RadioAudioService.class).get();
        Shadows.shadowOf((Application) service.getApplicationContext()).grantPermissions(
            Manifest.permission.RECORD_AUDIO, Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION);
        service.handleHello(Protocol.Hello.builder().version(Protocol.FirmwareVersion.builder()
            .moduleType(Protocol.RfModuleType.RF_SA818_VHF).minRadioFreq(134f).maxRadioFreq(174f)
            .build()).build());
        ReflectionHelpers.setField(service, "hostToEsp32", new Protocol.Sender(onAir::add, false));
        service.setStation("N0CALL", false);
        service.setMode(RadioMode.RX);
        service.tuneToFreq("146.5200");
    }

    @After public void tearDown() {
        if (executor != null) executor.shutdownNow();
        if (database != null) database.close();
    }

    private void listenOnly() {
        service.setStation("N0CALL", true);
    }

    private void noCallsign() {
        service.setStation("", false);
    }

    private List<Runnable> blockedStations() {
        return List.of(this::listenOnly, this::noCallsign);
    }

    private int desiredFlags() {
        Protocol.HostDesiredState state =
            ReflectionHelpers.getField(service.getRadioModule(), "desiredState");
        return state.getFlags();
    }

    private boolean keyed() {
        return (desiredFlags() & Protocol.HOST_STATE_PTT_REQUESTED) != 0;
    }

    private boolean firmwareAllowsTx() {
        return (desiredFlags() & Protocol.HOST_STATE_TX_ALLOWED) != 0;
    }

    private void deviceState(Protocol.DeviceState state) {
        ReflectionHelpers.callInstanceMethod(service, "handleDeviceState",
            ReflectionHelpers.ClassParameter.from(Protocol.DeviceState.class, state));
    }

    private void physicalPtt(boolean down) {
        service.getRadioModule().updateDeviceState(Protocol.DeviceState.builder()
            .flags(down ? Protocol.DEVICE_STATE_PHYS_PTT_DOWN : 0).build());
        ReflectionHelpers.callInstanceMethod(service, "handlePhysicalButtons",
            ReflectionHelpers.ClassParameter.from(boolean.class, down),
            ReflectionHelpers.ClassParameter.from(boolean.class, false));
    }

    @Test public void aCallsignAllowsTransmitting() {
        assertTrue(service.canSendOnAir());
        assertTrue(service.isTxAllowed());
        assertTrue(firmwareAllowsTx());
    }

    @Test public void aNewServiceDoesNotTransmitUntilItIsToldWhoItIs() {
        RadioAudioService fresh = Robolectric.buildService(RadioAudioService.class).get();
        assertFalse(fresh.canSendOnAir());
        assertFalse(fresh.isTxAllowed());
    }

    @Test public void theFirmwareIsToldNotToTransmit() {
        for (Runnable blocked : blockedStations()) {
            service.setStation("N0CALL", false);
            blocked.run();
            assertFalse(service.canSendOnAir());
            assertFalse(firmwareAllowsTx());
            service.tuneToFreq("146.5400");
            service.updateTxLimitsForBand();
            assertFalse("tuning must not allow it again", firmwareAllowsTx());
        }
        service.setStation("N0CALL", false);
        assertTrue(firmwareAllowsTx());
    }

    @Test public void theFlagFromTheRadioDoesNotAllowItAgain() {
        listenOnly();
        service.handleInitialDeviceState(Protocol.DeviceState.builder()
            .flags(Protocol.HOST_STATE_TX_ALLOWED | Protocol.HOST_STATE_RADIO_CONFIG_VALID)
            .freqTx(146.52f).freqRx(146.52f).build());
        assertFalse(firmwareAllowsTx());
        assertFalse(service.isTxAllowed());

        deviceState(Protocol.DeviceState.builder()
            .appliedSequence(1000)
            .flags(Protocol.HOST_STATE_TX_ALLOWED | Protocol.HOST_STATE_RADIO_CONFIG_VALID
                | Protocol.HOST_STATE_PTT_REQUESTED)
            .freqTx(146.52f).freqRx(146.52f).build());
        assertFalse(firmwareAllowsTx());
        assertFalse(keyed());
    }

    @Test public void pttIsBlocked() {
        for (Runnable blocked : blockedStations()) {
            blocked.run();
            service.startPtt();
            assertEquals(RadioMode.RX, service.getMode());
            assertFalse(keyed());
        }
    }

    @Test public void theAccessToneIsBlocked() {
        for (Runnable blocked : blockedStations()) {
            blocked.run();
            assertFalse(service.startAccessTone(new AccessTone(1750, 1000, 200)));
            assertEquals(RadioMode.RX, service.getMode());
            assertFalse(keyed());
        }
    }

    @Test public void thePhysicalButtonsAreBlocked() {
        service.setPhysicalButtonAssignments(PhysicalButtonSetting.PTT, PhysicalButtonSetting.PTT);
        for (Runnable blocked : blockedStations()) {
            blocked.run();
            physicalPtt(true);
            assertEquals(RadioMode.RX, service.getMode());
            assertFalse(keyed());
            physicalPtt(false);
        }
    }

    @Test public void aRunningTransmissionEndsAtOnce() {
        for (Runnable blocked : blockedStations()) {
            service.setStation("N0CALL", false);
            service.startPtt();
            assertEquals(RadioMode.TX, service.getMode());

            blocked.run();

            assertEquals(RadioMode.RX, service.getMode());
            assertFalse(keyed());
            assertFalse(firmwareAllowsTx());
        }
    }

    @Test public void aRunningAccessToneEndsAtOnce() {
        assertTrue(service.startAccessTone(new AccessTone(1750, 1000, 200)));
        listenOnly();
        assertFalse(service.isSendingAccessTone());
        assertEquals(RadioMode.RX, service.getMode());
        assertFalse(keyed());
    }

    @Test public void removingTheCallsignAloneEndsIt() {
        service.startPtt();
        service.setCallsign("");
        assertEquals(RadioMode.RX, service.getMode());
        assertFalse(keyed());
    }

    @Test public void noAx25FrameLeaves() throws Exception {
        for (Runnable blocked : blockedStations()) {
            blocked.run();
            Method send = RadioAudioService.class.getDeclaredMethod(
                "txAX25PacketOnFrequency", Packet.class, float.class);
            send.setAccessible(true);
            Packet packet = new Packet(Parser.parse("N0CALL>APRS:>test").toAX25Frame());
            assertFalse((boolean) send.invoke(service, packet, 146.52f));
        }
        assertTrue(onAir.isEmpty());
    }

    @Test public void theAprsLibraryGetsNoTransmissionForAnyPurpose() throws Exception {
        Object callbacks = aprsCallbacks();
        for (Runnable blocked : blockedStations()) {
            blocked.run();
            for (AprsController.RfTransmissionPurpose purpose
                    : AprsController.RfTransmissionPurpose.values()) {
                AprsController.RfTransmission result = submitRf(callbacks, purpose);
                assertNull(result.getTransmission());
                assertFalse("no later retry", result.isRetryAllowed());
            }
        }
        assertTrue(onAir.isEmpty());
    }

    @Test public void messagesAcknowledgementsBeaconsAndDigipeatingAreBlocked() throws Exception {
        AprsController controller = startAprs();
        listenOnly();

        useAprs(controller, "N0CALL");

        assertTrue(onAir.isEmpty());
    }

    @Test public void theSameGoesOutWithACallsign() throws Exception {
        AprsController controller = startAprs();

        useAprs(controller, "N0CALL");

        assertEquals("message, acknowledgement, beacon and digipeat", 4, onAir.size());
    }

    @Test public void aChatMessageWithoutPermissionIsReported() {
        List<String> errors = new ArrayList<>();
        service.setCallbacks(new RadioAudioService.RadioAudioServiceCallbacks() {
            @Override public void chatError(String text) { errors.add(text); }
        });
        listenOnly();
        service.sendChatMessage("N0CALL-1", "hello");
        ShadowLooper.idleMainLooper();
        assertEquals(1, errors.size());
    }

    @Test public void theBeaconStaysOnAndSendsNothingMeanwhile() {
        AtomicInteger beacons = new AtomicInteger();
        AtomicInteger noLocation = new AtomicInteger();
        service.setCallbacks(new RadioAudioService.RadioAudioServiceCallbacks() {
            @Override public void startingAprsBeacon(String frequency) { beacons.incrementAndGet(); }
            @Override public void unknownLocation() { noLocation.incrementAndGet(); }
        });
        service.setAprsBeaconPosition(true);
        ShadowLooper.idleMainLooper();
        listenOnly();

        ReflectionHelpers.callInstanceMethod(service, "tickPositionBeacon");
        service.sendPositionBeacon();
        ReflectionHelpers.callInstanceMethod(service, "performPositionBeacon",
            ReflectionHelpers.ClassParameter.from(double.class, 0.0),
            ReflectionHelpers.ClassParameter.from(double.class, 0.0));

        assertEquals(0, beacons.get());
        assertEquals(0, noLocation.get());
        assertTrue(service.getAprsBeaconPosition());
    }

    @Test public void theIGateAndTheFeedNeedACallsignButNotPermissionToTransmit() {
        listenOnly();
        assertTrue(service.isAprsIsAvailable());
        noCallsign();
        assertFalse(service.isAprsIsAvailable());
        service.setStation("N0CALL", false);
        service.setAprsEnabled(false);
        assertFalse(service.isAprsIsAvailable());
    }

    @Test public void aprsSwitchedOffSendsNothingAndKeepsRetries() throws Exception {
        Object callbacks = aprsCallbacks();
        service.setAprsEnabled(false);
        for (AprsController.RfTransmissionPurpose purpose : AprsController.RfTransmissionPurpose.values()) {
            assertNull("null keeps a waiting message for later", submitRf(callbacks, purpose));
        }
        List<String> errors = new ArrayList<>();
        service.setCallbacks(new RadioAudioService.RadioAudioServiceCallbacks() {
            @Override public void chatError(String text) { errors.add(text); }
        });
        service.sendChatMessage("N0CALL-1", "hello");
        service.sendPositionBeacon();
        ShadowLooper.idleMainLooper();
        assertTrue(onAir.isEmpty());
        assertTrue("PTT is not APRS", service.isTxAllowed());
    }

    @Test public void aprsSwitchedOffAcknowledgesAndDigipeatsNothing() throws Exception {
        AprsController controller = startAprs();
        service.setAprsEnabled(false);

        useAprs(controller, "N0CALL");

        assertTrue(onAir.isEmpty());
    }

    @Test public void aprsSwitchedOffReceivesNothing() throws Exception {
        AtomicInteger packets = new AtomicInteger();
        service.setCallbacks(new RadioAudioService.RadioAudioServiceCallbacks() {
            @Override public void aprsPacketActivity() { packets.incrementAndGet(); }
        });
        byte[] frame = Parser.parse("N0CALL-1>APRS:>hello").toAX25Frame();

        service.setAprsEnabled(false);
        receive(frame);
        assertEquals(0, packets.get());

        service.setAprsEnabled(true);
        receive(frame);
        assertEquals(1, packets.get());
    }

    private static APRSPacket parse(String line) throws Exception {
        return Parser.parse(line);
    }

    private void receive(byte[] frame) {
        ReflectionHelpers.callInstanceMethod(service, "handleAx25Packet",
            ReflectionHelpers.ClassParameter.from(byte[].class, frame),
            ReflectionHelpers.ClassParameter.from(int.class, 0),
            ReflectionHelpers.ClassParameter.from(int.class, frame.length));
        ShadowLooper.idleMainLooper();
    }

    private Object aprsCallbacks() throws Exception {
        Class<?> type = Class.forName(RadioAudioService.class.getName() + "$ServiceAprsCallbacks");
        Constructor<?> constructor = type.getDeclaredConstructor(RadioAudioService.class);
        constructor.setAccessible(true);
        return constructor.newInstance(service);
    }

    private static AprsController.RfTransmission submitRf(Object callbacks,
            AprsController.RfTransmissionPurpose purpose) throws Exception {
        Method submit = callbacks.getClass().getDeclaredMethod("submitRf", APRSPacket.class, Long.class,
            AprsController.RfTransmissionPurpose.class);
        submit.setAccessible(true);
        return (AprsController.RfTransmission) submit.invoke(callbacks, null, null, purpose);
    }

    /** The real APRS library on the service's own callbacks, with a database in memory. */
    private AprsController startAprs() throws Exception {
        executor = Executors.newSingleThreadScheduledExecutor();
        database = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase.class)
            .allowMainThreadQueries().build();
        AprsFeedRepository feed = new AprsFeedRepository(new AprsHistory(database)::page, executor, () -> "N0CALL");
        AprsController controller = new AprsController(new RoomAprsRepository(database, feed),
            (AprsController.Callbacks) aprsCallbacks());
        controller.setTxDestination("APRS");
        controller.setTxPath(RadioAudioService.DEFAULT_DIGIPEATERS);
        controller.setDigipeatingEnabled(true);
        return controller;
    }

    private void useAprs(AprsController controller, String own) throws Exception {
        executor.submit(() -> {
            controller.setCallsign(own);
            controller.postMessage("N0CALL-1", "hello", 146_520_000L);
            controller.submitPositionBeacon(BeaconData.builder().latitude(1.0).longitude(1.0)
                .messagingCapable(true).compressed(true).build());
            APRSPacket message = parse("N0CALL-2>APRS::N0CALL   :hi{01");
            controller.handle(message, AprsSource.RX_RF, 146_520_000L, message.toAX25Frame());
            APRSPacket relayed = parse("N0CALL-3>APRS,WIDE1-1:>relay me");
            controller.handle(relayed, AprsSource.RX_RF, 146_520_000L, relayed.toAX25Frame());
            controller.tick(System.currentTimeMillis() + 10_000);
            return null;
        }).get();
    }

    @Test public void changingTheStationNeverOpensTheGateOnTheWay() throws Exception {
        service.setStation("", false);
        AtomicInteger open = new AtomicInteger();
        java.util.concurrent.atomic.AtomicBoolean running =
            new java.util.concurrent.atomic.AtomicBoolean(true);
        Thread reader = new Thread(() -> {
            while (running.get()) {
                if (service.canSendOnAir()) open.incrementAndGet();
            }
        });
        reader.start();
        // Neither station may transmit, so no reader may ever see permission.
        for (int i = 0; i < 20_000; i++) {
            service.setStation("N0CALL", true);
            service.setStation("", false);
        }
        running.set(false);
        reader.join();

        assertEquals(0, open.get());
    }

    private void idleAprs() throws Exception {
        executor.submit(() -> { }).get();
        ShadowLooper.idleMainLooper();
    }

    private void useAprsOfTheApp() throws Exception {
        AprsController controller = startAprs();
        controller.setCallsign("N0CALL");
        ReflectionHelpers.setField(service, "aprsController", controller);
        ReflectionHelpers.setField(service, "aprsExecutor", executor);
        AprsHistory history = new AprsHistory(database);
        ReflectionHelpers.setField(service, "aprsHistory", history);
        ReflectionHelpers.setField(service, "aprsFeedRepository",
            new AprsFeedRepository(history::page, executor, () -> "N0CALL"));
        service.setAprsEnabled(true);
    }

    @Test public void theChatLearnsWhetherAMessageWasTaken() throws Exception {
        useAprsOfTheApp();
        List<Boolean> answers = new ArrayList<>();
        service.sendChatMessage("N0CALL-1", "hello", answers::add);
        idleAprs();
        listenOnly();
        service.sendChatMessage("N0CALL-1", "hello", answers::add);
        idleAprs();
        assertEquals(List.of(true, false), answers);
    }

    @Test public void aDoubleTapSendsAMessageAgainOnlyOnce() throws Exception {
        useAprsOfTheApp();
        service.sendChatMessage("N0CALL-1", "hello");
        idleAprs();
        long first = database.aprsHistoryDao().allIds().get(0);
        service.sendChatMessageAgain("N0CALL-1", "hello", first);
        service.sendChatMessageAgain("N0CALL-1", "hello", first);
        idleAprs();
        assertEquals(2, database.aprsHistoryDao().allIds().size());
    }

    /** A message to us has arrived; its acknowledgement is due in a second. */
    private AprsController awaitingAcknowledgement() throws Exception {
        AprsController controller = startAprs();
        ReflectionHelpers.setField(service, "aprsController", controller);
        ReflectionHelpers.setField(service, "aprsExecutor", executor);
        executor.submit(() -> {
            controller.setCallsign("N0CALL");
            APRSPacket message = parse("N0CALL-2>APRS::N0CALL   :hi{01");
            controller.handle(message, AprsSource.RX_RF, 146_520_000L, message.toAX25Frame());
            return null;
        }).get();
        return controller;
    }

    private void tickLater(AprsController controller) throws Exception {
        executor.submit(() -> controller.tick(System.currentTimeMillis() + 10_000)).get();
        ShadowLooper.idleMainLooper();
    }

    @Test public void anAcknowledgementDoesNotFollowItsMessageToAnotherFrequency() throws Exception {
        AprsController controller = awaitingAcknowledgement();
        service.tuneToFreq("144.8000");
        tickLater(controller);

        assertTrue(onAir.isEmpty());
    }

    @Test public void aWaitingAcknowledgementGoesOut() throws Exception {
        tickLater(awaitingAcknowledgement());

        assertEquals(1, onAir.size());
    }

    @Test public void anAcknowledgementWaitingWhenAprsGoesOffNeverGoesOut() throws Exception {
        AprsController controller = awaitingAcknowledgement();
        service.setAprsEnabled(false);
        service.setAprsEnabled(true);
        tickLater(controller);

        assertTrue(onAir.isEmpty());
    }

    @Test public void theFeedsPlaceIsOnlyLookedUpWithAprsOn() {
        service.setAprsIsDisplayEnabled(true);
        assertTrue(service.needsAprsLocation());
        service.setAprsEnabled(false);
        assertFalse(service.needsAprsLocation());
    }

    private static final List<AprsController.RfTransmissionPurpose> AUTOMATIC = List.of(
        AprsController.RfTransmissionPurpose.ACKNOWLEDGEMENT,
        AprsController.RfTransmissionPurpose.DIGIPEATED_PACKET);

    private boolean goesOnAir(AprsController.RfTransmissionPurpose purpose) throws Exception {
        Object callbacks = aprsCallbacks();
        Method submit = callbacks.getClass().getDeclaredMethod("submitRf", APRSPacket.class, Long.class,
            AprsController.RfTransmissionPurpose.class);
        submit.setAccessible(true);
        AprsController.RfTransmission result = (AprsController.RfTransmission) submit.invoke(callbacks,
            parse("N0CALL>APRS:>x"), null, purpose);
        return result != null && result.getTransmission() != null;
    }

    private static com.vagell.kv4pht.data.ChannelMemory repeater() {
        com.vagell.kv4pht.data.ChannelMemory memory = new com.vagell.kv4pht.data.ChannelMemory();
        memory.memoryId = 7;
        memory.name = "R";
        memory.frequency = "145.6000";
        memory.offset = com.vagell.kv4pht.data.ChannelMemory.OFFSET_DOWN;
        memory.offsetKhz = 600;
        memory.txTone = "None";
        memory.rxTone = "None";
        return memory;
    }

    @Test public void onARepeaterNothingAutomaticGoesOutButTheUsersOwnDoes() throws Exception {
        service.tuneToMemory(repeater());
        for (AprsController.RfTransmissionPurpose purpose : AprsController.RfTransmissionPurpose.values()) {
            assertEquals(purpose.name(), !AUTOMATIC.contains(purpose), goesOnAir(purpose));
        }
    }

    @Test public void onSimplexAutomaticRepliesGoOut() throws Exception {
        for (AprsController.RfTransmissionPurpose purpose : AUTOMATIC) {
            assertTrue(purpose.name(), goesOnAir(purpose));
        }
    }

    @Test public void theRadioStillOnARepeaterCountsAsOne() throws Exception {
        deviceState(Protocol.DeviceState.builder().flags(Protocol.HOST_STATE_RADIO_CONFIG_VALID)
            .freqRx(145.6f).freqTx(145.0f).build());

        assertTrue(service.isRepeaterChannel());
        for (AprsController.RfTransmissionPurpose purpose : AUTOMATIC) {
            assertFalse(purpose.name(), goesOnAir(purpose));
        }
    }

    @Test public void anUnknownChannelGetsNoAutomaticReply() throws Exception {
        service.getRadioModule().setTxFrequency(0f);
        service.getRadioModule().setRxFrequency(0f);
        for (AprsController.RfTransmissionPurpose purpose : AUTOMATIC) {
            assertFalse(purpose.name(), goesOnAir(purpose));
        }
    }

    @Test public void anAcknowledgementWaitingWhenARepeaterIsTunedIsDropped() throws Exception {
        AprsController controller = awaitingAcknowledgement();
        service.tuneToMemory(repeater());
        executor.submit(() -> { }).get();
        tickLater(controller);

        assertTrue(onAir.isEmpty());
    }
}
