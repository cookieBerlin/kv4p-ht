package com.vagell.kv4pht.radio;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A received signal, one for each value of the S-meter, which is its ordinal. FM stays equally loud in reality; here
 * the tone grows out of the noise on purpose, so that the strengths can be told apart by ear (as the Apple app).
 */
public enum SimulatorSignal {
    S0(0, 0, 25), S1(17, 5, 25), S2(22, 10, 25), S3(27, 20, 25), S4(32, 30, 20), S5(37, 45, 15), S6(42, 60, 10),
    S7(47, 75, 6), S8(52, 90, 3), S9(57, 100, 0), S9_PLUS_20(74, 100, 0), S9_PLUS_40(90, 100, 0),
    S9_PLUS_60(107, 100, 0), OVERLOAD(110, 100, 0);

    private static final int FULL_LEVEL = 8000;

    /** The raw SA818 RSSI that the S-meter shows as this value. */
    private final int rssi;
    private final int tone;
    private final int noise;

    SimulatorSignal(int rssi, int tonePercent, int noisePercent) {
        this.rssi = rssi;
        this.tone = FULL_LEVEL * tonePercent / 100;
        this.noise = FULL_LEVEL * noisePercent / 100;
    }

    int rssi() {
        return rssi;
    }

    int amplitude() {
        return tone;
    }

    int noiseAmplitude() {
        return noise;
    }

    /** The tone is clipped, as in an overloaded receiver. */
    boolean isDistorted() {
        return this == OVERLOAD;
    }

    /** Every strength up to overload and back, one after the other. */
    public static List<SimulatorSignal> ramp() {
        List<SimulatorSignal> ramp = new ArrayList<>(List.of(values()));
        List<SimulatorSignal> down = new ArrayList<>(List.of(values()));
        down.remove(down.size() - 1);
        Collections.reverse(down);
        ramp.addAll(down);
        return ramp;
    }
}
