package com.vagell.kv4pht.radio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.os.Looper;
import android.os.PowerManager;
import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import com.vagell.kv4pht.data.AppDatabase;
import com.vagell.kv4pht.data.AprsFeedRow;
import io.github.dkaukov.aprs.AprsEvent;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPowerManager;
import org.robolectric.util.ReflectionHelpers;

/** The whole app service against the simulated radio, in real time. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SimulatorServiceTest {
    @Rule public final InstantTaskExecutorRule liveDataRule = new InstantTaskExecutorRule();
    private ServiceController<RadioAudioService> controller;
    private RadioAudioService service;
    private final List<Integer> sMeter = new ArrayList<>();
    private final List<Boolean> txActive = new ArrayList<>();
    private List<AprsFeedRow> feed = new ArrayList<>();
    private boolean connected;
    private int firmwareRejected;

    @Before public void setUp() {
        // The database outlives a test, but its file does not.
        ReflectionHelpers.setStaticField(AppDatabase.class, "INSTANCE", null);
        // Load SQLite here: a service thread interrupted while loading it would break it for every later test.
        AppDatabase.getInstance(RuntimeEnvironment.getApplication()).getOpenHelper().getWritableDatabase();
        startService();
    }

    private void startService() {
        connected = false;
        feed = new ArrayList<>();
        controller = Robolectric.buildService(RadioAudioService.class);
        Shadows.shadowOf((Application) controller.get().getApplicationContext())
            .grantPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.BLUETOOTH_CONNECT,
                "com.vagell.kv4pht.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION");
        service = controller.create().get();
        service.setCallsign("N0CALL");
        service.setCallbacks(new RadioAudioService.RadioAudioServiceCallbacks() {
            @Override public void radioConnected() {
                connected = true;
            }
            @Override public void radioMissing() {
                connected = false;
            }
            @Override public void sMeterUpdate(int value) {
                sMeter.add(value);
            }
            @Override public void moduleStateChanged(boolean tx, boolean squelched) {
                txActive.add(tx);
            }
            @Override public void incorrectFirmware(int firmwareVer) {
                firmwareRejected = firmwareVer;
            }
        });
        service.getAprsFeed().observeForever(rows -> feed = rows);
        service.start();
    }

    @After public void tearDown() {
        controller.destroy();
    }

    private static void await(String what, BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 800; i++) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(10));
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(10);
        }
        for (String line : org.robolectric.shadows.ShadowLog.getLogs().stream().map(l -> l.tag + ": " + l.msg
                + (l.throwable == null ? "" : " " + l.throwable)).toArray(String[]::new)) {
            System.out.println(line);
        }
        throw new AssertionError("Timed out waiting for " + what);
    }

    private RadioConnectionState state() {
        return service.getConnectionState().getValue();
    }

    private boolean isSimulatorActive() {
        return state() != null && state().hasActiveDevice()
            && state().getActiveDevice().getKind() == RadioDeviceInfo.Kind.SIMULATOR;
    }

    private void connect() throws InterruptedException {
        service.connectSimulator();
        await("the simulator", () -> connected && service.getMode() == RadioMode.RX && isSimulatorActive());
    }

    private AprsEvent event(String from, int type) {
        for (AprsFeedRow row : feed) {
            if (from.equals(row.event.getFromCallsign()) && row.event.getType() == type) {
                return row.event;
            }
        }
        return null;
    }

    private static boolean simulatorThreadRuns() {
        return Thread.getAllStackTraces().keySet().stream()
            .anyMatch(thread -> thread.getName().equals("simulator") && thread.isAlive());
    }

    @Test public void theSimulatorIsNotChosenByItself() throws Exception {
        await("the first state", () -> state() != null && state().getSimulator() != null);
        Thread.sleep(700);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(10));
        assertFalse(state().hasActiveDevice());
        assertFalse(state().isSimulatorChosen());
    }

    @Test public void connectTuneReceiveTransmitDisconnect() throws Exception {
        connect();
        assertTrue(state().isSimulatorChosen());
        assertEquals(RadioAudioService.RadioModuleType.VHF, service.getRadioType());
        assertEquals("Simulator", service.getActiveRadioLabel());
        PowerManager.WakeLock wakeLock = ShadowPowerManager.getLatestWakeLock();
        assertTrue(wakeLock.isHeld());

        service.tuneToFreq("146.5200");
        service.getSimulator().setSignal(SimulatorSignal.S9);
        await("the signal on the S-meter", () -> sMeter.contains(9));

        service.simulateAprsPacket(SimulatorPacket.POSITION);
        await("the received packet", () -> event("N1CALL", AprsEvent.POSITION_TYPE) != null);

        service.startPtt();
        assertEquals(RadioMode.TX, service.getMode());
        await("the radio transmitting", () -> txActive.contains(true));
        service.endPtt();
        txActive.clear();
        await("the radio receiving again", () -> txActive.contains(false) && service.getMode() == RadioMode.RX);

        service.disconnectSimulator();
        await("the disconnect", () -> !isSimulatorActive() && !state().isSimulatorChosen());
        assertFalse(wakeLock.isHeld());
        await("the simulator thread to end", () -> !simulatorThreadRuns());
    }

    @Test public void theStationAcknowledgesAChatMessage() throws Exception {
        connect();
        service.tuneToFreq("144.3900");
        service.sendChatMessage("N1CALL", "Hello");
        await("the acknowledgement", () -> {
            AprsEvent sent = event("N0CALL", AprsEvent.MESSAGE_TYPE);
            return sent != null && sent.getDeliveryState() == AprsEvent.DELIVERY_DELIVERED;
        });
    }

    private long messages() {
        return feed.stream().filter(row -> row.event.getType() == AprsEvent.MESSAGE_TYPE).count();
    }

    @Test public void whatTheSimulatorBroughtIsMarkedAndNotSentAgainForReal() throws Exception {
        service.getSimulator().setAnswering(SimulatorStation.Answering.NONE, 10);
        connect();
        service.tuneToFreq("144.3900");
        service.sendChatMessage("N1CALL", "Hello");
        await("the message", () -> messages() == 1);
        assertTrue(feed.get(0).simulated);

        service.disconnectSimulator();
        await("the message to fail", () -> !isSimulatorActive()
            && event("N0CALL", AprsEvent.MESSAGE_TYPE).getDeliveryState() == AprsEvent.DELIVERY_FAILED);
        List<String> errors = new ArrayList<>();
        service.setCallbacks(new RadioAudioService.RadioAudioServiceCallbacks() {
            @Override public void chatError(String text) {
                errors.add(text);
            }
        });
        service.sendChatMessageAgain("N1CALL", "Hello", feed.get(0).event.getId());
        await("the refusal", () -> !errors.isEmpty());
        assertEquals(1, messages());
    }

    @Test public void whatWasStartedForOneRadioIsDroppedOnAnother() throws Exception {
        List<String> used = new ArrayList<>();
        java.util.function.Consumer<String> late = service.onSameRadio(used::add);
        late.accept("same");
        connect();
        late.accept("a position asked for before the switch");
        assertEquals(List.of("same"), used);
    }

    @Test public void askingForAUsbRadioKeepsTheSimulatorUntilThatOneOpens() throws Exception {
        connect();
        service.connectUsb("/dev/bus/usb/none");
        await("the failure", () -> state().getConnectionError() != null);
        assertTrue(state().isSimulatorChosen());
        assertTrue(isSimulatorActive());
    }

    @Test public void theNotificationSaysSimulatorFromTheStart() throws Exception {
        connect();
        android.app.Notification notification = Shadows.shadowOf(
                service.getSystemService(android.app.NotificationManager.class))
            .getAllNotifications().get(0);
        assertEquals("kv4p HT – Simulator",
            notification.extras.getString(android.app.Notification.EXTRA_TITLE));
    }

    @Test public void aLostConnectionComesBackWhenTheUserAsks() throws Exception {
        connect();
        service.getSimulator().loseConnection();
        await("the loss", () -> !connected && !isSimulatorActive());
        Thread.sleep(700);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(10));
        assertFalse(isSimulatorActive());
        assertTrue(state().isSimulatorChosen());
        connect();
    }

    @Test public void anOldFirmwareAsksForAnUpdateAndCannotBeFlashed() throws Exception {
        service.getSimulator().setSettings(
            service.getSimulator().getSettings().withFirmware(SimulatorSettings.Firmware.OLD));
        service.connectSimulator();
        await("the refusal", () -> firmwareRejected == 17);
    }

    @Test public void theChoiceIsRemembered() throws Exception {
        connect();
        service.getSimulator().setSettings(
            service.getSimulator().getSettings().withBand(SimulatorSettings.Band.UHF));
        Thread.sleep(300); // Written on the service's storage thread.
        controller.destroy();
        startService();
        await("the remembered simulator", () -> connected && isSimulatorActive());
        assertEquals(RadioAudioService.RadioModuleType.UHF, service.getRadioType());
    }

    @Test public void nothingOfTheSimulatorReachesTheInternet() throws Exception {
        List<String> lines = new CopyOnWriteArrayList<>();
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Thread reader = new Thread(() -> {
                try (Socket socket = server.accept()) {
                    OutputStream out = socket.getOutputStream();
                    out.write("# test\r\n".getBytes(StandardCharsets.US_ASCII));
                    BufferedReader in = new BufferedReader(
                        new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                    for (String line = in.readLine(); line != null; line = in.readLine()) {
                        lines.add(line);
                        if (line.startsWith("user ")) {
                            out.write("# logresp N0CALL verified\r\n".getBytes(StandardCharsets.US_ASCII));
                        }
                    }
                } catch (java.io.IOException closed) {
                    // The test ended.
                }
            });
            reader.setDaemon(true);
            reader.start();
            io.github.dkaukov.aprs.AprsIsClient client =
                ReflectionHelpers.getField(service, "aprsIsClient");
            client.setServer("127.0.0.1:" + server.getLocalPort());
            service.setAprsIgateEnabled(true);
            await("the APRS-IS login", () -> lines.stream().anyMatch(line -> line.startsWith("user ")));
            connect();
            service.tuneToFreq("144.3900");

            service.simulateAprsPacket(SimulatorPacket.POSITION);
            await("the received packet", () -> event("N1CALL", AprsEvent.POSITION_TYPE) != null);
            service.sendChatMessage("N1CALL", "Hello");
            await("the message to have gone through the simulator", () -> {
                AprsEvent sent = event("N0CALL", AprsEvent.MESSAGE_TYPE);
                return sent != null && sent.getDeliveryState() == AprsEvent.DELIVERY_DELIVERED;
            });

            // The same link does carry what a real radio hears.
            service.disconnectSimulator();
            await("the disconnect", () -> !isSimulatorActive());
            Object heard = SimulatorPacket.STATUS.frame("N0CALL");
            ReflectionHelpers.callInstanceMethod(service, "handleAx25Packet",
                ReflectionHelpers.ClassParameter.from(byte[].class, heard),
                ReflectionHelpers.ClassParameter.from(int.class, 0),
                ReflectionHelpers.ClassParameter.from(int.class, ((byte[]) heard).length));
            await("the gated packet", () -> lines.stream().anyMatch(line -> line.startsWith("N1CALL>")));
            // One queue feeds the server, so anything of the simulator would have arrived before this.
            assertTrue(lines.toString(), lines.stream().filter(line -> line.contains(">")).count() == 1
                && lines.stream().noneMatch(line -> line.contains("Test position") || line.contains("Hello")));
        }
    }
}
