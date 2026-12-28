/*
kv4p HT (see http://kv4p.com)
Copyright (C) 2024 Vance Vagell

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program. If not, see <http://www.gnu.org/licenses/>.
*/

package com.vagell.kv4pht.radio;

import androidx.annotation.Nullable;

/**
 * The tone that opens a repeater, and the silence that gives the radio time to open up first.
 * The same values as the Apple app (docs/apple/adr/0045-repeater-access-tone.md).
 */
public final class AccessTone {
    public static final int[] FREQUENCIES = {1000, 1450, 1750, 2100};
    public static final int[] LENGTHS_MS = {250, 500, 1000, 2000, 3000, 4000, 5000};
    public static final int[] WAITS_MS = {0, 100, 200, 300, 500, 1000};
    public static final int DEFAULT_LENGTH_MS = 1000;
    public static final int DEFAULT_WAIT_MS = 200;

    /** Half of full scale, for now: the deviation it causes is for a hardware test to check. */
    private static final double LEVEL = 0.5;
    /** On the phone a tone sounds far louder than speech at the same level. */
    private static final double DEVICE_LEVEL = 0.02;
    /** Keeps the edges from clicking, which would splatter on air. */
    private static final double RAMP_SECONDS = 0.005;

    public final int frequency;
    public final int lengthMs;
    public final int waitMs;

    public AccessTone(int frequency, int lengthMs, int waitMs) {
        this.frequency = frequency;
        this.lengthMs = lengthMs;
        this.waitMs = waitMs;
    }

    /** The tone of the stored settings; null while it is off. */
    @Nullable
    public static AccessTone fromSettings(@Nullable String frequency, @Nullable String lengthMs,
                                          @Nullable String waitMs) {
        int hertz = parse(frequency, 0);
        if (hertz <= 0) return null;
        return new AccessTone(hertz, parse(lengthMs, DEFAULT_LENGTH_MS), parse(waitMs, DEFAULT_WAIT_MS));
    }

    private static int parse(String value, int fallback) {
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public int waitSamples() {
        return waitMs * RadioAudioService.AUDIO_SAMPLE_RATE / 1000;
    }

    /** The tone at the rate of the radio. */
    public short[] samples() {
        double rate = RadioAudioService.AUDIO_SAMPLE_RATE;
        short[] samples = new short[lengthMs * RadioAudioService.AUDIO_SAMPLE_RATE / 1000];
        double ramp = rate * RAMP_SECONDS;
        for (int i = 0; i < samples.length; i++) {
            double edge = Math.min(i, samples.length - 1 - i);
            double envelope = Math.min(edge / ramp, 1);
            double wave = Math.sin(2 * Math.PI * frequency * i / rate);
            samples[i] = (short) (wave * envelope * LEVEL * Short.MAX_VALUE);
        }
        return samples;
    }

    /** The samples of {@link #samples()} for the speaker of the phone. */
    public static short[] forDevice(short[] samples) {
        short[] quiet = new short[samples.length];
        for (int i = 0; i < samples.length; i++) {
            quiet[i] = (short) (samples[i] * DEVICE_LEVEL / LEVEL);
        }
        return quiet;
    }
}
