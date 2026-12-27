package com.vagell.kv4pht.radio;

import android.os.Handler;
import com.vagell.kv4pht.data.AppDatabase;
import com.vagell.kv4pht.data.AppSetting;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import lombok.Getter;

/**
 * The simulator as the user's choice of radio: whether it is chosen, how it behaves, and what one can do with it
 * while it is connected. The choice and the settings are kept on the device. Used on the main thread.
 */
public final class SimulatorSession {
    private static final String CHOSEN = "simulatorChosen";
    private static final String BAND = "simulatorBand";
    private static final String FIRMWARE = "simulatorFirmware";
    private static final String POWER_SWITCH = "simulatorPowerSwitch";
    private static final String RADIO_MODULE = "simulatorRadioModule";
    private static final String ANSWERS = "simulatorAnswers";
    private static final String MESSAGE_ANSWER = "simulatorMessageAnswer";
    private static final String REPLY_DELAY = "simulatorReplyDelaySeconds";
    private static final long RAMP_STEP_MS = 1_000;

    private final Handler handler;
    /** The user chose the simulator, so the next start has it chosen again. */
    @Getter
    private boolean chosen;
    /** The connection was lost; it comes back when the user asks. */
    @Getter
    private boolean held;
    @Getter
    private boolean loading;
    @Getter
    private SimulatorSettings settings = new SimulatorSettings();
    @Getter
    private SimulatorStation.Answering answering = SimulatorStation.Answering.ACKNOWLEDGE;
    @Getter
    private int replyDelaySeconds = 10;
    /** The received signal chosen for the running connection, or null. */
    @Getter
    private SimulatorSignal signal;
    private final SimulatorStation station = new SimulatorStation();
    private SimulatorRadioTransport transport;
    private Runnable rampStep;
    /** What the user changed while the stored values were being read; that wins. */
    private final Map<String, String> changed = new LinkedHashMap<>();
    private ExecutorService store;
    private AppDatabase database;

    SimulatorSession(Handler handler) {
        this.handler = handler;
    }

    /** Reads what is stored; {@code loaded} runs on the main thread afterwards. */
    void load(ExecutorService executor, AppDatabase appDatabase, Runnable loaded) {
        store = executor;
        database = appDatabase;
        loading = true;
        executor.execute(() -> {
            Map<String, String> values = new LinkedHashMap<>();
            try {
                for (String key : new String[] {CHOSEN, BAND, FIRMWARE, POWER_SWITCH, RADIO_MODULE, ANSWERS,
                        MESSAGE_ANSWER, REPLY_DELAY}) {
                    AppSetting setting = appDatabase.appSettingDao().getByName(key);
                    if (setting != null) {
                        values.put(key, setting.value);
                    }
                }
            } catch (RuntimeException e) {
                android.util.Log.w("Simulator", "Unable to read the simulator settings", e);
            }
            handler.post(() -> {
                values.putAll(changed);
                apply(values);
                loading = false;
                loaded.run();
            });
        });
    }

    private void apply(Map<String, String> values) {
        chosen = Boolean.parseBoolean(values.get(CHOSEN));
        SimulatorSettings defaults = new SimulatorSettings();
        settings = new SimulatorSettings(
            value(values, BAND, defaults.getBand(), SimulatorSettings.Band.values()),
            value(values, FIRMWARE, defaults.getFirmware(), SimulatorSettings.Firmware.values()),
            flag(values, POWER_SWITCH), flag(values, RADIO_MODULE), flag(values, ANSWERS));
        answering = value(values, MESSAGE_ANSWER, answering, SimulatorStation.Answering.values());
        String delay = values.get(REPLY_DELAY);
        if (delay != null && delay.matches("\\d{1,4}")) {
            replyDelaySeconds = Integer.parseInt(delay);
        }
        station.setAnswering(answering, replyDelaySeconds);
    }

    private static boolean flag(Map<String, String> values, String key) {
        return !"false".equals(values.get(key));
    }

    private static <T extends Enum<T>> T value(Map<String, String> values, String key, T fallback, T[] all) {
        for (T candidate : all) {
            if (candidate.name().equals(values.get(key))) {
                return candidate;
            }
        }
        return fallback;
    }

    private void save(String key, Object value) {
        String text = value instanceof Enum ? ((Enum<?>) value).name() : String.valueOf(value);
        changed.put(key, text);
        if (store == null) {
            return;
        }
        AppDatabase target = database;
        try {
            store.execute(() -> target.saveAppSetting(key, text));
        } catch (RejectedExecutionException e) {
            android.util.Log.d("Simulator", "Not saved after shutdown", e);
        }
    }

    /** Takes effect at the next connection. */
    public void setSettings(SimulatorSettings next) {
        settings = next;
        save(BAND, next.getBand());
        save(FIRMWARE, next.getFirmware());
        save(POWER_SWITCH, next.isPowerSwitch());
        save(RADIO_MODULE, next.isRadioModule());
        save(ANSWERS, next.isAnswers());
    }

    /** Takes effect at once. */
    public void setAnswering(SimulatorStation.Answering next, int delaySeconds) {
        answering = next;
        replyDelaySeconds = delaySeconds;
        station.setAnswering(next, delaySeconds);
        save(MESSAGE_ANSWER, next);
        save(REPLY_DELAY, delaySeconds);
    }

    /** The user chose the simulator, or a real radio. */
    void choose(boolean simulator) {
        held = false;
        chosen = simulator;
        save(CHOSEN, simulator);
    }

    /** The transport of a new connection. */
    SimulatorRadioTransport open(String name) {
        transport = new SimulatorRadioTransport(handler, name, settings, station);
        return transport;
    }

    /** The connection has ended, however it did. */
    void closed() {
        stopRamp();
        signal = null;
        transport = null;
    }

    public boolean isConnected() {
        return transport != null;
    }

    public boolean isRampRunning() {
        return rampStep != null;
    }

    public void setSignal(SimulatorSignal next) {
        stopRamp();
        receive(next);
    }

    private void receive(SimulatorSignal next) {
        if (transport != null) {
            signal = next;
            transport.setSignal(next);
        }
    }

    /** Runs the signal through all strengths up and down, one per second, or ends doing so. */
    public void toggleRamp() {
        if (rampStep != null) {
            setSignal(null);
            return;
        }
        List<SimulatorSignal> ramp = SimulatorSignal.ramp();
        rampStep = new Runnable() {
            private int step;

            @Override
            public void run() {
                if (step == ramp.size()) {
                    setSignal(null);
                    return;
                }
                receive(ramp.get(step++));
                handler.postDelayed(this, RAMP_STEP_MS);
            }
        };
        rampStep.run();
    }

    private void stopRamp() {
        if (rampStep != null) {
            handler.removeCallbacks(rampStep);
            rampStep = null;
        }
    }

    /** An AX.25 packet without FCS received on air. */
    void hear(byte[] packet) {
        if (transport != null) {
            transport.hear(packet);
        }
    }

    public void loseConnection() {
        if (transport != null) {
            held = true;
            transport.loseConnection();
        }
    }
}
