package com.vagell.kv4pht.radio;

import com.vagell.kv4pht.firmware.FirmwareUtils;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The device side of the protocol as firmware 19 behaves, in memory and driven by explicit time (ADR-0014, the Apple
 * app's {@code RadioSimulator}; {@code docs/apple/03-protocol-spec.md} §9). Every call takes the time since power-on in
 * nanoseconds, which must not decrease, and returns the bytes the device writes to the host.
 *
 * <p>With the old firmware it only says so in its HELLO, as this app sends such a radio nothing. Not thread safe.
 */
final class SimulatorDevice {
    private static final int OLD_FIRMWARE_VERSION = 17;
    private static final String DEVICE_ID = "5D1234";
    private static final int BLE_WINDOW_SIZE = 4096;
    private static final long STATUS_PERIOD = TimeUnit.MILLISECONDS.toNanos(500);
    /** {@code TX_AUDIO_TIMEOUT_MS}: 100 audio blocks, truncated to whole milliseconds. */
    private static final long TX_AUDIO_TIMEOUT = TimeUnit.MILLISECONDS.toNanos(
        100L * RadioAudioService.AUDIO_FRAME_SAMPLES * 1000 / RadioAudioService.AUDIO_SAMPLE_RATE);
    private static final long AUDIO_PERIOD =
        TimeUnit.SECONDS.toNanos(RadioAudioService.AUDIO_FRAME_SAMPLES) / RadioAudioService.AUDIO_SAMPLE_RATE;
    /** One FreeDV 2400B frame: 320 Codec2 samples at 8 kHz. */
    private static final long VOICE_FRAME_PERIOD = TimeUnit.MILLISECONDS.toNanos(40);
    private static final long RUNAWAY_TX = TimeUnit.SECONDS.toNanos(200);
    private static final int VOICE_FRAME_BYTES = 7;
    private static final int TONE_HZ = 1000;
    private static final double OVERDRIVE = 3.0;
    private static final int TX_CHANNEL_BYTES = 6;
    private static final int LAST_ERROR_NO_RADIO_MODULE = 1;

    private static final int SESSION_FLAGS = Protocol.HOST_STATE_RX_AUDIO_OPEN
        | Protocol.HOST_STATE_ENABLE_STATUS_REPORTS | Protocol.HOST_STATE_SQ_OPEN_OVERRIDE;
    private static final int FILTERS = Protocol.HOST_STATE_FILTER_PRE | Protocol.HOST_STATE_FILTER_HIGH
        | Protocol.HOST_STATE_FILTER_LOW;
    private static final int GLOBAL_FLAGS = Protocol.HOST_STATE_RADIO_CONFIG_VALID
        | Protocol.HOST_STATE_PTT_REQUESTED | Protocol.HOST_STATE_HIGH_POWER | Protocol.HOST_STATE_RSSI_ENABLED
        | FILTERS | Protocol.HOST_STATE_TX_ALLOWED | Protocol.HOST_STATE_FREEDV_2400B;

    private static final int FEATURE_HL = 1;
    private static final int FEATURE_ESP32_AFSK = 1 << 2;
    private static final int FEATURE_FREEDV = 1 << 3;

    /** Codec2 1300 frames of a voiced sound, the "voiced" vector of {@code tools/codec2-vectors}. */
    private static final int[][] VOICE = {
        {0xF3, 0x9B, 0x06, 0x57, 0x5C, 0xDD, 0x20}, {0xF2, 0xF4, 0x06, 0x57, 0x5C, 0xDD, 0x20},
        {0xF2, 0x56, 0x06, 0x57, 0x5C, 0xDD, 0x20}, {0xF2, 0x13, 0x06, 0x47, 0x5D, 0xDD, 0x20},
        {0xF6, 0x31, 0x06, 0x47, 0x5C, 0xDD, 0x20}, {0xF6, 0xD0, 0x06, 0x47, 0x5C, 0xDD, 0x20},
        {0xF6, 0xB0, 0x06, 0x47, 0x5C, 0xDD, 0x20}, {0xF7, 0xB0, 0x06, 0x47, 0x5C, 0xDD, 0x20},
        {0xF7, 0xD0, 0x06, 0x47, 0x5C, 0xDD, 0x20}, {0xF7, 0x30, 0x06, 0x47, 0x5C, 0xDD, 0x20},
        {0xF5, 0x10, 0x06, 0x47, 0x5C, 0xDD, 0x20}, {0xF5, 0x50, 0x17, 0x47, 0x5D, 0xDD, 0x20},
        {0xF5, 0xF1, 0x17, 0x47, 0x5D, 0xDD, 0x20}, {0xF4, 0x92, 0x17, 0x47, 0x5C, 0xDD, 0x20},
        {0xF4, 0xF5, 0x17, 0x47, 0x4D, 0xDD, 0x20}, {0xF4, 0x7E, 0x17, 0x47, 0x4D, 0xDD, 0x20},
    };

    private final SimulatorSettings settings;
    private final ImaAdpcm.Encoder rxEncoder = new ImaAdpcm.Encoder();
    private final ByteArrayOutputStream output = new ByteArrayOutputStream();
    private final ByteArrayOutputStream packetReports = new ByteArrayOutputStream();
    private final List<byte[]> transmittedPackets = new ArrayList<>();

    private long now;
    private Protocol.HostDesiredState desired;
    private Protocol.HostDesiredState applied;
    private int sessionFlags;
    private boolean radioConfigApplied;
    private int lastError;
    private Protocol.DeviceMode mode = Protocol.DeviceMode.DEVICE_MODE_STOPPED;
    private boolean stateDirty;
    private long lastReport;
    private long txStart;
    private long lastTxAudio;
    private boolean streamingAudio;
    private long lastRxAudio;
    private SimulatorSignal signal;
    private int toneIndex;
    private int voiceFrameIndex;
    private long noiseState = 0x4B563450L;
    private double noiseFiltered;
    private int transmittedAudioBlocks;

    /** The frame the host is writing. */
    private final ByteArrayOutputStream frame = new ByteArrayOutputStream();
    private int frameRawLength;
    private boolean inFrame;
    private boolean escaped;
    private boolean dropFrame;

    SimulatorDevice(SimulatorSettings settings) {
        this.settings = settings;
        float frequency = settings.getBand() == SimulatorSettings.Band.UHF ? 435f : 145.5f;
        // The configuration stored in flash, with a squelch level that shows the squelch at work.
        desired = Protocol.HostDesiredState.builder()
            .sequence(0)
            .memoryId(-1)
            .flags(Protocol.HOST_STATE_RADIO_CONFIG_VALID | Protocol.HOST_STATE_HIGH_POWER
                | Protocol.HOST_STATE_RSSI_ENABLED)
            .bw(Protocol.DRA818_25K)
            .freqTx(frequency)
            .freqRx(frequency)
            .squelch((byte) 3)
            .build();
        applied = Protocol.HostDesiredState.builder().memoryId(-1).build();
        reconcile();
        stateDirty = false;
    }

    // --- What the host and the scenarios do ---

    /** The transport connected; the device sends HELLO. */
    byte[] connect(long time) {
        return step(time, () -> {
            if (settings.isAnswers()) {
                emit(vendorFrame(Protocol.RcvCommand.COMMAND_HELLO, hello()));
            }
        });
    }

    /** Bytes written by the host. */
    byte[] receive(byte[] bytes, long time) {
        return step(time, () -> {
            for (byte b : bytes) {
                deframe(b & 0xFF);
            }
        });
    }

    /** Lets time pass without input. */
    byte[] advance(long time) {
        return step(time, () -> { });
    }

    /** An AX.25 packet without FCS received on air. */
    byte[] hear(byte[] packet, long time) {
        return step(time, () -> emit(kissFrame(Protocol.KISS_CMD_DATA, packet)));
    }

    /** A signal starts or, with null, ends on the receive frequency. */
    byte[] setSignal(SimulatorSignal next, long time) {
        return step(time, () -> {
            if (signal != next) {
                signal = next;
                stateDirty = true;
            }
        });
    }

    /** The packets accepted for transmission since the last call, without FCS. */
    List<byte[]> takeTransmittedPackets() {
        List<byte[]> taken = new ArrayList<>(transmittedPackets);
        transmittedPackets.clear();
        return taken;
    }

    int transmittedAudioBlocks() {
        return transmittedAudioBlocks;
    }

    Protocol.DeviceMode mode() {
        return mode;
    }

    Protocol.DeviceState deviceState() {
        int flags = desired.getFlags() | sessionFlags;
        if (!isSignalOpen() && !isSquelchOverridden()) {
            flags |= Protocol.DEVICE_STATE_SQUELCHED;
        }
        if (mode == Protocol.DeviceMode.DEVICE_MODE_TX) {
            flags |= Protocol.DEVICE_STATE_TX_ACTIVE;
        }
        int rssi = (flags & Protocol.HOST_STATE_RSSI_ENABLED) != 0 && signal != null ? signal.rssi() : 0;
        return Protocol.DeviceState.builder()
            .appliedSequence(applied.getSequence())
            .memoryId(applied.getMemoryId())
            .flags(flags)
            .bw(applied.getBw())
            .freqTx(applied.getFreqTx())
            .freqRx(applied.getFreqRx())
            .ctcssTx(applied.getCtcssTx())
            .squelch(applied.getSquelch())
            .ctcssRx(applied.getCtcssRx())
            .radioModuleStatus(moduleStatus())
            .mode(mode)
            .lastError(lastError)
            .latestRssi(rssi)
            .build();
    }

    // --- Firmware main loop ---

    private byte[] step(long time, Runnable action) {
        if (time < now) {
            throw new IllegalArgumentException("Simulator time must not decrease");
        }
        output.reset();
        for (long deadline = nextDeadline(); deadline <= time; deadline = nextDeadline()) {
            now = Math.max(now, deadline);
            loop();
        }
        now = time;
        action.run();
        loop();
        return output.toByteArray();
    }

    private long nextDeadline() {
        long next = Long.MAX_VALUE;
        if ((sessionFlags & Protocol.HOST_STATE_ENABLE_STATUS_REPORTS) != 0) {
            next = lastReport + STATUS_PERIOD;
        }
        if (streamingAudio && streamsAudio()) {
            next = Math.min(next, lastRxAudio + rxPeriod());
        }
        if (mode == Protocol.DeviceMode.DEVICE_MODE_TX) {
            next = Math.min(next, lastTxAudio + TX_AUDIO_TIMEOUT);
            next = Math.min(next, txStart + RUNAWAY_TX + TimeUnit.MILLISECONDS.toNanos(1));
        }
        return next;
    }

    private void loop() {
        txAudioLoop();
        rxAudioLoop();
        deviceStateLoop();
    }

    private void txAudioLoop() {
        if (mode != Protocol.DeviceMode.DEVICE_MODE_TX) {
            return;
        }
        boolean requested = (desired.getFlags() & Protocol.HOST_STATE_PTT_REQUESTED) != 0;
        if (requested && now - lastTxAudio >= TX_AUDIO_TIMEOUT || now - txStart > RUNAWAY_TX) {
            // The device clears PTT itself and bumps the sequence so the host resyncs.
            desired = desired.withFlags(desired.getFlags() & ~Protocol.HOST_STATE_PTT_REQUESTED)
                .withSequence(desired.getSequence() + 1);
            setMode(idleMode());
        }
    }

    private boolean streamsAudio() {
        return (sessionFlags & Protocol.HOST_STATE_RX_AUDIO_OPEN) != 0 && mode != Protocol.DeviceMode.DEVICE_MODE_TX;
    }

    private boolean isFreeDv() {
        return (desired.getFlags() & Protocol.HOST_STATE_FREEDV_2400B) != 0;
    }

    private long rxPeriod() {
        return isFreeDv() ? VOICE_FRAME_PERIOD : AUDIO_PERIOD;
    }

    private boolean isSquelchOverridden() {
        return (sessionFlags & Protocol.HOST_STATE_SQ_OPEN_OVERRIDE) != 0;
    }

    /** A signal opens the squelch from the set level on, taken as the same as the S-meter value. */
    private boolean isSignalOpen() {
        return signal != null && Protocol.calculateSMeterValue(signal.rssi()) >= (applied.getSquelch() & 0xFF);
    }

    private void rxAudioLoop() {
        if (!streamsAudio()) {
            streamingAudio = false;
            return;
        }
        if (!streamingAudio) {
            streamingAudio = true;
            lastRxAudio = now;
        }
        while (now - lastRxAudio >= rxPeriod()) {
            lastRxAudio += rxPeriod();
            if (!isFreeDv()) {
                short[] samples = nextSamples();
                byte[] block = new byte[RadioAudioService.AUDIO_FRAME_BYTES];
                rxEncoder.encodeBlock(samples, 0, samples.length, block, 0);
                emit(vendorFrame(Protocol.RcvCommand.COMMAND_RX_AUDIO, block));
            } else if (isSignalOpen() || isSquelchOverridden() && signal != null) {
                emit(vendorFrame(Protocol.RcvCommand.COMMAND_RX_DIGITAL, bytes(VOICE[voiceFrameIndex])));
                voiceFrameIndex = (voiceFrameIndex + 1) % VOICE.length;
            }
        }
    }

    private static byte[] bytes(int[] values) {
        byte[] bytes = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            bytes[i] = (byte) values[i];
        }
        return bytes;
    }

    /** The tone of the signal with its noise; silence while squelched. */
    private short[] nextSamples() {
        short[] samples = new short[RadioAudioService.AUDIO_FRAME_SAMPLES];
        boolean open = signal != null && (isSignalOpen() || isSquelchOverridden());
        for (int i = 0; i < samples.length; i++) {
            int index = toneIndex;
            toneIndex = (toneIndex + 1) % RadioAudioService.AUDIO_SAMPLE_RATE;
            if (!open) {
                continue;
            }
            double level = signal.amplitude();
            double tone = level * Math.sin(2 * Math.PI * TONE_HZ * index / RadioAudioService.AUDIO_SAMPLE_RATE);
            if (signal.isDistorted()) {
                tone = Math.max(-level, Math.min(tone * OVERDRIVE, level));
            }
            long noisy = Math.round(tone) + noise(signal.noiseAmplitude());
            samples[i] = (short) Math.max(Short.MIN_VALUE, Math.min(noisy, Short.MAX_VALUE));
        }
        return samples;
    }

    /** Repeatable noise: a SplitMix64 generator through a one-pole low-pass filter. */
    private long noise(int level) {
        noiseState += 0x9E3779B97F4A7C15L;
        long mixed = noiseState;
        mixed = (mixed ^ (mixed >>> 30)) * 0xBF58476D1CE4E5B9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94D049BB133111EBL;
        mixed ^= mixed >>> 31;
        double white = (double) (mixed >>> 11) / (1L << 53) * 2 - 1;
        noiseFiltered = noiseFiltered * 0.5 + white * 0.5;
        return Math.round(noiseFiltered * level);
    }

    private void deviceStateLoop() {
        if ((sessionFlags & Protocol.HOST_STATE_ENABLE_STATUS_REPORTS) == 0) {
            return;
        }
        int before = output.size();
        emit(packetReports.toByteArray());
        packetReports.reset();
        if (stateDirty) {
            emit(deviceStateFrame(deviceState()));
            stateDirty = false;
        }
        if (now - lastReport >= STATUS_PERIOD) {
            lastReport = now;
            if (output.size() == before) {
                emit(deviceStateFrame(deviceState()));
            }
        }
    }

    // --- Frames from the host ---

    private void deframe(int value) {
        if (value == Protocol.KISS_FEND) {
            if (inFrame && !dropFrame && frame.size() > 0) {
                handle(frame.toByteArray(), frameRawLength + 2);
            }
            frame.reset();
            frameRawLength = 0;
            inFrame = true;
            escaped = false;
            dropFrame = false;
            return;
        }
        if (!inFrame || dropFrame) {
            return;
        }
        frameRawLength++;
        if (escaped) {
            escaped = false;
            if (value == Protocol.KISS_TFEND) {
                frame.write(Protocol.KISS_FEND);
            } else if (value == Protocol.KISS_TFESC) {
                frame.write(Protocol.KISS_FESC);
            } else {
                dropFrame = true;
            }
        } else if (value == Protocol.KISS_FESC) {
            escaped = true;
        } else {
            frame.write(value);
        }
        if (frame.size() > Protocol.KISS_MAX_FRAME_SIZE) {
            dropFrame = true;
        }
    }

    /** Every complete frame is acknowledged, also one that is ignored. */
    private void handle(byte[] content, int encodedLength) {
        int command = content[0] & 0xFF;
        byte[] payload = Arrays.copyOfRange(content, 1, content.length);
        if (command == Protocol.KISS_CMD_DATA) {
            if (payload.length > 0 && payload.length <= Protocol.AX25_MAX_KISS_DATA_LEN
                    && (desired.getFlags() & Protocol.HOST_STATE_TX_ALLOWED) != 0) {
                transmittedPackets.add(payload);
            }
        } else if (command == Protocol.KISS_CMD_SETHARDWARE && isVendorFrame(payload)) {
            handleVendor(payload[Protocol.KV4P_VENDOR_HEADER_LEN - 1] & 0xFF,
                Arrays.copyOfRange(payload, Protocol.KV4P_VENDOR_HEADER_LEN, payload.length));
        }
        emit(vendorFrame(Protocol.RcvCommand.COMMAND_WINDOW_UPDATE, littleEndian(4).putInt(encodedLength).array()));
        loop();
    }

    private static boolean isVendorFrame(byte[] payload) {
        return payload.length >= Protocol.KV4P_VENDOR_HEADER_LEN
            && Arrays.equals(Arrays.copyOf(payload, Protocol.KV4P_VENDOR_PREFIX.length), Protocol.KV4P_VENDOR_PREFIX)
            && payload[Protocol.KV4P_VENDOR_PREFIX.length] == Protocol.KV4P_PROTOCOL_VERSION;
    }

    private void handleVendor(int command, byte[] payload) {
        boolean transmitting = mode == Protocol.DeviceMode.DEVICE_MODE_TX;
        if (command == Protocol.SndCommand.COMMAND_HOST_DESIRED_STATE.getValue()) {
            if (payload.length == Protocol.HostDesiredState.BYTE_LEN) {
                apply(desiredState(payload));
            }
        } else if (command == Protocol.SndCommand.COMMAND_HOST_TX_AUDIO.getValue()) {
            // Whole blocks only, several in one frame.
            if (transmitting && !isFreeDv() && payload.length > 0
                    && payload.length % RadioAudioService.AUDIO_FRAME_BYTES == 0) {
                lastTxAudio = now;
                transmittedAudioBlocks += payload.length / RadioAudioService.AUDIO_FRAME_BYTES;
            }
        } else if (command == Protocol.SndCommand.COMMAND_HOST_TX_DIGITAL.getValue()) {
            if (transmitting && isFreeDv() && payload.length == VOICE_FRAME_BYTES) {
                lastTxAudio = now;
            }
        } else if (command == Protocol.SndCommand.COMMAND_HOST_TX_AX25.getValue()) {
            transmit(payload);
        }
    }

    private static Protocol.HostDesiredState desiredState(byte[] payload) {
        ByteBuffer b = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
        return Protocol.HostDesiredState.builder()
            .sequence(b.getInt())
            .memoryId(b.getInt())
            .flags(b.getShort() & 0xFFFF)
            .bw(b.get())
            .freqTx(b.getFloat())
            .freqRx(b.getFloat())
            .ctcssTx(b.get())
            .squelch(b.get())
            .ctcssRx(b.get())
            .build();
    }

    /** Session flags always apply, the global state only with a sequence newer than the applied one. */
    private void apply(Protocol.HostDesiredState incoming) {
        int oldSessionFlags = sessionFlags;
        sessionFlags = incoming.getFlags() & SESSION_FLAGS;
        boolean changed = incoming.getSequence() > applied.getSequence();
        if (changed) {
            desired = incoming.withFlags(incoming.getFlags() & GLOBAL_FLAGS);
        }
        if (changed || sessionFlags != oldSessionFlags) {
            reconcile();
        }
    }

    /** The header selects the channel; unlike KISS DATA it does not need TX_ALLOWED. */
    private void transmit(byte[] payload) {
        int length = payload.length - TX_CHANNEL_BYTES;
        if (length <= 0 || length > Protocol.AX25_MAX_KISS_DATA_LEN) {
            return;
        }
        float frequency = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN).getFloat();
        if (frequency < minFrequency() || frequency > maxFrequency()) {
            return;
        }
        transmittedPackets.add(Arrays.copyOfRange(payload, TX_CHANNEL_BYTES, payload.length));
        // The channel is free: the packet goes out at once, between a report with TX_ACTIVE and one without.
        if ((sessionFlags & Protocol.HOST_STATE_ENABLE_STATUS_REPORTS) != 0
                && mode != Protocol.DeviceMode.DEVICE_MODE_TX) {
            Protocol.DeviceState idle = deviceState();
            write(packetReports, deviceStateFrame(Protocol.DeviceState.builder()
                .appliedSequence(idle.getAppliedSequence())
                .memoryId(idle.getMemoryId())
                .flags(idle.getFlags() | Protocol.DEVICE_STATE_TX_ACTIVE)
                .bw(idle.getBw())
                .freqTx(idle.getFreqTx())
                .freqRx(idle.getFreqRx())
                .ctcssTx(idle.getCtcssTx())
                .squelch(idle.getSquelch())
                .ctcssRx(idle.getCtcssRx())
                .radioModuleStatus(idle.getRadioModuleStatus())
                .mode(Protocol.DeviceMode.DEVICE_MODE_TX)
                .lastError(idle.getLastError())
                .latestRssi(idle.getLatestRssi())
                .build()));
            write(packetReports, deviceStateFrame(idle));
        }
    }

    // --- Radio ---

    /** Firmware 19 reports a missing module and only transmits once the configuration is applied. */
    private void reconcile() {
        int filters = desired.getFlags() & FILTERS;
        applied = applied.withFlags(applied.getFlags() & ~FILTERS | filters);
        lastError = 0;
        boolean configValid = (desired.getFlags() & Protocol.HOST_STATE_RADIO_CONFIG_VALID) != 0;
        if (configValid && isRadioConfigChanged()) {
            if (settings.isRadioModule()) {
                applied = desired.withSequence(applied.getSequence()).withFlags(applied.getFlags());
                radioConfigApplied = true;
            } else {
                lastError = LAST_ERROR_NO_RADIO_MODULE;
            }
        }
        boolean ready = !(configValid && isRadioConfigChanged());
        if (ready) {
            applied = applied.withSequence(desired.getSequence());
        }
        int keyed = Protocol.HOST_STATE_PTT_REQUESTED | Protocol.HOST_STATE_TX_ALLOWED;
        setMode((desired.getFlags() & keyed) == keyed && ready ? Protocol.DeviceMode.DEVICE_MODE_TX : idleMode());
        stateDirty = true;
    }

    private boolean isRadioConfigChanged() {
        return !radioConfigApplied
            || !applied.withSequence(desired.getSequence()).withFlags(desired.getFlags()).equals(desired);
    }

    private Protocol.DeviceMode idleMode() {
        return (sessionFlags & Protocol.HOST_STATE_RX_AUDIO_OPEN) != 0
            ? Protocol.DeviceMode.DEVICE_MODE_RX : Protocol.DeviceMode.DEVICE_MODE_STOPPED;
    }

    private void setMode(Protocol.DeviceMode next) {
        if (next == mode) {
            return;
        }
        mode = next;
        stateDirty = true;
        if (next == Protocol.DeviceMode.DEVICE_MODE_TX) {
            txStart = now;
            lastTxAudio = now;
        }
    }

    // --- Frames to the host ---

    private Protocol.RadioStatus moduleStatus() {
        return settings.isRadioModule()
            ? Protocol.RadioStatus.RADIO_STATUS_FOUND : Protocol.RadioStatus.RADIO_STATUS_NOT_FOUND;
    }

    private float minFrequency() {
        return settings.getBand() == SimulatorSettings.Band.UHF ? 400f : 134f;
    }

    private float maxFrequency() {
        return settings.getBand() == SimulatorSettings.Band.UHF ? 480f : 174f;
    }

    private byte[] hello() {
        boolean current = settings.getFirmware() == SimulatorSettings.Firmware.CURRENT;
        int features = (settings.isPowerSwitch() ? FEATURE_HL : 0) | FEATURE_ESP32_AFSK
            | (current ? FEATURE_FREEDV | Protocol.FEATURE_HAS_NVS_STATUS : 0);
        Protocol.RfModuleType module = settings.getBand() == SimulatorSettings.Band.UHF
            ? Protocol.RfModuleType.RF_SA818_UHF : Protocol.RfModuleType.RF_SA818_VHF;
        ByteBuffer version = littleEndian(17)
            .putShort((short) (current ? FirmwareUtils.PACKAGED_FIRMWARE_VER : OLD_FIRMWARE_VERSION))
            .put((byte) moduleStatus().getValue())
            .putInt(BLE_WINDOW_SIZE)
            .put((byte) module.getValue())
            .putFloat(minFrequency())
            .putFloat(maxFrequency())
            .put((byte) features);
        ByteArrayOutputStream hello = new ByteArrayOutputStream();
        write(hello, version.array());
        write(hello, encode(deviceState()));
        if (current) {
            String name = "kv4p-" + (settings.getBand() == SimulatorSettings.Band.UHF ? "uhf" : "vhf")
                + "-" + DEVICE_ID;
            byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
            hello.write(nameBytes.length);
            write(hello, nameBytes);
        }
        return hello.toByteArray();
    }

    private static byte[] encode(Protocol.DeviceState state) {
        return littleEndian(Protocol.DeviceState.BYTE_LEN)
            .putInt(state.getAppliedSequence())
            .putInt(state.getMemoryId())
            .putShort((short) state.getFlags())
            .put(state.getBw())
            .putFloat(state.getFreqTx())
            .putFloat(state.getFreqRx())
            .put(state.getCtcssTx())
            .put(state.getSquelch())
            .put(state.getCtcssRx())
            .put((byte) state.getRadioModuleStatus().getValue())
            .put((byte) state.getMode().getValue())
            .put((byte) state.getLastError())
            .put((byte) state.getLatestRssi())
            .array();
    }

    private static ByteBuffer littleEndian(int size) {
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static byte[] deviceStateFrame(Protocol.DeviceState state) {
        return vendorFrame(Protocol.RcvCommand.COMMAND_DEVICE_STATE, encode(state));
    }

    private static byte[] vendorFrame(Protocol.RcvCommand command, byte[] payload) {
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        write(content, Protocol.KV4P_VENDOR_PREFIX);
        content.write(Protocol.KV4P_PROTOCOL_VERSION);
        content.write(command.getValue());
        write(content, payload);
        return kissFrame(Protocol.KISS_CMD_SETHARDWARE, content.toByteArray());
    }

    private static byte[] kissFrame(int command, byte[] payload) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(payload.length + 8);
        bytes.write(Protocol.KISS_FEND);
        bytes.write(command);
        for (byte b : payload) {
            int value = b & 0xFF;
            if (value == Protocol.KISS_FEND) {
                bytes.write(Protocol.KISS_FESC);
                bytes.write(Protocol.KISS_TFEND);
            } else if (value == Protocol.KISS_FESC) {
                bytes.write(Protocol.KISS_FESC);
                bytes.write(Protocol.KISS_TFESC);
            } else {
                bytes.write(value);
            }
        }
        bytes.write(Protocol.KISS_FEND);
        return bytes.toByteArray();
    }

    private void emit(byte[] bytes) {
        write(output, bytes);
    }

    private static void write(ByteArrayOutputStream stream, byte[] bytes) {
        stream.write(bytes, 0, bytes.length);
    }
}
