package com.vagell.kv4pht.radio;

import android.os.Handler;
import java.io.IOException;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * The link to the simulated radio. The device runs on a thread of its own; what it writes reaches the listener on the
 * handler, as with a real radio. Nothing leaves the app, and {@link #close()} ends the thread.
 */
final class SimulatorRadioTransport implements RadioTransport {
    static final String ID = "simulator";
    private static final long TICK_MS = 10;

    private final Handler handler;
    private final String name;
    private final SimulatorDevice device;
    private final SimulatorStation station;
    private final long powerOnReal = System.nanoTime();
    private volatile Listener listener;
    private volatile ScheduledExecutorService executor;

    SimulatorRadioTransport(Handler handler, String name, SimulatorSettings settings, SimulatorStation station) {
        this.handler = handler;
        this.name = name;
        this.device = new SimulatorDevice(settings);
        this.station = station;
    }

    @Override
    public void start(Listener listener) {
        this.listener = listener;
        executor = Executors.newSingleThreadScheduledExecutor(task -> new Thread(task, "simulator"));
        listener.onReady();
        run(() -> deliver(device.connect(elapsed())));
        executor.scheduleWithFixedDelay(() -> deliver(device.advance(elapsed())), TICK_MS, TICK_MS,
            TimeUnit.MILLISECONDS);
    }

    @Override
    public void close() {
        listener = null;
        ScheduledExecutorService running = executor;
        executor = null;
        if (running != null) {
            running.shutdownNow();
        }
    }

    @Override
    public boolean isReady() {
        return executor != null;
    }

    @Override
    public void writeAsync(byte[] bytes) {
        byte[] copy = bytes.clone();
        run(() -> {
            deliver(device.receive(copy, elapsed()));
            for (byte[] packet : device.takeTransmittedPackets()) {
                for (SimulatorStation.Answer answer : station.answers(packet)) {
                    schedule(() -> deliver(device.hear(answer.packet, elapsed())), answer.delayMs);
                }
            }
        });
    }

    /** A signal starts or, with null, ends on the receive frequency. */
    void setSignal(SimulatorSignal signal) {
        run(() -> deliver(device.setSignal(signal, elapsed())));
    }

    /** An AX.25 packet without FCS received on air. */
    void hear(byte[] packet) {
        run(() -> deliver(device.hear(packet, elapsed())));
    }

    /** The link fails, as when a radio goes out of range. */
    void loseConnection() {
        handler.post(() -> {
            Listener current = listener;
            if (current != null) {
                current.onError(new IOException("Simulated loss of the connection"));
            }
        });
    }

    private long elapsed() {
        return System.nanoTime() - powerOnReal;
    }

    private void deliver(byte[] bytes) {
        if (bytes.length == 0) {
            return;
        }
        handler.post(() -> {
            Listener current = listener;
            if (current != null) {
                current.onBytes(bytes);
            }
        });
    }

    private void run(Runnable task) {
        schedule(task, 0);
    }

    private void schedule(Runnable task, long delayMs) {
        ScheduledExecutorService running = executor;
        if (running == null) {
            return;
        }
        try {
            running.schedule(task, delayMs, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            // Closed meanwhile.
        }
    }

    @Override
    public boolean supportsFirmwareFlashing() {
        return false;
    }

    @Override
    public boolean prepareForFirmwareFlashing() {
        return false;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public String getDeviceId() {
        return ID;
    }

    @Override
    public RadioLinkType getLinkType() {
        return RadioLinkType.SIMULATOR;
    }
}
