package com.vagell.kv4pht.radio;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The simulated radio, read and written through the app's own protocol code. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SimulatorDeviceTest {
    private static final long MS = 1_000_000L;

    /** What the app understands of the bytes a device wrote, and the frames the app would send. */
    static final class Host {
        final List<Protocol.RcvCommand> commands = new ArrayList<>();
        final List<Protocol.DeviceState> states = new ArrayList<>();
        final List<byte[]> audio = new ArrayList<>();
        final List<byte[]> digital = new ArrayList<>();
        final List<byte[]> packets = new ArrayList<>();
        final List<Integer> windows = new ArrayList<>();
        final List<Protocol.Hello> hellos = new ArrayList<>();
        int invalidHellos;
        private final List<byte[]> outgoing = new ArrayList<>();
        final Protocol.Sender sender = new Protocol.Sender(outgoing::add, false);
        private final Protocol.KissParser parser = new Protocol.KissParser((command, buffer, offset, len) -> {
            commands.add(command);
            switch (command) {
                case COMMAND_HELLO:
                    if (Protocol.Hello.from(buffer, offset, len).map(hellos::add).orElse(false)) break;
                    invalidHellos++;
                    break;
                case COMMAND_DEVICE_STATE:
                    Protocol.DeviceState.from(buffer, offset, len).ifPresent(states::add);
                    break;
                case COMMAND_WINDOW_UPDATE:
                    Protocol.WindowUpdate.from(buffer, offset, len).ifPresent(w -> windows.add(w.getSize()));
                    break;
                case COMMAND_RX_AUDIO:
                    audio.add(copy(buffer, offset, len));
                    break;
                case COMMAND_RX_DIGITAL:
                    digital.add(copy(buffer, offset, len));
                    break;
                default:
                    break;
            }
        }, (buffer, offset, len) -> packets.add(copy(buffer, offset, len)));

        private static byte[] copy(ByteBuffer buffer, int offset, int len) {
            byte[] bytes = new byte[len];
            for (int i = 0; i < len; i++) bytes[i] = buffer.get(offset + i);
            return bytes;
        }

        void read(byte[] bytes) {
            parser.processBytes(bytes);
        }

        /** Sends what was queued with {@link #sender} to the device. */
        void write(SimulatorDevice device, long nanos) {
            for (byte[] frame : outgoing) read(device.receive(frame, nanos));
            outgoing.clear();
        }

        Protocol.DeviceState last() {
            return states.get(states.size() - 1);
        }
    }

    private static Protocol.HostDesiredState desired(int sequence, int flags) {
        return Protocol.HostDesiredState.builder().sequence(sequence).memoryId(-1).flags(flags)
            .bw(Protocol.DRA818_25K).freqTx(145.5f).freqRx(145.5f).squelch((byte) 3).build();
    }

    private static final int SESSION = Protocol.HOST_STATE_RX_AUDIO_OPEN | Protocol.HOST_STATE_ENABLE_STATUS_REPORTS;
    private static final int CONFIG = Protocol.HOST_STATE_RADIO_CONFIG_VALID | Protocol.HOST_STATE_HIGH_POWER
        | Protocol.HOST_STATE_RSSI_ENABLED | Protocol.HOST_STATE_TX_ALLOWED;

    private static Host connected(SimulatorDevice device) {
        Host host = new Host();
        host.read(device.connect(0));
        return host;
    }

    /** A connected device with audio open and status reports, sequence 1. */
    private static Host open(SimulatorDevice device) {
        Host host = connected(device);
        host.sender.sendDesiredState(desired(1, CONFIG | SESSION));
        host.write(device, MS);
        return host;
    }

    @Test public void helloNamesTheRadioAsFirmware19Does() {
        Host host = connected(new SimulatorDevice(new SimulatorSettings()));
        Protocol.Hello hello = host.hellos.get(0);
        Protocol.FirmwareVersion version = hello.getVersion();
        assertEquals(19, version.getVer());
        assertEquals(Protocol.RfModuleType.RF_SA818_VHF, version.getModuleType());
        assertEquals("kv4p-vhf-5D1234", hello.getName());
        assertEquals(4096, version.getWindowSize());
        assertEquals(134f, version.getMinRadioFreq(), 0);
        assertEquals(174f, version.getMaxRadioFreq(), 0);
        assertTrue(version.isHasHl());
        assertTrue(version.isHasFreeDv2400b());
        assertTrue(version.isHasNvsStatus());
        assertFalse(version.isNvsMissing());
        assertEquals(145.5f, hello.getDeviceState().getFreqRx(), 0);
        assertEquals(3, hello.getDeviceState().getSquelch());
        assertTrue(hello.getDeviceState().hasRadioConfig());
    }

    @Test public void uhfWithoutPowerSwitch() {
        SimulatorSettings settings = new SimulatorSettings(SimulatorSettings.Band.UHF,
            SimulatorSettings.Firmware.CURRENT, false, true, true);
        Protocol.Hello hello = connected(new SimulatorDevice(settings)).hellos.get(0);
        assertEquals("kv4p-uhf-5D1234", hello.getName());
        assertEquals(400f, hello.getVersion().getMinRadioFreq(), 0);
        assertEquals(435f, hello.getDeviceState().getFreqRx(), 0);
        assertFalse(hello.getVersion().isHasHl());
    }

    @Test public void oldFirmwareSendsAHelloWithoutNameWhichThisAppRejects() {
        SimulatorSettings settings = new SimulatorSettings(SimulatorSettings.Band.VHF,
            SimulatorSettings.Firmware.OLD, true, true, true);
        Host host = connected(new SimulatorDevice(settings));
        assertEquals(1, host.invalidHellos);
    }

    @Test public void aRadioThatDoesNotAnswerSendsNothing() {
        SimulatorSettings settings = new SimulatorSettings(SimulatorSettings.Band.VHF,
            SimulatorSettings.Firmware.CURRENT, true, true, false);
        assertEquals(0, new SimulatorDevice(settings).connect(0).length);
    }

    @Test public void aMissingModuleIsReportedAndNeverTransmits() {
        SimulatorSettings settings = new SimulatorSettings(SimulatorSettings.Band.VHF,
            SimulatorSettings.Firmware.CURRENT, true, false, true);
        SimulatorDevice device = new SimulatorDevice(settings);
        Host host = connected(device);
        assertEquals(Protocol.RadioStatus.RADIO_STATUS_NOT_FOUND, host.hellos.get(0).getVersion().getRadioModuleStatus());
        host.sender.sendDesiredState(desired(1, CONFIG | SESSION | Protocol.HOST_STATE_PTT_REQUESTED));
        host.write(device, MS);
        assertEquals(1, host.last().getLastError());
        assertEquals(Protocol.DeviceMode.DEVICE_MODE_RX, host.last().getMode());
    }

    @Test public void everyFrameIsAcknowledgedAndOnlyNewerSequencesApply() {
        SimulatorDevice device = new SimulatorDevice(new SimulatorSettings());
        Host host = connected(device);
        host.sender.sendDesiredState(desired(2, CONFIG | SESSION));
        host.write(device, MS);
        assertEquals(1, host.windows.size());
        assertEquals(2, host.last().getAppliedSequence());
        assertEquals(Protocol.DeviceMode.DEVICE_MODE_RX, host.last().getMode());
        host.sender.sendDesiredState(desired(1, CONFIG | SESSION).withFreqRx(146f));
        host.write(device, 2 * MS);
        assertEquals(2, host.windows.size());
        assertEquals(145.5f, device.deviceState().getFreqRx(), 0);
    }

    @Test public void reportsStatusEveryHalfSecond() {
        SimulatorDevice device = new SimulatorDevice(new SimulatorSettings());
        Host host = open(device);
        int reports = host.states.size();
        host.read(device.advance(1_600 * MS));
        assertEquals(reports + 3, host.states.size());
    }

    @Test public void squelchFollowsTheSignalAndAudioComesInRealTime() {
        SimulatorDevice device = new SimulatorDevice(new SimulatorSettings());
        Host host = open(device);
        assertTrue((host.last().getFlags() & Protocol.DEVICE_STATE_SQUELCHED) != 0);
        host.read(device.advance(1_001 * MS));
        assertEquals(64, host.audio.size()); // 249 samples at 16 kHz each
        assertEquals(128, host.audio.get(0).length);
        assertEquals(0, peak(host.audio.get(63)), 100);

        host.read(device.setSignal(SimulatorSignal.S9, 1_001 * MS));
        assertTrue((host.last().getFlags() & Protocol.DEVICE_STATE_SQUELCHED) == 0);
        assertEquals(57, host.last().getLatestRssi());
        assertEquals(9, Protocol.calculateSMeterValue(host.last().getLatestRssi()));
        host.audio.clear();
        host.read(device.advance(1_100 * MS));
        assertTrue(peak(host.audio.get(host.audio.size() - 1)) > 4000);
    }

    @Test public void aSignalBelowTheSquelchLevelStaysMuted() {
        SimulatorDevice device = new SimulatorDevice(new SimulatorSettings());
        Host host = open(device);
        host.read(device.setSignal(SimulatorSignal.S2, 2 * MS));
        assertTrue((host.last().getFlags() & Protocol.DEVICE_STATE_SQUELCHED) != 0);
        host.read(device.setSignal(SimulatorSignal.S3, 3 * MS));
        assertEquals(3, Protocol.calculateSMeterValue(host.last().getLatestRssi()));
        assertEquals(0, host.last().getFlags() & Protocol.DEVICE_STATE_SQUELCHED);
    }

    @Test public void theSMeterShowsEveryStrengthAsChosen() {
        SimulatorSignal[] signals = SimulatorSignal.values();
        assertEquals(14, signals.length);
        for (SimulatorSignal signal : signals) {
            assertEquals(signal.name(), signal.ordinal(), Protocol.calculateSMeterValue(signal.rssi()));
        }
        assertEquals(27, SimulatorSignal.ramp().size());
    }

    @Test public void freeDvBringsVoiceFramesInsteadOfAudio() {
        SimulatorDevice device = new SimulatorDevice(new SimulatorSettings());
        Host host = connected(device);
        host.sender.sendDesiredState(desired(1, CONFIG | SESSION | Protocol.HOST_STATE_FREEDV_2400B));
        host.write(device, MS);
        host.read(device.setSignal(SimulatorSignal.S9, MS));
        host.read(device.advance(401 * MS));
        assertEquals(10, host.digital.size());
        assertEquals(7, host.digital.get(0).length);
        assertTrue(host.audio.isEmpty());
    }

    @Test public void receivedPacketsArriveAsKissData() {
        SimulatorDevice device = new SimulatorDevice(new SimulatorSettings());
        Host host = open(device);
        byte[] packet = {1, 2, (byte) 0xC0, 3, (byte) 0xDB};
        host.read(device.hear(packet, 2 * MS));
        assertArrayEquals(packet, host.packets.get(0));
    }

    @Test public void transmitsWhileAudioArrivesAndTheWatchdogEndsItAfter1556Milliseconds() {
        SimulatorDevice device = new SimulatorDevice(new SimulatorSettings());
        Host host = open(device);
        host.sender.sendDesiredState(desired(2, CONFIG | SESSION | Protocol.HOST_STATE_PTT_REQUESTED));
        host.write(device, 10 * MS);
        assertEquals(Protocol.DeviceMode.DEVICE_MODE_TX, host.last().getMode());
        assertTrue((host.last().getFlags() & Protocol.DEVICE_STATE_TX_ACTIVE) != 0);

        host.sender.txAudio(new byte[256], 256);
        host.write(device, 1_500 * MS);
        assertEquals(2, device.transmittedAudioBlocks());
        host.read(device.advance(3_055 * MS));
        assertEquals(Protocol.DeviceMode.DEVICE_MODE_TX, host.last().getMode());
        host.read(device.advance(3_057 * MS));
        assertEquals(Protocol.DeviceMode.DEVICE_MODE_RX, host.last().getMode());
        assertEquals(2, host.last().getAppliedSequence()); // stays behind until the next state, as in firmware 19
        assertEquals(0, host.last().getFlags() & Protocol.HOST_STATE_PTT_REQUESTED);
    }

    @Test public void endsARunawayTransmissionAfter200Seconds() {
        SimulatorDevice device = new SimulatorDevice(new SimulatorSettings());
        Host host = open(device);
        host.sender.sendDesiredState(desired(2, CONFIG | SESSION | Protocol.HOST_STATE_PTT_REQUESTED));
        host.write(device, MS);
        for (long ms = 1_000; ms <= 201_000; ms += 1_000) {
            host.sender.txAudio(new byte[128], 128);
            host.write(device, ms * MS);
        }
        assertEquals(Protocol.DeviceMode.DEVICE_MODE_RX, device.mode());
    }

    @Test public void noTransmissionWithoutTxAllowed() {
        SimulatorDevice device = new SimulatorDevice(new SimulatorSettings());
        Host host = connected(device);
        int flags = (CONFIG | SESSION | Protocol.HOST_STATE_PTT_REQUESTED) & ~Protocol.HOST_STATE_TX_ALLOWED;
        host.sender.sendDesiredState(desired(1, flags));
        host.write(device, MS);
        assertEquals(Protocol.DeviceMode.DEVICE_MODE_RX, device.mode());
        host.sender.txAx25(new byte[] {1, 2, 3});
        host.write(device, 2 * MS);
        assertTrue(device.takeTransmittedPackets().isEmpty());
    }

    @Test public void aPacketForAnotherChannelShowsTheTransmitterBriefly() {
        SimulatorDevice device = new SimulatorDevice(new SimulatorSettings());
        Host host = open(device);
        host.states.clear();
        host.sender.txAx25OnFrequency(144.8f, Protocol.DRA818_25K, (byte) 0, new byte[] {1, 2, 3});
        host.write(device, 2 * MS);
        assertEquals(Protocol.DeviceMode.DEVICE_MODE_TX, host.states.get(0).getMode());
        assertEquals(Protocol.DeviceMode.DEVICE_MODE_RX, host.states.get(1).getMode());
        List<byte[]> sent = device.takeTransmittedPackets();
        assertEquals(1, sent.size());
        assertArrayEquals(new byte[] {1, 2, 3}, sent.get(0));
        assertTrue(device.takeTransmittedPackets().isEmpty());
    }

    /** The loudest decoded sample of a block. */
    private static int peak(byte[] block) {
        short[] samples = new short[RadioAudioService.AUDIO_FRAME_SAMPLES];
        int count = ImaAdpcm.decodeBlock(block, 0, block.length, samples, 0, samples.length);
        int peak = 0;
        for (int i = 0; i < count; i++) peak = Math.max(peak, Math.abs(samples[i]));
        return peak;
    }
}
